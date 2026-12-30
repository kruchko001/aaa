package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.grown;
import static com.astra.rules.VillageRulesTest.place;
import static com.astra.rules.VillageRulesTest.spot;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import com.astra.sim.BattleRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The living town: things on the land, roads, bastions that can be turned, the Temple and its neighbours, and what Crowns do. */
class LandTest {
    static final long MINUTE = 60_000L;
    static final long HOUR = 60 * MINUTE;
    static final long DAY = 24 * HOUR;

    /** Rich, with nobody's luck but a town's own. */
    static Village town(int era) {
        Village v = grown(era);
        v.luck = 4711 + era;
        v.resources.put("food", 0L);
        v.resources.put("gold", 0L);
        for (String r : List.of("food", "gold", "oil")) {
            v.resources.put(r, RULES.storage(v, r) / 2);
        }
        return v;
    }

    static String ok(Village v, Action a, long now) {
        String code = RULES.apply(v, a, now);
        assertEquals("OK", code, a.type + " " + a.target);
        return code;
    }

    static Village copy(Village v) {
        try {
            return Golden.JSON.readValue(Golden.JSON.writeValueAsString(v), Village.class);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- what comes by itself

    @Test
    void whatComesDoesNotDependOnWhoLooksWhen() {
        Village once = town(9);
        Village often = copy(once);
        RULES.settle(once, T0);
        RULES.settle(often, T0);
        for (long at = T0; at < T0 + 10 * DAY; at += 27 * MINUTE + 13) {
            RULES.settle(often, at);
        }
        RULES.settle(once, T0 + 10 * DAY);
        RULES.settle(often, T0 + 10 * DAY);
        assertEquals(once.digest(), often.digest());
        for (Content.WildDef g : CONTENT.land.groups) {
            long there = once.things.stream().filter(t -> CONTENT.thing(t.kind).group.equals(g.id)).count();
            assertTrue(there >= g.most.get(8), g.id);
        }
        assertTrue(once.comesAt.isEmpty(), "everything is full, so nothing is on its way");
        for (Village.Thing t : once.things) {
            assertTrue(once.land.contains(RULES.plotAt(t.x, t.y)));
        }
    }

    @Test
    void aDeviceSeesTheSameLand() {
        Village server = town(5);
        RULES.settle(server, T0);
        Village device = copy(server);
        device.luck = 0;
        RULES.settle(server, T0 + DAY);
        RULES.settle(device, T0 + DAY);
        device.luck = server.luck;
        assertEquals(server.digest(), device.digest());
        assertTrue(server.things.size() > CONTENT.land.start.size());
        Village blind = Village.create(CONTENT, T0);
        RULES.settle(blind, T0 + DAY);
        assertEquals(CONTENT.land.start.size(), blind.things.size(), "without a number from the server nothing comes");
    }

    /** The player builds, and an animal comes before the server hears of it. The device has numbered the building first, and the player goes on with that number. */
    @Test
    void theNumberOfTheDeviceCounts() {
        Village server = town(3);
        server.things.clear();
        RULES.settle(server, T0);
        Village device = copy(server);
        device.luck = 0;
        long comes = server.comesAt.get(Land.GAME);
        Action road = spot(device, "road");
        ok(device, road, comes - 100);
        int number = device.nextId - 1;
        RULES.settle(device, comes);
        assertEquals("road", device.at(number).type);
        assertEquals(number + 1, device.things.get(0).id);

        Village without = copy(server);
        ok(without, road, comes + 300);
        assertNull(without.at(number), "without a word of the device the animal has that number");
        road.made = number;
        ok(server, road, comes + 300);
        assertEquals("road", server.at(number).type);
        assertEquals(number + 1, server.things.get(0).id);
        assertEquals(device.nextId, server.nextId);

        // what is refused leaves its number empty: the device has counted on with the next one
        road.made = server.nextId;
        int next = server.nextId;
        assertEquals(VillageRules.NO_ROOM, RULES.apply(server, road, comes + 300));
        assertEquals(next + 1, server.nextId);
        // and nobody takes the number of a building away, or jumps far ahead
        for (int wish : new int[] {1, number, server.nextId + 5000, -7}) {
            Action other = spot(server, "road");
            other.made = wish;
            next = server.nextId;
            ok(server, other, comes + 300);
            assertEquals("road", server.at(next).type, "wish " + wish);
            assertEquals(next + 1, server.nextId);
        }
        assertEquals(server.buildings.size(), server.buildings.stream().map(b -> b.id).distinct().count());
    }

    /** Below zero stands what the device has made in a step that has not been answered yet, whatever has that number by now. */
    @Test
    void whatIsNamedBelowZeroIsWhatTheDeviceHasMade() {
        Village v = town(3);
        v.things.clear();
        RULES.settle(v, T0);
        v.numbered = new TreeMap<>();
        int number = v.nextId;
        ok(v, spot(v, "road"), T0); // another device was faster
        Action mine = spot(v, "road");
        mine.made = number;
        ok(v, mine, T0);
        assertEquals(number + 1, v.numbered.get(number));
        Action raze = act("raze", "", -number, 0, 0, 1);
        ok(v, raze, T0);
        assertEquals(-number, raze.building, "a step stays as it was said");
        assertEquals("road", v.at(number).type);
        assertNull(v.at(number + 1));

        Action refused = act("place", "road", 0, v.at(number).x, v.at(number).y, 1);
        refused.made = number;
        assertEquals(VillageRules.NO_ROOM, RULES.apply(v, refused, T0));
        assertEquals(VillageRules.NOTHING_THERE, RULES.apply(v, raze, T0), "it was never made");
        assertEquals("road", v.at(number).type);
        for (Action a : List.of(act("detach", "soldier", -1, 0, 0, 1), act("appoint", "", -1, 0, 0, 1), act("finish", Haste.CLEARING, -1, 0, 0, 1))) {
            v.numbered.put(1, number);
            assertNotEquals(VillageRules.OK, RULES.apply(v, a, T0), a.type + ": there it is no name");
        }
        v.numbered.put(7_000, stand(v, "fruittree", 1).id); // planted on the device, and at once there is something to do with it
        for (Action a : List.of(act("finish", Haste.RIPENING, -7_000, 0, 0, 1), act("work", "", -7_000, 0, 0, 1), act("cancelWork", "", -7_000, 0, 0, 1), act("work", "", -7_000, 0, 0, 1),
                act("finish", Haste.ERRAND, -7_000, 0, 0, 1))) {
            ok(v, a, T0);
        }
        v.numbered = null; // a step by itself: the device and the town count alike
        ok(v, raze, T0);
        assertNull(v.at(number));
    }

    @Test
    void newLandHasWhatTheResearchSays() {
        Village v = grown(9);
        v.luck = 77;
        v.land.clear();
        v.land.addAll(CONTENT.rules.startLand);
        v.things.clear();
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        v.wildSeed = 5;
        v.comesAt.clear();
        for (int nth = 1; nth <= CONTENT.rules.landByEra.get(17); nth++) {
            int plot = 0;
            while (v.land.contains(plot)) {
                plot++;
            }
            v.land.add(plot);
            v.things.clear();
            int mines = (int) v.buildings.stream().filter(b -> b.type.equals("goldmine")).count();
            RULES.land.uncover(v, plot, T0);
            Map<String, Integer> all = new java.util.TreeMap<>();
            v.things.forEach(t -> all.merge(t.kind, 1, Integer::sum));
            int more = (int) v.buildings.stream().filter(b -> b.type.equals("goldmine")).count() - mines;
            if (more > 0) {
                all.put("goldmine", more);
            }
            assertEquals(CONTENT.land.pieces.get(nth - 1), all, "piece " + nth);
            int here = plot;
            assertTrue(v.things.stream().allMatch(t -> RULES.plotAt(t.x, t.y) == here), "all of it lies on the new piece");
            assertEquals(v.things.size(), v.things.stream().map(t -> t.y * 100 + t.x).distinct().count(), "nothing lies on something else");
        }
        // as the research has it: the first Gold Mine with the first piece, another one with the third, a camp with the fifth, and XP for the first 38
        assertEquals(1, CONTENT.land.pieces.get(4).get("camp-hittite"));
        assertEquals(1, CONTENT.land.pieces.get(0).get("goldmine"));
        assertEquals(1, CONTENT.land.pieces.get(2).get("goldmine"));
        assertEquals(List.of(3, 10, 25, 45, 65), CONTENT.rules.landXp.subList(0, 5));
        assertEquals(List.of(5070, 0), CONTENT.rules.landXp.subList(37, 39));
        // the same on a phone as on the server, when a piece is ready
        Village server = town(5);
        RULES.settle(server, T0);
        Village.Clearing begun = new Village.Clearing();
        begun.plot = java.util.stream.IntStream.range(0, 81).filter(x -> !server.land.contains(x)).findFirst().orElseThrow();
        begun.endsAt = T0 + MINUTE;
        server.clearings.add(begun);
        Village device = copy(server);
        device.luck = 0;
        RULES.settle(server, T0 + MINUTE);
        RULES.settle(device, T0 + MINUTE);
        device.luck = server.luck;
        assertEquals(server.digest(), device.digest());
    }

    /** The very first Gold Mine is dug quickly. */
    @Test
    void workingTimesFollowTheAge() {
        for (int era = 1; era <= 3; era++) {
            Village v = town(era);
            assertEquals(era == 1 ? 8_000 : 20_000, RULES.land.errandMs(v, CONTENT.thing("goldmine")));
            assertEquals(20_000, RULES.land.errandMs(v, CONTENT.thing("fruittree")));
        }
    }

    /** What makes hunting and gathering quicker has no other limit than one second, and a tree is never full again within ten. */
    @Test
    void huntingAndGatheringBecomeQuicker() {
        Village v = town(18);
        v.learned.put("moctezuma-b1", 5);
        v.learned.put("moctezuma-d1", 5);
        assertEquals(2_000, RULES.land.errandMs(v, CONTENT.thing("fruittree")));
        assertEquals(6_000, RULES.land.errandMs(v, CONTENT.thing("boar")));
        assertEquals(CONTENT.thing("tree").seconds * 1000L, RULES.land.errandMs(v, CONTENT.thing("tree")));
        Village.Building tree = stand(v, "fruittree", 1);
        long rest = CONTENT.thing("fruittree").rest.get(17) * 1000L;
        assertEquals(tree.since + rest, RULES.land.ripeAt(v, tree));
        Village.Building gardens = stand(v, "hanginggardens", CONTENT.building("hanginggardens").levels.size());
        gardens.x = tree.x + CONTENT.building("fruittree").size; // right beside it
        gardens.y = tree.y;
        assertEquals(1_000, RULES.land.errandMs(v, CONTENT.thing("fruittree"), tree));
        assertEquals(tree.since + rest * 80 / 100, RULES.land.ripeAt(v, tree), "and full again sooner");
        gardens.x = tree.x + 30;
        assertEquals(2_000, RULES.land.errandMs(v, CONTENT.thing("fruittree"), tree), "too far away");
        assertEquals(tree.since + rest, RULES.land.ripeAt(v, tree));
        assertEquals(1_000, RULES.land.errandMs(v, CONTENT.thing("bunny")));
    }

    /** One more stag can be on the land once somebody has learned the fourth level of Hounds, but only in an age that has any. */
    @Test
    void houndsFindOneMoreStag() {
        Content.WildDef stags = CONTENT.land.groups.stream().filter(g -> g.id.equals("stags")).findFirst().orElseThrow();
        for (int era : new int[] {1, 18}) {
            Village v = town(era);
            int before = RULES.land.most(v, stags);
            v.learned.put("tech-hounds", 3);
            assertEquals(before, RULES.land.most(v, stags));
            v.learned.put("tech-hounds", 4);
            assertEquals(before == 0 ? 0 : before + 1, RULES.land.most(v, stags), "age " + era);
        }
    }

    /** A phone looks at every moment, the server only when something is sent. What new land shows and which animals come meanwhile must not depend on that. */
    @Test
    void newLandIsTheSameHoweverOftenSomebodyLooks() {
        for (int seed = 1; seed <= 12; seed++) {
            Village phone = town(5);
            phone.wildSeed = seed;
            phone.luck = 0;
            phone.comesAt.clear();
            RULES.settle(phone, T0);
            for (int i = 1; i <= 3; i++) {
                Village.Clearing c = new Village.Clearing();
                c.plot = java.util.stream.IntStream.range(0, 81).filter(x -> !phone.land.contains(x) && phone.clearings.stream().noneMatch(o -> o.plot == x)).findFirst().orElseThrow();
                c.endsAt = T0 + i * 7 * MINUTE;
                phone.clearings.add(c);
            }
            Village server = copy(phone);
            for (long now = T0; now <= T0 + 600 * MINUTE; now += 20_000) {
                RULES.settle(phone, now);
            }
            RULES.settle(server, T0 + 600 * MINUTE);
            assertEquals(server.digest(), phone.digest(), "seed " + seed);
        }
    }

    @Test
    void huntingBringsWhatTheResearchSays() {
        Village v = town(3);
        long now = T0;
        long goods = RULES.depot.goodsHeld(v);
        int hunted = 0;
        while (hunted < 60) {
            now += MINUTE;
            RULES.settle(v, now);
            Village.Thing prey = v.things.stream().filter(t -> CONTENT.thing(t.kind).group.equals("game") && t.errand == null).findFirst().orElse(null);
            if (prey == null) {
                continue;
            }
            Content.ThingDef d = CONTENT.thing(prey.kind);
            v.resources.put("food", 0L);
            v.resources.put("gold", 0L);
            ok(v, act("work", "", 0, prey.id, 0, 1), now);
            assertEquals("BUSY", RULES.apply(v, act("work", "", 0, prey.id, 0, 1), now));
            assertEquals(d.workers, RULES.busyCitizens(v));
            now += d.seconds * 1000L;
            RULES.settle(v, now);
            assertEquals(d.amounts.get(2), v.amount(d.pays), d.amounts.get(2) / 10);
            assertNull(v.lying(prey.id));
            hunted++;
        }
        assertEquals(hunted, v.stats.get("hunted"));
        assertEquals(hunted, v.stats.entrySet().stream().filter(e -> e.getKey().startsWith("hunted:")).mapToLong(Map.Entry::getValue).sum(), "each kind is counted on its own as well");
        long found = RULES.depot.goodsHeld(v) - goods;
        assertTrue(found > 0 && found < hunted, "now and then a trade good: " + found);
    }

    /**
     * What is hunted and gathered is worth a tenth more or less by chance, and so is every visit to a deposit. An oil seep and the gold under ruins bring half of the usual to one and a half times that.
     * Whatever else is found is as it lies there, and Crowns are always counted exactly.
     */
    @Test
    void visitsPayALittleMoreOrLess() {
        Village v = town(3);
        for (Content.ThingDef d : CONTENT.land.things) {
            boolean gamble = d.id.startsWith("ruins") || d.id.startsWith("seep");
            boolean varies = gamble || (d.group.isEmpty() || Land.hunted(d) || d.id.startsWith("deposit")) && !d.pays.equals("crowns");
            assertEquals(gamble ? 50 : varies ? 10 : 0, d.varies, d.id);
            if (d.pays.isEmpty()) {
                continue;
            }
            long usual = d.amounts.get(Math.min(2, d.amounts.size() - 1));
            long off = usual * d.varies / 100;
            assertEquals(varies ? 1 : 0, RULES.land.nth(v, d));
            TreeSet<Long> came = new TreeSet<>();
            long all = 0;
            int same = 0;
            long before = 0;
            for (int nth = 1; nth <= 3_000; nth++) {
                long found = RULES.land.brings(v, d, nth, false).get(d.pays);
                came.add(found);
                all += found;
                same += found == before ? 1 : 0;
                before = found;
            }
            long seldom = off / 300; // of very many numbers the last one need not have come
            assertEquals(usual - off, came.first(), seldom, d.id);
            assertEquals(usual + off, came.last(), seldom, d.id);
            assertTrue(came.first() >= usual - off && came.last() <= usual + off, d.id);
            assertTrue(off > 100 || came.size() == 2 * off + 1, d.id + ": every number between them comes");
            assertEquals(usual, all / 3_000.0, off / 25.0, d.id);
            assertTrue(off == 0 || same < 3_000 / (2 * off + 1) * 2 + 10, d.id + ": seldom twice the same");
        }
    }

    /** One after the other: the device shows before every visit what the server gives. What the stones of ruins are sold for is always the same. */
    @Test
    void ruinsAndSeepsAreCountedAsWell() {
        Village v = town(9);
        for (String kind : List.of("ruins", "seep-2")) {
            Content.ThingDef d = CONTENT.thing(kind);
            TreeSet<Long> came = new TreeSet<>();
            for (int visit = 1; visit <= 6; visit++) {
                int id = lone(v, d);
                long shown = RULES.land.brings(v, d, RULES.land.nth(v, d), true).get(d.pays);
                CONTENT.resources.forEach(r -> v.resources.put(r.id, 0L));
                ok(v, act("work", "", 0, id, 0, 1), T0 + visit * HOUR);
                RULES.settle(v, T0 + visit * HOUR + d.seconds * 1000L);
                assertEquals(shown, v.amount(d.pays), kind);
                d.sells.forEach((what, n) -> assertEquals(n, v.amount(what), kind));
                assertNull(v.lying(id));
                came.add(shown);
            }
            assertEquals(6, came.size(), kind + " brought " + came);
        }
    }

    /** The device knows it as well as the server, two at a time get two numbers, whoever is back first has the lower one, and neither waiting nor looking changes anything. */
    @Test
    void everyVisitHasItsNumber() {
        Village v = town(3);
        Content.ThingDef mine = CONTENT.thing("goldmine");
        Village.Building one = stand(v, "goldmine", 1);
        Village.Building two = stand(v, "goldmine", 1);
        long now = T0 + DAY;
        v.resources.put("gold", 0L);
        Village late = copy(v);
        RULES.settle(late, now + 7 * HOUR + 123);
        assertEquals(1, RULES.land.nth(late, mine), "it is the first visit whenever that is");
        ok(v, act("work", "", one.id, 0, 0, 1), now);
        ok(v, act("work", "", two.id, 0, 0, 1), now + 1_000);
        assertEquals(List.of(1L, 2L, 3L), List.of(RULES.land.nth(v, mine, one.errand), RULES.land.nth(v, mine, two.errand), RULES.land.nth(v, mine)));
        long first = RULES.land.brings(v, mine, 1, false).get("gold");
        long second = RULES.land.brings(v, mine, 2, false).get("gold");
        long back = one.errand.endsAt;
        one.errand.endsAt += 5_000; // the other one is quicker now
        assertEquals(List.of(2L, 1L), List.of(RULES.land.nth(v, mine, one.errand), RULES.land.nth(v, mine, two.errand)));
        Village device = copy(v);
        device.luck = 0;
        for (Village town : List.of(v, device)) {
            RULES.settle(town, back + 1_000);
            assertEquals(first, town.amount("gold"));
            RULES.settle(town, now + HOUR);
            assertEquals(first + second, town.amount("gold"));
            assertEquals(3, RULES.land.nth(town, mine));
        }
        device.luck = v.luck;
        assertEquals(v.digest(), device.digest());
    }

    /** How often a trade good comes along, and how many of it, is what the table says. A device knows that as well, and shows it when it has come. */
    @Test
    void tradeGoodsComeAlongAsOftenAsTheTableSays() {
        Village v = town(9);
        v.luck = 0;
        for (Content.ThingDef d : CONTENT.land.things) {
            Map<String, Long> all = new TreeMap<>();
            int times = 0;
            for (int nth = 1; nth <= 3_000; nth++) {
                Map<String, Long> came = RULES.land.along(v, d, nth);
                came.forEach((good, n) -> all.merge(good, n, Long::sum));
                times += came.size();
            }
            if (d.goods > 0) { // some of one kind, and all kinds alike
                assertEquals(3_000, times);
                assertEquals(new TreeSet<>(CONTENT.depot.common), all.keySet());
                all.values().forEach(n -> assertEquals(3_000.0 * d.goods / CONTENT.depot.common.size(), n, 300, d.id));
                continue;
            }
            assertEquals(3 * RULES.land.chance(v, d), times, 100, d.id);
            assertEquals(d.good.isEmpty() ? java.util.Set.of() : java.util.Set.of(d.good), all.keySet(), d.id);
            if (times > 0) {
                int at = Math.min(9, d.least.size()) - 1;
                assertEquals((d.least.get(at) + d.more.get(at)) / 2.0, all.get(d.good) / (double) times, 0.1, d.id);
            }
        }
    }

    // ---------------------------------------------------------------- whoever is out on the land is brought home for Crowns, or called back

    /** One of these, and nothing else that comes or lies there. Returns its number. */
    private static int lone(Village v, Content.ThingDef d) {
        v.luck = 0;
        v.wildSeed = 0;
        v.comesAt.clear();
        v.things.clear();
        if (d.group.isEmpty()) {
            return stand(v, d.id, 1).id;
        }
        Village.Thing t = new Village.Thing();
        t.id = v.nextId++;
        t.kind = d.id;
        t.left = d.uses;
        t.x = 20;
        t.y = 20;
        v.things.add(t);
        return t.id;
    }

    private static Action send(Content.ThingDef d, int id) {
        return d.group.isEmpty() ? act("work", "", id, 0, 0, 1) : act("work", "", 0, id, 0, 1);
    }

    /** It brings the same as waiting and counts for the same, at the price that this time always has. Here no minute is free. */
    @Test
    void whoeverIsBroughtHomeForCrownsBringsTheSame() {
        for (Content.ThingDef d : CONTENT.land.things) {
            if (d.seconds == 0) {
                continue; // nobody has to go there
            }
            Village pays = town(Math.max(6, d.era));
            stand(pays, "mercenarycamp");
            int id = lone(pays, d);
            long now = T0 + DAY;
            Action home = act("finish", Haste.ERRAND, id, 0, 0, 1);
            assertEquals("NOTHING_THERE", RULES.apply(pays, home, now), "nobody is there");
            ok(pays, send(d, id), now);
            Village waits = copy(pays);
            long ends = RULES.land.errand(pays, id).endsAt;
            assertEquals(d.seconds * 1000L, ends - now);
            ok(pays, home, now);
            assertEquals(0, RULES.busyCitizens(pays), d.id);
            RULES.settle(waits, ends - 1);
            assertEquals(d.workers, RULES.busyCitizens(waits));
            assertEquals("NOTHING_THERE", RULES.apply(waits, home, ends), "it has ended by itself, and costs nothing any more");
            waits.resources.merge("crowns", d.seconds > 60 ? -2L : -1L, Long::sum);
            assertEquals(1, pays.stats.remove("hurried"));
            assertEquals(waits.resources, pays.resources, d.id);
            assertEquals(waits.stats, pays.stats, d.id);
            assertEquals(waits.stock, pays.stock, d.id);
            assertEquals(waits.things.stream().map(t -> t.kind + t.left).toList(), pays.things.stream().map(t -> t.kind + t.left).toList());
            String before = pays.digest();
            assertEquals("NOTHING_THERE", RULES.apply(pays, home, now), "the same order once more");
            assertEquals(before, pays.digest());
        }
    }

    /** Whatever finds no room in the stores is lost, as it is when somebody comes home by themselves. But the citizen is free. */
    @Test
    void thereNeedNotBeRoomForWhatIsBroughtHome() {
        Village v = town(6);
        int id = lone(v, CONTENT.thing("fox"));
        ok(v, act("work", "", 0, id, 0, 1), T0);
        v.resources.put("gold", RULES.storage(v, "gold") - 5);
        ok(v, act("finish", Haste.ERRAND, id, 0, 0, 1), T0);
        assertEquals(RULES.storage(v, "gold"), v.amount("gold"));
        assertEquals(0, RULES.busyCitizens(v));
        assertEquals(1, v.stats.get("hunted"));
        // and without Crowns nobody comes sooner
        id = lone(v, CONTENT.thing("deer"));
        v.resources.put("food", 0L);
        ok(v, act("work", "", 0, id, 0, 1), T0);
        v.resources.put("crowns", 0L);
        String before = v.digest();
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("finish", Haste.ERRAND, id, 0, 0, 1), T0));
        assertEquals(before, v.digest());
    }

