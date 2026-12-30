package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.BoonDef;
import com.astra.content.Content.CommitteeDef;
import com.astra.content.Content.InviteDef;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Who sits in the Council Chambers, what they give together, and how others come. */
class CouncilTest {
    static final Council COUNCIL = RULES.council;
    static final Content.CouncilDef DEF = CONTENT.council;
    static final List<Content.FindDef> PEOPLE = CONTENT.growth.finds.stream().filter(f -> f.house.equals(Council.HOUSE)).toList();
    static final long DAY = 86_400_000L;

    Village v = developed(18);

    private static void ok(String code) {
        assertEquals("OK", code);
    }

    private String run(String type, String target, int building, int x, int y, long now) {
        return RULES.apply(v, act(type, target, building, x, y, 1), now);
    }

    private String invite(String way, int count, long now) {
        return RULES.apply(v, act("invite", way, 0, 0, 0, count), now);
    }

    /** The first kind of growth that a boon speaks of. */
    private static String first(BoonDef b) {
        return CONTENT.aid(b.benefit).kinds.get(0);
    }

    private Village.Find somebody(String id, int rank, String wing) {
        Village.Find f = new Village.Find();
        f.id = v.nextId++;
        f.house = Council.HOUSE;
        f.kind = id;
        f.rank = rank;
        f.wing = wing;
        v.finds.add(f);
        return f;
    }

    private static CommitteeDef committee(String id) {
        return DEF.committees.stream().filter(c -> c.id.equals(id)).findFirst().orElseThrow();
    }

    /** Somebody with this duty who is not the head of the Committee, the n-th of them. */
    private static String with(String duty, CommitteeDef c, int n) {
        return PEOPLE.stream().filter(f -> f.duty.equals(duty) && !f.id.equals(c.head)).skip(n).findFirst().orElseThrow().id;
    }

    // ------------------------------------------------------------------ what everybody gives

    @Test
    void everyQualityBringsOneBenefitMoreAndMakesTheOthersStronger() {
        for (Content.FindDef d : PEOPLE) {
            for (String wing : List.of(Growth.HOME, Growth.WAR)) {
                List<BoonDef> gives = COUNCIL.benefits(d, wing);
                assertEquals(CONTENT.growth.rankMost, gives.size(), d.id);
                Village.Find f = somebody(d.id, 1, "");
                for (int rank = 1; rank <= CONTENT.growth.rankMost; rank++) {
                    f.rank = rank;
                    int here = rank;
                    for (int i = 0; i < gives.size(); i++) {
                        BoonDef b = gives.get(i);
                        assertEquals(i < rank, Council.worth(b, rank) > 0, d.id + " of rank " + rank + ": " + b.benefit);
                        assertTrue(rank == 1 || Council.worth(b, rank) >= Council.worth(b, rank - 1), d.id + ": " + b.benefit);
                        for (String kind : CONTENT.aid(b.benefit).kinds) {
                            int due = gives.stream().filter(o -> CONTENT.aid(o.benefit).kinds.contains(kind)).mapToInt(o -> o.amounts.get(here - 1)).sum();
                            assertEquals(due, COUNCIL.given(f, kind, wing, 0), d.id + " of rank " + rank + ": " + kind);
                        }
                    }
                }
                assertEquals(0, COUNCIL.given(f, "nothing", wing, 0));
            }
        }
    }

    @Test
    void eachChamberCountsForItself() {
        Village.Find f = somebody(PEOPLE.get(0).id, 5, "");
        Content.FindDef d = CONTENT.find(f.kind);
        String home = first(d.atHome.get(0));
        String war = first(d.atWar.get(0));
        int before = RULES.growth.sum(v, home, false);
        int beforeWar = RULES.growth.sum(v, war, true);
        ok(run("seat", "home", f.id, 0, 0, T0));
        assertTrue(COUNCIL.given(f, home, "home", 0) > 0);
        assertEquals(before + COUNCIL.given(f, home, "home", 0), RULES.growth.sum(v, home, false));
        assertEquals(beforeWar, RULES.growth.sum(v, war, true));
        ok(run("seat", "war", f.id, 0, 0, T0));
        assertTrue(COUNCIL.given(f, war, "war", 0) > 0);
        assertEquals(before, RULES.growth.sum(v, home, false));
        assertEquals(beforeWar + COUNCIL.given(f, war, "war", 0), RULES.growth.sum(v, war, true));
    }

