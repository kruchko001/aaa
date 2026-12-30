package com.astra.rules;

import com.astra.content.Content;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * One player's town. Stored as a document with a schema number; derived values (storage,
 * capacity, citizens) are never stored, always worked out from the buildings.
 */
public final class Village {
    public static final int SCHEMA = 11;

    public int schema = SCHEMA;
    public int nextId = 1;
    public TreeMap<String, Long> resources = new TreeMap<>();
    public List<Building> buildings = new ArrayList<>();
    /** Empty until the player chooses one. */
    public String nation = "";
    /** The last attack was won. */
    public boolean victorious;
    /** Trained troops and prepared tactics, by id. */
    public TreeMap<String, Integer> stock = new TreeMap<>();
    /** Troops and coalitions that have been upgraded. Whoever is not among them has the first level, or none at all: see VillageRules.troopLevel. */
    public TreeMap<String, Integer> unitLevels = new TreeMap<>();
    /** XP of what cannot be counted from the town any more. */
    public int keptXp;
    /** The most XP that has been had from a wonder of each age, and from all roads together, before one of them was taken away. */
    public TreeMap<String, Integer> bestXp = new TreeMap<>();
    /** One queue per facility. */
    public TreeMap<String, Queue> queues = new TreeMap<>();
    public Study study;
    /** What is done at the second place of the Blacksmith, for whoever has bought it. It is only there while the first place is taken: when that one is free, it moves on to there. */
    public Study secondStudy;
    /** Plots that can be built on, by number: row by row over the ground inside the margin. */
    public TreeSet<Integer> land = new TreeSet<>();
    /** The plot being cleared, if any. It takes a builder. */
    /** New land that is being cleared, in the order in which it was begun. */
    public List<Clearing> clearings = new ArrayList<>();
    /** Troops sent by allies, as they were when they were sent. */
    public List<Guest> guests = new ArrayList<>();
    /** Won in world wars and not fetched yet. */
    public TreeMap<String, Long> warLoot = new TreeMap<>();
    /** Counters that quests look at. */
    public TreeMap<String, Long> stats = new TreeMap<>();
    public TreeSet<String> claimed = new TreeSet<>();
    /** How many tiers of each achievement have been claimed. */
    public TreeMap<String, Integer> achieved = new TreeMap<>();
    public TreeMap<String, Integer> missionStars = new TreeMap<>();
    /** What has been carried off from the stops of the campaign: food in millions, and gold. See VillageRules.missionLeft. */
    public TreeMap<String, Long> missionLoot = new TreeMap<>();
    /** Subjects by level. */
    public TreeMap<String, Integer> learned = new TreeMap<>();
    /** What is being taught now, one lesson in each house. */
    public TreeMap<String, Lesson> lessons = new TreeMap<>();
    /** Artifacts and councilors, with a place or without. */
    public List<Find> finds = new ArrayList<>();
    /** Which loadout of artifacts is on display in each hall of the Museum, counted from 0, and what the others keep. */
    public TreeMap<String, Integer> arranged = new TreeMap<>();
    public List<Arrangement> arrangements = new ArrayList<>();
    /** How often the storage of the Museum has been enlarged, and when the Hermitage Museum sends its next chest. */
    public int racks;
    public long chestAt;
    /** When councilors can be recruited again. */
    public long nextVisit;
    /** How many have come for nothing since that day began. */
    public int visits;
    /** The collection: every councilor who ever came, with the quality of the first time until the Crowns for it have been taken, then 0. */
    public TreeMap<String, Integer> met = new TreeMap<>();
    /** After the last exchange of a councilor: who that is, and those one of whom can come instead. */
    public int offerFor;
    public List<String> offers = new ArrayList<>();
    /** How many councilors have ever come, the same ones counted every time. */
    public int received;
    /** How many milestones of the collection have been claimed. */
    public int milestones;
    /** Fusions of each quality since the last councilor that came for nothing. */
    public TreeMap<String, Integer> fused = new TreeMap<>();
    public TreeMap<String, General> generals = new TreeMap<>();
    /** The general who rides with the next attack. */
    public String leader = "";
    /** Commanders by level. */
    public TreeMap<String, Integer> commanders = new TreeMap<>();
    /** The detachments of all loadouts, one loadout after the other, and which of them marches out next. */
    public List<Detachment> detachments = new ArrayList<>();
    public int loadout;
    /** What the drone does in an attack, over the town and over its War Base, two directives each; empty where none was chosen. */
    public List<String> directives = new ArrayList<>();
    /** It has oil for one flight in an attack. */
    public boolean fuelled;
    /** Munitions, and who carries them. */
    public List<Piece> pieces = new ArrayList<>();
    /** What is made in each production slot of the Manufactory, and the components that are being put together. */
    public List<Line> lines = new ArrayList<>();
    public List<Assembly> assemblies = new ArrayList<>();
    /** The munition somebody works towards, empty for none, and the piece that shall have its next level, 0 for a new one. */
    public String tracked = "";
    public int trackedPiece;
    /** The laws of the alliance by level, as the server last told. They count for a town with a Parliament only. */
    public TreeMap<String, Integer> laws = new TreeMap<>();
    /** The day of the last contribution, how many there were on it, and what the last one came to. */
    public long lawDay;
    public int lawCount;
    public int lawTimes;
    public int lawPoints;
    /** When allies were last asked to help, for each kind of work. */
    public TreeMap<String, Long> helpAt = new TreeMap<>();
    /** Ranks in the seasonal leaderboards, counted from the last one; 0 for none. The server tells them too. */
    public int rank;
    public int allianceRank;
    /** The level of the alliance, 0 without one. The server tells it as well; most perks count on the server alone. */
    public int allianceLevel;
    /** Blessings at work. */
    public List<Boost> boosts = new ArrayList<>();
    /** Blessings and peace treaties that wait to be used. */
    public TreeMap<String, Integer> bag = new TreeMap<>();
    /** Peace that has been signed; the server turns it into the time until which nobody can attack. */
    public long truceMs;
    /** What the last expedition or trade brought. */
    public TreeMap<String, Long> cargo = new TreeMap<>();
    /** One for each slot of the Dock. */
    public List<Voyage> voyages = new ArrayList<>();
    /** The goals of a day: which day, for which age, what the counters showed when it began, and which have been paid. */
    public long goalDay;
    public int goalEra;
    public TreeMap<String, Long> goalFrom = new TreeMap<>();
    public TreeSet<String> goalsPaid = new TreeSet<>();
    public boolean goalChest;
    /** Strikes: the day of the last one, how many were begun on it, how many more were bought, and the stars to spend. */
    public long strikeDay;
    public int strikesUsed;
    public int strikesMore;
    public int strikeStars;
    /** Stars in the Victory Chest, and when stars count again after it was opened. */
    public int victoryStars;
    /** The Medals one had with the last of these stars: they say what is in the Victory Chest. */
    public int victoryMedals;
    public long victoryAt;
    /** A treaty was ended for an attack: so many percent more damage in the next battle against a player. */
    public int broken;
    /** Donated troops do not defend the town, but wait for an attack of one's own. */
    public boolean guestsRest;
    /** Generals stay in the Castle when the town is attacked. In a world war and in Strikes they fight all the same. */
    public boolean generalsRest;
    /** The general who defends the town from the Pentagon and not from the Castle, or empty. */
    public String stationed = "";
    /** When the next league boat arrives. */
    public long boatAt;
    /** The league, counted from the lowest, as the server last told; 0 before it did. */
    public int league;
    /** Coalitions formed for the next World War, and until when a War Day keeps everybody from forming more. */
    public TreeSet<String> formed = new TreeSet<>();
    public long warDay;
    /** Layouts: town1 to town3 and war1 to war3. Each says for a building on which tile it stands: row by row over the ground. */
    public TreeMap<String, TreeMap<Integer, Integer>> plans = new TreeMap<>();
    /** The layout that is the War Base. */
    public String warPlan = "war1";
    /** What runs about, lies and grows on the land, and when the next one of each group comes. */
    public List<Thing> things = new ArrayList<>();
    public TreeMap<String, Long> comesAt = new TreeMap<>();
    /** What comes next, and where. No secret, so that a device sees the same as the server; 0 until the server has thought of a number. */
    public long wildSeed;
    /** How many of the chests for newcomers have been opened, and when the next one comes; 0 if none is on its way. */
    public int envoys;
    public long envoyAt;
    /** When each event last sent a Supply Drop. The server alone knows which ones run. */
    public TreeMap<String, Long> droppedAt = new TreeMap<>();
    /** The level of all roads, and the job that raises it. */
    public int paved = 1;
    public Job paving;
    /** The toll as it was last counted, and when that was. */
    public long toll;
    public long tollSince;
    /** What lies in the Vault, how much of it, and since when. */
    public String deposit = "";
    public long deposited;
    public long depositAt;
    /** Houses with a second place for lessons. */
    public TreeSet<String> desks = new TreeSet<>();
    /** Troops that did not come back and have not been trained again. */
    public TreeMap<String, Integer> lost = new TreeMap<>();
    /** So many animals have come one after the other since the player last did anything: see Land.herd. */
    public int herd;
    /** When the next Peace Treaty can be had for Crowns. */
    public long treatyAt;
    /** When the Eiffel Tower started the last one; 0 if it never did, and it can at once. */
    public long towerAt;
    /** What was missing for a price that could not be paid, or how many citizens: only while an action is worked on. */
    public TreeMap<String, Long> lacking;
    /** What things have really got as their number, by the one a device has given them: only while a row of its steps is worked on. */
    public TreeMap<Integer, Integer> numbered;
    /** Where chance comes from. Stays on the server; 0 on a device. */
    public long luck;

