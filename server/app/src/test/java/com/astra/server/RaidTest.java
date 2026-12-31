package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Barbarians;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** What an attack on another player takes, costs, and brings to whoever holds out; treaties; and battles among friends, which do none of it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "astra.sweep-ms=3600000")
@Import(OnServer.Setup.class)
class RaidTest extends OnServer {
    private static final long HOUR = 3_600_000L;
    private static int ratings = 200_000;

    @Autowired RecordBuilder records;

    /** Two whom nobody else finds. */
    Player[] duel() {
        return rivals(ratings += 5_000);
    }

    Reply ask(Player p, Object... more) {
        Map<String, Object> q = new java.util.HashMap<>(Map.of("requestId", UUID.randomUUID().toString(), "mission", ""));
        for (int i = 0; i < more.length; i += 2) {
            q.put((String) more[i], more[i + 1]);
        }
        return p.post("/v1/battles", q);
    }

    JsonNode offered(Player p, Object... more) {
        Reply r = ask(p, more);
        ok(r);
        return r.body();
    }

    /** From the start to the result, with these orders. */
    JsonNode finish(Player p, JsonNode offer, List<Order> orders) {
        clock.forward(190_000);
        Reply r = p.post("/v1/battles/" + offer.get("battleId").asLong() + "/finish", new Api.OrderBatch(0, orders, null));
        ok(r);
        return r.body();
    }

    long hidden(Player p, String column) {
        return db.sql("SELECT " + column + " FROM village WHERE account_id = ?").param(p.id).query(Long.class).single();
    }

    static JsonNode log(Player p) {
        Reply r = p.get("/v1/battles");
        ok(r);
        return r.body();
    }

    String claim(Player p, long battle) {
        Reply r = p.post("/v1/battles/" + battle + "/award", null);
        return r.status() == 200 ? "OK" : r.code();
    }

    // ------------------------------------------------------------------ what a search costs

    /** Crowns can make up for the gold that is missing for a search, if the player has said yes to them. Both are taken in one step, or nothing. */
    /** Whoever looks for an opponent has nothing to do with what others are looking at, not even for a moment. */
    @Test
    void aSearchDoesNotWaitForTheOffersOfOthers() {
        Player[] some = new Player[4];
        for (int i = 0; i < some.length; i++) {
            some[i] = rivals(1_000 + 500 * i)[0];
            some[i].offer("");
        }
        Player me = some[0];
        List<Long> others = db.sql("SELECT id FROM battle WHERE state = 'offered' AND attacker_id <> ?").param(me.id).query(Long.class).list();
        assertTrue(others.size() >= 3);
        try {
            attackersIndexes("INVISIBLE"); // which way MySQL takes depends on its statistics: here it is always the one along the states
            tx.executeWithoutResult(t -> {
                db.sql("SELECT id FROM battle WHERE id IN (:ids) FOR UPDATE").param("ids", others).query(Long.class).list();
                java.util.concurrent.CompletableFuture.supplyAsync(() -> Battles.dropOffers(db, me.id, true, 0)).orTimeout(4, java.util.concurrent.TimeUnit.SECONDS).join();
            });
        } finally {
            attackersIndexes("VISIBLE");
        }
    }

    private void attackersIndexes(String seen) {
        db.sql("ALTER TABLE battle ALTER INDEX ix_battle_attacker " + seen + ", ALTER INDEX uq_battle_request " + seen).update();
    }

    @Test
    void crownsMakeUpForTheGoldOfASearch() {
        Player p = duel()[0];
        long fee = content.rules.searchCost.get(rules.era(p.village()) - 1);
        p.edit(h -> {
            h.village.resources.put("gold", fee - 40);
            h.village.resources.put("crowns", 0L);
        });
        long price = rules.haste.worth(p.village(), Map.of("gold", 40L));
        assertEquals("NOT_ENOUGH", ask(p, "crowns", price).code(), "there are none");
        p.edit(h -> {
            h.village.resources.put("crowns", 50L);
            h.shieldUntil = clock.now + HOUR;
        });
        assertEquals("NOT_ENOUGH", ask(p, "breakTreaty", true).code(), "nobody has said yes to it");
        assertEquals("TREATY_RUNS", ask(p, "crowns", price).code());
        assertEquals(List.of(fee - 40, 50L), List.of(p.village().amount("gold"), p.village().amount("crowns")));
        ok(ask(p, "crowns", price, "breakTreaty", true));
        assertEquals(List.of(0L, 50 - price), List.of(p.village().amount("gold"), p.village().amount("crowns")));
        assertEquals(List.of("top-up {\"gold\": 40, \"crowns\": " + -price + "}", "search {\"gold\": " + -fee + "}"),
                db.sql("SELECT CONCAT(reason, ' ', amounts) FROM ledger WHERE account_id = ? ORDER BY id").param(p.id).query(String.class).list());
    }

    // ------------------------------------------------------------------ treaties

    /** Whoever attacks gives up the own peace, but is asked first, and strikes harder for what was left of it. */
    @Test
    void aTreatyEndsOnlyIfThatIsMeant() {
        Player me = duel()[0];
        long until = clock.now + 5 * HOUR;
        me.edit(h -> h.shieldUntil = until);
        long gold = me.village().amount("gold");
        assertEquals("TREATY_RUNS", ask(me).code());
        assertEquals(gold, me.village().amount("gold"), "asking costs nothing");
        assertEquals(until, me.town().get("shieldUntil").asLong());

        JsonNode offer = offered(me, "breakTreaty", true);
        assertEquals("raid", offer.get("kind").asText());
        assertTrue(offer.get("bonus").get("food").asLong() > 0, "what five stars would add");
        assertTrue(me.town().get("shieldUntil").asLong() <= clock.now);
        int harder = 5 * 60 / content.rules.raid.brokenMinutes;
        assertEquals(harder, me.village().broken);
        BattleRecord record = start(me, offer);
        int plain = content.unit("soldier").at(6).damage;
        assertEquals(VillageRules.portion(plain, 100 + harder), record.unitStats.get(0).damage);
        finish(me, offer, assault(record));
        assertEquals(0, me.village().broken, "for one battle only");

        // a long treaty is worth no more than so much
        me.army();
        me.edit(h -> h.shieldUntil = clock.now + 200 * HOUR);
        offered(me, "breakTreaty", true);
        assertEquals(content.rules.raid.brokenMost, me.village().broken);
    }

