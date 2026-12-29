package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.RecruitsDef;
import com.astra.content.Content.TierDef;
import com.astra.content.Content.RewardDef;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recruit a Friend. Everybody has a code; a young town that nobody has recruited may enter that of somebody else, once. For each of certain ages the friend
 * then reaches there is a reward for whoever recruited them, and a friend with nothing left to bring makes room for another one. Knows nothing of towns;
 * whoever gives out the rewards is {@link Prizes}.
 */
@Component
public class Recruits {
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Nothing that looks like something else. */
    static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    /** Without the letters for the unit. */
    private static final int LENGTH = 8;
    /** So often a friend in another unit is asked for their age. */
    static final long ASK_EVERY_MS = 10 * 60_000L;
    static final long NEVER = Long.MAX_VALUE;
    private static final long DAY = 24 * 3_600_000L;

    /** Somebody who enters a code, and whose code it is. */
    record Newcomer(long account, String name, int era, String code) {}

    record Recruiter(long account, String name) {}

    /** {@code claimed} has one bit for each age whose reward was claimed. */
    private record Friend(long account, String name, int era, int claimed) {}

    private final JdbcClient db;
    private final RecruitsDef def;
    private final Units units;
    private final Clock clock;
    /** How many rewards wait to be claimed by an account, as a question to the database. */
    private final String waiting;

    Recruits(JdbcClient db, Content content, Units units, Clock clock) {
        this.db = db;
        this.def = content.recruits;
        this.units = units;
        this.clock = clock;
        this.waiting = "SELECT COALESCE(SUM(" + def.rewards.stream().map(r -> "(COALESCE(v.era, r.era) >= " + r.from + " AND r.claimed & " + (1 << r.from) + " = 0)").collect(Collectors.joining(" + "))
                + "), 0) FROM recruit r LEFT JOIN village v ON v.account_id = r.account_id WHERE r.by_id = ? AND r.claimed <> " + everything();
    }

    String waiting() {
        return waiting;
    }

    /** Those who still bring something. */
    private List<Friend> friends(long account) {
        return db.sql("SELECT r.account_id, a.name, COALESCE(v.era, r.era), r.claimed FROM recruit r JOIN account a ON a.id = r.account_id LEFT JOIN village v ON v.account_id = r.account_id "
                + "WHERE r.by_id = ? AND r.claimed <> ? ORDER BY r.at, r.account_id").params(account, everything())
                .query((r, n) -> new Friend(r.getLong(1), r.getString(2), r.getInt(3), r.getInt(4))).list();
    }

    private int everything() {
        return def.rewards.stream().mapToInt(r -> 1 << r.from).sum();
    }

    private static boolean ready(Friend f, TierDef r) {
        return r.from <= f.era && (f.claimed & 1 << r.from) == 0;
    }

    Api.Recruits view(long account, int era, long now) {
        return new Api.Recruits(code(account), open(account, era, now), friends(account).stream().map(f -> new Api.Recruit(f.account, f.name, f.era,
                IntStream.range(1, 31).filter(e -> (f.claimed & 1 << e) != 0).boxed().toList())).toList());
    }

    /** One's own code. It is made when somebody asks for it for the first time. */
    private String code(long account) {
        String code = find(account);
        while (code == null) {
            try {
                db.sql("UPDATE account SET recruit_code = ? WHERE id = ? AND recruit_code IS NULL").params(units.letters() + letters(LENGTH), account).update();
            } catch (DuplicateKeyException e) {
                continue; // somebody has this one
            }
            code = find(account);
        }
        return code;
    }

    /** A code that people can read out and type. */
    static String letters(int length) {
        StringBuilder fresh = new StringBuilder();
        RANDOM.ints(length, 0, LETTERS.length()).forEach(i -> fresh.append(LETTERS.charAt(i)));
        return fresh.toString();
    }

    private String find(long account) {
        return db.sql("SELECT recruit_code FROM account WHERE id = ?").param(account).query((r, n) -> new String[] {r.getString(1)}).single()[0];
    }

    /** Whether this town may still enter a code. */
    private boolean open(long account, int era, long now) {
        return era >= def.era && db.sql("SELECT COUNT(*) FROM account a LEFT JOIN recruit r ON r.account_id = a.id WHERE a.id = ? AND a.created_at > ? AND r.by_id IS NULL")
                .params(account, now - def.days * DAY).query(Integer.class).single() > 0;
    }

