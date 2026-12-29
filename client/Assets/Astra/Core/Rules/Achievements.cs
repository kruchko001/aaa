// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Achievements.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>What a town has done in its whole life. Every achievement has three tiers, and each of them pays its Crowns once. Nothing is
    /// counted for them alone: they look at the same counters as quests and daily goals do.</summary>
    public sealed class Achievements {
        private readonly Content content;

        internal Achievements(Content content) {
            this.content = content;
        }

        /// <summary>How many tiers have been claimed.</summary>
        public int Had(Village v, AchievementDef a) {
            return v.achieved.Or(a.id, 0);
        }

        public bool Complete(Village v, AchievementDef a) {
            return Had(v, a) >= a.targets.Count;
        }

        /// <summary>What the next tier asks for; the last one when all have been claimed.</summary>
        public long Target(Village v, AchievementDef a) {
            return a.targets[Math.Min(Had(v, a), a.targets.Count - 1)];
        }

        public int Crowns(Village v, AchievementDef a) {
            return a.purse[Math.Min(Had(v, a), a.purse.Count - 1)];
        }

        public bool Ready(Village v, AchievementDef a) {
            return !Complete(v, a) && Best(v, a) >= Target(v, a);
        }

        /// <summary>What has to happen in a row is shown as the row that runs now, until it was long enough once.</summary>
        public long Progress(Village v, AchievementDef a) {
            return a.run == "" || Best(v, a) >= Target(v, a) ? Best(v, a) : v.stats.Or(a.run, 0);
        }

        /// <summary>How many can be claimed.</summary>
        public int Waiting(Village v) {
            int n = 0;
            foreach (AchievementDef a in content.achievements) {
                n += Ready(v, a) ? 1 : 0;
            }
            return n;
        }

        private static long Best(Village v, AchievementDef a) {
            return v.stats.Or(a.stat, 0);
        }

        /// <summary>What a profile tells of a town: battles won, troops for allies and from them, and every tier of an achievement that was claimed.</summary>
        public Bag Deeds(Village v) {
            Bag all = new();
            Deed(all, v, "raidsWon");
            Deed(all, v, "defensesWon");
            Deed(all, v, "sent");
            Deed(all, v, "received");
            long tiers = 0;
            foreach (AchievementDef a in content.achievements) {
                tiers += Had(v, a);
            }
            all["tiers"] = tiers;
            return all;
        }

        private static void Deed(Bag all, Village v, string stat) {
            all[stat] = v.stats.Or(stat, 0);
        }

        internal string Claim(Village v, PlayerAction a) {
            AchievementDef def = content.Achievement(a.target);
            if (def == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (Complete(v, def)) {
                return VillageRules.ALREADY_DONE;
            }
            if (!Ready(v, def)) {
                return VillageRules.NOT_DONE;
            }
            v.resources.Plus(Goods.CROWNS, (long)Crowns(v, def));
            v.achieved.Plus(def.id, 1);
            return VillageRules.OK;
        }
    }
}
