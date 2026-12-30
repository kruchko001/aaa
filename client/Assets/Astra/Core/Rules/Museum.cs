// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Museum.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>The Museum. An artifact is of one of seven types and belongs to one hall: the Main Hall, or the one that counts in a World War instead. On display in an
    /// exhibit for its type it gives as many benefits as it has stars. Stars take time and Museum Resources, levels take Blueprints, and one benefit can be drawn
    /// again for Crowns. Nobody can craft a Legendary artifact, and what it gives never changes; a Mythical one is a stronger version of it with one benefit more.
    /// In the Showcase each of them gives a single benefit.</summary>
    public sealed class Museum {
        public const string HOUSE = "museum";
        public const string SHOWCASE = "showcase";
        public const string LEGENDARY = "legendary";
        public const string MYTHICAL = "mythical";
        public const string FRAGMENTS = "fragments";
        public const string BLUEPRINTS = "blueprints";
        /// <summary>The wonder that adds an exhibit to each hall and sends a chest from time to time.</summary>
        public const string HERMITAGE = "hermitage";
        /// <summary>Without it there are no World Wars.</summary>
        internal const string ALLIES = "alliancegate";
        /// <summary>Every artifact has so many benefits; a Mythical one has one more.</summary>
        internal const int BENEFITS = 5;
        /// <summary>The tiers of Legendary and Mythical artifacts come after the three of all others.</summary>
        private const int MYTHICAL_TIER = 5;
        private const int THREE_STARS = 3;
        private const string OIL = "oil";
        /// <summary>The day on which an artifact was last crafted for Mysterious Fragments by itself, and many at once.</summary>
        private const string CRAFTED_ONE = "craftDay";
        private const string CRAFTED_MANY = "craftManyDay";
        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly MuseumDef def;
        private readonly VillageRules rules;

        internal Museum(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.museum;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ what an artifact is

        /// <summary>Legendary and Mythical artifacts.</summary>
        public bool Precious(Village.Find f) {
            return content.Find(f.kind).type == LEGENDARY;
        }

        public string TypeOf(Village.Find f) {
            return f.mythical ? MYTHICAL : content.Find(f.kind).type;
        }

        public string HallOf(Village.Find f) {
            return content.Find(f.kind).hall;
        }

        public TypeDef Type(string id) {
            foreach (TypeDef t in def.types) {
                if (t.id == id) {
                    return t;
                }
            }
            return null;
        }

        /// <summary>What can be drawn for artifacts of this type in that hall; nothing if nobody can craft one.</summary>
        private static List<string> Pool(TypeDef t, string hall) {
            return hall == Growth.WAR ? t.warPool : t.homePool;
        }

        /// <summary>The benefit at this place; empty while a device does not know it yet.</summary>
        public string Benefit(Village.Find f, int at) {
            if (!Precious(f)) {
                return f.traits[at];
            }
            FindDef d = content.Find(f.kind);
            return d.hall == Growth.WAR ? d.war[at] : d.home[at];
        }

        /// <summary>From 1 to 5: the last two are those of Legendary and Mythical artifacts.</summary>
        public int Tier(Village.Find f, int at) {
            return f.mythical ? MYTHICAL_TIER : Precious(f) ? MYTHICAL_TIER - 1 : f.tiers[at];
        }

        /// <summary>What a benefit gives, in tenths of a percent: every level adds one percent.</summary>
        public int Worth(string kind, int tier, int level) {
            return 10 * (content.Benefit(kind).bases[tier - 1] + level - 1);
        }

        /// <summary>The last level of a benefit.</summary>
        public int LevelMost() {
            return def.levels.Count + 1;
        }

        /// <summary>The same for a benefit of an artifact at a level.</summary>
        public int WorthAt(Village.Find f, int at, int level) {
            string kind = Benefit(f, at);
            return kind == "" ? 0 : Worth(kind, Tier(f, at), level);
        }

        /// <summary>What it gives in this town. A law adds a point to every percentage, and in the World War Hall something that was learned adds one to all that Legendary artifacts give, but not to Mythical ones.</summary>
        public int WorthIn(Village v, Village.Find f, int at, int level) {
            string kind = Benefit(f, at);
            int more = kind == "" || content.Benefit(kind).counted ? 0 : 10 * rules.laws.Sum(v, "artifacts");
            more += Precious(f) && !f.mythical && HallOf(f) == Growth.WAR ? rules.growth.Learned(v, "warhall") : 0;
            return WorthAt(f, at, level) + more;
        }

        // ------------------------------------------------------------------ what it all adds up to

        /// <summary>Everything on display in this hall, and what is chosen in its Showcase, in percent.</summary>
        public int Sum(Village v, string kind, string hall) {
            int tenths = 0;
            foreach (Village.Find f in v.finds) {
                if (f.wing != "" && f.house == HOUSE && HallOf(f) == hall) {
                    tenths += Given(v, f, kind);
                }
            }
            return tenths / 10;
        }

        /// <summary>What an artifact on display gives of this kind, in tenths of a percent.</summary>
        public int Given(Village v, Village.Find f, string kind) {
            if (f.wing == SHOWCASE) {
                return f.pick < f.rank && Benefit(f, f.pick) == kind && !Exhibited(v, f) ? WorthIn(v, f, f.pick, f.levels[f.pick]) : 0;
            }
            int total = 0;
            for (int i = 0; i < f.levels.Count && i < f.rank; i++) {
                total += Benefit(f, i) == kind ? WorthIn(v, f, i, f.levels[i]) : 0;
            }
            return total;
        }

        /// <summary>Whether the same artifact stands in an exhibit: then it does nothing in the Showcase.</summary>
        public bool Exhibited(Village v, Village.Find f) {
            foreach (Village.Find o in v.finds) {
                if (o.kind == f.kind && o.wing == HallOf(f)) {
                    return true;
                }
            }
            return false;
        }

        // ------------------------------------------------------------------ exhibits and the Showcase

        public int Level(Village v) {
            return rules.Best(v, HOUSE);
        }

        /// <summary>Whether there is anything to do in this hall. World Wars are a matter for alliances.</summary>
        public bool Opens(Village v, string hall) {
            return Level(v) > 0 && (hall == Growth.HOME || rules.Standing(v, ALLIES));
        }

        /// <summary>The levels of the Museum that open an exhibit for this type in that hall.</summary>
        public List<int> Opened(TypeDef t, string hall) {
            return hall == Growth.WAR ? t.warAt : t.homeAt;
        }

        private static int UpTo(List<int> steps, int level) {
            int n = 0;
            foreach (int at in steps) {
                n += at <= level ? 1 : 0;
            }
            return n;
        }

        public int Exhibits(TypeDef t, string hall, int level) {
            return UpTo(Opened(t, hall), level);
        }

        /// <summary>All exhibits of a hall in a Museum of that level.</summary>
        public int ExhibitsIn(string hall, int level) {
            int n = 0;
            foreach (TypeDef t in def.types) {
                n += Exhibits(t, hall, level);
            }
            return n;
        }

        /// <summary>One more in each hall comes from the Hermitage Museum: for any type but Mythical.</summary>
        public int Extra(Village v) {
            return rules.Complete(v, HERMITAGE) ? 1 : 0;
        }

        /// <summary>Places in the Showcase of each hall.</summary>
        public int Places(int level) {
            return UpTo(def.showcaseAt, level);
        }

        private int Displayed(Village v, string hall, string type) {
            int n = 0;
            foreach (Village.Find f in v.finds) {
                n += f.wing == hall && f.house == HOUSE && TypeOf(f) == type ? 1 : 0;
            }
            return n;
        }

        /// <summary>Artifacts on display in this hall that have no exhibit of their own type.</summary>
        public int Beyond(Village v, string hall) {
            int n = 0;
            foreach (TypeDef t in def.types) {
                n += Math.Max(0, Displayed(v, hall, t.id) - Exhibits(t, hall, Level(v)));
            }
            return n;
        }

        /// <summary>Whether an artifact of this type would find an exhibit in that hall.</summary>
        public bool Free(Village v, string hall, string type) {
            return Displayed(v, hall, type) < Exhibits(Type(type), hall, Level(v)) || type != MYTHICAL && Beyond(v, hall) < Extra(v);
        }

        /// <summary>How many artifacts of this hall are in the Showcase.</summary>
        public int Showing(Village v, string hall) {
            int n = 0;
            foreach (Village.Find f in v.finds) {
                n += f.wing == SHOWCASE && HallOf(f) == hall ? 1 : 0;
            }
            return n;
        }

        /// <summary>Until a war is over nothing on display for it can be changed.</summary>
        public bool Locked(Village v, Village.Find f, long now) {
            return v.warDay > now && f.wing != "" && HallOf(f) == Growth.WAR;
        }

        /// <summary>The star of this artifact is being worked on.</summary>
        public bool Unlocking(Village v, Village.Find f) {
            Village.Lesson l = v.lessons.Get(HOUSE);
            return l != null && l.subject == "" + f.id;
        }

        /// <summary>An artifact about which a device knows already what it is.</summary>
        private Village.Find Mine(Village v, int id) {
            Village.Find f = v.Treasure(id);
            return f == null || f.house != HOUSE || f.kind == "" ? null : f;
        }

        /// <summary>target is the hall, or the Showcase, or empty to put it away.</summary>
        internal string Display(Village v, PlayerAction a, long now) {
            Village.Find f = Mine(v, a.building);
            if (f == null || !(a.target == "" || a.target == HallOf(f) || a.target == SHOWCASE && Precious(f))) {
                return VillageRules.BAD_REQUEST;
            }
            if (f.wing == a.target) {
                return VillageRules.ALREADY_DONE;
            }
            if (v.warDay > now && HallOf(f) == Growth.WAR) {
                return VillageRules.WAR_DAY;
            }
            if (Unlocking(v, f)) {
                return VillageRules.BUSY;
            }
            string gate = a.target == "" ? VillageRules.OK : Place(v, f, a.target);
            if (gate == VillageRules.OK) {
                v.Count("displayed", a.target == "" ? 0 : 1);
                rules.Keeping(v, now, () => f.wing = a.target);
            }
            return gate;
        }

        // ------------------------------------------------------------------ loadouts

        /// <summary>The loadout that is on display in this hall, counted from 0.</summary>
        public int Arranged(Village v, string hall) {
            return v.arranged.Or(hall, 0);
        }

        /// <summary>What a loadout keeps that is not on display now; null for one that nobody has used yet.</summary>
        private Village.Arrangement Arrangement(Village v, string hall, int number) {
            foreach (Village.Arrangement one in v.arrangements) {
                if (one.hall == hall && one.number == number) {
                    return one;
                }
            }
            return null;
        }

        /// <summary>target is the hall, x the loadout that goes on display there. What was on display is kept until that loadout
        /// is wanted again. One that nobody has used yet begins with what is on display already.</summary>
        internal string Arrange(Village v, PlayerAction a, long now) {
            if (!(a.target == Growth.HOME || a.target == Growth.WAR) || a.x < 0 || a.x >= def.loadouts) {
                return VillageRules.BAD_REQUEST;
            }
            if (!Opens(v, a.target)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            int was = Arranged(v, a.target);
            if (was == a.x) {
                return VillageRules.ALREADY_DONE;
            }
            if (v.warDay > now && a.target == Growth.WAR) {
                return VillageRules.WAR_DAY;
            }
            Village.Arrangement kept = Arrangement(v, a.target, was);
            if (kept == null) {
                kept = new Village.Arrangement();
                kept.hall = a.target;
                kept.number = was;
                v.arrangements.Add(kept);
            }
            kept.artifacts.Clear();
            kept.honored.Clear();
            foreach (Village.Find f in v.finds) {
                if (f.house == HOUSE && f.wing == a.target) {
                    kept.artifacts.Add(f.id);
                } else if (f.house == HOUSE && f.wing == SHOWCASE && HallOf(f) == a.target) {
                    kept.honored.Add(f.id);
                }
            }
            v.arranged[a.target] = a.x;
            Village.Arrangement next = Arrangement(v, a.target, a.x);
            if (next != null) {
                rules.Keeping(v, now, () => Hang(v, next));
            }
            return VillageRules.OK;
        }

        /// <summary>What has been sold, is being worked on or finds no place any more is left out.</summary>
        private void Hang(Village v, Village.Arrangement next) {
            foreach (Village.Find f in v.finds) {
                if (f.house == HOUSE && f.wing != "" && HallOf(f) == next.hall) {
                    f.wing = "";
                }
            }
            foreach (int id in next.artifacts) {
                Hang(v, id, next.hall);
            }
            foreach (int id in next.honored) {
                Hang(v, id, SHOWCASE);
            }
        }

        private void Hang(Village v, int id, string where) {
            Village.Find f = Mine(v, id);
            if (f != null && !Unlocking(v, f) && Place(v, f, where) == VillageRules.OK) {
                f.wing = where;
            }
        }

        /// <summary>Whether there is a place. The Showcase takes every artifact once, and so do the exhibits for Mythical ones.</summary>
        private string Place(Village v, Village.Find f, string where) {
            bool once = where == SHOWCASE || f.mythical;
            foreach (Village.Find o in v.finds) {
                if (once && o.wing == where && o.kind == f.kind && o.mythical == f.mythical) {
                    return VillageRules.TWICE;
                }
            }
            if (!Opens(v, HallOf(f))) {
                return VillageRules.FACILITY_REQUIRED;
            }
            bool fits = where == SHOWCASE ? Showing(v, HallOf(f)) < Places(Level(v)) : Free(v, where, TypeOf(f));
            if (!fits) {
                return VillageRules.CAPACITY;
            }
            return VillageRules.OK;
        }

        /// <summary>x is the benefit that an artifact shall give in the Showcase.</summary>
        internal string Pick(Village v, PlayerAction a, long now) {
            Village.Find f = Mine(v, a.building);
            if (f == null || !Precious(f) || a.x < 0 || a.x >= f.rank) {
                return VillageRules.BAD_REQUEST;
            }
            if (Locked(v, f, now)) {
                return VillageRules.WAR_DAY;
            }
            rules.Keeping(v, now, () => f.pick = a.x);
            return VillageRules.OK;
        }

        /// <summary>What has lost its exhibit goes back into the storage.</summary>
        internal void Tidy(Village v) {
            foreach (Village.Find f in v.finds) {
                if (f.wing == Growth.HOME || f.wing == Growth.WAR) {
                    bool over = f.house == HOUSE && Beyond(v, f.wing) > Extra(v) && Displayed(v, f.wing, TypeOf(f)) > Exhibits(Type(TypeOf(f)), f.wing, Level(v));
                    f.wing = over ? "" : f.wing;
                }
            }
        }

        // ------------------------------------------------------------------ crafting

        /// <summary>Artifacts that are not on display.</summary>
        public int Waiting(Village v) {
            return rules.growth.InChest(v, HOUSE);
        }

        public int Storage(Village v) {
            return Level(v) == 0 ? 0 : def.room + v.racks * def.roomEach + rules.growth.Sum(v, "museum:spare", false);
        }

        /// <summary>What this costs once something makes the work of the Museum cheaper: "museum:gold", "museum:supplies" and so on.</summary>
        private Bag Cheaper(Village v, Bag price) {
            Bag less = new();
            foreach (KeyValuePair<string, long> e in price) {
                less[e.Key] = Math.Max(1, Fewer(v, e.Key, e.Value));
            }
            return less;
        }

        private long Fewer(Village v, string what, long amount) {
            return VillageRules.Portion(amount, 100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "museum:" + what, false)));
        }

        /// <summary>Mysterious Fragments for so many artifacts. Some have learned to need fewer for the first one of a day, and for the first time they craft many at once.</summary>
        public long CraftPrice(Village v, int count, long now) {
            bool first = v.stats.Or(count == 1 ? CRAFTED_ONE : CRAFTED_MANY, 0) < now / DAY_MS;
            return (count == 1 ? def.craft : def.manyCost) - (first ? rules.growth.Sum(v, count == 1 ? "craft:one" : "craft:many", false) : 0);
        }

        /// <summary>The same in Crowns.</summary>
        public int CraftCrowns(int count) {
            return count == 1 ? def.craftCrowns : def.manyCrowns;
        }

        /// <summary>How often in a hundred a crafted artifact begins with one star, with two and so on. What was learned makes three stars more likely.</summary>
        public List<int> StarOdds(Village v) {
            List<int> odds = new(def.starOdds);
            int luck = Math.Min(odds[0], rules.growth.Sum(v, "craft:stars", false));
            odds[0] = odds[0] - luck;
            odds[THREE_STARS - 1] = odds[THREE_STARS - 1] + luck;
            return odds;
        }

        /// <summary>target is what it is paid with, Mysterious Fragments or Crowns, count one or so many at once. Chance says for which hall it is.</summary>
        internal string Craft(Village v, PlayerAction a, long now) {
            if (!(a.target == FRAGMENTS || a.target == Goods.CROWNS) || a.count != 1 && a.count != def.many) {
                return VillageRules.BAD_REQUEST;
            }
            if (Level(v) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (Waiting(v) + a.count > Storage(v)) {
                return VillageRules.LIMIT_REACHED;
            }
            string gate = rules.growth.PayIn(v, a.target, a.target == FRAGMENTS ? CraftPrice(v, a.count, now) : CraftCrowns(a.count));
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (a.target == FRAGMENTS) {
                v.Most(a.count == 1 ? CRAFTED_ONE : CRAFTED_MANY, now / DAY_MS);
            }
            for (int i = 0; i < a.count; i++) {
                Arrive(v, "", SomeHall(v), 0);
            }
            v.Count("unearthed", a.count);
            v.Count("crafted", a.count);
            return VillageRules.OK;
        }

        /// <summary>The World War Hall gets nothing as long as nobody can use it.</summary>
        private string SomeHall(Village v) {
            return v.luck != 0 && Opens(v, Growth.WAR) && rules.growth.Roll(v, 100) < def.warOdds ? Growth.WAR : Growth.HOME;
        }

        /// <summary>An artifact of this type comes, or any that can be crafted; with so many stars, or as chance has it. A device learns from the server which one it is.</summary>
        private void Arrive(Village v, string type, string hall, int rank) {
            Village.Find f = new Village.Find();
            f.id = v.nextId++;
            f.house = HOUSE;
            v.finds.Add(f);
            if (v.luck == 0) {
                return;
            }
            string wanted = type;
            if (wanted == "") {
                List<string> types = new();
                foreach (TypeDef t in def.types) {
                    if (Pool(t, hall).Count > 0) {
                        types.Add(t.id);
                    }
                }
                wanted = types[rules.growth.Roll(v, types.Count)];
            }
            List<string> kinds = new();
            foreach (FindDef d in content.growth.finds) {
                if (d.hall == hall && (wanted == MYTHICAL ? d.mythical : d.type == wanted)) {
                    kinds.Add(d.id);
                }
            }
            f.kind = kinds[rules.growth.Roll(v, kinds.Count)];
            f.mythical = wanted == MYTHICAL;
            f.rank = rank > 0 ? rank : rules.growth.Rank(v, StarOdds(v));
            for (int i = 0; i < BENEFITS + (f.mythical ? 1 : 0); i++) {
                f.levels.Add(1);
                if (!Precious(f)) {
                    f.traits.Add("");
                    f.tiers.Add(1);
                    Draw(v, f, i, def.tierOdds);
                }
            }
        }

        /// <summary>Draws the benefit at this place: one that is of use in this age, and that is not there twice already. The same one never comes again just as it was.</summary>
        private void Draw(Village v, Village.Find f, int at, List<int> odds) {
            List<string> open = new();
            foreach (string kind in Pool(Type(TypeOf(f)), HallOf(f))) {
                int others = 0;
                for (int i = 0; i < f.traits.Count; i++) {
                    others += i != at && f.traits[i] == kind ? 1 : 0;
                }
                if (others < 2 && content.Benefit(kind).era <= rules.Era(v)) {
                    open.Add(kind);
                }
            }
            int pick = rules.growth.Roll(v, open.Count);
            int tier = rules.growth.Rank(v, odds);
            if (open[pick] == f.traits[at] && f.tiers[at] == tier) {
                pick = (pick + 1) % open.Count;
            }
            f.traits[at] = open[pick];
            f.tiers[at] = tier;
        }

        /// <summary>An artifact that has waited in the inventory.</summary>
        internal string Bring(Village v, ItemDef item) {
            if (Level(v) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (Waiting(v) >= Storage(v)) {
                return VillageRules.LIMIT_REACHED;
            }
            PieceDef p = item.piece;
            Haste.Take(v, item.id, 1);
            Arrive(v, p.type, p.hall, p.rank);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ stars

        public UnlockDef Next(Village.Find f) {
            return f.rank < f.levels.Count ? def.unlocks[f.rank - 1] : null;
        }

        public Bag UnlockPrice(Village v, UnlockDef u) {
            return Cheaper(v, u.cost);
        }

        public long UnlockMs(Village v, UnlockDef u) {
            return VillageRules.Portion(u.seconds * 1000L, 100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "museum:time", false)));
        }

        /// <summary>Opens the next benefit. That takes a while, only one artifact at a time can be worked on, and it cannot be on display meanwhile.</summary>
        internal string Unlock(Village v, PlayerAction a, long now) {
            Village.Find f = Mine(v, a.building);
            if (f == null) {
                return VillageRules.BAD_REQUEST;
            }
            UnlockDef u = Next(f);
            if (u == null) {
                return VillageRules.MAX_LEVEL;
            }
            if (Locked(v, f, now)) {
                return VillageRules.WAR_DAY;
            }
            if (v.lessons.ContainsKey(HOUSE)) {
                return VillageRules.BUSY;
            }
            Bag price = UnlockPrice(v, u);
            string gate = rules.Pay(v, price, 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            Village.Lesson l = new Village.Lesson();
            l.subject = "" + f.id;
            l.startedAt = now;
            l.endsAt = now + UnlockMs(v, u);
            l.paid.PutAll(price);
            v.lessons[HOUSE] = l;
            if (f.wing != "") {
                rules.Keeping(v, now, () => f.wing = "");
            }
            return VillageRules.OK;
        }

        internal void Unlocked(Village v, Village.Lesson l) {
            foreach (Village.Find f in v.finds) {
                if (l.subject == "" + f.id) {
                    f.rank++;
                    v.Count("unlocked", 1);
                    v.Count("crafted", 1); // not when it begins: that can still be called off for nothing
                }
            }
        }

        // ------------------------------------------------------------------ levels, and other benefits

        /// <summary>What the next level of a benefit costs: Blueprints, and whatever its type asks for or, if it is a Legendary artifact, the artifact itself.</summary>
        public Bag LevelPrice(Village v, Village.Find f, int at) {
            int level = f.levels[at];
            PolishDef next = def.levels[level - 1];
            Bag price = new();
            price[BLUEPRINTS] = Fewer(v, BLUEPRINTS, next.blueprints);
            string own = content.Find(f.kind).pays;
            string pays = own == "" ? Type(TypeOf(f)).pays : own;
            pays = content.eras[rules.Era(v) - 1].crown.ContainsKey(pays) ? pays : "gold"; // before there is any oil
            price[pays] = Fewer(v, pays, pays == OIL ? next.oil : next.plain);
            return price;
        }

        /// <summary>x is the benefit.</summary>
        internal string LevelUp(Village v, PlayerAction a, long now) {
            Village.Find f = Mine(v, a.building);
            if (f == null || a.x < 0 || a.x >= f.rank) {
                return VillageRules.BAD_REQUEST;
            }
            if (f.levels[a.x] >= LevelMost()) {
                return VillageRules.MAX_LEVEL;
            }
            if (Locked(v, f, now)) {
                return VillageRules.WAR_DAY;
            }
            string gate = rules.Pay(v, LevelPrice(v, f, a.x), 1);
            if (gate == VillageRules.OK) {
                v.Count("crafted", 1);
                rules.Keeping(v, now, () => f.levels[a.x] = f.levels[a.x] + 1);
            }
            return gate;
        }

        /// <summary>Whether this benefit can be drawn again: always the same one of an artifact, whichever was the first.</summary>
        public bool Rerolls(Village.Find f, int at) {
            return !Precious(f) && (f.redrawn == 0 || f.redrawn == at + 1);
        }

        /// <summary>x is the benefit, open or not. It keeps its level.</summary>
        internal string Reroll(Village v, PlayerAction a, long now) {
            Village.Find f = Mine(v, a.building);
            if (f == null || a.x < 0 || a.x >= f.levels.Count || !Rerolls(f, a.x)) {
                return VillageRules.BAD_REQUEST;
            }
            if (Locked(v, f, now)) {
                return VillageRules.WAR_DAY;
            }
            string gate = rules.growth.PayIn(v, Goods.CROWNS, def.rerollCrowns);
            if (gate != VillageRules.OK) {
                return gate;
            }
            f.redrawn = a.x + 1;
            rules.Keeping(v, now, () => {
                if (v.luck == 0) {
                    f.traits[a.x] = "";
                } else {
                    Draw(v, f, a.x, def.rerollOdds);
                }
            });
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ selling, more room, Museum Resources

        /// <summary>What an artifact is sold for.</summary>
        public Bag Price(Village v, Village.Find f) {
            Bag gets = new();
            long levels = 0;
            long tenths = 0; // of a point: what all its benefits give, open or not
            for (int i = 0; i < f.levels.Count; i++) {
                levels += i < f.rank ? f.levels[i] : 0;
                tenths += Precious(f) ? WorthIn(v, f, i, f.levels[i]) : 0;
            }
            if (Precious(f)) {
                foreach (RareSaleDef s in def.sellsRare) {
                    gets[s.id] = s.least + (s.point * tenths + 10 * s.level * levels) / 1000;
                }
                return gets;
            }
            foreach (SaleDef s in def.sells) {
                gets[s.id] = s.level * levels * s.stars[f.rank - 1] / 10 * (100 + rules.growth.Sum(v, "sale:" + s.id, false)) / 100; // cut off twice
            }
            return gets;
        }

        /// <summary>Only what is not on display.</summary>
        internal string Sell(Village v, PlayerAction a) {
            Village.Find f = Mine(v, a.building);
            if (f == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (f.wing != "" || Unlocking(v, f)) {
                return VillageRules.BUSY;
            }
            foreach (KeyValuePair<string, long> e in Price(v, f)) {
                rules.Grant(v, e.Key, e.Value);
            }
            v.finds.Remove(f);
            v.Count("sold", 1);
            return VillageRules.OK;
        }

        /// <summary>More room in the storage.</summary>
        internal string Extend(Village v) {
            if (Level(v) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.racks >= def.roomMost) {
                return VillageRules.LIMIT_REACHED;
            }
            string gate = rules.growth.PayIn(v, Goods.CROWNS, def.roomCrowns);
            if (gate == VillageRules.OK) {
                v.racks++;
            }
            return gate;
        }

        /// <summary>The Museum Resource Chest. target is the wonder that has sent it, or the Crowns that are paid for it; or Mysterious Fragments, which can be bought as well.</summary>
        internal string Chest(Village v, PlayerAction a, long now) {
            if (Level(v) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (a.target == FRAGMENTS) {
                string paid = rules.growth.PayIn(v, Goods.CROWNS, def.fragmentsCrowns);
                if (paid == VillageRules.OK) { // what has been bought needs no room
                    v.resources.Plus(FRAGMENTS, (long)def.fragments);
                }
                return paid;
            }
            if (def.senders.Contains(a.target)) {
                if (!rules.Complete(v, a.target)) {
                    return VillageRules.FACILITY_REQUIRED;
                }
                if (v.chestAt > now) {
                    return VillageRules.NOT_DONE;
                }
                v.chestAt = now + ChestMs(v);
            } else {
                string gate = a.target == Goods.CROWNS ? rules.growth.PayIn(v, Goods.CROWNS, def.chestCrowns) : VillageRules.BAD_REQUEST;
                if (gate != VillageRules.OK) {
                    return gate;
                }
            }
            v.cargo.Clear();
            if (v.luck != 0) {
                rules.goods.Give(v, def.chest[rules.growth.Roll(v, def.chest.Count)], v.cargo);
            }
            return VillageRules.OK;
        }

        /// <summary>Mysterious Fragments for a battle with so many stars against a town of another age.</summary>
        public long Won(int stars, int mine, int theirs) {
            int share = theirs > mine ? def.wonAbove : theirs == mine ? 100 : theirs == mine - 1 ? def.wonBelow : 0;
            return (long)def.won[Math.Min(stars, def.won.Count - 1)] * share / 100;
        }

        /// <summary>The wonder that sends such chests, empty if there is none.</summary>
        public string Sender(Village v) {
            foreach (string id in def.senders) {
                if (rules.Complete(v, id)) {
                    return id;
                }
            }
            return "";
        }

        /// <summary>How long a wonder takes to send the next one.</summary>
        public long ChestMs(Village v) {
            return def.chestHours * HOUR_MS * (100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "wonders:time", false))) / 100;
        }

        /// <summary>Whether there is something to do in the Museum.</summary>
        public bool Waits(Village v, long now) {
            return Level(v) > 0 && (v.Amount(FRAGMENTS) >= CraftPrice(v, 1, now) && Waiting(v) < Storage(v) || Sender(v) != "" && v.chestAt <= now);
        }
    }
}
