// Written by tools/twin.py from server/core/src/main/java/com/astra/sim/Battle.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>The battle simulation. Same record and same orders give the same state after every step, on
    /// every platform. To keep it so:
    /// - whole numbers only; no float, no clock, no hash-ordered collection;
    /// - everything is walked in the order of ids;
    /// - the rules schedule every hit, pictures only show it;
    /// - there is one source: tools/twin.py writes the C# class of the same name from this file. After any change of a rule
    ///   raise SIM_VERSION, keep the old rule for records of the versions that BattleRecord.known still names, and write the golden battles anew.</summary>
    public sealed class Battle {
        public const int ATTACKER = 0;
        public const int GUARD = 1;
        public const int NOTHING = 0;
        public const int STRUCTURE = 1;
        public const int UNIT = 2;
        /// <summary>Somewhere on the open ground: only a rally goes there.</summary>
        public const int PLACE = 3;

        private const int PATHS_PER_STEP = 10;
        private const int GUARD_NOTICE = 4000;
        private const int UNIT_REACH = 300;
        private const int REPLAN_AFTER = 6;
        /// <summary>So long nobody looks again for a way that was not there while everything stands as it stood, or for a guard who cannot be reached.</summary>
        private const int LOST_FOR = 23;
        /// <summary>A drone works on whoever is near it once in so many steps, and it holds for so many.</summary>
        private const int AURA_EVERY = 8;
        private const int AURA_LASTS = 12;
        /// <summary>Whatever slows and whatever covers: so many percent of speed and of a blow are always left.</summary>
        private const int LEAST_SPEED = 10;
        private const int LEAST_BLOW = 15;
        private const int MOST_BLOW = 100_000_000;
        private static readonly int[] NOTHING_MORE = new int[0];
        /// <summary>So near to a place of a rally is near enough.</summary>
        private const int NEAR = 1200;
        /// <summary>Whoever strikes farther than this strikes from afar.</summary>
        private const int AT_HAND = 2000;
        /// <summary>Munitions: a blow from so far away counts as one from afar, fury adds no more than that, and whoever has just come out takes so many percent less.</summary>
        private const int AFAR = 3000;
        private const int MOST_FURY = 400;
        private const int PROTECTED = 75;
        private const int FAR = 1000000;
        /// <summary>Since version 9, in milliseconds: how often an archer looks for defenders, how long somebody rests who has found nothing to do, how long the end waits when nothing is
        /// left, how long a plane is away once it has left the map, and the time from one rescuer to the next.</summary>
        private const int LOOKS_MS = 3000;
        private const int RESTS_MS = 2000;
        private const int LAST_MS = 250;
        private const int LANDS_MS = 1000;
        private const int RESCUE_MS = 375;
        /// <summary>A target that has moved so far is chosen anew, and so is one that is farther away than so many percent of the range once it has been struck.</summary>
        private const int MOVED = 2000;
        private const int LEASH = 130;
        /// <summary>Whoever stands so near to somebody who is struck helps him, until all of them together would strike so many percent of what the other one can take.</summary>
        private const int HELPS = 3000;
        private const int ENOUGH = 150;
        /// <summary>The points of a way are moved by up to so much, so that nobody walks in single file.</summary>
        private const int SWAY = 400;
        /// <summary>A bomber begins so far before its target.</summary>
        private const int BOMBS_FROM = 2000;
        /// <summary>So many houses are looked at for one that has a wall in front of it.</summary>
        private const int RAM_LOOKS = 4;
        private const int WHOLE = 1000;
        /// <summary>Those who hear a rally better than others can be covered up to here while they run.</summary>
        private const int LEAST_ULTRA = 10;

        /// <summary>Hitpoints that come back little by little: so many percent of all, from then on, during so many steps.</summary>
        public sealed class Salve {
            public int from;
            public int lasts;
            public int share;
        }

        /// <summary>The directive that works on somebody near a drone. The drones of both sides have one each on everybody, and the last pulse counts.</summary>
        public sealed class Aura {
            public BattleRecord.DirectiveStat by;
            public int which;
            public int until;
        }

        private static readonly BattleRecord.DirectiveStat NONE = new BattleRecord.DirectiveStat();
        private static readonly BattleRecord.ExtraStat PLAIN = new BattleRecord.ExtraStat();

        public sealed class Structure {
            public int index;
            public BattleRecord.StructureStat stat;
            public int hp;
            /// <summary>Until the next blow, in hundredths of a step. Below zero: how much earlier it could have come.</summary>
            public int cooldown;
            public int target = -1;
            /// <summary>The group that comes out now, how many of it are still inside, and the time until the next one may follow.</summary>
            public int group;
            public int inside;
            public int gate;
            /// <summary>Traps only: somebody has stepped on it.</summary>
            public bool sprung;
            /// <summary>A signal has called out whoever is in it, however far away the attackers are.</summary>
            public bool called;
            /// <summary>Until then the ground around it is hard to cross.</summary>
            public int keptUntil;
            /// <summary>Whoever is in it has seen attackers.</summary>
            public bool roused;
            /// <summary>Until then nobody shoots from it and nobody comes out; a trap does not spring.</summary>
            public int lockedUntil;
            /// <summary>A decoy stands until then.</summary>
            public int luresUntil;
            /// <summary>Every blow counts so many percent more until then.</summary>
            public int marked;
            public int markedUntil;
            public Aura[] auras = new Aura[2];
            /// <summary>Until then nobody comes out.</summary>
            public int barredUntil;
            /// <summary>So many waves of guards have come out.</summary>
            public int waves;
            /// <summary>Whoever comes out now has been called by a trap that makes them faster: so many percent more strikes and speed.</summary>
            public int alarmRate;
            public int alarmSpeed;
            /// <summary>The next stronger shot can come then.</summary>
            public int surgeAt;
            /// <summary>A trap is ready again then; 0 if it will not be.</summary>
            public int armedAt;
            /// <summary>Somebody has made it harmless for good.</summary>
            public bool harmless;
            /// <summary>Since version 9: what has been taken out of it; how many of each group that comes once are out, how long until the next one, and whether it has seen anybody.</summary>
            public long[] taken = new long[3];
            public int[] sent;
            public int[] wait;
            public bool[] awake;
            /// <summary>A flare has called for one more wave, and whoever comes with it is faster for so many steps.</summary>
            public bool flared;
            public int alarmFor;

            public bool Alive() {
                return hp > 0;
            }

            /// <summary>Walls and traps are not asked for when the share of what has fallen is counted.</summary>
            public bool Counts() {
                return stat.kind != "wall" && stat.kind != "trap";
            }
        }

        public sealed class Unit {
            public int id;
            public BattleRecord.UnitStat stat;
            public BattleRecord.ExtraStat extra;
            /// <summary>When it came onto the field.</summary>
            public int born;
            public int side;
            public int slot;
            public int x;
            public int y;
            public int hp;
            public int cooldown;
            public int boost;
            public int boostUntil;
            public int targetKind;
            public int target;
            /// <summary>A rally called it: it goes there and lets nothing turn it away.</summary>
            public bool rallying;
            /// <summary>With some nations a rally still works for a while after that.</summary>
            public int ralliedUntil;
            public int goalX;
            public int goalY;
            public int[] way;
            public int wayAt;
            public int wayGoal;
            public int wayRevision;
            public int wayTick;
            /// <summary>There was no way when it looked last.</summary>
            public bool lost;
            /// <summary>Until then it leaves guards alone.</summary>
            public int shuns;
            /// <summary>Whoever it carried is out.</summary>
            public bool unloaded;
            /// <summary>It has flown home.</summary>
            public bool gone;
            /// <summary>It fights for the other side until then; 0 if it does not.</summary>
            public int turnedUntil;
            /// <summary>Fighting for the other side: what its blows are worth, and the time between two of them, in percent. 0 for as ever.</summary>
            public int turnedDamage;
            public int turnedPace;
            /// <summary>A tactic shelters it until then, by so many percent.</summary>
            public int shelter;
            public int shelterUntil;
            /// <summary>A tactic drives it on until then: so many percent faster, and so much more damage.</summary>
            public int rush;
            public int rushDamage;
            public int rushUntil;
            /// <summary>Until then it runs to where a rally has called it.</summary>
            public int runsUntil;
            /// <summary>Then it is gone; 0 for whoever stays.</summary>
            public int leavesAt;
            /// <summary>It came forward in this step.</summary>
            public bool moves;
            /// <summary>What comes back only once has come back.</summary>
            public bool breathed;
            /// <summary>A blow holds it back by so many percent until then.</summary>
            public int slowed;
            public int slowedUntil;
            public Aura[] auras = new Aura[2];
            /// <summary>Who has let it out, -1 for nobody; and hundredths of a step until it lets out others itself.</summary>
            public int from = -1;
            /// <summary>It got out beside them, as an escort.</summary>
            public bool escorts;
            public int waveIn;
            /// <summary>The wall it has chosen + 1, 0 for none.</summary>
            public int breaks;
            /// <summary>Less than half of its hitpoints were left once, and until then that makes it stronger.</summary>
            public bool faltered;
            public int lastUntil;
            /// <summary>What comes back after that, and after a rally.</summary>
            public Salve[] salves = new Salve[2];
            /// <summary>Percent more damage for stars, and until then it is faster because of one.</summary>
            public int starred;
            public int dashUntil;
            /// <summary>By then all the blows are saved up that will do nothing to it.</summary>
            public int wardFull;
            /// <summary>Tenths of a percent more damage for blows it took, and for whoever it has struck down.</summary>
            public int grudge;
            public int prize;
            /// <summary>An alarm makes it strike more often and run faster.</summary>
            public int alarmRate;
            public int alarmSpeed;
            /// <summary>How many percent more often it strikes while a tactic drives it on.</summary>
            public int rushRate;
            /// <summary>Since version 9: until then an alarm makes it faster; and the building whose waves it came with, or -1.</summary>
            public int alarmUntil;
            public int house = -1;
            /// <summary>What all who have chosen it would do to it with one blow each.</summary>
            public int hunted;
            /// <summary>Steps until it looks for defenders again; until then it stands where it is.</summary>
            public int looksIn;
            public int restsUntil;
            /// <summary>Where its target stood when it was chosen, and whether it has struck it since.</summary>
            public int markX;
            public int markY;
            public bool fought;
            /// <summary>It has answered a call and hears no other one until it looks for something new to do.</summary>
            public bool answered;
            /// <summary>It has struck a wall: from now on it does what everybody does.</summary>
            public bool rammed;
            /// <summary>By how much the next point of its way is moved.</summary>
            public int swayX;
            public int swayY;
            /// <summary>A plane: runs it has flown and bombs it still has, the point it flies to, whether it is past its target or on its way home, and when it can be used again.</summary>
            public int runs;
            public int bombs;
            public int headX;
            public int headY;
            public bool past;
            public bool leaving;
            public int readyAt;

            public bool Alive() {
                return hp > 0 && !gone;
            }
        }

        public sealed class Drone {
            public BattleRecord.DroneStat stat;
            /// <summary>Index of the building without which it falls, -1 for none.</summary>
            public int house = -1;
            public bool up;
            public int x;
            public int y;
            public int toX;
            public int toY;
            /// <summary>A patrol turns back to here.</summary>
            public int backX;
            public int backY;
            /// <summary>The attacker's works only where it was sent to, not on the way.</summary>
            public bool there;
            public int rests;
            /// <summary>The directive whose turn it is, the steps it has left, and those until it begins.</summary>
            public int turn;
            public int left;
            public int waits;
            public int beat;
            /// <summary>The next order can be given then.</summary>
            public int readyAt;
            /// <summary>How often each directive has begun.</summary>
            public int[] begun = new int[0];
        }

        internal sealed class Hit {
            public int due;
            public int side;
            /// <summary>The unit or the building it comes from, -1 for neither.</summary>
            public int source = -1;
            public int from = -1;
            public int targetKind;
            public int target;
            public int x;
            public int y;
            public int damage;
            /// <summary>Percent on top, from whoever struck.</summary>
            public int power;
            public int splash;
            /// <summary>Everybody that near feels it as well.</summary>
            public int near;
            public int marks;
            /// <summary>Part of it has come back from a wall already.</summary>
            public bool pricked;
            public string bonusKind = "";
            public int bonusPercent = 100;
            public int[] against = NOTHING_MORE;
            public string aims = "all";
            /// <summary>What the munitions of whoever struck do to those it hits.</summary>
            public BattleRecord.ExtraStat extra = PLAIN;
            /// <summary>Since version 9: whom a blow that bursts was meant for. Less of it gets to whoever stands farther away, and half as much to all others.</summary>
            public int mainKind;
            public int main = -1;
            public bool fades;
            public bool halves;
            /// <summary>It hits whoever the building aims at when it arrives.</summary>
            public bool follows;
            /// <summary>The way a blow goes that only goes one way.</summary>
            public int coneX;
            public int coneY;
            /// <summary>Thousandths of the blow that get to whoever is hit now.</summary>
            public int share = WHOLE;
        }

        /// <summary>A plane that is back, with what it has left of its hitpoints.</summary>
        internal sealed class Berth {
            public int slot;
            public int hp;
            public int ready;
            public bool back;
        }

        /// <summary>Straw soldiers of the attacker.</summary>
        private const string DECOY = "decoysoldier";

        internal sealed class Active {
            public BattleRecord.TacticSlot stat;
            public int start;
            public int x;
            public int y;
        }

        /// <summary>Where a detachment comes onto the field, one after the other.</summary>
        internal sealed class Marker {
            public int detachment;
            public int x;
            public int y;
            public int sent;
        }

        /// <summary>Ground on which attackers are slow: caltrops, or what is left of a bastion.</summary>
        internal sealed class Patch {
            public int x;
            public int y;
            public int radius;
            public int percent;
            public int until;
            /// <summary>Whoever stands on it strikes so many percent less hard.</summary>
            public int dulls;
        }

        /// <summary>What happened in the last step, for pictures and sound only, and only if somebody watches. The rules never read it.</summary>
        public readonly List<BattleEvent> events = new();
        public bool watched;
        /// <summary>An order that is to be shown with the next step.</summary>
        private BattleEvent heard;
        /// <summary>The attackers on the field when the buildings begin their turn: which units, and where.</summary>
        private int[] foe = new int[64];
        private int[] foeX = new int[64];
        private int[] foeY = new int[64];
        private int foes;

        public readonly BattleRecord record;
        public readonly List<Structure> structures = new();
        public readonly List<Unit> units = new();
        public readonly List<Drone> drones = new();
        private readonly List<Hit> hits = new();
        private readonly List<Active> active = new();
        private readonly List<Marker> markers = new();
        private readonly List<Patch> patches = new();
        private readonly Grid grid;
        private readonly Rng scatter;
        public readonly int[] armyLeft;
        public readonly int[] tacticsLeft;
        /// <summary>The next rally can be called then.</summary>
        public int rallyAt;
        private int refused;
        private int tick;
        private int gridRevision;
        private int pathsThisStep;
        private long totalWeight;
        private bool quickFall;
        private bool wallFell;
        /// <summary>Buildings that hold attackers back around them, and those that tend defenders.</summary>
        private readonly List<Structure> holders = new();
        private readonly List<Structure> tenders = new();
        /// <summary>Units whose own side does better around them.</summary>
        private readonly List<Unit> standards = new();
        /// <summary>Types of traps of which one has been made harmless.</summary>
        private readonly List<string> disarmed = new();
        private int starsWon;
        private bool raided;
        /// <summary>It goes by the rules as the documentation of the research has them. From here on: only then.</summary>
        private readonly bool exact;
        private readonly bool accompanied;
        /// <summary>Where defenders appear, and by how much the points of a way are moved.</summary>
        private readonly Rng doors;
        private readonly Rng sways;
        /// <summary>What all who have come are worth to a Missile Silo.</summary>
        private int danger;
        private int idle;
        private bool begun;
        /// <summary>One of the attackers stands on the ground; so many rescuers have come since, and the next one does then.</summary>
        private bool landed;
        private int rescued;
        private int rescueIn;
        /// <summary>Planes that have come back, and how many of each slot have never flown.</summary>
        private readonly List<Berth> berths = new();
        private readonly int[] fresh;
        private bool ended;
        private long hash;

        public Battle(BattleRecord record) {
            if (!BattleRecord.Known(record.simVersion)) {
                throw new ArgumentException("record needs simulation version " + record.simVersion);
            }
            this.record = record;
            exact = record.simVersion >= BattleRecord.DOCUMENTED;
            accompanied = record.simVersion >= BattleRecord.ACCOMPANIED;
            grid = new Grid(record.gridSize, record.wallCost, record.climbCost);
            scatter = new Rng(record.seed, 1);
            doors = new Rng(record.seed, 2);
            sways = new Rng(record.seed, 3);
            if (record.wallMost > 0) {
                grid.Price(record.wallLeast, record.wallMost, record.structures.Count);
            }
            BattleRecord.StructureStat[] stats = new BattleRecord.StructureStat[record.structures.Count];
            for (int i = 0; i < stats.Length; i++) { // in the order of ids, however they have arrived
                int at = i;
                while (at > 0 && stats[at - 1].id > record.structures[i].id) {
                    stats[at] = stats[at - 1];
                    at--;
                }
                stats[at] = record.structures[i];
            }
            for (int i = 0; i < stats.Length; i++) {
                BattleRecord.StructureStat stat = stats[i];
                Structure s = new Structure();
                s.index = i;
                s.stat = stat;
                s.hp = stat.hp;
                s.inside = stat.guards.Count == 0 ? 0 : stat.guards[0].count;
                if (stat.kind != "trap") {
                    grid.Block(stat.x, stat.y, stat.size, stat.court, i, stat.kind == "wall", stat.opens);
                }
                if (stat.kind == "wall" && record.wallMost > 0) {
                    grid.Level(i, stat.level, stat.slow > 0);
                }
                if (s.Counts()) {
                    totalWeight += stat.hp;
                }
                if (stat.holds > 0) {
                    holders.Add(s);
                }
                if (stat.tends > 0) {
                    tenders.Add(s);
                }
                s.sent = new int[stat.guards.Count];
                s.wait = new int[stat.guards.Count];
                s.awake = new bool[stat.guards.Count];
                structures.Add(s);
            }
            if (record.land.Length > 0) {
                Outskirts();
            }
            armyLeft = new int[record.army.Count];
            for (int i = 0; i < armyLeft.Length; i++) {
                armyLeft[i] = record.army[i].count;
            }
            fresh = Arrays.copyOf(armyLeft, armyLeft.Length);
            tacticsLeft = new int[record.tactics.Count];
            for (int i = 0; i < tacticsLeft.Length; i++) {
                tacticsLeft[i] = record.tactics[i].count;
            }
            for (int i = 0; i < record.drones.Count; i++) {
                Drone d = new Drone();
                d.stat = record.drones[i];
                d.left = d.stat.directives.Count == 0 ? 0 : d.stat.directives[0].lasts;
                for (int k = 0; k < structures.Count; k++) {
                    d.house = structures[k].stat.id == d.stat.house ? k : d.house;
                }
                if (d.stat.side == GUARD) { // it is in the air already, and goes to and fro between its house and the middle of the town
                    d.up = true;
                    d.x = d.stat.fromX;
                    d.y = d.stat.fromY;
                    d.toX = d.stat.toX;
                    d.toY = d.stat.toY;
                    d.backX = d.x;
                    d.backY = d.y;
                }
                drones.Add(d);
            }
            Rehash();
        }

        /// <summary>Runs a whole battle. Orders must be sorted by tick; those the rules forbid are skipped, and counted.</summary>
        public static BattleResult Run(BattleRecord record, List<Order> orders) {
            return Fought(record, orders).Result();
        }

        /// <summary>The same, for whoever wants to look closer at how it went.</summary>
        public static Battle Fought(BattleRecord record, List<Order> orders) {
            Battle battle = new Battle(record);
            int next = 0;
            while (!battle.ended) {
                while (next < orders.Count && orders[next].tick <= battle.tick) {
                    if (orders[next].tick != battle.tick || !battle.Give(orders[next])) {
                        battle.refused++;
                    }
                    next++;
                }
                battle.Step();
            }
            battle.refused += orders.Count - next;
            return battle;
        }

        /// <summary>How many orders the rules forbade, or came for a battle that was over. A device that keeps to the rules sends none.</summary>
        public int Refused() {
            return refused;
        }

        public int Tick() {
            return tick;
        }

        public bool Ended() {
            return ended;
        }

        public long Hash() {
            return hash;
        }

        public static string Hex(long value) {
            return ((ulong)value).ToString("x16");
        }

        // ------------------------------------------------------------------ orders

        /// <summary>Applies an order to the coming step. False, and no change at all, if the rules forbid it.</summary>
        public bool Give(Order o) {
            if (ended || o.tick != tick) {
                return false;
            }
            switch (o.kind) {
                case Order.RETREAT:
                    ended = true;
                    Rehash();
                    return true;
                case Order.DEPLOY:
                    return Deploy(o);
                case Order.DETACH:
                    return Detach(o);
                case Order.INVOKE:
                    return Invoke(o);
                case Order.RALLY:
                    return Rally(o);
                case Order.FLY:
                    return Fly(o);
                default:
                    return false;
            }
        }

        private bool Outside(int x, int y) {
            int edge = record.gridSize * Grid.TILE;
            return x < 0 || y < 0 || x >= edge || y >= edge;
        }

        private int Inside(int at) {
            return Math.Max(0, Math.Min(record.gridSize * Grid.TILE - 1, at));
        }

        /// <summary>So many milliseconds in steps, always rounded up.</summary>
        private int Steps(int ms) {
            return (ms + record.tickMs - 1) / record.tickMs;
        }

        /// <summary>Ground that does not belong to the town.</summary>
        private void Outskirts() {
            int across = (record.gridSize - 2 * record.margin) / record.plot;
            bool[] own = new bool[across * across];
            for (int i = 0; i < record.land.Length; i++) {
                own[record.land[i]] = true;
            }
            for (int cell = 0; cell < record.gridSize * record.gridSize; cell++) {
                int x = cell % record.gridSize - record.margin;
                int y = cell / record.gridSize - record.margin;
                bool known = x >= 0 && y >= 0 && x / record.plot < across && y / record.plot < across;
                if (!known || !own[y / record.plot * across + x / record.plot]) {
                    grid.Roughen(cell);
                }
            }
        }

        /// <summary>Nobody comes that near to a building; since version 9 not even where one has fallen.</summary>
        private bool Clear(int x, int y) {
            if (Outside(x, y)) {
                return false;
            }
            long gap = (long)record.deployGap * record.deployGap;
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                if ((exact || s.Alive()) && s.stat.kind != "trap" && ToStructure(x, y, s) < gap) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>Where somebody comes onto the field who is sent to this point: there, or in the nearest free one of the cells around it; or null.</summary>
        private int[] Spot(int x, int y) {
            if (Clear(x, y)) {
                return new int[] {x, y};
            }
            if (!exact || Outside(x, y)) {
                return null;
            }
            int[] best = null;
            int here = grid.CellAt(x, y);
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    int px = grid.CentreX(here) + i * Grid.TILE;
                    int py = grid.CentreY(here) + j * Grid.TILE;
                    if (Clear(px, py) && (best == null || Squared(x, y, px, py) < Squared(x, y, best[0], best[1]))) {
                        best = new int[] {px, py};
                    }
                }
            }
            return best;
        }

        public bool CanDeployAt(int x, int y) {
            return Spot(x, y) != null;
        }

        /// <summary>The same for this slot: a plane can be sent anywhere, for it comes in from the edge.</summary>
        public bool CanDeploy(int slot, int x, int y) {
            return Flown(record.unitStats[record.army[slot].stat]) ? !Outside(x, y) : CanDeployAt(x, y);
        }

        private bool Flown(BattleRecord.UnitStat stat) {
            return exact && stat.plane;
        }

        private bool Deploy(Order o) {
            if (o.slot < 0 || o.slot >= armyLeft.Length || armyLeft[o.slot] <= 0 || record.army[o.slot].detachment > 0 || !CanDeploy(o.slot, o.x, o.y)) {
                return false;
            }
            armyLeft[o.slot]--;
            Arrive(record.unitStats[record.army[o.slot].stat], o.slot, o.x, o.y);
            Raid(o.x, o.y);
            return true;
        }

        /// <summary>One of the attackers comes onto the field.</summary>
        private void Arrive(BattleRecord.UnitStat stat, int slot, int x, int y) {
            begun = true;
            danger += stat.danger;
            if (Flown(stat)) {
                Launch(stat, slot, x, y);
                return;
            }
            landed = landed || !stat.flies;
            int[] at = Spot(x, y);
            Spawn(stat, ATTACKER, slot, at == null ? x : at[0], at == null ? y : at[1]);
        }

        /// <summary>A plane comes in from the edge that is nearest to the point it is sent to. Those that have not flown yet go first.</summary>
        private void Launch(BattleRecord.UnitStat stat, int slot, int x, int y) {
            int edge = record.gridSize * Grid.TILE - 1;
            bool across = Math.Min(x, edge - x) < Math.Min(y, edge - y);
            Spawn(stat, ATTACKER, slot, across ? (x * 2 < edge ? 0 : edge) : x, across ? y : (y * 2 < edge ? 0 : edge));
            Unit u = units[units.Count - 1];
            u.goalX = x;
            u.goalY = y;
            u.bombs = stat.bombs;
            if (slot < 0) {
                return;
            }
            if (fresh[slot] > 0) {
                fresh[slot]--;
                return;
            }
            for (int i = 0; i < berths.Count; i++) {
                if (berths[i].slot == slot && berths[i].back) {
                    u.hp = berths[i].hp;
                    berths.RemoveAt(i);
                    return;
                }
            }
        }

        /// <summary>With the first of the attackers others come out of the woods, at the edge that is nearest to him.</summary>
        private void Raid(int x, int y) {
            if (raided || record.raiders < 0) {
                return;
            }
            raided = true;
            int edge = record.gridSize * Grid.TILE - 1;
            bool across = Math.Min(x, edge - x) < Math.Min(y, edge - y);
            for (int i = 0; i < record.raidersCount; i++) {
                int along = (i + 1) / 2 * (i % 2 == 0 ? 600 : -600);
                int ax = across ? (x * 2 < edge ? 0 : edge) : Inside(x + along);
                int ay = across ? Inside(y + along) : y * 2 < edge ? 0 : edge;
                Spawn(record.unitStats[record.raiders], ATTACKER, -1, ax, ay);
            }
        }

        /// <summary>The next slot of a detachment that still has somebody, or -1.</summary>
        private int WaitingIn(int detachment) {
            for (int i = 0; i < armyLeft.Length; i++) {
                if (record.army[i].detachment == detachment && armyLeft[i] > 0) {
                    return i;
                }
            }
            return -1;
        }

        /// <summary>A whole detachment with one order: from now on one of its troops comes onto the field in every step.</summary>
        private bool Detach(Order o) {
            if (o.slot <= 0 || WaitingIn(o.slot) < 0 || !CanDeployAt(o.x, o.y)) {
                return false;
            }
            for (int i = 0; i < markers.Count; i++) {
                if (markers[i].detachment == o.slot) {
                    return false;
                }
            }
            int[] at = Spot(o.x, o.y);
            Marker m = new Marker();
            m.detachment = o.slot;
            m.x = at[0];
            m.y = at[1];
            markers.Add(m);
            Raid(o.x, o.y);
            return true;
        }

        private bool Invoke(Order o) {
            if (o.slot < 0 || o.slot >= tacticsLeft.Length || tacticsLeft[o.slot] <= 0 || Outside(o.x, o.y)) {
                return false;
            }
            BattleRecord.TacticSlot stat = record.tactics[o.slot];
            if (stat.kind == "troops") { // they come where troops may come, a little apart from each other
                bool planes = Flown(record.unitStats[stat.stat]);
                bool ground = !planes;
                for (int i = 0; i < stat.crew.Count; i++) {
                    ground = ground || !Flown(record.unitStats[stat.crew[i].stat]);
                }
                int[] at = ground ? Spot(o.x, o.y) : new int[] {o.x, o.y};
                if (at == null) {
                    return false;
                }
                int x = at[0];
                int y = at[1];
                tacticsLeft[o.slot]--;
                begun = true;
                danger += stat.danger;
                landed = landed || !record.unitStats[stat.stat].flies;
                for (int i = 0; i < stat.amount; i++) {
                    if (planes) {
                        Launch(record.unitStats[stat.stat], -1, x, y);
                    } else {
                        Spawn(record.unitStats[stat.stat], ATTACKER, -1, Inside(x + (i % 5 - 2) * 400), Inside(y + (i / 5 - 1) * 400));
                    }
                    units[units.Count - 1].leavesAt = stat.lasts == 0 ? 0 : tick + stat.lasts;
                }
                for (int i = 0; i < stat.alsoCount; i++) { // those who strike from afar stand behind
                    Spawn(record.unitStats[stat.also], ATTACKER, -1, Inside(x + (i % 5 - 2) * 400), Inside(y + (i / 5 + 1) * 400));
                }
                Crew(stat, x, y);
                if (stat.draws > 0) {
                    Draw(x, y, stat.draws, stat.amount);
                }
                Raid(x, y);
                return true;
            }
            tacticsLeft[o.slot]--;
            begun = true;
            danger += stat.danger;
            Cast(stat, o.x, o.y, tick + stat.later);
            if (exact && stat.kind == "rush") {
                Drive(stat, o.x, o.y);
            }
            return true;
        }

        /// <summary>The other groups of an army, one behind the other.</summary>
        private void Crew(BattleRecord.TacticSlot stat, int x, int y) {
            int before = stat.alsoCount;
            for (int k = 0; k < stat.crew.Count; k++) {
                BattleRecord.CrewStat c = stat.crew[k];
                BattleRecord.UnitStat who = record.unitStats[c.stat];
                landed = landed || !who.flies;
                for (int i = 0; i < c.count; i++) {
                    int place = before + i;
                    if (Flown(who)) {
                        Launch(who, -1, x, y);
                    } else {
                        Spawn(who, ATTACKER, -1, Inside(x + (place % 5 - 2) * 400), Inside(y + (place / 5 + 1) * 400));
                    }
                    units[units.Count - 1].leavesAt = stat.lasts == 0 ? 0 : tick + stat.lasts;
                }
                before += c.count;
            }
        }

        private void Cast(BattleRecord.TacticSlot stat, int x, int y, int start) {
            Active a = new Active();
            a.stat = stat;
            a.start = start;
            a.x = x;
            a.y = y;
            active.Add(a);
        }

        /// <summary>What goes off by itself begins with the next step.</summary>
        private void CastNext(BattleRecord.TacticSlot stat, int x, int y) {
            if (stat != null) {
                Cast(stat, x, y, tick + 1);
            }
        }

        /// <summary>Defenders that near go for the nearest of the last so many who have come.</summary>
        private void Draw(int x, int y, int radius, int last) {
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (!u.Alive() || u.side != GUARD || u.stat.heals || Squared(x, y, u.x, u.y) > (long)radius * radius) {
                    continue;
                }
                int best = -1;
                for (int k = units.Count - last; k < units.Count; k++) {
                    Unit t = units[k];
                    if (CanHit(u.stat.aims, t) && (best < 0 || Squared(u.x, u.y, t.x, t.y) < Squared(u.x, u.y, units[best].x, units[best].y))) {
                        best = k;
                    }
                }
                if (best >= 0) {
                    Aim(u, best);
                }
            }
        }

        /// <summary>Everybody in the circle runs to one target.</summary>
        private void Drive(BattleRecord.TacticSlot stat, int x, int y) {
            int goal = TargetAt(x, y);
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.Alive() && u.side == ATTACKER && !u.stat.plane && Squared(x, y, u.x, u.y) <= (long)stat.radius * stat.radius) {
                    Send(u, goal, x, y);
                }
            }
        }

        /// <summary>Everybody inside a building within that range comes out. Since version 9: one more wave does.</summary>
        private void CallOut(int x, int y, int range, int rate, int speed, int lasts) {
            for (int i = 0; i < structures.Count; i++) {
                Structure t = structures[i];
                if (exact) {
                    if (t.Alive() && t.stat.guardMost > 0 && t.stat.kind != "trap" && ToStructure(x, y, t) <= (long)range * range) {
                        t.flared = true;
                        t.alarmRate = rate;
                        t.alarmSpeed = speed;
                        t.alarmFor = lasts;
                    }
                    continue;
                }
                if (t.Alive() && t.inside > 0 && t.stat.kind != "trap" && ToStructure(x, y, t) <= (long)range * range) {
                    t.called = true;
                    t.alarmRate = Math.Max(t.alarmRate, rate);
                    t.alarmSpeed = Math.Max(t.alarmSpeed, speed);
                    t.gate = Math.Min(t.gate, 0);
                }
            }
        }

        /// <summary>Everybody on foot and on wheels goes to that building, or to that place, and only then looks around again.</summary>
        private bool Rally(Order o) {
            if (tick < rallyAt || Outside(o.x, o.y)) {
                return false;
            }
            int goal = TargetAt(o.x, o.y);
            bool anybody = false;
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (!u.Alive() || u.side != ATTACKER || (exact ? u.stat.plane : u.stat.flies)) {
                    continue;
                }
                anybody = true;
                u.runsUntil = record.rallyFor == 0 ? 0 : tick + (u.stat.ultra && record.ultraFor > 0 ? record.ultraFor : record.rallyFor) + record.rallyStays;
                if (u.extra.rallyMends > 0) {
                    MendSlowly(u, 1, u.extra.rallyMends, u.extra.rallyMendsFor);
                }
                Send(u, goal, o.x, o.y);
            }
            if (anybody) {
                rallyAt = tick + record.rallyPause;
                heard = new BattleEvent(BattleEventKind.RALLY, goal, o.x, o.y, o.x, o.y, 0, 0, "");
            }
            return anybody;
        }

        /// <summary>The building at that point, or -1.</summary>
        private int TargetAt(int x, int y) {
            int goal = -1;
            long best = (long)UNIT_REACH * UNIT_REACH;
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                long d = ToStructure(x, y, s);
                if (s.Alive() && s.stat.kind != "trap" && (d < best || (d == best && goal < 0))) {
                    best = d;
                    goal = i;
                }
            }
            return goal;
        }

        /// <summary>It drops whatever it does and goes to that building, or to that place.</summary>
        private void Send(Unit u, int goal, int x, int y) {
            u.rallying = true;
            if (u.breaks > 0) { // called away from the wall it had chosen
                grid.Choose(u.breaks - 1, -1);
                u.breaks = 0;
            }
            u.targetKind = goal >= 0 && !u.stat.heals ? STRUCTURE : PLACE;
            u.target = goal;
            u.goalX = x;
            u.goalY = y;
            u.way = null;
            u.lost = false;
        }

        private Drone DroneOf(int side) {
            for (int i = 0; i < drones.Count; i++) {
                if (drones[i].stat.side == side) {
                    return drones[i];
                }
            }
            return null;
        }

        /// <summary>Sends the attacker's drone somewhere; the first time it comes in from the nearest edge.</summary>
        private bool Fly(Order o) {
            Drone d = DroneOf(ATTACKER);
            if (d == null || tick < d.readyAt || Outside(o.x, o.y) || (d.readyAt > 0 && !d.up)) {
                return false;
            }
            if (!d.up) {
                int edge = record.gridSize * Grid.TILE - 1;
                bool across = Math.Min(o.x, edge - o.x) < Math.Min(o.y, edge - o.y);
                d.x = across ? (o.x * 2 < edge ? 0 : edge) : o.x;
                d.y = across ? o.y : (o.y * 2 < edge ? 0 : edge);
                d.up = true;
            }
            d.toX = o.x;
            d.toY = o.y;
            d.there = false;
            d.readyAt = tick + d.stat.pause;
            return true;
        }

        private void Spawn(BattleRecord.UnitStat stat, int side, int slot, int x, int y) {
            Unit u = new Unit();
            u.id = units.Count;
            u.stat = stat;
            u.extra = stat.extra == null ? PLAIN : stat.extra;
            u.born = tick;
            u.side = side;
            u.slot = slot;
            u.x = x;
            u.y = y;
            u.hp = stat.hp;
            u.waveIn = stat.waveFirst * 100;
            u.looksIn = exact ? Steps(LOOKS_MS) : 0;
            u.wardFull = tick + u.extra.wardEvery * u.extra.wardMost;
            if (u.extra.standardReach > 0) {
                standards.Add(u);
            }
            units.Add(u);
        }

        private void MendSlowly(Unit u, int which, int share, int lasts) {
            Salve s = new Salve();
            s.from = tick;
            s.lasts = lasts;
            s.share = share;
            u.salves[which] = s;
        }

        /// <summary>What a salve gives back in this step. Counted from its beginning, so that nothing is lost to rounding.</summary>
        private void Soothe(Unit u) {
            for (int i = 0; i < u.salves.Length; i++) {
                Salve s = u.salves[i];
                if (s == null) {
                    continue;
                }
                int age = tick - s.from + 1;
                long all = (long)u.stat.hp * s.share / 100;
                u.hp = Math.Min(u.stat.hp, u.hp + Mended(u, (int)(all * age / s.lasts - all * (age - 1) / s.lasts)));
                u.salves[i] = age >= s.lasts ? null : s;
            }
        }

        /// <summary>Others get out of it again and again, as long as not too many of them are on the field.</summary>
        private void LetGo(Unit u) {
            BattleRecord.UnitStat stat = u.stat;
            u.waveIn = Waited(u.waveIn, 100);
            if (u.waveIn > 0 || !u.Alive()) {
                return;
            }
            if (stat.waveReach > 0 && (u.targetKind != STRUCTURE || !structures[u.target].Alive() || ToStructure(u.x, u.y, structures[u.target]) > (long)stat.waveReach * stat.waveReach)) {
                return;
            }
            int room = stat.waveMost;
            int gunners = accompanied ? u.extra.escortCount : 0;
            for (int i = 0; i < units.Count; i++) {
                Unit t = units[i];
                if (t.from == u.id && t.Alive()) {
                    if (t.escorts) {
                        gunners--;
                    } else {
                        room--;
                    }
                }
            }
            if (room <= 0) {
                return;
            }
            u.waveIn += stat.waveEvery;
            int x = u.x;
            int y = u.y;
            int roof = stat.flies ? grid.BuildingOn(grid.CellAt(x, y)) : -1;
            int door = roof < 0 ? -1 : Door(structures[roof], x, y);
            if (door >= 0) { // nobody lands on a roof
                x = grid.CentreX(door);
                y = grid.CentreY(door);
            }
            if (u.side == ATTACKER && stat.flies && !u.unloaded) {
                CastNext(record.landingCast, x, y);
                u.unloaded = true;
            }
            for (int i = Math.Min(room, stat.wave) - 1; i >= 0; i--) {
                Spawn(record.unitStats[stat.lets], u.side, -1, Inside(x + (i % 3 - 1) * 250), Inside(y + (i / 3 % 3 - 1) * 250));
                units[units.Count - 1].from = u.id;
            }
            for (; gunners > 0; gunners--) { // they take nobody's place, and one that has fallen comes again with the next wave
                Spawn(record.unitStats[u.extra.escort], u.side, -1, x, y);
                units[units.Count - 1].from = u.id;
                units[units.Count - 1].escorts = true;
            }
        }

        /// <summary>How much whoever carries a standard, that close, makes of damage (true) or of cover for his own side.</summary>
        private int Standard(int side, int x, int y, bool damage) {
            int best = 0;
            for (int i = 0; i < standards.Count; i++) {
                Unit u = standards[i];
                int worth = damage ? u.extra.standardDamage : u.extra.standardCover;
                if (worth > best && u.Alive() && u.side == side && Squared(x, y, u.x, u.y) <= (long)u.extra.standardReach * u.extra.standardReach) {
                    best = worth;
                }
            }
            return best;
        }

        /// <summary>Every star that is won during the battle does something for some of the attackers.</summary>
        private void StarsRise() {
            int now = Stars(Percent());
            while (starsWon < now) {
                starsWon++;
                int present = units.Count;
                for (int i = 0; i < present; i++) {
                    Unit u = units[i];
                    if (!u.Alive() || u.side != ATTACKER) {
                        continue;
                    }
                    u.starred += u.extra.starDamage;
                    u.hp = Math.Min(u.stat.hp, u.hp + Mended(u, (int)((long)u.stat.hp * u.extra.starMends / 100)));
                    u.dashUntil = u.extra.starDash > 0 ? tick + u.extra.starDashFor : u.dashUntil;
                    for (int k = 0; k < u.extra.starCount; k++) {
                        Spawn(record.unitStats[u.extra.starStat], ATTACKER, -1, Inside(u.x + (k - 1) * 250), Inside(u.y + 250));
                    }
                }
            }
        }

        /// <summary>Buildings that look after the defenders around them.</summary>
        private void Tend() {
            for (int i = 0; i < tenders.Count; i++) {
                Structure s = tenders[i];
                if (!s.Alive() || tick < s.lockedUntil || tick % s.stat.tendEvery != 0) {
                    continue;
                }
                long reach = (long)s.stat.tendReach * s.stat.tendReach;
                for (int k = 0; k < units.Count; k++) {
                    Unit u = units[k];
                    if (u.Alive() && u.side == GUARD && Squared(CentreX(s), CentreY(s), u.x, u.y) <= reach) {
                        u.hp = Math.Min(u.stat.hp, u.hp + Mended(u, s.stat.tends));
                    }
                }
            }
        }

        // ------------------------------------------------------------------ one step

        public void Step() {
            if (ended) {
                return;
            }
            events.Clear();
            if (watched && heard != null) {
                events.Add(heard);
            }
            heard = null;
            pathsThisStep = 0;
            PulseTactics();
            for (int i = 0; i < drones.Count; i++) {
                ActDrone(drones[i]);
            }
            NoteFoes();
            for (int i = 0; i < structures.Count; i++) {
                ActStructure(structures[i]);
            }
            Tend();
            SendDetachments();
            if (exact) {
                Rescue();
                Hunters();
            }
            int present = units.Count;
            for (int i = 0; i < present; i++) {
                Unit u = units[i];
                if (u.Alive()) {
                    int x = u.x;
                    int y = u.y;
                    Soothe(u);
                    if (exact) {
                        Act(u);
                    } else {
                        ActUnit(u);
                    }
                    if (u.stat.wave > 0 && !Flown(u.stat)) {
                        LetGo(u);
                    }
                    u.moves = u.x != x || u.y != y;
                    if (!u.moves && u.extra.mends > 0) {
                        u.hp = Math.Min(u.stat.hp, u.hp + Mending(u.stat.hp, u.extra.mends, tick - u.born));
                    }
                }
            }
            Land();
            if (record.stellar) {
                StarsRise();
            }
            for (int i = patches.Count - 1; i >= 0; i--) {
                if (tick >= patches[i].until) {
                    patches.RemoveAt(i);
                }
            }
            tick++;
            if (exact) {
                ComeHome();
                idle = AttackCanGoOn() ? 0 : idle + 1;
                ended = tick >= record.maxTicks || (DestroyedWeight() == totalWeight && !Defended()) || idle > Steps(LAST_MS);
            } else {
                ended = tick >= record.maxTicks || DestroyedWeight() == totalWeight || !AttackCanGoOn();
            }
            Rehash();
        }

        private bool Defended() {
            for (int i = 0; i < units.Count; i++) {
                if (units[i].Alive() && units[i].side == GUARD) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>What everybody who has been chosen would have to take from one blow of each who has chosen him.</summary>
        private void Hunters() {
            for (int i = 0; i < units.Count; i++) {
                units[i].hunted = 0;
            }
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.Alive() && u.targetKind == UNIT && !u.stat.heals) {
                    units[u.target].hunted += BlowOf(u, units[u.target]);
                }
            }
        }

        private static int BlowOf(Unit u, Unit t) {
            long damage = u.stat.damage;
            for (int i = 0; i + 1 < u.stat.against.Length; i += 2) {
                if ((t.stat.traits >> u.stat.against[i] & 1) != 0) {
                    damage = damage * u.stat.against[i + 1] / 100;
                }
            }
            return (int)Math.Min(MOST_BLOW, damage);
        }

        /// <summary>Enough others go for it already.</summary>
        private static bool Enough(Unit t) {
            return (long)t.hunted * 100 >= (long)t.hp * ENOUGH;
        }

        /// <summary>Troops of coalitions come from the edge of the map, one after the other.</summary>
        private void Rescue() {
            if (!landed || record.rescuers.Count == 0) {
                return;
            }
            rescueIn--;
            if (rescueIn > 0) {
                return;
            }
            int before = 0;
            for (int i = 0; i < record.rescuers.Count; i++) {
                BattleRecord.GuardGroup g = record.rescuers[i];
                before += g.count;
                if (rescued < before) {
                    int edge = record.gridSize * Grid.TILE - 1;
                    int along = Pick(doors, edge);
                    int side = Pick(doors, 4);
                    Spawn(record.unitStats[g.stat], GUARD, -1, side == 0 ? 0 : side == 1 ? edge : along, side == 2 ? 0 : side == 3 ? edge : along);
                    rescued++;
                    rescueIn = Steps(RESCUE_MS);
                    return;
                }
            }
        }

        /// <summary>One of so many.</summary>
        private static int Pick(Rng rng, int of) {
            return (int)Math.Abs(rng.Next() % of);
        }

        /// <summary>Planes that have been away long enough can be sent again.</summary>
        private void ComeHome() {
            for (int i = 0; i < berths.Count; i++) {
                Berth b = berths[i];
                if (!b.back && tick >= b.ready) {
                    b.back = true;
                    armyLeft[b.slot]++;
                }
            }
        }

        private void SendDetachments() {
            for (int i = markers.Count - 1; i >= 0; i--) {
                Marker m = markers[i];
                int slot = WaitingIn(m.detachment);
                if (slot < 0) {
                    markers.RemoveAt(i);
                    continue;
                }
                armyLeft[slot]--;
                BattleRecord.UnitStat who = record.unitStats[record.army[slot].stat];
                if (Flown(who)) {
                    Launch(who, slot, m.x, m.y);
                } else {
                    Spawn(who, ATTACKER, slot, Inside(m.x + (m.sent % 5 - 2) * 400), Inside(m.y + (m.sent / 5 % 3 - 1) * 400));
                }
                begun = true;
                danger += who.danger;
                landed = landed || !who.flies;
                m.sent++;
            }
        }

        /// <summary>Pulses are planned from the start of the tactic, so none is lost to rounding.</summary>
        private void PulseTactics() {
            for (int i = 0; i < active.Count; i++) {
                Active a = active[i];
                int age = tick - a.start;
                if (a.stat.stingFor > 0 && age >= 0 && age < a.stat.stingFor) {
                    Sting(a);
                }
                if (Pulses(a.stat, age) == Pulses(a.stat, age - 1)) {
                    continue;
                }
                if (watched) {
                    events.Add(new BattleEvent(BattleEventKind.PULSE, -1, a.x, a.y, a.x, a.y, 0, a.stat.radius, a.stat.kind));
                }
                long reach = (long)a.stat.radius * a.stat.radius;
                if (a.stat.kind == "damage" || a.stat.kind == "lock") {
                    long wide = Math.Max(reach, (long)a.stat.wide * a.stat.wide);
                    for (int s = 0; s < structures.Count; s++) {
                        Structure t = structures[s];
                        long away = ToStructure(a.x, a.y, t);
                        if (!t.Alive() || t.stat.kind == "trap" || away > wide) {
                            continue;
                        }
                        if (a.stat.kind == "damage") {
                            int blow = away > reach ? a.stat.other : a.stat.amount;
                            HurtStructure(t, t.stat.resists && a.stat.resisted > 0 ? (int)((long)blow * a.stat.resisted / 100) : blow, 0);
                        } else if (!Near(t.auras, GUARD).guarded) {
                            t.lockedUntil = Math.Max(t.lockedUntil, tick + a.stat.amount);
                        }
                    }
                    continue;
                }
                bool disarms = a.stat.kind == "disarm";
                if (a.stat.kind == "bar" || disarms) {
                    for (int s = 0; s < structures.Count; s++) {
                        Structure t = structures[s];
                        bool trap = t.stat.kind == "trap";
                        if (!t.Alive() || trap != disarms || ToStructure(a.x, a.y, t) > reach) {
                            continue;
                        }
                        if (trap && !t.sprung) {
                            t.harmless = true;
                        } else if (!trap && t.stat.guards.Count > 0 && !Near(t.auras, GUARD).guarded) {
                            t.barredUntil = Math.Max(t.barredUntil, tick + a.stat.amount);
                        }
                    }
                    continue;
                }
                if (a.stat.kind == "betray") {
                    Convert(GUARD, a.x, a.y, a.stat.radius, a.stat.amount, "", a.stat.other, a.stat.pace);
                    continue;
                }
                for (int k = 0; k < units.Count; k++) {
                    Unit u = units[k];
                    if (!u.Alive() || Squared(a.x, a.y, u.x, u.y) > reach) {
                        continue;
                    }
                    if (a.stat.kind == "mend" || a.stat.kind == "shelter" || a.stat.kind == "rush") {
                        Help(u, a.stat);
                    } else if (a.stat.kind == "turn") {
                        if (u.side == GUARD && !u.stat.loyal && u.turnedUntil == 0) {
                            Turn(u, a.stat.amount);
                        }
                    } else if (u.side == ATTACKER && a.stat.kind == "heal") {
                        u.hp = Math.Min(u.stat.hp, u.hp + Mended(u, a.stat.amount));
                    } else if (u.side == ATTACKER) {
                        u.boost = a.stat.amount * (100 + u.extra.assault) / 100;
                        u.boostUntil = tick + (a.stat.every + 99) / 100;
                    }
                }
            }
            for (int i = active.Count - 1; i >= 0; i--) {
                Active a = active[i];
                if ((tick - a.start) * 100 >= a.stat.every * a.stat.pulses && tick - a.start >= a.stat.stingFor) {
                    active.RemoveAt(i);
                }
            }
        }

        /// <summary>A little for every defender in the circle.</summary>
        private void Sting(Active a) {
            Hit h = new Hit();
            h.side = ATTACKER;
            h.damage = a.stat.stings;
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.Alive() && u.side == GUARD && !u.stat.flies && Squared(a.x, a.y, u.x, u.y) <= (long)a.stat.radius * a.stat.radius) {
                    HurtUnit(u, h);
                }
            }
        }

        /// <summary>What a tactic does for one of the attackers.</summary>
        private void Help(Unit u, BattleRecord.TacticSlot t) {
            if (u.side != ATTACKER) {
                return;
            }
            if (t.kind == "mend") {
                u.hp = Math.Min(u.stat.hp, u.hp + Mended(u, (int)((long)u.stat.hp * t.amount / 1000)));
            } else if (t.kind == "shelter") {
                u.shelter = t.amount;
                u.shelterUntil = tick + t.lasts;
            } else {
                u.rush = (u.stat.ultra && t.ultra > 0 ? t.ultra : u.stat.heavy ? t.low : t.amount) * (100 + u.extra.assault) / 100;
                u.rushRate = t.rate;
                u.rushDamage = t.other;
                u.rushUntil = tick + t.lasts;
            }
        }

        /// <summary>So many of that side, the nearest first, fight for the other one from now on. Neither leaders nor those who heal do, and no planes.</summary>
        private int Convert(int side, int x, int y, int radius, int most, string only, int damage, int pace) {
            int done = 0;
            while (done < most) {
                Unit best = null;
                long nearest = (long)radius * radius + 1;
                for (int k = 0; k < units.Count; k++) {
                    Unit u = units[k];
                    if (u.Alive() && u.side == side && !u.stat.loyal && !u.stat.heals && !u.stat.flies && u.turnedUntil == 0 && Among(u.stat, only) && Squared(x, y, u.x, u.y) < nearest) {
                        nearest = Squared(x, y, u.x, u.y);
                        best = u;
                    }
                }
                if (best == null) {
                    return done;
                }
                Turn(best, int.MaxValue - tick);
                best.turnedDamage = damage;
                best.turnedPace = pace;
                done++;
            }
            return done;
        }

        /// <summary>How many pulses the first steps of a tactic bring, up to and with the one numbered age.</summary>
        private static int Pulses(BattleRecord.TacticSlot stat, int age) {
            return age < 0 ? 0 : Math.Min(stat.pulses, age * 100 / stat.every + 1);
        }

        /// <summary>It fights for the other side for so many steps.</summary>
        private void Turn(Unit u, int steps) {
            u.side = 1 - u.side;
            u.turnedUntil = steps == 0 ? 0 : tick + steps;
            u.rallying = false;
            u.targetKind = NOTHING;
            u.way = null;
            u.lost = false;
            if (watched) {
                events.Add(new BattleEvent(BattleEventKind.TURNED, u.id, u.x, u.y, 0, 0, steps, 0, u.stat.type));
            }
        }

        /// <summary>One step of waiting. What a step comes too late is kept and shortens the next wait, so everything happens as often
        /// as the data say, whatever the length of a step.</summary>
        private static int Waited(int left, int pace) {
            return Math.Max(1 - pace, left - pace);
        }

        /// <summary>Since version 9 every time is rounded up to whole steps: what comes too late is lost. Only the guns of buildings keep it.</summary>
        private static int Counted(int left, int pace) {
            return Math.Max(0, left - pace);
        }

        // ------------------------------------------------------------------ drones

        private BattleRecord.DirectiveStat Near(Aura[] auras, int side) {
            Aura a = auras[side];
            return a != null && tick < a.until ? a.by : NONE;
        }

        private void Lease(Aura[] auras, Drone d) {
            Aura a = auras[d.stat.side];
            if (a == null) {
                a = new Aura();
                auras[d.stat.side] = a;
            }
            a.by = d.stat.directives[d.turn];
            a.which = d.turn;
            a.until = tick + AURA_LASTS;
        }

        private void ActDrone(Drone d) {
            if (!d.up) {
                return;
            }
            if (d.house >= 0 && !structures[d.house].Alive()) { // without its house nobody steers it
                Fell(d);
                return;
            }
            if (!d.there) {
                int dx = d.toX - d.x;
                int dy = d.toY - d.y;
                int distance = Root((long)dx * dx + (long)dy * dy);
                if (distance > d.stat.speed) {
                    d.x += dx * d.stat.speed / distance;
                    d.y += dy * d.stat.speed / distance;
                } else {
                    d.x = d.toX;
                    d.y = d.toY;
                    d.there = true;
                    d.rests = d.stat.rest;
                }
            } else if (d.stat.side == GUARD) { // to and fro, with a rest at each end
                d.rests--;
                if (d.rests <= 0) {
                    d.there = false;
                    int x = d.toX;
                    int y = d.toY;
                    d.toX = d.backX;
                    d.toY = d.backY;
                    d.backX = x;
                    d.backY = y;
                }
            }
            if (d.stat.directives.Count == 0 || (d.stat.side == ATTACKER && !d.there)) {
                return;
            }
            if (d.waits > 0) {
                d.waits--;
                return;
            }
            if (d.beat == 0 && !Begins(d)) {
                return;
            }
            BattleRecord.DirectiveStat now = d.stat.directives[d.turn];
            if (now.every > 0 && d.left < now.lasts && (now.lasts - d.left) % now.every == 0) {
                Betray(d, now);
            }
            d.beat--;
            if (d.beat <= 0) {
                d.beat = AURA_EVERY;
                Work(d, now);
            }
            d.left--;
            if (d.left <= 0) { // one after the other, and round again
                d.turn = (d.turn + 1) % d.stat.directives.Count;
                d.left = d.stat.directives[d.turn].lasts;
                d.waits = d.stat.gap;
                d.beat = 0;
            }
        }

        /// <summary>The directive whose turn it is begins, if it can still be done; otherwise the next one that can.</summary>
        private bool Begins(Drone d) {
            int n = d.stat.directives.Count;
            if (d.begun.Length == 0) {
                d.begun = new int[n];
            }
            if (d.left < d.stat.directives[d.turn].lasts) {
                return true; // it has begun already
            }
            for (int i = 0; i < n; i++) {
                BattleRecord.DirectiveStat o = d.stat.directives[d.turn];
                if (o.uses == 0 || d.begun[d.turn] < o.uses) {
                    d.begun[d.turn]++;
                    Betray(d, o);
                    return true;
                }
                d.turn = (d.turn + 1) % n;
                d.left = d.stat.directives[d.turn].lasts;
            }
            return false;
        }

        private void Betray(Drone d, BattleRecord.DirectiveStat o) {
            if (o.converts > 0) {
                Convert(1 - d.stat.side, d.x, d.y, d.stat.radius, o.converts, o.only, 100 + o.converted, 100);
            }
        }

        private void Fell(Drone d) {
            d.up = false;
            if (watched) {
                events.Add(new BattleEvent(BattleEventKind.DRONE_DOWN, d.stat.side, d.x, d.y, 0, 0, 0, 0, ""));
            }
        }

        /// <summary>One pulse of a directive on everybody it is meant for.</summary>
        private void Work(Drone d, BattleRecord.DirectiveStat o) {
            long reach = (long)d.stat.radius * d.stat.radius;
            if (watched) {
                events.Add(new BattleEvent(BattleEventKind.PULSE, -1, d.x, d.y, d.x, d.y, 0, d.stat.radius, o.type));
            }
            if (o.on == "own" || o.on == "foe") {
                int side = o.on == "own" ? d.stat.side : 1 - d.stat.side;
                for (int i = 0; i < units.Count; i++) {
                    Unit u = units[i];
                    if (!u.Alive() || u.side != side || !Among(u.stat, o.only) || Squared(d.x, d.y, u.x, u.y) > reach) {
                        continue;
                    }
                    if (o.turns == 0) {
                        Lease(u.auras, d);
                    } else if (!u.stat.loyal && !u.stat.heals && !u.stat.flies && u.turnedUntil == 0) {
                        Turn(u, o.turns);
                        return; // one with each pulse, in older records
                    }
                }
                return;
            }
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                if (!s.Alive() || !Meant(s, o.on) || ToStructure(d.x, d.y, s) > reach) {
                    continue;
                }
                if (o.locks) {
                    s.lockedUntil = Math.Max(s.lockedUntil, tick + AURA_LASTS);
                }
                if (o.guarded) { // whoever has been silenced already hears it as well
                    s.lockedUntil = Math.Min(s.lockedUntil, tick);
                }
                s.hp = Math.Min(s.stat.hp, s.hp + (int)((long)s.stat.hp * o.mends / 1000));
                Lease(s.auras, d);
            }
        }

        private static bool Among(BattleRecord.UnitStat u, string only) {
            switch (only) {
                case "factory":
                    return u.factory;
                case "mounted":
                    return u.mounted;
                case "general":
                    return u.general;
                case "planes":
                    return u.flies;
                case "ground":
                    return !u.flies;
                default:
                    return true;
            }
        }

        private static bool Meant(Structure s, string on) {
            switch (on) {
                case "houses":
                    return s.stat.guards.Count > 0;
                case "traps":
                    return s.stat.kind == "trap" && !s.sprung;
                case "buildings":
                    return s.stat.kind != "trap";
                default:
                    return s.stat.type == on;
            }
        }

        /// <summary>What so much healing is worth to it now.</summary>
        private int Mended(Unit u, int amount) {
            return (int)((long)amount * (100 + Near(u.auras, ATTACKER).heal + Near(u.auras, GUARD).heal + u.extra.heal) / 100);
        }

        /// <summary>What comes back by itself in the step numbered age. Counted from the beginning, so that nothing is lost to rounding.</summary>
        private int Mending(int hp, int share, int age) {
            if (age % record.mendTicks != 0) {
                return 0;
            }
            long often = age / record.mendTicks;
            long each = (long)hp * share;
            return (int)(each * often / 10000 - each * (often - 1) / 10000);
        }

        /// <summary>Munitions make some blows from afar count for more.</summary>
        private static bool Far(int x, int y, int toX, int toY) {
            return Squared(x, y, toX, toY) >= (long)AFAR * AFAR;
        }

        // ------------------------------------------------------------------ structures

        private void ActStructure(Structure s) {
            if (!s.Alive()) {
                return;
            }
            if (s.stat.kind == "trap") {
                ActTrap(s);
                return;
            }
            if (tick < s.lockedUntil) { // the time that has run until now is not lost
                return;
            }
            BattleRecord.DirectiveStat own = Near(s.auras, GUARD);
            BattleRecord.DirectiveStat foe = Near(s.auras, ATTACKER);
            if (exact) {
                int pace = Math.Max(LEAST_SPEED, 100 + own.rate + foe.rate);
                if (s.stat.guardMost > 0) {
                    Waves(s, pace);
                }
                if (s.stat.guards.Count > s.stat.endless) {
                    Once(s, pace);
                }
            } else if (s.inside > 0) {
                SendGuard(s, Math.Max(LEAST_SPEED, 100 + own.rate + foe.rate));
            }
            BattleRecord.StructureStat stat = s.stat;
            if (stat.mends > 0) {
                s.hp = Math.Min(stat.hp, s.hp + Mending(stat.hp, stat.mends, tick));
            }
            if (stat.damage <= 0) {
                return;
            }
            int range = stat.range * Math.Max(LEAST_SPEED, 100 + own.reach + foe.reach) / 100;
            if (exact) {
                bool anew = stat.pulses || stat.threat > 0; // the time of the others runs on and on, whether there is anybody or not
                s.cooldown = anew ? Counted(s.cooldown, 100) : Waited(s.cooldown, 100);
                s.target = stat.threat > 0 ? Crowd(s, range) : NearestAttacker(s, stat.minRange, range);
                if (stat.threat > 0 && !Awake(s)) {
                    return;
                }
                if (s.cooldown > 0) {
                    return;
                }
                if (s.target < 0) {
                    s.cooldown += anew ? 0 : stat.period;
                    return;
                }
            } else {
                s.cooldown = Waited(s.cooldown, 100);
                if (s.cooldown > 0) {
                    return;
                }
                if (s.target < 0 || !InReach(s, units[s.target], range)) {
                    s.target = NearestAttacker(s, stat.minRange, range);
                }
                if (s.target < 0 || (stat.threat > 0 && Threat(s, range) < stat.threat)) {
                    return;
                }
            }
            Unit t = units[s.target];
            bool far = Far(CentreX(s), CentreY(s), t.x, t.y);
            s.cooldown += far ? stat.period * 100 / (100 + stat.farRate) : stat.period;
            int power = own.damage + foe.damage + (far ? stat.farDamage : 0) + (stat.kind == "defence" ? Standard(GUARD, CentreX(s), CentreY(s), true) : 0);
            if (stat.surge > 0 && tick >= s.surgeAt) {
                power += stat.surge;
                s.surgeAt = tick + stat.surgeEvery;
            }
            if (stat.pulses && stat.slow > 0 && tick >= s.keptUntil) { // nobody gets away from it quickly
                s.keptUntil = tick + stat.slowFor;
                Mire(CentreX(s), CentreY(s), range, stat.slow, s.keptUntil);
            }
            if (stat.pulses) { // everybody around it at once
                for (int i = 0; i < units.Count; i++) {
                    Unit u = units[i];
                    if (u.side == ATTACKER && CanHit(stat.aims, u) && InReach(s, u, range)) {
                        Shoot(s, u, power);
                    }
                }
                if (watched) {
                    events.Add(new BattleEvent(BattleEventKind.PULSE, s.index, CentreX(s), CentreY(s), 0, 0, 0, range, stat.type));
                }
            } else if (stat.splash > 0) {
                Blast(s, t.x + scatter.Around(stat.scatter), t.y + scatter.Around(stat.scatter), -1, power);
            } else {
                Shoot(s, t, power);
                if (watched) {
                    events.Add(new BattleEvent(BattleEventKind.SHOT, s.index, CentreX(s), CentreY(s), t.x, t.y, stat.flight, 0, stat.type));
                }
            }
        }

        /// <summary>A silo wakes up when all who have come are worth enough, and then it never sleeps again.</summary>
        private bool Awake(Structure s) {
            if (!s.called && danger >= s.stat.threat - s.stat.warns) {
                s.called = true;
                if (watched) {
                    events.Add(new BattleEvent(BattleEventKind.PULSE, s.index, CentreX(s), CentreY(s), 0, 0, 0, s.stat.size * Grid.TILE, "warning"));
                }
            }
            s.roused = s.roused || danger >= s.stat.threat;
            return s.roused;
        }

        /// <summary>Around whom the attackers have the most hitpoints together; -1 if there is nobody.</summary>
        private int Crowd(Structure s, int range) {
            int best = -1;
            long most = 0;
            if (s.cooldown > 0) {
                return best; // nobody asks yet
            }
            for (int i = 0; i < foes; i++) {
                Unit u = units[foe[i]];
                if (!CanHit(s.stat.aims, u) || !InReach(s, u, range)) {
                    continue;
                }
                long sum = 0;
                for (int k = 0; k < foes; k++) {
                    Unit t = units[foe[k]];
                    sum += CanHit(s.stat.aims, t) && Squared(foeX[i], foeY[i], foeX[k], foeY[k]) <= (long)s.stat.splash * s.stat.splash ? t.hp : 0;
                }
                if (sum > most) {
                    most = sum;
                    best = foe[i];
                }
            }
            return best;
        }

        /// <summary>How dangerous those are whom it can reach: a silo keeps its missiles for the many.</summary>
        private int Threat(Structure s, int range) {
            int sum = 0;
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.side == ATTACKER && CanHit(s.stat.aims, u) && InReach(s, u, range)) {
                    sum += u.stat.space;
                }
            }
            return sum;
        }

        private void ActTrap(Structure s) {
            BattleRecord.StructureStat stat = s.stat;
            if (s.sprung) {
                if (s.luresUntil > 0 && tick >= s.luresUntil) { // the decoy is worn out
                    s.hp = 0;
                } else if (s.inside > 0) {
                    s.gate = Waited(s.gate, 100);
                    if (s.gate <= 0) {
                        LetOut(s, CentreX(s), CentreY(s));
                        s.gate += s.stat.guardPeriod;
                    }
                } else if (s.armedAt > 0 && tick >= s.armedAt) { // ready again
                    s.sprung = false;
                    s.armedAt = 0;
                    s.group = 0;
                    s.inside = stat.guards.Count == 0 ? 0 : stat.guards[0].count;
                    s.gate = 0;
                }
                return;
            }
            if (tick < s.lockedUntil || s.harmless) {
                return;
            }
            int foe = NearestAttacker(s, 0, stat.range);
            Drone d = stat.downs ? DroneOf(ATTACKER) : null;
            bool caught = d != null && d.up && Squared(CentreX(s), CentreY(s), d.x, d.y) <= (long)stat.range * stat.range;
            if (foe < 0 && !caught) {
                return;
            }
            if (record.disarms && !disarmed.Contains(stat.type)) {
                disarmed.Add(stat.type);
                s.harmless = true;
                if (watched) {
                    events.Add(new BattleEvent(BattleEventKind.PULSE, -1, CentreX(s), CentreY(s), CentreX(s), CentreY(s), 0, Grid.TILE, "disarm"));
                }
                return;
            }
            s.sprung = true;
            s.armedAt = stat.rearms > 0 ? tick + stat.rearms : 0;
            if (watched) {
                events.Add(new BattleEvent(BattleEventKind.SPRUNG, s.index, CentreX(s), CentreY(s), 0, 0, stat.flight, stat.splash, stat.type));
            }
            if (caught) {
                Fell(d);
            }
            if (stat.damage > 0) { // whatever flies is meant for the one who came near, everything else goes off where it lies
                bool missile = stat.flight > 0 && foe >= 0;
                Blast(s, missile ? units[foe].x : CentreX(s), missile ? units[foe].y : CentreY(s), missile ? foe : -1, Near(s.auras, GUARD).damage);
                if (stat.cone && foe >= 0) {
                    hits[hits.Count - 1].coneX = units[foe].x - CentreX(s);
                    hits[hits.Count - 1].coneY = units[foe].y - CentreY(s);
                }
            }
            if (stat.slow > 0) {
                Mire(CentreX(s), CentreY(s), stat.splash, stat.slow, tick + stat.slowFor);
                patches[patches.Count - 1].dulls = stat.dulls;
            }
            if (stat.alert > 0) {
                CallOut(CentreX(s), CentreY(s), stat.alert, stat.alertRate, stat.alertSpeed, stat.alertFor);
            }
            if (stat.lure > 0) {
                s.luresUntil = tick + stat.lureFor;
                for (int i = 0; i < units.Count; i++) {
                    Unit u = units[i];
                    if (u.Alive() && u.side == ATTACKER && !u.stat.flies && !u.stat.heals && Squared(CentreX(s), CentreY(s), u.x, u.y) <= (long)stat.lure * stat.lure) {
                        u.rallying = true; // nothing else counts until the decoy is gone
                        u.targetKind = STRUCTURE;
                        u.target = s.index;
                        u.way = null;
                        u.lost = false;
                    }
                }
            }
        }

        private void Mire(int x, int y, int radius, int percent, int until) {
            Patch p = new Patch();
            p.x = x;
            p.y = y;
            p.radius = radius;
            p.percent = percent;
            p.until = until;
            patches.Add(p);
        }

        /// <summary>Since version 9: wave after wave, for as long as there is somebody near.</summary>
        private void Waves(Structure s, int pace) {
            BattleRecord.StructureStat stat = s.stat;
            s.gate = Counted(s.gate, pace);
            if (tick < s.barredUntil) {
                return;
            }
            if (s.flared) {
                s.flared = false;
                Wave(s, true);
            }
            if (s.gate > 0 || NearestAttacker(s, 0, stat.guardRange) < 0) {
                return;
            }
            if (!s.roused) { // they have to arm themselves first
                s.roused = true;
                s.gate = stat.guardFirst;
                return;
            }
            Wave(s, false);
            s.gate = stat.guardPeriod;
        }

        private void Wave(Structure s, bool alarmed) {
            int room = s.stat.guardMost;
            for (int i = 0; i < units.Count; i++) {
                room -= units[i].house == s.index && units[i].Alive() ? 1 : 0;
            }
            if (accompanied && room <= 0) { // nobody comes, so nobody comes along
                return;
            }
            for (int i = Math.Min(room, Math.Max(1, s.stat.guardWave) + (s.waves == 0 ? s.stat.guardFirstMore : 0)); i > 0; i--) {
                ComeOut(s, s.stat.guards[s.group].stat, alarmed);
                units[units.Count - 1].house = s.index;
                s.inside--;
                if (s.inside <= 0) { // and round again
                    s.group = (s.group + 1) % s.stat.endless;
                    while (s.stat.guards[s.group].along) {
                        for (int k = s.stat.guards[s.group].count; k > 0; k--) {
                            ComeOut(s, s.stat.guards[s.group].stat, alarmed);
                        }
                        s.group = (s.group + 1) % s.stat.endless;
                    }
                    s.inside = s.stat.guards[s.group].count;
                }
            }
            for (int i = s.stat.waveCount + (s.waves == 0 ? s.stat.firstCount : 0) - 1; i >= 0; i--) {
                ComeOut(s, i < s.stat.waveCount ? s.stat.waveStat : s.stat.firstStat, alarmed);
            }
            s.waves++;
        }

        /// <summary>Since version 9: whoever only comes once. Every group has a distance and times of its own.</summary>
        private void Once(Structure s, int pace) {
            for (int i = s.stat.endless; i < s.stat.guards.Count; i++) {
                BattleRecord.GuardGroup g = s.stat.guards[i];
                if (s.sent[i] >= g.count) {
                    continue;
                }
                if (!s.awake[i]) {
                    if (NearestAttacker(s, 0, g.reach) < 0) {
                        continue;
                    }
                    s.awake[i] = true;
                    s.wait[i] = g.first;
                    if (g.first > 0) {
                        continue;
                    }
                }
                s.wait[i] = Counted(s.wait[i], pace);
                if (s.wait[i] > 0 || tick < s.barredUntil) {
                    continue;
                }
                int many = g.every == 0 ? g.count - s.sent[i] : 1;
                for (int k = 0; k < many; k++) {
                    ComeOut(s, g.stat, false);
                    s.sent[i]++;
                }
                s.wait[i] = g.every;
            }
        }

        /// <summary>A defender steps out of a building, wherever there is a free cell beside it.</summary>
        private void ComeOut(Structure s, int stat, bool alarmed) {
            int door = AnyDoor(s);
            Spawn(record.unitStats[stat], GUARD, -1, door < 0 ? CentreX(s) : grid.CentreX(door), door < 0 ? CentreY(s) : grid.CentreY(door));
            Unit u = units[units.Count - 1];
            u.hp = Math.Max(1, u.hp - (int)((long)u.hp * Near(s.auras, ATTACKER).weaken / 100));
            if (alarmed) {
                u.alarmRate = s.alarmRate;
                u.alarmSpeed = s.alarmSpeed;
                u.alarmUntil = tick + s.alarmFor;
            }
        }

        private int AnyDoor(Structure s) {
            int free = 0;
            int found = -1;
            for (int round = 0; round < 2; round++) { // first they are counted, then one is taken
                int left = round == 0 ? 0 : Pick(doors, free);
                for (int y = s.stat.y - 1; y <= s.stat.y + s.stat.size; y++) {
                    for (int x = s.stat.x - 1; x <= s.stat.x + s.stat.size; x++) {
                        if (!grid.Open(x, y)) {
                            continue;
                        }
                        if (round == 0) {
                            free++;
                        } else if (left == 0 && found < 0) {
                            found = y * grid.size + x;
                        } else {
                            left--;
                        }
                    }
                }
                if (free == 0) {
                    return -1;
                }
            }
            return found;
        }

        private void SendGuard(Structure s, int pace) {
            s.gate = Waited(s.gate, pace);
            if (tick < s.barredUntil) {
                return;
            }
            int enemy = s.gate > 0 ? -1 : NearestAttacker(s, 0, s.called ? FAR : s.stat.guardRange);
            if (enemy < 0) {
                return;
            }
            if (!s.roused && !s.called && s.stat.guardFirst > 0) { // they have to arm themselves first
                s.roused = true;
                s.gate = s.stat.guardFirst;
                return;
            }
            s.roused = true;
            int door = Door(s, units[enemy].x, units[enemy].y);
            for (int i = Math.Max(1, s.stat.guardWave); i > 0 && s.inside > 0; i--) {
                LetOut(s, door < 0 ? CentreX(s) : grid.CentreX(door), door < 0 ? CentreY(s) : grid.CentreY(door));
            }
            for (int i = s.stat.waveCount + (s.waves == 0 ? s.stat.firstCount : 0) - 1; i >= 0; i--) {
                Spawn(record.unitStats[i < s.stat.waveCount ? s.stat.waveStat : s.stat.firstStat], GUARD, -1, door < 0 ? CentreX(s) : grid.CentreX(door), door < 0 ? CentreY(s) : grid.CentreY(door));
            }
            s.waves++;
            s.gate += s.stat.guardPeriod;
        }

        private void LetOut(Structure s, int x, int y) {
            Spawn(record.unitStats[s.stat.guards[s.group].stat], GUARD, -1, x, y);
            Unit u = units[units.Count - 1];
            u.hp = Math.Max(1, u.hp - (int)((long)u.hp * Near(s.auras, ATTACKER).weaken / 100));
            u.alarmRate = s.alarmRate;
            u.alarmSpeed = s.alarmSpeed;
            s.inside--;
            if (s.inside == 0) {
                s.group++;
                s.inside = s.group < s.stat.guards.Count ? s.stat.guards[s.group].count : 0;
            }
        }

        /// <summary>The free cell beside a building that is closest to that point; -1 if there is none.</summary>
        private int Door(Structure s, int px, int py) {
            int door = -1;
            long best = long.MaxValue;
            for (int y = s.stat.y - 1; y <= s.stat.y + s.stat.size; y++) {
                for (int x = s.stat.x - 1; x <= s.stat.x + s.stat.size; x++) {
                    if (!grid.Open(x, y)) {
                        continue;
                    }
                    int cell = y * grid.size + x;
                    long d = Squared(px, py, grid.CentreX(cell), grid.CentreY(cell));
                    if (d < best) {
                        best = d;
                        door = cell;
                    }
                }
            }
            return door;
        }

        private void Shoot(Structure s, Unit t, int power) {
            Hit h = new Hit();
            h.due = tick + s.stat.flight;
            h.side = GUARD;
            h.from = s.index;
            h.targetKind = UNIT;
            h.target = t.id;
            h.damage = s.stat.damage;
            h.power = power;
            h.follows = exact && !s.stat.pulses;
            h.near = s.stat.near;
            hits.Add(h);
        }

        /// <summary>Hits everybody around that point; around whoever it follows, if it follows one.</summary>
        private void Blast(Structure s, int x, int y, int follows, int power) {
            Hit h = new Hit();
            h.due = tick + s.stat.flight;
            h.side = GUARD;
            h.from = s.index;
            h.targetKind = follows < 0 ? NOTHING : UNIT;
            h.target = follows;
            h.x = x;
            h.y = y;
            h.damage = s.stat.damage;
            h.power = power;
            h.splash = s.stat.splash;
            h.aims = s.stat.aims;
            h.fades = exact && s.stat.threat == 0 && s.stat.kind != "trap"; // a missile and a mine strike everybody alike
            hits.Add(h);
            if (watched) {
                events.Add(new BattleEvent(BattleEventKind.LOB, s.index, CentreX(s), CentreY(s), x, y, s.stat.flight, s.stat.splash, s.stat.type));
            }
        }

        private bool InReach(Structure s, Unit u, int range) {
            long d = Squared(CentreX(s), CentreY(s), u.x, u.y);
            return u.Alive() && u.side == ATTACKER && d <= (long)range * range && d >= (long)s.stat.minRange * s.stat.minRange && InSight(s, u, d);
        }

        /// <summary>From so far away somebody can take aim at it: there may be a drone that covers it, or it has come this very moment.</summary>
        private bool InSight(Structure s, Unit u, long squared) {
            long hide = Near(u.auras, ATTACKER).hide;
            bool hidden = hide > 0 && squared > hide * hide || tick < u.born + u.extra.unseen || s.stat.blind && u.stat.sneaks;
            return !hidden || Near(s.auras, GUARD).sees;
        }

        /// <summary>While the buildings have their turn no attacker moves, falls or changes sides, so one look at them is enough for all.</summary>
        private void NoteFoes() {
            if (foe.Length < units.Count) {
                foe = new int[units.Count * 2];
                foeX = new int[foe.Length];
                foeY = new int[foe.Length];
            }
            foes = 0;
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.Alive() && u.side == ATTACKER) {
                    foe[foes] = i;
                    foeX[foes] = u.x;
                    foeY[foes] = u.y;
                    foes++;
                }
            }
        }

        private int NearestAttacker(Structure s, int min, int max) {
            if (exact && s.stat.farthest) {
                return FarthestAttacker(s, min, max);
            }
            long best = (long)max * max;
            long least = (long)min * min;
            bool trap = s.stat.kind == "trap";
            bool gun = !trap && s.stat.damage > 0;
            int x = CentreX(s);
            int y = CentreY(s);
            int found = -1;
            for (int i = 0; i < foes; i++) {
                long d = Squared(x, y, foeX[i], foeY[i]);
                if (d > best || d < least || (d == best && found >= 0)) {
                    continue;
                }
                Unit u = units[foe[i]];
                if (CanHit(s.stat.aims, u) && !(trap && u.stat.sneaks) && (!gun || InSight(s, u, d)) && (!exact || u.Alive())) { // whoever sneaks sets off no trap
                    best = d;
                    found = foe[i];
                }
            }
            return found;
        }

        private int FarthestAttacker(Structure s, int min, int max) {
            long best = (long)min * min - 1;
            int found = -1;
            for (int i = 0; i < foes; i++) {
                long d = Squared(CentreX(s), CentreY(s), foeX[i], foeY[i]);
                Unit u = units[foe[i]];
                if (d > best && d <= (long)max * max && u.Alive() && CanHit(s.stat.aims, u) && InSight(s, u, d)) {
                    best = d;
                    found = foe[i];
                }
            }
            return found;
        }

        private static bool CanHit(string aims, Unit u) {
            return aims == "all" || aims == "air" == u.stat.flies;
        }

        // ------------------------------------------------------------------ units

        private void ActUnit(Unit u) {
            if (u.turnedUntil > 0 && tick >= u.turnedUntil) {
                Turn(u, 0);
            }
            if (u.leavesAt > 0 && tick >= u.leavesAt) {
                u.gone = true;
                return;
            }
            u.cooldown = Waited(u.cooldown, PaceOf(u));
            if (!TargetStands(u)) {
                Arrived(u);
                u.way = null;
                u.lost = false;
                ChooseTarget(u);
            }
            if (u.targetKind == NOTHING) {
                return;
            }
            if (Reaches(u)) {
                u.way = null;
                if (u.targetKind == PLACE) { // here it was called to; in the next step it looks around
                    Arrived(u);
                    u.targetKind = NOTHING;
                    return;
                }
                if (!u.stat.stays) {
                    Unload(u);
                }
                if (!u.gone && !(u.stat.wave > 0 && u.stat.damage == 0)) {
                    Strike(u, u.targetKind, u.target);
                }
                return;
            }
            if (u.stat.speed == 0) { // it stays where it was put down, and looks who else comes near
                if (tick % REPLAN_AFTER == 0) {
                    ChooseTarget(u);
                }
                return;
            }
            Walk(u, SpeedOf(u));
        }

        /// <summary>Since version 9: find a target, go there, strike until it is gone, look again. Between two blows nobody does anything else, unless a rally calls.</summary>
        private void Act(Unit u) {
            if (u.turnedUntil > 0 && tick >= u.turnedUntil) {
                Turn(u, 0);
            }
            if (u.leavesAt > 0 && tick >= u.leavesAt) {
                u.gone = true;
                return;
            }
            u.cooldown = Counted(u.cooldown, PaceOf(u));
            if (u.stat.plane && u.side == ATTACKER) {
                Pilot(u);
                return;
            }
            if (u.cooldown > 0 && !u.rallying) {
                return;
            }
            if (u.side == ATTACKER && u.targetKind == STRUCTURE && !u.rallying) {
                LookOut(u);
            }
            if (!Stands(u)) {
                Arrived(u);
                u.targetKind = NOTHING;
                u.way = null;
                u.lost = false;
                if (tick < u.restsUntil) {
                    return;
                }
                Search(u);
                if (u.targetKind == NOTHING) {
                    u.restsUntil = tick + Steps(RESTS_MS);
                    return;
                }
            }
            if (Reaches(u)) {
                u.way = null;
                if (u.targetKind == PLACE) {
                    Arrived(u);
                    u.targetKind = NOTHING;
                    return;
                }
                if (!u.stat.stays) {
                    Unload(u);
                }
                if (!u.gone && !(u.stat.wave > 0 && u.stat.damage == 0)) {
                    Strike(u, u.targetKind, u.target);
                }
                return;
            }
            if (u.stat.speed == 0) {
                if (tick % REPLAN_AFTER == 0) {
                    Search(u);
                }
                return;
            }
            Walk(u, SpeedOf(u));
        }

        /// <summary>Some look for defenders every now and then while they work on a building, and some always.</summary>
        private void LookOut(Unit u) {
            int foe = -1;
            if (u.stat.gunRange > 0) {
                foe = NearestGuard(u, u.stat.gunRange, 0);
            } else if (u.stat.looks) {
                u.looksIn--;
                if (u.looksIn <= 0) {
                    u.looksIn = Steps(LOOKS_MS);
                    foe = NearestGuard(u, 2 * RangeOf(u), 0);
                }
            }
            if (foe >= 0) {
                Aim(u, foe);
            }
        }

        /// <summary>The nearest defender within that distance who does not have enough attackers yet; only with one of these traits, if any are named.</summary>
        private int NearestGuard(Unit u, int within, int traits) {
            long best = (long)within * within + 1;
            int found = -1;
            for (int i = 0; i < units.Count; i++) {
                Unit t = units[i];
                if (t.Alive() && t.side == GUARD && CanHit(u.stat.aims, t) && !Enough(t) && (traits == 0 || (t.stat.traits & traits) != 0) && Squared(u.x, u.y, t.x, t.y) < best) {
                    best = Squared(u.x, u.y, t.x, t.y);
                    found = i;
                }
            }
            return found;
        }

        private void Aim(Unit u, int target) {
            Unit t = units[target];
            u.targetKind = UNIT;
            u.target = target;
            u.markX = t.x;
            u.markY = t.y;
            u.fought = false;
            u.way = null;
            u.lost = false;
            if (!u.stat.heals) {
                t.hunted += BlowOf(u, t);
            }
        }

        private bool Stands(Unit u) {
            if (u.targetKind != UNIT) {
                return u.targetKind == PLACE || u.targetKind == STRUCTURE && structures[u.target].Alive();
            }
            Unit t = units[u.target];
            if (!t.Alive() || (t.side == u.side) != u.stat.heals) {
                return false;
            }
            if (u.side == GUARD && !u.stat.heals) {
                return true; // defenders stay behind whom they have seen
            }
            if (u.stat.heals && t.hp >= t.stat.hp && tick % REPLAN_AFTER == 0 || Squared(t.x, t.y, u.markX, u.markY) >= (long)MOVED * MOVED) {
                return false;
            }
            long leash = (long)(RangeOf(u) + UNIT_REACH) * LEASH / 100;
            return !u.fought || Squared(u.x, u.y, t.x, t.y) <= leash * leash;
        }

        private void Search(Unit u) {
            u.answered = false;
            if (u.stat.heals) {
                Patient(u);
            } else if (u.side == GUARD) {
                if (NearestUnit(u, ATTACKER, long.MaxValue)) {
                    Aim(u, u.target);
                }
            } else if (u.stat.rams && !u.rammed && BehindWalls(u)) {
                u.way = null; // straight to the wall in front of it
            } else if (u.stat.seeks == 0 || !NearestStructure(u, "", u.stat.seeks)) {
                int foe = u.stat.quarry == 0 ? -1 : NearestGuard(u, u.stat.quarryReach, u.stat.quarry);
                if (foe < 0) {
                    foe = NearestStructure(u, "", 0) && u.stat.prefer == "building" ? -1 : Closer(u);
                }
                if (foe >= 0) {
                    Aim(u, foe);
                }
            }
        }

        /// <summary>The nearest defender, if he is nearer than the building it has found; for some the way to him counts half. -1 otherwise.</summary>
        private int Closer(Unit u) {
            if (tick < u.shuns) {
                return -1;
            }
            int foe = NearestGuard(u, FAR, 0);
            if (foe < 0 || u.targetKind == NOTHING) {
                return foe;
            }
            long away = Squared(u.x, u.y, units[foe].x, units[foe].y) / (u.stat.prefer == "guards" ? 4 : 1);
            return away < ToStructure(u.x, u.y, structures[u.target]) ? foe : -1;
        }

        /// <summary>One of the nearest buildings that has a wall in front of it.</summary>
        private bool BehindWalls(Unit u) {
            long last = -1;
            int before = -1;
            for (int n = 0; n < RAM_LOOKS; n++) {
                long best = long.MaxValue;
                int found = -1;
                for (int i = 0; i < structures.Count; i++) {
                    Structure s = structures[i];
                    if (!s.Alive() || !s.Counts()) {
                        continue;
                    }
                    long d = ToStructure(u.x, u.y, s);
                    if ((d > last || d == last && i > before) && d < best) {
                        best = d;
                        found = i;
                    }
                }
                if (found < 0) {
                    return false;
                }
                last = best;
                before = found;
                int[] way = grid.Path(grid.CellAt(u.x, u.y), CellOf(u, structures[found]), found, Grid.BREAKS, false, Stride(u, false));
                for (int i = 0; way != null && i < way.Length; i++) {
                    if (grid.WallOn(way[i]) >= 0) {
                        u.targetKind = STRUCTURE;
                        u.target = found;
                        return true;
                    }
                }
            }
            return false;
        }

        /// <summary>Who needs help most: what he lacks counts, and less so the farther away he is. If nobody does, it stays with whoever is nearest.</summary>
        private void Patient(Unit u) {
            long best = 0;
            long nearest = long.MaxValue;
            int found = -1;
            int beside = -1;
            for (int i = 0; i < units.Count; i++) {
                Unit t = units[i];
                if (t == u || !t.Alive() || t.side != u.side || t.stat.plane || (tick < u.shuns && i == u.target)) {
                    continue;
                }
                long d = Squared(u.x, u.y, t.x, t.y);
                long score = (long)WHOLE * WHOLE * (t.stat.hp - t.hp) / t.stat.hp * 5000 / (5000 + d / WHOLE);
                if (score > best) {
                    best = score;
                    found = i;
                }
                if (d < nearest && !t.stat.heals) {
                    nearest = d;
                    beside = i;
                }
            }
            found = found < 0 ? beside : found;
            if (found >= 0) {
                Aim(u, found);
            }
        }

        /// <summary>Somebody has struck this one: it turns on him if it can see him, and whoever stands close to it helps. Archers are the first.</summary>
        private void Provoke(Unit u, Unit by) {
            if (u.side != ATTACKER || !by.Alive() || by.side == u.side) {
                return;
            }
            bool busy = u.targetKind == UNIT && !u.stat.heals && units[u.target].Alive() && units[u.target].targetKind == UNIT && units[u.target].target == u.id;
            if (!busy && !(u.targetKind == UNIT && u.target == by.id) && Answers(u, by) && Sees(by.x, by.y, u.x, u.y, -1, false)) {
                Aim(u, by.id);
            }
            for (int round = 0; round < 2; round++) {
                for (int i = 0; i < units.Count; i++) {
                    Unit t = units[i];
                    if (Enough(by)) {
                        return;
                    }
                    if (t != u && t.Alive() && t.side == ATTACKER && !t.answered && t.targetKind != UNIT && t.stat.looks == (round == 0) && Squared(u.x, u.y, t.x, t.y) <= (long)HELPS * HELPS && Answers(t, by)) {
                        Aim(t, by.id);
                        t.answered = true;
                    }
                }
            }
        }

        private bool Answers(Unit u, Unit by) {
            return !u.stat.stolid && !u.stat.heals && !u.stat.plane && u.stat.damage > 0 && !u.rallying && CanHit(u.stat.aims, by);
        }

        /// <summary>Nothing stands between two points but the building that is meant. The own people see through gates.</summary>
        private bool Sees(int fromX, int fromY, int toX, int toY, int goal, bool own) {
            int here = grid.CellAt(fromX, fromY);
            int parts = Root(Squared(fromX, fromY, toX, toY)) / 250 + 1;
            for (int i = 1; i <= parts; i++) {
                int cell = grid.CellAt(fromX + (int)((long)(toX - fromX) * i / parts), fromY + (int)((long)(toY - fromY) * i / parts));
                int building = grid.BuildingOn(cell);
                int wall = grid.WallOn(cell);
                if (cell != here && (building >= 0 && building != goal || wall >= 0 && wall != goal && !(own && grid.GateOn(cell)))) {
                    return false;
                }
            }
            return true;
        }

        // ------------------------------------------------------------------ planes, since version 9

        /// <summary>A plane flies to the building that is nearest to the point it was sent to, does what it carries, and flies on until it has left the map.</summary>
        private void Pilot(Unit u) {
            int speed = SpeedOf(u);
            if (u.leaving) {
                if (u.bombs > 0 && u.cooldown == 0) {
                    u.bombs--;
                    Strike(u, STRUCTURE, u.target);
                }
                MoveTowards(u, u.headX, u.headY, speed);
                if (Outside(u.x, u.y)) {
                    Land(u);
                }
                return;
            }
            bool gone = u.targetKind == NOTHING || !structures[u.target].Alive();
            if (gone && (u.targetKind == NOTHING || u.stat.strafe > 0) && !NearestTo(u, u.goalX, u.goalY)) {
                Depart(u);
                return;
            }
            if (u.past) {
                MoveTowards(u, u.headX, u.headY, speed);
                u.past = u.x != u.headX || u.y != u.headY;
                return;
            }
            Structure s = structures[u.target];
            long reach = u.stat.bombs > 0 ? BOMBS_FROM : RangeOf(u);
            bool there = u.stat.bombs > 0 ? Squared(u.x, u.y, CentreX(s), CentreY(s)) <= reach * reach : ToStructure(u.x, u.y, s) <= reach * reach;
            if (!there || (u.cooldown > 0 && u.stat.lets < 0)) {
                MoveTowards(u, CentreX(s), CentreY(s), speed);
                return;
            }
            if (u.stat.lets >= 0) {
                Drop(u);
                Depart(u);
                return;
            }
            if (u.stat.bombs > 0) { // the first of them falls in the next step
                Depart(u);
                return;
            }
            Strike(u, STRUCTURE, u.target);
            u.runs++;
            if (u.runs >= u.stat.runs) {
                Depart(u);
                return;
            }
            Head(u, CentreX(s), CentreY(s), u.stat.strafe);
            u.past = true;
        }

        /// <summary>From where it is through that point, and so far beyond.</summary>
        private static void Head(Unit u, int x, int y, int beyond) {
            int dx = x - u.x;
            int dy = y - u.y;
            int far = Root((long)dx * dx + (long)dy * dy);
            u.headX = far == 0 ? x : x + (int)((long)dx * beyond / far);
            u.headY = far == 0 ? y - beyond : y + (int)((long)dy * beyond / far);
        }

        private void Depart(Unit u) {
            bool known = u.targetKind == STRUCTURE;
            Head(u, known ? CentreX(structures[u.target]) : u.goalX, known ? CentreY(structures[u.target]) : u.goalY, 2 * record.gridSize * Grid.TILE);
            u.leaving = true;
            if (u.readyAt == 0 && u.stat.lets < 0 && u.stat.waveEvery > 0) { // some need longer until they can fly again
                u.readyAt = tick + (u.stat.waveEvery + 99) / 100;
            }
        }

        private bool NearestTo(Unit u, int x, int y) {
            long best = long.MaxValue;
            u.targetKind = NOTHING;
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                if (s.Alive() && s.Counts() && ToStructure(x, y, s) < best) {
                    best = ToStructure(x, y, s);
                    u.targetKind = STRUCTURE;
                    u.target = i;
                }
            }
            return u.targetKind == STRUCTURE;
        }

        /// <summary>Paratroopers get out. How many of them there can be depends on how many planes there still are.</summary>
        private void Drop(Unit u) {
            BattleRecord.UnitStat who = record.unitStats[u.stat.lets];
            int room = 0;
            for (int i = 0; i < units.Count; i++) {
                Unit t = units[i];
                room += t.Alive() && t.stat == u.stat ? u.stat.waveMost : t.Alive() && t.side == ATTACKER && t.stat == who ? -1 : 0;
            }
            for (int i = 0; i < berths.Count; i++) {
                room += berths[i].slot == u.slot ? u.stat.waveMost : 0;
            }
            int x = u.x;
            int y = u.y;
            int door = Door(structures[u.target], x, y);
            if (door >= 0) { // nobody lands on a roof
                x = grid.CentreX(door);
                y = grid.CentreY(door);
            }
            CastNext(record.landingCast, x, y);
            for (int i = Math.Min(room, u.stat.wave) - 1; i >= 0; i--) {
                Spawn(who, u.side, -1, Inside(x + (i % 3 - 1) * 250), Inside(y + (i / 3 % 3 - 1) * 250));
            }
            landed = true;
            u.readyAt = tick + (u.stat.waveEvery + 99) / 100;
        }

        /// <summary>It has left the map, and can be sent again with what it has left.</summary>
        private void Land(Unit u) {
            u.gone = true;
            if (u.slot < 0) {
                return;
            }
            Berth b = new Berth();
            b.slot = u.slot;
            b.hp = u.hp;
            b.ready = Math.Max(tick + Steps(LANDS_MS), u.readyAt);
            berths.Add(b);
        }

        /// <summary>Where a rally has called it to, or nothing is left to do there.</summary>
        private void Arrived(Unit u) {
            u.ralliedUntil = u.rallying && record.rallyStays > 0 ? tick + record.rallyStays : u.ralliedUntil;
            u.rallying = false;
        }

        private bool Rallied(Unit u) {
            return u.rallying || tick < u.ralliedUntil;
        }

        private bool Runs(Unit u) {
            return record.rallyFor == 0 ? Rallied(u) : tick < u.runsUntil;
        }

        /// <summary>It runs to a rally, and hears it better than others.</summary>
        private bool Ultra(Unit u) {
            return u.stat.ultra && record.ultraFor > 0 && tick < u.runsUntil;
        }

        private int HasteOf(Unit u) {
            return tick < u.boostUntil ? u.boost : 0;
        }

        /// <summary>How often it strikes, in percent.</summary>
        private int PaceOf(Unit u) {
            int driven = Rallied(u) || tick < u.boostUntil || tick < u.rushUntil ? u.extra.ralliedRate : 0;
            driven += (Ultra(u) ? record.ultraRate : 0) + (tick < u.rushUntil ? u.rushRate : 0) + (tick < u.lastUntil ? u.extra.lastRate : 0) + (!exact || tick < u.alarmUntil ? u.alarmRate : 0);
            int pace = Math.Max(LEAST_SPEED, 100 + HasteOf(u) + Near(u.auras, ATTACKER).rate + Near(u.auras, GUARD).rate + driven);
            return u.turnedPace == 0 ? pace : pace * 100 / u.turnedPace;
        }

        private int SpeedOf(Unit u) {
            BattleRecord.DirectiveStat a = Near(u.auras, ATTACKER);
            BattleRecord.DirectiveStat b = Near(u.auras, GUARD);
            int percent = 100 + HasteOf(u) + (Runs(u) ? Ultra(u) ? record.ultraSpeed : record.rallySpeed : 0) + (tick < u.rushUntil ? u.rush : 0) + (tick < u.born + u.extra.dashFor ? u.extra.dash : 0)
                    + (tick < u.dashUntil ? u.extra.starDash : 0) + (!exact || tick < u.alarmUntil ? u.alarmSpeed : 0);
            if (u.stat.steady || a.steady || b.steady) {
                percent += Math.Max(0, a.speed) + Math.Max(0, b.speed);
            } else {
                percent += a.speed + b.speed - Mired(u) - (tick < u.slowedUntil ? u.slowed : 0);
            }
            return u.stat.speed * Math.Max(LEAST_SPEED, percent) / 100;
        }

        /// <summary>By how many percent the ground holds it back.</summary>
        private int Mired(Unit u) {
            int worst = 0;
            for (int i = 0; i < patches.Count; i++) {
                Patch p = patches[i];
                if (u.side == ATTACKER && !u.stat.flies && p.percent > worst && Squared(p.x, p.y, u.x, u.y) <= (long)p.radius * p.radius) {
                    worst = p.percent;
                }
            }
            for (int i = 0; i < holders.Count; i++) {
                Structure s = holders[i];
                if (u.side == ATTACKER && !u.stat.flies && s.stat.holds > worst && s.Alive() && tick >= s.lockedUntil && Squared(CentreX(s), CentreY(s), u.x, u.y) <= (long)s.stat.holdReach * s.stat.holdReach) {
                    worst = s.stat.holds;
                }
            }
            return worst;
        }

        private int RangeOf(Unit u) {
            int own = u.stat.gunRange > 0 && u.targetKind == UNIT ? u.stat.gunRange : u.stat.range;
            int range = own * Math.Max(LEAST_SPEED, 100 + Near(u.auras, ATTACKER).reach + Near(u.auras, GUARD).reach + (Rallied(u) ? u.extra.ralliedReach : 0)) / 100;
            range = Math.Max(UNIT_REACH, range + Near(u.auras, ATTACKER).tiles + Near(u.auras, GUARD).tiles + (Rallied(u) || Runs(u) ? u.extra.ralliedTiles : 0));
            int cap = Near(u.auras, GUARD).cap;
            return cap > 0 ? Math.Min(range, cap) : range;
        }

        /// <summary>Whoever it carries gets out: where it has come to, or where it breaks down. A plane drops them and flies home.</summary>
        private void Unload(Unit u) {
            if (u.unloaded || u.stat.cargo < 0) {
                return;
            }
            u.unloaded = true;
            int x = u.x;
            int y = u.y;
            int at = u.stat.leaves ? (u.targetKind == STRUCTURE ? u.target : -1) : u.stat.flies ? grid.BuildingOn(grid.CellAt(x, y)) : -1;
            int door = at < 0 ? -1 : Door(structures[at], x, y);
            if (door >= 0) { // nobody lands on a roof
                x = grid.CentreX(door);
                y = grid.CentreY(door);
            }
            u.gone = u.stat.leaves;
            if (u.side == ATTACKER && u.stat.leaves) {
                CastNext(record.landingCast, x, y);
            }
            for (int i = 0; i < u.stat.cargoCount + u.extra.escortCount; i++) {
                int who = i < u.stat.cargoCount ? u.stat.cargo : u.extra.escort;
                Spawn(record.unitStats[who], u.side, -1, Inside(x + (i % 3 - 1) * 250), Inside(y + (i / 3 % 3 - 1) * 250));
            }
        }

        private bool TargetStands(Unit u) {
            if (u.targetKind == STRUCTURE) {
                return structures[u.target].Alive();
            }
            if (u.targetKind == UNIT) {
                Unit t = units[u.target];
                // a supplywagon looks around again as soon as its charge is whole
                return t.Alive() && (t.side == u.side) == u.stat.heals && !(u.stat.heals && (t.hp >= t.stat.hp || tick % REPLAN_AFTER == 0));
            }
            return u.targetKind == PLACE;
        }

        private void ChooseTarget(Unit u) {
            u.targetKind = NOTHING;
            if (u.stat.heals) {
                ChooseWounded(u);
                return;
            }
            if (u.side == GUARD) {
                NearestUnit(u, ATTACKER, long.MaxValue);
                return;
            }
            if (u.stat.seeks != 0 && NearestStructure(u, "", u.stat.seeks)) {
                return;
            }
            if (u.stat.prefer == "any" && tick >= u.shuns && NearestUnit(u, GUARD, (long)GUARD_NOTICE * GUARD_NOTICE)) {
                return;
            }
            if (u.stat.prefer != "any" && NearestStructure(u, u.stat.prefer, 0)) {
                return;
            }
            NearestStructure(u, "", 0);
        }

        private void ChooseWounded(Unit u) {
            long bestShare = 1000;
            long bestDistance = long.MaxValue;
            for (int i = 0; i < units.Count; i++) {
                Unit t = units[i];
                if (!t.Alive() || t.side != u.side || t.stat.heals) {
                    continue;
                }
                long share = 1000L * t.hp / t.stat.hp;
                long d = Squared(u.x, u.y, t.x, t.y);
                if (share < bestShare || (share == bestShare && d < bestDistance)) {
                    bestShare = share;
                    bestDistance = d;
                    u.targetKind = UNIT;
                    u.target = i;
                }
            }
        }

        private bool NearestUnit(Unit u, int side, long within) {
            long best = within;
            bool found = false;
            for (int i = 0; i < units.Count; i++) {
                Unit t = units[i];
                if (!t.Alive() || t.side != side || !CanHit(u.stat.aims, t) || (Flown(t.stat) && !u.stat.flies)) { // nobody on the ground can take aim at a plane
                    continue;
                }
                long d = Squared(u.x, u.y, t.x, t.y);
                if (d < best) {
                    best = d;
                    found = true;
                    u.targetKind = UNIT;
                    u.target = i;
                }
            }
            return found;
        }

        /// <summary>Of that kind and with one of these traits, if anything is said about them.</summary>
        private bool NearestStructure(Unit u, string kind, int traits) {
            long best = long.MaxValue;
            bool found = false;
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                if (!s.Alive() || !s.Counts() || (kind != "" && s.stat.kind != kind) || (traits != 0 && (s.stat.traits & traits) == 0)) {
                    continue;
                }
                long d = ToStructure(u.x, u.y, s);
                if (d < best) {
                    best = d;
                    found = true;
                    u.targetKind = STRUCTURE;
                    u.target = i;
                }
            }
            return found;
        }

        private bool Reaches(Unit u) {
            long reach = RangeOf(u);
            if (u.targetKind == STRUCTURE) {
                Structure s = structures[u.target];
                return ToStructure(u.x, u.y, s) <= reach * reach && (!exact || !u.stat.sighted || Sees(u.x, u.y, NearestX(u.x, u.y, s), NearestY(u.x, u.y, s), u.target, u.side == GUARD));
            }
            if (u.targetKind == PLACE) {
                reach = u.stat.heals ? Math.Max(NEAR, reach) : NEAR;
                return Squared(u.x, u.y, u.goalX, u.goalY) <= reach * reach;
            }
            Unit t = units[u.target];
            int hide = u.side == GUARD ? Near(t.auras, ATTACKER).hide : 0;
            reach = (hide > 0 ? Math.Min(reach, hide) : reach) + UNIT_REACH;
            return Squared(u.x, u.y, t.x, t.y) <= reach * reach && (!exact || !u.stat.sighted || Sees(u.x, u.y, t.x, t.y, -1, u.side == GUARD));
        }

        private void Strike(Unit u, int kind, int target) {
            if (u.cooldown > 0 || (u.stat.heals && kind == STRUCTURE)) { // a supplywagon waits until others have opened the wall
                return;
            }
            if (u.stat.heals && units[target].hp >= units[target].stat.hp) {
                return;
            }
            bool falls = exact && u.stat.bombs > 0; // straight down
            int toX = falls ? u.x : kind == STRUCTURE ? NearestX(u.x, u.y, structures[target]) : units[target].x;
            int toY = falls ? u.y : kind == STRUCTURE ? NearestY(u.x, u.y, structures[target]) : units[target].y;
            bool far = Far(u.x, u.y, toX, toY);
            int more = Math.Min(MOST_FURY, (tick - u.born) / record.furyTicks * u.extra.fury) / 10 + (far ? u.extra.farDamage : 0) + (Rallied(u) ? u.extra.ralliedDamage : 0)
                    + (kind == UNIT && !units[target].stat.flies ? u.extra.hunts : 0)
                    + (Ultra(u) ? record.ultraDamage : 0) + (tick < u.lastUntil ? u.extra.lastDamage : 0) + u.starred + (u.grudge + u.prize + Pack(u)) / 10 + Standard(u.side, u.x, u.y, true);
            bool gun = exact && u.stat.gunRange > 0 && kind == UNIT;
            int period = gun ? u.stat.gunPeriod : u.stat.period;
            u.cooldown += Math.Max(far ? period * 100 / (100 + u.extra.farRate) : period, Near(u.auras, GUARD).least * PaceOf(u) / 100);
            Hit h = new Hit();
            h.due = tick + (gun ? 1 : u.stat.flight);
            h.side = u.side;
            h.source = u.id;
            h.targetKind = kind;
            h.target = target;
            h.damage = u.stat.heals ? -(int)((long)u.stat.damage * (100 + more) / 100) : u.stat.damage;
            h.power = Near(u.auras, ATTACKER).damage + Near(u.auras, GUARD).damage + more + (tick < u.rushUntil ? u.rushDamage : 0) + (u.turnedDamage == 0 ? 0 : u.turnedDamage - 100);
            h.extra = u.extra;
            h.x = toX;
            h.y = toY;
            h.marks = u.stat.marks;
            h.bonusKind = u.stat.bonusKind;
            h.bonusPercent = u.stat.bonusPercent;
            h.against = u.stat.against;
            if (u.stat.splash > 0) {
                h.splash = u.stat.splash;
                h.targetKind = NOTHING;
            }
            if (exact) {
                h.mainKind = kind;
                h.main = target;
                h.aims = u.stat.heals ? "all" : u.stat.aims;
                h.halves = true;
                h.fades = u.stat.lobs;
                h.power -= Dulled(u);
                u.fought = true;
                u.rammed = u.rammed || kind == STRUCTURE && structures[target].stat.kind == "wall";
                if (u.stat.heals) { // and then it looks who else needs it
                    u.targetKind = NOTHING;
                }
            }
            hits.Add(h);
            if (watched) {
                events.Add(new BattleEvent(BattleEventKind.STRIKE, u.id, u.x, u.y, toX, toY, u.stat.flight, 0, u.stat.type));
            }
        }

        /// <summary>By how many percent the irons it stands on make its blows weaker.</summary>
        private int Dulled(Unit u) {
            int worst = 0;
            for (int i = 0; i < patches.Count; i++) {
                Patch p = patches[i];
                if (u.side == ATTACKER && !u.stat.flies && p.dulls > worst && Squared(p.x, p.y, u.x, u.y) <= (long)p.radius * p.radius) {
                    worst = p.dulls;
                }
            }
            return worst;
        }

        /// <summary>Tenths of a percent more damage for the others who fight beside it.</summary>
        private int Pack(Unit u) {
            if (u.extra.pack == 0) {
                return 0;
            }
            int more = 0;
            for (int i = 0; i < units.Count && more < u.extra.packMost; i++) {
                Unit t = units[i];
                more += t != u && t.Alive() && t.side == u.side && Squared(u.x, u.y, t.x, t.y) <= (long)u.extra.packReach * u.extra.packReach ? u.extra.pack : 0;
            }
            return Math.Min(more, u.extra.packMost);
        }

        /// <summary>How much it would rather go around a wall than through it, for Grid.path: its speed in thousandths of a tile a second, times the square of what weighs the
        /// distance for it.</summary>
        private int Stride(Unit u, bool slips) {
            if (record.wallMost == 0 || slips) {
                return 0;
            }
            int weighs = u.stat.range > AT_HAND ? record.wallRanged : record.wallMelee;
            return u.stat.rams ? Grid.RAM : Math.Max(Grid.RAM + 1, u.stat.speed * 1000 / record.tickMs * weighs * weighs);
        }

        /// <summary>The first wall on its way is the one it has chosen. Whoever heals breaks none.</summary>
        private void Choose(Unit u) {
            for (int i = 0; i < u.way.Length; i++) {
                int wall = grid.WallOn(u.way[i]);
                if (wall >= 0) {
                    if (u.breaks != wall + 1) {
                        u.breaks = wall + 1;
                        grid.Choose(wall, 1);
                    }
                    return;
                }
            }
        }

        private void Walk(Unit u, int speed) {
            if (u.stat.flies) { // no walls and no ways up there
                if (u.targetKind == STRUCTURE) {
                    Structure s = structures[u.target];
                    MoveTowards(u, NearestX(u.x, u.y, s), NearestY(u.x, u.y, s), speed);
                } else if (u.targetKind == PLACE) {
                    MoveTowards(u, u.goalX, u.goalY, speed);
                } else {
                    MoveTowards(u, units[u.target].x, units[u.target].y, speed);
                }
                return;
            }
            bool slips = u.side == GUARD || u.stat.sneaks && !exact;
            int manner = !exact ? (slips ? Grid.CLIMBS : Grid.BREAKS) : slips ? Grid.GATES : u.stat.sneaks ? Grid.SLIPS : Grid.BREAKS;
            int goalStructure = u.targetKind == UNIT ? -1 : u.target;
            int here = grid.CellAt(u.x, u.y);
            int goal;
            if (u.targetKind == STRUCTURE) {
                goal = CellOf(u, structures[goalStructure]);
            } else if (u.targetKind == PLACE) {
                goal = grid.CellAt(u.goalX, u.goalY);
            } else { // a plane may be above a building: whoever aims at it goes as near as he has to
                goal = grid.CellAt(units[u.target].x, units[u.target].y);
                goalStructure = grid.BuildingOn(goal);
            }
            if (u.lost && u.wayRevision == gridRevision && tick - u.wayTick < (exact ? Steps(RESTS_MS) : LOST_FOR)) {
                return;
            }
            if (exact && u.lost && u.side == GUARD) { // perhaps there is somebody else by now
                u.targetKind = NOTHING;
                u.lost = false;
                return;
            }
            bool stale = u.way == null || (record.simVersion < BattleRecord.KEEPS_WAY && u.wayRevision != gridRevision)
                    || (u.targetKind == UNIT && goal != u.wayGoal && tick - u.wayTick >= REPLAN_AFTER);
            if (stale) {
                // whoever has an old way can go on with it: half of the searches are kept for those who stand without one
                if (pathsThisStep < (u.way == null ? PATHS_PER_STEP : PATHS_PER_STEP / 2)) {
                    pathsThisStep++;
                    int stride = Stride(u, slips);
                    u.way = grid.Path(here, goal, goalStructure, manner, false, stride);
                    if (exact && u.way != null) {
                        Sway(u, 0);
                        if (u.stat.heals && !u.rallying && Walled(u)) { // it breaks no walls: somebody else, then
                            u.targetKind = NOTHING;
                            u.shuns = tick + Steps(RESTS_MS);
                            u.way = null;
                            return;
                        }
                    }
                    if (stride > 0 && u.way != null && !u.stat.heals) {
                        Choose(u);
                    }
                    u.wayAt = 0;
                    u.wayGoal = goal;
                    u.wayRevision = gridRevision;
                    u.wayTick = tick;
                    u.lost = u.way == null;
                    if (u.lost && u.side == ATTACKER && !u.stat.heals) {
                        ClearTheWay(u, here, goal, goalStructure);
                    }
                }
                if (u.way == null) {
                    return; // no turn yet, or no way
                }
            }
            while (speed > 0) {
                if (u.wayAt >= u.way.Length) {
                    if (u.targetKind == UNIT) { // same cell or the target moved on: close in directly
                        Unit t = units[u.target];
                        MoveTowards(u, t.x, t.y, speed);
                    } else if (u.targetKind == PLACE) {
                        MoveTowards(u, u.goalX, u.goalY, speed);
                    }
                    return;
                }
                int cell = u.way[u.wayAt];
                int wall = slips || (manner == Grid.SLIPS && grid.GateOn(cell)) ? -1 : grid.WallOn(cell);
                if (wall >= 0) {
                    long reach = RangeOf(u);
                    if (ToStructure(u.x, u.y, structures[wall]) <= reach * reach) {
                        Strike(u, STRUCTURE, wall);
                        return;
                    }
                    int own = grid.CellAt(u.x, u.y);
                    MoveTowards(u, grid.CentreX(own), grid.CentreY(own), speed);
                    return;
                }
                int x = grid.CentreX(cell) + u.swayX;
                int y = grid.CentreY(cell) + u.swayY;
                speed = MoveTowards(u, x, y, speed);
                if (speed > 0 || (u.x == x && u.y == y)) {
                    u.wayAt++;
                    if (exact) {
                        Sway(u, u.wayAt);
                    }
                }
            }
        }

        /// <summary>By how much the next point of its way is moved. The last one stays where it is, and so does one beside a wall.</summary>
        private void Sway(Unit u, int at) {
            bool inner = at < u.way.Length - 1 && grid.WallOn(u.way[at]) < 0 && grid.WallOn(u.way[at + 1]) < 0;
            u.swayX = inner ? sways.Around(SWAY) : 0;
            u.swayY = inner ? sways.Around(SWAY) : 0;
        }

        private bool Walled(Unit u) {
            for (int i = 0; i < u.way.Length; i++) {
                if (grid.WallOn(u.way[i]) >= 0) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>The cell of a building that is nearest to it.</summary>
        private int CellOf(Unit u, Structure s) {
            int here = grid.CellAt(u.x, u.y);
            int cx = Math.Min(s.stat.x + s.stat.size - 1, Math.Max(s.stat.x, here % grid.size));
            int cy = Math.Min(s.stat.y + s.stat.size - 1, Math.Max(s.stat.y, here / grid.size));
            if (s.stat.court != 0) { // not into its court, but to its stones
                int part = Part(u.x, u.y, s);
                cx = s.stat.x + part % s.stat.size;
                cy = s.stat.y + part / s.stat.size;
            }
            return cy * grid.size + cx;
        }

        /// <summary>There is no way to its target: the building that is in the way comes first. A guard nobody can reach is left alone for a while.</summary>
        private void ClearTheWay(Unit u, int here, int goal, int goalStructure) {
            u.rallying = false;
            if (u.targetKind != STRUCTURE) {
                u.targetKind = NOTHING;
                u.shuns = tick + LOST_FOR;
                return;
            }
            int[] through = grid.Path(here, goal, goalStructure, Grid.BREAKS, true, Stride(u, false));
            for (int i = 0; through != null && i < through.Length; i++) {
                int building = grid.BuildingOn(through[i]);
                if (building >= 0 && building != goalStructure) {
                    u.target = building;
                    u.lost = false;
                    return;
                }
            }
        }

        /// <summary>Moves and returns what is left of the speed once the point is reached.</summary>
        private static int MoveTowards(Unit u, int x, int y, int speed) {
            int dx = x - u.x;
            int dy = y - u.y;
            int distance = Root((long)dx * dx + (long)dy * dy);
            if (distance <= speed) {
                u.x = x;
                u.y = y;
                return speed - distance;
            }
            u.x += dx * speed / distance;
            u.y += dy * speed / distance;
            return 0;
        }

        // ------------------------------------------------------------------ hits

        /// <summary>Hits land in the order in which they were thrown, never in an order the engine chooses.</summary>
        private void Land() {
            int kept = 0;
            for (int i = 0; i < hits.Count; i++) {
                Hit h = hits[i];
                if (h.due > tick) {
                    hits[kept++] = h;
                } else {
                    LandOne(h);
                }
            }
            for (int tail = hits.Count - 1; tail >= kept; tail--) {
                hits.RemoveAt(tail);
            }
        }

        private void LandOne(Hit h) {
            if (exact && h.splash > 0) {
                Burst(h);
                return;
            }
            if (h.follows && structures[h.from].Alive()) { // whoever it aims at by now
                Structure s = structures[h.from];
                if (s.target < 0 || !units[s.target].Alive()) {
                    s.target = NearestAttacker(s, s.stat.minRange, s.stat.range);
                }
                if (s.target < 0) {
                    return;
                }
                h.target = s.target;
            }
            if (h.splash > 0) {
                if (h.targetKind == UNIT) {
                    h.x = units[h.target].x;
                    h.y = units[h.target].y;
                }
                if (watched) {
                    events.Add(new BattleEvent(BattleEventKind.BURST, h.source, h.x, h.y, h.x, h.y, 0, h.splash, ""));
                }
                long reach = (long)h.splash * h.splash;
                if (h.side == ATTACKER) {
                    for (int i = 0; i < structures.Count; i++) {
                        Structure s = structures[i];
                        if (s.Alive() && s.stat.kind != "trap" && ToStructure(h.x, h.y, s) <= reach) {
                            HitStructure(s, h);
                        }
                    }
                }
                int present = units.Count; // whoever gets out of a broken carrier is not hit by the same blow
                for (int i = 0; i < present; i++) {
                    Unit u = units[i];
                    if (u.Alive() && u.side != h.side && CanHit(h.aims, u) && Squared(h.x, h.y, u.x, u.y) <= reach) {
                        HurtUnit(u, h);
                    }
                }
            } else if (h.targetKind == STRUCTURE) {
                Structure s = structures[h.target];
                if (s.Alive()) {
                    HitStructure(s, h);
                    Scatter(h, h.x, h.y);
                }
            } else if (h.targetKind == UNIT && units[h.target].Alive()) {
                Unit u = units[h.target];
                int x = u.x;
                int y = u.y;
                HurtUnit(u, h);
                Scatter(h, x, y);
                if (h.near > 0) {
                    Around(h, x, y);
                }
            }
        }

        /// <summary>Since version 9: a blow that bursts, or help that reaches more than one.</summary>
        private void Burst(Hit h) {
            if (h.targetKind == UNIT) {
                h.x = units[h.target].x;
                h.y = units[h.target].y;
            }
            bool helps = h.damage < 0;
            if (watched && !helps) {
                events.Add(new BattleEvent(BattleEventKind.BURST, h.source, h.x, h.y, h.x, h.y, 0, h.splash, ""));
            }
            long reach = (long)h.splash * h.splash;
            for (int i = 0; h.side == ATTACKER && !helps && i < structures.Count; i++) {
                Structure s = structures[i];
                long d = ToStructure(h.x, h.y, s);
                if (s.Alive() && s.stat.kind != "trap" && d <= reach && Shared(h, d, STRUCTURE, i)) {
                    HitStructure(s, h);
                }
            }
            int present = units.Count; // whoever gets out of a broken carrier is not hit by the same blow
            for (int i = 0; i < present; i++) {
                Unit u = units[i];
                long d = Squared(h.x, h.y, u.x, u.y);
                bool meant = helps ? u.side == h.side && u.hp < u.stat.hp && i != h.source : u.side != h.side && CanHit(h.aims, u);
                if (u.Alive() && meant && d <= reach && Ahead(h, u) && Shared(h, d, UNIT, i)) {
                    HurtUnit(u, h);
                }
            }
        }

        /// <summary>What gets to somebody so far away; false if it is nothing.</summary>
        private static bool Shared(Hit h, long squared, int kind, int index) {
            h.share = h.fades ? WHOLE - (int)((long)WHOLE * Root(squared) / h.splash) : WHOLE;
            if (h.halves && (h.mainKind != kind || h.main != index)) {
                h.share /= 2;
            }
            return h.share > 0;
        }

        /// <summary>Within the quarter of the circle, if it only goes one way.</summary>
        private static bool Ahead(Hit h, Unit u) {
            if (h.coneX == 0 && h.coneY == 0) {
                return true;
            }
            long dx = u.x - h.x;
            long dy = u.y - h.y;
            long along = dx * h.coneX + dy * h.coneY;
            long aside = dx * h.coneY - dy * h.coneX;
            return along >= 0 && Math.Abs(aside) <= along;
        }

        /// <summary>What is left of a blow, rounded only once and at the very end: up for somebody, down for a building.</summary>
        private static int Worth(Hit h, int traits, int percent, int least, bool up) {
            long top = (long)h.damage * Math.Max(least, 100 + percent);
            long parts = 100;
            for (int i = 0; i + 1 < h.against.Length; i += 2) {
                if ((traits >> h.against[i] & 1) != 0) {
                    top *= h.against[i + 1];
                    parts *= 100;
                }
            }
            if (h.share != WHOLE) {
                top *= h.share;
                parts *= WHOLE;
            }
            return (int)Math.Min(MOST_BLOW, (up ? top + parts - 1 : top) / parts);
        }

        /// <summary>A shot of a building whose shots also burst: the one it was meant for has had all of it, all others get less the farther away they stand.</summary>
        private void Around(Hit h, int x, int y) {
            Hit part = new Hit();
            part.side = h.side;
            part.from = h.from;
            part.damage = h.damage;
            part.power = h.power;
            part.splash = h.near;
            part.fades = true;
            string aims = structures[h.from].stat.aims;
            int present = units.Count; // whoever gets out of a broken carrier is not hit by the same blow
            for (int i = 0; i < present; i++) {
                Unit u = units[i];
                long d = Squared(x, y, u.x, u.y);
                if (i != h.target && u.Alive() && u.side != h.side && CanHit(aims, u) && d <= (long)h.near * h.near && Shared(part, d, UNIT, i)) {
                    HurtUnit(u, part);
                }
            }
        }

        /// <summary>Part of the blow also hits whoever is close to the one it was meant for.</summary>
        private void Scatter(Hit h, int x, int y) {
            if (h.extra.burst == 0) {
                return;
            }
            Hit part = new Hit();
            part.side = h.side;
            part.source = h.source;
            part.damage = (int)((long)h.damage * h.extra.burst / 100);
            part.power = h.power;
            part.pricked = true;
            part.bonusKind = h.bonusKind;
            part.bonusPercent = h.bonusPercent;
            part.against = h.against;
            part.extra = h.extra;
            part.share = h.share;
            long reach = (long)h.extra.burstReach * h.extra.burstReach;
            for (int i = 0; h.side == ATTACKER && i < structures.Count; i++) {
                Structure s = structures[i];
                if (s.Alive() && s.stat.kind != "trap" && !(h.targetKind == STRUCTURE && h.target == i) && ToStructure(x, y, s) <= reach) {
                    HitStructure(s, part);
                }
            }
            string aims = units[h.source].stat.aims;
            int present = units.Count;
            for (int i = 0; i < present; i++) {
                Unit u = units[i];
                if (u.Alive() && u.side != h.side && !(h.targetKind == UNIT && h.target == i) && CanHit(aims, u) && Squared(x, y, u.x, u.y) <= reach) {
                    HurtUnit(u, part);
                }
            }
        }

        /// <summary>What is left of a blow: whatever strengthens it and whatever covers against it is one sum.</summary>
        private static int Dealt(int damage, int percent, int least) {
            return (int)((long)damage * Math.Max(least, 100 + percent) / 100);
        }

        /// <summary>What a blow counts against somebody with these traits: every pair that fits multiplies it.</summary>
        private static int Against(Hit h, int traits) {
            long damage = h.damage;
            for (int i = 0; i + 1 < h.against.Length; i += 2) {
                if ((traits >> h.against[i] & 1) != 0) {
                    damage = damage * h.against[i + 1] / 100;
                }
            }
            return (int)Math.Max(-MOST_BLOW, Math.Min(MOST_BLOW, damage));
        }

        private void HitStructure(Structure s, Hit h) {
            int damage = s.stat.kind == h.bonusKind ? (int)((long)h.damage * h.bonusPercent / 100) : Against(h, s.stat.traits);
            int cover = h.source < 0 ? 0 : units[h.source].stat.flies ? s.stat.coverPlanes : s.stat.coverGround;
            int power = h.power + (s.stat.kind == "defence" ? h.extra.breach : 0) - cover - (s.stat.kind == "defence" ? Standard(GUARD, CentreX(s), CentreY(s), false) : 0);
            if (exact) {
                Lose(s, Worth(h, s.stat.traits, power + (tick < s.markedUntil ? s.marked : 0) - s.stat.cover, LEAST_BLOW, false));
            } else {
                HurtStructure(s, damage, power);
            }
            if (s.hp == 0 && h.source >= 0 && s.stat.kind == "defence") {
                Reward(units[h.source], h.extra.prizeGuns);
            }
            if (h.marks > 0) {
                s.marked = h.marks;
                s.markedUntil = tick + record.markTicks;
            }
            if (s.stat.kind == "wall" && h.source >= 0 && !h.pricked) {
                h.pricked = true;
                Unit u = units[h.source];
                int thorns = Near(u.auras, GUARD).thorns;
                if (thorns > 0 && u.Alive() && !u.stat.flies) {
                    Hit back = new Hit();
                    back.side = GUARD;
                    back.source = -1;
                    back.damage = (int)((long)Dealt(damage, h.power, LEAST_BLOW) * thorns / 100);
                    HurtUnit(u, back);
                }
            }
        }

        /// <summary>It has brought somebody or something down.</summary>
        private static void Reward(Unit u, int prize) {
            u.prize = Math.Min(u.extra.prizeMost, u.prize + prize);
        }

        private void HurtStructure(Structure s, int damage, int power) {
            Lose(s, Dealt(damage, power + (tick < s.markedUntil ? s.marked : 0) - s.stat.cover, LEAST_BLOW));
        }

        private void Lose(Structure s, int damage) {
            int lost = Math.Min(damage, s.hp);
            for (int k = 0; exact && k < 3; k++) { // every blow takes its part out of it at once, rounded up
                s.taken[k] = Math.Min(s.stat.loot[k], s.taken[k] + (s.stat.loot[k] * lost + s.stat.hp - 1) / s.stat.hp);
            }
            s.hp = Math.Max(0, s.hp - damage);
            if (watched) {
                events.Add(new BattleEvent(s.hp == 0 ? BattleEventKind.STRUCTURE_DOWN : BattleEventKind.STRUCTURE_HIT, s.index, CentreX(s), CentreY(s), 0, 0, 0, damage, s.stat.type));
            }
            if (s.hp > 0 || s.stat.kind == "trap") {
                return;
            }
            grid.Clear(s.stat.x, s.stat.y, s.stat.size, s.index);
            gridRevision++;
            if (exact) {
                AfterFall(s);
            }
            if (s.stat.tower) {
                CastNext(record.towerCast, CentreX(s), CentreY(s));
            }
            if (record.wallAlert > 0 && !wallFell && s.stat.kind == "wall") {
                wallFell = true;
                CallOut(CentreX(s), CentreY(s), record.wallAlert, 0, 0, 0);
            }
            for (int i = 0; i < s.stat.avengers.Count; i++) {
                BattleRecord.GuardGroup g = s.stat.avengers[i];
                for (int k = 0; k < g.count; k++) {
                    Spawn(record.unitStats[g.stat], GUARD, -1, Inside(CentreX(s) + (k % 5 - 2) * 400), Inside(CentreY(s) + (k / 5 % 3 - 1) * 400));
                }
            }
            if (s.Counts() && tick < record.quickTicks) {
                quickFall = true;
            }
            if (s.stat.slow > 0 && s.stat.slowFor == 0) { // its rubble lies in the way until the end
                Mire(CentreX(s), CentreY(s), s.stat.size * Grid.TILE / 2 + 700, s.stat.slow, int.MaxValue);
            }
        }

        /// <summary>Whoever worked on a wall looks for something new, and generals who are still in a Castle come out.</summary>
        private void AfterFall(Structure s) {
            for (int i = 0; s.stat.kind == "wall" && i < units.Count; i++) {
                Unit u = units[i];
                if (u.breaks == s.index + 1) {
                    u.breaks = 0;
                    u.way = null;
                    u.targetKind = u.rallying ? u.targetKind : NOTHING;
                }
            }
            for (int i = s.stat.endless; i < s.stat.guards.Count; i++) {
                BattleRecord.GuardGroup g = s.stat.guards[i];
                while (g.role == "general" && s.sent[i] < g.count) {
                    ComeOut(s, g.stat, false);
                    s.sent[i]++;
                }
            }
        }

        /// <summary>By how many percent this blow hurts it less.</summary>
        private int Covered(Unit u, Hit h) {
            BattleRecord.ExtraStat e = u.extra;
            int cover = (h.source >= 0 ? u.stat.coverUnits : u.stat.coverGuns) + e.cover + (u.moves ? e.coverMoving : e.coverStill) + (tick < u.born + e.safe ? PROTECTED : 0) + (tick < u.shelterUntil ? u.shelter : 0)
                    + (Ultra(u) ? record.ultraCover : 0) + Standard(u.side, u.x, u.y, false);
            if (h.source >= 0) {
                return cover + (units[h.source].stat.flies ? e.coverPlanes : e.coverGround);
            }
            if (h.from < 0) {
                return cover;
            }
            BattleRecord.StructureStat by = structures[h.from].stat;
            bool tower = by.type == "tower" || by.type == "ballistatower" || by.type == "snipertower";
            return cover + (by.kind == "trap" ? e.coverTraps : 0) + (by.type == "sambattery" ? e.coverSam : 0) + (by.type == "airdefense" ? e.coverAir : 0)
                    + (tower ? e.coverTowers : 0);
        }

        private void HurtUnit(Unit u, Hit h) {
            int blow = Against(h, u.stat.traits);
            if (blow > 0 && u.extra.wardEvery > 0 && Math.Max(tick, u.wardFull) + u.extra.wardEvery <= tick + u.extra.wardEvery * u.extra.wardMost) {
                u.wardFull = Math.Max(tick, u.wardFull) + u.extra.wardEvery; // this one does nothing
                return;
            }
            int damage;
            if (exact && h.damage > 0) {
                damage = Worth(h, u.stat.traits, h.power - Covered(u, h), Ultra(u) ? LEAST_ULTRA : LEAST_BLOW, true);
            } else {
                damage = blow > 0 ? Dealt(blow, h.power - Covered(u, h), Ultra(u) ? LEAST_ULTRA : LEAST_BLOW) : -Mended(u, -(exact ? (int)((long)blow * h.share / WHOLE) : blow));
            }
            u.hp = Math.Min(u.stat.hp, Math.Max(0, u.hp - damage));
            if (u.extra.breath > 0 && !u.breathed && u.hp > 0 && u.hp * 2 < u.stat.hp) {
                u.breathed = true;
                u.hp = Math.Min(u.stat.hp, u.hp + (int)((long)u.stat.hp * u.extra.breath / 100));
            }
            if (u.extra.lastFor > 0 && !u.faltered && u.hp > 0 && u.hp * 2 < u.stat.hp) {
                u.faltered = true;
                u.lastUntil = tick + u.extra.lastFor;
                if (u.extra.lastMends > 0) {
                    MendSlowly(u, 0, u.extra.lastMends, u.extra.lastFor);
                }
            }
            if (u.extra.grudge > 0 && damage > 0) {
                u.grudge = Math.Min(u.extra.grudgeMost, u.grudge + u.extra.grudge);
            }
            if (h.extra.slows > 0 && damage > 0) {
                u.slowed = h.extra.slows;
                u.slowedUntil = tick + h.extra.slowsFor;
            }
            if (watched) {
                events.Add(new BattleEvent(!u.Alive() ? BattleEventKind.UNIT_DOWN : damage < 0 ? BattleEventKind.UNIT_MENDED : BattleEventKind.UNIT_HIT, u.id, u.x, u.y, 0, 0, 0, damage, u.stat.type));
            }
            if (!u.Alive()) {
                if (u.side == ATTACKER && u.stat.type == DECOY) {
                    CastNext(record.decoyCast, u.x, u.y);
                }
                if (h.source >= 0 && h.side != u.side) {
                    Reward(units[h.source], h.extra.prize);
                }
                for (int i = 0; i < u.extra.heirs; i++) {
                    Spawn(record.unitStats[u.extra.heir], u.side, -1, Inside(u.x + (i % 3 - 1) * 250), Inside(u.y + (i / 3 % 3 - 1) * 250));
                }
                if (!u.stat.leaves) { // whoever sits in a plane falls with it
                    Unload(u);
                }
                return;
            }
            if (exact) {
                if (h.source >= 0 && damage > 0) {
                    Provoke(u, units[h.source]);
                }
                return;
            }
            bool struckByGuard = h.source >= 0 && u.side != h.side;
            if (struckByGuard && u.side == ATTACKER && u.stat.prefer == "any" && !u.rallying
                    && u.targetKind != UNIT && units[h.source].Alive() && CanHit(u.stat.aims, units[h.source])) {
                u.targetKind = UNIT;
                u.target = h.source;
                u.way = null;
            }
        }

        // ------------------------------------------------------------------ end and result

        /// <summary>It can still harm somebody, or bring somebody who can.</summary>
        private bool Fights(BattleRecord.UnitStat u) {
            return u.damage > 0 && !u.heals || u.cargo >= 0 || u.lets >= 0;
        }

        /// <summary>A battle ends when nothing the attacker still has can change it.</summary>
        private bool AttackCanGoOn() {
            if (exact) {
                return SomethingIsLeft();
            }
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.Alive() && Fights(u.stat) && (u.side == ATTACKER || u.turnedUntil > 0)) {
                    return true;
                }
            }
            for (int i = 0; i < armyLeft.Length; i++) {
                if (armyLeft[i] > 0 && Fights(record.unitStats[record.army[i].stat])) {
                    return true;
                }
            }
            for (int i = 0; i < tacticsLeft.Length; i++) {
                BattleRecord.TacticSlot t = record.tactics[i];
                if (tacticsLeft[i] > 0 && (t.kind == "damage" || t.kind == "troops" && Fights(record.unitStats[t.stat]))) {
                    return true;
                }
            }
            for (int i = 0; i < active.Count; i++) {
                if (active[i].stat.kind == "damage") {
                    return true;
                }
            }
            for (int i = 0; i < hits.Count; i++) {
                if (hits[i].side == ATTACKER) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>Since version 9 whoever lives, whoever waits and every tactic that has not been used keeps it open, whatever they could do.</summary>
        private bool SomethingIsLeft() {
            for (int i = 0; i < units.Count; i++) {
                if (units[i].Alive() && (units[i].side == ATTACKER || units[i].turnedUntil > 0)) {
                    return true;
                }
            }
            for (int i = 0; i < armyLeft.Length; i++) {
                if (armyLeft[i] > 0) {
                    return true;
                }
            }
            for (int i = 0; i < tacticsLeft.Length; i++) {
                if (tacticsLeft[i] > 0) {
                    return true;
                }
            }
            for (int i = 0; i < active.Count; i++) {
                if (active[i].stat.kind == "damage") {
                    return true;
                }
            }
            return berths.Count > 0;
        }

        private long DestroyedWeight() {
            long weight = 0;
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                if (s.Counts() && !s.Alive()) {
                    weight += s.stat.hp;
                }
            }
            return weight;
        }

        public int Percent() {
            return totalWeight == 0 ? 100 : (int)(100 * DestroyedWeight() / totalWeight);
        }

        public bool CoreFelled() {
            for (int i = 0; i < structures.Count; i++) {
                if (structures[i].stat.kind == "core" && !structures[i].Alive()) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>One for each share destroyed, one for the Town Center, and one more if the first building fell early.</summary>
        private int Stars(int percent) {
            int stars = CoreFelled() ? 1 : 0;
            for (int i = 0; i < record.starShares.Length; i++) {
                stars += percent >= record.starShares[i] ? 1 : 0;
            }
            return stars + (stars > 0 && quickFall ? 1 : 0);
        }

        /// <summary>What has been taken out of this one so far, of the first, second or third resource.</summary>
        public long Taken(Structure s, int k) {
            return exact ? s.taken[k] : s.stat.loot[k] * (s.stat.hp - s.hp) / s.stat.hp;
        }

        public BattleResult Result() {
            BattleResult r = new BattleResult();
            r.ticks = tick;
            r.percent = Percent();
            r.defencesDown = true;
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                if (s.stat.kind == "defence" && s.Alive()) {
                    r.defencesDown = false;
                }
                for (int k = 0; k < 3; k++) { // partial success pays: loot follows the damage done
                    r.loot[k] += Taken(s, k);
                }
                r.wares += (int)((long)s.stat.wares * (s.stat.hp - s.hp) / s.stat.hp);
            }
            r.coreFelled = CoreFelled();
            r.stars = Stars(r.percent);
            r.quick = r.stars > 0 && quickFall;
            r.returning = Arrays.copyOf(armyLeft, armyLeft.Length);
            r.leaders = new int[armyLeft.Length];
            Arrays.fill(r.leaders, 100);
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.slot < 0 || record.army[u.slot].guest || (exact && u.gone)) {
                    continue;
                }
                if (r.defencesDown && u.hp > 0 && !(u.stat.general && record.simVersion >= BattleRecord.TRAINED_GENERALS)) {
                    r.returning[u.slot]++;
                }
                if (u.stat.general) {
                    r.leaders[u.slot] = (int)(100L * u.hp / u.stat.hp);
                }
            }
            for (int i = 0; i < berths.Count; i++) { // on their way home
                r.returning[berths[i].slot] += berths[i].back ? 0 : 1;
            }
            for (int i = 0; i < drones.Count; i++) {
                r.flown = r.flown || record.simVersion >= BattleRecord.TRAINED_GENERALS && drones[i].house < 0 && drones[i].readyAt > 0;
            }
            r.tacticsLeft = Arrays.copyOf(tacticsLeft, tacticsLeft.Length);
            r.hash = Hex(hash);
            return r;
        }

        /// <summary>Nobody has been sent into battle yet, and no tactic used.</summary>
        public bool Untouched() {
            if (exact) {
                return !begun;
            }
            for (int i = 0; i < armyLeft.Length; i++) {
                if (armyLeft[i] < record.army[i].count) {
                    return false;
                }
            }
            for (int i = 0; i < tacticsLeft.Length; i++) {
                if (tacticsLeft[i] < record.tactics[i].count) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>How many of a group of guards have come out of their building.</summary>
        public int CameOut(int structure, int group) {
            Structure s = structures[structure];
            if (exact) {
                return s.sent[group];
            }
            int count = s.stat.guards[group].count;
            return s.group > group ? count : s.group < group ? 0 : count - s.inside;
        }

        /// <summary>What the first one of these guards has left of its hitpoints, in percent; all of them if nobody came out.</summary>
        public int Vigour(int stat) {
            BattleRecord.UnitStat who = record.unitStats[stat];
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (u.slot < 0 && u.stat == who) {
                    return (int)(100L * u.hp / u.stat.hp);
                }
            }
            return 100;
        }

        /// <summary>How many of the attackers have fallen.</summary>
        public int Beaten() {
            int count = 0;
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                int from = u.turnedUntil > 0 ? 1 - u.side : u.side;
                count += from == ATTACKER && u.hp <= 0 ? 1 : 0;
            }
            return count;
        }


        // ------------------------------------------------------------------ arithmetic

        public static int CentreX(Structure s) {
            return s.stat.x * Grid.TILE + s.stat.size * Grid.TILE / 2;
        }

        public static int CentreY(Structure s) {
            return s.stat.y * Grid.TILE + s.stat.size * Grid.TILE / 2;
        }

        private static int Between(int low, int value, int high) {
            return Math.Min(high, Math.Max(low, value));
        }

        /// <summary>Of a building with a court: the tile on which it stands that is closest to a point.</summary>
        private static int Part(int x, int y, Structure s) {
            int best = 0;
            long nearest = long.MaxValue;
            for (int i = 0; i < s.stat.size * s.stat.size; i++) {
                if ((s.stat.court >> i & 1) != 0) {
                    continue;
                }
                int left = (s.stat.x + i % s.stat.size) * Grid.TILE;
                int low = (s.stat.y + i / s.stat.size) * Grid.TILE;
                long d = Squared(x, y, Between(left, x, left + Grid.TILE), Between(low, y, low + Grid.TILE));
                if (d < nearest) {
                    nearest = d;
                    best = i;
                }
            }
            return best;
        }

        private static int NearestX(int x, int y, Structure s) {
            if (s.stat.court == 0) {
                return Between(s.stat.x * Grid.TILE, x, (s.stat.x + s.stat.size) * Grid.TILE);
            }
            int left = (s.stat.x + Part(x, y, s) % s.stat.size) * Grid.TILE;
            return Between(left, x, left + Grid.TILE);
        }

        private static int NearestY(int x, int y, Structure s) {
            if (s.stat.court == 0) {
                return Between(s.stat.y * Grid.TILE, y, (s.stat.y + s.stat.size) * Grid.TILE);
            }
            int low = (s.stat.y + Part(x, y, s) / s.stat.size) * Grid.TILE;
            return Between(low, y, low + Grid.TILE);
        }

        /// <summary>Squared distance to the edge of a structure, 0 inside it.</summary>
        private static long ToStructure(int x, int y, Structure s) {
            return Squared(x, y, NearestX(x, y, s), NearestY(x, y, s));
        }

        private static long Squared(int ax, int ay, int bx, int by) {
            long dx = ax - bx;
            long dy = ay - by;
            return dx * dx + dy * dy;
        }

        /// <summary>Whole-number square root, rounded down.</summary>
        internal static int Root(long value) {
            if (value < 2) {
                return (int)value;
            }
            long guess = value;
            long next = (guess + 1) / 2;
            while (next < guess) {
                guess = next;
                next = (guess + value / guess) / 2;
            }
            return (int)guess;
        }

        private void Mix(long value) {
            hash = (hash ^ value) * 0x100000001B3L;
            hash ^= ((long)((ulong)hash >> 32));
        }

        private void MixAura(Aura a) {
            if (a != null && tick < a.until) {
                Mix(a.until * 100L + a.which);
            }
        }

        /// <summary>Everything that can influence a later step goes in; the golden battles compare it step by step.</summary>
        private void Rehash() {
            hash = 0x6A09E667F3BCC909L;
            Mix(tick);
            Mix(ended ? 1 : 0);
            Mix(gridRevision);
            Mix(scatter.State());
            Mix(rallyAt * 2L + (quickFall ? 1 : 0));
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                Mix(s.hp);
                Mix(s.cooldown);
                Mix(s.target);
                Mix(s.group * 100000L + s.inside);
                Mix(s.gate * 4L + (s.sprung ? 2 : 0) + (s.called || s.roused && s.stat.guardFirst > 0 ? 1 : 0));
                Mix(s.lockedUntil * 100000L + s.luresUntil);
                Mix(s.markedUntil * 1000L + s.marked);
                MixAura(s.auras[0]);
                MixAura(s.auras[1]);
                if (grid.Crowd(i) > 0) {
                    Mix(grid.Crowd(i));
                }
                if (s.barredUntil + s.alarmRate + s.alarmSpeed + s.surgeAt + s.armedAt > 0 || s.harmless) { // none of them in older records
                    Mix(s.barredUntil * 100000L + s.surgeAt);
                    Mix(s.armedAt * 2L + (s.harmless ? 1 : 0));
                    Mix(s.alarmRate * 1000L + s.alarmSpeed);
                }
            }
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                Mix(u.hp * 4L + (u.gone ? 2 : 0) + (u.unloaded ? 1 : 0));
                Mix(u.x);
                Mix(u.y);
                Mix(u.cooldown);
                Mix(u.boost * 100000L + u.boostUntil);
                Mix(u.targetKind * 100000L + u.target);
                Mix(u.way == null ? -1 : u.way.Length * 100000L + u.wayAt);
                Mix(u.shuns * 4L + (u.lost ? 2 : 0) + (u.rallying ? 1 : 0));
                Mix(u.turnedUntil * 2L + u.side);
                if (record.rallyStays > 0) {
                    Mix(u.ralliedUntil);
                }
                Mix(u.slowedUntil * 1000L + u.slowed * 2 + (u.breathed ? 1 : 0));
                if (u.shelterUntil + u.rushUntil + u.leavesAt + u.runsUntil + u.turnedDamage > 0) { // none of them in older records
                    Mix(u.shelterUntil * 1000L + u.shelter);
                    Mix(u.rushUntil * 1000L + u.rush);
                    Mix(u.rushDamage * 100000L + u.leavesAt);
                    Mix(u.runsUntil * 1000L + u.turnedDamage);
                }
                if (u.breaks > 0) {
                    Mix(u.breaks);
                }
                if (u.stat.wave > 0 || u.extra.wardEvery > 0) {
                    Mix(u.waveIn * 100000L + u.wardFull);
                }
                if (u.starred + u.grudge + u.prize + u.alarmRate + u.alarmSpeed + u.dashUntil + u.lastUntil > 0) {
                    Mix(u.starred * 100000L + u.grudge);
                    Mix(u.prize * 100000L + u.alarmRate);
                    Mix(u.dashUntil * 100000L + u.alarmSpeed);
                    Mix(u.lastUntil);
                }
                for (int k = 0; k < u.salves.Length; k++) {
                    if (u.salves[k] != null) {
                        Mix(u.salves[k].from * 1000L + u.salves[k].share);
                    }
                }
                Mix(u.goalX * 100000L + u.goalY);
                MixAura(u.auras[0]);
                MixAura(u.auras[1]);
            }
            for (int i = 0; i < drones.Count; i++) {
                Drone d = drones[i];
                Mix(d.x * 100000L + d.y);
                Mix(d.toX * 100000L + d.toY);
                Mix((d.up ? 2 : 0) + (d.there ? 1 : 0));
                Mix(d.rests * 100000L + d.beat);
                Mix(d.turn * 100000L + d.left);
                Mix(d.readyAt * 100000L + d.waits);
            }
            for (int i = 0; i < hits.Count; i++) {
                Hit h = hits[i];
                Mix(h.due);
                Mix(h.damage);
                Mix(h.power * 1000L + h.marks);
                Mix(h.targetKind * 100000L + h.target);
                Mix(h.source * 100000L + h.from);
                Mix(h.x);
                Mix(h.y);
            }
            for (int i = 0; i < markers.Count; i++) {
                Mix(markers[i].detachment * 1000L + markers[i].sent);
            }
            for (int i = 0; i < patches.Count; i++) {
                Mix(patches[i].until);
            }
            for (int i = 0; i < armyLeft.Length; i++) {
                Mix(armyLeft[i]);
            }
            for (int i = 0; i < tacticsLeft.Length; i++) {
                Mix(tacticsLeft[i]);
            }
            Mix(active.Count);
            if (exact) {
                MixMore();
            }
        }

        private void MixMore() {
            Mix(doors.State());
            Mix(sways.State());
            Mix(danger * 100000L + rescued * 100L + rescueIn);
            Mix(idle * 4L + (landed ? 2 : 0) + (begun ? 1 : 0));
            for (int i = 0; i < berths.Count; i++) {
                Berth b = berths[i];
                Mix(b.hp * 1000L + b.slot);
                Mix(b.ready * 2L + (b.back ? 1 : 0));
            }
            for (int i = 0; i < structures.Count; i++) {
                Structure s = structures[i];
                Mix(s.taken[0] * 31 + s.taken[1] * 7 + s.taken[2]);
                for (int k = s.stat.endless; k < s.sent.Length; k++) {
                    Mix(s.sent[k] * 100000L + s.wait[k]);
                }
                if (s.stat.guardMost > 0 || s.stat.threat > 0) {
                    Mix(s.waves * 4L + (s.flared ? 2 : 0) + (s.roused ? 1 : 0));
                }
            }
            for (int i = 0; i < units.Count; i++) {
                Unit u = units[i];
                if (!u.Alive()) {
                    continue;
                }
                Mix(u.swayX * 100000L + u.swayY);
                Mix(u.restsUntil * 1000L + u.looksIn * 8L + (u.fought ? 4 : 0) + (u.answered ? 2 : 0) + (u.rammed ? 1 : 0));
                Mix(u.markX * 100000L + u.markY);
                if (u.alarmUntil > 0) {
                    Mix(u.alarmUntil);
                }
                if (u.stat.plane) {
                    Mix(u.headX * 100000L + u.headY);
                    Mix(u.runs * 1000L + u.bombs * 4L + (u.past ? 2 : 0) + (u.leaving ? 1 : 0));
                    Mix(u.readyAt);
                }
            }
        }
    }
}
