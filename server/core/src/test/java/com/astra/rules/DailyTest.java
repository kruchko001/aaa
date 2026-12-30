package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What begins anew every day. That there are nine goals, three Strikes and a boat about every 23 hours was given. */
class DailyTest {
    static final long HOUR = 3_600_000L;
    static final long DAY = 24 * HOUR;
    static final long MIDNIGHT = T0 - T0 % DAY + DAY;
    /** When the goals change. */
    static final long EVENING = MIDNIGHT - 7 * HOUR;
    static final Daily DAILY = RULES.daily;

    Village v = town(9);

    static Village town(int era) {
        Village t = developed(era);
        for (Content.BuildingDef b : CONTENT.buildings) {
            if (!b.levels.get(0).stores.isEmpty() && !b.category.equals("core")) {
                stand(t, b.id);
            }
        }
        CONTENT.resources.forEach(r -> t.resources.put(r.id, 0L));
        RULES.settle(t, T0);
        return t;
    }

    static Content.DailyGoalDef goal(Village v, String stat) {
        return DAILY.goals(v.goalEra).stream().filter(g -> g.stat.equals(stat)).findFirst().orElseThrow();
    }

    static void reachAll(Village v) {
        DAILY.goals(v.goalEra).forEach(g -> v.count(g.stat, DAILY.target(v, g)));
    }

    String run(String type, int x, long now) {
        return RULES.apply(v, act(type, "", 0, x, 0, 1), now);
    }

    static void ok(String code) {
        assertEquals("OK", code);
    }

    // ---------------------------------------------------------------- daily goals

    @Test
    void nineGoalsInEveryAgeFromTheThird() {
        for (int era = 1; era <= CONTENT.eras.size(); era++) {
            List<Content.DailyGoalDef> goals = DAILY.goals(era);
            assertEquals(era < 3 ? 0 : 9, goals.size(), "age " + era);
            Village t = town(era);
            assertEquals(era, t.goalEra);
            for (Content.DailyGoalDef g : goals) {
                assertTrue(DAILY.target(t, g) > 0, g.id + " in age " + era);
                assertTrue(DAILY.reward(t, g) > 0, g.id + " in age " + era);
                assertTrue(DAILY.room(t, g), "empty stores have room for " + g.id + " in age " + era);
            }
            assertEquals(era < 3 ? "ERA_REQUIRED" : "NOT_DONE", RULES.apply(t, act("goalChest", "", 0, 0, 0, 1), T0));
        }
    }

    @Test
    void aGoalPaysByItselfAndOnce() {
        Content.DailyGoalDef g = goal(v, "razed");
        long before = v.amount(DAILY.pays(v, g));
        v.count("razed", DAILY.target(v, g) - 1);
        RULES.settle(v, T0 + 1);
        assertEquals(before, v.amount(DAILY.pays(v, g)));
        assertEquals(DAILY.target(v, g) - 1, DAILY.progress(v, g));
        v.count("razed", 1);
        RULES.settle(v, T0 + 2);
        assertEquals(before + DAILY.reward(v, g), v.amount(DAILY.pays(v, g)));
        v.count("razed", 10 * DAILY.target(v, g));
        RULES.settle(v, T0 + 3);
        assertEquals(before + DAILY.reward(v, g), v.amount(DAILY.pays(v, g)));
        assertEquals(DAILY.target(v, g), DAILY.progress(v, g), "never more than the target");
        assertEquals(1, DAILY.reached(v));
    }

    @Test
    void whatIsReachedWaitsForRoomInTheStores() {
        Content.DailyGoalDef g = goal(v, "razed");
        long full = RULES.storage(v, DAILY.pays(v, g));
        v.resources.put(DAILY.pays(v, g), full);
        v.count("razed", DAILY.target(v, g));
        RULES.settle(v, T0 + 1);
        assertEquals(full, v.amount(DAILY.pays(v, g)));
        assertEquals(1, DAILY.reached(v), "it counts all the same");
        v.resources.put(DAILY.pays(v, g), full - DAILY.reward(v, g));
        RULES.settle(v, T0 + 2);
        assertEquals(full, v.amount(DAILY.pays(v, g)));
    }

