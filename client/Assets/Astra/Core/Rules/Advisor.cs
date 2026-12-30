// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Advisor.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>What could be built next, the most useful first. It changes nothing, and nobody has to follow it.</summary>
    public sealed class Advisor {
        /// <summary>A new building, a ruin that can be repaired, or the next level of the lowest building of its kind.</summary>
        public sealed class Tip {
            public BuildingDef def;
            /// <summary>The number of the building that would get better, 0 for a new one.</summary>
            public int building;
            public int level;
            public int rank;
            /// <summary>Where the player can choose what to pay with: whatever the town has rather enough of.</summary>
            public Bag price;
            /// <summary>What it cost without the laws, Blessings, wonders and nation of this town.</summary>
            public Bag list;
            /// <summary>What the price is worth in Crowns; it stands last among its equals if that cannot be told.</summary>
            public long crowns;
        }

        private readonly Content content;
        private readonly VillageRules rules;

        internal Advisor(Content content, VillageRules rules) {
            this.content = content;
            this.rules = rules;
        }

        /// <summary>Everything there is to build now, one line for each kind of building and for each age of wonders.</summary>
        public List<Tip> Tips(Village v, long now) {
            List<Tip> sorted = new();
            int era = rules.Era(v);
            int group = 0;
            foreach (BuildingDef def in content.buildings) {
                if (def.group > 0 && def.group == group) {
                    continue;
                }
                Tip t = Idea(v, def, era, now);
                if (t != null) {
                    group = def.group;
                    t.rank = Rank(v, def, t.level);
                    long worth = rules.haste.Worth(v, t.price);
                    t.crowns = worth < 0 ? long.MaxValue : worth;
                    SortIn(sorted, t);
                }
            }
            return sorted;
        }

        /// <summary>Whether the town pays less for it than others do.</summary>
        public static bool Reduced(Tip t) {
            return Saved(t) > 0;
        }

        /// <summary>So many percent less than others pay.</summary>
        public static long Saved(Tip t) {
            long most = 0;
            foreach (KeyValuePair<string, long> e in t.list) {
                long now = t.price.Or(e.Key, 0);
                most = e.Value == 0 ? most : Math.Max(most, 100 - (now * 100 + e.Value - 1) / e.Value);
            }
            return most;
        }

        private static void SortIn(List<Tip> sorted, Tip t) {
            int at = sorted.Count;
            sorted.Add(t);
            while (at > 0 && Before(t, sorted[at - 1])) {
                sorted[at] = sorted[at - 1];
                at--;
            }
            sorted[at] = t;
        }

        /// <summary>What stands equal keeps the order of the content.</summary>
        private static bool Before(Tip a, Tip b) {
            return a.rank != b.rank ? a.rank > b.rank : a.crowns < b.crowns;
        }

        /// <summary>Another one if the age allows it, otherwise a better one. Of walls and roads there can be so many that it is the other way round.</summary>
        private Tip Idea(Village v, BuildingDef def, int era, long now) {
            bool many = def.Is("wall") || def.Is(Land.YARD);
            Tip better = Better(v, def, era, now);
            if (better != null && many) {
                return better;
            }
            Tip more = More(v, def, era);
            return more == null ? better : more;
        }

        private Tip More(Village v, BuildingDef def, int era) {
            int owned = 0;
            foreach (Village.Building b in v.buildings) {
                owned += b.type == def.id ? 1 : 0;
            }
            bool room = owned < rules.Allowed(v, def) && def.At(1).era <= era && (def.needs == "" || rules.Standing(v, def.needs)) && rules.Known(v, def);
            if (!room || def.group > 0 && rules.growth.Wonder(v, def.group) != null) {
                return null;
            }
            return Offer(def, 0, 1, rules.land.PlacePrice(v, def), rules.land.ListPrice(v, def));
        }

        private Tip Better(Village v, BuildingDef def, int era, long now) {
            int lowest = 0;
            int level = 0;
            foreach (Village.Building b in v.buildings) {
                int has = def.Is(Land.ROAD) ? v.paved : b.level; // all roads get better together
                bool rises = b.type == def.id && b.job == null && has < def.levels.Count;
                if (rises && (lowest == 0 || has < level)) {
                    lowest = b.id;
                    level = has;
                }
            }
            bool busy = def.Is(Land.ROAD) ? v.paving != null : rules.Occupied(v, def, now);
            if (lowest == 0 || busy || def.At(level + 1).era > era || def.At(level + 1).playerLevel > rules.PlayerLevel(v)) {
                return null;
            }
            Bag price = rules.BuildPrice(v, def, level + 1);
            Bag other = rules.OtherPrice(v, def, level + 1);
            return other != null && Rather(v, other, price) ? Offer(def, lowest, level + 1, other, def.At(level + 1).otherCost) : Offer(def, lowest, level + 1, price, def.At(level + 1).cost);
        }

        /// <summary>Of two prices for the same: whether the town lacks less for the first one, or just as much and that one is lower.</summary>
        private bool Rather(Village v, Bag one, Bag two) {
            long less = All(rules.haste.Missing(v, two, 1)) - All(rules.haste.Missing(v, one, 1));
            return less > 0 || less == 0 && All(one) < All(two);
        }

        /// <summary>Food and gold are worth the same, so they can be counted together.</summary>
        private static long All(Bag price) {
            long sum = 0;
            foreach (long n in price.Values) {
                sum += n;
            }
            return sum;
        }

        private static Tip Offer(BuildingDef def, int building, int level, Bag price, Bag list) {
            Tip t = new Tip();
            t.def = def;
            t.building = building;
            t.level = level;
            t.price = price;
            t.list = list;
            return t;
        }

        /// <summary>The guide of a new town comes first. Then the citizens, without whom nobody works, what a quest asks for, and what feeds the town; the next age waits for the rest.</summary>
        private int Rank(Village v, BuildingDef def, int level) {
            if (def.category == "core") {
                return 10;
            }
            QuestDef quest = Asks(v, def, level);
            if (quest != null && quest.guide) {
                return 90;
            }
            if (def.id == "house") {
                return 80;
            }
            if (quest != null) {
                return level > 1 ? 72 : 75;
            }
            if (def.Is(Land.YARD) || def.Is("wall")) {
                return 20;
            }
            if (def.group > 0) {
                return 30;
            }
            if (def.At(level).produces != "") {
                return 70;
            }
            if (def.Is("storage")) {
                return 60;
            }
            if (def.category == "army") {
                return 55;
            }
            if (def.Is("trap")) {
                return 40;
            }
            return 50;
        }

        /// <summary>The first open quest that wants one more building of this kind, or a main quest that wants it to have a level it has not reached.</summary>
        private QuestDef Asks(Village v, BuildingDef def, int level) {
            foreach (QuestDef q in content.quests) {
                bool about = q.about == def.id;
                bool counts = level > 1 ? about && q.main && q.level >= level
                        : q.stat == "built:" + def.id || about && q.stat == "have" || q.stat == "wonders" && def.group > 0;
                if (counts && rules.agenda.Open(v, q) && rules.agenda.Progress(v, q) < rules.agenda.Target(q)) {
                    return q;
                }
            }
            return null;
        }
    }
}
