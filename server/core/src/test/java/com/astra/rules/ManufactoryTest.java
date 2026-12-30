package com.astra.rules;

import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.stand;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.Order;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Materials, components, munitions: what the Manufactory makes, and what whoever carries it gets. */
class ManufactoryTest {
    private static final Content CONTENT = VillageRulesTest.CONTENT;
    private static final VillageRules RULES = VillageRulesTest.RULES;
    private static final Manufactory SHOP = RULES.manufactory;
    private static final Content.ManufactoryDef DEF = CONTENT.manufactory;
    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;

    private final Village v = developed(18);

    /** Puts a munition into somebody's hands without asking what it costs. */
    static Village.Piece carry(Village v, String munition, int level, String who, int place) {
        Village.Piece p = new Village.Piece();
        p.id = v.nextId++;
        p.kind = munition;
        p.level = level;
        p.on = who;
        p.place = place;
        v.pieces.add(p);
        return p;
    }

    private String run(String type, String target, int building, int x, int count, long now) {
        return RULES.apply(v, act(type, target, building, x, 0, count), now);
    }

    private static void ok(String code) {
        assertEquals("OK", code);
    }

    private Village.Building house() {
        return v.buildings.stream().filter(b -> b.type.equals(Growth.MANUFACTORY)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ materials

    @Test
    void aSlotGoesOnUntilItIsFull() {
        ok(run("produce", "iron", 0, 0, 1, T0));
        Village.Line l = v.lines.get(0);
        Content.MaterialDef iron = CONTENT.material("iron");
        assertEquals(40 * MINUTE, SHOP.batchMs(v, iron));
        assertEquals(10, SHOP.full(v, iron), "a slot holds a hundred pieces");
        assertEquals("NOTHING_THERE", run("materials", "", 0, 0, 1, T0 + 40 * MINUTE - 1));
        long before = v.amount("iron");
        ok(run("materials", "", 0, 0, 1, T0 + 100 * MINUTE));
        assertEquals(before + 2 * DEF.batch, v.amount("iron"));
        assertEquals(T0 + 80 * MINUTE, l.since, "the batch that is half done goes on");
        assertEquals(l.since + 400 * MINUTE, SHOP.fullAt(v, l));
        long late = T0 + 100 * HOUR;
        assertEquals(10, SHOP.finished(v, l, late));
        ok(run("materials", "", 0, -1, 1, late));
        assertEquals(before + 12 * DEF.batch, v.amount("iron"));
        assertEquals(late, l.since, "a slot that stood still begins anew");
        assertEquals(12 * DEF.batch, v.stats.get("got:materials"));
    }

    @Test
    void anotherMaterialBringsInWhatIsFinished() {
        ok(run("produce", "iron", 0, 2, 1, T0));
        assertEquals(3, v.lines.size());
        assertEquals("ALREADY_DONE", run("produce", "iron", 0, 2, 1, T0 + 1));
        long iron = v.amount("iron");
        ok(run("produce", "carbon", 0, 2, 1, T0 + 41 * MINUTE));
        assertEquals(iron + DEF.batch, v.amount("iron"));
        assertEquals(T0 + 41 * MINUTE, v.lines.get(2).since);
        ok(run("produce", "", 0, 2, 1, T0 + 50 * MINUTE));
        assertEquals("NOTHING_THERE", run("materials", "", 0, -1, 1, T0 + 100 * HOUR));
        assertEquals("BAD_REQUEST", run("produce", "gold", 0, 0, 1, T0));
        assertEquals("BAD_REQUEST", run("produce", "iron", 0, SHOP.slots(v), 1, T0));
        assertEquals("BAD_REQUEST", run("produce", "iron", 0, -1, 1, T0));
        assertEquals("BAD_REQUEST", run("materials", "", 0, 3, 1, T0));
    }

    @Test
    void theLevelOfTheManufactoryOpensSlotsAndMaterials() {
        v.resources.put("crowns", 90_000L);
        for (int level = 1; level <= DEF.production.size(); level++) {
            house().level = level;
            int slots = DEF.production.get(level - 1);
            assertEquals(slots, SHOP.slots(v));
            assertEquals(DEF.assembly.get(level - 1), SHOP.benches(v));
            v.lines.clear();
            ok(run("produce", "iron", 0, slots - 1, 1, T0));
            assertEquals("BAD_REQUEST", run("produce", "iron", 0, slots, 1, T0));
            for (Content.MaterialDef m : DEF.materials) {
                assertEquals(m.level > level ? "FACILITY_REQUIRED" : "OK", run("produce", m.id, 0, 0, 1, T0), m.id);
                v.lines.clear();
                assertEquals(m.level > level ? "FACILITY_REQUIRED" : "OK", run("buyMaterial", m.id, 0, 0, 1, T0), m.id);
            }
        }
        v.buildings.remove(house());
        assertEquals(0, SHOP.slots(v) + SHOP.benches(v));
        assertEquals("BAD_REQUEST", run("produce", "iron", 0, 0, 1, T0));
    }

    /** A law or a technology that makes it faster gives nothing away for the time before, and takes nothing. */
    @Test
    void whatIsHalfDoneStaysHalfDoneWhenThePaceChanges() {
        ok(run("produce", "platinum", 0, 0, 1, T0));
        long now = T0 + 10 * HOUR; // two and a half batches
        Village before = v;
        Content own = Content.loadBundled();
        VillageRules rules = new VillageRules(own);
        List<Long> done = rules.manufactory.progress(before, now);
        Content.GainDef gain = new Content.GainDef();
        gain.kind = "rate:materials";
        gain.tenths = 1_000;
        gain.subject = own.growth.subjects.get(0).id;
        own.kind("rate:materials").taught = List.of(gain);
        before.learned.put(gain.subject, 1);
        rules.manufactory.resume(before, done, now);
        assertEquals(2 * HOUR, rules.manufactory.batchMs(before, own.material("platinum")));
        assertEquals(2, rules.manufactory.finished(before, before.lines.get(0), now));
        assertEquals(2, rules.manufactory.finished(before, before.lines.get(0), now + HOUR - 2));
        assertEquals(3, rules.manufactory.finished(before, before.lines.get(0), now + HOUR));
    }

    @Test
    void anUpgradeOfTheManufactoryKeepsWhatIsInItsSlots() {
        Village.Building b = house();
        b.level = 4;
        ok(run("produce", "iron", 0, 0, 1, T0));
        long now = T0 + 3 * HOUR;
        int waits = SHOP.finished(v, v.lines.get(0), now);
        b.job = new Village.Job();
        b.job.startedAt = T0;
        b.job.endsAt = now;
        RULES.settle(v, now);
        assertEquals(5, b.level);
        assertEquals(waits, SHOP.finished(v, v.lines.get(0), now));
        assertEquals(4, waits, "forty minutes each");
    }

    @Test
    void crownsBuyBatches() {
        long crowns = v.amount("crowns");
        long iron = v.amount("iron");
        ok(run("buyMaterial", "iron", 0, 0, 3, T0));
        assertEquals(crowns - 3 * CONTENT.material("iron").crowns, v.amount("crowns"));
        assertEquals(iron + 3 * DEF.batch, v.amount("iron"));
        assertEquals("BAD_REQUEST", run("buyMaterial", "iron", 0, 0, 0, T0));
        assertEquals("BAD_REQUEST", run("buyMaterial", "module", 0, 0, 1, T0), "components are made, not bought");
        v.resources.put("crowns", 1L);
        assertEquals("NOT_ENOUGH", run("buyMaterial", "platinum", 0, 0, 1, T0));
    }

    @Test
    void crownsBringMissingMaterialsInWholeBatches() {
        Content.ComponentDef c = CONTENT.component("stainlesssteel");
        long lacks = 3;
        c.ingredients.forEach((m, n) -> v.resources.put(m, n - lacks));
        long price = c.ingredients.keySet().stream().mapToLong(m -> CONTENT.material(m).crowns).sum();
        long crowns = v.amount("crowns");
        Action a = act("assemble", c.id, 0, 0, 0, 1);
        assertEquals("NOT_ENOUGH", RULES.apply(v, a, T0));
        assertEquals(price, RULES.haste.worth(v, RULES.lacks(v, a, T0)), "one batch of each");
        a.crowns = true;
        ok(RULES.apply(v, a, T0));
        assertEquals(crowns - price, v.amount("crowns"));
        c.ingredients.keySet().forEach(m -> assertEquals(DEF.batch - lacks, v.amount(m), "the rest of the batch stays: " + m));
    }

    @Test
    void crownsBringOnlyWhatTheManufactoryCanMake() {
        long one = CONTENT.material("iron").crowns;
        assertEquals(one, RULES.haste.worth(v, Map.of("iron", 1L)));
        assertEquals(one, RULES.haste.worth(v, Map.of("iron", (long) DEF.batch)));
        assertEquals(2 * one, RULES.haste.worth(v, Map.of("iron", DEF.batch + 1L)));
        assertEquals(-1, RULES.haste.worth(v, Map.of("module", 1L)), "components are made, not bought");
        Content.MaterialDef last = DEF.materials.stream().max(Comparator.comparingInt(m -> m.level)).orElseThrow();
        house().level = last.level - 1;
        assertEquals(-1, RULES.haste.worth(v, Map.of("iron", 1L, last.id, 1L)), last.id);
        assertEquals(one, RULES.haste.worth(v, Map.of("iron", 1L)));
        v.buildings.remove(house());
        assertEquals(-1, RULES.haste.worth(v, Map.of("iron", 1L)), "without a Manufactory nobody makes it");
    }

    @Test
    void theSignShowsTheFullestSlot() {
        assertEquals("", SHOP.ready(v, T0));
        ok(run("produce", "platinum", 0, 0, 1, T0));
        ok(run("produce", "iron", 0, 1, 1, T0));
        int tenth = (SHOP.full(v, CONTENT.material("iron")) + 9) / 10;
        long there = T0 + tenth * SHOP.batchMs(v, CONTENT.material("iron"));
        assertEquals("", SHOP.ready(v, there - 1), "a few pieces are not worth a sign");
        assertEquals("iron", SHOP.ready(v, there));
        ok(run("materials", "", 0, -1, 1, there));
        assertEquals("", SHOP.ready(v, there));
    }

    // ------------------------------------------------------------------ components

    @Test
    void componentsAreMadeOfMaterials() {
        Content.ComponentDef c = CONTENT.component("stainlesssteel");
        Map<String, Long> had = new TreeMap<>(v.resources);
        ok(run("assemble", c.id, 0, 0, 3, T0));
        c.ingredients.forEach((m, n) -> assertEquals(had.get(m) - 3 * n, v.amount(m), m));
        long each = c.minutes * MINUTE;
        long end = T0 + 3 * each;
        Village.Assembly order = v.assemblies.get(0);
        assertEquals(end, order.endsAt);
        RULES.settle(v, T0 + each - 1);
        assertEquals(had.get(c.id), v.amount(c.id));
        RULES.settle(v, T0 + each);
        assertEquals(had.get(c.id) + DEF.batch, v.amount(c.id), "every batch comes in as soon as it is finished");
        assertEquals(List.of(2L, T0 + each, end), List.of((long) order.count, order.startedAt, order.endsAt));
        RULES.settle(v, end - 1);
        assertEquals(had.get(c.id) + 2 * DEF.batch, v.amount(c.id));
        RULES.settle(v, end);
        assertEquals(had.get(c.id) + 3 * DEF.batch, v.amount(c.id));
        assertTrue(v.assemblies.isEmpty());
        assertEquals(3 * DEF.batch, v.stats.get("assembled"));
        assertEquals("BAD_REQUEST", run("assemble", c.id, 0, 0, DEF.orderMost + 1, end));
        assertEquals("BAD_REQUEST", run("assemble", "iron", 0, 0, 1, end));
    }

    @Test
    void anOrderCanBeCalledOffAndHurried() {
        Content.ComponentDef c = CONTENT.component("titaniumalloy");
        Map<String, Long> had = new TreeMap<>(v.resources);
        ok(run("assemble", c.id, 0, 0, 2, T0));
        int id = v.assemblies.get(0).id;
        assertEquals("NOTHING_THERE", run("cancelAssembly", "", id + 1, 0, 1, T0));
        ok(run("cancelAssembly", "", id, 0, 1, T0 + MINUTE));
        assertEquals(had, v.resources, "everything is paid back");
        v.resources.put("crowns", 90_000L);
        had.put("crowns", 90_000L);
        ok(run("assemble", c.id, 0, 0, 2, T0));
        ok(run("cancelAssembly", "", v.assemblies.get(0).id, 0, 1, T0 + c.minutes * MINUTE));
        c.ingredients.forEach((m, n) -> assertEquals(had.get(m) - n, v.amount(m), "one batch is made, the other is paid back: " + m));
        v.resources.putAll(had);
        ok(run("assemble", c.id, 0, 0, 2, T0));
        id = v.assemblies.get(0).id;
        long crowns = v.amount("crowns");
        ok(run("finish", Manufactory.ORDER, id, 0, 1, T0));
        assertTrue(v.amount("crowns") < crowns);
        assertEquals(had.get(c.id) + 2 * DEF.batch, v.amount(c.id));
        assertTrue(v.assemblies.isEmpty());
    }

    @Test
    void everyBenchTakesOneOrder() {
        house().level = 2;
        assertEquals(2, SHOP.benches(v));
        ok(run("assemble", "stainlesssteel", 0, 0, 1, T0));
        ok(run("assemble", "stainlesssteel", 0, 0, 1, T0));
        assertEquals("BUSY", run("assemble", "stainlesssteel", 0, 0, 1, T0));
        assertEquals("FACILITY_REQUIRED", run("assemble", "processor", 0, 0, 1, T0));
        v.resources.put("iron", 0L);
        v.assemblies.clear();
        assertEquals("NOT_ENOUGH", run("assemble", "stainlesssteel", 0, 0, 1, T0));
    }

    // ------------------------------------------------------------------ munitions

    @Test
    void theManufactoryDecidesHowFarMunitionsGo() {
        for (Content.CurrencyDef c : CONTENT.currencies) {
            v.resources.put(c.id, 9_000_000L);
        }
        assertEquals(20, DEF.munitions.get(0).recipes.size());
        for (Content.MunitionDef m : DEF.munitions) {
            v.pieces.clear();
            for (int level = 1; level <= DEF.production.size(); level++) {
                house().level = level;
                if (level < m.level) {
                    assertEquals("FACILITY_REQUIRED", run("forge", m.id, 0, 0, 1, T0), m.id);
                    continue;
                }
                while (v.pieces.isEmpty() || v.pieces.get(0).level < m.recipes.size()) { // whoever knows the munition knows all its levels
                    ok(run("forge", m.id, v.pieces.isEmpty() ? 0 : v.pieces.get(0).id, 0, 1, T0));
                }
                assertEquals("MAX_LEVEL", run("forge", "", v.pieces.get(0).id, 0, 1, T0), m.id + " at level " + level);
            }
            assertEquals(1, v.pieces.size());
        }
    }

    @Test
    void aMunitionTakesWhatItsRecipeSays() {
        Content.MunitionDef m = CONTENT.munition("m-optics");
        for (int level = 1; level <= m.recipes.size(); level++) {
            Map<String, Long> had = new TreeMap<>(v.resources);
            Map<String, Long> price = m.recipes.get(level - 1);
            assertFalse(price.isEmpty());
            price.forEach((what, n) -> v.resources.put(what, n - 1));
            int piece = v.pieces.isEmpty() ? 0 : v.pieces.get(0).id;
            assertEquals("NOT_ENOUGH", run("forge", m.id, piece, 0, 1, T0));
            price.forEach((what, n) -> v.resources.put(what, n));
            ok(run("forge", m.id, piece, 0, 1, T0));
            price.keySet().forEach(what -> assertEquals(0, v.amount(what), what));
            v.resources.putAll(had);
        }
        assertEquals(20, v.pieces.get(0).level);
        assertEquals(20, v.stats.get("forged"));
        assertEquals("BAD_REQUEST", run("forge", m.id, 987_654, 0, 1, T0));
        assertEquals("BAD_REQUEST", run("forge", "sword", 0, 0, 1, T0));
    }

    @Test
    void whatIsTrackedIsForgottenOnceItIsMade() {
        assertNull(SHOP.goal(v));
        ok(run("track", "m-kit", 0, 0, 1, T0));
        assertEquals(CONTENT.munition("m-kit").recipes.get(0), SHOP.goal(v));
        ok(run("forge", "m-kit", 0, 0, 1, T0));
        assertNull(SHOP.goal(v));
        Village.Piece p = v.pieces.get(0);
        assertEquals("BAD_REQUEST", run("track", "m-optics", p.id, 0, 1, T0), "that is another munition");
        ok(run("track", "m-kit", p.id, 0, 1, T0));
        assertEquals(CONTENT.munition("m-kit").recipes.get(1), SHOP.goal(v));
        ok(run("salvage", "", p.id, 0, 1, T0));
        assertNull(SHOP.goal(v));
        ok(run("track", "m-kit", 0, 0, 1, T0));
        ok(run("track", "", 0, 0, 1, T0));
        assertEquals("", v.tracked);
    }

    @Test
    void halfOfAllMaterialsComesBack() {
        Content.MunitionDef m = CONTENT.munition("m-plating");
        Map<String, Long> all = new TreeMap<>();
        for (int i = 0; i < 6; i++) {
            m.recipes.get(i).forEach((what, n) -> {
                Content.ComponentDef c = CONTENT.component(what);
                if (c == null) {
                    all.merge(what, n, Long::sum);
                } else {
                    c.ingredients.forEach((raw, each) -> all.merge(raw, each * n / DEF.batch, Long::sum));
                }
            });
        }
        assertTrue(all.remove("platinum") > 0, "Platinum is lost");
        Village.Piece p = carry(v, m.id, 6, "tower", 0);
        Map<String, Long> had = new TreeMap<>(v.resources);
        ok(run("salvage", "", p.id, 0, 1, T0));
        all.forEach((what, n) -> assertEquals(had.get(what) + n / 2, v.amount(what), what));
        assertEquals(had.get("platinum"), v.amount("platinum"));
        assertTrue(v.pieces.isEmpty());
        assertEquals("BAD_REQUEST", run("salvage", "", p.id, 0, 1, T0));
    }

    // ------------------------------------------------------------------ who carries them

    @Test
    void everybodyHasTwoPlacesForDifferentMunitions() {
        Village.Piece kit = carry(v, "m-kit", 1, "", 0);
        Village.Piece second = carry(v, "m-kit", 1, "", 0);
        Village.Piece rounds = carry(v, "m-explosive", 1, "", 0);
        Content.WearerDef soldier = CONTENT.wearer("soldier");
        int fits = Manufactory.needs(CONTENT.munition("m-kit"), "soldier");
        assertTrue(fits > 1 && fits < soldier.second);
        v.unitLevels.put("soldier", fits - 1);
        assertEquals(1, SHOP.places(v, "soldier"));
        assertEquals("FACILITY_REQUIRED", run("wear", "soldier", kit.id, 0, 1, T0), "a munition needs a level of the troops");
        v.unitLevels.put("soldier", soldier.second - 1);
        assertEquals("FACILITY_REQUIRED", run("wear", "soldier", kit.id, 1, 1, T0), "the second place opens with a higher one");
        v.unitLevels.put("soldier", CONTENT.unit("soldier").levels.size());
        v.unitLevels.put("archer", CONTENT.unit("archer").levels.size());
        assertEquals(2, SHOP.places(v, "soldier"));
        ok(run("wear", "soldier", kit.id, 0, 1, T0));
        assertEquals("TWICE", run("wear", "soldier", second.id, 1, 1, T0));
        assertFalse(Manufactory.laden(v, "soldier"));
        ok(run("wear", "soldier", rounds.id, 1, 1, T0));
        assertTrue(Manufactory.laden(v, "soldier"));
        ok(run("wear", "soldier", second.id, 0, 1, T0));
        assertEquals("", kit.on, "the other one of its kind makes room");
        assertEquals("BAD_REQUEST", run("wear", "soldier", kit.id, 2, 1, T0));
        assertEquals("BAD_REQUEST", run("wear", "cavalry", kit.id, 0, 1, T0), "it does not fit");
        ok(run("wear", "archer", kit.id, 0, 1, T0));
        ok(run("wear", "", kit.id, 0, 1, T0));
        assertEquals("NOTHING_THERE", run("wear", "", kit.id, 0, 1, T0));
        assertEquals(0, SHOP.places(v, "farm"));
    }

    @Test
    void whoIsNotThereYetCarriesNothing() {
        Village young = developed(9);
        Village.Piece p = carry(young, "m-jammer", 1, "", 0);
        assertEquals(0, SHOP.places(young, "transport"));
        assertEquals("FACILITY_REQUIRED", RULES.apply(young, act("wear", "transport", p.id, 0, 0, 1), T0));
        assertEquals(1, SHOP.places(young, "fighter"));
    }

    @Test
    void whatMunitionsGiveGoesIntoTheSameSum() {
        int before = RULES.growth.tenths(v, "hp:soldier", false);
        int war = RULES.growth.tenths(v, "hp:soldier", true);
        carry(v, "m-kit", 20, "soldier", 0);
        int hp = CONTENT.munition("m-kit").gives.stream().filter(g -> g.kind.equals("increase_hitpoints")).mapToInt(g -> g.tenths).sum();
        assertTrue(hp > 0);
        assertEquals(before + hp, RULES.growth.tenths(v, "hp:soldier", false));
        assertEquals(war + hp, RULES.growth.tenths(v, "hp:soldier", true));
        assertEquals(before, RULES.growth.tenths(v, "hp:archer", false), "only for whoever carries it");
        v.laws.put("l-munitions", CONTENT.laws.most);
        int more = RULES.laws.sum(v, "munitions");
        assertTrue(more > 0);
        long steps = CONTENT.munition("m-kit").gives.stream().filter(g -> g.kind.equals("increase_hitpoints")).count();
        assertTrue(steps > 1);
        assertEquals(before + hp + 10 * more * steps, RULES.growth.tenths(v, "hp:soldier", false), "a point for every step");
        assertEquals(CONTENT.munition("m-kit").gives.stream().filter(g -> g.kind.equals("increase_healing_received")).mapToInt(g -> g.tenths).sum(), RULES.growth.tenths(v, "heal:soldier", false),
                "the law makes nothing longer or more frequent");
    }

    /** What makes shots come sooner only from afar goes into the same sum as what always does. */
    @Test
    void soonerFromAfarGoesIntoTheSameSum() {
        carry(v, "m-optics", 11, "tower", 0);
        VillageRulesTest.stand(v, "tower");
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        BattleRecord r = records.build(v, RecordBuilder.layoutOf(v), "", new TreeMap<>(), 5, new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false)));
        BattleRecord.StructureStat t = r.structures.stream().filter(s -> s.type.equals("tower")).findFirst().orElseThrow();
        int ms = CONTENT.building("tower").at(t.level).periodMs;
        assertEquals(List.of(records.beat(ms * 94 / 100, 100), records.beat(ms * 84 / 100, 100)), List.of(t.period, t.farPeriod), "6 percent, and 10 more from afar");
        assertTrue(r.structures.stream().filter(s -> !s.type.equals("tower")).allMatch(s -> s.farPeriod == 0));
    }

