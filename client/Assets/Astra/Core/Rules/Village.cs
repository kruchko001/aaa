// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Village.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using System.Text;

namespace Astra.Rules
{
    /// <summary>One player's town. Stored as a document with a schema number; derived values (storage,
    /// capacity, citizens) are never stored, always worked out from the buildings.</summary>
    public sealed class Village {
        public const int SCHEMA = 11;

        public int schema = SCHEMA;
        public int nextId = 1;
        public Bag resources = new();
        public List<Building> buildings = new();
        /// <summary>Empty until the player chooses one.</summary>
        public string nation = "";
        /// <summary>The last attack was won.</summary>
        public bool victorious;
        /// <summary>Trained troops and prepared tactics, by id.</summary>
        public Tally stock = new();
        /// <summary>Troops and coalitions that have been upgraded. Whoever is not among them has the first level, or none at all: see VillageRules.troopLevel.</summary>
        public Tally unitLevels = new();
        /// <summary>XP of what cannot be counted from the town any more.</summary>
        public int keptXp;
        /// <summary>The most XP that has been had from a wonder of each age, and from all roads together, before one of them was taken away.</summary>
        public Tally bestXp = new();
        /// <summary>One queue per facility.</summary>
        public Book<Queue> queues = new();
        public Study study;
        /// <summary>What is done at the second place of the Blacksmith, for whoever has bought it. It is only there while the first place is taken: when that one is free, it moves on to there.</summary>
        public Study secondStudy;
        /// <summary>Plots that can be built on, by number: row by row over the ground inside the margin.</summary>
        public SortedSet<int> land = new();
        /// <summary>The plot being cleared, if any. It takes a builder.</summary>
        /// <summary>New land that is being cleared, in the order in which it was begun.</summary>
        public List<Clearing> clearings = new();
        /// <summary>Troops sent by allies, as they were when they were sent.</summary>
        public List<Guest> guests = new();
        /// <summary>Won in world wars and not fetched yet.</summary>
        public Bag warLoot = new();
        /// <summary>Counters that quests look at.</summary>
        public Bag stats = new();
        public Names claimed = new();
        /// <summary>How many tiers of each achievement have been claimed.</summary>
        public Tally achieved = new();
        public Tally missionStars = new();
        /// <summary>What has been carried off from the stops of the campaign: food in millions, and gold. See VillageRules.missionLeft.</summary>
        public Bag missionLoot = new();
        /// <summary>Subjects by level.</summary>
        public Tally learned = new();
        /// <summary>What is being taught now, one lesson in each house.</summary>
        public Book<Lesson> lessons = new();
        /// <summary>Artifacts and councilors, with a place or without.</summary>
        public List<Find> finds = new();
        /// <summary>Which loadout of artifacts is on display in each hall of the Museum, counted from 0, and what the others keep.</summary>
        public Tally arranged = new();
        public List<Arrangement> arrangements = new();
        /// <summary>How often the storage of the Museum has been enlarged, and when the Hermitage Museum sends its next chest.</summary>
        public int racks;
        public long chestAt;
        /// <summary>When councilors can be recruited again.</summary>
        public long nextVisit;
        /// <summary>How many have come for nothing since that day began.</summary>
        public int visits;
        /// <summary>The collection: every councilor who ever came, with the quality of the first time until the Crowns for it have been taken, then 0.</summary>
        public Tally met = new();
        /// <summary>After the last exchange of a councilor: who that is, and those one of whom can come instead.</summary>
        public int offerFor;
        public List<string> offers = new();
        /// <summary>How many councilors have ever come, the same ones counted every time.</summary>
        public int received;
        /// <summary>How many milestones of the collection have been claimed.</summary>
        public int milestones;
        /// <summary>Fusions of each quality since the last councilor that came for nothing.</summary>
        public Tally fused = new();
        public Book<General> generals = new();
        /// <summary>The general who rides with the next attack.</summary>
        public string leader = "";
        /// <summary>Commanders by level.</summary>
        public Tally commanders = new();
        /// <summary>The detachments of all loadouts, one loadout after the other, and which of them marches out next.</summary>
        public List<Detachment> detachments = new();
        public int loadout;
        /// <summary>What the drone does in an attack, over the town and over its War Base, two directives each; empty where none was chosen.</summary>
        public List<string> directives = new();
        /// <summary>It has oil for one flight in an attack.</summary>
        public bool fuelled;
        /// <summary>Munitions, and who carries them.</summary>
        public List<Piece> pieces = new();
        /// <summary>What is made in each production slot of the Manufactory, and the components that are being put together.</summary>
        public List<Line> lines = new();
        public List<Assembly> assemblies = new();
        /// <summary>The munition somebody works towards, empty for none, and the piece that shall have its next level, 0 for a new one.</summary>
        public string tracked = "";
        public int trackedPiece;
        /// <summary>The laws of the alliance by level, as the server last told. They count for a town with a Parliament only.</summary>
        public Tally laws = new();
        /// <summary>The day of the last contribution, how many there were on it, and what the last one came to.</summary>
        public long lawDay;
        public int lawCount;
        public int lawTimes;
        public int lawPoints;
        /// <summary>When allies were last asked to help, for each kind of work.</summary>
        public Bag helpAt = new();
        /// <summary>Ranks in the seasonal leaderboards, counted from the last one; 0 for none. The server tells them too.</summary>
        public int rank;
        public int allianceRank;
        /// <summary>The level of the alliance, 0 without one. The server tells it as well; most perks count on the server alone.</summary>
        public int allianceLevel;
        /// <summary>Blessings at work.</summary>
        public List<Boost> boosts = new();
        /// <summary>Blessings and peace treaties that wait to be used.</summary>
        public Tally bag = new();
        /// <summary>Peace that has been signed; the server turns it into the time until which nobody can attack.</summary>
        public long truceMs;
        /// <summary>What the last expedition or trade brought.</summary>
        public Bag cargo = new();
        /// <summary>One for each slot of the Dock.</summary>
        public List<Voyage> voyages = new();
        /// <summary>The goals of a day: which day, for which age, what the counters showed when it began, and which have been paid.</summary>
        public long goalDay;
        public int goalEra;
        public Bag goalFrom = new();
        public Names goalsPaid = new();
        public bool goalChest;
        /// <summary>Strikes: the day of the last one, how many were begun on it, how many more were bought, and the stars to spend.</summary>
        public long strikeDay;
        public int strikesUsed;
        public int strikesMore;
        public int strikeStars;
        /// <summary>Stars in the Victory Chest, and when stars count again after it was opened.</summary>
        public int victoryStars;
        /// <summary>The Medals one had with the last of these stars: they say what is in the Victory Chest.</summary>
        public int victoryMedals;
        public long victoryAt;
        /// <summary>A treaty was ended for an attack: so many percent more damage in the next battle against a player.</summary>
        public int broken;
        /// <summary>Donated troops do not defend the town, but wait for an attack of one's own.</summary>
        public bool guestsRest;
        /// <summary>Generals stay in the Castle when the town is attacked. In a world war and in Strikes they fight all the same.</summary>
        public bool generalsRest;
        /// <summary>The general who defends the town from the Pentagon and not from the Castle, or empty.</summary>
        public string stationed = "";
        /// <summary>When the next league boat arrives.</summary>
        public long boatAt;
        /// <summary>The league, counted from the lowest, as the server last told; 0 before it did.</summary>
        public int league;
        /// <summary>Coalitions formed for the next World War, and until when a War Day keeps everybody from forming more.</summary>
        public Names formed = new();
        public long warDay;
        /// <summary>Layouts: town1 to town3 and war1 to war3. Each says for a building on which tile it stands: row by row over the ground.</summary>
        public Book<Spots> plans = new();
        /// <summary>The layout that is the War Base.</summary>
        public string warPlan = "war1";
        /// <summary>What runs about, lies and grows on the land, and when the next one of each group comes.</summary>
        public List<Thing> things = new();
        public Bag comesAt = new();
        /// <summary>What comes next, and where. No secret, so that a device sees the same as the server; 0 until the server has thought of a number.</summary>
        public long wildSeed;
        /// <summary>How many of the chests for newcomers have been opened, and when the next one comes; 0 if none is on its way.</summary>
        public int envoys;
        public long envoyAt;
        /// <summary>When each event last sent a Supply Drop. The server alone knows which ones run.</summary>
        public Bag droppedAt = new();
        /// <summary>The level of all roads, and the job that raises it.</summary>
        public int paved = 1;
        public Job paving;
        /// <summary>The toll as it was last counted, and when that was.</summary>
        public long toll;
        public long tollSince;
        /// <summary>What lies in the Vault, how much of it, and since when.</summary>
        public string deposit = "";
        public long deposited;
        public long depositAt;
        /// <summary>Houses with a second place for lessons.</summary>
        public Names desks = new();
        /// <summary>Troops that did not come back and have not been trained again.</summary>
        public Tally lost = new();
        /// <summary>So many animals have come one after the other since the player last did anything: see Land.herd.</summary>
        public int herd;
        /// <summary>When the next Peace Treaty can be had for Crowns.</summary>
        public long treatyAt;
        /// <summary>When the Eiffel Tower started the last one; 0 if it never did, and it can at once.</summary>
        public long towerAt;
        /// <summary>What was missing for a price that could not be paid, or how many citizens: only while an action is worked on.</summary>
        public Bag lacking;
        /// <summary>What things have really got as their number, by the one a device has given them: only while a row of its steps is worked on.</summary>
        public Spots numbered;
        /// <summary>Where chance comes from. Stays on the server; 0 on a device.</summary>
        public long luck;

