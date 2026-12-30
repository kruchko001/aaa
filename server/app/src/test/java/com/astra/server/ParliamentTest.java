package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.rules.Action;
import com.astra.rules.Haste;
import com.astra.rules.Laws;
import com.astra.rules.Village;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Laws of an alliance and help with waiting times, through the same door as the players. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "astra.sweep-ms=3600000")
@Import(OnServer.Setup.class)
class ParliamentTest extends OnServer {
    private static final long HOUR = 3_600_000L;

    /** An alliance in which all but the last have a Parliament, and everybody something to pay with. */
    List<Player> parliament(int size) {
        List<Player> all = alliance(size);
        for (Player p : all) {
            p.edit(h -> {
                if (p != all.get(size - 1)) {
                    house(h.village, "parliament", 1);
                }
                h.village.resources.put("food", 20_000L);
                h.village.resources.put("gold", 20_000L);
            });
        }
        return all;
    }

    long allianceOf(Player p) {
        return p.town().get("membership").get("id").asLong();
    }

    /** As if the alliance had passed these laws just now. */
    void pass(Player p, String laws) {
        db.sql("UPDATE alliance SET laws = ?, laws_at = ? WHERE id = ?").params(laws, clock.now, allianceOf(p)).update();
    }

    int of(Player p, String kind) {
        return rules.laws.sum(p.village(), kind);
    }

    @Test
    void lawsArePaidForByAllAndCountForWhoHasAParliament() {
        List<Player> us = parliament(3);
        Player a = us.get(0);
        Player b = us.get(1);
        Player c = us.get(2);
        assertEquals("NO_ALLIANCE", membership(new Player(), "law", "name", "l-spending").code());
        assertEquals("BAD_REQUEST", membership(a, "law", "name", "nonsense").code());
        assertEquals("LAW_REQUIRED", membership(a, "law", "name", "l-crops").code(), "the law before it has not come far enough");
        assertEquals("FACILITY_REQUIRED", membership(c, "law", "name", "l-spending").code());

        Map<String, Object> once = Map.of("id", "vote", "name", "l-spending", "target", 0, "unit", "", "count", 0);
        ok(a.post("/v1/alliance/law", once));
        ok(a.post("/v1/alliance/law", once));
        Village v = a.village();
        assertEquals(1, v.lawCount, "a repeat changes nothing");
        assertEquals(20_000 - content.laws.amounts.get(rules.era(v) - 1).get("food") * content.laws.shares.get(0) / 1_000, v.amount("food"), "a small part of the amount of that age");
        assertTrue(content.laws.times.contains(v.lawTimes));
        assertEquals(content.laws.each * v.lawTimes, v.lawPoints);
        JsonNode seen = b.get("/v1/alliance/laws").body();
        int got = v.lawPoints;
        assertEquals(got, points(seen, "l-spending"));
        assertEquals(got, seen.get("today").get(0).get("points").asInt());
        assertEquals(0, seen.get("yesterday").size());

        // when a level is full it counts for everybody at once, and what is left over goes to the next one
        int first = content.law("l-spending").points.get(0);
        db.sql("UPDATE alliance_law SET level = 0, points = ? WHERE alliance_id = ? AND law = 'l-spending'").params(first - 1, allianceOf(a)).update();
        long revision = b.town().get("revision").asLong();
        ok(membership(b, "law", "name", "l-spending"));
        assertEquals(1, b.village().laws.get("l-spending"));
        assertEquals(b.village().lawPoints - 1, levelPoints(b));
        assertTrue(b.town().get("revision").asLong() > revision);
        assertEquals(1, a.village().laws.get("l-spending"));
        assertEquals(2, of(a, "rate:food"));
        assertEquals(1, c.village().laws.get("l-spending"), "known to everybody");
        assertEquals(0, of(c, "rate:food"), "but it does nothing without a Parliament");
        assertEquals("law", board(c).get(0).get("kind").asText());
        assertEquals("l-spending", board(c).get(0).get("other").asText());

        // looking again changes nothing any more
        JsonNode one = a.town();
        assertEquals(one.get("revision"), a.town().get("revision"));

        ok(membership(b, "leave"));
        assertTrue(b.village().laws.isEmpty(), "whoever leaves loses the bonuses");
        assertEquals(404, b.get("/v1/alliance/laws").status());

        pass(a, "{\"l-spending\":10}");
        assertEquals("MAX_LEVEL", membership(a, "law", "name", "l-spending").code());
        assertEquals(20, of(a, "rate:food"));
        ok(membership(a, "law", "name", "l-crops"));
    }