    /** Whatever a munition is said to do for somebody has to arrive in the battle, for everybody who can carry it. */
    @Test
    void everyMunitionDoesSomethingForEverybodyWhoCarriesIt() {
        RecordBuilder records = new RecordBuilder(CONTENT, RULES);
        Set<String> kinds = new HashSet<>();
        for (Content.MunitionDef m : DEF.munitions) {
            for (String who : m.fits) {
                Village.Piece p = carry(v, m.id, 20, who, 0);
                Content.WearerDef w = CONTENT.wearer(who);
                for (Content.GainDef g : m.gives) {
                    String word = Content.wordOf(CONTENT.verb(g.kind), w);
                    if (word.isEmpty()) {
                        continue; // Astra has nothing of the kind for whoever carries it
                    }
                    String kind = word + ":" + who;
                    assertTrue(RULES.growth.tenths(v, kind, false) >= g.tenths, kind);
                    kinds.add(kind);
                }
                if (!w.role.equals("gun") && !w.role.equals("house")) {
                    v.stock.clear();
                    v.stock.put(who.equals("paratrooper") ? "transport" : who, 1);
                    BattleRecord r = records.build(v, List.of(), "", new TreeMap<>(), 5);
                    BattleRecord.UnitStat s = r.unitStats.stream().filter(u -> u.type.equals(who)).findFirst().orElseThrow();
                    boolean special = m.gives.stream().anyMatch(g -> !CONTENT.verb(g.kind).plain && !List.of("speed", "reach", "splash", "coverunits", "coverguns", "more", "safe", "survivor").contains(g.kind));
                    assertEquals(special, s.extra != null && !new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(s.extra).equals(
                            new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(new BattleRecord.ExtraStat())), m.id + " on " + who);
                }
                v.pieces.remove(p);
            }
        }
        assertTrue(kinds.size() > 300, "only " + kinds.size());
    }