    /** Nobody signs a treaty in peace, neither for Crowns nor with an item, and not two at once. */
    @Test
    void noTreatyInPeace() {
        Player p = new Player();
        p.raider();
        p.edit(h -> {
            h.village.resources.put("crowns", 1_000L);
            h.village.bag.put("p-short", 1);
        });
        assertEquals("TREATY_RUNS", p.act(p.action("treaty", "", 0, 0, 0, 1), p.action("treaty", "", 0, 1, 0, 1)), "the second of two at once");
        long crowns = p.village().amount("crowns");
        assertEquals(1_000 - content.haste.treaties.get(0).crowns, crowns, "paid once");
        assertEquals(clock.now + content.haste.treaties.get(0).days * 24 * HOUR, p.town().get("shieldUntil").asLong());
        assertEquals("TREATY_RUNS", p.act(p.action("use", "p-short", 0, 0, 0, 1)));
        assertEquals(1, p.village().bag.get("p-short"));
        assertEquals(crowns, p.village().amount("crowns"));
    }

    /** The Eiffel Tower starts one as well, for nothing. Not while there is peace that the town knows of, but a hidden one gives way to it. When it did so stays with the town. */
    @Test
    void theEiffelTowerBringsPeace() {
        Player p = new Player();
        p.raider();
        p.edit(h -> {
            h.village.nation = "japan";
            house(h.village, "eiffeltower", 5);
            h.shieldUntil = clock.now + HOUR;
        });
        int tower = p.village().buildings.stream().filter(b -> b.type.equals("eiffeltower")).findFirst().orElseThrow().id;
        assertEquals("TREATY_RUNS", p.act(p.action("treaty", "", tower, 0, 0, 1)));
        p.edit(h -> h.quiet = true);
        assertEquals("OK", p.act(p.action("treaty", "", tower, 0, 0, 1)));
        assertEquals(clock.now + 15 * HOUR, p.town().get("shieldUntil").asLong(), "twelve hours, and a quarter more for a nation of long treaties");
        assertEquals(0, hidden(p, "quiet"));
        assertEquals(clock.now, p.village().towerAt);
        clock.forward(7 * 24 * HOUR - 1);
        assertEquals(0, Math.max(0, p.town().get("shieldUntil").asLong() - clock.now));
        assertEquals("NOT_DONE", p.act(p.action("treaty", "", tower, 0, 0, 1)));
        clock.forward(1);
        assertEquals("OK", p.act(p.action("treaty", "", tower, 0, 0, 1)));
    }

    /** Who has suffered, but not enough for a real peace, is left alone for a while and is not told of it. */
    @Test
    void aHiddenPeace() {
        Player[] r = duel();
        Player d = r[1];
        d.edit(h -> {
            for (int i = 0; i < 6; i++) {
                house(h.village, "house", 1);
                house(h.village, "tower", 4);
            }
        });
        JsonNode offer = offered(r[0]);
        BattleRecord record = start(r[0], offer);
        List<Order> orders = null;
        BattleResult weak = null;
        for (int n = 1; n < 20 && (weak == null || weak.percent <= content.rules.raid.quietPercent); n++) {
            orders = assault(record).subList(0, n);
            weak = Battle.run(record, orders);
        }
        assertTrue(weak.percent > content.rules.raid.quietPercent && weak.percent < 50 && !weak.coreFelled, "the test needs a weak attack: " + weak.percent);
        finish(r[0], offer, orders);
        assertEquals(0, d.town().get("shieldUntil").asLong(), "not told");
        assertEquals(clock.now + content.rules.raid.quietHours * HOUR, hidden(d, "shield_until"));
        assertEquals(1, hidden(d, "quiet"));
        clock.forward(600_000);
        Player other = new Player();
        other.army();
        other.raider();
        int rating = d.town().get("rating").asInt();
        other.edit(h -> h.rating = rating);
        clock.forward(600_000);
        r[0].town(); // online, so nobody finds this one either
        assertEquals("barbarian", offered(other).get("kind").asText(), "but nobody finds the town");

        // it stands in the way of nothing
        d.army();
        d.edit(h -> h.village.bag.put("p-short", 1));
        assertEquals("OK", d.act(d.action("use", "p-short", 0, 0, 0, 1)));
        assertEquals(clock.now + 12 * HOUR, d.town().get("shieldUntil").asLong(), "a treaty takes its place");
        d.edit(h -> {
            h.shieldUntil = clock.now + HOUR;
            h.quiet = true;
        });
        offered(d);
        assertEquals(0, d.village().broken, "and nobody is thanked for its end");
        assertEquals(0, hidden(d, "quiet"));
    }

    /** From the Bronze Age on a town can be attacked: it begins with some days of peace. */
    @Test
    void peaceForNewcomers() {
        Player p = new Player();
        assertEquals(0, p.town().get("shieldUntil").asLong(), "nobody attacks a town of the Stone Age anyway");
        p.edit(h -> {
            Village.Building core = h.village.buildings.get(0);
            core.level = 2;
            core.job = new Village.Job();
            core.job.startedAt = clock.now - 1_000;
            core.job.endsAt = clock.now + 5_000;
        });
        clock.forward(60_000);
        assertEquals(clock.now + content.rules.raid.newcomerHours * HOUR, p.town().get("shieldUntil").asLong());
        assertEquals(3, p.village().buildings.get(0).level);
    }

    // ------------------------------------------------------------------ what is taken

