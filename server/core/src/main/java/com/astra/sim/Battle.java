package com.astra.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

/**
 * The battle simulation. Same record and same orders give the same state after every step, on
 * every platform. To keep it so:
 * - whole numbers only; no float, no clock, no hash-ordered collection;
 * - everything is walked in the order of ids;
 * - the rules schedule every hit, pictures only show it;
 * - there is one source: tools/twin.py writes the C# class of the same name from this file. After any change of a rule
 *   raise SIM_VERSION, keep the old rule for records of the versions that BattleRecord.known still names, and write the golden battles anew.
 */
public final class Battle {
    public static final int ATTACKER = 0;
    public static final int GUARD = 1;
    public static final int NOTHING = 0;
    public static final int STRUCTURE = 1;
    public static final int UNIT = 2;
    /** Somewhere on the open ground: only a rally goes there. */
    public static final int PLACE = 3;

    private static final int PATHS_PER_STEP = 10;
    private static final int GUARD_NOTICE = 4000;
    private static final int UNIT_REACH = 300;
    private static final int REPLAN_AFTER = 6;
    /** So long nobody looks again for a way that was not there while everything stands as it stood, or for a guard who cannot be reached. */
    private static final int LOST_FOR = 23;
    /** A drone works on whoever is near it once in so many steps, and it holds for so many. */
    private static final int AURA_EVERY = 8;
    private static final int AURA_LASTS = 12;
    /** Whatever slows and whatever covers: so many percent of speed and of a blow are always left. */
    private static final int LEAST_SPEED = 10;
    private static final int LEAST_BLOW = 15;
    private static final int MOST_BLOW = 100_000_000;
    private static final int[] NOTHING_MORE = new int[0];
    /** So near to a place of a rally is near enough. */
    private static final int NEAR = 1200;
    /** Whoever strikes farther than this strikes from afar. */
    private static final int AT_HAND = 2000;
    /** Munitions: a blow from so far away counts as one from afar, fury adds no more than that, and whoever has just come out takes so many percent less. */
    private static final int AFAR = 3000;
    private static final int MOST_FURY = 400;
    private static final int PROTECTED = 75;
    private static final int FAR = 1000000;
    /** Since version 9, in milliseconds: how often an archer looks for defenders, how long somebody rests who has found nothing to do, how long the end waits when nothing is
     * left, how long a plane is away once it has left the map, and the time from one rescuer to the next. */
    private static final int LOOKS_MS = 3000;
    private static final int RESTS_MS = 2000;
    private static final int LAST_MS = 250;
    private static final int LANDS_MS = 1000;
    private static final int RESCUE_MS = 375;
    /** A target that has moved so far is chosen anew, and so is one that is farther away than so many percent of the range once it has been struck. */
    private static final int MOVED = 2000;
    private static final int LEASH = 130;
    /** Whoever stands so near to somebody who is struck helps him, until all of them together would strike so many percent of what the other one can take. */
    private static final int HELPS = 3000;
    private static final int ENOUGH = 150;
    /** The points of a way are moved by up to so much, so that nobody walks in single file. */
    private static final int SWAY = 400;
    /** A bomber begins so far before its target. */
    private static final int BOMBS_FROM = 2000;
    /** So many houses are looked at for one that has a wall in front of it. */
    private static final int RAM_LOOKS = 4;
    private static final int WHOLE = 1000;
    /** Those who hear a rally better than others can be covered up to here while they run. */
    private static final int LEAST_ULTRA = 10;

    /** Hitpoints that come back little by little: so many percent of all, from then on, during so many steps. */
    public static final class Salve {
        public int from;
        public int lasts;
        public int share;
    }

    /** The directive that works on somebody near a drone. The drones of both sides have one each on everybody, and the last pulse counts. */
    public static final class Aura {
        public BattleRecord.DirectiveStat by;
        public int which;
        public int until;
    }

    private static final BattleRecord.DirectiveStat NONE = new BattleRecord.DirectiveStat();
    private static final BattleRecord.ExtraStat PLAIN = new BattleRecord.ExtraStat();

    public static final class Structure {
        public int index;
        public BattleRecord.StructureStat stat;
        public int hp;
        /** Until the next blow, in hundredths of a step. Below zero: how much earlier it could have come. */
        public int cooldown;
        public int target = -1;
        /** The group that comes out now, how many of it are still inside, and the time until the next one may follow. */
        public int group;
        public int inside;
        public int gate;
        /** Traps only: somebody has stepped on it. */
        public boolean sprung;
        /** A signal has called out whoever is in it, however far away the attackers are. */
        public boolean called;
        /** Until then the ground around it is hard to cross. */
        public int keptUntil;
        /** Whoever is in it has seen attackers. */
        public boolean roused;
        /** Until then nobody shoots from it and nobody comes out; a trap does not spring. */
        public int lockedUntil;
        /** A decoy stands until then. */
        public int luresUntil;
        /** Every blow counts so many percent more until then. */
        public int marked;
        public int markedUntil;
        public Aura[] auras = new Aura[2];
        /** Until then nobody comes out. */
        public int barredUntil;
        /** So many waves of guards have come out. */
        public int waves;
        /** Whoever comes out now has been called by a trap that makes them faster: so many percent more strikes and speed. */
        public int alarmRate;
        public int alarmSpeed;
        /** The next stronger shot can come then. */
        public int surgeAt;
        /** A trap is ready again then; 0 if it will not be. */
        public int armedAt;
        /** Somebody has made it harmless for good. */
        public boolean harmless;
        /** Since version 9: what has been taken out of it; how many of each group that comes once are out, how long until the next one, and whether it has seen anybody. */
        public long[] taken = new long[3];
        public int[] sent;
        public int[] wait;
        public boolean[] awake;
        /** A flare has called for one more wave, and whoever comes with it is faster for so many steps. */
        public boolean flared;
        public int alarmFor;

        public boolean alive() {
            return hp > 0;
        }

        /** Walls and traps are not asked for when the share of what has fallen is counted. */
        public boolean counts() {
            return !stat.kind.equals("wall") && !stat.kind.equals("trap");
        }
    }

    public static final class Unit {
        public int id;
        public BattleRecord.UnitStat stat;
        public BattleRecord.ExtraStat extra;
        /** When it came onto the field. */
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
        /** A rally called it: it goes there and lets nothing turn it away. */
        public boolean rallying;
        /** With some nations a rally still works for a while after that. */
        public int ralliedUntil;
        public int goalX;
        public int goalY;
        public int[] way;
        public int wayAt;
        public int wayGoal;
        public int wayRevision;
        public int wayTick;
        /** There was no way when it looked last. */
        public boolean lost;
        /** Until then it leaves guards alone. */
        public int shuns;
        /** Whoever it carried is out. */
        public boolean unloaded;
        /** It has flown home. */
        public boolean gone;
        /** It fights for the other side until then; 0 if it does not. */
        public int turnedUntil;
        /** Fighting for the other side: what its blows are worth, and the time between two of them, in percent. 0 for as ever. */
        public int turnedDamage;
        public int turnedPace;
        /** A tactic shelters it until then, by so many percent. */
        public int shelter;
        public int shelterUntil;
        /** A tactic drives it on until then: so many percent faster, and so much more damage. */
        public int rush;
        public int rushDamage;
        public int rushUntil;
        /** Until then it runs to where a rally has called it. */
        public int runsUntil;
        /** Then it is gone; 0 for whoever stays. */
        public int leavesAt;
        /** It came forward in this step. */
        public boolean moves;
        /** What comes back only once has come back. */
        public boolean breathed;
        /** A blow holds it back by so many percent until then. */
        public int slowed;
        public int slowedUntil;
        public Aura[] auras = new Aura[2];
        /** Who has let it out, -1 for nobody; and hundredths of a step until it lets out others itself. */
        public int from = -1;
        /** It got out beside them, as an escort. */
        public boolean escorts;
        public int waveIn;
        /** The wall it has chosen + 1, 0 for none. */
        public int breaks;
        /** Less than half of its hitpoints were left once, and until then that makes it stronger. */
        public boolean faltered;
        public int lastUntil;
        /** What comes back after that, and after a rally. */
        public Salve[] salves = new Salve[2];
        /** Percent more damage for stars, and until then it is faster because of one. */
        public int starred;
        public int dashUntil;
        /** By then all the blows are saved up that will do nothing to it. */
        public int wardFull;
        /** Tenths of a percent more damage for blows it took, and for whoever it has struck down. */
        public int grudge;
        public int prize;
        /** An alarm makes it strike more often and run faster. */
        public int alarmRate;
        public int alarmSpeed;
        /** How many percent more often it strikes while a tactic drives it on. */
        public int rushRate;
        /** Since version 9: until then an alarm makes it faster; and the building whose waves it came with, or -1. */
        public int alarmUntil;
        public int house = -1;
        /** What all who have chosen it would do to it with one blow each. */
        public int hunted;
        /** Steps until it looks for defenders again; until then it stands where it is. */
        public int looksIn;
        public int restsUntil;
        /** Where its target stood when it was chosen, and whether it has struck it since. */
        public int markX;
        public int markY;
        public boolean fought;
        /** It has answered a call and hears no other one until it looks for something new to do. */
        public boolean answered;
        /** It has struck a wall: from now on it does what everybody does. */
        public boolean rammed;
        /** By how much the next point of its way is moved. */
        public int swayX;
        public int swayY;
        /** A plane: runs it has flown and bombs it still has, the point it flies to, whether it is past its target or on its way home, and when it can be used again. */
        public int runs;
        public int bombs;
        public int headX;
        public int headY;
        public boolean past;
        public boolean leaving;
        public int readyAt;

        public boolean alive() {
            return hp > 0 && !gone;
        }
    }

    public static final class Drone {
        public BattleRecord.DroneStat stat;
        /** Index of the building without which it falls, -1 for none. */
        public int house = -1;
        public boolean up;
        public int x;
        public int y;
        public int toX;
        public int toY;
        /** A patrol turns back to here. */
        public int backX;
        public int backY;
        /** The attacker's works only where it was sent to, not on the way. */
        public boolean there;
        public int rests;
        /** The directive whose turn it is, the steps it has left, and those until it begins. */
        public int turn;
        public int left;
        public int waits;
        public int beat;
        /** The next order can be given then. */
        public int readyAt;
        /** How often each directive has begun. */
        public int[] begun = new int[0];
    }

    static final class Hit {
        public int due;
        public int side;
        /** The unit or the building it comes from, -1 for neither. */
        public int source = -1;
        public int from = -1;
        public int targetKind;
        public int target;
        public int x;
        public int y;
        public int damage;
        /** Percent on top, from whoever struck. */
        public int power;
        public int splash;
        /** Everybody that near feels it as well. */
        public int near;
        public int marks;
        /** Part of it has come back from a wall already. */
        public boolean pricked;
        public String bonusKind = "";
        public int bonusPercent = 100;
        public int[] against = NOTHING_MORE;
        public String aims = "all";
        /** What the munitions of whoever struck do to those it hits. */
        public BattleRecord.ExtraStat extra = PLAIN;
        /** Since version 9: whom a blow that bursts was meant for. Less of it gets to whoever stands farther away, and half as much to all others. */
        public int mainKind;
        public int main = -1;
        public boolean fades;
        public boolean halves;
        /** It hits whoever the building aims at when it arrives. */
        public boolean follows;
        /** The way a blow goes that only goes one way. */
        public int coneX;
        public int coneY;
        /** Thousandths of the blow that get to whoever is hit now. */
        public int share = WHOLE;
    }

    /** A plane that is back, with what it has left of its hitpoints. */
    static final class Berth {
        public int slot;
        public int hp;
        public int ready;
        public boolean back;
    }

    /** Straw soldiers of the attacker. */
    private static final String DECOY = "decoysoldier";

    static final class Active {
        public BattleRecord.TacticSlot stat;
        public int start;
        public int x;
        public int y;
    }

    /** Where a detachment comes onto the field, one after the other. */
    static final class Marker {
        public int detachment;
        public int x;
        public int y;
        public int sent;
    }

    /** Ground on which attackers are slow: caltrops, or what is left of a bastion. */
    static final class Patch {
        public int x;
        public int y;
        public int radius;
        public int percent;
        public int until;
        /** Whoever stands on it strikes so many percent less hard. */
        public int dulls;
    }

    /** What happened in the last step, for pictures and sound only, and only if somebody watches. The rules never read it. */
    public final List<BattleEvent> events = new ArrayList<>();
    public boolean watched;
    /** An order that is to be shown with the next step. */
    private BattleEvent heard;
    /** The attackers on the field when the buildings begin their turn: which units, and where. */
    private int[] foe = new int[64];
    private int[] foeX = new int[64];
    private int[] foeY = new int[64];
    private int foes;

    public final BattleRecord record;
    public final List<Structure> structures = new ArrayList<>();
    public final List<Unit> units = new ArrayList<>();
    public final List<Drone> drones = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private final List<Active> active = new ArrayList<>();
    private final List<Marker> markers = new ArrayList<>();
    private final List<Patch> patches = new ArrayList<>();
    private final Grid grid;
    private final Rng scatter;
    public final int[] armyLeft;
    public final int[] tacticsLeft;
    /** The next rally can be called then. */
    public int rallyAt;
    private int refused;
    private int tick;
    private int gridRevision;
    private int pathsThisStep;
    private long totalWeight;
    private boolean quickFall;
    private boolean wallFell;
    /** Buildings that hold attackers back around them, and those that tend defenders. */
    private final List<Structure> holders = new ArrayList<>();
    private final List<Structure> tenders = new ArrayList<>();
    /** Units whose own side does better around them. */
    private final List<Unit> standards = new ArrayList<>();
    /** Types of traps of which one has been made harmless. */
    private final List<String> disarmed = new ArrayList<>();
    private int starsWon;
    private boolean raided;
    /** It goes by the rules as the documentation of the research has them. From here on: only then. */
    private final boolean exact;
    private final boolean accompanied;
    /** Where defenders appear, and by how much the points of a way are moved. */
    private final Rng doors;
    private final Rng sways;
    /** What all who have come are worth to a Missile Silo. */
    private int danger;
    private int idle;
    private boolean begun;
    /** One of the attackers stands on the ground; so many rescuers have come since, and the next one does then. */
    private boolean landed;
    private int rescued;
    private int rescueIn;
    /** Planes that have come back, and how many of each slot have never flown. */
    private final List<Berth> berths = new ArrayList<>();
    private final int[] fresh;
    private boolean ended;
    private long hash;

    public Battle(BattleRecord record) {
        if (!BattleRecord.known(record.simVersion)) {
            throw new IllegalArgumentException("record needs simulation version " + record.simVersion);
        }
        this.record = record;
        exact = record.simVersion >= BattleRecord.DOCUMENTED;
        accompanied = record.simVersion >= BattleRecord.ACCOMPANIED;
        grid = new Grid(record.gridSize, record.wallCost, record.climbCost);
        scatter = new Rng(record.seed, 1);
        doors = new Rng(record.seed, 2);
        sways = new Rng(record.seed, 3);
        if (record.wallMost > 0) {
            grid.price(record.wallLeast, record.wallMost, record.structures.size());
        }
        BattleRecord.StructureStat[] stats = new BattleRecord.StructureStat[record.structures.size()];
        for (int i = 0; i < stats.length; i++) { // in the order of ids, however they have arrived
            int at = i;
            while (at > 0 && stats[at - 1].id > record.structures.get(i).id) {
                stats[at] = stats[at - 1];
                at--;
            }
            stats[at] = record.structures.get(i);
        }
        for (int i = 0; i < stats.length; i++) {
            BattleRecord.StructureStat stat = stats[i];
            Structure s = new Structure();
            s.index = i;
            s.stat = stat;
            s.hp = stat.hp;
            s.inside = stat.guards.isEmpty() ? 0 : stat.guards.get(0).count;
            if (!stat.kind.equals("trap")) {
                grid.block(stat.x, stat.y, stat.size, stat.court, i, stat.kind.equals("wall"), stat.opens);
            }
            if (stat.kind.equals("wall") && record.wallMost > 0) {
                grid.level(i, stat.level, stat.slow > 0);
            }
            if (s.counts()) {
                totalWeight += stat.hp;
            }
            if (stat.holds > 0) {
                holders.add(s);
            }
            if (stat.tends > 0) {
                tenders.add(s);
            }
            s.sent = new int[stat.guards.size()];
            s.wait = new int[stat.guards.size()];
            s.awake = new boolean[stat.guards.size()];
            structures.add(s);
        }
        if (record.land.length > 0) {
            outskirts();
        }
        armyLeft = new int[record.army.size()];
        for (int i = 0; i < armyLeft.length; i++) {
            armyLeft[i] = record.army.get(i).count;
        }
        fresh = Arrays.copyOf(armyLeft, armyLeft.length);
        tacticsLeft = new int[record.tactics.size()];
        for (int i = 0; i < tacticsLeft.length; i++) {
            tacticsLeft[i] = record.tactics.get(i).count;
        }
        for (int i = 0; i < record.drones.size(); i++) {
            Drone d = new Drone();
            d.stat = record.drones.get(i);
            d.left = d.stat.directives.isEmpty() ? 0 : d.stat.directives.get(0).lasts;
            for (int k = 0; k < structures.size(); k++) {
                d.house = structures.get(k).stat.id == d.stat.house ? k : d.house;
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
            drones.add(d);
        }
        rehash();
    }

    /** Runs a whole battle. Orders must be sorted by tick; those the rules forbid are skipped, and counted. */
    public static BattleResult run(BattleRecord record, List<Order> orders) {
        return fought(record, orders).result();
    }

    /** The same, for whoever wants to look closer at how it went. */
    public static Battle fought(BattleRecord record, List<Order> orders) {
        Battle battle = new Battle(record);
        int next = 0;
        while (!battle.ended) {
            while (next < orders.size() && orders.get(next).tick <= battle.tick) {
                if (orders.get(next).tick != battle.tick || !battle.give(orders.get(next))) {
                    battle.refused++;
                }
                next++;
            }
            battle.step();
        }
        battle.refused += orders.size() - next;
        return battle;
    }

    /** How many orders the rules forbade, or came for a battle that was over. A device that keeps to the rules sends none. */
    public int refused() {
        return refused;
    }

    public int tick() {
        return tick;
    }

    public boolean ended() {
        return ended;
    }

    public long hash() {
        return hash;
    }

    public static String hex(long value) {
        return String.format("%016x", value);
    }

    // ------------------------------------------------------------------ orders

    /** Applies an order to the coming step. False, and no change at all, if the rules forbid it. */
    public boolean give(Order o) {
        if (ended || o.tick != tick) {
            return false;
        }
        switch (o.kind) {
            case Order.RETREAT:
                ended = true;
                rehash();
                return true;
            case Order.DEPLOY:
                return deploy(o);
            case Order.DETACH:
                return detach(o);
            case Order.INVOKE:
                return invoke(o);
            case Order.RALLY:
                return rally(o);
            case Order.FLY:
                return fly(o);
            default:
                return false;
        }
    }

    private boolean outside(int x, int y) {
        int edge = record.gridSize * Grid.TILE;
        return x < 0 || y < 0 || x >= edge || y >= edge;
    }

    private int inside(int at) {
        return Math.max(0, Math.min(record.gridSize * Grid.TILE - 1, at));
    }

    /** So many milliseconds in steps, always rounded up. */
    private int steps(int ms) {
        return (ms + record.tickMs - 1) / record.tickMs;
    }

    /** Ground that does not belong to the town. */
    private void outskirts() {
        int across = (record.gridSize - 2 * record.margin) / record.plot;
        boolean[] own = new boolean[across * across];
        for (int i = 0; i < record.land.length; i++) {
            own[record.land[i]] = true;
        }
        for (int cell = 0; cell < record.gridSize * record.gridSize; cell++) {
            int x = cell % record.gridSize - record.margin;
            int y = cell / record.gridSize - record.margin;
            boolean known = x >= 0 && y >= 0 && x / record.plot < across && y / record.plot < across;
            if (!known || !own[y / record.plot * across + x / record.plot]) {
                grid.roughen(cell);
            }
        }
    }

    /** Nobody comes that near to a building; since version 9 not even where one has fallen. */
    private boolean clear(int x, int y) {
        if (outside(x, y)) {
            return false;
        }
        long gap = (long) record.deployGap * record.deployGap;
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            if ((exact || s.alive()) && !s.stat.kind.equals("trap") && toStructure(x, y, s) < gap) {
                return false;
            }
        }
        return true;
    }

