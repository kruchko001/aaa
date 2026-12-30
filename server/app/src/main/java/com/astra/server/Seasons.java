package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.RankDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.SeasonDef;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The seasonal leaderboard: Triumph for battles won and lost, on both sides. One's own rank and that of the alliance give
 * bonuses for as long as they are held. A season is a fixed number of days counted from the calendar, so nobody has to begin
 * or end it. In its last days nothing counts any more: the ranks are counted one last time, and then the final rewards can be claimed.
 */
@Component
public class Seasons {
    private static final long DAY = 86_400_000L;
    private static final int LISTED = 50;
    static final int OWN = 1;
    static final int ALLIANCE = 2;
    /** So long after the last battle that counts everybody has written down what theirs has brought. */
    private static final long BOOKED_MS = 5_000;

    private final JdbcClient db;
    private final SeasonDef def;
    private final Clock clock;
    private final Boards boards;
    private final TransactionTemplate together;
    /** The last season known to be ranked for good. */
    private volatile int over = -1;

    Seasons(JdbcClient db, Content content, Clock clock, Boards boards, TransactionTemplate together) {
        this.boards = boards;
        this.together = together;
        this.db = db;
        this.def = content.season;
        this.clock = clock;
    }

    int number(long now) {
        return (int) (now / (def.days * DAY));
    }

    long begins(int season) {
        return season * (long) def.days * DAY;
    }

    /** From when on the rewards can be claimed. */
    private long rewards(int season) {
        return begins(season + 1) - def.claimDays * DAY;
    }

    boolean active(long now) {
        return now < rewards(number(now));
    }

    /** Whether the ranks are final. Only then the rewards can be claimed, so that everybody gets them for the same ones. */
    private boolean claiming(long now) {
        int season = number(now);
        if (!active(now) && over != season && db.sql("SELECT COUNT(*) FROM season_over WHERE season = ?").param(season).query(Integer.class).single() > 0) {
            over = season;
        }
        return !active(now) && over == season;
    }

    private long until(long now) {
        return claiming(now) ? begins(number(now) + 1) : rewards(number(now));
    }

    // ------------------------------------------------------------------ Triumph

    private record Change(long account, int triumph) {}

    /** What a battle has changed for both sides. */
    record Booked(int attacker, int defender) {}

    static final Booked NOTHING = new Booked(0, 0);

    /** 0 if the other side is of a higher age, 1 if of the same, 2 if of a lower one. */
    private static int against(int mine, int theirs) {
        return theirs > mine ? 0 : theirs == mine ? 1 : 2;
    }

    /** Books a battle between two players for both sides. */
    Booked fought(long attacker, int attackerEra, Long defender, int defenderEra, int stars, boolean war, long now) {
        if (!active(now)) {
            return NOTHING;
        }
        int first = against(attackerEra, defenderEra);
        int second = against(defenderEra, attackerEra);
        int won = stars > 0 ? def.attack.get(stars - 1).get(first) : -def.attackLost.get(first);
        int other = stars == 0 ? def.defence.get(second) : -def.defenceLost.get(stars - 1).get(second);
        List<Change> changes = new ArrayList<>();
        if (attackerEra >= def.era) {
            changes.add(new Change(attacker, war && won > 0 ? won * (100 + def.warPercent) / 100 : won));
        }
        if (defender != null && defenderEra >= def.era) {
            changes.add(new Change(defender, war && other > 0 ? other * (100 + def.warPercent) / 100 : other));
        }
        changes.sort((a, b) -> Long.compare(a.account, b.account)); // always in the same order, so that two battles never wait for each other
        Map<Long, Integer> shares = new TreeMap<>();
        int mine = 0;
        int theirs = 0;
        for (Change c : changes) {
            int got = book(c, shares, now);
            mine = c.account == attacker ? got : mine;
            theirs = c.account == attacker ? theirs : got;
        }
        shares.forEach((alliance, n) -> db.sql("""
                INSERT INTO season_alliance (season, alliance_id, triumph, reached_at) VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE triumph = triumph + VALUES(triumph), reached_at = VALUES(reached_at), away = FALSE""").params(number(now), alliance, n, now).update());
        return new Booked(mine, theirs);
    }

