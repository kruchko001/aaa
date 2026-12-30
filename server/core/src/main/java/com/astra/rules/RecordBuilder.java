package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.BuildingLevel;
import com.astra.content.Content.CastDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.DirectiveDef;
import com.astra.content.Content.KindDef;
import com.astra.content.Content.PlacedDef;
import com.astra.content.Content.SpecialDef;
import com.astra.content.Content.UnitDef;
import com.astra.content.Content.UnitLevel;
import com.astra.sim.BattleRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Freezes everything a battle needs. Only the server builds records; clients receive them. */
public final class RecordBuilder {
    /** What acts from outside on both sides, in percent if nothing else is said: alliances, and what a town under attack has grown into. */
    public static final class Edge {
        /** In a world war the war side of the attacker's finds and councilors counts, and blessings do not. */
        public boolean war;
        /** Against another player, or in a world war: whoever has just ended a Peace Treaty strikes harder. */
        public boolean raid;
        // for the attacker
        public int arms;
        /** The next rally can be called so many percent sooner, mercenaries are so many percent stronger, and so many percent more comes from whatever heals. */
        public int rally;
        public int mercenaryArms;
        public int healing;
        /** Troops of the attacker's coalitions. */
        public List<Host> allies = new ArrayList<>();
        // for the defender
        public Growth.Shield shield = new Growth.Shield();
        /** What the artifacts of the attacker take off the other side, see Museum. */
        TreeMap<String, Integer> foes = new TreeMap<>();
        /** Defenders come out faster, and more of them. */
        public int pace;
        public int more;
        public List<Host> hosts = new ArrayList<>();
        /** The plots that belong to the town; elsewhere attackers have a harder way. Empty if nobody knows. */
        public List<Integer> land = new ArrayList<>();

        public Edge with(Growth.Shield s) {
            shield.strength += s.strength;
            shield.guns += s.guns;
            shield.guard += s.guard;
            shield.watch = s.watch;
            s.parts.forEach((kind, amount) -> shield.parts.merge(kind, amount, Integer::sum));
            s.grown.forEach((kind, amount) -> shield.grown.merge(kind, amount, Integer::sum));
            return this;
        }

        /** What two alliances of these levels do for their members in a world war. */
        public static Edge of(Content content, int attackerLevel, int defenderLevel) {
            Content.AllianceDef a = content.alliances;
            Edge e = new Edge();
            e.war = true;
            e.raid = true;
            e.arms = a.perk(attackerLevel, "warArms");
            e.rally = a.perk(attackerLevel, "warRally");
            e.mercenaryArms = a.perk(attackerLevel, "warMercenaries");
            e.healing = a.perk(attackerLevel, "warHealing");
            e.shield.strength = a.perk(defenderLevel, "warStrength");
            e.shield.guns = e.shield.strength;
            e.shield.guard = a.perk(defenderLevel, "warGuard");
            e.pace = a.perk(defenderLevel, "warPace");
            e.more = a.perk(defenderLevel, "warMore");
            return e;
        }
    }

    private static final String CORE = "towncenter";
    /** What the flames of a commander do to whoever they hit: so many percent slower. Astra's own number. */
    private static final int MIRE = 30;
    private static final String RESISTS = "resistant_to_damage_spells";
    public static final String GENERAL = "general";
    public static final String COMMANDER = "commander";
    public static final String DONATED = "donated";

    /** Somebody who fights without being part of an army or of a building: who, how strong, and out of which building they come. */
    public static final class Host {
        /** What the battle may cost them: see BattleRecord.GuardGroup. */
        public String role = "";
        public String from = "";
        public String unit = "";
        public int level;
        public int count;
        /** Percent more hitpoints and damage. */
        public int arms;
        /** The same for one of them alone, in tenths. */
        public int hp;
        public int damage;
        public String nation = "";
    }

    /** By how much somebody is better than others of the same kind: tenths of a percent, if nothing else is said. */
    private static final class Power {
        int hp;
        int damage;
        int speed;
        int quick;
        int reach;
        int splash;
        int bonus;
        /** Tenths of a tile more. */
        int farther;
        int wider;
        /** What the Barracks adds, before anything else counts. */
        int plusHp;
        int plusDamage;
        /** In percent. */
        int coverUnits;
        int coverGuns;
        int marks;
        /** So many more ride along inside, and what makes those stronger. */
        int cargo;
        Power crew;
        /** So many others get out with them, and what makes those stronger. */
        int escort;
        Power escorts;
        /** What else munitions do, null if nothing; and whether nobody can turn or slow them. */
        BattleRecord.ExtraStat extra;
        /** Around a defending commander everybody takes so many percent less. */
        int standard;
        /** So many come when it has fallen, and so many percent less time from one time to the next when it lets others out. */
        int heirs;
        int waves;
        int room;
        boolean loyal;
        boolean steady;

        static Power of(int arms) {
            Power p = new Power();
            p.hp = 10 * arms;
            p.damage = 10 * arms;
            return p;
        }

        /** Whoever has just come out is hard to hurt for so many steps. */
        void protect(int steps) {
            if (steps > 0) {
                extra = extra == null ? new BattleRecord.ExtraStat() : extra;
                extra.safe = steps;
            }
        }
    }

    /** What a town has of the words for one kind of troops, and whether that is anything at all. */
    private final class Told {
        final Village owner;
        final List<String> words;
        final boolean war;
        boolean any;

        Told(Village owner, List<String> words, boolean war) {
            this.owner = owner;
            this.words = words;
            this.war = war;
        }

        /** In tenths. */
        int tenths(String verb) {
            int all = rules.growth.total(owner, verb, words, war);
            any |= all > 0;
            return all;
        }

        /** In percent. */
        int of(String verb) {
            return tenths(verb) / 10;
        }
    }

    /** Kinds of growth that make the other side weaker begin with this. */
    private static final String FOE = "foe:";
    private static final int FOE_LETTERS = 4;
    private static final String ATTACK = "attack";

    /** Who comes out of a building that has no guards of its own, once somebody has learned how to call them. */
    private static final Map<String, String> MILITIA = Map.ofEntries(Map.entry("towncenter", "defender"), Map.entry("barracks", "defender"), Map.entry("blacksmith", "defender"),
            Map.entry("waracademy", "stabledefender"), Map.entry("factory", "bunkerdefender"), Map.entry("mercenarycamp", "bunkerdefender"), Map.entry("stronghold", "bunkerdefender"),
            Map.entry("redoubt", "specops"), Map.entry(Laws.PARLIAMENT, "stabledefender"), Map.entry("house", "bunkerdefender"), Map.entry("caravan", "bunkerdefender"), Map.entry("castle", "bunkerdefender"), Map.entry("colosseum", "defender"), Map.entry("burjalarab", "defender"));
    private static final List<String> STARS = List.of("star:damage:1", "star:mends:2", "star:sends:3", "star:speed");
    /** A Host with this role comes only when the building has fallen. */
    public static final String AVENGER = "avenger";
    private static final String PEACEKEEPERS = "h-unitednationspeacekeeper";
    private static final String RESERVES = "stabledefender";
    /** The general whose art of war can be learned. */
    private static final String ARTIST = "suntzu";
    private static final String GUNNER = "machinegun";
    private static final String PILOT = "paratrooper";
    private static final String DECOY = "decoysoldier";
    /** One gunner comes along with up to so many defenders of a building, and one decoy with up to so many. */
    private static final int PER_GUNNER = 3;
    private static final int PER_DECOY = 5;
    /** Munitions: how far a blow scatters, how long somebody is slowed by one, how long whoever has just come is faster, and how often fury grows. */
    private static final int BURST_REACH = 1200;
    private static final int SLOWED_MS = 2000;
    private static final int DASH_MS = 5000;
    private static final int FURY_MS = 5000;
    /** Whoever a building keeps down by learned means stays slow so long. */
    private static final int SUPPRESSED_MS = 4000;
    /** Thousandths in a tenth of a tile. */
    private static final int TENTH = 100;
    /** Whatever only hits one of them by nature hits everybody within a tile once it is told to. */
    private static final int BLASTS = 1000;
    /** Nothing slows anybody by more than this, in percent. */
    private static final int SLOWEST = 80;

    /** Sources that have no walls of their own to shoot from: how far they look, and how fast they send. */
    /** In the first age a battle may last so many times as long, and nobody shows how long it has lasted. */
    private static final int UNTIMED = 5;
    /** What tactics and hired armies add to the danger, for each of their places. */
    private static final int TACTIC_DANGER = 10;
    private static final int HIRED_DANGER = 2;
    /** A plane wakes a Missile Silo sooner than its room says. */
    private static final int PLANE_DANGER = 15;
    /** They cannot see whoever sneaks. */
    private static final List<String> BLIND = List.of("catapult", "tower", "ballistatower", "snipertower", "castle", "parliament", "stronghold", "airdefense", "towncenter");

    private final Content content;
    private final VillageRules rules;

    public RecordBuilder(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    /** The other side as it stands now. Buildings on their first job are not there yet, and traps that have gone off do nothing. */
    public static List<PlacedDef> layoutOf(Village v) {
        List<PlacedDef> layout = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if (b.level > 0 && !b.sprung) {
                PlacedDef p = new PlacedDef();
                p.type = b.type;
                p.level = b.level;
                p.x = b.x;
                p.y = b.y;
                p.turn = b.turn;
                p.busy = b.job != null;
                layout.add(p);
            }
        }
        return layout;
    }

