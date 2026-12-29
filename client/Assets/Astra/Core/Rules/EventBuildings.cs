// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/EventBuildings.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Buildings that events give away. One waits in the inventory until somebody puts it up. Then it stands for some days, has something
    /// to fetch every few hours, and goes by itself.</summary>
    public sealed class EventBuildings {
        public const string EVENT = "event";
        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly VillageRules rules;

        internal EventBuildings(Content content, VillageRules rules) {
            this.content = content;
            this.rules = rules;
        }

        /// <summary>The one that stands in the town, or null: there is never a second one.</summary>
        public Village.Building Standing(Village v) {
            foreach (Village.Building b in v.buildings) {
                if (content.EventBuilding(b.type) != null) {
                    return b;
                }
            }
            return null;
        }

        /// <summary>When there is something to fetch again.</summary>
        public long ReadyAt(Village.Building b) {
            return b.since + content.EventBuilding(b.type).hours * HOUR_MS;
        }

        /// <summary>Whether Crowns can make this one ready earlier: only an army comes sooner for them.</summary>
        public bool Hurries(Village.Building b) {
            EventBuildingDef d = content.EventBuilding(b.type);
            return d != null && d.armies.Count > 0;
        }

        /// <summary>The army that is sent to a town of this age, empty if this one sends none.</summary>
        public string Army(Village v, Village.Building b) {
            return Hurries(b) ? content.EventBuilding(b.type).armies[rules.Era(v) - 1] : "";
        }

        /// <summary>It costs nothing but itself, needs no citizen, and stands at once.</summary>
        internal string Place(Village v, BuildingDef d, PlayerAction a, long now) {
            string item = content.EventBuilding(d.id).item;
            if (v.bag.Or(item, 0) == 0) {
                return VillageRules.NOTHING_THERE;
            }
            if (Standing(v) != null) {
                return VillageRules.ONE_AT_A_TIME;
            }
            if (!rules.Free(v, d, a.turn, a.x, a.y, -1)) {
                return VillageRules.NO_ROOM;
            }
            Haste.Take(v, item, 1);
            Village.Building b = rules.Erect(v, d, a, now);
            b.level = 1;
            b.until = now + content.EventBuilding(d.id).days * DAY_MS;
            rules.land.MakeRoom(v);
            return VillageRules.OK;
        }

        /// <summary>What it was is noted in the cargo.</summary>
        internal string Fetch(Village v, Village.Building b, long now) {
            if (now < ReadyAt(b)) {
                return VillageRules.NOTHING_THERE;
            }
            EventBuildingDef d = content.EventBuilding(b.type);
            RewardDef sends = d.brings;
            string armyId = Army(v, b);
            if (armyId != "") {
                int lacks = d.most - v.stock.Or(armyId, 0);
                if (lacks <= 0) {
                    return VillageRules.LIMIT_REACHED;
                }
                sends = new RewardDef();
                sends.items[armyId] = lacks;
                if (!rules.goods.Fits(v, sends)) {
                    return VillageRules.CAPACITY;
                }
            }
            v.cargo.Clear();
            if (d.fills != "") {
                Bag bounty = content.eras[rules.Era(v) - 1].bounty;
                string what = bounty.ContainsKey(d.fills) ? d.fills : "gold";
                long taken = rules.Gather(v, what, VillageRules.Portion(bounty.Get(what), d.share));
                if (taken == 0) {
                    return VillageRules.STORAGE_FULL;
                }
                v.cargo[what] = taken;
            }
            rules.goods.Give(v, sends, v.cargo);
            b.since = now;
            v.Count("fetched", 1);
            return VillageRules.OK;
        }

        /// <summary>When the one that stands is taken away again.</summary>
        internal long Next(Village v) {
            Village.Building b = Standing(v);
            return b == null || b.until == 0 ? long.MaxValue : b.until;
        }

        internal void Finish(Village v, long at) {
            Village.Building b = Standing(v);
            if (b != null && b.until > 0 && b.until <= at) {
                v.buildings.Remove(b);
                rules.warBase.Forget(v, b.id);
            }
        }
    }
}
