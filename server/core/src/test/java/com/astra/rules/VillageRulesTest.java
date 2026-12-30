package com.astra.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class VillageRulesTest {
    static final Content CONTENT = Content.loadBundled();
    static final VillageRules RULES = new VillageRules(CONTENT);
    static final long T0 = 1_800_000_000_000L;

    Village v;

    @BeforeEach
    void fresh() {
        v = Village.create(CONTENT, T0);
    }

    static Action act(String type, String target, int building, int x, int y, int count) {
        Action a = new Action();
        a.type = type;
        a.target = target;
        a.building = building;
        a.x = x;
        a.y = y;
        a.count = count;
        return a;
    }

    static Action place(String type, int x, int y) {
        return act("place", type, 0, x, y, 1);
    }

    void rich() {
        for (Content.NamedDef r : CONTENT.resources) {
            v.resources.put(r.id, 1_000_000L);
        }
        v.resources.put("crowns", 10_000L);
    }

    /** A Blacksmith who has opened the first troops of the Stone Age, and has studied them. */
    void smith() {
        Village.Building b = new Village.Building();
        b.id = 900;
        b.type = "blacksmith";
        b.level = 1;
        v.buildings.add(b);
        v.unitLevels.put("archer", 1);
    }

    /** How long it takes to build this, without any help. */
    static long takes(String type, int level) {
        Content.BuildingDef def = CONTENT.building(type);
        return (level > 1 || def.first.isEmpty() ? def.at(level).seconds : def.first.get(0)) * 1000L;
    }

    Village.Building get(String type) {
        return v.buildings.stream().filter(b -> b.type.equals(type)).findFirst().orElseThrow();
    }

    /** Read from the database, a plain Map keeps the order it was written in; the app sorts. Then their sums of the town differ, and it travels whole every time. */
    @Test
    void everyMapOfATownIsSorted() {
        List<Class<?>> kinds = new ArrayList<>(List.of(Village.class.getDeclaredClasses()));
        kinds.add(Village.class);
        for (Class<?> kind : kinds) {
            for (java.lang.reflect.Field f : kind.getDeclaredFields()) {
                assertFalse(Map.class.isAssignableFrom(f.getType()) && f.getType() != java.util.TreeMap.class, kind.getSimpleName() + "." + f.getName());
                assertFalse(java.util.Set.class.isAssignableFrom(f.getType()) && f.getType() != java.util.TreeSet.class, kind.getSimpleName() + "." + f.getName());
            }
        }
    }

    @Test
    void buildingTakesPriceAndBuilderAtOnceAndEndsByItself() {
        long gold = v.amount("gold");
        assertEquals("OK", RULES.apply(v, place("tower", 21, 15), T0));
        assertEquals(gold - CONTENT.building("tower").at(1).cost.get("gold"), v.amount("gold"));
        assertEquals(CONTENT.building("tower").workers, RULES.busyCitizens(v));
        RULES.settle(v, T0 + takes("tower", 1) - 1);
        assertEquals(0, get("tower").level);
        RULES.settle(v, T0 + takes("tower", 1));
        assertEquals(1, get("tower").level);
        assertEquals(1, v.stats.get("built:tower"));
    }

    @Test
    void theFirstBarracksStandsAtOnceAndTheFirstTowerSoon() {
        rich();
        era(5);
        assertEquals(0, RULES.capacity(v, "barracks"));
        assertEquals("OK", RULES.apply(v, place("barracks", 21, 15), T0));
        assertEquals(1, get("barracks").level);
        assertEquals(10, RULES.capacity(v, "barracks"), "five more than without it");
        assertEquals(45_000, RULES.buildMs(v, CONTENT.building("barracks"), 1), "the second one takes longer");
        assertEquals(5_000, RULES.buildMs(v, CONTENT.building("tower"), 1));
        assertEquals("OK", RULES.apply(v, place("tower", 26, 15), T0));
        assertEquals(T0 + 5_000, get("tower").job.endsAt);
        assertEquals(45_000, RULES.buildMs(v, CONTENT.building("tower"), 1), "also while the first one is being built");
    }

    @Test
    void gatesRefuseWithoutChangingAnything() {
        v.resources.put("gold", 80L);
        RULES.settle(v, T0);
        String before = v.digest();
        assertEquals("NO_ROOM", RULES.apply(v, place("barracks", 25, 25), T0));
        assertEquals("NO_ROOM", RULES.apply(v, place("barracks", 0, 0), T0));
        assertEquals("NO_ROOM", RULES.apply(v, place("barracks", Integer.MAX_VALUE, 5), T0));
        assertEquals("ERA_REQUIRED", RULES.apply(v, place("ballistatower", 5, 5), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, place("towncenter", 5, 5), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, place("palace", 5, 5), T0));
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("train", "defender", 0, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("train", "soldier", 0, 0, 0, -5), T0));
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("upgrade", "", 1, 0, 0, 1), T0));
        assertEquals("NOT_DONE", RULES.apply(v, act("claim", "g-assyria", 0, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("nonsense", "", 0, 0, 0, 1), T0));
        assertEquals(before, v.digest());
    }

    @Test
    void workersAreShared() {
        rich();
        assertEquals("OK", RULES.apply(v, place("house", 24, 15), T0));
        v.resources.put("food", 0L); // room for what they bring
        v.resources.put("gold", 0L);
        assertEquals(6, RULES.citizens(v), "a House stands at once, and two move in");
        for (int i = 0; i < 6; i++) {
            assertEquals("OK", RULES.apply(v, act("work", "", 0, v.things.get(i).id, 0, 1), T0), "a hunt needs one");
            if (i == 3) {
                assertEquals("NO_CITIZEN", RULES.apply(v, place("tower", 27, 15), T0), "four of six are at work, and a Tower needs three");
            }
        }
        assertEquals("NO_CITIZEN", RULES.apply(v, act("work", "", 0, v.things.get(6).id, 0, 1), T0));
        assertEquals(6, RULES.busyCitizens(v));
        v.resources.put("gold", 1_000L);
        RULES.settle(v, T0 + 600_000);
        assertEquals("OK", RULES.apply(v, place("tower", 27, 15), T0 + 600_000));
        assertEquals(6, RULES.citizens(v));
        RULES.settle(v, T0 + 1_200_000);
        assertEquals(0, RULES.busyCitizens(v));
    }

    @Test
    void refundIsWhatWasPaid() {
        rich();
        RULES.apply(v, place("tower", 27, 15), T0);
        get("tower").job.paid.put("gold", 7L); // as if the price had been another one back then
        v.resources.put("gold", RULES.storage(v, "gold") - 9);
        assertEquals("OK", RULES.apply(v, act("cancel", "", get("tower").id, 0, 0, 1), T0 + 1));
        assertEquals(RULES.storage(v, "gold") - 2, v.amount("gold"));
        RULES.apply(v, place("tower", 27, 15), T0);
        get("tower").job.paid.put("gold", 7L);
        v.resources.put("gold", RULES.storage(v, "gold") - 3);
        assertEquals("OK", RULES.apply(v, act("cancel", "", get("tower").id, 0, 0, 1), T0 + 1));
        assertEquals(RULES.storage(v, "gold"), v.amount("gold"), "what does not fit into the stores is lost");
        assertTrue(v.buildings.stream().noneMatch(b -> b.type.equals("tower")));
    }

    @Test
    void incomeStopsAtTheLimitAndNothingIsLostToAFullStore() {
        era(3);
        Village.Building farm = stand(v, "farm", 1);
        assertEquals(57, RULES.waiting(v, farm, T0 + 15 * 60_000));
        assertEquals(1_200, RULES.waiting(v, farm, T0 + 86_400_000));
        assertEquals(0, RULES.waiting(v, farm, T0 - 5_000), "a clock that runs backwards earns nothing");
        long room = RULES.storage(v, "food");
        v.resources.put("food", room - 100);
        assertEquals("OK", RULES.apply(v, act("collect", "", farm.id, 0, 0, 1), T0 + 86_400_000));
        assertEquals(room, v.amount("food"));
        assertEquals(1_100, RULES.waiting(v, farm, T0 + 86_400_000));
        assertEquals("STORAGE_FULL", RULES.apply(v, act("collect", "", farm.id, 0, 0, 1), T0 + 86_400_000));
    }

    /** What waits in the works when somebody begins to raise them goes into the stores, and what finds no room there waits again afterwards, whatever becomes of the work. */
    @Test
    void whatAFullStoreRefusesOutlastsTheWork() {
        for (Content.BuildingDef d : CONTENT.buildings) {
            String made = d.at(1).produces;
            if (made.isEmpty() || d.maxByEra.get(8) == 0) {
                continue;
            }
            for (String end : List.of("cancel", "finish", "wait")) {
                v = developed(9);
                v.buildings.removeIf(b -> b.type.equals(d.id));
                Village.Building b = stand(v, d.id, 2);
                long now = T0 + 86_400_000;
                long waits = RULES.waiting(v, b, now);
                boolean keeps = CONTENT.common(made);
                v.resources.replaceAll((id, n) -> 90_000_000L);
                v.resources.put(made, keeps ? RULES.storage(v, made) - 5 : 0);
                assertEquals("OK", RULES.apply(v, act("upgrade", "", b.id, 0, 0, 1), now), d.id);
                long rest = keeps ? waits - 5 : 0; // there is room for any number of fragments
                assertTrue(waits > 5 && RULES.waiting(v, b, now + 1_000) == 0, "nobody can fetch it as long as they work");
                long done = end.equals("wait") ? b.job.endsAt : now;
                if (!end.equals("wait")) {
                    v.resources.put("crowns", 90_000L);
                    assertEquals("OK", RULES.apply(v, act(end, end.equals("finish") ? "building" : "", b.id, 0, 0, 1), now), d.id);
                }
                RULES.settle(v, done);
                assertEquals(end.equals("cancel") ? 2 : 3, b.level);
                assertEquals(rest, RULES.waiting(v, b, done), 1, d.id + " " + end);
                assertTrue(RULES.waiting(v, b, done + 7_200_000) > rest, "and more comes");
            }
        }
    }

    /** Whoever is at work is not free, however little time the next thing takes. */
    @Test
    void whatTakesNoTimeNeedsCitizensAsWell() {
        era(3);
        v.resources.put("gold", 0L);
        assertEquals("OK", RULES.apply(v, act("work", "", 0, v.things.get(0).id, 0, 1), T0));
        rich();
        for (int i = 0; i < 3; i++) {
            assertEquals("OK", RULES.apply(v, place("wall", 21 + i, 15), T0));
        }
        int wall = get("wall").id;
        assertEquals("OK", RULES.apply(v, place("tower", 27, 15), T0));
        assertEquals(RULES.citizens(v), RULES.busyCitizens(v));
        String before = v.digest();
        assertEquals(0, RULES.buildMs(v, CONTENT.building("house"), 1));
        for (Action a : List.of(place("house", 24, 18), place("wall", 24, 15), act("upgrade", "", wall, 0, 0, 1), act("upgrade", "", wall, 0, 0, 3))) {
            assertEquals("NO_CITIZEN", RULES.apply(v, a, T0), a.type + " " + a.target + a.building);
        }
        assertEquals(before, v.digest());
        long later = T0 + 600_000;
        for (Action a : List.of(place("house", 24, 18), place("wall", 24, 15), act("upgrade", "", wall, 0, 0, 3))) {
            assertEquals("OK", RULES.apply(v, a, later), a.type + " " + a.target);
        }
    }

    /** Work ends by itself, so a town can only get stuck if something needs more citizens than live in it with all the Houses of that age, or a House more than there are in the beginning. */
    @Test
    void thereAreCitizensForEverything() {
        Content.BuildingDef house = CONTENT.building("house");
        assertTrue(house.workers <= CONTENT.rules.baseCitizens && CONTENT.building("towncenter").workers <= CONTENT.rules.baseCitizens);
        for (Content.BuildingDef d : CONTENT.buildings) {
            for (int level = 1; level <= d.levels.size(); level++) {
                int era = Math.max(1, d.at(level).era);
                era(era);
                assertTrue(RULES.workers(v, d, level) <= CONTENT.rules.baseCitizens + house.maxByEra.get(era - 1) * house.at(1).citizens, d.id + " " + level);
            }
        }
    }

    /** What an order was refused for shall not be seen in the town. */
    @Test
    void aRefusedOrderLeavesNoQueueBehind() {
        rich();
        era(2);
        smith();
        assertEquals("OK", RULES.apply(v, place("barracks", 21, 15), T0));
        v.resources.put("food", 0L);
        String before = v.digest();
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), T0));
        assertTrue(v.queues.isEmpty());
        assertEquals(before, v.digest());
    }

    /** What the Forbidden City adds is there once, and not in each of the stores. */
    @Test
    void eachStoreSaysWhatItKeepsItself() {
        Village town = grown(9);
        for (boolean more : new boolean[] {false, true}) {
            if (more) {
                stand(town, "forbiddencity");
            }
            long all = town.buildings.stream().filter(b -> b.level > 0).mapToLong(b -> RULES.stocked(town, "gold", CONTENT.building(b.type).at(b.level).stores.getOrDefault("gold", 0L))).sum();
            assertEquals(more ? 10_000 : 0, RULES.storage(town, "gold") - all);
        }
    }

    @Test
    void trainingRunsWhileAwayAndRespectsRoom() {
        rich();
        era(2);
        smith();
        RULES.apply(v, place("barracks", 21, 15), T0);
        long t = T0 + takes("barracks", 1);
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 6), t));
        assertEquals("OK", RULES.apply(v, act("train", "archer", 0, 0, 0, 4), t));
        assertEquals("CAPACITY", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), t));
        RULES.settle(v, t + 18_000 + 3_000);
        assertEquals(6, v.inStock("soldier"));
        assertEquals(1, v.inStock("archer"));
        v.resources.put("food", 0L);
        long held = v.amount("food");
        assertEquals("OK", RULES.apply(v, act("untrain", "barracks", 0, 0, 0, 99), t + 21_000));
        assertEquals(held + 3 * CONTENT.unit("archer").at(1).cost.get("food"), v.amount("food"));
        assertEquals(10, v.stats.get("trained") + 3);
    }

    @Test
    void oneTapForEachSoldierMakesOneEntryInTheQueue() {
        rich();
        era(2);
        smith();
        RULES.apply(v, place("barracks", 21, 15), T0);
        long t = T0 + takes("barracks", 1);
        for (int i = 0; i < 6; i++) {
            assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), t + i * 100));
        }
        assertEquals("OK", RULES.apply(v, act("train", "archer", 0, 0, 0, 1), t + 2_000));
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), t + 2_000));
        List<Village.Batch> line = v.queues.get("barracks").batches;
        assertEquals(List.of(6, 1, 1), line.stream().map(b -> b.count).toList());
        line.get(2).paidEach.put("food", 1L); // begun when it was cheaper: what comes back for it stays as it is
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), t + 2_000));
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), t + 2_000));
        assertEquals(List.of(6, 1, 1, 2), line.stream().map(b -> b.count).toList());
        RULES.settle(v, t + 6 * 3_000);
        assertEquals(6, v.inStock("soldier"));
    }

    @Test
    void settlingInOneGoOrInStepsIsTheSame() {
        rich();
        era(2);
        smith();
        RULES.apply(v, place("barracks", 21, 15), T0);
        RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), T0);
        long ready = T0 + takes("barracks", 1);
        RULES.settle(v, ready);
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 5), ready));
        assertEquals("OK", RULES.apply(v, act("train", "archer", 0, 0, 0, 4), ready));
        assertEquals("OK", RULES.apply(v, place("house", 26, 15), ready));
        Village other = Golden.JSON.convertValue(v, Village.class);
        RULES.settle(v, ready + 400_000);
        for (long t = ready; t <= ready + 400_000; t += 700) {
            RULES.settle(other, t);
        }
        RULES.settle(other, ready + 400_000);
        assertEquals(v.digest(), other.digest());
    }

    @Test
    void aFullStoreDoesNotHoldUpTheGuide() {
        v.stats.put("gathered", 5L);
        v.resources.put("food", RULES.storage(v, "food") - 4);
        v.resources.put("gold", 0L);
        assertEquals("OK", RULES.apply(v, act("claim", "g-collect", 0, 0, 0, 1), T0));
        assertEquals("ALREADY_DONE", RULES.apply(v, act("claim", "g-collect", 0, 0, 0, 1), T0));
        assertEquals(RULES.storage(v, "food"), v.amount("food"));
        assertEquals(10, v.amount("gold"));
    }

    @Test
    void studyNeedsTheBlacksmith() {
        rich();
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("study", "soldier", 0, 0, 0, 1), T0));
        v.buildings.get(0).level = 2;
        RULES.apply(v, place("blacksmith", 30, 15), T0);
        long t = T0 + takes("blacksmith", 1);
        assertEquals("OK", RULES.apply(v, act("study", "soldier", 0, 0, 0, 1), t));
        assertEquals("BUSY", RULES.apply(v, act("study", "archer", 0, 0, 0, 1), t));
        long done = t + CONTENT.unit("soldier").at(2).researchSeconds * 1000L;
        assertEquals("NOTHING_THERE", RULES.apply(v, act("claimStudy", "", 0, 0, 0, 1), done - 1));
        RULES.settle(v, done);
        assertEquals(1, v.unitLevel("soldier"), "the new level waits until somebody claims it");
        long held = v.amount("gold");
        assertEquals("NOTHING_THERE", RULES.apply(v, act("cancelStudy", "", 0, 0, 0, 1), done), "what is done cannot be stopped any more");
        assertEquals("BUSY", RULES.apply(v, act("study", "archer", 0, 0, 0, 1), done));
        assertEquals("OK", RULES.apply(v, act("claimStudy", "", 0, 0, 0, 1), done + 5_000));
        assertEquals(2, v.unitLevel("soldier"));
        assertEquals(held, v.amount("gold"));
        assertNull(v.study);
        assertEquals("NOTHING_THERE", RULES.apply(v, act("claimStudy", "", 0, 0, 0, 1), done + 5_000));
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("study", "soldier", 0, 0, 0, 1), done + 5_000), "nothing is in the way there any more, only the level");
    }

    /** The level of the Blacksmith only allows new troops. Their first level is studied like all the others, and claimed: then they can be trained. */
    @Test
    void theFirstLevelOfNewTroopsIsAStudy() {
        era(2);
        rich();
        RULES.apply(v, place("barracks", 21, 15), T0);
        RULES.apply(v, place("blacksmith", 30, 15), T0);
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("train", "archer", 0, 0, 0, 1), T0 + takes("barracks", 1)));
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("study", "archer", 0, 0, 0, 1), T0));
        long t = T0 + Math.max(takes("barracks", 1), takes("blacksmith", 1));
        Content.UnitDef archer = CONTENT.unit("archer");
        RULES.settle(v, t);
        assertTrue(RULES.allows(v, archer) && !RULES.knows(v, archer));
        assertEquals("LESSON_REQUIRED", RULES.apply(v, act("train", "archer", 0, 0, 0, 1), t));
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), t), "these are there from the start");
        long food = v.amount("food");
        int xp = RULES.xp(v);
        assertEquals("OK", RULES.apply(v, act("study", "archer", 0, 0, 0, 1), t));
        assertEquals(List.of(1_000L, 225_000L), List.of(food - v.amount("food"), v.study.endsAt - t));
        long done = v.study.endsAt;
        assertEquals("LESSON_REQUIRED", RULES.apply(v, act("train", "archer", 0, 0, 0, 1), done), "it waits until somebody claims it");
        assertEquals("OK", RULES.apply(v, act("claimStudy", "", 0, 0, 0, 1), done));
        assertEquals(List.of(1, 45), List.of(v.unitLevels.get("archer"), RULES.xp(v) - xp));
        assertEquals("OK", RULES.apply(v, act("train", "archer", 0, 0, 0, 1), done));
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("study", "archer", 0, 0, 0, 1), done), "the second level asks for more");
    }

    /** What is being upgraded stands there and can be destroyed, but it does not shoot, and nobody comes out of it. */
    @Test
    void nobodyShootsOrComesOutOfABuildingSite() {
        rich();
        era(3);
        for (String type : List.of("tower", "garrison")) {
            Village.Building b = new Village.Building();
            b.id = v.nextId++;
            b.type = type;
            b.level = 1;
            b.x = 30;
            b.y = type.equals("tower") ? 15 : 20;
            v.buildings.add(b);
        }
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (boolean busy : new boolean[] {false, true}) {
            for (String type : List.of("tower", "garrison")) {
                get(type).job = busy ? new Village.Job() : null;
            }
            for (com.astra.sim.BattleRecord.StructureStat s : records.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5).structures) {
                if (s.type.equals("tower")) {
                    assertEquals(busy, s.busy);
                    assertEquals(busy, s.damage == 0);
                    assertEquals("defence", s.kind);
                } else if (s.type.equals("garrison")) {
                    assertEquals(busy, s.guards.isEmpty());
                    assertEquals(busy, s.endless + s.guardMost + s.guardPeriod == 0);
                }
            }
        }
        for (Content.BuildingDef d : CONTENT.buildings) { // planes bring nobody out who cannot follow them, except from what watches the sky; helicopters set off no trap but that one
            for (Content.BuildingLevel l : d.levels) {
                assertTrue(l.guard.isEmpty() || l.aims.equals(d.id.equals("gciradar") ? "air+hover" : d.is("trap") ? "ground" : "ground+hover"), d.id);
            }
        }
    }

    private static com.astra.sim.BattleRecord.StructureStat of(com.astra.sim.BattleRecord r, String type) {
        return r.structures.stream().filter(s -> s.type.equals(type)).findFirst().orElse(null);
    }

    private static Content.PlacedDef of(List<Content.PlacedDef> layout, String type) {
        return layout.stream().filter(p -> p.type.equals(type)).findFirst().orElse(null);
    }

    private static final List<String> SITES = List.of("tower", "garrison", "spiketrap", "library", "mill", "storehouse", "commandpost", "dronefactory", "embassy", "castle");

    /** A town in which all these are put up for the first time. */
    private static Village site() {
        Village town = developed(18);
        for (String type : SITES) {
            town.buildings.removeIf(b -> b.type.equals(type));
            Village.Building b = stand(town, type, 1);
            b.level = 0;
            b.job = new Village.Job();
        }
        return town;
    }

    /** What is put up for the first time stands there with a fifth of its hitpoints. It counts for the stars, but it does nothing, and there is nothing in it. */
    @Test
    void whatIsPutUpForTheFirstTimeTakesAFifth() {
        Village town = site();
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Booty booty = new RecordBuilder.Booty();
        booty.stores.put("food", 50_000L);
        booty.posted.put("gold", 700L);
        booty.goods.add("t-any");
        com.astra.sim.BattleRecord r = records.build(developed(18), RecordBuilder.layoutOf(town), "", booty, 5, new RecordBuilder.Edge());
        for (String type : SITES) {
            com.astra.sim.BattleRecord.StructureStat s = of(r, type);
            if (type.equals("spiketrap")) {
                assertNull(s, "a trap that is not finished does not go off");
                continue;
            }
            Content.BuildingDef def = CONTENT.building(type);
            assertEquals((def.begunHp == 0 ? def.at(1).hp : def.begunHp) / 5, s.hp, type);
            assertEquals(List.of(1, true, true), List.of(s.level, s.busy, s.begun), type);
            assertEquals(0, s.damage + s.guards.size() + s.avengers.size() + s.guardMost, type);
            assertEquals(0, java.util.Arrays.stream(s.loot).sum() + s.wares, type);
        }
        assertEquals(1260 / 5, of(r, "library").hp, "it begins with less than level 1 has");
        assertTrue(of(r, "tower").defends && new com.astra.sim.Battle(r).structures.stream().anyMatch(s -> s.stat.type.equals("tower") && s.counts()), "it has to fall like all others");
        assertTrue(r.drones.stream().noneMatch(d -> d.house == of(r, "dronefactory").id), "no drone flies from there");
        com.astra.sim.BattleRecord.StructureStat house = of(r, "house");
        assertFalse(house.begun || house.busy);
    }

    /** Only somebody at work makes a building site: a ruin is not there. */
    @Test
    void aRuinIsNoBuildingSite() {
        Village town = site();
        town.buildings.stream().filter(b -> b.type.equals("embassy")).forEach(b -> b.job = null);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        assertNull(of(RecordBuilder.layoutOf(town), "embassy"));
        assertNull(of(records.copyOf(town), "embassy"));
        assertNull(of(records.warLayoutOf(town), "embassy"));
    }

    /** In a Strike whatever defends the town is finished, even if somebody works on it; in a World War everything is but the Embassy. */
    @Test
    void strikesAndWarsFinishWhatIsBegun() {
        Village town = site();
        Village.Building market = town.buildings.stream().filter(b -> b.type.equals("market")).findFirst().orElseThrow();
        market.job = new Village.Job();
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        List<Content.PlacedDef> strike = records.copyOf(town);
        List<Content.PlacedDef> war = records.warLayoutOf(town);
        for (String type : SITES) {
            boolean ready = List.of("tower", "garrison", "spiketrap", "castle").contains(type);
            assertEquals(List.of(1, !ready, !ready), List.of(of(strike, type).level, of(strike, type).busy, of(strike, type).begun), type);
            boolean open = type.equals("embassy");
            assertEquals(List.of(1, open, open), List.of(of(war, type).level, of(war, type).busy, of(war, type).begun), type);
        }
        assertEquals(List.of(market.level, true, false), List.of(of(strike, "market").level, of(strike, "market").busy, of(strike, "market").begun));
        assertEquals(List.of(market.level, false, false), List.of(of(war, "market").level, of(war, "market").busy, of(war, "market").begun), "nobody works on it during a war");
        assertEquals(CONTENT.building("tower").at(1).hp, of(records.build(developed(18), strike, "", Map.of(), 5), "tower").hp);
        assertEquals(1, of(records.build(developed(18), war, "", Map.of(), 5), "garrison").guards.size());
    }

    /** A Wonder takes a fifth until its last stage is done, whether somebody works on it or not. */
    @Test
    void aWonderIsWeakUntilItIsWhole() {
        Village town = developed(18);
        Village.Building wonder = stand(town, "pyramids", 1);
        Content.BuildingDef def = CONTENT.building("pyramids");
        int whole = def.hpByAge.getLast();
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int level = 0; level <= def.levels.size(); level++) {
            wonder.level = level;
            wonder.job = level == 0 ? new Village.Job() : null;
            assertEquals(level == def.levels.size() ? whole : whole / 5, of(records.build(developed(18), RecordBuilder.layoutOf(town), "", Map.of(), 5), "pyramids").hp, "stage " + level);
        }
    }

    /** Hired troops, Generals and commanders are told apart like everybody else: only some shoot over whatever stands in between, and only some look out for defenders. */
    @Test
    void everybodySeesAndLooksAsTheResearchSays() {
        assertEquals(List.of("petraherrera", "eradicator", "m-nubianarcher", "m-greekjavelineer", "m-chinesehandcannon", "m-tercio", "m-legionnaire", "m-irishpeacekeeper", "m-ethiopianpeacekeeper", "m-unitednationspeacekeeper"),
                CONTENT.units.stream().filter(u -> (u.general || u.commander || u.id.startsWith("m-")) && !u.flies && !u.sighted).map(u -> u.id).toList());
        assertEquals(List.of("archer", "machinegun", "bazooka", "sepoy", "greekfirethrower", "eaglewarrior", "kagnew", "hannibalelephant", "petraherrera", "m-nubianarcher", "m-greekjavelineer", "m-chinesehandcannon", "m-tercio"),
                CONTENT.units.stream().filter(u -> u.looks).map(u -> u.id).toList());
    }

    /** The directive Cripple means horses and tanks that defend a town, and nobody who attacks one. */
    @Test
    void onlyDefendersAreCrippled() {
        assertEquals(List.of("stabledefender", "bunkertank", "postcavalry", "chariotarcher", "t34"), CONTENT.units.stream().filter(u -> u.mounted).map(u -> u.id).toList());
    }

    // ---------------------------------------------------------------- nations

    void era(int level) {
        v.buildings.get(0).level = level;
    }

    String choose(String nation, long now) {
        return RULES.apply(v, act("nation", nation, 0, 0, 0, 1), now);
    }

    @Test
    void aNationIsChosenOnceAndChangedLaterAtARisingPrice() {
        rich();
        era(3);
        assertEquals("ERA_REQUIRED", choose("rome", T0));
        era(4);
        assertEquals("BAD_REQUEST", choose("atlantis", T0));
        assertEquals("BAD_REQUEST", choose("", T0));
        long crowns = v.amount("crowns");
        assertEquals("OK", choose("rome", T0));
        assertEquals("rome", v.nation);
        assertEquals(crowns, v.amount("crowns"), "the first choice is free");
        assertEquals(1, v.stats.get("nation"));
        assertEquals("ALREADY_DONE", choose("rome", T0));
        assertEquals("ERA_REQUIRED", choose("korea", T0));
        era(6);
        for (String next : List.of("korea", "germany", "france")) {
            long price = CONTENT.rules.nationChangeCost.get(next.equals("korea") ? 0 : 1).get("crowns");
            long before = v.amount("crowns");
            assertEquals("OK", choose(next, T0));
            assertEquals(before - price, v.amount("crowns"));
        }
        v.resources.put("crowns", 10L);
        assertEquals("NOT_ENOUGH", choose("rome", T0));
        assertEquals("france", v.nation);
        assertEquals(1, v.stats.get("nation"));
        assertEquals(3, v.stats.get("nationChanges"));
    }

    @Test
    void everyBonusDoesWhatItSays() {
        era(2);
        Village.Building hall = new Village.Building();
        hall.id = v.nextId++;
        hall.type = "barracks";
        hall.level = 2;
        v.buildings.add(hall);
        rich();
        for (Content.NationDef n : CONTENT.nations) {
            v.nation = n.id;
            boolean is = false;
            assertEquals(n.bonus.equals("capacity") ? 16 : 15, RULES.capacity(v, "barracks")); // 16.5 are 16
            is |= n.bonus.equals("capacity");
            assertEquals(takes("house", 1), RULES.buildMs(v, CONTENT.building("house"), 1));
            is |= check(n, "training", 3_000, RULES.trainMs(v, "soldier"));
            assertEquals(300_000, RULES.trainMs(v, "firstaid"), "War Tactics are no troops");
            is |= RULES.citizens(v) == CONTENT.rules.baseCitizens + (n.bonus.equals("citizens") ? n.percent : 0) && n.bonus.equals("citizens");
            assertEquals(CONTENT.rules.raid.most.get(1), RULES.raidable(v, 2).get("gold"));
            is |= List.of(VillageRules.BACK, VillageRules.VICTORY, VillageRules.STOLEN, "shield", "loot").contains(n.bonus); // seen in NationsTest, in battle and on the server
            assertTrue(is, n.id);
        }
    }

    /** True if the nation has this bonus; fails if the value is not what follows from that. */
    private static boolean check(Content.NationDef n, String bonus, long plain, long now) {
        boolean has = n.bonus.equals(bonus);
        assertEquals(has ? Math.round(plain * (100 + n.percent) / 100.0) : plain, now, n.id + " " + bonus);
        return has;
    }

    /** What makes more of it an hour only fills a building sooner; what gives it more room is one sum. */
    @Test
    void whoeverMakesMoreDoesNotKeepMore() {
        Village late = developed(18);
        Content.BuildingDef well = CONTENT.building("oilwell");
        long rate = RULES.rate(late, well.at(6));
        late.rank = CONTENT.season.ranks.size(); // food, gold and oil
        late.learned.put("tech-advanceddrilling", 4); // and only oil
        assertTrue(RULES.growth.sum(late, "gathering", false) > 0 && RULES.growth.sum(late, "rate:oil", false) > 0);
        assertEquals(VillageRules.portion(well.at(6).ratePerHour, 100 + RULES.growth.sum(late, "gathering", false) + RULES.growth.sum(late, "rate:oil", false)), RULES.rate(late, well.at(6)));
        assertTrue(RULES.rate(late, well.at(6)) > rate);
        assertEquals(well.at(6).holds, RULES.holds(late, well, 6));
        late.learned.putAll(Map.of("tech-advanceddrilling", 5, "tech-dividendreturns", 3, "moctezuma-b7", 10));
        assertEquals(VillageRules.portion(well.at(6).holds, 100 + 10 + 10 + 50), RULES.holds(late, well, 6));
    }

    /** What is ready does not grow or shrink by a change, and what is under way ends when it was to end. */
    @Test
    void aChangeOfNationTakesNothingAndGivesNothing() {
        era(6);
        rich();
        Village.Building farm = stand(v, "farm", 1);
        stand(v, "barracks", 1);
        smith();
        long now = T0 + 20 * 60_000;
        assertEquals("OK", RULES.apply(v, act("study", "soldier", 0, 0, 0, 1), now));
        assertEquals("OK", RULES.apply(v, act("train", "soldier", 0, 0, 0, 1), now));
        long ends = v.study.endsAt;
        assertEquals(76, RULES.waiting(v, farm, now));
        for (String next : List.of("greece", "france", "greece")) {
            assertEquals("OK", choose(next, now));
            assertEquals(76, RULES.waiting(v, farm, now));
            assertEquals(ends, v.study.endsAt);
            assertEquals(3_000, v.queues.get("barracks").batches.get(0).eachMs);
        }
    }

    /** The first nation can be chosen at any time. To change it everybody has to be free, which costs them no time; without that nothing happens. */
    @Test
    void aChangeOfNationNeedsAllCitizens() {
        era(6);
        rich();
        assertEquals("OK", RULES.apply(v, spot(v, "tower"), T0));
        assertEquals("OK", choose("greece", T0), "the first choice");
        String before = v.digest();
        assertEquals("NO_CITIZEN", choose("france", T0));
        assertEquals(before, v.digest());
        long done = get("tower").job.endsAt;
        assertEquals("NO_CITIZEN", choose("france", done - 1));
        assertEquals("OK", choose("france", done));
        assertEquals(0, RULES.busyCitizens(v));
        assertEquals(10_000 - CONTENT.rules.nationChangeCost.get(0).get("crowns"), v.amount("crowns"));
    }

    // ---------------------------------------------------------------- what an age brings, and what a town makes of its producers

    /** Whoever reaches an age is given Crowns: when the Town Center has risen, and only once. */
    @Test
    void everyNewAgeBringsCrowns() {
        List<Long> given = new ArrayList<>();
        Village.Building center = v.buildings.get(0);
        long t = T0;
        while (RULES.era(v) < CONTENT.eras.size()) {
            center.job = new Village.Job();
            center.job.endsAt = t + 60_000;
            RULES.settle(v, t);
            long crowns = v.amount("crowns");
            RULES.settle(v, t + 59_999);
            assertEquals(crowns, v.amount("crowns"), "not before it is reached");
            t += 60_000;
            RULES.settle(v, t);
            given.add(v.amount("crowns") - crowns);
        }
        assertEquals(List.of(50L, 50L, 50L, 50L, 50L, 100L, 100L, 150L, 150L, 300L, 300L, 300L, 300L, 400L, 400L, 500L, 500L), given);
        assertEquals(3_750, given.stream().mapToLong(n -> n).sum());
    }

    @Test
    void lessThanAWholePieceInAnHourIsCutOff() {
        v.learned.put("tech-croprotation", 2); // 5 % more
        List<Long> yields = new ArrayList<>();
        for (int level = 1; level <= 5; level++) {
            yields.add(RULES.rate(v, CONTENT.building("farm").at(level)));
        }
        assertEquals(List.of(241L, 393L, 617L, 840L, 1_076L), yields, "of 241.5, 393.75, 617.4, 840 and 1,076.25");
    }

    // ---------------------------------------------------------------- land, player level, quests without an end

    static Action land(int plot) {
        return act("land", "", 0, plot, 0, 1);
    }

    @Test
    void landIsBoughtPieceByPiece() {
        assertEquals(12, v.land.size());
        assertEquals("NO_ROOM", RULES.apply(v, place("tower", 15, 15), T0), "a corner that is not cleared");
        assertEquals("NO_ROOM", RULES.apply(v, place("tower", 20, 14), T0), "half of it on wild land");
        int corner = RULES.plotAt(15, 15);
        assertEquals(20, corner);
        assertEquals("BAD_REQUEST", RULES.apply(v, land(0), T0), "far away");
        assertEquals("BAD_REQUEST", RULES.apply(v, land(21), T0), "owned already");
        assertEquals("BAD_REQUEST", RULES.apply(v, land(-1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, land(81), T0));
        assertEquals(57 + 12 + 12, 81, "for sale, there from the start, and nobody's ever");
        assertEquals(12, CONTENT.rules.closedLand.size());
        assertEquals(57, CONTENT.rules.landCost.size());
        CONTENT.rules.closedLand.forEach(plot -> assertFalse(RULES.canClear(v, plot)));
        long held = v.amount("gold");
        long price = CONTENT.rules.landCost.get(0).get("gold");
        assertEquals("OK", RULES.apply(v, land(corner), T0));
        assertEquals(held - price, v.amount("gold"));
        long done = T0 + CONTENT.rules.landSeconds.get(0) * 1000L;
        RULES.settle(v, done);
        assertTrue(v.clearings.isEmpty());
        assertEquals(1, v.stats.get("land"));
        assertEquals("OK", RULES.apply(v, place("tower", 15, 15), done));
        rich();
        assertEquals("ERA_REQUIRED", RULES.apply(v, land(23), done + 60_000), "one piece in the first age");
        era(2);
        held = v.amount("gold");
        assertEquals("OK", RULES.apply(v, land(23), done + 60_000));
        assertEquals(2, RULES.busyCitizens(v));
        long next = CONTENT.rules.landCost.get(2).get("gold");
        assertEquals("OK", RULES.apply(v, land(47), done + 60_000), "more than one at once, and each has its price");
        assertEquals(4, RULES.busyCitizens(v));
        assertEquals("ERA_REQUIRED", RULES.apply(v, land(50), done + 60_000), "what is being cleared counts");
        assertEquals("NOTHING_THERE", RULES.apply(v, act("cancelLand", "", 0, 18, 0, 1), done + 60_000));
        v.resources.put("gold", 0L);
        assertEquals("OK", RULES.apply(v, act("cancelLand", "", 0, 47, 0, 1), done + 60_000));
        assertEquals(Math.min(next, RULES.storage(v, "gold")), v.amount("gold"));
        assertTrue(next > CONTENT.rules.landCost.get(1).get("gold"));
        assertEquals("OK", RULES.apply(v, act("cancelLand", "", 0, 23, 0, 1), done + 60_000));
        assertEquals(CONTENT.rules.landCost.get(1).get("gold") + next, v.amount("gold"));
        rich();
        assertEquals("OK", RULES.apply(v, land(23), done + 60_000));
        RULES.settle(v, done + 600_000);
        rich();
        assertEquals("OK", RULES.apply(v, land(47), done + 600_000));
        assertEquals(CONTENT.rules.landByEra.get(1) - 1, RULES.landAdded(v));
        assertEquals("ERA_REQUIRED", RULES.apply(v, land(50), done + 9_600_000), "more land comes with the next age");
    }

    @Test
    void noAgeCanBeRushed() {
        era(4);
        rich();
        for (Content.NamedDef r : CONTENT.resources) {
            v.resources.put(r.id, 1_000_000_000L);
        }
        assertEquals("LEVEL_REQUIRED", RULES.apply(v, act("upgrade", "", 1, 0, 0, 1), T0));
        v.keptXp += RULES.xpFor(18) - RULES.xp(v) - 1;
        assertEquals(17, RULES.playerLevel(v));
        assertEquals("LEVEL_REQUIRED", RULES.apply(v, act("upgrade", "", 1, 0, 0, 1), T0), "one XP is missing");
        v.keptXp++;
        assertEquals(18, RULES.playerLevel(v));
        assertEquals("OK", RULES.apply(v, act("upgrade", "", 1, 0, 0, 1), T0));
    }

    /** The numbers that were given: 100 XP for the second level, 105 more for every further step, and what the first ages ask for. */
    @Test
    void playerLevels() {
        assertEquals(List.of(0, 100, 305, 615, 1030), List.of(RULES.xpFor(1), RULES.xpFor(2), RULES.xpFor(3), RULES.xpFor(4), RULES.xpFor(5)));
        assertEquals(1, RULES.playerLevel(v), "a new town begins at the first level");
        v.keptXp = 100 - RULES.xp(v);
        assertEquals(2, RULES.playerLevel(v));
        v.keptXp += 204;
        assertEquals(2, RULES.playerLevel(v));
        v.keptXp++;
        assertEquals(3, RULES.playerLevel(v));
        List<Integer> asked = CONTENT.building("towncenter").levels.stream().map(l -> l.playerLevel).toList();
        assertEquals(List.of(0, 0, 0, 7, 18, 29, 38), asked.subList(0, 7), "Iron, Classical, Medieval and Gunpowder Age");
        for (int i = 4; i < asked.size(); i++) {
            assertTrue(asked.get(i) > asked.get(i - 1) || i == asked.size() - 1, "age " + (i + 1));
        }
        assertEquals(List.of(370, 370), asked.subList(16, 18), "the last age asks for no more than the one before");
    }

    /** Building, research, wonders and land bring XP when they are done; battles and walls do not. */
    @Test
    void whatBringsXp() {
        rich();
        era(3);
        int was = RULES.xp(v);
        RULES.apply(v, place("tower", 27, 15), T0);
        assertEquals(was, RULES.xp(v), "not before it is finished");
        long t = T0 + takes("tower", 1);
        RULES.settle(v, t);
        assertEquals(was + CONTENT.building("tower").at(1).xp, RULES.xp(v));
        was = RULES.xp(v);
        assertEquals("OK", RULES.apply(v, place("wall", 21, 15), t));
        v.count("raidsWon", 5);
        v.stats.put("campaignStars", 9L);
        assertEquals(was, RULES.xp(v));
        v.unitLevels.put("soldier", 2);
        assertEquals(was + CONTENT.unit("soldier").at(2).xp, RULES.xp(v));
        was = RULES.xp(v);
        v.land.add(18);
        assertEquals(was + CONTENT.rules.landXp.get(0), RULES.xp(v));
        was = RULES.xp(v);
        v.learned.put("tech-pottery", 2);
        assertEquals(was + RULES.growth.lessonXp("tech-pottery", 1) + RULES.growth.lessonXp("tech-pottery", 2), RULES.xp(v));
        List<String> nothing = new ArrayList<>();
        for (Content.BuildingDef d : CONTENT.buildings) {
            if (!d.is("wall") && !d.is("trap") && !d.is("yard") && d.levels.stream().anyMatch(l -> l.xp == 0)) {
                nothing.add(d.id);
            }
        }
        assertEquals(List.of("house", "rocketarsenal", "dock"), nothing, "a level of these brings nothing in the research");
    }

    /** A wonder that makes room for another one leaves its XP. */
    @Test
    void nobodyLosesALevel() {
        era(5);
        Village.Building b = new Village.Building();
        b.id = v.nextId++;
        b.type = CONTENT.buildings.stream().filter(d -> d.group == 5).findFirst().orElseThrow().id;
        b.level = 1;
        v.buildings.add(b);
        int was = RULES.xp(v);
        assertEquals("OK", RULES.apply(v, act("raze", "", b.id, 0, 0, 1), T0));
        assertEquals(was, RULES.xp(v));
    }

    /** All that was paid within the first minute, then half of it, rounded down: for buildings, troops and land. */
    @Test
    void afterAMinuteHalfOfThePriceIsLost() {
        for (long later : new long[] {59_999, 60_000}) {
            fresh();
            rich();
            era(3);
            stand(v, "farm", 2);
            RULES.apply(v, act("upgrade", "", get("farm").id, 0, 0, 1), T0);
            get("farm").job.paid.put("gold", 777L);
            get("farm").job.endsAt = T0 + 600_000;
            v.study = new Village.Study();
            v.study.unit = "soldier";
            v.study.startedAt = T0;
            v.study.endsAt = T0 + 600_000;
            v.study.paid.put("gold", 100L);
            Village.Clearing c = new Village.Clearing();
            c.plot = 18;
            c.startedAt = T0;
            c.endsAt = T0 + 600_000;
            c.paid.put("gold", 40L);
            v.clearings.add(c);
            v.resources.put("gold", 0L);
            for (String what : List.of("cancel", "cancelStudy", "cancelLand")) {
                assertEquals("OK", RULES.apply(v, act(what, "", get("farm").id, what.equals("cancelLand") ? 18 : 0, 0, 1), T0 + later), what);
            }
            assertEquals(later < 60_000 ? 777 + 100 + 40 : 388 + 50 + 20, v.amount("gold"));
        }
    }

    /** The level of the Blacksmith opens the troops of the Barracks; the Factory and the Airstrip open their own. */
    @Test
    void whoOpensWhichTroops() {
        for (Content.UnitDef u : CONTENT.units) {
            if (u.trainable) {
                assertEquals(u.facility.equals("barracks") ? "blacksmith" : u.facility, RULES.teacherOf(u), u.id);
                Village town = Village.create(CONTENT, T0);
                town.buildings.get(0).level = CONTENT.eras.size();
                assertEquals(u.era == 1, RULES.allows(town, u), u.id);
                Village.Building b = new Village.Building();
                b.type = RULES.teacherOf(u);
                b.level = Math.max(1, u.at(1).researchLevel);
                town.buildings.add(b);
                assertTrue(RULES.allows(town, u), u.id);
                assertEquals(u.era == 1 || !b.type.equals("blacksmith"), RULES.knows(town, u), u.id + " comes with the level of its own house, or is studied");
                town.unitLevels.put(u.id, 1);
                assertTrue(RULES.knows(town, u), u.id);
                assertEquals(b.level, RULES.researchLevel(town, b.type), u.id);
                assertTrue(u.era == 1 || CONTENT.building(b.type).at(b.level).era <= u.era, u.id + " can be had in its age");
                b.level--;
                assertEquals(u.era == 1, RULES.allows(town, u), u.id);
            }
        }
        assertEquals(List.of(1, 2, 3), Stream.of("archer", "rangedcav", "cavalry").map(id -> CONTENT.unit(id).era - 1).toList(), "Slinger, Horse Raider, Horseman: Blacksmith 1, 2, 3");
    }

    @Test
    void wallsRiseTogether() {
        era(3);
        rich();
        for (int i = 0; i < 6; i++) {
            assertEquals("OK", RULES.apply(v, place("wall", 21 + i, 15), T0));
        }
        long held = v.amount("gold");
        long each = CONTENT.building("wall").at(2).cost.get("gold");
        int id = get("wall").id;
        assertEquals("OK", RULES.apply(v, act("upgrade", "", id, 0, 0, 4), T0));
        assertEquals(held - 4 * each, v.amount("gold"));
        assertEquals(4, v.buildings.stream().filter(b -> b.type.equals("wall") && b.level == 2).count());
        assertEquals("ERA_REQUIRED", RULES.apply(v, act("upgrade", "", id, 0, 0, 99), T0));
        int low = v.buildings.stream().filter(b -> b.type.equals("wall") && b.level == 1).findFirst().orElseThrow().id;
        v.resources.put("gold", 2 * each - 1);
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("upgrade", "", low, 0, 0, 99), T0));
        v.resources.put("gold", 2 * each);
        assertEquals("OK", RULES.apply(v, act("upgrade", "", low, 0, 0, 99), T0));
        assertEquals(0, v.amount("gold"));
    }

    /** Walls, Gates and Bastions take just as much food instead of gold; what makes food go further helps with it, and Crowns make up for the food that is missing. */
    @Test
    void wallsTakeFoodAsWell() {
        for (Content.BuildingDef def : CONTENT.buildings) {
            for (Content.BuildingLevel l : def.levels) {
                Map<String, Long> usual = new TreeMap<>(l.cost);
                if (def.is("wall") && (!def.id.equals("bastion") || l != def.at(1))) { // the first Bastion has only the one price
                    usual.put("food", usual.remove("gold"));
                    assertEquals(usual, l.otherCost, def.id);
                } else {
                    assertTrue(l.otherCost.isEmpty(), def.id);
                }
            }
        }
        era(3);
        rich();
        for (int i = 0; i < 6; i++) {
            assertEquals("OK", RULES.apply(v, place("wall", 21 + i, 15), T0));
        }
        long food = v.amount("food");
        long gold = v.amount("gold");
        long each = CONTENT.building("wall").at(2).cost.get("gold");
        assertEquals(1_000_000 - 6 * CONTENT.building("wall").at(1).cost.get("gold"), gold, "a new piece is paid in gold");
        assertEquals(1_000_000, food);
        int first = get("wall").id;
        assertEquals("OK", RULES.apply(v, act("upgrade", "food", first, 0, 0, 1), T0));
        assertEquals("OK", RULES.apply(v, act("upgrade", "food", first + 1, 0, 0, 3), T0));
        assertEquals(food - 4 * each, v.amount("food"));
        assertEquals(gold, v.amount("gold"));
        stand(v, "tower", 1);
        assertEquals("BAD_REQUEST", RULES.apply(v, act("upgrade", "food", get("tower").id, 0, 0, 1), T0), "nothing else does");
        v.learned.put("tech-compartmentalizedproduction", 2); // 5 % less food for buildings, and nothing else yet
        assertEquals(Map.of("food", each - each / 20), RULES.otherPrice(v, CONTENT.building("wall"), 2));
        assertEquals(Map.of("gold", each), RULES.buildPrice(v, CONTENT.building("wall"), 2));
        v.resources.put("food", each - each / 20 - 1);
        Action a = act("upgrade", "food", first + 4, 0, 0, 1);
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0));
        a.crowns = true;
        assertEquals("OK", RULES.apply(v, a, T0));
        assertEquals(List.of(0L, gold, 9_999L), List.of(v.amount("food"), v.amount("gold"), v.amount("crowns")));
    }

    /** Whoever has chosen pieces of a wall raises just those, for one price; Crowns make up for what is missing of the whole. */
    @Test
    void chosenWallsAreRaisedTogether() {
        era(3);
        rich();
        for (int i = 0; i < 6; i++) {
            assertEquals("OK", RULES.apply(v, place("wall", 21 + i, 15), T0));
        }
        int first = get("wall").id;
        long lacks = 500;
        long crowns = v.amount("crowns") - RULES.haste.worth(v, Map.of("food", lacks));
        v.resources.put("food", 3 * CONTENT.building("wall").at(2).cost.get("gold") - lacks);
        Action a = act("upgrade", "food", first + 1, 0, 0, 3);
        a.item = first + 3 + "," + (first + 5);
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0));
        a.crowns = true;
        assertEquals("OK", RULES.apply(v, a, T0));
        assertEquals(List.of(1, 2, 1, 2, 1, 2), v.buildings.stream().filter(b -> b.type.equals("wall")).map(b -> b.level).toList());
        assertEquals(List.of(0L, crowns), List.of(v.amount("food"), v.amount("crowns")));
    }

    /** They may have been put up a moment ago. Then below zero stands the number the device has given to each, and here it may have another one, or be nobody at all. */
    @Test
    void wallsThatAreHardlyThereAreRaisedTogether() {
        era(3);
        rich();
        for (int i = 0; i < 4; i++) {
            assertEquals("OK", RULES.apply(v, place("wall", 21 + i, 15), T0));
        }
        List<Integer> ids = v.buildings.stream().filter(b -> b.type.equals("wall")).map(b -> b.id).toList();
        v.numbered = new TreeMap<>(Map.of(7_001, ids.get(1), 7_002, ids.get(2), ids.get(3), VillageRules.NOBODY));
        Action a = act("upgrade", "", -7_001, 0, 0, 4);
        a.item = ids.get(0) + ",-7002,-" + ids.get(3);
        assertEquals("OK", RULES.apply(v, a, T0));
        assertEquals(List.of(2, 2, 2, 1), v.buildings.stream().filter(b -> b.type.equals("wall")).map(b -> b.level).toList());
        v.numbered = null;
        era(4);
        a = act("upgrade", "", ids.get(0), 0, 0, 4);
        a.item = "nobody,-" + ids.get(1) + ",7;";
        assertEquals("OK", RULES.apply(v, a, T0), "what cannot be read names nobody");
        assertEquals(List.of(3, 3, 2, 1), v.buildings.stream().filter(b -> b.type.equals("wall")).map(b -> b.level).toList());
    }

    /** A quest is done once; what begins anew are the daily goals. */
    @Test
    void warSpoilsWaitUntilThereIsRoom() {
        assertEquals("NOTHING_THERE", RULES.apply(v, act("fetch", "", 0, 0, 0, 1), T0));
        v.warLoot.put("gold", 5_000L);
        v.resources.put("gold", 700L);
        assertEquals("OK", RULES.apply(v, act("fetch", "", 0, 0, 0, 1), T0));
        assertEquals(1_000, v.amount("gold"));
        assertEquals(4_700, v.warLoot.get("gold"));
        assertEquals("STORAGE_FULL", RULES.apply(v, act("fetch", "", 0, 0, 0, 1), T0));
        v.resources.put("gold", 0L);
        v.warLoot.put("gold", 100L);
        assertEquals("OK", RULES.apply(v, act("fetch", "", 0, 0, 0, 1), T0));
        assertTrue(v.warLoot.isEmpty());
    }

    /** The Alliance Gate has room for so many Rubies. What comes on top of that is lost, or stays in the Command Post; but nobody loses what they have already. */
    @Test
    void theAllianceGateKeepsTheRubies() {
        era(16);
        assertEquals(2_700, RULES.storage(v, "rubies"), "before there is one");
        Village.Building gate = stand(v, "alliancegate", 1);
        List<Long> room = new ArrayList<>();
        for (; gate.level < CONTENT.building("alliancegate").levels.size(); gate.level++) {
            room.add(RULES.storage(v, "rubies"));
        }
        room.add(RULES.storage(v, "rubies"));
        assertEquals(List.of(2_700L, 2_835L, 2_970L, 3_105L, 3_240L, 3_375L, 3_510L, 3_645L, 3_780L, 3_915L, 4_050L), room);
        v.resources.put("rubies", 4_000L);
        v.warLoot.put("rubies", 80L);
        assertEquals("OK", RULES.apply(v, act("fetch", "", 0, 0, 0, 1), T0));
        assertEquals(List.of(4_050L, 30L), List.of(v.amount("rubies"), v.warLoot.get("rubies")));
        v.resources.put("rubies", 9_000L); // from the time without a limit
        assertEquals("STORAGE_FULL", RULES.apply(v, act("fetch", "", 0, 0, 0, 1), T0));
        assertEquals(Map.of("rubies", 5L), RULES.goods.spills(v, Map.of("rubies", 5L, "crowns", 5L)), "whoever asks before is told");
        RULES.stock(v, "rubies", 5);
        assertEquals(9_000, v.amount("rubies"));
    }

    // ---------------------------------------------------------------- parity with C#

    public static final class Run {
        /** The town it begins with. */
        public Village start;
        public List<Step> steps;
    }

    /** A rich town of the fourth era, where a nation can be chosen and changed. */
    static Village grown() {
        return grown(6);
    }

    static Village grown(int era) {
        Village v = Village.create(CONTENT, T0);
        v.buildings.get(0).level = era;
        for (int plot = 0; plot < 69; plot++) { // as many as there can be
            v.land.add(plot);
        }
        for (String store : List.of("mill", "market", "oilrefinery", "farm")) { // the Town Center alone keeps next to nothing
            stand(v, store);
        }
        v.warLoot.put("food", 5_000_000L);
        v.warLoot.put("oil", 7L);
        for (Content.NamedDef r : CONTENT.resources) {
            v.resources.put(r.id, 90_000_000L);
        }
        v.resources.put("food", 0L); // so that there is room to fetch some
        for (Content.CurrencyDef c : CONTENT.currencies) {
            v.resources.put(c.id, 2_000L);
        }
        return v;
    }

    /** The same with every house of growth, as far as its age allows. */
    public static Village developed(int era) {
        Village v = grown(era);
        v.luck = 77 + era;
        for (String house : List.of("blacksmith", "library", "councilchambers", "castle", "university", "museum", "manufactory", "dock", "stronghold", "alliancegate", "commandpost", "parliament", "embassy", "mercenarycamp")) {
            stand(v, house);
        }
        for (int i = 0; i < 2; i++) {
            stand(v, "house"); // enough people for the hardest lesson
        }
        v.resources.put("fragments", 60_000L);
        CONTENT.manufactory.materials.forEach(m -> v.resources.put(m.id, 60_000L));
        CONTENT.units.stream().filter(u -> u.trainable && u.era <= era).forEach(u -> v.unitLevels.put(u.id, Math.max(1, u.top(era) - 2))); // munitions ask for troops that know something
        return v;
    }

    public static Village.Building stand(Village v, String house) {
        Content.BuildingDef d = CONTENT.building(house);
        int level = 0;
        while (level < d.levels.size() && d.at(level + 1).era <= RULES.era(v)) {
            level++;
        }
        return level == 0 ? null : stand(v, house, level);
    }

    /** Something of everything that lies outside the walls: laws, ranks, blessings, trade goods. */
    static Village busy(int era) {
        Village v = developed(era);
        for (int i = 0; i < CONTENT.laws.laws.size(); i++) {
            v.laws.put(CONTENT.laws.laws.get(i).id, i % (CONTENT.laws.most + 1));
        }
        v.rank = 3;
        v.allianceRank = 2;
        v.allianceLevel = 3;
        for (Content.ItemDef i : CONTENT.items) {
            v.bag.put(i.id, 4);
        }
        v.bag.remove(CONTENT.events.passItem);
        v.league = 12;
        stand(v, Command.DRONES);
        v.fuelled = true;
        v.commanders.put("ripley", 30);
        RULES.settle(v, T0);
        RULES.daily.goals(era).forEach(g -> v.count(g.stat, RULES.daily.target(v, g))); // as if battles had been fought today
        RULES.daily.strike(v, T0);
        RULES.daily.struck(v, CONTENT.daily.strikes.starsMost);
        return v;
    }

    /** Building it on the first place that is free. */
    static Action spot(Village v, String type) {
        for (int at = 0; at < 60 * 60; at++) {
            if (RULES.free(v, CONTENT.building(type), 0, at % 60, at / 60, -1)) {
                return place(type, at % 60, at / 60);
            }
        }
        throw new AssertionError("no room for " + type);
    }

    static Village.Building stand(Village v, String type, int level) {
        for (int at = 0; at < 60 * 60; at++) {
            if (RULES.free(v, CONTENT.building(type), 0, at % 60, at / 60, -1)) {
                Village.Building b = new Village.Building();
                b.id = v.nextId++;
                b.type = type;
                b.level = level;
                b.x = at % 60;
                b.y = at / 60;
                b.since = T0;
                v.buildings.add(b);
                return b;
            }
        }
        throw new AssertionError("no room for " + type);
    }

    /** A town with everything that lives on its land. */
    static Village living(int era) {
        Village v = busy(era);
        for (String house : List.of("temple", "storehouse", "vault", "archive", "barracks", Growth.PENTAGON)) {
            stand(v, house);
        }
        v.lost.put("soldier", 5);
        v.resources.put("gold", RULES.storage(v, "gold") / 2); // room for tolls
        CONTENT.currencies.stream().filter(c -> c.good).forEach(c -> v.resources.put(c.id, 0L)); // and for trade goods
        v.resources.put("crowns", 9_000L);
        for (int day = 2; day < 5; day++) { // and Supply Drops of events, which vanish after a while
            RULES.emissary.send(v, "event-" + day, CONTENT.events.list.get(0).drops, T0 + day * 24 * 3_600_000L, T0);
        }
        return v;
    }

    /** Two upgrades at once, and a general who still recovers: whoever does not want to wait for them pays. */
    private static Village impatient(Village v) {
        v.desks.add(VillageRules.BLACKSMITH);
        v.study = upgrade("soldier", 12);
        v.secondStudy = upgrade("archer", 20);
        Village.General alexander = v.generals.computeIfAbsent("alexander", g -> new Village.General());
        alexander.level = Math.max(1, alexander.level);
        alexander.restUntil = T0 + 30 * 24 * 3_600_000L;
        stand(v, "eiffeltower");
        return v;
    }

    private static Village.Study upgrade(String unit, int days) {
        Village.Study s = new Village.Study();
        s.unit = unit;
        s.startedAt = T0;
        s.endsAt = T0 + days * 24 * 3_600_000L;
        s.paid.put("food", 1_000L);
        return s;
    }

    /** A newcomer with rich and learned parents, who grows up from one age to the next, and has just bought a first house. */
    static Village young() {
        Village v = Village.create(CONTENT, T0);
        v.buildings.get(0).level = 2;
        v.luck = 21;
        for (String r : List.of("food", "gold", "oil", "crowns")) {
            v.resources.put(r, 90_000_000L);
        }
        for (Content.SubjectDef s : CONTENT.growth.subjects) {
            v.learned.put(s.id, 3);
        }
        assertEquals(VillageRules.OK, RULES.apply(v, place("house", 25, 30), T0));
        return v;
    }

    /** Roads, trees, game, blessings, shipments, the Vault, and Crowns for everything. */
    private static Action onTheLand(Village v, Random random) {
        Village.Building b = any(random, v.buildings);
        List<String> works = new ArrayList<>(List.of("building", "land", "paving", "study", "study+", "queue:barracks", "queue:waracademy"));
        v.generals.keySet().forEach(g -> works.add("rest:" + g));
        works.addAll(v.lessons.keySet());
        List<Village.Building> yards = v.buildings.stream().filter(x -> CONTENT.building(x.type).is(Land.YARD)).toList();
        Village.Building yard = yards.isEmpty() ? b : any(random, yards);
        Action a;
        switch (random.nextInt(24)) {
            case 0:
            case 1:
            case 2:
            case 3: // on from a road or from the Town Center
                Village.Building from = random.nextInt(4) == 0 || yard == b ? v.buildings.get(0) : yard;
                int size = CONTENT.building(from.type).size;
                boolean side = random.nextBoolean();
                int along = random.nextInt(size);
                int off = random.nextBoolean() ? -1 : size;
                return place("road", from.x + (side ? off : along), from.y + (side ? along : off));
            case 4:
                return act("upgrade", "", yard.id, 0, 0, 1);
            case 5:
                return act(random.nextInt(3) == 0 ? "raze" : "cancel", "", yard.id, 0, 0, 1);
            case 6:
            case 7:
                return act("toll", "", 0, 0, 0, 1);
            case 8:
            case 9:
            case 10:
            case 11:
                return act("work", "", 0, v.things.isEmpty() ? 7 : any(random, v.things).id, 0, 1);
            case 12:
                return act("work", "", yard.id, 0, 0, 1);
            case 13:
                return place(random.nextBoolean() ? "fruittree" : "goldmine", 8 + random.nextInt(38), 8 + random.nextInt(38));
            case 14:
                return act("bless", any(random, CONTENT.items).id, 0, 0, 0, 1);
            case 15:
                return act("buyGoods", "", 0, random.nextInt(4) - 1, 0, 1);
            case 16:
                List<Village.Building> stores = v.buildings.stream().filter(x -> !RULES.depot.shipsWhat(x).isEmpty()).toList();
                return act("ship", any(random, CONTENT.currencies).id, stores.isEmpty() ? b.id : any(random, stores).id, 0, 0, 1);
            case 17:
                return random.nextBoolean() ? act("deposit", any(random, List.of("food", "gold", "oil", "silk")), 0, 0, 0, random.nextInt(110)) : act("withdraw", "", 0, 0, 0, 1);
            case 18:
                List<Village.Building> sites = v.buildings.stream().filter(x -> x.job != null).toList();
                return act("finish", any(random, works), sites.isEmpty() ? b.id : any(random, sites).id, 0, 0, 1);
            case 19:
                List<Village.Building> busy = v.buildings.stream().filter(x -> x.job != null).toList();
                a = act("speed", any(random, works), busy.isEmpty() ? b.id : any(random, busy).id, 0, 0, random.nextInt(4));
                a.item = any(random, CONTENT.items.stream().filter(i -> i.minutes > 0 || random.nextInt(9) == 0).toList()).id;
                return a;
            case 20:
                List<Village.Building> walls = v.buildings.stream().filter(x -> x.type.equals("wall")).toList();
                a = act("use", random.nextBoolean() ? "u-wall" : "u-general", walls.isEmpty() ? b.id : any(random, walls).id, 0, 0, 1);
                a.item = v.generals.isEmpty() ? "" : any(random, new ArrayList<>(v.generals.keySet()));
                return a;
            case 21:
                return random.nextBoolean() ? act("desk", any(random, List.of("library", "university", "castle", "blacksmith")), 0, 0, 0, 1) : act("treaty", "", 0, random.nextInt(5) - 1, 0, 1);
            case 22:
                return act("retrain", "", 0, 0, 0, 1);
            default:
                List<Village.Building> stones = v.buildings.stream().filter(x -> x.type.equals("bastion")).toList();
                b = stones.isEmpty() ? b : any(random, stones);
                a = stones.size() < 2 ? place("bastion", 8 + random.nextInt(38), 8 + random.nextInt(38)) : act("move", "", b.id, b.x, b.y, 1);
                a.turn = random.nextInt(6) - 1;
                return a;
        }
    }

    private static <T> T any(Random random, List<T> list) {
        return list.get(random.nextInt(list.size()));
    }

    private static Action growing(Village v, Random random) {
        int find = v.finds.isEmpty() ? 0 : any(random, v.finds).id;
        String wing = random.nextInt(4) == 0 ? "" : random.nextBoolean() ? "home" : "war";
        List<Village.Find> rare = v.finds.stream().filter(f -> f.until > 0).toList();
        if (!rare.isEmpty() && random.nextInt(4) == 0) { // it is only offered for a day
            return act("exchange", "", any(random, rare).id, 0, 0, 1);
        }
        List<Village.Find> pieces = v.finds.stream().filter(f -> f.house.equals(Museum.HOUSE)).toList();
        int piece = pieces.isEmpty() || random.nextInt(20) == 0 ? find : any(random, pieces).id;
        List<Content.UnitDef> generals = CONTENT.units.stream().filter(u -> u.general || u.commander).toList();
        switch (random.nextInt(27)) {
            case 21:
            case 22:
                List<Content.ItemDef> parcels = CONTENT.items.stream().filter(i -> i.piece != null && v.bag.containsKey(i.id)).toList();
                return parcels.isEmpty() || random.nextInt(3) > 0 ? act("display", v.finds.stream().anyMatch(f -> f.id == piece && f.wing.isEmpty()) ? RULES.museum.hallOf(v.treasure(piece)) : "", piece, 0, 0, 1)
                        : act("use", any(random, parcels).id, 0, 0, 0, 1);
            case 23:
                List<Village.Find> precious = pieces.stream().filter(RULES.museum::precious).toList();
                int one = precious.isEmpty() ? piece : any(random, precious).id;
                return random.nextBoolean() ? act("display", Museum.SHOWCASE, one, 0, 0, 1) : act("pick", "", one, random.nextInt(4) - 1, 0, 1);
            case 24:
                if (random.nextInt(4) == 0) {
                    return act("arrange", random.nextBoolean() ? "home" : "war", 0, random.nextInt(4), 0, 1);
                }
                return random.nextInt(9) == 0 ? act("extend", "", 0, 0, 0, 1) : act("sell", "", piece, 0, 0, 1);
            case 25:
                return act("museumChest", random.nextInt(4) == 0 ? "crowns" : "hermitage", 0, 0, 0, 1);
            case 26:
                return act("cancelLesson", "museum", 0, 0, 0, 1);
            case 0:
            case 1:
            case 2:
                return act("learn", any(random, CONTENT.growth.subjects).id, 0, 0, 0, 1);
            case 18:
            case 19:
                List<Village.Find> spare = v.finds.stream().filter(f -> f.house.equals(Council.HOUSE) && (f.wing.isEmpty() || random.nextInt(9) == 0)).toList();
                int quality = spare.isEmpty() ? 0 : any(random, spare).rank;
                List<Village.Find> three = spare.stream().filter(f -> f.rank == quality || random.nextInt(40) == 0).toList();
                return three.isEmpty() ? act("milestone", "", 0, 0, 0, 1) : act("fuse", "", any(random, three).id, any(random, three).id, any(random, three).id, 1);
            case 20:
                return switch (random.nextInt(4)) {
                    case 0 -> act("fuseGift", "", 0, 1 + random.nextInt(5), 0, 1);
                    case 1 -> act("welcome", "", 0, 0, 0, 1);
                    case 2 -> act("milestone", "", 0, 0, 0, 1);
                    default -> act("exchange", v.offers.isEmpty() ? "" : any(random, v.offers), v.offers.isEmpty() ? find : v.offerFor, 0, 0, 1);
                };
            case 3:
                return act("learn", any(random, generals).id, 0, 0, 0, 1);
            case 4:
                return random.nextInt(6) > 0 ? act("lead", any(random, generals).id, 0, 0, 0, 1)
                        : act("cancelLesson", any(random, List.of("library", "university", "castle", Command.LESSON)), 0, 0, 0, 1);
            case 5:
            case 6:
                return act("craft", random.nextInt(4) == 0 ? "crowns" : "fragments", 0, 0, 0, random.nextInt(3) == 0 ? 5 : 1);
            case 7:
            case 8:
                return act("invite", any(random, CONTENT.council.recruits).id, 0, 0, 0, random.nextInt(3) == 0 ? 11 : 1);
            case 9:
            case 10:
                return act("seat", wing, find, 0, 0, 1);
            case 11:
                return act("unlock", "", piece, 0, 0, 1);
            case 12:
                return act("levelUp", "", piece, random.nextInt(4) - 1, 0, 1);
            case 13:
                return act("reroll", "", piece, random.nextInt(6) - 1, 0, 1);
            case 14:
                return random.nextInt(3) == 0 ? act("dismiss", "", find, 0, 0, 1) : making(v, random);
            case 15:
                return making(v, random);
            case 16:
                List<Village.Building> wonders = v.buildings.stream().filter(b -> CONTENT.building(b.type).group > 0).toList();
                return act("raze", "", wonders.isEmpty() ? 1 : any(random, wonders).id, 0, 0, 1);
            default:
                List<Content.BuildingDef> all = CONTENT.buildings.stream().filter(b -> b.group > 0).toList();
                return place(any(random, all).id, 8 + random.nextInt(38), 8 + random.nextInt(38));
        }
    }

    /** In the Manufactory: materials, components, munitions and who carries them. */
    private static Action making(Village v, Random random) {
        Content.ManufactoryDef m = CONTENT.manufactory;
        Village.Piece piece = v.pieces.isEmpty() ? null : any(random, v.pieces);
        int one = piece == null ? 0 : piece.id;
        List<String> fits = piece == null ? List.of("soldier") : CONTENT.munition(piece.kind).fits;
        switch (random.nextInt(12)) {
            case 0:
            case 1:
                return act("produce", random.nextInt(8) == 0 ? "" : any(random, m.materials).id, 0, random.nextInt(10) - 1, 0, 1);
            case 2:
                return act("materials", "", 0, random.nextInt(10) - 1, 0, 1);
            case 3:
                return act("buyMaterial", any(random, m.materials).id, 0, 0, 0, random.nextInt(4));
            case 4:
            case 5:
                return act("assemble", any(random, m.components).id, 0, 0, 0, random.nextInt(7));
            case 6:
                return act("cancelAssembly", "", v.assemblies.isEmpty() ? 0 : any(random, v.assemblies).id, 0, 0, 1);
            case 7:
                return random.nextInt(3) == 0 ? act("track", "", 0, 0, 0, 1) : act("track", piece != null && random.nextBoolean() ? piece.kind : any(random, m.munitions).id, random.nextBoolean() ? one : 0, 0, 0, 1);
            case 8:
            case 9:
                return act("forge", any(random, m.munitions).id, random.nextInt(4) == 0 ? 0 : one, 0, 0, 1);
            case 10:
                return random.nextInt(4) == 0 ? act("salvage", "", one, 0, 0, 1) : act("wear", "", one, 0, 0, 1);
            default:
                return act("wear", random.nextInt(9) == 0 ? "archer" : any(random, fits), one, random.nextInt(3), 0, 1);
        }
    }

    /** With what events left behind: puts a building up, fetches something from it, hurries it, takes it down. */
    private static Action given(Village v, Random random) {
        Village.Building b = RULES.eventBuildings.standing(v);
        int dice = random.nextInt(20);
        if (b == null || dice == 0) {
            return place(any(random, CONTENT.events.buildings).id, 8 + random.nextInt(38), 8 + random.nextInt(38));
        }
        return dice < 3 ? act("finish", Haste.SENDING, b.id, 0, 0, 1) : dice == 3 ? act("raze", "", b.id, 0, 0, 1) : act("collect", "", b.id, 0, 0, 1);
    }

    /** Beyond the walls: expeditions, trade, coalitions, blessings, layouts. */
    private static Action abroad(Village v, Random random) {
        String plan = WarBase.nameOf(random.nextInt(8));
        String general = v.generals.isEmpty() || random.nextInt(3) == 0 ? "" : any(random, new ArrayList<>(v.generals.keySet()));
        switch (random.nextInt(27)) {
            case 26:
                return act("detach", random.nextBoolean() ? "soldier" : any(random, CONTENT.units).id, random.nextInt(11) - 1, 0, 0, random.nextInt(9));
            case 25:
            case 24:
                return act("detach", any(random, CONTENT.units.stream().filter(u -> u.trainable).toList()).id, random.nextInt(9), 0, 0, random.nextInt(30));
            case 23:
                List<String> leaders = new ArrayList<>(v.commanders.keySet());
                leaders.addAll(v.generals.keySet());
                return random.nextInt(4) == 0 ? act("station", general, 0, 0, 0, 1)
                        : act("appoint", leaders.isEmpty() || random.nextInt(4) == 0 ? "" : any(random, leaders), random.nextInt(10), 0, 0, 1);
            case 22:
                return act("loadout", "", 0, random.nextInt(5) - 1, 0, 1);
            case 21:
            case 20:
                return act("direct", random.nextInt(3) == 0 ? "" : any(random, CONTENT.drones.directives).id, 0, random.nextInt(7), 0, 1);
            case 19:
                return act("goalChest", "", 0, 0, 0, 1);
            case 18:
                return act("moreStrikes", "", 0, 0, 0, 1);
            case 17:
                return act("strikeChest", "", 0, 0, 0, 1);
            case 16:
                return act("boat", "", 0, random.nextInt(5), 0, 1);
            case 0:
            case 1:
            case 2:
                return act("sail", general, 0, random.nextInt(4), 0, 1);
            case 3:
            case 4:
                return act("unload", "", 0, random.nextInt(3), 0, 1);
            case 5:
                return act("nextOffer", "", 0, random.nextInt(4), 0, 1);
            case 6:
                return act("use", any(random, CONTENT.items).id, 0, 0, 0, 1);
            case 7:
                return act("trade", any(random, CONTENT.merchant.offers).id, 0, 0, 0, 1);
            case 8:
                return act("form", any(random, CONTENT.coalitions).id, 0, 0, 0, 1);
            case 9:
                return act("study", any(random, CONTENT.coalitions).id, 0, 0, 0, 1);
            case 10:
            case 11:
            case 12:
                return act("plan", plan, any(random, v.buildings).id, 8 + random.nextInt(38), 8 + random.nextInt(38), random.nextInt(4));
            case 13:
                return act(random.nextInt(4) == 0 ? "clearPlan" : "copyPlan", plan, 0, random.nextInt(9) - 1, 0, 1);
            default:
                return act(random.nextBoolean() ? "usePlan" : "copyPlan", plan, 0, 0, 0, 1);
        }
    }

    static Run run(Village start, long seed, int steps) {
        try {
            Run r = new Run();
            r.start = Golden.JSON.readValue(Golden.JSON.writeValueAsString(start), Village.class);
            r.steps = play(start, seed, steps);
            return r;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    public static final class Step {
        public long now;
        public Action action;
        public String code;
        public String digest;
    }

    /** A restless player who tries everything, sensible or not. */
    static List<Step> play(Village v, long seed, int steps) {
        Random random = new Random(seed);
        Random numbers = new Random(-seed);
        Random errands = new Random(seed * 3);
        List<Step> log = new ArrayList<>();
        List<Integer> named = new ArrayList<>();
        v.numbered = new TreeMap<>();
        long now = T0;
        for (int n = 0; n < steps; n++) {
            now += random.nextInt(10) == 0 ? random.nextInt(9_000_000) : random.nextInt(60_000);
            Village.Building any = v.buildings.get(random.nextInt(v.buildings.size()));
            int dice = random.nextInt(100);
            Action a;
            Step last = log.isEmpty() ? null : log.get(log.size() - 1);
            if (last != null && last.action.type.equals("train") && last.code.equals("OK") && random.nextInt(3) == 0) {
                now = last.now + 1_000;
                a = act("untrain", CONTENT.unit(last.action.target) != null ? "barracks" : "waracademy", 0, 0, 0, 1 + random.nextInt(3));
            } else if (v.things.stream().anyMatch(t -> !t.brings.isEmpty()) && random.nextInt(8) == 0) {
                a = act("work", "", 0, v.things.stream().filter(t -> !t.brings.isEmpty()).findFirst().orElseThrow().id, 0, 1);
            } else if (RULES.achievements.waiting(v) > 0 && random.nextInt(9) == 0) {
                a = act("achieve", CONTENT.achievements.stream().filter(d -> RULES.achievements.ready(v, d)).findFirst().orElseThrow().id, 0, 0, 0, 1);
            } else if (RULES.daily.chestReady(v) && random.nextInt(9) == 0) {
                a = act("goalChest", "", 0, 0, 0, 1);
            } else if (v.bag.containsKey("e-safehouse") && random.nextInt(25) == 0) {
                a = given(v, random);
            } else if (RULES.standing(v, Depot.TEMPLE) && random.nextInt(2) == 0) {
                a = onTheLand(v, random);
                a.crowns = random.nextInt(4) == 0;
            } else if (v.luck != 0 && random.nextInt(3) == 0) {
                a = v.laws.isEmpty() || random.nextInt(3) > 0 ? growing(v, random) : abroad(v, random);
            } else if (dice < 45) {
                a = act("collect", "", any.id, 0, 0, 1);
            } else if (dice < 58) {
                a = act("upgrade", "", random.nextInt(3) == 0 ? 1 : any.id, 0, 0, random.nextInt(4) == 0 ? 5 : 1);
            } else if (dice < 76) {
                a = place(CONTENT.buildings.get(random.nextInt(CONTENT.buildings.size())).id, 8 + random.nextInt(38), 8 + random.nextInt(38));
            } else if (dice < 84) {
                int k = random.nextInt(CONTENT.units.size() + CONTENT.tactics.size());
                String item = k < CONTENT.units.size() ? CONTENT.units.get(k).id
                        : CONTENT.tactics.get(k - CONTENT.units.size()).id;
                a = act("train", item, 0, 0, 0, 1 + random.nextInt(4));
            } else if (dice < 86) {
                a = act("untrain", random.nextBoolean() ? "barracks" : "waracademy", 0, random.nextInt(3), 0, 1 + random.nextInt(3));
            } else if (dice < 88) {
                a = act("study", CONTENT.units.get(random.nextInt(CONTENT.units.size())).id, 0, 0, 0, 1);
            } else if (dice < 89) {
                a = act(RULES.studied(v, now) ? "claimStudy" : "cancelStudy", v.secondStudy != null && random.nextBoolean() ? v.secondStudy.unit : "", 0, 0, 0, 1);
            } else if (dice < 91 && random.nextInt(4) == 0) {
                a = random.nextInt(5) == 0 ? act("cancelLand", "", 0, v.clearings.isEmpty() ? 3 : v.clearings.get(0).plot, 0, 1) : act("fetch", "", 0, 0, 0, 1);
            } else if (dice < 91 && random.nextInt(2) == 0) {
                a = act("land", "", 0, random.nextInt(66) - 1, 0, 1);
            } else if (dice < 91) {
                a = act("nation", CONTENT.nations.get(random.nextInt(CONTENT.nations.size())).id, 0, 0, 0, 1);
            } else if (dice < 97 && random.nextInt(4) == 0) {
                a = act("claimSides", "", 0, random.nextInt(20), 0, 1);
            } else if (dice < 97) {
                List<Content.QuestDef> open = CONTENT.quests.stream().filter(g -> RULES.agenda.open(v, g)).toList();
                List<Content.QuestDef> among = random.nextInt(3) == 0 || open.isEmpty() ? CONTENT.quests : open;
                a = act("claim", among.get(random.nextInt(among.size())).id, 0, 0, 0, 1);
            } else if (dice < 98) {
                a = act("cancel", "", any.id, 0, 0, 1);
            } else {
                a = act("move", "", any.id, 8 + random.nextInt(38), 8 + random.nextInt(38), 1);
            }
            if (numbers.nextInt(3) == 0) { // as a device has numbered it, which knows some things too few or too many
                a.made = Math.max(0, v.nextId - numbers.nextInt(4) + numbers.nextInt(3));
                a.more = numbers.nextInt(12) == 0 ? numbers.nextInt(12) : 0;
            }
            if (VillageRules.names(a) && a.building > 0 && !named.isEmpty() && numbers.nextInt(20) == 0) { // and it goes on with what it has made
                a.building = -named.get(named.size() - 1 - numbers.nextInt(Math.min(6, named.size())));
            }
            if (a.type.equals("upgrade") && v.at(a.building) != null && CONTENT.building(v.at(a.building).type).is("wall") && errands.nextBoolean()) {
                a.target = VillageRules.FOOD;
            }
            Step s = step(v, a, now);
            log.add(s);
            if (a.type.equals("sail") && s.code.equals("OK") && errands.nextInt(3) > 0) { // the ship comes home for Crowns
                log.add(step(v, act("finish", Haste.VOYAGE, a.x, 0, 0, 1), now));
            }
            Village.Building of = RULES.eventBuildings.standing(v);
            if (of != null && RULES.eventBuildings.readyAt(of) <= now && errands.nextInt(6) == 0) { // whatever the building of an event has
                log.add(step(v, act("collect", "", of.id, 0, 0, 1), now));
            }
            Village.Building tower = v.buildings.stream().filter(b -> b.type.equals("eiffeltower") && RULES.wonders.stands(v, b)).findFirst().orElse(null);
            if (tower != null && RULES.wonders.treatyAt(v, CONTENT.building(tower.type)) <= now) { // peace, whenever it can be had
                log.add(step(v, act("treaty", "", tower.id, 0, 0, 1), now));
            }
            if (a.type.equals("work") && s.code.equals("OK") && errands.nextInt(3) > 0) { // whoever has just set out is brought home for Crowns, or called back
                int out = a.building == 0 ? a.x : a.building;
                log.add(step(v, errands.nextBoolean() ? act("finish", Haste.ERRAND, out, 0, 0, 1) : act("cancelWork", "", out, 0, 0, 1), now));
                if (a.building != 0) { // a tree would rest now
                    log.add(step(v, act("finish", Haste.RIPENING, out, 0, 0, 1), now));
                }
            }
            if (a.made > 0 && (s.code.equals("OK") && a.type.equals("place") || numbers.nextInt(400) == 0)) {
                named.add(a.made + numbers.nextInt(a.more + 1));
            }
        }
        return log;
    }

    private static Step step(Village v, Action a, long now) {
        Step s = new Step();
        s.now = now;
        s.action = a;
        s.code = RULES.apply(v, a, now);
        s.digest = Golden.fnv(v.digest());
        return s;
    }

    @Test
    void goldenPlay() throws Exception {
        File file = Golden.dir().resolve("rules.json").toFile();
        List<Run> runs = List.of(run(Village.create(CONTENT, T0), 11, 2500), run(Village.create(CONTENT, T0), 12, 2500),
                run(Village.create(CONTENT, T0), 13, 2500), run(grown(), 14, 2500), run(developed(18), 15, 4000),
                run(developed(9), 16, 4000), run(busy(7), 17, 4000), run(busy(18), 18, 4000), run(living(7), 19, 4000), run(impatient(living(13)), 20, 4000),
                run(young(), 21, 3000));
        if (Golden.WRITE) {
            Golden.JSON.writeValue(file, runs);
        }
        Run[] golden = Golden.JSON.readValue(file, Run[].class);
        assertEquals(golden.length, runs.size());
        java.util.Set<String> codes = new java.util.TreeSet<>();
        for (int r = 0; r < golden.length; r++) {
            assertEquals(golden[r].steps.size(), runs.get(r).steps.size());
            for (int i = 0; i < golden[r].steps.size(); i++) { // the app plays the file: what was asked for has to be the same as well
                assertEquals(Golden.JSON.writeValueAsString(golden[r].steps.get(i).action), Golden.JSON.writeValueAsString(runs.get(r).steps.get(i).action), "run " + r + " step " + i);
                assertEquals(golden[r].steps.get(i).code, runs.get(r).steps.get(i).code, "run " + r + " step " + i);
                assertEquals(golden[r].steps.get(i).digest, runs.get(r).steps.get(i).digest, "run " + r + " step " + i);
                codes.add(golden[r].steps.get(i).action.type + ":" + golden[r].steps.get(i).code);
            }
        }
        for (String type : List.of("place", "upgrade", "collect", "train", "untrain", "study", "cancelStudy", "claimStudy", "claim", "claimSides", "cancel", "move", "nation", "land", "fetch", "learn", "cancelLesson", "lead", "craft", "arrange", "display", "pick",
                "unlock", "levelUp", "reroll", "sell", "extend", "museumChest", "invite", "fuse", "exchange", "welcome", "milestone", "seat", "dismiss", "forge", "wear", "raze", "sail", "unload", "nextOffer", "use", "trade", "form", "plan", "copyPlan",
                "clearPlan", "usePlan", "goalChest", "achieve", "moreStrikes", "strikeChest", "boat", "detach", "appoint", "station", "loadout", "direct",
                "work", "cancelWork", "toll", "bless", "buyGoods", "ship", "deposit", "withdraw", "finish", "speed", "desk", "treaty", "retrain")) {
            assertTrue(codes.contains(type + ":OK"), "never got through: " + type + " in " + codes);
        }
        assertTrue(runs.stream().anyMatch(r -> r.steps.stream().anyMatch(s -> s.code.equals("OK") && s.action.type.equals("train") && s.action.target.startsWith("h-"))), "nobody hired mercenaries");
        for (String work : List.of("study+", "rest:alexander", Haste.ERRAND, Haste.RIPENING, Haste.VOYAGE)) {
            assertTrue(runs.stream().anyMatch(r -> r.steps.stream().anyMatch(s -> s.code.equals("OK") && s.action.target.equals(work))), "nobody paid for " + work);
        }
        assertTrue(runs.stream().anyMatch(r -> r.steps.stream().anyMatch(s -> s.code.equals("OK") && s.action.type.equals("upgrade") && s.action.target.equals(VillageRules.FOOD))), "no wall was paid for in food");
        assertTrue(runs.stream().anyMatch(r -> r.steps.stream().anyMatch(s -> s.code.equals("OK") && s.action.type.equals("treaty") && s.action.building > 0)), "the Eiffel Tower started no peace");
        Village lives = living(13);
        play(lives, 20, 4000);
        assertTrue(lives.stats.getOrDefault("fetched", 0L) > 5, "somebody fetched something from the buildings of an event");
        Village grown = young();
        play(grown, 21, 3000);
        assertTrue(RULES.era(grown) > 4 && grown.envoys > 5 && RULES.guestRoom(grown) > 0, "the newcomer got to age " + RULES.era(grown) + " and met " + grown.envoys + " Emissaries");
    }
}
