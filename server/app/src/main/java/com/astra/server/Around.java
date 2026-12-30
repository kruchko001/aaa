package com.astra.server;

import com.astra.content.Content;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * What waits for a player outside the town: a battle that runs, attacks nobody has looked at, letters, rewards for friends, the alliance, and how far they are in the
 * live events. All of it is one question to the database, and one more while there are events, for all who ask at the same moment.
 *
 * <p>An ordinary action changes nothing of it. So the answer to one may repeat what this server has found out for the same player a short while ago; every regular look,
 * and every other request, asks anew. The indexes are named because MySQL, as long as it has not counted the battles again, takes the one of all that are settled.
 */
@Service
class Around {
    /** Of one player. {@code own}: by the number of the event. */
    record Seen(long at, long battle, int raids, int letters, int recruits, Api.Membership membership, Map<Long, Live.Own> own) {}

    private record Asked(long account, long now) {}

    private static final int LANES = 4;
    /** Nobody watches a regular look: it may wait longer for others than what a player has just done. */
    private static final int PATIENCE = 4;
    private static final int ABOUT_BYTES = 1_000;
    private static final long REMEMBERED_BYTES = 32L << 20;

    private final Live live;
    private final Clock clock;
    private final Content content;
    private final JdbcClient db;
    private final long rememberMs;
    private final String columns;
    private final String tables;
    private final Coach<Asked, Seen> coach;
    private final Coach<Asked, Map<Long, Live.Own>> events;
    private final Memory<Seen> seen = new Memory<>(REMEMBERED_BYTES, s -> ABOUT_BYTES);

    Around(JdbcClient db, Live live, Recruits recruits, Content content, Clock clock, AstraServer.Settings settings) {
        this.db = db;
        this.live = live;
        this.content = content;
        this.clock = clock;
        this.rememberMs = settings.rememberMs();
        this.tables = """
                AS q (id, at) LEFT JOIN alliance_member m ON m.account_id = q.id LEFT JOIN alliance a ON a.id = m.alliance_id LEFT JOIN war w ON w.id = a.war_id
                LEFT JOIN glory_claim c ON c.account_id = m.account_id
                LEFT JOIN war_side s ON s.alliance_id = a.id AND s.war_id = w.id
                LEFT JOIN war_member f ON f.war_id = s.war_id AND f.side = s.side AND f.account_id = m.account_id""";
        this.columns = """
                SELECT q.id, COALESCE((SELECT id FROM battle FORCE INDEX (ix_battle_attacker) WHERE attacker_id = q.id AND state = 'active' LIMIT 1), 0),
                  (SELECT COUNT(*) FROM battle FORCE INDEX (ix_battle_unseen) WHERE defender_id = q.id AND state = 'settled' AND seen = FALSE)
                  + (SELECT COUNT(*) FROM battle FORCE INDEX (ix_battle_host) WHERE host_id = q.id AND state = 'settled' AND seen = FALSE AND (kind = 'friendly' OR award IS NOT NULL)),
                  (%s), (%s),
                  a.id, a.name, a.emblem, a.xp, m.standing, a.search_size, w.state, w.planning_until, w.battle_until, f.attacks_used,
                  IF(m.standing > 0, (SELECT COUNT(*) FROM alliance_ask k WHERE k.alliance_id = a.id), 0),
                  (SELECT COUNT(*) FROM alliance_member o WHERE o.alliance_id = a.id AND o.call_open > 0 AND o.account_id <> m.account_id AND o.call_at > q.at - %d
                    AND COALESCE(CAST(JSON_EXTRACT(o.call_given, CONCAT('$."', m.account_id, '"')) AS SIGNED), 0) < %d), w.size,
                  (SELECT COUNT(*) FROM help h WHERE h.alliance_id = a.id AND h.account_id <> m.account_id AND h.ends_at > q.at
                    AND NOT EXISTS (SELECT 1 FROM help_given g WHERE g.help_id = h.id AND g.account_id = m.account_id)),
                  GREATEST(0, a.best_star - GREATEST(a.first_star, IF(c.gauntlet = a.gauntlet, c.star, 0)))
                FROM """.formatted(Letters.WAITING.replaceFirst("\\?", "q.id").replace("?", "q.at"), recruits.waiting().replace("?", "q.id"),
                content.alliances.callHours * 3_600_000L, content.alliances.donorMost) + " ";
        long gather = PATIENCE * settings.gatherMs();
        this.coach = new Coach<>(LANES, gather, this::read);
        this.events = new Coach<>(LANES, gather, all -> live.own(all.stream().map(Asked::account).toList(), clock.millis()));
    }

    private List<Seen> read(List<Asked> all) {
        List<Object> params = new ArrayList<>();
        all.forEach(q -> params.addAll(List.of(q.account, q.now)));
        for (int i = all.size(); i < Coach.rows(all.size()); i++) {
            params.addAll(List.of(0L, 0L));
        }
        Map<Long, Seen> found = new HashMap<>();
        db.sql(columns + Coach.table(all.size(), "?, ?") + " " + tables).params(params).query(r -> {
            found.put(r.getLong(1), new Seen(0, r.getLong(2), r.getInt(3), r.getInt(4), r.getInt(5), membership(r), Map.of()));
        });
        return all.stream().map(q -> found.get(q.account)).toList();
    }

    /** What this player's alliance means for the town, or null. */
    private Api.Membership membership(java.sql.ResultSet r) throws java.sql.SQLException {
        long alliance = r.getLong(6);
        if (alliance == 0) {
            return null;
        }
        String war = r.getString(12);
        int used = r.getInt(15);
        boolean fights = !r.wasNull();
        return new Api.Membership(alliance, r.getString(7), r.getInt(8), content.alliances.levelFor(r.getLong(9)), r.getInt(10), r.getInt(16), r.getInt(17),
                war != null ? war : r.getInt(11) > 0 ? "searching" : "", war == null ? 0 : war.equals("planning") ? r.getLong(13) : r.getLong(14),
                fights ? Math.max(0, Wars.attacks(content.alliances, r.getInt(18)) - used) : 0, r.getInt(19), r.getInt(20));
    }

    /** {@code recent}: what is known already is good enough, if it is not too old. */
    Seen look(long account, int era, boolean recent) {
        long now = clock.millis();
        Seen known = recent && rememberMs > 0 ? seen.get(account) : null;
        if (known != null && now - known.at < rememberMs) {
            return known;
        }
        CompletableFuture<Map<Long, Live.Own>> own = live.silent(era, now) ? null : events.later(new Asked(account, now));
        Seen s = coach.ask(new Asked(account, now));
        s = new Seen(now, s.battle, s.raids, s.letters, s.recruits, s.membership, own == null ? Map.of() : Coach.answer(own));
        if (rememberMs > 0) {
            seen.put(account, s);
        }
        return s;
    }

    /** Null without an alliance. */
    Api.Membership membership(long account) {
        return coach.ask(new Asked(account, clock.millis())).membership;
    }

    /** This player has done something that may have changed it. */
    void forget(long account) {
        seen.forget(account);
    }
}
