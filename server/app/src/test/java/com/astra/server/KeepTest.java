package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    /** Battles of a World War that is still being fought are never in danger. */
    @Test
    void nothingIsKeptForLessThanAWeek() {
        assertEquals(7, new AstraServer.Settings(0, false, 0, 0, 0, 0, 0, 0, true, 1, true, "", null, null, null, null).keepDays());
        assertEquals(30, settings.keepDays());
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
