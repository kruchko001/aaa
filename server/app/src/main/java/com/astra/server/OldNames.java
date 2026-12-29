package com.astra.server;

import com.astra.rules.Council;
import com.astra.rules.Growth;
import com.astra.rules.Museum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Up to schema 4 a town was written with other names, and some buildings and units began in another age. Up to schema 6 a battle
 * brought three stars at most, there was a troop that is gone, and artifacts were polished. Nothing else in the game knows about any of it.
 */
final class OldNames {
    /** Trained in the Airstrip once; now drones are flown from the Drone Factory and nobody trains them. */
    static final String DRONE = "drone";
    private static final int DRONE_ERA = 16;
    private static final Map<String, Long> DRONE_PRICE = Map.of("gold", 8_900L, "oil", 1_000L);
    /** What the second and the third level cost at the War Academy. */
    private static final List<Map<String, Long>> DRONE_LEVELS = List.of(Map.of("food", 15_000_000L, "gold", 10_000_000L), Map.of("food", 18_000_000L, "gold", 12_000_000L));
    private static final Map<String, String> STAR_QUESTS = Map.of("stars-6", "stars-10", "stars-18", "stars-30", "stars-45", "stars-75", "stars-90", "stars-150",
            "stars-135", "stars-225", "stars-183", "stars-305");
    /** The quests of the ages ask for the same things now, and pay for them. */
    private static final Set<String> QUESTS_GONE = Set.of("alliance", "works", "well", "sky", "flak", "university-1", "wonder-4");
    /** So many ages later the first Bunker is built now: at the same age it has as many levels less. */
    private static final int BUNKERS_LATER = 3;
    /** The last level of a benefit of an artifact, and the best tier of one that has been crafted. */
    private static final int LEVELS = 10;
    private static final int BEST_CRAFTED = 3;
    private static final Map<String, String> NEW = new HashMap<>();
    /** Levels are counted from the first age of a thing: where that has moved, the level moves with it, but never below 1. */
    private static final Map<String, Integer> BUILDINGS = Map.ofEntries(Map.entry("waracademy", -3), Map.entry("catapult", -2), Map.entry("ballistatower", -1),
            Map.entry("garrison", -1), Map.entry("wall", -1), Map.entry("bunker", 1), Map.entry("commandpost", 1), Map.entry("oilwell", -5), Map.entry("oilrefinery", -5));
    private static final Map<String, Integer> UNITS = Map.of("archer", -1, "batteringram", -3, "rangedcav", -1, "supplywagon", -3, "machinegun", 1,
            "bazooka", 1, "heavytank", -1, "bomber", 2, "attackheli", 2);
    private static final Set<String> KEEP = Set.of("from"); // a name somebody has given to themselves

