package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.HasteDef;
import com.astra.content.Content.ItemDef;
import com.astra.content.Content.RateDef;
import com.astra.content.Content.TreatyDef;
import com.astra.content.Content.UnitDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Time and Crowns: work that is finished at once, speed-ups and manuals from the Archive, whatever is missing for a price, a second
 * place for lessons, Peace Treaties, and troops that are trained again after a battle.
 */
public final class Haste {
    public static final String ARCHIVE = "archive";
    /** What can be hurried: a building by its number, new land by its plot, the roads, an upgrade of troops, the lesson in a house, a queue, or an order in the Manufactory. */
    public static final String BUILDING = "building";
    public static final String CLEARING = "land";
    public static final String PAVING = "paving";
    public static final String STUDY = "study";
    /** What the building of an event sends next. */
    public static final String SENDING = "sending";
    public static final String QUEUE = "queue:";
    private static final int QUEUE_NAME = 6;
    /** Added to the name of a house for its second place for lessons. */
    public static final String SECOND = "+";
    /** The upgrade at the second place of the Blacksmith. */
    public static final String SECOND_STUDY = STUDY + SECOND;
    /** With the name of a general: how long he still recovers. */
    public static final String REST = "rest:";
    private static final int REST_NAME = 5;
    /** Whoever is out on the land, or at a Fruit Tree or a Gold Mine, by the number of what they have gone to. */
    public static final String ERRAND = "errand";
    /** A Fruit Tree or a Gold Mine that has been visited and is not ripe again yet. */
    public static final String RIPENING = "ripening";
    /** An expedition that is under way, by its slot at the Dock. */
    public static final String VOYAGE = "voyage";

    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final HasteDef def;
    private final VillageRules rules;

