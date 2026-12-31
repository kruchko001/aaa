package com.astra.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/**
 * What must hold after every single step of a battle, in battles nobody would think of (StrangeTest makes them): who is dead stays dead, nobody stands about, and what has been won is not lost again.
 * More of them, and others: -Dstrange.count=2500 -Dstrange.from=5000.
 */
class EveryStepTest {
    private static final long FROM = Long.getLong("strange.from", 1);
    private static final int COUNT = Integer.getInteger("strange.count", 60);
    /** So many steps somebody may do nothing although there is something to do. */
    private static final int PATIENCE = 60;

    /** Each kind of fault once for every battle, with the place where it showed first. */
    private final Map<String, String> faults = new TreeMap<>();
    private Battle b;
    private long seed;

    @Test
    void whatAlwaysHolds() {
        Map<String, String> all = new TreeMap<>();
        LongStream.range(FROM, FROM + COUNT).parallel().forEach(s -> {
            EveryStepTest one = new EveryStepTest();
            one.play(s);
            synchronized (all) {
                all.putAll(one.faults);
            }
        });
        assertEquals(Map.of(), all);
    }

    private void fault(String what, Object detail) {
        faults.putIfAbsent("battle " + seed + ": " + what, "step " + b.tick() + ", " + detail);
    }

    private void play(long number) {
        seed = number;
        BattleTest.GoldenBattle g = StrangeTest.strange(seed);
        if (g.record.simVersion < BattleRecord.TAKING_PART) {
            return; // the older ones have faults that are known, and keep them
        }
        b = new Battle(g.record);
        b.watched = true;
        Battle unasked = new Battle(g.record); // nobody asks it for anything before it is over
        int[][] was = new int[0][];
        int[] idle = new int[0];
        BattleResult before = b.result();
        for (int next = 0; !b.ended(); ) {
            for (; next < g.orders.size() && g.orders.get(next).tick <= b.tick(); next++) {
                b.give(g.orders.get(next));
                unasked.give(g.orders.get(next));
            }
            if (b.ended()) {
                break;
            }
            b.step();
            unasked.step();
            for (BattleEvent e : b.events) {
                if (e.kind == BattleEventKind.STRIKE && e.who < was.length && was[e.who][2] == 0) {
                    fault("a dead one strikes", b.units.get(e.who).stat.type);
                }
            }
            idle = Arrays.copyOf(idle, b.units.size());
            troops(was, idle);
            buildings();
            BattleResult now = b.result();
            won(before, now);
            before = now;
            was = b.units.stream().map(u -> new int[] {u.x, u.y, u.alive() ? 1 : 0, u.hp}).toArray(int[][]::new);
        }
        if (b.tick() > g.record.maxTicks) {
            fault("too long", b.tick());
        }
        if (!b.result().hash.equals(unasked.result().hash)) {
            fault("asking changes it", b.result().hash);
        }
        army();
    }

    private void troops(int[][] was, int[] idle) {
        int field = b.record.gridSize * 1000;
        boolean house = b.structures.stream().anyMatch(s -> s.alive() && s.counts());
        for (Battle.Unit u : b.units) {
            String who = (u.side == 0 ? "attacker " : "defender ") + u.stat.type + " " + u.id;
            int[] old = u.id < was.length ? was[u.id] : null;
            if (u.hp < 0 || u.hp > u.stat.hp) {
                fault("hitpoints", who + ": " + u.hp + " of " + u.stat.hp);
            }
            if (old != null && old[2] == 0 && (u.alive() || old[0] != u.x || old[1] != u.y || old[3] != u.hp)) {
                fault("a dead one changes", who);
            }
            if (!u.alive()) {
                continue;
            }
            if (!u.leaving && !u.stat.plane && (u.x < 0 || u.y < 0 || u.x >= field || u.y >= field)) {
                fault("off the map", who + " at " + u.x + ", " + u.y);
            }
            boolean busy = old == null || old[0] != u.x || old[1] != u.y || u.cooldown > 0 || u.stat.heals || u.stat.speed == 0;
            boolean needed = u.side == 0 ? house || foe(u) : u.stat.damage > 0 && foe(u); // a Transport that defends has no weapon
            idle[u.id] = busy || !needed ? 0 : idle[u.id] + 1;
            if (idle[u.id] == PATIENCE) {
                fault("does nothing", who + " at " + u.x + ", " + u.y + " with target " + u.targetKind + " " + u.target);
            }
        }
    }

