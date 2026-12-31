package com.astra.sim;

import java.util.ArrayList;
import java.util.List;

/**
 * Every input of a battle, frozen when the battle is offered. A battle or replay reads
 * nothing else: no live content, no live village, no clock (research C10 rule 6).
 */
public final class BattleRecord {
    /** Raise when any simulation rule changes. Records of a version that is not known are refused, never guessed at: raise the protocol too. */
    public static final int SIM_VERSION = 12;
    /** Whoever walks stays on the way that was found, even if a wall falls somewhere else. Before, everybody looked for a new one. */
    public static final int KEEPS_WAY = 6;
    /** From this version on a general counts as returned only who never came onto the field. */
    public static final int TRAINED_GENERALS = 8;
    /** From this version on everything goes as the documentation of the research has it: see Battle. */
    public static final int DOCUMENTED = 9;
    /** From this version on gunners get out of a carrier with every wave, and archers come with a wave only if there is one. */
    public static final int ACCOMPANIED = 10;
    /** From this version on whoever is there takes part: guards come out where there is a way for them, planes are repaired while they wait, and given ones do what others do who were given. */
    public static final int TAKING_PART = 11;
    /** From this version on nobody is hidden by the gate or the wall he stands on, Barbed Wire gives back a part of what a wall has lost, and trade goods that have fallen out stay out. */
    public static final int IN_THE_GATE = 12;
    /** Records from this version on are still played as they were. */
    public static final int OLDEST = 5;

    public static boolean known(int version) {
        return version >= OLDEST && version <= SIM_VERSION;
    }

    public int simVersion = SIM_VERSION;
    public String contentVersion = "";
    /** Issued by the server. Kept as text so no JSON reader can round it. */
    public String seed = "0";
    public int gridSize;
    public int tickMs;
    public int maxTicks;
    public int deployGap;
    /** What a way through a wall costs whoever has to break it, and what one's own people take on before they climb over it. */
    public int wallCost;
    public int climbCost;
    /**
     * From version 8 on a wall costs more the farther away the target is, and less the more already work on it: these weigh the distance for those who strike from
     * afar and those who do not, and the price of a tile lies between so many times the usual one. All zero: wallCost.
     */
    public int wallRanged;
    public int wallMelee;
    public int wallLeast;
    public int wallMost;
    /** The first trap of each type that would go off does not. */
    public boolean disarms;
    /** Who comes out of the woods when the first of the attackers does, as an index into unitStats, and how many. */
    public int raiders = -1;
    public int raidersCount;
    /** Somebody gains by the stars that are won during the battle. */
    public boolean stellar;
    /** Destroyed shares, in percent, that earn a star each. */
    public int[] starShares = new int[0];
    /** A building that falls within so many steps earns a star for a quick victory, if there is any other. */
    public int quickTicks;
    /** Steps between two rallies, and how many percent faster everybody goes there. */
    public int rallyPause;
    public int rallySpeed;
    /** Since version 11: the same pause for the rally of each detachment, which calls nobody else. The first is that of detachment 1. */
    public int[] rallyPauses = new int[0];
    /** For so many steps they are faster; 0 as long as they are on the way. */
    public int rallyFor;
    /** So many steps it still counts as called after it has arrived. */
    public int rallyStays;
    /** Some hear a rally better than others: so many percent faster, for so many steps, and while they run they take so many percent less, strike harder and more often. */
    public int ultraSpeed;
    public int ultraFor;
    public int ultraCover;
    public int ultraDamage;
    public int ultraRate;
    /** So many steps a building stays marked. */
    public int markTicks;
    /** Steps after which whatever mends by itself has mended a little again, and after which fury grows. */
    public int mendTicks = 1;
    public int furyTicks = 1;
    /** The age of the town that is attacked. */
    public int era;
    /** Only for the pictures and names; what a nation changes is in the values already. Empty if there is none. */
    public String attackerNation = "";
    public String defenderNation = "";
    /** Tiles with a road, row by row over the ground, and its level. Only for the pictures. */
    public int[] roads = new int[0];
    public int paved;
    /** Their ids count from 1. */
    public List<StructureStat> structures = new ArrayList<>();
    public List<UnitStat> unitStats = new ArrayList<>();
    public List<ArmySlot> army = new ArrayList<>();
    public List<TacticSlot> tactics = new ArrayList<>();
    /** One at most for each side. */
    /** What goes off by itself where a tower of the defender falls, where a decoy of the attacker does, and where one of the attacker's planes lets troops out; or null. */
    public TacticSlot towerCast;
    public TacticSlot decoyCast;
    public TacticSlot landingCast;
    /**
     * Troops of coalitions that help the defender: they come from the edge of the map, one after the other, as soon as one of the attackers stands on the ground. Since version 11
     * helicopters count as well, and Paratroopers do not.
     */
    public List<GuardGroup> rescuers = new ArrayList<>();
    /** The land that belongs to the town, as numbers of plots, and how many tiles one of them is wide: elsewhere every step costs twice as much. Empty: everything is alike. */
    public int[] land = new int[0];
    public int plot;
    /** So many tiles around it belong to nobody. */
    public int margin;
    /** The plots that nobody can ever clear. */
    public int[] woods = new int[0];
    /** Nobody looks at the clock: the town is in its first age. The battle still ends after maxTicks, so that none lasts for ever. */
    public boolean untimed;
    /** The first wall that falls calls out everybody in the buildings within that range. */
    public int wallAlert;
    public List<DroneStat> drones = new ArrayList<>();
    /** Which trade goods lie there to be taken, in the order in which they fall out. */
    public List<String> wares = new ArrayList<>();

