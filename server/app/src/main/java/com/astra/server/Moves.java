package com.astra.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A town moves to another unit, because its player wants to join an alliance there. In one step everything that belongs to it is taken out of the tables and put
 * into a package; the package is sent until the other unit has confirmed it, and only then thrown away. So a town is never in two places, and none gets lost.
 *
 * <p>Its account stays behind as a stub: the name, for whoever has fought against it, and where it is now. The number of the town stays the same.
 * The app hears CONTENT_STALE, signs in anew, is led to the new unit, and repeats what it was about to do.
 */
@Service
class Moves {
    private static final Logger LOG = LoggerFactory.getLogger(Moves.class);
    private static final Pattern NAME = Pattern.compile("[a-z_]{1,40}");
    private static final long AGAIN_MS = 15_000;
    private static final long DAY = 86_400_000L;
    /** A stub has no key. This is the sum of nothing that anybody could send. */
    private static final byte[] NO_KEY = new byte[32];
    private static final String BYTES = "bytes";

    /**
     * What is taken along as it is, in this order. {@code ours}: how to find it, with the number of the account for every question mark. {@code clash}: what happens
     * to a row that is there already, because the town has lived there before.
     */
    private record Part(String table, String ours, String clash) {}

    private static final String KEEP = "account_id = VALUES(account_id)";
    private static final List<Part> PARTS = List.of(
            new Part("live_event", "SELECT e.* FROM live_event e JOIN live_player p ON p.event_id = e.id WHERE p.account_id = ?", "id = VALUES(id)"),
            new Part("village", "SELECT * FROM village WHERE account_id = ?", null),
            new Part("step", "SELECT * FROM step WHERE account_id = ?", null),
            new Part("account_key", "SELECT * FROM account_key WHERE account_id = ?", KEEP),
            new Part("action_log", "SELECT * FROM action_log WHERE account_id = ?", KEEP),
            new Part("glory_claim", "SELECT * FROM glory_claim WHERE account_id = ?", "gauntlet = VALUES(gauntlet), star = VALUES(star)"),
            new Part("watch", "SELECT * FROM watch WHERE account_id = ?", "times = GREATEST(times, VALUES(times))"),
            new Part("live_player", "SELECT * FROM live_player WHERE account_id = ?", KEEP),
            new Part("live_alliance", "SELECT a.* FROM live_alliance a JOIN live_player p ON p.event_id = a.event_id AND p.alliance_id = a.alliance_id WHERE p.account_id = ?",
                    "event_id = VALUES(event_id)"),
            new Part("season_player", "SELECT * FROM season_player WHERE account_id = ?", KEEP),
            new Part("season_alliance", "SELECT a.* FROM season_alliance a JOIN season_player p ON p.season = a.season AND p.alliance_id = a.alliance_id WHERE p.account_id = ?",
                    "season = VALUES(season)"),
            // the log of the last battles, with their replays
            new Part("battle", """
                    SELECT b.* FROM battle b JOIN (
                      (SELECT id FROM battle WHERE attacker_id = ? AND state = 'settled' AND kind <> 'mission' ORDER BY settled_at DESC, id DESC LIMIT 30)
                      UNION (SELECT id FROM battle WHERE defender_id = ? AND state = 'settled' ORDER BY settled_at DESC, id DESC LIMIT 30)
                      UNION (SELECT id FROM battle WHERE host_id = ? AND state = 'settled' AND (kind = 'friendly' OR award IS NOT NULL)
                        ORDER BY settled_at DESC, id DESC LIMIT 30)) mine ON mine.id = b.id""", "seen = GREATEST(seen, VALUES(seen)), award_taken = GREATEST(award_taken, VALUES(award_taken))"),
            new Part("recruit", """
                    SELECT r.account_id, r.by_id, r.at, r.claimed, COALESCE(v.era, r.era) AS era, r.ask_at FROM recruit r LEFT JOIN village v ON v.account_id = r.account_id
                    WHERE r.account_id = ? OR r.by_id = ?""", "claimed = claimed | VALUES(claimed), era = GREATEST(era, VALUES(era))"));

