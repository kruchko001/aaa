// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/VillageRules.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>What a player may do in the town, what it costs and when it is done. A pure function of
    /// state, action and time. The server's answer counts; the C# twin only predicts it.
    ///
    /// Every action passes the same gates (stage, room, price, citizens), then price and builder are
    /// taken at once. One price function per good. All amounts are whole numbers.</summary>
    public sealed class VillageRules {
        /// <summary>What only nations give. Percent of the price of a building that comes back when it stands.</summary>
        public const string BACK = "back:building";
        /// <summary>The last minutes of every building are free: so many, if that is more than usual.</summary>
        public const string FREE = "free:building";
        /// <summary>Percent more damage from a battle that was won until one is lost.</summary>
        public const string VICTORY = "victory";
        /// <summary>Percent of what was stolen from a town that comes back to it.</summary>
        public const string STOLEN = "stolen";
        /// <summary>So many seconds less between two rallies, and so many more in which one still works after the troops have arrived.</summary>
        public const string SOONER = "rally:sooner";
        public const string STAYS = "rally:stays";
        /// <summary>The Town Center shoots like a Tower of its age, with so many percent of the damage.</summary>
        public const string CANNON = "towncenter:cannon";

        public const string OK = "OK";
        public const string BAD_REQUEST = "BAD_REQUEST";
        public const string ERA_REQUIRED = "ERA_REQUIRED";
        public const string LIMIT_REACHED = "LIMIT_REACHED";
        public const string NO_ROOM = "NO_ROOM";
        public const string NO_CITIZEN = "NO_CITIZEN";
        public const string NOT_ENOUGH = "NOT_ENOUGH";
        public const string BUSY = "BUSY";
        public const string MAX_LEVEL = "MAX_LEVEL";
        public const string STORAGE_FULL = "STORAGE_FULL";
        public const string NOTHING_THERE = "NOTHING_THERE";
        public const string CAPACITY = "CAPACITY";
        public const string FACILITY_REQUIRED = "FACILITY_REQUIRED";
        public const string NOT_DONE = "NOT_DONE";
        public const string ALREADY_DONE = "ALREADY_DONE";
        /// <summary>Whoever has not attacked another player yet is in no league.</summary>
        public const string NO_LEAGUE = "NO_LEAGUE";
        public const string TREATY_RUNS = "TREATY_RUNS";
        /// <summary>Nobody is trained in less than so many percent of the time.</summary>
        private const int LEAST_TRAINING = 5;
        public const string BLACKSMITH = "blacksmith";
        public const string LEVEL_REQUIRED = "LEVEL_REQUIRED";
        public const string LESSON_REQUIRED = "LESSON_REQUIRED";
        public const string ONE_OF_GROUP = "ONE_OF_GROUP";
        public const string ONE_AT_A_TIME = "ONE_AT_A_TIME";
        public const string TWICE = "TWICE";
        public const string LAW_REQUIRED = "LAW_REQUIRED";
        public const string WAR_DAY = "WAR_DAY";
        public const string GENERAL_AWAY = "GENERAL_AWAY";
        public const string INCOMPLETE = "INCOMPLETE";

        private const long HOUR_MS = 3_600_000L;
        private const int MAX_BATCHES = 12;
        private const string BARRACKS = "barracks";
        private const long BOUNDLESS = 1_000_000_000_000L;

        private readonly Content content;
        public readonly Growth growth;
        public readonly Council council;
        public readonly Museum museum;
        public readonly Manufactory manufactory;
        public readonly Laws laws;
        public readonly Goods goods;
        public readonly Voyages voyages;
        public readonly Daily daily;
        public readonly WarBase warBase;
        public readonly Command command;
        public readonly Land land;
        public readonly Haste haste;
        public readonly Depot depot;
        public readonly Emissary emissary;
        public readonly Achievements achievements;
        public readonly Agenda agenda;
        public readonly Advisor advisor;
        public readonly EventBuildings eventBuildings;
        public readonly Wonders wonders;

        public VillageRules(Content content) {
            this.content = content;
            this.growth = new Growth(content, this);
            this.council = new Council(content, this);
            this.museum = new Museum(content, this);
            this.manufactory = new Manufactory(content, this);
            this.laws = new Laws(content, this);
            this.goods = new Goods(content, this);
            this.voyages = new Voyages(content, this);
            this.daily = new Daily(content, this);
            this.warBase = new WarBase(content, this);
            this.command = new Command(content, this);
            this.land = new Land(content, this);
            this.haste = new Haste(content, this);
            this.depot = new Depot(content, this);
            this.emissary = new Emissary(content, this);
            this.achievements = new Achievements(content);
            this.agenda = new Agenda(content, this);
            this.advisor = new Advisor(content, this);
            this.eventBuildings = new EventBuildings(content, this);
            this.wonders = new Wonders(content, this);
        }

        // ------------------------------------------------------------------ derived values

        public int Era(Village v) {
            foreach (Village.Building b in v.buildings) {
                if (content.Building(b.type).category == "core") {
                    return b.level;
                }
            }
            return 1;
        }

        private static bool Stands(Village.Building b) {
            return b.level > 0;
        }

        private BuildingLevel LevelOf(Village.Building b) {
            return content.Building(b.type).At(b.level);
        }

        /// <summary>The highest level of a building of this type, 0 while there is none.</summary>
        public int Best(Village v, string type) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (b.type == type) {
                    best = Math.Max(best, b.level);
                }
            }
            return best;
        }

        public bool Standing(Village v, string type) {
            return Best(v, type) > 0;
        }

        /// <summary>The same for a wonder that has all its stages.</summary>
        public bool Complete(Village v, string wonder) {
            return Best(v, wonder) > 0 && Best(v, wonder) >= content.Building(wonder).levels.Count;
        }

        /// <summary>The bonus of a nation in percent, 0 if it is not the one asked for. The only place that knows who has which.</summary>
        public int Bonus(string nation, string kind) {
            NationDef n = content.Nation(nation);
            return n != null && n.bonus == kind ? n.percent : 0;
        }

        internal const string OIL = "oil";
        /// <summary>No stop of the campaign has so much food or gold.</summary>
        private const long PACK = 1_000_000;

        /// <summary>What the nation of this town gives of one kind beside its lasting bonus. Whoever adds up growth has it in the sum already.</summary>
        public int Gift(Village v, string kind) {
            NationDef n = content.Nation(v.nation);
            int total = 0;
            if (n != null) {
                foreach (Content.GiftDef g in n.gifts) {
                    total += g.kind == kind ? GiftIn(g, Era(v)) : 0;
                }
            }
            return total;
        }

        /// <summary>How much it is in that age.</summary>
        public int GiftIn(Content.GiftDef g, int era) {
            int more = g.every == 0 ? 0 : Math.Max(0, era - content.rules.nationEra) / g.every * g.more;
            return g.amount + (g.most == 0 ? more : Math.Min(more, g.most - g.amount));
        }

        /// <summary>That many percent of a value, rounded to the nearest whole number.</summary>
        public static long Portion(long value, int percent) {
            return (value * percent + 50) / 100;
        }

        /// <summary>So many tenths of a percent more.</summary>
        public static long More(long value, int tenths) {
            return (value * (1000 + tenths) + 500) / 1000;
        }

        /// <summary>Of the nation and of everything the town has grown into, in one plain sum.</summary>
        public long With(Village v, string kind, long value) {
            return Portion(value, 100 + Bonus(v.nation, kind) + growth.Sum(v, kind, false));
        }

        /// <summary>The same where less is better: time, and what raiders find.</summary>
        internal long Faster(Village v, string kind, long value) {
            return Portion(value, Math.Max(100 - Growth.MOST_OFF, 100 + Bonus(v.nation, kind) - growth.Sum(v, kind, false)));
        }

        /// <summary>What of so much raiders find: something can be learned about all resources, or about this one.</summary>
        internal long Hidden(Village v, string resource, long value) {
            return Portion(value, Math.Max(100 - Growth.MOST_OFF, 100 + Bonus(v.nation, "raided") - growth.Sum(v, "raided", false) - growth.Sum(v, "raided:" + resource, false)));
        }

        /// <summary>The words under which growth speaks of a building: its own, and those of the groups it belongs to.</summary>
        public static List<string> WordsFor(BuildingDef def) {
            List<string> words = new();
            words.Add(def.id);
            if (def.Is("wall")) {
                words.Add("walls");
            }
            if (def.Is("trap")) {
                words.Add("trap");
            }
            if (def.group > 0) {
                words.Add("wonder");
            }
            if (def.Is("defence")) {
                words.Add(def.At(1).guard == "" ? "shooting" : "guards");
            }
            return words;
        }

        /// <summary>What the town has grown into for this building: "price:tower" and "price:shooting" together.</summary>
        private int Grown(Village v, string verb, BuildingDef def) {
            return growth.Total(v, verb, WordsFor(def), false) / 10;
        }

        /// <summary>Whatever the change does to the income: what waits in the producers and in the Manufactory, and what travelers have left, stays as much as it was.</summary>
        public void Keeping(Village v, long now, Action change) {
            land.Book(v, now);
            List<Village.Building> producers = new();
            List<long> ready = new();
            foreach (Village.Building b in v.buildings) {
                long waits = Waiting(v, b, now);
                if (waits > 0) {
                    producers.Add(b);
                    ready.Add(waits);
                }
            }
            List<long> made = manufactory.Progress(v, now);
            change();
            for (int i = 0; i < producers.Count; i++) {
                Leave(v, producers[i], ready[i], now);
            }
            manufactory.Resume(v, made, now);
        }

        /// <summary>Fragments come at their own pace, whatever helps food, gold and oil along.</summary>
        private long Output(Village v, BuildingLevel lv, string kind, long value) {
            int common = content.Common(lv.produces) ? Bonus(v.nation, "gathering") + growth.Sum(v, "gathering", false) : 0;
            return Portion(value, 100 + common + growth.Sum(v, kind + lv.produces, false));
        }

        public long Rate(Village v, BuildingLevel lv) {
            return Output(v, lv, "rate:", lv.ratePerHour);
        }

        public long Holds(Village v, BuildingDef def, int level) {
            BuildingLevel lv = def.At(level);
            return Output(v, lv, "holds:", Portion(lv.holds, 100 + growth.Sum(v, "holds:" + def.id, false)));
        }

        /// <summary>How many buildings of this kind are finished.</summary>
        private static int HowMany(Village v, string type) {
            int count = 0;
            foreach (Village.Building b in v.buildings) {
                count += b.type == type && b.level > 0 ? 1 : 0;
            }
            return count;
        }

        /// <summary>How long it takes without anybody's help. The first of some buildings are quicker than the others.</summary>
        private int Seconds(Village v, BuildingDef def, int level) {
            if (level > 1 || def.first.Count == 0) {
                return def.At(level).seconds;
            }
            int others = 0;
            foreach (Village.Building b in v.buildings) {
                others += b.type == def.id && (b.level > 0 || b.job != null) ? 1 : 0;
            }
            return def.first[Math.Min(others, def.first.Count - 1)];
        }

        public long BuildMs(Village v, BuildingDef def, int level) {
            long ms = Math.Max(0, Seconds(v, def, level) - (def.Is("trap") ? growth.Sum(v, "off:time:trap", false) : 0)) * 1000L;
            int each = growth.Sum(v, "perhouse:time", false);
            int off = Grown(v, "time:", def) + (each == 0 ? 0 : each * HowMany(v, "house"));
            return Faster(v, "building", Portion(ms, 100 - Math.Min(Growth.MOST_OFF, off)));
        }

        /// <summary>At the Blacksmith. off: so many percent less for this one.</summary>
        private long StudyTime(Village v, long seconds, int off) {
            return Faster(v, "study", Portion(seconds * 1000L, 100 - Math.Min(Growth.MOST_OFF, growth.Sum(v, "blacksmith:time", false) + off)));
        }

        public long StudyMs(Village v, UnitDef u, int level) {
            return StudyTime(v, u.At(level).researchSeconds, growth.Sum(v, "study:time:" + u.id, false));
        }

        public long TrainMs(Village v, string item) {
            UnitDef u = content.Unit(item);
            long ms = (u != null ? u.TrainSecondsAt(v.UnitLevel(item)) : content.Tactic(item).trainSeconds) * 1000L;
            if (ms == 0) {
                return 0;
            }
            int off = growth.Sum(v, "training", false) + (u == null ? 0 : growth.Sum(v, "training:" + u.facility, false)) - Bonus(v.nation, "training");
            return Portion(ms, Math.Max(LEAST_TRAINING, 100 - off));
        }

        /// <summary>Crowns, supplies and goods need no store. Sapphires have a limit.</summary>
        public long Storage(Village v, string resource) {
            if (resource == Growth.SAPPHIRES) {
                return content.daily.strikes.sapphireMost;
            }
            if (content.Currency(resource) != null || resource == Museum.FRAGMENTS) { // only what waits in the Museum itself has an end
                return BOUNDLESS;
            }
            long total = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b)) {
                    total += LevelOf(b).stores.Or(resource, 0);
                }
            }
            return Stocked(v, resource, total);
        }

        /// <summary>What stores of this size keep in this town.</summary>
        public long Stocked(Village v, string resource, long size) {
            long more = content.Common(resource) && resource != OIL ? growth.Sum(v, "more:stores", false) : 0;
            return Portion(size, 100 + Bonus(v.nation, "stores") + growth.Sum(v, "stores", false) + growth.Sum(v, "stores:" + resource, false)) + more;
        }

        /// <summary>How many citizens the work on this level takes: one at least.</summary>
        public int Workers(Village v, BuildingDef def, int level) {
            int crew = def.At(level).workers > 0 ? def.At(level).workers : def.workers;
            return crew == 0 ? 0 : Math.Max(1, crew - growth.Sum(v, "citizens:" + def.id, false));
        }

        /// <summary>How many of these the town may have in its age, with whatever was learned for it. 0 means that its age has not come.</summary>
        public int Allowed(Village v, BuildingDef def) {
            int most = def.maxByEra[Era(v) - 1];
            return most == 0 ? 0 : most + growth.Sum(v, "most:" + def.id, false);
        }

        /// <summary>Whether the town has learned how to build this.</summary>
        public bool Known(Village v, BuildingDef def) {
            return def.asks == "" || growth.Sum(v, def.asks, false) > 0;
        }

        public int Citizens(Village v) {
            int total = content.rules.baseCitizens + Bonus(v.nation, "citizens");
            foreach (Village.Building b in v.buildings) {
                if (Stands(b)) {
                    total += LevelOf(b).citizens;
                }
            }
            return total;
        }

        public int BusyCitizens(Village v) {
            int busy = land.Busy(v) + voyages.Away(v) + growth.Busy(v);
            foreach (Village.Building b in v.buildings) {
                if (b.job != null) {
                    busy += Workers(v, content.Building(b.type), b.level + 1);
                }
            }
            return busy;
        }

        /// <summary>The troops of the Factory live in the Barracks with all others; planes, tactics and hired armies have room of their own.</summary>
        public static string Quarters(string facility) {
            return facility == "factory" ? BARRACKS : facility;
        }

        /// <summary>How much there is room for of what is trained here; 0 as long as nothing is trained here at all.</summary>
        public int Capacity(Village v, string facility) {
            bool army = Quarters(facility) == BARRACKS;
            bool open = false;
            int total = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b)) {
                    bool here = LevelOf(b).facility == facility;
                    open |= here;
                    total += army ? LevelOf(b).army : here ? LevelOf(b).capacity : 0;
                }
            }
            return !open || total == 0 ? 0 : Manned(v, facility, total);
        }

        /// <summary>How much room halls of this size have in this town.</summary>
        public int Manned(Village v, string facility, int size) {
            if (Quarters(facility) == BARRACKS) {
                return (int)With(v, "capacity", size + growth.Sum(v, "room:barracks", false)) + growth.Sum(v, "over:barracks", false);
            }
            return (int)With(v, facility == "waracademy" ? facility : "capacity:" + facility, size) + growth.Sum(v, "room:" + facility, false);
        }

        /// <summary>So much can wait in the queue of these halls. Where the research names no queue of its own, as many as the hall has room for.</summary>
        public int QueueRoom(Village v, string facility) {
            int total = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b) && LevelOf(b).facility == facility) {
                    total += LevelOf(b).queue > 0 ? LevelOf(b).queue : LevelOf(b).capacity;
                }
            }
            return total;
        }

        /// <summary>What waits in the queue of these halls, counted like the room it will need.</summary>
        public int Queued(Village v, string facility) {
            int waiting = 0;
            Village.Queue q = v.queues.Get(facility);
            if (q != null) {
                foreach (Village.Batch b in q.batches) {
                    waiting += SpaceOf(v, b.item) * b.count;
                }
            }
            return waiting;
        }

        /// <summary>Highest level of any standing building that runs this facility; 0 if there is none.</summary>
        public int FacilityLevel(Village v, string facility) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b) && LevelOf(b).facility == facility) {
                    best = Math.Max(best, b.level);
                }
            }
            return best;
        }

        /// <summary>The level of the building that teaches: the Blacksmith the troops of the Barracks and the coalitions, the Factory and the Airstrip their own.</summary>
        public int ResearchLevel(Village v, string house) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b) && b.type == house) {
                    best = Math.Max(best, b.level);
                }
            }
            return best;
        }

        /// <summary>The building whose level opens these troops and says how far they can be upgraded.</summary>
        public string TeacherOf(UnitDef u) {
            BuildingDef house = content.Building(u.facility);
            return house != null && house.At(house.levels.Count).teaches.ContainsKey(u.id) ? u.facility : BLACKSMITH;
        }

        /// <summary>Whether the town can have these troops: its age has them, and the building that teaches them has come so far.</summary>
        public bool Knows(Village v, UnitDef u) {
            return u.era <= Era(v) && u.At(1).researchLevel <= ResearchLevel(v, TeacherOf(u));
        }

        /// <summary>What a town has gained by building, by research and by new land. Battles bring none, nor do walls, trees and mines.</summary>
        public int Xp(Village v) {
            int total = v.keptXp + growth.Xp(v);
            int roads = 0;
            foreach (Village.Building b in v.buildings) {
                BuildingDef def = content.Building(b.type);
                if (def.Is(Land.ROAD)) {
                    roads += BuildingXp(b);
                } else {
                    total += Math.Max(0, BuildingXp(b) - (def.group == 0 ? 0 : v.bestXp.Or(Age(def.group), 0)));
                }
            }
            total += Math.Max(0, roads - v.bestXp.Or(Land.ROAD, 0));
            foreach (int best in v.bestXp.Values) {
                total += best;
            }
            foreach (KeyValuePair<string, int> e in v.unitLevels) {
                for (int n = 2; n <= e.Value; n++) {
                    total += StudyXp(e.Key, n);
                }
            }
            for (int n = 0; n < LandAdded(v); n++) {
                total += content.rules.landXp[n];
            }
            return total;
        }

        private static string Age(int group) {
            return "g" + group;
        }

        /// <summary>A wonder goes, or another one takes its place: nobody loses a player level by it, and nobody wins one by building the next. The best one of its age counts, once.</summary>
        internal void KeepXp(Village v, Village.Building wonder) {
            string age = Age(content.Building(wonder.type).group);
            v.bestXp[age] = Math.Max(BuildingXp(wonder), v.bestXp.Or(age, 0));
        }

        /// <summary>The same for the roads, all of them together: whoever takes one away and lays it anew has won nothing.</summary>
        private void KeepRoads(Village v) {
            int all = 0;
            foreach (Village.Building b in v.buildings) {
                all += content.Building(b.type).Is(Land.ROAD) ? BuildingXp(b) : 0;
            }
            v.bestXp[Land.ROAD] = Math.Max(all, v.bestXp.Or(Land.ROAD, 0));
        }

        /// <summary>What all levels of this one have brought together.</summary>
        private int BuildingXp(Village.Building b) {
            int total = 0;
            BuildingDef def = content.Building(b.type);
            for (int n = 1; n <= b.level; n++) {
                total += def.At(n).xp;
            }
            return total;
        }

        /// <summary>For troops and for a coalition.</summary>
        public int StudyXp(string what, int level) {
            UnitDef u = content.Unit(what);
            CoalitionDef c = content.Coalition(what);
            if (c != null) {
                return level > c.levels.Count ? 0 : c.levels[level - 1].xp;
            }
            return u == null || level > u.levels.Count ? 0 : u.At(level).xp;
        }

        /// <summary>All the XP it takes to reach that player level. Every step takes more than the one before.</summary>
        public int XpFor(int level) {
            int steps = level - 1;
            return steps * content.rules.levelXp + steps * (steps - 1) / 2 * content.rules.levelXpMore;
        }

        public int PlayerLevel(Village v) {
            int all = Xp(v);
            int level = 1;
            while (XpFor(level + 1) <= all) {
                level++;
            }
            return level;
        }

        /// <summary>Room for troops sent by allies, without what the alliance adds.</summary>
        public int GuestRoom(Village v) {
            int total = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b)) {
                    total += LevelOf(b).guests;
                }
            }
            return total == 0 ? 0 : total + growth.Sum(v, "guests", false);
        }

        public int GuestsHere(Village v) {
            int used = 0;
            foreach (Village.Guest g in v.guests) {
                used += content.Unit(g.unit).SpaceAt(g.level) * g.count;
            }
            return used;
        }

        /// <summary>How much of this the Command Post can keep.</summary>
        public long WarLootRoom(Village v, string what) {
            long total = 0;
            foreach (Village.Building b in v.buildings) {
                if (Stands(b)) {
                    total += what == OIL ? LevelOf(b).warOil : what == Goods.RUBIES ? LevelOf(b).warRubies : LevelOf(b).warLoot;
                }
            }
            int perk = what == Goods.RUBIES ? content.alliances.Perk(v.allianceLevel, "rubies") : 0; // who may win more has room for more
            return Portion(total, 100 + growth.Sum(v, "warRoom", false) + growth.Sum(v, "warRoom:" + what, false) + perk);
        }

        // ------------------------------------------------------------------ land

        public int PlotsAcross() {
            return (content.rules.gridSize - 2 * content.rules.margin) / content.rules.plotSize;
        }

        /// <summary>The plot this tile belongs to, -1 outside the ground.</summary>
        public int PlotAt(int x, int y) {
            int px = Whole.FloorDiv(x - content.rules.margin, content.rules.plotSize);
            int py = Whole.FloorDiv(y - content.rules.margin, content.rules.plotSize);
            int across = PlotsAcross();
            return px < 0 || py < 0 || px >= across || py >= across ? -1 : py * across + px;
        }

        /// <summary>Plots a player has added to those every town starts with.</summary>
        public int LandAdded(Village v) {
            return v.land.Count - content.rules.startLand.Count;
        }

        /// <summary>What the next plot costs, null when there is none left in this era.</summary>
        public Bag LandPrice(Village v) {
            int next = LandAdded(v) + v.clearings.Count; // what is being cleared counts already
            return next >= content.rules.landByEra[Era(v) - 1] ? null : Cheaper(content.rules.landCost[next], growth.Sum(v, "cost:land", false));
        }

        public long LandMs(Village v) {
            long ms = content.rules.landSeconds[LandAdded(v) + v.clearings.Count] * 1000L;
            return Faster(v, "building", Portion(ms, 100 - Math.Min(Growth.MOST_OFF, growth.Sum(v, "time:land", false))));
        }

        /// <summary>Free land that touches what is owned already.</summary>
        public bool CanClear(Village v, int plot) {
            int across = PlotsAcross();
            if (plot < 0 || plot >= across * across || v.land.Contains(plot) || content.rules.closedLand.Contains(plot)) {
                return false;
            }
            int px = plot % across;
            return px > 0 && v.land.Contains(plot - 1) || px < across - 1 && v.land.Contains(plot + 1)
                    || v.land.Contains(plot - across) || v.land.Contains(plot + across);
        }

        private string Clear(Village v, PlayerAction a, long now) {
            if (!CanClear(v, a.x)) {
                return BAD_REQUEST;
            }
            if (ClearingAt(v, a.x) != null) {
                return BUSY;
            }
            Bag price = LandPrice(v);
            if (price == null) {
                return LandAdded(v) + v.clearings.Count >= content.rules.landCost.Count ? LIMIT_REACHED : ERA_REQUIRED;
            }
            if (BusyCitizens(v) + land.Clearers(v) > Citizens(v)) {
                return NO_CITIZEN;
            }
            string gate = Pay(v, price, 1);
            if (gate != OK) {
                return gate;
            }
            Village.Clearing c = new Village.Clearing();
            c.plot = a.x;
            c.startedAt = now;
            c.endsAt = now + LandMs(v);
            c.paid.PutAll(price);
            v.clearings.Add(c);
            return OK;
        }

        /// <summary>The piece of land on that plot, if it is being cleared.</summary>
        public Village.Clearing ClearingAt(Village v, int plot) {
            foreach (Village.Clearing c in v.clearings) {
                if (c.plot == plot) {
                    return c;
                }
            }
            return null;
        }

        private string CancelLand(Village v, PlayerAction a, long now) {
            Village.Clearing c = ClearingAt(v, a.x);
            if (c == null) {
                return NOTHING_THERE;
            }
            Regret(v, c.paid, c.startedAt, now);
            v.clearings.Remove(c);
            return OK;
        }

        /// <summary>Brings home what was won in a world war, as far as there is room.</summary>
        private string Fetch(Village v) {
            long before = 0;
            long taken = 0;
            foreach (string r in new List<string>(v.warLoot.Keys)) {
                long there = v.warLoot.Or(r, 0);
                before += there;
                long got = Grant(v, r, there);
                taken += got;
                v.Count("got:" + r, content.Common(r) ? got : 0);
                if (there == got) {
                    v.warLoot.Remove(r);
                } else {
                    v.warLoot[r] = there - got;
                }
            }
            return before == 0 ? NOTHING_THERE : taken == 0 ? STORAGE_FULL : OK;
        }

        /// <summary>Room taken by what is ready and what is still in the queue.</summary>
        public int UsedCapacity(Village v, string facility) {
            int used = 0;
            foreach (KeyValuePair<string, int> e in v.stock) {
                if (Quarters(FacilityOf(e.Key)) == Quarters(facility)) {
                    used += SpaceOf(v, e.Key) * e.Value;
                }
            }
            foreach (string hall in v.queues.Keys) {
                used += Quarters(hall) == Quarters(facility) ? Queued(v, hall) : 0;
            }
            foreach (Village.Thing t in v.things) { // armies that somebody has gone to hire
                ThingDef d = t.errand == null ? null : content.Thing(t.kind);
                used += d != null && d.armies > 0 && Quarters(FacilityOf(d.army)) == Quarters(facility) ? land.ArmyRoom(d) : 0;
            }
            return used;
        }

        internal string FacilityOf(string item) {
            UnitDef u = content.Unit(item);
            return u != null ? u.facility : content.Tactic(item).facility;
        }

        /// <summary>Room that one of these takes in this town's army.</summary>
        public int SpaceOf(Village v, string item) {
            UnitDef u = content.Unit(item);
            return u != null ? Math.Max(1, u.SpaceAt(v.UnitLevel(item)) - growth.Sum(v, "space:" + item, false)) : content.Tactic(item).space;
        }

        /// <summary>What waits in a producer, worked out from its start time.</summary>
        public long Waiting(Village v, Village.Building b, long now) {
            if (!Stands(b) || b.job != null || LevelOf(b).produces == "") {
                return 0;
            }
            BuildingLevel lv = LevelOf(b);
            return Math.Min(Holds(v, content.Building(b.type), b.level), Math.Max(0, now - b.since) * Rate(v, lv) / HOUR_MS);
        }

        /// <summary>Sets a producer's start time so that this much waits in it now.</summary>
        internal void Leave(Village v, Village.Building b, long amount, long now) {
            long rate = Rate(v, LevelOf(b));
            b.since = amount == 0 ? now : now - (amount * HOUR_MS + rate - 1) / rate;
        }

        // ------------------------------------------------------------------ prices: one function per good

        /// <summary>The same price for less, if something the town has makes this kind of thing cheaper.</summary>
        internal Bag Cheaper(Bag price, int percent) {
            if (percent == 0) {
                return price;
            }
            Bag less = new();
            foreach (KeyValuePair<string, long> e in price) {
                less[e.Key] = Portion(e.Value, 100 - Math.Min(Growth.MOST_OFF, percent));
            }
            return less;
        }

        /// <summary>So much less food or gold, or oil, before anything in percent: "off:army" and "off:army:oil".</summary>
        internal Bag Less(Village v, Bag price, string what) {
            Bag left = new();
            foreach (KeyValuePair<string, long> e in price) {
                int off = content.Common(e.Key) ? growth.Sum(v, "off:" + what + (e.Key == OIL ? ":oil" : ""), false) : 0;
                left[e.Key] = Math.Max(0, e.Value - off);
            }
            return left;
        }

        public Bag BuildPrice(Village v, BuildingDef def, int level) {
            return CheaperBuilding(v, def, def.At(level).cost);
        }

        /// <summary>What this town pays for a building with such a price: what is taken off as a whole goes first, then the percentages.</summary>
        internal Bag CheaperBuilding(Village v, BuildingDef def, Bag whole) {
            Bag listed = def.Is("wall") || def.Is(Land.YARD) || def.group > 0 ? whole : Less(v, whole, def.category);
            int off = growth.Sum(v, "cost:building", false);
            off += Grown(v, "price:", def);
            Bag less = new();
            foreach (KeyValuePair<string, long> e in listed) {
                less[e.Key] = Portion(e.Value, 100 - Math.Min(Growth.MOST_OFF, off + growth.Sum(v, "building:" + e.Key, false)));
            }
            return less;
        }

        /// <summary>What the next level of a unit costs at the Blacksmith.</summary>
        public Bag StudyPrice(Village v, UnitDef u, int level) {
            return Cheaper(Less(v, u.At(level).researchCost, u.facility), growth.Sum(v, "blacksmith:cost", false) + growth.Sum(v, "study:" + u.facility, false) + growth.Sum(v, "study:" + u.id, false));
        }

        /// <summary>The Blacksmith also makes coalitions stronger.</summary>
        public Bag CoalitionStudyPrice(Village v, CoalitionDef c, int level) {
            return Cheaper(Less(v, c.levels[level - 1].cost, Goods.EMBASSY), growth.Sum(v, "blacksmith:cost", false));
        }

        public long CoalitionStudyMs(Village v, CoalitionDef c, int level) {
            return StudyTime(v, c.levels[level - 1].seconds, 0);
        }

        /// <summary>Nothing for the first choice, null while a chosen nation cannot be changed yet.</summary>
        public Bag NationPrice(Village v) {
            if (v.nation == "") {
                return new();
            }
            if (Era(v) < content.rules.nationChangeEra) {
                return null;
            }
            List<Bag> prices = content.rules.nationChangeCost;
            return Cheaper(prices[(int)Math.Min(v.stats.Or("nationChanges", 0), prices.Count - 1)], growth.Sum(v, "cost:nation", false));
        }

        /// <summary>Null when the item is unknown or not yet available.</summary>
        public Bag TrainPrice(Village v, string item) {
            UnitDef u = content.Unit(item);
            if (u != null) {
                return Cheaper(u.At(v.UnitLevel(item)).cost, growth.Sum(v, "cost:training", false) + growth.Sum(v, "cost:training:" + u.facility, false));
            }
            TacticDef i = content.Tactic(item);
            int level = i == null || i.costs.Count == 0 || FacilityLevel(v, i.facility) == 0 ? 0 : command.TacticLevel(v, i);
            return level == 0 ? null : Cheaper(i.costs[Math.Min(level, i.costs.Count) - 1], i.facility == "waracademy" ? growth.Sum(v, "cost:tactics", false) : 0);
        }

        // ------------------------------------------------------------------ the campaign

        /// <summary>Whether a stop can be attacked: one of those before it is won, or it has been won itself.</summary>
        public bool MissionOpen(Village v, Content.MissionDef m) {
            if (m.requires.Count == 0 || v.missionStars.Or(m.id, 0) > 0) {
                return true;
            }
            foreach (string before in m.requires) {
                if (v.missionStars.Or(before, 0) > 0) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>What is still there to be taken.</summary>
        public Bag MissionLeft(Village v, Content.MissionDef m) {
            long taken = v.missionLoot.Or(m.id, 0);
            Bag left = new();
            left["food"] = Math.Max(0, m.loot.Or("food", 0) - taken / PACK);
            left["gold"] = Math.Max(0, m.loot.Or("gold", 0) - taken % PACK);
            return left;
        }

        /// <summary>Books a won or lost attack on a stop. Returns what the whole map brings, if this was the last stop that was missing.</summary>
        public Bag MissionDone(Village v, Content.MissionDef m, int stars, Bag loot) {
            long taken = loot.Or("food", 0) * PACK + loot.Or("gold", 0);
            if (taken > 0) {
                v.missionLoot.Plus(m.id, taken);
            }
            int before = v.missionStars.Or(m.id, 0);
            if (stars > before || !v.missionStars.ContainsKey(m.id)) { // also without a star: a quest asks who has been there
                v.missionStars[m.id] = stars;
            }
            if (before > 0 || stars == 0) {
                return new();
            }
            foreach (Content.MissionDef other in content.missions) {
                if (other.campaign == m.campaign && v.missionStars.Or(other.id, 0) == 0) {
                    return new();
                }
            }
            return m.mapReward;
        }

        // ------------------------------------------------------------------ time

        /// <summary>Brings everything that has finished by now into effect, in the order in which it finished.</summary>
        public void Settle(Village v, long now) {
            land.Wake(v, now);
            while (true) { // whatever can change the income comes first, one moment after the other
                long next = long.MaxValue;
                foreach (Village.Building b in v.buildings) {
                    next = b.job == null ? next : Math.Min(next, b.job.endsAt);
                }
                foreach (Village.Lesson l in v.lessons.Values) {
                    next = Math.Min(next, l.endsAt);
                }
                foreach (Village.Boost b in v.boosts) {
                    next = b.uses > 0 ? next : Math.Min(next, b.until);
                }
                foreach (Village.Clearing c in v.clearings) {
                    next = Math.Min(next, c.endsAt);
                }
                next = Math.Min(next, Math.Min(daily.Ends(v), Math.Min(land.Next(v), Math.Min(emissary.Next(v), eventBuildings.Next(v)))));
                if (next > now) {
                    break;
                }
                Finish(v, next);
            }
            foreach (Village.Queue q in v.queues.Values) {
                while (q.batches.Count > 0) {
                    Village.Batch b = q.batches[0];
                    long done = Math.Min(b.count, Math.Max(0, now - q.since) / b.eachMs);
                    if (done == 0) {
                        break;
                    }
                    v.stock.Plus(b.item, (int)done);
                    Trained(v, b.item, done);
                    q.since += done * b.eachMs;
                    b.count -= (int)done;
                    if (b.count > 0) {
                        break;
                    }
                    q.batches.RemoveAt(0);
                }
            }
            growth.Rest(v, now);
            manufactory.Settle(v, now);
            voyages.Settle(v, now);
            daily.Settle(v, now);
            if (v.warDay > 0 && v.warDay <= now) { // a coalition lasts for one war
                v.warDay = 0;
                v.formed.Clear();
            }
        }

        /// <summary>Of all land that is ready by now what was ready first, null for none.</summary>
        private static Village.Clearing FirstCleared(Village v, long now) {
            Village.Clearing first = null;
            foreach (Village.Clearing c in v.clearings) {
                first = c.endsAt <= now && (first == null || c.endsAt < first.endsAt) ? c : first;
            }
            return first;
        }

        private void Trained(Village v, string item, long n) {
            UnitDef u = content.Unit(item);
            if (u != null) {
                v.Count("trained", n);
                v.Count("planes", u.facility == "airstrip" ? n : 0);
            } else {
                v.Count("mercenaries", content.Tactic(item).facility == Land.CAMP ? n * content.Tactic(item).amounts[0] : 0);
            }
        }

        /// <summary>Everything that ends at this very moment, or should have ended before.</summary>
        private void Finish(Village v, long at) {
            foreach (Village.Building b in v.buildings) {
                if (b.job != null && b.job.endsAt <= at) {
                    FinishJob(v, b);
                }
            }
            growth.Finish(v, at);
            for (int i = v.boosts.Count - 1; i >= 0; i--) {
                Village.Boost over = v.boosts[i];
                if (over.uses == 0 && over.until <= at) {
                    Keeping(v, at, () => v.boosts.Remove(over));
                }
            }
            land.Finish(v, at);
            emissary.Settle(v, at);
            eventBuildings.Finish(v, at);
            daily.Settle(v, at);
            // at its own moment as well: what comes to light is drawn and numbered in turn with the animals that come, so it must not matter how often somebody looks
            Village.Clearing ready = FirstCleared(v, at);
            while (ready != null) {
                v.clearings.Remove(ready);
                v.land.Add(ready.plot);
                v.Count("land", 1);
                land.Uncover(v, ready.plot, ready.endsAt);
                land.Wake(v, at);
                ready = FirstCleared(v, at);
            }
        }

        /// <summary>The chest of the Drone Factory is ready as soon as that stands, and no work on it makes anybody wait longer.</summary>
        private bool Weekly(Village.Building b) {
            return content.Building(b.type).daily.ContainsKey(Wonders.DIRECTIVE);
        }

        private void FinishJob(Village v, Village.Building b) {
            long at = b.job.endsAt;
            int before = Era(v);
            if (b.type == Voyages.DOCK) {
                voyages.Settle(v, at); // what ran out before the new level came is drawn for the old one, whether or not somebody looked
            }
            if (content.Building(b.type).group > 0 || b.type == Laws.PARLIAMENT || b.type == Growth.MANUFACTORY) { // these change what the whole town earns, or how much waits
                Keeping(v, at, () => b.level++);
            } else {
                b.level++;
            }
            GiveBack(v, b.job.paid);
            b.since = !Weekly(b) ? at : b.level == 1 ? 0 : b.since;
            b.job = null;
            b.sprung = false;
            if (b.level == 1) {
                b.level = b.type == Land.ROAD ? v.paved : 1; // a new piece is as good as all the others
                if (b.type == Haste.ARCHIVE) {
                    foreach (KeyValuePair<string, int> e in content.depot.archiveGift) {
                        v.bag.Plus(e.Key, e.Value);
                    }
                }
                v.Count("built:" + b.type, 1);
                if (content.Building(b.type).group > 0) {
                    v.Count("wonders", 1);
                }
            }
            Content.RaidDef raid = content.rules.raid;
            if (before < raid.era && Era(v) >= raid.era) { // from now on somebody could attack: not at once
                v.truceMs += raid.newcomerHours * HOUR_MS;
            }
            string key = "level:" + b.type;
            v.stats[key] = Math.Max(b.level, v.stats.Or(key, 0));
            emissary.Greet(v, before, at);
        }

        /// <summary>Some nations get back a part of what a building has cost when it stands.</summary>
        private void GiveBack(Village v, Bag paid) {
            int back = Bonus(v.nation, BACK);
            foreach (Content.NamedDef r in content.resources) {
                long part = paid.Or(r.id, 0) * back / 100;
                if (part > 0) {
                    v.resources[r.id] = v.Amount(r.id) + part;
                }
            }
        }

        // ------------------------------------------------------------------ actions

        /// <summary>Settles, then applies the action. Anything but OK leaves the settled state untouched.</summary>
        public string Apply(Village v, PlayerAction a, long now) {
            Settle(v, now);
            v.lacking = null;
            string code = Act(v, a, now);
            Bag lacks = v.lacking;
            if (a.crowns && code == NOT_ENOUGH && haste.TopUp(v, lacks)) {
                code = Act(v, a, now);
                if (code != OK) {
                    haste.GiveBack(v, lacks);
                }
            }
            v.lacking = null;
            if (code == OK) {
                daily.Settle(v, now);
                land.Wake(v, now); // it may have made room for something new
            }
            return code;
        }

        /// <summary>What an action lacked that has just been refused for it: it is tried once more, and changes nothing.</summary>
        public Bag Lacks(Village v, PlayerAction a, long now) {
            string code = Act(v, a, now);
            Bag lacks = v.lacking;
            v.lacking = null;
            return code == NOT_ENOUGH ? lacks : null;
        }

        private string Act(Village v, PlayerAction a, long now) {
            if (a.type == null || a.target == null) {
                return BAD_REQUEST;
            }
            switch (a.type) {
                case "place":
                    return Place(v, a, now);
                case "move":
                    return Move(v, a, now);
                case "upgrade":
                    return Upgrade(v, a, now);
                case "cancel":
                    return Cancel(v, a, now);
                case "rearm":
                    return Rearm(v, a);
                case "collect":
                    return Collect(v, v.At(a.building), now);
                case "train":
                    return Train(v, a, now);
                case "untrain":
                    return Untrain(v, a, now);
                case "study":
                    return Study(v, a, now);
                case "cancelStudy":
                    return CancelStudy(v, now);
                case "claimStudy":
                    return ClaimStudy(v, now);
                case "claim":
                    return agenda.Claim(v, a);
                case "claimSides":
                    return agenda.ClaimSides(v, a);
                case "nation":
                    return Nation(v, a, now);
                case "replace":
                    return wonders.Replace(v, a, now);
                case "gift":
                    return Gift(v, a, now);
                case "land":
                    return Clear(v, a, now);
                case "cancelLand":
                    return CancelLand(v, a, now);
                case "fetch":
                    return Fetch(v);
                case "learn":
                    return growth.Learn(v, a, now);
                case "cancelLesson":
                    return growth.CancelLesson(v, a, now);
                case "lead":
                    return growth.Lead(v, a);
                case "craft":
                    return museum.Craft(v, a);
                case "display":
                    return museum.Display(v, a, now);
                case "pick":
                    return museum.Pick(v, a, now);
                case "arrange":
                    return museum.Arrange(v, a, now);
                case "unlock":
                    return museum.Unlock(v, a, now);
                case "levelUp":
                    return museum.LevelUp(v, a, now);
                case "reroll":
                    return museum.Reroll(v, a, now);
                case "sell":
                    return museum.Sell(v, a);
                case "extend":
                    return museum.Extend(v);
                case "museumChest":
                    return museum.Chest(v, a, now);
                case "invite":
                    return council.Invite(v, a, now);
                case "fuse":
                    return council.Fuse(v, a, now);
                case "fuseGift":
                    return council.FuseGift(v, a, now);
                case "exchange":
                    return council.Exchange(v, a, now);
                case "welcome":
                    return council.Welcome(v);
                case "milestone":
                    return council.Milestone(v, now);
                case "seat":
                    return council.Seat(v, a, now);
                case "dismiss":
                    return council.Dismiss(v, a);
                case "produce":
                    return manufactory.Produce(v, a, now);
                case "materials":
                    return manufactory.Claim(v, a, now);
                case "buyMaterial":
                    return manufactory.Buy(v, a);
                case "assemble":
                    return manufactory.Assemble(v, a, now);
                case "cancelAssembly":
                    return manufactory.Cancel(v, a);
                case "track":
                    return manufactory.Track(v, a);
                case "forge":
                    return manufactory.Forge(v, a);
                case "salvage":
                    return manufactory.Melt(v, a);
                case "wear":
                    return manufactory.Wear(v, a);
                case "raze":
                    return Raze(v, a, now);
                case "sail":
                    return voyages.Sail(v, a, now);
                case "unload":
                    return voyages.Unload(v, a, now);
                case "nextOffer":
                    return voyages.NextOffer(v, a, now);
                case "achieve":
                    return achievements.Claim(v, a);
                case "goalChest":
                    return daily.Chest(v);
                case "moreStrikes":
                    return daily.MoreStrikes(v, now);
                case "strikeChest":
                    return daily.StrikeChest(v);
                case "victoryChest":
                    return daily.VictoryChest(v, now);
                case "guests":
                    return Guests(v, a);
                case "boat":
                    return daily.Boat(v, a, now);
                case "use":
                    return goods.Use(v, a, now);
                case "trade":
                    return goods.Trade(v, a, now);
                case "form":
                    return goods.Form(v, a, now);
                case "plan":
                    return warBase.Plan(v, a);
                case "copyPlan":
                    return warBase.CopyPlan(v, a);
                case "clearPlan":
                    return warBase.ClearPlan(v, a);
                case "usePlan":
                    return warBase.UsePlan(v, a, now);
                case "detach":
                    return command.Detach(v, a);
                case "appoint":
                    return command.Appoint(v, a);
                case "loadout":
                    return command.Loadout(v, a);
                case "direct":
                    return command.Direct(v, a);
                case "work":
                    return land.Work(v, a, now);
                case "toll":
                    return land.Collect(v, now);
                case "bless":
                    return depot.Bless(v, a, now);
                case "buyGoods":
                    return depot.Buy(v, a);
                case "ship":
                    return depot.Ship(v, a);
                case "deposit":
                    return depot.Deposit(v, a, now);
                case "withdraw":
                    return depot.Withdraw(v, now);
                case "finish":
                    return haste.Finish(v, a, now);
                case "speed":
                    return haste.Speed(v, a, now);
                case "desk":
                    return haste.Desk(v, a);
                case "treaty":
                    return haste.Treaty(v, a, now);
                case "retrain":
                    return haste.Retrain(v, now);
                default:
                    return BAD_REQUEST;
            }
        }

        private string Place(Village v, PlayerAction a, long now) {
            BuildingDef def = content.Building(a.target);
            if (def == null || def.category == "core") {
                return BAD_REQUEST;
            }
            if (def.category == EventBuildings.EVENT) {
                return eventBuildings.Place(v, def, a, now);
            }
            int era = Era(v);
            int limit = Allowed(v, def);
            if (limit == 0 || def.At(1).era > era) {
                return ERA_REQUIRED;
            }
            int owned = 0;
            foreach (Village.Building other in v.buildings) {
                if (other.type == def.id) {
                    owned++;
                }
            }
            if (owned >= limit) {
                return LIMIT_REACHED;
            }
            if (def.group > 0 && growth.Wonder(v, def.group) != null) {
                return ONE_OF_GROUP;
            }
            if (def.needs != "" && growth.HouseEra(v, def.needs) == 0) {
                return FACILITY_REQUIRED;
            }
            if (!Known(v, def)) {
                return LESSON_REQUIRED;
            }
            if (!Free(v, def, a.turn, a.x, a.y, -1)) {
                return NO_ROOM;
            }
            Bag price = land.PlacePrice(v, def);
            string gate = PayForJob(v, def, 1, price);
            if (gate != OK) {
                return gate;
            }
            land.Book(v, now);
            StartJob(v, Erect(v, def, a, now), def, 1, price, now);
            land.MakeRoom(v);
            emissary.Notice(v, now);
            return OK;
        }

        /// <summary>Something new where the action says, without a level.</summary>
        internal Village.Building Erect(Village v, BuildingDef def, PlayerAction a, long now) {
            Village.Building b = new Village.Building();
            b.id = v.nextId++;
            b.type = def.id;
            b.x = a.x;
            b.y = a.y;
            b.turn = a.turn;
            b.since = now;
            v.buildings.Add(b);
            return b;
        }

        private string PayForJob(Village v, BuildingDef def, int level, Bag price) {
            if (Seconds(v, def, level) > 0 && BusyCitizens(v) + Workers(v, def, level) > Citizens(v)) {
                return NO_CITIZEN;
            }
            return Pay(v, price, 1);
        }

        private void StartJob(Village v, Village.Building b, BuildingDef def, int level, Bag price, long now) {
            long ms = BuildMs(v, def, level);
            b.job = new Village.Job();
            b.job.startedAt = now;
            b.job.endsAt = now + ms;
            b.job.paid.PutAll(price);
            if (b.job.endsAt <= now) {
                FinishJob(v, b);
            }
        }

        /// <summary>Whether the town owns all the ground under a building of this size.</summary>
        public bool Ground(Village v, int size, int x, int y) {
            int margin = content.rules.margin;
            int edge = content.rules.gridSize - margin;
            if (x < margin || y < margin || x > edge - size || y > edge - size) {
                return false;
            }
            int plot = content.rules.plotSize; // buildings are never larger than a plot, so the corners tell everything
            return size <= plot && v.land.Contains(PlotAt(x, y)) && v.land.Contains(PlotAt(x + size - 1, y))
                    && v.land.Contains(PlotAt(x, y + size - 1)) && v.land.Contains(PlotAt(x + size - 1, y + size - 1));
        }

        /// <summary>Whether two buildings would stand on the same tile. Where one of them has a court, the other can stand in it.</summary>
        internal static bool Meet(BuildingDef a, int turnA, int ax, int ay, BuildingDef b, int turnB, int bx, int by) {
            for (int y = Math.Max(ay, by); y < Math.Min(ay + a.size, by + b.size); y++) {
                for (int x = Math.Max(ax, bx); x < Math.Min(ax + a.size, bx + b.size); x++) {
                    if (a.Covers(turnA, x - ax, y - ay) && b.Covers(turnB, x - bx, y - by)) {
                        return true;
                    }
                }
            }
            return false;
        }

        public static bool Turnable(BuildingDef def, int turn) {
            return turn == 0 || def.turns && turn > 0 && turn < 4;
        }

        /// <summary>Whether this can stand there. What only lies on the land makes room by itself.</summary>
        public bool Free(Village v, BuildingDef def, int turn, int x, int y, int except) {
            if (!Turnable(def, turn) || !Ground(v, def.size, x, y)) {
                return false;
            }
            foreach (Village.Building b in v.buildings) {
                if (b.id != except && Meet(def, turn, x, y, content.Building(b.type), b.turn, b.x, b.y)) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>To another place, or only turned where it is.</summary>
        private string Move(Village v, PlayerAction a, long now) {
            Village.Building b = v.At(a.building);
            if (b == null) {
                return BAD_REQUEST;
            }
            if (!Free(v, content.Building(b.type), a.turn, a.x, a.y, b.id)) {
                return NO_ROOM;
            }
            land.Book(v, now);
            b.x = a.x;
            b.y = a.y;
            b.turn = a.turn;
            land.MakeRoom(v);
            return OK;
        }

        /// <summary>A wonder can be taken down, to make place for another one of its age; and roads, trees, mines and what an event gave.</summary>
        private string Raze(Village v, PlayerAction a, long now) {
            Village.Building b = v.At(a.building);
            BuildingDef def = b == null ? null : content.Building(b.type);
            if (def == null || def.group == 0 && !def.Is(Land.YARD)) {
                return BAD_REQUEST;
            }
            if (b.job != null || b.errand != null) {
                return BUSY;
            }
            land.Book(v, now);
            if (def.group > 0) {
                KeepXp(v, b);
            } else if (def.Is(Land.ROAD)) {
                KeepRoads(v);
            }
            Keeping(v, now, () => {
                v.buildings.Remove(b);
                museum.Tidy(v);
            });
            warBase.Forget(v, b.id);
            return OK;
        }

        private string Upgrade(Village v, PlayerAction a, long now) {
            Village.Building b = v.At(a.building);
            if (b == null) {
                return BAD_REQUEST;
            }
            BuildingDef def = content.Building(b.type);
            if (def.Is(Land.ROAD)) {
                return land.Pave(v, now);
            }
            if (b.job != null || def.id == Voyages.DOCK && voyages.Busy(v) || def.id == Growth.LIBRARY && laws.Lesson(v, Growth.LIBRARY) != null) {
                return BUSY;
            }
            if (def.id == Growth.CASTLE && voyages.Anybody(v)) {
                return GENERAL_AWAY;
            }
            if (b.level >= def.levels.Count) {
                return MAX_LEVEL;
            }
            if (def.At(b.level + 1).era > Era(v)) {
                return ERA_REQUIRED;
            }
            if (def.At(b.level + 1).playerLevel > PlayerLevel(v)) {
                return LEVEL_REQUIRED;
            }
            if (def.Is("wall") && a.count > 1) {
                return UpgradeAlike(v, b, def, a.count, now);
            }
            long ready = Waiting(v, b, now);
            Bag price = BuildPrice(v, def, b.level + 1);
            string gate = PayForJob(v, def, b.level + 1, price);
            if (gate != OK) {
                return gate;
            }
            if (ready > 0) { // bring in what is ready, as far as there is room; the works are closed from now on
                Gather(v, LevelOf(b).produces, ready);
            }
            StartJob(v, b, def, b.level + 1, price, now);
            return OK;
        }

        /// <summary>Many walls of one level at once, this one first: all that were asked for, or none.</summary>
        private string UpgradeAlike(Village v, Village.Building first, BuildingDef def, int count, long now) {
            List<Village.Building> alike = new();
            alike.Add(first);
            foreach (Village.Building b in v.buildings) {
                if (alike.Count < count && b != first && b.type == first.type && b.level == first.level && b.job == null) {
                    alike.Add(b);
                }
            }
            int next = first.level + 1;
            Bag price = BuildPrice(v, def, next);
            string gate = def.At(next).seconds > 0 ? BAD_REQUEST : Pay(v, price, alike.Count);
            if (gate != OK) {
                return gate;
            }
            foreach (Village.Building b in alike) {
                StartJob(v, b, def, next, price, now);
            }
            return OK;
        }

        private string Cancel(Village v, PlayerAction a, long now) {
            Village.Building b = v.At(a.building);
            if (b == null) {
                return BAD_REQUEST;
            }
            if (b.type == Land.ROAD) {
                return land.CancelPaving(v, now);
            }
            if (b.job == null) {
                return NOTHING_THERE;
            }
            Regret(v, b.job.paid, b.job.startedAt, now);
            if (b.level == 0 && !content.Building(b.type).ruin) {
                land.Book(v, now);
                v.buildings.Remove(b);
                warBase.Forget(v, b.id);
            } else {
                b.job = null;
                b.since = Weekly(b) ? b.since : now;
            }
            return OK;
        }

        /// <summary>From a wonder. Whether there is peace is what count says; the server says it anew.</summary>
        private string Gift(Village v, PlayerAction a, long now) {
            Village.Building b = v.At(a.building);
            if (b == null || !wonders.Gives(content.Building(b.type))) {
                return BAD_REQUEST;
            }
            return wonders.Fetch(v, b, a.count > 1, now);
        }

        private string Collect(Village v, Village.Building b, long now) {
            if (b == null) {
                return BAD_REQUEST;
            }
            if (content.EventBuilding(b.type) != null) {
                return eventBuildings.Fetch(v, b, now);
            }
            if (b.type == Growth.MANUFACTORY) {
                return manufactory.BringAll(v, -1, now);
            }
            long ready = Waiting(v, b, now);
            if (ready <= 0) {
                return NOTHING_THERE;
            }
            long taken = Gather(v, LevelOf(b).produces, ready);
            if (taken == 0) {
                return STORAGE_FULL;
            }
            Leave(v, b, ready - taken, now);
            return OK;
        }

        internal long Gather(Village v, string resource, long amount) {
            long taken = Grant(v, resource, amount);
            if (taken > 0) {
                v.Count("collected", taken);
                v.Count("got:" + resource, taken);
            }
            return taken;
        }

        /// <summary>Sets a trap again, or with no building named all of them, for one price.</summary>
        private string Rearm(Village v, PlayerAction a) {
            bool any = false;
            foreach (Village.Building b in v.buildings) {
                any = any || b.sprung && (a.building == 0 || a.building == b.id);
            }
            if (!any) {
                return NOTHING_THERE;
            }
            string gate = Pay(v, RearmPrice(v, a.building), 1);
            if (gate == OK) {
                foreach (Village.Building b in v.buildings) {
                    b.sprung = b.sprung && a.building != 0 && a.building != b.id;
                }
            }
            return gate;
        }

        /// <summary>What it costs to set this trap again that has gone off, or with 0 all of them.</summary>
        public Bag RearmPrice(Village v, int building) {
            Bag all = new();
            foreach (Village.Building b in v.buildings) {
                if (b.sprung && (building == 0 || building == b.id)) {
                    foreach (KeyValuePair<string, long> e in content.Building(b.type).At(b.level).rearm) {
                        all.Plus(e.Key, e.Value);
                    }
                }
            }
            return all;
        }

        private string Train(Village v, PlayerAction a, long now) {
            UnitDef u = content.Unit(a.target);
            TacticDef i = content.Tactic(a.target);
            if (u != null && u.general || a.target == Command.DRONES) {
                return growth.Train(v, a.target, now);
            }
            if (a.count < 1 || a.count > 500 || (u == null && i == null) || (u != null && !u.trainable) || (i != null && i.costs.Count == 0)) {
                return BAD_REQUEST;
            }
            if ((u != null ? u.era : i.era) > Era(v)) {
                return ERA_REQUIRED;
            }
            string facility = FacilityOf(a.target);
            if (FacilityLevel(v, facility) == 0) {
                return FACILITY_REQUIRED;
            }
            if (u != null ? !Knows(v, u) : i.house > FacilityLevel(v, facility)) {
                return FACILITY_REQUIRED;
            }
            if (i != null && i.houseTo > 0 && i.houseTo < FacilityLevel(v, facility)) { // the Camp has others for this one now
                return NOTHING_THERE;
            }
            if (UsedCapacity(v, facility) + SpaceOf(v, a.target) * a.count > Capacity(v, facility)) {
                return CAPACITY;
            }
            if (Queued(v, facility) + SpaceOf(v, a.target) * a.count > QueueRoom(v, facility)) {
                return LIMIT_REACHED;
            }
            Village.Queue q = v.queues.OrNew(facility, () => new Village.Queue());
            if (q.batches.Count >= MAX_BATCHES && !Joins(v, q, a.target)) {
                return LIMIT_REACHED;
            }
            string gate = Pay(v, TrainPrice(v, a.target), a.count);
            if (gate == OK) {
                Enqueue(v, a.target, a.count, now);
            }
            return gate;
        }

        /// <summary>Whether the last ones in the queue are the same, made in the same time for the same price: more of them join those, so that one tap for each does not fill the queue.</summary>
        private bool Joins(Village v, Village.Queue q, string item) {
            if (q.batches.Count == 0) {
                return false;
            }
            Village.Batch last = q.batches[q.batches.Count - 1];
            Bag price = TrainPrice(v, item);
            if (last.item != item || last.eachMs != TrainMs(v, item) || last.paidEach.Count != price.Count) {
                return false;
            }
            foreach (KeyValuePair<string, long> e in price) {
                long each = e.Value;
                if (last.paidEach.Or(e.Key, 0) != each) {
                    return false;
                }
            }
            return true;
        }

        /// <summary>Whatever has been paid for is trained after everything that waits already.</summary>
        internal void Enqueue(Village v, string item, int count, long now) {
            if (TrainMs(v, item) == 0) { // hired armies come at once
                v.stock.Plus(item, count);
                Trained(v, item, count);
                return;
            }
            Village.Queue q = v.queues.OrNew(FacilityOf(item), () => new Village.Queue());
            if (Joins(v, q, item)) {
                q.batches[q.batches.Count - 1].count += count;
                return;
            }
            if (q.batches.Count == 0) {
                q.since = now;
            }
            Village.Batch b = new Village.Batch();
            b.item = item;
            b.count = count;
            b.eachMs = TrainMs(v, item);
            b.paidEach.PutAll(TrainPrice(v, item));
            q.batches.Add(b);
        }

        /// <summary>target is the facility, x the place in the queue.</summary>
        private string Untrain(Village v, PlayerAction a, long now) {
            Village.Queue q = v.queues.Get(a.target);
            if (q == null || a.x < 0 || a.x >= q.batches.Count || a.count < 1) {
                return NOTHING_THERE;
            }
            Village.Batch b = q.batches[a.x];
            int removed = Math.Min(a.count, b.count);
            Refund(v, b.paidEach, removed);
            b.count -= removed;
            if (b.count == 0) {
                q.batches.RemoveAt(a.x);
                if (a.x == 0) {
                    q.since = now;
                }
            }
            return OK;
        }

        private string Study(Village v, PlayerAction a, long now) {
            CoalitionDef c = content.Coalition(a.target);
            if (c != null) {
                return Strengthen(v, c, now);
            }
            UnitDef u = content.Unit(a.target);
            if (u == null || !u.trainable) {
                return BAD_REQUEST;
            }
            if (v.study != null) {
                return BUSY;
            }
            int next = v.UnitLevel(u.id) + 1;
            if (next > u.levels.Count) {
                return MAX_LEVEL;
            }
            UnitLevel lv = u.At(next);
            if (u.era > Era(v)) {
                return ERA_REQUIRED;
            }
            if (lv.researchLevel > ResearchLevel(v, TeacherOf(u))) {
                return FACILITY_REQUIRED;
            }
            return Begin(v, u.id, StudyPrice(v, u, next), StudyMs(v, u, next), now);
        }

        private string Begin(Village v, string what, Bag price, long ms, long now) {
            string gate = Pay(v, price, 1);
            if (gate != OK) {
                return gate;
            }
            v.study = new Village.Study();
            v.study.unit = what;
            v.study.startedAt = now;
            v.study.endsAt = now + ms;
            v.study.paid.PutAll(price);
            return OK;
        }

        /// <summary>A coalition that has been made stronger sends more troops, in this war and in every other.</summary>
        private string Strengthen(Village v, CoalitionDef c, long now) {
            if (v.study != null) {
                return BUSY;
            }
            int next = v.UnitLevel(c.id) + 1;
            if (next > c.levels.Count) {
                return MAX_LEVEL;
            }
            if (Best(v, Goods.EMBASSY) < c.house) {
                return FACILITY_REQUIRED;
            }
            if (c.levels[next - 1].era > Era(v)) {
                return ERA_REQUIRED;
            }
            return Begin(v, c.id, CoalitionStudyPrice(v, c, next), CoalitionStudyMs(v, c, next), now);
        }

        private string CancelStudy(Village v, long now) {
            if (v.study == null || Studied(v, now)) {
                return NOTHING_THERE;
            }
            Regret(v, v.study.paid, v.study.startedAt, now);
            v.study = null;
            return OK;
        }

        /// <summary>The Blacksmith is done, and the new level waits to be claimed. Until then nothing else can be begun there.</summary>
        public bool Studied(Village v, long now) {
            return v.study != null && v.study.endsAt <= now;
        }

        /// <summary>From now on everybody of this kind is better, also those who are in the camp already.</summary>
        internal string ClaimStudy(Village v, long now) {
            if (!Studied(v, now)) {
                return NOTHING_THERE;
            }
            v.unitLevels[v.study.unit] = v.UnitLevel(v.study.unit) + 1;
            v.Count("researched", 1);
            v.study = null;
            return OK;
        }

        /// <summary>What is under way keeps the time it was given, and what waits in the producers stays as much as it was.</summary>
        private string Nation(Village v, PlayerAction a, long now) {
            if (content.Nation(a.target) == null) {
                return BAD_REQUEST;
            }
            if (a.target == v.nation) {
                return ALREADY_DONE;
            }
            Bag price = NationPrice(v);
            if (Era(v) < content.rules.nationEra || price == null) {
                return ERA_REQUIRED;
            }
            string gate = Pay(v, price, 1);
            if (gate != OK) {
                return gate;
            }
            v.Count(v.nation == "" ? "nation" : "nationChanges", 1);
            Keeping(v, now, () => v.nation = a.target);
            return OK;
        }

        // ------------------------------------------------------------------ booking

        internal string Pay(Village v, Bag price, int times) {
            Bag lacks = haste.Missing(v, price, times);
            if (lacks.Count > 0) {
                v.lacking = lacks;
                return NOT_ENOUGH;
            }
            foreach (KeyValuePair<string, long> e in price) {
                v.resources[e.Key] = v.Amount(e.Key) - e.Value * times;
            }
            return OK;
        }

        /// <summary>A work that is stopped soon after it began costs nothing; later a part of the price is lost.</summary>
        internal void Regret(Village v, Bag paid, long startedAt, long now) {
            if (now - startedAt < content.rules.regretSeconds * 1000L) {
                Refund(v, paid, 1);
                return;
            }
            Bag part = new();
            foreach (KeyValuePair<string, long> e in paid) {
                part[e.Key] = e.Value * content.rules.regretPercent / 100;
            }
            Refund(v, part, 1);
        }

        /// <summary>What does not fit into the stores is lost.</summary>
        internal void Refund(Village v, Bag paid, int times) {
            foreach (KeyValuePair<string, long> e in paid) {
                Stock(v, e.Key, e.Value * times);
            }
        }

        /// <summary>Food, gold and oil beyond what the stores hold are lost; there is room for everything else.</summary>
        internal void Stock(Village v, string what, long amount) {
            if (content.Common(what)) {
                Grant(v, what, amount);
            } else {
                v.resources[what] = v.Amount(what) + amount;
            }
        }

        /// <summary>Adds as much as there is room for and returns it.</summary>
        public long Grant(Village v, string resource, long amount) {
            long room = Math.Max(0, Storage(v, resource) - v.Amount(resource));
            long taken = Math.Min(room, amount);
            if (taken > 0) {
                v.resources[resource] = v.Amount(resource) + taken;
            }
            return taken;
        }

        /// <summary>What a town is given at once.</summary>
        public void Gift(Village v, Bag gift) {
            Refund(v, gift, 1);
        }

        /// <summary>Percent of what can be taken from a town that is there for an attacker of that age: the later his, the less.</summary>
        public int Prey(int era, int attacker) {
            List<int> older = content.rules.raid.older;
            return older[Math.Min(Math.Max(0, attacker - era), older.Count - 1)];
        }

        /// <summary>What an attacker of that age could take from the stores: a share of everything, up to so much of a kind, less what the nation and what was learned keep safe.</summary>
        public Bag Raidable(Village v, int attacker) {
            Bag loot = new();
            Content.RaidDef raid = content.rules.raid;
            int era = Era(v);
            foreach (Content.NamedDef r in content.resources) {
                long share = v.Amount(r.id) * raid.ShareOf(r.id, era) / 100 * Prey(era, attacker) / 100;
                loot[r.id] = Hidden(v, r.id, Math.Min(raid.MostOf(r.id, era), share));
            }
            return loot;
        }

        /// <summary>Donated troops defend the town, or they do not; and so do the generals, if they are named.</summary>
        private string Guests(Village v, PlayerAction a) {
            if (a.target == "generals") {
                v.generalsRest = a.count == 0;
                return OK;
            }
            v.guestsRest = a.count == 0;
            return OK;
        }
    }
}