    /**
     * Distances in thousandths of a tile, durations in steps. Whatever happens again and again (period, guardPeriod, every)
     * counts in hundredths of a step, so that its rate does not depend on how long a step is.
     */
    public static final class StructureStat {
        public int id;
        public String type = "";
        public int level;
        /** It is being upgraded. Only for the pictures: that it does not shoot and that nobody comes out is in the values already. */
        public boolean busy;
        /** It is put up for the first time. Only for the pictures as well: its level is 1 then. */
        public boolean begun;
        /** core, defence, storage, wall, trap or other. */
        public String kind = "other";
        /** What it is for whoever hits some things harder than others: one bit for each word in Content.traits. */
        public int traits;
        /** Since version 11: it has to fall, with all others that do, before an army comes home. Before, that was asked of the kind "defence" alone. */
        public boolean defends;
        /** Since version 11: nobody aims at it, nothing hurts it, and it does not count when somebody asks how much of the town has fallen. It is in the way like any other building, until the end. */
        public boolean spared;
        /** Tactics do little to it. */
        public boolean resists;
        public int x;
        public int y;
        public int size;
        /** How often it has been turned, for the pictures, and the tiles of its square on which it does not stand: one bit for each, row by row. */
        public int turn;
        public int court;
        public int hp;
        public int damage;
        public int period;
        public int range;
        public int minRange;
        public int flight;
        public int splash;
        /** Since version 10: a shot that hits one, but everybody else that near feels it as well. */
        public int near;
        public int scatter;
        /** It strikes everybody within its range at once. */
        public boolean pulses;
        /** It waits until those within its range are worth so much, counted in room for troops. From version 9 on: until all who have come are worth so much, and then it never stops. */
        public int threat;
        /** So much sooner it can be seen that it will. */
        public int warns;
        /** It takes aim at whoever is farthest away. */
        public boolean farthest;
        /** It cannot see whoever sneaks. */
        public boolean blind;
        /** Who comes out while attackers are within that range: one group after the other, one guard in each period. Out of a trap they come when it springs. */
        public List<GuardGroup> guards = new ArrayList<>();
        public int guardPeriod;
        /** So many come out together, one if nothing is said, and the first of them so long after they have seen somebody. */
        public int guardWave;
        public int guardFirst;
        public int guardRange;
        /** From version 9 on: so many of the groups come again and again, as long as somebody is near, but there are never more of them on the field at the same time than this. */
        public int endless;
        public int guardMost;
        /** So many more come out in the first wave, if there may be so many at once. */
        public int guardFirstMore;
        /** Since version 11: whoever has not come out of it yet does when it falls. Generals always do. */
        public boolean empties;
        /** It counts as a tower: something of the attacker may go off where it falls. */
        public boolean tower;
        /** What it can hit: all, ground or air. Since version 11 helicopters are neither of the two, and there are ground+hover and air+hover. */
        public String aims = "all";
        /** Since version 11: no hit of a plane slows down its work. */
        public boolean firm;
        /** A wall that opens for the town's own people. */
        public boolean opens;
        /** Attackers are so many percent slower where a trap has sprung, for so many steps, and over the rubble of a wall. */
        public int slow;
        public int slowFor;
        /** Whoever it slows strikes so many percent less hard as well. */
        public int dulls;
        /** What it does only goes one way: a quarter of a circle towards whoever has set it off. */
        public boolean cone;
        /** A trap that calls out everybody in the buildings within that range. */
        public int alert;
        /** A trap that draws attackers within that range to itself, for so many steps. */
        public int lure;
        public int lureFor;
        /** A trap that brings down drones. */
        public boolean downs;
        /** What an attacker can take: food, gold, oil, and how many trade goods. */
        public long[] loot = new long[3];
        public int wares;
        /** From here on what munitions add. Percent less from every blow, and from those of troops on the ground and of planes besides. */
        public int cover;
        public int coverGround;
        public int coverPlanes;
        /** Ten-thousandths of its hitpoints come back each time. */
        public int mends;
        /** Percent more against whoever is at least three tiles away. Since version 11 the time between two shots at somebody there; 0 if it is as ever. */
        public int farRate;
        public int farDamage;
        public int farPeriod;
        /** Since version 11: the damage without any percent in it, and what those are, in tenths. Whatever a battle adds or takes off belongs to the same sum. 0 if there are none. */
        public int bare;
        public int grown;
        /** Since version 11: so many percent more against whoever is at least so far away, beside the others. */
        public int longDamage;
        public int longReach;
        /** Since version 11, pairs: a trait, and by how many tenths of a percent its blows hurt whoever has it more, whatever else makes them stronger. */
        public int[] harder = new int[0];
        /** Since version 11: whoever a shot of a defense hits is so many percent slower for so many steps. */
        public int slows;
        public int slowsFor;
        /** Who comes out when it has fallen. */
        public List<GuardGroup> avengers = new ArrayList<>();
        /** Who comes with every wave of its guards, and who with the first one only: indexes into unitStats, and how many. */
        public int waveStat = -1;
        public int waveCount;
        /** Since version 11: so many more of those who come with every wave do with every second one. */
        public int evenCount;
        public int firstStat = -1;
        public int firstCount;
        /** Once in so many steps a shot counts so many percent more. */
        public int surge;
        public int surgeEvery;
        /** A trap is ready again after so many steps; 0 for never. */
        public int rearms;
        /** Whoever such a trap has called out strikes so many percent more often, and is so many percent faster. */
        public int alertRate;
        public int alertSpeed;
        /** For so many steps; 0 for ever, as it was up to version 8. */
        public int alertFor;
        /** Attackers on the ground within that distance are so many percent slower for as long as it stands. */
        public int holds;
        public int holdReach;
        /** So many hitpoints for every defender within that distance, once in so many steps. */
        public int tends;
        public int tendReach;
        public int tendEvery;
    }