    @Test
    void nobodySitsTwiceInOneChamberAndEveryChamberIsFullOneDay() {
        Village.Find a = somebody(PEOPLE.get(0).id, 1, "");
        Village.Find twin = somebody(PEOPLE.get(0).id, 2, "");
        ok(run("seat", "home", a.id, 0, 0, T0));
        assertEquals("ALREADY_DONE", run("seat", "home", a.id, 0, 0, T0));
        assertEquals("TWICE", run("seat", "home", twin.id, 0, 0, T0));
        ok(run("seat", "war", twin.id, 0, 0, T0));
        int seats = RULES.growth.seats(v, Council.HOUSE);
        for (int i = 1; i < seats; i++) {
            ok(run("seat", "home", somebody(PEOPLE.get(i).id, 1, "").id, 0, 0, T0));
        }
        assertEquals("CAPACITY", run("seat", "home", somebody(PEOPLE.get(seats).id, 1, "").id, 0, 0, T0));
    }

    // ------------------------------------------------------------------ Committees

    @Test
    void aCommitteeNeedsItsHeadAndGivesABonusForEveryDuty() {
        for (CommitteeDef c : DEF.committees) {
            v.finds.clear();
            List<Village.Find> members = new ArrayList<>();
            for (int i = 0; i < c.duties.size(); i++) {
                String duty = c.duties.get(i);
                int before = (int) c.duties.subList(0, i).stream().filter(duty::equals).count();
                members.add(somebody(with(duty, c, before), 3, c.wing));
            }
            for (BoonDef b : c.gives) {
                assertEquals(0, COUNCIL.adds(v, c, first(b)), c.name + " without its head");
            }
            assertEquals(0, COUNCIL.filled(v, c));
            Village.Find head = somebody(c.head, 5, c.wing);
            assertEquals(c.duties.size(), COUNCIL.filled(v, c), c.name);
            assertEquals(1, COUNCIL.working(v), c.name);
            assertEquals(c.duties.size() - 1, c.gives.size(), "the last duty brings the capstone: " + c.name);
            for (BoonDef b : c.gives) {
                assertEquals(b.amounts.get(0), COUNCIL.adds(v, c, first(b)), c.name);
            }
            String capstone = first(c.capstone);
            assertEquals(c.capstone.amounts.get(2), COUNCIL.adds(v, c, capstone), "the lowest quality decides");
            members.get(0).rank = 1;
            assertEquals(c.capstone.amounts.get(0), COUNCIL.adds(v, c, capstone));
            // what counts is in the sum, on top of what everybody gives alone
            boolean war = c.wing.equals("war");
            int alone = v.finds.stream().mapToInt(f -> COUNCIL.given(f, capstone, c.wing, 0)).sum();
            assertEquals(alone + c.capstone.amounts.get(0), COUNCIL.sum(v, capstone, c.wing));
            assertEquals(0, COUNCIL.sum(v, capstone, war ? "home" : "war"));

            members.get(members.size() - 1).wing = "";
            assertEquals(c.duties.size() - 1, COUNCIL.filled(v, c));
            assertEquals(0, COUNCIL.adds(v, c, capstone), "no capstone while a duty is open");
            for (int i = 0; i < c.gives.size(); i++) {
                assertEquals(i < c.duties.size() - 1 ? c.gives.get(i).amounts.get(0) : 0, COUNCIL.adds(v, c, first(c.gives.get(i))));
            }
            head.wing = war ? "home" : "war";
            assertEquals(0, COUNCIL.filled(v, c), "its head sits in the other chamber");
        }
    }

