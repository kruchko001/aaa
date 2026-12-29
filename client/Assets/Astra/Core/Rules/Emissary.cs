// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Emissary.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Somebody who brings chests to the town: one for every new age, and some more for newcomers, one after the other. A chest waits
    /// on the land, for as long as it takes. What happens here needs no chance, so a device sees an Emissary come at the same moment.</summary>
    public sealed class Emissary {
        public const string DROP = "drop";
        private const long MINUTE_MS = 60_000L;
        private const long HOUR_MS = 60 * MINUTE_MS;

        private readonly Content content;
        private readonly EmissaryDef def;
        private readonly VillageRules rules;

        internal Emissary(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.emissary;
            this.rules = rules;
        }

        /// <summary>When somebody arrives who is on the way, or a chest vanishes.</summary>
        internal long Next(Village v) {
            long soonest = v.envoyAt == 0 ? long.MaxValue : v.envoyAt;
            foreach (Village.Thing t in v.things) {
                soonest = t.until == 0 ? soonest : Math.Min(soonest, t.until);
            }
            return soonest;
        }

        internal void Settle(Village v, long at) {
            if (v.envoyAt > 0 && v.envoyAt <= at) {
                v.envoyAt = 0;
                Bring(v, def.visits[v.envoys].brings, 0);
            }
            for (int i = v.things.Count - 1; i >= 0; i--) {
                Village.Thing t = v.things[i];
                if (t.until > 0 && t.until <= at) {
                    v.things.Remove(t);
                }
            }
        }

        /// <summary>Whether an event that runs until ends sends another chest now: the first one at once, the next ones after a while, and never too many.</summary>
        public bool Due(Village v, string from, DropsDef d, long ends, long now) {
            int lying = 0;
            foreach (Village.Thing t in v.things) {
                lying += t.until == ends && t.brings == d.brings ? 1 : 0;
            }
            return lying < d.most && now >= v.droppedAt.Or(from, 0) + d.hours * HOUR_MS;
        }

        /// <summary>Only the server knows which events run, so only the server calls this.</summary>
        public void Send(Village v, string from, DropsDef d, long ends, long now) {
            if (Due(v, from, d, ends, now)) {
                v.droppedAt[from] = now;
                Bring(v, d.brings, ends);
            }
        }

        /// <summary>The town was of this age, and may be of a later one now.</summary>
        internal void Greet(Village v, int before, long now) {
            if (before == def.era && rules.Era(v) > before && Unseen(v)) { // whoever has built nothing new in that age is a newcomer all the same
                Invite(v, now);
            }
            for (int era = before + 1; era <= rules.Era(v); era++) {
                string welcome = def.ages[era - 1];
                if (welcome != "") {
                    Bring(v, welcome, 0);
                }
            }
        }

        /// <summary>A building has been bought. The first one of that age sends the first visitor on his way.</summary>
        internal void Notice(Village v, long now) {
            if (rules.Era(v) == def.era && Unseen(v)) {
                Invite(v, now);
            }
        }

        private bool Unseen(Village v) {
            return v.envoys == 0 && v.envoyAt == 0 && !Lies(v, def.visits[0].brings);
        }

        private void Invite(Village v, long now) {
            v.envoyAt = now + def.visits[0].minutes * MINUTE_MS;
        }

        private bool Lies(Village v, string chest) {
            foreach (Village.Thing t in v.things) {
                if (t.brings == chest) {
                    return true;
                }
            }
            return v.bag.ContainsKey(chest);
        }

        /// <summary>Close to the Town Center. In a town without a free tile it goes to the inventory.</summary>
        private void Bring(Village v, string chest, long until) {
            int across = content.rules.gridSize;
            int best = -1;
            int nearest = int.MaxValue;
            foreach (Village.Building b in v.buildings) {
                if (content.Building(b.type).category == "core") {
                    foreach (int tile in rules.land.OpenTiles(v)) {
                        int dx = tile % across - (b.x - 1); // in front of it, where it is seen
                        int dy = tile / across - (b.y - 2);
                        if (dx * dx + dy * dy < nearest) {
                            nearest = dx * dx + dy * dy;
                            best = tile;
                        }
                    }
                }
            }
            if (best < 0) {
                v.bag.Plus(chest, 1);
                return;
            }
            Village.Thing drop = new Village.Thing();
            drop.id = v.nextId++;
            drop.kind = DROP;
            drop.x = best % across;
            drop.y = best / across;
            drop.left = 1;
            drop.brings = chest;
            drop.until = until;
            v.things.Add(drop);
        }

        /// <summary>Takes no citizen and no time.</summary>
        internal string Open(Village v, Village.Thing drop, long now) {
            ItemDef chest = content.Item(drop.brings);
            string code = rules.goods.Open(v, chest);
            if (code == VillageRules.OK) {
                v.things.Remove(drop);
                Opened(v, chest.id, now);
            }
            return code;
        }

        /// <summary>Whoever sent this sends the next one, some time after the last chest was opened.</summary>
        internal void Opened(Village v, string chest, long now) {
            List<Content.VisitDef> visits = def.visits;
            if (v.envoys < visits.Count && visits[v.envoys].brings == chest) {
                v.envoys++;
                v.envoyAt = v.envoys < visits.Count ? now + visits[v.envoys].minutes * MINUTE_MS : 0;
            }
        }
    }
}
