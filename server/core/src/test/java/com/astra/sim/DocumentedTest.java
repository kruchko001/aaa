package com.astra.sim;

import static com.astra.sim.BattleTest.field;
import static com.astra.sim.BattleTest.gun;
import static com.astra.sim.BattleTest.house;
import static com.astra.sim.BattleTest.slot;
import static com.astra.sim.FieldTest.give;
import static com.astra.sim.FieldTest.guarded;
import static com.astra.sim.FieldTest.soldier;
import static com.astra.sim.FieldTest.steps;
import static com.astra.sim.FieldTest.tactic;
import static com.astra.sim.FieldTest.trap;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What the documentation of the research says about battles, one rule after the other: since version 9. */
class DocumentedTest {
    private static final int MANY = 1_000_000;

    /** Somebody who stays where he is. */
    private static BattleRecord.UnitStat post(String type, int hp, int damage) {
        BattleRecord.UnitStat s = soldier(type, hp, damage);
        s.speed = 0;
        return s;
    }

    private static long guards(Battle b) {
        return b.units.stream().filter(u -> u.side == Battle.GUARD && u.alive()).count();
    }

    // ------------------------------------------------------------------ who comes out

    @Test
    void aGarrisonSendsWaveAfterWaveButOnlySoManyAtTheSameTime() {
        BattleRecord r = field(1_000);
        BattleRecord.StructureStat s = guarded(1, 25, 25, 1, 6);
        s.endless = 1;
        s.guardRange = 6_000;
        s.guardFirst = 1_000;
        s.guardPeriod = 2_000;
        s.guardWave = 4;
        s.guardMost = 6;
        r.structures.add(s);
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.add(post("guard", 100, 0));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        steps(b, 10);
        assertEquals(0, guards(b), "they arm themselves first");
        for (int i = 1; i <= 4; i++) {
            steps(b, 1);
            assertEquals(i, guards(b), "one after the other");
        }
        steps(b, 20);
        assertEquals(4, guards(b));
        steps(b, 60);
        assertEquals(6, guards(b), "no more than six");
        b.units.stream().filter(u -> u.side == Battle.GUARD).forEach(u -> u.hp = 0);
        steps(b, 2);
        assertEquals(2, guards(b), "the other two of the second wave have waited for room");
        steps(b, 20);
        assertEquals(2, guards(b));
        steps(b, 4);
        assertEquals(6, guards(b), "and it never runs out");

        s.guardFirstMore = 1; // in a World War an alliance may add one to the first wave
        Battle more = new Battle(r);
        assertTrue(give(more, Order.DEPLOY, 0, 22_500, 25_500));
        steps(more, 15);
        assertEquals(5, guards(more));
        steps(more, 60);
        assertEquals(6, guards(more), "but no more at once than before");
        more.units.stream().filter(u -> u.side == Battle.GUARD).forEach(u -> u.hp = 0);
        steps(more, 10);
        assertEquals(3, guards(more), "the waves after it are as ever: four, and one of them was there");
    }