    public static final class Building {
        public int id;
        public String type = "";
        /** 0 while it is being built for the first time, and for a ruin. */
        public int level;
        public int x;
        public int y;
        /** How often it has been turned: 0 to 3. */
        public int turn;
        /** Producers: income is worked out from this moment when somebody looks. */
        public long since;
        public Job job;
        /** Somebody picks or digs here. */
        public Errand errand;
        /** A trap that has gone off and does nothing until somebody sets it again. */
        public boolean sprung;
        /** From an event: when it is taken away again. 0 for everything else. */
        public long until;
    }

    /** Citizens at work somewhere on the land. */
    public static final class Errand {
        public long startedAt;
        public long endsAt;
        /** What it cost to clear something. */
        public TreeMap<String, Long> paid = new TreeMap<>();
    }

    /** See Content.ThingDef. It stands on a single tile, and in nobody's way. */
    public static final class Thing {
        public int id;
        public String kind = "";
        public int x;
        public int y;
        /** How often somebody can still go there. */
        public int left;
        /** The chest that lies in a Supply Drop. */
        public String brings = "";
        /** A Supply Drop of an event vanishes with it. 0 for everything that stays. */
        public long until;
        public Errand errand;
    }

    public static final class Job {
        public long startedAt;
        public long endsAt;
        /** The price paid travels with the job, so a refund never depends on today's price. */
        public TreeMap<String, Long> paid = new TreeMap<>();
        /** What waited in the building when the work began and found no room in the stores, without what bonuses add to it. It is there again afterwards. */
        public long rest;
    }

