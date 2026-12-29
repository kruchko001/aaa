package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content.TierDef;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;

/** The inbox, and friends who came with somebody's Recruit Code. */
class LettersTest extends OnServer {
    private static final long DAY = 24 * 3_600_000L;

    private void write(String reader, String words, String gift, boolean newcomers, long until) {
        db.sql("INSERT INTO letter (reader, words, gift, newcomers, from_at, until_at) VALUES (?, ?, ?, ?, ?, ?)").params(reader, words, gift, newcomers, clock.now, until).update();
    }

    private static List<String> titles(Player p, String language) {
        Reply r = p.get("/v1/letters?language=" + language);
        ok(r);
        return StreamSupport.stream(r.body().spliterator(), false).map(l -> l.get("from").asText() + l.get("title").asText()).toList();
    }

    private static Reply open(Player p, long letter, String id) {
        return p.post("/v1/letters/open", Map.of("id", id, "event", letter, "what", ""));
    }

    private static Reply open(Player p, String title) {
        for (JsonNode l : p.get("/v1/letters").body()) {
            if (l.get("title").asText().equals(title)) {
                return open(p, l.get("id").asLong(), UUID.randomUUID().toString());
            }
        }
        throw new AssertionError("no letter " + title);
    }

    /** Answers with a town whose inbox is empty. */
    private Player reader() {
        Player p = new Player();
        ok(open(p, "Welcome to Astra"));
        return p;
    }

    @Test
    void everyNewTownIsWelcomedOnce() {
        Player p = new Player();
        assertEquals(1, p.town().get("letters").asInt());
        JsonNode welcome = p.get("/v1/letters").body().get(0);
        assertEquals(10, welcome.get("gift").get("loot").get("crowns").asInt());
        long crowns = p.village().amount("crowns");
        String id = UUID.randomUUID().toString();
        Reply r = open(p, welcome.get("id").asLong(), id);
        ok(r);
        assertEquals(10, r.body().get("village").get("cargo").get("crowns").asInt(), "the device can show what it was");
        assertEquals(0, r.body().get("letters").asInt());
        ok(open(p, welcome.get("id").asLong(), id)); // the answer was lost, the device asks again
        assertEquals(crowns + 10, p.village().amount("crowns"));
        assertEquals(1, p.village().bag.get("present"));
        assertEquals("NOTHING_THERE", open(p, welcome.get("id").asLong(), UUID.randomUUID().toString()).code());
        assertEquals(List.of(), titles(p, "en"));
        assertEquals(crowns + 10, p.village().amount("crowns"));
    }

    @Test
    void aLetterReachesWhomItIsMeantFor() {
        Player early = reader();
        Player other = reader();
        clock.forward(1000);
        write("all", "{\"en\": [\"To all\", \"Hello\"], \"de\": [\"An alle\", \"Hallo\"]}", null, false, clock.now + 3 * DAY);
        write("town:" + early.id, "{\"en\": [\"Sorry\", \"For the trouble\"]}", "{\"share\": 100, \"loot\": {\"food\": 5}}", false, clock.now + 5 * DAY);
        write("town:" + early.id, "{\"en\": [\"Broken\", \"Nobody can read this\"]}", "{\"items\": {\"nonsense\": 1}}", false, clock.now + DAY);
        clock.forward(1000);
        Player late = reader();
        assertEquals(List.of("Sorry", "To all"), titles(early, "en"), "one that is written wrongly does not hide the others");
        assertEquals(List.of("Sorry", "An alle"), titles(early, "de"), "English where there is nothing better");
        assertEquals(List.of("To all"), titles(other, "fr"));
        assertEquals(List.of(), titles(late, "en"), "this town was not there yet");
        ok(open(other, "To all")); // read, and nothing lay in it
        assertEquals(0, other.town().get("letters").asInt());
        early.edit(h -> h.village.resources.put("food", 0L));
        ok(open(early, "Sorry"));
        assertEquals(Math.min(rules.storage(early.village(), "food"), content.eras.get(0).bounty.get("food") + 5), early.village().amount("food"), "what does not fit into the stores is lost");
        clock.forward(4 * DAY);
        assertEquals(List.of(), titles(early, "en"), "nobody has to clear away old letters");
    }

    @Test
    void aLeaderWritesToEverybodyInTheAlliance() {
        List<Player> allies = alliance(3);
        Player leader = allies.get(0);
        assertEquals("NOT_ALLOWED", membership(allies.get(1), "mail", "count", 5).code());
        assertEquals("BAD_REQUEST", membership(leader, "mail", "count", 99).code());
        ok(membership(leader, "mail", "count", 5));
        assertEquals("ONE_A_DAY", membership(leader, "mail", "count", 6).code());
        String name = leader.town().get("name").asText();
        assertEquals(List.of(name, "Welcome to Astra"), titles(allies.get(1), "en"));
        assertEquals("5", allies.get(2).get("/v1/letters").body().get(0).get("text").asText());
        assertEquals(List.of("Welcome to Astra"), titles(leader, "en"), "whoever wrote it knows it");
        clock.forward(1000);
        Player late = lord();
        ok(membership(late, "join", "target", leader.town().get("membership").get("id").asLong()));
        assertEquals(List.of("Welcome to Astra"), titles(late, "en"));
        ok(membership(allies.get(1), "leave"));
        assertEquals(List.of("Welcome to Astra"), titles(allies.get(1), "en"), "it stays in the alliance");
        clock.forward(DAY);
        ok(membership(leader, "mail", "count", 6));
        assertEquals(List.of(name, name, "Welcome to Astra"), titles(allies.get(2), "en"));
    }