    Haste(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.haste;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ time

    /** Crowns for so much time, whatever it is that takes it. */
    public long crownsForAll(long ms) {
        return ms <= 0 ? 0 : along(def.steps, (ms + 999) / 1000);
    }

    /** Crowns for so much time. The last minutes are free. */
    public long crownsFor(long ms) {
        long seconds = (ms + 999) / 1000;
        if (seconds <= def.free) {
            return 0;
        }
        return along(def.steps, seconds <= 2L * def.free ? seconds - def.free : seconds); // so that the price does not begin with a leap
    }

    /** Crowns for so much: in straight lines from step to step, rounded up, and beyond the last one no more. */
    private static long along(List<RateDef> steps, long amount) {
        RateDef before = steps.get(0);
        for (RateDef step : steps) {
            if (amount <= step.of) {
                long whole = Math.max(1, step.of - before.of);
                return before.crowns + ((amount - before.of) * (step.crowns - before.crowns) + whole - 1) / whole;
            }
            before = step;
        }
        return before.crowns;
    }

    /** What it costs to end this kind of work so long before its time. Of the price for the time, a general who recovers takes only a part. */
    public long crownsToEnd(Village v, String what, long ms) {
        long free = freeMs(v, what);
        long all = free == 0 ? crownsForAll(ms) : ms <= free ? 0 : crownsFor(ms);
        return all > 0 && what.startsWith(REST) ? Math.max(1, all / content.growth.rest.crownsPart) : all;
    }

    /**
     * So long before its end this kind of work can be ended for nothing: whatever is built, cleared, upgraded or learned, what comes out of the Vault, and the rest of a general. Not the lessons
     * of the University, nor what is trained, made or sent, nor anybody or anything out on the land or at sea.
     */
    public long freeMs(Village v, String what) {
        if (what.startsWith(Growth.UNIVERSITY) || what.startsWith(QUEUE) || what.equals(Manufactory.ORDER) || what.equals(SENDING) || what.equals(ERRAND) || what.equals(RIPENING) || what.equals(VOYAGE)) {
            return 0;
        }
        return Math.max(def.free * 1000L, rules.growth.sum(v, VillageRules.FREE, false) * 60_000L);
    }

    /** How long this work still takes, 0 if there is none. */
    public long left(Village v, String what, int building, long now) {
        long ends = 0;
        if (what.equals(BUILDING)) {
            Village.Building b = v.at(building);
            ends = b == null || b.job == null ? 0 : b.job.endsAt;
        } else if (what.equals(CLEARING)) {
            Village.Clearing c = rules.clearingAt(v, building);
            ends = c == null ? 0 : c.endsAt;
        } else if (what.equals(PAVING)) {
            ends = v.paving == null ? 0 : v.paving.endsAt;
        } else if (what.equals(STUDY)) {
            ends = v.study == null ? 0 : v.study.endsAt;
        } else if (what.equals(SECOND_STUDY)) {
            ends = v.secondStudy == null ? 0 : v.secondStudy.endsAt;
        } else if (what.startsWith(REST)) {
            String general = what.substring(REST_NAME);
            ends = !v.generals.containsKey(general) || rules.voyages.has(v, general) ? 0 : v.generals.get(general).restUntil;
        } else if (what.equals(Depot.VAULT)) {
            ends = Depot.outAt(v);
        } else if (what.equals(SENDING)) {
            Village.Building house = v.at(building);
            ends = house == null || !rules.eventBuildings.hurries(house) ? 0 : rules.eventBuildings.readyAt(house);
        } else if (what.equals(ERRAND)) {
            Village.Errand e = rules.land.errand(v, building);
            ends = e == null ? 0 : e.endsAt;
        } else if (what.equals(RIPENING)) {
            Village.Building tree = v.at(building);
            ends = tree == null || tree.level == 0 || tree.errand != null || content.thing(tree.type) == null ? 0 : rules.land.ripeAt(v, tree);
        } else if (what.equals(VOYAGE)) {
            ends = rules.voyages.homeAt(v, building);
        } else if (what.equals(Manufactory.ORDER)) {
            Village.Assembly o = Manufactory.order(v, building);
            ends = o == null ? 0 : o.endsAt;
        } else if (what.startsWith(QUEUE)) {
            Village.Queue q = v.queues.get(what.substring(QUEUE_NAME));
            if (q != null && !q.batches.isEmpty()) {
                ends = q.since;
                for (Village.Batch b : q.batches) {
                    ends += b.count * b.eachMs;
                }
            }
        } else if (v.lessons.containsKey(what)) {
            ends = v.lessons.get(what).endsAt;
        }
        return Math.max(0, ends - now);
    }

    private void hurry(Village v, String what, int building, long ms) {
        if (what.equals(BUILDING)) {
            v.at(building).job.endsAt -= ms;
        } else if (what.equals(CLEARING)) {
            rules.clearingAt(v, building).endsAt -= ms;
        } else if (what.equals(PAVING)) {
            v.paving.endsAt -= ms;
        } else if (what.equals(STUDY)) {
            v.study.endsAt -= ms;
        } else if (what.equals(SECOND_STUDY)) {
            v.secondStudy.endsAt -= ms;
        } else if (what.startsWith(REST)) {
            v.generals.get(what.substring(REST_NAME)).restUntil -= ms;
        } else if (what.equals(Depot.VAULT)) {
            v.depositAt += ms;
        } else if (what.equals(SENDING)) {
            v.at(building).since -= ms;
        } else if (what.equals(ERRAND)) {
            rules.land.errand(v, building).endsAt -= ms;
        } else if (what.equals(RIPENING)) {
            v.at(building).since = 0; // whatever makes it rest longer from now on, this has been paid for
        } else if (what.equals(VOYAGE)) {
            rules.voyages.sooner(v, building, ms);
        } else if (what.equals(Manufactory.ORDER)) {
            Manufactory.order(v, building).endsAt -= ms;
        } else if (what.startsWith(QUEUE)) {
            v.queues.get(what.substring(QUEUE_NAME)).since -= ms;
        } else {
            v.lessons.get(what).endsAt -= ms;
        }
    }

    /** {@code target} is the work, for a building with its number. */
    String finish(Village v, Action a, long now) {
        long ms = left(v, a.target, a.building, now);
        if (ms == 0) {
            return VillageRules.NOTHING_THERE;
        }
        String gate = rules.pay(v, crowns(crownsToEnd(v, a.target, ms)), 1);
        if (gate.equals(VillageRules.OK)) {
            hurry(v, a.target, a.building, ms);
            v.count("hurried", 1);
            rules.settle(v, now);
            claim(v, a.target, now);
        }
        return gate;
    }

    /** Work that keeps citizens busy and can be ended for Crowns: what {@link #finish} calls it, and who is free then. */
    public static final class Hold {
        public String what = "";
        public int building;
        public int citizens;
        public long crowns;
    }

    private void join(Village v, List<Hold> all, String what, int building, int citizens, long now) {
        if (citizens > 0) {
            Hold h = new Hold();
            h.what = what;
            h.building = building;
            h.citizens = citizens;
            h.crowns = crownsToEnd(v, what, left(v, what, building, now));
            all.add(h);
        }
    }

    /** What has to end so that so many more citizens are free: the cheapest first, and one after the other until there are enough. Null if all of it is not enough. */
    public List<Hold> toFree(Village v, long lack, long now) {
        List<Hold> all = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if (b.job != null) {
                join(v, all, BUILDING, b.id, rules.workers(v, content.building(b.type), b.level + 1), now);
            }
            if (b.errand != null) {
                join(v, all, ERRAND, b.id, content.thing(b.type).workers, now);
            }
        }
        for (Village.Thing t : v.things) {
            if (t.errand != null) {
                join(v, all, ERRAND, t.id, content.thing(t.kind).workers, now);
            }
        }
        for (Village.Clearing c : v.clearings) {
            join(v, all, CLEARING, c.plot, rules.land.clearers(v), now);
        }
        if (v.paving != null) {
            join(v, all, PAVING, 0, rules.workers(v, content.building(Land.ROAD), v.paved + 1), now);
        }
        for (Map.Entry<String, Village.Lesson> e : v.lessons.entrySet()) {
            join(v, all, e.getKey(), 0, rules.growth.helpers(v, e.getValue().subject), now);
        }
        for (int x = 0; x < v.voyages.size(); x++) {
            join(v, all, VOYAGE, x, rules.voyages.homeAt(v, x) > 0 ? rules.voyages.crew(v) : 0, now);
        }
        List<Hold> ends = new ArrayList<>();
        for (long free = 0; free < lack;) {
            Hold next = null;
            for (Hold h : all) {
                next = next == null || h.crowns < next.crowns ? h : next;
            }
            if (next == null) {
                return null;
            }
            all.remove(next);
            ends.add(next);
            free += next.citizens;
        }
        return ends;
    }

