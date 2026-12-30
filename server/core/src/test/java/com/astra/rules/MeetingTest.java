package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where two parts of the game meet: a second place for lessons and what counts or helps them, a general who learns and sails, a find and the room for it. */
class MeetingTest {
    private static final long HOUR = 3_600_000L;

    private Village v;

    @BeforeEach
    void town() {
        v = developed(12);
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 90_000_000L));
        v.resources.put("crowns", 50_000L);
        v.resources.put("supplies", 90_000L);
        for (int i = 0; i < 4; i++) {
            stand(v, "house");
        }
        RULES.settle(v, T0);
    }

    private String run(String type, String target, int building, int x, long now) {
        return RULES.apply(v, act(type, target, building, x, 0, 1), now);
    }

    private void ok(String type, String target, int building, int x, long now) {
        assertEquals("OK", run(type, target, building, x, now), type + " " + target);
    }

    private Village.Building house(String type) {
        return v.buildings.stream().filter(b -> b.type.equals(type)).findFirst().orElseThrow();
    }

    private List<String> subjects(String school) {
        return CONTENT.growth.subjects.stream().filter(s -> s.school.equals(school) && s.roots.isEmpty() && RULES.growth.lessonGate(v, s.id).equals("OK")).map(s -> s.id).toList();
    }

    @Test
    void bothPlacesOfTheLibraryCountAndCanBeHelped() {
        v.desks.add("library");
        v.laws.put("l-helplibrary", 5);
        List<String> two = subjects("library");
        ok("learn", two.get(0), 0, 0, T0);
        ok("learn", two.get(1), 0, 0, T0);
        assertEquals(two.get(0), RULES.laws.lesson(v, "library").subject);
        long first = v.lessons.get("library").endsAt, second = v.lessons.get("library+").endsAt;
        assertEquals(second, RULES.laws.endOf(v, "library", 0, two.get(1), 1));
        RULES.laws.shorten(v, "library", 0, two.get(1), 1_000, T0);
        assertEquals(first, v.lessons.get("library").endsAt, "the other one is left alone");
        assertEquals(second - 1_000, v.lessons.get("library+").endsAt);
        ok("cancelLesson", "library", 0, 0, T0);
        assertEquals("OK", RULES.laws.helpGate(v, "library", 0, T0), "somebody still learns");
        assertEquals(second - 1_000, RULES.laws.workEnds(v, "library", 0));
        assertEquals(0, RULES.laws.endOf(v, "library", 0, two.get(0), 1), "that one was called off");
        ok("learn", two.get(0), 0, 0, T0);
        RULES.settle(v, T0 + 400L * 24 * HOUR);
        assertEquals(2, v.stats.get("learned"));
        assertEquals(2, v.stats.get("library"));
    }

    @Test
    void onlyBlacksmithAndDockFinishBeforeTheyAreRaised() {
        Village.Building library = house("library"), castle = house("castle"), smithy = house("blacksmith"), dock = house("dock");
        for (Village.Building b : List.of(library, castle, smithy, dock)) { // so that there is a next level
            b.level--;
        }
        List<String> two = subjects("library");
        ok("learn", two.get(0), 0, 0, T0);
        ok("upgrade", "", library.id, 0, T0);
        ok("cancelLesson", "library", 0, 0, T0);
        ok("learn", two.get(1), 0, 0, T0); // and somebody can begin there in the meantime
        RULES.settle(v, T0 + 400L * 24 * HOUR);
        assertEquals(1, RULES.growth.levelOf(v, two.get(1)));
        assertEquals(12, library.level);

        long now = T0 + 400L * 24 * HOUR;
        String unit = CONTENT.units.stream().filter(u -> u.trainable && RULES.growth.levelOf(v, u.id) == 0 && v.unitLevel(u.id) < u.top(12)).findFirst().orElseThrow().id;
        ok("study", unit, 0, 0, now);
        assertEquals("BUSY", run("upgrade", "", smithy.id, 0, now));
        assertTrue(RULES.advisor.tips(v, now).stream().noneMatch(t -> t.def.id.equals("blacksmith")), "and nobody is told to");
        now = v.study.endsAt;
        assertTrue(RULES.advisor.tips(v, now).stream().anyMatch(t -> t.def.id.equals("blacksmith")));
        ok("upgrade", "", smithy.id, 0, now); // what is done need not be taken over first

        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").level = 1;
        ok("sail", "alexander", 0, 0, now);
        ok("upgrade", "", castle.id, 0, now);
        assertEquals("BUSY", run("upgrade", "", dock.id, 0, now));
        now = v.voyages.get(0).endsAt;
        ok("upgrade", "", dock.id, 0, now);
        ok("unload", "", 0, 0, now); // the cargo waits, and can be taken at any time
    }

    @Test
    void aHouseThatIsRaisedTakesNothingNew() {
        v = developed(16);
        for (String more : List.of("temple", "vault", "waracademy", "dronefactory")) {
            stand(v, more);
        }
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 90_000_000L));
        CONTENT.items.stream().filter(i -> i.temple > 0).forEach(i -> i.price.forEach((good, n) -> v.resources.put(good, 1_000L)));
        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").level = 2;
        v.leader = "alexander";
        RULES.settle(v, T0);
        String unit = CONTENT.units.stream().filter(u -> u.trainable && v.unitLevel(u.id) < u.top(16)).findFirst().orElseThrow().id;
        String coalition = CONTENT.coalitions.get(0).id;
        String hired = CONTENT.tactics.stream().filter(t -> t.facility.equals("mercenarycamp") && t.era <= 16 && t.houseTo >= RULES.facilityLevel(v, "mercenarycamp")).findFirst().orElseThrow().id;
        String flies = CONTENT.units.stream().filter(u -> u.trainable && u.facility.equals("airstrip")).findFirst().orElseThrow().id;
        Map<String, List<Action>> shut = Map.of(
            "blacksmith", List.of(act("study", unit, 0, 0, 0, 1), act("study", coalition, 0, 0, 0, 1)),
            "waracademy", List.of(act("train", "firstaid", 0, 0, 0, 1)),
            "mercenarycamp", List.of(act("train", hired, 0, 0, 0, 1)),
            "castle", List.of(act("train", "alexander", 0, 0, 0, 1)),
            "dronefactory", List.of(act("train", Command.DRONES, 0, 0, 0, 1)),
            "embassy", List.of(act("form", coalition, 0, 0, 0, 1)),
            "temple", List.of(act("bless", "b-gathering", 0, 0, 0, 1)),
            "vault", List.of(act("deposit", "food", 0, 0, 0, 100)),
            "dock", List.of(act("sail", "", 0, 0, 0, 1), act("nextOffer", "", 0, 0, 0, 1)));
        Map<String, List<Action>> open = Map.of(
            "library", List.of(act("learn", subjects("library").get(0), 0, 0, 0, 1)),
            "university", List.of(act("learn", subjects("university").get(0), 0, 0, 0, 1)),
            "waracademy", List.of(act("learn", "firstaid", 0, 0, 0, 1)),
            "castle", List.of(act("learn", "alexander", 0, 0, 0, 1)),
            "barracks", List.of(act("train", unit, 0, 0, 0, 1)),
            "airstrip", List.of(act("train", flies, 0, 0, 0, 1)),
            "manufactory", List.of(act("produce", CONTENT.manufactory.materials.get(0).id, 0, 0, 0, 1)));
        stand(v, "barracks");
        stand(v, "airstrip");
        shut.forEach((house, all) -> all.forEach(a -> begun(house, a, "BUSY")));
        open.forEach((house, all) -> all.forEach(a -> begun(house, a, "OK")));
    }

    /** What this action says while its house stands, and while it is raised. */
    private void begun(String house, Action a, String raised) {
        for (boolean job : new boolean[] {false, true}) {
            Village copy = LandTest.copy(v);
            if (job) {
                copy.buildings.stream().filter(b -> b.type.equals(house)).forEach(b -> {
                    b.job = new Village.Job();
                    b.job.endsAt = T0 + HOUR;
                });
            }
            assertEquals(job ? raised : "OK", RULES.apply(copy, a, T0), house + " " + a.type + " " + a.target);
        }
    }

    @Test
    void theLostWaitForTheHouseThatTrainsThem() {
        stand(v, "barracks");
        stand(v, "waracademy").job = new Village.Job();
        house("waracademy").job.endsAt = T0 + HOUR;
        v.stock.clear();
        v.lost.put("firstaid", 1);
        assertEquals("BUSY", run("retrain", "", 0, 0, T0));
        v.lost.put("soldier", 2);
        assertEquals(Map.of("soldier", 2), RULES.haste.replacements(v), "the Barracks go on");
        v.bag.put("b-retrain-1", 1);
        ok("use", "b-retrain-1", 0, 0, T0);
        ok("retrain", "", 0, 0, T0);
        assertEquals(Map.of("firstaid", 1, "soldier", 2), v.stock, "with this blessing nobody has to train them");
    }

    /** Towns could raise the Blacksmith while somebody was at work there, and whatever is begun before a house is raised goes on in it. */
    @Test
    void whatHasBegunGoesOnWhileTheHouseIsRaised() {
        stand(v, "waracademy");
        stand(v, "vault").level = 1;
        String unit = CONTENT.units.stream().filter(u -> u.trainable && v.unitLevel(u.id) < u.top(12)).findFirst().orElseThrow().id;
        int level = v.unitLevel(unit);
        ok("study", unit, 0, 0, T0);
        ok("train", "firstaid", 0, 0, T0);
        ok("deposit", "food", 0, 100, T0);
        for (String house : List.of("blacksmith", "waracademy", "vault")) {
            house(house).job = new Village.Job();
            house(house).job.endsAt = T0 + 90L * 24 * HOUR;
        }
        long ends = v.study.endsAt;
        assertTrue(ends < T0 + 90L * 24 * HOUR);
        ok("claimStudy", "", 0, 0, ends);
        assertEquals(level + 1, v.unitLevel(unit));
        assertEquals(1, v.inStock("firstaid"));
        assertEquals("BUSY", run("study", unit, 0, 0, ends));
        assertEquals("BUSY", run("withdraw", "", 0, 0, ends));
        RULES.settle(v, T0 + 90L * 24 * HOUR);
        assertTrue(RULES.depot.vaultHolds(v, T0 + 90L * 24 * HOUR) >= v.deposited);
        ok("withdraw", "", 0, 0, T0 + 90L * 24 * HOUR);
    }

    @Test
    void aGeneralLearnsOrSails() {
        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").level = 2;
        String manual = CONTENT.items.stream().filter(i -> i.manual.equals("general")).findFirst().orElseThrow().id;
        v.bag.put(manual, 50);
        ok("learn", "alexander", 0, 0, T0);
        assertEquals("BUSY", run("sail", "alexander", 0, 0, T0));
        ok("cancelLesson", "castle", 0, 0, T0);
        ok("sail", "alexander", 0, 0, T0);
        assertEquals("GENERAL_AWAY", run("learn", "alexander", 0, 0, T0));
        Action read = act("use", manual, 0, 0, 0, 1);
        read.item = "alexander";
        assertEquals("GENERAL_AWAY", RULES.apply(v, read, T0));
        assertEquals("OK", RULES.apply(v, read, v.voyages.get(0).endsAt));
        assertEquals(3, v.generals.get("alexander").level);
    }

    @Test
    void tacticsThatAGeneralFindsLieInTheStrongholdIfItHasRoom() {
        v.generals.put("alexander", new Village.General());
        v.generals.get("alexander").level = 20;
        String port = CONTENT.expeditions.ports.stream().filter(p -> p.dock == 11).findFirst().orElseThrow().id;
        for (boolean room : new boolean[] {true, false}) {
            long now = T0;
            int found = 0;
            v.stock.clear();
            if (!room) {
                Content.TacticDef any = CONTENT.tactics.stream().filter(t -> t.facility.equals("stronghold")).findFirst().orElseThrow();
                v.stock.put(any.id, RULES.capacity(v, "stronghold") / any.space);
            }
            Map<String, Integer> had = Map.copyOf(v.stock);
            for (int i = 0; i < 200; i++) {
                Village.Voyage s = v.voyages.get(0);
                s.to = port;
                v.generals.get("alexander").restUntil = 0;
                ok("sail", "alexander", 0, 0, now);
                now = s.endsAt;
                RULES.settle(v, now);
                s.to = port;
                ok("unload", "", 0, 0, now);
                assertTrue(v.cargo.size() > 0);
                assertTrue(v.resources.keySet().stream().allMatch(r -> CONTENT.tactic(r) == null), "a tactic is no resource");
                if (room) {
                    found += v.stock.values().stream().mapToInt(n -> n).sum();
                    v.stock.clear();
                }
            }
            assertTrue(room ? found > 3 : v.stock.equals(had), found + " " + v.stock);
        }
    }

    @Test
    void anArtifactCountsOnceItsStarIsOpenAndNotWhenTheWorkIsCalledOff() {
        Village.Find f = MuseumTest.crafted(v, "armor", "home", 3, "strength:tower", "strength:tower", "guns:tower");
        f.rank = 1;
        v.resources.put("fragments", 60_000L);
        long before = v.stats.getOrDefault("crafted", 0L);
        ok("unlock", "", f.id, 0, T0);
        ok("cancelLesson", "museum", 0, 0, T0 + 1_000);
        assertEquals(before, v.stats.getOrDefault("crafted", 0L));
        ok("unlock", "", f.id, 0, T0 + 1_000);
        RULES.settle(v, v.lessons.get("museum").endsAt);
        assertEquals(2, f.rank);
        assertEquals(before + 1, v.stats.get("crafted"));
    }

    @Test
    void allTrapsAreSetForOnePriceOrNone() {
        String trap = CONTENT.buildings.stream().filter(b -> b.is("trap") && b.at(1).rearm.containsKey("gold")).findFirst().orElseThrow().id;
        for (int i = 0; i < 3; i++) {
            stand(v, trap, 1).sprung = true;
        }
        long all = RULES.rearmPrice(v, 0).get("gold");
        assertEquals(all, 3 * CONTENT.building(trap).at(1).rearm.get("gold"));
        v.resources.put("gold", all - 1);
        assertEquals("NOT_ENOUGH", run("rearm", "", 0, 0, T0));
        assertEquals(3, v.buildings.stream().filter(b -> b.sprung).count());
        Action paid = act("rearm", "", 0, 0, 0, 1);
        paid.crowns = true;
        assertEquals("OK", RULES.apply(v, paid, T0));
        assertEquals(0, v.buildings.stream().filter(b -> b.sprung).count());
        assertEquals(0, v.amount("gold"));
        assertEquals("NOTHING_THERE", run("rearm", "", 0, 0, T0));
        List<Village.Building> traps = v.buildings.stream().filter(b -> b.type.equals(trap)).toList();
        traps.forEach(b -> b.sprung = true);
        v.resources.put("gold", all);
        ok("rearm", "", traps.get(1).id, 0, T0);
        assertEquals(2, v.buildings.stream().filter(b -> b.sprung).count(), "only the one that was named");
        assertEquals(all - all / 3, v.amount("gold"));
    }

    @Test
    void armiesOnTheirWayTakeRoomInTheCampAndRuinsAreClearedLand() {
        Content.ThingDef camp = CONTENT.land.things.stream().filter(t -> t.armies > 0).findFirst().orElseThrow();
        Content.ThingDef ruins = CONTENT.land.things.stream().filter(t -> t.id.startsWith("ruins")).findFirst().orElseThrow();
        v.things.clear();
        for (int i = 0; i < 9; i++) {
            Village.Thing t = new Village.Thing();
            t.id = 5_000 + i;
            t.kind = i < 8 ? camp.id : ruins.id;
            t.x = i;
            v.things.add(t);
        }
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 1_000L));
        long cleared = v.stats.getOrDefault("cleared", 0L);
        ok("work", "", 0, 5_008, T0);
        int fits = (RULES.capacity(v, "mercenarycamp") - RULES.usedCapacity(v, "mercenarycamp")) / RULES.land.armyRoom(camp), sent = 0;
        assertTrue(fits > 0 && fits < 8, "" + fits);
        String code = "OK";
        for (int i = 0; i < 8 && code.equals("OK"); i++) {
            code = run("work", "", 0, 5_000 + i, T0);
            sent += code.equals("OK") ? 1 : 0;
        }
        assertEquals("CAPACITY", code);
        assertEquals(fits, sent);
        RULES.settle(v, T0 + 24 * HOUR);
        assertTrue(RULES.usedCapacity(v, "mercenarycamp") <= RULES.capacity(v, "mercenarycamp"));
        assertEquals(cleared + 1, v.stats.get("cleared"));
        assertNotNull(v.stock.get(camp.army));
    }

    @Test
    void nobodyIsInvitedForNothing() {
        Content.InviteDef free = CONTENT.council.recruits.stream().filter(w -> w.perDay > 0).findFirst().orElseThrow();
        assertEquals("BAD_REQUEST", RULES.apply(v, act("invite", free.id, 0, 0, 0, 0), T0));
        assertNull(v.stats.get("guests"));
    }
}
