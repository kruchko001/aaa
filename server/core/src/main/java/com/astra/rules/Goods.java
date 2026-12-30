package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.CoalitionDef;
import com.astra.content.Content.ItemDef;
import com.astra.content.Content.OfferDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.TierDef;
import com.astra.content.Content.WinDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** Rewards and what they consist of: trade goods, blessings, peace treaties, troop tactics. And what trade goods are for: coalitions. */
public final class Goods {
    public static final String CROWNS = "crowns";
    public static final String RUBIES = "rubies";
    public static final String EMBASSY = "embassy";
    public static final String STRONGHOLD = "stronghold";
    public static final String TREATY = "treaty";
    /** In a note of what came in: this one had no room. */
    public static final String LOST = "lost:";
    /** Traps that went off are set again by themselves, for nothing. */
    static final String REARM = "rearm";

    /** Coalitions from this level on ask for less once a law says so. */
    private static final int HIGH = 5;
    private static final long MINUTE_MS = 60_000L;
    private static final long DAY_MS = 24 * 60 * MINUTE_MS;

    private final Content content;
    private final VillageRules rules;

    Goods(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ rewards

    /** Whether everything has its place: only troop tactics need room, in the Stronghold. */
    public boolean fits(Village v, RewardDef r) {
        TreeMap<String, Integer> space = new TreeMap<>();
        for (Map.Entry<String, Integer> e : r.items.entrySet()) {
            TacticDef t = content.tactic(e.getKey());
            if (t != null) { // hired armies wait in the Mercenary Camp, all others in the Stronghold
                space.merge(t.facility.equals(Land.CAMP) ? Land.CAMP : STRONGHOLD, t.space * e.getValue(), Integer::sum);
            }
        }
        for (Map.Entry<String, Integer> e : space.entrySet()) {
            if (e.getValue() > 0 && rules.usedCapacity(v, e.getKey()) + e.getValue() > rules.capacity(v, e.getKey())) {
                return false;
            }
        }
        return true;
    }

    /** What a reward is worth in food, gold and oil to a town of that age, with everything else that is not left to chance. */
    public Map<String, Long> worth(RewardDef r, int era) {
        Map<String, Long> all = new TreeMap<>();
        if (r.share > 0) {
            for (Map.Entry<String, Long> e : content.eras.get(era - 1).wage.entrySet()) {
                all.put(e.getKey(), VillageRules.portion(e.getValue(), r.share));
            }
        }
        for (Map.Entry<String, Long> e : r.loot.entrySet()) {
            all.put(e.getKey(), all.getOrDefault(e.getKey(), 0L) + e.getValue());
        }
        return all;
    }

    /** Food, gold and oil that count as collected, for the goals of the day: rewards for goals and targets never do. */
    public void collected(Village v, Map<String, Long> all) {
        for (Map.Entry<String, Long> e : all.entrySet()) {
            v.count("got:" + e.getKey(), content.common(e.getKey()) ? e.getValue() : 0);
        }
    }

    /** Gives what the town went and got for itself, which counts as collected as far as there is room for it. */
    void earn(Village v, RewardDef r) {
        Map<String, Long> all = worth(r, rules.era(v));
        for (Map.Entry<String, Long> e : spills(v, all).entrySet()) {
            all.put(e.getKey(), all.get(e.getKey()) - e.getValue());
        }
        collected(v, all);
        give(v, r, v.cargo);
    }

    /** The food, gold, oil and Rubies of this for which the town has no room. */
    public Map<String, Long> spills(Village v, Map<String, Long> all) {
        Map<String, Long> over = new TreeMap<>();
        for (Map.Entry<String, Long> e : all.entrySet()) {
            long rest = rules.spills(e.getKey()) ? e.getValue() - Math.max(0, rules.storage(v, e.getKey()) - v.amount(e.getKey())) : 0;
            if (rest > 0) {
                over.put(e.getKey(), rest);
            }
        }
        return over;
    }

    /** Puts all of this into the town and notes in {@code note} what came in, and with {@link #LOST} before it that for which the stores had no room. */
    public void bring(Village v, Map<String, Long> all, TreeMap<String, Long> note) {
        Map<String, Long> over = spills(v, all);
        for (Map.Entry<String, Long> e : all.entrySet()) {
            rules.stock(v, e.getKey(), e.getValue());
            long rest = over.getOrDefault(e.getKey(), 0L);
            if (e.getValue() > rest) {
                note.merge(e.getKey(), e.getValue() - rest, Long::sum);
            }
            if (rest > 0) {
                note.merge(LOST + e.getKey(), rest, Long::sum);
            }
        }
    }

    /** Puts a reward into the town and notes in {@code note} what it was. */
    public void give(Village v, RewardDef r, TreeMap<String, Long> note) {
        bring(v, worth(r, rules.era(v)), note);
        for (int i = 0; i < r.goods + r.national; i++) {
            String good = anyGood(v, i >= r.goods);
            if (!good.isEmpty()) {
                v.resources.merge(good, 1L, Long::sum);
                note.merge(good, 1L, Long::sum);
            }
        }
        for (Map.Entry<String, Integer> e : r.items.entrySet()) {
            if (content.tactic(e.getKey()) != null) {
                v.stock.merge(e.getKey(), e.getValue(), Integer::sum);
            } else {
                v.bag.merge(e.getKey(), e.getValue(), Integer::sum);
            }
            note.merge(e.getKey(), (long) e.getValue(), Long::sum);
        }
    }

    /** The same reward with so many percent more food, gold and oil, or of everything that is counted if {@code all}. */
    public RewardDef richer(RewardDef r, int percent, boolean all) {
        RewardDef rich = new RewardDef();
        rich.share = (int) VillageRules.portion(r.share, 100 + percent);
        rich.goods = r.goods;
        rich.national = r.national;
        if (all) {
            rich.goods = (int) VillageRules.portion(r.goods, 100 + percent);
            rich.national = (int) VillageRules.portion(r.national, 100 + percent);
        }
        for (Map.Entry<String, Long> e : r.loot.entrySet()) {
            rich.loot.put(e.getKey(), all || content.common(e.getKey()) ? VillageRules.portion(e.getValue(), 100 + percent) : e.getValue());
        }
        rich.items.putAll(r.items);
        return rich;
    }

    /** One of the things that may lie in a chest, by chance. A device learns from the server what it was. */
    String open(Village v, ItemDef item) {
        List<RewardDef> chest = item.chest;
        for (RewardDef r : chest) {
            if (!fits(v, r)) {
                return VillageRules.CAPACITY;
            }
            if (item.shipment && !lands(v, r)) {
                return VillageRules.STORAGE_FULL;
            }
        }
        v.cargo.clear();
        if (v.luck != 0) {
            RewardDef r = chest.get(rules.growth.roll(v, chest.size()));
            earn(v, item.spread == 0 ? r : richer(r, rules.growth.roll(v, 2 * item.spread + 1) - item.spread, false));
        }
        v.count("opened", 1);
        return VillageRules.OK;
    }

    /** Whether the stores have a little room for what a shipment brings: that is enough to open it, and what does not fit is lost. */
    private boolean lands(Village v, RewardDef r) {
        for (String what : worth(r, rules.era(v)).keySet()) {
            if (content.common(what) && rules.storage(v, what) - v.amount(what) < content.depot.shipRoom) {
                return false;
            }
        }
        return true;
    }

    /** The last of these that begins at so many or fewer; the first one if none does. */
    public static RewardDef tier(List<TierDef> tiers, int at) {
        RewardDef brings = tiers.get(0).brings;
        for (TierDef t : tiers) {
            if (t.from <= at) {
                brings = t.brings;
            }
        }
        return brings;
    }

    /** One of the common trade goods, or of those that nations are known for, by chance; empty on a device, which cannot know. */
    public String anyGood(Village v, boolean national) {
        if (v.luck == 0) {
            return "";
        }
        List<String> kinds = new ArrayList<>(content.depot.common);
        if (national) {
            kinds = new ArrayList<>(content.depot.national.values());
        }
        return kinds.get(rules.growth.roll(v, kinds.size()));
    }

    /**
     * Puts the trade goods into the town that its troops bring home from a battle won with so many stars against somebody of {@code nation}, and notes them. Only the server does this.
     * Something that was learned can make each of them more likely, and {@code more} of each come if any does. Barbarians have no nation that is known for anything.
     */
    public void won(Village v, int stars, String nation, int more, int least, TreeMap<String, Long> note) {
        int era = rules.era(v) - 1;
        for (WinDef w : content.depot.wins) {
            String good = w.good.isEmpty() ? content.depot.national.getOrDefault(nation, "") : w.good;
            if (w.stars != stars || good.isEmpty() || w.chance.get(era) == 0) {
                continue;
            }
            int luck = rules.growth.tenths(v, "luck:" + good, false) + (w.good.isEmpty() ? rules.growth.tenths(v, "luck:national", false) : 0);
            if (rules.growth.roll(v, 1000) >= w.chance.get(era) * 10 + luck) {
                continue;
            }
            carry(v, good, Math.max(least, w.least.get(era) + rules.growth.roll(v, w.more.get(era) - w.least.get(era) + 1) + more), note);
        }
    }

    /** The same for a battle of the campaign: common goods, and only chance decides which. */
    public void wonMission(Village v, int stars, TreeMap<String, Long> note) {
        for (int i = 0; stars >= content.depot.missionStars && i < content.depot.missionGoods; i++) {
            carry(v, anyGood(v, false), 1, note);
        }
    }

    /** What troops bring home is lost if there is no room for it, trade goods too. */
    private void carry(Village v, String good, long count, TreeMap<String, Long> note) {
        long kept = rules.grant(v, good, count);
        if (kept > 0) {
            note.merge(good, kept, Long::sum);
        }
        if (kept < count) {
            note.merge(LOST + good, count - kept, Long::sum);
        }
    }

    // ------------------------------------------------------------------ blessings and peace treaties

    /** What the blessings at work give of one kind. */
    public int sum(Village v, String kind) {
        return tenths(v, kind) / 10;
    }

    public int tenths(Village v, String kind) {
        int total = 0;
        for (Village.Boost b : v.boosts) {
            ItemDef i = content.item(b.item);
            total += i == null ? 0 : given(v, i, kind);
        }
        return total;
    }

    /** What a blessing gives of one kind in this town, in tenths. */
    public int given(Village v, ItemDef i, String kind) {
        int amount = 10 * Growth.amountOf(i.gives, kind);
        if (amount == 0 || i.works == 0 && uses(i) == 0) {
            return amount;
        }
        int more = rules.growth.learned(v, "blessing") + rules.growth.learned(v, "bless:" + i.id); // nothing else than learning does this, or it would go in circles
        return (int) VillageRules.more(amount, more);
    }

    /** For how many battles it is good, 0 if it goes by the clock. */
    public static int uses(ItemDef i) {
        return i.attacks + i.defences;
    }

    /** How long a blessing works in this town. */
    public long lasts(Village v, ItemDef i) {
        return VillageRules.portion(i.works * MINUTE_MS, 100 + rules.growth.learned(v, "blessing:time") / 10);
    }

    private void lay(Village v, String item, long until, int uses, long now) {
        Village.Boost fresh = new Village.Boost();
        fresh.item = item;
        fresh.until = until;
        fresh.uses = uses;
        rules.keeping(v, now, () -> v.boosts.add(fresh));
    }

    /** Something outside the town gives a blessing, like the pass of an event. */
    public void grant(Village v, String item, long until, long now) {
        rules.settle(v, now);
        for (Village.Boost b : v.boosts) {
            if (b.item.equals(item)) {
                b.until = Math.max(b.until, until);
                return;
            }
        }
        if (until > now) {
            lay(v, item, until, 0, now);
        }
    }

    /** The blessing at work that does the same, whatever its size: there can be only one. Null if there is none. What the town was granted is no blessing. */
    public Village.Boost working(Village v, ItemDef item) {
        for (Village.Boost b : v.boosts) {
            ItemDef other = content.item(b.item);
            if (other != null && other.works + uses(other) > 0 && other.gives.get(0).kind.equals(item.gives.get(0).kind)) {
                return b;
            }
        }
        return null;
    }

    /** From now on. */
    void bless(Village v, ItemDef item, long now) {
        int uses = uses(item);
        lay(v, item.id, uses > 0 ? 0 : now + lasts(v, item), uses, now);
        if (!item.gives.isEmpty() && item.gives.get(0).kind.equals(Land.GAME)) {
            v.comesAt.remove(Land.GAME); // the next one comes sooner from this moment on
        }
    }

    /**
     * The town has attacked: what is good for so many attacks has served in one more. What helps the troops of one hall has done so only if some of
     * them came onto the field. {@code came}: the words for all who did, see {@link Growth#wordsFor}.
     */
    public void attacked(Village v, TreeSet<String> came, long now) {
        for (int i = v.boosts.size() - 1; i >= 0; i--) {
            ItemDef item = content.item(v.boosts.get(i).item);
            String kind = item == null || item.attacks == 0 ? "" : item.gives.get(0).kind;
            if (!kind.isEmpty() && (kind.indexOf(":") < 0 || came.contains(kind.substring(kind.indexOf(":") + 1)))) {
                serve(v, v.boosts.get(i), now);
            }
        }
    }

    /** The town was attacked. What sets its traps again has served if any had gone off, everything else that protects it only if it has suffered enough. */
    public void defended(Village v, boolean suffered, boolean sprung, long now) {
        for (int i = v.boosts.size() - 1; i >= 0; i--) {
            ItemDef item = content.item(v.boosts.get(i).item);
            if (item != null && item.defences > 0 && (item.gives.get(0).kind.equals(REARM) ? sprung : suffered)) {
                serve(v, v.boosts.get(i), now);
            }
        }
    }

    /** One battle less. What the town was granted goes by the clock alone. */
    private void serve(Village v, Village.Boost b, long now) {
        if (b.uses > 0) {
            b.uses--;
            if (b.uses == 0) {
                rules.keeping(v, now, () -> v.boosts.remove(b));
            }
        }
    }

    /** Whether this would sign a Peace Treaty. A town does not know whether it has one already: whoever does asks here first. */
    public boolean signs(Action a) {
        ItemDef item = a.type.equals("use") ? content.item(a.target) : null;
        return a.type.equals("treaty") || item != null && item.gives.size() > 0 && item.gives.get(0).kind.equals(TREATY);
    }

    /** {@code target} is something from the inventory. */
    String use(Village v, Action a, long now) {
        ItemDef item = content.item(a.target);
        if (item == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (v.bag.getOrDefault(item.id, 0) == 0) {
            return VillageRules.NOTHING_THERE;
        }
        String manual = item.manual;
        if (!manual.isEmpty()) {
            return rules.haste.study(v, a, item, now);
        }
        if (item.piece != null) {
            return rules.museum.bring(v, item);
        }
        List<RewardDef> chest = item.chest;
        if (!chest.isEmpty()) {
            String code = open(v, item);
            if (code.equals(VillageRules.OK)) {
                Haste.take(v, item.id, 1);
                rules.emissary.opened(v, item.id, now);
            }
            return code;
        }
        if (!item.invites.isEmpty()) {
            String code = rules.council.invited(v, item.invites, now);
            if (code.equals(VillageRules.OK)) {
                Haste.take(v, item.id, 1);
            }
            return code;
        }
        if (item.gives.isEmpty()) { // among others the charges of a directive, which are used up by the drone
            return VillageRules.BAD_REQUEST;
        }
        if (item.gives.get(0).kind.equals(TREATY)) {
            v.truceMs += item.works * MINUTE_MS;
        } else if (working(v, item) != null) {
            return VillageRules.ALREADY_DONE;
        } else {
            bless(v, item, now);
        }
        Haste.take(v, item.id, 1);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ Marco Polo

    /** Until when he stays, or 0 while he is away. */
    public long merchantLeaves(long now) {
        long day = now / DAY_MS;
        long since = day % content.merchant.every;
        return since < content.merchant.stays ? (day - since + content.merchant.stays) * DAY_MS : 0;
    }

    public long merchantComes(long now) {
        long day = now / DAY_MS;
        return (day - day % content.merchant.every + content.merchant.every) * DAY_MS;
    }

    String trade(Village v, Action a, long now) {
        OfferDef offer = null;
        for (OfferDef o : content.merchant.offers) {
            if (o.id.equals(a.target)) {
                offer = o;
            }
        }
        if (offer == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (rules.era(v) < content.merchant.era) {
            return VillageRules.ERA_REQUIRED;
        }
        if (merchantLeaves(now) == 0) {
            return VillageRules.NOTHING_THERE;
        }
        if (!fits(v, offer.brings)) {
            return VillageRules.CAPACITY;
        }
        Map<String, Long> price = new TreeMap<>();
        price.put(RUBIES, offer.rubies);
        String gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        v.cargo.clear();
        earn(v, offer.brings);
        v.count("traded", 1);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ coalitions

    /** How many can be formed for one war. */
    public int coalitionRoom(Village v) {
        int best = 0;
        for (Village.Building b : v.buildings) {
            if (b.type.equals(EMBASSY) && b.level > 0) {
                best = Math.max(best, content.building(EMBASSY).at(b.level).coalitions);
            }
        }
        return best;
    }

    /** A stronger coalition asks for more. */
    public Map<String, Long> coalitionPrice(Village v, CoalitionDef c) {
        Map<String, Long> price = new TreeMap<>();
        int level = v.unitLevel(c.id);
        int fewer = rules.growth.sum(v, "cost:coalition:goods", false) + (level >= HIGH ? rules.growth.sum(v, "cost:coalition:goods:" + HIGH, false) : 0);
        for (Map.Entry<String, Long> e : c.levels.get(level - 1).goods.entrySet()) {
            price.put(e.getKey(), Math.max(1, e.getValue() - fewer));
        }
        return price;
    }

    /** What the coalitions of this town give of one kind, in its World War. */
    public int allied(Village v, String kind) {
        int total = 0;
        for (String id : v.formed) {
            CoalitionDef c = content.coalition(id);
            total += c == null ? 0 : Growth.risen(c.gives, kind, v.unitLevel(id));
        }
        return total;
    }

    /** For one World War. On War Day the War Bases stay as they are: only a coalition for one's own attacks can still be formed. */
    String form(Village v, Action a, long now) {
        CoalitionDef c = content.coalition(a.target);
        if (c == null) {
            return VillageRules.BAD_REQUEST;
        }
        int room = coalitionRoom(v);
        if (room == 0 || rules.best(v, EMBASSY) < c.house) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (v.warDay > now && !c.side.equals("attack")) {
            return VillageRules.WAR_DAY;
        }
        if (v.formed.contains(c.id)) {
            return VillageRules.ALREADY_DONE;
        }
        if (v.formed.size() >= room) {
            return VillageRules.LIMIT_REACHED;
        }
        if (rules.shut(v, EMBASSY)) {
            return VillageRules.BUSY;
        }
        String gate = rules.pay(v, coalitionPrice(v, c), 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        v.formed.add(c.id);
        v.count("allied", 1);
        return VillageRules.OK;
    }
}