    /** Half of what waits outside, and trade goods, for whoever tears down where they are. */
    @Test
    void harvestAndTradeGoods() {
        Player[] r = duel();
        Player d = r[1];
        String good = content.currencies.stream().filter(c -> c.good).findFirst().orElseThrow().id;
        d.edit(h -> {
            house(h.village, "farm", 3);
            h.village.buildings.get(h.village.buildings.size() - 1).since = clock.now - 2 * HOUR;
            house(h.village, "storehouse", 1);
            h.village.resources.put(good, 20L);
        });
        Village.Boost blessing = new Village.Boost();
        blessing.item = "b-loot";
        blessing.uses = 1;
        r[0].edit(h -> {
            house(h.village, "mill", 10); // room for what is won
            h.village.nation = "england";
            h.village.learned.put("tech-exaltedbenefactions", 2); // a better blessing: 10.4 percent
            h.village.boosts.add(blessing);
        });
        Village before = d.village();
        clock.forward(600_000);
        r[0].greatArmy();
        JsonNode offer = offered(r[0]);
        BattleRecord record = start(r[0], offer);
        Village town = json.convertValue(json.valueToTree(before), Village.class);
        Village.Building farm = town.buildings.stream().filter(b -> b.type.equals("farm")).findFirst().orElseThrow();
        long waiting = rules.waiting(town, farm, clock.now);
        assertTrue(waiting > 100, "the test needs a harvest");
        JsonNode done = finish(r[0], offer, assault(record)).get("outcome");
        assertEquals(100, done.get("result").get("percent").asInt());
        long share = before.amount("food") * content.rules.raid.shareOf("food", 3) / 100;
        assertEquals(share + waiting / 2, done.get("stolen").get("food").asLong(), 1);
        assertEquals(done.get("stolen").get("food"), done.get("result").get("loot").get(0));
        assertEquals(done.get("stolen").get("food"), done.get("banked").get("food"), "there was room for it");
        assertEquals(20 * content.rules.raid.goods / 100, done.get("stolen").get(good).asInt());
        assertEquals(done.get("stolen").get(good).asInt(), done.get("result").get("wares").asInt());
        assertEquals(done.get("stolen").get(good), done.get("banked").get(good));
        long carried = done.get("stolen").get("food").asLong();
        assertTrue(carried * 4 / 1000 > 0, "the test needs more than " + carried);
        assertEquals(offer.get("bonus").get("food").asLong() + carried * (150 + 104) / 1000, done.get("bonus").get("food").asLong(), "every tenth of a percent counts");

        Village after = d.village();
        assertEquals(before.amount("food") - share, after.amount("food"));
        assertEquals(20 - done.get("stolen").get(good).asLong(), after.amount(good));
        long left = rules.waiting(town, farm, clock.now) - waiting / 2;
        assertEquals(left, rules.waiting(after, after.at(farm.id), clock.now), 2, "the other half still waits");
        JsonNode entry = log(d).get(0);
        assertEquals(done.get("stolen"), entry.get("loot"));
        assertEquals(r[0].id, entry.get("rival").asLong());
        assertEquals(d.id, log(r[0]).get(0).get("rival").asLong());
        assertEquals(-20 * content.rules.raid.goods / 100, db.sql("SELECT JSON_EXTRACT(amounts, CONCAT('$.', ?)) FROM ledger WHERE battle_id = ? AND reason = 'raided'")
                .params(good, offer.get("battleId").asLong()).query(Integer.class).single());
    }

    /** Materials that wait in the Manufactory are lost with it, if the attackers win enough stars; they carry off only part of them. */
    @Test
    void theManufactoryIsPlundered() {
        Player[] r = duel();
        Player d = r[1];
        d.edit(h -> {
            house(h.village, "manufactory", 1);
            Village.Line iron = new Village.Line();
            iron.material = "iron";
            iron.since = clock.now - 200 * HOUR;
            h.village.lines.add(iron);
        });
        clock.forward(600_000);
        r[0].greatArmy();
        JsonNode offer = offered(r[0]);
        BattleRecord record = start(r[0], offer);
        long had = r[0].village().amount("iron");
        JsonNode done = finish(r[0], offer, assault(record)).get("outcome");
        assertTrue(done.get("result").get("stars").asInt() >= content.manufactory.lootStars, "the test needs a victory");
        int full = rules.manufactory.full(d.village(), content.material("iron"));
        long gone = (long) full * content.manufactory.batch * content.manufactory.lootLost / 100;
        long won = gone * content.manufactory.lootWon / content.manufactory.lootLost;
        assertEquals(gone, done.get("stolen").get("iron").asLong());
        assertEquals(won, done.get("banked").get("iron").asLong());
        assertEquals(0, done.get("result").get("wares").asInt(), "materials are no trade goods");
        assertEquals(had + won, r[0].village().amount("iron"));
        Village after = d.village();
        assertEquals(full - 1, rules.manufactory.finished(after, after.lines.get(0), clock.now), "the batch from which something is missing is not full");
        assertEquals(done.get("stolen"), log(d).get(0).get("loot"), "the defender reads what is lost");
        assertEquals(won, log(r[0]).get(0).get("loot").get("iron").asLong(), "the attacker what came home");
    }

    /** Whoever is raided by somebody much older loses little, and nobody loses more than so much of a kind. */
    @Test
    void theShareFallsWithTheAge() {
        Player d = duel()[1];
        d.edit(h -> h.village.resources.put("food", 4_000L));
        Village v = d.village();
        assertEquals(List.of(800L, 720L, 400L, 200L, 40L, 40L), List.of(3, 4, 5, 6, 7, 18).stream().map(age -> rules.raidable(v, age).get("food")).toList());
        v.resources.put("food", 90_000_000L);
        assertEquals(content.rules.raid.most.get(2), rules.raidable(v, 3).get("food"));
        assertEquals(content.rules.raid.most.get(2), rules.raidable(v, 1).get("food"), "a younger attacker takes what one of the same age would");
    }

    // ------------------------------------------------------------------ those who defend