    /** The same for a Strike: traps are set again, and what is being upgraded shoots all the same. */
    public static List<PlacedDef> copyOf(Village v) {
        List<PlacedDef> layout = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if (b.level > 0) {
                PlacedDef p = new PlacedDef();
                p.type = b.type;
                p.level = b.level;
                p.x = b.x;
                p.y = b.y;
                p.turn = b.turn;
                layout.add(p);
            }
        }
        return layout;
    }

    /** What can be taken from a town. */
    public static final class Booty {
        /** It lies in the stores. */
        public Map<String, Long> stores = new TreeMap<>();
        /** It waits where it was made: by the first tile of the building, counted row by row over the ground. */
        public Map<Integer, Long> outside = new TreeMap<>();
        /** It was won in a war and is still in the Command Post. */
        public Map<String, Long> posted = new TreeMap<>();
        /** Trade goods, in the order in which they fall out of the Storehouse. */
        public List<String> goods = new ArrayList<>();
    }

    /** {@code nation} is the defender's; empty if there is none. */
    public BattleRecord build(Village attacker, List<PlacedDef> layout, String nation, Map<String, Long> loot, long seed) {
        return build(attacker, layout, nation, loot, seed, new Edge());
    }

    public BattleRecord build(Village attacker, List<PlacedDef> layout, String nation, Map<String, Long> loot, long seed, Edge edge) {
        Booty booty = new Booty();
        booty.stores.putAll(loot);
        return build(attacker, layout, nation, booty, seed, edge);
    }

    public BattleRecord build(Village attacker, List<PlacedDef> layout, String nation, Booty booty, long seed, Edge edge) {
        BattleRecord r = new BattleRecord();
        r.contentVersion = content.version;
        r.seed = Long.toString(seed);
        r.gridSize = content.rules.gridSize;
        r.tickMs = content.rules.tickMs;
        r.untimed = rules.era(attacker) == 1;
        r.maxTicks = (r.untimed ? UNTIMED : 1) * content.rules.battleTicks + ticks(attacker, "battle:time", edge.war);
        r.deployGap = content.rules.deployGap;
        r.wallCost = content.rules.wallCost;
        r.climbCost = content.rules.climbCost;
        r.wallRanged = content.rules.wallRanged;
        r.wallMelee = content.rules.wallMelee;
        r.wallLeast = content.rules.wallLeast;
        r.wallMost = content.rules.wallMost;
        r.starShares = content.rules.starShares.stream().mapToInt(Integer::intValue).toArray();
        r.quickTicks = more(ticks(content.rules.quickSeconds * 1000), rules.growth.tenths(attacker, "battle:quicker", edge.war)) + ticks(attacker, "battle:quick", edge.war);
        r.rallyPause = ticks((content.rules.rallySeconds - rules.gift(attacker, VillageRules.SOONER) - rules.growth.sum(attacker, "rally:seconds", edge.war)) * 1000);
        int stays = rules.gift(attacker, VillageRules.STAYS);
        int longer = rules.growth.tenths(attacker, "rally:longer", edge.war);
        r.rallyFor = ticks(more(content.rules.rallyMs, longer));
        r.ultraFor = ticks(more(content.rules.ultraMs, longer));
        r.ultraSpeed = content.rules.ultraSpeed + rules.growth.sum(attacker, "rally:speed", edge.war);
        r.ultraCover = content.rules.ultraCover;
        r.ultraDamage = content.rules.ultraDamage;
        r.ultraRate = content.rules.ultraRate;
        r.disarms = rules.growth.sum(attacker, "disarms", edge.war) > 0;
        r.stellar = STARS.stream().anyMatch(kind -> rules.growth.sum(attacker, kind, edge.war) > 0);
        r.rallyStays = stays == 0 ? 0 : ticks(stays * 1000);
        r.rallySpeed = content.rules.rallySpeed + rules.growth.sum(attacker, "rally:speed", edge.war);
        r.markTicks = less(more(ticks(content.rules.markSeconds * 1000), rules.growth.tenths(attacker, "scan:time", edge.war)), edge.shield.of("foe:scan"));
        r.mendTicks = ticks(1000);
        r.furyTicks = ticks(FURY_MS);
        r.attackerNation = attacker.nation;
        r.defenderNation = nation;
        for (KindDef k : content.growth.kinds) {
            if (k.id.startsWith(FOE) && k.side.equals(ATTACK)) {
                edge.foes.put(k.id.substring(FOE_LETTERS), rules.growth.sum(attacker, k.id, edge.war));
            }
        }
        int arms = edge.arms + (edge.war ? rules.laws.sum(attacker, "warArms") : 0);
        int calls = rules.growth.sum(attacker, "rally", edge.war);
        int sooner = 0;
        for (Command.Levy one : rules.command.army(attacker)) {
            UnitDef u = content.unit(one.item);
            if (u == null) {
                r.tactics.add(tactic(r, content.tactic(one.item), attacker, arms, edge));
                continue;
            }
            int level = u.general ? attacker.generals.get(u.id).level : u.commander ? attacker.commanders.get(u.id) : attacker.unitLevel(u.id);
            Power power = power(u, attacker, edge, arms, "");
            int stat = enlist(r, u, level, attacker.nation, power, edge, one.count, false, one.detachment);
            Village.Detachment d = one.detachment == 0 ? null : rules.command.detachment(attacker, attacker.loadout, one.detachment - 1);
            int rank = d == null ? 0 : attacker.commanders.getOrDefault(d.leader, 0);
            if (d != null) { // what is said of its troops holds without a commander as well
                follow(r, stat, d.leader, rank, new Lead(rules.growth, attacker, one.detachment, edge.war));
                sooner = Math.max(sooner, rules.command.buff(d.leader, rank, "detachment:rallysooner"));
            }
            bonds(r, stat, u, attacker, one.detachment, d != null && d.leader.equals(u.id), edge);
        }
        lend(r, layoutEra(layout), attacker, edge);
        r.rallyPause = Math.max(1, percent(r.rallyPause - (sooner == 0 ? 0 : ticks(1000 * sooner)), left(calls + edge.rally)));
        for (Village.Guest g : attacker.guests) { // they fight as they were taught at home
            UnitDef u = content.unit(g.unit);
            Power power = Power.of(arms);
            power.damage += u.heals ? 10 * edge.healing : 0;
            enlist(r, u, g.level, "", power, edge, g.count, true, 0);
            r.army.get(r.army.size() - 1).from = g.from;
        }
        for (Host h : edge.allies) {
            enlist(r, content.unit(h.unit), h.level, "", power(h, arms), edge, h.count, true, 0);
        }
        List<Integer> roads = new ArrayList<>();
        for (PlacedDef p : layout) { // roads are there to be seen; trees and mines have nothing to do with a battle
            BuildingDef def = content.building(p.type);
            if (def.is(Land.ROAD)) {
                roads.add(p.y * r.gridSize + p.x);
                r.paved = p.level;
            } else if (!def.is(Land.YARD)) {
                r.structures.add(structure(r, p, r.structures.size() + 1, edge));
            }
        }
        if (!edge.land.isEmpty()) {
            r.land = edge.land.stream().mapToInt(Integer::intValue).toArray();
            r.plot = content.rules.plotSize;
            r.margin = content.rules.margin;
        }
        for (Host h : edge.hosts) { // whoever a coalition sends does not live here
            if (h.from.equals(Goods.EMBASSY)) {
                BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
                g.stat = weakened(r, content.unit(h.unit), h.level, h.nation, power(h, 0), 0, frail(edge));
                g.count = h.count;
                r.rescuers.add(g);
            }
        }
        r.roads = roads.stream().mapToInt(Integer::intValue).toArray();
        int sheltered = rules.land.sheltered(layout);
        for (BattleRecord.StructureStat s : r.structures) {
            s.hp += content.building(s.type).category.equals("core") ? sheltered : 0;
        }
        List<Command.Duty> taken = rules.command.duties(attacker, Command.AWAY);
        int factory = rules.best(attacker, Command.DRONES);
        if (factory > 0 && attacker.fuelled && !taken.isEmpty()) {
            r.drones.add(drone(attacker, factory, taken, edge.war));
        }
        watchOver(r, edge.shield);
        spreadLoot(r, booty.stores);
        for (BattleRecord.StructureStat s : r.structures) {
            String made = content.building(s.type).at(s.level).produces;
            for (int k = 0; k < content.resources.size(); k++) {
                s.loot[k] += content.resources.get(k).id.equals(made) ? booty.outside.getOrDefault(s.y * r.gridSize + s.x, 0L) : 0;
                s.loot[k] += s.type.equals(WarBase.POST) ? booty.posted.getOrDefault(content.resources.get(k).id, 0L) : 0;
            }
            if (s.type.equals(Depot.STOREHOUSE)) {
                s.wares = booty.goods.size();
                r.wares.addAll(booty.goods);
            }
        }
        casts(r, attacker, edge);
        return r;
    }

    /** What some laws and coalitions of the attacker do in the middle of a battle for this one of his army, and for whoever rides along. */
    private void bonds(BattleRecord r, int stat, UnitDef u, Village v, int detachment, boolean leads, Edge edge) {
        Content.BondsDef b = content.rules.bonds;
        boolean war = edge.war;
        java.util.function.ToIntFunction<String> has = kind -> rules.growth.sum(v, kind, war);
        BattleRecord.ExtraStat e = new BattleRecord.ExtraStat();
        if (detachment > 0) {
            e.lastMends = has.applyAsInt("last:mends:" + detachment);
            e.lastDamage = has.applyAsInt("last:damage:" + detachment);
            e.lastRate = has.applyAsInt("last:quick:" + detachment);
            e.lastFor = e.lastMends + e.lastDamage + e.lastRate == 0 ? 0 : ticks(b.lastMs);
            e.rallyMends = has.applyAsInt("rallied:mends:" + detachment);
            e.rallyMendsFor = e.rallyMends == 0 ? 0 : ticks(b.lastMs);
            e.ralliedDamage = has.applyAsInt("rallied:damage:" + detachment);
            e.ralliedTiles = TENTH * rules.growth.tenths(v, "rallied:tiles:" + detachment, war);
            if (leads) {
                e.starDamage = has.applyAsInt("star:damage:" + detachment);
                e.starMends = has.applyAsInt("star:mends:" + detachment);
                e.starCount = has.applyAsInt("star:sends:" + detachment);
            }
        } else if (!u.flies) {
            e.starDash = has.applyAsInt("star:speed");
            e.starDashFor = e.starDash == 0 ? 0 : ticks(b.starMs);
        }
        if (!u.flies && has.applyAsInt("ward") > 0) {
            e.wardEvery = ticks(b.wardMs);
            e.wardMost = b.wardMost;
        }
        if (has.applyAsInt("pack") > 0) {
            e.pack = b.pack;
            e.packReach = b.packReach;
            e.packMost = b.packMost;
        }
        if (has.applyAsInt("grudge") > 0) {
            e.grudge = b.grudge;
            e.grudgeMost = b.grudgeMost;
        }
        if (has.applyAsInt("prize") > 0) {
            e.prize = b.prize;
            e.prizeGuns = b.prizeGuns;
            e.prizeMost = b.prizeMost;
        }
        if (u.commander) {
            e.standardDamage = has.applyAsInt("standard:damage");
            e.standardReach = e.standardDamage == 0 ? 0 : b.standardReach;
        }
        int faster = detachment > 0 || u.flies ? 0 : rules.growth.tenths(v, "speed:loose", war);
        boolean any = e.lastFor + e.rallyMends + e.ralliedDamage + e.ralliedTiles + e.starDamage + e.starMends + e.starCount + e.starDash + e.wardEvery + e.pack + e.grudge + e.prize + e.standardReach > 0;
        if (!any && faster == 0) {
            return;
        }
        if (e.starCount > 0) {
            UnitDef who = content.unit(b.starUnit);
            e.starStat = add(r, who, Math.max(1, v.unitLevel(who.id)), v.nation, power(who, v, edge, edge.arms, ""), edge);
        }
        for (int i : party(r, stat)) { // whoever rides along belongs to it
            BattleRecord.UnitStat s = r.unitStats.get(i);
            s.speed = more(s.speed, faster);
            if (any) {
                bind(s, e, i == stat);
            }
        }
    }

    /** Puts what laws and coalitions do on top of what munitions do. */
    private static void bind(BattleRecord.UnitStat s, BattleRecord.ExtraStat e, boolean self) {
        s.extra = s.extra == null ? new BattleRecord.ExtraStat() : s.extra;
        s.extra.lastMends = e.lastMends;
        s.extra.lastDamage = e.lastDamage;
        s.extra.lastRate = e.lastRate;
        s.extra.lastFor = e.lastFor;
        s.extra.rallyMends = e.rallyMends;
        s.extra.rallyMendsFor = e.rallyMendsFor;
        s.extra.ralliedDamage += e.ralliedDamage;
        s.extra.ralliedTiles += e.ralliedTiles;
        s.extra.starDash = e.starDash;
        s.extra.starDashFor = e.starDashFor;
        s.extra.wardEvery = e.wardEvery;
        s.extra.wardMost = e.wardMost;
        s.extra.pack = e.pack;
        s.extra.packReach = e.packReach;
        s.extra.packMost = e.packMost;
        s.extra.grudge = e.grudge;
        s.extra.grudgeMost = e.grudgeMost;
        s.extra.prize = e.prize;
        s.extra.prizeGuns = e.prizeGuns;
        s.extra.prizeMost = e.prizeMost;
        if (self) {
            s.extra.starDamage = e.starDamage;
            s.extra.starMends = e.starMends;
            s.extra.starStat = e.starStat;
            s.extra.starCount = e.starCount;
            s.extra.standardReach = e.standardReach;
            s.extra.standardDamage = e.standardDamage;
            s.extra.standardCover = e.standardCover;
        }
    }

    /** The age of a town, told by its Town Center. */
    private int layoutEra(List<PlacedDef> layout) {
        int era = 1;
        for (PlacedDef p : layout) {
            BuildingDef def = content.building(p.type);
            era = def.category.equals("core") ? Math.max(era, def.at(p.level).era) : era;
        }
        return era;
    }

    /** What the wonders of the attacker lend to every battle, once; and whoever comes out of the woods to help. */
    private void lend(BattleRecord r, int era, Village attacker, Edge edge) {
        r.era = era;
        for (BuildingDef def : content.buildings) {
            if (!def.power.isEmpty() && rules.complete(attacker, def.id)) {
                r.tactics.add(tactic(r, content.tactic(def.power), attacker, edge.arms, edge));
            }
        }
        int raiders = rules.growth.sum(attacker, "raiders", edge.war);
        if (raiders > 0) {
            UnitDef u = content.unit(content.rules.bonds.raiderUnit);
            r.raiders = add(r, u, Math.max(1, attacker.unitLevel(u.id)), attacker.nation, power(u, attacker, edge, edge.arms, ""), edge);
            r.raidersCount = raiders;
        }
    }

    /** Adds a unit with its values, and whomever it carries right behind it. Returns its number. */
    private int add(BattleRecord r, UnitDef u, int level, String nation, Power power, Edge edge) {
        BattleRecord.UnitStat s = unitStat(u, level, nation, power, edge);
        int number = r.unitStats.size();
        r.unitStats.add(s);
        if (!u.cargo.isEmpty() || power.cargo > 0) {
            UnitDef inside = content.unit(cargoOf(u));
            s.cargo = add(r, inside, within(inside, u, level), nation, power.crew == null ? power : power.crew, edge);
            s.cargoCount = u.cargoCount + power.cargo;
            s.stays = u.cargo.isEmpty();
        }
        if (!u.lets.isEmpty()) {
            s.lets = add(r, content.unit(u.lets), u.letsAt(level), nation, power.crew == null ? power : power.crew, edge);
            s.wave = u.wave;
            s.waveMost = u.waveMost + power.room;
            s.waveFirst = u.waveFirstAt(level) == 0 ? 0 : ticks(u.waveFirstAt(level));
            s.waveEvery = beat(u.waveMs, left(power.waves));
            s.waveReach = u.waveReach;
        }
        if (power.heirs > 0) {
            UnitDef heir = content.unit(content.rules.bonds.heirUnit);
            s.extra.heir = add(r, heir, heir.top(u.at(level).era), nation, new Power(), edge);
            s.extra.heirs = power.heirs;
        }
        if (power.escort > 0) {
            UnitDef gunner = content.unit(GUNNER);
            s.extra.escort = add(r, gunner, within(gunner, u, level), nation, power.escorts, edge);
            s.extra.escortCount = power.escort;
        }
        return number;
    }

    /** Whoever rides along has as many levels as what carries him, or is as good as others in the age of its level. */
    private static int within(UnitDef inside, UnitDef u, int level) {
        return inside.levels.size() == u.levels.size() ? level : inside.top(u.at(level).era);
    }

    /** Somebody, whoever rides along with him, and whoever he lets out again and again. */
    private static List<Integer> party(BattleRecord r, int stat) {
        List<Integer> all = new ArrayList<>(List.of(stat));
        for (int i = 0; i < all.size(); i++) {
            BattleRecord.UnitStat s = r.unitStats.get(all.get(i));
            for (int other : new int[] {s.cargo, s.lets}) {
                if (other >= 0 && !all.contains(other)) {
                    all.add(other);
                }
            }
        }
        return all;
    }

    /** Who rides along, or, if nobody does, who gets out of the wreck once somebody has learned how. */
    private static String cargoOf(UnitDef u) {
        return !u.cargo.isEmpty() ? u.cargo : u.flies ? PILOT : GUNNER;
    }

    private int enlist(BattleRecord r, UnitDef u, int level, String nation, Power power, Edge edge, int count, boolean guest, int detachment) {
        BattleRecord.ArmySlot slot = new BattleRecord.ArmySlot();
        slot.stat = add(r, u, level, nation, power, edge);
        slot.count = count;
        slot.guest = guest;
        slot.detachment = detachment;
        r.army.add(slot);
        return slot.stat;
    }

    /** What a commander does for whoever is in the detachment, and alone, with what the town has learned about detachments in tenths. A factor of its own. */
    private void follow(BattleRecord r, int stat, String leader, int rank, Lead more) {
        for (int i : party(r, stat)) { // whoever rides along belongs to it
            BattleRecord.UnitStat s = r.unitStats.get(i);
            boolean self = s.type.equals(leader);
            s.hp = more(s.hp, 10 * buff(leader, rank, self, "hp") + more.hp + (self ? more.ownHp : 0));
            s.damage = more(s.damage, 10 * buff(leader, rank, self, "damage") + more.damage + (self ? more.ownDamage : 0));
            s.period = Math.max(100, s.period * 1000 / (1000 + 10 * buff(leader, rank, self, "rate") + more.quick));
            s.speed = percent(s.speed, 100 + buff(leader, rank, self, "speed"));
            s.coverUnits += buff(leader, rank, self, "coverunits");
            s.coverGuns += buff(leader, rank, self, "coverguns");
            s.steady |= buff(leader, rank, self, "steady") > 0;
            s.range += self ? 1000 * buff(leader, rank, true, "reach") : 0;
            if (self && buff(leader, rank, true, "mire") > 0) {
                s.extra = s.extra == null ? new BattleRecord.ExtraStat() : s.extra;
                s.extra.slows = Math.max(s.extra.slows, MIRE);
                s.extra.slowsFor = ticks(SLOWED_MS);
            }
        }
    }

    /** What a town has learned, and its alliance has decided, about this detachment and whoever leads it, in tenths. Who defends has none of it. */
    private static final class Lead {
        private int hp;
        private int damage;
        private int quick;
        private int ownHp;
        private int ownDamage;

        Lead() {}

        Lead(Growth growth, Village owner, int number, boolean war) {
            hp = growth.tenths(owner, "hp:detachment", war) + growth.tenths(owner, "hp:detachment:" + number, war);
            damage = growth.tenths(owner, "damage:detachment", war) + growth.tenths(owner, "damage:detachment:" + number, war);
            quick = growth.tenths(owner, "quick:detachment:" + number, war);
            ownHp = growth.tenths(owner, "hp:leader:" + number, war);
            ownDamage = growth.tenths(owner, "damage:leader:" + number, war);
        }
    }

    private int buff(String leader, int rank, boolean self, String kind) {
        return rules.command.buff(leader, rank, "detachment:" + kind) + (self ? rules.command.buff(leader, rank, "own:" + kind) : 0);
    }

    // ------------------------------------------------------------------ drones

    private BattleRecord.DroneStat drone(Village attacker, int level, List<Command.Duty> duties, boolean war) {
        BattleRecord.DroneStat d = drone(0, level, duties);
        d.radius = more(d.radius, rules.growth.tenths(attacker, "drone:reach", war)) + TENTH * rules.growth.tenths(attacker, "drone:tiles", war);
        d.speed = more(d.speed, rules.growth.tenths(attacker, "drone:speed", war));
        d.gap = less(d.gap, rules.growth.tenths(attacker, "drone:gap", war));
        return d;
    }

    private BattleRecord.DroneStat drone(int side, int level, List<Command.Duty> duties) {
        Content.DronesDef def = content.drones;
        List<Integer> radii = side == 0 ? def.radius : def.watchRadius;
        BattleRecord.DroneStat d = new BattleRecord.DroneStat();
        d.side = side;
        d.level = level;
        d.radius = radii.get(Math.min(level, radii.size()) - 1);
        d.speed = (side == 0 ? def.speed : def.watchSpeed) * content.rules.tickMs / 1000;
        d.pause = ticks(def.pauses.get(Math.min(level, def.pauses.size()) - 1) * 1000);
        d.rest = ticks(def.restSeconds * 1000);
        d.gap = ticks(def.gapMs);
        for (Command.Duty one : duties) {
            DirectiveDef o = content.directive(one.directive);
            Content.DirectiveLevel l = o.at(one.level);
            BattleRecord.DirectiveStat s = new BattleRecord.DirectiveStat();
            s.type = o.id;
            s.level = one.level;
            s.on = o.on;
            s.only = o.only;
            s.lasts = ticks(l.lastsMs);
            s.damage = l.damage;
            s.rate = l.rate;
            s.speed = l.speed;
            s.reach = l.reach;
            s.heal = l.heal;
            s.weaken = l.weaken;
            s.hide = l.hide;
            s.cap = l.cap;
            s.thorns = l.thorns;
            s.mends = l.mends;
            s.least = l.leastMs == 0 ? 0 : beat(l.leastMs, 100);
            s.steady = l.steady;
            s.locks = l.locks;
            s.guarded = l.guarded;
            s.sees = l.sees;
            s.converts = l.turns;
            s.converted = l.turned;
            s.tiles = l.tiles;
            s.every = l.everyMs == 0 ? 0 : ticks(l.everyMs);
            d.directives.add(s);
        }
        return d;
    }

    /** The town's own drone flies between its factory and the Town Center. */
    private void watchOver(BattleRecord r, Growth.Shield shield) {
        List<Command.Duty> duties = shield.watch;
        BattleRecord.StructureStat house = null;
        BattleRecord.StructureStat core = null;
        for (BattleRecord.StructureStat s : r.structures) {
            house = s.type.equals(Command.DRONES) ? s : house;
            core = s.kind.equals("core") ? s : core;
        }
        if (house == null) {
            return;
        }
        BattleRecord.StructureStat goal = core == null ? house : core;
        BattleRecord.DroneStat d = drone(1, house.level, duties.isEmpty() ? rules.command.usual(house.level) : duties);
        d.radius = more(d.radius, shield.of("drone:watch")) + TENTH * shield.of("drone:watchtiles");
        d.house = house.id;
        d.fromX = house.x * 1000 + house.size * 500;
        d.fromY = house.y * 1000 + house.size * 500;
        d.toX = goal.x * 1000 + goal.size * 500;
        d.toY = goal.y * 1000 + goal.size * 500;
        r.drones.add(d);
    }

    private BattleRecord.StructureStat structure(BattleRecord r, PlacedDef p, int id, Edge edge) {
        BuildingDef def = content.building(p.type);
        BuildingLevel lv = def.at(p.level);
        Growth.Shield shield = edge.shield;
        int part = shield.of(Growth.partOf(def));
        BattleRecord.StructureStat s = new BattleRecord.StructureStat();
        s.id = id;
        s.type = p.type;
        s.level = p.level;
        s.kind = def.tags.isEmpty() ? "other" : def.tags.get(0);
        s.x = p.x;
        s.y = p.y;
        s.turn = p.turn;
        for (int i = 0; i < def.size * def.size; i++) {
            s.court |= def.covers(p.turn, i % def.size, i / def.size) ? 0 : 1 << i;
        }
        s.size = def.size;
        int foe = edge.foes.getOrDefault(Growth.partOf(def), 0);
        s.hp = percent(more(def.hpAt(p.level, r.era), shield.solid(def)), left(foe + weaker(edge, "strength:", def)));
        // every Town Center has a gun, but only some know how to fire it
        int cannon = def.id.equals(Laws.PARLIAMENT) ? 100 + shield.of("parliament:cannon") / 10 : def.category.equals("core") ? shield.of(VillageRules.CANNON) / 10 : 100;
        s.traits = traits(def.traits);
        s.resists = def.traits.contains(RESISTS);
        s.damage = percent(more(percent(lv.damage, cannon), shield.sharp(def)), left(foe + weaker(edge, "guns:", def)));
        s.busy = p.busy;
        if (p.busy && !def.is("trap")) { // nobody shoots from a building site
            s.damage = 0;
        }
        s.period = beat(Math.max(content.rules.tickMs, lv.periodMs - 100 * shield.about("sooner:", def)) * 1000 / (1000 + shield.about("quick:", def)) * 100 / left(weaker(edge, "quick:", def)), 100);
        s.range = lv.range == 0 ? 0 : more(lv.range, shield.about("reach:", def)) + TENTH * shield.about("farther:", def);
        s.minRange = lv.minRange;
        s.flight = lv.flightMs == 0 ? 0 : ticks(lv.flightMs);
        s.near = lv.splash == 0 && lv.damage > 0 && shield.about("blasts:", def) > 0 ? BLASTS : 0;
        s.splash = lv.splash == 0 ? 0 : more(lv.splash, shield.about("splash:", def)) + TENTH * shield.about("wider:", def);
        s.scatter = lv.scatter;
        s.aims = lv.aims;
        s.pulses = def.pulses;
        s.opens = def.opens;
        s.downs = def.downs;
        s.threat = less(lv.threat, shield.about("threat:", def));
        s.warns = lv.warns;
        s.farthest = def.farthest;
        s.blind = BLIND.contains(def.id);
        s.dulls = lv.dulls;
        s.cone = def.cone;
        s.alertFor = lv.alertMs == 0 ? 0 : ticks(lv.alertMs);
        int slows = shield.about("slows:", def) / 10;
        s.slow = Math.min(SLOWEST, lv.slow == 0 ? slows : lv.slow + slows + shield.about("slow:", def) / 10);
        s.slowFor = lv.slowMs > 0 ? ticks(lv.slowMs) : slows > 0 ? ticks(SUPPRESSED_MS) : 0;
        s.alert = lv.alert;
        s.lure = lv.lure == 0 ? 0 : lv.lure + TENTH * shield.about("lures:", def);
        s.lureFor = lv.lureMs == 0 ? 0 : ticks(lv.lureMs);
        s.cover = shield.about("cover:", def) / 10;
        s.coverGround = shield.about("coverground:", def) / 10;
        s.coverPlanes = shield.about("coverplanes:", def) / 10;
        s.mends = more(shield.about("mends:", def), shield.about("heal:", def));
        s.farRate = shield.about("farquick:", def) / 10;
        s.farDamage = shield.about("fardamage:", def) / 10;
        bonds(r, s, def, r.era, edge);

        int extra = shield.about("guards:", def) / 10;
        boolean trap = def.is("trap");
        if (!lv.guard.isEmpty()) {
            UnitDef guard = content.unit(lv.guard);
            guard(r, s, guard, lv.guardLevel, r.defenderNation, equipped(guard, shield, part, def), foe, frail(edge), lv.guardCount + extra, "");
            join(r, s, def, lv.era, shield, part, foe, frail(edge));
            s.endless = trap ? 0 : s.guards.size();
            s.guardMost = trap ? 0 : lv.guardCount + extra;
            s.guardFirstMore = trap ? 0 : edge.more;
        } else if (extra > 0 && MILITIA.containsKey(def.id)) {
            call(r, s, shield.about("gunners:", def) > 0 ? GUNNER : MILITIA.get(def.id), lv.era, extra, edge);
        }
        int own = def.id.equals(Laws.PARLIAMENT) ? shield.of("parliament:guards") / 10 : 0;
        if (own > 0) {
            call(r, s, "bunkerdefender", lv.era, own, edge);
        }
        int reserves = def.category.equals("core") ? shield.of("reserves") / 10 : 0;
        if (reserves > 0) {
            call(r, s, RESERVES, lv.era, reserves, edge);
        }
        for (Host h : edge.hosts) {
            if (h.from.equals(def.id) && h.role.equals(AVENGER)) {
                avenge(r, s, h.unit, h.level, h.count, h.nation, watching(content.unit(h.unit), shield, 10 * h.arms));
            } else if (h.from.equals(def.id)) {
                UnitDef u = content.unit(h.unit);
                Power power = watching(u, shield, 10 * h.arms);
                power.hp += h.hp;
                power.damage += h.damage;
                guard(r, s, u, h.level, h.nation, power, 0, u.general ? 0 : frail(edge), h.count, h.role);
            }
        }
        if (!s.guards.isEmpty()) {
            boolean plain = lv.guard.isEmpty();
            s.guardRange = plain ? 0 : more(lv.range, shield.of("alarm")) + TENTH * shield.about("sees:", def);
            int late = 100 + weaker(edge, "pace:", def); // attackers can hold them up
            int faster = left(edge.pace + shield.about("pace:", def) / 10);
            int every = Math.max(content.rules.tickMs, lv.periodMs - 100 * shield.about("sooner:", def));
            s.guardPeriod = plain ? 0 : beat(every * late / 100, faster);
            for (BattleRecord.GuardGroup g : trap ? List.<BattleRecord.GuardGroup>of() : s.guards.subList(s.endless, s.guards.size())) {
                List<Integer> how = content.rules.hosts.getOrDefault(def.id + ":" + g.role, content.rules.hosts.getOrDefault(def.id, content.rules.hosts.get("")));
                g.reach = more(how.get(0), shield.of("alarm")) + TENTH * shield.about("sees:", def);
                g.first = how.get(1) == 0 ? 0 : beat(how.get(1) * late / 100, faster);
                g.every = how.get(2) == 0 ? 0 : beat(how.get(2) * late / 100, faster);
            }
            s.guardWave = lv.guardWave;
            if (VillageRules.wordsFor(def).contains("guards")) {
                Content.BondsDef b = content.rules.bonds;
                s.waveCount = shield.of("archers:guards") / 10;
                s.waveStat = s.waveCount == 0 ? -1 : helper(r, b.waveUnit, lv.era, edge);
                s.firstCount = shield.of("cannons:guards") / 10;
                s.firstStat = s.firstCount == 0 ? -1 : helper(r, b.firstUnit, lv.era, edge);
            }
            s.guardFirst = lv.guardFirstMs == 0 ? 0 : beat(lv.guardFirstMs * late / 100, left(edge.pace + shield.about("first:", def) / 10));
        }
        return s;
    }

    /** Adds somebody who only comes to help, as good as others in that age, and tells his number. */
    private int helper(BattleRecord r, String who, int era, Edge edge) {
        UnitDef u = content.unit(who);
        return weakened(r, u, u.top(era), r.defenderNation, watching(u, edge.shield, 0), 0, frail(edge));
    }

    private void avenge(BattleRecord r, BattleRecord.StructureStat s, String who, int level, int count, String nation, Power power) {
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = add(r, content.unit(who), level, nation, power, null);
        g.count = count;
        s.avengers.add(g);
    }

    /** What laws, artifacts, coalitions and wonders of the town make of this building beside making it strong. */
    private void bonds(BattleRecord r, BattleRecord.StructureStat s, BuildingDef def, int era, Edge edge) {
        Content.BondsDef b = content.rules.bonds;
        Growth.Shield shield = edge.shield;
        if (s.damage > 0 && !def.is("trap") && shield.about("surge:", def) > 0) {
            s.surge = b.surge;
            s.surgeEvery = ticks(b.surgeMs);
        }
        if (b.rearms.contains(def.id) && shield.of("rearms:trap") > 0) {
            s.rearms = ticks(b.rearmMs);
        }
        if (s.alert > 0) {
            BuildingLevel lv = def.at(s.level);
            s.alertRate = lv.alertRate + shield.of("alarm:quick") / 10;
            s.alertSpeed = lv.alertSpeed + shield.of("alarm:speed") / 10;
        }
        int sent = shield.about("sends:", def) / 10;
        if (sent > 0) {
            String who = def.id.equals(Growth.CASTLE) ? b.castleUnit : b.campUnit;
            avenge(r, s, who, content.unit(who).top(era), sent, r.defenderNation, watching(content.unit(who), shield, 0));
        }
        if (def.category.equals("wonder") && s.level >= def.levels.size() && !s.busy) {
            int better = shield.of("wonders:defence") > 0 ? 100 : 0; // ten percent more, as with everything a wonder does for the defence
            s.holds = more(def.stalls, better);
            s.holdReach = def.stallReach;
            s.tends = def.tends.isEmpty() ? 0 : more(def.tends.get(Math.min(era, def.tends.size()) - 1), better);
            s.tendReach = def.tendReach;
            s.tendEvery = s.tends == 0 ? 0 : ticks(def.tendMs);
        }
    }

    /** Somebody who is no part of the building comes out of it, as good as others in its age. */
    private void call(BattleRecord r, BattleRecord.StructureStat s, String who, int era, int count, Edge edge) {
        UnitDef u = content.unit(who);
        guard(r, s, u, u.top(era), r.defenderNation, watching(u, edge.shield, 0), 0, frail(edge), count, "");
    }

    /** By how many percent the attackers make this building weaker. */
    private static int weaker(Edge edge, String verb, BuildingDef def) {
        int total = 0;
        for (String word : VillageRules.wordsFor(def)) {
            total += edge.foes.getOrDefault(verb + word, 0);
        }
        return total;
    }

    /** How many percent of their hitpoints they take from defenders. */
    private static int frail(Edge edge) {
        return edge.foes.getOrDefault("guard:hp", 0);
    }

    /** How strong somebody is who defends this town. {@code arms} is what the building or whoever has sent them adds, in tenths. */
    private static Power watching(UnitDef u, Growth.Shield shield, int arms) {
        boolean leads = u.general || u.commander;
        Power p = new Power();
        int all = arms + (leads ? 0 : shield.of("guard"));
        p.hp = all + (leads ? 0 : shield.of("guard:hp:all") + shield.of("guard:hp:" + u.id));
        p.damage = all + (leads ? 0 : shield.of("guard:damage:all") + shield.of("guard:damage:" + u.id));
        p.standard = u.commander ? shield.of("standard:cover") / 10 : 0;
        p.speed = u.commander ? shield.of("guard:speed:commanders") : leads ? 0 : shield.of("guard:speed:all") + shield.of("guard:speed:" + u.id);
        p.quick = leads ? 0 : shield.of("guard:quick:all") + shield.of("guard:quick:" + u.id);
        return p;
    }

    /** The same for whoever belongs to this building: its munitions are theirs as well. */
    private Power equipped(UnitDef u, Growth.Shield shield, int arms, BuildingDef def) {
        Power p = watching(u, shield, arms);
        p.hp += shield.about("crew:hp:", def);
        p.damage += shield.about("crew:damage:", def);
        p.loyal = shield.about("loyal:", def) > 0;
        p.steady = shield.about("steady:", def) > 0;
        p.protect(steps(shield.about("safe:", def)));
        return p;
    }

    /** Munitions put others among the defenders of a building, who are there already: behind every third or fifth of them, and behind the last. */
    private void join(BattleRecord r, BattleRecord.StructureStat s, BuildingDef def, int era, Growth.Shield shield, int part, int foe, int frail) {
        boolean gunners = shield.about("gunners:", def) > 0;
        boolean decoys = shield.about("decoys:", def) > 0;
        if (!gunners && !decoys) {
            return;
        }
        UnitDef gunner = content.unit(GUNNER);
        UnitDef decoy = content.unit(DECOY);
        int first = gunners ? weakened(r, gunner, gunner.top(era), "", equipped(gunner, shield, part, def), foe, frail) : -1;
        int second = decoys ? weakened(r, decoy, decoy.top(era), "", equipped(decoy, shield, part, def), foe, frail) : -1;
        BattleRecord.GuardGroup own = s.guards.remove(s.guards.size() - 1);
        for (int i = 1; i <= own.count; i++) {
            line(s, own.stat, false);
            if (gunners && (i % PER_GUNNER == 0 || i == own.count)) {
                line(s, first, !def.is("trap"));
            }
            if (decoys && (i % PER_DECOY == 0 || i == own.count)) {
                line(s, second, !def.is("trap"));
            }
        }
    }

    /** One more at the end of the line. */
    private static void line(BattleRecord.StructureStat s, int stat, boolean along) {
        BattleRecord.GuardGroup last = s.guards.isEmpty() ? null : s.guards.get(s.guards.size() - 1);
        if (last == null || last.stat != stat) {
            last = new BattleRecord.GuardGroup();
            last.stat = stat;
            last.along = along;
            s.guards.add(last);
        }
        last.count++;
    }

    /** Adds a defender, whom the attackers know how to weaken by so many percent, and whose hitpoints by so many more. */
    private int weakened(BattleRecord r, UnitDef u, int level, String nation, Power power, int foe, int frail) {
        int stat = add(r, u, level, nation, power, null);
        for (int i : party(r, stat)) {
            BattleRecord.UnitStat one = r.unitStats.get(i);
            one.hp = percent(one.hp, left(foe + frail));
            one.damage = percent(one.damage, left(foe));
        }
        return stat;
    }

    private void guard(BattleRecord r, BattleRecord.StructureStat s, UnitDef u, int level, String nation, Power power, int foe, int frail, int count, String role) {
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = weakened(r, u, level, nation, power, foe, frail);
        g.count = count;
        g.role = role;
        if (role.equals(COMMANDER)) {
            follow(r, g.stat, u.id, level, new Lead());
            if (power.standard > 0) {
                BattleRecord.UnitStat leader = r.unitStats.get(g.stat);
                leader.extra = leader.extra == null ? new BattleRecord.ExtraStat() : leader.extra;
                leader.extra.standardReach = content.rules.bonds.standardReach;
                leader.extra.standardCover = power.standard;
            }
        }
        s.guards.add(g);
    }

    // ------------------------------------------------------------------ who else defends, and who else attacks

    /** One bit for each word. */
    private int traits(Iterable<String> words) {
        int all = 0;
        for (String word : words) {
            all |= 1 << content.traits.indexOf(word);
        }
        return all;
    }

    private Host host(String from, String unit, int level, int count, int arms, String nation, String role) {
        Host h = new Host();
        h.role = role;
        h.from = from;
        h.unit = unit;
        h.level = level;
        h.count = count;
        h.arms = arms;
        h.nation = nation;
        return h;
    }

    /** The coalitions this town has formed, for the side they are good for. */
    public List<Host> coalitionTroops(Village v, String side, int allianceLevel) {
        List<Host> troops = new ArrayList<>();
        int arms = rules.growth.sum(v, "coalitionArms", true) + content.alliances.perk(allianceLevel, "coalitionArms");
        for (Content.CoalitionDef c : content.coalitions) {
            if (c.side.equals(side) && v.formed.contains(c.id)) {
                int level = Math.min(c.levels.size(), v.unitLevel(c.id)); // its troops are of the level that the coalition has
                Host h = host(Goods.EMBASSY, c.unit, level, c.levels.get(level - 1).count, arms, "", "");
                h.hp = rules.growth.tenths(v, "hp:coalition", true);
                h.damage = rules.growth.tenths(v, "damage:coalition", true);
                troops.add(h);
            }
        }
        return troops;
    }

    /** The best generals in the Castle, as many as would ride out together, and the best commander in the Town Center. {@code rested}: whoever is hurt stays in bed. */
    private List<Host> leaders(Village v, int arms, boolean war, boolean rested) {
        List<Host> all = new ArrayList<>();
        List<String> generals = new ArrayList<>(v.generals.keySet());
        generals.removeIf(id -> rested && (v.generalsRest || v.generals.get(id).restUntil > 0));
        generals.sort((a, b) -> v.generals.get(b).level - v.generals.get(a).level);
        int room = rules.best(v, Growth.CASTLE) == 0 ? 0 : 1 + rules.growth.sum(v, "most:generals", false);
        for (String id : generals.subList(0, Math.min(generals.size(), room))) {
            Host h = host(Growth.CASTLE, id, v.generals.get(id).level, 1, arms, "", GENERAL);
            h.hp = rules.growth.total(v, "hp:", List.of(id, "generals"), war);
            h.damage = rules.growth.total(v, "damage:", List.of(id, "generals"), war);
            all.add(h);
        }
        String best = "";
        int most = 0;
        for (Map.Entry<String, Integer> e : v.commanders.entrySet()) {
            int hp = rules.growth.leaderAt(e.getKey(), e.getValue()).hp;
            best = hp > most ? e.getKey() : best;
            most = Math.max(most, hp);
        }
        if (!best.isEmpty()) {
            Host h = host(CORE, best, v.commanders.get(best), 1, 0, "", COMMANDER);
            h.hp = rules.growth.total(v, "hp:", List.of(best, "commanders"), war);
            h.damage = rules.growth.total(v, "damage:", List.of(best, "commanders"), war);
            all.add(h);
        }
        return all;
    }

    /** One group of the nation's unique unit comes out of the Command Post. */
    private void posted(Village v, int more, List<Host> hosts) {
        Content.NationDef nation = content.nation(v.nation);
        String kind = nation == null ? "soldier" : nation.special.replaces;
        int post = rules.best(v, WarBase.POST);
        if (post > 0) {
            String wave = "post" + kind;
            hosts.add(host(WarBase.POST, wave, content.building(WarBase.POST).at(post).teaches.get(wave), content.alliances.warGuards.get(kind) + more, 0, v.nation, ""));
        }
    }

    /** Who comes when a wonder of this town has fallen: a force of peacekeepers, or the best of the coalitions that defend. */
    private List<Host> avengers(Village v) {
        List<Host> all = new ArrayList<>();
        if (rules.complete(v, "unitednations")) {
            TacticDef army = content.tactic(PEACEKEEPERS);
            all.add(host("unitednations", army.unit, content.unit(army.unit).top(rules.era(v)), army.amounts.get(0), 0, "", AVENGER));
        }
        Host best = null;
        for (Content.CoalitionDef c : content.coalitions) {
            int level = Math.min(c.levels.size(), v.unitLevel(c.id));
            if (c.side.equals("defence") && level > (best == null ? 0 : best.level) && rules.complete(v, "unisphere")) {
                best = host("unisphere", c.unit, level, c.levels.get(level - 1).count, 0, "", AVENGER);
            }
        }
        if (best != null) {
            all.add(best);
        }
        return all;
    }

    /** Who defends this town when it is attacked at home: its leaders, as far as they are there and not hurt, and donated troops unless they shall rest. */
    public List<Host> homeHosts(Village v) {
        return homeHosts(v, false);
    }

    /** {@code everybody}: against a copy of the town all of them fight, whatever its owner has decided and however tired they are. */
    public List<Host> homeHosts(Village v, boolean everybody) {
        List<Host> all = leaders(v, 0, false, !everybody);
        all.addAll(avengers(v));
        posted(v, 0, all);
        for (Village.Guest g : v.guests) {
            if (everybody || !v.guestsRest) {
                all.add(host("alliancegate", g.unit, g.level, g.count, 0, "", DONATED));
            }
        }
        return all;
    }

    /**
     * Everybody who defends this town in a world war beside its own guards: troops donated by allies at the Alliance Gate,
     * its leaders, a wave of the nation's unique unit from the Command Post, troops of coalitions from the Embassy, donated
     * troop tactics from the Stronghold. Whose building is not in the War Base stays at home.
     */
    public List<Host> hosts(Village v, int allianceLevel, List<Village.Guest> donated, Map<String, Integer> donatedTactics) {
        int era = rules.era(v);
        List<Host> all = new ArrayList<>();
        for (Village.Guest g : donated) {
            Host h = host("alliancegate", g.unit, g.level, g.count, 0, "", DONATED);
            h.damage = content.unit(g.unit).heals ? 10 * content.alliances.perk(allianceLevel, "warHealing") : 0;
            all.add(h);
        }
        all.addAll(leaders(v, rules.laws.sum(v, "warGenerals"), true, false));
        all.addAll(avengers(v));
        posted(v, rules.laws.sum(v, "commandGuards"), all);
        all.addAll(coalitionTroops(v, "defence", allianceLevel));
        donatedTactics.forEach((id, count) -> {
            TacticDef t = content.tactic(id);
            all.add(host(Goods.STRONGHOLD, t.unit, content.unit(t.unit).top(era), t.amounts.get(0) * count, 0, "", ""));
            for (Content.CrewDef c : t.crew) {
                all.add(host(Goods.STRONGHOLD, c.unit, content.unit(c.unit).top(era), c.count * count, 0, "", ""));
            }
        });
        return all;
    }

    /** The War Base with the levels the buildings have now. What is not placed in it is left out. */
    public List<PlacedDef> warLayoutOf(Village v) {
        List<PlacedDef> layout = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            int spot = b.level > 0 && !content.building(b.type).is(Land.YARD) ? rules.warBase.spot(v, b) : -1;
            if (spot >= 0) {
                PlacedDef p = new PlacedDef();
                p.type = b.type;
                p.level = b.level;
                p.x = rules.warBase.tileX(spot);
                p.y = rules.warBase.tileY(spot);
                p.turn = rules.warBase.turnAt(spot);
                p.busy = b.job != null;
                layout.add(p);
            }
        }
        return layout;
    }

    /** What is left of a hundred. Nobody can be weakened by more than the rules allow. */
    private static int left(int off) {
        return 100 - Math.min(Growth.MOST_OFF, off);
    }

    private static int percent(int value, int percent) {
        return (int) VillageRules.portion(value, percent);
    }

    /** So many tenths of a percent more. */
    private static int more(int value, int tenths) {
        return (int) VillageRules.more(value, tenths);
    }

    /** So many tenths of a percent less, as far as the rules allow; what there is does not vanish. */
    private static int less(int value, int tenths) {
        return value == 0 ? 0 : Math.max(1, more(value, -Math.min(10 * Growth.MOST_OFF, tenths)));
    }

    /** Tenths of a second, in steps. */
    private int steps(int tenths) {
        return tenths == 0 ? 0 : ticks(100 * tenths);
    }

    /** What a town has learned as a number of seconds, in steps. */
    private int ticks(Village v, String kind, boolean war) {
        int seconds = rules.growth.sum(v, kind, war);
        return seconds == 0 ? 0 : ticks(seconds * 1000);
    }

    /** What makes one of the town's own troops better. {@code arms} is what its alliance adds, in percent, {@code group} another word that means them, or empty. */
    private Power power(UnitDef u, Village owner, Edge edge, int arms, String group) {
        boolean war = edge.war;
        List<String> words = Growth.wordsFor(u);
        if (!group.isEmpty()) {
            words.add(group);
        }
        Power p = new Power();
        p.hp = 10 * arms + rules.growth.total(owner, "hp:", words, war);
        p.damage = 10 * (arms + (edge.raid ? owner.broken : 0) + (owner.victorious ? rules.bonus(owner.nation, VillageRules.VICTORY) : 0)) + rules.growth.total(owner, "damage:", words, war) + (u.heals ? rules.growth.tenths(owner, "healing", war) + 10 * edge.healing : 0);
        p.speed = rules.growth.tenths(owner, "speed", war) + rules.growth.total(owner, "speed:", words, war);
        p.quick = rules.growth.total(owner, "quick:", words, war) + (rules.growth.riders(owner).contains(ARTIST) ? rules.growth.tenths(owner, "artofwar", war) : 0);
        p.reach = rules.growth.total(owner, "reach:", words, war);
        p.splash = rules.growth.total(owner, "splash:", words, war);
        p.farther = rules.growth.total(owner, "farther:", words, war);
        p.wider = rules.growth.total(owner, "wider:", words, war);
        int hall = rules.best(owner, u.facility);
        if (hall > 0) {
            TreeMap<String, List<Integer>> skilled = content.building(u.facility).at(hall).skilled;
            List<Integer> plus = skilled.getOrDefault(u.id + ":" + owner.nation, skilled.get(u.id));
            p.plusHp = plus == null ? 0 : plus.get(0);
            p.plusDamage = plus == null ? 0 : plus.get(1);
        }
        p.bonus = rules.growth.total(owner, "bonus:", words, war);
        p.coverUnits = rules.growth.total(owner, "coverunits:", words, war) / 10;
        p.coverGuns = rules.growth.total(owner, "coverguns:", words, war) / 10;
        p.marks = u.marks > 0 ? rules.growth.sum(owner, "scan", war) : 0;
        p.room = u.lets.isEmpty() ? 0 : rules.growth.total(owner, "cargo:", words, war) / 10; // so many more at the same time
        p.cargo = ((u.lets.isEmpty() ? rules.growth.total(owner, "cargo:", words, war) : 0) + rules.growth.total(owner, "survivor:", words, war)) / 10;
        if (Manufactory.laden(owner, u.id)) { // some have learned to make more of two munitions than of each by itself
            p.hp += rules.growth.tenths(owner, "munition:troops:hp", war);
            p.damage += rules.growth.tenths(owner, "munition:troops:damage", war);
            p.quick += rules.growth.tenths(owner, "munition:troops:quick", war);
        }
        p.escort = rules.growth.total(owner, "gunners:", words, war) / 10;
        int fervour = u.general ? content.alliances.perk(owner.allianceLevel, "generalRally") : 0;
        p.heirs = rules.growth.total(owner, "heirs:", words, war) / 10;
        p.waves = rules.growth.total(owner, "waves:", words, war) / 10;
        p.extra = extra(new Told(owner, words, war), p.splash, p.escort > 0 || fervour > 0 || p.heirs > 0);
        if (p.extra != null) {
            p.extra.ralliedRate = fervour;
            int usual = u.rangeAt(Math.max(1, Math.min(owner.unitLevel(u.id), u.levels.size())));
            p.extra.ralliedReach += usual == 0 ? 0 : 100 * TENTH * rules.growth.total(owner, "ralliedfarther:", words, war) / usual;
            p.extra.breath = more(p.extra.breath, 10 * edge.healing);
            p.extra.mends = more(p.extra.mends, 10 * edge.healing);
        }
        if (!u.lets.isEmpty()) {
            p.crew = crew(u.lets, owner, words, edge, arms, group);
        } else if (!u.cargo.isEmpty() || p.cargo > 0) {
            p.crew = crew(cargoOf(u), owner, words, edge, arms, group);
        }
        if (p.escort > 0) {
            p.escorts = crew(GUNNER, owner, words, edge, arms, group);
        }
        return p;
    }

    /** What makes those better who get out of whoever is meant by these words. */
    private Power crew(String who, Village owner, List<String> words, Edge edge, int arms, String group) {
        Power p = power(content.unit(who), owner, edge, arms, group);
        p.hp += rules.growth.total(owner, "crew:hp:", words, edge.war);
        p.damage += rules.growth.total(owner, "crew:damage:", words, edge.war);
        p.protect(steps(rules.growth.total(owner, "safe:", words, edge.war)));
        return p;
    }

    /** What munitions do beside making somebody strong, null if nothing. */
    private BattleRecord.ExtraStat extra(Told t, int splash, boolean needed) {
        BattleRecord.ExtraStat e = new BattleRecord.ExtraStat();
        e.heal = t.of("heal:");
        e.breath = t.of("breath:");
        e.mends = t.tenths("mends:");
        e.cover = t.of("cover:");
        e.coverGround = t.of("coverground:");
        e.coverPlanes = t.of("coverplanes:");
        e.coverMoving = t.of("covermoving:");
        e.coverStill = t.of("coverstill:");
        e.coverTraps = t.of("covertraps:");
        e.coverSam = t.of("coversam:");
        e.coverAir = t.of("coverair:");
        e.coverTowers = t.of("covertowers:");
        e.assault = t.of("assaultrally:");
        e.ralliedReach = t.of("ralliedreach:");
        e.ralliedDamage = t.of("rallieddamage:");
        e.unseen = steps(t.tenths("unseen:"));
        e.dash = t.of("dash:");
        e.dashFor = e.dash == 0 ? 0 : ticks(DASH_MS);
        e.fury = t.tenths("fury:");
        e.burst = t.of("burst:");
        int wide = t.tenths("burstfarther:");
        e.burstReach = e.burst == 0 ? 0 : more(BURST_REACH, splash) + TENTH * wide;
        e.slows = t.of("slows:");
        e.slowsFor = e.slows == 0 ? 0 : ticks(SLOWED_MS);
        e.farRate = t.of("farquick:");
        e.farDamage = t.of("fardamage:");
        e.hunts = t.of("hunts:");
        e.breach = t.of("breach:");
        return t.any || needed ? e : null;
    }

    /** What makes troops better that were sent by somebody else. */
    private static Power power(Host h, int arms) {
        Power p = Power.of(arms + h.arms);
        p.hp += h.hp;
        p.damage += h.damage;
        return p;
    }

    /** First what makes the unit special, then one sum of everything its town and alliance add. */
    private BattleRecord.UnitStat unitStat(UnitDef u, int level, String nation, Power power, Edge edge) {
        boolean leads = u.general || u.commander;
        UnitLevel own = content.special(nation, u, level);
        UnitLevel lv = own != null ? own : u.at(level);
        BattleRecord.UnitStat s = new BattleRecord.UnitStat();
        s.type = u.id;
        s.level = level;
        s.hp = more(lv.hp + power.plusHp, power.hp);
        s.damage = more(lv.damage + power.plusDamage, power.damage);
        if (edge != null) { // they attack: what the defender has on display and has learned makes them weaker
            String group = u.general ? "generals" : u.commander ? "commanders" : u.facility;
            s.hp = less(s.hp, edge.shield.of("foe:hp:" + group) + edge.shield.of("foe:hp:" + u.id));
            s.damage = less(s.damage, edge.shield.of("foe:damage:" + group) + edge.shield.of("foe:damage:" + u.id));
        }
        int held = edge == null ? 0 : (edge.shield.of("foe:quick:" + (u.general ? "generals" : u.facility)) + edge.shield.of("foe:quick:" + u.id)) / 10;
        s.period = beat((own != null ? own.periodMs : u.periodAt(level)) * 1000 / (1000 + power.quick) * 100 / left(held), 100);
        s.range = more(own != null ? own.range : u.rangeAt(level), power.reach) + TENTH * power.farther;
        s.speed = more(u.speed, power.speed) * content.rules.tickMs / 1000;
        s.flight = u.flightMs == 0 ? 0 : ticks(u.flightMs);
        s.splash = u.splash + power.wider == 0 ? 0 : more(u.splash, power.splash) + TENTH * power.wider;
        s.heals = u.heals;
        s.prefer = u.prefer;
        s.seeks = u.prefer.equals("storage") ? traits(List.of("resource")) : u.prefer.equals("defence") ? traits(List.of("defensive")) : 0;
        s.traits = traits(u.traits);
        s.heavy = u.heavy;
        Map<String, Integer> against = own != null && own.against != null ? own.against : u.againstAt(level);
        s.against = new int[2 * against.size()];
        int at = 0;
        for (Map.Entry<String, Integer> e : against.entrySet()) {
            s.against[at++] = content.traits.indexOf(e.getKey());
            s.against[at++] = e.getValue() > 100 || against.size() == 1 ? e.getValue() + 10 * power.bonus : e.getValue(); // once more as much for every 1
        }
        s.coverUnits = power.coverUnits;
        s.coverGuns = power.coverGuns;
        s.flies = u.flies;
        s.aims = u.aims;
        s.space = leads ? 10 : Math.max(1, u.spaceAt(level));
        s.sneaks = u.sneaks;
        s.loyal = leads || power.loyal;
        s.steady = power.steady;
        s.extra = power.extra;
        s.general = u.general;
        s.factory = u.facility.equals("factory");
        s.mounted = u.mounted;
        s.marks = u.marks + power.marks;
        s.leaves = u.leaves;
        s.ultra = u.ultra;
        s.rams = u.rams;
        s.stolid = u.stolid;
        s.sighted = u.sighted;
        s.looks = u.looks;
        s.lobs = u.lobs;
        s.quarry = u.quarry.isEmpty() ? 0 : traits(List.of(u.quarry));
        s.quarryReach = u.quarryReach;
        s.gunRange = u.gunRange;
        s.gunPeriod = u.gunMs == 0 ? 0 : beat(u.gunMs, 100);
        s.plane = u.plane;
        s.bombs = u.bombs;
        s.runs = u.runs;
        s.strafe = u.strafe;
        s.waveEvery = u.restMs == 0 ? 0 : beat(u.restMs, 100);
        s.danger = u.sneaks ? 0 : u.plane ? PLANE_DANGER * s.space : s.space;
        return s;
    }

    /** What goes off by itself: Committees of the attacker bring it, and one of the defender calls for help over the first wall that falls. */
    private void casts(BattleRecord r, Village attacker, Edge edge) {
        r.towerCast = rules.growth.sum(attacker, "explodes:shooting", edge.war) > 0 ? blow("tower", rules.era(attacker)) : null;
        r.decoyCast = rules.growth.sum(attacker, "explodes:decoysoldier", edge.war) > 0 ? blow("decoy", 1) : null;
        r.landingCast = rules.growth.sum(attacker, "jams:transport", edge.war) > 0 ? tactic(r, content.tactic("sabotage"), attacker, 0, edge) : null;
        r.wallAlert = edge.shield.of("flares:walls") > 0 ? content.building("signalflare").at(1).alert : 0;
        for (BattleRecord.StructureStat s : r.structures) {
            s.tower = r.towerCast != null && VillageRules.wordsFor(content.building(s.type)).contains("shooting");
        }
    }

    private BattleRecord.TacticSlot blow(String who, int level) {
        BattleRecord.TacticSlot s = new BattleRecord.TacticSlot();
        for (CastDef c : content.council.casts) {
            if (c.who.equals(who)) {
                s.type = who;
                s.kind = "damage";
                s.level = Math.min(level, c.amounts.size());
                s.amount = c.amounts.get(s.level - 1);
                s.radius = c.radius;
                s.resisted = c.resisted == 100 ? 0 : c.resisted;
                s.pulses = 1;
                s.every = 100;
                s.count = 1;
            }
        }
        return s;
    }

    private BattleRecord.TacticSlot tactic(BattleRecord r, TacticDef def, Village attacker, int arms, Edge edge) {
        boolean silo = def.facility.equals(Command.SILO);
        int level = rules.command.tacticLevel(attacker, def);
        BattleRecord.TacticSlot s = new BattleRecord.TacticSlot();
        s.type = def.id;
        s.level = level;
        s.kind = def.kind;
        s.radius = def.radius;
        s.wide = def.wide;
        s.resisted = def.resisted;
        s.amount = def.amounts.get(level - 1);
        s.other = at(def.others, level, 0);
        s.low = at(def.lows, level, 0);
        s.ultra = at(def.ultras, level, 0);
        s.rate = at(def.rates, level, 0);
        s.pace = at(def.paces, level, 0);
        s.pulses = at(def.times, level, def.pulses);
        s.every = beat(def.everyMs, 100);
        boolean lent = content.lent(def.id);
        s.danger = silo || lent ? 0 : def.facility.equals(Land.CAMP) ? HIRED_DANGER * def.space : TACTIC_DANGER * def.space;
        s.stings = def.stings;
        s.stingFor = def.stingMs == 0 ? 0 : ticks(def.stingMs) - 1; // the blow itself comes in the step before
        s.later = def.laterMs == 0 ? 0 : ticks(def.laterMs);
        s.draws = def.draws;
        s.count = silo ? rules.command.missiles(attacker, edge.war) : lent ? 1 : attacker.inStock(def.id);
        int lasts = at(def.lasts, level, 0);
        int stronger = rules.growth.total(attacker, "tactic:", List.of(def.id), edge.war);
        int longer = rules.growth.tenths(attacker, "tactic:time", edge.war) + rules.growth.tenths(attacker, "lasts:" + def.id, edge.war);
        int shorter = edge.shield.of("foe:lasts:" + def.id);
        int all = rules.growth.tenths(attacker, "light", edge.war);
        s.lasts = lasts == 0 ? 0 : ticks(more(lasts, longer) + 1000 * rules.growth.sum(attacker, "seconds:" + def.id, edge.war));
        switch (def.kind) {
            case "troops":
                UnitDef u = content.unit(def.unit);
                boolean hired = def.facility.equals(Land.CAMP);
                Power power = power(u, attacker, edge, arms + (hired ? edge.mercenaryArms : 0), hired ? "mercenaries" : "");
                s.stat = add(r, u, def.unitLevels.isEmpty() ? u.top(rules.era(attacker)) : at(def.unitLevels, level, 1), attacker.nation, power, edge);
                if (!def.also.isEmpty()) {
                    UnitDef also = content.unit(def.also);
                    s.also = add(r, also, also.top(rules.era(attacker)), attacker.nation, power(also, attacker, edge, arms, ""), edge);
                    s.alsoCount = def.alsoCount;
                }
                for (Content.CrewDef c : def.crew) {
                    UnitDef other = content.unit(c.unit);
                    BattleRecord.CrewStat more = new BattleRecord.CrewStat();
                    more.stat = add(r, other, c.level, attacker.nation, power(other, attacker, edge, arms, ""), edge);
                    more.count = c.count;
                    s.crew.add(more);
                }
                break;
            case "bar":
                s.amount = ticks(s.amount);
                break;
            case "disarm":
                break;
            case "lock":
                s.amount = ticks(less(more(s.amount, stronger + longer) + 1000 * rules.growth.sum(attacker, "seconds:" + def.id, edge.war), shorter));
                break;
            case "shelter":
                s.lasts = ticks(less(more(lasts, stronger + longer), shorter));
                break;
            case "mend":
                s.amount = more(s.amount, stronger + all + rules.growth.tenths(attacker, "healing", edge.war) + 10 * edge.healing);
                s.pulses = more(s.pulses, longer);
                break;
            case "betray":
                s.amount += rules.growth.sum(attacker, "turns:" + def.id, edge.war);
                s.other = more(s.other, stronger + all);
                break;
            case "rush":
                s.amount = more(s.amount, stronger);
                s.low = more(s.low, stronger);
                break;
            default:
                s.amount = more(s.amount, silo ? stronger : stronger + all);
                s.other = more(s.other, silo ? stronger : stronger + all);
        }
        return s;
    }

    /** The value of a level; a list with one value has it for all of them, and one without any says what is usual. */
    private static int at(List<Integer> values, int level, int usual) {
        return values.isEmpty() ? usual : values.get(Math.min(level, values.size()) - 1);
    }

    /** Shares go by storage size; the last store takes what rounding leaves over. */
    private void spreadLoot(BattleRecord r, Map<String, Long> loot) {
        for (int k = 0; k < content.resources.size(); k++) {
            String res = content.resources.get(k).id;
            long total = loot.getOrDefault(res, 0L);
            long room = 0;
            BattleRecord.StructureStat last = null;
            for (BattleRecord.StructureStat s : r.structures) {
                long size = content.building(s.type).at(s.level).stores.getOrDefault(res, 0L);
                if (size > 0) {
                    room += size;
                    last = s;
                }
            }
            if (last == null) {
                continue;
            }
            long given = 0;
            for (BattleRecord.StructureStat s : r.structures) {
                long size = content.building(s.type).at(s.level).stores.getOrDefault(res, 0L);
                s.loot[k] = total * size / room;
                given += s.loot[k];
            }
            last.loot[k] += total - given;
        }
    }

    /** Where milliseconds become steps, for whatever happens once: always rounded up, at least one. */
    public int ticks(int ms) {
        return Math.max(1, (ms + content.rules.tickMs - 1) / content.rules.tickMs);
    }

    /** Where milliseconds become a rate, in hundredths of a step. Nothing happens more than once a step. */
    public int beat(int ms, int percent) {
        return Math.max(100, (int) (((long) ms * percent + content.rules.tickMs / 2) / content.rules.tickMs));
    }
}
