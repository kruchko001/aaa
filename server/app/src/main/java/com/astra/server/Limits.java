package com.astra.server;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * How many requests an account may make. At rest the app sends one every few seconds, in the thick of it two in a second; whoever
 * sends many more is not our app. Every server counts for itself, in memory. Limits by address belong in front of the service.
 */
@Component
public class Limits {
    private static final class Purse {
        double left;
        long at;
    }

    /** So many new towns from other units one server takes in a second. */
    private static final int FOUNDED_PER_SECOND = 20;

    private long second;
    private int founded;
    private final Map<Long, Purse> purses = new ConcurrentHashMap<>();
    private final Clock clock;
    /** What comes back in a second, and what can be used up at once. Not above 0: no limit. */
    volatile AstraServer.Limit limit;

    Limits(AstraServer.Settings settings, Clock clock) {
        this.limit = settings.limit();
        this.clock = clock;
    }

    /** One more request. False if there have been too many. */
    boolean take(long account) {
        AstraServer.Limit now = limit;
        if (now.perSecond() <= 0) {
            return true;
        }
        long at = clock.millis();
        Purse p = purses.computeIfAbsent(account, k -> {
            Purse full = new Purse();
            full.left = now.burst();
            full.at = at;
            return full;
        });
        synchronized (p) {
            p.left = Math.min(now.burst(), p.left + Math.max(0, at - p.at) * now.perSecond() / 1000.0);
            p.at = at;
            if (p.left < 1) {
                return false;
            }
            p.left--;
            return true;
        }
    }

    /** Whether one more town that another unit sends may be founded here now. If very many begin at once, all units take their part. */
    synchronized boolean founds() {
        long at = clock.millis() / 1000;
        if (at != second) {
            second = at;
            founded = 0;
        }
        return ++founded <= FOUNDED_PER_SECOND;
    }

    /** Forgets whoever has been quiet for long enough to have everything back. */
    void tidy(long now) {
        AstraServer.Limit l = limit;
        purses.values().removeIf(p -> l.perSecond() <= 0 || now - p.at > l.burst() * 1000L / l.perSecond());
    }
}
