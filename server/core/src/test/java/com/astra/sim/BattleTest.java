package com.astra.sim;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import com.astra.rules.Council;
import com.astra.rules.Manufactory;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRulesTest;
import com.astra.rules.Growth;
import com.astra.rules.Museum;
import com.astra.rules.VillageRules;
import com.astra.rules.Barbarians;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BattleTest {
    static final Content CONTENT = Content.loadBundled();
    static final VillageRules RULES = new VillageRules(CONTENT);
    static final RecordBuilder RECORDS = new RecordBuilder(CONTENT, RULES);

    public static final class GoldenBattle {
        public String name;
        public BattleRecord record;
        public List<Order> orders;
        /** hashes[n] is the state after n steps. */
        public List<String> hashes = new ArrayList<>();
        public BattleResult result;
    }

    static final Barbarians BARBARIANS = new Barbarians(CONTENT);

    static Village attacker(int era, Map<String, Integer> army) {
        Village v = BARBARIANS.warband(era, 100);
        v.stock.clear();
        v.stock.putAll(army);
        return v;
    }

    static List<GoldenBattle> scenarios() {
        List<GoldenBattle> all = new ArrayList<>();
        for (int i = 0; i < CONTENT.bots.size(); i += 2) { // one of every era
            Content.BotDef bot = CONTENT.bots.get(i);
            all.add(scenario(bot.id, bot.era, bot.layout, bot.loot, bot.id.hashCode() * 7_919L));
        }
        for (Content.MissionDef m : CONTENT.missions.subList(0, 8)) {
            all.add(scenario(m.id, m.era, m.layout, m.loot, m.id.hashCode() * 104_729L));
        }
        // every nation attacks once and defends once
        for (int i = 0; i < CONTENT.nations.size(); i++) {
            Content.BotDef bot = CONTENT.bots.get(7 + 4 * i);
            String me = CONTENT.nations.get(i).id;
            String other = CONTENT.nations.get((i + 1) % CONTENT.nations.size()).id;
            all.add(scenario(me + "-at-" + other, bot.era, bot.layout, bot.loot, bot.id.hashCode() * 7_919L, me, other));
        }
        for (int era : new int[] {6, 11, 15, 18}) {
            all.add(war(era, 31 * era));
        }
        for (int round = 0; round < 3; round++) {
            all.add(war(CONTENT.eras.size(), 977 * (round + 1), round));
        }
        for (int era : new int[] {16, 18}) {
            all.add(war(era, 53 * era, MIGHTY));
        }
        all.add(war(15, 9 * 15, GIVEN));
        all.add(woods());
        for (long seed = 1; seed <= 6; seed++) { // and some that nobody would think of
            GoldenBattle g = StrangeTest.strange(seed);
            g.record.simVersion = BattleRecord.SIM_VERSION;
            all.add(g);
        }
        return all;
    }

    /** What the one who leads an attack does while it runs: calls everybody together and then each detachment, the last one first, and sends the drone here and there. */
    static List<Order> led(BattleRecord r, long seed) {
        List<Order> orders = new ArrayList<>(Barbarians.orders(r, seed));
        Random random = new Random(seed + 1);
        int middle = r.gridSize * 500;
        for (int i = 0; i < 6; i++) {
            orders.add(new Order(90 + 140 * i, Order.RALLY, -i & 3, middle - 9_000 + random.nextInt(18_000), middle - 9_000 + random.nextInt(18_000)));
            orders.add(new Order(40 + 150 * i, Order.FLY, 0, middle - 7_000 + random.nextInt(14_000), middle - 7_000 + random.nextInt(14_000)));
        }
        orders.sort(java.util.Comparator.comparingInt(o -> o.tick));
        return orders;
    }

    private static Village.Detachment detachment(Village v, String leader, String... units) {
        Village.Detachment d = new Village.Detachment();
        d.leader = leader;
        for (String unit : units) {
            if (v.inStock(unit) > 1) {
                d.troops.put(unit, v.inStock(unit) / 2);
            }
        }
        return d;
    }

    /** A town of that age with everything that sends out somebody in a world war, and with laws and coalitions. */
    static Village warBase(int era) {
        Village v = VillageRulesTest.developed(era);
        for (Content.BuildingDef b : CONTENT.buildings) {
            if (b.category.equals("defence")) {
                for (int i = 0; i < Math.min(b.is("wall") ? 25 : 2, b.maxByEra.get(era - 1)); i++) {
                    VillageRulesTest.stand(v, b.id);
                }
            }
        }
        if (era >= CONTENT.building("dronefactory").at(1).era) {
            VillageRulesTest.stand(v, "dronefactory");
            v.directives.addAll(List.of("", "", "d-duress", "d-foundations"));
            if (era % 2 == 0) {
                v.directives.addAll(List.of("d-irsmoke", "d-barbedwire"));
            }
            v.learned.put("d-duress", 1);
            v.learned.put("d-barbedwire", 2);
        }
        v.nation = "japan";
        for (Content.LawDef l : CONTENT.laws.laws) {
            v.laws.put(l.id, 4);
        }
        int level = 3;
        for (String id : List.of("alexander", "nobunaga")) {
            v.generals.put(id, new Village.General());
            v.generals.get(id).trained = true;
            v.generals.get(id).level = level++;
        }
        v.commanders.put("ripley", 3 * era);
        if (era == 18) {
            v.commanders.put("eradicator", 30);
        }
        for (Content.CoalitionDef c : CONTENT.coalitions) {
            v.formed.add(c.id);
            v.unitLevels.put(c.id, 3);
        }
        return v;
    }

    /** Everybody carries two munitions of the last level. Which ones depends on the round: after three of them everybody had all that suit. */
    static void arm(Village v, int round) {
        for (Content.WearerDef w : CONTENT.manufactory.wearers) {
            List<Content.MunitionDef> suits = CONTENT.manufactory.munitions.stream().filter(m -> m.fits.contains(w.id)).toList();
            for (int place = 0; place < Math.min(Manufactory.PLACES, suits.size()); place++) {
                Village.Piece p = new Village.Piece();
                p.id = v.nextId++;
                p.kind = suits.get((Manufactory.PLACES * round + place) % suits.size()).id;
                p.level = CONTENT.munition(p.kind).recipes.size();
                p.on = w.id;
                p.place = place;
                v.pieces.add(p);
            }
        }
    }

    /** Instead of munitions: what laws, coalitions, artifacts and wonders can do in a battle, all of it at once and on both sides. */
    private static final int MIGHTY = 100;
    /** Instead of munitions: planes that allies have given to both sides. */
    private static final int GIVEN = 200;
    private static final List<String> SPECIAL = List.of("might:generals", "might:shooting", "might:fighter", "sends:mercenarycamp", "sends:castle", "raiders", "heirs:apc", "rally:longer",
            "waves:apc", "waves:transport");

    static void empower(Village v) {
        for (int plot = 0; plot < 81; plot++) { // no town has all of this, so it needs more land than there is
            v.land.add(plot);
        }
        for (Content.LawDef l : CONTENT.laws.laws) {
            v.laws.put(l.id, CONTENT.laws.most);
        }
        for (Content.CoalitionDef c : CONTENT.coalitions) {
            v.formed.add(c.id);
        }
        CONTENT.growth.subjects.stream().filter(s -> s.field.startsWith("strike")).forEach(s -> v.learned.put(s.id, s.most));
        for (String house : List.of("parliament", "colosseum", "terracottaarmy", "versailles", "angkorwat", "brandenburggate", "unitednations", "unisphere", "spaceshuttle", "castle", "mercenarycamp")) {
            if (v.buildings.stream().noneMatch(b -> b.type.equals(house))) {
                VillageRulesTest.stand(v, house);
            }
        }
        for (String subject : List.of("tech-leadership", "tech-resistance", "tech-counteroffensive")) { // who comes along with a general, and who when a building has fallen
            v.learned.put(subject, CONTENT.subject(subject).most);
        }
        v.generals.put("suntzu", new Village.General());
        v.generals.get("suntzu").trained = true;
        v.generals.get("suntzu").level = 30;
        v.leader = "suntzu";
        v.learned.put("suntzu-c6", 1);
        v.learned.put("suntzu-c12", 1);
        for (String kind : SPECIAL) {
            Village.Find f = new Village.Find();
            f.id = v.nextId++;
            f.house = Museum.HOUSE;
            f.kind = CONTENT.growth.finds.stream().filter(d -> d.house.equals(Museum.HOUSE) && d.hall.equals("war") && !d.type.equals(Museum.LEGENDARY)).findFirst().orElseThrow().id;
            f.rank = 5;
            f.wing = "war";
            f.traits.add(kind);
            f.tiers.add(3);
            f.levels.add(10);
            v.finds.add(f);
        }
    }

    private static GoldenBattle war(int era, long seed) {
        return war(era, seed, -1);
    }

    /** A world war with everybody in it: donated troops, generals, commanders with their detachments, coalitions, mercenaries, troop tactics, drones. */
    static GoldenBattle war(int era, long seed, int arms) {
        GoldenBattle g = new GoldenBattle();
        g.name = arms < 0 ? "war-" + era : arms == MIGHTY ? "might-" + era : arms == GIVEN ? "given-" + era : "arms-" + arms;
        Village attacker = BARBARIANS.warband(era, 50);
        attacker.nation = "greece";
        attacker.formed.addAll(List.of("a-aztecs", "a-americans"));
        attacker.generals.put("napoleon", new Village.General());
        attacker.generals.get("napoleon").trained = true;
        attacker.generals.get("napoleon").level = 5;
        attacker.leader = "napoleon";
        for (String army : List.of("t-phalanx", "t-raider", "t-greekfire", "x-aerial-strike", "x-green-standard")) {
            attacker.stock.put(army, 1);
        }
        for (String kept : List.of("betrayal", "assaultrally")) {
            if (era >= CONTENT.tactic(kept).era) {
                attacker.stock.put(kept, 1);
            }
        }
        CONTENT.units.stream().filter(u -> u.trainable && u.era <= era).forEach(u -> attacker.stock.putIfAbsent(u.id, 1));
        attacker.commanders.put("ripley", 5 * era);
        if (era == 18) {
            attacker.commanders.put("eradicator", 80);
        }
        attacker.detachments.add(detachment(attacker, "ripley", "soldier", "archer", "apc"));
        attacker.detachments.add(detachment(attacker, "eradicator", "heavytank", "cavalry", "transport"));
        attacker.detachments.add(detachment(attacker, "", "commando", "recon", "attackheli"));
        for (Content.TacticDef t : CONTENT.tactics) {
            if (t.facility.equals("mercenarycamp") && t.era == era - 1) {
                attacker.stock.put(t.id, 1);
            }
        }
        attacker.fuelled = true;
        Village.Building factory = new Village.Building();
        factory.type = "dronefactory";
        factory.level = 2;
        attacker.buildings.add(factory);
        attacker.directives.addAll(era % 2 == 0 ? List.of("d-agility", "d-demoralize") : List.of("d-mobilecover", "d-propaganda"));
        attacker.learned.put("d-agility", 2);
        Village.Guest sent = new Village.Guest();
        sent.unit = "soldier";
        sent.level = era;
        sent.count = 6;
        attacker.guests.add(sent);
        attacker.allianceLevel = 25;
        Village defender = warBase(arms == GIVEN ? era - 4 : era); // so that some of the planes come home
        if (VillageRulesTest.stand(defender, Growth.PENTAGON) != null) {
            defender.stationed = "nobunaga";
        }
        if (arms == MIGHTY) {
            empower(attacker);
            if (era < 18) { // laws are for one of the three detachments each
                Collections.rotate(attacker.detachments, 2);
            }
            empower(defender);
        } else if (arms == GIVEN) {
            for (String plane : List.of("fighter", "transport")) {
                Village.Guest given = new Village.Guest();
                given.unit = plane;
                given.level = CONTENT.unit(plane).top(era);
                given.count = 3;
                attacker.guests.add(given);
            }
            assertTrue(VillageRulesTest.stand(defender, "caravan") != null); // Houses and Caravans defend themselves
            defender.learned.put("tubman-c10", 1);
            defender.learned.put("olds-c6", 1);
            for (Village.Building b : defender.buildings) { // people are at work there, on something new and on something old
                b.job = List.of("library", "market").contains(b.type) ? new Village.Job() : null;
                b.level = b.type.equals("library") ? 0 : b.level;
            }
        } else if (arms >= 0) {
            arm(attacker, arms);
            arm(defender, arms);
        }
        RecordBuilder.Edge edge = RecordBuilder.Edge.of(CONTENT, 25, 25).with(RULES.growth.shieldOf(defender, true));
        if (arms == MIGHTY) {
            edge.shield.add("blasts:snipertower", 10);
        }
        edge.allies = RECORDS.coalitionTroops(attacker, "attack", 14);
        edge.hosts = RECORDS.hosts(defender, 22, attacker.guests, Map.of("t-bowman", 2));
        g.record = RECORDS.build(attacker, arms == GIVEN ? RecordBuilder.layoutOf(defender) : RECORDS.warLayoutOf(defender), defender.nation, RULES.raidable(defender, era), seed, edge);
        g.record.contentVersion = "golden";
        g.orders = betrayed(g.record, brought(g.record, led(g.record, seed)));
        return g;
    }

    /** The first ones wait until the helicopter has come near a building, and get down from it there. */
    private static List<Order> brought(BattleRecord r, List<Order> orders) {
        List<Order> wait = new ArrayList<>(orders.stream().filter(o -> o.kind.equals(Order.DEPLOY) && r.unitStats.stream().anyMatch(s -> s.brings > 0)).limit(4).toList());
        List<Order> all = new ArrayList<>(orders);
        all.removeAll(wait);
        Battle b = new Battle(r);
        for (int next = 0; !wait.isEmpty() && !b.ended(); b.step()) {
            for (; next < all.size() && all.get(next).tick <= b.tick(); next++) {
                b.give(all.get(next));
            }
            int slot = wait.get(0).slot;
            BattleRecord.StructureStat house = r.structures.stream().filter(s -> b.carrier(slot, s.x * 1000 - 300, s.y * 1000 + 300) >= 0).findFirst().orElse(null);
            if (house != null) {
                wait.remove(0);
                all.add(next, new Order(b.tick(), Order.DEPLOY, slot, house.x * 1000 - 300, house.y * 1000 + 300));
                b.give(all.get(next++));
            }
        }
        return all;
    }

    /** Betrayal is kept until defenders have come out, and then it goes to where one of them stands. */
    private static List<Order> betrayed(BattleRecord r, List<Order> orders) {
        List<Order> all = new ArrayList<>(orders);
        Order plan = all.stream().filter(o -> o.kind.equals(Order.INVOKE) && r.tactics.get(o.slot).kind.equals("betray")).findFirst().orElse(null);
        all.remove(plan);
        Battle b = new Battle(r);
        for (int next = 0; plan != null && !b.ended(); b.step()) {
            for (; next < all.size() && all.get(next).tick <= b.tick(); next++) {
                b.give(all.get(next));
            }
            Battle.Unit who = b.tick() < plan.tick + 250 ? null
                    : b.units.stream().filter(u -> u.alive() && u.side == Battle.GUARD && !u.stat.loyal && !u.stat.heals && !u.stat.flies).findFirst().orElse(null);
            if (who != null) {
                all.add(next, new Order(b.tick(), plan.kind, plan.slot, who.x, who.y));
                plan = null;
            }
        }
        return all;
    }

    /** A town that has only cleared the land its buildings stand on. People are sent everywhere, so many of them cannot land. */
    private static GoldenBattle woods() {
        Content.BotDef bot = CONTENT.bots.get(12);
        GoldenBattle g = new GoldenBattle();
        g.name = "woods";
        RecordBuilder.Edge edge = new RecordBuilder.Edge();
        edge.land = bot.layout.stream().map(p -> RULES.plotAt(p.x, p.y)).distinct().toList();
        g.record = RECORDS.build(BARBARIANS.warband(bot.era, 100), bot.layout, "", bot.loot, 5, edge);
        g.record.contentVersion = "golden";
        g.orders = new ArrayList<>();
        Random random = new Random(5);
        for (int slot = 0; slot < g.record.army.size(); slot++) {
            for (int i = 2 * g.record.army.get(slot).count; i > 0; i--) {
                g.orders.add(new Order(2 * g.orders.size(), Order.DEPLOY, slot, random.nextInt(60_000), random.nextInt(60_000)));
            }
        }
        return g;
    }

    private static GoldenBattle scenario(String name, int era, List<Content.PlacedDef> layout, Map<String, Long> loot, long seed) {
        return scenario(name, era, layout, loot, seed, "", "");
    }

    private static GoldenBattle scenario(String name, int era, List<Content.PlacedDef> layout, Map<String, Long> loot, long seed,
                                         String attacking, String defending) {
        GoldenBattle g = new GoldenBattle();
        g.name = name;
        Village attacker = BARBARIANS.warband(era, 100);
        attacker.nation = attacking;
        g.record = RECORDS.build(attacker, layout, defending, loot, seed);
        g.record.contentVersion = "golden";
        g.orders = Barbarians.orders(g.record, seed);
        return g;
    }

    static List<String> hashes(BattleRecord record, List<Order> orders) {
        List<String> hashes = new ArrayList<>();
        Battle b = new Battle(record);
        int next = 0;
        hashes.add(Battle.hex(b.hash()));
        while (!b.ended()) {
            while (next < orders.size() && orders.get(next).tick <= b.tick()) {
                b.give(orders.get(next++));
            }
            b.step();
            hashes.add(Battle.hex(b.hash()));
        }
        return hashes;
    }

    /** Test 1 of C10: the same hash at every step, on every implementation. */
    @Test
    void goldenBattles() throws Exception {
        File file = Golden.dir().resolve("battles.json").toFile();
        if (Golden.WRITE) {
            List<GoldenBattle> all = scenarios();
            for (GoldenBattle g : all) {
                g.hashes = hashes(g.record, g.orders);
                g.result = Battle.run(g.record, g.orders);
            }
            Golden.JSON.writeValue(file, all);
        }
        GoldenBattle[] all = Golden.JSON.readValue(file, GoldenBattle[].class);
        assertTrue(all.length >= 26);
        same(all);
    }

    /** Battles that were saved before soldiers kept their way. The file is never written again: they must play as they did. */
    @Test
    void battlesOfTheVersionBeforeStillPlay() throws Exception {
        GoldenBattle[] all = Golden.JSON.readValue(Golden.dir().resolve("battles-5.json").toFile(), GoldenBattle[].class);
        assertTrue(all.length >= 6);
        GoldenBattle[] last = Golden.JSON.readValue(Golden.dir().resolve("battles-8.json").toFile(), GoldenBattle[].class);
        assertTrue(last.length >= 41);
        for (GoldenBattle g : last) {
            assertEquals(8, g.record.simVersion);
        }
        same(last);
        GoldenBattle[] documented = Golden.JSON.readValue(Golden.dir().resolve("battles-9.json").toFile(), GoldenBattle[].class);
        assertTrue(documented.length >= 41);
        for (GoldenBattle g : documented) {
            assertEquals(9, g.record.simVersion);
        }
        same(documented);
        GoldenBattle[] accompanied = Golden.JSON.readValue(Golden.dir().resolve("battles-10.json").toFile(), GoldenBattle[].class);
        assertTrue(accompanied.length >= 41);
        for (GoldenBattle g : accompanied) {
            assertEquals(10, g.record.simVersion);
        }
        same(accompanied);
        GoldenBattle[] takingPart = Golden.JSON.readValue(Golden.dir().resolve("battles-11.json").toFile(), GoldenBattle[].class);
        assertTrue(takingPart.length >= 51);
        for (GoldenBattle g : takingPart) {
            assertEquals(11, g.record.simVersion);
        }
        same(takingPart);
        for (GoldenBattle g : all) {
            assertEquals(BattleRecord.OLDEST, g.record.simVersion);
        }
        same(all);
        GoldenBattle[] later = Golden.JSON.readValue(Golden.dir().resolve("battles-7.json").toFile(), GoldenBattle[].class);
        assertTrue(later.length >= 41);
        for (GoldenBattle g : later) {
            assertEquals(7, g.record.simVersion);
        }
        same(later);
        int others = 0;
        for (GoldenBattle g : all) {
            g.record.simVersion = BattleRecord.SIM_VERSION;
            others += hashes(g.record, g.orders).equals(g.hashes) ? 0 : 1;
        }
        assertTrue(others > 0, "the new rule changes nothing in any of them");
    }

    /** An opening in the wall somewhere else does not turn anybody who is on the way already. */
    @Test
    void whoeverWalksKeepsTheWay() {
        assertEquals(List.of(true, false), java.util.stream.Stream.of(BattleRecord.SIM_VERSION, BattleRecord.OLDEST).map(BattleTest::breaksTheNearWall).toList());
    }

    /** One soldier walks to a wall across the whole field; behind it stands the only building. Another wall further along falls meanwhile. Whether the soldier still breaks through the one in front. */
    private static boolean breaksTheNearWall(int version) {
        BattleRecord r = new BattleRecord();
        r.simVersion = version;
        r.gridSize = 30;
        r.tickMs = 130;
        r.maxTicks = 1200;
        r.wallCost = 200;
        r.climbCost = 30;
        r.starShares = new int[] {50};
        for (int x = 0; x < 30; x++) {
            stone(r, "wall", x, 14, x >= 16 && x <= 20 ? 1 : 5000);
        }
        stone(r, "other", 12, 20, 5000);
        r.unitStats.add(walker());
        r.unitStats.add(walker());
        for (int k = 0; k < 2; k++) {
            BattleRecord.ArmySlot slot = new BattleRecord.ArmySlot();
            slot.stat = k;
            slot.count = 1;
            r.army.add(slot);
        }
        Battle b = new Battle(r);
        assertTrue(b.give(new Order(0, "deploy", 0, 12_500, 2_500)));
        for (int i = 0; i < 10; i++) {
            b.step();
        }
        Battle.Unit first = b.units.get(0);
        assertTrue(first.way != null);
        assertTrue(b.give(new Order(b.tick(), "deploy", 1, 19_500, 12_500)));
        for (int i = 0; i < 120; i++) {
            b.step();
        }
        assertTrue(b.structures.subList(16, 21).stream().anyMatch(s -> !s.alive()), "the other one opened the wall");
        return b.structures.get(12).hp < 5000;
    }

    private static void stone(BattleRecord r, String kind, int x, int y, int hp) {
        BattleRecord.StructureStat s = new BattleRecord.StructureStat();
        s.id = r.structures.size() + 1;
        s.type = kind.equals("wall") ? "wall" : "house";
        s.kind = kind;
        s.x = x;
        s.y = y;
        s.size = 1;
        s.hp = hp;
        r.structures.add(s);
    }

    private static BattleRecord.UnitStat walker() {
        BattleRecord.UnitStat u = new BattleRecord.UnitStat();
        u.type = "soldier";
        u.hp = 1000;
        u.damage = 5;
        u.period = 800;
        u.range = 900;
        u.speed = 150;
        u.space = 1;
        return u;
    }

    private static void same(GoldenBattle[] all) throws Exception {
        for (GoldenBattle g : all) {
            List<String> now = hashes(g.record, g.orders);
            for (int t = 0; t < Math.min(now.size(), g.hashes.size()); t++) {
                assertEquals(g.hashes.get(t), now.get(t), g.name + " differs first at step " + t);
            }
            assertEquals(g.hashes.size(), now.size(), g.name + " has another length");
            assertEquals(Golden.JSON.writeValueAsString(g.result),
                    Golden.JSON.writeValueAsString(Battle.run(g.record, g.orders)), g.name);
        }
    }

    /** The names of all numbers that are not zero. */
    private static List<String> numbers(Object stat) {
        List<String> all = new ArrayList<>();
        try {
            for (java.lang.reflect.Field f : stat.getClass().getFields()) {
                if (f.getType() == int.class && f.getInt(stat) != 0) {
                    all.add(f.getName());
                }
            }
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
        return all;
    }

    /** What never happens in them is not compared between the two languages. */
    @Test
    void theGoldenBattlesShowEverything() {
        java.util.Set<BattleEventKind> seen = java.util.EnumSet.noneOf(BattleEventKind.class);
        java.util.Set<String> orders = new java.util.TreeSet<>();
        java.util.Set<String> kinds = new java.util.TreeSet<>();
        java.util.Set<String> who = new java.util.TreeSet<>();
        java.util.Set<String> where = new java.util.TreeSet<>();
        java.util.Set<String> munitions = new java.util.TreeSet<>();
        java.util.Set<String> houses = new java.util.TreeSet<>();
        java.util.Set<Integer> called = new java.util.TreeSet<>();
        java.util.Set<String> by = new java.util.TreeSet<>();
        int brought = 0;
        java.util.Set<String> hits = new java.util.TreeSet<>();
        for (GoldenBattle g : scenarios()) {
            Battle b = new Battle(g.record);
            b.watched = true;
            int next = 0;
            while (!b.ended()) {
                for (; next < g.orders.size() && g.orders.get(next).tick <= b.tick(); next++) {
                    Order o = g.orders.get(next);
                    if (b.give(o)) {
                        orders.add(o.kind);
                        if (o.kind.equals(Order.RALLY)) {
                            called.add(o.slot);
                        }
                        int general = o.kind.equals(Order.INVOKE) ? g.record.tactics.get(o.slot).by : -1;
                        by.add(general < 0 ? "" : g.record.unitStats.get(g.record.army.get(general).stat).type);
                    }
                }
                b.step();
                b.events.forEach(e -> seen.add(e.kind));
            }
            g.record.tactics.forEach(t -> kinds.add(t.kind));
            b.units.forEach(u -> who.add(u.stat.type + (u.stat.art == null ? "" : " by himself")));
            b.structures.forEach(s -> where.add(s.stat.type));
            brought += b.units.stream().mapToInt(u -> u.brought).sum();
            b.units.stream().filter(u -> u.thrownUntil > 0).forEach(u -> hits.add("thrown back"));
            b.units.stream().filter(u -> u.stat.strip > 0 && u.fought).forEach(u -> hits.add("a strip"));
            b.units.stream().filter(u -> u.stat.volley > 0 && u.fought).forEach(u -> hits.add("a salvo"));
            b.units.stream().filter(u -> u.stat.minRange > 0 && u.fought).forEach(u -> hits.add("too near"));
            b.units.stream().filter(u -> u.stat.intercepts && u.leavesAt > 0).forEach(u -> hits.add("a missile"));
            b.units.stream().filter(u -> u.stat.extra != null).forEach(u -> munitions.addAll(numbers(u.stat.extra)));
            g.record.structures.forEach(s -> houses.addAll(numbers(s)));
        }
        assertEquals(List.of(), java.util.Arrays.stream(BattleRecord.ExtraStat.class.getFields()).map(java.lang.reflect.Field::getName).filter(f -> !munitions.contains(f) && !f.equals("breach")).toList()); // only older records have that one
        java.util.Set<String> seldom = java.util.Set.of("id", "wares", "scatter", "farRate"); // only older records have the last two; everything else about a building occurs
        assertEquals(List.of(), java.util.Arrays.stream(BattleRecord.StructureStat.class.getFields()).filter(f -> f.getType() == int.class).map(java.lang.reflect.Field::getName)
                .filter(f -> !houses.contains(f) && !seldom.contains(f)).toList());
        assertEquals(List.of(), java.util.stream.Stream.of("cover", "coverGround", "coverPlanes", "mends", "farPeriod", "farDamage").filter(f -> !houses.contains(f)).toList());
        assertEquals(java.util.Set.of(), java.util.EnumSet.complementOf(java.util.EnumSet.copyOf(seen)), "what never happens");
        assertEquals(java.util.Set.of(Order.DEPLOY, Order.DETACH, Order.INVOKE, Order.RALLY, Order.FLY, Order.RETREAT), orders);
        assertEquals(java.util.Set.of(0, 1, 2, 3), called, "everybody, and each detachment for itself");
        assertEquals(CONTENT.tactics.stream().map(t -> t.kind).collect(java.util.stream.Collectors.toSet()), kinds);
        assertEquals(List.of(), CONTENT.units.stream().filter(u -> u.trainable && !who.contains(u.id)).map(u -> u.id).toList());
        assertEquals(List.of(), CONTENT.buildings.stream().filter(b -> b.category.equals("defence") && !where.contains(b.id)).map(b -> b.id).toList());
        assertTrue(who.containsAll(List.of("suntzutank", "suntzu by himself")) && by.contains("suntzu"), "what only he can do, on both sides");
        assertTrue(brought > 0, "nobody gets down from a helicopter");
        assertEquals(java.util.Set.of("thrown back", "a strip", "a salvo", "too near", "a missile"), hits);
    }

    /** V-3: the order in which structures arrive must not matter. */
    @Test
    void loadingOrderDoesNotMatter() {
        for (GoldenBattle g : scenarios()) {
            String before = Battle.run(g.record, g.orders).hash;
            Collections.shuffle(g.record.structures, new Random(5));
            assertEquals(before, Battle.run(g.record, g.orders).hash, g.name);
        }
    }

    /** V-4: a record is complete. It survives JSON, and one from other rules is refused. */
    @Test
    void recordIsCompleteAndVersioned() throws Exception {
        GoldenBattle g = scenarios().get(8);
        BattleRecord copy = Golden.JSON.readValue(Golden.JSON.writeValueAsString(g.record), BattleRecord.class);
        assertEquals(Battle.run(g.record, g.orders).hash, Battle.run(copy, g.orders).hash);
        copy.simVersion++;
        assertThrows(IllegalArgumentException.class, () -> new Battle(copy));
    }

    @Test
    void seedMattersWhereThereIsScatter() {
        GoldenBattle g = scenarios().get(6);
        String before = Battle.run(g.record, g.orders).hash;
        g.record.seed = "99";
        assertNotEquals(before, Battle.run(g.record, g.orders).hash);
    }

    /** V-5: one more draw for one purpose leaves the others alone. */
    @Test
    void randomStreamsAreSeparate() {
        Rng a = new Rng(42, 1);
        Rng b = new Rng(42, 2);
        long expected = new Rng(42, 2).next();
        a.next();
        a.next();
        assertEquals(expected, b.next());
    }

    /** V-7: every duration becomes whole steps, rounded up, whatever its size. */
    @Test
    void durationsBecomeWholeSteps() {
        int step = CONTENT.rules.tickMs;
        assertEquals(130, step, "given by the research");
        for (int ms = 10; ms <= 10_000; ms += 10) {
            int ticks = RECORDS.ticks(ms);
            assertTrue(ticks * step >= ms && (ticks - 1) * step < ms, ms + " ms");
        }
    }

    /** Whatever happens again and again happens as often as the data say, although hardly any period is a whole number of steps. */
    @Test
    void ratesDoNotDependOnTheLengthOfAStep() {
        int step = CONTENT.rules.tickMs;
        for (int ms : new int[] {200, 300, 500, 700, 800, 1000, 1300, 2200, 3600, 6500}) {
            BattleRecord r = new BattleRecord();
            r.gridSize = 54;
            r.tickMs = step;
            r.maxTicks = 400_000 / step;
            r.unitStats.add(stat("target", 1_000_000, 0, 60_000));
            r.unitStats.add(stat("striker", 1_000_000, 1, ms));
            r.army.add(slot(0, 1));
            r.army.add(slot(1, 1));
            BattleRecord.StructureStat gun = gun(1, 20, 20, 1_000_000, 1);
            gun.period = RECORDS.beat(ms, 100);
            r.structures.add(gun);
            Battle b = new Battle(r);
            assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 19_000, 20_500)));
            assertTrue(b.give(new Order(0, Order.DEPLOY, 1, 22_000, 20_500)));
            while (!b.ended()) {
                b.step();
            }
            long time = (long) r.maxTicks * step;
            int shots = b.units.stream().mapToInt(u -> u.stat.hp - u.hp).sum();
            int blows = gun.hp - b.structures.get(0).hp;
            assertEquals(time / (double) ms, shots, 2 + time / (double) ms * .002, "shots every " + ms + " ms");
            double each = Math.ceil(ms / (double) step) * step; // troops lose what a step comes too late, guns do not
            assertEquals(time / each, blows, 2 + time / each * .002, "blows every " + ms + " ms");
        }
    }

    static BattleRecord.UnitStat stat(String type, int hp, int damage, int periodMs) {
        BattleRecord.UnitStat s = new BattleRecord.UnitStat();
        s.type = type;
        s.hp = hp;
        s.damage = damage;
        s.period = RECORDS.beat(periodMs, 100);
        s.range = 3000;
        s.flight = 1;
        return s;
    }

    static BattleRecord.ArmySlot slot(int stat, int count) {
        BattleRecord.ArmySlot s = new BattleRecord.ArmySlot();
        s.stat = stat;
        s.count = count;
        return s;
    }

    static BattleRecord.StructureStat gun(int id, int x, int y, int hp, int damage) {
        BattleRecord.StructureStat s = new BattleRecord.StructureStat();
        s.id = id;
        s.kind = "defence";
        s.x = x;
        s.y = y;
        s.size = 1;
        s.hp = hp;
        s.damage = damage;
        s.range = 8000;
        s.flight = 1;
        return s;
    }

    static BattleRecord field(int steps) {
        BattleRecord r = new BattleRecord();
        r.gridSize = 54;
        r.tickMs = CONTENT.rules.tickMs;
        r.maxTicks = steps;
        r.deployGap = 1500;
        r.wallCost = CONTENT.rules.wallCost;
        r.starShares = new int[] {50, 75, 100};
        return r;
    }

    static BattleRecord.StructureStat house(int id, String kind, int x, int y, int size, int hp) {
        BattleRecord.StructureStat s = gun(id, x, y, hp, 0);
        s.kind = kind;
        s.size = size;
        return s;
    }

    /** Whether somebody like this could strike somebody like that at all: a plane is safe from everybody on the ground. */
    private static boolean strikes(BattleRecord.UnitStat who, BattleRecord.UnitStat whom) {
        String where = whom.hovers ? "hover" : whom.flies ? "air" : "ground";
        return (who.aims.equals("all") || who.aims.contains(where)) && (who.flies || !where.equals("air"));
    }

    /** Whoever is in the field walks or strikes. A whole army once stood still because some could not get out of their own bunker. */
    @Test
    void nobodyStandsStill() {
        java.util.Set<String> still = java.util.Collections.synchronizedSet(new java.util.TreeSet<>());
        java.util.stream.IntStream.rangeClosed(3, CONTENT.eras.size()).boxed().flatMap(era -> CONTENT.bots.stream().filter(b -> b.era == era)).parallel().forEach(bot -> {
            Village attacker = BARBARIANS.warband(bot.era, 100);
            for (long seed = 1; seed <= 3; seed++) {
                BattleRecord r = RECORDS.build(attacker, bot.layout, "", bot.loot, seed);
                List<Order> orders = Barbarians.orders(r, seed);
                Battle b = new Battle(r);
                List<int[]> last = new ArrayList<>(); // x, y, cooldown, still for so many steps
                int next = 0;
                while (!b.ended()) {
                    for (; next < orders.size() && orders.get(next).tick <= b.tick(); next++) {
                        b.give(orders.get(next));
                    }
                    b.step();
                    List<Battle.Unit> foes = b.units.stream().filter(u -> u.side == Battle.ATTACKER && u.alive()).toList();
                    boolean over = b.structures.stream().noneMatch(s -> s.alive() && s.counts()); // the last defenders have enough attackers already
                    for (Battle.Unit u : b.units) {
                        if (u.id == last.size()) {
                            last.add(new int[] {u.x, u.y, u.cooldown, 0});
                        }
                        int[] was = last.get(u.id);
                        boolean idle = u.side == Battle.GUARD && foes.stream().noneMatch(f -> strikes(u.stat, f.stat));
                        boolean busy = !u.alive() || u.stat.heals || idle || over && u.side == Battle.ATTACKER || u.x != was[0] || u.y != was[1] || u.cooldown > was[2];
                        was[3] = busy ? 0 : was[3] + 1;
                        was[0] = u.x;
                        was[1] = u.y;
                        was[2] = u.cooldown;
                        int most = Math.max(u.stat.period, u.stat.rockets == null ? 0 : u.stat.rockets.period) * (100 + u.turnedPace) / 10_000 + 8 + (u.side == Battle.GUARD ? 30 : 0); // rockets take longer to load than a gun, and whoever has changed sides takes longer still
                        if (was[3] == most + 1) {
                            still.add(bot.id + ", seed " + seed + ", step " + b.tick() + ": " + u.stat.type + " of side " + u.side + " at " + u.x + "," + u.y);
                        }
                    }
                }
            }
        });
        assertEquals(java.util.Set.of(), still);
    }

    /** From whatever building they come and however large it is, guards reach whoever attacks. */
    @Test
    void guardsComeOutOfEveryBuilding() {
        for (int size = 1; size <= 5; size++) {
            BattleRecord r = field(300);
            r.unitStats.add(stat("attacker", 1_000, 1, 1_000));
            r.unitStats.add(stat("guard", 100, 10, 1_000));
            r.unitStats.get(0).range = 500;
            r.unitStats.get(1).range = 500;
            r.unitStats.get(1).speed = 250;
            r.army.add(slot(0, 1));
            BattleRecord.StructureStat s = house(1, "defence", 25, 25, size, 1_000);
            BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
            g.stat = 1;
            g.count = 2;
            s.guards.add(g);
            g.reach = 12_000;
            g.every = 500;
            r.structures.add(s);
            Battle b = new Battle(r);
            assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 18_500, 26_500)));
            for (int i = 0; i < 100; i++) {
                b.step();
            }
            assertEquals(3, b.units.size());
            assertTrue(b.units.get(0).hp < 1_000, "guards of a building of " + size + " tiles never arrive");
        }
    }

    /** What stands in the way of a target nobody can walk to is broken first, and only that. Since version 11 he walks over it. */
    @Test
    void aTargetBehindBuildingsIsReached() {
        for (int version : new int[] {BattleRecord.TAKING_PART - 1, BattleRecord.TAKING_PART}) {
            assertEquals(version < BattleRecord.TAKING_PART ? 1 : 0, fallenOnTheWay(version));
        }
    }

    private static long fallenOnTheWay(int version) {
        BattleRecord r = field(600);
        r.simVersion = version;
        BattleRecord.UnitStat ram = stat("ram", 1_000, 50, 1_000);
        ram.range = 500;
        ram.speed = 250;
        ram.prefer = "defence";
        ram.seeks = 1;
        r.unitStats.add(ram);
        r.army.add(slot(0, 1));
        r.structures.add(house(1, "defence", 25, 25, 1, 200));
        r.structures.get(0).traits = 1;
        for (int i = 0; i < 9; i++) {
            if (i != 4) {
                r.structures.add(house(2 + i, "storage", 24 + i % 3, 24 + i / 3, 1, 200));
            }
        }
        Battle b = new Battle(r);
        assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 15_000, 25_500)));
        while (!b.ended() && b.structures.get(0).alive()) {
            b.step();
        }
        assertFalse(b.structures.get(0).alive(), "never reached");
        return b.structures.stream().filter(s -> !s.alive() && s.stat.kind.equals("storage")).count();
    }

    /** A guard who cannot get out, and whom nobody can reach, holds up no attack. */
    @Test
    void aGuardNobodyCanReachIsLeftAlone() {
        BattleRecord r = field(1_300);
        BattleRecord.UnitStat soldier = stat("soldier", 100_000, 50, 1_000);
        soldier.range = 500;
        soldier.speed = 250;
        r.unitStats.add(soldier);
        BattleRecord.UnitStat guard = stat("guard", 100, 1, 1_000);
        guard.range = 500;
        guard.speed = 250;
        r.unitStats.add(guard);
        r.army.add(slot(0, 2));
        BattleRecord.StructureStat hut = house(1, "defence", 25, 25, 1, 200);
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = 1;
        g.count = 3;
        hut.guards.add(g);
        g.reach = 12_000;
        g.every = 300;
        r.structures.add(hut);
        for (int i = 0; i < 9; i++) {
            if (i != 4) {
                r.structures.add(house(2 + i, "other", 24 + i % 3, 24 + i / 3, 1, 200));
            }
        }
        Battle b = new Battle(r);
        assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 15_000, 25_500)));
        assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 36_000, 25_500)));
        while (!b.ended()) {
            b.step();
        }
        assertEquals(100, b.result().percent, "after " + b.tick() + " steps");
    }

    /** Every pulse of a tactic comes, none too early, and what lasts until the next one leaves no gap. */
    @Test
    void pulsesOfATacticComeInTime() {
        for (Content.TacticDef t : CONTENT.tactics) {
            if (!List.of("heal", "damage", "haste").contains(t.kind)) {
                continue;
            }
            BattleRecord r = new BattleRecord();
            r.gridSize = 54;
            r.tickMs = CONTENT.rules.tickMs;
            r.maxTicks = 500;
            r.unitStats.add(stat("walker", 1_000_000, 0, 60_000));
            r.army.add(slot(0, 1));
            r.unitStats.add(stat("waiting", 1, 1, 60_000)); // somebody who can still do harm: the battle goes on
            r.army.add(slot(1, 1));
            r.structures.add(gun(1, 30, 30, 1_000_000, 0));
            BattleRecord.TacticSlot s = new BattleRecord.TacticSlot();
            s.kind = t.kind;
            s.amount = 7;
            s.radius = 60_000;
            s.pulses = t.pulses;
            s.every = RECORDS.beat(t.everyMs, 100);
            s.count = 1;
            r.tactics.add(s);
            Battle b = new Battle(r);
            assertTrue(b.give(new Order(0, Order.DEPLOY, 0, 2_000, 2_000)));
            Battle.Unit walker = b.units.get(0);
            walker.hp = 1;
            assertTrue(b.give(new Order(0, Order.INVOKE, 0, 27_000, 27_000)));
            int seen = 0;
            while (b.tick() * r.tickMs <= t.pulses * t.everyMs + 1_000) {
                assertFalse(b.ended(), t.id);
                int before = b.structures.get(0).hp - walker.hp;
                int now = b.tick() * r.tickMs;
                b.step();
                boolean came = t.kind.equals("haste") ? false : b.structures.get(0).hp - walker.hp != before;
                if (came) {
                    assertTrue(now >= seen * t.everyMs && now < seen * t.everyMs + 2 * r.tickMs, t.id + ": pulse " + seen + " at " + now + " ms");
                    seen++;
                }
                if (t.kind.equals("haste")) {
                    assertTrue(now >= t.pulses * t.everyMs || now < walker.boostUntil * r.tickMs, t.id + ": a gap at " + now + " ms");
                }
            }
            assertEquals(t.kind.equals("haste") ? 0 : t.pulses, seen, t.id);
            assertTrue(t.kind.equals("haste") ? walker.boostUntil * r.tickMs < t.pulses * t.everyMs + 3 * r.tickMs : walker.boostUntil == 0, t.id + " lasts too long");
        }
    }

    @Test
    void forbiddenOrdersChangeNothing() {
        GoldenBattle g = scenarios().get(2);
        Battle b = new Battle(g.record);
        long before = b.hash();
        assertFalse(b.give(new Order(0, Order.DEPLOY, 0, 20000, 20000)), "on top of the core");
        assertFalse(b.give(new Order(0, Order.DEPLOY, 99, 500, 500)), "unknown slot");
        assertFalse(b.give(new Order(0, Order.DEPLOY, -1, 500, 500)), "negative slot");
        assertFalse(b.give(new Order(0, Order.DEPLOY, 0, 60_000, 500)), "outside");
        assertFalse(b.give(new Order(4, Order.DEPLOY, 0, 500, 500)), "not this step");
        assertFalse(b.give(new Order(0, "win", 0, 500, 500)), "unknown kind");
        b.step();
        Battle quiet = new Battle(g.record);
        quiet.step();
        assertEquals(quiet.hash(), b.hash());
        assertNotEquals(before, b.hash());
    }

    @Test
    void cannotDeployMoreThanThereIs() {
        GoldenBattle g = scenarios().get(0);
        Battle b = new Battle(g.record);
        int allowed = 0;
        for (int i = 0; i < 100; i++) {
            allowed += b.give(new Order(0, Order.DEPLOY, 0, 500, 500)) ? 1 : 0;
        }
        assertEquals(g.record.army.get(0).count, allowed);
    }

    @Test
    void retreatBringsTheUndeployedHome() {
        GoldenBattle g = scenarios().get(1);
        BattleResult r = Battle.run(g.record, List.of(
                new Order(0, Order.DEPLOY, 0, 500, 500), new Order(5, Order.RETREAT, 0, 0, 0)));
        assertEquals(5, r.ticks);
        assertEquals(0, r.stars);
        assertArrayEquals(new int[] {g.record.army.get(0).count - 1, g.record.army.get(1).count}, r.returning);
    }

    @Test
    void lootFollowsDamageAndIsNeverMoreThanThereWas() {
        for (GoldenBattle g : scenarios()) {
            BattleResult r = Battle.run(g.record, g.orders);
            for (int k = 0; k < 3; k++) {
                final int res = k;
                long total = g.record.structures.stream().mapToLong(s -> s.loot[res]).sum();
                assertTrue(r.loot[k] <= total, g.name);
                if (r.percent == 100) {
                    assertEquals(total, r.loot[k], g.name);
                }
            }
        }
    }

    @Test
    void squareRootIsExact() {
        for (long n = 0; n < 200_000; n++) {
            long r = Battle.root(n);
            assertTrue(r * r <= n && (r + 1) * (r + 1) > n, "root of " + n);
        }
        assertEquals(56568, Battle.root(3_200_000_000L));
    }

    private static BattleRecord.UnitStat of(BattleRecord r, String type) {
        return r.unitStats.stream().filter(u -> u.type.equals(type)).findFirst().orElseThrow();
    }

    private static BattleRecord record(String attacking, String defending) {
        Content.BotDef bot = CONTENT.bots.get(6);
        return scenario("", bot.era, bot.layout, bot.loot, 7, attacking, defending).record;
    }

    /** A nation changes its own special unit, and those who defend the town in its place, and nothing else in the record. */
    @Test
    void nationsAreFrozenIntoTheRecord() {
        BattleRecord plain = record("", "");
        for (Content.NationDef n : CONTENT.nations) {
            BattleRecord r = record(n.id, "");
            assertEquals(n.id, r.attackerNation);
            for (int i = 0; i < plain.unitStats.size(); i++) {
                BattleRecord.UnitStat was = plain.unitStats.get(i);
                BattleRecord.UnitStat is = r.unitStats.get(i);
                boolean mine = i < plain.army.size(); // after them come the guards of the other side
                assertEquals(was.type, is.type);
                if (!mine || !was.type.equals(n.special.replaces)) {
                    assertEquals(Golden.JSON.valueToTree(was), Golden.JSON.<com.fasterxml.jackson.databind.JsonNode>valueToTree(is), n.id + " " + was.type);
                    continue;
                }
                Content.UnitLevel own = n.special.levels.get(was.level - 1);
                assertEquals(List.of(own.hp, own.damage, own.range), List.of(is.hp, is.damage, is.range), n.id + " " + was.type);
                assertEquals(own.periodMs * 100.0 / CONTENT.rules.tickMs, is.period, 1, n.id);
            }
            assertEquals(Golden.JSON.valueToTree(plain.structures), Golden.JSON.<com.fasterxml.jackson.databind.JsonNode>valueToTree(r.structures));
            BattleRecord d = record("", n.id);
            assertEquals(n.id, d.defenderNation);
            for (int i = 0; i < plain.unitStats.size(); i++) {
                BattleRecord.UnitStat was = plain.unitStats.get(i);
                Content.UnitDef u = CONTENT.unit(was.type);
                boolean same = Golden.JSON.valueToTree(was).equals(Golden.JSON.<com.fasterxml.jackson.databind.JsonNode>valueToTree(d.unitStats.get(i)));
                assertEquals(i < plain.army.size() || !(u.defends.isEmpty() ? u.id : u.defends).equals(n.special.replaces), same, n.id + " " + was.type);
            }
            assertEquals(Golden.JSON.valueToTree(plain.structures), Golden.JSON.<com.fasterxml.jackson.databind.JsonNode>valueToTree(d.structures));
        }
    }

    /** An army called by a tactic stands on the field at once; it cannot be called into the middle of the town. */
    @Test
    void troopTacticsPutAnArmyOnTheField() {
        Village attacker = new Village();
        attacker.buildings.add(new Village.Building());
        attacker.buildings.get(0).type = "towncenter";
        attacker.buildings.get(0).level = 9;
        attacker.stock.put("t-phalanx", 2);
        BattleRecord r = RECORDS.build(attacker, CONTENT.bots.get(8).layout, "", Map.of(), 5);
        assertEquals(1, r.tactics.size());
        Battle b = new Battle(r);
        assertFalse(b.give(new Order(0, Order.INVOKE, 0, 27_000, 27_000)));
        assertTrue(b.give(new Order(0, Order.INVOKE, 0, 1_500, 20_000)));
        assertTrue(b.give(new Order(0, Order.INVOKE, 0, 1_500, 24_000)));
        assertFalse(b.give(new Order(0, Order.INVOKE, 0, 1_500, 28_000)), "there were two");
        assertEquals(2 * CONTENT.tactic("t-phalanx").amounts.get(0), b.units.stream().filter(u -> u.side == Battle.ATTACKER).count());
        List<Order> orders = List.of(new Order(0, Order.INVOKE, 0, 1_500, 20_000));
        assertEquals(0, Battle.run(r, orders).returning.length, "none of them goes home");
    }

    /** What the events count. */
    @Test
    void whatHasFallenIsCounted() {
        Village attacker = BARBARIANS.warband(3, 100);
        Content.BotDef bot = CONTENT.bots.get(4);
        BattleRecord r = RECORDS.build(attacker, bot.layout, "", bot.loot, 3);
        Battle fought = Battle.fought(r, Barbarians.orders(r, 3));
        Map<String, Integer> fallen = fought.fallen();
        int percent = fought.result().percent;
        assertTrue(percent > 20, "a battle that says something: " + percent);
        int kinds = fallen.entrySet().stream().filter(e -> e.getKey().startsWith("kind:")).mapToInt(Map.Entry::getValue).sum();
        int types = fallen.entrySet().stream().filter(e -> !e.getKey().startsWith("kind:") && !e.getKey().equals("guards")).mapToInt(Map.Entry::getValue).sum();
        assertEquals(kinds, types);
        assertTrue(kinds > 0);
    }

    private static final int SEEDS = Boolean.getBoolean("balance") ? 24 : 8;

    /** Average share destroyed by armies that are too small to win everything. */
    static double strengthOf(String nation) {
        List<Content.BotDef> bots = CONTENT.bots.stream().filter(b -> b.era >= 4 && b.era <= 10 && (SEEDS > 8 || b.id.endsWith("-0"))).toList();
        return bots.parallelStream().flatMap(b -> java.util.stream.Stream.of(40, 60, 80).map(share -> new Object[] {b, share})).mapToDouble(o -> {
            Content.BotDef bot = (Content.BotDef) o[0];
            Map<String, Integer> army = new java.util.HashMap<>();
            for (String base : List.of("soldier", "archer", "cavalry")) { // the units nations differ in
                army.put(base, (base.equals("cavalry") ? 3 : 12) * (int) o[1] * bot.era / 700);
            }
            Village attacker = attacker(bot.era, army);
            attacker.nation = nation;
            attacker.victorious = true; // at its strongest
            long sum = 0;
            for (long seed = 1; seed <= SEEDS; seed++) {
                BattleRecord r = RECORDS.build(attacker, bot.layout, "", bot.loot, seed);
                sum += Battle.run(r, Barbarians.orders(r, seed)).percent;
            }
            return sum / (double) SEEDS;
        }).average().orElse(0);
    }

    /** Every nation is worth choosing for the attack, and none runs away from the others. */
    @Test
    void noNationRunsAway() {
        double plain = strengthOf("");
        Map<String, Double> gain = new java.util.concurrent.ConcurrentSkipListMap<>();
        CONTENT.nations.parallelStream().forEach(n -> gain.put(n.id, strengthOf(n.id) - plain));
        if (Boolean.getBoolean("balance")) {
            System.out.printf("without a nation %.1f%%, more with one: %s%n", plain, gain);
        }
        assertTrue(plain > 20 && plain < 80, "the armies say nothing: " + plain);
        double least = Boolean.getBoolean("balance") ? 1 : 0.5; // with few battles chance weighs more
        gain.forEach((n, g) -> assertTrue(g > least && g < 10, "out of balance: " + gain));
    }

    /** Average share that an army destroys of a town which is defended by everything it has, and where the fight is about the Town Center. */
    static double openTo(String nation) {
        return java.util.stream.IntStream.rangeClosed(4, 18).parallel().boxed().flatMap(era -> java.util.stream.Stream.of(50, 75, 100).map(share -> new int[] {era, share})).mapToDouble(o -> {
            Content.BotDef bot = CONTENT.bots.stream().filter(b -> b.era == o[0]).findFirst().orElseThrow();
            Village defender = VillageRulesTest.developed(o[0]);
            defender.nation = nation;
            RecordBuilder.Edge edge = new RecordBuilder.Edge();
            edge.shield = RULES.growth.shieldOf(defender, false);
            Village attacker = BARBARIANS.warband(o[0], o[1]);
            long sum = 0;
            for (long seed = 1; seed <= SEEDS; seed++) {
                BattleRecord r = RECORDS.build(attacker, bot.layout, nation, bot.loot, seed, edge);
                sum += Battle.run(r, Barbarians.orders(r, seed)).percent;
            }
            return sum / (double) SEEDS;
        }).average().orElse(0);
    }

    /** Defenders and guns that a nation adds help, but no town is safe because of them. */
    @Test
    void noNationIsSafeBehindItsWalls() {
        double plain = openTo("");
        Map<String, Double> saved = new java.util.TreeMap<>();
        for (Content.NationDef n : CONTENT.nations) {
            saved.put(n.id, plain - openTo(n.id));
        }
        if (Boolean.getBoolean("balance")) {
            System.out.printf("destroyed without a nation %.1f%%, less with one: %s%n", plain, saved);
        }
        assertTrue(plain > 20 && plain < 95, "the armies say nothing: " + plain);
        saved.forEach((n, s) -> assertTrue(s > -1 && s < 10, "out of balance: " + saved));
    }

    /** As far as the Library and the University of this age allow. */
    static void grow(Village v, int era) {
        for (Content.SubjectDef s : CONTENT.growth.subjects) {
            int levels = (int) java.util.stream.IntStream.rangeClosed(1, s.most).filter(n -> RULES.growth.lessonEra(s.id, n) <= era).count();
            if (levels > 0) {
                v.learned.put(s.id, levels);
            }
        }
    }

    /** Two towns that have grown alike meet as they did before; one that has grown more has something from it; a general helps and does not decide. */
    @Test
    void growthOnBothSidesKeepsTheBalance() {
        Growth growth = new VillageRules(CONTENT).growth;
        for (int era : new int[] {7, 11, 15, 18}) {
            double[] share = new double[4];
            for (int way = 0; way < 4; way++) {
                Village attacker = BARBARIANS.warband(era, 60);
                if (way > 0) {
                    grow(attacker, era);
                }
                if (way == 3) {
                    Village.General c = new Village.General();
                    c.trained = true;
                    c.level = CONTENT.unit("alexander").top(era);
                    attacker.generals.put("alexander", c);
                    attacker.leader = "alexander";
                }
                Growth.Shield shield = way == 1 ? new Growth.Shield() : growth.shieldOf(attacker, false);
                share[way] = CONTENT.bots.stream().filter(b -> b.era == era).flatMap(b -> java.util.stream.LongStream.rangeClosed(1, 10)
                        .mapToObj(seed -> new Object[] {b, seed})).parallel().mapToInt(o -> {
                            Content.BotDef b = (Content.BotDef) o[0];
                            BattleRecord r = RECORDS.build(attacker, b.layout, "", b.loot, (long) o[1], new RecordBuilder.Edge().with(shield));
                            return Battle.run(r, Barbarians.orders(r, (long) o[1])).percent;
                        }).average().orElse(0);
            }
            String all = String.format("era %d: ungrown %.0f%%, against one that has not grown %.0f%%, against an equal %.0f%%, with a general %.0f%%", era, share[0], share[1], share[2], share[3]);
            if (Boolean.getBoolean("balance")) {
                System.out.println(all);
            }
            assertEquals(share[0], share[2], 35, all); // the research gives whoever defends more to learn than whoever attacks: 31 at age 11 with its numbers
            assertTrue(share[1] > share[2], all);
            assertTrue(share[3] >= share[2] - 2 && share[3] < share[2] + 25, all);
        }
    }

    /** Whoever helps most with these kinds takes the next free seat of the Primary Chamber, and Committees count with it. */
    private static void appoint(Village v, int quality, List<String> kinds) {
        v.buildings.removeIf(b -> b.type.equals(Council.HOUSE));
        Content.BuildingDef house = CONTENT.building(Council.HOUSE);
        int era = RULES.era(v);
        put(v, Council.HOUSE, (int) house.levels.stream().filter(l -> l.era <= era).count(), 0, 0, 0);
        for (int seats = RULES.growth.seats(v, Council.HOUSE); seats > 0; seats--) {
            Village.Find best = null;
            int most = -1;
            for (Content.FindDef d : CONTENT.growth.finds) {
                if (d.duty.isEmpty() || RULES.council.seated(v, "home", d.id) != null) {
                    continue;
                }
                Village.Find f = new Village.Find();
                f.id = v.nextId;
                f.house = Council.HOUSE;
                f.kind = d.id;
                f.rank = quality;
                f.wing = "home";
                v.finds.add(f);
                int sum = kinds.stream().mapToInt(k -> RULES.growth.sum(v, k, false)).sum();
                v.finds.remove(f);
                if (sum > most) {
                    most = sum;
                    best = f;
                }
            }
            v.nextId++;
            v.finds.add(best);
        }
    }

    /** Full chambers on both sides, one chosen for attacks and one for defence, leave a battle about as it was; whoever has nobody there is at a disadvantage. */
    @Test
    void councilsOnBothSidesKeepTheBalance() {
        List<String> attack = List.of("damage:barracks", "damage:soldier", "damage:archer", "damage:rangedcav", "hp:cavalry", "quick:cavalry", "quick:soldier", "hp:heavytank", "damage:heavytank", "hp:fighter", "damage:fighter", "hp:bomber", "damage:bomber", "hp:machinegun", "damage:machinegun");
        List<String> defence = List.of("strength:walls", "guns:shooting", "guns:airdefense", "guns:redoubt", "guard:hp:all", "guard:damage:all");
        for (int era : new int[] {7, 11, 15, 18}) {
            int quality = era < 9 ? 3 : era < 13 ? 4 : 5;
            double[] share = new double[4]; // nobody has a council, both have one, only the attacker, only the defender
            for (int way = 0; way < 4; way++) {
                Village attacker = BARBARIANS.warband(era, 60);
                Village defender = warBase(era);
                defender.laws.clear();
                grow(attacker, era);
                grow(defender, era);
                if (way == 1 || way == 2) {
                    appoint(attacker, quality, attack);
                }
                if (way == 1 || way == 3) {
                    appoint(defender, quality, defence);
                }
                Growth.Shield shield = RULES.growth.shieldOf(defender, false);
                share[way] = CONTENT.bots.stream().filter(b -> b.era == era).flatMap(b -> java.util.stream.LongStream.rangeClosed(1, 10).mapToObj(seed -> new Object[] {b, seed})).parallel().mapToInt(o -> {
                    Content.BotDef b = (Content.BotDef) o[0];
                    BattleRecord r = RECORDS.build(attacker, b.layout, "", b.loot, (long) o[1], new RecordBuilder.Edge().with(shield));
                    return Battle.run(r, Barbarians.orders(r, (long) o[1])).percent;
                }).average().orElse(0);
                if (Boolean.getBoolean("balance") && way == 1) {
                    System.out.println("council " + era + ": attacker " + attack.stream().map(k -> k + " " + RULES.growth.sum(attacker, k, false)).toList() + " " + attacker.finds.stream().map(f -> f.kind).toList());
                    System.out.println("council " + era + ": defender " + defence.stream().map(k -> k + " " + RULES.growth.sum(defender, k, false)).toList() + " " + defender.finds.stream().map(f -> f.kind).toList());
                }
            }
            String all = String.format("council %d: nobody %.0f%%, both %.0f%%, only the attacker %.0f%%, only the defender %.0f%%", era, share[0], share[1], share[2], share[3]);
            if (Boolean.getBoolean("balance")) {
                System.out.println(all);
            }
            assertEquals(share[0], share[1], 12, all);
            assertTrue(share[2] > share[0] - 1 && share[3] < share[0] + 1, all); // in the seventh age a council has only just begun
        }
    }

    /** Every exhibit of the Main Hall that a Museum of this age has, filled as somebody would who has collected for a while; the Showcase stays empty. */
    static void exhibit(Village v, int era, boolean attacks) {
        List<String> weapon = attacks ? List.of("damage:barracks", "damage:factory", "foe:strength:tower", "foe:guns:snipertower", "damage:airstrip") : List.of("damage:barracks", "damage:barracks", "damage:generals", "damage:generals", "damage:factory");
        List<String> armor = attacks ? List.of("hp:barracks", "hp:factory", "hp:airstrip", "hp:barracks", "hp:factory") : List.of("strength:tower", "guns:tower", "guard:hp:all", "foe:hp:barracks", "foe:damage:factory");
        int level = (int) CONTENT.building(Museum.HOUSE).levels.stream().filter(l -> l.era <= era).count();
        int stars = era < 9 ? 2 : era < 13 ? 3 : 4;
        for (Content.TypeDef t : CONTENT.museum.types) {
            List<Content.FindDef> kinds = CONTENT.growth.finds.stream().filter(f -> f.hall.equals(Growth.HOME) && (t.id.equals(Museum.MYTHICAL) ? f.mythical : f.type.equals(t.id)))
                    .sorted(java.util.Comparator.comparingInt(f -> -useful(f, attacks))).toList();
            for (int i = 0; i < RULES.museum.exhibits(t, Growth.HOME, level); i++) {
                Village.Find f = new Village.Find();
                f.id = v.nextId++;
                f.house = Museum.HOUSE;
                f.kind = kinds.get(i).id;
                f.mythical = t.id.equals(Museum.MYTHICAL);
                f.rank = stars;
                f.wing = Growth.HOME;
                for (int at = 0; at < (f.mythical ? 6 : 5); at++) {
                    f.levels.add(Math.min(RULES.museum.levelMost(), 1 + era / 2));
                    if (!RULES.museum.precious(f)) {
                        f.traits.add(t.id.equals("weapon") ? weapon.get(at) : t.id.equals("armor") ? armor.get(at) : "refund");
                        f.tiers.add(2);
                    }
                }
                v.finds.add(f);
            }
        }
    }

    /** How many benefits of a Legendary artifact help in a battle on this side. */
    private static int useful(Content.FindDef f, boolean attacks) {
        List<String> good = attacks ? List.of("hp:", "damage:", "foe:strength", "foe:guns", "foe:guard", "quick", "speed", "rally") : List.of("strength", "guns", "guard", "pace", "foe:hp", "foe:damage");
        return (int) f.home.stream().filter(k -> good.stream().anyMatch(k::startsWith)).count();
    }

    /** What stands in the Museum gives a lead over somebody who shows nothing, and cancels out between two who have collected alike. */
    @Test
    void museumsOnBothSidesKeepTheBalance() {
        for (int era : new int[] {7, 11, 15, 18}) {
            double[] share = new double[4]; // nobody shows anything, both do, only the attacker, only the defender
            int battles = era == 7 ? 40 : 10; // a new Museum gives 3 %: it takes more battles until that shows
            for (int way = 0; way < 4; way++) {
                Village attacker = BARBARIANS.warband(era, 60);
                Village defender = warBase(era);
                defender.laws.clear();
                defender.finds.clear();
                grow(attacker, era);
                grow(defender, era);
                if (way == 1 || way == 2) {
                    exhibit(attacker, era, true);
                }
                if (way == 1 || way == 3) {
                    exhibit(defender, era, false);
                }
                Growth.Shield shield = RULES.growth.shieldOf(defender, false);
                share[way] = CONTENT.bots.stream().filter(b -> b.era == era).flatMap(b -> java.util.stream.LongStream.rangeClosed(1, battles).mapToObj(seed -> new Object[] {b, seed})).parallel().mapToInt(o -> {
                    Content.BotDef b = (Content.BotDef) o[0];
                    BattleRecord r = RECORDS.build(attacker, b.layout, "", b.loot, (long) o[1], new RecordBuilder.Edge().with(shield));
                    return Battle.run(r, Barbarians.orders(r, (long) o[1])).percent;
                }).average().orElse(0);
                if (Boolean.getBoolean("balance") && way == 1) {
                    System.out.println("museum " + era + ": attacker " + List.of("hp:barracks", "damage:barracks", "foe:strength:tower", "foe:guns:snipertower").stream().map(k -> k + " " + RULES.growth.sum(attacker, k, false)).toList());
                    System.out.println("museum " + era + ": defender " + List.of("strength:tower", "guns:tower", "guard:hp:all", "foe:hp:barracks", "foe:damage:factory").stream().map(k -> k + " " + RULES.growth.sum(defender, k, false)).toList());
                }
            }
            String all = String.format("museum %d: nobody %.1f%%, both %.1f%%, only the attacker %.1f%%, only the defender %.1f%%", era, share[0], share[1], share[2], share[3]);
            if (Boolean.getBoolean("balance")) {
                System.out.println(all);
            }
            assertEquals(share[0], share[1], 24, all); // with the values of the research the War Hall of a defender weighs more, most of all in the last ages
            assertTrue(share[2] > share[0] && share[3] < share[0], all);
        }
    }

    /** Munitions as somebody has them who has worked at it for a while: two for everybody, as good as chance would have it, at half of what the Manufactory of that age allows. */
    private static void equip(Village v, int era, long seed) {
        int level = (int) CONTENT.building("manufactory").levels.stream().filter(l -> l.era <= era).count();
        Random random = new Random(seed);
        for (Content.WearerDef w : CONTENT.manufactory.wearers) {
            List<Content.MunitionDef> suits = new ArrayList<>(CONTENT.manufactory.munitions.stream().filter(m -> m.level <= level && m.fits.contains(w.id)).toList());
            Collections.shuffle(suits, random);
            for (int place = 0; place < Math.min(Manufactory.PLACES, suits.size()); place++) {
                Village.Piece p = new Village.Piece();
                p.id = v.nextId++;
                p.kind = suits.get(place).id;
                p.level = Math.max(1, suits.get(place).recipes.size() * level / 12);
                p.on = w.id;
                p.place = place;
                v.pieces.add(p);
            }
        }
    }

    /** The same holds for munitions. */
    @Test
    void munitionsOnBothSidesKeepTheBalance() {
        for (int era : new int[] {11, 13, 15, 18}) {
            double[] share = new double[4]; // nobody has any, both do, only the attacker, only the defender
            for (int way = 0; way < 4; way++) {
                List<Content.BotDef> towns = CONTENT.bots.stream().filter(b -> b.era == era).toList();
                int which = way;
                share[way] = java.util.stream.LongStream.rangeClosed(1, 20).parallel().mapToDouble(seed -> {
                    Village attacker = BARBARIANS.warband(era, 60);
                    Village defender = warBase(era);
                    defender.laws.clear();
                    grow(attacker, era);
                    grow(defender, era);
                    if (which == 1 || which == 2) {
                        equip(attacker, era, seed);
                    }
                    if (which == 1 || which == 3) {
                        equip(defender, era, -seed);
                    }
                    Growth.Shield shield = RULES.growth.shieldOf(defender, false);
                    return towns.stream().mapToInt(b -> {
                        BattleRecord r = RECORDS.build(attacker, b.layout, "", b.loot, seed, new RecordBuilder.Edge().with(shield));
                        return Battle.run(r, Barbarians.orders(r, seed)).percent;
                    }).average().orElse(0);
                }).average().orElse(0);
            }
            String all = String.format("munitions %d: nobody %.0f%%, both %.0f%%, only the attacker %.0f%%, only the defender %.0f%%", era, share[0], share[1], share[2], share[3]);
            if (Boolean.getBoolean("balance")) {
                System.out.println(all);
            }
            assertEquals(share[0], share[1], 12, all);
            assertTrue(share[2] > share[0] && share[3] < share[0] + 1, all);
        }
    }

    /** The town of barbarians as the War Base of somebody who has grown, with every house that sends out helpers as near to the middle as there is room. */
    private static Village asWarBase(Content.BotDef bot) {
        Village v = warBase(bot.era);
        v.buildings.clear();
        for (Content.PlacedDef p : bot.layout) {
            put(v, p.type, p.level, p.x, p.y, p.turn);
        }
        for (String house : List.of("alliancegate", "castle", "commandpost", "stronghold", "embassy")) {
            Content.BuildingDef def = CONTENT.building(house);
            int level = (int) def.levels.stream().filter(l -> l.era <= bot.era).count();
            int middle = CONTENT.rules.gridSize / 2;
            java.util.stream.IntStream.range(0, 4 * middle * middle).boxed().filter(at -> level > 0 && RULES.free(v, def, 0, at % (2 * middle), at / (2 * middle), -1))
                    .min(java.util.Comparator.comparingInt(at -> Math.abs(at % (2 * middle) + def.size / 2 - middle) + Math.abs(at / (2 * middle) + def.size / 2 - middle)))
                    .ifPresent(at -> put(v, house, level, at % (2 * middle), at / (2 * middle), 0));
        }
        grow(v, bot.era);
        return v;
    }

    private static void put(Village v, String type, int level, int x, int y, int turn) {
        Village.Building b = new Village.Building();
        b.id = v.nextId++;
        b.type = type;
        b.level = level;
        b.x = x;
        b.y = y;
        b.turn = turn;
        v.buildings.add(b);
    }

    /** Not a check: what an equal with a whole army leaves of a War Base, when nobody helps its owner and when everybody does. Run with -Dbalance=true. */
    @Test
    void warTable() {
        if (!Boolean.getBoolean("balance")) {
            return;
        }
        for (int era : new int[] {6, 9, 12, 15, 18}) {
            Village attacker = BARBARIANS.warband(era, 100);
            grow(attacker, era);
            CONTENT.laws.laws.forEach(l -> attacker.laws.put(l.id, 4)); // as warBase does for the other side
            attacker.nation = "greece";
            attacker.formed.addAll(List.of("a-aztecs", "a-americans"));
            attacker.generals.put("alexander", new Village.General());
            attacker.generals.get("alexander").trained = true;
            attacker.generals.get("alexander").level = CONTENT.unit("alexander").top(era);
            attacker.leader = "alexander";
            StringBuilder line = new StringBuilder(String.format("war %2d", era));
            for (boolean helped : new boolean[] {false, true}) {
                List<BattleResult> results = CONTENT.bots.stream().filter(b -> b.era == era).<BattleRecord>flatMap(b -> {
                    Village v = asWarBase(b);
                    RecordBuilder.Edge edge = RecordBuilder.Edge.of(CONTENT, 10, 10).with(RULES.growth.shieldOf(v, true));
                    edge.allies = RECORDS.coalitionTroops(attacker, "attack", 10);
                    if (helped) {
                        Village.Guest sent = new Village.Guest();
                        sent.unit = "archer";
                        sent.level = era - CONTENT.unit("archer").era + 1;
                        sent.count = RULES.guestRoom(v) + CONTENT.alliances.perk(10, "guests");
                        edge.hosts = RECORDS.hosts(v, 10, List.of(sent), Map.of("t-bowman", 1 + RULES.capacity(v, "stronghold") / 20));
                    }
                    List<Content.PlacedDef> base = RECORDS.warLayoutOf(v);
                    return java.util.stream.LongStream.rangeClosed(1, 10).mapToObj(seed -> RECORDS.build(attacker, base, v.nation, Map.of(), seed, edge));
                }).toList().parallelStream().map(r -> Battle.run(r, Barbarians.orders(r, Long.parseLong(r.seed)))).toList();
                line.append(String.format("   %s: %3.0f%% %.1f stars", helped ? "with helpers" : "alone", results.stream().mapToInt(r -> r.percent).average().orElse(0),
                        results.stream().mapToInt(r -> r.stars).average().orElse(0)));
            }
            System.out.println(line);
        }
    }

    /** Not a check, a balance table: run with -Dbalance=true to see how the scenarios go. */
    @Test
    void balanceTable() {
        if (!Boolean.getBoolean("balance")) {
            return;
        }
        for (int era = 1; era <= CONTENT.eras.size(); era++) {
            final int now = era;
            StringBuilder line = new StringBuilder(String.format("era %2d", era));
            for (int share : new int[] {60, 100}) {
                Village attacker = BARBARIANS.warband(era, share);
                var results = CONTENT.bots.stream().filter(b -> b.era == now).flatMap(b -> java.util.stream.LongStream.rangeClosed(1, 12)
                        .mapToObj(seed -> new Object[] {b, seed})).parallel().map(o -> {
                            Content.BotDef b = (Content.BotDef) o[0];
                            BattleRecord r = RECORDS.build(attacker, b.layout, "", b.loot, (long) o[1]);
                            return Battle.run(r, Barbarians.orders(r, (long) o[1]));
                        }).toList();
                line.append(String.format("   %3d%% of the army: %3.0f%% %.1f stars %4.0f steps", share, results.stream().mapToInt(r -> r.percent).average().orElse(0),
                        results.stream().mapToInt(r -> r.stars).average().orElse(0), results.stream().mapToInt(r -> r.ticks).average().orElse(0)));
            }
            System.out.println(line);
        }
        for (GoldenBattle g : scenarios()) {
            long t0 = System.nanoTime();
            BattleResult r = Battle.run(g.record, g.orders);
            System.out.printf("%-22s %3d%% %d stars %5d steps defences %-5s home %-28s %4d ms%n", g.name, r.percent,
                    r.stars, r.ticks, r.defencesDown ? "down" : "stand", java.util.Arrays.toString(r.returning),
                    (System.nanoTime() - t0) / 1_000_000);
        }
    }
}
