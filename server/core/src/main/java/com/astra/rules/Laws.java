package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.LawDef;
import com.astra.content.Content.LawsDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Alliance laws. The alliance collects the Research Points on the server; a town knows the levels it was last told and
 * has a share in them while it has a Parliament of its own and an alliance.
 */
public final class Laws {
    public static final String PARLIAMENT = "parliament";
    public static final String BUILDING = "building";
    public static final String LIBRARY = "library";
    public static final String UNIVERSITY = "university";

    public static final int DICE = 10_000;
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 24 * HOUR_MS;

    private final Content content;
    private final LawsDef def;
    private final VillageRules rules;

    Laws(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.laws;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ what they give

    /** Everything the laws of the alliance give of one kind, nothing without a Parliament. */
    public int sum(Village v, String kind) {
        if (v.laws.isEmpty() || !rules.standing(v, PARLIAMENT)) {
            return 0;
        }
        int total = 0;
        for (Map.Entry<String, Integer> e : v.laws.entrySet()) {
            LawDef law = content.law(e.getKey());
            if (law != null) {
                total += Growth.risen(law.gives, kind, e.getValue());
            }
        }
        return total;
    }

    /** Whether the laws before this one have come far enough. {@code passed} are the levels of the alliance. */
    public boolean open(TreeMap<String, Integer> passed, LawDef law) {
        for (String before : law.after) {
            if (passed.getOrDefault(before, 0) < def.nextAt) {
                return false;
            }
        }
        return true;
    }

    /** Research Points that this level asks for. */
    public int pointsFor(LawDef law, int level) {
        return law.points.get(level - 1);
    }

    /** Whether every law has reached its last level. */
    public boolean complete(Village v) {
        for (LawDef law : def.laws) {
            if (v.laws.getOrDefault(law.id, 0) < def.most) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ contributing

    /** Contributions made on this day. A new day begins at midnight UTC. */
    public int today(Village v, long now) {
        return v.lawDay == now / DAY_MS ? v.lawCount : 0;
    }

    public int perDay() {
        return def.shares.size() + def.crowns.size();
    }

    /** What the next contribution of this day costs, null when it cannot be paid that way. The last ones of a day cost Crowns. */
    public Map<String, Long> price(Village v, LawDef law, String pays, long now) {
        int n = today(v, now);
        Map<String, Long> price = new TreeMap<>();
        if (n >= def.shares.size()) {
            if (n < perDay()) {
                price.put(Goods.CROWNS, (long) def.crowns.get(n - def.shares.size()));
            }
            return n < perDay() ? price : null;
        }
        String what = law.pays.isEmpty() ? pays : law.pays;
        long amount = def.amounts.get(rules.era(v) - 1).getOrDefault(what, 0L);
        if (amount == 0) { // oil, before anybody knows what it is
            return null;
        }
        long share = (amount * (what.equals(VillageRules.OIL) ? def.oilShares : def.shares).get(n) + 500) / 1000;
        int off = sum(v, "lawCost") + rules.growth.sum(v, "law:" + what, false);
        price.put(what, Math.max(1, VillageRules.portion(share, 100 - Math.min(Growth.MOST_OFF, off))));
        return price;
    }

    /**
     * Pays for a contribution and counts it. {@code dice} is a number whose last two digits say how often the
     * contribution counts. The points belong to the alliance.
     */
    public String contribute(Village v, LawDef law, String pays, int dice, long now) {
        if (!rules.standing(v, PARLIAMENT)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        int n = today(v, now);
        if (n >= perDay()) {
            return VillageRules.LIMIT_REACHED;
        }
        Map<String, Long> price = price(v, law, pays, now);
        if (price == null) {
            return VillageRules.ERA_REQUIRED;
        }
        String gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        List<Integer> odds = odds(v, rules.best(v, PARLIAMENT));
        int left = dice % 100;
        v.lawTimes = 1;
        for (int i = 0; i < odds.size(); i++) {
            left -= odds.get(i);
            if (left < 0) {
                v.lawTimes = def.times.get(i);
                break;
            }
        }
        int better = sum(v, "lawPoints:" + v.lawTimes); // a law can say what so lucky a one brings
        v.lawPoints = def.each * (better > 0 ? better : v.lawTimes) + (price.containsKey(Goods.CROWNS) ? sum(v, "lawPoints:crowns") : 0);
        v.lawDay = now / DAY_MS;
        v.lawCount = n + 1;
        v.count("contributed", 1);
        return VillageRules.OK;
    }

    /** How often in a hundred a contribution counts once, twice and so on in this Parliament. What was learned takes from the first and adds to the one it speaks of. */
    public List<Integer> odds(Village v, int parliament) {
        List<Integer> odds = new ArrayList<>(def.odds.get(Math.min(def.odds.size(), Math.max(1, parliament)) - 1));
        for (int i = 1; i < odds.size(); i++) {
            int luck = Math.min(odds.get(0), rules.growth.sum(v, "law:luck:" + def.times.get(i), false));
            odds.set(0, odds.get(0) - luck);
            odds.set(i, odds.get(i) + luck);
        }
        return odds;
    }

    // ------------------------------------------------------------------ help with waiting times

    /** The level of the law that allows help with this kind of work, 0 if there is none. */
    public int helpLevel(Village v, String kind) {
        return Math.min(def.most, sum(v, "help:" + kind));
    }

    /** When allies can be asked again, 0 if they can be asked now. */
    public long helpAgain(Village v, String kind, long now) {
        int level = helpLevel(v, kind);
        long last = v.helpAt.getOrDefault(kind, 0L);
        if (level == 0 || last == 0) {
            return 0;
        }
        long again = last + content.help.waitHours.get(level - 1) * HOUR_MS;
        return again > now ? again : 0;
    }

    /** What stands in the way of asking for help with the work on this building, or with the lesson in that house. */
    public String helpGate(Village v, String kind, int building, long now) {
        if (!kind.equals(BUILDING) && !kind.equals(LIBRARY) && !kind.equals(UNIVERSITY)) {
            return VillageRules.BAD_REQUEST;
        }
        if (helpLevel(v, kind) == 0) {
            return VillageRules.LAW_REQUIRED;
        }
        if (helpAgain(v, kind, now) > 0) {
            return VillageRules.NOT_DONE;
        }
        return workEnds(v, kind, building) > now ? VillageRules.OK : VillageRules.NOTHING_THERE;
    }

    /** When the work ends that help was asked for, 0 if nothing is being done. */
    public long workEnds(Village v, String kind, int building) {
        if (kind.equals(BUILDING)) {
            Village.Building b = v.at(building);
            return b == null || b.job == null ? 0 : b.job.endsAt;
        }
        Village.Lesson l = lesson(v, kind);
        return l == null ? 0 : l.endsAt;
    }

    /** The lesson that help is asked for: the one in that house or, if there is none, the one in its second place. */
    public Village.Lesson lesson(Village v, String house) {
        Village.Lesson l = v.lessons.get(house);
        return l != null ? l : v.lessons.get(house + Haste.SECOND);
    }

    /** The same for a certain subject, whichever place it is in. */
    private Village.Lesson lesson(Village v, String house, String subject) {
        Village.Lesson l = v.lessons.get(house);
        l = l != null && l.subject.equals(subject) ? l : v.lessons.get(house + Haste.SECOND);
        return l != null && l.subject.equals(subject) ? l : null;
    }

    /** The same for a certain work: the building or the subject on its way to that level. 0 if it is done, called off, or another one by now. */
    public long endOf(Village v, String kind, int building, String what, int level) {
        if (kind.equals(BUILDING)) {
            Village.Building b = v.at(building);
            return b != null && b.type.equals(what) && b.level + 1 == level ? workEnds(v, kind, building) : 0;
        }
        Village.Lesson l = lesson(v, kind, what);
        return l != null && v.learned.getOrDefault(what, 0) + 1 == level ? l.endsAt : 0;
    }

    /** An ally has helped: the work ends earlier, but never before now. */
    public void shorten(Village v, String kind, int building, String what, long ms, long now) {
        if (kind.equals(BUILDING)) {
            Village.Building b = v.at(building);
            if (b != null && b.job != null) {
                b.job.endsAt = Math.max(now, b.job.endsAt - ms);
            }
            return;
        }
        Village.Lesson l = lesson(v, kind, what);
        if (l != null) {
            l.endsAt = Math.max(now, l.endsAt - ms);
        }
    }
}