    int points(JsonNode laws, String id) {
        for (JsonNode l : laws.get("laws")) {
            if (l.get("law").asText().equals(id)) {
                return l.get("points").asInt();
            }
        }
        return -1;
    }

    int levelPoints(Player p) {
        return points(p.get("/v1/alliance/laws").body(), "l-spending");
    }

    /** A harvest counts with what helps when it is fetched: a law passed meanwhile helps with all that has grown since the last one. */
    @Test
    void aLawCountsForAllThatWaits() {
        Player a = parliament(2).get(0);
        a.edit(h -> {
            house(h.village, "farm", 4);
            h.village.buildings.forEach(b -> b.since = clock.now);
        });
        clock.forward(HOUR / 2);
        pass(a, "{\"l-spending\":10}");
        clock.forward(HOUR / 2); // nobody has looked meanwhile
        Village v = a.village();
        Village.Building farm = v.buildings.stream().filter(b -> b.type.equals("farm") && b.level == 4).findFirst().orElseThrow();
        long rate = content.building("farm").at(4).ratePerHour;
        long waits = rules.waiting(v, farm, clock.now);
        assertTrue(Math.abs(waits - rate * 120 / 100) <= 2, waits + " of " + rate + " an hour");
    }

    @Test
    void contributionsOfOneDayCostMoreAndMore() {
        Player a = parliament(2).get(0);
        long before = a.village().amount("food");
        ok(membership(a, "law", "name", "l-spending"));
        long first = before - a.village().amount("food");
        a.edit(h -> h.village.lawCount = 14);
        before = a.village().amount("food");
        ok(membership(a, "law", "name", "l-spending"));
        assertEquals(50 * first, before - a.village().amount("food"), "the fifteenth costs fifty times as much");
        a.edit(h -> h.village.resources.put("crowns", 5L));
        ok(membership(a, "law", "name", "l-helpbuilding", "unit", "gold"));
        assertEquals(0, a.village().amount("crowns"), "then they cost Crowns");
        assertEquals("NOT_ENOUGH", membership(a, "law", "name", "l-spending").code());
        a.edit(h -> h.village.lawCount = 21);
        assertEquals("LIMIT_REACHED", membership(a, "law", "name", "l-spending").code());
        clock.forward(24 * HOUR);
        ok(membership(a, "law", "name", "l-helpbuilding", "unit", "gold"));
        assertEquals(1, a.village().lawCount);
        JsonNode laws = a.get("/v1/alliance/laws").body();
        assertEquals(1, laws.get("today").size());
        assertEquals(2, laws.get("yesterday").size(), "the report of yesterday");
        assertEquals("ERA_REQUIRED", membership(a, "law", "name", "l-helpbuilding", "unit", "oil").code());
        assertEquals("ERA_REQUIRED", membership(a, "law", "name", "l-helpbuilding").code(), "one has to say what to pay with");
    }

    /** Crowns make up for what is missing of a contribution, if the player has said yes to them. */
    @Test
    void crownsMakeUpForWhatAContributionLacks() {
        Player a = parliament(2).get(0);
        long food = rules.laws.price(a.village(), content.law("l-spending"), "", clock.now).get("food");
        a.edit(h -> {
            h.village.resources.put("food", food / 2);
            h.village.resources.put("crowns", 1_000L);
        });
        long crowns = rules.haste.worth(a.village(), Map.of("food", food - food / 2));
        assertEquals("NOT_ENOUGH", membership(a, "law", "name", "l-spending").code());
        ok(membership(a, "law", "name", "l-spending", "crowns", crowns));
        assertEquals(List.of(0L, 1_000 - crowns), List.of(a.village().amount("food"), a.village().amount("crowns")));
        assertEquals(1, a.village().lawCount);
    }

    @Test
    void leadersHighlightOneLaw() {
        List<Player> us = parliament(2);
        assertEquals("NOT_ALLOWED", membership(us.get(1), "highlight", "name", "l-gate").code());
        ok(membership(us.get(0), "highlight", "name", "l-gate"));
        assertEquals("l-gate", us.get(1).get("/v1/alliance/laws").body().get("mark").asText());
        ok(membership(us.get(0), "highlight", "name", "l-army"));
        assertEquals("l-army", us.get(1).get("/v1/alliance/laws").body().get("mark").asText());
        ok(membership(us.get(0), "highlight", "name", "l-army"));
        assertEquals("", us.get(1).get("/v1/alliance/laws").body().get("mark").asText());
    }

