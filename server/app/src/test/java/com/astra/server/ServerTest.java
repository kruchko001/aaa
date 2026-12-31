package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Action;
import com.astra.rules.Growth;
import com.astra.rules.Haste;
import com.astra.rules.Village;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerTest extends OnServer {
    /** Every battle is over by then, even one of the first age, which has no clock. */
    private static final long LONG_AGO = 1_500_000;

    // ------------------------------------------------------------------ gates and sessions

    @Test
    void gatesComeBeforeRules() {
        Player p = new Player();
        for (String old : List.of("10", "x", "")) {
            assertEquals("UPDATE_REQUIRED", call("POST", "/v1/accounts", null, null, old).code());
            assertEquals("UPDATE_REQUIRED", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret), old).code());
            assertEquals("UPDATE_REQUIRED", call("GET", "/v1/content/" + content.version, null, null, old).code());
        }
        p.speaks(10, content.version); // the server was renewed while the app was running; before it wrote that down, it was 0
        assertEquals("UPDATE_REQUIRED", p.post("/v1/actions", Map.of()).code());
        p.speaks(Integer.parseInt(PROTOCOL), "old");
        assertEquals("CONTENT_STALE", p.post("/v1/actions", Map.of()).code());
        assertEquals("CONTENT_STALE", p.get("/v1/battles").code());
        ok(p.post("/v1/report", Map.of("kind", "stopped", "battle", 0, "text", "")));
        p.signIn();
        ok(p.post("/v1/actions", Map.of()));
        assertEquals("SESSION_ENDED", call("GET", "/v1/battles", null, null).code());
        assertEquals(401, call("GET", "/v1/battles", "guess", null).status());
        assertEquals("UNKNOWN_ACCOUNT", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", "guess")).code());
        assertEquals("UNKNOWN_ACCOUNT", call("POST", "/v1/sessions", null, Map.of("accountId", p.id)).code());
        assertEquals(400, p.post("/v1/actions", "{not json").status());
        assertTrue(p.post("/v1/actions", Map.of()).body().get("town").has("village"), "nothing said is the most frequent question");
        assertTrue(p.post("/v1/actions", Map.of("look", Map.of("news", 0))).body().get("town").has("village"));
        assertEquals(content.version, call("GET", "/v1/content/" + content.version, null, null).body().get("version").asText());
        assertEquals(404, call("GET", "/v1/content/other", null, null).status());
    }

    /** What a device needs to show names in the player's language: which versions there are comes with the session, the words need none. */
    @Test
    void namesInOtherLanguages() {
        Player p = new Player();
        JsonNode versions = call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).body().get("words");
        assertFalse(versions.isEmpty());
        versions.fields().forEachRemaining(v -> {
            JsonNode words = call("GET", "/v1/words/" + v.getKey() + "/" + v.getValue().asText(), null, null).body();
            assertFalse(words.get("Town Center").asText().isEmpty(), v.getKey());
            assertEquals(404, call("GET", "/v1/words/" + v.getKey() + "/old", null, null).status());
        });
        assertEquals(404, call("GET", "/v1/words/en/1", null, null).status());
    }

    /** C14, two devices: the newer sign-in wins, the older one is refused with a clear code and changes nothing. */
    @Test
    void oneActiveSession() {
        Player p = new Player();
        Action unsent = p.action("place", "barracks", 0, 21, 15, 1);
        String older = p.token;
        p.signIn();
        Reply r = call("POST", "/v1/actions", older, Map.of("actions", List.of(unsent)));
        assertEquals("SESSION_ENDED", r.code());
        assertEquals(content.start.buildings.size(), p.town().get("village").get("buildings").size());
    }

    // ------------------------------------------------------------------ saving

    /** C14, repeats: any record may arrive any number of times and counts once. */
    @Test
    void repeatsChangeNothing() {
        Player p = new Player();
        Action first = p.action("place", "barracks", 0, 21, 15, 1);
        Action second = p.action("place", "house", 0, 21, 34, 1);
        assertEquals("OK", p.act(first, second));
        JsonNode before = p.town();
        assertEquals("OK", p.act(first));
        assertEquals("OK", p.act(first, second));
        assertEquals(before.get("village"), p.town().get("village"));
        // after a restart the same unsent records come again under a new session with new numbers
        p.signIn();
        first.seq = ++p.seq;
        second.seq = ++p.seq;
        assertEquals("OK", p.act(first, second));
        assertEquals(before.get("village"), p.town().get("village"));
        assertEquals("BAD_REQUEST", p.act(p.action("nonsense", "", 0, 0, 0, 1)));
        for (String path : List.of("/v1/alliances?medals=99999999999", "/v1/towns/nobody", "/v1/war/99999999999")) {
            assertEquals("BAD_REQUEST", p.get(path).code(), path); // no fault of the server
        }
    }

    /** An army of several kinds may be the very first to come. Until then a device has only what the scouts have told, and that must hold everybody it can call. */
    @Test
    void everyArmyCanBeginABattle() {
        Player p = new Player();
        for (com.astra.content.Content.TacticDef t : content.tactics) {
            if (!t.kind.equals("troops")) {
                continue;
            }
            p.edit(h -> {
                h.village.stock.clear();
                h.village.stock.put("soldier", 1);
                h.village.stock.put(t.id, 1);
            });
            BattleRecord seen = json.convertValue(p.offer("fertile-crescent").get("record"), BattleRecord.class);
            assertEquals(1, seen.tactics.size(), t.id);
            assertTrue(new com.astra.sim.Battle(seen).give(new Order(0, Order.INVOKE, 0, 1000, 12_000)), t.id);
        }
    }

    /** The player goes on with a new building long before the server hears of it, and meanwhile an animal has come and has been given that number. */
    @Test
    void theNumberOfTheDeviceCounts() {
        Player p = new Player();
        int number = p.village().nextId;
        p.edit(h -> {
            Village.Thing animal = new Village.Thing();
            animal.id = h.village.nextId++;
            animal.kind = "deer";
            animal.x = 30;
            animal.y = 30;
            animal.left = 1;
            h.village.things.add(animal);
        });
        Action built = p.action("place", "barracks", 0, 21, 15, 1);
        built.made = number;
        assertEquals("OK", p.act(built, p.action("move", "", number, 22, 15, 1), p.action("work", "", 0, number + 1, 0, 1)));
        Village v = p.village();
        assertEquals("barracks", v.at(number).type);
        assertEquals(22, v.at(number).x);
        assertEquals("deer", v.lying(number + 1).kind);
        assertEquals(number + 2, v.nextId);
    }

    /** Another phone has built meanwhile: then what this one has made gets another number, and the answer says which. Whatever goes on with it means it all the same, also if that answer got lost. */
    @Test
    void theServerSaysWhichNumberItHasGiven() {
        Player p = new Player();
        int number = p.village().nextId;
        assertEquals("OK", p.act(p.action("place", "house", 0, 21, 34, 1)));
        Action built = p.action("place", "barracks", 0, 21, 15, 1);
        built.made = number;
        Action moved = p.action("move", "", -number, 22, 15, 1);
        JsonNode answers = p.post("/v1/actions", Map.of("actions", List.of(built, moved))).body().get("answers");
        assertEquals(json.valueToTree(List.of(Map.of("id", built.id, "code", "OK", "made", number + 1), Map.of("id", moved.id, "code", "OK"))), answers);
        assertEquals(List.of("house", "barracks", 22), List.of(p.village().at(number).type, p.village().at(number + 1).type, p.village().at(number + 1).x));

        Action again = p.action("move", "", -number, 23, 15, 1); // the phone has not heard of it: everything once more, and one more step
        answers = p.post("/v1/actions", Map.of("actions", List.of(built, moved, again))).body().get("answers");
        assertEquals(number + 1, answers.get(0).get("made").asInt());
        assertEquals(23, p.village().at(number + 1).x);

        Action refused = p.action("place", "farm", 0, 21, 34, 1); // the house stands there
        refused.made = number;
        assertEquals("NOTHING_THERE", p.act(refused, p.action("move", "", -number, 24, 34, 1)));
        assertEquals(21, p.village().at(number).x);
        assertEquals("NOTHING_THERE", p.act(refused, p.action("cancel", "", -number, 0, 0, 1)), "nor later");
        assertEquals(2, p.village().buildings.stream().filter(b -> b.id >= number).count());
    }

    /** What an app calls a step or a request is plain text. Anything else is no fault of the server. */
    @Test
    void namesArePlain() {
        Player p = new Player();
        for (String name : List.of("", "é", "two words", "\n", "\ud83d\ude80", "x".repeat(65))) {
            Action a = p.action("collect", "", 1, 0, 0, 1);
            a.id = name;
            assertEquals("BAD_REQUEST", p.post("/v1/actions", Map.of("actions", List.of(a))).code(), name);
            assertEquals("BAD_REQUEST", p.post("/v1/battles", Map.of("requestId", name, "mission", "")).code(), name);
        }
    }

    @Test
    void gapInSequenceIsRefusedAsAWhole() {
        Player p = new Player();
        Action lost = p.action("place", "barracks", 0, 21, 15, 1);
        Action next = p.action("place", "house", 0, 21, 34, 1);
        assertEquals("SEQUENCE_GAP", p.post("/v1/actions", Map.of("actions", List.of(next))).code());
        assertEquals("OK", p.act(lost, next));
    }

    @Test
    void sameBatchAtTheSameTimeCountsOnce() throws Exception {
        Player p = new Player();
        Action a = p.action("place", "barracks", 0, 21, 15, 1);
        List<Reply> replies = together(8, () -> p.post("/v1/actions", Map.of("actions", List.of(a))));
        for (Reply r : replies) {
            assertTrue(r.status() == 200 || r.status() == 503, r.body().toString());
        }
        assertEquals(content.start.buildings.size() + 1, p.town().get("village").get("buildings").size());
        assertEquals(content.start.resources.get("food") - content.building("barracks").at(1).cost.get("food"), p.town().get("village").get("resources").get("food").asLong());
    }

    /** Whoever is out on the land is called back, or comes home for Crowns, and the tree becomes ripe. All of it may arrive twice, and is paid for once. */
    @Test
    void homeFromTheLandForCrowns() {
        Player p = new Player();
        p.edit(h -> h.village.resources.put("food", 0L));
        int tree = p.village().buildings.stream().filter(b -> b.type.equals("fruittree")).findFirst().orElseThrow().id;
        long crowns = p.village().amount("crowns");
        long price = 1 + rules.haste.crownsForAll(content.thing("fruittree").rest.get(0) * 1000L);
        Action[] all = {p.action("work", "", tree, 0, 0, 1), p.action("cancelWork", "", tree, 0, 0, 1), p.action("work", "", tree, 0, 0, 1),
            p.action("finish", Haste.ERRAND, tree, 0, 0, 1), p.action("finish", Haste.RIPENING, tree, 0, 0, 1), p.action("work", "", tree, 0, 0, 1)};
        for (int i = 0; i < 2; i++) {
            assertEquals("OK", p.act(all));
            Village v = p.village();
            assertEquals(List.of(crowns - price, 1L), List.of(v.amount("crowns"), v.stats.get("gathered")));
            assertTrue(v.amount("food") > 0);
            assertNotNull(v.at(tree).errand, "and somebody has gone there again");
        }
        clock.forward(20_000);
        assertEquals("NOTHING_THERE", p.act(p.action("finish", Haste.ERRAND, tree, 0, 0, 1)), "they are home already");
        assertEquals(List.of(crowns - price, 2L), List.of(p.village().amount("crowns"), p.village().stats.get("gathered")));
    }

    /** A ship comes home for Crowns and is unloaded in the same breath. What a General has found on the way is drawn by the server, and only once: the steps may arrive twice. */
    @Test
    void homeFromTheSeaForCrowns() {
        Player p = new Player();
        p.edit(h -> {
            h.village.buildings.get(0).level = 7;
            house(h.village, "dock", content.expeditions.generalAt);
            house(h.village, "stronghold", 3); // some ports send an army along
            h.village.generals.put("alexander", new Village.General());
            h.village.generals.get("alexander").level = 3;
            h.village.resources.put("crowns", 5_000L);
        });
        assertEquals("OK", p.act(p.action("sail", "alexander", 0, 0, 0, 1)));
        long price = rules.haste.crownsForAll(p.village().voyages.get(0).endsAt - clock.now);
        assertEquals("NOT_DONE", p.act(p.action("unload", "", 0, 0, 0, 1)));
        Action[] all = {p.action("finish", Haste.VOYAGE, 0, 0, 0, 1), p.action("unload", "", 0, 0, 0, 1)};
        Village before = null;
        for (int i = 0; i < 2; i++) {
            assertEquals("OK", p.act(all));
            Village v = p.village();
            assertEquals(5_000 - price + v.cargo.getOrDefault("crowns", 0L), v.amount("crowns"));
            assertEquals(1, v.stats.get("sailed"));
            assertEquals(List.of(0L, 0L), List.of(v.voyages.get(0).endsAt, v.generals.get("alexander").restUntil));
            before = before == null ? v : before;
            assertEquals(before.digest(), v.digest());
        }
    }

    /** The same town as it was written before it had the names of the research. There were no Crowns. */
    static String withOldNames(ObjectNode town) {
        ((ObjectNode) town.get("resources")).remove("crowns");
        String text = town.toString();
        String[] pairs = {"towncenter", "starhearth", "farm", "grove", "caravan", "quarry", "food", "harvest", "gold", "alloy"};
        for (int i = 0; i < pairs.length; i += 2) {
            text = text.replace('"' + pairs[i] + '"', '"' + pairs[i + 1] + '"');
        }
        return text;
    }

    /** Towns stored before there were nations open as towns without one, and keep everything else. */
    @Test
    void anOlderTownIsBroughtUpToDate() {
        Player p = new Player();
        ObjectNode now = p.town().get("village").deepCopy();
        ObjectNode old = now.deepCopy();
        old.put("schema", 1).remove(List.of("nation", "land", "clearing", "guests", "warLoot"));
        old.get("buildings").forEach(b -> ((ObjectNode) b)
                .put("x", b.get("x").asInt() - 7).put("y", b.get("y").asInt() - 7)); // the old map was 40 wide
        smaller(old);
        old.putObject("unitLevels").put("ramhorn", 5).put("warden", 2);
        db.sql("UPDATE village SET schema_no = 1, revision = revision + 1, state = COMPRESS(?) WHERE account_id = ?").params(withOldNames(old), p.id).update();
        JsonNode opened = p.town().get("village");
        assertEquals(now.get("buildings"), opened.get("buildings"));
        assertEquals(now.get("resources"), opened.get("resources"));
        assertEquals(36, opened.get("land").size(), "all that could be built on before is still theirs");
        assertEquals(1, opened.get("unitLevels").get("batteringram").asInt(), "they begin four ages later than they did");
        assertEquals(2, opened.get("unitLevels").get("soldier").asInt());
        assertEquals("OK", p.act(p.action("place", "barracks", 0, 21, 15, 1)));
        assertEquals(Village.SCHEMA, db.sql("SELECT schema_no FROM village WHERE account_id = ?").param(p.id).query(Integer.class).single());
        assertEquals("", db.sql("SELECT nation FROM village WHERE account_id = ?").param(p.id).query(String.class).single());
    }

    /** The nation counts from the choice to the battle: on both sides, and the army still comes from the common stock. */
    @Test
    void nationsReachTheBattle() {
        Player[] r2 = rivals(77_000);
        Player me = r2[0];
        Player other = r2[1];
        me.edit(h -> h.village.buildings.get(0).level = content.rules.nationEra - 1);
        assertEquals("ERA_REQUIRED", me.act(me.action("nation", "rome", 0, 0, 0, 1)));
        for (Player p : r2) {
            p.edit(h -> h.village.buildings.get(0).level = content.rules.nationEra);
        }
        assertEquals("OK", me.act(me.action("nation", "rome", 0, 0, 0, 1)));
        assertEquals("rome", me.town().get("village").get("nation").asText());
        other.edit(h -> {
            h.village.nation = "korea";
            h.village.resources.put("gold", 2_000L);
        });
        JsonNode offer = me.offer("");
        BattleRecord r = recordOf(offer);
        assertEquals("raid", offer.get("kind").asText());
        assertEquals("rome", r.attackerNation);
        assertEquals("korea", r.defenderNation);
        assertEquals("soldier", r.unitStats.get(0).type);
        assertEquals(content.nation("rome").special.levels.get(5).hp, r.unitStats.get(0).hp);
        assertEquals(400, r.structures.stream().mapToLong(s -> s.loot[1]).sum(), "a fifth of 2000");
        assertEquals(200, me.post("/v1/battles/" + offer.get("battleId").asLong() + "/start", null).status());
        assertNull(me.town().get("village").get("stock").get("soldier"));
        me.edit(h -> h.placed = true);
        other.edit(h -> h.placed = true);
        JsonNode first = me.get("/v1/ranking").body().get("best").get(0);
        assertEquals(77_000, first.get("rating").asInt());
        assertTrue(List.of("rome", "korea").contains(first.get("nation").asText()));
    }

    @Test
    void serverClockDecides() {
        Player p = new Player();
        p.act(p.action("place", "barracks", 0, 21, 15, 1));
        assertEquals("OK", p.act(p.action("train", "soldier", 0, 0, 0, 2)), "the first Barracks stands at once");
        assertEquals(0, p.town().get("village").get("stock").path("soldier").asInt());
        clock.forward(2 * content.unit("soldier").trainSeconds * 1_000L);
        assertEquals(2, p.town().get("village").get("stock").get("soldier").asInt());
    }

    // ------------------------------------------------------------------ battles

    @Test
    void missionFromOfferToReward() {
        Player p = new Player();
        assertEquals("ARMY_EMPTY", p.post("/v1/battles", Map.of("requestId", "r1", "mission", "fertile-crescent")).code());
        p.army();
        p.edit(h -> h.village.resources.put("gold", 0L)); // full stores take nothing
        assertEquals("MISSION_LOCKED", p.post("/v1/battles", Map.of("requestId", "r2", "mission", "assyria")).code());
        JsonNode offer = p.offer("fertile-crescent");
        assertEquals(14, p.town().get("village").get("stock").get("soldier").asInt(), "an offer costs nothing");
        long id = offer.get("battleId").asLong();
        BattleRecord record = start(p, offer);
        assertEquals(id, p.town().get("openBattle").asLong());
        assertFalse(p.town().get("village").get("stock").has("soldier"), "the army has left");
        clock.forward(150_000);
        List<Order> orders = assault(record);
        String hash = Battle.run(record, orders).hash;
        Reply settled = p.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, orders, hash));
        assertEquals(200, settled.status(), settled.body().toString());
        JsonNode outcome = settled.body().get("outcome");
        assertEquals(content.rules.mostStars(), outcome.get("result").get("stars").asInt());
        assertEquals(hash, outcome.get("result").get("hash").asText());
        assertEquals(content.mission("fertile-crescent").loot.get("gold"), outcome.get("banked").get("gold").asLong());
        assertEquals(0, outcome.get("firstClear").size(), "only the last stop of a map brings something more");
        Reply again = p.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, orders, hash));
        assertEquals(outcome, again.body().get("outcome"));
        assertEquals(settled.body().get("town").get("village"), again.body().get("town").get("village"), "settled once");
        assertEquals(true, db.sql("SELECT client_agreed FROM battle WHERE id = ?").param(id).query(Boolean.class).single());
        // what has been carried off is gone
        p.army();
        assertEquals(0, recordOf(p.offer("fertile-crescent")).structures.stream().mapToLong(s -> s.loot[0]).sum());
        assertEquals(200, p.post("/v1/battles", Map.of("requestId", "r3", "mission", "assyria")).status());
    }

    /** The towns of the later maps belong to nations: that is what they look like. */
    @Test
    void aTownOfTheCampaignIsThatOfItsNation() {
        Player p = new Player();
        p.army();
        p.edit(h -> content.mission("paris").requires.forEach(before -> h.village.missionStars.put(before, 1)));
        assertEquals("france", recordOf(p.offer("paris")).defenderNation);
        assertEquals("", recordOf(p.offer("fertile-crescent")).defenderNation);
    }

    /** C15: a forged result is worth nothing, the server's own run counts. */
    @Test
    void forgedResultIsIgnored() {
        Player p = new Player();
        p.army();
        long id = p.offer("fertile-crescent").get("battleId").asLong();
        BattleRecord record = json.convertValue(p.post("/v1/battles/" + id + "/start", null).body().get("record"), BattleRecord.class);
        List<Order> orders = List.of(new Order(1, Order.DEPLOY, 0, 500, 500), new Order(50, Order.RETREAT, 0, 0, 0)); // there is no clock in the first age
        int own = Battle.run(record, orders).stars;
        assertTrue(own < content.rules.mostStars());
        clock.forward(LONG_AGO);
        JsonNode r = p.post("/v1/battles/" + id + "/finish", Map.of("from", 0, "orders", orders, "hash", "0123456789abcdef",
                "stars", 5, "result", Map.of("stars", 5))).body();
        assertEquals(own, r.get("outcome").get("result").get("stars").asInt());
        assertEquals(false, db.sql("SELECT client_agreed FROM battle WHERE id = ?").param(id).query(Boolean.class).single());
    }

    @Test
    void ordersAreCheckedAndMayRepeat() {
        Player p = new Player();
        p.army();
        long id = p.offer("fertile-crescent").get("battleId").asLong();
        String path = "/v1/battles/" + id + "/orders";
        assertEquals("BATTLE_OVER", p.post(path, new Api.OrderBatch(0, List.of(), null)).code(), "not started yet");
        p.post("/v1/battles/" + id + "/start", null);
        Order one = new Order(1, Order.DEPLOY, 0, 500, 500);
        Order two = new Order(9, Order.DEPLOY, 0, 500, 500);
        assertEquals("TOO_FAST", p.post(path, new Api.OrderBatch(0, List.of(new Order(900, Order.DEPLOY, 0, 500, 500)), null)).code());
        assertEquals("ORDER_GAP", p.post(path, new Api.OrderBatch(1, List.of(two), null)).code());
        assertEquals(1, p.post(path, new Api.OrderBatch(0, List.of(one), null)).body().get("total").asInt());
        assertEquals(2, p.post(path, new Api.OrderBatch(0, List.of(one, two), null)).body().get("total").asInt());
        assertEquals(2, p.post(path, new Api.OrderBatch(0, List.of(one), null)).body().get("total").asInt());
        assertEquals("BAD_REQUEST", p.post(path, new Api.OrderBatch(2, List.of(one), null)).code(), "back in time");
        // the short form: steps since the one before, kind, slot, x, y
        assertEquals(4, p.post(path, Map.of("from", 1, "brief", List.of(9, 0, 0, 500, 500, 3, 3, 0, 9000, 9100, 0, 2, 0, 0, 0))).body().get("total").asInt());
        assertEquals("[{'tick':1,'kind':'deploy','slot':0,'x':500,'y':500},{'tick':9,'kind':'deploy','slot':0,'x':500,'y':500},{'tick':12,'kind':'rally','slot':0,'x':9000,'y':9100},{'tick':12,'kind':'retreat','slot':0,'x':0,'y':0}]"
                .replace('\'', '"'), db.sql("SELECT orders FROM battle WHERE id = ?").param(id).query(String.class).single().replace(" ", ""));
        for (List<Integer> wrong : List.of(List.of(1, 0, 0, 500), List.of(1, 6, 0, 500, 500), List.of(1, -1, 0, 500, 500), List.of(-3, 0, 0, 500, 500))) {
            assertEquals("BAD_REQUEST", p.post(path, Map.of("from", 4, "brief", wrong)).code(), wrong.toString());
        }
        assertEquals("BAD_REQUEST", p.post(path, Map.of("from", 4)).code());
        Player stranger = new Player();
        assertEquals(404, stranger.post(path, new Api.OrderBatch(0, List.of(one), null)).status());
        assertEquals(404, stranger.post("/v1/battles/" + id + "/finish", null).status());
    }

    /** A search was stuck on the line, its repeat was answered, and the player has looked further. When the first copy arrives after all, it costs nothing and takes no opponent away. */
    @Test
    void aSearchThatArrivesLateFindsNothing() {
        Player p = new Player();
        p.army();
        p.raider();
        Reply first = p.post("/v1/battles", Map.of("requestId", "a"));
        ok(first);
        assertEquals(first.body().get("battleId"), p.post("/v1/battles", Map.of("requestId", "a")).body().get("battleId"), "it is still on the screen");
        JsonNode next = p.post("/v1/battles", Map.of("requestId", "b", "after", first.body().get("battleId").asLong())).body();
        long gold = p.village().amount("gold");
        assertEquals("OFFER_LAPSED", p.post("/v1/battles", Map.of("requestId", "a")).code());
        assertEquals(gold, p.village().amount("gold"));
        ok(p.post("/v1/battles/" + next.get("battleId").asLong() + "/start", null));
    }

    /** The answer to a search came when the time to look around was over. The fee is good for another opponent, but not for one after the other. */
    @Test
    void anOpponentNobodySawIsReplacedOnce() {
        Player p = new Player();
        p.army();
        p.raider();
        long fee = content.rules.searchCost.get(2);
        long gold = p.village().amount("gold");
        long first = p.offer("").get("battleId").asLong();
        java.util.function.LongFunction<Reply> instead = unseen -> p.post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString(), "unseen", unseen));
        long second = instead.apply(first).body().get("battleId").asLong();
        assertEquals(gold - 2 * fee, p.village().amount("gold"), "there was time enough");
        clock.forward(31_000);
        JsonNode third = instead.apply(second).body();
        assertEquals(gold - 2 * fee, p.village().amount("gold"));
        assertEquals(clock.now + 30_000, third.get("expiresAt").asLong());
        clock.forward(31_000);
        ok(instead.apply(third.get("battleId").asLong()));
        assertEquals(gold - 3 * fee, p.village().amount("gold"));
        long mission = p.offer("fertile-crescent").get("battleId").asLong();
        clock.forward(3_700_000);
        ok(instead.apply(mission));
        assertEquals(gold - 4 * fee, p.village().amount("gold"), "that one had cost nothing");
    }

    /** The answer to a search was lost, and before the next try the player has looked at a mission. The repeat brings the same opponent for the same fee; the next search costs one again. */
    @Test
    void aSearchIsPaidOnceWithAMissionInBetween() {
        Player p = new Player();
        p.army();
        p.raider();
        long fee = content.rules.searchCost.get(2);
        long gold = p.village().amount("gold");
        long found = p.post("/v1/battles", Map.of("requestId", "a")).body().get("battleId").asLong();
        long mission = p.offer("fertile-crescent").get("battleId").asLong();
        Reply again = p.post("/v1/battles", Map.of("requestId", "a"));
        ok(again);
        assertEquals(found, again.body().get("battleId").asLong());
        assertEquals(gold - fee, p.village().amount("gold"));
        clock.forward(31_000);
        Reply instead = p.post("/v1/battles", Map.of("requestId", "b", "unseen", found));
        ok(instead);
        assertEquals(gold - fee, p.village().amount("gold"), "nobody has seen it in time");
        assertEquals("NOTHING_THERE", p.post("/v1/battles/" + mission + "/start", null).code(), "a search leaves everything else");
        long next = p.offer("fertile-crescent").get("battleId").asLong();
        ok(p.post("/v1/battles/" + instead.body().get("battleId").asLong() + "/start", null));
        assertEquals("BATTLE_RUNNING", p.post("/v1/battles/" + next + "/start", null).code(), "one at a time");
        assertEquals(gold - fee, p.village().amount("gold"));
    }

    /** An app with an offer on the screen hears only what is different in the next one, and at the start only what scouts could not see. */
    @Test
    void aBattleIsToldInParts() throws Exception {
        Player p = new Player();
        p.army();
        p.raider();
        JsonNode first = p.post("/v1/battles", Map.of("requestId", "a")).body();
        JsonNode next = p.post("/v1/battles", Map.of("requestId", "b", "after", first.get("battleId").asLong())).body();
        assertFalse(next.has("record"));
        JsonNode parts = next.get("change").path("~"); // nothing at all, if the lot has fallen on the same town again
        assertFalse(parts.has("army") || parts.has("gridSize"), parts.toString());
        JsonNode whole = p.post("/v1/battles", Map.of("requestId", "b", "after", first.get("battleId").asLong())).body();
        assertEquals(next.get("battleId"), whole.get("battleId"));
        assertFalse(whole.has("change"), "the first offer is gone, so a repeat brings everything");
        ObjectNode made = first.get("record").deepCopy();
        parts.fields().forEachRemaining(part -> made.set(part.getKey(), part.getValue().get("=")));
        assertEquals(whole.get("record"), made);

        String start = "/v1/battles/" + next.get("battleId").asLong() + "/start";
        JsonNode change = p.post(start, Map.of("change", true)).body();
        assertFalse(change.has("record"));
        JsonNode all = p.post(start, null).body().get("record");
        assertEquals(json.readTree(Change.between(made, all).toString()), change.get("change"));
        assertTrue(change.get("change").toString().length() < all.toString().length() / 2);
        assertEquals(all.get("seed"), change.get("change").get("~").get("seed").get("="));
    }

    /** The last orders come with the end, in the short form as well, and they count. */
    @Test
    void theLastOrdersCount() {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        String battle = "/v1/battles/" + offer.get("battleId").asLong();
        List<Order> orders = assault(start(p, offer));
        int half = orders.size() / 2;
        List<Integer> brief = new java.util.ArrayList<>();
        int tick = 0;
        for (Order o : orders.subList(half, orders.size())) {
            brief.addAll(List.of(o.tick - tick, 0, o.slot, o.x, o.y));
            tick = o.tick;
        }
        clock.forward(200_000); // the battle is over by now, and the server still waits for its end
        ok(p.post(battle + "/orders", new Api.OrderBatch(0, orders.subList(0, half), null)));
        assertEquals("BAD_REQUEST", p.post(battle + "/finish", Map.of("from", half, "brief", List.of(1, 2, 3))).code());
        JsonNode outcome = p.post(battle + "/finish", Map.of("from", half, "brief", brief)).body().get("outcome");
        JsonNode replay = p.get(battle + "/replay").body();
        assertEquals(orders.size(), replay.get("orders").size());
        assertEquals(com.astra.sim.Battle.run(recordOf(replay), orders).hash, outcome.get("result").get("hash").asText());
    }

    /** What an open window asks for again and again is not sent again and again. */
    @Test
    void whatIsStillTheSameIsNotSent() {
        Player p = new Player();
        org.springframework.http.HttpHeaders h = new org.springframework.http.HttpHeaders();
        h.setBearerAuth(p.token);
        java.util.function.Supplier<org.springframework.http.ResponseEntity<byte[]>> ask = () -> http.exchange("/v1/ranking", org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(null, h), byte[].class);
        byte[] text = ask.get().getBody();
        h.set(Lean.HEADER, "something");
        assertEquals(200, ask.get().getStatusCode().value());
        assertEquals(text.length, ask.get().getHeaders().getContentLength());
        h.set(Lean.HEADER, Slim.sum(text));
        assertEquals(304, ask.get().getStatusCode().value());
        assertNull(ask.get().getBody());
        p.edit(v -> v.rating += 3);
        p.edit(v -> v.placed = true);
        assertEquals(200, ask.get().getStatusCode().value());
        h.setBearerAuth("guess");
        assertEquals(401, ask.get().getStatusCode().value());
    }

    /** C15 D15.3: nobody came back, so the battle is settled once from the orders that arrived. */
    @Test
    void abandonedBattleIsSettledOnce() {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        long id = offer.get("battleId").asLong();
        BattleRecord record = start(p, offer);
        clock.forward(20_000);
        List<Order> sent = assault(record);
        p.post("/v1/battles/" + id + "/orders", new Api.OrderBatch(0, sent, null));
        while (battles.settleOneAbandoned()) { } // others from other tests may be due, ours is not
        assertEquals(id, p.town().get("openBattle").asLong());
        java.util.function.Supplier<Reply> runs = () -> p.post("/v1/battles/" + id + "/orders", new Api.OrderBatch(sent.size(), List.of(), null)); // what an app asks that was put aside
        assertEquals(sent.size(), runs.get().body().get("total").asInt());
        clock.forward(LONG_AGO);
        assertEquals("BATTLE_OVER", runs.get().code(), "even if it has not been counted yet");
        assertTrue(battles.settleOneAbandoned());
        while (battles.settleOneAbandoned()) { }
        JsonNode town = p.town();
        assertEquals(0, town.get("openBattle").asLong());
        assertEquals(content.rules.mostStars(), town.get("village").get("missionStars").get("fertile-crescent").asInt());
        JsonNode late = p.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, List.of(), null)).body();
        assertEquals(Battle.run(record, sent).hash, late.get("outcome").get("result").get("hash").asText());
        assertEquals(town.get("village").get("resources"), late.get("town").get("village").get("resources"));
    }

    /** The app was closed during a battle and is open again: it asks for the outcome and knows no orders. */
    @Test
    void whoComesBackSettlesTheBattle() {
        Player p = new Player();
        p.army();
        JsonNode offer = p.offer("fertile-crescent");
        long id = offer.get("battleId").asLong();
        BattleRecord record = start(p, offer);
        clock.forward(20_000);
        List<Order> sent = assault(record);
        p.post("/v1/battles/" + id + "/orders", new Api.OrderBatch(0, sent, null));
        assertEquals(id, p.town().get("openBattle").asLong());
        JsonNode done = p.post("/v1/battles/" + id + "/finish", Map.of()).body();
        assertEquals(Battle.run(record, sent).hash, done.get("outcome").get("result").get("hash").asText());
        assertEquals(0, p.town().get("openBattle").asLong());
        JsonNode replay = p.get("/v1/battles/" + id + "/replay").body();
        assertEquals("mission", replay.get("kind").asText());
        assertEquals(done.get("outcome"), replay.get("outcome"), "the player can be shown how it ended");
    }

    @Test
    void offerCanBeRepeatedAndLapses() {
        Player p = new Player();
        p.army();
        Map<String, String> request = Map.of("requestId", "same", "mission", "");
        assertEquals("ERA_REQUIRED", p.post("/v1/battles", request).code(), "attacks on others begin in the Bronze Age");
        p.raider();
        p.edit(h -> h.rating = 41_000);
        JsonNode one = p.post("/v1/battles", request).body();
        JsonNode two = p.post("/v1/battles", request).body();
        assertEquals(one, two);
        assertEquals(clock.now + 30_000, one.get("expiresAt").asLong());
        assertEquals(100_000 - content.rules.searchCost.get(2), p.village().amount("gold"), "searched once, paid once");
        clock.forward(41_000);
        assertEquals("OFFER_LAPSED", p.post("/v1/battles/" + one.get("battleId").asLong() + "/start", null).code());
        JsonNode next = p.offer("");
        clock.forward(39_000);
        ok(p.post("/v1/battles/" + next.get("battleId").asLong() + "/start", null)); // it began by itself, and the word of it took a while
    }

    /** Neither the seed nor what is hidden is to be read out of the traffic before the battle has begun, and nothing that begins later can change it. */
    @Test
    void anOfferTellsNoMoreThanScoutsSee() {
        Player[] r = rivals(13_000);
        Player me = r[0];
        me.edit(h -> h.village.buildings.get(0).level = 7);
        r[1].edit(h -> {
            h.village.buildings.get(0).level = 7;
            for (String type : List.of("castle", "bunker", "spiketrap")) {
                house(h.village, type, 1);
            }
        });
        JsonNode offer = me.offer("");
        assertEquals("raid", offer.get("kind").asText());
        BattleRecord seen = recordOf(offer);
        assertEquals("0", seen.seed);
        assertTrue(seen.structures.stream().noneMatch(s -> s.kind.equals("trap")));
        assertTrue(seen.structures.stream().allMatch(s -> s.guards.isEmpty() && s.guardPeriod == 0 && s.guardRange == 0));
        assertEquals(List.of("soldier", "archer"), seen.unitStats.stream().map(u -> u.type).toList(), "only one's own army");
        assertFalse(offer.toString().contains(content.building("bunker").at(1).guard));
        assertTrue(seen.structures.stream().anyMatch(s -> s.type.equals("castle") && s.level == 1));
        assertTrue(seen.structures.stream().mapToLong(s -> s.loot[0]).sum() > 0);

        BattleRecord whole = start(me, offer);
        assertFalse(whole.seed.equals("0"));
        assertEquals(1, whole.structures.stream().filter(s -> s.type.equals("spiketrap")).count());
        assertTrue(whole.structures.stream().anyMatch(s -> s.type.equals("bunker") && !s.guards.isEmpty()));
        assertTrue(whole.unitStats.stream().anyMatch(u -> u.type.equals(content.building("bunker").at(1).guard)));
        assertEquals(json.valueToTree(whole), json.valueToTree(start(me, offer)), "asked again, it is the same battle");
        // what was seen is there exactly as it was seen
        whole.structures.removeIf(s -> s.kind.equals("trap"));
        for (int i = 0; i < whole.structures.size(); i++) {
            BattleRecord.StructureStat a = seen.structures.get(i), b = whole.structures.get(i);
            assertEquals(List.of(a.type, a.level, a.x, a.y, a.hp, a.damage, a.loot[0]), List.of(b.type, b.level, b.x, b.y, b.hp, b.damage, b.loot[0]));
        }
        assertEquals(json.valueToTree(seen.army), json.valueToTree(whole.army));
    }

    /** The server was renewed while a battle was running, and battles are computed in another way since: it is as if it had never begun. */
    @Test
    void aBattleOfOlderRulesIsCalledOff() {
        Player[] r = rivals(15_000);
        Player me = r[0];
        me.edit(h -> {
            h.village.buildings.get(0).level = 7;
            h.village.stock.put("firstaid", 2);
            h.village.guests.add(guests("archer", 2));
            Village.General g = new Village.General();
            g.trained = true;
            g.level = 3;
            h.village.generals.put("alexander", g);
            h.village.leader = "alexander";
        });
        r[1].edit(h -> h.village.buildings.get(0).level = 7);
        Village before = me.village();
        JsonNode offer = me.offer("");
        assertEquals("raid", offer.get("kind").asText());
        long id = offer.get("battleId").asLong();
        start(me, offer);
        Player third = new Player();
        third.army();
        JsonNode later = third.offer("fertile-crescent");
        assertEquals(0, me.village().inStock("soldier"));
        assertTrue(me.village().generals.get("alexander").restUntil > 0);
        Player other = new Player();
        other.army();
        clock.forward(1_000);
        JsonNode newer = other.offer("fertile-crescent");
        start(other, newer);
        other.post("/v1/battles/" + newer.get("battleId").asLong() + "/orders", new Api.OrderBatch(0, List.of(new Order(1, Order.DEPLOY, 0, 500, 500)), null));
        db.sql("UPDATE battle SET sim = 3 WHERE id IN (?, ?)").params(id, later.get("battleId").asLong()).update();

        assertEquals("BATTLE_OVER", me.post("/v1/battles/" + id + "/orders", new Api.OrderBatch(0, List.of(), null)).code());
        assertEquals("BATTLE_OVER", me.post("/v1/battles/" + id + "/finish", null).code());
        assertEquals("OFFER_LAPSED", third.post("/v1/battles/" + later.get("battleId").asLong() + "/start", null).code());
        clock.forward(LONG_AGO);
        all(battles::settleOneAbandoned);
        assertEquals("expired", db.sql("SELECT state FROM battle WHERE id = ?").param(id).query(String.class).single());
        assertEquals("settled", db.sql("SELECT state FROM battle WHERE id = ?").param(newer.get("battleId").asLong()).query(String.class).single(), "nobody else has to wait for it");
        Village after = me.village();
        assertEquals(before.stock, after.stock);
        assertEquals(1, after.guests.size());
        assertEquals(2, after.guests.get(0).count);
        assertEquals(0, after.generals.get("alexander").restUntil);
        assertEquals(0, me.town().get("openBattle").asLong());
        assertEquals(1_500, r[1].village().amount("food"));
        assertEquals(15_000, r[1].town().get("rating").asInt());
        assertEquals(0, r[1].town().get("newRaids").asInt());
        assertEquals(0, db.sql("SELECT raided_until FROM village WHERE account_id = ?").param(r[1].id).query(Long.class).single());
        assertEquals("BATTLE_OVER", me.post("/v1/battles/" + id + "/finish", null).code());
        ok(me.post("/v1/battles/" + me.offer("fertile-crescent").get("battleId").asLong() + "/start", null));
    }

    /** Troops that an ally sends while the player looks at the other town stay at home; who was not sent into the battle comes back, and the fallen of the battle before can still be trained again. */
    @Test
    void alliesMaySendMoreWhileSomebodyScouts() {
        Player[] r = rivals(15_000);
        Player me = r[0];
        me.edit(h -> {
            h.village.buildings.get(0).level = 7;
            Village.Guest two = guests("archer", 2);
            two.from = "Bob";
            h.village.guests.add(two);
            h.village.lost.put("soldier", 4);
        });
        r[1].edit(h -> h.village.buildings.get(0).level = 7);
        JsonNode offer = me.offer("");
        assertEquals("raid", offer.get("kind").asText());
        me.edit(h -> h.village.guests.get(0).count += 3);
        start(me, offer);
        assertEquals(List.of(3), me.village().guests.stream().map(g -> g.count).toList());
        ok(me.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", null));
        Village after = me.village();
        assertEquals(List.of("Bob 5"), after.guests.stream().map(g -> g.from + " " + g.count).toList());
        assertEquals(Map.of("soldier", 4), after.lost);
    }

    static Village.Guest guests(String unit, int count) {
        Village.Guest g = new Village.Guest();
        g.unit = unit;
        g.level = 1;
        g.count = count;
        g.from = "a friend";
        return g;
    }

    // ------------------------------------------------------------------ raids between players

    @Test
    void raidMovesLootRatingAndShield() {
        Player[] r = rivals(5_000);
        Player a = r[0];
        Player d = r[1];
        JsonNode offer = a.offer("");
        assertEquals("raid", offer.get("kind").asText());
        long id = offer.get("battleId").asLong();
        BattleRecord record = start(a, offer);
        clock.forward(150_000);
        List<Order> orders = assault(record);
        JsonNode settled = a.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, orders, null)).body();
        JsonNode outcome = settled.get("outcome");
        assertEquals(content.rules.mostStars(), outcome.get("result").get("stars").asInt());
        long taken = outcome.get("result").get("loot").get(0).asLong();
        assertEquals(300, taken, "a fifth of what was stored");
        assertEquals(offer.get("medalsWon").asInt(), outcome.get("ratingChange").asInt(), "as the offer said");
        assertEquals(20, outcome.get("ratingChange").asInt(), "even rivals, full win");
        JsonNode victim = d.town();
        assertEquals(1_200, victim.get("village").get("resources").get("food").asLong());
        assertEquals(4_980, victim.get("rating").asInt());
        assertEquals(5_020, settled.get("town").get("rating").asInt());
        assertEquals(clock.now + content.rules.raid.allHours * 3_600_000L, victim.get("shieldUntil").asLong(), "everything is down");
        assertTrue(settled.get("town").get("shieldUntil").asLong() <= clock.now, "raiding ends one's own shield");
        assertEquals(1, victim.get("newRaids").asInt());

        JsonNode entry = d.get("/v1/battles").body().get(0);
        assertFalse(entry.get("attacking").asBoolean());
        assertTrue(entry.get("isNew").asBoolean());
        assertEquals(-20, entry.get("ratingChange").asInt());
        assertEquals(0, d.town().get("newRaids").asInt());

        // V-4: the replay is complete, and equal to what was settled, whatever has changed since
        d.act(d.action("move", "", 2, 15, 21, 1));
        assertEquals(outcome.get("result").get("hash").asText(), again(d, id).hash);
        assertEquals(404, new Player().get("/v1/battles/" + id + "/replay").status());
        JsonNode seen = d.get("/v1/battles/" + id + "/replay").body();
        assertEquals(List.of(a.town().get("name").asText(), d.town().get("name").asText()), List.of(seen.get("attacker").asText(), seen.get("opponent").asText()), "whoever watches it");
        assertTrue(d.get("/v1/battles/" + id + "/replay").body().get("ours").asBoolean(), "one's own traps are no secret");
        assertFalse(a.get("/v1/battles/" + id + "/replay").body().get("ours").asBoolean(), "the attacker learns only of those that went off");
    }

    /** A raid suffered can be answered once, but not through a shield; and nobody takes revenge for a Revenge. */
    @Test
    void revengeIsTakenOnce() {
        Player[] r = rivals(11_000);
        JsonNode offer = r[0].offer("");
        long raid = offer.get("battleId").asLong();
        r[0].post("/v1/battles/" + raid + "/start", null);
        clock.forward(150_000);
        r[0].post("/v1/battles/" + raid + "/finish", new Api.OrderBatch(0, assault(recordOf(offer)), null));
        assertTrue(r[1].get("/v1/battles").body().get(0).get("revenge").asBoolean());
        assertFalse(r[0].get("/v1/battles").body().get(0).get("revenge").asBoolean(), "the attacker has nothing to avenge");
        r[1].army();
        long together = found(lord()); // allies do not attack each other
        for (Player p : r) {
            db.sql("INSERT INTO alliance_member (alliance_id, account_id, standing, joined_at) VALUES (?, ?, 0, ?)").params(together, p.id, clock.now).update();
        }
        assertFalse(r[1].get("/v1/battles").body().get(0).get("revenge").asBoolean());
        assertEquals("NOTHING_THERE", r[1].post("/v1/battles", Map.of("requestId", "ally", "revenge", raid, "breakTreaty", true)).code());
        db.sql("DELETE FROM alliance_member WHERE account_id = ?").param(r[1].id).update();
        r[1].army();
        java.util.function.Supplier<Reply> answer = () -> r[1].post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString(), "revenge", raid, "breakTreaty", true));
        assertEquals("TARGET_ONLINE", answer.get().code(), "still awake");
        r[0].edit(h -> h.shieldUntil = clock.now + 3_600_000);
        clock.forward(600_000);
        assertEquals("TARGET_SHIELDED", answer.get().code());
        clock.forward(3_600_000);
        long before = r[1].village().amount("gold");
        assertEquals("TREATY_RUNS", r[1].post("/v1/battles", Map.of("requestId", "asks-first", "revenge", raid)).code(), "peace after the raid still holds");
        Reply back = answer.get();
        assertEquals(200, back.status(), back.body().toString());
        assertEquals(before, r[1].village().amount("gold"), "no search, no fee");
        assertEquals(0, r[1].village().broken, "and nothing for the treaty");
        long id = back.body().get("battleId").asLong();
        BattleRecord record = start(r[1], back.body());
        r[1].army();
        assertEquals("ALREADY_DONE", answer.get().code());
        assertTrue(r[1].town().get("shieldUntil").asLong() <= clock.now);
        clock.forward(150_000);
        ok(r[1].post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, assault(record), null)));
        assertEquals("ALREADY_DONE", answer.get().code());
        assertEquals("NOTHING_THERE", r[0].post("/v1/battles", Map.of("requestId", "x", "revenge", raid)).code());
        assertFalse(r[1].get("/v1/battles").body().get(1).get("revenge").asBoolean());

        JsonNode suffered = r[0].get("/v1/battles").body().get(0);
        assertEquals(id, suffered.get("battleId").asLong());
        assertFalse(suffered.get("attacking").asBoolean());
        assertFalse(suffered.get("revenge").asBoolean());
        clock.forward(24 * 3_600_000);
        assertEquals("NOTHING_THERE", r[0].post("/v1/battles", Map.of("requestId", "again", "revenge", id, "breakTreaty", true)).code());
    }

    /** Its owner learns that somebody looks at it, then that somebody attacks it, and is let in as soon as that is over. */
    @Test
    void aTownThatIsScoutedOrAttackedIsNotOpen() {
        Player[] r = rivals(13_000);
        assertFalse(r[1].town().get("scouted").asBoolean());
        clock.forward(600_000);
        JsonNode offer = r[0].offer("");
        long id = offer.get("battleId").asLong();
        assertEquals("raid", offer.get("kind").asText());
        assertEquals(List.of(20, 20), List.of(offer.get("medalsWon").asInt(), offer.get("medalsLost").asInt()));
        JsonNode seen = r[1].town();
        assertTrue(seen.get("scouted").asBoolean());
        assertTrue(seen.get("raidedUntil").asLong() > clock.now);
        r[0].offer("fertile-crescent");
        assertEquals(0, r[1].town().get("raidedUntil").asLong(), "they looked elsewhere");

        clock.forward(600_000);
        offer = r[0].offer("");
        id = offer.get("battleId").asLong();
        BattleRecord record = start(r[0], offer);
        seen = r[1].town();
        assertFalse(seen.get("scouted").asBoolean());
        assertTrue(seen.get("raidedUntil").asLong() > clock.now + 100_000);
        assertEquals(0, r[0].town().get("raidedUntil").asLong());
        assertFalse(r[0].town().get("placed").asBoolean());
        clock.forward(150_000);
        ok(r[0].post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, assault(record), null)));
        assertEquals(0, r[1].town().get("raidedUntil").asLong());
        assertTrue(r[0].town().get("placed").asBoolean(), "in a league from the first attack on");
        assertEquals(content.league(13_020).id, r[0].village().league);
        assertFalse(r[1].town().get("placed").asBoolean(), "being attacked puts nobody in a league");
    }

    @Test
    void lootIsNeverMoreThanIsStillThere() {
        Player[] r = rivals(7_000);
        JsonNode offer = r[0].offer("");
        long id = offer.get("battleId").asLong();
        r[0].post("/v1/battles/" + id + "/start", null);
        r[1].edit(h -> h.village.resources.put("food", 40L)); // spent while the raid was running
        clock.forward(150_000);
        JsonNode settled = r[0].post("/v1/battles/" + id + "/finish",
                new Api.OrderBatch(0, assault(recordOf(offer)), null)).body();
        assertEquals(40, settled.get("outcome").get("result").get("loot").get(0).asLong());
        assertEquals(0, r[1].town().get("village").get("resources").get("food").asLong());
    }

    @Test
    void oneTargetOneRaid() throws Exception {
        Player[] r = rivals(9_000);
        Player second = new Player();
        second.army();
        second.raider();
        second.edit(h -> h.rating = 9_000);
        r[0].town(); // both are online, so they do not find each other
        String at = "SELECT COALESCE(defender_id, 0) FROM battle WHERE id = ?";
        long before = r[0].offer("").get("battleId").asLong();
        assertEquals(r[1].id, db.sql(at).param(before).query(Long.class).single());
        assertNotEquals(r[1].id, db.sql(at).param(second.offer("").get("battleId").asLong()).query(Long.class).single(), "one attacker at a time, from the first look on");
        r[0].offer("fertile-crescent"); // looks elsewhere, and the town is free again
        long two = second.offer("").get("battleId").asLong();
        assertEquals(r[1].id, db.sql(at).param(two).query(Long.class).single());
        clock.forward(content.rules.raid.scoutSeconds * 1_000L + 60_000); // the second one hesitates for too long
        r[0].town();
        second.town();
        long one = r[0].offer("").get("battleId").asLong();
        assertEquals(r[1].id, db.sql(at).param(one).query(Long.class).single());
        assertEquals(200, r[0].post("/v1/battles/" + one + "/start", null).status());
        assertTrue(List.of("TARGET_GONE", "OFFER_LAPSED").contains(second.post("/v1/battles/" + two + "/start", null).code()));
        assertEquals(14, second.town().get("village").get("stock").get("soldier").asInt(), "a refused start costs no army");
        // finishing twice at once still settles once
        clock.forward(150_000);
        List<Order> orders = assault(json.readValue(db.sql("SELECT CONVERT(UNCOMPRESS(record) USING utf8mb4) FROM battle WHERE id = ?").param(one)
                .query(String.class).single(), BattleRecord.class));
        List<Reply> replies = together(6, () -> r[0].post("/v1/battles/" + one + "/finish", new Api.OrderBatch(0, orders, null)));
        assertTrue(replies.stream().anyMatch(x -> x.status() == 200));
        assertEquals(1, db.sql("SELECT COUNT(*) FROM ledger WHERE battle_id = ? AND reason = 'raided' AND amounts->'$.food' IS NOT NULL")
                .param(one).query(Integer.class).single());
        assertEquals(1_200, r[1].town().get("village").get("resources").get("food").asLong());
        assertEquals(18_000 + 9_000, r[0].town().get("rating").asInt() + r[1].town().get("rating").asInt() + second.town().get("rating").asInt());
    }

    // ------------------------------------------------------------------ growth

    /** What the next find will be must not be readable, not even by looking into the traffic. */
    @Test
    void chanceNeverLeavesTheServer() {
        Player p = new Player();
        p.edit(h -> {
            h.village.buildings.get(0).level = 7;
            house(h.village, "museum", 1);
            h.village.resources.put("fragments", 1_000L);
        });
        Reply r = p.post("/v1/actions", Map.of("actions", List.of(p.action("craft", "fragments", 0, 0, 0, 1), p.action("craft", "fragments", 0, 0, 0, 1))));
        assertEquals(200, r.status());
        JsonNode v = r.body().get("town").get("village");
        assertEquals(0, v.get("luck").asLong());
        assertEquals(2, v.get("finds").size());
        for (JsonNode f : v.get("finds")) {
            assertTrue(f.get("rank").asInt() >= 1);
            assertNotNull(content.find(f.get("kind").asText()));
        }
        assertEquals(0, p.town().get("village").get("luck").asLong());
        Player other = new Player();
        String mine = "SELECT JSON_EXTRACT(CONVERT(UNCOMPRESS(state) USING utf8mb4), '$.luck') FROM village WHERE account_id = ?";
        long a = db.sql(mine).param(p.id).query(Long.class).single();
        long b = db.sql(mine).param(other.id).query(Long.class).single();
        assertTrue(a != 0 && b != 0 && a != b, "every town has its own");
    }

    /** The Town Center covered four tiles by four before schema 10, around the same middle, and so did the Museum. */
    private static ObjectNode smaller(ObjectNode town) {
        town.get("buildings").forEach(b -> {
            int off = b.get("type").asText().equals("towncenter") ? 1 : b.get("type").asText().equals("museum") ? -1 : 0;
            ((ObjectNode) b).put("x", b.get("x").asInt() + off).put("y", b.get("y").asInt() + off);
        });
        return town;
    }

    /** Plots were counted eight in a row before schema 9, and are nine now. */
    private static ObjectNode narrow(ObjectNode town) {
        List<Integer> plots = new java.util.ArrayList<>();
        town.withArray("land").forEach(plot -> plots.add(plot.asInt() / 9 * 8 + plot.asInt() % 9));
        com.fasterxml.jackson.databind.node.ArrayNode land = town.putArray("land");
        plots.forEach(land::add);
        return town;
    }

    @Test
    void aTownFromBeforeGrowthOpensAndKeepsEverything() {
        Player p = new Player();
        ObjectNode now = p.town().get("village").deepCopy();
        ObjectNode old = now.deepCopy();
        smaller(narrow(old)).put("schema", 3).remove(List.of("learned", "lessons", "finds", "nextVisit", "generals", "leader", "pieces", "lines", "assemblies", "tracked", "trackedPiece", "luck"));
        db.sql("UPDATE village SET schema_no = 3, revision = revision + 1, state = COMPRESS(?) WHERE account_id = ?").params(withOldNames(old), p.id).update();
        assertEquals(now, p.town().get("village"));
        assertEquals("OK", p.act(p.action("place", "barracks", 0, 21, 15, 1)));
        assertTrue(db.sql("SELECT JSON_EXTRACT(CONVERT(UNCOMPRESS(state) USING utf8mb4), '$.luck') FROM village WHERE account_id = ?").param(p.id).query(Long.class).single() != 0);
    }

    /** Lessons, generals and munitions had no last level once, and munitions were for everybody they fitted. */
    @Test
    void whatWentBeyondTheLastLevelEndsThere() {
        Player p = new Player();
        ObjectNode old = p.town().get("village").deepCopy();
        narrow(old).put("schema", 5).remove(List.of("goalDay", "goalEra", "goalFrom", "goalsPaid", "goalChest", "strikeDay", "strikesUsed", "strikesMore", "strikeStars", "boatAt", "league"));
        old.putObject("learned").put("fortification", 900).put("d-allterrain", 900);
        old.putObject("generals").putObject("alexander").put("level", 900).put("restUntil", 0);
        old.putObject("munitions").put("m-plating", 900).put("m-kit", 30).put("m-relay", 1).put("m-seats", 0);
        old.putObject("worn").put("cavalry", "m-plating").put("soldier", "m-kit").put("machinegun", "m-kit").put("archer", "m-relay");
        ((ObjectNode) old.get("resources")).put("materials", 100);
        ObjectNode lessons = old.putObject("lessons");
        lessons.putObject("library").put("subject", "fortification").put("startedAt", 1).put("endsAt", Long.MAX_VALUE).putObject("paid").put("gold", 700);
        lessons.putObject("castle").put("subject", "alexander").put("startedAt", 1).put("endsAt", Long.MAX_VALUE).putObject("paid").put("food", 50);
        old.putObject("stats").put("again:harvest", 40).put("raidsWon", 4);
        long gold = p.village().amount("gold");
        long food = p.village().amount("food");
        db.sql("UPDATE village SET schema_no = 5, revision = revision + 1, state = COMPRESS(?) WHERE account_id = ?").params(old.toString(), p.id).update();
        Village v = p.village();
        assertEquals(Map.of("d-allterrain", rules.growth.most("d-allterrain")), v.learned, "nothing of the new Library is open in the first age");
        assertEquals(rules.growth.most("alexander"), v.generals.get("alexander").level);
        assertEquals(List.of("m-kit 12 ", "m-kit 12 ", "m-plating 20 ", "m-relay 1 "),
                v.pieces.stream().map(m -> m.kind + " " + m.level + " " + m.on).sorted().toList(), "one piece for everybody who carried it; in the first age nobody has a place for one yet");
        assertEquals(4, v.pieces.stream().map(m -> m.id).distinct().count());
        assertEquals(List.of(33L, 33L, 34L), List.of(v.amount("iron"), v.amount("carbon"), v.amount("titanium")));
        assertTrue(v.lessons.isEmpty(), "one is taught no more, for the other there is nothing left to learn");
        assertEquals(List.of(gold + 700, food + 50), List.of(v.amount("gold"), v.amount("food")), "and it is paid back");
        assertEquals(Map.of("raidsWon", 4L), v.stats);
        assertEquals("OK", p.act(p.action("place", "barracks", 0, 21, 15, 1)));
    }

    /** Battles brought three stars once, and drones were trained in the Airstrip. */
    @Test
    void aTownFromBeforeFiveStarsLosesNothing() {
        Player p = new Player();
        ObjectNode old = p.town().get("village").deepCopy();
        narrow(old).put("schema", 6).put("strikeStars", 6).remove(List.of("commanders", "detachments", "loadout", "directives"));
        old.putObject("missionStars").put("home", 3).put("fertile-crescent", 1);
        old.putArray("claimed").add("stars-6").add("g-house").add("sky");
        com.fasterxml.jackson.databind.node.ArrayNode buildings = old.withArray("buildings");
        for (int level : new int[] {9, 2, 0}) {
            buildings.addObject().put("id", 900 + level).put("type", "bunker").put("level", level).put("x", 10 + 3 * level).put("y", 44);
        }
        old.putObject("stock").put("drone", 4).put("soldier", 3);
        old.putObject("unitLevels").put("drone", 2);
        old.putObject("worn").put("drone", "m-kit");
        ObjectNode queue = old.putObject("queues").putObject("airstrip").put("since", clock.now);
        queue.putArray("batches").addObject().put("item", "drone").put("count", 3).put("eachMs", 9_000).putObject("paidEach").put("gold", 1);
        ((com.fasterxml.jackson.databind.node.ArrayNode) queue.get("batches")).addObject().put("item", "fighter").put("count", 1).put("eachMs", 9_000).putObject("paidEach").put("gold", 1);
        old.putObject("study").put("unit", "drone").put("startedAt", 1).put("endsAt", Long.MAX_VALUE).putObject("paid").put("food", 70);
        old.putArray("guests").addObject().put("unit", "drone").put("level", 3).put("count", 3).put("from", "a friend");
        Village before = p.village();
        db.sql("UPDATE village SET schema_no = 6, revision = revision + 1, state = COMPRESS(?) WHERE account_id = ?").params(old.toString(), p.id).update();
        Village v = p.village();
        assertEquals(Map.of("fertile-crescent", 2), v.missionStars, "nobody fights where the campaign begins any more");
        assertEquals(10, v.strikeStars);
        assertEquals(java.util.Set.of("stars-10", "g-house"), v.claimed);
        assertEquals(List.of(7, 2, 0), v.buildings.stream().filter(b -> b.type.equals("bunker")).map(b -> b.level).toList(), "Bunkers begin three ages later, and each age has its own levels");
        assertEquals(Map.of("soldier", 3), v.stock);
        assertEquals(List.of(before.amount("food") + 15_000_070, before.amount("gold") + 10_000_000 + 7 * 8_900, before.amount("oil") + 7 * 1_000),
                List.of(v.amount("food"), v.amount("gold"), v.amount("oil")));
        assertEquals(List.of("fighter"), v.queues.get("airstrip").batches.stream().map(b -> b.item).toList());
        assertEquals(null, v.study);
        assertTrue(v.pieces.isEmpty() && v.unitLevels.isEmpty());
        Village.Guest guest = v.guests.get(0);
        assertEquals(List.of("fighter", content.unit("fighter").levels.size(), 2), List.of(guest.unit, guest.level, guest.count));
        assertEquals("OK", p.act(p.action("place", "barracks", 0, 21, 15, 1)));
    }

    /** The general rides once, is away until the battle is over, and rests after a fall; stars bring fragments home. */
    @Test
    void aGeneralRidesAndRests() {
        Player[] r = rivals(88_000);
        Player me = r[0];
        me.edit(h -> {
            h.village.buildings.get(0).level = 7;
            house(h.village, "museum", 1);
            Village.General c = new Village.General();
            c.trained = true;
            c.level = 3;
            h.village.generals.put("alexander", c);
            h.village.leader = "alexander";
            h.village.stock.put("soldier", 60);
            h.village.unitLevels.put("soldier", 7);
        });
        r[1].edit(h -> h.village.buildings.get(0).level = 7);
        JsonNode offer = me.offer("");
        BattleRecord record = start(me, offer);
        int slot = -1;
        for (int i = 0; i < record.army.size(); i++) {
            slot = record.unitStats.get(record.army.get(i).stat).type.equals("alexander") ? i : slot;
        }
        assertEquals(1, record.army.get(slot).count);
        long id = offer.get("battleId").asLong();
        JsonNode away = me.town().get("village").get("generals").get("alexander");
        assertTrue(away.get("restUntil").asLong() > clock.now, "away with the raid");
        clock.forward(150_000);
        List<Order> orders = assault(record);
        com.astra.sim.BattleResult result = Battle.run(record, orders);
        JsonNode done = me.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, orders, null)).body();
        assertTrue(result.stars > 0 && result.defencesDown);
        assertEquals(new com.astra.rules.VillageRules(content).museum.won(result.stars, 7, 7), done.get("outcome").get("bonus").get("fragments").asLong());
        JsonNode v = done.get("town").get("village");
        assertEquals(done.get("outcome").get("bonus").get("fragments"), v.get("resources").get("fragments"));
        assertFalse(v.get("stock").has("alexander"), "a general is nobody's stock");
        assertEquals(3, v.get("generals").get("alexander").get("level").asInt());
        long rest = v.get("generals").get("alexander").get("restUntil").asLong();
        int left = result.leaders[slot];
        assertEquals(left == 100 ? 0 : clock.now + content.growth.rest.attackSeconds * 10L * (100 - left), rest, "as long as the wounds ask for");

        // left lying on the field in the next one: the general rests, then is ready again
        me.army();
        me.edit(h -> h.village.generals.get("alexander").restUntil = clock.now + 1_000);
        assertTrue(recordOf(me.offer("fertile-crescent")).unitStats.stream().noneMatch(u -> u.type.equals("alexander")));
        clock.forward(1_000);
        assertTrue(recordOf(me.offer("fertile-crescent")).unitStats.stream().anyMatch(u -> u.type.equals("alexander")));
    }

    /** Training is good for one attack, unless nobody has as much as scratched the general in it. Whoever leaves while a defense still stands rests a whole day, however well he is. */
    @Test
    void whoComesHomeUnhurtNeedsNoTraining() {
        Player me = new Player();
        me.edit(h -> {
            h.village.buildings.get(0).level = 7;
            h.village.generals.put("alexander", new Village.General());
            h.village.generals.get("alexander").level = 3;
            h.village.leader = "alexander";
            h.village.unitLevels.put("soldier", 7);
            content.missions.forEach(m -> h.village.missionStars.put(m.id, 1));
        });
        for (String how : List.of("stays at home", "comes when it is over", "called back at once", "falls")) {
            JsonNode offer = null;
            BattleRecord record = null;
            List<Order> orders = new java.util.ArrayList<>();
            int comes = 0;
            for (int stop = 0; comes == 0; stop++) { // to a town where other buildings still stand when the last defense has fallen
                if (offer != null) {
                    ok(me.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, List.of(new Order(2, Order.RETREAT, 0, 0, 0)), null)));
                }
                me.edit(h -> {
                    h.village.generals.get("alexander").trained = true;
                    h.village.generals.get("alexander").restUntil = 0;
                    h.village.stock.put("soldier", 60);
                });
                offer = me.offer(content.missions.get(stop).id);
                record = start(me, offer);
                BattleRecord there = record;
                assertEquals(List.of("soldier", "alexander"), record.army.stream().map(s -> there.unitStats.get(s.stat).type).toList());
                assertFalse(me.village().generals.get("alexander").trained, "that was for this attack");
                orders.clear();
                comes = 2;
                if (how.equals("comes when it is over")) {
                    orders.addAll(assault(record).stream().filter(o -> o.slot == 0).toList());
                    comes = opened(record, orders);
                } else if (how.equals("falls")) { // to one that defends itself well enough
                    comes = Battle.run(record, List.of(new Order(2, Order.DEPLOY, 1, 1000, 12000))).leaders[1] == 0 ? 2 : 0;
                }
            }
            if (!how.equals("stays at home")) {
                orders.add(new Order(comes, Order.DEPLOY, 1, 1000, 12000));
            }
            if (!how.equals("falls")) {
                orders.add(new Order(comes + 1, Order.RETREAT, 0, 0, 0));
            }
            com.astra.sim.BattleResult result = Battle.run(record, orders);
            assertEquals(how.equals("falls") ? 0 : 100, result.leaders[1], how);
            assertEquals(how.equals("stays at home") ? 1 : 0, result.returning[1], how);
            assertEquals(how.equals("comes when it is over"), result.defencesDown, how);
            clock.forward(600_000);
            ok(me.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, orders, null)));
            Village.General after = me.village().generals.get("alexander");
            boolean rests = how.equals("called back at once") || how.equals("falls");
            assertEquals(List.of(!rests, rests ? clock.now + content.growth.rest.attackSeconds * 1_000L : 0), List.of(after.trained, after.restUntil), how);
        }
    }

    /** In which step no defense stands any more while the battle goes on for a while; 0 if there is none. */
    private static int opened(BattleRecord record, List<Order> orders) {
        int ends = Battle.run(record, orders).ticks;
        for (int tick = 70; tick < ends - 20; tick += 5) {
            if (until(record, orders, tick).defencesDown) {
                return tick;
            }
        }
        return 0;
    }

    private static com.astra.sim.BattleResult until(BattleRecord record, List<Order> orders, int tick) {
        List<Order> all = new java.util.ArrayList<>(orders);
        all.add(new Order(tick, Order.RETREAT, 0, 0, 0));
        return Battle.run(record, all);
    }

    /** What only this general can do is an order like a tactic. It is there again for every battle, and nobody trains it. */
    @Test
    void whatAGeneralHasLearnedIsNotUsedUp() {
        Player me = new Player();
        me.edit(h -> {
            Village.General c = new Village.General();
            c.trained = true;
            c.level = 3;
            h.village.generals.put("suntzu", c);
            h.village.leader = "suntzu";
            h.village.learned.put("suntzu-c6", 1);
        });
        JsonNode offer = me.offer("fertile-crescent");
        BattleRecord record = start(me, offer);
        int slot = record.army.size() - 1;
        assertEquals(List.of("suntzu", 1, slot), List.of(record.unitStats.get(record.army.get(slot).stat).type, record.tactics.size(), record.tactics.get(0).by));
        List<Order> orders = List.of(new Order(2, Order.DEPLOY, slot, 1000, 12000), new Order(9, Order.INVOKE, 0, 1000, 12000), new Order(60, Order.RETREAT, 0, 0, 0));
        assertEquals(0, Battle.run(record, orders).tacticsLeft[0]);
        clock.forward(600_000);
        Reply done = me.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, orders, null));
        ok(done);
        JsonNode v = done.body().get("town").get("village");
        String does = record.tactics.get(0).type;
        assertFalse(v.get("stock").has(does) || v.path("lost").has(does));
        me.edit(h -> h.village.generals.values().forEach(g -> {
            g.trained = true;
            g.restUntil = 0;
        }));
        assertEquals(does, recordOf(me.offer("fertile-crescent")).tactics.get(0).type);
    }

    /** What a town has grown into defends it, too. */
    @Test
    void growthDefends() {
        Player[] r = rivals(99_000);
        r[1].edit(h -> master(h.village, "strength:towncenter"));
        JsonNode offer = r[0].offer("");
        assertEquals("raid", offer.get("kind").asText());
        BattleRecord record = recordOf(offer);
        Growth.Shield shield = rules.growth.shieldOf(r[1].village(), false);
        assertTrue(shield.solid(content.building("towncenter")) > 0);
        for (BattleRecord.StructureStat s : record.structures) {
            assertEquals(content.building(s.type).at(s.level).hp * (1000L + shield.solid(content.building(s.type))) / 1000, s.hp);
        }
    }

    private void master(Village v, String... kinds) {
        for (String kind : kinds) {
            content.growth.subjects.stream().filter(s -> s.gives.stream().anyMatch(g -> g.kind.equals(kind))).forEach(s -> v.learned.put(s.id, s.most));
            assertTrue(rules.growth.sum(v, kind, false) > 0, kind);
        }
    }

    /** What the Library and the University add to a battle that was won: one player has learned nothing, another has. */
    @Test
    void whatIsLearnedRaisesTheReward() {
        List<JsonNode> outcomes = new java.util.ArrayList<>();
        Village v = null;
        for (boolean learned : new boolean[] {false, true}) {
            Player[] r = rivals(23_000);
            r[0].edit(h -> {
                house(h.village, "museum", 1);
                house(h.village, "mill", 15);
                house(h.village, "market", 15);
                h.village.buildings.get(0).level = 7; // old enough for diamonds
                h.village.resources.clear(); // room in the stores, and only the fee for the search
                h.village.resources.put("gold", (long) content.rules.searchCost.get(rules.era(h.village) - 1));
                if (learned) {
                    master(h.village, "domination:food", "domination:gold", "bounty:food", "bounty:gold", "goods:battle", "won:fragments");
                }
            });
            r[1].edit(h -> h.village.buildings.get(0).level = 7);
            JsonNode offer = r[0].offer("");
            assertEquals("raid", offer.get("kind").asText());
            BattleRecord record = start(r[0], offer);
            clock.forward(150_000);
            outcomes.add(r[0].post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, assault(record), null)).body().get("outcome"));
            assertEquals(content.rules.mostStars(), outcomes.get(outcomes.size() - 1).get("result").get("stars").asInt());
            v = r[0].village();
            for (Player p : r) {
                p.edit(h -> h.shieldUntil = clock.now + 90 * 86_400_000L); // out of the way of the next two
            }
        }
        JsonNode plain = outcomes.get(0).get("bonus");
        JsonNode more = outcomes.get(1).get("bonus");
        for (String res : List.of("food", "gold")) {
            int victory = 100 + rules.growth.sum(v, "domination", false) + rules.growth.sum(v, "domination:" + res, false);
            int league = 100 + rules.growth.sum(v, "bounty:" + res, false);
            assertTrue(victory != league);
            assertEquals(com.astra.rules.VillageRules.portion(content.rules.raid.bounty(res, content.rules.mostStars(), rules.era(v), rules.era(v)), victory)
                    + com.astra.rules.VillageRules.portion(content.league(23_000).bonus.get(res), league), more.get(res).asLong(), res);
            assertTrue(more.get(res).asLong() > plain.get(res).asLong(), res);
        }
        assertEquals(com.astra.rules.VillageRules.portion(plain.get("fragments").asLong(), 100 + rules.growth.sum(v, "won:fragments", false)), more.get("fragments").asLong());
        java.util.function.ToLongFunction<JsonNode> goods = b -> content.currencies.stream().filter(c -> c.good).mapToLong(c -> b.path(c.id).asLong()).sum();
        assertTrue(goods.applyAsLong(more) > goods.applyAsLong(plain) && goods.applyAsLong(more) >= rules.growth.sum(v, "goods:battle", false));
    }

    @Test
    void searchAlwaysEnds() {
        Player p = new Player();
        p.army();
        p.raider();
        p.edit(h -> h.rating = 50_000);
        assertEquals("barbarian", p.offer("").get("kind").asText());
    }

    @Test
    void whatABattleIsWorthIsSettledWithTheOffer() {
        assertEquals(new Matchmaker.Stake(20, 0), Matchmaker.stake(1000, 1000, 1000), "whoever stands where everybody begins has nothing to lose");
        assertEquals(new Matchmaker.Stake(20, 20), Matchmaker.stake(1400, 1400, 1000));
        assertEquals(new Matchmaker.Stake(36, 4), Matchmaker.stake(1000 + 400, 1800, 1000), "beating somebody stronger brings more, and losing to them costs less");
        assertEquals(new Matchmaker.Stake(4, 36), Matchmaker.stake(1800, 1400, 1000));
        assertEquals(new Matchmaker.Stake(20, 7), Matchmaker.stake(1007, 1007, 1000), "nobody falls below the beginning");
        assertEquals(List.of(0, 4, 8, 12, 16, 20), java.util.stream.IntStream.rangeClosed(0, 5).mapToObj(stars -> Matchmaker.share(20, stars, 5)).toList());
    }

    @Test
    void rankingListsTowns() {
        Player p = new Player();
        assertEquals(0, p.get("/v1/ranking").body().get("me").get("place").asInt(), "no place before the first attack");
        Player[] r = rivals(60_000);
        Player best = r[0], next = r[1];
        next.edit(h -> { h.rating = 59_999; h.placed = true; });
        best.edit(h -> h.placed = true);
        JsonNode list = next.get("/v1/ranking").body();
        assertNotNull(list.get("best").get(0).get("name"));
        int mine = list.get("me").get("place").asInt();
        assertEquals(next.id, list.get("best").get(mine - 1).get("account").asLong());
        assertEquals(mine - 1, best.get("/v1/ranking").body().get("me").get("place").asInt());
    }
}
