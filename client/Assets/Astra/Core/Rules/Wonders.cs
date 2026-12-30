// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Wonders.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>What can be fetched from some wonders once a day and from the Drone Factory once a week, the peace of the Eiffel Tower, and how one wonder takes the place of another.</summary>
    public sealed class Wonders {
        /// <summary>Not something that is fetched: the gifts of all other wonders are ready at once.</summary>
        public const string OTHERS = "wonders";
        public const string MERCENARY = "mercenary";
        public const string BLOOM = "bloom";
        /// <summary>What the Lotus Temple gives for some hours, and once more if there is peace when it opens.</summary>
        public const string LOTUS = "lotus";
        public const string LOTUS_PEACE = "lotuspeace";
        public const string DIRECTIVE = "directive";
        /// <summary>Since when a Drone Factory waits that has never had a chest.</summary>
        internal const long NO_CHEST = -1;
        /// <summary>A chest with one Charged Directive.</summary>
        public const string DIRECTIVE_CHEST = "glory-directive";
        /// <summary>Something that was learned speaks only of the wonders before this age.</summary>
        private const int ATOMIC = 11;
        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;
        private const string GOODS = "goods";
        private const string NATIONAL = "national";

        private readonly Content content;
        private readonly VillageRules rules;

        internal Wonders(Content content, VillageRules rules) {
            this.content = content;
            this.rules = rules;
        }

        public bool Gives(BuildingDef def) {
            return def.daily.Count > 0;
        }

        /// <summary>Nothing comes of a wonder before its last stage, and no chest to a Drone Factory before somebody has learned where to get one. Where it stood before
        /// that was asked, the chests go on coming.</summary>
        public bool Stands(Village v, Village.Building b) {
            return b.level > 0 && (content.Building(b.type).group > 0 ? rules.growth.Complete(b) : b.since != NO_CHEST || rules.growth.Sum(v, "drone:chest", false) > 0);
        }

        /// <summary>When there is something to fetch again.</summary>
        public long ReadyAt(Village v, Village.Building b) {
            return b.since + Wait(v, content.Building(b.type));
        }

        /// <summary>From one gift to the next.</summary>
        public long Wait(Village v, BuildingDef def) {
            if (def.group == 0) {
                return def.giftSeconds * 1000L;
            }
            long ms = def.giftSeconds * 1000L - (def.group < ATOMIC ? HOUR_MS * rules.growth.Sum(v, "wonders:hours", false) : 0);
            return VillageRules.Portion(ms, 100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "wonders:time", false)));
        }

        /// <summary>What it was is noted in the cargo. peace: whether a Peace Treaty is running, which a town does not know by itself.</summary>
        internal string Fetch(Village v, Village.Building b, bool peace, long now) {
            if (!Stands(v, b) || now < ReadyAt(v, b)) {
                return VillageRules.NOTHING_THERE;
            }
            if (b.job != null) {
                return VillageRules.BUSY;
            }
            BuildingDef def = content.Building(b.type);
            RewardDef sends = new RewardDef();
            v.cargo.Clear();
            foreach (KeyValuePair<string, List<int>> e in def.daily) {
                string kind = e.Key;
                int amount = e.Value[rules.Era(v) - 1];
                if (kind == OTHERS) {
                    if (!Hasten(v, b, now)) {
                        return VillageRules.NOTHING_THERE;
                    }
                } else if (kind == BLOOM) {
                    long until = now + amount * 60_000L;
                    rules.goods.Grant(v, LOTUS, until, now);
                    if (peace) {
                        rules.goods.Grant(v, LOTUS_PEACE, until, now);
                    }
                } else if (kind == GOODS) {
                    sends.goods = amount;
                } else if (content.Item(kind) != null) {
                    sends.items[kind] = amount;
                } else if (kind == DIRECTIVE) {
                    sends.items[DIRECTIVE_CHEST] = amount;
                } else if (kind == NATIONAL) {
                    sends.national = amount;
                } else if (kind == MERCENARY) {
                    List<string> hosts = Armies(v, sends, amount);
                    if (hosts.Count == 0) {
                        return VillageRules.CAPACITY;
                    }
                    if (v.luck != 0) { // a device cannot know which one it will be
                        sends.items[hosts[rules.growth.Roll(v, hosts.Count)]] = amount;
                    }
                } else {
                    int more = def.dailyMore == 0 || v.luck == 0 ? 0 : rules.growth.Roll(v, def.dailyMore + 1);
                    long taken = rules.Gather(v, kind, amount + more);
                    if (taken == 0) {
                        return VillageRules.STORAGE_FULL;
                    }
                    v.cargo[kind] = taken;
                }
            }
            rules.goods.Earn(v, sends);
            b.since = now;
            v.Count("gifts", 1);
            return VillageRules.OK;
        }

        /// <summary>Everybody else's gift is ready now. False if all of them are already.</summary>
        private bool Hasten(Village v, Village.Building needle, long now) {
            bool any = false;
            foreach (Village.Building b in v.buildings) {
                if (b.id != needle.id && Stands(v, b) && content.Building(b.type).group > 0 && Gives(content.Building(b.type)) && ReadyAt(v, b) > now) {
                    b.since = 0;
                    any = true;
                }
                if (content.Building(b.type).truceHours > 0 && TreatyAt(v, content.Building(b.type)) > now) {
                    v.towerAt = 0;
                    any = true;
                }
            }
            return any;
        }

        /// <summary>From one Peace Treaty of the Eiffel Tower to the next: of the days a part is taken off first, and then the hours of a lesson.</summary>
        public long TreatyWait(Village v, BuildingDef def) {
            return VillageRules.Portion(def.truceDays * DAY_MS, 100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "wonders:time", false))) - HOUR_MS * rules.growth.Sum(v, "truce:sooner", false);
        }

        /// <summary>When it can start the next one.</summary>
        public long TreatyAt(Village v, BuildingDef def) {
            return v.towerAt == 0 ? 0 : v.towerAt + TreatyWait(v, def);
        }

        /// <summary>The Eiffel Tower starts one. The server refuses it while there is peace that the town knows of, like all others: see Goods#signs.</summary>
        internal string Treaty(Village v, Village.Building b, long now) {
            if (b == null || content.Building(b.type).truceHours == 0) {
                return VillageRules.BAD_REQUEST;
            }
            if (!Stands(v, b)) {
                return VillageRules.NOTHING_THERE;
            }
            if (TreatyAt(v, content.Building(b.type)) > now) {
                return VillageRules.NOT_DONE;
            }
            v.truceMs += content.Building(b.type).truceHours * HOUR_MS;
            v.towerAt = now;
            return VillageRules.OK;
        }

        /// <summary>The armies that the Mercenary Camp has in this age, as far as there is room for them beside what else is sent.</summary>
        private List<string> Armies(Village v, RewardDef sends, int amount) {
            int era = rules.Era(v);
            List<string> hosts = new();
            foreach (TacticDef t in content.tactics) {
                if (t.facility == Land.CAMP && t.costs.Count > 0 && t.era <= era && (t.houseTo == 0 || content.Building(Land.CAMP).At(t.houseTo).era >= era)) {
                    sends.items[t.id] = amount;
                    if (rules.goods.Fits(v, sends)) {
                        hosts.Add(t.id);
                    }
                    sends.items.Remove(t.id);
                }
            }
            return hosts;
        }

        /// <summary>Nothing as long as it is not finished.</summary>
        public Bag ReplacePrice(Village v, Village.Building wonder) {
            return wonder.level < content.Building(wonder.type).levels.Count ? new() : rules.Cheaper(content.rules.replaceCost, rules.growth.Sum(v, "cost:wonder", false));
        }

        /// <summary>target takes the place of the wonder building, with as many stages as that one had.</summary>
        internal string Replace(Village v, PlayerAction a, long now) {
            Village.Building b = v.At(a.building);
            BuildingDef old = b == null ? null : content.Building(b.type);
            BuildingDef def = content.Building(a.target);
            if (old == null || def == null || old.group == 0 || def.group != old.group || def.id == old.id) {
                return VillageRules.BAD_REQUEST;
            }
            if (b.job != null || b.errand != null) {
                return VillageRules.BUSY;
            }
            if (!rules.Free(v, def, b.turn, b.x, b.y, b.id)) {
                return VillageRules.NO_ROOM;
            }
            if (!rules.Hands(v, content.rules.replaceCitizens)) {
                return VillageRules.NO_CITIZEN;
            }
            string gate = rules.Pay(v, ReplacePrice(v, b), 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            rules.land.Book(v, now);
            rules.KeepXp(v, b);
            rules.Keeping(v, now, () => {
                b.type = def.id;
                rules.museum.Tidy(v);
            });
            b.since = Gives(old) ? b.since : now; // whoever has waited for a gift goes on waiting
            return VillageRules.OK;
        }
    }
}
