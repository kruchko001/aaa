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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import com.astra.sim.BattleRecord;
import java.util.List;
import java.util.Map;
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
            assertEquals(d.amounts.get(2), v.amount(d.pays));
            assertNull(v.lying(prey.id));
            hunted++;
        }
        assertEquals(hunted, v.stats.get("hunted"));
        assertEquals(hunted, v.stats.entrySet().stream().filter(e -> e.getKey().startsWith("hunted:")).mapToLong(Map.Entry::getValue).sum(), "each kind is counted on its own as well");
        long found = RULES.depot.goodsHeld(v) - goods;
        assertTrue(found > 0 && found < hunted, "now and then a trade good: " + found);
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
        assertEquals(food + RULES.land.gain(v, CONTENT.thing("fruittree")), v.amount("food"));
        assertEquals("NOT_DONE", RULES.apply(v, act("work", "", tree.id, 0, 0, 1), ripe + MINUTE));
        long price = RULES.land.placePrice(v, CONTENT.building("fruittree")).get("gold");
        int have = (int) v.buildings.stream().filter(b -> b.type.equals("fruittree")).count();
        assertEquals(CONTENT.land.rising.get("fruittree").get(have).get("gold"), price, "what the next one costs");
        ok(v, act("raze", "", tree.id, 0, 0, 1), ripe + MINUTE);
        assertEquals(CONTENT.land.rising.get("fruittree").get(have - 1).get("gold"), RULES.land.placePrice(v, CONTENT.building("fruittree")).get("gold"));
    }

    // ---------------------------------------------------------------- roads

    @Test
    void roadsEarnWhenTheyLeadToTheTownCenter() {
        Village v = town(4);
        v.buildings.removeIf(b -> !b.type.equals("towncenter"));
        stand(v, "market"); // somewhere to keep the gold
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
            assertEquals(RULES.land.most(v, CONTENT.land.groups.get(0)), v.things.stream().filter(t -> CONTENT.thing(t.kind).group.equals(Land.GAME)).count(), "all there is room for");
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
        v.resources.put("silk", (long) RULES.depot.goodsRoom(v));
        assertEquals("CAPACITY", RULES.apply(v, act("buyGoods", "", 0, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("buyGoods", "", 0, 2, 0, 1), T0));
    }

    @Test
    void aShipmentTakesOneKindOfTradeGood() {
        Village v = town(6);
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
        ok(v, act("ship", "", market.id, 0, 0, 1), T0);
        assertEquals(RULES.storage(v, "gold"), v.amount("gold"), "what does not fit is lost");
        v.resources.put("gold", 0L);
        assertEquals("NOT_ENOUGH", RULES.apply(v, act("ship", "", market.id, 0, 0, 1), T0));
        assertEquals("BAD_REQUEST", RULES.apply(v, act("ship", "", v.buildings.get(1).id, 0, 0, 1), T0), "a Farm ships nothing");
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

    @Test
    void aTreatyForCrownsNeedsAPauseAfterwards() {
        Village v = town(6);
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
        assertTrue(v.lost.isEmpty());
        assertTrue(RULES.usedCapacity(v, "barracks") <= RULES.capacity(v, "barracks"));
        RULES.settle(v, T0 + 30 * DAY);
        assertEquals(who, v.stock);
    }
}
