package com.astra.sim;

import static com.astra.sim.BattleTest.CONTENT;
import static com.astra.sim.BattleTest.RECORDS;
import static com.astra.sim.BattleTest.RULES;
import static com.astra.sim.BattleTest.field;
import static com.astra.sim.BattleTest.gun;
import static com.astra.sim.BattleTest.house;
import static com.astra.sim.BattleTest.slot;
import static com.astra.sim.FieldTest.above;
import static com.astra.sim.FieldTest.blow;
import static com.astra.sim.FieldTest.directive;
import static com.astra.sim.FieldTest.give;
import static com.astra.sim.FieldTest.guarded;
import static com.astra.sim.FieldTest.soldier;
import static com.astra.sim.FieldTest.steps;
import static com.astra.sim.FieldTest.tactic;
import static com.astra.sim.FieldTest.way;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.rules.Barbarians;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRulesTest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Whoever is there takes part in the battle: since version 11. Every rule is held against the version before. */
class TakingPartTest {
    private static final int MANY = 1_000_000;
    private static final int NOW = BattleRecord.TAKING_PART;
    private static final int BEFORE = NOW - 1;

    /** A town, drawn from its north-western corner on: H is the house with eight guards, # any other, W a wall and G a gate. Somebody who does nothing waits for the guards. */
    private static BattleRecord town(int version, int x, int y, String... rows) {
        BattleRecord r = field(2_000);
        r.simVersion = version;
        r.unitStats.add(soldier("soldier", MANY, 0));
        r.unitStats.get(0).speed = 0;
        r.unitStats.add(soldier("guard", MANY, 1));
        r.army.add(slot(0, 3));
        for (int j = 0; j < rows.length; j++) {
            for (int i = 0; i < rows[j].length(); i++) {
                char what = rows[j].charAt(i);
                int id = r.structures.size() + 1;
                if (what == 'H') {
                    r.structures.add(guarded(id, x + i, y + j, 1, 8));
                } else if (what != '.') {
                    BattleRecord.StructureStat s = house(id, what == '#' ? "other" : "wall", x + i, y + j, 1, MANY);
                    s.opens = what == 'G';
                    r.structures.add(s);
                }
            }
        }
        return r;
    }

    /** Where the guards have come out, as x and y of their tiles. */
    private static List<List<Integer>> doors(Battle b, int count) {
        List<List<Integer>> all = new ArrayList<>();
        int seen = b.units.size();
        for (int i = 0; i < count; i++) {
            steps(b, 1);
            for (; seen < b.units.size(); seen++) {
                all.add(List.of(b.units.get(seen).x / 1_000, b.units.get(seen).y / 1_000));
            }
        }
        return all;
    }

    /** How deep whoever walks is inside a building that still stands, in thousandths of a tile. */
    private static int deep(Battle b, Battle.Unit u) {
        int deep = 0;
        for (Battle.Structure s : b.structures) {
            int x = Math.min(u.x - s.stat.x * 1_000, (s.stat.x + s.stat.size) * 1_000 - u.x);
            int y = Math.min(u.y - s.stat.y * 1_000, (s.stat.y + s.stat.size) * 1_000 - u.y);
            boolean within = s.alive() && Math.min(x, y) > 0 && !s.stat.kind.equals("wall") && !s.stat.kind.equals("trap");
            boolean court = within && (s.stat.court >> ((u.y / 1_000 - s.stat.y) * s.stat.size + u.x / 1_000 - s.stat.x) & 1) != 0;
            deep = within && !court ? Math.max(deep, Math.min(x, y)) : deep;
        }
        return deep;
    }

    // ------------------------------------------------------------------ guards

