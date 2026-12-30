package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.BuildingLevel;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.ThingDef;
import com.astra.content.Content.NationDef;
import com.astra.content.Content.CoalitionDef;
import com.astra.content.Content.UnitDef;
import com.astra.content.Content.UnitLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a player may do in the town, what it costs and when it is done. A pure function of
 * state, action and time. The server's answer counts; the C# twin only predicts it.
 *
 * Every action passes the same gates (stage, room, price, citizens), then price and builder are
 * taken at once. One price function per good. All amounts are whole numbers.
 */
public final class VillageRules {
    /** What only nations give. Percent of the price of a building that comes back when it stands. */
    public static final String BACK = "back:building";
    /** The last minutes of every building are free: so many, if that is more than usual. */
    public static final String FREE = "free:building";
    /** Percent more damage from a battle that was won until one is lost. */
    public static final String VICTORY = "victory";
    /** Percent of what was stolen from a town that comes back to it. */
    public static final String STOLEN = "stolen";
    /** So many seconds less between two rallies, and so many more in which one still works after the troops have arrived. */
    public static final String SOONER = "rally:sooner";
    public static final String STAYS = "rally:stays";
    /** The Town Center shoots like a Tower of its age, with so many percent of the damage. */
    public static final String CANNON = "towncenter:cannon";

    public static final String OK = "OK";
    public static final String BAD_REQUEST = "BAD_REQUEST";
    public static final String ERA_REQUIRED = "ERA_REQUIRED";
    public static final String LIMIT_REACHED = "LIMIT_REACHED";
    public static final String NO_ROOM = "NO_ROOM";
    public static final String NO_CITIZEN = "NO_CITIZEN";
    public static final String NOT_ENOUGH = "NOT_ENOUGH";
    public static final String BUSY = "BUSY";
    public static final String MAX_LEVEL = "MAX_LEVEL";
    public static final String STORAGE_FULL = "STORAGE_FULL";
    public static final String NOTHING_THERE = "NOTHING_THERE";
    public static final String CAPACITY = "CAPACITY";
    public static final String FACILITY_REQUIRED = "FACILITY_REQUIRED";
    public static final String NOT_DONE = "NOT_DONE";
    public static final String ALREADY_DONE = "ALREADY_DONE";
    /** Whoever has not attacked another player yet is in no league. */
    public static final String NO_LEAGUE = "NO_LEAGUE";
    public static final String TREATY_RUNS = "TREATY_RUNS";
    /** Nobody is trained in less than so many percent of the time. */
    private static final int LEAST_TRAINING = 5;
    public static final String BLACKSMITH = "blacksmith";
    public static final String LEVEL_REQUIRED = "LEVEL_REQUIRED";
    public static final String LESSON_REQUIRED = "LESSON_REQUIRED";
    public static final String ONE_OF_GROUP = "ONE_OF_GROUP";
    public static final String ONE_AT_A_TIME = "ONE_AT_A_TIME";
    public static final String TWICE = "TWICE";
    public static final String LAW_REQUIRED = "LAW_REQUIRED";
    public static final String WAR_DAY = "WAR_DAY";
    public static final String GENERAL_AWAY = "GENERAL_AWAY";
    public static final String INCOMPLETE = "INCOMPLETE";

    private static final long HOUR_MS = 3_600_000L;
    private static final int MAX_BATCHES = 12;
    private static final String BARRACKS = "barracks";
    private static final long BOUNDLESS = 1_000_000_000_000L;

    private final Content content;
    public final Growth growth;
    public final Council council;
    public final Museum museum;
    public final Manufactory manufactory;
    public final Laws laws;
    public final Goods goods;
    public final Voyages voyages;
    public final Daily daily;
    public final WarBase warBase;
    public final Command command;
    public final Land land;
    public final Haste haste;
    public final Depot depot;
    public final Emissary emissary;
    public final Achievements achievements;
    public final Agenda agenda;
    public final Advisor advisor;
    public final EventBuildings eventBuildings;
    public final Wonders wonders;

    public VillageRules(Content content) {
        this.content = content;
        this.growth = new Growth(content, this);
        this.council = new Council(content, this);
        this.museum = new Museum(content, this);
        this.manufactory = new Manufactory(content, this);
        this.laws = new Laws(content, this);
        this.goods = new Goods(content, this);
        this.voyages = new Voyages(content, this);
        this.daily = new Daily(content, this);
        this.warBase = new WarBase(content, this);
        this.command = new Command(content, this);
        this.land = new Land(content, this);
        this.haste = new Haste(content, this);
        this.depot = new Depot(content, this);
        this.emissary = new Emissary(content, this);
        this.achievements = new Achievements(content);
        this.agenda = new Agenda(content, this);
        this.advisor = new Advisor(content, this);
        this.eventBuildings = new EventBuildings(content, this);
        this.wonders = new Wonders(content, this);
    }

    // ------------------------------------------------------------------ derived values

    public int era(Village v) {
        for (Village.Building b : v.buildings) {
            if (content.building(b.type).category.equals("core")) {
                return b.level;
            }
        }
        return 1;
    }

    private static boolean stands(Village.Building b) {
        return b.level > 0;
    }

    private BuildingLevel levelOf(Village.Building b) {
        return content.building(b.type).at(b.level);
    }

