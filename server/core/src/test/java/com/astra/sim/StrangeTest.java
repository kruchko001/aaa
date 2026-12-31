package com.astra.sim;

import static com.astra.sim.BattleTest.BARBARIANS;
import static com.astra.sim.BattleTest.CONTENT;
import static com.astra.sim.BattleTest.RECORDS;
import static com.astra.sim.BattleTest.RULES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import com.astra.rules.Barbarians;
import com.astra.rules.Museum;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRulesTest;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/**
 * Battles nobody would think of: everything that can be in one, thrown together by chance, with orders that make no sense. None of them may break, never end, or end differently a second time.
 * More of them, and others: -Dstrange.count=2500 -Dstrange.from=5000. With -Dstrange.write=60 -Dstrange.file=... the first of them are written as BattleTest writes its own, for a comparison with the app.
 */
class StrangeTest {
    private static final long FROM = Long.getLong("strange.from", 1);
    private static final int COUNT = Integer.getInteger("strange.count", 60);
    private static final int WRITE = Integer.getInteger("strange.write", 0);

    private static <T> T any(Random r, List<T> all) {
        return all.get(r.nextInt(all.size()));
    }

    private static boolean one(Random r, int in) {
        return r.nextInt(in) == 0;
    }

    /** What both sides can have. */
    private static void lead(Random r, Village v, int era) {
        v.nation = one(r, 9) ? "" : any(r, CONTENT.nations).id;
        if (!one(r, 3)) {
            BattleTest.grow(v, 1 + r.nextInt(era));
        }
        for (Content.SubjectDef s : CONTENT.growth.subjects) {
            if (one(r, 12)) {
                v.learned.put(s.id, 1 + r.nextInt(s.most));
            }
        }
        for (Content.UnitDef u : CONTENT.units) {
            if (u.general && one(r, 4)) {
                Village.General g = new Village.General();
                g.level = 1 + r.nextInt(u.levels.size());
                g.trained = !one(r, 5);
                g.restUntil = one(r, 5) ? 1 : 0;
                v.generals.put(u.id, g);
            }
            if (u.commander && one(r, 2)) {
                v.commanders.put(u.id, 1 + r.nextInt(u.levels.size()));
            }
        }
        List<String> leaders = new ArrayList<>(v.generals.keySet());
        v.leader = leaders.isEmpty() || one(r, 4) ? "" : any(r, leaders);
        for (Content.CoalitionDef c : CONTENT.coalitions) {
            if (one(r, 3)) {
                v.formed.add(c.id);
                v.unitLevels.put(c.id, 1 + r.nextInt(c.levels.size()));
            }
        }
        if (one(r, 2)) {
            CONTENT.laws.laws.forEach(l -> v.laws.put(l.id, r.nextInt(CONTENT.laws.most + 1)));
        }
        for (String house : List.of("parliament", "colosseum", "terracottaarmy", "versailles", "angkorwat", "brandenburggate", "unitednations", "unisphere", "spaceshuttle", "castle", "mercenarycamp",
                "dronefactory", "manufactory", "museum", "councilchambers", "pentagon", "embassy", "stronghold", "missilesilo", "burjalarab")) {
            Content.BuildingDef d = CONTENT.building(house);
            if (d != null && one(r, 2) && v.buildings.stream().noneMatch(b -> b.type.equals(house))) {
                Village.Building b = new Village.Building();
                b.id = v.nextId++;
                b.type = house;
                b.level = 1 + r.nextInt(d.levels.size());
                b.x = 1 + r.nextInt(48);
                b.y = 1 + r.nextInt(48);
                v.buildings.add(b);
            }
        }
        List<String> benefits = CONTENT.museum.benefits.stream().map(b -> b.kind).toList();
        for (int n = r.nextInt(8); n > 0; n--) {
            Content.FindDef d = any(r, CONTENT.growth.finds);
            Village.Find f = new Village.Find();
            f.id = v.nextId++;
            f.house = d.house;
            f.kind = d.id;
            f.mythical = d.mythical && one(r, 2);
            f.rank = 1 + r.nextInt(5);
            f.wing = d.house.equals(Museum.HOUSE) ? d.hall : one(r, 2) ? "home" : "war";
            for (int at = 0; at < (f.mythical ? 6 : 5); at++) {
                f.levels.add(1 + r.nextInt(10));
                if (d.house.equals(Museum.HOUSE) && !RULES.museum.precious(f)) {
                    f.traits.add(any(r, benefits));
                    f.tiers.add(1 + r.nextInt(3));
                }
            }
            v.finds.add(f);
        }
        if (one(r, 2)) {
            BattleTest.arm(v, r.nextInt(3));
            v.pieces.removeIf(p -> one(r, 3));
            v.pieces.forEach(p -> p.level = 1 + r.nextInt(p.level));
        }
        for (int place = 0; place < 3; place++) {
            String side = place == 0 ? "attack" : "defence";
            List<String> known = CONTENT.drones.directives.stream().filter(d -> d.side.equals(side)).map(d -> d.id).toList();
            for (int i = 0; i < CONTENT.drones.carries; i++) {
                String d = one(r, 4) ? "" : any(r, known);
                v.directives.add(v.directives.contains(d) ? "" : d);
                if (!d.isEmpty()) {
                    v.learned.putIfAbsent(d, 1 + r.nextInt(3));
                }
            }
        }
        v.fuelled = one(r, 2);
        v.victorious = one(r, 6);
        v.allianceLevel = r.nextInt(26);
        for (int n = r.nextInt(4); n > 0; n--) {
            Content.UnitDef u = any(r, CONTENT.units.stream().filter(x -> x.trainable).toList());
            Village.Guest g = new Village.Guest();
            g.unit = u.id;
            g.level = 1 + r.nextInt(u.levels.size());
            g.count = 1 + r.nextInt(6);
            v.guests.add(g);
        }
    }

