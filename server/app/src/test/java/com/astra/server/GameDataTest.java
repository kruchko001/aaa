package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Operators put newer game data beside the server: here with an event that has a day of its own, a goal more to reach and one
 * more age of levels for a law. Nobody needs a new app for it, and data that would harm the towns are refused.
 */
class GameDataTest extends OnServer {
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** The clock of these tests begins on 2027-01-15. */
    private static final LocalDate FEAST = LocalDate.of(2027, 2, 14);
    @TempDir static Path folder;

    static byte[] changed(String version, Consumer<ObjectNode> change) {
        try (InputStream in = Content.class.getResourceAsStream("/astra-content.json")) {
            ObjectNode data = (ObjectNode) MAPPER.readTree(in);
            data.put("version", version);
            change.accept(data);
            return MAPPER.writeValueAsBytes(data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static ObjectNode of(JsonNode list, String id) {
        for (JsonNode n : list) {
            if (n.get("id").asText().equals(id)) {
                return (ObjectNode) n;
            }
        }
        throw new AssertionError(id);
    }

    static GameData data(String version, Consumer<ObjectNode> change) {
        try {
            Path file = Files.write(folder.resolve(version + ".json"), changed(version, change));
            return GameData.load(file.toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void withAFeast(ObjectNode data) {
        ArrayNode events = (ArrayNode) data.get("events").get("list");
        ObjectNode feast = of(events, "storm").deepCopy();
        feast.put("id", "feast").put("name", "A Feast").put("once", true).put("starts", FEAST.toString()).put("days", 3);
        events.add(feast);
        ObjectNode farms = of(data.get("buildings"), "farm");
        ArrayNode levels = (ArrayNode) farms.get("levels");
        levels.add(levels.get(levels.size() - 1).deepCopy());
    }

    @DynamicPropertySource
    static void newerData(DynamicPropertyRegistry registry) {
        registry.add("astra.content-file", () -> {
            try {
                return Files.write(folder.resolve("running.json"), changed("newer", GameDataTest::withAFeast)).toString();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Autowired Live live;
    @Autowired GameData running;

    /** The database refuses a name that is longer than its column, and the player is told that something went wrong. */
    @Test
    void everyNameOfTheGameHasRoomInTheDatabase() {
        List<String> laws = content.laws.laws.stream().map(l -> l.id).toList();
        List<String> nations = content.nations.stream().map(n -> n.id).toList();
        List<String> lessons = content.growth.subjects.stream().map(s -> s.id).toList();
        Map<String, List<List<String>>> into = Map.of(
                "help.what", List.of(content.buildings.stream().map(b -> b.id).toList(), lessons),
                "alliance_law.law", List.of(laws), "alliance_law_day.law", List.of(laws), "alliance.law_mark", List.of(laws),
                "village.nation", List.of(nations), "war_member.nation", List.of(nations),
                "live_event.event", List.of(content.events.list.stream().map(e -> e.id).toList()),
                "battle.source", List.of(content.missions.stream().map(m -> m.id).toList(), content.bots.stream().map(b -> b.id).toList()),
                "content_known.id", List.of(lessons, laws, content.units.stream().map(u -> u.id).toList(), content.tactics.stream().map(t -> t.id).toList(), content.items.stream().map(i -> i.id).toList(),
                        content.growth.finds.stream().map(f -> f.id).toList(), content.quests.stream().map(q -> q.id).toList()));
        into.forEach((column, names) -> {
            String[] at = column.split("\\.");
            int room = db.sql("SELECT character_maximum_length FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?").params(at[0], at[1]).query(Integer.class).single();
            assertEquals(List.of(), names.stream().flatMap(List::stream).filter(n -> n.length() > room).toList(), column + " has room for " + room);
        });
    }

    @Test
    void aDeviceFetchesNewerDataAndPlaysOn() {
        String old = Content.loadBundled().version;
        Player p = new Player();
        p.speaks(Integer.parseInt(PROTOCOL), old);
        assertEquals("CONTENT_STALE", p.post("/v1/actions", Map.of()).code());
        JsonNode session = call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).body();
        assertEquals("newer", session.get("contentVersion").asText(), "signing in tells which data to fetch");
        JsonNode fetched = call("GET", "/v1/content/newer", null, null).body();
        assertEquals("A Feast", of(fetched.get("events").get("list"), "feast").get("name").asText());
        assertEquals(404, call("GET", "/v1/content/" + old, null, null).status());
    }

    /** Operators exchange the data whenever they like: what a player has begun is fought to its end, with every order. */
    @Test
    void aBattleGoesOnWhileTheDataAreExchanged() {
        String old = Content.loadBundled().version;
        Player p = new Player();
        p.army();
        Map<String, Object> search = Map.of("requestId", UUID.randomUUID().toString(), "mission", content.missions.get(0).id);
        JsonNode offer = p.post("/v1/battles", search).body();
        String battle = "/v1/battles/" + offer.get("battleId").asLong();
        List<Order> orders = assault(recordOf(offer));
        p.speaks(Integer.parseInt(PROTOCOL), old);
        assertEquals(200, p.post(battle + "/start", null).status());
        clock.forward(20_000);
        assertEquals(orders.size() / 2, p.post(battle + "/orders", new Api.OrderBatch(0, orders.subList(0, orders.size() / 2), null)).body().get("total").asInt());
        clock.forward(170_000);
        Reply done = p.post(battle + "/finish", new Api.OrderBatch(0, orders, null));
        assertEquals(200, done.status(), () -> done.body().toString());
        assertEquals("CONTENT_STALE", p.post("/v1/battles", search).code(), "the next battle needs the newer data");
        p.signIn();
        assertEquals(orders.size(), p.get(battle + "/replay").body().get("orders").size());
    }

    /** The event begins on its day, once, and is played like every other. */
    @Test
    void anEventComesOnItsDay() {
        long day = FEAST.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        Player p = new Player();
        p.greatArmy();
        p.edit(h -> h.village.buildings.get(0).level = 5);
        record Shown(String event, long starts, long until) {}
        List<Shown> shown = new java.util.ArrayList<>();
        for (clock.now -= clock.now % HOUR; clock.now < day + 20 * DAY; clock.forward(6 * HOUR)) {
            all(live::turn);
            if (clock.now == day) {
                assertEquals("active", event(p, "feast").get("phase").asText());
            }
            if (clock.now == day - 6 * HOUR) {
                assertEquals("countdown", event(p, "feast").get("phase").asText());
            }
        }
        db.sql("SELECT event, starts_at, claim_until FROM live_event WHERE lane = 0 ORDER BY turn").query(r -> {
            shown.add(new Shown(r.getString(1), r.getLong(2), r.getLong(3)));
        });
        assertEquals(1, shown.stream().filter(s -> s.event.equals("feast")).count(), shown::toString);
        String before = "quick";
        for (int i = 0; i < shown.size(); i++) {
            Shown s = shown.get(i);
            assertTrue(i == 0 || shown.get(i - 1).until <= s.starts - content.events.countdownHours * HOUR + 6 * HOUR, "one after the other: " + shown);
            if (s.event.equals("feast")) {
                assertEquals(day, s.starts);
                assertEquals(day + 3 * DAY + content.events.claimHours * HOUR, s.until);
            } else {
                assertFalse(s.event.equals(before), "the others take turns as if nothing had been: " + shown);
                before = s.event;
            }
        }
        assertTrue(shown.size() >= 5, shown::toString);
    }

    static JsonNode event(Player p, String id) {
        for (JsonNode n : p.get("/v1/events").body()) {
            if (n.get("event").asText().equals(id)) {
                return n;
            }
        }
        throw new AssertionError(id);
    }

    /** One more level than the app was delivered with. */
    @Test
    void moreLevelsAreOnlyData() {
        Player p = new Player();
        int last = content.building("farm").levels.size();
        assertEquals(Content.loadBundled().building("farm").levels.size() + 1, last);
        p.edit(h -> {
            h.village.buildings.get(0).level = 18;
            house(h.village, "farm", last - 1);
            house(h.village, "mill", content.building("mill").levels.size());
            house(h.village, "market", content.building("market").levels.size());
            content.building("farm").at(last).cost.keySet().forEach(r -> h.village.resources.put(r, 1_000_000_000L));
        });
        int farm = p.village().buildings.stream().filter(b -> b.type.equals("farm")).findFirst().orElseThrow().id;
        assertEquals("OK", p.act(p.action("upgrade", "", farm, 0, 0, 1)));
        clock.forward(content.building("farm").at(last).seconds * 1_000L);
        assertEquals(last, rules.best(p.village(), "farm"));
        assertEquals("MAX_LEVEL", p.act(p.action("upgrade", "", farm, 0, 0, 1)));
    }

    // ------------------------------------------------------------------ data that are refused

    private String refused(GameData data) {
        return assertThrows(IllegalStateException.class, () -> new GameData.Guard(db, data, clock)).getMessage();
    }

    @Test
    void nothingATownMayHaveIsTakenAway() {
        assertDoesNotThrow(() -> new GameData.Guard(db, running, clock), "the same again");
        assertTrue(refused(GameData.load("")).contains("building farm (" + (content.building("farm").levels.size() - 1) + " levels instead of"), "not even back to the data the server was built with");
        String gone = refused(data("without", d -> {
            withAFeast(d);
            ArrayNode missions = (ArrayNode) d.get("missions");
            missions.remove(missions.size() - 1);
            ((ObjectNode) d.get("growth").get("subjects").get(0)).put("most", 1);
        }));
        assertTrue(gone.contains("mission " + content.missions.get(content.missions.size() - 1).id), gone);
        assertTrue(gone.contains("subject " + content.growth.subjects.get(0).id + " (1 levels instead of " + content.growth.subjects.get(0).most + ")"), gone);
        assertTrue(refused(data("newer", d -> {
            withAFeast(d);
            d.get("events").get("list").forEach(e -> ((ObjectNode) e).put("days", 1));
        })).contains("changed by hand"), "the same version with something else in it");
        assertThrows(EmptyResultDataAccessException.class, () -> db.sql("SELECT most FROM content_known WHERE id = 'without'").query(Long.class).single(), "what was refused is not remembered");

        // more of everything is welcome, and from then on it has to stay
        GameData more = data("more", d -> {
            withAFeast(d);
            ArrayNode missions = (ArrayNode) d.get("missions");
            ObjectNode m = missions.get(missions.size() - 1).deepCopy();
            m.put("id", "further-on").putArray("requires").add(content.missions.get(content.missions.size() - 1).id);
            missions.add(m);
        });
        assertDoesNotThrow(() -> new GameData.Guard(db, more, clock));
        assertTrue(refused(running).contains("mission further-on"));
        db.sql("DELETE FROM content_known WHERE id IN ('further-on', 'more')").update();
    }

    /** Towns turn a learned directive into charges, so its subject may go; any other one may not. */
    @Test
    void aDirectiveThatIsHandedOutNowMayLeaveTheSubjects() {
        Content.DirectiveDef charged = content.drones.directives.stream().filter(d -> d.charged).findFirst().orElseThrow();
        Content.DirectiveDef learned = content.drones.directives.stream().filter(d -> !d.charged).findFirst().orElseThrow();
        assertTrue(content.growth.subjects.stream().noneMatch(s -> s.id.equals(charged.id)));
        db.sql("INSERT INTO content_known (kind, id, most) VALUES ('subject', ?, 10)").param(charged.id).update();
        assertDoesNotThrow(() -> new GameData.Guard(db, running, clock));
        assertTrue(refused(data("fewer", d -> {
            withAFeast(d);
            ArrayNode subjects = (ArrayNode) d.get("growth").get("subjects");
            for (int i = subjects.size() - 1; i >= 0; i--) {
                if (subjects.get(i).get("id").asText().equals(learned.id)) {
                    subjects.remove(i);
                }
            }
        })).contains("subject " + learned.id));
        db.sql("DELETE FROM content_known WHERE id = ?").param(charged.id).update();
    }

    /** An event that is over may leave the file, but not before the last reward is claimed or lost. */
    @Test
    void anEventStaysUntilItsRewardsAreClaimed() {
        long until = clock.now + HOUR;
        db.sql("INSERT INTO live_event (lane, turn, event, starts_at, ends_at, claim_until) VALUES (99, 0, 'carnival', ?, ?, ?)")
                .params(clock.now - 3 * DAY, clock.now - 35 * HOUR, until).update();
        assertTrue(refused(running).contains("event carnival (its rewards can be claimed until " + java.time.Instant.ofEpochMilli(until) + ")"));
        clock.forward(HOUR);
        assertDoesNotThrow(() -> new GameData.Guard(db, running, clock));
        db.sql("DELETE FROM live_event WHERE lane = 99").update();
    }

    @Test
    void aFileThatIsNoneIsNoticedAtOnce() throws IOException {
        assertTrue(assertThrows(IllegalStateException.class, () -> GameData.load(folder.resolve("nowhere.json").toString())).getMessage().contains("nowhere.json"));
        Path broken = Files.writeString(folder.resolve("broken.json"), "{\"version\": \"x\", \"laws\": 3");
        assertTrue(assertThrows(IllegalStateException.class, () -> GameData.load(broken.toString())).getMessage().contains("broken.json"));
        Path data = Files.write(Files.createDirectory(folder.resolve("words")).resolve("data.json"), changed("spoken", d -> { }));
        Path words = Files.writeString(data.resolveSibling("words-de.json"), "{\"Farm\": \"Hof\"}");
        assertEquals("{\"Farm\": \"Hof\"}", new String(GameData.load(data.toString()).words().get("de").json(), java.nio.charset.StandardCharsets.UTF_8));
        Files.writeString(words, "{\"Farm\": 3, ");
        assertTrue(assertThrows(IllegalStateException.class, () -> GameData.load(data.toString())).getMessage().contains("words-de.json"));
        Content wrong = data("never", d -> of(d.get("events").get("list"), "storm").put("starts", "tomorrow")).content();
        assertThrows(DateTimeParseException.class, () -> new Live(db, null, wrong, clock, null, null, null));
    }
}
