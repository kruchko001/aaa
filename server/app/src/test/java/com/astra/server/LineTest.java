package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Action;
import com.astra.sim.BattleRecord;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

/** The line beside HTTP: the same requests with the same answers, and the bell. */
@TestPropertySource(properties = {"astra.gather-ms=5", "astra.remember-ms=25000", "astra.seen-at-once=false"})
class LineTest extends OnServer {
    @Autowired Bell bell;
    @Autowired Onward onward;
    @LocalServerPort int port;
    private static final HttpClient DEVICE = HttpClient.newHttpClient();
    private final java.util.ArrayList<Wired> lines = new java.util.ArrayList<>();

    /** A device with a line. */
    private final class Wired implements WebSocket.Listener {
        final WebSocket socket;
        final BlockingQueue<byte[]> answers = new LinkedBlockingQueue<>(), rings = new LinkedBlockingQueue<>();
        private final ByteArrayOutputStream part = new ByteArrayOutputStream();
        volatile boolean closed;
        private int number;
        String mark = "none";

        Wired(String token) {
            try {
                socket = DEVICE.newWebSocketBuilder().header("Authorization", "Bearer " + token).buildAsync(URI.create("ws://127.0.0.1:" + port + Lines.PATH), this).join();
            } catch (CompletionException e) {
                throw new Refused(((WebSocketHandshakeException) e.getCause()).getResponse().statusCode());
            }
            lines.add(this);
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket s, ByteBuffer some, boolean last) {
            byte[] b = new byte[some.remaining()];
            some.get(b);
            part.writeBytes(b);
            if (last) {
                byte[] all = part.toByteArray();
                part.reset();
                (all[0] == 0 ? rings : answers).add(all);
            }
            s.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket s, int code, String why) {
            closed = true;
            return null;
        }

        @Override
        public void onError(WebSocket s, Throwable e) {
            closed = true;
        }

        private Reply send(byte[] head, Object body) throws Exception {
            byte[] text = Wire.pack(json.writeValueAsBytes(body));
            byte[] all = new byte[head.length + text.length];
            head[0] = (byte) (number = number % 255 + 1);
            System.arraycopy(head, 0, all, 0, head.length);
            System.arraycopy(text, 0, all, head.length, text.length);
            socket.sendBinary(ByteBuffer.wrap(all), true).join();
            byte[] answer = answers.poll(10, TimeUnit.SECONDS);
            assertNotNull(answer, "an answer");
            assertEquals(head[0], answer[0], "to this question");
            byte[] said = java.util.Arrays.copyOfRange(answer, 3, answer.length);
            Reply r = new Reply((answer[1] & 255) << 8 | answer[2] & 255, json.readTree(Wire.packed(said) ? Wire.unpack(said, 1 << 20) : said));
            mark = r.body().path("town").path("mark").asText(mark);
            return r;
        }

        Reply ask(Object body) throws Exception {
            byte[] head = new byte[3 + mark.length()];
            head[1] = Lines.ACTIONS;
            head[2] = (byte) mark.length();
            System.arraycopy(mark.getBytes(StandardCharsets.US_ASCII), 0, head, 3, mark.length());
            return send(head, body);
        }

        Reply orders(long battle, Object body) throws Exception {
            return send(ByteBuffer.allocate(10).put(1, (byte) Lines.ORDERS).putLong(2, battle).array(), body);
        }

        /** Where the next ring says to look, 0 if there is none. */
        int ring() throws Exception {
            byte[] r = rings.poll(3, TimeUnit.SECONDS);
            return r == null ? 0 : r[1];
        }

        void silent() throws Exception {
            Thread.sleep(400);
            assertTrue(rings.isEmpty(), () -> "rang: " + rings.peek()[1]);
        }

        void waitClosed() throws Exception {
            for (int i = 0; i < 100 && !closed; i++) {
                Thread.sleep(50);
            }
            assertTrue(closed);
        }
    }

    private static final class Refused extends RuntimeException {
        final int status;

        Refused(int status) {
            this.status = status;
        }
    }

    private Wired wire(Player p) throws Exception {
        int before = bell.listeners();
        Wired w = new Wired(p.token);
        for (int i = 0; i < 100 && bell.listeners() == before; i++) {
            Thread.sleep(10);
        }
        return w;
    }

    @AfterEach
    void hangUp() throws Exception {
        bell.pretend(false);
        lines.forEach(w -> w.socket.abort());
        for (int i = 0; i < 200 && bell.listeners() > 0; i++) {
            Thread.sleep(20);
        }
        assertEquals(0, bell.listeners(), "whoever has hung up is forgotten");
        db.sql("UPDATE pause SET from_at = 0, until_at = 0").update();
        clock.forward(5_000);
    }

    // ------------------------------------------------------------------ the same as over HTTP

