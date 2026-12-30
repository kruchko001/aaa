package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.BuildingLevel;
import com.astra.content.Content.CastDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.DirectiveDef;
import com.astra.content.Content.KindDef;
import com.astra.content.Content.OutpostDef;
import com.astra.content.Content.PlacedDef;
import com.astra.content.Content.SpecialDef;
import com.astra.content.Content.UnitDef;
import com.astra.content.Content.UnitLevel;
import com.astra.sim.BattleRecord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.TreeSet;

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
        /** What the artifacts of the attacker take off the other side, in tenths, see Museum. */
        TreeMap<String, Integer> foes = new TreeMap<>();
        /** Defenders come out faster, and more of them. */
        public int pace;
        public int more;
        public List<Host> hosts = new ArrayList<>();
        /** A general is in the Castle and well, though he may not come out: see VillageRules.led. */
        public boolean led;
        /** Where everything stands. */
        List<PlacedDef> town = new ArrayList<>();
        /** The plots that belong to the town; elsewhere attackers have a harder way. Empty if nobody knows. */
        public List<Integer> land = new ArrayList<>();

        public Edge with(Growth.Shield s) {
            shield.strength += s.strength;
            shield.guns += s.guns;
            shield.guard += s.guard;
            shield.watch = s.watch;
            shield.close.addAll(s.close);
            shield.fits.addAll(s.fits);
            shield.roads = Math.max(shield.roads, s.roads);
            shield.gunners = Math.max(shield.gunners, s.gunners);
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
            e.shield.parts.put("troops", a.perk(defenderLevel, "warArms")); // some of the defenders were troops before
            e.pace = a.perk(defenderLevel, "warPace");
            e.more = a.perk(defenderLevel, "warMore");
            return e;
        }
    }

    private static final String CORE = "towncenter";
    private static final String RESISTS = "resistant_to_damage_spells";
    /** Whatever can be struck and has to fall. The Museum, the Council Chambers, the Dock, the Alliance Gate and the Embassy are no such buildings. */
    private static final String TARGET = "building";
    /** Every defense, the Stronghold, the Castle, and the Colosseum once it is finished: all of them have to fall before an army comes home. */
    private static final String DEFENDS = "attack_goal_defensive";
    /** The word for buildings that defend the town in whatever way. */
    private static final String DEFENSIVE = "defensive";
    public static final String GENERAL = "general";
    /** Whoever comes along with a general of a town. */
    private static final String RETINUE = "retinue";
    public static final String COMMANDER = "commander";
    public static final String DONATED = "donated";
    /** In the place of a detachment: allies have sent them. */
    private static final int SENT = -1;
    /** The kin of all mercenaries, in the armies of the Camp as well as in those of an event. */
    private static final String HIRED = "mercenaries";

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
        /** See TacticDef. */
        public boolean apart;
        /** What only this general can do in a battle: the id of the tactic, empty for nothing. */
        public String art = "";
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
        /** More damage against defenders on foot. */
        int outfights;
        /** Tenths of a tile more. */
        int farther;
        int wider;
        /** What the Barracks adds: hitpoints that nothing makes more, and damage to which everything else is added. */
        int plusHp;
        int plusDamage;
        /** See TacticDef. */
        boolean apart;
        /** In percent. */
        int coverUnits;
        int coverGuns;
        int sparedRiders;
        /** In tenths. */
        int marks;
        /** So many more ride along inside, and what makes those stronger. */
        int cargo;
        Power crew;
        /** So many others get out with them, and what makes those stronger. */
        int escort;
        Power escorts;
        /** What else munitions do, null if nothing; and for how many steps after they have come nobody can make them change sides, or pin them down. */
        BattleRecord.ExtraStat extra;
        /** Around a defending commander everybody takes so many percent less. */
        int standard;
        /** So many come when it has fallen, and what makes those stronger; so many percent and so many milliseconds less until it can let others out, or fly, again; and so many more at a time, and altogether. */
        int heirs;
        Power heir;
        int waves;
        int sooner;
        int wave;
        int room;
        /** So much more room for whoever gets down from it, and so much farther away. */
        int brings;
        int drops;
        /** So many more rockets in a salvo. */
        int volley;
        boolean overWalls;
        int loyal;
        int firm;
        /** So many percent of the damage of his level goes off when he falls. */
        int explosion;

        /** Whoever has just come out is hard to hurt for so many steps. */
        void protect(int steps) {
            if (steps > 0) {
                extra = extra == null ? new BattleRecord.ExtraStat() : extra;
                extra.safe = steps;
            }
        }

        /** Whoever has just come out is so many percent faster for so many steps. */
        void rush(int percent, int steps) {
            if (percent > 0) {
                extra = extra == null ? new BattleRecord.ExtraStat() : extra;
                extra.dash = percent;
                extra.dashFor = steps;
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
    private static final Map<String, String> MILITIA = Map.ofEntries(Map.entry("towncenter", "defender"), Map.entry("stronghold", "bunkerdefender"),
            Map.entry("colosseum", "defender"), Map.entry("burjalarab", "defender"));
    /** Whoever comes only when one of these has fallen. Out of a Blacksmith come those whom only its nation has. */
    private static final Map<String, String> RESISTANCE = Map.of("barracks", "defender", "waracademy", "stabledefender", "factory", "bunkertank", "mercenarycamp", "campdefender", "redoubt", "machinegun");
    /** Whoever comes out of another building is as good as the best of these makes them, whether somebody works on it or not. */
    private static final Map<String, String> TRAINED = Map.of("defender", "garrison", "stabledefender", "stables", "bunkertank", "bunker");
    /** How good the nation's own are where no Command Post teaches them. */
    private static final int UNTAUGHT = 3;
    /** Those who come out of a House are never worse than this, and no better without a Command Post. */
    private static final int LEAST_MILITIA = 2;
    private static final String HOUSE = "house";
    private static final String MILITIAMAN = "postarcher";
    private static final String CARAVAN = "caravan";
    private static final String CARAVAN_GUARD = "bunkerdefender";
    private static final List<String> STARS = List.of("star:damage:1", "star:mends:2", "star:sends:3", "star:speed");
    /** The units that only one nation has are called so, and then by the kind of troops whose place they take. */
    private static final String POSTED = "post";
    /** A Host with this role comes only when the building has fallen. */
    public static final String AVENGER = "avenger";
    /** The wonder out of which a coalition comes. */
    private static final String SPHERE = "unisphere";
    private static final String RESERVES = "stabledefender";
    private static final String PARLIAMENT_GUARD = "defender";
    /** Marks of defenders. */
    private static final String ON_FOOT = "defender_infantry";
    private static final String MOUNTED = "defender_cavalry";
    /** Those who attack. Some of them can also defend: whom allies have sent, an army of the Stronghold, Spartans, a Sword Saint, a Decoy Soldier. */
    private static final String TROOP = "troop";
    /** Every Soldier, those of the Stronghold too: what makes Soldiers strike more often means all of them. */
    private static final String SOLDIER = "soldier";
    /** However many bonuses there are: the first wave takes two seconds, and there are ten from one to the next. */
    private static final int FIRST_WAVE_MS = 2000;
    private static final int NEXT_WAVE_MS = 10000;
    /** Nor does a vehicle let its troops out more often than that. */
    private static final int LET_OUT_MS = 3000;
    private static final String GUNNER = Growth.GUNNER;
    private static final String PILOT = "paratrooper";
    /** One gunner comes along with up to so many defenders of a building, and one decoy with up to so many. */
    private static final int PER_GUNNER = 3;
    private static final int PER_DECOY = 5;
    /** Munitions: how far a blow scatters, how long somebody is slowed by one, how long whoever has just come is faster, and how often fury grows. */
    private static final int BURST_REACH = 1200;
    private static final int SLOWED_MS = 2000;
    private static final int DASH_MS = 5000;
    /** Skills: how long a shot slows somebody, how far around it a tank explodes, and from how many tiles away some do more damage. */
    private static final int DAZED_MS = 1000;
    private static final int EXPLOSION_REACH = 2000;
    private static final int[] LONG_SHOTS = {4, 10};
    /** So long defenders are faster who have just come out. */
    private static final int RUSH_MS = 10000;
    private static final int FURY_MS = 5000;
    /** Whoever a building keeps down by learned means stays slow so long. */
    private static final int SUPPRESSED_MS = 4000;
    /** Thousandths in a tenth of a tile. */
    private static final int TENTH = 100;
    /** Whatever only hits one of them by nature hits everybody within a tile once it is told to. */
    private static final int BLASTS = 1000;

    /** Sources that have no walls of their own to shoot from: how far they look, and how fast they send. */
    /** In the first age a battle may last so many times as long, and nobody shows how long it has lasted. */
    private static final int UNTIMED = 5;
    /** What tactics and hired armies add to the danger, for each of their places. */
    private static final int TACTIC_DANGER = 10;
    private static final int HIRED_DANGER = 2;
    /** A plane wakes a Missile Silo sooner than its room says. */
    private static final int PLANE_DANGER = 15;
    /** When one of these falls, whoever is still inside comes out. */
    private static final List<String> EMPTIES = List.of("stronghold", "burjalarab");
    /** They cannot see whoever sneaks. */
    private static final List<String> BLIND = List.of("catapult", "tower", "ballistatower", "snipertower", "castle", "parliament", "stronghold", "airdefense", "towncenter");

    private final Content content;
    private final VillageRules rules;

    public RecordBuilder(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    /** The other side as it stands now. Traps that have gone off do nothing, and ruins on which nobody works are not there. */
    public static List<PlacedDef> layoutOf(Village v) {
        List<PlacedDef> layout = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if ((b.level > 0 || b.job != null) && !b.sprung) {
                layout.add(placed(b, b.x, b.y, b.turn));
            }
        }
        return layout;
    }

    /** The same for a Strike: traps are set again, and what defends the town does so even while somebody works on it. */
    public List<PlacedDef> copyOf(Village v) {
        List<PlacedDef> layout = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if (b.level > 0 || b.job != null) {
                PlacedDef p = placed(b, b.x, b.y, b.turn);
                BuildingDef def = content.building(b.type);
                if (def.traits.contains(DEFENSIVE) || def.is("trap")) {
                    p.busy = false;
                    p.begun = false;
                }
                layout.add(p);
            }
        }
        return layout;
    }

    /** What is put up for the first time counts as level 1, but only a fifth of it is there. */
    private static PlacedDef placed(Village.Building b, int x, int y, int turn) {
        PlacedDef p = new PlacedDef();
        p.type = b.type;
        p.level = Math.max(1, b.level);
        p.x = x;
        p.y = y;
        p.turn = turn;
        p.busy = b.job != null;
        p.begun = b.level == 0;
        return p;
    }

    /** What can be taken from a town. */
    public static final class Booty {
        /** It lies in the stores. */
        public Map<String, Long> stores = new TreeMap<>();
        /** What each store holds of a resource, with all that cannot be taken: by its first tile. Without it there is no more than what can be taken. */
        public Map<String, Map<Integer, Long>> lies = new TreeMap<>();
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
        int calls = rules.growth.tenths(attacker, "rally", edge.war) + 10 * edge.rally;
        int sooner = rules.gift(attacker, VillageRules.SOONER) + rules.growth.sum(attacker, "rally:seconds", edge.war);
        r.rallyPause = rallyPause(calls, sooner);
        int stays = rules.gift(attacker, VillageRules.STAYS);
        int longer = rules.growth.tenths(attacker, "rally:longer", edge.war);
        r.rallyFor = ticks(more(content.rules.rallyMs, longer));
        r.ultraFor = ticks(more(content.rules.ultraMs, longer));
        r.ultraSpeed = content.rules.ultraSpeed;
        r.ultraCover = content.rules.ultraCover;
        r.ultraDamage = content.rules.ultraDamage;
        r.ultraRate = content.rules.ultraRate;
        r.disarms = rules.growth.sum(attacker, "disarms", edge.war) > 0;
        r.stellar = STARS.stream().anyMatch(kind -> rules.growth.sum(attacker, kind, edge.war) > 0);
        r.rallyStays = stays == 0 ? 0 : ticks(stays * 1000);
        r.rallySpeed = content.rules.rallySpeed;
        r.markTicks = less(ticks(content.rules.markSeconds * 1000), edge.shield.of("foe:scan") - rules.growth.tenths(attacker, "scan:time", edge.war));
        r.mendTicks = ticks(1000);
        r.furyTicks = ticks(FURY_MS);
        r.attackerNation = attacker.nation;
        r.defenderNation = nation;
        for (KindDef k : content.growth.kinds) {
            if (k.id.startsWith(FOE) && k.side.equals(ATTACK)) {
                edge.foes.put(k.id.substring(FOE_LETTERS), rules.growth.tenths(attacker, k.id, edge.war));
            }
        }
        int arms = edge.arms + (edge.war ? rules.laws.sum(attacker, "warArms") : 0);
        for (Command.Levy one : rules.command.army(attacker)) {
            UnitDef u = content.unit(one.item);
            if (u == null) {
                r.tactics.add(tactic(r, content.tactic(one.item), attacker, arms, edge));
                continue;
            }
            int level = u.general ? attacker.generals.get(u.id).level : u.commander ? attacker.commanders.get(u.id) : attacker.unitLevel(u.id);
            Power power = power(u, attacker, edge, arms, one.detachment > 0);
            Village.Detachment d = one.detachment == 0 ? null : rules.command.detachment(attacker, attacker.loadout, one.detachment - 1);
            String leader = d == null ? u.id : d.leader;
            int rank = d == null ? 0 : attacker.commanders.getOrDefault(leader, 0);
            if (d != null) { // it has a rally of its own
                int own = rules.growth.sum(attacker, "rally:seconds:" + one.detachment, edge.war) + rules.command.buff(leader, rank, "detachment:rallysooner");
                r.rallyPauses = Arrays.copyOf(r.rallyPauses, Math.max(r.rallyPauses.length, one.detachment));
                r.rallyPauses[one.detachment - 1] = rallyPause(calls, sooner + own);
            }
            // what is said of the troops of a detachment holds without a commander as well, and what a commander can do alone holds beside the detachments too
            lead(power, leader, rank, leader.equals(u.id) ? level : 0, d == null ? new Lead() : new Lead(rules.growth, attacker, one.detachment, edge.war));
            int stat = enlist(r, u, level, attacker.nation, power, edge, one.count, false, one.detachment);
            follow(r, stat, leader, rank);
            bonds(r, stat, u, attacker, one.detachment, d != null && leader.equals(u.id), edge);
            TacticDef art = u.general ? artOf(attacker, u.id, edge.war) : null;
            if (art != null) {
                BattleRecord.TacticSlot does = art(r, art, u.artAt(level), attacker.nation, power(content.unit(art.also), attacker, edge, arms, false), edge);
                bonds(r, does.also, content.unit(art.also), attacker, 0, false, edge);
                does.by = r.army.size() - 1;
                r.tactics.add(does);
            }
        }
        lend(r, layoutEra(layout), attacker, edge);
        for (Village.Guest g : attacker.guests) { // what he has learned about his own troops is good for theirs too, only the laws of the front are not for them
            UnitDef u = content.unit(g.unit);
            Power power = power(u, attacker, edge, arms, true);
            power.speed += u.plane ? 0 : rules.growth.tenths(attacker, "speed:loose", edge.war);
            int stat = enlist(r, u, g.level, g.nation, power, edge, g.count, true, 0);
            r.army.getLast().from = g.from;
            r.army.getLast().nation = g.nation;
            bonds(r, stat, u, attacker, SENT, false, edge);
        }
        for (Host h : edge.allies) {
            UnitDef u = content.unit(h.unit);
            int stat = enlist(r, u, h.level, "", with(h, power(u, attacker, edge, arms + h.arms, false)), edge, h.count, true, 0);
            bonds(r, stat, u, attacker, 0, false, edge);
        }
        List<Integer> roads = new ArrayList<>();
        List<BuildingLevel> levels = new ArrayList<>();
        int sheltered = edge.shield.sheltered(Math.max(rules.land.sheltered(layout), edge.shield.roads)); // a War Base has none of its own
        TreeSet<Integer> linked = rules.land.network(layout).buildings;
        edge.town = layout;
        for (int i = 0; i < layout.size(); i++) { // roads are there to be seen; trees and mines have nothing to do with a battle
            PlacedDef p = layout.get(i);
            BuildingDef def = content.building(p.type);
            if (def.is(Land.ROAD)) {
                roads.add(p.y * r.gridSize + p.x);
                r.paved = p.level;
            } else if (!def.is(Land.YARD) && !(p.busy && def.is("trap"))) { // a trap somebody works on does not go off
                r.structures.add(structure(r, p, r.structures.size() + 1, sheltered, edge, p.linked || linked.contains(i)));
                levels.add(p.begun ? new BuildingLevel() : levelOf(p)); // nothing lies in a store that is not finished
            }
        }
        if (!edge.land.isEmpty()) {
            r.land = edge.land.stream().mapToInt(Integer::intValue).toArray();
            r.plot = content.rules.plotSize;
            r.margin = content.rules.margin;
            r.woods = content.rules.closedLand.stream().mapToInt(Integer::intValue).toArray();
        }
        for (Host h : edge.hosts) { // whoever a coalition sends does not live here
            if (h.from.equals(Goods.EMBASSY)) {
                BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
                UnitDef u = content.unit(h.unit);
                g.stat = weakened(r, u, h.level, h.nation, with(h, watching(u, edge.shield, 10 * h.arms)), frail(edge));
                g.count = h.count;
                r.rescuers.add(g);
            }
        }
        r.roads = roads.stream().mapToInt(Integer::intValue).toArray();
        List<Command.Duty> taken = rules.command.duties(attacker, Command.AWAY);
        int factory = rules.best(attacker, Command.DRONES);
        if (factory > 0 && attacker.fuelled && !taken.isEmpty()) {
            r.drones.add(drone(attacker, factory, taken, edge.war));
        }
        watchOver(r, edge.shield);
        spreadLoot(r, levels, booty);
        for (BattleRecord.StructureStat s : r.structures) {
            if (s.begun) {
                continue;
            }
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

    /** Steps between two rallies: so many tenths of a percent less, rounded to whole seconds, and then so many seconds less; but never less than all percentages together may leave. */
    private int rallyPause(int tenths, int sooner) {
        int usual = content.rules.rallySeconds;
        int whole = (int) Math.rint(usual * (1000 - tenths) / 1000.0);
        return ticks(Math.max(1000 * (whole - sooner), 10 * usual * (100 - Growth.MOST_OFF)));
    }

    /**
     * What some laws and coalitions of the attacker do in the middle of a battle for this one, and for whoever rides along: for his army and for everybody else who
     * fights for him. {@code detachment}: its number, 0 for troops in none, SENT for those of allies.
     */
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
            e.apartDamage = has.applyAsInt("rallied:damage:" + detachment);
            e.ralliedTiles = TENTH * rules.growth.tenths(v, "rallied:tiles:" + detachment, war);
            if (leads) {
                e.starDamage = has.applyAsInt("star:damage:" + detachment);
                e.starMends = has.applyAsInt("star:mends:" + detachment);
                e.starCount = has.applyAsInt("star:sends:" + detachment);
            }
        } else if (detachment == 0 && !u.called) {
            e.starDash = has.applyAsInt("star:speed");
            e.starDashFor = e.starDash == 0 ? 0 : ticks(b.starMs);
        }
        if (has.applyAsInt("ward") > 0) {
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
        if (e.lastFor + e.rallyMends + e.apartDamage + e.ralliedTiles + e.starDamage + e.starMends + e.starCount + e.starDash + e.wardEvery + e.pack + e.grudge + e.prize + e.standardReach == 0) {
            return;
        }
        if (e.starCount > 0) {
            UnitDef who = content.unit(b.starUnit);
            e.starStat = add(r, who, Math.max(1, v.unitLevel(who.id)), v.nation, power(who, v, edge, edge.arms, false), edge);
            bonds(r, e.starStat, who, v, 0, false, edge);
        }
        for (int i : party(r, stat)) { // whoever rides along belongs to it
            BattleRecord.UnitStat s = r.unitStats.get(i);
            bind(s, e, i == stat);
            if (content.unit(s.type).plane) { // two of them are for whoever is on the ground, also for those who have just jumped out of a plane
                s.extra.starDash = 0;
                s.extra.starDashFor = 0;
                s.extra.wardEvery = 0;
                s.extra.wardMost = 0;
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
        s.extra.apartDamage = e.apartDamage;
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

    /** The age of a town: the level of its Town Center. */
    private int layoutEra(List<PlacedDef> layout) {
        int era = 1;
        for (PlacedDef p : layout) {
            era = content.building(p.type).category.equals("core") ? Math.max(era, p.level) : era;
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
            r.raiders = add(r, u, Math.max(1, attacker.unitLevel(u.id)), attacker.nation, power(u, attacker, edge, edge.arms, false), edge);
            r.raidersCount = raiders;
            bonds(r, r.raiders, u, attacker, 0, false, edge);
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
            s.wave = u.wave + power.wave;
            s.waveMost = u.waveMost + power.room;
            s.waveFirst = u.waveFirstAt(level) == 0 ? 0 : ticks(u.waveFirstAt(level));
            s.waveEvery = wave(u.waveMs, left(power.waves), power.sooner, u.flies ? percent(u.waveMs, left(Growth.MOST_OFF)) : LET_OUT_MS);
            s.waveReach = u.waveReach;
        }
        if (power.heirs > 0) {
            UnitDef heir = content.unit(content.rules.bonds.heirUnit);
            s.extra.heir = add(r, heir, heir.top(u.at(level).era), nation, power.heir, edge);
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

    /**
     * By how much a commander makes whoever is in the detachment stronger, or himself, with what the town has learned about detachments. Whoever rides along belongs to it.
     * {@code rank} is the level of the commander in front of the detachment: 0 without one, or behind a general. {@code self} is the leader's own level, 0 for everybody else.
     */
    private void lead(Power p, String leader, int rank, int self, Lead more) {
        p.hp += 10 * buff(leader, rank, self, "hp") + more.hp + (self > 0 ? more.ownHp : rank > 0 ? more.ledHp : 0);
        p.damage += 10 * buff(leader, rank, self, "damage") + more.damage + (self > 0 ? more.ownDamage : rank > 0 ? more.ledDamage : 0);
        p.quick += 10 * buff(leader, rank, self, "rate") + more.quick;
        if (p.crew != null) {
            lead(p.crew, leader, rank, 0, more);
        }
    }

    /** What else a commander does for them. */
    private void follow(BattleRecord r, int stat, String leader, int rank) {
        for (int i : party(r, stat)) {
            BattleRecord.UnitStat s = r.unitStats.get(i);
            int self = s.type.equals(leader) ? s.level : 0;
            s.speed = percent(s.speed, 100 + buff(leader, rank, self, "speed"));
            s.sparedGround += buff(leader, rank, self, "coverunits");
            int guns = buff(leader, rank, self, "coverguns");
            s.spared = guns == 0 ? s.spared : new int[] {content.traits.indexOf("defensive"), guns + (s.spared.length == 0 ? 0 : s.spared[1])};
            s.steady |= buff(leader, rank, self, "steady") > 0;
            s.firm = buff(leader, rank, self, "firm") > 0 ? Integer.MAX_VALUE : s.firm;
            if (s.cannon != null) {
                s.cannon.range += 1000 * buff(leader, rank, self, "reach");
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
        /** Only for whoever follows a commander. */
        private int ledHp;
        private int ledDamage;

        Lead() {}

        Lead(Growth growth, Village owner, int number, boolean war) {
            hp = growth.tenths(owner, "hp:detachment:" + number, war);
            damage = growth.tenths(owner, "damage:detachment:" + number, war);
            ledHp = growth.tenths(owner, "hp:detachment", war);
            ledDamage = growth.tenths(owner, "damage:detachment", war);
            quick = growth.tenths(owner, "quick:detachment:" + number, war);
            ownHp = growth.tenths(owner, "hp:leader:" + number, war);
            ownDamage = growth.tenths(owner, "damage:leader:" + number, war);
        }
    }

    private int buff(String leader, int rank, int self, String kind) {
        return rules.command.buff(leader, rank, "detachment:" + kind) + rules.command.buff(leader, self, "own:" + kind);
    }

    // ------------------------------------------------------------------ drones

    private BattleRecord.DroneStat drone(Village attacker, int level, List<Command.Duty> duties, boolean war) {
        BattleRecord.DroneStat d = drone(0, level, duties);
        d.radius = more(d.radius, rules.growth.tenths(attacker, "drone:reach", war)) + TENTH * rules.growth.tenths(attacker, "drone:tiles", war);
        d.speed = more(d.speed, rules.growth.tenths(attacker, "drone:speed", war));
        d.pause = Math.max(1, d.pause - ticks(attacker, "drone:again", war));
        d.hp = content.drones.hp.get(Math.min(level, content.drones.hp.size()) - 1);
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
            house = s.type.equals(Command.DRONES) && !s.begun ? s : house;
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

    private BuildingLevel levelOf(PlacedDef p) {
        OutpostDef outpost = content.outpost(p.outpost);
        return outpost == null ? content.building(p.type).at(p.level) : outpost.has;
    }

    /** {@code sheltered}: what the roads add to the hitpoints of the Town Center. {@code linked}: a road leads from there to this building. */
    private BattleRecord.StructureStat structure(BattleRecord r, PlacedDef p, int id, int sheltered, Edge edge, boolean linked) {
        BuildingDef def = content.building(p.type);
        OutpostDef outpost = content.outpost(p.outpost);
        BuildingLevel lv = levelOf(p);
        Growth.Shield shield = edge.shield.over(content, p, edge.town, linked);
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
        long base = outpost == null ? def.hpAt(p.begun ? 0 : p.level, r.era) : lv.hp;
        long hp = base * (1000 + shield.solid(def) - weaker(edge, "strength:", def)) / 1000 + (def.category.equals("core") ? sheltered : 0);
        s.hp = (int) Math.max(hp, base * left(Growth.MOST_OFF) / 100);
        // every Town Center and every Parliament has a gun, but only some know how to fire it
        int cannon = def.id.equals(Laws.PARLIAMENT) ? shield.of("parliament:cannon") > 0 ? 100 : 0 : def.category.equals("core") ? shield.of(VillageRules.CANNON) / 10 : 100;
        List<String> words = outpost == null ? def.traits : outpost.traits;
        s.traits = traits(words);
        s.defends = def.traits.contains(DEFENDS) && (!def.category.equals("wonder") || p.level >= def.levels.size() && !p.busy);
        s.resists = words.contains(RESISTS);
        s.spared = !def.is("trap") && !def.is("wall") && !words.contains(TARGET);
        int grown = shield.sharp(def) - weaker(edge, "guns:", def);
        int blow = percent(lv.damage + (led(def, edge) ? lv.led : 0), cannon);
        s.damage = less(blow, -grown);
        s.busy = p.busy;
        s.begun = p.begun;
        if (p.busy) { // nobody shoots from a building site
            s.damage = 0;
        }
        s.bare = s.damage == 0 ? 0 : blow;
        s.grown = s.damage == 0 ? 0 : grown;
        int quick = shield.about("quick:", def) - weaker(edge, "quick:", def);
        s.period = shots(lv, quick, shield.about("sooner:", def));
        int farther = shield.about("farquick:", def);
        s.farPeriod = farther == 0 ? 0 : shots(lv, quick + farther, shield.about("sooner:", def));
        s.range = lv.range == 0 ? 0 : more(lv.range, shield.about("reach:", def)) + TENTH * shield.about("farther:", def);
        s.minRange = lv.minRange;
        s.flight = lv.flightMs == 0 ? 0 : ticks(lv.flightMs);
        s.near = lv.splash == 0 && lv.damage > 0 && shield.about("blasts:", def) > 0 ? BLASTS : 0;
        s.splash = lv.splash == 0 ? 0 : more(lv.splash, shield.about("splash:", def)) + TENTH * shield.about("wider:", def);
        s.scatter = lv.scatter;
        s.aims = lv.aims;
        s.firm = def.id.equals("airdefense"); // planes are what it is there for
        s.pulses = def.pulses;
        s.harder = harder(def);
        s.opens = def.opens;
        s.downs = def.downs;
        s.threat = less(lv.threat, shield.about("threat:", def));
        s.warns = lv.warns;
        s.farthest = def.farthest;
        s.blind = BLIND.contains(def.id);
        s.dulls = shield.dulling(def, lv);
        s.cone = def.cone;
        s.alertFor = lv.alertMs == 0 ? 0 : ticks(lv.alertMs);
        int slows = shield.about("slows:", def) / 10;
        s.slow = Math.min(Growth.SLOWEST, shield.slowing(def, lv) + slows);
        s.slowFor = lv.slowMs > 0 ? ticks(lv.slowMs) : slows > 0 ? ticks(SUPPRESSED_MS) : 0;
        s.alert = lv.alert;
        s.lure = lv.lure == 0 ? 0 : lv.lure + TENTH * shield.about("lures:", def);
        s.lureFor = lv.lureMs == 0 ? 0 : ticks(lv.lureMs);
        s.cover = shield.about("cover:", def) / 10;
        s.coverGround = (shield.about("coverground:", def) - weaker(edge, "coverground:", def)) / 10;
        s.coverPlanes = shield.about("coverplanes:", def) / 10;
        s.mends = more(shield.about("mends:", def), shield.about("heal:", def));
        s.farDamage = shield.about("fardamage:", def) / 10;
        for (int tiles : LONG_SHOTS) {
            int more = shield.about("damage" + tiles + ":", def) / 10;
            if (more > 0) {
                s.longDamage = more;
                s.longReach = 1000 * tiles;
            }
        }
        s.slows = shield.about("dazes:", def) / 10;
        s.slowsFor = s.slows == 0 ? 0 : ticks(DAZED_MS);
        bonds(r, s, def, r.era, edge);

        int extra = shield.about("guards:", def) / 10;
        boolean trap = def.is("trap");
        if (!lv.guard.isEmpty()) {
            UnitDef guard = content.unit(lv.guard);
            guard(r, s, guard, lv.guardLevel, r.defenderNation, equipped(guard, shield, part, def), frail(edge), lv.guardCount + extra, "");
            join(r, s, def, lv.era, shield, part, frail(edge));
            if (trap && lv.aims.equals("ground")) { // whoever lies in ambush hears the alarm as well, but a radar does not
                s.range = more(s.range, shield.of("alarm"));
            }
            boolean once = trap || lv.guardOnce > 0;
            s.endless = once ? 0 : s.guards.size();
            s.guardMost = once ? 0 : lv.guardCount + extra;
            s.guardFirstMore = once ? 0 : edge.more;
        } else if (def.id.equals(Laws.PARLIAMENT)) { // a law calls them again and again, and a better one calls more once the building has fallen
            UnitDef guard = content.unit(PARLIAMENT_GUARD);
            if (shield.of("parliament:guards") > 0) {
                guard(r, s, guard, lv.guardLevel, r.defenderNation, watching(guard, shield, 0), frail(edge), lv.guardCount, "");
                s.endless = 1;
                s.guardMost = lv.guardCount;
                s.guardFirstMore = edge.more;
            }
            if (extra > 0) {
                avenge(r, s, guard.id, lv.guardLevel, extra, r.defenderNation, watching(guard, shield, 0));
            }
        } else if (extra > 0 && def.id.equals(HOUSE)) { // one after the other, as good as the Command Post makes them
            UnitDef guard = content.unit(MILITIAMAN);
            guard(r, s, guard, Math.max(LEAST_MILITIA, taught(edge.town, WarBase.POST, guard.id)), r.defenderNation, watching(guard, shield, 0), frail(edge), extra, "");
            s.endless = 1;
            s.guardMost = content.rules.bonds.militiaMost;
            s.guardFirstMore = edge.more;
        } else if (extra > 0 && def.id.equals(CARAVAN)) { // the Town Center says how good they are
            UnitDef guard = content.unit(CARAVAN_GUARD);
            guard(r, s, guard, Math.max(1, taught(edge.town, CORE, guard.id)), r.defenderNation, watching(guard, shield, 0), frail(edge), extra, "");
            s.guards.getLast().ready = true;
        } else if (extra > 0 && MILITIA.containsKey(def.id)) {
            call(r, s, MILITIA.get(def.id), lv.era, extra, edge);
        } else if (extra > 0 && RESISTANCE.containsKey(def.id)) {
            rise(r, s, RESISTANCE.get(def.id), lv.era, extra, edge);
        } else if (extra > 0 && def.id.equals(VillageRules.BLACKSMITH)) {
            String best = rules.growth.smith(r.defenderNation);
            int level = taught(edge.town, WarBase.POST, POSTED + best);
            avenge(r, s, POSTED + best, level == 0 ? UNTAUGHT : level, content.rules.bonds.smiths.get(best), r.defenderNation, watching(content.unit(POSTED + best), edge.shield, 0));
            s.avengers.getLast().nation = r.defenderNation;
        }
        int reserves = def.category.equals("core") ? shield.of("reserves") / 10 : 0;
        if (reserves > 0) {
            UnitDef u = content.unit(RESERVES);
            guard(r, s, u, u.top(lv.era), r.defenderNation, watching(u, edge.shield, 0), frail(edge), reserves, "");
        }
        List<Host> allies = def.id.equals(SPHERE) ? edge.hosts.stream().filter(h -> h.from.equals(SPHERE)).toList() : List.of();
        Host drawn = allies.isEmpty() ? null : allies.get(new SplittableRandom(Long.parseLong(r.seed)).nextInt(allies.size()));
        int general = -1;
        for (Host h : def.id.equals(Goods.EMBASSY) ? List.<Host>of() : edge.hosts) { // whom a coalition sends comes from the edge of the map alone
            if (drawn != null && h != drawn && h.from.equals(SPHERE)) { // one coalition comes, not all of them
                continue;
            }
            if (h.from.equals(def.id) && h.role.equals(AVENGER)) {
                avenge(r, s, h.unit, h.level, h.count, h.nation, watching(content.unit(h.unit), shield, 10 * h.arms));
                s.avengers.getLast().nation = h.nation;
            } else if (h.from.equals(def.id)) {
                UnitDef u = content.unit(h.unit);
                Power power = with(h, watching(u, shield, 10 * h.arms));
                if (h.apart) {
                    power.hp -= shield.of("hp:" + u.id);
                    power.damage -= shield.of("damage:" + u.id);
                }
                guard(r, s, u, h.level, h.nation, power, u.general ? 0 : frail(edge), h.count, h.role);
                if (h.role.equals(DONATED)) {
                    s.guards.getLast().nation = h.nation;
                }
                int place = s.guards.size() - 1;
                if (u.general) { // one after the other
                    s.guards.getLast().follows = general < 0 ? 0 : place - general;
                    general = place;
                    escort(r, s, h, edge);
                }
                if (!h.art.isEmpty()) {
                    TacticDef art = content.tactic(h.art);
                    BattleRecord.TacticSlot does = art(r, art, u.artAt(h.level), h.nation, watching(content.unit(art.also), shield, 10 * h.arms), null);
                    does.waits = ticks(art.aloneMs);
                    r.unitStats.get(s.guards.get(place).stat).art = does;
                }
            }
        }
        if (p.busy) { // and nobody comes out of one, not even when it falls
            s.guards.clear();
            s.avengers.clear();
            s.endless = 0;
            s.guardMost = 0;
            s.guardFirstMore = 0;
        }
        if (!s.guards.isEmpty()) {
            boolean plain = lv.guard.isEmpty() || lv.guardOnce > 0;
            int alarm = shield.of("alarm");
            int sees = TENTH * shield.about("sees:", def);
            s.guardRange = plain || trap ? 0 : VillageRules.notices(def, lv.range + sees, alarm);
            int late = weaker(edge, "pace:", def) / 10; // attackers can hold them up
            int faster = edge.pace + shield.about("pace:", def) / 10 - late;
            int left = left(faster);
            int sooner = 100 * shield.about("sooner:", def);
            s.guardPeriod = plain ? 0 : trap ? beat(lv.periodMs, left) : wave(lv.periodMs, left, sooner, NEXT_WAVE_MS);
            int commanders = 0;
            for (BattleRecord.GuardGroup g : trap ? List.<BattleRecord.GuardGroup>of() : s.guards.subList(s.endless, s.guards.size())) {
                if (g.ready || g.role.equals(RETINUE)) { // they look out for nobody; and whoever comes along with a general does so one in every step
                    g.first = g.ready ? 0 : 100;
                    g.every = g.first;
                    continue;
                }
                List<Integer> how = lv.guardOnce > 0 ? List.of(lv.guardOnce, lv.guardFirstMs, lv.periodMs)
                        : content.rules.hosts.getOrDefault(def.id + ":" + g.role, content.rules.hosts.getOrDefault(def.id, content.rules.hosts.get("")));
                // neither commanders nor whoever allies have sent hear the alarm, and nobody in the Pentagon does
                g.reach = VillageRules.notices(def, how.get(0) + sees, def.id.equals(Growth.PENTAGON) || g.role.equals(COMMANDER) || g.role.equals(DONATED) ? 0 : alarm);
                g.first = how.get(1) == 0 ? 0 : beat(how.get(1), left);
                g.every = how.get(2) == 0 ? 0 : beat(how.get(2), left);
                if (g.role.equals(COMMANDER)) { // each of them one step behind the one before
                    g.first += 100 * commanders;
                    commanders++;
                }
                // Generals, commanders and whoever allies have sent do not get up for a helicopter; only the General of the Pentagon does
                boolean lives = def.id.equals(Growth.PENTAGON) || g.role.isEmpty();
                g.aims = !lives || lv.guardOnce > 0 && lv.damage > 0 ? "ground" : lv.guardOnce > 0 ? lv.aims : "ground+hover"; // in the campaign a gun reaches others than those for whom somebody comes out
            }
            s.empties = EMPTIES.contains(def.id);
            s.guardWave = lv.guardWave + shield.about("wave:", def) / 10;
            if (VillageRules.wordsFor(def).contains("guards")) {
                Content.BondsDef b = content.rules.bonds;
                s.waveCount = shield.about("archers:", def) / 10;
                s.evenCount = shield.about("second:", def) / 10;
                s.waveStat = s.waveCount + s.evenCount == 0 ? -1 : helper(r, b.waveUnit, lv.era, edge);
                s.firstCount = shield.of("cannons:guards") / 10;
                s.firstStat = s.firstCount == 0 ? -1 : helper(r, b.firstUnit, lv.era, edge);
            }
            s.guardFirst = lv.guardFirstMs == 0 ? 0 : wave(lv.guardFirstMs, left(faster + shield.about("first:", def) / 10), sooner, FIRST_WAVE_MS);
            if (plain && s.endless > 0) { // a House has neither range nor period, and in the Parliament they are those of its gun; the law of the latter counts in seconds, as many for the first wave as for every other
                List<Integer> how = content.rules.hosts.get(def.id);
                int law = how.get(2) * shield.about("pace:", def) / 1000;
                int others = left(edge.pace + (shield.of("pace:guards") - edge.foes.getOrDefault("pace:guards", 0)) / 10);
                s.guardRange = VillageRules.notices(def, how.get(0) + sees, alarm);
                s.guardFirst = wave(how.get(1), others, law, FIRST_WAVE_MS);
                s.guardPeriod = wave(how.get(2), others, law, NEXT_WAVE_MS);
                s.guards.get(0).aims = def.id.equals(HOUSE) ? "ground+hover" : "ground";
            }
        }
        return s;
    }

    /** Whether a general makes this building hit harder: he is there, or he defends it. How many of them there are does not matter. */
    private static boolean led(BuildingDef def, Edge edge) {
        boolean there = edge.led;
        for (Host h : edge.hosts) {
            there |= h.from.equals(def.id) && h.role.equals(GENERAL);
        }
        return there;
    }

    /** How long a wave takes: first the percentages, then whole seconds; but it never takes less than that. */
    private int wave(int ms, int left, int sooner, int least) {
        return beat(Math.max(least, percent(ms, left) - sooner), 100);
    }

    /** Adds somebody who only comes to help, as good as others in that age, and tells his number. */
    private int helper(BattleRecord r, String who, int era, Edge edge) {
        UnitDef u = content.unit(who);
        Power p = watching(u, edge.shield, 0);
        p.rush(edge.shield.of("dash:guards") / 10, ticks(RUSH_MS));
        return weakened(r, u, u.top(era), r.defenderNation, p, frail(edge));
    }

    private void avenge(BattleRecord r, BattleRecord.StructureStat s, String who, int level, int count, String nation, Power power) {
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        g.stat = add(r, content.unit(who), level, nation, power, null);
        g.count = count;
        s.avengers.add(g);
    }

    /** Somebody comes when it has fallen. */
    private void rise(BattleRecord r, BattleRecord.StructureStat s, String who, int era, int count, Edge edge) {
        UnitDef u = content.unit(who);
        avenge(r, s, who, trained(u, era, edge), count, r.defenderNation, watching(u, edge.shield, 0));
    }

    /** Who comes along with a general who defends the town, once somebody has learned that. */
    private void escort(BattleRecord r, BattleRecord.StructureStat s, Host general, Edge edge) {
        List<Content.RetinueDef> all = content.unit(general.unit).retinue;
        if (all.isEmpty() || edge.shield.of("guards:castle") <= 0) {
            return;
        }
        Content.RetinueDef who = all.get(edge.shield.of("gunners:castle") > 0 ? 1 : 0);
        UnitDef u = content.unit(who.unit);
        guard(r, s, u, who.levelAt(general.level), r.defenderNation, watching(u, edge.shield, 0), frail(edge), who.count, RETINUE);
        s.guards.getLast().follows = 1;
    }

    /** How good somebody is who comes out of a building that trains nobody: as the best building for that makes them, Machine Gun Infantry as the town has taught it, and all others as in that age. */
    private int trained(UnitDef u, int era, Edge edge) {
        String house = TRAINED.get(u.id);
        if (house == null) {
            return u.id.equals(GUNNER) && edge.shield.gunners > 0 ? edge.shield.gunners : u.top(era);
        }
        int best = 1;
        for (PlacedDef p : edge.town) {
            best = p.type.equals(house) && !p.begun ? Math.max(best, content.building(house).at(p.level).guardLevel) : best;
        }
        return best;
    }

    /** As good as the best building of that kind in this town makes them, 0 if there is none that does. */
    private int taught(List<PlacedDef> town, String house, String who) {
        int best = 0;
        for (PlacedDef p : town) {
            best = p.type.equals(house) && !p.begun ? Math.max(best, content.building(house).at(p.level).teaches.getOrDefault(who, 0)) : best;
        }
        return best;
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
            rise(r, s, who, era, sent, edge);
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

    /** Somebody who is no part of the building comes out of it. */
    private void call(BattleRecord r, BattleRecord.StructureStat s, String who, int era, int count, Edge edge) {
        UnitDef u = content.unit(who);
        guard(r, s, u, trained(u, era, edge), r.defenderNation, watching(u, edge.shield, 0), frail(edge), count, "");
    }

    /** By how much the attackers make this building weaker, in tenths. */
    private static int weaker(Edge edge, String verb, BuildingDef def) {
        int total = 0;
        for (String word : VillageRules.wordsFor(def)) {
            total += edge.foes.getOrDefault(verb + word, 0);
        }
        return total;
    }

    /** How much of their hitpoints they take from defenders, in tenths. */
    private static int frail(Edge edge) {
        return edge.foes.getOrDefault("guard:hp", 0);
    }

    /** How strong somebody is who defends this town. {@code arms} is what the building or whoever has sent them adds, in tenths. */
    private Power watching(UnitDef u, Growth.Shield shield, int arms) {
        boolean leads = u.general || u.commander;
        boolean trooper = !leads && u.traits.contains(TROOP);
        boolean taught = trooper || !leads && !u.facility.equals("airstrip"); // Interceptors learn nothing from the others
        Power p = new Power();
        int all = arms + (taught ? shield.of("guard") : 0) + (trooper ? shield.of("troops") : 0);
        p.hp = all + (taught ? guarded(shield, "hp:", u) : 0) + (!trooper && Growth.wordsFor(u).contains(Growth.GROUND) ? shield.of("guard:hp:ground") : 0);
        p.damage = all + (taught ? guarded(shield, "damage:", u) : leads ? 0 : shield.of("guard:damage:" + u.id));
        p.standard = u.commander ? shield.of("standard:cover") / 10 : 0;
        p.plusHp = trooper ? shield.of("plus:hp:" + u.id) : 0;
        p.plusDamage = trooper ? shield.of("plus:damage:" + u.id) : 0;
        p.speed = (u.flies || u.unhurried ? 0 : shield.of("guard:speed:all") + (trooper || leads ? shield.of("guard:speed:" + Growth.STAND_IN) : 0)) + (leads ? 0 : shield.of("guard:speed:" + u.id))
                + (trooper && !u.flies ? shield.of("speed:" + u.id) : 0);
        p.rush(u.commander ? shield.of("dash:leader") / 10 : 0, ticks(RUSH_MS));
        p.quick = u.general ? shield.of("quick:generals") + shield.of("quick:" + u.id) : leads ? 0 : shield.of("guard:quick:" + u.id) + (trooper ? shield.of("laden:quick:" + u.id) : 0) + (trooper ? shield.of("quick:" + u.id) + (u.traits.contains(SOLDIER) && !u.id.equals(SOLDIER) ? shield.of("quick:soldier") : 0) : shield.of("guard:quick:all"));
        p.explosion = shield.of("blast:" + u.id) / 10;
        return p;
    }

    /** What is said of all defenders, of those on foot or of the mounted ones, of their kin and of this one alone, in tenths. For a troop who defends counts what is said of all and what is said of troops. */
    private static int guarded(Growth.Shield shield, String verb, UnitDef u) {
        String of = "guard:" + verb;
        if (!u.traits.contains(TROOP)) {
            return shield.of(of + "all") + (u.traits.contains(ON_FOOT) ? shield.of(of + "infantry") : 0) + (u.traits.contains(MOUNTED) ? shield.of(of + "riders") : 0)
                    + shield.of(of + u.kin) + shield.of(of + u.id);
        }
        int total = shield.of(of + "all") + shield.of(verb + Growth.STAND_IN);
        for (String word : Growth.wordsFor(u)) {
            total += shield.of(verb + word);
        }
        return total;
    }

    /** The same for whoever belongs to this building: its munitions are theirs as well. */
    private Power equipped(UnitDef u, Growth.Shield shield, int arms, BuildingDef def) {
        Power p = watching(u, shield, arms);
        p.hp += shield.about("crew:hp:", def);
        p.damage += shield.about("crew:damage:", def);
        p.loyal = steps(shield.about("loyal:", def));
        p.firm = steps(shield.about("steady:", def));
        p.protect(steps(shield.about("safe:", def)));
        p.rush(VillageRules.wordsFor(def).contains("guards") ? shield.of("dash:guards") / 10 : 0, ticks(RUSH_MS));
        return p;
    }

    /** Munitions put others among the defenders of a building, who are there already: behind every third or fifth of them, and behind the last. */
    private void join(BattleRecord r, BattleRecord.StructureStat s, BuildingDef def, int era, Growth.Shield shield, int part, int frail) {
        boolean gunners = shield.about("gunners:", def) > 0;
        boolean decoys = shield.about("decoys:", def) > 0;
        if (!gunners && !decoys) {
            return;
        }
        UnitDef gunner = content.unit(GUNNER);
        UnitDef decoy = content.unit(Growth.DECOY);
        int first = gunners ? weakened(r, gunner, gunner.top(era), "", equipped(gunner, shield, part, def), frail) : -1;
        int second = decoys ? weakened(r, decoy, decoy.top(era), "", equipped(decoy, shield, part, def), frail) : -1;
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

    /** Adds a defender, from whose hitpoints the attackers know how to take so much. */
    private int weakened(BattleRecord r, UnitDef u, int level, String nation, Power power, int frail) {
        power.hp -= frail;
        return add(r, u, level, nation, power, null);
    }

    private void guard(BattleRecord r, BattleRecord.StructureStat s, UnitDef u, int level, String nation, Power power, int frail, int count, String role) {
        BattleRecord.GuardGroup g = new BattleRecord.GuardGroup();
        if (role.equals(COMMANDER)) {
            lead(power, u.id, 0, level, new Lead());
        }
        g.stat = weakened(r, u, level, nation, power, frail);
        g.count = count;
        g.role = role;
        if (role.equals(COMMANDER)) {
            follow(r, g.stat, u.id, 0);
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

    /** One bit for each word that some hit harder or softer. A word that is only asked for by name has none. */
    private int traits(Iterable<String> words) {
        int all = 0;
        for (String word : words) {
            int bit = content.traits.indexOf(word);
            all |= bit < 0 ? 0 : 1 << bit;
        }
        return all;
    }

    private int[] harder(BuildingDef def) {
        int[] all = new int[2 * def.harder.size()];
        int at = 0;
        for (Map.Entry<String, Integer> e : def.harder.entrySet()) {
            all[at++] = content.traits.indexOf(e.getKey());
            all[at++] = e.getValue();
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

    /**
     * The best generals in the Castle, as many as would ride out together, the one whom the player has sent there in the Pentagon, and every commander in the Town Center.
     * {@code rested}: whoever is hurt stays in bed.
     */
    private List<Host> leaders(Village v, int arms, boolean war, boolean rested) {
        List<Host> all = new ArrayList<>();
        List<String> generals = new ArrayList<>(v.generals.keySet());
        generals.removeIf(id -> rested && (v.generalsRest || v.generals.get(id).restUntil > 0));
        generals.sort((a, b) -> v.generals.get(b).level - v.generals.get(a).level);
        String stationed = generals.contains(v.stationed) && pentagon(v, war) ? v.stationed : "";
        generals.remove(stationed); // nobody is in two places
        int room = rules.best(v, Growth.CASTLE) == 0 ? 0 : 1 + rules.growth.sum(v, "most:generals", false);
        List<String> out = new ArrayList<>(generals.subList(0, Math.min(generals.size(), room)));
        if (!stationed.isEmpty()) {
            out.add(stationed);
        }
        for (String id : out) {
            Host h = host(id.equals(stationed) ? Growth.PENTAGON : Growth.CASTLE, id, v.generals.get(id).level, 1, arms, "", GENERAL);
            h.hp = rules.growth.total(v, "hp:", List.of(id, "generals"), war);
            h.damage = rules.growth.total(v, "damage:", List.of(id, "generals"), war);
            TacticDef art = artOf(v, id, war);
            h.art = art == null ? "" : art.id;
            all.add(h);
        }
        for (Map.Entry<String, Integer> e : v.commanders.entrySet()) {
            Host h = host(CORE, e.getKey(), e.getValue(), 1, 0, "", COMMANDER);
            h.hp = rules.growth.total(v, "hp:", List.of(e.getKey(), "commanders"), war);
            h.damage = rules.growth.total(v, "damage:", List.of(e.getKey(), "commanders"), war);
            all.add(h);
        }
        return all;
    }

    /** Whether a general can defend from the Pentagon. In a World War it has to stand in the War Base. */
    private boolean pentagon(Village v, boolean war) {
        boolean there = !war;
        for (Village.Building b : v.buildings) {
            there |= b.type.equals(Growth.PENTAGON) && rules.warBase.spot(v, b) >= 0;
        }
        return there && rules.posting(v);
    }

    /** One group of the nation's unique unit comes out of the Command Post. */
    private void posted(Village v, int more, List<Host> hosts) {
        Content.NationDef nation = content.nation(v.nation);
        String kind = nation == null ? "soldier" : nation.special.replaces;
        int post = rules.best(v, WarBase.POST);
        if (post > 0) {
            String wave = POSTED + kind;
            hosts.add(host(WarBase.POST, wave, content.building(WarBase.POST).at(post).teaches.get(wave), content.alliances.warGuards.get(kind) + more, 0, v.nation, ""));
        }
    }

    /** Who comes when a wonder of this town has fallen: unique soldiers of many nations, or twice as many as usual of a coalition that defends. All of the best ones are named: a battle draws one of them. */
    private List<Host> avengers(Village v) {
        List<Host> all = new ArrayList<>();
        for (Content.CrewDef c : content.building("unitednations").avengers) {
            if (rules.complete(v, "unitednations")) {
                all.add(host("unitednations", c.unit, c.level, c.count, 0, c.nation, AVENGER));
            }
        }
        List<Host> best = new ArrayList<>();
        for (Content.CoalitionDef c : content.coalitions) {
            int level = Math.min(c.levels.size(), v.unitLevel(c.id));
            if (c.side.equals("defence") && rules.best(v, Goods.EMBASSY) >= c.house && (best.isEmpty() || level >= best.get(0).level) && rules.complete(v, SPHERE)) {
                best.removeIf(h -> h.level < level);
                best.add(host(SPHERE, c.unit, level, 2 * c.levels.get(level - 1).count, 0, "", AVENGER));
            }
        }
        all.addAll(best);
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
                all.add(host("alliancegate", g.unit, g.level, g.count, 0, g.nation, DONATED));
            }
        }
        return all;
    }

    /**
     * Everybody who defends this town in a world war beside its own guards: troops donated by allies at the Alliance Gate,
     * its leaders, a wave of the nation's unique unit from the Command Post, troops of coalitions from the edge of the map, donated
     * troop tactics from the Stronghold. Whose building is not in the War Base stays at home.
     */
    public List<Host> hosts(Village v, int allianceLevel, List<Village.Guest> donated, Map<String, Integer> donatedTactics) {
        int era = rules.era(v);
        List<Host> all = new ArrayList<>();
        for (Village.Guest g : donated) {
            Host h = host("alliancegate", g.unit, g.level, g.count, 0, g.nation, DONATED);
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
            all.getLast().apart = t.apart;
            for (Content.CrewDef c : t.crew) {
                all.add(host(Goods.STRONGHOLD, c.unit, content.unit(c.unit).top(era), c.count * count, 0, "", ""));
            }
        });
        return all;
    }

    /** The War Base with the levels the buildings have now. Nothing is under work in it: only an Embassy that has never been finished stays as it is. What is not placed in it is left out. */
    public List<PlacedDef> warLayoutOf(Village v) {
        List<PlacedDef> layout = new ArrayList<>();
        TreeSet<Integer> linked = rules.land.network(v).buildings;
        for (Village.Building b : v.buildings) {
            int spot = (b.level > 0 || b.job != null) && !content.building(b.type).is(Land.YARD) ? rules.warBase.spot(v, b) : -1;
            if (spot >= 0) {
                PlacedDef p = placed(b, rules.warBase.tileX(spot), rules.warBase.tileY(spot), rules.warBase.turnAt(spot));
                p.begun &= b.type.equals(Goods.EMBASSY);
                p.busy = p.begun;
                p.linked = linked.contains(b.id);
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

    /** So many tenths of a percent less, as far as the rules allow, or more if there are fewer than none; what there is does not vanish. */
    private static int less(int value, int tenths) {
        return value == 0 ? 0 : Math.max(1, more(value, -Math.min(10 * Growth.MOST_OFF, tenths)));
    }

    /** From one shot of a building to the next: first one sum of percentages, then so many tenths of a second less. */
    private int shots(BuildingLevel lv, int quick, int sooner) {
        return beat(Math.max(0, more(lv.periodMs, -quick) - 100 * sooner), 100);
    }

    /** From one blow to the next, for whoever is so many tenths of a percent quicker. */
    private int pause(int ms, int quick) {
        return beat(more(ms, -quick), 100);
    }

    /** Tenths of a second, in steps. */
    private int steps(int tenths) {
        return tenths == 0 ? 0 : ticks(100 * tenths);
    }

    /** So many steps after the one in which it began a blow by hand is felt: that one counts already. */
    private int felt(int ms) {
        return ms == 0 ? 0 : ticks(ms) - 1;
    }

    /** What a town has learned as a number of seconds, in steps. */
    private int ticks(Village v, String kind, boolean war) {
        int seconds = rules.growth.sum(v, kind, war);
        return seconds == 0 ? 0 : ticks(seconds * 1000);
    }

    /** What makes one of the town's own troops better. {@code own} is what its alliance adds to all of them, in percent, {@code led}: they are in a detachment. */
    private Power power(UnitDef u, Village owner, Edge edge, int own, boolean led) {
        return power(u, owner, edge, own, led, false);
    }

    /** {@code apart}: see TacticDef. */
    private Power power(UnitDef u, Village owner, Edge edge, int own, boolean led, boolean apart) {
        boolean war = edge.war;
        int arms = own + (u.kin.equals(HIRED) ? edge.mercenaryArms : 0);
        String name = apart ? "" : u.id;
        List<String> words = Growth.wordsFor(u);
        words.set(0, name);
        if (!led && !u.plane) {
            words.add("loose");
            if (!u.called) {
                words.add("line");
            }
        }
        Power p = new Power();
        p.apart = apart;
        p.hp = (u.id.equals(Growth.DECOY) ? -rules.growth.undecoyed(owner, war) : 0) + 10 * arms + rules.growth.total(owner, "hp:", words, war);
        p.damage = 10 * (arms + (edge.raid ? owner.broken : 0) + (owner.victorious ? rules.bonus(owner.nation, VillageRules.VICTORY) : 0)) + rules.growth.total(owner, "damage:", words, war) + (u.heals ? rules.growth.tenths(owner, "healing", war) + 10 * edge.healing : 0);
        p.speed = rules.growth.tenths(owner, "speed", war) + rules.growth.total(owner, "speed:", moving(u, words), war);
        p.quick = rules.growth.total(owner, "quick:", words, war) + (u.traits.contains(SOLDIER) && !u.id.equals(SOLDIER) ? rules.growth.tenths(owner, "quick:soldier", war) : 0);
        p.reach = rules.growth.total(owner, "reach:", words, war);
        p.splash = rules.growth.total(owner, "splash:", words, war);
        p.farther = rules.growth.total(owner, "farther:", words, war);
        p.wider = rules.growth.total(owner, "wider:", words, war);
        p.plusHp = rules.growth.plus(owner, u, 0);
        p.plusDamage = rules.growth.plus(owner, u, 1);
        p.bonus = rules.growth.total(owner, "bonus:", words, war);
        p.outfights = rules.growth.total(owner, "outfights:", words, war);
        p.coverUnits = rules.growth.total(owner, "coverunits:", words, war) / 10;
        p.coverGuns = rules.growth.total(owner, "coverguns:", words, war) / 10;
        p.sparedRiders = rules.growth.total(owner, "coverriders:", words, war) / 10;
        p.marks = u.marks > 0 ? rules.growth.tenths(owner, "scan", war) : 0;
        p.room = u.lets.isEmpty() ? 0 : rules.growth.total(owner, "cargo:", words, war) / 10; // so many more at the same time
        p.brings = rules.growth.total(owner, "brings:", words, war) / 10;
        p.drops = rules.growth.total(owner, "drops:", words, war);
        p.volley = rules.growth.total(owner, "volley:", words, war) / 10;
        p.cargo = ((u.lets.isEmpty() ? rules.growth.total(owner, "cargo:", words, war) : 0) + rules.growth.total(owner, "survivor:", words, war)) / 10;
        if (Manufactory.laden(owner, name)) { // some have learned to make more of two munitions than of each by itself
            p.hp += rules.growth.tenths(owner, "munition:troops:hp", war);
            p.damage += rules.growth.tenths(owner, "munition:troops:damage", war);
            p.quick += u.facility.equals("airstrip") ? 0 : rules.growth.tenths(owner, "munition:troops:quick", war);
        }
        int best = Manufactory.best(owner, name); // and more of each of level 10 or higher
        p.hp += best * rules.growth.tenths(owner, "best:troops:hp", war);
        p.damage += best * rules.growth.tenths(owner, "best:troops:damage", war);
        p.escort = rules.growth.total(owner, "gunners:", words, war) / 10;
        int fervour = u.general ? content.alliances.perk(owner.allianceLevel, "generalRally") : 0;
        p.heirs = rules.growth.total(owner, "heirs:", words, war) / 10;
        p.waves = rules.growth.total(owner, "waves:", words, war) / 10;
        p.sooner = 100 * rules.growth.total(owner, "sooner:", words, war);
        p.wave = rules.growth.total(owner, "wave:", words, war) / 10;
        p.overWalls = rules.growth.total(owner, "overwalls:", words, war) > 0;
        p.extra = extra(new Told(owner, words, war), p.splash, p.escort > 0 || fervour > 0 || p.heirs > 0);
        if (p.extra != null) {
            p.extra.ralliedRate = fervour;
            int usual = u.rangeAt(Math.max(1, Math.min(owner.unitLevel(u.id), u.levels.size())));
            p.extra.ralliedReach += usual == 0 ? 0 : 100 * TENTH * rules.growth.total(owner, "ralliedfarther:", words, war) / usual;
            p.extra.breath = more(p.extra.breath, 10 * edge.healing);
            p.extra.mends = more(p.extra.mends, 10 * edge.healing);
            p.extra.homeMends = more(p.extra.homeMends, 10 * edge.healing);
        }
        if (!u.lets.isEmpty()) {
            p.crew = crew(u.lets, owner, words, edge, own, led);
        } else if (!u.cargo.isEmpty() || p.cargo > 0) {
            p.crew = crew(cargoOf(u), owner, words, edge, own, led);
        }
        if (p.escort > 0) {
            p.escorts = crew(GUNNER, owner, words, edge, own, led);
        }
        if (p.heirs > 0) {
            p.heir = power(content.unit(content.rules.bonds.heirUnit), owner, edge, own, led);
        }
        return p;
    }

    /** Whose speed is meant when something speaks of Generals or Transports: only those Generals who stay on the ground, and the Recon too. */
    private static List<String> moving(UnitDef u, List<String> words) {
        List<String> all = new ArrayList<>(words);
        if (u.general && u.flies) {
            all.remove("generals");
        } else if (u.id.equals("recon")) {
            all.add("transport");
        }
        return all;
    }

    /** What makes those better who get out of whoever is meant by these words. */
    private Power crew(String who, Village owner, List<String> words, Edge edge, int arms, boolean led) {
        Power p = power(content.unit(who), owner, edge, arms, led);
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
        e.homeMends = 10 * t.tenths("refits:"); // so much every second, not in ten of them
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
        for (int tiles : LONG_SHOTS) {
            int more = t.of("damage" + tiles + ":");
            if (more > 0) {
                e.longDamage = more;
                e.longReach = 1000 * tiles;
            }
        }
        e.hunts = t.of("hunts:");
        e.harder = t.of("breach:");
        return t.any || needed ? e : null;
    }

    /** The same, and what is for them alone. */
    private static Power with(Host h, Power p) {
        p.hp += h.hp;
        p.damage += h.damage;
        return p;
    }

    /** First what makes the unit special, then one sum of everything its town and alliance add and the other side takes off. */
    private BattleRecord.UnitStat unitStat(UnitDef u, int level, String nation, Power power, Edge edge) {
        boolean leads = u.general || u.commander;
        UnitLevel own = content.special(nation, u, level);
        UnitLevel lv = own != null ? own : u.at(level);
        BattleRecord.UnitStat s = new BattleRecord.UnitStat();
        s.type = u.id;
        s.level = level;
        int hp = power.hp;
        int damage = power.damage;
        int quick = power.quick;
        if (edge != null) { // they attack: what the defender has on display and has learned makes them weaker
            for (String who : List.of(u.general ? "generals" : u.commander ? "commanders" : u.facility, u.kin, power.apart ? "" : u.id)) { // "foe:hp:" alone says nothing
                hp -= edge.shield.of("foe:hp:" + who);
                damage -= edge.shield.of("foe:damage:" + who);
                quick -= edge.shield.of("foe:quick:" + who);
            }
        }
        s.hp = Math.max(more(lv.hp, hp) + power.plusHp, percent(lv.hp, left(Growth.MOST_OFF)));
        s.damage = less(lv.damage + power.plusDamage, -damage);
        s.bare = lv.damage + power.plusDamage;
        s.grown = s.bare == 0 ? 0 : damage;
        s.period = pause(own != null ? own.periodMs : u.periodAt(level), quick);
        s.beat = beat(own != null ? own.periodMs : u.periodAt(level), 100);
        s.quicker = quick;
        s.range = more(own != null ? own.range : u.rangeAt(level), power.reach) + TENTH * power.farther;
        int pace = edge == null && lv.homePace > 0 ? percent(u.speedAt(level), lv.homePace) : u.speedAt(level); // some generals are faster while they defend
        s.speed = more(pace, power.speed) * content.rules.tickMs / 1000;
        Content.ShotDef shot = own != null && own.shot != null ? own.shot : u.shotAt(level);
        int lands = shot == null ? 0 : ticks(shot.landsMs);
        s.flight = shot == null || u.gunRange > 0 ? felt(u.blowMs) : lands; // whoever has a gun beside lays a charge by hand
        s.gunFlight = u.gunRange > 0 ? lands : 0;
        s.fires = shot == null || shot.leavesMs == 0 ? 0 : ticks(shot.leavesMs);
        s.splash = u.splash + power.wider == 0 || u.rams ? 0 : more(u.splash, power.splash) + TENTH * power.wider;
        if (u.rams) { // what makes a blast wider makes the first charge wider
            s.charge = lv.charge == 0 ? 0 : lv.charge + power.plusDamage;
            s.chargeReach = lv.chargeReach + TENTH * power.wider;
            s.chargeAll = lv.charge > 0;
        }
        s.spared = lv.spared == 0 ? s.spared : new int[] {content.traits.indexOf("defensive"), lv.spared};
        s.heals = u.heals;
        s.prefer = u.prefer;
        s.seeks = u.prefer.equals("storage") ? traits(List.of("resource")) : u.prefer.equals("defence") ? traits(List.of("defensive")) : 0;
        s.traits = traits(u.traits);
        s.heavy = u.heavy;
        s.against = against(own != null && own.against != null ? own.against : u.againstAt(level), power);
        s.rockets = arm(lv.rockets, power);
        s.cannon = edge == null ? null : arm(lv.cannon, power); // whoever defends leaves it alone
        s.coverUnits = power.coverUnits;
        s.coverGuns = power.coverGuns;
        s.rides = u.traits.contains(MOUNTED) || u.id.equals("bunkertank");
        s.sparedRiders = power.sparedRiders;
        s.flies = u.flies;
        s.hovers = u.hovers;
        s.unheard = u.unheard;
        s.aims = u.aimsAt(level);
        s.space = leads ? 10 : Math.max(1, u.spaceAt(level));
        s.sneaks = u.sneaks;
        s.wide = u.wide;
        s.loyal = leads;
        s.loyalFor = power.loyal;
        s.firm = power.firm;
        s.extra = power.extra;
        if (power.explosion > 0) {
            s.extra = s.extra == null ? new BattleRecord.ExtraStat() : s.extra;
            s.extra.blast = percent(lv.damage, power.explosion);
            s.extra.blastReach = EXPLOSION_REACH;
        }
        s.general = u.general;
        s.leads = leads;
        s.factory = u.facility.equals("factory");
        s.mounted = u.mounted;
        s.marks = (10 * u.marks + power.marks) / 10;
        s.markTenths = (10 * u.marks + power.marks) % 10;
        s.leaves = u.leaves;
        if (edge != null && u.brings > 0) { // whoever defends only heals
            s.brings = u.brings + power.brings;
            s.drops = more(u.drops, power.drops);
        }
        s.ultra = u.ultra;
        s.rams = u.rams;
        s.stolid = u.stolid;
        s.sighted = u.sighted && !power.overWalls;
        s.looks = u.looks;
        s.lobs = u.lobs;
        s.bombards = u.bombards;
        s.cone = u.cone;
        s.rooted = u.rooted;
        s.intercepts = u.intercepts;
        s.minRange = u.minRange;
        s.strip = u.strip;
        s.volley = u.volley == 0 ? 0 : u.volley + power.volley;
        s.volleyWide = u.volleyWide;
        s.twice = u.twice;
        s.bombsFrom = u.bombsFrom;
        Content.PinDef pins = u.pinsAt(level);
        if (pins != null) {
            s.pinDamage = pins.damage;
            s.pinSpeed = pins.speed;
            s.pinFor = ticks(pins.ms);
        }
        s.quarry = u.quarry.isEmpty() ? 0 : traits(List.of(u.quarry));
        s.quarryReach = u.quarryReach;
        s.gunRange = u.gunRange;
        s.gunPeriod = u.gunMs == 0 ? 0 : beat(u.gunMs, 100);
        s.plane = u.plane;
        s.bombs = u.bombs;
        s.runs = u.runs;
        s.strafe = more(u.strafe, power.speed); // a faster plane needs more room to turn
        s.stallFor = u.stallMs == 0 ? 0 : ticks(u.stallMs);
        s.waveEvery = u.restMs == 0 ? 0 : wave(u.restMs, left(power.waves), power.sooner, percent(u.restMs, left(Growth.MOST_OFF)));
        s.danger = u.sneaks ? 0 : u.plane ? PLANE_DANGER * s.space : s.space;
        return s;
    }

    private int[] against(Map<String, Integer> against, Power power) {
        boolean outfights = power.outfights > 0 && !against.containsKey(ON_FOOT);
        int[] all = new int[2 * against.size() + (outfights ? 2 : 0)];
        int at = 0;
        for (Map.Entry<String, Integer> e : against.entrySet()) {
            int blow = e.getValue() > 100 || against.size() == 1 ? e.getValue() + 10 * power.bonus : e.getValue(); // once more as much for every 1
            all[at++] = content.traits.indexOf(e.getKey());
            all[at++] = e.getKey().equals(ON_FOOT) ? more(blow, power.outfights) : blow;
        }
        if (outfights) {
            all[at++] = content.traits.indexOf(ON_FOOT);
            all[at] = more(100, power.outfights);
        }
        return all;
    }

    /** A second weapon. What makes its owner's shots hit harder, farther and wider does so with its own. */
    private BattleRecord.WeaponStat arm(Content.WeaponDef def, Power power) {
        if (def == null) {
            return null;
        }
        BattleRecord.WeaponStat w = new BattleRecord.WeaponStat();
        w.type = def.like;
        w.damage = def.damage + power.plusDamage;
        w.period = beat(def.periodMs, 100);
        w.range = more(def.range, power.reach) + TENTH * power.farther;
        w.flight = ticks(def.shot.landsMs);
        w.splash = def.splash == 0 ? 0 : more(def.splash, power.splash) + TENTH * power.wider;
        w.against = against(def.against, power);
        return w;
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

    /** What only this general can do in a battle, as well as his owner has learned it; null for nothing. */
    private TacticDef artOf(Village owner, String general, boolean war) {
        TacticDef best = null;
        for (TacticDef t : content.tactics) {
            best = t.general.equals(general) && rules.growth.sum(owner, t.learned, war) > 0 ? t : best;
        }
        return best;
    }

    /** The same for a record, at this level of his art. {@code joins} is what makes those better who come to him; {@code edge} is null if he defends. */
    private BattleRecord.TacticSlot art(BattleRecord r, TacticDef def, int level, String nation, Power joins, Edge edge) {
        BattleRecord.TacticSlot s = new BattleRecord.TacticSlot();
        s.type = def.id;
        s.level = level;
        s.kind = def.kind;
        s.radius = at(def.radii, level, def.radius);
        s.rate = at(def.rates, level, 0);
        s.lasts = ticks(at(def.lasts, level, 0));
        s.also = add(r, content.unit(def.also), level, nation, joins, edge);
        s.alsoCount = def.alsoCount;
        s.again = def.againMs == 0 ? 0 : ticks(def.againMs);
        s.count = 1;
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
        s.waits = def.waitMs == 0 ? 0 : ticks(less(def.waitMs, rules.growth.tenths(attacker, "wait:" + def.id, edge.war)));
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
                Power power = power(u, attacker, edge, arms, false, def.apart);
                s.stat = add(r, u, def.unitLevels.isEmpty() ? u.top(rules.era(attacker)) : at(def.unitLevels, level, 1), attacker.nation, power, edge);
                bonds(r, s.stat, u, attacker, 0, false, edge);
                if (!def.also.isEmpty()) {
                    UnitDef also = content.unit(def.also);
                    s.also = add(r, also, also.top(rules.era(attacker)), attacker.nation, power(also, attacker, edge, arms, false), edge);
                    bonds(r, s.also, also, attacker, 0, false, edge);
                    s.alsoCount = def.alsoCount;
                }
                for (Content.CrewDef c : def.crew) {
                    UnitDef other = content.unit(c.unit);
                    BattleRecord.CrewStat more = new BattleRecord.CrewStat();
                    more.stat = add(r, other, c.level, attacker.nation, power(other, attacker, edge, arms, false), edge);
                    bonds(r, more.stat, other, attacker, 0, false, edge);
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
                s.amount = ticks(less(s.amount, shorter - stronger - longer) + 1000 * rules.growth.sum(attacker, "seconds:" + def.id, edge.war));
                break;
            case "shelter":
                s.lasts = ticks(less(lasts, shorter - stronger - longer));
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

    /** What can be taken is taken from every store by the same part of what lies there. */
    private void spreadLoot(BattleRecord r, List<BuildingLevel> levels, Booty booty) {
        int many = r.structures.size();
        for (int k = 0; k < content.resources.size(); k++) {
            String res = content.resources.get(k).id;
            long left = booty.stores.getOrDefault(res, 0L);
            Map<Integer, Long> known = booty.lies.get(res);
            long[] lies = new long[many];
            for (int i = 0; i < many; i++) {
                BattleRecord.StructureStat s = r.structures.get(i);
                lies[i] = known == null ? levels.get(i).stores.getOrDefault(res, 0L) : known.getOrDefault(s.y * r.gridSize + s.x, 0L);
            }
            lies = known == null ? VillageRules.spread(left, lies) : lies;
            long all = 0;
            for (long one : lies) {
                all += one;
            }
            long offer = left;
            for (int i = 0; i < many && all > 0; i++) {
                r.structures.get(i).loot[k] = Math.min(left, (offer * lies[i] + all - 1) / all);
                left -= r.structures.get(i).loot[k];
            }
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