    public static final class Queue {
        /** When the work on the first item began. */
        public long since;
        public List<Batch> batches = new ArrayList<>();
    }

    public static final class Batch {
        public String item = "";
        public int count;
        public long eachMs;
        public TreeMap<String, Long> paidEach = new TreeMap<>();
    }

    public static final class Study {
        public String unit = "";
        public long startedAt;
        public long endsAt;
        public TreeMap<String, Long> paid = new TreeMap<>();
    }

    public static final class Lesson {
        public String subject = "";
        public long startedAt;
        public long endsAt;
        public TreeMap<String, Long> paid = new TreeMap<>();
    }

    /** An artifact or a councilor. Without a kind the device does not know yet what it is. */
    public static final class Find {
        public int id;
        public String house = "";
        public String kind = "";
        /** The quality of a councilor, or the stars of an artifact: so many of its benefits are open. */
        public int rank;
        /** home or war, showcase for some artifacts, or empty. */
        public String wing = "";
        /** The benefits of an artifact with their tiers. A Legendary one has none of its own here. */
        public List<String> traits = new ArrayList<>();
        public List<Integer> tiers = new ArrayList<>();
        /** One level for each benefit of an artifact, open or not. */
        public List<Integer> levels = new ArrayList<>();
        /** Which of its benefits is drawn again for Crowns, counted from 1; 0 as long as none has been. */
        public int redrawn;
        /** Which of its benefits an artifact gives in the Showcase, counted from 0. */
        public int pick;
        public boolean mythical;
        /** Until when a councilor can be exchanged for another one, and how often that has been done. */
        public long until;
        public int turns;
    }