        public sealed class Building {
            public int id;
            public string type = "";
            /// <summary>0 while it is being built for the first time, and for a ruin.</summary>
            public int level;
            public int x;
            public int y;
            /// <summary>How often it has been turned: 0 to 3.</summary>
            public int turn;
            /// <summary>Producers: income is worked out from this moment when somebody looks.</summary>
            public long since;
            public Job job;
            /// <summary>Somebody picks or digs here.</summary>
            public Errand errand;
            /// <summary>A trap that has gone off and does nothing until somebody sets it again.</summary>
            public bool sprung;
            /// <summary>From an event: when it is taken away again. 0 for everything else.</summary>
            public long until;
        }

        /// <summary>Citizens at work somewhere on the land.</summary>
        public sealed class Errand {
            public long startedAt;
            public long endsAt;
            /// <summary>What it cost to clear something.</summary>
            public Bag paid = new();
        }

        /// <summary>See Content.ThingDef. It stands on a single tile, and in nobody's way.</summary>
        public sealed class Thing {
            public int id;
            public string kind = "";
            public int x;
            public int y;
            /// <summary>How often somebody can still go there.</summary>
            public int left;
            /// <summary>The chest that lies in a Supply Drop.</summary>
            public string brings = "";
            /// <summary>A Supply Drop of an event vanishes with it. 0 for everything that stays.</summary>
            public long until;
            public Errand errand;
        }

