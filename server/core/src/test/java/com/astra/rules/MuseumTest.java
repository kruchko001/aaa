package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.grown;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.FindDef;
import com.astra.content.Content.TypeDef;
import com.astra.sim.BattleRecord;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What stands in the exhibits, what it gives, and how it gets better. */
class MuseumTest {
    static final Museum MUSEUM = RULES.museum;
    static final Content.MuseumDef DEF = CONTENT.museum;
    static final List<FindDef> ALL = CONTENT.growth.finds.stream().filter(f -> f.house.equals(Museum.HOUSE)).toList();
    static final String HOME = Growth.HOME;
    static final String WAR = Growth.WAR;
    static final long HOUR = 3_600_000L;

    Village v = developed(18);

    static void ok(String code) {
        assertEquals("OK", code);
    }

    String run(String type, String target, int building, int x, long now) {
        return RULES.apply(v, act(type, target, building, x, 0, 1), now);
    }

    String craft(int count) {
        return RULES.apply(v, act("craft", Museum.FRAGMENTS, 0, 0, 0, count), T0);
    }

    static FindDef any(String type, String hall, int n) {
        return ALL.stream().filter(d -> d.type.equals(type) && d.hall.equals(hall)).skip(n).findFirst().orElseThrow();
    }

    /** An artifact that can be crafted, with these benefits: of the best tier there is for one, and at the last level. */
    static Village.Find crafted(Village v, String type, String hall, int stars, String... benefits) {
        Village.Find f = put(v, any(type, hall, 0).id, stars, benefits.length);
        for (String kind : benefits) {
            f.traits.add(kind);
            f.tiers.add(DEF.tierOdds.size());
        }
        f.levels.replaceAll(l -> MUSEUM.levelMost());
        return f;
    }

    /** One that nobody can craft, at the first level. */
    static Village.Find precious(Village v, FindDef d, int stars, boolean mythical) {
        Village.Find f = put(v, d.id, stars, mythical ? 6 : 5);
        f.mythical = mythical;
        return f;
    }

    static Village.Find put(Village v, String kind, int stars, int benefits) {
        Village.Find f = new Village.Find();
        f.id = v.nextId++;
        f.house = Museum.HOUSE;
        f.kind = kind;
        f.rank = stars;
        for (int i = 0; i < benefits; i++) {
            f.levels.add(1);
        }
        v.finds.add(f);
        return f;
    }

    /** The only Museum of the town, without the ruin that stands there from the beginning. */
    private void museum(int level) {
        v.buildings.removeIf(b -> b.type.equals(Museum.HOUSE) && b.level == 0);
        v.buildings.stream().filter(b -> b.type.equals(Museum.HOUSE)).findFirst().orElseThrow().level = level;
    }

    private static List<String> pool(TypeDef t, String hall) {
        return hall.equals(WAR) ? t.warPool : t.homePool;
    }

    // ------------------------------------------------------------------ exhibits

    @Test
    void everyExhibitIsForOneType() {
        for (int level = 1; level <= CONTENT.building(Museum.HOUSE).levels.size(); level++) {
            for (String hall : List.of(HOME, WAR)) {
                v.finds.clear();
                museum(level);
                int places = 0;
                for (TypeDef t : DEF.types) {
                    int room = MUSEUM.exhibits(t, hall, level);
                    places += room;
                    boolean mythical = t.id.equals(Museum.MYTHICAL);
                    List<FindDef> kinds = ALL.stream().filter(d -> d.hall.equals(hall) && (mythical ? d.mythical : d.type.equals(t.id))).toList();
                    for (int i = 0; i < room; i++) {
                        ok(run("display", hall, one(kinds.get(i), mythical).id, 0, T0));
                    }
                    if (!kinds.isEmpty()) {
                        assertEquals("CAPACITY", run("display", hall, one(kinds.get(room), mythical).id, 0, T0), t.id + " at level " + level);
                    } else {
                        assertEquals(0, room, "nothing can ever stand there: " + t.id);
                    }
                }
                assertEquals(places, MUSEUM.exhibitsIn(hall, level));
                assertEquals(places, v.finds.stream().filter(f -> f.wing.equals(hall)).count());
            }
        }
        assertTrue(MUSEUM.exhibitsIn(HOME, 1) > 0 && MUSEUM.exhibitsIn(WAR, 1) > 0, "a first Museum has something to show in both halls");
    }

    private Village.Find one(FindDef d, boolean mythical) {
        Village.Find f = precious(v, d, 1, mythical);
        if (!d.type.equals(Museum.LEGENDARY)) {
            f.traits.addAll(List.of("guns:tower", "guns:tower", "hp:soldier", "hp:soldier", "hp:generals"));
            f.tiers.addAll(List.of(1, 2, 3, 1, 2));
        }
        return f;
    }

    @Test
    void anArtifactBelongsToOneHall() {
        Village.Find sword = crafted(v, "weapon", HOME, 1, "guns:tower", "guns:tower", "hp:soldier", "hp:soldier", "hp:generals");
        Village.Find tool = crafted(v, "weapon", WAR, 1, "guns:tower", "guns:tower", "hp:soldier", "hp:soldier", "hp:generals");
        assertEquals("BAD_REQUEST", run("display", WAR, sword.id, 0, T0));
        assertEquals("BAD_REQUEST", run("display", HOME, tool.id, 0, T0));
        assertEquals("BAD_REQUEST", run("display", Museum.SHOWCASE, sword.id, 0, T0), "the Showcase is for Legendary ones");
        assertEquals("BAD_REQUEST", run("display", "attic", sword.id, 0, T0));
        assertEquals("BAD_REQUEST", run("display", HOME, 999, 0, T0));
        ok(run("display", HOME, sword.id, 0, T0));
        assertEquals("ALREADY_DONE", run("display", HOME, sword.id, 0, T0));
        ok(run("display", "", sword.id, 0, T0));
        assertEquals("", sword.wing);

        ok(run("display", WAR, tool.id, 0, T0));
        v.buildings.removeIf(b -> b.type.equals("alliancegate"));
        assertFalse(MUSEUM.opens(v, WAR));
        assertEquals("FACILITY_REQUIRED", run("display", WAR, crafted(v, "armor", WAR, 1, "guns:tower").id, 0, T0), "without an alliance there are no World Wars");
        v.finds.clear();
        v.resources.put("fragments", 90_000L);
        for (int i = 0; i < 6; i++) {
            ok(craft(DEF.many));
        }
        assertTrue(v.finds.stream().allMatch(f -> MUSEUM.hallOf(f).equals(HOME)), "and nothing comes for the hall that nobody can use");
    }

