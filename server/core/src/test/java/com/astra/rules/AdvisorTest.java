package com.astra.rules;

import static com.astra.rules.LandTest.copy;
import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.grown;
import static com.astra.rules.VillageRulesTest.living;
import static com.astra.rules.VillageRulesTest.place;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.rules.Advisor.Tip;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** What could be built next. The rules themselves say whether an idea was a good one. */
class AdvisorTest {
    static final Advisor ADVISOR = RULES.advisor;

    /** With more than enough of everything, so that only the rules can refuse. */
    private static Village rich(Village v) {
        for (Content.NamedDef r : CONTENT.resources) {
            v.resources.put(r.id, 1_000_000_000_000L);
        }
        for (Content.CurrencyDef c : CONTENT.currencies) {
            v.resources.put(c.id, 1_000_000L);
        }
        for (int i = 0; i < 3; i++) { // and with citizens for one more job
            stand(v, "house", 1);
        }
        return v;
    }

    private static Action build(Village v, BuildingDef def) {
        for (int at = 0; at < 60 * 60; at++) {
            if (RULES.free(v, def, 0, at % 60, at / 60, -1)) {
                return place(def.id, at % 60, at / 60);
            }
        }
        throw new AssertionError("no room for " + def.id);
    }

    private static Action upgrade(int building) {
        return act("upgrade", "", building, 0, 0, 1);
    }

    /** What it names can be paid just so: walls sometimes in food. */
    private static Action upgrade(Tip t) {
        return act("upgrade", t.def.is("wall") && t.price.containsKey("food") ? "food" : "", t.building, 0, 0, 1);
    }

    private static String type(BuildingDef def) {
        return def.group > 0 ? "wonder " + def.group : def.id;
    }

    @Test
    void everyIdeaCanBeFollowedForItsPriceAndNoneIsMissing() {
        for (int era = 1; era <= CONTENT.eras.size(); era++) {
            for (Village start : List.of(rich(grown(era)), rich(developed(era)), rich(living(era)))) {
                List<Tip> tips = ADVISOR.tips(start, T0);
                for (Tip t : tips) {
                    Village v = copy(start);
                    String name = t.def.id + " " + t.level + " in age " + era;
                    assertEquals("OK", RULES.apply(v, t.building == 0 ? build(v, t.def) : upgrade(t), T0), name);
                    Village.Building b = t.building == 0 ? v.buildings.get(v.buildings.size() - 1) : v.at(t.building);
                    Village.Job job = t.def.is(Land.ROAD) && t.building > 0 ? v.paving : b.job;
                    assertTrue(job != null || b.level == t.level, name);
                    for (Content.NamedDef r : CONTENT.resources) {
                        if (r.id.equals("oil") || !t.def.id.equals("road")) {
                            assertEquals(t.price.getOrDefault(r.id, 0L), start.amount(r.id) - v.amount(r.id), name + " costs " + r.id);
                        }
                    }
                }
                Set<String> known = tips.stream().map(t -> type(t.def)).collect(Collectors.toSet());
                assertEquals(known.size(), tips.size(), "one line for each kind");
                for (BuildingDef def : CONTENT.buildings) {
                    if (!known.contains(type(def)) && !def.category.equals(EventBuildings.EVENT)) { // those wait in the inventory
                        Village v = copy(start);
                        assertFalse(RULES.apply(v, build(v, def), T0).equals("OK"), def.id + " could be built in age " + era);
                        for (Village.Building b : start.buildings) {
                            assertFalse(b.type.equals(def.id) && RULES.apply(copy(start), upgrade(b.id), T0).equals("OK"), def.id + " could be better in age " + era);
                        }
                    }
                }
            }
        }
    }

    @Test
    void theMostUsefulStandsFirst() {
        Village v = Village.create(CONTENT, T0);
        List<Tip> tips = ADVISOR.tips(v, T0);
        assertEquals(Set.of("barracks", "house", "tower"), tips.subList(0, 3).stream().map(t -> t.def.id).collect(Collectors.toSet()), "what the guide asks for");
        assertEquals("towncenter", tips.get(tips.size() - 1).def.id, "the next age waits for everything else");
        for (Village any : List.of(v, rich(grown(4)), rich(living(9)), rich(living(18)))) {
            Tip before = null;
            for (Tip t : ADVISOR.tips(any, T0)) {
                assertTrue(before == null || before.rank > t.rank || before.rank == t.rank && before.crowns <= t.crowns, "by use, then by price");
                before = t;
            }
        }
        v.stats.put("built:barracks", 1L);
        assertFalse(ADVISOR.tips(v, T0).get(0).def.id.equals("barracks"), "a quest that is done asks for nothing");
    }

    @Test
    void ofManyThatStandTheLowestIsNamed() {
        Village v = rich(grown(5));
        int limit = CONTENT.building("tower").maxByEra.get(4);
        for (int i = 0; i < limit; i++) {
            stand(v, "tower", i == 1 ? 1 : 2);
        }
        Tip t = tip(v, "tower");
        assertEquals(2, t.level);
        assertEquals(1, v.at(t.building).level);
        v.at(t.building).job = new Village.Job();
        assertEquals(3, tip(v, "tower").level, "the next one while somebody works on it");
        v.buildings.remove(v.buildings.size() - 1);
        assertEquals(0, tip(v, "tower").building, "one more comes before a better one");
        stand(v, "wall", 1);
        assertEquals(2, tip(v, "wall").level, "but there are so many walls that they get better first");
    }

    /** Walls can be paid in gold or in food: what the town has enough of is named, then what is the cheaper one, and gold if nothing speaks against it. */
    @Test
    void aWallIsNamedWithThePriceTheTownCanPay() {
        Village v = rich(grown(5));
        stand(v, "wall", 1);
        long each = CONTENT.building("wall").at(2).cost.get("gold");
        assertEquals(Map.of("gold", each), tip(v, "wall").price);
        v.resources.put("gold", each - 1);
        assertEquals(Map.of("food", each), tip(v, "wall").price);
        assertEquals(tip(v, "wall").price, tip(v, "wall").list, "and nothing is cheaper than usual with that");
        v.resources.put("food", each - 200);
        assertEquals(Map.of("gold", each), tip(v, "wall").price, "less is missing of it");
        rich(v);
        v.learned.put("tech-compartmentalizedproduction", 2); // 5 % less food for buildings
        assertEquals(Map.of("food", each - each / 20), tip(v, "wall").price);
        assertEquals(5, Advisor.saved(tip(v, "wall")));
    }

    private static Tip tip(Village v, String type) {
        return ADVISOR.tips(v, T0).stream().filter(t -> t.def.id.equals(type)).findFirst().orElseThrow();
    }

    @Test
    void whatTheTownPaysLess() {
        Village v = rich(grown(5));
        stand(v, Laws.PARLIAMENT);
        assertTrue(ADVISOR.tips(v, T0).stream().noneMatch(Advisor::reduced), "nothing without a law");
        Content.LawDef law = CONTENT.laws.laws.stream().filter(l -> l.gives.stream().anyMatch(g -> g.kind.equals("off:defence"))).findFirst().orElseThrow();
        v.laws.put(law.id, 3);
        int off = law.gives.get(0).levels.get(2);
        for (Tip t : ADVISOR.tips(v, T0)) {
            boolean defence = t.def.category.equals("defence") && !t.def.is("wall");
            assertEquals(defence, Advisor.reduced(t), t.def.id);
            if (defence) {
                t.list.forEach((good, n) -> assertEquals(Math.max(0, n - off), t.price.getOrDefault(good, 0L), t.def.id));
            }
        }
    }
}