        public sealed class Job {
            public long startedAt;
            public long endsAt;
            /// <summary>The price paid travels with the job, so a refund never depends on today's price.</summary>
            public Bag paid = new();
            /// <summary>What waited in the building when the work began and found no room in the stores, without what bonuses add to it. It is there again afterwards.</summary>
            public long rest;
        }

        public sealed class Queue {
            /// <summary>When the work on the first item began.</summary>
            public long since;
            public List<Batch> batches = new();
        }

        public sealed class Batch {
            public string item = "";
            public int count;
            public long eachMs;
            public Bag paidEach = new();
        }

        public sealed class Study {
            public string unit = "";
            public long startedAt;
            public long endsAt;
            public Bag paid = new();
        }

        public sealed class Lesson {
            public string subject = "";
            public long startedAt;
            public long endsAt;
            public Bag paid = new();
        }

        /// <summary>An artifact or a councilor. Without a kind the device does not know yet what it is.</summary>
        public sealed class Find {
            public int id;
            public string house = "";
            public string kind = "";
            /// <summary>The quality of a councilor, or the stars of an artifact: so many of its benefits are open.</summary>
            public int rank;
            /// <summary>home or war, showcase for some artifacts, or empty.</summary>
            public string wing = "";
            /// <summary>The benefits of an artifact with their tiers. A Legendary one has none of its own here.</summary>
            public List<string> traits = new();
            public List<int> tiers = new();
            /// <summary>One level for each benefit of an artifact, open or not.</summary>
            public List<int> levels = new();
            /// <summary>Which of its benefits is drawn again for Crowns, counted from 1; 0 as long as none has been.</summary>
            public int redrawn;
            /// <summary>Which of its benefits an artifact gives in the Showcase, counted from 0.</summary>
            public int pick;
            public bool mythical;
            /// <summary>Until when a councilor can be exchanged for another one, and how often that has been done.</summary>
            public long until;
            public int turns;
        }

