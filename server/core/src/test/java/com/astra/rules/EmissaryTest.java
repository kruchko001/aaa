package com.astra.rules;

import static com.astra.rules.LandTest.DAY;
import static com.astra.rules.LandTest.HOUR;
import static com.astra.rules.LandTest.MINUTE;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.ItemDef;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Ruins that wait for their age, chests in the inventory, and Emissaries who bring some. */
class EmissaryTest {
    /** A new town as it is given to a player, of some age, and rich. */
    private static Village fresh(int era) {
        Village v = Village.create(CONTENT, T0);
        v.buildings.get(0).level = era;
        v.luck = 99;
        for (String r : List.of("food", "gold", "oil")) {
            v.resources.put(r, 5_000_000L);
        }
        return v;
    }

    private static Village.Building ruin(Village v, String type) {
        return v.buildings.stream().filter(b -> b.type.equals(type)).findFirst().orElseThrow();
    }

    private static List<Village.Thing> drops(Village v) {
        return v.things.stream().filter(t -> t.kind.equals(Emissary.DROP)).toList();
    }

    // ---------------------------------------------------------------- ruins

    @Test
    void ruinsStandInEveryNewTownUntilTheirAgeHasCome() {
        Village v = fresh(3);
        List<String> ruins = v.buildings.stream().filter(b -> b.level == 0).map(b -> b.type).toList();
        assertEquals(CONTENT.buildings.stream().filter(b -> b.ruin).map(b -> b.id).sorted().toList(), ruins.stream().sorted().toList());
        assertEquals(List.of("alliancegate", "embassy", "museum"), ruins.stream().sorted().toList());
        assertEquals(0, RULES.guestRoom(v));
        int gate = ruin(v, "alliancegate").id;
        assertEquals(VillageRules.ERA_REQUIRED, RULES.apply(v, act("upgrade", "", gate, 0, 0, 1), T0));
        v.buildings.get(0).level = 4;
        assertEquals(VillageRules.LIMIT_REACHED, RULES.apply(v, place("alliancegate", 21, 21), T0), "the ruin is the only one there can be");
        int at = 0;
        while (!RULES.free(v, CONTENT.building("alliancegate"), 0, at % 60, at / 60, -1)) {
            at++;
        }
        ok(v, act("move", "", gate, at % 60, at / 60, 1), T0);
        ok(v, act("upgrade", "", gate, 0, 0, 1), T0);
        RULES.settle(v, T0 + CONTENT.building("alliancegate").at(1).seconds * 1000L);
        assertEquals(0, RULES.busyCitizens(v), "a matter of a moment");
        assertEquals(1, ruin(v, "alliancegate").level);
        assertEquals(CONTENT.building("alliancegate").at(1).guests, RULES.guestRoom(v));
        assertEquals(1, v.stats.get("built:alliancegate"));
    }

    @Test
    void aRepairThatIsCalledOffLeavesARuin() {
        Village v = fresh(6);
        long before = v.amount("food");
        int gate = ruin(v, "embassy").id;
        ok(v, act("upgrade", "", gate, 0, 0, 1), T0);
        long price = before - v.amount("food");
        assertTrue(price > 0);
        v.resources.put("food", 0L);
        ok(v, act("cancel", "", gate, 0, 0, 1), T0);
        assertEquals(Math.min(price, RULES.storage(v, "food")), v.amount("food"));
        v.resources.put("food", before);
        assertEquals(0, ruin(v, "embassy").level);
        assertEquals(null, ruin(v, "embassy").job);
        ok(v, act("upgrade", "", gate, 0, 0, 1), T0);
    }

    // ---------------------------------------------------------------- a chest for every new age