    // ------------------------------------------------------------------ what else belongs to it

    @Test
    void lateUpgradesTakeMaterials() {
        Content.UnitDef soldier = CONTENT.unit("soldier");
        for (int level = 2; level <= soldier.levels.size(); level++) {
            assertEquals(soldier.at(level).era >= 18, RULES.studyPrice(v, soldier, level).get("iron") != null, "level " + level);
        }
        assertNotNull(RULES.growth.lessonPrice(v, "suntzu", RULES.growth.most("suntzu")).get("iron"));
        assertNull(RULES.growth.lessonPrice(v, "suntzu", 1).get("iron"));
        assertNotNull(RULES.growth.lessonPrice(v, "eradicator", 2).get("module"));
        assertNull(RULES.growth.lessonPrice(v, "ripley", 2).get("module"));
    }

    /** Raiders take part of what waits in the slots, and more than that is lost. */
    @Test
    void raidersEmptyTheSlots() {
        ok(run("produce", "iron", 0, 0, 1, T0));
        ok(run("produce", "platinum", 0, 1, 1, T0));
        long now = T0 + 11 * HOUR;
        int before = SHOP.finished(v, v.lines.get(0), now);
        assertEquals(10, before);
        TreeMap<String, Long> won = new TreeMap<>();
        TreeMap<String, Long> lost = SHOP.rob(v, won, now);
        long gone = before * DEF.batch * DEF.lootLost / 100;
        assertEquals(Map.of("iron", gone), lost, "five percent, and nothing of the rare one");
        assertEquals(Map.of("iron", gone * DEF.lootWon / DEF.lootLost), won);
        assertEquals(before - 1, SHOP.finished(v, v.lines.get(0), now), "the batch from which something is missing is not full");
        assertEquals(before, SHOP.finished(v, v.lines.get(0), now + 20 * MINUTE));
    }

