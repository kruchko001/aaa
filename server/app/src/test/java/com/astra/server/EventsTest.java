package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content.RewardDef;
import com.astra.rules.Goods;
import com.astra.rules.Village;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Live events, seasons and what they bring, through the same door as the players. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "astra.sweep-ms=3600000")
@Import(OnServer.Setup.class)
class EventsTest extends OnServer {
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;
    private static int ratings = 200_000;

    @Autowired Live live;
    @Autowired Seasons seasons;

    @BeforeEach
    void noEvents() {
        db.sql("DELETE FROM live_event").update();
    }

    /** Somebody who wins every battle. */
    void strong(Player p) {
        p.greatArmy();
        p.edit(h -> {
            h.village.buildings.get(0).level = 7;
            if (rules.best(h.village, "mill") == 0) {
                house(h.village, "mill", 10);
                house(h.village, "market", 10);
            }
            h.village.resources.put("food", 100_000L);
        });
    }

    /** Finds a town of the seventh age that nobody else can find, and raids it. */
    JsonNode raid(Player p) {
        int rating = ratings += 5_000;
        Player victim = new Player();
        victim.edit(h -> {
            h.village.buildings.get(0).level = 7;
            for (String type : List.of("castle", "commandpost", "barracks", "tower", "mill")) {
                house(h.village, type, 1);
            }
            h.village.resources.put("food", 50_000L);
            h.village.resources.put("gold", 50_000L);
            h.rating = rating;
            h.shieldUntil = 0;
        });
        strong(p);
        p.edit(h -> {
            h.rating = rating;
            h.shieldUntil = 0;
            h.village.resources.merge("gold", (long) content.rules.searchCost.get(rules.era(h.village) - 1), Long::sum); // the fee
        });
        clock.forward(600_000);
        JsonNode offer = p.offer("");
        assertEquals("raid", offer.get("kind").asText());
        return fight(p, offer).get("outcome");
    }

    JsonNode event(Player p, String id) {
        for (JsonNode e : p.get("/v1/events").body()) {
            if (e.get("event").asText().equals(id)) {
                return e;
            }
        }
        throw new AssertionError("no event " + id);
    }

    Reply prize(Player p, String verb, long event, String what) {
        return p.post("/v1/event/" + verb, Map.of("id", UUID.randomUUID().toString(), "event", event, "what", what));
    }

    static List<String> names(JsonNode list) {
        return java.util.stream.StreamSupport.stream(list.spliterator(), false).map(JsonNode::asText).toList();
    }

    private static List<Village.Thing> drops(Player p) {
        return p.village().things.stream().filter(t -> t.brings.equals("supplydrop")).toList();
    }

    /** From the research: chests come down while an event runs, the first at once, and go with it; a building waits in the inventory and stands for its own time. */
    @Test
    void whatAnEventLeavesInTheTown() {
        Player me = new Player();
        strong(me);
        assertTrue(live.turn());
        long id = event(me, "storm").get("id").asLong();
        assertEquals(0, drops(me).size(), "it has not begun");
        clock.forward(content.events.countdownHours * HOUR);
        assertEquals(1, drops(me).size(), "one at once, and none from the event for alliances");
        assertEquals(1, drops(me).size());
        Village.Thing first = drops(me).get(0);
        assertEquals(event(me, "storm").get("until").asLong(), first.until);
        assertEquals("OK", me.act(me.action("work", "", 0, first.id, 0, 1)));
        assertFalse(me.village().cargo.isEmpty());
        assertEquals(0, drops(me).size());

        assertEquals(3, raid(me).get("goals").asInt(), "three times a hundred points");
        ok(prize(me, "claim", id, "f1"));
        assertEquals(1, me.village().bag.get("e-frenchconsulate"));
        me.edit(h -> {
            h.village.things.clear();
            h.village.buildings.removeIf(b -> !List.of("towncenter", "castle").contains(b.type));
        });
        assertEquals("OK", me.act(me.action("place", "frenchconsulate", 0, 21, 33, 1)));
        assertTrue(me.village().buildings.stream().anyMatch(b -> b.type.equals("frenchconsulate")));

        clock.forward(12 * HOUR);
        assertEquals(1, drops(me).size());
        clock.forward(12 * HOUR);
        assertEquals(2, drops(me).size());
        clock.forward(12 * HOUR);
        assertEquals(2, drops(me).size(), "never more than two");
        clock.forward(4 * 24 * HOUR);
        assertEquals(0, drops(me).size(), "they went with the event");
        clock.forward(3 * 24 * HOUR);
        assertTrue(me.village().buildings.stream().noneMatch(b -> b.type.equals("frenchconsulate")));
    }

