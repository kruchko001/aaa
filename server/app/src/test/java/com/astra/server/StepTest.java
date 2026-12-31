package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Action;
import com.astra.rules.Village;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/** How towns are written: only what has changed, together with those of others, and without a lock. With everything the server remembers, as in the real game. */
@TestPropertySource(properties = {"astra.gather-ms=15", "astra.remember-ms=25000", "astra.seen-at-once=false"})
class StepTest extends OnServer {
    @Autowired Json texts;
    @Autowired Stored stored;

    private record Kept(byte[] state, long base, Long today, byte[] changed) {}

    private Kept kept(Player p) {
        return db.sql("SELECT v.state, v.revision, t.revision, t.changed FROM village v LEFT JOIN step t ON t.account_id = v.account_id WHERE v.account_id = ?").param(p.id)
                .query((r, n) -> new Kept(r.getBytes(1), r.getLong(2), r.getObject(3, Long.class), r.getBytes(4))).single();
    }

    /** As a server would read it that has just been started: from the database alone. */
    private Village fromDatabase(Player p) {
        Kept k = kept(p);
        return stored.open(new Stored.Body(0, Village.SCHEMA, k.state, k.changed)).village();
    }

    private static Action again(Action a) {
        return a; // the same id, the same number
    }

    private Action move(Player p, int y) {
        return p.action("move", "", 4, 21, y, 1);
    }

    private int at(Player p) {
        return p.village().buildings.stream().filter(b -> b.id == 4).findFirst().orElseThrow().y;
    }

    @Test
    void onlyTheChangeIsWritten() {
        Player p = new Player();
        assertEquals("OK", p.act(move(p, 20))); // the first of a session writes the whole town
        Kept first = kept(p);
        assertNull(first.changed);
        for (int i = 0; i < 6; i++) {
            clock.forward(5_000);
            assertEquals("OK", p.act(move(p, 21 + i % 2)));
            Kept k = kept(p);
            assertArrayEquals(first.state, k.state);
            assertEquals(first.base, k.base);
            assertEquals(first.today + 1 + i, k.today);
            assertTrue(k.changed.length < 300, k.changed.length + " bytes");
            assertEquals(p.town().get("revision").asLong(), k.today);
            assertEquals(21 + i % 2, fromDatabase(p).buildings.stream().filter(b -> b.id == 4).findFirst().orElseThrow().y);
        }
        p.edit(h -> h.village.resources.merge("gold", 7L, Long::sum)); // whatever is not an ordinary action writes it whole, out of today's town
        Kept whole = kept(p);
        assertNull(whole.changed);
        assertEquals(whole.base, whole.today);
        assertEquals(first.today + 7, whole.today);
        assertEquals(22, at(p));
        assertEquals("OK", p.act(move(p, 20)));
        assertNotNull(kept(p).changed);
    }

    /** Hundreds of steps of all kinds: at any time the database alone holds the town that the player sees. */
    @Test
    void theDatabaseHoldsTheSameTown() {
        Player p = new Player();
        p.edit(h -> {
            h.village.resources.replaceAll((r, n) -> 100_000L);
            h.village.stock.put("soldier", 5);
        });
        int wholes = 0;
        for (int i = 0; i < 60; i++) {
            clock.forward(20_000);
            Village v = p.village();
            List<Action> all = new ArrayList<>(List.of(move(p, 20 + i % 3), p.action("collect", "", v.buildings.get(i % v.buildings.size()).id, 0, 0, 1),
                    p.action("train", "soldier", v.buildings.get(i % v.buildings.size()).id, 0, 0, 1)));
            if (i % 5 == 0) {
                all.add(p.action("place", i % 2 == 0 ? "house" : "farm", 0, 9 + i % 37, 9 + i * 7 % 37, 1));
            }
            p.act(all.toArray(new Action[0]));
            wholes += kept(p).changed == null ? 1 : 0;
            Village read = fromDatabase(p), seen = p.village();
            rules.settle(read, clock.now);
            read.luck = 0; // no device is told
            assertEquals(seen.digest(), read.digest());
        }
        assertTrue(wholes < 20, wholes + " of 60 were written whole");
    }

