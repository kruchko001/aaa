package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingLevel;
import com.astra.content.Content.CurrencyDef;
import com.astra.content.Content.DepotDef;
import com.astra.content.Content.ItemDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.TradeDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Where trade goods come from and go to, and what is kept apart: the Temple, the Storehouse, shipments and the Vault. */
public final class Depot {
    public static final String TEMPLE = "temple";
    public static final String STOREHOUSE = "storehouse";
    public static final String VAULT = "vault";

    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final DepotDef def;
    private final VillageRules rules;

    Depot(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.depot;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ the Temple

    /** Whether the town has learned what this blessing asks for. */
    public boolean known(Village v, ItemDef d) {
        return d.asks.isEmpty() || rules.growth.sum(v, d.asks, false) > 0;
    }

    /** {@code target} is the blessing. It works at once, and has to be over before it can be asked for again. */
    String bless(Village v, Action a, long now) {
        ItemDef item = content.item(a.target);
        if (item == null || item.temple == 0) {
            return VillageRules.BAD_REQUEST;
        }
        if (rules.best(v, TEMPLE) < item.temple) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (!known(v, item)) {
            return VillageRules.LESSON_REQUIRED;
        }
        if (rules.goods.working(v, item) != null) {
            return VillageRules.ALREADY_DONE;
        }
        if (rules.shut(v, TEMPLE)) {
            return VillageRules.BUSY;
        }
        String gate = rules.pay(v, item.price, 1);
        if (gate.equals(VillageRules.OK)) {
            rules.goods.bless(v, item, now);
            v.count("blessed", 1);
        }
        return gate;
    }

    // ------------------------------------------------------------------ trade goods

    public int goodsHeld(Village v) {
        long all = 0;
        for (CurrencyDef c : content.currencies) {
            all += c.good ? v.amount(c.id) : 0;
        }
        return (int) Math.min(all, Integer.MAX_VALUE);
    }

    /** For so many of each kind, even without a Storehouse: the Town Center keeps some. What is given or found is kept beyond that; what troops bring home is not, and trading needs room. */
    public int goodsRoom(Village v) {
        int room = 0;
        for (Village.Building b : v.buildings) {
            room += b.level > 0 ? content.building(b.type).at(b.level).goodsRoom : 0;
        }
        return (int) VillageRules.portion(room, 100 + rules.growth.sum(v, "room:goods", false)) + rules.growth.sum(v, "more:goods", false);
    }

    /** Whether as many goods as that find room in the town. Nobody knows before which ones will come. */
    public boolean sells(Village v, TradeDef t) {
        long common = 0;
        long national = 0;
        for (CurrencyDef c : content.currencies) {
            long free = c.good ? Math.max(0, goodsRoom(v) - v.amount(c.id)) : 0;
            common += def.common.contains(c.id) ? free : 0;
            national += def.common.contains(c.id) ? 0 : free;
        }
        return common >= t.goods && national >= t.national;
    }

    /** {@code x} says which of the offers at the counter. */
    String buy(Village v, Action a) {
        if (a.x < 0 || a.x >= def.trades.size()) {
            return VillageRules.BAD_REQUEST;
        }
        if (!rules.standing(v, STOREHOUSE)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        TradeDef t = def.trades.get(a.x);
        if (!sells(v, t)) {
            return VillageRules.CAPACITY;
        }
        String gate = rules.pay(v, Haste.crowns(t.crowns), 1);
        if (gate.equals(VillageRules.OK)) {
            RewardDef goods = new RewardDef();
            goods.goods = t.goods;
            goods.national = t.national;
            v.cargo.clear();
            rules.goods.give(v, goods, v.cargo);
        }
        return gate;
    }

    /** Which level counts for its shipments: that of the best of its kind, whichever one was asked. */
    public BuildingLevel ships(Village v, Village.Building b) {
        return content.building(b.type).at(rules.best(v, b.type));
    }

    /** What the shipments of this building bring: whatever it stores. */
    public String shipsWhat(Village.Building b) {
        if (b.level == 0 || content.building(b.type).at(b.level).ships == 0) {
            return "";
        }
        for (String r : content.building(b.type).at(b.level).stores.keySet()) {
            return r;
        }
        return "";
    }

    /** The trade goods that go away for it are given. */
    String ship(Village v, Action a) {
        Village.Building b = v.at(a.building);
        String what = b == null ? "" : shipsWhat(b);
        if (what.isEmpty()) {
            return VillageRules.BAD_REQUEST;
        }
        if (b.job != null) {
            return VillageRules.BUSY;
        }
        if (v.amount(what) >= rules.storage(v, what)) {
            return VillageRules.STORAGE_FULL;
        }
        String gate = rules.pay(v, ships(v, b).shipsFor, 1);
        if (gate.equals(VillageRules.OK)) {
            int spread = def.shipSpread;
            // A device cannot know the chance: it counts on the least until the answer comes.
            int percent = 100 - spread + (v.luck == 0 ? 0 : rules.growth.roll(v, 2 * spread + 1));
            long brings = VillageRules.portion(ships(v, b).ships, percent);
            v.count("got:" + what, rules.grant(v, what, brings));
            v.count("shipped", 1);
        }
        return gate;
    }

    // ------------------------------------------------------------------ the Vault

    /** The largest deposit of this resource. */
    public long vaultRoom(Village v, String resource) {
        int best = rules.best(v, VAULT);
        return best == 0 ? 0 : vaultAt(v, resource, best);
    }

    /** The same if the Vault has that level. */
    public long vaultAt(Village v, String resource, int level) {
        boolean oil = resource.equals("oil");
        long room = oil ? content.building(VAULT).at(level).vaultOil : content.building(VAULT).at(level).vault;
        return VillageRules.portion(room + rules.growth.sum(v, oil ? "more:vault:oil" : "more:vault", false), 100 + rules.growth.sum(v, oil ? "vault:oil" : "vault", false));
    }

    /** Percent of a deposit after its first day. */
    public int interest(Village v) {
        return Math.min(def.interestMost, def.interest + rules.growth.sum(v, "vault:interest", false));
    }

    /** What the deposit is worth now. Interest is added once, after a day, and no longer when somebody has begun to take it out. */
    public long vaultHolds(Village v, long now) {
        return v.depositAt > 0 && now - v.depositAt >= DAY_MS ? VillageRules.portion(v.deposited, 100 + interest(v)) : v.deposited;
    }

    /** When what is being taken out can be fetched, 0 if nothing is: then the moment of the deposit is kept below zero. */
    public static long outAt(Village v) {
        return v.depositAt < 0 ? -v.depositAt : 0;
    }

    /** {@code target} is food, gold or oil, {@code count} how many percent of the room. */
    String deposit(Village v, Action a, long now) {
        if (!content.common(a.target) || a.count < 1 || a.count > 100) {
            return VillageRules.BAD_REQUEST;
        }
        if (!rules.standing(v, VAULT)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (v.deposited > 0 || rules.shut(v, VAULT)) {
            return VillageRules.BUSY;
        }
        long amount = Math.min(v.amount(a.target), VillageRules.portion(vaultRoom(v, a.target), a.count));
        if (amount == 0) {
            return VillageRules.NOT_ENOUGH;
        }
        v.resources.put(a.target, v.amount(a.target) - amount);
        v.deposit = a.target;
        v.deposited = amount;
        v.depositAt = now;
        v.count("deposits", 1);
        return VillageRules.OK;
    }

    /** The first time it begins to come out, which takes a day; afterwards it is fetched, as far as there is room. */
    String withdraw(Village v, long now) {
        if (v.deposited == 0) {
            return VillageRules.NOTHING_THERE;
        }
        if (rules.shut(v, VAULT)) {
            return VillageRules.BUSY;
        }
        if (outAt(v) == 0) {
            v.deposited = vaultHolds(v, now);
            v.depositAt = -(now + def.outSeconds * 1000L);
            return VillageRules.OK;
        }
        if (outAt(v) > now) {
            return VillageRules.NOT_DONE;
        }
        long taken = rules.grant(v, v.deposit, v.deposited);
        if (taken == 0) {
            return VillageRules.STORAGE_FULL;
        }
        v.deposited -= taken;
        if (v.deposited == 0) {
            v.deposit = "";
            v.depositAt = 0;
        }
        return VillageRules.OK;
    }

    /** The blessings that the Temple knows, in the order of its levels. */
    public List<ItemDef> blessings() {
        List<ItemDef> all = new ArrayList<>();
        for (int level = 1; level <= content.building(TEMPLE).levels.size(); level++) {
            for (ItemDef i : content.items) {
                if (i.temple == level) {
                    all.add(i);
                }
            }
        }
        return all;
    }
}