    /** Many members pay at the same moment: every point arrives. */
    @Test
    void contributionsAtTheSameTime() throws Exception {
        List<Player> us = parliament(7);
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        List<Reply> replies = together(6, () -> membership(us.get(next.getAndIncrement()), "law", "name", "l-army"));
        replies.forEach(OnServer::ok);
        int all = us.stream().limit(6).mapToInt(p -> p.village().lawPoints).sum();
        JsonNode laws = us.get(0).get("/v1/alliance/laws").body();
        int there = 0;
        for (JsonNode l : laws.get("laws")) {
            there = l.get("points").asInt();
            for (int level = 0; level < l.get("level").asInt(); level++) {
                there += content.law("l-army").points.get(level);
            }
        }
        assertEquals(all, there);
    }

    @Test
    void helpShortensTheWaiting() {
        List<Player> us = parliament(5);
        Player a = us.get(0);
        a.edit(h -> house(h.village, "farm", 1));
        int farm = a.village().buildings.stream().filter(b -> b.type.equals("farm")).findFirst().orElseThrow().id;
        long ends = clock.now + 10 * HOUR;
        a.edit(h -> {
            Village.Building b = h.village.at(farm);
            b.job = new Village.Job();
            b.job.startedAt = clock.now;
            b.job.endsAt = ends;
        });
        assertEquals("LAW_REQUIRED", membership(a, "askHelp", "unit", "building", "target", farm).code());
        pass(a, "{\"l-helpbuilding\":1}");
        assertEquals("LAW_REQUIRED", membership(a, "askHelp", "unit", "library", "target", 0).code());
        assertEquals("BAD_REQUEST", membership(a, "askHelp", "unit", "nonsense", "target", farm).code());
        assertEquals("NOTHING_THERE", membership(a, "askHelp", "unit", "building", "target", 1).code(), "nothing is being built there");
        ok(membership(a, "askHelp", "unit", "building", "target", farm));
        assertEquals("NOT_DONE", membership(a, "askHelp", "unit", "building", "target", farm).code(), "once a day");

        JsonNode help = us.get(1).get("/v1/alliance").body().get("helps").get(0);
        long id = help.get("id").asLong();
        assertEquals("farm", help.get("what").asText());
        assertEquals(15, help.get("minutes").asInt());
        assertEquals(2, help.get("helpers").asInt());
        assertFalse(help.get("mine").asBoolean());
        assertTrue(a.get("/v1/alliance").body().get("helps").get(0).get("mine").asBoolean());
        assertEquals(0, a.town().get("membership").get("helps").asInt());
        assertEquals(1, us.get(1).town().get("membership").get("helps").asInt());

        assertEquals("BAD_REQUEST", membership(a, "help", "target", id).code(), "nobody helps themselves");
        assertEquals("FACILITY_REQUIRED", membership(us.get(4), "help", "target", id).code());
        ok(membership(us.get(1), "help", "target", id));
        assertEquals("ALREADY_DONE", membership(us.get(1), "help", "target", id).code());
        assertEquals(0, us.get(1).town().get("membership").get("helps").asInt());
        assertEquals(ends - 15 * 60_000L, a.village().at(farm).job.endsAt);
        ok(membership(us.get(2), "help", "target", id));
        assertEquals(ends - 30 * 60_000L, a.village().at(farm).job.endsAt);
        assertEquals("NOTHING_THERE", membership(us.get(3), "help", "target", id).code(), "two helpers at the first level");
        assertEquals(0, a.get("/v1/alliance").body().get("helps").size());

        // help never goes beyond the end, and work that has been called off cannot be shortened
        clock.forward(24 * HOUR);
        pass(a, "{\"l-helpbuilding\":10,\"l-helplibrary\":5}");
        a.edit(h -> {
            house(h.village, "library", 1);
            Village.Lesson l = new Village.Lesson();
            l.subject = "tech-croprotation";
            l.startedAt = clock.now;
            l.endsAt = clock.now + 75 * 60_000L;
            h.village.lessons.put(Laws.LIBRARY, l);
            h.village.at(farm).job = new Village.Job();
            h.village.at(farm).job.endsAt = clock.now + 20 * HOUR;
        });
        ok(membership(a, "askHelp", "unit", "library", "target", 0));
        ok(membership(a, "askHelp", "unit", "building", "target", farm));
        JsonNode both = us.get(1).get("/v1/alliance").body().get("helps");
        assertEquals(2, both.size(), "one request of each kind");
        assertEquals("tech-croprotation", both.get(0).get("what").asText());
        long lesson = both.get(0).get("id").asLong();
        long build = both.get(1).get("id").asLong();
        assertEquals(5, both.get(1).get("helpers").asInt(), "at the tenth level of the law");
        assertEquals(90, both.get(1).get("minutes").asInt());
        ok(membership(us.get(1), "help", "target", lesson));
        assertEquals(15 * 60_000L, a.village().lessons.get(Laws.LIBRARY).endsAt - clock.now, "60 minutes at the fifth level of the law");
        ok(membership(us.get(2), "help", "target", lesson));
        assertTrue(a.village().lessons.isEmpty(), "the rest is done at once");
        assertEquals(1, a.village().learned.get("tech-croprotation"));
        // whoever hurries on with it still gets help, and everybody reads when it ends now
        a.edit(h -> h.village.bag.put("s-any-60", 1));
        Action hurry = a.action("speed", Laws.BUILDING, farm, 0, 0, 1);
        hurry.item = "s-any-60";
        long later = a.village().at(farm).job.endsAt;
        assertEquals("OK", a.act(hurry));
        long now = a.village().at(farm).job.endsAt;
        assertTrue(now < later);
        assertEquals(now, us.get(1).get("/v1/alliance").body().get("helps").get(0).get("until").asLong());
        ok(membership(us.get(1), "help", "target", build));
        assertEquals(now - 90 * 60_000L, a.village().at(farm).job.endsAt);
        assertEquals("OK", a.act(a.action("cancel", "", farm, 0, 0, 1)));
        assertEquals(0, us.get(2).get("/v1/alliance").body().get("helps").size(), "nobody is asked to help with what has been called off");
        assertEquals("NOTHING_THERE", membership(us.get(2), "help", "target", build).code());
    }