    @Test
    void theHermitageAddsAnExhibitForAnythingButMythicalOnes() {
        museum(1);
        List<Village.Find> waiting = new java.util.ArrayList<>();
        for (String hall : List.of(HOME, WAR)) {
            int places = MUSEUM.exhibits(MUSEUM.type(Museum.LEGENDARY), hall, 1);
            for (int i = 1; i <= places; i++) {
                ok(run("display", hall, precious(v, any(Museum.LEGENDARY, hall, i), 1, false).id, 0, T0));
            }
            waiting.add(precious(v, any(Museum.LEGENDARY, hall, 0), 1, false));
            assertEquals("CAPACITY", run("display", hall, waiting.get(waiting.size() - 1).id, 0, T0));
        }
        Village.Building wonder = stand(v, Museum.HERMITAGE);
        assertEquals(1, MUSEUM.extra(v));
        List<FindDef> mythical = ALL.stream().filter(d -> d.mythical && d.hall.equals(HOME)).toList();
        int most = MUSEUM.exhibits(MUSEUM.type(Museum.MYTHICAL), HOME, 1);
        for (int i = 0; i < most; i++) {
            ok(run("display", HOME, precious(v, mythical.get(i), 1, true).id, 0, T0));
        }
        assertEquals("CAPACITY", run("display", HOME, precious(v, mythical.get(most), 1, true).id, 0, T0));
        Village.Find sword = crafted(v, "weapon", HOME, 1, "guns:tower");
        Village.Find second = crafted(v, "weapon", HOME, 1, "guns:tower");
        Village.Find shield = crafted(v, "armor", HOME, 1, "guns:tower");
        ok(run("display", HOME, sword.id, 0, T0));
        ok(run("display", HOME, second.id, 0, T0));
        ok(run("display", HOME, shield.id, 0, T0));
        assertEquals(1, MUSEUM.beyond(v, HOME));
        assertEquals("CAPACITY", run("display", HOME, crafted(v, "armor", HOME, 1, "guns:tower").id, 0, T0), "there is one more, not one for each type");
        assertEquals("CAPACITY", run("display", HOME, waiting.get(0).id, 0, T0));
        ok(run("display", WAR, waiting.get(1).id, 0, T0));

        ok(run("raze", "", wonder.id, 0, T0));
        assertEquals(0, MUSEUM.beyond(v, HOME));
        assertEquals(0, MUSEUM.beyond(v, WAR));
        assertEquals(MUSEUM.exhibits(MUSEUM.type(Museum.LEGENDARY), WAR, 1), v.finds.stream().filter(f -> f.wing.equals(WAR)).count(), "without the wonder one goes back into the storage");
        assertEquals(1, List.of(sword, second).stream().filter(f -> f.wing.equals(HOME)).count());
        assertEquals(HOME, shield.wing);
    }

    // ------------------------------------------------------------------ what they give

