package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.AchievementDef;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What a town has done in its whole life. That there are 29 achievements with three tiers that pay only Crowns was given. */
class AchievementTest {
    static final Achievements ALL = RULES.achievements;
    Village v = developed(9);

    String claim(String id) {
        return RULES.apply(v, act("achieve", id, 0, 0, 0, 1), T0);
    }

    @Test
    void everyTierPaysItsCrownsOnce() {
        assertEquals(29, CONTENT.achievements.size());
        for (AchievementDef a : CONTENT.achievements) {
            assertEquals(3, a.targets.size(), a.id);
            v.stats.remove(a.stat);
            assertEquals("NOT_DONE", claim(a.id), a.id);
            for (int tier = 0; tier < 3; tier++) {
                assertEquals(a.targets.get(tier), ALL.target(v, a), a.id);
                v.stats.put(a.stat, a.targets.get(tier) - 1);
                assertEquals("NOT_DONE", claim(a.id), a.id);
                v.stats.put(a.stat, a.targets.get(tier));
                assertTrue(ALL.ready(v, a), a.id);
                Map<String, Long> before = new TreeMap<>(v.resources);
                assertEquals("OK", claim(a.id), a.id);
                before.merge("crowns", (long) a.purse.get(tier), Long::sum);
                assertEquals(before, v.resources, a.id + " pays Crowns and nothing else");
            }
            assertEquals("ALREADY_DONE", claim(a.id), a.id);
            assertTrue(ALL.complete(v, a) && !ALL.ready(v, a), a.id);
        }
        assertEquals("BAD_REQUEST", claim("nothing"));
    }

    /** The whole life counts: what was done before anybody looked at it as well, and all three tiers at once. */
    @Test
    void whatWasDoneBeforeCounts() {
        v.stats.put("cleared", 1_000_000L);
        int waits = ALL.waiting(v);
        AchievementDef a = CONTENT.achievement("lumberjack");
        assertEquals("OK", claim("lumberjack"));
        assertEquals(waits, ALL.waiting(v), "the next tier waits already");
        assertEquals("OK", claim("lumberjack"));
        assertEquals("OK", claim("lumberjack"));
        assertEquals(waits - 1, ALL.waiting(v));
        assertEquals(1_000_000, ALL.progress(v, a));
    }

    /** Shown is the row that runs now, but once a row was long enough nobody can lose the tier any more. */
    @Test
    void whatHasToHappenInARow() {
        AchievementDef a = CONTENT.achievement("streak");
        long first = a.targets.get(0);
        v.stats.put("bestStreak", first - 1);
        v.stats.put("streak", 1L);
        assertEquals(1, ALL.progress(v, a));
        v.stats.put("bestStreak", first);
        v.stats.remove("streak");
        assertEquals(first, ALL.progress(v, a));
        assertEquals("OK", claim("streak"));
        assertEquals(0, ALL.progress(v, a), "the next tier asks for a new row");
    }

    /** What the rules themselves count for it. What battles and allies count, the server's tests show. */
    @Test
    void theTownCounts() {
        CONTENT.resources.forEach(r -> v.resources.put(r.id, 50_000_000L));
        CONTENT.currencies.forEach(c -> v.resources.put(c.id, 50_000L));
        stand(v, "airstrip");
        stand(v, Land.CAMP);
        v.stock.clear();
        ok("train", "fighter", 2);
        Content.TacticDef hired = CONTENT.tactics.stream().filter(t -> t.facility.equals(Land.CAMP) && t.house <= RULES.facilityLevel(v, Land.CAMP) && (t.houseTo == 0 || t.houseTo >= RULES.facilityLevel(v, Land.CAMP))).findFirst().orElseThrow();
        ok("train", hired.id, 1);
        RULES.settle(v, T0 + 40 * 3_600_000L);
        assertEquals(List.of(2L, (long) hired.amounts.get(0)), List.of(v.stats.get("planes"), v.stats.get("mercenaries")));

        long done = v.stats.getOrDefault("dailies", 0L);
        Content.DailyGoalDef g = RULES.daily.goals(v.goalEra).get(0);
        v.resources.put(RULES.daily.pays(v, g), 0L);
        v.count(g.stat, RULES.daily.target(v, g));
        RULES.daily.settle(v, v.goalDay * 86_400_000L);
        assertEquals(done + 1, v.stats.get("dailies"));
    }

    void ok(String type, String target, int count) {
        assertEquals("OK", RULES.apply(v, act(type, target, 0, 0, 0, count), T0), type + " " + target);
    }
}
