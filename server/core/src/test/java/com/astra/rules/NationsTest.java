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

    /** What comes back goes into the stores like everything else: only as much as there is room for. */
    @Test
    void whatTheGreeksGetBackNeedsRoom() {
        Village v = town(9, "greece");
        long price = RULES.land.placePrice(v, CONTENT.building("stables")).get("gold");
        assertTrue(price > 100);
        for (long room : new long[] {price, 1}) {
            v.resources.put("gold", RULES.storage(v, "gold") - room + price);
            assertEquals("OK", RULES.apply(v, VillageRulesTest.spot(v, "stables"), VillageRulesTest.T0));
            assertEquals("OK", RULES.apply(v, VillageRulesTest.act("finish", "building", v.buildings.get(v.buildings.size() - 1).id, 0, 0, 1), VillageRulesTest.T0));
            assertEquals(RULES.storage(v, "gold") - room + Math.min(room, price / 20), v.amount("gold"));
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

    /**
     * Greeks end the last minutes of whatever is built or learned for nothing, others only the last five: 15 minutes in the fourth age, 5 more with every age after it. Lessons of the
     * University, training, trips and the like cost everybody the same, to the last minute.
     */
    @Test
    void theLastMinutesOfWorkAreFree() {
        for (String nation : List.of("greece", "rome")) {
            Village v = town(4, nation);
            Village.Building b = v.buildings.stream().filter(x -> x.type.equals("barracks")).findFirst().orElseThrow();
            b.job = new Village.Job();
            b.job.startedAt = T0;
            b.job.endsAt = T0 + 600_000;
            long crowns = v.amount("crowns");
            assertEquals("OK", RULES.apply(v, VillageRulesTest.act("finish", Haste.BUILDING, b.id, 0, 0, 1), T0));
            assertEquals(nation.equals("greece"), crowns == v.amount("crowns"));
            for (int era : new int[] {4, 5, 18}) {
                Village grown = town(era, nation);
                long free = nation.equals("greece") ? (era - 1) * 5 * 60_000L : 300_000;
                for (String what : List.of(Haste.BUILDING, Haste.CLEARING, Haste.PAVING, Haste.STUDY, Haste.SECOND_STUDY, "library", "library+", Growth.CASTLE, Command.LESSON, Command.ACADEMY, Command.DRONES,
                        Museum.HOUSE, Depot.VAULT, Haste.REST + "alexander")) {
                    assertEquals(free, RULES.haste.freeMs(grown, what), what + " in age " + era);
                    assertEquals(0, RULES.haste.crownsToEnd(grown, what, free), what);
                    assertTrue(RULES.haste.crownsToEnd(grown, what, free + 1000) > 0, what);
                }
                for (String what : List.of("university", "university+", Haste.QUEUE + "barracks", Manufactory.ORDER, Haste.SENDING, Haste.ERRAND, Haste.RIPENING, Haste.VOYAGE)) {
                    assertEquals(0, RULES.haste.freeMs(grown, what), what);
                    assertEquals(1, RULES.haste.crownsToEnd(grown, what, 1000), what);
                }
            }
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

    /** Where the United Nations have fallen, one soldier each comes whom only one nation has: who they are and how good, the research says. */
    @Test
    void eightNationsSendSomebodyWhenTheirHouseFalls() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        for (int era : new int[] {CONTENT.building("unitednations").at(1).era, LAST}) {
            Village v = VillageRulesTest.developed(era);
            v.nation = "japan";
            Village.Building wonder = VillageRulesTest.stand(v, "unitednations");
            RecordBuilder.Edge edge = new RecordBuilder.Edge();
            edge.hosts = records.homeHosts(v);
            BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), v.nation, Map.of(), 1, edge);
            List<String> sent = new java.util.ArrayList<>();
            for (BattleRecord.StructureStat s : r.structures) {
                for (BattleRecord.GuardGroup g : s.avengers) {
                    BattleRecord.UnitStat u = r.unitStats.get(g.stat);
                    Content.SpecialDef own = CONTENT.nation(g.nation).special;
                    assertEquals("unitednations", s.type);
                    assertEquals("post" + own.replaces, u.type);
                    assertEquals(List.of(own.post.get(u.level - 1).hp, own.post.get(u.level - 1).damage), List.of(u.hp, u.damage), g.nation);
                    sent.add(g.count + " " + g.nation + " " + u.level);
                }
            }
            assertEquals(List.of("1 greece 9", "1 france 9", "1 japan 10", "1 germany 10", "1 rome 10", "1 china 10", "1 korea 10", "1 england 10"), sent);
            wonder.level--;
            assertTrue(records.homeHosts(v).stream().noneMatch(h -> h.from.equals("unitednations")), "nobody comes to a building site");
        }
    }

    /** Where a Unisphere has fallen, one of the best coalitions that defend comes, with twice as many as in a war. Each battle draws another one, and the same battle always the same. */
    @Test
    void oneOfTheBestCoalitionsComesWhenTheUnisphereFalls() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Village v = VillageRulesTest.developed(LAST);
        Village.Building wonder = VillageRulesTest.stand(v, "unisphere");
        Village.Building embassy = v.buildings.stream().filter(b -> b.type.equals(Goods.EMBASSY)).findFirst().orElseThrow();
        v.buildings.removeIf(b -> b.type.equals(Goods.EMBASSY) && b != embassy);
        embassy.level = 7;
        v.unitLevels.keySet().removeIf(id -> id.startsWith("a-"));
        assertEquals(java.util.Set.of("6 chariotarcher 1", "16 toa 1", "4 urumi 1", "4 t34 1", "8 md500 1"), sent(records, v));
        embassy.level = 2;
        assertEquals(java.util.Set.of("6 chariotarcher 1", "16 toa 1"), sent(records, v), "the others are not known yet");
        embassy.level = 7;
        v.unitLevels.putAll(Map.of("a-maori", 8, "a-russians", 8, "a-indians", 7, "a-aztecs", 8));
        assertEquals(java.util.Set.of("32 toa 8", "4 t34 8"), sent(records, v));
        wonder.level--;
        assertTrue(sent(records, v).isEmpty(), "nobody comes to a building site");
        v.buildings.remove(embassy);
        wonder.level++;
        assertTrue(sent(records, v).isEmpty(), "without an Embassy there are no coalitions");
    }

    private static java.util.Set<String> sent(RecordBuilder records, Village v) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.hosts = records.homeHosts(v);
        for (int seed = 0; seed < 60; seed++) {
            List<String> once = avengers(records.build(v, RecordBuilder.layoutOf(v), "", Map.of(), seed, edge));
            assertEquals(once, avengers(records.build(v, RecordBuilder.layoutOf(v), "", Map.of(), seed, edge)));
            assertTrue(once.size() <= 1);
            seen.addAll(once);
        }
        return seen;
    }

    private static List<String> avengers(BattleRecord r) {
        return r.structures.stream().filter(s -> s.type.equals("unisphere")).flatMap(s -> s.avengers.stream())
                .map(g -> g.count + " " + r.unitStats.get(g.stat).type + " " + r.unitStats.get(g.stat).level).toList();
    }

    /** Out of a Blacksmith that has fallen come those whom only its nation has, as good as the Command Post of the town makes them; where there is none they are of the third level. */
    @Test
    void aFallenBlacksmithSendsWhomOnlyItsNationHas() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Map<String, Integer> many = Map.of("soldier", 4, "archer", 3, "cavalry", 2);
        for (Content.NationDef n : CONTENT.nations) {
            for (int post : new int[] {0, 1, 9}) {
                Village v = VillageRulesTest.developed(LAST);
                v.nation = n.id;
                v.learned.put("tech-resistance", 5);
                v.buildings.removeIf(b -> b.type.equals(WarBase.POST));
                if (post > 0) {
                    VillageRulesTest.stand(v, WarBase.POST, post);
                }
                BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), n.id, Map.of(), 1, new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false)));
                BattleRecord.StructureStat smith = r.structures.stream().filter(s -> s.type.equals(VillageRules.BLACKSMITH)).findFirst().orElseThrow();
                assertEquals(1, smith.avengers.size());
                BattleRecord.GuardGroup g = smith.avengers.get(0);
                BattleRecord.UnitStat u = r.unitStats.get(g.stat);
                String who = "post" + n.special.replaces;
                int level = post == 0 ? 3 : CONTENT.building(WarBase.POST).at(post).teaches.get(who);
                Content.UnitLevel own = n.special.post.get(level - 1);
                assertEquals(List.of(who, level, many.get(n.special.replaces), n.id), List.of(u.type, u.level, g.count, g.nation), n.id);
                assertEquals(List.of(own.hp, own.damage), List.of(u.hp, u.damage), n.id);
            }
        }
    }
}
