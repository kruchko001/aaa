package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.content.Content.QuestDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What could be built next, the most useful first. It changes nothing, and nobody has to follow it. */
public final class Advisor {
    /** A new building, a ruin that can be repaired, or the next level of the lowest building of its kind. */
    public static final class Tip {
        public BuildingDef def;
        /** The number of the building that would get better, 0 for a new one. */
        public int building;
        public int level;
        public int rank;
        /** Where the player can choose what to pay with: whatever the town has rather enough of. */
        public Map<String, Long> price;
        /** What it cost without the laws, Blessings, wonders and nation of this town. */
        public Map<String, Long> list;
        /** What the price is worth in Crowns; it stands last among its equals if that cannot be told. */
        public long crowns;
    }

    private final Content content;
    private final VillageRules rules;

    Advisor(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    /** Everything there is to build now, one line for each kind of building and for each age of wonders. */
    public List<Tip> tips(Village v, long now) {
        List<Tip> sorted = new ArrayList<>();
        int era = rules.era(v);
        int group = 0;
        for (BuildingDef def : content.buildings) {
            if (def.group > 0 && def.group == group) {
                continue;
            }
            Tip t = idea(v, def, era, now);
            if (t != null) {
                group = def.group;
                t.rank = rank(v, def, t.level);
                long worth = rules.haste.worth(v, t.price);
                t.crowns = worth < 0 ? Long.MAX_VALUE : worth;
                sortIn(sorted, t);
            }
        }
        return sorted;
    }

    /** Whether the town pays less for it than others do. */
    public static boolean reduced(Tip t) {
        return saved(t) > 0;
    }

    /** So many percent less than others pay. */
    public static long saved(Tip t) {
        long most = 0;
        for (Map.Entry<String, Long> e : t.list.entrySet()) {
            long now = t.price.getOrDefault(e.getKey(), 0L);
            most = e.getValue() == 0 ? most : Math.max(most, 100 - (now * 100 + e.getValue() - 1) / e.getValue());
        }
        return most;
    }

    private static void sortIn(List<Tip> sorted, Tip t) {
        int at = sorted.size();
        sorted.add(t);
        while (at > 0 && before(t, sorted.get(at - 1))) {
            sorted.set(at, sorted.get(at - 1));
            at--;
        }
        sorted.set(at, t);
    }

    /** What stands equal keeps the order of the content. */
    private static boolean before(Tip a, Tip b) {
        return a.rank != b.rank ? a.rank > b.rank : a.crowns < b.crowns;
    }

    /** Another one if the age allows it, otherwise a better one. Of walls and roads there can be so many that it is the other way round. */
    private Tip idea(Village v, BuildingDef def, int era, long now) {
        boolean many = def.is("wall") || def.is(Land.YARD);
        Tip better = better(v, def, era, now);
        if (better != null && many) {
            return better;
        }
        Tip more = more(v, def, era);
        return more == null ? better : more;
    }

    private Tip more(Village v, BuildingDef def, int era) {
        int owned = 0;
        for (Village.Building b : v.buildings) {
            owned += b.type.equals(def.id) ? 1 : 0;
        }
        boolean room = owned < rules.allowed(v, def) && def.at(1).era <= era && (def.needs.isEmpty() || rules.standing(v, def.needs)) && rules.known(v, def);
        if (!room || def.group > 0 && rules.growth.wonder(v, def.group) != null) {
            return null;
        }
        return offer(def, 0, 1, rules.land.placePrice(v, def), rules.land.listPrice(v, def));
    }

    private Tip better(Village v, BuildingDef def, int era, long now) {
        int lowest = 0;
        int level = 0;
        for (Village.Building b : v.buildings) {
            int has = def.is(Land.ROAD) ? v.paved : b.level; // all roads get better together
            boolean rises = b.type.equals(def.id) && b.job == null && has < def.levels.size();
            if (rises && (lowest == 0 || has < level)) {
                lowest = b.id;
                level = has;
            }
        }
        boolean busy = def.is(Land.ROAD) ? v.paving != null : rules.occupied(v, def, now);
        if (lowest == 0 || busy || def.at(level + 1).era > era || def.at(level + 1).playerLevel > rules.playerLevel(v)) {
            return null;
        }
        Map<String, Long> price = rules.buildPrice(v, def, level + 1);
        Map<String, Long> other = rules.otherPrice(v, def, level + 1);
        return other != null && rather(v, other, price) ? offer(def, lowest, level + 1, other, def.at(level + 1).otherCost) : offer(def, lowest, level + 1, price, def.at(level + 1).cost);
    }

    /** Of two prices for the same: whether the town lacks less for the first one, or just as much and that one is lower. */
    private boolean rather(Village v, Map<String, Long> one, Map<String, Long> two) {
        long less = all(rules.haste.missing(v, two, 1)) - all(rules.haste.missing(v, one, 1));
        return less > 0 || less == 0 && all(one) < all(two);
    }

    /** Food and gold are worth the same, so they can be counted together. */
    private static long all(Map<String, Long> price) {
        long sum = 0;
        for (long n : price.values()) {
            sum += n;
        }
        return sum;
    }

    private static Tip offer(BuildingDef def, int building, int level, Map<String, Long> price, Map<String, Long> list) {
        Tip t = new Tip();
        t.def = def;
        t.building = building;
        t.level = level;
        t.price = price;
        t.list = list;
        return t;
    }

    /** The guide of a new town comes first. Then the citizens, without whom nobody works, what a quest asks for, and what feeds the town; the next age waits for the rest. */
    private int rank(Village v, BuildingDef def, int level) {
        if (def.category.equals("core")) {
            return 10;
        }
        QuestDef quest = asks(v, def, level);
        if (quest != null && quest.guide) {
            return 90;
        }
        if (def.id.equals("house")) {
            return 80;
        }
        if (quest != null) {
            return level > 1 ? 72 : 75;
        }
        if (def.is(Land.YARD) || def.is("wall")) {
            return 20;
        }
        if (def.group > 0) {
            return 30;
        }
        if (!def.at(level).produces.isEmpty()) {
            return 70;
        }
        if (def.is("storage")) {
            return 60;
        }
        if (def.category.equals("army")) {
            return 55;
        }
        if (def.is("trap")) {
            return 40;
        }
        return 50;
    }

    /** The first open quest that wants one more building of this kind, or a main quest that wants it to have a level it has not reached. */
    private QuestDef asks(Village v, BuildingDef def, int level) {
        for (QuestDef q : content.quests) {
            boolean about = q.about.equals(def.id);
            boolean counts = level > 1 ? about && q.main && q.level >= level
                    : q.stat.equals("built:" + def.id) || about && q.stat.equals("have") || q.stat.equals("wonders") && def.group > 0;
            if (counts && rules.agenda.open(v, q) && rules.agenda.progress(v, q) < rules.agenda.target(q)) {
                return q;
            }
        }
        return null;
    }
}
