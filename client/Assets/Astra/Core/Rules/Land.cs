// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Land.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>The land between the buildings: game and finds that come by themselves, trees and rocks, Fruit Trees and Gold Mines, and the
    /// roads with their tolls. Things come in the order of time, whoever looks and whenever; they never stand in the way of a building.</summary>
    public sealed class Land {
        public const string ROAD = "road";
        /// <summary>What is no real building: roads, trees and mines.</summary>
        public const string YARD = "yard";
        public const string CAMP = "mercenarycamp";
        public const string GAME = "game";
        public const string RUINS = "ruins";
        /// <summary>Under the Animal Blessing game comes as often as in this age, however far the town is.</summary>
        private const int BLESSED = 3;
        /// <summary>Great game, which is rare.</summary>
        private const string STAGS = "stags";
        private const int CLEARING = 2;

        private const long HOUR_MS = 3_600_000L;

        private readonly Content content;
        private readonly LandDef def;
        private readonly VillageRules rules;

        internal Land(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.land;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ citizens at work

        /// <summary>Everybody who is out on the land, on the roads or clears a new piece of it.</summary>
        internal int Busy(Village v) {
            int busy = v.clearings.Count * Clearers(v);
            busy += v.paving != null ? rules.Workers(v, content.Building(ROAD), v.paved + 1) : 0;
            foreach (Village.Thing t in v.things) {
                busy += t.errand != null ? content.Thing(t.kind).workers : 0;
            }
            foreach (Village.Building b in v.buildings) {
                busy += b.errand != null ? content.Thing(b.type).workers : 0;
            }
            return busy;
        }

        /// <summary>How many citizens a new piece of land takes: one at least.</summary>
        public int Clearers(Village v) {
            return Math.Max(1, CLEARING - rules.growth.Sum(v, "citizens:land", false));
        }

        // ------------------------------------------------------------------ what comes, and when

        /// <summary>Drawn from a number that everybody knows, so a device sees the same land as the server.</summary>
        private int Draw(Village v, int sides) {
            v.wildSeed = v.wildSeed * 6364136223846793005L + 1442695040888963407L;
            if (v.wildSeed == 0) {
                v.wildSeed = 1;
            }
            return (int)(((long)((ulong)v.wildSeed >> 33)) % sides);
        }

        /// <summary>Whether it is something to hunt.</summary>
        public static bool Hunted(ThingDef t) {
            return t.group == GAME || t.group == STAGS;
        }

        /// <summary>Whether it is in the way: trees and rocks.</summary>
        public static bool Cleared(ThingDef t) {
            return t.fee.Count > 0;
        }

        public int Most(Village v, WildDef g) {
            int most = g.most[rules.Era(v) - 1];
            return g.id == GAME ? most * (100 + rules.goods.Sum(v, GAME)) / 100 + rules.growth.Sum(v, "most:game", false) : most;
        }

        /// <summary>Lots for this thing whenever something comes: the more, the more often. None while there is enough of it.</summary>
        private int Lots(Village v, ThingDef t) {
            if (t.most > 0) {
                int n = 0;
                foreach (Village.Thing lying in v.things) {
                    n += lying.kind == t.id ? 1 : 0;
                }
                if (n >= t.most) {
                    return 0;
                }
            }
            return (t.blessed > 0 && rules.goods.Sum(v, GAME) > 0 ? t.blessed : t.weight) * (100 + rules.growth.Sum(v, "wild:" + KindOf(t), false));
        }

        /// <summary>What it is, whatever its size: seep for seep-4.</summary>
        private static string KindOf(ThingDef t) {
            int cut = t.id.IndexOf('-');
            return cut < 0 ? t.id : t.id.Substring(0, cut);
        }

        private int There(Village v, string group) {
            int n = 0;
            foreach (Village.Thing t in v.things) {
                n += content.Thing(t.kind).group == group ? 1 : 0;
            }
            return n;
        }

        private long Pause(Village v, WildDef g) {
            int age = g.id == GAME && rules.goods.Sum(v, GAME) > 0 ? Math.Min(BLESSED, rules.Era(v)) : rules.Era(v);
            long ms = (g.every[age - 1] + (g.spread > 0 ? Draw(v, g.spread) : 0)) * 1000L;
            ThingDef only = null; // where a group has a single kind just now, that one comes sooner, instead of more often than the others
            int kinds = 0;
            foreach (ThingDef t in def.things) {
                if (t.group == g.id && t.era <= rules.Era(v) && rules.Era(v) <= t.until) {
                    only = t;
                    kinds++;
                }
            }
            ms = kinds == 1 ? ms * 100 / (100 + rules.growth.Sum(v, "wild:" + KindOf(only), false)) : ms;
            return g.id == GAME ? VillageRules.Portion(ms, 100 - Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, GAME, false))) : ms;
        }

        /// <summary>Starts the clock of every group that has room and none running.</summary>
        internal void Wake(Village v, long at) {
            if (v.wildSeed == 0) {
                if (v.luck == 0) {
                    return; // a device waits until the server has thought of a number
                }
                v.wildSeed = rules.growth.Roll(v, 1_000_000_007) + 1;
                foreach (Village.Building b in v.buildings) { // as if somebody had looked from the beginning
                    at = content.Building(b.type).category == "core" ? Math.Min(at, b.since) : at;
                }
            }
            foreach (WildDef g in def.groups) {
                bool room = There(v, g.id) < Most(v, g);
                if (!room) {
                    v.comesAt.Remove(g.id);
                } else if (!v.comesAt.ContainsKey(g.id)) {
                    v.comesAt[g.id] = at + Pause(v, g);
                }
            }
        }

        /// <summary>When the next thing on the land or on the roads happens.</summary>
        internal long Next(Village v) {
            long next = v.paving == null ? long.MaxValue : v.paving.endsAt;
            foreach (Village.Thing t in v.things) {
                next = t.errand == null ? next : Math.Min(next, t.errand.endsAt);
            }
            foreach (Village.Building b in v.buildings) {
                next = b.errand == null ? next : Math.Min(next, b.errand.endsAt);
            }
            if (v.wildSeed != 0) {
                foreach (long comes in v.comesAt.Values) {
                    next = Math.Min(next, comes);
                }
            }
            return next;
        }

        internal void Finish(Village v, long at) {
            if (v.paving != null && v.paving.endsAt <= at) {
                Book(v, at);
                v.paving = null;
                v.paved++;
                foreach (Village.Building b in v.buildings) {
                    b.level = b.type == ROAD ? v.paved : b.level;
                }
                v.stats["level:" + ROAD] = (long)v.paved;
            }
            foreach (Village.Building b in v.buildings) {
                if (b.errand != null && b.errand.endsAt <= at) {
                    Bring(v, content.Thing(b.type), b.errand, false);
                    b.since = b.errand.endsAt;
                    b.errand = null;
                }
            }
            List<Village.Thing> gone = new();
            foreach (Village.Thing t in v.things) {
                if (t.errand != null && t.errand.endsAt <= at) {
                    Bring(v, content.Thing(t.kind), t.errand, t.left <= 1);
                    t.errand = null;
                    t.left--;
                    if (t.left <= 0) {
                        gone.Add(t);
                    }
                }
            }
            foreach (Village.Thing t in gone) {
                v.things.Remove(t);
                Startle(v, content.Thing(t.kind));
            }
            foreach (WildDef g in def.groups) {
                if (v.wildSeed != 0 && v.comesAt.Or(g.id, long.MaxValue) <= at) {
                    v.comesAt.Remove(g.id);
                    if (There(v, g.id) < Most(v, g)) {
                        Come(v, g);
                    }
                }
            }
            Wake(v, at);
        }

        /// <summary>Whoever clears trees and rocks may find an animal behind them, even if there are enough already.</summary>
        private void Startle(Village v, ThingDef cleared) {
            int chance = Cleared(cleared) && v.wildSeed != 0 ? rules.growth.Sum(v, "flush", false) : 0;
            if (chance > 0 && Draw(v, 100) < chance) {
                foreach (WildDef g in def.groups) {
                    if (g.id == GAME) {
                        Come(v, g);
                    }
                }
            }
        }

        /// <summary>One of this group, on some free tile.</summary>
        private void Come(Village v, WildDef g) {
            int era = rules.Era(v);
            int all = 0;
            foreach (ThingDef t in def.things) {
                all += t.group == g.id && t.era <= era && era <= t.until ? Lots(v, t) : 0;
            }
            List<int> open = OpenTiles(v);
            if (all == 0 || open.Count == 0) {
                return;
            }
            int lot = Draw(v, all);
            foreach (ThingDef t in def.things) {
                if (t.group == g.id && t.era <= era && era <= t.until) {
                    lot -= Lots(v, t);
                    if (lot < 0) {
                        Put(v, t, open[Draw(v, open.Count)]);
                        return;
                    }
                }
            }
        }

        private void Put(Village v, ThingDef t, int tile) {
            Village.Thing fresh = new Village.Thing();
            fresh.id = v.nextId++;
            fresh.kind = t.id;
            fresh.left = t.uses;
            fresh.x = tile % content.rules.gridSize;
            fresh.y = tile / content.rules.gridSize;
            v.things.Add(fresh);
        }

        /// <summary>The town has got one more piece of land: whatever has always lain there comes to light. What finds no place on it lies next to it.</summary>
        internal void Uncover(Village v, int plot, long at) {
            int nth = v.land.Count - content.rules.startLand.Count;
            if (nth < 1 || nth > def.pieces.Count || v.wildSeed == 0) {
                return;
            }
            Tally piece = def.pieces[nth - 1];
            foreach (KeyValuePair<string, int> e in piece) {
                BuildingDef house = content.Building(e.Key);
                for (int i = 0; house != null && i < e.Value; i++) {
                    int spot = Corner(v, house.size, plot);
                    if (spot >= 0) {
                        Village.Building b = new Village.Building();
                        b.id = v.nextId++;
                        b.type = house.id;
                        b.level = 1;
                        b.x = spot % content.rules.gridSize;
                        b.y = spot / content.rules.gridSize;
                        b.since = at - content.Thing(house.id).rest[rules.Era(v) - 1] * 1000L; // there is something in it from the first moment
                        v.buildings.Add(b);
                    }
                }
            }
            List<int> here = new();
            List<int> there = new();
            foreach (int tile in OpenTiles(v)) {
                bool on = rules.PlotAt(tile % content.rules.gridSize, tile / content.rules.gridSize) == plot;
                (on ? here : there).Add(tile);
            }
            foreach (KeyValuePair<string, int> e in piece) {
                ThingDef t = content.Building(e.Key) != null ? null : content.Thing(e.Key);
                for (int i = 0; t != null && i < e.Value; i++) {
                    bool outside = here.Count == 0;
                    List<int> open = outside ? there : here;
                    if (open.Count == 0) {
                        return;
                    }
                    int tile = open[Draw(v, open.Count)];
                    Put(v, t, tile);
                    List<int> rest = new();
                    foreach (int other in open) {
                        if (other != tile) {
                            rest.Add(other);
                        }
                    }
                    if (outside) {
                        there = rest;
                    } else {
                        here = rest;
                    }
                }
            }
        }

        /// <summary>Where a building of this size has room on that piece of land: its first tile, -1 if there is none.</summary>
        private int Corner(Village v, int size, int plot) {
            int across = content.rules.gridSize;
            bool[] open = new bool[across * across];
            foreach (int tile in OpenTiles(v)) {
                open[tile] = rules.PlotAt(tile % across, tile / across) == plot;
            }
            for (int tile = 0; tile < open.Length; tile++) {
                bool fits = tile % across + size <= across && tile / across + size <= across;
                for (int i = 0; fits && i < size * size; i++) {
                    fits = open[tile + i / size * across + i % size];
                }
                if (fits) {
                    return tile;
                }
            }
            return -1;
        }

        /// <summary>The tiles of the town's land on which nothing stands.</summary>
        internal List<int> OpenTiles(Village v) {
            int across = content.rules.gridSize;
            bool[] taken = new bool[across * across];
            foreach (Village.Building b in v.buildings) {
                BuildingDef d = content.Building(b.type);
                for (int i = 0; i < d.size * d.size; i++) {
                    taken[(b.y + i / d.size) * across + b.x + i % d.size] = true;
                }
            }
            foreach (Village.Thing t in v.things) {
                taken[t.y * across + t.x] = true;
            }
            List<int> open = new();
            for (int i = 0; i < taken.Length; i++) {
                if (!taken[i] && v.land.Contains(rules.PlotAt(i % across, i / across))) {
                    open.Add(i);
                }
            }
            return open;
        }

        /// <summary>Whatever would stand under a building now goes to the nearest free tile.</summary>
        public void MakeRoom(Village v) {
            List<int> open = null;
            foreach (Village.Thing t in v.things) {
                bool under = false;
                foreach (Village.Building b in v.buildings) {
                    int size = content.Building(b.type).size;
                    under = under || t.x >= b.x && t.y >= b.y && t.x < b.x + size && t.y < b.y + size;
                }
                if (!under) {
                    continue;
                }
                if (open == null) {
                    open = OpenTiles(v);
                }
                int best = -1;
                int nearest = int.MaxValue;
                foreach (int tile in open) {
                    int dx = tile % content.rules.gridSize - t.x;
                    int dy = tile / content.rules.gridSize - t.y;
                    if (dx * dx + dy * dy < nearest) {
                        nearest = dx * dx + dy * dy;
                        best = tile;
                    }
                }
                if (best >= 0) {
                    t.x = best % content.rules.gridSize;
                    t.y = best / content.rules.gridSize;
                    List<int> rest = new();
                    foreach (int tile in open) {
                        if (tile != best) {
                            rest.Add(tile);
                        }
                    }
                    open = rest;
                }
            }
        }

        // ------------------------------------------------------------------ errands

        /// <summary>What it brings in food, gold or oil.</summary>
        public long Gain(Village v, ThingDef t) {
            if (t.pays == "") {
                return 0;
            }
            int more = rules.growth.Sum(v, "yield:" + t.id, false);
            if (t.group == "" || Hunted(t)) {
                more += rules.growth.Sum(v, "harvest", false) + rules.growth.Sum(v, t.group == "" ? "yield:gather" : "yield:game", false);
            }
            return VillageRules.Portion(t.amounts[In(v, t.amounts.Count)], content.Common(t.pays) ? 100 + more : 100);
        }

        /// <summary>A list has a value for every age, or one for all of them.</summary>
        private int In(Village v, int size) {
            return Math.Min(rules.Era(v), size) - 1;
        }

        /// <summary>How long somebody is away for it.</summary>
        public long ErrandMs(Village v, ThingDef t) {
            string kind = t.group == "" ? "time:gather" : Hunted(t) ? "time:hunt" : "";
            int off = kind == "" ? 0 : Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, kind, false));
            int era = rules.Era(v);
            return VillageRules.Portion((era <= t.soon.Count ? t.soon[era - 1] : t.seconds) * 1000L, 100 - off);
        }

        /// <summary>How much of it is owed to a blessing.</summary>
        private long Blessed(Village v, ThingDef t) {
            bool helps = t.group == "" || Hunted(t);
            return helps ? VillageRules.Portion(t.amounts[In(v, t.amounts.Count)], rules.goods.Sum(v, "harvest")) : 0;
        }

        public Bag Price(Village v, ThingDef t) {
            Bag price = new();
            int off = t.fee.Count == 0 ? 0 : Math.Min(Growth.MOST_OFF, rules.growth.Sum(v, "cost:clear", false));
            foreach (KeyValuePair<string, long> e in t.fee) {
                price[e.Key] = Math.Max(1, VillageRules.Portion(e.Value, 100 - off));
            }
            return price;
        }

        /// <summary>Everything this visit brings for certain: a trade good that may come along is not in it. last: nothing of it is left afterwards.</summary>
        public Bag Brings(Village v, ThingDef t, bool last) {
            Bag all = new();
            long gain = Gain(v, t);
            if (gain > 0) {
                all[t.pays] = gain;
            }
            if (t.crowns > 0) {
                all.Plus(Goods.CROWNS, t.crowns);
            }
            if (last) {
                foreach (KeyValuePair<string, long> e in t.sells) {
                    all.Plus(e.Key, e.Value);
                }
            }
            return all;
        }

        /// <summary>Room that its armies take in the Mercenary Camp.</summary>
        public int ArmyRoom(ThingDef t) {
            return t.armies == 0 ? 0 : t.armies * content.Tactic(t.army).space;
        }

        /// <summary>When a Fruit Tree or a Gold Mine can be visited again.</summary>
        public long RipeAt(Village v, Village.Building b) {
            return b.since + content.Thing(b.type).rest[rules.Era(v) - 1] * 1000L;
        }

        /// <summary>How often in a thousand visits a trade good comes along in this town.</summary>
        public int Chance(Village v, ThingDef t) {
            return t.good == "" ? 0 : t.chance[In(v, t.chance.Count)] * 10 + rules.growth.Tenths(v, "luck:" + t.good, false);
        }

        /// <summary>building is a Fruit Tree or a Gold Mine, or x the number of a thing on the land. A Supply Drop is opened at once.</summary>
        internal string Work(Village v, PlayerAction a, long now) {
            Village.Building b = a.building > 0 ? v.At(a.building) : null;
            Village.Thing t = a.building > 0 ? null : v.Lying(a.x);
            ThingDef d = b != null ? content.Thing(b.type) : t != null ? content.Thing(t.kind) : null;
            if (d == null) {
                return a.building > 0 && b != null ? VillageRules.BAD_REQUEST : VillageRules.NOTHING_THERE;
            }
            if (d.id == Emissary.DROP) {
                return rules.emissary.Open(v, t, now);
            }
            if (b != null ? b.errand != null : t.errand != null) {
                return VillageRules.BUSY;
            }
            if (b != null && (b.level == 0 || RipeAt(v, b) > now)) {
                return VillageRules.NOT_DONE;
            }
            if (content.Common(d.pays) && v.Amount(d.pays) >= rules.Storage(v, d.pays)) {
                return VillageRules.STORAGE_FULL;
            }
            if (d.armies > 0 && rules.FacilityLevel(v, CAMP) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (d.armies > 0 && rules.UsedCapacity(v, CAMP) + ArmyRoom(d) > rules.Capacity(v, CAMP)) {
                return VillageRules.CAPACITY;
            }
            if (rules.BusyCitizens(v) + d.workers > rules.Citizens(v)) {
                return VillageRules.NO_CITIZEN;
            }
            string gate = rules.Pay(v, Price(v, d), 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            Village.Errand e = new Village.Errand();
            e.startedAt = now;
            e.endsAt = now + ErrandMs(v, d);
            int chance = Chance(v, d);
            if (d.goods > 0) {
                e.good = rules.goods.AnyGood(v, false);
            } else if (chance >= 1000 || chance > 0 && v.luck != 0 && rules.growth.Roll(v, 1000) < chance) {
                e.good = d.good;
            }
            if (b != null) {
                b.errand = e;
            } else {
                t.errand = e;
            }
            if (d.seconds == 0) { // nobody has to go there
                rules.Settle(v, now);
            }
            return VillageRules.OK;
        }

        private void Bring(Village v, ThingDef t, Village.Errand e, bool last) {
            foreach (KeyValuePair<string, long> got in Brings(v, t, last)) {
                rules.Stock(v, got.Key, got.Value);
                v.Count("got:" + got.Key, content.Common(got.Key) ? got.Value : 0);
            }
            v.Count("blessed:harvest", content.Common(t.pays) ? Blessed(v, t) : 0);
            if (e.good != "") {
                int more = t.goods > 0 ? 0 : t.more[In(v, t.more.Count)] - t.least[In(v, t.least.Count)];
                long count = t.goods > 0 ? t.goods : t.least[In(v, t.least.Count)] + (more > 0 ? Draw(v, more + 1) : 0);
                v.resources.Plus(e.good, count);
            }
            if (t.armies > 0) {
                v.stock.Plus(t.army, t.armies);
            }
            string what = Hunted(t) ? "hunted" : Cleared(t) ? "cleared" : t.group == "" ? "gathered" : "found";
            v.Count(what, 1);
            v.Count(what + ":" + t.id, Hunted(t) || t.group == "" ? 1 : 0); // some quests ask for one kind of game, or for trees and not for mines
            v.Count("cleared", t.id.StartsWith(RUINS) ? 1 : 0); // they cost nothing, but they are in the way as well
        }

        // ------------------------------------------------------------------ roads

        /// <summary>What hangs together with the Town Center.</summary>
        public sealed class Paths {
            /// <summary>Tiles, row by row over the ground.</summary>
            public SortedSet<int> roads = new();
            /// <summary>The buildings on them.</summary>
            public SortedSet<int> buildings = new();
        }

        /// <summary>Roads lead on from edge to edge, beginning at the Town Center itself. A building is on the road if it touches it with an edge.</summary>
        public Paths Network(Village v) {
            List<Content.PlacedDef> there = new();
            foreach (Village.Building b in v.buildings) {
                Content.PlacedDef p = new Content.PlacedDef();
                p.type = b.type;
                p.x = b.x;
                p.y = b.y;
                there.Add(p);
            }
            Paths found = Network(there);
            Paths n = new Paths();
            n.roads = found.roads;
            foreach (int i in found.buildings) {
                n.buildings.Add(v.buildings[i].id);
            }
            return n;
        }

        /// <summary>How many more hitpoints the Town Center has because of the roads that lead to it, in a town that is laid out like this.</summary>
        public int Sheltered(List<Content.PlacedDef> layout) {
            int paved = 0;
            foreach (Content.PlacedDef p in layout) {
                paved = p.type == ROAD ? Math.Max(paved, p.level) : paved;
            }
            return paved == 0 ? 0 : Network(layout).buildings.Count * def.roads.health[Math.Min(paved, def.roads.health.Count) - 1];
        }

        /// <summary>The same for buildings that belong to nobody yet: here they are counted by their place in the list.</summary>
        public Paths Network(List<Content.PlacedDef> there) {
            int across = content.rules.gridSize;
            bool[] road = new bool[across * across];
            Content.PlacedDef core = null;
            foreach (Content.PlacedDef b in there) {
                if (b.type == ROAD) {
                    road[b.y * across + b.x] = true;
                } else if (content.Building(b.type).category == "core") {
                    core = b;
                }
            }
            Paths n = new Paths();
            List<int> open = new();
            if (core != null) {
                foreach (int tile in Around(core)) {
                    if (road[tile] && n.roads.Add(tile)) {
                        open.Add(tile);
                    }
                }
            }
            for (int i = 0; i < open.Count; i++) {
                int tile = open[i];
                int[] beside = {tile - 1, tile + 1, tile - across, tile + across}; // the margin has no roads, so none of these is on another row
                foreach (int next in beside) {
                    if (road[next] && n.roads.Add(next)) {
                        open.Add(next);
                    }
                }
            }
            for (int i = 0; i < there.Count; i++) {
                Content.PlacedDef b = there[i];
                BuildingDef d = content.Building(b.type);
                if (d.Is("wall") || d.Is("trap") || d.Is(YARD) || d.category == "core" || n.roads.Count == 0) {
                    continue;
                }
                foreach (int tile in Around(b)) {
                    if (n.roads.Contains(tile)) {
                        n.buildings.Add(i);
                        break;
                    }
                }
            }
            return n;
        }

        /// <summary>The tiles that touch a building with an edge.</summary>
        private List<int> Around(Content.PlacedDef b) {
            int across = content.rules.gridSize;
            int size = content.Building(b.type).size;
            List<int> tiles = new();
            for (int i = 0; i < size; i++) {
                Touch(tiles, across, b.x + i, b.y - 1);
                Touch(tiles, across, b.x + i, b.y + size);
                Touch(tiles, across, b.x - 1, b.y + i);
                Touch(tiles, across, b.x + size, b.y + i);
            }
            return tiles;
        }

        private static void Touch(List<int> tiles, int across, int x, int y) {
            if (x >= 0 && y >= 0 && x < across && y < across) {
                tiles.Add(y * across + x);
            }
        }

        /// <summary>So many percent of what a lonely road brings: the more buildings lie on it, the more.</summary>
        private int Busyness(Village v, Paths n) {
            return 100 + def.roads.each * n.buildings.Count + rules.growth.Sum(v, "toll", false) + content.alliances.Perk(v.allianceLevel, "toll");
        }

        /// <summary>Gold in an hour, on roads of this level.</summary>
        public long TollRate(Village v, Paths n, int paved) {
            return VillageRules.Portion(n.roads.Count * def.roads.toll[paved - 1], Busyness(v, n));
        }

        /// <summary>As much gold as can lie on roads of this level.</summary>
        public long TollMost(Village v, Paths n, int paved) {
            return n.roads.Count * VillageRules.Portion(def.roads.most[paved - 1], Busyness(v, n));
        }

        /// <summary>What the travelers have left so far. Nobody pays while the roads are being paved.</summary>
        public long Tolls(Village v, Paths n, long now) {
            if (v.paving != null) {
                return v.toll;
            }
            long rate = TollRate(v, n, v.paved);
            long grown = Math.Min(TollMost(v, n, v.paved), v.toll + Math.Max(0, now - v.tollSince) * rate / HOUR_MS);
            return Math.Max(v.toll, grown);
        }

        /// <summary>Counts the toll before something changes that it depends on.</summary>
        internal void Book(Village v, long now) {
            v.toll = Tolls(v, Network(v), now);
            v.tollSince = now;
        }

        /// <summary>At least one coin for each piece of road, or nobody goes to fetch it.</summary>
        internal string Collect(Village v, long now) {
            Paths n = Network(v);
            long ready = Tolls(v, n, now);
            if (ready == 0 || ready < n.roads.Count) {
                return VillageRules.NOTHING_THERE;
            }
            long taken = rules.Grant(v, "gold", ready);
            if (taken == 0) {
                return VillageRules.STORAGE_FULL;
            }
            v.toll = ready - taken;
            v.tollSince = now;
            v.Count("tolls", 1);
            v.Count("got:gold", taken);
            return VillageRules.OK;
        }

        private int Owned(Village v, string type) {
            int n = 0;
            foreach (Village.Building b in v.buildings) {
                n += b.type == type ? 1 : 0;
            }
            return n;
        }

        /// <summary>What one more of these costs: some get dearer with every one the town has.</summary>
        public Bag PlacePrice(Village v, BuildingDef d) {
            return rules.CheaperBuilding(v, d, Listed(v, d));
        }

        /// <summary>The same for a town to which nothing makes building cheaper.</summary>
        public Bag ListPrice(Village v, BuildingDef d) {
            return Listed(v, d);
        }

        private Bag Listed(Village v, BuildingDef d) {
            List<Bag> steps = def.rising.Get(d.id);
            return steps == null ? d.At(1).cost : steps[Math.Min(Owned(v, d.id), steps.Count - 1)];
        }

        /// <summary>All roads get better together.</summary>
        internal string Pave(Village v, long now) {
            BuildingDef d = content.Building(ROAD);
            if (v.paving != null) {
                return VillageRules.BUSY;
            }
            if (Owned(v, ROAD) == 0) {
                return VillageRules.NOTHING_THERE;
            }
            if (v.paved >= d.levels.Count) {
                return VillageRules.MAX_LEVEL;
            }
            if (d.At(v.paved + 1).era > rules.Era(v)) {
                return VillageRules.ERA_REQUIRED;
            }
            if (rules.BusyCitizens(v) + rules.Workers(v, d, v.paved + 1) > rules.Citizens(v)) {
                return VillageRules.NO_CITIZEN;
            }
            Bag price = rules.BuildPrice(v, d, v.paved + 1);
            string gate = rules.Pay(v, price, 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            Book(v, now);
            v.paving = new Village.Job();
            v.paving.startedAt = now;
            v.paving.endsAt = now + rules.BuildMs(v, d, v.paved + 1);
            v.paving.paid.PutAll(price);
            return VillageRules.OK;
        }

        internal string CancelPaving(Village v, long now) {
            if (v.paving == null) {
                return VillageRules.NOTHING_THERE;
            }
            rules.Regret(v, v.paving.paid, v.paving.startedAt, now);
            v.paving = null;
            v.tollSince = now;
            return VillageRules.OK;
        }
    }
}
