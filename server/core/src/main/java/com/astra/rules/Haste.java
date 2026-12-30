package com.astra.rules;

import com.astra.content.Content;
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

    /** What it costs to end this kind of work so long before its time. */
    public long crownsToEnd(Village v, String what, long ms) {
        long free = freeMs(v, what);
        return free == 0 ? crownsForAll(ms) : ms <= free ? 0 : crownsFor(ms);
    }

    /** So long before its end this kind of work can be ended for nothing: whatever is built, cleared, or learned in the Library and at the Blacksmith, and nothing else. */
    public long freeMs(Village v, String what) {
        boolean open = what.equals(BUILDING) || what.equals(CLEARING) || what.equals(PAVING) || what.equals(STUDY) || what.startsWith(Growth.LIBRARY);
        if (!open) {
            return 0;
        }
        long usual = def.free * 1000L;
        return what.equals(BUILDING) ? Math.max(usual, rules.growth.sum(v, VillageRules.FREE, false) * 60_000L) : usual;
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
        } else if (what.equals(Depot.VAULT)) {
            ends = Depot.outAt(v);
        } else if (what.equals(SENDING)) {
            Village.Building house = v.at(building);
            ends = house == null || !rules.eventBuildings.hurries(house) ? 0 : rules.eventBuildings.readyAt(house);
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
        } else if (what.equals(Depot.VAULT)) {
            v.depositAt += ms;
        } else if (what.equals(SENDING)) {
            v.at(building).since -= ms;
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

    /** Whether a speed-up is good for this work. What others send does not come sooner for it. */
    public static boolean suits(ItemDef item, String what) {
        boolean builds = what.equals(BUILDING) || what.equals(CLEARING) || what.equals(PAVING);
        boolean learns = !builds && !what.startsWith(QUEUE) && !what.equals(Manufactory.ORDER);
        return !what.equals(SENDING) && !what.equals(Depot.VAULT) && (item.speeds.equals("any") || item.speeds.equals(BUILDING) && builds || item.speeds.equals(STUDY) && learns);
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
        if (what.equals(STUDY)) {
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

    /** {@code building} is a wall, or {@code target} a general. The manual is used up. */
    String study(Village v, Action a, ItemDef manual, long now) {
        if (manual.manual.equals("wall")) {
            Village.Building b = v.at(a.building);
            if (b == null || !content.building(b.type).is("wall") || b.level == 0) {
                return VillageRules.BAD_REQUEST;
            }
            if (b.level >= content.building(b.type).levels.size()) {
                return VillageRules.MAX_LEVEL;
            }
            if (content.building(b.type).at(b.level + 1).era > rules.era(v)) {
                return VillageRules.ERA_REQUIRED;
            }
            int asked = wallManuals(v, b.level);
            if (v.bag.getOrDefault(manual.id, 0) < asked) {
                return VillageRules.NOTHING_THERE;
            }
            b.level++;
            take(v, manual.id, asked - 1);
            v.stats.put("level:" + b.type, Math.max(b.level, v.stats.getOrDefault("level:" + b.type, 0L)));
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

    /** So many Wall Upgrade Manuals bring a piece of this level to the next one. */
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
            } else if (made >= 0) {
                crowns += made;
            } else {
                return -1;
            }
        }
        return crowns;
    }

    /** Buys what an action has just been refused for; {@code lacks} then says what came. False if that cannot be. */
    boolean topUp(Village v, TreeMap<String, Long> lacks) {
        long crowns = lacks == null || lacks.isEmpty() ? -1 : worth(v, lacks);
        if (crowns < 0 || v.amount(Goods.CROWNS) < crowns) {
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

    /** Houses in which a second lesson can be given. */
    public static boolean desks(String house) {
        return house.equals("library") || house.equals("university") || house.equals("dronefactory");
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
            v.treatyAt = now + Math.max(0, t.wait * 24 - rules.growth.sum(v, "truce:sooner", false)) * HOUR_MS;
        }
        return gate;
    }

    // ------------------------------------------------------------------ troops that did not come back

    /** Whether a blessing brings them back at once and for nothing. */
    public boolean instant(Village v) {
        return rules.growth.sum(v, "retrain", false) > 0;
    }

    /** Those who fell last are trained again, as many as there is room for. */
    public TreeMap<String, Integer> replacements(Village v) {
        TreeMap<String, Integer> can = new TreeMap<>();
        TreeMap<String, Integer> room = new TreeMap<>();
        for (Map.Entry<String, Integer> e : v.lost.entrySet()) {
            String facility = VillageRules.quarters(rules.facilityOf(e.getKey()));
            int space = Math.max(1, rules.spaceOf(v, e.getKey()));
            int free = room.containsKey(facility) ? room.get(facility) : rules.capacity(v, facility) - rules.usedCapacity(v, facility);
            int count = Math.max(0, Math.min(e.getValue(), free / space));
            room.put(facility, free - count * space);
            if (count > 0 && rules.trainPrice(v, e.getKey()) != null) {
                can.put(e.getKey(), count);
            }
        }
        return can;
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
        if (v.lost.isEmpty()) {
            return VillageRules.NOTHING_THERE;
        }
        TreeMap<String, Integer> who = replacements(v);
        if (who.isEmpty()) {
            return VillageRules.CAPACITY;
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
        v.lost.clear();
        return VillageRules.OK;
    }
}