    /** With both places taken some have learned to make even more of them. */
    @Test
    void twoMunitionsCanBeWorthMoreThanTheirSum() {
        Content own = Content.loadBundled();
        VillageRules rules = new VillageRules(own);
        RecordBuilder records = new RecordBuilder(own, rules);
        for (String kind : List.of("munition:troops:hp", "munition:buildings:hp")) {
            Content.GainDef gain = new Content.GainDef();
            gain.kind = kind;
            gain.tenths = 500;
            gain.subject = own.growth.subjects.get(0).id;
            own.kind(kind).taught = List.of(gain);
        }
        v.learned.clear();
        v.learned.put(own.growth.subjects.get(0).id, 1);
        v.stock.clear();
        v.stock.put("soldier", 5);
        List<Content.PlacedDef> tower = new ArrayList<>();
        Content.PlacedDef t = new Content.PlacedDef();
        t.type = "tower";
        t.level = 14;
        t.x = 20;
        t.y = 20;
        tower.add(t);
        int[][] seen = new int[3][];
        for (int n = 0; n < 3; n++) {
            if (n > 0) {
                carry(v, n == 1 ? "m-kit" : "m-explosive", 1, "soldier", n - 1);
                carry(v, n == 1 ? "m-plating" : "m-optics", 1, "tower", n - 1);
            }
            BattleRecord r = records.build(v, tower, "", new TreeMap<>(), 5, new RecordBuilder.Edge().with(rules.growth.shieldOf(v, false)));
            seen[n] = new int[] {r.unitStats.get(0).hp, r.structures.get(0).hp};
        }
        assertEquals(seen[0][0], seen[1][0], "one alone, whose first level gives no hitpoints");
        assertEquals(seen[0][0] * 3 / 2, seen[2][0], 2);
        assertEquals(seen[0][1] * 3 / 2, seen[2][1], 2);
    }