    private static Village attacker(Random r, int era) {
        Village v = BARBARIANS.warband(era, 3 + r.nextInt(100));
        lead(r, v, era);
        v.stock.keySet().removeIf(k -> one(r, 3));
        for (Content.UnitDef u : CONTENT.units) {
            if (u.trainable && (u.era <= era || one(r, 8))) {
                v.unitLevels.put(u.id, 1 + r.nextInt(u.levels.size()));
                if (one(r, 3)) {
                    v.stock.merge(u.id, 1 + r.nextInt(3), Integer::sum);
                }
            }
        }
        List<Content.TacticDef> tactics = CONTENT.tactics.stream().filter(t -> !CONTENT.lent(t.id)).toList();
        for (int n = r.nextInt(9); n > 0; n--) {
            v.stock.put(any(r, tactics).id, 1 + r.nextInt(2));
        }
        List<String> who = new ArrayList<>(v.generals.keySet());
        who.addAll(v.commanders.keySet());
        who.add("");
        for (int n = r.nextInt(4); n > 0; n--) {
            Village.Detachment d = new Village.Detachment();
            d.leader = any(r, who);
            for (int k = r.nextInt(4); k > 0; k--) {
                List<String> ground = CONTENT.units.stream().filter(u -> u.trainable && !u.plane && v.inStock(u.id) > 0).map(u -> u.id).toList();
                if (!ground.isEmpty()) {
                    String unit = any(r, ground);
                    d.troops.put(unit, 1 + r.nextInt(v.inStock(unit)));
                }
            }
            v.detachments.add(d);
        }
        return v;
    }

    private static List<Content.PlacedDef> thinned(Random r, List<Content.PlacedDef> all) {
        int keeps = any(r, List.of(2, 5, 15, 40, 100, 100));
        List<Content.PlacedDef> some = new ArrayList<>(all);
        some.removeIf(p -> r.nextInt(100) >= keeps);
        if (some.stream().noneMatch(p -> !CONTENT.building(p.type).is("wall") && !CONTENT.building(p.type).is("trap") && !CONTENT.building(p.type).is("road") && !CONTENT.building(p.type).is("yard"))) {
            some.add(all.stream().filter(p -> p.type.equals("towncenter")).findFirst().orElse(all.get(0)));
        }
        for (Content.PlacedDef p : some) {
            if (one(r, 4) && p.outpost.isEmpty()) {
                p.level = 1 + r.nextInt(CONTENT.building(p.type).levels.size());
            }
            p.busy = one(r, 10);
        }
        return some;
    }

    private static List<Content.PlacedDef> copies(List<Content.PlacedDef> all) {
        List<Content.PlacedDef> out = new ArrayList<>();
        for (Content.PlacedDef p : all) {
            Content.PlacedDef c = new Content.PlacedDef();
            c.type = p.type;
            c.level = p.level;
            c.x = p.x;
            c.y = p.y;
            c.turn = p.turn;
            c.outpost = p.outpost;
            out.add(c);
        }
        return out;
    }