        /// <summary>Artifacts by their ids: those in the exhibits of a hall, and those in its Showcase.</summary>
        public sealed class Arrangement {
            public string hall = "";
            public int number;
            public List<int> artifacts = new();
            public List<int> honored = new();
        }

        public sealed class Piece {
            public int id;
            public string kind = "";
            public int level;
            /// <summary>Troops or a kind of building; empty while nobody carries it.</summary>
            public string on = "";
            /// <summary>In which of the two places, counted from 0.</summary>
            public int place;
        }

        /// <summary>A production slot. It goes on by itself, batch after batch, until it is full.</summary>
        public sealed class Line {
            /// <summary>Empty for one that stands still.</summary>
            public string material = "";
            /// <summary>What is finished is worked out from this moment when somebody looks.</summary>
            public long since;
        }

        public sealed class Assembly {
            public int id;
            public string part = "";
            public int count;
            public long startedAt;
            public long endsAt;
            public Bag paidEach = new();
        }

        public sealed class General {
            public int level;
            /// <summary>0 when ready.</summary>
            public long restUntil;
            /// <summary>Trained for one attack; see Growth.trainingPrice.</summary>
            public bool trained;
        }

        /// <summary>Who leads, empty for nobody, and how many of which troops shall follow. As many come as are there.</summary>
        public sealed class Detachment {
            public string leader = "";
            public Tally troops = new();
        }

        public sealed class Boost {
            public string item = "";
            /// <summary>Until then; or for so many more attacks, or times that the town is attacked.</summary>
            public long until;
            public int uses;
        }

        /// <summary>A slot of the Dock: an offer, or somebody under way.</summary>
        public sealed class Voyage {
            /// <summary>Empty while the device does not know yet what is offered.</summary>
            public string to = "";
            /// <summary>When another offer takes the place of this one.</summary>
            public long renewAt;
            public long startedAt;
            /// <summary>0 while nobody is under way.</summary>
            public long endsAt;
            public string general = "";
            /// <summary>The citizen is home again; the cargo waits to be brought in.</summary>
            public bool back;
        }

        public sealed class Clearing {
            public int plot;
            public long startedAt;
            public long endsAt;
            public Bag paid = new();
        }

        public sealed class Guest {
            public string unit = "";
            public int level;
            public int count;
            public string from = "";
            /// <summary>That of whoever has sent them, on the day they came: they look and fight like the troops there. Empty for those who came before this was written down.</summary>
            public string nation = "";
        }

        /// <summary>For so long the fields of a new town have been growing already.</summary>
        internal const long FIRST_HARVEST_MS = 15 * 60_000L;