    /** One point more for every benefit that somebody has opened; what a Committee adds stays as it is. */
    @Test
    void aLawMakesCouncilorsBetterAndNoCommittee() {
        CommitteeDef c = committee("bruce");
        somebody(c.head, 5, c.wing);
        somebody(with("leader", c, 0), 2, c.wing);
        somebody(with("leader", c, 1), 3, c.wing);
        assertEquals(1, COUNCIL.working(v));
        Set<String> kinds = new HashSet<>();
        v.finds.forEach(f -> COUNCIL.benefits(CONTENT.find(f.kind), c.wing).forEach(b -> kinds.addAll(CONTENT.aid(b.benefit).kinds)));
        c.gives.forEach(b -> kinds.addAll(CONTENT.aid(b.benefit).kinds));
        java.util.Map<String, Integer> before = new java.util.TreeMap<>();
        kinds.forEach(kind -> before.put(kind, COUNCIL.sum(v, kind, c.wing)));
        v.laws.put("l-council", CONTENT.laws.most);
        assertEquals(1, RULES.laws.sum(v, "councilors"));
        for (String kind : kinds) {
            long open = v.finds.stream().mapToLong(f -> COUNCIL.benefits(CONTENT.find(f.kind), c.wing).stream().filter(b -> Council.worth(b, f.rank) > 0 && CONTENT.aid(b.benefit).kinds.contains(kind)).count()).sum();
            assertEquals(before.get(kind) + open, COUNCIL.sum(v, kind, c.wing), kind);
        }
        assertTrue(c.gives.stream().anyMatch(b -> COUNCIL.sum(v, first(b), c.wing) == before.get(first(b))), "something only the Committee gives");
    }

    @Test
    void nobodyTakesCareOfTwoDutiesAndTheHeadOfNone() {
        CommitteeDef bruce = committee("bruce");
        assertEquals("leader", CONTENT.find(bruce.head).duty, "the head has the duty that is asked for");
        assertEquals(List.of("leader", "leader"), bruce.duties);
        somebody(bruce.head, 5, "home");
        assertEquals(0, COUNCIL.filled(v, bruce));
        Village.Find one = somebody(with("leader", bruce, 0), 2, "home");
        assertEquals(1, COUNCIL.filled(v, bruce));
        assertEquals(one, COUNCIL.member(v, bruce, 0));
        assertNull(COUNCIL.member(v, bruce, 1));
        Village.Find two = somebody(with("leader", bruce, 1), 4, "home");
        Village.Find three = somebody(with("leader", bruce, 2), 3, "home");
        assertEquals(List.of(two, three), List.of(COUNCIL.member(v, bruce, 0), COUNCIL.member(v, bruce, 1)), "the best ones count");
        assertEquals(3, COUNCIL.lowest(v, bruce));
    }

    @Test
    void theGuideHearsOfTheFirstCommittee() {
        CommitteeDef c = committee("hungdao");
        ok(run("seat", "home", somebody(c.head, 1, "").id, 0, 0, T0));
        assertEquals(0, v.stats.getOrDefault("committees", 0L));
        ok(run("seat", "home", somebody(with("warrior", c, 0), 1, "").id, 0, 0, T0));
        assertEquals(1, v.stats.get("committees"));
        assertTrue(CONTENT.quests.stream().anyMatch(q -> q.stat.equals("committees")));
    }

    // ------------------------------------------------------------------ recruiting, fusion, exchange

