package com.astra.sim;

import static com.astra.sim.BattleTest.field;
import static com.astra.sim.BattleTest.gun;
import static com.astra.sim.BattleTest.house;
import static com.astra.sim.BattleTest.slot;
import static com.astra.sim.BattleTest.stat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** What both sides can do beyond walking and striking, each in a small field of its own. */
class FieldTest {
    private static final int MANY = 1_000_000;

    static BattleRecord.UnitStat soldier(String type, int hp, int damage) {
        BattleRecord.UnitStat s = stat(type, hp, damage, 1_000);
        s.period = 100; // one blow each step
        s.flight = 0;
        s.range = 500;
        s.speed = 250;
        return s;
    }

    static BattleRecord.StructureStat guarded(int id, int x, int y, int stat, int count) {
        BattleRecord.StructureStat s = house(id, "defence", x, y, 1, MANY);
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = stat;
        g.count = count;
        g.reach = 6_000;
        g.every = 100;
        s.guards.add(g);
        return s;
    }

    /** How far somebody goes in so many steps. Nobody walks in a straight line. */
    static double way(Battle b, int unit, int count) {
        double sum = 0;
        for (int i = 0; i < count; i++) {
            Battle.Unit u = b.units.get(unit);
            int x = u.x;
            int y = u.y;
            steps(b, 1);
            sum += Math.hypot(u.x - x, u.y - y);
        }
        return sum;
    }

    static BattleRecord.StructureStat trap(int id, int x, int y, int range) {
        BattleRecord.StructureStat s = house(id, "trap", x, y, 1, 100);
        s.type = "trap" + id;
        s.range = range;
        return s;
    }

    static BattleRecord.TacticSlot tactic(String kind, int amount, int radius, int count) {
        BattleRecord.TacticSlot s = new BattleRecord.TacticSlot();
        s.type = kind;
        s.kind = kind;
        s.amount = amount;
        s.radius = radius;
        s.pulses = 1;
        s.every = 100;
        s.count = count;
        return s;
    }

    private static BattleRecord.DroneStat drone(int side, int radius, BattleRecord.DirectiveStat... directives) {
        BattleRecord.DroneStat d = new BattleRecord.DroneStat();
        d.side = side;
        d.radius = radius;
        d.speed = 1_000;
        d.pause = 60;
        d.rest = 10;
        d.directives.addAll(List.of(directives));
        return d;
    }

    static BattleRecord.DirectiveStat directive(String on, int lasts) {
        BattleRecord.DirectiveStat o = new BattleRecord.DirectiveStat();
        o.type = on;
        o.on = on;
        o.lasts = lasts;
        return o;
    }

    static boolean give(Battle b, String kind, int slot, int x, int y) {
        return b.give(new Order(b.tick(), kind, slot, x, y));
    }

    static void steps(Battle b, int count) {
        for (int i = 0; i < count; i++) {
            assertFalse(b.ended(), "over after " + b.tick() + " steps");
            b.step();
        }
    }

    // ------------------------------------------------------------------ stars

    /** Four buildings of the same weight, felled one after the other: which ones, in this order, and in which step. Returns the stars after each. */
    private static int[] stars(int[] order, int first) {
        BattleRecord r = field(1_000);
        r.quickTicks = 40;
        r.unitStats.add(soldier("waiting", 1, 1));
        r.army.add(slot(0, 1));
        for (int i = 0; i < 4; i++) {
            r.structures.add(house(i + 1, i == 0 ? "core" : "other", 10 + 8 * i, 25, 1, 100));
        }
        r.structures.add(house(5, "wall", 45, 45, 1, 100)); // walls and traps do not count
        r.structures.add(trap(6, 47, 47, 500));
        r.tactics.add(tactic("damage", 100, 400, 4));
        Battle b = new Battle(r);
        steps(b, first);
        int[] stars = new int[order.length];
        for (int i = 0; i < order.length; i++) {
            assertTrue(give(b, Order.INVOKE, 0, 10_500 + 8_000 * order[i], 25_500));
            steps(b, 1);
            stars[i] = b.result().stars;
        }
        return stars;
    }

    @Test
    void aStarForEachShareOneForTheTownCenterAndOneForAQuickVictory() {
        assertArrayEquals(new int[] {0, 1, 2, 4}, stars(new int[] {1, 2, 3, 0}, 40));
        assertArrayEquals(new int[] {1, 2, 3, 4}, stars(new int[] {0, 1, 2, 3}, 40), "the Town Center has a star of its own");
        assertArrayEquals(new int[] {0, 2, 3, 5}, stars(new int[] {1, 2, 3, 0}, 39), "an early fall alone is no victory");
        assertArrayEquals(new int[] {2, 3, 4, 5}, stars(new int[] {0, 1, 2, 3}, 0));
    }

    // ------------------------------------------------------------------ orders for many

    @Test
    void aRallyLeadsEverybodyPastWhateverLiesOnTheWay() {
        int[] steps = new int[2];
        for (int way = 0; way < 2; way++) {
            BattleRecord r = field(2_000);
            r.rallyPause = 100;
            r.rallySpeed = way == 0 ? 0 : 25;
            r.rallyFor = 1_000;
            r.unitStats.add(soldier("soldier", 100, 10));
            r.army.add(slot(0, 2));
            r.structures.add(house(1, "other", 10, 24, 2, MANY));
            r.structures.add(house(2, "other", 40, 24, 2, MANY));
            Battle b = new Battle(r);
            assertFalse(give(b, Order.RALLY, 0, 41_000, 25_000), "nobody is there to hear it");
            assertTrue(give(b, Order.DEPLOY, 0, 5_000, 25_000));
            assertTrue(give(b, Order.DEPLOY, 0, 5_000, 26_000));
            steps(b, 2);
            assertEquals(0, b.units.get(0).target, "the nearest first");
            assertTrue(give(b, Order.RALLY, 0, 41_000, 25_000));
            assertFalse(give(b, Order.RALLY, 0, 41_000, 25_000), "it needs a pause");
            while (b.units.get(0).x < 39_000) {
                steps(b, 1);
                b.units.forEach(u -> assertEquals(1, u.target));
            }
            steps[way] = b.tick();
            assertEquals(MANY, b.structures.get(0).hp);
            steps(b, 5);
            assertTrue(b.structures.get(1).hp < MANY);
            assertTrue(give(b, Order.RALLY, 0, 10_000, 40_000), "to open ground");
            while (b.units.get(0).rallying) {
                steps(b, 1);
            }
            assertTrue(Math.abs(b.units.get(0).x - 10_000) < 1_300 && Math.abs(b.units.get(0).y - 40_000) < 1_300);
            steps(b, 2);
            assertEquals(Battle.STRUCTURE, b.units.get(0).targetKind, "there it looks around again");
            assertEquals(0, b.units.get(0).target);
        }
        assertEquals(1.25, steps[0] / (double) steps[1], .03, "everybody hurries");
    }

