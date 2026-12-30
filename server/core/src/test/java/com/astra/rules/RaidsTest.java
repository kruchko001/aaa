package com.astra.rules;

import static com.astra.rules.VillageRulesTest.T0;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** How long there is peace after an attack, what ending a treaty is worth, and what lies where in a town that is attacked. */
class RaidsTest {
    private static final long HOUR = 3_600_000L;
    private static final Content CONTENT = VillageRulesTest.CONTENT;
    private static final VillageRules RULES = VillageRulesTest.RULES;
    private static final Raids RAIDS = new Raids(CONTENT, RULES);

    private static BattleResult went(int percent, boolean core) {
        BattleResult r = new BattleResult();
        r.percent = percent;
        r.coreFelled = core;
        return r;
    }

    @Test
    void peaceComesInThreeSteps() {
        Village v = VillageRulesTest.developed(8);
        assertEquals(List.of(0L, 8L, 12L, 12L, 16L), List.of(went(49, false), went(20, true), went(50, false), went(99, true), went(100, true)).stream()
                .map(r -> RAIDS.peaceMs(v, r) / HOUR).toList());
        assertEquals(0, RAIDS.quietMs(went(10, false)));
        assertEquals(3 * HOUR, RAIDS.quietMs(went(11, false)));
    }

    /** Command makes the whole rest of a General an hour shorter, twice, after what is learned in percent. Half of the hitpoints are worth half of the 24 hours all the same. */
    @Test
    void generalsRestSomeHoursLess() {
        Village v = VillageRulesTest.developed(18);
        v.generals.put("alexander", new Village.General());
        v.learned.put("tech-command", 3);
        assertEquals(List.of(22 * HOUR, 10 * HOUR, 0L, 0L), List.of(rest(v, 0), rest(v, 50), rest(v, 95), rest(v, 100)));
        Content.SubjectDef sooner = GrowthTest.subject("rest:generals");
        v.learned.put(sooner.id, sooner.most);
        int off = RULES.growth.sum(v, "rest:generals", false);
        assertTrue(off > 0);
        assertEquals(24 * HOUR * (100 - off) / 100 - 14 * HOUR, rest(v, 50));
    }

    private static long rest(Village v, int left) {
        RAIDS.wound(v, "alexander", left, (int) (24 * HOUR / 1000), VillageRulesTest.T0);
        return Math.max(0, v.generals.get("alexander").restUntil - VillageRulesTest.T0);
    }

    /** Whoever has come out and fallen rests as well: eight hours, Ironside twelve. The one in the Pentagon is no exception. */
    @Test
    void generalsRestAfterTheyHaveDefended() {
        Village v = VillageRulesTest.developed(18);
        VillageRulesTest.stand(v, Growth.PENTAGON);
        for (String id : List.of("alexander", "ironside")) {
            v.generals.put(id, new Village.General());
            v.generals.get(id).level = 1;
        }
        v.stationed = "ironside";
        Village attacker = VillageRulesTest.developed(18);
        attacker.stock.put("soldier", 40);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.hosts = records.homeHosts(v);
        BattleRecord r = records.build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
        r.unitStats.get(r.army.get(0).stat).damage = 1_000_000; // nobody survives the first blow
        Battle b = new Battle(r);
        List<Order> orders = Barbarians.orders(r, 5);
        for (int next = 0; !b.ended(); b.step()) {
            for (; next < orders.size() && orders.get(next).tick <= b.tick(); next++) {
                b.give(orders.get(next));
            }
        }
        RAIDS.defended(v, b, T0);
        assertEquals(List.of(T0 + 8 * HOUR, T0 + 12 * HOUR), List.of(v.generals.get("alexander").restUntil, v.generals.get("ironside").restUntil));
    }