    @Test
    void whatIsDoneOverTheLineIsDone() throws Exception {
        Player p = new Player();
        Wired w = wire(p);
        Reply first = w.ask(Map.of());
        assertEquals(200, first.status());
        assertTrue(first.body().get("town").has("village"), "whoever has no town gets the whole");
        clock.forward(60_000);
        Action move = p.action("move", "", 4, 21, 23, 1);
        Reply done = w.ask(Map.of("actions", List.of(move)));
        assertEquals(200, done.status());
        assertFalse(done.body().has("answers"), "only what is refused is said");
        assertTrue(done.body().get("town").has("change") || done.body().get("town").size() == 2, "and then only what has changed");
        // the answer was lost, and the app repeats it over HTTP
        assertEquals("OK", p.act(move));
        Reply no = w.ask(Map.of("actions", List.of(p.action("upgrade", "", 999, 0, 0, 0))));
        assertEquals(1, no.body().get("answers").size());
        assertEquals(2, w.ask(Map.of()).body().get("town").size(), "nothing has changed: the time and the revision");
    }

    @Test
    void whatIsWrongIsAnsweredInTheSameWords() throws Exception {
        Player p = new Player();
        Wired w = wire(p);
        Action gap = p.action("collect", "", 2, 0, 0, 0);
        gap.seq = 77;
        assertEquals(p.post("/v1/actions", Map.of("actions", List.of(gap))).code(), w.ask(Map.of("actions", List.of(gap))).code());
        assertEquals("BAD_REQUEST", w.ask(Map.of("actions", List.of(Map.of("type", "collect")))).code());
        assertEquals("BAD_REQUEST", w.ask(List.of(1)).code());
        assertEquals("NOTHING_THERE", w.orders(12345, Map.of("from", 0, "orders", List.of())).code());
        p.speaks(16, "older");
        // this server has asked about the session before; the game data can only change with a new start
        assertEquals(200, w.ask(Map.of()).status());
        db.sql("UPDATE pause SET from_at = ?, until_at = ?").params(clock.now, clock.now + 60_000).update();
        clock.forward(5_000);
        Reply shut = w.ask(Map.of());
        assertEquals(503, shut.status());
        assertEquals("MAINTENANCE", shut.code());
        assertTrue(shut.body().get("millis").asLong() > 0);
        assertFalse(w.closed, "nothing of it cuts the line");
    }

    @Test
    void longMessagesComeInParts() throws Exception {
        Player p = new Player();
        Wired w = wire(p);
        List<Action> many = new java.util.ArrayList<>();
        for (int i = 0; i < content.rules.maxBatch; i++) {
            many.add(p.action("collect", "", 2, 0, 0, 0)); // names of their own that cannot be packed
        }
        assertTrue(Wire.pack(json.writeValueAsBytes(Map.of("actions", many))).length > 1_024);
        assertEquals(200, w.ask(Map.of("actions", many)).status());
        w.socket.sendBinary(ByteBuffer.allocate(70_000), true);
        w.waitClosed();
    }

    @Test
    void ordersOfABattleTakeTheLine() throws Exception {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer(content.missions.get(0).id);
        BattleRecord record = start(p, offer);
        long id = offer.get("battleId").asLong();
        Wired w = wire(p);
        clock.forward(20_000);
        Order one = new Order(5, Order.DEPLOY, 0, 500, 500);
        assertEquals(1, w.orders(id, new Api.OrderBatch(0, List.of(one), null)).body().get("total").asInt());
        assertEquals(1, w.orders(id, new Api.OrderBatch(0, List.of(one), null)).body().get("total").asInt(), "a repeat changes nothing");
        assertNotNull(record);
        ok(p.post("/v1/battles/" + id + "/finish", Map.of("from", 1, "orders", List.of())));
    }

    // ------------------------------------------------------------------ who gets a line

    @Test
    void onlyWithTheKeyOfASession() throws Exception {
        assertEquals(401, assertThrows(Refused.class, () -> new Wired("nonsense")).status);
        Player p = new Player();
        assertEquals(400, p.get(Lines.PATH).status(), "a request like any other is none");
        String old = p.token;
        Wired before = wire(p);
        p.signIn();
        assertEquals(Bell.TOWN, before.ring(), "the first device hears at once that there is another one");
        assertEquals("SESSION_ENDED", before.ask(Map.of()).code());
        assertEquals(401, assertThrows(Refused.class, () -> new Wired(old)).status);
        Wired now = new Wired(p.token);
        assertEquals(200, now.ask(Map.of()).status());
        Wired again = new Wired(p.token);
        now.waitClosed();
        assertEquals(200, again.ask(Map.of()).status(), "a new line takes the place of the last");
    }

    // ------------------------------------------------------------------ the bell

    @Test
    void itRingsForWhatIsSaidInTheAlliance() throws Exception {
        List<Player> us = alliance(3);
        Player stranger = lord();
        Wired a = wire(us.get(0));
        Wired b = wire(us.get(1));
        Wired other = wire(stranger);
        ok(membership(us.get(0), "chat", "name", "hello"));
        assertEquals(Bell.BOARD, b.ring());
        a.silent(); // who wrote it knows it
        other.silent();
        ok(membership(us.get(0), "chat", "name", "are you there"));
        b.silent(); // told already, and has not looked yet
        JsonNode news = b.ask(Map.of("look", Map.of("town", false, "news", 0))).body().get("news");
        assertEquals("are you there", news.get(0).get("words").asText());
        ok(membership(us.get(0), "chat", "name", "well"));
        assertEquals(Bell.BOARD, b.ring(), "after a look it rings again");
        assertEquals("BAD_REQUEST", membership(us.get(0), "chat", "name", "").code());
        b.ask(Map.of("look", Map.of("news", 0)));
        b.silent(); // what was refused has not happened
    }

