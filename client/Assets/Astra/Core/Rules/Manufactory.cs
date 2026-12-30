// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Manufactory.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>The Manufactory: production slots make materials, assembly slots put components together, and both become munitions. A munition is carried by one kind of
    /// troops or of defensive buildings at a time, each of which has two places. What it gives are kinds of growth like all others, see Growth#tenths: so it
    /// goes into the same plain sum, at home as in a world war.</summary>
    public sealed class Manufactory {
        /// <summary>For Haste: the work on components, with the number of the order.</summary>
        public const string ORDER = "assembly";
        /// <summary>Two places for everybody.</summary>
        public const int PLACES = 2;
        private const int MOST_BOUGHT = 1000;
        private const string MATERIALS_MADE = "got:materials";

        private const long MINUTE_MS = 60_000L;
        /// <summary>From this level on some have learned to make more of a munition.</summary>
        private const int HIGH_LEVEL = 10;
        /// <summary>How far a slot has come is kept in so many parts of a batch while the pace changes.</summary>
        private const long FINE = 1_000_000_000L;

        private readonly Content content;
        private readonly ManufactoryDef def;
        private readonly VillageRules rules;

        internal Manufactory(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.manufactory;
            this.rules = rules;
        }

        /// <summary>Its level, 0 while there is none. It works on while it is being upgraded.</summary>
        public int Level(Village v) {
            return rules.Best(v, Growth.MANUFACTORY);
        }

        /// <summary>One of the numbers that every level has.</summary>
        private int By(List<int> levels, int level) {
            return level == 0 ? 0 : levels[Math.Min(level, levels.Count) - 1];
        }

        // ------------------------------------------------------------------ materials

        public int Slots(Village v) {
            return By(def.production, Level(v));
        }

        public long BatchMs(Village v, MaterialDef m) {
            return m.minutes * MINUTE_MS * 100 / (100 + rules.growth.Sum(v, "rate:materials", false));
        }

        /// <summary>Batches that wait in a slot until it is full.</summary>
        public int Full(Village v, MaterialDef m) {
            return (int)Math.Max(1, VillageRules.Portion(def.holds, 100 + rules.growth.Sum(v, "holds:materials", false)) / def.batch);
        }

        /// <summary>Batches that are finished in this slot.</summary>
        public int Finished(Village v, Village.Line l, long now) {
            MaterialDef m = content.Material(l.material);
            return m == null ? 0 : (int)Math.Min(Full(v, m), Math.Max(0, now - l.since) / BatchMs(v, m));
        }

        /// <summary>For the sign over the building: the material of the slot with the most in it, nothing while there is only little everywhere.</summary>
        public string Ready(Village v, long now) {
            string what = "";
            int most = 0;
            foreach (Village.Line l in v.lines) {
                int there = Finished(v, l, now);
                if (there > most && there * 10 >= Full(v, content.Material(l.material))) {
                    most = there;
                    what = l.material;
                }
            }
            return what;
        }

        /// <summary>When it stands still because it is full.</summary>
        public long FullAt(Village v, Village.Line l) {
            MaterialDef m = content.Material(l.material);
            return m == null ? 0 : l.since + Full(v, m) * BatchMs(v, m);
        }

        /// <summary>x is the slot, target what it shall make, or nothing. What is finished is brought in first; what is half done is lost.</summary>
        internal string Produce(Village v, PlayerAction a, long now) {
            MaterialDef m = content.Material(a.target);
            if (a.x < 0 || a.x >= Slots(v) || m == null && a.target != "") {
                return VillageRules.BAD_REQUEST;
            }
            if (m != null && m.level > Level(v)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            string running = a.x < v.lines.Count ? v.lines[a.x].material : "";
            if (running == a.target) {
                return VillageRules.ALREADY_DONE;
            }
            while (v.lines.Count <= a.x) {
                v.lines.Add(new Village.Line());
            }
            Village.Line l = v.lines[a.x];
            BringIn(v, l, now);
            l.material = a.target;
            l.since = m == null ? 0 : now;
            return VillageRules.OK;
        }

        /// <summary>x is the slot, -1 for all of them.</summary>
        internal string Claim(Village v, PlayerAction a, long now) {
            if (a.x < -1 || a.x >= v.lines.Count) {
                return VillageRules.BAD_REQUEST;
            }
            return BringAll(v, a.x, now);
        }

        internal string BringAll(Village v, int only, long now) {
            long all = 0;
            for (int i = 0; i < v.lines.Count; i++) {
                all += only == -1 || only == i ? BringIn(v, v.lines[i], now) : 0;
            }
            return all == 0 ? VillageRules.NOTHING_THERE : VillageRules.OK;
        }

        private long BringIn(Village v, Village.Line l, long now) {
            int batches = Finished(v, l, now);
            if (batches == 0) {
                return 0;
            }
            long made = rules.Grant(v, l.material, (long)batches * def.batch);
            v.Count(MATERIALS_MADE, made);
            Leave(v, l, 0, now);
            return made;
        }

        /// <summary>So many batches stay in the slot; the one that is being made goes on, unless the slot stood still.</summary>
        private void Leave(Village v, Village.Line l, int batches, long now) {
            MaterialDef m = content.Material(l.material);
            long each = BatchMs(v, m);
            long since = Math.Max(0, now - l.since);
            l.since = now - (since / each >= Full(v, m) ? 0 : since % each) - batches * each;
        }

        /// <summary>How far every slot has come, in parts of a batch: before something changes the pace.</summary>
        internal List<long> Progress(Village v, long now) {
            List<long> done = new();
            foreach (Village.Line l in v.lines) {
                MaterialDef m = content.Material(l.material);
                long part = 0;
                if (m != null) {
                    long each = BatchMs(v, m);
                    part = Math.Min(Full(v, m) * each, Math.Max(0, now - l.since)) * FINE / each;
                }
                done.Add(part);
            }
            return done;
        }

        /// <summary>And after it.</summary>
        internal void Resume(Village v, List<long> done, long now) {
            for (int i = 0; i < v.lines.Count; i++) {
                Village.Line l = v.lines[i];
                MaterialDef m = content.Material(l.material);
                if (m != null) {
                    l.since = now - (done[i] * BatchMs(v, m) + FINE - 1) / FINE;
                }
            }
        }

        /// <summary>target is the material, count how many batches of it.</summary>
        internal string Buy(Village v, PlayerAction a) {
            MaterialDef m = content.Material(a.target);
            if (m == null || a.count < 1 || a.count > MOST_BOUGHT) {
                return VillageRules.BAD_REQUEST;
            }
            if (m.level > Level(v)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            string gate = rules.Pay(v, Haste.Crowns((long)m.crowns * a.count), 1);
            if (gate == VillageRules.OK) {
                rules.Grant(v, m.id, (long)a.count * def.batch);
            }
            return gate;
        }

        /// <summary>Materials are bought in whole batches: the least that covers so much of it. Everything else stays as it is.</summary>
        public long Whole(string what, long amount) {
            return content.Material(what) == null ? amount : (amount + def.batch - 1) / def.batch * def.batch;
        }

        /// <summary>Crowns for so much of a material; -1 while the Manufactory cannot make it, and for everything else.</summary>
        public long CrownsFor(Village v, string what, long amount) {
            MaterialDef m = content.Material(what);
            return m == null || m.level > Level(v) ? -1 : Whole(what, amount) / def.batch * m.crowns;
        }

        // ------------------------------------------------------------------ components

        public int Benches(Village v) {
            return By(def.assembly, Level(v));
        }

        /// <summary>What a batch of them takes.</summary>
        public Bag PartPrice(Village v, ComponentDef c) {
            return rules.Cheaper(c.ingredients, rules.growth.Sum(v, "forge", false));
        }

        /// <summary>target is the component, count how many batches of it.</summary>
        internal string Assemble(Village v, PlayerAction a, long now) {
            ComponentDef c = content.Component(a.target);
            if (c == null || a.count < 1 || a.count > def.orderMost) {
                return VillageRules.BAD_REQUEST;
            }
            if (c.level > Level(v)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (v.assemblies.Count >= Benches(v)) {
                return VillageRules.BUSY;
            }
            Bag price = PartPrice(v, c);
            string gate = rules.Pay(v, price, a.count);
            if (gate != VillageRules.OK) {
                return gate;
            }
            Village.Assembly o = new Village.Assembly();
            o.id = v.nextId++;
            o.part = c.id;
            o.count = a.count;
            o.startedAt = now;
            o.endsAt = now + c.minutes * MINUTE_MS * a.count;
            o.paidEach.PutAll(price);
            v.assemblies.Add(o);
            return VillageRules.OK;
        }

        /// <summary>The order with this number, or null.</summary>
        public static Village.Assembly Order(Village v, int id) {
            foreach (Village.Assembly o in v.assemblies) {
                if (o.id == id) {
                    return o;
                }
            }
            return null;
        }

        /// <summary>building is the number of the order.</summary>
        internal string Cancel(Village v, PlayerAction a) {
            Village.Assembly o = Order(v, a.building);
            if (o == null) {
                return VillageRules.NOTHING_THERE;
            }
            rules.Refund(v, o.paidEach, o.count);
            v.assemblies.Remove(o);
            return VillageRules.OK;
        }

        /// <summary>Batches of components that are finished by now come in one after the other. The order goes on with the others.</summary>
        internal void Settle(Village v, long now) {
            List<Village.Assembly> all = new(v.assemblies);
            foreach (Village.Assembly o in all) {
                long each = content.Component(o.part).minutes * MINUTE_MS;
                int waiting = o.endsAt <= now ? 0 : (int)Math.Min(o.count, (o.endsAt - now + each - 1) / each);
                int done = o.count - waiting;
                if (done == 0) {
                    continue;
                }
                v.Count("assembled", rules.Grant(v, o.part, (long)done * def.batch));
                o.count = waiting;
                o.startedAt = o.endsAt - waiting * each;
                if (waiting == 0) {
                    v.assemblies.Remove(o);
                }
            }
        }

        // ------------------------------------------------------------------ munitions

        /// <summary>The last level this Manufactory can give a munition, 0 if it does not know how to make it.</summary>
        public int Most(Village v, MunitionDef m) {
            return m.level > Level(v) ? 0 : m.recipes.Count;
        }

        /// <summary>What stands in the way of this level, OK if nothing does. Materials are another matter.</summary>
        public string StepGate(Village v, MunitionDef m, int next) {
            return next > m.recipes.Count ? VillageRules.MAX_LEVEL : next > Most(v, m) ? VillageRules.FACILITY_REQUIRED : VillageRules.OK;
        }

        /// <summary>target is the munition, if it shall be a new one; building is the piece that gets its next level.</summary>
        internal string Forge(Village v, PlayerAction a) {
            Village.Piece p = v.Munition(a.building);
            MunitionDef m = content.Munition(p == null ? a.target : p.kind);
            if (m == null || p == null && a.building != 0) {
                return VillageRules.BAD_REQUEST;
            }
            int next = p == null ? 1 : p.level + 1;
            string gate = StepGate(v, m, next);
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (p == null && v.pieces.Count >= def.piecesMost) {
                return VillageRules.LIMIT_REACHED;
            }
            gate = rules.Pay(v, m.recipes[next - 1], 1);
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (p == null) {
                p = new Village.Piece();
                p.id = v.nextId++;
                p.kind = m.id;
                v.pieces.Add(p);
            }
            p.level = next;
            v.Count("forged", 1);
            if (v.tracked == m.id && v.trackedPiece == a.building) {
                Untrack(v);
            }
            return VillageRules.OK;
        }

        private static void Untrack(Village v) {
            v.tracked = "";
            v.trackedPiece = 0;
        }

        /// <summary>target is the munition somebody works towards, or nothing; building the piece that shall have its next level, 0 for a new one.</summary>
        internal string Track(Village v, PlayerAction a) {
            if (a.target == "") {
                Untrack(v);
                return VillageRules.OK;
            }
            Village.Piece p = v.Munition(a.building);
            MunitionDef m = content.Munition(a.target);
            if (m == null || p == null && a.building != 0 || p != null && p.kind != m.id) {
                return VillageRules.BAD_REQUEST;
            }
            if (p != null && p.level >= m.recipes.Count) {
                return VillageRules.MAX_LEVEL;
            }
            v.tracked = m.id;
            v.trackedPiece = a.building;
            return VillageRules.OK;
        }

        /// <summary>What is worked towards takes, null for nothing.</summary>
        public Bag Goal(Village v) {
            MunitionDef m = content.Munition(v.tracked);
            Village.Piece p = v.Munition(v.trackedPiece);
            return m == null ? null : m.recipes[p == null ? 0 : p.level];
        }

        /// <summary>What comes back out of a munition: part of all materials that went into it, those of its components among them.</summary>
        public Bag Salvage(Village.Piece p) {
            Bag back = new();
            MunitionDef m = content.Munition(p.kind);
            for (int i = 0; i < p.level; i++) {
                foreach (KeyValuePair<string, long> e in m.recipes[i]) {
                    ComponentDef c = content.Component(e.Key);
                    if (c == null) {
                        back.Plus(e.Key, e.Value);
                    } else {
                        foreach (KeyValuePair<string, long> one in c.ingredients) {
                            back.Plus(one.Key, one.Value * e.Value / def.batch);
                        }
                    }
                }
            }
            foreach (string what in new List<string>(back.Keys)) {
                if (content.Material(what).rare) {
                    back.Remove(what);
                } else {
                    back[what] = VillageRules.Portion(back.Get(what), def.salvage);
                }
            }
            return back;
        }

        /// <summary>building is the piece. It is gone then.</summary>
        internal string Melt(Village v, PlayerAction a) {
            Village.Piece p = v.Munition(a.building);
            if (p == null) {
                return VillageRules.BAD_REQUEST;
            }
            rules.Refund(v, Salvage(p), 1);
            v.pieces.Remove(p);
            if (v.trackedPiece == p.id) {
                Untrack(v);
            }
            v.Count("salvaged", 1);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ who carries them

        /// <summary>How many munitions somebody has room for now: none before their age has come. The second place opens with a level of whoever carries them.</summary>
        public int Places(Village v, string who) {
            WearerDef w = content.Wearer(who);
            if (w == null || Level(v) == 0) {
                return 0;
            }
            UnitDef u = content.Unit(w.like);
            if (u != null ? content.Unit(who).era > rules.Era(v) : rules.Allowed(v, content.Building(who)) == 0) {
                return 0;
            }
            return Grade(v, who) >= w.second ? PLACES : 1;
        }

        /// <summary>The level that counts for munitions: that of the troops, or of the best building.</summary>
        public int Grade(Village v, string who) {
            UnitDef u = content.Unit(content.Wearer(who).like);
            return u != null ? v.UnitLevel(u.id) : rules.Best(v, who);
        }

        /// <summary>The level somebody must have to carry this munition, 0 if it never fits.</summary>
        public static int Needs(MunitionDef m, string who) {
            int at = m.fits.IndexOf(who);
            return at < 0 ? 0 : m.fitsFrom[at];
        }

        /// <summary>What is carried in this place, or null.</summary>
        public static Village.Piece Carried(Village v, string who, int place) {
            foreach (Village.Piece p in v.pieces) {
                if (p.on == who && p.place == place) {
                    return p;
                }
            }
            return null;
        }

        /// <summary>How many of the munitions somebody carries are of level 10 or higher.</summary>
        public static int Best(Village v, string who) {
            int n = 0;
            foreach (Village.Piece p in v.pieces) {
                n += p.on == who && p.level >= HIGH_LEVEL ? 1 : 0;
            }
            return n;
        }

        /// <summary>Whether both places are taken.</summary>
        public static bool Laden(Village v, string who) {
            return Carried(v, who, 0) != null && Carried(v, who, 1) != null;
        }

        /// <summary>building is the piece, target who shall carry it, or nobody, and x the place. Whatever was there before is taken off.</summary>
        internal string Wear(Village v, PlayerAction a) {
            Village.Piece p = v.Munition(a.building);
            if (p == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (a.target == "") {
                if (p.on == "") {
                    return VillageRules.NOTHING_THERE;
                }
                Lay(p);
                return VillageRules.OK;
            }
            if (a.x < 0 || a.x >= PLACES || !content.Munition(p.kind).fits.Contains(a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            if (a.x >= Places(v, a.target) || Grade(v, a.target) < Needs(content.Munition(p.kind), a.target)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            Village.Piece beside = Carried(v, a.target, 1 - a.x);
            if (beside != null && beside != p && beside.kind == p.kind) {
                return VillageRules.TWICE;
            }
            Village.Piece before = Carried(v, a.target, a.x);
            if (before != null) {
                Lay(before);
            }
            p.on = a.target;
            p.place = a.x;
            return VillageRules.OK;
        }

        private static void Lay(Village.Piece p) {
            p.on = "";
            p.place = 0;
        }

        /// <summary>What munitions give of this kind, in tenths.</summary>
        internal int Gives(Village v, string kind) {
            if (v.pieces.Count == 0) {
                return 0;
            }
            KindDef k = content.Kind(kind);
            if (k == null || k.worn == "") {
                return 0;
            }
            int total = 0;
            foreach (Village.Piece p in v.pieces) {
                total += p.on == k.worn ? Gives(v, p, k) : 0;
            }
            return total;
        }

        /// <summary>What this one gives of a kind to whoever carries it, in tenths.</summary>
        internal int Gives(Village v, Village.Piece p, KindDef k) {
            WearerDef w = content.Wearer(k.worn);
            int more = 10 * rules.laws.Sum(v, "munitions"); // a point for each of their steps that is about hitpoints, damage or speed
            int total = 0;
            foreach (GainDef g in content.Munition(p.kind).gives) {
                VerbDef verb = content.Verb(g.kind);
                if (g.level > p.level || Content.WordOf(verb, w) != k.word) {
                    continue;
                }
                total += g.tenths + (verb.plain ? more : 0);
            }
            return total;
        }

        // ------------------------------------------------------------------ what attackers take

        /// <summary>What attackers take from its slots when they have destroyed it: what is lost, and what they carry off. A slot forgets as much time as the lost pieces took.</summary>
        public Bag Rob(Village v, Bag won, long now) {
            Bag lost = new();
            foreach (Village.Line l in v.lines) {
                MaterialDef m = content.Material(l.material);
                int gone = Finished(v, l, now) * def.batch * def.lootLost / 100;
                if (gone == 0 || m.rare) {
                    continue;
                }
                lost.Plus(l.material, (long)gone);
                won.Plus(l.material, (long)gone * def.lootWon / def.lootLost);
                long each = BatchMs(v, m);
                l.since = now - (Math.Min(Full(v, m) * each, now - l.since) - gone * each / def.batch);
            }
            return lost;
        }
    }
}
