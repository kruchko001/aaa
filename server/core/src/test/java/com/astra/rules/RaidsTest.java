package com.astra.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** How long there is peace after an attack, what ending a treaty is worth, and what lies where in a town that is attacked. */
class RaidsTest {
    private static final long HOUR = 3_600_000L;
    private static final Content CONTENT = VillageRulesTest.CONTENT;
    private static final VillageRules RULES = VillageRulesTest.RULES;
    private static final Raids RAIDS = new Raids(CONTENT, RULES);

    private static BattleResult went(int percent, boolean core) {
        BattleResult r = new BattleResult();
        r.percent = percent;
        r.coreFelled = core;
        return r;
    }

    @Test
    void peaceComesInThreeSteps() {
        Village v = VillageRulesTest.developed(8);
        assertEquals(List.of(0L, 8L, 12L, 12L, 16L), List.of(went(49, false), went(20, true), went(50, false), went(99, true), went(100, true)).stream()
                .map(r -> RAIDS.peaceMs(v, r) / HOUR).toList());
        assertEquals(0, RAIDS.quietMs(went(10, false)));
        assertEquals(3 * HOUR, RAIDS.quietMs(went(11, false)));
    }

    @Test
    void aBrokenTreatyIsWorthItsTime() {
        assertEquals(List.of(0, 1, 1, 2, 12, 15), List.of(0L, 1L, 89 * 60_000L, 90 * 60_000L, 9 * HOUR, 100 * HOUR).stream().map(CONTENT.rules.raid::broken).toList());
    }

    /** The harvest lies on the fields where it was made, the stores share the rest, and the Storehouse gives up its goods in a fixed order. */
    @Test
    void whatLiesWhere() {
        Village v = VillageRulesTest.developed(8);
        long now = 50 * HOUR;
        for (Village.Building b : v.buildings) {
            b.since = now - HOUR;
        }
        v.resources.put("food", 0L);
        v.resources.put("gold", 100_000L);
        for (Content.CurrencyDef c : CONTENT.currencies) {
            v.resources.remove(c.id);
        }
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        RecordBuilder.Booty booty = RAIDS.booty(v, 8, now, new SplittableRandom(1));
        assertTrue(booty.goods.isEmpty());
        long outside = booty.outside.values().stream().mapToLong(n -> n).sum();
        assertTrue(outside > 0);
        BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), "", booty, 7, new RecordBuilder.Edge());
        int gold = 1;
        long there = 0;
        for (BattleRecord.StructureStat s : r.structures) {
            String made = CONTENT.building(s.type).at(s.level).produces;
            boolean field = CONTENT.resources.stream().anyMatch(x -> x.id.equals(made));
            assertTrue(!field || s.loot[0] + s.loot[1] + s.loot[2] > 0, "something waits in every " + s.type);
            assertTrue(!made.equals("food") || s.loot[gold] == 0);
            there += s.loot[0] + s.loot[1] + s.loot[2];
        }
        assertEquals(Math.min(CONTENT.rules.raid.mostOf("food", 8), 5_000_000L * CONTENT.rules.raid.posted.get(7) / 100), booty.posted.get("food"), "what was won in a war can be lost as well");
        assertEquals(booty.stores.values().stream().mapToLong(n -> n).sum() + outside + booty.posted.values().stream().mapToLong(n -> n).sum(), there);

        // one of ten there are, but one at least and five at most
        VillageRulesTest.stand(v, "storehouse");
        String good = CONTENT.currencies.stream().filter(c -> c.good).findFirst().orElseThrow().id;
        for (int[] pair : new int[][] {{1, 1}, {17, 1}, {30, 3}, {400, 5}}) {
            v.resources.put(good, (long) pair[0]);
            assertEquals(pair[1], RAIDS.booty(v, 8, now, new SplittableRandom(1)).goods.size(), pair[0] + " goods");
        }
        v.resources.put(good, 40L);
        assertEquals(List.of(4, 1), List.of(8, 12).stream().map(age -> RAIDS.booty(v, age, now, new SplittableRandom(1)).goods.size()).toList(), "fewer for somebody much older");
        v.resources.put(good, 400L);
        BattleRecord full = records.build(v, RecordBuilder.layoutOf(v), "", RAIDS.booty(v, 8, now, new SplittableRandom(1)), 7, new RecordBuilder.Edge());
        assertEquals(5, full.structures.stream().filter(s -> s.type.equals("storehouse")).mapToInt(s -> s.wares).sum());
        assertEquals(5, full.wares.size());
    }
}