    void enter(long account, int era, String code, long now) {
        if (!open(account, era, now)) {
            throw ApiException.conflict("RECRUIT_TOO_LATE");
        }
        String clean = code == null ? "" : code.strip().toUpperCase(java.util.Locale.ROOT);
        String name = db.sql("SELECT name FROM account WHERE id = ?").param(account).query(String.class).single();
        Newcomer me = new Newcomer(account, name, era, clean);
        int unit = units.ofCode(clean, LENGTH);
        Recruiter by = units.others().contains(unit) ? units.ask(unit, "POST", "/recruits", me, 0, Recruiter.class) : welcome(me, 0);
        // if they live elsewhere, it is written down here as well: nobody is recruited twice
        stub(by.account, by.name, now);
        db.sql("INSERT IGNORE INTO recruit (account_id, by_id, at) VALUES (?, ?, ?)").params(account, by.account, now).update();
    }

    /** Somebody has entered the code of a player who lives in this unit, or did once. A repeat changes nothing. */
    @Transactional
    public Recruiter welcome(Newcomer friend, int hops) {
        record Owner(long id, String name, Integer away) {}
        long now = clock.millis();
        // the lock keeps two friends from taking the last place together
        Owner by = db.sql("SELECT id, name, away FROM account WHERE recruit_code = ? FOR UPDATE").param(friend.code)
                .query((r, n) -> new Owner(r.getLong(1), r.getString(2), r.getObject(3, Integer.class))).optional().orElseThrow(() -> ApiException.conflict("UNKNOWN_CODE"));
        if (by.away != null) {
            return units.ask(by.away, "POST", "/recruits", friend, hops, Recruiter.class);
        }
        if (by.id == friend.account || db.sql("SELECT COUNT(*) FROM recruit WHERE account_id = ? AND by_id = ?").params(by.id, friend.account).query(Integer.class).single() > 0) {
            throw ApiException.conflict("OWN_CODE");
        }
        Long before = db.sql("SELECT by_id FROM recruit WHERE account_id = ?").param(friend.account).query(Long.class).optional().orElse(null);
        if (before != null) {
            if (before != by.id) {
                throw ApiException.conflict("RECRUIT_TOO_LATE");
            }
            return new Recruiter(by.id, by.name);
        }
        if (friends(by.id).size() >= def.friends) {
            throw ApiException.conflict("FRIENDS_FULL");
        }
        stub(friend.account, friend.name, now);
        boolean here = db.sql("SELECT COUNT(*) FROM account WHERE id = ? AND away IS NULL").param(friend.account).query(Integer.class).single() > 0;
        db.sql("INSERT INTO recruit (account_id, by_id, at, era, ask_at) VALUES (?, ?, ?, ?, ?)")
                .params(friend.account, by.id, now, here ? 0 : friend.era, here ? NEVER : now + ASK_EVERY_MS).update();
        return new Recruiter(by.id, by.name);
    }

    /** The name of somebody who lives in another unit. Changes nothing for whoever is known here. */
    private void stub(long account, String name, long now) {
        db.sql("INSERT IGNORE INTO account (id, name, secret_hash, created_at, away) VALUES (?, ?, ?, ?, ?)").params(account, name, new byte[32], now, Units.of(account)).update();
    }

    /** One friend from another unit whose age has not been asked for lately, null for none. */
    Long dueFriend() {
        long now = clock.millis();
        Long friend = db.sql("SELECT account_id FROM recruit WHERE ask_at <= ? ORDER BY ask_at LIMIT 1").param(now).query(Long.class).optional().orElse(null);
        if (friend != null) { // no longer, if nothing can come of it any more
            db.sql("UPDATE recruit r JOIN account a ON a.id = r.by_id SET r.ask_at = IF(a.away IS NOT NULL OR r.claimed = ?, ?, ?) WHERE r.account_id = ?")
                    .params(everything(), NEVER, now + ASK_EVERY_MS, friend).update();
        }
        return friend;
    }

    void grown(long friend, int era) {
        db.sql("UPDATE recruit SET era = GREATEST(era, ?) WHERE account_id = ?").params(era, friend).update();
    }

    /** Notes that this reward was claimed, and says what it is. */
    RewardDef claim(long account, long friend, int era) {
        TierDef reward = def.rewards.stream().filter(r -> r.from == era).findFirst().orElseThrow(ApiException::badRequest);
        if (friends(account).stream().noneMatch(f -> f.account == friend && ready(f, reward))
                || db.sql("UPDATE recruit SET claimed = claimed | ? WHERE account_id = ? AND by_id = ? AND claimed & ? = 0")
                        .params(1 << era, friend, account, 1 << era).update() == 0) {
            throw ApiException.conflict("NOTHING_THERE");
        }
        return reward.brings;
    }
}