    /** Leaders and donated troops come out: a general rests as long as the wounds ask for, and donated troops are used up. */
    @Test
    void whoDefendsAtHome() {
        Player[] r = duel();
        Player d = r[1];
        for (Player p : r) {
            p.edit(h -> h.village.buildings.get(0).level = 7);
        }
        d.edit(h -> {
            h.village.buildings.removeIf(b -> b.level == 0); // a town from before there were ruins: its gate stands where the attackers come from
            house(h.village, "castle", 1);
            house(h.village, "alliancegate", 1);
            Village.General g = new Village.General();
            g.trained = true;
            g.level = 1;
            h.village.generals.put("alexander", g);
            h.village.leader = "alexander";
            h.village.guests.add(ServerTest.guests("archer", 3));
        });
        assertEquals("OK", d.act(d.action("guests", "", 0, 0, 0, 0)));
        assertTrue(d.village().guestsRest);
        assertEquals(List.of("alexander"), records.homeHosts(d.village()).stream().map(h -> h.unit).toList());
        assertEquals("OK", d.act(d.action("guests", "", 0, 0, 0, 1)));
        assertEquals("OK", d.act(d.action("guests", "generals", 0, 0, 0, 0)));
        assertEquals(List.of("archer"), records.homeHosts(d.village()).stream().map(h -> h.unit).toList());
        assertEquals(List.of("alexander", "archer"), records.homeHosts(d.village(), true).stream().map(h -> h.unit).toList(), "a copy of the town has everybody");
        assertEquals("OK", d.act(d.action("guests", "generals", 0, 0, 0, 1)));
        assertEquals(List.of("alexander", "archer"), records.homeHosts(d.village()).stream().map(h -> h.unit).toList());

        clock.forward(600_000);
        r[0].greatArmy();
        JsonNode offer = offered(r[0]);
        BattleRecord record = start(r[0], offer);
        assertTrue(record.unitStats.stream().anyMatch(u -> u.type.equals("alexander")));
        JsonNode done = finish(r[0], offer, assault(record));
        assertEquals(100, done.get("outcome").get("result").get("percent").asInt());
        Village after = d.village();
        assertTrue(after.guests.isEmpty(), "they were all needed");
        assertEquals(clock.now + content.growth.rest.defenceSeconds * 1_000L, after.generals.get("alexander").restUntil, "beaten at home");
        assertTrue(records.homeHosts(after).isEmpty(), "who rests does not defend");
        assertEquals("alexander", after.leader);
    }

    /** Whoever holds out gets something for it, once, and by hand. */
    @Test
    void theDefenceAward() {
        Player[] r = duel();
        Player d = r[1];
        for (Player p : r) {
            p.edit(h -> h.village.buildings.get(0).level = 7);
        }
        d.edit(h -> {
            for (int i = 0; i < 12; i++) {
                house(h.village, "tower", 27);
            }
            h.village.resources.put("crowns", 100L);
            h.village.bag.put("b-storage", 1);
        });
        assertEquals("OK", d.act(d.action("use", "b-storage", 0, 0, 0, 1)));
        r[0].greatArmy();
        r[0].edit(h -> h.village.unitLevels.clear()); // many, but untaught
        clock.forward(600_000);
        JsonNode offer = offered(r[0]);
        long id = offer.get("battleId").asLong();
        BattleRecord record = start(r[0], offer);
        List<Order> orders = new java.util.ArrayList<>();
        for (int i = 0; i < 35; i++) {
            orders.add(new Order(2 + i, Order.DEPLOY, 0, 1000, 10000)); // straight at the towers
        }
        Battle battle = Battle.fought(record, orders);
        assertTrue(battle.beaten() >= content.rules.raid.awards.get(0).beaten && battle.beaten() < content.rules.raid.awards.get(1).beaten, "the test needs a lost attack: " + battle.beaten());
        JsonNode outcome = finish(r[0], offer, orders).get("outcome");
        assertEquals(0, outcome.get("result").get("stars").asInt());
        JsonNode town = d.town();
        assertEquals(1, town.get("newRaids").asInt());
        JsonNode entry = log(d).get(0);
        assertEquals(content.rules.raid.awards.get(0).crowns, entry.get("award").get("crowns").asInt(), "more than thirty beaten");
        assertFalse(entry.get("claimed").asBoolean());
        assertTrue(log(r[0]).get(0).get("award").isNull(), "nobody else hears of it");
        assertEquals("NOTHING_THERE", claim(r[0], id));
        assertEquals("NOTHING_THERE", claim(new Player(), id));
        assertEquals("OK", claim(d, id));
        assertEquals("OK", claim(d, id));
        assertEquals(100 + content.rules.raid.awards.get(0).crowns, d.village().amount("crowns"), "once");
        assertTrue(log(d).get(0).get("claimed").asBoolean());

        // with the Storage Blessing a quarter of what was stolen comes back
        r[0].greatArmy();
        r[0].edit(h -> h.rating = d.town().get("rating").asInt());
        d.edit(h -> {
            h.village.buildings.removeIf(b -> b.type.equals("tower"));
            h.shieldUntil = 0;
            h.quiet = false;
            h.village.resources.put("food", 10_000L);
        });
        assertEquals(1, d.village().boosts.size(), "an attack that destroys next to nothing does not use it up");
        clock.forward(13 * HOUR);
        offer = offered(r[0]);
        assertEquals("raid", offer.get("kind").asText());
        outcome = finish(r[0], offer, assault(start(r[0], offer))).get("outcome");
        long stolen = outcome.get("stolen").get("food").asLong();
        assertTrue(stolen > 1_000);
        assertEquals(stolen / 4, log(d).get(0).get("award").get("food").asLong());
        d.edit(h -> h.village.resources.put("food", 0L)); // what does not fit into the stores is lost
        assertEquals("OK", claim(d, offer.get("battleId").asLong()));
        assertEquals(stolen / 4, d.village().amount("food"));
    }

    /** A Strike against a copy of the town that wins nothing brings Crowns, once a day; of all others the town hears nothing. */
    @Test
    void theStrikeDefence() {
        Player d = new Player();
        d.edit(h -> h.village.buildings.get(0).level = 12);
        Player me = new Player();
        me.edit(h -> h.village.buildings.get(0).level = 12); // nobody else in this class has come so far
        me.army();
        List<Order> alone = List.of(new Order(1, Order.DEPLOY, 0, 500, 500));
        long before = d.village().amount("crowns");
        for (int i = 0; i < 2; i++) {
            JsonNode offer = offered(me, "strike", true);
            long id = offer.get("battleId").asLong();
            assertEquals(d.town().get("name"), offer.get("opponent"));
            start(me, offer);
            assertEquals(0, finish(me, offer, alone).get("outcome").get("result").get("stars").asInt());
            assertEquals(1, log(d).size(), "once a day");
            assertEquals(i == 0 ? 200 : 404, d.get("/v1/battles/" + id + "/replay").status());
            assertEquals(i == 0 ? "OK" : "NOTHING_THERE", claim(d, id));
        }
        db.sql("UPDATE battle SET outcome = JSON_SET(outcome, '$.result.loot[0]', 700) WHERE host_id = ?").param(d.id).update(); // as if somebody had got into a Farm of the copy
        JsonNode entry = log(d).get(0);
        assertEquals("strike", entry.get("kind").asText());
        assertEquals(0, entry.get("loot").size(), "nobody has taken anything from this town");
        assertFalse(entry.get("attacking").asBoolean());
        assertFalse(entry.get("revenge").asBoolean(), "nothing was lost");
        assertEquals(content.daily.strikes.perfect, entry.get("award").get("crowns").asInt());
        assertEquals(before + content.daily.strikes.perfect, d.village().amount("crowns"));
        assertEquals(1_000, d.town().get("rating").asInt());
    }

