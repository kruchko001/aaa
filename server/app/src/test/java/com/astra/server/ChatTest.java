package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Barbarians;
import com.astra.sim.BattleRecord;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;

/** What members write to each other, and who is let in at all. */
class ChatTest extends OnServer {
    private static final long HOUR = 3_600_000L;

    @AfterEach
    void open() {
        pause(0, 0);
    }

    private void pause(long from, long until) {
        db.sql("UPDATE pause SET from_at = ?, until_at = ?").params(from, until).update();
        clock.forward(5_000); // so long the last answer holds
    }

    private Reply write(Player p, String text) {
        return membership(p, "chat", "name", text);
    }

    private JsonNode newest(Player p) {
        return board(p).get(0);
    }

    // ------------------------------------------------------------------ chat

    @Test
    void whatOneWritesTheOthersRead() {
        List<Player> us = alliance(2);
        Player a = us.get(0);
        Player b = us.get(1);
        ok(write(a, "  Who has\n\ttroops for me? 😀 <b>ß</b> 中 "));
        JsonNode n = newest(b);
        assertEquals("chat", n.get("kind").asText());
        assertEquals("Who has troops for me? 😀 <b>ß</b> 中", n.get("words").asText());
        assertEquals(a.id, n.get("n").asLong());
        assertEquals(a.town().get("name"), n.get("who"));
        assertFalse(board(b).get(1).has("words"), "nothing else has words");
        Player stranger = new Player();
        assertEquals("NO_ALLIANCE", write(stranger, "hello").code());
        assertTrue(board(alliance(1).get(0)).findValuesAsText("words").isEmpty(), "nobody else reads it");
    }

    @Test
    void notEverythingIsAMessage() {
        Player a = alliance(1).get(0);
        for (String no : List.of("", "  \n ", "\u202E", "x".repeat(161))) {
            assertEquals("BAD_REQUEST", write(a, no).code());
        }
        ok(write(a, "x".repeat(160)));
        ok(write(a, "abc\u202Edef e\u0301\u0301\u0301\u0301\u0301\u0301"));
        assertEquals("abcdef e\u0301\u0301\u0301", newest(a).get("words").asText());
        for (int i = 0; i < 3; i++) {
            ok(write(a, "again"));
        }
        assertEquals("TOO_FAST", write(a, "again").code(), "five in twenty seconds");
        clock.forward(20_001);
        ok(write(a, "again"));
    }

    @Test
    void aRepeatedRequestWritesOnce() {
        Player a = alliance(1).get(0);
        Map<String, Object> q = Map.of("id", java.util.UUID.randomUUID().toString(), "name", "once");
        ok(a.post("/v1/alliance/chat", q));
        ok(a.post("/v1/alliance/chat", q));
        assertEquals(List.of("once"), board(a).findValuesAsText("words"));
    }

    @Test
    void aMessageCanBeTakenBack() {
        List<Player> us = alliance(3);
        Player leader = us.get(0);
        Player b = us.get(1);
        Player c = us.get(2);
        ok(write(b, "one"));
        long one = newest(c).get("id").asLong();
        assertEquals("NOT_ALLOWED", membership(c, "unsay", "target", one).code());
        ok(membership(b, "unsay", "target", one));
        JsonNode fresh = c.get("/v1/alliance/news?after=" + one).body();
        assertEquals("unsaid", fresh.get(0).get("kind").asText());
        assertEquals(one, fresh.get(0).get("n").asLong());
        assertTrue(board(c).findValuesAsText("words").isEmpty());
        assertEquals("NOTHING_THERE", membership(b, "unsay", "target", one).code());

        ok(write(b, "two"));
        ok(membership(leader, "unsay", "target", newest(c).get("id").asLong()));
        assertTrue(board(c).findValuesAsText("words").isEmpty());
        ok(write(leader, "three"));
        long three = newest(c).get("id").asLong();
        db.sql("UPDATE alliance_member SET standing = 2 WHERE account_id = ?").param(b.id).update();
        assertEquals("NOT_ALLOWED", membership(b, "unsay", "target", three).code(), "nobody silences the leader");
        assertEquals("NOTHING_THERE", membership(alliance(1).get(0), "unsay", "target", three).code(), "nor another alliance");
        long joined = 0;
        for (JsonNode n : board(leader)) {
            joined = n.get("kind").asText().equals("joined") ? n.get("id").asLong() : joined;
        }
        assertTrue(joined > 0);
        assertEquals("NOTHING_THERE", membership(leader, "unsay", "target", joined).code(), "what has happened stays");
    }