    /** Donated troops who came out are used up. Whom an ally of another nation has sent in the meantime was not there and stays, though the kind and the level are the same. */
    @Test
    void onlyThoseWhoCameOutAreUsedUp() {
        Village v = VillageRulesTest.developed(18);
        v.guests.add(archers("england"));
        Village attacker = VillageRulesTest.developed(18);
        attacker.stock.put("soldier", 40);
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.hosts = records.homeHosts(v);
        BattleRecord r = records.build(attacker, RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
        r.unitStats.get(r.army.get(0).stat).damage = 1_000_000;
        Battle b = new Battle(r);
        List<Order> orders = Barbarians.orders(r, 5);
        for (int next = 0; !b.ended(); b.step()) {
            for (; next < orders.size() && orders.get(next).tick <= b.tick(); next++) {
                b.give(orders.get(next));
            }
        }
        v.guests.add(archers("korea"));
        RAIDS.defended(v, b, T0);
        assertEquals(List.of("korea 3"), v.guests.stream().map(g -> g.nation + " " + g.count).toList());
    }

    private static Village.Guest archers(String nation) {
        Village.Guest g = new Village.Guest();
        g.unit = "archer";
        g.level = 5;
        g.count = 3;
        g.nation = nation;
        return g;
    }

    /** A councilor who watches over the oil lowers the most that can be carried away of it, wherever it lies; whoever has little loses as much as before. */
    @Test
    void theLimitForOilCanBeLowered() {
        Village v = VillageRulesTest.developed(14);
        Content.RaidDef raid = CONTENT.rules.raid;
        long most = raid.mostOf("oil", 14);
        List<Village.Find> nobels = new ArrayList<>(); // Nobel's Academy keeps some of the oil out of sight
        for (String who : List.of("c-nobel", "c-itzcoatl", "c-pericles")) {
            Village.Find f = new Village.Find();
            f.house = Council.HOUSE;
            f.wing = Growth.HOME;
            f.rank = 5;
            f.kind = who;
            nobels.add(f);
        }
        for (long share : new long[] {2 * most, most / 2}) { // more than the limit leaves, and less
            v.resources.put("oil", share * 100 / raid.shareOf("oil", 14));
            v.finds.clear();
            assertEquals(Math.min(most, share), RULES.raidable(v, 14).get("oil"), 1);
            v.finds.addAll(nobels);
            int off = RULES.growth.sum(v, "raided:oil", false);
            assertTrue(off > 0 && off < 50, "it was " + off);
            assertEquals(Math.min(share, VillageRules.portion(most, 100 - off)), RULES.raidable(v, 14).get("oil"), 1);
        }
        long least = VillageRules.portion(most, 100 - RULES.growth.sum(v, "raided:oil", false));
        long now = T0 + 24 * HOUR; // the same for what waits in the wells
        v.buildings.removeIf(b -> !CONTENT.building(b.type).at(Math.max(1, b.level)).produces.isEmpty());
        long each = RULES.waiting(v, VillageRulesTest.stand(v, "oilwell"), now) * raid.waitingOf("oil", 14) / 100;
        int wells = 1;
        while (wells * each < 2 * most) {
            VillageRulesTest.stand(v, "oilwell");
            wells++;
        }
        assertEquals(least, RAIDS.booty(v, 14, now, new SplittableRandom(1)).outside.values().stream().mapToLong(n -> n).sum(), wells);
    }

    private static Battle over(Village v) {
        return new Battle(new RecordBuilder(CONTENT, RULES).build(v, RecordBuilder.layoutOf(v), "", RULES.raidable(v, 14), 5));
    }

    private static List<Integer> uses(Village v) {
        return v.boosts.stream().map(b -> b.uses).toList();
    }

    /** What protects a town is used up by an attack that does some harm, and what sets its traps again by one that has set any off: then they are ready at once, and for nothing. */
    @Test
    void blessingsOfTheDefenderServeWhenTheyMatter() {
        Village v = VillageRulesTest.developed(14);
        VillageRulesTest.stand(v, "spiketrap");
        for (String id : List.of("b-trap", "b-storage")) {
            RULES.goods.bless(v, CONTENT.item(id), T0);
        }
        Battle battle = over(v);
        Battle.Structure trap = battle.structures.stream().filter(s -> s.stat.type.equals("spiketrap")).findFirst().orElseThrow();
        RAIDS.served(v, battle, T0);
        assertEquals(List.of(3, 1), uses(v));
        trap.sprung = true;
        RAIDS.defended(v, battle, T0);
        RAIDS.served(v, battle, T0);
        assertEquals(List.of(2, 1), uses(v));
        assertTrue(v.buildings.stream().noneMatch(b -> b.sprung));
        trap.sprung = false;
        for (int i = 0; battle.percent() <= CONTENT.rules.raid.refundPercent; i++) {
            assertTrue(RAIDS.award(v, battle, Map.of("food", 1_000L)).isEmpty(), "at " + battle.percent() + " percent");
            RAIDS.served(v, battle, T0);
            assertEquals(List.of(2, 1), uses(v));
            battle.structures.get(i).hp = 0;
        }
        assertEquals(Map.of("food", 250L), RAIDS.award(v, battle, Map.of("food", 1_000L)));
        RAIDS.served(v, battle, T0);
        assertEquals(List.of(2), uses(v));
        trap.sprung = true;
        RAIDS.served(v, battle, T0);
        RAIDS.served(v, battle, T0);
        assertTrue(v.boosts.isEmpty());
        RAIDS.defended(v, battle, T0);
        assertEquals(List.of("spiketrap"), v.buildings.stream().filter(b -> b.sprung).map(b -> b.type).toList(), "and now somebody has to pay for it");
    }

    /** A Blessing of the attacker is used up by those it helps: whoever stays at home keeps it. */
    @Test
    void blessingsOfTheAttackerServeThoseWhoCame() {
        Village v = VillageRulesTest.developed(14);
        for (String id : List.of("b-weapon", "b-air", "b-loot")) {
            RULES.goods.bless(v, CONTENT.item(id), T0);
        }
        Battle battle = over(v);
        List<List<String>> left = new ArrayList<>();
        for (String who : List.of("heavytank", "fighter", "soldier")) {
            Battle.Unit u = new Battle.Unit();
            u.stat = new BattleRecord.UnitStat();
            u.stat.type = who;
            battle.units.add(u);
            RAIDS.attacked(v, battle, T0);
            left.add(v.boosts.stream().map(b -> b.item).toList());
        }
        assertEquals(List.of(List.of("b-weapon", "b-air"), List.of("b-weapon"), List.of()), left);
    }

    @Test
    void aBrokenTreatyIsWorthItsTime() {
        assertEquals(List.of(0, 1, 1, 2, 12, 15), List.of(0L, 1L, 89 * 60_000L, 90 * 60_000L, 9 * HOUR, 100 * HOUR).stream().map(CONTENT.rules.raid::broken).toList());
    }

    /** The harvest lies on the fields where it was made, the stores share the rest, and the Storehouse gives up its goods in a fixed order. */
    @Test
    void whatLiesWhere() {
        Village v = VillageRulesTest.developed(8);
        long now = 50 * HOUR;
        for (Village.Building b : v.buildings) {
            b.since = now - HOUR;
        }
        v.resources.put("food", 0L);
        v.resources.put("gold", 100_000L);
        for (Content.CurrencyDef c : CONTENT.currencies) {
            v.resources.remove(c.id);
        }
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Booty booty = RAIDS.booty(v, 8, now, new SplittableRandom(1));
        assertTrue(booty.goods.isEmpty());
        long outside = booty.outside.values().stream().mapToLong(n -> n).sum();
        assertTrue(outside > 0);
        BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), "", booty, 7, new RecordBuilder.Edge());
        int gold = 1;
        long there = 0;
        for (BattleRecord.StructureStat s : r.structures) {
            String made = CONTENT.building(s.type).at(s.level).produces;
            boolean field = CONTENT.resources.stream().anyMatch(x -> x.id.equals(made));
            assertTrue(!field || s.loot[0] + s.loot[1] + s.loot[2] > 0, "something waits in every " + s.type);
            assertTrue(!made.equals("food") || s.loot[gold] == 0);
            there += s.loot[0] + s.loot[1] + s.loot[2];
        }
        assertEquals(Math.min(CONTENT.rules.raid.mostOf("food", 8), 5_000_000L * CONTENT.rules.raid.posted.get(7) / 100), booty.posted.get("food"), "what was won in a war can be lost as well");
        assertEquals(booty.stores.values().stream().mapToLong(n -> n).sum() + outside + booty.posted.values().stream().mapToLong(n -> n).sum(), there);