    @Test
    void koreansGetBackAPartOfWhatWasStolen() {
        Player[] r = duel();
        r[1].edit(h -> {
            h.village.nation = "korea";
            h.village.resources.put("food", 10_000L);
        });
        JsonNode offer = offered(r[0]);
        assertEquals("raid", offer.get("kind").asText());
        long stolen = finish(r[0], offer, assault(start(r[0], offer))).get("outcome").get("stolen").get("food").asLong();
        assertTrue(stolen > 1_000);
        assertEquals(stolen / 10, log(r[1]).get(0).get("award").get("food").asLong());
        r[1].edit(h -> h.village.resources.put("food", 0L));
        assertEquals("OK", claim(r[1], offer.get("battleId").asLong()));
        assertEquals(stolen / 10, r[1].village().amount("food"));
    }

    /** Whoever tears down all that defends a town brings home who is left, whether that was a victory or not. Those who never went have not come home from anywhere. */
    @Test
    void survivorsCountWithoutAVictory() {
        Player[] r = duel();
        r[1].edit(h -> {
            house(h.village, "tower", 1);
            for (int i = 0; i < 8; i++) {
                house(h.village, "house", 1);
            }
        });
        JsonNode offer = offered(r[0]);
        assertEquals("raid", offer.get("kind").asText());
        BattleRecord record = start(r[0], offer);
        int stay = 4;
        List<Order> orders = new java.util.ArrayList<>();
        com.astra.sim.BattleResult result = null;
        for (int end = 20; end < 1_000 && (result == null || !result.defencesDown); end += 5) { // called off as soon as the tower has fallen
            orders.clear();
            for (int i = 0; i < record.army.get(0).count - stay; i++) {
                orders.add(new Order(2 + i, Order.DEPLOY, 0, 1000, 10000 + i * 100));
            }
            orders.add(new Order(end, Order.RETREAT, 0, 0, 0));
            result = Battle.run(record, orders);
        }
        assertTrue(result.defencesDown && result.stars == 0, "the test needs a town without defences that has not lost: " + result.stars);
        int home = result.returning[0] - stay;
        assertTrue(home > 0);
        assertEquals(0, finish(r[0], offer, orders).get("outcome").get("result").get("stars").asInt());
        assertEquals((long) home, r[0].village().stats.get("survivors"));
    }

    /** A battle that is settled late does not open the gates while somebody else is attacking. */
    @Test
    void aLateBattleFreesNobodyElse() {
        Player[] r = duel();
        JsonNode offer = offered(r[0]);
        BattleRecord record = start(r[0], offer);
        long later = clock.now + 600_000;
        r[1].edit(h -> {
            h.heldBy = r[1].id + 1_000_000;
            h.raidedUntil = later;
        });
        finish(r[0], offer, assault(record));
        assertEquals(later, hidden(r[1], "raided_until"));
    }

    /** Others look for the age of a town in a column of its own. Whoever only looks at the town has it written down as well. */
    @Test
    void whatOthersLookForIsWrittenDown() {
        Player p = new Player();
        p.edit(h -> {
            Village.Building core = h.village.buildings.get(0);
            core.level = 3;
            core.job = new Village.Job();
            core.job.startedAt = clock.now;
            core.job.endsAt = clock.now + 1_000;
        });
        assertEquals(3, hidden(p, "era"));
        clock.forward(2_000);
        p.town();
        assertEquals(4, hidden(p, "era"));
    }

    /** "Next" brings somebody else as long as anybody is left: not the same two in turn. Then come barbarians, and it begins again. After a while everybody may come first again. */
    @Test
    void nextBringsSomebodyElse() {
        Player[] r = duel();
        Player third = new Player();
        third.raider();
        third.edit(h -> h.rating = ratings + 200); // further away than the nearest, and found all the same once they have been seen
        clock.forward(600_000);
        Map<Long, String> names = Map.of(r[1].id, r[1].town().get("name").asText(), third.id, third.town().get("name").asText());
        clock.forward(600_000);
        JsonNode offer = offered(r[0]);
        for (int round = 0; round < 3; round++) {
            assertEquals(names.get(r[1].id), offer.get("opponent").asText(), "the nearest first, round " + round);
            offer = next(r[0], offer);
            assertEquals(names.get(third.id), offer.get("opponent").asText(), "then whoever is left");
            offer = next(r[0], offer);
            assertEquals("barbarian", offer.get("kind").asText());
            offer = next(r[0], offer);
        }
        assertEquals(names.get(r[1].id), offer.get("opponent").asText());
        assertEquals(names.get(r[1].id), offered(r[0]).get("opponent").asText(), "a new search begins with everybody");
        offer = next(r[0], offered(r[0]));
        assertEquals(names.get(third.id), offer.get("opponent").asText());
        clock.forward(16 * 60_000);
        assertEquals(names.get(r[1].id), next(r[0], offer).get("opponent").asText(), "a quarter of an hour later nobody is remembered");
    }

    /** What the app asks for with Next Match. */
    private JsonNode next(Player p, JsonNode offer) {
        return offered(p, "after", offer.get("battleId").asLong());
    }

    // ------------------------------------------------------------------ rating, stars, and nothing at all

