package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.LocalHostUriTemplateHandler;

/** Towns travel only as far as they have changed, and the regular questions together. That the app makes the right towns out of it is seen in the test of the whole. */
class SlimTest extends OnServer {
    private static final Set<String> TIME_ONLY = Set.of("serverTime", "revision");
    @Autowired Slim slim;
    @Autowired GameData data;

    @AfterEach
    void plain() {
        has = null;
    }

    private static Set<String> names(JsonNode n) {
        Set<String> all = new TreeSet<>();
        n.fieldNames().forEachRemaining(all::add);
        return all;
    }

    private JsonNode ask(Player p, String mark, com.astra.rules.Action... actions) {
        has = mark;
        Reply r = p.post("/v1/actions", Map.of("actions", List.of(actions)));
        has = null;
        ok(r);
        return r.body().get("town");
    }

    @Test
    void onlyWhatHasChanged() {
        Player p = new Player();
        assertFalse(p.town().has("mark"), "an older app gets what it knows");
        JsonNode whole = ask(p, "none");
        assertTrue(whole.has("village") && whole.has("name"));
        String mark = whole.get("mark").asText();

        clock.forward(30_000);
        JsonNode same = ask(p, mark);
        assertEquals(TIME_ONLY, names(same));
        assertEquals(clock.now, same.get("serverTime").asLong());

        JsonNode other = ask(p, mark, p.action("place", "barracks", 0, 21, 15, 1));
        assertEquals(new TreeSet<>(Set.of("serverTime", "revision", "mark", "change", "sum")), names(other));
        assertTrue(other.toString().length() < whole.toString().length() / 4, other.toString());
        assertTrue(other.get("change").get("~").get("village").get("~").get("buildings").has("+"), other.toString());
        assertEquals(Slim.sum(p.village()), other.get("sum").asText());

        // the answer was lost: the device still has the first town
        JsonNode again = ask(p, mark);
        assertEquals(other.get("change"), again.get("change"));

        // what others do comes along, and what is not in the village as well
        p.edit(h -> h.rating += 5);
        assertEquals("{\"~\":{\"rating\":{\"=\":" + p.town().get("rating") + "}}}", ask(p, other.get("mark").asText()).get("change").toString());
    }

    /** Few towns have bought the second place at the Blacksmith. The others do not even say that it is empty. */
    @Test
    void theSecondUpgradeIsNamedOnlyWhileThereIsOne() {
        Player p = new Player();
        p.edit(h -> {
            h.village.buildings.get(0).level = 3;
            house(h.village, "blacksmith", 2);
            h.village.desks.add("blacksmith");
            h.village.resources.put("food", 10_000L);
        });
        JsonNode whole = ask(p, "none");
        assertFalse(whole.get("village").has("secondStudy"), whole.toString());
        assertFalse(db.sql("SELECT CONVERT(UNCOMPRESS(state) USING utf8mb4) FROM village WHERE account_id = ?").param(p.id).query(String.class).single().contains("secondStudy"));

        JsonNode both = ask(p, whole.get("mark").asText(), p.action("study", "soldier", 0, 0, 0, 1), p.action("study", "archer", 0, 0, 0, 1));
        assertEquals("archer", both.get("change").at("/~/village/~/secondStudy/=/unit").asText(), both.toString());
        assertEquals(Slim.sum(p.village()), both.get("sum").asText());
        assertEquals("archer", p.village().secondStudy.unit);

        JsonNode one = ask(p, both.get("mark").asText(), p.action("cancelStudy", "archer", 0, 0, 0, 1));
        assertEquals("[\"secondStudy\"]", one.get("change").at("/~/village/-").toString(), one.toString());
        assertEquals(Slim.sum(p.village()), one.get("sum").asText());
        assertEquals("soldier", p.village().study.unit);
    }

    @Test
    void whoeverIsNotRememberedGetsTheWholeTown() {
        Player p = new Player();
        String mark = ask(p, "none").get("mark").asText();
        slim.forgetAll();
        assertEquals(TIME_ONLY, names(ask(p, mark)), "the same town needs no memory");
        p.edit(h -> h.rating++);
        assertTrue(ask(p, mark).has("village"));

        // only the last two are kept
        String first = ask(p, "none").get("mark").asText();
        for (int i = 0; i < 2; i++) {
            p.edit(h -> h.rating++);
            assertTrue(ask(p, first).has("change"));
        }
        p.edit(h -> h.rating++);
        assertTrue(ask(p, first).has("village"));

        // and nobody gets a change of somebody else's town
        Player q = new Player();
        q.edit(h -> h.rating += 77);
        assertTrue(ask(q, ask(p, "none").get("mark").asText()).has("village"));
    }

