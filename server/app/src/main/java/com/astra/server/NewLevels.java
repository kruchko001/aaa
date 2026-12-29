package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.CoalitionDef;
import com.astra.content.Content.DirectiveDef;
import com.astra.content.Content.MaterialDef;
import com.astra.content.Content.MunitionDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.ThingDef;
import com.astra.content.Content.UnitDef;
import com.astra.rules.Command;
import com.astra.rules.Manufactory;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * Everything had one level for each age once. Now it has as many as the research says: some ages bring several, some none. What
 * a town has keeps its age: it gets the best level that age allows. What was being worked on is finished.
 */
final class NewLevels {
    private static final String CENTER = "towncenter";
    private static final int GENERAL_STEPS = 5;
    private static final int COMMANDER_STEPS = 8;
    /** Where the campaign began for each of its parts: places without a battle now. */
    private static final List<String> STARTS = List.of("home", "medja", "thrace", "nanhai", "nidaros");

    private static final Map<String, Integer> BUILDINGS = new HashMap<>();
    private static final Map<String, Integer> UNITS = new HashMap<>();
    private static final Map<String, List<Integer>> SUBJECTS = new HashMap<>();
    /** What the benefits of artifacts were called, and which of today's each has become. */
    private static final Map<String, String> TRAITS = new HashMap<>();