    static {
        String[] pairs = """
                starhearth towncenter lodge house grove farm quarry caravan aetherwell oilwell granary mill depot market aethervault oilrefinery
                musterhall barracks muster barracks engineyard factory yard factory skydock airstrip sanctum waracademy archive blacksmith pactgate alliancegate
                spoilkeep commandpost sentinel tower cinderpot catapult prism ballistatower guardpost garrison burrow bunker longeye snipertower skyhook airdefense
                cometrack missilesilo snare spiketrap rampart wall roundhouse councilchambers keep castle academy university findhall museum workshop manufactory
                stonechoir stonehenge firststep pyramids hanginggreen hanginggardens sandcircle colosseum whitecolumns acropolis quietarmy terracottaarmy
                innercourt forbiddencity rootspire angkorwat bellhouse notredame lacetower eiffeltower torchbearer statueofliberty archofmarch brandenburggate
                fivewalls pentagon glasscouncil unitednations onionhall kremlin needle spaceshuttle shellhouse operahouse starferry spaceneedle
                sailtower burjalarab greenneedle taipei101 petalhall stadiumaustralia
                harvest food alloy gold aether oil shards fragments parts materials
                warden soldier slinger archer ramhorn batteringram skiff rangedcav mender supplywagon colossus cavalry thunderer lightsiege rattler machinegun
                breacher bazooka ironback heavytank outrider armoredcar hailcart mrl kestrel fighter nightfall bomber drumwing attackheli gnat drone
                shieldmaiden joanofarc hussar alexander orlok nobunaga swordsaint churchill
                mend firstaid starfall barrage surge assaultrally cometfall demolition
                tarnholt greece skarnfell germany vesperi japan corvane rome lorimere china osierfold england umbrel korea halcyre france
                spoils warLoot captains generals gear munitions marvels wonders
                g-muster g-barracks g-kiln g-assyria g-lodge g-house g-watch g-tower g-archive g-blacksmith pact alliance hooks flak marvel-1 wonder-1
                captain-1 general-1 academy-1 university-1 gear-1 munition-1 marvel-4 wonder-4
                cold-kiln assyria reedmarch upper-euphrates split-tower nineveh night-orchard babylonia glass-shore sumeria hollow-choir uruk tall-lantern susa
                orrery-gate ur salt-stair medja bell-below abu smoke-parish thebes long-gallery abydos iron-orchard memphis clockmakers-rest thrace gale-yard crete
                copper-mile troy ninth-signal athens white-kettle nanhai sleeping-battery changsha high-tether wuhan mirror-field fanyang choir-of-wires orkney
                hive-over-hessel lindisfarne self-made-gate london second-star paris
                furrows croprotation cellars banking coats chivalry whetstones castiron footings fortification ranging machinery rounds partisans lenses battletactics
                tolls internationalism plumb construction drills standingarmy lamps microprocessor floors savings plates armoreddivision barrels heavyweaponry
                frames payloads sights aviation orla-1 catherine-1 orla-2 catherine-2 orla-3 catherine-3 bram-1 saladin-1 bram-2 saladin-2 bram-3 saladin-3
                sefa-1 moctezuma-1 sefa-2 moctezuma-2 sefa-3 moctezuma-3 idris-1 hannibal-1 idris-2 hannibal-2 runa-1 leonardo-1 runa-2 leonardo-2 runa-3 leonardo-3
                pell-1 amelia-1 pell-2 amelia-2
                f-bowl f-drum f-blade f-sword f-stone f-map f-seal f-ring f-gem f-diamond f-map f-lyre
                c-ada c-hatshepsut c-ivo c-hammurabi c-mirre c-babbage c-joss c-leonidas c-wen c-lovelace c-tove c-wake c-dag c-chingshih c-hild c-boudica
                c-caro c-musashi c-bo c-churchill c-nell c-nobel c-yan c-earhart c-eda c-galilei c-orm c-eleanor c-lio c-yisunsin c-suri c-bruce c-noor c-kongqiu
                g-vest m-camouflage g-edge m-hte g-kit m-kit g-charm m-relay g-skirt m-lining g-core m-explosive g-tank m-seats g-rack m-optics
                """.strip().split("\\s+");
        for (int i = 0; i < pairs.length; i += 2) {
            NEW.put(pairs[i], pairs[i + 1]);
        }
    }

    private OldNames() {}

    /** Also what stands behind a colon: {@code level:starhearth}, {@code hp:muster}. */
    private static String now(String name) {
        int colon = name.indexOf(':');
        String last = name.substring(colon + 1);
        return name.substring(0, colon + 1) + NEW.getOrDefault(last, last);
    }

    private static JsonNode renamed(JsonNode node, String key) {
        if (node.isTextual()) {
            return KEEP.contains(key) ? node : TextNode.valueOf(now(node.asText()));
        }
        if (node instanceof ArrayNode list) {
            for (int i = 0; i < list.size(); i++) {
                list.set(i, renamed(list.get(i), key));
            }
        } else if (node instanceof ObjectNode object) {
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            Map<String, JsonNode> fields = new java.util.LinkedHashMap<>();
            for (String name : names) {
                fields.put(now(name), renamed(object.get(name), name));
            }
            object.removeAll();
            object.setAll(fields);
        }
        return node;
    }

