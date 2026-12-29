package com.astra.server;

import com.astra.content.Content;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.zip.CRC32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The game data of this server: the file it was built with, or a newer one that its operators have put beside it. Devices
 * notice another version and fetch it from here, so new events, goals, rewards and ages need no new app. {@code words} has the
 * names and descriptions in other languages, by language: what is missing there is shown in English.
 */
public record GameData(Content content, byte[] json, Map<String, Words> words) {
    /** The languages Astra can have beside English. It has those there is a file for. */
    static final List<String> LANGUAGES = List.of("de", "es", "fr", "it", "ja", "ko", "pt", "ru", "tr", "zh");

    /** {@code json}: English text to its translation. {@code version} changes with every correction, so devices fetch it anew. */
    public record Words(String version, byte[] json) {}

    /**
     * {@code file} is empty for the data the server was built with. The words of a newer file lie beside it as words-de.json and so on;
     * for a language that is not there, those the server was built with are used.
     */
    static GameData load(String file) {
        String at = file;
        try (InputStream in = file.isEmpty() ? Content.class.getResourceAsStream("/astra-content.json") : Files.newInputStream(Path.of(file))) {
            byte[] json = in.readAllBytes();
            Map<String, Words> words = new TreeMap<>();
            for (String language : LANGUAGES) {
                String name = "words-" + language + ".json";
                Path beside = file.isEmpty() ? null : Path.of(file).resolveSibling(name);
                boolean newer = beside != null && Files.exists(beside);
                at = newer ? beside.toString() : name;
                try (InputStream from = newer ? Files.newInputStream(beside) : Content.class.getResourceAsStream("/" + name)) {
                    if (from != null) {
                        byte[] table = from.readAllBytes();
                        new ObjectMapper().readValue(table, new TypeReference<Map<String, String>>() {});
                        CRC32 sum = new CRC32();
                        sum.update(table);
                        words.put(language, new Words(Long.toHexString(sum.getValue()), table));
                    }
                }
            }
            at = file;
            return new GameData(Content.load(new ByteArrayInputStream(json)), json, words);
        } catch (IOException | java.io.UncheckedIOException e) {
            throw new IllegalStateException("the game data " + at + " cannot be read: " + e.getMessage(), e);
        }
    }

    /** Which version of the words of each language there is. */
    Map<String, String> wordVersions() {
        Map<String, String> versions = new TreeMap<>();
        words.forEach((language, w) -> versions.put(language, w.version));
        return versions;
    }

    /**
     * Refuses to start with game data that would harm the towns there are. Whatever a town may refer to has to stay, at least as
     * long as it was, and an event until its rewards can no longer be claimed; and one version is one file, because devices keep
     * what they have fetched under its name.
     */
    @Component
    static class Guard {
        private static final Logger LOG = LoggerFactory.getLogger(Guard.class);
        private static final String VERSION = "version";

        private record Thing(String kind, String id, long most) {
            String key() {
                return kind + " " + id;
            }
        }

        Guard(JdbcClient db, GameData data, Clock clock) {
            Map<String, Long> known = new HashMap<>();
            db.sql("SELECT kind, id, most FROM content_known").query(r -> {
                known.put(new Thing(r.getString(1), r.getString(2), 0).key(), r.getLong(3));
            });
            List<Thing> now = things(data);
            Map<String, Long> have = new HashMap<>();
            now.forEach(t -> have.put(t.key(), t.most));
            Long sum = known.get(VERSION + " " + data.content.version);
            if (sum != null && !sum.equals(have.get(VERSION + " " + data.content.version))) {
                throw new IllegalStateException("the game data " + data.content.version + " have been changed by hand: devices would keep the old ones. "
                        + "Write them with content/build_content.py, which gives them a version of their own");
            }
            List<String> gone = new ArrayList<>(known.entrySet().stream().filter(e -> !e.getKey().startsWith(VERSION + " ") && have.getOrDefault(e.getKey(), -1L) < e.getValue())
                    .filter(e -> !converted(data.content, e.getKey()))
                    .map(e -> e.getKey() + (have.containsKey(e.getKey()) ? " (" + have.get(e.getKey()) + " levels instead of " + e.getValue() + ")" : "")).sorted().toList());
            db.sql("SELECT event, MAX(claim_until) FROM live_event WHERE claim_until > ? GROUP BY event").param(clock.millis()).query(r -> {
                String id = r.getString(1);
                if (data.content.events.list.stream().noneMatch(e -> e.id.equals(id))) {
                    gone.add("event " + id + " (its rewards can be claimed until " + Instant.ofEpochMilli(r.getLong(2)) + ")");
                }
            });
            if (!gone.isEmpty()) {
                throw new IllegalStateException("the game data " + data.content.version + " lack what towns may already have: " + String.join(", ", gone));
            }
            now.stream().filter(t -> known.getOrDefault(t.key(), -1L) < t.most).forEach(t ->
                    db.sql("INSERT INTO content_known (kind, id, most) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE most = GREATEST(most, VALUES(most))")
                            .params(t.kind, t.id, t.most).update());
            LOG.info("game data {}", data.content.version);
        }

        /** Directives that were researched once and are handed out with charges now: {@link Json} turns what a town learned into charges. */
        private static boolean converted(Content content, String key) {
            Content.DirectiveDef directive = key.startsWith("subject ") ? content.directive(key.substring("subject ".length())) : null;
            return directive != null && directive.charged;
        }

        private static <T> void list(List<Thing> all, String kind, List<T> defs, Function<T, String> id, ToIntFunction<T> most) {
            defs.forEach(d -> all.add(new Thing(kind, id.apply(d), most.applyAsInt(d))));
        }

        /** Everything a town, a battle or an alliance may name, with its last level. */
        private static List<Thing> things(GameData data) {
            Content c = data.content;
            List<Thing> all = new ArrayList<>();
            list(all, "age", c.eras, e -> String.valueOf(e.id), e -> 0);
            list(all, "resource", c.resources, r -> r.id, r -> 0);
            list(all, "currency", c.currencies, r -> r.id, r -> 0);
            list(all, "building", c.buildings, b -> b.id, b -> b.levels.size());
            list(all, "unit", c.units, u -> u.id, u -> u.levels.size());
            list(all, "tactic", c.tactics, t -> t.id, t -> 0);
            list(all, "nation", c.nations, n -> n.id, n -> 0);
            list(all, "mission", c.missions, m -> m.id, m -> 0);
            list(all, "subject", c.growth.subjects, s -> s.id, s -> s.most);
            list(all, "find", c.growth.finds, f -> f.id, f -> 0);
            list(all, "munition", c.manufactory.munitions, m -> m.id, m -> m.recipes.size());
            list(all, "law", c.laws.laws, l -> l.id, l -> c.laws.most);
            list(all, "item", c.items, i -> i.id, i -> 0);
            list(all, "port", c.expeditions.ports, p -> p.id, p -> 0);
            list(all, "coalition", c.coalitions, x -> x.id, x -> x.levels.size());
            CRC32 sum = new CRC32();
            sum.update(data.json);
            all.add(new Thing(VERSION, c.version, sum.getValue()));
            return all;
        }
    }
}
