package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.TacticDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What can be fetched from some wonders once a day and from the Drone Factory once a week, and how one wonder takes the place of another. */
public final class Wonders {
    /** Not something that is fetched: the gifts of all other wonders are ready at once. */
    public static final String OTHERS = "wonders";
    public static final String MERCENARY = "mercenary";
    public static final String BLOOM = "bloom";
    /** What the Lotus Temple gives for some hours, and once more if there is peace when it opens. */
    public static final String LOTUS = "lotus";
    public static final String LOTUS_PEACE = "lotuspeace";
    public static final String DIRECTIVE = "directive";
    /** A chest with one Charged Directive. */
    public static final String DIRECTIVE_CHEST = "glory-directive";
    private static final String GOODS = "goods";
    private static final String NATIONAL = "national";

    private final Content content;
    private final VillageRules rules;

    Wonders(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    public boolean gives(BuildingDef def) {
        return !def.daily.isEmpty();
    }

    /** When there is something to fetch again. */
    public long readyAt(Village v, Village.Building b) {
        return b.since + wait(v, content.building(b.type));
    }

    /** From one gift to the next. */
    public long wait(Village v, BuildingDef def) {
        return def.group == 0 ? def.giftSeconds * 1000L : VillageRules.portion(def.giftSeconds * 1000L, 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "wonders:time", false)));
    }

    /** What it was is noted in the cargo. {@code peace}: whether a Peace Treaty is running, which a town does not know by itself. */
    String fetch(Village v, Village.Building b, boolean peace, long now) {
        if (b.level == 0 || now < readyAt(v, b)) {
            return VillageRules.NOTHING_THERE;
        }
        if (b.job != null) {
            return VillageRules.BUSY;
        }
        BuildingDef def = content.building(b.type);
        RewardDef sends = new RewardDef();
        v.cargo.clear();
        for (Map.Entry<String, List<Integer>> e : def.daily.entrySet()) {
            String kind = e.getKey();
            int amount = e.getValue().get(rules.era(v) - 1);
            if (kind.equals(OTHERS)) {
                if (!hasten(v, b, now)) {
                    return VillageRules.NOTHING_THERE;
                }
            } else if (kind.equals(BLOOM)) {
                long until = now + amount * 60_000L;
                rules.goods.grant(v, LOTUS, until, now);
                if (peace) {
                    rules.goods.grant(v, LOTUS_PEACE, until, now);
                }
            } else if (kind.equals(GOODS)) {
                sends.goods = amount;
            } else if (content.item(kind) != null) {
                sends.items.put(kind, amount);
            } else if (kind.equals(DIRECTIVE)) {
                sends.items.put(DIRECTIVE_CHEST, amount);
            } else if (kind.equals(NATIONAL)) {
                sends.national = amount;
            } else if (kind.equals(MERCENARY)) {
                String hired = anyArmy(v);
                if (!hired.isEmpty()) {
                    sends.items.put(hired, amount);
                    if (!rules.goods.fits(v, sends)) {
                        return VillageRules.CAPACITY;
                    }
                }
            } else {
                int more = def.dailyMore == 0 || v.luck == 0 ? 0 : rules.growth.roll(v, def.dailyMore + 1);
                long taken = rules.gather(v, kind, amount + more);
                if (taken == 0) {
                    return VillageRules.STORAGE_FULL;
                }
                v.cargo.put(kind, taken);
            }
        }
        rules.goods.earn(v, sends);
        b.since = now;
        v.count("gifts", 1);
        return VillageRules.OK;
    }

    /** Everybody else's gift is ready now. False if all of them are already. */
    private boolean hasten(Village v, Village.Building needle, long now) {
        boolean any = false;
        for (Village.Building b : v.buildings) {
            if (b.id != needle.id && b.level > 0 && content.building(b.type).group > 0 && gives(content.building(b.type)) && readyAt(v, b) > now) {
                b.since = 0;
                any = true;
            }
        }
        return any;
    }

    /** One of the armies that the Mercenary Camp has in this age, by chance; empty on a device, which cannot know. */
    private String anyArmy(Village v) {
        if (v.luck == 0) {
            return "";
        }
        int era = rules.era(v);
        List<String> hosts = new ArrayList<>();
        for (TacticDef t : content.tactics) {
            if (t.facility.equals(Land.CAMP) && !t.costs.isEmpty() && t.era <= era && (t.houseTo == 0 || content.building(Land.CAMP).at(t.houseTo).era >= era)) {
                hosts.add(t.id);
            }
        }
        return hosts.isEmpty() ? "" : hosts.get(rules.growth.roll(v, hosts.size()));
    }

    /** Nothing as long as it is not finished. */
    public Map<String, Long> replacePrice(Village.Building wonder) {
        return wonder.level < content.building(wonder.type).levels.size() ? new TreeMap<>() : content.rules.replaceCost;
    }

    /** {@code target} takes the place of the wonder {@code building}, with as many stages as that one had. */
    String replace(Village v, Action a, long now) {
        Village.Building b = v.at(a.building);
        BuildingDef old = b == null ? null : content.building(b.type);
        BuildingDef def = content.building(a.target);
        if (old == null || def == null || old.group == 0 || def.group != old.group || def.id.equals(old.id)) {
            return VillageRules.BAD_REQUEST;
        }
        if (b.job != null || b.errand != null) {
            return VillageRules.BUSY;
        }
        if (!rules.free(v, def, b.turn, b.x, b.y, b.id)) {
            return VillageRules.NO_ROOM;
        }
        if (rules.busyCitizens(v) + content.rules.replaceCitizens > rules.citizens(v)) {
            return VillageRules.NO_CITIZEN;
        }
        String gate = rules.pay(v, replacePrice(b), 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        rules.land.book(v, now);
        rules.keeping(v, now, () -> {
            b.type = def.id;
            rules.museum.tidy(v);
        });
        b.since = now;
        return VillageRules.OK;
    }
}
