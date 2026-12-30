package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.FindDef;
import com.astra.content.Content.MunitionDef;
import com.astra.content.Content.SubjectDef;
import com.astra.content.Content.TypeDef;
import com.astra.content.Content.UnitDef;
import com.astra.rules.Command;
import com.astra.rules.Growth;
import com.astra.rules.Museum;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** Documents in the database, and the one place where old town documents are brought up to date. */
@Component
public class Json {
    private static final String BASTION = "bastion";
    /** The last level a munition had once, the one sort of materials there was, and which of those there are now take its place. */
    private static final int OLD_MUNITION_MOST = 50;
    /** How many tiles and how many plots the ground was wide before schema 9, and since. */
    private static final int OLD_GROUND = 54;
    private static final int GROUND = 60;
    private static final int OLD_PLOTS = 8;
    private static final int PLOTS = 9;
    private static final String OLD_MATERIALS = "materials";
    private static final List<String> SIMPLE_MATERIALS = List.of("iron", "carbon", "titanium");

    private final ObjectMapper mapper;
    private final VillageRules rules;
    private final Content content;

    Json(ObjectMapper mapper, VillageRules rules, Content content) {
        this.mapper = mapper;
        this.rules = rules;
        this.content = content;
    }

    /** As somebody reads it who gets it as text. */
    JsonNode tree(Object value) {
        try {
            return mapper.readTree(mapper.writeValueAsBytes(value));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    <T> T read(String text, Class<T> type) {
        try {
            return mapper.readValue(text, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored " + type.getSimpleName() + " cannot be read", e);
        }
    }

    <T> T read(String text, TypeReference<T> type) {
        try {
            return mapper.readValue(text, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    byte[] bytes(Object value) {
        try {
            return mapper.writeValueAsBytes(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    JsonNode parse(byte[] text) {
        try {
            return mapper.readTree(text);
        } catch (IOException e) {
            throw new IllegalStateException("a stored text cannot be read", e);
        }
    }

    byte[] pack(Object value) {
        return Packed.pack(bytes(value));
    }

    /** For what is written once and kept for weeks. */
    byte[] keep(Object value) {
        return Packed.keep(bytes(value));
    }

    /** A town out of its parts. {@code schema} is the one it was written with. */
    Village village(JsonNode town, int schema) {
        try {
            return schema == Village.SCHEMA ? mapper.treeToValue(town, Village.class) : readVillage(town.toString());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored town cannot be read", e);
        }
    }

    <T> T unpack(byte[] packed, Class<T> type) {
        try {
            return mapper.readValue(Packed.unpack(packed), type);
        } catch (IOException e) {
            throw new IllegalStateException("stored " + type.getSimpleName() + " cannot be read", e);
        }
    }

    /** {@code schema} is the one it was written with: a town of today is read without a look at it. */
    Village unpackVillage(byte[] packed, int schema) {
        return schema == Village.SCHEMA ? unpack(packed, Village.class) : readVillage(new String(Packed.unpack(packed), StandardCharsets.UTF_8));
    }

    Village readVillage(String text) {
        try {
            JsonNode node = mapper.readTree(text);
            int schema = node.path("schema").asInt();
            if (schema > Village.SCHEMA) { // written by a newer server: touching it would lose data
                throw new IllegalStateException("town has schema " + schema + ", this server knows " + Village.SCHEMA);
            }
            boolean givenLevels = schema < 11;
            boolean smallHouses = schema < 10;
            boolean oldLevels = schema < 8;
            boolean fewLessons = schema < 7;
            boolean freeGenerals = schema < 9;
            boolean endless = schema < 6;
            boolean smallBastions = schema < 7;
            boolean oneHall = schema < 7;
            boolean sharedMunitions = schema < 7;
            for (; schema < Village.SCHEMA; schema++) {
                migrate((ObjectNode) node, schema);
            }
            NewLevels levels = new NewLevels(content);
            if (oldLevels) {
                levels.bringUpToDate((ObjectNode) node, !fewLessons);
            }
            JsonNode forged = sharedMunitions ? ((ObjectNode) node).remove("munitions") : null;
            JsonNode worn = sharedMunitions ? ((ObjectNode) node).remove("worn") : null;
            Village v = mapper.treeToValue(node, Village.class);
            if (fewLessons) {
                newLessons(v);
            }
            if (endless) {
                endEveryLadder(v);
            }
            if (smallBastions) {
                roomForBastions(v);
            }
            if (oneHall) {
                newCollection(v);
            }
            if (sharedMunitions) {
                singleMunitions(v, forged == null ? mapper.createObjectNode() : forged, worn == null ? mapper.createObjectNode() : worn);
            }
            if (oldLevels) {
                levels.munitions(v, rules);
            }
            if (freeGenerals) {
                firstTrainingIsFree(v);
                chargedDirectives(v);
            }
            if (smallHouses) {
                new NewSizes(content, rules).bringUpToDate(v);
            }
            if (givenLevels) {
                firstLevels(v);
                wondersOfOld(v);
            }
            return v;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored town cannot be read", e);
        }
    }

    /**
     * The first level of all troops came with the level of the Blacksmith once, and now it is studied: whoever could train them still can. Commanders were
     * paid for, and now they come with the Castle: what a lesson for the first level has cost is paid back.
     */
    private void firstLevels(Village v) {
        for (UnitDef u : content.units) {
            if (u.trainable && rules.allows(v, u) && rules.troopLevel(v, u) == 0) {
                v.unitLevels.put(u.id, 1);
            }
        }
        v.lessons.values().removeIf(l -> {
            boolean first = content.commander(l.subject) != null && rules.growth.levelOf(v, l.subject) == 0;
            if (first) {
                l.paid.forEach((r, n) -> v.resources.merge(r, n, Long::sum));
            }
            return first;
        });
        rules.growth.welcome(v);
    }

    /** Every stage of a wonder brought as much XP once as all of them do now. Nobody loses it. */
    private void wondersOfOld(Village v) {
        for (Village.Building b : v.buildings) {
            BuildingDef def = content.building(b.type);
            if (def.group > 0 && b.level > 0) {
                int had = IntStream.rangeClosed(1, b.level).map(n -> def.at(n).xp * def.levels.size()).sum();
                v.bestXp.merge(VillageRules.age(def.group), had, Math::max);
            }
        }
    }

    /** Four directives were learned once. Now they are charged: whoever knew one finds it in the Archive, as good as it was; what was being learned is paid back. */
    private void chargedDirectives(Village v) {
        for (Content.DirectiveDef d : content.drones.directives) {
            if (!d.charged) {
                continue;
            }
            int level = Math.min(d.levels.size(), v.learned.getOrDefault(d.id, 0));
            v.learned.remove(d.id);
            v.lessons.values().removeIf(l -> {
                boolean gone = l.subject.equals(d.id);
                if (gone) {
                    l.paid.forEach((r, n) -> v.resources.merge(r, n, Long::sum));
                }
                return gone;
            });
            if (level > 0) {
                v.bag.merge(d.id + "-" + level, d.at(level).charges, Integer::sum);
            }
            v.directives.replaceAll(chosen -> !chosen.equals(d.id) ? chosen : level == 0 ? "" : d.id + "-" + level);
        }
    }

    /** Generals and the drone went along with every attack for nothing once. Whoever would have gone with the next one still does. */
    private void firstTrainingIsFree(Village v) {
        v.fuelled = rules.standing(v, Command.DRONES);
        v.generals.values().forEach(g -> g.trained = true);
        List<String> riders = rules.growth.riders(v);
        v.generals.forEach((id, g) -> g.trained = id.equals(v.leader) || riders.contains(id));
    }

    /**
     * The ground grew from 40 to 54 tiles and was cut into plots: what stands moves with the middle, and all the land
     * a town could use before stays its own. Studies now begin in the era of their unit, not in the first.
     */
    private static void eighteenEras(ObjectNode town) {
        for (JsonNode b : town.withArray("buildings")) {
            ((ObjectNode) b).put("x", b.path("x").asInt() + 7).put("y", b.path("y").asInt() + 7);
        }
        var land = town.putArray("land");
        for (int y = 1; y <= 6; y++) {
            for (int x = 1; x <= 6; x++) {
                land.add(y * 8 + x);
            }
        }
        town.putArray("guests");
        town.putObject("spoils");
        ObjectNode levels = town.withObject("/unitLevels");
        Map.of("ramhorn", 1, "skiff", 1, "mender", 2, "colossus", 3).forEach((unit, late) -> {
            if (levels.has(unit)) {
                levels.put(unit, Math.max(1, levels.get(unit).asInt() - late));
            }
        });
    }

    /** The ground grew from 54 to 60 tiles, and from eight plots in a row to nine. Everything stays where it is; plots and the places in layouts are counted anew. */
    private static void widerGround(ObjectNode town) {
        List<Integer> plots = new ArrayList<>();
        town.withArray("land").forEach(plot -> plots.add(widerPlot(plot.asInt())));
        var land = town.putArray("land");
        plots.forEach(land::add);
        if (town.path("clearing") instanceof ObjectNode clearing) {
            clearing.put("plot", widerPlot(clearing.path("plot").asInt()));
        }
        for (JsonNode plan : town.path("plans")) {
            for (Map.Entry<String, JsonNode> place : plan.properties()) {
                int tile = place.getValue().asInt();
                ((ObjectNode) plan).put(place.getKey(), (tile / OLD_GROUND / OLD_GROUND * GROUND + tile / OLD_GROUND % OLD_GROUND) * GROUND + tile % OLD_GROUND);
            }
        }
    }

    private static int widerPlot(int plot) {
        return plot / OLD_PLOTS * PLOTS + plot % OLD_PLOTS;
    }

    /**
     * The Library taught 17 subjects once and the University 16, over and over. Now there are hundreds of technologies and skills: a town gets
     * as large a share of them as it had of the old ones, the oldest first. What was being studied is paid back.
     */
    private void newLessons(Village v) {
        v.lessons.values().removeIf(l -> {
            boolean gone = OldNames.schoolOf(l.subject) != null;
            if (gone) {
                l.paid.forEach((r, n) -> v.resources.merge(r, n, Long::sum));
            }
            return gone;
        });
        Map<String, Integer> knew = new HashMap<>();
        v.learned.entrySet().removeIf(e -> {
            String school = OldNames.schoolOf(e.getKey());
            if (school != null) {
                knew.merge(school, e.getValue(), Integer::sum);
            }
            return school != null;
        });
        knew.forEach((school, levels) -> {
            int house = rules.growth.houseEra(v, school);
            int era = house > 0 ? house : rules.era(v);
            List<SubjectDef> all = content.growth.subjects.stream().filter(s -> s.school.equals(school) && !s.pays.equals(Growth.SAPPHIRES)
                    && (content.field(s.field).building.isEmpty() || rules.standing(v, content.field(s.field).building))).toList();
            long there = all.stream().mapToLong(s -> IntStream.rangeClosed(1, s.most).filter(n -> rules.growth.lessonEra(s.id, n) <= era).count()).sum();
            long left = Math.min(there, levels * there / Math.max(1, OldNames.lessonsUpTo(school, era)));
            for (int age = 1; age <= era; age++) {
                for (boolean more = true; more && left > 0; ) {
                    more = false;
                    for (SubjectDef s : all) {
                        int next = v.learned.getOrDefault(s.id, 0) + 1;
                        if (left > 0 && next <= s.most && rules.growth.lessonEra(s.id, next) <= age && rules.growth.prepared(v, s, next)) {
                            v.learned.put(s.id, next);
                            left--;
                            more = true;
                        }
                    }
                }
            }
        });
    }

    /** Lessons and generals had no last level once. What went beyond the one they have now ends there. Quests came back; now goals do, every day. */
    private void endEveryLadder(Village v) {
        v.learned.replaceAll((subject, level) -> Math.min(level, rules.growth.most(subject)));
        v.generals.forEach((general, g) -> g.level = Math.min(g.level, rules.growth.most(general)));
        v.lessons.values().removeIf(l -> {
            boolean over = rules.growth.levelOf(v, l.subject) >= rules.growth.most(l.subject);
            if (over) {
                l.paid.forEach((r, n) -> v.resources.merge(r, n, Long::sum));
            }
            return over;
        });
        v.stats.keySet().removeIf(s -> s.startsWith("again:"));
    }

    /**
     * Bastions stood on four tiles once and look out of the wall now. Each goes to the nearest place it fits, with its back to
     * the town; where there is none it is taken down and paid back. Layouts have to be told anew where they stand.
     */
    private void roomForBastions(Village v) {
        BuildingDef def = content.building(BASTION);
        List<Village.Building> old = v.buildings.stream().filter(b -> b.type.equals(BASTION)).toList();
        v.buildings.removeAll(old);
        int middle = OLD_GROUND / 2;
        for (Village.Building b : old) {
            v.plans.values().forEach(plan -> plan.remove(b.id));
            int dx = b.x + 1 - middle;
            int dy = b.y + 1 - middle;
            b.turn = Math.abs(dy) >= Math.abs(dx) ? dy < 0 ? 0 : 2 : dx > 0 ? 1 : 3;
            int best = -1;
            for (int tile = 0; tile < content.rules.gridSize * content.rules.gridSize; tile++) {
                if (rules.free(v, def, b.turn, tile % content.rules.gridSize, tile / content.rules.gridSize, b.id) && (best < 0 || far(b, tile) < far(b, best))) {
                    best = tile;
                }
            }
            if (best < 0) {
                for (int level = 1; level <= b.level; level++) {
                    def.at(level).cost.forEach((r, n) -> v.resources.merge(r, n, Long::sum));
                }
            } else {
                b.x = best % content.rules.gridSize;
                b.y = best / content.rules.gridSize;
                v.buildings.add(b);
            }
        }
    }

    /**
     * Artifacts had no type once. Now each is of one, belongs to one of the two halls, and stands in an exhibit for its type: what
     * was on display goes back on display as long as there is an exhibit, everything else waits in the storage. What they give stays.
     */
    private void newCollection(Village v) {
        List<Village.Find> old = v.finds.stream().filter(f -> f.house.equals(Museum.HOUSE) && content.find(f.kind) == null).toList();
        List<String> shown = old.stream().map(f -> f.wing).toList();
        old.forEach(f -> f.wing = "");
        for (int i = 0; i < old.size(); i++) {
            Village.Find f = old.get(i);
            String hall = shown.get(i).equals(Growth.WAR) ? Growth.WAR : Growth.HOME;
            boolean open = !shown.get(i).isEmpty() && rules.museum.opens(v, hall);
            TypeDef best = null;
            for (TypeDef t : content.museum.types) {
                boolean better = best == null || open && rules.museum.free(v, hall, t.id) && !rules.museum.free(v, hall, best.id)
                        || (!open || rules.museum.free(v, hall, t.id) || !rules.museum.free(v, hall, best.id)) && alike(f, t, hall) > alike(f, best, hall);
                best = better && !pool(t, hall).isEmpty() ? t : best;
            }
            String type = best.id;
            List<FindDef> kinds = content.growth.finds.stream().filter(d -> d.type.equals(type) && d.hall.equals(hall)).toList();
            f.kind = kinds.get(f.id % kinds.size()).id;
            f.wing = open && rules.museum.free(v, hall, type) ? hall : "";
        }
    }

    private static List<String> pool(TypeDef t, String hall) {
        return hall.equals(Growth.WAR) ? t.warPool : t.homePool;
    }

    /** How many of the open benefits of an artifact are such as its type would have. */
    private static long alike(Village.Find f, TypeDef t, String hall) {
        return f.traits.stream().limit(f.rank).filter(pool(t, hall)::contains).count();
    }

    /**
     * A munition had up to fifty levels once and was there for everybody it fitted. Now there are single pieces, each for one kind of troops at a time: whoever
     * carried one has a piece as good as it was, and what nobody carried is there once. One sort of materials has become eleven; a town gets the three simplest.
     */
    private void singleMunitions(Village v, JsonNode forged, JsonNode worn) {
        Set<String> carried = new HashSet<>();
        worn.fields().forEachRemaining(e -> {
            MunitionDef m = content.munition(e.getValue().asText());
            if (m != null && forged.path(m.id).asInt() > 0 && m.fits.contains(e.getKey())) {
                addPiece(v, m, forged.path(m.id).asInt(), e.getKey());
                carried.add(m.id);
            }
        });
        forged.fields().forEachRemaining(e -> {
            MunitionDef m = content.munition(e.getKey());
            if (m != null && e.getValue().asInt() > 0 && !carried.contains(m.id)) {
                addPiece(v, m, e.getValue().asInt(), "");
            }
        });
        Long left = v.resources.remove(OLD_MATERIALS);
        for (int i = 0; left != null && left > 0 && i < SIMPLE_MATERIALS.size(); i++) {
            v.resources.merge(SIMPLE_MATERIALS.get(i), (left + i) / SIMPLE_MATERIALS.size(), Long::sum);
        }
    }

    private static void addPiece(Village v, MunitionDef m, int level, String on) {
        Village.Piece p = new Village.Piece();
        p.id = v.nextId++;
        p.kind = m.id;
        p.level = Math.max(1, Math.min(OLD_MUNITION_MOST, level) * m.recipes.size() / OLD_MUNITION_MOST);
        p.on = on;
        v.pieces.add(p);
    }

    private int far(Village.Building b, int tile) {
        int dx = tile % content.rules.gridSize + 1 - b.x;
        int dy = tile / content.rules.gridSize + 1 - b.y;
        return dx * dx + dy * dy;
    }

    /** One step from {@code schema} to {@code schema + 1}. Add a case whenever Village.SCHEMA is raised. */
    private static void migrate(ObjectNode town, int schema) {
        switch (schema) {
            case 1 -> town.put("nation", "");
            case 2 -> eighteenEras(town);
            case 3 -> { } // growth begins at nothing: the new fields fill themselves
            case 4 -> OldNames.bringUpToDate(town);
            case 5 -> { } // see endEveryLadder; daily goals begin with the first look
            case 6 -> {
                OldNames.fiveStarsAndNoDrones(town);
                OldNames.everybodyIsMet(town);
                OldNames.polishIsALevel(town);
            }
            case 7 -> { } // see NewLevels
            case 8 -> widerGround(town);
            case 9 -> { // see NewSizes; and more than one piece of land can be cleared at once
                var clearings = town.putArray("clearings");
                if (town.remove("clearing") instanceof ObjectNode one) {
                    clearings.add(one);
                }
            }
            case 10 -> { } // see firstLevels and wondersOfOld
            default -> throw new IllegalStateException("no migration from town schema " + schema);
        }
        town.put("schema", schema + 1);
    }
}
