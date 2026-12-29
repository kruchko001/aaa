package com.astra.server;

import java.time.Clock;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Closes battles whose player never came back and keeps the clock of world wars, events, seasons and gauntlets. Safe to run on several servers at once. */
@Component
public class Sweeper {
    private static final Logger LOG = LoggerFactory.getLogger(Sweeper.class);
    private static final int PER_RUN = 200;

    private final Battles battles;
    private final Wars wars;
    private final Parliament parliament;
    private final Alliances alliances;
    private final Live live;
    private final Seasons seasons;
    private final Tournament tournament;
    private final Letters letters;
    private final Links links;
    private final Watch watch;
    private final Limits limits;
    private final Moves moves;
    private final Abroad abroad;
    private final Clock clock;

    Sweeper(Battles battles, Wars wars, Parliament parliament, Alliances alliances, Live live, Seasons seasons, Tournament tournament, Letters letters, Links links, Watch watch, Limits limits,
            Moves moves, Abroad abroad, Clock clock) {
        this.battles = battles;
        this.wars = wars;
        this.parliament = parliament;
        this.alliances = alliances;
        this.live = live;
        this.seasons = seasons;
        this.tournament = tournament;
        this.letters = letters;
        this.links = links;
        this.watch = watch;
        this.limits = limits;
        this.moves = moves;
        this.abroad = abroad;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${astra.sweep-ms}")
    void sweep() {
        try {
            for (int i = 0; i < PER_RUN && battles.settleOneAbandoned(); i++) {
                LOG.info("settled an abandoned battle");
            }
            battles.tidy();
            long now = clock.millis();
            for (BooleanSupplier old : List.<BooleanSupplier>of(battles::tidyOld, battles::tidyBooks, battles::tidyAnswers, wars::tidyOne, live::tidyOne, () -> letters.tidyOne(now))) {
                for (int i = 0; i < PER_RUN && old.getAsBoolean(); i++) {
                    LOG.debug("more of long ago");
                }
            }
            parliament.tidy(now);
            alliances.tidy(now);
            seasons.tidy(now);
            links.tidy(now);
            limits.tidy(now);
            watch.write();
            watch.tidy(now);
        } catch (RuntimeException e) {
            LOG.error("sweep failed, next one in a moment", e);
        }
    }

    /** Moves the wars on. Every step is a transaction of its own, so one that fails holds back nothing else. */
    @Scheduled(fixedDelayString = "${astra.sweep-ms}")
    void turnTheWars() {
        turn(List.of(wars::pairOne, wars::beginOne, wars::barbarianAttack, wars::endOne, wars::payOne));
    }

    /** The next event when one is over, the ranks of the season, what glory loses with time, and the Medals of alliances. */
    @Scheduled(fixedDelayString = "${astra.sweep-ms}")
    void turnTheEvents() {
        turn(List.of(live::turn, seasons::rankAll, tournament::turnOne, tournament::fadeOne, alliances::addUpOne));
    }

    /** Towns on their way to another unit, and friends in other units. */
    @Scheduled(fixedDelayString = "${astra.sweep-ms}")
    void lookAbroad() {
        turn(List.of(moves::deliverOne, abroad::askForAFriend));
    }

    private static void turn(List<BooleanSupplier> steps) {
        for (BooleanSupplier step : steps) {
            try {
                for (int i = 0; i < PER_RUN && step.getAsBoolean(); i++) {
                    // one more
                }
            } catch (RuntimeException e) {
                LOG.error("a step of the clock failed, next try in a moment", e);
            }
        }
    }
}