    @Test
    void coalitionsComeFromTheEdgeOnceSomebodyStandsOnTheGround() {
        BattleRecord r = field(1_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.add(post("urumi", 100, 0));
        r.army.add(slot(0, 1));
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = 1;
        g.count = 5;
        r.rescuers.add(g);
        Battle b = new Battle(r);
        steps(b, 20);
        assertEquals(0, guards(b));
        assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
        steps(b, 7);
        assertTrue(guards(b) >= 2 && guards(b) < 5, "one after the other");
        steps(b, 20);
        assertEquals(5, guards(b));
        int edge = r.gridSize * Grid.TILE - 1;
        assertTrue(b.units.stream().filter(u -> u.side == Battle.GUARD).allMatch(u -> u.x == 0 || u.y == 0 || u.x == edge || u.y == edge));
    }

    // ------------------------------------------------------------------ orders

    @Test
    void nobodyLandsBesideABuildingNotEvenWhereOneHasFallen() {
        BattleRecord r = field(1_000);
        r.deployGap = 2_000;
        r.structures.add(house(1, "other", 25, 25, 1, 100));
        r.structures.add(house(2, "other", 45, 45, 1, 100));
        r.unitStats.add(post("soldier", 100, 0));
        r.army.add(slot(0, 9));
        r.tactics.add(tactic("damage", 100, 400, 1));
        Battle b = new Battle(r);
        assertFalse(b.canDeployAt(24_500, 25_500));
        assertTrue(b.canDeployAt(22_500, 25_500));
        assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
        steps(b, 2);
        assertFalse(b.structures.get(0).alive());
        assertFalse(b.canDeployAt(25_500, 25_500));
        assertTrue(give(b, Order.DEPLOY, 0, 23_300, 25_500), "a little too near: it goes to the nearest free place");
        assertTrue(b.units.get(0).x < 23_300);
    }

    // ------------------------------------------------------------------ guns

    @Test
    void aSiloWarnsThenWakesAndNeverSleepsAgain() {
        BattleRecord r = field(2_000);
        BattleRecord.StructureStat s = gun(1, 25, 25, MANY, 1);
        s.threat = 135;
        s.warns = 25;
        s.splash = 2_000;
        s.period = 1_000;
        s.range = 65_000;
        r.structures.add(s);
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.get(0).danger = 10;
        r.army.add(slot(0, 20));
        Battle b = new Battle(r);
        b.watched = true;
        int warned = 0;
        for (int sent = 1; sent <= 14; sent++) {
            assertTrue(give(b, Order.DEPLOY, 0, 5_000, 20_000 + 500 * sent));
            for (int i = 0; i < 12; i++) {
                steps(b, 1);
                warned += (int) b.events.stream().filter(e -> e.kind == BattleEventKind.PULSE && e.type.equals("warning")).count();
            }
            assertEquals(sent < 11 ? 0 : 1, warned, "after " + sent);
            assertEquals(sent == 14, b.units.stream().anyMatch(u -> u.hp < MANY), "after " + sent);
        }
    }

    @Test
    void aCatapultHurtsLessTheFartherAwayAndASiloEverybodyAlike() {
        for (boolean silo : new boolean[] {false, true}) {
            BattleRecord r = field(500);
            BattleRecord.StructureStat s = gun(1, 25, 25, MANY, 100);
            s.splash = 2_000;
            s.period = 100_000;
            s.threat = silo ? 1 : 0;
            r.structures.add(s);
            r.unitStats.add(post("soldier", 1_000, 0));
            r.unitStats.get(0).danger = 1;
            r.army.add(slot(0, 3));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
            assertTrue(give(b, Order.DEPLOY, 0, 19_500, 25_500));
            assertTrue(give(b, Order.DEPLOY, 0, 18_000, 25_500));
            steps(b, 10);
            assertEquals(silo ? List.of(900, 900) : List.of(900, 950), b.units.stream().limit(2).map(u -> u.hp).toList());
        }
    }

    @Test
    void aSniperAimsAtTheFarthestAndSomeNeverSeeWhoSneaks() {
        BattleRecord r = field(500);
        BattleRecord.StructureStat s = gun(1, 25, 25, MANY, 1);
        s.period = 100;
        s.farthest = true;
        s.blind = true;
        r.structures.add(s);
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.add(post("commando", MANY, 0));
        r.unitStats.get(1).sneaks = true;
        r.army.add(slot(0, 2));
        r.army.add(slot(1, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
        assertTrue(give(b, Order.DEPLOY, 1, 19_500, 25_500));
        steps(b, 20);
        assertEquals(MANY, b.units.get(0).hp);
        assertTrue(b.units.get(1).hp < MANY - 10);
        assertEquals(MANY, b.units.get(2).hp);
    }

    // ------------------------------------------------------------------ traps

    @Test
    void aClaymoreOnlyStrikesTowardsWhoeverHasSetItOff() {
        BattleRecord r = field(500);
        BattleRecord.StructureStat t = trap(1, 25, 25, 1_600);
        t.damage = 100;
        t.splash = 5_000;
        t.cone = true;
        r.structures.add(t);
        r.structures.add(house(2, "other", 45, 45, 1, MANY));
        r.unitStats.add(post("soldier", 1_000, 0));
        r.army.add(slot(0, 3));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500)); // behind the first one
        assertTrue(give(b, Order.DEPLOY, 0, 28_500, 25_500)); // on the other side
        assertTrue(give(b, Order.DEPLOY, 0, 24_000, 25_500));
        steps(b, 5);
        assertTrue(b.structures.get(0).sprung);
        assertTrue(b.units.get(2).hp < 1_000 && b.units.get(0).hp < 1_000);
        assertEquals(1_000, b.units.get(1).hp);
    }

    @Test
    void whoeverStandsOnCaltropsStrikesLessHard() {
        BattleRecord r = field(500);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        BattleRecord.StructureStat t = trap(2, 24, 25, 1_600);
        t.slow = 30;
        t.slowFor = 100;
        t.splash = 3_000;
        t.dulls = 25;
        r.structures.add(t);
        r.unitStats.add(soldier("soldier", 1_000, 100));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        steps(b, 20);
        assertEquals(75, FieldTest.blow(b));
        steps(b, 100);
        assertEquals(100, FieldTest.blow(b), "worn off");
    }

    // ------------------------------------------------------------------ troops

    @Test
    void whoeverIsStruckTurnsRoundUnlessNothingCanMakeHim() {
        for (boolean stolid : new boolean[] {false, true}) {
            BattleRecord r = field(500);
            r.structures.add(guarded(1, 25, 25, 1, 1));
            r.structures.get(0).guards.get(0).first = 1_500;
            r.unitStats.add(soldier("soldier", MANY, 10));
            r.unitStats.get(0).prefer = "building";
            r.unitStats.get(0).stolid = stolid;
            r.unitStats.add(soldier("guard", MANY, 1));
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
            steps(b, 60);
            assertTrue(b.structures.get(0).hp < MANY);
            assertTrue(b.units.get(0).hp < MANY);
            assertEquals(stolid, b.units.get(1).hp == MANY);
        }
    }

    @Test
    void mortarShellsDoLessFartherAwayAndHalfToWhoeverWasNotMeant() {
        BattleRecord r = field(500);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.structures.add(house(2, "other", 25, 26, 1, MANY));
        BattleRecord.UnitStat mortar = post("mortar", 100, 1_000);
        mortar.range = 5_000;
        mortar.splash = 2_000;
        mortar.period = 100_000;
        mortar.lobs = true;
        mortar.bombards = true;
        r.unitStats.add(mortar);
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 21_000, 25_000));
        steps(b, 5);
        assertEquals(MANY - 1_000, b.structures.get(0).hp);
        int other = MANY - b.structures.get(1).hp;
        assertTrue(other > 150 && other < 350, "the other one lost " + other);
    }

    /** Up to version 8 a circle of healing helped the other side. */
    @Test
    void whoeverHealsInACircleHealsHisOwnSide() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.add(post("guard", MANY, 0));
        BattleRecord.UnitStat wagon = post("supplywagon", 100, 50);
        wagon.heals = true;
        wagon.range = 8_000;
        wagon.splash = 8_000;
        r.unitStats.add(wagon);
        r.army.add(slot(0, 2));
        r.army.add(slot(2, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 26_500));
        steps(b, 5);
        assertEquals(1, guards(b));
        b.units.forEach(u -> u.hp -= 1_000);
        assertTrue(give(b, Order.DEPLOY, 1, 21_500, 25_500));
        steps(b, 5);
        assertTrue(b.units.get(0).hp > MANY - 1_000 && b.units.get(1).hp > MANY - 1_000);
        assertEquals(MANY - 1_000, b.units.stream().filter(u -> u.side == Battle.GUARD).findFirst().orElseThrow().hp);
    }

    /** The charge goes off although the one who has left it is dead; for defenders there is a pistol. */
    @Test
    void aCommandoHasAPistolForDefenders() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        r.structures.get(0).guards.get(0).first = 1_000;
        BattleRecord.UnitStat commando = soldier("commando", MANY, 10);
        commando.gunRange = 3_000;
        commando.gunPeriod = 200;
        commando.flight = 15;
        commando.period = 2_300;
        r.unitStats.add(commando);
        r.unitStats.add(post("guard", MANY, 0));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        steps(b, 10);
        assertEquals(MANY, b.structures.get(0).hp, "the fuse burns");
        steps(b, 80);
        assertTrue(b.structures.get(0).hp < MANY);
        assertTrue(b.units.get(1).hp < MANY - 100, "many shots: " + b.units.get(1).hp);
    }

    @Test
    void aBomberDropsFiveBombsInOneRunAndAFighterComesTwice() {
        for (boolean bomber : new boolean[] {true, false}) {
            BattleRecord r = field(1_000);
            r.structures.add(house(1, "other", 24, 24, 3, MANY));
            BattleRecord.UnitStat plane = soldier("plane", 100, 10);
            plane.flies = true;
            plane.plane = true;
            plane.speed = bomber ? 442 : 780;
            plane.period = 200;
            plane.range = bomber ? 500 : 4_000;
            plane.splash = bomber ? 3_000 : 0;
            plane.bombs = bomber ? 5 : 0;
            plane.runs = bomber ? 1 : 2;
            plane.strafe = bomber ? 0 : 5_000;
            r.unitStats.add(plane);
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            b.watched = true;
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_500));
            int blows = 0;
            while (!b.units.get(0).gone) {
                steps(b, 1);
                blows += (int) b.events.stream().filter(e -> e.kind == BattleEventKind.STRIKE).count();
            }
            assertEquals(bomber ? 5 : 2, blows);
            assertTrue(b.structures.get(0).hp < MANY);
        }
    }

    // ------------------------------------------------------------------ tactics

    @Test
    void aBarrageStingsDefendersAndADemolitionTakesItsTime() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.add(post("guard", 1_000, 0));
        r.army.add(slot(0, 1));
        BattleRecord.TacticSlot barrage = tactic("damage", 100, 3_000, 1);
        barrage.stings = 5;
        barrage.stingFor = 7;
        BattleRecord.TacticSlot charge = tactic("damage", 1_000, 1_000, 1);
        charge.later = 16;
        r.tactics.addAll(List.of(barrage, charge));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        steps(b, 5);
        assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
        steps(b, 12);
        assertEquals(1_000 - 7 * 5, b.units.get(1).hp);
        assertEquals(MANY - 100, b.structures.get(0).hp);
        assertTrue(give(b, Order.INVOKE, 1, 25_500, 25_500));
        steps(b, 14);
        assertEquals(MANY - 100, b.structures.get(0).hp);
        steps(b, 6);
        assertEquals(MANY - 1_100, b.structures.get(0).hp);
    }

    @Test
    void decoysDrawDefenders() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        r.unitStats.add(post("soldier", MANY, 0));
        r.unitStats.add(soldier("guard", MANY, 1));
        r.unitStats.add(post("decoy", MANY, 0));
        r.army.add(slot(0, 1));
        BattleRecord.TacticSlot decoys = tactic("troops", 1, 0, 1);
        decoys.stat = 2;
        decoys.draws = 7_000;
        r.tactics.add(decoys);
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        steps(b, 40);
        int before = b.units.get(0).hp;
        assertTrue(before < MANY);
        assertTrue(give(b, Order.INVOKE, 0, 22_500, 28_500));
        steps(b, 40);
        assertTrue(b.units.stream().filter(u -> u.stat.type.equals("decoy")).allMatch(u -> u.hp < MANY));
        assertTrue(before - b.units.get(0).hp < 15);
    }

    // ------------------------------------------------------------------ the end

    @Test
    void aBattleIsNotOverWhileADefenderStands() {
        BattleRecord r = field(500);
        BattleRecord.StructureStat s = guarded(1, 25, 25, 1, 1);
        s.hp = 50;
        r.structures.add(s);
        r.unitStats.add(soldier("soldier", MANY, 10));
        r.unitStats.get(0).prefer = "building";
        r.unitStats.get(0).stolid = true;
        r.unitStats.add(soldier("guard", 200, 1));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
        List<String> seen = new ArrayList<>();
        while (!b.ended()) {
            b.step();
            boolean stands = b.structures.get(0).alive();
            if (!stands && guards(b) > 0 && seen.isEmpty()) {
                seen.add("the last defender");
            }
        }
        assertEquals(List.of("the last defender"), seen);
        assertEquals(0, guards(b));
        assertEquals(100, b.result().percent);
    }
}
