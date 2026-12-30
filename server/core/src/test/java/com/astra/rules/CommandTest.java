package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Detachments and loadouts, commanders, directives of the drone, and mercenaries. */
class CommandTest {
    static final Command COMMAND = RULES.command;
    static final RecordBuilder RECORDS = new RecordBuilder(CONTENT, RULES);
    static final long YEAR = 365L * 86_400_000L;

    Village v = developed(18);

    CommandTest() {
        v.resources.put("food", 90_000_000L);
        for (String camp : List.of("barracks", "barracks", "barracks", "barracks", "factory", "factory", "airstrip")) {
            stand(v, camp);
        }
    }

    static void ok(String code) {
        assertEquals("OK", code);
    }

    @Test
    void aSiloHasNoMissileBeforeItsSixthLevel() {
        Village.Building silo = stand(v, Command.SILO);
        silo.level = 5;
        assertEquals(0, COMMAND.missiles(v, false));
        silo.level = 6;
        assertEquals(1, COMMAND.missiles(v, false));
    }

    /** Troop tactics of allies have a place of their own there; at the gate it makes no room. */
    @Test
    void theStrongholdIsNoAllianceGate() {
        Village town = developed(18);
        town.buildings.removeIf(b -> b.type.equals("alliancegate"));
        stand(town, "stronghold");
        assertEquals(0, RULES.guestRoom(town));
    }

    @Test
    void whoWinsMoreRubiesHasRoomForThem() {
        long rubies = RULES.warLootRoom(v, Goods.RUBIES);
        long gold = RULES.warLootRoom(v, "gold");
        v.allianceLevel = CONTENT.alliances.levels.size();
        assertEquals(VillageRules.portion(rubies, 115), RULES.warLootRoom(v, Goods.RUBIES));
        v.learned.put("tech-strategicreserves", 4); // more room for Rubies as well, and for nothing else
        assertEquals(VillageRules.portion(rubies, 135), RULES.warLootRoom(v, Goods.RUBIES));
        assertEquals(gold, RULES.warLootRoom(v, "gold"));
        stand(v, "library");
        v.learned.put("tech-strategicreserves", 4);
        assertEquals(VillageRules.portion(rubies, 135), RULES.warLootRoom(v, Goods.RUBIES), "Strategic Reserves: 5 % with each of four levels");
        assertEquals(gold, RULES.warLootRoom(v, "gold"), "and nothing for anything else");
    }

    private String run(String type, String target, int building, int x, int count) {
        return RULES.apply(v, act(type, target, building, x, 0, count), T0);
    }

    private String wants(int detachment, String unit, int count) {
        return run("detach", unit, detachment, 0, count);
    }

    private static List<String> marching(Village v) {
        return COMMAND.army(v).stream().map(one -> one.count + " " + one.item + " in " + one.detachment).toList();
    }

    private BattleRecord record() {
        return RECORDS.build(v, CONTENT.bots.get(20).layout, "", Map.of(), 5);
    }

