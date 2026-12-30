package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.DailyDef;
import com.astra.content.Content.DailyGoalDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.StrikesDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What begins anew every day: nine goals, the Strikes and the league boat. A day begins at midnight UTC, for everybody at once; only the goals change at another hour.
 * A goal pays by itself as soon as it is reached and the stores have room. What is still open when the day ends is lost.
 */
public final class Daily {
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final DailyDef def;
    private final VillageRules rules;

    Daily(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.daily;
        this.rules = rules;
    }

    public long dayEnds(long now) {
        return (now / DAY_MS + 1) * DAY_MS;
    }

    /** When the goals this town has now are over. */
    public long ends(Village v) {
        return v.goalEra > 0 ? (v.goalDay + 1) * DAY_MS + def.goalHour * HOUR_MS : Long.MAX_VALUE;
    }

    // ------------------------------------------------------------------ goals

    /** The goals an age has. */
    public List<DailyGoalDef> goals(int era) {
        List<DailyGoalDef> all = new ArrayList<>();
        for (DailyGoalDef g : def.goals) {
            if (g.era <= era && era <= g.until) {
                all.add(g);
            }
        }
        return all;
    }

    public long target(Village v, DailyGoalDef g) {
        return g.targets.get(v.goalEra - 1);
    }

    public long reward(Village v, DailyGoalDef g) {
        return g.rewards.get(v.goalEra - 1);
    }

    /** What a goal is paid in. */
    public String pays(Village v, DailyGoalDef g) {
        return g.wages.get(v.goalEra - 1);
    }

    /** Never more than the target. When there is no law left to pay for, that goal is reached by itself. */
    public long progress(Village v, DailyGoalDef g) {
        if (v.goalsPaid.contains(g.id) || g.stat.equals("contributed") && rules.laws.complete(v)) {
            return target(v, g);
        }
        return Math.min(target(v, g), v.stats.getOrDefault(g.stat, 0L) - v.goalFrom.getOrDefault(g.id, 0L));
    }

    public int reached(Village v) {
        int n = 0;
        for (DailyGoalDef g : goals(v.goalEra)) {
            n += progress(v, g) >= target(v, g) ? 1 : 0;
        }
        return n;
    }

    /** Whether the stores have room for what this goal pays. */
    public boolean room(Village v, DailyGoalDef g) {
        String what = pays(v, g);
        return !content.common(what) || v.amount(what) + reward(v, g) <= rules.storage(v, what);
    }

    /**
     * Pays what has been reached, and sets new goals on a new day or in a new age. This follows everything that can make a
     * difference (an action, a battle, a building that is ready, the hour of new goals), so it never matters when somebody looks.
     */
    public void settle(Village v, long now) {
        int era = rules.era(v);
        long day = Math.max(v.goalDay, (now - def.goalHour * HOUR_MS) / DAY_MS);
        if (v.goalEra > 0) {
            boolean feast = era > v.goalEra && day == v.goalDay; // a new age pays for everything, reached or not
            for (DailyGoalDef g : goals(v.goalEra)) {
                if (!v.goalsPaid.contains(g.id) && (feast || progress(v, g) >= target(v, g)) && room(v, g)) {
                    rules.stock(v, pays(v, g), reward(v, g));
                    v.count("dailies", progress(v, g) >= target(v, g) ? 1 : 0);
                    v.goalsPaid.add(g.id);
                }
            }
        }
        if (day == v.goalDay && era == v.goalEra) {
            return;
        }
        v.goalDay = day;
        v.goalEra = era;
        v.goalFrom.clear();
        v.goalsPaid.clear();
        v.goalChest = false;
        for (DailyGoalDef g : goals(era)) {
            v.goalFrom.put(g.id, v.stats.getOrDefault(g.stat, 0L));
        }
    }

    public boolean chestReady(Village v) {
        int all = goals(v.goalEra).size();
        return all > 0 && !v.goalChest && reached(v) == all;
    }

    /** For all goals of the day. */
    String chest(Village v) {
        if (goals(v.goalEra).isEmpty()) {
            return VillageRules.ERA_REQUIRED;
        }
        if (v.goalChest) {
            return VillageRules.ALREADY_DONE;
        }
        if (!chestReady(v)) {
            return VillageRules.NOT_DONE;
        }
        v.goalChest = true;
        open(v, def.chests);
        return VillageRules.OK;
    }

    /** One of these, by chance. A device learns from the server what it was. */
    private void open(Village v, List<RewardDef> chests) {
        v.cargo.clear();
        if (v.luck != 0) {
            rules.goods.give(v, chests.get(rules.growth.roll(v, chests.size())), v.cargo);
        }
    }

    // ------------------------------------------------------------------ Strikes

    /** How many were begun today. */
    public int strikesToday(Village v, long now) {
        return v.strikeDay == now / DAY_MS ? v.strikesUsed : 0;
    }

    /** How many can still be begun today. */
    public int strikesLeft(Village v, long now) {
        return def.strikes.most + (v.strikeDay == now / DAY_MS ? v.strikesMore : 0) - strikesToday(v, now);
    }

