// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Depot.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Where trade goods come from and go to, and what is kept apart: the Temple, the Storehouse, shipments and the Vault.</summary>
    public sealed class Depot {
        public const string TEMPLE = "temple";
        public const string STOREHOUSE = "storehouse";
        public const string VAULT = "vault";

        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly DepotDef def;
        private readonly VillageRules rules;

        internal Depot(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.depot;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ the Temple

        /// <summary>Whether the town has learned what this blessing asks for.</summary>
        public bool Known(Village v, ItemDef d) {
            return d.asks == "" || rules.growth.Sum(v, d.asks, false) > 0;
        }

        /// <summary>target is the blessing. It works at once, and has to be over before it can be asked for again.</summary>
        internal string Bless(Village v, PlayerAction a, long now) {
            ItemDef item = content.Item(a.target);
            if (item == null || item.temple == 0) {
                return VillageRules.BAD_REQUEST;
            }
            if (rules.Best(v, TEMPLE) < item.temple) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (!Known(v, item)) {
                return VillageRules.LESSON_REQUIRED;
            }
            if (rules.goods.Working(v, item) != null) {
                return VillageRules.ALREADY_DONE;
            }
            if (rules.Shut(v, TEMPLE)) {
                return VillageRules.BUSY;
            }
            string gate = rules.Pay(v, item.price, 1);
            if (gate == VillageRules.OK) {
                rules.goods.Bless(v, item, now);
                v.Count("blessed", 1);
            }
            return gate;
        }

        // ------------------------------------------------------------------ trade goods

        public int GoodsHeld(Village v) {
            long all = 0;
            foreach (CurrencyDef c in content.currencies) {
                all += c.good ? v.Amount(c.id) : 0;
            }
            return (int)Math.Min(all, int.MaxValue);
        }

        /// <summary>For so many of each kind, even without a Storehouse: the Town Center keeps some. What is given or found is kept beyond that; what troops bring home is not, and trading needs room.</summary>
        public int GoodsRoom(Village v) {
            int room = 0;
            foreach (Village.Building b in v.buildings) {
                room += b.level > 0 ? content.Building(b.type).At(b.level).goodsRoom : 0;
            }
            return (int)VillageRules.Portion(room, 100 + rules.growth.Sum(v, "room:goods", false)) + rules.growth.Sum(v, "more:goods", false);
        }

        /// <summary>Whether as many goods as that find room in the town. Nobody knows before which ones will come.</summary>
        public bool Sells(Village v, TradeDef t) {
            long common = 0;
            long national = 0;
            foreach (CurrencyDef c in content.currencies) {
                long free = c.good ? Math.Max(0, GoodsRoom(v) - v.Amount(c.id)) : 0;
                common += def.common.Contains(c.id) ? free : 0;
                national += def.common.Contains(c.id) ? 0 : free;
            }
            return common >= t.goods && national >= t.national;
        }

        /// <summary>x says which of the offers at the counter.</summary>
        internal string Buy(Village v, PlayerAction a) {
            if (a.x < 0 || a.x >= def.trades.Count) {
                return VillageRules.BAD_REQUEST;
            }
            if (!rules.Standing(v, STOREHOUSE)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            TradeDef t = def.trades[a.x];
            if (!Sells(v, t)) {
                return VillageRules.CAPACITY;
            }
            string gate = rules.Pay(v, Haste.Crowns(t.crowns), 1);
            if (gate == VillageRules.OK) {
                RewardDef goods = new RewardDef();
                goods.goods = t.goods;
                goods.national = t.national;
                v.cargo.Clear();
                rules.goods.Give(v, goods, v.cargo);
            }
            return gate;
        }

        /// <summary>Which level counts for its shipments: that of the best of its kind, whichever one was asked.</summary>
        public BuildingLevel Ships(Village v, Village.Building b) {
            return content.Building(b.type).At(rules.Best(v, b.type));
        }

        /// <summary>What the shipments of this building bring: whatever it stores.</summary>
        public string ShipsWhat(Village.Building b) {
            if (b.level == 0 || content.Building(b.type).At(b.level).ships == 0) {
                return "";
            }
            foreach (string r in content.Building(b.type).At(b.level).stores.Keys) {
                return r;
            }
            return "";
        }

        /// <summary>The trade goods that go away for it are given.</summary>
        internal string Ship(Village v, PlayerAction a) {
            Village.Building b = v.At(a.building);
            string what = b == null ? "" : ShipsWhat(b);
            if (what == "") {
                return VillageRules.BAD_REQUEST;
            }
            if (b.job != null) {
                return VillageRules.BUSY;
            }
            if (v.Amount(what) >= rules.Storage(v, what)) {
                return VillageRules.STORAGE_FULL;
            }
            string gate = rules.Pay(v, Ships(v, b).shipsFor, 1);
            if (gate == VillageRules.OK) {
                int spread = def.shipSpread;
                // A device cannot know the chance: it counts on the least until the answer comes.
                int percent = 100 - spread + (v.luck == 0 ? 0 : rules.growth.Roll(v, 2 * spread + 1));
                long brings = VillageRules.Portion(Ships(v, b).ships, percent);
                v.Count("got:" + what, rules.Grant(v, what, brings));
                v.Count("shipped", 1);
            }
            return gate;
        }

        // ------------------------------------------------------------------ the Vault

        /// <summary>The largest deposit of this resource.</summary>
        public long VaultRoom(Village v, string resource) {
            int best = rules.Best(v, VAULT);
            return best == 0 ? 0 : VaultAt(v, resource, best);
        }

        /// <summary>The same if the Vault has that level.</summary>
        public long VaultAt(Village v, string resource, int level) {
            bool oil = resource == "oil";
            long room = oil ? content.Building(VAULT).At(level).vaultOil : content.Building(VAULT).At(level).vault;
            return VillageRules.Portion(room + rules.growth.Sum(v, oil ? "more:vault:oil" : "more:vault", false), 100 + rules.growth.Sum(v, oil ? "vault:oil" : "vault", false));
        }

        /// <summary>Percent of a deposit after its first day.</summary>
        public int Interest(Village v) {
            return Math.Min(def.interestMost, def.interest + rules.growth.Sum(v, "vault:interest", false));
        }

        /// <summary>What the deposit is worth now. Interest is added once, after a day, and no longer when somebody has begun to take it out.</summary>
        public long VaultHolds(Village v, long now) {
            return v.depositAt > 0 && now - v.depositAt >= DAY_MS ? VillageRules.Portion(v.deposited, 100 + Interest(v)) : v.deposited;
        }

        /// <summary>When what is being taken out can be fetched, 0 if nothing is: then the moment of the deposit is kept below zero.</summary>
        public static long OutAt(Village v) {
            return v.depositAt < 0 ? -v.depositAt : 0;
        }

        /// <summary>target is food, gold or oil, count how many percent of the room.</summary>
        internal string Deposit(Village v, PlayerAction a, long now) {
            if (!content.Common(a.target) || a.count < 1 || a.count > 100) {
                return VillageRules.BAD_REQUEST;
            }
            if (!rules.Standing(v, VAULT)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.deposited > 0 || rules.Shut(v, VAULT)) {
                return VillageRules.BUSY;
            }
            long amount = Math.Min(v.Amount(a.target), VillageRules.Portion(VaultRoom(v, a.target), a.count));
            if (amount == 0) {
                return VillageRules.NOT_ENOUGH;
            }
            v.resources[a.target] = v.Amount(a.target) - amount;
            v.deposit = a.target;
            v.deposited = amount;
            v.depositAt = now;
            v.Count("deposits", 1);
            return VillageRules.OK;
        }

        /// <summary>The first time it begins to come out, which takes a day; afterwards it is fetched, as far as there is room.</summary>
        internal string Withdraw(Village v, long now) {
            if (v.deposited == 0) {
                return VillageRules.NOTHING_THERE;
            }
            if (rules.Shut(v, VAULT)) {
                return VillageRules.BUSY;
            }
            if (OutAt(v) == 0) {
                v.deposited = VaultHolds(v, now);
                v.depositAt = -(now + def.outSeconds * 1000L);
                return VillageRules.OK;
            }
            if (OutAt(v) > now) {
                return VillageRules.NOT_DONE;
            }
            long taken = rules.Grant(v, v.deposit, v.deposited);
            if (taken == 0) {
                return VillageRules.STORAGE_FULL;
            }
            v.deposited -= taken;
            if (v.deposited == 0) {
                v.deposit = "";
                v.depositAt = 0;
            }
            return VillageRules.OK;
        }

        /// <summary>The blessings that the Temple knows, in the order of its levels.</summary>
        public List<ItemDef> Blessings() {
            List<ItemDef> all = new();
            for (int level = 1; level <= content.Building(TEMPLE).levels.Count; level++) {
                foreach (ItemDef i in content.items) {
                    if (i.temple == level) {
                        all.Add(i);
                    }
                }
            }
            return all;
        }
    }
}
