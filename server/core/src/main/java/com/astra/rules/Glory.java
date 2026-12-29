package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.AllianceDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.TournamentDef;

/**
 * The Tournament of Glory. Glory puts an alliance into a division and gives it some stars there; stars are counted here through
 * all divisions, from 1 on; an alliance that has not won a World War yet stands before the first one and has none. Only a World War brings
 * glory. It falls again at the end of every gauntlet and while no war is fought.
 */
public final class Glory {
    /** So much more or less glory on the other side is worth one percent more or less in a war, up to a limit. */
    private static final int APART = 100;
    private static final int MOST_MORE = 80;
    private static final int MOST_LESS = 50;

    private final AllianceDef def;
    private final TournamentDef rules;

    public Glory(Content content) {
        this.def = content.alliances;
        this.rules = def.tournament;
    }

    /** Counted from 0. */
    public int division(int star) {
        return (star - 1) / rules.stars;
    }

    /** One to five. */
    public int starsIn(int star) {
        return (star - 1) % rules.stars + 1;
    }

    /** The very last star there is. */
    public int last() {
        return def.divisions.size() * rules.stars;
    }

    /** The glory at which a star begins. */
    public int from(int star) {
        return def.divisions.get(division(star)).stars.get(starsIn(star) - 1);
    }

    /** What an alliance has before its first win: one less than the first star asks for. */
    public int before() {
        return from(1) - 1;
    }

    /** Whoever is in the tournament stays in it. */
    private int least(int glory) {
        return Math.min(glory, from(1));
    }

    /** 0 before the first win. */
    public int star(int glory) {
        if (glory < from(1)) {
            return 0;
        }
        int star = 1;
        while (star < last() && from(star + 1) <= glory) {
            star++;
        }
        return star;
    }

    /**
     * What is left when a gauntlet ends. {@code wars} is how many World Wars were begun in it: without any an alliance starts anew. {@code won} is how many new stars it has reached: with too
     * few it goes down a division. Otherwise it stays in its own and falls by two stars, or to a little above the first one; in the last division everybody does that.
     */
    public int fallen(int glory, int wars, int won) {
        int star = star(glory);
        if (star == 0 || wars == 0) {
            return Math.min(glory, before());
        }
        int division = division(star);
        if (won < rules.leastStars && division > 0) {
            return low(division - 1);
        }
        boolean high = starsIn(star) > rules.low && division < def.divisions.size() - 1;
        return high ? from(star - rules.fall) : Math.min(glory, low(division));
    }

    /** A little above the beginning of a division. */
    private int low(int division) {
        return from(division * rules.stars + 1) + rules.above;
    }

    /** What is left after too many days without a World War. */
    public int faded(int glory) {
        int star = star(glory);
        return star == 0 ? glory : division(star) == 0 ? before() : Math.min(glory, low(division(star)));
    }

    /** What a war is about: more the more members fight in it, and the more advanced they are. {@code people} are those of both sides, {@code eras} the sum of their ages. */
    public int stake(int people, int eras) {
        return (people * def.gloryMember + eras) / 2;
    }

    /**
     * What a war brings or takes, for an even one the whole stake or a part of it. Beating somebody with more glory is worth more, losing to them costs less. {@code wins} is how many wins
     * in a row this one makes; from the second on a win counts twice, but for the part that is the same for every win. A draw changes nothing.
     */
    public int worth(String result, int stake, int mine, int theirs, int wins) {
        int usual = stake * def.glory.get(result) / 100;
        int apart = Math.max(-MOST_LESS, Math.min(MOST_MORE, (theirs - mine) / APART));
        if (result.equals("win")) {
            return rules.always + usual * (100 + apart) / 100 * (wins >= rules.streak ? 2 : 1);
        }
        return result.equals("draw") ? usual : Math.max(least(mine) - mine, Math.min(-1, usual * (100 - apart) / 100));
    }

    /** What reaching this star brings to a member whose town is of this age, once in a gauntlet. */
    public RewardDef reward(int star, int era) {
        return Goods.tier(rules.rewards.get(division(star)).get(starsIn(star) - 1), era);
    }

    /** Seasons are numbered through; so are gauntlets, each of which is some seasons long. */
    public int gauntlet(int season) {
        return season / rules.gauntlet;
    }

    /** The first season of the next gauntlet. */
    public int nextFrom(int season) {
        return (gauntlet(season) + 1) * rules.gauntlet;
    }
}