    @Test
    void nobodyFallsBelowTheStart() {
        Player[] r = duel();
        r[0].edit(h -> h.rating = 1_010);
        r[1].edit(h -> h.rating = 1_004);
        db.sql("UPDATE village SET shield_until = ? WHERE account_id NOT IN (?, ?) AND rating < 2000").params(clock.now + 24 * HOUR, r[0].id, r[1].id).update();
        JsonNode offer = offered(r[0]);
        assertEquals("raid", offer.get("kind").asText());
        JsonNode outcome = finish(r[0], offer, assault(start(r[0], offer))).get("outcome");
        assertEquals(5, outcome.get("result").get("stars").asInt());
        assertEquals(20, outcome.get("ratingChange").asInt());
        assertEquals(-4, outcome.get("defenderRatingChange").asInt());
        assertEquals(1_000, r[1].town().get("rating").asInt());
        assertEquals(-4, log(r[1]).get(0).get("ratingChange").asInt());
    }

    /** Raided by somebody else between the offer and the end of the own battle: no more is told as lost than was left to lose. */
    @Test
    void whatIsToldAsLostWasThereToLose() {
        Player[] r = duel();
        JsonNode offer = offered(r[0]);
        assertEquals("raid", offer.get("kind").asText());
        assertTrue(offer.get("medalsLost").asInt() > 3);
        start(r[0], offer);
        r[0].edit(h -> h.rating = 1_003);
        JsonNode outcome = finish(r[0], offer, List.of(new Order(1, Order.DEPLOY, 0, 500, 500), new Order(3, Order.RETREAT, 0, 0, 0))).get("outcome");
        assertEquals(0, outcome.get("result").get("stars").asInt());
        assertEquals(-3, outcome.get("ratingChange").asInt());
        assertEquals(1_000, r[0].town().get("rating").asInt());
        assertEquals(-3, log(r[0]).get(0).get("ratingChange").asInt());
    }

    /** What achievements look at: a victory counts for the one side, a town that has held for the other, and a row of victories ends with a defeat. */
    @Test
    void whatIsRemembered() {
        Player[] r = duel();
        r[1].edit(h -> {
            h.village.buildings.get(0).level = content.rules.raid.era + 1; // of a higher age
            house(h.village, "tower", 1);
            h.rating += 10; // a goliath has more Medals
        });
        JsonNode offer = offered(r[0]);
        assertEquals(5, finish(r[0], offer, assault(start(r[0], offer))).get("outcome").get("result").get("stars").asInt());
        int rating = r[0].town().get("rating").asInt();
        Map<String, Long> won = r[0].village().stats;
        assertEquals(List.of(1L, 1L, 1L, 1L, 1L), Stream.of("raidsWon", "streak", "bestStreak", "goliaths", "felled").map(won::get).toList());
        assertNull(won.get("bunkersRazed"), "there was none");
        assertEquals((long) rating, won.get("medals"));
        assertEquals((long) content.league(rating).id, won.get("league"));
        assertNull(r[1].village().stats.get("defensesWon"));

        r[0].army();
        r[1].edit(h -> {
            h.shieldUntil = 0;
            for (int i = 0; i < 6; i++) {
                house(h.village, "house", 1);
            }
        });
        clock.forward(25 * HOUR); // nobody meets the same town twice within a day
        offer = offered(r[0]);
        assertEquals("raid", offer.get("kind").asText());
        BattleRecord record = start(r[0], offer);
        assertEquals(0, finish(r[0], offer, assault(record).subList(0, 1)).get("outcome").get("result").get("stars").asInt());
        Map<String, Long> lost = r[0].village().stats;
        assertNull(lost.get("streak"));
        assertEquals(1, lost.get("bestStreak"));
        assertEquals((long) rating, lost.get("medals"), "the most there ever was");
        assertEquals(1, r[1].village().stats.get("defensesWon"));
    }

    /** Whoever goes home without having sent anybody has not been there; only the fee is gone. */
    @Test
    void nobodyWasSent() {
        Player[] r = duel();
        JsonNode theirs = r[1].town();
        clock.forward(600_000);
        JsonNode offer = offered(r[0]);
        JsonNode mine = r[0].town();
        long id = offer.get("battleId").asLong();
        start(r[0], offer);
        assertTrue(r[1].town().get("raidedUntil").asLong() > clock.now, "somebody is at the gates");
        clock.forward(20_000);
        for (int i = 0; i < 2; i++) {
            Reply over = r[0].post("/v1/battles/" + id + "/finish", new Api.OrderBatch(0, List.of(), null));
            ok(over);
            assertTrue(over.body().get("outcome").isNull());
            assertEquals(mine.get("village").get("stock"), over.body().get("town").get("village").get("stock"));
            assertEquals(mine.get("rating"), over.body().get("town").get("rating"));
            assertEquals(0, over.body().get("town").get("openBattle").asLong());
        }
        JsonNode now = r[1].town();
        assertEquals(theirs.get("village").get("resources"), now.get("village").get("resources"));
        assertEquals(theirs.get("rating"), now.get("rating"));
        assertEquals(0, now.get("shieldUntil").asLong());
        assertEquals(0, now.get("raidedUntil").asLong());
        assertEquals(0, now.get("newRaids").asInt());
        assertEquals(0, log(r[1]).size());
        assertEquals(0, log(r[0]).size());

        // nor has whoever never came back
        offer = offered(r[0], "mission", "fertile-crescent");
        start(r[0], offer);
        clock.forward(HOUR);
        all(battles::settleOneAbandoned);
        assertEquals(mine.get("village").get("stock"), r[0].town().get("village").get("stock"));
        assertEquals("withdrawn", db.sql("SELECT state FROM battle WHERE id = ?").param(offer.get("battleId").asLong()).query(String.class).single());
    }

