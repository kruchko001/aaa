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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.QuestDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The quests of the ages. Given were their names, their order and who tells about them: 158 main quests and 330 side quests in 17 ages. */
class AgendaTest {
    static final Agenda AGENDA = RULES.agenda;

    static String claim(Village v, String id) {
        return RULES.apply(v, act("claim", id, 0, 0, 0, 1), T0);
    }

    static String claimSides(Village v, int era) {
        return RULES.apply(v, act("claimSides", "", 0, era, 0, 1), T0);
    }

    /** A town of this age whose stores are empty: rewards need room. */
    static Village hungry(int era) {
        Village v = grown(era);
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 0L));
        return v;
    }

    /** Who follows the first steps of the game can always take the gifts at once: the first stores are small. */
    @Test
    void theFirstGiftsFindRoom() {
        TreeMap<String, Long> has = new TreeMap<>(CONTENT.start.resources);
        TreeMap<String, Long> room = new TreeMap<>(CONTENT.building("towncenter").at(1).stores);
        for (QuestDef g : CONTENT.quests) {
            if (!g.guide) {
                continue;
            }
            if (g.stat.startsWith("built:")) {
                Content.BuildingLevel b = CONTENT.building(g.stat.substring(6)).at(1);
                b.cost.forEach((r, n) -> has.merge(r, -n, Long::sum));
                b.stores.forEach((r, n) -> room.merge(r, n, Long::sum));
            } else if (g.stat.equals("land")) {
                CONTENT.rules.landCost.get(0).forEach((r, n) -> has.merge(r, -n, Long::sum));
            } else if (g.stat.equals("trained")) {
                CONTENT.unit("soldier").at(1).cost.forEach((r, n) -> has.merge(r, -n * g.target, Long::sum));
            } else if (g.stat.equals("campaignStars")) {
                CONTENT.missions.get(0).loot.forEach((r, n) -> has.merge(r, n, Long::sum));
            } else if (g.stat.startsWith("level:")) {
                CONTENT.building("towncenter").at(2).cost.forEach((r, n) -> has.merge(r, -n, Long::sum));
            }
            g.reward.forEach((r, n) -> has.merge(r, n, Long::sum));
            for (String r : List.of("food", "gold")) {
                assertTrue(has.get(r) >= 0, g.id + " can be paid: " + has);
                assertTrue(has.get(r) + 100 <= room.get(r), g.id + " finds room, also beside a little harvest: " + has + " of " + room);
            }
        }
    }

    /** A building that is there whether there is room for it or not: here only its number and level count. */
    static void put(Village v, String type, int level) {
        Village.Building b = new Village.Building();
        b.id = v.nextId++;
        b.type = type;
        b.level = level;
        v.buildings.add(b);
    }

    /** Brings a town to where this quest wants it, and nothing beyond that. */
    static void reach(Village v, QuestDef g) {
        switch (g.stat) {
            case "campaignStars" -> CONTENT.missions.forEach(m -> v.missionStars.put(m.id, CONTENT.rules.mostStars()));
            case "attacked" -> v.missionStars.putIfAbsent(g.about, 0);
            case "stars" -> v.missionStars.merge(g.about, g.target, Math::max);
            case "room" -> v.stock.merge("soldier", g.target, Math::max);
            case "hunt" -> v.count("hunted:" + g.about, g.target);
            case "gather" -> v.count("gathered:" + g.about, g.target);
            case "have", "level" -> {
                for (long n = AGENDA.target(g) > g.target ? 0 : AGENDA.progress(v, g); n < g.target; n++) {
                    put(v, g.about, Math.max(1, g.level));
                }
            }
            case "wonders" -> CONTENT.buildings.stream().filter(b -> b.group > 0).skip(AGENDA.progress(v, g)).limit(g.target - AGENDA.progress(v, g)).forEach(b -> put(v, b.id, 1));
            case "troop" -> v.unitLevels.put(g.about, g.level);
            case "army" -> v.stock.put(g.about, g.target);
            case "tech" -> v.learned.put(g.about, g.level);
            case "skills" -> CONTENT.growth.subjects.stream().filter(s -> s.school.equals(Laws.UNIVERSITY) && !RULES.growth.strikes(s.id)).forEach(s -> v.learned.put(s.id, s.most));
            case "commander" -> v.commanders.put("ripley", g.level);
            case "general" -> {
                Village.General c = new Village.General();
                c.trained = true;
                c.level = g.level;
                v.generals.put("joanofarc", c);
            }
            case "directives" -> {
                v.directives.clear();
                CONTENT.drones.directives.stream().limit(g.target).forEach(d -> v.directives.add(d.id));
            }
            default -> v.stats.put(g.stat, (long) g.target);
        }
    }

    /** Whoever does one after the other can claim each of them once, and gets what was promised. */
    @Test
    void everyQuestIsDoneOnce() {
        Village v = developed(18);
        for (Content.BuildingDef b : CONTENT.buildings) {
            if (!b.levels.get(0).stores.isEmpty() && !b.category.equals("core")) {
                stand(v, b.id);
            }
        }
        RULES.settle(v, T0);
        RULES.daily.goals(18).forEach(g -> v.goalsPaid.add(g.id)); // the goals of the day would pay for the same deeds
        for (QuestDef g : CONTENT.quests) {
            CONTENT.resources.forEach(r -> v.resources.put(r.id, 0L));
            v.resources.put("blueprints", 0L);
            reach(v, g);
            assertTrue(AGENDA.reached(v, g), g.id + " " + g.name + ": " + AGENDA.progress(v, g) + " of " + AGENDA.target(g));
            Map<String, Long> amounts = new TreeMap<>(v.resources);
            Map<String, Integer> bag = new TreeMap<>(v.bag);
            assertEquals("OK", claim(v, g.id), g.id);
            g.reward.forEach((id, n) -> assertEquals(amounts.getOrDefault(id, 0L) + n, v.amount(id), g.id + " " + id));
            g.items.forEach((id, n) -> assertEquals(bag.getOrDefault(id, 0) + n, v.bag.get(id), g.id + " " + id));
            assertFalse(g.reward.isEmpty() && g.items.isEmpty(), g.id);
            assertEquals("ALREADY_DONE", claim(v, g.id), g.id);
        }
        assertEquals(0, AGENDA.waiting(v, 0));
        for (int era = 1; era <= 18; era++) {
            assertEquals(AGENDA.all(era, true), AGENDA.done(v, era, true));
            assertEquals(AGENDA.all(era, false), AGENDA.done(v, era, false));
        }
        assertEquals("BAD_REQUEST", claim(v, "nothing"));
    }

    @Test
    void everyAgeHasItsStory() {
        List<QuestDef> told = CONTENT.quests.stream().filter(g -> Character.isDigit(g.id.charAt(0))).toList();
        assertEquals(158, told.stream().filter(g -> g.main).count());
        assertEquals(330, told.stream().filter(g -> !g.main).count());
        assertEquals(17, CONTENT.chapters.size());
        for (int era = 1; era <= 18; era++) {
            Content.ChapterDef c = CONTENT.chapter(era);
            assertEquals(era >= 2, c != null, "age " + era);
            if (c == null) {
                continue;
            }
            assertTrue(CONTENT.growth.finds.stream().anyMatch(f -> f.id.equals(c.councilor)), c.councilor);
            List<QuestDef> main = new ArrayList<>(told);
            int age = era;
            main.removeIf(g -> !g.main || g.era != age);
            assertTrue(main.stream().noneMatch(g -> g.says.isEmpty()), "every main quest is told about");
            assertEquals(era == 2 ? Map.of() : Map.of("age-" + era, 1), main.get(main.size() - 1).items, "the last one brings the chest of the age, but there is none for the second");
        }
    }

    /** The quests of the second age ask for single things: who has been where, what was hunted, how large the army is. */
    @Test
    void theSecondAgeLooksClosely() {
        Village v = hungry(2);
        v.missionStars.clear();
        QuestDef there = CONTENT.quest("2m1");
        Content.MissionDef assyria = CONTENT.mission(there.about);
        assertEquals(0, AGENDA.progress(v, there));
        RULES.missionDone(v, assyria, 0, Map.of());
        assertEquals(1, AGENDA.progress(v, there), "whoever lost has been there as well");
        CONTENT.missions.stream().filter(m -> m.requires.equals(List.of(assyria.id))).forEach(m -> assertFalse(RULES.missionOpen(v, m), "but nothing is won"));
        QuestDef stars = CONTENT.quest("2m5");
        RULES.missionDone(v, CONTENT.mission(stars.about), 4, Map.of());
        RULES.missionDone(v, CONTENT.mission(stars.about), 2, Map.of());
        assertEquals(4, AGENDA.progress(v, stars), "the best attack counts");
        v.stock.clear();
        v.stock.put("soldier", 7);
        v.stock.put("cavalry", 2);
        assertEquals(7 + 2 * RULES.spaceOf(v, "cavalry"), AGENDA.progress(v, CONTENT.quest("2m4")));
        v.count("hunted", 3);
        v.count("hunted:deer", 2);
        assertEquals(List.of(2L, 0L), List.of(AGENDA.progress(v, CONTENT.quest("2s5")), AGENDA.progress(v, CONTENT.quest("2s7"))));
    }

    /** Each main quest waits for the one before it, even if what it asks for is there already. */
    @Test
    void mainQuestsComeOneAfterTheOther() {
        Village v = hungry(4);
        List<QuestDef> main = CONTENT.quests.stream().filter(g -> g.era == 4 && g.id.startsWith("4m")).toList();
        main.forEach(g -> reach(v, g));
        assertTrue(AGENDA.open(v, main.get(0)));
        assertFalse(AGENDA.open(v, main.get(1)));
        assertEquals("NOT_DONE", claim(v, main.get(1).id));
        int waits = AGENDA.waiting(v, 4);
        assertEquals("OK", claim(v, main.get(0).id));
        assertTrue(AGENDA.reached(v, main.get(1)), "it was done before anybody looked");
        assertEquals(waits, AGENDA.waiting(v, 4), "one is claimed, and the next one waits");
        assertEquals("OK", claim(v, main.get(1).id));
    }

    @Test
    void aLaterAgeKeepsItsQuestsToItself() {
        Village v = hungry(6);
        stand(v, "mill");
        stand(v, "market");
        QuestDef g = CONTENT.quest("7m1");
        reach(v, g);
        assertEquals("NOT_DONE", claim(v, g.id));
        v.buildings.get(0).level = 7;
        assertEquals("OK", claim(v, g.id));
        QuestDef old = CONTENT.quest("3m1");
        reach(v, old);
        assertEquals("OK", claim(v, old.id), "those of earlier ages stay open");
    }

    /** One tap takes all side quests of an age that are done, those as well that the first ones open. */
    @Test
    void sideQuestsAreClaimedTogether() {
        Village v = hungry(6);
        CONTENT.quests.stream().filter(g -> g.era == 5 && AGENDA.progress(v, g) >= AGENDA.target(g)).forEach(g -> v.claimed.add(g.id)); // the age of its Town Center speaks for itself
        assertEquals("NOT_DONE", claimSides(v, 5));
        v.claimed.clear();
        List<QuestDef> sides = CONTENT.quests.stream().filter(g -> g.era == 5 && !g.main).toList();
        sides.forEach(g -> reach(v, g));
        QuestDef open = sides.stream().filter(g -> !g.follows.isEmpty()).findFirst().orElseThrow();
        assertFalse(AGENDA.open(v, open));
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 0L));
        v.buildings.addAll(developed(18).buildings.stream().filter(b -> b.type.equals("museum")).toList()); // room for Blueprints
        v.resources.put("blueprints", 0L);
        long crowns = v.amount("crowns");
        long promised = sides.stream().mapToLong(g -> g.reward.getOrDefault("crowns", 0L)).sum();
        for (int turn = 0; turn < 20 && AGENDA.done(v, 5, false) < sides.size(); turn++) { // the stores of a small town are soon full
            CONTENT.resources.forEach(r -> v.resources.put(r.id, 0L));
            assertEquals("OK", claimSides(v, 5));
        }
        assertEquals(sides.size(), AGENDA.done(v, 5, false));
        assertEquals(crowns + promised, v.amount("crowns"));
        assertEquals(0, AGENDA.done(v, 5, true), "main quests are not among them");
        assertEquals("NOT_DONE", claimSides(v, 5));
        for (int era : new int[] {-1, 0, 19, 18}) {
            assertEquals("NOT_DONE", claimSides(v, era));
        }
    }

    /** The story of an age goes on in a town whose stores are full: its shipments wait in the inventory, and of anything else comes in what has room. */
    @Test
    void theStoryNeverWaitsForRoom() {
        for (int era : new int[] {2, 3, 5, 9}) {
            Village v = hungry(era);
            for (QuestDef g : CONTENT.quests.stream().filter(g -> g.main && g.era == era).toList()) {
                CONTENT.resources.forEach(r -> v.resources.put(r.id, RULES.storage(v, r.id)));
                Map<String, Long> full = new TreeMap<>(v.resources);
                Map<String, Integer> bag = new TreeMap<>(v.bag);
                reach(v, g);
                assertEquals("OK", claim(v, g.id), g.id);
                for (Content.NamedDef r : CONTENT.resources) {
                    assertEquals(full.get(r.id), v.amount(r.id), g.id + ": what does not fit is lost");
                    assertFalse(era > 2 && g.reward.containsKey(r.id), g.id + " brings it in a shipment");
                }
                g.items.forEach((id, n) -> assertEquals(bag.getOrDefault(id, 0) + n, v.bag.get(id), g.id + " " + id));
            }
            assertEquals(AGENDA.all(era, true), AGENDA.done(v, era, true));
        }
        assertEquals(Map.of("ship-bronze-small-gold", 1), CONTENT.quest("3m2").items);
        assertEquals(Map.of("ship-national-trade-good", 1), CONTENT.quest("6m2").items);
    }

    /** What does not fit stays where it is, and the others come in. */
    @Test
    void whatFindsNoRoomWaits() {
        Village v = hungry(5);
        QuestDef food = CONTENT.quests.stream().filter(g -> g.era == 5 && !g.main && g.reward.containsKey("food")).findFirst().orElseThrow();
        QuestDef before = food;
        while (!before.follows.isEmpty()) {
            before = CONTENT.quest(before.follows);
            v.claimed.add(before.id);
        }
        reach(v, food);
        v.resources.put("food", RULES.storage(v, "food"));
        assertEquals("STORAGE_FULL", claim(v, food.id));
        CONTENT.quests.stream().filter(g -> g.era == 5 && !g.main && g != food && AGENDA.reached(v, g)).toList().forEach(g -> v.claimed.add(g.id));
        assertEquals("STORAGE_FULL", claimSides(v, 5));
        assertFalse(v.claimed.contains(food.id));
        assertTrue(AGENDA.reached(v, food), "it can be claimed later");
        v.resources.put("food", 0L);
        assertEquals("OK", claimSides(v, 5));
        assertTrue(v.claimed.contains(food.id));
    }

    /** Many of them are counted; a single one is asked for its level. A site where work has only begun does not count. */
    /** Such a town cannot build another Barracks: a quest that asks for one has to see those it has. */
    @Test
    void whatStandsInTheTownCounts() {
        for (int era = 1; era <= CONTENT.eras.size(); era++) {
            Village v = Village.create(CONTENT, T0);
            v.buildings.get(0).level = era;
            for (QuestDef g : CONTENT.quests) {
                if (g.stat.startsWith(Agenda.BUILT) && g.era <= era) {
                    String type = g.stat.substring(Agenda.BUILT.length());
                    v.buildings.removeIf(b -> b.type.equals(type));
                    v.stats.remove(g.stat); // another quest may have counted the same
                    assertEquals(0, AGENDA.progress(v, g), g.id);
                    put(v, type, 0);
                    assertEquals(0, AGENDA.progress(v, g), g.id + ": it is still being built");
                    for (int i = 0; i < g.target; i++) {
                        put(v, type, 1);
                    }
                    assertEquals(g.target, AGENDA.progress(v, g), g.id);
                    v.stats.put(g.stat, g.target + 3L);
                    assertEquals(g.target + 3, AGENDA.progress(v, g), g.id + ": what was built and is gone counts too");
                }
            }
        }
        Village v = Village.create(CONTENT, T0);
        QuestDef land = CONTENT.quest("g-land");
        assertEquals(0, AGENDA.progress(v, land));
        for (int plot = 0; plot < 64; plot++) {
            v.land.add(plot);
        }
        assertTrue(AGENDA.reached(v, land));
        QuestDef nation = CONTENT.quest("nation");
        assertEquals(0, AGENDA.progress(v, nation));
        v.nation = "rome";
        assertEquals(1, AGENDA.progress(v, nation));
        v.buildings.get(0).level = 18;
        for (QuestDef g : CONTENT.quests) {
            if (g.stat.equals(Agenda.LEVEL + "towncenter")) {
                assertTrue(AGENDA.progress(v, g) >= AGENDA.target(g), g.id);
            }
        }
    }

    @Test
    void whatIsCounted() {
        Village v = grown(9);
        QuestDef level = CONTENT.quests.stream().filter(g -> g.stat.equals("level") && g.target == 1 && g.level > 3 && g.era <= 9 && g.follows.isEmpty()).findFirst().orElseThrow();
        assertEquals(level.level, AGENDA.target(level));
        put(v, level.about, 0);
        assertEquals(0, AGENDA.progress(v, level));
        put(v, level.about, 2);
        put(v, level.about, 1);
        assertEquals(2, AGENDA.progress(v, level), "the best of them");
        assertEquals("NOT_DONE", claim(v, level.id));
        QuestDef many = CONTENT.quests.stream().filter(g -> g.stat.equals("level") && g.target > 1).findFirst().orElseThrow();
        assertEquals(many.target, AGENDA.target(many));
        long had = AGENDA.progress(v, many);
        put(v, many.about, many.level - 1);
        assertEquals(had, AGENDA.progress(v, many));
        put(v, many.about, many.level + 1);
        assertEquals(had + 1, AGENDA.progress(v, many));
    }

    /** A town with all that its age allows, each building as high as it goes. */
    static Village complete(int era) {
        Village v = grown(era);
        for (Content.BuildingDef b : CONTENT.buildings) {
            int top = 0;
            while (top < b.levels.size() && b.at(top + 1).era <= era) {
                top++;
            }
            for (int n = b.category.equals("core") ? 1 : 0; top > 0 && n < b.maxByEra.get(era - 1); n++) {
                put(v, b.id, top);
            }
        }
        return v;
    }

    /** Whoever has built what an age allows has room for every reward of it. */
    @Test
    void thereIsRoomForEveryReward() {
        for (int era = 2; era <= 18; era++) {
            Village v = complete(era); // some rewards of the research fill the stores of their own age
            if (era == 8) {
                put(v, "oilrefinery", 1); // oil needs one: until it stands, a reward in oil waits
            }
            for (QuestDef g : CONTENT.quests) {
                if (g.era == era) {
                    int age = era;
                    g.reward.forEach((id, n) -> assertTrue(n <= RULES.storage(v, id), "age " + age + ": " + g.id + " " + n + " " + id + " into " + RULES.storage(v, id)));
                }
            }
        }
    }

    /** Everything a quest asks for can be had in its own age: a town that has all its age allows has done all of them. */
    @Test
    void anAgeIsEnoughForItsQuests() {
        for (int era = 1; era <= 18; era++) {
            Village v = complete(era);
            for (Content.UnitDef u : CONTENT.units) {
                int top = u.top(era);
                if (u.era <= era) {
                    v.unitLevels.put(u.id, top);
                    v.stock.put(u.id, 5);
                }
            }
            for (Content.SubjectDef s : CONTENT.growth.subjects) {
                int age = era;
                v.learned.put(s.id, (int) java.util.stream.IntStream.rangeClosed(1, s.most).filter(n -> RULES.growth.lessonEra(s.id, n) <= age).count());
            }
            for (Content.BuildingDef b : CONTENT.buildings) { // some lessons make room for one more
                int top = b.top(era);
                while (top > 0 && !b.is("core") && v.buildings.stream().filter(x -> x.type.equals(b.id)).count() < RULES.allowed(v, b)) {
                    put(v, b.id, top);
                }
            }
            for (QuestDef g : CONTENT.quests) {
                if (g.era <= era && List.of("have", "level", "troop", "tech", "wonders").contains(g.stat)) {
                    assertTrue(AGENDA.progress(v, g) >= AGENDA.target(g), "age " + era + ": " + g.id + " " + g.name + " " + AGENDA.progress(v, g) + " of " + AGENDA.target(g));
                }
            }
        }
    }
}