    /** The second place of a house is helped as well, and whoever helps may have finished their Parliament this very moment. */
    @Test
    void helpForTheSecondPlaceFromANewParliament() {
        List<Player> us = parliament(2);
        Player a = us.get(0);
        Player b = us.get(1);
        pass(a, "{\"l-helplibrary\":5}");
        String second = Laws.LIBRARY + Haste.SECOND;
        a.edit(h -> {
            house(h.village, "library", 1);
            h.village.desks.add(Laws.LIBRARY);
            Village.Lesson l = new Village.Lesson();
            l.subject = "tech-croprotation";
            l.startedAt = clock.now;
            l.endsAt = clock.now + 10 * HOUR;
            h.village.lessons.put(second, l);
        });
        long ends = a.village().lessons.get(second).endsAt;
        ok(membership(a, "askHelp", "unit", "library", "target", 0));
        long id = b.get("/v1/alliance").body().get("helps").get(0).get("id").asLong();
        assertEquals("FACILITY_REQUIRED", membership(b, "help", "target", id).code());
        b.edit(h -> {
            house(h.village, "parliament", 1);
            Village.Building p = h.village.buildings.stream().filter(x -> x.type.equals("parliament")).findFirst().orElseThrow();
            p.level = 0;
            p.job = new Village.Job();
            p.job.startedAt = clock.now;
            p.job.endsAt = clock.now + 1_000;
        });
        clock.forward(2_000);
        ok(membership(b, "help", "target", id));
        assertEquals(ends - 60 * 60_000L, a.village().lessons.get(second).endsAt);
    }

    @Test
    void whoLeavesTakesTheirRequestsAlong() {
        List<Player> us = parliament(3);
        Player b = us.get(1);
        pass(b, "{\"l-helpbuilding\":1}");
        int farm = b.village().buildings.get(1).id;
        b.edit(h -> {
            h.village.at(farm).job = new Village.Job();
            h.village.at(farm).job.endsAt = clock.now + 10 * HOUR;
        });
        ok(membership(b, "askHelp", "unit", "building", "target", farm));
        assertEquals(1, us.get(0).town().get("membership").get("helps").asInt());
        ok(membership(b, "leave"));
        assertEquals(0, us.get(0).town().get("membership").get("helps").asInt());
    }
}
