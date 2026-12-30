package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.FindDef;
import com.astra.content.Content.ItemDef;
import com.astra.content.Content.MuseumDef;
import com.astra.content.Content.PieceDef;
import com.astra.content.Content.PolishDef;
import com.astra.content.Content.RareSaleDef;
import com.astra.content.Content.SaleDef;
import com.astra.content.Content.TypeDef;
import com.astra.content.Content.UnlockDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The Museum. An artifact is of one of seven types and belongs to one hall: the Main Hall, or the one that counts in a World War instead. On display in an
 * exhibit for its type it gives as many benefits as it has stars. Stars take time and Museum Resources, levels take Blueprints, and one benefit can be drawn
 * again for Crowns. Nobody can craft a Legendary artifact, and what it gives never changes; a Mythical one is a stronger version of it with one benefit more.
 * In the Showcase each of them gives a single benefit.
 */
public final class Museum {
    public static final String HOUSE = "museum";
    public static final String SHOWCASE = "showcase";
    public static final String LEGENDARY = "legendary";
    public static final String MYTHICAL = "mythical";
    public static final String FRAGMENTS = "fragments";
    public static final String BLUEPRINTS = "blueprints";
    /** The wonder that adds an exhibit to each hall and sends a chest from time to time. */
    public static final String HERMITAGE = "hermitage";
    /** Without it there are no World Wars. */
    static final String ALLIES = "alliancegate";
    /** Every artifact has so many benefits; a Mythical one has one more. */
    static final int BENEFITS = 5;
    /** The tiers of Legendary and Mythical artifacts come after the three of all others. */
    private static final int MYTHICAL_TIER = 5;
    private static final int THREE_STARS = 3;
    private static final String OIL = "oil";
    /** The day on which an artifact was last crafted for Mysterious Fragments by itself, and many at once. */
    private static final String CRAFTED_ONE = "craftDay";
    private static final String CRAFTED_MANY = "craftManyDay";
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final MuseumDef def;
    private final VillageRules rules;

