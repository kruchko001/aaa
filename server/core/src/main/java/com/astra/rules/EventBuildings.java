package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.EventBuildingDef;
import com.astra.content.Content.RewardDef;
import java.util.Map;

/**
 * Buildings that events give away. One waits in the inventory until somebody puts it up. Then it stands for some days, has something
 * to fetch every few hours, and goes by itself.
 */
public final class EventBuildings {
    public static final String EVENT = "event";
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final VillageRules rules;

    EventBuildings(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    /** The one that stands in the town, or null: there is never a second one. */
    public Village.Building standing(Village v) {
        for (Village.Building b : v.buildings) {
            if (content.eventBuilding(b.type) != null) {
                return b;
            }
        }
        return null;
    }

    /** When there is something to fetch again. */
    public long readyAt(Village.Building b) {
        return b.since + content.eventBuilding(b.type).hours * HOUR_MS;
    }

    /** Whether Crowns can make this one ready earlier: only an army comes sooner for them. */
    public boolean hurries(Village.Building b) {
        EventBuildingDef d = content.eventBuilding(b.type);
        return d != null && !d.armies.isEmpty();
    }

    /** The army that is sent to a town of this age, empty if this one sends none. */
    public String army(Village v, Village.Building b) {
        return hurries(b) ? content.eventBuilding(b.type).armies.get(rules.era(v) - 1) : "";
    }

    /** It costs nothing but itself, needs no citizen, and stands at once. */
    String place(Village v, BuildingDef d, Action a, long now) {
        String item = content.eventBuilding(d.id).item;
        if (v.bag.getOrDefault(item, 0) == 0) {
            return VillageRules.NOTHING_THERE;
        }
        if (standing(v) != null) {
            return VillageRules.ONE_AT_A_TIME;
        }
        if (!rules.free(v, d, a.turn, a.x, a.y, -1)) {
            return VillageRules.NO_ROOM;
        }
        Haste.take(v, item, 1);
        Village.Building b = rules.erect(v, d, a, now);
        b.level = 1;
        b.until = now + content.eventBuilding(d.id).days * DAY_MS;
        rules.land.makeRoom(v);
        return VillageRules.OK;
    }

    /** What it was is noted in the cargo. */
    String fetch(Village v, Village.Building b, long now) {
        if (now < readyAt(b)) {
            return VillageRules.NOTHING_THERE;
        }
        EventBuildingDef d = content.eventBuilding(b.type);
        RewardDef sends = d.brings;
        String armyId = army(v, b);
        if (!armyId.isEmpty()) {
            int lacks = d.most - v.stock.getOrDefault(armyId, 0);
            if (lacks <= 0) {
                return VillageRules.LIMIT_REACHED;
            }
            sends = new RewardDef();
            sends.items.put(armyId, lacks);
            if (!rules.goods.fits(v, sends)) {
                return VillageRules.CAPACITY;
            }
        }
        v.cargo.clear();
        if (!d.fills.isEmpty()) {
            Map<String, Long> bounty = content.eras.get(rules.era(v) - 1).bounty;
            String what = bounty.containsKey(d.fills) ? d.fills : "gold";
            long taken = rules.gather(v, what, VillageRules.portion(bounty.get(what), d.share));
            if (taken == 0) {
                return VillageRules.STORAGE_FULL;
            }
            v.cargo.put(what, taken);
        }
        rules.goods.give(v, sends, v.cargo);
        b.since = now;
        v.count("fetched", 1);
        return VillageRules.OK;
    }

    /** When the one that stands is taken away again. */
    long next(Village v) {
        Village.Building b = standing(v);
        return b == null || b.until == 0 ? Long.MAX_VALUE : b.until;
    }

    void finish(Village v, long at) {
        Village.Building b = standing(v);
        if (b != null && b.until > 0 && b.until <= at) {
            v.buildings.remove(b);
            rules.warBase.forget(v, b.id);
        }
    }
}