    @Test
    void aDetachmentComesOntoTheFieldWithOneOrder() {
        BattleRecord r = field(500);
        r.unitStats.add(soldier("soldier", 100, 10));
        r.unitStats.add(soldier("archer", 100, 10));
        r.army.add(slot(0, 3));
        r.army.add(slot(1, 2));
        r.army.add(slot(0, 4));
        r.army.get(0).detachment = 1;
        r.army.get(1).detachment = 1;
        r.structures.add(house(1, "other", 40, 24, 2, MANY));
        Battle b = new Battle(r);
        assertFalse(give(b, Order.DEPLOY, 0, 5_000, 25_000), "it comes as a whole");
        assertFalse(give(b, Order.DETACH, 0, 5_000, 25_000));
        assertFalse(give(b, Order.DETACH, 2, 5_000, 25_000), "there is none");
        assertFalse(give(b, Order.DETACH, 1, 40_500, 25_000), "on top of a building");
        assertTrue(give(b, Order.DETACH, 1, 5_000, 25_000));
        assertFalse(give(b, Order.DETACH, 1, 5_000, 25_000));
        for (int i = 1; i <= 5; i++) {
            steps(b, 1);
            assertEquals(i, b.units.size(), "one in each step");
        }
        steps(b, 3);
        assertEquals(5, b.units.size());
        assertFalse(give(b, Order.DETACH, 1, 5_000, 25_000), "nobody is left of it");
        assertTrue(give(b, Order.DEPLOY, 2, 5_000, 25_000));
        assertArrayEquals(new int[] {0, 0, 3}, b.armyLeft);
        assertEquals(List.of("soldier", "soldier", "soldier", "archer", "archer", "soldier"), b.units.stream().map(u -> u.stat.type).toList());
    }

    // ------------------------------------------------------------------ walls and gates

    /** A ring of walls around the middle, with a building inside. The wall numbered {@code gate} opens; 0 for none. */
    private static BattleRecord ring(int gate) {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        int id = 2;
        for (int y = 22; y <= 28; y++) {
            for (int x = 22; x <= 28; x++) {
                if (x == 22 || x == 28 || y == 22 || y == 28) {
                    BattleRecord.StructureStat s = house(id, "wall", x, y, 1, MANY);
                    s.opens = id == gate;
                    r.structures.add(s);
                    id++;
                }
            }
        }
        return r;
    }