    /** The highest level of a building of this type, 0 while there is none. */
    public int best(Village v, String type) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (b.type.equals(type)) {
                best = Math.max(best, b.level);
            }
        }
        return best;
    }

    public boolean standing(Village v, String type) {
        return best(v, type) > 0;
    }

    /** The same for a wonder that has all its stages. */
    public boolean complete(Village v, String wonder) {
        return best(v, wonder) > 0 && best(v, wonder) >= content.building(wonder).levels.size();
    }

    /** The bonus of a nation in percent, 0 if it is not the one asked for. The only place that knows who has which. */
    public int bonus(String nation, String kind) {
        NationDef n = content.nation(nation);
        return n != null && n.bonus.equals(kind) ? n.percent : 0;
    }

    static final String OIL = "oil";
    /** No stop of the campaign has so much food or gold. */
    private static final long PACK = 1_000_000;

    /** What the nation of this town gives of one kind beside its lasting bonus. Whoever adds up growth has it in the sum already. */
    public int gift(Village v, String kind) {
        NationDef n = content.nation(v.nation);
        int total = 0;
        if (n != null) {
            for (Content.GiftDef g : n.gifts) {
                total += g.kind.equals(kind) ? giftIn(g, era(v)) : 0;
            }
        }
        return total;
    }

    /** How much it is in that age. */
    public int giftIn(Content.GiftDef g, int era) {
        int more = g.every == 0 ? 0 : Math.max(0, era - content.rules.nationEra) / g.every * g.more;
        return g.amount + (g.most == 0 ? more : Math.min(more, g.most - g.amount));
    }

    /** That many percent of a value, rounded to the nearest whole number. */
    public static long portion(long value, int percent) {
        return (value * percent + 50) / 100;
    }

    /** So many tenths of a percent more. */
    public static long more(long value, int tenths) {
        return (value * (1000 + tenths) + 500) / 1000;
    }

    /** Of the nation and of everything the town has grown into, in one plain sum. */
    public long with(Village v, String kind, long value) {
        return portion(value, 100 + bonus(v.nation, kind) + growth.sum(v, kind, false));
    }

    /** The same where less is better: time, and what raiders find. */
    long faster(Village v, String kind, long value) {
        return portion(value, Math.max(100 - Growth.MOST_OFF, 100 + bonus(v.nation, kind) - growth.sum(v, kind, false)));
    }

    /** What of so much raiders find: something can be learned about all resources, or about this one. */
    long hidden(Village v, String resource, long value) {
        return portion(value, Math.max(100 - Growth.MOST_OFF, 100 + bonus(v.nation, "raided") - growth.sum(v, "raided", false) - growth.sum(v, "raided:" + resource, false)));
    }

    /** The words under which growth speaks of a building: its own, and those of the groups it belongs to. */
    public static List<String> wordsFor(BuildingDef def) {
        List<String> words = new ArrayList<>();
        words.add(def.id);
        if (def.is("wall")) {
            words.add("walls");
        }
        if (def.is("trap")) {
            words.add("trap");
        }
        if (def.group > 0) {
            words.add("wonder");
        }
        if (def.is("defence")) {
            words.add(def.at(1).guard.isEmpty() ? "shooting" : "guards");
        }
        return words;
    }

    /** What the town has grown into for this building: "price:tower" and "price:shooting" together. */
    private int grown(Village v, String verb, BuildingDef def) {
        return growth.total(v, verb, wordsFor(def), false) / 10;
    }

    /** Whatever the change does to the income: what waits in the producers and in the Manufactory, and what travelers have left, stays as much as it was. */
    public void keeping(Village v, long now, Runnable change) {
        land.book(v, now);
        List<Village.Building> producers = new ArrayList<>();
        List<Long> ready = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            long waits = waiting(v, b, now);
            if (waits > 0) {
                producers.add(b);
                ready.add(waits);
            }
        }
        List<Long> made = manufactory.progress(v, now);
        change.run();
        for (int i = 0; i < producers.size(); i++) {
            leave(v, producers.get(i), ready.get(i), now);
        }
        manufactory.resume(v, made, now);
    }

    /** Fragments come at their own pace, whatever helps food, gold and oil along. */
    private long output(Village v, BuildingLevel lv, String kind, long value) {
        int common = content.common(lv.produces) ? bonus(v.nation, "gathering") + growth.sum(v, "gathering", false) : 0;
        return portion(value, 100 + common + growth.sum(v, kind + lv.produces, false));
    }

    public long rate(Village v, BuildingLevel lv) {
        return output(v, lv, "rate:", lv.ratePerHour);
    }

    public long holds(Village v, BuildingDef def, int level) {
        BuildingLevel lv = def.at(level);
        return output(v, lv, "holds:", portion(lv.holds, 100 + growth.sum(v, "holds:" + def.id, false)));
    }

    /** How many buildings of this kind are finished. */
    private static int howMany(Village v, String type) {
        int count = 0;
        for (Village.Building b : v.buildings) {
            count += b.type.equals(type) && b.level > 0 ? 1 : 0;
        }
        return count;
    }

    /** How long it takes without anybody's help. The first of some buildings are quicker than the others. */
    private int seconds(Village v, BuildingDef def, int level) {
        if (level > 1 || def.first.isEmpty()) {
            return def.at(level).seconds;
        }
        int others = 0;
        for (Village.Building b : v.buildings) {
            others += b.type.equals(def.id) && (b.level > 0 || b.job != null) ? 1 : 0;
        }
        return def.first.get(Math.min(others, def.first.size() - 1));
    }

    public long buildMs(Village v, BuildingDef def, int level) {
        long ms = Math.max(0, seconds(v, def, level) - (def.is("trap") ? growth.sum(v, "off:time:trap", false) : 0)) * 1000L;
        int each = growth.sum(v, "perhouse:time", false);
        int off = grown(v, "time:", def) + (each == 0 ? 0 : each * howMany(v, "house"));
        return faster(v, "building", portion(ms, 100 - Math.min(Growth.MOST_OFF, off)));
    }

    /** At the Blacksmith. {@code off}: so many percent less for this one. */
    private long studyTime(Village v, long seconds, int off) {
        return faster(v, "study", portion(seconds * 1000L, 100 - Math.min(Growth.MOST_OFF, growth.sum(v, "blacksmith:time", false) + off)));
    }

    public long studyMs(Village v, UnitDef u, int level) {
        return studyTime(v, u.at(level).researchSeconds, growth.sum(v, "study:time:" + u.id, false));
    }

    public long trainMs(Village v, String item) {
        UnitDef u = content.unit(item);
        long ms = (u != null ? u.trainSecondsAt(v.unitLevel(item)) : content.tactic(item).trainSeconds) * 1000L;
        if (ms == 0) {
            return 0;
        }
        int off = growth.sum(v, "training", false) + (u == null ? 0 : growth.sum(v, "training:" + u.facility, false)) - bonus(v.nation, "training");
        return portion(ms, Math.max(LEAST_TRAINING, 100 - off));
    }

    /** Crowns, supplies and goods need no store. Sapphires have a limit. */
    public long storage(Village v, String resource) {
        if (resource.equals(Growth.SAPPHIRES)) {
            return content.daily.strikes.sapphireMost;
        }
        if (content.currency(resource) != null || resource.equals(Museum.FRAGMENTS)) { // only what waits in the Museum itself has an end
            return BOUNDLESS;
        }
        long total = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b)) {
                total += levelOf(b).stores.getOrDefault(resource, 0L);
            }
        }
        return stocked(v, resource, total);
    }

    /** What stores of this size keep in this town. */
    public long stocked(Village v, String resource, long size) {
        long more = content.common(resource) && !resource.equals(OIL) ? growth.sum(v, "more:stores", false) : 0;
        return portion(size, 100 + bonus(v.nation, "stores") + growth.sum(v, "stores", false) + growth.sum(v, "stores:" + resource, false)) + more;
    }

    /** How many citizens the work on this level takes: one at least. */
    public int workers(Village v, BuildingDef def, int level) {
        int crew = def.at(level).workers > 0 ? def.at(level).workers : def.workers;
        return crew == 0 ? 0 : Math.max(1, crew - growth.sum(v, "citizens:" + def.id, false));
    }

    /** How many of these the town may have in its age, with whatever was learned for it. 0 means that its age has not come. */
    public int allowed(Village v, BuildingDef def) {
        int most = def.maxByEra.get(era(v) - 1);
        return most == 0 ? 0 : most + growth.sum(v, "most:" + def.id, false);
    }

    /** Whether the town has learned how to build this. */
    public boolean known(Village v, BuildingDef def) {
        return def.asks.isEmpty() || growth.sum(v, def.asks, false) > 0;
    }

    public int citizens(Village v) {
        int total = content.rules.baseCitizens + bonus(v.nation, "citizens");
        for (Village.Building b : v.buildings) {
            if (stands(b)) {
                total += levelOf(b).citizens;
            }
        }
        return total;
    }

    public int busyCitizens(Village v) {
        int busy = land.busy(v) + voyages.away(v) + growth.busy(v);
        for (Village.Building b : v.buildings) {
            if (b.job != null) {
                busy += workers(v, content.building(b.type), b.level + 1);
            }
        }
        return busy;
    }

    /** The troops of the Factory live in the Barracks with all others; planes, tactics and hired armies have room of their own. */
    public static String quarters(String facility) {
        return facility.equals("factory") ? BARRACKS : facility;
    }

    /** How much there is room for of what is trained here; 0 as long as nothing is trained here at all. */
    public int capacity(Village v, String facility) {
        boolean army = quarters(facility).equals(BARRACKS);
        boolean open = false;
        int total = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b)) {
                boolean here = levelOf(b).facility.equals(facility);
                open |= here;
                total += army ? levelOf(b).army : here ? levelOf(b).capacity : 0;
            }
        }
        return !open || total == 0 ? 0 : manned(v, facility, total);
    }

    /** How much room halls of this size have in this town. */
    public int manned(Village v, String facility, int size) {
        if (quarters(facility).equals(BARRACKS)) {
            return (int) with(v, "capacity", size + growth.sum(v, "room:barracks", false)) + growth.sum(v, "over:barracks", false);
        }
        return (int) with(v, facility.equals("waracademy") ? facility : "capacity:" + facility, size) + growth.sum(v, "room:" + facility, false);
    }

    /** So much can wait in the queue of these halls. Where the research names no queue of its own, as many as the hall has room for. */
    public int queueRoom(Village v, String facility) {
        int total = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b) && levelOf(b).facility.equals(facility)) {
                total += levelOf(b).queue > 0 ? levelOf(b).queue : levelOf(b).capacity;
            }
        }
        return total;
    }

    /** What waits in the queue of these halls, counted like the room it will need. */
    public int queued(Village v, String facility) {
        int waiting = 0;
        Village.Queue q = v.queues.get(facility);
        if (q != null) {
            for (Village.Batch b : q.batches) {
                waiting += spaceOf(v, b.item) * b.count;
            }
        }
        return waiting;
    }

    /** Highest level of any standing building that runs this facility; 0 if there is none. */
    public int facilityLevel(Village v, String facility) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b) && levelOf(b).facility.equals(facility)) {
                best = Math.max(best, b.level);
            }
        }
        return best;
    }

    /** The level of the building that teaches: the Blacksmith the troops of the Barracks and the coalitions, the Factory and the Airstrip their own. */
    public int researchLevel(Village v, String house) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b) && b.type.equals(house)) {
                best = Math.max(best, b.level);
            }
        }
        return best;
    }

    /** The building whose level opens these troops and says how far they can be upgraded. */
    public String teacherOf(UnitDef u) {
        BuildingDef house = content.building(u.facility);
        return house != null && house.at(house.levels.size()).teaches.containsKey(u.id) ? u.facility : BLACKSMITH;
    }

    /** Whether the town can have these troops: its age has them, and the building that teaches them has come so far. */
    public boolean knows(Village v, UnitDef u) {
        return u.era <= era(v) && u.at(1).researchLevel <= researchLevel(v, teacherOf(u));
    }

    /** What a town has gained by building, by research and by new land. Battles bring none, nor do walls, trees and mines. */
    public int xp(Village v) {
        int total = v.keptXp + growth.xp(v);
        int roads = 0;
        for (Village.Building b : v.buildings) {
            BuildingDef def = content.building(b.type);
            if (def.is(Land.ROAD)) {
                roads += buildingXp(b);
            } else {
                total += Math.max(0, buildingXp(b) - (def.group == 0 ? 0 : v.bestXp.getOrDefault(age(def.group), 0)));
            }
        }
        total += Math.max(0, roads - v.bestXp.getOrDefault(Land.ROAD, 0));
        for (int best : v.bestXp.values()) {
            total += best;
        }
        for (Map.Entry<String, Integer> e : v.unitLevels.entrySet()) {
            for (int n = 2; n <= e.getValue(); n++) {
                total += studyXp(e.getKey(), n);
            }
        }
        for (int n = 0; n < landAdded(v); n++) {
            total += content.rules.landXp.get(n);
        }
        return total;
    }

    private static String age(int group) {
        return "g" + group;
    }

    /** A wonder goes, or another one takes its place: nobody loses a player level by it, and nobody wins one by building the next. The best one of its age counts, once. */
    void keepXp(Village v, Village.Building wonder) {
        String age = age(content.building(wonder.type).group);
        v.bestXp.put(age, Math.max(buildingXp(wonder), v.bestXp.getOrDefault(age, 0)));
    }

    /** The same for the roads, all of them together: whoever takes one away and lays it anew has won nothing. */
    private void keepRoads(Village v) {
        int all = 0;
        for (Village.Building b : v.buildings) {
            all += content.building(b.type).is(Land.ROAD) ? buildingXp(b) : 0;
        }
        v.bestXp.put(Land.ROAD, Math.max(all, v.bestXp.getOrDefault(Land.ROAD, 0)));
    }

    /** What all levels of this one have brought together. */
    private int buildingXp(Village.Building b) {
        int total = 0;
        BuildingDef def = content.building(b.type);
        for (int n = 1; n <= b.level; n++) {
            total += def.at(n).xp;
        }
        return total;
    }

    /** For troops and for a coalition. */
    public int studyXp(String what, int level) {
        UnitDef u = content.unit(what);
        CoalitionDef c = content.coalition(what);
        if (c != null) {
            return level > c.levels.size() ? 0 : c.levels.get(level - 1).xp;
        }
        return u == null || level > u.levels.size() ? 0 : u.at(level).xp;
    }

    /** All the XP it takes to reach that player level. Every step takes more than the one before. */
    public int xpFor(int level) {
        int steps = level - 1;
        return steps * content.rules.levelXp + steps * (steps - 1) / 2 * content.rules.levelXpMore;
    }

    public int playerLevel(Village v) {
        int all = xp(v);
        int level = 1;
        while (xpFor(level + 1) <= all) {
            level++;
        }
        return level;
    }

    /** Room for troops sent by allies, without what the alliance adds. */
    public int guestRoom(Village v) {
        int total = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b)) {
                total += levelOf(b).guests;
            }
        }
        return total == 0 ? 0 : total + growth.sum(v, "guests", false);
    }

    public int guestsHere(Village v) {
        int used = 0;
        for (Village.Guest g : v.guests) {
            used += content.unit(g.unit).spaceAt(g.level) * g.count;
        }
        return used;
    }

    /** How much of this the Command Post can keep. */
    public long warLootRoom(Village v, String what) {
        long total = 0;
        for (Village.Building b : v.buildings) {
            if (stands(b)) {
                total += what.equals(OIL) ? levelOf(b).warOil : what.equals(Goods.RUBIES) ? levelOf(b).warRubies : levelOf(b).warLoot;
            }
        }
        int perk = what.equals(Goods.RUBIES) ? content.alliances.perk(v.allianceLevel, "rubies") : 0; // who may win more has room for more
        return portion(total, 100 + growth.sum(v, "warRoom", false) + growth.sum(v, "warRoom:" + what, false) + perk);
    }

    // ------------------------------------------------------------------ land

    public int plotsAcross() {
        return (content.rules.gridSize - 2 * content.rules.margin) / content.rules.plotSize;
    }

    /** The plot this tile belongs to, -1 outside the ground. */
    public int plotAt(int x, int y) {
        int px = Math.floorDiv(x - content.rules.margin, content.rules.plotSize);
        int py = Math.floorDiv(y - content.rules.margin, content.rules.plotSize);
        int across = plotsAcross();
        return px < 0 || py < 0 || px >= across || py >= across ? -1 : py * across + px;
    }

    /** Plots a player has added to those every town starts with. */
    public int landAdded(Village v) {
        return v.land.size() - content.rules.startLand.size();
    }

    /** What the next plot costs, null when there is none left in this era. */
    public Map<String, Long> landPrice(Village v) {
        int next = landAdded(v) + v.clearings.size(); // what is being cleared counts already
        return next >= content.rules.landByEra.get(era(v) - 1) ? null : cheaper(content.rules.landCost.get(next), growth.sum(v, "cost:land", false));
    }

    public long landMs(Village v) {
        long ms = content.rules.landSeconds.get(landAdded(v) + v.clearings.size()) * 1000L;
        return faster(v, "building", portion(ms, 100 - Math.min(Growth.MOST_OFF, growth.sum(v, "time:land", false))));
    }

    /** Free land that touches what is owned already. */
    public boolean canClear(Village v, int plot) {
        int across = plotsAcross();
        if (plot < 0 || plot >= across * across || v.land.contains(plot) || content.rules.closedLand.contains(plot)) {
            return false;
        }
        int px = plot % across;
        return px > 0 && v.land.contains(plot - 1) || px < across - 1 && v.land.contains(plot + 1)
                || v.land.contains(plot - across) || v.land.contains(plot + across);
    }

    private String clear(Village v, Action a, long now) {
        if (!canClear(v, a.x)) {
            return BAD_REQUEST;
        }
        if (clearingAt(v, a.x) != null) {
            return BUSY;
        }
        Map<String, Long> price = landPrice(v);
        if (price == null) {
            return landAdded(v) + v.clearings.size() >= content.rules.landCost.size() ? LIMIT_REACHED : ERA_REQUIRED;
        }
        if (busyCitizens(v) + land.clearers(v) > citizens(v)) {
            return NO_CITIZEN;
        }
        String gate = pay(v, price, 1);
        if (!gate.equals(OK)) {
            return gate;
        }
        Village.Clearing c = new Village.Clearing();
        c.plot = a.x;
        c.startedAt = now;
        c.endsAt = now + landMs(v);
        c.paid.putAll(price);
        v.clearings.add(c);
        return OK;
    }

    /** The piece of land on that plot, if it is being cleared. */
    public Village.Clearing clearingAt(Village v, int plot) {
        for (Village.Clearing c : v.clearings) {
            if (c.plot == plot) {
                return c;
            }
        }
        return null;
    }

    private String cancelLand(Village v, Action a, long now) {
        Village.Clearing c = clearingAt(v, a.x);
        if (c == null) {
            return NOTHING_THERE;
        }
        regret(v, c.paid, c.startedAt, now);
        v.clearings.remove(c);
        return OK;
    }

    /** Brings home what was won in a world war, as far as there is room. */
    private String fetch(Village v) {
        long before = 0;
        long taken = 0;
        for (String r : new ArrayList<>(v.warLoot.keySet())) {
            long there = v.warLoot.getOrDefault(r, 0L);
            before += there;
            long got = grant(v, r, there);
            taken += got;
            v.count("got:" + r, content.common(r) ? got : 0);
            if (there == got) {
                v.warLoot.remove(r);
            } else {
                v.warLoot.put(r, there - got);
            }
        }
        return before == 0 ? NOTHING_THERE : taken == 0 ? STORAGE_FULL : OK;
    }

    /** Room taken by what is ready and what is still in the queue. */
    public int usedCapacity(Village v, String facility) {
        int used = 0;
        for (Map.Entry<String, Integer> e : v.stock.entrySet()) {
            if (quarters(facilityOf(e.getKey())).equals(quarters(facility))) {
                used += spaceOf(v, e.getKey()) * e.getValue();
            }
        }
        for (String hall : v.queues.keySet()) {
            used += quarters(hall).equals(quarters(facility)) ? queued(v, hall) : 0;
        }
        for (Village.Thing t : v.things) { // armies that somebody has gone to hire
            ThingDef d = t.errand == null ? null : content.thing(t.kind);
            used += d != null && d.armies > 0 && quarters(facilityOf(d.army)).equals(quarters(facility)) ? land.armyRoom(d) : 0;
        }
        return used;
    }

    String facilityOf(String item) {
        UnitDef u = content.unit(item);
        return u != null ? u.facility : content.tactic(item).facility;
    }

    /** Room that one of these takes in this town's army. */
    public int spaceOf(Village v, String item) {
        UnitDef u = content.unit(item);
        return u != null ? Math.max(1, u.spaceAt(v.unitLevel(item)) - growth.sum(v, "space:" + item, false)) : content.tactic(item).space;
    }

    /** What waits in a producer, worked out from its start time. */
    public long waiting(Village v, Village.Building b, long now) {
        if (!stands(b) || b.job != null || levelOf(b).produces.isEmpty()) {
            return 0;
        }
        BuildingLevel lv = levelOf(b);
        return Math.min(holds(v, content.building(b.type), b.level), Math.max(0, now - b.since) * rate(v, lv) / HOUR_MS);
    }

    /** Sets a producer's start time so that this much waits in it now. */
    void leave(Village v, Village.Building b, long amount, long now) {
        long rate = rate(v, levelOf(b));
        b.since = amount == 0 ? now : now - (amount * HOUR_MS + rate - 1) / rate;
    }

    // ------------------------------------------------------------------ prices: one function per good

    /** The same price for less, if something the town has makes this kind of thing cheaper. */
    Map<String, Long> cheaper(Map<String, Long> price, int percent) {
        if (percent == 0) {
            return price;
        }
        Map<String, Long> less = new TreeMap<>();
        for (Map.Entry<String, Long> e : price.entrySet()) {
            less.put(e.getKey(), portion(e.getValue(), 100 - Math.min(Growth.MOST_OFF, percent)));
        }
        return less;
    }

    /** So much less food or gold, or oil, before anything in percent: "off:army" and "off:army:oil". */
    Map<String, Long> less(Village v, Map<String, Long> price, String what) {
        Map<String, Long> left = new TreeMap<>();
        for (Map.Entry<String, Long> e : price.entrySet()) {
            int off = content.common(e.getKey()) ? growth.sum(v, "off:" + what + (e.getKey().equals(OIL) ? ":oil" : ""), false) : 0;
            left.put(e.getKey(), Math.max(0, e.getValue() - off));
        }
        return left;
    }

    public Map<String, Long> buildPrice(Village v, BuildingDef def, int level) {
        return cheaperBuilding(v, def, def.at(level).cost);
    }

    /** What this town pays for a building with such a price: what is taken off as a whole goes first, then the percentages. */
    Map<String, Long> cheaperBuilding(Village v, BuildingDef def, Map<String, Long> whole) {
        Map<String, Long> listed = def.is("wall") || def.is(Land.YARD) || def.group > 0 ? whole : less(v, whole, def.category);
        int off = growth.sum(v, "cost:building", false);
        off += grown(v, "price:", def);
        Map<String, Long> less = new TreeMap<>();
        for (Map.Entry<String, Long> e : listed.entrySet()) {
            less.put(e.getKey(), portion(e.getValue(), 100 - Math.min(Growth.MOST_OFF, off + growth.sum(v, "building:" + e.getKey(), false))));
        }
        return less;
    }

    /** What the next level of a unit costs at the Blacksmith. */
    public Map<String, Long> studyPrice(Village v, UnitDef u, int level) {
        return cheaper(less(v, u.at(level).researchCost, u.facility), growth.sum(v, "blacksmith:cost", false) + growth.sum(v, "study:" + u.facility, false) + growth.sum(v, "study:" + u.id, false));
    }

    /** The Blacksmith also makes coalitions stronger. */
    public Map<String, Long> coalitionStudyPrice(Village v, CoalitionDef c, int level) {
        return cheaper(less(v, c.levels.get(level - 1).cost, Goods.EMBASSY), growth.sum(v, "blacksmith:cost", false));
    }

    public long coalitionStudyMs(Village v, CoalitionDef c, int level) {
        return studyTime(v, c.levels.get(level - 1).seconds, 0);
    }

    /** Nothing for the first choice, null while a chosen nation cannot be changed yet. */
    public Map<String, Long> nationPrice(Village v) {
        if (v.nation.isEmpty()) {
            return new TreeMap<>();
        }
        if (era(v) < content.rules.nationChangeEra) {
            return null;
        }
        List<TreeMap<String, Long>> prices = content.rules.nationChangeCost;
        return cheaper(prices.get((int) Math.min(v.stats.getOrDefault("nationChanges", 0L), prices.size() - 1)), growth.sum(v, "cost:nation", false));
    }

    /** Null when the item is unknown or not yet available. */
    public Map<String, Long> trainPrice(Village v, String item) {
        UnitDef u = content.unit(item);
        if (u != null) {
            return cheaper(u.at(v.unitLevel(item)).cost, growth.sum(v, "cost:training", false) + growth.sum(v, "cost:training:" + u.facility, false));
        }
        TacticDef i = content.tactic(item);
        int level = i == null || i.costs.isEmpty() || facilityLevel(v, i.facility) == 0 ? 0 : command.tacticLevel(v, i);
        return level == 0 ? null : cheaper(i.costs.get(Math.min(level, i.costs.size()) - 1), i.facility.equals("waracademy") ? growth.sum(v, "cost:tactics", false) : 0);
    }

    // ------------------------------------------------------------------ the campaign

    /** Whether a stop can be attacked: one of those before it is won, or it has been won itself. */
    public boolean missionOpen(Village v, Content.MissionDef m) {
        if (m.requires.isEmpty() || v.missionStars.getOrDefault(m.id, 0) > 0) {
            return true;
        }
        for (String before : m.requires) {
            if (v.missionStars.getOrDefault(before, 0) > 0) {
                return true;
            }
        }
        return false;
    }

    /** What is still there to be taken. */
    public TreeMap<String, Long> missionLeft(Village v, Content.MissionDef m) {
        long taken = v.missionLoot.getOrDefault(m.id, 0L);
        TreeMap<String, Long> left = new TreeMap<>();
        left.put("food", Math.max(0, m.loot.getOrDefault("food", 0L) - taken / PACK));
        left.put("gold", Math.max(0, m.loot.getOrDefault("gold", 0L) - taken % PACK));
        return left;
    }

    /** Books a won or lost attack on a stop. Returns what the whole map brings, if this was the last stop that was missing. */
    public Map<String, Long> missionDone(Village v, Content.MissionDef m, int stars, Map<String, Long> loot) {
        long taken = loot.getOrDefault("food", 0L) * PACK + loot.getOrDefault("gold", 0L);
        if (taken > 0) {
            v.missionLoot.merge(m.id, taken, Long::sum);
        }
        int before = v.missionStars.getOrDefault(m.id, 0);
        if (stars > before || !v.missionStars.containsKey(m.id)) { // also without a star: a quest asks who has been there
            v.missionStars.put(m.id, stars);
        }
        if (before > 0 || stars == 0) {
            return new TreeMap<>();
        }
        for (Content.MissionDef other : content.missions) {
            if (other.campaign.equals(m.campaign) && v.missionStars.getOrDefault(other.id, 0) == 0) {
                return new TreeMap<>();
            }
        }
        return m.mapReward;
    }

    // ------------------------------------------------------------------ time

    /** Brings everything that has finished by {@code now} into effect, in the order in which it finished. */
    public void settle(Village v, long now) {
        land.wake(v, now);
        while (true) { // whatever can change the income comes first, one moment after the other
            long next = Long.MAX_VALUE;
            for (Village.Building b : v.buildings) {
                next = b.job == null ? next : Math.min(next, b.job.endsAt);
            }
            for (Village.Lesson l : v.lessons.values()) {
                next = Math.min(next, l.endsAt);
            }
            for (Village.Boost b : v.boosts) {
                next = b.uses > 0 ? next : Math.min(next, b.until);
            }
            for (Village.Clearing c : v.clearings) {
                next = Math.min(next, c.endsAt);
            }
            next = Math.min(next, Math.min(daily.ends(v), Math.min(land.next(v), Math.min(emissary.next(v), eventBuildings.next(v)))));
            if (next > now) {
                break;
            }
            finish(v, next);
        }
        for (Village.Queue q : v.queues.values()) {
            while (!q.batches.isEmpty()) {
                Village.Batch b = q.batches.get(0);
                long done = Math.min(b.count, Math.max(0, now - q.since) / b.eachMs);
                if (done == 0) {
                    break;
                }
                v.stock.merge(b.item, (int) done, Integer::sum);
                trained(v, b.item, done);
                q.since += done * b.eachMs;
                b.count -= (int) done;
                if (b.count > 0) {
                    break;
                }
                q.batches.remove(0);
            }
        }
        growth.rest(v, now);
        manufactory.settle(v, now);
        voyages.settle(v, now);
        daily.settle(v, now);
        if (v.warDay > 0 && v.warDay <= now) { // a coalition lasts for one war
            v.warDay = 0;
            v.formed.clear();
        }
    }

    /** Of all land that is ready by now what was ready first, null for none. */
    private static Village.Clearing firstCleared(Village v, long now) {
        Village.Clearing first = null;
        for (Village.Clearing c : v.clearings) {
            first = c.endsAt <= now && (first == null || c.endsAt < first.endsAt) ? c : first;
        }
        return first;
    }

    private void trained(Village v, String item, long n) {
        UnitDef u = content.unit(item);
        if (u != null) {
            v.count("trained", n);
            v.count("planes", u.facility.equals("airstrip") ? n : 0);
        } else {
            v.count("mercenaries", content.tactic(item).facility.equals(Land.CAMP) ? n * content.tactic(item).amounts.get(0) : 0);
        }
    }

    /** Everything that ends at this very moment, or should have ended before. */
    private void finish(Village v, long at) {
        for (Village.Building b : v.buildings) {
            if (b.job != null && b.job.endsAt <= at) {
                finishJob(v, b);
            }
        }
        growth.finish(v, at);
        for (int i = v.boosts.size() - 1; i >= 0; i--) {
            Village.Boost over = v.boosts.get(i);
            if (over.uses == 0 && over.until <= at) {
                keeping(v, at, () -> v.boosts.remove(over));
            }
        }
        land.finish(v, at);
        emissary.settle(v, at);
        eventBuildings.finish(v, at);
        daily.settle(v, at);
        // at its own moment as well: what comes to light is drawn and numbered in turn with the animals that come, so it must not matter how often somebody looks
        Village.Clearing ready = firstCleared(v, at);
        while (ready != null) {
            v.clearings.remove(ready);
            v.land.add(ready.plot);
            v.count("land", 1);
            land.uncover(v, ready.plot, ready.endsAt);
            land.wake(v, at);
            ready = firstCleared(v, at);
        }
    }

    /** The chest of the Drone Factory is ready as soon as that stands, and no work on it makes anybody wait longer. */
    private boolean weekly(Village.Building b) {
        return content.building(b.type).daily.containsKey(Wonders.DIRECTIVE);
    }

    private void finishJob(Village v, Village.Building b) {
        long at = b.job.endsAt;
        int before = era(v);
        if (b.type.equals(Voyages.DOCK)) {
            voyages.settle(v, at); // what ran out before the new level came is drawn for the old one, whether or not somebody looked
        }
        if (content.building(b.type).group > 0 || b.type.equals(Laws.PARLIAMENT) || b.type.equals(Growth.MANUFACTORY)) { // these change what the whole town earns, or how much waits
            keeping(v, at, () -> b.level++);
        } else {
            b.level++;
        }
        giveBack(v, b.job.paid);
        b.since = !weekly(b) ? at : b.level == 1 ? 0 : b.since;
        b.job = null;
        b.sprung = false;
        if (b.level == 1) {
            b.level = b.type.equals(Land.ROAD) ? v.paved : 1; // a new piece is as good as all the others
            if (b.type.equals(Haste.ARCHIVE)) {
                for (Map.Entry<String, Integer> e : content.depot.archiveGift.entrySet()) {
                    v.bag.merge(e.getKey(), e.getValue(), Integer::sum);
                }
            }
            v.count("built:" + b.type, 1);
            if (content.building(b.type).group > 0) {
                v.count("wonders", 1);
            }
        }
        Content.RaidDef raid = content.rules.raid;
        if (before < raid.era && era(v) >= raid.era) { // from now on somebody could attack: not at once
            v.truceMs += raid.newcomerHours * HOUR_MS;
        }
        String key = "level:" + b.type;
        v.stats.put(key, Math.max(b.level, v.stats.getOrDefault(key, 0L)));
        emissary.greet(v, before, at);
    }

    /** Some nations get back a part of what a building has cost when it stands. */
    private void giveBack(Village v, Map<String, Long> paid) {
        int back = bonus(v.nation, BACK);
        for (Content.NamedDef r : content.resources) {
            long part = paid.getOrDefault(r.id, 0L) * back / 100;
            if (part > 0) {
                v.resources.put(r.id, v.amount(r.id) + part);
            }
        }
    }

    // ------------------------------------------------------------------ actions

    /** Settles, then applies the action. Anything but OK leaves the settled state untouched. */
    public String apply(Village v, Action a, long now) {
        settle(v, now);
        v.lacking = null;
        String code = act(v, a, now);
        TreeMap<String, Long> lacks = v.lacking;
        if (a.crowns && code.equals(NOT_ENOUGH) && haste.topUp(v, lacks)) {
            code = act(v, a, now);
            if (!code.equals(OK)) {
                haste.giveBack(v, lacks);
            }
        }
        v.lacking = null;
        if (code.equals(OK)) {
            daily.settle(v, now);
            land.wake(v, now); // it may have made room for something new
        }
        return code;
    }

    /** What an action lacked that has just been refused for it: it is tried once more, and changes nothing. */
    public TreeMap<String, Long> lacks(Village v, Action a, long now) {
        String code = act(v, a, now);
        TreeMap<String, Long> lacks = v.lacking;
        v.lacking = null;
        return code.equals(NOT_ENOUGH) ? lacks : null;
    }

    private String act(Village v, Action a, long now) {
        if (a.type == null || a.target == null) {
            return BAD_REQUEST;
        }
        switch (a.type) {
            case "place":
                return place(v, a, now);
            case "move":
                return move(v, a, now);
            case "upgrade":
                return upgrade(v, a, now);
            case "cancel":
                return cancel(v, a, now);
            case "rearm":
                return rearm(v, a);
            case "collect":
                return collect(v, v.at(a.building), now);
            case "train":
                return train(v, a, now);
            case "untrain":
                return untrain(v, a, now);
            case "study":
                return study(v, a, now);
            case "cancelStudy":
                return cancelStudy(v, now);
            case "claimStudy":
                return claimStudy(v, now);
            case "claim":
                return agenda.claim(v, a);
            case "claimSides":
                return agenda.claimSides(v, a);
            case "nation":
                return nation(v, a, now);
            case "replace":
                return wonders.replace(v, a, now);
            case "gift":
                return gift(v, a, now);
            case "land":
                return clear(v, a, now);
            case "cancelLand":
                return cancelLand(v, a, now);
            case "fetch":
                return fetch(v);
            case "learn":
                return growth.learn(v, a, now);
            case "cancelLesson":
                return growth.cancelLesson(v, a, now);
            case "lead":
                return growth.lead(v, a);
            case "craft":
                return museum.craft(v, a);
            case "display":
                return museum.display(v, a, now);
            case "pick":
                return museum.pick(v, a, now);
            case "arrange":
                return museum.arrange(v, a, now);
            case "unlock":
                return museum.unlock(v, a, now);
            case "levelUp":
                return museum.levelUp(v, a, now);
            case "reroll":
                return museum.reroll(v, a, now);
            case "sell":
                return museum.sell(v, a);
            case "extend":
                return museum.extend(v);
            case "museumChest":
                return museum.chest(v, a, now);
            case "invite":
                return council.invite(v, a, now);
            case "fuse":
                return council.fuse(v, a, now);
            case "fuseGift":
                return council.fuseGift(v, a, now);
            case "exchange":
                return council.exchange(v, a, now);
            case "welcome":
                return council.welcome(v);
            case "milestone":
                return council.milestone(v, now);
            case "seat":
                return council.seat(v, a, now);
            case "dismiss":
                return council.dismiss(v, a);
            case "produce":
                return manufactory.produce(v, a, now);
            case "materials":
                return manufactory.claim(v, a, now);
            case "buyMaterial":
                return manufactory.buy(v, a);
            case "assemble":
                return manufactory.assemble(v, a, now);
            case "cancelAssembly":
                return manufactory.cancel(v, a);
            case "track":
                return manufactory.track(v, a);
            case "forge":
                return manufactory.forge(v, a);
            case "salvage":
                return manufactory.melt(v, a);
            case "wear":
                return manufactory.wear(v, a);
            case "raze":
                return raze(v, a, now);
            case "sail":
                return voyages.sail(v, a, now);
            case "unload":
                return voyages.unload(v, a, now);
            case "nextOffer":
                return voyages.nextOffer(v, a, now);
            case "achieve":
                return achievements.claim(v, a);
            case "goalChest":
                return daily.chest(v);
            case "moreStrikes":
                return daily.moreStrikes(v, now);
            case "strikeChest":
                return daily.strikeChest(v);
            case "victoryChest":
                return daily.victoryChest(v, now);
            case "guests":
                return guests(v, a);
            case "boat":
                return daily.boat(v, a, now);
            case "use":
                return goods.use(v, a, now);
            case "trade":
                return goods.trade(v, a, now);
            case "form":
                return goods.form(v, a, now);
            case "plan":
                return warBase.plan(v, a);
            case "copyPlan":
                return warBase.copyPlan(v, a);
            case "clearPlan":
                return warBase.clearPlan(v, a);
            case "usePlan":
                return warBase.usePlan(v, a, now);
            case "detach":
                return command.detach(v, a);
            case "appoint":
                return command.appoint(v, a);
            case "loadout":
                return command.loadout(v, a);
            case "direct":
                return command.direct(v, a);
            case "work":
                return land.work(v, a, now);
            case "toll":
                return land.collect(v, now);
            case "bless":
                return depot.bless(v, a, now);
            case "buyGoods":
                return depot.buy(v, a);
            case "ship":
                return depot.ship(v, a);
            case "deposit":
                return depot.deposit(v, a, now);
            case "withdraw":
                return depot.withdraw(v, now);
            case "finish":
                return haste.finish(v, a, now);
            case "speed":
                return haste.speed(v, a, now);
            case "desk":
                return haste.desk(v, a);
            case "treaty":
                return haste.treaty(v, a, now);
            case "retrain":
                return haste.retrain(v, now);
            default:
                return BAD_REQUEST;
        }
    }

    private String place(Village v, Action a, long now) {
        BuildingDef def = content.building(a.target);
        if (def == null || def.category.equals("core")) {
            return BAD_REQUEST;
        }
        if (def.category.equals(EventBuildings.EVENT)) {
            return eventBuildings.place(v, def, a, now);
        }
        int era = era(v);
        int limit = allowed(v, def);
        if (limit == 0 || def.at(1).era > era) {
            return ERA_REQUIRED;
        }
        int owned = 0;
        for (Village.Building other : v.buildings) {
            if (other.type.equals(def.id)) {
                owned++;
            }
        }
        if (owned >= limit) {
            return LIMIT_REACHED;
        }
        if (def.group > 0 && growth.wonder(v, def.group) != null) {
            return ONE_OF_GROUP;
        }
        if (!def.needs.isEmpty() && growth.houseEra(v, def.needs) == 0) {
            return FACILITY_REQUIRED;
        }
        if (!known(v, def)) {
            return LESSON_REQUIRED;
        }
        if (!free(v, def, a.turn, a.x, a.y, -1)) {
            return NO_ROOM;
        }
        Map<String, Long> price = land.placePrice(v, def);
        String gate = payForJob(v, def, 1, price);
        if (!gate.equals(OK)) {
            return gate;
        }
        land.book(v, now);
        startJob(v, erect(v, def, a, now), def, 1, price, now);
        land.makeRoom(v);
        emissary.notice(v, now);
        return OK;
    }

    /** Something new where the action says, without a level. */
    Village.Building erect(Village v, BuildingDef def, Action a, long now) {
        Village.Building b = new Village.Building();
        b.id = v.nextId++;
        b.type = def.id;
        b.x = a.x;
        b.y = a.y;
        b.turn = a.turn;
        b.since = now;
        v.buildings.add(b);
        return b;
    }

    private String payForJob(Village v, BuildingDef def, int level, Map<String, Long> price) {
        if (seconds(v, def, level) > 0 && busyCitizens(v) + workers(v, def, level) > citizens(v)) {
            return NO_CITIZEN;
        }
        return pay(v, price, 1);
    }

    private void startJob(Village v, Village.Building b, BuildingDef def, int level, Map<String, Long> price, long now) {
        long ms = buildMs(v, def, level);
        b.job = new Village.Job();
        b.job.startedAt = now;
        b.job.endsAt = now + ms;
        b.job.paid.putAll(price);
        if (b.job.endsAt <= now) {
            finishJob(v, b);
        }
    }

    /** Whether the town owns all the ground under a building of this size. */
    public boolean ground(Village v, int size, int x, int y) {
        int margin = content.rules.margin;
        int edge = content.rules.gridSize - margin;
        if (x < margin || y < margin || x > edge - size || y > edge - size) {
            return false;
        }
        int plot = content.rules.plotSize; // buildings are never larger than a plot, so the corners tell everything
        return size <= plot && v.land.contains(plotAt(x, y)) && v.land.contains(plotAt(x + size - 1, y))
                && v.land.contains(plotAt(x, y + size - 1)) && v.land.contains(plotAt(x + size - 1, y + size - 1));
    }

    /** Whether two buildings would stand on the same tile. Where one of them has a court, the other can stand in it. */
    static boolean meet(BuildingDef a, int turnA, int ax, int ay, BuildingDef b, int turnB, int bx, int by) {
        for (int y = Math.max(ay, by); y < Math.min(ay + a.size, by + b.size); y++) {
            for (int x = Math.max(ax, bx); x < Math.min(ax + a.size, bx + b.size); x++) {
                if (a.covers(turnA, x - ax, y - ay) && b.covers(turnB, x - bx, y - by)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean turnable(BuildingDef def, int turn) {
        return turn == 0 || def.turns && turn > 0 && turn < 4;
    }

    /** Whether this can stand there. What only lies on the land makes room by itself. */
    public boolean free(Village v, BuildingDef def, int turn, int x, int y, int except) {
        if (!turnable(def, turn) || !ground(v, def.size, x, y)) {
            return false;
        }
        for (Village.Building b : v.buildings) {
            if (b.id != except && meet(def, turn, x, y, content.building(b.type), b.turn, b.x, b.y)) {
                return false;
            }
        }
        return true;
    }

    /** To another place, or only turned where it is. */
    private String move(Village v, Action a, long now) {
        Village.Building b = v.at(a.building);
        if (b == null) {
            return BAD_REQUEST;
        }
        if (!free(v, content.building(b.type), a.turn, a.x, a.y, b.id)) {
            return NO_ROOM;
        }
        land.book(v, now);
        b.x = a.x;
        b.y = a.y;
        b.turn = a.turn;
        land.makeRoom(v);
        return OK;
    }

    /** A wonder can be taken down, to make place for another one of its age; and roads, trees, mines and what an event gave. */
    private String raze(Village v, Action a, long now) {
        Village.Building b = v.at(a.building);
        BuildingDef def = b == null ? null : content.building(b.type);
        if (def == null || def.group == 0 && !def.is(Land.YARD)) {
            return BAD_REQUEST;
        }
        if (b.job != null || b.errand != null) {
            return BUSY;
        }
        land.book(v, now);
        if (def.group > 0) {
            keepXp(v, b);
        } else if (def.is(Land.ROAD)) {
            keepRoads(v);
        }
        keeping(v, now, () -> {
            v.buildings.remove(b);
            museum.tidy(v);
        });
        warBase.forget(v, b.id);
        return OK;
    }

    private String upgrade(Village v, Action a, long now) {
        Village.Building b = v.at(a.building);
        if (b == null) {
            return BAD_REQUEST;
        }
        BuildingDef def = content.building(b.type);
        if (def.is(Land.ROAD)) {
            return land.pave(v, now);
        }
        if (b.job != null || def.id.equals(Voyages.DOCK) && voyages.busy(v) || def.id.equals(Growth.LIBRARY) && laws.lesson(v, Growth.LIBRARY) != null) {
            return BUSY;
        }
        if (def.id.equals(Growth.CASTLE) && voyages.anybody(v)) {
            return GENERAL_AWAY;
        }
        if (b.level >= def.levels.size()) {
            return MAX_LEVEL;
        }
        if (def.at(b.level + 1).era > era(v)) {
            return ERA_REQUIRED;
        }
        if (def.at(b.level + 1).playerLevel > playerLevel(v)) {
            return LEVEL_REQUIRED;
        }
        if (def.is("wall") && a.count > 1) {
            return upgradeAlike(v, b, def, a.count, now);
        }
        long ready = waiting(v, b, now);
        Map<String, Long> price = buildPrice(v, def, b.level + 1);
        String gate = payForJob(v, def, b.level + 1, price);
        if (!gate.equals(OK)) {
            return gate;
        }
        if (ready > 0) { // bring in what is ready, as far as there is room; the works are closed from now on
            gather(v, levelOf(b).produces, ready);
        }
        startJob(v, b, def, b.level + 1, price, now);
        return OK;
    }

    /** Many walls of one level at once, this one first: all that were asked for, or none. */
    private String upgradeAlike(Village v, Village.Building first, BuildingDef def, int count, long now) {
        List<Village.Building> alike = new ArrayList<>();
        alike.add(first);
        for (Village.Building b : v.buildings) {
            if (alike.size() < count && b != first && b.type.equals(first.type) && b.level == first.level && b.job == null) {
                alike.add(b);
            }
        }
        int next = first.level + 1;
        Map<String, Long> price = buildPrice(v, def, next);
        String gate = def.at(next).seconds > 0 ? BAD_REQUEST : pay(v, price, alike.size());
        if (!gate.equals(OK)) {
            return gate;
        }
        for (Village.Building b : alike) {
            startJob(v, b, def, next, price, now);
        }
        return OK;
    }

    private String cancel(Village v, Action a, long now) {
        Village.Building b = v.at(a.building);
        if (b == null) {
            return BAD_REQUEST;
        }
        if (b.type.equals(Land.ROAD)) {
            return land.cancelPaving(v, now);
        }
        if (b.job == null) {
            return NOTHING_THERE;
        }
        regret(v, b.job.paid, b.job.startedAt, now);
        if (b.level == 0 && !content.building(b.type).ruin) {
            land.book(v, now);
            v.buildings.remove(b);
            warBase.forget(v, b.id);
        } else {
            b.job = null;
            b.since = weekly(b) ? b.since : now;
        }
        return OK;
    }

    /** From a wonder. Whether there is peace is what {@code count} says; the server says it anew. */
    private String gift(Village v, Action a, long now) {
        Village.Building b = v.at(a.building);
        if (b == null || !wonders.gives(content.building(b.type))) {
            return BAD_REQUEST;
        }
        return wonders.fetch(v, b, a.count > 1, now);
    }

    private String collect(Village v, Village.Building b, long now) {
        if (b == null) {
            return BAD_REQUEST;
        }
        if (content.eventBuilding(b.type) != null) {
            return eventBuildings.fetch(v, b, now);
        }
        if (b.type.equals(Growth.MANUFACTORY)) {
            return manufactory.bringAll(v, -1, now);
        }
        long ready = waiting(v, b, now);
        if (ready <= 0) {
            return NOTHING_THERE;
        }
        long taken = gather(v, levelOf(b).produces, ready);
        if (taken == 0) {
            return STORAGE_FULL;
        }
        leave(v, b, ready - taken, now);
        return OK;
    }

    long gather(Village v, String resource, long amount) {
        long taken = grant(v, resource, amount);
        if (taken > 0) {
            v.count("collected", taken);
            v.count("got:" + resource, taken);
        }
        return taken;
    }

    /** Sets a trap again, or with no building named all of them, for one price. */
    private String rearm(Village v, Action a) {
        boolean any = false;
        for (Village.Building b : v.buildings) {
            any = any || b.sprung && (a.building == 0 || a.building == b.id);
        }
        if (!any) {
            return NOTHING_THERE;
        }
        String gate = pay(v, rearmPrice(v, a.building), 1);
        if (gate.equals(OK)) {
            for (Village.Building b : v.buildings) {
                b.sprung = b.sprung && a.building != 0 && a.building != b.id;
            }
        }
        return gate;
    }

    /** What it costs to set this trap again that has gone off, or with 0 all of them. */
    public TreeMap<String, Long> rearmPrice(Village v, int building) {
        TreeMap<String, Long> all = new TreeMap<>();
        for (Village.Building b : v.buildings) {
            if (b.sprung && (building == 0 || building == b.id)) {
                for (Map.Entry<String, Long> e : content.building(b.type).at(b.level).rearm.entrySet()) {
                    all.merge(e.getKey(), e.getValue(), Long::sum);
                }
            }
        }
        return all;
    }

    private String train(Village v, Action a, long now) {
        UnitDef u = content.unit(a.target);
        TacticDef i = content.tactic(a.target);
        if (u != null && u.general || a.target.equals(Command.DRONES)) {
            return growth.train(v, a.target, now);
        }
        if (a.count < 1 || a.count > 500 || (u == null && i == null) || (u != null && !u.trainable) || (i != null && i.costs.isEmpty())) {
            return BAD_REQUEST;
        }
        if ((u != null ? u.era : i.era) > era(v)) {
            return ERA_REQUIRED;
        }
        String facility = facilityOf(a.target);
        if (facilityLevel(v, facility) == 0) {
            return FACILITY_REQUIRED;
        }
        if (u != null ? !knows(v, u) : i.house > facilityLevel(v, facility)) {
            return FACILITY_REQUIRED;
        }
        if (i != null && i.houseTo > 0 && i.houseTo < facilityLevel(v, facility)) { // the Camp has others for this one now
            return NOTHING_THERE;
        }
        if (usedCapacity(v, facility) + spaceOf(v, a.target) * a.count > capacity(v, facility)) {
            return CAPACITY;
        }
        if (queued(v, facility) + spaceOf(v, a.target) * a.count > queueRoom(v, facility)) {
            return LIMIT_REACHED;
        }
        Village.Queue q = v.queues.computeIfAbsent(facility, k -> new Village.Queue());
        if (q.batches.size() >= MAX_BATCHES && !joins(v, q, a.target)) {
            return LIMIT_REACHED;
        }
        String gate = pay(v, trainPrice(v, a.target), a.count);
        if (gate.equals(OK)) {
            enqueue(v, a.target, a.count, now);
        }
        return gate;
    }

    /** Whether the last ones in the queue are the same, made in the same time for the same price: more of them join those, so that one tap for each does not fill the queue. */
    private boolean joins(Village v, Village.Queue q, String item) {
        if (q.batches.isEmpty()) {
            return false;
        }
        Village.Batch last = q.batches.get(q.batches.size() - 1);
        Map<String, Long> price = trainPrice(v, item);
        if (!last.item.equals(item) || last.eachMs != trainMs(v, item) || last.paidEach.size() != price.size()) {
            return false;
        }
        for (Map.Entry<String, Long> e : price.entrySet()) {
            long each = e.getValue();
            if (last.paidEach.getOrDefault(e.getKey(), 0L) != each) {
                return false;
            }
        }
        return true;
    }

    /** Whatever has been paid for is trained after everything that waits already. */
    void enqueue(Village v, String item, int count, long now) {
        if (trainMs(v, item) == 0) { // hired armies come at once
            v.stock.merge(item, count, Integer::sum);
            trained(v, item, count);
            return;
        }
        Village.Queue q = v.queues.computeIfAbsent(facilityOf(item), k -> new Village.Queue());
        if (joins(v, q, item)) {
            q.batches.get(q.batches.size() - 1).count += count;
            return;
        }
        if (q.batches.isEmpty()) {
            q.since = now;
        }
        Village.Batch b = new Village.Batch();
        b.item = item;
        b.count = count;
        b.eachMs = trainMs(v, item);
        b.paidEach.putAll(trainPrice(v, item));
        q.batches.add(b);
    }

    /** {@code target} is the facility, {@code x} the place in the queue. */
    private String untrain(Village v, Action a, long now) {
        Village.Queue q = v.queues.get(a.target);
        if (q == null || a.x < 0 || a.x >= q.batches.size() || a.count < 1) {
            return NOTHING_THERE;
        }
        Village.Batch b = q.batches.get(a.x);
        int removed = Math.min(a.count, b.count);
        refund(v, b.paidEach, removed);
        b.count -= removed;
        if (b.count == 0) {
            q.batches.remove(a.x);
            if (a.x == 0) {
                q.since = now;
            }
        }
        return OK;
    }

    private String study(Village v, Action a, long now) {
        CoalitionDef c = content.coalition(a.target);
        if (c != null) {
            return strengthen(v, c, now);
        }
        UnitDef u = content.unit(a.target);
        if (u == null || !u.trainable) {
            return BAD_REQUEST;
        }
        if (v.study != null) {
            return BUSY;
        }
        int next = v.unitLevel(u.id) + 1;
        if (next > u.levels.size()) {
            return MAX_LEVEL;
        }
        UnitLevel lv = u.at(next);
        if (u.era > era(v)) {
            return ERA_REQUIRED;
        }
        if (lv.researchLevel > researchLevel(v, teacherOf(u))) {
            return FACILITY_REQUIRED;
        }
        return begin(v, u.id, studyPrice(v, u, next), studyMs(v, u, next), now);
    }

    private String begin(Village v, String what, Map<String, Long> price, long ms, long now) {
        String gate = pay(v, price, 1);
        if (!gate.equals(OK)) {
            return gate;
        }
        v.study = new Village.Study();
        v.study.unit = what;
        v.study.startedAt = now;
        v.study.endsAt = now + ms;
        v.study.paid.putAll(price);
        return OK;
    }

    /** A coalition that has been made stronger sends more troops, in this war and in every other. */
    private String strengthen(Village v, CoalitionDef c, long now) {
        if (v.study != null) {
            return BUSY;
        }
        int next = v.unitLevel(c.id) + 1;
        if (next > c.levels.size()) {
            return MAX_LEVEL;
        }
        if (best(v, Goods.EMBASSY) < c.house) {
            return FACILITY_REQUIRED;
        }
        if (c.levels.get(next - 1).era > era(v)) {
            return ERA_REQUIRED;
        }
        return begin(v, c.id, coalitionStudyPrice(v, c, next), coalitionStudyMs(v, c, next), now);
    }

    private String cancelStudy(Village v, long now) {
        if (v.study == null || studied(v, now)) {
            return NOTHING_THERE;
        }
        regret(v, v.study.paid, v.study.startedAt, now);
        v.study = null;
        return OK;
    }

    /** The Blacksmith is done, and the new level waits to be claimed. Until then nothing else can be begun there. */
    public boolean studied(Village v, long now) {
        return v.study != null && v.study.endsAt <= now;
    }

    /** From now on everybody of this kind is better, also those who are in the camp already. */
    String claimStudy(Village v, long now) {
        if (!studied(v, now)) {
            return NOTHING_THERE;
        }
        v.unitLevels.put(v.study.unit, v.unitLevel(v.study.unit) + 1);
        v.count("researched", 1);
        v.study = null;
        return OK;
    }

    /** What is under way keeps the time it was given, and what waits in the producers stays as much as it was. */
    private String nation(Village v, Action a, long now) {
        if (content.nation(a.target) == null) {
            return BAD_REQUEST;
        }
        if (a.target.equals(v.nation)) {
            return ALREADY_DONE;
        }
        Map<String, Long> price = nationPrice(v);
        if (era(v) < content.rules.nationEra || price == null) {
            return ERA_REQUIRED;
        }
        String gate = pay(v, price, 1);
        if (!gate.equals(OK)) {
            return gate;
        }
        v.count(v.nation.isEmpty() ? "nation" : "nationChanges", 1);
        keeping(v, now, () -> v.nation = a.target);
        return OK;
    }

    // ------------------------------------------------------------------ booking

    String pay(Village v, Map<String, Long> price, int times) {
        TreeMap<String, Long> lacks = haste.missing(v, price, times);
        if (lacks.size() > 0) {
            v.lacking = lacks;
            return NOT_ENOUGH;
        }
        for (Map.Entry<String, Long> e : price.entrySet()) {
            v.resources.put(e.getKey(), v.amount(e.getKey()) - e.getValue() * times);
        }
        return OK;
    }

    /** A work that is stopped soon after it began costs nothing; later a part of the price is lost. */
    void regret(Village v, Map<String, Long> paid, long startedAt, long now) {
        if (now - startedAt < content.rules.regretSeconds * 1000L) {
            refund(v, paid, 1);
            return;
        }
        TreeMap<String, Long> part = new TreeMap<>();
        for (Map.Entry<String, Long> e : paid.entrySet()) {
            part.put(e.getKey(), e.getValue() * content.rules.regretPercent / 100);
        }
        refund(v, part, 1);
    }

    /** What does not fit into the stores is lost. */
    void refund(Village v, Map<String, Long> paid, int times) {
        for (Map.Entry<String, Long> e : paid.entrySet()) {
            stock(v, e.getKey(), e.getValue() * times);
        }
    }

    /** Food, gold and oil beyond what the stores hold are lost; there is room for everything else. */
    void stock(Village v, String what, long amount) {
        if (content.common(what)) {
            grant(v, what, amount);
        } else {
            v.resources.put(what, v.amount(what) + amount);
        }
    }

    /** Adds as much as there is room for and returns it. */
    public long grant(Village v, String resource, long amount) {
        long room = Math.max(0, storage(v, resource) - v.amount(resource));
        long taken = Math.min(room, amount);
        if (taken > 0) {
            v.resources.put(resource, v.amount(resource) + taken);
        }
        return taken;
    }

    /** What a town is given at once. */
    public void gift(Village v, Map<String, Long> gift) {
        refund(v, gift, 1);
    }

    /** Percent of what can be taken from a town that is there for an attacker of that age: the later his, the less. */
    public int prey(int era, int attacker) {
        List<Integer> older = content.rules.raid.older;
        return older.get(Math.min(Math.max(0, attacker - era), older.size() - 1));
    }

    /** What an attacker of that age could take from the stores: a share of everything, up to so much of a kind, less what the nation and what was learned keep safe. */
    public TreeMap<String, Long> raidable(Village v, int attacker) {
        TreeMap<String, Long> loot = new TreeMap<>();
        Content.RaidDef raid = content.rules.raid;
        int era = era(v);
        for (Content.NamedDef r : content.resources) {
            long share = v.amount(r.id) * raid.shareOf(r.id, era) / 100 * prey(era, attacker) / 100;
            loot.put(r.id, hidden(v, r.id, Math.min(raid.mostOf(r.id, era), share)));
        }
        return loot;
    }

    /** Donated troops defend the town, or they do not; and so do the generals, if they are named. */
    private String guests(Village v, Action a) {
        if (a.target.equals("generals")) {
            v.generalsRest = a.count == 0;
            return OK;
        }
        v.guestsRest = a.count == 0;
        return OK;
    }
}
