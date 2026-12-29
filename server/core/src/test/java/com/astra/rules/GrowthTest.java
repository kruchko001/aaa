package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.BattleRecord;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Every ladder is long and has a last step, and every way of growing adds to the same plain sums. */
class GrowthTest {
    static final Growth GROWTH = RULES.growth;
    static final long YEAR = 365L * 86_400_000L;

    static final int LAST = CONTENT.eras.size();

    Village v = developed(LAST);

    GrowthTest() {
        v.resources.put("food", 90_000_000L);
    }

    static void ok(String code) {
        assertEquals("OK", code);
    }

    String run(String type, String target, int building, int x, long now) {
        return RULES.apply(v, act(type, target, building, x, 0, 1), now);
    }

    Village.Find find(String house, String kind, int rank) {
        Village.Find f = new Village.Find();
        f.id = v.nextId++;
        f.house = house;
        f.kind = kind;
        f.rank = rank;
        v.finds.add(f);
        return f;
    }

    /** What teaches most of this kind. */
    static Content.SubjectDef subject(String kind) {
        return CONTENT.growth.subjects.stream().filter(s -> worth(s, kind) > 0).max(java.util.Comparator.comparingInt(s -> worth(s, kind))).orElseThrow();
    }

    /** What somebody who has mastered it gets of this kind, in tenths. */
    static int worth(Content.SubjectDef s, String kind) {
        return s.gives.stream().filter(g -> g.kind.equals(kind)).mapToInt(g -> g.level == 0 ? g.tenths * s.most : g.tenths).sum();
    }

    /** Learns one thing to its end and returns when that was. */
    private long master(String what, long now) {
        for (int level = GROWTH.levelOf(v, what) + 1; level <= GROWTH.most(what); level++) { // a master who came as a general has learned something before
            GROWTH.lessonPrice(v, what, level).forEach((r, n) -> v.resources.put(r, n)); // some take materials from the Manufactory as well
            ok(run("learn", what, 0, 0, now));
            if (!v.lessons.isEmpty()) { // the first level of a general takes no time
                now = v.lessons.get(GROWTH.houseOf(what)).endsAt;
                RULES.settle(v, now);
            }
            assertEquals(level, GROWTH.levelOf(v, what));
        }
        assertEquals("MAX_LEVEL", GROWTH.lessonGate(v, what), what);
        assertEquals("MAX_LEVEL", run("learn", what, 0, 0, now), what);
        return now;
    }

    @Test
    void theLibraryHas564TechnologiesAndTheUniversity304Skills() {
        Map<String, Integer> all = new java.util.TreeMap<>(); // in the 18 ages of today; another age brings more of them
        for (Content.SubjectDef s : CONTENT.growth.subjects) {
            int levels = (int) IntStream.rangeClosed(1, GROWTH.most(s.id)).filter(level -> GROWTH.lessonEra(s.id, level) <= 18).count();
            all.merge(s.school, s.school.equals(Growth.UNIVERSITY) ? Math.min(1, levels) : levels, Integer::sum); // every step of a technology is one; a skill is one with all its levels
        }
        assertEquals(Map.of("library", 564, "university", 304, "dronefactory", 44, "waracademy", 58), all);
        assertEquals(Map.of("library", 7L, "university", 22L), CONTENT.growth.fields.stream().collect(java.util.stream.Collectors.groupingBy(f -> f.school, java.util.stream.Collectors.counting())));
    }

    @Test
    void everythingThatCanBeLearnedHasALastLevel() {
        stand(v, Command.DRONES);
        stand(v, "waracademy");
        long now = T0;
        List<Content.SubjectDef> left = new java.util.ArrayList<>(CONTENT.growth.subjects);
        while (!left.isEmpty()) { // what builds on something else comes after it
            Content.SubjectDef s = left.stream().filter(x -> GROWTH.prepared(v, x)).findFirst().orElseThrow();
            left.remove(s);
            now = master(s.id, now);
        }
        for (Content.UnitDef u : CONTENT.units) {
            if (u.general && !u.id.equals("ironside")) { // he learns from manuals only
                now = master(u.id, now);
            }
        }
        assertEquals(CONTENT.growth.subjects.stream().mapToInt(x -> x.most).sum(), v.stats.get("learned") + v.stats.get("practised"));
    }