    /** What is won counts for the alliance as well, if it is the one the season was begun with; what is lost does not. */
    private int book(Change c, Map<Long, Integer> shares, long now) {
        int season = number(now);
        Long alliance = db.sql("SELECT alliance_id FROM alliance_member WHERE account_id = ?").param(c.account).query(Long.class).optional().orElse(null);
        // not IGNORE: the row has to be ours at once, or two battles with the same defender would wait for each other
        db.sql("INSERT INTO season_player (season, account_id, alliance_id, reached_at) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE season = VALUES(season)")
                .params(season, c.account, alliance, now).update();
        record Row(int triumph, Long alliance) {}
        Row row = db.sql("SELECT triumph, alliance_id FROM season_player WHERE season = ? AND account_id = ? FOR UPDATE").params(season, c.account).query((r, n) -> {
            int triumph = r.getInt(1);
            long id = r.getLong(2);
            return new Row(triumph, r.wasNull() ? null : id);
        }).single();
        int change = Math.max(-row.triumph, c.triumph);
        Long home = row.alliance != null ? row.alliance : alliance;
        int share = change > 0 && home != null && home.equals(alliance) ? change : 0;
        if (share > 0) {
            shares.merge(home, share, Integer::sum);
        }
        db.sql("UPDATE season_player SET triumph = ?, given = given + ?, alliance_id = ?, reached_at = ? WHERE season = ? AND account_id = ?")
                .params(row.triumph + change, share, home, now, season, c.account).update();
        return change;
    }

    // ------------------------------------------------------------------ ranks

    /** How many ranks somebody on this place has reached. */
    static int step(List<RankDef> ranks, int place) {
        return place == 0 ? 0 : (int) ranks.stream().filter(r -> place <= r.place).count();
    }

    private void rank(String table, String who, String best, List<RankDef> ranks, int season) {
        Map<Long, Integer> steps = new TreeMap<>(); // by rising id, as everybody else who takes several of these rows
        List<Long> order = db.sql(best).params(season, ranks.get(0).place).query(Long.class).list();
        for (int i = 0; i < order.size(); i++) {
            steps.put(order.get(i), step(ranks, i + 1));
        }
        db.sql("SELECT " + who + ", step FROM " + table + " WHERE season = ? AND step > 0" + (table.equals("season_alliance") ? " AND away = FALSE" : "")).param(season).query(r -> {
            if (steps.getOrDefault(r.getLong(1), 0) == r.getInt(2)) {
                steps.remove(r.getLong(1));
            } else {
                steps.putIfAbsent(r.getLong(1), 0);
            }
        });
        // each on its own: a battle that is being settled never waits for all of them
        steps.forEach((id, step) -> db.sql("UPDATE " + table + " SET step = ? WHERE season = ? AND " + who + " = ?").params(step, season, id).update());
    }

    /**
     * Brings all ranks up to date. Called again and again; what has not changed is not written. Once no more battles count it does so one last time, however late, and
     * then they stay: whoever joins or leaves an alliance now takes no reward from anybody.
     */
    public boolean rankAll() {
        long now = clock.millis();
        int season = number(now);
        if (active(now)) {
            rank(season);
        } else if (now >= rewards(season) + BOOKED_MS && !claiming(now)) {
            together.executeWithoutResult(s -> { // of several servers the first one writes the row, and the others wait here until it is done
                if (db.sql("INSERT IGNORE INTO season_over (season, at) VALUES (?, ?)").params(season, now).update() > 0) {
                    rank(season);
                }
            });
        }
        return false;
    }

    private void rank(int season) {
        rank("season_player", "account_id", "SELECT account_id FROM season_player WHERE season = ? AND triumph > 0 ORDER BY triumph DESC, reached_at, account_id LIMIT ?",
                def.ranks, season);
        rank("season_alliance", "alliance_id", """
                SELECT s.alliance_id FROM season_alliance s JOIN alliance a ON a.id = s.alliance_id
                WHERE s.season = ? AND s.triumph > 0 AND a.members >= %d ORDER BY s.triumph DESC, s.reached_at, s.alliance_id LIMIT ?""".formatted(def.members),
                def.allianceRanks, season);
    }

    void tidy(long now) {
        db.sql("DELETE FROM season_player WHERE season < ? LIMIT 1000").param(number(now) - 1).update();
        db.sql("DELETE FROM season_alliance WHERE season < ? LIMIT 1000").param(number(now) - 1).update();
        db.sql("DELETE FROM season_over WHERE season < ?").param(number(now) - 1).update();
    }

    // ------------------------------------------------------------------ rewards and looking

    record Own(int triumph, Long alliance, int given, int step, int claimed, long reachedAt) {}

    private Own own(int season, long account, boolean lock) {
        return db.sql("SELECT triumph, alliance_id, given, step, claimed, reached_at FROM season_player WHERE season = ? AND account_id = ?" + (lock ? " FOR UPDATE" : ""))
                .params(season, account).query((r, n) -> {
                    int triumph = r.getInt(1);
                    long id = r.getLong(2);
                    return new Own(triumph, r.wasNull() ? null : id, r.getInt(3), r.getInt(4), r.getInt(5), r.getLong(6));
                }).optional().orElse(new Own(0, null, 0, 0, 0, 0));
    }

