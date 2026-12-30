package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Barbarians;
import com.astra.rules.Growth;
import com.astra.rules.Museum;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

/** Alliances, troops for each other and world wars, through the same door as the players. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "astra.sweep-ms=3600000")
@Import(OnServer.Setup.class)
class WarTest extends OnServer {
    /** A skill that makes the Town Center stronger with every level. */
    private static final String MASONRY = "catherine-c7";

    @Autowired Wars wars;
    @Autowired AstraServer.Settings settings;
    @Autowired DataSource lines;

    /** Alliances of one test must not be found by the next one. */
    @AfterEach
    void nobodySearches() {
        db.sql("UPDATE alliance SET search_size = 0").update();
    }

    // ------------------------------------------------------------------ alliances

    /** An alliance costs gold, and Crowns make up for what is missing; but not for clearly more of them than the player has said yes to. */
    @Test
    void crownsMakeUpForTheGoldOfAnAlliance() {
        Player p = lord();
        p.edit(h -> {
            h.village.resources.put("gold", 0L);
            h.village.resources.put("crowns", 2_000L);
        });
        long price = rules.haste.worth(p.village(), content.alliances.foundingCost);
        String name = "Bought " + clock.now % 1_000_000_000L;
        assertEquals("NOT_ENOUGH", membership(p, "found", "name", name).code());
        assertEquals("NOT_ENOUGH", membership(p, "found", "name", name, "crowns", price / 2).code());
        assertEquals(List.of(0L, 2_000L), List.of(p.village().amount("gold"), p.village().amount("crowns")));
        ok(membership(p, "found", "name", name, "crowns", price));
        assertEquals(List.of(0L, 2_000 - price + content.alliances.firstGift.get("crowns")), List.of(p.village().amount("gold"), p.village().amount("crowns")), "and Crowns come with the first alliance");
        assertEquals(3, p.town().get("membership").get("standing").asInt());
    }

    @Test
    void foundingJoiningAndStanding() {
        Player beginner = new Player();
        String name = "Lantern Row " + clock.now % 1_000_000_000L;
        assertEquals("FACILITY_REQUIRED", membership(beginner, "found", "name", "Too Early").code());
        assertEquals("NO_ALLIANCE", membership(beginner, "leave").code());
        Player a = lord();
        Player b = lord();
        Player c = lord();
        Map<String, Object> q = Map.of("id", "once", "name", name, "emblem", 3, "doors", "ask", "minRating", 0);
        ok(a.post("/v1/alliance/found", q));
        JsonNode first = a.town();
        ok(a.post("/v1/alliance/found", q));
        assertEquals(first.get("village").get("resources"), a.town().get("village").get("resources"), "founded once, paid once");
        assertEquals(3, first.get("membership").get("standing").asInt());
        long id = first.get("membership").get("id").asLong();
        assertEquals("NAME_TAKEN", membership(b, "found", "name", name).code());
        assertEquals("BAD_REQUEST", membership(b, "found", "name", "<b>x</b>").code());
        assertEquals("BAD_REQUEST", membership(b, "found", "name", "\u3164\u3164\u3164\u3164").code(), "letters nobody can see");
        assertEquals("BAD_REQUEST", membership(b, "found", "name", "Lantern\u115FRow").code());
        assertEquals("ALREADY_MEMBER", membership(a, "found", "name", "Another " + clock.now % 1_000_000_000L).code());
        assertEquals("NOT_ENOUGH", membership(a, "leave").status() == 200 ? membership(a, "found", "name", "Again " + clock.now % 1_000_000_000L).code() : "", "leaving gives nothing back");
        assertEquals(0, db.sql("SELECT COUNT(*) FROM alliance WHERE id = ?").param(id).query(Integer.class).single(), "the last one closes the door");

        a.edit(h -> allianceGold(h.village));
        long next = found(a);
        ok(membership(a, "edit", "doors", "ask"));
        ok(membership(b, "join", "target", next));
        assertTrue(b.town().get("membership").isNull(), "has only asked");
        assertEquals(1, a.town().get("membership").get("asks").asInt());
        ok(membership(a, "accept", "target", b.id));
        ok(membership(a, "edit", "doors", "open", "minRating", 1_500));
        assertEquals("RATING_TOO_LOW", membership(c, "join", "target", next).code());
        ok(membership(a, "edit", "doors", "open"));
        ok(membership(c, "join", "target", next));

        assertEquals("NOT_ALLOWED", membership(b, "remove", "target", c.id).code(), "both are Allies");
        ok(membership(a, "raise", "target", b.id));
        ok(membership(b, "raise", "target", c.id)); // whoever stands higher can do it, up to their own height
        assertEquals("NOT_ALLOWED", membership(b, "raise", "target", c.id).code(), "now both are on the Council");
        assertEquals("NOT_ALLOWED", membership(b, "lower", "target", c.id).code());
        assertEquals("NOT_ALLOWED", membership(b, "remove", "target", a.id).code());
        assertEquals("NOT_ALLOWED", membership(b, "search", "count", 10).code(), "wars are up to the Co-Leaders");
        ok(membership(a, "raise", "target", b.id));
        assertEquals("NOT_ALLOWED", membership(a, "raise", "target", b.id).code(), "there is one leader");
        assertEquals("NOT_ALLOWED", membership(b, "edit", "doors", "ask").code(), "only the leader changes the alliance");
        ok(membership(b, "lower", "target", c.id));
        ok(membership(a, "leave"));
        assertEquals(3, b.town().get("membership").get("standing").asInt(), "the next in standing speaks now");
        JsonNode seen = b.get("/v1/alliance").body();
        assertEquals(2, seen.get("members").size());
        assertEquals(2, seen.get("row").get("members").asInt());
        ok(membership(b, "say", "count", 2));
        assertEquals("TOO_FAST", membership(b, "say", "count", 2).code());
        assertEquals("BAD_REQUEST", membership(b, "say", "count", 99).code());
        assertEquals("say", board(c).get(0).get("kind").asText());
        assertEquals(404, a.get("/v1/alliance").status());
        ok(a.get("/v1/alliances"));
        assertEquals(1, a.get("/v1/alliances?name=" + seen.get("row").get("name").asText()).body().size());
        assertEquals(0, a.get("/v1/alliances?name=%").body().size(), "a sign of the database is only a sign");
        ok(a.get("/v1/alliances/ranking"));
    }

    /** Two who stand higher have the same step in mind for somebody. It is made once, and nobody is moved on by a list from before. */
    @Test
    void aPromotionIsMadeOnce() {
        List<Player> us = alliance(3);
        Player leader = us.get(0);
        Player other = us.get(1);
        Player whom = us.get(2);
        db.sql("UPDATE alliance_member SET standing = 2 WHERE account_id = ?").param(other.id).update();
        // the app sends the standing it means, and one more
        ok(membership(leader, "raise", "target", whom.id, "count", 2));
        ok(membership(other, "raise", "target", whom.id, "count", 2));
        assertEquals(List.of(1), standings(whom), "a Council Member, and not a Co-Leader");
        assertEquals(1, board(whom).findValuesAsText("kind").stream().filter("raise"::equals).count(), "it is told once");
        ok(membership(leader, "raise", "target", whom.id, "count", 3));
        assertEquals("NOTHING_THERE", membership(leader, "raise", "target", whom.id, "count", 2).code(), "from a list in which they were still an Ally");
        assertEquals("NOTHING_THERE", membership(leader, "lower", "target", whom.id, "count", 1).code(), "from one in which they were on the Council");
        assertEquals(List.of(2), standings(whom));
        ok(membership(leader, "lower", "target", whom.id, "count", 2));
        ok(membership(leader, "lower", "target", whom.id, "count", 2));
        assertEquals(List.of(1), standings(whom));
        // an older app does not say what it means
        ok(membership(leader, "raise", "target", whom.id));
        assertEquals(List.of(2), standings(whom));
        ok(membership(leader, "lower", "target", whom.id));
        ok(membership(leader, "lower", "target", whom.id));
        assertEquals(List.of(0), standings(whom));
        assertEquals("NOT_ALLOWED", membership(leader, "lower", "target", whom.id).code());
    }

    @Autowired TransactionTemplate together;

    /** A look at the alliance is several questions to the database. Whoever is thrown out between two of them is told so, and gets no error. */
    @Test
    void thrownOutWhileLooking() throws Exception {
        List<Player> us = alliance(2);
        Player whom = us.get(1);
        long id = whom.town().get("membership").get("id").asLong();
        long away = clock.now - 32 * 86_400_000L; // whoever looks now replaces the leader, and waits for the alliance with that
        db.sql("UPDATE alliance_member SET joined_at = ? WHERE alliance_id = ?").params(away, id).update();
        db.sql("UPDATE session SET seen_at = ? WHERE account_id = ?").params(away, us.get(0).id).update();
        java.util.concurrent.CompletableFuture<Reply> look = new java.util.concurrent.CompletableFuture<>();
        together.executeWithoutResult(t -> {
            db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(id).query(Long.class).single();
            Thread.startVirtualThread(() -> look.complete(whom.get("/v1/alliance")));
            waitsFor("SELECT id FROM alliance WHERE id = " + id + " FOR UPDATE");
            db.sql("DELETE FROM alliance_member WHERE account_id = ?").param(whom.id).update();
        });
        Reply r = look.get(20, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("404 NO_ALLIANCE", r.status() + " " + r.code());
    }

    /** Until somebody else is busy with this question, which can only be answered when this transaction is over. */
    private void waitsFor(String question) {
        for (int i = 0; i < 400; i++) {
            if (db.sql("SELECT COUNT(*) FROM information_schema.processlist WHERE info = ? AND id <> CONNECTION_ID()").param(question).query(Integer.class).single() > 0) {
                return;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000L);
        }
        throw new AssertionError("nobody waits");
    }

    /** Whoever is in no alliance is shown one a day, and finds others by what they ask for. */
    @Test
    void theAllianceOfTheDay() {
        db.sql("UPDATE session SET seen_at = 0").update(); // nobody has been in the alliances of the other tests for long
        Player speaker = lord();
        Player other = lord();
        Player alone = lord();
        assertEquals(0, alone.get("/v1/alliances/daily").body().size(), "there is none yet");
        long id = found(speaker);
        long asks = found(other);
        ok(membership(other, "edit", "doors", "ask"));
        JsonNode daily = alone.get("/v1/alliances/daily").body();
        assertEquals(1, daily.size());
        assertEquals(id, daily.get(0).get("id").asLong(), "one that anybody can join");
        assertEquals(List.of(id, asks), ids(alone.get("/v1/alliances").body()), "open doors first");
        assertEquals(0, speaker.get("/v1/alliances/daily").body().size(), "has found one already");
        ok(membership(speaker, "edit", "doors", "open", "minRating", 1_900));
        assertEquals(0, alone.get("/v1/alliances/daily").body().size(), "asks for more");
        assertEquals(List.of(asks), ids(alone.get("/v1/alliances").body()));

        db.sql("UPDATE alliance SET glory = 77777 WHERE id = ?").param(id).update();
        assertEquals(List.of(id), ids(alone.get("/v1/alliances?glory=77777").body()));
        assertEquals(List.of(), ids(alone.get("/v1/alliances?glory=77777&medals=1800").body()));
        assertEquals(List.of(id), ids(alone.get("/v1/alliances?glory=77777&medals=1900").body()));
        db.sql("UPDATE alliance SET glory = 0 WHERE id = ?").param(id).update();

        assertEquals("NOT_DONE", alone.act(alone.action("claim", "alliance-in", 0, 0, 0, 1)));
        ok(membership(alone, "join", "target", asks));
        ok(membership(other, "accept", "target", alone.id));
        for (Player p : List.of(alone, speaker)) {
            p.edit(h -> { // room for what the quest pays
                house(h.village, "mill", 5);
                house(h.village, "market", 5);
                h.village.resources.put("gold", 0L);
            });
        }
        assertEquals("OK", alone.act(alone.action("claim", "alliance-in", 0, 0, 0, 1)));
        assertEquals("OK", speaker.act(speaker.action("claim", "alliance-in", 0, 0, 0, 1)), "whoever has founded one is in one");

        clock.forward(6 * 86_400_000L);
        Player late = lord();
        assertEquals(List.of(), ids(late.get("/v1/alliances").body()), "nobody has been there for days");
    }

    /** Whoever is in an alliance for the first time gets Crowns, once in a life: whether they have joined it, were let in or have founded it. */
    @Test
    void theFirstAllianceBringsCrowns() {
        Player leader = lord();
        Player open = lord();
        Player asked = lord();
        long gift = content.alliances.firstGift.get("crowns");
        assertEquals(150, gift);
        long before = leader.village().amount("crowns");
        long id = found(leader);
        assertEquals(before + gift, leader.village().amount("crowns"));
        ok(membership(open, "join", "target", id));
        assertEquals(before + gift, open.village().amount("crowns"));
        ok(membership(leader, "edit", "doors", "ask"));
        ok(membership(asked, "join", "target", id));
        assertEquals(before, asked.village().amount("crowns"), "nobody has let them in yet");
        ok(membership(leader, "accept", "target", asked.id));
        assertEquals(before + gift, asked.village().amount("crowns"));

        ok(membership(open, "leave"));
        ok(membership(open, "join", "target", id));
        ok(membership(leader, "accept", "target", open.id));
        ok(membership(asked, "leave"));
        asked.edit(h -> allianceGold(h.village));
        found(asked);
        for (Player p : List.of(leader, open, asked)) {
            assertEquals(before + gift, p.village().amount("crowns"), "only once");
            assertEquals(gift, db.sql("SELECT SUM(JSON_EXTRACT(amounts, '$.crowns')) FROM ledger WHERE account_id = ? AND reason = 'first-alliance'").param(p.id).query(Long.class).single());
        }
    }

    static List<Long> ids(JsonNode rows) {
        List<Long> all = new ArrayList<>();
        rows.forEach(r -> all.add(r.get("id").asLong()));
        return all;
    }

    /** Two alliances say yes to the same player at the same moment: one gets them, and neither has to wait for the other. */
    @Test
    void twoWhoLetInTheSamePlayerDoNotStandInEachOthersWay() throws Exception {
        List<Player> leaders = List.of(lord(), lord());
        List<Long> ids = new ArrayList<>();
        for (Player p : leaders) {
            ids.add(found(p));
            ok(membership(p, "edit", "doors", "ask"));
        }
        Player guest = lord();
        for (int round = 0; round < 25; round++) {
            for (long id : ids) {
                ok(membership(guest, "join", "target", id));
            }
            java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
            List<String> answers = together(2, () -> membership(leaders.get(next.getAndIncrement()), "accept", "target", guest.id)).stream().map(r -> r.status() == 200 ? "OK" : r.code()).sorted().toList();
            assertTrue(answers.contains("OK") && !answers.contains("BUSY"), "round " + round + ": " + answers);
            assertEquals(1, db.sql("SELECT COUNT(*) FROM alliance_member WHERE account_id = ?").param(guest.id).query(Integer.class).single());
            assertEquals(0, db.sql("SELECT COUNT(*) FROM alliance_ask WHERE account_id = ?").param(guest.id).query(Integer.class).single());
            ok(membership(guest, "leave"));
            clock.forward(60_000); // or they ask too often
        }
        assertEquals("NOTHING_THERE", membership(leaders.get(0), "accept", "target", guest.id).code(), "nobody has asked");
        assertEquals("NOTHING_THERE", membership(leaders.get(0), "refuse", "target", guest.id).code());
        assertEquals(1, db.sql("SELECT members FROM alliance WHERE id = ?").param(ids.get(0)).query(Integer.class).single());
    }

    @Test
    void anAllianceNeverOverflows() throws Exception {
        Player a = lord();
        long id = found(a);
        db.sql("UPDATE alliance SET members = ? WHERE id = ?").params(content.alliances.members - 1, id).update();
        List<Player> crowd = List.of(lord(), lord(), lord(), lord());
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        List<Reply> replies = together(4, () -> membership(crowd.get(next.getAndIncrement()), "join", "target", id));
        assertEquals(1, replies.stream().filter(r -> r.status() == 200).count());
        assertTrue(replies.stream().filter(r -> r.status() != 200).allMatch(r -> r.code().equals("ALLIANCE_FULL") || r.status() == 503));
        assertEquals(2, db.sql("SELECT COUNT(*) FROM alliance_member WHERE alliance_id = ?").param(id).query(Integer.class).single());
    }

    /** The leader changes what the alliance says about itself, and is replaced after 31 days away: by the Co-Leader first, else by whoever was here last. */
    @Test
    void aLeaderChangesTheAllianceAndIsReplaced() {
        List<Player> us = alliance(3);
        Player leader = us.get(0);
        String name = "Renamed " + clock.now % 1_000_000_000L;
        ok(membership(leader, "edit", "name", name, "motto", "Bread  first", "language", "de"));
        JsonNode row = us.get(1).get("/v1/alliance").body().get("row");
        assertEquals(name, row.get("name").asText());
        assertEquals("Bread first", row.get("motto").asText());
        assertEquals("de", row.get("language").asText());
        ok(membership(leader, "edit", "motto", "Then gold"));
        assertEquals(name, leader.get("/v1/alliance").body().get("row").get("name").asText(), "without a name it keeps the one it has");
        assertEquals("BAD_REQUEST", membership(leader, "edit", "motto", "x".repeat(81)).code());
        assertEquals("NOT_ALLOWED", membership(us.get(1), "edit", "name", "Mine now").code());
        ok(membership(leader, "edit", "motto", " \u200B\u3164"));
        assertEquals("", leader.get("/v1/alliance").body().get("row").get("motto").asText(), "nothing to be seen is no motto");

        ok(membership(leader, "raise", "target", us.get(2).id));
        ok(membership(leader, "raise", "target", us.get(2).id));
        long away = clock.now - 32 * 86_400_000L;
        db.sql("UPDATE alliance_member SET joined_at = ? WHERE account_id IN (?, ?, ?)").params(away, leader.id, us.get(1).id, us.get(2).id).update();
        db.sql("UPDATE session SET seen_at = ? WHERE account_id = ?").params(away, leader.id).update();
        db.sql("UPDATE session SET seen_at = ? WHERE account_id = ?").params(clock.now - 1_000_000, us.get(2).id).update();
        ok(us.get(1).get("/v1/alliance"));
        assertEquals(List.of(3, 0, 0), standings(us.get(2), us.get(0), us.get(1)));
        db.sql("UPDATE session SET seen_at = ? WHERE account_id = ?").params(away, us.get(2).id).update();
        ok(us.get(1).get("/v1/alliance"));
        assertEquals(List.of(0, 0, 3), standings(us.get(2), us.get(0), us.get(1)));

        // a Co-Leader who has been away as long as the leader is no help
        db.sql("UPDATE alliance_member SET standing = 2 WHERE account_id = ?").param(us.get(0).id).update();
        db.sql("UPDATE session SET seen_at = ? WHERE account_id = ?").params(away, us.get(1).id).update();
        db.sql("UPDATE session SET seen_at = ? WHERE account_id = ?").params(clock.now - 1_000, us.get(2).id).update();
        ok(us.get(2).get("/v1/alliance"));
        assertEquals(List.of(3, 2, 0), standings(us.get(2), us.get(0), us.get(1)));
    }

    private List<Integer> standings(Player... of) {
        return List.of(of).stream().map(p -> db.sql("SELECT standing FROM alliance_member WHERE account_id = ?").param(p.id).query(Integer.class).single()).toList();
    }

    /** Donated troops stand at the other's gate and fight in the next battle. The donor pays for them and loses nobody. */
    @Test
    void troopsForEachOther() {
        List<Player> us = alliance(2);
        Player giver = us.get(0);
        Player taker = us.get(1);
        long cost = content.unit("soldier").at(1).cost.get("food");
        assertEquals("CAPACITY", membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 2).code(), "nobody has asked");
        ok(membership(taker, "call"));
        assertEquals("TOO_FAST", membership(taker, "call").code());
        assertEquals(1, giver.town().get("membership").get("calls").asInt());
        assertEquals("ERA_REQUIRED", membership(giver, "send", "target", taker.id, "unit", "machinegun", "count", 1).code());
        for (String own : List.of("batteringram", "supplywagon", "fighter", "bomber", "transport", "supportheli", "recon", "m-pmcsoldier", "napoleon")) {
            assertEquals("BAD_REQUEST", membership(giver, "send", "target", taker.id, "unit", own, "count", 1).code(), own + " can not be donated");
        }
        assertEquals("CAPACITY", membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 400).code());
        giver.edit(h -> h.village.nation = "rome");
        giver.edit(h -> h.village.resources.put("food", cost));
        assertEquals("NOT_ENOUGH", membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 2).code(), "food for one of two");
        giver.edit(h -> h.village.resources.put("food", 10 * cost));
        ok(membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 2));
        assertEquals(14, giver.town().get("village").get("stock").get("soldier").asInt(), "nobody has left the donor's own army");
        assertEquals(8 * cost, giver.town().get("village").get("resources").get("food").asLong());
        assertEquals(2 * rules.spaceOf(giver.village(), "soldier"), giver.town().get("village").get("stats").get("sent").asInt(), "the room they take");
        // an alliance that has come far pays a part, and its troops fight as in a later age
        db.sql("UPDATE alliance SET xp = ? WHERE id = ?").params(content.alliances.levels.get(5), giver.town().get("membership").get("id").asLong()).update();
        ok(membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 1));
        assertEquals(8 * cost - VillageRules.portion(cost, 75), giver.town().get("village").get("resources").get("food").asLong());
        JsonNode guests = taker.town().get("village").get("guests");
        assertEquals(2, guests.get(0).get("count").asInt());
        assertEquals(1, guests.get(0).get("level").asInt());
        assertEquals(9, guests.get(1).get("level").asInt(), "the Industrial Age is the ninth");
        assertEquals(3, taker.town().get("village").get("stats").get("received").asInt());
        taker.edit(h -> Alliances.host(h.village.guests, "fighter", 1, 1, "Friend", "")); // from the days when these could be donated
        // used up in a mission: guests come first back only if they never went out
        JsonNode offer = taker.offer("fertile-crescent");
        BattleRecord r = recordOf(offer);
        assertTrue(r.army.stream().anyMatch(s -> s.guest && s.count == 2));
        assertEquals(List.of("soldier", "soldier", "fighter"), r.army.stream().filter(s -> s.guest).map(s -> r.unitStats.get(s.stat).type).toList());
        long id = offer.get("battleId").asLong();
        ok(taker.post("/v1/battles/" + id + "/start", null));
        assertEquals(0, taker.town().get("village").get("guests").size());
        clock.forward(190_000);
        ok(taker.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, List.of(), null)));
        assertEquals(2, taker.town().get("village").get("guests").get(0).get("count").asInt(), "they did not have to fight");
        assertEquals(3, taker.town().get("village").get("guests").size(), "and stay for the next battle, whoever they are");
        assertEquals(List.of("rome", "rome", ""), taker.village().guests.stream().map(g -> g.nation).toList(), "the first two are Romans like the giver");
        Player stranger = lord();
        found(stranger);
        assertEquals("CAPACITY", membership(stranger, "send", "target", taker.id, "unit", "soldier", "count", 1).code());
    }

    /**
     * A town that was saved before guests had a nation still loads, and its guests fight and look as they did. Those of an ally of another nation stand beside them, and when some leave for a battle
     * and come back, nobody is taken for the others though kind, level, number and sender are the same.
     */
    @Test
    void guestsFromBeforeTheyHadANation() {
        Player p = lord();
        p.edit(h -> {
            house(h.village, "alliancegate", 1);
            h.village.nation = "england";
            h.village.guests.clear();
            Alliances.host(h.village.guests, "archer", 5, 2, "Friend", "");
        });
        com.fasterxml.jackson.databind.node.ObjectNode old = p.town().get("village").deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) old.get("guests").get(0)).remove("nation");
        db.sql("UPDATE village SET revision = revision + 1, state = COMPRESS(?) WHERE account_id = ?").params(old.toString(), p.id).update();
        assertEquals(List.of(""), nations(p));
        JsonNode offer = p.offer("fertile-crescent");
        BattleRecord r = recordOf(offer);
        BattleRecord.ArmySlot slot = r.army.stream().filter(s -> s.guest).findFirst().orElseThrow();
        assertEquals(List.of("", 2, content.unit("archer").at(5).damage), List.of(slot.nation, slot.count, r.unitStats.get(slot.stat).damage), "no longbows: they have never had those");

        p.edit(h -> {
            Alliances.host(h.village.guests, "archer", 5, 2, "Friend", "korea");
            java.util.Collections.reverse(h.village.guests);
        });
        assertEquals(List.of("korea", ""), nations(p), "two groups");
        ok(p.post("/v1/battles/" + offer.get("battleId").asLong() + "/start", null));
        assertEquals(List.of("korea"), nations(p), "only those left who were in the record");
        clock.forward(190_000);
        ok(p.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, List.of(), null)));
        assertEquals(List.of("korea", ""), nations(p), "and they come back as who they were");
        assertEquals(List.of(2, 2), p.village().guests.stream().map(g -> g.count).toList());
    }

    private static List<String> nations(Player p) {
        return p.village().guests.stream().map(g -> g.nation).toList();
    }

    /** Crowns make up for what is missing of the price of a donation, if the donor has said yes to them. */
    @Test
    void crownsMakeUpForWhatADonationLacks() {
        List<Player> us = alliance(2);
        Player giver = us.get(0);
        Player taker = us.get(1);
        ok(membership(taker, "call"));
        giver.edit(h -> {
            h.village.resources.put("food", 0L);
            h.village.resources.put("crowns", 100L);
        });
        long crowns = rules.haste.worth(giver.village(), Map.of("food", 2 * content.unit("soldier").at(1).cost.get("food")));
        assertEquals("NOT_ENOUGH", membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 2).code());
        ok(membership(giver, "send", "target", taker.id, "unit", "soldier", "count", 2, "crowns", crowns));
        assertEquals(List.of(0L, 100 - crowns), List.of(giver.village().amount("food"), giver.village().amount("crowns")));
        assertEquals(2, taker.village().stats.get("received"));
    }

    /** Leaving and joining again is no way round the time between two requests for troops. */
    @Test
    void aRequestForTroopsIsNotForgotten() {
        List<Player> us = alliance(2);
        Player taker = us.get(1);
        long id = taker.town().get("membership").get("id").asLong();
        ok(membership(taker, "call"));
        ok(membership(taker, "leave"));
        clock.forward(1_000);
        ok(membership(taker, "join", "target", id));
        assertEquals("TOO_FAST", membership(taker, "call").code());
        clock.forward(content.alliances.askMinutes * 60_000L);
        ok(membership(taker, "call", "name", "\u2800\u200D"));
        assertTrue(board(us.get(0)).findValuesAsText("words").isEmpty(), "no words are said if nothing of them can be seen");
    }

    /** The number at the alliance is for those who can still do something: not for whoever has given all they may, and for nobody after a day. */
    @Test
    void aRequestForTroopsEnds() {
        List<Player> us = alliance(3);
        Player taker = us.get(1);
        taker.edit(h -> h.village.buildings.stream().filter(b -> b.type.equals("alliancegate")).forEach(b -> b.level = content.building("alliancegate").levels.size()));
        us.get(0).edit(h -> h.village.resources.put("food", 100 * content.unit("soldier").at(1).cost.get("food")));
        ok(membership(taker, "call"));
        assertEquals(List.of(1, 0, 1), us.stream().map(WarTest::calls).toList());
        ok(membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", content.alliances.donorMost - 1));
        assertEquals(List.of(1, 0, 1), us.stream().map(WarTest::calls).toList());
        ok(membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", 1));
        assertEquals(List.of(0, 0, 1), us.stream().map(WarTest::calls).toList());
        int wanted = wanted(us.get(2), taker);
        assertTrue(wanted > 0);
        clock.forward(content.alliances.callHours * 3_600_000L - 60_000);
        assertEquals(1, calls(us.get(2)));
        assertEquals(wanted, wanted(us.get(2), taker));
        clock.forward(120_000);
        assertEquals(0, calls(us.get(2)));
        assertEquals(0, wanted(us.get(2), taker));
        assertEquals("CAPACITY", membership(us.get(2), "send", "target", taker.id, "unit", "soldier", "count", 1).code(), "nobody asks any more");
    }

    private static int calls(Player p) {
        return p.town().get("membership").get("calls").asInt();
    }

    private int wanted(Player giver, Player taker) {
        for (JsonNode m : giver.get("/v1/alliance").body().get("members")) {
            if (m.get("account").asLong() == taker.id) {
                return m.get("wanted").asInt();
            }
        }
        return -1;
    }

    /** One member gives so much for one request and no more; what is refused costs nothing. The next request begins anew. */
    @Test
    void aDonorHasALimit() {
        List<Player> us = alliance(3);
        Player taker = us.get(1);
        int most = content.alliances.donorMost;
        long cost = content.unit("soldier").at(1).cost.get("food");
        taker.edit(h -> h.village.buildings.stream().filter(b -> b.type.equals("alliancegate")).forEach(b -> b.level = content.building("alliancegate").levels.size()));
        for (Player p : List.of(us.get(0), us.get(2))) {
            p.edit(h -> h.village.resources.put("food", 100 * cost));
        }
        ok(membership(taker, "call"));
        assertEquals("DONATION_LIMIT", membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", most + 1).code());
        ok(membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", most - 1));
        assertEquals("DONATION_LIMIT", membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", 2).code());
        ok(membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", 1));
        assertEquals((100 - most) * cost, us.get(0).village().amount("food"), "nothing was paid for what was refused");
        assertEquals(most, given(us.get(0), taker));
        assertEquals(0, given(us.get(2), taker), "everybody has a limit of their own");
        ok(membership(us.get(2), "send", "target", taker.id, "unit", "soldier", "count", 1));
        assertEquals(1, given(us.get(2), taker));
        clock.forward(content.alliances.askMinutes * 60_000L);
        assertEquals("TROOPS_THERE", membership(taker, "call").code(), "no others as long as these stand at the gate");
        taker.edit(h -> h.village.guests.clear());
        ok(membership(taker, "call", "name", "Two will do"));
        assertTrue(board(us.get(0)).toString().contains("Two will do"));
        assertEquals(0, given(us.get(0), taker));
        ok(membership(us.get(0), "send", "target", taker.id, "unit", "soldier", "count", 1));
    }

    private int given(Player giver, Player taker) {
        for (JsonNode m : giver.get("/v1/alliance").body().get("members")) {
            if (m.get("account").asLong() == taker.id) {
                return m.get("given").asInt();
            }
        }
        return -1;
    }

    /** Nobody fights in a World War who has no Command Post. */
    @Test
    void aWarNeedsACommandPost() {
        Player p = lord();
        found(p);
        ok(membership(p, "ready", "count", 1));
        ok(membership(p, "ready", "count", 0));
        p.edit(h -> h.village.buildings.removeIf(b -> b.type.equals("commandpost")));
        assertEquals("FACILITY_REQUIRED", membership(p, "ready", "count", 1).code());
    }

    /** The first perk of an alliance works on the roads at home, and is gone with the alliance. What travelers have left stays. */
    @Test
    void anAllianceHelpsTheRoads() {
        Player p = lord();
        assertEquals(0, p.town().get("village").get("allianceLevel").asInt());
        long id = found(p);
        assertEquals(1, p.town().get("village").get("allianceLevel").asInt());
        db.sql("UPDATE alliance SET xp = ? WHERE id = ?").params(content.alliances.levels.get(1), id).update();
        assertEquals(2, p.town().get("village").get("allianceLevel").asInt());
        ok(membership(p, "leave"));
        assertEquals(0, p.town().get("village").get("allianceLevel").asInt());
    }

    // ------------------------------------------------------------------ world war

    /** A whole attack, from the offer to the result. */
    JsonNode fight(Player p, int place) {
        p.greatArmy();
        Reply offer = attack(p, place);
        ok(offer);
        return fight(p, offer.body());
    }

    /** Two alliances of this size on Planning Day. */
    List<List<Player>> war(int size) {
        List<List<Player>> sides = List.of(alliance(size), alliance(size));
        for (List<Player> side : sides) {
            ok(membership(side.get(0), "search", "count", size));
        }
        all(wars::pairOne);
        assertEquals("planning", sides.get(0).get(0).town().get("membership").get("war").asText());
        return sides;
    }

    static int placeOf(Player p) {
        return p.get("/v1/war").body().get("place").asInt();
    }

    /** War Day begins with the War Base and not with the town, and with everybody who has come to defend it. */
    @Test
    void theWarBaseIsFrozenWithItsDefenders() {
        List<List<Player>> sides = war(3);
        Player me = sides.get(0).get(0);
        Player host = sides.get(1).get(0);
        Player donor = sides.get(1).get(1);
        host.edit(h -> {
            Village v = h.village;
            house(v, "castle", 1);
            house(v, "embassy", 1);
            house(v, "stronghold", 1);
            Village.General g = new Village.General();
            g.trained = true;
            g.level = 3;
            v.generals.put("alexander", g);
            v.generals.put("nobunaga", new Village.General());
            v.generals.get("nobunaga").level = 2;
            house(v, "pentagon", content.building("pentagon").levels.size());
            v.stationed = "nobunaga";
            v.formed.add("a-maori");
            v.nation = "rome";
        });
        host.edit(h -> house(h.village, "farm", 1));
        me.edit(h -> {
            house(h.village, "embassy", 1);
            h.village.formed.add("a-aztecs");
        });
        donor.edit(h -> {
            h.village.resources.put("food", 10_000L);
            h.village.stock.put("t-phalanx", 2);
            h.village.nation = "japan";
        });
        // a layout of its own, from the town but without the farm
        Village town = host.village();
        int farm = town.buildings.stream().filter(b -> b.type.equals("farm")).findFirst().orElseThrow().id;
        assertEquals("OK", host.act(host.action("copyPlan", "war1", 0, 0, 0, 1)));
        assertEquals("OK", host.act(host.action("plan", "war1", farm, 0, 0, 0)));

        // donations
        int place = placeOf(host);
        ok(membership(host, "askTroops"));
        assertEquals("TOO_FAST", membership(host, "askTroops").code());
        assertEquals("war-ask", board(donor).get(0).get("kind").asText());
        assertEquals("BAD_REQUEST", membership(host, "reinforce", "target", place, "unit", "soldier", "count", 1).code(), "not to oneself");
        donor.edit(h -> List.of("x-legionary", "h-pmcsoldier", "decoy").forEach(t -> h.village.stock.put(t, 1)));
        for (String own : List.of("firstaid", "x-legionary", "h-pmcsoldier", "decoy", "batteringram")) {
            assertEquals("BAD_REQUEST", membership(donor, "reinforce", "target", place, "unit", own, "count", 1).code(), own);
        }
        int room = donor.get("/v1/war/ally/" + place).body().get("room").asInt();
        donor.edit(h -> h.village.stock.put("soldier", room + 1));
        assertEquals("CAPACITY", membership(donor, "reinforce", "target", place, "unit", "soldier", "count", room + 1).code());
        donor.edit(h -> {
            h.village.stock.put("soldier", 14);
            h.village.resources.put("food", 0L);
            h.village.resources.put("crowns", 100L);
        });
        assertEquals("NOT_ENOUGH", membership(donor, "reinforce", "target", place, "unit", "soldier", "count", 3).code());
        ok(membership(donor, "reinforce", "target", place, "unit", "soldier", "count", 3, "crowns", 100));
        ok(membership(donor, "reinforce", "target", place, "unit", "t-phalanx", "count", 1));
        assertEquals("CAPACITY", membership(donor, "reinforce", "target", place, "unit", "t-phalanx", "count", 1).code(), "a small Stronghold has room for one");
        assertEquals(1, donor.town().get("village").get("stock").get("t-phalanx").asInt());
        assertEquals(1, donor.village().stats.get("sentTactics"));
        assertEquals(14, donor.town().get("village").get("stock").get("soldier").asInt());
        JsonNode base = donor.get("/v1/war/ally/" + place).body();
        assertEquals(3, base.get("troops").get(0).get("count").asInt());
        assertEquals(room, base.get("room").asInt());
        assertEquals(1, base.get("tactics").get("t-phalanx").asInt());
        assertEquals(1, base.get("tacticRoom").asInt());
        int side = host.get("/v1/war").body().get("side").asInt();
        assertEquals(3, host.get("/v1/war").body().get("sides").get(side).get("spots").get(place - 1).get("given").asInt());
        assertEquals(0, me.get("/v1/war").body().get("sides").get(side).get("spots").get(place - 1).get("given").asInt(), "the other side is not told");
        JsonNode scouted = me.get("/v1/war/" + place).body();
        assertEquals(json.valueToTree(Map.of("alexander", 3, "nobunaga", 2)), scouted.get("generals"), "the one in the Castle and the one in the Pentagon");
        assertEquals(town.buildings.stream().filter(b -> b.level > 0 && !content.building(b.type).is(com.astra.rules.Land.YARD)).count() - 1, scouted.get("layout").size(), "no ruins, no trees, and no farm");

        clock.forward(settings.war().planningMs());
        assertEquals("NOT_PLANNING_DAY", membership(donor, "reinforce", "target", place, "unit", "soldier", "count", 1).code());
        all(wars::beginOne);
        Village after = host.village();
        assertEquals(java.util.Set.of("a-maori"), new java.util.TreeSet<>(after.formed), "a coalition lasts until War Day is over");
        assertEquals(me.get("/v1/war").body().get("until").asLong(), after.warDay);
        assertEquals("WAR_DAY", host.act(host.action("form", "a-maori", 0, 0, 0, 1)));
        assertEquals("OK", host.act(host.action("clearPlan", "war1", 0, 0, 0, 1)));

        me.army();
        JsonNode offer = attack(me, place).body();
        assertEquals(List.of("soldier", "archer", "eaglewarrior"), recordOf(offer).unitStats.stream().map(u -> u.type).toList(), "who waits inside is not told before the battle has begun");
        BattleRecord r = start(me, offer);
        assertTrue(r.structures.stream().noneMatch(s -> s.type.equals("farm")));
        Map<String, String> guards = new java.util.HashMap<>();
        r.structures.forEach(s -> s.guards.forEach(g -> guards.merge(s.type, g.count + " " + r.unitStats.get(g.stat).type, (x, y) -> x + ", " + y)));
        assertEquals("3 soldier", guards.get("alliancegate"));
        assertEquals(List.of("japan"), r.structures.stream().filter(s -> s.type.equals("alliancegate")).flatMap(s -> s.guards.stream()).map(g -> g.nation).toList(), "that of the donor");
        assertEquals("15 soldier", guards.get("stronghold"));
        assertEquals(List.of("8 toa"), r.rescuers.stream().map(g -> g.count + " " + r.unitStats.get(g.stat).type).toList(), "whom a coalition sends comes from the edge of the map");
        assertFalse(guards.containsKey("embassy"), guards::toString);
        assertTrue(guards.get("castle").endsWith("1 alexander"), guards::toString);
        assertEquals("1 nobunaga", guards.get("pentagon"));
        assertTrue(guards.get("commandpost").endsWith(content.alliances.warGuards.get("soldier") + " postsoldier"), guards::toString);
        // the attacker's coalition comes along and goes home by itself
        BattleRecord.ArmySlot allies = r.army.stream().filter(s -> r.unitStats.get(s.stat).type.equals("eaglewarrior")).findFirst().orElseThrow();
        assertEquals(8, allies.count);
        JsonNode done = fight(me, offer);
        assertEquals(0, done.get("town").get("village").get("guests").size());
    }

    /** The Spy of whoever stands opposite finds out as much as was learned, and the whole alliance reads it: the town as it is on Planning Day, and as it was when War Day began. */
    @Test
    void aSpyReportsOnWhoeverStandsOpposite() {
        List<List<Player>> sides = war(3);
        Player host = sides.get(1).get(0);
        int place = placeOf(host);
        Player opposite = sides.get(0).stream().filter(p -> placeOf(p) == place).findFirst().orElseThrow();
        Player ally = sides.get(0).stream().filter(p -> p != opposite).findFirst().orElseThrow();
        host.edit(h -> {
            house(h.village, "library", 1);
            h.village.learned.put(MASONRY, 3);
            for (String wing : List.of("war", "home", "")) {
                Village.Find f = new Village.Find();
                f.id = h.village.nextId++;
                f.house = "councilchambers";
                f.kind = content.growth.finds.get(h.village.finds.size()).id;
                f.rank = 2;
                f.wing = wing;
                h.village.finds.add(f);
            }
        });
        assertTrue(ally.get("/v1/war/" + place).body().get("spied").isNull(), "nobody has a Spy");
        opposite.edit(h -> h.village.learned.put("tubman-e2", 1));
        JsonNode spied = ally.get("/v1/war/" + place).body().get("spied");
        assertEquals(opposite.town().get("name").asText(), spied.get("by").asText());
        assertEquals(1, spied.get("houses").get("library").asInt());
        assertEquals(3, spied.get("learned").get(MASONRY).asInt());
        assertTrue(spied.get("councilors").isNull(), "this Spy has not learned to look into the Council Chambers");
        assertTrue(spied.get("artifacts").isNull());
        assertTrue(ally.get("/v1/war/" + (place % 3 + 1)).body().get("spied").isNull(), "a Spy looks at nobody else");

        opposite.edit(h -> h.village.learned.putAll(Map.of("tubman-e4", 1, "tubman-e6", 1)));
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        host.edit(h -> h.village.learned.put(MASONRY, 9));
        spied = ally.get("/v1/war/" + place).body().get("spied");
        assertEquals(3, spied.get("learned").get(MASONRY).asInt(), "what is learned on War Day does not help in it");
        assertEquals(1, spied.get("councilors").size(), "only those of the World War Chambers matter");
        assertEquals(0, spied.get("artifacts").size());
    }

    /** What the report of a war says is what everybody sees who watches the battle again, from both sides and whatever has changed since. */
    @Test
    void aReplayShowsWhatTheReportSays() {
        List<List<Player>> sides = war(3);
        for (List<Player> side : sides) {
            for (int i = 0; i < side.size(); i++) {
                int more = i;
                side.get(i).edit(h -> {
                    for (String type : List.of("bunker", "castle", "spiketrap", "garrison", "embassy")) {
                        house(h.village, type, 1);
                    }
                    h.village.learned.put(MASONRY, 3 * more);
                    Village.General g = new Village.General();
                    g.trained = true;
                    g.level = 1 + more;
                    h.village.generals.put("alexander", g);
                    h.village.leader = "alexander";
                });
            }
        }
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        Map<Long, JsonNode> reported = new java.util.TreeMap<>();
        for (int i = 0; i < 6; i++) { // six battles, each with another army and other orders
            Player p = sides.get(i % 2).get(i / 2);
            int n = 8 + 9 * i;
            p.army();
            p.edit(h -> {
                h.village.stock.put("soldier", n);
                h.village.unitLevels.put("soldier", 4);
                h.village.stock.put("firstaid", 1);
                h.village.generals.get("alexander").restUntil = 0;
            });
            JsonNode offer = attack(p, 1 + i / 2).body();
            BattleRecord record = start(p, offer);
            clock.forward(190_000);
            List<Order> orders = Barbarians.orders(record, 7 + i);
            long id = offer.get("battleId").asLong();
            Reply done = p.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, orders, Battle.run(record, orders).hash));
            ok(done);
            reported.put(id, done.body().get("outcome").get("result"));
        }
        // both sides grow meanwhile, and time goes by until long after the war
        for (List<Player> side : sides) {
            side.forEach(p -> p.edit(h -> {
                h.village.learned.put(MASONRY, 10);
                h.village.unitLevels.put("soldier", 15);
                h.village.generals.get("alexander").level = 40;
                h.village.buildings.removeIf(b -> b.type.equals("bunker"));
            }));
        }
        clock.forward(2 * settings.war().battleMs());
        all(wars::endOne);
        all(wars::payOne);
        java.util.Set<String> ends = new java.util.HashSet<>();
        for (List<Player> side : sides) {
            JsonNode attacks = side.get(2).get("/v1/war").body().get("attacks");
            assertEquals(6, attacks.size());
            for (JsonNode a : attacks) {
                long id = a.get("battleId").asLong();
                BattleResult seen = again(side.get(2), id);
                assertEquals(List.of(a.get("stars").asInt(), a.get("percent").asInt()), List.of(seen.stars, seen.percent), "attack " + a);
                assertEquals(reported.get(id).get("hash").asText(), seen.hash);
                boolean theirs = a.get("side").asInt() != side.get(2).get("/v1/war").body().get("side").asInt();
                assertEquals(theirs, side.get(2).get("/v1/battles/" + id + "/replay").body().get("ours").asBoolean(), "only who defended sees every trap");
                assertEquals(reported.get(id).get("ticks").asInt(), seen.ticks);
                ends.add(seen.stars + "/" + seen.percent);
            }
        }
        assertTrue(ends.size() >= 4, () -> "the test needs battles of all kinds: " + ends);
        assertEquals(6, db.sql("SELECT COUNT(*) FROM battle WHERE id IN (:ids) AND client_agreed").param("ids", reported.keySet()).query(Integer.class).single());
    }

    /** How the war stands is asked for all the time, so it is told in a few numbers. */
    @Test
    void theSignOfTheWar() {
        assertEquals("NO_ALLIANCE", new Player().get("/v1/war/sign").code());
        List<Player> us = alliance(1);
        Player me = us.get(0);
        assertEquals(List.of("", 0, 0, 0), sign(me));
        ok(membership(me, "search", "count", 1));
        assertEquals(List.of("searching", 0, 0, 0), sign(me));
        Player other = alliance(1).get(0);
        ok(membership(other, "search", "count", 1));
        all(wars::pairOne);
        assertEquals(List.of("planning", 1, 0, 0), sign(me));
        assertEquals(me.get("/v1/war").body().get("until"), me.get("/v1/war/sign").body().get("until"));
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        int stars = fight(me, 1).get("outcome").get("result").get("stars").asInt();
        assertTrue(stars > 0, "the test needs an attack that wins something");
        assertEquals(List.of("battle", 0, stars, 0), sign(me));
        assertEquals(List.of("battle", 1, 0, stars), sign(other));
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
        all(wars::payOne);
        assertEquals(List.of("", 0, 0, 0), sign(me), "the war is over");
    }

    /** Only bases that were attacked count for the average, and it is told with a tenth. More stars win, then the higher average, then the shorter time of those who have attacked. */
    @Test
    void howAWarIsDecided() {
        // three stars and 97 percent on one base of two; the other side has not attacked
        assertEquals("970:0 win", decided(new int[][] {{3, 97, 900}}, new int[][] {}));
        // five stars on one base, or three and two on both of them
        assertEquals("1000:550 win", decided(new int[][] {{5, 100, 1_300}}, new int[][] {{3, 60, 400}, {2, 50, 400}}));
        assertEquals("555:555 draw", decided(new int[][] {{3, 60, 700}, {2, 51, 500}}, new int[][] {{3, 60, 600}, {2, 51, 600}}));
        assertEquals("555:555 win", decided(new int[][] {{3, 60, 600}, {2, 51, 500}}, new int[][] {{3, 60, 600}, {2, 51, 600}}));
        // nobody was quicker than those who have attacked in vain
        assertEquals("0:0 draw", decided(new int[][] {{0, 0, 400}}, new int[][] {}));
    }

    /** What both sides have achieved with their best attacks, each with stars, percent and steps, and how the war ends for the first of them. */
    private String decided(int[][] ours, int[][] theirs) {
        List<List<Player>> sides = war(2);
        Player me = sides.get(0).get(0);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        JsonNode war = me.get("/v1/war").body();
        int side = war.get("side").asInt();
        long id = db.sql("SELECT war_id FROM alliance WHERE id = ?").param(me.town().get("membership").get("id").asLong()).query(Long.class).single();
        for (int[][] all : List.of(ours, theirs)) {
            for (int i = 0; i < all.length; i++) {
                db.sql("UPDATE war_member SET best_stars = ?, best_percent = ?, best_steps = ?, best_by = 'Somebody' WHERE war_id = ? AND side = ? AND place = ?")
                        .params(all[i][0], all[i][1], all[i][2], id, all == ours ? 1 - side : side, i + 1).update();
            }
        }
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
        JsonNode over = me.get("/v1/war").body().get("sides");
        assertEquals(over.get(side).get("tenths").asInt() / 10, over.get(side).get("percent").asInt(), "older apps know whole numbers");
        String result = over.get(side).get("result").asText();
        assertEquals(java.util.Map.of("win", "loss", "draw", "draw").get(result), over.get(1 - side).get("result").asText());
        return over.get(side).get("tenths") + ":" + over.get(1 - side).get("tenths") + " " + result;
    }

    /** Whoever goes over to the enemy in the middle of a war has no attacks there. */
    @Test
    void goneOverToTheEnemy() {
        List<List<Player>> sides = war(2);
        Player me = sides.get(0).get(1);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        assertEquals(2, me.town().get("membership").get("attacksLeft").asInt());
        long enemy = sides.get(1).get(0).town().get("membership").get("id").asLong();
        ok(membership(me, "leave"));
        ok(membership(me, "join", "target", enemy));
        assertEquals(0, me.town().get("membership").get("attacksLeft").asInt());
        assertEquals(List.of("battle", 0, 0, 0), sign(me));
        assertEquals("NOT_IN_WAR", attack(me, 1).code());
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
    }

    /** After a war everybody gets a chest for his own attacks, and finds it in the inventory. */
    @Test
    void theChestsOfAWar() {
        List<List<Player>> sides = war(3);
        clock.forward(settings.war().planningMs() + 3 * 3_600_000L); // the server was stopped
        all(wars::beginOne);
        assertEquals(clock.now + settings.war().battleMs(), sides.get(0).get(0).get("/v1/war").body().get("until").asLong(), "War Day is a whole day all the same");
        List<Player> us = sides.get(0);
        List<Player> them = sides.get(1);
        List.of(us.get(0), us.get(2), them.get(0)).forEach(p -> p.edit(h -> h.village.learned.put("tech-fullyloadedoffense", 1)));
        assertEquals(2, us.get(0).get("/v1/war").body().get("attacksLeft").asInt());
        assertEquals("", us.get(0).get("/v1/war").body().get("chest").asText());
        for (int[] a : new int[][] {{0, 0, 1}, {0, 0, 2}, {0, 1, 3}, {1, 0, 1}, {1, 0, 2}, {1, 1, 1}}) { // side, who, whom: we beat three bases, they beat two
            assertTrue(fight(sides.get(a[0]).get(a[1]), a[2]).get("outcome").get("result").get("stars").asInt() > 0, "the test needs an attack that wins something");
        }
        us.get(2).army();
        JsonNode offer = attack(us.get(2), 1).body();
        start(us.get(2), offer);
        clock.forward(190_000);
        ok(us.get(2).post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, List.of(), null)));
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
        all(wars::payOne);
        assertEquals("win", us.get(0).get("/v1/war").body().get("sides").get(us.get(0).get("/v1/war").body().get("side").asInt()).get("result").asText());
        assertEquals(List.of(5L, 0L, 5L), us.stream().map(p -> p.village().amount("platinum")).toList(), "whoever has learned it, for every war that is won");
        assertEquals(0, them.get(0).village().amount("platinum"));
        Map<Player, String> expected = new java.util.LinkedHashMap<>();
        expected.put(us.get(0), "war-conqueror"); // all attacks, in a war that was won
        expected.put(us.get(1), "war-cadet"); // one attack
        expected.put(us.get(2), ""); // went home without a star
        expected.put(them.get(0), "war-combatant"); // all attacks with stars, but the war was lost
        expected.put(them.get(1), "war-cadet");
        expected.put(them.get(2), ""); // was not there
        expected.forEach((p, chest) -> {
            assertEquals(chest, p.get("/v1/war").body().get("chest").asText());
            List<String> owned = p.village().bag.keySet().stream().filter(k -> k.startsWith("war-")).toList();
            assertEquals(chest.isEmpty() ? List.of() : List.of(chest), owned);
            if (!chest.isEmpty()) {
                assertEquals(1, db.sql("SELECT COUNT(*) FROM ledger WHERE account_id = ? AND JSON_CONTAINS_PATH(amounts, 'one', CONCAT('$.\"', ?, '\"'))").params(p.id, chest).query(Integer.class).single());
                assertEquals("OK", p.act(p.action("use", chest, 0, 0, 0, 1)));
                assertFalse(p.village().bag.containsKey(chest));
                assertEquals("NOTHING_THERE", p.act(p.action("use", chest, 0, 0, 0, 1)));
            }
        });
    }

    static List<Object> sign(Player p) {
        JsonNode s = p.get("/v1/war/sign").body();
        return List.of(s.get("state").asText(), s.get("attacksLeft").asInt(), s.get("stars").asInt(), s.get("theirs").asInt());
    }

    /** The board is asked for every few seconds, so only what is new comes along. */
    @Test
    void onlyWhatIsNewOnTheBoard() {
        List<Player> us = alliance(2);
        Player a = us.get(0);
        Player b = us.get(1);
        JsonNode all = board(b);
        assertTrue(all.size() >= 1);
        long last = all.get(0).get("id").asLong();
        assertEquals(0, b.get("/v1/alliance/news?after=" + last).body().size());
        ok(membership(a, "say", "count", 1));
        clock.forward(60_000);
        ok(membership(a, "say", "count", 2));
        JsonNode fresh = b.get("/v1/alliance/news?after=" + last).body();
        assertEquals(List.of("2", "1"), fresh.findValuesAsText("n"), "the newest first");
        assertEquals(a.town().get("name"), fresh.get(0).get("who"));
        assertEquals(1, b.get("/v1/alliance/news?after=" + fresh.get(1).get("id").asLong()).body().size());
        assertTrue(b.get("/v1/alliance").body().path("news").isMissingNode(), "it is told in one place");
        Player stranger = lord();
        assertEquals("NO_ALLIANCE", stranger.get("/v1/alliance/news").code());
        found(stranger);
        assertTrue(board(stranger).findValuesAsText("id").stream().noneMatch(all.findValuesAsText("id")::contains), "every alliance has its own");
    }

    /** The server was renewed while an attack was running, and battles are computed in another way since. */
    @Test
    void anAttackOfOlderRulesIsGivenBack() {
        List<List<Player>> sides = war(1);
        Player me = sides.get(0).get(0);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        me.greatArmy();
        JsonNode offer = attack(me, 1).body();
        start(me, offer);
        assertEquals(0, me.town().get("membership").get("attacksLeft").asInt());
        assertTrue(me.get("/v1/war").body().get("sides").get(1 - me.get("/v1/war").body().get("side").asInt()).get("spots").get(0).get("busy").asBoolean());
        db.sql("UPDATE battle SET sim = 3 WHERE id = ?").param(offer.get("battleId").asLong()).update();
        clock.forward(400_000);
        all(battles::settleOneAbandoned);
        assertEquals(1, me.town().get("membership").get("attacksLeft").asInt());
        assertEquals(80, me.village().inStock("soldier"));
        assertEquals(0, me.get("/v1/war").body().get("attacks").size());
        JsonNode done = fight(me, 1);
        assertTrue(done.get("outcome").get("result").get("stars").asInt() > 0);
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
        all(wars::payOne);
    }

    /** With a single base on each side there is one attack for everybody. */
    @Test
    void nobodyAttacksTheSameBaseTwice() {
        List<List<Player>> sides = war(1);
        Player me = sides.get(0).get(0);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        assertEquals(1, me.town().get("membership").get("attacksLeft").asInt());
        me.army();
        JsonNode older = attack(me, 1).body();
        fight(me, 1);
        assertEquals(0, me.get("/v1/war").body().get("attacksLeft").asInt());
        me.army();
        assertEquals("NO_ATTACKS_LEFT", attack(me, 1).code());
        assertTrue(List.of("OFFER_LAPSED", "SAME_TARGET", "NOTHING_THERE").contains(me.post("/v1/battles/" + older.get("battleId").asLong() + "/start", null).code()));
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
    }

    /** An attack that achieves nothing leaves the other side where it was, and one that is settled late lets nobody in beside whoever attacks by now. */
    @Test
    void nothingAchievedIsNoWorseThanNoAttack() {
        List<List<Player>> sides = war(1);
        Player me = sides.get(0).get(0);
        Player host = sides.get(1).get(0);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        me.army();
        JsonNode offer = attack(me, 1).body();
        start(me, offer);
        long later = clock.now + 10 * 60_000L;
        String base = " FROM war_member m WHERE m.account_id = " + host.id + " ORDER BY m.war_id DESC LIMIT 1";
        db.sql("UPDATE war_member SET busy_until = ? WHERE account_id = ?").params(later, host.id).update();
        clock.forward(190_000);
        ok(me.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, List.of(), null)));
        assertEquals(0, db.sql("SELECT m.best_stars + m.best_percent + m.best_steps" + base).query(Integer.class).single());
        assertEquals(later, db.sql("SELECT m.busy_until" + base).query(Long.class).single());
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
    }

    /** What the raiders bring for the Museum goes by the age of the base they have beaten, not by their own. */
    @Test
    void fragmentsGoByTheAgeOfTheBase() {
        List<List<Player>> sides = war(1);
        Player me = sides.get(0).get(0);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        me.edit(h -> {
            h.village.buildings.get(0).level = 5;
            house(h.village, Museum.HOUSE, 1);
            Village.Find stone = new Village.Find();
            stone.id = h.village.nextId++;
            stone.house = Museum.HOUSE;
            stone.kind = "f-rosettastone";
            stone.wing = Growth.HOME;
            stone.rank = 5;
            stone.levels.addAll(List.of(10, 10, 10, 10, 10));
            h.village.finds.add(stone);
            assertTrue(rules.growth.sum(h.village, "won:fragments", false) > 0, "the Main Hall counts everywhere but in a war");
        });
        JsonNode outcome = fight(me, 1).get("outcome");
        int stars = outcome.get("result").get("stars").asInt();
        assertTrue(stars > 0);
        assertTrue(rules.museum.won(stars, 5, 4) != rules.museum.won(stars, 5, 5));
        assertEquals(rules.museum.won(stars, 5, 4), outcome.get("bonus").get(Museum.FRAGMENTS).asLong());
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
    }

    /** What adds to loot adds to it in a war as well: the British bring home more. */
    @Test
    void theBritishCarryMoreOutOfAWar() {
        List<List<Player>> sides = war(1);
        Player me = sides.get(0).get(0);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        me.edit(h -> h.village.nation = "england");
        JsonNode outcome = fight(me, 1).get("outcome");
        long carried = outcome.get("result").get("loot").get(0).asLong();
        assertTrue(carried > 100);
        assertEquals(VillageRules.portion(carried, 100 + content.nation("england").percent), outcome.get("warLoot").get("food").asLong());
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
    }

    @Test
    void aWarFromSearchToSpoils() {
        List<Player> us = alliance(5);
        List<Player> them = alliance(5);
        assertEquals("NOT_ALLOWED", membership(us.get(1), "search", "count", 5).code());
        assertEquals("BAD_REQUEST", membership(us.get(0), "search", "count", 6).code());
        assertEquals("TOO_FEW", membership(us.get(0), "search", "count", 10).code());
        ok(membership(us.get(0), "search", "count", 5));
        assertEquals("searching", us.get(3).town().get("membership").get("war").asText());
        assertEquals("BUSY_WITH_WAR", membership(us.get(0), "search", "count", 5).code());
        assertFalse(wars.pairOne(), "nobody else is looking");
        ok(membership(them.get(0), "search", "count", 5));
        assertTrue(wars.pairOne());

        Player me = us.get(0);
        JsonNode war = me.get("/v1/war").body();
        assertEquals("planning", war.get("state").asText());
        assertEquals(5, war.get("sides").get(1).get("spots").size());
        assertEquals("NOT_BATTLE_DAY", attack(me, 1).code());
        assertFalse(wars.beginOne(), "not yet");
        them.forEach(p -> p.edit(h -> h.village.learned.put(MASONRY, 5)));
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        assertEquals("battle", me.town().get("membership").get("war").asText());
        assertEquals(2, me.town().get("membership").get("attacksLeft").asInt());

        // the towns are frozen: what changes now counts in the next war
        int mySide = war.get("side").asInt();
        int before = me.get("/v1/war/1").body().get("layout").size();
        for (Player p : them) {
            p.edit(h -> {
                h.village.buildings.removeIf(b -> b.type.equals("farm"));
                h.village.learned.put(MASONRY, 10);
            });
        }
        assertEquals(before, me.get("/v1/war/1").body().get("layout").size());
        int hearth = content.building("towncenter").at(4).hp;

        // one attacker at a time, and an attack counts from its beginning
        me.greatArmy();
        me.edit(h -> h.village.resources.put("food", 0L)); // full stores take nothing
        Reply one = attack(me, 1);
        Reply two = attack(us.get(1), 1);
        ok(one);
        ok(two);
        int more = content.subject(MASONRY).gives.stream().filter(g -> g.kind.equals("strength:towncenter")).mapToInt(g -> 5 * g.tenths).sum();
        assertTrue(more > 0);
        assertEquals((hearth * (1000L + more) + 500) / 1000,
                recordOf(one.body()).structures.stream().filter(s -> s.type.equals("towncenter")).findFirst().orElseThrow().hp, "their growth, as it was when the battle began");
        JsonNode untouched = me.town();
        BattleRecord r = start(me, one.body());
        assertEquals("TARGET_BUSY", us.get(1).post("/v1/battles/" + two.body().get("battleId").asLong() + "/start", null).code());
        assertEquals(1, me.town().get("membership").get("attacksLeft").asInt());
        assertEquals("TARGET_BUSY", attack(us.get(2), 1).code());
        clock.forward(190_000);
        List<Order> orders = Barbarians.orders(r, 1);
        Reply settled = me.post("/v1/battles/" + one.body().get("battleId").asLong() + "/finish", new Api.OrderBatch(0, orders, null));
        ok(settled);
        JsonNode outcome = settled.body().get("outcome");
        int stars = outcome.get("result").get("stars").asInt();
        assertTrue(stars > 0, "the test needs an attack that wins something");
        assertEquals(0, outcome.get("ratingChange").asInt());
        long carried = outcome.get("result").get("loot").get(0).asLong();
        assertTrue(carried > 0);
        assertEquals(carried, outcome.get("warLoot").get("food").asLong(), "all of it goes to the Command Post");
        assertTrue(outcome.get("banked").isEmpty());
        long whole = one.body().get("bonus").get("food").asLong() * content.rules.raid.bounty("food", stars, 4, 4) / content.rules.raid.bounty("food", 5, 4, 4);
        assertEquals(Math.min(whole, 1_000), outcome.get("bonus").get("food").asLong(), 1.0, "and the bonus of a victory to the town");
        assertEquals(1, settled.body().get("town").get("village").get("stats").get("raidsWon").asInt());
        assertEquals(untouched.get("rating"), settled.body().get("town").get("rating"));
        assertTrue(settled.body().get("town").get("village").get("warLoot").path("rubies").isMissingNode(), "Rubies come with the end of the war");
        assertTrue(settled.body().get("town").get("village").get("warLoot").get("food").asLong() > 0);
        assertEquals(stars, settled.body().get("town").get("village").get("stats").get("warStars").asInt());

        // a second, weaker attack on the same town changes nothing
        Reply weak = attack(us.get(1), 1);
        ok(weak);
        ok(us.get(1).post("/v1/battles/" + weak.body().get("battleId").asLong() + "/start", null));
        clock.forward(5_000);
        ok(us.get(1).post("/v1/battles/" + weak.body().get("battleId").asLong() + "/finish", new Api.OrderBatch(0, List.of(), null)));
        war = me.get("/v1/war").body();
        assertEquals(stars, war.get("sides").get(mySide).get("stars").asInt());
        assertEquals(me.town().get("name"), war.get("sides").get(1 - mySide).get("spots").get(0).get("by"));
        assertEquals(2, war.get("attacks").size());
        int first = seconds(outcome);
        assertEquals(first, war.get("attacks").get(1).get("seconds").asInt());
        assertEquals(first, war.get("sides").get(mySide).get("seconds").asInt(), "of the best attack alone");
        assertEquals(0, war.get("sides").get(1 - mySide).get("seconds").asInt());

        me.army();
        assertEquals("SAME_TARGET", attack(me, 1).code());
        int second = seconds(fight(me, 2).get("outcome"));
        assertEquals(second, me.get("/v1/war").body().get("attacks").get(0).get("seconds").asInt());
        me.army();
        assertEquals("NO_ATTACKS_LEFT", attack(me, 3).code());
        // everybody in the war may watch, nobody else
        long id = one.body().get("battleId").asLong();
        assertEquals(outcome.get("result").get("hash").asText(), again(them.get(4), id).hash);
        assertEquals(404, new Player().get("/v1/battles/" + id + "/replay").status());

        // an attack that is still running when time is up is waited for
        Player last = us.get(2);
        clock.forward(settings.war().battleMs() - 600_000 - (clock.now - db.sql("SELECT planning_until FROM war WHERE id = ?")
                .param(war.get("id").asLong()).query(Long.class).single()));
        Reply late = attack(last, 3);
        ok(late);
        clock.forward(25_000);
        ok(last.post("/v1/battles/" + late.body().get("battleId").asLong() + "/start", null));
        clock.forward(595_000);
        assertTrue(wars.endOne());
        assertEquals("tally", me.town().get("membership").get("war").asText());
        assertFalse(wars.endOne(), "one attack is still out");
        assertEquals("NOT_BATTLE_DAY", attack(us.get(3), 3).code());
        all(battles::settleOneAbandoned);
        int win = me.get("/v1/war").body().get("win").asInt();
        int loss = them.get(0).get("/v1/war").body().get("loss").asInt();
        assertEquals(List.of(win, loss), List.of(war.get("win").asInt(), them.get(1).get("/v1/war").body().get("loss").asInt()), "it is the same from the beginning to the end");
        assertTrue(win > content.alliances.tournament.always, "what a win brings is said before");
        all(wars::endOne);
        long[] warLoot = {sum(me), sum(us.get(4)), sum(them.get(0))};
        all(wars::payOne);
        int won = 0;
        JsonNode theirs = me.get("/v1/war").body().get("sides").get(1 - mySide).get("spots");
        for (JsonNode spot : theirs) {
            won += spot.get("by").asText().equals(me.town().get("name").asText()) && spot.get("stars").asInt() > 0 ? 1 : 0;
        }
        assertTrue(won > 0);
        assertTrue(sum(me) > warLoot[0]);
        assertEquals(won * content.alliances.warRubies.get("win"), me.village().warLoot.get("rubies"), "for each base with a star");
        assertEquals(warLoot[1], sum(us.get(4)), "who never attacked gets nothing");
        assertEquals(warLoot[2], sum(them.get(0)));
        war = me.get("/v1/war").body();
        assertEquals("over", war.get("state").asText());
        assertEquals("win", war.get("sides").get(mySide).get("result").asText());
        assertEquals("loss", war.get("sides").get(1 - mySide).get("result").asText());
        assertEquals(List.of(win, loss), List.of(war.get("sides").get(mySide).get("gloryChange").asInt(), war.get("sides").get(1 - mySide).get("gloryChange").asInt()), "as it was said");
        assertEquals(List.of(0, 0), List.of(war.get("win").asInt(), war.get("loss").asInt()), "nothing is at stake any more");
        assertEquals("", me.town().get("membership").get("war").asText());
        JsonNode mine = me.get("/v1/alliance").body();
        assertEquals(1, mine.get("row").get("wins").asInt());
        assertTrue(mine.get("row").get("glory").asInt() > 0);
        int beaten = 0;
        for (JsonNode spot : war.get("sides").get(1 - mySide).get("spots")) {
            beaten += spot.get("stars").asInt() > 0 ? 1 : 0;
        }
        int all = war.get("sides").get(mySide).get("stars").asInt();
        int xp = content.alliances.xpWin + beaten * content.alliances.xpFirst.get(3);
        for (List<Integer> step : content.alliances.xpShares) {
            xp += all * 100 >= step.get(0) * 5 * content.rules.mostStars() ? step.get(1) : 0;
        }
        assertEquals(xp, mine.get("xp").asInt(), "for the first success on every base, for a share of the stars and for the win");
        // the war loot is fetched by hand
        assertEquals("OK", me.act(me.action("fetch", "", 0, 0, 0, 1)));
        ok(membership(us.get(0), "search", "count", 5));
        ok(membership(us.get(0), "stopSearch"));
    }

    private int seconds(JsonNode outcome) {
        return outcome.get("result").get("ticks").asInt() * content.rules.tickMs / 1000;
    }

    /**
     * Whoever asks for something takes one line to the database for it. If a look needed a second one while it holds the first, many at once would wait for each other, and nobody in the
     * whole game would get one any more. Here only one is left.
     */
    @Test
    void everyLookGetsAlongWithOneLine() throws Exception {
        List<List<Player>> sides = war(2);
        Player me = sides.get(0).get(0);
        List<String> looks = List.of("/v1/war", "/v1/war/sign", "/v1/war/1", "/v1/war/ally/2", "/v1/alliance", "/v1/alliance/news", "/v1/alliance/laws", "/v1/alliances", "/v1/alliances/daily",
                "/v1/alliances/ranking", "/v1/ranking", "/v1/events", "/v1/season", "/v1/letters", "/v1/recruits", "/v1/battles", "/v1/towns/" + sides.get(1).get(0).id);
        withOneLine(() -> looks.forEach(look -> assertEquals(200, me.get(look).status(), look + " on Planning Day")));
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        long battle = fight(me, 1).get("battleId").asLong();
        withOneLine(() -> looks.forEach(look -> assertEquals(200, me.get(look).status(), look + " on War Day")));
        withOneLine(() -> assertEquals(200, me.get("/v1/battles/" + battle + "/replay").status()));
        withOneLine(() -> fight(me, 2));
    }

    /** All lines to the database but one are taken meanwhile. */
    private void withOneLine(Runnable what) throws Exception {
        List<Connection> taken = new ArrayList<>();
        try {
            for (int i = lines.unwrap(HikariDataSource.class).getMaximumPoolSize(); i > 1; i--) {
                taken.add(lines.getConnection());
            }
            what.run();
        } finally {
            for (Connection c : taken) {
                c.close();
            }
        }
    }

    static long sum(Player p) {
        long all = 0;
        for (JsonNode n : p.town().get("village").get("warLoot")) {
            all += n.asLong();
        }
        return all;
    }

    /** Nobody waits for ever: after a while barbarians take the other side, and they fight back. */
    @Test
    void barbariansFillIn() {
        List<Player> us = alliance(5);
        ok(membership(us.get(0), "search", "count", 5));
        clock.forward(settings.war().fallbackMs());
        assertTrue(wars.pairOne());
        assertNotNull(us.get(0).get("/v1/war/1").body().get("layout").get(0));
        JsonNode sides = us.get(0).get("/v1/war").body().get("sides"); // every phone says the names of barbarians in its own language, and nobody else's
        assertTrue(content.alliances.bands.stream().anyMatch(b -> sides.get(1).get("name").asText().equals(Wars.WILD + b.name)), sides.get(1).get("name").asText());
        sides.get(1).get("spots").forEach(s -> assertTrue(s.get("name").asText().startsWith(Wars.WILD)));
        assertFalse(sides.get(0).toString().contains(Wars.WILD));
        assertTrue(us.get(0).get("/v1/alliance/news").body().findValuesAsText("other").contains(sides.get(1).get("name").asText()));
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        assertFalse(wars.barbarianAttack(), "the day has only begun");
        clock.forward(settings.war().battleMs() / 2);
        all(wars::barbarianAttack);
        JsonNode half = us.get(0).get("/v1/war").body();
        assertEquals(5, half.get("attacks").size(), "half of the ten attacks");
        fight(us.get(0), 1);
        clock.now = half.get("until").asLong() - 1;
        all(wars::barbarianAttack);
        clock.forward(1);
        all(wars::endOne);
        all(wars::payOne);
        JsonNode war = us.get(0).get("/v1/war").body();
        assertEquals("over", war.get("state").asText());
        assertEquals(11, war.get("attacks").size());
        java.util.Set<String> pairs = new java.util.HashSet<>();
        for (JsonNode a : war.get("attacks")) {
            assertTrue(pairs.add(a.get("side") + ":" + a.get("place") + ":" + a.get("target")), "nobody attacks the same base twice");
        }
        for (JsonNode a : war.get("attacks")) {
            Reply seen = us.get(4).get("/v1/battles/" + a.get("battleId").asLong() + "/replay");
            ok(seen);
            assertEquals(war.get("sides").get(a.get("side").asInt()).get("spots").get(a.get("place").asInt() - 1).get("name").asText(), seen.body().get("attacker").asText());
        }
    }

    @Test
    void whoLeavesFightsNoMore() {
        List<Player> us = alliance(5);
        ok(membership(us.get(0), "search", "count", 5));
        clock.forward(settings.war().fallbackMs());
        all(wars::pairOne);
        clock.forward(settings.war().planningMs());
        all(wars::beginOne);
        ok(membership(us.get(4), "leave"));
        assertEquals("NOT_IN_WAR", attack(us.get(4), 1).code());
        for (int i = 0; i < 4; i++) {
            ok(membership(us.get(i), "leave"));
        }
        clock.forward(settings.war().battleMs());
        all(wars::endOne);
        all(wars::payOne);
        assertEquals(0, db.sql("SELECT COUNT(*) FROM war WHERE state <> 'over' AND planning_until < ?").param(clock.now).query(Integer.class).single());
    }

    /** Friends do not find each other when they look for a raid. */
    @Test
    void alliesAreNoTargets() {
        List<Player> us = alliance(2);
        for (Player p : us) {
            p.edit(h -> {
                h.rating = 90_000;
                h.village.resources.put("gold", 100_000L);
            });
        }
        clock.forward(600_000);
        assertEquals("barbarian", us.get(0).offer("").get("kind").asText());
        ok(membership(us.get(1), "leave"));
        clock.forward(600_000);
        assertEquals("raid", us.get(0).offer("").get("kind").asText());
    }

    /** A raid that is won is worth more the higher the league. */
    @Test
    void leaguesPayForVictories() {
        int top = content.leagues.get(content.leagues.size() - 1).rating;
        Player[] r = rivals(top + 60_000);
        JsonNode offer = r[0].offer("");
        long id = offer.get("battleId").asLong();
        ok(r[0].post("/v1/battles/" + id + "/start", null));
        clock.forward(150_000);
        JsonNode outcome = r[0].post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, assault(recordOf(offer)), null)).body().get("outcome");
        assertEquals(content.rules.mostStars(), outcome.get("result").get("stars").asInt());
        assertTrue(outcome.get("bonus").size() > 0);
    }
}
