// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Voyages.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Expeditions: one citizen sails from the Dock, for nothing, and cannot be called back, only brought home sooner. The
    /// citizen is free when the time is up; what came with the ship is brought in with a tap.</summary>
    public sealed class Voyages {
        public const string DOCK = "dock";

        private const long HOUR_MS = 3_600_000L;

        private readonly Content content;
        private readonly ExpeditionsDef def;
        private readonly VillageRules rules;

        internal Voyages(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.expeditions;
            this.rules = rules;
        }

        private Village.Building Dock(Village v) {
            foreach (Village.Building b in v.buildings) {
                if (b.type == DOCK && b.level > 0) {
                    return b;
                }
            }
            return null;
        }

        public int Slots(int level) {
            int n = 0;
            foreach (int at in def.slotAt) {
                n += at <= level ? 1 : 0;
            }
            return n;
        }

        /// <summary>Citizens who are at sea.</summary>
        internal int Away(Village v) {
            int n = 0;
            foreach (Village.Voyage s in v.voyages) {
                n += s.endsAt > 0 && !s.back ? Crew(v) : 0;
            }
            return n;
        }

        /// <summary>How many citizens go on an expedition.</summary>
        public int Crew(Village v) {
            return Math.Max(0, 1 - rules.growth.Sum(v, "voyage:citizen", false));
        }

        /// <summary>How long this expedition takes.</summary>
        public long Takes(Village v, PortDef port) {
            return VillageRules.Portion(port.hours * HOUR_MS, 100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "voyage:time", false)));
        }

        /// <summary>What it brings home.</summary>
        public RewardDef Brings(Village v, PortDef port) {
            RewardDef all = rules.goods.Richer(port.brings, rules.growth.Sum(v, "voyage:loot", false), false);
            all.goods = port.brings.goods + rules.growth.Sum(v, "voyage:goods", false);
            return all;
        }

        /// <summary>No work on the Dock while somebody is under way.</summary>
        internal bool Busy(Village v) {
            foreach (Village.Voyage s in v.voyages) {
                if (s.endsAt > 0 && !s.back) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>Whether this general is at sea.</summary>
        public bool Has(Village v, string general) {
            foreach (Village.Voyage s in v.voyages) {
                if (s.endsAt > 0 && !s.back && s.general == general) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>When the ship of this slot comes home, 0 if none is under way.</summary>
        internal long HomeAt(Village v, int x) {
            Village.Voyage trip = Slot(v, x);
            return trip == null || trip.back ? 0 : trip.endsAt;
        }

        /// <summary>It comes home so much sooner, with everybody on board.</summary>
        internal void Sooner(Village v, int x, long ms) {
            Village.Voyage trip = Slot(v, x);
            trip.endsAt -= ms;
            if (trip.general != "") {
                v.generals.Get(trip.general).restUntil -= ms;
            }
        }

        internal void Settle(Village v, long now) {
            Village.Building dock = Dock(v);
            if (dock == null) {
                return;
            }
            while (v.voyages.Count < Slots(dock.level)) {
                Village.Voyage fresh = new Village.Voyage();
                fresh.renewAt = dock.since;
                v.voyages.Add(fresh);
            }
            foreach (Village.Voyage s in v.voyages) {
                if (s.endsAt > 0 && s.endsAt <= now) {
                    s.back = true;
                }
            }
            while (true) { // in the order in which the offers ran out, so that chance falls the same however often somebody looks
                Village.Voyage due = null;
                foreach (Village.Voyage s in v.voyages) {
                    if (s.endsAt == 0 && s.renewAt <= now && (due == null || s.renewAt < due.renewAt)) {
                        due = s;
                    }
                }
                if (due == null) {
                    return;
                }
                due.to = Draw(v, dock.level);
                due.renewAt += def.offerHours * HOUR_MS;
            }
        }

        /// <summary>A destination of this or the last level of the Dock that no other slot shows.</summary>
        private string Draw(Village v, int level) {
            if (v.luck == 0) {
                return "";
            }
            List<string> open = new();
            foreach (PortDef p in def.ports) {
                bool shown = false;
                foreach (Village.Voyage s in v.voyages) {
                    shown = shown || s.to == p.id;
                }
                if (!shown && p.dock <= level && p.dock >= level - 1) {
                    open.Add(p.id);
                }
            }
            return open[rules.growth.Roll(v, open.Count)];
        }

        private Village.Voyage Slot(Village v, int x) {
            return x < 0 || x >= v.voyages.Count ? null : v.voyages[x];
        }

        /// <summary>x is the slot, target a general who comes along, or empty.</summary>
        internal string Sail(Village v, PlayerAction a, long now) {
            Village.Voyage s = Slot(v, a.x);
            PortDef port = s == null ? null : content.Port(s.to);
            if (port == null) {
                return VillageRules.BAD_REQUEST;
            }
            Village.Building dock = Dock(v);
            if (s.endsAt > 0 || dock.job != null) {
                return VillageRules.BUSY;
            }
            if (!rules.Hands(v, Crew(v))) {
                return VillageRules.NO_CITIZEN;
            }
            long until = now + Takes(v, port);
            if (a.target != "") {
                Village.General g = v.generals.Get(a.target);
                if (g == null) {
                    return VillageRules.BAD_REQUEST;
                }
                if (dock.level < def.generalAt) {
                    return VillageRules.FACILITY_REQUIRED;
                }
                if (g.restUntil > now) {
                    return VillageRules.GENERAL_AWAY;
                }
                if (rules.growth.BusyWith(v, a.target)) {
                    return VillageRules.BUSY;
                }
                g.restUntil = until;
            }
            s.general = a.target;
            s.startedAt = now;
            s.endsAt = until;
            s.back = false;
            v.Count("launched", 1);
            return VillageRules.OK;
        }

        /// <summary>Brings in what a ship has brought. The next offer is there at once.</summary>
        internal string Unload(Village v, PlayerAction a, long now) {
            Village.Voyage trip = Slot(v, a.x);
            if (trip == null || trip.endsAt == 0) {
                return VillageRules.NOTHING_THERE;
            }
            if (!trip.back) {
                return VillageRules.NOT_DONE;
            }
            PortDef port = content.Port(trip.to);
            if (!rules.goods.Fits(v, port.brings)) {
                return VillageRules.CAPACITY;
            }
            v.cargo.Clear();
            rules.goods.Earn(v, Brings(v, port));
            if (trip.general != "" && v.luck != 0) {
                RewardDef chest = Chest(v, port, v.generals.Get(trip.general).level);
                rules.goods.Earn(v, rules.goods.Richer(chest, rules.growth.Sum(v, "voyage:general", false), true));
            }
            v.Count("sailed", 1);
            trip.to = "";
            trip.general = "";
            trip.startedAt = 0;
            trip.endsAt = 0;
            trip.back = false;
            trip.renewAt = now;
            Settle(v, now);
            return VillageRules.OK;
        }

        /// <summary>What a general of this level has found in a port, by chance: the better the general, the more of it. Troop tactics are only found if the Stronghold has room for them.</summary>
        private RewardDef Chest(Village v, PortDef port, int level) {
            List<FindingDef> open = new();
            int weights = 0;
            foreach (FindingDef f in def.chests[port.dock - 1]) {
                if (f.from <= level && rules.goods.Fits(v, Found(f, level))) {
                    open.Add(f);
                    weights += f.weight;
                }
            }
            int at = rules.growth.Roll(v, weights);
            foreach (FindingDef f in open) {
                if (at < f.weight) {
                    return Found(f, level);
                }
                at -= f.weight;
            }
            return new RewardDef();
        }

        private RewardDef Found(FindingDef f, int level) {
            RewardDef found = new RewardDef();
            int count = (f.plain + f.each * level) / 100;
            if (content.Item(f.what) != null || content.Tactic(f.what) != null) {
                found.items[f.what] = count;
            } else {
                found.loot[f.what] = (long)count;
            }
            return found;
        }

        /// <summary>Another offer at once, for Crowns.</summary>
        internal string NextOffer(Village v, PlayerAction a, long now) {
            Village.Voyage s = Slot(v, a.x);
            if (s == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (s.endsAt > 0 || rules.Shut(v, DOCK)) {
                return VillageRules.BUSY;
            }
            Bag price = new();
            price[Goods.CROWNS] = (long)def.nextCrowns;
            string gate = rules.Pay(v, price, 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            s.renewAt = now;
            Settle(v, now);
            return VillageRules.OK;
        }
    }
}