    public static Map<String, Long> crowns(long amount) {
        Map<String, Long> price = new TreeMap<>();
        if (amount > 0) {
            price.put(Goods.CROWNS, amount);
        }
        return price;
    }

    /** What a speed-up takes off, with whatever the Archive adds. */
    public long minutesMs(Village v, ItemDef item) {
        int more = 0;
        for (Village.Building b : v.buildings) {
            more = b.type.equals(ARCHIVE) && b.level > 0 ? Math.max(more, content.building(ARCHIVE).at(b.level).speeds) : more;
        }
        return VillageRules.portion(item.minutes * 60_000L, 100 + more);
    }

    /**
     * Whether a speed-up is good for this work. What others send does not come sooner for it, nor does anybody or anything out on the land. Those for learning are for the Library, the University, the
     * Blacksmith, the Generals and the drone; an Artifact and a commander come sooner with those for any work only.
     */
    public static boolean suits(ItemDef item, String what) {
        boolean builds = what.equals(BUILDING) || what.equals(CLEARING) || what.equals(PAVING);
        boolean learns = !builds && !what.startsWith(QUEUE) && !what.equals(Manufactory.ORDER) && !what.equals(VOYAGE) && !what.equals(Museum.HOUSE) && !what.equals(Command.LESSON);
        return !what.equals(SENDING) && !what.equals(Depot.VAULT) && !what.startsWith(REST) && !what.equals(ERRAND) && !what.equals(RIPENING) && (item.speeds.equals("any") || item.speeds.equals(BUILDING) && builds || item.speeds.equals(STUDY) && learns);
    }