    public static final class GuardGroup {
        /** Index into unitStats. */
        public int stat;
        public int count;
        /** Empty for the building's own; otherwise general, retinue for whoever comes along with one, commander or donated. */
        public String role = "";
        /** From version 9 on, for a group that comes once: how near an attacker has to be, the time from then until the first one, and from one to the next. 0 for all at once. */
        public int reach;
        public int first;
        public int every;
        /** They come out with whoever is in front of them in the line, and take nobody's place. */
        public boolean along;
        /** Since version 11: their time begins when those have come out who are so many places in front of them in the line, and nobody has to be near any more. 0 for nobody. */
        public int follows;
        /** Since version 11: they stand beside the building as soon as the battle begins. */
        public boolean ready;
        /** Since version 11: for whom they come out, if that is not whom the building can hit. */
        public String aims = "";
        /** Only for the pictures: whose clothes they wear, if it is not the nation of the town. */
        public String nation = "";
    }

    public static final class UnitStat {
        public String type = "";
        public int level;
        /** Room it needs, which is also how dangerous it looks to a silo. */
        public int space = 1;
        public int hp;
        public int damage;
        public int period;
        public int range;
        /** Thousandths of a tile per step. */
        public int speed;
        public int flight;
        public int splash;
        public boolean heals;
        /** any, defence, storage or ally; from version 9 on also building, and guards, for whom the way to a defender counts half. */
        public String prefer = "any";
        /** Buildings with one of these traits come first, for whoever prefers some. */
        public int seeks;
        /** What it is for whoever hits some things harder than others. */
        public int traits;
        /** Pairs: a trait, and what a blow counts against whoever has it, in percent. */
        public int[] against = new int[0];
        /** Up to version 6: the same for one kind of building. */
        public String bonusKind = "";
        public int bonusPercent = 100;
        /** Goes straight over everything; only what aims at the air can hit it. */
        public boolean flies;
        public String aims = "all";
        /** Gets over walls and through gates without breaking them. */
        public boolean sneaks;
        /** Since version 11: two tiles wide or more, so that the edges of houses are in its way. */
        public boolean wide;
        /** Nothing slows it. */
        public boolean steady;
        /** Nobody can make it change sides. Since version 11 for some that is so only for so many steps after they have come. */
        public boolean loyal;
        public int loyalFor;
        /** Who it is, as far as directives ask: from the Factory, on horses or wheels, a general. */
        public boolean factory;
        /** Slow to run: a rush makes them faster by less. */
        public boolean heavy;
        public boolean mounted;
        public boolean general;
        /** Percent less from the blows of troops, and from those of buildings: since version 11 only of defenses, and neither the Town Center nor a trap is one. */
        public int coverUnits;
        public int coverGuns;
        /** Since version 11: a defender on a horse or in a Heavy Tank, and by how many percent less the blows of those hurt, whatever else covers against them. */
        public boolean rides;
        public int sparedRiders;
        /** Buildings it hits take so many percent more for a while. Since version 11 so many tenths of a percent come on top, and it multiplies whatever hits them. */
        public int marks;
        public int markTenths;
        /** Since version 11: see StructureStat. */
        public int bare;
        public int grown;
        /** Since version 11: the same for the time between two blows: without any percent in it, and by how many tenths of a percent it is less. */
        public int beat;
        public int quicker;
        /** Since version 11: what it has for buildings instead of its usual weapon, and what it fires beside that one; null for nothing. */
        public WeaponStat rockets;
        public WeaponStat cannon;
        /** Since version 11, pairs: a trait of a building, and by how many percent less its shots hurt, whatever else covers against them. */
        public int[] spared = new int[0];
        /** Since version 11: the same against troops on the ground. */
        public int sparedGround;
        /** Since version 11: what a general who defends does for himself and everybody around him, the first time so many steps after he has come; null for nothing. */
        public TacticSlot art;
        /** Since version 11, for whoever rams: a blow on a wall is worth so much, 0 for what any other is worth; the first one of all is felt so far around it, by everybody and everything or only by walls. */
        public int charge;
        public int chargeReach;
        public boolean chargeAll;
        /** Whom it carries, as an index into unitStats, and how many; -1 for nobody. */
        public int cargo = -1;
        public int cargoCount;
        /** A plane that drops them and flies home. */
        public boolean leaves;
        /** Since version 11: it comes in from the edge, and once it is where it was sent it heals. Others of the army, of so much room altogether, can get down from it, so far away from it at most. */
        public int brings;
        public int drops;
        /** Since version 11: a general or a commander, for whom there is no room in it. */
        public boolean leads;
        /** They stay inside until it is destroyed. */
        public boolean stays;
        /** Lets others out again and again: who, how many at once, how many of them there can be at the same time, steps until the first, and hundredths of a step between two. */
        public int lets = -1;
        public int wave;
        public int waveMost;
        public int waveFirst;
        public int waveEvery;
        /** Only as soon as its target is so near; 0 for wherever it is. */
        public int waveReach;
        /** Hears a rally better than others. */
        public boolean ultra;
        /** Made to break walls. */
        public boolean rams;
        /** From here on: since version 9. What it adds to the danger that wakes a Missile Silo. */
        public int danger;
        /** Never turns on whoever has struck it, and answers no call. */
        public boolean stolid;
        /** Has to see whom it strikes: no wall and no building in between. */
        public boolean sighted;
        /** Looks for defenders every now and then while it works on a building. */
        public boolean looks;
        /** Its shells do less the farther away somebody stands from where they come down. */
        public boolean lobs;
        /** Defenders with one of these traits come first, if there is one within so many thousandths of a tile. */
        public int quarry;
        public int quarryReach;
        /** What it carries for defenders: how far that reaches, and the time between two shots. */
        public int gunRange;
        public int gunPeriod;
        /** A plane: it comes in from the edge, does what it has come for and flies home again. So many bombs in one run, so many runs, and how far it flies past its target between two. */
        public boolean plane;
        public int bombs;
        public int runs;
        public int strafe;
        /** From here on: since version 11. A helicopter: it flies, but is no plane. */
        public boolean hovers;
        /** It brings out nobody but Generals. */
        public boolean unheard;
        /** So many steps after a strike has begun its shot leaves: only for the pictures, for flight says when it is felt. The gun that it carries for defenders has a flight of its own. */
        public int fires;
        public int gunFlight;
        /** What it fires comes down where somebody stood, whether anybody is still there or not. */
        public boolean bombards;
        /** Its blows go to everybody near enough, up to an eighth of a circle to each side of whom they are meant for. */
        public boolean cone;
        /** Whoever it hits does so many percent less damage and is so many percent slower, for so many steps. */
        public int pinDamage;
        public int pinSpeed;
        public int pinFor;
        /** For so many steps after it has come nobody can do that to it. */
        public int firm;
        /** A building that it has hit works at half its pace for so many steps. */
        public int stallFor;
        /** No shell of a building throws it back. */
        public boolean rooted;
        /** What it lobs at somebody who stands nearer than this comes down so far behind him. */
        public int minRange;
        /** A plane that strikes a strip of ground before it instead of one place: how far that goes on from where it begins. */
        public int strip;
        /** So many rockets leave one after the other with every blow, and so many thousandths of a tile the pattern is wide in which they come down; 0 for one shot. */
        public int volley;
        public int volleyWide;
        /** Every building that is no wall feels each of its shells twice. */
        public boolean twice;
        /** So far from the middle of its target a plane begins to drop its bombs. */
        public int bombsFrom;
        /** It comes from the edge of the map for one foe, fires one missile at him and is gone. Nobody can hit it, and it is the only one that can hit a drone. */
        public boolean intercepts;
        /** Null for whoever carries no munition that does more than make strong. */
        public ExtraStat extra;
    }