    /** Artifacts by their ids: those in the exhibits of a hall, and those in its Showcase. */
    public static final class Arrangement {
        public String hall = "";
        public int number;
        public List<Integer> artifacts = new ArrayList<>();
        public List<Integer> honored = new ArrayList<>();
    }

    public static final class Piece {
        public int id;
        public String kind = "";
        public int level;
        /** Troops or a kind of building; empty while nobody carries it. */
        public String on = "";
        /** In which of the two places, counted from 0. */
        public int place;
    }

    /** A production slot. It goes on by itself, batch after batch, until it is full. */
    public static final class Line {
        /** Empty for one that stands still. */
        public String material = "";
        /** What is finished is worked out from this moment when somebody looks. */
        public long since;
    }

    public static final class Assembly {
        public int id;
        public String part = "";
        public int count;
        public long startedAt;
        public long endsAt;
        public TreeMap<String, Long> paidEach = new TreeMap<>();
    }

    public static final class General {
        public int level;
        /** 0 when ready. */
        public long restUntil;
        /** Trained for one attack; see Growth.trainingPrice. */
        public boolean trained;
    }

    /** Who leads, empty for nobody, and how many of which troops shall follow. As many come as are there. */
    public static final class Detachment {
        public String leader = "";
        public TreeMap<String, Integer> troops = new TreeMap<>();
    }

    public static final class Boost {
        public String item = "";
        /** Until then; or for so many more attacks, or times that the town is attacked. */
        public long until;
        public int uses;
    }

    /** A slot of the Dock: an offer, or somebody under way. */
    public static final class Voyage {
        /** Empty while the device does not know yet what is offered. */
        public String to = "";
        /** When another offer takes the place of this one. */
        public long renewAt;
        public long startedAt;
        /** 0 while nobody is under way. */
        public long endsAt;
        public String general = "";
        /** The citizen is home again; the cargo waits to be brought in. */
        public boolean back;
    }

    public static final class Clearing {
        public int plot;
        public long startedAt;
        public long endsAt;
        public TreeMap<String, Long> paid = new TreeMap<>();
    }

    public static final class Guest {
        public String unit = "";
        public int level;
        public int count;
        public String from = "";
        /** That of whoever has sent them, on the day they came: they look and fight like the troops there. Empty for those who came before this was written down. */
        public String nation = "";
    }

    /** For so long the fields of a new town have been growing already. */
    static final long FIRST_HARVEST_MS = 15 * 60_000L;

    public static Village create(Content content, long now) {
        Village v = new Village();
        v.resources.putAll(content.start.resources);
        v.land.addAll(content.rules.startLand);
        for (Content.PlacedDef p : content.start.buildings) {
            Building b = new Building();
            b.id = v.nextId++;
            b.type = p.type;
            b.level = p.level;
            b.x = p.x;
            b.y = p.y;
            b.since = content.thing(p.type) != null ? now - FIRST_HARVEST_MS : now; // the first thing a new player is asked to do is to send somebody there
            v.buildings.add(b);
        }
        for (Content.LiesDef p : content.land.start) {
            Thing t = new Thing();
            t.id = v.nextId++;
            t.kind = p.kind;
            t.x = p.x;
            t.y = p.y;
            t.left = content.thing(p.kind).uses;
            v.things.add(t);
        }
        v.tollSince = now;
        return v;
    }

    public Building at(int id) {
        for (Building b : buildings) {
            if (b.id == id) {
                return b;
            }
        }
        return null;
    }

    /** Something on the land by its number. */
    public Thing lying(int id) {
        for (Thing t : things) {
            if (t.id == id) {
                return t;
            }
        }
        return null;
    }

    /** A find by its number. */
    public Find treasure(int id) {
        for (Find f : finds) {
            if (f.id == id) {
                return f;
            }
        }
        return null;
    }