    @Test
    void anEventFromTheCountdownToTheLastReward() {
        Player me = new Player();
        assertTrue(live.turn());
        assertFalse(live.turn(), "announced once");
        assertEquals(0, me.town().get("events").size(), "not before the Classical Age");
        assertEquals(0, me.get("/v1/events").body().size());
        strong(me);
        assertEquals(2, me.town().get("events").size(), "one in each lane");
        JsonNode e = event(me, "storm");
        long id = e.get("id").asLong();
        assertEquals("countdown", e.get("phase").asText());
        assertEquals("NOTHING_THERE", prize(me, "pass", id, "").code(), "it has not begun");
        assertEquals(0, raid(me).get("goals").asInt());

        clock.forward(content.events.countdownHours * HOUR);
        me.edit(h -> h.village.stock.clear());
        JsonNode outcome = raid(me);
        assertEquals(5, outcome.get("result").get("stars").asInt());
        assertEquals(3, outcome.get("goals").asInt(), "two for the Castle and the Command Post, one for the Barracks");
        e = event(me, "storm");
        assertEquals("active", e.get("phase").asText());
        assertEquals(2, e.get("counters").get("keeps").asInt());
        assertEquals(1, e.get("counters").get("camps").asInt());
        assertEquals(outcome.get("result").get("loot").get(0).asLong() + outcome.get("result").get("loot").get(1).asLong(), e.get("counters").get("looted").asLong());
        assertEquals(6 * (content.eras.get(6).bounty.get("food") + content.eras.get(6).bounty.get("gold")), e.get("targets").get(1).get(0).asLong(), "six bounties of one's own age");
        assertEquals(300, e.get("points").asInt());
        assertEquals(750, e.get("score").asInt());
        assertEquals(1, e.get("place").asInt());
        assertEquals(List.of("f0", "f1", "f2"), names(e.get("ready")));
        assertEquals(3, me.town().get("events").get(0).get("ready").asInt());

        // a step of the reward track
        long food = me.village().amount("food");
        Map<String, Object> once = Map.of("id", "claim-" + id, "event", id, "what", "f0");
        ok(me.post("/v1/event/claim", once));
        ok(me.post("/v1/event/claim", once));
        long prize = content.eras.get(6).bounty.get("food") * 3 / 2;
        assertEquals(food + prize, me.village().amount("food"), "one and a half bounties, and only once");
        assertEquals(prize, me.village().cargo.get("food"));
        assertEquals("NOTHING_THERE", prize(me, "claim", id, "f0").code());
        assertEquals("NOTHING_THERE", prize(me, "claim", id, "f3").code());
        assertEquals("NOTHING_THERE", prize(me, "claim", id, "p0").code(), "the paid row asks for the pass");

        // the Event Pass
        me.edit(h -> h.village.resources.put("crowns", 149L));
        assertEquals("NOT_ENOUGH", prize(me, "pass", id, "").code());
        me.edit(h -> h.village.resources.put("crowns", 160L));
        int before = rules.growth.sum(me.village(), "rate:gold", false);
        ok(prize(me, "pass", id, ""));
        assertEquals("ALREADY_DONE", prize(me, "pass", id, "").code());
        assertEquals(10, me.village().amount("crowns"));
        assertEquals(before + 30, rules.growth.sum(me.village(), "rate:gold", false));
        assertEquals(List.of("f1", "f2", "p0", "p1", "p2"), names(event(me, "storm").get("ready")));
        ok(prize(me, "claim", id, "p2"));
        assertEquals(25, me.village().amount("crowns"));

        // others look on
        Player other = new Player();
        strong(other);
        JsonNode ranks = other.get("/v1/events/" + id + "/ranks").body();
        assertEquals(750, ranks.get("all").get(0).get("score").asInt());
        assertFalse(ranks.get("all").get(0).get("mine").asBoolean());
        assertEquals(0, ranks.get("group").size(), "no group before the first battle");
        assertTrue(me.get("/v1/events/" + id + "/ranks").body().get("group").get(0).get("mine").asBoolean());

        // time is up: battles no longer count, places bring something, everything has to be claimed
        clock.forward(5 * DAY);
        assertEquals(before, rules.growth.sum(me.village(), "rate:gold", false), "the pass has ended with the event");
        assertEquals(0, raid(me).get("goals").asInt() - event(me, "front").get("points").asInt());
        e = event(me, "storm");
        assertEquals("claim", e.get("phase").asText());
        assertEquals(2, e.get("counters").get("keeps").asInt());
        assertEquals(List.of("f1", "f2", "group", "p0", "p1", "place"), names(e.get("ready")));
        long rubies = me.village().amount(Goods.RUBIES);
        ok(prize(me, "claim", id, "place"));
        assertEquals(rubies + 30, me.village().amount(Goods.RUBIES));
        assertEquals(1, me.village().bag.get("mythical-home"), "an artifact that nobody can craft");
        assertEquals("NOTHING_THERE", prize(other, "claim", id, "place").code());
        clock.forward(content.events.claimHours * HOUR);
        assertEquals("NOTHING_THERE", prize(me, "claim", id, "f1").code(), "what is not claimed is lost");
        assertEquals("NOTHING_THERE", prize(me, "claim", id, "all").code());
        assertTrue(live.turn());
        assertEquals("countdown", event(me, "quick").get("phase").asText(), "the next one of the lane");
        assertEquals(5, db.sql("SELECT COUNT(DISTINCT k.what) FROM ledger l JOIN JSON_TABLE(JSON_KEYS(l.amounts), '$[*]' COLUMNS (what VARCHAR(24) PATH '$')) k WHERE l.account_id = ? AND l.reason = 'event' AND JSON_EXTRACT(l.amounts, CONCAT('$.\"', k.what, '\"')) > 0").param(me.id)
                .query(Integer.class).single(), "food, gold, Crowns, Rubies and the artifact");
    }