    /** What is gone from here as soon as the package is tied up. Battles stay, for whoever fought on the other side, and so does the ledger. */
    private static final List<String> LEFT = List.of("village", "step", "account_key", "action_log", "glory_claim", "live_player", "season_player", "link_code", "alliance_ask", "challenge");

    /** {@code format} is the number of the last migration: units that are not of the same version exchange nothing. {@code stubs} are all others who are named in it. */
    record Package(int format, long account, int from, int moves, Map<String, Object> self, List<Map<String, Object>> stubs, Map<String, List<Map<String, Object>>> parts,
                   List<Map<String, Object>> done, List<Map<String, Object>> letters) {}

    /** What somebody has to know before they move to an alliance. */
    record Door(int format, String doors, int minRating, boolean room) {}

    private final JdbcClient db;
    private final JdbcTemplate rows;
    private final ObjectMapper mapper;
    private final Units units;
    private final Towns towns;
    private final TransactionTemplate together;
    private final Clock clock;
    private final int format;

    Moves(JdbcClient db, JdbcTemplate rows, ObjectMapper mapper, Units units, Towns towns, TransactionTemplate together, Clock clock) {
        this.db = db;
        this.rows = rows;
        this.mapper = mapper;
        this.units = units;
        this.towns = towns;
        this.together = together;
        this.clock = clock;
        this.format = db.sql("SELECT MAX(installed_rank) FROM flyway_schema_history WHERE success").query(Integer.class).single();
    }

    int format() {
        return format;
    }

    // ------------------------------------------------------------------ leaving

    /** Moves the town. It ends in any case with the word that makes the app sign in anew; if the other unit is not to be reached just now, the town follows later. */
    void go(long account, int unit) {
        together.executeWithoutResult(s -> pack(account, unit));
        try {
            deliver(account);
        } catch (RuntimeException e) {
            LOG.warn("town {} is still on its way to unit {}", account, unit, e);
        }
        throw signInAnew();
    }

    static ApiException signInAnew() {
        return ApiException.conflict("CONTENT_STALE");
    }

    private void pack(long account, int unit) {
        Towns.Held h = towns.lock(account); // from here on nobody else changes it, and whoever has waited for it finds it gone
        long now = clock.millis();
        if (h.alliance != null) {
            throw ApiException.conflict("ALREADY_MEMBER");
        }
        if (is("SELECT 1 FROM battle WHERE attacker_id = ? AND state = 'active'", account)) {
            throw ApiException.conflict("BATTLE_RUNNING");
        }
        if (is("SELECT 1 FROM battle WHERE defender_id = ? AND state = 'active'", account) || is("SELECT 1 FROM battle WHERE host_id = ? AND state = 'active'", account)) {
            throw ApiException.conflict("TARGET_ATTACKED");
        }
        if (is("SELECT 1 FROM war_member WHERE account_id = ? AND paid = FALSE", account)) { // the end of that war still brings something
            throw ApiException.conflict("BUSY_WITH_WAR");
        }
        db.sql("DELETE FROM battle WHERE attacker_id = ? AND state = 'offered'").param(account).update();
        Map<String, List<Map<String, Object>>> parts = new LinkedHashMap<>();
        for (Part p : PARTS) {
            parts.put(p.table, read(p.ours, account));
        }
        Map<String, Object> village = parts.get("village").get(0);
        village.keySet().removeAll(List.of("band")); // the database works it out
        village.putAll(Map.of("raided_until", 0L, "held_by", 0L, "scouted", false));
        parts.get("live_alliance").forEach(a -> a.put("away", true));
        parts.get("season_alliance").forEach(a -> a.put("away", true));
        for (Map<String, Object> b : parts.get("battle")) {
            b.put("war_id", null); // that war is known only here
        }
        Map<String, Object> self = read("SELECT id, name, secret_hash, created_at, closed_until, muted_until, recruit_code, moves FROM account WHERE id = ?", account).get(0);
        int moves = ((Number) self.remove("moves")).intValue() + 1;
        List<Map<String, Object>> done = read("""
                SELECT CAST(l.words AS CHAR) AS words, CAST(l.gift AS CHAR) AS gift, l.from_at, d.at FROM letter_done d JOIN letter l ON l.id = d.letter_id
                WHERE d.account_id = ? AND l.reader = 'all'""", account);
        List<Map<String, Object>> letters = read("""
                SELECT l.reader, CAST(l.words AS CHAR) AS words, CAST(l.gift AS CHAR) AS gift, l.newcomers, l.from_at, l.until_at FROM letter l
                WHERE l.reader = CONCAT('town:', ?) AND NOT EXISTS (SELECT 1 FROM letter_done d WHERE d.letter_id = l.id AND d.account_id = ?)""", account);
        Package all = new Package(format, account, units.own(), moves, self, stubs(account, parts), parts, done, letters);

        db.sql("UPDATE recruit r JOIN village v ON v.account_id = r.account_id SET r.era = v.era, r.ask_at = ? WHERE r.account_id = ?").params(now + Recruits.ASK_EVERY_MS, account).update();
        for (String table : LEFT) {
            db.sql("DELETE FROM " + table + " WHERE account_id = ?").param(account).update();
        }
        db.sql("DELETE FROM letter WHERE reader = CONCAT('town:', ?)").param(account).update();
        db.sql("UPDATE account SET away = ?, moves = ? WHERE id = ?").params(unit, moves, account).update();
        db.sql("INSERT INTO leaving (account_id, unit, package, try_at) VALUES (?, ?, ?, ?)").params(account, unit, bytes(all), now + AGAIN_MS).update();
    }

