package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content.RewardDef;
import com.astra.rules.Goods;
import com.astra.rules.Village;
import com.astra.sim.Order;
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
    private static int ratings = 400_000; // RaidTest has those from 200,000 on: both may play in one world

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
        long prize = content.eras.get(6).wage.get("food") * 3 / 2;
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
        assertEquals(2, event(a, "front").get("counters").get("defences").asInt(), "the tower and the Castle");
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
        return tx.execute(s -> seasons.fought(a.id, era, b.id, other, stars, war, clock.now)).attacker();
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
        assertEquals(60, fought(a, 5, b, 5, 2, false));
        assertEquals(0, triumph(b), "nobody falls below zero");
        assertEquals(315, fought(a, 5, b, 8, 5, true), "a higher age is worth more, and a World War half as much again");
        assertEquals(-50, fought(a, 5, b, 5, 0, false), "from the research");
        assertEquals(50, triumph(b), "whoever holds out gets what the attacker loses");
        assertEquals(-50, fought(a, 5, b, 8, 0, true), "in a World War as well");
        assertEquals(60 + 315 - 50 - 50, triumph(a));
        fought(a, 5, b, 5, 1, false);
        assertEquals(50 + 45 - 10, triumph(b));
        Player c = new Player();
        fought(c, 5, b, 5, 1, false);
        assertEquals(-45, fought(c, 5, b, 5, 0, false), "no more than there was");
        assertEquals(0, fought(a, 4, b, 5, 3, false), "it begins with the Classical Age");
        Player young = new Player();
        fought(a, 5, young, 4, 0, false);
        assertEquals(0, triumph(young), "for those who are attacked too");
    }

    /** Seasons once began two ages earlier. Such a town keeps what it has until this one is over, and wins nothing more. */
    @Test
    void aSeasonBeginsWithTheClassicalAge() {
        nextSeason();
        List<Player> us = alliance(4);
        Player old = us.get(0);
        Player young = us.get(1);
        Player member = us.get(2);
        Player late = us.get(3);
        fought(old, 5, new Player(), 5, 5, false);
        fought(young, 5, new Player(), 5, 3, false); // as if it had won this before, in the fourth age
        seasons.rankAll();
        member.edit(h -> h.village.allianceRank = 5); // and this one had a share of the alliance's rank
        assertEquals(90, young.town().get("season").get("triumph").asInt());
        assertEquals(List.of(6, 5), List.of(young.village().rank, young.village().allianceRank));
        assertEquals(List.of(0, 5), List.of(member.village().rank, member.village().allianceRank));
        assertTrue(member.town().get("season").isNull());
        assertEquals(0, late.village().allianceRank);
        assertEquals(0, fought(young, 4, new Player(), 4, 5, false));
        late.edit(h -> h.village.buildings.get(0).level = 5);
        assertEquals(5, late.village().allianceRank, "now it has reached the age");
        assertEquals(0, late.town().get("season").get("triumph").asInt());

        nextSeason();
        fought(old, 5, new Player(), 5, 5, false);
        assertEquals(List.of(0, 0), List.of(young.village().allianceRank, member.village().allianceRank));
        seasons.rankAll();
        assertEquals(List.of(0, 0, 5), List.of(young.village().allianceRank, member.village().allianceRank, late.village().allianceRank));
        assertTrue(young.town().get("season").isNull());
    }

    /** Each side reads in its Battle Log what the season has brought it, and which stars there were besides those for the damage. */
    @Test
    void theLogTellsOfStarsAndTriumph() {
        nextSeason();
        Player[] r = rivals(ratings += 5_000);
        r[1].edit(h -> h.village.buildings.get(0).level = 7);
        fought(r[1], 7, new Player(), 6, 1, false);
        strong(r[0]);
        JsonNode won = fight(r[0], r[0].offer("")).get("outcome");
        assertEquals(content.rules.mostStars(), won.get("result").get("stars").asInt(), "the test needs all stars");
        JsonNode mine = r[0].get("/v1/battles").body().get(0);
        JsonNode theirs = r[1].get("/v1/battles").body().get(0);
        assertEquals(145, mine.get("triumph").asInt());
        assertEquals(-20, theirs.get("triumph").asInt(), "no more than there was");
        for (JsonNode entry : List.of(mine, theirs)) {
            assertTrue(entry.get("quick").asBoolean() && entry.get("coreFelled").asBoolean());
        }

        Player[] s = rivals(ratings += 5_000);
        s[1].edit(h -> h.village.buildings.get(0).level = 7);
        fought(s[0], 7, new Player(), 7, 5, false);
        strong(s[0]);
        JsonNode offer = s[0].offer("");
        assertEquals("raid", offer.get("kind").asText());
        start(s[0], offer);
        clock.forward(190_000);
        ok(s[0].post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0,
                List.of(new Order(1, Order.DEPLOY, 0, 500, 500), new Order(5, Order.RETREAT, 0, 0, 0)), null)));
        mine = s[0].get("/v1/battles").body().get(0);
        theirs = s[1].get("/v1/battles").body().get(0);
        assertEquals(List.of(-50, 50), List.of(mine.get("triumph").asInt(), theirs.get("triumph").asInt()));
        assertFalse(mine.has("quick") || mine.has("coreFelled"), "what was not won costs no room");
    }

    @Test
    void aSeasonFromTheFirstBattleToTheNextOne() {
        nextSeason();
        List<Player> us = alliance(3);
        Player me = us.get(0);
        assertEquals(145, raid(me).get("triumph").asInt(), "five stars against the same age");
        fought(me, 7, new Player(), 7, 5, false);
        fought(me, 7, new Player(), 7, 5, false);
        assertEquals(-50, fought(me, 7, new Player(), 7, 0, false));
        seasons.rankAll();
        JsonNode season = me.get("/v1/season").body();
        assertEquals("active", season.get("phase").asText());
        assertEquals(3 * 145 - 50, season.get("triumph").asInt());
        assertEquals(1, season.get("place").asInt());
        assertEquals(3 * 145, season.get("allianceTriumph").asInt(), "only what is won goes to the alliance");
        assertEquals(3 * 145, season.get("given").asInt());
        assertTrue(season.get("counts").asBoolean());
        assertEquals(List.of(7, 5), List.of(season.get("rank").asInt(), season.get("allianceRank").asInt()), "every rank up to the first");

        // ranks work for as long as they are held, that of the alliance for every member
        Village v = me.village();
        assertEquals(2 + 5 + 2 + 4, rules.growth.sum(v, "gathering", false));
        us.get(1).edit(h -> h.village.buildings.get(0).level = 5);
        assertEquals(2 + 4, rules.growth.sum(us.get(1).village(), "gathering", false));
        assertEquals(0, rules.growth.sum(v, "gathering", true), "but not in a World War");
        assertEquals(7, me.town().get("season").get("rank").asInt());
        assertEquals("NOTHING_THERE", claimSeason(me).code(), "rewards wait for the last days");
        Player stronger = new Player();
        for (int i = 0; i < 3; i++) {
            fought(stronger, 7, new Player(), 7, 5, false);
        }
        seasons.rankAll();
        assertEquals(6, me.village().rank, "somebody else is first now");

        clock.now = (seasons.number(clock.now) + 1) * 28 * DAY - 2 * DAY;
        assertEquals("active", me.town().get("season").get("phase").asText(), "until the ranks have been counted for the last time");
        assertEquals("NOTHING_THERE", claimSeason(me).code());
        seasons.rankAll();
        assertEquals("claim", me.town().get("season").get("phase").asText());
        assertEquals(2, me.town().get("season").get("ready").asInt());
        assertEquals(0, raid(me).get("triumph").asInt(), "nothing counts any more");
        long crowns = me.village().amount("crowns");
        RewardDef own = content.season.ranks.get(5).brings;
        RewardDef shared = content.season.allianceRanks.get(4).brings;
        me.edit(h -> h.village.buildings.removeIf(b -> b.type.equals("stronghold")));
        ok(claimSeason(me));
        assertEquals(crowns + own.loot.get("crowns") + shared.loot.get("crowns"), me.village().amount("crowns"));
        assertEquals(own.items.get("glory-b"), me.village().bag.get("glory-b"), "armies come in a chest: nobody needs a Stronghold before it is opened");
        assertEquals("NOTHING_THERE", claimSeason(me).code());
        assertEquals("NOTHING_THERE", claimSeason(us.get(1)).code(), "who has given nothing gets nothing");

        nextSeason();
        assertEquals(0, me.village().rank);
        assertEquals(0, rules.growth.sum(me.village(), "gathering", false));
        assertEquals(0, me.get("/v1/season").body().get("triumph").asInt());
    }

    /** What the rank of an alliance brings is for those who have begun the season with it, and for those who have not begun it at all. */
    @Test
    void theRankOfAnAllianceIsForThoseWhoBeganWithIt() {
        nextSeason();
        List<Player> us = alliance(3);
        long home = us.get(0).town().get("membership").get("id").asLong();
        Player moves = alliance(1).get(0);
        raid(moves);
        ok(membership(moves, "leave"));
        Player fresh = lord();
        List.of(us.get(1), fresh).forEach(p -> p.edit(h -> h.village.buildings.get(0).level = 5)); // the age at which a town takes part
        raid(us.get(0));
        clock.forward(48 * HOUR);
        ok(membership(moves, "join", "target", home));
        ok(membership(fresh, "join", "target", home));
        seasons.rankAll();
        assertEquals(List.of(5, 5, 0), java.util.stream.Stream.of(us.get(1), fresh, moves).map(p -> p.village().allianceRank).toList());
        assertFalse(moves.get("/v1/season").body().get("counts").asBoolean(), "and what they win does not go to it either");
    }

    private int step(String table, String who, long id) {
        return db.sql("SELECT step FROM " + table + " WHERE season = ? AND " + who + " = ?").params(seasons.number(clock.now), id).query(Integer.class).single();
    }

    private int ready(Player p) {
        return p.town().get("season").get("ready").asInt();
    }

    /** The final rewards are the same for everybody: the ranks are counted once more when no battle counts any longer, by one server, and nobody changes them by coming or leaving. */
    @Test
    void theRanksStayOnceTheRewardsCanBeClaimed() throws Exception {
        nextSeason();
        List<Player> us = alliance(4);
        long home = us.get(0).town().get("membership").get("id").asLong();
        for (Player p : us.subList(0, 3)) {
            fought(p, 7, new Player(), 7, 5, false);
            p.edit(h -> house(h.village, "stronghold", 5)); // room for everything
        }
        Player other = lord();
        long ends = (seasons.number(clock.now) + 1) * 28 * DAY - 3 * DAY;
        clock.now = ends - 1;
        seasons.rankAll();
        assertEquals(5, step("season_alliance", "alliance_id", home));
        fought(other, 7, new Player(), 7, 5, false);
        fought(other, 7, new Player(), 7, 5, false); // in the last moment, and no server has counted since

        clock.now = ends;
        seasons.rankAll();
        assertEquals(0, step("season_player", "account_id", other.id), "a battle of the last second may still be written down");
        assertEquals(0, ready(other));
        clock.now = ends + DAY; // no server was there when it began
        ok(membership(us.get(3), "leave"));
        together(4, seasons::rankAll);
        assertEquals(1, db.sql("SELECT COUNT(*) FROM season_over WHERE season = ?").param(seasons.number(clock.now)).query(Integer.class).single(), "one of them has done it");
        assertEquals(7, step("season_player", "account_id", other.id));
        assertEquals(List.of(2, 2, 2, 1), List.of(ready(us.get(0)), ready(us.get(1)), ready(us.get(2)), ready(other)));

        ok(claimSeason(us.get(0)));
        ok(membership(us.get(2), "leave")); // two are left, too few for a rank
        seasons.rankAll();
        assertEquals(5, step("season_alliance", "alliance_id", home));
        assertEquals(List.of(2, 2), List.of(ready(us.get(1)), ready(us.get(2))), "whoever has won for it has a share, wherever they are now");
        JsonNode season = us.get(1).get("/v1/season").body();
        assertEquals(5, season.get("allianceRank").asInt());
        assertTrue(season.get("alliances").findValuesAsText("name").contains(season.get("alliance").asText()), "it still stands in the list");
        ok(membership(us.get(1), "leave"));
        ok(membership(us.get(0), "leave"));
        seasons.rankAll();
        ok(claimSeason(us.get(1))); // nobody is left, and it is owed all the same
        assertEquals(0, ready(us.get(1)));

        nextSeason();
        fought(other, 7, new Player(), 7, 5, false);
        seasons.rankAll();
        assertEquals(7, step("season_player", "account_id", other.id), "the next one is counted again");
        clock.now += 28 * DAY;
        seasons.tidy(clock.now);
        assertEquals(0, db.sql("SELECT COUNT(*) FROM season_over WHERE season < ?").param(seasons.number(clock.now) - 1).query(Integer.class).single());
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
        ally.edit(h -> house(h.village, "storehouse", 5)); // room for all that they bring home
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