    @Test
    void onDisplayItGivesAsMuchAsItHasStars() {
        Village.Find f = crafted(v, "armor", HOME, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        assertEquals(0, RULES.growth.sum(v, "strength:tower", false), "in the storage it gives nothing");
        ok(run("display", HOME, f.id, 0, T0));
        int each = MUSEUM.worth("strength:tower", 3, MUSEUM.levelMost());
        assertEquals((2 * each + 5) / 10, RULES.growth.sum(v, "strength:tower", false));
        assertEquals(0, RULES.growth.sum(v, "guns:tower", false), "the third star is not open");
        assertEquals(0, RULES.growth.sum(v, "strength:tower", true), "the Main Hall does not count in a World War");
        assertEquals((2 * each + 5) / 10, RULES.growth.shieldOf(v, false).of("strength:tower") / 10);

        Village.Find g = crafted(v, "armor", WAR, 5, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        ok(run("display", WAR, g.id, 0, T0));
        assertEquals((2 * each + 5) / 10, RULES.growth.sum(v, "strength:tower", true));
        assertEquals((MUSEUM.worth("guns:tower", 3, MUSEUM.levelMost()) + 5) / 10, RULES.growth.sum(v, "guns:tower", true));
        assertEquals(0, RULES.growth.sum(v, "guns:tower", false), "and the World War Hall not at home");
    }

    @Test
    void everyLevelAddsOnePercentToWhatItsTierBeginsWith() {
        List<Integer> bases = List.of(1, 6, 11);
        for (Content.BenefitDef b : DEF.benefits) {
            assertEquals(bases, b.bases.subList(0, DEF.tierOdds.size()), b.kind);
            for (int tier = 1; tier <= b.bases.size(); tier++) {
                for (int level = 1; level <= MUSEUM.levelMost(); level++) {
                    assertEquals(10 * (b.bases.get(tier - 1) + level - 1), MUSEUM.worth(b.kind, tier, level), b.kind);
                }
            }
        }
        assertEquals(10, MUSEUM.levelMost());
        assertEquals(200, MUSEUM.worth("hp:soldier", 3, 10), "twenty percent is the most that anybody can craft");
    }

    @Test
    void aLawMakesArtifactsWorthMore() {
        for (int i = 0; i < 5; i++) {
            crafted(v, "armor", HOME, 5, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all").wing = HOME;
        }
        int before = RULES.growth.sum(v, "guard:hp:all", false);
        Content.LawDef law = CONTENT.laws.laws.stream().filter(l -> l.gives.stream().anyMatch(t -> t.kind.equals("artifacts"))).findFirst().orElseThrow();
        v.laws.put(law.id, CONTENT.laws.most);
        int more = RULES.laws.sum(v, "artifacts");
        assertTrue(more > 0);
        assertEquals(before + 10 * more, RULES.growth.sum(v, "guard:hp:all", false), "a point for every benefit that is a percentage");
        Village.Find spartans = crafted(v, "armor", HOME, 1, "sends:mercenarycamp");
        assertEquals(MUSEUM.worthAt(spartans, 0, 1), MUSEUM.worthIn(v, spartans, 0, 1), "and nobody more comes");
    }

    /** Something that can be learned adds a point to all that Legendary artifacts give in the World War Hall, and to nothing else: not even to Mythical ones. */
    @Test
    void legendaryArtifactsInTheWarHallCanBecomeBetter() {
        Village.Find war = precious(v, any(Museum.LEGENDARY, WAR, 0), 3, false);
        Village.Find mythical = precious(v, ALL.stream().filter(d -> d.mythical && d.hall.equals(WAR)).findFirst().orElseThrow(), 3, true);
        Village.Find home = precious(v, any(Museum.LEGENDARY, HOME, 0), 3, false);
        Village.Find common = crafted(v, "weapon", WAR, 1, "damage:soldier");
        Content.SubjectDef lesson = GrowthTest.subject("warhall");
        v.learned.put(lesson.id, lesson.most);
        assertEquals(10, GrowthTest.worth(lesson, "warhall"));
        for (int level = 1; level <= MUSEUM.levelMost(); level++) {
            assertEquals(MUSEUM.worthAt(war, 0, level) + 10, MUSEUM.worthIn(v, war, 0, level));
            assertEquals(MUSEUM.worthAt(mythical, 0, level), MUSEUM.worthIn(v, mythical, 0, level));
            assertEquals(MUSEUM.worthAt(home, 0, level), MUSEUM.worthIn(v, home, 0, level));
            assertEquals(MUSEUM.worthAt(common, 0, level), MUSEUM.worthIn(v, common, 0, level));
        }
    }

    /** Coalitions fight in World Wars, where the Main Hall does nothing. An artifact that has such a benefit from before keeps it. */
    @Test
    void theMainHallKnowsNothingOfCoalitions() {
        for (TypeDef t : DEF.types) {
            assertTrue(t.homePool.stream().noneMatch(kind -> kind.endsWith(":coalition")), t.id);
        }
        for (FindDef d : ALL) {
            assertTrue(d.home == null || d.home.stream().noneMatch(kind -> kind.endsWith(":coalition")), d.id);
        }
        assertTrue(DEF.types.stream().anyMatch(t -> t.warPool.contains("damage:coalition")));
        Village.Find old = crafted(v, "weapon", HOME, 1, "damage:coalition");
        assertTrue(MUSEUM.worthIn(v, old, 0, 1) > 0);
    }

    @Test
    void someNeedFewerBlueprints() {
        Village.Find f = crafted(v, "armor", HOME, 1, "strength:tower");
        Content.SubjectDef lesson = GrowthTest.subject("museum:blueprints");
        List<Long> sums = new java.util.ArrayList<>();
        for (int learned = 0; learned <= lesson.most; learned++) {
            v.learned.put(lesson.id, learned);
            long all = 0;
            for (int level = 1; level < MUSEUM.levelMost(); level++) {
                f.levels.set(0, level);
                all += MUSEUM.levelPrice(v, f, 0).get("blueprints");
            }
            sums.add(all);
        }
        assertEquals(List.of(10_440L, 9_918L, 9_396L), List.of(sums.get(0), sums.stream().filter(n -> n < 10_440).findFirst().orElseThrow(), sums.get(lesson.most)));
    }

    @Test
    void aMythicalOneIsStrongerAndHasOneBenefitMore() {
        for (FindDef d : ALL.stream().filter(d -> d.type.equals(Museum.LEGENDARY)).toList()) {
            List<String> gives = d.hall.equals(WAR) ? d.war : d.home;
            assertEquals(d.mythical ? 6 : 5, gives.size(), d.id);
            Village.Find legendary = precious(v, d, 5, false);
            assertEquals(Museum.LEGENDARY, MUSEUM.typeOf(legendary));
            for (int i = 0; i < 5; i++) {
                assertEquals(gives.get(i), MUSEUM.benefit(legendary, i));
                assertEquals(DEF.tierOdds.size() + 1, MUSEUM.tier(legendary, i));
            }
            if (d.mythical) {
                Village.Find mythical = precious(v, d, 6, true);
                assertEquals(Museum.MYTHICAL, MUSEUM.typeOf(mythical));
                assertEquals(gives.get(5), MUSEUM.benefit(mythical, 5));
                assertTrue(MUSEUM.worthAt(mythical, 0, 1) >= MUSEUM.worthAt(legendary, 0, 1), "a few are counted, and one is one");
                assertTrue(MUSEUM.worthAt(mythical, 1, 1) > MUSEUM.worthAt(legendary, 1, 1));
            }
        }
    }

    @Test
    void theShowcaseGivesOneChosenBenefitOnce() {
        museum(DEF.showcaseAt.get(0) - 1);
        FindDef d = ALL.stream().filter(x -> x.mythical && x.hall.equals(HOME) && new HashSet<>(x.home).size() == 6).findFirst().orElseThrow();
        Village.Find a = precious(v, d, 3, false);
        assertEquals("CAPACITY", run("display", Museum.SHOWCASE, a.id, 0, T0), "it opens later");
        museum(CONTENT.building(Museum.HOUSE).levels.size());
        ok(run("display", Museum.SHOWCASE, a.id, 0, T0));
        assertEquals(MUSEUM.worthAt(a, 0, 1), MUSEUM.given(v, a, d.home.get(0)));
        assertEquals(0, MUSEUM.given(v, a, d.home.get(1)));
        ok(run("pick", "", a.id, 1, T0));
        assertEquals(0, MUSEUM.given(v, a, d.home.get(0)));
        assertEquals(MUSEUM.worthAt(a, 1, 1), MUSEUM.given(v, a, d.home.get(1)));
        assertEquals("BAD_REQUEST", run("pick", "", a.id, 3, T0), "the fourth star is not open");
        assertEquals("BAD_REQUEST", run("pick", "", a.id, -1, T0));

        Village.Find twin = precious(v, d, 1, false);
        assertEquals("TWICE", run("display", Museum.SHOWCASE, twin.id, 0, T0));
        Village.Find mythical = precious(v, d, 1, true);
        ok(run("display", Museum.SHOWCASE, mythical.id, 0, T0)); // the stronger version is another artifact
        ok(run("display", HOME, twin.id, 0, T0));
        assertEquals(0, MUSEUM.given(v, a, d.home.get(1)), "the same one stands in an exhibit");
        assertEquals(0, MUSEUM.given(v, mythical, d.home.get(0)));
        assertTrue(MUSEUM.given(v, twin, d.home.get(0)) > 0);
        ok(run("display", "", twin.id, 0, T0));
        assertTrue(MUSEUM.given(v, a, d.home.get(1)) > 0);

        int places = MUSEUM.places(MUSEUM.level(v));
        assertEquals(DEF.showcaseAt.size(), places);
        List<FindDef> others = ALL.stream().filter(x -> x.type.equals(Museum.LEGENDARY) && x.hall.equals(HOME) && !x.id.equals(d.id)).toList();
        for (int i = 2; i < places; i++) {
            ok(run("display", Museum.SHOWCASE, precious(v, others.get(i), 1, false).id, 0, T0));
        }
        assertEquals("CAPACITY", run("display", Museum.SHOWCASE, precious(v, others.get(places), 1, false).id, 0, T0));
        ok(run("display", Museum.SHOWCASE, precious(v, any(Museum.LEGENDARY, WAR, 0), 1, false).id, 0, T0)); // each hall has its own
    }

    @Test
    void twoOfTheSameMythicalArtifactAreNotShownTogether() {
        FindDef d = ALL.stream().filter(x -> x.mythical && x.hall.equals(HOME)).findFirst().orElseThrow();
        ok(run("display", HOME, precious(v, d, 1, true).id, 0, T0));
        assertEquals("TWICE", run("display", HOME, precious(v, d, 1, true).id, 0, T0));
        ok(run("display", HOME, precious(v, d, 1, false).id, 0, T0));
    }

    @Test
    void onWarDayNothingThatCountsInTheWarChanges() {
        Village.Find f = crafted(v, "armor", WAR, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        f.levels.replaceAll(l -> 1);
        ok(run("display", WAR, f.id, 0, T0));
        v.warDay = T0 + 5 * HOUR;
        assertTrue(MUSEUM.locked(v, f, T0));
        for (String type : List.of("unlock", "levelUp", "reroll")) {
            assertEquals("WAR_DAY", run(type, "", f.id, 0, T0), type);
        }
        assertEquals("WAR_DAY", run("display", "", f.id, 0, T0));
        assertEquals("WAR_DAY", run("display", WAR, crafted(v, "weapon", WAR, 2, "guns:tower").id, 0, T0));
        ok(run("levelUp", "", crafted2().id, 0, T0)); // what is not on display can be worked on
        ok(run("display", HOME, crafted(v, "armor", HOME, 2, "strength:tower").id, 0, T0));
        ok(run("display", "", f.id, 0, T0 + 5 * HOUR));
    }

    private Village.Find crafted2() {
        Village.Find f = crafted(v, "armor", WAR, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        f.levels.replaceAll(l -> 1);
        return f;
    }

    // ------------------------------------------------------------------ loadouts

    private List<Integer> shown(String wing) {
        return v.finds.stream().filter(f -> f.house.equals(Museum.HOUSE) && f.wing.equals(wing)).map(f -> f.id).sorted().toList();
    }

    /** Given were five loadouts for each hall, and that both halls have their own. */
    @Test
    void eachHallKeepsFiveLoadouts() {
        assertEquals(5, DEF.loadouts);
        Village.Find a = crafted(v, "armor", HOME, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        Village.Find b = crafted(v, "weapon", HOME, 2, "guns:tower", "guns:tower", "guns:tower", "guns:tower", "guns:tower");
        Village.Find c = precious(v, any("legendary", HOME, 0), 1, false);
        Village.Find w = crafted(v, "armor", WAR, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        ok(run("display", HOME, a.id, 0, T0));
        ok(run("display", Museum.SHOWCASE, c.id, 0, T0));
        ok(run("display", WAR, w.id, 0, T0));
        int strength = RULES.growth.sum(v, "strength:tower", false);
        long displayed = v.stats.get("displayed");
        assertEquals(3, displayed);
        assertEquals("ALREADY_DONE", run("arrange", HOME, 0, 0, T0), "the first one is on display from the beginning");
        ok(run("arrange", HOME, 0, 3, T0));
        assertEquals(3, MUSEUM.arranged(v, HOME));
        assertEquals(0, MUSEUM.arranged(v, WAR));
        assertEquals(List.of(List.of(a.id), List.of(c.id)), List.of(shown(HOME), shown(Museum.SHOWCASE)), "a new one begins with what is there");
        ok(run("display", "", a.id, 0, T0));
        ok(run("display", "", c.id, 0, T0));
        ok(run("display", HOME, b.id, 0, T0));
        assertTrue(RULES.growth.sum(v, "strength:tower", false) < strength);
        ok(run("arrange", HOME, 0, 0, T0));
        assertEquals(List.of(List.of(a.id), List.of(c.id), List.of(w.id)), List.of(shown(HOME), shown(Museum.SHOWCASE), shown(WAR)));
        assertEquals(strength, RULES.growth.sum(v, "strength:tower", false));
        ok(run("arrange", HOME, 0, 3, T0));
        assertEquals(List.of(List.of(b.id), List.of(), List.of(w.id)), List.of(shown(HOME), shown(Museum.SHOWCASE), shown(WAR)));
        assertEquals(displayed + 1, v.stats.get("displayed"), "only what a player puts there by hand counts");
        ok(run("arrange", WAR, 0, 4, T0));
        assertEquals(4, MUSEUM.arranged(v, WAR));
        for (int x : new int[] {-1, 5, Integer.MAX_VALUE}) {
            assertEquals("BAD_REQUEST", run("arrange", HOME, 0, x, T0));
        }
        assertEquals("BAD_REQUEST", run("arrange", Museum.SHOWCASE, 0, 1, T0));
        assertEquals("BAD_REQUEST", run("arrange", "", 0, 1, T0));
    }

    /** What is gone, or has a star worked on, leaves its place empty. A Museum that has become smaller takes as many as it can. */
    @Test
    void aLoadoutTakesWhatIsLeftOfIt() {
        Village.Find a = crafted(v, "armor", HOME, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        Village.Find b = crafted(v, "weapon", HOME, 2, "guns:tower", "guns:tower", "guns:tower", "guns:tower", "guns:tower");
        Village.Find c = crafted(v, "armor", HOME, 2, "guard:hp:all", "guard:hp:all", "guns:tower", "guard:hp:all", "guard:hp:all");
        List.of(a, b, c).forEach(f -> ok(run("display", HOME, f.id, 0, T0)));
        ok(run("arrange", HOME, 0, 1, T0));
        List.of(a, b, c).forEach(f -> ok(run("display", "", f.id, 0, T0)));
        v.resources.put("supplies", 100_000L);
        v.resources.put("researchers", 100_000L);
        v.resources.put("benefactors", 100_000L);
        ok(run("unlock", "", a.id, 0, T0));
        ok(run("sell", "", b.id, 0, T0));
        ok(run("arrange", HOME, 0, 0, T0));
        assertEquals(List.of(c.id), shown(HOME));
        assertEquals("", a.wing);
        ok(run("arrange", HOME, 0, 1, T0));
        ok(run("display", HOME, c.id, 0, T0));
        ok(run("display", HOME, crafted(v, "armor", HOME, 1, "guns:tower", "guns:tower", "guns:tower", "guns:tower", "guns:tower").id, 0, T0));
        ok(run("arrange", HOME, 0, 2, T0));
        v.finds.forEach(f -> f.wing = "");
        museum(1);
        ok(run("arrange", HOME, 0, 1, T0));
        assertEquals(MUSEUM.exhibits(DEF.types.stream().filter(t -> t.id.equals("armor")).findFirst().orElseThrow(), HOME, 1) + MUSEUM.extra(v), shown(HOME).size());
    }

    @Test
    void onWarDayTheLoadoutOfTheWarHallStays() {
        v.warDay = T0 + 5 * HOUR;
        assertEquals("WAR_DAY", run("arrange", WAR, 0, 1, T0));
        ok(run("arrange", HOME, 0, 1, T0));
        ok(run("arrange", WAR, 0, 1, T0 + 5 * HOUR));
        v.buildings.removeIf(b -> b.type.equals(Museum.HOUSE));
        assertEquals("FACILITY_REQUIRED", run("arrange", HOME, 0, 2, T0));
    }

    // ------------------------------------------------------------------ what they do in a battle

    private BattleRecord battle(Village attacker, Village defender, boolean war) {
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(defender, war));
        edge.war = war;
        return new RecordBuilder(CONTENT, RULES).build(attacker, RecordBuilder.layoutOf(defender), "", Map.of(), 5, edge);
    }

    private static BattleRecord.UnitStat unit(BattleRecord r, String type) {
        return r.unitStats.stream().filter(u -> u.type.equals(type)).findFirst().orElseThrow();
    }

    private static BattleRecord.StructureStat house(BattleRecord r, String type) {
        return r.structures.stream().filter(s -> s.type.equals(type)).findFirst().orElseThrow();
    }

    private static int percent(int value, int percent) {
        return (int) VillageRules.portion(value, percent);
    }

    @Test
    void theyMakeOneUnitStrongerAndTheOtherSideWeaker() {
        Village attacker = developed(11);
        attacker.stock.put("soldier", 10);
        attacker.stock.put("heavytank", 2);
        Village defender = developed(11);
        stand(defender, "snipertower");
        stand(defender, "tower");
        stand(defender, "garrison");
        BattleRecord plain = battle(attacker, defender, false);

        Village.Find weapon = crafted(attacker, "weapon", HOME, 5, "damage:soldier", "foe:guard:hp", "foe:strength:tower", "foe:guns:snipertower", "foe:strength:snipertower");
        weapon.wing = HOME;
        Village.Find armor = crafted(attacker, "armor", HOME, 1, "hp:soldier");
        armor.wing = HOME;
        BattleRecord r = battle(attacker, defender, false);
        assertEquals(percent(unit(plain, "soldier").damage, 100 + RULES.growth.sum(attacker, "damage:soldier", false)), unit(r, "soldier").damage);
        assertEquals(percent(unit(plain, "soldier").hp, 100 + RULES.growth.sum(attacker, "hp:soldier", false)), unit(r, "soldier").hp);
        assertEquals(unit(plain, "heavytank").damage, unit(r, "heavytank").damage);
        int tower = RULES.growth.sum(attacker, "foe:strength:tower", false);
        int sniper = RULES.growth.sum(attacker, "foe:strength:snipertower", false);
        int guns = RULES.growth.sum(attacker, "foe:guns:snipertower", false);
        assertTrue(tower > 0 && guns > 0 && sniper > 0);
        assertEquals(percent(house(plain, "tower").hp, 100 - tower), house(r, "tower").hp);
        assertEquals(house(plain, "tower").damage, house(r, "tower").damage);
        assertEquals(percent(house(plain, "snipertower").hp, 100 - sniper), house(r, "snipertower").hp);
        assertEquals(percent(house(plain, "snipertower").damage, 100 - guns), house(r, "snipertower").damage);
        assertEquals(house(plain, "garrison").hp, house(r, "garrison").hp);
        int guard = house(r, "garrison").guards.get(0).stat;
        assertEquals(percent(plain.unitStats.get(house(plain, "garrison").guards.get(0).stat).hp, 100 - RULES.growth.sum(attacker, "foe:guard:hp", false)), r.unitStats.get(guard).hp);
        assertEquals(house(plain, "tower").hp, house(battle(attacker, defender, true), "tower").hp, "the Main Hall does nothing in a World War");

        Village.Find shield = crafted(defender, "armor", HOME, 5, "foe:hp:barracks", "foe:damage:barracks", "strength:tower", "foe:damage:soldier", "strength:tower");
        shield.wing = HOME;
        BattleRecord s = battle(attacker, defender, false);
        int hp = RULES.growth.sum(attacker, "hp:soldier", false) - RULES.growth.sum(defender, "foe:hp:barracks", false);
        int damage = RULES.growth.sum(attacker, "damage:soldier", false) - RULES.growth.sum(defender, "foe:damage:barracks", false) - RULES.growth.sum(defender, "foe:damage:soldier", false);
        assertEquals(percent(unit(plain, "soldier").hp, 100 + hp), unit(s, "soldier").hp, "what both sides do is one sum");
        assertEquals(percent(unit(plain, "soldier").damage, 100 + damage), unit(s, "soldier").damage);
        assertEquals(unit(r, "heavytank").hp, unit(s, "heavytank").hp);
        assertTrue(house(s, "tower").hp > house(r, "tower").hp);
        assertEquals(house(r, "snipertower").hp, house(s, "snipertower").hp);
    }

    @Test
    void generalsOnBothSidesAreTouched() {
        Village attacker = developed(11);
        Village defender = developed(11);
        for (Village who : List.of(attacker, defender)) {
            Village.General g = new Village.General();
            g.trained = true;
            g.level = 5;
            who.generals.put("alexander", g);
        }
        attacker.leader = "alexander";
        BattleRecord plain = battle(attacker, defender, false);
        crafted(attacker, "weapon", HOME, 2, "hp:generals", "damage:generals").wing = HOME;
        BattleRecord r = battle(attacker, defender, false);
        assertEquals(percent(unit(plain, "alexander").hp, 100 + RULES.growth.sum(attacker, "hp:generals", false)), unit(r, "alexander").hp);
        assertEquals(percent(unit(plain, "alexander").damage, 100 + RULES.growth.sum(attacker, "damage:generals", false)), unit(r, "alexander").damage);
        crafted(defender, "armor", HOME, 2, "foe:hp:generals", "foe:damage:generals").wing = HOME;
        BattleRecord met = battle(attacker, defender, false);
        assertEquals(percent(unit(plain, "alexander").hp, 100 + RULES.growth.sum(attacker, "hp:generals", false) - RULES.growth.sum(defender, "foe:hp:generals", false)), unit(met, "alexander").hp);
        assertEquals(percent(unit(plain, "alexander").damage, 100 + RULES.growth.sum(attacker, "damage:generals", false) - RULES.growth.sum(defender, "foe:damage:generals", false)), unit(met, "alexander").damage);
    }

    @Test
    void nobodyIsWeakenedByMoreThanTheRulesAllow() {
        Village attacker = developed(11);
        Village defender = developed(11);
        stand(defender, "tower");
        BattleRecord plain = battle(attacker, defender, false);
        for (int i = 0; i < 30; i++) {
            crafted(attacker, "weapon", HOME, 5, "foe:strength:tower", "foe:strength:tower", "foe:guns:tower", "foe:guns:tower", "foe:guns:tower").wing = HOME;
        }
        defender.learned.put(GrowthTest.subject("strength:tower").id, 5);
        BattleRecord r = battle(attacker, defender, false);
        assertEquals(percent(house(plain, "tower").hp, 100 - Growth.MOST_OFF), house(r, "tower").hp, "so much of what it is without anything");
        assertTrue(house(r, "tower").damage > 0);
    }

    // ------------------------------------------------------------------ crafting

    @Test
    void chanceFollowsItsOdds() {
        int rounds = 3_000;
        int[] stars = new int[6];
        int[] tiers = new int[4];
        Map<String, Set<String>> kinds = Map.of(HOME, new HashSet<>(), WAR, new HashSet<>());
        Map<String, Set<String>> benefits = Map.of(HOME, new HashSet<>(), WAR, new HashSet<>());
        int war = 0;
        for (int i = 0; i < 2 * rounds; i++) {
            v.resources.put("fragments", 1_000L);
            ok(craft(DEF.many));
            assertEquals(1_000L - DEF.manyCost, v.amount("fragments"));
            assertEquals(DEF.many, v.finds.size());
            for (Village.Find f : v.finds) {
                FindDef d = CONTENT.find(f.kind);
                assertNotEquals(Museum.LEGENDARY, d.type);
                kinds.get(d.hall).add(f.kind);
                war += d.hall.equals(WAR) ? 1 : 0;
                stars[f.rank]++;
                assertEquals(List.of(1, 1, 1, 1, 1), f.levels);
                Map<String, Integer> each = new TreeMap<>();
                for (int at = 0; at < 5; at++) {
                    assertTrue(pool(MUSEUM.type(d.type), d.hall).contains(f.traits.get(at)));
                    assertTrue(each.merge(f.traits.get(at), 1, Integer::sum) <= 2, "the same benefit twice at most");
                    tiers[f.tiers.get(at)]++;
                }
                benefits.get(d.hall).addAll(f.traits);
            }
            v.finds.clear();
        }
        for (String hall : List.of(HOME, WAR)) {
            assertEquals(ALL.stream().filter(d -> d.hall.equals(hall) && !d.type.equals(Museum.LEGENDARY)).count(), kinds.get(hall).size(), "every one of them comes");
            Set<String> all = new HashSet<>();
            DEF.types.forEach(t -> all.addAll(pool(t, hall)));
            assertEquals(all, benefits.get(hall), "and every benefit");
        }
        double n = 2.0 * rounds * DEF.many;
        assertEquals(DEF.warOdds / 100.0, war / n, .02);
        for (int s = 1; s <= DEF.starOdds.size(); s++) {
            assertEquals(DEF.starOdds.get(s - 1) / 100.0, stars[s] / n, .01);
        }
        for (int tier = 1; tier <= 3; tier++) {
            assertEquals(DEF.tierOdds.get(tier - 1) / 100.0, tiers[tier] / (5 * n), .01);
        }
    }

    /** Fewer Mysterious Fragments are taken once a day for a single artifact, and once a day for five. */
    @Test
    void theFirstArtifactOfADayIsCheaper() {
        v.learned.put("tech-advancedreconstruction", 4);
        long day = 86_400_000L;
        for (int count : new int[] {1, DEF.many}) {
            long usual = count == 1 ? DEF.craft : DEF.manyCost;
            long less = count == 1 ? 10 : 50;
            for (long now : new long[] {T0, T0 + day}) {
                v.resources.put("fragments", 1_000L);
                assertEquals(usual - less, MUSEUM.craftPrice(v, count, now));
                assertEquals("OK", RULES.apply(v, act("craft", "fragments", 0, 0, 0, count), now));
                assertEquals(1_000 - usual + less, v.amount("fragments"));
                assertEquals(usual, MUSEUM.craftPrice(v, count, now));
                assertEquals("OK", RULES.apply(v, act("craft", "fragments", 0, 0, 0, count), now));
                assertEquals(1_000 - 2 * usual + less, v.amount("fragments"));
                v.finds.clear();
            }
        }
    }

    @Test
    void crownsPayForAnArtifactAsWell() {
        v.resources.put("fragments", 0L);
        v.resources.put("crowns", (long) DEF.craftCrowns + DEF.manyCrowns);
        assertEquals("NOT_ENOUGH", craft(1));
        ok(run("craft", Goods.CROWNS, 0, 0, T0));
        assertEquals(DEF.manyCrowns, v.amount("crowns"));
        ok(RULES.apply(v, act("craft", Goods.CROWNS, 0, 0, 0, DEF.many), T0));
        assertEquals(0, v.amount("crowns"));
        assertEquals(1 + DEF.many, v.finds.size());
        assertEquals("NOT_ENOUGH", run("craft", Goods.CROWNS, 0, 0, T0));

        v.resources.put("crowns", (long) DEF.fragmentsCrowns);
        ok(run("museumChest", Museum.FRAGMENTS, 0, 0, T0));
        assertEquals(DEF.fragments, v.amount("fragments"));
        assertEquals("NOT_ENOUGH", run("museumChest", Museum.FRAGMENTS, 0, 0, T0));
    }

    @Test
    void battlesBringFragmentsForTheirStars() {
        assertEquals(List.of(0L, 10L, 15L, 20L, 25L, 40L), java.util.stream.IntStream.rangeClosed(0, 5).mapToObj(s -> MUSEUM.won(s, 8, 8)).toList());
        assertEquals(70, MUSEUM.won(5, 8, 9), "a town of a higher age");
        assertEquals(70, MUSEUM.won(5, 8, 12));
        assertEquals(10, MUSEUM.won(5, 8, 7), "one age below");
        assertEquals(0, MUSEUM.won(5, 8, 6));
    }

    @Test
    void aBenefitIsOfUseInItsAge() {
        v = developed(7);
        assertTrue(MUSEUM.level(v) > 0);
        assertTrue(DEF.benefits.stream().anyMatch(b -> b.era > 7));
        for (int i = 0; i < 60; i++) {
            v.resources.put("fragments", 1_000L);
            ok(craft(5));
            v.finds.forEach(f -> f.traits.forEach(t -> assertTrue(CONTENT.benefit(t).era <= 7, t)));
            v.finds.clear();
        }
    }

    @Test
    void onlyTheServersLuckUncoversAnArtifact() {
        Village device = developed(18);
        device.luck = 0;
        ok(RULES.apply(device, act("craft", Museum.FRAGMENTS, 0, 0, 0, 1), T0));
        Village.Find covered = device.finds.get(0);
        assertEquals("", covered.kind);
        assertEquals(0, covered.rank);
        for (String type : List.of("display", "unlock", "levelUp", "reroll", "sell", "pick")) {
            assertEquals("BAD_REQUEST", RULES.apply(device, act(type, "", covered.id, 0, 0, 1), T0), type);
        }
        ok(craft(1));
        Village.Find real = v.finds.get(0);
        assertEquals(covered.id, real.id);
        assertTrue(real.rank >= 1);
        assertEquals(v.amount("fragments"), device.amount("fragments"));

        device.finds.set(0, copy(real));
        ok(RULES.apply(device, act("reroll", "", real.id, 2, 0, 1), T0));
        assertEquals("", device.finds.get(0).traits.get(2), "what comes instead is not known yet");
        assertEquals(0, MUSEUM.worthAt(device.finds.get(0), 2, 1));
        ok(run("reroll", "", real.id, 2, T0));
        assertFalse(real.traits.get(2).isEmpty());
    }

    private static Village.Find copy(Village.Find f) {
        Village.Find c = new Village.Find();
        c.id = f.id;
        c.house = f.house;
        c.kind = f.kind;
        c.rank = f.rank;
        c.traits.addAll(f.traits);
        c.tiers.addAll(f.tiers);
        c.levels.addAll(f.levels);
        return c;
    }

    @Test
    void theStorageHasAnEnd() {
        int room = MUSEUM.storage(v);
        while (MUSEUM.waiting(v) + DEF.many <= room) {
            v.resources.put("fragments", 1_000L);
            ok(craft(DEF.many));
        }
        v.resources.put("fragments", 90_000L);
        assertEquals("LIMIT_REACHED", craft(DEF.many));
        while (MUSEUM.waiting(v) < room) {
            ok(craft(1));
        }
        assertEquals("LIMIT_REACHED", craft(1));
        v.bag.put("a4-home", 1);
        assertEquals("LIMIT_REACHED", run("use", "a4-home", 0, 0, T0));
        assertEquals(1, v.bag.get("a4-home"), "it waits in the inventory");
        v.resources.put("crowns", (long) DEF.roomCrowns * DEF.roomMost + 1);
        for (int i = 1; i <= DEF.roomMost; i++) {
            ok(run("extend", "", 0, 0, T0));
            assertEquals(room + i * DEF.roomEach, MUSEUM.storage(v));
        }
        assertEquals("LIMIT_REACHED", run("extend", "", 0, 0, T0));
        assertEquals(1, v.amount("crowns"));
        ok(run("use", "a4-home", 0, 0, T0));
        assertEquals("BAD_REQUEST", craft(2));
        assertEquals("BAD_REQUEST", run("craft", "", 0, 0, T0));
        assertEquals("BAD_REQUEST", run("craft", HOME, 0, 0, T0), "nobody can choose the hall");
        v.resources.put("fragments", DEF.craft - 1L);
        assertEquals("NOT_ENOUGH", craft(1));
    }

    @Test
    void someWaitInTheInventoryUntilThereIsAMuseum() {
        for (Content.ItemDef i : CONTENT.items.stream().filter(i -> i.piece != null).toList()) {
            v = grown(18);
            v.luck = 5;
            v.bag.put(i.id, 1);
            assertEquals("FACILITY_REQUIRED", run("use", i.id, 0, 0, T0));
            stand(v, Museum.HOUSE);
            ok(run("use", i.id, 0, 0, T0));
            assertFalse(v.bag.containsKey(i.id));
            Village.Find f = v.finds.get(0);
            assertEquals(i.piece.rank, f.rank, i.id);
            assertEquals(i.piece.hall, MUSEUM.hallOf(f), i.id);
            assertEquals(i.piece.type.equals(Museum.MYTHICAL), f.mythical);
            assertEquals(!i.piece.type.isEmpty(), MUSEUM.precious(f), "only these bring Legendary ones");
            assertEquals(f.mythical ? 6 : 5, f.levels.size());
        }
    }

    // ------------------------------------------------------------------ stars, levels, other benefits

    @Test
    void aStarTakesTimeAndTheArtifactOffDisplay() {
        Village.Find f = crafted(v, "armor", HOME, 1, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        Village.Find g = crafted(v, "weapon", HOME, 5, "hp:soldier", "hp:soldier", "guns:tower", "guard:hp:all", "guard:hp:all");
        v.lessons.clear();
        ok(run("display", HOME, f.id, 0, T0));
        long now = T0;
        for (int star = 1; star < 5; star++) {
            Content.UnlockDef u = DEF.unlocks.get(star - 1);
            assertEquals(u, MUSEUM.next(f));
            u.cost.forEach((r, n) -> v.resources.put(r, n + 3));
            ok(run("unlock", "", f.id, 0, now));
            u.cost.keySet().forEach(r -> assertEquals(3, v.amount(r), r));
            assertEquals("", f.wing, "while it is worked on nobody can look at it");
            assertEquals("BUSY", run("display", HOME, f.id, 0, now));
            assertEquals("BUSY", run("sell", "", f.id, 0, now));
            assertEquals("BUSY", run("unlock", "", f.id, 0, now));
            now += u.seconds * 1000L - 1;
            RULES.settle(v, now);
            assertEquals(star, f.rank);
            RULES.settle(v, ++now);
            assertEquals(star + 1, f.rank);
            assertFalse(MUSEUM.unlocking(v, f));
            ok(run("display", HOME, f.id, 0, now));
        }
        assertEquals("MAX_LEVEL", run("unlock", "", f.id, 0, now));
        assertEquals("MAX_LEVEL", run("unlock", "", g.id, 0, now));
        assertEquals(4, v.stats.get("unlocked"));
        for (Content.UnlockDef u : DEF.unlocks) {
            assertTrue(u.cost.containsKey("supplies"));
        }
    }

    /** Every star costs what the research asks of the one before it. It has no price for a sixth one: that is asked for as much as the fifth. */
    @Test
    void whatTheStarsCost() {
        assertEquals(List.of("{supplies=400} 1 h", "{supplies=600} 12 h", "{researchers=175, supplies=800} 24 h", "{benefactors=200, supplies=1000} 72 h", "{benefactors=200, supplies=1000} 72 h"),
                DEF.unlocks.stream().map(u -> new TreeMap<>(u.cost) + " " + u.seconds / 3600 + " h").toList());
    }

    @Test
    void theSixthStarIsForMythicalOnes() {
        FindDef d = ALL.stream().filter(x -> x.mythical).findFirst().orElseThrow();
        assertNull(MUSEUM.next(precious(v, d, 5, false)));
        Village.Find m = precious(v, d, 5, true);
        assertEquals(DEF.unlocks.get(4), MUSEUM.next(m));
        m.rank = 6;
        assertNull(MUSEUM.next(m));
        assertEquals(5, DEF.unlocks.size());
    }

    @Test
    void workOnAStarCanBeHurriedOrGivenUp() {
        Village.Find f = crafted(v, "armor", HOME, 1, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        v.lessons.clear();
        DEF.unlocks.get(0).cost.forEach((r, n) -> v.resources.put(r, n));
        Map<String, Long> before = new TreeMap<>(v.resources);
        ok(run("unlock", "", f.id, 0, T0));
        ok(run("cancelLesson", Museum.HOUSE, 0, 0, T0 + 1));
        assertEquals(before, v.resources);
        assertEquals(1, f.rank);
        ok(run("unlock", "", f.id, 0, T0 + 1));
        assertTrue(RULES.haste.left(v, Museum.HOUSE, 0, T0 + 1) > 0);
        ok(run("finish", Museum.HOUSE, 0, 0, T0 + 1));
        assertEquals(2, f.rank);
        assertTrue(v.lessons.isEmpty());
    }

    @Test
    void levelsCostBlueprintsAndWhatTheTypeAsksFor() {
        for (TypeDef t : DEF.types) {
            String hall = t.homeAt.isEmpty() ? WAR : HOME;
            boolean mythical = t.id.equals(Museum.MYTHICAL);
            FindDef d = ALL.stream().filter(x -> x.hall.equals(hall) && (mythical ? x.mythical : x.type.equals(t.id))).findFirst().orElseThrow();
            Village.Find f = one(d, mythical);
            f.rank = 2;
            for (int level = 1; level < MUSEUM.levelMost(); level++) {
                Map<String, Long> price = MUSEUM.levelPrice(v, f, 1);
                String pays = d.pays.isEmpty() ? t.pays : d.pays;
                Content.PolishDef next = DEF.levels.get(level - 1);
                assertEquals(Map.of("blueprints", (long) next.blueprints, pays, pays.equals("oil") ? next.oil : next.plain), price, t.id);
                long learned = RULES.xp(v);
                price.forEach(v.resources::put);
                int worth = MUSEUM.worthAt(f, 1, f.levels.get(1));
                ok(MUSEUM.levelUp(v, act("levelUp", "", f.id, 1, 0, 1), T0)); // past the daily goals, which pay for it
                assertEquals(level + 1, f.levels.get(1));
                assertEquals(learned, RULES.xp(v), "it is no XP that the level asks for and none that it brings");
                assertEquals(1, f.levels.get(0));
                assertTrue(MUSEUM.worthAt(f, 1, f.levels.get(1)) >= worth);
                price.keySet().forEach(r -> assertEquals(0, v.amount(r), r));
            }
            assertEquals("MAX_LEVEL", run("levelUp", "", f.id, 1, T0));
            assertEquals("NOT_ENOUGH", run("levelUp", "", f.id, 0, T0));
            assertEquals("BAD_REQUEST", run("levelUp", "", f.id, 2, T0), "that star is not open");
            assertEquals("BAD_REQUEST", run("levelUp", "", f.id, -1, T0));
        }
        assertEquals(List.of(40, 400, 600, 800, 1000, 1400, 1800, 2000, 2400), DEF.levels.stream().map(l -> l.blueprints).toList());
        v = developed(5);
        FindDef war = any("equipment", WAR, 0);
        Village.Find f = precious(v, war, 1, false);
        assertEquals(Set.of("blueprints", "gold"), MUSEUM.levelPrice(v, f, 0).keySet(), "nobody pays with oil before there is any");
    }

    @Test
    void oneBenefitCanBeDrawnAgainAndKeepsItsLevel() {
        Village.Find f = crafted(v, "armor", HOME, 2, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        f.levels.set(3, 4);
        Set<String> came = new HashSet<>();
        int best = 0;
        for (int i = 0; i < 400; i++) {
            v.resources.put("crowns", (long) DEF.rerollCrowns);
            String kind = f.traits.get(3);
            int tier = f.tiers.get(3);
            ok(run("reroll", "", f.id, 3, T0));
            assertEquals(0, v.amount("crowns"));
            assertTrue(!f.traits.get(3).equals(kind) || f.tiers.get(3) != tier, "something changes every time");
            assertNotEquals("strength:tower", f.traits.get(3), "that is there twice already");
            assertEquals(4, f.levels.get(3));
            came.add(f.traits.get(3));
            best += f.tiers.get(3) == 3 ? 1 : 0;
        }
        assertTrue(came.size() > 30, "found only " + came);
        assertTrue(best > 60, "the best tier comes more often than when crafting: " + best);
        assertEquals(List.of("strength:tower", "strength:tower", "guns:tower", "guard:hp:all"), List.of(f.traits.get(0), f.traits.get(1), f.traits.get(2), f.traits.get(4)));
        for (int other : new int[] {0, 1, 2, 4}) {
            assertFalse(MUSEUM.rerolls(f, other));
            assertEquals("BAD_REQUEST", run("reroll", "", f.id, other, T0), "it is always the same one");
        }
        assertEquals("NOT_ENOUGH", run("reroll", "", f.id, 3, T0));
        v.resources.put("crowns", 1_000L);
        assertEquals("BAD_REQUEST", run("reroll", "", precious(v, any(Museum.LEGENDARY, HOME, 0), 3, false).id, 0, T0), "what a Legendary one gives never changes");
    }

    /** Blueprints that are missing can be had for Crowns, as food and gold can: 2.3 for each, and half a Crown counts as one. */
    @Test
    void missingBlueprintsCostCrowns() {
        for (long[] n : new long[][] {{1, 2}, {2, 5}, {3, 7}, {10, 23}, {15, 35}, {40, 92}, {2400, 5520}}) {
            assertEquals(n[1], RULES.haste.worth(v, Map.of("blueprints", n[0])), n[0] + " Blueprints");
        }
        Village.Find f = crafted(v, "armor", HOME, 1, "strength:tower");
        f.levels.set(0, 1);
        v.resources.put("blueprints", 25L);
        v.resources.put("gold", 50_000L);
        v.resources.put("crowns", 35L);
        assertEquals("NOT_ENOUGH", run("levelUp", "", f.id, 0, T0));
        Action a = act("levelUp", "", f.id, 0, 0, 1);
        a.crowns = true;
        a.agreed = 35;
        ok(RULES.apply(v, a, T0));
        assertEquals(2, f.levels.get(0));
        assertEquals(List.of(0L, 0L), List.of(v.amount("blueprints"), v.amount("crowns"))); // not the gold: this was a daily goal, which has brought some
    }

    @Test
    void whatIsSoldComesBackInParts() {
        long[][] fresh = {{25, 15}, {90, 40}, {300, 300}, {800, 800}, {2_000, 1_500}}; // Mysterious Fragments and Blueprints for one, two ... stars at the first level
        for (int stars = 1; stars <= 5; stars++) {
            Village.Find f = crafted(v, "armor", HOME, stars, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
            for (int i = 0; i < 5; i++) {
                f.levels.set(i, i < stars ? 1 : 7); // what is not open does not count
            }
            assertEquals(Map.of("fragments", fresh[stars - 1][0], "blueprints", fresh[stars - 1][1]), MUSEUM.price(v, f), stars + " stars");
        }
        v.finds.clear();
        Village.Find f = crafted(v, "armor", HOME, 3, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all");
        f.levels.set(1, 1);
        ok(run("display", HOME, f.id, 0, T0));
        assertEquals("BUSY", run("sell", "", f.id, 0, T0));
        ok(run("display", "", f.id, 0, T0));
        v.resources.put("fragments", 0L);
        v.resources.put("blueprints", 0L);
        ok(run("sell", "", f.id, 0, T0));
        assertEquals(2_100, v.amount("fragments"), "21 levels, 2.5 for each, 40 times as three stars say");
        assertEquals(2_100, v.amount("blueprints"), "5 for each, 20 times");
        assertTrue(v.finds.isEmpty());
        assertEquals("BAD_REQUEST", run("sell", "", f.id, 0, T0));
        assertTrue(fresh[0][0] < DEF.craft, "crafting to sell is no business");
    }

    /** Whoever sells one of these gets Museum Resources instead: some for the artifact, and more for what its benefits give and for the levels of those that are open. */
    @Test
    void aLegendaryOneBringsMuseumResources() {
        for (boolean mythical : new boolean[] {false, true}) {
            FindDef d = ALL.stream().filter(x -> x.type.equals(Museum.LEGENDARY) && x.hall.equals(HOME) && x.mythical).findFirst().orElseThrow();
            Village.Find l = precious(v, d, 2, mythical);
            l.levels.set(0, 4);
            l.levels.set(3, 6);
            double points = 0;
            for (int i = 0; i < l.levels.size(); i++) {
                points += MUSEUM.worthIn(v, l, i, l.levels.get(i)) / 10.0;
            }
            Map<String, Long> price = MUSEUM.price(v, l);
            Map<String, Long> says = Map.of("supplies", (long) (1200 + 4 * points + 15 * 2.25 * 5 + 1e-6), "researchers", (long) (70 + 0.3 * points + 1.9 * 5 + 1e-6), "benefactors", (long) (85 + 0.25 * points + 2.5 * 5 + 1e-6));
            assertEquals(says, price, d.id);
            says.keySet().forEach(r -> v.resources.put(r, 0L));
            ok(run("sell", "", l.id, 0, T0));
            says.forEach((r, n) -> assertEquals(n, v.amount(r), r));
            assertEquals("BAD_REQUEST", run("sell", "", l.id, 0, T0));
        }
    }

    /** What a lesson adds is cut off, not rounded: a small artifact brings no more for a few percent. */
    @Test
    void everyLevelOfPrivateCollectionsCounts() {
        List<Long> small = new java.util.ArrayList<>();
        List<Long> large = new java.util.ArrayList<>();
        for (int level = 1; level <= 5; level++) {
            v.learned.put("tech-privatecollections", level);
            for (int stars : new int[] {1, 3}) {
                Village.Find f = crafted(v, "armor", HOME, stars, "strength:tower", "strength:tower", "guns:tower");
                f.levels.replaceAll(l -> 1);
                long price = MUSEUM.price(v, f).get("blueprints");
                long before = v.amount("blueprints");
                ok(run("sell", "", f.id, 0, T0));
                assertEquals(before + price, v.amount("blueprints"), "what the window has said");
                (stars == 1 ? small : large).add(price);
            }
        }
        assertEquals(List.of(300L, 315L, 315L, 330L, 360L), large, "nothing for the first and the third level: these are about Mysterious Fragments");
        assertEquals(List.of(15L, 15L, 15L, 16L, 18L), small);
    }

    // ------------------------------------------------------------------ Museum Resources

    /** Whoever crafts only to sell again loses by it, even with everything learned that makes crafting cheaper and selling dearer. */
    @Test
    void craftingOnlyToSellDoesNotPay() {
        CONTENT.growth.subjects.forEach(s -> v.learned.put(s.id, s.most));
        List<Integer> odds = MUSEUM.starOdds(v);
        assertEquals(100, odds.stream().mapToInt(Integer::intValue).sum());
        long back = 0;
        for (int stars = 1; stars <= odds.size(); stars++) {
            back += odds.get(stars - 1) * MUSEUM.price(v, crafted(v, "armor", HOME, stars)).get("fragments");
        }
        long one = MUSEUM.craftPrice(v, 1, T0);
        assertTrue(one < DEF.craft && odds.get(0) < 90, "something is learned");
        assertTrue(back < 100 * one, "a hundred artifacts bring " + back + " Mysterious Fragments, each costs " + one);

        Village.Find f = crafted(v, "armor", HOME, 1, "strength:tower");
        f.levels.set(0, 1);
        long bare = MUSEUM.price(v, f).get("blueprints");
        long spent = 0;
        for (int level = 1; level < MUSEUM.levelMost(); level++) {
            f.levels.set(0, level);
            spent += MUSEUM.levelPrice(v, f, 0).get("blueprints");
        }
        f.levels.set(0, MUSEUM.levelMost());
        assertTrue(MUSEUM.price(v, f).get("blueprints") - bare < spent, "levels cost more Blueprints than they bring back");
    }

    @Test
    void theHermitageSendsAChestFromTimeToTime() {
        assertEquals("FACILITY_REQUIRED", run("museumChest", Museum.HERMITAGE, 0, 0, T0));
        stand(v, Museum.HERMITAGE);
        assertTrue(MUSEUM.waits(v, T0));
        v.resources.put("fragments", 0L);
        ok(run("museumChest", Museum.HERMITAGE, 0, 0, T0));
        assertFalse(v.cargo.isEmpty(), "what was in it is shown");
        assertFalse(MUSEUM.waits(v, T0) && v.amount("fragments") < DEF.craft);
        assertEquals("NOT_DONE", run("museumChest", Museum.HERMITAGE, 0, 0, T0 + DEF.chestHours * HOUR - 1));
        ok(run("museumChest", Museum.HERMITAGE, 0, 0, T0 + DEF.chestHours * HOUR));
        assertEquals("BAD_REQUEST", run("museumChest", "", 0, 0, T0));
    }

    @Test
    void aChestCanBeBoughtForCrowns() {
        Set<String> came = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            v.resources.put("crowns", (long) DEF.chestCrowns);
            Map<String, Long> before = new TreeMap<>(v.resources);
            ok(run("museumChest", "crowns", 0, 0, T0));
            assertEquals(0, v.amount("crowns"));
            for (Map.Entry<String, Long> e : v.resources.entrySet()) {
                if (e.getValue() > before.getOrDefault(e.getKey(), 0L)) {
                    came.add(e.getKey());
                }
            }
        }
        assertEquals("NOT_ENOUGH", run("museumChest", "crowns", 0, 0, T0));
        assertEquals(Set.of("supplies", "researchers", "benefactors", "blueprints", "fragments"), came);
    }

    @Test
    void withoutAMuseumThereIsNothingToDo() {
        v = grown(12);
        v.resources.put("fragments", 5_000L);
        for (String type : List.of("extend", "museumChest")) {
            assertEquals("FACILITY_REQUIRED", run(type, "crowns", 0, 0, T0), type);
        }
        assertEquals("FACILITY_REQUIRED", craft(1));
        assertFalse(MUSEUM.waits(v, T0));
        assertEquals(0, MUSEUM.storage(v));
    }
}
