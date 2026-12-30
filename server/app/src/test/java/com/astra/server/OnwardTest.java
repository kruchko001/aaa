package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The server's clock while somebody turns that of the computer. */
class OnwardTest {
    private static final long MINUTE = 60_000L, HOUR = 60 * MINUTE, DAY = 24 * HOUR, START = 1_800_000_000_000L;

    private final AtomicLong computer = new AtomicLong(START);
    private final AtomicLong steady = new AtomicLong(-5_000_000_000L); // it may begin anywhere, also below zero
    private final Onward clock = new Onward(computer::get, steady::get);

    private void pass(long ms) {
        computer.addAndGet(ms);
        steady.addAndGet(ms * 1_000_000);
    }

    @Test
    void itFollowsTheComputer() {
        for (long ms : new long[] {0, 1, 49, 50, 999, HOUR, 400 * DAY}) {
            pass(ms);
            assertEquals(computer.get(), clock.millis());
            assertEquals(computer.get(), clock.instant().toEpochMilli());
        }
        computer.addAndGet(DAY); // set forward, or the computer has slept
        assertEquals(computer.get(), clock.millis(), "at once");
    }

    /** What has happened never lies in the future, and time goes on. */
    @Test
    void setBackItGoesOnSlowerUntilTheComputerHasCaughtUp() {
        for (long back : new long[] {3, 5_000, 20_000, HOUR, DAY}) {
            long before = clock.millis();
            computer.addAndGet(-back);
            assertEquals(before, clock.millis(), "it does not go back");
            long last = before;
            for (int i = 0; i < 180; i++) {
                pass(1_000);
                long now = clock.millis();
                assertTrue(now - last >= 980, "it never stands still");
                last = now;
            }
            // whoever has begun a battle before can hand it in: the longest one takes three minutes, and its orders may be five seconds early
            assertTrue(last - before >= 180_000 - 5_000 + 1_000, () -> "after a step back of " + back);
            pass(back * Onward.SLOWER - Math.min(180_000, back * Onward.SLOWER) + 1_000);
            assertEquals(computer.get(), clock.millis(), "an hour takes fifty of them, a day fifty days");
        }
    }

    @Test
    void severalStepsBackAndForth() {
        long last = clock.millis();
        Random dice = new Random(7);
        for (int i = 0; i < 20_000; i++) {
            pass(dice.nextInt(200));
            if (dice.nextInt(1_000) == 0) {
                computer.addAndGet((dice.nextInt(3) - 1) * (long) dice.nextInt(100_000));
            }
            long now = clock.millis();
            assertTrue(now >= last && now >= computer.get());
            last = now;
        }
    }

    /** Another server is further, or this one was before it was started anew. */
    @Test
    void itDoesNotFallBehindTheOthers() {
        clock.notBefore(START - HOUR);
        assertEquals(START, clock.millis());
        clock.notBefore(START + HOUR);
        assertEquals(START + HOUR, clock.millis());
        pass(100_000);
        assertEquals(START + HOUR + 98_000, clock.millis());
    }

    @Test
    void whoeverAsksLaterIsToldNoEarlierTime() {
        Onward real = new Onward(() -> System.currentTimeMillis() - (System.nanoTime() / 20_000_000 % 3) * 400, System::nanoTime); // jumps back again and again
        AtomicLong latest = new AtomicLong();
        long wrong = IntStream.range(0, 400_000).parallel().filter(i -> {
            long before = latest.get();
            long now = real.millis();
            latest.accumulateAndGet(now, Math::max);
            return now < before;
        }).count();
        assertEquals(0, wrong);
    }

    /** Whoever reads another clock sees what has just happened in the future once this one is ahead. How long something takes is measured with nanoTime. */
    @Test
    void nobodyReadsAnotherClock() throws IOException {
        Pattern other = Pattern.compile("currentTimeMillis|Clock\\.system|Instant\\.now|new Date\\(\\)|Local(Date|Time|DateTime)\\.now|(Zoned|Offset)DateTime\\.now|Calendar\\.getInstance"
                + "|(?i)\\bNOW\\(\\d?\\)|CURRENT_TIMESTAMP|UNIX_TIMESTAMP|UTC_TIMESTAMP|SYSDATE|CURDATE");
        List<String> found = new ArrayList<>();
        for (String root : List.of("src/main/java", "../core/src/main/java")) {
            try (Stream<Path> files = Files.walk(Path.of(root))) {
                for (Path f : files.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                    Files.readAllLines(f).stream().filter(line -> other.matcher(line).find()).forEach(line -> found.add(f.getFileName() + ": " + line.strip()));
                }
            }
        }
        assertEquals(List.of("AstraServer.java: Onward clock = new Onward(System::currentTimeMillis, System::nanoTime);",
                "Bell.java: private static final String NOW = \"CAST(UNIX_TIMESTAMP(NOW(3)) * 1000 AS SIGNED)\";"), found, "which servers are there they ask the clock they share, that of the database");
    }
}