    static void bringUpToDate(ObjectNode town) {
        renamed(town, "");
        for (JsonNode b : town.withArray("buildings")) {
            int level = b.path("level").asInt();
            if (level > 0) {
                ((ObjectNode) b).put("level", Math.max(1, level + BUILDINGS.getOrDefault(b.path("type").asText(), 0)));
            }
        }
        ObjectNode levels = town.withObject("/unitLevels");
        UNITS.forEach((unit, by) -> {
            if (levels.has(unit)) {
                levels.put(unit, Math.max(1, levels.get(unit).asInt() + by));
            }
        });
        for (JsonNode g : town.withArray("guests")) {
            ((ObjectNode) g).put("level", Math.max(1, g.path("level").asInt() + UNITS.getOrDefault(g.path("unit").asText(), 0)));
        }
        ArrayNode claimed = town.withArray("claimed");
        for (int i = 0; i < claimed.size(); i++) { // the one quest that had the name of a building
            if (claimed.get(i).asText().equals("factory")) {
                claimed.set(i, TextNode.valueOf("works"));
            }
        }
        // the one house that did both is now a Blacksmith for the troops and a Library for what is learned
        ObjectNode lessons = town.withObject("/lessons");
        if (lessons.has("blacksmith")) {
            lessons.set("library", lessons.remove("blacksmith"));
        }
        // a town that has seen many things keeps up with those who begin now
        ObjectNode resources = town.withObject("/resources");
        resources.put("crowns", 50 + 10 * town.withArray("claimed").size());
    }

    // ------------------------------------------------------------------ from schema 6 to 7

    /** What the Library taught before it was as large as it is now, and the masters of the University, each with a few lessons of their own. */
    private static final Set<String> OLD_LESSONS = Set.of("croprotation", "banking", "chivalry", "castiron", "fortification", "machinery", "partisans", "battletactics",
            "internationalism", "construction", "standingarmy", "microprocessor", "savings", "armoreddivision", "heavyweaponry", "payloads", "aviation");
    private static final Set<String> OLD_MASTERS = Set.of("catherine", "saladin", "moctezuma", "hannibal", "leonardo", "amelia");
    /** So many levels of them came with each age, from the first one on in which there was any; every later age had as many as the last one here. */
    private static final Map<String, List<Integer>> OLD_LEVELS = Map.of(Growth.LIBRARY, List.of(31, 33, 33, 37, 43), Growth.UNIVERSITY, List.of(20, 24, 26));
    private static final Map<String, Integer> OLD_START = Map.of(Growth.LIBRARY, 5, Growth.UNIVERSITY, 7);

    /** Which house has taught this once; null for what is still there. */
    static String schoolOf(String subject) {
        int dash = subject.indexOf('-');
        return OLD_LESSONS.contains(subject) ? Growth.LIBRARY : dash > 0 && subject.length() == dash + 2 && OLD_MASTERS.contains(subject.substring(0, dash)) ? Growth.UNIVERSITY : null;
    }

    /** How many levels there were to learn up to that age. */
    static long lessonsUpTo(String school, int era) {
        List<Integer> each = OLD_LEVELS.get(school);
        return IntStream.rangeClosed(OLD_START.get(school), era).mapToLong(e -> each.get(Math.min(each.size() - 1, e - OLD_START.get(school)))).sum();
    }

    /** Three stars were everything there was to win, now it is five. */
    private static int ofFive(int ofThree) {
        return (ofThree * 5 + 2) / 3;
    }

    private static void give(ObjectNode town, Map<String, Long> what, long times) {
        ObjectNode resources = town.withObject("/resources");
        if (times > 0) {
            what.forEach((r, n) -> resources.put(r, resources.path(r).asLong() + n * times));
        }
    }