    /** A second weapon, with damage and period as they are without any percent: whatever makes its owner stronger and quicker counts for it as well. */
    public static final class WeaponStat {
        /** Whose shots it looks like. */
        public String type = "";
        public int damage;
        public int period;
        public int range;
        public int flight;
        public int splash;
        public int[] against = new int[0];
    }

    /** What munitions make of somebody beside plain values: in percent if nothing else is said. Zero changes nothing. */
    public static final class ExtraStat {
        /** More from whatever heals him, and what comes back once, as soon as less than half of the hitpoints are left. */
        public int heal;
        public int breath;
        /** Ten-thousandths of the hitpoints that come back each time while he stands still. */
        public int mends;
        /** Since version 11: the same for a plane, for as long as it waits to be sent again. */
        public int homeMends;
        /** Less from every blow; from troops on the ground, and from planes; while he moves, and while he stands; from traps, S.A.M. Batteries, Air Defenses and towers. */
        public int cover;
        public int coverGround;
        public int coverPlanes;
        public int coverMoving;
        public int coverStill;
        public int coverTraps;
        public int coverSam;
        public int coverAir;
        public int coverTowers;
        /** More from whatever makes attackers faster; more range and damage for whoever a rally has called; and more strikes for them and whoever an Assault Rally drives on. */
        public int assault;
        public int ralliedReach;
        public int ralliedDamage;
        public int ralliedRate;
        /** For so many steps after he came no building takes aim at him; for so many he takes less from every blow; and for so many he is faster. */
        public int unseen;
        public int safe;
        public int dash;
        public int dashFor;
        /** Tenths of a percent more damage, again and again for as long as he fights. */
        public int fury;
        /** Part of a blow that also hits everybody within that distance of the one it was meant for. */
        public int burst;
        public int burstReach;
        /** Whoever he hits is slower for so many steps. */
        public int slows;
        public int slowsFor;
        /** More against whoever is at least three tiles away, against troops on the ground, and against defenses. */
        public int farRate;
        public int farDamage;
        public int hunts;
        public int breach;
        /** Since version 11: every blow counts so many percent more, whatever else makes it stronger; and more against whoever is at least so far away. */
        public int harder;
        public int longDamage;
        public int longReach;
        /** Since version 11: when he falls, everybody on the other side so near takes so much. */
        public int blast;
        public int blastReach;
        /** Who gets out with the others, as an index into unitStats, and how many. */
        public int escort;
        public int escortCount;
        /**
         * Once, as soon as less than half of the hitpoints are left, and for so many steps: what comes back during them, more damage (since version 11: only
         * against what he strikes best, so many percent of his usual blow), and more strikes.
         */
        public int lastMends;
        public int lastDamage;
        public int lastRate;
        public int lastFor;
        /** What comes back after a rally has called him, during so many steps, and how much farther he strikes then, in thousandths of a tile. Since version 11: a rally of his own detachment. */
        public int rallyMends;
        public int rallyMendsFor;
        public int ralliedTiles;
        /** Since version 11: more damage after such a rally. */
        public int apartDamage;
        /** With every star that is won: more damage until the end, what comes back at once, more speed for so many steps, and who comes, as an index into unitStats. */
        public int starDamage;
        public int starMends;
        public int starDash;
        public int starDashFor;
        public int starStat = -1;
        public int starCount;
        /** One blow does nothing, and then the next one so many steps later; so many such blows can be saved up. */
        public int wardEvery;
        public int wardMost;
        /** Tenths of a percent more damage for every other attacker so near, and at most so many. */
        public int pack;
        public int packReach;
        public int packMost;
        /** Tenths of a percent more damage for every blow he has taken, and at most so many. */
        public int grudge;
        public int grudgeMost;
        /** Tenths of a percent more damage for every defender he has struck down, and for every defense, and at most so many. */
        public int prize;
        public int prizeGuns;
        public int prizeMost;
        /** His own side strikes harder within that distance of him, and takes less from every blow. */
        public int standardReach;
        public int standardDamage;
        public int standardCover;
        /** Who comes when he has fallen, as an index into unitStats, and how many. */
        public int heir = -1;
        public int heirs;
    }

