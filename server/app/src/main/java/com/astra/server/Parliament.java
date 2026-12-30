package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.LawDef;
import com.astra.rules.Laws;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.fasterxml.jackson.core.type.TypeReference;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Laws of the alliance and help with waiting times. Members pay for Research Points, and a level that is full counts for
 * everybody at once. The caller has locked the alliance and the member; towns follow by rising account id.
 */
@Service
public class Parliament {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final TypeReference<TreeMap<String, Integer>> LEVELS = new TypeReference<>() {};
    private static final long MINUTE = 60_000L;
    private static final long DAY = 86_400_000L;

    private final JdbcClient db;
    private final Json json;
    private final Towns towns;
    private final Wars wars;
    private final VillageRules rules;
    private final Content content;
    private final Clock clock;

    Parliament(JdbcClient db, Json json, Towns towns, Wars wars, VillageRules rules, Content content, Clock clock) {
        this.db = db;
        this.json = json;
        this.towns = towns;
        this.wars = wars;
        this.rules = rules;
        this.content = content;
        this.clock = clock;
    }

    private static void check(String code) {
        if (code.equals(VillageRules.BAD_REQUEST)) {
            throw ApiException.badRequest();
        }
        if (!code.equals(VillageRules.OK)) {
            throw ApiException.conflict(code);
        }
    }

    private LawDef known(String id) {
        LawDef law = id == null ? null : content.law(id);
        if (law == null) {
            throw ApiException.badRequest();
        }
        return law;
    }

    // ------------------------------------------------------------------ laws

    /** {@code pays} is food, gold or oil for a law that takes any of them, {@code crowns} so many the player has said yes to for what is missing of it. */
    void contribute(long account, long alliance, String name, String id, String pays, long crowns, long now) {
        LawDef law = known(id);
        TreeMap<String, Integer> passed = json.read(db.sql("SELECT laws FROM alliance WHERE id = ?").param(alliance).query(String.class).single(), LEVELS);
        int before = passed.getOrDefault(law.id, 0);
        if (before >= content.laws.most) {
            throw ApiException.conflict("MAX_LEVEL");
        }
        if (!rules.laws.open(passed, law)) {
            throw ApiException.conflict("LAW_REQUIRED");
        }
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        String with = pays == null ? "" : pays;
        Map<String, Long> price = rules.laws.price(h.village, law, with, now);
        if (price != null) {
            towns.topUp(h, price, crowns, true, now);
        }
        check(rules.laws.contribute(h.village, law, with, RANDOM.nextInt(Laws.DICE), now));
        towns.save(h);
        towns.book(account, null, "law", price, -1, now);

        int points = h.village.lawPoints;
        db.sql("""
                INSERT INTO alliance_law_day (alliance_id, day, account_id, law, points, times) VALUES (?, ?, ?, ?, ?, 1)
                ON DUPLICATE KEY UPDATE points = points + VALUES(points), times = times + 1""").params(alliance, now / DAY, account, law.id, points).update();
        points += db.sql("SELECT points FROM alliance_law WHERE alliance_id = ? AND law = ?").params(alliance, law.id).query(Integer.class).optional().orElse(0);
        int level = before;
        while (level < content.laws.most && points >= rules.laws.pointsFor(law, level + 1)) {
            level++;
            points -= rules.laws.pointsFor(law, level);
        }
        points = level == content.laws.most ? 0 : points;
        db.sql("INSERT INTO alliance_law (alliance_id, law, level, points) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE level = VALUES(level), points = VALUES(points)")
                .params(alliance, law.id, level, points).update();
        if (level > before) { // every town of the alliance is told when it is next looked at, and counts it from now on
            passed.put(law.id, level);
            db.sql("UPDATE alliance SET laws = ?, laws_at = ? WHERE id = ?").params(json.write(passed), now, alliance).update();
            wars.news(alliance, now, "law", name, law.id, level);
        }
    }

    /** One law stands out for everybody. The same one again takes the mark away. */
    void highlight(long alliance, String name, String id, long now) {
        String law = known(id).id;
        String mark = db.sql("SELECT law_mark FROM alliance WHERE id = ?").param(alliance).query(String.class).single().equals(law) ? "" : law;
        db.sql("UPDATE alliance SET law_mark = ? WHERE id = ?").params(mark, alliance).update();
        if (!mark.isEmpty()) {
            wars.news(alliance, now, "law-mark", name, law, 0);
        }
    }

    private List<Api.LawGiver> givers(long alliance, long day) {
        return db.sql("""
                SELECT a.name, d.law, d.points, d.times FROM alliance_law_day d JOIN account a ON a.id = d.account_id
                WHERE d.alliance_id = ? AND d.day = ? ORDER BY d.points DESC, a.id, d.law LIMIT 300""").params(alliance, day)
                .query((r, n) -> new Api.LawGiver(r.getString(1), r.getString(2), r.getInt(3), r.getInt(4))).list();
    }

