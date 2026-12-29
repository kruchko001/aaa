package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What the server notices about devices, how much they may ask, and towns that are closed. */
class WatchTest extends OnServer {
    @Autowired Watch watch;
    @Autowired Limits limits;
    @Autowired AstraServer.Settings settings;

    /** What has been written down about a player, without the hours. */
    Map<String, Integer> notes(Player p) {
        watch.write();
        Map<String, Integer> all = new TreeMap<>();
        db.sql("SELECT kind, SUM(times) FROM watch WHERE account_id = ? AND kind <> 'hours' GROUP BY kind").param(p.id).query(r -> {
            all.put(r.getString(1), r.getInt(2));
        });
        return all;
    }

    record Suspect(int weight, String what) {}

    /** The view looks at the last seven days of the real calendar. */
    Suspect suspect(Player p, int daysAgo) {
        watch.write();
        db.sql("UPDATE watch SET day = UNIX_TIMESTAMP() DIV 86400 - ? WHERE account_id = ?").params(daysAgo, p.id).update();
        return db.sql("SELECT weight, what FROM suspect WHERE account_id = ?").param(p.id).query((r, n) -> new Suspect(r.getInt(1), r.getString(2))).optional().orElse(null);
    }

    JsonNode finish(Player p, JsonNode offer, List<Order> orders, String hash) {
        Reply r = p.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, orders, hash));
        ok(r);
        return r.body().get("outcome").get("result");
    }

    /** Hands in the orders from this one on up to that one, a second after the last of them was given and so long after the first of them as the phone has lost. */
    void handIn(Player p, JsonNode offer, BattleRecord record, List<Order> orders, int from, int to, long begun, long lost) {
        clock.now = Math.max(clock.now, begun + orders.get(to - 1).tick * (long) record.tickMs + 1_000 + lost);
        ok(p.post("/v1/battles/" + offer.get("battleId").asLong() + "/orders", new Api.OrderBatch(from, orders.subList(from, to), null)));
    }

    /** One soldier after the other, so many seconds apart. */
    List<Order> slowly(BattleRecord record, int seconds) {
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < record.army.get(0).count; i++) {
            orders.add(new Order(2 + i * seconds * 1000 / record.tickMs, Order.DEPLOY, 0, 1000, 12000 + i * 700));
        }
        return orders;
    }

    @Test
    void anHonestPlayerIsNotNoticed() {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        BattleRecord record = start(p, offer);
        long begun = clock.now;
        List<Order> orders = assault(record);
        Battle battle = Battle.fought(record, orders);
        for (int i = 0; i < orders.size(); i++) {
            handIn(p, offer, record, orders, i, i + 1, begun, 0);
        }
        clock.now = begun + battle.result().ticks * (long) record.tickMs + 5_000;
        finish(p, offer, orders, battle.result().hash);
        p.act(p.action("place", "barracks", 0, 21, 15, 1));
        assertEquals(Map.of(), notes(p));
        assertEquals(null, suspect(p, 1));
        assertTrue(db.sql("SELECT times FROM watch WHERE account_id = ? AND kind = 'hours'").param(p.id).query(Integer.class).single() > 0);
    }

    /** Nothing of it changes a result: the server computes it from the orders the rules allow. */
    @Test
    void whatNoHonestAppDoesIsWrittenDown() {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        BattleRecord record = start(p, offer);
        String path = "/v1/battles/" + offer.get("battleId").asLong() + "/orders";
        assertEquals("TOO_FAST", p.post(path, new Api.OrderBatch(0, List.of(new Order(900, Order.DEPLOY, 0, 500, 500)), null)).code());
        List<Order> fair = assault(record);
        List<Order> orders = new ArrayList<>(fair);
        Order more = new Order(orders.get(orders.size() - 1).tick, Order.DEPLOY, 0, 1000, 12000); // one soldier more than there are
        orders.add(more);
        clock.forward(190_000);
        JsonNode result = finish(p, offer, orders, "0123456789abcdef"); // all of them now, at the end
        assertEquals(Battle.run(record, fair).hash, result.get("hash").asText());
        assertEquals("CAPACITY", p.act(p.action("place", "barracks", 0, 21, 15, 1), p.action("train", "soldier", 0, 0, 0, 500)));
        Map<String, Integer> notes = notes(p);
        assertEquals(1, notes.get("future"));
        assertEquals(1, notes.get("forbidden"));
        assertEquals(1, notes.get("differs"));
        assertEquals(1, notes.get("refused"));
        assertEquals("battle " + offer.get("battleId").asLong() + ", 1 orders", db.sql("SELECT note FROM watch WHERE account_id = ? AND kind = 'forbidden'").param(p.id).query(String.class).single());

        assertEquals(1, notes.get("held"), "all orders have come at the end");
        int slow = notes.getOrDefault("slow", 0);
        assertEquals(new Suspect(26 + slow, "differs forbidden future held" + (slow > 0 ? " slow" : "")), suspect(p, 1), "a refused action alone means nothing");
        assertEquals(null, suspect(p, 8), "it is forgotten after a week");
    }

    /** Whoever stops the game to think takes longer than the steps of the battle. */
    @Test
    void aBattleThatWasStoppedIsNoticed() {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        BattleRecord record = start(p, offer);
        long begun = clock.now;
        List<Order> orders = slowly(record, 5);
        Battle battle = Battle.fought(record, orders);
        for (int i = 0; i < orders.size() && orders.get(i).tick < battle.result().ticks; i++) {
            handIn(p, offer, record, orders, i, i + 1, begun, i < 3 ? 0 : 50_000); // put aside after the third
        }
        clock.now = begun + battle.result().ticks * (long) record.tickMs + 51_000;
        finish(p, offer, orders, battle.result().hash);
        assertEquals(Map.of("slow", 1), notes(p), "a phone that has fallen behind stays behind");
        assertEquals(new Suspect(1, "slow"), suspect(p, 1));
    }

    /** A changed app could hold its orders back, try out others on a copy meanwhile and send the best. They come late then, and those after them do not. */
    @Test
    void ordersThatWereHeldBackAreNoticed() {
        // all of them at the end, though they were given in the first seconds
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        BattleRecord record = start(p, offer);
        long begun = clock.now;
        List<Order> orders = slowly(record, 1).subList(0, 3);
        Battle battle = Battle.fought(record, orders);
        assertTrue(battle.result().ticks * record.tickMs > 60_000);
        clock.now = begun + battle.result().ticks * (long) record.tickMs + 1_000;
        assertEquals(battle.result().hash, finish(p, offer, orders, battle.result().hash).get("hash").asText(), "it changes nothing");
        assertEquals(Map.of("held", 1), notes(p));
        assertEquals(new Suspect(1, "held"), suspect(p, 1));

        // forty seconds without a connection, and then on time again: once, however many come after it
        Player q = new Player();
        q.army();
        offer = q.offer("fertile-crescent");
        record = start(q, offer);
        begun = clock.now;
        orders = slowly(record, 5);
        handIn(q, offer, record, orders, 0, 9, begun, 0);
        for (int i = 9; i < 14; i++) {
            handIn(q, offer, record, orders, i, i + 1, begun, 0);
        }
        assertEquals(Map.of("held", 1), notes(q));

        // the same, and never heard of again: its battle is settled all the same
        Player r = new Player();
        r.army();
        offer = r.offer("fertile-crescent");
        record = start(r, offer);
        clock.forward(100_000);
        ok(r.post("/v1/battles/" + offer.get("battleId").asLong() + "/orders", new Api.OrderBatch(0, slowly(record, 1).subList(0, 3), null)));
        assertEquals(Map.of(), notes(r), "it may have been put aside so long");
        clock.forward(3_600_000);
        while (battles.settleOneAbandoned()) { }
        assertEquals(Map.of("held", 1), notes(r));
    }

    @Test
    void nobodyPlaysAllDay() {
        Player p = new Player();
        clock.now = (clock.now / 86_400_000L + 1) * 86_400_000L;
        for (int hour = 0; hour < 19; hour++) {
            assertEquals("OK", p.act(p.action("move", "", 2, 15 + hour % 2, 21, 1)));
            clock.forward(3_600_000);
        }
        assertEquals(null, suspect(p, 1), "a long day");
        p.act(p.action("move", "", 2, 17, 21, 1));
        db.sql("UPDATE watch SET day = ? WHERE account_id = ?").params(clock.now / 86_400_000L, p.id).update();
        assertEquals(new Suspect(10, "hours"), suspect(p, 1));
    }

    /** Errors of our own app are told by the device. They say nothing about the player. */
    @Test
    void aDeviceTellsWhatWentWrong() {
        Player p = new Player();
        p.speaks(Integer.parseInt(PROTOCOL), "older data");
        ok(p.post("/v1/report", new Api.Report("stopped", 0, "NullReferenceException\n  at Town.Show")));
        p.speaks(Integer.parseInt(PROTOCOL), content.version);
        ok(p.post("/v1/report", new Api.Report("replay", 77, "x".repeat(5_000))));
        assertEquals(400, p.post("/v1/report", new Api.Report("praise", 0, "well done")).status());
        assertEquals(400, p.post("/v1/report", Map.of("kind", "stopped")).status());
        assertEquals(401, call("POST", "/v1/report", null, new Api.Report("stopped", 0, "x")).status());
        assertEquals(Map.of("stopped", 1, "replay", 1), notes(p));
        assertEquals("NullReferenceException at Town.Show", db.sql("SELECT note FROM watch WHERE account_id = ? AND kind = 'stopped'").param(p.id).query(String.class).single());
        assertTrue(db.sql("SELECT note FROM watch WHERE account_id = ? AND kind = 'replay'").param(p.id).query(String.class).single().startsWith("battle 77: xxx"));
        assertEquals(null, suspect(p, 1));
    }

    @Test
    void whoAsksTooMuchHasToWait() {
        Player p = new Player();
        Player other = new Player();
        AstraServer.Limit off = limits.limit;
        assertEquals(0, off.perSecond());
        try {
            limits.limit = new AstraServer.Limit(5, 60);
            for (int i = 0; i < 60; i++) {
                assertEquals(200, p.get("/v1/ranking").status());
            }
            Reply enough = p.get("/v1/ranking");
            assertEquals(429, enough.status());
            assertEquals("TOO_MANY", enough.code());
            assertEquals("TOO_MANY", p.post("/v1/actions", Map.of("actions", List.of(p.action("place", "barracks", 0, 21, 15, 1)))).code());
            assertEquals(200, other.get("/v1/ranking").status(), "nobody else has to wait");
            clock.forward(1_000);
            assertEquals(content.start.buildings.size(), p.town().get("village").get("buildings").size(), "what was refused has changed nothing");
            for (int i = 0; i < 4; i++) {
                assertEquals(200, p.get("/v1/ranking").status());
            }
            assertEquals(429, p.get("/v1/ranking").status());
            clock.forward(3_600_000);
            for (int i = 0; i < 60; i++) {
                assertEquals(200, p.get("/v1/ranking").status());
            }
            assertEquals(429, p.get("/v1/ranking").status(), "an hour does not bring more than the most");
        } finally {
            limits.limit = off;
        }
        assertEquals(4, notes(p).get("flood"));
        assertFalse(notes(other).containsKey("flood"));
        assertEquals(null, suspect(p, 1), "a few of them are nothing");
        db.sql("UPDATE watch SET times = 250 WHERE account_id = ? AND kind = 'flood'").param(p.id).update();
        assertEquals(new Suspect(2, "flood"), suspect(p, 1));
    }

    /** Only the people who run the game close a town, by hand. Its battles go on being settled, and it opens again by itself. */
    @Test
    void aClosedTown() {
        Player p = new Player();
        db.sql("UPDATE account SET closed_until = ? WHERE id = ?").params(clock.now + 60_000, p.id).update();
        Reply r = p.get("/v1/battles");
        assertEquals(403, r.status());
        assertEquals("TOWN_CLOSED", r.code());
        assertEquals("TOWN_CLOSED", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).code());
        assertEquals("UNKNOWN_ACCOUNT", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", "guess")).code(), "nobody else is told");
        clock.forward(60_000);
        assertEquals(200, p.get("/v1/battles").status());
        p.signIn();
        assertEquals(content.start.buildings.size(), p.town().get("village").get("buildings").size());
    }

    /** The same numbers as in the settings the game is delivered with: they are switched off only here. */
    @Test
    void theAppStaysFarBelowTheLimit() throws Exception {
        String yml = new String(getClass().getResourceAsStream("/application.yml").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(yml.contains("per-second: ${ASTRA_LIMIT_PER_SECOND:5}"));
        assertTrue(yml.contains("burst: ${ASTRA_LIMIT_BURST:60}"));
        assertEquals(Integer.parseInt(PROTOCOL), settings.minProtocol());
    }
}