    @Test
    void aFewComeForNothingEveryDayAndOnlyWhereThereIsRoom() {
        InviteDef free = COUNCIL.way(Council.FREE);
        for (int i = 0; i < free.perDay; i++) {
            assertEquals(free.perDay - i, COUNCIL.visits(v, T0 + i));
            ok(invite(free.id, 1, T0 + i));
        }
        assertEquals(free.perDay, v.finds.size());
        assertEquals(free.perDay, v.received);
        v.finds.forEach(f -> assertTrue(f.rank >= 1 && !CONTENT.find(f.kind).duty.isEmpty()));
        assertEquals("NOT_DONE", invite(free.id, 1, T0 + DAY - 1));
        ok(invite(free.id, 1, T0 + DAY));
        assertEquals(free.perDay - 1, COUNCIL.visits(v, T0 + DAY), "a new day begins with the first of them");
        while (v.finds.size() < RULES.growth.spare(v, Council.HOUSE)) {
            somebody(PEOPLE.get(0).id, 1, "");
        }
        assertEquals("LIMIT_REACHED", invite(free.id, 1, T0 + 2 * DAY));
        v.finds.get(0).wing = "home";
        ok(invite(free.id, 1, T0 + 2 * DAY));
    }

    @Test
    void forCrownsBetterOnesComeAndElevenForThePriceOfTen() {
        for (InviteDef r : DEF.recruits) {
            assertEquals(100, r.odds.stream().mapToInt(o -> o).sum(), r.id);
            if (r.perDay > 0) {
                assertEquals("BAD_REQUEST", invite(r.id, 11, T0), "those who cost nothing come one by one");
                continue;
            }
            int[] came = new int[CONTENT.growth.rankMost + 1];
            int rounds = 400;
            for (int i = 0; i < rounds; i++) {
                v.finds.clear();
                v.resources.put("crowns", (long) r.manyCrowns);
                ok(invite(r.id, r.many, T0));
                assertEquals(0, v.amount("crowns"));
                assertEquals(r.many, v.finds.size());
                v.finds.forEach(f -> came[f.rank]++);
            }
            for (int q = 1; q < came.length; q++) {
                assertEquals(r.odds.get(q - 1) / 100.0, came[q] / (double) (rounds * r.many), .03, r.id + " " + q);
            }
            v.finds.clear();
            v.resources.put("crowns", r.crowns - 1L);
            assertEquals("NOT_ENOUGH", invite(r.id, 1, T0));
            v.resources.put("crowns", (long) r.crowns);
            ok(invite(r.id, 1, T0));
            assertEquals(1, v.finds.size());
            assertEquals("BAD_REQUEST", invite(r.id, 2, T0));
        }
        assertEquals("BAD_REQUEST", invite("", 1, T0));
        v.buildings.removeIf(b -> b.type.equals(Council.HOUSE));
        assertEquals("FACILITY_REQUIRED", invite(Council.PAID, 1, T0));
    }

    @Test
    void threeOfOneQualityBecomeOneOfTheSameOrTheNext() {
        int rounds = 4_000;
        for (int quality = 1; quality <= CONTENT.growth.rankMost; quality++) {
            int better = 0;
            Set<String> came = new HashSet<>();
            for (int i = 0; i < rounds; i++) {
                v.finds.clear();
                int q = quality;
                int[] ids = IntStream.range(0, 3).map(n -> somebody(PEOPLE.get(n).id, q, "").id).toArray();
                ok(run("fuse", "", ids[0], ids[1], ids[2], T0));
                assertEquals(1, v.finds.size());
                Village.Find f = v.finds.get(0);
                assertTrue(f.rank == quality || f.rank == quality + 1);
                better += f.rank - quality;
                came.add(f.kind);
            }
            assertEquals(DEF.better.get(quality - 1) / 100.0, better / (double) rounds, .03, "quality " + quality);
            assertEquals(PEOPLE.size(), came.size(), "anybody can come");
            assertEquals(rounds, COUNCIL.fusions(v, quality));
        }
    }

