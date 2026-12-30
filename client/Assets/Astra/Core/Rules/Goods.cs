// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Goods.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Rewards and what they consist of: trade goods, blessings, peace treaties, troop tactics. And what trade goods are for: coalitions.</summary>
    public sealed class Goods {
        public const string CROWNS = "crowns";
        public const string RUBIES = "rubies";
        public const string EMBASSY = "embassy";
        public const string STRONGHOLD = "stronghold";
        public const string TREATY = "treaty";
        /// <summary>In a note of what came in: this one had no room.</summary>
        public const string LOST = "lost:";
        /// <summary>Traps that went off are set again by themselves, for nothing.</summary>
        internal const string REARM = "rearm";

        /// <summary>Coalitions from this level on ask for less once a law says so.</summary>
        private const int HIGH = 5;
        private const long MINUTE_MS = 60_000L;
        private const long DAY_MS = 24 * 60 * MINUTE_MS;

        private readonly Content content;
        private readonly VillageRules rules;

        internal Goods(Content content, VillageRules rules) {
            this.content = content;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ rewards

        /// <summary>Whether everything has its place: only troop tactics need room, in the Stronghold.</summary>
        public bool Fits(Village v, RewardDef r) {
            Tally space = new();
            foreach (KeyValuePair<string, int> e in r.items) {
                TacticDef t = content.Tactic(e.Key);
                if (t != null) { // hired armies wait in the Mercenary Camp, all others in the Stronghold
                    space.Plus(t.facility == Land.CAMP ? Land.CAMP : STRONGHOLD, t.space * e.Value);
                }
            }
            foreach (KeyValuePair<string, int> e in space) {
                if (e.Value > 0 && rules.UsedCapacity(v, e.Key) + e.Value > rules.Capacity(v, e.Key)) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>What a reward is worth in food, gold and oil to a town of that age, with everything else that is not left to chance.</summary>
        public Bag Worth(RewardDef r, int era) {
            Bag all = new();
            if (r.share > 0) {
                foreach (KeyValuePair<string, long> e in content.eras[era - 1].wage) {
                    all[e.Key] = VillageRules.Portion(e.Value, r.share);
                }
            }
            foreach (KeyValuePair<string, long> e in r.loot) {
                all[e.Key] = all.Or(e.Key, 0) + e.Value;
            }
            return all;
        }

        /// <summary>Food, gold and oil that count as collected, for the goals of the day: rewards for goals and targets never do.</summary>
        public void Collected(Village v, Bag all) {
            foreach (KeyValuePair<string, long> e in all) {
                v.Count("got:" + e.Key, content.Common(e.Key) ? e.Value : 0);
            }
        }

        /// <summary>Gives what the town went and got for itself, which counts as collected as far as there is room for it.</summary>
        internal void Earn(Village v, RewardDef r) {
            Bag all = Worth(r, rules.Era(v));
            foreach (KeyValuePair<string, long> e in Spills(v, all)) {
                all[e.Key] = all.Get(e.Key) - e.Value;
            }
            Collected(v, all);
            Give(v, r, v.cargo);
        }

        /// <summary>The food, gold, oil and Rubies of this for which the town has no room.</summary>
        public Bag Spills(Village v, Bag all) {
            Bag over = new();
            foreach (KeyValuePair<string, long> e in all) {
                long rest = rules.Spills(e.Key) ? e.Value - Math.Max(0, rules.Storage(v, e.Key) - v.Amount(e.Key)) : 0;
                if (rest > 0) {
                    over[e.Key] = rest;
                }
            }
            return over;
        }

        /// <summary>Puts all of this into the town and notes in note what came in, and with LOST before it that for which the stores had no room.</summary>
        public void Bring(Village v, Bag all, Bag note) {
            Bag over = Spills(v, all);
            foreach (KeyValuePair<string, long> e in all) {
                rules.Stock(v, e.Key, e.Value);
                long rest = over.Or(e.Key, 0);
                if (e.Value > rest) {
                    note.Plus(e.Key, e.Value - rest);
                }
                if (rest > 0) {
                    note.Plus(LOST + e.Key, rest);
                }
            }
        }

        /// <summary>Puts a reward into the town and notes in note what it was.</summary>
        public void Give(Village v, RewardDef r, Bag note) {
            Bring(v, Worth(r, rules.Era(v)), note);
            for (int i = 0; i < r.goods + r.national; i++) {
                string good = AnyGood(v, i >= r.goods);
                if (good != "") {
                    v.resources.Plus(good, 1L);
                    note.Plus(good, 1L);
                }
            }
            foreach (KeyValuePair<string, int> e in r.items) {
                if (content.Tactic(e.Key) != null) {
                    v.stock.Plus(e.Key, e.Value);
                } else {
                    v.bag.Plus(e.Key, e.Value);
                }
                note.Plus(e.Key, (long)e.Value);
            }
        }

        /// <summary>The same reward with so many percent more food, gold and oil, or of everything that is counted if all.</summary>
        public RewardDef Richer(RewardDef r, int percent, bool all) {
            RewardDef rich = new RewardDef();
            rich.share = (int)VillageRules.Portion(r.share, 100 + percent);
            rich.goods = r.goods;
            rich.national = r.national;
            if (all) {
                rich.goods = (int)VillageRules.Portion(r.goods, 100 + percent);
                rich.national = (int)VillageRules.Portion(r.national, 100 + percent);
            }
            foreach (KeyValuePair<string, long> e in r.loot) {
                rich.loot[e.Key] = all || content.Common(e.Key) ? VillageRules.Portion(e.Value, 100 + percent) : e.Value;
            }
            rich.items.PutAll(r.items);
            return rich;
        }

        /// <summary>One of the things that may lie in a chest, by chance. A device learns from the server what it was.</summary>
        internal string Open(Village v, ItemDef item) {
            List<RewardDef> chest = item.chest;
            foreach (RewardDef r in chest) {
                if (!Fits(v, r)) {
                    return VillageRules.CAPACITY;
                }
                if (item.shipment && !Lands(v, r)) {
                    return VillageRules.STORAGE_FULL;
                }
            }
            v.cargo.Clear();
            if (v.luck != 0) {
                RewardDef r = chest[rules.growth.Roll(v, chest.Count)];
                Earn(v, item.spread == 0 ? r : Richer(r, rules.growth.Roll(v, 2 * item.spread + 1) - item.spread, false));
            }
            v.Count("opened", 1);
            return VillageRules.OK;
        }

        /// <summary>Whether the stores have a little room for what a shipment brings: that is enough to open it, and what does not fit is lost.</summary>
        private bool Lands(Village v, RewardDef r) {
            foreach (string what in Worth(r, rules.Era(v)).Keys) {
                if (content.Common(what) && rules.Storage(v, what) - v.Amount(what) < content.depot.shipRoom) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>The last of these that begins at so many or fewer; the first one if none does.</summary>
        public static RewardDef Tier(List<TierDef> tiers, int at) {
            RewardDef brings = tiers[0].brings;
            foreach (TierDef t in tiers) {
                if (t.from <= at) {
                    brings = t.brings;
                }
            }
            return brings;
        }

        /// <summary>One of the common trade goods, or of those that nations are known for, by chance; empty on a device, which cannot know.</summary>
        public string AnyGood(Village v, bool national) {
            if (v.luck == 0) {
                return "";
            }
            List<string> kinds = new(content.depot.common);
            if (national) {
                kinds = new(content.depot.national.Values);
            }
            return kinds[rules.growth.Roll(v, kinds.Count)];
        }

        /// <summary>Puts the trade goods into the town that its troops bring home from a battle won with so many stars against somebody of nation, and notes them. Only the server does this.
        /// Something that was learned can make each of them more likely, and more of each come if any does. Barbarians have no nation that is known for anything.</summary>
        public void Won(Village v, int stars, string nation, int more, int least, Bag note) {
            int era = rules.Era(v) - 1;
            foreach (WinDef w in content.depot.wins) {
                string good = w.good == "" ? content.depot.national.Or(nation, "") : w.good;
                if (w.stars != stars || good == "" || w.chance[era] == 0) {
                    continue;
                }
                int luck = rules.growth.Tenths(v, "luck:" + good, false) + (w.good == "" ? rules.growth.Tenths(v, "luck:national", false) : 0);
                if (rules.growth.Roll(v, 1000) >= w.chance[era] * 10 + luck) {
                    continue;
                }
                Carry(v, good, Math.Max(least, w.least[era] + rules.growth.Roll(v, w.more[era] - w.least[era] + 1) + more), note);
            }
        }

        /// <summary>The same for a battle of the campaign: common goods, and only chance decides which.</summary>
        public void WonMission(Village v, int stars, Bag note) {
            for (int i = 0; stars >= content.depot.missionStars && i < content.depot.missionGoods; i++) {
                Carry(v, AnyGood(v, false), 1, note);
            }
        }

        /// <summary>What troops bring home is lost if there is no room for it, trade goods too.</summary>
        private void Carry(Village v, string good, long count, Bag note) {
            long kept = rules.Grant(v, good, count);
            if (kept > 0) {
                note.Plus(good, kept);
            }
            if (kept < count) {
                note.Plus(LOST + good, count - kept);
            }
        }

        // ------------------------------------------------------------------ blessings and peace treaties

        /// <summary>What the blessings at work give of one kind.</summary>
        public int Sum(Village v, string kind) {
            return Tenths(v, kind) / 10;
        }

        public int Tenths(Village v, string kind) {
            int total = 0;
            foreach (Village.Boost b in v.boosts) {
                ItemDef i = content.Item(b.item);
                total += i == null ? 0 : Given(v, i, kind);
            }
            return total;
        }

        /// <summary>What a blessing gives of one kind in this town, in tenths.</summary>
        public int Given(Village v, ItemDef i, string kind) {
            int amount = 10 * Growth.AmountOf(i.gives, kind);
            if (amount == 0 || i.works == 0 && Uses(i) == 0) {
                return amount;
            }
            int more = rules.growth.Learned(v, "blessing") + rules.growth.Learned(v, "bless:" + i.id); // nothing else than learning does this, or it would go in circles
            return (int)VillageRules.More(amount, more);
        }

        /// <summary>For how many battles it is good, 0 if it goes by the clock.</summary>
        public static int Uses(ItemDef i) {
            return i.attacks + i.defences;
        }

        /// <summary>How long a blessing works in this town.</summary>
        public long Lasts(Village v, ItemDef i) {
            return VillageRules.Portion(i.works * MINUTE_MS, 100 + rules.growth.Learned(v, "blessing:time") / 10);
        }

        private void Lay(Village v, string item, long until, int uses, long now) {
            Village.Boost fresh = new Village.Boost();
            fresh.item = item;
            fresh.until = until;
            fresh.uses = uses;
            rules.Keeping(v, now, () => v.boosts.Add(fresh));
        }

        /// <summary>Something outside the town gives a blessing, like the pass of an event.</summary>
        public void Grant(Village v, string item, long until, long now) {
            rules.Settle(v, now);
            foreach (Village.Boost b in v.boosts) {
                if (b.item == item) {
                    b.until = Math.Max(b.until, until);
                    return;
                }
            }
            if (until > now) {
                Lay(v, item, until, 0, now);
            }
        }

        /// <summary>The blessing at work that does the same, whatever its size: there can be only one. Null if there is none. What the town was granted is no blessing.</summary>
        public Village.Boost Working(Village v, ItemDef item) {
            foreach (Village.Boost b in v.boosts) {
                ItemDef other = content.Item(b.item);
                if (other != null && other.works + Uses(other) > 0 && other.gives[0].kind == item.gives[0].kind) {
                    return b;
                }
            }
            return null;
        }

        /// <summary>From now on.</summary>
        internal void Bless(Village v, ItemDef item, long now) {
            int uses = Uses(item);
            Lay(v, item.id, uses > 0 ? 0 : now + Lasts(v, item), uses, now);
            if (item.gives.Count > 0 && item.gives[0].kind == Land.GAME) {
                v.comesAt.Remove(Land.GAME); // the next one comes sooner from this moment on
            }
        }

        /// <summary>The town has attacked: what is good for so many attacks has served in one more. What helps the troops of one hall has done so only if some of
        /// them came onto the field. came: the words for all who did, see Growth#wordsFor.</summary>
        public void Attacked(Village v, Names came, long now) {
            for (int i = v.boosts.Count - 1; i >= 0; i--) {
                ItemDef item = content.Item(v.boosts[i].item);
                string kind = item == null || item.attacks == 0 ? "" : item.gives[0].kind;
                if (kind != "" && (kind.IndexOf(":") < 0 || came.Contains(kind.Substring(kind.IndexOf(":") + 1)))) {
                    Serve(v, v.boosts[i], now);
                }
            }
        }

        /// <summary>The town was attacked. What sets its traps again has served if any had gone off, everything else that protects it only if it has suffered enough.</summary>
        public void Defended(Village v, bool suffered, bool sprung, long now) {
            for (int i = v.boosts.Count - 1; i >= 0; i--) {
                ItemDef item = content.Item(v.boosts[i].item);
                if (item != null && item.defences > 0 && (item.gives[0].kind == REARM ? sprung : suffered)) {
                    Serve(v, v.boosts[i], now);
                }
            }
        }

        /// <summary>One battle less. What the town was granted goes by the clock alone.</summary>
        private void Serve(Village v, Village.Boost b, long now) {
            if (b.uses > 0) {
                b.uses--;
                if (b.uses == 0) {
                    rules.Keeping(v, now, () => v.boosts.Remove(b));
                }
            }
        }

        /// <summary>Whether this would sign a Peace Treaty. A town does not know whether it has one already: whoever does asks here first.</summary>
        public bool Signs(PlayerAction a) {
            ItemDef item = a.type == "use" ? content.Item(a.target) : null;
            return a.type == "treaty" || item != null && item.gives.Count > 0 && item.gives[0].kind == TREATY;
        }

        /// <summary>target is something from the inventory.</summary>
        internal string Use(Village v, PlayerAction a, long now) {
            ItemDef item = content.Item(a.target);
            if (item == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (v.bag.Or(item.id, 0) == 0) {
                return VillageRules.NOTHING_THERE;
            }
            string manual = item.manual;
            if (manual != "") {
                return rules.haste.Study(v, a, item, now);
            }
            if (item.piece != null) {
                return rules.museum.Bring(v, item);
            }
            List<RewardDef> chest = item.chest;
            if (chest.Count > 0) {
                string code = Open(v, item);
                if (code == VillageRules.OK) {
                    Haste.Take(v, item.id, 1);
                    rules.emissary.Opened(v, item.id, now);
                }
                return code;
            }
            if (item.invites != "") {
                string code = rules.council.Invited(v, item.invites, now);
                if (code == VillageRules.OK) {
                    Haste.Take(v, item.id, 1);
                }
                return code;
            }
            if (item.gives.Count == 0) { // among others the charges of a directive, which are used up by the drone
                return VillageRules.BAD_REQUEST;
            }
            if (item.gives[0].kind == TREATY) {
                v.truceMs += item.works * MINUTE_MS;
            } else if (Working(v, item) != null) {
                return VillageRules.ALREADY_DONE;
            } else {
                Bless(v, item, now);
            }
            Haste.Take(v, item.id, 1);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ Marco Polo

        /// <summary>Until when he stays, or 0 while he is away.</summary>
        public long MerchantLeaves(long now) {
            long day = now / DAY_MS;
            long since = day % content.merchant.every;
            return since < content.merchant.stays ? (day - since + content.merchant.stays) * DAY_MS : 0;
        }

        public long MerchantComes(long now) {
            long day = now / DAY_MS;
            return (day - day % content.merchant.every + content.merchant.every) * DAY_MS;
        }

        internal string Trade(Village v, PlayerAction a, long now) {
            OfferDef offer = null;
            foreach (OfferDef o in content.merchant.offers) {
                if (o.id == a.target) {
                    offer = o;
                }
            }
            if (offer == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (rules.Era(v) < content.merchant.era) {
                return VillageRules.ERA_REQUIRED;
            }
            if (MerchantLeaves(now) == 0) {
                return VillageRules.NOTHING_THERE;
            }
            if (!Fits(v, offer.brings)) {
                return VillageRules.CAPACITY;
            }
            Bag price = new();
            price[RUBIES] = offer.rubies;
            string gate = rules.Pay(v, price, 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            v.cargo.Clear();
            Earn(v, offer.brings);
            v.Count("traded", 1);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ coalitions

        /// <summary>How many can be formed for one war.</summary>
        public int CoalitionRoom(Village v) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (b.type == EMBASSY && b.level > 0) {
                    best = Math.Max(best, content.Building(EMBASSY).At(b.level).coalitions);
                }
            }
            return best;
        }

        /// <summary>A stronger coalition asks for more.</summary>
        public Bag CoalitionPrice(Village v, CoalitionDef c) {
            Bag price = new();
            int level = v.UnitLevel(c.id);
            int fewer = rules.growth.Sum(v, "cost:coalition:goods", false) + (level >= HIGH ? rules.growth.Sum(v, "cost:coalition:goods:" + HIGH, false) : 0);
            foreach (KeyValuePair<string, long> e in c.levels[level - 1].goods) {
                price[e.Key] = Math.Max(1, e.Value - fewer);
            }
            return price;
        }

        /// <summary>What the coalitions of this town give of one kind, in its World War.</summary>
        public int Allied(Village v, string kind) {
            int total = 0;
            foreach (string id in v.formed) {
                CoalitionDef c = content.Coalition(id);
                total += c == null ? 0 : Growth.Risen(c.gives, kind, v.UnitLevel(id));
            }
            return total;
        }

        /// <summary>For one World War. On War Day the War Bases stay as they are: only a coalition for one's own attacks can still be formed.</summary>
        internal string Form(Village v, PlayerAction a, long now) {
            CoalitionDef c = content.Coalition(a.target);
            if (c == null) {
                return VillageRules.BAD_REQUEST;
            }
            int room = CoalitionRoom(v);
            if (room == 0 || rules.Best(v, EMBASSY) < c.house) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.warDay > now && c.side != "attack") {
                return VillageRules.WAR_DAY;
            }
            if (v.formed.Contains(c.id)) {
                return VillageRules.ALREADY_DONE;
            }
            if (v.formed.Count >= room) {
                return VillageRules.LIMIT_REACHED;
            }
            if (rules.Shut(v, EMBASSY)) {
                return VillageRules.BUSY;
            }
            string gate = rules.Pay(v, CoalitionPrice(v, c), 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            v.formed.Add(c.id);
            v.Count("allied", 1);
            return VillageRules.OK;
        }
    }
}
