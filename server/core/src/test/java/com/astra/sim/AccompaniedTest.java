package com.astra.sim;

import static com.astra.sim.BattleTest.CONTENT;
import static com.astra.sim.BattleTest.RECORDS;
import static com.astra.sim.BattleTest.RULES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRulesTest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Whoever is said to come along does come along: since version 10. */
class AccompaniedTest {
    private static final int NEVER_FALLS = 1_000_000_000;

    private static Content.PlacedDef at(String type, int x, int y) {
        Content.PlacedDef p = new Content.PlacedDef();
        p.type = type;
        p.level = CONTENT.building(type).levels.size();
        p.x = x;
        p.y = y;
        return p;
    }

    private static RecordBuilder.Edge edge(Village defender) {
        return new RecordBuilder.Edge().with(RULES.growth.shieldOf(defender, false));
    }

    private static Village attacker(String item) {
        Village v = BattleTest.attacker(18, Map.of(item, 1));
        v.fuelled = false;
        v.detachments.clear();
        v.commanders.clear();
        return v;
    }

    private static void carry(Village v, String munition, int level, String who) {
        Village.Piece p = new Village.Piece();
        p.id = v.nextId++;
        p.kind = munition;
        p.level = level;
        p.on = who;
        v.pieces.add(p);
    }

    /** One against this building, and nobody else does anything. */
    private static BattleRecord alone(Village attacker, Village defender, RecordBuilder.Edge edge, String type) {
        BattleRecord r = RECORDS.build(attacker, new ArrayList<>(List.of(at("towncenter", 5, 5), at(type, 25, 25))), "", Map.of(), 5, edge);
        for (BattleRecord.StructureStat s : r.structures) {
            if (!s.type.equals(type)) {
                s.damage = 0;
                s.guards.clear();
                s.endless = 0;
            }
        }
        for (BattleRecord.ArmySlot slot : r.army) {
            r.unitStats.get(slot.stat).hp = NEVER_FALLS;
            r.unitStats.get(slot.stat).damage = 0;
        }
        return r;
    }

    private static Map<String, Integer> count(Battle b, int side) {
        Map<String, Integer> all = new TreeMap<>();
        b.units.stream().filter(u -> u.side == side).forEach(u -> all.merge(u.stat.type, 1, Integer::sum));
        return all;
    }

    @Test
    void anArmyComesWithEverybodyItsNamePromises() {
        int armies = 0;
        for (Content.TacticDef t : CONTENT.tactics) {
            if (t.crew.isEmpty()) {
                continue;
            }
            armies++;
            Map<String, Integer> told = new TreeMap<>(Map.of(t.unit, t.amounts.get(0)));
            t.crew.forEach(c -> told.merge(c.unit, c.count, Integer::sum));
            BattleRecord r = RECORDS.build(attacker(t.id), List.of(at("towncenter", 25, 25)), "", Map.of(), 5, edge(new Village()));
            Battle b = new Battle(r);
            assertTrue(b.give(new Order(0, Order.INVOKE, 0, 5_000, 5_000)), t.id);
            b.step();
            assertEquals(told, count(b, Battle.ATTACKER), t.id);
            Village base = VillageRulesTest.developed(18);
            Map<String, Integer> sent = new TreeMap<>();
            RECORDS.hosts(base, 0, List.of(), Map.of(t.id, 2)).stream().filter(h -> h.from.equals("stronghold")).forEach(h -> sent.merge(h.unit, h.count, Integer::sum));
            told.replaceAll((who, n) -> 2 * n);
            assertEquals(told, sent, t.id + ", given to an ally");
        }
        assertEquals(34, armies);
    }

