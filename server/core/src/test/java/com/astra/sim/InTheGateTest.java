package com.astra.sim;

import static com.astra.sim.BattleTest.CONTENT;
import static com.astra.sim.BattleTest.RECORDS;
import static com.astra.sim.BattleTest.field;
import static com.astra.sim.BattleTest.gun;
import static com.astra.sim.BattleTest.house;
import static com.astra.sim.BattleTest.slot;
import static com.astra.sim.FieldTest.above;
import static com.astra.sim.FieldTest.directive;
import static com.astra.sim.FieldTest.give;
import static com.astra.sim.FieldTest.guarded;
import static com.astra.sim.FieldTest.soldier;
import static com.astra.sim.FieldTest.steps;
import static com.astra.sim.FieldTest.tactic;
import static com.astra.sim.FieldTest.trap;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Village;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Nobody is hidden by the gate he stands in: since version 12. Every rule is held against the version before; the last two count who has fallen, which is the same in all versions. */
class InTheGateTest {
    private static final int NOW = BattleRecord.IN_THE_GATE;
    private static final int BEFORE = NOW - 1;

    /** An attacker whom a shell has thrown onto a wall (that is where throwBack may put him), and a guard who stands in a gate: whoever they strike can strike them too. */
    @Test
    void whoeverStandsOnAWallOrInAGateCanBeStruck() {
        for (int version : new int[] {BEFORE, NOW}) {
            List<String> blind = new ArrayList<>();
            for (boolean gate : new boolean[] {false, true}) {
                for (boolean sighted : new boolean[] {false, true}) {
                    BattleRecord r = field(400);
                    r.simVersion = version;
                    for (int i = 0; i < 9; i++) {
                        BattleRecord.StructureStat w = house(2 + i, "wall", 25, 21 + i, 1, 1_000_000);
                        w.opens = gate;
                        r.structures.add(w);
                    }
                    BattleRecord.StructureStat s = guarded(20, 29, 25, 1, 1);
                    s.guards.get(0).reach = 20_000;
                    r.structures.add(s);
                    r.unitStats.add(soldier("soldier", 1_000_000, 10));
                    r.unitStats.get(0).speed = 0;
                    r.unitStats.get(0).range = 2_000;
                    r.unitStats.get(0).sighted = sighted;
                    r.unitStats.add(soldier("guard", 1_000_000, 10));
                    r.unitStats.get(1).speed = 0;
                    r.unitStats.get(1).sighted = sighted;
                    r.unitStats.get(1).range = 2_000;
                    r.army.add(slot(0, 1));
                    Battle b = new Battle(r);
                    assertTrue(give(b, Order.DEPLOY, 0, 18_500, 25_500));
                    steps(b, 5);
                    Battle.Unit attacker = b.units.get(0);
                    Battle.Unit guard = b.units.get(1);
                    attacker.x = gate ? 24_300 : 25_300;
                    guard.x = gate ? 25_300 : 26_500;
                    attacker.y = 25_500;
                    guard.y = 25_500;
                    steps(b, 100);
                    String what = (gate ? "guard in a gate" : "attacker on a wall") + (sighted ? ", they have to see each other" : "");
                    if (guard.hp == 1_000_000 || attacker.hp == 1_000_000) {
                        blind.add(what);
                    }
                }
            }
            assertEquals(version == NOW ? 0 : 2, blind.size(), version + ": " + blind);
        }
    }