    @Test
    void everyNewAgeBringsItsChest() {
        Village v = town(2);
        v.resources.put("crowns", 100L);
        Village.Building hall = v.buildings.get(0);
        for (int era = 3; era <= 5; era++) {
            RULES.settle(v, T0);
            hall.job = new Village.Job();
            hall.job.startedAt = T0 - 1;
            hall.job.endsAt = T0;
            RULES.settle(v, T0);
            assertEquals(era, RULES.era(v));
        }
        List<Village.Thing> drops = drops(v).stream().filter(t -> !t.brings.startsWith("envoy-")).toList(); // the Emissary comes to them as well
        assertEquals(List.of("emissary-3", "age-4", "emissary-5"), drops.stream().map(t -> t.brings).toList(), "what has not been opened stays");
        for (Village.Thing t : drops) {
            assertTrue(Math.abs(t.x - hall.x) < 9 && Math.abs(t.y - hall.y) < 9, "close to the Town Center");
        }
        long crowns = v.amount("crowns");
        ok(v, act("work", "", 0, drops.get(0).id, 0, 1), T0);
        assertEquals(2, drops(v).stream().filter(t -> !t.brings.startsWith("envoy-")).count());
        assertEquals(crowns + 100, v.amount("crowns"));
        assertEquals(java.util.Map.of("crowns", 100L, "ship-small-food", 10L, "ship-small-gold", 10L), v.cargo, "nothing else is in the first one");
        assertEquals(10, v.bag.get("ship-small-food"));
        assertEquals(VillageRules.NOTHING_THERE, RULES.apply(v, act("work", "", 0, drops.get(0).id, 0, 1), T0));
        ok(v, act("work", "", 0, drops.get(2).id, 0, 1), T0);
        assertEquals(java.util.Map.of("ship-classical-small-food", 2L, "ship-classical-small-gold", 2L, "s-any-60", 2L, "ship-supply-convoy", 3L), v.cargo);
        assertEquals(CONTENT.eras.size(), CONTENT.emissary.ages.size());
        for (int era = 3; era <= CONTENT.eras.size(); era++) {
            String age = CONTENT.eras.get(era - 1).name; // "Iron Age", and its chest is the "Iron Chest"
            assertEquals(age.substring(0, age.length() - " Age".length()) + " Chest", CONTENT.item(CONTENT.emissary.ages.get(era - 1)).name);
        }
    }

    /** What an Emissary brings may be more than the stores of its time hold: it comes in shipments, and those wait. */
    @Test
    void nothingAnEmissaryBringsIsLost() {
        List<String> brought = new ArrayList<>(CONTENT.emissary.ages);
        brought.removeIf(String::isEmpty);
        CONTENT.emissary.visits.forEach(visit -> brought.add(visit.brings));
        CONTENT.eras.stream().skip(1).forEach(age -> brought.add("age-" + age.id)); // the last main quest of an age brings one as well
        for (String id : brought) {
            assertEquals(1, CONTENT.item(id).chest.size());
            Content.RewardDef r = CONTENT.item(id).chest.get(0);
            assertEquals(0, r.share, id);
            assertTrue(r.loot.keySet().stream().noneMatch(CONTENT::common), id);
            assertTrue(r.items.keySet().stream().anyMatch(i -> i.endsWith("-small-food") && CONTENT.item(i).shipment), id);
            Village v = town(18);
            CONTENT.resources.forEach(what -> v.resources.put(what.id, RULES.storage(v, what.id)));
            v.bag.put(id, 1);
            ok(v, act("use", id, 0, 0, 0, 1), T0);
            assertTrue(v.cargo.keySet().stream().noneMatch(k -> k.startsWith(Goods.LOST)), id);
        }
    }

    @Test
    void aTownWithoutAFreeTileFindsItsChestInTheInventory() {
        Village v = town(2);
        for (int tile : new ArrayList<>(RULES.land.openTiles(v))) {
            Village.Building stone = new Village.Building();
            stone.id = v.nextId++;
            stone.type = "road";
            stone.level = 1;
            stone.x = tile % CONTENT.rules.gridSize;
            stone.y = tile / CONTENT.rules.gridSize;
            v.buildings.add(stone);
        }
        Village.Building hall = v.buildings.get(0);
        hall.job = new Village.Job();
        hall.job.endsAt = T0;
        RULES.settle(v, T0);
        assertEquals(0, drops(v).size());
        assertEquals(1, v.bag.get("emissary-3"));
        ok(v, act("use", "emissary-3", 0, 0, 0, 1), T0);
        assertFalse(v.bag.containsKey("emissary-3"));
        assertEquals(10, v.bag.get("ship-small-gold"));
    }

    // ---------------------------------------------------------------- newcomers