    @Test
    void anAllianceWorksOnItsGoalsTogether() {
        List<Player> us = alliance(3);
        Player a = us.get(0);
        Player b = us.get(1);
        Player c = us.get(2);
        us.forEach(this::strong);
        live.turn();
        clock.forward(content.events.countdownHours * HOUR);
        int stars = raid(a).get("result").get("stars").asInt();
        stars += raid(b).get("result").get("stars").asInt();
        assertEquals(10, stars);
        JsonNode e = event(a, "front");
        long id = e.get("id").asLong();
        assertEquals(10, e.get("counters").get("stars").asInt());
        assertEquals(5, e.get("mine").get("stars").asInt());
        assertFalse(e.get("counters").has("defences"), "the second stage is not open yet");
        assertEquals(200, e.get("points").asInt());
        assertEquals(List.of("f0", "f1"), names(e.get("ready")));
        assertEquals(1, e.get("place").asInt());
        assertEquals(0, event(c, "front").get("ready").size(), "who has done nothing for it gets nothing");
        assertEquals(10, event(c, "front").get("counters").get("stars").asInt(), "but sees how far the others have come");
        ok(prize(a, "claim", id, "f0"));
        ok(prize(b, "claim", id, "f0"));

        // whoever leaves goes on working for the alliance they began with
        ok(membership(b, "leave"));
        clock.forward(48 * HOUR);
        raid(b);
        assertEquals(15, event(a, "front").get("counters").get("stars").asInt());
        assertTrue(event(a, "front").get("counters").get("defences").asInt() > 0);
        assertEquals(event(a, "front").get("counters"), event(b, "front").get("counters"));
        assertEquals(1, a.get("/v1/events/" + id + "/ranks").body().get("all").size());

        ok(prize(b, "claim", id, "all"));
        assertEquals(List.of(), names(event(b, "front").get("ready")), "everything that waits, in one go");
        assertEquals("NOTHING_THERE", prize(b, "claim", id, "all").code());
        assertTrue(names(event(a, "front").get("ready")).contains("f1"), "and only one's own");
    }

    /** An Event Pass bought in one alliance binds nobody to it: the first contribution does. */
    @Test
    void thePassBindsToNoAlliance() {
        Player a = alliance(1).get(0);
        Player b = alliance(1).get(0);
        Player c = lord();
        ok(membership(c, "join", "target", a.town().get("membership").get("id").asLong()));
        List.of(a, b, c).forEach(this::strong);
        live.turn();
        clock.forward(content.events.countdownHours * HOUR);
        c.edit(h -> h.village.resources.put("crowns", 1_000L));
        ok(prize(c, "pass", event(c, "front").get("id").asLong(), ""));
        ok(membership(c, "leave"));
        clock.forward(48 * HOUR);
        ok(membership(c, "join", "target", b.town().get("membership").get("id").asLong()));
        assertEquals(5, raid(c).get("result").get("stars").asInt());
        assertEquals(5, event(b, "front").get("counters").path("stars").asInt());
        assertEquals(0, event(a, "front").get("counters").path("stars").asInt());
    }

    /** What the nation adds to the loot counts in the campaign too, and where a raid wins no star. */
    @Test
    void theNationAddsToAllLoot() {
        Player me = new Player();
        strong(me);
        me.edit(h -> h.village.nation = "england");
        JsonNode outcome = fight(me, me.offer("fertile-crescent")).get("outcome");
        long loot = outcome.get("result").get("loot").get(0).asLong();
        assertTrue(loot > 0);
        assertEquals(loot * 15 / 100, outcome.get("bonus").path("food").asLong());
    }