    /** Crowns for one more today, 0 when there are no more to be had. */
    public long morePrice(Village v, long now) {
        int had = v.strikeDay == now / DAY_MS ? v.strikesMore : 0;
        return had < def.strikes.more.size() ? def.strikes.more.get(had) : 0;
    }

    public String strikeGate(Village v, long now) {
        if (rules.era(v) < def.strikes.era) {
            return VillageRules.ERA_REQUIRED;
        }
        return strikesLeft(v, now) > 0 ? VillageRules.OK : VillageRules.LIMIT_REACHED;
    }

    private void strikeDay(Village v, long now) {
        if (v.strikeDay != now / DAY_MS) {
            v.strikeDay = now / DAY_MS;
            v.strikesUsed = 0;
            v.strikesMore = 0;
        }
    }

    /** A Strike has begun: it is used up, however it ends. */
    public void strike(Village v, long now) {
        strikeDay(v, now);
        v.strikesUsed++;
    }

    /** Stars from a Strike. Nobody can carry more than so many. */
    public void struck(Village v, int stars) {
        v.strikeStars = Math.min(def.strikes.starsMost, v.strikeStars + stars);
        v.count("strikeStars", stars);
    }

    /** Sapphires that a Strike brings in this age: for its stars, for the percent of the town that it destroys, and for the seconds that takes. */
    public long sapphires(int era, int stars, int percent, int seconds) {
        StrikesDef s = def.strikes;
        long all = (long) s.sapphires.get(era - 1) * s.byStars.get(stars) * s.byDestruction.get(percent) * s.bySecond.get(Math.min(seconds, s.bySecond.size() - 1));
        return (all + 5_000) / 10_000;
    }

    String moreStrikes(Village v, long now) {
        if (rules.era(v) < def.strikes.era) {
            return VillageRules.ERA_REQUIRED;
        }
        long crowns = morePrice(v, now);
        if (crowns == 0) {
            return VillageRules.LIMIT_REACHED;
        }
        Map<String, Long> price = new TreeMap<>();
        price.put(Goods.CROWNS, crowns);
        String gate = rules.pay(v, price, 1);
        if (gate.equals(VillageRules.OK)) {
            strikeDay(v, now);
            v.strikesMore++;
        }
        return gate;
    }

    String strikeChest(Village v) {
        StrikesDef s = def.strikes;
        if (v.strikeStars < s.chestStars) {
            return VillageRules.NOT_ENOUGH;
        }
        v.strikeStars -= s.chestStars;
        open(v, s.chests);
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ the Victory Chest

    public boolean hasVictoryChest(Village v) {
        return rules.era(v) >= content.rules.raid.era;
    }

    /** How many stars it asks for. */
    public int victoryStars(Village v) {
        return Math.max(1, def.victory.stars - rules.growth.sum(v, "chest:stars", false));
    }

    /** How long after it was opened no star counts. */
    public int victoryHours(Village v) {
        return Math.max(1, def.victory.hours - rules.growth.sum(v, "chest:hours", false));
    }

    /** Stars won against another player, by somebody who has so many Medals now. */
    public void won(Village v, int stars, long medals, long now) {
        if (hasVictoryChest(v) && now >= v.victoryAt && stars > 0) {
            v.victoryStars = Math.min(victoryStars(v), v.victoryStars + stars);
            v.victoryMedals = (int) medals;
        }
    }

    /** What is in it. */
    public RewardDef victory(Village v) {
        RewardDef chest = rules.goods.richer(Goods.tier(def.victory.chests, v.victoryMedals), rules.growth.sum(v, "chest:loot", false), false);
        chest.goods += rules.growth.sum(v, "chest:goods", false);
        return chest;
    }

    String victoryChest(Village v, long now) {
        if (v.victoryStars < victoryStars(v)) {
            return VillageRules.NOT_DONE;
        }
        v.cargo.clear();
        rules.goods.give(v, victory(v), v.cargo);
        v.victoryStars = 0;
        v.victoryMedals = 0;
        v.victoryAt = now + victoryHours(v) * HOUR_MS;
        return VillageRules.OK;
    }

    // ------------------------------------------------------------------ the league boat

    /** What the boat of this town's league has on board. One of these can be taken. Before the first attack on another player there is no league, and no boat. */
    public List<RewardDef> offers(Village v) {
        List<RewardDef> none = new ArrayList<>();
        return v.league == 0 ? none : content.leagues.get(v.league - 1).boat;
    }

    /** {@code x} is the reward that is taken. The next boat comes the later, the longer this one has to wait. */
    String boat(Village v, Action a, long now) {
        if (!rules.standing(v, Voyages.DOCK)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (v.boatAt > now) {
            return VillageRules.NOT_DONE;
        }
        if (v.league == 0) {
            return VillageRules.NO_LEAGUE;
        }
        List<RewardDef> offers = offers(v);
        if (a.x < 0 || a.x >= offers.size()) {
            return VillageRules.BAD_REQUEST;
        }
        if (!rules.goods.fits(v, offers.get(a.x))) {
            return VillageRules.CAPACITY;
        }
        v.boatAt = now + Math.max(1, def.boatHours - rules.growth.sum(v, "boat", false)) * HOUR_MS;
        v.cargo.clear();
        rules.goods.give(v, offers.get(a.x), v.cargo);
        return VillageRules.OK;
    }
}