    @Test
    void fusionTakesNobodyFromTheirPlace() {
        Village.Find a = somebody(PEOPLE.get(0).id, 1, "");
        Village.Find b = somebody(PEOPLE.get(0).id, 1, "");
        Village.Find c = somebody(PEOPLE.get(1).id, 1, "home");
        Village.Find d = somebody(PEOPLE.get(2).id, 2, "");
        assertEquals("BAD_REQUEST", run("fuse", "", a.id, b.id, b.id, T0), "one of them twice");
        assertEquals("BAD_REQUEST", run("fuse", "", a.id, b.id, 0, T0));
        assertEquals("BAD_REQUEST", run("fuse", "", a.id, b.id, d.id, T0), "two qualities");
        assertEquals("BUSY", run("fuse", "", a.id, b.id, c.id, T0));
        Village.Find artifact = somebody(CONTENT.growth.finds.get(0).id, 1, "");
        artifact.house = Museum.HOUSE;
        assertEquals("BAD_REQUEST", run("fuse", "", a.id, b.id, artifact.id, T0));
        assertEquals(5, v.finds.size());
        ok(run("seat", "", c.id, 0, 0, T0));
        ok(run("fuse", "", a.id, b.id, c.id, T0));
        assertEquals(3, v.finds.size());
        for (String type : List.of("unlock", "sell", "display", "reroll", "levelUp", "pick")) {
            assertEquals("BAD_REQUEST", run(type, "", d.id, 0, 0, T0), type + " is for artifacts");
        }
    }

    @Test
    void afterManyFusionsOneOfTheNextQualityComesForNothing() {
        assertEquals("NOT_DONE", run("fuseGift", "", 0, 2, 0, T0));
        v.fused.put("2", DEF.giftAfter + 3);
        ok(run("fuseGift", "", 0, 2, 0, T0));
        assertEquals(3, v.finds.get(0).rank);
        assertEquals(3, COUNCIL.fusions(v, 2));
        v.fused.put("5", DEF.giftAfter);
        ok(run("fuseGift", "", 0, 5, 0, T0));
        assertEquals(5, v.finds.get(1).rank, "there is nothing above Legendary");
        assertEquals("NOT_DONE", run("fuseGift", "", 0, 6, 0, T0));
    }

    @Test
    void whoeverIsRareCanBeExchangedForADay() {
        v.fused.put("" + (DEF.exchangeFrom - 1), DEF.giftAfter);
        ok(run("fuseGift", "", 0, DEF.exchangeFrom - 1, 0, T0));
        Village.Find f = v.finds.get(0);
        assertEquals(DEF.exchangeFrom, f.rank);
        long crowns = DEF.exchangeCrowns.stream().mapToLong(p -> p).sum();
        v.resources.put("crowns", crowns);
        for (int i = 0; i < DEF.exchangeCrowns.size(); i++) {
            String before = f.kind;
            boolean last = COUNCIL.chooses(f);
            assertEquals(i == DEF.exchangeCrowns.size() - 1, last);
            ok(run("exchange", "", f.id, 0, 0, T0 + 1));
            crowns -= DEF.exchangeCrowns.get(i);
            assertEquals(crowns, v.amount("crowns"));
            assertEquals(last, before.equals(f.kind), "after the last time there is a choice");
            assertEquals(DEF.exchangeFrom, f.rank);
            assertTrue(v.met.containsKey(f.kind), "everybody who came is remembered");
        }
        assertEquals(DEF.exchangeOffers, new HashSet<>(v.offers).size());
        assertFalse(v.offers.contains(f.kind));
        assertEquals("NOTHING_THERE", run("exchange", f.kind, f.id, 0, 0, T0 + 1), "not one of them");
        String chosen = v.offers.get(DEF.exchangeOffers - 1);
        ok(run("exchange", chosen, f.id, 0, 0, T0 + 2 * DAY));
        assertEquals(chosen, f.kind);
        assertTrue(v.met.containsKey(chosen));
        assertTrue(v.offers.isEmpty());
        assertEquals("NOTHING_THERE", run("exchange", "", f.id, 0, 0, T0 + 1), "not more often");
        f.turns = 0;
        ok(run("seat", "home", f.id, 0, 0, T0));
        assertEquals("BUSY", run("exchange", "", f.id, 0, 0, T0 + 1));
        ok(run("seat", "", f.id, 0, 0, T0));
        v.resources.put("crowns", 0L);
        assertEquals("NOT_ENOUGH", run("exchange", "", f.id, 0, 0, T0 + 1));
        assertEquals("NOTHING_THERE", run("exchange", "", f.id, 0, 0, T0 + DEF.exchangeHours * 3_600_000L), "too late");
        assertEquals("NOTHING_THERE", run("exchange", "", somebody(PEOPLE.get(0).id, 2, "").id, 0, 0, T0), "too common");
    }

