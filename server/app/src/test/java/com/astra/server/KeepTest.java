package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What is kept leaves again one day, and nothing before its time. */
class KeepTest extends OnServer {
    private static final long DAY = 24 * 3_600_000L;

    @Autowired AstraServer.Settings settings;
    @Autowired Wars wars;
    @Autowired Live live;
    @Autowired Letters letters;
    @Autowired Alliances alliances;

    private int count(String what, Object... params) {
        return db.sql("SELECT COUNT(*) FROM " + what).params(params).query(Integer.class).single();
    }

    @Test
    void listsArePackedOnlyWhenItPays() {
        for (String text : List.of("[]", "[" + "1,".repeat(98) + "1]", "[" + "1,".repeat(99) + "1]", "[" + "\"é\",".repeat(9_000) + "1]")) {
            byte[] kept = Packed.keepList(text);
            assertEquals(text, Packed.list(kept));
            byte[] plain = text.getBytes(StandardCharsets.UTF_8);
            if (plain.length < 200) {
                assertArrayEquals(plain, kept);
            } else {
                assertTrue(kept.length < plain.length / 2);
            }
        }
    }

    /** A row whose first bytes are damaged says any length: it must not cost the server its memory. */
    @Test
    void aDamagedTextAsksForNoMemory() {
        byte[] kept = Packed.pack("Astra ".repeat(50_000).getBytes(StandardCharsets.UTF_8));
        assertEquals(300_000, Packed.unpack(kept).length);
        for (int first : new int[] {0x7F, 0xFF, 0x40}) {
            byte[] damaged = kept.clone();
            damaged[3] = (byte) first;
            assertTrue(assertThrows(IllegalStateException.class, () -> Packed.unpack(damaged)).getMessage().contains("cannot have"));
        }
    }

    /** Battles of a World War that is still being fought are never in danger. */
    @Test
    void nothingIsKeptForLessThanAWeek() {
        assertEquals(7, new AstraServer.Settings(0, false, 0, 0, 0, 0, 0, 0, true, 1, true, "", null, null, null, null).keepDays());
        assertEquals(30, settings.keepDays());
    }

    /** The cleaning takes what is too old and never waits for an offer that is still good: whoever begins that battle just now has it in their hands. */
    @Test
    void cleaningStaysOutOfTheWay() throws Exception {
        Player slow = new Player();
        slow.greatArmy();
        long old = offer(slow).get("battleId").asLong();
        clock.forward(4_000_000);
        Player quick = new Player();
        quick.greatArmy();
        long good = offer(quick).get("battleId").asLong();
        db.sql("UPDATE battle SET deadline = ? WHERE id = ?").params(clock.now - 700_000, old).update();
        tx.executeWithoutResult(s -> {
            db.sql("SELECT id FROM battle WHERE id = ? FOR UPDATE").param(good).query(Long.class).single();
            CompletableFuture.runAsync(battles::tidy).orTimeout(10, TimeUnit.SECONDS).join();
        });
        assertEquals(0, count("battle WHERE id = ?", old));
        assertEquals(1, count("battle WHERE id = ?", good));
    }

