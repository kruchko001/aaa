package com.astra.server;

import com.astra.rules.RecordBuilder;
import com.astra.rules.VillageRules;
import com.astra.sim.BattleRecord;
import java.time.Clock;
import java.util.List;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Other people's towns as a guest: visits, Friendly Challenges and replays shared with the alliance. Nothing of it changes a town. */
@Service
public class Neighbours {
    /** So long a challenge stands. */
    private static final long OPEN_MS = 24 * 3_600_000L;
    /** So long nobody can post the next one. */
    private static final long PAUSE_MS = 10 * 60_000L;
    /** So long nobody can show the alliance another replay. */
    private static final long SHARE_MS = 30 * 60_000L;

    record Challenge(long id, long account, String name, boolean war) {}

    private final JdbcClient db;
    private final Towns towns;
    private final Wars wars;
    private final RecordBuilder records;
    private final VillageRules rules;
    private final Clock clock;

    Neighbours(JdbcClient db, Towns towns, Wars wars, RecordBuilder records, VillageRules rules, Clock clock) {
        this.db = db;
        this.towns = towns;
        this.wars = wars;
        this.records = records;
        this.rules = rules;
        this.clock = clock;
    }

    /** A town as anybody may see it: without what lies hidden. */
    public Api.Home visit(long target, boolean war) {
        if (!towns.here(target)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
        }
        Towns.Held h = towns.peek(target);
        TreeMap<String, Integer> generals = new TreeMap<>();
        h.village.generals.forEach((id, g) -> generals.put(id, g.level));
        Api.Membership m = towns.membership(target);
        return new Api.Home(h.name, h.village.nation, towns.era(h), h.rating, h.placed, m == null ? "" : m.name(),
                wars.withoutTraps(war ? records.warLayoutOf(h.village) : RecordBuilder.layoutOf(h.village)), generals, rules.achievements.deeds(h.village));
    }

    // ------------------------------------------------------------------ Friendly Challenges

    /** Everybody in the alliance may attack this town, or its War Base: nobody loses anything. A new challenge takes the place of the last one. */
    void open(long account, long alliance, String name, boolean war, long now) {
        long last = db.sql("SELECT COALESCE(MAX(ABS(at)), 0) FROM challenge WHERE account_id = ?").param(account).query(Long.class).single();
        if (now - last < PAUSE_MS) {
            throw ApiException.conflict("TOO_FAST");
        }
        db.sql("DELETE FROM challenge WHERE account_id = ?").param(account).update();
        db.sql("INSERT INTO challenge (alliance_id, account_id, war_base, at) VALUES (?, ?, ?, ?)").params(alliance, account, war, now).update();
        long id = db.sql("SELECT id FROM challenge WHERE account_id = ?").param(account).query(Long.class).single();
        wars.news(alliance, now, "challenge", name, war ? "war" : "home", id);
    }

    /** It stands no longer. When it was posted is kept, as a time below zero, because the pause before the next one still counts from there. */
    void close(long account) {
        db.sql("UPDATE challenge SET at = -at WHERE account_id = ? AND at > 0").param(account).update();
    }

    /** All that stand in this alliance, the newest first. */
    List<Api.Challenge> standing(long alliance, long now) {
        return db.sql("""
                SELECT c.id, c.account_id, a.name, v.era, c.war_base, c.at FROM challenge c JOIN account a ON a.id = c.account_id
                JOIN village v ON v.account_id = c.account_id JOIN alliance_member m ON m.account_id = c.account_id AND m.alliance_id = c.alliance_id
                WHERE c.alliance_id = ? AND c.at > ? ORDER BY c.id DESC""").params(alliance, now - OPEN_MS)
                .query((r, n) -> new Api.Challenge(r.getLong(1), r.getLong(2), r.getString(3), r.getInt(4), r.getBoolean(5), r.getLong(6) + OPEN_MS)).list();
    }

    /** One of them, for somebody else in the same alliance. */
    Challenge challenge(long account, long id, long now) {
        return db.sql("""
                SELECT c.id, c.account_id, a.name, c.war_base FROM challenge c JOIN account a ON a.id = c.account_id
                JOIN alliance_member me ON me.account_id = ? AND me.alliance_id = c.alliance_id
                JOIN alliance_member they ON they.account_id = c.account_id AND they.alliance_id = c.alliance_id
                WHERE c.id = ? AND c.at > ? AND c.account_id <> ?""").params(account, id, now - OPEN_MS, account)
                .query((r, n) -> new Challenge(r.getLong(1), r.getLong(2), r.getString(3), r.getBoolean(4))).optional()
                .orElseThrow(() -> ApiException.conflict("CHALLENGE_OVER"));
    }

    // ------------------------------------------------------------------ shared replays

    /** Puts one of the own battles on the board of the alliance, one every half hour. */
    void share(long account, long alliance, String name, long battle, long now) {
        record Fought(boolean attacked, String attacker, String opponent, String host) {}
        Fought f = db.sql("""
                SELECT b.attacker_id = ?, a.name, CONCAT(IF(b.kind IN ('mission', 'barbarian'), ?, ''), b.opponent), COALESCE(h.name, '') FROM battle b JOIN account a ON a.id = b.attacker_id
                LEFT JOIN account h ON h.id = COALESCE(b.defender_id, b.host_id)
                WHERE b.id = ? AND b.state = 'settled' AND ? IN (b.attacker_id, b.defender_id, b.host_id) AND b.sim BETWEEN ? AND ?""")
                .params(account, Wars.WILD, battle, account, BattleRecord.OLDEST, BattleRecord.SIM_VERSION)
                .query((r, n) -> new Fought(r.getBoolean(1), r.getString(2), r.getString(3), r.getString(4))).optional()
                .orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        if (shared(account, battle)) {
            throw ApiException.conflict("ALREADY_DONE");
        }
        long last = db.sql("SELECT COALESCE(MAX(at), 0) FROM alliance_news WHERE alliance_id = ? AND kind = 'replay' AND who = ?").params(alliance, name)
                .query(Long.class).single();
        if (now - last < SHARE_MS) {
            throw new ApiException(HttpStatus.CONFLICT, "SHARED_LATELY", last + SHARE_MS - now);
        }
        wars.news(alliance, now, "replay", name, f.attacked ? f.opponent : f.attacker, battle);
    }

    /** Whether somebody has shown this battle to the alliance this player is in now. */
    boolean shared(long account, long battle) {
        return db.sql("""
                SELECT COUNT(*) FROM alliance_news n JOIN alliance_member m ON m.alliance_id = n.alliance_id AND m.account_id = ?
                WHERE n.kind = 'replay' AND n.n = ?""").params(account, battle).query(Integer.class).single() > 0;
    }
}