    public Api.Laws view(long account) {
        record Mine(long id, String mark) {}
        Mine mine = db.sql("SELECT a.id, a.law_mark FROM alliance_member m JOIN alliance a ON a.id = m.alliance_id WHERE m.account_id = ?").param(account)
                .query((r, n) -> new Mine(r.getLong(1), r.getString(2))).optional().orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NO_ALLIANCE"));
        long day = clock.millis() / DAY;
        return new Api.Laws(mine.mark, db.sql("SELECT law, level, points FROM alliance_law WHERE alliance_id = ?").param(mine.id)
                .query((r, n) -> new Api.LawState(r.getString(1), r.getInt(2), r.getInt(3))).list(), givers(mine.id, day), givers(mine.id, day - 1));
    }

    // ------------------------------------------------------------------ help with waiting times

    /** {@code kind} is building, library or university; {@code building} the number of the building that is being worked on. */
    void ask(long account, long alliance, String kind, long building, long now) {
        Towns.Held h = towns.lock(account);
        Village v = h.village;
        rules.settle(v, now);
        int id = (int) Math.max(0, Math.min(Integer.MAX_VALUE, building));
        check(rules.laws.helpGate(v, String.valueOf(kind), id, now));
        boolean builds = kind.equals(Laws.BUILDING);
        String what = builds ? v.at(id).type : rules.laws.lesson(v, kind).subject;
        int level = rules.laws.helpLevel(v, kind);
        v.helpAt.put(kind, now);
        towns.save(h);
        db.sql("DELETE FROM help WHERE account_id = ? AND kind = ?").params(account, kind).update();
        db.sql("INSERT INTO help (alliance_id, account_id, kind, building, what, level, minutes, helpers, ends_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .params(alliance, account, kind, builds ? id : 0, what, 1 + (builds ? v.at(id).level : v.learned.getOrDefault(what, 0)),
                        content.help.minutes.get(level - 1), content.help.helpers.get(level - 1), rules.laws.workEnds(v, kind, id)).update();
    }

    private record Open(String kind, int building, String what, int level, int minutes, int helpers) {}

    /** Every ally can help once with each request, and needs a Parliament of their own. */
    void help(long account, long alliance, long request, long now) {
        long whose = db.sql("SELECT account_id FROM help WHERE id = ? AND alliance_id = ?").params(request, alliance).query(Long.class).optional().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        if (whose == account) {
            throw ApiException.badRequest();
        }
        Towns.Held low = towns.lock(Math.min(account, whose)); // the towns first, as whoever asks does it; then the request as it is by now
        Towns.Held high = towns.lock(Math.max(account, whose));
        Open o = db.sql("SELECT kind, building, what, level, minutes, helpers FROM help WHERE id = ? AND alliance_id = ? AND ends_at > ? FOR UPDATE")
                .params(request, alliance, now).query((r, n) -> new Open(r.getString(1), r.getInt(2), r.getString(3), r.getInt(4), r.getInt(5), r.getInt(6)))
                .optional().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        Towns.Held other = low.id == account ? high : low;
        Village mine = (low.id == account ? low : high).village;
        rules.settle(mine, now); // it may have been finished since the town was written down
        if (!rules.standing(mine, Laws.PARLIAMENT)) {
            throw ApiException.conflict("FACILITY_REQUIRED");
        }
        if (db.sql("INSERT IGNORE INTO help_given (help_id, account_id) VALUES (?, ?)").params(request, account).update() == 0) {
            throw ApiException.conflict("ALREADY_DONE");
        }
        rules.settle(other.village, now);
        if (rules.laws.endOf(other.village, o.kind, o.building, o.what, o.level) <= now) { // called off or hurried on at this very moment
            throw ApiException.conflict("NOTHING_THERE");
        }
        rules.laws.shorten(other.village, o.kind, o.building, o.what, o.minutes * MINUTE, now);
        long ends = rules.laws.endOf(other.village, o.kind, o.building, o.what, o.level);
        towns.saveTheirs(other);
        if (o.helpers == 1 || ends <= now) {
            db.sql("DELETE FROM help WHERE id = ?").param(request).update();
        } else {
            db.sql("UPDATE help SET helpers = helpers - 1, ends_at = ? WHERE id = ?").params(ends, request).update();
        }
    }

    /** Whoever leaves takes their requests along. */
    void withdraw(long account) {
        db.sql("DELETE FROM help WHERE account_id = ?").param(account).update();
    }

    List<Api.Help> open(long account, long alliance, long now) {
        return db.sql("""
                SELECT h.id, a.name, h.kind, h.what, h.level, h.ends_at, h.helpers, h.minutes, h.account_id,
                  EXISTS (SELECT 1 FROM help_given g WHERE g.help_id = h.id AND g.account_id = ?)
                FROM help h JOIN account a ON a.id = h.account_id WHERE h.alliance_id = ? AND h.ends_at > ? ORDER BY h.id""").params(account, alliance, now)
                .query((r, n) -> new Api.Help(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getInt(5), r.getLong(6), r.getInt(7), r.getInt(8),
                        r.getLong(9) == account, r.getBoolean(10))).list();
    }

    void tidy(long now) {
        db.sql("DELETE FROM help WHERE ends_at <= ? LIMIT 1000").param(now).update();
        db.sql("DELETE FROM alliance_law_day WHERE day < ? LIMIT 1000").param(now / DAY - 1).update();
    }
}
