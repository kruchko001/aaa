// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Laws.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Alliance laws. The alliance collects the Research Points on the server; a town knows the levels it was last told and
    /// has a share in them while it has a Parliament of its own and an alliance.</summary>
    public sealed class Laws {
        public const string PARLIAMENT = "parliament";
        public const string BUILDING = "building";
        public const string LIBRARY = "library";
        public const string UNIVERSITY = "university";

        public const int DICE = 10_000;
        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly LawsDef def;
        private readonly VillageRules rules;

        internal Laws(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.laws;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ what they give

        /// <summary>Everything the laws of the alliance give of one kind, nothing without a Parliament.</summary>
        public int Sum(Village v, string kind) {
            if (v.laws.Count == 0 || !rules.Standing(v, PARLIAMENT)) {
                return 0;
            }
            int total = 0;
            foreach (KeyValuePair<string, int> e in v.laws) {
                LawDef law = content.Law(e.Key);
                if (law != null) {
                    total += Growth.Risen(law.gives, kind, e.Value);
                }
            }
            return total;
        }

        /// <summary>Whether the laws before this one have come far enough. passed are the levels of the alliance.</summary>
        public bool Open(Tally passed, LawDef law) {
            foreach (string before in law.after) {
                if (passed.Or(before, 0) < def.nextAt) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>Research Points that this level asks for.</summary>
        public int PointsFor(LawDef law, int level) {
            return law.points[level - 1];
        }

        /// <summary>Whether every law has reached its last level.</summary>
        public bool Complete(Village v) {
            foreach (LawDef law in def.laws) {
                if (v.laws.Or(law.id, 0) < def.most) {
                    return false;
                }
            }
            return true;
        }

        // ------------------------------------------------------------------ contributing

        /// <summary>Contributions made on this day. A new day begins at midnight UTC.</summary>
        public int Today(Village v, long now) {
            return v.lawDay == now / DAY_MS ? v.lawCount : 0;
        }

        public int PerDay() {
            return def.shares.Count + def.crowns.Count;
        }

        /// <summary>What the next contribution of this day costs, null when it cannot be paid that way. The last ones of a day cost Crowns.</summary>
        public Bag Price(Village v, LawDef law, string pays, long now) {
            int n = Today(v, now);
            Bag price = new();
            if (n >= def.shares.Count) {
                if (n < PerDay()) {
                    price[Goods.CROWNS] = (long)def.crowns[n - def.shares.Count];
                }
                return n < PerDay() ? price : null;
            }
            string what = law.pays == "" ? pays : law.pays;
            long amount = def.amounts[rules.Era(v) - 1].Or(what, 0);
            if (amount == 0) { // oil, before anybody knows what it is
                return null;
            }
            long share = (amount * (what == VillageRules.OIL ? def.oilShares : def.shares)[n] + 500) / 1000;
            int off = Sum(v, "lawCost") + rules.growth.Sum(v, "law:" + what, false);
            price[what] = Math.Max(1, VillageRules.Portion(share, 100 - Math.Min(Growth.MOST_OFF, off)));
            return price;
        }

        /// <summary>Pays for a contribution and counts it. dice is a number whose last two digits say how often the
        /// contribution counts. The points belong to the alliance.</summary>
        public string Contribute(Village v, LawDef law, string pays, int dice, long now) {
            if (!rules.Standing(v, PARLIAMENT)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            int n = Today(v, now);
            if (n >= PerDay()) {
                return VillageRules.LIMIT_REACHED;
            }
            Bag price = Price(v, law, pays, now);
            if (price == null) {
                return VillageRules.ERA_REQUIRED;
            }
            string gate = rules.Pay(v, price, 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            List<int> odds = Odds(v, rules.Best(v, PARLIAMENT));
            int left = dice % 100;
            v.lawTimes = 1;
            for (int i = 0; i < odds.Count; i++) {
                left -= odds[i];
                if (left < 0) {
                    v.lawTimes = def.times[i];
                    break;
                }
            }
            int better = Sum(v, "lawPoints:" + v.lawTimes); // a law can say what so lucky a one brings
            v.lawPoints = def.each * (better > 0 ? better : v.lawTimes) + (price.ContainsKey(Goods.CROWNS) ? Sum(v, "lawPoints:crowns") : 0);
            v.lawDay = now / DAY_MS;
            v.lawCount = n + 1;
            v.Count("contributed", 1);
            return VillageRules.OK;
        }

        /// <summary>How often in a hundred a contribution counts once, twice and so on in this Parliament. What was learned takes from the first and adds to the one it speaks of.</summary>
        public List<int> Odds(Village v, int parliament) {
            List<int> odds = new(def.odds[Math.Min(def.odds.Count, Math.Max(1, parliament)) - 1]);
            for (int i = 1; i < odds.Count; i++) {
                int luck = Math.Min(odds[0], rules.growth.Sum(v, "law:luck:" + def.times[i], false));
                odds[0] = odds[0] - luck;
                odds[i] = odds[i] + luck;
            }
            return odds;
        }

        // ------------------------------------------------------------------ help with waiting times

        /// <summary>The level of the law that allows help with this kind of work, 0 if there is none.</summary>
        public int HelpLevel(Village v, string kind) {
            return Math.Min(def.most, Sum(v, "help:" + kind));
        }

        /// <summary>When allies can be asked again, 0 if they can be asked now.</summary>
        public long HelpAgain(Village v, string kind, long now) {
            int level = HelpLevel(v, kind);
            long last = v.helpAt.Or(kind, 0);
            if (level == 0 || last == 0) {
                return 0;
            }
            long again = last + content.help.waitHours[level - 1] * HOUR_MS;
            return again > now ? again : 0;
        }

        /// <summary>What stands in the way of asking for help with the work on this building, or with the lesson in that house.</summary>
        public string HelpGate(Village v, string kind, int building, long now) {
            if (kind != BUILDING && kind != LIBRARY && kind != UNIVERSITY) {
                return VillageRules.BAD_REQUEST;
            }
            if (HelpLevel(v, kind) == 0) {
                return VillageRules.LAW_REQUIRED;
            }
            if (HelpAgain(v, kind, now) > 0) {
                return VillageRules.NOT_DONE;
            }
            return WorkEnds(v, kind, building) > now ? VillageRules.OK : VillageRules.NOTHING_THERE;
        }

        /// <summary>When the work ends that help was asked for, 0 if nothing is being done.</summary>
        public long WorkEnds(Village v, string kind, int building) {
            if (kind == BUILDING) {
                Village.Building b = v.At(building);
                return b == null || b.job == null ? 0 : b.job.endsAt;
            }
            Village.Lesson l = Lesson(v, kind);
            return l == null ? 0 : l.endsAt;
        }

        /// <summary>The lesson that help is asked for: the one in that house or, if there is none, the one in its second place.</summary>
        public Village.Lesson Lesson(Village v, string house) {
            Village.Lesson l = v.lessons.Get(house);
            return l != null ? l : v.lessons.Get(house + Haste.SECOND);
        }

        /// <summary>The same for a certain subject, whichever place it is in.</summary>
        private Village.Lesson Lesson(Village v, string house, string subject) {
            Village.Lesson l = v.lessons.Get(house);
            l = l != null && l.subject == subject ? l : v.lessons.Get(house + Haste.SECOND);
            return l != null && l.subject == subject ? l : null;
        }

        /// <summary>The same for a certain work: the building or the subject on its way to that level. 0 if it is done, called off, or another one by now.</summary>
        public long EndOf(Village v, string kind, int building, string what, int level) {
            if (kind == BUILDING) {
                Village.Building b = v.At(building);
                return b != null && b.type == what && b.level + 1 == level ? WorkEnds(v, kind, building) : 0;
            }
            Village.Lesson l = Lesson(v, kind, what);
            return l != null && v.learned.Or(what, 0) + 1 == level ? l.endsAt : 0;
        }

        /// <summary>An ally has helped: the work ends earlier, but never before now.</summary>
        public void Shorten(Village v, string kind, int building, string what, long ms, long now) {
            if (kind == BUILDING) {
                Village.Building b = v.At(building);
                if (b != null && b.job != null) {
                    b.job.endsAt = Math.Max(now, b.job.endsAt - ms);
                }
                return;
            }
            Village.Lesson l = Lesson(v, kind, what);
            if (l != null) {
                l.endsAt = Math.Max(now, l.endsAt - ms);
            }
        }
    }
}
