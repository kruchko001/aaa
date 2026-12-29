package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** A place on the ladder of alliances that has to be defended. */
class GloryTest {
    static final Glory GLORY = new Glory(CONTENT);

    @Test
    void eightDivisionsWithFiveStarsEach() {
        assertEquals(40, GLORY.last());
        int before = 1000;
        for (int star = 1; star <= GLORY.last(); star++) {
            int from = GLORY.from(star);
            assertTrue(from > before, "star " + star);
            assertEquals(star, GLORY.star(from));
            assertEquals(star - 1, GLORY.star(from - 1), "just below star " + star);
            assertEquals(List.of(1001, 20160), List.of(GLORY.from(1), GLORY.from(36)));
            before = from;
            if (GLORY.starsIn(star) == 1) {
                assertEquals(CONTENT.alliances.divisions.get(GLORY.division(star)).stars.get(0), from);
            }
        }
        assertEquals(GLORY.last(), GLORY.star(1_000_000));
        assertEquals(0, GLORY.star(GLORY.before()), "before the first win");
    }

    /** Five stars fall to three, four to two, fewer and the last division to 160 above the first one. */
    @Test
    void whatAGauntletTakes() {
        for (int star = 1; star <= GLORY.last(); star++) {
            int glory = GLORY.from(star) + 7;
            int first = GLORY.division(star) * 5 + 1;
            boolean high = GLORY.starsIn(star) > 3 && GLORY.division(star) < 7;
            assertEquals(high ? GLORY.from(star - 2) : Math.min(glory, GLORY.from(first) + 160), GLORY.fallen(glory, 1, 1), "from star " + star);
            assertEquals(GLORY.division(star) == 0 ? GLORY.fallen(glory, 1, 1) : GLORY.from(first - 5) + 160, GLORY.fallen(glory, 1, 0), "no new star");
            assertEquals(1000, GLORY.fallen(glory, 0, 0), "no war at all");
        }
        assertEquals(1000, GLORY.fallen(1000, 1, 0));
    }

    @Test
    void withoutWarsGloryFallsToTheBeginningOfTheDivision() {
        assertEquals(11_300 + 160, GLORY.faded(14_005));
        assertEquals(11_340, GLORY.faded(11_340), "that close to it nothing is lost");
        assertEquals(1000, GLORY.faded(1_400));
        assertEquals(1000, GLORY.faded(1000));
    }

    /** Fifteen against fifteen between the Gunpowder and the Enlightenment Age. The research saw +262 and -239 before one war and +134 and -303 before another. */
    @Test
    void biggerWarsAndMoreAdvancedMembersPutMoreAtStake() {
        int watched = GLORY.stake(30, 285);
        assertEquals(262, GLORY.worth("win", watched, 5_000, 5_000, 2));
        assertEquals(-269, GLORY.worth("loss", watched, 5_000, 5_000, 0));
        assertEquals(140, GLORY.worth("win", watched, 9_000, 1_000, 1));
        assertTrue(GLORY.stake(100, 950) > 3 * watched);
        assertTrue(GLORY.stake(30, 30 * 18) > watched);
        assertTrue(GLORY.stake(20, 20 * 4) < watched);
    }

    @Test
    void warsBringGloryAndASecondWinInARowTwice() {
        int stake = 262;
        assertEquals(181, GLORY.worth("win", stake, 5_000, 5_000, 1));
        assertEquals(262, GLORY.worth("win", stake, 5_000, 5_000, 9), "a hundred of it only once");
        assertTrue(GLORY.worth("win", stake, 5_000, 9_000, 1) > 181, "a stronger one is worth more");
        assertEquals(0, GLORY.worth("draw", stake, 5_000, 9_000, 0));
        int loss = GLORY.worth("loss", stake, 5_000, 5_000, 0);
        assertTrue(GLORY.worth("loss", stake, 5_000, 9_000, 0) > loss, "losing to a stronger one costs less");
        assertTrue(GLORY.worth("loss", stake, 9_000, 5_000, 0) < loss);
        assertEquals(-9, GLORY.worth("loss", stake, 1_010, 1_010, 0), "nobody leaves the tournament again");
        assertEquals(0, GLORY.worth("loss", stake, 1_000, 1_000, 0), "or loses what they do not have");
    }

    /** A gauntlet lasts 84 days, three seasons of 28. */
    @Test
    void gauntletsFollowTheSeasons() {
        assertEquals(84, CONTENT.season.days * CONTENT.alliances.tournament.gauntlet);
        assertEquals(7, GLORY.gauntlet(21));
        assertEquals(7, GLORY.gauntlet(23));
        assertEquals(8, GLORY.gauntlet(24));
        assertEquals(24, GLORY.nextFrom(21));
        assertEquals(27, GLORY.nextFrom(24));
    }
}
