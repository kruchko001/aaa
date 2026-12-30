// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Agenda.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>What there is to do in each age: main quests, one after the other, and side quests. A quest looks at the town as it is and
    /// counts nothing itself, so whatever was done before it opened counts too. Those of earlier ages stay open.</summary>
    public sealed class Agenda {
        internal const string BUILT = "built:";
        internal const string LEVEL = "level:";

        private readonly Content content;
        private readonly VillageRules rules;

        internal Agenda(Content content, VillageRules rules) {
            this.content = content;
            this.rules = rules;
        }

        public bool Had(Village v, QuestDef g) {
            return v.claimed.Contains(g.id);
        }

        /// <summary>Somebody can work on it: the town knows its age, and the quest before it has been claimed.</summary>
        public bool Open(Village v, QuestDef g) {
            return g.era <= rules.Era(v) && !Had(v, g) && (g.follows == "" || v.claimed.Contains(g.follows));
        }

        /// <summary>What a single thing is asked for is its level, otherwise it is the number.</summary>
        public long Target(QuestDef g) {
            return g.level > 0 && g.target == 1 ? g.level : g.target;
        }

        public long Progress(Village v, QuestDef g) {
            long n = 0;
            switch (g.stat) {
                case "campaignStars":
                    foreach (int s in v.missionStars.Values) {
                        n += s;
                    }
                    return n;
                case "attacked":
                    return v.missionStars.ContainsKey(g.about) ? 1 : 0;
                case "stars":
                    return v.missionStars.Or(g.about, 0);
                case "have":
                case "level":
                    foreach (Village.Building b in v.buildings) {
                        if (b.type == g.about && b.level > 0) {
                            n = Target(g) > g.target ? Math.Max(n, b.level) : b.level >= g.level ? n + 1 : n;
                        }
                    }
                    return n;
                case "wonders":
                    foreach (Village.Building b in v.buildings) {
                        n += b.level > 0 && content.Building(b.type).group > 0 ? 1 : 0;
                    }
                    return n;
                case "troop":
                    return rules.TroopLevel(v, content.Unit(g.about));
                case "room":
                    foreach (KeyValuePair<string, int> e in v.stock) {
                        n += content.Unit(e.Key) == null ? 0 : (long)rules.SpaceOf(v, e.Key) * e.Value;
                    }
                    return n;
                case "hunt":
                    return v.stats.Or("hunted:" + g.about, 0);
                case "gather":
                    return v.stats.Or("gathered:" + g.about, 0);
                case "army":
                    return v.stock.Or(g.about, 0);
                case "tech":
                    return v.learned.Or(g.about, 0);
                case "skills":
                    foreach (KeyValuePair<string, int> e in v.learned) {
                        Content.SubjectDef s = content.Subject(e.Key);
                        n += s != null && s.school == Laws.UNIVERSITY && s.pays != Growth.SAPPHIRES ? e.Value : 0;
                    }
                    return n;
                case "commander":
                    foreach (int level in v.commanders.Values) {
                        n = Math.Max(n, level);
                    }
                    return n;
                case "general":
                    foreach (Village.General c in v.generals.Values) {
                        n = Math.Max(n, c.level);
                    }
                    return n;
                case "directives":
                    foreach (string directive in v.directives) {
                        n += directive == "" ? 0 : 1;
                    }
                    return n;
                case "land":
                    return Math.Max(v.stats.Or(g.stat, 0), rules.LandAdded(v));
                case "nation":
                    return Math.Max(v.stats.Or(g.stat, 0), v.nation == "" ? 0L : 1L);
                default:
                    if (g.stat.StartsWith(LEVEL)) {
                        foreach (Village.Building b in v.buildings) {
                            n = g.stat == LEVEL + b.type ? Math.Max(n, b.level) : n;
                        }
                    }
                    if (g.stat.StartsWith(BUILT)) { // what stands there counts, however it came there: with no room for one more nobody could do it
                        foreach (Village.Building b in v.buildings) {
                            n += b.level > 0 && g.stat == BUILT + b.type ? 1 : 0;
                        }
                    }
                    return Math.Max(n, v.stats.Or(g.stat, 0));
            }
        }

        /// <summary>It is open and done: the reward can be claimed.</summary>
        public bool Reached(Village v, QuestDef g) {
            return Open(v, g) && Progress(v, g) >= Target(g);
        }

        /// <summary>How many can be claimed; of one age, or of all with 0.</summary>
        public int Waiting(Village v, int era) {
            int n = 0;
            foreach (QuestDef g in content.quests) {
                n += (era == 0 || g.era == era) && Reached(v, g) ? 1 : 0;
            }
            return n;
        }

        /// <summary>How many main quests of an age there are, or side quests.</summary>
        public int All(int era, bool main) {
            int n = 0;
            foreach (QuestDef g in content.quests) {
                n += g.era == era && g.main == main ? 1 : 0;
            }
            return n;
        }

        /// <summary>How many of them have been claimed.</summary>
        public int Done(Village v, int era, bool main) {
            int n = 0;
            foreach (QuestDef g in content.quests) {
                n += g.era == era && g.main == main && Had(v, g) ? 1 : 0;
            }
            return n;
        }

        internal string Claim(Village v, PlayerAction a) {
            QuestDef g = content.Quest(a.target);
            if (g == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (Had(v, g)) {
                return VillageRules.ALREADY_DONE;
            }
            if (!Reached(v, g)) {
                return VillageRules.NOT_DONE;
            }
            return Take(v, g);
        }

        /// <summary>All side quests of an age at once, also those that are opened by it. What finds no room in the stores waits.</summary>
        internal string ClaimSides(Village v, PlayerAction a) {
            bool more = true;
            bool any = false;
            bool full = false;
            while (more) {
                more = false;
                foreach (QuestDef g in content.quests) {
                    if (g.era == a.x && !g.main && Reached(v, g)) {
                        bool taken = Take(v, g) == VillageRules.OK;
                        more = more || taken;
                        any = any || taken;
                        full = full || !taken;
                    }
                }
            }
            return any ? VillageRules.OK : full ? VillageRules.STORAGE_FULL : VillageRules.NOT_DONE;
        }

        private string Take(Village v, QuestDef g) {
            foreach (KeyValuePair<string, long> e in g.reward) { // that of a side quest waits for room; a story that is told goes on with what fits
                if (!g.main && v.Amount(e.Key) + e.Value > rules.Storage(v, e.Key)) {
                    return VillageRules.STORAGE_FULL;
                }
            }
            foreach (KeyValuePair<string, long> e in g.reward) {
                rules.Grant(v, e.Key, e.Value);
            }
            foreach (KeyValuePair<string, int> e in g.items) {
                v.bag.Plus(e.Key, e.Value);
            }
            v.claimed.Add(g.id);
            return VillageRules.OK;
        }
    }
}