    /** Whoever names a town hears nothing that goes without saying. */
    @Test
    void whatGoesWithoutSaying() {
        Player p = new Player();
        String mark = ask(p, "none").get("mark").asText();
        assertEquals(11, mark.length());
        has = mark;
        assertEquals(Set.of("town"), names(p.post("/v1/actions", Map.of()).body()));
        assertEquals(Set.of(), names(p.post("/v1/actions", Map.of("look", Map.of("town", false, "war", true, "news", 0))).body()), "no alliance");
        com.astra.rules.Action fits = p.action("place", "barracks", 0, 21, 15, 1), not = p.action("place", "barracks", 0, 21, 15, 1);
        JsonNode done = p.post("/v1/actions", Map.of("actions", List.of(fits, not))).body();
        assertEquals(Set.of("answers", "town"), names(done));
        assertEquals(1, done.get("answers").size());
        assertEquals(not.id, done.get("answers").get(0).get("id").asText());
        assertEquals(done.get("answers"), p.post("/v1/actions", Map.of("actions", List.of(fits, not))).body().get("answers"));
        has = null;
    }

    @Test
    void theMemoryHasAnEnd() {
        Slim small = new Slim(json, new AstraServer.Settings(8, false, 0, 1, 0, 0, 0, 0, true, 30, true, "", null, null, null, null));
        for (int account = 64; account <= 192; account += 64) { // these share a part of the memory
            small.remember(account, "m", new byte[6_000]);
            small.remembered(64, "m"); // is needed again and again
        }
        assertEquals(6_000, small.remembered(64, "m").length);
        assertNull(small.remembered(128, "m"));
        assertEquals(6_000, small.remembered(192, "m").length);
    }

    @Test
    void everyAnswerWithATown() {
        Player p = new Player();
        p.army();
        String mark = ask(p, "none").get("mark").asText();
        has = mark;
        Reply open = call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret));
        assertEquals(TIME_ONLY, names(open.body().get("town")));
        p.token = open.body().get("token").asText();
        p.seq = 0;
        has = "none";
        JsonNode offer = p.offer(content.missions.get(0).id);
        assertTrue(offer.get("town").has("village") && offer.has("record"));
        has = offer.get("town").get("mark").asText();
        Reply begun = p.post("/v1/battles/" + offer.get("battleId").asLong() + "/start", null);
        assertTrue(begun.body().get("town").has("change"), begun.body().get("town").toString());
        assertTrue(begun.body().has("record"));
        Reply over = p.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, assault(recordOf(begun.body())), null));
        assertTrue(over.body().get("outcome").has("result"));
        assertTrue(over.body().get("town").has("mark"));
        assertFalse(over.body().get("town").has("village"));
    }

    @Test
    void theRegularQuestionsTogether() {
        List<Player> us = alliance(2);
        Player p = us.get(0);
        ok(membership(us.get(1), "say", "count", 1));
        assertFalse(p.post("/v1/actions", Map.of("actions", List.of())).body().get("town").isNull());

        JsonNode news = look(p, false, false, 0);
        assertTrue(news.get("town").isNull() && news.get("war").isNull());
        assertEquals(board(p), news.get("news"));
        long last = news.get("news").get(0).get("id").asLong();
        assertEquals(0, look(p, false, false, last).get("news").size());

        JsonNode all = look(p, true, true, last - 1);
        assertEquals(1, all.get("news").size());
        assertEquals(p.get("/v1/war/sign").body(), all.get("war"));
        assertTrue(all.get("town").has("village"));

        JsonNode none = look(new Player(), false, true, 0);
        assertTrue(none.get("town").isNull() && none.get("war").isNull() && none.get("news").isNull());

        // the town always comes with what was done
        Reply done = p.post("/v1/actions", Map.of("actions", List.of(p.action("move", "", 1, 0, 0, 1)), "look", Map.of("town", false, "war", false, "news", -1)));
        assertTrue(done.body().get("town").has("village"));
    }

    /** With the sign-in comes everything the app would ask for next. */
    @Test
    void theFirstAnswerBringsEverything() {
        Player p = alliance(1).get(0);
        ok(membership(p, "say", "count", 1));
        Map<String, Object> who = Map.of("accountId", p.id, "secret", p.secret, "look", Map.of("war", true, "news", 0));
        has = "none";
        JsonNode open = call("POST", "/v1/sessions", null, who).body();
        p.token = open.get("token").asText();
        assertEquals(Slim.sum(data.json()), open.get("contentSum").asText());
        assertEquals(p.get("/v1/war/sign").body(), open.get("war"));
        assertEquals(board(p), open.get("news"));
        Player alone = new Player();
        JsonNode none = call("POST", "/v1/sessions", null, Map.of("accountId", alone.id, "secret", alone.secret, "look", Map.of("war", true, "news", 0))).body();
        assertFalse(none.has("war") || none.has("news"));
        assertTrue(none.has("town"));
    }

    private JsonNode look(Player p, boolean town, boolean war, long news) {
        Reply r = p.post("/v1/actions", Map.of("actions", List.of(), "look", Map.of("town", town, "war", war, "news", news)));
        ok(r);
        return r.body();
    }
}