    @Test
    void newcomersMeetOneEmissaryAfterTheOther() {
        Village v = fresh(1);
        ok(v, place("house", 25, 30), T0);
        RULES.settle(v, T0 + DAY);
        assertEquals(0, drops(v).size(), "nobody has heard of a town of the first age");
        long now = T0 + DAY;
        v.buildings.get(0).level = 2;
        RULES.settle(v, now + DAY);
        now += DAY;
        assertEquals(0, drops(v).size());
        ok(v, place("mill", 30, 30), now);
        assertEquals(v.buildings.get(v.buildings.size() - 1).id + 1, drops(v).get(0).id, "the first one comes with the building, before anything else can get a number");
        List<Content.VisitDef> visits = CONTENT.emissary.visits;
        for (int i = 0; i < visits.size(); i++) {
            now += visits.get(i).minutes * MINUTE;
            if (i > 0) {
                RULES.settle(v, now - 1);
                assertEquals(0, drops(v).size(), "number " + (i + 1) + " comes too early");
            }
            RULES.settle(v, now);
            assertEquals(List.of(visits.get(i).brings), drops(v).stream().map(t -> t.brings).toList());
            RULES.settle(v, now + 3 * DAY); // whoever stays away for long finds one, not many
            now += 3 * DAY;
            assertEquals(1, drops(v).size());
            ok(v, act("work", "", 0, drops(v).get(0).id, 0, 1), now);
        }
        assertEquals(visits.size(), v.envoys);
        assertEquals(0, v.envoyAt);
        ok(v, place("house", 20, 30), now);
        RULES.settle(v, now + 30 * DAY);
        assertEquals(0, drops(v).size(), "that was the last one");
    }

    @Test
    void whoeverHurriesOnIsANewcomerAsWell() {
        Village v = fresh(2);
        v.buildings.get(0).job = new Village.Job();
        v.buildings.get(0).job.endsAt = T0 + MINUTE;
        RULES.settle(v, T0 + DAY);
        assertEquals(3, RULES.era(v));
        assertTrue(drops(v).stream().anyMatch(t -> t.brings.equals(CONTENT.emissary.visits.get(0).brings)), "nothing new was built in the second age, and the visitor comes all the same");
    }

    @Test
    void anOldTownIsNoNewcomer() {
        Village v = fresh(4);
        ok(v, place("wall", 24, 20), T0);
        RULES.settle(v, T0 + DAY);
        assertEquals(0, v.envoyAt);
        assertEquals(0, drops(v).size());
    }

    // ---------------------------------------------------------------- chests in the inventory

    @Test
    void aChestHoldsOneOfItsThings() {
        List<String> wars = List.of("war-cadet", "war-combatant", "war-conqueror");
        for (String id : wars) {
            ItemDef chest = CONTENT.item(id);
            Village v = town(9);
            v.bag.put(id, 40);
            java.util.Set<String> seen = new java.util.TreeSet<>();
            for (int i = 0; i < 40; i++) {
                ok(v, act("use", id, 0, 0, 0, 1), T0);
                assertFalse(v.cargo.isEmpty());
                v.cargo.keySet().stream().filter(k -> CONTENT.item(k) != null).forEach(seen::add);
            }
            assertEquals(VillageRules.NOTHING_THERE, RULES.apply(v, act("use", id, 0, 0, 0, 1), T0));
            java.util.Set<String> all = new java.util.TreeSet<>();
            chest.chest.forEach(r -> all.addAll(r.items.keySet()));
            assertEquals(all, seen, "forty of them hold everything there is");
            assertEquals(40, v.stats.get("opened"));
        }
    }

    @Test
    void aDeviceOpensAChestWithoutKnowingWhatIsInIt() {
        Village v = town(9);
        v.bag.put("war-cadet", 1);
        Village device = copy(v);
        device.luck = 0;
        ok(v, act("use", "war-cadet", 0, 0, 0, 1), T0);
        ok(device, act("use", "war-cadet", 0, 0, 0, 1), T0);
        assertTrue(device.cargo.isEmpty());
        assertFalse(device.bag.containsKey("war-cadet"));
        assertFalse(v.cargo.isEmpty());
    }

    // ---------------------------------------------------------------- shipments