        // one of ten there are, but one at least and five at most
        VillageRulesTest.stand(v, "storehouse");
        String good = CONTENT.currencies.stream().filter(c -> c.good).findFirst().orElseThrow().id;
        for (int[] pair : new int[][] {{1, 1}, {17, 1}, {30, 3}, {400, 5}}) {
            v.resources.put(good, (long) pair[0]);
            assertEquals(pair[1], RAIDS.booty(v, 8, now, new SplittableRandom(1)).goods.size(), pair[0] + " goods");
        }
        v.resources.put(good, 40L);
        assertEquals(List.of(4, 1), List.of(8, 12).stream().map(age -> RAIDS.booty(v, age, now, new SplittableRandom(1)).goods.size()).toList(), "fewer for somebody much older");
        v.resources.put(good, 400L);
        BattleRecord full = records.build(v, RecordBuilder.layoutOf(v), "", RAIDS.booty(v, 8, now, new SplittableRandom(1)), 7, new RecordBuilder.Edge());
        assertEquals(5, full.structures.stream().filter(s -> s.type.equals("storehouse")).mapToInt(s -> s.wares).sum());
        assertEquals(5, full.wares.size());
    }

    private static TreeMap<String, Long> goods(Village v, BiConsumer<Village, TreeMap<String, Long>> battle) {
        TreeMap<String, Long> all = new TreeMap<>();
        for (int i = 0; i < 200; i++) {
            CONTENT.currencies.stream().filter(c -> c.good).forEach(c -> v.resources.remove(c.id));
            battle.accept(v, all);
        }
        return all;
    }

    /** From three stars on there may be a trade good among what troops bring home, and from the campaign there always is one. */
    @Test
    void goodsComeHomeWithThreeStarsOrMore() {
        Village v = VillageRulesTest.developed(8);
        for (int stars = 0; stars <= 5; stars++) {
            int won = stars;
            TreeMap<String, Long> barbarians = goods(v, (town, note) -> RULES.goods.won(town, won, "", 0, 0, note));
            TreeMap<String, Long> campaign = goods(v, (town, note) -> RULES.goods.wonMission(town, won, note));
            if (stars < 3) {
                assertEquals(Map.of(), barbarians, stars + " stars");
                assertEquals(Map.of(), campaign, stars + " stars");
                continue;
            }
            assertEquals(Set.of("diamonds"), barbarians.keySet(), "barbarians are known for nothing");
            assertTrue(stars == 5 ? barbarians.get("diamonds") == 200 : barbarians.get("diamonds") < 80, stars + " stars: " + barbarians);
            assertEquals(Set.copyOf(CONTENT.depot.common), campaign.keySet(), "now this, now that");
            assertEquals(200, campaign.values().stream().mapToLong(n -> n).sum(), "one each time");
        }
    }

    /** There is room for so many of each kind: a full shelf of one takes nothing from the others. */
    @Test
    void goodsWithoutRoomAreLost() {
        Village v = VillageRulesTest.developed(8);
        long room = RULES.depot.goodsRoom(v);
        CONTENT.currencies.stream().filter(c -> c.good).forEach(c -> v.resources.put(c.id, room));
        v.resources.put("diamonds", room + 3); // was given, and stays
        v.resources.put("fur", room - 1);
        TreeMap<String, Long> note = new TreeMap<>();
        for (int i = 0; i < 100; i++) {
            RULES.goods.wonMission(v, 5, note);
        }
        assertEquals(List.of(room, room, room + 3), List.of(v.amount("fur"), v.amount("leather"), v.amount("diamonds")));
        assertEquals(1, note.remove("fur"));
        assertEquals(CONTENT.depot.common.stream().map(good -> Goods.LOST + good).collect(Collectors.toSet()), note.keySet());
        assertEquals(99, note.values().stream().mapToLong(n -> n).sum());
    }

    private static List<Long> spread(long amount, long... rooms) {
        return java.util.Arrays.stream(VillageRules.spread(amount, rooms)).boxed().toList();
    }

    /** Every store has the same share, up to its room, and the others take the rest. The first numbers are what has been seen in the research. */
    @Test
    void everyStoreHoldsTheSameUpToItsRoom() {
        assertEquals(List.of(11_741L, 600L, 200L, 200L, 200L, 200L, 200L, 200L), spread(13_541, 64_000, 600, 200, 200, 200, 200, 200, 200));
        assertEquals(List.of(5_871L, 5_870L, 600L, 200L, 200L, 200L, 200L, 200L, 200L), spread(13_541, 64_000, 64_000, 600, 200, 200, 200, 200, 200, 200));
        assertEquals(List.of(0L, 0L), spread(0, 100, 50));
        assertEquals(List.of(1L, 2L), spread(3, 100, 50), "what cannot be divided is with the smallest");
        assertEquals(List.of(100L, 0L, 50L), spread(150, 100, 0, 50), "all of them are full");
        assertEquals(List.of(200L, 0L, 101L), spread(301, 100, 0, 50), "more than there is room for");
        assertEquals(List.of(0L), spread(7, 0));
    }

    /** An attacker takes the same part out of every store, and what lies there does not go by how large the store is. */
    @Test
    void theLootLiesWhereTheStockLies() {
        Village v = VillageRulesTest.developed(9);
        v.buildings.removeIf(b -> b.type.equals("market"));
        Village.Building large = VillageRulesTest.stand(v, "market");
        Village.Building small = VillageRulesTest.stand(v, "market");
        small.level = 3;
        v.warLoot.clear();
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        int gold = 1;
        for (long amount : new long[] {0, 90_001, 400_000, RULES.storage(v, "gold")}) {
            v.resources.put("gold", amount);
            long[] lies = RULES.lying(v, "gold");
            assertEquals(amount, java.util.Arrays.stream(lies).sum());
            BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), "", RAIDS.booty(v, 9, T0, new SplittableRandom(1)), 7, new RecordBuilder.Edge());
            long open = RULES.raidable(v, 9).get("gold");
            long there = 0;
            for (int i = 0; i < lies.length; i++) {
                Village.Building b = v.buildings.get(i);
                if (lies[i] > 0) {
                    BattleRecord.StructureStat s = r.structures.stream().filter(x -> x.x == b.x && x.y == b.y).findFirst().orElseThrow();
                    assertEquals(open * (double) lies[i] / amount, s.loot[gold], r.structures.size(), s.type);
                    there += s.loot[gold];
                }
            }
            assertEquals(open, there, "all of it can be found");
            long less = lies[v.buildings.indexOf(small)];
            long more = lies[v.buildings.indexOf(large)];
            boolean full = less == RULES.stocked(v, "gold", CONTENT.building("market").at(small.level).stores.get("gold"));
            assertEquals(amount >= 400_000, full);
            assertTrue(full ? more > less : Math.abs(more - less) <= 1, "the large one has more only when the small one is full");
        }
    }

    /** In a battle the town is as old as its Town Center says: that is what its Houses can take. */
    @Test
    void housesAreAsStrongAsTheirTownIsOld() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int era = 1; era <= CONTENT.eras.size(); era++) {
            Village v = VillageRulesTest.developed(era);
            BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), "", RAIDS.booty(v, era, T0, new SplittableRandom(1)), 7, new RecordBuilder.Edge());
            assertEquals(RULES.era(v), r.era);
            List<Integer> houses = r.structures.stream().filter(s -> s.type.equals("house")).map(s -> s.hp).distinct().toList();
            assertEquals(List.of(CONTENT.building("house").hpAt(1, era)), houses, "age " + era);
        }
    }
}