    @Test
    void complaintsKeepTheWords() {
        List<Player> us = alliance(3);
        Player a = us.get(0);
        ok(write(a, "something bad"));
        long id = newest(a).get("id").asLong();
        assertEquals("NOT_ALLOWED", membership(a, "complain", "target", id).code());
        ok(membership(us.get(1), "complain", "target", id));
        ok(membership(us.get(1), "complain", "target", id));
        ok(membership(us.get(2), "complain", "target", id));
        ok(membership(a, "unsay", "target", id));
        Map<String, Object> seen = db.sql("SELECT times, words, writer FROM complaint WHERE news_id = ?").param(id).query().singleRow();
        assertEquals(2L, seen.get("times"));
        assertEquals("something bad", seen.get("words"));
        assertEquals(a.id, seen.get("writer"));

        db.sql("UPDATE account SET muted_until = ? WHERE id = ?").params(clock.now + 60_000, a.id).update();
        assertEquals("MUTED", write(a, "more").code());
        ok(membership(a, "say", "count", 1));
        clock.forward(60_001);
        ok(write(a, "more"));
    }

    @Autowired Alliances alliances;

    @Test
    void oldMessagesGo() {
        Player a = alliance(1).get(0);
        ok(write(a, "old"));
        clock.forward(29 * 24 * HOUR);
        ok(write(a, "new"));
        clock.forward(2 * 24 * HOUR);
        alliances.tidy(clock.now);
        assertEquals(List.of("new"), board(a).findValuesAsText("words"));
        assertTrue(board(a).size() > 1, "what has happened stays");
    }

    // ------------------------------------------------------------------ who gets in

    @Test
    void duringMaintenanceNobodyGetsIn() {
        Player p = new Player();
        pause(clock.now + HOUR, clock.now + 2 * HOUR);
        ok(p.get("/v1/battles"));
        clock.forward(HOUR);
        Reply r = p.get("/v1/battles");
        assertEquals(503, r.status());
        assertEquals("MAINTENANCE", r.code());
        assertEquals(HOUR - 5_000, r.body().get("millis").asLong());
        assertEquals("MAINTENANCE", call("POST", "/v1/accounts", null, Map.of()).code());
        assertEquals("UPDATE_REQUIRED", call("POST", "/v1/accounts", null, Map.of(), "1").code(), "that comes first: the app may not know the other");
        clock.forward(HOUR);
        ok(p.get("/v1/battles"));
        assertFalse(p.get("/v1/towns/999999999").body().has("millis"));
    }

    @Test
    void aBattleIsFoughtToItsEnd() {
        Player me = new Player();
        me.edit(h -> {
            house(h.village, "barracks", 1);
            h.village.stock.put("soldier", 5);
        });
        JsonNode offer = me.post("/v1/battles", Map.of("requestId", java.util.UUID.randomUUID().toString(), "mission", "fertile-crescent")).body();
        String battle = "/v1/battles/" + offer.get("battleId").asLong();
        BattleRecord record = start(me, offer);
        pause(clock.now, clock.now + HOUR);
        assertEquals("MAINTENANCE", me.get("/v1/battles").code());
        clock.forward(190_000);
        List<Order> orders = Barbarians.orders(record, 1);
        assertFalse(orders.isEmpty());
        ok(me.post(battle + "/orders", new Api.OrderBatch(0, orders.subList(0, 1), null)));
        Reply end = me.post(battle + "/finish", new Api.OrderBatch(0, orders, null));
        ok(end);
        assertTrue(end.body().get("outcome").has("result"));
        assertEquals("MAINTENANCE", me.post("/v1/battles", Map.of("requestId", java.util.UUID.randomUUID().toString(), "mission", "fertile-crescent")).code());
    }

    @Test
    void someRegionsStayOutside() {
        Doors doors = doors("X-Region", " aa , BB");
        for (String in : new String[] {"CC", "", null}) {
            doors.check(from(in), false);
        }
        for (String out : List.of("AA", "bb", " aa ")) {
            ApiException e = assertThrows(ApiException.class, () -> doors.check(from(out), true));
            assertEquals("REGION_BLOCKED", e.code);
            assertEquals(451, e.status.value());
        }
        doors("", "").check(from("AA"), false);
        assertThrows(IllegalStateException.class, () -> doors("", "AA"), "nobody could tell where they are");
        ok(new Player().get("/v1/battles"));
    }

    private Doors doors(String header, String blocked) {
        return new Doors(db, clock, new AstraServer.Settings(0, true, 0, 0, 0, 0, 0, 0, true, "", null, null, new AstraServer.Region(header, blocked), null));
    }

    private static MockHttpServletRequest from(String region) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        if (region != null) {
            r.addHeader("X-Region", region);
        }
        return r;
    }
}
