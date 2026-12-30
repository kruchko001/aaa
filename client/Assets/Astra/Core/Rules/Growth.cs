// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Growth.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>Everything by which a town goes on growing: the technologies of the Library, the skills of the University, wonders and generals,
    /// and what the Museum, the Council and the Manufactory add. Whatever they give is added up by Sum, one plain sum for each
    /// kind. Kinds are words like "hp:soldier": what grows, and what it belongs to.</summary>
    public sealed class Growth {
        public const string HOME = "home";
        public const string WAR = "war";
        public const string CASTLE = "castle";
        public const string PENTAGON = "pentagon";
        public const string MANUFACTORY = "manufactory";
        public const string LIBRARY = "library";
        public const string UNIVERSITY = "university";
        public const string SAPPHIRES = "sapphires";
        /// <summary>Hitpoints and damage in one.</summary>
        internal const string MIGHT = "might:";
        /// <summary>Everybody who fights but planes.</summary>
        internal const string GROUND = "ground";
        /// <summary>Before a kind: it counts in a world war only.</summary>
        public const string IN_WAR = "war:";
        private const int IN_WAR_LETTERS = 4;
        private const string JOINS = "joins:";
        private const int JOINS_LETTERS = 6;
        private const string DEFENCE = "defence";
        /// <summary>Whatever makes something faster or cheaper never takes away more than this.</summary>
        internal const int MOST_OFF = 85;
        /// <summary>However much holds somebody back, a fifth of the speed is left.</summary>
        internal const int SLOWEST = 80;
        /// <summary>Every building whose gun fires in this town.</summary>
        private const string ARMED = "armed";
        /// <summary>Before a building: what it has only on a road to the Town Center.</summary>
        private const string ON_ROAD = "connected:";
        internal const string GUNNER = "machinegun";
        /// <summary>For every wonder so close to them, defenders come out of a building so much sooner.</summary>
        private const string WONDERS_RUSH = "beside:guards";
        private const int RUSH_TILES = 10;
        private const string INTERCEPTOR = "interceptor";
        /// <summary>Behind hp: and damage: in a shield: what those among the defenders go without who were troops of the town before.</summary>
        internal const string STAND_IN = "standin";
        internal const string DECOY = "decoysoldier";
        private static readonly string[] FIGHTS = {"hp:", "damage:"};
        /// <summary>What protects a single kind of building only.</summary>
        private static readonly string[] PARTS = {"traps", "airdefense", "castle", "garrison", "silo", "museum", "manufactory", "parliament:cannon", "parliament:guards", VillageRules.CANNON};

        private const long HOUR_MS = 3_600_000L;

        private readonly Content content;
        private readonly GrowthDef def;
        private readonly VillageRules rules;

        internal Growth(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.growth;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ what it all adds up to

        /// <summary>In percent, or a number of things.</summary>
        public int Sum(Village v, string kind, bool war) {
            return Tenths(v, kind, war) / 10;
        }

        /// <summary>The same in tenths, for battles: there a level of a Strike skill counts too. In a world war the artifacts and councilors of the war side count instead of those at home.</summary>
        public int Tenths(Village v, string kind, bool war) {
            string wing = war ? WAR : HOME;
            int total = rules.museum.Sum(v, kind, wing) + rules.council.Sum(v, kind, wing) + rules.laws.Sum(v, kind) + rules.Gift(v, kind);
            total += war ? 0 : Ranked(v, kind); // ranks and blessings do nothing in a world war
            return 10 * total + (war ? 0 : rules.goods.Tenths(v, kind)) + Standing(v, kind) + Learned(v, kind) + (war ? Learned(v, IN_WAR + kind) + 10 * (rules.laws.Sum(v, IN_WAR + kind) + rules.goods.Allied(v, kind)) : 0) + rules.manufactory.Gives(v, kind);
        }

        /// <summary>What was learned gives, in tenths.</summary>
        public int Learned(Village v, string kind) {
            KindDef k = content.Kind(kind);
            int total = 0;
            if (k != null) {
                foreach (GainDef g in k.taught) {
                    total += Given(g, v.learned.Or(g.subject, 0));
                }
            }
            return total;
        }

        /// <summary>So much of it comes from the Strike Study, in tenths.</summary>
        private int Struck(Village v, KindDef k) {
            int total = 0;
            foreach (GainDef g in k.taught) {
                total += Strikes(g.subject) ? Given(g, v.learned.Or(g.subject, 0)) : 0;
            }
            return total;
        }

        /// <summary>What this level of something gives of one kind, all in all.</summary>
        public static int Risen(List<RisingDef> gives, string kind, int level) {
            foreach (RisingDef g in gives) {
                if (g.kind == kind && level > 0) {
                    return g.levels[Math.Min(level, g.levels.Count) - 1];
                }
            }
            return 0;
        }

        /// <summary>What so many levels of it give together, in tenths.</summary>
        public static int Given(GainDef g, int level) {
            if (g.level > 0) {
                return g.level <= level ? g.tenths : 0;
            }
            int more = g.turn == 0 ? 0 : Math.Max(0, level - g.turn);
            return g.tenths * (level - more) + g.later * more;
        }

        /// <summary>How much of this a wonder gives. Some of what is learned makes that more.</summary>
        public int Gives(Village v, TraitDef t) {
            return t.amount + (t.more > 0 && Learned(v, "wonders:" + content.Kind(t.kind).side) > 0 ? t.more : 0);
        }

        /// <summary>What wonders give to the whole town, in tenths.</summary>
        private int Standing(Village v, string kind) {
            return Standing(v, kind, null);
        }

        /// <summary>What wonders give to this building beside that, in percent, because it stands close to them.</summary>
        public int Around(Village v, string kind, Village.Building b) {
            return b == null ? 0 : Standing(v, kind, b) / 10;
        }

        private int Standing(Village v, string kind, Village.Building close) {
            KindDef k = content.Kind(kind);
            if (k == null || k.built.Count == 0) {
                return 0;
            }
            int total = 0;
            foreach (Village.Building b in v.buildings) {
                if (k.built.Contains(b.type) && Complete(b)) {
                    foreach (TraitDef t in content.Building(b.type).gives) {
                        if (t.kind == kind && (close == null ? t.near == 0 : t.near > 0 && Reaches(content.Building(b.type), b.x, b.y, t.near, content.Building(close.type), close.x, close.y))) {
                            total += Gives(v, t);
                        }
                    }
                }
            }
            return 10 * total;
        }

        /// <summary>Whether a building stands within so many tiles of a wonder: what counts is the way from the middle of the wonder straight to the middle of the building, as far as its wall. In whole numbers, and in halves of a tile.</summary>
        internal static bool Reaches(BuildingDef wonder, int x, int y, int tiles, BuildingDef def, int atX, int atY) {
            int dx = 2 * (atX - x) + def.size - wonder.size;
            int dy = 2 * (atY - y) + def.size - wonder.size;
            int far = Math.Max(Math.Abs(dx), Math.Abs(dy));
            int left = far - def.size; // as large a part of the way as this is of far
            return left <= 0 || (dx * dx + dy * dy) * left * left <= 4 * tiles * tiles * far * far;
        }

        /// <summary>Wonders are built in stages, and nothing comes of them before the last one.</summary>
        public bool Complete(Village.Building b) {
            return b.level >= content.Building(b.type).levels.Count;
        }

        /// <summary>What the ranks in the seasonal leaderboards give: every rank has the bonuses of those below it as well.</summary>
        private int Ranked(Village v, string kind) {
            int total = 0;
            for (int i = 0; i < v.rank && i < content.season.ranks.Count; i++) {
                total += AmountOf(content.season.ranks[i].gives, kind);
            }
            for (int i = 0; i < v.allianceRank && i < content.season.allianceRanks.Count; i++) {
                total += AmountOf(content.season.allianceRanks[i].gives, kind);
            }
            return total;
        }

        internal static int AmountOf(List<TraitDef> gives, string kind) {
            int total = 0;
            foreach (TraitDef t in gives) {
                total += t.kind == kind ? t.amount : 0;
            }
            return total;
        }

        /// <summary>What the best hall of this town adds to such a troop, that of its nation if there is one: hitpoints (0) or damage (1).</summary>
        public int Plus(Village v, UnitDef u, int which) {
            int level = rules.Best(v, u.facility);
            if (level == 0) {
                return 0;
            }
            Book<List<int>> skilled = content.Building(u.facility).At(level).skilled;
            string own = u.id + ":" + v.nation;
            List<int> plus = skilled.ContainsKey(own) ? skilled.Get(own) : skilled.Get(u.id);
            return plus == null ? 0 : plus[which];
        }

        /// <summary>The hitpoints of Barracks troops that a Decoy Soldier does without, in tenths: those from lessons and from the blessing. Laws, artifacts and ranks help it like everybody else.</summary>
        public int Undecoyed(Village v, bool war) {
            return Learned(v, "hp:barracks") + (war ? 0 : rules.goods.Tenths(v, "hp:barracks"));
        }

        /// <summary>What protects a town: frozen for a war, looked up for a raid.</summary>
        public Shield ShieldOf(Village v, bool war) {
            Shield s = new Shield();
            s.gunners = v.UnitLevel(GUNNER);
            foreach (KindDef k in def.kinds) {
                string kind = k.id.StartsWith(IN_WAR) ? k.id.Substring(IN_WAR_LETTERS) : k.id;
                if (k.side == DEFENCE && !s.grown.ContainsKey(kind)) {
                    s.grown[kind] = Tenths(v, kind, war);
                }
            }
            foreach (string kind in PARTS) {
                if (!s.grown.ContainsKey(kind)) {
                    s.grown[kind] = Tenths(v, kind, war);
                }
            }
            // Whoever was a troop of the town before and stands in as a defender has learned what troops have. Only the Strike Study is for attacks alone, and what hangs in the Museum for defenders,
            // or sits in the Council for them, is not for these.
            foreach (string verb in FIGHTS) {
                foreach (KindDef k in def.kinds) {
                    if (k.id.StartsWith(verb)) {
                        List<string> whom = new();
                        whom.Add(k.id.Substring(k.id.IndexOf(":") + 1));
                        s.grown[k.id] = Total(v, verb, whom, war) - Struck(v, k);
                    }
                }
                s.Add(verb + STAND_IN, -10 * (rules.museum.Sum(v, "guard:" + verb + "all", war ? WAR : HOME) + rules.council.Sum(v, "guard:" + verb + "all", war ? WAR : HOME)));
            }
            s.Add("guard:speed:" + STAND_IN, -10 * rules.museum.Sum(v, "guard:speed:all", war ? WAR : HOME)); // these are no defenders for what hangs in the Museum, but whoever sits in the Council means them too
            s.Add("hp:" + DECOY, -Undecoyed(v, war));
            foreach (KindDef k in def.kinds) { // how often they strike and how fast they walk asks nobody whether they attack, so here the Strike Study counts too
                UnitDef u = k.id.StartsWith("quick:") || k.id.StartsWith("speed:") ? content.Unit(k.id.Substring(k.id.IndexOf(":") + 1)) : null;
                if (k.id == "quick:generals" || u != null && !u.commander && (!u.general || k.id.StartsWith("quick:"))) {
                    s.grown[k.id] = Tenths(v, k.id, war);
                }
            }
            KindDef sneaks = content.Kind("speed:commando");
            s.Add(sneaks.id, Struck(v, sneaks) - Learned(v, sneaks.id)); // the lesson of the Library is only for one who attacks
            foreach (BuildingDef hall in content.buildings) { // what the Barracks adds to its troops, for those who stand in: hitpoints and damage, not tenths
                int level = rules.Best(v, hall.id);
                if (level > 0) {
                    foreach (string id in hall.At(level).skilled.Keys) {
                        UnitDef u = content.Unit(id); // the name of a nation behind it makes it nobody's
                        if (u != null) {
                            s.Add("plus:hp:" + id, Plus(v, u, 0));
                            s.Add("plus:damage:" + id, Plus(v, u, 1));
                        }
                    }
                }
            }
            foreach (string kind in new List<string>(s.grown.Keys)) {
                if (s.grown.Get(kind) == 0) {
                    s.grown.Remove(kind);
                }
            }
            foreach (Content.WearerDef w in content.manufactory.wearers) {
                if (content.Building(w.id) != null && Manufactory.Laden(v, w.id)) { // some have learned to make more of two munitions than of each by itself
                    s.Add("strength:" + w.id, Tenths(v, "munition:buildings:hp", war));
                    s.Add(w.role == "gun" ? "guns:" + w.id : "crew:damage:" + w.id, Tenths(v, "munition:buildings:damage", war));
                    s.Add(w.role == "gun" ? "quick:" + w.id : "pace:" + w.id, Tenths(v, "munition:buildings:quick", war));
                }
                UnitDef u = content.Unit(w.id);
                if (u != null && u.facility != "airstrip" && Manufactory.Laden(v, w.id)) {
                    s.Add("laden:quick:" + w.id, Tenths(v, "munition:troops:quick", war));
                }
                int best = content.Building(w.id) == null ? 0 : Manufactory.Best(v, w.id); // and more of each of level 10 or higher
                s.Add("strength:" + w.id, best * Tenths(v, "best:buildings:hp", war));
                s.Add(w.role == "gun" ? "guns:" + w.id : "crew:damage:" + w.id, best * Tenths(v, "best:buildings:damage", war));
            }
            foreach (Village.Building b in v.buildings) {
                foreach (TraitDef t in content.Building(b.type).gives) {
                    if (t.near > 0 && Complete(b) && content.Kind(t.kind).side == DEFENCE) {
                        s.Near(b.type, t.kind, 10 * Gives(v, t), t.near);
                    }
                }
            }
            foreach (Village.Piece p in v.pieces) {
                Fit f = new Fit();
                f.type = p.on;
                f.level = content.Building(p.on) == null ? 0 : Manufactory.Needs(content.Munition(p.kind), p.on);
                foreach (KindDef k in def.kinds) {
                    int tenths = f.level > 1 && k.side == DEFENCE && k.worn == p.on ? rules.manufactory.Gives(v, p, k) : 0;
                    if (tenths != 0) {
                        f.lends[k.id] = tenths;
                    }
                }
                if (f.lends.Count > 0) {
                    s.fits.Add(f);
                }
            }
            int rushes = Tenths(v, WONDERS_RUSH, war);
            foreach (Village.Building b in v.buildings) {
                if (rushes > 0 && content.Building(b.type).category == "wonder" && Complete(b)) {
                    s.Near(b.type, "pace:guards", rushes, RUSH_TILES);
                }
            }
            // planes among the defenders learn nothing from the others; only what is on display and who sits in the Council reaches their guns
            string wing = war ? WAR : HOME;
            s.Add("guard:damage:" + INTERCEPTOR, 10 * (rules.museum.Sum(v, "guard:damage:all", wing) + rules.council.Sum(v, "guard:damage:all", wing)));
            s.watch = rules.command.Duties(v, war ? Command.WAR : Command.HOME);
            s.roads = rules.land.Sheltered(v);
            return s;
        }

        /// <summary>The same over one building where it stands now, with what the wonders close to it add.</summary>
        public Shield ShieldOver(Village v, Village.Building b) {
            Shield s = ShieldOf(v, false);
            foreach (Close c in s.close) {
                foreach (Village.Building w in v.buildings) {
                    if (w.type == c.wonder && Reaches(content.Building(w.type), w.x, w.y, c.tiles, content.Building(b.type), b.x, b.y)) {
                        s.Add(c.kind, c.tenths);
                    }
                }
            }
            foreach (Fit f in s.fits) {
                if (f.Fails(b.type, b.level)) {
                    s.Drop(f);
                }
            }
            if (s.Of(ON_ROAD + b.type) > 0 && rules.land.Network(v).buildings.Contains(b.id)) {
                s.Add("guns:" + b.type, s.Of(ON_ROAD + b.type));
            }
            return s;
        }

        /// <summary>Whose kind the best defenders of a nation are: they come when a Blacksmith falls.</summary>
        public string Smith(string nation) {
            Content.NationDef own = content.Nation(nation);
            return own == null ? "soldier" : own.special.replaces;
        }

        /// <summary>What a wonder gives to the defence of whatever stands within so many tiles of it.</summary>
        public sealed class Close {
            public string wonder;
            public string kind;
            public int tenths;
            public int tiles;
        }

        /// <summary>What a munition gives to all buildings of one kind that have the level it asks for.</summary>
        public sealed class Fit {
            public string type;
            public int level;
            /// <summary>In tenths, by kind.</summary>
            public Tally lends = new();

            /// <summary>Whether this building is one of them, but too low.</summary>
            public bool Fails(string what, int has) {
                return what == type && has < level;
            }
        }

        /// <summary>What a town has grown into for its own defence, and what its alliance adds.</summary>
        public sealed class Shield {
            /// <summary>In percent: from the alliance, or everything in a shield that an older version has frozen.</summary>
            public int strength;
            public int guns;
            public int guard;
            public Tally parts = new();
            /// <summary>In tenths, by kind; only what begins with "plus:" is so many hitpoints and so much damage.</summary>
            public Tally grown = new();
            /// <summary>What the drone of the town does over it; if nothing is said, what is usual.</summary>
            public List<Command.Duty> watch = new();
            public List<Close> close = new();
            /// <summary>The hitpoints that the roads at home add to the Town Center. A War Base has no roads of its own; one that an older version has frozen does without.</summary>
            public int roads;
            /// <summary>The part of the munitions in all this: a building that is too low for one does without it, though the best of its kind has made room for it.</summary>
            public List<Fit> fits = new();
            /// <summary>How good the Machine Gun Infantry of the town is: some of it comes out of a fallen Redoubt. 0 if nobody knows, as in a shield that an older version has frozen.</summary>
            public int gunners;

            public void Near(string wonder, string kind, int tenths, int tiles) {
                Close c = new Close();
                c.wonder = wonder;
                c.kind = kind;
                c.tenths = tenths;
                c.tiles = tiles;
                close.Add(c);
            }

            /// <summary>What is over one building, if everything stands like that: this, what wonders close by add, and what those have who stand on a road to the Town Center.</summary>
            Shield Over(Content content, PlacedDef p, List<PlacedDef> town, bool linked) {
                Shield s = this;
                if (linked && Of(ON_ROAD + p.type) > 0) {
                    s = Copy();
                    s.Add("guns:" + p.type, Of(ON_ROAD + p.type));
                }
                foreach (Close c in close) {
                    foreach (PlacedDef w in town) {
                        if (w.type == c.wonder && Reaches(content.Building(w.type), w.x, w.y, c.tiles, content.Building(p.type), p.x, p.y)) {
                            s = s == this ? Copy() : s;
                            s.Add(c.kind, c.tenths);
                        }
                    }
                }
                foreach (Fit f in fits) {
                    if (f.Fails(p.type, p.level)) {
                        s = s == this ? Copy() : s;
                        s.Drop(f);
                    }
                }
                return s;
            }

            public void Drop(Fit f) {
                foreach (KeyValuePair<string, int> e in f.lends) {
                    Add(e.Key, -e.Value);
                }
            }

            private Shield Copy() {
                Shield s = new Shield();
                s.strength = strength;
                s.guns = guns;
                s.guard = guard;
                s.parts.PutAll(parts);
                s.grown.PutAll(grown);
                s.watch.AddRange(watch);
                s.roads = roads;
                s.gunners = gunners;
                return s;
            }

            public void Add(string kind, int tenths) {
                if (tenths != 0) {
                    grown.Plus(kind, tenths);
                }
            }

            /// <summary>All of one kind, in tenths.</summary>
            public int Of(string kind) {
                int plain = kind == "strength" ? strength : kind == "guns" ? guns : kind == "guard" ? guard : 0;
                return 10 * (plain + parts.Or(kind, 0)) + grown.Or(kind, 0);
            }

            /// <summary>What is said of a building by itself and of the groups it belongs to: "strength:tower" and "strength:shooting" together. In tenths.</summary>
            public int About(string verb, BuildingDef def) {
                int total = Armed(def) ? Of(verb + ARMED) : 0;
                foreach (string word in VillageRules.WordsFor(def)) {
                    total += Of(verb + word);
                }
                return total;
            }

            /// <summary>Whether it has a gun that fires in this town: that of the Parliament comes with a law, that of the Town Center with a nation.</summary>
            private bool Armed(BuildingDef def) {
                return VillageRules.Shoots(def) && (def.id == Laws.PARLIAMENT ? Of("parliament:cannon") > 0 : def.category != "core" || Of(VillageRules.CANNON) > 0);
            }

            /// <summary>How many more hitpoints a building has, in tenths.</summary>
            public int Solid(BuildingDef def) {
                bool apart = def.id == "garrison" || def.Is("trap"); // there the sum helps those who come out of it
                return Of("strength") + About("strength:", def) + About(MIGHT, def) + (apart ? 0 : Of(PartOf(def)));
            }

            /// <summary>The hitpoints that the Town Center has beside those, if the roads add so many.</summary>
            public int Sheltered(int by) {
                return by + by * Of("shelter") / 1000;
            }

            /// <summary>How much slower a trap or a Bastion makes whoever comes there, in percent.</summary>
            public int Slowing(BuildingDef def, BuildingLevel lv) {
                return lv.slow == 0 ? 0 : Math.Min(SLOWEST, lv.slow + About("slow:", def) / 10);
            }

            /// <summary>And how much less damage they do, in percent.</summary>
            public int Dulling(BuildingDef def, BuildingLevel lv) {
                return lv.dulls == 0 ? 0 : lv.dulls + About("dulls:", def) / 10;
            }

            /// <summary>How much more damage it does, in tenths.</summary>
            public int Sharp(BuildingDef def) {
                return Of("guns") + About("guns:", def) + About(MIGHT, def) + Of(PartOf(def));
            }
        }

        /// <summary>Which of the PARTS speaks of this building, empty if none does.</summary>
        internal static string PartOf(BuildingDef def) {
            if (def.id == "bunker" || def.id == "missilesilo") {
                return "silo";
            }
            foreach (string part in PARTS) {
                if (part == def.id) {
                    return part;
                }
            }
            return def.Is("trap") ? "traps" : "";
        }

        /// <summary>The words under which growth speaks of somebody who fights: their own, and that of their hall.</summary>
        public static List<string> WordsFor(UnitDef u) {
            List<string> words = new();
            words.Add(u.id);
            words.Add(u.general ? "generals" : u.commander ? "commanders" : u.facility);
            if (u.kin != "") {
                words.Add(u.kin);
            }
            if (u.facility != "airstrip") {
                words.Add(GROUND);
            }
            return words;
        }

        /// <summary>"hp:soldier" and "hp:barracks" together, in tenths.</summary>
        public int Total(Village v, string verb, List<string> words, bool war) {
            int total = 0;
            bool fights = verb == "hp:" || verb == "damage:";
            foreach (string word in words) {
                if (fights && (content.Kind(MIGHT + word) != null || content.Kind(IN_WAR + MIGHT + word) != null)) {
                    total += Tenths(v, MIGHT + word, war);
                }
                if (content.Kind(verb + word) != null || content.Kind(IN_WAR + verb + word) != null) {
                    total += Tenths(v, verb + word, war);
                }
            }
            return total;
        }

        // ------------------------------------------------------------------ technologies, skills and generals: one lesson at a time in each house

        /// <summary>The level of the house decides how far its lessons go.</summary>
        public int HouseEra(Village v, string house) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (b.type == house && b.level > 0) {
                    best = Math.Max(best, content.Building(house).At(b.level).era);
                }
            }
            return best;
        }

        /// <summary>The last level.</summary>
        public int Most(string what) {
            SubjectDef s = content.Subject(what);
            return s != null ? s.most : content.Unit(what).levels.Count;
        }

        /// <summary>The best level of this house.</summary>
        public int HouseLevel(Village v, string house) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                best = b.type == house ? Math.Max(best, b.level) : best;
            }
            return best;
        }

        /// <summary>What this level costs, how long it takes and what its house must be. Generals and Commanders have it with their levels.</summary>
        internal LessonDef Lesson(string what, int level) {
            SubjectDef s = content.Subject(what);
            if (s != null) {
                return def.ladders[s.ladder][level - 1];
            }
            UnitLevel u = content.Unit(what).At(level);
            LessonDef l = new LessonDef();
            l.house = u.researchLevel;
            l.era = u.era;
            l.cost = u.researchCost;
            l.seconds = u.researchSeconds;
            l.xp = u.xp;
            return l;
        }

        /// <summary>Nobody teaches this level: only General Upgrade Manuals bring a general to it.</summary>
        public bool ByManuals(string what, int level) {
            return level > 1 && Lesson(what, level).cost.Count == 0;
        }

        /// <summary>The age this level belongs to.</summary>
        public int LessonEra(string what, int level) {
            return Lesson(what, level).era;
        }

        /// <summary>The level its house must have.</summary>
        public int LessonHouse(string what, int level) {
            return Lesson(what, level).house;
        }

        /// <summary>Paid in Sapphires.</summary>
        public bool Strikes(string what) {
            SubjectDef s = content.Subject(what);
            return s != null && s.pays == SAPPHIRES;
        }

        public Bag LessonPrice(Village v, string what, int level) {
            SubjectDef s = content.Subject(what);
            Bag price = new();
            string house = HouseOf(what);
            int less = Sum(v, General(what) ? "cost:generals" : "cost:" + house, false) + (s == null || s.field == "" ? 0 : Sum(v, house + ":" + s.field, false));
            Bag listed = Lesson(what, level).cost;
            if (General(what) || house == Command.ACADEMY) { // what is taken off as a whole goes first, then the percentages
                listed = rules.Less(v, listed, General(what) ? "generals" : "tactics");
            }
            if (house == Command.ACADEMY) { // tactics are upgraded here, but whatever makes the Blacksmith cheaper or quicker does it for them as well
                less += Sum(v, "blacksmith:cost", false);
            }
            foreach (KeyValuePair<string, long> e in listed) {
                int off = Strikes(what) ? 0 : Math.Min(MOST_OFF, less + (General(what) ? 0 : Sum(v, house + ":" + e.Key, false)));
                price[e.Key] = VillageRules.Portion(e.Value, 100 - off);
            }
            return General(what) || Commander(what) ? rules.Made(v, Lesson(what, level).cost, price, "study:materials") : price;
        }

        public long LessonMs(Village v, string what, int level) {
            SubjectDef s = content.Subject(what);
            string time = HouseOf(what) + ":time";
            int off = Sum(v, time, false) + (s == null || s.pays == "" ? 0 : Sum(v, time + ":" + s.pays, false));
            if (HouseOf(what) == Command.ACADEMY) {
                off += Sum(v, "blacksmith:time", false);
            }
            return rules.Faster(v, "study", off, Lesson(what, level).seconds * 1000L);
        }

        /// <summary>How many citizens help as long as this is studied.</summary>
        public int Helpers(Village v, string what) {
            SubjectDef s = content.Subject(what);
            if (s == null || s.citizens == 0) {
                return 0;
            }
            return Math.Max(0, s.citizens - Sum(v, "citizens:skills", false) - Sum(v, "citizens:skills:" + s.pays, false));
        }

        /// <summary>All who help in the University now.</summary>
        internal int Busy(Village v) {
            int busy = 0;
            foreach (Village.Lesson l in v.lessons.Values) {
                busy += Helpers(v, l.subject);
            }
            return busy;
        }

        /// <summary>The XP of everything that is known, and of what the generals have learned.</summary>
        internal int Xp(Village v) {
            int total = 0;
            foreach (KeyValuePair<string, int> e in v.learned) {
                for (int n = 1; n <= Math.Min(e.Value, Most(e.Key)); n++) {
                    total += LessonXp(e.Key, n);
                }
            }
            foreach (KeyValuePair<string, Village.General> e in v.generals) {
                for (int n = 2; n <= Math.Min(e.Value.level, Most(e.Key)); n++) {
                    total += LessonXp(e.Key, n);
                }
            }
            return total;
        }

        /// <summary>What one level of it adds to the XP of the town.</summary>
        public int LessonXp(string what, int level) {
            return Lesson(what, level).xp;
        }

        /// <summary>One lesson at a time is taught in each of these. Commanders have one of their own beside the generals.</summary>
        public string HouseOf(string what) {
            SubjectDef s = content.Subject(what);
            return s != null ? s.school : Commander(what) ? Command.LESSON : CASTLE;
        }

        /// <summary>The building in which the lessons of a house are given.</summary>
        public static string BuildingOf(string house) {
            int second = house.IndexOf(Haste.SECOND);
            return house == Command.LESSON ? CASTLE : second > 0 ? house.Substring(0, second) : house;
        }

        public int LevelOf(Village v, string what) {
            if (content.Subject(what) != null) {
                return v.learned.Or(what, 0);
            }
            if (Commander(what)) {
                return v.commanders.Or(what, 0);
            }
            Village.General c = v.generals.Get(what);
            return c == null ? 0 : c.level;
        }

        private bool General(string id) {
            UnitDef u = content.Unit(id);
            return u != null && u.general;
        }

        private bool Commander(string id) {
            return content.Commander(id) != null;
        }

        /// <summary>What stands in the way of the next lesson, OK if nothing does. Money is another matter.</summary>
        public string LessonGate(Village v, string what) {
            return Gate(v, what, LevelOf(v, what) + 1);
        }

        /// <summary>Whether what comes before this level has been learned far enough.</summary>
        public bool Prepared(Village v, SubjectDef s, int level) {
            foreach (AskDef a in s.later) {
                if (a.level == level && v.learned.Or(a.subject, 0) < a.known) {
                    return false;
                }
            }
            int ready = 0;
            foreach (KeyValuePair<string, int> e in s.roots) {
                ready += v.learned.Or(e.Key, 0) >= e.Value ? 1 : 0;
            }
            return s.any ? ready > 0 || s.roots.Count == 0 : ready == s.roots.Count;
        }

        private string Gate(Village v, string what, int next) {
            SubjectDef s = content.Subject(what);
            if (s == null && !General(what) && !Commander(what)) {
                return VillageRules.BAD_REQUEST;
            }
            if (next > Most(what)) {
                return VillageRules.MAX_LEVEL;
            }
            int house = HouseLevel(v, BuildingOf(HouseOf(what)));
            if (house == 0 || LessonHouse(what, next) > house) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (s != null) {
                FieldDef d = content.Field(s.field);
                if (d != null && d.building != "" && !rules.Standing(v, d.building)) {
                    return VillageRules.FACILITY_REQUIRED;
                }
                if (!Prepared(v, s, next)) {
                    return VillageRules.LESSON_REQUIRED;
                }
            }
            return VillageRules.OK;
        }

        /// <summary>From now on the town knows more.</summary>
        private void Know(Village v, string what, long now) {
            rules.Keeping(v, now, () => v.learned.Plus(what, 1));
            foreach (GainDef g in content.Subject(what).gives) {
                if (g.kind.StartsWith(JOINS)) { // a general comes along with it
                    string general = g.kind.Substring(JOINS_LETTERS);
                    Village.General c = v.generals.OrNew(general, () => new Village.General());
                    c.level = Math.Max(c.level, g.tenths / 10);
                    if (v.leader == "") {
                        v.leader = general;
                    }
                }
            }
        }

        /// <summary>target is what is learned.</summary>
        internal string Learn(Village v, PlayerAction a, long now) {
            string gate = LessonGate(v, a.target);
            if (gate != VillageRules.OK) {
                return gate;
            }
            int next = LevelOf(v, a.target) + 1;
            if (ByManuals(a.target, next)) { // only manuals help this one on
                return VillageRules.BAD_REQUEST;
            }
            bool atOnce = General(a.target) && Lesson(a.target, next).seconds == 0;
            string house = HouseOf(a.target);
            if (v.lessons.ContainsKey(house) && v.desks.Contains(house)) {
                house = house + Haste.SECOND;
            }
            if (!atOnce && v.lessons.ContainsKey(house) || BusyWith(v, a.target)) {
                return VillageRules.BUSY;
            }
            if (rules.voyages.Has(v, a.target)) {
                return VillageRules.GENERAL_AWAY;
            }
            if (!rules.Hands(v, Helpers(v, a.target))) {
                return VillageRules.NO_CITIZEN;
            }
            Bag price = LessonPrice(v, a.target, next);
            gate = rules.Pay(v, price, 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (atOnce) {
                Joined(v, a.target);
                return VillageRules.OK;
            }
            Village.Lesson l = new Village.Lesson();
            l.subject = a.target;
            l.startedAt = now;
            l.endsAt = now + LessonMs(v, a.target, next);
            l.paid.PutAll(price);
            v.lessons[house] = l;
            return VillageRules.OK;
        }

        /// <summary>Whether somebody is learning exactly this now.</summary>
        internal bool BusyWith(Village v, string what) {
            foreach (Village.Lesson l in v.lessons.Values) {
                if (l.subject == what) {
                    return true;
                }
            }
            return false;
        }

        internal string CancelLesson(Village v, PlayerAction a, long now) {
            Village.Lesson l = v.lessons.Get(a.target);
            if (l == null) {
                return VillageRules.NOTHING_THERE;
            }
            v.lessons.Remove(a.target);
            rules.Regret(v, l.paid, l.startedAt, now);
            return VillageRules.OK;
        }

        /// <summary>Lessons that end now.</summary>
        internal void Finish(Village v, long now) {
            foreach (string house in new List<string>(v.lessons.Keys)) {
                Village.Lesson l = v.lessons.Get(house);
                if (l.endsAt > now) {
                    continue;
                }
                v.lessons.Remove(house);
                if (house == Museum.HOUSE) {
                    rules.museum.Unlocked(v, l);
                } else if (content.Subject(l.subject) != null) {
                    Know(v, l.subject, l.endsAt);
                    v.Count(Strikes(l.subject) ? "practised" : "learned", 1);
                    if (BuildingOf(house) == LIBRARY) {
                        v.Count(LIBRARY, 1);
                    }
                } else if (Commander(l.subject)) {
                    v.commanders.Plus(l.subject, 1);
                    v.Count("commanded", 1);
                } else {
                    Joined(v, l.subject);
                }
            }
        }

        /// <summary>A general comes, or has reached the next level.</summary>
        private void Joined(Village v, string general) {
            v.generals.OrNew(general, () => new Village.General()).level++;
            if (v.leader == "") {
                v.leader = general;
            }
            v.Count("drilled", 1);
        }

        /// <summary>Commanders come by themselves as soon as the Castle is high enough; only what makes them better is learned.</summary>
        public void Welcome(Village v) {
            foreach (CommanderDef c in def.commanders) {
                if (v.commanders.Or(c.unit, 0) == 0 && LessonHouse(c.unit, 1) <= HouseLevel(v, CASTLE)) {
                    v.commanders[c.unit] = 1;
                    v.Count("commanded", 1);
                }
            }
        }

        /// <summary>Generals who have rested long enough.</summary>
        internal void Rest(Village v, long now) {
            foreach (Village.General c in v.generals.Values) {
                if (c.restUntil <= now) {
                    c.restUntil = 0;
                }
            }
        }

        // ------------------------------------------------------------------ generals in battle

        internal string Lead(Village v, PlayerAction a) {
            if (!v.generals.ContainsKey(a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            v.leader = a.target;
            return VillageRules.OK;
        }

        /// <summary>The general who rides with the next attack, or an empty text while there is none or the leader rests.</summary>
        public string Ready(Village v) {
            Village.General c = v.generals.Get(v.leader);
            return c == null || c.restUntil > 0 || !Trained(v, v.leader) ? "" : v.leader;
        }

        /// <summary>Generals are trained for every attack. Before a town can have an Oil Well they come without.</summary>
        public bool Trained(Village v, string general) {
            return v.generals.Get(general).trained || rules.Era(v) < content.Building("oilwell").At(1).era;
        }

        /// <summary>Only whoever would ride along is trained: the leader, and as many others as somebody has learned to bring along.</summary>
        public bool Wanted(Village v, string general) {
            int others = 0;
            foreach (KeyValuePair<string, Village.General> e in v.generals) {
                bool rides = e.Value.trained && e.Value.restUntil == 0;
                others += rides && e.Key != v.leader && e.Key != general ? 1 : 0;
            }
            return general == v.leader || others < Sum(v, "most:generals", false);
        }

        /// <summary>What the next attack of a general costs, or the next flight of the drone. The first who rides along costs nothing, the third is dearer than the second.</summary>
        public Bag TrainingPrice(Village v, string who) {
            Bag none = new();
            if (who == Command.DRONES) {
                long fuel = content.drones.fuel[Math.Max(1, rules.Best(v, Command.DRONES)) - 1];
                none["oil"] = VillageRules.Portion(fuel, 100 - Math.Min(MOST_OFF, Sum(v, "drone:oil", false)));
                return none;
            }
            int others = 0;
            foreach (KeyValuePair<string, Village.General> e in v.generals) {
                others += e.Value.trained && e.Key != who ? 1 : 0;
            }
            others = Math.Min(others, Sum(v, "most:generals", false));
            if (others == 0) {
                return none;
            }
            Bag price = rules.Cheaper(content.Unit(who).At(v.generals.Get(who).level).cost, Sum(v, "castle:oil", false));
            if (others == 1) {
                return price;
            }
            Bag dear = new();
            foreach (KeyValuePair<string, long> e in price) {
                dear[e.Key] = e.Value * content.growth.rest.thirdPrice;
            }
            return dear;
        }

        /// <summary>Pays for the next attack of a general or the next flight of the drone.</summary>
        internal string Train(Village v, string who, long now) {
            bool drone = who == Command.DRONES;
            Village.General g = v.generals.Get(who);
            if (drone ? !rules.Standing(v, Command.DRONES) : g == null) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (drone ? v.fuelled : Trained(v, who)) {
                return VillageRules.NOTHING_THERE;
            }
            if (!drone && g.restUntil > now || rules.Shut(v, drone ? Command.DRONES : CASTLE)) {
                return VillageRules.BUSY;
            }
            if (!drone && !Wanted(v, who)) {
                return VillageRules.LIMIT_REACHED;
            }
            string gate = rules.Pay(v, TrainingPrice(v, who), 1);
            if (gate == VillageRules.OK) {
                if (drone) {
                    v.fuelled = true;
                } else {
                    g.trained = true;
                }
            }
            return gate;
        }

        /// <summary>The generals who ride with the next attack: the leader, unless he rests, and as many others as somebody has learned to bring along, the best first.</summary>
        public List<string> Riders(Village v) {
            List<string> all = new();
            string leader = Ready(v);
            if (leader != "") {
                all.Add(leader);
            }
            for (int more = Sum(v, "most:generals", false); more > 0; more--) {
                string best = "";
                foreach (string id in v.generals.Keys) {
                    Village.General c = v.generals.Get(id);
                    bool free = c.restUntil == 0 && id != v.leader && !all.Contains(id) && Trained(v, id);
                    if (free && (best == "" || c.level > v.generals.Get(best).level)) {
                        best = id;
                    }
                }
                if (best != "") {
                    all.Add(best);
                }
            }
            return all;
        }

        /// <summary>What a general or a commander is at this level; above the last one nothing changes.</summary>
        public UnitLevel LeaderAt(string id, int level) {
            return content.Unit(id).At(Math.Min(level, Most(id)));
        }

        // ------------------------------------------------------------------ chance, and places for artifacts and councilors

        /// <summary>Chance is drawn from the town's own luck. The server never sends it, so a device can only guess: it shows a covered find until the answer comes.</summary>
        internal int Roll(Village v, int sides) {
            v.luck = v.luck * 6364136223846793005L + 1442695040888963407L;
            if (v.luck == 0) {
                v.luck = 1;
            }
            return (int)(((long)((ulong)v.luck >> 33)) % sides);
        }

        internal int Rank(Village v, List<int> odds) {
            int all = 0;
            foreach (int o in odds) {
                all += o;
            }
            int r = Roll(v, all);
            for (int i = 0; i < odds.Count; i++) {
                r -= odds[i];
                if (r < 0) {
                    return i + 1;
                }
            }
            return 1;
        }

        public int InChest(Village v, string house) {
            int n = 0;
            foreach (Village.Find f in v.finds) {
                if (f.house == house && f.wing == "") {
                    n++;
                }
            }
            return n;
        }

        /// <summary>Seats in each of the two chambers.</summary>
        public int Seats(Village v, string house) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (b.type == house && b.level > 0) {
                    best = Math.Max(best, content.Building(house).At(b.level).seats);
                }
            }
            return best;
        }

        /// <summary>How many of them can wait without a place.</summary>
        public int Spare(Village v, string house) {
            int best = 0;
            foreach (Village.Building b in v.buildings) {
                if (b.type == house && b.level > 0) {
                    best = Math.Max(best, content.Building(house).At(b.level).spare);
                }
            }
            return best;
        }

        internal string PayIn(Village v, string what, long amount) {
            Bag price = new();
            price[what] = amount;
            return rules.Pay(v, price, 1);
        }

        // ------------------------------------------------------------------ wonders

        /// <summary>The wonder of this group that stands here or is being built, or null.</summary>
        public Village.Building Wonder(Village v, int group) {
            foreach (Village.Building b in v.buildings) {
                if (content.Building(b.type).group == group) {
                    return b;
                }
            }
            return null;
        }
    }
}
