package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.TournamentDef;
import com.astra.rules.Glory;
import java.time.Clock;
import java.util.TreeMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Tournament of Glory: what wars bring, what time takes away, and which rewards for stars wait. The ladder itself is in
 * {@link Glory}. Whoever changes an alliance here has locked its row.
 */
@Component
public class Tournament {
    private static final long DAY = 86_400_000L;

    private record Standing(int glory, int streak, int gauntlet, int first, int best, long fadesAt, int wars) {}

    private final JdbcClient db;
    private final TournamentDef def;
    private final Seasons seasons;
    private final Glory ladder;
    private final Clock clock;
    private final Bell bell;

    Tournament(JdbcClient db, Content content, Seasons seasons, Clock clock, Bell bell) {
        this.bell = bell;
        this.db = db;
        this.def = content.alliances.tournament;
        this.seasons = seasons;
        this.ladder = new Glory(content);
        this.clock = clock;
    }

    private int gauntlet(long now) {
        return ladder.gauntlet(seasons.number(now));
    }

    private Standing standing(long alliance) {
        return db.sql("SELECT glory, streak, gauntlet, first_star, best_star, fades_at, gauntlet_wars FROM alliance WHERE id = ?").param(alliance)
                .query((r, n) -> new Standing(r.getInt(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getLong(6), r.getInt(7))).single();
    }

    private void news(long alliance, long now, String kind, int star) {
        db.sql("INSERT INTO alliance_news (alliance_id, at, kind, who, other, n) VALUES (?, ?, ?, '', '', ?)").params(alliance, now, kind, star).update();
        bell.alliance(alliance, Bell.BOARD);
    }

    // ------------------------------------------------------------------ gauntlets

    /** Brings an alliance into the gauntlet that runs now. For each one that has ended since, its glory falls once. */
    void bringUpToDate(long alliance, long now) {
        Standing s = standing(alliance);
        int current = gauntlet(now);
        if (s.gauntlet >= current) {
            return;
        }
        int glory = s.glory;
        boolean fresh = s.gauntlet == 0;
        if (!fresh) { // whoever has been away for longer has fought no war in the last one
            glory = ladder.fallen(glory, current - s.gauntlet > 1 ? 0 : s.wars, s.best - s.first);
        }
        int star = ladder.star(glory);
        db.sql("""
                UPDATE alliance SET glory = ?, streak = ?, gauntlet = ?, first_star = ?, best_star = ?, fades_at = ?,
                  gauntlet_wars = IF(war_id IS NULL, 0, 1) WHERE id = ?""") // a war that is under way belongs to both
                .params(glory, fresh ? s.streak : 0, current, star, star, fresh ? now + def.idleDays * DAY : s.fadesAt, alliance).update();
        if (!fresh) {
            news(alliance, now, "gauntlet", star);
        }
    }

    /** One alliance whose gauntlet is over. */
    @Transactional
    public boolean turnOne() {
        long now = clock.millis();
        Long alliance = db.sql("SELECT id FROM alliance WHERE gauntlet < ? LIMIT 1 FOR UPDATE SKIP LOCKED").param(gauntlet(now)).query(Long.class).optional().orElse(null);
        if (alliance == null) {
            return false;
        }
        bringUpToDate(alliance, now);
        return true;
    }

    /** One alliance that has not begun a war for too long falls to where its division begins, once. */
    @Transactional
    public boolean fadeOne() {
        long now = clock.millis();
        Long alliance = db.sql("SELECT id FROM alliance WHERE fades_at BETWEEN 1 AND ? ORDER BY fades_at LIMIT 1 FOR UPDATE SKIP LOCKED").param(now)
                .query(Long.class).optional().orElse(null);
        if (alliance == null) {
            return false;
        }
        bringUpToDate(alliance, now);
        Standing s = standing(alliance);
        int glory = ladder.faded(s.glory);
        db.sql("UPDATE alliance SET glory = ?, fades_at = 0 WHERE id = ?").params(glory, alliance).update();
        if (ladder.star(glory) < ladder.star(s.glory)) {
            news(alliance, now, "fades", ladder.star(glory));
        }
        return true;
    }

    // ------------------------------------------------------------------ World Wars

    /** What a war with so many people on both sides together is about. */
    int stake(int people, int eras) {
        return ladder.stake(people, eras);
    }

    /** While a war lasts nothing fades. */
    void warBegins(long alliance) {
        db.sql("UPDATE alliance SET fades_at = 0, gauntlet_wars = gauntlet_wars + 1 WHERE id = ?").param(alliance).update();
    }

    /** What an outcome changes for an alliance that has so much glory now and has won so many wars in a row; it can have less now than when the war began, which is what {@code mine} and {@code theirs} are about. */
    int change(String result, int stake, int glory, int mine, int theirs, int streak) {
        return Math.max(Math.min(glory, ladder.from(1)) - glory, ladder.worth(result, stake, mine, theirs, result.equals("win") ? streak + 1 : 0));
    }

    /** Books the outcome: win, draw or loss, with what the war was about and the glory both sides had when it began. Returns what it changed. */
    int warEnds(long alliance, String result, int stake, int mine, int theirs, long now) {
        bringUpToDate(alliance, now);
        Standing s = standing(alliance);
        int change = change(result, stake, s.glory, mine, theirs, s.streak);
        db.sql("UPDATE alliance SET glory = ?, streak = ?, best_star = GREATEST(best_star, ?), fades_at = ? WHERE id = ?")
                .params(s.glory + change, result.equals("win") ? s.streak + 1 : 0, ladder.star(s.glory + change), now + def.idleDays * DAY, alliance).update();
        return change;
    }

    // ------------------------------------------------------------------ rewards for stars

    /** Whoever joins finds the rewards claimed that were earned without them. Nobody gets the same one twice in a gauntlet. */
    void joins(long account, long alliance, long now) {
        bringUpToDate(alliance, now);
        Standing s = standing(alliance);
        claimed(account, s.gauntlet, s.best);
    }

    private void claimed(long account, int gauntlet, int star) {
        db.sql("""
                INSERT INTO glory_claim (account_id, gauntlet, star) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE star = IF(gauntlet = VALUES(gauntlet), GREATEST(star, VALUES(star)), VALUES(star)), gauntlet = VALUES(gauntlet)""")
                .params(account, gauntlet, star).update();
    }

    /** What waits for a member: every star the alliance has reached in this gauntlet and the member has not claimed. */
    private record Waiting(int gauntlet, int after, int best) {}

    private Waiting waiting(long account) {
        return db.sql("""
                SELECT a.gauntlet, GREATEST(a.first_star, IF(c.gauntlet = a.gauntlet, c.star, 0)), a.best_star
                FROM alliance_member m JOIN alliance a ON a.id = m.alliance_id LEFT JOIN glory_claim c ON c.account_id = m.account_id WHERE m.account_id = ?""")
                .param(account).query((r, n) -> new Waiting(r.getInt(1), r.getInt(2), r.getInt(3))).optional().orElse(new Waiting(0, 0, 0));
    }

    /** Marks everything that waits as claimed and returns it, by star. The town is locked by the caller. */
    TreeMap<Integer, RewardDef> claim(long account, int era) {
        Waiting w = waiting(account);
        TreeMap<Integer, RewardDef> all = new TreeMap<>();
        for (int star = w.after + 1; star <= w.best; star++) {
            all.put(star, ladder.reward(star, era));
        }
        if (!all.isEmpty()) {
            claimed(account, w.gauntlet, w.best);
        }
        return all;
    }

    /** What a member can see of it. */
    Api.Glory view(long account, long alliance, long now) {
        Standing s = standing(alliance);
        Waiting w = waiting(account);
        return new Api.Glory(s.first, s.best, w.after, s.streak, seasons.begins(ladder.nextFrom(seasons.number(now))), s.fadesAt);
    }
}
