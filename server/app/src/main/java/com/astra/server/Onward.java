package com.astra.server;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The time of this computer, but it never goes back. Computers' clocks are corrected, and if one was ahead, what has happened would lie in the future: battles could not be
 * handed in, stores would not fill, days would come twice. So the game goes on from where it was, a little slower, until the computer has caught up: for every minute it was
 * ahead that takes 50, for an hour two days, for a day seven weeks. A clock that is set forward is followed at once; for the towns that is like a time without the server.
 */
final class Onward extends Clock {
    private static final Logger LOG = LoggerFactory.getLogger(Onward.class);
    /** One part in so many is left out meanwhile. The longest battle loses 3.6 seconds by it, and its orders may be 5 seconds early (Battles.PACE_SLACK_MS). */
    static final int SLOWER = 50;
    /** What is worth a line in the log. */
    private static final long NOTICED_MS = 1_000;

    private final LongSupplier computer;
    private final LongSupplier steady;
    private long told;
    private long toldAt;
    private boolean ahead;

    /** {@code computer} in milliseconds, {@code steady} in nanoseconds: it goes on evenly, whatever the clock is set to. */
    Onward(LongSupplier computer, LongSupplier steady) {
        this.computer = computer;
        this.steady = steady;
        told = computer.getAsLong();
        toldAt = steady.getAsLong();
    }

    @Override
    public synchronized long millis() {
        long now = computer.getAsLong();
        long nanos = steady.getAsLong();
        long passed = (nanos - toldAt) / 1_000_000;
        long least = told + passed - passed / SLOWER;
        if (now < least) {
            if (!ahead && least - now >= NOTICED_MS) {
                ahead = true;
                LOG.warn("the clock of this computer is {} seconds behind the time the game has reached: the game goes on from there, {} percent slower, until it has caught up",
                        (least - now) / 1000, 100 / SLOWER);
            }
            return least;
        }
        if (ahead) {
            ahead = false;
            LOG.info("the clock of this computer has caught up with the game");
        }
        told = now;
        toldAt = nanos;
        return now;
    }

    /** Another server of this game, or the one before this one, had already come so far. */
    synchronized void notBefore(long time) {
        if (time > millis()) {
            told = time;
            toldAt = steady.getAsLong();
        }
    }

    @Override
    public Instant instant() {
        return Instant.ofEpochMilli(millis());
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    /** The game knows no other. */
    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