    private void thirdAge(Player p) {
        p.edit(h -> {
            h.village.resources.replaceAll((r, n) -> 5_000L);
            h.village.buildings.stream().filter(b -> b.type.equals("towncenter")).findFirst().orElseThrow().level = 3;
        });
    }

    /** A first farm stands after three seconds, and whoever goes on with it at once sends both steps together. */
    @Test
    void stepsKeepTheirDistance() {
        for (boolean first : List.of(true, false)) { // the first request of a session is done under a lock
            Player p = new Player();
            thirdAge(p);
            if (!first) {
                p.act(move(p, 21));
            }
            clock.forward(20_000);
            Action farm = p.action("place", "farm", 0, 21, 15, 1), up = p.action("upgrade", "", p.village().nextId, 0, 0, 1);
            farm.ago = 3_100;
            assertEquals("OK", p.act(farm, up));
            Village.Building b = p.village().buildings.stream().filter(x -> x.id == up.building).findFirst().orElseThrow();
            assertEquals(1, b.level);
            assertEquals(clock.now, b.job.startedAt);
        }
    }

    /** Nobody makes a step older than the last time the town was written, or than somebody can have played without a line. */
    @Test
    void noStepIsOlderThanItCanBe() {
        Player p = new Player();
        thirdAge(p);
        p.act(move(p, 21));
        clock.forward(2_000);
        Action farm = p.action("place", "farm", 0, 21, 15, 1), up = p.action("upgrade", "", p.village().nextId, 0, 0, 1);
        farm.ago = 3_600_000;
        assertEquals("BUSY", p.act(farm, up)); // it was done after the step before, two seconds ago
        clock.forward(24 * 3_600_000L);
        Action wait = p.action("upgrade", "", up.building, 0, 0, 1);
        wait.ago = Integer.MAX_VALUE;
        assertEquals("OK", p.act(wait));
        Village.Building b = p.village().buildings.stream().filter(x -> x.id == up.building).findFirst().orElseThrow();
        assertTrue(b.level == 2 && b.job == null || b.job.startedAt == clock.now - Towns.LONGEST_AGO_MS, "started " + (b.job == null ? "" : clock.now - b.job.startedAt));
        Action next = p.action("move", "", 4, 21, 20, 1);
        next.ago = -5_000; // nor does anything happen in the future
        assertEquals("OK", p.act(next));
    }

    @Test
    void nothingIsDoneTwice() {
        Player p = new Player();
        Action a = move(p, 20), b = p.action("place", "barracks", 0, 21, 15, 1), bad = p.action("place", "barracks", 0, -5, 15, 1);
        assertNotEquals("OK", p.act(a, b, bad));
        int buildings = p.village().buildings.size();
        long revision = kept(p).today;
        Reply first = p.post("/v1/actions", Map.of("actions", List.of(again(a), again(b), again(bad))));
        assertEquals(List.of("OK", "OK"), List.of(first.body().at("/answers/0/code").asText(), first.body().at("/answers/1/code").asText()));
        assertNotEquals("OK", first.body().at("/answers/2/code").asText());
        assertEquals(revision, kept(p).today);

        // the answer was lost, and something new goes along
        Action c = move(p, 22);
        assertEquals("OK", p.act(again(a), again(b), again(bad), c));
        assertEquals(buildings, p.village().buildings.size());
        assertEquals("OK", p.act(again(a), again(b), again(bad), c));

        // the app was closed before it heard the answer, and sends it in a new session, some of it later than the rest
        p.signIn();
        for (Action x : List.of(a, b, bad, c)) {
            x.seq = ++p.seq;
        }
        assertEquals("OK", p.act(a, b));
        assertNotEquals("OK", p.act(bad));
        assertEquals("OK", p.act(c, move(p, 21)));
        assertEquals(buildings, p.village().buildings.size());
        assertEquals(21, at(p));

        // and once more after three others
        for (int i = 0; i < 3; i++) {
            p.signIn();
            assertEquals("OK", p.act(move(p, 20)));
        }
        p.signIn();
        b.seq = ++p.seq;
        c.seq = ++p.seq;
        assertEquals("OK", p.act(b, c));
        assertEquals(buildings, p.village().buildings.size());
        assertEquals(20, at(p), "c was done long ago");

        // whoever has been replaced is told at once, although this server remembers their session
        String old = p.token;
        p.signIn();
        assertEquals("SESSION_ENDED", call("POST", "/v1/actions", old, Map.of("actions", List.of(move(p, 22)))).code());
        assertEquals("SESSION_ENDED", call("POST", "/v1/actions", old, Map.of()).code());
        p.seq = 0;
        Reply gap = p.post("/v1/actions", Map.of("actions", List.of(move(p, 21), skip(p))));
        assertEquals("SEQUENCE_GAP", gap.code());
        assertEquals(20, at(p), "all or nothing");
    }

