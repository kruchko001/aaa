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

import com.astra.Golden;
import com.astra.content.Content;
import com.astra.sim.BattleRecord;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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
            Content.SubjectDef s = left.stream().filter(x -> IntStream.rangeClosed(1, x.most).allMatch(level -> GROWTH.prepared(v, x, level))).findFirst().orElseThrow();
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

    @Test
    void someLaterLevelsAskForMore() {
        Content.SubjectDef command = CONTENT.subject("tech-command");
        assertEquals(List.of(command), CONTENT.growth.subjects.stream().filter(s -> !s.later.isEmpty()).toList());
        v.learned.put(command.roots.firstKey(), 1);
        assertEquals("OK", GROWTH.lessonGate(v, command.id));
        for (int[] step : new int[][] {{1, 2}, {3, 3}}) { // so much of Command, and what Leadership needs for the next level
            v.learned.put(command.id, step[0]);
            v.learned.put("tech-leadership", step[1] - 1);
            assertEquals("LESSON_REQUIRED", run("learn", command.id, 0, 0, T0));
            v.learned.put(command.id, step[0] + 1);
            assertEquals("OK", GROWTH.lessonGate(v, command.id), "whoever has that level already goes on from there");
            v.learned.put(command.id, step[0]);
            v.learned.put("tech-leadership", step[1]);
            assertEquals("OK", GROWTH.lessonGate(v, command.id));
        }
    }

    /** Hannibal's skills are about the lessons of the War Academy, not about its walls. */
    @Test
    void tacticsAreUpgradedForLess() {
        stand(v, Command.ACADEMY);
        Content.BuildingDef house = CONTENT.building(Command.ACADEMY);
        long price = GROWTH.lessonPrice(v, "firstaid", 2).get("food"), ms = GROWTH.lessonMs(v, "firstaid", 2);
        Map<String, Long> building = RULES.buildPrice(v, house, 5);
        v.learned.put("hannibal-a2", 5);
        v.learned.put("hannibal-e2", 4);
        assertEquals(VillageRules.portion(price, 85), GROWTH.lessonPrice(v, "firstaid", 2).get("food"));
        assertEquals(VillageRules.portion(ms, 88), GROWTH.lessonMs(v, "firstaid", 2));
        assertEquals(building, RULES.buildPrice(v, house, 5));
    }

    /** What the Manufactory makes for an upgrade: only Raw Materials makes do with less of it, and what makes other things cheaper leaves it alone. */
    @Test
    void materialsHaveADiscountOfTheirOwn() {
        Content.UnitDef soldier = CONTENT.unit("soldier");
        Content.BuildingDef center = CONTENT.building("towncenter");
        String general = CONTENT.units.stream().filter(u -> u.general && u.levels.size() >= 111).findFirst().orElseThrow().id;
        String commander = CONTENT.units.stream().map(u -> u.id).filter(id -> GROWTH.houseOf(id).equals(Command.LESSON)).findFirst().orElseThrow();
        int modules = 2;
        while (!GROWTH.lesson(commander, modules).cost.containsKey("module")) {
            modules++;
        }
        long each = GROWTH.lesson(commander, modules).cost.get("module");
        assertEquals(200, RULES.studyPrice(v, soldier, 20).get("iron"));
        assertEquals(200, GROWTH.lessonPrice(v, general, 111).get("iron"));
        assertEquals(100, RULES.buildPrice(v, center, 18).get("polycarbonate"));
        long gold = RULES.buildPrice(v, center, 18).get("gold");
        v.learned.put("tech-rawmaterials", 1);
        assertEquals(95, RULES.buildPrice(v, center, 18).get("polycarbonate"));
        assertEquals(200, RULES.studyPrice(v, soldier, 20).get("iron"));
        v.learned.put("tech-rawmaterials", 3);
        assertEquals(190, RULES.studyPrice(v, soldier, 20).get("iron"));
        assertEquals(190, GROWTH.lessonPrice(v, general, 111).get("iron"));
        assertEquals(each, GROWTH.lessonPrice(v, commander, modules).get("module"), "that is no material");
        for (Content.SubjectDef s : CONTENT.growth.subjects) { // the law and everything else that can be learned at once
            v.learned.put(s.id, s.most);
        }
        assertTrue(RULES.buildPrice(v, center, 18).get("gold") < gold);
        assertEquals(95, RULES.buildPrice(v, center, 18).get("polycarbonate"));
        assertEquals(190, RULES.studyPrice(v, soldier, 20).get("iron"));
        assertEquals(190, GROWTH.lessonPrice(v, general, 111).get("iron"));
        assertEquals(each, GROWTH.lessonPrice(v, commander, modules).get("module"));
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
        v.learned.put(subject("citizens:skills").id, subject("citizens:skills").most);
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
        Content.SubjectDef s = subject("time:built");
        fast.kind("time:built").taught.stream().filter(g -> g.subject.equals(s.id)).findFirst().orElseThrow().tenths = 100_000;
        v.learned.put(s.id, s.most);
        Content.BuildingDef d = CONTENT.building("towncenter");
        assertEquals(d.at(5).seconds * 1000L * (100 - Growth.MOST_OFF) / 100, new VillageRules(fast).buildMs(v, d, 5));
    }

    /**
     * 30 % less for this one and 5 % less for all of them are 35 % less, not 33.5: wherever time is saved there is one sum, and the limit comes
     * after it. Construction is for buildings only: no trap and no new land is ready sooner by it.
     */
    @Test
    void lessTimeIsOneSumAsWell() {
        for (String kind : List.of("time:museum", "time:built", "time:land", "blacksmith:time", "study:time:troops", "university:time")) {
            Content.SubjectDef s = subject(kind);
            v.learned.put(s.id, s.most);
        }
        v.rank = CONTENT.season.ranks.size();
        int building = GROWTH.sum(v, "building", false);
        int learned = GROWTH.sum(v, "time:built", false);
        int study = GROWTH.sum(v, "study", false);
        assertTrue(building > 0 && learned > 0 && study > 0, "from the season and from what has been learned");
        Content.BuildingDef museum = CONTENT.building("museum");
        assertEquals(VillageRules.portion(museum.at(5).seconds * 1000L, 100 - building - learned - GROWTH.sum(v, "time:museum", false)), RULES.buildMs(v, museum, 5));
        Content.BuildingDef trap = CONTENT.building("spiketrap");
        assertEquals(VillageRules.portion(trap.at(3).seconds * 1000L, 100 - building), RULES.buildMs(v, trap, 3));
        v.land.clear();
        v.land.addAll(CONTENT.rules.startLand);
        long clearing = CONTENT.rules.landSeconds.get(0) * 1000L;
        assertEquals(VillageRules.portion(clearing, 100 - building - GROWTH.sum(v, "time:land", false)), RULES.landMs(v));
        Content.UnitDef archer = CONTENT.unit("archer");
        int smith = GROWTH.sum(v, "blacksmith:time", false) + GROWTH.sum(v, "study:time:troops", false);
        assertEquals(VillageRules.portion(archer.at(5).researchSeconds * 1000L, 100 - study - smith), RULES.studyMs(v, archer, 5));
        Content.SubjectDef skill = CONTENT.growth.subjects.stream().filter(s -> s.school.equals("university") && s.pays.equals("oil")).findFirst().orElseThrow();
        assertEquals(VillageRules.portion(GROWTH.lessonMs(developed(LAST), skill.id, 1), 100 - study - GROWTH.sum(v, "university:time", false)), GROWTH.lessonMs(v, skill.id, 1));
    }

    /** What makes the Blacksmith's upgrades cheaper and quicker counts for tactics and coalitions too; Construction and Notre Dame help the troops alone. */
    @Test
    void theBlacksmithsReductionsReachTacticsAndCoalitions() {
        Content.UnitDef archer = CONTENT.unit("archer");
        Content.CoalitionDef coalition = CONTENT.coalitions.get(0);
        for (String kind : List.of("blacksmith:time", "blacksmith:cost", "study:time:troops")) {
            Content.SubjectDef s = subject(kind);
            v.learned.put(s.id, s.most);
        }
        stand(v, "notredame", 5);
        int time = GROWTH.sum(v, "blacksmith:time", false);
        int cost = GROWTH.sum(v, "blacksmith:cost", false);
        int troopTime = GROWTH.sum(v, "study:time:troops", false);
        int troopCost = GROWTH.sum(v, "study:troops", false);
        assertTrue(time > 0 && cost > 0 && troopTime > 0 && troopCost > 0);
        Village plain = developed(LAST);
        assertEquals(VillageRules.portion(GROWTH.lessonMs(plain, "firstaid", 2), 100 - time), GROWTH.lessonMs(v, "firstaid", 2));
        assertEquals(VillageRules.portion(coalition.levels.get(1).seconds * 1000L, 100 - time), RULES.coalitionStudyMs(v, coalition, 2));
        assertEquals(VillageRules.portion(archer.at(5).researchSeconds * 1000L, 100 - time - troopTime), RULES.studyMs(v, archer, 5));
        GROWTH.lessonPrice(plain, "firstaid", 2).forEach((r, n) -> assertEquals(VillageRules.portion(n, 100 - cost), GROWTH.lessonPrice(v, "firstaid", 2).get(r)));
        coalition.levels.get(1).cost.forEach((r, n) -> assertEquals(VillageRules.portion(n, 100 - cost), RULES.coalitionStudyPrice(v, coalition, 2).get(r)));
        archer.at(5).researchCost.forEach((r, n) -> assertEquals(VillageRules.portion(n, 100 - cost - troopCost), RULES.studyPrice(v, archer, 5).get(r)));
    }

    /** Whatever helps when a Farm is emptied helps for all the time since the last visit, and what has gone by then for none of it. */
    @Test
    void whatHelpsAtTheHarvestCountsForAllTheTimeBefore() {
        Village.Building farm = stand(v, "farm", 3);
        Content.BuildingLevel lv = CONTENT.building("farm").at(farm.level);
        long now = farm.since + 600_000;
        long rate = RULES.rate(v, lv);
        assertTrue(RULES.waiting(v, farm, now) > 0);
        Village.Find crown = MuseumTest.crafted(v, "jewelry", "home", 5, "rate:food", "rate:food", "vault", "vault", "vault");
        ok(run("display", "home", crown.id, 0, now));
        long more = RULES.rate(v, lv);
        assertTrue(more > rate);
        assertEquals(more / 6, RULES.waiting(v, farm, now), 1);
        Content.BuildingDef wonder = CONTENT.buildings.stream().filter(b -> b.gives.stream().anyMatch(t -> t.kind.equals("rate:food"))).findFirst().orElseThrow();
        Village.Building m = stand(v, wonder.id, wonder.levels.size() - 1);
        m.job = new Village.Job();
        m.job.endsAt = now;
        RULES.settle(v, now + 1);
        assertEquals(wonder.levels.size(), m.level);
        assertEquals(RULES.rate(v, lv, farm) / 6, RULES.waiting(v, farm, now), 1);
        ok(run("raze", "", m.id, 0, now));
        ok(run("display", "", crown.id, 0, now));
        assertEquals(rate / 6, RULES.waiting(v, farm, now), 1);
    }

    /** What finds no room is there again when the work is over or called off, and not once more with everything that has helped meanwhile. */
    @Test
    void whatWaitsDoesNotGrowByWorkThatIsCalledOff() {
        Village.Building farm = stand(v, "farm", 3);
        Village.Find crown = MuseumTest.crafted(v, "jewelry", "home", 5, "rate:food", "rate:food", "vault", "vault", "vault");
        farm.since = T0 - 7_200_000;
        v.resources.put("food", RULES.storage(v, "food"));
        long before = RULES.waiting(v, farm, T0);
        assertTrue(before > 100);
        for (int i = 0; i < 6; i++) {
            v.resources.put("gold", RULES.storage(v, "gold"));
            ok(run("display", "home", crown.id, 0, T0));
            long helped = RULES.waiting(v, farm, T0);
            assertTrue(helped > before);
            ok(run("upgrade", "", farm.id, 0, T0));
            if (i % 2 == 0) { // called off while it still helps, everything is as it was
                ok(run("cancel", "", farm.id, 0, T0));
                assertEquals(helped, RULES.waiting(v, farm, T0), 2);
                ok(run("upgrade", "", farm.id, 0, T0));
            }
            ok(run("display", "", crown.id, 0, T0));
            ok(run("cancel", "", farm.id, 0, T0));
            assertEquals(before, RULES.waiting(v, farm, T0), 4 * (i + 1));
            assertTrue(RULES.waiting(v, farm, T0) <= before, "nothing comes from nothing");
        }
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

    /** Whoever does not want to wait until a general has recovered pays a sixth of the Crowns that the time costs elsewhere, and nothing for the last five minutes. */
    @Test
    void crownsEndTheRestOfAGeneral() {
        v.generals.put("nobunaga", new Village.General());
        v.leader = "nobunaga";
        Map.of(24 * 60, 50L, 12 * 60, 26L, 60, 3L, 6, 1L, 5, 0L).forEach((minutes, crowns) -> assertEquals(crowns, RULES.haste.crownsToEnd(v, "rest:nobunaga", minutes * 60_000L), minutes + " minutes"));
        assertEquals("NOTHING_THERE", run("finish", "rest:nobunaga", 0, 0, T0));
        assertEquals("NOTHING_THERE", run("finish", "rest:zhukov", 0, 0, T0));
        v.generals.get("nobunaga").restUntil = T0 + 12 * 3_600_000L;
        v.resources.put("crowns", 25L);
        assertEquals("NOT_ENOUGH", run("finish", "rest:nobunaga", 0, 0, T0));
        v.resources.put("crowns", 30L);
        ok(run("finish", "rest:nobunaga", 0, 0, T0));
        assertEquals(4, v.amount("crowns"));
        assertEquals(0, v.generals.get("nobunaga").restUntil);

        v.generals.get("nobunaga").restUntil = T0 + 3_600_000L;
        CONTENT.items.stream().filter(i -> i.minutes > 0).forEach(i -> assertFalse(Haste.suits(i, "rest:nobunaga"), i.id));
        Village.Voyage sea = new Village.Voyage();
        sea.general = "nobunaga";
        sea.endsAt = T0 + 3_600_000L;
        v.voyages.add(sea);
        assertEquals("NOTHING_THERE", run("finish", "rest:nobunaga", 0, 0, T0), "at sea, not tired");
    }

    /** One general rides along for nothing. The second costs oil, more with every level, and the third twice as much. Before there is oil nobody has to be trained at all. */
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
        assertEquals("", GROWTH.ready(late), "it costs nothing, but somebody has to say so");
        assertEquals("FACILITY_REQUIRED", RULES.apply(late, act("train", "hannibal", 0, 0, 0, 1), T0));
        assertEquals(Map.of(), GROWTH.trainingPrice(late, "alexander"));
        ok(RULES.apply(late, act("train", "alexander", 0, 0, 0, 1), T0));
        assertEquals("alexander", GROWTH.ready(late));
        assertEquals(100_000L, late.amount("oil"));
        assertEquals("NOTHING_THERE", RULES.apply(late, act("train", "alexander", 0, 0, 0, 1), T0));
        assertEquals("LIMIT_REACHED", RULES.apply(late, act("train", "zhukov", 0, 0, 0, 1), T0), "nobody would take this one along");
        late.learned.put("tech-leadership", 3);
        assertTrue(GROWTH.wanted(late, "zhukov") && GROWTH.wanted(late, "napoleon"));
        ok(RULES.apply(late, act("train", "zhukov", 0, 0, 0, 1), T0));
        assertEquals(100_000L - 361, late.amount("oil"));
        assertEquals("LIMIT_REACHED", RULES.apply(late, act("train", "napoleon", 0, 0, 0, 1), T0));
        assertEquals(Map.of("oil", 320L), GROWTH.trainingPrice(late, "napoleon"), "nobody is the third one yet");
        late.learned.put("tech-command", 4);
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

    /** Whoever has waited for the gift of a wonder goes on waiting when another one takes its place. */
    @Test
    void aGiftThatWaitsIsNotLostWithItsWonder() {
        Village v = developed(9);
        Village.Building b = stand(v, "angkorwat", CONTENT.building("angkorwat").levels.size());
        b.since = T0 - YEAR;
        v.resources.put("crowns", 9_999L);
        ok(RULES.apply(v, act("replace", "tajmahal", b.id, 0, 0, 1), T0));
        assertTrue(RULES.wonders.readyAt(v, b) <= T0);
        ok(RULES.apply(v, act("replace", "versailles", b.id, 0, 0, 1), T0)); // this one sends nothing
        ok(RULES.apply(v, act("replace", "tajmahal", b.id, 0, 0, 1), T0));
        assertEquals(T0 + RULES.wonders.wait(v, CONTENT.building("tajmahal")), RULES.wonders.readyAt(v, b));
    }

    /** Beside every stage stands what it brings, also where another wonder of that age has been before. */
    @Test
    void theNextStageSaysHowMuchXpItBrings() {
        Village v = developed(9);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        int stage = CONTENT.building("acropolis").at(1).xp;
        assertEquals(52, CONTENT.building("stonehenge").at(1).xp);
        Village.Building old = stand(v, "stonehenge", 5);
        ok(RULES.apply(v, act("raze", "", old.id, 0, 0, 1), T0));
        Village.Building b = stand(v, "acropolis", 1);
        for (int brings : new int[] {0, 3 * stage - 5 * 52, stage, stage}) {
            assertEquals(brings, RULES.nextXp(v, b));
            int before = RULES.xp(v);
            b.level++;
            assertEquals(brings, RULES.xp(v) - before, "stage " + b.level);
        }
        Village.Building tower = stand(v, "tower", 1);
        assertEquals(CONTENT.building("tower").at(2).xp, RULES.nextXp(v, tower));
    }

    /** What a wonder brings is spread over its stages: only the whole one is worth all of it. */
    @Test
    void everyStageOfAWonderBringsAFifthOfItsXp() {
        for (Content.BuildingDef d : CONTENT.buildings) {
            if (d.group > 0) {
                assertEquals(5, d.levels.size(), d.id);
                assertEquals(1, d.levels.stream().map(l -> l.xp).distinct().count(), d.id);
            }
        }
        Village v = developed(3);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        for (Map.Entry<String, Integer> whole : Map.of("pyramids", 2_750, "stonehenge", 260, "acropolis", 550).entrySet()) {
            v.bestXp.clear();
            int without = RULES.xp(v);
            Village.Building b = stand(v, whole.getKey(), 1);
            assertEquals(whole.getValue() / 5, RULES.xp(v) - without, whole.getKey());
            b.level = 5;
            assertEquals(whole.getValue(), RULES.xp(v) - without, whole.getKey());
            v.buildings.remove(b);
        }
    }

    /** From the middle of the wonder to the wall of the building, straight towards the middle of it. */
    @Test
    void howFarAWonderReaches() {
        for (String id : List.of("wall", "oilwell", "farm", "castle", "barracks")) {
            Content.BuildingDef d = CONTENT.building(id);
            for (int tiles : new int[] {8, 10, 12}) {
                int close = 0;
                for (int at = 0; at < 48 * 48; at++) {
                    double dx = at % 48 + d.size / 2.0 - 22.5;
                    double dy = at / 48 + d.size / 2.0 - 22.5;
                    double most = Math.max(Math.abs(dx), Math.abs(dy));
                    double way = Math.hypot(dx, dy) * Math.max(0, most - d.size / 2.0) / Math.max(1, most);
                    boolean reaches = Growth.reaches(CONTENT.building("kremlin"), 20, 20, tiles, d, at % 48, at / 48);
                    assertEquals(way <= tiles + 1e-9, reaches, id + " " + tiles + " at " + at % 48 + ", " + at / 48);
                    close += reaches ? 1 : 0;
                }
                assertTrue(close > 3 * tiles * tiles && close < 48 * 48, "it was " + close);
            }
        }
    }

    /** A place for it that is close to the wonder, or one that is not. */
    private static void put(Village v, Village.Building b, Village.Building wonder, int tiles, boolean close) {
        Content.BuildingDef d = CONTENT.building(b.type);
        Content.BuildingDef w = CONTENT.building(wonder.type);
        int at = IntStream.range(0, 60 * 60).filter(i -> RULES.free(v, d, 0, i % 60, i / 60, b.id) && close == Growth.reaches(w, wonder.x, wonder.y, tiles, d, i % 60, i / 60)).findFirst().orElseThrow();
        ok(RULES.apply(v, act("move", "", b.id, at % 60, at / 60, 1), T0 + 7_200_000));
    }

    /** A Farm near the Pyramids brings more, one somewhere else does not: where it stands at the harvest counts for all that waits in it. Nobody else feels it. */
    @Test
    void aWonderHelpsWhatStandsCloseToIt() {
        Village v = developed(9);
        v.buildings.removeIf(b -> b.type.equals("farm") || CONTENT.building(b.type).group > 0);
        Village.Building wonder = stand(v, "pyramids");
        Village.Building farm = stand(v, "farm");
        Village.Building well = stand(v, "oilwell");
        long now = T0 + 7_200_000;
        for (boolean close : new boolean[] {true, false, true}) {
            long oil = RULES.waiting(v, well, now);
            put(v, farm, wonder, 8, close);
            long usual = RULES.rate(v, CONTENT.building("farm").at(farm.level));
            long rate = RULES.rate(v, CONTENT.building("farm").at(farm.level), farm);
            assertEquals(close ? 20 : 0, percentMore(usual, rate));
            farm.since = now - 3_600_000;
            assertEquals(rate, RULES.waiting(v, farm, now));
            assertEquals(oil, RULES.waiting(v, well, now));
        }
        int at = IntStream.range(0, 60 * 60).filter(i -> RULES.free(v, CONTENT.building("pyramids"), 0, i % 60, i / 60, wonder.id)
                && !Growth.reaches(CONTENT.building("pyramids"), i % 60, i / 60, 8, CONTENT.building("farm"), farm.x, farm.y)).findFirst().orElseThrow();
        ok(RULES.apply(v, act("move", "", wonder.id, at % 60, at / 60, 1), now)); // the wonder leaves instead
        assertEquals(RULES.rate(v, CONTENT.building("farm").at(farm.level)), RULES.waiting(v, farm, now));
        assertEquals(0, RULES.growth.around(v, "rate:food", farm));
        assertEquals(0, RULES.growth.sum(v, "rate:food", false));
    }

    /** Some lessons help only what stands beside the store for it: Farms and Oil Wells have to touch it, Fruit Trees and Gold Mines to be within three tiles. */
    @Test
    void whatStandsBesideItsStoreBringsMore() {
        Village v = developed(17);
        v.learned.put("tech-compartmentalizedproduction", 5);
        v.learned.put("tech-economicprosperity", 2);
        for (String type : List.of("farm", "oilwell", "fruittree", "goldmine")) {
            Content.BuildingDef d = CONTENT.building(type);
            Content.ThingDef thing = CONTENT.thing(type);
            v.buildings.removeIf(b -> !b.type.equals("towncenter"));
            Village.Building store = stand(v, d.beside);
            Village.Building b = stand(v, type);
            int size = CONTENT.building(d.beside).size;
            int[][] places = thing == null ? new int[][] {{size, size - 1, 20}, {size, size, 0}, {size + 1, 0, 0}, {0, -d.size, 20}} : new int[][] {{size + 1, 1, 15}, {size + 2, 1, 0}};
            for (int[] place : places) {
                b.x = store.x + place[0];
                b.y = store.y + place[1];
                Content.BuildingLevel lv = d.at(b.level);
                long usual = thing == null ? RULES.rate(v, lv) : RULES.land.brings(v, thing, 1, false).get(thing.pays);
                long here = thing == null ? RULES.rate(v, lv, b) : RULES.land.brings(v, thing, 1, false, b).get(thing.pays);
                assertEquals(place[2], percentMore(usual, here), type + " at " + place[0] + ", " + place[1]);
            }
        }
    }

    /** And others help what lies on a road to the Town Center. */
    @Test
    void whatLiesOnTheRoadBringsMore() {
        Village v = developed(17);
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        v.paved = 1;
        v.learned.put("olds-a6", 5);
        v.learned.put("olds-e6", 5);
        Village.Building center = v.buildings.get(0);
        Village.Building road = stand(v, Land.ROAD, 1);
        for (String type : List.of("farm", "oilwell")) {
            Village.Building b = stand(v, type);
            Content.BuildingDef d = CONTENT.building(type);
            road.y = b.y = center.y;
            b.x = center.x - 1 - d.size;
            for (boolean leads : new boolean[] {true, false}) {
                road.x = leads ? center.x - 1 : center.x - 2 - d.size; // between the two, or on the other side
                assertEquals(leads ? 10 : 0, percentMore(RULES.rate(v, d.at(b.level)), RULES.rate(v, d.at(b.level), b)), type);
            }
            v.buildings.remove(b);
        }
    }

    /** Whatever makes Fruit Trees and Gold Mines rest longer, what could be visited before still can: another place, a wonder that goes, a new age. */
    @Test
    void whatIsRipeStaysRipe() {
        Village v = developed(5);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0 || CONTENT.thing(b.type) != null);
        Village.Building wonder = stand(v, "hanginggardens");
        Village.Building near = stand(v, "goldmine", 1);
        Village.Building far = stand(v, "goldmine", 1);
        long now = T0 + 7_200_000;
        put(v, near, wonder, 8, true);
        put(v, far, wonder, 8, false);
        long rest = RULES.land.restMs(v, CONTENT.thing("goldmine"), far);
        far.since = near.since = now - rest * 9 / 10; // enough for the one that the wonder helps
        assertTrue(RULES.land.ripeAt(v, near) <= now && RULES.land.ripeAt(v, far) > now);
        put(v, near, wonder, 8, false);
        assertTrue(RULES.land.ripeAt(v, near) <= now, "moved away");
        assertTrue(RULES.land.ripeAt(v, far) > now);
        near.since = now - rest;
        far.since = now - rest / 2;
        Village.Building center = v.buildings.stream().filter(b -> b.type.equals("towncenter")).findFirst().orElseThrow();
        center.job = new Village.Job();
        center.job.endsAt = now;
        long before = far.since;
        RULES.settle(v, now + 1);
        assertEquals(6, RULES.era(v));
        assertTrue(RULES.land.restMs(v, CONTENT.thing("goldmine"), far) > rest);
        assertTrue(RULES.land.ripeAt(v, near) <= now, "in the next age");
        assertEquals(before, far.since, "what rests goes on resting");
    }

    /** Trees and mines near the Hanging Gardens take half the time, rest a fifth less, and bring a fifth more. */
    @Test
    void theHangingGardensHelpWhatGrowsAround() {
        Village v = developed(9);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        Village.Building wonder = stand(v, "hanginggardens");
        Village.Building mine = stand(v, "goldmine", 1);
        Content.ThingDef d = CONTENT.thing("goldmine");
        long now = T0 + 7_200_000;
        for (boolean close : new boolean[] {false, true}) {
            put(v, mine, wonder, 8, close);
            mine.since = T0 - YEAR;
            v.resources.put("gold", 0L);
            v.stats.clear();
            ok(RULES.apply(v, act("work", "", mine.id, 0, 0, 1), now));
            assertEquals(RULES.land.errandMs(v, d) / (close ? 2 : 1), mine.errand.endsAt - now);
            assertEquals(RULES.land.restMs(v, d, null) * (close ? 80 : 100) / 100, RULES.land.restMs(v, d, mine));
            long usual = RULES.land.brings(v, d, 1, false).get("gold");
            RULES.settle(v, mine.errand.endsAt);
            assertEquals(close ? 20 : 0, percentMore(usual, v.amount("gold")));
        }
    }

    /** One percent less time for every House around the Burj Al Arab, and nothing for the others. */
    @Test
    void theBurjCountsTheHousesAroundIt() {
        Village v = developed(15);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0 || b.type.equals("house"));
        Content.BuildingDef tower = CONTENT.building("tower");
        long usual = RULES.buildMs(v, tower, 9);
        Village.Building wonder = stand(v, "burjalarab");
        List<Village.Building> houses = List.of(stand(v, "house", 1), stand(v, "house", 1));
        for (int close = 0; close <= 2; close++) {
            put(v, houses.get(0), wonder, 8, close > 0);
            put(v, houses.get(1), wonder, 8, close > 1);
            assertEquals(VillageRules.portion(usual, 100 - close), RULES.buildMs(v, tower, 9));
        }
    }

    /** In a battle as well, and there it counts where things stand in the layout that is defended. */
    @Test
    void wondersProtectWhatStandsCloseToThem() throws Exception {
        Village v = developed(9);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0 || b.type.equals("castle"));
        Map<String, Integer> tiles = Map.of("kremlin", 12, "terracottaarmy", 8, "acropolis", 10);
        Map<String, String> helps = Map.of("kremlin", "wall", "terracottaarmy", "castle", "acropolis", "garrison");
        Growth.Shield without = GROWTH.shieldOf(v, false);
        tiles.keySet().forEach(w -> stand(v, w));
        Growth.Shield with = Golden.JSON.readValue(Golden.JSON.writeValueAsString(GROWTH.shieldOf(v, false)), Growth.Shield.class); // as it is frozen for a war
        assertEquals(4, with.close.size());
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (String w : tiles.keySet()) {
            for (boolean close : new boolean[] {true, false}) {
                Content.PlacedDef wonder = placed(w, 5, 20, 20);
                Content.PlacedDef helped = placed(helps.get(w), 1, 28 + tiles.get(w) - 6 + (close ? 0 : 1), 22);
                List<BattleRecord.StructureStat> got = IntStream.range(0, 2).mapToObj(i -> records.build(v, List.of(wonder, helped), "", Map.of(), 5, new RecordBuilder.Edge().with(i == 0 ? without : with)).structures.get(1)).toList();
                if (w.equals("acropolis")) {
                    assertEquals(close ? got.get(0).guardPeriod * 80 / 100 : got.get(0).guardPeriod, got.get(1).guardPeriod, 1);
                } else {
                    assertEquals(close ? 20 : 0, percentMore(got.get(0).hp, got.get(1).hp), w);
                }
            }
        }
    }

    /** A wonder takes as much as the age of its town says, whenever it was built, and a fifth of that as long as a stage is missing. */
    @Test
    void aWonderIsAsStrongAsTheAgeOfItsTown() {
        int[] most = {1600, 5040, 14000, 66225};
        int[] eras = {3, 6, 11, 18};
        for (int i = 0; i < eras.length; i++) {
            Village v = developed(eras[i]);
            v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
            for (int level : new int[] {1, CONTENT.building("pyramids").levels.size()}) {
                Village.Building wonder = stand(v, "pyramids", level);
                BattleRecord.StructureStat stat = new RecordBuilder(CONTENT, RULES).build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5, new RecordBuilder.Edge()).structures.stream().filter(s -> s.type.equals("pyramids")).findFirst().orElseThrow();
                assertEquals(level == 1 ? most[i] / 5 : most[i], stat.hp, "age " + eras[i] + ", stage " + level);
                v.buildings.remove(wonder);
            }
        }
        for (Content.BuildingDef d : CONTENT.buildings) {
            assertEquals(d.group > 0 || d.id.equals("house") ? CONTENT.eras.size() : 0, d.hpByAge.size(), d.id);
        }
    }

    /** What the window of a building says is what stands there in a battle. */
    @Test
    void theShieldOverOneBuilding() {
        Village v = developed(9);
        v.buildings.removeIf(b -> CONTENT.building(b.type).group > 0 || b.type.equals("castle"));
        Village.Building castle = stand(v, "castle");
        Village.Building wonder = stand(v, "terracottaarmy");
        stand(v, "kremlin");
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (boolean close : new boolean[] {true, false}) {
            put(v, castle, wonder, 8, close);
            Content.BuildingDef d = CONTENT.building("castle");
            assertEquals(close ? 200 : 0, GROWTH.shieldOver(v, castle).solid(d) - GROWTH.shieldOf(v, false).solid(d));
            BattleRecord.StructureStat stat = records.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(v, false))).structures.stream().filter(s -> s.type.equals("castle")).findFirst().orElseThrow();
            assertEquals(VillageRules.more(d.hpAt(castle.level, RULES.era(v)), GROWTH.shieldOver(v, castle).solid(d)), stat.hp, 1);
        }
    }

    private static Content.PlacedDef placed(String type, int level, int x, int y) {
        Content.PlacedDef p = new Content.PlacedDef();
        p.type = type;
        p.level = level;
        p.x = x;
        p.y = y;
        return p;
    }

    /** The Pyramids help the Farms alone, and Versailles everybody but the planes, at home as well as abroad. */
    @Test
    void pyramidsAndVersaillesHelpWhomTheResearchNames() {
        Village plain = developed(18);
        plain.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        for (String house : List.of("barracks", "factory", "airstrip", "garrison", "stables", "bunker")) {
            stand(plain, house);
        }
        Village v = developed(18);
        v.buildings.clear();
        v.buildings.addAll(plain.buildings);
        stand(v, "pyramids");
        stand(v, "versailles");
        assertEquals(List.of("rate:food"), CONTENT.building("pyramids").gives.stream().map(t -> t.kind).toList());
        assertEquals(RULES.rate(plain, CONTENT.building("caravan").at(9)), RULES.rate(v, CONTENT.building("caravan").at(9)));
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        List<String> who = List.of("soldier", "heavytank", "attackheli", "supportheli", "fighter", "bomber", "transport", "recon", "alexander", "m-legion");
        for (Village town : List.of(plain, v)) {
            who.stream().filter(u -> CONTENT.unit(u) != null && CONTENT.unit(u).trainable).forEach(u -> town.stock.put(u, 1));
            CONTENT.tactics.stream().filter(t -> t.facility.equals(Land.CAMP) && t.era <= 18).forEach(t -> town.stock.put(t.id, 1));
            town.generals.put("alexander", new Village.General());
            town.generals.get("alexander").trained = true;
            town.generals.get("alexander").level = 8;
            town.leader = "alexander";
        }
        List<Content.PlacedDef> empty = RecordBuilder.layoutOf(plain).stream().filter(p -> p.type.equals("tower") || p.type.equals("farm")).toList();
        BattleRecord a = records.build(plain, empty, "", RULES.raidable(plain, 18), 5);
        BattleRecord b = records.build(v, empty, "", RULES.raidable(plain, 18), 5);
        assertEquals(a.unitStats.size(), b.unitStats.size());
        int flying = 0;
        int others = 0;
        for (int i = 0; i < a.unitStats.size(); i++) {
            Content.UnitDef u = CONTENT.unit(a.unitStats.get(i).type);
            boolean plane = u.facility.equals("airstrip");
            assertEquals(plane ? 0 : 10, percentMore(a.unitStats.get(i).hp, b.unitStats.get(i).hp), u.id);
            flying += plane ? 1 : 0;
            others += plane ? 0 : 1;
        }
        assertTrue(flying >= 3 && others > 5 && a.unitStats.stream().anyMatch(s -> s.type.startsWith("m-")) && a.unitStats.stream().anyMatch(s -> s.type.equals("alexander")), flying + " " + others);
        BattleRecord c = records.build(plain, RecordBuilder.layoutOf(plain), "", RULES.raidable(plain, 18), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(plain, false)));
        BattleRecord d = records.build(plain, RecordBuilder.layoutOf(plain), "", RULES.raidable(plain, 18), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(v, false)));
        assertEquals(c.unitStats.size(), d.unitStats.size());
        int guards = 0;
        for (int i = 0; i < c.unitStats.size(); i++) {
            int more = percentMore(c.unitStats.get(i).hp, d.unitStats.get(i).hp);
            boolean plane = CONTENT.unit(c.unitStats.get(i).type).facility.equals("airstrip");
            assertTrue(more == 0 || more == 10 && !plane, c.unitStats.get(i).type + " +" + more);
            guards += more == 10 ? 1 : 0;
        }
        assertTrue(guards > 0, "defenders are stronger");
    }

    private static int percentMore(long before, long after) {
        return (int) Math.round(after * 100.0 / before) - 100;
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

    /** A chest waits in the Drone Factory every week once somebody has learned where to get it. Where it came before that was asked, it goes on coming. */
    @Test
    void whoeverHasLearnedItGetsAChestWithACharge() {
        long week = 604_800_000L;
        Village v = developed(18);
        v.learned.clear();
        Village.Building factory = stand(v, Command.DRONES, 1);
        factory.level = 0;
        factory.job = new Village.Job();
        factory.job.startedAt = T0 - 1;
        factory.job.endsAt = T0;
        RULES.settle(v, T0);
        assertEquals(1, factory.level);
        assertEquals("NOTHING_THERE", RULES.apply(v, act("gift", "", factory.id, 0, 0, 1), T0 + week));
        v.learned.put("tesla-c12", 1);
        ok(RULES.apply(v, act("gift", "", factory.id, 0, 0, 1), T0));
        assertEquals("NOTHING_THERE", RULES.apply(v, act("gift", "", factory.id, 0, 0, 1), T0 + week - 1));
        ok(RULES.apply(v, act("gift", "", factory.id, 0, 0, 1), T0 + week));

        for (long since : new long[] {0, T0}) { // from before: never opened, and opened
            Village old = developed(18);
            old.learned.clear();
            Village.Building stands = stand(old, Command.DRONES, 1);
            stands.since = since;
            ok(RULES.apply(old, act("gift", "", stands.id, 0, 0, 1), T0 + week));
            ok(RULES.apply(old, act("gift", "", stands.id, 0, 0, 1), T0 + 2 * week));
        }
    }

    /** Some lessons take hours off a wonder's gift and Crowns off its replacement; the Atomic Age and what came after it know nothing of the first. */
    @Test
    void heritageIsForWonders() {
        Village.Building old = stand(v, "notredame", CONTENT.building("notredame").levels.size());
        Map<String, Long> stage = RULES.buildPrice(v, CONTENT.building("versailles"), 1);
        v.learned.put("tech-heritage", 5);
        long hour = 3_600_000L;
        assertEquals(21 * hour, RULES.wonders.wait(v, CONTENT.building("notredame")));
        assertEquals(CONTENT.building("spaceneedle").giftSeconds * 1000L, RULES.wonders.wait(v, CONTENT.building("spaceneedle")));
        assertEquals(CONTENT.museum.chestHours * hour, RULES.museum.chestMs(v));
        assertEquals(Map.of("crowns", 402L), RULES.wonders.replacePrice(v, old));
        assertEquals(stage, RULES.buildPrice(v, CONTENT.building("versailles"), 1), "building one costs what it did");
    }

    /**
     * The Eiffel Tower starts a Peace Treaty of twelve hours, for nothing and as soon as it stands, and the next one after a week: Suleiman takes a part of the week, and Heritage half a day of what
     * is left. The Space Needle calls for the next one at once. Treaties for Crowns have a pause of their own.
     */
    @Test
    void theEiffelTowerStartsAPeaceTreaty() {
        long hour = 3_600_000L;
        long week = 7 * 24 * hour;
        Village.Building tower = stand(v, "eiffeltower", 4);
        assertEquals("NOTHING_THERE", tower(tower.id, T0), "not finished yet");
        tower.level = 5;
        Map<String, Long> stores = Map.copyOf(v.resources);
        ok(tower(tower.id, T0));
        assertEquals(12 * hour, v.truceMs);
        assertEquals(stores, v.resources);
        assertEquals("BAD_REQUEST", tower(stand(v, "tower").id, T0));
        assertEquals("BAD_REQUEST", tower(-1, T0));
        ok(RULES.apply(v, act("treaty", "", 0, 0, 0, 1), T0));
        assertEquals("NOT_DONE", tower(tower.id, T0 + week - 1));
        ok(tower(tower.id, T0 + week));

        v.learned.put("tech-heritage", 5);
        assertEquals(T0 + 2 * week - 12 * hour, RULES.wonders.treatyAt(v, CONTENT.building("eiffeltower")));
        v.learned.put("suleiman-c11", 1);
        assertEquals(T0 + week + week * 70 / 100 - 12 * hour, RULES.wonders.treatyAt(v, CONTENT.building("eiffeltower")));

        Village.Building needle = stand(v, "spaceneedle", 5);
        needle.since = 0;
        ok(RULES.apply(v, act("gift", "", needle.id, 0, 0, 1), T0 + week + hour));
        ok(tower(tower.id, T0 + week + hour));
    }

    private String tower(int building, long now) {
        return RULES.apply(v, act("treaty", "", building, 0, 0, 1), now);
    }

    /** Heritage makes what the older wonders give a tenth more, or one where a tenth is nothing. */
    @Test
    void heritageAddsATenth() {
        Set<String> newer = Set.of("colosseum", "operahouse", "pentagon", "spaceneedle", "verylargearray", "taipei101", "burjalarab", "stadiumaustralia");
        int seen = 0;
        for (Content.BuildingDef d : CONTENT.buildings) {
            for (Content.TraitDef t : d.gives) {
                v.learned.clear();
                assertEquals(t.amount, GROWTH.gives(v, t), d.id);
                v.learned.put("tech-heritage", 3);
                assertEquals(t.amount + (newer.contains(d.id) ? 0 : Math.max(1, t.amount / 10)), GROWTH.gives(v, t), d.id + " " + t.kind);
                seen++;
            }
        }
        assertTrue(seen > 20);
    }

    /** A flight, the upgrade of a coalition and the citizens in the University: what is cheaper is just that. */
    @Test
    void whatALessonMakesCheaper() {
        Content.CoalitionDef romans = CONTENT.coalitions.get(0);
        Map<String, Long> flight = GROWTH.trainingPrice(v, Command.DRONES);
        Map<String, Long> factory = RULES.buildPrice(v, CONTENT.building(Command.DRONES), 1);
        Map<String, Long> forming = RULES.goods.coalitionPrice(v, romans);
        Map<String, Long> upgrade = RULES.coalitionStudyPrice(v, romans, 5);
        v.learned.put("tech-dividendreturns", 1);
        v.learned.put("tech-coalitionforces", 5);
        assertEquals(flight.get("oil") * 75 / 100, GROWTH.trainingPrice(v, Command.DRONES).get("oil"));
        assertEquals(factory, RULES.buildPrice(v, CONTENT.building(Command.DRONES), 1));
        assertEquals(forming, RULES.goods.coalitionPrice(v, romans));
        upgrade.forEach((r, n) -> assertEquals(n * 80 / 100, RULES.coalitionStudyPrice(v, romans, 5).get(r)));

        String oil = "tesla-c12"; // six citizens
        int workers = RULES.workers(v, CONTENT.building("university"), 1);
        assertEquals(6, GROWTH.helpers(v, oil));
        v.learned.put("sejong-c11", 1);
        assertEquals(5, GROWTH.helpers(v, oil));
        assertEquals(workers, RULES.workers(v, CONTENT.building("university"), 1), "who builds the University has learned nothing in it");
    }

    /** What these teach is easily taken for something else: seconds for percent, a factor for the range, all wonders for those of one age. In tenths, at the level that is given. */
    @Test
    void lessonsGiveWhatTheResearchSays() {
        String all = """
                tech-hounds 4 most:stag 10
                tech-heritage 4 wonders:hours 20
                tech-heritage 5 cost:wonder 330
                tech-ordersofcouncil 2 law:luck:10 100
                tech-ordersofcouncil 5 law:luck:20 50
                tech-dividendreturns 1 drone:oil 250
                tech-banners 1 rally:seconds 50
                tech-banners 2 rally:longer 1000
                tech-command 3 rest:hours 20
                tech-eliteparatroopers 5 sooner:transport 30
                tech-mobileforces 4 sooner:apc 10
                tech-mobileforces 5 wave:apc 10
                tech-advancedballistics 5 volley:mrl 10
                tech-reconnaissanceaircraft 4 waves:recon 100
                tech-reconnaissanceaircraft 4 waves:transport 100
                tech-offensiveballistics 3 tactic:missile 200
                tech-offensiveballistics 3 wait:missile 500
                tech-commandingoffense 1 foe:coverground:airdefense 150
                tech-commandingoffense 2 drone:again 20
                tech-commandingoffense 4 foe:coverground:decoytrap 150
                tech-monuments 1 strength:wonder3 500
                tech-monuments 2 strength:wonder5 500
                tech-monuments 3 strength:wonder7 500
                tech-monuments 4 strength:wonder9 500
                tech-monuments 5 strength:wonder11 500
                tech-polycarbonatebattlements 1 strength:castle 130
                tech-polycarbonatebattlements 2 guns:castle 120
                tech-polycarbonatebattlements 3 quick:castle 20
                tech-polycarbonatebattlements 4 dash:guards 100
                tech-polycarbonatebattlements 5 dash:leader 120
                tech-roadways 4 shelter 200
                tech-defenseplanning 5 war:shelter 50
                tech-earlypreparation 4 dulls:caltrops 100
                tech-castiron 4 hp:greekfirethrower 100
                tech-castiron 4 hp:swordsaint 100
                tech-castiron 5 outfights:soldier 200
                tech-castiron 5 outfights:greekfirethrower 200
                tech-castiron 5 bonus:soldier 0
                tech-chivalry 1 guard:hp:bunkertank 100
                tech-chivalry 4 guard:damage:ambushvehicle 100
                tech-standingarmy 4 damage:barracks 100
                tech-standingarmy 4 guard:hp:barracks 100
                tech-assaultforceoptimization 3 guard:speed:ambushvehicle 150
                tech-fortification 2 guard:damage:infantry 100
                tech-fortification 4 guard:hp:infantry 100
                tech-commandingdefense 1 guard:hp:riders 100
                tech-radar 1 connected:tower 150
                tech-radar 2 connected:catapult 150
                tech-radar 3 connected:redoubt 150
                tech-radar 4 connected:ballistatower 150
                tech-radar 5 connected:airdefense 150
                tech-construction 1 time:built 50
                tech-constructioneffort 5 price:commandpost 40
                tech-constructioneffort 5 time:parliament 40
                tech-economicprosperity 4 domination:food 100
                tech-economicprosperity 4 domination:gold 100
                tech-economicprosperity 5 domination:oil 100
                tech-internationalism 5 bounty:food 300
                tech-internationalism 5 bounty:gold 300
                tech-strategicreserves 4 warRoom:rubies 200
                tech-warfare 2 coverriders:bazooka 500
                tech-foodstores 5 holds:farm 100
                tech-foodstores 5 stores:food 100
                tech-payloads 1 war:hp:recon 100
                tech-coalitionforces 5 study:embassy 200
                tech-payloads 5 war:wave:transport 10
                tech-advancedreconstruction 3 craft:one 100
                tech-advancedreconstruction 4 craft:many 500
                tech-intellectualintegrity 5 blacksmith:cost 60
                tech-intellectualintegrity 5 blacksmith:time 60
                sejong-c5 10 lasts:protect 300
                sejong-c11 1 citizens:skills 10
                mansamusa-c11 1 citizens:skills:gold 10
                hiawatha-c11 1 citizens:skills:food 10
                saladin-c11 1 pace:garrison 250
                saladin-c11 1 pace:stables 250
                wuzetian-d10 3 wave:apc 30
                tesla-e4 5 waves:apc 100
                tesla-b8 3 sooner:recon 30
                tesla-b10 5 drone:again 50
                tesla-c12 1 drone:chest 10
                catherine-b1 1 damage:greekfirethrower 30
                catherine-d1 1 hp:swordsaint 30
                catherine-a3 1 guard:damage:infantry 30
                catherine-e3 1 guard:hp:infantry 30
                saladin-b3 1 guard:damage:riders 30
                saladin-d3 1 guard:hp:riders 30
                saladin-a7 1 guard:damage:bunkertank 30
                saladin-e7 1 guard:hp:ambushvehicle 30
                tubman-a2 1 shelter 20
                olds-b4 10 best:buildings:damage 100
                olds-d4 10 best:buildings:hp 100
                olds-b8 10 best:troops:damage 100
                olds-d8 10 best:troops:hp 100
                olds-c10 1 holds:materials 100
                strikebarracks-a18 51 guard:damage:ambushvehicle 155
                strikebarracks-c10 1 wider:batteringram 10
                strikebarracks-c12 1 bonus:rangedsiege 10
                strikebarracks-c14 1 bonus:supplywagon 20
                strikebarracks-c16 1 damage4:lightsiege 300
                strikebarracks-c18 1 bonus:attackheli 20
                strikebarracks-c20 1 bonus:assaultvehicle 20
                striketowers-c2 1 damage4:tower 300
                striketowers-c4 1 dazes:catapult 200
                striketowers-c6 1 damage4:ballistatower 300
                striketowers-c10 1 damage10:snipertower 400
                striketowers-c14 1 mends:missilesilo 300
                strikefactory-c2 1 bonus:machinegun 20
                strikefactory-c10 1 bonus:armoredcar 20
                strikefactory-c10 1 overwalls:armoredcar 10
                strikefactory-c12 1 farther:apc 10
                strikefactory-c12 1 cargo:apc 20
                strikedefenders-d2 1 wave:garrison 10
                strikedefenders-d2 1 guards:garrison 30
                strikedefenders-d6 1 second:stables 20
                strikedefenders-d10 1 blast:bunkertank 1000
                strikedefenders-d14 1 most:rocketarsenal 10
                strikeairstrip-c2 1 coversam:fighter 200
                strikeairstrip-c4 1 coverair:bomber 200
                strikeairstrip-d6 1 wave:transport 10
                """;
        for (String line : all.lines().toList()) {
            String[] w = line.split(" ");
            int gives = CONTENT.subject(w[0]).gives.stream().filter(g -> g.kind.equals(w[2])).mapToInt(g -> Growth.given(g, Integer.parseInt(w[1]))).sum();
            assertEquals(Integer.parseInt(w[3]), gives, line);
        }
        assertEquals(20, Growth.amountOf(CONTENT.building("hanginggardens").gives, "time:regrow"));
        assertEquals(2, Growth.amountOf(CONTENT.building("tajmahal").gives, "loot"));
        assertEquals(5, Growth.amountOf(CONTENT.building("verylargearray").gives, "rally:seconds"));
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
        strong.learned.put(subject("strength:tower").id, 4);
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
        assertTrue(GROWTH.shieldOf(strong, false).solid(CONTENT.building("tower")) > 0);
        for (int i = 0; i < a.structures.size(); i++) {
            BattleRecord.StructureStat s = a.structures.get(i);
            assertEquals(VillageRules.more(s.hp, GROWTH.shieldOf(strong, false).solid(CONTENT.building(s.type))), c.structures.get(i).hp, 1);
        }
    }

    /** What the town adds and what the other side takes off is one sum for every value. Hitpoints that come in points are added to what this makes, damage in points to what it starts from. */
    @Test
    void bothSidesGoIntoOneSum() {
        Village attacker = developed(LAST);
        attacker.stock.put("soldier", 10);
        attacker.stock.put("heavytank", 2);
        stand(attacker, "barracks");
        for (String kind : List.of("hp:soldier", "damage:soldier", "quick:heavytank")) {
            attacker.learned.put(subject(kind).id, subject(kind).most);
        }
        MuseumTest.crafted(attacker, "weapon", Growth.HOME, 5, "foe:strength:tower", "foe:guns:tower", "foe:guard:hp", "foe:pace:guards", "foe:strength:shooting").wing = Growth.HOME;
        Village defender = developed(LAST);
        stand(defender, "tower");
        stand(defender, "catapult");
        stand(defender, "garrison");
        for (String kind : List.of("strength:tower", "guns:tower", "quick:catapult", "pace:garrison")) {
            defender.learned.put(subject(kind).id, subject(kind).most);
        }
        MuseumTest.crafted(defender, "armor", Growth.HOME, 5, "foe:hp:barracks", "foe:damage:barracks", "foe:hp:soldier", "foe:damage:soldier").wing = Growth.HOME;
        Growth.Shield shield = GROWTH.shieldOf(defender, false);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        BattleRecord r = records.build(attacker, RecordBuilder.layoutOf(defender), "", Map.of(), 5, new RecordBuilder.Edge().with(shield));

        List<String> words = Growth.wordsFor(CONTENT.unit("soldier"));
        int level = attacker.unitLevel("soldier");
        Content.UnitLevel bare = CONTENT.unit("soldier").at(level);
        List<Integer> points = CONTENT.building("barracks").at(RULES.best(attacker, "barracks")).skilled.get("soldier");
        int hp = GROWTH.total(attacker, "hp:", words, false) - shield.of("foe:hp:barracks") - shield.of("foe:hp:soldier");
        int damage = GROWTH.total(attacker, "damage:", words, false) - shield.of("foe:damage:barracks") - shield.of("foe:damage:soldier");
        assertTrue(points.get(0) > 0 && points.get(1) > 0 && shield.of("foe:hp:barracks") > 0);
        BattleRecord.UnitStat soldier = r.unitStats.stream().filter(s -> s.type.equals("soldier")).findFirst().orElseThrow();
        assertEquals(VillageRules.more(bare.hp, hp) + points.get(0), soldier.hp);
        assertEquals(VillageRules.more(bare.damage + points.get(1), damage), soldier.damage);
        assertEquals(List.of(bare.damage + points.get(1), damage), List.of(soldier.bare, soldier.grown), "whatever the battle adds goes into the same sum");
        Content.UnitDef tank = CONTENT.unit("heavytank");
        BattleRecord.UnitStat rolls = r.unitStats.stream().filter(s -> s.type.equals("heavytank")).findFirst().orElseThrow();
        int quick = GROWTH.total(attacker, "quick:", Growth.wordsFor(tank), false);
        assertTrue(quick > 0);
        assertEquals(records.beat((int) VillageRules.more(tank.periodAt(rolls.level), -quick), 100), rolls.period, "a third quicker is a third less time");

        Content.BuildingDef tower = CONTENT.building("tower");
        BattleRecord.StructureStat t = house(r, "tower");
        long whole = tower.hpAt(t.level, r.era);
        int off = GROWTH.tenths(attacker, "foe:strength:tower", false) + GROWTH.tenths(attacker, "foe:strength:shooting", false);
        assertTrue(off > 0 && shield.solid(tower) > 0);
        assertEquals(whole * (1000 + shield.solid(tower) - off) / 1000, t.hp);
        int sharper = shield.sharp(tower) - GROWTH.tenths(attacker, "foe:guns:tower", false);
        assertEquals(VillageRules.more(tower.at(t.level).damage, sharper), t.damage);
        assertEquals(List.of(tower.at(t.level).damage, sharper), List.of(t.bare, t.grown));
        Content.BuildingDef catapult = CONTENT.building("catapult");
        BattleRecord.StructureStat c = house(r, "catapult");
        assertTrue(shield.about("quick:", catapult) > 0);
        assertEquals(records.beat((int) VillageRules.more(catapult.at(c.level).periodMs, -shield.about("quick:", catapult)), 100), c.period);

        Content.BuildingDef garrison = CONTENT.building("garrison");
        int faster = shield.about("pace:", garrison) / 10 - GROWTH.sum(attacker, "foe:pace:guards", false);
        BattleRecord.StructureStat g = house(r, "garrison");
        assertTrue(shield.about("pace:", garrison) > 0 && GROWTH.sum(attacker, "foe:pace:guards", false) > 0);
        assertEquals(records.beat(garrison.at(g.level).periodMs, 100 - faster), g.guardPeriod);
        assertEquals(records.beat(garrison.at(g.level).guardFirstMs, 100 - faster), g.guardFirst);
    }

    /** What is said of everything that shoots reaches the Town Center too, whether it has its gun or not. What a coalition does for its walls asks for the gun. */
    @Test
    void whomABonusForBuildingsReaches() {
        List<String> guns = List.of("towncenter", "castle", "stronghold", "parliament", "tower", "ballistatower", "catapult", "redoubt", "snipertower", "airdefense", "missilesilo");
        for (Content.BuildingDef d : CONTENT.buildings) {
            Growth.Shield s = new Growth.Shield();
            s.add("strength:shooting", 10);
            s.add("strength:built", 100);
            s.add("strength:armed", 1000);
            boolean asks = d.id.equals("towncenter") || d.id.equals("parliament");
            int always = (guns.contains(d.id) ? 10 : 0) + (d.is("wall") || d.is("trap") ? 0 : 100) + (guns.contains(d.id) && !asks ? 1000 : 0);
            assertEquals(always, s.solid(d), d.id);
            s.add(VillageRules.CANNON, 1000);
            s.add("parliament:cannon", 10);
            assertEquals(always + (asks ? 1000 : 0), s.solid(d), d.id);
        }
        assertTrue(CONTENT.coalition("a-indians").gives.stream().anyMatch(g -> g.kind.equals("strength:armed")));
        assertEquals(List.of("guns:tower"), CONTENT.council.benefits.stream().filter(b -> b.id.equals("increase_dmg_defensive_tower")).findFirst().orElseThrow().kinds, "the Towers and nobody else");
    }

    /** Caltrops hold people back and weaken them, and for each there is a lesson of its own that adds points. A fifth of the speed is always left. */
    @Test
    void caltropsHoldBackAndWeaken() {
        Content.BuildingDef d = CONTENT.building("caltrops");
        for (int level : new int[] {5, d.levels.size()}) {
            Village town = developed(LAST);
            VillageRulesTest.stand(town, d.id, level);
            Content.BuildingLevel lv = d.at(level);
            for (int learned = 0; learned < 3; learned++) {
                if (learned > 0) {
                    town.learned.put(learned == 1 ? "tech-earlypreparation" : "tech-deception", 5);
                }
                Growth.Shield shield = GROWTH.shieldOf(town, false);
                BattleRecord.StructureStat s = house(new RecordBuilder(CONTENT, RULES).build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, new RecordBuilder.Edge().with(shield)), d.id);
                assertEquals(List.of(learned == 2 ? Math.min(80, lv.slow + 5) : lv.slow, learned > 0 ? lv.dulls + 10 : lv.dulls), List.of(s.slow, s.dulls));
                assertEquals(List.of(s.slow, s.dulls), List.of(shield.slowing(d, lv), shield.dulling(d, lv)), "the window says the same");
            }
        }
    }

    /**
     * Some of what is said of defenders is for those on foot, for the mounted ones or for those who count as Barracks troops. Troops who defend have what is said of Barracks troops themselves,
     * and nothing that is on display for defenders. Planes learn nothing from the others: only what is on display reaches their guns.
     */
    @Test
    void whomABonusForDefendersReaches() {
        List<String> foot = List.of("defender", "bunkerdefender", "rocketdefender", "specops", "toa", "urumi");
        List<String> riders = List.of("stabledefender", "chariotarcher", "t34");
        List<String> barracks = List.of("ambushvehicle", "coalitioncannon");
        List<String> troops = List.of("spartan", "swordsaint");
        List<String> ground = Stream.of(foot, riders, barracks, troops, List.of("bunkertank", "md500")).flatMap(List::stream).toList();
        List<String> everybody = Stream.concat(ground.stream(), Stream.of("interceptor")).toList();
        BattleRecord plain = watched(everybody, new Growth.Shield());
        Map.of("guard:%s:infantry", foot, "guard:%s:riders", riders, "guard:%s:barracks", barracks, "%s:barracks", troops, "guard:%s:all", ground).forEach((whom, who) -> {
            Growth.Shield s = new Growth.Shield();
            s.add(whom.formatted("hp"), 100);
            s.add(whom.formatted("damage"), 200);
            BattleRecord r = watched(everybody, s);
            for (String one : everybody) {
                BattleRecord.UnitStat before = unit(plain, one);
                BattleRecord.UnitStat now = unit(r, one);
                boolean meant = who.contains(one);
                assertEquals(List.of(VillageRules.more(before.hp, meant ? 100 : 0), VillageRules.more(before.damage, meant ? 200 : 0)), List.of((long) now.hp, (long) now.damage), whom + ": " + one);
            }
        });
        Growth.Shield learned = new Growth.Shield();
        List.of("guard", "guard:hp:all", "guard:damage:all", "guard:speed:all", "guard:hp:ground").forEach(kind -> learned.add(kind, 500));
        BattleRecord.UnitStat usual = unit(plain, "interceptor");
        BattleRecord.UnitStat plane = unit(watched(everybody, learned), "interceptor");
        assertEquals(List.of(usual.hp, usual.damage, usual.speed), List.of(plane.hp, plane.damage, plane.speed));
        Village town = developed(LAST);
        MuseumTest.crafted(town, "armor", Growth.HOME, 5, "guard:damage:all").wing = Growth.HOME;
        int shown = GROWTH.tenths(town, "guard:damage:all", false);
        assertTrue(shown > 0);
        BattleRecord r = watched(everybody, GROWTH.shieldOf(town, false));
        assertEquals(VillageRules.more(usual.damage, shown), unit(r, "interceptor").damage);
        assertEquals(List.of(VillageRules.more(unit(plain, "toa").damage, shown), (long) unit(plain, "spartan").damage), List.of((long) unit(r, "toa").damage, (long) unit(r, "spartan").damage));
    }

    private static Village.Guest guest(String unit, int level, String nation) {
        Village.Guest g = new Village.Guest();
        g.unit = unit;
        g.level = level;
        g.count = 1;
        g.nation = nation;
        return g;
    }

    /** Whoever is sent looks and fights like the troops of whoever has sent them, in an attack and as a defender. Those of whom nobody has written it down are like all others. */
    @Test
    void whoeverIsSentIsOfTheNationOfTheDonor() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Village town = developed(LAST);
        town.nation = "rome";
        town.stock.clear();
        town.buildings.removeIf(b -> b.type.equals("barracks")); // what it adds is not what is meant here
        Content.UnitDef archer = CONTENT.unit("archer");
        for (int level : new int[] {5, archer.levels.size()}) {
            town.guests.clear();
            for (String nation : List.of("", "england", "korea", "france")) {
                town.guests.add(guest("archer", level, nation));
            }
            RecordBuilder.Edge edge = new RecordBuilder.Edge();
            edge.hosts = records.homeHosts(town);
            RecordBuilder.Edge war = new RecordBuilder.Edge();
            war.hosts = records.hosts(town, 0, town.guests, Map.of());
            BattleRecord r = records.build(town, RecordBuilder.layoutOf(town), "rome", Map.of(), 5, edge);
            BattleRecord w = records.build(town, RecordBuilder.layoutOf(town), "rome", Map.of(), 5, war);
            List<List<Integer>> values = Stream.of(archer.at(level), CONTENT.special("england", archer, level), CONTENT.special("korea", archer, level), archer.at(level)).map(l -> List.of(l.hp, l.damage)).toList();
            assertEquals(3, new HashSet<>(values).size());
            assertEquals(List.of("", "england", "korea", "france"), r.army.stream().filter(a -> a.guest).map(a -> a.nation).toList());
            assertEquals(values, r.army.stream().filter(a -> a.guest).map(a -> r.unitStats.get(a.stat)).map(s -> List.of(s.hp, s.damage)).toList());
            for (BattleRecord one : List.of(r, w)) {
                List<BattleRecord.GuardGroup> gate = one.structures.stream().flatMap(s -> s.guards.stream()).filter(g -> g.role.equals(RecordBuilder.DONATED)).toList();
                assertEquals(List.of("", "england", "korea", "france"), gate.stream().map(g -> g.nation).toList());
                assertEquals(values, gate.stream().map(g -> one.unitStats.get(g.stat)).map(s -> List.of(s.hp, s.damage)).toList());
            }
        }
    }

    /** What the Barracks adds to its troops it adds to those too who defend the town for others: the hitpoints after everything else, the damage before. The nation of the town counts, not theirs. */
    @Test
    void theBarracksMakesDonatedDefendersStronger() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Village town = developed(LAST);
        town.buildings.removeIf(b -> b.type.equals("barracks"));
        stand(town, "barracks");
        Village.Building barracks = town.buildings.stream().filter(b -> b.type.equals("barracks")).findFirst().orElseThrow();
        for (String one : List.of("soldier", "archer", "commando")) {
            town.guests.add(guest(one, 3, ""));
        }
        Map<String, List<Integer>> skilled = CONTENT.building("barracks").at(25).skilled;
        assertEquals(List.of(190, 31), skilled.get("soldier"));
        for (String nation : List.of("", "england")) {
            town.nation = nation;
            List<List<Integer>> found = new ArrayList<>();
            for (int level : new int[] {1, 25}) {
                barracks.level = level;
                RecordBuilder.Edge edge = new RecordBuilder.Edge().with(GROWTH.shieldOf(town, true));
                edge.hosts = records.hosts(town, 0, town.guests, Map.of());
                edge.hosts.removeIf(h -> !h.role.equals(RecordBuilder.DONATED));
                BattleRecord r = records.build(developed(LAST), RecordBuilder.layoutOf(town), nation, Map.of(), 5, edge);
                r.structures.stream().flatMap(s -> s.guards.stream()).filter(g -> g.role.equals(RecordBuilder.DONATED)).map(g -> r.unitStats.get(g.stat)).forEach(s -> found.add(List.of(s.hp, s.damage)));
            }
            for (int i = 0; i < 3; i++) {
                String who = town.guests.get(i).unit;
                List<Integer> plus = skilled.getOrDefault(who + ":" + nation, skilled.getOrDefault(who, List.of(0, 0)));
                assertEquals(plus, List.of(found.get(i + 3).get(0) - found.get(i).get(0), found.get(i + 3).get(1) - found.get(i).get(1)), nation + " " + who);
            }
        }
        assertTrue(!skilled.get("archer:england").equals(skilled.get("archer")));
    }

    /** Lessons and the blessing make the troops of the Barracks harder to bring down, but not the Decoy Soldiers, though these strike harder with them. A law helps them too. */
    @Test
    void whatTheBarracksHasLearnedDoesNotProtectDecoys() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Village town = developed(LAST);
        town.nation = "";
        town.stock.clear();
        town.stock.put("decoy", 1);
        town.stock.put("soldier", 1);
        java.util.function.Function<Boolean, List<List<BattleRecord.UnitStat>>> look = war -> {
            RecordBuilder.Edge edge = new RecordBuilder.Edge().with(GROWTH.shieldOf(town, war));
            edge.war = war;
            for (String one : List.of("decoysoldier", "soldier")) {
                RecordBuilder.Host h = new RecordBuilder.Host();
                h.from = "towncenter";
                h.unit = one;
                h.level = 1;
                h.count = 1;
                edge.hosts.add(h);
            }
            BattleRecord r = records.build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, edge);
            return List.of(both(r, "decoysoldier"), both(r, "soldier"));
        };
        List<List<BattleRecord.UnitStat>> plain = look.apply(false);
        town.learned.put("tech-standingarmy", CONTENT.growth.subjects.stream().filter(s -> s.id.equals("tech-standingarmy")).findFirst().orElseThrow().most);
        RULES.goods.bless(town, CONTENT.item("b-armor"), T0);
        List<List<BattleRecord.UnitStat>> now = look.apply(false);
        for (int side = 0; side < 2; side++) {
            assertEquals(plain.get(0).get(side).hp, now.get(0).get(side).hp, "side " + side);
            assertTrue(now.get(0).get(side).damage > plain.get(0).get(side).damage, "side " + side);
            assertTrue(now.get(1).get(side).hp > plain.get(1).get(side).hp, "side " + side);
        }
        List<List<BattleRecord.UnitStat>> war = look.apply(true);
        town.laws.put("l-veterans", CONTENT.laws.most);
        assertTrue(look.apply(true).get(0).get(0).hp > war.get(0).get(0).hp);
    }

    /** The Zero only flies like a Fighter: what a town has learned about Fighters does nothing for it, on either side, but what is good for everybody from the Airstrip is good for it too. */
    @Test
    void theZeroHasNotLearnedWhatFightersHave() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Village town = developed(LAST);
        town.stock.clear();
        town.stock.put("fighter", 1);
        town.stock.put("x-zero", 1);
        for (String kind : List.of("hp:fighter", "damage:fighter", "coversam:fighter")) {
            CONTENT.growth.subjects.stream().filter(s -> s.gives.stream().anyMatch(g -> g.kind.equals(kind))).forEach(s -> town.learned.put(s.id, s.most));
        }
        MuseumTest.crafted(town, "armor", Growth.HOME, 5, "foe:hp:fighter").wing = Growth.HOME;
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(GROWTH.shieldOf(town, false));
        edge.hosts = records.hosts(town, 0, List.of(), Map.of("x-zero", 1));
        BattleRecord r = records.build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, edge);
        Content.UnitDef fighter = CONTENT.unit("fighter");
        int hall = GROWTH.total(town, "hp:", List.of("airstrip"), false);
        assertTrue(hall > 0 && GROWTH.tenths(town, "hp:fighter", false) > 0 && edge.shield.of("foe:hp:fighter") > 0);
        BattleRecord.UnitStat zero = r.unitStats.get(r.tactics.stream().filter(t -> t.type.equals("x-zero")).findFirst().orElseThrow().stat);
        assertEquals(VillageRules.more(fighter.at(zero.level).hp, hall), zero.hp);
        assertEquals(VillageRules.more(fighter.at(zero.level).damage, GROWTH.total(town, "damage:", List.of("airstrip"), false)), zero.damage);
        assertTrue(zero.extra == null || zero.extra.coverSam == 0);
        BattleRecord.UnitStat own = r.unitStats.get(r.army.get(0).stat);
        assertEquals(VillageRules.more(fighter.at(own.level).hp, hall + GROWTH.tenths(town, "hp:fighter", false) - edge.shield.of("foe:hp:fighter")), own.hp);
        BattleRecord.UnitStat guard = r.structures.stream().flatMap(s -> s.guards.stream()).map(g -> r.unitStats.get(g.stat)).filter(s -> s.type.equals("fighter")).findFirst().orElseThrow();
        assertEquals(VillageRules.more(fighter.at(guard.level).hp, hall), guard.hp);
    }

    /**
     * Whom four benefits of artifacts mean. Defenders who fly are no faster by the one for defenders, nor are troops who stand in as defenders; but a councilor means these too. What makes Soldiers quicker
     * is for every kind of Soldier, what makes Transports faster for the Recon too, and what makes Generals faster not for one who flies.
     */
    @Test
    void whomTheSpeedOfAnArtifactMeans() {
        Village town = developed(LAST);
        List<String> guards = List.of("defender", "t34", "md500", "swordsaint");
        BattleRecord plain = watched(guards, GROWTH.shieldOf(town, false));
        Village.Find shown = MuseumTest.crafted(town, "armor", Growth.HOME, 5, "guard:speed:all");
        shown.wing = Growth.HOME;
        BattleRecord now = watched(guards, GROWTH.shieldOf(town, false));
        assertEquals(List.of(true, true, false, false), guards.stream().map(who -> unit(now, who).speed > unit(plain, who).speed).toList());
        Growth.Shield told = new Growth.Shield();
        told.add("guard:speed:all", 300);
        BattleRecord council = watched(guards, told);
        assertEquals(List.of(true, true, false, true), guards.stream().map(who -> unit(council, who).speed > unit(plain, who).speed).toList());

        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        town.finds.clear();
        town.stock.clear();
        for (String one : List.of("soldier", "archer", "transport", "recon", "fighter", "t-greekfire")) {
            town.stock.put(one, 1);
        }
        for (String one : List.of("zhukov", "alexander")) {
            town.generals.put(one, new Village.General());
            town.generals.get(one).level = 1;
            town.generals.get(one).trained = true;
        }
        for (String kind : List.of("quick:soldier", "speed:transport", "speed:generals")) {
            for (String leader : List.of("zhukov", "alexander")) {
                town.leader = leader;
                town.finds.clear();
                BattleRecord before = records.build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, new RecordBuilder.Edge());
                MuseumTest.crafted(town, "armor", Growth.HOME, 5, kind).wing = Growth.HOME;
                BattleRecord after = records.build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, new RecordBuilder.Edge());
                Set<String> faster = new HashSet<>();
                for (int i = 0; i < before.unitStats.size(); i++) {
                    if (after.unitStats.get(i).speed > before.unitStats.get(i).speed || after.unitStats.get(i).quicker > before.unitStats.get(i).quicker) {
                        faster.add(after.unitStats.get(i).type);
                    }
                }
                assertEquals(switch (kind) {
                    case "quick:soldier" -> Set.of("soldier", "greekfirethrower");
                    case "speed:transport" -> Set.of("transport", "recon");
                    default -> leader.equals("zhukov") ? Set.of() : Set.of("alexander");
                }, faster, kind + " " + leader);
            }
        }
    }

    /**
     * How often troops strike and how fast they walk asks nobody whether they attack: what the town has for its own holds for those too who defend it, the Strike Study as well. Only what a Commando
     * learns in the Library is for one who attacks, and whoever flies is no faster.
     */
    @Test
    void whoStandsInAsADefenderIsAsQuickAsTheTroopsOfTheTown() {
        Village town = developed(LAST);
        town.nation = "";
        List<String> guards = List.of("soldier", "swordsaint", "heavytank", "rangedsiege", "assaultvehicle", "commando", "attackheli", "defender", "ambushvehicle");
        BattleRecord plain = watched(guards, GROWTH.shieldOf(town, false));
        for (String id : List.of("tech-warfare", "tech-ballistics", "tech-assaultforceoptimization", "tech-assaultbattalion", "strikebarracks-c2", "strikefactory-c4")) {
            town.learned.put(id, CONTENT.growth.subjects.stream().filter(s -> s.id.equals(id)).findFirst().orElseThrow().most);
        }
        MuseumTest.crafted(town, "armor", Growth.HOME, 5, "quick:soldier").wing = Growth.HOME;
        BattleRecord now = watched(guards, GROWTH.shieldOf(town, false));
        Set<String> quicker = new HashSet<>();
        for (String one : guards) {
            BattleRecord.UnitStat s = unit(now, one);
            int more = one.equals("swordsaint") ? GROWTH.tenths(town, "quick:soldier", false) : s.type.equals("defender") || s.type.equals("ambushvehicle") ? 0 : GROWTH.tenths(town, "quick:" + one, false);
            assertEquals(more, s.quicker - unit(plain, one).quicker, one);
            if (more > 0) {
                quicker.add(one);
            }
        }
        assertEquals(Set.of("soldier", "swordsaint", "heavytank", "rangedsiege", "assaultvehicle"), quicker);
        int library = GROWTH.learned(town, "speed:commando") - CONTENT.kind("speed:commando").taught.stream().filter(g -> g.subject.startsWith("strike")).mapToInt(g -> Growth.given(g, town.learned.get(g.subject))).sum();
        assertTrue(library > 0);
        for (String one : List.of("soldier", "assaultvehicle", "commando")) {
            int more = GROWTH.tenths(town, "speed:" + one, false) - (one.equals("commando") ? library : 0);
            assertTrue(more > 0, one);
            assertEquals(VillageRules.more(CONTENT.unit(one).speedAt(1), more) * CONTENT.rules.tickMs / 1000, unit(now, one).speed, one);
        }
        for (String one : List.of("swordsaint", "attackheli", "defender")) {
            assertEquals(unit(plain, one).speed, unit(now, one).speed, one);
        }
    }

    /** What makes Generals strike more often, and two munitions troops on the ground, asks nobody whether they attack. */
    @Test
    void generalsAndLadenTroopsAreQuickInDefenceToo() {
        Village town = developed(LAST);
        town.pieces.clear();
        List<String> guards = List.of("suntzu", "alexander", "ripley", "soldier", "swordsaint", "heavytank", "fighter", "defender");
        BattleRecord plain = watched(guards, GROWTH.shieldOf(town, false));
        for (String id : List.of("tech-fullyloadedoffense", "suntzu-e8", "tesla-d8")) {
            town.learned.put(id, CONTENT.growth.subjects.stream().filter(s -> s.id.equals(id)).findFirst().orElseThrow().most);
        }
        for (String who : List.of("soldier", "fighter")) { // the tank has only one
            for (int place = 0; place < 2; place++) {
                ManufactoryTest.carry(town, CONTENT.manufactory.munitions.get(place).id, 1, who, place);
            }
        }
        BattleRecord now = watched(guards, GROWTH.shieldOf(town, false));
        Map<String, Integer> more = new java.util.TreeMap<>();
        guards.forEach(who -> more.merge(who, unit(now, who).quicker - unit(plain, who).quicker, Integer::sum));
        more.values().removeIf(n -> n == 0);
        assertEquals(Map.of("alexander", 50, "suntzu", 250, "soldier", 50), more);
    }

    /**
     * Two councilors for defenders. Who makes them strike more often means those who are nothing else, no troops and no leaders. Who makes them faster means everybody who defends on the ground, leaders
     * and troops as well, but for a few who go their own way; an artifact that says the same does not mean these.
     */
    @Test
    void whomACouncilorForDefendersMeans() {
        List<String> guards = List.of("defender", "interceptor", "soldier", "batteringram", "mrl", "spartan", "md500", "alexander", "zhukov", "ripley", "eradicator");
        BattleRecord plain = watched(guards, new Growth.Shield());
        Growth.Shield told = new Growth.Shield();
        told.add("guard:quick:all", 200);
        told.add("guard:speed:all", 300);
        BattleRecord now = watched(guards, told);
        assertEquals(List.of("defender", "interceptor", "md500"), guards.stream().filter(who -> unit(now, who).quicker > unit(plain, who).quicker).toList());
        assertEquals(List.of("defender", "soldier", "alexander", "ripley"), guards.stream().filter(who -> unit(now, who).speed > unit(plain, who).speed).toList());
        Village town = developed(LAST);
        MuseumTest.crafted(town, "armor", Growth.HOME, 5, "guard:speed:all").wing = Growth.HOME;
        BattleRecord shown = watched(guards, GROWTH.shieldOf(town, false));
        assertEquals(List.of("defender"), guards.stream().filter(who -> unit(shown, who).speed > unit(plain, who).speed).toList());
    }

    /** One of each of these comes out of the Town Center of a town under this shield. */
    private static BattleRecord watched(List<String> units, Growth.Shield shield) {
        Village town = developed(LAST);
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(shield);
        for (String one : units) {
            RecordBuilder.Host h = new RecordBuilder.Host();
            h.from = "towncenter";
            h.unit = one;
            h.level = 1;
            h.count = 1;
            edge.hosts.add(h);
        }
        return new RecordBuilder(CONTENT, RULES).build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, edge);
    }

    /** A Committee hurries the defenders of a building for every finished wonder within ten tiles of it. */
    @Test
    void wondersHurryTheDefendersAroundThem() {
        Village town = developed(LAST);
        town.buildings.removeIf(b -> CONTENT.building(b.type).group > 0);
        for (String one : List.of("c-boudica", "c-yisunsin")) { // the head and an admiral
            Village.Find member = new Village.Find();
            member.id = town.nextId++;
            member.house = Council.HOUSE;
            member.kind = one;
            member.rank = 1;
            member.wing = Growth.WAR;
            town.finds.add(member);
        }
        int each = GROWTH.sum(town, "beside:guards", true);
        assertEquals(20, each);
        stand(town, "notredame");
        stand(town, "colosseum");
        stand(town, "tikal").level = 1;
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Growth.Shield shield = GROWTH.shieldOf(town, true);
        Content.BuildingLevel lv = CONTENT.building("garrison").at(1);
        for (int close = 0; close < 3; close++) {
            List<Content.PlacedDef> base = List.of(placed("garrison", 1, 30, 30), placed("notredame", 5, close > 0 ? 24 : 5, 30), placed("colosseum", 5, close > 1 ? 36 : 55, 30), placed("tikal", 1, 30, 36));
            BattleRecord r = records.build(v, base, "", Map.of(), 5, RecordBuilder.Edge.of(CONTENT, 0, 0).with(shield));
            assertEquals(records.beat(lv.periodMs, 100 - close * each), r.structures.get(0).guardPeriod, close + " wonders");
        }
        assertEquals(0, GROWTH.shieldOf(town, false).close.stream().filter(c -> c.kind.equals("pace:guards")).count(), "in the other wing it does nothing at home");
    }

    /** One lesson is only against defenders on foot: a fifth more than a blow counts against them otherwise. */
    @Test
    void castIronIsAgainstDefendersOnFoot() {
        Content.UnitDef soldier = CONTENT.unit("soldier");
        Village attacker = developed(LAST);
        attacker.stock.put("soldier", 1);
        for (int level : new int[] {1, soldier.levels.size()}) {
            attacker.unitLevels.put("soldier", level);
            for (int learned : new int[] {4, 5}) {
                attacker.learned.put("tech-castiron", learned);
                int[] against = unit(new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5), "soldier").against;
                Map<String, Integer> counts = new HashMap<>();
                for (int i = 0; i < against.length; i += 2) {
                    counts.put(CONTENT.traits.get(against[i]), against[i + 1]);
                }
                Map<String, Integer> usual = new HashMap<>(soldier.againstAt(level));
                if (learned == 5) {
                    usual.put("defender_infantry", usual.getOrDefault("defender_infantry", 100) * 120 / 100);
                }
                assertEquals(usual, counts, "level " + level);
            }
        }
    }

    /** Another one halves what those on horses and in Heavy Tanks do to Bazookas, and only that. */
    @Test
    void bazookasLearnAboutDefendersWhoRide() {
        List<String> riders = List.of("stabledefender", "postcavalry", "chariotarcher", "t34", "bunkertank");
        List<String> others = List.of("defender", "bunkerdefender", "rocketdefender", "specops", "ambushvehicle", "interceptor");
        List<String> all = new ArrayList<>(riders);
        all.addAll(others);
        BattleRecord r = watched(all, new Growth.Shield());
        for (String one : all) {
            assertEquals(riders.contains(one), unit(r, one).rides, one);
        }
        Village attacker = developed(LAST);
        attacker.stock.put("bazooka", 1);
        attacker.stock.put("machinegun", 1);
        attacker.learned.put("tech-warfare", 2);
        r = new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5);
        assertEquals(List.of(50, 0, 0), List.of(unit(r, "bazooka").sparedRiders, unit(r, "bazooka").coverUnits, unit(r, "machinegun").sparedRiders));
    }

    /** What the laws of the front give to whoever is in no detachment is not for planes, for mercenaries, for whoever has only been called and for whom allies have sent. What the Americans give is for all but planes. */
    @Test
    void theLawsOfTheFrontAreForWhoeverIsInNoDetachment() {
        Village attacker = developed(LAST);
        attacker.nation = "";
        stand(attacker, "parliament");
        stand(attacker, "barracks"); // room for a detachment
        for (String one : List.of("soldier", "archer", "heavytank", "attackheli", "fighter", "transport", "t-greekfire", "t-minuteman", "x-egyptian", "h-hittitewarrior")) {
            attacker.stock.put(one, 1);
        }
        attacker.generals.put("suntzu", new Village.General());
        attacker.generals.get("suntzu").level = 1;
        attacker.generals.get("suntzu").trained = true;
        attacker.leader = "suntzu";
        attacker.learned.put("suntzu-c6", 1);
        attacker.commanders.put("ripley", 1);
        Village.Detachment led = new Village.Detachment();
        led.leader = "ripley";
        led.troops.put("archer", 1);
        attacker.detachments.add(led);
        Village.Guest sent = new Village.Guest();
        sent.unit = "bazooka";
        sent.level = 1;
        sent.count = 1;
        attacker.guests.add(sent);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        java.util.function.Supplier<BattleRecord> battle = () -> records.build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5, RecordBuilder.Edge.of(CONTENT, 0, 0)); // coalitions fight in wars alone
        BattleRecord plain = battle.get();
        Set<String> line = Set.of("soldier", "heavytank", "attackheli", "paratrooper", "suntzu", "greekfirethrower");
        Set<String> loose = new HashSet<>(line);
        loose.addAll(Set.of("m-nubianarcher", "m-hittitewarrior", "minuteman", "suntzutank", "bazooka"));
        assertTrue(plain.unitStats.stream().map(s -> s.type).toList().containsAll(loose) && unit(plain, "archer").hp > 0 && unit(plain, "ripley").hp > 0 && unit(plain, "bazooka").hp > 0);
        for (String law : List.of("l-hitters", "l-support", "l-reaction", "l-leadership")) {
            attacker.laws.put(law, CONTENT.laws.most);
        }
        BattleRecord lawful = battle.get();
        attacker.laws.clear();
        attacker.formed.add("a-americans");
        attacker.unitLevels.put("a-americans", 1);
        BattleRecord allied = battle.get();
        for (int i = 0; i < plain.unitStats.size(); i++) {
            BattleRecord.UnitStat s = plain.unitStats.get(i);
            BattleRecord.UnitStat law = lawful.unitStats.get(i);
            BattleRecord.UnitStat ally = allied.unitStats.get(i);
            if (s.type.equals("archer") || s.type.equals("ripley")) { // the first detachment has laws of its own
                assertEquals(List.of(s.speed, s.speed), List.of(law.speed, ally.speed), s.type);
                if (s.type.equals("archer")) {
                    assertEquals(CONTENT.unit("archer").at(attacker.unitLevel("archer")).hp * 8 / 100.0, law.hp - s.hp, 1);
                }
                continue;
            }
            assertEquals(List.of(line.contains(s.type), line.contains(s.type), line.contains(s.type), loose.contains(s.type)),
                    List.of(law.hp > s.hp, law.speed > s.speed, law.extra != null && law.extra.starDash > 0, ally.speed > s.speed), s.type);
        }
    }

    /** Whoever is sent, by allies or by a coalition, has learned what the troops of the town have for which they fight, or its defenders. Troops who defend have both, but nothing of the Strike Study. */
    @Test
    void whoeverIsSentHasLearnedWhatOthersHave() {
        Village town = developed(LAST);
        CONTENT.growth.subjects.forEach(s -> town.learned.put(s.id, s.most));
        town.stock.put("soldier", 1);
        town.unitLevels.put("soldier", 3);
        Village.Guest sent = new Village.Guest();
        sent.unit = "soldier";
        sent.level = 3;
        sent.count = 1;
        town.guests.add(sent);
        town.formed.addAll(List.of("a-aztecs", "a-egyptians"));
        town.unitLevels.putAll(Map.of("a-aztecs", 1, "a-egyptians", 1));
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Edge edge = RecordBuilder.Edge.of(CONTENT, 0, 0).with(GROWTH.shieldOf(town, true));
        edge.allies = records.coalitionTroops(town, "attack", 0);
        edge.hosts = records.hosts(town, 0, town.guests, Map.of("t-raider", 1));
        stand(town, "alliancegate");
        stand(town, "stronghold");
        BattleRecord r = records.build(town, RecordBuilder.layoutOf(town), "", Map.of(), 5, edge);
        List<BattleRecord.UnitStat> soldiers = r.army.stream().map(s -> r.unitStats.get(s.stat)).filter(s -> s.type.equals("soldier")).toList();
        assertEquals(2, soldiers.size());
        assertTrue(soldiers.get(0).hp > CONTENT.unit("soldier").at(3).hp);
        assertEquals(List.of(soldiers.get(0).hp, soldiers.get(0).damage, soldiers.get(0).speed), List.of(soldiers.get(1).hp, soldiers.get(1).damage, soldiers.get(1).speed));
        // a coalition of the attacker: troops of the Barracks; one of the defender: mounted defenders
        int allied = 10 * GROWTH.sum(town, "coalitionArms", true) + GROWTH.tenths(town, "hp:coalition", true);
        BattleRecord.UnitStat eagle = unit(r, "eaglewarrior");
        assertTrue(GROWTH.tenths(town, "hp:barracks", true) > 0);
        assertEquals(VillageRules.more(CONTENT.unit("eaglewarrior").at(eagle.level).hp, allied + GROWTH.total(town, "hp:", Growth.wordsFor(CONTENT.unit("eaglewarrior")), true)), eagle.hp);
        BattleRecord.UnitStat archer = r.unitStats.get(r.rescuers.get(0).stat);
        assertEquals("chariotarcher", archer.type);
        assertTrue(r.structures.stream().filter(s -> s.type.equals("embassy")).allMatch(s -> s.guards.isEmpty()), "they come once, from the edge of the map");
        for (String kind : List.of("guard:hp:all", "guard:hp:riders", "guard:hp:ground")) {
            allied += GROWTH.tenths(town, kind, true);
        }
        assertEquals(VillageRules.more(CONTENT.unit("chariotarcher").at(archer.level).hp, allied), archer.hp);
        // at the gate and in the Stronghold: forty percent less than the own troops have in an attack, and what all defenders have besides
        for (String[] one : new String[][] {{"alliancegate", "soldier"}, {"stronghold", "rangedcav"}}) {
            BattleRecord.UnitStat guard = r.structures.stream().filter(s -> s.type.equals(one[0])).flatMap(s -> s.guards.stream()).map(g -> r.unitStats.get(g.stat)).filter(s -> s.type.equals(one[1])).findFirst().orElseThrow();
            Content.UnitLevel plain = CONTENT.unit(one[1]).at(guard.level);
            List<String> words = Growth.wordsFor(CONTENT.unit(one[1]));
            assertEquals(VillageRules.more(plain.hp, GROWTH.total(town, "hp:", words, true) - 400 + GROWTH.tenths(town, "guard:hp:all", true)), guard.hp, one[1]);
            assertEquals(VillageRules.more(plain.damage, GROWTH.total(town, "damage:", words, true) - 400 + GROWTH.tenths(town, "guard:damage:all", true)), guard.damage, one[1]);
        }
    }

    /** First the percentages and then whole seconds, for the first wave as for every other; but it takes two seconds at least, and ten from one wave to the next. */
    @Test
    void wavesOfDefendersCannotComeAtAnyPace() {
        Village town = developed(LAST);
        int level = stand(town, "garrison").level;
        Content.BuildingLevel lv = CONTENT.building("garrison").at(level);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Growth.Shield shield = GROWTH.shieldOf(town, false);
        for (int[] c : new int[][] {{0, 0, lv.guardFirstMs, lv.periodMs}, {250, 10, lv.guardFirstMs * 3 / 4 - 1_000, lv.periodMs * 3 / 4 - 1_000}, {800, 10, 2_000, 10_000}}) {
            shield.add("pace:garrison", c[0]);
            shield.add("sooner:garrison", c[1] - shield.about("sooner:", CONTENT.building("garrison")));
            BattleRecord.StructureStat g = house(records.build(v, RecordBuilder.layoutOf(town), "", Map.of(), 5, new RecordBuilder.Edge().with(shield)), "garrison");
            assertEquals(List.of(records.beat(c[2], 100), records.beat(c[3], 100)), List.of(g.guardFirst, g.guardPeriod), c[0] + " tenths of a percent sooner");
        }
    }

    /** Until a plane can fly again, or lets others out again: first the percentages and then whole seconds, but never less than three for a vehicle on the ground. */
    @Test
    void secondsLessAreLessAfterThePercentages() {
        Village attacker = developed(LAST);
        List.of("transport", "recon", "apc").forEach(one -> attacker.stock.put(one, 1));
        attacker.learned.putAll(Map.of("tech-reconnaissanceaircraft", 4, "tech-eliteparatroopers", 5, "tesla-b8", 3, "tech-mobileforces", 4, "tesla-e4", 5));
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        BattleRecord r = records.build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5);
        assertEquals(List.of(records.beat(30_000 * 9 / 10 - 3_000, 100), records.beat(22_000 * 9 / 10 - 3_000, 100), records.beat(9_000 * 9 / 10 - 1_000, 100)),
                List.of(unit(r, "transport").waveEvery, unit(r, "recon").waveEvery, unit(r, "apc").waveEvery));
        for (int i = 0; i < 6; i++) {
            MuseumTest.crafted(attacker, "armor", Growth.HOME, 5, "waves:apc").wing = Growth.HOME;
        }
        assertEquals(records.beat(3_000, 100), unit(records.build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5), "apc").waveEvery);
    }

    /** Marines who get out of a wreck have learned what others from the Barracks have. */
    @Test
    void whoeverGetsOutOfAWreckIsAsGoodAsOthers() {
        Village attacker = developed(LAST);
        attacker.stock.put("apc", 1);
        attacker.learned.put("tech-standingarmy", 5);
        MuseumTest.crafted(attacker, "armor", Growth.HOME, 5, "heirs:apc").wing = Growth.HOME;
        BattleRecord.UnitStat marine = unit(new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5), "eventmarine");
        int learned = GROWTH.tenths(attacker, "hp:barracks", false);
        assertTrue(learned > 0);
        assertEquals(VillageRules.more(CONTENT.unit("eventmarine").at(marine.level).hp, learned), marine.hp);
    }

    /** The last skills of the Strikes, each with the distance, the time and the number that the research tells. */
    @Test
    void theSkillsOfTheStrikesReachTheBattle() {
        Village attacker = developed(LAST);
        attacker.stock.put("lightsiege", 1);
        attacker.stock.put("batteringram", 1);
        Village town = developed(LAST);
        for (String house : List.of("tower", "ballistatower", "snipertower", "catapult", "stables", "bunker", "factory")) {
            stand(town, house);
        }
        town.learned.put("tech-resistance", 5); // tanks come out of a Factory that has fallen
        town.learned.put("tech-counteroffensive", 5);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (boolean learned : new boolean[] {false, true}) {
            if (learned) {
                List.of("strikebarracks-c10", "strikebarracks-c16").forEach(s -> attacker.learned.put(s, 1));
                List.of("striketowers-c2", "striketowers-c4", "striketowers-c6", "striketowers-c10", "strikedefenders-d6", "strikedefenders-d10").forEach(s -> town.learned.put(s, 1));
            }
            BattleRecord r = records.build(attacker, RecordBuilder.layoutOf(town), "", Map.of(), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(town, false)));
            for (Map.Entry<String, List<Integer>> e : Map.of("tower", List.of(30, 4_000), "ballistatower", List.of(30, 4_000), "snipertower", List.of(40, 10_000)).entrySet()) {
                assertEquals(learned ? e.getValue() : List.of(0, 0), List.of(house(r, e.getKey()).longDamage, house(r, e.getKey()).longReach), e.getKey());
            }
            assertEquals(learned ? List.of(20, 8) : List.of(0, 0), List.of(house(r, "catapult").slows, house(r, "catapult").slowsFor), "for a second");
            BattleRecord.StructureStat stables = house(r, "stables");
            assertEquals(learned ? List.of(0, 2) : List.of(0, 0), List.of(stables.waveCount, stables.evenCount));
            assertEquals(learned ? "bunkerdefender" : "", stables.waveStat < 0 ? "" : r.unitStats.get(stables.waveStat).type);
            for (BattleRecord.GuardGroup g : List.of(house(r, "bunker").guards.get(0), house(r, "factory").avengers.get(0))) {
                BattleRecord.UnitStat tank = r.unitStats.get(g.stat);
                assertEquals("bunkertank", tank.type);
                assertEquals(learned ? List.of(CONTENT.unit("bunkertank").at(tank.level).damage, 2_000) : List.of(0, 0), tank.extra == null ? List.of(0, 0) : List.of(tank.extra.blast, tank.extra.blastReach));
            }
            BattleRecord.ExtraStat mortar = unit(r, "lightsiege").extra;
            assertEquals(learned ? List.of(30, 4_000) : List.of(0, 0), mortar == null ? List.of(0, 0) : List.of(mortar.longDamage, mortar.longReach));
            BattleRecord.UnitStat ram = unit(r, "batteringram");
            Content.UnitLevel at = CONTENT.unit("batteringram").at(ram.level);
            assertEquals(at.chargeReach + (learned ? 1_000 : 0), ram.chargeReach);
            assertEquals(List.of(at.charge, 0), List.of(ram.charge, ram.splash), "nobody has made him any stronger, and only his first blow is felt around it");
            assertTrue(at.charge > at.damage && ram.chargeAll);
            assertEquals(List.of(CONTENT.traits.indexOf("defensive"), at.spared), List.of(ram.spared[0], ram.spared[1]));
        }
    }

    /** With its third level Offensive Ballistics does not make missiles any stronger: they are ready in half the time. */
    @Test
    void missilesAreReadyAfterTenSecondsOrAfterFive() {
        Village attacker = developed(LAST);
        stand(attacker, "missilesilo");
        List<Integer> waits = new java.util.ArrayList<>();
        List<Integer> amounts = new java.util.ArrayList<>();
        for (int level = 1; level <= 3; level++) {
            attacker.learned.put("tech-offensiveballistics", level);
            BattleRecord.TacticSlot missile = new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5).tactics.stream()
                    .filter(t -> t.type.equals("missile")).findFirst().orElseThrow();
            waits.add(missile.waits * CONTENT.rules.tickMs / 1_000);
            amounts.add(missile.amount);
        }
        assertEquals(List.of(10, 10, 5), waits, "in whole seconds");
        assertTrue(amounts.get(1) > amounts.get(0));
        assertEquals(amounts.get(1), amounts.get(2));
    }

    /** It has a hundred levels, and most of them are worth three tenths of a percent. */
    @Test
    void everyLevelOfTheReconSkillCounts() {
        Village attacker = developed(LAST);
        attacker.stock.put("recon", 1);
        Content.SubjectDef skill = CONTENT.subject("strikeairstrip-b8");
        int base = 10 * CONTENT.unit("recon").marks;
        for (int level = 1; level <= skill.most; level++) {
            attacker.learned.put(skill.id, level);
            BattleRecord.UnitStat recon = unit(new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5), "recon");
            assertEquals(base + Growth.given(skill.gives.get(0), level), 10 * recon.marks + recon.markTenths, "level " + level);
        }
        assertEquals(100, skill.most);
    }

    /** Resistance: they come out of a building that has fallen, and out of a Blacksmith whoever the nation has of its own. */
    @Test
    void someComeWhenABuildingHasFallen() {
        Village town = developed(LAST);
        for (String house : List.of("barracks", "waracademy", "factory", "redoubt")) {
            stand(town, house);
        }
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (String nation : List.of("korea", "rome", "greece", "")) {
            town.nation = nation;
            for (boolean learned : new boolean[] {false, true}) {
                town.learned.clear();
                if (learned) {
                    town.learned.put("tech-resistance", 5);
                    town.learned.put("tech-counteroffensive", 5);
                }
                BattleRecord r = records.build(v, RecordBuilder.layoutOf(town), nation, Map.of(), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(town, false)));
                Map<String, String> who = Map.of("barracks", "3 defender", "waracademy", "2 stabledefender", "factory", "1 bunkertank", "mercenarycamp", "1 campdefender", "redoubt", "3 machinegun",
                        "blacksmith", nation.equals("korea") ? "3 postarcher" : nation.equals("greece") ? "2 postcavalry" : "4 postsoldier");
                who.forEach((house, sent) -> {
                    BattleRecord.StructureStat s = house(r, house);
                    assertEquals(learned ? List.of(sent) : List.of(), s.avengers.stream().map(g -> g.count + " " + r.unitStats.get(g.stat).type).toList(), house);
                    assertTrue(s.guards.isEmpty(), "and nobody before that");
                });
            }
        }
    }

    /**
     * From the research: whoever trains nobody sends people who are as good as the best Garrison, Bunker or Stables of the town, even if somebody works on that or it has been put up in one corner, and of
     * the first level where there is none; what has never been finished does not count. Machine Gun Infantry is as good as the town has taught it. The nation's own are taught by the Command Post, and
     * whoever stands beside a Caravan by the Town Center.
     */
    @Test
    void whoComesOutOfAnotherBuildingIsAsGoodAsTheBestOfTheTown() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int best : new int[] {0, 7, 20}) {
            Village town = developed(LAST);
            town.nation = "rome";
            town.learned.put("tech-resistance", 5);
            town.learned.put("tech-counteroffensive", 5);
            town.learned.put("tech-partisans", 5);
            town.learned.put("tubman-c10", 1);
            town.learned.put("olds-c6", 1);
            town.unitLevels.put("machinegun", 1 + best);
            town.buildings.removeIf(b -> List.of("garrison", "bunker", "stables", WarBase.POST, "caravan", "house", "mercenarycamp").contains(b.type));
            for (String house : List.of("barracks", "waracademy", "factory", "redoubt", "colosseum", "mercenarycamp", "caravan", "house")) {
                stand(town, house);
            }
            for (String house : List.of("garrison", "bunker", "stables", WarBase.POST)) {
                if (best > 0) {
                    VillageRulesTest.stand(town, house, 3);
                    VillageRulesTest.stand(town, house, best).job = new Village.Job();
                }
                VillageRulesTest.stand(town, house, 1).level = 0; // it is put up for the first time
                town.buildings.getLast().job = new Village.Job();
            }
            List<Content.PlacedDef> layout = RecordBuilder.layoutOf(town);
            for (int core : new int[] {16, 17, 18}) {
                layout.stream().filter(p -> p.type.equals("towncenter")).forEach(p -> p.level = core);
                BattleRecord r = records.build(v, layout, "rome", Map.of(), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(town, false)));
                Map<String, Integer> levels = new TreeMap<>();
                for (BattleRecord.StructureStat s : r.structures) {
                    (s.guards.isEmpty() ? s.avengers : s.guards).forEach(g -> levels.put(s.type + " " + r.unitStats.get(g.stat).type, r.unitStats.get(g.stat).level));
                }
                Map<String, Integer> wanted = new TreeMap<>(Map.of("barracks defender", Math.max(1, best), "colosseum defender", Math.max(1, best), "towncenter defender", Math.max(1, best),
                        "waracademy stabledefender", best == 0 ? 1 : CONTENT.building("stables").at(best).guardLevel, "factory bunkertank", best == 0 ? 1 : CONTENT.building("bunker").at(best).guardLevel, "mercenarycamp campdefender", 1, "redoubt machinegun", 1 + best,
                        "house postarcher", best == 0 ? 2 : CONTENT.building(WarBase.POST).at(best).teaches.get("postarcher"), "caravan bunkerdefender", new int[] {1, 16, 26}[core - 16]));
                wanted.keySet().forEach(k -> assertEquals(wanted.get(k), levels.get(k), k + " with " + best + " in age " + core));
            }
        }
        RecordBuilder.Edge old = new RecordBuilder.Edge().with(GROWTH.shieldOf(developed(LAST), false));
        old.shield.gunners = 0;
        old.shield.add("guards:redoubt", 30);
        Content.PlacedDef p = new Content.PlacedDef();
        p.type = "redoubt";
        p.level = 1;
        BattleRecord r = records.build(v, List.of(p), "", Map.of(), 5, old);
        assertEquals(CONTENT.unit("machinegun").top(CONTENT.building("redoubt").at(1).era), r.unitStats.get(r.structures.get(0).avengers.get(0).stat).level, "a shield from before does not know");
    }

    /** From the research: a House sends out one archer of the nation after two seconds and then one every 15 seconds, never more than three at a time; one archer stands beside a Caravan from the beginning. */
    @Test
    void housesAndCaravansAreGuardedInWaysOfTheirOwn() {
        Village town = developed(LAST);
        town.nation = "korea";
        stand(town, "house");
        stand(town, "caravan");
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        assertTrue(house(records.build(v, RecordBuilder.layoutOf(town), "korea", Map.of(), 5, new RecordBuilder.Edge().with(GROWTH.shieldOf(town, false))), "house").guards.isEmpty());
        town.learned.put("tubman-c10", 1);
        town.learned.put("olds-c6", 1);
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(GROWTH.shieldOf(town, false));
        edge.shield.grown.keySet().removeIf(k -> k.startsWith("pace:") || k.startsWith("sooner:") || k.equals("alarm"));
        BattleRecord r = records.build(v, RecordBuilder.layoutOf(town), "korea", Map.of(), 5, edge);
        BattleRecord.StructureStat home = house(r, "house");
        assertEquals(List.of(1, 3, 1, 11_000), List.of(home.endless, home.guardMost, home.guards.get(0).count, home.guardRange));
        assertEquals(List.of(records.beat(2_000, 100), records.beat(15_000, 100)), List.of(home.guardFirst, home.guardPeriod));
        assertEquals(List.of("postarcher", "ground+hover"), List.of(r.unitStats.get(home.guards.get(0).stat).type, home.guards.get(0).aims));
        assertEquals(CONTENT.nation("korea").special.post.get(home.guards.isEmpty() ? 0 : r.unitStats.get(home.guards.get(0).stat).level - 1).hp, r.unitStats.get(home.guards.get(0).stat).hp, "one of its own");
        BattleRecord.StructureStat cart = house(r, "caravan");
        assertEquals(List.of(0, 1), List.of(cart.endless, cart.guards.size()));
        assertEquals(List.of("bunkerdefender", 1, true, 0, 0), List.of(r.unitStats.get(cart.guards.get(0).stat).type, cart.guards.get(0).count, cart.guards.get(0).ready, cart.guards.get(0).first, cart.guards.get(0).every));
    }

    /** From the research: five buildings are no targets. All others are. */
    @Test
    void fiveBuildingsAreSpared() {
        Set<String> spared = new java.util.TreeSet<>();
        for (Content.BuildingDef d : CONTENT.buildings) {
            if (!d.is(Land.YARD) && !d.is(Land.ROAD)) {
                Content.PlacedDef p = new Content.PlacedDef();
                p.type = d.id;
                p.level = 1;
                BattleRecord r = new RecordBuilder(CONTENT, RULES).build(v, List.of(p), "", Map.of(), 5, new RecordBuilder.Edge());
                if (r.structures.get(0).spared) {
                    spared.add(d.id);
                }
            }
        }
        assertEquals(Set.of("alliancegate", "councilchambers", "dock", "embassy", "museum"), spared);
    }

    /** Somebody attacks a town that is just like his own. */
    private BattleRecord mirrored() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(GROWTH.shieldOf(v, false));
        edge.hosts = records.homeHosts(v);
        return records.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
    }

    /** First whoever attacks, and then whoever defends. */
    private static List<BattleRecord.UnitStat> both(BattleRecord r, String unit) {
        return r.unitStats.stream().filter(s -> s.type.equals(unit)).toList();
    }

    private void leads(String general, int level) {
        v.generals.put(general, new Village.General());
        v.generals.get(general).trained = true;
        v.generals.get(general).level = level;
        v.leader = general;
    }

    /** Most generals are quick up to their 20th level. After that they walk, and whoever defends a town goes three tenths faster than whoever attacks one. */
    @Test
    void theLevelSaysHowFastAGeneralWalks() {
        for (int[] c : new int[][] {{20, 1_700, 1_700}, {21, 900, 1_170}, {120, 900, 1_170}}) {
            leads("alexander", c[0]);
            assertEquals(List.of(c[1] * CONTENT.rules.tickMs / 1_000, c[2] * CONTENT.rules.tickMs / 1_000), both(mirrored(), "alexander").stream().map(s -> s.speed).toList(), "level " + c[0]);
        }
        assertEquals(List.of(6_000, 750, 2_000), List.of("interceptor", "ripley", "petraherrera").stream().map(who -> CONTENT.unit(who).speedAt(1)).toList());
    }

    /** What makes somebody's shots stronger does so with both of his weapons. The cannon of the Eradicator is for an attack, and only that one reaches a tile farther at his last level. */
    @Test
    void secondWeaponsReachTheBattle() {
        v.stock.clear();
        v.stock.put("attackheli", 1);
        v.unitLevels.put("attackheli", 18);
        v.detachments.add(new Village.Detachment());
        v.detachments.get(0).leader = "eradicator";
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int rank : new int[] {99, 100}) {
            v.commanders.put("eradicator", rank);
            BattleRecord r = mirrored();
            BattleRecord.UnitStat heli = unit(r, "attackheli");
            Content.UnitLevel at = CONTENT.unit("attackheli").at(18);
            int more = heli.bare - at.damage;
            assertEquals(List.of(at.rockets.damage + more, records.beat(2_000, 100), 5_000, 1_000, 2), List.of(heli.rockets.damage, heli.rockets.period, heli.rockets.range, heli.rockets.splash, heli.rockets.flight));
            assertArrayEquals(new int[] {CONTENT.traits.indexOf("building"), 500}, heli.rockets.against);
            assertArrayEquals(new int[] {CONTENT.traits.indexOf("defender"), 300}, heli.against);
            assertEquals(List.of(records.beat(300, 100), 4_000), List.of(heli.period, heli.range), "the gun");
            List<BattleRecord.UnitStat> flames = both(r, "eradicator");
            BattleRecord.WeaponStat cannon = flames.get(0).cannon;
            assertEquals(List.of(CONTENT.unit("eradicator").at(rank).cannon.damage, records.beat(3_000, 100), rank == 100 ? 8_000 : 7_000, 0, 2), List.of(cannon.damage, cannon.period, cannon.range, cannon.splash, cannon.flight));
            assertEquals(List.of(3_000, 3_000), flames.stream().map(s -> s.range).toList());
            assertEquals(null, flames.get(1).cannon);
        }
        assertEquals(List.of(9_000, 24_102), List.of(CONTENT.unit("eradicator").at(1).cannon.damage, CONTENT.unit("eradicator").at(100).cannon.damage));
    }

    /** Room for fifteen, and six tiles around it, but not for leaders; the University adds to both. Whoever defends only heals. */
    @Test
    void theRoomOfAHelicopterReachesTheBattle() {
        v.stock.clear();
        v.stock.put("supportheli", 1);
        Village.Guest given = new Village.Guest();
        given.unit = "supportheli";
        given.level = 1;
        given.count = 1;
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int level : new int[] {0, 1, 5}) {
            v.learned.put(subject("brings:supportheli").id, level);
            v.learned.put(subject("drops:supportheli").id, level);
            RecordBuilder.Edge edge = new RecordBuilder.Edge();
            edge.hosts = records.hosts(v, 1, List.of(given), Map.of());
            edge.hosts.forEach(h -> h.from = "towncenter");
            List<BattleRecord.UnitStat> helis = both(records.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5, edge), "supportheli");
            assertEquals(List.of(15 + 2 * level, 0), helis.stream().map(s -> s.brings).toList());
            assertEquals(List.of(6_000 + 600 * level, 0), helis.stream().map(s -> s.drops).toList());
        }
        v.stock.put("soldier", 1);
        v.commanders.put("ripley", 1);
        leads("alexander", 1);
        BattleRecord r = mirrored();
        assertEquals(List.of(true, true, false), List.of("alexander", "ripley", "soldier").stream().map(who -> unit(r, who).leads).toList(), "there is no room for leaders in it");
    }

    /**
     * One lesson of Sun Tzu calls a tank, once in a battle, and another one calls two of them every seventy seconds and drives everybody around him on even more. Whoever attacks can use it
     * at once, and whoever defends does so by himself after six and a half seconds. It does not make anybody faster beside that.
     */
    @Test
    void whatSunTzuDoesReachesTheBattle() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        v.stock.clear();
        v.stock.put("soldier", 1);
        v.stock.put("heavytank", 1);
        v.learned.put(subject("hp:heavytank").id, subject("hp:heavytank").most);
        int period = unit(mirrored(), "soldier").period;
        for (int learned = 0; learned <= 2; learned++) {
            if (learned > 0) {
                v.learned.put(learned == 1 ? "suntzu-c6" : "suntzu-c12", 1);
            }
            leads("alexander", 20);
            assertTrue(mirrored().tactics.stream().noneMatch(t -> t.by >= 0), "only he can do it");
            v.generals.remove("alexander");
            for (int level : new int[] {20, 30}) {
                leads("suntzu", level);
                BattleRecord r = mirrored();
                assertEquals(period, unit(r, "soldier").period);
                List<BattleRecord.TacticSlot> arts = new java.util.ArrayList<>(r.tactics.stream().filter(t -> t.by >= 0).toList());
                both(r, "suntzu").stream().filter(s -> s.art != null).forEach(s -> arts.add(s.art));
                assertEquals(learned == 0 ? 0 : 2, arts.size());
                if (learned == 0) {
                    continue;
                }
                assertEquals("suntzu", r.unitStats.get(r.army.get(arts.get(0).by).stat).type);
                assertEquals(null, unit(r, "suntzu").art);
                for (BattleRecord.TacticSlot does : arts) {
                    boolean home = does == arts.get(1);
                    assertEquals(List.of(learned, learned == 1 ? 85 : 75, learned == 2 && level == 30 ? 7_000 : 6_000), List.of(does.alsoCount, does.rate, does.radius));
                    assertEquals(List.of(15_000, learned == 1 ? 0 : 70_000, home ? 6_500 : 0), List.of(does.lasts, does.again, does.waits).stream().map(n -> 500 * Math.round(n * r.tickMs / 500f)).toList(), "how long, and when");
                    BattleRecord.UnitStat tank = r.unitStats.get(does.also);
                    assertEquals(List.of("suntzutank", level == 20 ? 4 : 5), List.of(tank.type, tank.level));
                    int hp = GROWTH.total(v, "hp:", List.of("heavytank"), false);
                    assertTrue(hp > 0);
                    assertEquals(VillageRules.more(CONTENT.unit("suntzutank").at(tank.level).hp, hp), tank.hp, "whoever calls them has made them better together with his Heavy Tanks");
                }
                List<com.astra.sim.Order> orders = Barbarians.orders(r, 5).stream().filter(o -> o.kind.equals(com.astra.sim.Order.INVOKE) && r.tactics.get(o.slot).by >= 0).toList();
                assertEquals(learned == 1, orders.size() == 1, orders.size() + " times");
            }
            v.generals.remove("suntzu");
        }
    }

    /** His tank counts as a Heavy Tank in everything the town has learned, so gunners get out of it as well. But nobody gets out of those. */
    @Test
    void whoGetsOutOfTheTankOfSunTzuIsNone() {
        v.stock.clear();
        v.stock.put("soldier", 1);
        v.learned.put("suntzu-c6", 1);
        v.learned.put(subject("survivor:heavytank").id, 1);
        leads("suntzu", 20);
        BattleRecord r = mirrored();
        BattleRecord.UnitStat tank = unit(r, "suntzutank");
        assertEquals(1, tank.cargoCount);
        BattleRecord.UnitStat gunner = r.unitStats.get(tank.cargo);
        assertEquals(List.of("machinegun", 0), List.of(gunner.type, gunner.cargoCount));
    }

    private static BattleRecord.StructureStat house(BattleRecord r, String type) {
        return r.structures.stream().filter(s -> s.type.equals(type)).findFirst().orElseThrow();
    }

    private static int hp(BattleRecord r, String unit) {
        return unit(r, unit).hp;
    }

    private static BattleRecord.UnitStat unit(BattleRecord r, String unit) {
        return r.unitStats.stream().filter(s -> s.type.equals(unit)).findFirst().orElseThrow();
    }
}