    /** 50 free places are enough to open one; what does not fit is lost, and only what came in counts as collected. */
    @Test
    void aShipmentWaitsForALittleRoom() {
        Village v = town(5);
        String id = "ship-classical-small-food";
        v.bag.put(id, 3);
        long room = RULES.storage(v, "food");
        v.resources.put("food", room - 49);
        assertEquals(VillageRules.STORAGE_FULL, RULES.apply(v, act("use", id, 0, 0, 0, 1), T0));
        assertEquals(3, v.bag.get(id));
        v.resources.put("food", room - 50);
        ok(v, act("use", id, 0, 0, 0, 1), T0);
        assertEquals(room, v.amount("food"));
        assertEquals(50, v.stats.get("got:food"));
        assertEquals(java.util.Map.of("food", 50L, Goods.LOST + "food", 174_950L), v.cargo);
        assertEquals(2, v.bag.get(id), "it is gone all the same");
        stand(v, "mill");
        assertTrue(RULES.storage(v, "food") >= 175_000);
        v.resources.put("food", 0L);
        ok(v, act("use", id, 0, 0, 0, 1), T0);
        assertEquals(175_000, v.amount("food"), "exactly what it says");
        assertEquals(175_050, v.stats.get("got:food"));
    }

    /** Those of no age are a matter of luck: half as much more or less. A phone waits to be told. */
    @Test
    void whatNeighborsSendIsNeverTheSame() {
        Village v = town(9);
        v.bag.put("ship-small-gold", 300);
        java.util.Set<Long> seen = new java.util.TreeSet<>();
        for (int i = 0; i < 300; i++) {
            v.resources.put("gold", 0L);
            ok(v, act("use", "ship-small-gold", 0, 0, 0, 1), T0);
            seen.add(v.amount("gold"));
        }
        assertTrue(seen.size() > 80 && seen.stream().allMatch(n -> n >= 250 && n <= 750), seen.toString());
        v.bag.put("ship-small-gold", 1);
        v.luck = 0;
        long before = v.amount("gold");
        ok(v, act("use", "ship-small-gold", 0, 0, 0, 1), T0);
        assertEquals(before, v.amount("gold"));
        assertFalse(v.bag.containsKey("ship-small-gold"));
    }

    @Test
    void goodsAndArmiesComeInShipmentsToo() {
        Village v = town(9);
        CONTENT.resources.forEach(r -> v.resources.put(r.id, RULES.storage(v, r.id)));
        java.util.Map.of("ship-trade-good", 3, "ship-large-trade-good", 4, "ship-huge-trade-good", 5, "ship-national-trade-good", 3).forEach((id, n) -> {
            int before = RULES.depot.goodsHeld(v);
            v.bag.put(id, 1);
            ok(v, act("use", id, 0, 0, 0, 1), T0);
            assertEquals(before + n, RULES.depot.goodsHeld(v), id);
            assertTrue(v.cargo.keySet().stream().allMatch(good -> (id.contains("national") ? CONTENT.depot.national.values() : CONTENT.depot.common).contains(good)), id + ": " + v.cargo);
        });
        v.bag.put("ship-supply-convoy", 2);
        assertEquals(VillageRules.CAPACITY, RULES.apply(v, act("use", "ship-supply-convoy", 0, 0, 0, 1), T0), "there is no Stronghold");
        stand(v, "stronghold", 1);
        ok(v, act("use", "ship-supply-convoy", 0, 0, 0, 1), T0);
        assertEquals(1, v.stock.get("x-supply-convoy"));
        assertEquals(VillageRules.CAPACITY, RULES.apply(v, act("use", "ship-supply-convoy", 0, 0, 0, 1), T0), "and now it is full");
        assertEquals(1, v.bag.get("ship-supply-convoy"));
    }

    @Test
    void everySpeedUpAndManualComesFromSomewhere() {
        java.util.Set<String> given = new java.util.TreeSet<>(CONTENT.depot.archiveGift.keySet());
        List<Content.RewardDef> rewards = new ArrayList<>();
        CONTENT.items.forEach(i -> rewards.addAll(i.chest));
        rewards.addAll(CONTENT.daily.chests);
        CONTENT.daily.victory.chests.forEach(t -> rewards.add(t.brings));
        rewards.addAll(CONTENT.daily.strikes.chests);
        CONTENT.leagues.forEach(l -> rewards.addAll(l.boat));
        rewards.forEach(r -> given.addAll(r.items.keySet()));
        for (ItemDef i : CONTENT.items) {
            if (!i.manual.isEmpty() || i.id.equals("s-any-5") || i.id.equals("s-any-60")) { // the research has some sizes that only its shop sells
                assertTrue(given.contains(i.id), i.id);
            }
        }
    }
}