    /** Nobody has to wait for anybody: allies who win at the same moment all count. */
    @Test
    void battlesOfAlliesAtTheSameTime() throws Exception {
        List<Player> us = alliance(6);
        live.turn();
        clock.forward(content.events.countdownHours * HOUR);
        Player one = us.get(0);
        strong(one);
        raid(one);
        long battle = db.sql("SELECT MAX(id) FROM battle WHERE attacker_id = ?").param(one.id).query(Long.class).single();
        com.astra.sim.BattleRecord record = json.readValue(db.sql("SELECT CONVERT(UNCOMPRESS(record) USING utf8mb4) FROM battle WHERE id = ?").param(battle).query(String.class).single(),
                com.astra.sim.BattleRecord.class);
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        together(6, () -> {
            Player p = us.get(next.getAndIncrement());
            return tx.execute(s -> {
                towns.lock(p.id);
                live.fought(p.id, 7, "war", com.astra.sim.Battle.fought(record, List.of()), 2, 0, clock.now);
                return seasons.fought(p.id, 7, one.id == p.id ? null : one.id, 7, 2, true, clock.now);
            });
        });
        assertEquals(5 + 12, event(one, "front").get("counters").get("stars").asInt());
    }

    // ------------------------------------------------------------------ seasons

    void nextSeason() {
        clock.now = (seasons.number(clock.now) + 1) * 28 * DAY + HOUR;
    }

    int fought(Player a, int era, Player b, int other, int stars, boolean war) {
        return tx.execute(s -> seasons.fought(a.id, era, b.id, other, stars, war, clock.now));
    }

    int triumph(Player p) {
        return db.sql("SELECT COALESCE(MAX(triumph), 0) FROM season_player WHERE season = ? AND account_id = ?").params(seasons.number(clock.now), p.id)
                .query(Integer.class).single();
    }

    @Test
    void triumphByAgeOnBothSides() {
        nextSeason();
        Player a = new Player();
        Player b = new Player();
        assertEquals(10, fought(a, 5, b, 5, 2, false));
        assertEquals(0, triumph(b), "nobody falls below zero");
        assertEquals(51, fought(a, 5, b, 8, 5, true), "a higher age is worth more, and a World War half as much again");
        assertEquals(-8, fought(a, 5, b, 5, 0, false));
        assertEquals(8, triumph(b), "a base that holds is worth something too");
        assertEquals(53, triumph(a));
        fought(a, 5, b, 5, 1, false);
        assertEquals(6, triumph(b));
        assertEquals(0, fought(a, 2, b, 5, 3, false), "it begins with the Bronze Age");
    }

    @Test
    void aSeasonFromTheFirstBattleToTheNextOne() {
        nextSeason();
        List<Player> us = alliance(3);
        Player me = us.get(0);
        assertEquals(23, raid(me).get("triumph").asInt(), "five stars against the same age");
        assertEquals(-8, fought(me, 7, new Player(), 7, 0, false));
        seasons.rankAll();
        JsonNode season = me.get("/v1/season").body();
        assertEquals("active", season.get("phase").asText());
        assertEquals(15, season.get("triumph").asInt());
        assertEquals(1, season.get("place").asInt());
        assertEquals(23, season.get("allianceTriumph").asInt(), "only what is won goes to the alliance");
        assertEquals(23, season.get("given").asInt());
        assertTrue(season.get("counts").asBoolean());
        assertEquals(List.of(7, 5), List.of(season.get("rank").asInt(), season.get("allianceRank").asInt()), "every rank up to the first");

        // ranks work for as long as they are held, that of the alliance for every member
        Village v = me.village();
        assertEquals(2 + 5 + 2 + 4, rules.growth.sum(v, "gathering", false));
        assertEquals(2 + 4, rules.growth.sum(us.get(1).village(), "gathering", false));
        assertEquals(0, rules.growth.sum(v, "gathering", true), "but not in a World War");
        assertEquals(7, me.town().get("season").get("rank").asInt());
        assertEquals("NOTHING_THERE", claimSeason(me).code(), "rewards wait for the last days");
        Player stronger = new Player();
        fought(stronger, 7, new Player(), 7, 5, false);
        seasons.rankAll();
        assertEquals(6, me.village().rank, "somebody else is first now");

        clock.now = (seasons.number(clock.now) + 1) * 28 * DAY - 2 * DAY;
        assertEquals("claim", me.town().get("season").get("phase").asText());
        assertEquals(2, me.town().get("season").get("ready").asInt());
        assertEquals(0, raid(me).get("triumph").asInt(), "nothing counts any more");
        long crowns = me.village().amount("crowns");
        RewardDef own = content.season.ranks.get(5).brings;
        RewardDef shared = content.season.allianceRanks.get(4).brings;
        me.edit(h -> h.village.buildings.removeIf(b -> b.type.equals("stronghold")));
        ok(claimSeason(me));
        assertEquals(crowns + shared.loot.get("crowns"), me.village().amount("crowns"), "there are troop tactics in the other one, and no Stronghold");
        assertEquals("CAPACITY", claimSeason(me).code());
        me.edit(h -> house(h.village, "stronghold", 5));
        ok(claimSeason(me));
        assertEquals(crowns + own.loot.get("crowns") + shared.loot.get("crowns"), me.village().amount("crowns"));
        assertEquals(own.items.get("t-greekfire"), me.village().inStock("t-greekfire"));
        assertEquals("NOTHING_THERE", claimSeason(me).code());
        assertEquals("NOTHING_THERE", claimSeason(us.get(1)).code(), "who has given nothing gets nothing");

        nextSeason();
        assertEquals(0, me.village().rank);
        assertEquals(0, rules.growth.sum(me.village(), "gathering", false));
        assertEquals(0, me.get("/v1/season").body().get("triumph").asInt());
    }

