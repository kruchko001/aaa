// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Haste.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Time and Crowns: work that is finished at once, speed-ups and manuals from the Archive, whatever is missing for a price, a second
    /// place for lessons, Peace Treaties, and troops that are trained again after a battle.</summary>
    public sealed class Haste {
        public const string ARCHIVE = "archive";
        /// <summary>What can be hurried: a building by its number, new land by its plot, the roads, an upgrade of troops, the lesson in a house, a queue, or an order in the Manufactory.</summary>
        public const string BUILDING = "building";
        public const string CLEARING = "land";
        public const string PAVING = "paving";
        public const string STUDY = "study";
        /// <summary>What the building of an event sends next.</summary>
        public const string SENDING = "sending";
        public const string QUEUE = "queue:";
        private const int QUEUE_NAME = 6;
        /// <summary>Added to the name of a house for its second place for lessons.</summary>
        public const string SECOND = "+";
        /// <summary>The upgrade at the second place of the Blacksmith.</summary>
        public const string SECOND_STUDY = STUDY + SECOND;
        /// <summary>With the name of a general: how long he still recovers.</summary>
        public const string REST = "rest:";
        private const int REST_NAME = 5;
        /// <summary>Whoever is out on the land, or at a Fruit Tree or a Gold Mine, by the number of what they have gone to.</summary>
        public const string ERRAND = "errand";
        /// <summary>A Fruit Tree or a Gold Mine that has been visited and is not ripe again yet.</summary>
        public const string RIPENING = "ripening";
        /// <summary>An expedition that is under way, by its slot at the Dock.</summary>
        public const string VOYAGE = "voyage";

        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly HasteDef def;
        private readonly VillageRules rules;

        internal Haste(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.haste;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ time

        /// <summary>Crowns for so much time, whatever it is that takes it.</summary>
        public long CrownsForAll(long ms) {
            return ms <= 0 ? 0 : Along(def.steps, (ms + 999) / 1000);
        }

        /// <summary>Crowns for so much time. The last minutes are free.</summary>
        public long CrownsFor(long ms) {
            long seconds = (ms + 999) / 1000;
            if (seconds <= def.free) {
                return 0;
            }
            return Along(def.steps, seconds <= 2L * def.free ? seconds - def.free : seconds); // so that the price does not begin with a leap
        }

        /// <summary>Crowns for so much: in straight lines from step to step, rounded up, and beyond the last one no more.</summary>
        private static long Along(List<RateDef> steps, long amount) {
            RateDef before = steps[0];
            foreach (RateDef step in steps) {
                if (amount <= step.of) {
                    long whole = Math.Max(1, step.of - before.of);
                    return before.crowns + ((amount - before.of) * (step.crowns - before.crowns) + whole - 1) / whole;
                }
                before = step;
            }
            return before.crowns;
        }

        /// <summary>What it costs to end this kind of work so long before its time. Of the price for the time, a general who recovers takes only a part.</summary>
        public long CrownsToEnd(Village v, string what, long ms) {
            long free = FreeMs(v, what);
            long all = free == 0 ? CrownsForAll(ms) : ms <= free ? 0 : CrownsFor(ms);
            return all > 0 && what.StartsWith(REST) ? Math.Max(1, all / content.growth.rest.crownsPart) : all;
        }

        /// <summary>So long before its end this kind of work can be ended for nothing: whatever is built, cleared, upgraded or learned, what comes out of the Vault, and the rest of a general. Not the lessons
        /// of the University, nor what is trained, made or sent, nor anybody or anything out on the land or at sea.</summary>
        public long FreeMs(Village v, string what) {
            if (what.StartsWith(Growth.UNIVERSITY) || what.StartsWith(QUEUE) || what == Manufactory.ORDER || what == SENDING || what == ERRAND || what == RIPENING || what == VOYAGE) {
                return 0;
            }
            return Math.Max(def.free * 1000L, rules.growth.Sum(v, VillageRules.FREE, false) * 60_000L);
        }

        /// <summary>How long this work still takes, 0 if there is none.</summary>
        public long Left(Village v, string what, int building, long now) {
            long ends = 0;
            if (what == BUILDING) {
                Village.Building b = v.At(building);
                ends = b == null || b.job == null ? 0 : b.job.endsAt;
            } else if (what == CLEARING) {
                Village.Clearing c = rules.ClearingAt(v, building);
                ends = c == null ? 0 : c.endsAt;
            } else if (what == PAVING) {
                ends = v.paving == null ? 0 : v.paving.endsAt;
            } else if (what == STUDY) {
                ends = v.study == null ? 0 : v.study.endsAt;
            } else if (what == SECOND_STUDY) {
                ends = v.secondStudy == null ? 0 : v.secondStudy.endsAt;
            } else if (what.StartsWith(REST)) {
                string general = what.Substring(REST_NAME);
                ends = !v.generals.ContainsKey(general) || rules.voyages.Has(v, general) ? 0 : v.generals.Get(general).restUntil;
            } else if (what == Depot.VAULT) {
                ends = Depot.OutAt(v);
            } else if (what == SENDING) {
                Village.Building house = v.At(building);
                ends = house == null || !rules.eventBuildings.Hurries(house) ? 0 : rules.eventBuildings.ReadyAt(house);
            } else if (what == ERRAND) {
                Village.Errand e = rules.land.Errand(v, building);
                ends = e == null ? 0 : e.endsAt;
            } else if (what == RIPENING) {
                Village.Building tree = v.At(building);
                ends = tree == null || tree.level == 0 || tree.errand != null || content.Thing(tree.type) == null ? 0 : rules.land.RipeAt(v, tree);
            } else if (what == VOYAGE) {
                ends = rules.voyages.HomeAt(v, building);
            } else if (what == Manufactory.ORDER) {
                Village.Assembly o = Manufactory.Order(v, building);
                ends = o == null ? 0 : o.endsAt;
            } else if (what.StartsWith(QUEUE)) {
                Village.Queue q = v.queues.Get(what.Substring(QUEUE_NAME));
                if (q != null && q.batches.Count > 0) {
                    ends = q.since;
                    foreach (Village.Batch b in q.batches) {
                        ends += b.count * b.eachMs;
                    }
                }
            } else if (v.lessons.ContainsKey(what)) {
                ends = v.lessons.Get(what).endsAt;
            }
            return Math.Max(0, ends - now);
        }

        private void Hurry(Village v, string what, int building, long ms) {
            if (what == BUILDING) {
                v.At(building).job.endsAt -= ms;
            } else if (what == CLEARING) {
                rules.ClearingAt(v, building).endsAt -= ms;
            } else if (what == PAVING) {
                v.paving.endsAt -= ms;
            } else if (what == STUDY) {
                v.study.endsAt -= ms;
            } else if (what == SECOND_STUDY) {
                v.secondStudy.endsAt -= ms;
            } else if (what.StartsWith(REST)) {
                v.generals.Get(what.Substring(REST_NAME)).restUntil -= ms;
            } else if (what == Depot.VAULT) {
                v.depositAt += ms;
            } else if (what == SENDING) {
                v.At(building).since -= ms;
            } else if (what == ERRAND) {
                rules.land.Errand(v, building).endsAt -= ms;
            } else if (what == RIPENING) {
                v.At(building).since = 0; // whatever makes it rest longer from now on, this has been paid for
            } else if (what == VOYAGE) {
                rules.voyages.Sooner(v, building, ms);
            } else if (what == Manufactory.ORDER) {
                Manufactory.Order(v, building).endsAt -= ms;
            } else if (what.StartsWith(QUEUE)) {
                v.queues.Get(what.Substring(QUEUE_NAME)).since -= ms;
            } else {
                v.lessons.Get(what).endsAt -= ms;
            }
        }

        /// <summary>target is the work, for a building with its number.</summary>
        internal string Finish(Village v, PlayerAction a, long now) {
            long ms = Left(v, a.target, a.building, now);
            if (ms == 0) {
                return VillageRules.NOTHING_THERE;
            }
            string gate = rules.Pay(v, Crowns(CrownsToEnd(v, a.target, ms)), 1);
            if (gate == VillageRules.OK) {
                Hurry(v, a.target, a.building, ms);
                v.Count("hurried", 1);
                rules.Settle(v, now);
                Claim(v, a.target, now);
            }
            return gate;
        }

        /// <summary>Work that keeps citizens busy and can be ended for Crowns: what Finish calls it, and who is free then.</summary>
        public sealed class Hold {
            public string what = "";
            public int building;
            public int citizens;
            public long crowns;
        }

        private void Join(Village v, List<Hold> all, string what, int building, int citizens, long now) {
            if (citizens > 0) {
                Hold h = new Hold();
                h.what = what;
                h.building = building;
                h.citizens = citizens;
                h.crowns = CrownsToEnd(v, what, Left(v, what, building, now));
                all.Add(h);
            }
        }

        /// <summary>What has to end so that so many more citizens are free: the cheapest first, and one after the other until there are enough. Null if all of it is not enough.</summary>
        public List<Hold> ToFree(Village v, long lack, long now) {
            List<Hold> all = new();
            foreach (Village.Building b in v.buildings) {
                if (b.job != null) {
                    Join(v, all, BUILDING, b.id, rules.Workers(v, content.Building(b.type), b.level + 1), now);
                }
                if (b.errand != null) {
                    Join(v, all, ERRAND, b.id, content.Thing(b.type).workers, now);
                }
            }
            foreach (Village.Thing t in v.things) {
                if (t.errand != null) {
                    Join(v, all, ERRAND, t.id, content.Thing(t.kind).workers, now);
                }
            }
            foreach (Village.Clearing c in v.clearings) {
                Join(v, all, CLEARING, c.plot, rules.land.Clearers(v), now);
            }
            if (v.paving != null) {
                Join(v, all, PAVING, 0, rules.Workers(v, content.Building(Land.ROAD), v.paved + 1), now);
            }
            foreach (KeyValuePair<string, Village.Lesson> e in v.lessons) {
                Join(v, all, e.Key, 0, rules.growth.Helpers(v, e.Value.subject), now);
            }
            for (int x = 0; x < v.voyages.Count; x++) {
                Join(v, all, VOYAGE, x, rules.voyages.HomeAt(v, x) > 0 ? rules.voyages.Crew(v) : 0, now);
            }
            List<Hold> ends = new();
            for (long free = 0; free < lack;) {
                Hold next = null;
                foreach (Hold h in all) {
                    next = next == null || h.crowns < next.crowns ? h : next;
                }
                if (next == null) {
                    return null;
                }
                all.Remove(next);
                ends.Add(next);
                free += next.citizens;
            }
            return ends;
        }

        public static Bag Crowns(long amount) {
            Bag price = new();
            if (amount > 0) {
                price[Goods.CROWNS] = amount;
            }
            return price;
        }

        /// <summary>What a speed-up takes off, with whatever the Archive adds.</summary>
        public long MinutesMs(Village v, ItemDef item) {
            int more = 0;
            foreach (Village.Building b in v.buildings) {
                more = b.type == ARCHIVE && b.level > 0 ? Math.Max(more, content.Building(ARCHIVE).At(b.level).speeds) : more;
            }
            return VillageRules.Portion(item.minutes * 60_000L, 100 + more);
        }

        /// <summary>Whether a speed-up is good for this work. What others send does not come sooner for it, nor does anybody or anything out on the land. Those for learning are for the Library, the University, the
        /// Blacksmith, the Generals and the drone; an Artifact and a commander come sooner with those for any work only.</summary>
        public static bool Suits(ItemDef item, string what) {
            bool builds = what == BUILDING || what == CLEARING || what == PAVING;
            bool learns = !builds && !what.StartsWith(QUEUE) && what != Manufactory.ORDER && what != VOYAGE && what != Museum.HOUSE && what != Command.LESSON;
            return what != SENDING && what != Depot.VAULT && !what.StartsWith(REST) && what != ERRAND && what != RIPENING && (item.speeds == "any" || item.speeds == BUILDING && builds || item.speeds == STUDY && learns);
        }

        /// <summary>item is the speed-up, target the work. No more of them are used than it takes.</summary>
        internal string Speed(Village v, PlayerAction a, long now) {
            ItemDef item = content.Item(a.item);
            if (item == null || item.minutes == 0 || a.count < 1 || !Suits(item, a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            long ms = Left(v, a.target, a.building, now);
            int have = v.bag.Or(item.id, 0);
            if (ms == 0 || have == 0) {
                return VillageRules.NOTHING_THERE;
            }
            long each = MinutesMs(v, item);
            int used = (int)Math.Min(Math.Min(have, a.count), (ms + each - 1) / each);
            Take(v, item.id, used);
            Hurry(v, a.target, a.building, Math.Min(ms, used * each));
            v.Count("hurried", 1);
            rules.Settle(v, now);
            Claim(v, a.target, now);
            return VillageRules.OK;
        }

        /// <summary>Whoever brings the Blacksmith to an end by hand has claimed the new level with that.</summary>
        private void Claim(Village v, string what, long now) {
            if (what.StartsWith(STUDY)) {
                rules.ClaimStudy(v, now);
            }
        }

        /// <summary>Out of the inventory.</summary>
        public static void Take(Village v, string item, int count) {
            int left = v.bag.Or(item, 0) - count;
            if (left > 0) {
                v.bag[item] = left;
            } else {
                v.bag.Remove(item);
            }
        }

        // ------------------------------------------------------------------ manuals

        /// <summary>Bastions are raised by the price alone.</summary>
        public static bool ByManual(BuildingDef def) {
            return def.Is("wall") && def.id != "bastion";
        }

        /// <summary>building is a piece of wall, and count and item say what is raised with it, as when it is upgraded; or item is a general. The manuals are used up. It takes as many free
        /// citizens as the upgrade.</summary>
        internal string Study(Village v, PlayerAction a, ItemDef manual, long now) {
            if (manual.manual == "wall") {
                Village.Building b = v.At(a.building);
                if (b == null || !ByManual(content.Building(b.type)) || b.level == 0) {
                    return VillageRules.BAD_REQUEST;
                }
                int next = b.level + 1;
                BuildingDef def = content.Building(b.type);
                if (next > def.levels.Count) {
                    return VillageRules.MAX_LEVEL;
                }
                if (def.At(next).era > rules.Era(v)) {
                    return VillageRules.ERA_REQUIRED;
                }
                List<Village.Building> pieces = rules.Alike(v, b, a);
                int asked = pieces.Count * WallManuals(v, next);
                if (v.bag.Or(manual.id, 0) < asked) {
                    return VillageRules.NOTHING_THERE;
                }
                if (!rules.Hands(v, rules.Workers(v, def, next))) {
                    return VillageRules.NO_CITIZEN;
                }
                foreach (Village.Building each in pieces) {
                    each.level = next;
                }
                Take(v, manual.id, asked - 1);
                v.stats["level:" + b.type] = Math.Max(next, v.stats.Or("level:" + b.type, 0));
            } else {
                UnitDef u = content.Unit(a.item);
                if (u == null || !u.general || !v.generals.ContainsKey(a.item)) {
                    return VillageRules.BAD_REQUEST;
                }
                string gate = rules.growth.LessonGate(v, a.item);
                if (gate != VillageRules.OK) {
                    return gate;
                }
                if (rules.growth.BusyWith(v, a.item)) {
                    return VillageRules.BUSY;
                }
                if (rules.voyages.Has(v, a.item)) {
                    return VillageRules.GENERAL_AWAY;
                }
                int asked = Manuals(v.generals.Get(a.item).level + 1);
                if (v.bag.Or(manual.id, 0) < asked) {
                    return VillageRules.NOTHING_THERE;
                }
                v.generals.Get(a.item).level++;
                Take(v, manual.id, asked - 1);
            }
            Take(v, manual.id, 1);
            return VillageRules.OK;
        }

        /// <summary>So many Wall Upgrade Manuals bring a piece to this level.</summary>
        public int WallManuals(Village v, int level) {
            int count = content.depot.wallManuals[Math.Min(level, content.depot.wallManuals.Count) - 1];
            return Math.Max(1, count - rules.growth.Sum(v, "manuals:wall", false));
        }

        /// <summary>So many General Upgrade Manuals bring a general to this level.</summary>
        public int Manuals(int level) {
            int count = 1;
            foreach (Content.ManualsDef m in content.growth.manuals) {
                count = m.from <= level ? m.count : count;
            }
            return count;
        }

        // ------------------------------------------------------------------ whatever is missing

        /// <summary>What the town lacks for this price.</summary>
        public Bag Missing(Village v, Bag price, int times) {
            Bag lacks = new();
            foreach (KeyValuePair<string, long> e in price) {
                long lack = e.Value * times - v.Amount(e.Key);
                if (lack > 0) {
                    lacks[e.Key] = lack;
                }
            }
            return lacks;
        }

        /// <summary>What that costs in Crowns; -1 if something of it cannot be bought.</summary>
        public long Worth(Village v, Bag lacks) {
            long crowns = 0;
            foreach (KeyValuePair<string, long> e in lacks) {
                List<RateDef> steps = def.buys.Get(e.Key);
                long made = rules.manufactory.CrownsFor(v, e.Key, e.Value);
                if (steps != null) {
                    crowns += Along(steps, e.Value);
                } else if (def.goods.ContainsKey(e.Key)) {
                    crowns += e.Value * def.goods.Get(e.Key);
                } else if (def.tenths.ContainsKey(e.Key)) {
                    crowns += (e.Value * def.tenths.Get(e.Key) + 5) / 10;
                } else if (made >= 0) {
                    crowns += made;
                } else {
                    return -1;
                }
            }
            return crowns;
        }

        /// <summary>Whether the stores could hold what is missing. With troops, tactics, the drone, donations and laws Crowns make up for no more than that; with whatever is built or learned it does not matter.</summary>
        public bool Holds(Village v, Bag lacks) {
            foreach (KeyValuePair<string, long> e in lacks) {
                if (e.Value > rules.Storage(v, e.Key)) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>Buys what an action has just been refused for; lacks then says what came. False if that cannot be, or if it costs clearly more than the player has said yes to: raiders may have been there
        /// since then. A little more or less is only the time that has gone by. held: no more than the stores could hold.</summary>
        public bool TopUp(Village v, Bag lacks, long agreed, bool held) {
            long crowns = lacks == null || lacks.Count == 0 || held && !Holds(v, lacks) ? -1 : Worth(v, lacks);
            if (crowns < 0 || v.Amount(Goods.CROWNS) < crowns || agreed > 0 && crowns > agreed + agreed / 10 + 1) {
                return false;
            }
            foreach (string what in new List<string>(lacks.Keys)) {
                lacks[what] = rules.manufactory.Whole(what, lacks.Get(what));
            }
            v.resources[Goods.CROWNS] = v.Amount(Goods.CROWNS) - crowns;
            foreach (KeyValuePair<string, long> e in lacks) { // it is spent at once, so it needs no room
                v.resources[e.Key] = v.Amount(e.Key) + e.Value;
            }
            return true;
        }

        /// <summary>The action was refused for another reason: everything goes back.</summary>
        internal void GiveBack(Village v, Bag lacks) {
            long crowns = Worth(v, lacks);
            foreach (KeyValuePair<string, long> e in lacks) {
                v.resources[e.Key] = v.Amount(e.Key) - e.Value;
            }
            v.resources[Goods.CROWNS] = v.Amount(Goods.CROWNS) + crowns;
        }

        // ------------------------------------------------------------------ what else Crowns are good for

        /// <summary>Houses in which a second lesson can be given, and the Blacksmith for a second upgrade.</summary>
        public static bool Desks(string house) {
            return house == "library" || house == "university" || house == "dronefactory" || house == VillageRules.BLACKSMITH;
        }

        internal string Desk(Village v, PlayerAction a) {
            if (!Desks(a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            if (!rules.Standing(v, a.target)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.desks.Contains(a.target)) {
                return VillageRules.ALREADY_DONE;
            }
            string gate = rules.Pay(v, Crowns(def.desk), 1);
            if (gate == VillageRules.OK) {
                v.desks.Add(a.target);
            }
            return gate;
        }

        /// <summary>x says which. The server refuses it while there is peace already; it alone knows that.</summary>
        internal string Treaty(Village v, PlayerAction a, long now) {
            if (a.x < 0 || a.x >= def.treaties.Count) {
                return VillageRules.BAD_REQUEST;
            }
            if (v.treatyAt > now) {
                return VillageRules.NOT_DONE;
            }
            TreatyDef t = def.treaties[a.x];
            string gate = rules.Pay(v, Crowns(t.crowns), 1);
            if (gate == VillageRules.OK) {
                v.truceMs += t.days * DAY_MS;
                v.treatyAt = now + t.wait * DAY_MS;
            }
            return gate;
        }

        // ------------------------------------------------------------------ troops that did not come back

        /// <summary>Whether a blessing brings them back at once and for nothing.</summary>
        public bool Instant(Village v) {
            return rules.growth.Sum(v, "retrain", false) > 0;
        }

        /// <summary>Those who fell last are trained again, as many as there is room for: in the quarters, and unless they come at once in the queue as well.</summary>
        public Tally Replacements(Village v) {
            Tally can = new();
            Tally room = new();
            Tally line = new();
            Tally orders = new();
            foreach (KeyValuePair<string, int> e in v.lost) {
                string hall = rules.FacilityOf(e.Key);
                string facility = VillageRules.Quarters(hall);
                int space = Math.Max(1, rules.SpaceOf(v, e.Key));
                int free = room.ContainsKey(facility) ? room.Get(facility) : rules.Capacity(v, facility) - rules.UsedCapacity(v, facility);
                int count = !Instant(v) && rules.Resting(v, facility) ? 0 : Math.Max(0, Math.Min(e.Value, free / space));
                if (!Instant(v) && rules.TrainMs(v, e.Key) > 0) {
                    Village.Queue q = v.queues.Get(hall);
                    int waits = line.ContainsKey(hall) ? line.Get(hall) : rules.QueueRoom(v, hall) - rules.Queued(v, hall);
                    int places = orders.ContainsKey(hall) ? orders.Get(hall) : VillageRules.MAX_BATCHES - (q == null ? 0 : q.batches.Count);
                    bool joins = !orders.ContainsKey(hall) && q != null && rules.Joins(v, q, e.Key);
                    count = places > 0 || joins ? Math.Max(0, Math.Min(count, waits / space)) : 0;
                    if (count > 0) {
                        line[hall] = waits - count * space;
                        orders[hall] = joins ? places : places - 1;
                    }
                }
                if (rules.TrainPrice(v, e.Key) == null) {
                    count = 0;
                }
                room[facility] = free - count * space;
                if (count > 0) {
                    can[e.Key] = count;
                }
            }
            return can;
        }

        /// <summary>The house that trains one of them, but only when it has been raised; empty if nobody waits for that.</summary>
        public string Closed(Village v) {
            foreach (string id in v.lost.Keys) {
                if (!Instant(v) && rules.Resting(v, rules.FacilityOf(id))) {
                    return rules.FacilityOf(id);
                }
            }
            return "";
        }

        public Bag ReplacePrice(Village v, Tally who) {
            Bag all = new();
            if (Instant(v)) {
                return all;
            }
            foreach (KeyValuePair<string, int> e in who) {
                foreach (KeyValuePair<string, long> p in rules.TrainPrice(v, e.Key)) {
                    all.Plus(p.Key, p.Value * e.Value);
                }
            }
            return all;
        }

        internal string Retrain(Village v, long now) {
            if (rules.Era(v) < def.retrainEra) {
                return VillageRules.ERA_REQUIRED;
            }
            if (v.lost.Count == 0) {
                return VillageRules.NOTHING_THERE;
            }
            Tally who = Replacements(v);
            if (who.Count == 0) {
                return Closed(v) == "" ? VillageRules.CAPACITY : VillageRules.BUSY;
            }
            string gate = rules.Pay(v, ReplacePrice(v, who), 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            foreach (KeyValuePair<string, int> e in who) {
                if (Instant(v)) {
                    v.stock.Plus(e.Key, e.Value);
                } else {
                    rules.Enqueue(v, e.Key, e.Value, now);
                }
            }
            foreach (string item in new List<string>(v.lost.Keys)) {
                Replaced(v, item, who.Or(item, 0));
            }
            return VillageRules.OK;
        }

        /// <summary>So many of the fallen are trained again. For the others there may be room later, unless nobody trains them any more.</summary>
        internal void Replaced(Village v, string item, int count) {
            int still = v.lost.Or(item, 0) - count;
            if (still > 0 && rules.TrainPrice(v, item) != null) {
                v.lost[item] = still;
            } else {
                v.lost.Remove(item);
            }
        }
    }
}
