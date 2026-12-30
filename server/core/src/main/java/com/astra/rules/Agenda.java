package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.QuestDef;
import java.util.Map;

/**
 * What there is to do in each age: main quests, one after the other, and side quests. A quest looks at the town as it is and
 * counts nothing itself, so whatever was done before it opened counts too. Those of earlier ages stay open.
 */
public final class Agenda {
    static final String BUILT = "built:";
    static final String LEVEL = "level:";

    private final Content content;
    private final VillageRules rules;

    Agenda(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    public boolean had(Village v, QuestDef g) {
        return v.claimed.contains(g.id);
    }

    /** Somebody can work on it: the town knows its age, and the quest before it has been claimed. */
    public boolean open(Village v, QuestDef g) {
        return g.era <= rules.era(v) && !had(v, g) && (g.follows.isEmpty() || v.claimed.contains(g.follows));
    }

    /** What a single thing is asked for is its level, otherwise it is the number. */
    public long target(QuestDef g) {
        return g.level > 0 && g.target == 1 ? g.level : g.target;
    }

    public long progress(Village v, QuestDef g) {
        long n = 0;
        switch (g.stat) {
            case "campaignStars":
                for (int s : v.missionStars.values()) {
                    n += s;
                }
                return n;
            case "attacked":
                return v.missionStars.containsKey(g.about) ? 1 : 0;
            case "stars":
                return v.missionStars.getOrDefault(g.about, 0);
            case "have":
            case "level":
                for (Village.Building b : v.buildings) {
                    if (b.type.equals(g.about) && b.level > 0) {
                        n = target(g) > g.target ? Math.max(n, b.level) : b.level >= g.level ? n + 1 : n;
                    }
                }
                return n;
            case "wonders":
                for (Village.Building b : v.buildings) {
                    n += b.level > 0 && content.building(b.type).group > 0 ? 1 : 0;
                }
                return n;
            case "troop":
                return rules.troopLevel(v, content.unit(g.about));
            case "room":
                for (Map.Entry<String, Integer> e : v.stock.entrySet()) {
                    n += content.unit(e.getKey()) == null ? 0 : (long) rules.spaceOf(v, e.getKey()) * e.getValue();
                }
                return n;
            case "hunt":
                return v.stats.getOrDefault("hunted:" + g.about, 0L);
            case "gather":
                return v.stats.getOrDefault("gathered:" + g.about, 0L);
            case "army":
                return v.stock.getOrDefault(g.about, 0);
            case "tech":
                return v.learned.getOrDefault(g.about, 0);
            case "skills":
                for (Map.Entry<String, Integer> e : v.learned.entrySet()) {
                    Content.SubjectDef s = content.subject(e.getKey());
                    n += s != null && s.school.equals(Laws.UNIVERSITY) && !s.pays.equals(Growth.SAPPHIRES) ? e.getValue() : 0;
                }
                return n;
            case "commander":
                for (int level : v.commanders.values()) {
                    n = Math.max(n, level);
                }
                return n;
            case "general":
                for (Village.General c : v.generals.values()) {
                    n = Math.max(n, c.level);
                }
                return n;
            case "directives":
                for (String directive : v.directives) {
                    n += directive.isEmpty() ? 0 : 1;
                }
                return n;
            case "land":
                return Math.max(v.stats.getOrDefault(g.stat, 0L), rules.landAdded(v));
            case "nation":
                return Math.max(v.stats.getOrDefault(g.stat, 0L), v.nation.isEmpty() ? 0L : 1L);
            default:
                if (g.stat.startsWith(LEVEL)) {
                    for (Village.Building b : v.buildings) {
                        n = g.stat.equals(LEVEL + b.type) ? Math.max(n, b.level) : n;
                    }
                }
                if (g.stat.startsWith(BUILT)) { // what stands there counts, however it came there: with no room for one more nobody could do it
                    for (Village.Building b : v.buildings) {
                        n += b.level > 0 && g.stat.equals(BUILT + b.type) ? 1 : 0;
                    }
                }
                return Math.max(n, v.stats.getOrDefault(g.stat, 0L));
        }
    }

    /** It is open and done: the reward can be claimed. */
    public boolean reached(Village v, QuestDef g) {
        return open(v, g) && progress(v, g) >= target(g);
    }

    /** How many can be claimed; of one age, or of all with 0. */
    public int waiting(Village v, int era) {
        int n = 0;
        for (QuestDef g : content.quests) {
            n += (era == 0 || g.era == era) && reached(v, g) ? 1 : 0;
        }
        return n;
    }

    /** How many main quests of an age there are, or side quests. */
    public int all(int era, boolean main) {
        int n = 0;
        for (QuestDef g : content.quests) {
            n += g.era == era && g.main == main ? 1 : 0;
        }
        return n;
    }

    /** How many of them have been claimed. */
    public int done(Village v, int era, boolean main) {
        int n = 0;
        for (QuestDef g : content.quests) {
            n += g.era == era && g.main == main && had(v, g) ? 1 : 0;
        }
        return n;
    }

    String claim(Village v, Action a) {
        QuestDef g = content.quest(a.target);
        if (g == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (had(v, g)) {
            return VillageRules.ALREADY_DONE;
        }
        if (!reached(v, g)) {
            return VillageRules.NOT_DONE;
        }
        return take(v, g);
    }

    /** All side quests of an age at once, also those that are opened by it. What finds no room in the stores waits. */
    String claimSides(Village v, Action a) {
        boolean more = true;
        boolean any = false;
        boolean full = false;
        while (more) {
            more = false;
            for (QuestDef g : content.quests) {
                if (g.era == a.x && !g.main && reached(v, g)) {
                    boolean taken = take(v, g).equals(VillageRules.OK);
                    more = more || taken;
                    any = any || taken;
                    full = full || !taken;
                }
            }
        }
        return any ? VillageRules.OK : full ? VillageRules.STORAGE_FULL : VillageRules.NOT_DONE;
    }

    private String take(Village v, QuestDef g) {
        for (Map.Entry<String, Long> e : g.reward.entrySet()) { // that of a side quest waits for room; a story that is told goes on with what fits
            if (!g.main && v.amount(e.getKey()) + e.getValue() > rules.storage(v, e.getKey())) {
                return VillageRules.STORAGE_FULL;
            }
        }
        for (Map.Entry<String, Long> e : g.reward.entrySet()) {
            rules.grant(v, e.getKey(), e.getValue());
        }
        for (Map.Entry<String, Integer> e : g.items.entrySet()) {
            v.bag.merge(e.getKey(), e.getValue(), Integer::sum);
        }
        v.claimed.add(g.id);
        return VillageRules.OK;
    }
}
