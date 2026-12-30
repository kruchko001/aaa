package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.UnitDef;
import com.astra.sim.BattleRecord;
import com.astra.sim.Order;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Attackers that are not people: the other side of a world war when no alliance is looking for one, and the
 * armies the tests fight with. They know the rules, but nothing a player could not see.
 */
public final class Barbarians {
    /** How much of its hall each kind takes, in parts. What an era does not have yet leaves its part to the others. */
    private static final Map<String, Integer> PARTS = Map.ofEntries(Map.entry("soldier", 26), Map.entry("archer", 20),
            Map.entry("rangedcav", 5), Map.entry("cavalry", 18), Map.entry("batteringram", 12), Map.entry("supplywagon", 8),
            Map.entry("rangedsiege", 8), Map.entry("lightsiege", 12), Map.entry("machinegun", 15), Map.entry("bazooka", 12),
            Map.entry("heavytank", 50), Map.entry("armoredcar", 15), Map.entry("mrl", 35), Map.entry("fighter", 40),
            Map.entry("bomber", 25), Map.entry("attackheli", 35), Map.entry("commando", 12), Map.entry("apc", 10), Map.entry("assaultvehicle", 14),
            Map.entry("transport", 15), Map.entry("supportheli", 12), Map.entry("recon", 8));

    private final Content content;

    public Barbarians(Content content) {
        this.content = content;
    }

    /** A town with nothing but what an army needs, as full as that era allows, or a part of it. */
    public Village warband(int era, int percent) {
        Village v = Village.create(content, 0);
        v.buildings.get(0).level = era;
        for (BuildingDef def : content.buildings) {
            int level = def.top(era);
            if (level > 0 && !def.at(level).facility.isEmpty()) {
                for (int i = 0; i < def.maxByEra.get(era - 1); i++) {
                    Village.Building b = new Village.Building();
                    b.id = v.nextId++;
                    b.type = def.id;
                    b.level = level;
                    v.buildings.add(b);
                }
            }
        }
        VillageRules rules = new VillageRules(content);
        for (UnitDef u : content.units) {
            v.unitLevels.put(u.id, u.top(era));
        }
        for (UnitDef u : content.units) {
            int parts = 0;
            for (UnitDef other : content.units) {
                parts += VillageRules.quarters(other.facility).equals(VillageRules.quarters(u.facility)) && other.era <= era ? PARTS.getOrDefault(other.id, 0) : 0;
            }
            if (u.trainable && u.era <= era) {
                int count = rules.capacity(v, u.facility) * PARTS.getOrDefault(u.id, 0) * percent / (parts * 100 * rules.spaceOf(v, u.id));
                if (count > 0) {
                    v.stock.put(u.id, count);
                }
            }
        }
        for (UnitDef u : content.units) { // of what is too large for its part there is one, as long as there is room
            int room = rules.capacity(v, u.facility) * percent / 100 - rules.usedCapacity(v, u.facility);
            if (u.trainable && u.era <= era && !v.stock.containsKey(u.id) && rules.spaceOf(v, u.id) <= room) {
                v.stock.put(u.id, 1);
            }
        }
        List<TacticDef> known = content.tactics.stream().filter(i -> i.era <= era && i.facility.equals("waracademy")).toList();
        for (int i = 0; i < (known.isEmpty() ? 0 : rules.capacity(v, "waracademy")); i++) {
            v.stock.merge(known.get(i % known.size()).id, 1, Integer::sum);
        }
        return v;
    }

    /** A clumsy but busy attacker: everything goes out along two sides, tactics towards the middle, and those that are troops like all others. */
    public static List<Order> orders(BattleRecord r, long seed) {
        Random random = new Random(seed);
        int low = r.gridSize;
        int high = 0;
        for (BattleRecord.StructureStat s : r.structures) {
            if (!s.kind.equals("trap")) {
                low = Math.min(low, Math.min(s.x, s.y));
                high = Math.max(high, Math.max(s.x, s.y) + s.size);
            }
        }
        int edge = r.gridSize * 1000;
        boolean owned = r.land.length > 0; // there is always room at the edge of the field, but not everywhere beside a town that has land of its own
        int near = owned ? r.margin * 500 : Math.max(100, low * 1000 - r.deployGap - 600);
        int far = owned ? edge - near : Math.min(edge - 100, high * 1000 + r.deployGap + 600);
        int from = low * 1000;
        int width = (high - low) * 1000;
        boolean left = random.nextBoolean();
        boolean below = random.nextBoolean();
        List<Order> orders = new ArrayList<>();
        int tick = 300 / r.tickMs;
        int sent = 0;
        for (int slot = 0; slot < r.army.size(); slot++) {
            boolean side = random.nextBoolean();
            int detachment = r.army.get(slot).detachment;
            if (detachment > 0) { // all of it with one order
                if (detachment > sent) {
                    int along = from + random.nextInt(width);
                    orders.add(new Order(tick, Order.DETACH, detachment, side ? left ? near : far : along, side ? along : below ? near : far));
                    sent = detachment;
                }
                continue;
            }
            for (int i = 0; i < r.army.get(slot).count; i++) {
                int along = from + random.nextInt(width);
                orders.add(new Order(tick, Order.DEPLOY, slot, side ? left ? near : far : along, side ? along : below ? near : far));
                tick += random.nextInt(400 / r.tickMs);
            }
            tick += random.nextInt(2_500 / r.tickMs);
        }
        int middle = edge / 2;
        for (int slot = 0; slot < r.tactics.size(); slot++) {
            BattleRecord.TacticSlot t = r.tactics.get(slot);
            if (t.by >= 0) { // a general does what only he can do soon after he has come, and then as often as he can
                int own = r.army.get(t.by).detachment;
                int came = orders.stream().filter(o -> o.kind.equals(own > 0 ? Order.DETACH : Order.DEPLOY) && o.slot == (own > 0 ? own : t.by)).mapToInt(o -> o.tick).min().orElse(tick);
                for (int at = came + 3_000 / r.tickMs; at < r.maxTicks; at += t.again > 0 ? t.again : r.maxTicks) {
                    orders.add(new Order(at, Order.INVOKE, slot, middle, middle));
                }
                continue;
            }
            boolean troops = r.tactics.get(slot).kind.equals("troops");
            for (int i = 0; i < r.tactics.get(slot).count; i++) {
                tick = Math.max(tick + 2_000 / r.tickMs + random.nextInt(6_000 / r.tickMs), r.tactics.get(slot).waits);
                if (troops) {
                    int along = from + random.nextInt(width);
                    orders.add(new Order(tick, Order.INVOKE, slot, left ? near : far, along));
                    continue;
                }
                orders.add(new Order(tick, Order.INVOKE, slot, middle - 6000 + random.nextInt(12000), middle - 6000 + random.nextInt(12000)));
            }
        }
        for (int slot = 0; slot < r.army.size(); slot++) { // planes come back, and go out again; an order for one that is still away changes nothing
            BattleRecord.ArmySlot planes = r.army.get(slot);
            if (planes.detachment == 0 && r.unitStats.get(planes.stat).plane) {
                for (int at = tick; at < r.maxTicks; at += 1_000 / r.tickMs) {
                    for (int i = 0; i < planes.count; i++) {
                        orders.add(new Order(at, Order.DEPLOY, slot, from + random.nextInt(width), from + random.nextInt(width)));
                    }
                }
            }
        }
        orders.sort(java.util.Comparator.comparingInt(o -> o.tick));
        orders.removeIf(o -> o.tick >= r.maxTicks);
        return orders;
    }
}
