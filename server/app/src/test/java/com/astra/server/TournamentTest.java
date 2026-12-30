package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content.RewardDef;
import com.astra.rules.Glory;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The Tournament of Glory: a place that has to be defended, and that every gauntlet asks for anew. */
class TournamentTest extends OnServer {
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;

    @Autowired Tournament tournament;
    @Autowired Seasons seasons;
    @Autowired Wars wars;
    @Autowired AstraServer.Settings settings;
    private Glory ladder;

    @BeforeEach
    void aNewGauntlet() {
        ladder = new Glory(content);
        clock.now = seasons.begins(ladder.nextFrom(seasons.number(clock.now))) + HOUR;
        db.sql("UPDATE alliance SET search_size = 0, war_id = NULL, fades_at = 0").update(); // those of other tests stay out of it
        all(tournament::turnOne);
    }

    static long allianceOf(Player p) {
        return p.town().get("membership").get("id").asLong();
    }

    /** Of a war with fifteen on each side. */
    private static final int STAKE = 262;

    /** A World War of this alliance is over. */
    int war(Player p, String result, int mine, int theirs) {
        return war(p, result, STAKE, mine, theirs);
    }

    int war(Player p, String result, int stake, int mine, int theirs) {
        long id = allianceOf(p);
        return tx.execute(s -> {
            db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(id).query(Long.class).single();
            tournament.warBegins(id);
            return tournament.warEnds(id, result, stake, mine, theirs, clock.now);
        });
    }

    /** The alliance has climbed as high as this. */
    void has(Player p, int glory) {
        db.sql("UPDATE alliance SET glory = ?, best_star = ? WHERE id = ?").params(glory, ladder.star(glory), allianceOf(p)).update();
    }

    static int glory(Player p) {
        return p.get("/v1/alliance").body().get("row").get("glory").asInt();
    }

    static JsonNode view(Player p) {
        return p.get("/v1/alliance").body().get("glory");
    }

    static int waiting(Player p) {
        return p.town().get("membership").get("stars").asInt();
    }

    static Reply claim(Player p) {
        return p.post("/v1/glory/claim", Map.of("id", UUID.randomUUID().toString(), "event", 0, "what", ""));
    }

    /** What the stars from the first to the second bring in this currency. */
    long worth(int from, int to, int era, String what) {
        long sum = 0;
        for (int star = from; star <= to; star++) {
            RewardDef r = ladder.reward(star, era);
            sum += r.loot.getOrDefault(what, 0L);
        }
        return sum;
    }

    static List<String> kinds(Player p) {
        return board(p).findValuesAsText("kind");
    }

