package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Village;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;

/** Three units, each with a database of its own, as players see them: as one game. */
@TestPropertySource(properties = {"astra.unit.file=target/units-test.txt", "astra.unit.key=" + UnitsTest.KEY, "astra.unit.players=1000", "astra.board-ms=0"})
class UnitsTest extends OnServer {
    static final String KEY = "0123456789abcdef0123456789abcdef";
    private static final Path LIST = Path.of("target/units-test.txt");
    private static final String NOWHERE = "http://127.0.0.1:9";
    private static final List<ConfigurableApplicationContext> UNITS = new ArrayList<>();
    private static String[] at;
    private static int names;

    static {
        try {
            Files.createDirectories(LIST.getParent());
            Files.writeString(LIST, "0 " + NOWHERE + "\n1 " + NOWHERE + "\n2 " + NOWHERE + "\n");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired GenericApplicationContext first;
    @Autowired MySQLContainer<?> mysql;
    @LocalServerPort int port;
    /** The unit whose servers get what comes without a token. */
    private int door;

    private static ConfigurableApplicationContext start(MySQLContainer<?> mysql, HandClock clock, String database, int unit) {
        return new SpringApplicationBuilder(AstraServer.class).initializers(c -> ((GenericApplicationContext) c).registerBeanDefinition("handClock",
                        BeanDefinitionBuilder.genericBeanDefinition(HandClock.class, () -> clock).setPrimary(true).getBeanDefinition()))
                .run("--server.port=0", "--spring.datasource.url=" + mysql.getJdbcUrl().replace("/" + mysql.getDatabaseName(), "/" + database), "--spring.datasource.username=root",
                        "--spring.datasource.password=" + mysql.getPassword(), "--astra.sweep-ms=3600000", "--astra.limit.per-second=0", "--astra.unit.number=" + unit,
                        "--astra.unit.file=" + LIST, "--astra.unit.key=" + KEY, "--astra.unit.players=1000", "--astra.board-ms=0", "--spring.jmx.enabled=false");
    }

    private JdbcClient root() {
        return JdbcClient.create(new DriverManagerDataSource(mysql.getJdbcUrl(), "root", mysql.getPassword()));
    }

    @BeforeEach
    void theOthers() throws Exception {
        if (UNITS.isEmpty()) {
            UNITS.add(first);
            for (int unit = 1; unit <= 2; unit++) {
                root().sql("CREATE DATABASE unit" + unit).update();
                UNITS.add(start(mysql, clock, "unit" + unit, unit));
            }
            at = new String[] {"http://127.0.0.1:" + port, null, null};
            for (int unit = 1; unit <= 2; unit++) {
                at[unit] = "http://127.0.0.1:" + UNITS.get(unit).getEnvironment().getProperty("local.server.port");
            }
        }
        everybodyIsThere();
        for (int unit = 0; unit <= 2; unit++) {
            in(unit);
            db.sql("DELETE FROM unit_day").update();
        }
        listen();
        in(0);
    }

    private static void list(String... where) throws Exception {
        Thread.sleep(5); // a new time for the file
        Files.writeString(LIST, "# where they are\n0 " + where[0] + "\n1 " + where[1] + " # the second\n2 " + where[2] + "\n");
        UNITS.forEach(u -> u.getBean(Units.class).read());
    }

    private static void everybodyIsThere() throws Exception {
        list(at[0], NOWHERE + " " + at[1], at[2]); // one server of the second unit has stopped
    }

    private static void listen() {
        UNITS.forEach(u -> u.getBean(Crowd.class).listen());
    }

    /** From now on the privileges of the test are those over this unit, and new devices knock at its door. */
    private void in(int unit) {
        ConfigurableApplicationContext u = UNITS.get(unit);
        db = u.getBean(JdbcClient.class);
        towns = u.getBean(Towns.class);
        battles = u.getBean(Battles.class);
        tx = u.getBean(TransactionTemplate.class);
        door = unit;
    }

    /** The entrance: a token says where to go. */
    @Override
    Reply call(String method, String path, String token, Object body, String protocol) {
        int dot = token == null ? -1 : token.indexOf('.');
        return super.call(method, at[token == null ? door : dot < 0 ? 0 : Integer.parseInt(token.substring(0, dot))] + path, token, body, protocol);
    }

    private static int unitOf(Player p) {
        int dot = p.token.indexOf('.');
        return dot < 0 ? 0 : Integer.parseInt(p.token.substring(0, dot));
    }

    /** A new town in this unit. */
    private Player lordIn(int unit) {
        in(unit);
        only(unit);
        return lord();
    }

    /** All others are full. */
    private void only(int unit) {
        for (int i = 0; i <= 2; i++) {
            JdbcClient there = UNITS.get(i).getBean(JdbcClient.class);
            there.sql("DELETE FROM unit_day").update();
            there.sql("INSERT INTO unit_day (day, most) VALUES (?, ?)").params(clock.now / 86_400_000L, i == unit ? 5 : 5_000).update();
        }
        listen();
    }

    private Map<String, Object> join(long alliance) {
        return new HashMap<>(Map.of("id", UUID.randomUUID().toString(), "target", alliance, "name", "", "emblem", 1, "doors", "open", "minRating", 0, "unit", "", "count", 0));
    }

    /** What the app does: it is told to sign in anew, at whatever door, and asks the same again. */
    private void moves(Player p, long alliance, int to) {
        Map<String, Object> q = join(alliance);
        Reply r = p.post("/v1/alliance/join", q);
        assertEquals("CONTENT_STALE", r.code(), () -> r.body().toString());
        assertEquals("CONTENT_STALE", p.post("/v1/actions", Map.of("actions", List.of())).code(), "whatever it asks with the old token");
        p.signIn();
        assertEquals(to, unitOf(p));
        Reply again = p.post("/v1/alliance/join", q);
        ok(again);
        assertEquals(alliance, again.body().get("membership").get("id").asLong());
    }

    private long foundIn(Player p) {
        Reply r = membership(p, "found", "name", "Unit Alliance " + ++names);
        ok(r);
        return r.body().get("membership").get("id").asLong();
    }

    private JsonNode log(Player p) {
        Reply r = p.get("/v1/battles");
        ok(r);
        return r.body();
    }

    // ------------------------------------------------------------------ coming in

    @Test
    void theUnitsAreFilledOneAfterTheOther() {
        Player a = new Player();
        assertEquals(0, unitOf(a));
        only(1);
        Player b = new Player();
        assertEquals(1, unitOf(b));
        assertEquals(1, Units.of(b.id));
        assertEquals("Town " + b.id % Units.SPAN + "-1", b.town().get("name").asText());
        for (int from = 0; from <= 2; from++) {
            in(from);
            b.signIn(); // whichever door it knocks at
            assertEquals(1, unitOf(b));
            a.signIn();
            assertEquals(0, unitOf(a));
            assertEquals("UNKNOWN_ACCOUNT", call("POST", "/v1/sessions", null, Map.of("accountId", b.id, "secret", "no")).code());
            assertEquals("UNKNOWN_ACCOUNT", call("POST", "/v1/sessions", null, Map.of("accountId", b.id + 1_000_000, "secret", "no")).code());
            assertEquals("UNKNOWN_ACCOUNT", call("POST", "/v1/sessions", null, Map.of("accountId", 77 * Units.SPAN, "secret", "no")).code(), "there is no such unit");
        }
        in(0);
        for (ConfigurableApplicationContext u : UNITS) { // all are full: the emptiest one is next
            u.getBean(JdbcClient.class).sql("UPDATE unit_day SET most = ?").param(4_000 - 1_000 * UNITS.indexOf(u)).update();
        }
        listen();
        assertEquals(2, unitOf(new Player()));
    }

    @Test
    void aUnitThatCannotBeReachedIsPassedOver() throws Exception {
        only(1);
        list(at[0], NOWHERE, at[2]);
        assertNotEquals(1, unitOf(new Player()));
        everybodyIsThere();
        assertEquals(1, unitOf(new Player()));
    }

    @Test
    void countsWhoIsThere() {
        Player a = new Player();
        ok(a.post("/v1/actions", Map.of("actions", List.of())));
        first.getBean(Crowd.class).count();
        assertTrue(db.sql("SELECT most FROM unit_day").query(Integer.class).single() > 0);
        clock.forward(3_600_000);
        first.getBean(Crowd.class).count();
        assertTrue(db.sql("SELECT most FROM unit_day ORDER BY day LIMIT 1").query(Integer.class).single() > 0, "the most of a day stays");
    }

    @Test
    void nobodyGetsInsideWithoutTheKey() {
        for (int unit = 0; unit <= 2; unit++) {
            in(unit);
            assertEquals(404, call("GET", "/inside/report", null, null).status());
            assertEquals(404, call("POST", "/inside/arrive", null, Map.of()).status());
        }
    }

    @Test
    void aDatabaseBelongsToOneUnit() {
        Throwable e = assertThrows(RuntimeException.class, () -> start(mysql, clock, "unit1", 2));
        while (e.getCause() != null) {
            e = e.getCause();
        }
        assertEquals("this database belongs to unit 1, and ASTRA_UNIT says 2", e.getMessage());
    }

    @Test
    void theListOfUnitsIsChecked() {
        assertEquals(Map.of(0, List.of("http://a:1", "http://b:2"), 7, List.of("https://c")), Units.parse(List.of("# units", "", "0 http://a:1   http://b:2", " 7 https://c # new")));
        for (String wrong : List.of("1", "x http://a", "1 a:80", "1000 http://a", "1 http://a/path")) {
            assertThrows(IllegalArgumentException.class, () -> Units.parse(List.of(wrong)), wrong);
        }
        assertThrows(IllegalArgumentException.class, () -> Units.parse(List.of("1 http://a", "1 http://b")));
    }

    // ------------------------------------------------------------------ moving

    @Test
    void aTownMovesToItsAllianceWithEverything() throws Exception {
        Player leader = lordIn(1);
        long alliance = foundIn(leader);
        in(0);
        only(0);
        Player[] both = rivals(61_000);
        Player p = both[0], victim = both[1];
        for (Player each : both) {
            each.edit(h -> {
                h.village.buildings.get(0).level = Math.max(4, h.village.buildings.get(0).level);
                house(h.village, "alliancegate", 1);
            });
        }
        Reply offer = p.post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString()));
        ok(offer);
        assertEquals("raid", offer.body().get("kind").asText());
        fight(p, offer.body());
        long battle = offer.body().get("battleId").asLong();
        ok(p.post("/v1/letters/open", Map.of("id", UUID.randomUUID().toString(), "event", p.get("/v1/letters").body().get(0).get("id").asLong(), "what", "")));
        db.sql("INSERT INTO letter (reader, words, gift, from_at, until_at) VALUES (?, '{\"en\": [\"For you\", \"Here.\"]}', '{\"loot\": {\"crowns\": 7}}', 0, ?)")
                .params("town:" + p.id, clock.now + 86_400_000L).update();
        String secondKey = linkedKey(p);
        Village was = p.village();
        long rating = p.town().get("rating").asLong();

        moves(p, alliance, 1);

        in(1);
        Village now = p.village();
        rules.keeping(was, clock.now, () -> was.allianceLevel = 1); // what a member's town is told
        rules.gift(was, content.alliances.firstGift); // it is its first alliance
        assertEquals(was.digest(), now.digest().replace("joined=1,", ""), "nothing is lost and nothing comes along twice");
        assertEquals(rating, p.town().get("rating").asLong());
        assertEquals("joined", board(leader).get(0).get("kind").asText());
        JsonNode letters = p.get("/v1/letters").body();
        assertEquals(1, letters.size(), "the welcome was opened before");
        assertEquals("For you", letters.get(0).get("title").asText());
        JsonNode entry = log(p).get(0);
        assertEquals(battle, entry.get("battleId").asLong());
        assertEquals(victim.town().get("name").asText(), entry.get("opponent").asText());
        again(p, battle);

        in(0);
        assertEquals(0, db.sql("SELECT COUNT(*) FROM leaving").query(Integer.class).single());
        JsonNode suffered = log(victim).get(0);
        assertEquals(battle, suffered.get("battleId").asLong(), "whoever was raided still knows it");
        victim.army();
        assertEquals("NOTHING_THERE", victim.post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString(), "revenge", battle)).code());
        Reply home = victim.get("/v1/towns/" + p.id);
        ok(home);
        assertEquals(p.town().get("name").asText(), home.body().get("name").asText(), "a visit finds it");
        first.getBean(Units.class).others().remove(1); // as if it had been left out of the list
        assertEquals("BUSY", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).code());
        everybodyIsThere();
        for (int from = 0; from <= 2; from++) {
            in(from);
            p.secret = from == 1 ? secondKey : p.secret; // the other device has moved along
            p.signIn();
            assertEquals(1, unitOf(p));
        }
    }

    /** The key of a second device with this town. */
    private String linkedKey(Player p) {
        String code = p.post("/v1/link", null).body().get("code").asText();
        Reply r = new Player().post("/v1/link/use", Map.of("code", code));
        ok(r);
        return r.body().get("secret").asText();
    }

    @Test
    void aTownMovesOnAndComesBack() {
        Player second = lordIn(1), third = lordIn(2), home = lordIn(0);
        long there = foundIn(second), further = foundIn(third), back = foundIn(home);
        Player p = lordIn(0);
        long id = p.id;
        moves(p, there, 1);
        ok(membership(p, "leave"));
        moves(p, further, 2);
        ok(membership(p, "leave"));
        in(0);
        assertEquals(2, db.sql("SELECT away FROM account WHERE id = ?").param(id).query(Integer.class).single(), "at the second sign-in the first unit has learnt where it is now");
        moves(p, back, 0);
        ok(membership(p, "leave"));
        moves(p, further, 2); // where it was before: its stub wakes up again
        in(1);
        p.signIn();
        assertEquals(2, unitOf(p));
        assertEquals(id, p.id);
        int towns = 0;
        for (ConfigurableApplicationContext u : UNITS) {
            towns += u.getBean(JdbcClient.class).sql("SELECT COUNT(*) FROM village WHERE account_id = ?").param(id).query(Integer.class).single();
        }
        assertEquals(1, towns);
    }

    @Test
    void aTownStaysWhileSomethingIsUnderWay() {
        Player leader = lordIn(1);
        long alliance = foundIn(leader);
        Player p = lordIn(0);
        assertEquals("NOTHING_THERE", p.post("/v1/alliance/join", join(Units.SPAN + 999_999)).code());
        ok(membership(leader, "edit", "minRating", 2_000));
        assertEquals("RATING_TOO_LOW", p.post("/v1/alliance/join", join(alliance)).code());
        ok(membership(leader, "edit", "minRating", 0));
        p.edit(h -> h.village.buildings.removeIf(b -> b.type.equals("alliancegate")));
        assertEquals("FACILITY_REQUIRED", p.post("/v1/alliance/join", join(alliance)).code());
        p.edit(h -> house(h.village, "alliancegate", 1));

        String mission = content.missions.get(0).id;
        JsonNode offer = p.offer(mission);
        start(p, offer);
        assertEquals("BATTLE_RUNNING", p.post("/v1/alliance/join", join(alliance)).code());
        clock.forward(3_600_000);
        battles.settleOneAbandoned();

        db.sql("INSERT INTO war (id, size, state, created_at, planning_until, battle_until) VALUES (900, 1, 'over', 0, 0, 0)").update();
        db.sql("INSERT INTO war_member (war_id, side, place, account_id, name, era, nation, layout) VALUES (900, 0, 1, ?, 'x', 4, '', '[]')").param(p.id).update();
        assertEquals("BUSY_WITH_WAR", p.post("/v1/alliance/join", join(alliance)).code());
        db.sql("UPDATE war_member SET paid = TRUE WHERE war_id = 900").update();
        foundIn(p);
        assertEquals("ALREADY_MEMBER", p.post("/v1/alliance/join", join(alliance)).code());
        ok(membership(p, "leave"));
        moves(p, alliance, 1);
    }

    @Test
    void whoeverIsBeingAttackedStays() {
        Player leader = lordIn(1);
        long alliance = foundIn(leader);
        in(0);
        only(0);
        Player[] both = rivals(63_000);
        both[1].edit(h -> {
            h.village.buildings.get(0).level = Math.max(4, h.village.buildings.get(0).level);
            house(h.village, "alliancegate", 1);
        });
        both[1].signIn();
        clock.forward(600_000);
        Reply first = both[0].post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString()));
        ok(first);
        assertEquals("raid", first.body().get("kind").asText());
        start(both[0], first.body());
        assertEquals("TARGET_ATTACKED", both[1].post("/v1/alliance/join", join(alliance)).code());
        clock.forward(3_600_000);
        battles.settleOneAbandoned();

        both[0].army();
        both[1].edit(h -> h.shieldUntil = 0);
        clock.forward(13 * 3_600_000L);
        Reply second = both[0].post("/v1/battles", Map.of("requestId", UUID.randomUUID().toString()));
        ok(second);
        assertEquals("raid", second.body().get("kind").asText());
        moves(both[1], alliance, 1); // it is only being looked at
        assertEquals("TARGET_GONE", both[0].post("/v1/battles/" + second.body().get("battleId").asLong() + "/start", null).code());
    }

    @Test
    void aTownThatIsLostOnTheWayArrivesLater() throws Exception {
        Player p = lordIn(0);
        String before = p.village().digest();
        Moves moves = first.getBean(Moves.class);
        list(at[0], NOWHERE, at[2]);
        long alliance = Units.SPAN + 1;
        assertEquals("BUSY", p.post("/v1/alliance/join", join(alliance)).code(), "it does not even begin");
        assertEquals("CONTENT_STALE", assertThrows(ApiException.class, () -> moves.go(p.id, 1)).code, "the other one stops at the worst moment");
        assertEquals("BUSY", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).code());
        everybodyIsThere();
        assertEquals("BUSY", call("POST", "/v1/sessions", null, Map.of("accountId", p.id, "secret", p.secret)).code(), "not there yet");
        assertFalse(moves.deliverOne(), "only from time to time");
        byte[] packed = db.sql("SELECT package FROM leaving WHERE account_id = ?").param(p.id).query(byte[].class).single();
        clock.forward(60_000);
        all(moves::deliverOne);
        p.signIn();
        assertEquals(1, unitOf(p));
        assertEquals(before, p.village().digest());

        ok(p.post("/v1/alliance/found", Map.of("id", "again", "target", 0, "name", "Lost and Found", "emblem", 1, "doors", "open", "minRating", 0, "unit", "", "count", 0)));
        String since = p.village().digest();
        db.sql("INSERT INTO leaving (account_id, unit, package, try_at) VALUES (?, 1, ?, 0)").params(p.id, packed).update(); // the answer was lost: it comes once more
        all(moves::deliverOne);
        assertEquals(since, p.village().digest());
        assertEquals(0, db.sql("SELECT COUNT(*) FROM leaving").query(Integer.class).single());
    }

    @Test
    void aTownThatIsNotTakenComesBack() {
        Player p = lordIn(0);
        String before = p.village().digest(), key = linkedKey(p);
        Object there = AopTestUtils.getTargetObject(UNITS.get(1).getBean(Moves.class));
        int format = first.getBean(Moves.class).format();
        ReflectionTestUtils.setField(there, "format", format + 1);
        try {
            assertThrows(ApiException.class, () -> first.getBean(Moves.class).go(p.id, 1));
        } finally {
            ReflectionTestUtils.setField(there, "format", format);
        }
        p.secret = key;
        p.signIn();
        assertEquals(0, unitOf(p));
        assertEquals(before, p.village().digest());
        assertThrows(ApiException.class, () -> first.getBean(Moves.class).go(p.id, 1));
        p.signIn();
        assertEquals(1, unitOf(p), "and the next time it can move");
    }

    @Test
    void nothingDoneInTheMeantimeIsLost() throws Exception {
        Player p = lordIn(0);
        java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger(), turn = new java.util.concurrent.atomic.AtomicInteger();
        long gold = p.village().amount("gold");
        db.sql("UPDATE village SET rating = rating WHERE account_id = ?").param(p.id).update();
        List<Boolean> all = together(6, () -> {
            if (turn.getAndIncrement() == 3) {
                assertThrows(ApiException.class, () -> first.getBean(Moves.class).go(p.id, 1));
                return true;
            }
            for (int i = 0; i < 10; i++) {
                try {
                    first.getBean(TransactionTemplate.class).executeWithoutResult(s -> {
                        Towns.Held h = first.getBean(Towns.class).lock(p.id);
                        h.village.resources.merge("gold", 1L, Long::sum);
                        first.getBean(Towns.class).save(h);
                    });
                    done.incrementAndGet();
                } catch (ApiException e) {
                    assertEquals("CONTENT_STALE", e.code);
                }
            }
            return true;
        });
        assertEquals(6, all.size());
        p.signIn();
        assertEquals(1, unitOf(p));
        long now = p.village().amount("gold");
        assertEquals(gold + done.get(), now, "every change that was answered has moved along");
    }

    // ------------------------------------------------------------------ codes

    @Test
    void aDeviceIsLinkedAcrossUnits() {
        Player old = lordIn(1);
        old.edit(h -> h.village.resources.put("crowns", 4_321L));
        Player fresh = lordIn(0);
        String code = old.post("/v1/link", null).body().get("code").asText();
        assertEquals(12, code.length());
        Reply seen = fresh.post("/v1/link/look", Map.of("code", code.substring(0, 6).toLowerCase() + "-" + code.substring(6)));
        ok(seen);
        assertEquals(4_321, seen.body().get("crowns").asLong());
        Reply key = fresh.post("/v1/link/use", Map.of("code", code));
        ok(key);
        assertEquals(old.id, key.body().get("accountId").asLong());
        fresh.id = old.id;
        fresh.secret = key.body().get("secret").asText();
        fresh.signIn();
        assertEquals(1, unitOf(fresh));
        assertEquals("UNKNOWN_LINK", lordIn(2).post("/v1/link/use", Map.of("code", code)).code(), "it is used up");
    }

    private JsonNode recruits(Player p) {
        Reply r = p.get("/v1/recruits");
        ok(r);
        return r.body();
    }

    private Reply enter(Player p, String code) {
        return p.post("/v1/recruits/enter", Map.of("id", UUID.randomUUID().toString(), "event", 0, "what", code));
    }

    private Reply claim(Player p, Player friend, int era) {
        return p.post("/v1/recruits/claim", Map.of("id", UUID.randomUUID().toString(), "event", friend.id, "what", "" + era));
    }

    private void age(Player p, int era) {
        p.edit(h -> h.village.buildings.get(0).level = era);
    }

    @Test
    void friendsAreRecruitedAcrossUnits() {
        int reward = 6, next = 7; // they begin in the fourth age
        Player friend = lordIn(1), other = lordIn(1), p = lordIn(0);
        age(p, 5);
        String code = recruits(p).get("code").asText(), theirs = recruits(friend).get("code").asText();
        assertEquals(8, code.length());
        assertEquals(10, theirs.length());
        ok(enter(friend, code));
        assertFalse(recruits(friend).get("open").asBoolean());
        assertEquals("RECRUIT_TOO_LATE", enter(friend, recruits(other).get("code").asText()).code(), "only once");
        assertEquals("OWN_CODE", enter(p, theirs).code(), "not one another");
        assertEquals("UNKNOWN_CODE", enter(other, "AAAAAAAA").code());
        assertEquals("UNKNOWN_CODE", enter(p, theirs.substring(0, 2) + "AAAAAAAA").code());
        assertEquals(friend.town().get("name").asText(), recruits(p).get("friends").get(0).get("name").asText());

        in(1);
        age(friend, reward);
        assertEquals("NOTHING_THERE", claim(p, friend, reward).code(), "nobody has told it here yet");
        clock.forward(Recruits.ASK_EVERY_MS + 1);
        Abroad here = first.getBean(Abroad.class);
        all(here::askForAFriend);
        assertEquals(5, p.town().get("recruits").asInt(), "for the second age up to the sixth");
        ok(claim(p, friend, reward));
        assertEquals("NOTHING_THERE", claim(p, friend, reward).code());

        Player leader = lordIn(2);
        moves(p, foundIn(leader), 2); // now the recruiter moves, and what was claimed stays claimed
        in(1);
        age(friend, next);
        all(UNITS.get(2).getBean(Abroad.class)::askForAFriend);
        assertEquals("NOTHING_THERE", claim(p, friend, reward).code());
        ok(claim(p, friend, next));
        ok(enter(lordIn(1), code)); // their old code still leads to them
        assertEquals(2, recruits(p).get("friends").size());
    }

    // ------------------------------------------------------------------ one game

    @Test
    void theBestOfAllUnitsStandTogether() {
        List<Player> all = List.of(lordIn(0), lordIn(1), lordIn(2), lordIn(1));
        int[] medals = {90_000, 91_000, 90_500, 90_500};
        for (int i = 0; i < 4; i++) {
            int mine = medals[i];
            in(unitOf(all.get(i)));
            all.get(i).edit(h -> {
                h.rating = mine;
                h.placed = true;
            });
        }
        listen();
        int[] places = {4, 1, 3, 2};
        for (int i = 0; i < 4; i++) {
            Reply r = all.get(i).get("/v1/ranking");
            ok(r);
            assertEquals(places[i], r.body().get("me").get("place").asInt());
            assertEquals(all.get(1).id, r.body().get("best").get(0).get("account").asLong());
            assertEquals(all.get(i).id, r.body().get("best").get(places[i] - 1).get("account").asLong());
            assertEquals(places[i], r.body().get("best").get(places[i] - 1).get("place").asInt());
        }
        Reply home = all.get(0).get("/v1/towns/" + all.get(1).id);
        ok(home);
        assertEquals(91_000, home.body().get("rating").asInt());
    }

    @Test
    void alliancesAreFoundEverywhere() {
        Player a = lordIn(0), b = lordIn(1), c = lordIn(2);
        ok(membership(a, "found", "name", "Seekers Home"));
        ok(membership(b, "found", "name", "Seekers Far"));
        assertEquals("NAME_TAKEN", membership(c, "found", "name", "Seekers Far").code());
        for (Player p : List.of(a, b, c)) {
            Reply r = p.get("/v1/alliances?name=seekers");
            ok(r);
            assertEquals(2, r.body().size());
        }
        assertEquals(1, a.get("/v1/alliances?name=se").body().size(), "two letters are too few to ask everywhere");
        long far = b.town().get("membership").get("id").asLong();
        in(1);
        db.sql("UPDATE alliance SET medals = 99000, glory = 30000 WHERE id = ?").param(far).update();
        listen();
        for (String by : List.of("medals", "glory")) {
            assertEquals(far, c.get("/v1/alliances/ranking?by=" + by).body().get(0).get("id").asLong());
        }
    }

    @Test
    void theSameEventsRunEverywhere() {
        first.getBean(Live.class).turn();
        listen();
        UNITS.get(1).getBean(Live.class).turn();
        UNITS.get(2).getBean(Live.class).turn();
        String rows = "SELECT CONCAT_WS(' ', id, lane, turn, event, starts_at, ends_at, claim_until) FROM live_event ORDER BY id";
        List<String> here = db.sql(rows).query(String.class).list();
        assertFalse(here.isEmpty());
        for (ConfigurableApplicationContext u : UNITS) {
            assertEquals(here, u.getBean(JdbcClient.class).sql(rows).query(String.class).list());
        }
    }

    @Test
    void whatWasReachedInAnEventMovesAlong() {
        Player p = lordIn(0), ally = lordIn(0), leader = lordIn(1);
        in(0);
        long old = foundIn(ally);
        ok(p.post("/v1/alliance/join", join(old)));
        first.getBean(Live.class).turn();
        listen();
        UNITS.get(1).getBean(Live.class).turn();
        long event = db.sql("SELECT MIN(id) FROM live_event").query(Long.class).single();
        int season = first.getBean(Seasons.class).number(clock.now);
        db.sql("INSERT INTO live_player (event_id, account_id, alliance_id, era, pool, counters, score) VALUES (?, ?, ?, 5, 1, '{\"stars\": 3}', 9)").params(event, p.id, old).update();
        db.sql("INSERT INTO live_alliance (event_id, alliance_id, name, score) VALUES (?, ?, 'old', 9)").params(event, old).update();
        db.sql("INSERT INTO season_player (season, account_id, alliance_id, triumph, given, reached_at) VALUES (?, ?, ?, 50, 50, 1)").params(season, p.id, old).update();
        db.sql("INSERT INTO season_alliance (season, alliance_id, triumph, step, reached_at) VALUES (?, ?, 500, 2, 1)").params(season, old).update();
        ok(membership(p, "leave"));
        moves(p, foundIn(leader), 1);
        in(1);
        Consumer<String> one = question -> assertEquals(1, db.sql("SELECT COUNT(*) FROM " + question).query(Integer.class).single(), question);
        one.accept("live_player WHERE score = 9 AND account_id = " + p.id);
        one.accept("live_alliance WHERE score = 9 AND away AND alliance_id = " + old);
        one.accept("season_player WHERE triumph = 50 AND account_id = " + p.id);
        UNITS.get(1).getBean(Seasons.class).rankAll();
        one.accept("season_alliance WHERE step = 2 AND away AND alliance_id = " + old);
        in(0);
        one.accept("live_alliance WHERE score = 9 AND NOT away AND alliance_id = " + old);
        assertEquals(0, db.sql("SELECT COUNT(*) FROM live_player WHERE account_id = ?").param(p.id).query(Integer.class).single());
    }
}
