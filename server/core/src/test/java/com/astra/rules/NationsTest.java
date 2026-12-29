package com.astra.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Every nation in every age in which there are nations. */
class NationsTest {
    private static final Content CONTENT = VillageRulesTest.CONTENT;
    private static final VillageRules RULES = VillageRulesTest.RULES;
    private static final long T0 = VillageRulesTest.T0;
    private static final int FIRST = CONTENT.rules.nationEra;
    private static final int LAST = CONTENT.eras.size();

    /** Everything the bonuses of the nations act on, by the kind of the bonus. A town with laws, Blessings and wonders, where a bonus could drown. */
    private static Map<String, Map<String, Long>> values(Village v) {
        Map<String, Map<String, Long>> all = new TreeMap<>();
        int era = RULES.era(v);
        for (Content.UnitDef u : CONTENT.units) {
            if (u.trainable && u.era <= era) {
                put(all, "training", u.id, RULES.trainMs(v, u.id));
            }
        }
        put(all, "capacity", "barracks", RULES.capacity(v, "barracks"));
        put(all, "citizens", "citizens", RULES.citizens(v));
        return all;
    }

    private static void put(Map<String, Map<String, Long>> all, String kind, String what, long value) {
        all.computeIfAbsent(kind, k -> new TreeMap<>()).put(what, value);
    }

    @Test
    void everyBonusCountsInEveryAgeAndNothingElseChanges() {
        for (int era = FIRST; era <= LAST; era++) {
            Village v = VillageRulesTest.living(era);
            v.resources.put("food", RULES.storage(v, "food"));
            Map<String, Map<String, Long>> plain = values(v);
            for (Content.NationDef n : CONTENT.nations) {
                v.nation = n.id;
                Map<String, Map<String, Long>> now = values(v);
                for (String kind : plain.keySet()) {
                    if (!kind.equals(n.bonus)) {
                        assertEquals(plain.get(kind), now.get(kind), n.id + " in age " + era);
                        continue;
                    }
                    for (Map.Entry<String, Long> e : plain.get(kind).entrySet()) {
                        long was = e.getValue();
                        long is = now.get(kind).get(e.getKey());
                        String where = n.id + " in age " + era + ", " + e.getKey() + ": " + was + " > " + is;
                        assertTrue(was <= 1 || (n.percent > 0 ? is > was : is < was), where);
                    }
                }
                assertTrue(plain.containsKey(n.bonus) || List.of(VillageRules.BACK, VillageRules.VICTORY, VillageRules.STOLEN, "shield", "loot").contains(n.bonus), n.bonus); // tested below, in battle and on the server
            }
        }
    }