    @Test
    void itRingsForWhatAlliesDo() throws Exception {
        List<Player> us = alliance(2);
        Wired b = wire(us.get(1));
        assertEquals(0, b.ask(Map.of()).body().get("town").get("membership").path("calls").asInt());
        ok(membership(us.get(0), "call"));
        assertEquals(Bell.TOWN, b.ring());
        assertEquals(1, us.get(1).town().get("membership").get("calls").asInt());
        b.ask(Map.of());
        ok(membership(us.get(0), "remove", "target", us.get(1).id));
        assertEquals(Bell.TOWN, b.ring() & Bell.TOWN, "removed");
        assertTrue(b.ask(Map.of()).body().get("town").toString().contains("membership"), "and the town says so");
        assertTrue(us.get(1).town().get("membership").isNull());
    }

    @Test
    void itRingsWhenTheTownIsAttackedAndWhenItIsOver() throws Exception {
        Player[] both = rivals(3_310);
        Wired d = wire(both[1]);
        d.ask(Map.of());
        clock.forward(600_000); // no word for a long time: whoever is there cannot be attacked
        JsonNode offer = both[0].offer("");
        assertEquals(Bell.TOWN, d.ring());
        assertTrue(d.ask(Map.of()).body().get("town").toString().contains("raidedUntil"));
        start(both[0], offer);
        assertEquals(Bell.TOWN, d.ring());
        d.ask(Map.of());
        clock.forward(190_000);
        ok(both[0].post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", Map.of("from", 0, "orders", List.of(new Order(1, Order.DEPLOY, 0, 500, 500)))));
        assertEquals(Bell.TOWN, d.ring());
        assertEquals(1, both[1].town().get("newRaids").asInt());
    }

    @Test
    void nothingRingsBeforeItIsWrittenDown() throws Exception {
        Player p = new Player();
        Wired w = wire(p);
        tx.executeWithoutResult(s -> {
            bell.town(p.id);
            assertNull(assertDoesNotWait(w));
            s.setRollbackOnly();
        });
        w.silent();
        tx.executeWithoutResult(s -> bell.town(p.id));
        assertEquals(Bell.TOWN, w.ring());
    }

    private static byte[] assertDoesNotWait(Wired w) {
        try {
            return w.rings.poll(300, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ several servers

    private long rings() {
        return db.sql("SELECT COUNT(*) FROM ring").query(Long.class).single();
    }

    @Test
    void serversRingForEachOther() throws Exception {
        List<Player> us = alliance(2);
        Wired b = wire(us.get(1));
        long alliance = us.get(1).town().get("membership").get("id").asLong();
        bell.meet();
        ok(membership(us.get(0), "chat", "name", "alone"));
        assertEquals(Bell.BOARD, b.ring());
        assertEquals(0, rings(), "alone it writes nothing down");
        db.sql("INSERT INTO server_here (name, at) VALUES ('another', UNIX_TIMESTAMP(NOW(3)) * 1000)").update();
        bell.meet();
        bell.hear(); // from here on
        b.ask(Map.of("look", Map.of("news", 0)));
        db.sql("INSERT INTO ring (at, server, kind, target, but, bits) VALUES (UNIX_TIMESTAMP(NOW(3)) * 1000, 'another', 'a', ?, ?, 2)").params(alliance, us.get(0).id).update();
        assertEquals(Bell.BOARD, b.ring(), "what happened on the other one");
        b.ask(Map.of("look", Map.of("news", 0)));
        ok(membership(us.get(0), "chat", "name", "two of us"));
        assertEquals(Bell.BOARD, b.ring());
        assertEquals(2, rings(), "and the other one is told");
        b.ask(Map.of("look", Map.of("news", 0)));
        b.silent(); // what it has written itself it does not hear once more
        long now = onward.millis();
        assertTrue(Math.abs(now - db.sql("SELECT clock FROM server_here WHERE name <> 'another'").query(Long.class).single()) < 60_000, "it says how late it is here");
        db.sql("UPDATE server_here SET clock = ? WHERE name = 'another'").param(now + 3_600_000).update(); // its computer was an hour ahead
        bell.meet();
        assertTrue(onward.millis() >= now + 3_600_000, "no server falls behind another one");
        assertTrue(new AstraServer().clock(db).millis() >= now + 3_600_000, "nor one that is started after them");
        db.sql("UPDATE server_here SET at = 0 WHERE name = 'another'").update();
        bell.meet();
        ok(membership(us.get(0), "chat", "name", "alone again"));
        assertEquals(Bell.BOARD, b.ring());
        assertEquals(2, rings());
    }
}
