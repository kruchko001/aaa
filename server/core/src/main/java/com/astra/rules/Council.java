package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BoonDef;
import com.astra.content.Content.CommitteeDef;
import com.astra.content.Content.CouncilDef;
import com.astra.content.Content.FindDef;
import com.astra.content.Content.InviteDef;
import com.astra.content.Content.MilestoneDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Council Chambers. Councilors come in five qualities, and the better they are, the more of their benefits they have: some for the Primary Chamber, others for
 * the War Chamber, which counts in a World War instead. Each of them has one duty. Around its head, councilors with the right duties form a
 * Committee; it follows from who sits in the chamber and is never stored. Three councilors of one quality can be fused into a new one, rare
 * ones can be exchanged for a while, and everybody who ever came stays in the collection.
 */
public final class Council {
    public static final String HOUSE = "councilchambers";
    /** So many councilors go into a fusion. */
    public static final int FUSE = 3;
    /** The two ways to recruit that rules speak of: the one that costs nothing, and the one that milestones use. */
    public static final String FREE = "standard";
    public static final String PAID = "premium";

    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final CouncilDef def;
    private final VillageRules rules;

    Council(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.council;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ what councilors give

    public List<BoonDef> benefits(FindDef d, String wing) {
        return wing.equals(Growth.WAR) ? d.atWar : d.atHome;
    }

    /** What it is worth at this quality, in percent. Some have the same for all. */
    public static int worth(BoonDef b, int quality) {
        return quality == 0 ? 0 : b.amounts.get(Math.min(quality, b.amounts.size()) - 1);
    }

    /** The same with what a law adds to every benefit that is there at this quality. */
    private static int worth(BoonDef b, int quality, int more) {
        int worth = worth(b, quality);
        return worth > 0 ? worth + more : 0;
    }

    /** What a councilor of this quality makes of a benefit in this town. */
    public int worthIn(Village v, BoonDef b, int quality) {
        return worth(b, quality, rules.laws.sum(v, "councilors"));
    }

    private boolean speaksOf(BoonDef b, String kind) {
        return content.aid(b.benefit).kinds.contains(kind);
    }

    /** What a councilor gives of this kind in that chamber. {@code more} is added to each benefit. */
    public int given(Village.Find f, String kind, String wing, int more) {
        FindDef d = content.find(f.kind);
        int total = 0;
        if (d != null) {
            for (BoonDef b : benefits(d, wing)) {
                total += speaksOf(b, kind) ? worth(b, f.rank, more) : 0;
            }
        }
        return total;
    }

    /** All councilors of one chamber and its Committees. A law adds a point to every benefit of a councilor, but none to what the Committees add. */
    public int sum(Village v, String kind, String wing) {
        int total = 0;
        int more = rules.laws.sum(v, "councilors");
        boolean anybody = false;
        for (Village.Find f : v.finds) {
            if (f.wing.equals(wing) && f.house.equals(HOUSE)) {
                total += given(f, kind, wing, more);
                anybody = true;
            }
        }
        if (!anybody) {
            return 0;
        }
        for (CommitteeDef c : def.committees) {
            total += c.wing.equals(wing) ? adds(v, c, kind) : 0;
        }
        return total;
    }

    // ------------------------------------------------------------------ Committees

    public String dutyOf(Village.Find f) {
        FindDef d = content.find(f.kind);
        return d == null ? "" : d.duty;
    }

    /** The councilor of this name in that chamber, or null. */
    public Village.Find seated(Village v, String wing, String kind) {
        for (Village.Find f : v.finds) {
            if (f.wing.equals(wing) && f.kind.equals(kind)) {
                return f;
            }
        }
        return null;
    }

    /** Who takes care of the duty at {@code place}, or null. Where more than enough have it, the best ones do. Nobody does it twice, and the head never. */
    public Village.Find member(Village v, CommitteeDef c, int place) {
        String duty = c.duties.get(place);
        Village.Find last = null;
        for (int i = 0; i <= place; i++) {
            if (!c.duties.get(i).equals(duty)) {
                continue;
            }
            Village.Find best = null;
            for (Village.Find f : v.finds) {
                if (f.wing.equals(c.wing) && f.house.equals(HOUSE) && !f.kind.equals(c.head) && dutyOf(f).equals(duty)
                        && (last == null || before(last, f)) && (best == null || before(f, best))) {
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

    private static boolean before(Village.Find a, Village.Find b) {
        return a.rank > b.rank || a.rank == b.rank && a.id < b.id;
    }

    /** How many of its duties are taken care of; 0 as long as its head sits somewhere else. */
    public int filled(Village v, CommitteeDef c) {
        if (seated(v, c.wing, c.head) == null) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < c.duties.size(); i++) {
            n += member(v, c, i) == null ? 0 : 1;
        }
        return n;
    }

    /** The lowest quality among the head and all who take care of a duty. */
    public int lowest(Village v, CommitteeDef c) {
        Village.Find head = seated(v, c.wing, c.head);
        int least = head == null ? 0 : head.rank;
        for (int i = 0; i < c.duties.size(); i++) {
            Village.Find f = member(v, c, i);
            least = f == null ? least : Math.min(least, f.rank);
        }
        return least;
    }

    /** What a Committee adds: a bonus for every duty that is taken care of but the last, which brings the capstone. */
    public int adds(Village v, CommitteeDef c, String kind) {
        boolean speaks = speaksOf(c.capstone, kind);
        for (BoonDef b : c.gives) {
            speaks |= speaksOf(b, kind);
        }
        if (!speaks) {
            return 0;
        }
        int done = filled(v, c);
        int total = 0;
        for (int i = 0; i < done && i < c.gives.size(); i++) {
            total += speaksOf(c.gives.get(i), kind) ? worth(c.gives.get(i), 1) : 0;
        }
        return total + (done == c.duties.size() && speaksOf(c.capstone, kind) ? worth(c.capstone, lowest(v, c)) : 0);
    }

    /** How many Committees are at work, in both chambers. */
    public int working(Village v) {
        int n = 0;
        for (CommitteeDef c : def.committees) {
            n += filled(v, c) > 0 ? 1 : 0;
        }
        return n;
    }

    // ------------------------------------------------------------------ seats

    /** {@code target} is the chamber, empty to take somebody out. Nobody sits in the same chamber twice, and nobody leaves it on a War Day. */
    String seat(Village v, Action a, long now) {
        Village.Find f = v.treasure(a.building);
        if (!known(f) || !(a.target.isEmpty() || a.target.equals(Growth.HOME) || a.target.equals(Growth.WAR))) {
            return VillageRules.BAD_REQUEST;
        }
        if (v.warDay > now && (a.target.equals(Growth.WAR) || f.wing.equals(Growth.WAR))) {
            return VillageRules.WAR_DAY;
        }
        if (f.wing.equals(a.target)) {
            return VillageRules.ALREADY_DONE;
        }
        if (!a.target.isEmpty()) {
            int taken = 0;
            for (Village.Find o : v.finds) {
                if (o.house.equals(HOUSE) && o.wing.equals(a.target)) {
                    taken++;
                    if (o.kind.equals(f.kind)) {
                        return VillageRules.TWICE;
                    }
                }
            }
            if (taken >= rules.growth.seats(v, HOUSE)) {
                return VillageRules.CAPACITY;
            }
            v.count("seated", 1);
        }
        rules.keeping(v, now, () -> f.wing = a.target);
        v.most("committees", working(v));
        return VillageRules.OK;
    }

    /** Somebody without a seat goes for good. */
    String dismiss(Village v, Action a) {
        Village.Find f = v.treasure(a.building);
        if (!known(f)) {
            return VillageRules.BAD_REQUEST;
        }
        if (!f.wing.isEmpty()) {
            return VillageRules.BUSY;
        }
        v.finds.remove(f);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ recruiting, fusion, exchange

    /** A councilor about whom a device knows already who it is. */
    private static boolean known(Village.Find f) {
        return f != null && f.house.equals(HOUSE) && !f.kind.isEmpty();
    }

    private boolean full(Village v, int more) {
        return rules.growth.inChest(v, HOUSE) + more > rules.growth.spare(v, HOUSE);
    }

    /** Somebody by chance, but not this one. */
    private String somebody(Village v, String but) {
        List<String> names = new ArrayList<>();
        for (FindDef d : content.growth.finds) {
            if (d.house.equals(HOUSE) && !d.id.equals(but)) {
                names.add(d.id);
            }
        }
        return names.get(rules.growth.roll(v, names.size()));
    }

    /** Somebody of this quality comes. A device learns from the server who it is. */
    private void arrive(Village v, int quality, long now) {
        Village.Find f = new Village.Find();
        f.id = v.nextId++;
        f.house = HOUSE;
        v.finds.add(f);
        v.received++;
        if (v.luck != 0) {
            f.kind = somebody(v, "");
            f.rank = quality;
            f.until = quality >= def.exchangeFrom ? now + def.exchangeHours * HOUR_MS : 0;
            meet(v, f);
        }
    }

    private void meet(Village v, Village.Find f) {
        if (!v.met.containsKey(f.kind)) {
            v.met.put(f.kind, f.rank);
        }
    }

    /** One of the ways to recruit councilors, null if there is none of this name. */
    public InviteDef way(String id) {
        for (InviteDef r : def.recruits) {
            if (r.id.equals(id)) {
                return r;
            }
        }
        return null;
    }

    /** How often somebody can still be recruited for nothing. The day begins with the first of them. */
    public int visits(Village v, long now) {
        return way(FREE).perDay - (v.nextVisit <= now ? 0 : v.visits);
    }

    /** What so many councilors cost, in Crowns. */
    public static int recruitPrice(InviteDef r, int count) {
        return count == 1 ? r.crowns : r.manyCrowns;
    }

    /** {@code target} is the way, {@code count} one councilor or, for Crowns, as many as come at once. */
    String invite(Village v, Action a, long now) {
        InviteDef r = way(a.target);
        if (r == null || a.count < 1 || a.count != 1 && a.count != r.many) {
            return VillageRules.BAD_REQUEST;
        }
        if (rules.growth.seats(v, HOUSE) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        boolean free = r.perDay > 0;
        if (free && visits(v, now) <= 0) {
            return VillageRules.NOT_DONE;
        }
        if (full(v, a.count)) {
            return VillageRules.LIMIT_REACHED;
        }
        String gate = free ? VillageRules.OK : rules.growth.payIn(v, Goods.CROWNS, recruitPrice(r, a.count));
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (free) {
            v.visits = v.nextVisit <= now ? 1 : v.visits + 1;
            v.nextVisit = v.nextVisit <= now ? now + DAY_MS : v.nextVisit;
        }
        come(v, r, a.count, now);
        v.count("guests", 1);
        return VillageRules.OK;
    }

    /** Somebody brings a councilor along: an invitation of this way, which costs nothing. */
    String invited(Village v, String how, long now) {
        if (rules.growth.seats(v, HOUSE) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (full(v, 1)) {
            return VillageRules.LIMIT_REACHED;
        }
        come(v, way(how), 1, now);
        return VillageRules.OK;
    }

    /** So many councilors, of the qualities that this way to recruit them brings. */
    private void come(Village v, InviteDef r, int count, long now) {
        for (int i = 0; i < count; i++) {
            arrive(v, v.luck == 0 ? 0 : rules.growth.rank(v, r.odds), now);
        }
    }

    /** {@code building}, {@code x} and {@code y} are three councilors of one quality without a place. They go, and one comes: of the same quality or the next. */
    String fuse(Village v, Action a, long now) {
        List<Village.Find> gone = new ArrayList<>();
        for (int id : new int[] {a.building, a.x, a.y}) {
            Village.Find f = v.treasure(id);
            if (!known(f) || gone.contains(f) || gone.size() > 0 && gone.get(0).rank != f.rank) {
                return VillageRules.BAD_REQUEST;
            }
            if (!f.wing.isEmpty()) {
                return VillageRules.BUSY;
            }
            gone.add(f);
        }
        int quality = gone.get(0).rank;
        for (Village.Find f : gone) {
            v.finds.remove(f);
        }
        v.fused.merge("" + quality, 1, Integer::sum);
        v.count("fused", 1);
        boolean better = v.luck != 0 && rules.growth.roll(v, 100) < def.better.get(quality - 1);
        arrive(v, better ? quality + 1 : quality, now);
        return VillageRules.OK;
    }

    /** Fusions of this quality since the last gift. */
    public int fusions(Village v, int quality) {
        return v.fused.getOrDefault("" + quality, 0);
    }

    /** The quality of the councilor who comes for nothing after many fusions of this one. */
    public int giftOf(int quality) {
        return Math.min(quality + 1, content.growth.rankMost);
    }

    /** {@code x} is the quality that has been fused so often. */
    String fuseGift(Village v, Action a, long now) {
        if (fusions(v, a.x) < def.giftAfter) {
            return VillageRules.NOT_DONE;
        }
        if (full(v, 1)) {
            return VillageRules.LIMIT_REACHED;
        }
        v.fused.merge("" + a.x, -def.giftAfter, Integer::sum);
        arrive(v, giftOf(a.x), now);
        return VillageRules.OK;
    }

    /** Whether the next exchange is the last one: then there are several to choose from. */
    public boolean chooses(Village.Find f) {
        return f.turns == def.exchangeCrowns.size() - 1;
    }

    /** Whether somebody else can still come in place of this councilor. */
    public boolean exchangeable(Village.Find f, long now) {
        return known(f) && f.until > now && f.turns < def.exchangeCrowns.size();
    }

    /** Another councilor of the same quality in place of this one. After the last time {@code target} is the one who was chosen: that costs nothing more. */
    String exchange(Village v, Action a, long now) {
        Village.Find f = v.treasure(a.building);
        if (!known(f)) {
            return VillageRules.BAD_REQUEST;
        }
        if (!a.target.isEmpty()) {
            return choose(v, f, a.target);
        }
        if (!exchangeable(f, now)) {
            return VillageRules.NOTHING_THERE;
        }
        if (!f.wing.isEmpty()) {
            return VillageRules.BUSY;
        }
        boolean last = chooses(f);
        if (last && !v.offers.isEmpty() && known(v.treasure(v.offerFor))) { // the choice for somebody else comes first
            return VillageRules.BUSY;
        }
        String gate = rules.growth.payIn(v, Goods.CROWNS, def.exchangeCrowns.get(f.turns));
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        f.turns++;
        if (last) { // a device learns from the server who they are
            v.offerFor = f.id;
            v.offers.clear();
            while (v.luck != 0 && v.offers.size() < def.exchangeOffers) {
                String other = somebody(v, f.kind);
                if (!v.offers.contains(other)) {
                    v.offers.add(other);
                }
            }
        } else if (v.luck == 0) {
            f.kind = "";
        } else {
            f.kind = somebody(v, f.kind);
            meet(v, f);
        }
        return VillageRules.OK;
    }

    /** One of those who were offered comes in place of this councilor. */
    private String choose(Village v, Village.Find f, String who) {
        if (v.offerFor != f.id || !v.offers.contains(who)) {
            return VillageRules.NOTHING_THERE;
        }
        if (!f.wing.isEmpty()) {
            return VillageRules.BUSY;
        }
        f.kind = who;
        v.offerFor = 0;
        v.offers.clear();
        meet(v, f);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ the collection

    /** Crowns that wait for councilors who came for the first time. */
    public long welcomes(Village v) {
        long crowns = 0;
        for (Map.Entry<String, Integer> e : v.met.entrySet()) {
            crowns += e.getValue() == 0 ? 0 : def.welcome.get(e.getValue() - 1);
        }
        return crowns;
    }

    String welcome(Village v) {
        long crowns = welcomes(v);
        if (crowns == 0) {
            return VillageRules.NOTHING_THERE;
        }
        for (String id : new ArrayList<>(v.met.keySet())) {
            v.met.put(id, 0);
        }
        v.resources.merge(Goods.CROWNS, crowns, Long::sum);
        return VillageRules.OK;
    }

    /** The next milestone of the collection, or null after the last one. */
    public MilestoneDef next(Village v) {
        return v.milestones < def.milestones.size() ? def.milestones.get(v.milestones) : null;
    }

    public boolean reached(Village v) {
        MilestoneDef m = next(v);
        return m != null && v.received >= m.count;
    }

    String milestone(Village v, long now) {
        if (!reached(v)) {
            return VillageRules.NOT_DONE;
        }
        MilestoneDef m = next(v);
        if (m.cards > 0 && full(v, m.cards)) {
            return VillageRules.LIMIT_REACHED;
        }
        v.milestones++;
        v.cargo.clear();
        rules.goods.give(v, m.brings, v.cargo);
        come(v, way(PAID), m.cards, now);
        return VillageRules.OK;
    }

    /** Whether there is something to do in the Council Chambers. */
    public boolean waits(Village v, long now) {
        return rules.growth.seats(v, HOUSE) > 0 && (visits(v, now) > 0 && !full(v, 1) || reached(v) || welcomes(v) > 0);
    }
}
