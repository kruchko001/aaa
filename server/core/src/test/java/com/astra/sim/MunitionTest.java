package com.astra.sim;

import static com.astra.sim.BattleTest.field;
import static com.astra.sim.BattleTest.gun;
import static com.astra.sim.BattleTest.house;
import static com.astra.sim.BattleTest.slot;
import static com.astra.sim.FieldTest.blow;
import static com.astra.sim.FieldTest.give;
import static com.astra.sim.FieldTest.guarded;
import static com.astra.sim.FieldTest.soldier;
import static com.astra.sim.FieldTest.steps;
import static com.astra.sim.FieldTest.tactic;
import static com.astra.sim.FieldTest.trap;
import static com.astra.sim.FieldTest.way;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** What munitions add to a battle, each in a small field of its own. */
class MunitionTest {
    private static final int MANY = 1_000_000;

    /** A soldier with this munition strikes at the building with the first number, which stands in the middle and does nothing. */
    private static BattleRecord siege(Consumer<BattleRecord.ExtraStat> munition) {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", MANY, 100));
        r.unitStats.get(0).extra = new BattleRecord.ExtraStat();
        munition.accept(r.unitStats.get(0).extra);
        r.army.add(slot(0, 1));
        return r;
    }

    private static Battle begun(BattleRecord r, int x) {
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, x, 25_500));
        return b;
    }

    /** What the first soldier loses in so many steps. */
    private static int lost(Battle b, int count) {
        int before = b.units.get(0).hp;
        steps(b, count);
        return before - b.units.get(0).hp;
    }

    // ------------------------------------------------------------------ cover

    /** Who strikes him ten times for a hundred: 0 a tower, 1 an Air Defense, 2 a guard on foot, 3 one in the air. */
    private static int[] struck(Consumer<BattleRecord.ExtraStat> munition) {
        int[] lost = new int[4];
        for (int by = 0; by < 4; by++) {
            BattleRecord r = siege(munition);
            BattleRecord.StructureStat s = by < 2 ? gun(2, 27, 25, MANY, 100) : guarded(2, 27, 25, 1, 1);
            s.type = by == 0 ? "tower" : by == 1 ? "airdefense" : "bunker";
            s.period = 100;
            r.structures.add(s);
            r.unitStats.add(soldier("guard", MANY, 100));
            r.unitStats.get(1).flies = by == 3;
            Battle b = begun(r, 23_400);
            steps(b, 40);
            lost[by] = lost(b, 10);
        }
        return lost;
    }

    @Test
    void coverIsOneSumAgainstWhomItIsMeantFor() {
        assertArrayEquals(new int[] {1_000, 1_000, 1_000, 1_000}, struck(e -> { }));
        assertArrayEquals(new int[] {800, 800, 800, 800}, struck(e -> e.cover = 20));
        assertArrayEquals(new int[] {800, 1_000, 1_000, 1_000}, struck(e -> e.coverTowers = 20));
        assertArrayEquals(new int[] {1_000, 800, 1_000, 1_000}, struck(e -> e.coverAir = 20));
        assertArrayEquals(new int[] {1_000, 1_000, 800, 1_000}, struck(e -> e.coverGround = 20));
        assertArrayEquals(new int[] {1_000, 1_000, 1_000, 800}, struck(e -> e.coverPlanes = 20));
        assertArrayEquals(new int[] {1_000, 1_000, 1_000, 1_000}, struck(e -> e.coverMoving = 20), "he stands and strikes");
        assertArrayEquals(new int[] {800, 800, 800, 800}, struck(e -> e.coverStill = 20));
        assertArrayEquals(new int[] {500, 700, 700, 700}, struck(e -> {
            e.cover = 10;
            e.coverStill = 20;
            e.coverTowers = 20;
        }));
    }

    /** Since version 11 a munition against defenses helps neither against the Town Center nor against a trap, and one against Towers against no other kind of them. */
    @Test
    void coverAgainstDefensesIsForDefensesOnly() {
        String[][] shooters = {{"tower", "defence"}, {"ballistatower", "defence"}, {"snipertower", "defence"}, {"castle", "other"}, {"towncenter", "core"}, {"claymore", "trap"}};
        for (int version : new int[] {10, 11}) {
            int[] lost = new int[shooters.length];
            for (int i = 0; i < lost.length; i++) {
                boolean once = shooters[i][1].equals("trap"); // he runs into it; the others strike him ten times
                BattleRecord r = siege(e -> e.coverTowers = 20);
                r.simVersion = version;
                r.unitStats.get(0).coverGuns = 15;
                BattleRecord.StructureStat s = once ? trap(2, 15, 25, 1_500) : gun(2, 27, 25, MANY, 100);
                s.type = shooters[i][0];
                s.kind = shooters[i][1];
                s.damage = once ? 1_000 : 100;
                s.splash = once ? 2_000 : 0;
                s.period = 100;
                r.structures.add(s);
                Battle b = begun(r, once ? 10_500 : 23_400);
                steps(b, once ? 0 : 40);
                lost[i] = lost(b, once ? 60 : 10);
            }
            assertArrayEquals(version == 10 ? new int[] {650, 650, 650, 850, 850, 850} : new int[] {650, 850, 850, 850, 1_000, 1_000}, lost, "version " + version);
        }
    }

    /** Since version 11 what covers against planes and what covers against troops on the ground both help against whoever has come down by parachute. */
    @Test
    void paratroopersComeFromTheAirAndFightOnTheGround() {
        for (int version : new int[] {10, 11}) {
            for (String type : List.of("soldier", "paratrooper")) {
                BattleRecord r = siege(e -> { });
                r.simVersion = version;
                r.unitStats.get(0).type = type;
                r.structures.get(0).coverGround = 15;
                r.structures.get(0).coverPlanes = 25;
                Battle b = begun(r, 23_400);
                steps(b, 10);
                assertEquals(version == 11 && type.equals("paratrooper") ? 60 : 85, blow(b), type + " in version " + version);
            }
        }
    }

    /** What a coalition makes of a defending Commander covers since version 11 every building within his reach, before only the defenses. */
    @Test
    void aCommanderCoversWhateverStandsAroundHim() {
        for (int version : new int[] {10, 11}) {
            for (String kind : List.of("defence", "other", "core")) {
                BattleRecord r = siege(e -> { });
                r.simVersion = version;
                r.structures.get(0).kind = kind;
                BattleRecord.StructureStat post = guarded(2, 29, 25, 1, 1);
                r.structures.add(post);
                BattleRecord.UnitStat commander = soldier("commander", MANY, 0);
                commander.speed = 0;
                commander.extra = new BattleRecord.ExtraStat();
                commander.extra.standardReach = 6_000;
                commander.extra.standardCover = 20;
                r.unitStats.add(commander);
                Battle b = begun(r, 23_400);
                steps(b, 10);
                assertTrue(b.units.stream().anyMatch(u -> u.stat.type.equals("commander")), "he has come out");
                assertEquals(version == 11 || kind.equals("defence") ? 80 : 100, blow(b), kind + " in version " + version);
            }
        }
    }

    @Test
    void coverOnTheMoveEndsWhereHeStands() {
        for (int cover : new int[] {0, 25}) {
            BattleRecord r = siege(e -> e.coverMoving = cover);
            BattleRecord.StructureStat s = gun(2, 25, 30, MANY, 100);
            s.period = 100;
            s.range = 40_000;
            r.structures.add(s);
            Battle b = begun(r, 5_000);
            steps(b, 5);
            assertEquals(10 * (100 - cover), lost(b, 10));
            steps(b, 100);
            assertEquals(1_000, lost(b, 10));
        }
    }

    @Test
    void coverAgainstTrapsAndBatteries() {
        for (String type : new String[] {"claymore", "sambattery"}) {
            boolean sam = type.equals("sambattery");
            int[] left = new int[3];
            for (int way = 0; way < 3; way++) {
                int which = way;
                BattleRecord r = siege(e -> {
                    e.coverTraps = which == 1 ? 30 : 0;
                    e.coverSam = which == 2 ? 30 : 0;
                });
                r.unitStats.get(0).flies = sam;
                BattleRecord.StructureStat mine = trap(2, 15, 25, 1_500);
                mine.type = type;
                mine.damage = 1_000;
                mine.splash = 2_000;
                mine.aims = sam ? "air" : "ground";
                r.structures.add(mine);
                Battle b = begun(r, 10_500);
                left[way] = lost(b, 60);
            }
            assertArrayEquals(new int[] {1_000, 700, sam ? 700 : 1_000}, left, type);
        }
    }

    @Test
    void aBuildingIsCoveredTooAndMendsItself() {
        for (boolean plane : new boolean[] {false, true}) {
            BattleRecord r = siege(e -> { });
            r.unitStats.get(0).flies = plane;
            BattleRecord.StructureStat s = r.structures.get(0);
            Battle b = begun(r, 23_400);
            steps(b, 10);
            assertEquals(100, blow(b));
            s.cover = 10;
            assertEquals(90, blow(b));
            s.coverGround = 15;
            assertEquals(plane ? 90 : 75, blow(b));
            s.coverPlanes = 25;
            assertEquals(plane ? 65 : 75, blow(b));
        }
        BattleRecord r = siege(e -> { });
        r.mendTicks = 8;
        r.structures.get(0).hp = 9_999;
        r.structures.get(0).mends = 13; // ten-thousandths
        r.unitStats.get(0).period = 1_000_000; // one blow only
        r.unitStats.get(0).damage = 5_000;
        Battle b = begun(r, 23_400);
        steps(b, 8 * 80 + 1);
        int before = b.structures.get(0).hp;
        steps(b, 8 * 100);
        assertEquals(9_999 * 13 * 100 / 10_000, b.structures.get(0).hp - before, 1, "nothing is lost to rounding");
    }

    // ------------------------------------------------------------------ hitpoints that come back

    @Test
    void whoStandsStillIsMendedAndWhoWalksIsNot() {
        BattleRecord r = siege(e -> e.mends = 100);
        r.mendTicks = 10;
        BattleRecord.StructureStat s = gun(2, 5, 27, 100, 200_000);
        s.period = 1_000_000;
        r.structures.add(s);
        r.tactics.add(tactic("damage", 100, 400, 1));
        Battle b = begun(r, 5_000);
        steps(b, 5);
        assertTrue(give(b, Order.INVOKE, 0, 5_500, 27_500)); // it has fired once, and is gone
        steps(b, 2);
        assertEquals(800_000, b.units.get(0).hp);
        steps(b, 40);
        assertEquals(800_000, b.units.get(0).hp, "on his way");
        while (b.units.get(0).moves) {
            steps(b, 1);
        }
        assertEquals(-50_000, lost(b, 50));
        steps(b, 500);
        assertEquals(MANY, b.units.get(0).hp, "and no more than there were");
    }

    @Test
    void theSecondBreathComesOnce() {
        BattleRecord r = siege(e -> e.breath = 30);
        r.unitStats.get(0).hp = 1_000;
        r.structures.add(gun(2, 27, 25, MANY, 100));
        r.structures.get(1).period = 100;
        Battle b = begun(r, 23_400);
        while (b.units.get(0).hp > 500) {
            steps(b, 1);
        }
        assertEquals(500, b.units.get(0).hp);
        assertEquals(-200, lost(b, 1), "400 are less than half: 300 come back");
        steps(b, 6);
        assertEquals(100, b.units.get(0).hp);
        steps(b, 1);
        assertFalse(b.units.get(0).alive(), "and never again");
    }

    @Test
    void whateverHealsHimHealsMore() {
        for (int more : new int[] {0, 50}) {
            BattleRecord r = siege(e -> e.heal = more);
            r.structures.add(gun(2, 27, 25, MANY, 10_000));
            r.structures.get(1).period = 100_000;
            r.tactics.add(tactic("heal", 1_000, 3_000, 1));
            Battle b = begun(r, 23_400);
            steps(b, 10);
            assertEquals(MANY - 10_000, b.units.get(0).hp);
            assertTrue(give(b, Order.INVOKE, 0, 23_400, 25_500));
            steps(b, 3);
            assertEquals(MANY - 10_000 + 10 * (100 + more), b.units.get(0).hp);
        }
    }

    // ------------------------------------------------------------------ the first moments

    @Test
    void nobodyTakesAimAtHimInHisFirstMoments() {
        BattleRecord r = siege(e -> e.unseen = 30);
        r.structures.add(gun(2, 27, 25, MANY, 100));
        r.structures.get(1).period = 100;
        Battle b = begun(r, 23_400);
        assertEquals(0, lost(b, 30));
        assertTrue(lost(b, 10) >= 800);
    }

    @Test
    void heRunsAtFirstAndIsSlowerWhereSomebodyHasHitHim() {
        BattleRecord r = siege(e -> {
            e.dash = 40;
            e.dashFor = 20;
        });
        Battle b = begun(r, 5_000);
        steps(b, 3);
        assertEquals(350 * 10, way(b, 0, 10), 150);
        steps(b, 10);
        assertEquals(250 * 10, way(b, 0, 10), 60);

        // somebody in the house shoots at him from afar, and whoever is hit walks slower for a while
        r = siege(e -> { });
        r.structures.add(guarded(2, 30, 25, 1, 1));
        r.structures.get(1).guards.get(0).reach = 40_000;
        r.unitStats.add(soldier("guard", MANY, 1));
        r.unitStats.get(1).range = 30_000;
        r.unitStats.get(1).period = 1_000_000;
        r.unitStats.get(1).extra = new BattleRecord.ExtraStat();
        r.unitStats.get(1).extra.slows = 40;
        r.unitStats.get(1).extra.slowsFor = 15;
        r.unitStats.get(0).prefer = "defence"; // he does not turn round
        b = begun(r, 5_000);
        while (b.units.get(0).hp == MANY) {
            steps(b, 1);
        }
        assertEquals(150 * 14, way(b, 0, 14), 60);
        steps(b, 2);
        assertEquals(250 * 10, way(b, 0, 10), 60, "it wears off");
    }

    // ------------------------------------------------------------------ harder blows

    @Test
    void furyGrowsUntilItIsFull() {
        BattleRecord r = siege(e -> e.fury = 55); // tenths of a percent
        r.furyTicks = 20;
        r.unitStats.get(0).damage = 1_000;
        Battle b = begun(r, 23_400);
        steps(b, 10);
        assertEquals(1_000, blow(b));
        steps(b, 20);
        assertEquals(1_050, blow(b));
        steps(b, 20);
        assertEquals(1_110, blow(b));
        steps(b, 400);
        assertEquals(1_400, blow(b));
    }

    @Test
    void someBlowsCountForMore() {
        // from afar, and from close by
        for (int range : new int[] {3_400, 1_000}) {
            boolean far = range > 3_000;
            BattleRecord r = siege(e -> {
                e.farDamage = 25;
                e.farRate = 50;
            });
            r.unitStats.get(0).range = range;
            r.unitStats.get(0).period = 400;
            Battle b = begun(r, 10_000);
            steps(b, 100);
            int before = b.structures.get(0).hp;
            steps(b, 100);
            assertEquals(far ? 50 * 125 : 25 * 100, before - b.structures.get(0).hp, "range " + range);
        }
        // against defenses
        for (String kind : new String[] {"defence", "other"}) {
            BattleRecord r = siege(e -> e.breach = 35);
            r.structures.get(0).kind = kind;
            Battle b = begun(r, 23_400);
            steps(b, 10);
            assertEquals(kind.equals("defence") ? 135 : 100, blow(b));
        }
        // against whoever is on the ground
        for (boolean plane : new boolean[] {false, true}) {
            BattleRecord r = siege(e -> e.hunts = 45);
            r.structures.add(guarded(2, 27, 25, 1, 1));
            r.unitStats.add(soldier("guard", MANY, 1));
            r.unitStats.get(1).flies = plane;
            Battle b = begun(r, 23_400);
            steps(b, 40);
            int before = b.units.get(1).hp;
            steps(b, 10);
            assertEquals(plane ? 1_000 : 1_450, before - b.units.get(1).hp);
        }
    }

    @Test
    void aGunStrikesHarderAndMoreOftenAtWhoeverIsFarAway() {
        for (int x : new int[] {21_000, 23_400}) {
            BattleRecord r = field(500);
            BattleRecord.StructureStat s = gun(1, 25, 25, MANY, 100);
            s.period = 200;
            s.farDamage = 50;
            s.farPeriod = 100;
            r.structures.add(s);
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).range = 6_000;
            r.army.add(slot(0, 1));
            Battle b = begun(r, x);
            steps(b, 10);
            assertEquals(x < 22_500 ? 10 * 150 : 5 * 100, lost(b, 10), "from " + x);
        }
    }

    @Test
    void partOfABlowHitsWhoeverIsCloseBy() {
        BattleRecord r = siege(e -> {
            e.burst = 30;
            e.burstReach = 1_200;
        });
        r.structures.add(house(2, "other", 25, 26, 1, MANY));
        r.structures.add(house(3, "other", 25, 29, 1, MANY));
        r.structures.add(trap(4, 24, 27, 100));
        Battle b = begun(r, 23_400);
        steps(b, 10);
        int beside = b.structures.get(1).hp;
        assertEquals(100, blow(b));
        assertEquals(30, beside - b.structures.get(1).hp);
        assertEquals(MANY, b.structures.get(2).hp, "too far away");
        assertEquals(100, b.structures.get(3).hp, "nobody can hit a trap");
    }

    @Test
    void whoeverARallyHasCalledStrikesHarderAndFarther() {
        BattleRecord r = siege(e -> {
            e.ralliedDamage = 20;
            e.ralliedReach = 50;
        });
        r.rallyPause = 100;
        r.unitStats.get(0).range = 2_000;
        Battle b = begun(r, 10_000);
        steps(b, 5);
        assertTrue(give(b, Order.RALLY, 0, 25_500, 25_500));
        steps(b, 100);
        int near = b.units.get(0).x;
        assertEquals(120, blow(b));
        r = siege(e -> { });
        r.unitStats.get(0).range = 2_000;
        b = begun(r, 10_000);
        steps(b, 105);
        assertEquals(1_000, b.units.get(0).x - near, 260, "half as far again");
        assertEquals(100, blow(b));
    }

    /** From the research: a perk lets Generals strike faster during a rally. */
    @Test
    void whoeverARallyHasCalledStrikesMoreOften() {
        for (boolean called : new boolean[] {true, false}) {
            BattleRecord r = siege(e -> e.ralliedRate = 50);
            r.rallyPause = 100;
            r.rallyFor = 100;
            r.rallyStays = 200;
            r.unitStats.get(0).period = 400;
            Battle b = begun(r, 20_000);
            steps(b, 5);
            if (called) { // to a free place in front of the building
                assertTrue(give(b, Order.RALLY, 0, 24_000, 25_500));
            }
            steps(b, 100);
            int before = b.structures.get(0).hp;
            steps(b, 100);
            assertEquals(called ? 50 * 100 : 25 * 100, before - b.structures.get(0).hp);
            steps(b, 300);
            before = b.structures.get(0).hp;
            steps(b, 100);
            assertEquals(25 * 100, before - b.structures.get(0).hp, "the rally is over");
        }
    }

    @Test
    void anAssaultRallyMakesHimEvenFaster() {
        for (int more : new int[] {0, 50}) {
            BattleRecord r = siege(e -> e.assault = more);
            BattleRecord.TacticSlot rush = tactic("rush", 40, 60_000, 1);
            rush.lasts = 100;
            r.tactics.add(rush);
            Battle b = begun(r, 5_000);
            assertTrue(give(b, Order.INVOKE, 0, 20_000, 25_500));
            steps(b, 5);
            assertEquals(more == 0 ? 3_500 : 4_750, way(b, 0, 10), 240);
        }
    }

    // ------------------------------------------------------------------ whoever comes along

    @Test
    void whoeverGetsOutIsProtectedAndMoreComeAlong() {
        BattleRecord r = field(1_000);
        r.structures.add(house(1, "other", 40, 25, 1, MANY));
        r.structures.add(gun(2, 40, 27, MANY, 100));
        r.structures.get(1).period = 100;
        r.unitStats.add(soldier("carrier", MANY, 0));
        r.unitStats.add(soldier("passenger", MANY, 5));
        r.unitStats.add(soldier("gunner", MANY, 7));
        r.unitStats.get(0).cargo = 1;
        r.unitStats.get(0).cargoCount = 4;
        r.unitStats.get(0).leaves = true; // nothing else is in the way
        r.unitStats.get(0).flies = true;
        r.unitStats.get(0).extra = new BattleRecord.ExtraStat();
        r.unitStats.get(0).extra.escort = 2;
        r.unitStats.get(0).extra.escortCount = 2;
        for (int i = 1; i < 3; i++) {
            r.unitStats.get(i).extra = new BattleRecord.ExtraStat();
            r.unitStats.get(i).extra.safe = 30;
        }
        r.army.add(slot(0, 1));
        Battle b = begun(r, 30_000);
        while (b.units.size() == 1) {
            steps(b, 1);
        }
        assertEquals(7, b.units.size());
        assertEquals(2, b.units.stream().filter(u -> u.stat.type.equals("gunner")).count());
        int before = b.units.stream().skip(1).mapToInt(u -> u.hp).sum();
        steps(b, 20);
        int early = before - b.units.stream().skip(1).mapToInt(u -> u.hp).sum();
        steps(b, 20);
        before = b.units.stream().skip(1).mapToInt(u -> u.hp).sum();
        steps(b, 20);
        int late = before - b.units.stream().skip(1).mapToInt(u -> u.hp).sum();
        assertEquals(20 * 100, late, 100);
        assertEquals(20 * 25, early, 25, "three quarters less");
    }

    /** A plane that is shot down over a house: its crew comes out in front of the door. */
    @Test
    void thePilotGetsOutBesideTheHouse() {
        BattleRecord r = field(1_000);
        r.structures.add(house(1, "other", 24, 24, 4, MANY));
        BattleRecord.StructureStat s = gun(2, 26, 30, MANY, 100);
        s.period = 100;
        s.aims = "air";
        r.structures.add(s);
        r.unitStats.add(soldier("plane", 1_500, 1));
        r.unitStats.get(0).flies = true;
        r.unitStats.get(0).range = 100;
        r.unitStats.get(0).cargo = 1;
        r.unitStats.get(0).cargoCount = 2;
        r.unitStats.get(0).stays = true;
        r.unitStats.add(soldier("paratrooper", 100, 5));
        r.army.add(slot(0, 1));
        Battle b = begun(r, 18_000);
        while (b.units.get(0).alive()) {
            steps(b, 1);
        }
        assertEquals(3, b.units.size());
        for (Battle.Unit u : b.units.subList(1, 3)) {
            assertTrue(u.alive());
            assertTrue(u.x < 24_300 || u.x > 27_700 || u.y < 24_300 || u.y > 27_700, "on the roof: " + u.x + "," + u.y);
        }
        steps(b, 40);
        assertTrue(b.structures.get(0).hp < MANY - 40, "and goes on fighting");
        assertArrayEquals(new int[] {0}, b.result().returning);
    }
}
