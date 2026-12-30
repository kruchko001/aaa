// Written by tools/twin.py from server/core/src/main/java/com/astra/sim/BattleRecord.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>Every input of a battle, frozen when the battle is offered. A battle or replay reads
    /// nothing else: no live content, no live village, no clock (research C10 rule 6).</summary>
    public sealed class BattleRecord {
        /// <summary>Raise when any simulation rule changes. Records of a version that is not known are refused, never guessed at: raise the protocol too.</summary>
        public const int SIM_VERSION = 10;
        /// <summary>Whoever walks stays on the way that was found, even if a wall falls somewhere else. Before, everybody looked for a new one.</summary>
        public const int KEEPS_WAY = 6;
        /// <summary>From this version on a general counts as returned only who never came onto the field.</summary>
        public const int TRAINED_GENERALS = 8;
        /// <summary>From this version on everything goes as the documentation of the research has it: see Battle.</summary>
        public const int DOCUMENTED = 9;
        /// <summary>From this version on gunners get out of a carrier with every wave, and archers come with a wave only if there is one.</summary>
        public const int ACCOMPANIED = 10;
        /// <summary>Records from this version on are still played as they were.</summary>
        public const int OLDEST = 5;

        public static bool Known(int version) {
            return version >= OLDEST && version <= SIM_VERSION;
        }

        public int simVersion = SIM_VERSION;
        public string contentVersion = "";
        /// <summary>Issued by the server. Kept as text so no JSON reader can round it.</summary>
        public string seed = "0";
        public int gridSize;
        public int tickMs;
        public int maxTicks;
        public int deployGap;
        /// <summary>What a way through a wall costs whoever has to break it, and what one's own people take on before they climb over it.</summary>
        public int wallCost;
        public int climbCost;
        /// <summary>From version 8 on a wall costs more the farther away the target is, and less the more already work on it: these weigh the distance for those who strike from
        /// afar and those who do not, and the price of a tile lies between so many times the usual one. All zero: wallCost.</summary>
        public int wallRanged;
        public int wallMelee;
        public int wallLeast;
        public int wallMost;
        /// <summary>The first trap of each type that would go off does not.</summary>
        public bool disarms;
        /// <summary>Who comes out of the woods when the first of the attackers does, as an index into unitStats, and how many.</summary>
        public int raiders = -1;
        public int raidersCount;
        /// <summary>Somebody gains by the stars that are won during the battle.</summary>
        public bool stellar;
        /// <summary>Destroyed shares, in percent, that earn a star each.</summary>
        public int[] starShares = new int[0];
        /// <summary>A building that falls within so many steps earns a star for a quick victory, if there is any other.</summary>
        public int quickTicks;
        /// <summary>Steps between two rallies, and how many percent faster everybody goes there.</summary>
        public int rallyPause;
        public int rallySpeed;
        /// <summary>For so many steps they are faster; 0 as long as they are on the way.</summary>
        public int rallyFor;
        /// <summary>So many steps it still counts as called after it has arrived.</summary>
        public int rallyStays;
        /// <summary>Some hear a rally better than others: so many percent faster, for so many steps, and while they run they take so many percent less, strike harder and more often.</summary>
        public int ultraSpeed;
        public int ultraFor;
        public int ultraCover;
        public int ultraDamage;
        public int ultraRate;
        /// <summary>So many steps a building stays marked.</summary>
        public int markTicks;
        /// <summary>Steps after which whatever mends by itself has mended a little again, and after which fury grows.</summary>
        public int mendTicks = 1;
        public int furyTicks = 1;
        /// <summary>The age of the town that is attacked.</summary>
        public int era;
        /// <summary>Only for the pictures and names; what a nation changes is in the values already. Empty if there is none.</summary>
        public string attackerNation = "";
        public string defenderNation = "";
        /// <summary>Tiles with a road, row by row over the ground, and its level. Only for the pictures.</summary>
        public int[] roads = new int[0];
        public int paved;
        /// <summary>Their ids count from 1.</summary>
        public List<StructureStat> structures = new();
        public List<UnitStat> unitStats = new();
        public List<ArmySlot> army = new();
        public List<TacticSlot> tactics = new();
        /// <summary>One at most for each side.</summary>
        /// <summary>What goes off by itself where a tower of the defender falls, where a decoy of the attacker does, and where one of the attacker's planes lets troops out; or null.</summary>
        public TacticSlot towerCast;
        public TacticSlot decoyCast;
        public TacticSlot landingCast;
        /// <summary>Troops of coalitions that help the defender: they come from the edge of the map, one after the other, as soon as one of the attackers stands on the ground.</summary>
        public List<GuardGroup> rescuers = new();
        /// <summary>The land that belongs to the town, as numbers of plots, and how many tiles one of them is wide: elsewhere every step costs twice as much. Empty: everything is alike.</summary>
        public int[] land = new int[0];
        public int plot;
        /// <summary>So many tiles around it belong to nobody.</summary>
        public int margin;
        /// <summary>Nobody looks at the clock: the town is in its first age. The battle still ends after maxTicks, so that none lasts for ever.</summary>
        public bool untimed;
        /// <summary>The first wall that falls calls out everybody in the buildings within that range.</summary>
        public int wallAlert;
        public List<DroneStat> drones = new();
        /// <summary>Which trade goods lie there to be taken, in the order in which they fall out.</summary>
        public List<string> wares = new();

        /// <summary>Distances in thousandths of a tile, durations in steps. Whatever happens again and again (period, guardPeriod, every)
        /// counts in hundredths of a step, so that its rate does not depend on how long a step is.</summary>
        public sealed class StructureStat {
            public int id;
            public string type = "";
            public int level;
            /// <summary>It is being upgraded. Only for the pictures: that it does not shoot is in the values already.</summary>
            public bool busy;
            /// <summary>core, defence, storage, wall, trap or other.</summary>
            public string kind = "other";
            /// <summary>What it is for whoever hits some things harder than others: one bit for each word in Content.traits.</summary>
            public int traits;
            /// <summary>Tactics do little to it.</summary>
            public bool resists;
            public int x;
            public int y;
            public int size;
            /// <summary>How often it has been turned, for the pictures, and the tiles of its square on which it does not stand: one bit for each, row by row.</summary>
            public int turn;
            public int court;
            public int hp;
            public int damage;
            public int period;
            public int range;
            public int minRange;
            public int flight;
            public int splash;
            /// <summary>Since version 10: a shot that hits one, but everybody else that near feels it as well.</summary>
            public int near;
            public int scatter;
            /// <summary>It strikes everybody within its range at once.</summary>
            public bool pulses;
            /// <summary>It waits until those within its range are worth so much, counted in room for troops. From version 9 on: until all who have come are worth so much, and then it never stops.</summary>
            public int threat;
            /// <summary>So much sooner it can be seen that it will.</summary>
            public int warns;
            /// <summary>It takes aim at whoever is farthest away.</summary>
            public bool farthest;
            /// <summary>It cannot see whoever sneaks.</summary>
            public bool blind;
            /// <summary>Who comes out while attackers are within that range: one group after the other, one guard in each period. Out of a trap they come when it springs.</summary>
            public List<GuardGroup> guards = new();
            public int guardPeriod;
            /// <summary>So many come out together, one if nothing is said, and the first of them so long after they have seen somebody.</summary>
            public int guardWave;
            public int guardFirst;
            public int guardRange;
            /// <summary>From version 9 on: so many of the groups come again and again, as long as somebody is near, but there are never more of them on the field at the same time than this.</summary>
            public int endless;
            public int guardMost;
            /// <summary>So many more come out in the first wave, if there may be so many at once.</summary>
            public int guardFirstMore;
            /// <summary>It counts as a tower: something of the attacker may go off where it falls.</summary>
            public bool tower;
            /// <summary>What it can hit: all, ground or air.</summary>
            public string aims = "all";
            /// <summary>A wall that opens for the town's own people.</summary>
            public bool opens;
            /// <summary>Attackers are so many percent slower where a trap has sprung, for so many steps, and over the rubble of a wall.</summary>
            public int slow;
            public int slowFor;
            /// <summary>Whoever it slows strikes so many percent less hard as well.</summary>
            public int dulls;
            /// <summary>What it does only goes one way: a quarter of a circle towards whoever has set it off.</summary>
            public bool cone;
            /// <summary>A trap that calls out everybody in the buildings within that range.</summary>
            public int alert;
            /// <summary>A trap that draws attackers within that range to itself, for so many steps.</summary>
            public int lure;
            public int lureFor;
            /// <summary>A trap that brings down drones.</summary>
            public bool downs;
            /// <summary>What an attacker can take: food, gold, oil, and how many trade goods.</summary>
            public long[] loot = new long[3];
            public int wares;
            /// <summary>From here on what munitions add. Percent less from every blow, and from those of troops on the ground and of planes besides.</summary>
            public int cover;
            public int coverGround;
            public int coverPlanes;
            /// <summary>Ten-thousandths of its hitpoints come back each time.</summary>
            public int mends;
            /// <summary>Percent more against whoever is at least three tiles away.</summary>
            public int farRate;
            public int farDamage;
            /// <summary>Who comes out when it has fallen.</summary>
            public List<GuardGroup> avengers = new();
            /// <summary>Who comes with every wave of its guards, and who with the first one only: indexes into unitStats, and how many.</summary>
            public int waveStat = -1;
            public int waveCount;
            public int firstStat = -1;
            public int firstCount;
            /// <summary>Once in so many steps a shot counts so many percent more.</summary>
            public int surge;
            public int surgeEvery;
            /// <summary>A trap is ready again after so many steps; 0 for never.</summary>
            public int rearms;
            /// <summary>Whoever such a trap has called out strikes so many percent more often, and is so many percent faster.</summary>
            public int alertRate;
            public int alertSpeed;
            /// <summary>For so many steps; 0 for ever, as it was up to version 8.</summary>
            public int alertFor;
            /// <summary>Attackers on the ground within that distance are so many percent slower for as long as it stands.</summary>
            public int holds;
            public int holdReach;
            /// <summary>So many hitpoints for every defender within that distance, once in so many steps.</summary>
            public int tends;
            public int tendReach;
            public int tendEvery;
        }

        public sealed class GuardGroup {
            /// <summary>Index into unitStats.</summary>
            public int stat;
            public int count;
            /// <summary>Empty for the building's own; otherwise general, commander or donated.</summary>
            public string role = "";
            /// <summary>From version 9 on, for a group that comes once: how near an attacker has to be, the time from then until the first one, and from one to the next. 0 for all at once.</summary>
            public int reach;
            public int first;
            public int every;
            /// <summary>They come out with whoever is in front of them in the line, and take nobody's place.</summary>
            public bool along;
        }

        public sealed class UnitStat {
            public string type = "";
            public int level;
            /// <summary>Room it needs, which is also how dangerous it looks to a silo.</summary>
            public int space = 1;
            public int hp;
            public int damage;
            public int period;
            public int range;
            /// <summary>Thousandths of a tile per step.</summary>
            public int speed;
            public int flight;
            public int splash;
            public bool heals;
            /// <summary>any, defence, storage or ally; from version 9 on also building, and guards, for whom the way to a defender counts half.</summary>
            public string prefer = "any";
            /// <summary>Buildings with one of these traits come first, for whoever prefers some.</summary>
            public int seeks;
            /// <summary>What it is for whoever hits some things harder than others.</summary>
            public int traits;
            /// <summary>Pairs: a trait, and what a blow counts against whoever has it, in percent.</summary>
            public int[] against = new int[0];
            /// <summary>Up to version 6: the same for one kind of building.</summary>
            public string bonusKind = "";
            public int bonusPercent = 100;
            /// <summary>Goes straight over everything; only what aims at the air can hit it.</summary>
            public bool flies;
            public string aims = "all";
            /// <summary>Gets over walls and through gates without breaking them.</summary>
            public bool sneaks;
            /// <summary>Nothing slows it.</summary>
            public bool steady;
            /// <summary>Nobody can make it change sides.</summary>
            public bool loyal;
            /// <summary>Who it is, as far as directives ask: from the Factory, on horses or wheels, a general.</summary>
            public bool factory;
            /// <summary>Slow to run: a rush makes them faster by less.</summary>
            public bool heavy;
            public bool mounted;
            public bool general;
            /// <summary>Percent less from the blows of troops, and from those of buildings.</summary>
            public int coverUnits;
            public int coverGuns;
            /// <summary>Buildings it hits take so many percent more for a while.</summary>
            public int marks;
            /// <summary>Whom it carries, as an index into unitStats, and how many; -1 for nobody.</summary>
            public int cargo = -1;
            public int cargoCount;
            /// <summary>A plane that drops them and flies home.</summary>
            public bool leaves;
            /// <summary>They stay inside until it is destroyed.</summary>
            public bool stays;
            /// <summary>Lets others out again and again: who, how many at once, how many of them there can be at the same time, steps until the first, and hundredths of a step between two.</summary>
            public int lets = -1;
            public int wave;
            public int waveMost;
            public int waveFirst;
            public int waveEvery;
            /// <summary>Only as soon as its target is so near; 0 for wherever it is.</summary>
            public int waveReach;
            /// <summary>Hears a rally better than others.</summary>
            public bool ultra;
            /// <summary>Made to break walls.</summary>
            public bool rams;
            /// <summary>From here on: since version 9. What it adds to the danger that wakes a Missile Silo.</summary>
            public int danger;
            /// <summary>Never turns on whoever has struck it, and answers no call.</summary>
            public bool stolid;
            /// <summary>Has to see whom it strikes: no wall and no building in between.</summary>
            public bool sighted;
            /// <summary>Looks for defenders every now and then while it works on a building.</summary>
            public bool looks;
            /// <summary>Its shells do less the farther away somebody stands from where they come down.</summary>
            public bool lobs;
            /// <summary>Defenders with one of these traits come first, if there is one within so many thousandths of a tile.</summary>
            public int quarry;
            public int quarryReach;
            /// <summary>What it carries for defenders: how far that reaches, and the time between two shots.</summary>
            public int gunRange;
            public int gunPeriod;
            /// <summary>A plane: it comes in from the edge, does what it has come for and flies home again. So many bombs in one run, so many runs, and how far it flies past its target between two.</summary>
            public bool plane;
            public int bombs;
            public int runs;
            public int strafe;
            /// <summary>Null for whoever carries no munition that does more than make strong.</summary>
            public ExtraStat extra;
        }

        /// <summary>What munitions make of somebody beside plain values: in percent if nothing else is said. Zero changes nothing.</summary>
        public sealed class ExtraStat {
            /// <summary>More from whatever heals him, and what comes back once, as soon as less than half of the hitpoints are left.</summary>
            public int heal;
            public int breath;
            /// <summary>Ten-thousandths of the hitpoints that come back each time while he stands still.</summary>
            public int mends;
            /// <summary>Less from every blow; from troops on the ground, and from planes; while he moves, and while he stands; from traps, S.A.M. Batteries, Air Defenses and towers.</summary>
            public int cover;
            public int coverGround;
            public int coverPlanes;
            public int coverMoving;
            public int coverStill;
            public int coverTraps;
            public int coverSam;
            public int coverAir;
            public int coverTowers;
            /// <summary>More from whatever makes attackers faster; more range and damage for whoever a rally has called; and more strikes for them and whoever an Assault Rally drives on.</summary>
            public int assault;
            public int ralliedReach;
            public int ralliedDamage;
            public int ralliedRate;
            /// <summary>For so many steps after he came no building takes aim at him; for so many he takes less from every blow; and for so many he is faster.</summary>
            public int unseen;
            public int safe;
            public int dash;
            public int dashFor;
            /// <summary>Tenths of a percent more damage, again and again for as long as he fights.</summary>
            public int fury;
            /// <summary>Part of a blow that also hits everybody within that distance of the one it was meant for.</summary>
            public int burst;
            public int burstReach;
            /// <summary>Whoever he hits is slower for so many steps.</summary>
            public int slows;
            public int slowsFor;
            /// <summary>More against whoever is at least three tiles away, against troops on the ground, and against defenses.</summary>
            public int farRate;
            public int farDamage;
            public int hunts;
            public int breach;
            /// <summary>Who gets out with the others, as an index into unitStats, and how many.</summary>
            public int escort;
            public int escortCount;
            /// <summary>Once, as soon as less than half of the hitpoints are left, and for so many steps: what comes back during them, more damage, and more strikes.</summary>
            public int lastMends;
            public int lastDamage;
            public int lastRate;
            public int lastFor;
            /// <summary>What comes back after a rally has called him, during so many steps, and how much farther he strikes then, in thousandths of a tile.</summary>
            public int rallyMends;
            public int rallyMendsFor;
            public int ralliedTiles;
            /// <summary>With every star that is won: more damage until the end, what comes back at once, more speed for so many steps, and who comes, as an index into unitStats.</summary>
            public int starDamage;
            public int starMends;
            public int starDash;
            public int starDashFor;
            public int starStat = -1;
            public int starCount;
            /// <summary>One blow does nothing, and then the next one so many steps later; so many such blows can be saved up.</summary>
            public int wardEvery;
            public int wardMost;
            /// <summary>Tenths of a percent more damage for every other attacker so near, and at most so many.</summary>
            public int pack;
            public int packReach;
            public int packMost;
            /// <summary>Tenths of a percent more damage for every blow he has taken, and at most so many.</summary>
            public int grudge;
            public int grudgeMost;
            /// <summary>Tenths of a percent more damage for every defender he has struck down, and for every defense, and at most so many.</summary>
            public int prize;
            public int prizeGuns;
            public int prizeMost;
            /// <summary>His own side strikes harder within that distance of him, and takes less from every blow.</summary>
            public int standardReach;
            public int standardDamage;
            public int standardCover;
            /// <summary>Who comes when he has fallen, as an index into unitStats, and how many.</summary>
            public int heir = -1;
            public int heirs;
        }

        public sealed class ArmySlot {
            public int stat;
            public int count;
            /// <summary>Sent by an ally: whoever goes into battle does not come back.</summary>
            public bool guest;
            /// <summary>Who sent them, for those who stay behind and come home again.</summary>
            public string from = "";
            /// <summary>1, 2 or 3 for troops that come together, with one order; 0 for all others.</summary>
            public int detachment;
        }

        public sealed class TacticSlot {
            public string type = "";
            public int level;
            /// <summary>mend (thousandths of all hitpoints with each pulse), damage (whoever resists feels only so many percent, and what stands farther away takes the other
            /// amount), lock (steps), shelter (percent less from every blow), betray (so many guards change sides), rush (percent faster) or troops. Records of older
            /// versions have heal, haste and turn as well: turn counts steps. From version 8 on also bar (nobody comes out for so many steps) and disarm (traps).</summary>
            public string kind = "";
            /// <summary>Troops only: who comes, as an index into unitStats. The amount says how many.</summary>
            public int stat = -1;
            public int radius;
            public int amount;
            /// <summary>The other value: damage in the wide circle, the damage of whoever has changed sides, in percent, or how much more damage a rush makes.</summary>
            public int other;
            /// <summary>How much faster those are who are slow to run.</summary>
            public int low;
            /// <summary>The same for those who hear a rally better than others, and how many percent more often everybody strikes.</summary>
            public int ultra;
            public int rate;
            /// <summary>Troops only: who else comes, as an index into unitStats, and how many.</summary>
            public int also = -1;
            public int alsoCount;
            /// <summary>The other groups of an army that has more than one.</summary>
            public List<CrewStat> crew = new();
            /// <summary>Of the time between two blows so many percent are left for whoever has changed sides.</summary>
            public int pace;
            /// <summary>How many steps shelter, a rush or the troops it calls last; 0 for ever.</summary>
            public int lasts;
            /// <summary>The wide circle of a missile.</summary>
            public int wide;
            /// <summary>Since version 9: so much for every defender in the circle, in every one of so many steps.</summary>
            public int stings;
            public int stingFor;
            /// <summary>Since version 9: it begins so many steps later; what it adds to the danger that wakes a Missile Silo; defenders within that distance go for whoever it has put there.</summary>
            public int later;
            public int danger;
            public int draws;
            public int resisted;
            public int pulses;
            public int every;
            public int count;
        }

        /// <summary>So many of one kind who come with others.</summary>
        public sealed class CrewStat {
            /// <summary>Index into unitStats.</summary>
            public int stat;
            public int count;
        }

        public sealed class DroneStat {
            /// <summary>0 for the attacker's, 1 for the one that watches over the town.</summary>
            public int side;
            public int level;
            public int radius;
            public int speed;
            /// <summary>Steps between two orders to fly somewhere, steps a patrol rests at each end, and steps between two directives.</summary>
            public int pause;
            public int rest;
            public int gap;
            /// <summary>The building without which it falls; 0 for the attacker's.</summary>
            public int house;
            public int fromX;
            public int fromY;
            public int toX;
            public int toY;
            /// <summary>They take turns for as long as it is up.</summary>
            public List<DirectiveStat> directives = new();
        }

        /// <summary>What a drone does to everybody it is meant for within its radius. Zero changes nothing.</summary>
        public sealed class DirectiveStat {
            public string type = "";
            public int level;
            /// <summary>own or foe (troops, seen from whoever sent the drone), houses (of guards), traps, buildings, or one type of building.</summary>
            public string on = "own";
            /// <summary>Only some of the troops: factory, mounted, general, planes or ground. Empty for all of them.</summary>
            public string only = "";
            /// <summary>Steps until it is the turn of the next one.</summary>
            public int lasts;
            /// <summary>Percent, and it can be less instead of more.</summary>
            public int damage;
            public int rate;
            public int speed;
            public int reach;
            /// <summary>Percent more from whatever heals.</summary>
            public int heal;
            /// <summary>Guards who come out lack so many percent of their hitpoints.</summary>
            public int weaken;
            /// <summary>Nobody takes aim at them from farther away than this, and they do not strike farther than that.</summary>
            public int hide;
            public int cap;
            /// <summary>Percent of a blow against a wall that comes back to whoever struck.</summary>
            public int thorns;
            /// <summary>Thousandths of its hitpoints that a building gets back with each pulse.</summary>
            public int mends;
            /// <summary>Never less time than this between two blows, in hundredths of a step.</summary>
            public int least;
            /// <summary>Nothing slows them.</summary>
            public bool steady;
            /// <summary>Traps do not go off.</summary>
            public bool locks;
            /// <summary>Nothing can silence a building.</summary>
            public bool guarded;
            /// <summary>Nobody stays hidden from it.</summary>
            public bool sees;
            /// <summary>One of them with each pulse fights for the other side for so many steps.</summary>
            public int turns;
            /// <summary>So many of them change sides for good each time it begins, and what their blows are worth then, in percent.</summary>
            public int converts;
            public int converted;
            /// <summary>They strike so much farther, or less far, in thousandths of a tile.</summary>
            public int tiles;
            /// <summary>Changing sides happens again after so many steps, for as long as it lasts; 0 for only when it begins.</summary>
            public int every;
            /// <summary>How often it can be done in a battle; 0 for as often as there is time. Only in older records.</summary>
            public int uses;
        }
    }
}
