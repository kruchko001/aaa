package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.ComponentDef;
import com.astra.content.Content.GainDef;
import com.astra.content.Content.KindDef;
import com.astra.content.Content.ManufactoryDef;
import com.astra.content.Content.MaterialDef;
import com.astra.content.Content.MunitionDef;
import com.astra.content.Content.UnitDef;
import com.astra.content.Content.VerbDef;
import com.astra.content.Content.WearerDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The Manufactory: production slots make materials, assembly slots put components together, and both become munitions. A munition is carried by one kind of
 * troops or of defensive buildings at a time, each of which has two places. What it gives are kinds of growth like all others, see {@link Growth#tenths}: so it
 * goes into the same plain sum, at home as in a world war.
 */
public final class Manufactory {
    /** For Haste: the work on components, with the number of the order. */
    public static final String ORDER = "assembly";
    /** Two places for everybody. */
    public static final int PLACES = 2;
    private static final int MOST_BOUGHT = 1000;
    private static final String MATERIALS_MADE = "got:materials";

    private static final long MINUTE_MS = 60_000L;
    /** From this level on some have learned to make more of a munition. */
    private static final int HIGH_LEVEL = 10;
    /** How far a slot has come is kept in so many parts of a batch while the pace changes. */
    private static final long FINE = 1_000_000_000L;

    private final Content content;
    private final ManufactoryDef def;
    private final VillageRules rules;

    Manufactory(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.manufactory;
        this.rules = rules;
    }

    /** Its level, 0 while there is none. It works on while it is being upgraded. */
    public int level(Village v) {
        return rules.best(v, Growth.MANUFACTORY);
    }

    /** One of the numbers that every level has. */
    private int by(List<Integer> levels, int level) {
        return level == 0 ? 0 : levels.get(Math.min(level, levels.size()) - 1);
    }

    // ------------------------------------------------------------------ materials

    public int slots(Village v) {
        return by(def.production, level(v));
    }

    public long batchMs(Village v, MaterialDef m) {
        return m.minutes * MINUTE_MS * 100 / (100 + rules.growth.sum(v, "rate:materials", false));
    }

    /** Batches that wait in a slot until it is full. */
    public int full(Village v, MaterialDef m) {
        return (int) Math.max(1, VillageRules.portion(def.holds, 100 + rules.growth.sum(v, "holds:materials", false)) / def.batch);
    }

    /** Batches that are finished in this slot. */
    public int finished(Village v, Village.Line l, long now) {
        MaterialDef m = content.material(l.material);
        return m == null ? 0 : (int) Math.min(full(v, m), Math.max(0, now - l.since) / batchMs(v, m));
    }

    /** For the sign over the building: the material of the slot with the most in it, nothing while there is only little everywhere. */
    public String ready(Village v, long now) {
        String what = "";
        int most = 0;
        for (Village.Line l : v.lines) {
            int there = finished(v, l, now);
            if (there > most && there * 10 >= full(v, content.material(l.material))) {
                most = there;
                what = l.material;
            }
        }
        return what;
    }

    /** When it stands still because it is full. */
    public long fullAt(Village v, Village.Line l) {
        MaterialDef m = content.material(l.material);
        return m == null ? 0 : l.since + full(v, m) * batchMs(v, m);
    }

    /** {@code x} is the slot, {@code target} what it shall make, or nothing. What is finished is brought in first; what is half done is lost. */
    String produce(Village v, Action a, long now) {
        MaterialDef m = content.material(a.target);
        if (a.x < 0 || a.x >= slots(v) || m == null && !a.target.isEmpty()) {
            return VillageRules.BAD_REQUEST;
        }
        if (m != null && m.level > level(v)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        String running = a.x < v.lines.size() ? v.lines.get(a.x).material : "";
        if (running.equals(a.target)) {
            return VillageRules.ALREADY_DONE;
        }
        while (v.lines.size() <= a.x) {
            v.lines.add(new Village.Line());
        }
        Village.Line l = v.lines.get(a.x);
        bringIn(v, l, now);
        l.material = a.target;
        l.since = m == null ? 0 : now;
        return VillageRules.OK;
    }

    /** {@code x} is the slot, -1 for all of them. */
    String claim(Village v, Action a, long now) {
        if (a.x < -1 || a.x >= v.lines.size()) {
            return VillageRules.BAD_REQUEST;
        }
        return bringAll(v, a.x, now);
    }

    String bringAll(Village v, int only, long now) {
        long all = 0;
        for (int i = 0; i < v.lines.size(); i++) {
            all += only == -1 || only == i ? bringIn(v, v.lines.get(i), now) : 0;
        }
        return all == 0 ? VillageRules.NOTHING_THERE : VillageRules.OK;
    }

    private long bringIn(Village v, Village.Line l, long now) {
        int batches = finished(v, l, now);
        if (batches == 0) {
            return 0;
        }
        long made = rules.grant(v, l.material, (long) batches * def.batch);
        v.count(MATERIALS_MADE, made);
        leave(v, l, 0, now);
        return made;
    }

    /** So many batches stay in the slot; the one that is being made goes on, unless the slot stood still. */
    private void leave(Village v, Village.Line l, int batches, long now) {
        MaterialDef m = content.material(l.material);
        long each = batchMs(v, m);
        long since = Math.max(0, now - l.since);
        l.since = now - (since / each >= full(v, m) ? 0 : since % each) - batches * each;
    }

    /** How far every slot has come, in parts of a batch: before something changes the pace. */
    List<Long> progress(Village v, long now) {
        List<Long> done = new ArrayList<>();
        for (Village.Line l : v.lines) {
            MaterialDef m = content.material(l.material);
            long part = 0;
            if (m != null) {
                long each = batchMs(v, m);
                part = Math.min(full(v, m) * each, Math.max(0, now - l.since)) * FINE / each;
            }
            done.add(part);
        }
        return done;
    }

    /** And after it. */
    void resume(Village v, List<Long> done, long now) {
        for (int i = 0; i < v.lines.size(); i++) {
            Village.Line l = v.lines.get(i);
            MaterialDef m = content.material(l.material);
            if (m != null) {
                l.since = now - (done.get(i) * batchMs(v, m) + FINE - 1) / FINE;
            }
        }
    }

    /** {@code target} is the material, {@code count} how many batches of it. */
    String buy(Village v, Action a) {
        MaterialDef m = content.material(a.target);
        if (m == null || a.count < 1 || a.count > MOST_BOUGHT) {
            return VillageRules.BAD_REQUEST;
        }
        if (m.level > level(v)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        String gate = rules.pay(v, Haste.crowns((long) m.crowns * a.count), 1);
        if (gate.equals(VillageRules.OK)) {
            rules.grant(v, m.id, (long) a.count * def.batch);
        }
        return gate;
    }

    /** Materials are bought in whole batches: the least that covers so much of it. Everything else stays as it is. */
    public long whole(String what, long amount) {
        return content.material(what) == null ? amount : (amount + def.batch - 1) / def.batch * def.batch;
    }

    /** Crowns for so much of a material; -1 while the Manufactory cannot make it, and for everything else. */
    public long crownsFor(Village v, String what, long amount) {
        MaterialDef m = content.material(what);
        return m == null || m.level > level(v) ? -1 : whole(what, amount) / def.batch * m.crowns;
    }

    // ------------------------------------------------------------------ components

    public int benches(Village v) {
        return by(def.assembly, level(v));
    }

    /** What a batch of them takes. */
    public Map<String, Long> partPrice(Village v, ComponentDef c) {
        return rules.cheaper(c.ingredients, rules.growth.sum(v, "forge", false));
    }

    /** {@code target} is the component, {@code count} how many batches of it. */
    String assemble(Village v, Action a, long now) {
        ComponentDef c = content.component(a.target);
        if (c == null || a.count < 1 || a.count > def.orderMost) {
            return VillageRules.BAD_REQUEST;
        }
        if (c.level > level(v)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (v.assemblies.size() >= benches(v)) {
            return VillageRules.BUSY;
        }
        Map<String, Long> price = partPrice(v, c);
        String gate = rules.pay(v, price, a.count);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        Village.Assembly o = new Village.Assembly();
        o.id = v.nextId++;
        o.part = c.id;
        o.count = a.count;
        o.startedAt = now;
        o.endsAt = now + c.minutes * MINUTE_MS * a.count;
        o.paidEach.putAll(price);
        v.assemblies.add(o);
        return VillageRules.OK;
    }

    /** The order with this number, or null. */
    public static Village.Assembly order(Village v, int id) {
        for (Village.Assembly o : v.assemblies) {
            if (o.id == id) {
                return o;
            }
        }
        return null;
    }

    /** {@code building} is the number of the order. */
    String cancel(Village v, Action a) {
        Village.Assembly o = order(v, a.building);
        if (o == null) {
            return VillageRules.NOTHING_THERE;
        }
        rules.refund(v, o.paidEach, o.count);
        v.assemblies.remove(o);
        return VillageRules.OK;
    }

    /** Batches of components that are finished by now come in one after the other. The order goes on with the others. */
    void settle(Village v, long now) {
        List<Village.Assembly> all = new ArrayList<>(v.assemblies);
        for (Village.Assembly o : all) {
            long each = content.component(o.part).minutes * MINUTE_MS;
            int waiting = o.endsAt <= now ? 0 : (int) Math.min(o.count, (o.endsAt - now + each - 1) / each);
            int done = o.count - waiting;
            if (done == 0) {
                continue;
            }
            v.count("assembled", rules.grant(v, o.part, (long) done * def.batch));
            o.count = waiting;
            o.startedAt = o.endsAt - waiting * each;
            if (waiting == 0) {
                v.assemblies.remove(o);
            }
        }
    }

    // ------------------------------------------------------------------ munitions

    /** The last level this Manufactory can give a munition, 0 if it does not know how to make it. */
    public int most(Village v, MunitionDef m) {
        return m.level > level(v) ? 0 : m.recipes.size();
    }

    /** What stands in the way of this level, OK if nothing does. Materials are another matter. */
    public String stepGate(Village v, MunitionDef m, int next) {
        return next > m.recipes.size() ? VillageRules.MAX_LEVEL : next > most(v, m) ? VillageRules.FACILITY_REQUIRED : VillageRules.OK;
    }

    /** {@code target} is the munition, if it shall be a new one; {@code building} is the piece that gets its next level. */
    String forge(Village v, Action a) {
        Village.Piece p = v.munition(a.building);
        MunitionDef m = content.munition(p == null ? a.target : p.kind);
        if (m == null || p == null && a.building != 0) {
            return VillageRules.BAD_REQUEST;
        }
        int next = p == null ? 1 : p.level + 1;
        String gate = stepGate(v, m, next);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (p == null && v.pieces.size() >= def.piecesMost) {
            return VillageRules.LIMIT_REACHED;
        }
        gate = rules.pay(v, m.recipes.get(next - 1), 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (p == null) {
            p = new Village.Piece();
            p.id = v.nextId++;
            p.kind = m.id;
            v.pieces.add(p);
        }
        p.level = next;
        v.count("forged", 1);
        if (v.tracked.equals(m.id) && v.trackedPiece == a.building) {
            untrack(v);
        }
        return VillageRules.OK;
    }

    private static void untrack(Village v) {
        v.tracked = "";
        v.trackedPiece = 0;
    }

    /** {@code target} is the munition somebody works towards, or nothing; {@code building} the piece that shall have its next level, 0 for a new one. */
    String track(Village v, Action a) {
        if (a.target.isEmpty()) {
            untrack(v);
            return VillageRules.OK;
        }
        Village.Piece p = v.munition(a.building);
        MunitionDef m = content.munition(a.target);
        if (m == null || p == null && a.building != 0 || p != null && !p.kind.equals(m.id)) {
            return VillageRules.BAD_REQUEST;
        }
        if (p != null && p.level >= m.recipes.size()) {
            return VillageRules.MAX_LEVEL;
        }
        v.tracked = m.id;
        v.trackedPiece = a.building;
        return VillageRules.OK;
    }

    /** What is worked towards takes, null for nothing. */
    public TreeMap<String, Long> goal(Village v) {
        MunitionDef m = content.munition(v.tracked);
        Village.Piece p = v.munition(v.trackedPiece);
        return m == null ? null : m.recipes.get(p == null ? 0 : p.level);
    }

    /** What comes back out of a munition: part of all materials that went into it, those of its components among them. */
    public TreeMap<String, Long> salvage(Village.Piece p) {
        TreeMap<String, Long> back = new TreeMap<>();
        MunitionDef m = content.munition(p.kind);
        for (int i = 0; i < p.level; i++) {
            for (Map.Entry<String, Long> e : m.recipes.get(i).entrySet()) {
                ComponentDef c = content.component(e.getKey());
                if (c == null) {
                    back.merge(e.getKey(), e.getValue(), Long::sum);
                } else {
                    for (Map.Entry<String, Long> one : c.ingredients.entrySet()) {
                        back.merge(one.getKey(), one.getValue() * e.getValue() / def.batch, Long::sum);
                    }
                }
            }
        }
        for (String what : new ArrayList<>(back.keySet())) {
            if (content.material(what).rare) {
                back.remove(what);
            } else {
                back.put(what, VillageRules.portion(back.get(what), def.salvage));
            }
        }
        return back;
    }

    /** {@code building} is the piece. It is gone then. */
    String melt(Village v, Action a) {
        Village.Piece p = v.munition(a.building);
        if (p == null) {
            return VillageRules.BAD_REQUEST;
        }
        rules.refund(v, salvage(p), 1);
        v.pieces.remove(p);
        if (v.trackedPiece == p.id) {
            untrack(v);
        }
        v.count("salvaged", 1);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ who carries them

    /** How many munitions somebody has room for now: none before their age has come. The second place opens with a level of whoever carries them. */
    public int places(Village v, String who) {
        WearerDef w = content.wearer(who);
        if (w == null || level(v) == 0) {
            return 0;
        }
        UnitDef u = content.unit(w.like);
        if (u != null ? content.unit(who).era > rules.era(v) : rules.allowed(v, content.building(who)) == 0) {
            return 0;
        }
        return grade(v, who) >= w.second ? PLACES : 1;
    }

    /** The level that counts for munitions: that of the troops, or of the best building. */
    public int grade(Village v, String who) {
        UnitDef u = content.unit(content.wearer(who).like);
        return u != null ? v.unitLevel(u.id) : rules.best(v, who);
    }

    /** The level somebody must have to carry this munition, 0 if it never fits. */
    public static int needs(MunitionDef m, String who) {
        int at = m.fits.indexOf(who);
        return at < 0 ? 0 : m.fitsFrom.get(at);
    }

    /** What is carried in this place, or null. */
    public static Village.Piece carried(Village v, String who, int place) {
        for (Village.Piece p : v.pieces) {
            if (p.on.equals(who) && p.place == place) {
                return p;
            }
        }
        return null;
    }

    /** How many of the munitions somebody carries are of level 10 or higher. */
    public static int best(Village v, String who) {
        int n = 0;
        for (Village.Piece p : v.pieces) {
            n += p.on.equals(who) && p.level >= HIGH_LEVEL ? 1 : 0;
        }
        return n;
    }

    /** Whether both places are taken. */
    public static boolean laden(Village v, String who) {
        return carried(v, who, 0) != null && carried(v, who, 1) != null;
    }

    /** {@code building} is the piece, {@code target} who shall carry it, or nobody, and {@code x} the place. Whatever was there before is taken off. */
    String wear(Village v, Action a) {
        Village.Piece p = v.munition(a.building);
        if (p == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (a.target.isEmpty()) {
            if (p.on.isEmpty()) {
                return VillageRules.NOTHING_THERE;
            }
            lay(p);
            return VillageRules.OK;
        }
        if (a.x < 0 || a.x >= PLACES || !content.munition(p.kind).fits.contains(a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        if (a.x >= places(v, a.target) || grade(v, a.target) < needs(content.munition(p.kind), a.target)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        Village.Piece beside = carried(v, a.target, 1 - a.x);
        if (beside != null && beside != p && beside.kind.equals(p.kind)) {
            return VillageRules.TWICE;
        }
        Village.Piece before = carried(v, a.target, a.x);
        if (before != null) {
            lay(before);
        }
        p.on = a.target;
        p.place = a.x;
        return VillageRules.OK;
    }

    private static void lay(Village.Piece p) {
        p.on = "";
        p.place = 0;
    }

    /** What munitions give of this kind, in tenths. */
    int gives(Village v, String kind) {
        if (v.pieces.isEmpty()) {
            return 0;
        }
        KindDef k = content.kind(kind);
        if (k == null || k.worn.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (Village.Piece p : v.pieces) {
            total += p.on.equals(k.worn) ? gives(v, p, k) : 0;
        }
        return total;
    }

    /** What this one gives of a kind to whoever carries it, in tenths. */
    int gives(Village v, Village.Piece p, KindDef k) {
        WearerDef w = content.wearer(k.worn);
        int more = 10 * rules.laws.sum(v, "munitions"); // a point for each of their steps that is about hitpoints, damage or speed
        int total = 0;
        for (GainDef g : content.munition(p.kind).gives) {
            VerbDef verb = content.verb(g.kind);
            if (g.level > p.level || !Content.wordOf(verb, w).equals(k.word)) {
                continue;
            }
            total += g.tenths + (verb.plain ? more : 0);
        }
        return total;
    }

    // ------------------------------------------------------------------ what attackers take

    /** What attackers take from its slots when they have destroyed it: what is lost, and what they carry off. A slot forgets as much time as the lost pieces took. */
    public TreeMap<String, Long> rob(Village v, TreeMap<String, Long> won, long now) {
        TreeMap<String, Long> lost = new TreeMap<>();
        for (Village.Line l : v.lines) {
            MaterialDef m = content.material(l.material);
            int gone = finished(v, l, now) * def.batch * def.lootLost / 100;
            if (gone == 0 || m.rare) {
                continue;
            }
            lost.merge(l.material, (long) gone, Long::sum);
            won.merge(l.material, (long) gone * def.lootWon / def.lootLost, Long::sum);
            long each = batchMs(v, m);
            l.since = now - (Math.min(full(v, m) * each, now - l.since) - gone * each / def.batch);
        }
        return lost;
    }
}