        public static Village Create(Content content, long now) {
            Village v = new Village();
            v.resources.PutAll(content.start.resources);
            v.land.UnionWith(content.rules.startLand);
            foreach (Content.PlacedDef p in content.start.buildings) {
                Building b = new Building();
                b.id = v.nextId++;
                b.type = p.type;
                b.level = p.level;
                b.x = p.x;
                b.y = p.y;
                b.since = content.Thing(p.type) != null ? now - FIRST_HARVEST_MS : now; // the first thing a new player is asked to do is to send somebody there
                v.buildings.Add(b);
            }
            foreach (Content.LiesDef p in content.land.start) {
                Thing t = new Thing();
                t.id = v.nextId++;
                t.kind = p.kind;
                t.x = p.x;
                t.y = p.y;
                t.left = content.Thing(p.kind).uses;
                v.things.Add(t);
            }
            v.tollSince = now;
            return v;
        }

        public Building At(int id) {
            foreach (Building b in buildings) {
                if (b.id == id) {
                    return b;
                }
            }
            return null;
        }

        /// <summary>Something on the land by its number.</summary>
        public Thing Lying(int id) {
            foreach (Thing t in things) {
                if (t.id == id) {
                    return t;
                }
            }
            return null;
        }

        /// <summary>A find by its number.</summary>
        public Find Treasure(int id) {
            foreach (Find f in finds) {
                if (f.id == id) {
                    return f;
                }
            }
            return null;
        }

        /// <summary>A munition by its number.</summary>
        public Piece Munition(int id) {
            foreach (Piece p in pieces) {
                if (p.id == id) {
                    return p;
                }
            }
            return null;
        }

        public long Amount(string resource) {
            return resources.Or(resource, 0);
        }

        public int InStock(string item) {
            return stock.Or(item, 0);
        }

        public int UnitLevel(string unit) {
            return unitLevels.Or(unit, 1);
        }

        public void Count(string stat, long by) {
            if (by != 0) {
                stats.Plus(stat, by);
            }
        }

        /// <summary>For what is not added up: the highest there ever was.</summary>
        public void Most(string stat, long value) {
            if (value > stats.Or(stat, 0)) {
                stats[stat] = value;
            }
        }