    @Test
    void theChestIsForAllNine() {
        assertEquals("NOT_DONE", run("goalChest", 0, T0));
        reachAll(v);
        RULES.settle(v, T0 + 1);
        assertEquals(9, DAILY.reached(v));
        assertTrue(DAILY.chestReady(v));
        ok(run("goalChest", 0, T0 + 1));
        assertFalse(v.cargo.isEmpty(), "the chest says what was in it");
        assertFalse(DAILY.chestReady(v));
        assertEquals("ALREADY_DONE", run("goalChest", 0, T0 + 1));
        assertEquals("NOT_DONE", run("goalChest", 0, EVENING), "the next day begins anew");
    }

    @Test
    void theEveningSetsNewGoals() {
        reachAll(v);
        assertEquals(EVENING, DAILY.ends(v));
        RULES.settle(v, EVENING - 1);
        assertEquals(9, DAILY.reached(v));
        RULES.settle(v, EVENING);
        assertEquals(0, DAILY.reached(v));
        assertEquals(EVENING + DAY, DAILY.ends(v));
        Content.DailyGoalDef g = goal(v, "razed");
        v.count("razed", 1);
        RULES.settle(v, MIDNIGHT);
        assertEquals(1, DAILY.progress(v, g), "what was done yesterday does not count today, and midnight changes nothing");
    }

    /** Their day began at midnight once. A town that has goals of such a day keeps them, and what it has done for them, until the next evening on which they can change. */
    @Test
    void goalsFromMidnightLastUntilAnEvening() {
        for (long before : List.of(T0, T0 - DAY)) { // somebody was there today, or yesterday
            v = town(9);
            v.goalDay = before / DAY;
            reachAll(v);
            long until = (before / DAY + 1) * DAY + 17 * HOUR;
            assertEquals(until, DAILY.ends(v));
            RULES.settle(v, until - 1);
            assertEquals(9, DAILY.reached(v));
            assertEquals(before / DAY, v.goalDay);
            RULES.settle(v, until);
            assertEquals(0, DAILY.reached(v));
            assertEquals(until + DAY, DAILY.ends(v));
        }
    }

    /** What was reached yesterday is paid even when nobody looks before today, and only as far as there was room then. */
    @Test
    void itNeverMattersWhenSomebodyLooks() {
        Village other = town(9);
        for (Village t : List.of(v, other)) {
            t.luck = 5;
            reachAll(t);
            t.buildings.get(0).job = new Village.Job();
            t.buildings.get(0).job.endsAt = MIDNIGHT + 5 * DAY + HOUR;
        }
        RULES.settle(v, MIDNIGHT + 9 * DAY);
        for (long t = T0 + 1; t < MIDNIGHT + 9 * DAY; t += 7 * HOUR) {
            RULES.settle(other, t);
        }
        RULES.settle(other, MIDNIGHT + 9 * DAY);
        assertEquals(v.digest(), other.digest());
        assertEquals(10, v.goalEra);
        assertTrue(v.amount("gold") > 0 && v.amount("food") > 0);
    }

    @Test
    void aNewAgePaysForEverythingAndSetsNewGoals() {
        Map<String, Long> sum = new java.util.TreeMap<>();
        DAILY.goals(9).forEach(g -> sum.merge(DAILY.pays(v, g), DAILY.reward(v, g), Long::sum));
        Map<String, Long> before = new java.util.TreeMap<>(v.resources);
        Village.Building center = v.buildings.get(0);
        center.job = new Village.Job();
        center.job.endsAt = T0 + 10;
        RULES.settle(v, T0 + 10);
        assertEquals(10, v.goalEra);
        assertEquals(0, DAILY.reached(v));
        sum.forEach((what, n) -> assertEquals(before.getOrDefault(what, 0L) + n, v.amount(what), what));
    }

