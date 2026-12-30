package com.astra.rules;

import static com.astra.rules.LandTest.DAY;
import static com.astra.rules.LandTest.HOUR;
import static com.astra.rules.LandTest.copy;
import static com.astra.rules.LandTest.ok;
import static com.astra.rules.LandTest.town;
import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.place;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.DropsDef;
import com.astra.content.Content.EventBuildingDef;
import com.astra.sim.BattleRecord;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What events leave in a town: a building for some days, and Supply Drops. That only one stands at a time, and what each kind brings, is known. */
class EventBuildingsTest {
    static final EventBuildings HERE = RULES.eventBuildings;

    private static EventBuildingDef def(String id) {
        return CONTENT.eventBuilding(id);
    }

    /** Puts it up on the first free place. */
    private static String build(Village v, String type, long now) {
        BuildingDef d = CONTENT.building(type);
        for (int at = 0; at < 60 * 60; at++) {
            if (RULES.free(v, d, 0, at % 60, at / 60, -1)) {
                return RULES.apply(v, place(type, at % 60, at / 60), now);
            }
        }
        throw new AssertionError("no room");
    }

    private static Village with(int era, String type) {
        Village v = town(era);
        v.bag.put(def(type).item, 1);
        assertEquals("OK", build(v, type, T0));
        return v;
    }

    private static Action collect(Village v) {
        return act("collect", "", HERE.standing(v).id, 0, 0, 1);
    }

    @Test
    void itComesOutOfTheInventoryAndStandsForItsDays() {
        assertEquals(4, CONTENT.events.buildings.size());
        for (EventBuildingDef d : CONTENT.events.buildings) {
            Village v = town(9);
            assertEquals("NOTHING_THERE", build(v, d.id, T0));
            v.bag.put(d.item, 2);
            assertEquals("BAD_REQUEST", RULES.apply(v, act("use", d.item, 0, 0, 0, 1), T0), "it needs a place");
            Map<String, Long> before = new TreeMap<>(v.resources);
            assertEquals("OK", build(v, d.id, T0));
            assertEquals(before, v.resources, "it costs nothing");
            assertEquals(0, RULES.busyCitizens(v));
            assertEquals(1, v.bag.get(d.item));
            Village.Building b = HERE.standing(v);
            assertEquals(1, b.level);
            assertEquals("ONE_AT_A_TIME", build(v, d.id, T0 + HOUR));
            assertEquals(1, v.bag.get(d.item), "a refused one stays in the inventory");
            ok(v, act("copyPlan", "town1", 0, 0, 0, 1), T0 + HOUR);
            assertTrue(v.plans.get("town1").containsKey(b.id));

            long end = T0 + d.days * DAY;
            RULES.settle(v, end - 1);
            assertEquals(b, HERE.standing(v));
            RULES.settle(v, end);
            assertNull(HERE.standing(v), "it goes by itself");
            assertFalse(v.plans.get("town1").containsKey(b.id));
            assertEquals("OK", build(v, d.id, end));
            assertEquals("OK", RULES.apply(v, act("raze", "", HERE.standing(v).id, 0, 0, 1), end), "or somebody takes it down");
            assertNull(HERE.standing(v));
        }
    }

    @Test
    void theSafeHouseBringsTradeGoods() {
        Village v = with(5, "safehouse");
        long before = CONTENT.currencies.stream().filter(c -> c.good).mapToLong(c -> v.amount(c.id)).sum();
        assertEquals("NOTHING_THERE", RULES.apply(v, collect(v), T0 + 8 * HOUR - 1));
        ok(v, collect(v), T0 + 8 * HOUR);
        long now = CONTENT.currencies.stream().filter(c -> c.good).mapToLong(c -> v.amount(c.id)).sum();
        assertEquals(def("safehouse").brings.goods, now - before);
        assertEquals(now - before, v.cargo.values().stream().mapToLong(n -> n).sum(), "what came is noted");
        assertEquals("NOTHING_THERE", RULES.apply(v, collect(v), T0 + 9 * HOUR), "the next ones take as long again");
        ok(v, collect(v), T0 + 40 * HOUR);
        assertEquals("NOTHING_THERE", RULES.apply(v, collect(v), T0 + 41 * HOUR), "nothing gathers while nobody comes");
    }

    @Test
    void theReserveHoldsOilOrGold() {
        for (int era : new int[] {5, 7, 8, 18}) {
            Village v = with(era, "petroleumreserve");
            String what = era < 8 ? "gold" : "oil";
            long worth = VillageRules.portion(CONTENT.eras.get(era - 1).wage.get(what), def("petroleumreserve").share);
            long later = T0 + 23 * HOUR;
            RULES.settle(v, later);
            v.resources.put(what, RULES.storage(v, what));
            assertEquals("STORAGE_FULL", RULES.apply(v, collect(v), later), "in age " + era);
            v.resources.put(what, 0L);
            ok(v, collect(v), later);
            assertEquals(Math.min(worth, RULES.storage(v, what)), v.amount(what));
            assertEquals(Map.of(what, v.amount(what)), v.cargo);
        }
    }