    /** Another server has just begun to delete the same battles: this one holds nothing while it waits, and finds nothing left. */
    @Test
    void severalServersCleanAtOnce() {
        Player me = new Player();
        me.greatArmy();
        long old = offer(me).get("battleId").asLong();
        db.sql("UPDATE battle SET state = 'settled', settled_at = ? WHERE id = ?").params(clock.now - 31 * DAY, old).update();
        CompletableFuture<Void> later = tx.execute(s -> {
            db.sql("SELECT id FROM battle WHERE id = ? FOR UPDATE").param(old).query(Long.class).single();
            CompletableFuture<Void> it = CompletableFuture.runAsync(() -> all(battles::tidyOld));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> it.get(1, TimeUnit.SECONDS));
            db.sql("DELETE FROM battle WHERE id = ?").param(old).update();
            return it;
        });
        later.orTimeout(10, TimeUnit.SECONDS).join();
        assertEquals(0, count("battle WHERE id = ?", old));
    }

    /** Medals are added up while somebody comes or leaves: both take the alliance first and the note after it. */
    @Test
    void medalsAreAddedUpWhileSomebodyComes() {
        Player leader = alliance(1).get(0);
        long alliance = db.sql("SELECT alliance_id FROM alliance_member WHERE account_id = ?").param(leader.id).query(Long.class).single();
        Alliances.note(db, List.of(alliance));
        CompletableFuture<Void> sums = tx.execute(s -> {
            db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(alliance).query(Long.class).single();
            CompletableFuture<Void> all = CompletableFuture.runAsync(() -> {
                while (alliances.addUpOne()) {
                    // one more
                }
            });
            try {
                all.get(1, TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                // it waits for the alliance
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            Alliances.note(db, List.of(alliance));
            return all;
        });
        sums.orTimeout(10, TimeUnit.SECONDS).join();
        while (alliances.addUpOne()) {
            // what was noted at the end
        }
        assertEquals(0, count("medal_note"));
    }

    /** A battle can be watched for thirty days, orders and all. Then it leaves, and with it what was booked. */
    @Test
    void battlesLeaveAfterThirtyDays() {
        Player me = new Player();
        me.greatArmy();
        JsonNode offer = offer(me);
        List<Order> orders = new ArrayList<>(assault(start(me, offer)));
        Order last = orders.get(orders.size() - 1);
        for (int i = 1; i <= 30; i++) {
            orders.add(new Order(last.tick + i, Order.RALLY, 0, 5_000 + i, 5_000));
        }
        long id = offer.get("battleId").asLong();
        clock.forward(190_000);
        Reply done = me.post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, orders, null));
        ok(done);
        String hash = done.body().get("outcome").get("result").get("hash").asText();
        assertEquals(0, db.sql("SELECT ORD(SUBSTRING(orders, 4, 1)) FROM battle WHERE id = ?").param(id).query(Integer.class).single(), "packed");
        towns.book(me.id, id, "loot", Map.of("food", 5L, "gold", 0L), 1, clock.now);
        assertEquals("{\"food\": 5}", db.sql("SELECT amounts FROM ledger WHERE battle_id = ? ORDER BY id DESC LIMIT 1").param(id).query(String.class).single());

        clock.forward(30 * DAY - 60_000);
        while (battles.tidyOld() || battles.tidyBooks()) {
            // what other tests have left
        }
        assertEquals(hash, again(me, id).hash);
        assertTrue(count("ledger WHERE battle_id = ?", id) > 0);
        clock.forward(120_000);
        battles.tidyOld();
        battles.tidyBooks();
        assertEquals(404, me.get("/v1/battles/" + id + "/replay").status());
        assertEquals(0, count("battle WHERE id = ?", id));
        assertEquals(0, count("ledger WHERE battle_id = ?", id));
        assertFalse(battles.tidyOld());
        assertFalse(battles.tidyBooks());
    }

    /** A replay that was shown to the alliance late does not stand on its board for longer than it can be watched. */
    @Test
    void whatStandsAboutAReplayLeavesWithIt() {
        List<Player> us = alliance(2);
        Player me = us.get(0);
        long[] ids = new long[2];
        for (int i = 0; i < 2; i++) {
            me.greatArmy();
            JsonNode offer = offer(me);
            List<Order> orders = assault(start(me, offer));
            clock.forward(190_000);
            ids[i] = offer.get("battleId").asLong();
            ok(me.post("/v1/battles/" + ids[i] + "/finish", new Api.OrderBatch(0, orders, null)));
            clock.forward(i == 0 ? 25 * DAY : 3_600_000);
            ok(membership(me, "share", "target", ids[i]));
            clock.forward(3_600_000);
        }
        ok(membership(me, "chat", "name", "Look at that")); // its number stands where that of a battle would
        clock.forward(5 * DAY);
        all(battles::tidyOld);
        List<Long> left = new ArrayList<>();
        board(us.get(1)).forEach(n -> {
            if (n.get("kind").asText().equals("replay")) {
                left.add(n.get("n").asLong());
            }
        });
        assertEquals(List.of(ids[1]), left);
        assertEquals(404, us.get(1).get("/v1/battles/" + ids[0] + "/replay").status());
        assertEquals(200, us.get(1).get("/v1/battles/" + ids[1] + "/replay").status());
        assertEquals("chat", board(us.get(1)).get(0).get("kind").asText());
    }

    private JsonNode offer(Player p) {
        Reply r = p.post("/v1/battles", Map.of("requestId", java.util.UUID.randomUUID().toString(), "mission", "fertile-crescent"));
        ok(r);
        return r.body();
    }

    /** A war stays until the last of its fighters has what it brought. */
    @Test
    void warsLeaveOnceTheyArePaid() {
        Player me = new Player();
        long war = 990_001;
        db.sql("INSERT INTO war (id, size, state, created_at, planning_until, battle_until, over_at) VALUES (?, 1, 'over', 0, 0, 0, ?)").params(war, clock.now).update();
        db.sql("INSERT INTO war_side (war_id, side, name, emblem, level, glory) VALUES (?, 0, 'We', 1, 1, 0)").param(war).update();
        db.sql("INSERT INTO war_member (war_id, side, place, account_id, name, era, nation, layout) VALUES (?, 0, 1, ?, 'I', 4, 'rome', '[]')").params(war, me.id).update();
        clock.forward(32 * DAY);
        all(wars::tidyOne);
        assertEquals(1, count("war WHERE id = ?", war));
        db.sql("UPDATE war_member SET paid = TRUE WHERE war_id = ?").param(war).update();
        all(wars::tidyOne);
        assertEquals(0, count("war WHERE id = ?", war));
        assertEquals(0, count("war_member WHERE war_id = ?", war));
    }

    /** What everybody has a line in leaves in portions, so that nobody waits for it. */
    @Test
    void eventsAndLettersLeaveInPortions() {
        long first = 5_000_000;
        db.sql("INSERT INTO account (id, name, secret_hash, created_at) WITH RECURSIVE n (i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 999)"
                + " SELECT ? + i, CONCAT('Keep ', i), REPEAT('x', 32), 0 FROM n").param(first).update();
        for (int more = 1_000; more < 4_500; more += 1_000) {
            db.sql("INSERT INTO account (id, name, secret_hash, created_at) SELECT id + ?, CONCAT('Keep ', id + ?), secret_hash, 0 FROM account WHERE id BETWEEN ? AND ?")
                    .params(more, more, first, first + 999).update();
        }
        long until = clock.now + DAY;
        db.sql("INSERT INTO live_event (id, lane, turn, event, starts_at, ends_at, claim_until) VALUES (770001, 9, 1, ?, 0, 0, ?)").params(content.events.list.get(0).id, until).update();
        db.sql("INSERT INTO live_player (event_id, account_id, era, pool) SELECT 770001, id, 4, 1 FROM account WHERE id >= ?").param(first).update();
        db.sql("INSERT INTO letter (id, reader, words, from_at, until_at) VALUES (770001, 'nobody', '{}', 0, ?)").param(until).update();
        db.sql("INSERT INTO letter_done (letter_id, account_id, at) SELECT 770001, id, 0 FROM account WHERE id >= ?").param(first).update();
        int players = count("live_player WHERE event_id = 770001");
        assertEquals(5_000, players);

        clock.now = until + 30 * DAY;
        all(live::tidyOne);
        all(() -> letters.tidyOne(clock.now));
        assertEquals(players, count("live_player WHERE event_id = 770001"), "not before its time");
        assertEquals(players, count("letter_done WHERE letter_id = 770001"));
        clock.forward(1);
        assertTrue(live.tidyOne());
        assertEquals(players - 2_000, count("live_player WHERE event_id = 770001"));
        assertTrue(letters.tidyOne(clock.now));
        assertEquals(players - 2_000, count("letter_done WHERE letter_id = 770001"));
        all(live::tidyOne);
        all(() -> letters.tidyOne(clock.now));
        assertEquals(0, count("live_player WHERE event_id = 770001") + count("live_event WHERE id = 770001"));
        assertEquals(0, count("letter_done WHERE letter_id = 770001") + count("letter WHERE id = 770001"));
        db.sql("DELETE FROM account WHERE id >= ?").param(first).update();
    }

    /** Whoever has applied and was never answered can do it again. */
    @Test
    void applicationsLeaveAfterThirtyDays() {
        Player leader = alliance(1).get(0);
        ok(membership(leader, "edit", "doors", "ask"));
        long id = leader.town().get("membership").get("id").asLong();
        Player p = lord();
        membership(p, "join", "target", id);
        clock.forward(29 * DAY);
        alliances.tidy(clock.now);
        assertEquals(1, count("alliance_ask WHERE account_id = ?", p.id));
        clock.forward(2 * DAY);
        alliances.tidy(clock.now);
        assertEquals(0, count("alliance_ask WHERE account_id = ?", p.id));
        membership(p, "join", "target", id);
        assertEquals(1, count("alliance_ask WHERE account_id = ?", p.id));
    }

    @Test
    void newsLeaveAfterThirtyDays() {
        Player me = alliance(1).get(0);
        assertTrue(board(me).size() > 0);
        clock.forward(29 * DAY);
        alliances.tidy(clock.now);
        assertTrue(count("alliance_news n JOIN alliance_member m ON m.alliance_id = n.alliance_id WHERE m.account_id = ?", me.id) > 0);
        clock.forward(2 * DAY);
        alliances.tidy(clock.now);
        assertEquals(0, count("alliance_news n JOIN alliance_member m ON m.alliance_id = n.alliance_id WHERE m.account_id = ?", me.id));
    }
}