    private int allianceStep(int season, Long alliance) {
        return alliance == null ? 0 : db.sql("SELECT step FROM season_alliance WHERE season = ? AND alliance_id = ?").params(season, alliance)
                .query(Integer.class).optional().orElse(0);
    }

    /** What the ranks bring in the end, by the bit that marks it as claimed. Nothing before the last days. */
    private Map<Integer, RewardDef> ready(int season, Own own, long now) {
        Map<Integer, RewardDef> all = new TreeMap<>();
        if (!claiming(now)) {
            return all;
        }
        if (own.step > 0 && (own.claimed & OWN) == 0) {
            all.put(OWN, def.ranks.get(own.step - 1).brings);
        }
        int together = own.given > 0 && (own.claimed & ALLIANCE) == 0 ? allianceStep(season, own.alliance) : 0;
        if (together > 0) {
            all.put(ALLIANCE, def.allianceRanks.get(together - 1).brings);
        }
        return all;
    }

    /** The rewards that wait for this player. The row stays locked until they are marked. */
    Map<Integer, RewardDef> claimable(long account, long now) {
        int season = number(now);
        return ready(season, own(season, account, true), now);
    }

    void claimed(long account, int bits, long now) {
        db.sql("UPDATE season_player SET claimed = claimed | ? WHERE season = ? AND account_id = ?").params(bits, number(now), account).update();
    }

    /** From this age on a town takes part. A younger one that has fought in this season, when it still began earlier, keeps what it has until the season is over. */
    boolean open(Own own, int era) {
        return era >= def.era || own.reachedAt > 0;
    }

    /** What the town has to know. */
    Api.SeasonSign sign(Own own, int era, long now) {
        if (!open(own, era)) {
            return null;
        }
        return new Api.SeasonSign(claiming(now) ? Live.CLAIM : Live.ACTIVE, until(now), own.triumph, own.step, ready(number(now), own, now).size());
    }

    private record Line(String name, int points, long who) {}

    /** One of the lists that are the same for everybody, with a mark at whoever asks. */
    private List<Api.Placed> best(String board, String sql, long me, Object... params) {
        List<Line> lines = boards.get(board, () -> db.sql(sql).params(params).query((r, n) -> new Line(r.getString(1), r.getInt(2), r.getLong(3))).list());
        return IntStream.range(0, lines.size()).mapToObj(i -> new Api.Placed(i + 1, lines.get(i).name, lines.get(i).points, lines.get(i).who == me)).toList();
    }

    Api.Season view(long account, long now) {
        int season = number(now);
        Own own = own(season, account, false);
        int place = own.triumph == 0 ? 0 : Boards.place(db, "SELECT 1 FROM season_player WHERE season = ? AND (triumph > ? OR triumph = ? AND reached_at < ?)",
                season, own.triumph, own.triumph, own.reachedAt);
        record Mine(long id, String name, int members) {}
        Mine home = db.sql("SELECT a.id, a.name, a.members FROM alliance_member m JOIN alliance a ON a.id = m.alliance_id WHERE m.account_id = ?").param(account)
                .query((r, n) -> new Mine(r.getLong(1), r.getString(2), r.getInt(3))).optional().orElse(new Mine(0, "", 0));
        List<Api.Placed> players = best("season players", """
                SELECT a.name, p.triumph, p.account_id FROM season_player p JOIN account a ON a.id = p.account_id
                WHERE p.season = ? AND p.triumph > 0 ORDER BY p.triumph DESC, p.reached_at, p.account_id LIMIT ?""", account, season, LISTED);
        List<Api.Placed> alliances = best("season alliances", """
                SELECT a.name, s.triumph, a.id FROM season_alliance s JOIN alliance a ON a.id = s.alliance_id
                WHERE s.season = ? AND s.triumph > 0 AND s.step > 0 ORDER BY s.triumph DESC, s.reached_at, s.alliance_id LIMIT ?""", home.id, season, LISTED);
        int together = db.sql("SELECT triumph FROM season_alliance WHERE season = ? AND alliance_id = ?").params(season, home.id).query(Integer.class).optional().orElse(0);
        boolean counts = home.id != 0 && (own.alliance == null || own.alliance == home.id);
        return new Api.Season(season, claiming(now) ? Live.CLAIM : Live.ACTIVE, until(now), own.triumph, place, own.step, home.name, together,
                allianceStep(season, home.id), own.given, counts, home.members, ready(season, own, now).size(), players, alliances);
    }
}