    Museum(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.museum;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ what an artifact is

    /** Legendary and Mythical artifacts. */
    public boolean precious(Village.Find f) {
        return content.find(f.kind).type.equals(LEGENDARY);
    }

    public String typeOf(Village.Find f) {
        return f.mythical ? MYTHICAL : content.find(f.kind).type;
    }

    public String hallOf(Village.Find f) {
        return content.find(f.kind).hall;
    }

    public TypeDef type(String id) {
        for (TypeDef t : def.types) {
            if (t.id.equals(id)) {
                return t;
            }
        }
        return null;
    }

    /** What can be drawn for artifacts of this type in that hall; nothing if nobody can craft one. */
    private static List<String> pool(TypeDef t, String hall) {
        return hall.equals(Growth.WAR) ? t.warPool : t.homePool;
    }

    /** The benefit at this place; empty while a device does not know it yet. */
    public String benefit(Village.Find f, int at) {
        if (!precious(f)) {
            return f.traits.get(at);
        }
        FindDef d = content.find(f.kind);
        return d.hall.equals(Growth.WAR) ? d.war.get(at) : d.home.get(at);
    }

    /** From 1 to 5: the last two are those of Legendary and Mythical artifacts. */
    public int tier(Village.Find f, int at) {
        return f.mythical ? MYTHICAL_TIER : precious(f) ? MYTHICAL_TIER - 1 : f.tiers.get(at);
    }

    /** What a benefit gives, in tenths of a percent: every level adds one percent. */
    public int worth(String kind, int tier, int level) {
        return 10 * (content.benefit(kind).bases.get(tier - 1) + level - 1);
    }

    /** The last level of a benefit. */
    public int levelMost() {
        return def.levels.size() + 1;
    }

    /** The same for a benefit of an artifact at a level. */
    public int worthAt(Village.Find f, int at, int level) {
        String kind = benefit(f, at);
        return kind.isEmpty() ? 0 : worth(kind, tier(f, at), level);
    }

    /** What it gives in this town. A law adds a point to every percentage, and in the World War Hall something that was learned adds one to all that Legendary artifacts give, but not to Mythical ones. */
    public int worthIn(Village v, Village.Find f, int at, int level) {
        String kind = benefit(f, at);
        int more = kind.isEmpty() || content.benefit(kind).counted ? 0 : 10 * rules.laws.sum(v, "artifacts");
        more += precious(f) && !f.mythical && hallOf(f).equals(Growth.WAR) ? rules.growth.learned(v, "warhall") : 0;
        return worthAt(f, at, level) + more;
    }

    // ------------------------------------------------------------------ what it all adds up to

    /** Everything on display in this hall, and what is chosen in its Showcase, in percent. */
    public int sum(Village v, String kind, String hall) {
        int tenths = 0;
        for (Village.Find f : v.finds) {
            if (!f.wing.isEmpty() && f.house.equals(HOUSE) && hallOf(f).equals(hall)) {
                tenths += given(v, f, kind);
            }
        }
        return tenths / 10;
    }

    /** What an artifact on display gives of this kind, in tenths of a percent. */
    public int given(Village v, Village.Find f, String kind) {
        if (f.wing.equals(SHOWCASE)) {
            return f.pick < f.rank && benefit(f, f.pick).equals(kind) && !exhibited(v, f) ? worthIn(v, f, f.pick, f.levels.get(f.pick)) : 0;
        }
        int total = 0;
        for (int i = 0; i < f.levels.size() && i < f.rank; i++) {
            total += benefit(f, i).equals(kind) ? worthIn(v, f, i, f.levels.get(i)) : 0;
        }
        return total;
    }

    /** Whether the same artifact stands in an exhibit: then it does nothing in the Showcase. */
    public boolean exhibited(Village v, Village.Find f) {
        for (Village.Find o : v.finds) {
            if (o.kind.equals(f.kind) && o.wing.equals(hallOf(f))) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ exhibits and the Showcase

    public int level(Village v) {
        return rules.best(v, HOUSE);
    }

    /** Whether there is anything to do in this hall. World Wars are a matter for alliances. */
    public boolean opens(Village v, String hall) {
        return level(v) > 0 && (hall.equals(Growth.HOME) || rules.standing(v, ALLIES));
    }

    /** The levels of the Museum that open an exhibit for this type in that hall. */
    public List<Integer> opened(TypeDef t, String hall) {
        return hall.equals(Growth.WAR) ? t.warAt : t.homeAt;
    }

    private static int upTo(List<Integer> steps, int level) {
        int n = 0;
        for (int at : steps) {
            n += at <= level ? 1 : 0;
        }
        return n;
    }

    public int exhibits(TypeDef t, String hall, int level) {
        return upTo(opened(t, hall), level);
    }

    /** All exhibits of a hall in a Museum of that level. */
    public int exhibitsIn(String hall, int level) {
        int n = 0;
        for (TypeDef t : def.types) {
            n += exhibits(t, hall, level);
        }
        return n;
    }

    /** One more in each hall comes from the Hermitage Museum: for any type but Mythical. */
    public int extra(Village v) {
        return rules.complete(v, HERMITAGE) ? 1 : 0;
    }

    /** Places in the Showcase of each hall. */
    public int places(int level) {
        return upTo(def.showcaseAt, level);
    }

    private int displayed(Village v, String hall, String type) {
        int n = 0;
        for (Village.Find f : v.finds) {
            n += f.wing.equals(hall) && f.house.equals(HOUSE) && typeOf(f).equals(type) ? 1 : 0;
        }
        return n;
    }

    /** Artifacts on display in this hall that have no exhibit of their own type. */
    public int beyond(Village v, String hall) {
        int n = 0;
        for (TypeDef t : def.types) {
            n += Math.max(0, displayed(v, hall, t.id) - exhibits(t, hall, level(v)));
        }
        return n;
    }

    /** Whether an artifact of this type would find an exhibit in that hall. */
    public boolean free(Village v, String hall, String type) {
        return displayed(v, hall, type) < exhibits(type(type), hall, level(v)) || !type.equals(MYTHICAL) && beyond(v, hall) < extra(v);
    }

    /** How many artifacts of this hall are in the Showcase. */
    public int showing(Village v, String hall) {
        int n = 0;
        for (Village.Find f : v.finds) {
            n += f.wing.equals(SHOWCASE) && hallOf(f).equals(hall) ? 1 : 0;
        }
        return n;
    }

    /** Until a war is over nothing on display for it can be changed. */
    public boolean locked(Village v, Village.Find f, long now) {
        return v.warDay > now && !f.wing.isEmpty() && hallOf(f).equals(Growth.WAR);
    }

    /** The star of this artifact is being worked on. */
    public boolean unlocking(Village v, Village.Find f) {
        Village.Lesson l = v.lessons.get(HOUSE);
        return l != null && l.subject.equals("" + f.id);
    }

    /** An artifact about which a device knows already what it is. */
    private Village.Find mine(Village v, int id) {
        Village.Find f = v.treasure(id);
        return f == null || !f.house.equals(HOUSE) || f.kind.isEmpty() ? null : f;
    }

    /** {@code target} is the hall, or the Showcase, or empty to put it away. */
    String display(Village v, Action a, long now) {
        Village.Find f = mine(v, a.building);
        if (f == null || !(a.target.isEmpty() || a.target.equals(hallOf(f)) || a.target.equals(SHOWCASE) && precious(f))) {
            return VillageRules.BAD_REQUEST;
        }
        if (f.wing.equals(a.target)) {
            return VillageRules.ALREADY_DONE;
        }
        if (v.warDay > now && hallOf(f).equals(Growth.WAR)) {
            return VillageRules.WAR_DAY;
        }
        if (unlocking(v, f)) {
            return VillageRules.BUSY;
        }
        String gate = a.target.isEmpty() ? VillageRules.OK : place(v, f, a.target);
        if (gate.equals(VillageRules.OK)) {
            v.count("displayed", a.target.isEmpty() ? 0 : 1);
            rules.keeping(v, now, () -> f.wing = a.target);
        }
        return gate;
    }

    // ------------------------------------------------------------------ loadouts

    /** The loadout that is on display in this hall, counted from 0. */
    public int arranged(Village v, String hall) {
        return v.arranged.getOrDefault(hall, 0);
    }

    /** What a loadout keeps that is not on display now; null for one that nobody has used yet. */
    private Village.Arrangement arrangement(Village v, String hall, int number) {
        for (Village.Arrangement one : v.arrangements) {
            if (one.hall.equals(hall) && one.number == number) {
                return one;
            }
        }
        return null;
    }

    /**
     * {@code target} is the hall, {@code x} the loadout that goes on display there. What was on display is kept until that loadout
     * is wanted again. One that nobody has used yet begins with what is on display already.
     */
    String arrange(Village v, Action a, long now) {
        if (!(a.target.equals(Growth.HOME) || a.target.equals(Growth.WAR)) || a.x < 0 || a.x >= def.loadouts) {
            return VillageRules.BAD_REQUEST;
        }
        if (!opens(v, a.target)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        int was = arranged(v, a.target);
        if (was == a.x) {
            return VillageRules.ALREADY_DONE;
        }
        if (v.warDay > now && a.target.equals(Growth.WAR)) {
            return VillageRules.WAR_DAY;
        }
        Village.Arrangement kept = arrangement(v, a.target, was);
        if (kept == null) {
            kept = new Village.Arrangement();
            kept.hall = a.target;
            kept.number = was;
            v.arrangements.add(kept);
        }
        kept.artifacts.clear();
        kept.honored.clear();
        for (Village.Find f : v.finds) {
            if (f.house.equals(HOUSE) && f.wing.equals(a.target)) {
                kept.artifacts.add(f.id);
            } else if (f.house.equals(HOUSE) && f.wing.equals(SHOWCASE) && hallOf(f).equals(a.target)) {
                kept.honored.add(f.id);
            }
        }
        v.arranged.put(a.target, a.x);
        Village.Arrangement next = arrangement(v, a.target, a.x);
        if (next != null) {
            rules.keeping(v, now, () -> hang(v, next));
        }
        return VillageRules.OK;
    }

    /** What has been sold, is being worked on or finds no place any more is left out. */
    private void hang(Village v, Village.Arrangement next) {
        for (Village.Find f : v.finds) {
            if (f.house.equals(HOUSE) && !f.wing.isEmpty() && hallOf(f).equals(next.hall)) {
                f.wing = "";
            }
        }
        for (int id : next.artifacts) {
            hang(v, id, next.hall);
        }
        for (int id : next.honored) {
            hang(v, id, SHOWCASE);
        }
    }

    private void hang(Village v, int id, String where) {
        Village.Find f = mine(v, id);
        if (f != null && !unlocking(v, f) && place(v, f, where).equals(VillageRules.OK)) {
            f.wing = where;
        }
    }

    /** Whether there is a place. The Showcase takes every artifact once, and so do the exhibits for Mythical ones. */
    private String place(Village v, Village.Find f, String where) {
        boolean once = where.equals(SHOWCASE) || f.mythical;
        for (Village.Find o : v.finds) {
            if (once && o.wing.equals(where) && o.kind.equals(f.kind) && o.mythical == f.mythical) {
                return VillageRules.TWICE;
            }
        }
        if (!opens(v, hallOf(f))) {
            return VillageRules.FACILITY_REQUIRED;
        }
        boolean fits = where.equals(SHOWCASE) ? showing(v, hallOf(f)) < places(level(v)) : free(v, where, typeOf(f));
        if (!fits) {
            return VillageRules.CAPACITY;
        }
        return VillageRules.OK;
    }

    /** {@code x} is the benefit that an artifact shall give in the Showcase. */
    String pick(Village v, Action a, long now) {
        Village.Find f = mine(v, a.building);
        if (f == null || !precious(f) || a.x < 0 || a.x >= f.rank) {
            return VillageRules.BAD_REQUEST;
        }
        if (locked(v, f, now)) {
            return VillageRules.WAR_DAY;
        }
        rules.keeping(v, now, () -> f.pick = a.x);
        return VillageRules.OK;
    }

    /** What has lost its exhibit goes back into the storage. */
    void tidy(Village v) {
        for (Village.Find f : v.finds) {
            if (f.wing.equals(Growth.HOME) || f.wing.equals(Growth.WAR)) {
                boolean over = f.house.equals(HOUSE) && beyond(v, f.wing) > extra(v) && displayed(v, f.wing, typeOf(f)) > exhibits(type(typeOf(f)), f.wing, level(v));
                f.wing = over ? "" : f.wing;
            }
        }
    }

    // ------------------------------------------------------------------ crafting

    /** Artifacts that are not on display. */
    public int waiting(Village v) {
        return rules.growth.inChest(v, HOUSE);
    }

    public int storage(Village v) {
        return level(v) == 0 ? 0 : def.room + v.racks * def.roomEach + rules.growth.sum(v, "museum:spare", false);
    }

    /** What this costs once something makes the work of the Museum cheaper: "museum:gold", "museum:supplies" and so on. */
    private Map<String, Long> cheaper(Village v, Map<String, Long> price) {
        Map<String, Long> less = new TreeMap<>();
        for (Map.Entry<String, Long> e : price.entrySet()) {
            less.put(e.getKey(), Math.max(1, fewer(v, e.getKey(), e.getValue())));
        }
        return less;
    }

    private long fewer(Village v, String what, long amount) {
        return VillageRules.portion(amount, 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "museum:" + what, false)));
    }

    /** Mysterious Fragments for so many artifacts. Some have learned to need fewer for the first one of a day, and for the first time they craft many at once. */
    public long craftPrice(Village v, int count, long now) {
        boolean first = v.stats.getOrDefault(count == 1 ? CRAFTED_ONE : CRAFTED_MANY, 0L) < now / DAY_MS;
        return (count == 1 ? def.craft : def.manyCost) - (first ? rules.growth.sum(v, count == 1 ? "craft:one" : "craft:many", false) : 0);
    }

    /** The same in Crowns. */
    public int craftCrowns(int count) {
        return count == 1 ? def.craftCrowns : def.manyCrowns;
    }

    /** How often in a hundred a crafted artifact begins with one star, with two and so on. What was learned makes three stars more likely. */
    public List<Integer> starOdds(Village v) {
        List<Integer> odds = new ArrayList<>(def.starOdds);
        int luck = Math.min(odds.get(0), rules.growth.sum(v, "craft:stars", false));
        odds.set(0, odds.get(0) - luck);
        odds.set(THREE_STARS - 1, odds.get(THREE_STARS - 1) + luck);
        return odds;
    }

    /** {@code target} is what it is paid with, Mysterious Fragments or Crowns, {@code count} one or so many at once. Chance says for which hall it is. */
    String craft(Village v, Action a, long now) {
        if (!(a.target.equals(FRAGMENTS) || a.target.equals(Goods.CROWNS)) || a.count != 1 && a.count != def.many) {
            return VillageRules.BAD_REQUEST;
        }
        if (level(v) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (waiting(v) + a.count > storage(v)) {
            return VillageRules.LIMIT_REACHED;
        }
        String gate = rules.growth.payIn(v, a.target, a.target.equals(FRAGMENTS) ? craftPrice(v, a.count, now) : craftCrowns(a.count));
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (a.target.equals(FRAGMENTS)) {
            v.most(a.count == 1 ? CRAFTED_ONE : CRAFTED_MANY, now / DAY_MS);
        }
        for (int i = 0; i < a.count; i++) {
            arrive(v, "", someHall(v), 0);
        }
        v.count("unearthed", a.count);
        v.count("crafted", a.count);
        return VillageRules.OK;
    }

    /** The World War Hall gets nothing as long as nobody can use it. */
    private String someHall(Village v) {
        return v.luck != 0 && opens(v, Growth.WAR) && rules.growth.roll(v, 100) < def.warOdds ? Growth.WAR : Growth.HOME;
    }

    /** An artifact of this type comes, or any that can be crafted; with so many stars, or as chance has it. A device learns from the server which one it is. */
    private void arrive(Village v, String type, String hall, int rank) {
        Village.Find f = new Village.Find();
        f.id = v.nextId++;
        f.house = HOUSE;
        v.finds.add(f);
        if (v.luck == 0) {
            return;
        }
        String wanted = type;
        if (wanted.isEmpty()) {
            List<String> types = new ArrayList<>();
            for (TypeDef t : def.types) {
                if (!pool(t, hall).isEmpty()) {
                    types.add(t.id);
                }
            }
            wanted = types.get(rules.growth.roll(v, types.size()));
        }
        List<String> kinds = new ArrayList<>();
        for (FindDef d : content.growth.finds) {
            if (d.hall.equals(hall) && (wanted.equals(MYTHICAL) ? d.mythical : d.type.equals(wanted))) {
                kinds.add(d.id);
            }
        }
        f.kind = kinds.get(rules.growth.roll(v, kinds.size()));
        f.mythical = wanted.equals(MYTHICAL);
        f.rank = rank > 0 ? rank : rules.growth.rank(v, starOdds(v));
        for (int i = 0; i < BENEFITS + (f.mythical ? 1 : 0); i++) {
            f.levels.add(1);
            if (!precious(f)) {
                f.traits.add("");
                f.tiers.add(1);
                draw(v, f, i, def.tierOdds);
            }
        }
    }

    /** Draws the benefit at this place: one that is of use in this age, and that is not there twice already. The same one never comes again just as it was. */
    private void draw(Village v, Village.Find f, int at, List<Integer> odds) {
        List<String> open = new ArrayList<>();
        for (String kind : pool(type(typeOf(f)), hallOf(f))) {
            int others = 0;
            for (int i = 0; i < f.traits.size(); i++) {
                others += i != at && f.traits.get(i).equals(kind) ? 1 : 0;
            }
            if (others < 2 && content.benefit(kind).era <= rules.era(v)) {
                open.add(kind);
            }
        }
        int pick = rules.growth.roll(v, open.size());
        int tier = rules.growth.rank(v, odds);
        if (open.get(pick).equals(f.traits.get(at)) && f.tiers.get(at) == tier) {
            pick = (pick + 1) % open.size();
        }
        f.traits.set(at, open.get(pick));
        f.tiers.set(at, tier);
    }

    /** An artifact that has waited in the inventory. */
    String bring(Village v, ItemDef item) {
        if (level(v) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (waiting(v) >= storage(v)) {
            return VillageRules.LIMIT_REACHED;
        }
        PieceDef p = item.piece;
        Haste.take(v, item.id, 1);
        arrive(v, p.type, p.hall, p.rank);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ stars

    public UnlockDef next(Village.Find f) {
        return f.rank < f.levels.size() ? def.unlocks.get(f.rank - 1) : null;
    }

    public Map<String, Long> unlockPrice(Village v, UnlockDef u) {
        return cheaper(v, u.cost);
    }

    public long unlockMs(Village v, UnlockDef u) {
        return VillageRules.portion(u.seconds * 1000L, 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "museum:time", false)));
    }

    /** Opens the next benefit. That takes a while, only one artifact at a time can be worked on, and it cannot be on display meanwhile. */
    String unlock(Village v, Action a, long now) {
        Village.Find f = mine(v, a.building);
        if (f == null) {
            return VillageRules.BAD_REQUEST;
        }
        UnlockDef u = next(f);
        if (u == null) {
            return VillageRules.MAX_LEVEL;
        }
        if (locked(v, f, now)) {
            return VillageRules.WAR_DAY;
        }
        if (v.lessons.containsKey(HOUSE)) {
            return VillageRules.BUSY;
        }
        Map<String, Long> price = unlockPrice(v, u);
        String gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        Village.Lesson l = new Village.Lesson();
        l.subject = "" + f.id;
        l.startedAt = now;
        l.endsAt = now + unlockMs(v, u);
        l.paid.putAll(price);
        v.lessons.put(HOUSE, l);
        if (!f.wing.isEmpty()) {
            rules.keeping(v, now, () -> f.wing = "");
        }
        return VillageRules.OK;
    }

    void unlocked(Village v, Village.Lesson l) {
        for (Village.Find f : v.finds) {
            if (l.subject.equals("" + f.id)) {
                f.rank++;
                v.count("unlocked", 1);
                v.count("crafted", 1); // not when it begins: that can still be called off for nothing
            }
        }
    }

    // ------------------------------------------------------------------ levels, and other benefits

    /** What the next level of a benefit costs: Blueprints, and whatever its type asks for or, if it is a Legendary artifact, the artifact itself. */
    public Map<String, Long> levelPrice(Village v, Village.Find f, int at) {
        int level = f.levels.get(at);
        PolishDef next = def.levels.get(level - 1);
        Map<String, Long> price = new TreeMap<>();
        price.put(BLUEPRINTS, fewer(v, BLUEPRINTS, next.blueprints));
        String own = content.find(f.kind).pays;
        String pays = own.isEmpty() ? type(typeOf(f)).pays : own;
        pays = content.eras.get(rules.era(v) - 1).crown.containsKey(pays) ? pays : "gold"; // before there is any oil
        price.put(pays, fewer(v, pays, pays.equals(OIL) ? next.oil : next.plain));
        return price;
    }

    /** {@code x} is the benefit. */
    String levelUp(Village v, Action a, long now) {
        Village.Find f = mine(v, a.building);
        if (f == null || a.x < 0 || a.x >= f.rank) {
            return VillageRules.BAD_REQUEST;
        }
        if (f.levels.get(a.x) >= levelMost()) {
            return VillageRules.MAX_LEVEL;
        }
        if (locked(v, f, now)) {
            return VillageRules.WAR_DAY;
        }
        String gate = rules.pay(v, levelPrice(v, f, a.x), 1);
        if (gate.equals(VillageRules.OK)) {
            v.count("crafted", 1);
            rules.keeping(v, now, () -> f.levels.set(a.x, f.levels.get(a.x) + 1));
        }
        return gate;
    }

    /** Whether this benefit can be drawn again: always the same one of an artifact, whichever was the first. */
    public boolean rerolls(Village.Find f, int at) {
        return !precious(f) && (f.redrawn == 0 || f.redrawn == at + 1);
    }

    /** {@code x} is the benefit, open or not. It keeps its level. */
    String reroll(Village v, Action a, long now) {
        Village.Find f = mine(v, a.building);
        if (f == null || a.x < 0 || a.x >= f.levels.size() || !rerolls(f, a.x)) {
            return VillageRules.BAD_REQUEST;
        }
        if (locked(v, f, now)) {
            return VillageRules.WAR_DAY;
        }
        String gate = rules.growth.payIn(v, Goods.CROWNS, def.rerollCrowns);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        f.redrawn = a.x + 1;
        rules.keeping(v, now, () -> {
            if (v.luck == 0) {
                f.traits.set(a.x, "");
            } else {
                draw(v, f, a.x, def.rerollOdds);
            }
        });
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ selling, more room, Museum Resources

    /** What an artifact is sold for. */
    public Map<String, Long> price(Village v, Village.Find f) {
        Map<String, Long> gets = new TreeMap<>();
        long levels = 0;
        long tenths = 0; // of a point: what all its benefits give, open or not
        for (int i = 0; i < f.levels.size(); i++) {
            levels += i < f.rank ? f.levels.get(i) : 0;
            tenths += precious(f) ? worthIn(v, f, i, f.levels.get(i)) : 0;
        }
        if (precious(f)) {
            for (RareSaleDef s : def.sellsRare) {
                gets.put(s.id, s.least + (s.point * tenths + 10 * s.level * levels) / 1000);
            }
            return gets;
        }
        for (SaleDef s : def.sells) {
            gets.put(s.id, s.level * levels * s.stars.get(f.rank - 1) / 10 * (100 + rules.growth.sum(v, "sale:" + s.id, false)) / 100); // cut off twice
        }
        return gets;
    }

    /** Only what is not on display. */
    String sell(Village v, Action a) {
        Village.Find f = mine(v, a.building);
        if (f == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (!f.wing.isEmpty() || unlocking(v, f)) {
            return VillageRules.BUSY;
        }
        for (Map.Entry<String, Long> e : price(v, f).entrySet()) {
            rules.grant(v, e.getKey(), e.getValue());
        }
        v.finds.remove(f);
        v.count("sold", 1);
        return VillageRules.OK;
    }

    /** More room in the storage. */
    String extend(Village v) {
        if (level(v) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (v.racks >= def.roomMost) {
            return VillageRules.LIMIT_REACHED;
        }
        String gate = rules.growth.payIn(v, Goods.CROWNS, def.roomCrowns);
        if (gate.equals(VillageRules.OK)) {
            v.racks++;
        }
        return gate;
    }

    /** The Museum Resource Chest. {@code target} is the wonder that has sent it, or the Crowns that are paid for it; or Mysterious Fragments, which can be bought as well. */
    String chest(Village v, Action a, long now) {
        if (level(v) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (a.target.equals(FRAGMENTS)) {
            String paid = rules.growth.payIn(v, Goods.CROWNS, def.fragmentsCrowns);
            if (paid.equals(VillageRules.OK)) { // what has been bought needs no room
                v.resources.merge(FRAGMENTS, (long) def.fragments, Long::sum);
            }
            return paid;
        }
        if (def.senders.contains(a.target)) {
            if (!rules.complete(v, a.target)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.chestAt > now) {
                return VillageRules.NOT_DONE;
            }
            v.chestAt = now + chestMs(v);
        } else {
            String gate = a.target.equals(Goods.CROWNS) ? rules.growth.payIn(v, Goods.CROWNS, def.chestCrowns) : VillageRules.BAD_REQUEST;
            if (!gate.equals(VillageRules.OK)) {
                return gate;
            }
        }
        v.cargo.clear();
        if (v.luck != 0) {
            rules.goods.give(v, def.chest.get(rules.growth.roll(v, def.chest.size())), v.cargo);
        }
        return VillageRules.OK;
    }

    /** Mysterious Fragments for a battle with so many stars against a town of another age. */
    public long won(int stars, int mine, int theirs) {
        int share = theirs > mine ? def.wonAbove : theirs == mine ? 100 : theirs == mine - 1 ? def.wonBelow : 0;
        return (long) def.won.get(Math.min(stars, def.won.size() - 1)) * share / 100;
    }

    /** The wonder that sends such chests, empty if there is none. */
    public String sender(Village v) {
        for (String id : def.senders) {
            if (rules.complete(v, id)) {
                return id;
            }
        }
        return "";
    }

    /** How long a wonder takes to send the next one. */
    public long chestMs(Village v) {
        return def.chestHours * HOUR_MS * (100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "wonders:time", false))) / 100;
    }

    /** Whether there is something to do in the Museum. */
    public boolean waits(Village v, long now) {
        return level(v) > 0 && (v.amount(FRAGMENTS) >= craftPrice(v, 1, now) && waiting(v) < storage(v) || !sender(v).isEmpty() && v.chestAt <= now);
    }
}