    // ------------------------------------------------------------------ friends

    private static JsonNode recruits(Player p) {
        Reply r = p.get("/v1/recruits");
        ok(r);
        return r.body();
    }

    private static Reply enter(Player p, String code) {
        return p.post("/v1/recruits/enter", Map.of("id", UUID.randomUUID().toString(), "event", 0, "what", code));
    }

    private static Reply claim(Player p, Player friend, int era) {
        return p.post("/v1/recruits/claim", Map.of("id", UUID.randomUUID().toString(), "event", friend.id, "what", "" + era));
    }

    /** A town of this age, founded just now. */
    private Player young(int era) {
        Player p = new Player();
        era(p, era);
        return p;
    }

    private static void era(Player p, int era) {
        p.edit(h -> h.village.buildings.get(0).level = era);
    }

    @Test
    void aFriendBringsSomethingWithEveryAge() {
        Player p = new Player();
        String code = recruits(p).get("code").asText();
        assertTrue(code.matches("[A-HJ-NP-Z2-9]{8}"), code);
        assertEquals(code, recruits(p).get("code").asText(), "it is always the same");
        Player friend = young(1);
        assertEquals("RECRUIT_TOO_LATE", enter(friend, code).code(), "not before the Stone Age");
        assertEquals(false, recruits(friend).get("open").asBoolean());
        era(friend, 2);
        assertEquals(true, recruits(friend).get("open").asBoolean());
        assertEquals("UNKNOWN_CODE", enter(friend, "NOBODYS1").code());
        assertEquals("OWN_CODE", enter(friend, recruits(friend).get("code").asText()).code());
        ok(enter(friend, " " + code.toLowerCase() + " "));
        assertEquals(false, recruits(friend).get("open").asBoolean());
        assertEquals("RECRUIT_TOO_LATE", enter(friend, code).code(), "nobody is recruited twice");
        era(p, 2);
        assertEquals("OWN_CODE", enter(p, recruits(friend).get("code").asText()).code(), "not one another");

        assertEquals(1, p.town().get("recruits").asInt(), "the first age brings something at once");
        assertEquals("NOTHING_THERE", claim(p, friend, 3).code());
        era(friend, 4);
        assertEquals(3, p.town().get("recruits").asInt());
        assertEquals(4, recruits(p).get("friends").get(0).get("era").asInt());
        long crowns = p.village().amount("crowns");
        Reply r = claim(p, friend, 4);
        ok(r);
        assertEquals(2, r.body().get("recruits").asInt());
        assertEquals(crowns + content.recruits.rewards.get(2).brings.loot.get("crowns"), p.village().amount("crowns"));
        assertEquals("NOTHING_THERE", claim(p, friend, 4).code());
        assertEquals("NOTHING_THERE", claim(p, friend, 5).code());
        assertEquals("NOTHING_THERE", claim(friend, p, 3).code());
        assertEquals("BAD_REQUEST", claim(p, friend, 1).code(), "that age brings nothing");
        assertEquals("[4]", recruits(p).get("friends").get(0).get("claimed").toString());
    }

    @Test
    void onlyYoungTownsAndOnlySoManyFriends() throws Exception {
        Player p = new Player();
        String code = recruits(p).get("code").asText();
        Player old = young(2);
        clock.forward(content.recruits.days * DAY);
        assertEquals("RECRUIT_TOO_LATE", enter(old, code).code());

        List<Player> friends = new ArrayList<>();
        for (int i = 1; i < content.recruits.friends; i++) {
            friends.add(young(2));
            ok(enter(friends.get(i - 1), code));
        }
        List<Player> last = List.of(young(2), young(2), young(2));
        AtomicInteger next = new AtomicInteger();
        List<String> codes = together(3, () -> enter(last.get(next.getAndIncrement()), code).code());
        assertEquals(2, codes.stream().filter("FRIENDS_FULL"::equals).count(), () -> "one place was left: " + codes);
        assertEquals(content.recruits.friends, recruits(p).get("friends").size());

        List<TierDef> rewards = content.recruits.rewards;
        era(friends.get(0), rewards.get(rewards.size() - 1).from);
        for (TierDef r : rewards) {
            ok(claim(p, friends.get(0), r.from));
        }
        assertEquals(content.recruits.friends - 1, recruits(p).get("friends").size(), "whoever has brought everything makes room");
        ok(enter(young(2), code));
        assertNotEquals(code, recruits(old).get("code").asText());
    }
}