    @Test
    void everyBuildingHasALastLevelToo() {
        for (Content.BuildingDef b : CONTENT.buildings) {
            Village rich = developed(LAST);
            Village.Building it = rich.buildings.stream().filter(x -> x.type.equals(b.id)).findFirst().orElse(null);
            if (it == null) {
                it = stand(rich, b.id, 1);
            }
            it.level = b.levels.size();
            rich.paved = b.id.equals(Land.ROAD) ? it.level : 1; // all roads have one level
            assertEquals("MAX_LEVEL", RULES.apply(rich, act("upgrade", "", it.id, 0, 0, 1), T0), b.id);
        }
    }

    @Test
    void everyPriceFitsIntoTheStoresOfItsAge() {
        for (int era = 5; era <= LAST; era++) {
            int later = Math.min(LAST, era + 3); // in the research some lessons are too dear for the stores of the age that opens them
            Village rich = developed(later);
            for (Content.BuildingDef b : CONTENT.buildings) {
                if (b.levels.get(0).stores.isEmpty() || b.maxByEra.get(later - 1) == 0 || b.category.equals("growth") || b.group > 0) {
                    continue;
                }
                for (int n = 0; n < b.maxByEra.get(later - 1); n++) {
                    stand(rich, b.id);
                }
            }
            for (Content.SubjectDef s : CONTENT.growth.subjects) {
                for (int level = 1; level <= s.most; level++) {
                    if (GROWTH.lessonEra(s.id, level) == era) {
                        for (Map.Entry<String, Long> e : GROWTH.lessonPrice(new Village(), s.id, level).entrySet()) {
                            assertTrue(e.getValue() <= RULES.storage(rich, e.getKey()),
                                    s.id + " " + level + " in age " + era + ": " + e + " > " + RULES.storage(rich, e.getKey()));
                        }
                    }
                }
            }
        }
    }

    @Test
    void theHouseDecidesHowFarItGoes() {
        Village young = developed(7);
        for (String who : List.of("alexander", "ripley")) {
            int level = 1;
            for (; GROWTH.lessonHouse(who, level) <= GROWTH.houseLevel(young, "castle"); level++) {
                assertEquals("OK", GROWTH.lessonGate(young, who));
                if (who.equals("ripley")) {
                    young.commanders.put(who, level);
                } else {
                    young.generals.computeIfAbsent(who, k -> new Village.General()).level = level;
                }
            }
            assertEquals("FACILITY_REQUIRED", GROWTH.lessonGate(young, who));
            assertEquals(who.equals("ripley") ? 5 : 11, level);
        }
        Content.SubjectDef s = CONTENT.growth.subjects.stream().filter(x -> x.school.equals("library") && x.roots.isEmpty() && GROWTH.lessonEra(x.id, 1) == 8).findFirst().orElseThrow();
        assertEquals("FACILITY_REQUIRED", GROWTH.lessonGate(young, s.id));
        assertEquals("OK", GROWTH.lessonGate(developed(8), s.id));
        assertEquals("FACILITY_REQUIRED", GROWTH.lessonGate(developed(5), "alexander"));
        assertEquals("BAD_REQUEST", GROWTH.lessonGate(young, "soldier"));
    }

    @Test
    void aChainIsLearnedInItsOrder() {
        Content.SubjectDef both = CONTENT.growth.subjects.stream().filter(x -> !x.any && x.roots.size() == 2 && x.roots.values().stream().allMatch(n -> n > 1)).findFirst().orElseThrow();
        assertEquals("LESSON_REQUIRED", GROWTH.lessonGate(v, both.id));
        v.learned.putAll(both.roots);
        assertEquals("OK", GROWTH.lessonGate(v, both.id));
        for (Map.Entry<String, Integer> e : both.roots.entrySet()) {
            v.learned.put(e.getKey(), e.getValue() - 1);
            assertEquals("LESSON_REQUIRED", GROWTH.lessonGate(v, both.id), "each of them, and as far as that");
            v.learned.put(e.getKey(), e.getValue());
        }
        Content.SubjectDef either = CONTENT.growth.subjects.stream().filter(x -> x.any && x.roots.size() == 2).findFirst().orElseThrow();
        for (Map.Entry<String, Integer> e : either.roots.entrySet()) {
            v.learned.clear();
            assertEquals("LESSON_REQUIRED", GROWTH.lessonGate(v, either.id));
            v.learned.put(e.getKey(), e.getValue());
            assertEquals("OK", GROWTH.lessonGate(v, either.id), "one of them is enough");
        }
    }

