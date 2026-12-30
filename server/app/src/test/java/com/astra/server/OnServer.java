package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.astra.content.Content;
import com.astra.rules.Action;
import com.astra.rules.Barbarians;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;

/** A whole server with its database, a clock turned by hand, and players with devices. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"astra.sweep-ms=3600000", "astra.limit.per-second=0"}) // while the clock stands still, nobody would be allowed another request
@Import(OnServer.Setup.class)
abstract class OnServer {
    static final String PROTOCOL = "18";

    static final class HandClock extends Clock {
        volatile long now = 1_800_000_000_000L;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(now);
        }

        void forward(long ms) {
            now += ms;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Setup {
        @Bean
        @ServiceConnection
        MySQLContainer<?> mysql() {
            return new MySQLContainer<>("mysql:8.4");
        }

        @Bean
        @Primary
        HandClock handClock() {
            return new HandClock();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired HandClock clock;
    @Autowired Content content;
    @Autowired JdbcClient db;
    @Autowired Towns towns;
    @Autowired Battles battles;
    @Autowired VillageRules rules;
    @Autowired TransactionTemplate tx;
    private static int names;
    final ObjectMapper json = new ObjectMapper();
    /** The mark of the town the device says it has, null from an older app. */
    String has;

    record Reply(int status, JsonNode body) {
        String code() {
            return body.path("code").asText();
        }
    }

    /** A player with a device. */
    class Player {
        long id;
        String secret;
        String token;
        long seq;

        /** As if this session had been opened by such an app, when these were the game data. */
        void speaks(int protocol, String version) {
            db.sql("UPDATE session SET protocol = ?, content = ? WHERE account_id = ?").params(protocol, version, id).update();
        }

        Player() {
            JsonNode r = call("POST", "/v1/accounts", null, null).body;
            id = r.get("accountId").asLong();
            secret = r.get("secret").asText();
            signIn();
        }

        void signIn() {
            token = call("POST", "/v1/sessions", null, Map.of("accountId", id, "secret", secret)).body.get("token").asText();
            seq = 0;
        }

        Reply post(String path, Object body) {
            return call("POST", path, token, body);
        }

        Reply get(String path) {
            return call("GET", path, token, null);
        }

        Action action(String type, String target, int building, int x, int y, int count) {
            Action a = new Action();
            a.id = UUID.randomUUID().toString();
            a.seq = ++seq;
            a.type = type;
            a.target = target;
            a.building = building;
            a.x = x;
            a.y = y;
            a.count = count;
            return a;
        }

        String act(Action... actions) {
            Reply r = post("/v1/actions", Map.of("actions", List.of(actions)));
            assertEquals(200, r.status, () -> r.body.toString());
            return r.body.get("answers").get(actions.length - 1).get("code").asText();
        }

        JsonNode town() {
            return post("/v1/actions", Map.of("actions", List.of())).body.get("town");
        }

        /** Test privilege: change the stored town directly. */
        void edit(Consumer<Towns.Held> change) {
            tx.executeWithoutResult(s -> {
                Towns.Held h = towns.lock(id);
                change.accept(h);
                towns.save(h);
            });
        }

        /** The town as the rules see it. */
        Village village() {
            return json.convertValue(town().get("village"), Village.class);
        }

        void army() {
            edit(h -> {
                h.village.stock.put("soldier", 14);
                h.village.stock.put("archer", 6);
            });
        }

        /** Old and rich enough to look for opponents, or one who can be found; with troops of that age. */
        void raider() {
            edit(h -> {
                Village.Building core = h.village.buildings.get(0);
                core.level = Math.max(core.level, content.rules.raid.era);
                h.village.resources.put("gold", 100_000L);
                h.village.unitLevels.put("soldier", 6);
                h.village.unitLevels.put("archer", 5);
            });
        }

        /** Enough to win against a War Base with its defenders. */
        void greatArmy() {
            edit(h -> {
                h.village.stock.put("soldier", 80);
                h.village.stock.put("archer", 40);
                h.village.unitLevels.put("soldier", 12);
                h.village.unitLevels.put("archer", 11);
            });
        }

        JsonNode offer(String mission) {
            Reply r = post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString(), "mission", mission));
            assertEquals(200, r.status, () -> r.body.toString());
            return r.body;
        }
    }

    Reply call(String method, String path, String token, Object body) {
        return call(method, path, token, body, PROTOCOL);
    }

    Reply call(String method, String path, String token, Object body, String protocol) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token == null) {
            h.set("X-Astra-Protocol", protocol); // the session remembers it
        }
        if (has != null) {
            h.set(Slim.HEADER, has);
        }
        if (token != null) {
            h.setBearerAuth(token);
        }
        ResponseEntity<String> r = http.exchange(path, HttpMethod.valueOf(method), new HttpEntity<>(body, h), String.class);
        try {
            return new Reply(r.getStatusCode().value(), r.getBody() == null ? json.nullNode() : json.readTree(r.getBody()));
        } catch (Exception e) {
            throw new AssertionError(r.getBody(), e);
        }
    }

    /** Two players nobody else in this test class can meet, thanks to a rating of their own. */
    Player[] rivals(int rating) {
        Player a = new Player();
        Player d = new Player();
        a.army();
        a.raider();
        a.edit(h -> h.rating = rating);
        d.raider();
        d.edit(h -> {
            h.rating = rating;
            h.village.buildings.removeIf(b -> b.level > 0 && !content.building(b.type).at(b.level).produces.isEmpty()); // nothing waits outside
            h.village.resources.put("food", 1_500L);
            h.village.resources.put("gold", 1_000L);
        });
        clock.forward(600_000); // the defender goes offline
        return new Player[] {a, d};
    }

    static List<Order> assault(BattleRecord r) {
        List<Order> orders = new ArrayList<>();
        int tick = 2;
        for (int slot = 0; slot < r.army.size(); slot++) {
            for (int i = 0; i < r.army.get(slot).count; i++) {
                orders.add(new Order(tick++, Order.DEPLOY, slot, 1000, 12000 + i * 700));
            }
        }
        return orders;
    }

    /** Of an offer, a battle just begun or a replay. */
    BattleRecord recordOf(JsonNode answer) {
        return json.convertValue(answer.get("record"), BattleRecord.class);
    }

    /** Begins an offered battle. Only now the device gets to know the whole record. */
    BattleRecord start(Player p, JsonNode offer) {
        Reply r = p.post("/v1/battles/" + offer.get("battleId").asLong() + "/start", null);
        ok(r);
        return recordOf(r.body());
    }

    /** What a device sees when it shows this battle once more. */
    BattleResult again(Player p, long battle) {
        Reply r = p.get("/v1/battles/" + battle + "/replay");
        ok(r);
        return Battle.run(recordOf(r.body()), List.of(json.convertValue(r.body().get("orders"), Order[].class)));
    }

    @BeforeEach
    void later() {
        clock.forward(3_600_000);
    }

    // ------------------------------------------------------------------ alliances

    /** Puts a finished building into a town, wherever its place is free. What stands there as a ruin is repaired. */
    void house(Village v, String type, int level) {
        for (Village.Building b : v.buildings) {
            if (b.type.equals(type) && b.level == 0) {
                b.level = level;
                b.since = clock.now;
                return;
            }
        }
        for (int y = 9; y < 46; y++) {
            for (int x = 9; x < 46; x++) {
                if (rules.free(v, content.building(type), 0, x, y, 0)) {
                    Village.Building b = new Village.Building();
                    b.id = v.nextId++;
                    b.type = type;
                    b.level = level;
                    b.x = x;
                    b.y = y;
                    b.since = clock.now;
                    v.buildings.add(b);
                    return;
                }
            }
        }
        throw new AssertionError("no room for " + type);
    }

    /** A town of the fourth age with everything an alliance asks for, and an army. */
    Player lord() {
        Player p = new Player();
        p.edit(h -> {
            h.village.buildings.get(0).level = 4;
            for (String type : List.of("alliancegate", "commandpost", "barracks")) {
                house(h.village, type, 1);
            }
            allianceGold(h.village);
        });
        p.army();
        return p;
    }

    void allianceGold(Village v) {
        content.alliances.foundingCost.forEach(v.resources::put);
    }

    Reply membership(Player p, String verb, Object... more) {
        Map<String, Object> q = new HashMap<>(Map.of("id", UUID.randomUUID().toString(), "target", 0, "name", "", "emblem", 1, "doors", "open",
                "minRating", 0, "unit", "", "count", 0));
        for (int i = 0; i < more.length; i += 2) {
            q.put((String) more[i], more[i + 1]);
        }
        return p.post("/v1/alliance/" + verb, q);
    }

    static void ok(Reply r) {
        assertEquals(200, r.status(), () -> r.body().toString());
    }

    long found(Player p) {
        Reply r = membership(p, "found", "name", "Alliance " + ++names);
        ok(r);
        return r.body().get("membership").get("id").asLong();
    }

    /** An alliance of this many lords; the first one leads it. */
    List<Player> alliance(int size) {
        List<Player> all = new ArrayList<>(List.of(lord()));
        long id = found(all.get(0));
        while (all.size() < size) {
            Player p = lord();
            ok(membership(p, "join", "target", id));
            all.add(p);
        }
        return all;
    }

    Reply attack(Player p, int place) {
        return p.post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString(), "warPlace", place));
    }

    /** Sends an offered attack, from the start to the result. */
    JsonNode fight(Player p, JsonNode offer) {
        BattleRecord record = start(p, offer);
        clock.forward(190_000);
        Reply done = p.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, Barbarians.orders(record, 1), null));
        ok(done);
        return done.body();
    }

    /** What stands on the board of the player's alliance, the newest first. */
    static JsonNode board(Player p) {
        Reply r = p.get("/v1/alliance/news");
        ok(r);
        return r.body();
    }

    static void all(java.util.function.BooleanSupplier step) {
        while (step.getAsBoolean()) { }
    }

    static <T> List<T> together(int times, Callable<T> job) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(times);
        try {
            List<T> results = new ArrayList<>();
            for (Future<T> f : pool.invokeAll(java.util.Collections.nCopies(times, job))) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdown();
        }
    }
}