    @Test
    void guardsOfAHouseThatIsBuiltInGetOut() {
        String[] full = {"###", "#H#", "###"};
        String[] yard = {"#####", "#...#", "#.H.#", "#...#", "#####"};
        for (String[] rows : List.of(full, yard)) {
            for (int version : new int[] {BEFORE, NOW}) {
                BattleRecord r = town(version, 25 - rows.length / 2, 25 - rows.length / 2, rows);
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 25_500, 30_500));
                List<List<Integer>> doors = doors(b, 200);
                assertEquals(8, doors.size());
                int away = doors.stream().mapToInt(d -> Math.max(Math.abs(d.get(0) - 25), Math.abs(d.get(1) - 25))).max().orElseThrow();
                assertEquals(rows == full ? 0 : 1, away, "tiles from the house");
                assertEquals(version == NOW, b.units.get(0).hp < MANY, "they reach him over the houses");
            }
        }
    }

    @Test
    void whoeverComesOutBesideWallsGetsOutOverTheHouseButNeverThroughClosedOnes() {
        for (int version : new int[] {BEFORE, NOW}) {
            Battle b = new Battle(town(version, 23, 23, "WW..", "W.W.", "W.H.", "W.W.", "WW.."));
            assertTrue(give(b, Order.DEPLOY, 0, 30_500, 25_500));
            assertTrue(doors(b, 40).stream().anyMatch(d -> d.get(0) == 24), "some of them in the yard behind the walls");
            steps(b, 100);
            assertEquals(version == NOW, b.units.stream().noneMatch(u -> u.x < 25_000));
            for (String[] rows : new String[][] {{"WWWWW", "W...W", "W.H.W", "W...W", "WWWWW"}, {"WWW", "WHW", "WWW"}}) {
                Battle shut = new Battle(town(version, 25 - rows.length / 2, 25 - rows.length / 2, rows));
                assertTrue(give(shut, Order.DEPLOY, 0, 30_500, 25_500));
                assertTrue(doors(shut, 200).stream().allMatch(d -> Math.abs(d.get(0) - 25) <= 1 && Math.abs(d.get(1) - 25) <= 1), "sooner or later the wall falls");
                assertEquals(MANY, shut.units.get(0).hp);
            }
        }
    }

    @Test
    void guardsGoForWhomTheyCanReach() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (boolean walls : new boolean[] {true, false}) {
                String side = walls ? "WWW" : "###";
                Battle b = new Battle(town(version, 25, 24, "....." + side, "H...." + side.charAt(0) + "." + side.charAt(0), "....." + side));
                assertTrue(give(b, Order.DEPLOY, 0, 20_500, 34_500));
                assertTrue(give(b, Order.DEPLOY, 0, 35_500, 20_500));
                b.units.get(1).x = 31_500; // the nearest one, but behind walls, or between houses, which one can walk over since version 11
                b.units.get(1).y = 25_500;
                steps(b, 200);
                assertEquals(version == NOW && !walls, b.units.get(1).hp < MANY);
                assertEquals(version == NOW && walls, b.units.get(0).hp < MANY);
            }
        }
    }

    /** Four guards ten steps after somebody has come near, and four more every fifty steps, but never more than six at the same time. */
    private static Battle garrison(int version) {
        BattleRecord r = field(2_000);
        r.simVersion = version;
        BattleRecord.StructureStat s = guarded(1, 25, 25, 1, 6);
        s.endless = 1;
        s.guardRange = 6_000;
        s.guardFirst = 1_000;
        s.guardPeriod = 5_000;
        s.guardWave = 4;
        s.guardMost = 6;
        r.structures.add(s);
        r.unitStats.add(soldier("soldier", MANY, 0));
        r.unitStats.add(soldier("guard", MANY, 0));
        r.unitStats.forEach(u -> u.speed = 0);
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
        return b;
    }

    private static List<Battle.Unit> guards(Battle b) {
        return b.units.stream().filter(u -> u.alive() && u.side == Battle.GUARD).toList();
    }

    @Test
    void whoeverFindsNoRoomInAWaveComesAsSoonAsThereIsSome() {
        for (int version : new int[] {BEFORE, NOW}) {
            Battle b = garrison(version);
            steps(b, 70);
            assertEquals(6, guards(b).size(), "four, and two of the next four");
            guards(b).subList(0, 3).forEach(u -> u.hp = 0);
            steps(b, 5);
            assertEquals(version == NOW ? 5 : 3, guards(b).size(), "the two that were owed");
            steps(b, 60);
            assertEquals(6, guards(b).size());
        }
    }

    @Test
    void aWaveComesEvenIfNobodyIsNearAnyMore() {
        for (int version : new int[] {BEFORE, NOW}) {
            Battle b = garrison(version);
            steps(b, 5);
            b.units.get(0).x = 10_500;
            steps(b, 100);
            assertEquals(version == NOW ? 4 : 0, guards(b).size(), "one wave, and no other one");
        }
    }

    /** Neither its own guards nor whoever lives there, has been sent or avenges it. Only what a trap holds comes out all the same. */
    @Test
    void nobodyComesOutOfABuildingSite() {
        Village town = BattleTest.warBase(18);
        BattleTest.empower(town);
        for (boolean busy : new boolean[] {false, true}) {
            town.buildings.forEach(b -> b.job = busy ? new Village.Job() : null);
            RecordBuilder.Edge edge = RecordBuilder.Edge.of(BattleTest.CONTENT, 25, 25).with(BattleTest.RULES.growth.shieldOf(town, true));
            edge.hosts = BattleTest.RECORDS.hosts(town, 22, List.of(), Map.of("t-bowman", 2));
            BattleRecord r = BattleTest.RECORDS.build(BattleTest.BARBARIANS.warband(18, 50), RecordBuilder.layoutOf(town), town.nation, Map.of(), 5, edge);
            assertEquals(!busy, r.structures.stream().anyMatch(s -> !s.kind.equals("trap") && !s.guards.isEmpty()));
            assertEquals(!busy, r.structures.stream().anyMatch(s -> !s.avengers.isEmpty()));
            assertEquals(!busy, r.structures.stream().anyMatch(s -> s.kind.equals("trap")), "and no trap goes off");
        }
    }

    // ------------------------------------------------------------------ ways

    /** It is the wall that he goes for then: whoever shoots does not walk up to it. */
    @Test
    void aWallInTheWayIsStruckFromAsFarAwayAsSomebodyCan() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (int range : new int[] {500, 4_000}) {
                BattleRecord r = field(1_000);
                r.simVersion = version;
                for (int y = 0; y < r.gridSize; y++) {
                    r.structures.add(house(y + 1, "wall", 30, y, 1, MANY));
                }
                r.structures.add(house(99, "other", 36, 25, 1, MANY));
                r.unitStats.add(soldier("soldier", MANY, 1));
                r.unitStats.get(0).range = range;
                r.unitStats.get(0).sighted = range == 500;
                r.army.add(slot(0, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 15_500, 25_500));
                while (b.structures.get(25).hp == MANY) {
                    steps(b, 1);
                }
                int away = 30_000 - b.units.get(0).x;
                assertEquals(version == NOW ? range : 500, away, 250, "from " + away + " in version " + version);
                steps(b, 50);
                assertEquals(30_000 - away, b.units.get(0).x, "and there he stays");
            }
        }
    }

    /** He walks 1.25 tiles a second, and so fast he gets on. */
    @Test
    void whoeverWalksOverOpenGroundGoesStraightOn() {
        for (int version : new int[] {BEFORE, NOW}) {
            double least = 1;
            for (int seed = 1; seed <= 6; seed++) {
                BattleRecord r = field(1_000);
                r.simVersion = version;
                r.seed = "" + seed;
                r.structures.add(house(1, "other", 45, 7 * seed, 1, MANY));
                r.unitStats.add(soldier("soldier", MANY, 1));
                r.unitStats.get(0).speed = 1_250 * r.tickMs / 1_000;
                r.army.add(slot(0, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 5_500, 18_500));
                steps(b, 3);
                Battle.Unit u = b.units.get(0);
                int x = u.x;
                int y = u.y;
                steps(b, 200);
                least = Math.min(least, Math.hypot(u.x - x, u.y - y) / (200 * u.stat.speed));
            }
            assertEquals(version == NOW, least > 0.98, "only " + least + " of it in version " + version);
        }
    }

    /**
     * Something lies across the ground from north to south: a wall (W), wild ground (f) two tiles deep, or houses of 2 x 2 (H). Somebody wants to get across it, ten tiles straight to the east.
     * How far beside this way an opening may be for him to go there instead.
     */
    private static int goesRound(char what, int manner, int stride, boolean wide, int level, boolean bastion, int others) {
        for (int aside = 1; ; aside++) {
            Grid g = new Grid(40, 40, 60);
            g.walkOver();
            g.price(2, 15, 40);
            int open = 10 + aside;
            for (int y = 0; y < 39; y++) {
                if (y == open) {
                    continue;
                }
                if (what == 'f') {
                    g.roughen(y * 40 + 20);
                    g.roughen(y * 40 + 21);
                } else if (what == 'H' && (y < open ? open - y : y - open - 1) % 2 == 0) {
                    g.block(20, y, 2, 0, y, false, false);
                } else if (what == 'W') {
                    g.block(20, y, 1, 0, y, true, false);
                    g.level(y, level, bastion);
                    g.choose(y, others);
                }
            }
            int[] way = g.over(10 * 40 + 15, 10 * 40 + 25, -1, null, 0, manner, stride, wide);
            int there = open * 40 + 20;
            if (Arrays.stream(way).noneMatch(cell -> cell == there)) {
                return aside - 1;
            }
        }
    }

    /** One tile aslant costs 1.14 times as much as one straight ahead. So an opening 1, 2, 3 ... 9 tiles aside costs 0.3, 0.6, 0.8, 1.1, 3.1, 5.1, 7.1, 9.1, 11.1 tiles more, if one has to be in line with it. */
    @Test
    void howFarSomebodyGoesRoundAWall() {
        int shoots = 1_250 * 100; // 1.25 tiles a second
        int byHand = 1_250 * 25;
        assertEquals(8, goesRound('W', Grid.BREAKS, byHand, false, 1, false, 0), "12: no more than 15, and 3 less at the first level");
        assertEquals(9, goesRound('W', Grid.BREAKS, byHand, false, 6, false, 0), "14: one more for three levels");
        assertEquals(5, goesRound('W', Grid.BREAKS, byHand, false, 1, false, 3), "5: three others have chosen it");
        assertEquals(8, goesRound('W', Grid.BREAKS, shoots, false, 1, false, 3), "12: it counts twice for whoever shoots");
        assertEquals(3, goesRound('W', Grid.BREAKS, byHand, false, 1, false, 20), "never less than 2");
        assertEquals(6, goesRound('W', Grid.BREAKS, byHand, false, 1, true, 0), "7: a Bastion");
        assertEquals(6, goesRound('W', Grid.BREAKS, byHand, false, 1, true, 20), "7: however many have chosen it");
        assertEquals(5, goesRound('W', Grid.BREAKS, Grid.RAM, false, 1, false, 0), "5: whoever is made for it");
        assertEquals(3, goesRound('W', Grid.BREAKS, Grid.RAM, false, 1, true, 1), "2: shared by two, at a Bastion as well");
        assertEquals(0, goesRound('W', Grid.BREAKS, Grid.RAM, false, 1, false, 9), "1: no more than open ground");
    }

    /** Here an opening 1, 2, 3 ... 7 tiles aside costs 0.3, 0.6, 0.8, 1.1, 2.3, 4.3, 6.3 tiles more. */
    @Test
    void howFarSomebodyGoesRoundWoodsAndHouses() {
        for (int manner : new int[] {Grid.BREAKS, Grid.GATES}) {
            assertEquals(manner == Grid.GATES ? 5 : 4, goesRound('f', manner, 1_000, false, 0, false, 0), "wild ground counts twice, for defenders three times");
            assertEquals(0, goesRound('H', manner, 1_000, false, 0, false, 0), "the edge of a house is like open ground");
            assertEquals(manner == Grid.GATES ? 0 : 7, goesRound('H', manner, 1_000, true, 0, false, 0), "five times as much for an attacker two tiles wide");
        }
        assertEquals(5, goesRound('f', Grid.BREAKS, Grid.RAM, false, 0, false, 0));
        assertEquals(0, goesRound('H', Grid.BREAKS, Grid.RAM, true, 0, false, 0));
        Grid g = new Grid(40, 40, 60);
        g.walkOver();
        g.block(15, 8, 5, 0, 0, false, false);
        int[] way = g.over(10 * 40 + 10, 10 * 40 + 25, -1, null, 0, Grid.BREAKS, 1_000, false);
        assertEquals(15, way.length, "straight over it");
        assertTrue(Arrays.stream(way).noneMatch(c -> c % 40 > 15 && c % 40 < 19 && c / 40 > 8 && c / 40 < 12), "but nobody goes through the middle");
    }

    /** Whoever hears the call has a way at once, however many they are, and goes with the next step. */
    @Test
    void everybodyWhoIsCalledFindsHisWayInTheSameStep() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = field(1_000);
            r.simVersion = version;
            r.structures.add(house(1, "other", 45, 45, 1, MANY));
            r.structures.add(house(2, "other", 45, 5, 1, MANY));
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.army.add(slot(0, 60));
            Battle b = new Battle(r);
            for (int i = 0; i < 60; i++) {
                assertTrue(give(b, Order.DEPLOY, 0, 1_500 + i % 10 * 2_000, 1_500 + i / 10 * 2_000));
            }
            steps(b, 30);
            assertTrue(give(b, Order.RALLY, 0, 45_500, 45_500));
            steps(b, 1);
            assertEquals(version == NOW ? 60 : 10, b.units.stream().filter(u -> u.way != null).count());
            List<Integer> before = b.units.stream().map(u -> u.x + u.y).toList();
            steps(b, 1);
            assertEquals(version == NOW, b.units.stream().allMatch(u -> u.x + u.y > before.get(u.id)));
        }
    }

    /** Whoever moves is given up once he is two tiles from where he was, and only if whoever goes for him has to turn by more than 18 degrees. */
    @Test
    void whoeverRunsStraightAwayIsFollowed() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (int[] to : new int[][] {{23, 25}, {20, 26}, {20, 27}, {20, 29}, {13, 25}, {8, 25}}) {
                BattleRecord r = town(version, 40, 25, "H");
                r.structures.get(0).guards.get(0).count = 1;
                r.unitStats.get(1).speed = 0;
                r.unitStats.add(soldier("runner", MANY, 1));
                r.army.add(slot(2, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 40_500, 30_500));
                while (b.units.size() < 2) {
                    steps(b, 1);
                }
                Battle.Unit guard = b.units.get(1);
                guard.x = 20_500;
                guard.y = 25_500;
                assertTrue(give(b, Order.DEPLOY, 1, 10_500, 25_500));
                steps(b, 3);
                guard.x = to[0] * 1_000 + 500;
                guard.y = to[1] * 1_000 + 500;
                steps(b, 1);
                boolean far = Math.abs(to[0] - 20) + Math.abs(to[1] - 25) >= 2;
                boolean turns = to[1] == 29 || to[0] == 8;
                assertEquals(far && (version == BEFORE || turns), b.units.get(2).markX != 20_500 || b.units.get(2).markY != 25_500, to[0] + "," + to[1] + " in version " + version);
            }
        }
    }

    // ------------------------------------------------------------------ landing

    /** Quarters of plots: only two plots belong to the town (O). Beside them there is room on half of a plot (o), or on a quarter where only corners touch, but never in woods that nobody can clear. */
    @Test
    void nobodyLandsOnLandThatTheTownHasNotCleared() {
        for (boolean woods : new boolean[] {false, true}) {
            List<String> room = List.of(
                    "........",
                    ".oooo...",
                    woods ? "..OOo..." : ".oOOo...",
                    woods ? "..OOooo." : ".oOOooo.",
                    ".oooOOo.",
                    "...oOOo.",
                    "...oooo.",
                    "........");
            for (int version : new int[] {BEFORE, NOW}) {
                BattleRecord r = field(1_000);
                r.simVersion = version;
                r.gridSize = 60;
                r.plot = 6;
                r.margin = 3;
                r.land = new int[] {4 * 9 + 4, 5 * 9 + 5};
                r.woods = woods ? new int[] {4 * 9 + 3} : new int[0];
                r.structures.add(house(1, "other", 3, 3, 1, MANY));
                r.unitStats.add(soldier("soldier", MANY, 1));
                r.army.add(slot(0, 2));
                Battle b = new Battle(r);
                for (int row = 0; row < 8; row++) {
                    for (int column = 0; column < 8; column++) {
                        boolean open = version == BEFORE || room.get(row).charAt(column) != '.';
                        int x = (3 + 18 + column * 3 + 1) * 1_000 + 500;
                        int y = (3 + 18 + row * 3 + 1) * 1_000 + 500;
                        assertEquals(open, b.canDeployAt(x, y), column + "," + row + " in version " + version);
                        assertEquals(!open, b.wild(x, y));
                    }
                }
                assertEquals(version == BEFORE, give(b, Order.DEPLOY, 0, 40_500, 10_500));
                for (int at : new int[] {500, 2_900, 57_100, 59_500}) {
                    assertTrue(b.canDeployAt(at, 40_500) && b.canDeployAt(40_500, at), "always at the edge of the field");
                }
                assertTrue(give(b, Order.DEPLOY, 0, 2_900, 3_500));
                assertEquals(version == NOW, b.units.get(b.units.size() - 1).x == 2_900, "there even beside a building");
            }
        }
    }

    /** The record says what belongs to a town, and the game's own attackers keep to it. */
    @Test
    void barbariansLandWhereThereIsAlwaysRoom() {
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.land = new ArrayList<>(CONTENT.rules.startLand);
        for (int seed = 1; seed <= 5; seed++) {
            BattleRecord r = RECORDS.build(BattleTest.BARBARIANS.warband(5, 50), CONTENT.bots.get(0).layout, "", Map.of(), seed, edge);
            assertEquals(12, r.land.length);
            assertEquals(12, r.woods.length);
            assertEquals(0, Battle.fought(r, Barbarians.orders(r, seed)).refused());
        }
    }

    // ------------------------------------------------------------------ nobody goes through the middle of a house, and none hides who is above it

    @Test
    void whoeverHoversAboveAHouseIsSeenFromBesideIt() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = town(version, 24, 24, "...", "...", "...", "...", "...", ".H.");
            r.structures.add(house(99, "other", 24, 24, 3, MANY));
            r.unitStats.get(0).flies = true;
            r.unitStats.get(1).range = 3_000;
            r.unitStats.get(1).sighted = true;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 33_500));
            steps(b, 1);
            b.units.get(0).x = 25_500;
            b.units.get(0).y = 25_500;
            int deep = 0;
            for (int i = 0; i < 100; i++) {
                steps(b, 1);
                deep = Math.max(deep, b.units.stream().filter(u -> u.side == Battle.GUARD).mapToInt(u -> deep(b, u)).max().orElse(0));
            }
            assertTrue(b.units.get(0).hp < MANY);
            assertEquals(version == NOW, deep == 0, deep + " deep in the house below");
        }
    }

    /** Only over the edge, which is one tile wide: neither because they came out in the middle, nor after somebody who hovers above it, nor on the straight way to somebody who has moved on. */
    @Test
    void nobodyWalksThroughHouses() {
        for (int version : new int[] {BEFORE, NOW}) {
            int within = 0;
            for (int era : new int[] {11, 15, 18}) {
                BattleTest.GoldenBattle g = BattleTest.war(era, 31 * era, -1);
                g.record.simVersion = version;
                Battle b = new Battle(g.record);
                int next = 0;
                while (!b.ended()) {
                    for (; next < g.orders.size() && g.orders.get(next).tick <= b.tick(); next++) {
                        b.give(g.orders.get(next));
                    }
                    b.step();
                    within += (int) b.units.stream().filter(u -> u.alive() && !u.stat.flies && deep(b, u) > 1_000).count();
                }
            }
            assertEquals(version == NOW, within == 0, within + " times");
        }
    }

    // ------------------------------------------------------------------ helicopters

    /** One who does nothing: 0 stands on the ground, 1 is a plane and 2 a helicopter. */
    private static BattleRecord.UnitStat one(int kind) {
        BattleRecord.UnitStat s = soldier("kind" + kind, MANY, 0);
        s.speed = 0;
        s.flies = kind > 0;
        s.hovers = kind == 2;
        return s;
    }

    /** From now on this one strikes that one. */
    private static void turn(Battle b, int who, int whom) {
        Battle.Unit u = b.units.get(who);
        u.cooldown = 0;
        u.targetKind = Battle.UNIT;
        u.target = whom;
        u.markX = b.units.get(whom).x;
        u.markY = b.units.get(whom).y;
    }

    /** Neither what is meant for the ground gets to it nor what is meant for planes: no shot and no trap, and nobody gets up for it who does not reach it. */
    @Test
    void aHelicopterIsNeitherAPlaneNorOnTheGround() {
        List<List<String>> reached = List.of(List.of("all", "ground", "ground+hover"), List.of("all", "air", "air+hover"), List.of("all", "ground+hover", "air+hover"));
        for (int kind = 0; kind < 3; kind++) {
            for (String aims : List.of("all", "ground", "air", "ground+hover", "air+hover")) {
                BattleRecord r = field(100);
                r.unitStats.add(one(kind));
                r.army.add(slot(0, 1));
                r.structures.add(gun(1, 25, 25, MANY, 100));
                r.structures.add(FieldTest.trap(2, 26, 29, 3_000));
                r.structures.add(guarded(3, 20, 25, 1, 1)); // its people come wave after wave, and beside them some who come once
                BattleRecord.StructureStat house = r.structures.get(2);
                house.endless = 1;
                house.guardMost = 1;
                house.guardRange = 9_000;
                for (int i = 1; i < 4; i++) {
                    r.unitStats.add(soldier(List.of("", "wave", "once", "general").get(i), 100, 0));
                    if (i > 1) {
                        house.guards.add(guarded(3, 20, 25, i, 1).guards.get(0));
                        house.guards.get(i - 1).reach = 9_000;
                    }
                }
                house.guards.get(2).aims = "ground";
                r.structures.forEach(s -> s.aims = aims);
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 25_500, 29_500));
                steps(b, 20);
                boolean hit = reached.get(kind).contains(aims);
                String who = "kind " + kind + " and " + aims;
                assertEquals(hit, b.units.get(0).hp < MANY, who);
                assertEquals(hit, b.structures.get(1).sprung, who);
                assertEquals(hit ? kind == 0 ? List.of("general", "once", "wave") : List.of("once", "wave") : kind == 0 ? List.of("general") : List.of(), cameOut(b), who);
            }
        }
    }

    /** Paratroopers wake nobody but Generals. Nobody at all gets up for whomever nothing can take aim at yet, but guards do see whoever hides from the gun of their house. */
    @Test
    void forWhomGuardsGetUp() {
        List<String> all = List.of("commander", "donated", "general", "once", "wave");
        for (String kind : List.of("usual", "unheard", "unseen", "hidden")) {
            BattleRecord r = field(100);
            r.unitStats.add(one(0));
            r.unitStats.get(0).unheard = kind.equals("unheard");
            r.unitStats.get(0).sneaks = kind.equals("hidden");
            r.unitStats.get(0).extra = new BattleRecord.ExtraStat();
            r.unitStats.get(0).extra.unseen = kind.equals("unseen") ? 40 : 0;
            r.army.add(slot(0, 1));
            r.structures.add(gun(1, 25, 25, MANY, 1));
            BattleRecord.StructureStat house = r.structures.get(0);
            house.blind = true;
            house.endless = 1;
            house.guardMost = 1;
            house.guardRange = 9_000;
            for (String who : List.of("wave", "once", "commander", "donated", "general")) {
                r.unitStats.add(soldier(who, 100, 0));
                house.guards.add(guarded(1, 25, 25, r.unitStats.size() - 1, 1).guards.get(0));
                house.guards.get(house.guards.size() - 1).role = who.equals("wave") || who.equals("once") ? "" : who;
            }
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 29_500));
            steps(b, 20);
            assertEquals(kind.equals("unheard") ? List.of("general") : kind.equals("unseen") ? List.of() : all, cameOut(b), kind);
            assertEquals(kind.equals("usual") || kind.equals("unheard"), b.units.get(0).hp < MANY, kind);
            steps(b, 40);
            assertEquals(kind.equals("unheard") ? List.of("general") : all, cameOut(b), kind);
        }
        assertEquals(List.of("paratrooper"), CONTENT.units.stream().filter(u -> sent(u.id, 1, "").unheard).map(u -> u.id).toList());
    }

    /** Who has come out so far. */
    private static List<String> cameOut(Battle b) {
        return b.units.stream().filter(u -> u.side == Battle.GUARD).map(u -> u.stat.type).sorted().toList();
    }

    /** Whoever helps a town from the edge of the map waits for somebody on the ground, and Paratroopers do not count. */
    @Test
    void paratroopersCallNobodyFromTheEdge() {
        for (boolean unheard : new boolean[] {false, true}) {
            BattleRecord r = field(300);
            r.structures.add(house(1, "other", 25, 25, 1, MANY));
            for (String who : List.of("plane", "paratrooper", "helper")) {
                r.unitStats.add(soldier(who, 100, 0));
            }
            r.unitStats.get(0).flies = true;
            r.unitStats.get(0).plane = true;
            r.unitStats.get(0).lets = 1;
            r.unitStats.get(0).wave = 5;
            r.unitStats.get(0).waveMost = 7;
            r.unitStats.get(0).waveEvery = 15_000;
            r.unitStats.get(1).unheard = unheard;
            r.army.add(slot(0, 1));
            r.rescuers.add(guarded(1, 25, 25, 2, 1).guards.get(0));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 24_500, 25_500));
            steps(b, 110);
            assertEquals(5, b.units.stream().filter(u -> u.stat.type.equals("paratrooper")).count());
            assertEquals(unheard ? List.of() : List.of("helper"), cameOut(b));
        }
    }

    /** What weakens a plane when it lets Paratroopers out stays on them, wherever they go and however long it is over. */
    @Test
    void paratroopersKeepWhatLayOnTheirPlane() {
        for (int version : new int[] {BEFORE, NOW}) {
            int whole = 0;
            for (int less : new int[] {0, -20}) {
                BattleRecord r = field(900);
                r.simVersion = version;
                r.structures.add(house(1, "other", 25, 25, 1, MANY));
                r.unitStats.add(soldier("plane", MANY, 0));
                r.unitStats.get(0).flies = true;
                r.unitStats.get(0).plane = true;
                r.unitStats.get(0).lets = 1;
                r.unitStats.get(0).wave = 1;
                r.unitStats.get(0).waveMost = 1;
                r.unitStats.get(0).waveEvery = 1_000_000;
                r.unitStats.add(soldier("paratrooper", MANY, 100));
                r.army.add(slot(0, 1));
                BattleRecord.DirectiveStat o = FieldTest.directive("foe", 150);
                o.only = "planes";
                o.damage = less;
                r.drones.add(FieldTest.above(field(1), 1, 24_500, 25_500, o));
                r.drones.get(0).gap = 10_000;
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 24_500, 25_500));
                steps(b, 300);
                int before = b.structures.get(0).hp;
                steps(b, 100);
                int struck = before - b.structures.get(0).hp;
                assertEquals(1, b.units.stream().filter(u -> u.stat.type.equals("paratrooper")).count());
                whole = less == 0 ? struck : whole;
                assertTrue(whole > 0);
                assertEquals(version == NOW && less < 0 ? whole * 80 / 100 : whole, struck, "in version " + version + " with " + less);
            }
        }
    }

    /** Propaganda works twice while it lasts, and Duress leaves the time between two blows that the research has. */
    @Test
    void directivesWorkAsOftenAsTheResearchSays() {
        List<Integer> won = new ArrayList<>();
        for (int level = 1; level <= 3; level++) {
            com.astra.content.Content.DirectiveLevel l = CONTENT.directive("d-propaganda").at(level);
            BattleRecord r = field(500);
            r.structures.add(guarded(1, 25, 25, 1, 9));
            r.structures.get(0).guards.get(0).reach = 40_000;
            r.structures.get(0).guards.get(0).every = 0;
            r.unitStats.add(one(0));
            r.unitStats.add(one(0));
            r.army.add(slot(0, 1));
            BattleRecord.DirectiveStat o = FieldTest.directive("foe", RECORDS.ticks(l.lastsMs));
            o.converts = l.turns;
            o.every = RECORDS.ticks(l.everyMs);
            r.drones.add(FieldTest.above(field(1), 0, 25_000, 25_000, o));
            r.drones.get(0).gap = 10_000;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 24_500, 27_500));
            steps(b, 20);
            assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
            for (int wait : new int[] {20, 25, 20, 60}) { // after 2.6, 5.9, 8.5 and 16.3 seconds
                steps(b, wait);
                won.add((int) b.units.stream().filter(u -> u.side == Battle.ATTACKER).count() - 1);
            }
        }
        assertEquals(List.of(1, 1, 2, 2, 1, 1, 2, 2, 2, 2, 4, 4), won);
        assertEquals(List.of(500, 800, 1_100), CONTENT.directive("d-duress").levels.stream().map(l -> l.leastMs).toList());
    }

    /** It can be made to change sides, and once it has come so do those who are sent to help a town. Whatever covers against planes, or against troops on the ground, does not help against it. */
    @Test
    void whatIsMeantForPlanesLeavesAHelicopterAlone() {
        for (int kind = 0; kind < 3; kind++) {
            BattleRecord r = field(300);
            r.structures.add(guarded(1, 25, 25, 0, 1));
            r.structures.get(0).coverPlanes = 20;
            r.structures.get(0).coverGround = 40;
            for (int i = 0; i < 2; i++) {
                r.unitStats.add(one(kind));
                r.unitStats.get(i).extra = new BattleRecord.ExtraStat();
                r.unitStats.get(i).extra.coverPlanes = 20;
                r.unitStats.get(i).extra.coverGround = 40;
            }
            r.unitStats.get(1).damage = 100;
            r.unitStats.get(1).range = 4_000;
            r.unitStats.get(1).stolid = true;
            r.unitStats.get(1).prefer = "building";
            r.unitStats.add(soldier("helper", 100, 0));
            r.army.add(slot(1, 1));
            r.rescuers.add(guarded(1, 25, 25, 2, 1).guards.get(0));
            r.tactics.add(tactic("betray", 1, 3_000, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 29_000));
            steps(b, 1);
            int least = List.of(60, 80, 100).get(kind);
            assertEquals(least, blow(b), "kind " + kind);
            steps(b, 10);
            assertEquals(kind != 1, b.units.stream().anyMatch(u -> u.stat.type.equals("helper")), "kind " + kind);
            Battle.Unit guard = b.units.stream().filter(u -> u.stat == r.unitStats.get(0)).findFirst().orElseThrow();
            turn(b, 0, guard.id);
            steps(b, 1);
            assertEquals(least, MANY - guard.hp, "kind " + kind);
            assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
            steps(b, 2);
            assertEquals(kind == 1 ? Battle.GUARD : Battle.ATTACKER, guard.side, "kind " + kind);
        }
    }

    /** Whoever is struck turns on whoever has done it, but not one helicopter on another. */
    @Test
    void helicoptersDoNotAnswerEachOther() {
        for (int struck = 0; struck < 3; struck += 2) {
            for (int by = 0; by < 3; by += 2) {
                BattleRecord r = field(300);
                r.structures.add(guarded(1, 25, 25, 1, 1));
                for (int kind : new int[] {struck, by}) {
                    BattleRecord.UnitStat s = one(kind);
                    s.damage = 1;
                    s.range = 5_000;
                    r.unitStats.add(s);
                }
                r.unitStats.get(0).prefer = "building";
                r.army.add(slot(0, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 25_500, 28_500));
                steps(b, 5);
                assertTrue(b.units.get(0).hp < MANY);
                assertEquals(struck == 0 || by == 0 ? Battle.UNIT : Battle.STRUCTURE, b.units.get(0).targetKind, by + " has struck " + struck);
            }
        }
    }

    /** From a certain level on, or never. And whoever has a name or has been given does not get up for them. */
    @Test
    void whoReachesHelicopters() {
        Map<String, Integer> from = Map.of("soldier", 8, "cavalry", 6, "defender", 7, "archer", 1, "attackheli", 1, "joanofarc", 21, "batteringram", 0, "lightsiege", 0);
        from.forEach((id, first) -> {
            for (int n = 1; n <= CONTENT.unit(id).levels.size(); n++) {
                assertEquals(first > 0 && n >= first ? "ground+hover" : "ground", CONTENT.unit(id).aimsAt(n), id + " " + n);
            }
            int level = Math.max(1, first);
            assertEquals(CONTENT.unit(id).aimsAt(level), sent(id, level, "").aims);
        });
        assertEquals(List.of("air+hover", "all"), List.of(sent("interceptor", 1, "").aims, sent("fighter", 1, "").aims));
        assertEquals(List.of("attackheli", "supportheli", "md500", "zhukov"), CONTENT.units.stream().filter(u -> sent(u.id, 1, "").hovers).map(u -> u.id).toList());
        Map<String, String> guns = Map.of("tower", "all", "castle", "all", "ballistatower", "ground+hover", "stronghold", "ground+hover", "airdefense", "air+hover",
                "sambattery", "air+hover", "catapult", "ground", "towncenter", "ground", "claymore", "ground", "spiketrap", "ground");
        guns.forEach((id, aims) -> CONTENT.building(id).levels.forEach(l -> assertEquals(aims, l.aims, id)));

        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.shield.add("parliament:guards", 10);
        for (String role : List.of(RecordBuilder.GENERAL, RecordBuilder.DONATED, RecordBuilder.COMMANDER, "")) {
            RecordBuilder.Host h = new RecordBuilder.Host();
            h.from = role.equals(RecordBuilder.GENERAL) ? "castle" : role.equals(RecordBuilder.COMMANDER) ? "towncenter" : "alliancegate";
            h.unit = role.equals(RecordBuilder.GENERAL) ? "churchill" : role.equals(RecordBuilder.COMMANDER) ? "ripley" : "soldier";
            h.level = 1;
            h.count = 1;
            h.role = role;
            edge.hosts.add(h);
        }
        BattleRecord r = RECORDS.build(BattleTest.attacker(18, Map.of("soldier", 1)), RecordBuilder.layoutOf(VillageRulesTest.developed(18)), "", Map.of(), 5, edge);
        int seen = 0;
        for (BattleRecord.StructureStat s : r.structures) {
            for (BattleRecord.GuardGroup g : s.guards) {
                boolean once = s.guards.indexOf(g) >= s.endless;
                boolean noble = !g.role.isEmpty() || s.type.equals("parliament") && !once;
                assertEquals(noble ? "ground" : once ? "ground+hover" : "", g.aims, s.type + " " + g.role);
                seen += noble ? 1 : 0;
            }
        }
        assertTrue(seen >= 4, seen + " groups");
    }

    /** Somebody of this unit, level and nation, as he comes to help a town. */
    private static BattleRecord.UnitStat sent(String unit, int level, String nation) {
        RecordBuilder.Host h = new RecordBuilder.Host();
        h.from = "embassy";
        h.unit = unit;
        h.level = level;
        h.count = 1;
        h.nation = nation;
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.hosts.add(h);
        BattleRecord r = RECORDS.build(BattleTest.attacker(11, Map.of("soldier", 1)), CONTENT.bots.get(0).layout, "", Map.of(), 5, edge);
        return r.unitStats.get(r.rescuers.get(0).stat);
    }

    // ------------------------------------------------------------------ what a blow does, and when

    /** Somebody strikes at the building in the middle, once in every step, and a guard hits him as soon as he sees him, and then only when he is told to. */
    private static BattleRecord held(int damage) {
        BattleRecord r = duel(NOW, damage);
        r.unitStats.get(0).stolid = true;
        r.structures.set(1, guarded(2, 25, 27, 1, 1));
        r.structures.get(1).guards.get(0).reach = 40_000;
        BattleRecord.UnitStat guard = soldier("guard", MANY, 1);
        guard.speed = 0;
        guard.range = 40_000;
        guard.period = 100_000;
        guard.pinDamage = 50;
        guard.pinSpeed = 40;
        guard.pinFor = 20;
        r.unitStats.add(guard);
        return r;
    }

    private static void untilHit(Battle b, int unit) {
        int before = b.units.get(unit).hp;
        while (b.units.get(unit).hp >= before) {
            steps(b, 1);
        }
    }

    /** So many percent less damage for a while; the next hit begins it again and adds nothing. What lets nothing slow him does not help. */
    @Test
    void whoeverIsHitStrikesLessHard() {
        for (boolean steady : new boolean[] {false, true}) {
            BattleRecord r = held(1_000);
            r.unitStats.get(0).steady = steady;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
            steps(b, 40);
            assertEquals(1_000, blow(b));
            b.units.get(1).cooldown = 0;
            untilHit(b, 0);
            for (int i = 0; i < 40; i++) {
                if (i == 10) {
                    b.units.get(1).cooldown = 0; // once more
                }
                assertEquals(i < 30 ? 500 : 1_000, blow(b), "step " + i);
            }
        }
    }

    /** That belongs to the sum of everything that holds him back. Some do not mind any of it, and some nothing of this in their first steps. */
    @Test
    void whoeverIsHitIsSlower() {
        int[][] cases = {{0, 0, 0, 150}, {0, 0, 20, 100}, {1, 0, 20, 250}, {0, 1_000, 0, 250}, {0, 1_000, 20, 200}, {0, 5, 0, 250}};
        for (int[] c : cases) {
            BattleRecord r = held(0);
            r.unitStats.get(1).pinFor = 100;
            r.unitStats.get(0).steady = c[0] > 0;
            r.unitStats.get(0).firm = c[1];
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 5_000, 25_500));
            untilHit(b, 0);
            b.units.get(0).slowed = c[2];
            b.units.get(0).slowedUntil = 1_000;
            assertEquals(10 * c[3], way(b, 0, 10), 60);
            b.units.get(1).cooldown = 0; // by now some can be hit like everybody else
            steps(b, 1);
            assertEquals(10 * (c[1] == 5 ? 150 : c[3]), way(b, 0, 10), 60);
        }
    }

    @Test
    void whoeverIsHitHealsLess() {
        BattleRecord r = held(0);
        r.unitStats.get(0).speed = 0;
        r.unitStats.get(0).damage = 100;
        r.unitStats.get(0).heals = true;
        r.unitStats.get(0).range = 5_000;
        r.unitStats.add(soldier("patient", MANY, 0));
        r.unitStats.get(2).speed = 0;
        r.army.add(slot(2, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 23_400, 27_500));
        assertTrue(give(b, Order.DEPLOY, 1, 21_000, 27_500));
        untilHit(b, 0);
        b.units.get(1).hp = 1_000;
        steps(b, 30);
        assertEquals(1_000 + 19 * 50 + 11 * 100, b.units.get(1).hp);
    }

    /** It shoots half as often for a while, and only half as many of its people come out. Whoever is only a guest there does not mind, and an Air Defense is made for such visits. */
    @Test
    void aBuildingThatAFighterHasHitWorksAtHalfItsPace() {
        for (boolean pulses : new boolean[] {false, true}) {
            for (boolean firm : new boolean[] {false, true}) {
                BattleRecord r = field(1_000);
                r.structures.add(guarded(1, 25, 25, 1, 100));
                BattleRecord.StructureStat s = r.structures.get(0);
                s.firm = firm;
                s.damage = 100;
                s.pulses = pulses;
                s.period = 1_000;
                s.endless = 1;
                s.guardMost = 1_000;
                s.guardRange = 9_000;
                s.guardPeriod = 1_000;
                for (int i = 1; i < 4; i++) {
                    r.unitStats.add(soldier(List.of("", "wave", "once", "general").get(i), 100, 0));
                    if (i > 1) {
                        s.guards.add(guarded(1, 25, 25, i, 100).guards.get(0));
                        s.guards.get(i - 1).every = 1_000;
                        s.guards.get(i - 1).role = i == 3 ? RecordBuilder.GENERAL : "";
                    }
                }
                BattleRecord.UnitStat plane = one(0);
                plane.damage = 1;
                plane.range = 6_000;
                plane.period = 100_000;
                plane.prefer = "building";
                plane.stolid = true;
                plane.stallFor = 201;
                r.unitStats.add(0, plane);
                r.army.add(slot(0, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 25_500, 29_500));
                steps(b, 1);
                assertEquals(MANY - 1, b.structures.get(0).hp);
                List<Integer> before = worked(b);
                for (int round = 0; round < 2; round++) {
                    steps(b, 200);
                    List<Integer> now = worked(b);
                    boolean slower = round == 0 && !firm;
                    for (int i = 0; i < 4; i++) {
                        assertEquals(slower && i < 3 ? 10 : 20, now.get(i) - before.get(i), 2, List.of("shots", "waves", "once", "generals").get(i) + " in round " + round);
                    }
                    before = now;
                }
            }
        }
    }

    /** How often it has shot, and who has come out. */
    private static List<Integer> worked(Battle b) {
        List<Integer> all = new ArrayList<>(List.of((MANY - b.units.get(0).hp) / 100));
        for (String type : List.of("wave", "once", "general")) {
            all.add((int) b.units.stream().filter(u -> u.stat.type.equals(type)).count());
        }
        return all;
    }

    /** With a range of three it goes not quite five tiles far, and up to an eighth of a circle to each side. A building gets it alone, but whoever stands beside or behind it gets it too. */
    @Test
    void aBurstGoesToEverybodyInFront() {
        int[][] places = {{2_000, 0}, {3_000, 3_000}, {3_000, -3_000}, {2_900, 3_000}, {4_990, 0}, {5_000, 0}, {-2_100, 0}, {0, 2_100}};
        for (boolean cone : new boolean[] {false, true}) {
            for (boolean building : new boolean[] {false, true}) {
                BattleRecord r = field(500);
                r.structures.add(house(1, "other", building ? 22 : 45, 25, 1, MANY));
                r.structures.add(house(2, "other", building ? 22 : 45, 24, 1, MANY));
                r.structures.add(guarded(3, 48, 25, 1, places.length));
                r.structures.get(2).guards.get(0).reach = 40_000;
                r.structures.get(2).guards.get(0).every = 0;
                BattleRecord.UnitStat s = one(0);
                s.damage = 100;
                s.range = 3_000;
                s.period = 100_000;
                s.flight = 2;
                s.cone = cone;
                s.prefer = "building";
                r.unitStats.add(s);
                r.unitStats.add(one(0));
                r.army.add(slot(0, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
                steps(b, 1);
                assertEquals(1 + places.length, b.units.size());
                for (int i = 0; i < places.length; i++) {
                    b.units.get(i + 1).x = 20_500 + places[i][0];
                    b.units.get(i + 1).y = 25_500 + places[i][1];
                }
                if (!building) {
                    turn(b, 0, 1);
                    steps(b, 1);
                }
                steps(b, 2);
                assertEquals(List.of(building ? 100 : 0, 0), b.structures.subList(0, 2).stream().map(t -> MANY - t.hp).toList());
                for (int i = 0; i < places.length; i++) {
                    boolean hit = cone ? List.of(0, 1, 2, 4).contains(i) : !building && i == 0;
                    assertEquals(hit ? 100 : 0, MANY - b.units.get(i + 1).hp, "cone " + cone + ", building " + building + ", place " + i);
                }
            }
        }
    }

    /** What bursts does so where whoever it was meant for has got to by then, and not at all if he has fallen. But a shell comes down where he was. */
    @Test
    void aBlowFindsWhomItIsMeantFor() {
        for (boolean shell : new boolean[] {false, true}) {
            for (boolean falls : new boolean[] {false, true}) {
                BattleRecord r = field(500);
                r.structures.add(guarded(1, 45, 25, 1, 3));
                r.structures.get(0).guards.get(0).reach = 40_000;
                r.structures.get(0).guards.get(0).every = 0;
                BattleRecord.UnitStat s = one(0);
                s.damage = 100;
                s.range = 5_000;
                s.period = 100_000;
                s.flight = 10;
                s.splash = 1_000;
                s.bombards = shell;
                s.stolid = true;
                r.unitStats.add(s);
                r.unitStats.add(one(0));
                r.army.add(slot(0, 1));
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
                steps(b, 5);
                for (int i = 1; i < 4; i++) { // the first one is nearest, the second one stands beside him, and the third where he goes
                    b.units.get(i).x = 23_500;
                    b.units.get(i).y = i == 1 ? 25_500 : i == 2 ? 26_000 : 29_500;
                }
                turn(b, 0, 1);
                steps(b, 1);
                b.units.get(1).y = 29_000;
                b.units.get(1).hp = falls ? 0 : MANY;
                steps(b, 9);
                assertEquals(List.of(MANY, MANY), List.of(b.units.get(2).hp, b.units.get(3).hp), "it is still on its way");
                steps(b, 1);
                assertEquals(List.of(falls ? 0 : shell ? MANY : MANY - 100, shell ? MANY - 25 : MANY, shell || falls ? MANY : MANY - 50), b.units.subList(1, 4).stream().map(u -> u.hp).toList(), shell + " " + falls);
            }
        }
    }

    /**
     * Beside whom it is meant for a blow that bursts reaches defenders, the less the farther away they are, but no other building and no wall. Shells and bombs reach all of them, with half
     * of what is left there. Everything is measured from the middle of a house.
     */
    @Test
    void whatABlastDoesBesideWhomItIsMeantFor() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (String who : List.of("tank", "mortar", "bomber")) {
                for (int away : new int[] {1, 2}) { // so many tiles are the others from the house that is meant, from middle to middle, and the blast is two tiles wide
                    BattleRecord r = field(500);
                    r.simVersion = version;
                    r.structures.add(guarded(1, 25, 25, 1, 1));
                    r.structures.get(0).guards.get(0).reach = 40_000;
                    r.structures.add(house(2, "other", 25, 25 + away, 1, MANY));
                    r.structures.add(house(3, "wall", 25 + away, 25, 1, MANY));
                    BattleRecord.UnitStat s = one(who.equals("bomber") ? 1 : 0);
                    s.damage = 1_000;
                    s.range = 5_000;
                    s.period = 100_000;
                    s.splash = 2_000;
                    s.prefer = "building";
                    s.bombards = who.equals("mortar");
                    s.stolid = true;
                    s.plane = s.flies;
                    s.bombs = s.flies ? 1 : 0;
                    r.unitStats.add(s);
                    r.unitStats.add(one(0));
                    r.army.add(slot(0, 1));
                    Battle b = new Battle(r);
                    assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
                    b.units.get(0).x = s.flies ? 25_500 : 21_500; // bombs fall straight down
                    b.units.get(0).y = 25_500;
                    b.units.get(0).cooldown = 600;
                    steps(b, 5);
                    b.units.get(1).x = 25_500 - away * 1_000;
                    b.units.get(1).y = 25_500;
                    steps(b, 4);
                    List<Integer> lost = new ArrayList<>(b.structures.stream().map(t -> MANY - t.hp).toList());
                    lost.add(MANY - b.units.get(1).hp);
                    boolean tank = who.equals("tank");
                    int beside = away == 2 ? 0 : tank ? 500 : 250;
                    assertEquals(version == NOW ? List.of(1_000, tank ? 0 : beside, tank ? 0 : beside, beside) : List.of(1_000, 500, 500, 500), lost, who + ", " + away + " away, in version " + version);
                }
            }
        }
    }

    /** Help goes on to whoever stands beside, but less of it. */
    @Test
    void lessHelpGetsToWhoeverStandsFartherAway() {
        BattleRecord r = field(100);
        r.structures.add(house(1, "other", 45, 45, 1, MANY));
        BattleRecord.UnitStat wagon = one(0);
        wagon.damage = 1_000;
        wagon.heals = true;
        wagon.prefer = "ally";
        wagon.range = 5_000;
        wagon.period = 100_000;
        wagon.splash = 2_000;
        r.unitStats.add(wagon);
        r.unitStats.add(one(0));
        r.army.add(slot(0, 1));
        r.army.add(slot(1, 3));
        Battle b = new Battle(r);
        for (int i = 0; i < 4; i++) {
            assertTrue(give(b, Order.DEPLOY, Math.min(i, 1), 20_500, 25_500));
        }
        steps(b, 1);
        for (int i = 1; i < 4; i++) { // the first of them is helped, one stands a tile away from him and one two
            b.units.get(i).x = 22_500 + 1_000 * i;
            b.units.get(i).y = 25_500;
            b.units.get(i).hp = 10_000;
        }
        turn(b, 0, 1);
        steps(b, 1);
        assertEquals(List.of(11_000, 10_500, 10_000), b.units.subList(1, 4).stream().map(u -> u.hp).toList());
    }

    /** A shell for somebody who stands nearer than 1.8 tiles comes down so far behind him, and all of a shell gets to whoever is aimed at when it lands. */
    @Test
    void aShellForSomebodyTooNearComesDownBehindHim() {
        // how far away he is, whom the other one aims at when it lands: him or somebody who stands 1.8 tiles behind him; and what the two of them lose
        int[][] cases = {{2_000, 1, 1_000, 50}, {1_800, 1, 1_000, 50}, {1_799, 1, 100, 500}, {1_000, 1, 100, 500}, {1_000, 2, 50, 1_000}};
        for (int[] c : cases) {
            BattleRecord r = field(500);
            r.structures.add(guarded(1, 45, 25, 1, 2));
            r.structures.get(0).guards.get(0).reach = 40_000;
            r.structures.get(0).guards.get(0).every = 0;
            BattleRecord.UnitStat s = one(0);
            s.damage = 1_000;
            s.range = 5_000;
            s.period = 100_000;
            s.flight = 5;
            s.splash = 2_000;
            s.bombards = true;
            s.minRange = 1_800;
            r.unitStats.add(s);
            r.unitStats.add(one(0));
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
            steps(b, 1);
            b.units.get(0).x = 20_500;
            b.units.get(0).y = 25_500;
            for (int i = 1; i < 3; i++) { // to the north of him
                b.units.get(i).x = 20_500;
                b.units.get(i).y = 25_500 - c[0] - (i - 1) * 1_800;
            }
            turn(b, 0, 1);
            steps(b, 1);
            turn(b, 0, c[1]);
            b.units.get(0).cooldown = 100_000;
            steps(b, 5);
            assertEquals(List.of(c[2], c[3]), b.units.subList(1, 3).stream().map(u -> MANY - u.hp).toList(), c[0] + " and then " + c[1]);
        }
        assertEquals(List.of("lightsiege 1800"), CONTENT.units.stream().map(u -> sent(u.id, 1, "")).filter(s -> s.minRange > 0).map(s -> s.type + " " + s.minRange).toList());
    }

    /** For as long as somebody breaks a wall, that is his target: it gets all of a shell, and whoever stands behind it has no attacker yet. */
    @Test
    void aWallThatIsBrokenGetsAllOfAShell() {
        BattleRecord r = field(1_000);
        for (int y = 0; y < r.gridSize; y++) {
            r.structures.add(house(y + 1, "wall", 30, y, 1, MANY));
        }
        r.structures.add(guarded(99, 45, 25, 1, 1));
        r.structures.getLast().guards.get(0).reach = 40_000;
        BattleRecord.UnitStat s = soldier("mortar", MANY, 1_000);
        s.range = 4_000;
        s.period = 1_000;
        s.flight = 5;
        s.splash = 1_000;
        s.bombards = true;
        r.unitStats.add(s);
        r.unitStats.add(one(0));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 27_000, 25_500));
        steps(b, 2);
        b.units.get(1).x = 34_500;
        b.units.get(1).y = 25_500;
        turn(b, 0, 1);
        while (b.structures.get(25).hp == MANY) {
            steps(b, 1);
        }
        assertEquals(List.of(26, 1_000, 0), List.of(b.units.get(0).breaks, MANY - b.structures.get(25).hp, b.units.get(1).hunted));
    }

    /** Somebody who strikes at a guard four tiles to the east of him with so many rockets, which are on their way for five steps, and again after thirty. */
    private static BattleRecord salvo(int version, int rockets) {
        BattleRecord r = field(500);
        r.simVersion = version;
        r.structures.add(guarded(1, 45, 25, 1, 1));
        r.structures.get(0).guards.get(0).reach = 40_000;
        BattleRecord.UnitStat s = one(0);
        s.damage = 1_000;
        s.range = 5_000;
        s.period = 3_000;
        s.flight = 5;
        s.splash = 2_000;
        s.bombards = true;
        s.volley = rockets;
        s.volleyWide = 750;
        s.twice = true;
        r.unitStats.add(s);
        r.unitStats.add(one(0));
        r.army.add(slot(0, 1));
        return r;
    }

    /** One rocket leaves in every step, and they come down around the place where the first was sent, whatever happens meanwhile, unless whoever fires them falls. Then he waits as long as after a single shot. */
    @Test
    void theRocketsOfASalvoLeaveOneAfterTheOther() {
        int[][] pattern = {{0, 0}, {1_191, 153}, {375, 1_170}, {-39, 446}, {-972, 287}, {-753, -1}, {-174, -291}, {-219, -440}, {377, -1_168}, {215, -154}, {0, 0}};
        for (int version : new int[] {BEFORE, NOW}) {
            for (String what : List.of("nothing", "the target goes", "the target falls", "he is called away", "he falls")) {
                Battle b = new Battle(salvo(version, 11));
                b.watched = true;
                assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
                steps(b, 1);
                b.units.get(0).x = 20_500;
                b.units.get(0).y = 25_500;
                b.units.get(1).x = 24_500;
                b.units.get(1).y = 25_500;
                turn(b, 0, 1);
                List<String> strikes = new ArrayList<>();
                for (int i = 0; i < 32; i++) {
                    b.step();
                    for (BattleEvent e : b.events) {
                        if (e.kind == BattleEventKind.STRIKE && e.who == 0) {
                            strikes.add(i + ": " + (e.toX - 24_500) + " " + (e.toY - 25_500));
                        }
                    }
                    if (i == 2 && what.equals("the target goes")) {
                        b.units.get(1).y += 4_000; // farther than he reaches
                    } else if (i == 2 && what.equals("the target falls")) {
                        b.units.get(1).hp = 0;
                    } else if (i == 2 && what.equals("he is called away")) {
                        assertTrue(give(b, Order.RALLY, 0, 20_500, 45_500));
                    } else if (i == 2 && what.equals("he falls")) {
                        b.units.get(0).hp = 0;
                    }
                }
                List<String> wanted = new ArrayList<>();
                for (int i = 0; i < (version == BEFORE ? 1 : what.equals("he falls") ? 3 : 11); i++) {
                    wanted.add(i + ": " + pattern[i][0] + " " + pattern[i][1]);
                }
                if (what.equals("nothing") || what.equals("he is called away")) { // he cannot walk, so he goes on
                    wanted.add("30: 0 0");
                    if (version == NOW) {
                        wanted.add("31: 1191 153");
                    }
                }
                assertEquals(wanted, strikes, what + ", in version " + version);
            }
        }
        assertEquals(List.of("mrl 10 750 true"), CONTENT.units.stream().map(u -> sent(u.id, 1, "")).filter(s -> s.volley > 0 || s.twice).map(s -> s.type + " " + s.volley + " " + s.volleyWide + " " + s.twice).toList());
    }

    /** Every rocket is a blow of its own. A house feels each of them twice; walls and guards feel it once. */
    @Test
    void everyRocketOfASalvoStrikesWithFullForce() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = salvo(version, 10);
            r.structures.set(0, guarded(1, 25, 25, 1, 1));
            r.structures.get(0).guards.get(0).reach = 40_000;
            r.structures.add(house(2, "other", 25, 26, 1, MANY));
            r.structures.add(house(3, "wall", 25, 24, 1, MANY));
            r.unitStats.get(0).volleyWide = 0;
            r.unitStats.get(0).prefer = "building";
            r.unitStats.get(0).stolid = true;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
            b.units.get(0).x = 21_500;
            b.units.get(0).y = 25_500;
            b.units.get(0).cooldown = 600;
            steps(b, 5);
            b.units.get(1).x = 26_500;
            b.units.get(1).y = 25_500;
            steps(b, 22);
            List<Integer> lost = new ArrayList<>(b.structures.stream().map(t -> MANY - t.hp).toList());
            lost.add(MANY - b.units.get(1).hp);
            assertEquals(version == NOW ? List.of(20_000, 5_000, 2_500, 2_500) : List.of(1_000, 500, 500, 500), lost, "in version " + version);
        }
    }

    /** A Bomber begins four tiles before the middle of its target. */
    @Test
    void aBomberBeginsFourTilesBeforeItsTarget() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = airfield(version, 1);
            r.unitStats.get(0).speed = 100;
            r.unitStats.get(0).bombsFrom = 4_000;
            Battle b = new Battle(r);
            b.watched = true;
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_500));
            int far = 0;
            while (far == 0) {
                b.step();
                for (BattleEvent e : b.events) {
                    far = e.kind == BattleEventKind.STRIKE ? Battle.root((long) (e.x - 25_500) * (e.x - 25_500) + (long) (e.y - 25_500) * (e.y - 25_500)) : far;
                }
            }
            int from = version == NOW ? 4_000 : 2_000;
            assertTrue(far <= from && far > from - 100, far + " in version " + version);
        }
        assertEquals(List.of("bomber 4000"), CONTENT.units.stream().map(u -> sent(u.id, 1, "")).filter(s -> s.bombs > 0 || s.bombsFrom > 0).map(s -> s.type + " " + s.bombsFrom).toList());
    }

    /** What was meant for a building that has fallen does nothing any more, and whoever has struck can fall before his blow lands. */
    @Test
    void aBlowLandsEvenIfWhoeverHasStruckIsNoMore() {
        for (boolean fallen : new boolean[] {false, true}) {
            BattleRecord r = field(500);
            r.structures.add(house(1, "other", 25, 25, 1, MANY));
            r.structures.add(house(2, "other", 26, 25, 1, MANY));
            BattleRecord.UnitStat s = one(0);
            s.damage = 100;
            s.range = 5_000;
            s.period = 100_000;
            s.flight = 10;
            s.splash = 3_000;
            r.unitStats.add(s);
            r.army.add(slot(0, 2));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 22_500, 25_500));
            steps(b, 5);
            b.units.get(0).hp = 0;
            b.structures.get(0).hp = fallen ? 0 : MANY;
            steps(b, 10);
            assertEquals(List.of(fallen ? 0 : MANY - 100, MANY), b.structures.stream().map(t -> t.hp).toList());
        }
    }

    /** Whoever lays his charges by hand carries a gun as well, and its shots have a time of their own. */
    @Test
    void aGunIsFasterThanTheChargeBesideIt() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        BattleRecord.UnitStat s = one(0);
        s.damage = 100;
        s.range = 4_000;
        s.gunRange = 4_000;
        s.period = 100_000;
        s.gunPeriod = 100_000;
        s.flight = 15;
        s.gunFlight = 3;
        r.unitStats.add(s);
        r.unitStats.add(one(0));
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 25_500, 28_500));
        steps(b, 1); // the charge, and somebody comes out
        turn(b, 0, 1);
        List<String> felt = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            int house = b.structures.get(0).hp;
            int guard = b.units.get(1).hp;
            steps(b, 1);
            if (b.structures.get(0).hp < house || b.units.get(1).hp < guard) {
                felt.add((b.structures.get(0).hp < house ? "charge " : "gun ") + i);
            }
        }
        assertEquals(List.of("gun 4", "charge 15"), felt);
    }

    /** By hand half a second, and a shot always the same time however far it has to go. The first number says when it leaves, the last one is for the gun of somebody who lays charges by hand. */
    @Test
    void howLongABlowTakes() {
        Map<String, List<Integer>> times = Map.ofEntries(Map.entry("soldier 7", List.of(0, 3, 0)), Map.entry("soldier 8", List.of(1, 2, 0)), Map.entry("archer 1", List.of(3, 6, 0)), Map.entry("archer 2", List.of(6, 8, 0)),
                Map.entry("archer 3", List.of(6, 8, 0)), Map.entry("archer 3 china", List.of(2, 4, 0)), Map.entry("archer 6", List.of(1, 2, 0)), Map.entry("lightsiege 1", List.of(2, 7, 0)), Map.entry("commando 1", List.of(1, 15, 2)),
                Map.entry("ripley 1", List.of(0, 6, 0)), Map.entry("bomber 1", List.of(0, 8, 0)), Map.entry("fighter 1", List.of(0, 0, 0)), Map.entry("recon 1", List.of(0, 0, 0)));
        times.forEach((who, expected) -> {
            String[] w = who.split(" ");
            BattleRecord.UnitStat s = sent(w[0], Integer.parseInt(w[1]), w.length > 2 ? w[2] : "");
            assertEquals(expected, List.of(s.fires, s.flight, s.gunFlight), who);
        });
    }

    /** Damage, speed and steps; whoever strikes in a cone; the one plane that holds a building up, and the one building that does not mind. */
    @Test
    void whoseBlowsDoMoreThanHurt() {
        Map<String, List<Integer>> pins = Map.of("machinegun 1", List.of(50, 50, 31), "attackheli 1", List.of(50, 50, 31), "petraherrera 1", List.of(50, 50, 31), "greekfirethrower 1", List.of(50, 50, 31),
                "specops 1", List.of(50, 50, 16), "eradicator 49", List.of(0, 0, 0), "eradicator 50", List.of(80, 80, 31), "eradicator 100", List.of(80, 80, 31), "soldier 1", List.of(0, 0, 0));
        pins.forEach((who, expected) -> {
            BattleRecord.UnitStat s = sent(who.split(" ")[0], Integer.parseInt(who.split(" ")[1]), "");
            assertEquals(expected, List.of(s.pinDamage, s.pinSpeed, s.pinFor), who);
        });
        assertEquals(List.of("machinegun", "attackheli", "specops", "spartan", "swordsaint", "petraherrera", "ripley"), CONTENT.units.stream().filter(u -> sent(u.id, 1, "").cone).map(u -> u.id).toList());
        assertEquals(List.of("fighter 116"), CONTENT.units.stream().map(u -> sent(u.id, 1, "")).filter(s -> s.stallFor > 0).map(s -> s.type + " " + s.stallFor).toList());
        assertEquals(List.of("lightsiege", "mrl"), CONTENT.units.stream().map(u -> sent(u.id, 1, "")).filter(s -> s.bombards).map(s -> s.type).toList());
        BattleRecord town = RECORDS.build(BattleTest.attacker(11, Map.of("soldier", 1)), CONTENT.bots.get(CONTENT.bots.size() - 1).layout, "", Map.of(), 5);
        assertEquals(List.of("airdefense"), town.structures.stream().filter(s -> s.firm).map(s -> s.type).distinct().toList());
    }

    // ------------------------------------------------------------------ thrown back

    private static final int[] EAST = {0, 500, 1_000, 2_000, 2_001};

    /**
     * Shells of a tower come down where the first of five stands, each so many steps after it was fired, and all are fired at once. The others stand so far to the east of him, and nobody has
     * anything to do. The last shell has just landed.
     */
    private static Battle shelled(int version, boolean rooted, boolean trap, int... flights) {
        BattleRecord r = field(500);
        r.simVersion = version;
        for (int flight : flights) {
            BattleRecord.StructureStat s = gun(r.structures.size() + 1, 12, 25, MANY, 1_000);
            s.kind = trap ? "trap" : "defence";
            s.range = 20_000;
            s.splash = 2_000;
            s.period = 100_000;
            s.flight = flight;
            r.structures.add(s);
        }
        r.structures.add(house(50, "other", 45, 45, 1, MANY));
        r.unitStats.add(one(0));
        r.unitStats.get(0).rooted = rooted;
        r.army.add(slot(0, EAST.length));
        Battle b = new Battle(r);
        for (int i = 0; i < EAST.length; i++) {
            assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
            b.units.get(i).x = 20_500 + EAST[i];
            b.units.get(i).y = 25_500;
        }
        while (b.units.get(0).hp > MANY - 1_000 * flights.length) {
            b.units.forEach(u -> u.cooldown = 1_000);
            steps(b, 1);
        }
        return b;
    }

    /** How far to the east each of the five has been thrown. */
    private static List<Integer> thrown(Battle b) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < EAST.length; i++) {
            assertEquals(25_500, b.units.get(i).y);
            all.add(b.units.get(i).x - 20_500 - EAST[i]);
        }
        return all;
    }

    /** By a tile, and less the farther away he is, even if the shell does not hurt him there any more. For three steps he does nothing then, and no other shell moves him in that time. */
    @Test
    void aShellOfABuildingThrowsBackWhoeverItReaches() {
        List<Integer> nobody = List.of(0, 0, 0, 0, 0);
        for (int version : new int[] {BEFORE, NOW}) {
            for (boolean rooted : new boolean[] {false, true}) {
                for (boolean trap : new boolean[] {false, true}) {
                    boolean flies = version == NOW && !rooted && !trap;
                    String where = "version " + version + ", rooted " + rooted + ", trap " + trap;
                    Battle b = shelled(version, rooted, trap, 3);
                    assertEquals(flies ? List.of(0, 666, 500, 333, 0) : nobody, thrown(b), where);
                    assertEquals(trap ? List.of(1_000, 1_000, 1_000, 1_000, 0) : List.of(1_000, 750, 500, 0, 0), b.units.stream().map(u -> MANY - u.hp).toList(), "for where he stood before: " + where);
                    int waits = b.units.get(4).cooldown;
                    steps(b, 5);
                    assertEquals(flies ? List.of(300, 300, 300, 300, 0) : nobody, b.units.stream().map(u -> u.cooldown - (waits - 500)).toList(), "so much longer they have to wait: " + where);
                }
            }
        }
        assertEquals(List.of(0, 666, 500, 333, 0), thrown(shelled(NOW, false, false, 3, 6)), "the second shell comes three steps later");
        assertEquals(List.of(0, 666 + 461, 500 + 400, 333, 0), thrown(shelled(NOW, false, false, 3, 7)), "and this one when he is on his feet again");
        for (String who : List.of("cavalry", "heavytank", "mrl", "supplywagon", "bomber", "attackheli", "joanofarc", "ripley")) {
            assertTrue(sent(who, 1, "").rooted, who);
        }
        for (String who : List.of("soldier", "archer", "rangedcav", "lightsiege", "machinegun", "bazooka", "batteringram", "commando", "fighter")) {
            assertFalse(sent(who, 1, "").rooted, who);
        }
    }

    /** Neither a wall nor the edge of the map stops him, but he stays on it. From there he looks for a new way, and whoever has come down in a wall has got past it. */
    @Test
    void whoeverIsThrownIntoAWallGoesOnFromThere() {
        // where he stands, where the shell comes down, and where that throws him, all from west to east; the wall goes from 25 to 26
        for (int[] c : new int[][] {{24_900, 24_500, 25_614}, {24_300, 24_000, 25_069}, {24_000, 23_000, 24_500}, {400, 700, 0}, {53_700, 53_300, 53_999}}) {
            BattleRecord r = field(500);
            r.structures.add(gun(1, 45, 50, MANY, 1));
            r.structures.get(0).range = 60_000;
            r.structures.get(0).splash = 2_000;
            r.structures.get(0).period = 100_000;
            r.structures.get(0).flight = 3;
            r.structures.add(house(2, "core", 40, 20, 1, 1));
            for (int y = 0; y < 54; y++) {
                r.structures.add(house(3 + y, "wall", 25, y, 1, MANY));
            }
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).prefer = "core";
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 10_000, 20_500));
            Battle.Unit u = b.units.get(0);
            u.cooldown = 10_000; // until the shell has landed he waits
            u.x = c[1];
            u.y = 20_500;
            steps(b, 1);
            u.x = c[0];
            steps(b, 3);
            assertEquals(List.of(c[2], 20_500), List.of(u.x, u.y));
            u.cooldown = 0;
            steps(b, 3);
            assertEquals(List.of(c[2], 20_500), List.of(u.x, u.y));
            steps(b, 300);
            boolean past = c[2] >= 25_000;
            assertEquals(past ? 0 : 1, b.structures.get(1).hp, "thrown to " + c[2] + " he is now at " + u.x);
            assertEquals(past, b.structures.stream().filter(s -> s.stat.kind.equals("wall")).allMatch(s -> s.hp == MANY));
        }
    }

    // ------------------------------------------------------------------ planes

    /** A Fighter strikes along the way it flies: from 2.5 to 6.5 tiles before it. Then it goes past its target, comes back and does it once more from the other side; and if it is back too early it goes round once more. */
    @Test
    void aFighterStrikesAStripOfGround() {
        for (int[] c : new int[][] {{2_308, 26, 100}, {4_000, 50, 200}}) { // the pause, the steps from the first strike to the second, and what the house behind the target has lost by then
            BattleRecord r = field(500);
            int[][] places = {{21, 25}, {23, 25}, {25, 25}, {27, 25}, {28, 25}, {25, 26}, {24, 25}, {26, 25}}; // the third is meant
            for (int i = 0; i < places.length; i++) {
                r.structures.add(house(i + 1, i < 6 ? "other" : i == 6 ? "wall" : "trap", places[i][0], places[i][1], 1, MANY));
            }
            r.structures.add(guarded(9, 45, 45, 1, 3));
            r.structures.get(8).guards.get(0).reach = 60_000;
            r.structures.get(8).guards.get(0).every = 0;
            BattleRecord.UnitStat s = one(1);
            s.plane = true;
            s.speed = 780;
            s.range = 4_000;
            s.damage = 100;
            s.period = c[0];
            s.splash = 1_000;
            s.runs = 2;
            s.strip = 5_000;
            s.strafe = 9_200;
            s.stallFor = 1_000;
            r.unitStats.add(s);
            r.unitStats.add(one(0));
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_500));
            b.units.get(0).x = 20_220;
            b.units.get(0).y = 25_500;
            steps(b, 1);
            int[][] stand = {{25_500, 27_500}, {25_500, 27_501}, {21_499, 25_500}}; // two tiles from the strip, and a bit more
            for (int i = 0; i < stand.length; i++) {
                b.units.get(i + 1).x = stand[i][0];
                b.units.get(i + 1).y = stand[i][1];
            }
            steps(b, 1);
            assertEquals(List.of(0, 100, 100, 100, 0, 0, 0, 0), b.structures.subList(0, 8).stream().map(t -> MANY - t.hp).toList());
            assertEquals(List.of(100, 0, 0), b.units.subList(1, 4).stream().map(u -> MANY - u.hp).toList());
            assertEquals(List.of(3), b.structures.stream().filter(t -> t.stalledUntil > 0).map(t -> t.stat.id).toList(), "only its target is held up");
            int steps = 0;
            while (b.structures.get(2).hp == MANY - 100) {
                steps(b, 1);
                steps++;
            }
            assertEquals(List.of(c[1], c[2], 200), List.of(steps, MANY - b.structures.get(3).hp, MANY - b.structures.get(2).hp));
            assertTrue(b.units.get(0).leaving, "twice is enough");
        }
        BattleRecord.UnitStat s = sent("fighter", 1, "");
        assertEquals(List.of(5_000, 9_200, 2), List.of(s.strip, s.strafe, s.runs));
    }

    /** A radar with two interceptors, a helicopter that hangs where it is, one a tile and a half beside it, a soldier below it, and a drone that is so far to the south of it. */
    private static Battle heard(int drone, int hp) {
        BattleRecord r = field(500);
        BattleRecord.StructureStat radar = guarded(1, 20, 25, 1, 2);
        radar.kind = "trap";
        radar.type = "gciradar";
        radar.range = 3_000;
        radar.aims = "air+hover";
        radar.downs = true;
        r.structures.add(radar);
        r.structures.add(house(2, "other", 45, 45, 1, MANY));
        BattleRecord.UnitStat heli = one(2);
        heli.aims = "all";
        heli.damage = 100;
        heli.range = 60_000;
        r.unitStats.add(heli);
        BattleRecord.UnitStat s = one(1);
        s.damage = 1_000;
        s.speed = 780;
        s.range = 10_000;
        s.splash = 3_000;
        s.flight = 2;
        s.aims = "air+hover";
        s.intercepts = true;
        r.unitStats.add(s);
        r.unitStats.add(one(0));
        r.army.add(slot(0, 2));
        r.army.add(slot(2, 1));
        r.drones.add(above(field(1), 0, 20_500, 21_500 + drone, directive("own", 100)));
        r.drones.get(0).hp = hp;
        Battle b = new Battle(r);
        assertTrue(give(b, Order.FLY, 0, 20_500, 21_500 + drone));
        steps(b, 1);
        assertTrue(give(b, Order.DEPLOY, 0, 20_500, 21_500));
        assertTrue(give(b, Order.DEPLOY, 0, 22_000, 21_500));
        assertTrue(give(b, Order.DEPLOY, 1, 20_500, 21_500));
        int[] x = {20_500, 22_000, 20_500};
        for (int i = 0; i < 3; i++) {
            b.units.get(i).x = x[i];
            b.units.get(i).y = 21_500;
        }
        return b;
    }

    /** An interceptor comes from the edge for one foe, fires a single missile that also hurts whatever else flies around him, and is gone half a second later. Nobody can touch it. */
    @Test
    void anInterceptorFiresOneMissileAndIsGone() {
        Battle b = heard(-1_500, 10_000);
        b.units.get(0).y = 22_600; // near enough for the radar, and so he is the one
        steps(b, 1);
        assertTrue(b.structures.get(0).sprung);
        assertEquals(5, b.units.size(), "both at once");
        for (Battle.Unit u : b.units.subList(3, 5)) {
            assertEquals(List.of(0, 22_600), List.of(u.x < 1_000 ? 0 : u.x, u.y));
        }
        b.units.get(0).y = 21_500;
        int shot = 0;
        while (b.units.get(0).hp == MANY) {
            steps(b, 1);
            shot++;
        }
        assertTrue(b.units.get(3).x > 9_000 && b.units.get(3).x < 11_100, "from ten tiles away: " + b.units.get(3).x);
        assertEquals(List.of(MANY - 2_000, MANY - 1_000, MANY), b.units.subList(0, 3).stream().map(u -> u.hp).toList(), "after " + shot);
        assertEquals(9_000, b.drones.get(0).hp);
        assertTrue(b.units.subList(3, 5).stream().allMatch(u -> u.alive() && u.hp == u.stat.hp), "nobody has touched them");
        steps(b, 3);
        assertTrue(b.units.subList(3, 5).stream().noneMatch(Battle.Unit::alive));
        steps(b, 60);
        assertEquals(List.of(MANY - 2_000, MANY - 1_000, MANY), b.units.subList(0, 3).stream().map(u -> u.hp).toList(), "only one missile each");
    }

    /** If the one it was sent for has fallen it turns round without a shot. */
    @Test
    void anInterceptorWithoutItsFoeTurnsRound() {
        Battle b = heard(-1_500, 10_000);
        b.units.get(0).y = 22_600;
        steps(b, 1);
        b.units.get(0).hp = 0;
        steps(b, 2);
        assertTrue(b.units.subList(3, 5).stream().noneMatch(Battle.Unit::alive));
        steps(b, 30);
        assertEquals(List.of(MANY, 10_000), List.of(b.units.get(1).hp, b.drones.get(0).hp));
    }

    /** A drone has hitpoints of its own, and falls when a missile takes the last of them. */
    @Test
    void aDroneFallsWhenItsHitpointsAreUsedUp() {
        for (int hp : new int[] {2_001, 2_000}) {
            Battle b = heard(1_200, hp); // the radar hears the drone alone
            steps(b, 40);
            assertTrue(b.structures.get(0).sprung);
            assertEquals(hp > 2_000, b.drones.get(0).up);
            assertEquals(hp - 2_000, b.drones.get(0).hp);
        }
        assertEquals(List.of(13_000, 24_000, 26_000, 29_000), CONTENT.drones.hp.subList(0, 4));
        assertTrue(sent("interceptor", 1, "").intercepts);
        assertEquals(List.of("interceptor"), CONTENT.units.stream().filter(u -> u.intercepts).map(u -> u.id).toList());
    }

    private static BattleRecord airfield(int version, int planes) {
        BattleRecord r = field(3_000);
        r.simVersion = version;
        r.mendTicks = 8;
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        BattleRecord.UnitStat plane = soldier("plane", 10_000, 10);
        plane.flies = true;
        plane.plane = true;
        plane.speed = 780;
        plane.bombs = 1;
        plane.runs = 1;
        plane.extra = new BattleRecord.ExtraStat();
        plane.extra.homeMends = 100;
        r.unitStats.add(plane);
        r.army.add(slot(0, planes));
        return r;
    }

    /** One of them flies, comes home with that many hitpoints and waits for so many steps. */
    private static Battle flown(BattleRecord r, int hp, int waits) {
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_500));
        steps(b, 1);
        b.units.get(0).hp = hp;
        while (!b.units.get(0).gone) {
            steps(b, 1);
        }
        steps(b, waits);
        return b;
    }

    @Test
    void aPlaneIsRepairedWhileItWaits() {
        int[][] cases = {{BEFORE, 800, 4_000}, {NOW, 71, 4_900}, {NOW, 78, 4_900}, {NOW, 79, 5_000}, {NOW, 800, 10_000}};
        for (int[] c : cases) {
            Battle b = flown(airfield(c[0], 1), 4_000, c[1]);
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_500));
            assertEquals(c[2], b.units.get(1).hp, "after " + c[1] + " steps in version " + c[0]);
        }
    }

    @Test
    void ejectionSeatsRepairOnePercentEverySecond() {
        for (int level : new int[] {10, 11, 20}) {
            Village v = BattleTest.attacker(18, Map.of("fighter", 1, "attackheli", 1));
            Village.Piece p = new Village.Piece();
            p.id = v.nextId++;
            p.kind = "m-seats";
            p.level = level;
            p.on = "fighter";
            v.pieces.add(p);
            BattleRecord r = RECORDS.build(v, CONTENT.bots.get(0).layout, "", Map.of(), 5);
            BattleRecord.ExtraStat e = r.unitStats.stream().filter(s -> s.type.equals("fighter")).findFirst().orElseThrow().extra;
            assertEquals(level < 11 ? 0 : 100, e.homeMends, "ten-thousandths each time, on level " + level);
            assertEquals(0, e.mends, "not in the air");
            assertEquals((1_000 + r.tickMs - 1) / r.tickMs, r.mendTicks);
        }
    }

    @Test
    void aPlaneThatAnAllyHasGivenIsUsedUpOnceItHasFlown() {
        for (boolean given : new boolean[] {false, true}) {
            for (int version : new int[] {BEFORE, NOW}) {
                BattleRecord r = airfield(version, 2);
                r.army.get(0).guest = given;
                for (int waits : new int[] {0, 100}) {
                    Battle b = flown(r, 4_000, waits);
                    assertEquals(waits == 0 ? 1 : 2, b.armyLeft[0], "in this battle it can fly again");
                    assertEquals(given && version == NOW ? 1 : 2, b.result().returning[0]);
                }
            }
        }
    }

    @Test
    void givenTransportsLetTheirPeopleOutInDefenceToo() {
        Village home = VillageRulesTest.developed(16);
        if (home.buildings.stream().noneMatch(b -> b.type.equals("alliancegate"))) {
            VillageRulesTest.stand(home, "alliancegate");
        }
        Village.Guest g = new Village.Guest();
        g.unit = "transport";
        g.level = CONTENT.unit("transport").top(16);
        g.count = 1;
        g.from = "somebody";
        home.guests.add(g);
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(home, false));
        edge.hosts = RECORDS.homeHosts(home);
        Village.Building gate = home.buildings.stream().filter(b -> b.type.equals("alliancegate")).findFirst().orElseThrow();
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = RECORDS.build(BattleTest.attacker(16, Map.of("soldier", 20)), RecordBuilder.layoutOf(home), "", Map.of(), 9, edge);
            r.simVersion = version;
            r.unitStats.get(r.army.get(0).stat).hp = MANY;
            Battle b = new Battle(r);
            int most = 0;
            for (int i = 0; i < 1_200 && !b.ended(); i++) {
                for (int away = 3; away < 30 && b.armyLeft[0] > 0; away++) {
                    b.give(new Order(b.tick(), Order.DEPLOY, 0, gate.x * 1_000 + 500, (gate.y + away) * 1_000 + 500));
                    b.give(new Order(b.tick(), Order.DEPLOY, 0, gate.x * 1_000 + 500, Math.max(0, gate.y - away) * 1_000 + 500));
                }
                b.step();
                most = Math.max(most, (int) b.units.stream().filter(u -> u.alive() && u.side == Battle.GUARD && u.stat.type.equals("paratrooper")).count());
            }
            assertTrue(b.units.stream().anyMatch(u -> u.side == Battle.GUARD && u.stat.type.equals("transport")), "it came out");
            assertEquals(version == NOW, most >= 3, most + " paratroopers");
        }
    }

    // ------------------------------------------------------------------ when an army comes home

    /** Once nothing is left that defends the town. Since version 11 not only defenses do, and where nothing does, at least one building has to fall: a wall is none. */
    /** The cannon of a coalition stays where it was put down. A battle goes on while somebody defends, also out of its reach, and it looks again and again whom it can hit. */
    @Test
    void whoeverCannotMoveFightsOnWhenNoBuildingIsLeft() {
        for (int version : new int[] {BattleRecord.DOCUMENTED, BEFORE, NOW}) {
            BattleRecord r = field(300);
            r.simVersion = version;
            r.unitStats.add(soldier("cannon", MANY, 5));
            r.unitStats.get(0).range = 9_000;
            r.unitStats.add(soldier("guard", MANY, 1));
            r.unitStats.add(soldier("scout", MANY, 0));
            r.unitStats.get(0).speed = r.unitStats.get(2).speed = 0;
            r.army.addAll(List.of(slot(0, 1), slot(2, 1)));
            r.structures.add(guarded(1, 25, 25, 1, 3));
            r.structures.get(0).hp = 100;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 1, 30_500, 25_500));
            steps(b, 10);
            assertEquals(4, b.units.size(), "all guards are out");
            assertTrue(give(b, Order.DEPLOY, 0, 17_500, 25_500));
            int without = 0;
            for (; !b.ended(); without += b.structures.get(0).alive() ? 0 : 1) {
                steps(b, 1);
            }
            assertTrue(without > 200, "nothing stands any more, and it goes on in version " + version);
            assertEquals(5, b.units.stream().filter(Battle.Unit::alive).count());
        }
    }

    @Test
    void whoeverIsLeftComesHomeOnceNothingDefendsTheTown() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (boolean castle : new boolean[] {false, true}) {
                BattleRecord r = field(2_000);
                r.simVersion = version;
                r.unitStats.add(soldier("soldier", MANY, 0));
                r.army.add(slot(0, 3));
                for (String kind : List.of("wall", "other", "other")) {
                    r.structures.add(house(r.structures.size() + 1, kind, 20 + 5 * r.structures.size(), 25, 1, MANY));
                }
                r.structures.get(2).defends = castle;
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 25_500, 35_500));
                steps(b, 1);
                List<Integer> home = new ArrayList<>(List.of(b.result().returning[0]));
                for (Battle.Structure s : b.structures) {
                    s.hp = 0;
                    home.add(b.result().returning[0]);
                }
                assertEquals(version == BEFORE ? List.of(3, 3, 3, 3) : castle ? List.of(2, 2, 2, 3) : List.of(2, 2, 3, 3), home);
            }
        }
    }

    @Test
    void theCastleTheStrongholdAndAFinishedColosseumDefendATownAsWell() {
        for (boolean finished : new boolean[] {false, true}) {
            List<Content.PlacedDef> layout = new ArrayList<>();
            for (Content.BuildingDef d : CONTENT.buildings) {
                Content.PlacedDef p = new Content.PlacedDef();
                p.type = d.id;
                p.level = finished ? d.levels.size() : 1;
                layout.add(p);
            }
            BattleRecord r = RECORDS.build(BattleTest.attacker(18, Map.of("soldier", 1)), layout, "", Map.of(), 5);
            List<String> also = r.structures.stream().filter(s -> s.defends && !s.kind.equals("defence")).map(s -> s.type).sorted().toList();
            assertEquals(finished ? List.of("castle", "colosseum", "stronghold") : List.of("castle", "stronghold"), also);
            assertTrue(r.structures.stream().allMatch(s -> s.defends || !s.kind.equals("defence")));
        }
    }

    // ------------------------------------------------------------------ the general in the Pentagon

    /** Who comes near calls him out, but for a plane. When the building falls he comes out whoever has done it. */
    @Test
    void aPlaneDoesNotCallTheGeneralOut() {
        for (String who : List.of("soldier", "helicopter", "plane", "bomber")) {
            BattleRecord r = field(2_000);
            BattleRecord.UnitStat s = soldier(who, MANY, who.equals("bomber") ? MANY : 1);
            s.flies = !who.equals("soldier");
            s.hovers = who.equals("helicopter");
            s.plane = who.equals("plane") || who.equals("bomber");
            s.speed = s.plane ? 780 : 0;
            s.bombs = s.plane ? 1 : 0;
            s.runs = s.bombs;
            s.extra = new BattleRecord.ExtraStat();
            r.unitStats.add(s);
            r.unitStats.add(soldier("general", MANY, 0));
            r.army.add(slot(0, 1));
            r.structures.add(guarded(1, 25, 25, 1, 1));
            r.structures.add(house(2, "other", 5, 25, 1, MANY));
            BattleRecord.GuardGroup g = r.structures.get(0).guards.get(0);
            g.role = "general";
            g.first = 1_000;
            g.aims = "ground+hover";
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 29_500));
            int passed = 0;
            while (b.cameOut(0, 0) == 0 && passed < 300) {
                steps(b, 1);
                passed++;
            }
            assertEquals(who.equals("plane") ? 300 : passed, passed);
            assertEquals(who.equals("plane") ? 0 : 1, b.cameOut(0, 0), who);
            assertEquals(who.equals("bomber"), b.structures.get(0).hp == 0, who);
        }
    }

    /** So much time before each of them, the first one too, and whoever has called them can be gone by then. As long as the door is barred they notice nobody and their time stands still. */
    @Test
    void generalsComeOutOneAfterTheOther() {
        List<Integer> free = whenGeneralsCome(-1);
        assertEquals(List.of(free.get(0), free.get(0) + 10, free.get(0) + 20), free);
        assertEquals(free.stream().map(t -> t + 20).toList(), whenGeneralsCome(0));
        assertEquals(List.of(free.get(0), free.get(0) + 30, free.get(0) + 40), whenGeneralsCome(free.get(0) + 4));
    }

    /** The steps after which three generals come out of a building whose door is barred for twenty steps at some time. */
    private static List<Integer> whenGeneralsCome(int barred) {
        BattleRecord r = field(2_000);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        r.unitStats.add(soldier("soldier", MANY, 0));
        r.unitStats.get(0).speed = 0;
        r.unitStats.add(soldier("general", MANY, 0));
        r.army.add(slot(0, 1));
        List<BattleRecord.GuardGroup> line = r.structures.get(0).guards;
        line.add(new BattleRecord.GuardGroup());
        line.add(new BattleRecord.GuardGroup());
        for (BattleRecord.GuardGroup g : line) {
            g.stat = 1;
            g.count = 1;
            g.role = "general";
            g.reach = 6_000;
            g.first = 1_000;
            g.follows = g == line.get(0) ? 0 : 1;
        }
        r.tactics.add(tactic("bar", 20, 1_000, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
        List<Integer> when = new ArrayList<>();
        while (when.size() < 3 && b.tick() < 200) {
            if (b.tick() == barred) {
                assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
            }
            b.units.get(0).x = when.isEmpty() ? 21_500 : 1_500;
            steps(b, 1);
            for (int seen = 1 + when.size(); seen < b.units.size(); seen++) {
                when.add(b.tick());
            }
        }
        return when;
    }

    /** Generals who have not come out yet do when their building falls, but since version 11 they have lost three tenths of their hitpoints. Out of some buildings everybody else does as well, unhurt. */
    @Test
    void whoeverIsStillInsideComesOutWhenItFalls() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (String role : List.of("general", "donated", "")) {
                for (boolean empties : version == NOW ? new boolean[] {false, true} : new boolean[] {false}) {
                    BattleRecord r = field(500);
                    r.simVersion = version;
                    r.structures.add(guarded(1, 25, 25, 1, 3));
                    r.structures.get(0).hp = 50;
                    r.structures.get(0).empties = empties;
                    r.structures.get(0).guards.get(0).role = role;
                    r.structures.get(0).guards.get(0).first = 50_000;
                    r.unitStats.add(soldier("soldier", MANY, 10));
                    r.unitStats.get(0).prefer = "building";
                    r.unitStats.add(soldier("guard", 1_001, 0));
                    r.army.add(slot(0, 1));
                    Battle b = new Battle(r);
                    assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
                    while (b.structures.get(0).alive()) {
                        steps(b, 1);
                    }
                    r.unitStats.get(0).damage = 0;
                    for (int i = 0; i < 3 && !b.ended(); i++) {
                        b.step();
                    }
                    int left = role.equals("general") && version == NOW ? 700 : 1_001;
                    assertEquals(role.equals("general") || empties ? List.of(left, left, left) : List.of(), b.units.stream().skip(1).map(u -> u.hp).toList(), role + " in version " + version);
                }
            }
        }
    }

    /** One in every step, since version 11: a general, those who come because it has fallen, and last whoever comes along with him; and nobody has won before all of them are out. Before, all at once. */
    @Test
    void whoeverLeavesAFallenBuildingDoesSoOneAfterTheOther() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = field(500);
            r.simVersion = version;
            r.structures.add(guarded(1, 25, 25, 1, 1));
            BattleRecord.StructureStat s = r.structures.get(0);
            s.hp = 50;
            s.guards.get(0).role = "general";
            s.guards.get(0).first = 50_000;
            BattleRecord.GuardGroup along = new BattleRecord.GuardGroup();
            along.stat = 3;
            along.count = 2;
            along.role = "retinue";
            along.first = 100;
            along.every = 100;
            along.follows = 1;
            s.guards.add(along);
            BattleRecord.GuardGroup rising = new BattleRecord.GuardGroup();
            rising.stat = 2;
            rising.count = 2;
            s.avengers.add(rising);
            r.unitStats.add(soldier("soldier", MANY, 10_000));
            r.unitStats.get(0).prefer = "building";
            for (String who : List.of("general", "rising", "along")) {
                r.unitStats.add(soldier(who, 1, 0));
            }
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
            while (b.structures.get(0).alive()) {
                steps(b, 1);
            }
            r.unitStats.get(0).damage = 0;
            List<String> seen = new ArrayList<>();
            while (!b.ended()) {
                seen.add(b.units.stream().skip(1).map(u -> u.stat.type.substring(0, 1)).collect(java.util.stream.Collectors.joining()));
                b.units.stream().skip(1).forEach(u -> u.hp = 0); // nobody who defends is left, but somebody may still be to come
                b.step();
            }
            assertEquals(version == NOW ? List.of("", "g", "gr", "grr", "grra", "grraa") : List.of("grr"), seen);
        }
    }

    /** Whoever comes along with a general is one step behind him; the next general waits for the first one alone; and somebody can stand beside a building as soon as the battle begins. */
    @Test
    void aRetinueComesRightAfterItsGeneral() {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 3, MANY));
        r.structures.add(house(2, "other", 40, 40, 3, MANY));
        r.unitStats.add(soldier("soldier", MANY, 0));
        r.unitStats.get(0).speed = 0;
        String[] line = {"general", "retinue", "general", "retinue"};
        for (int i = 0; i < 4; i++) {
            r.unitStats.add(soldier(line[i] + i, MANY, 0));
            BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
            g.stat = 1 + i;
            g.count = line[i].equals("general") ? 1 : 3;
            g.role = line[i];
            g.reach = 6_000;
            g.first = line[i].equals("general") ? 1_000 : 100;
            g.every = line[i].equals("general") ? 0 : 100;
            g.follows = new int[] {0, 1, 2, 1}[i];
            r.structures.get(0).guards.add(g);
        }
        r.unitStats.add(soldier("beside", MANY, 0));
        BattleRecord.GuardGroup ready = new BattleRecord.GuardGroup();
        ready.stat = 5;
        ready.count = 1;
        ready.ready = true;
        r.structures.get(1).guards.add(ready);
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 21_500, 26_500));
        Map<String, Integer> when = new java.util.TreeMap<>();
        while (b.units.size() < 10 && b.tick() < 100) {
            steps(b, 1);
            b.units.stream().skip(1).forEach(u -> when.merge(u.stat.type, b.tick(), (x, y) -> x));
        }
        int first = when.get("general0");
        assertEquals(Map.of("beside", 1, "general0", first, "retinue1", first + 1, "general2", first + 10, "retinue3", first + 11), when);
        assertEquals(first + 13, b.tick(), "three of them, one in every step");
    }

    /** Museum, Council Chambers, Dock, Alliance Gate and Embassy: nobody aims at them, neither splash nor tactics hurt or stop them, no rally ends there, and a town has fallen when all others have. */
    @Test
    void whatIsNoTargetIsLeftAlone() {
        for (boolean spared : new boolean[] {false, true}) {
            BattleRecord r = field(500);
            r.rallyPause = 1;
            r.structures.add(house(1, "other", 28, 25, 1, 1_000));
            r.structures.add(house(2, "other", 25, 25, 1, 500));
            r.structures.get(1).spared = spared;
            r.unitStats.add(soldier("soldier", MANY, 10));
            r.unitStats.get(0).splash = 5_000;
            r.unitStats.get(0).bombards = true; // it shells whole groups of buildings
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("damage", 100, 4_000, 1));
            r.tactics.add(tactic("lock", 50, 4_000, 1));
            r.tactics.add(tactic("bar", 50, 4_000, 1));
            r.structures.get(1).guards.add(new BattleRecord.GuardGroup());
            r.structures.get(1).guards.get(0).reach = 0;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
            for (int t = 0; t < 3; t++) {
                assertTrue(give(b, Order.INVOKE, t, 25_500, 25_500));
            }
            steps(b, 2);
            Battle.Structure s = b.structures.get(1);
            assertEquals(spared ? List.of(500, true, true) : List.of(400, false, false), List.of(s.hp, s.lockedUntil == 0, s.barredUntil == 0));
            assertTrue(give(b, Order.RALLY, 0, 25_500, 25_500));
            boolean aimed = false;
            while (!b.ended()) {
                b.step();
                aimed |= b.units.get(0).targetKind == Battle.STRUCTURE && b.units.get(0).target == 1;
            }
            assertEquals(!spared, aimed);
            assertEquals(spared ? 500 : 0, s.hp);
            assertEquals(100, b.percent());
            assertTrue(b.tick() < 400, "nobody waits for the last one");
        }
    }

    // ------------------------------------------------------------------ a rally for a detachment alone

    /** Two houses far away from each other. One soldier each belongs to detachment 1 and 2, and one to neither of them. */
    private static BattleRecord called(int version) {
        BattleRecord r = field(2_000);
        r.simVersion = version;
        r.rallyPause = 100;
        r.rallyPauses = new int[] {50, 80};
        r.structures.add(house(1, "other", 5, 25, 1, MANY));
        r.structures.add(house(2, "other", 45, 25, 1, MANY));
        r.unitStats.add(soldier("soldier", MANY, 100));
        r.unitStats.get(0).extra = new BattleRecord.ExtraStat();
        for (int detachment = 0; detachment < 3; detachment++) {
            r.army.add(slot(0, 1));
            r.army.get(detachment).detachment = detachment;
        }
        return r;
    }

    /** Which slots of the army a rally leads somewhere at the moment. */
    private static List<Integer> led(Battle b) {
        return b.units.stream().filter(u -> u.rallying).map(u -> u.slot).sorted().toList();
    }

    /** The slot of the order says which detachment is called. Up to version 10 it says nothing, and there is one rally for everybody. */
    @Test
    void everyDetachmentHasARallyOfItsOwn() {
        for (int version : new int[] {BEFORE, NOW}) {
            boolean now = version == NOW;
            Battle b = new Battle(called(version));
            assertTrue(give(b, Order.DEPLOY, 0, 25_500, 25_500));
            if (now) {
                assertFalse(give(b, Order.RALLY, 1, 45_500, 25_500), "nobody of it is there to hear it");
            }
            assertTrue(give(b, Order.DETACH, 1, 25_500, 25_500));
            assertTrue(give(b, Order.DETACH, 2, 25_500, 25_500));
            steps(b, 1);
            assertTrue(give(b, Order.RALLY, 1, 45_500, 25_500), "it can be called as soon as it is there");
            assertEquals(now ? List.of(1) : List.of(0, 1, 2), led(b));
            assertFalse(give(b, Order.RALLY, 1, 45_500, 25_500), "it needs a pause");
            assertEquals(now, give(b, Order.RALLY, 2, 5_500, 25_500), "each has a clock of its own");
            assertEquals(now ? List.of(1, 2) : List.of(0, 1, 2), led(b));
            assertEquals(now, give(b, Order.RALLY, 0, 45_500, 25_500), "and so has the rally for everybody");
            assertEquals(List.of(0, 1, 2), led(b));
            assertFalse(give(b, Order.RALLY, 3, 45_500, 25_500) || give(b, Order.RALLY, -1, 45_500, 25_500), "there is none with that number");
            List<Integer> ready = new ArrayList<>();
            for (int i = 1; i <= 100; i++) {
                steps(b, 1);
                for (int own = 0; own < 3; own++) {
                    if (give(b, Order.RALLY, own, 45_500, 25_500)) {
                        ready.add(1_000 * own + i);
                    }
                }
            }
            assertEquals(now ? List.of(1_050, 2_080, 100, 1_100) : List.of(100), ready);
        }
    }

    /** What laws promise troops who have been called comes with the rally of their own detachment; before, any rally brought it. */
    @Test
    void whatLawsAddToARallyComesWithTheOwnOne() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (int own = 0; own < 2; own++) {
                BattleRecord r = called(version);
                BattleRecord.ExtraStat law = r.unitStats.get(0).extra;
                law.apartDamage = 20;
                law.ralliedTiles = 3_000;
                law.rallyMends = 10;
                law.rallyMendsFor = 10;
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DETACH, 1, 35_500, 25_500));
                steps(b, 1);
                b.units.get(0).hp = MANY / 2;
                assertTrue(give(b, Order.RALLY, own, 45_500, 25_500));
                steps(b, 60);
                boolean brings = own == 1 || version == BEFORE;
                assertEquals(brings ? MANY * 6 / 10 : MANY / 2, b.units.get(0).hp);
                assertEquals(brings ? 41_500 : 44_500, b.units.get(0).x, 300);
                int before = b.structures.get(1).hp;
                steps(b, 1);
                assertEquals(version == NOW && own == 1 ? 120 : 100, before - b.structures.get(1).hp);
                if (version == NOW && own == 1) {
                    assertTrue(give(b, Order.RALLY, 0, 45_500, 25_500), "whoever is called with all the others");
                    before = b.structures.get(1).hp;
                    steps(b, 1);
                    assertEquals(0, before - b.structures.get(1).hp, "stands too far away now");
                    steps(b, 30);
                    before = b.structures.get(1).hp;
                    steps(b, 1);
                    assertEquals(100, before - b.structures.get(1).hp);
                }
            }
        }
    }

    // ------------------------------------------------------------------ what is added up, and what multiplies all of it

    /** Somebody strikes at the building in the middle, once in every step, and another one shoots back at him. */
    private static BattleRecord duel(int version, int damage) {
        BattleRecord r = field(2_000);
        r.simVersion = version;
        r.markTicks = 20;
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.structures.add(gun(2, 25, 26, MANY, 100));
        r.structures.get(1).period = 100;
        r.unitStats.add(soldier("soldier", MANY, damage));
        r.unitStats.get(0).extra = new BattleRecord.ExtraStat();
        r.unitStats.get(0).prefer = "building";
        r.army.add(slot(0, 1));
        return r;
    }

    private static Battle begun(BattleRecord r, int x) {
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, x, 25_500));
        steps(b, 10);
        return b;
    }

    /** What he loses in one step. */
    private static int shot(Battle b) {
        int before = b.units.get(0).hp;
        steps(b, 1);
        return before - b.units.get(0).hp;
    }

    /** A hundred, as much again from the town, and half of it for the distance are 250 and not 300. Cover belongs to the same sum. */
    @Test
    void whatABattleAddsGoesIntoTheSumOfTheTown() {
        BattleRecord r = duel(NOW, 200);
        BattleRecord.UnitStat s = r.unitStats.get(0);
        s.bare = 100;
        s.grown = 1_000;
        s.range = 3_400;
        s.extra.farDamage = 50;
        s.extra.cover = 30;
        BattleRecord.StructureStat gun = r.structures.get(1);
        gun.damage = 200;
        gun.bare = 100;
        gun.grown = 1_000;
        gun.farDamage = 50;
        assertEquals(250, blow(begun(r, 21_700)));
        assertEquals(220, shot(begun(r, 21_700)));
    }

    /** Whoever is under protection takes a quarter of what is left after all covers; a mark makes every blow harder, however well the building is covered; and no cover helps against tactics. */
    @Test
    void protectionAndMarksMultiply() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = duel(version, 1_000);
            r.unitStats.get(0).extra.cover = 20;
            r.unitStats.get(0).extra.safe = 1_000;
            r.unitStats.get(0).marks = 30;
            r.structures.get(0).cover = 40;
            r.tactics.add(tactic("damage", 1_000, 400, 1));
            Battle b = begun(r, 23_400);
            assertEquals(version == NOW ? 20 : 15, shot(b));
            int each = version == NOW ? 600 * 130 / 100 : 900;
            assertEquals(each, blow(b));
            assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
            assertEquals(each + (version == NOW ? 1_300 : 900), blow(b));
        }
    }

    /** What his munition adds to every blow multiplies what the town and the battle have made of it. */
    @Test
    void someBlowsAreHarderWhateverElseMakesThemStronger() {
        BattleRecord r = duel(NOW, 200);
        r.unitStats.get(0).bare = 100;
        r.unitStats.get(0).grown = 1_000;
        r.unitStats.get(0).extra.harder = 15;
        assertEquals(230, blow(begun(r, 23_400)));
    }

    /** From the research: a law adds 0.2 to the factor against whatever they strike best, and helps against nothing else. */
    @Test
    void withTheirLastStrengthTheyStrikeHarderWhateverTheyStrikeBest() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (int traits = 0; traits < 4; traits++) {
                BattleRecord r = duel(version, 100);
                r.structures.get(0).traits = traits;
                r.unitStats.get(0).against = new int[] {0, 300, 1, 50};
                r.unitStats.get(0).extra.lastDamage = 20;
                Battle b = begun(r, 24_500);
                int usual = new int[] {100, 300, 50, 150}[traits];
                assertEquals(usual, blow(b));
                b.units.get(0).lastUntil = 1_000;
                steps(b, 1);
                assertEquals(version == BEFORE ? usual * 120 / 100 : traits == 0 ? usual : usual + 20, blow(b));
            }
        }
    }

    @Test
    void aReconMarksInTenthsOfAPercent() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = duel(version, 1_000);
            r.unitStats.get(0).marks = 30;
            r.unitStats.get(0).markTenths = 7;
            assertEquals(version == NOW ? 1_307 : 1_300, blow(begun(r, 23_400)));
        }
    }

    /** Beside those who do more damage from three tiles away there are some for whom it takes more than that. */
    @Test
    void someHaveToBeFartherAwayToDoMoreDamage() {
        for (int x : new int[] {20_900, 21_700}) {
            BattleRecord r = duel(NOW, 100);
            r.unitStats.get(0).range = 6_000;
            r.unitStats.get(0).extra.longDamage = 30;
            r.unitStats.get(0).extra.longReach = 4_000;
            r.structures.get(1).longDamage = 40;
            r.structures.get(1).longReach = 4_000;
            boolean far = x < 21_000;
            assertEquals(far ? 130 : 100, blow(begun(r, x)), "from " + x);
            assertEquals(far ? 140 : 100, shot(begun(r, x)), "from " + x);
        }
    }

    /** What he is made to stand counts beside all covers, and only against buildings of that kind. */
    @Test
    void someStandTheShotsOfDefensesBetterThanOthers() {
        for (boolean defense : new boolean[] {false, true}) {
            BattleRecord r = duel(NOW, 1);
            r.unitStats.get(0).spared = new int[] {4, 40};
            r.unitStats.get(0).extra.cover = 20;
            r.structures.get(1).traits = defense ? 1 << 4 : 1 << 3;
            assertEquals(defense ? 48 : 80, shot(begun(r, 23_400)));
        }
    }

    /** The shots of some buildings are made for whoever has a mark: beside all percentages and covers, and only for him. */
    @Test
    void someShotsAreHarderForWhomTheyAreMeant() {
        for (boolean meant : new boolean[] {false, true}) {
            BattleRecord r = duel(NOW, 1);
            r.unitStats.get(0).traits = meant ? 1 << 4 : 1 << 3;
            r.unitStats.get(0).extra.cover = 20;
            r.structures.get(1).damage = 1_000;
            r.structures.get(1).harder = new int[] {4, 5};
            assertEquals(meant ? 804 : 800, shot(begun(r, 23_400)));
        }
    }

    /** From the research: a Redoubt does half a percent more damage to whatever is marked as flying there, and no other building asks for that. A Bomber is not. */
    @Test
    void aRedoubtIsMeantForWhateverFlies() {
        Village town = VillageRulesTest.developed(18);
        VillageRulesTest.stand(town, "redoubt");
        List<String> all = List.of("fighter", "bomber", "transport", "recon", "attackheli", "supportheli", "soldier", "heavytank");
        Map<String, Integer> army = new java.util.TreeMap<>();
        all.forEach(who -> army.put(who, 1));
        BattleRecord r = RECORDS.build(BattleTest.attacker(18, army), RecordBuilder.layoutOf(town), "", Map.of(), 5);
        int flying = CONTENT.traits.indexOf("flying");
        r.structures.forEach(s -> assertEquals(s.type.equals("redoubt") ? List.of(flying, 5) : List.of(), Arrays.stream(s.harder).boxed().toList(), s.type));
        assertEquals(List.of("attackheli", "fighter", "recon", "supportheli", "transport"),
                r.army.stream().map(s -> r.unitStats.get(s.stat)).filter(u -> (u.traits >> flying & 1) != 0).map(u -> u.type).sorted().toList());
        assertEquals(all.size(), r.army.size());
    }

    /** What protects a commander against troops on the ground takes its part of what all covers leave. It helps neither against planes nor against buildings. */
    @Test
    void someStandTheBlowsOfTroopsOnTheGroundBetterThanOthers() {
        for (boolean flies : new boolean[] {false, true}) {
            BattleRecord r = duel(NOW, 0);
            r.unitStats.get(0).speed = 0;
            r.unitStats.get(0).extra.cover = 20;
            r.unitStats.get(0).sparedGround = 10;
            Battle b = begun(r, 23_400);
            assertEquals(80, shot(b));
            r.structures.get(1).damage = 0;
            r.structures.add(guarded(3, 23, 23, 1, 1));
            r.unitStats.add(soldier("guard", MANY, 1_000));
            r.unitStats.get(1).flies = flies;
            b = begun(r, 23_400);
            steps(b, 40);
            assertEquals(flies ? 800 : 720, shot(b));
        }
    }

    // ------------------------------------------------------------------ the time between two blows, and the pace

    /** How many steps go by from one blow at the building in the middle to the next one. */
    private static int between(Battle b) {
        while (blow(b) == 0) { // whatever is left of the time before the first one
        }
        int steps = 1;
        while (blow(b) == 0) {
            steps++;
        }
        return steps;
    }

    /**
     * What he has learned takes a fifth of twenty steps, the distance a tenth and a drone another fifth: that is half of them, and not a little less each time. A tactic, an alarm and a
     * change of sides then take or add their own parts of what is left.
     */
    @Test
    void whatMakesBlowsComeSoonerIsOneSum() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = duel(version, 10);
            BattleRecord.UnitStat s = r.unitStats.get(0);
            s.range = 3_400;
            s.beat = 2_000;
            s.quicker = version == NOW ? 200 : 0;
            s.period = 1_600;
            s.extra.farRate = 10;
            BattleRecord.DirectiveStat faster = directive("own", 1_000);
            faster.rate = 20;
            above(r, 0, 25_000, 25_000, faster);
            Battle b = new Battle(r);
            assertTrue(give(b, Order.FLY, 0, 25_000, 25_000));
            assertTrue(give(b, Order.DEPLOY, 0, 21_700, 25_500));
            Battle.Unit u = b.units.get(0);
            List<Integer> all = new ArrayList<>(List.of(between(b)));
            u.rushRate = 50;
            u.rushUntil = 2_000;
            all.add(between(b));
            u.alarmRate = 20;
            u.alarmUntil = 2_000;
            all.add(between(b));
            u.turnedPace = 50;
            all.add(between(b));
            assertEquals(version == NOW ? List.of(10, 5, 4, 6) : List.of(13, 9, 8, 4), all, "in version " + version);
        }
    }

    /** Nobody strikes more than once in a step, however quick he has become. */
    @Test
    void someTimeIsAlwaysLeftBetweenTwoBlows() {
        BattleRecord r = duel(NOW, 10);
        r.unitStats.get(0).beat = 1_000;
        r.unitStats.get(0).quicker = 1_100;
        Battle b = begun(r, 23_400);
        assertEquals(1, between(b));
        b.units.get(0).turnedPace = 60; // so much more, even of the least there is
        assertEquals(1, between(b));
    }

    /** A rally leaves those who hear it better than others half of the time, and doubles what their blows are worth. */
    @Test
    void whoeverHearsARallyBetterNeedsHalfOfTheTime() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = duel(version, 10);
            r.rallyPause = 100;
            r.rallyFor = 5;
            r.ultraFor = 60;
            r.ultraRate = 50;
            r.ultraDamage = 100;
            r.unitStats.get(0).period = 1_200;
            r.unitStats.get(0).ultra = true;
            Battle b = begun(r, 23_400);
            assertEquals(12, between(b));
            assertTrue(give(b, Order.RALLY, 0, 25_500, 25_500));
            assertEquals(version == NOW ? 6 : 8, between(b));
            steps(b, 80);
            assertEquals(12, between(b), "it is over");
        }
    }

    /** Whatever has called last makes them run: a tactic does not add to a rally. And one that does not make them any faster does not lead them away from where the rally has sent them. */
    @Test
    void theLastCallCounts() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = field(2_000);
            r.simVersion = version;
            r.rallyPause = 100;
            r.rallyFor = 1_000;
            r.rallySpeed = 100;
            r.structures.add(house(1, "other", 45, 25, 1, MANY));
            r.structures.add(house(2, "other", 5, 45, 1, MANY));
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).speed = 100;
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("rush", 50, 5_000, 1));
            r.tactics.add(tactic("rush", 0, 5_000, 1));
            r.tactics.get(0).lasts = 500;
            r.tactics.get(1).lasts = 500;
            r.tactics.get(1).rate = 50;
            for (int slot : new int[] {0, 1}) {
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 5_000, 25_500));
                assertTrue(give(b, Order.RALLY, 0, 45_500, 25_500));
                steps(b, 1); // since version 11 it finds its way first
                assertEquals(2_000, way(b, 0, 10), 100);
                assertTrue(give(b, Order.INVOKE, slot, 9_500, 25_500));
                boolean goesOn = b.units.get(0).targetKind == Battle.STRUCTURE && b.units.get(0).target == 0;
                assertEquals(version == NOW && slot == 1, goesOn, "tactic " + slot + " in version " + version);
                steps(b, 1);
                assertEquals(slot == 1 ? 1_000 : version == NOW ? 750 : 1_250, way(b, 0, 5), 50);
            }
        }
    }

    /** Every change of pace multiplies it, and so does every piece of ground that holds him back; only what has hit him is added up before. And he never comes to a standstill. */
    @Test
    void changesOfPaceMultiply() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = field(2_000);
            r.simVersion = version;
            r.structures.add(house(1, "other", 45, 25, 1, MANY));
            r.structures.add(house(2, "other", 5, 40, 1, MANY));
            r.structures.add(house(3, "other", 5, 10, 1, MANY));
            r.structures.get(1).holds = 50;
            r.structures.get(2).holds = 20;
            r.structures.get(1).holdReach = 60_000;
            r.structures.get(2).holdReach = 60_000;
            r.unitStats.add(soldier("soldier", MANY, 1));
            r.unitStats.get(0).speed = 200;
            r.unitStats.get(0).prefer = "core";
            r.structures.get(0).kind = "core";
            r.unitStats.get(0).extra = new BattleRecord.ExtraStat();
            r.unitStats.get(0).extra.starDash = 50;
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 5_000, 25_500));
            steps(b, 1);
            Battle.Unit u = b.units.get(0);
            u.dashUntil = 2_000;
            u.alarmSpeed = 40;
            u.alarmUntil = 2_000;
            u.slowedUntil = 2_000;
            u.dazedUntil = 2_000;
            for (int[] c : new int[][] {{0, 0, 168, 280}, {30, 20, 84, 180}, {80, 20, 13, 80}}) { // what has hit him, and how far he goes in a step: now, and before
                u.slowed = c[0];
                u.dazed = c[1];
                int each = c[version == NOW ? 2 : 3];
                assertEquals(each, way(b, 0, 10) / 10, 1 + each / 20.0, "in version " + version); // nobody walks in a straight line
            }
        }
    }

    /** Some look around for defenders every three seconds while they are on their way to a building, and the first time as soon as they are there. */
    @Test
    void someLookForDefendersWithTheirFirstStep() {
        for (int version : new int[] {BEFORE, NOW}) {
            BattleRecord r = field(500);
            r.simVersion = version;
            r.structures.add(guarded(1, 25, 25, 1, 1));
            r.unitStats.add(soldier("archer", MANY, 1));
            r.unitStats.get(0).looks = true;
            r.unitStats.get(0).prefer = "building";
            r.unitStats.get(0).range = 3_000;
            r.unitStats.get(0).speed = 100;
            r.unitStats.add(soldier("guard", MANY, 0));
            r.unitStats.get(1).speed = 0;
            r.army.add(slot(0, 2));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 21_000, 25_500)); // the first one brings him out
            while (b.units.size() < 2) {
                steps(b, 1);
            }
            b.units.get(1).x = 20_000;
            b.units.get(1).y = 26_500;
            assertTrue(give(b, Order.DEPLOY, 0, 16_000, 25_500));
            int steps = 0;
            while (b.units.get(2).targetKind != Battle.UNIT) {
                steps(b, 1);
                steps++;
            }
            assertEquals(version == NOW ? 2 : 25, steps, "in version " + version); // in the first step he sets out for the building
        }
    }

    // ------------------------------------------------------------------ second weapons

    private static BattleRecord.WeaponStat arm(int damage, int period, int range, int splash) {
        BattleRecord.WeaponStat w = new BattleRecord.WeaponStat();
        w.type = "bazooka";
        w.damage = damage;
        w.period = period;
        w.range = range;
        w.flight = 1;
        w.splash = splash;
        return w;
    }

    /** A helicopter has a gun, and for buildings it has rockets: they reach farther, come less often, and hurt defenders beside the building, but no other building. */
    @Test
    void rocketsAreForBuildingsAndTheGunIsForEverybodyElse() {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.structures.add(house(2, "other", 25, 26, 1, MANY));
        r.structures.get(0).traits = 1 << 4;
        r.unitStats.add(soldier("heli", MANY, 10));
        r.unitStats.get(0).flies = true;
        r.unitStats.get(0).range = 4_000;
        r.unitStats.get(0).rockets = arm(100, 1_000, 5_000, 2_000);
        r.unitStats.get(0).rockets.against = new int[] {4, 500};
        r.unitStats.get(0).pinSpeed = 40;
        r.unitStats.get(0).pinFor = 20;
        r.unitStats.get(0).prefer = "building";
        r.unitStats.add(soldier("guard", MANY, 0));
        r.unitStats.get(1).speed = 0;
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 15_000, 25_500));
        while (blow(b) == 0) { // until the first rocket has come down
        }
        assertEquals(5_000, 25_000 - b.units.get(0).x, 260, "as far as rockets reach");
        assertEquals(List.of(MANY - 500, MANY), b.structures.stream().map(s -> s.hp).toList());
        assertEquals(10, between(b));

        r.structures.add(guarded(3, 25, 24, 1, 1));
        b = new Battle(r);
        b.watched = true;
        assertTrue(give(b, Order.DEPLOY, 0, 21_000, 25_500));
        while (b.units.size() < 2) {
            steps(b, 1);
        }
        b.units.get(1).x = 24_500; // a tile from the middle of the house that is meant
        b.units.get(1).y = 25_500;
        java.util.Set<String> shots = new java.util.TreeSet<>();
        while (shots.isEmpty() || b.units.get(1).hp == MANY) {
            steps(b, 1);
            b.events.stream().filter(e -> e.kind == BattleEventKind.STRIKE).forEach(e -> shots.add(e.type + " " + e.amount));
        }
        assertEquals(java.util.Set.of("bazooka 2000"), shots, "what is seen: a rocket, and how wide it goes off");
        assertEquals(MANY - 50, b.units.get(1).hp, "half of it for whoever stands half as far away as it goes off, and a defender is no building");
        assertEquals(40, b.units.get(1).pinnedSpeed, "but it pins him down like the gun");
        b.units.get(0).targetKind = Battle.UNIT;
        b.units.get(0).target = 1;
        b.units.get(0).markX = 24_500;
        b.units.get(0).markY = 25_500;
        b.units.get(0).cooldown = 0;
        steps(b, 3);
        int before = b.units.get(1).hp;
        steps(b, 5);
        assertEquals(before - 50, b.units.get(1).hp, "the gun: one shot in every step");
    }

    /** The cannon of the Eradicator has a clock of its own: it fires on the way there and between two bursts of flame, it hits only what it aims at, and it does not make anybody slower. */
    @Test
    void aCannonFiresBesideTheUsualWeapon() {
        BattleRecord r = field(2_000);
        r.structures.add(house(1, "other", 25, 25, 1, MANY));
        r.structures.add(house(2, "other", 25, 26, 1, MANY));
        BattleRecord.UnitStat s = soldier("eradicator", MANY, 10);
        s.range = 1_000;
        s.speed = 100;
        s.period = 1_000;
        s.cannon = arm(1_000, 2_000, 7_000, 0);
        r.unitStats.add(s);
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 15_000, 25_500));
        assertEquals(20, between(b));
        assertTrue(b.units.get(0).x > 18_000 && b.units.get(0).x < 21_000, "on the way: " + b.units.get(0).x);
        while (b.units.get(0).x < 23_900) {
            steps(b, 1);
        }
        steps(b, 20);
        int before = b.structures.get(0).hp;
        steps(b, 200);
        assertEquals(20 * 10 + 10 * 1_000, before - b.structures.get(0).hp, "and neither waits for the other");
        assertEquals(MANY, b.structures.get(1).hp);
        s.quicker = 500; // whatever makes the one come sooner does the same for the other
        s.beat = 1_000;
        b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 15_000, 25_500));
        assertEquals(10, between(b));
    }

    /** It goes off at the wall he has chosen, but no longer once he has turned to a defender. */
    @Test
    void theCannonTurnsWithHim() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        for (int y = 0; y < r.gridSize; y++) {
            r.structures.add(house(2 + y, "wall", 22, y, 1, MANY));
        }
        BattleRecord.UnitStat s = soldier("eradicator", MANY, 10);
        s.range = 1_000;
        s.speed = 100;
        s.cannon = arm(1_000, 1_000, 7_000, 0);
        r.unitStats.add(s);
        r.unitStats.add(soldier("guard", MANY, 0));
        r.unitStats.get(1).speed = 0;
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 17_000, 25_500));
        Battle.Unit he = b.units.get(0);
        while (b.units.size() < 2) {
            steps(b, 1);
        }
        Battle.Structure wall = b.structures.get(he.breaks - 1);
        assertTrue(wall.stat.kind.equals("wall") && wall.hp < MANY, "on his way there already");
        b.units.get(1).x = he.x + 500;
        b.units.get(1).y = he.y;
        turn(b, 0, 1);
        he.way = null;
        steps(b, 2); // what is still in the air
        int left = wall.hp;
        steps(b, 40);
        assertEquals(left, wall.hp);
        assertEquals(4 * 1_000 + 42 * 10, MANY - b.units.get(1).hp, 1_010);
    }

    /** Whoever is slowed and pinned down by the flames is neither by the cannon. */
    @Test
    void onlyTheFlamesSlow() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 1, 1));
        BattleRecord.UnitStat s = soldier("eradicator", MANY, 10);
        s.speed = 0;
        s.cannon = arm(1_000, 2_000, 7_000, 0);
        s.extra = new BattleRecord.ExtraStat();
        s.extra.slows = 30;
        s.extra.slowsFor = 20;
        s.pinSpeed = 40;
        s.pinFor = 20;
        r.unitStats.add(s);
        r.unitStats.add(soldier("guard", MANY, 0));
        r.unitStats.get(1).speed = 1;
        r.army.add(slot(0, 1));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 21_000, 25_500));
        while (b.units.size() < 2 || b.units.get(1).hp == MANY) {
            steps(b, 1);
        }
        assertEquals(List.of(MANY - 1_000, 0, 0), List.of(b.units.get(1).hp, b.units.get(1).slowed, b.units.get(1).pinnedSpeed));
        b.units.get(1).x = 21_500;
        b.units.get(1).y = 25_500;
        steps(b, 5);
        assertEquals(List.of(30, 40), List.of(b.units.get(1).slowed, b.units.get(1).pinnedSpeed));
    }

    // ------------------------------------------------------------------ what only one general can do

    /** Two tanks join him, and for a hundred steps whoever is within six tiles needs 15 percent less time between two blows. */
    private static BattleRecord.TacticSlot art(int tank, int again) {
        BattleRecord.TacticSlot s = tactic("rush", 0, 6_000, 1);
        s.rate = 85;
        s.lasts = 100;
        s.also = tank;
        s.alsoCount = 2;
        s.again = again;
        return s;
    }

    /** He has to be there for it, and he does it where he is, wherever somebody has tapped: once in a battle, or again after a while. What he has called stays when he has fallen, and that is the end of it. */
    @Test
    void aGeneralDoesItOnceHeIsThereAndUntilHeFalls() {
        for (int again : new int[] {0, 300}) {
            for (int away : new int[] {5_000, 7_000}) {
                BattleRecord r = field(2_000);
                r.structures.add(house(1, "other", 25, 25, 1, MANY));
                r.unitStats.add(soldier("general", MANY, 0));
                r.unitStats.get(0).speed = 0;
                r.unitStats.add(soldier("soldier", MANY, 10));
                r.unitStats.get(1).period = 2_000;
                r.unitStats.add(soldier("tank", MANY, 0));
                r.unitStats.get(2).speed = 0;
                r.army.add(slot(1, 1));
                r.army.add(slot(0, 1));
                r.tactics.add(art(2, again));
                r.tactics.get(0).by = 1;
                Battle b = new Battle(r);
                assertTrue(give(b, Order.DEPLOY, 0, 23_400, 25_500));
                steps(b, 10);
                assertFalse(give(b, Order.INVOKE, 0, 25_500, 25_500), "he has not come yet");
                assertTrue(give(b, Order.DEPLOY, 1, 24_500 - away, 25_500));
                assertEquals(20, between(b));
                assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
                int first = b.tick();
                assertFalse(give(b, Order.INVOKE, 0, 25_500, 25_500), "one after the other");
                steps(b, 1);
                assertEquals(List.of("tank 24100 0", "tank 24900 0"), b.units.stream().skip(2).map(u -> u.stat.type + " " + (u.x + away) + " " + u.side).toList(), "beside him");
                assertEquals(away == 5_000 ? 17 : 20, between(b));
                steps(b, 100);
                assertEquals(20, between(b), "it is over");
                steps(b, first + 299 - b.tick());
                assertFalse(give(b, Order.INVOKE, 0, 25_500, 25_500));
                steps(b, 1);
                assertEquals(again > 0, give(b, Order.INVOKE, 0, 25_500, 25_500));
                steps(b, 300);
                assertEquals(again > 0 ? 6 : 4, b.units.size());
                b.units.get(1).hp = 0;
                assertFalse(give(b, Order.INVOKE, 0, 25_500, 25_500), "it ends with him");
                b.units.forEach(u -> u.hp = 0);
                for (int i = 0; i < 10; i++) {
                    b.step();
                }
                assertTrue(b.ended(), "nobody is left who could do anything");
            }
        }
    }

    /** Who defends does not wait for an order: the first time so long after he has come, and then as often as he can. */
    @Test
    void aGeneralWhoDefendsDoesItByHimself() {
        for (int again : new int[] {0, 200}) {
            BattleRecord r = field(2_000);
            r.structures.add(guarded(1, 25, 25, 1, 1));
            r.unitStats.add(soldier("soldier", MANY, 0));
            r.unitStats.add(soldier("general", MANY, 0));
            r.unitStats.add(soldier("tank", MANY, 0));
            r.unitStats.forEach(s -> s.speed = 0);
            r.unitStats.get(1).art = art(2, again);
            r.unitStats.get(1).art.waits = 50;
            r.army.add(slot(0, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
            while (b.units.size() < 2) {
                steps(b, 1);
            }
            int came = b.tick();
            List<Integer> when = new ArrayList<>();
            for (int seen = 2; b.tick() < came + 500; seen = b.units.size()) {
                steps(b, 1);
                if (b.units.size() > seen) {
                    when.add(b.tick() - came);
                }
            }
            assertEquals(again == 0 ? List.of(50) : List.of(50, 250, 450), when);
            assertTrue(b.units.stream().skip(1).allMatch(u -> u.side == Battle.GUARD));
            assertEquals(List.of(0, 85), List.of(b.units.get(0).rushRate, b.units.get(1).rushRate), "only his own side");
        }
    }

    /** Whatever drives everybody on around a place leaves out those who fly by and those who are only made of wood. */
    @Test
    void nothingDrivesPlanesAndDecoysOn() {
        for (String who : List.of("soldier", "decoysoldier", "fighter")) {
            BattleRecord r = duel(NOW, 1);
            r.unitStats.get(0).type = who;
            r.unitStats.get(0).speed = 100;
            r.unitStats.get(0).plane = who.equals("fighter");
            r.unitStats.get(0).flies = who.equals("fighter");
            r.tactics.add(tactic("rush", 0, 60_000, 1));
            r.tactics.get(0).rate = 50;
            r.tactics.get(0).lasts = 100;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 15_500, 25_500));
            steps(b, 2);
            assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
            steps(b, 1);
            assertEquals(who.equals("soldier") ? 50 : 0, b.units.get(0).rushRate, who);
        }
    }

    // ------------------------------------------------------------------ a helicopter that brings others

    /**
     * Nobody can land within four tiles of a house and of the wall in front of it. A helicopter with room for fifteen, soldiers who need four of it, a general, somebody who flies himself, a
     * soldier who was sent by an ally, and one who needs three.
     */
    private static BattleRecord landing() {
        BattleRecord r = field(2_000);
        r.deployGap = 4_000;
        r.structures.add(house(1, "other", 24, 24, 3, MANY));
        r.structures.add(house(2, "wall", 25, 28, 1, MANY));
        for (String who : List.of("supportheli", "soldier", "general", "attackheli", "guest", "scout")) {
            BattleRecord.UnitStat s = soldier(who, MANY, 100);
            s.speed = 0;
            s.space = who.equals("scout") ? 3 : 4;
            s.leads = who.equals("general");
            s.flies = who.endsWith("heli");
            r.army.add(slot(r.unitStats.size(), 9));
            r.army.get(r.army.size() - 1).guest = who.equals("guest");
            r.unitStats.add(s);
        }
        BattleRecord.UnitStat heli = r.unitStats.get(0);
        heli.speed = 250;
        heli.range = 3_000;
        heli.heals = true;
        heli.brings = 15;
        heli.drops = 6_000;
        return r;
    }

    /** It comes in from the edge, over closed ground too, leaves everybody below it alone until it is where it was sent, and heals from there on. In older records it is there at once. */
    @Test
    void aHelicopterHealsOnceItIsWhereItWasSent() {
        Battle b = new Battle(landing());
        assertTrue(give(b, Order.DEPLOY, 1, 25_500, 45_500));
        assertTrue(give(b, Order.DEPLOY, 0, 25_500, 29_500));
        Battle.Unit hurt = b.units.get(0);
        Battle.Unit heli = b.units.get(1);
        hurt.hp = MANY / 2;
        assertEquals(53_999, heli.y);
        while (heli.y > 30_700) {
            assertEquals(MANY / 2, hurt.hp);
            steps(b, 1);
        }
        steps(b, 100);
        assertTrue(hurt.hp > MANY / 2);

        BattleRecord old = landing();
        old.unitStats.get(0).brings = 0;
        b = new Battle(old);
        assertFalse(give(b, Order.DEPLOY, 0, 25_500, 29_500));
        assertTrue(give(b, Order.DEPLOY, 0, 25_500, 34_500));
        assertEquals(34_500, b.units.get(0).y);
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 29_500), "nobody gets down from it");
    }

    /** Within six tiles of it others get down where nobody could land by himself, but neither on a wall nor on a roof, until there is no room left for the next one. */
    @Test
    void othersGetDownFromAHelicopter() {
        Battle b = new Battle(landing());
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 29_500));
        assertTrue(give(b, Order.DEPLOY, 0, 25_500, 33_500));
        Battle.Unit heli = b.units.get(0);
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 29_500), "it is still too far away");
        heli.y = 33_500;
        for (int slot = 2; slot <= 4; slot++) {
            assertFalse(give(b, Order.DEPLOY, slot, 25_500, 29_500), b.record.unitStats.get(slot).type);
        }
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 28_500), "a wall");
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 27_400), "more than six tiles away");
        heli.hp = 0;
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 29_500), "it has fallen");
        heli.hp = MANY;
        assertTrue(give(b, Order.DEPLOY, 1, 25_500, 34_500), "whoever can land by himself takes none of its room");
        assertEquals(0, heli.brought);
        assertTrue(give(b, Order.DEPLOY, 1, 25_500, 29_500));
        assertTrue(give(b, Order.DEPLOY, 1, 25_500, 27_500));
        heli.y = 31_500;
        assertTrue(give(b, Order.DEPLOY, 1, 24_400, 26_400), "a roof");
        assertEquals(List.of("25500 34500", "25500 29500", "25500 27500", "23500 26500"), b.units.stream().skip(1).map(u -> u.x + " " + u.y).toList());
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 29_500), "three are left of its room");
        assertTrue(b.bringsMore(heli));
        assertTrue(give(b, Order.DEPLOY, 5, 25_500, 29_500));
        assertFalse(give(b, Order.DEPLOY, 5, 25_500, 29_500));
        assertFalse(b.bringsMore(heli));
        assertEquals(List.of(5, 8), List.of(b.armyLeft[1], b.armyLeft[5]));
    }

    /** What the town has not cleared is closed for whoever comes in from the edge as well, and nobody gets down there. */
    @Test
    void nobodyFliesToLandThatTheTownHasNotCleared() {
        BattleRecord r = landing();
        r.plot = 6;
        r.margin = 3;
        r.land = new int[] {3 * 8 + 3}; // 21 to 27, and there is room on three tiles around it
        r.unitStats.get(3).plane = true;
        Battle b = new Battle(r);
        for (int slot : new int[] {0, 3}) {
            assertFalse(give(b, Order.DEPLOY, slot, 25_500, 30_500));
            assertTrue(give(b, Order.DEPLOY, slot, 25_500, 29_500));
        }
        b.units.get(0).y = 29_500;
        assertFalse(give(b, Order.DEPLOY, 1, 25_500, 30_500));
        assertTrue(give(b, Order.DEPLOY, 1, 25_500, 29_500));
    }

    // ------------------------------------------------------------------ what only some have learned

    @Test
    void aMissileIsNotReadyAtOnce() {
        BattleRecord r = duel(NOW, 1);
        r.tactics.add(tactic("damage", 100, 400, 1));
        r.tactics.get(0).waits = 20;
        Battle b = begun(r, 23_400);
        steps(b, 9);
        assertFalse(give(b, Order.INVOKE, 0, 25_500, 25_500));
        assertEquals(1, b.tacticsLeft[0], "it is not used up");
        steps(b, 1);
        assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
    }

    /** A munition keeps the defenders of a building loyal while they come out. After that they are turned like all others. */
    @Test
    void whoeverHasJustComeOutIsLoyalForAWhile() {
        for (int age : new int[] {5, 45, 55}) {
            BattleRecord r = field(500);
            r.structures.add(guarded(1, 25, 25, 1, 1));
            r.unitStats.add(soldier("soldier", MANY, 0));
            r.unitStats.add(soldier("guard", MANY, 0));
            r.unitStats.get(1).loyalFor = 50;
            r.army.add(slot(0, 1));
            r.tactics.add(tactic("turn", 40, 10_000, 1));
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 21_500, 25_500));
            while (b.units.size() < 2) {
                steps(b, 1);
            }
            steps(b, age - 1);
            assertTrue(give(b, Order.INVOKE, 0, 25_500, 25_500));
            steps(b, 2);
            assertEquals(age > 50 ? Battle.ATTACKER : Battle.GUARD, b.units.get(1).side, "after " + age + " steps");
        }
    }

    /** Whoever a building has hit is slower for a moment, beside whatever else slows him; but nothing slows some. */
    @Test
    void aShotCanSlowWhomeverItHits() {
        for (boolean steady : new boolean[] {false, true}) {
            BattleRecord r = duel(NOW, 1);
            r.structures.get(1).range = 40_000;
            r.structures.get(1).slows = 20;
            r.structures.get(1).slowsFor = 8;
            r.unitStats.get(0).steady = steady;
            r.unitStats.get(0).rooted = !steady; // whom no blow throws back feels it like the others
            Battle b = begun(r, 5_000);
            assertEquals(steady ? 2_500 : 2_000, way(b, 0, 10), 60);
            b.units.get(0).slowed = 40;
            b.units.get(0).slowedUntil = 1_000;
            assertEquals(steady ? 2_500 : 1_000, way(b, 0, 10), 60);
        }
    }

    /** One of them is struck down from afar, two others stand by: a house and whoever is far enough away feel nothing, and covers are of no use. */
    @Test
    void whoeverFallsCanTakeOthersAlong() {
        BattleRecord r = field(500);
        r.structures.add(guarded(1, 25, 25, 2, 1));
        r.unitStats.add(soldier("striker", MANY, 1_000));
        r.unitStats.get(0).range = 3_400;
        r.unitStats.add(soldier("soldier", MANY, 0));
        r.unitStats.get(1).extra = new BattleRecord.ExtraStat();
        r.unitStats.get(1).extra.cover = 50;
        r.unitStats.add(soldier("guard", 1, 0));
        r.unitStats.get(2).extra = new BattleRecord.ExtraStat();
        r.unitStats.get(2).extra.blast = 500;
        r.unitStats.get(2).extra.blastReach = 2_000;
        r.unitStats.forEach(s -> s.speed = 0);
        r.army.add(slot(0, 1));
        r.army.add(slot(1, 2));
        Battle b = new Battle(r);
        assertTrue(give(b, Order.DEPLOY, 0, 20_500, 25_500));
        assertTrue(give(b, Order.DEPLOY, 1, 23_000, 26_900));
        assertTrue(give(b, Order.DEPLOY, 1, 23_000, 27_700));
        while (b.units.size() < 4) {
            steps(b, 1);
        }
        assertEquals(1, b.units.get(3).hp);
        b.units.get(3).x = 23_000;
        b.units.get(3).y = 25_500;
        steps(b, 30);
        assertEquals(List.of(MANY, MANY - 500, MANY, 0), b.units.stream().map(u -> u.hp).toList());
        assertEquals(MANY, b.structures.get(0).hp);
    }

    /** The first blow on a wall counts by so much, and once more for all walls around it; the better ones hurt everything there, but like any other blow. After that a wall takes what his level says, alone. */
    @Test
    void onlyTheFirstBlowOnAWallIsACharge() {
        for (boolean better : new boolean[] {false, true}) {
            BattleRecord r = town(NOW, 23, 23, "WWWWW", "W...W", "W#..W", "W...W", "WWWWW");
            r.structures.stream().filter(s -> s.kind.equals("wall")).forEach(s -> s.traits = 1 << 3);
            BattleRecord.UnitStat ram = r.unitStats.get(0);
            ram.damage = 100;
            ram.speed = 250;
            ram.period = 2_000;
            ram.rams = true;
            ram.against = new int[] {3, 700};
            ram.charge = better ? 1_000 : 0;
            ram.chargeReach = 1_500;
            ram.chargeAll = better;
            Battle b = new Battle(r);
            assertTrue(give(b, Order.DEPLOY, 0, 18_500, 25_500));
            Battle.Structure wall = b.structures.stream().filter(s -> s.stat.x == 23 && s.stat.y == 25).findFirst().orElseThrow();
            while (wall.hp == MANY) {
                steps(b, 1);
            }
            int blow = better ? 1_000 : 100;
            for (Battle.Structure s : b.structures) {
                boolean house = s.stat.kind.equals("other");
                assertEquals(s == wall ? 14 * blow : house ? better ? blow : 0 : s.stat.x == 23 ? 7 * blow : 0, MANY - s.hp, s.stat.x + "," + s.stat.y);
            }
            int all = b.structures.stream().mapToInt(s -> s.hp).sum();
            int before = wall.hp;
            while (wall.hp == before) {
                steps(b, 1);
            }
            assertEquals(blow, before - wall.hp);
            assertEquals(blow, all - b.structures.stream().mapToInt(s -> s.hp).sum());
        }
    }

    /** Whoever has more than 99 percent of his hitpoints left has not been hurt. */
    @Test
    void aScratchIsNoWound() {
        for (int version : new int[] {BEFORE, NOW}) {
            for (int hp : new int[] {990, 991, 999}) {
                BattleRecord r = duel(version, 1);
                r.unitStats.get(0).general = true;
                r.unitStats.get(0).hp = 1_000;
                r.structures.get(1).damage = 0;
                Battle b = begun(r, 23_400);
                b.units.get(0).hp = hp;
                assertEquals(version == NOW && hp > 990 ? 100 : 99, b.result().leaders[0], hp + " of 1000 in version " + version);
            }
        }
    }
}