    /** Real troops of the best level before a row of walls, below a drone with Barbed Wire 3. */
    @Test
    void barbedWireGivesBackItsPartOfWhatTheWallsHaveLost() {
        long[] most = new long[2];
        for (int version : new int[] {BEFORE, NOW}) {
            for (String unit : List.of("soldier", "rangedsiege", "lightsiege", "mrl", "heavytank", "batteringram")) {
                Village v = new Village();
                v.unitLevels.put(unit, CONTENT.unit(unit).levels.size());
                v.stock.put(unit, 1);
                BattleRecord real = RECORDS.build(v, CONTENT.bots.get(0).layout, "", Map.of(), 1);
                BattleRecord.UnitStat s = real.unitStats.get(real.army.get(0).stat);
                BattleRecord r = field(500);
                r.simVersion = version;
                for (int i = 0; i < 54; i++) {
                    r.structures.add(house(1 + i, "wall", 25, i, 1, 1_000_000));
                }
                r.structures.add(house(60, "other", 40, 25, 2, 1_000_000));
                r.wallMost = 0;
                s.hp = 100_000_000; // so that it lives long enough to be measured
                r.unitStats.add(s);
                r.army.add(slot(0, 1));
                BattleRecord.DirectiveStat wire = directive("foe", 400);
                wire.thorns = 50;
                above(r, 1, 25_000, 25_000, wire);
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 18_500, 25_500));
                b.units.get(0).targetKind = Battle.STRUCTURE;
                b.units.get(0).target = 54;
                for (int i = 0; i < 250 && !b.ended(); i++) {
                    b.step();
                }
                long lost = b.structures.stream().filter(w -> w.stat.kind.equals("wall")).mapToLong(w -> w.stat.hp - w.hp).sum();
                long back = s.hp - b.units.get(0).hp;
                most[version - BEFORE] = Math.max(most[version - BEFORE], 100 * back / lost);
            }
        }
        assertTrue(most[0] > 100, "a shell got back more than it had done");
        assertTrue(most[1] >= 45 && most[1] <= 50, "half of it at the most, and not much less: " + most[1]);
    }

    /** What has fallen out of a Storehouse is not put back when somebody mends it. */
    @Test
    void waresAreNotPutBack() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = field(400);
            r.simVersion = version;
            BattleRecord.StructureStat s = house(1, "storage", 25, 25, 1, 1_000);
            s.wares = 4;
            s.loot = new long[] {400, 0, 0};
            r.structures.add(s);
            r.wares.addAll(List.of("a", "b", "c", "d"));
            r.unitStats.add(soldier("soldier", 1_000_000, 0));
            r.unitStats.get(0).speed = 0;
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("damage", 600, 400, 1));
            BattleRecord.DirectiveStat mends = directive("buildings", 300);
            mends.mends = 20;
            above(r, 1, 25_000, 25_000, mends);
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 17_500, 25_500));
            assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
            steps(b, 3);
            BattleResult first = b.result();
            steps(b, 200);
            BattleResult last = b.result();
            assertEquals(first.loot[0], last.loot[0]);
            assertTrue(first.wares > 0);
            assertEquals(version == NOW ? first.wares : 0, last.wares);
        }
    }

    /** One interceptor flies up for a plane, fires and flies home: nobody has struck it down. */
    @Test
    void anInterceptorThatHasFlownHomeIsNoDefenderStruckDown() {
        BattleRecord r = field(400);
        r.structures.add(house(1, "other", 25, 25, 1, 1_000_000));
        BattleRecord.StructureStat t = trap(2, 20, 25, 6_000);
        t.aims = "all";
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = 1;
        g.count = 2;
        t.guards.add(g);
        r.structures.add(t);
        r.unitStats.add(soldier("soldier", 1_000_000, 1));
        BattleRecord.UnitStat i = soldier("interceptor", 100, 10);
        i.intercepts = true;
        i.flies = true;
        i.splash = 500;
        i.speed = 2_000;
        r.unitStats.add(i);
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 18_500, 25_500));
        steps(b, 60);
        assertEquals(3, b.units.size());
        assertTrue(b.units.get(1).gone && b.units.get(2).gone && b.units.get(1).hp > 0);
        assertEquals(0, b.fallen().getOrDefault("guards", 0), "defenders struck down");
    }

    /** A defender who has changed sides and falls then: still one of the town's people. */
    @Test
    void whoeverChangedSidesIsNotForgotten() {
        BattleRecord r = field(400);
        r.structures.add(house(1, "other", 25, 25, 1, 1_000_000));
        r.structures.add(guarded(2, 20, 25, 1, 3));
        r.structures.add(gun(3, 22, 25, 1_000_000, 100)); // it strikes the one who has changed sides, for he is nearer than the soldier
        r.unitStats.add(soldier("soldier", 1_000_000, 0));
        r.unitStats.get(0).speed = 0;
        r.unitStats.add(soldier("guard", 400, 10));
        r.tactics.add(tactic("betray", 1, 6_000, 1));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 17_500, 25_500));
        steps(b, 10);
        assertTrue(give(b, Order.INVOKE, 0, 20_500, 25_500));
        for (int i = 0; i < 300 && !b.ended(); i++) {
            b.step();
        }
        long down = b.units.stream().filter(u -> u.id > 0 && u.hp <= 0).count();
        long turned = b.units.stream().filter(u -> u.id > 0 && u.hp <= 0 && u.turnedUntil > 0).count();
        assertTrue(turned > 0, "one of them fell while he fought for the others");
        assertEquals(down, (long) b.fallen().getOrDefault("guards", 0));
    }
}