    static BattleTest.GoldenBattle strange(long seed) {
        Random r = new Random(seed * 1_000_003);
        int era = 1 + r.nextInt(18);
        Village attacker = attacker(r, era);
        int other = Math.max(1, Math.min(18, era - 2 + r.nextInt(5)));
        boolean war = one(r, 2);
        int kind = r.nextInt(4);
        List<Content.PlacedDef> layout;
        Village defender = kind < 2 ? VillageRulesTest.developed(Math.max(3, other)) : BARBARIANS.warband(other, 10);
        lead(r, defender, other);
        defender.stationed = defender.generals.isEmpty() || one(r, 2) ? "" : any(r, new ArrayList<>(defender.generals.keySet()));
        String nation = defender.nation;
        Map<String, Long> loot = new TreeMap<>();
        if (kind < 2) {
            for (Content.BuildingDef b : CONTENT.buildings) {
                if (b.category.equals("defence") && one(r, 2)) {
                    for (int i = 0; i < Math.min(b.is("wall") ? 20 : 2, b.maxByEra.get(Math.max(3, other) - 1)); i++) {
                        VillageRulesTest.stand(defender, b.id);
                    }
                }
            }
            layout = war ? RECORDS.warLayoutOf(defender) : RecordBuilder.layoutOf(defender);
            loot.putAll(RULES.raidable(defender, era));
        } else if (kind == 2) {
            Content.BotDef bot = any(r, CONTENT.bots);
            layout = copies(bot.layout);
            loot.putAll(bot.loot);
        } else {
            Content.MissionDef m = any(r, CONTENT.missions);
            layout = copies(m.layout);
            loot.putAll(m.loot);
        }
        layout = thinned(r, layout);
        RecordBuilder.Edge edge;
        int allies = r.nextInt(26);
        if (war) {
            edge = RecordBuilder.Edge.of(CONTENT, allies, r.nextInt(26)).with(RULES.growth.shieldOf(defender, true));
            edge.allies = RECORDS.coalitionTroops(attacker, "attack", allies);
            List<String> armies = CONTENT.tactics.stream().filter(t -> t.kind.equals("troops") && t.facility.equals("stronghold")).map(t -> t.id).toList();
            edge.hosts = RECORDS.hosts(defender, r.nextInt(26), defender.guests, one(r, 2) ? Map.of() : Map.of(any(r, armies), 1 + r.nextInt(2)));
        } else {
            edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(defender, false));
            edge.raid = one(r, 2);
            edge.hosts = RECORDS.homeHosts(defender, one(r, 3));
            if (one(r, 2)) {
                edge.land = layout.stream().map(p -> RULES.plotAt(p.x, p.y)).distinct().filter(p -> p >= 0 && !one(r, 6)).toList();
            }
        }
        BattleTest.GoldenBattle g = new BattleTest.GoldenBattle();
        g.name = "strange-" + seed;
        g.record = RECORDS.build(attacker, layout, nation, loot, seed, edge);
        g.record.contentVersion = "golden";
        if (one(r, 6)) {
            g.record.simVersion = 9 + r.nextInt(3); // the versions before know most of it as well
        }
        g.orders = new ArrayList<>(Barbarians.orders(g.record, seed));
        if (one(r, 4)) {
            g.orders.removeIf(o -> one(r, 2));
        }
        int side = g.record.gridSize * 1000;
        for (int n = r.nextInt(14); n > 0; n--) {
            g.orders.add(new Order(60 + r.nextInt(g.record.maxTicks), Order.RALLY, r.nextInt(4), r.nextInt(side), r.nextInt(side)));
        }
        for (int n = r.nextInt(14); n > 0; n--) {
            g.orders.add(new Order(40 + r.nextInt(g.record.maxTicks), Order.FLY, 0, r.nextInt(side), r.nextInt(side)));
        }
        List<String> kinds = List.of(Order.DEPLOY, Order.INVOKE, Order.RALLY, Order.DETACH, Order.FLY, "nothing");
        for (int n = r.nextInt(40); n > 0; n--) {
            g.orders.add(new Order(r.nextInt(g.record.maxTicks), any(r, kinds), r.nextInt(40) - 3, r.nextInt(side + 12_000) - 6_000, r.nextInt(side + 12_000) - 6_000));
        }
        if (one(r, 12)) {
            g.orders.add(new Order(r.nextInt(g.record.maxTicks), Order.RETREAT, 0, 0, 0));
        }
        g.orders.sort(Comparator.comparingInt(o -> o.tick));
        return g;
    }

    /** What must never be, whatever happens. */
    private static String odd(Battle b) {
        int side = b.record.gridSize * Grid.TILE;
        for (Battle.Unit u : b.units) {
            if (u.alive() && !u.stat.flies && (u.x < 0 || u.y < 0 || u.x >= side || u.y >= side)) {
                return u.stat.type + " has left the field";
            }
            if (u.hp > u.stat.hp) {
                return u.stat.type + " has too many hitpoints";
            }
            if (u.cooldown < -1_000_000 || u.cooldown > 100_000_000) {
                return u.stat.type + " waits for ever: " + u.cooldown;
            }
        }
        for (Battle.Structure s : b.structures) {
            if (s.hp > s.stat.hp || s.cooldown < -1_000_000 || s.cooldown > 100_000_000) {
                return s.stat.type + ": hp " + s.hp + " of " + s.stat.hp + ", waits " + s.cooldown;
            }
        }
        for (int left : b.armyLeft) {
            if (left < 0) {
                return "an army of less than nobody";
            }
        }
        for (int left : b.tacticsLeft) {
            if (left < 0) {
                return "a tactic used too often";
            }
        }
        return "";
    }

    @Test
    void strangeBattles() throws Exception {
        Map<String, List<Long>> faults = Collections.synchronizedMap(new TreeMap<>());
        TreeMap<String, Long> seen = new TreeMap<>();
        LongAdder steps = new LongAdder();
        LongAdder alone = new LongAdder();
        LongStream.range(FROM, FROM + COUNT).parallel().forEach(seed -> {
            String where = "";
            try {
                BattleTest.GoldenBattle g = strange(seed);
                where = "battle";
                Battle b = new Battle(g.record);
                b.watched = seed % 2 == 0;
                long down = 0;
                String odd = "";
                for (int next = 0; !b.ended(); ) {
                    for (; next < g.orders.size() && g.orders.get(next).tick <= b.tick(); next++) {
                        b.give(g.orders.get(next));
                    }
                    b.step();
                    down += b.percent() == 100 ? 1 : 0;
                    if (b.tick() % 10 == 0 && odd.isEmpty()) {
                        odd = odd(b);
                    }
                }
                steps.add(b.tick());
                alone.add(down);
                if (!odd.isEmpty()) {
                    faults.computeIfAbsent("odd: " + odd.replaceAll("[0-9]+", "n"), k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                }
                BattleResult result = b.result();
                BattleResult again = Battle.run(g.record, g.orders);
                if (!result.hash.equals(again.hash)) {
                    faults.computeIfAbsent("whoever watches changes it", k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                }
                BattleRecord read = Golden.JSON.readValue(Golden.JSON.writeValueAsString(g.record), BattleRecord.class);
                if (!result.hash.equals(Battle.run(read, g.orders).hash)) {
                    faults.computeIfAbsent("a record that was written and read is another", k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                }
                Collections.shuffle(read.structures, new Random(seed));
                if (!result.hash.equals(Battle.run(read, g.orders).hash)) {
                    faults.computeIfAbsent("the order of the buildings matters", k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                }
                for (int k = 0; k < result.loot.length; k++) {
                    int res = k;
                    long there = g.record.structures.stream().mapToLong(s -> s.loot[res]).sum();
                    if (result.loot[k] < 0 || result.loot[k] > there || result.percent == 100 && result.loot[k] != there) {
                        faults.computeIfAbsent("loot", x -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                    }
                }
                if (result.percent < 0 || result.percent > 100 || result.stars < 0 || result.stars > 5) {
                    faults.computeIfAbsent("result", k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                }
                for (int i = 0; i < result.returning.length; i++) {
                    if (result.returning[i] < 0 || result.returning[i] > g.record.army.get(i).count) {
                        faults.computeIfAbsent("more come home than have gone", k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
                    }
                }
            } catch (Throwable t) {
                StringBuilder at = new StringBuilder(where + " " + t.getClass().getSimpleName() + " " + String.valueOf(t.getMessage()).replaceAll("[0-9]+", "n"));
                int n = 0;
                for (StackTraceElement e : t.getStackTrace()) {
                    if (e.getClassName().startsWith("com.astra") && n++ < 4) {
                        at.append(" < ").append(e.getClassName().replaceAll(".*\\.", "")).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber());
                    }
                }
                faults.computeIfAbsent(at.toString(), k -> Collections.synchronizedList(new ArrayList<>())).add(seed);
            }
        });
        assertTrue(steps.sum() > COUNT * 100L && alone.sum() > 0, "nothing happens in them");
        System.out.println("STRANGE " + COUNT + " battles from " + FROM + ", " + steps.sum() + " steps, " + alone.sum() + " of them after the last building has fallen");
        faults.forEach((what, seeds) -> System.out.println("FAULT " + seeds.size() + "x " + what + "  seeds " + seeds.stream().sorted().limit(6).toList()));
        if (WRITE > 0) {
            List<BattleTest.GoldenBattle> all = new ArrayList<>();
            for (long seed = FROM; all.size() < WRITE; seed++) {
                BattleTest.GoldenBattle g = strange(seed);
                g.hashes = BattleTest.hashes(g.record, g.orders);
                g.result = Battle.run(g.record, g.orders);
                all.add(g);
            }
            Golden.JSON.writeValue(new File(System.getProperty("strange.file")), all);
            System.out.println("written: " + all.size());
        }
        assertEquals(Map.of(), faults);
    }
}