    /** A Strike skill is paid in Sapphires and in nothing else. */
    @Test
    void strikeSkillsArePaidInSapphires() {
        Content.SubjectDef s = CONTENT.growth.subjects.stream().filter(x -> GROWTH.strikes(x.id) && x.roots.isEmpty()).findFirst().orElseThrow();
        long price = GROWTH.lessonPrice(v, s.id, 1).get(Growth.SAPPHIRES);
        assertEquals(java.util.Set.of(Growth.SAPPHIRES), GROWTH.lessonPrice(v, s.id, 1).keySet());
        v.resources.put(Growth.SAPPHIRES, price - 1);
        assertEquals("NOT_ENOUGH", run("learn", s.id, 0, 0, T0));
        v.resources.put(Growth.SAPPHIRES, price);
        ok(run("learn", s.id, 0, 0, T0));
        assertEquals(0L, v.amount(Growth.SAPPHIRES));
        RULES.settle(v, T0 + GROWTH.lessonMs(v, s.id, 1));
        assertEquals(1, GROWTH.levelOf(v, s.id));
    }

    /** One resource pays a technology or a skill, and a skill keeps citizens busy as long as it is studied. */
    @Test
    void oneResourceAndSomeCitizens() {
        for (Content.SubjectDef s : CONTENT.growth.subjects) {
            if (!s.pays.isEmpty()) {
                assertEquals(java.util.Set.of(s.pays), GROWTH.lessonPrice(v, s.id, 1).keySet(), s.id);
            }
            assertTrue(s.school.equals("university") || s.citizens == 0, s.id);
        }
        Content.SubjectDef s = CONTENT.growth.subjects.stream().filter(x -> x.citizens > 0 && x.roots.isEmpty()).findFirst().orElseThrow();
        int free = RULES.citizens(v) - RULES.busyCitizens(v);
        ok(run("learn", s.id, 0, 0, T0));
        assertEquals(free - s.citizens, RULES.citizens(v) - RULES.busyCitizens(v));
        ok(run("cancelLesson", "university", 0, 0, T0));
        assertEquals(free, RULES.citizens(v) - RULES.busyCitizens(v));
        while (RULES.citizens(v) - RULES.busyCitizens(v) >= s.citizens) { // the others build
            Village.Building b = stand(v, "wall", 0);
            b.job = new Village.Job();
            b.job.endsAt = T0 + YEAR;
        }
        assertEquals("NO_CITIZEN", run("learn", s.id, 0, 0, T0));
        v.learned.put(subject("citizens:university").id, subject("citizens:university").most);
        assertTrue(GROWTH.helpers(v, s.id) < s.citizens);
        ok(run("learn", s.id, 0, 0, T0));
    }

    /** One of the masters comes along as a general, and more than one general can ride. */
    @Test
    void aGeneralComesWithALesson() {
        Content.SubjectDef s = CONTENT.growth.subjects.stream().filter(x -> x.gives.stream().anyMatch(g -> g.kind.startsWith("joins:"))).findFirst().orElseThrow();
        Content.GainDef gain = s.gives.stream().filter(g -> g.kind.startsWith("joins:")).findFirst().orElseThrow();
        String who = gain.kind.substring("joins:".length());
        v.learned.putAll(s.roots);
        ok(run("learn", s.id, 0, 0, T0));
        RULES.settle(v, T0 + YEAR);
        assertEquals(gain.tenths / 10, v.generals.get(who).level);
        assertEquals(List.of(), GROWTH.riders(v), "nobody has paid for the first attack");
        v.generals.get(who).trained = true;
        assertEquals(List.of(who), GROWTH.riders(v));
        v.generals.get(who).level = 40;
        GROWTH.lessonGate(v, s.id);
        assertEquals(40, v.generals.get(who).level, "nobody forgets anything");
        for (String other : List.of("alexander", "nobunaga", "napoleon")) {
            v.generals.put(other, new Village.General());
            v.generals.get(other).trained = true;
            v.generals.get(other).level = other.equals("napoleon") ? 9 : 5;
        }
        v.generals.get(who).level = 1;
        assertEquals(List.of(who), GROWTH.riders(v), "one alone, as long as nobody has learned more");
        Content.SubjectDef more = subject("most:generals");
        v.learned.put(more.id, more.most);
        assertEquals(List.of(who, "napoleon"), GROWTH.riders(v).subList(0, 2), "the leader, then the best of the others");
        assertEquals(1 + worth(more, "most:generals") / 10, GROWTH.riders(v).size());
        v.generals.get("napoleon").restUntil = T0 + 2 * YEAR;
        assertFalse(GROWTH.riders(v).contains("napoleon"));
        v.generals.get(who).restUntil = T0 + 2 * YEAR;
        assertFalse(GROWTH.riders(v).contains(who), "whoever rests stays at home, the leader too");
    }