    /** There is somebody it could go for. */
    private boolean foe(Battle.Unit u) {
        return b.units.stream().anyMatch(t -> t.alive() && t.side != u.side && !t.stat.intercepts
                && (u.stat.aims.equals("all") || u.stat.aims.contains(t.stat.hovers ? "hover" : t.stat.flies ? "air" : "ground"))
                && (u.stat.flies || !t.stat.plane) && (u.side == 1 || t.hunted * 100L < 150L * t.hp)); // enough others see to him
    }

    private void buildings() {
        for (Battle.Structure s : b.structures) {
            for (int k = 0; k < 3; k++) {
                if (s.taken[k] > s.stat.loot[k] || !s.alive() && !s.stat.kind.equals("trap") && s.taken[k] != s.stat.loot[k]) {
                    fault("loot of a building", s.stat.type + ": " + s.taken[k] + " of " + s.stat.loot[k]);
                }
            }
            if (s.stat.guardMost > 0 && b.units.stream().filter(u -> u.house == s.index && u.alive()).count() > s.stat.guardMost) {
                fault("too many are out", s.stat.type);
            }
            for (int i = 0; i < s.sent.length; i++) {
                if (s.sent[i] > s.stat.guards.get(i).count) {
                    fault("more come out than were in", s.stat.type);
                }
            }
        }
    }

    private void won(BattleResult before, BattleResult now) {
        long total = b.structures.stream().filter(Battle.Structure::counts).mapToLong(s -> s.stat.hp).sum();
        long down = b.structures.stream().filter(s -> s.counts() && !s.alive()).mapToLong(s -> s.stat.hp).sum();
        if (total > 0 && now.percent != 100 * down / total) {
            fault("not the percent that has fallen", now.percent);
        }
        if (now.percent < before.percent || now.stars < before.stars) {
            fault("percent or stars are lost again", before.percent + " > " + now.percent);
        }
        if (b.record.simVersion >= BattleRecord.IN_THE_GATE && now.wares < before.wares || now.wares > b.record.wares.size()) {
            fault("trade goods", before.wares + " > " + now.wares);
        }
        for (int k = 0; k < 3; k++) {
            if (now.loot[k] < before.loot[k]) {
                fault("loot is lost again", before.loot[k] + " > " + now.loot[k]);
            }
        }
    }

    /** Everybody who was sent has fallen, is on the field or comes home. */
    private void army() {
        BattleResult r = b.result();
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < r.returning.length; i++) {
            int slot = i;
            BattleRecord.UnitStat stat = b.record.unitStats.get(b.record.army.get(slot).stat);
            if (stat.general || b.record.army.get(slot).guest) {
                continue;
            }
            long fell = b.units.stream().filter(u -> u.slot == slot && u.hp <= 0).count();
            long alive = r.defencesDown ? 0 : b.units.stream().filter(u -> u.slot == slot && u.alive()).count(); // these are among those who return
            if (r.returning[slot] + fell + alive != b.record.army.get(slot).count || b.survivors(slot, r) < 0) {
                wrong.add(stat.type + ": " + r.returning[slot] + " return, " + fell + " fell, " + alive + " are left of " + b.record.army.get(slot).count);
            }
        }
        if (!wrong.isEmpty()) {
            fault("the army does not add up", wrong);
        }
    }
}