    /** What somebody has paid for troops that are gone comes back, even if there is no room for it. */
    static Map<String, Long> worth(String unit, long count) {
        Map<String, Long> all = new HashMap<>();
        if (unit.equals(DRONE)) {
            DRONE_PRICE.forEach((r, n) -> all.put(r, n * count));
        }
        return all;
    }

    /** The collection of the Council Chambers begins with everybody who is there already. */
    static void everybodyIsMet(ObjectNode town) {
        ObjectNode met = town.withObject("/met");
        for (JsonNode f : town.withArray("finds")) {
            String kind = f.path("kind").asText();
            if (f.path("house").asText().equals(Council.HOUSE) && !kind.isEmpty() && !met.has(kind)) {
                met.put(kind, f.path("rank").asInt());
            }
        }
    }

    /** Artifacts were polished, now their benefits have levels. Those they have are of the best kind that can be crafted. */
    static void polishIsALevel(ObjectNode town) {
        for (JsonNode f : town.withArray("finds")) {
            ObjectNode find = (ObjectNode) f;
            JsonNode polish = find.remove("polish");
            boolean artifact = find.path("house").asText().equals(Museum.HOUSE);
            ArrayNode levels = find.putArray("levels");
            ArrayNode tiers = find.putArray("tiers");
            for (int i = 0; artifact && i < find.path("traits").size(); i++) {
                levels.add(Math.min(LEVELS, 1 + (polish == null ? 0 : polish.path(i).asInt())));
                tiers.add(BEST_CRAFTED);
            }
            if (!artifact) {
                find.putArray("traits");
            }
        }
    }

    static void fiveStarsAndNoDrones(ObjectNode town) {
        ObjectNode missions = town.withObject("/missionStars");
        List<String> won = new ArrayList<>();
        missions.fieldNames().forEachRemaining(won::add);
        won.forEach(m -> missions.put(m, ofFive(missions.get(m).asInt())));
        town.put("strikeStars", ofFive(town.path("strikeStars").asInt()));
        List<String> claimed = new ArrayList<>();
        town.withArray("claimed").forEach(q -> claimed.add(STAR_QUESTS.getOrDefault(q.asText(), q.asText())));
        claimed.removeAll(QUESTS_GONE);
        ArrayNode kept = town.putArray("claimed");
        claimed.forEach(kept::add);
        for (JsonNode b : town.withArray("buildings")) {
            if (b.path("type").asText().equals("bunker") && b.path("level").asInt() > 0) {
                ((ObjectNode) b).put("level", Math.max(1, b.path("level").asInt() - BUNKERS_LATER));
            }
        }

        JsonNode there = town.withObject("/stock").remove(DRONE);
        give(town, DRONE_PRICE, there == null ? 0 : there.asInt());
        JsonNode level = town.withObject("/unitLevels").remove(DRONE);
        for (int i = 2; level != null && i <= level.asInt(); i++) {
            give(town, DRONE_LEVELS.get(i - 2), 1);
        }
        for (JsonNode queue : town.withObject("/queues")) {
            for (Iterator<JsonNode> batches = ((ObjectNode) queue).withArray("batches").iterator(); batches.hasNext(); ) {
                JsonNode batch = batches.next();
                if (batch.path("item").asText().equals(DRONE)) {
                    give(town, DRONE_PRICE, batch.path("count").asInt());
                    batches.remove();
                }
            }
        }
        if (town.path("study").path("unit").asText().equals(DRONE)) {
            Map<String, Long> paid = new HashMap<>();
            town.get("study").path("paid").fields().forEachRemaining(e -> paid.put(e.getKey(), e.getValue().asLong()));
            give(town, paid, 1);
            town.putNull("study");
        }
        for (JsonNode g : town.withArray("guests")) { // allies have sent them: a fighter of the same age comes instead
            if (g.path("unit").asText().equals(DRONE)) {
                ((ObjectNode) g).put("unit", "fighter").put("level", g.path("level").asInt() + DRONE_ERA - 9).put("count", (g.path("count").asInt() + 1) / 2);
            }
        }
        town.withObject("/worn").remove(DRONE);
    }
}
