// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Council.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>The Council Chambers. Councilors come in five qualities, and the better they are, the more of their benefits they have: some for the Primary Chamber, others for
    /// the War Chamber, which counts in a World War instead. Each of them has one duty. Around its head, councilors with the right duties form a
    /// Committee; it follows from who sits in the chamber and is never stored. Three councilors of one quality can be fused into a new one, rare
    /// ones can be exchanged for a while, and everybody who ever came stays in the collection.</summary>
    public sealed class Council {
        public const string HOUSE = "councilchambers";
        /// <summary>So many councilors go into a fusion.</summary>
        public const int FUSE = 3;
        /// <summary>The two ways to recruit that rules speak of: the one that costs nothing, and the one that milestones use.</summary>
        public const string FREE = "standard";
        public const string PAID = "premium";

        private const long HOUR_MS = 3_600_000L;
        private const long DAY_MS = 24 * HOUR_MS;

        private readonly Content content;
        private readonly CouncilDef def;
        private readonly VillageRules rules;

        internal Council(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.council;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ what councilors give

        public List<BoonDef> Benefits(FindDef d, string wing) {
            return wing == Growth.WAR ? d.atWar : d.atHome;
        }

        /// <summary>What it is worth at this quality, in percent. Some have the same for all.</summary>
        public static int Worth(BoonDef b, int quality) {
            return quality == 0 ? 0 : b.amounts[Math.Min(quality, b.amounts.Count) - 1];
        }

        /// <summary>The same with what a law adds to every benefit that is there at this quality.</summary>
        private static int Worth(BoonDef b, int quality, int more) {
            int worth = Worth(b, quality);
            return worth > 0 ? worth + more : 0;
        }

        /// <summary>What a councilor of this quality makes of a benefit in this town.</summary>
        public int WorthIn(Village v, BoonDef b, int quality) {
            return Worth(b, quality, rules.laws.Sum(v, "councilors"));
        }

        private bool SpeaksOf(BoonDef b, string kind) {
            return content.Aid(b.benefit).kinds.Contains(kind);
        }

        /// <summary>What a councilor gives of this kind in that chamber. more is added to each benefit.</summary>
        public int Given(Village.Find f, string kind, string wing, int more) {
            FindDef d = content.Find(f.kind);
            int total = 0;
            if (d != null) {
                foreach (BoonDef b in Benefits(d, wing)) {
                    total += SpeaksOf(b, kind) ? Worth(b, f.rank, more) : 0;
                }
            }
            return total;
        }

        /// <summary>All councilors of one chamber and its Committees. A law adds a point to every benefit of a councilor, but none to what the Committees add.</summary>
        public int Sum(Village v, string kind, string wing) {
            int total = 0;
            int more = rules.laws.Sum(v, "councilors");
            bool anybody = false;
            foreach (Village.Find f in v.finds) {
                if (f.wing == wing && f.house == HOUSE) {
                    total += Given(f, kind, wing, more);
                    anybody = true;
                }
            }
            if (!anybody) {
                return 0;
            }
            foreach (CommitteeDef c in def.committees) {
                total += c.wing == wing ? Adds(v, c, kind) : 0;
            }
            return total;
        }

        // ------------------------------------------------------------------ Committees

        public string DutyOf(Village.Find f) {
            FindDef d = content.Find(f.kind);
            return d == null ? "" : d.duty;
        }

        /// <summary>The councilor of this name in that chamber, or null.</summary>
        public Village.Find Seated(Village v, string wing, string kind) {
            foreach (Village.Find f in v.finds) {
                if (f.wing == wing && f.kind == kind) {
                    return f;
                }
            }
            return null;
        }

        /// <summary>Who takes care of the duty at place, or null. Where more than enough have it, the best ones do. Nobody does it twice, and the head never.</summary>
        public Village.Find Member(Village v, CommitteeDef c, int place) {
            string duty = c.duties[place];
            Village.Find last = null;
            for (int i = 0; i <= place; i++) {
                if (c.duties[i] != duty) {
                    continue;
                }
                Village.Find best = null;
                foreach (Village.Find f in v.finds) {
                    if (f.wing == c.wing && f.house == HOUSE && f.kind != c.head && DutyOf(f) == duty
                            && (last == null || Before(last, f)) && (best == null || Before(f, best))) {
                        best = f;
                    }
                }
                if (best == null) {
                    return null;
                }
                last = best;
            }
            return last;
        }

        private static bool Before(Village.Find a, Village.Find b) {
            return a.rank > b.rank || a.rank == b.rank && a.id < b.id;
        }

        /// <summary>How many of its duties are taken care of; 0 as long as its head sits somewhere else.</summary>
        public int Filled(Village v, CommitteeDef c) {
            if (Seated(v, c.wing, c.head) == null) {
                return 0;
            }
            int n = 0;
            for (int i = 0; i < c.duties.Count; i++) {
                n += Member(v, c, i) == null ? 0 : 1;
            }
            return n;
        }

        /// <summary>The lowest quality among the head and all who take care of a duty.</summary>
        public int Lowest(Village v, CommitteeDef c) {
            Village.Find head = Seated(v, c.wing, c.head);
            int least = head == null ? 0 : head.rank;
            for (int i = 0; i < c.duties.Count; i++) {
                Village.Find f = Member(v, c, i);
                least = f == null ? least : Math.Min(least, f.rank);
            }
            return least;
        }

        /// <summary>What a Committee adds: a bonus for every duty that is taken care of but the last, which brings the capstone.</summary>
        public int Adds(Village v, CommitteeDef c, string kind) {
            bool speaks = SpeaksOf(c.capstone, kind);
            foreach (BoonDef b in c.gives) {
                speaks |= SpeaksOf(b, kind);
            }
            if (!speaks) {
                return 0;
            }
            int done = Filled(v, c);
            int total = 0;
            for (int i = 0; i < done && i < c.gives.Count; i++) {
                total += SpeaksOf(c.gives[i], kind) ? Worth(c.gives[i], 1) : 0;
            }
            return total + (done == c.duties.Count && SpeaksOf(c.capstone, kind) ? Worth(c.capstone, Lowest(v, c)) : 0);
        }

        /// <summary>How many Committees are at work, in both chambers.</summary>
        public int Working(Village v) {
            int n = 0;
            foreach (CommitteeDef c in def.committees) {
                n += Filled(v, c) > 0 ? 1 : 0;
            }
            return n;
        }

        // ------------------------------------------------------------------ seats

        /// <summary>target is the chamber, empty to take somebody out. Nobody sits in the same chamber twice, and nobody leaves it on a War Day.</summary>
        internal string Seat(Village v, PlayerAction a, long now) {
            Village.Find f = v.Treasure(a.building);
            if (!Known(f) || !(a.target == "" || a.target == Growth.HOME || a.target == Growth.WAR)) {
                return VillageRules.BAD_REQUEST;
            }
            if (v.warDay > now && (a.target == Growth.WAR || f.wing == Growth.WAR)) {
                return VillageRules.WAR_DAY;
            }
            if (f.wing == a.target) {
                return VillageRules.ALREADY_DONE;
            }
            if (a.target != "") {
                int taken = 0;
                foreach (Village.Find o in v.finds) {
                    if (o.house == HOUSE && o.wing == a.target) {
                        taken++;
                        if (o.kind == f.kind) {
                            return VillageRules.TWICE;
                        }
                    }
                }
                if (taken >= rules.growth.Seats(v, HOUSE)) {
                    return VillageRules.CAPACITY;
                }
                v.Count("seated", 1);
            }
            rules.Keeping(v, now, () => f.wing = a.target);
            v.Most("committees", Working(v));
            return VillageRules.OK;
        }

        /// <summary>Somebody without a seat goes for good.</summary>
        internal string Dismiss(Village v, PlayerAction a) {
            Village.Find f = v.Treasure(a.building);
            if (!Known(f)) {
                return VillageRules.BAD_REQUEST;
            }
            if (f.wing != "") {
                return VillageRules.BUSY;
            }
            v.finds.Remove(f);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ recruiting, fusion, exchange

        /// <summary>A councilor about whom a device knows already who it is.</summary>
        private static bool Known(Village.Find f) {
            return f != null && f.house == HOUSE && f.kind != "";
        }

        private bool Full(Village v, int more) {
            return rules.growth.InChest(v, HOUSE) + more > rules.growth.Spare(v, HOUSE);
        }

        /// <summary>Somebody by chance, but not this one.</summary>
        private string Somebody(Village v, string but) {
            List<string> names = new();
            foreach (FindDef d in content.growth.finds) {
                if (d.house == HOUSE && d.id != but) {
                    names.Add(d.id);
                }
            }
            return names[rules.growth.Roll(v, names.Count)];
        }

        /// <summary>Somebody of this quality comes. A device learns from the server who it is.</summary>
        private void Arrive(Village v, int quality, long now) {
            Village.Find f = new Village.Find();
            f.id = v.nextId++;
            f.house = HOUSE;
            v.finds.Add(f);
            v.received++;
            if (v.luck != 0) {
                f.kind = Somebody(v, "");
                f.rank = quality;
                f.until = quality >= def.exchangeFrom ? now + def.exchangeHours * HOUR_MS : 0;
                Meet(v, f);
            }
        }

        private void Meet(Village v, Village.Find f) {
            if (!v.met.ContainsKey(f.kind)) {
                v.met[f.kind] = f.rank;
            }
        }

        /// <summary>One of the ways to recruit councilors, null if there is none of this name.</summary>
        public InviteDef Way(string id) {
            foreach (InviteDef r in def.recruits) {
                if (r.id == id) {
                    return r;
                }
            }
            return null;
        }

        /// <summary>How often somebody can still be recruited for nothing. The day begins with the first of them.</summary>
        public int Visits(Village v, long now) {
            return Way(FREE).perDay - (v.nextVisit <= now ? 0 : v.visits);
        }

        /// <summary>What so many councilors cost, in Crowns.</summary>
        public static int RecruitPrice(InviteDef r, int count) {
            return count == 1 ? r.crowns : r.manyCrowns;
        }

        /// <summary>target is the way, count one councilor or, for Crowns, as many as come at once.</summary>
        internal string Invite(Village v, PlayerAction a, long now) {
            InviteDef r = Way(a.target);
            if (r == null || a.count < 1 || a.count != 1 && a.count != r.many) {
                return VillageRules.BAD_REQUEST;
            }
            if (rules.growth.Seats(v, HOUSE) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            bool free = r.perDay > 0;
            if (free && Visits(v, now) <= 0) {
                return VillageRules.NOT_DONE;
            }
            if (Full(v, a.count)) {
                return VillageRules.LIMIT_REACHED;
            }
            string gate = free ? VillageRules.OK : rules.growth.PayIn(v, Goods.CROWNS, RecruitPrice(r, a.count));
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (free) {
                v.visits = v.nextVisit <= now ? 1 : v.visits + 1;
                v.nextVisit = v.nextVisit <= now ? now + DAY_MS : v.nextVisit;
            }
            Come(v, r, a.count, now);
            v.Count("guests", 1);
            return VillageRules.OK;
        }

        /// <summary>Somebody brings a councilor along: an invitation of this way, which costs nothing.</summary>
        internal string Invited(Village v, string how, long now) {
            if (rules.growth.Seats(v, HOUSE) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (Full(v, 1)) {
                return VillageRules.LIMIT_REACHED;
            }
            Come(v, Way(how), 1, now);
            return VillageRules.OK;
        }

        /// <summary>So many councilors, of the qualities that this way to recruit them brings.</summary>
        private void Come(Village v, InviteDef r, int count, long now) {
            for (int i = 0; i < count; i++) {
                Arrive(v, v.luck == 0 ? 0 : rules.growth.Rank(v, r.odds), now);
            }
        }

        /// <summary>building, x and y are three councilors of one quality without a place. They go, and one comes: of the same quality or the next.</summary>
        internal string Fuse(Village v, PlayerAction a, long now) {
            List<Village.Find> gone = new();
            foreach (int id in new int[] {a.building, a.x, a.y}) {
                Village.Find f = v.Treasure(id);
                if (!Known(f) || gone.Contains(f) || gone.Count > 0 && gone[0].rank != f.rank) {
                    return VillageRules.BAD_REQUEST;
                }
                if (f.wing != "") {
                    return VillageRules.BUSY;
                }
                gone.Add(f);
            }
            int quality = gone[0].rank;
            foreach (Village.Find f in gone) {
                v.finds.Remove(f);
            }
            v.fused.Plus("" + quality, 1);
            v.Count("fused", 1);
            bool better = v.luck != 0 && rules.growth.Roll(v, 100) < def.better[quality - 1];
            Arrive(v, better ? quality + 1 : quality, now);
            return VillageRules.OK;
        }

        /// <summary>Fusions of this quality since the last gift.</summary>
        public int Fusions(Village v, int quality) {
            return v.fused.Or("" + quality, 0);
        }

        /// <summary>The quality of the councilor who comes for nothing after many fusions of this one.</summary>
        public int GiftOf(int quality) {
            return Math.Min(quality + 1, content.growth.rankMost);
        }

        /// <summary>x is the quality that has been fused so often.</summary>
        internal string FuseGift(Village v, PlayerAction a, long now) {
            if (Fusions(v, a.x) < def.giftAfter) {
                return VillageRules.NOT_DONE;
            }
            if (Full(v, 1)) {
                return VillageRules.LIMIT_REACHED;
            }
            v.fused.Plus("" + a.x, -def.giftAfter);
            Arrive(v, GiftOf(a.x), now);
            return VillageRules.OK;
        }

        /// <summary>Whether the next exchange is the last one: then there are several to choose from.</summary>
        public bool Chooses(Village.Find f) {
            return f.turns == def.exchangeCrowns.Count - 1;
        }

        /// <summary>Whether somebody else can still come in place of this councilor.</summary>
        public bool Exchangeable(Village.Find f, long now) {
            return Known(f) && f.until > now && f.turns < def.exchangeCrowns.Count;
        }

        /// <summary>Another councilor of the same quality in place of this one. After the last time target is the one who was chosen: that costs nothing more.</summary>
        internal string Exchange(Village v, PlayerAction a, long now) {
            Village.Find f = v.Treasure(a.building);
            if (!Known(f)) {
                return VillageRules.BAD_REQUEST;
            }
            if (a.target != "") {
                return Choose(v, f, a.target);
            }
            if (!Exchangeable(f, now)) {
                return VillageRules.NOTHING_THERE;
            }
            if (f.wing != "") {
                return VillageRules.BUSY;
            }
            bool last = Chooses(f);
            if (last && v.offers.Count > 0 && Known(v.Treasure(v.offerFor))) { // the choice for somebody else comes first
                return VillageRules.BUSY;
            }
            string gate = rules.growth.PayIn(v, Goods.CROWNS, def.exchangeCrowns[f.turns]);
            if (gate != VillageRules.OK) {
                return gate;
            }
            f.turns++;
            if (last) { // a device learns from the server who they are
                v.offerFor = f.id;
                v.offers.Clear();
                while (v.luck != 0 && v.offers.Count < def.exchangeOffers) {
                    string other = Somebody(v, f.kind);
                    if (!v.offers.Contains(other)) {
                        v.offers.Add(other);
                    }
                }
            } else if (v.luck == 0) {
                f.kind = "";
            } else {
                f.kind = Somebody(v, f.kind);
                Meet(v, f);
            }
            return VillageRules.OK;
        }

        /// <summary>One of those who were offered comes in place of this councilor.</summary>
        private string Choose(Village v, Village.Find f, string who) {
            if (v.offerFor != f.id || !v.offers.Contains(who)) {
                return VillageRules.NOTHING_THERE;
            }
            if (f.wing != "") {
                return VillageRules.BUSY;
            }
            f.kind = who;
            v.offerFor = 0;
            v.offers.Clear();
            Meet(v, f);
            return VillageRules.OK;
        }

        // ------------------------------------------------------------------ the collection

        /// <summary>Crowns that wait for councilors who came for the first time.</summary>
        public long Welcomes(Village v) {
            long crowns = 0;
            foreach (KeyValuePair<string, int> e in v.met) {
                crowns += e.Value == 0 ? 0 : def.welcome[e.Value - 1];
            }
            return crowns;
        }

        internal string Welcome(Village v) {
            long crowns = Welcomes(v);
            if (crowns == 0) {
                return VillageRules.NOTHING_THERE;
            }
            foreach (string id in new List<string>(v.met.Keys)) {
                v.met[id] = 0;
            }
            v.resources.Plus(Goods.CROWNS, crowns);
            return VillageRules.OK;
        }

        /// <summary>The next milestone of the collection, or null after the last one.</summary>
        public MilestoneDef Next(Village v) {
            return v.milestones < def.milestones.Count ? def.milestones[v.milestones] : null;
        }

        public bool Reached(Village v) {
            MilestoneDef m = Next(v);
            return m != null && v.received >= m.count;
        }

        internal string Milestone(Village v, long now) {
            if (!Reached(v)) {
                return VillageRules.NOT_DONE;
            }
            MilestoneDef m = Next(v);
            if (m.cards > 0 && Full(v, m.cards)) {
                return VillageRules.LIMIT_REACHED;
            }
            v.milestones++;
            v.cargo.Clear();
            rules.goods.Give(v, m.brings, v.cargo);
            Come(v, Way(PAID), m.cards, now);
            return VillageRules.OK;
        }

        /// <summary>Whether there is something to do in the Council Chambers.</summary>
        public bool Waits(Village v, long now) {
            return rules.growth.Seats(v, HOUSE) > 0 && (Visits(v, now) > 0 && !Full(v, 1) || Reached(v) || Welcomes(v) > 0);
        }
    }
}
