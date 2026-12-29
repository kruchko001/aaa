package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Link Device: one town on several devices. */
class LinkTest extends OnServer {
    private static final long MINUTE = 60_000;

    private static String code(Player p) {
        Reply r = p.post("/v1/link", null);
        ok(r);
        assertEquals(10, r.body().get("code").asText().length());
        return r.body().get("code").asText();
    }

    private static Reply look(Player p, String code) {
        return p.post("/v1/link/look", Map.of("code", code));
    }

    private static Reply use(Player p, String code) {
        return p.post("/v1/link/use", Map.of("code", code));
    }

    /** The device thinks of its new key by itself. */
    private static Reply alone(Player p) {
        String next = Accounts.newSecret();
        Reply r = p.post("/v1/link/alone", Map.of("accountId", p.id, "secret", p.secret, "next", next));
        if (r.status() == 200) {
            p.secret = next;
        }
        return r;
    }

    private int signIn(Player p) {
        return call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).status();
    }

    /** A new device with the town of the other one. */
    private Player linked(Player to) {
        Player p = new Player();
        Reply r = use(p, code(to));
        ok(r);
        p.id = r.body().get("accountId").asLong();
        p.secret = r.body().get("secret").asText();
        assertEquals(to.id, p.id);
        p.signIn();
        return p;
    }

    @Test
    void aSecondDeviceGetsTheTown() {
        Player old = new Player();
        old.edit(h -> h.village.resources.put("crowns", 4321L));
        Player fresh = new Player();
        long left = fresh.id;
        String code = code(old);
        Reply seen = look(fresh, " " + code.substring(0, 5).toLowerCase(java.util.Locale.ROOT) + "-" + code.substring(5) + " ");
        ok(seen);
        assertEquals(old.town().get("name").asText(), seen.body().get("name").asText());
        assertEquals(4321, seen.body().get("crowns").asLong());
        assertEquals(1, seen.body().get("era").asInt());
        ok(old.get("/v1/ranking")); // looking has changed nothing

        Reply key = use(fresh, code);
        ok(key);
        assertEquals(old.id, key.body().get("accountId").asLong());
        assertNotEquals(old.secret, key.body().get("secret").asText(), "every device has a key of its own");
        assertEquals("UNKNOWN_LINK", use(new Player(), code).code(), "used up");
        assertEquals("Town " + left, fresh.town().get("name").asText(), "until it signs in with the new key the device goes on with its own town");

        fresh.id = old.id;
        fresh.secret = key.body().get("secret").asText();
        fresh.signIn();
        assertEquals(4321, fresh.village().amount("crowns"));
        assertEquals("SESSION_ENDED", old.get("/v1/ranking").code(), "one at a time");
        old.signIn();
        assertEquals(4321, old.village().amount("crowns"));
        assertEquals("SESSION_ENDED", fresh.get("/v1/ranking").code());
        assertEquals(2, old.post("/v1/link", null).body().get("devices").asInt());
    }

    @Test
    void aCodeHoldsForSomeMinutesAndOnlyTheLastOneCounts() {
        Player old = new Player();
        Player fresh = new Player();
        String first = code(old);
        String second = code(old);
        assertEquals("UNKNOWN_LINK", look(fresh, first).code());
        clock.forward(10 * MINUTE - 1000);
        ok(look(fresh, second));
        clock.forward(1000);
        assertEquals("UNKNOWN_LINK", look(fresh, second).code());
        assertEquals("UNKNOWN_LINK", use(fresh, second).code());
        assertEquals("UNKNOWN_LINK", use(fresh, "").code());
        assertEquals("UNKNOWN_LINK", fresh.post("/v1/link/use", Map.of()).code());
        assertEquals("SAME_TOWN", use(old, code(old)).code());
        assertEquals(0, db.sql("SELECT COUNT(*) FROM account_key WHERE account_id = ?").param(old.id).query(Integer.class).single());
    }

    @Test
    void ofManyWhoTryACodeOneGetsTheTown() throws Exception {
        String code = code(new Player());
        Player fresh = new Player();
        List<Reply> answers = together(8, () -> use(fresh, code));
        assertEquals(1, answers.stream().filter(r -> r.status() == 200).count());
        assertTrue(answers.stream().allMatch(r -> r.status() == 200 || r.code().equals("UNKNOWN_LINK") || r.code().equals("BUSY")), answers::toString);
    }

    @Test
    void whoeverHasTheTownLongerCanShutOutTheOthers() {
        Player old = new Player();
        Player thief = linked(old);
        assertEquals("LINKED_LATELY", alone(thief).code());
        assertEquals(200, signIn(old), "nothing was taken away");

        old.signIn();
        String open = code(old);
        Reply r = alone(old);
        ok(r);
        assertEquals(1, r.body().get("devices").asInt());
        assertEquals("UNKNOWN_LINK", look(new Player(), open).code(), "a code that was still open is void");
        assertEquals(401, signIn(thief));
        assertEquals(200, signIn(old));
    }

    @Test
    void afterAMoveTheNewDeviceCanKeepTheTownForItself() {
        Player lost = new Player();
        Player fresh = linked(lost);
        clock.forward(Links.NEW_MS);
        fresh.signIn();
        assertEquals("UNKNOWN_ACCOUNT", fresh.post("/v1/link/alone", Map.of("accountId", fresh.id, "secret", "guessed", "next", Accounts.newSecret())).code());
        ok(alone(fresh));
        assertEquals(401, signIn(lost), "the key of the lost device opens nothing any more");
        fresh.signIn();
        ok(alone(fresh)); // now it is the first one
        assertEquals(200, signIn(fresh));
    }

    /** The backup of a phone takes the town along to the next one, with the same key. Whoever keeps the town for one device gets a new key, and the copies open nothing. */
    @Test
    void aCopyOfTheKeyIsShutOutAsWell() {
        Player mine = new Player();
        Player copy = new Player();
        copy.id = mine.id;
        copy.secret = mine.secret;
        copy.signIn();
        assertEquals("SESSION_ENDED", mine.get("/v1/ranking").code());
        mine.signIn();
        ok(alone(mine));
        assertEquals(401, signIn(copy));
        ok(mine.get("/v1/ranking")); // it can go on at once
        assertEquals(200, signIn(mine));
    }

    /** The answer may get lost. The same request once more finds its own key. */
    @Test
    void aRepeatChangesNothing() {
        Player mine = new Player();
        String next = Accounts.newSecret();
        Map<String, Object> me = Map.of("accountId", mine.id, "secret", mine.secret, "next", next);
        ok(mine.post("/v1/link/alone", me));
        ok(mine.post("/v1/link/alone", me));
        assertEquals("BAD_REQUEST", mine.post("/v1/link/alone", Map.of("accountId", mine.id, "secret", next, "next", "short")).code());
        assertEquals("BAD_REQUEST", mine.post("/v1/link/alone", Map.of("accountId", mine.id, "secret", next)).code());
        assertEquals(401, signIn(mine));
        mine.secret = next;
        assertEquals(200, signIn(mine));
    }

    /** The way for somebody who has lost the only device, as the README tells it. */
    @Test
    void aCodeCanBeMadeByHand() {
        Player lost = new Player();
        Player fresh = new Player();
        db.sql("""
                INSERT INTO link_code (account_id, code_hash, until_at) VALUES (?, UNHEX(SHA2('K7WQ3MXD9B', 256)), ?)
                  AS new ON DUPLICATE KEY UPDATE code_hash = new.code_hash, until_at = new.until_at""").params(lost.id, clock.now + 24 * 60 * MINUTE).update();
        clock.forward(23 * 60 * MINUTE);
        fresh.signIn();
        Reply r = use(fresh, "K7WQ3-MXD9B");
        ok(r);
        fresh.id = lost.id;
        fresh.secret = r.body().get("secret").asText();
        fresh.signIn();
        assertEquals("LINKED_LATELY", alone(fresh).code());
        db.sql("UPDATE account_key SET created_at = 0 WHERE account_id = ?").param(lost.id).update();
        ok(alone(fresh));
        assertEquals(401, signIn(lost));
    }

    @Test
    void thereIsAnEndToTheDevices() {
        Player old = new Player();
        for (int i = 0; i < 5; i++) {
            linked(old);
            old.signIn();
        }
        assertEquals("TOO_MANY_DEVICES", old.post("/v1/link", null).code());
        ok(alone(old));
        code(old);
    }
}