    /** Before the Strikes begin, stars won against others fill a chest. */
    @Test
    void theVictoryChest() {
        Player[] r = duel();
        Player me = r[0];
        assertEquals("NOT_DONE", me.act(me.action("victoryChest", "", 0, 0, 0, 1)));
        JsonNode offer = offered(me);
        finish(me, offer, assault(start(me, offer)));
        assertEquals(5, me.village().victoryStars);
        me.edit(h -> h.village.victoryStars = content.daily.victory.stars - 1);
        me.army();
        r[1].edit(h -> h.shieldUntil = 0);
        clock.forward(13 * HOUR);
        offer = offered(me);
        finish(me, offer, assault(start(me, offer)));
        assertEquals(content.daily.victory.stars, me.village().victoryStars, "no more than the chest holds");
        assertEquals("OK", me.act(me.action("victoryChest", "", 0, 0, 0, 1)));
        Village v = me.village();
        assertEquals(0, v.victoryStars);
        assertEquals(clock.now + content.daily.victory.hours * HOUR, v.victoryAt);
        assertFalse(v.cargo.isEmpty(), "the device is told what was in it");
        me.army();
        me.edit(h -> h.rating = 700_000); // barbarians count as well, but not yet again
        offer = offered(me);
        assertEquals("barbarian", offer.get("kind").asText());
        assertTrue(fight(me, offer).get("outcome").get("result").get("stars").asInt() >= 0);
        assertEquals(0, me.village().victoryStars);
    }

    // ------------------------------------------------------------------ among friends

    @Test
    void aFriendlyChallenge() {
        List<Player> us = alliance(3);
        Player host = us.get(0);
        Player me = us.get(1);
        ok(membership(host, "challenge", "count", 0));
        JsonNode sign = board(me).get(0);
        assertEquals("challenge", sign.get("kind").asText());
        assertEquals("home", sign.get("other").asText());
        assertEquals(host.town().get("name"), sign.get("who"));
        long challenge = sign.get("n").asLong();
        JsonNode stands = standing(us.get(2)).get(0);
        assertEquals(challenge, stands.get("id").asLong());
        assertEquals(host.id, stands.get("account").asLong());
        assertFalse(stands.get("war").asBoolean());
        assertEquals("CHALLENGE_OVER", ask(host, "challenge", challenge).code(), "not against oneself");
        assertEquals("CHALLENGE_OVER", ask(alliance(1).get(0), "challenge", challenge).code(), "nor from outside");

        me.edit(h -> Alliances.host(h.village.guests, "soldier", 1, 3, "Friend", ""));
        JsonNode mine = me.town();
        JsonNode theirs = host.town();
        me.edit(h -> h.shieldUntil = clock.now + 10 * HOUR);
        JsonNode offer = offered(me, "challenge", challenge);
        assertEquals("friendly", offer.get("kind").asText());
        assertEquals(0, recordOf(offer).structures.stream().mapToLong(s -> s.loot[0] + s.loot[1]).sum());
        BattleRecord record = start(me, offer);
        assertEquals(mine.get("village").get("stock"), me.town().get("village").get("stock"), "the army has not left");
        assertEquals(0, host.town().get("raidedUntil").asLong());
        JsonNode done = finish(me, offer, assault(record));
        assertEquals(0, done.get("outcome").get("ratingChange").asInt());
        assertEquals(0, done.get("outcome").get("bonus").size());
        assertEquals(mine.get("village").get("stock"), done.get("town").get("village").get("stock"), "nobody has fallen");
        assertEquals(3, mine.get("village").get("guests").get(0).get("count").asInt());
        assertEquals(mine.get("village").get("guests"), done.get("town").get("village").get("guests"), "donated troops are not used up either");
        assertEquals(mine.get("village").get("resources"), done.get("town").get("village").get("resources"));
        assertTrue(done.get("town").get("shieldUntil").asLong() > clock.now, "and the treaty holds");
        JsonNode now = host.town();
        assertEquals(theirs.get("village").get("buildings"), now.get("village").get("buildings"));
        assertEquals(theirs.get("rating"), now.get("rating"));
        assertEquals(0, now.get("shieldUntil").asLong());
        assertEquals(1, now.get("newRaids").asInt(), "there is something to look at");
        JsonNode entry = log(host).get(0);
        assertEquals("friendly", entry.get("kind").asText());
        assertEquals(mine.get("name"), entry.get("opponent"));
        assertFalse(entry.get("revenge").asBoolean());
        assertEquals("friendly", log(me).get(0).get("kind").asText());
        long id = offer.get("battleId").asLong();
        assertEquals(done.get("outcome").get("result").get("hash").asText(), again(host, id).hash);
        assertEquals(404, us.get(2).get("/v1/battles/" + id + "/replay").status());

        assertEquals("TOO_FAST", postAtOnce(host));
        ok(membership(host, "withdraw"));
        assertEquals("CHALLENGE_OVER", ask(me, "challenge", challenge).code());
        assertEquals(0, standing(me).size());
        assertEquals("TOO_FAST", membership(host, "challenge", "count", 0).code(), "taking it back does not shorten the pause");
        clock.forward(601_000);
        ok(membership(host, "challenge", "count", 0));
        assertEquals(1, standing(me).size());
    }

    /** The challenges a member can take up. */
    JsonNode standing(Player p) {
        return p.get("/v1/alliance").body().get("challenges");
    }

    /** One challenge after the other within ten minutes. */
    String postAtOnce(Player p) {
        clock.forward(601_000);
        ok(membership(p, "challenge", "count", 0));
        return membership(p, "challenge", "count", 0).code();
    }

    /** The War Base can be tried out, too: with everybody who would defend it in the war. */
    @Test
    void aWarBaseCanBeTriedOut() {
        List<Player> us = alliance(2);
        Player host = us.get(0);
        host.edit(h -> h.village.nation = "rome");
        ok(membership(host, "challenge", "count", 1));
        JsonNode sign = board(us.get(1)).get(0);
        assertEquals("war", sign.get("other").asText());
        us.get(1).greatArmy();
        JsonNode offer = offered(us.get(1), "challenge", sign.get("n").asLong());
        List<String> post = records.warLayoutOf(host.village()).stream().map(p -> p.type).sorted().toList();
        BattleRecord record = start(us.get(1), offer);
        assertEquals(post, record.structures.stream().map(s -> s.type).sorted().toList());
        assertTrue(record.structures.stream().anyMatch(s -> s.type.equals("commandpost") && !s.guards.isEmpty()));
        assertEquals("rome", record.defenderNation);
        finish(us.get(1), offer, Barbarians.orders(record, 1));
        assertEquals("ARMY_EMPTY", emptied(us.get(1), sign.get("n").asLong()));

        // a day later it is gone
        us.get(1).greatArmy();
        clock.forward(24 * HOUR);
        assertEquals("CHALLENGE_OVER", ask(us.get(1), "challenge", sign.get("n").asLong()).code());
    }

