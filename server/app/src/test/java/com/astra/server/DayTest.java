package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Village;
import com.astra.sim.BattleRecord;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** What every day brings, through the same door as the players: Strikes, the goals that battles fill, and the league boat. */
class DayTest extends OnServer {
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;

    /** A town of this age with large stores and an army that wins. */
    Player town(int era) {
        Player p = new Player();
        p.edit(h -> {
            h.village.buildings.get(0).level = era;
            house(h.village, "mill", 10);
            house(h.village, "market", 10);
        });
        p.greatArmy();
        return p;
    }

    Reply strike(Player p) {
        return p.post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString(), "strike", true));
    }

    /** A Strike that is begun and given up at once. */
    void wasted(Player p) {
        Reply offer = strike(p);
        ok(offer);
        long id = offer.body().get("battleId").asLong();
        ok(p.post("/v1/battles/" + id + "/start", null));
        ok(p.post("/v1/battles/" + id + "/finish", Map.of()));
    }

    void midnight() {
        clock.now = (clock.now / DAY + 1) * DAY + HOUR;
    }

    static long loot(BattleRecord r) {
        return r.structures.stream().mapToLong(s -> s.loot[0]).sum();
    }

    // ------------------------------------------------------------------ Strikes

    /** Nobody loses anything by a Strike, and the one who strikes nothing but the Strike. */
    @Test
    void aStrikeCostsNobodyAnything() {
        assertEquals("ERA_REQUIRED", strike(town(6)).code());
        Player other = town(8); // nobody else in this class is in this age, so every Strike of it finds this town
        other.edit(h -> {
            house(h.village, "castle", 1);
            h.village.resources.put("food", 900_000L);
            h.village.nation = "korea";
            h.shieldUntil = clock.now + DAY;
        });
        Player me = town(8);
        JsonNode before = me.town();
        JsonNode theirs = other.town();
        assertTrue(theirs.get("shieldUntil").asLong() > clock.now, "a shield does not matter, nor does being online");

        JsonNode first = strike(me).body();
        assertEquals("strike", first.get("kind").asText());
        assertEquals(theirs.get("name"), first.get("opponent"));
        assertEquals(clock.now + 300_000, first.get("expiresAt").asLong(), "five minutes to look around");
        BattleRecord record = recordOf(first);
        assertEquals("korea", record.defenderNation);
        Set<Long> stored = content.bots.stream().filter(b -> b.era == 8).map(b -> b.loot.get("food") * content.daily.strikes.loot / 100).collect(Collectors.toSet());
        assertTrue(stored.contains(loot(record)), "there is as much to win as with barbarians and half as much again, whatever is really stored: " + loot(record));
        JsonNode offer = strike(me).body();
        assertEquals(first.get("opponent"), offer.get("opponent"), "asking again brings nobody else");
        assertEquals(loot(record), loot(recordOf(offer)));
        assertEquals(before.get("village"), me.town().get("village"), "looking costs nothing");

        long id = offer.get("battleId").asLong();
        BattleRecord whole = start(me, offer);
        assertEquals(id, me.town().get("openBattle").asLong());
        assertEquals(before.get("village").get("stock"), me.town().get("village").get("stock"), "the army has not left");
        assertEquals(1, me.village().strikesUsed);
        assertEquals("BATTLE_RUNNING", me.post("/v1/battles/" + strike(me).body().get("battleId").asLong() + "/start", null).code());
        clock.forward(190_000);
        Reply settled = me.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, com.astra.rules.Barbarians.orders(whole, 1), null));
        ok(settled);
        JsonNode done = settled.body();
        JsonNode outcome = done.get("outcome");
        int stars = outcome.get("result").get("stars").asInt();
        assertTrue(stars > 0, "the test needs a Strike that wins something");
        long food = outcome.get("result").get("loot").get(0).asLong();
        assertTrue(food > 0);
        assertEquals(food, outcome.get("banked").get("food").asLong());
        assertEquals(0, outcome.get("ratingChange").asInt());
        JsonNode result = outcome.get("result");
        long sapphires = rules.daily.sapphires(8, stars, result.get("percent").asInt(), result.get("ticks").asInt() * whole.tickMs / 1000);
        assertTrue(sapphires > 0);
        assertEquals("{\"sapphires\":" + sapphires + "}", outcome.get("bonus").toString(), "Sapphires for what is destroyed, and nothing from the league");
        Village home = me.village();
        long goal = rules.daily.goals(8).stream().filter(g -> g.id.equals("striker") && home.goalsPaid.contains(g.id)).mapToLong(g -> rules.daily.reward(home, g)).sum();
        assertEquals(before.get("village").get("resources").path("sapphires").asLong() + sapphires + goal, home.amount("sapphires"), "and what the goal of the day pays");
        assertEquals(sapphires, db.sql("SELECT amounts->'$.sapphires' FROM ledger WHERE battle_id = ? AND amounts->'$.sapphires' IS NOT NULL").param(id).query(Long.class).single());
        assertEquals(0, outcome.get("triumph").asInt());
        JsonNode town = done.get("town");
        assertEquals(before.get("village").get("stock"), town.get("village").get("stock"), "whoever fell stands there again");
        assertEquals(before.get("rating"), town.get("rating"));
        assertEquals(before.get("shieldUntil"), town.get("shieldUntil"), "one's own shield stays");
        assertEquals(stars, town.get("village").get("strikeStars").asInt());
        JsonNode entry = me.get("/v1/battles").body().get(0);
        assertEquals("strike", entry.get("kind").asText());
        assertEquals(List.of(food, sapphires), List.of(entry.get("loot").get("food").asLong(), entry.get("loot").get("sapphires").asLong()));
        ok(me.get("/v1/battles/" + id + "/replay"));

        // the other town does not even hear of it
        assertEquals(theirs.get("village").get("resources"), other.town().get("village").get("resources"));
        assertEquals(theirs.get("rating"), other.town().get("rating"));
        assertEquals(0, other.town().get("newRaids").asInt());
        assertEquals(0, other.get("/v1/battles").body().size());
        assertEquals(404, other.get("/v1/battles/" + id + "/replay").status());
        assertEquals("NOTHING_THERE", other.post("/v1/battles", Map.of("requestId", "back", "revenge", id)).code());
    }

    @Test
    void threeADayAndUpToTwoMore() {
        Player p = town(7);
        midnight();
        p.edit(h -> h.village.resources.put("crowns", 40L));
        wasted(p);
        wasted(p);
        JsonNode older = strike(p).body();
        wasted(p);
        assertEquals("LIMIT_REACHED", strike(p).code());
        assertEquals("NOTHING_THERE", p.post("/v1/battles/" + older.get("battleId").asLong() + "/start", null).code(), "whoever looks further leaves the offer from before");
        assertEquals("OK", p.act(p.action("moreStrikes", "", 0, 0, 0, 1)));
        assertEquals(30, p.village().amount("crowns"));
        wasted(p);
        assertEquals("LIMIT_REACHED", strike(p).code());
        assertEquals("OK", p.act(p.action("moreStrikes", "", 0, 0, 0, 1)));
        assertEquals(5, p.village().amount("crowns"));
        wasted(p);
        assertEquals("LIMIT_REACHED", p.act(p.action("moreStrikes", "", 0, 0, 0, 1)));
        assertEquals("LIMIT_REACHED", strike(p).code());

        midnight();
        for (int i = 0; i < 3; i++) {
            wasted(p);
        }
        assertEquals("LIMIT_REACHED", strike(p).code(), "what was bought for yesterday is gone");
        assertEquals(10, rules.daily.morePrice(p.village(), clock.now));
    }

    @Test
    void starsOpenTheStrikeChest() {
        Player p = town(7);
        p.edit(h -> h.village.strikeStars = content.daily.strikes.chestStars + 1);
        assertEquals("OK", p.act(p.action("strikeChest", "", 0, 0, 0, 1)));
        Village v = p.village();
        assertEquals(1, v.strikeStars);
        assertFalse(v.cargo.isEmpty(), "the device is told what was in it");
        assertEquals(0, v.luck, "but not what will be in the next one");
        assertEquals("NOT_ENOUGH", p.act(p.action("strikeChest", "", 0, 0, 0, 1)));
    }

    // ------------------------------------------------------------------ daily goals

    long stat(Player p, String name) {
        return p.village().stats.getOrDefault(name, 0L);
    }

    JsonNode barbarians(Player p) {
        p.greatArmy();
        p.edit(h -> h.village.resources.merge("gold", (long) content.rules.searchCost.get(rules.era(h.village) - 1), Long::sum)); // the fee
        JsonNode offer = p.offer("");
        assertEquals("barbarian", offer.get("kind").asText());
        return fight(p, offer).get("outcome");
    }

    @Test
    void battlesFillTheGoalsOfTheDay() {
        midnight();
        Player p = town(3);
        p.edit(h -> h.rating = 60_000);
        db.sql("UPDATE village SET shield_until = ? WHERE account_id <> ?").params(clock.now + 24 * HOUR, p.id).update(); // the towns of other tests: only barbarians are left
        assertEquals(3, p.village().goalEra);

        // the campaign counts for buildings, for troops that come home and for what they bring, not as an attack
        p.edit(h -> List.of("food", "gold").forEach(r -> h.village.resources.put(r, 0L))); // full stores take nothing
        JsonNode campaign = fight(p, p.offer("fertile-crescent")).get("outcome");
        JsonNode mission = campaign.get("result");
        assertEquals(5, mission.get("stars").asInt());
        for (String r : List.of("food", "gold")) {
            assertEquals(content.mission("fertile-crescent").loot.get(r), campaign.get("banked").get(r).asLong());
            assertEquals(content.mission("fertile-crescent").loot.get(r), stat(p, "got:" + r), r);
        }
        long razed = stat(p, "razed");
        long home = stat(p, "survivors");
        assertTrue(razed > 0 && home > 0);
        for (String stat : List.of("raidStars", "raidsWon", "fought", "looted:food", "defenders")) {
            assertEquals(0, stat(p, stat), stat);
        }

        p.edit(h -> h.village.resources.put("gold", 0L));
        JsonNode one = barbarians(p);
        assertEquals(5, one.get("result").get("stars").asInt());
        assertEquals(5, stat(p, "raidStars"));
        assertEquals(1, stat(p, "raidsWon"));
        assertEquals(1, stat(p, "fought"));
        assertEquals(one.get("result").get("loot").get(0).asLong(), stat(p, "looted:food"));
        assertEquals(one.get("result").get("loot").get(1).asLong(), stat(p, "looted:gold"));
        assertTrue(stat(p, "razed") > razed);
        assertTrue(stat(p, "survivors") > home);
        assertFalse(p.village().goalsPaid.contains("champion"));

        barbarians(p);
        Set<String> had = Set.copyOf(p.village().goalsPaid);
        long gold = p.village().amount("gold");
        JsonNode two = barbarians(p);
        Village v = p.village();
        assertTrue(v.goalsPaid.containsAll(Set.of("champion", "victor")), "three raids won, and more than six stars: " + v.goalsPaid);
        long paid = rules.daily.goals(3).stream().filter(g -> g.wages.get(2).equals("gold") && v.goalsPaid.contains(g.id) && !had.contains(g.id)).mapToLong(g -> rules.daily.reward(v, g)).sum();
        assertTrue(paid > 0);
        assertEquals(gold + two.get("banked").get("gold").asLong() + two.get("bonus").get("gold").asLong() + paid, v.amount("gold"), "paid by themselves");

        // the chest for all nine
        assertEquals("NOT_DONE", p.act(p.action("goalChest", "", 0, 0, 0, 1)));
        p.edit(h -> {
            rules.daily.goals(3).forEach(g -> h.village.count(g.stat, rules.daily.target(h.village, g)));
            h.village.cargo.clear();
        });
        assertEquals(9, rules.daily.reached(p.village()));
        assertEquals("OK", p.act(p.action("goalChest", "", 0, 0, 0, 1)));
        assertFalse(p.village().cargo.isEmpty());
        assertEquals("ALREADY_DONE", p.act(p.action("goalChest", "", 0, 0, 0, 1)));

        // and everything begins anew
        midnight();
        Village next = p.village();
        assertEquals(0, rules.daily.reached(next));
        assertEquals(new TreeSet<>(), next.goalsPaid);
        assertFalse(next.goalChest);
        assertEquals("NOT_DONE", p.act(p.action("goalChest", "", 0, 0, 0, 1)));
    }

    /** A battle of the campaign brings a trade good each time it is won, and one against barbarians what every other town brings. What has no room is lost, and the page of the battle says so. */
    @Test
    void goodsFromTheCampaignAndFromBarbarians() {
        Player p = town(4);
        p.edit(h -> h.rating = 60_000);
        db.sql("UPDATE village SET shield_until = ? WHERE account_id <> ?").params(clock.now + 24 * HOUR, p.id).update(); // the towns of other tests: only barbarians are left
        content.currencies.stream().filter(c -> c.good).forEach(c -> assertEquals(0, p.village().amount(c.id), c.id));
        JsonNode offer = p.offer("fertile-crescent");
        JsonNode bonus = fight(p, offer).get("outcome").get("bonus");
        List<String> found = content.depot.common.stream().filter(bonus::has).toList();
        assertEquals(1, found.size(), bonus.toString());
        assertEquals(1, bonus.get(found.get(0)).asInt());
        assertEquals(1, p.village().amount(found.get(0)));
        assertEquals(1, db.sql("SELECT JSON_EXTRACT(amounts, CONCAT('$.', ?)) FROM ledger WHERE battle_id = ? AND reason = 'finds'")
                .params(found.get(0), offer.get("battleId").asLong()).query(Integer.class).single());

        long room = rules.depot.goodsRoom(p.village());
        p.edit(h -> content.depot.common.forEach(good -> h.village.resources.put(good, room)));
        p.greatArmy();
        offer = p.offer("fertile-crescent");
        JsonNode full = fight(p, offer).get("outcome").get("bonus");
        assertEquals(1, content.depot.common.stream().filter(good -> full.path("lost:" + good).asInt() == 1).count(), full.toString());
        content.depot.common.forEach(good -> assertEquals(room, p.village().amount(good), good));
        assertEquals(0, db.sql("SELECT COUNT(*) FROM ledger WHERE battle_id = ? AND reason = 'finds'").param(offer.get("battleId").asLong()).query(Integer.class).single());

        p.edit(h -> h.village.resources.put("diamonds", 0L));
        JsonNode one = barbarians(p);
        assertEquals(5, one.get("result").get("stars").asInt());
        assertEquals(1, one.get("bonus").get("diamonds").asInt(), "always for five stars");
        assertEquals(1, p.village().amount("diamonds"));
    }

    /** The server was renewed while a Strike was running, and battles are computed in another way since: the Strike is given back. */
    @Test
    void aStrikeOfOlderRulesIsGivenBack() {
        Player p = town(7);
        midnight();
        wasted(p);
        JsonNode offer = strike(p).body();
        start(p, offer);
        assertEquals(2, p.village().strikesUsed);
        db.sql("UPDATE battle SET sim = 3 WHERE id = ?").param(offer.get("battleId").asLong()).update();
        clock.forward(400_000);
        all(battles::settleOneAbandoned);
        assertEquals(1, p.village().strikesUsed);
        assertEquals(80, p.village().inStock("soldier"), "nobody comes home who has never left");
        wasted(p);
        wasted(p);
        assertEquals("LIMIT_REACHED", strike(p).code());
    }

    /** Whoever runs away with a full army has brought nobody home from a battle won. */
    @Test
    void runningAwaySavesNobody() {
        Player p = town(3);
        JsonNode offer = p.offer("fertile-crescent");
        long id = offer.get("battleId").asLong();
        ok(p.post("/v1/battles/" + id + "/start", null));
        ok(p.post("/v1/battles/" + id + "/finish", Map.of()));
        assertEquals(80, p.village().inStock("soldier"));
        assertEquals(0, stat(p, "survivors"));
    }

    // ------------------------------------------------------------------ the league boat

    @Test
    void theBoatBringsWhatTheLeagueIsWorth() {
        Player p = town(4);
        assertEquals("FACILITY_REQUIRED", p.act(p.action("boat", "", 0, 2, 0, 1)));
        p.edit(h -> house(h.village, "dock", 1));
        assertEquals(0, p.village().league, "nobody is in a league before the first attack on another player");
        assertEquals("NO_LEAGUE", p.act(p.action("boat", "", 0, 2, 0, 1)));
        p.edit(h -> h.placed = true);
        assertEquals(1, p.village().league, "everybody begins in the lowest one");
        assertEquals("BAD_REQUEST", p.act(p.action("boat", "", 0, 9, 0, 1)));
        p.edit(h -> h.village.resources.put("gold", 0L));
        assertEquals("OK", p.act(p.action("boat", "", 0, 1, 0, 1)));
        long small = content.leagues.get(0).boat.get(1).loot.get("gold");
        assertEquals(small, p.village().amount("gold"));
        assertEquals(Map.of("gold", small), p.village().cargo);
        assertEquals("NOT_DONE", p.act(p.action("boat", "", 0, 2, 0, 1)), "one of the three");

        clock.forward(23 * HOUR - 1);
        assertEquals("NOT_DONE", p.act(p.action("boat", "", 0, 1, 0, 1)));
        clock.forward(1);
        var top = content.leagues.get(content.leagues.size() - 1);
        p.edit(h -> h.rating = top.rating);
        assertEquals(top.id, p.village().league, "the server says which league it is");
        assertEquals("OK", p.act(p.action("boat", "", 0, 2, 0, 1)));
        top.boat.get(2).items.forEach((item, n) -> assertEquals(n, p.village().bag.get(item)));
    }
}