    private static BattleRecord.UnitStat stat(BattleRecord r, String unit) {
        return r.unitStats.stream().filter(s -> s.type.equals(unit)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ detachments

    @Test
    void threeLoadoutsOfThreeDetachmentsOfThreeKinds() {
        Content.DetachmentsDef d = CONTENT.rules.detachments;
        assertEquals(List.of(3, 3, 3), List.of(d.sets, d.each, d.kinds));
        Village young = developed(d.era - 1);
        assertEquals("ERA_REQUIRED", RULES.apply(young, act("detach", "soldier", 0, 0, 0, 1), T0));
        ok(wants(0, "soldier", 5));
        ok(wants(0, "archer", 5));
        ok(wants(0, "heavytank", 1));
        assertEquals("LIMIT_REACHED", wants(0, "bazooka", 1));
        ok(wants(0, "soldier", 9));
        ok(wants(0, "archer", 0));
        ok(wants(0, "bazooka", 1));
        ok(wants(8, "bazooka", 1));
        assertEquals("BAD_REQUEST", wants(9, "bazooka", 1));
        assertEquals("BAD_REQUEST", wants(-1, "bazooka", 1));
        assertEquals("BAD_REQUEST", wants(0, "bazooka", -1));
        assertEquals("BAD_REQUEST", wants(0, "alexander", 1), "generals march alone");
        assertEquals("BAD_REQUEST", wants(0, "paratrooper", 1));
        assertEquals("CAPACITY", wants(1, "soldier", COMMAND.mostOf(v, 1, CONTENT.unit("soldier")) + 1));
        assertTrue(COMMAND.mostOf(v, 1, CONTENT.unit("soldier")) > COMMAND.mostOf(v, 1, CONTENT.unit("heavytank")));
        assertEquals("BAD_REQUEST", run("loadout", "", 0, 3, 1));
    }

    /** Forty percent of the room for ground troops, for all of its troops together. Planes are in none. */
    @Test
    void theTroopsOfADetachmentShareItsRoom() {
        int room = RULES.capacity(v, "barracks") * 40 / 100;
        int tank = RULES.spaceOf(v, "heavytank");
        assertEquals(room, COMMAND.roomOf(v));
        ok(wants(0, "heavytank", 1));
        assertEquals("CAPACITY", wants(0, "soldier", room - tank + 1));
        ok(wants(0, "soldier", room - tank));
        assertEquals("CAPACITY", wants(0, "archer", 1));
        ok(wants(0, "soldier", room - tank - 1));
        ok(wants(0, "archer", 1));
        ok(wants(1, "soldier", room)); // the next one has as much again
        assertEquals("CAPACITY", wants(2, "bomber", 1));
    }

    /** A town may have filled a detachment to the brim before, with planes in it. It keeps what it has chosen and can always take some out; whoever finds no room marches beside it. */
    @Test
    void whoeverHasPutTooManyIntoADetachmentLosesNobody() {
        int room = COMMAND.roomOf(v);
        Village.Detachment full = new Village.Detachment();
        full.troops.putAll(Map.of("archer", room, "bomber", 2, "soldier", 10));
        v.detachments.add(full);
        v.stock.clear();
        v.stock.putAll(full.troops);
        assertEquals(List.of(room + " archer in 1", "10 soldier in 0", "2 bomber in 0"), marching(v));
        assertEquals("CAPACITY", wants(0, "soldier", 11));
        assertEquals("CAPACITY", wants(0, "bomber", 3));
        ok(wants(0, "soldier", 9));
        ok(wants(0, "archer", room - 5));
        ok(wants(0, "bomber", 0));
        assertEquals(List.of((room - 5) + " archer in 1", "5 soldier in 1", "5 soldier in 0", "5 archer in 0", "2 bomber in 0"), marching(v));
    }

    @Test
    void whoeverIsThereMarchesInItsDetachmentAndTheRestAlone() {
        v.stock.clear();
        v.stock.put("soldier", 20);
        v.stock.put("archer", 3);
        v.stock.put("firstaid", 2);
        ok(wants(0, "soldier", 12));
        ok(wants(1, "soldier", 12));
        ok(wants(1, "archer", 2));
        ok(wants(3, "archer", 3)); // the second loadout
        assertEquals(List.of("12 soldier in 1", "2 archer in 2", "8 soldier in 2", "1 archer in 0", "2 firstaid in 0"), marching(v));
        ok(run("loadout", "", 0, 1, 1));
        assertEquals(List.of("3 archer in 1", "20 soldier in 0", "2 firstaid in 0"), marching(v));
        ok(run("loadout", "", 0, 2, 1));
        assertEquals(List.of("20 soldier in 0", "3 archer in 0", "2 firstaid in 0"), marching(v));
        ok(run("loadout", "", 0, 0, 1));
        BattleRecord r = record();
        assertEquals(List.of(1, 2, 2, 0), r.army.stream().map(s -> s.detachment).toList());
        assertEquals(List.of(12, 2, 8, 1), r.army.stream().map(s -> s.count).toList());
    }

    // ------------------------------------------------------------------ commanders

    /** Nobody pays for the first level of a commander: one comes with the first level of the Castle, the other one with the thirteenth. */
    @Test
    void commandersComeWithTheCastle() {
        Village.Building castle = v.buildings.stream().filter(b -> b.type.equals("castle")).findFirst().orElseThrow();
        long t = T0;
        for (int level = 1; level <= 13; level++) {
            castle.level = level - 1;
            castle.job = new Village.Job();
            castle.job.endsAt = t += 60_000;
            RULES.settle(v, t);
            assertEquals(level, castle.level);
            assertEquals(level < 13 ? Map.of("ripley", 1) : Map.of("eradicator", 1, "ripley", 1), v.commanders, "Castle " + level);
        }
        assertEquals(2L, v.stats.get("commanded"));
        assertEquals(1_500_000L, RULES.growth.lessonPrice(v, "ripley", 2).get("food"), "the second level is the first one with a price");
        assertEquals(7_200_000L, RULES.growth.lessonMs(v, "ripley", 2));
    }

    @Test
    void commandersAreTaughtBesideTheGeneralsUpToTheirLastLevel() {
        RULES.growth.welcome(v);
        ok(run("learn", "alexander", 0, 0, 1));
        ok(run("learn", "ripley", 0, 0, 1));
        assertEquals("BUSY", run("learn", "eradicator", 0, 0, 1));
        ok(RULES.apply(v, act("cancelLesson", Command.LESSON, 0, 0, 0, 1), T0));
        ok(run("learn", "ripley", 0, 0, 1));
        RULES.settle(v, T0 + YEAR);
        assertEquals(Map.of("eradicator", 1, "ripley", 2), v.commanders);
        assertEquals(1, v.generals.get("alexander").level);
        assertEquals(3L, v.stats.get("commanded"));
        for (Content.CommanderDef c : CONTENT.growth.commanders) {
            assertEquals(100, RULES.growth.most(c.unit));
            assertEquals(10, c.gives.size());
            Set<Integer> levels = new HashSet<>();
            for (Content.BuffDef b : c.gives) {
                assertTrue(levels.add(b.level) && b.level % 10 == 0 && b.level <= 100, "one more every ten levels");
                assertEquals(COMMAND.buff(c.unit, b.level - 1, b.kind) + b.amount, COMMAND.buff(c.unit, b.level, b.kind));
            }
            int hp = 0;
            for (int level = 1; level <= 100; level++) {
                int now = RULES.growth.leaderAt(c.unit, level).hp;
                assertTrue(now > hp, c.unit + " " + level);
                hp = now;
            }
        }
        v.commanders.put("ripley", 100);
        assertEquals("MAX_LEVEL", run("learn", "ripley", 0, 0, 1));
    }

    @Test
    void aCommanderLeadsOneDetachmentOfEachLoadout() {
        assertEquals("BAD_REQUEST", run("appoint", "ripley", 0, 0, 1), "not taught yet");
        v.commanders.put("ripley", 1);
        v.commanders.put("eradicator", 1);
        ok(run("appoint", "ripley", 0, 0, 1));
        ok(run("appoint", "eradicator", 1, 0, 1));
        ok(run("appoint", "ripley", 4, 0, 1));
        assertEquals(List.of("ripley", "eradicator", "", "", "ripley"), v.detachments.subList(0, 5).stream().map(d -> d.leader).toList());
        ok(run("appoint", "ripley", 2, 0, 1));
        assertEquals(List.of("", "eradicator", "ripley", "", "ripley"), v.detachments.subList(0, 5).stream().map(d -> d.leader).toList());
        ok(run("appoint", "", 1, 0, 1));
        assertEquals("", v.detachments.get(1).leader);
    }

    /** Whoever is taught comes along to every attack: in front of a detachment or beside all of them, while the next level is being taught, and with nobody else as well. */
    @Test
    void everyCommanderComesAlong() {
        v.stock.clear();
        assertEquals(List.of(), marching(v));
        v.commanders.put("ripley", 100);
        v.commanders.put("eradicator", 1);
        assertEquals(List.of("1 ripley in 0", "1 eradicator in 0"), marching(v));
        ok(run("learn", "eradicator", 0, 0, 1));
        assertEquals(2, record().army.size());
        ok(run("appoint", "ripley", 1, 0, 1));
        ok(run("appoint", "eradicator", 3, 0, 1)); // in another loadout
        v.stock.put("soldier", 20);
        ok(wants(1, "soldier", 12));
        assertEquals(List.of("1 ripley in 2", "12 soldier in 2", "8 soldier in 0", "1 eradicator in 0"), marching(v));
    }

    /** Beside the detachments a commander has what is said of the commander alone, and nothing of what is said of those who follow. */
    @Test
    void aCommanderWithoutADetachmentLeadsNobody() {
        v.stock.clear();
        v.commanders.put("ripley", 100);
        BattleRecord.UnitStat alone = stat(record(), "ripley");
        ok(run("appoint", "ripley", 0, 0, 1));
        BattleRecord.UnitStat front = stat(record(), "ripley");
        Content.UnitLevel bare = CONTENT.unit("ripley").at(100);
        assertEquals(VillageRules.portion(bare.hp, 100 + COMMAND.buff("ripley", 100, "own:hp")), alone.hp, 1);
        assertEquals(VillageRules.portion(bare.damage, 100 + COMMAND.buff("ripley", 100, "own:damage")), alone.damage, 1);
        assertEquals(VillageRules.portion(bare.hp, COMMAND.buff("ripley", 100, "detachment:hp")), front.hp - alone.hp, 1);
        assertEquals(VillageRules.portion(bare.damage, COMMAND.buff("ripley", 100, "detachment:damage")), front.damage - alone.damage, 1);
        assertTrue(alone.steady && Arrays.equals(alone.spared, front.spared) && alone.spared.length > 0 && alone.sparedGround == front.sparedGround && alone.sparedGround > 0 && alone.period > front.period);
    }

    private static BattleRecord.UnitStat among(BattleRecord r, String unit, int detachment) {
        return r.unitStats.get(r.army.stream().filter(s -> s.detachment == detachment && r.unitStats.get(s.stat).type.equals(unit)).findFirst().orElseThrow().stat);
    }

    private void general(String who, int level) {
        v.generals.put(who, new Village.General());
        v.generals.get(who).level = level;
        v.generals.get(who).trained = true;
        v.leader = who;
    }

    /** A general in front of a detachment has no place beside it, and leads it only if he comes along. */
    @Test
    void aGeneralLeadsADetachmentWheneverHeRidesAlong() {
        assertEquals("BAD_REQUEST", run("appoint", "alexander", 0, 0, 1), "nobody knows him here");
        v.stock.clear();
        v.stock.put("soldier", 20);
        general("alexander", 30);
        v.commanders.put("ripley", 1);
        ok(wants(0, "soldier", 12));
        assertEquals(List.of("12 soldier in 1", "8 soldier in 0", "1 alexander in 0", "1 ripley in 0"), marching(v));
        BattleRecord.UnitStat beside = stat(record(), "alexander");
        BattleRecord.UnitStat soldier = among(record(), "soldier", 1);
        ok(run("appoint", "alexander", 0, 0, 1));
        assertEquals(List.of("1 alexander in 1", "12 soldier in 1", "8 soldier in 0", "1 ripley in 0"), marching(v));
        assertEquals(List.of(beside.hp, beside.damage), List.of(stat(record(), "alexander").hp, stat(record(), "alexander").damage), "he does nothing for himself by leading");
        assertEquals(List.of(soldier.hp, soldier.damage), List.of(among(record(), "soldier", 1).hp, among(record(), "soldier", 1).damage), "and nothing for them");
        Content.LawDef law = CONTENT.laws.laws.stream().filter(l -> Growth.risen(l.gives, "hp:leader:1", CONTENT.laws.most) > 0).findFirst().orElseThrow();
        v.laws.put(law.id, CONTENT.laws.most);
        assertTrue(stat(record(), "alexander").hp > beside.hp, "the law asks who leads, not whether that is a commander");
        v.generals.get("alexander").restUntil = T0 + YEAR;
        assertEquals(List.of("12 soldier in 1", "8 soldier in 0", "1 ripley in 0"), marching(v));
        assertEquals("alexander", v.detachments.get(0).leader, "and next time he leads it again");
        v.generals.get("alexander").restUntil = 0;
        v.generals.get("alexander").trained = false;
        assertEquals(3, marching(v).size());
    }

    /** What is learned for all detachments is for whoever follows a commander: not for the commander, and for nobody behind a general or without a leader. */
    @Test
    void whatEveryDetachmentLearnsAsksForACommander() {
        v.stock.clear();
        v.stock.put("soldier", 20);
        ok(wants(0, "soldier", 12));
        general("alexander", 1);
        v.commanders.put("ripley", 1); // does nothing for anybody yet
        ok(run("appoint", "ripley", 0, 0, 1));
        Content.SubjectDef modules = GrowthTest.subject("hp:detachment");
        v.learned.put(modules.id, 3); // so far everything is about commanders
        BattleRecord before = record();
        v.learned.put(modules.id, 5);
        BattleRecord after = record();
        BattleRecord.UnitStat soldier = among(before, "soldier", 1);
        int hp = GrowthTest.worth(modules, "hp:detachment");
        int damage = GrowthTest.worth(modules, "damage:detachment");
        assertTrue(hp > 0 && damage > 0);
        assertEquals(VillageRules.portion(CONTENT.unit("soldier").at(soldier.level).hp, hp / 10), among(after, "soldier", 1).hp - soldier.hp, 1);
        assertEquals(VillageRules.portion(soldier.bare, damage / 10), among(after, "soldier", 1).damage - soldier.damage, 1);
        assertEquals(among(before, "soldier", 0).hp, among(after, "soldier", 0).hp);
        assertEquals(List.of(stat(before, "ripley").hp, stat(before, "ripley").damage), List.of(stat(after, "ripley").hp, stat(after, "ripley").damage));
        for (String other : List.of("alexander", "")) {
            ok(run("appoint", other, 0, 0, 1));
            assertEquals(List.of(soldier.hp, soldier.damage), List.of(among(record(), "soldier", 1).hp, among(record(), "soldier", 1).damage), "behind " + other);
        }
    }

    /** All of them come out of the Town Center, each one step after the one before, and what they do for a detachment is not said of anybody there. */
    @Test
    void everyCommanderDefendsTheTown() {
        v.commanders.put("ripley", 100);
        v.commanders.put("eradicator", 30);
        for (boolean war : new boolean[] {false, true}) {
            RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, war));
            edge.hosts = war ? RECORDS.hosts(v, 1, List.of(), Map.of()) : RECORDS.homeHosts(v);
            BattleRecord r = RECORDS.build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
            List<BattleRecord.GuardGroup> groups = r.structures.stream().filter(s -> s.kind.equals("core")).findFirst().orElseThrow().guards;
            assertEquals(List.of("eradicator", "ripley"), groups.stream().map(g -> r.unitStats.get(g.stat).type).toList());
            assertEquals(groups.get(0).first + 100, groups.get(1).first);
            assertEquals(VillageRules.portion(CONTENT.unit("ripley").at(100).hp, 100 + COMMAND.buff("ripley", 100, "own:hp")), stat(r, "ripley").hp, 1);
        }
    }