    /** Help can end a work before the last look; the goals of today stay what they are. */
    @Test
    void aDayNeverComesBack() {
        RULES.settle(v, EVENING + 1);
        v.count("razed", 3);
        Village.Building any = v.buildings.get(5);
        any.job = new Village.Job();
        any.job.endsAt = EVENING - 1000;
        RULES.settle(v, EVENING + 2);
        assertEquals(EVENING + DAY, DAILY.ends(v));
        assertEquals(3, DAILY.progress(v, goal(v, "razed")));
    }

    @Test
    void nobodyIsAskedToPayForLawsThatAreAllThere() {
        Content.DailyGoalDef g = goal(v, "contributed");
        assertEquals(0, DAILY.progress(v, g));
        CONTENT.laws.laws.forEach(l -> v.laws.put(l.id, CONTENT.laws.most));
        assertEquals(DAILY.target(v, g), DAILY.progress(v, g));
    }

    /** Whatever a goal asks for is counted by something a player does in the town. What battles count, the server's tests show. */
    @Test
    void theTownCountsWhatTheGoalsAskFor() {
        Set<String> stats = new HashSet<>();
        CONTENT.daily.goals.forEach(g -> stats.add(g.stat));
        assertEquals(Set.of("got:food", "got:gold", "contributed", "guests", "looted:food", "looted:gold", "looted:oil", "crafted", "survivors", "launched", "defenders", "got:materials",
                "razed", "raidStars", "raidsWon", "strikeStars"), stats);
        v = town(12);
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 50_000_000L));
        v.resources.put("fragments", 90_000L);
        long now = T0 + DAY;
        for (Village.Building b : v.buildings) {
            RULES.apply(v, act("collect", "", b.id, 0, 0, 1), now);
        }
        ok(RULES.apply(v, act("craft", Museum.FRAGMENTS, 0, 0, 0, 1), now));
        ok(RULES.apply(v, act("invite", Council.FREE, 0, 0, 0, 1), now));
        ok(run("sail", 0, now));
        for (String stat : List.of("crafted", "guests", "launched")) {
            assertEquals(1, v.stats.get(stat), stat);
        }
        v = town(12);
        VillageRulesTest.stand(v, "farm");
        long food = v.amount("food");
        RULES.apply(v, act("collect", "", v.buildings.stream().filter(b -> b.type.equals("farm")).findFirst().orElseThrow().id, 0, 0, 1), now);
        long got = v.stats.get("got:food");
        assertTrue(got > 0);
        assertTrue(v.amount("food") >= food + got);
    }

    // ---------------------------------------------------------------- Strikes

    @Test
    void threeStrikesADayAndTwoMoreForCrowns() {
        assertEquals("ERA_REQUIRED", DAILY.strikeGate(town(CONTENT.daily.strikes.era - 1), T0));
        assertEquals(3, DAILY.strikesLeft(v, T0));
        for (int n = 0; n < 3; n++) {
            assertEquals("OK", DAILY.strikeGate(v, T0));
            DAILY.strike(v, T0);
        }
        assertEquals("LIMIT_REACHED", DAILY.strikeGate(v, T0));
        long crowns = v.amount("crowns");
        for (long price : CONTENT.daily.strikes.more) {
            assertEquals(price, DAILY.morePrice(v, T0));
            ok(run("moreStrikes", 0, T0));
            crowns -= price;
            assertEquals(crowns, v.amount("crowns"));
            assertEquals(1, DAILY.strikesLeft(v, T0));
            DAILY.strike(v, T0);
        }
        assertEquals("LIMIT_REACHED", run("moreStrikes", 0, T0));
        assertEquals(0, DAILY.strikesLeft(v, MIDNIGHT - 1));
        assertEquals(3, DAILY.strikesLeft(v, MIDNIGHT));
        DAILY.strike(v, MIDNIGHT);
        assertEquals(2, DAILY.strikesLeft(v, MIDNIGHT));
        assertEquals(CONTENT.daily.strikes.more.get(0), DAILY.morePrice(v, MIDNIGHT));
    }

    @Test
    void strikeStarsBuyChests() {
        int each = CONTENT.daily.strikes.chestStars;
        assertEquals("NOT_ENOUGH", run("strikeChest", 0, T0));
        DAILY.struck(v, 3);
        DAILY.struck(v, each - 3);
        assertEquals(each, v.stats.get("strikeStars"));
        ok(run("strikeChest", 0, T0));
        assertFalse(v.cargo.isEmpty());
        assertEquals(0, v.strikeStars);
        for (int i = 0; i < CONTENT.daily.strikes.starsMost; i++) {
            DAILY.struck(v, 3);
        }
        assertEquals(CONTENT.daily.strikes.starsMost, v.strikeStars, "nobody carries more");
    }

    /** The Medals with which the stars were won say what is in it, whatever happens to them later. */
    @Test
    void theVictoryChestLooksAtMedals() {
        assertFalse(DAILY.hasVictoryChest(town(CONTENT.rules.raid.era - 1)));
        assertTrue(DAILY.hasVictoryChest(town(CONTENT.eras.size())), "it stays for good");
        assertEquals("NOT_DONE", run("victoryChest", 0, T0));
        List<Content.TierDef> tiers = CONTENT.daily.victory.chests;
        for (int medals : new int[] {0, tiers.get(1).from - 1, tiers.get(1).from, tiers.get(tiers.size() - 1).from + 1_000}) {
            v.victoryAt = 0;
            DAILY.won(v, CONTENT.daily.victory.stars + 4, medals, T0);
            assertEquals(CONTENT.daily.victory.stars, v.victoryStars);
            Content.RewardDef holds = tiers.stream().filter(t -> t.from <= medals).reduce((a, b) -> b).orElseThrow().brings;
            ok(run("victoryChest", 0, T0));
            assertEquals(holds.loot.get("gold"), v.cargo.get("gold"));
            assertEquals(List.of(0, 0, T0 + CONTENT.daily.victory.hours * HOUR), List.of(v.victoryStars, v.victoryMedals, v.victoryAt));
        }
        DAILY.won(v, 5, 0, v.victoryAt - 1);
        assertEquals(0, v.victoryStars, "not yet again");
    }

    // ---------------------------------------------------------------- the league boat

    @Test
    void aBoatEvery23HoursWithOneThingToChoose() {
        v.league = 5;
        List<Content.RewardDef> offers = DAILY.offers(v);
        assertEquals(CONTENT.leagues.get(4).boat, offers);
        assertTrue(offers.size() > 1, "nothing to choose");
        assertEquals("BAD_REQUEST", run("boat", -1, T0));
        assertEquals("BAD_REQUEST", run("boat", offers.size(), T0));
        ok(run("boat", 1, T0));
        assertFalse(v.cargo.isEmpty());
        assertEquals("NOT_DONE", run("boat", 0, T0 + 23 * HOUR - 1));
        ok(run("boat", 0, T0 + 23 * HOUR));
        assertEquals("FACILITY_REQUIRED", RULES.apply(Village.create(CONTENT, T0), act("boat", "", 0, 0, 0, 1), T0));
    }

    @Test
    void aHigherLeagueHasABetterBoat() {
        for (int i = 1; i < CONTENT.leagues.size(); i++) {
            List<Content.RewardDef> low = CONTENT.leagues.get(i - 1).boat;
            List<Content.RewardDef> high = CONTENT.leagues.get(i).boat;
            assertEquals(3, high.size(), "food, gold or Speed-ups; and other things from the tenth league on");
            for (int k = 0; k < low.size(); k++) {
                for (Map.Entry<String, Long> e : low.get(k).loot.entrySet()) {
                    assertTrue(high.get(k).loot.getOrDefault(e.getKey(), Long.MAX_VALUE) >= e.getValue(), CONTENT.leagues.get(i).name + " " + e.getKey());
                }
                for (Map.Entry<String, Integer> e : low.get(k).items.entrySet()) {
                    assertTrue(high.get(k).items.getOrDefault(e.getKey(), Integer.MAX_VALUE) >= e.getValue(), CONTENT.leagues.get(i).name + " " + e.getKey());
                }
            }
        }
    }
}