    String emptied(Player p, long challenge) {
        p.edit(h -> h.village.stock.clear());
        return ask(p, "challenge", challenge).code();
    }

    @Test
    void sharedReplays() {
        List<Player> us = alliance(3);
        Player me = us.get(0);
        me.greatArmy();
        JsonNode offer = offered(me, "mission", "fertile-crescent");
        JsonNode done = finish(me, offer, assault(start(me, offer)));
        long id = offer.get("battleId").asLong();
        String path = "/v1/battles/" + id + "/replay";
        assertEquals(404, us.get(1).get(path).status());
        assertEquals("NOTHING_THERE", membership(us.get(1), "share", "target", id).code(), "only one's own");
        ok(membership(me, "share", "target", id));
        assertEquals("ALREADY_DONE", membership(me, "share", "target", id).code());
        JsonNode second = offered(me, "mission", "fertile-crescent");
        finish(me, second, assault(start(me, second)));
        long next = second.get("battleId").asLong();
        JsonNode soon = membership(me, "share", "target", next).body();
        assertEquals("SHARED_LATELY", soon.get("code").asText());
        assertTrue(soon.get("millis").asLong() > 0 && soon.get("millis").asLong() <= 30 * 60_000L);
        JsonNode sign = board(us.get(1)).get(0);
        assertEquals("replay", sign.get("kind").asText());
        assertEquals(id, sign.get("n").asLong());
        assertEquals(Wars.WILD + content.mission("fertile-crescent").name, sign.get("other").asText(), "every phone says it in its own language");
        assertEquals(0, log(me).size(), "the Battle Log is about other towns, not about the campaign");
        assertEquals(done.get("outcome").get("result").get("hash").asText(), again(us.get(2), id).hash);
        assertFalse(us.get(1).get(path).body().get("ours").asBoolean());
        clock.forward(soon.get("millis").asLong());
        db.sql("UPDATE battle SET sim = 3 WHERE id = ?").param(next).update();
        assertEquals("NOTHING_THERE", membership(me, "share", "target", next).code(), "nobody can compute it any more");
        db.sql("UPDATE battle SET sim = ? WHERE id = ?").params(BattleRecord.OLDEST, next).update();
        ok(membership(me, "share", "target", next));
        ok(membership(us.get(2), "leave"));
        assertEquals(404, us.get(2).get(path).status());
    }

    /** Everybody can look at every town, but not at what lies hidden in it. */
    @Test
    void visits() {
        Player d = new Player();
        d.edit(h -> {
            h.village.buildings.get(0).level = 7;
            h.village.nation = "japan";
            house(h.village, "castle", 1);
            house(h.village, "spiketrap", 1);
            house(h.village, "tower", 5);
            Village.Building site = h.village.buildings.stream().filter(b -> b.type.equals("tower") && b.level == 5).findFirst().orElseThrow();
            site.job = new Village.Job();
            site.job.startedAt = clock.now;
            site.job.endsAt = clock.now + 3_600_000;
            Village.General g = new Village.General();
            g.trained = true;
            g.level = 4;
            h.village.generals.put("alexander", g);
            h.village.count("raidsWon", 12);
            h.village.achieved.put("victory", 2);
            h.village.achieved.put("destiny", 1);
        });
        Player me = new Player();
        Reply r = me.get("/v1/towns/" + d.id);
        ok(r);
        assertEquals(d.town().get("name"), r.body().get("name"));
        assertEquals("japan", r.body().get("nation").asText());
        assertEquals(7, r.body().get("era").asInt());
        assertEquals(4, r.body().get("generals").get("alexander").asInt());
        assertEquals("{\"defensesWon\":0,\"raidsWon\":12,\"received\":0,\"sent\":0,\"tiers\":3}", r.body().get("deeds").toString());
        String layout = r.body().get("layout").toString();
        assertTrue(layout.contains("castle"));
        assertFalse(layout.contains("spiketrap"));
        assertEquals(1, layout.split("busy", -1).length - 1, "said about the one that is being upgraded, and about no other");
        assertFalse(r.body().toString().contains("resources"));
        ok(me.get("/v1/towns/" + d.id + "?war=true"));
        assertEquals(404, me.get("/v1/towns/999999999").status());
        assertEquals(401, call("GET", "/v1/towns/" + d.id, null, null).status());
        JsonNode first = me.get("/v1/ranking").body().get("best").get(0);
        ok(me.get("/v1/towns/" + first.get("account").asLong()));
    }

    /** Troops that fell can be trained again, whoever they fell against. */
    @Test
    void whoFellIsRemembered() {
        Player[] r = duel();
        Player me = r[0];
        r[1].edit(h -> {
            for (int i = 0; i < 4; i++) {
                house(h.village, "tower", 14);
            }
        });
        me.edit(h -> {
            h.village.buildings.get(0).level = content.haste.retrainEra;
            house(h.village, "barracks", 3);
            h.village.resources.put("food", 100_000L);
            h.village.stock.put("soldier", 10);
            h.village.stock.put("archer", 2);
            h.village.victorious = true;
        });
        assertEquals("NOTHING_THERE", me.act(me.action("retrain", "", 0, 0, 0, 1)));
        JsonNode offer = offered(me);
        JsonNode done = finish(me, offer, assault(start(me, offer)));
        assertEquals(0, done.get("outcome").get("result").get("stars").asInt());
        Village v = me.village();
        assertFalse(v.victorious, "a defeat ends the zeal of the victory before");
        assertEquals(Map.of("soldier", 10, "archer", 2), v.lost, "the test needs a lost attack");
        assertEquals("OK", me.act(me.action("retrain", "", 0, 0, 0, 1)));
        v = me.village();
        assertTrue(v.lost.isEmpty());
        assertEquals(12, v.queues.get("barracks").batches.stream().mapToInt(b -> b.count).sum(), "all of them at once");
        clock.forward(24 * HOUR);
        assertEquals(10, me.village().inStock("soldier"));
    }
}
