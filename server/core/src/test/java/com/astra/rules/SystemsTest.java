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
import com.astra.sim.BattleRecord;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Laws, help with waiting times, expeditions, trade goods and what they are for, and the War Base. The numbers named here were given. */
class SystemsTest {
    static final long HOUR = 3_600_000L;
    static final long DAY = 24 * HOUR;
    static final Laws LAWS = RULES.laws;

    Village v = developed(18);

    SystemsTest() {
        v.resources.put("food", 90_000_000L);
        stand(v, "house", 1);
    }

    static Village.Building house(Village v, String type) {
        return v.buildings.stream().filter(b -> b.type.equals(type)).findFirst().orElseThrow();
    }

    String run(String type, String target, int building, int x, long now) {
        return RULES.apply(v, act(type, target, building, x, 0, 1), now);
    }

    static void ok(String code) {
        assertEquals("OK", code);
    }

    // ---------------------------------------------------------------- laws

    @Test
    void thereAre52LawsIn12BranchesWith10Levels() {
        assertEquals(52, CONTENT.laws.laws.size());
        assertEquals(12, CONTENT.laws.branches.size());
        assertEquals(10, CONTENT.laws.most);
        Content.BuildingLevel parliament = CONTENT.building("parliament").at(1);
        assertEquals(4, parliament.era);
        assertEquals("Iron Age", CONTENT.eras.get(3).name);
        assertEquals(Map.of("gold", 8_000L), parliament.cost);
        assertEquals("alliancegate", CONTENT.building("parliament").needs);
        TreeMap<String, Integer> none = new TreeMap<>();
        TreeMap<String, Integer> all = new TreeMap<>();
        CONTENT.laws.laws.forEach(l -> all.put(l.id, CONTENT.laws.nextAt));
        for (Content.LawDef l : CONTENT.laws.laws) {
            assertEquals(l.after.isEmpty(), LAWS.open(none, l), l.id);
            assertTrue(LAWS.open(all, l), l.id);
            for (int level = 2; level <= CONTENT.laws.most; level++) {
                assertTrue(LAWS.pointsFor(l, level) >= LAWS.pointsFor(l, level - 1), l.id);
            }
        }
    }

    @Test
    void aLawCountsOnlyWithAParliamentOfOnesOwn() {
        Content.BuildingDef farm = CONTENT.building("farm");
        long plain = RULES.buildPrice(v, farm, 10).get("gold");
        v.laws.put("l-economic", 3);
        assertEquals(plain - CONTENT.law("l-economic").gives.get(0).levels.get(2), RULES.buildPrice(v, farm, 10).get("gold"));
        v.buildings.remove(house(v, "parliament"));
        assertEquals(plain, RULES.buildPrice(v, farm, 10).get("gold"));
    }

    /** Its cannon waits for a law, as the one of the Town Center waits for a lesson. */
    @Test
    void theParliamentShootsOnlyWithItsLaw() {
        assertEquals(0, parliament().damage);
        v.laws.put("l-cannon", 1);
        assertEquals(CONTENT.building("parliament").at(house(v, "parliament").level).damage, parliament().damage);
    }

