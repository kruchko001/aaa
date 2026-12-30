package com.astra.rules;

import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Hundreds of kinds of effects are taught, displayed and decreed. This looks at a town that has everything, lets one kind after the other work alone, and
 * notes which prices, times, amounts and values of a battle are different then. With -Deffects.table=true it prints them all, to be read by somebody.
 */
class EffectsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int LAST = VillageRulesTest.CONTENT.eras.size();
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;
    /** Bonuses for whole battles are paid out by the server, which has tests of its own for them; the reports of spies are written there too. */
    private static final Set<String> ON_THE_SERVER = Set.of("bounty:food", "bounty:gold", "bounty:oil", "domination", "domination:food", "domination:gold", "domination:oil", "goods:battle", "won:fragments", "warWon:platinum",
            "warReward:food", "warReward:gold", "warReward:oil", "rubies", "loot", "loot:food", "loot:gold", "loot:oil", "allianceXp:first", "allianceXp:forty", "allianceXp:sixty", "allianceXp:win", "spy:research", "spy:support", "spy:museum");
    /** Effects that are easily taken for others, with the one value of a battle that each of them changes. */
    private static final Map<String, String> ONLY = Map.ofEntries(Map.entry("wave:apc", "apc.wave"), Map.entry("wave:transport", "transport.wave"), Map.entry("war:wave:transport", "transport.wave"),
            Map.entry("wave:garrison", "garrison.guardWave"), Map.entry("waves:apc", "apc.waveEvery"), Map.entry("waves:recon", "recon.waveEvery"), Map.entry("waves:transport", "transport.waveEvery"),
            Map.entry("sooner:apc", "apc.waveEvery"), Map.entry("sooner:recon", "recon.waveEvery"), Map.entry("sooner:transport", "transport.waveEvery"), Map.entry("farther:apc", "apc.range"),
            Map.entry("cargo:apc", "apc.waveMost"), Map.entry("brings:supportheli", "supportheli.brings"), Map.entry("drops:supportheli", "supportheli.drops"), Map.entry("bonus:armoredcar", "armoredcar.against"), Map.entry("overwalls:armoredcar", "armoredcar.sighted"),
            Map.entry("foe:coverground:airdefense", "airdefense.coverGround"), Map.entry("foe:coverground:decoytrap", "decoytrap.coverGround"), Map.entry("drone:again", "drone 0.pause"),
            Map.entry("lasts:protect", "tactic protect.lasts"), Map.entry("wider:batteringram", ".chargeReach"), Map.entry("rally:seconds", "rallyPause"), Map.entry("rally:seconds:1", "led 1.rallyPause"),
            Map.entry("rally:seconds:2", "led 2.rallyPause"), Map.entry("rally:seconds:3", "led 3.rallyPause"), Map.entry("fardamage:tower", "tower.farDamage"),
            Map.entry("mends:missilesilo", "missilesilo.mends"), Map.entry("first:stables", "stables.guardFirst"), Map.entry("first:garrison", "garrison.guardFirst"), Map.entry("wait:missile", "tactic missile.waits"));
    /** It happens once, when somebody has learned it: see GrowthTest. */
    private static final String JOINS = "joins:";
    /** The content of its own, because the test changes who teaches what. */
    private static final class Probe {
        private final Content content = Content.loadBundled();
        private final VillageRules rules = new VillageRules(content);
        private final RecordBuilder records = new RecordBuilder(content, rules);
        private final Raids raids = new Raids(content, rules);
        private final List<Content.SubjectDef> lessons = new ArrayList<>();
        private final Village town;
        private final Village roads;
        private final TreeMap<String, String> plain;

        Probe() {
            content.growth.kinds.forEach(k -> k.taught = List.of());
            Content.GainDef second = new Content.GainDef(); // training costs something only for whoever rides beside another general
            second.kind = "most:generals";
            second.tenths = 10;
            second.subject = content.growth.subjects.get(0).id;
            content.kind(second.kind).taught = List.of(second);
            Set<String> seen = new TreeSet<>();
            for (Content.SubjectDef s : content.growth.subjects) { // one of each kind of lesson
                if (seen.add(s.school + s.field + s.pays)) {
                    lessons.add(s);
                }
            }
            town = VillageRulesTest.living(LAST);
            town.laws.keySet().stream().filter(l -> l.startsWith("l-help")).toList().forEach(l -> town.laws.put(l, 5)); // no law allows more than its highest level
            town.learned.put(content.growth.subjects.get(0).id, 1);
            town.finds.clear();
            town.finds.add(MuseumTest.crafted(town, "armor", "home", 3, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all"));
            town.finds.add(MuseumTest.crafted(town, "armor", "war", 3, "strength:tower", "strength:tower", "guns:tower", "guard:hp:all", "guard:hp:all"));
            town.finds.forEach(f -> f.wing = content.find(f.kind).hall);
            Village.Find councilor = new Village.Find();
            councilor.id = town.nextId++;
            councilor.house = Council.HOUSE;
            councilor.kind = content.growth.finds.stream().filter(f -> f.house.equals(Council.HOUSE)).findFirst().orElseThrow().id;
            councilor.rank = 5;
            councilor.wing = "home";
            town.finds.add(councilor);
            for (Content.UnitDef u : content.units) {
                if (u.general) {
                    town.generals.put(u.id, new Village.General());
                    town.generals.get(u.id).level = 20;
                    town.generals.get(u.id).trained = true;
                } else if (u.commander) {
                    town.commanders.put(u.id, 20);
                } else if (u.trainable) {
                    town.stock.put(u.id, 2);
                    town.unitLevels.put(u.id, u.levels.size());
                }
            }
            content.tactics.stream().filter(t -> !content.lent(t.id)).forEach(t -> town.stock.put(t.id, 1));
            town.fuelled = true;
            town.leader = "suntzu";
            town.detachments.clear();
            for (String[] who : new String[][] {{"ripley", "soldier", "apc"}, {"eradicator", "archer", "archer"}, {"ripley", "cavalry", "cavalry"}}) {
                Village.Detachment led = new Village.Detachment();
                led.leader = who[0];
                led.troops.put(who[1], 1);
                led.troops.put(who[2], 1);
                town.detachments.add(led);
            }
            content.drones.directives.stream().filter(d -> d.side.equals("attack")).limit(content.drones.carries).forEach(d -> town.directives.add(d.id));
            for (Content.WearerDef w : content.manufactory.wearers) {
                int place = 0;
                for (Content.MunitionDef m : content.manufactory.munitions.reversed()) {
                    if (place < Manufactory.PLACES && m.fits.contains(w.id)) {
                        ManufactoryTest.carry(town, m.id, place == 0 && !w.role.equals("house") ? 10 : 1, w.id, place++); // in level 10 those of a house are loyal already
                    }
                }
            }
            town.nation = "greece";
            content.coalitions.forEach(c -> town.formed.add(c.id));
            for (Content.BuildingDef d : content.buildings) {
                if (!d.category.equals("core") && !d.is("yard") && town.buildings.stream().noneMatch(b -> b.type.equals(d.id))) {
                    Village.Building b = new Village.Building(); // where it stands does not matter here
                    b.id = town.nextId++;
                    b.type = d.id;
                    b.level = d.levels.size();
                    b.since = T0;
                    town.buildings.add(b);
                }
            }
            roads = VillageRulesTest.developed(LAST);
            roads.learned.putAll(town.learned);
            roads.paved = 2;
            roads.tollSince = T0;
            for (int x = 0; x < content.rules.gridSize; x++) {
                for (int y = 0; y < content.rules.gridSize; y++) {
                    if (rules.free(roads, content.building(Land.ROAD), 0, x, y, -1)) {
                        Village.Building b = new Village.Building();
                        b.id = roads.nextId++;
                        b.type = Land.ROAD;
                        b.level = 2;
                        b.x = x;
                        b.y = y;
                        roads.buildings.add(b);
                    }
                }
            }
            int road = rules.land.network(roads).roads.iterator().next();
            for (Content.BuildingDef d : content.buildings) {
                if (!d.beside.isEmpty()) {
                    Village.Building store = roads.buildings.stream().filter(b -> b.type.equals(d.beside)).findFirst().orElseThrow();
                    leftOf(store.x, store.y, d);
                    leftOf(road % content.rules.gridSize, road / content.rules.gridSize, d);
                }
            }
            plain = look();
        }

        /** One more building, right beside whatever begins there. */
        private void leftOf(int x, int y, Content.BuildingDef d) {
            Village.Building b = new Village.Building();
            b.id = roads.nextId++;
            b.type = d.id;
            b.level = 1;
            b.x = x - d.size;
            b.y = y;
            roads.buildings.add(0, b);
        }

        private Village copy(Village v) {
            try {
                return JSON.readValue(JSON.writeValueAsBytes(v), Village.class);
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
        }

        /** What a copy of the town looks like after somebody has done something. */
        private String after(Village v, long now, Action a, java.util.function.Function<Village, Object> what) {
            Village then = copy(v);
            String code = rules.apply(then, a, now);
            return code + " " + what.apply(then);
        }

        /** Everything that can be seen of the town, by name. */
        private TreeMap<String, String> look() {
            TreeMap<String, String> all = new TreeMap<>();
            java.util.function.BiConsumer<String, Object> note = (name, value) -> all.put(name, String.valueOf(value));
            Village v = town;
            for (Content.BuildingDef d : content.buildings) {
                int level = d.levels.size();
                note.accept("build price " + d.id, rules.buildPrice(v, d, level));
                note.accept("build time " + d.id, rules.buildMs(v, d, level));
                note.accept("workers " + d.id, rules.workers(v, d, 1));
                note.accept("allowed " + d.id, rules.allowed(v, d));
                if (!d.at(level).produces.isEmpty()) {
                    note.accept("holds " + d.id, rules.holds(v, d, level));
                    note.accept("rate " + d.id, rules.rate(v, d.at(level)));
                }
            }
            for (Content.UnitDef u : content.units) {
                if (u.trainable) {
                    int level = u.levels.size();
                    note.accept("train price " + u.id, rules.trainPrice(v, u.id));
                    note.accept("train time " + u.id, rules.trainMs(v, u.id));
                    note.accept("study price " + u.id, rules.studyPrice(v, u, level));
                    note.accept("study time " + u.id, rules.studyMs(v, u, level));
                    note.accept("space " + u.id, rules.spaceOf(v, u.id));
                }
            }
            for (Content.TacticDef t : content.tactics) {
                note.accept("train price " + t.id, rules.trainPrice(v, t.id));
                note.accept("train time " + t.id, rules.trainMs(v, t.id));
            }
            for (Content.NamedDef r : content.resources) {
                note.accept("storage " + r.id, rules.storage(v, r.id));
                note.accept("raidable " + r.id, rules.raidable(v, LAST).get(r.id));
                note.accept("vault room " + r.id, rules.depot.vaultRoom(v, r.id));
            }
            for (Content.MaterialDef m : content.manufactory.materials) {
                note.accept("batch of " + m.id, rules.manufactory.batchMs(v, m));
                note.accept("batches of " + m.id, rules.manufactory.full(v, m));
            }
            content.manufactory.components.forEach(c -> note.accept("component price " + c.id, rules.manufactory.partPrice(v, c)));
            note.accept("raided fields", raids.booty(v, LAST, T0 + DAY, new java.util.SplittableRandom(5)).outside);
            for (String f : List.of("barracks", "factory", "airstrip", "waracademy", "mercenarycamp", "stronghold")) {
                note.accept("capacity " + f, rules.capacity(v, f));
            }
            note.accept("citizens", rules.citizens(v));
            note.accept("guest room", rules.guestRoom(v));
            for (String what : List.of("food", "gold", "oil", "rubies")) {
                note.accept("war loot room " + what, rules.warLootRoom(v, what));
                note.accept("may build", content.buildings.stream().filter(d -> !rules.known(v, d)).count());
            }
            Village small = VillageRulesTest.developed(LAST);
            small.learned.putAll(v.learned);
            while (rules.landPrice(small) == null) {
                small.land.remove(small.land.last());
            }
            note.accept("land price", rules.landPrice(small));
            note.accept("land time", rules.landMs(small));
            note.accept("land citizens", rules.land.clearers(v));
            note.accept("nation price", rules.nationPrice(v));
            for (Content.CoalitionDef c : content.coalitions) {
                note.accept("coalition price " + c.id, rules.goods.coalitionPrice(v, c));
                Village high = copy(v);
                high.unitLevels.put(c.id, 5);
                note.accept("coalition price at level 5 " + c.id, rules.goods.coalitionPrice(high, c));
                note.accept("coalition study price " + c.id, rules.coalitionStudyPrice(v, c, 5));
                note.accept("coalition study time " + c.id, rules.coalitionStudyMs(v, c, 5));
            }
            Content.LawDef vote = content.law("l-economic");
            for (Map.Entry<Integer, Integer> e : Map.of(1, 0, 2, 50, 5, 73, 10, 86, 20, 94).entrySet()) { // how often it counts, and a throw of the dice for it
                Village lucky = copy(v);
                lucky.resources.put("gold", Long.MAX_VALUE / 4);
                String code = rules.laws.contribute(lucky, vote, "", e.getValue(), T0);
                note.accept("a contribution that counts " + e.getKey(), code + " " + lucky.lawTimes + " " + lucky.lawPoints);
            }
            Village generous = copy(v);
            rules.laws.contribute(generous, vote, "", 0, T0);
            generous.lawCount = content.laws.shares.size();
            generous.resources.put("crowns", 1_000L);
            note.accept("a contribution of Crowns", rules.laws.contribute(generous, vote, "", 0, T0) + " " + generous.lawPoints);
            note.accept("contribution price", rules.laws.price(v, vote, "gold", T0));
            for (String help : List.of("building", "library", "university")) {
                note.accept("help " + help, rules.laws.helpLevel(v, help));
            }
            note.accept("training a general", rules.growth.trainingPrice(v, "suntzu"));
            note.accept("fuel for the drone", rules.growth.trainingPrice(v, Command.DRONES));
            note.accept("retrain", rules.haste.replacePrice(v, new TreeMap<>(Map.of("soldier", 2))));
            note.accept("next treaty of the Eiffel Tower", rules.wonders.treatyWait(v, content.building("eiffeltower")));
            note.accept("vault interest", rules.depot.interest(v));
            note.accept("goods room", rules.depot.goodsRoom(v));

            // the land
            for (Content.ThingDef t : content.land.things) {
                note.accept("gain " + t.id, rules.land.gain(v, t));
                note.accept("errand time " + t.id, rules.land.errandMs(v, t));
                note.accept("fee " + t.id, rules.land.price(v, t));
                note.accept("luck at " + t.id, rules.land.chance(v, t));
            }
            note.accept("goods from battles", won());
            for (int level = 1; level <= content.depot.wallManuals.size(); level++) {
                note.accept("wall manuals " + level, rules.haste.wallManuals(v, level));
            }
            note.accept("free minutes", rules.haste.freeMs(v, Haste.BUILDING));
            content.land.groups.forEach(g -> note.accept("most " + g.id, rules.land.most(v, g)));
            for (Village.Building b : v.buildings) {
                if (content.thing(b.type) != null) {
                    note.accept("ripe " + b.type, rules.land.ripeAt(v, b));
                } else if (content.building(b.type).group > 0) {
                    note.accept("gift of " + b.type, rules.wonders.wait(v, content.building(b.type)));
                    note.accept("another wonder instead of " + b.type, rules.wonders.replacePrice(v, b));
                }
            }
            Village.Building factory = new Village.Building();
            factory.type = Command.DRONES;
            factory.level = 1;
            factory.since = Wonders.NO_CHEST;
            note.accept("chest of the Drone Factory", rules.wonders.stands(v, factory));
            note.accept("what comes to the land", wild(false));
            note.accept("what is behind trees", wild(true));
            note.accept("toll rate", rules.land.tollRate(roads, rules.land.network(roads), roads.paved));
            for (Village.Building b : roads.buildings) {
                Content.BuildingDef d = content.building(b.type);
                if (!d.beside.isEmpty()) {
                    note.accept("in its place " + d.id + " " + b.id, content.thing(d.id) == null ? rules.rate(roads, d.at(b.level), b) : rules.land.brings(roads, content.thing(d.id), 1, false, b));
                }
            }

            // blessings, expeditions, the day
            for (Content.ItemDef i : content.items) {
                for (Content.TraitDef t : i.gives) {
                    note.accept("blessing " + i.id + " " + t.kind, rules.goods.given(v, i, t.kind));
                }
                note.accept("may ask for " + i.id, rules.depot.known(v, i));
                if (i.works > 0) {
                    note.accept("blessing time " + i.id, rules.goods.lasts(v, i));
                }
            }
            note.accept("expedition citizens", rules.voyages.crew(v));
            for (Content.PortDef p : content.expeditions.ports) {
                note.accept("expedition time " + p.id, rules.voyages.takes(v, p));
                note.accept("expedition loot " + p.id, text(rules.voyages.brings(v, p)));
            }
            for (int seed = 1; seed < 6; seed++) {
                note.accept("general at sea " + seed, atSea(v, seed));
            }
            note.accept("victory chest stars", rules.daily.victoryStars(v));
            note.accept("victory chest hours", rules.daily.victoryHours(v));
            for (int seed = 1; seed < 6; seed++) {
                Village lucky = copy(v);
                lucky.luck = seed;
                lucky.victoryStars = content.daily.victory.stars;
                note.accept("victory chest " + seed, after(lucky, T0, act("victoryChest", "", 0, 0, 0, 1), t -> t.cargo));
            }
            note.accept("league boat", after(v, T0 + 9 * DAY, act("boat", "", 0, 0, 0, 1), t -> t.boatAt));

            // laws, peace, the Museum
            note.accept("law odds", rules.laws.odds(v, rules.best(v, Laws.PARLIAMENT)));
            for (Content.LawDef l : content.laws.laws) {
                for (Content.NamedDef r : content.resources) {
                    note.accept("law price " + l.id + " " + r.id, rules.laws.price(v, l, r.id, T0));
                }
            }
            for (int percent : new int[] {10, 60, 100}) {
                BattleResult went = new BattleResult();
                went.percent = percent;
                went.coreFelled = percent == 10;
                note.accept("peace after " + percent + " percent", raids.peaceMs(v, went) / HOUR);
            }
            Village caught = copy(v);
            Battle battle = new Battle(records.build(caught, RecordBuilder.layoutOf(caught), "", Map.of(), 5));
            battle.structures.forEach(s -> s.sprung = s.stat.kind.equals("trap"));
            raids.defended(caught, battle, T0);
            note.accept("traps that somebody has to set again", caught.buildings.stream().filter(b -> b.sprung).count());
            Village hurt = copy(v);
            raids.wound(hurt, "alexander", 0, raids.restAfterAttack("alexander"), T0);
            note.accept("rest of a general", hurt.generals.get("alexander").restUntil - T0);
            note.accept("brought back after a raid", rules.growth.sum(v, "refund", false));
            note.accept("museum storage", rules.museum.storage(v));
            note.accept("museum craft price", rules.museum.craftPrice(v, 1, T0) + " " + rules.museum.craftPrice(v, content.museum.many, T0));
            note.accept("museum star odds", rules.museum.starOdds(v));
            content.museum.unlocks.forEach(u -> {
                note.accept("museum unlock price " + u.seconds, rules.museum.unlockPrice(v, u));
                note.accept("museum unlock time " + u.seconds, rules.museum.unlockMs(v, u));
            });
            for (Content.TypeDef t : content.museum.types) {
                if (content.growth.finds.stream().noneMatch(f -> t.id.equals(f.type) && f.hall.equals("home"))) {
                    continue;
                }
                Village.Find piece = MuseumTest.crafted(copy(v), t.id, "home", 3, "strength:tower");
                piece.levels.set(0, 5);
                note.accept("museum level price " + t.id, rules.museum.levelPrice(v, piece, 0));
            }
            content.growth.finds.stream().filter(f -> "oil".equals(f.pays)).limit(1).forEach(f -> {
                Village.Find dear = MuseumTest.put(copy(v), f.id, 1, 5);
                note.accept("museum level price in oil", rules.museum.levelPrice(v, dear, 0));
            });
            for (Content.UnitDef u : content.units) {
                if (u.general) {
                    note.accept("price of a level of " + u.id, rules.growth.lessonPrice(v, u.id, 5));
                }
            }
            note.accept("museum sale", rules.museum.price(v, v.finds.get(0)));
            note.accept("museum chest time", rules.museum.chestMs(v));
            content.growth.finds.stream().filter(f -> f.house.equals(Museum.HOUSE)).limit(1).forEach(f -> {
                for (String hall : List.of("home", "war")) {
                    Village.Find best = MuseumTest.precious(copy(v), MuseumTest.any(Museum.LEGENDARY, hall, 0), 5, false);
                    note.accept("museum legendary artifact " + hall, rules.museum.worthIn(v, best, 0, 5));
                }
            });

            // lessons
            for (Content.SubjectDef s : lessons) {
                String name = s.school + " " + s.field + " " + s.pays;
                note.accept("lesson price " + name, rules.growth.lessonPrice(v, s.id, s.most));
                note.accept("lesson time " + name, rules.growth.lessonMs(v, s.id, s.most));
                note.accept("lesson citizens " + name, rules.growth.helpers(v, s.id));
            }
            for (String who : List.of("alexander", "ripley")) {
                note.accept("lesson price " + who, rules.growth.lessonPrice(v, who, rules.growth.most(who)));
                note.accept("lesson time " + who, rules.growth.lessonMs(v, who, rules.growth.most(who)));
            }

            // battles
            note.accept("generals who ride", rules.growth.riders(v).size());
            for (boolean war : new boolean[] {false, true}) {
                String day = war ? "war" : "raid";
                RecordBuilder.Edge out = war ? RecordBuilder.Edge.of(content, 0, 0) : new RecordBuilder.Edge();
                out.allies = war ? records.coalitionTroops(v, "attack", 1) : List.of();
                note(all, day + " attack", records.build(v, layout(), "", Map.of("gold", 1_000L), 5, out));
                RecordBuilder.Edge in = (war ? RecordBuilder.Edge.of(content, 0, 0) : new RecordBuilder.Edge()).with(rules.growth.shieldOf(v, war));
                in.hosts = war ? records.hosts(v, 1, List.of(), Map.of()) : records.homeHosts(v);
                in.shield.roads = 1_000;
                in.shield.add("sends:castle", 10); // so that a Sword Saint is there as well
                Village enemy = copy(v);
                enemy.learned.clear();
                note(all, day + " defence", records.build(enemy, layout(), "greece", Map.of("gold", 1_000L), 5, in));
            }
            return all;
        }

        /** One of everything, at its highest level, and all of it on a road. */
        private List<Content.PlacedDef> layout() {
            List<Content.PlacedDef> all = new ArrayList<>();
            for (Content.BuildingDef d : content.buildings) {
                Content.PlacedDef p = new Content.PlacedDef();
                p.type = d.id;
                p.level = d.levels.size();
                p.linked = true;
                p.x = all.size() % content.rules.gridSize;
                p.y = all.size() / content.rules.gridSize;
                all.add(p);
            }
            return all;
        }

        /** The trade goods that troops bring home from 200 battles against each nation. */
        private Map<String, Long> won() {
            Village v = copy(town);
            v.luck = 1;
            TreeMap<String, Long> found = new TreeMap<>();
            for (String nation : content.depot.national.keySet()) {
                for (int i = 0; i < 200; i++) {
                    content.currencies.stream().filter(c -> c.good).forEach(c -> v.resources.remove(c.id)); // what there is no room for is lost
                    rules.goods.won(v, 1 + i % 5, nation, 0, 0, found);
                }
            }
            return found;
        }

        /** What comes in some days, or what hides behind trees that are cleared. */
        private List<String> wild(boolean clear) {
            Village v = VillageRulesTest.developed(LAST);
            v.learned.putAll(town.learned);
            List<String> came = new ArrayList<>();
            long now = T0;
            rules.settle(v, now);
            for (int i = 0; i < 40; i++) {
                if (clear) {
                    Village.Thing tree = new Village.Thing();
                    tree.id = v.nextId++;
                    tree.kind = "tree";
                    tree.left = 1;
                    tree.errand = new Village.Errand();
                    tree.errand.endsAt = now + 1;
                    v.things.clear();
                    v.comesAt.clear();
                    v.things.add(tree);
                    now += 1;
                } else {
                    now += 6 * HOUR;
                }
                rules.settle(v, now);
                for (Village.Thing t : v.things) {
                    came.add(t.kind);
                }
                v.things.clear();
            }
            return came;
        }

        private String atSea(Village v, int seed) {
            Village then = copy(v);
            then.luck = seed;
            then.stock.clear(); // room for whatever comes
            Village.Building dock = then.buildings.stream().filter(b -> b.type.equals("dock")).findFirst().orElseThrow();
            dock.level = content.building("dock").levels.size();
            rules.settle(then, T0);
            String code = rules.apply(then, act("sail", "napoleon", 0, 0, 0, 1), T0);
            long back = then.voyages.get(0).endsAt;
            code += " " + (back - T0) + " " + (then.generals.get("napoleon").restUntil - T0);
            rules.settle(then, back);
            return code + " " + rules.apply(then, act("unload", "", 0, 0, 0, 1), back) + " " + then.cargo;
        }

        private String text(Object o) {
            try {
                return JSON.writeValueAsString(o);
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
        }

        /** Every value of a battle under the name of whom or what it belongs to. */
        private void note(TreeMap<String, String> all, String battle, BattleRecord r) {
            JsonNode json = JSON.valueToTree(r);
            json.fields().forEachRemaining(e -> {
                if (!e.getValue().isContainerNode()) {
                    all.put(battle + ": " + e.getKey(), e.getValue().toString());
                }
            });
            for (int i = 0; i < r.rallyPauses.length; i++) {
                all.put(battle + ": led " + (i + 1) + ".rallyPause", "" + r.rallyPauses[i]);
            }
            for (int i = 0; i < r.army.size(); i++) {
                BattleRecord.ArmySlot slot = r.army.get(i);
                String name = battle + ": " + (slot.guest ? "ally " : slot.detachment > 0 ? "led " + slot.detachment + " " : "") + r.unitStats.get(slot.stat).type;
                all.put(name + " count", "" + slot.count);
                unit(all, name, r, slot.stat);
            }
            for (BattleRecord.TacticSlot t : r.tactics) {
                String name = battle + ": tactic " + t.type;
                JSON.valueToTree(t).fields().forEachRemaining(e -> {
                    if (!e.getKey().equals("stat")) {
                        all.put(name + "." + e.getKey(), e.getValue().toString());
                    }
                });
                if (t.kind.equals("troops")) {
                    unit(all, name, r, t.stat);
                }
            }
            for (BattleRecord.StructureStat s : r.structures) {
                String name = battle + ": building " + s.type;
                JSON.valueToTree(s).fields().forEachRemaining(e -> {
                    if (!e.getKey().equals("guards")) {
                        all.put(name + "." + e.getKey(), e.getValue().toString());
                    }
                });
                for (BattleRecord.GuardGroup g : s.guards) {
                    String guard = name + " guard " + g.role + r.unitStats.get(g.stat).type;
                    all.put(guard + " count", g.count + " " + g.reach + " " + g.first + " " + g.every);
                    unit(all, guard, r, g.stat);
                }
                s.avengers.forEach(g -> unit(all, name + " avenger " + r.unitStats.get(g.stat).type, r, g.stat));
            }
            for (BattleRecord.DroneStat d : r.drones) {
                JSON.valueToTree(d).fields().forEachRemaining(e -> all.put(battle + ": drone " + d.side + "." + e.getKey(), e.getValue().toString()));
            }
        }

        private void unit(TreeMap<String, String> all, String name, BattleRecord r, int stat) {
            BattleRecord.UnitStat s = r.unitStats.get(stat);
            JSON.valueToTree(s).fields().forEachRemaining(e -> {
                if (!e.getKey().equals("cargo")) {
                    all.put(name + "." + e.getKey(), e.getValue().toString());
                }
            });
            if (s.lets >= 0) {
                unit(all, name + " > " + r.unitStats.get(s.lets).type, r, s.lets);
            }
            if (s.cargo >= 0) {
                unit(all, name + " > " + r.unitStats.get(s.cargo).type, r, s.cargo);
            }
        }

        /** What is different when only this kind works. */
        Map<String, String> changes(Content.KindDef k) {
            Content.GainDef gain = new Content.GainDef();
            gain.kind = k.id;
            gain.tenths = 400;
            gain.subject = content.growth.subjects.get(0).id;
            List<Content.GainDef> before = content.kind(k.id).taught;
            content.kind(k.id).taught = List.of(gain);
            TreeMap<String, String> now = look();
            content.kind(k.id).taught = before;
            if (now.equals(plain)) { // what only a law can give
                Content.LawDef law = content.law("l-economic");
                List<Content.RisingDef> usual = law.gives;
                Content.RisingDef more = new Content.RisingDef();
                more.kind = k.id;
                more.levels = List.of(40);
                law.gives = List.of(more);
                town.laws.put(law.id, 1);
                now = look();
                town.laws.remove(law.id);
                law.gives = usual;
            }
            Map<String, String> changed = new TreeMap<>();
            Set<String> names = new TreeSet<>(plain.keySet());
            names.addAll(now.keySet());
            for (String name : names) {
                if (!Objects.equals(plain.get(name), now.get(name))) {
                    changed.put(name, plain.get(name) + " -> " + now.get(name));
                }
            }
            return changed;
        }
    }

    @Test
    void everyKindChangesWhatItSays() {
        List<Content.KindDef> kinds = VillageRulesTest.CONTENT.growth.kinds;
        Map<String, Map<String, String>> all = new ConcurrentHashMap<>();
        IntStream.range(0, 6).parallel().forEach(lane -> {
            Probe probe = new Probe();
            for (int i = lane; i < kinds.size(); i += 6) {
                all.put(kinds.get(i).id, probe.changes(kinds.get(i)));
            }
        });
        if (Boolean.getBoolean("effects.table")) {
            kinds.forEach(k -> System.out.println("KIND " + k.id + " | " + k.name + " | " + k.of + " | " + all.get(k.id).size() + " | "
                    + all.get(k.id).entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(" ; "))));
        }
        ONLY.forEach((kind, value) -> all.get(kind).keySet().forEach(name -> assertTrue(name.endsWith(value), kind + " changes " + name)));
        Set<String> idle = new TreeSet<>(ON_THE_SERVER);
        idle.add("gunners:castle"); // only with those who come out of the Castle: see AccompaniedTest
        idle.add("damage:recon"); // a munition says so of everybody it fits, but a Recon never shoots
        idle.addAll(List.of("parliament:cannon", "parliament:guards")); // the town has them already: see SystemsTest
        idle.add("connected:toll"); // it counts only from the wonder that has to lie on the road: see LandTest
        for (Content.KindDef k : kinds) {
            if (k.id.startsWith(JOINS)) {
                idle.add(k.id);
            }
            if (k.id.startsWith("war:")) {
                all.get(k.id).keySet().forEach(name -> assertTrue(name.startsWith("war "), k.id + " changes " + name));
            }
        }
        Set<String> still = kinds.stream().filter(k -> all.get(k.id).isEmpty()).map(k -> k.id).collect(Collectors.toCollection(TreeSet::new));
        Set<String> wrong = new TreeSet<>(still);
        wrong.removeAll(idle);
        idle.removeAll(still);
        assertEquals("[] []", wrong + " " + idle, "CHANGE NOTHING, OR DO UNEXPECTEDLY");
    }
}