    @Test
    void eachHouseTeachesOneLessonAndACancelledOneCostsNothing() {
        List<Content.SubjectDef> open = CONTENT.growth.subjects.stream().filter(s -> s.school.equals("library") && s.roots.isEmpty()).toList();
        ok(run("learn", "nobunaga", 0, 0, T0));
        assertEquals(1, v.generals.get("nobunaga").level, "a general comes at once, and only learns more in the Castle");
        assertTrue(v.lessons.isEmpty());
        CONTENT.resources.forEach(r -> v.resources.put(r.id, RULES.storage(v, r.id)));
        Map<String, Long> before = Map.copyOf(v.resources);
        ok(run("learn", open.get(0).id, 0, 0, T0));
        assertEquals("BUSY", run("learn", open.get(1).id, 0, 0, T0));
        ok(run("learn", CONTENT.growth.subjects.stream().filter(s -> s.school.equals("university") && s.roots.isEmpty()).findFirst().orElseThrow().id, 0, 0, T0));
        ok(run("learn", "nobunaga", 0, 0, T0));
        for (String house : List.of("library", "university", "castle")) {
            ok(run("cancelLesson", house, 0, 0, T0 + 1));
        }
        assertEquals(before, v.resources);
        assertEquals("NOTHING_THERE", run("cancelLesson", "castle", 0, 0, T0 + 1));
    }

    @Test
    void everySourceAddsToOneSum() {
        Content.SubjectDef s = subject("guard:hp:all");
        v.learned.put(s.id, s.most);
        int learned = worth(s, "guard:hp:all") / 10;
        assertEquals(learned, GROWTH.sum(v, "guard:hp:all", false));
        ok(run("display", "home", MuseumTest.crafted(v, "armor", "home", 5, "guard:hp:all", "guard:hp:all", "guns:tower", "strength:tower", "strength:tower").id, 0, T0));
        int shown = RULES.museum.sum(v, "guard:hp:all", "home");
        assertTrue(shown > 0);
        assertEquals(learned + shown, GROWTH.sum(v, "guard:hp:all", false));
        assertEquals(learned, GROWTH.sum(v, "guard:hp:all", true), "at home it does not count in a war");
        ok(run("display", "war", MuseumTest.crafted(v, "armor", "war", 5, "guard:hp:all", "guard:hp:all", "guns:tower", "strength:tower", "strength:tower").id, 0, T0));
        assertEquals(learned + shown, GROWTH.sum(v, "guard:hp:all", true));
        Content.BuildingDef wonder = CONTENT.buildings.stream().filter(b -> b.gives.stream().anyMatch(t -> t.kind.equals("guard:hp:all"))).findFirst().orElseThrow();
        stand(v, wonder.id, wonder.levels.size());
        int stone = wonder.gives.stream().filter(t -> t.kind.equals("guard:hp:all")).mapToInt(t -> t.amount).sum();
        assertEquals(learned + shown + stone, GROWTH.sum(v, "guard:hp:all", true));
    }