    /** Neither do its guards come out before a law calls them. Then it says how soon and from how far away they do as well, and at last who comes when the building has fallen. */
    @Test
    void theParliamentHasGuardsOnlyWithTheirLaw() {
        assertTrue(parliament().guards.isEmpty() && parliament().avengers.isEmpty());
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int[] c : new int[][] {{1, 8_000, 25_000, 14_000, 0}, {3, 6_000, 23_000, 14_000, 0}, {5, 5_000, 22_000, 19_000, 0}, {10, 2_000, 17_000, 19_000, 5}}) {
            v.laws.put("l-guards", c[0]);
            for (int level : new int[] {3, 4}) { // five of them come at a time and ten at most, six and twelve out of the better ones
                house(v, "parliament").level = level;
                BattleRecord r = raid();
                BattleRecord.StructureStat s = parliament(r);
                assertEquals(List.of(records.beat(c[1], 100), records.beat(c[2], 100), c[3]), List.of(s.guardFirst, s.guardPeriod, s.guardRange), "level " + c[0]);
                assertEquals(level == 3 ? List.of(1, 1, 5, 10, 10) : List.of(1, 1, 6, 12, 12), List.of(s.guards.size(), s.endless, s.guardWave, s.guardMost, s.guards.get(0).count));
                BattleRecord.UnitStat guard = r.unitStats.get(s.guards.get(0).stat);
                assertEquals("defender " + CONTENT.building("parliament").at(level).guardLevel, guard.type + " " + guard.level);
                assertEquals(c[4], s.avengers.stream().mapToInt(g -> g.count).sum());
            }
        }
    }

    private BattleRecord.StructureStat parliament() {
        return parliament(raid());
    }

    private static BattleRecord.StructureStat parliament(BattleRecord r) {
        return r.structures.stream().filter(s -> s.type.equals("parliament")).findFirst().orElseThrow();
    }

    private BattleRecord raid() {
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false));
        return new RecordBuilder(CONTENT, RULES).build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 1, edge);
    }

    /** A law helps with all that waits when it is passed, not only with what comes after it. */
    @Test
    void anIncomeRaisedByLawCountsForAllThatWaits() {
        Village.Building farm = house(v, "farm");
        long now = farm.since + 20 * 60_000;
        long rate = RULES.rate(v, CONTENT.building("farm").at(farm.level));
        RULES.keeping(v, now, () -> v.laws.put("l-spending", 10));
        assertEquals(rate + VillageRules.portion(CONTENT.building("farm").at(farm.level).ratePerHour, 20), RULES.rate(v, CONTENT.building("farm").at(farm.level)), 1);
        assertEquals(RULES.rate(v, CONTENT.building("farm").at(farm.level)) / 3, RULES.waiting(v, farm, now), 1);
        v.laws.clear();
        assertEquals(rate / 3, RULES.waiting(v, farm, now), 1);
    }

    /** What makes food, gold and oil holds more of it; the stores of the town stay as they are. */
    @Test
    void lawsAboutStorageAreForTheProducers() {
        for (String[] law : new String[][] {{"l-crops", "farm", "food"}, {"l-banks", "caravan", "gold"}, {"l-wells", "oilwell", "oil"}}) {
            Content.BuildingDef def = CONTENT.building(law[1]);
            long room = RULES.storage(v, law[2]);
            v.laws.put(law[0], 10);
            assertEquals(VillageRules.portion(def.at(1).holds, 110), RULES.holds(v, def, 1), law[0]);
            assertEquals(room, RULES.storage(v, law[2]), law[0]);
        }
    }

    @Test
    void everyContributionCostsMoreAndTheNextDayBeginsAnew() {
        Content.LawDef law = CONTENT.law("l-economic");
        long now = T0 - T0 % DAY + HOUR;
        long before = 0;
        for (int n = 1; n <= 15; n++) {
            v.resources.put("gold", 90_000_000L);
            Map<String, Long> price = LAWS.price(v, law, "", now);
            assertEquals(Set.of("gold"), price.keySet());
            assertTrue(price.get("gold") > before, "number " + n);
            before = price.get("gold");
            ok(LAWS.contribute(v, law, "", 99, now));
            assertEquals(90_000_000L - before, v.amount("gold"));
        }
        long crowns = v.amount("crowns");
        for (long price : new long[] {5, 10, 25, 50, 100, 200}) {
            assertEquals(Map.of("crowns", price), LAWS.price(v, law, "", now));
            ok(LAWS.contribute(v, law, "", 99, now));
            crowns -= price;
            assertEquals(crowns, v.amount("crowns"));
        }
        assertEquals("LIMIT_REACHED", LAWS.contribute(v, law, "", 0, now + 22 * HOUR));
        assertEquals(0, LAWS.today(v, now + 23 * HOUR));
        ok(LAWS.contribute(v, law, "", 0, now + 23 * HOUR));
        assertEquals(1, v.lawCount);
        v.resources.put("gold", 0L);
        assertEquals("NOT_ENOUGH", LAWS.contribute(v, law, "", 0, now + 23 * HOUR));
        assertEquals(1, v.lawCount, "a refused contribution is none");
    }

    /** The law about contributions makes the lucky ones worth more, and those for Crowns. */
    @Test
    void contributionsBecomeWorthMore() {
        Content.LawDef law = CONTENT.law("l-economic");
        for (int level : new int[] {0, 5, 10}) {
            v.laws.put("l-contributions", level);
            v.lawDay = 0;
            Set<Integer> seen = new HashSet<>();
            for (int dice = 0; dice < 100; dice++) {
                v.lawDay = 0;
                v.resources.put("gold", 90_000_000L);
                ok(LAWS.contribute(v, law, "", dice, T0));
                int better = LAWS.sum(v, "lawPoints:" + v.lawTimes);
                assertEquals(better == 0 ? v.lawTimes : better, v.lawPoints, "x" + v.lawTimes);
                assertEquals(level >= 5 && v.lawTimes > 1, v.lawPoints > v.lawTimes);
                seen.add(v.lawTimes);
            }
            assertEquals(5, seen.size());
            v.lawCount = CONTENT.laws.shares.size();
            v.resources.put("crowns", 1_000L);
            ok(LAWS.contribute(v, law, "", 0, T0));
            assertEquals(1 + LAWS.sum(v, "lawPoints:crowns"), v.lawPoints);
        }
    }

    /** All laws together are the work of years for a full alliance, and then they are done. */
    @Test
    void theLawsHaveAnEndThatIsFarAway() {
        long points = 0;
        for (Content.LawDef law : CONTENT.laws.laws) {
            for (int level = 1; level <= CONTENT.laws.most; level++) {
                points += LAWS.pointsFor(law, level);
            }
        }
        assertEquals(3_458_200, points);
        assertFalse(LAWS.complete(v));
        CONTENT.laws.laws.forEach(l -> v.laws.put(l.id, CONTENT.laws.most));
        assertTrue(LAWS.complete(v));
    }

    @Test
    void theLawsOfHelpArePaidInWhateverOneHas() {
        Content.LawDef law = CONTENT.law("l-helpbuilding");
        for (String what : List.of("food", "gold", "oil")) {
            v.resources.put(what, 90_000_000L);
            assertEquals(Set.of(what), LAWS.price(v, law, what, T0).keySet());
        }
        assertEquals(null, LAWS.price(v, law, "crowns", T0));
        assertEquals(null, LAWS.price(developed(5), law, "oil", T0), "nobody knows oil yet");
        assertEquals("ERA_REQUIRED", LAWS.contribute(developed(5), law, "oil", 0, T0));
    }

    @Test
    void aLuckyContributionCounts2Or5Or10Or20TimesAndAHigherParliamentIsLuckier() {
        double before = 0;
        for (int level = 1; level <= CONTENT.building("parliament").levels.size(); level++) {
            house(v, "parliament").level = level;
            Set<Integer> seen = new HashSet<>();
            int sum = 0;
            for (int dice = 0; dice < 100; dice++) {
                v.lawDay = 0;
                v.resources.put("gold", 90_000_000L);
                ok(LAWS.contribute(v, CONTENT.law("l-economic"), "", dice, T0));
                assertEquals(CONTENT.laws.each * v.lawTimes, v.lawPoints);
                seen.add(v.lawTimes);
                sum += v.lawTimes;
            }
            assertEquals(Set.of(1, 2, 5, 10, 20), seen);
            assertTrue(sum >= before, "level " + level);
            before = sum;
        }
    }

    /** What was learned about luck makes a contribution count 10 and 20 times more often, and once or twice less often. */
    @Test
    void ordersOfCouncilBringMoreLuck() {
        List<Integer> plain = LAWS.odds(v, 1);
        v.learned.put("tech-ordersofcouncil", 5);
        List<Integer> lucky = LAWS.odds(v, 1);
        assertEquals(List.of(plain.get(0) - 15, plain.get(1), plain.get(2), plain.get(3) + 10, plain.get(4) + 5), lucky);
        assertEquals(List.of(1, 2, 5, 10, 20), CONTENT.laws.times);
    }

    // ---------------------------------------------------------------- help with waiting times

    @Test
    void helpSavesWhatWasGiven() {
        Content.HelpDef h = CONTENT.help;
        assertEquals(List.of(15, 90), List.of(h.minutes.get(0), h.minutes.get(9)));
        assertEquals(List.of(2, 5), List.of(h.helpers.get(0), h.helpers.get(9)));
        assertEquals(List.of(24, 12), List.of(h.waitHours.get(0), h.waitHours.get(9)));
        assertEquals(List.of("l-helpbuilding"), CONTENT.law("l-helplibrary").after);
        assertEquals(List.of("l-helplibrary"), CONTENT.law("l-helpuniversity").after);
    }

    @Test
    void helpNeedsItsLawAndWorkThatIsUnderWay() {
        Village.Building house = house(v, "house");
        assertEquals("LAW_REQUIRED", LAWS.helpGate(v, "building", house.id, T0));
        v.laws.put("l-helpbuilding", 1);
        assertEquals("NOTHING_THERE", LAWS.helpGate(v, "building", house.id, T0));
        assertEquals("BAD_REQUEST", LAWS.helpGate(v, "garden", house.id, T0));
        Village.Building hall = house(v, "library");
        hall.level = 20;
        ok(run("upgrade", "", hall.id, 0, T0));
        ok(LAWS.helpGate(v, "building", hall.id, T0));
        assertEquals("LAW_REQUIRED", LAWS.helpGate(v, "library", 0, T0));
        v.helpAt.put("building", T0);
        assertEquals(T0 + 24 * HOUR, LAWS.helpAgain(v, "building", T0 + HOUR));
        assertEquals("NOT_DONE", LAWS.helpGate(v, "building", hall.id, T0 + HOUR));
        for (String kind : List.of("building", "library", "university")) { // minutes, helpers and waiting time are there for every level of the law
            for (int level = 1; level <= 10; level++) {
                v.laws.put("l-help" + kind, level);
                assertEquals(level, LAWS.helpLevel(v, kind), kind);
            }
        }
        v.laws.remove("l-helplibrary");
        v.laws.remove("l-helpuniversity");
        assertEquals(List.of(5, 90, 12), List.of(CONTENT.help.helpers.get(9), CONTENT.help.minutes.get(9), CONTENT.help.waitHours.get(9)));
        assertEquals(T0 + 12 * HOUR, LAWS.helpAgain(v, "building", T0 + HOUR), "half as long as with all levels before");
        assertEquals(0, LAWS.helpAgain(v, "building", T0 + 12 * HOUR));
        long ends = hall.job.endsAt;
        LAWS.shorten(v, "building", hall.id, "library", 90 * 60_000, T0 + HOUR);
        assertEquals(ends - 90 * 60_000, hall.job.endsAt);
        LAWS.shorten(v, "building", hall.id, "library", ends, T0 + 2 * HOUR);
        assertEquals(T0 + 2 * HOUR, hall.job.endsAt, "it ends now, not yesterday");
        RULES.settle(v, T0 + 2 * HOUR);
        assertEquals(21, hall.level);
    }

    @Test
    void helpInTheLibraryAndInTheUniversity() {
        v.laws.put("l-helplibrary", 5);
        v.laws.put("l-helpuniversity", 5);
        assertEquals("NOTHING_THERE", LAWS.helpGate(v, "library", 0, T0));
        for (String school : List.of("library", "university")) {
            ok(run("learn", CONTENT.growth.subjects.stream().filter(s -> s.school.equals(school) && s.roots.isEmpty()).findFirst().orElseThrow().id, 0, 0, T0));
            ok(LAWS.helpGate(v, school, 0, T0));
            long ends = v.lessons.get(school).endsAt;
            LAWS.shorten(v, school, 0, v.lessons.get(school).subject, 1_000, T0);
            assertEquals(ends - 1_000, LAWS.workEnds(v, school, 0));
        }
        LAWS.shorten(v, "library", 0, v.lessons.get("library").subject, 365 * DAY, T0 + 1);
        RULES.settle(v, T0 + 1);
        assertEquals(1, v.learned.size());
        LAWS.shorten(v, "library", 0, "", 1_000, T0 + 2); // over already: nothing happens
    }

    // ---------------------------------------------------------------- expeditions

    @Test
    void thereAre75DestinationsAndThreeSlots() {
        assertEquals(75, CONTENT.expeditions.ports.size());
        for (int level = 1; level <= 15; level++) {
            final int now = level;
            assertEquals(5, CONTENT.expeditions.ports.stream().filter(p -> p.dock == now).count());
            assertEquals(level < 4 ? 1 : level < 7 ? 2 : 3, RULES.voyages.slots(level));
        }
        assertTrue(CONTENT.expeditions.ports.stream().allMatch(p -> List.of(6, 12, 24, 48).contains(p.hours)));
        assertEquals("Bronze Age", CONTENT.eras.get(CONTENT.building("dock").at(1).era - 1).name);
        Content.PortDef ur = CONTENT.port("e-ur");
        assertEquals(6, ur.hours);
        assertEquals(Map.of("fur", 1L, "gold", 1_000L), ur.brings.loot);
    }

    @Test
    void anExpeditionTakesACitizenAndNothingElse() {
        Village young = developed(5);
        house(young, "dock").level = 1;
        RULES.settle(young, T0);
        assertEquals(1, young.voyages.size());
        young.voyages.get(0).to = "e-ur";
        young.resources.put("gold", 0L);
        long gold = young.amount("gold");
        Map<String, Long> before = Map.copyOf(young.resources);
        ok(RULES.apply(young, act("sail", "", 0, 0, 0, 1), T0));
        assertEquals(before, young.resources);
        assertEquals(1, RULES.busyCitizens(young));
        assertEquals("BUSY", RULES.apply(young, act("sail", "", 0, 0, 0, 1), T0));
        assertEquals("BUSY", RULES.apply(young, act("nextOffer", "", 0, 0, 0, 1), T0));
        assertEquals("BUSY", RULES.apply(young, act("upgrade", "", house(young, "dock").id, 0, 0, 1), T0));
        assertEquals("NOT_DONE", RULES.apply(young, act("unload", "", 0, 0, 0, 1), T0 + 6 * HOUR - 1));
        RULES.settle(young, T0 + 6 * HOUR);
        assertEquals(0, RULES.busyCitizens(young), "free when the time is up, before anybody claims");
        ok(RULES.apply(young, act("unload", "", 0, 0, 0, 1), T0 + 6 * HOUR));
        assertEquals(1, young.amount("fur") - before.get("fur"));
        assertEquals(gold + 1_000, young.amount("gold"));
        assertEquals(Map.of("fur", 1L, "gold", 1_000L), young.cargo);
        assertFalse(young.voyages.get(0).to.isEmpty(), "the next offer is there at once");
        assertEquals("NOTHING_THERE", RULES.apply(young, act("unload", "", 0, 0, 0, 1), T0 + 6 * HOUR));
    }

    /** The lesson about the freight means Food, Gold and Oil: neither the people nor the trade goods on board become more. */
    @Test
    void aLessonBringsMoreFoodGoldAndOilOnly() {
        v.learned.put(GrowthTest.subject("voyage:loot").id, 1);
        for (Content.PortDef port : CONTENT.expeditions.ports) {
            Content.RewardDef home = RULES.voyages.brings(v, port);
            port.brings.loot.forEach((what, amount) -> assertEquals(CONTENT.common(what) ? amount * 11 / 10 : amount, home.loot.get(what), port.id + " " + what));
            assertEquals(port.brings.goods, home.goods, port.id);
            assertEquals(port.brings.national, home.national, port.id);
        }
        assertEquals(1_100, RULES.voyages.brings(v, CONTENT.port("e-ur")).loot.get("gold"));
    }

    @Test
    void anUnusedOfferChangesAfterADayOrForCrowns() {
        house(v, "dock").level = 1;
        RULES.settle(v, T0);
        String first = v.voyages.get(0).to;
        assertEquals(1, CONTENT.port(first).dock);
        RULES.settle(v, T0 + DAY - 1);
        assertEquals(first, v.voyages.get(0).to);
        RULES.settle(v, T0 + DAY);
        String second = v.voyages.get(0).to;
        assertFalse(second.equals(first), "never the same one again");
        long crowns = v.amount("crowns");
        ok(run("nextOffer", "", 0, 0, T0 + DAY));
        assertEquals(crowns - 30, v.amount("crowns"));
        assertFalse(v.voyages.get(0).to.equals(second));
        assertEquals("BAD_REQUEST", run("nextOffer", "", 0, 1, T0 + DAY), "the second slot opens with level 4");
        house(v, "dock").level = 15;
        RULES.settle(v, T0 + DAY);
        assertEquals(3, v.voyages.size());
        assertEquals(3, v.voyages.stream().map(o -> o.to).distinct().count());
    }

    @Test
    void aGeneralBringsAChestAndIsAwayUntilTheReturn() {
        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").trained = true;
        v.generals.get("alexander").level = 3;
        v.leader = "alexander";
        RULES.settle(v, T0);
        assertEquals("BAD_REQUEST", run("sail", "nobunaga", 0, 0, T0), "not recruited");
        v.voyages.get(0).to = "e-ur";
        ok(run("sail", "alexander", 0, 0, T0));
        assertEquals("GENERAL_AWAY", run("sail", "alexander", 0, 1, T0));
        assertEquals("GENERAL_AWAY", run("learn", "alexander", 0, 0, T0));
        assertEquals("", RULES.growth.ready(v), "nor can the general lead an attack");
        RULES.settle(v, T0 + 6 * HOUR);
        assertEquals("alexander", RULES.growth.ready(v));
        ok(run("unload", "", 0, 0, T0 + 6 * HOUR));
        long sum = v.cargo.values().stream().mapToLong(Long::longValue).sum();
        assertTrue(sum > 1_001 || v.cargo.size() > 2, "a chest beside the cargo: " + v.cargo);
    }

    /** Speed-ups that are good for any work, and Crowns for the time that is left, bring a ship home sooner, and the General with it. No minute is free, and the freight is still brought in once. */
    @Test
    void aShipComesHomeSoonerForSpeedUpsAndCrowns() {
        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").trained = true;
        v.generals.get("alexander").level = 3;
        v.leader = "alexander";
        v.bag.clear();
        RULES.settle(v, T0);
        assertEquals("NOTHING_THERE", run("finish", Haste.VOYAGE, 0, 0, T0), "nobody is at sea");
        v.voyages.get(0).to = "e-ur";
        ok(run("sail", "alexander", 0, 0, T0));
        for (int slot : new int[] {-1, 1, 3}) {
            assertEquals("NOTHING_THERE", run("finish", Haste.VOYAGE, slot, 0, T0));
        }
        for (Content.ItemDef item : CONTENT.items.stream().filter(i -> i.minutes == 60 && !i.speeds.isEmpty()).toList()) {
            v.bag.put(item.id, 1);
            Action speed = act("speed", Haste.VOYAGE, 0, 0, 0, 1);
            speed.item = item.id;
            assertEquals(item.speeds.equals("any") ? "OK" : "BAD_REQUEST", RULES.apply(v, speed, T0), item.id);
        }
        long left = 6 * HOUR - RULES.haste.minutesMs(v, CONTENT.items.stream().filter(i -> i.minutes == 60 && i.speeds.equals("any")).findFirst().orElseThrow());
        assertEquals(T0 + left, v.voyages.get(0).endsAt);
        assertEquals(T0 + left, v.generals.get("alexander").restUntil);
        assertEquals("NOT_DONE", run("unload", "", 0, 0, T0));

        assertEquals(1, RULES.haste.crownsToEnd(v, Haste.VOYAGE, 60_000), "the last minutes are not free");
        long crowns = v.amount("crowns");
        ok(run("finish", Haste.VOYAGE, 0, 0, T0));
        assertEquals(crowns - RULES.haste.crownsForAll(left), v.amount("crowns"));
        assertEquals(0, RULES.busyCitizens(v));
        assertEquals("alexander", RULES.growth.ready(v));
        assertEquals("NOTHING_THERE", run("finish", Haste.VOYAGE, 0, 0, T0));
        v.resources.put("gold", 0L);
        ok(run("unload", "", 0, 0, T0));
        assertTrue(v.amount("gold") >= 1_000);
        assertEquals("NOTHING_THERE", run("unload", "", 0, 0, T0));
    }

    /** Whoever looks more often sees the same offers: chance falls in the order of time. */
    @Test
    void offersDoNotDependOnWhenSomebodyLooks() {
        Village often = new SystemsTest().v;
        for (long t = T0; t <= T0 + 9 * DAY; t += 7 * HOUR + 1_234) {
            RULES.settle(often, t);
        }
        RULES.settle(often, T0 + 9 * DAY);
        RULES.settle(v, T0 + 9 * DAY);
        assertEquals(v.digest(), often.digest());
    }

    // ---------------------------------------------------------------- blessings, trade, coalitions

    @Test
    void aBlessingWorksForItsTimeWheneverSomebodyLooks() {
        Village.Building farm = house(v, "farm");
        farm.since = T0;
        v.bag.put("b-crop", 2);
        Village other = new SystemsTest().v;
        house(other, "farm").since = T0;
        other.bag.put("b-crop", 2);
        ok(run("use", "b-crop", 0, 0, T0));
        ok(RULES.apply(other, act("use", "b-crop", 0, 0, 0, 1), T0));
        long rate = CONTENT.building("farm").at(farm.level).ratePerHour;
        assertEquals(VillageRules.portion(rate, 100 + CONTENT.item("b-crop").gives.get(0).amount), RULES.rate(v, CONTENT.building("farm").at(farm.level)), 1);
        assertEquals(1, v.bag.get("b-crop"));
        assertEquals("ALREADY_DONE", run("use", "b-crop", 0, 0, T0 + HOUR), "one after the other");
        v.bag.put("b-crop-2", 1);
        assertEquals("ALREADY_DONE", run("use", "b-crop-2", 0, 0, T0 + HOUR), "another size does the same");
        v.bag.remove("b-crop-2");
        assertEquals(List.of(T0 + CONTENT.item("b-crop").works * 60_000L), v.boosts.stream().map(b -> b.until).toList());
        for (long t = T0 + HOUR; t < T0 + 3 * DAY; t += 5 * HOUR) {
            RULES.settle(other, t);
        }
        RULES.settle(other, T0 + 3 * DAY);
        RULES.settle(v, T0 + 3 * DAY);
        assertEquals(v.digest(), other.digest());
        assertTrue(v.boosts.isEmpty());
        assertEquals(rate, RULES.rate(v, CONTENT.building("farm").at(farm.level)));
    }

    /** What makes a blessing better counts in tenths: four percent of ten are not nothing. */
    @Test
    void aLittleMakesABlessingBetterToo() {
        Content.ItemDef loot = CONTENT.item("b-loot");
        int usual = 10 * loot.gives.get(0).amount;
        assertEquals(usual, RULES.goods.given(v, loot, "loot"));
        v.learned.put("tech-exaltedbenefactions", 2);
        assertEquals(usual + 4, RULES.goods.given(v, loot, "loot"));
        int before = RULES.growth.tenths(v, "loot", false);
        v.bag.put("b-loot", 1);
        ok(run("use", "b-loot", 0, 0, T0));
        assertEquals(before + usual + 4, RULES.growth.tenths(v, "loot", false));
        assertEquals(before, RULES.growth.tenths(v, "loot", true), "blessings do nothing in a World War");
    }

    /** Some blessings are good for so many battles, whenever those come. */
    @Test
    void aBlessingForBattlesIsUsedUpByThem() {
        Content.ItemDef attack = CONTENT.items.stream().filter(i -> i.attacks > 0 && i.temple > 0).findFirst().orElseThrow();
        Content.ItemDef defence = CONTENT.items.stream().filter(i -> i.defences > 0 && i.temple > 0).findFirst().orElseThrow();
        stand(v, "temple");
        v.learned.put("tech-zeal", 5);
        for (Content.ItemDef i : List.of(attack, defence)) {
            i.price.keySet().forEach(good -> v.resources.put(good, 90_000L));
            ok(run("bless", i.id, 0, 0, T0));
            assertEquals("ALREADY_DONE", run("bless", i.id, 0, 0, T0));
        }
        RULES.settle(v, T0 + 300 * DAY);
        assertEquals(2, v.boosts.size(), "time does nothing to them");
        for (int n = attack.attacks; n > 0; n--) {
            RULES.goods.attacked(v, new TreeSet<>(Growth.wordsFor(CONTENT.unit("fighter"))), T0 + 300 * DAY);
            assertTrue(RULES.goods.sum(v, attack.gives.get(0).kind) > 0, "it is for others than planes");
            RULES.goods.attacked(v, new TreeSet<>(Growth.wordsFor(CONTENT.unit("soldier"))), T0 + 300 * DAY);
        }
        assertEquals(List.of(defence.id), v.boosts.stream().map(b -> b.item).toList());
        for (int n = defence.defences; n > 0; n--) {
            RULES.goods.defended(v, false, true, T0 + 300 * DAY);
            assertEquals(1, v.boosts.size(), "the town has hardly suffered");
            RULES.goods.defended(v, true, false, T0 + 300 * DAY);
        }
        assertTrue(v.boosts.isEmpty());
    }

    @Test
    void theLostComeBackWhileTheirBlessingWorks() {
        v.stock.clear();
        v.lost.put("soldier", 3);
        v.bag.put("b-retrain-1", 1);
        stand(v, "barracks");
        assertFalse(RULES.haste.replacePrice(v, RULES.haste.replacements(v)).isEmpty());
        ok(run("use", "b-retrain-1", 0, 0, T0));
        Map<String, Long> before = Map.copyOf(v.resources);
        ok(run("retrain", "", 0, 0, T0));
        assertEquals(3, v.inStock("soldier"), "at once");
        assertEquals(before, v.resources, "for nothing");
        RULES.settle(v, T0 + HOUR);
        assertFalse(RULES.haste.instant(v));
    }

    @Test
    void theVaultPaysOnceAndTakesADayToOpen() {
        stand(v, Depot.VAULT);
        v.resources.put("gold", 1_000_000L);
        ok(RULES.apply(v, act("deposit", "gold", 0, 0, 0, 50), T0));
        long kept = v.deposited;
        assertTrue(kept > 0);
        ok(run("withdraw", "", 0, 0, T0 + 3 * DAY));
        assertEquals("NOT_DONE", run("withdraw", "", 0, 0, T0 + 4 * DAY - 1));
        long gold = v.amount("gold");
        ok(run("withdraw", "", 0, 0, T0 + 4 * DAY));
        assertEquals(gold + kept, v.amount("gold") + v.deposited, "without a lesson there is no interest");
    }

    @Test
    void aTreatyWaitsForTheServer() {
        v.bag.put("p-short", 1);
        v.bag.put("p-long", 1);
        ok(run("use", "p-short", 0, 0, T0));
        ok(run("use", "p-long", 0, 0, T0));
        assertEquals(36 * HOUR, v.truceMs);
        assertTrue(v.boosts.isEmpty() && v.bag.isEmpty());
    }

    @Test
    void marcoPoloTakesRubiesWhileHeIsInTown() {
        long comes = RULES.goods.merchantComes(T0);
        assertEquals(comes + 2 * DAY, RULES.goods.merchantLeaves(comes));
        assertEquals(0, RULES.goods.merchantLeaves(comes + 2 * DAY));
        assertEquals("NOTHING_THERE", run("trade", "o-goods", 0, 0, comes - 1));
        long rubies = v.amount("rubies");
        ok(run("trade", "o-goods", 0, 0, comes));
        assertEquals(rubies - 20, v.amount("rubies"));
        assertEquals(3, v.cargo.values().stream().mapToLong(Long::longValue).sum());
        assertEquals("BAD_REQUEST", run("trade", "o-nothing", 0, 0, comes));
        v.resources.put("rubies", 0L);
        assertEquals("NOT_ENOUGH", run("trade", "o-goods", 0, 0, comes));
    }

    @Test
    void theStrongholdHasRoomForSoManyArmies() {
        int room = RULES.capacity(v, "stronghold") / CONTENT.tactic("t-phalanx").space;
        v.stock.put("t-phalanx", room - 1);
        Content.RewardDef one = new Content.RewardDef();
        one.items.put("t-bowman", 1);
        assertTrue(RULES.goods.fits(v, one));
        one.items.put("t-bowman", 2);
        assertFalse(RULES.goods.fits(v, one));
        v.stock.put("t-phalanx", room);
        v.voyages.clear();
        RULES.settle(v, T0);
        v.voyages.get(0).to = "e-memphis";
        ok(run("sail", "", 0, 0, T0));
        assertEquals("CAPACITY", run("unload", "", 0, 0, T0 + 3 * DAY));
        v.stock.put("t-phalanx", 0);
        ok(run("unload", "", 0, 0, T0 + 3 * DAY));
        assertEquals(1, v.inStock("x-egyptian"));
        assertEquals("BAD_REQUEST", run("train", "x-egyptian", 0, 0, T0 + 3 * DAY), "nobody can train them");
    }

    @Test
    void coalitionsAreFormedForOneWarAndPaidInTradeGoods() {
        int room = RULES.goods.coalitionRoom(v);
        Content.CoalitionDef first = CONTENT.coalitions.get(0);
        Map<String, Long> price = RULES.goods.coalitionPrice(v, first);
        Map<String, Long> before = Map.copyOf(v.resources);
        ok(run("form", first.id, 0, 0, T0));
        price.forEach((good, n) -> assertEquals(before.get(good) - n, v.amount(good)));
        assertEquals("ALREADY_DONE", run("form", first.id, 0, 0, T0));
        for (int i = 1; i < room; i++) {
            ok(run("form", CONTENT.coalitions.get(i).id, 0, 0, T0));
        }
        assertEquals("LIMIT_REACHED", run("form", CONTENT.coalitions.get(room).id, 0, 0, T0));
        v.formed.clear();
        v.warDay = T0 + HOUR;
        String attack = CONTENT.coalitions.stream().filter(c -> c.side.equals("attack")).findFirst().orElseThrow().id;
        String defence = CONTENT.coalitions.stream().filter(c -> c.side.equals("defence")).findFirst().orElseThrow().id;
        assertEquals("WAR_DAY", run("form", defence, 0, 0, T0), "the War Bases stay as they are");
        ok(run("form", attack, 0, 0, T0));
        RULES.settle(v, T0 + HOUR);
        assertTrue(v.formed.isEmpty(), "they go home when the war is over");
        assertEquals(0, v.warDay);
        ok(run("form", first.id, 0, 0, T0 + HOUR));
        ok(run("study", first.id, 0, 0, T0 + HOUR));
        assertEquals("BUSY", run("study", "soldier", 0, 0, T0 + HOUR));
        ok(run("claimStudy", "", 0, 0, T0 + 365 * DAY));
        assertEquals(2, v.unitLevel(first.id));
        assertTrue(RULES.goods.coalitionPrice(v, first).values().stream().mapToLong(Long::longValue).sum()
                >= price.values().stream().mapToLong(Long::longValue).sum());
    }

    // ---------------------------------------------------------------- the War Base

    @Test
    void theWarBaseIsALayoutOfItsOwnWithTheSameBuildings() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        assertFalse(RULES.warBase.own(v));
        assertEquals(RecordBuilder.layoutOf(v).stream().filter(p -> !CONTENT.building(p.type).is(Land.YARD)).count(), records.warLayoutOf(v).size(), "without a layout the town fights as it stands");
        v.buildings.removeIf(b -> CONTENT.building(b.type).is(Land.YARD));
        Map<String, Long> before = Map.copyOf(v.resources);
        ok(run("copyPlan", "war1", 0, 0, T0));
        assertEquals(before, v.resources, "for free");
        assertTrue(RULES.warBase.own(v));
        Village.Building house = house(v, "house");
        int[] town = {house.x, house.y};
        Village.Building later = stand(v, "house", 1);
        assertEquals(List.of(later), RULES.warBase.missing(v, "war1"), "what is built later is not placed by itself");
        assertEquals(RecordBuilder.layoutOf(v).size() - 1, records.warLayoutOf(v).size());
        ok(RULES.apply(v, act("plan", "war1", house.id, 0, 0, 0), T0));
        ok(RULES.apply(v, act("plan", "war1", house.id, later.x, later.y, 1), T0));
        assertEquals("NO_ROOM", RULES.apply(v, act("plan", "war1", later.id, later.x, later.y, 1), T0));
        assertEquals(List.of(town[0], town[1]), List.of(house.x, house.y), "the town stays as it is");
        assertTrue(records.warLayoutOf(v).stream().anyMatch(p -> p.type.equals("house") && p.x == later.x && p.y == later.y));
        int hall = v.buildings.get(0).id;
        ok(RULES.apply(v, act("plan", "war1", hall, 0, 0, 0), T0));
        assertFalse(RULES.warBase.own(v), "without its Town Center it is no base");
    }

    @Test
    void thereAreThreeLayoutsOfEachKind() {
        assertEquals(List.of("town1", "town2", "town3", "war1", "war2", "war3"), java.util.stream.IntStream.rangeClosed(1, 6).mapToObj(WarBase::nameOf).toList());
        for (String slot : List.of("town1", "town2", "town3", "war1", "war2", "war3")) {
            ok(run("copyPlan", slot, 0, 0, T0));
        }
        for (String slot : List.of("town0", "town4", "war0", "war4", "", "peace")) {
            assertEquals("BAD_REQUEST", run("copyPlan", slot, 0, 0, T0), slot);
        }
        ok(run("copyPlan", "war2", 0, 1, T0));
        assertEquals("BAD_REQUEST", run("copyPlan", "town2", 0, 4, T0), "no War Base becomes a town");
        ok(run("usePlan", "war2", 0, 0, T0));
        assertEquals("war2", v.warPlan);
        Village.Building later = stand(v, "house", 1);
        assertEquals("INCOMPLETE", run("usePlan", "town1", 0, 0, T0));
        ok(RULES.apply(v, act("plan", "town1", later.id, later.x, later.y, 1), T0));
        ok(run("usePlan", "town1", 0, 0, T0));
        v.buildings.remove(house(v, "commandpost"));
        assertEquals("FACILITY_REQUIRED", run("copyPlan", "war1", 0, 0, T0));
        assertEquals("FACILITY_REQUIRED", run("usePlan", "war1", 0, 0, T0));
        ok(run("clearPlan", "town1", 0, 0, T0));
    }

    /** Whoever defends comes out of a building of their own, and stays at home if it is not in the layout. Only whom a coalition sends comes from the edge of the map. */
    @Test
    void whoDefendsAWarBase() {
        v.nation = "rome";
        v.formed.add("a-maori");
        v.formed.add("a-aztecs");
        for (String id : List.of("alexander", "nobunaga", "napoleon", "churchill")) {
            v.generals.put(id, new Village.General());
            v.generals.get(id).trained = true;
            v.generals.get(id).level = id.length();
        }
        Village.Guest g = new Village.Guest();
        g.unit = "archer";
        g.level = 12;
        g.count = 7;
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        List<RecordBuilder.Host> hosts = records.hosts(v, 10, List.of(g), Map.of("t-raider", 1));
        assertEquals(List.of("alliancegate", "castle", "commandpost", "embassy", "stronghold"), hosts.stream().map(h -> h.from).toList());
        assertEquals(9, hosts.get(1).unit.length(), "one general, and the best");
        assertEquals("postsoldier", hosts.get(2).unit);
        assertEquals("toa", hosts.get(3).unit, "Aztecs attack, they do not defend");
        assertEquals(CONTENT.tactic("t-raider").amounts.get(0), hosts.get(4).count);

        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.war = true;
        edge.hosts = hosts;
        Village attacker = new Barbarians(CONTENT).warband(10, 20);
        List<Content.PlacedDef> layout = RecordBuilder.layoutOf(v);
        int before = defenders(records.build(attacker, layout, "", Map.of(), 1));
        int housed = hosts.stream().filter(h -> !h.from.equals("embassy")).mapToInt(h -> h.count).sum();
        BattleRecord r = records.build(attacker, layout, "", Map.of(), 1, edge);
        assertEquals(before + housed, defenders(r));
        assertEquals(List.of("toa " + hosts.get(3).count), r.rescuers.stream().map(c -> r.unitStats.get(c.stat).type + " " + c.count).toList());
        layout.removeIf(p -> p.type.equals("alliancegate"));
        assertEquals(before + housed - 7, defenders(records.build(attacker, layout, "", Map.of(), 1, edge)));
    }

    /** Four perks of an alliance that count in battles, each compared with the level before it. */
    @Test
    void perksCountForWhatTheySay() {
        Village attacker = new Barbarians(CONTENT).warband(18, 50);
        attacker.generals.put("napoleon", new Village.General());
        attacker.generals.get("napoleon").trained = true;
        attacker.generals.get("napoleon").level = 1;
        attacker.leader = "napoleon";
        List<Content.TacticDef> hired = CONTENT.tactics.stream().filter(t -> t.facility.equals(Land.CAMP) && t.kind.equals("troops")).toList();
        attacker.stock.put("t-phalanx", 1);
        attacker.stock.put("firstaid", 1);
        attacker.stock.put(hired.get(0).id, 1);
        TreeMap<Integer, BattleRecord> at = new TreeMap<>();
        for (int level : new int[] {15, 16, 17, 18, 19, 23, 24}) {
            attacker.allianceLevel = level;
            at.put(level, new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 1, RecordBuilder.Edge.of(CONTENT, level, 0)));
        }
        assertEquals(new RecordBuilder(CONTENT, RULES).ticks(32_000), at.get(16).rallyPause, "the next rally comes sooner, in whole seconds");
        assertEquals(at.get(16).rallyPause, at.get(17).rallyPause);

        // percentages add up, and all these troops have 10 from the seventh perk already
        assertEquals(damage(at.get(16), hired.get(0).id) * 120 / 110, damage(at.get(17), hired.get(0).id), 2, "mercenaries");
        assertEquals(damage(at.get(16), "t-phalanx"), damage(at.get(17), "t-phalanx"), "whoever comes from the Stronghold is no mercenary");
        assertEquals(damage(at.get(16), ""), damage(at.get(17), ""), "nor is the army");

        assertEquals(0, fervour(at.get(18)));
        assertEquals(15, fervour(at.get(19)), "Generals strike faster during a rally");
        attacker.allianceLevel = 19;
        assertEquals(15, fervour(new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 1)), "in every attack");

        assertEquals(aid(at.get(23)) * 110 / 100, aid(at.get(24)), 1, "whatever heals");
        assertEquals(healing(at.get(23), "supplywagon") * 120 / 110, healing(at.get(24), "supplywagon"), 2);
        assertEquals(damage(at.get(23), ""), damage(at.get(24), ""));
    }

    /** Of the troops a tactic brings, or of everybody in the army who does not heal. */
    private static int damage(BattleRecord r, String tactic) {
        if (!tactic.isEmpty()) {
            return r.unitStats.get(r.tactics.stream().filter(t -> t.type.equals(tactic)).findFirst().orElseThrow().stat).damage;
        }
        return r.army.stream().map(a -> r.unitStats.get(a.stat)).filter(u -> !u.heals).mapToInt(u -> u.damage).sum();
    }

    private static int healing(BattleRecord r, String who) {
        return r.army.stream().map(a -> r.unitStats.get(a.stat)).filter(u -> u.type.equals(who)).findFirst().orElseThrow().damage;
    }

    private static int aid(BattleRecord r) {
        return r.tactics.stream().filter(t -> t.type.equals("firstaid")).findFirst().orElseThrow().amount;
    }

    /** How much faster the General strikes during a rally; nobody else does. */
    private static int fervour(BattleRecord r) {
        r.unitStats.stream().filter(u -> !u.type.equals("napoleon") && u.extra != null).forEach(u -> assertEquals(0, u.extra.ralliedRate, u.type));
        BattleRecord.ExtraStat extra = r.unitStats.stream().filter(u -> u.type.equals("napoleon")).findFirst().orElseThrow().extra;
        return extra == null ? 0 : extra.ralliedRate;
    }

    static int defenders(BattleRecord r) {
        return r.structures.stream().flatMap(s -> s.guards.stream()).mapToInt(g -> g.count).sum();
    }

    /** Every reward that anything promises can be given, and says what it was. */
    @Test
    void everyRewardArrives() {
        List<Content.RewardDef> all = new ArrayList<>();
        CONTENT.expeditions.ports.forEach(p -> all.add(p.brings));
        CONTENT.merchant.offers.forEach(o -> all.add(o.brings));
        for (Content.EventDef e : CONTENT.events.list) {
            e.track.forEach(s -> all.addAll(List.of(s.free, s.paid)));
            e.places.forEach(p -> all.add(p.brings));
            e.group.forEach(p -> all.add(p.brings));
            e.stages.forEach(s -> all.add(s.chest));
        }
        CONTENT.season.ranks.forEach(r -> all.add(r.brings));
        CONTENT.season.allianceRanks.forEach(r -> all.add(r.brings));
        all.addAll(CONTENT.daily.chests);
        all.addAll(CONTENT.daily.strikes.chests);
        CONTENT.leagues.forEach(l -> all.addAll(l.boat));
        CONTENT.alliances.tournament.rewards.forEach(d -> d.forEach(s -> s.forEach(t -> all.add(t.brings))));
        CONTENT.daily.victory.chests.forEach(t -> all.add(t.brings));
        CONTENT.recruits.rewards.forEach(t -> all.add(t.brings));
        for (Content.RewardDef r : all) {
            TreeMap<String, Long> note = new TreeMap<>();
            CONTENT.resources.forEach(c -> v.resources.put(c.id, 0L));
            Map<String, Long> before = Map.copyOf(v.resources);
            Map<String, Integer> bag = Map.copyOf(v.bag);
            Map<String, Integer> stock = Map.copyOf(v.stock);
            RULES.goods.give(v, r, note);
            assertFalse(note.isEmpty(), "a reward of nothing");
            RULES.goods.worth(r, RULES.era(v)).forEach((what, n) -> assertEquals(n, note.getOrDefault(what, 0L) + note.getOrDefault(Goods.LOST + what, 0L), what));
            note.forEach((what, n) -> {
                if (what.startsWith(Goods.LOST)) { // the store is full to the brim
                    String full = what.substring(Goods.LOST.length());
                    assertEquals(RULES.storage(v, full), v.amount(full));
                    return;
                }
                long now = CONTENT.tactic(what) != null ? v.inStock(what) - stock.getOrDefault(what, 0)
                        : CONTENT.item(what) != null ? v.bag.get(what) - bag.getOrDefault(what, 0) : v.amount(what) - before.getOrDefault(what, 0L);
                assertEquals(n, now, what);
            });
        }
    }
}