    /** They bring nothing and have cost nothing, only half of what it takes to clear something is lost; a tree is as ripe as before. Whoever goes there again finds the same. */
    /** Half of what was paid comes back, whatever it would cost by then. */
    @Test
    void whoeverIsCalledBackBringsHalfOfWhatWasPaid() {
        Village v = town(6);
        Content.ThingDef tree = CONTENT.land.things.stream().filter(t -> t.seconds > 0 && t.fee.getOrDefault("food", 0L) >= 50).findFirst().orElseThrow();
        int id = lone(v, tree);
        Village.Find cheap = MuseumTest.crafted(v, "armor", "home", 5, "cost:clear", "cost:clear");
        stand(v, Museum.HOUSE);
        v.resources.put("food", 5_000L);
        cheap.wing = "home";
        ok(v, send(tree, id), T0);
        long paid = 5_000 - v.amount("food");
        assertTrue(paid < tree.fee.get("food"), "it is cheaper with that artifact");
        cheap.wing = "";
        ok(v, act("cancelWork", "", id, 0, 0, 1), T0 + 1);
        assertEquals(5_000 - paid + paid / 2, v.amount("food"));
    }

    @Test
    void whoeverIsCalledBackLeavesEverythingAsItWas() {
        for (Content.ThingDef d : CONTENT.land.things) {
            if (d.seconds == 0) {
                continue;
            }
            Village v = town(Math.max(6, d.era));
            stand(v, "mercenarycamp");
            int id = lone(v, d);
            long now = T0 + DAY;
            Action back = act("cancelWork", "", id, 0, 0, 1);
            assertEquals("NOTHING_THERE", RULES.apply(v, back, now), "nobody is there");
            Village other = copy(v);
            String before = v.digest();
            ok(v, send(d, id), now);
            String away = v.digest();
            assertNotEquals(before, away);
            if (Land.hunted(d)) {
                assertEquals("BAD_REQUEST", RULES.apply(v, back, now + 1), "nobody lets go of an animal");
                assertEquals(away, v.digest());
                continue;
            }
            ok(v, back, now + 1);
            for (Map.Entry<String, Long> e : d.fee.entrySet()) {
                assertEquals(other.amount(e.getKey()) - e.getValue() / 2, v.amount(e.getKey()), "however soon that is");
                v.resources.put(e.getKey(), other.amount(e.getKey()));
            }
            assertEquals(before, v.digest(), d.id);
            assertEquals("NOTHING_THERE", RULES.apply(v, back, now + 1), "the same order once more");
            for (Village town : List.of(v, other)) {
                ok(town, send(d, id), now + 2);
                RULES.settle(town, now + HOUR);
            }
            assertEquals(other.digest(), v.digest(), d.id);
        }
    }

