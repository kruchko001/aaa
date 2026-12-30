package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.AskDef;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.BuildingLevel;
import com.astra.content.Content.CommanderDef;
import com.astra.content.Content.FieldDef;
import com.astra.content.Content.GainDef;
import com.astra.content.Content.GrowthDef;
import com.astra.content.Content.KindDef;
import com.astra.content.Content.LessonDef;
import com.astra.content.Content.PlacedDef;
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
    public static final String PENTAGON = "pentagon";
    public static final String MANUFACTORY = "manufactory";
    public static final String LIBRARY = "library";
    public static final String UNIVERSITY = "university";
    public static final String SAPPHIRES = "sapphires";
    /** Hitpoints and damage in one. */
    static final String MIGHT = "might:";
    /** Everybody who fights but planes. */
    static final String GROUND = "ground";
    /** Before a kind: it counts in a world war only. */
    public static final String IN_WAR = "war:";
    private static final int IN_WAR_LETTERS = 4;
    private static final String JOINS = "joins:";
    private static final int JOINS_LETTERS = 6;
    private static final String DEFENCE = "defence";
    /** Whatever makes something faster or cheaper never takes away more than this. */
    static final int MOST_OFF = 85;
    /** However much holds somebody back, a fifth of the speed is left. */
    static final int SLOWEST = 80;
    /** Every building whose gun fires in this town. */
    private static final String ARMED = "armed";
    /** Before a building: what it has only on a road to the Town Center. */
    private static final String ON_ROAD = "connected:";
    static final String GUNNER = "machinegun";
    /** For every wonder so close to them, defenders come out of a building so much sooner. */
    private static final String WONDERS_RUSH = "beside:guards";
    private static final int RUSH_TILES = 10;
    private static final String INTERCEPTOR = "interceptor";
    /** Behind hp: and damage: in a shield: what those among the defenders go without who were troops of the town before. */
    static final String STAND_IN = "standin";
    static final String DECOY = "decoysoldier";
    private static final String[] FIGHTS = {"hp:", "damage:"};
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
        total += war ? 0 : ranked(v, kind); // ranks and blessings do nothing in a world war
        return 10 * total + (war ? 0 : rules.goods.tenths(v, kind)) + standing(v, kind) + learned(v, kind) + (war ? learned(v, IN_WAR + kind) + 10 * (rules.laws.sum(v, IN_WAR + kind) + rules.goods.allied(v, kind)) : 0) + rules.manufactory.gives(v, kind);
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

    /** So much of it comes from the Strike Study, in tenths. */
    private int struck(Village v, KindDef k) {
        int total = 0;
        for (GainDef g : k.taught) {
            total += strikes(g.subject) ? given(g, v.learned.getOrDefault(g.subject, 0)) : 0;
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

    /** How much of this a wonder gives. Some of what is learned makes that more. */
    public int gives(Village v, TraitDef t) {
        return t.amount + (t.more > 0 && learned(v, "wonders:" + content.kind(t.kind).side) > 0 ? t.more : 0);
    }

    /** What wonders give to the whole town, in tenths. */
    private int standing(Village v, String kind) {
        return standing(v, kind, null);
    }

    /** What wonders give to this building beside that, in percent, because it stands close to them. */
    public int around(Village v, String kind, Village.Building b) {
        return b == null ? 0 : standing(v, kind, b) / 10;
    }

    private int standing(Village v, String kind, Village.Building close) {
        KindDef k = content.kind(kind);
        if (k == null || k.built.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Village.Building b : v.buildings) {
            if (k.built.contains(b.type) && complete(b)) {
                for (TraitDef t : content.building(b.type).gives) {
                    if (t.kind.equals(kind) && (close == null ? t.near == 0 : t.near > 0 && reaches(content.building(b.type), b.x, b.y, t.near, content.building(close.type), close.x, close.y))) {
                        total += gives(v, t);
                    }
                }
            }
        }
        return 10 * total;
    }

    /** Whether a building stands within so many tiles of a wonder: what counts is the way from the middle of the wonder straight to the middle of the building, as far as its wall. In whole numbers, and in halves of a tile. */
    static boolean reaches(BuildingDef wonder, int x, int y, int tiles, BuildingDef def, int atX, int atY) {
        int dx = 2 * (atX - x) + def.size - wonder.size;
        int dy = 2 * (atY - y) + def.size - wonder.size;
        int far = Math.max(Math.abs(dx), Math.abs(dy));
        int left = far - def.size; // as large a part of the way as this is of far
        return left <= 0 || (dx * dx + dy * dy) * left * left <= 4 * tiles * tiles * far * far;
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

    /** What the best hall of this town adds to such a troop, that of its nation if there is one: hitpoints (0) or damage (1). */
    public int plus(Village v, UnitDef u, int which) {
        int level = rules.best(v, u.facility);
        if (level == 0) {
            return 0;
        }
        TreeMap<String, List<Integer>> skilled = content.building(u.facility).at(level).skilled;
        String own = u.id + ":" + v.nation;
        List<Integer> plus = skilled.containsKey(own) ? skilled.get(own) : skilled.get(u.id);
        return plus == null ? 0 : plus.get(which);
    }

    /** The hitpoints of Barracks troops that a Decoy Soldier does without, in tenths: those from lessons and from the blessing. Laws, artifacts and ranks help it like everybody else. */
    public int undecoyed(Village v, boolean war) {
        return learned(v, "hp:barracks") + (war ? 0 : rules.goods.tenths(v, "hp:barracks"));
    }

    /** What protects a town: frozen for a war, looked up for a raid. */
    public Shield shieldOf(Village v, boolean war) {
        Shield s = new Shield();
        s.gunners = v.unitLevel(GUNNER);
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
        // Whoever was a troop of the town before and stands in as a defender has learned what troops have. Only the Strike Study is for attacks alone, and what hangs in the Museum for defenders,
        // or sits in the Council for them, is not for these.
        for (String verb : FIGHTS) {
            for (KindDef k : def.kinds) {
                if (k.id.startsWith(verb)) {
                    List<String> whom = new ArrayList<>();
                    whom.add(k.id.substring(k.id.indexOf(":") + 1));
                    s.grown.put(k.id, total(v, verb, whom, war) - struck(v, k));
                }
            }
            s.add(verb + STAND_IN, -10 * (rules.museum.sum(v, "guard:" + verb + "all", war ? WAR : HOME) + rules.council.sum(v, "guard:" + verb + "all", war ? WAR : HOME)));
        }
        s.add("guard:speed:" + STAND_IN, -10 * rules.museum.sum(v, "guard:speed:all", war ? WAR : HOME)); // these are no defenders for what hangs in the Museum, but whoever sits in the Council means them too
        s.add("hp:" + DECOY, -undecoyed(v, war));
        for (KindDef k : def.kinds) { // how often they strike and how fast they walk asks nobody whether they attack, so here the Strike Study counts too
            UnitDef u = k.id.startsWith("quick:") || k.id.startsWith("speed:") ? content.unit(k.id.substring(k.id.indexOf(":") + 1)) : null;
            if (k.id.equals("quick:generals") || u != null && !u.commander && (!u.general || k.id.startsWith("quick:"))) {
                s.grown.put(k.id, tenths(v, k.id, war));
            }
        }
        KindDef sneaks = content.kind("speed:commando");
        s.add(sneaks.id, struck(v, sneaks) - learned(v, sneaks.id)); // the lesson of the Library is only for one who attacks
        for (BuildingDef hall : content.buildings) { // what the Barracks adds to its troops, for those who stand in: hitpoints and damage, not tenths
            int level = rules.best(v, hall.id);
            if (level > 0) {
                for (String id : hall.at(level).skilled.keySet()) {
                    UnitDef u = content.unit(id); // the name of a nation behind it makes it nobody's
                    if (u != null) {
                        s.add("plus:hp:" + id, plus(v, u, 0));
                        s.add("plus:damage:" + id, plus(v, u, 1));
                    }
                }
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
            UnitDef u = content.unit(w.id);
            if (u != null && !u.facility.equals("airstrip") && Manufactory.laden(v, w.id)) {
                s.add("laden:quick:" + w.id, tenths(v, "munition:troops:quick", war));
            }
            int best = content.building(w.id) == null ? 0 : Manufactory.best(v, w.id); // and more of each of level 10 or higher
            s.add("strength:" + w.id, best * tenths(v, "best:buildings:hp", war));
            s.add(w.role.equals("gun") ? "guns:" + w.id : "crew:damage:" + w.id, best * tenths(v, "best:buildings:damage", war));
        }
        for (Village.Building b : v.buildings) {
            for (TraitDef t : content.building(b.type).gives) {
                if (t.near > 0 && complete(b) && content.kind(t.kind).side.equals(DEFENCE)) {
                    s.near(b.type, t.kind, 10 * gives(v, t), t.near);
                }
            }
        }
        for (Village.Piece p : v.pieces) {
            Fit f = new Fit();
            f.type = p.on;
            f.level = content.building(p.on) == null ? 0 : Manufactory.needs(content.munition(p.kind), p.on);
            for (KindDef k : def.kinds) {
                int tenths = f.level > 1 && k.side.equals(DEFENCE) && k.worn.equals(p.on) ? rules.manufactory.gives(v, p, k) : 0;
                if (tenths != 0) {
                    f.lends.put(k.id, tenths);
                }
            }
            if (!f.lends.isEmpty()) {
                s.fits.add(f);
            }
        }
        int rushes = tenths(v, WONDERS_RUSH, war);
        for (Village.Building b : v.buildings) {
            if (rushes > 0 && content.building(b.type).category.equals("wonder") && complete(b)) {
                s.near(b.type, "pace:guards", rushes, RUSH_TILES);
            }
        }
        // planes among the defenders learn nothing from the others; only what is on display and who sits in the Council reaches their guns
        String wing = war ? WAR : HOME;
        s.add("guard:damage:" + INTERCEPTOR, 10 * (rules.museum.sum(v, "guard:damage:all", wing) + rules.council.sum(v, "guard:damage:all", wing)));
        s.watch = rules.command.duties(v, war ? Command.WAR : Command.HOME);
        s.roads = rules.land.sheltered(v);
        return s;
    }

    /** The same over one building where it stands now, with what the wonders close to it add. */
    public Shield shieldOver(Village v, Village.Building b) {
        Shield s = shieldOf(v, false);
        for (Close c : s.close) {
            for (Village.Building w : v.buildings) {
                if (w.type.equals(c.wonder) && reaches(content.building(w.type), w.x, w.y, c.tiles, content.building(b.type), b.x, b.y)) {
                    s.add(c.kind, c.tenths);
                }
            }
        }
        for (Fit f : s.fits) {
            if (f.fails(b.type, b.level)) {
                s.drop(f);
            }
        }
        if (s.of(ON_ROAD + b.type) > 0 && rules.land.network(v).buildings.contains(b.id)) {
            s.add("guns:" + b.type, s.of(ON_ROAD + b.type));
        }
        return s;
    }

    /** Whose kind the best defenders of a nation are: they come when a Blacksmith falls. */
    public String smith(String nation) {
        Content.NationDef own = content.nation(nation);
        return own == null ? "soldier" : own.special.replaces;
    }

    /** What a wonder gives to the defence of whatever stands within so many tiles of it. */
    public static final class Close {
        public String wonder;
        public String kind;
        public int tenths;
        public int tiles;
    }

    /** What a munition gives to all buildings of one kind that have the level it asks for. */
    public static final class Fit {
        public String type;
        public int level;
        /** In tenths, by kind. */
        public TreeMap<String, Integer> lends = new TreeMap<>();

        /** Whether this building is one of them, but too low. */
        public boolean fails(String what, int has) {
            return what.equals(type) && has < level;
        }
    }

    /** What a town has grown into for its own defence, and what its alliance adds. */
    public static final class Shield {
        /** In percent: from the alliance, or everything in a shield that an older version has frozen. */
        public int strength;
        public int guns;
        public int guard;
        public TreeMap<String, Integer> parts = new TreeMap<>();
        /** In tenths, by kind; only what begins with "plus:" is so many hitpoints and so much damage. */
        public TreeMap<String, Integer> grown = new TreeMap<>();
        /** What the drone of the town does over it; if nothing is said, what is usual. */
        public List<Command.Duty> watch = new ArrayList<>();
        public List<Close> close = new ArrayList<>();
        /** The hitpoints that the roads at home add to the Town Center. A War Base has no roads of its own; one that an older version has frozen does without. */
        public int roads;
        /** The part of the munitions in all this: a building that is too low for one does without it, though the best of its kind has made room for it. */
        public List<Fit> fits = new ArrayList<>();
        /** How good the Machine Gun Infantry of the town is: some of it comes out of a fallen Redoubt. 0 if nobody knows, as in a shield that an older version has frozen. */
        public int gunners;

        public void near(String wonder, String kind, int tenths, int tiles) {
            Close c = new Close();
            c.wonder = wonder;
            c.kind = kind;
            c.tenths = tenths;
            c.tiles = tiles;
            close.add(c);
        }

        /** What is over one building, if everything stands like that: this, what wonders close by add, and what those have who stand on a road to the Town Center. */
        Shield over(Content content, PlacedDef p, List<PlacedDef> town, boolean linked) {
            Shield s = this;
            if (linked && of(ON_ROAD + p.type) > 0) {
                s = copy();
                s.add("guns:" + p.type, of(ON_ROAD + p.type));
            }
            for (Close c : close) {
                for (PlacedDef w : town) {
                    if (w.type.equals(c.wonder) && reaches(content.building(w.type), w.x, w.y, c.tiles, content.building(p.type), p.x, p.y)) {
                        s = s == this ? copy() : s;
                        s.add(c.kind, c.tenths);
                    }
                }
            }
            for (Fit f : fits) {
                if (f.fails(p.type, p.level)) {
                    s = s == this ? copy() : s;
                    s.drop(f);
                }
            }
            return s;
        }

        public void drop(Fit f) {
            for (Map.Entry<String, Integer> e : f.lends.entrySet()) {
                add(e.getKey(), -e.getValue());
            }
        }

        private Shield copy() {
            Shield s = new Shield();
            s.strength = strength;
            s.guns = guns;
            s.guard = guard;
            s.parts.putAll(parts);
            s.grown.putAll(grown);
            s.watch.addAll(watch);
            s.roads = roads;
            s.gunners = gunners;
            return s;
        }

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
            int total = armed(def) ? of(verb + ARMED) : 0;
            for (String word : VillageRules.wordsFor(def)) {
                total += of(verb + word);
            }
            return total;
        }

        /** Whether it has a gun that fires in this town: that of the Parliament comes with a law, that of the Town Center with a nation. */
        private boolean armed(BuildingDef def) {
            return VillageRules.shoots(def) && (def.id.equals(Laws.PARLIAMENT) ? of("parliament:cannon") > 0 : !def.category.equals("core") || of(VillageRules.CANNON) > 0);
        }

        /** How many more hitpoints a building has, in tenths. */
        public int solid(BuildingDef def) {
            boolean apart = def.id.equals("garrison") || def.is("trap"); // there the sum helps those who come out of it
            return of("strength") + about("strength:", def) + about(MIGHT, def) + (apart ? 0 : of(partOf(def)));
        }

        /** The hitpoints that the Town Center has beside those, if the roads add so many. */
        public int sheltered(int by) {
            return by + by * of("shelter") / 1000;
        }

        /** How much slower a trap or a Bastion makes whoever comes there, in percent. */
        public int slowing(BuildingDef def, BuildingLevel lv) {
            return lv.slow == 0 ? 0 : Math.min(SLOWEST, lv.slow + about("slow:", def) / 10);
        }

        /** And how much less damage they do, in percent. */
        public int dulling(BuildingDef def, BuildingLevel lv) {
            return lv.dulls == 0 ? 0 : lv.dulls + about("dulls:", def) / 10;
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
        if (!u.kin.isEmpty()) {
            words.add(u.kin);
        }
        if (!u.facility.equals("airstrip")) {
            words.add(GROUND);
        }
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
    LessonDef lesson(String what, int level) {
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
        if (house.equals(Command.ACADEMY)) { // tactics are upgraded here, but whatever makes the Blacksmith cheaper or quicker does it for them as well
            less += sum(v, "blacksmith:cost", false);
        }
        for (Map.Entry<String, Long> e : listed.entrySet()) {
            int off = strikes(what) ? 0 : Math.min(MOST_OFF, less + (general(what) ? 0 : sum(v, house + ":" + e.getKey(), false)));
            price.put(e.getKey(), VillageRules.portion(e.getValue(), 100 - off));
        }
        return general(what) || commander(what) ? rules.made(v, lesson(what, level).cost, price, "study:materials") : price;
    }

    public long lessonMs(Village v, String what, int level) {
        SubjectDef s = content.subject(what);
        String time = houseOf(what) + ":time";
        int off = sum(v, time, false) + (s == null || s.pays.isEmpty() ? 0 : sum(v, time + ":" + s.pays, false));
        if (houseOf(what).equals(Command.ACADEMY)) {
            off += sum(v, "blacksmith:time", false);
        }
        return rules.faster(v, "study", off, lesson(what, level).seconds * 1000L);
    }

    /** How many citizens help as long as this is studied. */
    public int helpers(Village v, String what) {
        SubjectDef s = content.subject(what);
        if (s == null || s.citizens == 0) {
            return 0;
        }
        return Math.max(0, s.citizens - sum(v, "citizens:skills", false) - sum(v, "citizens:skills:" + s.pays, false));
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

    /** Whether what comes before this level has been learned far enough. */
    public boolean prepared(Village v, SubjectDef s, int level) {
        for (AskDef a : s.later) {
            if (a.level == level && v.learned.getOrDefault(a.subject, 0) < a.known) {
                return false;
            }
        }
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
            if (!prepared(v, s, next)) {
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
        if (!rules.hands(v, helpers(v, a.target))) {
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

    /** Commanders come by themselves as soon as the Castle is high enough; only what makes them better is learned. */
    public void welcome(Village v) {
        for (CommanderDef c : def.commanders) {
            if (v.commanders.getOrDefault(c.unit, 0) == 0 && lessonHouse(c.unit, 1) <= houseLevel(v, CASTLE)) {
                v.commanders.put(c.unit, 1);
                v.count("commanded", 1);
            }
        }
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

    /** Generals are trained for every attack. Before a town can have an Oil Well they come without. */
    public boolean trained(Village v, String general) {
        return v.generals.get(general).trained || rules.era(v) < content.building("oilwell").at(1).era;
    }

    /** Only whoever would ride along is trained: the leader, and as many others as somebody has learned to bring along. */
    public boolean wanted(Village v, String general) {
        int others = 0;
        for (Map.Entry<String, Village.General> e : v.generals.entrySet()) {
            boolean rides = e.getValue().trained && e.getValue().restUntil == 0;
            others += rides && !e.getKey().equals(v.leader) && !e.getKey().equals(general) ? 1 : 0;
        }
        return general.equals(v.leader) || others < sum(v, "most:generals", false);
    }

    /** What the next attack of a general costs, or the next flight of the drone. The first who rides along costs nothing, the third is dearer than the second. */
    public Map<String, Long> trainingPrice(Village v, String who) {
        Map<String, Long> none = new TreeMap<>();
        if (who.equals(Command.DRONES)) {
            long fuel = content.drones.fuel.get(Math.max(1, rules.best(v, Command.DRONES)) - 1);
            none.put("oil", VillageRules.portion(fuel, 100 - Math.min(MOST_OFF, sum(v, "drone:oil", false))));
            return none;
        }
        int others = 0;
        for (Map.Entry<String, Village.General> e : v.generals.entrySet()) {
            others += e.getValue().trained && !e.getKey().equals(who) ? 1 : 0;
        }
        others = Math.min(others, sum(v, "most:generals", false));
        if (others == 0) {
            return none;
        }
        Map<String, Long> price = rules.cheaper(content.unit(who).at(v.generals.get(who).level).cost, sum(v, "castle:oil", false));
        if (others == 1) {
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
        if (!drone && g.restUntil > now || rules.shut(v, drone ? Command.DRONES : CASTLE)) {
            return VillageRules.BUSY;
        }
        if (!drone && !wanted(v, who)) {
            return VillageRules.LIMIT_REACHED;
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
