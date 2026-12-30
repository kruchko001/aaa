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

        /// <summary>What it costs to end this kind of work so long before its time.</summary>
        public long CrownsToEnd(Village v, string what, long ms) {
            long free = FreeMs(v, what);
            return free == 0 ? CrownsForAll(ms) : ms <= free ? 0 : CrownsFor(ms);
        }

        /// <summary>So long before its end this kind of work can be ended for nothing: whatever is built, cleared, or learned in the Library and at the Blacksmith, and nothing else.</summary>
        public long FreeMs(Village v, string what) {
            bool open = what == BUILDING || what == CLEARING || what == PAVING || what == STUDY || what.StartsWith(Growth.LIBRARY);
            if (!open) {
                return 0;
            }
            long usual = def.free * 1000L;
            return what == BUILDING ? Math.Max(usual, rules.growth.Sum(v, VillageRules.FREE, false) * 60_000L) : usual;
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
            } else if (what == Depot.VAULT) {
                ends = Depot.OutAt(v);
            } else if (what == SENDING) {
                Village.Building house = v.At(building);
                ends = house == null || !rules.eventBuildings.Hurries(house) ? 0 : rules.eventBuildings.ReadyAt(house);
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
            } else if (what == Depot.VAULT) {
                v.depositAt += ms;
            } else if (what == SENDING) {
                v.At(building).since -= ms;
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

        /// <summary>Whether a speed-up is good for this work. What others send does not come sooner for it.</summary>
        public static bool Suits(ItemDef item, string what) {
            bool builds = what == BUILDING || what == CLEARING || what == PAVING;
            bool learns = !builds && !what.StartsWith(QUEUE) && what != Manufactory.ORDER;
            return what != SENDING && what != Depot.VAULT && (item.speeds == "any" || item.speeds == BUILDING && builds || item.speeds == STUDY && learns);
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
            if (what == STUDY) {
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

        /// <summary>building is a wall, or target a general. The manual is used up.</summary>
        internal string Study(Village v, PlayerAction a, ItemDef manual, long now) {
            if (manual.manual == "wall") {
                Village.Building b = v.At(a.building);
                if (b == null || !content.Building(b.type).Is("wall") || b.level == 0) {
                    return VillageRules.BAD_REQUEST;
                }
                if (b.level >= content.Building(b.type).levels.Count) {
                    return VillageRules.MAX_LEVEL;
                }
                if (content.Building(b.type).At(b.level + 1).era > rules.Era(v)) {
                    return VillageRules.ERA_REQUIRED;
                }
                int asked = WallManuals(v, b.level);
                if (v.bag.Or(manual.id, 0) < asked) {
                    return VillageRules.NOTHING_THERE;
                }
                b.level++;
                Take(v, manual.id, asked - 1);
                v.stats["level:" + b.type] = Math.Max(b.level, v.stats.Or("level:" + b.type, 0));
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

        /// <summary>So many Wall Upgrade Manuals bring a piece of this level to the next one.</summary>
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
                } else if (made >= 0) {
                    crowns += made;
                } else {
                    return -1;
                }
            }
            return crowns;
        }

        /// <summary>Buys what an action has just been refused for; lacks then says what came. False if that cannot be.</summary>
        internal bool TopUp(Village v, Bag lacks) {
            long crowns = lacks == null || lacks.Count == 0 ? -1 : Worth(v, lacks);
            if (crowns < 0 || v.Amount(Goods.CROWNS) < crowns) {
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

        /// <summary>Houses in which a second lesson can be given.</summary>
        public static bool Desks(string house) {
            return house == "library" || house == "university" || house == "dronefactory";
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
                v.treatyAt = now + Math.Max(0, t.wait * 24 - rules.growth.Sum(v, "truce:sooner", false)) * HOUR_MS;
            }
            return gate;
        }

        // ------------------------------------------------------------------ troops that did not come back

        /// <summary>Whether a blessing brings them back at once and for nothing.</summary>
        public bool Instant(Village v) {
            return rules.growth.Sum(v, "retrain", false) > 0;
        }

        /// <summary>Those who fell last are trained again, as many as there is room for.</summary>
        public Tally Replacements(Village v) {
            Tally can = new();
            Tally room = new();
            foreach (KeyValuePair<string, int> e in v.lost) {
                string facility = VillageRules.Quarters(rules.FacilityOf(e.Key));
                int space = Math.Max(1, rules.SpaceOf(v, e.Key));
                int free = room.ContainsKey(facility) ? room.Get(facility) : rules.Capacity(v, facility) - rules.UsedCapacity(v, facility);
                int count = Math.Max(0, Math.Min(e.Value, free / space));
                room[facility] = free - count * space;
                if (count > 0 && rules.TrainPrice(v, e.Key) != null) {
                    can[e.Key] = count;
                }
            }
            return can;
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
            if (v.lost.Count == 0) {
                return VillageRules.NOTHING_THERE;
            }
            Tally who = Replacements(v);
            if (who.Count == 0) {
                return VillageRules.CAPACITY;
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
            v.lost.Clear();
            return VillageRules.OK;
        }
    }
}