    /** The best Tower makes room for a munition, but what it gives reaches only Towers that have the level it asks for themselves. */
    @Test
    void aBuildingThatIsTooLowDoesWithoutTheMunition() {
        Content.BuildingDef tower = CONTENT.building("tower");
        int needs = Manufactory.needs(CONTENT.munition("m-optics"), "tower");
        assertEquals(11, needs);
        List<Village.Building> two = List.of(stand(v, "tower", needs - 1), stand(v, "tower", needs));
        List<BattleRecord.StructureStat> before = towers();
        List<Integer> guns = two.stream().map(b -> RULES.growth.shieldOver(v, b).sharp(tower)).toList();
        carry(v, "m-optics", 20, "tower", 0);
        List<BattleRecord.StructureStat> after = towers();
        assertEquals(List.of(before.get(0).hp, before.get(0).damage, before.get(0).period), List.of(after.get(0).hp, after.get(0).damage, after.get(0).period));
        assertTrue(after.get(1).hp > before.get(1).hp && after.get(1).damage > before.get(1).damage && after.get(1).period < before.get(1).period);
        int more = CONTENT.munition("m-optics").gives.stream().filter(g -> g.kind.equals("increase_dmg")).mapToInt(g -> g.tenths).sum();
        assertEquals(List.of(guns.get(0), guns.get(1) + more), two.stream().map(b -> RULES.growth.shieldOver(v, b).sharp(tower)).toList(), "its window says the same");
    }