    @Test
    void timeNeverFallsBelowItsFloor() {
        Content fast = Content.loadBundled();
        Content.SubjectDef s = subject("building");
        fast.kind("building").taught.stream().filter(g -> g.subject.equals(s.id)).findFirst().orElseThrow().tenths = 100_000;
        v.learned.put(s.id, s.most);
        Content.BuildingDef d = CONTENT.building("towncenter");
        assertEquals(d.at(5).seconds * 1000L * (100 - Growth.MOST_OFF) / 100, new VillageRules(fast).buildMs(v, d, 5));
    }

    @Test
    void whatWaitsInTheWorksStaysWhenTheIncomeChanges() {
        Village.Building farm = stand(v, "farm", 3);
        long now = T0 + 600_000;
        long waits = RULES.waiting(v, farm, now);
        assertTrue(waits > 0);
        Village.Find crown = MuseumTest.crafted(v, "jewelry", "home", 5, "rate:food", "rate:food", "vault", "vault", "vault");
        long rate = RULES.rate(v, CONTENT.building("farm").at(farm.level));
        ok(run("display", "home", crown.id, 0, now));
        assertTrue(RULES.rate(v, CONTENT.building("farm").at(farm.level)) > rate);
        assertEquals(waits, RULES.waiting(v, farm, now), 1);
        Content.BuildingDef wonder = CONTENT.buildings.stream().filter(b -> b.gives.stream().anyMatch(t -> t.kind.equals("rate:food"))).findFirst().orElseThrow();
        Village.Building m = stand(v, wonder.id, wonder.levels.size() - 1);
        m.job = new Village.Job();
        m.job.endsAt = now;
        RULES.settle(v, now + 1);
        assertEquals(wonder.levels.size(), m.level);
        assertEquals(waits, RULES.waiting(v, farm, now), 1);
        ok(run("raze", "", m.id, 0, now));
        assertEquals(waits, RULES.waiting(v, farm, now), 1);
    }

    @Test
    void aGeneralGrowsWithEveryLevelUpToTheLast() {
        for (Content.UnitDef u : CONTENT.units) {
            if (!u.general) {
                continue;
            }
            int hp = 0;
            int last = GROWTH.most(u.id);
            for (int level = 1; level <= last; level++) {
                int now = GROWTH.leaderAt(u.id, level).hp;
                assertTrue(now > hp, u.id + " " + level);
                hp = now;
            }
            assertEquals(hp, GROWTH.leaderAt(u.id, last + 1).hp, "there is nothing above the last level");
            assertEquals(u.id.equals("ironside") ? u.era : LAST, GROWTH.lessonEra(u.id, last), "only Björn Ironside, whom manuals raise, does not wait for an age");
        }
    }

    private boolean marches(String who) {
        return RULES.command.army(v).stream().anyMatch(one -> one.item.equals(who));
    }

    @Test
    void theLeaderRidesUnlessTheGeneralRests() {
        assertEquals("", GROWTH.ready(v));
        assertEquals("BAD_REQUEST", run("lead", "nobunaga", 0, 0, T0));
        ok(run("learn", "nobunaga", 0, 0, T0));
        RULES.settle(v, T0 + YEAR);
        assertEquals("", GROWTH.ready(v));
        v.generals.get("nobunaga").trained = true;
        assertEquals("nobunaga", GROWTH.ready(v), "the first general leads without being asked");
        assertTrue(marches("nobunaga"));
        v.generals.get("nobunaga").restUntil = T0 + YEAR + 1000;
        assertFalse(marches("nobunaga"));
        RULES.settle(v, T0 + YEAR + 1000);
        assertTrue(marches("nobunaga"));
    }

