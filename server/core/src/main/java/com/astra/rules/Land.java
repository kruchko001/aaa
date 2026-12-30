package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.LandDef;
import com.astra.content.Content.ThingDef;
import com.astra.content.Content.WildDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The land between the buildings: game and finds that come by themselves, trees and rocks, Fruit Trees and Gold Mines, and the
 * roads with their tolls. Things come in the order of time, whoever looks and whenever; they never stand in the way of a building.
 */
public final class Land {
    public static final String ROAD = "road";
    private static final String HOUSE = "house";
    /** What is no real building: roads, trees and mines. */
    public static final String YARD = "yard";
    public static final String CAMP = "mercenarycamp";
    public static final String GAME = "game";
    public static final String RUINS = "ruins";
    /** Under the Animal Blessing game comes as often as in this age, however far the town is. */
    private static final int BLESSED = 3;
    /** Great game, which is rare. */
    private static final String STAGS = "stags";
    private static final int CLEARING = 2;
    /** Nothing makes a tree or a mine full again sooner than that. */
    private static final long REST_MS = 10_000L;

    private static final long HOUR_MS = 3_600_000L;

    private final Content content;
    private final LandDef def;
    private final VillageRules rules;

    Land(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.land;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ citizens at work

    /** Everybody who is out on the land, on the roads or clears a new piece of it. */
    int busy(Village v) {
        int busy = v.clearings.size() * clearers(v);
        busy += v.paving != null ? rules.workers(v, content.building(ROAD), v.paved + 1) : 0;
        for (Village.Thing t : v.things) {
            busy += t.errand != null ? content.thing(t.kind).workers : 0;
        }
        for (Village.Building b : v.buildings) {
            busy += b.errand != null ? content.thing(b.type).workers : 0;
        }
        return busy;
    }

    /** How many citizens a new piece of land takes: one at least. */
    public int clearers(Village v) {
        return Math.max(1, CLEARING - rules.growth.sum(v, "citizens:land", false));
    }

    // ------------------------------------------------------------------ what comes, and when

    /** Drawn from a number that everybody knows, so a device sees the same land as the server. */
    private int draw(Village v, int sides) {
        v.wildSeed = v.wildSeed * 6364136223846793005L + 1442695040888963407L;
        if (v.wildSeed == 0) {
            v.wildSeed = 1;
        }
        return (int) ((v.wildSeed >>> 33) % sides);
    }

    /** Whether it is something to hunt. */
    public static boolean hunted(ThingDef t) {
        return t.group.equals(GAME) || t.group.equals(STAGS);
    }

    /** Whether it is in the way: trees and rocks. */
    public static boolean cleared(ThingDef t) {
        return !t.fee.isEmpty();
    }

    public int most(Village v, WildDef g) {
        int most = g.most.get(rules.era(v) - 1);
        if (g.id.equals(STAGS)) {
            return most == 0 ? 0 : most + rules.growth.sum(v, "most:stag", false);
        }
        return g.id.equals(GAME) ? most * (100 + rules.goods.sum(v, GAME)) / 100 + rules.growth.sum(v, "most:game", false) : most;
    }

    /** Lots for this thing whenever something comes: the more, the more often. None while there is enough of it. */
    private int lots(Village v, ThingDef t) {
        if (t.most > 0) {
            int n = 0;
            for (Village.Thing lying : v.things) {
                n += lying.kind.equals(t.id) ? 1 : 0;
            }
            if (n >= t.most) {
                return 0;
            }
        }
        return (t.blessed > 0 && rules.goods.sum(v, GAME) > 0 ? t.blessed : t.weight) * (100 + rules.growth.sum(v, "wild:" + kindOf(t), false));
    }

    /** What it is, whatever its size: seep for seep-4. */
    private static String kindOf(ThingDef t) {
        int cut = t.id.indexOf('-');
        return cut < 0 ? t.id : t.id.substring(0, cut);
    }

    private int there(Village v, String group) {
        int n = 0;
        for (Village.Thing t : v.things) {
            n += content.thing(t.kind).group.equals(group) ? 1 : 0;
        }
        return n;
    }

    private long pause(Village v, WildDef g) {
        int age = g.id.equals(GAME) && rules.goods.sum(v, GAME) > 0 ? Math.min(BLESSED, rules.era(v)) : rules.era(v);
        long ms = (g.every.get(age - 1) + (g.spread > 0 ? draw(v, g.spread) : 0)) * 1000L;
        ThingDef only = null; // where a group has a single kind just now, that one comes sooner, instead of more often than the others
        int kinds = 0;
        for (ThingDef t : def.things) {
            if (t.group.equals(g.id) && t.era <= rules.era(v) && rules.era(v) <= t.until) {
                only = t;
                kinds++;
            }
        }
        ms = kinds == 1 ? ms * 100 / (100 + rules.growth.sum(v, "wild:" + kindOf(only), false)) : ms;
        return g.id.equals(GAME) ? VillageRules.portion(ms, 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, GAME, false))) : ms;
    }

    /** Starts the clock of every group that has room and none running. */
    void wake(Village v, long at) {
        if (v.wildSeed == 0) {
            if (v.luck == 0) {
                return; // a device waits until the server has thought of a number
            }
            v.wildSeed = rules.growth.roll(v, 1_000_000_007) + 1;
            for (Village.Building b : v.buildings) { // as if somebody had looked from the beginning
                at = content.building(b.type).category.equals("core") ? Math.min(at, b.since) : at;
            }
        }
        for (WildDef g : def.groups) {
            if (!room(v, g)) {
                v.comesAt.remove(g.id);
            } else if (!v.comesAt.containsKey(g.id)) {
                v.comesAt.put(g.id, at + pause(v, g));
            }
        }
    }

    /** When the next thing on the land or on the roads happens. */
    long next(Village v) {
        long next = v.paving == null ? Long.MAX_VALUE : v.paving.endsAt;
        for (Village.Thing t : v.things) {
            next = t.errand == null ? next : Math.min(next, t.errand.endsAt);
        }
        for (Village.Building b : v.buildings) {
            next = b.errand == null ? next : Math.min(next, b.errand.endsAt);
        }
        if (v.wildSeed != 0) {
            for (long comes : v.comesAt.values()) {
                next = Math.min(next, comes);
            }
        }
        return next;
    }

    void finish(Village v, long at) {
        if (v.paving != null && v.paving.endsAt <= at) {
            book(v, at);
            v.paving = null;
            v.paved++;
            for (Village.Building b : v.buildings) {
                b.level = b.type.equals(ROAD) ? v.paved : b.level;
            }
            v.stats.put("level:" + ROAD, (long) v.paved);
        }
        for (Village.Building b : v.buildings) {
            if (b.errand != null && b.errand.endsAt <= at) {
                bring(v, content.thing(b.type), b.errand, false, b);
                b.since = b.errand.endsAt;
                b.errand = null;
            }
        }
        List<Village.Thing> gone = new ArrayList<>();
        for (Village.Thing t : v.things) {
            if (t.errand != null && t.errand.endsAt <= at) {
                bring(v, content.thing(t.kind), t.errand, t.left <= 1, null);
                t.errand = null;
                t.left--;
                if (t.left <= 0) {
                    gone.add(t);
                }
            }
        }
        for (Village.Thing t : gone) {
            v.things.remove(t);
            startle(v, content.thing(t.kind));
        }
        for (WildDef g : def.groups) {
            if (v.wildSeed != 0 && v.comesAt.getOrDefault(g.id, Long.MAX_VALUE) <= at) {
                v.comesAt.remove(g.id);
                if (room(v, g)) {
                    if (g.id.equals(GAME)) {
                        herd(v, g);
                    } else {
                        come(v, g);
                    }
                }
            }
        }
        wake(v, at);
    }

    /** Whether something of this group may come. Stags count among the game as well, although they come by themselves. A herd that is on its way comes as a whole. */
    private boolean room(Village v, WildDef g) {
        boolean game = g.id.equals(GAME);
        return game && v.herd > 0 || there(v, g.id) + (game ? there(v, STAGS) : 0) < most(v, g);
    }

    /**
     * Game comes in herds: two at once, if there is room for one. Nobody counts again before the player does something. Until then one more comes after every further pause,
     * in all one more than there is room for, so whoever was away for long finds more than usual.
     */
    private void herd(Village v, WildDef g) {
        come(v, g);
        if (v.herd == 0) {
            come(v, g);
            v.herd++;
        }
        v.herd = v.herd >= most(v, g) ? 0 : v.herd + 1;
    }

    /** Whoever clears trees and rocks may find an animal behind them, even if there are enough already. */
    private void startle(Village v, ThingDef cleared) {
        int chance = cleared(cleared) && v.wildSeed != 0 ? rules.growth.sum(v, "flush", false) : 0;
        if (chance > 0 && draw(v, 100) < chance) {
            for (WildDef g : def.groups) {
                if (g.id.equals(GAME)) {
                    come(v, g);
                }
            }
        }
    }

    /** One of this group, on some free tile. */
    private void come(Village v, WildDef g) {
        int era = rules.era(v);
        int all = 0;
        for (ThingDef t : def.things) {
            all += t.group.equals(g.id) && t.era <= era && era <= t.until ? lots(v, t) : 0;
        }
        List<Integer> open = openTiles(v);
        if (all == 0 || open.isEmpty()) {
            return;
        }
        int lot = draw(v, all);
        for (ThingDef t : def.things) {
            if (t.group.equals(g.id) && t.era <= era && era <= t.until) {
                lot -= lots(v, t);
                if (lot < 0) {
                    put(v, t, open.get(draw(v, open.size())));
                    return;
                }
            }
        }
    }

    private void put(Village v, ThingDef t, int tile) {
        Village.Thing fresh = new Village.Thing();
        fresh.id = v.nextId++;
        fresh.kind = t.id;
        fresh.left = t.uses;
        fresh.x = tile % content.rules.gridSize;
        fresh.y = tile / content.rules.gridSize;
        v.things.add(fresh);
    }

    /** The town has got one more piece of land: whatever has always lain there comes to light. What finds no place on it lies next to it. */
    void uncover(Village v, int plot, long at) {
        int nth = v.land.size() - content.rules.startLand.size();
        if (nth < 1 || nth > def.pieces.size() || v.wildSeed == 0) {
            return;
        }
        TreeMap<String, Integer> piece = def.pieces.get(nth - 1);
        for (Map.Entry<String, Integer> e : piece.entrySet()) {
            BuildingDef house = content.building(e.getKey());
            for (int i = 0; house != null && i < e.getValue(); i++) {
                int spot = corner(v, house.size, plot);
                if (spot >= 0) {
                    Village.Building b = new Village.Building();
                    b.id = v.nextId++;
                    b.type = house.id;
                    b.level = 1;
                    b.x = spot % content.rules.gridSize;
                    b.y = spot / content.rules.gridSize;
                    b.since = at - content.thing(house.id).rest.get(rules.era(v) - 1) * 1000L; // there is something in it from the first moment
                    v.buildings.add(b);
                }
            }
        }
        List<Integer> here = new ArrayList<>();
        List<Integer> there = new ArrayList<>();
        for (int tile : openTiles(v)) {
            boolean on = rules.plotAt(tile % content.rules.gridSize, tile / content.rules.gridSize) == plot;
            (on ? here : there).add(tile);
        }
        for (Map.Entry<String, Integer> e : piece.entrySet()) {
            ThingDef t = content.building(e.getKey()) != null ? null : content.thing(e.getKey());
            for (int i = 0; t != null && i < e.getValue(); i++) {
                boolean outside = here.isEmpty();
                List<Integer> open = outside ? there : here;
                if (open.isEmpty()) {
                    return;
                }
                int tile = open.get(draw(v, open.size()));
                put(v, t, tile);
                List<Integer> rest = new ArrayList<>();
                for (int other : open) {
                    if (other != tile) {
                        rest.add(other);
                    }
                }
                if (outside) {
                    there = rest;
                } else {
                    here = rest;
                }
            }
        }
    }

    /** Where a building of this size has room on that piece of land: its first tile, -1 if there is none. */
    private int corner(Village v, int size, int plot) {
        int across = content.rules.gridSize;
        boolean[] open = new boolean[across * across];
        for (int tile : openTiles(v)) {
            open[tile] = rules.plotAt(tile % across, tile / across) == plot;
        }
        for (int tile = 0; tile < open.length; tile++) {
            boolean fits = tile % across + size <= across && tile / across + size <= across;
            for (int i = 0; fits && i < size * size; i++) {
                fits = open[tile + i / size * across + i % size];
            }
            if (fits) {
                return tile;
            }
        }
        return -1;
    }

    /** The tiles of the town's land on which nothing stands. */
    List<Integer> openTiles(Village v) {
        int across = content.rules.gridSize;
        boolean[] taken = new boolean[across * across];
        for (Village.Building b : v.buildings) {
            BuildingDef d = content.building(b.type);
            for (int i = 0; i < d.size * d.size; i++) {
                taken[(b.y + i / d.size) * across + b.x + i % d.size] = true;
            }
        }
        for (Village.Thing t : v.things) {
            taken[t.y * across + t.x] = true;
        }
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < taken.length; i++) {
            if (!taken[i] && v.land.contains(rules.plotAt(i % across, i / across))) {
                open.add(i);
            }
        }
        return open;
    }

    /** Whatever would stand under a building now goes to the nearest free tile. */
    public void makeRoom(Village v) {
        List<Integer> open = null;
        for (Village.Thing t : v.things) {
            boolean under = false;
            for (Village.Building b : v.buildings) {
                int size = content.building(b.type).size;
                under = under || t.x >= b.x && t.y >= b.y && t.x < b.x + size && t.y < b.y + size;
            }
            if (!under) {
                continue;
            }
            if (open == null) {
                open = openTiles(v);
            }
            int best = -1;
            int nearest = Integer.MAX_VALUE;
            for (int tile : open) {
                int dx = tile % content.rules.gridSize - t.x;
                int dy = tile / content.rules.gridSize - t.y;
                if (dx * dx + dy * dy < nearest) {
                    nearest = dx * dx + dy * dy;
                    best = tile;
                }
            }
            if (best >= 0) {
                t.x = best % content.rules.gridSize;
                t.y = best / content.rules.gridSize;
                List<Integer> rest = new ArrayList<>();
                for (int tile : open) {
                    if (tile != best) {
                        rest.add(tile);
                    }
                }
                open = rest;
            }
        }
    }

    // ------------------------------------------------------------------ errands

    /** What it brings in food, gold or oil. */
    public long gain(Village v, ThingDef t) {
        return t.pays.isEmpty() ? 0 : paid(v, t, usual(v, t));
    }

    /** What the table says for this age. */
    public long usual(Village v, ThingDef t) {
        return t.amounts.get(in(v, t.amounts.size()));
    }

    /** What the visit with that number finds there: a little more or less than usual. */
    private long found(Village v, ThingDef t, long nth) {
        long usual = usual(v, t);
        long off = nth == 0 ? 0 : usual * t.varies / 100;
        return usual - off + lot(t, nth, 3, 2 * off + 1);
    }

    /**
     * A lot out of so many for the visit with that number; each question has a turn of its own, from the third on. Nothing but the number decides, so a device knows it as well as the server,
     * and nobody gets another one by waiting, or by calling somebody back and sending them again.
     */
    private long lot(ThingDef t, long nth, int turn, long lots) {
        long chance = nth * 1000 + def.things.indexOf(t);
        for (int i = 0; i < turn; i++) { // so that numbers that follow each other have nothing in common
            chance = (chance ^ (chance >>> 32)) * 6364136223846793005L + 1442695040888963407L;
        }
        return (chance >>> 33) % lots;
    }

    /** Whether it makes a difference which visit it is. */
    private static boolean differs(ThingDef t) {
        return t.varies > 0 || t.goods > 0;
    }

    /** So many visits to one of these have come home. */
    public long home(Village v, ThingDef t) {
        return v.stats.getOrDefault(counts(t) + ":" + t.id, 0L);
    }

    /** The number of the next visit to one of these: after all that have come home, and those that are under way. */
    public long nth(Village v, ThingDef t) {
        return nth(v, t, null);
    }

    /** The number with which somebody comes home who is under way. Whoever is back first has the lower one: so none is left out, and none is there twice, whoever is called back or brought home for Crowns. */
    public long nth(Village v, ThingDef t, Village.Errand e) {
        if (!differs(t)) {
            return 0;
        }
        long n = home(v, t) + 1;
        for (Village.Thing lies : v.things) {
            n += lies.kind.equals(t.id) && before(lies.errand, e) ? 1 : 0;
        }
        for (Village.Building b : v.buildings) {
            n += b.type.equals(t.id) && before(b.errand, e) ? 1 : 0;
        }
        return n;
    }

    private static boolean before(Village.Errand one, Village.Errand other) {
        return one != null && (other == null || one.endsAt < other.endsAt);
    }

    /** The trade goods that come along with the visit of that number, mostly none. The app tells nobody before that. */
    public TreeMap<String, Long> along(Village v, ThingDef t, long nth) {
        TreeMap<String, Long> all = new TreeMap<>();
        if (t.goods > 0) {
            all.put(content.depot.common.get((int) lot(t, nth, 4, content.depot.common.size())), (long) t.goods);
        } else if (lot(t, nth, 4, 1000) < chance(v, t)) {
            int least = t.least.get(in(v, t.least.size()));
            all.put(t.good, least + lot(t, nth, 5, t.more.get(in(v, t.more.size())) - least + 1));
        }
        return all;
    }

    /** What somebody has in the hand who has found so much, with everything that is added in this town. */
    public long paid(Village v, ThingDef t, long found) {
        return paid(v, t, found, null);
    }

    /** The same for a tree or a mine in its place: some wonders help what stands close to them, and some stores do. */
    public long paid(Village v, ThingDef t, long found, Village.Building b) {
        int more = rules.growth.sum(v, "yield:" + t.id, false) + placed(v, b);
        if (t.group.isEmpty() || hunted(t)) {
            more += rules.growth.sum(v, "harvest", false) + rules.growth.sum(v, t.group.isEmpty() ? "yield:gather" : "yield:game", false) + rules.growth.around(v, "yield:gather", b);
        }
        return VillageRules.portion(found, content.common(t.pays) ? 100 + more : 100);
    }

    /** A list has a value for every age, or one for all of them. */
    private int in(Village v, int size) {
        return Math.min(rules.era(v), size) - 1;
    }

    /** How long somebody is away for it. Hunting and gathering can become quicker until a second is left. */
    public long errandMs(Village v, ThingDef t) {
        return errandMs(v, t, null);
    }

    public long errandMs(Village v, ThingDef t, Village.Building b) {
        String kind = t.group.isEmpty() ? "time:gather" : hunted(t) ? "time:hunt" : "";
        int era = rules.era(v);
        long ms = (era <= t.soon.size() ? t.soon.get(era - 1) : t.seconds) * 1000L;
        return kind.isEmpty() ? ms : Math.max(1000, VillageRules.portion(ms, 100 - Math.min(100, rules.growth.sum(v, kind, false) + rules.growth.around(v, kind, b))));
    }

    /** How much of it is owed to a blessing. */
    private long blessed(Village v, ThingDef t, long nth) {
        boolean helps = t.group.isEmpty() || hunted(t);
        return helps ? VillageRules.portion(found(v, t, nth), rules.goods.sum(v, "harvest")) : 0;
    }

    public Map<String, Long> price(Village v, ThingDef t) {
        Map<String, Long> price = new TreeMap<>();
        int off = t.fee.isEmpty() ? 0 : Math.min(Growth.MOST_OFF, rules.growth.sum(v, "cost:clear", false));
        for (Map.Entry<String, Long> e : t.fee.entrySet()) {
            price.put(e.getKey(), Math.max(1, VillageRules.portion(e.getValue(), 100 - off)));
        }
        return price;
    }

    /** Everything the visit with that number brings for certain: a trade good that may come along is not in it. {@code last}: nothing of it is left afterwards. */
    public TreeMap<String, Long> brings(Village v, ThingDef t, long nth, boolean last) {
        return brings(v, t, nth, last, null);
    }

    /** The same for a tree or a mine in its place. */
    public TreeMap<String, Long> brings(Village v, ThingDef t, long nth, boolean last, Village.Building b) {
        TreeMap<String, Long> all = new TreeMap<>();
        long gain = t.pays.isEmpty() ? 0 : paid(v, t, found(v, t, nth), b);
        if (gain > 0) {
            all.put(t.pays, gain);
        }
        if (t.crowns > 0) {
            all.merge(Goods.CROWNS, t.crowns, Long::sum);
        }
        if (last) {
            for (Map.Entry<String, Long> e : t.sells.entrySet()) {
                all.merge(e.getKey(), e.getValue(), Long::sum);
            }
        }
        return all;
    }

    /** Room that its armies take in the Mercenary Camp. */
    public int armyRoom(ThingDef t) {
        return t.armies == 0 ? 0 : t.armies * content.tactic(t.army).space;
    }

    /** How long a Fruit Tree or a Gold Mine rests after a visit: in its place, or somewhere in the town. */
    public long restMs(Village v, ThingDef t, Village.Building b) {
        long ms = VillageRules.portion(t.rest.get(rules.era(v) - 1) * 1000L, 100 - Math.min(100, rules.growth.sum(v, "time:regrow", false) + rules.growth.around(v, "time:regrow", b)));
        return Math.max(REST_MS, ms);
    }

    /** When it can be visited again. */
    public long ripeAt(Village v, Village.Building b) {
        return b.since + restMs(v, content.thing(b.type), b);
    }

    /** The Fruit Trees and Gold Mines that can be visited now. */
    List<Village.Building> ripe(Village v, long now) {
        List<Village.Building> ripe = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if (content.thing(b.type) != null && b.job == null && b.errand == null && b.level > 0 && ripeAt(v, b) <= now) {
                ripe.add(b);
            }
        }
        return ripe;
    }

    /** However long they rest after a change, what was ripe before it can still be visited. */
    void stay(Village v, List<Village.Building> ripe, long now) {
        for (Village.Building b : ripe) {
            b.since = Math.min(b.since, now - restMs(v, content.thing(b.type), b));
        }
    }

    /** How often in a thousand visits a trade good comes along in this town. */
    public int chance(Village v, ThingDef t) {
        return t.good.isEmpty() ? 0 : t.chance.get(in(v, t.chance.size())) * 10 + rules.growth.tenths(v, "luck:" + t.good, false);
    }

    /** {@code building} is a Fruit Tree or a Gold Mine, or {@code x} the number of a thing on the land. A Supply Drop is opened at once. */
    String work(Village v, Action a, long now) {
        Village.Building b = a.building > 0 ? v.at(a.building) : null;
        Village.Thing t = a.building > 0 ? null : v.lying(a.x);
        ThingDef d = b != null ? content.thing(b.type) : t != null ? content.thing(t.kind) : null;
        if (d == null) {
            return a.building > 0 && b != null ? VillageRules.BAD_REQUEST : VillageRules.NOTHING_THERE;
        }
        if (d.id.equals(Emissary.DROP)) {
            return rules.emissary.open(v, t, now);
        }
        if (b != null ? b.errand != null : t.errand != null) {
            return VillageRules.BUSY;
        }
        if (b != null && (b.level == 0 || ripeAt(v, b) > now)) {
            return VillageRules.NOT_DONE;
        }
        if (content.common(d.pays) && v.amount(d.pays) >= rules.storage(v, d.pays)) {
            return VillageRules.STORAGE_FULL;
        }
        if (d.armies > 0 && rules.facilityLevel(v, CAMP) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (d.armies > 0 && rules.usedCapacity(v, CAMP) + armyRoom(d) > rules.capacity(v, CAMP)) {
            return VillageRules.CAPACITY;
        }
        if (!rules.hands(v, d.workers)) {
            return VillageRules.NO_CITIZEN;
        }
        Map<String, Long> price = price(v, d);
        String gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        Village.Errand e = new Village.Errand();
        e.startedAt = now;
        e.endsAt = now + errandMs(v, d, b);
        e.paid.putAll(price);
        if (b != null) {
            b.errand = e;
        } else {
            t.errand = e;
        }
        if (d.seconds == 0) { // nobody has to go there
            rules.settle(v, now);
        }
        return VillageRules.OK;
    }

    /** The errand of whoever has gone to that tree, that mine or that thing, by its number. Null if nobody has. */
    public Village.Errand errand(Village v, int id) {
        Village.Building b = v.at(id);
        Village.Thing t = v.lying(id);
        return b != null ? b.errand : t != null ? t.errand : null;
    }

    /**
     * {@code building} is the number of the tree, the mine or the thing. Whoever has gone there is back at once, brings nothing, and leaves everything as it was. Half of what it takes to clear something is
     * given back, however soon that is. Nobody lets go of an animal.
     */
    String cancelWork(Village v, Action a) {
        Village.Building b = v.at(a.building);
        Village.Thing t = v.lying(a.building);
        if (errand(v, a.building) == null) {
            return VillageRules.NOTHING_THERE;
        }
        ThingDef d = content.thing(b != null ? b.type : t.kind);
        if (hunted(d)) {
            return VillageRules.BAD_REQUEST;
        }
        for (Map.Entry<String, Long> e : errand(v, a.building).paid.entrySet()) {
            rules.stock(v, e.getKey(), e.getValue() / 2);
        }
        if (b != null) {
            b.errand = null;
        } else {
            t.errand = null;
        }
        return VillageRules.OK;
    }

    /** Under which name it is counted. */
    private static String counts(ThingDef t) {
        return hunted(t) ? "hunted" : cleared(t) ? "cleared" : t.group.isEmpty() ? "gathered" : "found";
    }

    private void bring(Village v, ThingDef t, Village.Errand e, boolean last, Village.Building b) {
        long nth = nth(v, t, e);
        for (Map.Entry<String, Long> got : brings(v, t, nth, last, b).entrySet()) {
            long kept = rules.stock(v, got.getKey(), got.getValue());
            v.count("got:" + got.getKey(), content.common(got.getKey()) ? kept : 0);
        }
        v.count("blessed:harvest", content.common(t.pays) ? blessed(v, t, nth) : 0);
        for (Map.Entry<String, Long> got : along(v, t, nth).entrySet()) {
            v.resources.merge(got.getKey(), got.getValue(), Long::sum);
        }
        if (t.armies > 0) {
            v.stock.merge(t.army, t.armies, Integer::sum);
        }
        v.count(counts(t), 1);
        v.count(counts(t) + ":" + t.id, hunted(t) || t.group.isEmpty() || differs(t) ? 1 : 0); // some quests ask for one kind of game, or for trees and not for mines
        v.count("cleared", t.id.startsWith(RUINS) ? 1 : 0); // they cost nothing, but they are in the way as well
    }

    // ------------------------------------------------------------------ roads

    /** What hangs together with the Town Center. */
    public static final class Paths {
        /** Tiles, row by row over the ground. */
        public TreeSet<Integer> roads = new TreeSet<>();
        /** The buildings on them. */
        public TreeSet<Integer> buildings = new TreeSet<>();
    }

    /** Roads lead on from edge to edge, beginning at the Town Center itself. A building is on the road if it touches it with an edge. */
    public Paths network(Village v) {
        List<Content.PlacedDef> there = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            Content.PlacedDef p = new Content.PlacedDef();
            p.type = b.type;
            p.x = b.x;
            p.y = b.y;
            there.add(p);
        }
        Paths found = network(there);
        Paths n = new Paths();
        n.roads = found.roads;
        for (int i : found.buildings) {
            n.buildings.add(v.buildings.get(i).id);
        }
        return n;
    }

    /** How many more hitpoints the Town Center has because of the roads that lead to it, in a town that is laid out like this. */
    public int sheltered(List<Content.PlacedDef> layout) {
        int paved = 0;
        for (Content.PlacedDef p : layout) {
            paved = p.type.equals(ROAD) ? Math.max(paved, p.level) : paved;
        }
        return sheltered(network(layout), paved);
    }

    /** The same for a town as it stands. */
    public int sheltered(Village v) {
        return sheltered(network(v), v.paved);
    }

    /** The same with roads of this level. */
    public int sheltered(Paths n, int paved) {
        return paved == 0 ? 0 : n.buildings.size() * def.roads.health.get(Math.min(paved, def.roads.health.size()) - 1);
    }

    /** The same for buildings that belong to nobody yet: here they are counted by their place in the list. */
    public Paths network(List<Content.PlacedDef> there) {
        int across = content.rules.gridSize;
        boolean[] road = new boolean[across * across];
        Content.PlacedDef core = null;
        for (Content.PlacedDef b : there) {
            if (b.type.equals(ROAD)) {
                road[b.y * across + b.x] = true;
            } else if (content.building(b.type).category.equals("core")) {
                core = b;
            }
        }
        Paths n = new Paths();
        List<Integer> open = new ArrayList<>();
        if (core != null) {
            for (int tile : around(core)) {
                if (road[tile] && n.roads.add(tile)) {
                    open.add(tile);
                }
            }
        }
        for (int i = 0; i < open.size(); i++) {
            int tile = open.get(i);
            int[] beside = {tile - 1, tile + 1, tile - across, tile + across}; // the margin has no roads, so none of these is on another row
            for (int next : beside) {
                if (road[next] && n.roads.add(next)) {
                    open.add(next);
                }
            }
        }
        for (int i = 0; i < there.size(); i++) {
            Content.PlacedDef b = there.get(i);
            BuildingDef d = content.building(b.type);
            if (d.is("wall") || d.is("trap") || d.is(YARD) || d.category.equals("core") || n.roads.isEmpty()) {
                continue;
            }
            for (int tile : around(b)) {
                if (n.roads.contains(tile)) {
                    n.buildings.add(i);
                    break;
                }
            }
        }
        return n;
    }

    /** How much more a building brings because of its place, in percent: on a road to the Town Center, and beside the store for what it makes. */
    public int placed(Village v, Village.Building b) {
        if (b == null) {
            return 0;
        }
        int road = rules.growth.sum(v, "connected:" + b.type, false);
        int store = rules.growth.sum(v, "beside:" + b.type, false);
        return (road > 0 && network(v).buildings.contains(b.id) ? road : 0) + (store > 0 && beside(v, b) ? store : 0);
    }

    private boolean beside(Village v, Village.Building b) {
        BuildingDef def = content.building(b.type);
        for (Village.Building o : v.buildings) {
            if (o.type.equals(def.beside)) {
                BuildingDef store = content.building(o.type);
                if (def.within > 0 ? Growth.reaches(store, o.x, o.y, def.within, def, b.x, b.y) : touches(def, b, store, o)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether two buildings stand edge to edge. */
    private static boolean touches(BuildingDef one, Village.Building a, BuildingDef other, Village.Building b) {
        boolean above = a.x < b.x + other.size && b.x < a.x + one.size;
        boolean level = a.y < b.y + other.size && b.y < a.y + one.size;
        return above && (a.y + one.size == b.y || b.y + other.size == a.y) || level && (a.x + one.size == b.x || b.x + other.size == a.x);
    }

    /** The tiles that touch a building with an edge. */
    private List<Integer> around(Content.PlacedDef b) {
        int across = content.rules.gridSize;
        int size = content.building(b.type).size;
        List<Integer> tiles = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            touch(tiles, across, b.x + i, b.y - 1);
            touch(tiles, across, b.x + i, b.y + size);
            touch(tiles, across, b.x - 1, b.y + i);
            touch(tiles, across, b.x + size, b.y + i);
        }
        return tiles;
    }

    private static void touch(List<Integer> tiles, int across, int x, int y) {
        if (x >= 0 && y >= 0 && x < across && y < across) {
            tiles.add(y * across + x);
        }
    }

    /** So many percent of what a lonely road brings: the more buildings lie on it, the more, and a wonder that draws travelers has to lie on it as well. */
    private int busyness(Village v, Paths n) {
        int drawn = 0;
        for (Village.Building b : v.buildings) {
            for (Content.TraitDef t : content.building(b.type).gives) {
                drawn += t.kind.equals("connected:toll") && rules.growth.complete(b) && n.buildings.contains(b.id) ? rules.growth.gives(v, t) : 0;
            }
        }
        return 100 + def.roads.each * n.buildings.size() + rules.growth.sum(v, "toll", false) + drawn + content.alliances.perk(v.allianceLevel, "toll");
    }

    /** Gold in an hour, on roads of this level, for showing. */
    public long tollRate(Village v, Paths n, int paved) {
        return VillageRules.portion(n.roads.size() * def.roads.toll.get(paved - 1), busyness(v, n));
    }

    /** As much gold as can lie on roads of this level: whole coins on every tile. */
    public long tollMost(Village v, Paths n, int paved) {
        return n.roads.size() * ((long) def.roads.most.get(paved - 1) * busyness(v, n) / 100);
    }

    /** What the travelers have left so far. Nobody pays while the roads are being paved. */
    public long tolls(Village v, Paths n, long now) {
        if (v.paving != null) {
            return v.toll;
        }
        long hundredths = (long) n.roads.size() * def.roads.toll.get(v.paved - 1) * busyness(v, n); // an hour; only what comes of it in the whole time is rounded
        long since = Math.min(1_000 * HOUR_MS, Math.max(0, now - v.tollSince)); // they are full long before
        return Math.max(v.toll, Math.min(tollMost(v, n, v.paved), v.toll + since * hundredths / (100 * HOUR_MS)));
    }

    /** Counts the toll before something changes that it depends on. */
    void book(Village v, long now) {
        v.toll = tolls(v, network(v), now);
        v.tollSince = now;
    }

    /** At least one coin for each piece of road, or nobody goes to fetch it. */
    String collect(Village v, long now) {
        Paths n = network(v);
        long ready = tolls(v, n, now);
        if (ready == 0 || ready < n.roads.size()) {
            return VillageRules.NOTHING_THERE;
        }
        long taken = rules.grant(v, "gold", ready);
        if (taken == 0) {
            return VillageRules.STORAGE_FULL;
        }
        v.toll = ready - taken;
        v.tollSince = now;
        v.count("tolls", 1);
        v.count("got:gold", taken);
        return VillageRules.OK;
    }

    private int owned(Village v, String type) {
        int n = 0;
        for (Village.Building b : v.buildings) {
            n += b.type.equals(type) ? 1 : 0;
        }
        return n;
    }

    /** What one more of these costs: some get dearer with every one the town has. Of all that makes building cheaper, a new House and new road only know what holds for every building. */
    public Map<String, Long> placePrice(Village v, BuildingDef d) {
        if (!d.id.equals(HOUSE) && !d.is(ROAD)) {
            return rules.cheaperBuilding(v, d, listed(v, d));
        }
        Map<String, Long> price = new TreeMap<>();
        for (Map.Entry<String, Long> e : listed(v, d).entrySet()) {
            price.put(e.getKey(), VillageRules.portion(e.getValue(), 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "cost:building", false))));
        }
        return price;
    }

    /** The same for a town to which nothing makes building cheaper. */
    public Map<String, Long> listPrice(Village v, BuildingDef d) {
        return listed(v, d);
    }

    private Map<String, Long> listed(Village v, BuildingDef d) {
        List<TreeMap<String, Long>> steps = def.rising.get(d.id);
        return steps == null ? d.at(1).cost : steps.get(Math.min(owned(v, d.id), steps.size() - 1));
    }

    /** All roads get better together. */
    String pave(Village v, long now) {
        BuildingDef d = content.building(ROAD);
        if (v.paving != null) {
            return VillageRules.BUSY;
        }
        if (owned(v, ROAD) == 0) {
            return VillageRules.NOTHING_THERE;
        }
        if (v.paved >= d.levels.size()) {
            return VillageRules.MAX_LEVEL;
        }
        if (d.at(v.paved + 1).era > rules.era(v)) {
            return VillageRules.ERA_REQUIRED;
        }
        if (!rules.hands(v, rules.workers(v, d, v.paved + 1))) {
            return VillageRules.NO_CITIZEN;
        }
        Map<String, Long> price = rules.buildPrice(v, d, v.paved + 1);
        String gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        book(v, now);
        v.paving = new Village.Job();
        v.paving.startedAt = now;
        v.paving.endsAt = now + rules.buildMs(v, d, v.paved + 1);
        v.paving.paid.putAll(price);
        return VillageRules.OK;
    }

    String cancelPaving(Village v, long now) {
        if (v.paving == null) {
            return VillageRules.NOTHING_THERE;
        }
        rules.regret(v, v.paving.paid, v.paving.startedAt, now);
        v.paving = null;
        v.tollSince = now;
        return VillageRules.OK;
    }
}