    /** Which generals defend, each with the building they come out of. */
    private static List<String> guarding(Village v, boolean war, boolean everybody) {
        List<RecordBuilder.Host> hosts = war ? RECORDS.hosts(v, 1, List.of(), Map.of()) : RECORDS.homeHosts(v, everybody);
        return hosts.stream().filter(h -> h.role.equals(RecordBuilder.GENERAL)).map(h -> h.unit + " in " + h.from).toList();
    }

    /** The player says who defends from the Pentagon. It has to be finished and to stand in the War Base, there has to be a Castle all the same, and nobody is in two places. */
    @Test
    void oneGeneralDefendsFromThePentagon() {
        Village.Building pentagon = stand(v, "pentagon", CONTENT.building("pentagon").levels.size() - 1);
        general("hannibal", 10);
        general("alexander", 30);
        assertEquals(List.of("alexander in castle"), guarding(v, false, false));
        assertEquals("BAD_REQUEST", run("station", "napoleon", 0, 0, 1), "nobody knows him here");
        assertEquals("FACILITY_REQUIRED", run("station", "hannibal", 0, 0, 1), "one stage is missing");
        pentagon.level++;
        String before = v.digest();
        ok(run("station", "hannibal", 0, 0, 1));
        assertEquals(List.of("alexander in castle", "hannibal in pentagon"), guarding(v, false, false));
        assertFalse(v.digest().equals(before));
        ok(run("station", "", 0, 0, 1));
        assertEquals(List.of("alexander in castle"), guarding(v, false, false));
        assertEquals(before, v.digest(), "as if nothing had been");
        ok(run("station", "alexander", 0, 0, 1));
        assertEquals(List.of("hannibal in castle", "alexander in pentagon"), guarding(v, false, false));
        assertEquals(guarding(v, false, false), guarding(v, true, false), "the town fights as it stands");

        v.generals.get("alexander").restUntil = T0 + YEAR;
        assertEquals(List.of("hannibal in castle"), guarding(v, false, false), "hurt");
        assertEquals(List.of("hannibal in castle", "alexander in pentagon"), guarding(v, false, true));
        v.generalsRest = true;
        assertEquals(List.of(), guarding(v, false, false), "the switch is for all of them");
        assertEquals(List.of("hannibal in castle", "alexander in pentagon"), guarding(v, true, false));

        v.buildings.removeIf(b -> CONTENT.building(b.type).is(Land.YARD));
        ok(run("copyPlan", "war1", 0, 0, 1));
        assertEquals(List.of("hannibal in castle", "alexander in pentagon"), guarding(v, true, false));
        ok(run("plan", "war1", pentagon.id, 0, 0));
        assertEquals(List.of("alexander in castle"), guarding(v, true, false), "it is not in the War Base");

        v.buildings.removeIf(b -> b.type.equals("castle"));
        assertEquals(List.of(), guarding(v, false, true));
        assertEquals("FACILITY_REQUIRED", run("station", "alexander", 0, 0, 1));
    }