    public static final class ArmySlot {
        public int stat;
        public int count;
        /** Sent by an ally: whoever goes into battle does not come back. */
        public boolean guest;
        /** Who sent them, for those who stay behind and come home again. */
        public String from = "";
        /** Whose clothes a guest wears; empty if they are those of the attacker. */
        public String nation = "";
        /** 1, 2 or 3 for troops that come together, with one order; 0 for all others. */
        public int detachment;
    }

    public static final class TacticSlot {
        public String type = "";
        public int level;
        /**
         * mend (thousandths of all hitpoints with each pulse), damage (whoever resists feels only so many percent, and what stands farther away takes the other
         * amount), lock (steps), shelter (percent less from every blow), betray (so many guards change sides), rush (percent faster) or troops. Records of older
         * versions have heal, haste and turn as well: turn counts steps. From version 8 on also bar (nobody comes out for so many steps) and disarm (traps).
         */
        public String kind = "";
        /** Troops only: who comes, as an index into unitStats. The amount says how many. */
        public int stat = -1;
        public int radius;
        public int amount;
        /** The other value: damage in the wide circle, the damage of whoever has changed sides, in percent, or how much more damage a rush makes. */
        public int other;
        /** How much faster those are who are slow to run. */
        public int low;
        /** The same for those who hear a rally better than others, and how many percent more often everybody strikes; since version 11 what is left of the time between two blows, 0 for all of it. */
        public int ultra;
        public int rate;
        /** Troops only: who else comes, as an index into unitStats, and how many. Or who joins the general who does this. */
        public int also = -1;
        public int alsoCount;
        /** The other groups of an army that has more than one. */
        public List<CrewStat> crew = new ArrayList<>();
        /** Of the time between two blows so many percent are left for whoever has changed sides; since version 11 it is so many percent longer. */
        public int pace;
        /** How many steps shelter, a rush or the troops it calls last; 0 for ever. */
        public int lasts;
        /** The wide circle of a missile. */
        public int wide;
        /** Since version 9: so much for every defender in the circle, in every one of so many steps. */
        public int stings;
        public int stingFor;
        /** Since version 9: it begins so many steps later; what it adds to the danger that wakes a Missile Silo; defenders within that distance go for whoever it has put there. */
        public int later;
        public int danger;
        public int draws;
        /** Since version 11: it cannot be used before so many steps of the battle have gone by. */
        public int waits;
        /** Since version 11: only the general at this place of the army can do it, around himself and while he is on the field; -1 for everybody else's tactics. It does not get used up
         * if he can do it again, so many steps later; 0 for never. */
        public int by = -1;
        public int again;
        public int resisted;
        public int pulses;
        public int every;
        public int count;
    }

