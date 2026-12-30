package com.astra.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import com.astra.sim.BattleRecord;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The towns of the campaign. Whoever lives there has buildings that no player can have, and all their numbers are those of the research. */
class CampaignTest {
    private static final Content CONTENT = VillageRulesTest.CONTENT;
    private static final RecordBuilder RECORDS = new RecordBuilder(CONTENT, VillageRulesTest.RULES);
    /** How much all buildings that count can take together, and how much all walls and gates: added up from the configuration of the research, building by building. */
    private static final String STRENGTH = """
            fertile-crescent 1380 22200, assyria 1380 19800, upper-euphrates 1680 24960, nineveh 3480 30480, babylonia 5220 38880, diyala 4820 51360, sumeria 2620 85920,
            lower-tigris 4420 51360, uruk 3560 127200, susa 6760 130560, ur 8660 380160, abu 14810 121440, berenice 17655 169680, dakhla 20980 143040, kharga 15990 132240,
            thebes 17315 142080, sawu 21625 140400, abydos 17200 200400, bahariya 21695 194160, amarna 21760 114960, memphis 26510 315360, avaris 28720 360000,
            damanhur 23930 339360, macedonia 42080 536640, crete 30850 1152000, epirus 52540 576480, thessaly 29110 1263360, troy 28090 815040, miletus 40850 593280,
            rhodes 30980 929280, aetolia 37650 478080, thermopylae 34790 693120, corinth 68705 751680, thebes-boeotia 34755 673920, athens 46635 1610240,
            guilin 66275 1237200, changsha 56000 1395360, capital-of-shu 68365 1992400, wuhan 62795 509520, wuxi 54880 1300160, capital-of-wu 102050 1580320,
            xiangyang 63970 1123920, capital-of-wei 122545 1738880, changan 114345 2692800, the-silk-road 157400 1862080, taiyuan 102025 2138400, yangdu 119285 1782880,
            fanyang 136830 2099840, orkney 118830 1684320, lindisfarne 107330 1311200, dublin 112730 1506560, london 120725 1309440, dorestad 123005 2075000,
            hamburg 118905 1667220, cologne 121495 1804860, paris 139085 2557440""";

    private static BattleRecord attack(String stop) {
        Content.MissionDef m = CONTENT.mission(stop);
        return RECORDS.build(VillageRulesTest.developed(m.era), m.layout, m.nation, m.loot, 1);
    }

    private static List<BattleRecord.StructureStat> all(BattleRecord r, String type) {
        return r.structures.stream().filter(s -> s.type.equals(type)).toList();
    }

    /** Who they are, as "clubman 84/12". */
    private static String who(BattleRecord r, BattleRecord.StructureStat s) {
        BattleRecord.UnitStat u = r.unitStats.get(s.guards.get(0).stat);
        return u.type + " " + u.hp + "/" + u.damage;
    }

    @Test
    void everyTownIsAsStrongAsInTheResearch() {
        List<String> found = new ArrayList<>();
        for (Content.MissionDef m : CONTENT.missions) {
            long houses = 0;
            long walls = 0;
            for (BattleRecord.StructureStat s : attack(m.id).structures) {
                Content.BuildingDef def = CONTENT.building(s.type);
                walls += def.is("wall") ? s.hp : 0;
                houses += def.is("wall") || def.is("trap") ? 0 : s.hp;
            }
            found.add(m.id + " " + houses + " " + walls);
        }
        assertEquals(STRENGTH.replaceAll(",\\s+", "\n"), String.join("\n", found));
    }

    /** Two weak ones in the very first town, two to five in the others of the first map: all of them once, as soon as somebody is twenty tiles away from the walls. */
    @Test
    void whoeverLivesInACenterOfTheFirstMapComesOutOnce() {
        Map<String, String> who = Map.of("fertile-crescent", "2 clubman 75/8", "assyria", "5 clubman 84/12", "uruk", "4 clubman 84/12", "sumeria", "5 clubman 84/12", "ur", "2 clubman 84/12");
        who.forEach((stop, sent) -> {
            BattleRecord r = attack(stop);
            BattleRecord.StructureStat s = all(r, "towncenter").get(0);
            assertEquals(1, s.guards.size(), stop);
            assertEquals(sent, s.guards.get(0).count + " " + who(r, s), stop);
            assertEquals(0, s.endless, "they do not come again: " + stop);
            assertEquals(23_000, s.guards.get(0).reach, stop);
            assertEquals(0, s.damage, "nobody shoots from there: " + stop);
        });
        BattleRecord giza = attack("memphis");
        assertTrue(all(giza, "towncenter").get(0).guards.isEmpty(), "nobody lives in the center of any later map");
    }

    @Test
    void theirCampsSendWaveAfterWave() {
        Set<String> seen = new TreeSet<>();
        for (Content.MissionDef m : CONTENT.missions) {
            BattleRecord r = attack(m.id);
            for (BattleRecord.StructureStat s : r.structures) {
                if (!s.guards.isEmpty() && s.hp == 1_400 || s.hp == 8_000 && s.type.equals("stables")) {
                    assertEquals(1, s.endless);
                    seen.add(s.type + " " + s.hp + ": " + s.guardWave + " " + who(r, s) + ", most " + s.guardMost + ", " + s.guardRange + ", " + Math.round(s.guardFirst * r.tickMs / 100_000.0) + " s, " + Math.round(s.guardPeriod * r.tickMs / 100_000.0) + " s");
                }
            }
        }
        assertEquals(List.of("garrison 1400: 3 clubman 84/12, most 6, 12000, 10 s, 40 s", "garrison 1400: 3 rockchucker 68/6, most 6, 12000, 10 s, 40 s",
                "stables 8000: 2 elephant 4800/72, most 6, 26000, 20 s, 20 s"), List.copyOf(seen));
    }