    @Test
    void aShotThatBurstsStillHitsItsTargetInFull() {
        Village v = attacker("soldier");
        v.stock.put("soldier", 2);
        int[] first = new int[2];
        int[] second = new int[2];
        for (int blasts = 0; blasts < 2; blasts++) {
            RecordBuilder.Edge e = edge(new Village());
            e.shield.add("blasts:snipertower", 10 * blasts);
            BattleRecord r = alone(v, new Village(), e, "snipertower");
            Battle b = new Battle(r);
            assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 13_000, 26_000)));
            assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 13_000, 26_400)));
            while (b.units.size() < 2 || b.units.get(0).hp + b.units.get(1).hp == 2 * NEVER_FALLS) {
                b.step();
            }
            int one = NEVER_FALLS - b.units.get(0).hp;
            int other = NEVER_FALLS - b.units.get(1).hp;
            first[blasts] = Math.max(one, other);
            second[blasts] = Math.min(one, other);
        }
        assertTrue(first[0] > 0);
        assertEquals(first[0], first[1], "whoever it was meant for");
        assertEquals(0, second[0]);
        assertTrue(second[1] > 0 && second[1] < first[1], second[1] + " for the other one");
    }

    @Test
    void theRetinueOfTheGeneralsLearnsToHandleMachineGuns() {
        Object[][] cases = {{"alexander", 1, 0, 0, List.of()}, {"alexander", 1, 1, 0, List.of()}, {"alexander", 1, 2, 1, List.of("3 defender 5")}, {"alexander", 20, 2, 1, List.of("3 defender 7")},
                {"alexander", 21, 2, 1, List.of("3 defender 8")}, {"suntzu", 20, 2, 1, List.of("3 defender 8")}, {"alexander", 120, 2, 1, List.of("3 defender 26")}, {"alexander", 1, 2, 2, List.of("2 specops 1")},
                {"suntzu", 20, 2, 2, List.of("2 specops 2")}, {"zhukov", 120, 2, 2, List.of("2 specops 21")}, {"", 0, 2, 2, List.of()}};
        for (Object[] c : cases) {
            Village v = VillageRulesTest.developed(18);
            v.generals.clear();
            v.learned.put("tech-leadership", (int) c[2]);
            v.learned.put("tech-command", (int) c[3]);
            if (!c[0].equals("")) {
                v.generals.put((String) c[0], new Village.General());
                v.generals.get(c[0]).trained = true;
                v.generals.get(c[0]).level = (int) c[1];
            }
            VillageRulesTest.stand(v, "pentagon");
            RecordBuilder.Edge e = edge(v);
            e.hosts = RECORDS.homeHosts(v);
            for (String from : List.of("castle", "pentagon")) { // wherever he comes from
                e.hosts.stream().filter(h -> h.unit.equals(c[0])).forEach(h -> h.from = from);
                BattleRecord r = RECORDS.build(attacker("soldier"), RecordBuilder.layoutOf(v), "", Map.of(), 5, e);
                List<BattleRecord.GuardGroup> guards = r.structures.stream().filter(s -> s.type.equals(from)).findFirst().orElseThrow().guards;
                assertEquals(c[4], guards.stream().filter(g -> !g.role.equals("general")).map(g -> g.count + " " + r.unitStats.get(g.stat).type + " " + r.unitStats.get(g.stat).level).toList(), Arrays.toString(c));
                guards.stream().skip(1).forEach(g -> assertEquals(List.of("retinue", 1, 100, 100), List.of(g.role, g.follows, g.first, g.every)));
            }
        }
    }

    @Test
    void aGunnerGetsOutOfTheCarrierBesideTheOthers() {
        List<Map<String, Integer>> seen = new ArrayList<>();
        for (int[] how : new int[][] {{19, 10}, {20, 10}, {20, 9}}) {
            Village v = attacker("apc");
            carry(v, "m-radio", how[0], "apc");
            BattleRecord r = RECORDS.build(v, List.of(at("towncenter", 25, 25)), "", Map.of(), 5, edge(new Village()));
            r.simVersion = how[1];
            Battle b = new Battle(r);
            assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 25_000, 5_000)));
            for (int i = 0; i < 300; i++) {
                b.step();
            }
            seen.add(count(b, Battle.ATTACKER));
        }
        assertEquals(seen.get(0), seen.get(2), "in an older battle nobody did");
        Map<String, Integer> more = new TreeMap<>(seen.get(0));
        more.put("machinegun", 1);
        assertEquals(more, seen.get(1));
    }

    @Test
    void gunnersAndDecoysOfABuildingTakeNobodysPlace() {
        for (String house : List.of("bunker", "garrison", "rocketarsenal")) {
            for (String munition : List.of("m-radio", "m-alert")) {
                List<Integer> own = new ArrayList<>();
                List<Integer> others = new ArrayList<>();
                for (int level = 19; level <= 20; level++) {
                    Village v = VillageRulesTest.developed(18);
                    carry(v, munition, level, house);
                    BattleRecord r = alone(attacker("soldier"), v, edge(v), house);
                    Battle b = new Battle(r);
                    assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 24_000, 29_500)));
                    int seen = 0;
                    int came = 0;
                    int along = 0;
                    while (b.tick() < 1_300) {
                        b.step();
                        for (; seen < b.units.size(); seen++) { // everybody falls at once, so that nothing holds up the next wave
                            Battle.Unit u = b.units.get(seen);
                            boolean joins = u.stat.type.equals("machinegun") || u.stat.type.equals("decoysoldier");
                            came += u.side == Battle.GUARD && !joins ? 1 : 0;
                            along += u.side == Battle.GUARD && joins ? 1 : 0;
                            u.hp = u.side == Battle.GUARD ? 0 : u.hp;
                        }
                    }
                    own.add(came);
                    others.add(along);
                }
                assertTrue(own.get(0) > 0 && own.get(1) >= own.get(0), house + " " + munition + " " + own);
                assertEquals(0, others.get(0));
                assertTrue(others.get(1) > 0, house + " " + munition + " " + others);
            }
        }
    }

    @Test
    void archersComeWithAWaveOnlyIfThereIsOne() {
        RecordBuilder.Edge e = edge(new Village());
        e.shield.add("archers:guards", 10);
        BattleRecord r = alone(attacker("soldier"), new Village(), e, "bunker");
        r.unitStats.stream().filter(s -> !s.type.equals("soldier")).forEach(s -> s.hp = NEVER_FALLS);
        Battle b = new Battle(r);
        assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 24_000, 29_500)));
        while (b.tick() < 1_300) {
            b.step();
        }
        Map<String, Integer> guards = count(b, Battle.GUARD);
        int most = r.structures.stream().filter(s -> s.type.equals("bunker")).findFirst().orElseThrow().guardMost;
        assertEquals(most, guards.get("bunkertank"));
        assertEquals(most, guards.get("bunkerdefender"), "one with each wave of one");
    }

    /** What has come out with every wave, one after the other in steps that follow each other. Nobody lives longer than that. */
    private static List<Map<String, Integer>> waves(BattleRecord r, int steps) {
        Battle b = new Battle(r);
        assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 24_000, 29_500)));
        List<Map<String, Integer>> all = new ArrayList<>();
        for (int seen = 1, last = -1; b.tick() < steps; ) {
            b.step();
            if (seen < b.units.size() && b.tick() != last + 1) {
                all.add(new TreeMap<>());
            }
            for (; seen < b.units.size(); seen++) {
                all.get(all.size() - 1).merge(b.units.get(seen).stat.type, 1, Integer::sum);
                b.units.get(seen).hp = 0;
                last = b.tick();
            }
        }
        return all;
    }

    @Test
    void archersComeWithEverySecondWaveOfTheStables() {
        RecordBuilder.Edge e = edge(new Village());
        e.shield.add("second:stables", 20);
        BattleRecord r = alone(attacker("soldier"), new Village(), e, "stables");
        int wave = CONTENT.building("stables").at(CONTENT.building("stables").levels.size()).guardWave;
        List<Map<String, Integer>> all = waves(r, 1_000);
        assertTrue(all.size() >= 5, all.size() + " waves");
        for (int i = 0; i < all.size(); i++) {
            assertEquals(i % 2 == 0 ? Map.of("stabledefender", wave) : Map.of("stabledefender", wave, "bunkerdefender", 2), all.get(i), "wave " + (i + 1));
        }
    }

    /** Six at a time as long as there are less than twelve. */
    @Test
    void theGuardsOfTheParliamentComeAgainAndAgain() {
        RecordBuilder.Edge e = edge(new Village());
        assertEquals(List.of(), waves(alone(attacker("soldier"), new Village(), e, "parliament"), 1_000));
        e.shield.add("parliament:guards", 10);
        BattleRecord r = alone(attacker("soldier"), new Village(), e, "parliament");
        List<Map<String, Integer>> all = waves(r, 1_000);
        assertEquals(5, all.size(), "after eight seconds, and then every 25");
        all.forEach(came -> assertEquals(Map.of("defender", 6), came));
        r.unitStats.forEach(s -> s.hp = NEVER_FALLS);
        Battle b = new Battle(r);
        assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 24_000, 29_500)));
        while (b.tick() < 1_000) {
            b.step();
        }
        assertEquals(12, count(b, Battle.GUARD).get("defender"), "at most");
    }
}