    @Test
    void winsBringStarsAndStarsRewardsForEverybody() {
        List<Player> us = alliance(3);
        Player a = us.get(0);
        Player b = us.get(1);
        JsonNode v = view(a);
        assertEquals(1_000, glory(a), "outside the tournament until the first win");
        assertEquals(List.of(0, 0, 0, 0), List.of(v.get("first").asInt(), v.get("best").asInt(), v.get("claimed").asInt(), v.get("streak").asInt()));
        assertEquals(seasons.begins(ladder.nextFrom(seasons.number(clock.now))), v.get("until").asLong());
        assertEquals(84 * DAY - HOUR, v.get("until").asLong() - clock.now);
        assertEquals("NOTHING_THERE", claim(a).code());

        assertEquals(0, war(a, "loss", 1_000, 1_000), "there is nothing to lose yet");
        assertEquals(181, war(a, "win", 1_000, 1_000));
        int first = ladder.star(1_181);
        assertEquals(first, ladder.star(glory(a)));
        assertEquals(first, waiting(a));
        long crowns = a.village().amount("crowns");
        Map<String, Object> once = Map.of("id", "stars-" + clock.now, "event", 0, "what", "");
        ok(a.post("/v1/glory/claim", once));
        ok(a.post("/v1/glory/claim", once));
        assertEquals(crowns + worth(1, first, rules.era(a.village()), "crowns"), a.village().amount("crowns"), "these stars, and only once");
        assertFalse(a.village().cargo.isEmpty());
        assertEquals(0, waiting(a));
        assertEquals("NOTHING_THERE", claim(a).code());

        // the second win in a row counts twice, but for a hundred
        assertEquals(262, war(a, "win", 1_181, 1_181));
        assertEquals(1_443, glory(a));
        assertEquals(2, view(a).get("streak").asInt());
        int best = ladder.star(1_443);
        assertEquals(4, best);
        assertEquals(best - first, waiting(a));
        assertEquals(best, waiting(b), "who has not claimed yet still can");

        // a draw changes nothing but the row of wins, a loss takes something, and what was reached stays rewarded
        assertEquals(0, war(a, "draw", 1_443, 9_000));
        assertEquals(0, view(a).get("streak").asInt());
        int lost = war(a, "loss", 1_443, 1_000);
        assertTrue(lost < 0);
        assertEquals(1_443 + lost, glory(a));
        assertEquals(best, view(a).get("best").asInt());
        assertEquals(best - first, waiting(a));

        // whoever joins later finds nothing waiting, and nobody is paid twice by changing alliances
        Player late = lord();
        ok(membership(late, "join", "target", allianceOf(a)));
        assertEquals(0, waiting(late));
        assertEquals("NOTHING_THERE", claim(late).code());
        crowns = b.village().amount("crowns");
        ok(claim(b));
        assertEquals(crowns + worth(1, best, rules.era(b.village()), "crowns"), b.village().amount("crowns"));
        ok(membership(b, "leave"));
        Player c = alliance(1).get(0);
        ok(membership(b, "join", "target", allianceOf(c)));
        war(c, "win", 1_000, 1_000);
        assertEquals(first, waiting(c));
        assertEquals(0, waiting(b), "these stars were rewarded in the other alliance");
        assertEquals("NOTHING_THERE", claim(b).code());
    }

    @Test
    void aGauntletEndsAndTheNextOneBegins() {
        List<Player> us = alliance(2);
        Player a = us.get(0);
        war(a, "win", 1_000, 1_000);
        war(a, "win", 1_181, 1_181);
        has(a, 2_786);
        int star = ladder.star(2_786);
        assertEquals(5, ladder.starsIn(star));
        ok(claim(a));
        db.sql("UPDATE alliance SET fades_at = 0 WHERE id = ?").param(allianceOf(a)).update(); // as in a war
        int before = db.sql("SELECT gauntlet FROM alliance WHERE id = ?").param(allianceOf(a)).query(Integer.class).single();
        assertFalse(tournament.turnOne());

        clock.now = view(a).get("until").asLong();
        assertTrue(tournament.turnOne());
        all(tournament::turnOne); // whoever is left of the other tests
        assertEquals(ladder.from(star - 2), glory(a), "two stars less, in the same division, and only once");
        assertEquals(before + 1, db.sql("SELECT gauntlet FROM alliance WHERE id = ?").param(allianceOf(a)).query(Integer.class).single());
        JsonNode v = view(a);
        assertEquals(List.of(star - 2, star - 2, star - 2, 0), List.of(v.get("first").asInt(), v.get("best").asInt(), v.get("claimed").asInt(), v.get("streak").asInt()));
        assertEquals("gauntlet", kinds(a).get(0));
        assertEquals(star - 2, board(a).get(0).get("n").asInt());
        assertEquals(0, waiting(us.get(1)), "what nobody claimed is lost");

        // the same stars are rewarded again
        war(a, "win", 2_000, 1_000, 1_000);
        assertTrue(waiting(a) > 0);
        assertEquals(waiting(a), waiting(us.get(1)));
        ok(claim(a));

        // without a new star it goes down a division
        clock.now = view(a).get("until").asLong();
        all(tournament::turnOne);
        int first = ladder.star(glory(a));
        assertEquals(1, ladder.division(first));
        war(a, "draw", 1_000, 1_000);
        clock.now = view(a).get("until").asLong();
        all(tournament::turnOne);
        assertEquals(1_161, glory(a));

        // without any war it begins again
        clock.now = seasons.begins(ladder.nextFrom(seasons.number(clock.now)) + 30);
        all(tournament::turnOne);
        assertEquals(1_000, glory(a));
        assertEquals(0, view(a).get("best").asInt());
    }