    /** Each attack of a general costs oil, more with every level, and the third one at the same time costs twice as much. Before there is oil it costs nothing. */
    @Test
    void generalsAndTheDroneAreTrainedForEveryAttack() {
        Village early = developed(7);
        early.generals.put("alexander", new Village.General());
        early.generals.get("alexander").level = 1;
        early.leader = "alexander";
        assertEquals("alexander", GROWTH.ready(early));
        assertEquals("NOTHING_THERE", RULES.apply(early, act("train", "alexander", 0, 0, 0, 1), T0));

        Village late = developed(18);
        late.nation = "greece";
        late.resources.put("oil", 100_000L);
        for (String id : List.of("alexander", "zhukov", "napoleon")) {
            late.generals.put(id, new Village.General());
            late.generals.get(id).level = 1;
        }
        late.leader = "alexander";
        assertEquals("", GROWTH.ready(late));
        assertEquals("FACILITY_REQUIRED", RULES.apply(late, act("train", "hannibal", 0, 0, 0, 1), T0));
        ok(RULES.apply(late, act("train", "alexander", 0, 0, 0, 1), T0));
        assertEquals("alexander", GROWTH.ready(late));
        assertEquals(100_000L - 320, late.amount("oil"));
        assertEquals("NOTHING_THERE", RULES.apply(late, act("train", "alexander", 0, 0, 0, 1), T0));
        ok(RULES.apply(late, act("train", "zhukov", 0, 0, 0, 1), T0));
        assertEquals(100_000L - 320 - 361, late.amount("oil"));
        assertEquals(Map.of("oil", 640L), GROWTH.trainingPrice(late, "napoleon"), "the third one");
        late.generals.get("napoleon").level = 120;
        assertEquals(Map.of("oil", 2 * 1205L), GROWTH.trainingPrice(late, "napoleon"));
        late.generals.get("napoleon").restUntil = T0 + 1000;
        assertEquals("BUSY", RULES.apply(late, act("train", "napoleon", 0, 0, 0, 1), T0));
        late.generals.get("napoleon").restUntil = 0;
        late.resources.put("oil", 2_409L);
        assertEquals("NOT_ENOUGH", RULES.apply(late, act("train", "napoleon", 0, 0, 0, 1), T0));

        late.buildings.removeIf(b -> b.type.equals(Command.DRONES));
        assertEquals("FACILITY_REQUIRED", RULES.apply(late, act("train", Command.DRONES, 0, 0, 0, 1), T0));
        stand(late, Command.DRONES, 3);
        late.resources.put("oil", 5_000L);
        ok(RULES.apply(late, act("train", Command.DRONES, 0, 0, 0, 1), T0));
        assertTrue(late.fuelled);
        assertEquals(0, late.amount("oil"));
    }

    @Test
    void oneWonderOfEachAge() {
        Village poor = developed(9);
        List<Content.BuildingDef> four = CONTENT.buildings.stream().filter(b -> b.group == 7).toList();
        assertEquals(4, four.size());
        Village.Building first = stand(poor, four.get(0).id, 1);
        for (Content.NamedDef r : CONTENT.resources) {
            poor.resources.put(r.id, 90_000_000L);
        }
        Village.Building spot = stand(poor, four.get(1).id, 1);
        poor.buildings.remove(spot);
        assertEquals("ONE_OF_GROUP", RULES.apply(poor, VillageRulesTest.place(four.get(1).id, spot.x, spot.y), T0));
        ok(RULES.apply(poor, act("raze", "", first.id, 0, 0, 1), T0));
        ok(RULES.apply(poor, VillageRulesTest.place(four.get(1).id, spot.x, spot.y), T0));
        assertEquals("BAD_REQUEST", RULES.apply(poor, act("raze", "", 1, 0, 0, 1), T0));
        assertEquals("BUSY", RULES.apply(poor, act("raze", "", GROWTH.wonder(poor, 7).id, 0, 0, 1), T0));
    }