    /** Where somebody comes onto the field who is sent to this point: there, or in the nearest free one of the cells around it; or null. */
    private int[] spot(int x, int y) {
        if (clear(x, y)) {
            return new int[] {x, y};
        }
        if (!exact || outside(x, y)) {
            return null;
        }
        int[] best = null;
        int here = grid.cellAt(x, y);
        for (int j = -1; j <= 1; j++) {
            for (int i = -1; i <= 1; i++) {
                int px = grid.centreX(here) + i * Grid.TILE;
                int py = grid.centreY(here) + j * Grid.TILE;
                if (clear(px, py) && (best == null || squared(x, y, px, py) < squared(x, y, best[0], best[1]))) {
                    best = new int[] {px, py};
                }
            }
        }
        return best;
    }

    public boolean canDeployAt(int x, int y) {
        return spot(x, y) != null;
    }

    /** The same for this slot: a plane can be sent anywhere, for it comes in from the edge. */
    public boolean canDeploy(int slot, int x, int y) {
        return flown(record.unitStats.get(record.army.get(slot).stat)) ? !outside(x, y) : canDeployAt(x, y);
    }

    private boolean flown(BattleRecord.UnitStat stat) {
        return exact && stat.plane;
    }

    private boolean deploy(Order o) {
        if (o.slot < 0 || o.slot >= armyLeft.length || armyLeft[o.slot] <= 0 || record.army.get(o.slot).detachment > 0 || !canDeploy(o.slot, o.x, o.y)) {
            return false;
        }
        armyLeft[o.slot]--;
        arrive(record.unitStats.get(record.army.get(o.slot).stat), o.slot, o.x, o.y);
        raid(o.x, o.y);
        return true;
    }

    /** One of the attackers comes onto the field. */
    private void arrive(BattleRecord.UnitStat stat, int slot, int x, int y) {
        begun = true;
        danger += stat.danger;
        if (flown(stat)) {
            launch(stat, slot, x, y);
            return;
        }
        landed = landed || !stat.flies;
        int[] at = spot(x, y);
        spawn(stat, ATTACKER, slot, at == null ? x : at[0], at == null ? y : at[1]);
    }

    /** A plane comes in from the edge that is nearest to the point it is sent to. Those that have not flown yet go first. */
    private void launch(BattleRecord.UnitStat stat, int slot, int x, int y) {
        int edge = record.gridSize * Grid.TILE - 1;
        boolean across = Math.min(x, edge - x) < Math.min(y, edge - y);
        spawn(stat, ATTACKER, slot, across ? (x * 2 < edge ? 0 : edge) : x, across ? y : (y * 2 < edge ? 0 : edge));
        Unit u = units.get(units.size() - 1);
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
        for (int i = 0; i < berths.size(); i++) {
            if (berths.get(i).slot == slot && berths.get(i).back) {
                u.hp = berths.get(i).hp;
                berths.remove(i);
                return;
            }
        }
    }

    /** With the first of the attackers others come out of the woods, at the edge that is nearest to him. */
    private void raid(int x, int y) {
        if (raided || record.raiders < 0) {
            return;
        }
        raided = true;
        int edge = record.gridSize * Grid.TILE - 1;
        boolean across = Math.min(x, edge - x) < Math.min(y, edge - y);
        for (int i = 0; i < record.raidersCount; i++) {
            int along = (i + 1) / 2 * (i % 2 == 0 ? 600 : -600);
            int ax = across ? (x * 2 < edge ? 0 : edge) : inside(x + along);
            int ay = across ? inside(y + along) : y * 2 < edge ? 0 : edge;
            spawn(record.unitStats.get(record.raiders), ATTACKER, -1, ax, ay);
        }
    }

    /** The next slot of a detachment that still has somebody, or -1. */
    private int waitingIn(int detachment) {
        for (int i = 0; i < armyLeft.length; i++) {
            if (record.army.get(i).detachment == detachment && armyLeft[i] > 0) {
                return i;
            }
        }
        return -1;
    }

    /** A whole detachment with one order: from now on one of its troops comes onto the field in every step. */
    private boolean detach(Order o) {
        if (o.slot <= 0 || waitingIn(o.slot) < 0 || !canDeployAt(o.x, o.y)) {
            return false;
        }
        for (int i = 0; i < markers.size(); i++) {
            if (markers.get(i).detachment == o.slot) {
                return false;
            }
        }
        int[] at = spot(o.x, o.y);
        Marker m = new Marker();
        m.detachment = o.slot;
        m.x = at[0];
        m.y = at[1];
        markers.add(m);
        raid(o.x, o.y);
        return true;
    }

    private boolean invoke(Order o) {
        if (o.slot < 0 || o.slot >= tacticsLeft.length || tacticsLeft[o.slot] <= 0 || outside(o.x, o.y)) {
            return false;
        }
        BattleRecord.TacticSlot stat = record.tactics.get(o.slot);
        if (stat.kind.equals("troops")) { // they come where troops may come, a little apart from each other
            boolean planes = flown(record.unitStats.get(stat.stat));
            boolean ground = !planes;
            for (int i = 0; i < stat.crew.size(); i++) {
                ground = ground || !flown(record.unitStats.get(stat.crew.get(i).stat));
            }
            int[] at = ground ? spot(o.x, o.y) : new int[] {o.x, o.y};
            if (at == null) {
                return false;
            }
            int x = at[0];
            int y = at[1];
            tacticsLeft[o.slot]--;
            begun = true;
            danger += stat.danger;
            landed = landed || !record.unitStats.get(stat.stat).flies;
            for (int i = 0; i < stat.amount; i++) {
                if (planes) {
                    launch(record.unitStats.get(stat.stat), -1, x, y);
                } else {
                    spawn(record.unitStats.get(stat.stat), ATTACKER, -1, inside(x + (i % 5 - 2) * 400), inside(y + (i / 5 - 1) * 400));
                }
                units.get(units.size() - 1).leavesAt = stat.lasts == 0 ? 0 : tick + stat.lasts;
            }
            for (int i = 0; i < stat.alsoCount; i++) { // those who strike from afar stand behind
                spawn(record.unitStats.get(stat.also), ATTACKER, -1, inside(x + (i % 5 - 2) * 400), inside(y + (i / 5 + 1) * 400));
            }
            crew(stat, x, y);
            if (stat.draws > 0) {
                draw(x, y, stat.draws, stat.amount);
            }
            raid(x, y);
            return true;
        }
        tacticsLeft[o.slot]--;
        begun = true;
        danger += stat.danger;
        cast(stat, o.x, o.y, tick + stat.later);
        if (exact && stat.kind.equals("rush")) {
            drive(stat, o.x, o.y);
        }
        return true;
    }

    /** The other groups of an army, one behind the other. */
    private void crew(BattleRecord.TacticSlot stat, int x, int y) {
        int before = stat.alsoCount;
        for (int k = 0; k < stat.crew.size(); k++) {
            BattleRecord.CrewStat c = stat.crew.get(k);
            BattleRecord.UnitStat who = record.unitStats.get(c.stat);
            landed = landed || !who.flies;
            for (int i = 0; i < c.count; i++) {
                int place = before + i;
                if (flown(who)) {
                    launch(who, -1, x, y);
                } else {
                    spawn(who, ATTACKER, -1, inside(x + (place % 5 - 2) * 400), inside(y + (place / 5 + 1) * 400));
                }
                units.get(units.size() - 1).leavesAt = stat.lasts == 0 ? 0 : tick + stat.lasts;
            }
            before += c.count;
        }
    }

    private void cast(BattleRecord.TacticSlot stat, int x, int y, int start) {
        Active a = new Active();
        a.stat = stat;
        a.start = start;
        a.x = x;
        a.y = y;
        active.add(a);
    }

    /** What goes off by itself begins with the next step. */
    private void castNext(BattleRecord.TacticSlot stat, int x, int y) {
        if (stat != null) {
            cast(stat, x, y, tick + 1);
        }
    }