    private boolean is(String question, long account) {
        return db.sql("SELECT EXISTS (" + question + ")").param(account).query(Boolean.class).single();
    }

    /** The names of everybody else who appears in the battles and among the friends. */
    private List<Map<String, Object>> stubs(long account, Map<String, List<Map<String, Object>>> parts) {
        java.util.TreeSet<Long> others = new java.util.TreeSet<>();
        parts.get("battle").forEach(b -> List.of("attacker_id", "defender_id", "host_id").forEach(c -> add(others, b.get(c))));
        parts.get("recruit").forEach(r -> List.of("account_id", "by_id").forEach(c -> add(others, r.get(c))));
        others.remove(account);
        List<Map<String, Object>> all = new ArrayList<>();
        for (long other : others) {
            all.addAll(read("SELECT id, name, created_at, COALESCE(away, " + units.own() + ") AS away FROM account WHERE id = ?", other));
        }
        return all;
    }

    private static void add(java.util.Set<Long> all, Object id) {
        if (id != null) {
            all.add(((Number) id).longValue());
        }
    }

    /** Rows as they lie in the package. {@code sql} is one of this class. */
    private List<Map<String, Object>> read(String sql, long account) {
        Object[] params = new Object[(int) sql.chars().filter(c -> c == '?').count()];
        java.util.Arrays.fill(params, account);
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> row : rows.queryForList(sql, params)) {
            Map<String, Object> copy = new LinkedHashMap<>();
            row.forEach((name, value) -> copy.put(name, value instanceof byte[] b ? Map.of(BYTES, Base64.getEncoder().encodeToString(b)) : value));
            all.add(copy);
        }
        return all;
    }

    private byte[] bytes(Package all) {
        try {
            return Packed.pack(mapper.writeValueAsBytes(all));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Package unpack(byte[] packed) {
        try {
            return mapper.readValue(Packed.unpack(packed), Package.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ on the way

    /** Sends one package that has not been confirmed. The other unit takes each only once, however often it comes. */
    boolean deliverOne() {
        long now = clock.millis();
        Long account = db.sql("SELECT account_id FROM leaving WHERE try_at <= ? ORDER BY try_at LIMIT 1").param(now).query(Long.class).optional().orElse(null);
        if (account == null) {
            return false;
        }
        db.sql("UPDATE leaving SET try_at = ? WHERE account_id = ?").params(now + AGAIN_MS, account).update();
        try {
            deliver(account);
        } catch (RuntimeException e) {
            LOG.error("town {} cannot be handed over to its new unit, next try in a moment", account, e);
        }
        return true;
    }

    private void deliver(long account) {
        record Leaving(int unit, byte[] all) {}
        Leaving it = db.sql("SELECT unit, package FROM leaving WHERE account_id = ?").param(account).query((r, n) -> new Leaving(r.getInt(1), r.getBytes(2))).optional().orElse(null);
        if (it == null) {
            return;
        }
        Package all = unpack(it.all);
        try {
            units.ask(it.unit, "POST", "/arrive", all, 0, Void.class);
        } catch (ApiException e) {
            if (e.status != HttpStatus.CONFLICT) {
                throw e; // nobody knows whether it has arrived
            }
            LOG.warn("unit {} does not take town {}: {}. It comes back", it.unit, account, e.code);
            together.executeWithoutResult(s -> {
                if (db.sql("DELETE FROM leaving WHERE account_id = ?").param(account).update() > 0) {
                    unpack(new Package(all.format, account, all.from, all.moves + 1, all.self, all.stubs, all.parts, all.done, all.letters));
                }
            });
            return;
        }
        db.sql("DELETE FROM leaving WHERE account_id = ?").param(account).update();
        LOG.info("town {} has moved to unit {}", account, it.unit);
    }

    // ------------------------------------------------------------------ arriving

    /** Takes a town in. A package that has come before changes nothing, even if the town has moved on meanwhile. */
    @Transactional
    public void arrive(Package all) {
        if (all.format != format) { // before anything is written: the other unit takes the town back
            throw ApiException.conflict("OTHER_VERSION");
        }
        unpack(all);
    }

    private void unpack(Package all) {
        long account = all.account;
        Integer moves = db.sql("SELECT moves FROM account WHERE id = ? FOR UPDATE").param(account).query(Integer.class).optional().orElse(null);
        if (moves != null && moves >= all.moves) {
            return;
        }
        Map<String, Object> self = new LinkedHashMap<>(all.self);
        self.put("moves", all.moves);
        self.put("away", null);
        write("account", self, """
                name = VALUES(name), secret_hash = VALUES(secret_hash), closed_until = VALUES(closed_until), muted_until = VALUES(muted_until),
                recruit_code = VALUES(recruit_code), moves = VALUES(moves), away = NULL""");
        for (Map<String, Object> stub : all.stubs) {
            Map<String, Object> one = new LinkedHashMap<>(stub);
            one.put("secret_hash", NO_KEY);
            write("account", one, "id = VALUES(id)");
        }
        for (Part p : PARTS) {
            all.parts.getOrDefault(p.table, List.of()).forEach(row -> write(p.table, row, p.clash));
        }
        // whoever of the friends does not live here is asked for their age from time to time; whoever does is seen
        db.sql("""
                UPDATE recruit r JOIN account by_whom ON by_whom.id = r.by_id JOIN account friend ON friend.id = r.account_id
                SET r.ask_at = IF(by_whom.away IS NULL AND friend.away IS NOT NULL, 0, ?) WHERE r.account_id = ? OR r.by_id = ?""")
                .params(Recruits.NEVER, account, account).update();
        for (Map<String, Object> l : all.done) { // letters to everybody are written in every unit, with the same words at about the same time
            db.sql("""
                    INSERT IGNORE INTO letter_done (letter_id, account_id, at)
                    SELECT id, ?, ? FROM letter WHERE reader = 'all' AND words = CAST(? AS JSON) AND gift <=> CAST(? AS JSON) AND ABS(from_at - ?) < ?""")
                    .params(java.util.Arrays.asList(account, l.get("at"), l.get("words"), l.get("gift"), l.get("from_at"), DAY)).update();
        }
        all.letters.forEach(l -> write("letter", l, null));
    }

    /** {@code clash} null: there cannot be such a row. The names of the columns come from another server of ours; they are checked all the same. */
    private void write(String table, Map<String, Object> row, String clash) {
        List<Object> values = new ArrayList<>();
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (!NAME.matcher(e.getKey()).matches()) {
                throw ApiException.badRequest();
            }
            values.add(e.getValue() instanceof Map<?, ?> m ? Base64.getDecoder().decode((String) m.get(BYTES)) : e.getValue());
        }
        db.sql("INSERT INTO " + table + " (" + String.join(", ", row.keySet()) + ") VALUES (?" + ", ?".repeat(row.size() - 1) + ")"
                + (clash == null ? "" : " ON DUPLICATE KEY UPDATE " + clash)).params(values).update();
    }
}