    @Test
    void withoutWarsGloryIsLost() {
        Player a = alliance(1).get(0);
        war(a, "win", 1_000, 1_000);
        has(a, 2_300);
        long fades = view(a).get("fadesAt").asLong();
        assertEquals(clock.now + 14 * DAY, fades);
        clock.now = fades - 1;
        assertFalse(tournament.fadeOne());
        clock.now = fades;
        assertTrue(tournament.fadeOne());
        assertFalse(tournament.fadeOne(), "only once");
        assertEquals(1_960, glory(a), "a little above where the division begins");
        assertEquals(0, view(a).get("fadesAt").asLong());
        assertTrue(kinds(a).contains("fades"), "a star that is lost is told");

        // after the next war there are fourteen days again
        tx.executeWithoutResult(s -> tournament.warBegins(allianceOf(a)));
        assertEquals(0, view(a).get("fadesAt").asLong());
        clock.forward(2 * DAY);
        assertFalse(tournament.fadeOne());
        war(a, "loss", 1_960, 2_000);
        assertEquals(clock.now + 14 * DAY, view(a).get("fadesAt").asLong());

        // in the lowest division everything is lost, and the next win begins anew
        has(a, 1_400);
        clock.forward(14 * DAY);
        assertTrue(tournament.fadeOne());
        assertEquals(1_000, glory(a));
    }

    /** War Day had just begun when the server was stopped, and it came back after its end: so nobody could attack. Barbarians do not make up for it when it is over, and nobody loses anything. */
    @Test
    void aWarDayThatNobodySaw() {
        Player a = alliance(1).get(0);
        war(a, "win", 1_000, 1_000);
        int before = glory(a);
        ok(membership(a, "search", "count", 1));
        clock.forward(settings.war().fallbackMs());
        assertTrue(wars.pairOne());
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        clock.forward(settings.war().battleMs());
        all(wars::barbarianAttack);
        all(wars::endOne);
        JsonNode war = a.get("/v1/war").body();
        assertEquals(0, war.get("attacks").size());
        assertEquals("draw", war.get("sides").get(war.get("side").asInt()).get("result").asText());
        assertEquals(before, glory(a));
    }

    /** From the search to the result: both sides are told what the war has changed. */
    @Test
    void aWorldWarMovesTheGloryOfBothSides() {
        List<Player> us = alliance(1);
        List<Player> them = alliance(1);
        Player a = us.get(0);
        Player b = them.get(0);
        war(b, "win", 1_000, 1_000);
        ok(membership(a, "search", "count", 1));
        ok(membership(b, "search", "count", 1));
        assertTrue(wars.pairOne());
        assertEquals(0, view(a).get("fadesAt").asLong(), "nothing fades while a war lasts");
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        a.greatArmy();
        fight(a, attack(a, 1).body());
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
        JsonNode war = a.get("/v1/war").body();
        int side = war.get("side").asInt();
        assertEquals("win", war.get("sides").get(side).get("result").asText());
        int stake = ladder.stake(2, rules.era(a.village()) + rules.era(b.village()));
        assertEquals(1_000 + ladder.worth("win", stake, 1_000, 1_181, 1), glory(a));
        assertEquals(glory(a) - 1_000, war.get("sides").get(side).get("gloryChange").asInt());
        assertEquals(1_181 + ladder.worth("loss", stake, 1_181, 1_000, 0), glory(b));
        assertEquals(glory(b) - 1_181, war.get("sides").get(1 - side).get("gloryChange").asInt());
        assertEquals(1, view(a).get("streak").asInt());
        assertEquals(clock.now + 14 * DAY, view(a).get("fadesAt").asLong());
        assertTrue(waiting(a) > 0);
    }
}