    /** Those on a lookout throw rocks, and no rock reaches a plane. From a Tower like ours, and from a fort, somebody shoots at whatever comes. */
    @Test
    void rocksReachNoPlane() {
        assertEquals("ground 2", aim(attack("fertile-crescent"), "tower"));
        assertEquals("ground 20", aim(attack("assyria"), "tower"));
        assertEquals("all 40", aim(attack("abu"), "tower"));
        assertEquals("ground+air 260", aim(attack("capital-of-shu"), "castle"));
    }

    /** What a building is for whoever hits some of them harder. What is only asked for by its name in the research has no mark in a battle, and must not become one that nobody knows. */
    @Test
    void onlyWhatSomebodyAsksForIsAMark() {
        for (Content.MissionDef m : CONTENT.missions) {
            for (BattleRecord.StructureStat s : attack(m.id).structures) {
                assertEquals(0, s.traits >>> CONTENT.traits.size(), s.type + " in " + m.id);
            }
        }
        BattleRecord r = RECORDS.build(VillageRulesTest.developed(18), RecordBuilder.layoutOf(VillageRulesTest.developed(18)), "", Map.of(), 1);
        r.structures.forEach(s -> assertEquals(0, s.traits >>> CONTENT.traits.size(), s.type));
        assertEquals(List.of("building", "resistant_to_aircraft", "resistant_to_damage_spells", "town_hall", "vulnerable_to_bazookas"),
                CONTENT.traits.stream().filter(word -> (all(r, "towncenter").get(0).traits >> CONTENT.traits.indexOf(word) & 1) != 0).toList());
    }

    private static String aim(BattleRecord r, String type) {
        BattleRecord.StructureStat s = all(r, type).get(0);
        return s.aims + " " + s.damage;
    }

    /** A fort shoots for itself; in two of them the maps of the research have a general as well, and those hit as much harder as a Castle of the first level does with one. */
    @Test
    void aGeneralWaitsInTwoForts() {
        Set<String> led = new HashSet<>();
        int forts = 0;
        for (Content.MissionDef m : CONTENT.missions) {
            BattleRecord r = attack(m.id);
            for (BattleRecord.StructureStat s : all(r, "castle").stream().filter(s -> s.hp == 5_800).toList()) {
                assertEquals(s.guards.isEmpty() ? 260 : 274, s.damage);
                forts++;
                if (!s.guards.isEmpty()) {
                    assertEquals("1 genghiskhan 8400/135", s.guards.get(0).count + " " + who(r, s));
                    led.add(m.id);
                }
            }
        }
        assertEquals(Set.of("wuhan", "capital-of-wei"), led);
        assertTrue(forts > led.size(), "there are " + forts);
    }

    /** The maps of the research say whose a town is. That changes what it looks like, and nothing else. */
    @Test
    void theNationOfATownIsOnlySeen() {
        Map<String, Integer> towns = new TreeMap<>();
        for (Content.MissionDef m : CONTENT.missions) {
            towns.merge(m.campaign + ": " + m.nation, 1, Integer::sum);
            BattleRecord r = attack(m.id);
            assertEquals(m.nation, r.defenderNation);
            r.defenderNation = "";
            assertEquals(Golden.JSON.<JsonNode>valueToTree(RECORDS.build(VillageRulesTest.developed(m.era), m.layout, "", m.loot, 1)), Golden.JSON.<JsonNode>valueToTree(r), m.id);
        }
        assertEquals("{Peloponnesian War: greece=12, Ruling the Nile: =12, The Fertile Crescent: =11, The Viking Conquests: england=4, The Viking Conquests: france=1, "
                + "The Viking Conquests: germany=3, Three Kingdoms: china=13}", towns.toString());
    }

    /** Every store has the same share of what lies in the town, but no more than it has room for: as in the maps of the research. */
    @Test
    void theStockLiesWhereItLiesInTheResearch() {
        BattleRecord sumeria = attack("sumeria");
        assertEquals("center 268/400, houses 100/100 100/100, food 266 266, gold 400", stock(sumeria));
        assertEquals("center 275/150, houses 100/100 100/100, food 275, gold 150", stock(attack("diyala")));
        for (Content.MissionDef m : CONTENT.missions) {
            BattleRecord r = attack(m.id);
            for (int k = 0; k < 2; k++) {
                long there = 0;
                for (BattleRecord.StructureStat s : r.structures) {
                    there += s.loot[k];
                }
                assertEquals(m.loot.getOrDefault(CONTENT.resources.get(k).id, 0L), there, m.id);
            }
        }
    }

    private static String stock(BattleRecord r) {
        List<String> houses = all(r, "house").stream().map(s -> s.loot[0] + "/" + s.loot[1]).toList();
        List<String> food = all(r, "mill").stream().map(s -> "" + s.loot[0]).toList();
        List<String> gold = all(r, "market").stream().map(s -> "" + s.loot[1]).toList();
        BattleRecord.StructureStat center = all(r, "towncenter").get(0);
        return "center " + center.loot[0] + "/" + center.loot[1] + ", houses " + String.join(" ", houses) + ", food " + String.join(" ", food) + ", gold " + String.join(" ", gold);
    }
}