    /** Five tiles from the walls of the Pentagon, three seconds, and planes do not count. What is learned to make others see farther does nothing there. */
    @Test
    void whoComesNearThePentagonCallsTheGeneralOut() {
        stand(v, "pentagon");
        general("hannibal", 10);
        general("alexander", 30);
        ok(run("station", "hannibal", 0, 0, 1));
        for (boolean learned : new boolean[] {false, true}) {
            v.learned.put(GrowthTest.subject("alarm").id, learned ? 1 : 0);
            RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false));
            edge.hosts = RECORDS.homeHosts(v);
            BattleRecord r = RECORDS.build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
            Map<String, BattleRecord.GuardGroup> groups = new java.util.HashMap<>();
            r.structures.forEach(s -> s.guards.stream().filter(g -> g.role.equals(RecordBuilder.GENERAL)).forEach(g -> groups.put(s.type + " " + r.unitStats.get(g.stat).type, g)));
            assertEquals(Set.of("castle alexander", "pentagon hannibal"), groups.keySet());
            BattleRecord.GuardGroup there = groups.get("pentagon hannibal");
            assertEquals(List.of(8_000, RECORDS.beat(3_000, 100), 1, "ground+hover"), List.of(there.reach, there.first, there.count, there.aims));
            assertEquals(learned ? 28_000 : 22_000, groups.get("castle alexander").reach);
        }
    }

    /** The Generals of a Castle come out one after the other, the best one first and three seconds before each of them. Whoever is in the Pentagon waits for none of them. */
    @Test
    void theGeneralsOfACastleStandInALine() {
        stand(v, "pentagon");
        Content.SubjectDef more = GrowthTest.subject("most:generals");
        v.learned.put(more.id, more.most);
        int level = 10;
        for (String who : List.of("hannibal", "alexander", "napoleon", "churchill", "nobunaga")) {
            general(who, level++);
        }
        ok(run("station", "napoleon", 0, 0, 1));
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.hosts = RECORDS.homeHosts(v);
        BattleRecord r = RECORDS.build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
        Map<String, List<String>> lines = new java.util.TreeMap<>();
        for (BattleRecord.StructureStat s : r.structures) {
            s.guards.stream().filter(g -> g.role.equals(RecordBuilder.GENERAL))
                    .forEach(g -> lines.computeIfAbsent(s.type, k -> new ArrayList<>()).add(r.unitStats.get(g.stat).type + " " + (g.follows > 0) + " " + (g.first == RECORDS.beat(3_000, 100))));
        }
        int many = 1 + GrowthTest.worth(more, "most:generals") / 10;
        assertTrue(many > 1);
        assertEquals(List.of("napoleon false true"), lines.get("pentagon"));
        assertEquals(List.of("nobunaga false true", "churchill true true", "alexander true true", "hannibal true true").subList(0, many), lines.get("castle"));
        v.learned.merge("tech-leadership", 2, Math::max);
        edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false));
        edge.hosts = RECORDS.homeHosts(v);
        BattleRecord.StructureStat castle = RECORDS.build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 5, edge).structures.stream().filter(s -> s.type.equals("castle")).findFirst().orElseThrow();
        assertEquals(List.of("general 0", "retinue 1", "general 2", "retinue 1"), castle.guards.stream().limit(4).map(g -> g.role + " " + g.follows).toList(), "a general waits for the one before him, not for whoever comes along with that one");
    }

    /**
     * From the research: 14 more damage for a Castle of the first level and two more with each of the others, before all percentages. One General is enough, and whether his owner lets him out does not
     * matter; but he has to be well, and in the Pentagon he does nothing for the Castle.
     */
    @Test
    void aGeneralMakesTheCastleHitHarder() {
        Village.Building castle = v.buildings.stream().filter(b -> b.type.equals("castle")).findFirst().orElseThrow();
        stand(v, "pentagon");
        v.laws.put("l-castle", 10);
        for (int level : new int[] {1, 2, 22}) {
            castle.level = level;
            v.generals.clear();
            v.stationed = "";
            v.generalsRest = false;
            int plain = CONTENT.building("castle").at(level).damage;
            int more = 12 + 2 * level;
            assertEquals(plain, castle(false));
            general("hannibal", 10);
            assertEquals(plain + more, castle(false));
            general("alexander", 10);
            assertEquals(plain + more, castle(false), "how many there are does not matter");
            v.generalsRest = true;
            assertEquals(plain + more, castle(false), "although none of them may come out");
            v.generals.get("hannibal").restUntil = T0 + YEAR;
            assertEquals(plain + more, castle(false));
            v.generals.get("alexander").restUntil = T0 + YEAR;
            assertEquals(plain, castle(false), "both of them are hurt");
            assertEquals(plain + more, castle(true), "in a World War nobody rests");
            v.generals.get("alexander").restUntil = 0;
            v.stationed = "alexander";
            assertEquals(plain, castle(false), "the one who is well is in the Pentagon");
        }
    }

    /** What a shot of the Castle does before all percentages. The sixteen percent of a law come on top of all of it. */
    private int castle(boolean war) {
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, war));
        edge.hosts = war ? RECORDS.hosts(v, 1, List.of(), Map.of()) : RECORDS.homeHosts(v);
        edge.led = !war && RULES.led(v);
        BattleRecord r = RECORDS.build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
        BattleRecord.StructureStat s = r.structures.stream().filter(b -> b.type.equals("castle")).findFirst().orElseThrow();
        assertEquals(VillageRules.more(s.bare, 160), s.damage);
        return s.bare;
    }

    /**
     * How near somebody has to come before others get out of a building, in tiles. The numbers of the research count from the walls and the battle from the middle, so half of the building comes on top. The
     * alarm, a quarter more, is heard by the building's own people and by the Generals in the Castle, but neither by commanders, nor by whoever allies have sent, nor in the Pentagon.
     */
    @Test
    void whoeverHelpsLooksOutFromTheWalls() {
        for (String house : List.of("garrison", "bunker", "stables", "rocketarsenal", "colosseum", "burjalarab", "pentagon", "ambushtrap", "gciradar")) {
            stand(v, house);
        }
        general("hannibal", 10);
        general("alexander", 30);
        ok(run("station", "hannibal", 0, 0, 1));
        v.commanders.put("ripley", 1);
        v.learned.put("tech-partisans", 5);
        v.learned.put("tubman-c10", 1);
        v.laws.put("l-guards", 1);
        Village.Guest friend = new Village.Guest();
        friend.unit = "soldier";
        friend.level = 1;
        friend.count = 1;
        List<String> quiet = List.of("alliancegate donated 10", "ambushtrap 2", "bunker 12", "burjalarab 13", "castle general 22", "colosseum 23", "commandpost 12", "garrison 12", "gciradar 3", "house 11",
                "parliament 14", "pentagon general 8", "rocketarsenal 12", "stables 14", "stronghold 10", "towncenter 11", "towncenter commander 11");
        List<String> loud = List.of("alliancegate donated 10", "ambushtrap 2.5", "bunker 15", "burjalarab 17", "castle general 28", "colosseum 29", "commandpost 15", "garrison 15", "gciradar 3", "house 14",
                "parliament 18", "pentagon general 8", "rocketarsenal 15", "stables 18", "stronghold 13", "towncenter 14", "towncenter commander 11");
        for (boolean alarm : new boolean[] {false, true}) {
            v.learned.put(GrowthTest.subject("alarm").id, alarm ? 1 : 0);
            Set<String> seen = new java.util.TreeSet<>();
            for (int law : new int[] {0, 10}) { // the last level of a law lets the Generals see one tile farther
                v.laws.put("l-castle", law);
                RecordBuilder.Edge edge = new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false));
                edge.hosts = RECORDS.hosts(v, 1, List.of(friend), Map.of("t-raider", 1));
                edge.hosts.removeIf(h -> h.role.equals(RecordBuilder.GENERAL));
                edge.hosts.addAll(RECORDS.homeHosts(v).stream().filter(h -> h.role.equals(RecordBuilder.GENERAL)).toList());
                BattleRecord r = RECORDS.build(developed(18), RecordBuilder.layoutOf(v), "", Map.of(), 5, edge);
                for (BattleRecord.StructureStat s : r.structures) {
                    boolean trap = s.kind.equals("trap");
                    assertEquals(List.of("stronghold", "burjalarab").contains(s.type), s.empties, s.type);
                    if (s.endless > 0 || trap) {
                        seen.add(tiles(s.type, trap ? s.range : s.guardRange));
                    }
                    for (BattleRecord.GuardGroup g : trap ? List.<BattleRecord.GuardGroup>of() : s.guards.subList(s.endless, s.guards.size())) {
                        if (law == 0) {
                            seen.add(tiles((s.type + " " + g.role).trim(), g.reach));
                        } else if (s.type.equals("castle")) {
                            assertEquals(alarm ? 29_000 : 23_000, g.reach);
                        }
                    }
                }
            }
            assertEquals(alarm ? loud : quiet, List.copyOf(seen));
        }
    }

    private static String tiles(String who, int reach) {
        return who + " " + (reach % 1000 == 0 ? "" + reach / 1000 : "" + reach / 1000.0);
    }

    /** What a commander gives reaches everybody in the detachment, those who are carried among them, and nobody else. */
    @Test
    void whoeverFollowsACommanderIsStronger() {
        v.stock.clear();
        v.stock.put("soldier", 20);
        v.stock.put("apc", 2);
        ok(wants(0, "soldier", 10));
        ok(wants(0, "apc", 2));
        v.learned.put(GrowthTest.subject("hp:apc").id, 1);
        BattleRecord plain = record();
        v.commanders.put("ripley", 100);
        ok(run("appoint", "ripley", 0, 0, 1));
        BattleRecord led = record();
        assertEquals(List.of("ripley", "apc", "soldier", "soldier"), led.army.stream().map(s -> led.unitStats.get(s.stat).type).toList());
        assertEquals(List.of(1, 1, 1, 0), led.army.stream().map(s -> s.detachment).toList());
        BattleRecord.UnitStat apc = plain.unitStats.get(plain.army.get(0).stat);
        BattleRecord.UnitStat follower = led.unitStats.get(led.army.get(1).stat);
        int hp = COMMAND.buff("ripley", 100, "detachment:hp");
        int damage = COMMAND.buff("ripley", 100, "detachment:damage");
        assertTrue(hp > 0 && damage > 0);
        Content.UnitLevel bare = CONTENT.unit("apc").at(follower.level);
        assertTrue(apc.hp > bare.hp, "the town has made it stronger already");
        assertEquals(VillageRules.portion(bare.hp, hp), follower.hp - apc.hp, 1, "all of it is one sum");
        assertEquals(VillageRules.portion(bare.damage, damage), follower.damage - apc.damage, 1);
        assertTrue(follower.period < apc.period && follower.speed == apc.speed && !follower.steady && follower.spared.length == 0 && follower.sparedGround == 0);
        BattleRecord.UnitStat ripley = led.unitStats.get(led.army.get(0).stat);
        assertEquals(List.of(CONTENT.traits.indexOf("defensive"), COMMAND.buff("ripley", 100, "own:coverguns")), List.of(ripley.spared[0], ripley.spared[1]), "that is for the commander alone");
        assertTrue(ripley.steady && ripley.spared[1] > 0 && ripley.sparedGround > 0);
        assertEquals(List.of(COMMAND.buff("ripley", 100, "own:coverunits"), 0, 0), List.of(ripley.sparedGround, ripley.coverUnits, ripley.coverGuns), "it takes its part of what all covers leave");
        BattleRecord.UnitStat passenger = led.unitStats.get(follower.lets);
        assertEquals("soldier", passenger.type);
        assertEquals(VillageRules.portion(CONTENT.unit("soldier").at(passenger.level).hp, hp), passenger.hp - plain.unitStats.get(apc.lets).hp, 1);
        BattleRecord.UnitStat alone = led.unitStats.get(led.army.get(3).stat);
        BattleRecord.UnitStat before = plain.unitStats.get(plain.army.get(2).stat);
        assertEquals(List.of(before.hp, before.damage, before.period, 0), List.of(alone.hp, alone.damage, alone.period, alone.coverGuns), "whoever marches alone has nothing from it");
        assertEquals(plain.rallyPause, led.rallyPause);
        assertTrue(led.unitStats.get(led.army.get(0).stat).loyal);
        v.commanders.put("eradicator", 100);
        ok(run("appoint", "eradicator", 0, 0, 1));
        BattleRecord other = record();
        BattleRecord.UnitStat faster = other.unitStats.get(other.army.get(1).stat);
        assertEquals("apc", faster.type);
        assertTrue(faster.period == apc.period && faster.speed > apc.speed && other.rallyPauses[0] < plain.rallyPauses[0], "another commander, another way");
        assertTrue(faster.firm == Integer.MAX_VALUE && !faster.steady && follower.firm == 0, "nobody pins them down, but whatever else slows them still does");
        ok(run("appoint", "ripley", 0, 0, 1));
        v.detachments.get(0).troops.clear();
        assertEquals("ripley", COMMAND.army(v).get(0).item, "a commander comes with an empty detachment as well");
    }

    /** The seconds between two rallies: that for everybody, and those of the three detachments. */
    private List<Integer> pauses(int percent) {
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.rally = percent;
        BattleRecord r = RECORDS.build(v, CONTENT.bots.get(20).layout, "", Map.of(), 5, edge);
        List<Integer> all = new ArrayList<>(List.of(r.rallyPause));
        Arrays.stream(r.rallyPauses).forEach(all::add);
        return all.stream().map(steps -> (int) Math.floor(steps * r.tickMs / 1_000.0)).toList();
    }

    /** From the research: of 35 seconds first the percentages, to whole ones, then the seconds, and 5.25 always stay. What is said of one detachment shortens its own rally only. */
    @Test
    void theRalliesOfAnArmy() {
        assertEquals(0, RECORDS.build(v, CONTENT.bots.get(20).layout, "", Map.of(), 5).rallyPauses.length, "there is nobody to call alone");
        v.stock.putAll(Map.of("soldier", 9));
        for (int i = 0; i < 3; i++) {
            ok(wants(i, "soldier", 1));
        }
        assertEquals(List.of(35, 35, 35, 35), pauses(0));
        assertEquals(List.of(33, 32, 28, 24), Stream.of(5, 10, 20, 30).map(p -> pauses(p).get(0)).toList(), "a half goes to the even number");
        v.laws.put("l-hitters", 7);
        v.commanders.put("eradicator", 70);
        ok(run("appoint", "eradicator", 1, 0, 1));
        assertEquals(List.of(35, 33, 30, 35), pauses(0));
        assertEquals(List.of(32, 30, 27, 32), pauses(10));
        assertEquals(List.of(10, 8, 5, 10), pauses(70));
        assertEquals(List.of(5, 5, 5, 5), pauses(85));
        BattleRecord r = record();
        assertEquals(List.of(7, 0, 0, 0), r.army.stream().filter(s -> s.detachment > 0).map(s -> r.unitStats.get(s.stat).extra).map(e -> e == null ? 0 : e.apartDamage).toList());
    }

    // ------------------------------------------------------------------ the drone

    @Test
    void aDroneHasTwoDirectivesForAnAttackTwoForTheTownAndTwoForItsWarBase() {
        List<String> attack = CONTENT.drones.directives.stream().filter(d -> d.side.equals("attack")).map(d -> d.id).toList();
        List<String> defence = CONTENT.drones.directives.stream().filter(d -> d.side.equals("defence")).map(d -> d.id).toList();
        assertEquals(List.of(10, 10, 2), List.of(attack.size(), defence.size(), CONTENT.drones.carries));
        assertEquals("FACILITY_REQUIRED", run("direct", attack.get(0), 0, 0, 1));
        assertTrue(record().drones.isEmpty());
        Village.Building factory = stand(v, Command.DRONES, 1);
        v.fuelled = true;
        assertTrue(record().drones.isEmpty(), "without a directive it stays at home");
        ok(run("direct", attack.get(0), 0, 0, 1));
        ok(run("direct", attack.get(1), 0, 1, 1));
        ok(run("direct", attack.get(0), 0, 1, 1));
        assertEquals(List.of(attack.get(1), attack.get(0), "", "", "", ""), v.directives, "they change places");
        assertEquals("BAD_REQUEST", run("direct", defence.get(0), 0, 0, 1));
        assertEquals("BAD_REQUEST", run("direct", attack.get(0), 0, 2, 1));
        assertEquals("BAD_REQUEST", run("direct", defence.get(0), 0, 6, 1));
        assertEquals("BAD_REQUEST", run("direct", defence.get(0), 0, -1, 1));
        BattleRecord.DroneStat d = record().drones.get(0);
        assertEquals(List.of(attack.get(1), attack.get(0)), d.directives.stream().map(o -> o.type).toList());
        int near = d.radius;
        factory.level = CONTENT.building(Command.DRONES).levels.size();
        assertTrue(record().drones.get(0).radius > near, "a better factory builds a drone that reaches farther");
        ok(run("direct", "", 0, 0, 1));
        assertEquals(List.of(attack.get(0)), record().drones.get(0).directives.stream().map(o -> o.type).toList());
        ok(run("direct", "", 0, 1, 1));
        assertTrue(record().drones.isEmpty());

        assertEquals(defence.subList(0, 2), watching(false), "without a choice it does what is usual");
        assertEquals("FACILITY_REQUIRED", run("direct", defence.get(3), 0, 2, 1), "nobody has taught it that");
        v.learned.put(defence.get(3), 1);
        v.learned.put(defence.get(5), 1);
        ok(run("direct", defence.get(3), 0, 2, 1));
        assertEquals(List.of(defence.get(3)), watching(false));
        assertEquals(List.of(defence.get(3)), watching(true), "over the War Base it does the same");
        ok(run("direct", defence.get(5), 0, 5, 1));
        ok(run("direct", defence.get(3), 0, 4, 1));
        assertEquals(List.of(defence.get(3)), watching(false));
        assertEquals(List.of(defence.get(3), defence.get(5)), watching(true));
        BattleRecord r = RECORDS.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5);
        assertEquals(defence.subList(0, 2), r.drones.get(0).directives.stream().map(o -> o.type).toList(), "and so does that of a barbarian town");
        BattleRecord.StructureStat house = r.structures.stream().filter(s -> s.type.equals(Command.DRONES)).findFirst().orElseThrow();
        assertEquals(List.of(1, house.id), List.of(r.drones.get(0).side, r.drones.get(0).house));
        new Battle(r).step();
    }

    /** What the drone does over the town, or over its War Base. */
    private List<String> watching(boolean war) {
        BattleRecord r = RECORDS.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5, new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, war)));
        return r.drones.get(0).directives.stream().map(o -> o.type).toList();
    }

    @Test
    void directivesAreTaughtInTheDroneFactory() {
        String id = "d-amplification";
        for (String r : List.of("food", "gold", "oil")) {
            v.resources.put(r, RULES.storage(v, r) * 1000);
        }
        assertEquals("FACILITY_REQUIRED", run("learn", id, 0, 0, 1));
        stand(v, Command.DRONES, 1);
        v.fuelled = true;
        ok(run("direct", id, 0, 0, 1));
        assertEquals("FACILITY_REQUIRED", run("learn", id, 0, 0, 1), "the first level comes with it, the second with its next one");
        v.buildings.get(v.buildings.size() - 1).level = 3;
        for (int level = 1; level <= 3; level++) {
            BattleRecord.DirectiveStat o = record().drones.get(0).directives.get(0);
            Content.DirectiveLevel l = CONTENT.directive(id).at(level);
            assertEquals(List.of(level, l.rate, l.speed), List.of(o.level, o.rate, o.speed));
            assertEquals(level, COMMAND.directiveLevel(v, id));
            if (level < 3) {
                ok(run("learn", id, 0, 0, 1));
                assertEquals("BUSY", run("learn", "d-agility", 0, 0, 1));
                RULES.settle(v, v.lessons.get(Command.DRONES).endsAt);
            }
        }
        assertEquals("MAX_LEVEL", run("learn", id, 0, 0, 1));
        assertEquals(1, record().drones.get(0).directives.size());
    }

    @Test
    void everyDirectiveArrivesInTheRecordWithAllItsValues() {
        stand(v, Command.DRONES, 3);
        v.fuelled = true;
        for (Content.DirectiveDef def : CONTENT.drones.directives) {
            for (int level = Math.max(1, def.first); level <= def.levels.size(); level++) {
                Content.DirectiveLevel l = def.at(level);
                String chosen = def.charged ? def.id + "-" + level : def.id;
                if (def.charged) {
                    assertEquals("FACILITY_REQUIRED", run("direct", chosen, 0, 0, 1), "nobody has it yet");
                    v.bag.put(chosen, 1);
                } else {
                    v.learned.put(def.id, level - def.first);
                }
                v.directives.clear();
                ok(run("direct", chosen, 0, def.side.equals("attack") ? 0 : 2, 1));
                BattleRecord r = def.side.equals("attack") ? record()
                        : RECORDS.build(v, RecordBuilder.layoutOf(v), "", Map.of(), 5, new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false)));
                BattleRecord.DirectiveStat o = r.drones.get(0).directives.get(0);
                assertEquals(List.of(def.on, def.only, l.damage, l.rate, l.speed, l.reach, l.heal, l.weaken, l.hide, l.cap, l.thorns, l.mends, l.steady, l.locks, l.guarded, l.sees, l.turns, l.turned, l.tiles, l.everyMs == 0 ? 0 : RECORDS.ticks(l.everyMs)),
                        List.of(o.on, o.only, o.damage, o.rate, o.speed, o.reach, o.heal, o.weaken, o.hide, o.cap, o.thorns, o.mends, o.steady, o.locks, o.guarded, o.sees, o.converts, o.converted, o.tiles, o.every), def.id);
                assertEquals(RECORDS.ticks(l.lastsMs), o.lasts);
                assertEquals(l.leastMs > 0, o.least > 100, def.id);
                assertTrue(l.damage != 0 || l.rate != 0 || l.speed != 0 || l.reach != 0 || l.heal > 0 || l.weaken > 0 || l.hide > 0 || l.cap > 0 || l.thorns > 0 || l.mends > 0
                        || l.leastMs > 0 || l.turns > 0 || l.tiles != 0 || l.shows || l.steady || l.locks || l.guarded || l.sees, def.id + " does nothing");
                assertFalse(l.info.contains("{"), l.info);
            }
        }
    }

    // ------------------------------------------------------------------ mercenaries

    /** They are found and not learned, only attacks can have them, and every flight takes one charge. */
    @Test
    void chargedDirectivesAreUsedUp() {
        stand(v, Command.DRONES, 3);
        v.fuelled = true;
        assertEquals(4, CONTENT.drones.directives.stream().filter(d -> d.charged).count());
        assertEquals(12, CONTENT.items.stream().filter(i -> !i.directive.isEmpty()).count());
        v.bag.put("d-valor-2", 2);
        assertEquals("BAD_REQUEST", run("direct", "d-valor", 0, 0, 1));
        assertEquals("BAD_REQUEST", run("direct", "d-valor-2", 0, 2, 1), "not over the own town");
        assertEquals("BAD_REQUEST", run("use", "d-valor-2", 0, 0, 1));
        ok(run("direct", "d-valor-2", 0, 0, 1));
        ok(run("direct", "d-inspiration", 0, 1, 1));
        List<BattleRecord.DirectiveStat> flew = record().drones.get(0).directives;
        assertEquals(List.of("d-valor", "d-inspiration"), flew.stream().map(d -> d.type).toList());
        assertEquals(2, flew.get(0).level);
        COMMAND.discharge(v, flew.stream().map(o -> Command.told(o.type, o.level)).toList());
        assertEquals(1, COMMAND.chargesOf(v, "d-valor-2"));
        assertEquals("d-valor-2", v.directives.get(0));
        COMMAND.discharge(v, flew.stream().map(o -> Command.told(o.type, o.level)).toList());
        assertEquals(0, COMMAND.chargesOf(v, "d-valor-2"));
        assertEquals("", v.directives.get(0));
        assertEquals("d-inspiration", v.directives.get(1));
        COMMAND.discharge(v, flew.stream().map(o -> Command.told(o.type, o.level)).toList());
        assertFalse(v.bag.containsKey("d-valor-2"));
        assertEquals(1, record().drones.get(0).directives.size());
    }

    /** At its last levels the Camp has the same two armies again and again, each time a level better. */
    @Test
    void theLastMercenariesGrowWithTheCamp() {
        List<Content.TacticDef> all = CONTENT.tactics.stream().filter(t -> t.id.startsWith("h-")).toList();
        int most = CONTENT.building("mercenarycamp").levels.size();
        assertEquals(26, most);
        for (int level = 1; level <= most; level++) {
            int at = level;
            List<Content.TacticDef> here = all.stream().filter(t -> t.house <= at && (t.houseTo == 0 || at <= t.houseTo)).toList();
            assertFalse(here.isEmpty(), "level " + level);
            for (Content.TacticDef t : here) {
                assertEquals(level >= 17 && t.house >= 17 ? level - 15 : 1, t.unitLevels.get(0), t.id);
                assertTrue(t.unitLevels.get(0) <= CONTENT.unit(t.unit).levels.size(), t.id);
            }
            assertEquals(level < 17 ? 0 : 2, here.stream().filter(t -> t.house >= 17).count());
        }
    }

    /** "One more" in the Camp is a whole army, whoever gives it. */
    @Test
    void moreRoomInTheCampIsRoomForAnotherArmy() {
        for (String skill : List.of("tech-freecompanies", "wuzetian-c6")) {
            Village v = developed(18);
            int room = RULES.capacity(v, "mercenarycamp"), army = CONTENT.tactic("h-tercio").space;
            assertEquals(0, room % army);
            v.learned.put(skill, CONTENT.subject(skill).most);
            assertEquals(room + army, RULES.capacity(v, "mercenarycamp"), skill);
        }
    }

    /** Every place for a tactic can be used at once, also the one that a nation or a skill adds. */
    @Test
    void asManyTacticsCanWaitAsThereIsRoomFor() {
        Village v = developed(5);
        v.nation = "korea";
        v.resources.put("food", 9_000_000L);
        stand(v, Command.ACADEMY).level = 1;
        assertEquals(2, RULES.capacity(v, Command.ACADEMY));
        ok(RULES.apply(v, act("train", "firstaid", 0, 0, 0, 1), T0));
        ok(RULES.apply(v, act("train", "barrage", 0, 0, 0, 1), T0));
        assertEquals("CAPACITY", RULES.apply(v, act("train", "firstaid", 0, 0, 0, 1), T0));
        stand(v, "barracks").level = 1;
        assertEquals(10, RULES.queueRoom(v, "barracks"), "the queues that the research counts are no larger than that");
    }

    @Test
    void mercenariesAreHiredForTradeGoodsWhileTheyAreToBeHad() {
        Village v = developed(7);
        v.buildings.removeIf(b -> b.type.equals("mercenarycamp"));
        List<Content.TacticDef> all = CONTENT.tactics.stream().filter(t -> t.id.startsWith("h-")).toList();
        assertTrue(all.size() >= 30);
        Content.TacticDef now = all.stream().filter(t -> t.era == 7).findFirst().orElseThrow();
        Content.TacticDef gone = all.stream().filter(t -> t.houseTo > 0 && t.houseTo < now.house).findFirst().orElseThrow();
        Content.TacticDef later = all.stream().filter(t -> t.era > 7).findFirst().orElseThrow();
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("train", now.id, 0, 0, 0, 1), T0));
        Village.Building camp = stand(v, "mercenarycamp", now.house - 1);
        assertEquals("FACILITY_REQUIRED", RULES.apply(v, act("train", now.id, 0, 0, 0, 1), T0), "a larger camp is asked for");
        camp.level = now.house;
        assertEquals("NOTHING_THERE", RULES.apply(v, act("train", gone.id, 0, 0, 0, 1), T0), "the Camp has better ones by now");
        assertEquals("ERA_REQUIRED", RULES.apply(v, act("train", later.id, 0, 0, 0, 1), T0));
        int room = RULES.capacity(v, "mercenarycamp");
        long before = v.amount("crowns");
        now.costs.get(0).keySet().forEach(good -> v.resources.put(good, 100L));
        int fit = room / RULES.spaceOf(v, now.id);
        ok(RULES.apply(v, act("train", now.id, 0, 0, 0, fit), T0));
        assertEquals(before, v.amount("crowns"));
        assertEquals("CAPACITY", RULES.apply(v, act("train", now.id, 0, 0, 0, 1), T0));
        now.costs.get(0).forEach((good, count) -> assertEquals(100 - count * fit, v.amount(good), good));
        RULES.settle(v, T0 + YEAR);
        assertEquals(fit, v.inStock(now.id));
        BattleRecord r = RECORDS.build(v, CONTENT.bots.get(14).layout, "", Map.of(), 5);
        BattleRecord.TacticSlot slot = r.tactics.stream().filter(t -> t.type.equals(now.id)).findFirst().orElseThrow();
        assertEquals("troops", slot.kind);
        assertEquals(now.unit, r.unitStats.get(slot.stat).type);
        assertEquals(now.amounts.get(0), slot.amount);
        for (Content.TacticDef t : all) {
            Content.UnitDef u = CONTENT.unit(t.unit);
            assertFalse(u.trainable);
            assertEquals(2, t.costs.get(0).size(), "two kinds of trade goods");
            t.costs.get(0).keySet().forEach(good -> assertTrue(CONTENT.currencies.stream().anyMatch(i -> i.id.equals(good)), good));
        }
    }
}