    // ------------------------------------------------------------------ the collection

    @Test
    void theCollectionThanksForEverybodyOnceAndForEveryMilestone() {
        assertEquals("NOTHING_THERE", run("welcome", "", 0, 0, 0, T0));
        ok(invite(Council.PAID, 11, T0));
        assertEquals(v.finds.stream().map(f -> f.kind).distinct().count(), v.met.size());
        long due = v.met.values().stream().mapToLong(q -> DEF.welcome.get(q - 1)).sum();
        assertEquals(due, COUNCIL.welcomes(v));
        long crowns = v.amount("crowns");
        ok(run("welcome", "", 0, 0, 0, T0));
        assertEquals(crowns + due, v.amount("crowns"));
        assertEquals("NOTHING_THERE", run("welcome", "", 0, 0, 0, T0));

        v.received = 0;
        for (Content.MilestoneDef m : DEF.milestones) {
            v.received = Math.max(v.received, m.count - 1);
            assertEquals("NOT_DONE", run("milestone", "", 0, 0, 0, T0));
            v.received = m.count;
            v.finds.clear();
            crowns = v.amount("crowns");
            ok(run("milestone", "", 0, 0, 0, T0));
            assertEquals(crowns + m.brings.loot.getOrDefault("crowns", 0L), v.amount("crowns"));
            m.brings.items.forEach((item, n) -> assertTrue(v.bag.get(item) >= n, item));
            assertEquals(m.cards, v.finds.size());
            assertEquals(m.count + m.cards, v.received, "whoever comes with a milestone counts as well");
        }
        assertEquals("NOT_DONE", run("milestone", "", 0, 0, 0, T0), "that was the last one");
        assertNull(COUNCIL.next(v));
    }

    /** A device never knows who comes; everything it can know is the same as on the server. */
    @Test
    void aDeviceWaitsForTheServerToSayWhoCame() {
        for (int quality : new int[] {1, 4}) {
            for (int n = 0; n < 3; n++) {
                somebody(PEOPLE.get(n).id, quality, "");
            }
        }
        v.finds.get(3).until = T0 + DAY;
        v.fused.put("1", DEF.giftAfter);
        v.nextVisit = 0;
        Village device = v;
        List<Integer> ids = v.finds.stream().map(f -> f.id).toList();
        device.luck = 0;
        ok(invite(Council.FREE, 1, T0));
        ok(run("fuse", "", ids.get(0), ids.get(1), ids.get(2), T0));
        ok(run("fuseGift", "", 0, 1, 0, T0));
        ok(run("exchange", "", ids.get(3), 0, 0, T0));
        assertEquals(0, device.luck);
        List<Village.Find> covered = device.finds.stream().filter(f -> f.kind.isEmpty()).toList();
        assertEquals(1 + 3, covered.size());
        for (Village.Find f : covered) {
            assertEquals("BAD_REQUEST", run("seat", "home", f.id, 0, 0, T0));
            assertEquals("BAD_REQUEST", run("dismiss", "", f.id, 0, 0, T0));
        }
        assertTrue(device.met.isEmpty());
        device.visits = COUNCIL.way(Council.FREE).perDay;
        device.received = 0;
        assertFalse(COUNCIL.waits(device, T0));
    }
}