    /** {@code item} is the speed-up, {@code target} the work. No more of them are used than it takes. */
    String speed(Village v, Action a, long now) {
        ItemDef item = content.item(a.item);
        if (item == null || item.minutes == 0 || a.count < 1 || !suits(item, a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        long ms = left(v, a.target, a.building, now);
        int have = v.bag.getOrDefault(item.id, 0);
        if (ms == 0 || have == 0) {
            return VillageRules.NOTHING_THERE;
        }
        long each = minutesMs(v, item);
        int used = (int) Math.min(Math.min(have, a.count), (ms + each - 1) / each);
        take(v, item.id, used);
        hurry(v, a.target, a.building, Math.min(ms, used * each));
        v.count("hurried", 1);
        rules.settle(v, now);
        claim(v, a.target, now);
        return VillageRules.OK;
    }

    /** Whoever brings the Blacksmith to an end by hand has claimed the new level with that. */
    private void claim(Village v, String what, long now) {
        if (what.startsWith(STUDY)) {
            rules.claimStudy(v, now);
        }
    }

    /** Out of the inventory. */
    public static void take(Village v, String item, int count) {
        int left = v.bag.getOrDefault(item, 0) - count;
        if (left > 0) {
            v.bag.put(item, left);
        } else {
            v.bag.remove(item);
        }
    }

    // ------------------------------------------------------------------ manuals

    /** Bastions are raised by the price alone. */
    public static boolean byManual(BuildingDef def) {
        return def.is("wall") && !def.id.equals("bastion");
    }

    /**
     * {@code building} is a piece of wall, and {@code count} and {@code item} say what is raised with it, as when it is upgraded; or {@code item} is a general. The manuals are used up. It takes as many free
     * citizens as the upgrade.
     */
    String study(Village v, Action a, ItemDef manual, long now) {
        if (manual.manual.equals("wall")) {
            Village.Building b = v.at(a.building);
            if (b == null || !byManual(content.building(b.type)) || b.level == 0) {
                return VillageRules.BAD_REQUEST;
            }
            int next = b.level + 1;
            BuildingDef def = content.building(b.type);
            if (next > def.levels.size()) {
                return VillageRules.MAX_LEVEL;
            }
            if (def.at(next).era > rules.era(v)) {
                return VillageRules.ERA_REQUIRED;
            }
            List<Village.Building> pieces = rules.alike(v, b, a);
            int asked = pieces.size() * wallManuals(v, next);
            if (v.bag.getOrDefault(manual.id, 0) < asked) {
                return VillageRules.NOTHING_THERE;
            }
            if (!rules.hands(v, rules.workers(v, def, next))) {
                return VillageRules.NO_CITIZEN;
            }
            for (Village.Building each : pieces) {
                each.level = next;
            }
            take(v, manual.id, asked - 1);
            v.stats.put("level:" + b.type, Math.max(next, v.stats.getOrDefault("level:" + b.type, 0L)));
        } else {
            UnitDef u = content.unit(a.item);
            if (u == null || !u.general || !v.generals.containsKey(a.item)) {
                return VillageRules.BAD_REQUEST;
            }
            String gate = rules.growth.lessonGate(v, a.item);
            if (!gate.equals(VillageRules.OK)) {
                return gate;
            }
            if (rules.growth.busyWith(v, a.item)) {
                return VillageRules.BUSY;
            }
            if (rules.voyages.has(v, a.item)) {
                return VillageRules.GENERAL_AWAY;
            }
            int asked = manuals(v.generals.get(a.item).level + 1);
            if (v.bag.getOrDefault(manual.id, 0) < asked) {
                return VillageRules.NOTHING_THERE;
            }
            v.generals.get(a.item).level++;
            take(v, manual.id, asked - 1);
        }
        take(v, manual.id, 1);
        return VillageRules.OK;
    }

    /** So many Wall Upgrade Manuals bring a piece to this level. */
    public int wallManuals(Village v, int level) {
        int count = content.depot.wallManuals.get(Math.min(level, content.depot.wallManuals.size()) - 1);
        return Math.max(1, count - rules.growth.sum(v, "manuals:wall", false));
    }

    /** So many General Upgrade Manuals bring a general to this level. */
    public int manuals(int level) {
        int count = 1;
        for (Content.ManualsDef m : content.growth.manuals) {
            count = m.from <= level ? m.count : count;
        }
        return count;
    }

    // ------------------------------------------------------------------ whatever is missing

    /** What the town lacks for this price. */
    public TreeMap<String, Long> missing(Village v, Map<String, Long> price, int times) {
        TreeMap<String, Long> lacks = new TreeMap<>();
        for (Map.Entry<String, Long> e : price.entrySet()) {
            long lack = e.getValue() * times - v.amount(e.getKey());
            if (lack > 0) {
                lacks.put(e.getKey(), lack);
            }
        }
        return lacks;
    }

    /** What that costs in Crowns; -1 if something of it cannot be bought. */
    public long worth(Village v, Map<String, Long> lacks) {
        long crowns = 0;
        for (Map.Entry<String, Long> e : lacks.entrySet()) {
            List<RateDef> steps = def.buys.get(e.getKey());
            long made = rules.manufactory.crownsFor(v, e.getKey(), e.getValue());
            if (steps != null) {
                crowns += along(steps, e.getValue());
            } else if (def.goods.containsKey(e.getKey())) {
                crowns += e.getValue() * def.goods.get(e.getKey());
            } else if (def.tenths.containsKey(e.getKey())) {
                crowns += (e.getValue() * def.tenths.get(e.getKey()) + 5) / 10;
            } else if (made >= 0) {
                crowns += made;
            } else {
                return -1;
            }
        }
        return crowns;
    }

    /** Whether the stores could hold what is missing. With troops, tactics, the drone, donations and laws Crowns make up for no more than that; with whatever is built or learned it does not matter. */
    public boolean holds(Village v, Map<String, Long> lacks) {
        for (Map.Entry<String, Long> e : lacks.entrySet()) {
            if (e.getValue() > rules.storage(v, e.getKey())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Buys what an action has just been refused for; {@code lacks} then says what came. False if that cannot be, or if it costs clearly more than the player has said yes to: raiders may have been there
     * since then. A little more or less is only the time that has gone by. {@code held}: no more than the stores could hold.
     */
    public boolean topUp(Village v, TreeMap<String, Long> lacks, long agreed, boolean held) {
        long crowns = lacks == null || lacks.isEmpty() || held && !holds(v, lacks) ? -1 : worth(v, lacks);
        if (crowns < 0 || v.amount(Goods.CROWNS) < crowns || agreed > 0 && crowns > agreed + agreed / 10 + 1) {
            return false;
        }
        for (String what : new ArrayList<>(lacks.keySet())) {
            lacks.put(what, rules.manufactory.whole(what, lacks.get(what)));
        }
        v.resources.put(Goods.CROWNS, v.amount(Goods.CROWNS) - crowns);
        for (Map.Entry<String, Long> e : lacks.entrySet()) { // it is spent at once, so it needs no room
            v.resources.put(e.getKey(), v.amount(e.getKey()) + e.getValue());
        }
        return true;
    }

    /** The action was refused for another reason: everything goes back. */
    void giveBack(Village v, TreeMap<String, Long> lacks) {
        long crowns = worth(v, lacks);
        for (Map.Entry<String, Long> e : lacks.entrySet()) {
            v.resources.put(e.getKey(), v.amount(e.getKey()) - e.getValue());
        }
        v.resources.put(Goods.CROWNS, v.amount(Goods.CROWNS) + crowns);
    }

    // ------------------------------------------------------------------ what else Crowns are good for

    /** Houses in which a second lesson can be given, and the Blacksmith for a second upgrade. */
    public static boolean desks(String house) {
        return house.equals("library") || house.equals("university") || house.equals("dronefactory") || house.equals(VillageRules.BLACKSMITH);
    }

    String desk(Village v, Action a) {
        if (!desks(a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        if (!rules.standing(v, a.target)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (v.desks.contains(a.target)) {
            return VillageRules.ALREADY_DONE;
        }
        String gate = rules.pay(v, crowns(def.desk), 1);
        if (gate.equals(VillageRules.OK)) {
            v.desks.add(a.target);
        }
        return gate;
    }

    /** {@code x} says which. The server refuses it while there is peace already; it alone knows that. */
    String treaty(Village v, Action a, long now) {
        if (a.x < 0 || a.x >= def.treaties.size()) {
            return VillageRules.BAD_REQUEST;
        }
        if (v.treatyAt > now) {
            return VillageRules.NOT_DONE;
        }
        TreatyDef t = def.treaties.get(a.x);
        String gate = rules.pay(v, crowns(t.crowns), 1);
        if (gate.equals(VillageRules.OK)) {
            v.truceMs += t.days * DAY_MS;
            v.treatyAt = now + t.wait * DAY_MS;
        }
        return gate;
    }

    // ------------------------------------------------------------------ troops that did not come back

    /** Whether a blessing brings them back at once and for nothing. */
    public boolean instant(Village v) {
        return rules.growth.sum(v, "retrain", false) > 0;
    }

    /** Those who fell last are trained again, as many as there is room for: in the quarters, and unless they come at once in the queue as well. */
    public TreeMap<String, Integer> replacements(Village v) {
        TreeMap<String, Integer> can = new TreeMap<>();
        TreeMap<String, Integer> room = new TreeMap<>();
        TreeMap<String, Integer> line = new TreeMap<>();
        TreeMap<String, Integer> orders = new TreeMap<>();
        for (Map.Entry<String, Integer> e : v.lost.entrySet()) {
            String hall = rules.facilityOf(e.getKey());
            String facility = VillageRules.quarters(hall);
            int space = Math.max(1, rules.spaceOf(v, e.getKey()));
            int free = room.containsKey(facility) ? room.get(facility) : rules.capacity(v, facility) - rules.usedCapacity(v, facility);
            int count = !instant(v) && rules.resting(v, facility) ? 0 : Math.max(0, Math.min(e.getValue(), free / space));
            if (!instant(v) && rules.trainMs(v, e.getKey()) > 0) {
                Village.Queue q = v.queues.get(hall);
                int waits = line.containsKey(hall) ? line.get(hall) : rules.queueRoom(v, hall) - rules.queued(v, hall);
                int places = orders.containsKey(hall) ? orders.get(hall) : VillageRules.MAX_BATCHES - (q == null ? 0 : q.batches.size());
                boolean joins = !orders.containsKey(hall) && q != null && rules.joins(v, q, e.getKey());
                count = places > 0 || joins ? Math.max(0, Math.min(count, waits / space)) : 0;
                if (count > 0) {
                    line.put(hall, waits - count * space);
                    orders.put(hall, joins ? places : places - 1);
                }
            }
            if (rules.trainPrice(v, e.getKey()) == null) {
                count = 0;
            }
            room.put(facility, free - count * space);
            if (count > 0) {
                can.put(e.getKey(), count);
            }
        }
        return can;
    }

    /** The house that trains one of them, but only when it has been raised; empty if nobody waits for that. */
    public String closed(Village v) {
        for (String id : v.lost.keySet()) {
            if (!instant(v) && rules.resting(v, rules.facilityOf(id))) {
                return rules.facilityOf(id);
            }
        }
        return "";
    }

    public Map<String, Long> replacePrice(Village v, TreeMap<String, Integer> who) {
        Map<String, Long> all = new TreeMap<>();
        if (instant(v)) {
            return all;
        }
        for (Map.Entry<String, Integer> e : who.entrySet()) {
            for (Map.Entry<String, Long> p : rules.trainPrice(v, e.getKey()).entrySet()) {
                all.merge(p.getKey(), p.getValue() * e.getValue(), Long::sum);
            }
        }
        return all;
    }

    String retrain(Village v, long now) {
        if (rules.era(v) < def.retrainEra) {
            return VillageRules.ERA_REQUIRED;
        }
        if (v.lost.isEmpty()) {
            return VillageRules.NOTHING_THERE;
        }
        TreeMap<String, Integer> who = replacements(v);
        if (who.isEmpty()) {
            return closed(v).equals("") ? VillageRules.CAPACITY : VillageRules.BUSY;
        }
        String gate = rules.pay(v, replacePrice(v, who), 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        for (Map.Entry<String, Integer> e : who.entrySet()) {
            if (instant(v)) {
                v.stock.merge(e.getKey(), e.getValue(), Integer::sum);
            } else {
                rules.enqueue(v, e.getKey(), e.getValue(), now);
            }
        }
        for (String item : new ArrayList<>(v.lost.keySet())) {
            replaced(v, item, who.getOrDefault(item, 0));
        }
        return VillageRules.OK;
    }

    /** So many of the fallen are trained again. For the others there may be room later, unless nobody trains them any more. */
    void replaced(Village v, String item, int count) {
        int still = v.lost.getOrDefault(item, 0) - count;
        if (still > 0 && rules.trainPrice(v, item) != null) {
            v.lost.put(item, still);
        } else {
            v.lost.remove(item);
        }
    }
}
