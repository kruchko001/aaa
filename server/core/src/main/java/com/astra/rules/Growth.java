package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.FieldDef;
import com.astra.content.Content.GainDef;
import com.astra.content.Content.GrowthDef;
import com.astra.content.Content.KindDef;
import com.astra.content.Content.LessonDef;
import com.astra.content.Content.RisingDef;
import com.astra.content.Content.SubjectDef;
import com.astra.content.Content.TraitDef;
import com.astra.content.Content.UnitDef;
import com.astra.content.Content.UnitLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Everything by which a town goes on growing: the technologies of the Library, the skills of the University, wonders and generals,
 * and what the {@link Museum}, the {@link Council} and the {@link Manufactory} add. Whatever they give is added up by {@link #sum}, one plain sum for each
 * kind. Kinds are words like "hp:soldier": what grows, and what it belongs to.
 */
public final class Growth {
    public static final String HOME = "home";
    public static final String WAR = "war";
    public static final String CASTLE = "castle";
    public static final String MANUFACTORY = "manufactory";
    public static final String LIBRARY = "library";
    public static final String UNIVERSITY = "university";
    public static final String SAPPHIRES = "sapphires";
    /** Hitpoints and damage in one. */
    static final String MIGHT = "might:";
    /** Before a kind: it counts in a world war only. */
    public static final String IN_WAR = "war:";
    private static final int IN_WAR_LETTERS = 4;
    private static final String JOINS = "joins:";
    private static final int JOINS_LETTERS = 6;
    private static final String DEFENCE = "defence";
    /** Whatever makes something faster or cheaper never takes away more than this. */
    static final int MOST_OFF = 85;
    /** What protects a single kind of building only. */
    private static final String[] PARTS = {"traps", "airdefense", "castle", "garrison", "silo", "museum", "manufactory", "parliament:cannon", "parliament:guards", VillageRules.CANNON};

    private static final long HOUR_MS = 3_600_000L;

    private final Content content;
    private final GrowthDef def;
    private final VillageRules rules;

    Growth(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.growth;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ what it all adds up to

    /** In percent, or a number of things. */
    public int sum(Village v, String kind, boolean war) {
        return tenths(v, kind, war) / 10;
    }

    /** The same in tenths, for battles: there a level of a Strike skill counts too. In a world war the artifacts and councilors of the war side count instead of those at home. */
    public int tenths(Village v, String kind, boolean war) {
        String wing = war ? WAR : HOME;
        int total = rules.museum.sum(v, kind, wing) + rules.council.sum(v, kind, wing) + rules.laws.sum(v, kind) + rules.gift(v, kind);
        total += war ? 0 : rules.goods.sum(v, kind) + ranked(v, kind); // blessings and ranks do nothing in a world war
        return 10 * total + standing(v, kind) + learned(v, kind) + (war ? learned(v, IN_WAR + kind) + 10 * (rules.laws.sum(v, IN_WAR + kind) + rules.goods.allied(v, kind)) : 0) + rules.manufactory.gives(v, kind);
    }

    /** What was learned gives, in tenths. */
    public int learned(Village v, String kind) {
        KindDef k = content.kind(kind);
        int total = 0;
        if (k != null) {
            for (GainDef g : k.taught) {
                total += given(g, v.learned.getOrDefault(g.subject, 0));
            }
        }
        return total;
    }

    /** What this level of something gives of one kind, all in all. */
    public static int risen(List<RisingDef> gives, String kind, int level) {
        for (RisingDef g : gives) {
            if (g.kind.equals(kind) && level > 0) {
                return g.levels.get(Math.min(level, g.levels.size()) - 1);
            }
        }
        return 0;
    }

    /** What so many levels of it give together, in tenths. */
    public static int given(GainDef g, int level) {
        if (g.level > 0) {
            return g.level <= level ? g.tenths : 0;
        }
        int more = g.turn == 0 ? 0 : Math.max(0, level - g.turn);
        return g.tenths * (level - more) + g.later * more;
    }

    /** What wonders give, in tenths. Some of what is learned makes that more. */
    private int standing(Village v, String kind) {
        KindDef k = content.kind(kind);
        if (k == null || k.built.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Village.Building b : v.buildings) {
            if (k.built.contains(b.type) && complete(b)) {
                for (TraitDef t : content.building(b.type).gives) {
                    if (t.kind.equals(kind)) {
                        total += t.amount + (t.more > 0 && learned(v, "wonders:" + k.side) > 0 ? t.more : 0);
                    }
                }
            }
        }
        return 10 * total;
    }

    /** Wonders are built in stages, and nothing comes of them before the last one. */
    public boolean complete(Village.Building b) {
        return b.level >= content.building(b.type).levels.size();
    }

    /** What the ranks in the seasonal leaderboards give: every rank has the bonuses of those below it as well. */
    private int ranked(Village v, String kind) {
        int total = 0;
        for (int i = 0; i < v.rank && i < content.season.ranks.size(); i++) {
            total += amountOf(content.season.ranks.get(i).gives, kind);
        }
        for (int i = 0; i < v.allianceRank && i < content.season.allianceRanks.size(); i++) {
            total += amountOf(content.season.allianceRanks.get(i).gives, kind);
        }
        return total;
    }

    static int amountOf(List<TraitDef> gives, String kind) {
        int total = 0;
        for (TraitDef t : gives) {
            total += t.kind.equals(kind) ? t.amount : 0;
        }
        return total;
    }

    /** What protects a town: frozen for a war, looked up for a raid. */
    public Shield shieldOf(Village v, boolean war) {
        Shield s = new Shield();
        for (KindDef k : def.kinds) {
            String kind = k.id.startsWith(IN_WAR) ? k.id.substring(IN_WAR_LETTERS) : k.id;
            if (k.side.equals(DEFENCE) && !s.grown.containsKey(kind)) {
                s.grown.put(kind, tenths(v, kind, war));
            }
        }
        for (String kind : PARTS) {
            if (!s.grown.containsKey(kind)) {
                s.grown.put(kind, tenths(v, kind, war));
            }
        }
        for (String kind : new ArrayList<>(s.grown.keySet())) {
            if (s.grown.get(kind) == 0) {
                s.grown.remove(kind);
            }
        }
        for (Content.WearerDef w : content.manufactory.wearers) {
            if (content.building(w.id) != null && Manufactory.laden(v, w.id)) { // some have learned to make more of two munitions than of each by itself
                s.add("strength:" + w.id, tenths(v, "munition:buildings:hp", war));
                s.add(w.role.equals("gun") ? "guns:" + w.id : "crew:damage:" + w.id, tenths(v, "munition:buildings:damage", war));
                s.add(w.role.equals("gun") ? "quick:" + w.id : "pace:" + w.id, tenths(v, "munition:buildings:quick", war));
            }
        }
        s.watch = rules.command.duties(v, war ? Command.WAR : Command.HOME);
        return s;
    }

    /** What a town has grown into for its own defence, and what its alliance adds. */
    public static final class Shield {
        /** In percent: from the alliance, or everything in a shield that an older version has frozen. */
        public int strength;
        public int guns;
        public int guard;
        public TreeMap<String, Integer> parts = new TreeMap<>();
        /** In tenths, by kind. */
        public TreeMap<String, Integer> grown = new TreeMap<>();
        /** What the drone of the town does over it; if nothing is said, what is usual. */
        public List<Command.Duty> watch = new ArrayList<>();

        public void add(String kind, int tenths) {
            if (tenths != 0) {
                grown.merge(kind, tenths, Integer::sum);
            }
        }

        /** All of one kind, in tenths. */
        public int of(String kind) {
            int plain = kind.equals("strength") ? strength : kind.equals("guns") ? guns : kind.equals("guard") ? guard : 0;
            return 10 * (plain + parts.getOrDefault(kind, 0)) + grown.getOrDefault(kind, 0);
        }

        /** What is said of a building by itself and of the groups it belongs to: "strength:tower" and "strength:shooting" together. In tenths. */
        public int about(String verb, BuildingDef def) {
            int total = 0;
            for (String word : VillageRules.wordsFor(def)) {
                total += of(verb + word);
            }
            return total;
        }

        /** How many more hitpoints a building has, in tenths. */
        public int solid(BuildingDef def) {
            boolean apart = def.id.equals("garrison") || def.is("trap"); // there the sum helps those who come out of it
            return of("strength") + about("strength:", def) + about(MIGHT, def) + (apart ? 0 : of(partOf(def)));
        }

        /** How much more damage it does, in tenths. */
        public int sharp(BuildingDef def) {
            return of("guns") + about("guns:", def) + about(MIGHT, def) + of(partOf(def));
        }
    }

    /** Which of the {@link #PARTS} speaks of this building, empty if none does. */
    static String partOf(BuildingDef def) {
        if (def.id.equals("bunker") || def.id.equals("missilesilo")) {
            return "silo";
        }
        for (String part : PARTS) {
            if (part.equals(def.id)) {
                return part;
            }
        }
        return def.is("trap") ? "traps" : "";
    }

    /** The words under which growth speaks of somebody who fights: their own, and that of their hall. */
    public static List<String> wordsFor(UnitDef u) {
        List<String> words = new ArrayList<>();
        words.add(u.id);
        words.add(u.general ? "generals" : u.commander ? "commanders" : u.facility);
        return words;
    }

    /** "hp:soldier" and "hp:barracks" together, in tenths. */
    public int total(Village v, String verb, List<String> words, boolean war) {
        int total = 0;
        boolean fights = verb.equals("hp:") || verb.equals("damage:");
        for (String word : words) {
            if (fights && (content.kind(MIGHT + word) != null || content.kind(IN_WAR + MIGHT + word) != null)) {
                total += tenths(v, MIGHT + word, war);
            }
            if (content.kind(verb + word) != null || content.kind(IN_WAR + verb + word) != null) {
                total += tenths(v, verb + word, war);
            }
        }
        return total;
    }

    // ------------------------------------------------------------------ technologies, skills and generals: one lesson at a time in each house

    /** The level of the house decides how far its lessons go. */
    public int houseEra(Village v, String house) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (b.type.equals(house) && b.level > 0) {
                best = Math.max(best, content.building(house).at(b.level).era);
            }
        }
        return best;
    }

    /** The last level. */
    public int most(String what) {
        SubjectDef s = content.subject(what);
        return s != null ? s.most : content.unit(what).levels.size();
    }

    /** The best level of this house. */
    public int houseLevel(Village v, String house) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            best = b.type.equals(house) ? Math.max(best, b.level) : best;
        }
        return best;
    }

    /** What this level costs, how long it takes and what its house must be. Generals and Commanders have it with their levels. */
    private LessonDef lesson(String what, int level) {
        SubjectDef s = content.subject(what);
        if (s != null) {
            return def.ladders.get(s.ladder).get(level - 1);
        }
        UnitLevel u = content.unit(what).at(level);
        LessonDef l = new LessonDef();
        l.house = u.researchLevel;
        l.era = u.era;
        l.cost = u.researchCost;
        l.seconds = u.researchSeconds;
        l.xp = u.xp;
        return l;
    }

    /** Nobody teaches this level: only General Upgrade Manuals bring a general to it. */
    public boolean byManuals(String what, int level) {
        return level > 1 && lesson(what, level).cost.isEmpty();
    }

    /** The age this level belongs to. */
    public int lessonEra(String what, int level) {
        return lesson(what, level).era;
    }

    /** The level its house must have. */
    public int lessonHouse(String what, int level) {
        return lesson(what, level).house;
    }

    /** Paid in Sapphires. */
    public boolean strikes(String what) {
        SubjectDef s = content.subject(what);
        return s != null && s.pays.equals(SAPPHIRES);
    }

    public Map<String, Long> lessonPrice(Village v, String what, int level) {
        SubjectDef s = content.subject(what);
        Map<String, Long> price = new TreeMap<>();
        String house = houseOf(what);
        int less = sum(v, general(what) ? "cost:generals" : "cost:" + house, false) + (s == null || s.field.isEmpty() ? 0 : sum(v, house + ":" + s.field, false));
        Map<String, Long> listed = lesson(what, level).cost;
        if (general(what) || house.equals(Command.ACADEMY)) { // what is taken off as a whole goes first, then the percentages
            listed = rules.less(v, listed, general(what) ? "generals" : "tactics");
        }
        for (Map.Entry<String, Long> e : listed.entrySet()) {
            int off = strikes(what) ? 0 : Math.min(MOST_OFF, less + (general(what) ? 0 : sum(v, house + ":" + e.getKey(), false)));
            price.put(e.getKey(), VillageRules.portion(e.getValue(), 100 - off));
        }
        return price;
    }

    public long lessonMs(Village v, String what, int level) {
        SubjectDef s = content.subject(what);
        String time = houseOf(what) + ":time";
        int off = sum(v, time, false) + (s == null || s.pays.isEmpty() ? 0 : sum(v, time + ":" + s.pays, false));
        long ms = lesson(what, level).seconds * 1000L;
        return rules.faster(v, "study", VillageRules.portion(ms, 100 - Math.min(MOST_OFF, off)));
    }

    /** How many citizens help as long as this is studied. */
    public int helpers(Village v, String what) {
        SubjectDef s = content.subject(what);
        if (s == null || s.citizens == 0) {
            return 0;
        }
        return Math.max(0, s.citizens - sum(v, "citizens:" + s.school, false) - sum(v, "citizens:" + s.school + ":" + s.pays, false));
    }

    /** All who help in the University now. */
    int busy(Village v) {
        int busy = 0;
        for (Village.Lesson l : v.lessons.values()) {
            busy += helpers(v, l.subject);
        }
        return busy;
    }

    /** The XP of everything that is known, and of what the generals have learned. */
    int xp(Village v) {
        int total = 0;
        for (Map.Entry<String, Integer> e : v.learned.entrySet()) {
            for (int n = 1; n <= Math.min(e.getValue(), most(e.getKey())); n++) {
                total += lessonXp(e.getKey(), n);
            }
        }
        for (Map.Entry<String, Village.General> e : v.generals.entrySet()) {
            for (int n = 2; n <= Math.min(e.getValue().level, most(e.getKey())); n++) {
                total += lessonXp(e.getKey(), n);
            }
        }
        return total;
    }

    /** What one level of it adds to the XP of the town. */
    public int lessonXp(String what, int level) {
        return lesson(what, level).xp;
    }

    /** One lesson at a time is taught in each of these. Commanders have one of their own beside the generals. */
    public String houseOf(String what) {
        SubjectDef s = content.subject(what);
        return s != null ? s.school : commander(what) ? Command.LESSON : CASTLE;
    }

    /** The building in which the lessons of a house are given. */
    public static String buildingOf(String house) {
        int second = house.indexOf(Haste.SECOND);
        return house.equals(Command.LESSON) ? CASTLE : second > 0 ? house.substring(0, second) : house;
    }

    public int levelOf(Village v, String what) {
        if (content.subject(what) != null) {
            return v.learned.getOrDefault(what, 0);
        }
        if (commander(what)) {
            return v.commanders.getOrDefault(what, 0);
        }
        Village.General c = v.generals.get(what);
        return c == null ? 0 : c.level;
    }

    private boolean general(String id) {
        UnitDef u = content.unit(id);
        return u != null && u.general;
    }

    private boolean commander(String id) {
        return content.commander(id) != null;
    }

    /** What stands in the way of the next lesson, OK if nothing does. Money is another matter. */
    public String lessonGate(Village v, String what) {
        return gate(v, what, levelOf(v, what) + 1);
    }

    /** Whether what comes before this has been learned far enough. */
    public boolean prepared(Village v, SubjectDef s) {
        int ready = 0;
        for (Map.Entry<String, Integer> e : s.roots.entrySet()) {
            ready += v.learned.getOrDefault(e.getKey(), 0) >= e.getValue() ? 1 : 0;
        }
        return s.any ? ready > 0 || s.roots.isEmpty() : ready == s.roots.size();
    }

    private String gate(Village v, String what, int next) {
        SubjectDef s = content.subject(what);
        if (s == null && !general(what) && !commander(what)) {
            return VillageRules.BAD_REQUEST;
        }
        if (next > most(what)) {
            return VillageRules.MAX_LEVEL;
        }
        int house = houseLevel(v, buildingOf(houseOf(what)));
        if (house == 0 || lessonHouse(what, next) > house) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (s != null) {
            FieldDef d = content.field(s.field);
            if (d != null && !d.building.isEmpty() && !rules.standing(v, d.building)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (!prepared(v, s)) {
                return VillageRules.LESSON_REQUIRED;
            }
        }
        return VillageRules.OK;
    }

    /** From now on the town knows more. */
    private void know(Village v, String what, long now) {
        rules.keeping(v, now, () -> v.learned.merge(what, 1, Integer::sum));
        for (GainDef g : content.subject(what).gives) {
            if (g.kind.startsWith(JOINS)) { // a general comes along with it
                String general = g.kind.substring(JOINS_LETTERS);
                Village.General c = v.generals.computeIfAbsent(general, k -> new Village.General());
                c.level = Math.max(c.level, g.tenths / 10);
                if (v.leader.isEmpty()) {
                    v.leader = general;
                }
            }
        }
    }

    /** {@code target} is what is learned. */
    String learn(Village v, Action a, long now) {
        String gate = lessonGate(v, a.target);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        int next = levelOf(v, a.target) + 1;
        if (byManuals(a.target, next)) { // only manuals help this one on
            return VillageRules.BAD_REQUEST;
        }
        boolean atOnce = general(a.target) && lesson(a.target, next).seconds == 0;
        String house = houseOf(a.target);
        if (v.lessons.containsKey(house) && v.desks.contains(house)) {
            house = house + Haste.SECOND;
        }
        if (!atOnce && v.lessons.containsKey(house) || busyWith(v, a.target)) {
            return VillageRules.BUSY;
        }
        if (rules.voyages.has(v, a.target)) {
            return VillageRules.GENERAL_AWAY;
        }
        int helpers = helpers(v, a.target);
        if (helpers > 0 && rules.busyCitizens(v) + helpers > rules.citizens(v)) {
            return VillageRules.NO_CITIZEN;
        }
        Map<String, Long> price = lessonPrice(v, a.target, next);
        gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (atOnce) {
            joined(v, a.target);
            return VillageRules.OK;
        }
        Village.Lesson l = new Village.Lesson();
        l.subject = a.target;
        l.startedAt = now;
        l.endsAt = now + lessonMs(v, a.target, next);
        l.paid.putAll(price);
        v.lessons.put(house, l);
        return VillageRules.OK;
    }

    /** Whether somebody is learning exactly this now. */
    boolean busyWith(Village v, String what) {
        for (Village.Lesson l : v.lessons.values()) {
            if (l.subject.equals(what)) {
                return true;
            }
        }
        return false;
    }

    String cancelLesson(Village v, Action a, long now) {
        Village.Lesson l = v.lessons.get(a.target);
        if (l == null) {
            return VillageRules.NOTHING_THERE;
        }
        v.lessons.remove(a.target);
        rules.regret(v, l.paid, l.startedAt, now);
        return VillageRules.OK;
    }

    /** Lessons that end now. */
    void finish(Village v, long now) {
        for (String house : new ArrayList<>(v.lessons.keySet())) {
            Village.Lesson l = v.lessons.get(house);
            if (l.endsAt > now) {
                continue;
            }
            v.lessons.remove(house);
            if (house.equals(Museum.HOUSE)) {
                rules.museum.unlocked(v, l);
            } else if (content.subject(l.subject) != null) {
                know(v, l.subject, l.endsAt);
                v.count(strikes(l.subject) ? "practised" : "learned", 1);
                if (buildingOf(house).equals(LIBRARY)) {
                    v.count(LIBRARY, 1);
                }
            } else if (commander(l.subject)) {
                v.commanders.merge(l.subject, 1, Integer::sum);
                v.count("commanded", 1);
            } else {
                joined(v, l.subject);
            }
        }
    }

    /** A general comes, or has reached the next level. */
    private void joined(Village v, String general) {
        v.generals.computeIfAbsent(general, k -> new Village.General()).level++;
        if (v.leader.isEmpty()) {
            v.leader = general;
        }
        v.count("drilled", 1);
    }

    /** Generals who have rested long enough. */
    void rest(Village v, long now) {
        for (Village.General c : v.generals.values()) {
            if (c.restUntil <= now) {
                c.restUntil = 0;
            }
        }
    }

    // ------------------------------------------------------------------ generals in battle

    String lead(Village v, Action a) {
        if (!v.generals.containsKey(a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        v.leader = a.target;
        return VillageRules.OK;
    }

    /** The general who rides with the next attack, or an empty text while there is none or the leader rests. */
    public String ready(Village v) {
        Village.General c = v.generals.get(v.leader);
        return c == null || c.restUntil > 0 || !trained(v, v.leader) ? "" : v.leader;
    }

    /** Generals are trained for every attack, for oil. Before a town can have an Oil Well they come without. */
    public boolean trained(Village v, String general) {
        return v.generals.get(general).trained || trainingPrice(v, general).isEmpty();
    }

    /** What the next attack of a general costs, or the next flight of the drone. Whoever would be the third or a later one is dearer. */
    public Map<String, Long> trainingPrice(Village v, String who) {
        Map<String, Long> none = new TreeMap<>();
        if (who.equals(Command.DRONES)) {
            none.put("oil", (long) content.drones.fuel.get(Math.max(1, rules.best(v, Command.DRONES)) - 1));
            return none;
        }
        if (rules.era(v) < content.building("oilwell").at(1).era) {
            return none;
        }
        int others = 0;
        for (Map.Entry<String, Village.General> e : v.generals.entrySet()) {
            others += e.getValue().trained && !e.getKey().equals(who) ? 1 : 0;
        }
        Map<String, Long> price = rules.cheaper(content.unit(who).at(v.generals.get(who).level).cost, sum(v, "castle:oil", false));
        if (others < 2) {
            return price;
        }
        Map<String, Long> dear = new TreeMap<>();
        for (Map.Entry<String, Long> e : price.entrySet()) {
            dear.put(e.getKey(), e.getValue() * content.growth.rest.thirdPrice);
        }
        return dear;
    }

    /** Pays for the next attack of a general or the next flight of the drone. */
    String train(Village v, String who, long now) {
        boolean drone = who.equals(Command.DRONES);
        Village.General g = v.generals.get(who);
        if (drone ? !rules.standing(v, Command.DRONES) : g == null) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (drone ? v.fuelled : trained(v, who)) {
            return VillageRules.NOTHING_THERE;
        }
        if (!drone && g.restUntil > now) {
            return VillageRules.BUSY;
        }
        String gate = rules.pay(v, trainingPrice(v, who), 1);
        if (gate.equals(VillageRules.OK)) {
            if (drone) {
                v.fuelled = true;
            } else {
                g.trained = true;
            }
        }
        return gate;
    }

    /** The generals who ride with the next attack: the leader, unless he rests, and as many others as somebody has learned to bring along, the best first. */
    public List<String> riders(Village v) {
        List<String> all = new ArrayList<>();
        String leader = ready(v);
        if (!leader.isEmpty()) {
            all.add(leader);
        }
        for (int more = sum(v, "most:generals", false); more > 0; more--) {
            String best = "";
            for (String id : v.generals.keySet()) {
                Village.General c = v.generals.get(id);
                boolean free = c.restUntil == 0 && !id.equals(v.leader) && !all.contains(id) && trained(v, id);
                if (free && (best.isEmpty() || c.level > v.generals.get(best).level)) {
                    best = id;
                }
            }
            if (!best.isEmpty()) {
                all.add(best);
            }
        }
        return all;
    }

    /** What a general or a commander is at this level; above the last one nothing changes. */
    public UnitLevel leaderAt(String id, int level) {
        return content.unit(id).at(Math.min(level, most(id)));
    }

    // ------------------------------------------------------------------ chance, and places for artifacts and councilors

    /** Chance is drawn from the town's own luck. The server never sends it, so a device can only guess: it shows a covered find until the answer comes. */
    int roll(Village v, int sides) {
        v.luck = v.luck * 6364136223846793005L + 1442695040888963407L;
        if (v.luck == 0) {
            v.luck = 1;
        }
        return (int) ((v.luck >>> 33) % sides);
    }

    int rank(Village v, List<Integer> odds) {
        int all = 0;
        for (int o : odds) {
            all += o;
        }
        int r = roll(v, all);
        for (int i = 0; i < odds.size(); i++) {
            r -= odds.get(i);
            if (r < 0) {
                return i + 1;
            }
        }
        return 1;
    }

    public int inChest(Village v, String house) {
        int n = 0;
        for (Village.Find f : v.finds) {
            if (f.house.equals(house) && f.wing.isEmpty()) {
                n++;
            }
        }
        return n;
    }

    /** Seats in each of the two chambers. */
    public int seats(Village v, String house) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (b.type.equals(house) && b.level > 0) {
                best = Math.max(best, content.building(house).at(b.level).seats);
            }
        }
        return best;
    }

    /** How many of them can wait without a place. */
    public int spare(Village v, String house) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (b.type.equals(house) && b.level > 0) {
                best = Math.max(best, content.building(house).at(b.level).spare);
            }
        }
        return best;
    }

    String payIn(Village v, String what, long amount) {
        TreeMap<String, Long> price = new TreeMap<>();
        price.put(what, amount);
        return rules.pay(v, price, 1);
    }

    // ------------------------------------------------------------------ wonders

    /** The wonder of this group that stands here or is being built, or null. */
    public Village.Building wonder(Village v, int group) {
        for (Village.Building b : v.buildings) {
            if (content.building(b.type).group == group) {
                return b;
            }
        }
        return null;
    }
}
