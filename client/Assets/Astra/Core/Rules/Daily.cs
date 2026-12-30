// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Daily.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>What begins anew every day: nine goals, the Strikes and the league boat. A day begins at midnight UTC, for everybody at once; only the goals change at another hour.
    /// A goal pays by itself as soon as it is reached and the stores have room. What is still open when the day ends is lost.</summary>
    public sealed class Daily {
        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly DailyDef def;
        private readonly VillageRules rules;

        internal Daily(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.daily;
            this.rules = rules;
        }

        public long DayEnds(long now) {
            return (now / DAY_MS + 1) * DAY_MS;
        }

        /// <summary>When the goals this town has now are over.</summary>
        public long Ends(Village v) {
            return v.goalEra > 0 ? (v.goalDay + 1) * DAY_MS + def.goalHour * HOUR_MS : long.MaxValue;
        }

        // ------------------------------------------------------------------ goals

        /// <summary>The goals an age has.</summary>
        public List<DailyGoalDef> Goals(int era) {
            List<DailyGoalDef> all = new();
            foreach (DailyGoalDef g in def.goals) {
                if (g.era <= era && era <= g.until) {
                    all.Add(g);
                }
            }
            return all;
        }

        public long Target(Village v, DailyGoalDef g) {
            return g.targets[v.goalEra - 1];
        }

        public long Reward(Village v, DailyGoalDef g) {
            return g.rewards[v.goalEra - 1];
        }

        /// <summary>What a goal is paid in.</summary>
        public string Pays(Village v, DailyGoalDef g) {
            return g.wages[v.goalEra - 1];
        }

        /// <summary>Never more than the target. When there is no law left to pay for, that goal is reached by itself.</summary>
        public long Progress(Village v, DailyGoalDef g) {
            if (v.goalsPaid.Contains(g.id) || g.stat == "contributed" && rules.laws.Complete(v)) {
                return Target(v, g);
            }
            return Math.Min(Target(v, g), v.stats.Or(g.stat, 0) - v.goalFrom.Or(g.id, 0));
        }

        public int Reached(Village v) {
            int n = 0;
            foreach (DailyGoalDef g in Goals(v.goalEra)) {
                n += Progress(v, g) >= Target(v, g) ? 1 : 0;
            }
            return n;
        }

        /// <summary>Whether the stores have room for what this goal pays.</summary>
        public bool Room(Village v, DailyGoalDef g) {
            string what = Pays(v, g);
            return !content.Common(what) || v.Amount(what) + Reward(v, g) <= rules.Storage(v, what);
        }

        /// <summary>Pays what has been reached, and sets new goals on a new day or in a new age. This follows everything that can make a
        /// difference (an action, a battle, a building that is ready, the hour of new goals), so it never matters when somebody looks.</summary>
        public void Settle(Village v, long now) {
            int era = rules.Era(v);
            long day = Math.Max(v.goalDay, (now - def.goalHour * HOUR_MS) / DAY_MS);
            if (v.goalEra > 0) {
                bool feast = era > v.goalEra && day == v.goalDay; // a new age pays for everything, reached or not
                foreach (DailyGoalDef g in Goals(v.goalEra)) {
                    if (!v.goalsPaid.Contains(g.id) && (feast || Progress(v, g) >= Target(v, g)) && Room(v, g)) {
                        rules.Stock(v, Pays(v, g), Reward(v, g));
                        v.Count("dailies", Progress(v, g) >= Target(v, g) ? 1 : 0);
                        v.goalsPaid.Add(g.id);
                    }
                }
            }
            if (day == v.goalDay && era == v.goalEra) {
                return;
            }
            v.goalDay = day;
            v.goalEra = era;
            v.goalFrom.Clear();
            v.goalsPaid.Clear();
            v.goalChest = false;
            foreach (DailyGoalDef g in Goals(era)) {
                v.goalFrom[g.id] = v.stats.Or(g.stat, 0);
            }
        }

        public bool ChestReady(Village v) {
            int all = Goals(v.goalEra).Count;
            return all > 0 && !v.goalChest && Reached(v) == all;
        }

        /// <summary>For all goals of the day.</summary>
        internal string Chest(Village v) {
            if (Goals(v.goalEra).Count == 0) {
                return VillageRules.ERA_REQUIRED;
            }
            if (v.goalChest) {
                return VillageRules.ALREADY_DONE;
            }
            if (!ChestReady(v)) {
                return VillageRules.NOT_DONE;
            }
            v.goalChest = true;
            Open(v, def.chests);
            return VillageRules.OK;
        }

        /// <summary>One of these, by chance. A device learns from the server what it was.</summary>
        private void Open(Village v, List<RewardDef> chests) {
            v.cargo.Clear();
            if (v.luck != 0) {
                rules.goods.Give(v, chests[rules.growth.Roll(v, chests.Count)], v.cargo);
            }
        }

        // ------------------------------------------------------------------ Strikes

        /// <summary>How many were begun today.</summary>
        public int StrikesToday(Village v, long now) {
            return v.strikeDay == now / DAY_MS ? v.strikesUsed : 0;
        }

        /// <summary>How many can still be begun today.</summary>
        public int StrikesLeft(Village v, long now) {
            return def.strikes.most + (v.strikeDay == now / DAY_MS ? v.strikesMore : 0) - StrikesToday(v, now);
        }

        /// <summary>Crowns for one more today, 0 when there are no more to be had.</summary>
        public long MorePrice(Village v, long now) {
            int had = v.strikeDay == now / DAY_MS ? v.strikesMore : 0;
            return had < def.strikes.more.Count ? def.strikes.more[had] : 0;
        }

        public string StrikeGate(Village v, long now) {
            if (rules.Era(v) < def.strikes.era) {
                return VillageRules.ERA_REQUIRED;
            }
            return StrikesLeft(v, now) > 0 ? VillageRules.OK : VillageRules.LIMIT_REACHED;
        }

        private void StrikeDay(Village v, long now) {
            if (v.strikeDay != now / DAY_MS) {
                v.strikeDay = now / DAY_MS;
                v.strikesUsed = 0;
                v.strikesMore = 0;
            }
        }

        /// <summary>A Strike has begun: it is used up, however it ends.</summary>
        public void Strike(Village v, long now) {
            StrikeDay(v, now);
            v.strikesUsed++;
        }

        /// <summary>Stars from a Strike. Nobody can carry more than so many.</summary>
        public void Struck(Village v, int stars) {
            v.strikeStars = Math.Min(def.strikes.starsMost, v.strikeStars + stars);
            v.Count("strikeStars", stars);
        }

        /// <summary>Sapphires that a Strike brings in this age: for its stars, for the percent of the town that it destroys, and for the seconds that takes.</summary>
        public long Sapphires(int era, int stars, int percent, int seconds) {
            StrikesDef s = def.strikes;
            long all = (long)s.sapphires[era - 1] * s.byStars[stars] * s.byDestruction[percent] * s.bySecond[Math.Min(seconds, s.bySecond.Count - 1)];
            return (all + 5_000) / 10_000;
        }

        internal string MoreStrikes(Village v, long now) {
            if (rules.Era(v) < def.strikes.era) {
                return VillageRules.ERA_REQUIRED;
            }
            long crowns = MorePrice(v, now);
            if (crowns == 0) {
                return VillageRules.LIMIT_REACHED;
            }
            Bag price = new();
            price[Goods.CROWNS] = crowns;
            string gate = rules.Pay(v, price, 1);
            if (gate == VillageRules.OK) {
                StrikeDay(v, now);
                v.strikesMore++;
            }
            return gate;
        }

        internal string StrikeChest(Village v) {
            StrikesDef s = def.strikes;
            if (v.strikeStars < s.chestStars) {
                return VillageRules.NOT_ENOUGH;
            }
            v.strikeStars -= s.chestStars;
            Open(v, s.chests);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ the Victory Chest

        public bool HasVictoryChest(Village v) {
            return rules.Era(v) >= content.rules.raid.era;
        }

        /// <summary>How many stars it asks for.</summary>
        public int VictoryStars(Village v) {
            return Math.Max(1, def.victory.stars - rules.growth.Sum(v, "chest:stars", false));
        }

        /// <summary>How long after it was opened no star counts.</summary>
        public int VictoryHours(Village v) {
            return Math.Max(1, def.victory.hours - rules.growth.Sum(v, "chest:hours", false));
        }

        /// <summary>Stars won against another player, by somebody who has so many Medals now.</summary>
        public void Won(Village v, int stars, long medals, long now) {
            if (HasVictoryChest(v) && now >= v.victoryAt && stars > 0) {
                v.victoryStars = Math.Min(VictoryStars(v), v.victoryStars + stars);
                v.victoryMedals = (int)medals;
            }
        }

        /// <summary>What is in it.</summary>
        public RewardDef Victory(Village v) {
            RewardDef chest = rules.goods.Richer(Goods.Tier(def.victory.chests, v.victoryMedals), rules.growth.Sum(v, "chest:loot", false), false);
            chest.goods += rules.growth.Sum(v, "chest:goods", false);
            return chest;
        }

        internal string VictoryChest(Village v, long now) {
            if (v.victoryStars < VictoryStars(v)) {
                return VillageRules.NOT_DONE;
            }
            v.cargo.Clear();
            rules.goods.Give(v, Victory(v), v.cargo);
            v.victoryStars = 0;
            v.victoryMedals = 0;
            v.victoryAt = now + VictoryHours(v) * HOUR_MS;
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ the league boat

        /// <summary>What the boat of this town's league has on board. One of these can be taken. Before the first attack on another player there is no league, and no boat.</summary>
        public List<RewardDef> Offers(Village v) {
            List<RewardDef> none = new();
            return v.league == 0 ? none : content.leagues[v.league - 1].boat;
        }

        /// <summary>x is the reward that is taken. The next boat comes the later, the longer this one has to wait.</summary>
        internal string Boat(Village v, PlayerAction a, long now) {
            if (!rules.Standing(v, Voyages.DOCK)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.boatAt > now) {
                return VillageRules.NOT_DONE;
            }
            if (v.league == 0) {
                return VillageRules.NO_LEAGUE;
            }
            List<RewardDef> offers = Offers(v);
            if (a.x < 0 || a.x >= offers.Count) {
                return VillageRules.BAD_REQUEST;
            }
            if (!rules.goods.Fits(v, offers[a.x])) {
                return VillageRules.CAPACITY;
            }
            v.boatAt = now + Math.Max(1, def.boatHours - rules.growth.Sum(v, "boat", false)) * HOUR_MS;
            v.cargo.Clear();
            rules.goods.Give(v, offers[a.x], v.cargo);
            return VillageRules.OK;
        }
    }
}