        /// <summary>Canonical text of the whole state: the parity tests compare it between Java and C#.</summary>
        public string Digest() {
            StringBuilder s = new StringBuilder();
            s.Append(schema).Append('|').Append(nextId).Append('|').Append(nation).Append(victorious ? "+" : "").Append('|');
            Numbers(s, resources);
            foreach (Building b in buildings) {
                s.Append(b.id).Append(',').Append(b.type).Append(',').Append(b.level).Append(',').Append(b.x).Append(',')
                        .Append(b.y).Append(',').Append(b.turn).Append(',').Append(b.since).Append(',').Append(b.until).Append(b.sprung ? "!" : "");
                Under(s, b.errand);
                if (b.job != null) {
                    s.Append(',').Append(b.job.startedAt).Append(',').Append(b.job.endsAt).Append(',');
                    Numbers(s, b.job.paid);
                    s.Append(b.job.rest > 0 ? "+" + b.job.rest : "");
                }
                s.Append(';');
            }
            s.Append('|');
            Numbers(s, stock);
            Numbers(s, unitLevels);
            foreach (KeyValuePair<string, Queue> q in queues) {
                s.Append(q.Key).Append('@').Append(q.Value.since).Append(':');
                foreach (Batch b in q.Value.batches) {
                    s.Append(b.item).Append('*').Append(b.count).Append('/').Append(b.eachMs).Append('/');
                    Numbers(s, b.paidEach);
                }
            }
            s.Append('|');
            if (study != null) {
                s.Append(study.unit).Append(',').Append(study.startedAt).Append(',').Append(study.endsAt).Append(',');
                Numbers(s, study.paid);
            }
            s.Append('|');
            foreach (int plot in land) {
                s.Append(plot).Append(',');
            }
            foreach (Clearing clearing in clearings) {
                s.Append('+').Append(clearing.plot).Append(',').Append(clearing.startedAt).Append(',').Append(clearing.endsAt).Append(',');
                Numbers(s, clearing.paid);
            }
            s.Append('|');
            foreach (Guest g in guests) {
                s.Append(g.unit).Append(',').Append(g.level).Append(',').Append(g.count).Append(',').Append(g.from).Append(g.nation == "" ? "" : "," + g.nation).Append(';');
            }
            Numbers(s, warLoot);
            s.Append('|');
            Numbers(s, stats);
            s.Append(string.Join(",", claimed)).Append('|');
            Numbers(s, achieved);
            Numbers(s, missionStars);
            Numbers(s, missionLoot);
            Numbers(s, learned);
            foreach (KeyValuePair<string, Lesson> l in lessons) {
                s.Append(l.Key).Append(':').Append(l.Value.subject).Append(',').Append(l.Value.startedAt).Append(',')
                        .Append(l.Value.endsAt).Append(',');
                Numbers(s, l.Value.paid);
            }
            foreach (Find f in finds) {
                s.Append(f.id).Append(',').Append(f.house).Append(',').Append(f.kind).Append(',').Append(f.rank).Append(',').Append(f.wing);
                for (int i = 0; i < f.traits.Count; i++) {
                    s.Append(',').Append(f.traits[i]).Append('/').Append(f.tiers[i]);
                }
                foreach (int level in f.levels) {
                    s.Append('+').Append(level);
                }
                s.Append(',').Append(f.redrawn).Append(',').Append(f.pick).Append(',').Append(f.mythical ? 1 : 0).Append(',').Append(f.until).Append(',').Append(f.turns).Append(';');
            }
            Numbers(s, arranged);
            foreach (Arrangement one in arrangements) {
                s.Append(one.hall).Append(one.number);
                foreach (int id in one.artifacts) {
                    s.Append(',').Append(id);
                }
                s.Append('/');
                foreach (int id in one.honored) {
                    s.Append(',').Append(id);
                }
                s.Append(';');
            }
            s.Append('|').Append(racks).Append(',').Append(chestAt).Append(',').Append(nextVisit).Append(',').Append(visits).Append(',').Append(received).Append(',').Append(offerFor).Append(',').Append(string.Join("/", offers)).Append('|');
            Numbers(s, met);
            s.Append(milestones).Append('|');
            Numbers(s, fused);
            foreach (KeyValuePair<string, General> c in generals) {
                s.Append(c.Key).Append(',').Append(c.Value.level).Append(',').Append(c.Value.restUntil).Append(c.Value.trained ? '!' : ';');
            }
            s.Append(leader).Append('|');
            Numbers(s, commanders);
            foreach (Detachment d in detachments) {
                s.Append(d.leader).Append(':');
                Numbers(s, d.troops);
            }
            s.Append(loadout).Append(',').Append(string.Join(",", directives)).Append(fuelled ? '!' : '|');
            foreach (Piece p in pieces) {
                s.Append(p.id).Append(',').Append(p.kind).Append(',').Append(p.level).Append(',').Append(p.on).Append(',').Append(p.place).Append(';');
            }
            foreach (Line l in lines) {
                s.Append(l.material).Append('@').Append(l.since).Append(';');
            }
            foreach (Assembly o in assemblies) {
                s.Append(o.id).Append(',').Append(o.part).Append(',').Append(o.count).Append(',').Append(o.startedAt).Append(',').Append(o.endsAt).Append(',');
                Numbers(s, o.paidEach);
            }
            s.Append(tracked).Append(',').Append(trackedPiece).Append('|');
            Numbers(s, laws);
            s.Append(lawDay).Append(',').Append(lawCount).Append(',').Append(lawTimes).Append(',').Append(lawPoints).Append('|');
            Numbers(s, helpAt);
            s.Append(rank).Append(',').Append(allianceRank).Append(',').Append(allianceLevel).Append('|');
            foreach (Boost b in boosts) {
                s.Append(b.item).Append(',').Append(b.until).Append(',').Append(b.uses).Append(';');
            }
            Numbers(s, bag);
            s.Append(truceMs).Append('|');
            Numbers(s, cargo);
            foreach (Voyage o in voyages) {
                s.Append(o.to).Append(',').Append(o.renewAt).Append(',').Append(o.startedAt).Append(',').Append(o.endsAt).Append(',')
                        .Append(o.general).Append(',').Append(o.back ? 1 : 0).Append(';');
            }
            s.Append('|').Append(goalDay).Append(',').Append(goalEra).Append(',');
            Numbers(s, goalFrom);
            s.Append(string.Join(",", goalsPaid)).Append(',').Append(goalChest ? 1 : 0).Append(',').Append(strikeDay).Append(',').Append(strikesUsed)
                    .Append(',').Append(strikesMore).Append(',').Append(strikeStars).Append(',').Append(victoryStars).Append(',').Append(victoryMedals).Append(',').Append(victoryAt)
                    .Append(',').Append(broken).Append(',').Append((guestsRest ? 1 : 0) + (generalsRest ? 2 : 0)).Append(',').Append(boatAt).Append(',').Append(league);
            s.Append('|').Append(string.Join(",", formed)).Append(',').Append(warDay).Append('|');
            foreach (KeyValuePair<string, Spots> p in plans) {
                s.Append(p.Key).Append(':');
                foreach (KeyValuePair<int, int> spot in p.Value) {
                    s.Append(spot.Key).Append('=').Append(spot.Value).Append(',');
                }
            }
            s.Append(warPlan).Append('|');
            foreach (Thing t in things) {
                s.Append(t.id).Append(',').Append(t.kind).Append(',').Append(t.x).Append(',').Append(t.y).Append(',').Append(t.left).Append(',').Append(t.brings).Append(',').Append(t.until);
                Under(s, t.errand);
                s.Append(';');
            }
            Numbers(s, comesAt);
            s.Append(herd > 0 ? "h" + herd : "");
            Numbers(s, droppedAt);
            s.Append(envoys).Append(',').Append(envoyAt).Append(',').Append(wildSeed).Append(',').Append(paved).Append(',').Append(toll).Append(',').Append(tollSince);
            if (paving != null) {
                s.Append(',').Append(paving.startedAt).Append(',').Append(paving.endsAt).Append(',');
                Numbers(s, paving.paid);
            }
            s.Append('|').Append(deposit).Append(',').Append(deposited).Append(',').Append(depositAt).Append('|').Append(string.Join(",", desks)).Append('|');
            Numbers(s, lost);
            s.Append(treatyAt).Append(towerAt > 0 ? "t" + towerAt : "").Append('|').Append(luck).Append('|').Append(keptXp);
            if (bestXp.Count > 0) {
                s.Append('|');
                Numbers(s, bestXp);
            }
            if (secondStudy != null) {
                s.Append('|').Append(secondStudy.unit).Append(',').Append(secondStudy.startedAt).Append(',').Append(secondStudy.endsAt).Append(',');
                Numbers(s, secondStudy.paid);
            }
            if (stationed != "") {
                s.Append("|p").Append(stationed);
            }
            return s.ToString();
        }

        private static void Under(StringBuilder s, Errand e) {
            if (e != null) {
                s.Append('@').Append(e.startedAt).Append(',').Append(e.endsAt);
            }
        }

        private static void Numbers<T>(StringBuilder s, SortedDictionary<string, T> map) {
            foreach (KeyValuePair<string, T> e in map) {
                s.Append(e.Key).Append('=').Append(e.Value).Append(',');
            }
            s.Append('|');
        }
    }
}