    @Test
    void theConsulateFillsUpAnArmy() {
        Village v = with(9, "frenchconsulate");
        String army = HERE.army(v, HERE.standing(v));
        int most = def("frenchconsulate").most;
        assertTrue(CONTENT.tactic(army).facility.equals(Goods.STRONGHOLD));
        assertEquals("CAPACITY", RULES.apply(v, collect(v), T0 + 8 * HOUR), "there is no Stronghold");
        stand(v, Goods.STRONGHOLD);
        v.stock.put(army, 1);
        ok(v, collect(v), T0 + 8 * HOUR);
        assertEquals(most, v.stock.get(army), "it fills up and does not add");
        assertEquals("LIMIT_REACHED", RULES.apply(v, collect(v), T0 + 16 * HOUR));

        v.stock.remove(army);
        ok(v, collect(v), T0 + 16 * HOUR);
        v.stock.remove(army);
        int id = HERE.standing(v).id;
        v.bag.put("s-any-480", 1);
        Action quick = act("speed", Haste.SENDING, id, 0, 0, 1);
        quick.item = "s-any-480";
        assertEquals("BAD_REQUEST", RULES.apply(v, quick, T0 + 17 * HOUR), "a speed-up does not reach so far");
        long crowns = v.amount("crowns");
        ok(v, act("finish", Haste.SENDING, id, 0, 0, 1), T0 + 17 * HOUR);
        assertEquals(RULES.haste.crownsFor(7 * HOUR), crowns - v.amount("crowns"));
        ok(v, collect(v), T0 + 17 * HOUR);
        assertEquals(most, v.stock.get(army));
        Village other = with(9, "safehouse");
        assertEquals("NOTHING_THERE", RULES.apply(other, act("finish", Haste.SENDING, HERE.standing(other).id, 0, 0, 1), T0), "only an army comes sooner for Crowns");
    }

    @Test
    void theWorkshopPacksPresents() {
        Village v = with(6, "presentworkshop");
        ok(v, collect(v), T0 + 8 * HOUR);
        assertEquals(1, v.bag.get("present"));
        ok(v, act("use", "present", 0, 0, 0, 1), T0 + 8 * HOUR);
        assertFalse(v.bag.containsKey("present"));
        assertFalse(v.cargo.isEmpty());
    }

    /** Nobody can attack it, defend it or grow by it, and no shop sells it. */
    @Test
    void itIsNothingToFightFor() {
        Village v = with(9, "safehouse");
        Village plain = town(9);
        assertEquals(RULES.xp(plain), RULES.xp(v));
        BattleRecord r = new RecordBuilder(CONTENT, RULES).build(town(9), RecordBuilder.layoutOf(v), "", Map.of(), 1);
        assertTrue(r.structures.stream().noneMatch(s -> s.type.equals("safehouse")));
        assertTrue(new RecordBuilder(CONTENT, RULES).warLayoutOf(v).stream().noneMatch(p -> p.type.equals("safehouse")));
        assertTrue(RULES.advisor.tips(v, T0).stream().noneMatch(t -> t.def.category.equals(EventBuildings.EVENT)));
        assertEquals("MAX_LEVEL", RULES.apply(v, act("upgrade", "", HERE.standing(v).id, 0, 0, 1), T0));
    }

    // ---------------------------------------------------------------- Supply Drops of events

    private static long lying(Village v) {
        return v.things.stream().filter(t -> t.kind.equals(Emissary.DROP)).count();
    }

    @Test
    void supplyDropsComeOneAfterTheOtherAndVanishWithTheirEvent() {
        DropsDef d = new DropsDef();
        d.brings = "supplydrop";
        d.hours = 12;
        d.most = 2;
        Village v = town(6);
        long end = T0 + 3 * DAY;
        RULES.emissary.send(v, "storm", d, end, T0);
        assertEquals(1, lying(v), "the first one at once");
        RULES.emissary.send(v, "storm", d, end, T0 + 11 * HOUR);
        assertEquals(1, lying(v));
        RULES.emissary.send(v, "front", d, end + DAY, T0 + 11 * HOUR);
        assertEquals(2, lying(v), "every event sends its own");
        RULES.emissary.send(v, "storm", d, end, T0 + 12 * HOUR);
        assertEquals(3, lying(v));
        assertFalse(RULES.emissary.due(v, "storm", d, end, T0 + 30 * HOUR), "never too many");

        Village.Thing drop = v.things.stream().filter(t -> t.until == end).findFirst().orElseThrow();
        Village device = copy(v);
        device.luck = 0;
        Action open = act("work", "", 0, drop.id, 0, 1);
        ok(v, open, T0 + 30 * HOUR);
        ok(device, open, T0 + 30 * HOUR);
        assertEquals(2, lying(device));
        assertTrue(RULES.emissary.due(v, "storm", d, end, T0 + 30 * HOUR), "there is room again");
        assertFalse(v.cargo.isEmpty());

        RULES.settle(v, end - 1);
        assertEquals(2, lying(v));
        RULES.settle(v, end);
        assertEquals(1, lying(v), "unopened ones vanish");
        RULES.settle(v, end + DAY);
        assertEquals(0, lying(v));
    }
}