    private Action skip(Player p) {
        p.seq += 3;
        return move(p, 22);
    }

    private <T> List<T> together(List<Callable<T>> all) throws Exception {
        CyclicBarrier start = new CyclicBarrier(all.size());
        try (ExecutorService many = Executors.newFixedThreadPool(all.size())) {
            List<Future<T>> later = new ArrayList<>();
            for (Callable<T> one : all) {
                later.add(many.submit(() -> {
                    start.await();
                    return one.call();
                }));
            }
            List<T> done = new ArrayList<>();
            for (Future<T> f : later) {
                done.add(f.get(60, TimeUnit.SECONDS));
            }
            return done;
        }
    }

    private long questions() {
        return db.sql("SHOW GLOBAL STATUS LIKE 'Questions'").query((r, n) -> r.getLong(2)).single();
    }

    /** Many at once share their questions; and what is wrong with one is no harm to the others. */
    @Test
    void manyTravelTogether() throws Exception {
        List<Player> all = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            all.add(new Player());
        }
        all.forEach(p -> assertEquals("OK", p.act(move(p, 20))));
        Player gap = all.get(5), ended = all.get(6);
        String old = ended.token;
        ended.signIn();
        ended.token = old;
        gap.seq += 2;
        long before = questions();
        List<Reply> replies = together(all.stream().<Callable<Reply>>map(p -> () -> p.post("/v1/actions", Map.of("actions", List.of(move(p, 22))))).toList());
        long asked = questions() - before;
        for (int i = 0; i < all.size(); i++) {
            Player p = all.get(i);
            assertEquals(p == gap ? "SEQUENCE_GAP" : p == ended ? "SESSION_ENDED" : "OK", p == gap || p == ended ? replies.get(i).code() : replies.get(i).body().at("/answers/0/code").asText());
            int y = fromDatabase(p).buildings.stream().filter(b -> b.id == 4).findFirst().orElseThrow().y;
            assertEquals(p == gap || p == ended ? 20 : 22, y);
        }
        assertTrue(asked < 2 * all.size(), asked + " questions for " + all.size() + " players");
    }

    /** The same town is changed from two sides at once: no step gets lost, and none counts twice. */
    @Test
    void whoeverIsSlowerDoesItAgain() throws Exception {
        Player p = new Player();
        assertEquals("OK", p.act(move(p, 20)));
        long gold = fromDatabase(p).amount("gold"), revision = kept(p).today;
        for (int round = 0; round < 25; round++) {
            Action a = move(p, 20 + round % 3);
            Callable<String> edits = () -> {
                p.edit(h -> h.village.resources.merge("gold", -1L, Long::sum));
                return "OK";
            };
            assertEquals(List.of("OK", "OK", "OK"), together(List.of(edits, () -> p.act(a), () -> p.act(a)))); // the app has sent it twice
        }
        assertEquals(gold - 25, fromDatabase(p).amount("gold"));
        assertEquals(20 + 24 % 3, at(p));
        assertEquals(revision + 50, kept(p).today);
    }

    /** One of those who travel together is locked for a while: they wait, and all arrive. */
    @Test
    void aLockedTownHoldsNobodyBackForLong() throws Exception {
        Player a = new Player(), b = new Player();
        a.act(move(a, 20));
        b.act(move(b, 20));
        CountDownLatch locked = new CountDownLatch(1);
        Callable<String> holds = () -> tx.execute(s -> {
            towns.save(towns.lock(a.id));
            locked.countDown();
            sleep(700);
            return "OK";
        });
        Callable<String> one = () -> {
            locked.await();
            return a.act(move(a, 22));
        }, two = () -> {
            locked.await();
            return b.act(move(b, 22));
        };
        assertEquals(List.of("OK", "OK", "OK"), together(List.of(holds, one, two)));
        assertEquals(List.of(22, 22), List.of(at(a), at(b)));
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What was taken back must not be remembered. */
    @Test
    void whatWasTakenBackHasNeverBeen() {
        Player p = new Player();
        p.act(move(p, 20));
        long gold = p.village().amount("gold");
        tx.executeWithoutResult(s -> {
            Towns.Held h = towns.lock(p.id);
            h.village.resources.put("gold", 1L);
            towns.save(h);
            assertEquals(1L, towns.lock(p.id).village.amount("gold"));
            s.setRollbackOnly();
        });
        assertEquals(gold, p.village().amount("gold"));
        p.edit(h -> h.village.resources.put("gold", 5L)); // gets the same revision that was taken back
        assertEquals(5L, p.village().amount("gold"));
        assertEquals("OK", p.act(move(p, 21)));
        assertEquals(5L, fromDatabase(p).amount("gold"));
    }

    /** What others have done outside the town may come a little later with an action, but with every look. */
    @Test
    void aLookIsNew() {
        Player p = new Player();
        p.act(move(p, 20));
        db.sql("INSERT INTO letter (reader, words, from_at, until_at, newcomers) VALUES (?, CAST(? AS JSON), ?, ?, TRUE)")
                .params("town:" + p.id, "{\"en\": {\"title\": \"T\", \"text\": \"X\"}}", clock.now - 1, clock.now + 86_400_000L).update();
        Reply deed = p.post("/v1/actions", Map.of("actions", List.of(move(p, 21))));
        int known = deed.body().at("/town/letters").asInt();
        assertEquals(known + 1, p.town().get("letters").asInt());
        assertEquals(known + 1, p.post("/v1/actions", Map.of("actions", List.of(move(p, 22)))).body().at("/town/letters").asInt());
        clock.forward(26_000);
        db.sql("DELETE FROM letter WHERE reader = ?").param("town:" + p.id).update();
        assertEquals(known, p.post("/v1/actions", Map.of("actions", List.of(move(p, 21)))).body().at("/town/letters").asInt());
    }

    /** The app packs what it sends with the usual texts, and gets its answers like that. */
    @Test
    void packedOnTheWay() {
        Player p = new Player();
        byte[] plain = texts.write(Map.of("actions", List.of(move(p, 20)))).getBytes(StandardCharsets.UTF_8);
        byte[] sent = Wire.pack(plain);
        assertTrue(Wire.packed(sent) && sent.length < plain.length);
        ResponseEntity<byte[]> r = packed(p, sent, Wire.SPEAKS);
        assertEquals(200, r.getStatusCode().value());
        assertNull(r.getHeaders().getContentType());
        assertNull(r.getHeaders().getFirst("Content-Encoding"));
        assertTrue(Wire.packed(r.getBody()));
        assertEquals("OK", texts.parse(Wire.unpack(r.getBody(), 1 << 20)).at("/answers/0/code").asText());
        assertFalse(Wire.packed(packed(p, plain, "curl").getBody()), "whoever does not say so cannot read it");
        assertEquals(400, packed(p, Arrays.copyOf(sent, 9), "curl").getStatusCode().value());
        assertEquals(400, packed(p, Wire.pack(("{\"actions\":[" + " ".repeat(600_000) + "]}").getBytes(StandardCharsets.UTF_8)), "curl").getStatusCode().value());
    }

    private ResponseEntity<byte[]> packed(Player p, byte[] body, String agent) {
        HttpHeaders h = new HttpHeaders();
        h.set("Content-Type", Wire.TYPE);
        h.set("User-Agent", agent);
        h.setBearerAuth(p.token);
        return http.exchange("/v1/actions", HttpMethod.POST, new HttpEntity<>(body, h), byte[].class);
    }

    @Autowired org.testcontainers.containers.MySQLContainer<?> mysql;

    private void onlyReads(boolean yes) throws Exception {
        try (java.sql.Connection root = java.sql.DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword()); java.sql.Statement s = root.createStatement()) {
            s.execute(yes ? "SET GLOBAL super_read_only = ON" : "SET GLOBAL read_only = OFF");
        }
    }

    /** While another database takes the place of this one it only reads. The app has to try again then, not to give up what it has not sent yet. */
    @Test
    void aDatabaseThatOnlyReadsIsBusy() throws Exception {
        Player p = new Player();
        assertEquals("OK", p.act(move(p, 20)));
        assertEquals("OK", p.act(move(p, 21)));
        Action next = move(p, 22);
        onlyReads(true);
        try {
            for (int i = 0; i < 5; i++) {
                Reply r = p.post("/v1/actions", Map.of("actions", List.of(next)));
                assertEquals(503, r.status());
                assertEquals("BUSY", r.code());
            }
            assertEquals(21, at(p));
            assertNotNull(p.town(), "looking still works");
        } finally {
            onlyReads(false);
        }
        assertEquals("OK", p.act(again(next)));
        assertEquals(22, at(p));
    }

    @Test
    void aBrokenLineIsNoFaultOfTheRequest() {
        assertTrue(Web.Failures.databaseAway(new RuntimeException(new java.sql.SQLException("gone", "08S01"))));
        assertTrue(Web.Failures.databaseAway(new org.springframework.transaction.TransactionSystemException("JDBC rollback failed", new java.sql.SQLException("Connection is closed"))));
        assertFalse(Web.Failures.databaseAway(new RuntimeException(new java.sql.SQLException("twice", "23000", 1062))));
        assertFalse(Web.Failures.databaseAway(new IllegalStateException(new java.sql.SQLException())));
    }

    /** The answer to the last step was lost, and the app comes back after more than two weeks. Its first answer is lost as well. */
    @Test
    void anAnswerIsKeptFromTheDayItIsPutAway() {
        Player p = new Player();
        p.edit(h -> {
            h.village.resources.replaceAll((r, n) -> 100_000L);
            Village.Building b = new Village.Building();
            b.id = h.village.nextId++;
            b.type = "barracks";
            b.level = 1;
            b.x = 9;
            b.y = 9;
            b.since = clock.now;
            h.village.buildings.add(b);
        });
        Action train = p.action("train", "soldier", 0, 0, 0, 1);
        assertEquals("OK", p.act(train));
        long trained = trained(p);
        clock.forward(15 * 86_400_000L);
        for (int start = 0; start < 3; start++) {
            p.signIn();
            train.seq = ++p.seq;
            assertEquals("OK", p.act(train));
            battles.tidyAnswers();
            clock.forward(60_000);
            assertEquals(trained, trained(p));
        }
    }

    private long trained(Player p) {
        Village v = p.village();
        return v.stock.getOrDefault("soldier", 0) + v.queues.values().stream().flatMap(q -> q.batches.stream()).mapToInt(b -> b.count).sum();
    }
}