    /** It can be chosen, its own unit has a name in every age, is trained, and is better than the common one. */
    @Test
    void everyNationTrainsItsOwnUnitInEveryAge() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int era = FIRST; era <= LAST; era++) {
            for (Content.NationDef n : CONTENT.nations) {
                String where = n.id + " in age " + era;
                Village v = VillageRulesTest.developed(era);
                VillageRulesTest.stand(v, "barracks");
                v.resources.put("food", 90_000_000L);
                String unit = n.special.replaces;
                Content.UnitDef u = CONTENT.unit(unit);
                assertEquals("OK", RULES.apply(v, VillageRulesTest.act("nation", n.id, 0, 0, 0, 1), T0), where);
                assertEquals(n.id, v.nation);
                v.unitLevels.put(unit, u.top(era));
                assertEquals(u.levels.size(), n.special.names.size(), where);
                assertFalse(n.special.names.get(v.unitLevel(unit) - 1).isEmpty(), where);
                assertEquals("OK", RULES.apply(v, VillageRulesTest.act("train", unit, 0, 0, 0, 1), T0), where);
                RULES.settle(v, T0 + 24 * 3_600_000L);
                assertEquals(1, v.inStock(unit), where);

                List<Content.PlacedDef> layout = CONTENT.bots.get(0).layout;
                BattleRecord.UnitStat own = stat(records.build(v, layout, "", Map.of(), 1), unit);
                v.nation = "";
                BattleRecord.UnitStat common = stat(records.build(v, layout, "", Map.of(), 1), unit);
                double worth = (double) own.hp / common.hp * own.damage / common.damage * common.period / own.period;
                assertTrue(worth > 1.05 || own.range > common.range, where + ": " + worth);
            }
        }
    }

    private static Village town(int era, String nation) {
        Village v = VillageRulesTest.living(era);
        v.nation = nation;
        return v;
    }

    private static BattleRecord attack(Village attacker, Village defender, boolean war) {
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.shield = RULES.growth.shieldOf(defender, war);
        edge.war = war;
        Content.PlacedDef core = new Content.PlacedDef();
        core.type = "towncenter";
        core.level = RULES.era(defender);
        core.x = 24;
        core.y = 24;
        return new RecordBuilder(CONTENT, RULES).build(attacker, List.of(core), defender.nation, Map.of(), 1, edge);
    }

    private static int guards(BattleRecord r) {
        return r.structures.get(0).guards.stream().mapToInt(g -> g.count).sum();
    }

    /** What nations give beside their bonus: each in its own nation and in no other one, in every age, at home and in a world war. */
    @Test
    void everyGiftCountsInEveryAgeAndOnlyWithItsNation() {
        for (int era = FIRST; era <= LAST; era++) {
            Village plain = town(era, "");
            plain.victorious = true;
            Map<String, Long> without = gifts(plain);
            for (Content.NationDef n : CONTENT.nations) {
                Village v = town(era, n.id);
                v.victorious = true;
                Map<String, Long> with = gifts(v);
                for (String kind : without.keySet()) {
                    int given = RULES.gift(v, kind);
                    assertEquals(n.gifts.stream().anyMatch(g -> g.kind.equals(kind)), given > 0);
                    long less = with.get(kind) - without.get(kind);
                    String where = n.id + " in age " + era + ", " + kind + ": " + without.get(kind) + " > " + with.get(kind);
                    if (given == 0) {
                        assertEquals(0, less, where);
                    } else if (kind.equals(VillageRules.SOONER)) {
                        assertEquals(-given * 1000L / CONTENT.rules.tickMs, less, 1, where);
                    } else if (kind.equals(VillageRules.STAYS)) {
                        assertEquals(given * 1000L / CONTENT.rules.tickMs, less, 1, where);
                    } else if (List.of(VillageRules.CANNON, VillageRules.FREE).contains(kind)) {
                        assertTrue(less > 0, where);
                    } else {
                        assertEquals(given, less, where);
                    }
                }
                assertTrue(without.keySet().containsAll(n.gifts.stream().map(g -> g.kind).toList()), n.id);
            }
        }
    }

    private static Map<String, Long> gifts(Village v) {
        Map<String, Long> all = new TreeMap<>();
        Village foe = town(RULES.era(v), "");
        for (boolean war : new boolean[] {true, false}) {
            BattleRecord at = attack(foe, v, war);
            all.put("guards:towncenter", (long) guards(at));
            all.put(VillageRules.CANNON, (long) at.structures.get(0).damage);
        }
        all.put(VillageRules.SOONER, (long) attack(v, foe, false).rallyPause);
        all.put(VillageRules.STAYS, (long) attack(v, foe, false).rallyStays);
        v.stock.put("firstaid", 1);
        all.put("room:mercenarycamp", (long) RULES.capacity(v, "mercenarycamp"));
        all.put("room:waracademy", (long) RULES.manned(v, "waracademy", 5));
        all.put("guests", (long) RULES.guestRoom(v));
        all.put(VillageRules.FREE, RULES.haste.freeMs(v, Haste.BUILDING));
        return all;
    }

    @Test
    void greeksGetBackAPartOfEveryBuilding() {
        for (Content.NationDef n : CONTENT.nations) {
            assertEquals(n.id.equals("greece") ? 5 : 0, back(town(9, n.id)) - back(town(9, "")), n.id);
        }
    }

    /** What is said of the nations: who has which own unit, and what it has at its last level beside the common one: hitpoints, damage, period and range. */
    @Test
    void ownUnitsAreWhatTheResearchSays() {
        Map<String, List<Object>> all = new TreeMap<>();
        for (Content.NationDef n : CONTENT.nations) {
            Content.SpecialDef s = n.special;
            Content.UnitDef u = CONTENT.unit(s.replaces);
            int last = u.levels.size();
            assertEquals(last, s.levels.size(), n.id);
            assertEquals(last, s.names.size(), n.id);
            Content.UnitLevel own = s.levels.get(last - 1);
            all.put(n.id, List.of(s.replaces, Math.round(own.hp * 100.0 / u.at(last).hp), Math.round(own.damage * 100.0 / u.at(last).damage),
                    own.periodMs * 100 / u.periodAt(last), own.range - u.rangeAt(last)));
        }
        assertEquals(Map.of("greece", List.of("cavalry", 110L, 125L, 100, 0), "rome", List.of("soldier", 125L, 100L, 100, 0),
                "china", List.of("archer", 100L, 60L, 50, 0), "japan", List.of("soldier", 100L, 120L, 100, 0),
                "england", List.of("archer", 100L, 115L, 100, 1_000), "france", List.of("cavalry", 120L, 115L, 100, 0),
                "germany", List.of("soldier", 100L, 120L, 100, 0), "korea", List.of("archer", 100L, 140L, 100, 0)), all);
        assertEquals(List.of(600L, 1_000L), CONTENT.rules.nationChangeCost.stream().map(c -> c.get("crowns")).toList());
    }

    /** Who guards a town is the same everywhere; in a War Base a nation has its own. */
    @Test
    void everyNationHasDefendersOfItsOwn() {
        assertEquals(java.util.Set.of("soldier", "archer", "cavalry"), CONTENT.units.stream().map(u -> u.defends).filter(d -> !d.isEmpty()).collect(java.util.stream.Collectors.toSet()));
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int era : new int[] {FIRST, LAST}) {
            Village foe = town(era, "");
            for (String house : List.of("garrison", "bunker", "stables")) {
                Content.PlacedDef p = new Content.PlacedDef();
                p.type = house;
                p.level = CONTENT.building(house).levels.size();
                com.fasterxml.jackson.databind.JsonNode plain = com.astra.Golden.JSON.valueToTree(records.build(foe, List.of(p), "", Map.of(), 1).unitStats);
                for (Content.NationDef n : CONTENT.nations) {
                    assertEquals(plain, com.astra.Golden.JSON.<com.fasterxml.jackson.databind.JsonNode>valueToTree(records.build(foe, List.of(p), n.id, Map.of(), 1).unitStats), n.id + " " + house);
                }
            }
        }
        for (Content.NationDef n : CONTENT.nations) {
            Content.UnitDef post = CONTENT.units.stream().filter(u -> u.defends.equals(n.special.replaces)).findFirst().orElseThrow();
            assertEquals(post.levels.size(), n.special.post.size(), n.id);
            assertTrue(IntStream.range(0, post.levels.size()).anyMatch(i -> n.special.post.get(i) != null
                    && (n.special.post.get(i).hp != post.levels.get(i).hp || n.special.post.get(i).damage != post.levels.get(i).damage || n.special.post.get(i).range != post.rangeAt(i + 1))), n.id);
        }
    }

    /** Percent of the gold that comes back when a house for 100,000 is finished. */
    private static long back(Village v) {
        Village.Building b = v.buildings.stream().filter(x -> x.type.equals("barracks")).findFirst().orElseThrow();
        b.level = 1;
        b.job = new Village.Job();
        b.job.startedAt = T0;
        b.job.endsAt = T0 + 1;
        b.job.paid.put("gold", 100_000L);
        b.job.paid.put("crowns", 100L);
        long gold = v.amount("gold");
        long crowns = v.amount("crowns");
        RULES.settle(v, T0 + 1);
        assertEquals(2, b.level);
        assertEquals(crowns, v.amount("crowns"));
        return (v.amount("gold") - gold) / 1000;
    }

    /** Greeks end the last minutes of a building for nothing, others only the last five; a lesson costs them what it costs everybody. */
    @Test
    void theLastMinutesOfABuildingAreFree() {
        for (String nation : List.of("greece", "rome")) {
            Village v = town(4, nation);
            Village.Building b = v.buildings.stream().filter(x -> x.type.equals("barracks")).findFirst().orElseThrow();
            b.job = new Village.Job();
            b.job.startedAt = T0;
            b.job.endsAt = T0 + 600_000;
            long crowns = v.amount("crowns");
            assertEquals("OK", RULES.apply(v, VillageRulesTest.act("finish", Haste.BUILDING, b.id, 0, 0, 1), T0));
            assertEquals(nation.equals("greece"), crowns == v.amount("crowns"));
            assertEquals(300_000, RULES.haste.freeMs(v, Haste.STUDY));
        }
    }

    /** It lasts from a battle won to a battle lost, and only with a nation that has it. */
    @Test
    void afterAVictoryGermansStrikeHarder() {
        Village foe = town(9, "");
        for (Content.NationDef n : CONTENT.nations) {
            Village v = town(9, n.id);
            v.stock.put("supplywagon", 1);
            v.stock.put("heavytank", 1);
            int before = stat(attack(v, foe, false), "heavytank").damage;
            v.victorious = true;
            int after = stat(attack(v, foe, false), "heavytank").damage;
            assertEquals(n.id.equals("germany"), after > before, n.id);
        }
    }

    private static BattleRecord.UnitStat stat(BattleRecord r, String unit) {
        return r.unitStats.stream().filter(s -> s.type.equals(unit)).findFirst().orElseThrow();
    }

    /** In a world war its own unit comes out of the Command Post. */
    @Test
    void everyNationIsDefendedByItsOwnUnitInEveryAge() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int era = Math.max(FIRST, CONTENT.alliances.era); era <= LAST; era++) {
            for (Content.NationDef n : CONTENT.nations) {
                Village v = VillageRulesTest.developed(era);
                v.nation = n.id;
                List<RecordBuilder.Host> hosts = records.hosts(v, 1, List.of(), Map.of()).stream().filter(h -> h.from.equals(WarBase.POST)).toList();
                assertEquals(1, hosts.size());
                Content.UnitDef post = CONTENT.unit(hosts.get(0).unit);
                assertEquals(n.special.replaces, post.defends);
                assertEquals(n.id, hosts.get(0).nation);
                Content.BuildingDef house = CONTENT.building(WarBase.POST);
                assertEquals(house.at(house.top(era)).teaches.get(post.id), hosts.get(0).level);
            }
        }
    }
}
