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
    void aLibraryIsNotRaisedWhileSomebodyLearnsThereNorACastleWhoseGeneralIsAtSea() {
        Village.Building library = house("library"), castle = house("castle");
        library.level = 1;
        castle.level = 3;
        String subject = subjects("library").get(0);
        ok("learn", subject, 0, 0, T0);
        assertEquals("BUSY", run("upgrade", "", library.id, 0, T0));
        ok("cancelLesson", "library", 0, 0, T0);
        ok("upgrade", "", library.id, 0, T0);
        v.generals.put("alexander", new Village.General());
        ok("sail", "alexander", 0, 0, T0);
        assertEquals("GENERAL_AWAY", run("upgrade", "", castle.id, 0, T0));
        RULES.settle(v, v.voyages.get(0).endsAt);
        ok("upgrade", "", castle.id, 0, v.voyages.get(0).endsAt);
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