    private List<BattleRecord.StructureStat> towers() {
        BattleRecord r = new RecordBuilder(CONTENT, RULES).build(developed(18), RecordBuilder.layoutOf(v), "", new TreeMap<>(), 5, new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false)));
        return r.structures.stream().filter(b -> b.type.equals("tower")).toList();
    }

    /** Munitions of a Bunker put others among its defenders. */
    @Test
    void gunnersAndDecoysJoinTheDefenders() {
        carry(v, "m-radio", 20, "bunker", 0);
        carry(v, "m-alert", 20, "bunker", 1);
        Content.PlacedDef p = new Content.PlacedDef();
        p.type = "bunker";
        p.level = CONTENT.building("bunker").levels.size();
        p.x = 20;
        p.y = 20;
        BattleRecord r = new RecordBuilder(CONTENT, RULES).build(developed(18), List.of(p), "", new TreeMap<>(), 5, new RecordBuilder.Edge().with(RULES.growth.shieldOf(v, false)));
        BattleRecord.StructureStat s = r.structures.get(0);
        Map<String, Integer> all = new TreeMap<>();
        List<String> order = new ArrayList<>();
        for (BattleRecord.GuardGroup g : s.guards) {
            String who = r.unitStats.get(g.stat).type;
            all.merge(who, g.count, Integer::sum);
            order.add(g.count + " " + who);
        }
        int own = all.values().stream().mapToInt(n -> n).sum() - all.get("machinegun") - all.get("decoysoldier");
        assertEquals(CONTENT.building("bunker").at(p.level).guardCount + 2, own, order.toString());
        assertEquals(List.of((own + 2) / 3, (own + 4) / 5), List.of(all.get("machinegun"), all.get("decoysoldier")), order.toString());
        assertTrue(order.get(0).startsWith("3 ") && order.get(1).equals("1 machinegun"), order.toString());
        BattleRecord.UnitStat first = r.unitStats.get(s.guards.get(0).stat);
        assertTrue(!first.loyal && first.extra.safe > 0);
        assertEquals(List.of(77, 77), List.of(first.loyalFor, first.firm), "steps, which are ten seconds");
        assertNotNull(Battle.fought(r, List.<Order>of()).result());
    }
}