    /** One wonder takes the place of another for 600 Crowns, with all the stages that one had. */
    @Test
    void aWonderTakesThePlaceOfAnother() {
        Village v = developed(9);
        Village.Building b = stand(v, "angkorwat", CONTENT.building("angkorwat").levels.size());
        b.since = T0 - YEAR;
        v.resources.put("crowns", 599L);
        assertEquals("BAD_REQUEST", RULES.apply(v, act("replace", "pyramids", b.id, 0, 0, 1), T0), "of another age");
        assertEquals("BAD_REQUEST", RULES.apply(v, act("replace", "angkorwat", b.id, 0, 0, 1), T0));
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("replace", "versailles", b.id, 0, 0, 1), T0));
        v.resources.put("crowns", 601L);
        ok(RULES.apply(v, act("replace", "versailles", b.id, 0, 0, 1), T0));
        assertEquals(List.of("versailles", CONTENT.building("versailles").levels.size(), 1L), List.of(b.type, b.level, v.amount("crowns")));
        b.level = 3; // one that is not finished costs nothing
        ok(RULES.apply(v, act("replace", "angkorwat", b.id, 0, 0, 1), T0));
        assertEquals(List.of("angkorwat", 3, 1L), List.of(b.type, b.level, v.amount("crowns")));
        assertEquals(b, GROWTH.wonder(v, 7));
    }

    /** Neither taking a wonder down nor putting another one in its place costs a player level, and building the next one there brings none. */
    @Test
    void aWonderBringsItsXpOnce() {
        Village v = developed(9);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        int without = RULES.xp(v);
        for (int round = 0; round < 3; round++) {
            Village.Building b = stand(v, "pyramids", CONTENT.building("pyramids").levels.size());
            int with = RULES.xp(v);
            assertEquals(without + CONTENT.building("pyramids").levels.stream().mapToInt(l -> l.xp).sum(), with, "round " + round);
            ok(RULES.apply(v, act("raze", "", b.id, 0, 0, 1), T0));
            assertEquals(with, RULES.xp(v));
        }
        Village.Building other = stand(v, "stonehenge", 1);
        int before = RULES.xp(v);
        v.resources.put("crowns", 9_999L);
        ok(RULES.apply(v, act("replace", "pyramids", other.id, 0, 0, 1), T0));
        assertEquals(before, RULES.xp(v));
    }

    /** Whichever army comes, there is room for it; the device, which does not know who it will be, says the same as the server. */
    @Test
    void theTajMahalSendsWhoeverFits() {
        Village v = developed(18);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        Village.Building taj = stand(v, "tajmahal", CONTENT.building("tajmahal").levels.size());
        stand(v, "mercenarycamp");
        taj.since = 0;
        v.stock.keySet().removeIf(id -> CONTENT.tactic(id) != null);
        Content.TacticDef small = CONTENT.tactics.stream().filter(t -> t.facility.equals("mercenarycamp")).min(java.util.Comparator.comparingInt(t -> t.space)).orElseThrow();
        while (RULES.usedCapacity(v, "mercenarycamp") + small.space <= RULES.capacity(v, "mercenarycamp")) {
            for (long luck = 0; luck < 20; luck++) {
                Village one = LandTest.copy(v);
                one.luck = luck;
                Village device = LandTest.copy(v);
                device.luck = 0;
                assertEquals(RULES.apply(device, act("gift", "", taj.id, 0, 0, 1), T0), RULES.apply(one, act("gift", "", taj.id, 0, 0, 1), T0));
            }
            v.stock.merge(small.id, 1, Integer::sum);
        }
        assertEquals("CAPACITY", RULES.apply(v, act("gift", "", taj.id, 0, 0, 1), T0));
    }

    /** Some wonders have something to fetch every 23 hours; the Space Needle brings all of that forward once a week. */
    @Test
    void wondersGiveSomethingEveryDay() {
        long day = 82_800_000L;
        Village v = developed(18);
        v.nation = "greece";
        v.luck = 5;
        v.learned.clear();
        v.finds.clear();
        v.resources.clear();
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        Village.Building cathedral = stand(v, "notredame", 1);
        assertEquals("NOTHING_THERE", RULES.apply(v, act("gift", "", cathedral.id, 0, 0, 1), T0 + day), "nothing comes of a wonder before its last stage");
        cathedral.level = CONTENT.building("notredame").levels.size();
        Village.Building sphere = stand(v, "unisphere", CONTENT.building("unisphere").levels.size());
        Village.Building needle = stand(v, "spaceneedle", CONTENT.building("spaceneedle").levels.size());
        Village.Building taj = stand(v, "tajmahal", CONTENT.building("tajmahal").levels.size());
        stand(v, "mercenarycamp");
        for (Village.Building b : List.of(cathedral, sphere, needle, taj)) {
            b.since = T0;
        }
        assertEquals("NOTHING_THERE", RULES.apply(v, act("gift", "", cathedral.id, 0, 0, 1), T0 + day - 1));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("gift", "", 1, 0, 0, 1), T0 + day));
        ok(RULES.apply(v, act("gift", "", cathedral.id, 0, 0, 1), T0 + day));
        assertEquals(Map.of("gold", 70_000L), v.cargo);
        for (int i = 1; i < 30; i++) {
            ok(RULES.apply(v, act("gift", "", sphere.id, 0, 0, 1), T0 + i * day));
            assertTrue(v.cargo.get("rubies") >= 10 && v.cargo.get("rubies") <= 30, "" + v.cargo);
            v.resources.remove("rubies");
        }
        long later = T0 + 30 * day;
        v.stock.keySet().removeIf(id -> CONTENT.tactic(id) != null);
        ok(RULES.apply(v, act("gift", "", taj.id, 0, 0, 1), later));
        assertEquals(1, v.cargo.size());
        assertEquals("mercenarycamp", CONTENT.tactic(v.cargo.firstKey()).facility);
        assertEquals(1, v.inStock(v.cargo.firstKey()));
        assertEquals("NOTHING_THERE", RULES.apply(v, act("gift", "", taj.id, 0, 0, 1), later));
        ok(RULES.apply(v, act("gift", "", needle.id, 0, 0, 1), later));
        assertEquals("NOTHING_THERE", RULES.apply(v, act("gift", "", needle.id, 0, 0, 1), later + 604_799_999L));
        assertTrue(RULES.wonders.readyAt(v, taj) <= later && RULES.wonders.readyAt(v, sphere) <= later);
    }

    /** The Lotus Temple opens for six hours, and gives twice as much when there is peace. */
    @Test
    void theLotusTempleOpens() {
        for (int peace = 0; peace < 2; peace++) {
            Village v = developed(18);
            Village.Building lotus = stand(v, "lotustemple", CONTENT.building("lotustemple").levels.size());
            lotus.since = 0;
            int before = GROWTH.sum(v, "rate:food", false);
            ok(RULES.apply(v, act("gift", "", lotus.id, 0, 0, 1 + peace), T0));
            for (String kind : List.of("rate:food", "rate:gold", "rate:oil", "toll")) {
                assertEquals(30 * (1 + peace), RULES.goods.sum(v, kind), kind);
            }
            assertTrue(GROWTH.sum(v, "rate:food", false) >= before);
            RULES.settle(v, T0 + 6 * 3_600_000L + 1);
            assertEquals(0, RULES.goods.sum(v, "rate:food"));
        }
    }

    @Test
    void growthReachesTheBattle() {
        Village plain = developed(9);
        Village strong = developed(9);
        plain.stock.put("soldier", 10);
        strong.stock.put("soldier", 10);
        strong.learned.put(subject("strength").id, 4);
        strong.learned.put(subject("hp:soldier").id, 4);
        int learned = GROWTH.tenths(strong, "hp:barracks", false) + GROWTH.tenths(strong, "hp:soldier", false);
        assertTrue(learned > 0);
        ManufactoryTest.carry(strong, "m-kit", 5, "soldier", 0);
        int percent = (GROWTH.tenths(strong, "hp:barracks", false) + GROWTH.tenths(strong, "hp:soldier", false)) / 10;
        assertTrue(percent > learned / 10, "a munition goes into the same sum");
        strong.generals.put("alexander", new Village.General());
        strong.generals.get("alexander").trained = true;
        strong.generals.get("alexander").level = 8;
        strong.leader = "alexander";
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        BattleRecord a = records.build(plain, RecordBuilder.layoutOf(plain), "", RULES.raidable(plain, 9), 5);
        BattleRecord b = records.build(strong, RecordBuilder.layoutOf(plain), "", RULES.raidable(plain, 9), 5);
        int base = hp(a, "soldier");
        long expected = VillageRules.portion(base, 100 + percent);
        assertEquals(expected, hp(b, "soldier"), 2);
        assertEquals(GROWTH.leaderAt("alexander", 8).hp, hp(b, "alexander"), "generals grow by their own levels alone");
        BattleRecord c = records.build(plain, RecordBuilder.layoutOf(strong), "", RULES.raidable(strong, 9), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(strong, false)));
        for (int i = 0; i < a.structures.size(); i++) {
            assertEquals(VillageRules.portion(a.structures.get(i).hp, 100 + GROWTH.sum(strong, "strength", false)), c.structures.get(i).hp, 1);
        }
    }

    private static int hp(BattleRecord r, String unit) {
        return r.unitStats.stream().filter(s -> s.type.equals(unit)).findFirst().orElseThrow().hp;
    }
}