    /** So many of one kind who come with others. */
    public static final class CrewStat {
        /** Index into unitStats. */
        public int stat;
        public int count;
    }

    public static final class DroneStat {
        /** 0 for the attacker's, 1 for the one that watches over the town. */
        public int side;
        public int level;
        public int radius;
        public int speed;
        /** Steps between two orders to fly somewhere, steps a patrol rests at each end, and steps between two directives. */
        public int pause;
        public int rest;
        public int gap;
        /** The building without which it falls; 0 for the attacker's. */
        public int house;
        public int fromX;
        public int fromY;
        public int toX;
        public int toY;
        /** Since version 11, and only for the attacker's: nothing else can bring it down. Without any it falls as soon as a radar hears it. */
        public int hp;
        /** They take turns for as long as it is up. */
        public List<DirectiveStat> directives = new ArrayList<>();
    }

    /** What a drone does to everybody it is meant for within its radius. Zero changes nothing. */
    public static final class DirectiveStat {
        public String type = "";
        public int level;
        /** own or foe (troops, seen from whoever sent the drone), houses (of guards), traps, buildings, or one type of building. */
        public String on = "own";
        /** Only some of the troops: factory, mounted, general, planes or ground. Empty for all of them. */
        public String only = "";
        /** Steps until it is the turn of the next one. */
        public int lasts;
        /** Percent, and it can be less instead of more. */
        public int damage;
        public int rate;
        public int speed;
        public int reach;
        /** Percent more from whatever heals. */
        public int heal;
        /** Guards who come out lack so many percent of their hitpoints. */
        public int weaken;
        /** Nobody takes aim at them from farther away than this, and they do not strike farther than that. */
        public int hide;
        public int cap;
        /** Percent of a blow against a wall that comes back to whoever struck. */
        public int thorns;
        /** Thousandths of its hitpoints that a building gets back with each pulse. */
        public int mends;
        /** Never less time than this between two blows, in hundredths of a step. */
        public int least;
        /** Nothing slows them. */
        public boolean steady;
        /** Traps do not go off. */
        public boolean locks;
        /** Nothing can silence a building. */
        public boolean guarded;
        /** Nobody stays hidden from it. */
        public boolean sees;
        /** One of them with each pulse fights for the other side for so many steps. */
        public int turns;
        /** So many of them change sides for good each time it begins, and what their blows are worth then, in percent. */
        public int converts;
        public int converted;
        /** They strike so much farther, or less far, in thousandths of a tile. */
        public int tiles;
        /** Changing sides happens again after so many steps, for as long as it lasts; 0 for only when it begins. */
        public int every;
        /** How often it can be done in a battle; 0 for as often as there is time. Only in older records. */
        public int uses;
    }
}
