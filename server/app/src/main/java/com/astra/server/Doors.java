package com.astra.server;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Who may come in at all: nobody during maintenance, and nobody from a region where the game is not offered. The app has a screen for
 * either. Maintenance is the row in {@code pause}, so it holds for every server at once and needs no restart.
 */
@Component
class Doors {
    /** So long an answer about maintenance is good. It is asked for with every request otherwise. */
    private static final long GOOD_FOR_MS = 5_000;

    private record Pause(long from, long until, long readAt) {}

    private final JdbcClient db;
    private final Clock clock;
    private final String header;
    private final Set<String> blocked;
    private volatile Pause pause;

    Doors(JdbcClient db, Clock clock, AstraServer.Settings settings) {
        this.db = db;
        this.clock = clock;
        this.header = settings.region().header().strip();
        this.blocked = Arrays.stream(settings.region().blocked().split(",")).map(s -> s.strip().toUpperCase(Locale.ROOT)).filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        if (!blocked.isEmpty() && header.isEmpty()) {
            throw new IllegalStateException("ASTRA_BLOCKED_REGIONS needs ASTRA_REGION_HEADER: this server does not know by itself where somebody is");
        }
    }

    /** Refuses with the reason. A battle that is under way is always fought to its end. */
    void check(HttpServletRequest request, boolean underWay) {
        region(request);
        pause(underWay);
    }

    private void region(HttpServletRequest request) {
        String region = blocked.isEmpty() ? null : request.getHeader(header);
        if (region != null && blocked.contains(region.strip().toUpperCase(Locale.ROOT))) {
            throw new ApiException(HttpStatus.UNAVAILABLE_FOR_LEGAL_REASONS, "REGION_BLOCKED");
        }
    }

    void pause(boolean underWay) {
        long now = clock.millis();
        Pause p = pause;
        if (p == null || now - p.readAt >= GOOD_FOR_MS || now < p.readAt) {
            p = pause = db.sql("SELECT from_at, until_at FROM pause").query((r, n) -> new Pause(r.getLong(1), r.getLong(2), now)).single();
        }
        if (!underWay && p.from <= now && now < p.until) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MAINTENANCE", p.until - now);
        }
    }
}
