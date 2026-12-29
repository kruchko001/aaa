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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        stand(v, "commandpost");
        long rubies = RULES.warLootRoom(v, Goods.RUBIES);
        long gold = RULES.warLootRoom(v, "gold");
        v.allianceLevel = CONTENT.alliances.levels.size();
        assertEquals(VillageRules.portion(rubies, 115), RULES.warLootRoom(v, Goods.RUBIES));
        assertEquals(gold, RULES.warLootRoom(v, "gold"));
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
        assertEquals("LIMIT_REACHED", wants(0, "bomber", 1));
        ok(wants(0, "soldier", 9));
        ok(wants(0, "archer", 0));
        ok(wants(0, "bomber", 1));
        ok(wants(8, "bomber", 1));
        assertEquals("BAD_REQUEST", wants(9, "bomber", 1));
        assertEquals("BAD_REQUEST", wants(-1, "bomber", 1));
        assertEquals("BAD_REQUEST", wants(0, "bomber", -1));
        assertEquals("BAD_REQUEST", wants(0, "alexander", 1), "generals march alone");
        assertEquals("BAD_REQUEST", wants(0, "paratrooper", 1));
        assertEquals("CAPACITY", wants(1, "soldier", COMMAND.mostOf(v, CONTENT.unit("soldier")) + 1));
        assertTrue(COMMAND.mostOf(v, CONTENT.unit("soldier")) > COMMAND.mostOf(v, CONTENT.unit("heavytank")));
        assertEquals("BAD_REQUEST", run("loadout", "", 0, 3, 1));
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

    @Test
    void commandersAreTaughtBesideTheGeneralsUpToTheirLastLevel() {
        ok(run("learn", "alexander", 0, 0, 1));
        ok(run("learn", "ripley", 0, 0, 1));
        assertEquals("BUSY", run("learn", "eradicator", 0, 0, 1));
        ok(RULES.apply(v, act("cancelLesson", Command.LESSON, 0, 0, 0, 1), T0));
        ok(run("learn", "ripley", 0, 0, 1));
        RULES.settle(v, T0 + YEAR);
        assertEquals(Map.of("ripley", 1), v.commanders);
        assertEquals(1, v.generals.get("alexander").level);
        assertEquals(1L, v.stats.get("commanded"));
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

    /** What a commander gives reaches everybody in the detachment, those who are carried among them, and nobody else. */
    @Test
    void whoeverFollowsACommanderIsStronger() {
        v.stock.clear();
        v.stock.put("soldier", 20);
        v.stock.put("apc", 2);
        ok(wants(0, "soldier", 10));
        ok(wants(0, "apc", 2));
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
        assertEquals(VillageRules.portion(apc.hp, 100 + hp), follower.hp);
        assertEquals(VillageRules.portion(apc.damage, 100 + damage), follower.damage);
        assertTrue(follower.period < apc.period && follower.speed == apc.speed && !follower.steady && follower.coverGuns == 0 && follower.coverUnits == 0);
        assertTrue(led.unitStats.get(led.army.get(0).stat).steady && led.unitStats.get(led.army.get(0).stat).coverGuns > 0 && led.unitStats.get(led.army.get(0).stat).coverUnits > 0, "that is for the commander alone");
        BattleRecord.UnitStat passenger = led.unitStats.get(follower.lets);
        assertEquals("soldier", passenger.type);
        assertEquals(VillageRules.portion(plain.unitStats.get(apc.lets).hp, 100 + hp), passenger.hp);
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
        assertTrue(faster.period == apc.period && faster.speed > apc.speed && faster.steady && other.rallyPause < plain.rallyPause, "another commander, another way");
        ok(run("appoint", "ripley", 0, 0, 1));
        v.detachments.get(0).troops.clear();
        assertEquals("ripley", COMMAND.army(v).get(0).item, "a commander comes with an empty detachment as well");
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
