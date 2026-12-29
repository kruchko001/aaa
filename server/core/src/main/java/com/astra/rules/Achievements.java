package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.AchievementDef;
import java.util.TreeMap;

/**
 * What a town has done in its whole life. Every achievement has three tiers, and each of them pays its Crowns once. Nothing is
 * counted for them alone: they look at the same counters as quests and daily goals do.
 */
public final class Achievements {
    private final Content content;

    Achievements(Content content) {
        this.content = content;
    }

    /** How many tiers have been claimed. */
    public int had(Village v, AchievementDef a) {
        return v.achieved.getOrDefault(a.id, 0);
    }

    public boolean complete(Village v, AchievementDef a) {
        return had(v, a) >= a.targets.size();
    }

    /** What the next tier asks for; the last one when all have been claimed. */
    public long target(Village v, AchievementDef a) {
        return a.targets.get(Math.min(had(v, a), a.targets.size() - 1));
    }

    public int crowns(Village v, AchievementDef a) {
        return a.purse.get(Math.min(had(v, a), a.purse.size() - 1));
    }

    public boolean ready(Village v, AchievementDef a) {
        return !complete(v, a) && best(v, a) >= target(v, a);
    }

    /** What has to happen in a row is shown as the row that runs now, until it was long enough once. */
    public long progress(Village v, AchievementDef a) {
        return a.run.isEmpty() || best(v, a) >= target(v, a) ? best(v, a) : v.stats.getOrDefault(a.run, 0L);
    }

    /** How many can be claimed. */
    public int waiting(Village v) {
        int n = 0;
        for (AchievementDef a : content.achievements) {
            n += ready(v, a) ? 1 : 0;
        }
        return n;
    }

    private static long best(Village v, AchievementDef a) {
        return v.stats.getOrDefault(a.stat, 0L);
    }

    /** What a profile tells of a town: battles won, troops for allies and from them, and every tier of an achievement that was claimed. */
    public TreeMap<String, Long> deeds(Village v) {
        TreeMap<String, Long> all = new TreeMap<>();
        deed(all, v, "raidsWon");
        deed(all, v, "defensesWon");
        deed(all, v, "sent");
        deed(all, v, "received");
        long tiers = 0;
        for (AchievementDef a : content.achievements) {
            tiers += had(v, a);
        }
        all.put("tiers", tiers);
        return all;
    }

    private static void deed(TreeMap<String, Long> all, Village v, String stat) {
        all.put(stat, v.stats.getOrDefault(stat, 0L));
    }

    String claim(Village v, Action a) {
        AchievementDef def = content.achievement(a.target);
        if (def == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (complete(v, def)) {
            return VillageRules.ALREADY_DONE;
        }
        if (!ready(v, def)) {
            return VillageRules.NOT_DONE;
        }
        v.resources.merge(Goods.CROWNS, (long) crowns(v, def), Long::sum);
        v.achieved.merge(def.id, 1, Integer::sum);
        return VillageRules.OK;
    }
}