    /** Whoever is back first, brought home for Crowns or called back: every number has its turn once. So nobody finds more by sending citizens to and fro. */
    @Test
    void noVisitIsLeftOutOrCountedTwice() {
        Content.ThingDef mine = CONTENT.thing("goldmine");
        java.util.Random random = new java.util.Random(4);
        Village v = town(9);
        stand(v, "house");
        List<Integer> mines = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            mines.add(lone(v, mine));
        }
        v.resources.put("metal", 0L);
        long now = T0 + DAY;
        for (int i = 0; i < 4_000; i++) {
            now += random.nextInt(8_000);
            v.resources.put("gold", 0L);
            v.resources.put("crowns", 100L);
            int id = mines.get(random.nextInt(mines.size()));
            RULES.settle(v, now);
            if (v.at(id).errand != null) {
                ok(v, random.nextBoolean() ? act("cancelWork", "", id, 0, 0, 1) : act("finish", Haste.ERRAND, id, 0, 0, 1), now);
                continue;
            }
            if (RULES.land.ripeAt(v, v.at(id)) > now) {
                ok(v, act("finish", Haste.RIPENING, id, 0, 0, 1), now);
            }
            ok(v, act("work", "", id, 0, 0, 1), now);
        }
        RULES.settle(v, now + HOUR);
        long gold = 0;
        long metal = 0;
        for (long nth = 1; nth <= RULES.land.home(v, mine); nth++) {
            gold += RULES.land.brings(v, mine, nth, false).get("gold");
            metal += RULES.land.along(v, mine, nth).getOrDefault("metal", 0L);
        }
        assertTrue(RULES.land.home(v, mine) > 800);
        assertEquals(gold, v.stats.get("got:gold"));
        assertEquals(metal, v.amount("metal"));
    }

    /** What rests can be made ripe for Crowns: 12 of them for 29:36, as in the research. Then it stays so until somebody has been there. */
    @Test
    void aTreeThatRestsBecomesRipeForCrowns() {
        for (String kind : List.of("fruittree", "goldmine")) {
            Village v = town(3);
            Village.Building tree = stand(v, kind, 1);
            Action ripen = act("finish", Haste.RIPENING, tree.id, 0, 0, 1);
            Action work = act("work", "", tree.id, 0, 0, 1);
            long now = T0 + 24_000;
            assertEquals(29 * MINUTE + 36_000, RULES.haste.left(v, Haste.RIPENING, tree.id, now));
            assertEquals("NOT_DONE", RULES.apply(v, work, now));
            v.resources.put("crowns", 11L);
            assertEquals("NOT_ENOUGH", RULES.apply(v, ripen, now));
            v.resources.put("crowns", 20L);
            ok(v, ripen, now);
            assertEquals("NOTHING_THERE", RULES.apply(v, ripen, now), "the same order once more");
            assertEquals(8, v.amount("crowns"));
            v.buildings.get(0).level = 5;
            ok(v, work, now); // a tree rests longer in this age, but this one has been paid for
            assertEquals("NOTHING_THERE", RULES.apply(v, ripen, now), "somebody is there");
            ok(v, act("cancelWork", "", tree.id, 0, 0, 1), now);
            ok(v, work, now);
            long home = tree.errand.endsAt;
            RULES.settle(v, home);
            assertEquals(home + CONTENT.thing(kind).rest.get(4) * 1000L, RULES.land.ripeAt(v, tree), "and now it rests as always");
            assertEquals(0, RULES.busyCitizens(v), "that holds nobody");
        }
        Village v = town(3);
        for (int id : new int[] {v.buildings.get(0).id, v.things.get(0).id, 9_999}) {
            assertEquals("NOTHING_THERE", RULES.apply(v, act("finish", Haste.RIPENING, id, 0, 0, 1), T0), "nothing else ripens");
        }
    }

    /** Speed-ups are for work in the town. */
    @Test
    void noSpeedUpHelpsOutOnTheLand() {
        Village v = town(3);
        Village.Building tree = stand(v, "fruittree", 1);
        for (String what : List.of(Haste.RIPENING, Haste.ERRAND)) {
            for (Content.ItemDef i : CONTENT.items) {
                Action a = act("speed", what, tree.id, 0, 0, 1);
                a.item = i.id;
                v.bag.put(i.id, 1);
                assertEquals("BAD_REQUEST", RULES.apply(v, a, T0 + MINUTE), what + " " + i.id);
            }
            RULES.apply(v, act("finish", Haste.RIPENING, tree.id, 0, 0, 1), T0 + MINUTE);
            RULES.apply(v, act("work", "", tree.id, 0, 0, 1), T0 + MINUTE);
        }
        assertEquals(1, RULES.busyCitizens(v));
    }

    @Test
    void treesCostALittleAndLeaveACrown() {
        Village v = town(2);
        Village.Thing tree = v.things.stream().filter(t -> t.kind.equals("tree")).findFirst().orElseThrow();
        long food = v.amount("food");
        long crowns = v.amount("crowns");
        ok(v, act("work", "", 0, tree.id, 0, 1), T0);
        assertEquals(food - CONTENT.thing("tree").fee.get("food"), v.amount("food"));
        RULES.settle(v, T0 + MINUTE);
        assertEquals(crowns + 1, v.amount("crowns"));
        assertEquals(1, v.stats.get("cleared"));
    }

    @Test
    void aCampfireNeedsAPlaceForItsPeople() {
        Village v = town(12);
        Village.Thing fire = new Village.Thing();
        fire.id = v.nextId++;
        fire.kind = "camp-ronin";
        fire.x = 20;
        fire.y = 20;
        fire.left = 1;
        v.things.add(fire);
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("work", "", 0, fire.id, 0, 1), T0));
        stand(v, "mercenarycamp");
        ok(v, act("work", "", 0, fire.id, 0, 1), T0);
        RULES.settle(v, T0 + HOUR);
        assertEquals(1, v.stock.entrySet().stream().filter(e -> e.getKey().startsWith("h-")).mapToInt(Map.Entry::getValue).sum());
    }

    @Test
    void thingsMakeRoomForBuildings() {
        Village v = town(3);
        Village.Thing deer = v.things.stream().filter(t -> t.kind.equals("deer")).findFirst().orElseThrow();
        ok(v, place("mill", deer.x - 1, deer.y - 1), T0);
        Village.Building mill = v.buildings.get(v.buildings.size() - 1);
        for (Village.Thing t : v.things) {
            assertFalse(t.x >= mill.x && t.x < mill.x + 3 && t.y >= mill.y && t.y < mill.y + 3, t.kind + " stands in the Mill");
        }
        assertEquals(CONTENT.land.start.size(), v.things.size());
    }

    /** What finds no room any more is lost, and was never collected: the goals of the day count only what came in. */
    @Test
    void whatAHunterCannotStoreIsNotCounted() {
        Village v = town(3);
        Content.ThingDef deer = CONTENT.thing("deer");
        for (int room : new int[] {0, 1, 1_000_000_000}) {
            int id = lone(v, deer);
            v.resources.put("food", 0L);
            ok(v, send(deer, id), T0);
            v.resources.put("food", room > 1 ? 0 : RULES.storage(v, "food") - room);
            long before = v.amount("food"), counted = v.stats.getOrDefault("got:food", 0L);
            RULES.settle(v, T0 + 24 * HOUR);
            long came = v.amount("food") - before;
            assertEquals(room > 1, came > 1, "something was brought");
            assertEquals(room > 1 ? came : room, v.stats.getOrDefault("got:food", 0L) - counted, "room for " + room);
        }
    }

    @Test
    void aFruitTreeRestsAfterEveryVisit() {
        Village v = town(3);
        ok(v, place("fruittree", 20, 20), T0);
        Village.Building tree = v.buildings.get(v.buildings.size() - 1);
        assertEquals(1, tree.level);
        assertEquals("NOT_DONE", RULES.apply(v, act("work", "", tree.id, 0, 0, 1), T0));
        long ripe = RULES.land.ripeAt(v, tree);
        long food = v.amount("food");
        ok(v, act("work", "", tree.id, 0, 0, 1), ripe);
        RULES.settle(v, ripe + CONTENT.thing("fruittree").seconds * 1000L);
        assertEquals(food + RULES.land.brings(v, CONTENT.thing("fruittree"), 1, false).get("food"), v.amount("food"));
        assertEquals("NOT_DONE", RULES.apply(v, act("work", "", tree.id, 0, 0, 1), ripe + MINUTE));
        long price = RULES.land.placePrice(v, CONTENT.building("fruittree")).get("gold");
        int have = (int) v.buildings.stream().filter(b -> b.type.equals("fruittree")).count();
        assertEquals(CONTENT.land.rising.get("fruittree").get(have).get("gold"), price, "what the next one costs");
        ok(v, act("raze", "", tree.id, 0, 0, 1), ripe + MINUTE);
        assertEquals(CONTENT.land.rising.get("fruittree").get(have - 1).get("gold"), RULES.land.placePrice(v, CONTENT.building("fruittree")).get("gold"));
    }

    @Test
    void nothingMakesTreesAndMinesCheaper() {
        Village v = town(8);
        v.learned.put("last-basiceconomics", 1); // 3 % off for everything that is built
        v.learned.put("tech-drilling", 5);
        for (String type : List.of("fruittree", "goldmine")) {
            Content.BuildingDef d = CONTENT.building(type);
            assertEquals(RULES.land.listPrice(v, d), RULES.land.placePrice(v, d), type);
        }
        Content.BuildingDef tower = CONTENT.building("tower");
        assertNotEquals(RULES.land.listPrice(v, tower), RULES.land.placePrice(v, tower));
        assertEquals(38_800L, RULES.buildPrice(v, CONTENT.building("road"), 3).get("food"), "3 % less than 40,000: that holds for better roads as well");
        stand(v, "parliament", 1);
        v.laws.put("l-economic", 1); // 1,000 off for whatever is economy, a House too
        v.learned.put("tech-compartmentalizedproduction", 3); // 5 % less food and gold for buildings
        v.learned.put("last-basiceconomics", 0);
        assertTrue(RULES.growth.sum(v, "off:economy", false) > 0 && RULES.growth.sum(v, "building:food", false) > 0);
        for (String type : List.of("house", "road")) {
            Content.BuildingDef d = CONTENT.building(type);
            assertEquals(RULES.land.listPrice(v, d), RULES.land.placePrice(v, d), type + ": neither helps");
        }
        v.learned.put("last-basiceconomics", 1);
        assertEquals(49L, RULES.land.placePrice(v, CONTENT.building("house")).get("gold"), "only what makes every building cheaper");
    }

    // ---------------------------------------------------------------- roads

    @Test
    void roadsEarnWhenTheyLeadToTheTownCenter() {
        Village v = town(4);
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        stand(v, "market"); // somewhere to keep the gold
        stand(v, "house"); // and somebody who paves while the others build
        long now = T0;
        ok(v, place("mill", 24, 19), now); // a tile below the Town Center, which stands at 24, 24
        for (int x = 19; x < 23; x++) {
            ok(v, place("road", x, 22), now); // leads nowhere yet
        }
        assertEquals(0, RULES.land.network(v).roads.size());
        ok(v, place("road", 23, 22), now);
        assertEquals(0, RULES.land.network(v).roads.size(), "a corner is no way");
        ok(v, place("road", 24, 22), now);
        assertEquals(0, RULES.land.network(v).roads.size());
        ok(v, place("road", 24, 23), now);
        Land.Paths n = RULES.land.network(v);
        assertEquals(7, n.roads.size());
        assertEquals(1, n.buildings.size(), "the Mill lies on it");
        long rate = VillageRules.portion(7 * CONTENT.land.roads.toll.get(0), 100 + CONTENT.land.roads.each);
        assertEquals(rate, RULES.land.tollRate(v, n, v.paved));
        v.allianceLevel = 1; // the first perk of an alliance: a fifth more
        assertEquals(VillageRules.portion(7 * CONTENT.land.roads.toll.get(0), 120 + CONTENT.land.roads.each), RULES.land.tollRate(v, n, v.paved));
        v.allianceLevel = 0;
        assertEquals("NOTHING_THERE", RULES.apply(v, act("toll", "", 0, 0, 0, 1), now + MINUTE), "less than a coin for each piece");
        long gold = v.amount("gold");
        ok(v, act("toll", "", 0, 0, 0, 1), now + 2 * HOUR);
        assertEquals(gold + 2 * rate, v.amount("gold"));
        long most = VillageRules.portion(7 * CONTENT.land.roads.most.get(0), 100 + CONTENT.land.roads.each);
        assertEquals(most, RULES.land.tolls(v, n, now + 5 * DAY), "no more than that lies on a road");
        // what has been earned is not lost when the road is cut
        now += 5 * DAY;
        Village.Building first = v.buildings.stream().filter(b -> b.type.equals("road") && b.y == 23).findFirst().orElseThrow();
        ok(v, act("move", "", first.id, 17, 22, 1), now);
        assertEquals(0, RULES.land.network(v).roads.size());
        assertEquals(most, RULES.land.tolls(v, RULES.land.network(v), now + DAY));
    }

    /** Two forecasts of the research, both seen in play: one tile with two buildings on it holds 36 gold, and after 10,143 seconds 20 lie there. */
    @Test
    void theTollIsCountedAsSeen() {
        Village v = town(4);
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        stand(v, "market");
        for (int i = 0; i < 4; i++) {
            stand(v, "house"); // somebody has to build two Mills
        }
        ok(v, place("road", 24, 23), T0);
        ok(v, place("mill", 25, 21), T0); // beside the road, and so is the next one
        ok(v, place("mill", 21, 22), T0);
        Land.Paths n = RULES.land.network(v);
        assertEquals(List.of(1, 2), List.of(n.roads.size(), n.buildings.size()));
        assertEquals(20, RULES.land.tolls(v, n, T0 + 10_143_000), "7.2 an hour, not 7");
        assertEquals(36, RULES.land.tolls(v, n, T0 + 5 * DAY));
        v.paved = 2;
        v.buildings.removeIf(b -> b.type.equals("mill") && b.x == 21);
        assertEquals(49, RULES.land.tolls(v, RULES.land.network(v), T0 + 5 * DAY), "of 49 and a half only whole coins");
        v.tollSince = 0;
        assertEquals(49, RULES.land.tolls(v, RULES.land.network(v), T0), "however long nobody has looked");
    }

    private static long game(Village v) {
        return v.things.stream().filter(t -> CONTENT.thing(t.kind).group.equals(Land.GAME)).count();
    }

    /** Two at once while somebody is there to hunt them. Whoever stays away finds a whole herd, one more than there is room for, whatever stood there before. */
    @Test
    void gameComesInHerds() {
        for (int left = 0; left < 4; left++) {
            Village v = town(9);
            v.wildSeed = 5;
            v.things.clear();
            v.comesAt.clear();
            for (int i = 0; i < left; i++) {
                Village.Thing deer = new Village.Thing();
                deer.id = v.nextId++;
                deer.kind = "deer";
                deer.left = 1;
                v.things.add(deer);
            }
            RULES.settle(v, T0);
            long pause = v.comesAt.get(Land.GAME) - T0;
            Village away = copy(v);
            for (int i = 1; i <= 8; i++) {
                RULES.settle(away, T0 + i * pause - 1);
                assertEquals(left + (i == 1 ? 0 : Math.min(i, 5)), game(away), left + " before pause " + i);
            }
            Action road = spot(v, "road");
            long now = T0;
            long there = left;
            for (int i = 1; i <= 4; i++) {
                now = v.comesAt.getOrDefault(Land.GAME, now + pause);
                RULES.settle(v, now);
                there += there < 4 ? 2 : 0;
                assertEquals(there, game(v), left + " at home, pause " + i);
                ok(v, road, now + 1);
                road = spot(v, "road");
            }
        }
    }

    /** Stags stand in the way of other game, and not the other way round. */
    @Test
    void aStagCountsAmongTheGame() {
        Village v = town(9);
        v.things.clear();
        v.comesAt.clear();
        for (int i = 0; i < 4; i++) {
            Village.Thing one = new Village.Thing();
            one.id = v.nextId++;
            one.kind = i == 0 ? "stag" : "deer";
            one.left = 1;
            v.things.add(one);
        }
        RULES.settle(v, T0);
        assertNull(v.comesAt.get(Land.GAME));
        assertNotNull(v.comesAt.get("stags"));
        v.things.remove(0);
        RULES.settle(v, T0 + 1);
        assertNotNull(v.comesAt.get(Land.GAME));
    }

    /** It works in every age, and both sides see the next animal at the same moment. */
    @Test
    void theAnimalBlessingBringsGameSoon() {
        for (int era : new int[] {3, 8, 18}) {
            Village v = town(era);
            v.wildSeed = 77;
            v.things.clear();
            v.comesAt.clear();
            RULES.settle(v, T0);
            long usual = v.comesAt.get(Land.GAME) - T0;
            v.bag.put("b-animal", 1);
            ok(v, act("use", "b-animal", 0, 0, 0, 1), T0 + 1);
            assertEquals(T0 + 1 + 30_000, v.comesAt.get(Land.GAME), "age " + era);
            assertTrue(usual >= 60_000);
            RULES.settle(v, T0 + 5 * MINUTE);
            assertEquals(RULES.land.most(v, CONTENT.land.groups.get(0)) + 1, game(v), "a whole herd");
        }
    }

    @Test
    void allRoadsArePavedTogether() {
        Village v = town(5);
        v.paved = 2; // the first ones are paved in a moment
        long first = RULES.land.placePrice(v, CONTENT.building("road")).get("food");
        assertEquals(CONTENT.land.rising.get("road").get(0).get("food"), first);
        ok(v, place("road", 23, 24), T0);
        ok(v, place("road", 23, 25), T0);
        ok(v, place("road", 23, 26), T0);
        assertEquals(CONTENT.land.rising.get("road").get(3).get("food"), RULES.land.placePrice(v, CONTENT.building("road")).get("food"));
        Village.Building one = v.buildings.get(v.buildings.size() - 1);
        long now = T0 + HOUR;
        long toll = RULES.land.tolls(v, RULES.land.network(v), now);
        assertTrue(toll > 0);
        ok(v, act("upgrade", "", one.id, 0, 0, 1), now);
        assertEquals("BUSY", RULES.apply(v, act("upgrade", "", one.id, 0, 0, 1), now));
        assertEquals(CONTENT.building("road").at(3).workers > 0 ? CONTENT.building("road").at(3).workers : 1, RULES.busyCitizens(v));
        long food = v.amount("food");
        ok(v, act("cancel", "", one.id, 0, 0, 1), now);
        assertEquals(food + CONTENT.building("road").at(3).cost.get("food"), v.amount("food"));
        ok(v, act("upgrade", "", one.id, 0, 0, 1), now);
        long done = v.paving.endsAt;
        assertEquals(toll, RULES.land.tolls(v, RULES.land.network(v), done - 1), "nobody pays on a building site");
        RULES.settle(v, done);
        assertEquals(3, v.paved);
        assertTrue(v.buildings.stream().filter(b -> b.type.equals("road")).allMatch(b -> b.level == 3));
        ok(v, place("road", 23, 27), done);
        assertEquals(3, v.buildings.get(v.buildings.size() - 1).level, "a new piece is as good as the others");
        int xp = RULES.xp(v);
        ok(v, act("raze", "", one.id, 0, 0, 1), done);
        assertEquals(xp, RULES.xp(v));
        ok(v, place("road", 23, 26), done);
        assertEquals(xp, RULES.xp(v), "nobody grows by taking a road away and laying it anew");
        ok(v, place("road", 23, 28), done);
        assertTrue(RULES.xp(v) > xp);
    }

    // ---------------------------------------------------------------- bastions

    @Test
    void aBastionIsOpenTowardsTheTown() {
        Content.BuildingDef d = CONTENT.building("bastion");
        String[] seen = new String[4];
        for (int turn = 0; turn < 4; turn++) {
            StringBuilder s = new StringBuilder();
            for (int y = 3; y >= 0; y--) { // y grows upwards
                for (int x = 0; x < 4; x++) {
                    s.append(d.covers(turn, x, y) ? '#' : '.');
                }
                s.append('/');
            }
            seen[turn] = s.toString();
        }
        assertEquals("..../#..#/#..#/####/", seen[0]);
        assertEquals(".###/...#/...#/.###/", seen[1]);
        assertEquals("####/#..#/#..#/..../", seen[2]);
        assertEquals("###./#.../#.../###./", seen[3]);
        Village v = town(6);
        v.resources.put("gold", 3_000_000L);
        Action a = place("bastion", 20, 18);
        ok(v, a, T0);
        Village.Building b = v.buildings.get(v.buildings.size() - 1);
        assertEquals("NO_ROOM", RULES.apply(v, place("ballistatower", 20, 18), T0));
        ok(v, place("ballistatower", 21, 19), T0);
        a = act("move", "", b.id, 20, 18, 1);
        a.turn = 1;
        assertEquals("OK", RULES.apply(v, a, T0), "the Ballista Tower stands in the court, whichever way it is turned");
        assertEquals(1, b.turn);
        ok(v, place("wall", 20, 19), T0);
        a.turn = 0;
        assertEquals("NO_ROOM", RULES.apply(v, a, T0), "the Wall is in the way now");
        a.turn = 4;
        assertEquals("NO_ROOM", RULES.apply(v, a, T0));
        Village.Building tower = v.buildings.stream().filter(x -> x.type.equals("ballistatower")).findFirst().orElseThrow();
        a = act("move", "", tower.id, tower.x, tower.y, 1);
        a.turn = 1;
        assertEquals("NO_ROOM", RULES.apply(v, a, T0), "nothing else can be turned");
        // a layout keeps how it is turned
        stand(v, "commandpost");
        ok(v, act("copyPlan", "war1", 0, 0, 0, 1), T0);
        int spot = v.plans.get("war1").get(b.id);
        assertEquals(List.of(20, 18, 1), List.of(RULES.warBase.tileX(spot), RULES.warBase.tileY(spot), RULES.warBase.turnAt(spot)));
        BattleRecord r = new RecordBuilder(CONTENT, RULES).build(town(6), RecordBuilder.layoutOf(v), "", Map.of(), 1);
        BattleRecord.StructureStat s = r.structures.stream().filter(x -> x.type.equals("bastion")).findFirst().orElseThrow();
        assertEquals(1, s.turn);
        assertEquals(8, Integer.bitCount(s.court));
    }

    @Test
    void roadsAreSeenInABattleButTreesAreNot() {
        Village v = town(4);
        ok(v, place("road", 23, 24), T0);
        ok(v, place("fruittree", 20, 20), T0);
        stand(v, "commandpost");
        ok(v, act("copyPlan", "war1", 0, 0, 0, 1), T0);
        assertEquals("BAD_REQUEST", RULES.apply(v, act("plan", "war1", v.buildings.get(v.buildings.size() - 2).id, 18, 20, 1), T0));
        assertTrue(RULES.warBase.missing(v, "war1").isEmpty());
        BattleRecord r = new RecordBuilder(CONTENT, RULES).build(town(4), RecordBuilder.layoutOf(v), "", Map.of(), 1);
        assertEquals(1, r.roads.length);
        assertEquals(24 * CONTENT.rules.gridSize + 23, r.roads[0]);
        assertTrue(r.structures.stream().noneMatch(s -> s.type.equals("road") || s.type.equals("fruittree")));
        assertTrue(new RecordBuilder(CONTENT, RULES).warLayoutOf(v).stream().noneMatch(p -> p.type.equals("road")));
    }

    /** What roads add to the hitpoints of the Town Center comes on top of its own, and a lesson makes that part more, not the whole. In a World War those at home count. */
    @Test
    void roadsProtectTheTownCenter() {
        Village v = town(8);
        ok(v, place("road", 23, 24), T0);
        stand(v, "mill", 1);
        Village.Building mill = v.buildings.get(v.buildings.size() - 1);
        mill.x = 23 - CONTENT.building("mill").size;
        mill.y = 24;
        int roads = CONTENT.land.roads.health.get(0);
        assertEquals(roads, RULES.land.sheltered(v), "one building lies on them");
        Content.BuildingDef core = CONTENT.building("towncenter");
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int taught = 0; taught < 2; taught++) {
            if (taught == 1) {
                v.learned.put("tech-roadways", 4);
                v.learned.put("tech-defenseplanning", 5);
            }
            for (boolean war : new boolean[] {false, true}) {
                Growth.Shield shield = RULES.growth.shieldOf(v, war);
                int more = taught == 0 ? 0 : war ? 25 : 20;
                assertEquals(roads + roads * more / 100, shield.sheltered(shield.roads), "the windows show it");
                BattleRecord r = records.build(town(8), war ? records.warLayoutOf(v) : RecordBuilder.layoutOf(v), "", Map.of(), 1, (war ? RecordBuilder.Edge.of(CONTENT, 0, 0) : new RecordBuilder.Edge()).with(shield));
                int hp = r.structures.stream().filter(x -> x.type.equals("towncenter")).findFirst().orElseThrow().hp;
                assertEquals(core.hpAt(8, r.era) * (1000L + shield.solid(core)) / 1000 + roads + roads * more / 100, hp);
            }
        }
    }

    /** What the Radar adds is for five kinds of defenses, and only on a road to the Town Center: in a World War on one at home. */
    @Test
    void theRadarHelpsDefensesOnTheRoad() {
        Village v = town(18);
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        v.paved = 1;
        v.learned.put("tech-radar", 5);
        Village.Building center = v.buildings.get(0);
        Village.Building road = stand(v, Land.ROAD, 1);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (String type : List.of("tower", "ballistatower", "catapult", "redoubt", "airdefense", "snipertower")) {
            Content.BuildingDef d = CONTENT.building(type);
            Village.Building b = stand(v, type, 1);
            road.y = b.y = center.y;
            b.x = center.x - 1 - d.size;
            for (boolean leads : new boolean[] {true, false}) {
                road.x = leads ? center.x - 1 : center.x - 2 - d.size;
                int more = leads && !type.equals("snipertower") ? 150 : 0;
                assertEquals(more, RULES.growth.shieldOver(v, b).sharp(d), "the window says it");
                for (boolean war : new boolean[] {false, true}) {
                    RecordBuilder.Edge edge = (war ? RecordBuilder.Edge.of(CONTENT, 0, 0) : new RecordBuilder.Edge()).with(RULES.growth.shieldOf(v, war));
                    BattleRecord r = records.build(town(8), war ? records.warLayoutOf(v) : RecordBuilder.layoutOf(v), "", Map.of(), 1, edge);
                    assertEquals(more, r.structures.stream().filter(s -> s.type.equals(type)).findFirst().orElseThrow().grown, type);
                }
            }
            v.buildings.remove(b);
        }
    }

    /** Stonehenge draws travelers only as long as a road leads from it to the Town Center, and only when it is finished. */
    @Test
    void travelersComeToStonehengeByRoad() {
        Village v = town(8);
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        Village.Building center = v.buildings.get(0);
        Village.Building road = stand(v, Land.ROAD, 1);
        road.x = center.x - 1;
        Content.BuildingDef d = CONTENT.building("stonehenge");
        Village.Building wonder = stand(v, d.id, d.levels.size());
        road.y = wonder.y = center.y;
        long toll = CONTENT.land.roads.toll.get(0);
        wonder.x = road.x - d.size;
        assertEquals(VillageRules.portion(toll, 210), RULES.land.tollRate(v, RULES.land.network(v), 1));
        wonder.level--;
        assertEquals(VillageRules.portion(toll, 110), RULES.land.tollRate(v, RULES.land.network(v), 1), "nothing but one more building on the road");
        wonder.level++;
        wonder.x--;
        assertEquals(toll, RULES.land.tollRate(v, RULES.land.network(v), 1));
    }

    // ---------------------------------------------------------------- Temple, Storehouse, shipments, Vault, Archive

    @Test
    void theTempleAsksForTradeGoods() {
        Village v = town(10);
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("bless", "b-gathering", 0, 0, 0, 1), T0));
        Village.Building temple = stand(v, "temple");
        temple.level = 1;
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("bless", "b-loot", 0, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("bless", "event-pass", 0, 0, 0, 1), T0));
        long cider = v.amount("cider");
        ok(v, act("bless", "b-gathering", 0, 0, 0, 1), T0);
        assertEquals(cider - CONTENT.item("b-gathering").price.get("cider"), v.amount("cider"));
        assertEquals(VillageRules.portion(CONTENT.thing("deer").amounts.get(9), 120), RULES.land.gain(v, CONTENT.thing("deer")));
        assertEquals(CONTENT.thing("amphora").amounts.get(0), RULES.land.gain(v, CONTENT.thing("amphora")), "a find is no harvest");
        v.resources.put("cider", 0L);
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("bless", "b-gathering", 0, 0, 0, 1), T0 + HOUR));
        for (int level = 1; level <= CONTENT.building("temple").levels.size(); level++) {
            int l = level;
            assertTrue(RULES.depot.blessings().stream().anyMatch(i -> i.temple == l));
        }
    }

    /** Three blessings come with the last levels of Zeal. Whoever has one at work already keeps it. */
    @Test
    void someBlessingsHaveToBeLearnedFirst() {
        Village v = town(10);
        stand(v, "temple");
        List<String> learned = List.of("b-defender", "b-tactics", "b-trap");
        for (Content.ItemDef i : RULES.depot.blessings()) {
            i.price.forEach((good, n) -> v.resources.put(good, 1_000L));
            assertEquals(learned.contains(i.id), !i.asks.isEmpty(), i.id);
        }
        RULES.goods.bless(v, CONTENT.item("b-trap"), T0);
        assertEquals("LESSON_REQUIRED", RULES.apply(v, act("bless", "b-trap", 0, 0, 0, 1), T0));
        assertEquals(1, RULES.goods.sum(v, "rearm"));
        for (int level = 0; level <= 5; level++) {
            v.learned.put("tech-zeal", level);
            for (int i = 0; i < learned.size(); i++) {
                assertEquals(level >= 3 + i, RULES.depot.known(v, CONTENT.item(learned.get(i))), learned.get(i) + " at " + level);
            }
        }
        ok(v, act("bless", "b-defender", 0, 0, 0, 1), T0);
        assertEquals(11 * CONTENT.item("b-defender").gives.get(0).amount, RULES.goods.tenths(v, "reserves"), "Zeal makes all blessings stronger by the same 10 %, and no half percent is lost");
    }

    /** Whom the Blessings for battles help, one building and one kind of troops after the other. */
    @Test
    void blessingsForBattlesHelpSomeOnly() {
        Village v = town(18);
        Growth.Shield plain = RULES.growth.shieldOf(v, false);
        for (String id : List.of("b-fortification", "b-tower", "b-armor", "b-weapon", "b-defender")) {
            RULES.goods.bless(v, CONTENT.item(id), T0);
        }
        Growth.Shield shield = RULES.growth.shieldOf(v, false);
        List<String> sharper = List.of("tower", "catapult", "ballistatower", "redoubt", "snipertower", "missilesilo", "castle", "stronghold", "parliament");
        for (Content.BuildingDef d : CONTENT.buildings) {
            assertEquals(d.is("wall") || d.is("trap") ? 0 : 200, shield.solid(d) - plain.solid(d), d.id);
            assertEquals(sharper.contains(d.id) ? 200 : 0, shield.sharp(d) - plain.sharp(d), d.id);
        }
        assertEquals(40, shield.of("reserves"), "four riders at the Town Center");
        for (Content.UnitDef u : CONTENT.units) {
            boolean helped = Growth.wordsFor(u).contains("barracks");
            assertEquals(List.of(helped ? 300 : 0, helped ? 300 : 0), List.of(RULES.growth.total(v, "hp:", Growth.wordsFor(u), false), RULES.growth.total(v, "damage:", Growth.wordsFor(u), false)), u.id);
        }
    }

    /** One Blessing is for training in the Barracks and in the Factory, another for War Tactics. */
    @Test
    void blessingsForTrainingHelpSomeOnly() {
        Map<String, Map<String, Integer>> less = Map.of("b-training", Map.of("soldier", 60, "heavytank", 60), "b-tactics", Map.of("firstaid", 50));
        less.forEach((id, whom) -> {
            Village v = town(18);
            Village blessed = copy(v);
            RULES.goods.bless(blessed, CONTENT.item(id), T0);
            for (String item : List.of("soldier", "heavytank", "fighter", "firstaid")) {
                assertEquals(VillageRules.portion(RULES.trainMs(v, item), 100 - whom.getOrDefault(item, 0)), RULES.trainMs(blessed, item), id + ": " + item);
            }
        });
    }

    @Test
    void tradeGoodsCanBeBoughtAsLongAsThereIsRoom() {
        Village v = town(6);
        CONTENT.currencies.stream().filter(c -> c.good).forEach(c -> v.resources.put(c.id, 0L));
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("buyGoods", "", 0, 0, 0, 1), T0));
        stand(v, "storehouse", 1);
        long crowns = v.amount("crowns");
        ok(v, act("buyGoods", "", 0, 0, 0, 1), T0);
        assertEquals(crowns - CONTENT.depot.trades.get(0).crowns, v.amount("crowns"));
        assertEquals(CONTENT.depot.trades.get(0).goods, RULES.depot.goodsHeld(v));
        assertFalse(v.cargo.isEmpty());
        long room = RULES.depot.goodsRoom(v);
        assertEquals(CONTENT.building("towncenter").at(1).goodsRoom + CONTENT.building("storehouse").at(1).goodsRoom, room);
        CONTENT.depot.common.forEach(good -> v.resources.put(good, room));
        assertEquals("CAPACITY", RULES.apply(v, act("buyGoods", "", 0, 0, 0, 1), T0));
        v.resources.put("fur", room - CONTENT.depot.trades.get(0).goods); // there is room for so many of each kind
        ok(v, act("buyGoods", "", 0, 0, 0, 1), T0);
        assertEquals("BAD_REQUEST", RULES.apply(v, act("buyGoods", "", 0, 2, 0, 1), T0));
    }

    /** Whichever of them is asked: the best one of its kind decides how much comes and what has to be sent. */
    @Test
    void theBestMarketSendsTheWagons() {
        Village v = town(6);
        v.buildings.removeIf(b -> b.type.equals("market"));
        Village.Building low = stand(v, "market", 1);
        Village.Building high = stand(v, "market", 3);
        Content.BuildingLevel best = CONTENT.building("market").at(3);
        assertTrue(best.ships > CONTENT.building("market").at(1).ships);
        v.luck = 0;
        for (Village.Building b : List.of(low, high)) {
            v.resources.put("gold", 0L);
            best.shipsFor.forEach((good, n) -> v.resources.put(good, n));
            assertEquals(best, RULES.depot.ships(v, b));
            ok(v, act("ship", "", b.id, 0, 0, 1), T0);
            assertEquals(best.ships / 2, v.amount("gold"));
            best.shipsFor.keySet().forEach(good -> assertEquals(0, v.amount(good)));
        }
        high.job = new Village.Job(); // it is being raised: the other one goes on sending as before
        high.job.endsAt = T0 + DAY;
        best.shipsFor.forEach((good, n) -> v.resources.put(good, 2 * n));
        ok(v, act("ship", "", low.id, 0, 0, 1), T0);
        assertEquals(best.ships, v.amount("gold"));
        assertEquals("BUSY", RULES.apply(v, act("ship", "", high.id, 0, 0, 1), T0));
    }

    @Test
    void aShipmentTakesOneKindOfTradeGood() {
        Village v = town(6);
        v.buildings.removeIf(b -> b.type.equals("market"));
        Village.Building market = stand(v, "market", 2);
        String good = CONTENT.building("market").at(2).shipsFor.firstKey();
        v.resources.put(good, CONTENT.building("market").at(2).shipsFor.get(good));
        long base = CONTENT.building("market").at(2).ships;
        v.resources.put("gold", 0L);
        v.luck = 0;
        ok(v, act("ship", "", market.id, 0, 0, 1), T0);
        assertEquals(base / 2, v.amount("gold"), "a device counts on the least");
        v.luck = 7;
        TreeSet<Long> came = new TreeSet<>();
        for (int i = 0; i < 2_000; i++) {
            v.resources.put("gold", 0L);
            v.resources.put(good, CONTENT.building("market").at(2).shipsFor.get(good));
            ok(v, act("ship", "", market.id, 0, 0, 1), T0);
            came.add(v.amount("gold"));
        }
        assertEquals(List.of(base / 2, base * 3 / 2, 101), List.of(came.first(), came.last(), came.size()), "half of it more or less, every percent of it");
        v.resources.put("gold", RULES.storage(v, "gold") - 1);
        v.resources.put(good, CONTENT.building("market").at(2).shipsFor.get(good));
        long counted = v.stats.get("got:gold");
        ok(v, act("ship", "", market.id, 0, 0, 1), T0);
        assertEquals(RULES.storage(v, "gold"), v.amount("gold"), "what does not fit is lost");
        assertEquals(counted + 1, v.stats.get("got:gold"), "and was never collected");
        v.resources.put("gold", 0L);
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("ship", "", market.id, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("ship", "", v.buildings.get(1).id, 0, 0, 1), T0), "a Farm ships nothing");
    }

    /** Beside every level of the Vault stands what it would keep in this town, with what a wonder and lessons add. */
    @Test
    void everyLevelOfTheVaultSaysWhatItKeepsHere() {
        Village v = town(18);
        Village.Building vault = stand(v, "vault", 1);
        stand(v, "eiffeltower");
        for (int level = 1; level <= CONTENT.building("vault").levels.size(); level++) {
            List<Long> says = List.of(RULES.depot.vaultAt(v, "gold", level), RULES.depot.vaultAt(v, "oil", level));
            assertEquals(CONTENT.building("vault").at(level).vault + 200_000, says.get(0));
            vault.level = level;
            assertEquals(says, List.of(RULES.depot.vaultRoom(v, "gold"), RULES.depot.vaultRoom(v, "oil")));
        }
    }

    @Test
    void theVaultKeepsOneDepositAndPaysForIt() {
        Village v = town(8);
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("deposit", "gold", 0, 0, 0, 100), T0));
        stand(v, "vault");
        long gold = v.amount("gold");
        long room = RULES.depot.vaultRoom(v, "gold");
        assertEquals("BAD_REQUEST", RULES.apply(v, act("deposit", "crowns", 0, 0, 0, 100), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("deposit", "gold", 0, 0, 0, 101), T0));
        ok(v, act("deposit", "gold", 0, 0, 0, 50), T0);
        long kept = VillageRules.portion(room, 50);
        assertEquals(gold - kept, v.amount("gold"));
        assertEquals("BUSY", RULES.apply(v, act("deposit", "food", 0, 0, 0, 50), T0));
        assertEquals(kept, RULES.depot.vaultHolds(v, T0 + 90 * DAY), "no interest before somebody has learned about it");
        v.learned.put("tech-savings", 5);
        int percent = RULES.depot.interest(v);
        assertEquals(kept, RULES.depot.vaultHolds(v, T0 + DAY - 1));
        long more = VillageRules.portion(kept, 100 + percent);
        assertEquals(more, RULES.depot.vaultHolds(v, T0 + 90 * DAY), "once, after a day");
        // it takes a day to get it out again
        ok(v, act("withdraw", "", 0, 0, 0, 1), T0 + DAY);
        assertEquals("NOT_DONE", RULES.apply(v, act("withdraw", "", 0, 0, 0, 1), T0 + 2 * DAY - 1));
        v.resources.put("gold", RULES.storage(v, "gold"));
        assertEquals("STORAGE_FULL", RULES.apply(v, act("withdraw", "", 0, 0, 0, 1), T0 + 2 * DAY));
        v.resources.put("gold", RULES.storage(v, "gold") - 10);
        ok(v, act("withdraw", "", 0, 0, 0, 1), T0 + 2 * DAY);
        assertEquals(more - 10, v.deposited);
        v.resources.put("gold", 0L);
        ok(v, act("withdraw", "", 0, 0, 0, 1), T0 + 2 * DAY);
        assertEquals("", v.deposit);
        assertEquals("NOTHING_THERE", RULES.apply(v, act("withdraw", "", 0, 0, 0, 1), T0 + DAY));
    }

    // ---------------------------------------------------------------- time and Crowns

    @Test
    void timeCostsMoreTheLongerItIs() {
        assertEquals(0, RULES.haste.crownsFor(5 * MINUTE));
        assertEquals(1, RULES.haste.crownsFor(5 * MINUTE + 1));
        assertEquals(23, RULES.haste.crownsFor(HOUR));
        assertEquals(300, RULES.haste.crownsFor(DAY));
        assertEquals(1156, RULES.haste.crownsFor(7 * DAY));
        assertEquals(3588, RULES.haste.crownsFor(28 * DAY));
        long before = 0;
        for (long ms = 0; ms < 30 * DAY; ms += 17 * MINUTE) {
            assertTrue(RULES.haste.crownsFor(ms) >= before);
            before = RULES.haste.crownsFor(ms);
        }
    }

    @Test
    void everyWorkCanBeFinishedAtOnce() {
        Village v = town(9);
        for (String house : List.of("blacksmith", "library", "archive", "barracks")) {
            stand(v, house);
        }
        ok(v, spot(v, "tower"), T0);
        Village.Building tower = v.buildings.get(v.buildings.size() - 1);
        tower.job.endsAt = T0 + 10 * HOUR;
        long crowns = v.amount("crowns");
        assertEquals("NOTHING_THERE", RULES.apply(v, act("finish", "land", 0, 0, 0, 1), T0));
        ok(v, act("finish", "building", tower.id, 0, 0, 1), T0);
        assertEquals(1, tower.level);
        assertEquals(crowns - RULES.haste.crownsFor(10 * HOUR), v.amount("crowns"));
        ok(v, act("study", "soldier", 0, 0, 0, 1), T0);
        ok(v, act("finish", "study", 0, 0, 0, 1), T0);
        assertEquals(2, v.unitLevel("soldier"));
        String lesson = CONTENT.growth.subjects.stream().filter(s -> s.school.equals("library") && s.roots.isEmpty()).findFirst().orElseThrow().id;
        ok(v, act("learn", lesson, 0, 0, 0, 1), T0);
        ok(v, act("finish", "library", 0, 0, 0, 1), T0);
        assertEquals(1, v.learned.get(lesson));
        ok(v, act("train", "soldier", 0, 0, 0, 5), T0);
        ok(v, act("finish", "queue:barracks", 0, 0, 0, 1), T0);
        assertEquals(5, v.inStock("soldier"));
        v.paved = 4;
        ok(v, place("road", 23, 24), T0);
        ok(v, act("upgrade", "", v.buildings.get(v.buildings.size() - 1).id, 0, 0, 1), T0);
        ok(v, act("finish", "paving", 0, 0, 0, 1), T0);
        assertEquals(5, v.paved);
        v.resources.put("crowns", 0L);
        ok(v, act("learn", lesson, 0, 0, 0, 1), T0);
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("finish", "library", 0, 0, 0, 1), T0));
    }

    @Test
    void speedUpsCountMoreWithABetterArchive() {
        Village v = town(9);
        ok(v, spot(v, "tower"), T0);
        Village.Building tower = v.buildings.get(v.buildings.size() - 1);
        tower.job.endsAt = T0 + 29 * HOUR;
        v.bag.put("s-any-60", 30);
        v.bag.put("s-study-15", 1);
        Action a = act("speed", "building", tower.id, 0, 0, 2);
        a.item = "s-study-15";
        assertEquals("BAD_REQUEST", RULES.apply(v, a, T0), "that one is for lessons");
        a.item = "s-any-60";
        ok(v, a, T0);
        assertEquals(T0 + 27 * HOUR, tower.job.endsAt);
        assertEquals(28, v.bag.get("s-any-60"));
        stand(v, "archive", 6);
        a.count = 100;
        ok(v, a, T0);
        assertEquals(1, tower.level);
        assertEquals(28 - 25, v.bag.get("s-any-60"), "an hour counts 8% more, and none is wasted");
        a.item = "s-building-1440";
        assertEquals("NOTHING_THERE", RULES.apply(v, a, T0));
        // the first Archive brings a few
        v.buildings.removeIf(b -> b.type.equals("archive"));
        v.bag.clear();
        ok(v, place("archive", 30, 30), T0);
        RULES.settle(v, T0 + HOUR);
        assertEquals(CONTENT.depot.archiveGift, v.bag);
    }

    @Test
    void manualsRaiseALevelWithoutAPrice() {
        Village v = town(9);
        for (int i = 0; i < 12; i++) {
            ok(v, place("wall", 18 + i, 19), T0);
        }
        int wall = v.buildings.get(v.buildings.size() - 1).id;
        v.bag.put("u-wall", 1);
        v.bag.put("u-general", 2);
        ok(v, act("use", "u-wall", wall, 0, 0, 1), T0);
        assertEquals(1, v.buildings.stream().filter(b -> b.type.equals("wall") && b.level == 2).count(), "one for each piece at the first levels");
        assertEquals("NOTHING_THERE", RULES.apply(v, act("use", "u-wall", wall, 0, 0, 1), T0));
        stand(v, "castle");
        String general = CONTENT.units.stream().filter(u -> u.general && u.era == 6).findFirst().orElseThrow().id;
        Action a = act("use", "u-general", 0, 0, 0, 1);
        a.item = general;
        assertEquals("BAD_REQUEST", RULES.apply(v, a, T0), "nobody to teach");
        v.generals.put(general, new Village.General());
        v.generals.get(general).trained = true;
        v.generals.get(general).level = 1;
        ok(v, a, T0);
        assertEquals(2, v.generals.get(general).level);
        ok(v, act("learn", general, 0, 0, 0, 1), T0);
        assertEquals("BUSY", RULES.apply(v, a, T0));
        assertEquals(1, v.bag.get("u-general"));
    }

    /** As many manuals as the level asks for that is reached, for each piece that is chosen, and as many free citizens as the upgrade. A Bastion is raised by its price alone. */
    @Test
    void manualsRaiseSeveralPiecesOfWall() {
        Village v = town(12);
        v.buildings.removeIf(b -> CONTENT.building(b.type).is("wall"));
        List<Village.Building> row = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ok(v, place("wall", 18 + i, 19), T0);
            row.add(v.buildings.get(v.buildings.size() - 1));
        }
        row.forEach(w -> w.level = 7);
        v.bag.put("u-wall", 3 * 2 + 1);
        Action a = act("use", "u-wall", row.get(0).id, 0, 0, 3);
        a.item = row.get(2).id + "," + row.get(3).id;
        ok(v, a, T0);
        assertEquals(List.of(8, 7, 8, 8), row.stream().map(w -> w.level).toList());
        assertEquals(1, v.bag.get("u-wall"), "two for each from level 7 to level 8");
        assertEquals(8L, v.stats.get("level:wall"));
        assertEquals("NOTHING_THERE", RULES.apply(v, act("use", "u-wall", row.get(1).id, 0, 0, 1), T0));
        row.get(1).level = 8;
        v.bag.put("u-wall", 6);
        v.numbered = new TreeMap<>(Map.of(7_001, row.get(1).id)); // it has been put up a moment ago, and the device has a number of its own for it
        a = act("use", "u-wall", row.get(0).id, 0, 0, 2);
        a.item = "-7001";
        ok(v, a, T0);
        v.numbered = null;
        assertEquals(List.of(9, 9, 8, 8), row.stream().map(w -> w.level).toList(), "three for each from level 8 to level 9");
        assertNull(v.bag.get("u-wall"));

        v.bag.put("u-wall", 50);
        assertEquals("BAD_REQUEST", RULES.apply(v, act("use", "u-wall", stand(v, "bastion", 1).id, 0, 0, 1), T0));
        Village.Building gate = stand(v, "gate", 1);
        while (RULES.citizens(v) > RULES.busyCitizens(v)) {
            Village.Building site = stand(v, "tower", 1);
            site.job = new Village.Job();
            site.job.endsAt = T0 + DAY;
        }
        a = act("use", "u-wall", gate.id, 0, 0, 1);
        assertEquals("NO_CITIZEN", RULES.apply(v, a, T0));
        assertTrue(RULES.lacks(v, a, T0).get("citizens") > 0);
        v.buildings.removeIf(b -> b.job != null);
        ok(v, a, T0);
        assertEquals(List.of(2, 49), List.of(gate.level, v.bag.get("u-wall")));
    }

    /** What makes an Artifact or a commander better is no lesson: only the speed-ups for any work are good for it. */
    @Test
    void speedUpsForLearningAreForLessonsOnly() {
        Content.ItemDef learning = CONTENT.items.stream().filter(i -> i.speeds.equals(Haste.STUDY)).findFirst().orElseThrow(), any = CONTENT.item("s-any-5");
        for (String house : List.of("library", "library+", "university", "castle", "dronefactory", Haste.STUDY, Haste.SECOND_STUDY)) {
            assertTrue(Haste.suits(learning, house) && Haste.suits(any, house), house);
        }
        for (String house : List.of(Museum.HOUSE, Command.LESSON)) {
            assertFalse(Haste.suits(learning, house), house);
            assertTrue(Haste.suits(any, house), house);
        }
    }

    /** Crowns make up for what is missing for troops as far as the stores could hold it. For a building it does not matter how large they are. */
    @Test
    void whatTheStoresCannotHoldIsNotSoldForTroops() {
        Village v = town(6);
        v.buildings.removeIf(b -> !CONTENT.building(b.type).category.equals("core") && b.level > 0 && CONTENT.building(b.type).at(b.level).stores.size() > 0);
        v.bag.clear();
        v.resources.put("crowns", 1_000_000L);
        v.resources.put("food", 0L);
        v.resources.put("gold", 0L);
        for (int i = 0; i < 8; i++) {
            stand(v, "barracks", 6);
        }
        long room = RULES.storage(v, "food");
        long each = RULES.trainPrice(v, "soldier").get("food");
        int most = (int) (room / each);
        assertTrue(RULES.orderable(v, "soldier") > most, RULES.orderable(v, "soldier") + " soldiers cost more than the " + room + " food for which there is room: " + most);
        Action a = act("train", "soldier", 0, 0, 0, most + 1);
        a.crowns = true;
        RULES.settle(v, T0);
        String before = v.digest();
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0));
        assertEquals(before, v.digest());
        assertFalse(RULES.haste.holds(v, RULES.lacks(v, a, T0)));
        a.count = most;
        ok(v, a, T0);
        v.queues.clear();
        a = act("upgrade", "", stand(v, "tower", 3).id, 0, 0, 1);
        a.crowns = true;
        assertFalse(RULES.haste.holds(v, RULES.lacks(v, a, T0)));
        ok(v, a, T0);
    }

    /** Nobody is free for something: the work that costs the least ends first, and only as many as it takes. */
    @Test
    void theCheapestWorkEndsForWhoeverIsNeeded() {
        Village v = town(9);
        v.buildings.removeIf(b -> b.type.equals("house"));
        stand(v, "house", 1);
        stand(v, "house", 1);
        assertEquals(8, RULES.citizens(v));
        Village.Building[] works = new Village.Building[3];
        for (int i = 0; i < 3; i++) {
            works[i] = stand(v, List.of("tower", "farm", "wall").get(i), 1);
            works[i].job = new Village.Job();
            works[i].job.endsAt = T0 + List.of(9, 5, 30).get(i) * HOUR;
        }
        int prey = v.things.get(0).id; // a hunter is home for a single Crown
        v.things.get(0).errand = new Village.Errand();
        v.things.get(0).errand.endsAt = T0 + 40_000;
        assertEquals(3 + 2 + 1 + 1, RULES.busyCitizens(v));
        Action a = spot(v, "tower");
        assertEquals("NO_CITIZEN", RULES.apply(v, a, T0));
        Map<String, Long> lacks = RULES.lacks(v, a, T0);
        assertEquals(Map.of("citizens", 2L), lacks);
        assertNull(v.lacking);
        assertEquals(List.of(prey), RULES.haste.toFree(v, 1, T0).stream().map(h -> h.building).toList(), "the hunter is back first and costs the least");
        assertEquals(List.of(prey, works[1].id), RULES.haste.toFree(v, 2, T0).stream().map(h -> h.building).toList(), "and then the Farm");
        assertEquals(List.of(prey, works[1].id, works[0].id), RULES.haste.toFree(v, 4, T0).stream().map(h -> h.building).toList());
        assertEquals(List.of(prey, works[1].id, works[0].id, works[2].id), RULES.haste.toFree(v, 7, T0).stream().map(h -> h.building).toList());
        assertNull(RULES.haste.toFree(v, 8, T0), "all of them together are not enough");
        assertTrue(RULES.haste.toFree(v, 0, T0).isEmpty());
        long crowns = v.amount("crowns");
        List<Haste.Hold> ends = RULES.haste.toFree(v, lacks.get("citizens"), T0);
        assertEquals(List.of(1L, RULES.haste.crownsFor(5 * HOUR)), ends.stream().map(h -> h.crowns).toList());
        assertEquals(List.of(1, 2), ends.stream().map(h -> h.citizens).toList());
        for (Haste.Hold h : ends) {
            ok(v, act("finish", h.what, h.building, 0, 0, 1), T0);
        }
        assertEquals(crowns - 1 - RULES.haste.crownsFor(5 * HOUR), v.amount("crowns"));
        ok(v, a, T0);
    }

    /** New land, roads, lessons with helpers, and whoever is out on the land or at sea hold citizens too, and can end in the same way. */
    @Test
    void everythingThatHoldsCitizensCanEnd() {
        Village v = town(18);
        stand(v, "university");
        for (int i = 0; i < 3; i++) {
            stand(v, "house");
        }
        Village.Clearing c = new Village.Clearing();
        c.plot = 70;
        c.endsAt = T0 + HOUR;
        v.clearings.add(c);
        v.paving = new Village.Job();
        v.paving.endsAt = T0 + 2 * HOUR;
        Village.Lesson l = new Village.Lesson();
        l.subject = CONTENT.growth.subjects.stream().filter(s -> s.citizens > 0).findFirst().orElseThrow().id;
        l.endsAt = T0 + 3 * HOUR;
        v.lessons.put("university", l);
        Village.Building tree = stand(v, "fruittree", 1);
        tree.errand = new Village.Errand();
        tree.errand.endsAt = T0 + 20_000;
        v.things.get(0).errand = new Village.Errand();
        v.things.get(0).errand.endsAt = T0 + 10 * MINUTE;
        for (int hours : new int[] {-1, 4}) { // the ship of the first slot is back already
            Village.Voyage ship = new Village.Voyage();
            ship.to = CONTENT.expeditions.ports.get(v.voyages.size()).id;
            ship.endsAt = T0 + hours * HOUR;
            ship.back = hours < 0;
            v.voyages.add(ship);
        }
        stand(v, "dock");
        int busy = RULES.busyCitizens(v);
        List<Haste.Hold> all = RULES.haste.toFree(v, busy, T0);
        assertEquals(List.of("errand", "errand", "land", "paving", "university", "voyage"), all.stream().map(h -> h.what).toList());
        assertEquals(List.of(tree.id, v.things.get(0).id, 70, 0, 0, 1), all.stream().map(h -> h.building).toList());
        assertEquals(busy, all.stream().mapToInt(h -> h.citizens).sum());
        for (Haste.Hold h : all) {
            ok(v, act("finish", h.what, h.building, 0, 0, 1), T0);
        }
        assertEquals(0, RULES.busyCitizens(v));
    }

    @Test
    void whatIsMissingCanBeBoughtWithCrowns() {
        Village v = town(6);
        v.resources.put("gold", 0L);
        Action a = spot(v, "tower");
        String before = v.digest();
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0));
        RULES.settle(v, T0);
        a.crowns = true;
        long crowns = v.amount("crowns");
        long price = CONTENT.building("tower").at(1).cost.get("gold");
        ok(v, a, T0);
        assertEquals(0, v.amount("gold"));
        assertEquals(90, price);
        assertEquals(crowns - 1, v.amount("crowns"), "100 gold cost one Crown, 1000 cost six");
        assertNull(v.lacking);
        // refused for another reason: nothing is bought
        a = place("tower", 24, 24);
        a.crowns = true;
        String after = v.digest();
        assertEquals("NO_ROOM", RULES.apply(v, a, T0));
        assertEquals(after, v.digest());
        v.resources.put("crowns", 0L);
        a = spot(v, "tower");
        a.crowns = true;
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0 + DAY));
        assertEquals(0, v.amount("crowns"));
        assertFalse(before.equals(after));
        // Rubies cannot be bought
        assertEquals(-1, RULES.haste.worth(v, Map.of("rubies", 1L)));
        assertEquals(2 * CONTENT.haste.goods.get("silk") + 1, RULES.haste.worth(v, Map.of("silk", 2L, "food", 1L)));
    }

    /** Between the player's yes and the server's work somebody may have been robbed. Then it is not done for far more Crowns than were shown. */
    @Test
    void nobodyPaysFarMoreCrownsThanAgreed() {
        Village v = town(6);
        v.resources.put("crowns", 100_000L);
        v.resources.put("gold", 0L);
        v.resources.put("food", 0L);
        RULES.settle(v, T0);
        Action a = v.buildings.stream().map(b -> act("upgrade", "", b.id, 0, 0, 1)).filter(b -> RULES.lacks(v, b, T0) != null && RULES.haste.worth(v, RULES.lacks(v, b, T0)) > 20).findFirst().orElseThrow();
        long price = RULES.haste.worth(v, RULES.lacks(v, a, T0));
        String before = v.digest();
        a.crowns = true;
        a.agreed = price / 2;
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0));
        assertEquals(before, v.digest());
        a.agreed = price - 1; // that is only the time that has gone by
        ok(v, a, T0);
        assertEquals(100_000 - price, v.amount("crowns"));
    }

    @Test
    void aSecondLessonNeedsASecondDesk() {
        Village v = town(9);
        stand(v, "library");
        List<String> open = CONTENT.growth.subjects.stream().filter(s -> s.school.equals("library") && s.roots.isEmpty()).map(s -> s.id).toList();
        ok(v, act("learn", open.get(0), 0, 0, 0, 1), T0);
        assertEquals("BUSY", RULES.apply(v, act("learn", open.get(1), 0, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("desk", "castle", 0, 0, 0, 1), T0));
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("desk", "university", 0, 0, 0, 1), T0));
        ok(v, act("desk", "library", 0, 0, 0, 1), T0);
        assertEquals("ALREADY_DONE", RULES.apply(v, act("desk", "library", 0, 0, 0, 1), T0));
        assertEquals("BUSY", RULES.apply(v, act("learn", open.get(0), 0, 0, 0, 1), T0), "the same one twice");
        ok(v, act("learn", open.get(1), 0, 0, 0, 1), T0);
        assertEquals("BUSY", RULES.apply(v, act("learn", open.get(2), 0, 0, 0, 1), T0));
        ok(v, act("finish", "library+", 0, 0, 0, 1), T0);
        assertEquals(1, v.learned.get(open.get(1)));
        ok(v, act("cancelLesson", "library", 0, 0, 0, 1), T0);
        assertTrue(v.lessons.isEmpty());
    }

    /** A thousand Crowns for a second upgrade at the Blacksmith, of troops or of a coalition. The second one moves on to the first place as soon as that is free, so an app that knows only that one finds it there. */
    @Test
    void theBlacksmithHasASecondPlaceForCrowns() {
        Village v = town(12);
        Village.Building smith = stand(v, "blacksmith", 5);
        stand(v, "embassy");
        v.unitLevels.put("archer", 1);
        v.unitLevels.put("cavalry", 1);
        String coalition = CONTENT.coalitions.stream().filter(c -> c.house == 1).findFirst().orElseThrow().id;
        ok(v, act("study", "soldier", 0, 0, 0, 1), T0);
        assertEquals("BUSY", RULES.apply(v, act("study", coalition, 0, 0, 0, 1), T0));
        long crowns = v.amount("crowns");
        ok(v, act("desk", "blacksmith", 0, 0, 0, 1), T0);
        assertEquals(crowns - 1000, v.amount("crowns"));
        assertEquals("BUSY", RULES.apply(v, act("study", "soldier", 0, 0, 0, 1), T0), "the same one twice");
        ok(v, act("study", coalition, 0, 0, 0, 1), T0);
        assertEquals("BUSY", RULES.apply(v, act("study", "archer", 0, 0, 0, 1), T0));
        assertEquals(List.of("soldier", coalition), List.of(v.study.unit, v.secondStudy.unit));

        assertEquals("NOTHING_THERE", RULES.apply(v, act("cancelStudy", "archer", 0, 0, 0, 1), T0));
        ok(v, act("cancelStudy", "", 0, 0, 0, 1), T0); // the app of yesterday means the first one
        assertEquals(coalition, v.study.unit);
        assertNull(v.secondStudy);
        ok(v, act("study", "archer", 0, 0, 0, 1), T0);
        ok(v, act("cancelStudy", "archer", 0, 0, 0, 1), T0);
        assertEquals(coalition, v.study.unit);
        assertNull(v.secondStudy);

        ok(v, act("study", "archer", 0, 0, 0, 1), T0);
        crowns = v.amount("crowns");
        long price = RULES.haste.crownsFor(v.secondStudy.endsAt - T0);
        assertEquals(price, RULES.haste.crownsToEnd(v, "study+", v.secondStudy.endsAt - T0), "the last minutes are free here as well");
        ok(v, act("finish", "study+", 0, 0, 0, 1), T0);
        assertEquals(crowns - price, v.amount("crowns"));
        assertEquals(2, v.unitLevel("archer"));
        assertEquals(coalition, v.study.unit);
        assertNull(v.secondStudy);

        ok(v, act("study", "soldier", 0, 0, 0, 1), T0);
        String hour = CONTENT.items.stream().filter(i -> i.minutes == 60 && i.speeds.equals("any")).findFirst().orElseThrow().id;
        v.bag.put(hour, 1);
        long ends = v.secondStudy.endsAt = T0 + 10 * HOUR;
        v.study.endsAt = T0 + 20 * HOUR;
        Action a = act("speed", "study+", 0, 0, 0, 1);
        a.item = hour;
        ok(v, a, T0);
        assertEquals(ends - HOUR, v.secondStudy.endsAt);
        ends = v.study.endsAt;
        assertEquals("BUSY", RULES.apply(v, act("upgrade", "", smith.id, 0, 0, 1), T0 + 10 * HOUR), "one is done, but the other is still under way");
        assertEquals(1, RULES.studiesDone(v, T0 + 10 * HOUR));
        ok(v, act("claimStudy", "", 0, 0, 0, 1), T0 + 10 * HOUR);
        assertEquals(2, v.unitLevel("soldier"));
        assertEquals(ends, v.study.endsAt);
        assertNull(v.secondStudy);
        ok(v, act("study", "cavalry", 0, 0, 0, 1), T0 + 10 * HOUR);
        long done = v.stats.get("researched");
        long late = Math.max(v.study.endsAt, v.secondStudy.endsAt);
        assertEquals(2, RULES.studiesDone(v, late));
        ok(v, act("claimStudy", "", 0, 0, 0, 1), late); // both with one tap
        assertEquals(done + 2, v.stats.get("researched"));
        assertEquals(List.of(2, 2), List.of(v.unitLevel(coalition), v.unitLevel("cavalry")));
        assertNull(v.study);
        assertNull(v.secondStudy);
    }

    /** No lesson shortens it: Heritage speaks of the Eiffel Tower. */
    @Test
    void aTreatyForCrownsNeedsAPauseAfterwards() {
        Village v = town(6);
        v.learned.put("tech-heritage", 5);
        ok(v, act("treaty", "", 0, 1, 0, 1), T0);
        assertEquals(3 * DAY, v.truceMs);
        assertEquals("NOT_DONE", RULES.apply(v, act("treaty", "", 0, 0, 0, 1), T0 + 14 * DAY - 1));
        ok(v, act("treaty", "", 0, 0, 0, 1), T0 + 14 * DAY);
        assertEquals("BAD_REQUEST", RULES.apply(v, act("treaty", "", 0, 3, 0, 1), T0 + 40 * DAY));
    }

    @Test
    void whoeverFellIsTrainedAgain() {
        Village v = town(6);
        assertEquals("NOTHING_THERE", RULES.apply(v, act("retrain", "", 0, 0, 0, 1), T0));
        v.lost.put("soldier", 6);
        v.lost.put("archer", 500);
        assertEquals("CAPACITY", RULES.apply(v, act("retrain", "", 0, 0, 0, 1), T0));
        stand(v, "barracks");
        Map<String, Integer> who = RULES.haste.replacements(v);
        assertTrue(who.get("archer") < 500 && who.get("archer") > 0);
        long food = v.amount("food");
        long price = RULES.haste.replacePrice(v, RULES.haste.replacements(v)).getOrDefault("food", 0L);
        ok(v, act("retrain", "", 0, 0, 0, 1), T0);
        assertEquals(food - price, v.amount("food"));
        assertEquals(Map.of("archer", 500 - who.get("archer"), "soldier", 6), v.lost);
        assertTrue(RULES.usedCapacity(v, "barracks") <= RULES.capacity(v, "barracks"));
        RULES.settle(v, T0 + 30 * DAY);
        assertEquals(who, v.stock);
    }

    @Test
    void theFallenAreNotTrainedAgainBeforeTheIronAge() {
        Village v = town(3);
        stand(v, "barracks");
        v.lost.put("soldier", 1);
        assertEquals("ERA_REQUIRED", RULES.apply(v, act("retrain", "", 0, 0, 0, 1), T0));
        assertEquals(Map.of("soldier", 1), v.lost, "the town remembers them");
        v.buildings.get(0).level = 4;
        ok(v, act("retrain", "", 0, 0, 0, 1), T0);
    }

    /** The queue has only so much room, and only a dozen different orders can wait in it. Who does not come now stays on the list, but nobody whom the Camp has outgrown. */
    @Test
    void whoeverFindsNoPlaceInTheQueueCanBeTrainedAgainLater() {
        Village v = town(18);
        for (int i = 0; i < 3; i++) {
            stand(v, "barracks");
        }
        List.of("blacksmith", "factory", "mercenarycamp").forEach(house -> stand(v, house));
        v.unitLevels.put("archer", 1);
        v.stock.clear();
        v.queues.clear();
        int gun = RULES.spaceOf(v, "machinegun");
        int fits = RULES.queueRoom(v, "factory") / gun;
        assertTrue(fits * gun < RULES.capacity(v, "factory") - 2 * gun, "the quarters have room for more of them than the queue");
        v.lost.put("machinegun", fits + 2);
        String old = CONTENT.tactics.stream().filter(t -> t.houseTo > 0 && t.houseTo < RULES.facilityLevel(v, "mercenarycamp")).findFirst().orElseThrow().id;
        v.lost.put(old, 1);
        assertEquals(Map.of("machinegun", fits), RULES.haste.replacements(v));
        ok(v, act("retrain", "", 0, 0, 0, 1), T0);
        assertEquals(fits, v.queues.get("factory").batches.get(0).count);
        assertEquals(Map.of("machinegun", 2), v.lost);
        assertEquals("CAPACITY", RULES.apply(v, act("retrain", "", 0, 0, 0, 1), T0));
        assertEquals("LIMIT_REACHED", RULES.apply(v, act("train", "machinegun", 0, 0, 0, 1), T0), "just as with a single one");
        v.queues.get("factory").batches.clear();
        ok(v, act("train", "machinegun", 0, 0, 0, 1), T0);
        assertEquals(Map.of("machinegun", 1), v.lost, "one has been trained by hand");
        ok(v, act("retrain", "", 0, 0, 0, 1), T0);
        assertEquals(2, v.queues.get("factory").batches.get(0).count);
        assertTrue(v.lost.isEmpty());

        for (int i = 0; i < 12; i++) {
            ok(v, act("train", i % 2 == 0 ? "soldier" : "archer", 0, 0, 0, 1), T0);
        }
        v.lost.put("archer", 1); // joins the last ones
        v.lost.put("cavalry", 1);
        assertEquals(Map.of("archer", 1), RULES.haste.replacements(v));
        ok(v, act("retrain", "", 0, 0, 0, 1), T0);
        assertEquals(12, v.queues.get("barracks").batches.size());
        assertEquals(Map.of("cavalry", 1), v.lost);
    }

    /** A Mercenary Camp that has grown trains some of its mercenaries no more, and then nobody waits for them either. */
    @Test
    void outgrownMercenariesAreForgotten() {
        for (Content.TacticDef t : CONTENT.tactics) {
            if (t.houseTo == 0 || !t.facility.equals("mercenarycamp") || t.houseTo >= CONTENT.building("mercenarycamp").levels.size()) {
                continue;
            }
            Village v = town(18);
            Village.Building camp = stand(v, "mercenarycamp", t.houseTo);
            v.lost.put(t.id, 2);
            v.lost.put("soldier", 1);
            assertNotNull(RULES.trainPrice(v, t.id), t.id);
            camp.job = new Village.Job();
            camp.job.endsAt = T0;
            RULES.settle(v, T0);
            assertEquals(t.houseTo + 1, camp.level);
            assertEquals(Map.of("soldier", 1), v.lost, t.id);
        }
    }

    /** What the hall offers is what can be ordered: one more is always refused. */
    @Test
    void aHallOffersAsManyAsItAccepts() {
        for (int era : new int[] {3, 9, 18}) {
            Village plain = town(era);
            List.of("blacksmith", "barracks", "factory", "airstrip", "waracademy", "mercenarycamp").forEach(house -> stand(plain, house));
            CONTENT.units.stream().filter(u -> u.trainable && RULES.allows(plain, u)).forEach(u -> plain.unitLevels.put(u.id, 1));
            for (String r : List.of("food", "gold", "oil")) {
                plain.resources.put(r, 1_000_000_000L);
            }
            for (String item : java.util.stream.Stream.concat(CONTENT.units.stream().filter(u -> u.trainable && RULES.knows(plain, u)).map(u -> u.id),
                    CONTENT.tactics.stream().filter(t -> RULES.trainPrice(plain, t.id) != null && t.house <= RULES.facilityLevel(plain, t.facility)).map(t -> t.id)).toList()) {
                Village v = copy(plain);
                int most = RULES.orderable(v, item);
                assertTrue(List.of("CAPACITY", "LIMIT_REACHED").contains(RULES.apply(v, act("train", item, 0, 0, 0, most + 1), T0)), item);
                if (most > 0) {
                    ok(v, act("train", item, 0, 0, 0, most), T0);
                    assertEquals(0, RULES.orderable(v, item));
                }
            }
        }
    }
}