    @Test
    void whoSneaksGoesThroughGatesAndEverybodyElseBreaksThem() {
        int gate = ring(0).structures.stream().filter(s -> s.x == 22 && s.y == 24).findFirst().orElseThrow().id;
        for (boolean sneaks : new boolean[] {false, true}) {
            BattleRecord r = ring(gate);
            r.unitStats.add(soldier("commando", 100, 10));
            r.unitStats.get(0).sneaks = sneaks;
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 15_500, 25_500));
            steps(b, 200);
            boolean whole = b.structures.stream().filter(s -> s.stat.kind.equals("wall")).allMatch(s -> s.hp == MANY);
            assertEquals(sneaks, whole);
            assertEquals(sneaks, b.structures.get(0).hp < MANY);
        }
    }

    @Test
    void defendersGoThroughTheirOwnGate() {
        BattleRecord open = ring(0);
        int gate = open.structures.stream().filter(s -> s.x == 22 && s.y == 23).findFirst().orElseThrow().id;
        for (int way = 0; way < 2; way++) {
            BattleRecord r = ring(way == 0 ? 0 : gate);
            r.climbCost = 60;
            r.structures.set(0, guarded(1, 25, 25, 1, 1));
            r.structures.get(0).guards.get(0).reach = 12_000;
            r.unitStats.add(soldier("soldier", MANY, 0));
            r.unitStats.add(soldier("guard", 100, 1));
            r.unitStats.get(0).speed = 0;
            r.army.add(slot(0, 1));
            r.unitStats.add(soldier("waiting", 1, 1));
            r.army.add(slot(2, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 16_500, 25_500));
            int crossed = -1;
            for (int i = 0; i < 100; i++) {
                steps(b, 1);
                if (b.units.size() > 1 && b.units.get(1).x / 1000 == 22) {
                    crossed = b.units.get(1).y / 1000;
                }
            }
            assertEquals(way == 0 ? -1 : 23, crossed, "whoever has no gate waits");
            assertTrue(b.structures.stream().allMatch(s -> s.hp == MANY), "nobody breaks his own walls");
        }
    }

    @Test
    void theRubbleOfABastionHoldsAttackersUp() {
        int[] at = new int[2];
        for (int way = 0; way < 2; way++) {
            BattleRecord r = field(1_000);
            BattleRecord.StructureStat s = house(1, "wall", 20, 24, 2, 10);
            s.slow = way == 0 ? 0 : 40;
            r.structures.add(s);
            r.structures.add(house(2, "other", 40, 24, 2, MANY));
            r.unitStats.add(soldier("soldier", 100, 10));
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("damage", 100, 500, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.INVOKE, 0, 21_000, 25_000));
            steps(b, 1);
            assertTrue(give(b, Order.DEPLOY, 0, 15_500, 25_500));
            steps(b, 40);
            at[way] = b.units.get(0).x;
        }
        assertEquals(15_500 + 40 * 250, at[0], 1_500);
        assertTrue(at[1] < at[0] - 500, "rubble: " + at[0] + " and " + at[1]);
    }

    // ------------------------------------------------------------------ traps

    @Test
    void caltropsSlowWhoeverIsNear() {
        BattleRecord r = field(1_000);
        BattleRecord.StructureStat t = trap(1, 20, 25, 1_000);
        t.slow = 50;
        t.slowFor = 20;
        t.splash = 3_000;
        r.structures.add(t);
        r.structures.add(house(2, "other", 40, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 10));
        r.unitStats.add(soldier("plane", 100, 10));
        r.unitStats.get(1).flies = true;
        r.army.add(slot(0, 1));
        r.army.add(slot(1, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 10_500, 25_500));
        assertTrue(give(b, Order.DEPLOY, 1, 10_500, 25_500));
        while (!b.structures.get(0).sprung) {
            steps(b, 1);
        }
        int plane = b.units.get(1).x;
        assertEquals(10 * 125, way(b, 0, 10), 20);
        assertEquals(10 * 250, b.units.get(1).x - plane, 20, "nothing holds up a plane");
        steps(b, 10);
        assertEquals(4 * 250, way(b, 0, 4), 20, "worn out");
    }

    @Test
    void whoSneaksSetsOffNoTrap() {
        for (boolean sneaks : new boolean[] {false, true}) {
            BattleRecord r = field(1_000);
            BattleRecord.StructureStat t = trap(1, 20, 25, 1_000);
            t.damage = 60;
            t.splash = 2_000;
            r.structures.add(t);
            r.structures.add(house(2, "other", 30, 25, 1, MANY));
            r.unitStats.add(soldier("commando", 100, 10));
            r.unitStats.get(0).sneaks = sneaks;
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 10_500, 25_500));
            steps(b, 90);
            assertEquals(!sneaks, b.structures.get(0).sprung);
            assertEquals(sneaks ? 100 : 40, b.units.get(0).hp);
        }
    }

    @Test
    void aSignalCallsOutTheDefendersOfTheNeighbourhood() {
        BattleRecord r = field(1_000);
        BattleRecord.StructureStat t = trap(1, 20, 25, 1_000);
        t.alert = 9_000;
        r.structures.add(t);
        r.structures.add(guarded(2, 28, 25, 1, 3));
        r.structures.add(guarded(3, 45, 25, 1, 3)); // too far away
        for (int i = 1; i < 3; i++) { // they come in waves
            BattleRecord.StructureStat s = r.structures.get(i);
            s.endless = 1;
            s.guardRange = 1_000;
            s.guardPeriod = 10_000;
            s.guardWave = 2;
            s.guardMost = 3;
        }
        t.alertRate = 20;
        t.alertSpeed = 100;
        t.alertFor = 30;
        r.unitStats.add(soldier("soldier", MANY, 10));
        r.unitStats.add(soldier("guard", 100, 1));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 10_500, 25_500));
        while (!b.structures.get(0).sprung) {
            assertEquals(1, b.units.size());
            steps(b, 1);
        }
        steps(b, 2);
        assertEquals(3, b.units.size(), "one wave, and only out of the building nearby");
        assertTrue(way(b, 1, 6) > 5 * 450, "for a while they are faster; the first step is for finding the way");
        steps(b, 30);
        assertEquals(3, b.units.size());
    }

    @Test
    void aDecoyDrawsEverybodyUntilItIsWornOut() {
        BattleRecord r = field(1_000);
        BattleRecord.StructureStat t = trap(1, 20, 30, 6_000);
        t.lure = 8_000;
        t.lureFor = 60;
        t.hp = MANY;
        r.structures.add(t);
        r.structures.add(house(2, "other", 40, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 10));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 10_500, 25_500));
        steps(b, 1);
        assertEquals(1, b.units.get(0).target);
        while (!b.structures.get(0).sprung) {
            steps(b, 1);
        }
        steps(b, 50);
        assertEquals(0, b.units.get(0).target);
        assertTrue(b.structures.get(0).hp < MANY, "they strike it");
        steps(b, 15);
        assertEquals(0, b.structures.get(0).hp);
        assertEquals(1, b.units.get(0).target);
        assertEquals(0, b.result().percent, "a trap is no building");
    }

    @Test
    void whoLiesInAmbushComesOutWhenSomebodyIsNear() {
        BattleRecord r = field(1_000);
        BattleRecord.StructureStat t = trap(1, 20, 25, 1_500);
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = 1;
        g.count = 3;
        t.guards.add(g);
        t.guardPeriod = 200;
        r.structures.add(t);
        r.structures.add(house(2, "other", 40, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", MANY, 10));
        r.unitStats.add(soldier("guard", MANY, 1));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 10_500, 25_500));
        while (!b.structures.get(0).sprung) {
            steps(b, 1);
            assertEquals(1, b.units.size());
        }
        steps(b, 8);
        assertEquals(4, b.units.size());
        assertEquals(Battle.UNIT, b.units.get(0).targetKind, "they are fought first");
    }

    @Test
    void aBatteryWaitsForPlanesAndARadarForDrones() {
        BattleRecord r = field(1_000);
        BattleRecord.StructureStat battery = trap(1, 20, 25, 3_000);
        battery.aims = "air";
        battery.damage = 100;
        battery.splash = 500;
        battery.flight = 3;
        BattleRecord.StructureStat radar = trap(2, 30, 25, 3_000);
        radar.aims = "air";
        radar.downs = true;
        r.structures.add(battery);
        r.structures.add(radar);
        r.structures.add(house(3, "other", 45, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 10));
        r.unitStats.add(soldier("plane", 100, 10));
        r.unitStats.get(1).flies = true;
        r.army.add(slot(0, 1));
        r.army.add(slot(1, 1));
        r.drones.add(drone(0, 5_000, directive("own", 100)));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 15_500, 25_500));
        steps(b, 90);
        assertFalse(b.structures.get(0).sprung || b.structures.get(1).sprung);
        assertTrue(give(b, Order.DEPLOY, 1, 15_500, 25_500));
        steps(b, 40);
        assertTrue(b.structures.get(0).sprung);
        assertFalse(b.units.get(1).alive());
        assertTrue(b.units.get(0).alive());
        assertFalse(b.structures.get(1).sprung, "the plane never came so far");
        assertTrue(give(b, Order.FLY, 0, 30_500, 20_000));
        steps(b, 30);
        assertTrue(b.drones.get(0).up, "it passes at a distance");
        steps(b, 40);
        assertTrue(give(b, Order.FLY, 0, 30_500, 24_500));
        steps(b, 10);
        assertTrue(b.structures.get(1).sprung);
        assertFalse(b.drones.get(0).up);
        steps(b, 60);
        assertFalse(give(b, Order.FLY, 0, 10_000, 10_000), "it is gone");
    }

    // ------------------------------------------------------------------ drones

    /** A drone that is where it is wanted within one step, and has only this one directive. */
    static BattleRecord.DroneStat above(BattleRecord r, int side, int x, int y, BattleRecord.DirectiveStat o) {
        BattleRecord.DroneStat d = drone(side, 6_000, o);
        d.speed = 100_000;
        d.fromX = x;
        d.fromY = y;
        d.toX = x;
        d.toY = y;
        r.drones.add(d);
        return d;
    }

    @Test
    void aDroneCarriesOutItsTwoDirectivesInTurnWhereverItHovers() {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 10));
        r.army.add(slot(0, 1));
        BattleRecord.DirectiveStat one = directive("own", 40);
        one.damage = 50;
        BattleRecord.DirectiveStat other = directive("own", 30);
        other.damage = 20;
        r.drones.add(drone(0, 5_000, one, other));
        r.drones.get(0).gap = 20;
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        steps(b, 20);
        assertEquals(10, blow(b));
        assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
        assertFalse(give(b, Order.FLY, 0, 20_000, 25_000), "one flight after the other");
        steps(b, 10);
        assertEquals(10, blow(b), "it is on its way");
        List<Integer> blows = new java.util.ArrayList<>(List.of(10));
        for (int i = 0; i < 160; i++) {
            int blow = blow(b);
            if (blow != blows.get(blows.size() - 1)) {
                blows.add(blow);
            }
        }
        assertEquals(List.of(10, 15, 10, 12, 10, 15), blows, "one after the other with a pause between them, and round again");

        while (b.drones.get(0).waits > 0 || b.drones.get(0).left < 20) {
            steps(b, 1);
        }
        int turn = b.drones.get(0).turn;
        int left = b.drones.get(0).left;
        assertTrue(give(b, Order.FLY, 0, 45_000, 25_000));
        steps(b, 15);
        assertFalse(b.drones.get(0).there);
        assertEquals(10, blow(b), "it does nothing on its way");
        assertEquals(List.of(turn, left), List.of(b.drones.get(0).turn, b.drones.get(0).left), "and loses nothing by it");
        steps(b, 10);
        assertTrue(b.drones.get(0).there);
        assertTrue(b.drones.get(0).turn != turn || b.drones.get(0).left < left);
        assertEquals(10, blow(b), "too far away");
    }

    @Test
    void aDirectiveKnowsWhomItIsMeantFor() {
        for (String only : List.of("", "factory", "mounted", "general", "planes", "ground")) {
            for (int side = 0; side < 2; side++) {
                BattleRecord r = field(500);
                r.structures.add(house(1, "other", 45, 25, 1, MANY));
                for (String type : List.of("factory", "mounted", "general", "planes", "helicopter")) {
                    BattleRecord.UnitStat s = soldier(type, 100, 1);
                    s.speed = 0;
                    s.factory = type.equals("factory");
                    s.mounted = type.equals("mounted");
                    s.general = type.equals("general");
                    s.flies = type.equals("planes") || type.equals("helicopter");
                    s.hovers = type.equals("helicopter");
                    r.unitStats.add(s);
                    r.army.add(slot(r.army.size(), 1));
                }
                BattleRecord.DirectiveStat o = directive(side == 0 ? "own" : "foe", 100);
                o.only = only;
                o.damage = 10;
                above(r, side, 25_000, 25_000, o);
                Battle b = new Battle(r);
                for (int i = 0; i < 5; i++) {
                    assertTrue(give(b, Order.DEPLOY, i, 25_000, 24_000 + 500 * i));
                }
                if (side == 0) {
                    assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
                }
                steps(b, 3);
                int with = side;
                List<String> helped = b.units.stream().filter(u -> u.auras[with] != null).map(u -> u.stat.type).toList();
                assertEquals(only.isEmpty() ? List.of("factory", "mounted", "general", "planes", "helicopter")
                        : only.equals("ground") ? List.of("factory", "mounted", "general", "helicopter") : List.of(only), helped, "for " + only);
                assertTrue(b.units.stream().allMatch(u -> u.auras[1 - with] == null));
            }
        }
    }

    /** One soldier who strikes a house for so many steps, below a drone with this directive or without one. Returns what the house has lost. */
    private static int work(int side, BattleRecord.DirectiveStat o, int count) {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 10));
        r.unitStats.get(0).period = 400;
        r.army.add(slot(0, 1));
        if (o != null) {
            above(r, side, 25_000, 25_000, o);
        }
        Battle b = new Battle(r);
        if (o != null && side == 0) {
            assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
        }
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        steps(b, 20);
        int before = b.structures.get(0).hp;
        steps(b, count);
        return before - b.structures.get(0).hp;
    }

    @Test
    void agilityMakesThemStrikeMoreOftenAndDuressLessOften() {
        assertEquals(100, work(0, null, 40));
        BattleRecord.DirectiveStat faster = directive("own", 200);
        faster.rate = 50;
        assertEquals(200, work(0, faster, 40));
        BattleRecord.DirectiveStat least = directive("foe", 200);
        least.only = "ground";
        least.least = 800;
        assertEquals(50, work(1, least, 40));
        least.least = 300;
        assertEquals(100, work(1, least, 40), "whoever needs longer anyway does not notice it");
        BattleRecord.DirectiveStat weaker = directive("foe", 200);
        weaker.damage = -20;
        assertEquals(80, work(1, weaker, 40));
    }

    @Test
    void nothingSlowsWhoeverMovesAcrossAllTerrain() {
        int[] way = new int[3];
        for (int i = 0; i < 3; i++) {
            BattleRecord r = field(500);
            r.structures.add(house(1, "other", 45, 25, 1, MANY));
            r.unitStats.add(soldier("soldier", 100, 10));
            r.unitStats.get(0).speed = 100;
            r.army.add(slot(0, 1));
            if (i > 0) {
                BattleRecord.DirectiveStat slower = directive("foe", 200);
                slower.speed = -50;
                above(r, 1, 25_000, 25_000, slower);
            }
            if (i > 1) {
                BattleRecord.DirectiveStat steady = directive("own", 200);
                steady.steady = true;
                above(r, 0, 25_000, 25_000, steady);
            }
            Battle b = new Battle(r);
            if (i > 1) {
                assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
            }
            steps(b, 2);
            assertTrue(give(b, Order.DEPLOY, 0, 22_000, 25_500));
            steps(b, 10);
            way[i] = (int) way(b, 0, 20);
        }
        assertEquals(way[0], way[2], 30);
        assertTrue(Math.abs(way[0] - 2 * way[1]) < 30, java.util.Arrays.toString(way));
    }

    @Test
    void amplificationMakesMoreOfWhateverHeals() {
        for (int more : new int[] {0, 50}) {
            BattleRecord r = field(500);
            r.structures.add(house(1, "other", 45, 25, 1, MANY));
            r.unitStats.add(soldier("soldier", 100, 10));
            r.unitStats.get(0).speed = 0;
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("heal", 20, 3_000, 2));
            BattleRecord.DirectiveStat o = directive("own", 300);
            o.heal = more;
            above(r, 0, 25_000, 25_000, o);
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 25_000, 25_500));
            assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
            steps(b, 2);
            b.units.get(0).hp = 40;
            assertTrue(give(b, Order.INVOKE, 0, 25_000, 25_500));
            steps(b, 2);
            assertEquals(more == 0 ? 60 : 70, b.units.get(0).hp);
            b.units.get(0).hp = 95;
            assertTrue(give(b, Order.INVOKE, 0, 25_000, 25_500));
            steps(b, 2);
            assertEquals(100, b.units.get(0).hp, "never more than it had");
        }
    }

    @Test
    void demoralizedDefendersComeOutWeakerAndMobilizedOnesSooner() {
        BattleRecord.DirectiveStat weaker = directive("houses", 300);
        weaker.weaken = 20;
        BattleRecord.DirectiveStat sooner = directive("houses", 300);
        sooner.rate = 100;
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            BattleRecord r = field(500);
            r.structures.add(guarded(1, 25, 25, 1, 50));
            r.structures.get(0).guards.get(0).every = 800;
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).speed = 0;
            r.unitStats.add(soldier("guard", 100, 0));
            r.army.add(slot(0, 1));
            if (i > 0) {
                above(r, i - 1, 25_000, 25_000, i == 1 ? weaker : sooner);
            }
            Battle b = new Battle(r);
            if (i == 1) {
                assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
            }
            steps(b, 2);
            assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
            steps(b, 33);
            out[i] = b.units.size() - 1;
            assertEquals(i == 1 ? 80 : 100, b.units.get(b.units.size() - 1).hp);
        }
        assertEquals(out[0], out[1]);
        assertTrue(out[2] >= 2 * out[0] - 1, java.util.Arrays.toString(out));
    }

    @Test
    void whoIsCoveredIsNoTargetFromFarAway() {
        BattleRecord.DirectiveStat cover = directive("own", 300);
        cover.hide = 6_000;
        BattleRecord.DirectiveStat watch = directive("tower", 300);
        watch.sees = true;
        for (int i = 0; i < 4; i++) { // without a drone; covered; covered, but near; covered, and the gun is told where they are
            BattleRecord r = field(500);
            r.structures.add(gun(1, 25, 25, MANY, 1));
            r.structures.get(0).type = "tower";
            r.structures.get(0).period = 100;
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).speed = 0;
            r.unitStats.add(soldier("guard", MANY, 1_000));
            r.unitStats.get(1).speed = 0;
            r.unitStats.get(1).range = 12_000;
            r.structures.add(guarded(2, 27, 25, 1, 1));
            r.structures.get(1).guards.get(0).reach = 12_000;
            r.army.add(slot(0, 1));
            if (i > 0) {
                above(r, 0, 20_000, 25_000, cover);
            }
            if (i > 2) {
                above(r, 1, 25_000, 25_000, watch);
            }
            Battle b = new Battle(r);
            if (i > 0) {
                assertTrue(give(b, Order.FLY, 0, 20_000, 25_000));
            }
            steps(b, 2);
            assertTrue(give(b, Order.DEPLOY, 0, i == 2 ? 23_000 : 18_000, 25_500));
            steps(b, 12); // until the drone has seen them
            int before = b.units.get(0).hp;
            steps(b, 30);
            int lost = before - b.units.get(0).hp;
            assertEquals(2, b.units.size());
            assertEquals(i != 1, lost % 1_000 > 0, "the gun, case " + i);
            assertEquals(i == 0 || i == 2, lost >= 1_000, "the defender, case " + i);
        }
    }

    @Test
    void whoIsInTheSmokeStrikesNoFartherThanItLets() {
        BattleRecord.DirectiveStat smoke = directive("foe", 300);
        smoke.cap = 3_000;
        for (int i = 0; i < 2; i++) {
            BattleRecord r = field(500);
            r.structures.add(house(1, "other", 25, 25, 1, MANY));
            r.unitStats.add(soldier("archer", 100, 10));
            r.unitStats.get(0).range = 5_000;
            r.unitStats.get(0).speed = 100;
            r.army.add(slot(0, 1));
            if (i > 0) {
                above(r, 1, 25_000, 25_000, smoke);
            }
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 15_000, 25_500));
            while (b.structures.get(0).hp == MANY) {
                steps(b, 1);
            }
            int away = 25_000 - b.units.get(0).x;
            assertTrue(i == 0 ? away > 4_800 && away <= 5_000 : away > 2_800 && away <= 3_000, "from " + away);
        }
    }

    @Test
    void anEagleEyeHoldsTrapsForAsLongAsItLooks() {
        BattleRecord r = field(500);
        BattleRecord.StructureStat mine = trap(1, 25, 25, 1_000);
        mine.damage = 50;
        r.structures.add(mine);
        r.structures.add(house(2, "other", 45, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 1));
        r.unitStats.get(0).speed = 0;
        r.army.add(slot(0, 1));
        BattleRecord.DirectiveStat eye = directive("traps", 40);
        eye.locks = true;
        above(r, 0, 25_000, 25_000, eye).gap = 100;
        Battle b = new Battle(r);
        assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
        steps(b, 2);
        assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_000));
        steps(b, 40);
        assertFalse(b.structures.get(0).sprung);
        steps(b, 15);
        assertTrue(b.structures.get(0).sprung, "the other directive has its turn, and there is none");
        assertEquals(50, b.units.get(0).hp);
    }

    @Test
    void nothingSilencesABuildingUnderCounterintelligence() {
        for (boolean late : new boolean[] {false, true}) {
            BattleRecord r = field(500);
            r.structures.add(gun(1, 25, 25, MANY, 1));
            r.structures.get(0).period = 100;
            r.structures.add(house(2, "other", 40, 40, 1, 100));
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).speed = 0;
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("lock", 200, 3_000, 1));
            BattleRecord.DirectiveStat o = directive("buildings", 300);
            o.guarded = true;
            BattleRecord.DroneStat d = above(r, 1, 25_000, 25_000, o);
            if (late) { // it comes when they are silent already
                d.speed = 1_000;
                d.fromX = 50_000;
            }
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
            steps(b, 5);
            assertTrue(give(b, Order.INVOKE, 0, 25_000, 25_500));
            steps(b, 4);
            int hp = b.units.get(0).hp;
            steps(b, 5);
            assertEquals(late, b.units.get(0).hp == hp);
            steps(b, 40);
            assertTrue(b.units.get(0).hp < hp);
        }
    }

    @Test
    void barbedWireReturnsPartOfABlowOnAWall() {
        for (String kind : List.of("wall", "other")) {
            for (int splash : new int[] {0, 1_500, 2_000, -1_500}) { // the third one is a shell, the last one is in a battle from before version 11
                BattleRecord r = field(500);
                r.simVersion = splash < 0 ? 10 : r.simVersion;
                for (int i = 0; i < 3; i++) {
                    r.structures.add(house(1 + i, kind, 25, 24 + i, 1, MANY));
                }
                r.structures.add(house(4, "other", 45, 45, 1, MANY));
                r.unitStats.add(soldier("soldier", MANY, 100));
                r.unitStats.get(0).splash = Math.abs(splash);
                r.unitStats.get(0).bombards = splash == 2_000;
                r.unitStats.get(0).period = 100_000; // it strikes only once
                r.army.add(slot(0, 1));
                BattleRecord.DirectiveStat wire = directive("foe", 300);
                wire.thorns = 30;
                above(r, 1, 25_000, 25_000, wire);
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
                b.units.get(0).targetKind = Battle.STRUCTURE;
                b.units.get(0).target = 1;
                steps(b, 12);
                assertTrue(b.structures.get(1).hp < MANY, "it has struck");
                long walls = kind.equals("wall") ? b.structures.stream().filter(s -> s.hp < MANY).count() : 0;
                assertEquals(kind.equals("other") ? 0 : splash == 2_000 || splash < 0 ? 3 : 1, walls);
                long lost = kind.equals("wall") ? b.structures.stream().mapToLong(s -> s.stat.hp - s.hp).sum() : 0;
                assertEquals(splash < 0 ? 30 * Math.min(1, walls) : 30 * lost / 100.0, MANY - b.units.get(0).hp, splash < 0 ? 0 : walls, "every wall that is hit pays back its part of what it has lost");
            }
        }
    }

    @Test
    void foundationsBringBuildingsBackAndTypesOfBuildingsAreHelpedAlone() {
        BattleRecord r = field(500);
        r.structures.add(gun(1, 25, 25, 1_000, 10));
        r.structures.get(0).type = "ballistatower";
        r.structures.get(0).period = 100;
        r.structures.add(gun(2, 25, 27, 1_000, 0));
        r.structures.add(house(3, "other", 45, 45, 1, 1_000));
        r.unitStats.add(soldier("soldier", MANY, 1));
        r.unitStats.get(0).speed = 0;
        r.army.add(slot(0, 1));
        BattleRecord.DirectiveStat mends = directive("buildings", 80);
        mends.mends = 10;
        above(r, 1, 25_000, 25_000, mends);
        BattleRecord.DirectiveStat pierce = directive("ballistatower", 300);
        pierce.damage = 50;
        r.drones.get(0).directives.add(pierce);
        Battle b = new Battle(r);
        b.structures.get(0).hp = 500;
        b.structures.get(1).hp = 995;
        b.structures.get(2).hp = 500;
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        steps(b, 40);
        assertEquals(List.of(550, 1_000, 500), b.structures.stream().map(s -> s.hp).toList(), "one hundredth with each pulse, but never more than whole, and only below it");
        steps(b, 20);
        int hp = b.units.get(0).hp;
        steps(b, 1);
        assertEquals(10, hp - b.units.get(0).hp);
        steps(b, 40);
        hp = b.units.get(0).hp;
        steps(b, 1);
        assertEquals(15, hp - b.units.get(0).hp);
    }

    @Test
    void propagandaWinsOneDefenderAfterTheOther() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 3));
        r.structures.add(guarded(2, 27, 25, 2, 1));
        r.unitStats.add(soldier("soldier", MANY, 1));
        r.unitStats.get(0).speed = 0;
        r.unitStats.add(soldier("guard", MANY, 1));
        r.unitStats.add(soldier("general", MANY, 1));
        r.unitStats.get(2).loyal = true;
        r.army.add(slot(0, 1));
        BattleRecord.DirectiveStat o = directive("foe", 300);
        o.turns = 60;
        above(r, 0, 24_000, 25_000, o);
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
        steps(b, 20);
        assertEquals(5, b.units.size());
        assertTrue(give(b, Order.FLY, 0, 24_000, 25_000));
        List<Long> won = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            steps(b, 1);
            long now = b.units.stream().filter(u -> u.side == Battle.ATTACKER).count() - 1;
            if (won.isEmpty() || won.get(won.size() - 1) != now) {
                won.add(now);
            }
        }
        assertEquals(List.of(1L, 2L, 3L), won, "with every pulse one more, but never a general");
        boolean back = false;
        for (int i = 0; i < 30; i++) {
            steps(b, 1);
            back |= b.units.stream().filter(u -> u.side == Battle.ATTACKER).count() == 3;
        }
        assertTrue(back, "only for a while, until the next pulse");
    }

    @Test
    void aGeneralsWoundsAreToldInTheResult() {
        for (int hp : new int[] {200, 150, 1, 0}) {
            BattleRecord r = field(20);
            r.structures.add(house(1, "other", 25, 25, 1, MANY));
            r.unitStats.add(soldier("general", 200, 1));
            r.unitStats.get(0).general = true;
            r.unitStats.add(soldier("soldier", 100, 1));
            r.army.add(slot(0, 1));
            r.army.add(slot(1, 1));
            Battle b = new Battle(r);
            assertArrayEquals(new int[] {100, 100}, b.result().leaders, "whoever stays behind is not hurt");
            assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
            assertTrue(give(b, Order.DEPLOY, 1, 23_400, 26_500));
            steps(b, 2);
            b.units.get(0).hp = hp;
            assertArrayEquals(new int[] {hp / 2, 100}, b.result().leaders, "only generals are asked for");
        }
    }

    /** What the building with the first number loses in one step. */
    static int blow(Battle b) {
        int before = b.structures.get(0).hp;
        steps(b, 1);
        return before - b.structures.get(0).hp;
    }

    @Test
    void theDroneOfTheTownGoesToAndFroAndFallsWithItsHouse() {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.structures.add(house(2, "other", 40, 40, 1, 100));
        r.unitStats.add(soldier("soldier", 100, 10));
        r.army.add(slot(0, 1));
        BattleRecord.DirectiveStat weaker = directive("foe", 30);
        weaker.damage = -20;
        BattleRecord.DroneStat d = drone(1, 6_000, weaker);
        d.house = 2;
        d.fromX = 40_500;
        d.fromY = 40_500;
        d.toX = 25_500;
        d.toY = 25_500;
        r.drones.add(d);
        r.tactics.add(tactic("damage", 100, 400, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        int least = Integer.MAX_VALUE;
        int most = 0;
        boolean back = false;
        for (int i = 0; i < 120; i++) {
            int blow = blow(b);
            least = blow > 0 ? Math.min(least, blow) : least;
            most = Math.max(most, blow);
            back |= i > 40 && b.drones.get(0).x > 40_000;
        }
        assertEquals(List.of(8, 10), List.of(least, most), "weaker while it is near");
        assertTrue(back);
        assertFalse(give(b, Order.FLY, 0, 20_000, 20_000), "it is not the attacker's");
        assertTrue(give(b, Order.INVOKE, 0, 40_500, 40_500));
        steps(b, 1);
        assertFalse(b.drones.get(0).up);
        steps(b, 20);
        for (int i = 0; i < 60; i++) {
            assertEquals(10, blow(b));
        }
    }

    // ------------------------------------------------------------------ tactics

    @Test
    void sabotageSilencesBuildingsForAWhile() {
        BattleRecord r = field(1_000);
        r.structures.add(gun(1, 25, 25, MANY, 1));
        r.structures.get(0).period = 100;
        r.structures.add(guarded(2, 27, 25, 1, 50));
        r.structures.get(1).guards.get(0).every = 1_000;
        r.unitStats.add(soldier("soldier", MANY, 1));
        r.unitStats.get(0).speed = 0;
        r.unitStats.add(soldier("guard", 1, 0));
        r.army.add(slot(0, 1));
        r.tactics.add(tactic("lock", 30, 3_000, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        steps(b, 15);
        int hp = b.units.get(0).hp;
        int units = b.units.size();
        assertTrue(hp < MANY && units > 1);
        assertTrue(give(b, Order.INVOKE, 0, 26_000, 25_500));
        steps(b, 3); // what was in the air already lands
        hp = b.units.get(0).hp;
        units = b.units.size();
        steps(b, 26);
        assertEquals(hp, b.units.get(0).hp);
        assertEquals(units, b.units.size());
        steps(b, 15);
        assertTrue(b.units.get(0).hp < hp);
        assertTrue(b.units.size() > units);
    }

    @Test
    void whoIsBetrayedFightsForTheOtherSideForAWhile() {
        BattleRecord r = field(1_000);
        r.structures.add(guarded(1, 25, 25, 1, 2));
        r.unitStats.add(soldier("soldier", MANY, 0));
        r.unitStats.add(soldier("guard", MANY, 7));
        r.unitStats.add(soldier("waiting", 1, 1));
        r.unitStats.get(0).speed = 0;
        r.army.add(slot(0, 1));
        r.army.add(slot(2, 1));
        r.tactics.add(tactic("turn", 40, 10_000, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
        steps(b, 30);
        assertEquals(3, b.units.size());
        assertTrue(b.units.get(0).hp < MANY);
        assertTrue(give(b, Order.INVOKE, 0, 21_000, 25_500));
        steps(b, 2);
        assertTrue(b.units.stream().allMatch(u -> u.side == Battle.ATTACKER));
        int hp = b.units.get(0).hp;
        steps(b, 36);
        assertEquals(hp, b.units.get(0).hp);
        assertTrue(b.structures.get(0).hp < MANY, "they turn against their own town");
        steps(b, 40);
        assertEquals(2, b.units.stream().filter(u -> u.side == Battle.GUARD).count());
        assertTrue(b.units.get(0).hp < hp);
        assertArrayEquals(new int[] {0, 1}, b.result().returning, "nobody takes them home");
    }

    @Test
    void generalsAndCommandersAreNotBetrayed() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 2));
        r.unitStats.add(soldier("soldier", MANY, 1));
        r.unitStats.add(soldier("guard", MANY, 1));
        r.unitStats.get(1).loyal = true;
        r.army.add(slot(0, 1));
        r.tactics.add(tactic("turn", 40, 10_000, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
        steps(b, 20);
        assertTrue(give(b, Order.INVOKE, 0, 22_000, 25_500));
        steps(b, 5);
        assertEquals(2, b.units.stream().filter(u -> u.side == Battle.GUARD).count());
    }

    // ------------------------------------------------------------------ carriers and scouts

    @Test
    void whoeverIsCarriedGetsOutAtTheTargetOrWhereTheCarrierBreaksDown() {
        for (boolean breaks : new boolean[] {false, true}) {
            BattleRecord r = field(1_000);
            r.structures.add(house(1, "other", 40, 25, 1, MANY));
            r.unitStats.add(soldier("carrier", 100, 10));
            r.unitStats.add(soldier("passenger", 100, 5));
            r.unitStats.get(0).cargo = 1;
            r.unitStats.get(0).cargoCount = 5;
            r.army.add(slot(0, 1));
            if (breaks) {
                BattleRecord.StructureStat mine = trap(2, 20, 25, 1_000);
                mine.damage = 150;
                mine.splash = 3_000;
                r.structures.add(mine);
            }
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 10_500, 25_500));
            steps(b, 125);
            assertEquals(!breaks, b.units.get(0).alive());
            assertEquals(6, b.units.size());
            steps(b, 100);
            assertEquals(breaks ? 5 : 6, b.units.stream().filter(Battle.Unit::alive).count(), "they are not hit by the blow that breaks it");
            assertEquals(breaks ? 5 * 5 : 5 * 5 + 10, blow(b));
            b.structures.get(0).hp = 0; // nothing defends the town, but nobody goes home before something has fallen
            assertArrayEquals(new int[] {breaks ? 0 : 1}, b.result().returning, "whoever rode along belongs to the carrier");
        }
    }

    @Test
    void aTransportPlaneDropsItsLoadBehindTheWallsAndFliesHome() {
        BattleRecord r = ring(0);
        r.unitStats.add(soldier("plane", 100, 0));
        r.unitStats.add(soldier("paratrooper", 100, 5));
        r.unitStats.get(0).flies = true;
        r.unitStats.get(0).plane = true;
        r.unitStats.get(0).lets = 1;
        r.unitStats.get(0).wave = 5;
        r.unitStats.get(0).waveMost = 7;
        r.unitStats.get(0).waveEvery = 15_000;
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 24_500, 25_500), "a plane can be sent anywhere");
        assertEquals(0, b.units.get(0).y == 25_500 ? b.units.get(0).x : -1, "it comes in from the edge");
        steps(b, 100);
        assertEquals(6, b.units.size());
        steps(b, 15);
        assertEquals(25, blow(b));
        assertEquals(0, b.armyLeft[0], "it is still on its way");
        while (!b.units.get(0).gone) {
            steps(b, 1);
        }
        steps(b, 40);
        assertEquals(1, b.armyLeft[0], "it can be sent again");
        assertTrue(give(b, Order.DEPLOY, 0, 24_500, 25_500));
        steps(b, 110);
        assertEquals(9, b.units.size(), "never more than seven at the same time");
        assertTrue(b.structures.stream().filter(s -> s.stat.kind.equals("wall")).allMatch(s -> s.hp == MANY));
        b.structures.stream().filter(Battle.Structure::counts).forEach(s -> s.hp = 0);
        assertArrayEquals(new int[] {1}, b.result().returning, "the plane is there again when nothing defends the town");
    }

    /** A defender on foot once stood still for the rest of a battle because a plane was above a house. */
    @Test
    void aPlaneAboveAHouseIsReachedByWhoeverCanHitIt() {
        BattleRecord r = field(500);
        r.structures.add(house(1, "other", 24, 24, 4, MANY));
        r.structures.add(guarded(2, 38, 25, 1, 1));
        r.structures.get(1).guards.get(0).reach = 20_000;
        r.unitStats.add(soldier("plane", 1_000, 1));
        r.unitStats.get(0).flies = true;
        r.unitStats.get(0).range = 100;
        r.unitStats.add(soldier("guard", 100, 1));
        r.unitStats.get(1).range = 2_600;
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 18_000, 26_000));
        for (int i = 0; i < 120; i++) {
            steps(b, 1);
            Battle.Unit guard = b.units.get(b.units.size() - 1);
            assertFalse(guard.x > 25_000 && guard.x < 27_000 && guard.y > 25_000 && guard.y < 27_000, "nobody walks through a house, only over its edge: " + guard.x + "," + guard.y);
        }
        assertTrue(b.units.get(0).hp < 1_000);
    }

    @Test
    void whatIsMarkedSuffersMoreFromEverybody() {
        BattleRecord r = field(1_000);
        r.markTicks = 20;
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", 100, 100));
        r.unitStats.add(soldier("recon", 100, 0));
        r.unitStats.get(1).marks = 30;
        r.unitStats.get(1).period = 100_000;
        r.army.add(slot(0, 1));
        r.army.add(slot(1, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        steps(b, 10);
        assertEquals(100, blow(b));
        assertTrue(give(b, Order.DEPLOY, 1, 23_400, 24_500));
        steps(b, 10);
        assertEquals(130, blow(b));
        steps(b, 25);
        assertEquals(100, blow(b), "until it wears off");
    }

    @Test
    void coverHelpsAgainstTheOneItIsMeantFor() {
        int[] lost = new int[4];
        for (int way = 0; way < 4; way++) {
            BattleRecord r = field(500);
            BattleRecord.StructureStat s = way < 2 ? gun(1, 25, 25, MANY, 100) : guarded(1, 25, 25, 1, 1);
            s.period = 100;
            r.structures.add(s);
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.add(soldier("guard", MANY, 100));
            r.unitStats.get(0).coverGuns = way == 1 ? 15 : 0;
            r.unitStats.get(0).coverUnits = way == 3 ? 15 : 0;
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
            steps(b, 40);
            int before = b.units.get(0).hp;
            steps(b, 10);
            lost[way] = before - b.units.get(0).hp;
        }
        assertArrayEquals(new int[] {1_000, 850, 1_000, 850}, lost);
    }

    /** What Bazookas learn about defenders on horses and in Heavy Tanks is no part of the sum of what covers them. */
    @Test
    void ridersHurtThoseLessWhoHaveLearnedAboutThem() {
        for (boolean rides : new boolean[] {false, true}) {
            BattleRecord r = field(500);
            r.structures.add(guarded(1, 25, 25, 1, 1));
            r.unitStats.add(soldier("bazooka", MANY, 1));
            r.unitStats.add(soldier("guard", MANY, 100));
            r.unitStats.get(0).coverUnits = 20;
            r.unitStats.get(0).sparedRiders = 50;
            r.unitStats.get(1).rides = rides;
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
            steps(b, 40);
            int before = b.units.get(0).hp;
            steps(b, 10);
            assertEquals(rides ? 400 : 800, before - b.units.get(0).hp);
        }
    }

    @Test
    void whatStrikesAroundItselfStrikesEverybody() {
        BattleRecord r = field(500);
        BattleRecord.StructureStat s = gun(1, 25, 25, MANY, 10);
        s.pulses = true;
        s.period = 1_000;
        s.range = 3_000;
        r.structures.add(s);
        r.unitStats.add(soldier("soldier", 1_000, 1));
        r.army.add(slot(0, 3));
        Battle b = new Battle(r);
        for (int i = 0; i < 3; i++) {
            assertTrue(give(b, Order.DEPLOY, 0, 23_300, 24_500 + 1_000 * i));
        }
        steps(b, 5);
        b.units.forEach(u -> assertEquals(990, u.hp));
    }

    @Test
    void whatGoesHomeIsNoTarget() {
        BattleRecord r = field(500);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.structures.add(gun(2, 27, 25, MANY, 1));
        r.unitStats.add(soldier("plane", 100, 0));
        r.unitStats.add(soldier("paratrooper", MANY, 5));
        r.unitStats.get(0).flies = true;
        r.unitStats.get(0).leaves = true;
        r.unitStats.get(0).cargo = 1;
        r.unitStats.get(0).cargoCount = 1;
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 18_500, 25_500));
        steps(b, 40);
        assertTrue(b.units.get(0).gone);
        int hp = b.units.get(0).hp;
        steps(b, 40);
        assertEquals(hp, b.units.get(0).hp);
        assertNull(b.units.get(0).way);
        assertTrue(b.units.get(1).hp < MANY, "whoever has got out is one");
    }
}