    /** Defenders that near go for the nearest of the last so many who have come. */
    private void draw(int x, int y, int radius, int last) {
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.alive() || u.side != GUARD || u.stat.heals || squared(x, y, u.x, u.y) > (long) radius * radius) {
                continue;
            }
            int best = -1;
            for (int k = units.size() - last; k < units.size(); k++) {
                Unit t = units.get(k);
                if (canHit(u.stat.aims, t) && (best < 0 || squared(u.x, u.y, t.x, t.y) < squared(u.x, u.y, units.get(best).x, units.get(best).y))) {
                    best = k;
                }
            }
            if (best >= 0) {
                aim(u, best);
            }
        }
    }

    /** Everybody in the circle runs to one target. */
    private void drive(BattleRecord.TacticSlot stat, int x, int y) {
        int goal = targetAt(x, y);
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive() && u.side == ATTACKER && !u.stat.plane && squared(x, y, u.x, u.y) <= (long) stat.radius * stat.radius) {
                send(u, goal, x, y);
            }
        }
    }

    /** Everybody inside a building within that range comes out. Since version 9: one more wave does. */
    private void callOut(int x, int y, int range, int rate, int speed, int lasts) {
        for (int i = 0; i < structures.size(); i++) {
            Structure t = structures.get(i);
            if (exact) {
                if (t.alive() && t.stat.guardMost > 0 && !t.stat.kind.equals("trap") && toStructure(x, y, t) <= (long) range * range) {
                    t.flared = true;
                    t.alarmRate = rate;
                    t.alarmSpeed = speed;
                    t.alarmFor = lasts;
                }
                continue;
            }
            if (t.alive() && t.inside > 0 && !t.stat.kind.equals("trap") && toStructure(x, y, t) <= (long) range * range) {
                t.called = true;
                t.alarmRate = Math.max(t.alarmRate, rate);
                t.alarmSpeed = Math.max(t.alarmSpeed, speed);
                t.gate = Math.min(t.gate, 0);
            }
        }
    }

    /** Everybody on foot and on wheels goes to that building, or to that place, and only then looks around again. */
    private boolean rally(Order o) {
        if (tick < rallyAt || outside(o.x, o.y)) {
            return false;
        }
        int goal = targetAt(o.x, o.y);
        boolean anybody = false;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.alive() || u.side != ATTACKER || (exact ? u.stat.plane : u.stat.flies)) {
                continue;
            }
            anybody = true;
            u.runsUntil = record.rallyFor == 0 ? 0 : tick + (u.stat.ultra && record.ultraFor > 0 ? record.ultraFor : record.rallyFor) + record.rallyStays;
            if (u.extra.rallyMends > 0) {
                mendSlowly(u, 1, u.extra.rallyMends, u.extra.rallyMendsFor);
            }
            send(u, goal, o.x, o.y);
        }
        if (anybody) {
            rallyAt = tick + record.rallyPause;
            heard = new BattleEvent(BattleEventKind.RALLY, goal, o.x, o.y, o.x, o.y, 0, 0, "");
        }
        return anybody;
    }

    /** The building at that point, or -1. */
    private int targetAt(int x, int y) {
        int goal = -1;
        long best = (long) UNIT_REACH * UNIT_REACH;
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            long d = toStructure(x, y, s);
            if (s.alive() && !s.stat.kind.equals("trap") && (d < best || (d == best && goal < 0))) {
                best = d;
                goal = i;
            }
        }
        return goal;
    }

    /** It drops whatever it does and goes to that building, or to that place. */
    private void send(Unit u, int goal, int x, int y) {
        u.rallying = true;
        if (u.breaks > 0) { // called away from the wall it had chosen
            grid.choose(u.breaks - 1, -1);
            u.breaks = 0;
        }
        u.targetKind = goal >= 0 && !u.stat.heals ? STRUCTURE : PLACE;
        u.target = goal;
        u.goalX = x;
        u.goalY = y;
        u.way = null;
        u.lost = false;
    }

    private Drone droneOf(int side) {
        for (int i = 0; i < drones.size(); i++) {
            if (drones.get(i).stat.side == side) {
                return drones.get(i);
            }
        }
        return null;
    }

    /** Sends the attacker's drone somewhere; the first time it comes in from the nearest edge. */
    private boolean fly(Order o) {
        Drone d = droneOf(ATTACKER);
        if (d == null || tick < d.readyAt || outside(o.x, o.y) || (d.readyAt > 0 && !d.up)) {
            return false;
        }
        if (!d.up) {
            int edge = record.gridSize * Grid.TILE - 1;
            boolean across = Math.min(o.x, edge - o.x) < Math.min(o.y, edge - o.y);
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

    private void spawn(BattleRecord.UnitStat stat, int side, int slot, int x, int y) {
        Unit u = new Unit();
        u.id = units.size();
        u.stat = stat;
        u.extra = stat.extra == null ? PLAIN : stat.extra;
        u.born = tick;
        u.side = side;
        u.slot = slot;
        u.x = x;
        u.y = y;
        u.hp = stat.hp;
        u.waveIn = stat.waveFirst * 100;
        u.looksIn = exact ? steps(LOOKS_MS) : 0;
        u.wardFull = tick + u.extra.wardEvery * u.extra.wardMost;
        if (u.extra.standardReach > 0) {
            standards.add(u);
        }
        units.add(u);
    }

    private void mendSlowly(Unit u, int which, int share, int lasts) {
        Salve s = new Salve();
        s.from = tick;
        s.lasts = lasts;
        s.share = share;
        u.salves[which] = s;
    }

    /** What a salve gives back in this step. Counted from its beginning, so that nothing is lost to rounding. */
    private void soothe(Unit u) {
        for (int i = 0; i < u.salves.length; i++) {
            Salve s = u.salves[i];
            if (s == null) {
                continue;
            }
            int age = tick - s.from + 1;
            long all = (long) u.stat.hp * s.share / 100;
            u.hp = Math.min(u.stat.hp, u.hp + mended(u, (int) (all * age / s.lasts - all * (age - 1) / s.lasts)));
            u.salves[i] = age >= s.lasts ? null : s;
        }
    }

    /** Others get out of it again and again, as long as not too many of them are on the field. */
    private void letGo(Unit u) {
        BattleRecord.UnitStat stat = u.stat;
        u.waveIn = waited(u.waveIn, 100);
        if (u.waveIn > 0 || !u.alive()) {
            return;
        }
        if (stat.waveReach > 0 && (u.targetKind != STRUCTURE || !structures.get(u.target).alive() || toStructure(u.x, u.y, structures.get(u.target)) > (long) stat.waveReach * stat.waveReach)) {
            return;
        }
        int room = stat.waveMost;
        int gunners = accompanied ? u.extra.escortCount : 0;
        for (int i = 0; i < units.size(); i++) {
            Unit t = units.get(i);
            if (t.from == u.id && t.alive()) {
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
        int roof = stat.flies ? grid.buildingOn(grid.cellAt(x, y)) : -1;
        int door = roof < 0 ? -1 : door(structures.get(roof), x, y);
        if (door >= 0) { // nobody lands on a roof
            x = grid.centreX(door);
            y = grid.centreY(door);
        }
        if (u.side == ATTACKER && stat.flies && !u.unloaded) {
            castNext(record.landingCast, x, y);
            u.unloaded = true;
        }
        for (int i = Math.min(room, stat.wave) - 1; i >= 0; i--) {
            spawn(record.unitStats.get(stat.lets), u.side, -1, inside(x + (i % 3 - 1) * 250), inside(y + (i / 3 % 3 - 1) * 250));
            units.get(units.size() - 1).from = u.id;
        }
        for (; gunners > 0; gunners--) { // they take nobody's place, and one that has fallen comes again with the next wave
            spawn(record.unitStats.get(u.extra.escort), u.side, -1, x, y);
            units.get(units.size() - 1).from = u.id;
            units.get(units.size() - 1).escorts = true;
        }
    }

    /** How much whoever carries a standard, that close, makes of damage (true) or of cover for his own side. */
    private int standard(int side, int x, int y, boolean damage) {
        int best = 0;
        for (int i = 0; i < standards.size(); i++) {
            Unit u = standards.get(i);
            int worth = damage ? u.extra.standardDamage : u.extra.standardCover;
            if (worth > best && u.alive() && u.side == side && squared(x, y, u.x, u.y) <= (long) u.extra.standardReach * u.extra.standardReach) {
                best = worth;
            }
        }
        return best;
    }

    /** Every star that is won during the battle does something for some of the attackers. */
    private void starsRise() {
        int now = stars(percent());
        while (starsWon < now) {
            starsWon++;
            int present = units.size();
            for (int i = 0; i < present; i++) {
                Unit u = units.get(i);
                if (!u.alive() || u.side != ATTACKER) {
                    continue;
                }
                u.starred += u.extra.starDamage;
                u.hp = Math.min(u.stat.hp, u.hp + mended(u, (int) ((long) u.stat.hp * u.extra.starMends / 100)));
                u.dashUntil = u.extra.starDash > 0 ? tick + u.extra.starDashFor : u.dashUntil;
                for (int k = 0; k < u.extra.starCount; k++) {
                    spawn(record.unitStats.get(u.extra.starStat), ATTACKER, -1, inside(u.x + (k - 1) * 250), inside(u.y + 250));
                }
            }
        }
    }

    /** Buildings that look after the defenders around them. */
    private void tend() {
        for (int i = 0; i < tenders.size(); i++) {
            Structure s = tenders.get(i);
            if (!s.alive() || tick < s.lockedUntil || tick % s.stat.tendEvery != 0) {
                continue;
            }
            long reach = (long) s.stat.tendReach * s.stat.tendReach;
            for (int k = 0; k < units.size(); k++) {
                Unit u = units.get(k);
                if (u.alive() && u.side == GUARD && squared(centreX(s), centreY(s), u.x, u.y) <= reach) {
                    u.hp = Math.min(u.stat.hp, u.hp + mended(u, s.stat.tends));
                }
            }
        }
    }

    // ------------------------------------------------------------------ one step

    public void step() {
        if (ended) {
            return;
        }
        events.clear();
        if (watched && heard != null) {
            events.add(heard);
        }
        heard = null;
        pathsThisStep = 0;
        pulseTactics();
        for (int i = 0; i < drones.size(); i++) {
            actDrone(drones.get(i));
        }
        noteFoes();
        for (int i = 0; i < structures.size(); i++) {
            actStructure(structures.get(i));
        }
        tend();
        sendDetachments();
        if (exact) {
            rescue();
            hunters();
        }
        int present = units.size();
        for (int i = 0; i < present; i++) {
            Unit u = units.get(i);
            if (u.alive()) {
                int x = u.x;
                int y = u.y;
                soothe(u);
                if (exact) {
                    act(u);
                } else {
                    actUnit(u);
                }
                if (u.stat.wave > 0 && !flown(u.stat)) {
                    letGo(u);
                }
                u.moves = u.x != x || u.y != y;
                if (!u.moves && u.extra.mends > 0) {
                    u.hp = Math.min(u.stat.hp, u.hp + mending(u.stat.hp, u.extra.mends, tick - u.born));
                }
            }
        }
        land();
        if (record.stellar) {
            starsRise();
        }
        for (int i = patches.size() - 1; i >= 0; i--) {
            if (tick >= patches.get(i).until) {
                patches.remove(i);
            }
        }
        tick++;
        if (exact) {
            comeHome();
            idle = attackCanGoOn() ? 0 : idle + 1;
            ended = tick >= record.maxTicks || (destroyedWeight() == totalWeight && !defended()) || idle > steps(LAST_MS);
        } else {
            ended = tick >= record.maxTicks || destroyedWeight() == totalWeight || !attackCanGoOn();
        }
        rehash();
    }

    private boolean defended() {
        for (int i = 0; i < units.size(); i++) {
            if (units.get(i).alive() && units.get(i).side == GUARD) {
                return true;
            }
        }
        return false;
    }

    /** What everybody who has been chosen would have to take from one blow of each who has chosen him. */
    private void hunters() {
        for (int i = 0; i < units.size(); i++) {
            units.get(i).hunted = 0;
        }
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive() && u.targetKind == UNIT && !u.stat.heals) {
                units.get(u.target).hunted += blowOf(u, units.get(u.target));
            }
        }
    }

    private static int blowOf(Unit u, Unit t) {
        long damage = u.stat.damage;
        for (int i = 0; i + 1 < u.stat.against.length; i += 2) {
            if ((t.stat.traits >> u.stat.against[i] & 1) != 0) {
                damage = damage * u.stat.against[i + 1] / 100;
            }
        }
        return (int) Math.min(MOST_BLOW, damage);
    }

    /** Enough others go for it already. */
    private static boolean enough(Unit t) {
        return (long) t.hunted * 100 >= (long) t.hp * ENOUGH;
    }

    /** Troops of coalitions come from the edge of the map, one after the other. */
    private void rescue() {
        if (!landed || record.rescuers.isEmpty()) {
            return;
        }
        rescueIn--;
        if (rescueIn > 0) {
            return;
        }
        int before = 0;
        for (int i = 0; i < record.rescuers.size(); i++) {
            BattleRecord.GuardGroup g = record.rescuers.get(i);
            before += g.count;
            if (rescued < before) {
                int edge = record.gridSize * Grid.TILE - 1;
                int along = pick(doors, edge);
                int side = pick(doors, 4);
                spawn(record.unitStats.get(g.stat), GUARD, -1, side == 0 ? 0 : side == 1 ? edge : along, side == 2 ? 0 : side == 3 ? edge : along);
                rescued++;
                rescueIn = steps(RESCUE_MS);
                return;
            }
        }
    }

    /** One of so many. */
    private static int pick(Rng rng, int of) {
        return (int) Math.abs(rng.next() % of);
    }

    /** Planes that have been away long enough can be sent again. */
    private void comeHome() {
        for (int i = 0; i < berths.size(); i++) {
            Berth b = berths.get(i);
            if (!b.back && tick >= b.ready) {
                b.back = true;
                armyLeft[b.slot]++;
            }
        }
    }

    private void sendDetachments() {
        for (int i = markers.size() - 1; i >= 0; i--) {
            Marker m = markers.get(i);
            int slot = waitingIn(m.detachment);
            if (slot < 0) {
                markers.remove(i);
                continue;
            }
            armyLeft[slot]--;
            BattleRecord.UnitStat who = record.unitStats.get(record.army.get(slot).stat);
            if (flown(who)) {
                launch(who, slot, m.x, m.y);
            } else {
                spawn(who, ATTACKER, slot, inside(m.x + (m.sent % 5 - 2) * 400), inside(m.y + (m.sent / 5 % 3 - 1) * 400));
            }
            begun = true;
            danger += who.danger;
            landed = landed || !who.flies;
            m.sent++;
        }
    }

    /** Pulses are planned from the start of the tactic, so none is lost to rounding. */
    private void pulseTactics() {
        for (int i = 0; i < active.size(); i++) {
            Active a = active.get(i);
            int age = tick - a.start;
            if (a.stat.stingFor > 0 && age >= 0 && age < a.stat.stingFor) {
                sting(a);
            }
            if (pulses(a.stat, age) == pulses(a.stat, age - 1)) {
                continue;
            }
            if (watched) {
                events.add(new BattleEvent(BattleEventKind.PULSE, -1, a.x, a.y, a.x, a.y, 0, a.stat.radius, a.stat.kind));
            }
            long reach = (long) a.stat.radius * a.stat.radius;
            if (a.stat.kind.equals("damage") || a.stat.kind.equals("lock")) {
                long wide = Math.max(reach, (long) a.stat.wide * a.stat.wide);
                for (int s = 0; s < structures.size(); s++) {
                    Structure t = structures.get(s);
                    long away = toStructure(a.x, a.y, t);
                    if (!t.alive() || t.stat.kind.equals("trap") || away > wide) {
                        continue;
                    }
                    if (a.stat.kind.equals("damage")) {
                        int blow = away > reach ? a.stat.other : a.stat.amount;
                        hurtStructure(t, t.stat.resists && a.stat.resisted > 0 ? (int) ((long) blow * a.stat.resisted / 100) : blow, 0);
                    } else if (!near(t.auras, GUARD).guarded) {
                        t.lockedUntil = Math.max(t.lockedUntil, tick + a.stat.amount);
                    }
                }
                continue;
            }
            boolean disarms = a.stat.kind.equals("disarm");
            if (a.stat.kind.equals("bar") || disarms) {
                for (int s = 0; s < structures.size(); s++) {
                    Structure t = structures.get(s);
                    boolean trap = t.stat.kind.equals("trap");
                    if (!t.alive() || trap != disarms || toStructure(a.x, a.y, t) > reach) {
                        continue;
                    }
                    if (trap && !t.sprung) {
                        t.harmless = true;
                    } else if (!trap && !t.stat.guards.isEmpty() && !near(t.auras, GUARD).guarded) {
                        t.barredUntil = Math.max(t.barredUntil, tick + a.stat.amount);
                    }
                }
                continue;
            }
            if (a.stat.kind.equals("betray")) {
                convert(GUARD, a.x, a.y, a.stat.radius, a.stat.amount, "", a.stat.other, a.stat.pace);
                continue;
            }
            for (int k = 0; k < units.size(); k++) {
                Unit u = units.get(k);
                if (!u.alive() || squared(a.x, a.y, u.x, u.y) > reach) {
                    continue;
                }
                if (a.stat.kind.equals("mend") || a.stat.kind.equals("shelter") || a.stat.kind.equals("rush")) {
                    help(u, a.stat);
                } else if (a.stat.kind.equals("turn")) {
                    if (u.side == GUARD && !u.stat.loyal && u.turnedUntil == 0) {
                        turn(u, a.stat.amount);
                    }
                } else if (u.side == ATTACKER && a.stat.kind.equals("heal")) {
                    u.hp = Math.min(u.stat.hp, u.hp + mended(u, a.stat.amount));
                } else if (u.side == ATTACKER) {
                    u.boost = a.stat.amount * (100 + u.extra.assault) / 100;
                    u.boostUntil = tick + (a.stat.every + 99) / 100;
                }
            }
        }
        for (int i = active.size() - 1; i >= 0; i--) {
            Active a = active.get(i);
            if ((tick - a.start) * 100 >= a.stat.every * a.stat.pulses && tick - a.start >= a.stat.stingFor) {
                active.remove(i);
            }
        }
    }

    /** A little for every defender in the circle. */
    private void sting(Active a) {
        Hit h = new Hit();
        h.side = ATTACKER;
        h.damage = a.stat.stings;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive() && u.side == GUARD && !u.stat.flies && squared(a.x, a.y, u.x, u.y) <= (long) a.stat.radius * a.stat.radius) {
                hurtUnit(u, h);
            }
        }
    }

    /** What a tactic does for one of the attackers. */
    private void help(Unit u, BattleRecord.TacticSlot t) {
        if (u.side != ATTACKER) {
            return;
        }
        if (t.kind.equals("mend")) {
            u.hp = Math.min(u.stat.hp, u.hp + mended(u, (int) ((long) u.stat.hp * t.amount / 1000)));
        } else if (t.kind.equals("shelter")) {
            u.shelter = t.amount;
            u.shelterUntil = tick + t.lasts;
        } else {
            u.rush = (u.stat.ultra && t.ultra > 0 ? t.ultra : u.stat.heavy ? t.low : t.amount) * (100 + u.extra.assault) / 100;
            u.rushRate = t.rate;
            u.rushDamage = t.other;
            u.rushUntil = tick + t.lasts;
        }
    }

    /** So many of that side, the nearest first, fight for the other one from now on. Neither leaders nor those who heal do, and no planes. */
    private int convert(int side, int x, int y, int radius, int most, String only, int damage, int pace) {
        int done = 0;
        while (done < most) {
            Unit best = null;
            long nearest = (long) radius * radius + 1;
            for (int k = 0; k < units.size(); k++) {
                Unit u = units.get(k);
                if (u.alive() && u.side == side && !u.stat.loyal && !u.stat.heals && !u.stat.flies && u.turnedUntil == 0 && among(u.stat, only) && squared(x, y, u.x, u.y) < nearest) {
                    nearest = squared(x, y, u.x, u.y);
                    best = u;
                }
            }
            if (best == null) {
                return done;
            }
            turn(best, Integer.MAX_VALUE - tick);
            best.turnedDamage = damage;
            best.turnedPace = pace;
            done++;
        }
        return done;
    }

    /** How many pulses the first steps of a tactic bring, up to and with the one numbered age. */
    private static int pulses(BattleRecord.TacticSlot stat, int age) {
        return age < 0 ? 0 : Math.min(stat.pulses, age * 100 / stat.every + 1);
    }

    /** It fights for the other side for so many steps. */
    private void turn(Unit u, int steps) {
        u.side = 1 - u.side;
        u.turnedUntil = steps == 0 ? 0 : tick + steps;
        u.rallying = false;
        u.targetKind = NOTHING;
        u.way = null;
        u.lost = false;
        if (watched) {
            events.add(new BattleEvent(BattleEventKind.TURNED, u.id, u.x, u.y, 0, 0, steps, 0, u.stat.type));
        }
    }

    /**
     * One step of waiting. What a step comes too late is kept and shortens the next wait, so everything happens as often
     * as the data say, whatever the length of a step.
     */
    private static int waited(int left, int pace) {
        return Math.max(1 - pace, left - pace);
    }

    /** Since version 9 every time is rounded up to whole steps: what comes too late is lost. Only the guns of buildings keep it. */
    private static int counted(int left, int pace) {
        return Math.max(0, left - pace);
    }

    // ------------------------------------------------------------------ drones

    private BattleRecord.DirectiveStat near(Aura[] auras, int side) {
        Aura a = auras[side];
        return a != null && tick < a.until ? a.by : NONE;
    }

    private void lease(Aura[] auras, Drone d) {
        Aura a = auras[d.stat.side];
        if (a == null) {
            a = new Aura();
            auras[d.stat.side] = a;
        }
        a.by = d.stat.directives.get(d.turn);
        a.which = d.turn;
        a.until = tick + AURA_LASTS;
    }

    private void actDrone(Drone d) {
        if (!d.up) {
            return;
        }
        if (d.house >= 0 && !structures.get(d.house).alive()) { // without its house nobody steers it
            fell(d);
            return;
        }
        if (!d.there) {
            int dx = d.toX - d.x;
            int dy = d.toY - d.y;
            int distance = root((long) dx * dx + (long) dy * dy);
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
        if (d.stat.directives.isEmpty() || (d.stat.side == ATTACKER && !d.there)) {
            return;
        }
        if (d.waits > 0) {
            d.waits--;
            return;
        }
        if (d.beat == 0 && !begins(d)) {
            return;
        }
        BattleRecord.DirectiveStat now = d.stat.directives.get(d.turn);
        if (now.every > 0 && d.left < now.lasts && (now.lasts - d.left) % now.every == 0) {
            betray(d, now);
        }
        d.beat--;
        if (d.beat <= 0) {
            d.beat = AURA_EVERY;
            work(d, now);
        }
        d.left--;
        if (d.left <= 0) { // one after the other, and round again
            d.turn = (d.turn + 1) % d.stat.directives.size();
            d.left = d.stat.directives.get(d.turn).lasts;
            d.waits = d.stat.gap;
            d.beat = 0;
        }
    }

    /** The directive whose turn it is begins, if it can still be done; otherwise the next one that can. */
    private boolean begins(Drone d) {
        int n = d.stat.directives.size();
        if (d.begun.length == 0) {
            d.begun = new int[n];
        }
        if (d.left < d.stat.directives.get(d.turn).lasts) {
            return true; // it has begun already
        }
        for (int i = 0; i < n; i++) {
            BattleRecord.DirectiveStat o = d.stat.directives.get(d.turn);
            if (o.uses == 0 || d.begun[d.turn] < o.uses) {
                d.begun[d.turn]++;
                betray(d, o);
                return true;
            }
            d.turn = (d.turn + 1) % n;
            d.left = d.stat.directives.get(d.turn).lasts;
        }
        return false;
    }

    private void betray(Drone d, BattleRecord.DirectiveStat o) {
        if (o.converts > 0) {
            convert(1 - d.stat.side, d.x, d.y, d.stat.radius, o.converts, o.only, 100 + o.converted, 100);
        }
    }

    private void fell(Drone d) {
        d.up = false;
        if (watched) {
            events.add(new BattleEvent(BattleEventKind.DRONE_DOWN, d.stat.side, d.x, d.y, 0, 0, 0, 0, ""));
        }
    }

    /** One pulse of a directive on everybody it is meant for. */
    private void work(Drone d, BattleRecord.DirectiveStat o) {
        long reach = (long) d.stat.radius * d.stat.radius;
        if (watched) {
            events.add(new BattleEvent(BattleEventKind.PULSE, -1, d.x, d.y, d.x, d.y, 0, d.stat.radius, o.type));
        }
        if (o.on.equals("own") || o.on.equals("foe")) {
            int side = o.on.equals("own") ? d.stat.side : 1 - d.stat.side;
            for (int i = 0; i < units.size(); i++) {
                Unit u = units.get(i);
                if (!u.alive() || u.side != side || !among(u.stat, o.only) || squared(d.x, d.y, u.x, u.y) > reach) {
                    continue;
                }
                if (o.turns == 0) {
                    lease(u.auras, d);
                } else if (!u.stat.loyal && !u.stat.heals && !u.stat.flies && u.turnedUntil == 0) {
                    turn(u, o.turns);
                    return; // one with each pulse, in older records
                }
            }
            return;
        }
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            if (!s.alive() || !meant(s, o.on) || toStructure(d.x, d.y, s) > reach) {
                continue;
            }
            if (o.locks) {
                s.lockedUntil = Math.max(s.lockedUntil, tick + AURA_LASTS);
            }
            if (o.guarded) { // whoever has been silenced already hears it as well
                s.lockedUntil = Math.min(s.lockedUntil, tick);
            }
            s.hp = Math.min(s.stat.hp, s.hp + (int) ((long) s.stat.hp * o.mends / 1000));
            lease(s.auras, d);
        }
    }

    private static boolean among(BattleRecord.UnitStat u, String only) {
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

    private static boolean meant(Structure s, String on) {
        switch (on) {
            case "houses":
                return !s.stat.guards.isEmpty();
            case "traps":
                return s.stat.kind.equals("trap") && !s.sprung;
            case "buildings":
                return !s.stat.kind.equals("trap");
            default:
                return s.stat.type.equals(on);
        }
    }

    /** What so much healing is worth to it now. */
    private int mended(Unit u, int amount) {
        return (int) ((long) amount * (100 + near(u.auras, ATTACKER).heal + near(u.auras, GUARD).heal + u.extra.heal) / 100);
    }

    /** What comes back by itself in the step numbered age. Counted from the beginning, so that nothing is lost to rounding. */
    private int mending(int hp, int share, int age) {
        if (age % record.mendTicks != 0) {
            return 0;
        }
        long often = age / record.mendTicks;
        long each = (long) hp * share;
        return (int) (each * often / 10000 - each * (often - 1) / 10000);
    }

    /** Munitions make some blows from afar count for more. */
    private static boolean far(int x, int y, int toX, int toY) {
        return squared(x, y, toX, toY) >= (long) AFAR * AFAR;
    }

    // ------------------------------------------------------------------ structures

    private void actStructure(Structure s) {
        if (!s.alive()) {
            return;
        }
        if (s.stat.kind.equals("trap")) {
            actTrap(s);
            return;
        }
        if (tick < s.lockedUntil) { // the time that has run until now is not lost
            return;
        }
        BattleRecord.DirectiveStat own = near(s.auras, GUARD);
        BattleRecord.DirectiveStat foe = near(s.auras, ATTACKER);
        if (exact) {
            int pace = Math.max(LEAST_SPEED, 100 + own.rate + foe.rate);
            if (s.stat.guardMost > 0) {
                waves(s, pace);
            }
            if (s.stat.guards.size() > s.stat.endless) {
                once(s, pace);
            }
        } else if (s.inside > 0) {
            sendGuard(s, Math.max(LEAST_SPEED, 100 + own.rate + foe.rate));
        }
        BattleRecord.StructureStat stat = s.stat;
        if (stat.mends > 0) {
            s.hp = Math.min(stat.hp, s.hp + mending(stat.hp, stat.mends, tick));
        }
        if (stat.damage <= 0) {
            return;
        }
        int range = stat.range * Math.max(LEAST_SPEED, 100 + own.reach + foe.reach) / 100;
        if (exact) {
            boolean anew = stat.pulses || stat.threat > 0; // the time of the others runs on and on, whether there is anybody or not
            s.cooldown = anew ? counted(s.cooldown, 100) : waited(s.cooldown, 100);
            s.target = stat.threat > 0 ? crowd(s, range) : nearestAttacker(s, stat.minRange, range);
            if (stat.threat > 0 && !awake(s)) {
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
            s.cooldown = waited(s.cooldown, 100);
            if (s.cooldown > 0) {
                return;
            }
            if (s.target < 0 || !inReach(s, units.get(s.target), range)) {
                s.target = nearestAttacker(s, stat.minRange, range);
            }
            if (s.target < 0 || (stat.threat > 0 && threat(s, range) < stat.threat)) {
                return;
            }
        }
        Unit t = units.get(s.target);
        boolean far = far(centreX(s), centreY(s), t.x, t.y);
        s.cooldown += far ? stat.period * 100 / (100 + stat.farRate) : stat.period;
        int power = own.damage + foe.damage + (far ? stat.farDamage : 0) + (stat.kind.equals("defence") ? standard(GUARD, centreX(s), centreY(s), true) : 0);
        if (stat.surge > 0 && tick >= s.surgeAt) {
            power += stat.surge;
            s.surgeAt = tick + stat.surgeEvery;
        }
        if (stat.pulses && stat.slow > 0 && tick >= s.keptUntil) { // nobody gets away from it quickly
            s.keptUntil = tick + stat.slowFor;
            mire(centreX(s), centreY(s), range, stat.slow, s.keptUntil);
        }
        if (stat.pulses) { // everybody around it at once
            for (int i = 0; i < units.size(); i++) {
                Unit u = units.get(i);
                if (u.side == ATTACKER && canHit(stat.aims, u) && inReach(s, u, range)) {
                    shoot(s, u, power);
                }
            }
            if (watched) {
                events.add(new BattleEvent(BattleEventKind.PULSE, s.index, centreX(s), centreY(s), 0, 0, 0, range, stat.type));
            }
        } else if (stat.splash > 0) {
            blast(s, t.x + scatter.around(stat.scatter), t.y + scatter.around(stat.scatter), -1, power);
        } else {
            shoot(s, t, power);
            if (watched) {
                events.add(new BattleEvent(BattleEventKind.SHOT, s.index, centreX(s), centreY(s), t.x, t.y, stat.flight, 0, stat.type));
            }
        }
    }

    /** A silo wakes up when all who have come are worth enough, and then it never sleeps again. */
    private boolean awake(Structure s) {
        if (!s.called && danger >= s.stat.threat - s.stat.warns) {
            s.called = true;
            if (watched) {
                events.add(new BattleEvent(BattleEventKind.PULSE, s.index, centreX(s), centreY(s), 0, 0, 0, s.stat.size * Grid.TILE, "warning"));
            }
        }
        s.roused = s.roused || danger >= s.stat.threat;
        return s.roused;
    }

    /** Around whom the attackers have the most hitpoints together; -1 if there is nobody. */
    private int crowd(Structure s, int range) {
        int best = -1;
        long most = 0;
        if (s.cooldown > 0) {
            return best; // nobody asks yet
        }
        for (int i = 0; i < foes; i++) {
            Unit u = units.get(foe[i]);
            if (!canHit(s.stat.aims, u) || !inReach(s, u, range)) {
                continue;
            }
            long sum = 0;
            for (int k = 0; k < foes; k++) {
                Unit t = units.get(foe[k]);
                sum += canHit(s.stat.aims, t) && squared(foeX[i], foeY[i], foeX[k], foeY[k]) <= (long) s.stat.splash * s.stat.splash ? t.hp : 0;
            }
            if (sum > most) {
                most = sum;
                best = foe[i];
            }
        }
        return best;
    }

    /** How dangerous those are whom it can reach: a silo keeps its missiles for the many. */
    private int threat(Structure s, int range) {
        int sum = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.side == ATTACKER && canHit(s.stat.aims, u) && inReach(s, u, range)) {
                sum += u.stat.space;
            }
        }
        return sum;
    }

    private void actTrap(Structure s) {
        BattleRecord.StructureStat stat = s.stat;
        if (s.sprung) {
            if (s.luresUntil > 0 && tick >= s.luresUntil) { // the decoy is worn out
                s.hp = 0;
            } else if (s.inside > 0) {
                s.gate = waited(s.gate, 100);
                if (s.gate <= 0) {
                    letOut(s, centreX(s), centreY(s));
                    s.gate += s.stat.guardPeriod;
                }
            } else if (s.armedAt > 0 && tick >= s.armedAt) { // ready again
                s.sprung = false;
                s.armedAt = 0;
                s.group = 0;
                s.inside = stat.guards.isEmpty() ? 0 : stat.guards.get(0).count;
                s.gate = 0;
            }
            return;
        }
        if (tick < s.lockedUntil || s.harmless) {
            return;
        }
        int foe = nearestAttacker(s, 0, stat.range);
        Drone d = stat.downs ? droneOf(ATTACKER) : null;
        boolean caught = d != null && d.up && squared(centreX(s), centreY(s), d.x, d.y) <= (long) stat.range * stat.range;
        if (foe < 0 && !caught) {
            return;
        }
        if (record.disarms && !disarmed.contains(stat.type)) {
            disarmed.add(stat.type);
            s.harmless = true;
            if (watched) {
                events.add(new BattleEvent(BattleEventKind.PULSE, -1, centreX(s), centreY(s), centreX(s), centreY(s), 0, Grid.TILE, "disarm"));
            }
            return;
        }
        s.sprung = true;
        s.armedAt = stat.rearms > 0 ? tick + stat.rearms : 0;
        if (watched) {
            events.add(new BattleEvent(BattleEventKind.SPRUNG, s.index, centreX(s), centreY(s), 0, 0, stat.flight, stat.splash, stat.type));
        }
        if (caught) {
            fell(d);
        }
        if (stat.damage > 0) { // whatever flies is meant for the one who came near, everything else goes off where it lies
            boolean missile = stat.flight > 0 && foe >= 0;
            blast(s, missile ? units.get(foe).x : centreX(s), missile ? units.get(foe).y : centreY(s), missile ? foe : -1, near(s.auras, GUARD).damage);
            if (stat.cone && foe >= 0) {
                hits.get(hits.size() - 1).coneX = units.get(foe).x - centreX(s);
                hits.get(hits.size() - 1).coneY = units.get(foe).y - centreY(s);
            }
        }
        if (stat.slow > 0) {
            mire(centreX(s), centreY(s), stat.splash, stat.slow, tick + stat.slowFor);
            patches.get(patches.size() - 1).dulls = stat.dulls;
        }
        if (stat.alert > 0) {
            callOut(centreX(s), centreY(s), stat.alert, stat.alertRate, stat.alertSpeed, stat.alertFor);
        }
        if (stat.lure > 0) {
            s.luresUntil = tick + stat.lureFor;
            for (int i = 0; i < units.size(); i++) {
                Unit u = units.get(i);
                if (u.alive() && u.side == ATTACKER && !u.stat.flies && !u.stat.heals && squared(centreX(s), centreY(s), u.x, u.y) <= (long) stat.lure * stat.lure) {
                    u.rallying = true; // nothing else counts until the decoy is gone
                    u.targetKind = STRUCTURE;
                    u.target = s.index;
                    u.way = null;
                    u.lost = false;
                }
            }
        }
    }

    private void mire(int x, int y, int radius, int percent, int until) {
        Patch p = new Patch();
        p.x = x;
        p.y = y;
        p.radius = radius;
        p.percent = percent;
        p.until = until;
        patches.add(p);
    }

    /** Since version 9: wave after wave, for as long as there is somebody near. */
    private void waves(Structure s, int pace) {
        BattleRecord.StructureStat stat = s.stat;
        s.gate = counted(s.gate, pace);
        if (tick < s.barredUntil) {
            return;
        }
        if (s.flared) {
            s.flared = false;
            wave(s, true);
        }
        if (s.gate > 0 || nearestAttacker(s, 0, stat.guardRange) < 0) {
            return;
        }
        if (!s.roused) { // they have to arm themselves first
            s.roused = true;
            s.gate = stat.guardFirst;
            return;
        }
        wave(s, false);
        s.gate = stat.guardPeriod;
    }

    private void wave(Structure s, boolean alarmed) {
        int room = s.stat.guardMost;
        for (int i = 0; i < units.size(); i++) {
            room -= units.get(i).house == s.index && units.get(i).alive() ? 1 : 0;
        }
        if (accompanied && room <= 0) { // nobody comes, so nobody comes along
            return;
        }
        for (int i = Math.min(room, Math.max(1, s.stat.guardWave) + (s.waves == 0 ? s.stat.guardFirstMore : 0)); i > 0; i--) {
            comeOut(s, s.stat.guards.get(s.group).stat, alarmed);
            units.get(units.size() - 1).house = s.index;
            s.inside--;
            if (s.inside <= 0) { // and round again
                s.group = (s.group + 1) % s.stat.endless;
                while (s.stat.guards.get(s.group).along) {
                    for (int k = s.stat.guards.get(s.group).count; k > 0; k--) {
                        comeOut(s, s.stat.guards.get(s.group).stat, alarmed);
                    }
                    s.group = (s.group + 1) % s.stat.endless;
                }
                s.inside = s.stat.guards.get(s.group).count;
            }
        }
        for (int i = s.stat.waveCount + (s.waves == 0 ? s.stat.firstCount : 0) - 1; i >= 0; i--) {
            comeOut(s, i < s.stat.waveCount ? s.stat.waveStat : s.stat.firstStat, alarmed);
        }
        s.waves++;
    }

    /** Since version 9: whoever only comes once. Every group has a distance and times of its own. */
    private void once(Structure s, int pace) {
        for (int i = s.stat.endless; i < s.stat.guards.size(); i++) {
            BattleRecord.GuardGroup g = s.stat.guards.get(i);
            if (s.sent[i] >= g.count) {
                continue;
            }
            if (!s.awake[i]) {
                if (nearestAttacker(s, 0, g.reach) < 0) {
                    continue;
                }
                s.awake[i] = true;
                s.wait[i] = g.first;
                if (g.first > 0) {
                    continue;
                }
            }
            s.wait[i] = counted(s.wait[i], pace);
            if (s.wait[i] > 0 || tick < s.barredUntil) {
                continue;
            }
            int many = g.every == 0 ? g.count - s.sent[i] : 1;
            for (int k = 0; k < many; k++) {
                comeOut(s, g.stat, false);
                s.sent[i]++;
            }
            s.wait[i] = g.every;
        }
    }

    /** A defender steps out of a building, wherever there is a free cell beside it. */
    private void comeOut(Structure s, int stat, boolean alarmed) {
        int door = anyDoor(s);
        spawn(record.unitStats.get(stat), GUARD, -1, door < 0 ? centreX(s) : grid.centreX(door), door < 0 ? centreY(s) : grid.centreY(door));
        Unit u = units.get(units.size() - 1);
        u.hp = Math.max(1, u.hp - (int) ((long) u.hp * near(s.auras, ATTACKER).weaken / 100));
        if (alarmed) {
            u.alarmRate = s.alarmRate;
            u.alarmSpeed = s.alarmSpeed;
            u.alarmUntil = tick + s.alarmFor;
        }
    }

    private int anyDoor(Structure s) {
        int free = 0;
        int found = -1;
        for (int round = 0; round < 2; round++) { // first they are counted, then one is taken
            int left = round == 0 ? 0 : pick(doors, free);
            for (int y = s.stat.y - 1; y <= s.stat.y + s.stat.size; y++) {
                for (int x = s.stat.x - 1; x <= s.stat.x + s.stat.size; x++) {
                    if (!grid.open(x, y)) {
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

    private void sendGuard(Structure s, int pace) {
        s.gate = waited(s.gate, pace);
        if (tick < s.barredUntil) {
            return;
        }
        int enemy = s.gate > 0 ? -1 : nearestAttacker(s, 0, s.called ? FAR : s.stat.guardRange);
        if (enemy < 0) {
            return;
        }
        if (!s.roused && !s.called && s.stat.guardFirst > 0) { // they have to arm themselves first
            s.roused = true;
            s.gate = s.stat.guardFirst;
            return;
        }
        s.roused = true;
        int door = door(s, units.get(enemy).x, units.get(enemy).y);
        for (int i = Math.max(1, s.stat.guardWave); i > 0 && s.inside > 0; i--) {
            letOut(s, door < 0 ? centreX(s) : grid.centreX(door), door < 0 ? centreY(s) : grid.centreY(door));
        }
        for (int i = s.stat.waveCount + (s.waves == 0 ? s.stat.firstCount : 0) - 1; i >= 0; i--) {
            spawn(record.unitStats.get(i < s.stat.waveCount ? s.stat.waveStat : s.stat.firstStat), GUARD, -1, door < 0 ? centreX(s) : grid.centreX(door), door < 0 ? centreY(s) : grid.centreY(door));
        }
        s.waves++;
        s.gate += s.stat.guardPeriod;
    }

    private void letOut(Structure s, int x, int y) {
        spawn(record.unitStats.get(s.stat.guards.get(s.group).stat), GUARD, -1, x, y);
        Unit u = units.get(units.size() - 1);
        u.hp = Math.max(1, u.hp - (int) ((long) u.hp * near(s.auras, ATTACKER).weaken / 100));
        u.alarmRate = s.alarmRate;
        u.alarmSpeed = s.alarmSpeed;
        s.inside--;
        if (s.inside == 0) {
            s.group++;
            s.inside = s.group < s.stat.guards.size() ? s.stat.guards.get(s.group).count : 0;
        }
    }

    /** The free cell beside a building that is closest to that point; -1 if there is none. */
    private int door(Structure s, int px, int py) {
        int door = -1;
        long best = Long.MAX_VALUE;
        for (int y = s.stat.y - 1; y <= s.stat.y + s.stat.size; y++) {
            for (int x = s.stat.x - 1; x <= s.stat.x + s.stat.size; x++) {
                if (!grid.open(x, y)) {
                    continue;
                }
                int cell = y * grid.size + x;
                long d = squared(px, py, grid.centreX(cell), grid.centreY(cell));
                if (d < best) {
                    best = d;
                    door = cell;
                }
            }
        }
        return door;
    }

    private void shoot(Structure s, Unit t, int power) {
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
        hits.add(h);
    }

    /** Hits everybody around that point; around whoever it follows, if it follows one. */
    private void blast(Structure s, int x, int y, int follows, int power) {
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
        h.fades = exact && s.stat.threat == 0 && !s.stat.kind.equals("trap"); // a missile and a mine strike everybody alike
        hits.add(h);
        if (watched) {
            events.add(new BattleEvent(BattleEventKind.LOB, s.index, centreX(s), centreY(s), x, y, s.stat.flight, s.stat.splash, s.stat.type));
        }
    }

    private boolean inReach(Structure s, Unit u, int range) {
        long d = squared(centreX(s), centreY(s), u.x, u.y);
        return u.alive() && u.side == ATTACKER && d <= (long) range * range && d >= (long) s.stat.minRange * s.stat.minRange && inSight(s, u, d);
    }

    /** From so far away somebody can take aim at it: there may be a drone that covers it, or it has come this very moment. */
    private boolean inSight(Structure s, Unit u, long squared) {
        long hide = near(u.auras, ATTACKER).hide;
        boolean hidden = hide > 0 && squared > hide * hide || tick < u.born + u.extra.unseen || s.stat.blind && u.stat.sneaks;
        return !hidden || near(s.auras, GUARD).sees;
    }

    /** While the buildings have their turn no attacker moves, falls or changes sides, so one look at them is enough for all. */
    private void noteFoes() {
        if (foe.length < units.size()) {
            foe = new int[units.size() * 2];
            foeX = new int[foe.length];
            foeY = new int[foe.length];
        }
        foes = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive() && u.side == ATTACKER) {
                foe[foes] = i;
                foeX[foes] = u.x;
                foeY[foes] = u.y;
                foes++;
            }
        }
    }

    private int nearestAttacker(Structure s, int min, int max) {
        if (exact && s.stat.farthest) {
            return farthestAttacker(s, min, max);
        }
        long best = (long) max * max;
        long least = (long) min * min;
        boolean trap = s.stat.kind.equals("trap");
        boolean gun = !trap && s.stat.damage > 0;
        int x = centreX(s);
        int y = centreY(s);
        int found = -1;
        for (int i = 0; i < foes; i++) {
            long d = squared(x, y, foeX[i], foeY[i]);
            if (d > best || d < least || (d == best && found >= 0)) {
                continue;
            }
            Unit u = units.get(foe[i]);
            if (canHit(s.stat.aims, u) && !(trap && u.stat.sneaks) && (!gun || inSight(s, u, d)) && (!exact || u.alive())) { // whoever sneaks sets off no trap
                best = d;
                found = foe[i];
            }
        }
        return found;
    }

    private int farthestAttacker(Structure s, int min, int max) {
        long best = (long) min * min - 1;
        int found = -1;
        for (int i = 0; i < foes; i++) {
            long d = squared(centreX(s), centreY(s), foeX[i], foeY[i]);
            Unit u = units.get(foe[i]);
            if (d > best && d <= (long) max * max && u.alive() && canHit(s.stat.aims, u) && inSight(s, u, d)) {
                best = d;
                found = foe[i];
            }
        }
        return found;
    }

    private static boolean canHit(String aims, Unit u) {
        return aims.equals("all") || aims.equals("air") == u.stat.flies;
    }

    // ------------------------------------------------------------------ units

    private void actUnit(Unit u) {
        if (u.turnedUntil > 0 && tick >= u.turnedUntil) {
            turn(u, 0);
        }
        if (u.leavesAt > 0 && tick >= u.leavesAt) {
            u.gone = true;
            return;
        }
        u.cooldown = waited(u.cooldown, paceOf(u));
        if (!targetStands(u)) {
            arrived(u);
            u.way = null;
            u.lost = false;
            chooseTarget(u);
        }
        if (u.targetKind == NOTHING) {
            return;
        }
        if (reaches(u)) {
            u.way = null;
            if (u.targetKind == PLACE) { // here it was called to; in the next step it looks around
                arrived(u);
                u.targetKind = NOTHING;
                return;
            }
            if (!u.stat.stays) {
                unload(u);
            }
            if (!u.gone && !(u.stat.wave > 0 && u.stat.damage == 0)) {
                strike(u, u.targetKind, u.target);
            }
            return;
        }
        if (u.stat.speed == 0) { // it stays where it was put down, and looks who else comes near
            if (tick % REPLAN_AFTER == 0) {
                chooseTarget(u);
            }
            return;
        }
        walk(u, speedOf(u));
    }

    /** Since version 9: find a target, go there, strike until it is gone, look again. Between two blows nobody does anything else, unless a rally calls. */
    private void act(Unit u) {
        if (u.turnedUntil > 0 && tick >= u.turnedUntil) {
            turn(u, 0);
        }
        if (u.leavesAt > 0 && tick >= u.leavesAt) {
            u.gone = true;
            return;
        }
        u.cooldown = counted(u.cooldown, paceOf(u));
        if (u.stat.plane && u.side == ATTACKER) {
            pilot(u);
            return;
        }
        if (u.cooldown > 0 && !u.rallying) {
            return;
        }
        if (u.side == ATTACKER && u.targetKind == STRUCTURE && !u.rallying) {
            lookOut(u);
        }
        if (!stands(u)) {
            arrived(u);
            u.targetKind = NOTHING;
            u.way = null;
            u.lost = false;
            if (tick < u.restsUntil) {
                return;
            }
            search(u);
            if (u.targetKind == NOTHING) {
                u.restsUntil = tick + steps(RESTS_MS);
                return;
            }
        }
        if (reaches(u)) {
            u.way = null;
            if (u.targetKind == PLACE) {
                arrived(u);
                u.targetKind = NOTHING;
                return;
            }
            if (!u.stat.stays) {
                unload(u);
            }
            if (!u.gone && !(u.stat.wave > 0 && u.stat.damage == 0)) {
                strike(u, u.targetKind, u.target);
            }
            return;
        }
        if (u.stat.speed == 0) {
            if (tick % REPLAN_AFTER == 0) {
                search(u);
            }
            return;
        }
        walk(u, speedOf(u));
    }

    /** Some look for defenders every now and then while they work on a building, and some always. */
    private void lookOut(Unit u) {
        int foe = -1;
        if (u.stat.gunRange > 0) {
            foe = nearestGuard(u, u.stat.gunRange, 0);
        } else if (u.stat.looks) {
            u.looksIn--;
            if (u.looksIn <= 0) {
                u.looksIn = steps(LOOKS_MS);
                foe = nearestGuard(u, 2 * rangeOf(u), 0);
            }
        }
        if (foe >= 0) {
            aim(u, foe);
        }
    }

    /** The nearest defender within that distance who does not have enough attackers yet; only with one of these traits, if any are named. */
    private int nearestGuard(Unit u, int within, int traits) {
        long best = (long) within * within + 1;
        int found = -1;
        for (int i = 0; i < units.size(); i++) {
            Unit t = units.get(i);
            if (t.alive() && t.side == GUARD && canHit(u.stat.aims, t) && !enough(t) && (traits == 0 || (t.stat.traits & traits) != 0) && squared(u.x, u.y, t.x, t.y) < best) {
                best = squared(u.x, u.y, t.x, t.y);
                found = i;
            }
        }
        return found;
    }

    private void aim(Unit u, int target) {
        Unit t = units.get(target);
        u.targetKind = UNIT;
        u.target = target;
        u.markX = t.x;
        u.markY = t.y;
        u.fought = false;
        u.way = null;
        u.lost = false;
        if (!u.stat.heals) {
            t.hunted += blowOf(u, t);
        }
    }

    private boolean stands(Unit u) {
        if (u.targetKind != UNIT) {
            return u.targetKind == PLACE || u.targetKind == STRUCTURE && structures.get(u.target).alive();
        }
        Unit t = units.get(u.target);
        if (!t.alive() || (t.side == u.side) != u.stat.heals) {
            return false;
        }
        if (u.side == GUARD && !u.stat.heals) {
            return true; // defenders stay behind whom they have seen
        }
        if (u.stat.heals && t.hp >= t.stat.hp && tick % REPLAN_AFTER == 0 || squared(t.x, t.y, u.markX, u.markY) >= (long) MOVED * MOVED) {
            return false;
        }
        long leash = (long) (rangeOf(u) + UNIT_REACH) * LEASH / 100;
        return !u.fought || squared(u.x, u.y, t.x, t.y) <= leash * leash;
    }

    private void search(Unit u) {
        u.answered = false;
        if (u.stat.heals) {
            patient(u);
        } else if (u.side == GUARD) {
            if (nearestUnit(u, ATTACKER, Long.MAX_VALUE)) {
                aim(u, u.target);
            }
        } else if (u.stat.rams && !u.rammed && behindWalls(u)) {
            u.way = null; // straight to the wall in front of it
        } else if (u.stat.seeks == 0 || !nearestStructure(u, "", u.stat.seeks)) {
            int foe = u.stat.quarry == 0 ? -1 : nearestGuard(u, u.stat.quarryReach, u.stat.quarry);
            if (foe < 0) {
                foe = nearestStructure(u, "", 0) && u.stat.prefer.equals("building") ? -1 : closer(u);
            }
            if (foe >= 0) {
                aim(u, foe);
            }
        }
    }

    /** The nearest defender, if he is nearer than the building it has found; for some the way to him counts half. -1 otherwise. */
    private int closer(Unit u) {
        if (tick < u.shuns) {
            return -1;
        }
        int foe = nearestGuard(u, FAR, 0);
        if (foe < 0 || u.targetKind == NOTHING) {
            return foe;
        }
        long away = squared(u.x, u.y, units.get(foe).x, units.get(foe).y) / (u.stat.prefer.equals("guards") ? 4 : 1);
        return away < toStructure(u.x, u.y, structures.get(u.target)) ? foe : -1;
    }

    /** One of the nearest buildings that has a wall in front of it. */
    private boolean behindWalls(Unit u) {
        long last = -1;
        int before = -1;
        for (int n = 0; n < RAM_LOOKS; n++) {
            long best = Long.MAX_VALUE;
            int found = -1;
            for (int i = 0; i < structures.size(); i++) {
                Structure s = structures.get(i);
                if (!s.alive() || !s.counts()) {
                    continue;
                }
                long d = toStructure(u.x, u.y, s);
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
            int[] way = grid.path(grid.cellAt(u.x, u.y), cellOf(u, structures.get(found)), found, Grid.BREAKS, false, stride(u, false));
            for (int i = 0; way != null && i < way.length; i++) {
                if (grid.wallOn(way[i]) >= 0) {
                    u.targetKind = STRUCTURE;
                    u.target = found;
                    return true;
                }
            }
        }
        return false;
    }

    /** Who needs help most: what he lacks counts, and less so the farther away he is. If nobody does, it stays with whoever is nearest. */
    private void patient(Unit u) {
        long best = 0;
        long nearest = Long.MAX_VALUE;
        int found = -1;
        int beside = -1;
        for (int i = 0; i < units.size(); i++) {
            Unit t = units.get(i);
            if (t == u || !t.alive() || t.side != u.side || t.stat.plane || (tick < u.shuns && i == u.target)) {
                continue;
            }
            long d = squared(u.x, u.y, t.x, t.y);
            long score = (long) WHOLE * WHOLE * (t.stat.hp - t.hp) / t.stat.hp * 5000 / (5000 + d / WHOLE);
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
            aim(u, found);
        }
    }

    /** Somebody has struck this one: it turns on him if it can see him, and whoever stands close to it helps. Archers are the first. */
    private void provoke(Unit u, Unit by) {
        if (u.side != ATTACKER || !by.alive() || by.side == u.side) {
            return;
        }
        boolean busy = u.targetKind == UNIT && !u.stat.heals && units.get(u.target).alive() && units.get(u.target).targetKind == UNIT && units.get(u.target).target == u.id;
        if (!busy && !(u.targetKind == UNIT && u.target == by.id) && answers(u, by) && sees(by.x, by.y, u.x, u.y, -1, false)) {
            aim(u, by.id);
        }
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < units.size(); i++) {
                Unit t = units.get(i);
                if (enough(by)) {
                    return;
                }
                if (t != u && t.alive() && t.side == ATTACKER && !t.answered && t.targetKind != UNIT && t.stat.looks == (round == 0) && squared(u.x, u.y, t.x, t.y) <= (long) HELPS * HELPS && answers(t, by)) {
                    aim(t, by.id);
                    t.answered = true;
                }
            }
        }
    }

    private boolean answers(Unit u, Unit by) {
        return !u.stat.stolid && !u.stat.heals && !u.stat.plane && u.stat.damage > 0 && !u.rallying && canHit(u.stat.aims, by);
    }

    /** Nothing stands between two points but the building that is meant. The own people see through gates. */
    private boolean sees(int fromX, int fromY, int toX, int toY, int goal, boolean own) {
        int here = grid.cellAt(fromX, fromY);
        int parts = root(squared(fromX, fromY, toX, toY)) / 250 + 1;
        for (int i = 1; i <= parts; i++) {
            int cell = grid.cellAt(fromX + (int) ((long) (toX - fromX) * i / parts), fromY + (int) ((long) (toY - fromY) * i / parts));
            int building = grid.buildingOn(cell);
            int wall = grid.wallOn(cell);
            if (cell != here && (building >= 0 && building != goal || wall >= 0 && wall != goal && !(own && grid.gateOn(cell)))) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ planes, since version 9

    /** A plane flies to the building that is nearest to the point it was sent to, does what it carries, and flies on until it has left the map. */
    private void pilot(Unit u) {
        int speed = speedOf(u);
        if (u.leaving) {
            if (u.bombs > 0 && u.cooldown == 0) {
                u.bombs--;
                strike(u, STRUCTURE, u.target);
            }
            moveTowards(u, u.headX, u.headY, speed);
            if (outside(u.x, u.y)) {
                land(u);
            }
            return;
        }
        boolean gone = u.targetKind == NOTHING || !structures.get(u.target).alive();
        if (gone && (u.targetKind == NOTHING || u.stat.strafe > 0) && !nearestTo(u, u.goalX, u.goalY)) {
            depart(u);
            return;
        }
        if (u.past) {
            moveTowards(u, u.headX, u.headY, speed);
            u.past = u.x != u.headX || u.y != u.headY;
            return;
        }
        Structure s = structures.get(u.target);
        long reach = u.stat.bombs > 0 ? BOMBS_FROM : rangeOf(u);
        boolean there = u.stat.bombs > 0 ? squared(u.x, u.y, centreX(s), centreY(s)) <= reach * reach : toStructure(u.x, u.y, s) <= reach * reach;
        if (!there || (u.cooldown > 0 && u.stat.lets < 0)) {
            moveTowards(u, centreX(s), centreY(s), speed);
            return;
        }
        if (u.stat.lets >= 0) {
            drop(u);
            depart(u);
            return;
        }
        if (u.stat.bombs > 0) { // the first of them falls in the next step
            depart(u);
            return;
        }
        strike(u, STRUCTURE, u.target);
        u.runs++;
        if (u.runs >= u.stat.runs) {
            depart(u);
            return;
        }
        head(u, centreX(s), centreY(s), u.stat.strafe);
        u.past = true;
    }

    /** From where it is through that point, and so far beyond. */
    private static void head(Unit u, int x, int y, int beyond) {
        int dx = x - u.x;
        int dy = y - u.y;
        int far = root((long) dx * dx + (long) dy * dy);
        u.headX = far == 0 ? x : x + (int) ((long) dx * beyond / far);
        u.headY = far == 0 ? y - beyond : y + (int) ((long) dy * beyond / far);
    }

    private void depart(Unit u) {
        boolean known = u.targetKind == STRUCTURE;
        head(u, known ? centreX(structures.get(u.target)) : u.goalX, known ? centreY(structures.get(u.target)) : u.goalY, 2 * record.gridSize * Grid.TILE);
        u.leaving = true;
        if (u.readyAt == 0 && u.stat.lets < 0 && u.stat.waveEvery > 0) { // some need longer until they can fly again
            u.readyAt = tick + (u.stat.waveEvery + 99) / 100;
        }
    }

    private boolean nearestTo(Unit u, int x, int y) {
        long best = Long.MAX_VALUE;
        u.targetKind = NOTHING;
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            if (s.alive() && s.counts() && toStructure(x, y, s) < best) {
                best = toStructure(x, y, s);
                u.targetKind = STRUCTURE;
                u.target = i;
            }
        }
        return u.targetKind == STRUCTURE;
    }

    /** Paratroopers get out. How many of them there can be depends on how many planes there still are. */
    private void drop(Unit u) {
        BattleRecord.UnitStat who = record.unitStats.get(u.stat.lets);
        int room = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit t = units.get(i);
            room += t.alive() && t.stat == u.stat ? u.stat.waveMost : t.alive() && t.side == ATTACKER && t.stat == who ? -1 : 0;
        }
        for (int i = 0; i < berths.size(); i++) {
            room += berths.get(i).slot == u.slot ? u.stat.waveMost : 0;
        }
        int x = u.x;
        int y = u.y;
        int door = door(structures.get(u.target), x, y);
        if (door >= 0) { // nobody lands on a roof
            x = grid.centreX(door);
            y = grid.centreY(door);
        }
        castNext(record.landingCast, x, y);
        for (int i = Math.min(room, u.stat.wave) - 1; i >= 0; i--) {
            spawn(who, u.side, -1, inside(x + (i % 3 - 1) * 250), inside(y + (i / 3 % 3 - 1) * 250));
        }
        landed = true;
        u.readyAt = tick + (u.stat.waveEvery + 99) / 100;
    }

    /** It has left the map, and can be sent again with what it has left. */
    private void land(Unit u) {
        u.gone = true;
        if (u.slot < 0) {
            return;
        }
        Berth b = new Berth();
        b.slot = u.slot;
        b.hp = u.hp;
        b.ready = Math.max(tick + steps(LANDS_MS), u.readyAt);
        berths.add(b);
    }

    /** Where a rally has called it to, or nothing is left to do there. */
    private void arrived(Unit u) {
        u.ralliedUntil = u.rallying && record.rallyStays > 0 ? tick + record.rallyStays : u.ralliedUntil;
        u.rallying = false;
    }

    private boolean rallied(Unit u) {
        return u.rallying || tick < u.ralliedUntil;
    }

    private boolean runs(Unit u) {
        return record.rallyFor == 0 ? rallied(u) : tick < u.runsUntil;
    }

    /** It runs to a rally, and hears it better than others. */
    private boolean ultra(Unit u) {
        return u.stat.ultra && record.ultraFor > 0 && tick < u.runsUntil;
    }

    private int hasteOf(Unit u) {
        return tick < u.boostUntil ? u.boost : 0;
    }

    /** How often it strikes, in percent. */
    private int paceOf(Unit u) {
        int driven = rallied(u) || tick < u.boostUntil || tick < u.rushUntil ? u.extra.ralliedRate : 0;
        driven += (ultra(u) ? record.ultraRate : 0) + (tick < u.rushUntil ? u.rushRate : 0) + (tick < u.lastUntil ? u.extra.lastRate : 0) + (!exact || tick < u.alarmUntil ? u.alarmRate : 0);
        int pace = Math.max(LEAST_SPEED, 100 + hasteOf(u) + near(u.auras, ATTACKER).rate + near(u.auras, GUARD).rate + driven);
        return u.turnedPace == 0 ? pace : pace * 100 / u.turnedPace;
    }

    private int speedOf(Unit u) {
        BattleRecord.DirectiveStat a = near(u.auras, ATTACKER);
        BattleRecord.DirectiveStat b = near(u.auras, GUARD);
        int percent = 100 + hasteOf(u) + (runs(u) ? ultra(u) ? record.ultraSpeed : record.rallySpeed : 0) + (tick < u.rushUntil ? u.rush : 0) + (tick < u.born + u.extra.dashFor ? u.extra.dash : 0)
                + (tick < u.dashUntil ? u.extra.starDash : 0) + (!exact || tick < u.alarmUntil ? u.alarmSpeed : 0);
        if (u.stat.steady || a.steady || b.steady) {
            percent += Math.max(0, a.speed) + Math.max(0, b.speed);
        } else {
            percent += a.speed + b.speed - mired(u) - (tick < u.slowedUntil ? u.slowed : 0);
        }
        return u.stat.speed * Math.max(LEAST_SPEED, percent) / 100;
    }

    /** By how many percent the ground holds it back. */
    private int mired(Unit u) {
        int worst = 0;
        for (int i = 0; i < patches.size(); i++) {
            Patch p = patches.get(i);
            if (u.side == ATTACKER && !u.stat.flies && p.percent > worst && squared(p.x, p.y, u.x, u.y) <= (long) p.radius * p.radius) {
                worst = p.percent;
            }
        }
        for (int i = 0; i < holders.size(); i++) {
            Structure s = holders.get(i);
            if (u.side == ATTACKER && !u.stat.flies && s.stat.holds > worst && s.alive() && tick >= s.lockedUntil && squared(centreX(s), centreY(s), u.x, u.y) <= (long) s.stat.holdReach * s.stat.holdReach) {
                worst = s.stat.holds;
            }
        }
        return worst;
    }

    private int rangeOf(Unit u) {
        int own = u.stat.gunRange > 0 && u.targetKind == UNIT ? u.stat.gunRange : u.stat.range;
        int range = own * Math.max(LEAST_SPEED, 100 + near(u.auras, ATTACKER).reach + near(u.auras, GUARD).reach + (rallied(u) ? u.extra.ralliedReach : 0)) / 100;
        range = Math.max(UNIT_REACH, range + near(u.auras, ATTACKER).tiles + near(u.auras, GUARD).tiles + (rallied(u) || runs(u) ? u.extra.ralliedTiles : 0));
        int cap = near(u.auras, GUARD).cap;
        return cap > 0 ? Math.min(range, cap) : range;
    }

    /** Whoever it carries gets out: where it has come to, or where it breaks down. A plane drops them and flies home. */
    private void unload(Unit u) {
        if (u.unloaded || u.stat.cargo < 0) {
            return;
        }
        u.unloaded = true;
        int x = u.x;
        int y = u.y;
        int at = u.stat.leaves ? (u.targetKind == STRUCTURE ? u.target : -1) : u.stat.flies ? grid.buildingOn(grid.cellAt(x, y)) : -1;
        int door = at < 0 ? -1 : door(structures.get(at), x, y);
        if (door >= 0) { // nobody lands on a roof
            x = grid.centreX(door);
            y = grid.centreY(door);
        }
        u.gone = u.stat.leaves;
        if (u.side == ATTACKER && u.stat.leaves) {
            castNext(record.landingCast, x, y);
        }
        for (int i = 0; i < u.stat.cargoCount + u.extra.escortCount; i++) {
            int who = i < u.stat.cargoCount ? u.stat.cargo : u.extra.escort;
            spawn(record.unitStats.get(who), u.side, -1, inside(x + (i % 3 - 1) * 250), inside(y + (i / 3 % 3 - 1) * 250));
        }
    }

    private boolean targetStands(Unit u) {
        if (u.targetKind == STRUCTURE) {
            return structures.get(u.target).alive();
        }
        if (u.targetKind == UNIT) {
            Unit t = units.get(u.target);
            // a supplywagon looks around again as soon as its charge is whole
            return t.alive() && (t.side == u.side) == u.stat.heals && !(u.stat.heals && (t.hp >= t.stat.hp || tick % REPLAN_AFTER == 0));
        }
        return u.targetKind == PLACE;
    }

    private void chooseTarget(Unit u) {
        u.targetKind = NOTHING;
        if (u.stat.heals) {
            chooseWounded(u);
            return;
        }
        if (u.side == GUARD) {
            nearestUnit(u, ATTACKER, Long.MAX_VALUE);
            return;
        }
        if (u.stat.seeks != 0 && nearestStructure(u, "", u.stat.seeks)) {
            return;
        }
        if (u.stat.prefer.equals("any") && tick >= u.shuns && nearestUnit(u, GUARD, (long) GUARD_NOTICE * GUARD_NOTICE)) {
            return;
        }
        if (!u.stat.prefer.equals("any") && nearestStructure(u, u.stat.prefer, 0)) {
            return;
        }
        nearestStructure(u, "", 0);
    }

    private void chooseWounded(Unit u) {
        long bestShare = 1000;
        long bestDistance = Long.MAX_VALUE;
        for (int i = 0; i < units.size(); i++) {
            Unit t = units.get(i);
            if (!t.alive() || t.side != u.side || t.stat.heals) {
                continue;
            }
            long share = 1000L * t.hp / t.stat.hp;
            long d = squared(u.x, u.y, t.x, t.y);
            if (share < bestShare || (share == bestShare && d < bestDistance)) {
                bestShare = share;
                bestDistance = d;
                u.targetKind = UNIT;
                u.target = i;
            }
        }
    }

    private boolean nearestUnit(Unit u, int side, long within) {
        long best = within;
        boolean found = false;
        for (int i = 0; i < units.size(); i++) {
            Unit t = units.get(i);
            if (!t.alive() || t.side != side || !canHit(u.stat.aims, t) || (flown(t.stat) && !u.stat.flies)) { // nobody on the ground can take aim at a plane
                continue;
            }
            long d = squared(u.x, u.y, t.x, t.y);
            if (d < best) {
                best = d;
                found = true;
                u.targetKind = UNIT;
                u.target = i;
            }
        }
        return found;
    }

    /** Of that kind and with one of these traits, if anything is said about them. */
    private boolean nearestStructure(Unit u, String kind, int traits) {
        long best = Long.MAX_VALUE;
        boolean found = false;
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            if (!s.alive() || !s.counts() || (!kind.isEmpty() && !s.stat.kind.equals(kind)) || (traits != 0 && (s.stat.traits & traits) == 0)) {
                continue;
            }
            long d = toStructure(u.x, u.y, s);
            if (d < best) {
                best = d;
                found = true;
                u.targetKind = STRUCTURE;
                u.target = i;
            }
        }
        return found;
    }

    private boolean reaches(Unit u) {
        long reach = rangeOf(u);
        if (u.targetKind == STRUCTURE) {
            Structure s = structures.get(u.target);
            return toStructure(u.x, u.y, s) <= reach * reach && (!exact || !u.stat.sighted || sees(u.x, u.y, nearestX(u.x, u.y, s), nearestY(u.x, u.y, s), u.target, u.side == GUARD));
        }
        if (u.targetKind == PLACE) {
            reach = u.stat.heals ? Math.max(NEAR, reach) : NEAR;
            return squared(u.x, u.y, u.goalX, u.goalY) <= reach * reach;
        }
        Unit t = units.get(u.target);
        int hide = u.side == GUARD ? near(t.auras, ATTACKER).hide : 0;
        reach = (hide > 0 ? Math.min(reach, hide) : reach) + UNIT_REACH;
        return squared(u.x, u.y, t.x, t.y) <= reach * reach && (!exact || !u.stat.sighted || sees(u.x, u.y, t.x, t.y, -1, u.side == GUARD));
    }

    private void strike(Unit u, int kind, int target) {
        if (u.cooldown > 0 || (u.stat.heals && kind == STRUCTURE)) { // a supplywagon waits until others have opened the wall
            return;
        }
        if (u.stat.heals && units.get(target).hp >= units.get(target).stat.hp) {
            return;
        }
        boolean falls = exact && u.stat.bombs > 0; // straight down
        int toX = falls ? u.x : kind == STRUCTURE ? nearestX(u.x, u.y, structures.get(target)) : units.get(target).x;
        int toY = falls ? u.y : kind == STRUCTURE ? nearestY(u.x, u.y, structures.get(target)) : units.get(target).y;
        boolean far = far(u.x, u.y, toX, toY);
        int more = Math.min(MOST_FURY, (tick - u.born) / record.furyTicks * u.extra.fury) / 10 + (far ? u.extra.farDamage : 0) + (rallied(u) ? u.extra.ralliedDamage : 0)
                + (kind == UNIT && !units.get(target).stat.flies ? u.extra.hunts : 0)
                + (ultra(u) ? record.ultraDamage : 0) + (tick < u.lastUntil ? u.extra.lastDamage : 0) + u.starred + (u.grudge + u.prize + pack(u)) / 10 + standard(u.side, u.x, u.y, true);
        boolean gun = exact && u.stat.gunRange > 0 && kind == UNIT;
        int period = gun ? u.stat.gunPeriod : u.stat.period;
        u.cooldown += Math.max(far ? period * 100 / (100 + u.extra.farRate) : period, near(u.auras, GUARD).least * paceOf(u) / 100);
        Hit h = new Hit();
        h.due = tick + (gun ? 1 : u.stat.flight);
        h.side = u.side;
        h.source = u.id;
        h.targetKind = kind;
        h.target = target;
        h.damage = u.stat.heals ? -(int) ((long) u.stat.damage * (100 + more) / 100) : u.stat.damage;
        h.power = near(u.auras, ATTACKER).damage + near(u.auras, GUARD).damage + more + (tick < u.rushUntil ? u.rushDamage : 0) + (u.turnedDamage == 0 ? 0 : u.turnedDamage - 100);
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
            h.power -= dulled(u);
            u.fought = true;
            u.rammed = u.rammed || kind == STRUCTURE && structures.get(target).stat.kind.equals("wall");
            if (u.stat.heals) { // and then it looks who else needs it
                u.targetKind = NOTHING;
            }
        }
        hits.add(h);
        if (watched) {
            events.add(new BattleEvent(BattleEventKind.STRIKE, u.id, u.x, u.y, toX, toY, u.stat.flight, 0, u.stat.type));
        }
    }

    /** By how many percent the irons it stands on make its blows weaker. */
    private int dulled(Unit u) {
        int worst = 0;
        for (int i = 0; i < patches.size(); i++) {
            Patch p = patches.get(i);
            if (u.side == ATTACKER && !u.stat.flies && p.dulls > worst && squared(p.x, p.y, u.x, u.y) <= (long) p.radius * p.radius) {
                worst = p.dulls;
            }
        }
        return worst;
    }

    /** Tenths of a percent more damage for the others who fight beside it. */
    private int pack(Unit u) {
        if (u.extra.pack == 0) {
            return 0;
        }
        int more = 0;
        for (int i = 0; i < units.size() && more < u.extra.packMost; i++) {
            Unit t = units.get(i);
            more += t != u && t.alive() && t.side == u.side && squared(u.x, u.y, t.x, t.y) <= (long) u.extra.packReach * u.extra.packReach ? u.extra.pack : 0;
        }
        return Math.min(more, u.extra.packMost);
    }

    /**
     * How much it would rather go around a wall than through it, for Grid.path: its speed in thousandths of a tile a second, times the square of what weighs the
     * distance for it.
     */
    private int stride(Unit u, boolean slips) {
        if (record.wallMost == 0 || slips) {
            return 0;
        }
        int weighs = u.stat.range > AT_HAND ? record.wallRanged : record.wallMelee;
        return u.stat.rams ? Grid.RAM : Math.max(Grid.RAM + 1, u.stat.speed * 1000 / record.tickMs * weighs * weighs);
    }

    /** The first wall on its way is the one it has chosen. Whoever heals breaks none. */
    private void choose(Unit u) {
        for (int i = 0; i < u.way.length; i++) {
            int wall = grid.wallOn(u.way[i]);
            if (wall >= 0) {
                if (u.breaks != wall + 1) {
                    u.breaks = wall + 1;
                    grid.choose(wall, 1);
                }
                return;
            }
        }
    }

    private void walk(Unit u, int speed) {
        if (u.stat.flies) { // no walls and no ways up there
            if (u.targetKind == STRUCTURE) {
                Structure s = structures.get(u.target);
                moveTowards(u, nearestX(u.x, u.y, s), nearestY(u.x, u.y, s), speed);
            } else if (u.targetKind == PLACE) {
                moveTowards(u, u.goalX, u.goalY, speed);
            } else {
                moveTowards(u, units.get(u.target).x, units.get(u.target).y, speed);
            }
            return;
        }
        boolean slips = u.side == GUARD || u.stat.sneaks && !exact;
        int manner = !exact ? (slips ? Grid.CLIMBS : Grid.BREAKS) : slips ? Grid.GATES : u.stat.sneaks ? Grid.SLIPS : Grid.BREAKS;
        int goalStructure = u.targetKind == UNIT ? -1 : u.target;
        int here = grid.cellAt(u.x, u.y);
        int goal;
        if (u.targetKind == STRUCTURE) {
            goal = cellOf(u, structures.get(goalStructure));
        } else if (u.targetKind == PLACE) {
            goal = grid.cellAt(u.goalX, u.goalY);
        } else { // a plane may be above a building: whoever aims at it goes as near as he has to
            goal = grid.cellAt(units.get(u.target).x, units.get(u.target).y);
            goalStructure = grid.buildingOn(goal);
        }
        if (u.lost && u.wayRevision == gridRevision && tick - u.wayTick < (exact ? steps(RESTS_MS) : LOST_FOR)) {
            return;
        }
        if (exact && u.lost && u.side == GUARD) { // perhaps there is somebody else by now
            u.targetKind = NOTHING;
            u.lost = false;
            return;
        }
        boolean stale = u.way == null || (record.simVersion < BattleRecord.KEEPS_WAY && u.wayRevision != gridRevision)
                || (u.targetKind == UNIT && goal != u.wayGoal && tick - u.wayTick >= REPLAN_AFTER);
        if (stale) {
            // whoever has an old way can go on with it: half of the searches are kept for those who stand without one
            if (pathsThisStep < (u.way == null ? PATHS_PER_STEP : PATHS_PER_STEP / 2)) {
                pathsThisStep++;
                int stride = stride(u, slips);
                u.way = grid.path(here, goal, goalStructure, manner, false, stride);
                if (exact && u.way != null) {
                    sway(u, 0);
                    if (u.stat.heals && !u.rallying && walled(u)) { // it breaks no walls: somebody else, then
                        u.targetKind = NOTHING;
                        u.shuns = tick + steps(RESTS_MS);
                        u.way = null;
                        return;
                    }
                }
                if (stride > 0 && u.way != null && !u.stat.heals) {
                    choose(u);
                }
                u.wayAt = 0;
                u.wayGoal = goal;
                u.wayRevision = gridRevision;
                u.wayTick = tick;
                u.lost = u.way == null;
                if (u.lost && u.side == ATTACKER && !u.stat.heals) {
                    clearTheWay(u, here, goal, goalStructure);
                }
            }
            if (u.way == null) {
                return; // no turn yet, or no way
            }
        }
        while (speed > 0) {
            if (u.wayAt >= u.way.length) {
                if (u.targetKind == UNIT) { // same cell or the target moved on: close in directly
                    Unit t = units.get(u.target);
                    moveTowards(u, t.x, t.y, speed);
                } else if (u.targetKind == PLACE) {
                    moveTowards(u, u.goalX, u.goalY, speed);
                }
                return;
            }
            int cell = u.way[u.wayAt];
            int wall = slips || (manner == Grid.SLIPS && grid.gateOn(cell)) ? -1 : grid.wallOn(cell);
            if (wall >= 0) {
                long reach = rangeOf(u);
                if (toStructure(u.x, u.y, structures.get(wall)) <= reach * reach) {
                    strike(u, STRUCTURE, wall);
                    return;
                }
                int own = grid.cellAt(u.x, u.y);
                moveTowards(u, grid.centreX(own), grid.centreY(own), speed);
                return;
            }
            int x = grid.centreX(cell) + u.swayX;
            int y = grid.centreY(cell) + u.swayY;
            speed = moveTowards(u, x, y, speed);
            if (speed > 0 || (u.x == x && u.y == y)) {
                u.wayAt++;
                if (exact) {
                    sway(u, u.wayAt);
                }
            }
        }
    }

    /** By how much the next point of its way is moved. The last one stays where it is, and so does one beside a wall. */
    private void sway(Unit u, int at) {
        boolean inner = at < u.way.length - 1 && grid.wallOn(u.way[at]) < 0 && grid.wallOn(u.way[at + 1]) < 0;
        u.swayX = inner ? sways.around(SWAY) : 0;
        u.swayY = inner ? sways.around(SWAY) : 0;
    }

    private boolean walled(Unit u) {
        for (int i = 0; i < u.way.length; i++) {
            if (grid.wallOn(u.way[i]) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** The cell of a building that is nearest to it. */
    private int cellOf(Unit u, Structure s) {
        int here = grid.cellAt(u.x, u.y);
        int cx = Math.min(s.stat.x + s.stat.size - 1, Math.max(s.stat.x, here % grid.size));
        int cy = Math.min(s.stat.y + s.stat.size - 1, Math.max(s.stat.y, here / grid.size));
        if (s.stat.court != 0) { // not into its court, but to its stones
            int part = part(u.x, u.y, s);
            cx = s.stat.x + part % s.stat.size;
            cy = s.stat.y + part / s.stat.size;
        }
        return cy * grid.size + cx;
    }

    /** There is no way to its target: the building that is in the way comes first. A guard nobody can reach is left alone for a while. */
    private void clearTheWay(Unit u, int here, int goal, int goalStructure) {
        u.rallying = false;
        if (u.targetKind != STRUCTURE) {
            u.targetKind = NOTHING;
            u.shuns = tick + LOST_FOR;
            return;
        }
        int[] through = grid.path(here, goal, goalStructure, Grid.BREAKS, true, stride(u, false));
        for (int i = 0; through != null && i < through.length; i++) {
            int building = grid.buildingOn(through[i]);
            if (building >= 0 && building != goalStructure) {
                u.target = building;
                u.lost = false;
                return;
            }
        }
    }

    /** Moves and returns what is left of the speed once the point is reached. */
    private static int moveTowards(Unit u, int x, int y, int speed) {
        int dx = x - u.x;
        int dy = y - u.y;
        int distance = root((long) dx * dx + (long) dy * dy);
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

    /** Hits land in the order in which they were thrown, never in an order the engine chooses. */
    private void land() {
        int kept = 0;
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            if (h.due > tick) {
                hits.set(kept++, h);
            } else {
                landOne(h);
            }
        }
        for (int tail = hits.size() - 1; tail >= kept; tail--) {
            hits.remove(tail);
        }
    }

    private void landOne(Hit h) {
        if (exact && h.splash > 0) {
            burst(h);
            return;
        }
        if (h.follows && structures.get(h.from).alive()) { // whoever it aims at by now
            Structure s = structures.get(h.from);
            if (s.target < 0 || !units.get(s.target).alive()) {
                s.target = nearestAttacker(s, s.stat.minRange, s.stat.range);
            }
            if (s.target < 0) {
                return;
            }
            h.target = s.target;
        }
        if (h.splash > 0) {
            if (h.targetKind == UNIT) {
                h.x = units.get(h.target).x;
                h.y = units.get(h.target).y;
            }
            if (watched) {
                events.add(new BattleEvent(BattleEventKind.BURST, h.source, h.x, h.y, h.x, h.y, 0, h.splash, ""));
            }
            long reach = (long) h.splash * h.splash;
            if (h.side == ATTACKER) {
                for (int i = 0; i < structures.size(); i++) {
                    Structure s = structures.get(i);
                    if (s.alive() && !s.stat.kind.equals("trap") && toStructure(h.x, h.y, s) <= reach) {
                        hitStructure(s, h);
                    }
                }
            }
            int present = units.size(); // whoever gets out of a broken carrier is not hit by the same blow
            for (int i = 0; i < present; i++) {
                Unit u = units.get(i);
                if (u.alive() && u.side != h.side && canHit(h.aims, u) && squared(h.x, h.y, u.x, u.y) <= reach) {
                    hurtUnit(u, h);
                }
            }
        } else if (h.targetKind == STRUCTURE) {
            Structure s = structures.get(h.target);
            if (s.alive()) {
                hitStructure(s, h);
                scatter(h, h.x, h.y);
            }
        } else if (h.targetKind == UNIT && units.get(h.target).alive()) {
            Unit u = units.get(h.target);
            int x = u.x;
            int y = u.y;
            hurtUnit(u, h);
            scatter(h, x, y);
            if (h.near > 0) {
                around(h, x, y);
            }
        }
    }

    /** Since version 9: a blow that bursts, or help that reaches more than one. */
    private void burst(Hit h) {
        if (h.targetKind == UNIT) {
            h.x = units.get(h.target).x;
            h.y = units.get(h.target).y;
        }
        boolean helps = h.damage < 0;
        if (watched && !helps) {
            events.add(new BattleEvent(BattleEventKind.BURST, h.source, h.x, h.y, h.x, h.y, 0, h.splash, ""));
        }
        long reach = (long) h.splash * h.splash;
        for (int i = 0; h.side == ATTACKER && !helps && i < structures.size(); i++) {
            Structure s = structures.get(i);
            long d = toStructure(h.x, h.y, s);
            if (s.alive() && !s.stat.kind.equals("trap") && d <= reach && shared(h, d, STRUCTURE, i)) {
                hitStructure(s, h);
            }
        }
        int present = units.size(); // whoever gets out of a broken carrier is not hit by the same blow
        for (int i = 0; i < present; i++) {
            Unit u = units.get(i);
            long d = squared(h.x, h.y, u.x, u.y);
            boolean meant = helps ? u.side == h.side && u.hp < u.stat.hp && i != h.source : u.side != h.side && canHit(h.aims, u);
            if (u.alive() && meant && d <= reach && ahead(h, u) && shared(h, d, UNIT, i)) {
                hurtUnit(u, h);
            }
        }
    }

    /** What gets to somebody so far away; false if it is nothing. */
    private static boolean shared(Hit h, long squared, int kind, int index) {
        h.share = h.fades ? WHOLE - (int) ((long) WHOLE * root(squared) / h.splash) : WHOLE;
        if (h.halves && (h.mainKind != kind || h.main != index)) {
            h.share /= 2;
        }
        return h.share > 0;
    }

    /** Within the quarter of the circle, if it only goes one way. */
    private static boolean ahead(Hit h, Unit u) {
        if (h.coneX == 0 && h.coneY == 0) {
            return true;
        }
        long dx = u.x - h.x;
        long dy = u.y - h.y;
        long along = dx * h.coneX + dy * h.coneY;
        long aside = dx * h.coneY - dy * h.coneX;
        return along >= 0 && Math.abs(aside) <= along;
    }

    /** What is left of a blow, rounded only once and at the very end: up for somebody, down for a building. */
    private static int worth(Hit h, int traits, int percent, int least, boolean up) {
        long top = (long) h.damage * Math.max(least, 100 + percent);
        long parts = 100;
        for (int i = 0; i + 1 < h.against.length; i += 2) {
            if ((traits >> h.against[i] & 1) != 0) {
                top *= h.against[i + 1];
                parts *= 100;
            }
        }
        if (h.share != WHOLE) {
            top *= h.share;
            parts *= WHOLE;
        }
        return (int) Math.min(MOST_BLOW, (up ? top + parts - 1 : top) / parts);
    }

    /** A shot of a building whose shots also burst: the one it was meant for has had all of it, all others get less the farther away they stand. */
    private void around(Hit h, int x, int y) {
        Hit part = new Hit();
        part.side = h.side;
        part.from = h.from;
        part.damage = h.damage;
        part.power = h.power;
        part.splash = h.near;
        part.fades = true;
        String aims = structures.get(h.from).stat.aims;
        int present = units.size(); // whoever gets out of a broken carrier is not hit by the same blow
        for (int i = 0; i < present; i++) {
            Unit u = units.get(i);
            long d = squared(x, y, u.x, u.y);
            if (i != h.target && u.alive() && u.side != h.side && canHit(aims, u) && d <= (long) h.near * h.near && shared(part, d, UNIT, i)) {
                hurtUnit(u, part);
            }
        }
    }

    /** Part of the blow also hits whoever is close to the one it was meant for. */
    private void scatter(Hit h, int x, int y) {
        if (h.extra.burst == 0) {
            return;
        }
        Hit part = new Hit();
        part.side = h.side;
        part.source = h.source;
        part.damage = (int) ((long) h.damage * h.extra.burst / 100);
        part.power = h.power;
        part.pricked = true;
        part.bonusKind = h.bonusKind;
        part.bonusPercent = h.bonusPercent;
        part.against = h.against;
        part.extra = h.extra;
        part.share = h.share;
        long reach = (long) h.extra.burstReach * h.extra.burstReach;
        for (int i = 0; h.side == ATTACKER && i < structures.size(); i++) {
            Structure s = structures.get(i);
            if (s.alive() && !s.stat.kind.equals("trap") && !(h.targetKind == STRUCTURE && h.target == i) && toStructure(x, y, s) <= reach) {
                hitStructure(s, part);
            }
        }
        String aims = units.get(h.source).stat.aims;
        int present = units.size();
        for (int i = 0; i < present; i++) {
            Unit u = units.get(i);
            if (u.alive() && u.side != h.side && !(h.targetKind == UNIT && h.target == i) && canHit(aims, u) && squared(x, y, u.x, u.y) <= reach) {
                hurtUnit(u, part);
            }
        }
    }

    /** What is left of a blow: whatever strengthens it and whatever covers against it is one sum. */
    private static int dealt(int damage, int percent, int least) {
        return (int) ((long) damage * Math.max(least, 100 + percent) / 100);
    }

    /** What a blow counts against somebody with these traits: every pair that fits multiplies it. */
    private static int against(Hit h, int traits) {
        long damage = h.damage;
        for (int i = 0; i + 1 < h.against.length; i += 2) {
            if ((traits >> h.against[i] & 1) != 0) {
                damage = damage * h.against[i + 1] / 100;
            }
        }
        return (int) Math.max(-MOST_BLOW, Math.min(MOST_BLOW, damage));
    }

    private void hitStructure(Structure s, Hit h) {
        int damage = s.stat.kind.equals(h.bonusKind) ? (int) ((long) h.damage * h.bonusPercent / 100) : against(h, s.stat.traits);
        int cover = h.source < 0 ? 0 : units.get(h.source).stat.flies ? s.stat.coverPlanes : s.stat.coverGround;
        int power = h.power + (s.stat.kind.equals("defence") ? h.extra.breach : 0) - cover - (s.stat.kind.equals("defence") ? standard(GUARD, centreX(s), centreY(s), false) : 0);
        if (exact) {
            lose(s, worth(h, s.stat.traits, power + (tick < s.markedUntil ? s.marked : 0) - s.stat.cover, LEAST_BLOW, false));
        } else {
            hurtStructure(s, damage, power);
        }
        if (s.hp == 0 && h.source >= 0 && s.stat.kind.equals("defence")) {
            reward(units.get(h.source), h.extra.prizeGuns);
        }
        if (h.marks > 0) {
            s.marked = h.marks;
            s.markedUntil = tick + record.markTicks;
        }
        if (s.stat.kind.equals("wall") && h.source >= 0 && !h.pricked) {
            h.pricked = true;
            Unit u = units.get(h.source);
            int thorns = near(u.auras, GUARD).thorns;
            if (thorns > 0 && u.alive() && !u.stat.flies) {
                Hit back = new Hit();
                back.side = GUARD;
                back.source = -1;
                back.damage = (int) ((long) dealt(damage, h.power, LEAST_BLOW) * thorns / 100);
                hurtUnit(u, back);
            }
        }
    }

    /** It has brought somebody or something down. */
    private static void reward(Unit u, int prize) {
        u.prize = Math.min(u.extra.prizeMost, u.prize + prize);
    }

    private void hurtStructure(Structure s, int damage, int power) {
        lose(s, dealt(damage, power + (tick < s.markedUntil ? s.marked : 0) - s.stat.cover, LEAST_BLOW));
    }

    private void lose(Structure s, int damage) {
        int lost = Math.min(damage, s.hp);
        for (int k = 0; exact && k < 3; k++) { // every blow takes its part out of it at once, rounded up
            s.taken[k] = Math.min(s.stat.loot[k], s.taken[k] + (s.stat.loot[k] * lost + s.stat.hp - 1) / s.stat.hp);
        }
        s.hp = Math.max(0, s.hp - damage);
        if (watched) {
            events.add(new BattleEvent(s.hp == 0 ? BattleEventKind.STRUCTURE_DOWN : BattleEventKind.STRUCTURE_HIT, s.index, centreX(s), centreY(s), 0, 0, 0, damage, s.stat.type));
        }
        if (s.hp > 0 || s.stat.kind.equals("trap")) {
            return;
        }
        grid.clear(s.stat.x, s.stat.y, s.stat.size, s.index);
        gridRevision++;
        if (exact) {
            afterFall(s);
        }
        if (s.stat.tower) {
            castNext(record.towerCast, centreX(s), centreY(s));
        }
        if (record.wallAlert > 0 && !wallFell && s.stat.kind.equals("wall")) {
            wallFell = true;
            callOut(centreX(s), centreY(s), record.wallAlert, 0, 0, 0);
        }
        for (int i = 0; i < s.stat.avengers.size(); i++) {
            BattleRecord.GuardGroup g = s.stat.avengers.get(i);
            for (int k = 0; k < g.count; k++) {
                spawn(record.unitStats.get(g.stat), GUARD, -1, inside(centreX(s) + (k % 5 - 2) * 400), inside(centreY(s) + (k / 5 % 3 - 1) * 400));
            }
        }
        if (s.counts() && tick < record.quickTicks) {
            quickFall = true;
        }
        if (s.stat.slow > 0 && s.stat.slowFor == 0) { // its rubble lies in the way until the end
            mire(centreX(s), centreY(s), s.stat.size * Grid.TILE / 2 + 700, s.stat.slow, Integer.MAX_VALUE);
        }
    }

    /** Whoever worked on a wall looks for something new, and generals who are still in a Castle come out. */
    private void afterFall(Structure s) {
        for (int i = 0; s.stat.kind.equals("wall") && i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.breaks == s.index + 1) {
                u.breaks = 0;
                u.way = null;
                u.targetKind = u.rallying ? u.targetKind : NOTHING;
            }
        }
        for (int i = s.stat.endless; i < s.stat.guards.size(); i++) {
            BattleRecord.GuardGroup g = s.stat.guards.get(i);
            while (g.role.equals("general") && s.sent[i] < g.count) {
                comeOut(s, g.stat, false);
                s.sent[i]++;
            }
        }
    }

    /** By how many percent this blow hurts it less. */
    private int covered(Unit u, Hit h) {
        BattleRecord.ExtraStat e = u.extra;
        int cover = (h.source >= 0 ? u.stat.coverUnits : u.stat.coverGuns) + e.cover + (u.moves ? e.coverMoving : e.coverStill) + (tick < u.born + e.safe ? PROTECTED : 0) + (tick < u.shelterUntil ? u.shelter : 0)
                + (ultra(u) ? record.ultraCover : 0) + standard(u.side, u.x, u.y, false);
        if (h.source >= 0) {
            return cover + (units.get(h.source).stat.flies ? e.coverPlanes : e.coverGround);
        }
        if (h.from < 0) {
            return cover;
        }
        BattleRecord.StructureStat by = structures.get(h.from).stat;
        boolean tower = by.type.equals("tower") || by.type.equals("ballistatower") || by.type.equals("snipertower");
        return cover + (by.kind.equals("trap") ? e.coverTraps : 0) + (by.type.equals("sambattery") ? e.coverSam : 0) + (by.type.equals("airdefense") ? e.coverAir : 0)
                + (tower ? e.coverTowers : 0);
    }

    private void hurtUnit(Unit u, Hit h) {
        int blow = against(h, u.stat.traits);
        if (blow > 0 && u.extra.wardEvery > 0 && Math.max(tick, u.wardFull) + u.extra.wardEvery <= tick + u.extra.wardEvery * u.extra.wardMost) {
            u.wardFull = Math.max(tick, u.wardFull) + u.extra.wardEvery; // this one does nothing
            return;
        }
        int damage;
        if (exact && h.damage > 0) {
            damage = worth(h, u.stat.traits, h.power - covered(u, h), ultra(u) ? LEAST_ULTRA : LEAST_BLOW, true);
        } else {
            damage = blow > 0 ? dealt(blow, h.power - covered(u, h), ultra(u) ? LEAST_ULTRA : LEAST_BLOW) : -mended(u, -(exact ? (int) ((long) blow * h.share / WHOLE) : blow));
        }
        u.hp = Math.min(u.stat.hp, Math.max(0, u.hp - damage));
        if (u.extra.breath > 0 && !u.breathed && u.hp > 0 && u.hp * 2 < u.stat.hp) {
            u.breathed = true;
            u.hp = Math.min(u.stat.hp, u.hp + (int) ((long) u.stat.hp * u.extra.breath / 100));
        }
        if (u.extra.lastFor > 0 && !u.faltered && u.hp > 0 && u.hp * 2 < u.stat.hp) {
            u.faltered = true;
            u.lastUntil = tick + u.extra.lastFor;
            if (u.extra.lastMends > 0) {
                mendSlowly(u, 0, u.extra.lastMends, u.extra.lastFor);
            }
        }
        if (u.extra.grudge > 0 && damage > 0) {
            u.grudge = Math.min(u.extra.grudgeMost, u.grudge + u.extra.grudge);
        }
        if (h.extra.slows > 0 && damage > 0) {
            u.slowed = h.extra.slows;
            u.slowedUntil = tick + h.extra.slowsFor;
        }
        if (watched) {
            events.add(new BattleEvent(!u.alive() ? BattleEventKind.UNIT_DOWN : damage < 0 ? BattleEventKind.UNIT_MENDED : BattleEventKind.UNIT_HIT, u.id, u.x, u.y, 0, 0, 0, damage, u.stat.type));
        }
        if (!u.alive()) {
            if (u.side == ATTACKER && u.stat.type.equals(DECOY)) {
                castNext(record.decoyCast, u.x, u.y);
            }
            if (h.source >= 0 && h.side != u.side) {
                reward(units.get(h.source), h.extra.prize);
            }
            for (int i = 0; i < u.extra.heirs; i++) {
                spawn(record.unitStats.get(u.extra.heir), u.side, -1, inside(u.x + (i % 3 - 1) * 250), inside(u.y + (i / 3 % 3 - 1) * 250));
            }
            if (!u.stat.leaves) { // whoever sits in a plane falls with it
                unload(u);
            }
            return;
        }
        if (exact) {
            if (h.source >= 0 && damage > 0) {
                provoke(u, units.get(h.source));
            }
            return;
        }
        boolean struckByGuard = h.source >= 0 && u.side != h.side;
        if (struckByGuard && u.side == ATTACKER && u.stat.prefer.equals("any") && !u.rallying
                && u.targetKind != UNIT && units.get(h.source).alive() && canHit(u.stat.aims, units.get(h.source))) {
            u.targetKind = UNIT;
            u.target = h.source;
            u.way = null;
        }
    }

    // ------------------------------------------------------------------ end and result

    /** It can still harm somebody, or bring somebody who can. */
    private boolean fights(BattleRecord.UnitStat u) {
        return u.damage > 0 && !u.heals || u.cargo >= 0 || u.lets >= 0;
    }

    /** A battle ends when nothing the attacker still has can change it. */
    private boolean attackCanGoOn() {
        if (exact) {
            return somethingIsLeft();
        }
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.alive() && fights(u.stat) && (u.side == ATTACKER || u.turnedUntil > 0)) {
                return true;
            }
        }
        for (int i = 0; i < armyLeft.length; i++) {
            if (armyLeft[i] > 0 && fights(record.unitStats.get(record.army.get(i).stat))) {
                return true;
            }
        }
        for (int i = 0; i < tacticsLeft.length; i++) {
            BattleRecord.TacticSlot t = record.tactics.get(i);
            if (tacticsLeft[i] > 0 && (t.kind.equals("damage") || t.kind.equals("troops") && fights(record.unitStats.get(t.stat)))) {
                return true;
            }
        }
        for (int i = 0; i < active.size(); i++) {
            if (active.get(i).stat.kind.equals("damage")) {
                return true;
            }
        }
        for (int i = 0; i < hits.size(); i++) {
            if (hits.get(i).side == ATTACKER) {
                return true;
            }
        }
        return false;
    }

    /** Since version 9 whoever lives, whoever waits and every tactic that has not been used keeps it open, whatever they could do. */
    private boolean somethingIsLeft() {
        for (int i = 0; i < units.size(); i++) {
            if (units.get(i).alive() && (units.get(i).side == ATTACKER || units.get(i).turnedUntil > 0)) {
                return true;
            }
        }
        for (int i = 0; i < armyLeft.length; i++) {
            if (armyLeft[i] > 0) {
                return true;
            }
        }
        for (int i = 0; i < tacticsLeft.length; i++) {
            if (tacticsLeft[i] > 0) {
                return true;
            }
        }
        for (int i = 0; i < active.size(); i++) {
            if (active.get(i).stat.kind.equals("damage")) {
                return true;
            }
        }
        return !berths.isEmpty();
    }

    private long destroyedWeight() {
        long weight = 0;
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            if (s.counts() && !s.alive()) {
                weight += s.stat.hp;
            }
        }
        return weight;
    }

    public int percent() {
        return totalWeight == 0 ? 100 : (int) (100 * destroyedWeight() / totalWeight);
    }

    public boolean coreFelled() {
        for (int i = 0; i < structures.size(); i++) {
            if (structures.get(i).stat.kind.equals("core") && !structures.get(i).alive()) {
                return true;
            }
        }
        return false;
    }

    /** One for each share destroyed, one for the Town Center, and one more if the first building fell early. */
    private int stars(int percent) {
        int stars = coreFelled() ? 1 : 0;
        for (int i = 0; i < record.starShares.length; i++) {
            stars += percent >= record.starShares[i] ? 1 : 0;
        }
        return stars + (stars > 0 && quickFall ? 1 : 0);
    }

    /** What has been taken out of this one so far, of the first, second or third resource. */
    public long taken(Structure s, int k) {
        return exact ? s.taken[k] : s.stat.loot[k] * (s.stat.hp - s.hp) / s.stat.hp;
    }

    public BattleResult result() {
        BattleResult r = new BattleResult();
        r.ticks = tick;
        r.percent = percent();
        r.defencesDown = true;
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            if (s.stat.kind.equals("defence") && s.alive()) {
                r.defencesDown = false;
            }
            for (int k = 0; k < 3; k++) { // partial success pays: loot follows the damage done
                r.loot[k] += taken(s, k);
            }
            r.wares += (int) ((long) s.stat.wares * (s.stat.hp - s.hp) / s.stat.hp);
        }
        r.coreFelled = coreFelled();
        r.stars = stars(r.percent);
        r.quick = r.stars > 0 && quickFall;
        r.returning = Arrays.copyOf(armyLeft, armyLeft.length);
        r.leaders = new int[armyLeft.length];
        Arrays.fill(r.leaders, 100);
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.slot < 0 || record.army.get(u.slot).guest || (exact && u.gone)) {
                continue;
            }
            if (r.defencesDown && u.hp > 0 && !(u.stat.general && record.simVersion >= BattleRecord.TRAINED_GENERALS)) {
                r.returning[u.slot]++;
            }
            if (u.stat.general) {
                r.leaders[u.slot] = (int) (100L * u.hp / u.stat.hp);
            }
        }
        for (int i = 0; i < berths.size(); i++) { // on their way home
            r.returning[berths.get(i).slot] += berths.get(i).back ? 0 : 1;
        }
        for (int i = 0; i < drones.size(); i++) {
            r.flown = r.flown || record.simVersion >= BattleRecord.TRAINED_GENERALS && drones.get(i).house < 0 && drones.get(i).readyAt > 0;
        }
        r.tacticsLeft = Arrays.copyOf(tacticsLeft, tacticsLeft.length);
        r.hash = hex(hash);
        return r;
    }

    /** Nobody has been sent into battle yet, and no tactic used. */
    public boolean untouched() {
        if (exact) {
            return !begun;
        }
        for (int i = 0; i < armyLeft.length; i++) {
            if (armyLeft[i] < record.army.get(i).count) {
                return false;
            }
        }
        for (int i = 0; i < tacticsLeft.length; i++) {
            if (tacticsLeft[i] < record.tactics.get(i).count) {
                return false;
            }
        }
        return true;
    }

    /** How many of a group of guards have come out of their building. */
    public int cameOut(int structure, int group) {
        Structure s = structures.get(structure);
        if (exact) {
            return s.sent[group];
        }
        int count = s.stat.guards.get(group).count;
        return s.group > group ? count : s.group < group ? 0 : count - s.inside;
    }

    /** What the first one of these guards has left of its hitpoints, in percent; all of them if nobody came out. */
    public int vigour(int stat) {
        BattleRecord.UnitStat who = record.unitStats.get(stat);
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.slot < 0 && u.stat == who) {
                return (int) (100L * u.hp / u.stat.hp);
            }
        }
        return 100;
    }

    /** How many of the attackers have fallen. */
    public int beaten() {
        int count = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            int from = u.turnedUntil > 0 ? 1 - u.side : u.side;
            count += from == ATTACKER && u.hp <= 0 ? 1 : 0;
        }
        return count;
    }

    /**
     * What has fallen: buildings by type, buildings by kind ("kind:defence"), and the defenders ("guards"). Only the server
     * asks for it, so the other language does without.
     */
    public TreeMap<String, Integer> fallen() {
        TreeMap<String, Integer> count = new TreeMap<>();
        for (Structure s : structures) {
            if (!s.alive()) {
                count.merge(s.stat.type, 1, Integer::sum);
                count.merge("kind:" + s.stat.kind, 1, Integer::sum);
            }
        }
        for (Unit u : units) {
            if (u.side == GUARD && !u.alive()) {
                count.merge("guards", 1, Integer::sum);
            }
        }
        return count;
    }

    // ------------------------------------------------------------------ arithmetic

    public static int centreX(Structure s) {
        return s.stat.x * Grid.TILE + s.stat.size * Grid.TILE / 2;
    }

    public static int centreY(Structure s) {
        return s.stat.y * Grid.TILE + s.stat.size * Grid.TILE / 2;
    }

    private static int between(int low, int value, int high) {
        return Math.min(high, Math.max(low, value));
    }

    /** Of a building with a court: the tile on which it stands that is closest to a point. */
    private static int part(int x, int y, Structure s) {
        int best = 0;
        long nearest = Long.MAX_VALUE;
        for (int i = 0; i < s.stat.size * s.stat.size; i++) {
            if ((s.stat.court >> i & 1) != 0) {
                continue;
            }
            int left = (s.stat.x + i % s.stat.size) * Grid.TILE;
            int low = (s.stat.y + i / s.stat.size) * Grid.TILE;
            long d = squared(x, y, between(left, x, left + Grid.TILE), between(low, y, low + Grid.TILE));
            if (d < nearest) {
                nearest = d;
                best = i;
            }
        }
        return best;
    }

    private static int nearestX(int x, int y, Structure s) {
        if (s.stat.court == 0) {
            return between(s.stat.x * Grid.TILE, x, (s.stat.x + s.stat.size) * Grid.TILE);
        }
        int left = (s.stat.x + part(x, y, s) % s.stat.size) * Grid.TILE;
        return between(left, x, left + Grid.TILE);
    }

    private static int nearestY(int x, int y, Structure s) {
        if (s.stat.court == 0) {
            return between(s.stat.y * Grid.TILE, y, (s.stat.y + s.stat.size) * Grid.TILE);
        }
        int low = (s.stat.y + part(x, y, s) / s.stat.size) * Grid.TILE;
        return between(low, y, low + Grid.TILE);
    }

    /** Squared distance to the edge of a structure, 0 inside it. */
    private static long toStructure(int x, int y, Structure s) {
        return squared(x, y, nearestX(x, y, s), nearestY(x, y, s));
    }

    private static long squared(int ax, int ay, int bx, int by) {
        long dx = ax - bx;
        long dy = ay - by;
        return dx * dx + dy * dy;
    }

    /** Whole-number square root, rounded down. */
    static int root(long value) {
        if (value < 2) {
            return (int) value;
        }
        long guess = value;
        long next = (guess + 1) / 2;
        while (next < guess) {
            guess = next;
            next = (guess + value / guess) / 2;
        }
        return (int) guess;
    }

    private void mix(long value) {
        hash = (hash ^ value) * 0x100000001B3L;
        hash ^= (hash >>> 32);
    }

    private void mixAura(Aura a) {
        if (a != null && tick < a.until) {
            mix(a.until * 100L + a.which);
        }
    }

    /** Everything that can influence a later step goes in; the golden battles compare it step by step. */
    private void rehash() {
        hash = 0x6A09E667F3BCC909L;
        mix(tick);
        mix(ended ? 1 : 0);
        mix(gridRevision);
        mix(scatter.state());
        mix(rallyAt * 2L + (quickFall ? 1 : 0));
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            mix(s.hp);
            mix(s.cooldown);
            mix(s.target);
            mix(s.group * 100000L + s.inside);
            mix(s.gate * 4L + (s.sprung ? 2 : 0) + (s.called || s.roused && s.stat.guardFirst > 0 ? 1 : 0));
            mix(s.lockedUntil * 100000L + s.luresUntil);
            mix(s.markedUntil * 1000L + s.marked);
            mixAura(s.auras[0]);
            mixAura(s.auras[1]);
            if (grid.crowd(i) > 0) {
                mix(grid.crowd(i));
            }
            if (s.barredUntil + s.alarmRate + s.alarmSpeed + s.surgeAt + s.armedAt > 0 || s.harmless) { // none of them in older records
                mix(s.barredUntil * 100000L + s.surgeAt);
                mix(s.armedAt * 2L + (s.harmless ? 1 : 0));
                mix(s.alarmRate * 1000L + s.alarmSpeed);
            }
        }
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            mix(u.hp * 4L + (u.gone ? 2 : 0) + (u.unloaded ? 1 : 0));
            mix(u.x);
            mix(u.y);
            mix(u.cooldown);
            mix(u.boost * 100000L + u.boostUntil);
            mix(u.targetKind * 100000L + u.target);
            mix(u.way == null ? -1 : u.way.length * 100000L + u.wayAt);
            mix(u.shuns * 4L + (u.lost ? 2 : 0) + (u.rallying ? 1 : 0));
            mix(u.turnedUntil * 2L + u.side);
            if (record.rallyStays > 0) {
                mix(u.ralliedUntil);
            }
            mix(u.slowedUntil * 1000L + u.slowed * 2 + (u.breathed ? 1 : 0));
            if (u.shelterUntil + u.rushUntil + u.leavesAt + u.runsUntil + u.turnedDamage > 0) { // none of them in older records
                mix(u.shelterUntil * 1000L + u.shelter);
                mix(u.rushUntil * 1000L + u.rush);
                mix(u.rushDamage * 100000L + u.leavesAt);
                mix(u.runsUntil * 1000L + u.turnedDamage);
            }
            if (u.breaks > 0) {
                mix(u.breaks);
            }
            if (u.stat.wave > 0 || u.extra.wardEvery > 0) {
                mix(u.waveIn * 100000L + u.wardFull);
            }
            if (u.starred + u.grudge + u.prize + u.alarmRate + u.alarmSpeed + u.dashUntil + u.lastUntil > 0) {
                mix(u.starred * 100000L + u.grudge);
                mix(u.prize * 100000L + u.alarmRate);
                mix(u.dashUntil * 100000L + u.alarmSpeed);
                mix(u.lastUntil);
            }
            for (int k = 0; k < u.salves.length; k++) {
                if (u.salves[k] != null) {
                    mix(u.salves[k].from * 1000L + u.salves[k].share);
                }
            }
            mix(u.goalX * 100000L + u.goalY);
            mixAura(u.auras[0]);
            mixAura(u.auras[1]);
        }
        for (int i = 0; i < drones.size(); i++) {
            Drone d = drones.get(i);
            mix(d.x * 100000L + d.y);
            mix(d.toX * 100000L + d.toY);
            mix((d.up ? 2 : 0) + (d.there ? 1 : 0));
            mix(d.rests * 100000L + d.beat);
            mix(d.turn * 100000L + d.left);
            mix(d.readyAt * 100000L + d.waits);
        }
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            mix(h.due);
            mix(h.damage);
            mix(h.power * 1000L + h.marks);
            mix(h.targetKind * 100000L + h.target);
            mix(h.source * 100000L + h.from);
            mix(h.x);
            mix(h.y);
        }
        for (int i = 0; i < markers.size(); i++) {
            mix(markers.get(i).detachment * 1000L + markers.get(i).sent);
        }
        for (int i = 0; i < patches.size(); i++) {
            mix(patches.get(i).until);
        }
        for (int i = 0; i < armyLeft.length; i++) {
            mix(armyLeft[i]);
        }
        for (int i = 0; i < tacticsLeft.length; i++) {
            mix(tacticsLeft[i]);
        }
        mix(active.size());
        if (exact) {
            mixMore();
        }
    }

    private void mixMore() {
        mix(doors.state());
        mix(sways.state());
        mix(danger * 100000L + rescued * 100L + rescueIn);
        mix(idle * 4L + (landed ? 2 : 0) + (begun ? 1 : 0));
        for (int i = 0; i < berths.size(); i++) {
            Berth b = berths.get(i);
            mix(b.hp * 1000L + b.slot);
            mix(b.ready * 2L + (b.back ? 1 : 0));
        }
        for (int i = 0; i < structures.size(); i++) {
            Structure s = structures.get(i);
            mix(s.taken[0] * 31 + s.taken[1] * 7 + s.taken[2]);
            for (int k = s.stat.endless; k < s.sent.length; k++) {
                mix(s.sent[k] * 100000L + s.wait[k]);
            }
            if (s.stat.guardMost > 0 || s.stat.threat > 0) {
                mix(s.waves * 4L + (s.flared ? 2 : 0) + (s.roused ? 1 : 0));
            }
        }
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (!u.alive()) {
                continue;
            }
            mix(u.swayX * 100000L + u.swayY);
            mix(u.restsUntil * 1000L + u.looksIn * 8L + (u.fought ? 4 : 0) + (u.answered ? 2 : 0) + (u.rammed ? 1 : 0));
            mix(u.markX * 100000L + u.markY);
            if (u.alarmUntil > 0) {
                mix(u.alarmUntil);
            }
            if (u.stat.plane) {
                mix(u.headX * 100000L + u.headY);
                mix(u.runs * 1000L + u.bombs * 4L + (u.past ? 2 : 0) + (u.leaving ? 1 : 0));
                mix(u.readyAt);
            }
        }
    }
}