    static {
        try (InputStream in = NewLevels.class.getResourceAsStream("/levels-7.json")) {
            JsonNode old = new ObjectMapper().readTree(in);
            old.get("buildings").fields().forEachRemaining(e -> BUILDINGS.put(e.getKey(), e.getValue().asInt()));
            old.get("units").fields().forEachRemaining(e -> UNITS.put(e.getKey(), e.getValue().asInt()));
            for (JsonNode group : old.get("subjects")) {
                List<Integer> ages = new ArrayList<>();
                group.get("ages").forEach(a -> ages.add(a.asInt()));
                group.get("of").forEach(id -> SUBJECTS.put(id.asText(), ages));
            }
            old.get("traits").fields().forEachRemaining(e -> TRAITS.put(e.getKey(), e.getValue().asText()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Items that no longer exist, and what somebody has for one of them now. */
    private static final Map<String, Map<String, Integer>> ITEMS = Map.of("s-any-480", Map.of("s-any-360", 1, "s-any-60", 2), "s-building-15", Map.of("s-building-30", 1),
            "s-study-15", Map.of("s-study-30", 1), "s-building-180", Map.of("s-building-360", 1), "s-study-180", Map.of("s-study-360", 1));

    private final Content content;

    NewLevels(Content content) {
        this.content = content;
    }

    /** {@code lessons}: what is learned is counted the old way as well. A town from before schema 7 has got its lessons anew. */
    void bringUpToDate(ObjectNode town, boolean lessons) {
        int age = 1;
        int academy = 0;
        for (JsonNode b : town.withArray("buildings")) {
            int done = b.path("level").asInt() + (b.path("level").asInt() > 0 && b.path("job").isObject() ? 1 : 0);
            age = b.path("type").asText().equals(CENTER) ? Math.max(age, buildingEra(CENTER, done)) : age;
            academy = b.path("type").asText().equals(Command.ACADEMY) && done > 0 ? Math.max(academy, buildingEra(Command.ACADEMY, done)) : academy;
        }
        boolean drones = false;
        for (JsonNode b : town.withArray("buildings")) {
            building((ObjectNode) b, age);
            drones |= b.path("type").asText().equals(Command.DRONES) && b.path("level").asInt() > 0;
        }
        units(town, age);
        for (JsonNode g : town.withArray("guests")) {
            String unit = g.path("unit").asText();
            if (UNITS.containsKey(unit)) {
                ((ObjectNode) g).put("level", unitLevel(unit, UNITS.get(unit) + g.path("level").asInt() - 1));
            }
        }
        town.withObject("/generals").fields().forEachRemaining(e -> {
            int level = e.getValue().path("level").asInt();
            if (level > 0 && UNITS.containsKey(e.getKey())) {
                ((ObjectNode) e.getValue()).put("level", unitLevel(e.getKey(), UNITS.get(e.getKey()) + (level - 1) / GENERAL_STEPS));
            }
        });
        change(town.withObject("/commanders"), (unit, level) -> level == 0 ? 0 : unitLevel(unit, UNITS.get(unit) + (level - 1) / COMMANDER_STEPS));
        if (lessons) {
            learned(town);
        }
        ObjectNode learned = town.withObject("/learned");
        for (DirectiveDef d : content.drones.directives) {
            if (learned.has(d.id) || drones) { // every directive came with the Drone Factory once
                learned.put(d.id, Math.max(0, Math.min(d.charged ? d.levels.size() : content.subject(d.id).most, 1 + learned.path(d.id).asInt() - d.first)));
            }
        }
        for (TacticDef t : content.tactics) {
            int level = t.facility.equals(Command.ACADEMY) && content.subject(t.id) != null ? subjectLevel(t.id, academy) : 0;
            if (level > 0) {
                learned.put(t.id, level);
            }
        }
        if (town.path("paving").isObject()) {
            town.put("paved", town.path("paved").asInt(1) + 1);
            town.putNull("paving");
        }
        town.put("paved", Math.max(1, best(content.building("road").levels.size(), n -> content.building("road").at(n).era, town.path("paved").asInt(1))));
        town.withObject("/missionStars").remove(STARTS);
        land(town, age);
        collection(town);
        ObjectNode bag = town.withObject("/bag");
        ITEMS.forEach((old, now) -> {
            int had = bag.path(old).asInt();
            bag.remove(old);
            if (had > 0) {
                now.forEach((item, each) -> bag.put(item, bag.path(item).asInt() + had * each));
            }
        });
        for (CoalitionDef c : content.coalitions) {
            ObjectNode levels = town.withObject("/unitLevels");
            if (levels.path(c.id).asInt() > c.levels.size()) {
                levels.put(c.id, c.levels.size());
            }
        }
        ObjectNode stats = town.withObject("/stats");
        if (stats.has("blessed:bounty")) {
            stats.set("blessed:loot", stats.remove("blessed:bounty"));
        }
        for (var claimed = town.withArray("claimed").elements(); claimed.hasNext(); ) {
            if (content.quest(claimed.next().asText()) == null) {
                claimed.remove();
            }
        }
        town.remove(List.of("tickets", "prizes"));
        for (JsonNode o : town.withArray("assemblies")) { // components are made of other materials now
            int count = o.path("count").asInt();
            o.path("paidEach").fields().forEachRemaining(e -> give(town, e.getKey(), count * e.getValue().asLong()));
        }
        town.putArray("assemblies");
    }

    /** A thing had one size in every age, and there was one camp for all mercenaries. Now there is one for each size and each people. */
    private void land(ObjectNode town, int age) {
        for (var all = town.withArray("things").elements(); all.hasNext(); ) {
            ObjectNode t = (ObjectNode) all.next();
            String kind = t.path("kind").asText();
            List<ThingDef> sizes = content.land.things.stream().filter(d -> d.id.split("-")[0].equals(kind) && d.era <= age && age <= d.until).toList();
            if (sizes.isEmpty()) {
                all.remove();
                continue;
            }
            ThingDef now = sizes.get((age - 1) * sizes.size() / content.eras.size());
            t.put("kind", now.id).put("left", Math.max(1, Math.min(now.uses, t.path("left").asInt())));
        }
        List<String> groups = content.land.groups.stream().map(g -> g.id).toList();
        town.withObject("/comesAt").retain(groups);
    }

    /** Artifacts give what their old benefits have become, the storage grows in smaller steps, and who is in the council has been received once. */
    private void collection(ObjectNode town) {
        for (JsonNode f : town.withArray("finds")) {
            ArrayNode traits = f.withArray("traits");
            for (int i = 0; i < traits.size(); i++) {
                traits.set(i, TRAITS.getOrDefault(traits.get(i).asText(), traits.get(i).asText()));
            }
        }
        town.put("racks", Math.min(content.museum.roomMost, 2 * town.path("racks").asInt()));
        town.put("nextVisit", 0).put("visits", 0).put("offerFor", 0).putArray("offers");
        int received = town.withObject("/met").size();
        town.put("received", received).put("milestones", (int) content.council.milestones.stream().filter(m -> m.count <= received).count());
    }

    private static void give(ObjectNode town, String what, long amount) {
        ObjectNode resources = town.withObject("/resources");
        resources.put(what, resources.path(what).asLong() + amount);
    }

    /** Munitions ask for a level of whoever carries them now, and the second place opens later: what does not fit is taken off and stays in the store. */
    void munitions(Village v, VillageRules rules) {
        for (Village.Piece p : v.pieces) {
            MunitionDef m = content.munition(p.kind);
            int needs = Manufactory.needs(m, p.on);
            if (!p.on.isEmpty() && (needs == 0 || p.place >= rules.manufactory.places(v, p.on) || rules.manufactory.grade(v, p.on) < needs)) {
                p.on = "";
                p.place = 0;
            }
        }
        int slots = rules.manufactory.slots(v);
        while (v.lines.size() > slots) { // there are fewer: such a one is paid out as if it were full
            Village.Line gone = v.lines.remove(v.lines.size() - 1);
            if (!gone.material.isEmpty()) {
                MaterialDef m = content.material(gone.material);
                v.resources.merge(m.id, (long) rules.manufactory.full(v, m) * content.manufactory.batch, Long::sum);
            }
        }
    }

    private void building(ObjectNode b, int age) {
        BuildingDef def = content.building(b.path("type").asText());
        int level = b.path("level").asInt();
        if (def == null || level == 0 || !BUILDINGS.containsKey(def.id)) {
            return;
        }
        if (b.path("job").isObject()) {
            level++;
            b.putNull("job");
        }
        if (def.id.equals(CENTER)) { // its levels are what they were
            b.put("level", level);
            return;
        }
        // a wonder had a single level: it is as good now as the town is old
        int era = def.category.equals("wonder") ? age : buildingEra(def.id, level);
        b.put("level", Math.max(1, best(def.levels.size(), n -> def.at(n).era, era)));
    }

    private void units(ObjectNode town, int age) {
        ObjectNode levels = town.withObject("/unitLevels");
        JsonNode study = town.path("study");
        if (study.isObject()) {
            String unit = study.path("unit").asText();
            levels.put(unit, levels.path(unit).asInt(1) + 1);
            town.putNull("study");
        }
        for (Map.Entry<String, Integer> e : UNITS.entrySet()) {
            UnitDef def = content.unit(e.getKey());
            if (def != null && def.trainable && e.getValue() <= age) {
                int level = unitLevel(def.id, e.getValue() + levels.path(def.id).asInt(1) - 1);
                if (level > 1 || levels.has(def.id)) {
                    levels.put(def.id, level);
                }
            }
        }
    }

    private void learned(ObjectNode town) {
        ObjectNode learned = town.withObject("/learned");
        ObjectNode running = town.withObject("/lessons");
        running.forEach(l -> {
            String what = l.path("subject").asText();
            if (town.withObject("/generals").has(what)) {
                ObjectNode g = (ObjectNode) town.withObject("/generals").get(what);
                g.put("level", g.path("level").asInt() + 1);
            } else if (UNITS.containsKey(what)) {
                town.withObject("/commanders").put(what, town.withObject("/commanders").path(what).asInt() + 1);
            } else if (!what.isEmpty()) {
                learned.put(what, learned.path(what).asInt() + 1);
            }
        });
        running.removeAll();
        change(learned, (subject, level) -> {
            List<Integer> ages = SUBJECTS.get(subject);
            return ages == null || level == 0 || content.subject(subject) == null ? level : subjectLevel(subject, ages.get(Math.min(level, ages.size()) - 1));
        });
    }

    private interface Better {
        int than(String what, int level);
    }

    private static void change(ObjectNode levels, Better better) {
        Map<String, Integer> now = new HashMap<>();
        levels.fields().forEachRemaining(e -> now.put(e.getKey(), better.than(e.getKey(), e.getValue().asInt())));
        now.forEach(levels::put);
    }

    private static int buildingEra(String type, int level) {
        return type.equals(CENTER) ? level : BUILDINGS.get(type) + level - 1;
    }

    private int unitLevel(String unit, int era) {
        UnitDef def = content.unit(unit);
        return Math.max(1, best(def.levels.size(), n -> def.at(n).era, era));
    }

    private int subjectLevel(String subject, int era) {
        var ladder = content.growth.ladders.get(content.subject(subject).ladder);
        return best(Math.min(content.subject(subject).most, ladder.size()), n -> ladder.get(n - 1).era, era);
    }

    /** The highest level that belongs to this age or an earlier one, 0 if there is none. */
    private static int best(int most, IntUnaryOperator eraOf, int era) {
        int best = 0;
        for (int level = 1; level <= most; level++) {
            best = eraOf.applyAsInt(level) <= era ? level : best;
        }
        return best;
    }
}