    /** A munition by its number. */
    public Piece munition(int id) {
        for (Piece p : pieces) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    public long amount(String resource) {
        return resources.getOrDefault(resource, 0L);
    }

    public int inStock(String item) {
        return stock.getOrDefault(item, 0);
    }

    public int unitLevel(String unit) {
        return unitLevels.getOrDefault(unit, 1);
    }

    public void count(String stat, long by) {
        if (by != 0) {
            stats.merge(stat, by, Long::sum);
        }
    }

    /** For what is not added up: the highest there ever was. */
    public void most(String stat, long value) {
        if (value > stats.getOrDefault(stat, 0L)) {
            stats.put(stat, value);
        }
    }

    /** Canonical text of the whole state: the parity tests compare it between Java and C#. */
    public String digest() {
        StringBuilder s = new StringBuilder();
        s.append(schema).append('|').append(nextId).append('|').append(nation).append(victorious ? "+" : "").append('|');
        numbers(s, resources);
        for (Building b : buildings) {
            s.append(b.id).append(',').append(b.type).append(',').append(b.level).append(',').append(b.x).append(',')
                    .append(b.y).append(',').append(b.turn).append(',').append(b.since).append(',').append(b.until).append(b.sprung ? "!" : "");
            under(s, b.errand);
            if (b.job != null) {
                s.append(',').append(b.job.startedAt).append(',').append(b.job.endsAt).append(',');
                numbers(s, b.job.paid);
                s.append(b.job.rest > 0 ? "+" + b.job.rest : "");
            }
            s.append(';');
        }
        s.append('|');
        numbers(s, stock);
        numbers(s, unitLevels);
        for (Map.Entry<String, Queue> q : queues.entrySet()) {
            s.append(q.getKey()).append('@').append(q.getValue().since).append(':');
            for (Batch b : q.getValue().batches) {
                s.append(b.item).append('*').append(b.count).append('/').append(b.eachMs).append('/');
                numbers(s, b.paidEach);
            }
        }
        s.append('|');
        if (study != null) {
            s.append(study.unit).append(',').append(study.startedAt).append(',').append(study.endsAt).append(',');
            numbers(s, study.paid);
        }
        s.append('|');
        for (int plot : land) {
            s.append(plot).append(',');
        }
        for (Clearing clearing : clearings) {
            s.append('+').append(clearing.plot).append(',').append(clearing.startedAt).append(',').append(clearing.endsAt).append(',');
            numbers(s, clearing.paid);
        }
        s.append('|');
        for (Guest g : guests) {
            s.append(g.unit).append(',').append(g.level).append(',').append(g.count).append(',').append(g.from).append(g.nation.isEmpty() ? "" : "," + g.nation).append(';');
        }
        numbers(s, warLoot);
        s.append('|');
        numbers(s, stats);
        s.append(String.join(",", claimed)).append('|');
        numbers(s, achieved);
        numbers(s, missionStars);
        numbers(s, missionLoot);
        numbers(s, learned);
        for (Map.Entry<String, Lesson> l : lessons.entrySet()) {
            s.append(l.getKey()).append(':').append(l.getValue().subject).append(',').append(l.getValue().startedAt).append(',')
                    .append(l.getValue().endsAt).append(',');
            numbers(s, l.getValue().paid);
        }
        for (Find f : finds) {
            s.append(f.id).append(',').append(f.house).append(',').append(f.kind).append(',').append(f.rank).append(',').append(f.wing);
            for (int i = 0; i < f.traits.size(); i++) {
                s.append(',').append(f.traits.get(i)).append('/').append(f.tiers.get(i));
            }
            for (int level : f.levels) {
                s.append('+').append(level);
            }
            s.append(',').append(f.redrawn).append(',').append(f.pick).append(',').append(f.mythical ? 1 : 0).append(',').append(f.until).append(',').append(f.turns).append(';');
        }
        numbers(s, arranged);
        for (Arrangement one : arrangements) {
            s.append(one.hall).append(one.number);
            for (int id : one.artifacts) {
                s.append(',').append(id);
            }
            s.append('/');
            for (int id : one.honored) {
                s.append(',').append(id);
            }
            s.append(';');
        }
        s.append('|').append(racks).append(',').append(chestAt).append(',').append(nextVisit).append(',').append(visits).append(',').append(received).append(',').append(offerFor).append(',').append(String.join("/", offers)).append('|');
        numbers(s, met);
        s.append(milestones).append('|');
        numbers(s, fused);
        for (Map.Entry<String, General> c : generals.entrySet()) {
            s.append(c.getKey()).append(',').append(c.getValue().level).append(',').append(c.getValue().restUntil).append(c.getValue().trained ? '!' : ';');
        }
        s.append(leader).append('|');
        numbers(s, commanders);
        for (Detachment d : detachments) {
            s.append(d.leader).append(':');
            numbers(s, d.troops);
        }
        s.append(loadout).append(',').append(String.join(",", directives)).append(fuelled ? '!' : '|');
        for (Piece p : pieces) {
            s.append(p.id).append(',').append(p.kind).append(',').append(p.level).append(',').append(p.on).append(',').append(p.place).append(';');
        }
        for (Line l : lines) {
            s.append(l.material).append('@').append(l.since).append(';');
        }
        for (Assembly o : assemblies) {
            s.append(o.id).append(',').append(o.part).append(',').append(o.count).append(',').append(o.startedAt).append(',').append(o.endsAt).append(',');
            numbers(s, o.paidEach);
        }
        s.append(tracked).append(',').append(trackedPiece).append('|');
        numbers(s, laws);
        s.append(lawDay).append(',').append(lawCount).append(',').append(lawTimes).append(',').append(lawPoints).append('|');
        numbers(s, helpAt);
        s.append(rank).append(',').append(allianceRank).append(',').append(allianceLevel).append('|');
        for (Boost b : boosts) {
            s.append(b.item).append(',').append(b.until).append(',').append(b.uses).append(';');
        }
        numbers(s, bag);
        s.append(truceMs).append('|');
        numbers(s, cargo);
        for (Voyage o : voyages) {
            s.append(o.to).append(',').append(o.renewAt).append(',').append(o.startedAt).append(',').append(o.endsAt).append(',')
                    .append(o.general).append(',').append(o.back ? 1 : 0).append(';');
        }
        s.append('|').append(goalDay).append(',').append(goalEra).append(',');
        numbers(s, goalFrom);
        s.append(String.join(",", goalsPaid)).append(',').append(goalChest ? 1 : 0).append(',').append(strikeDay).append(',').append(strikesUsed)
                .append(',').append(strikesMore).append(',').append(strikeStars).append(',').append(victoryStars).append(',').append(victoryMedals).append(',').append(victoryAt)
                .append(',').append(broken).append(',').append((guestsRest ? 1 : 0) + (generalsRest ? 2 : 0)).append(',').append(boatAt).append(',').append(league);
        s.append('|').append(String.join(",", formed)).append(',').append(warDay).append('|');
        for (Map.Entry<String, TreeMap<Integer, Integer>> p : plans.entrySet()) {
            s.append(p.getKey()).append(':');
            for (Map.Entry<Integer, Integer> spot : p.getValue().entrySet()) {
                s.append(spot.getKey()).append('=').append(spot.getValue()).append(',');
            }
        }
        s.append(warPlan).append('|');
        for (Thing t : things) {
            s.append(t.id).append(',').append(t.kind).append(',').append(t.x).append(',').append(t.y).append(',').append(t.left).append(',').append(t.brings).append(',').append(t.until);
            under(s, t.errand);
            s.append(';');
        }
        numbers(s, comesAt);
        s.append(herd > 0 ? "h" + herd : "");
        numbers(s, droppedAt);
        s.append(envoys).append(',').append(envoyAt).append(',').append(wildSeed).append(',').append(paved).append(',').append(toll).append(',').append(tollSince);
        if (paving != null) {
            s.append(',').append(paving.startedAt).append(',').append(paving.endsAt).append(',');
            numbers(s, paving.paid);
        }
        s.append('|').append(deposit).append(',').append(deposited).append(',').append(depositAt).append('|').append(String.join(",", desks)).append('|');
        numbers(s, lost);
        s.append(treatyAt).append(towerAt > 0 ? "t" + towerAt : "").append('|').append(luck).append('|').append(keptXp);
        if (!bestXp.isEmpty()) {
            s.append('|');
            numbers(s, bestXp);
        }
        if (secondStudy != null) {
            s.append('|').append(secondStudy.unit).append(',').append(secondStudy.startedAt).append(',').append(secondStudy.endsAt).append(',');
            numbers(s, secondStudy.paid);
        }
        if (!stationed.isEmpty()) {
            s.append("|p").append(stationed);
        }
        return s.toString();
    }

    private static void under(StringBuilder s, Errand e) {
        if (e != null) {
            s.append('@').append(e.startedAt).append(',').append(e.endsAt);
        }
    }

    private static void numbers(StringBuilder s, Map<String, ? extends Number> map) {
        for (Map.Entry<String, ? extends Number> e : map.entrySet()) {
            s.append(e.getKey()).append('=').append(e.getValue()).append(',');
        }
        s.append('|');
    }
}