    Reply claimSeason(Player p) {
        return p.post("/v1/season/claim", Map.of("id", UUID.randomUUID().toString(), "event", 0, "what", ""));
    }

    // ------------------------------------------------------------------ peace, nations and alliances in battles

    @Test
    void aPeaceTreatyKeepsEverybodyOut() {
        Player p = new Player();
        p.edit(h -> {
            h.shieldUntil = 0;
            h.village.bag.put("p-short", 2);
        });
        assertEquals("OK", p.act(p.action("use", "p-short", 0, 0, 0, 1)));
        assertEquals(clock.now + 12 * HOUR, p.town().get("shieldUntil").asLong());
        assertEquals(0, p.town().get("village").get("truceMs").asLong());
        p.edit(h -> h.village.nation = "japan");
        assertEquals("TREATY_RUNS", p.act(p.action("use", "p-short", 0, 0, 0, 1)), "not while there is peace");
        assertEquals(1, p.village().bag.get("p-short"));
        clock.forward(12 * HOUR);
        assertEquals("OK", p.act(p.action("use", "p-short", 0, 0, 0, 1)));
        assertEquals(clock.now + 15 * HOUR, p.town().get("shieldUntil").asLong(), "a quarter longer");
        clock.forward(15 * HOUR);
        assertEquals("NOTHING_THERE", p.act(p.action("use", "p-short", 0, 0, 0, 1)));
    }

    @Test
    void nationsAndAlliancesAddToWhatIsWon() {
        Player me = new Player();
        me.edit(h -> h.village.nation = "england");
        assertFalse(me.village().victorious);
        JsonNode outcome = raid(me);
        assertTrue(me.village().victorious, "Germans strike harder from now on");
        long loot = outcome.get("result").get("loot").get(0).asLong();
        long league = content.rules.raid.bounty("food", outcome.get("result").get("stars").asInt(), 7, 7) + content.league(ratings).bonus.get("food");
        assertEquals(league + loot * 15 / 100, outcome.get("bonus").get("food").asLong(), "15 percent more than was taken");

        Player ally = alliance(1).get(0);
        assertEquals(1, goods(raid(ally)), "all stars always bring a diamond");
        ally.edit(h -> content.growth.subjects.stream().filter(s -> s.gives.stream().anyMatch(g -> g.kind.equals("goods:battle"))).forEach(s -> h.village.learned.put(s.id, 1)));
        assertEquals(2, goods(raid(ally)), "and one more for whoever has learned it");
        db.sql("UPDATE alliance SET xp = ? WHERE id = ?").params(content.alliances.levels.get(4), ally.town().get("membership").get("id").asLong()).update();
        JsonNode plunder = raid(ally);
        assertEquals(5, plunder.get("result").get("stars").asInt());
        assertEquals(3, goods(plunder), "whoever finds one with five stars finds three");
        ally.edit(h -> h.village.learned.clear());
        assertEquals(3, goods(raid(ally)), "learned or not");
    }

    /** How many trade goods a battle has brought. */
    private long goods(JsonNode outcome) {
        return content.currencies.stream().filter(c -> c.good).mapToLong(c -> outcome.get("bonus").path(c.id).asLong()).sum();
    }
}
