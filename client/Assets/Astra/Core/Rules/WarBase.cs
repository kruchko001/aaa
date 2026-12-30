// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/WarBase.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Layouts: three for the town and three for the War Base. A layout says where each building stands; the buildings and
    /// their levels are always those of the town. What is built later is in no layout until somebody places it.</summary>
    public sealed class WarBase {
        public const string POST = "commandpost";
        /// <summary>How many layouts there are of each kind.</summary>
        public const int EACH = 3;
        private const string HOME = "town";
        private const string WAR = "war";
        private const int STEPS = 3;

        private readonly Content content;
        private readonly VillageRules rules;

        internal WarBase(Content content, VillageRules rules) {
            this.content = content;
            this.rules = rules;
        }

        /// <summary>The name of a layout: 1 to 3 are those of the town, 4 to 6 those for war. Empty for any other number.</summary>
        public static string NameOf(int slot) {
            return slot < 1 || slot > 2 * EACH ? "" : slot <= EACH ? HOME + slot : WAR + (slot - EACH);
        }

        private static bool Known(string slot) {
            for (int i = 1; i <= 2 * EACH; i++) {
                if (NameOf(i) == slot) {
                    return true;
                }
            }
            return false;
        }

        public static bool ForWar(string slot) {
            return slot.StartsWith(WAR);
        }

        private string Gate(Village v, string slot) {
            return !Known(slot) ? VillageRules.BAD_REQUEST : ForWar(slot) && !rules.Standing(v, POST) ? VillageRules.FACILITY_REQUIRED : VillageRules.OK;
        }

        /// <summary>The tile a building stands on and how it is turned, as one number.</summary>
        public int Tile(int x, int y, int turn) {
            return (turn * content.rules.gridSize + y) * content.rules.gridSize + x;
        }

        public int TileX(int tile) {
            return tile % content.rules.gridSize;
        }

        public int TileY(int tile) {
            return tile / content.rules.gridSize % content.rules.gridSize;
        }

        public int TurnAt(int tile) {
            return tile / content.rules.gridSize / content.rules.gridSize;
        }

        /// <summary>What has a place in a layout: roads, trees and mines are nothing to fight for.</summary>
        public bool Belongs(Village.Building b, string slot) {
            return !ForWar(slot) || !content.Building(b.type).Is(Land.YARD);
        }

        /// <summary>How strong a War Base is, counted from 0: three steps for each age, by how many of the levels that came with it are built. era is that of its owner.</summary>
        public int Strength(List<Content.PlacedDef> layout, int era) {
            long built = 0;
            long all = 0;
            foreach (Content.PlacedDef p in layout) {
                BuildingDef def = content.Building(p.type);
                int before = Top(def, era - 1);
                int now = Top(def, era);
                built += Math.Max(0, Math.Min(now, p.level) - before);
                all += now - before;
            }
            int third = all == 0 ? STEPS - 1 : (int)Math.Min(STEPS - 1, built * STEPS / all);
            return Math.Min(content.alliances.warLoot.Count - 1, (era - 1) * STEPS + third);
        }

        private static int Top(BuildingDef def, int era) {
            int level = 0;
            while (level < def.levels.Count && def.At(level + 1).era <= era) {
                level++;
            }
            return level;
        }

        /// <summary>Whether a town has a Command Post or is building one: nobody fights in a World War without it.</summary>
        public static bool Ready(Village v) {
            foreach (Village.Building b in v.buildings) {
                if (b.type == POST) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>Whether a building can stand there, among those the layout has already.</summary>
        public bool Free(Village v, Spots plan, BuildingDef def, int turn, int x, int y, int except) {
            if (!VillageRules.Turnable(def, turn) || !rules.Ground(v, def.size, x, y)) {
                return false;
            }
            foreach (Village.Building b in v.buildings) {
                if (b.id == except || !plan.ContainsKey(b.id)) {
                    continue;
                }
                int spot = plan.Get(b.id);
                if (VillageRules.Meet(def, turn, x, y, content.Building(b.type), TurnAt(spot), TileX(spot), TileY(spot))) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>What stands in the town but not in this layout.</summary>
        public List<Village.Building> Missing(Village v, string slot) {
            Spots plan = v.plans.Get(slot);
            List<Village.Building> open = new();
            foreach (Village.Building b in v.buildings) {
                if (Belongs(b, slot) && (plan == null || !plan.ContainsKey(b.id))) {
                    open.Add(b);
                }
            }
            return open;
        }

        /// <summary>target is the layout; a count of 0 takes the building out of it.</summary>
        internal string Plan(Village v, PlayerAction a) {
            string gate = Gate(v, a.target);
            if (gate != VillageRules.OK) {
                return gate;
            }
            Village.Building b = v.At(a.building);
            if (b == null || !Belongs(b, a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            Spots plan = v.plans.Get(a.target);
            if (plan == null) {
                plan = new(); // the town gets it only if it takes something
            }
            if (a.count == 0) {
                plan.Remove(b.id);
            } else if (Free(v, plan, content.Building(b.type), a.turn, a.x, a.y, b.id)) {
                plan[b.id] = Tile(a.x, a.y, a.turn);
            } else {
                return VillageRules.NO_ROOM;
            }
            v.plans[a.target] = plan;
            return VillageRules.OK;
        }

        /// <summary>x says what is copied: 0 the town as it stands, otherwise a layout by its number. No War Base becomes a town.</summary>
        internal string CopyPlan(Village v, PlayerAction a) {
            string gate = Gate(v, a.target);
            if (gate != VillageRules.OK) {
                return gate;
            }
            string source = NameOf(a.x);
            if (a.x < 0 || a.x > 2 * EACH || source == a.target || ForWar(source) && !ForWar(a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            Spots copy = new();
            if (a.x == 0) {
                foreach (Village.Building b in v.buildings) {
                    if (Belongs(b, a.target)) {
                        copy[b.id] = Tile(b.x, b.y, b.turn);
                    }
                }
            } else if (v.plans.Get(source) == null) {
                return VillageRules.NOTHING_THERE;
            } else {
                foreach (KeyValuePair<int, int> e in v.plans.Get(source)) {
                    if (Belongs(v.At(e.Key), a.target)) {
                        copy[e.Key] = e.Value;
                    }
                }
            }
            v.plans[a.target] = copy;
            return VillageRules.OK;
        }

        internal string ClearPlan(Village v, PlayerAction a) {
            string gate = Gate(v, a.target);
            if (gate != VillageRules.OK) {
                return gate;
            }
            v.plans[a.target] = new();
            return VillageRules.OK;
        }

        /// <summary>A layout for war becomes the War Base; a layout of the town moves every building, if none is missing.</summary>
        internal string UsePlan(Village v, PlayerAction a, long now) {
            string gate = Gate(v, a.target);
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (v.plans.Get(a.target) == null) {
                return VillageRules.NOTHING_THERE;
            }
            if (ForWar(a.target)) {
                v.warPlan = a.target;
                return VillageRules.OK;
            }
            if (Missing(v, a.target).Count > 0) {
                return VillageRules.INCOMPLETE;
            }
            rules.Moving(v, now, () => {
                foreach (Village.Building b in v.buildings) {
                    int spot = v.plans.Get(a.target)[b.id];
                    b.x = TileX(spot);
                    b.y = TileY(spot);
                    b.turn = TurnAt(spot);
                }
            });
            return VillageRules.OK;
        }

        /// <summary>What is taken down is in no layout any more.</summary>
        internal void Forget(Village v, int building) {
            foreach (Spots plan in v.plans.Values) {
                plan.Remove(building);
            }
        }

        /// <summary>Whether the War Base has a layout of its own. Without a Command Post, or without the Town Center in it, the town fights as it stands.</summary>
        public bool Own(Village v) {
            Spots plan = v.plans.Get(v.warPlan);
            if (plan == null || !rules.Standing(v, POST)) {
                return false;
            }
            foreach (Village.Building b in v.buildings) {
                BuildingDef d = content.Building(b.type);
                if (d.category == "core") {
                    return plan.ContainsKey(b.id);
                }
            }
            return false;
        }

        /// <summary>Where a building stands in the War Base, -1 if it is not in it.</summary>
        public int Spot(Village v, Village.Building b) {
            if (!Own(v)) {
                return Tile(b.x, b.y, b.turn);
            }
            Spots plan = v.plans.Get(v.warPlan);
            return plan.ContainsKey(b.id) ? plan.Get(b.id) : -1;
        }
    }
}
