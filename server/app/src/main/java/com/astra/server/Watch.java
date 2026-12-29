package com.astra.server;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * What the server notices about the devices of its players. It decides every result itself, so nothing here changes a town or
 * a battle, and nobody is punished by it: the people who run the game see whom to look at first (the view {@code suspect}), and
 * where our own app goes wrong. Notes are gathered in memory and written down with the next sweep, so a flood of them costs
 * nothing; a crash loses the last seconds.
 */
@Service
public class Watch {
    /** The device claims another result than the server has computed. */
    static final String DIFFERS = "differs";
    /** A battle with orders the rules forbid. Our app never sends one. */
    static final String FORBIDDEN = "forbidden";
    /** Orders from a step that the battle could not have reached yet. */
    static final String FUTURE = "future";
    /** A battle that took much longer than its steps: stopped to think, or a device that is far too slow. */
    static final String SLOW = "slow";
    /** Orders that came long after their step, all at once: held back while others were tried out, or a phone without a connection. */
    static final String HELD = "held";
    /** Actions the rules refused. Our app asks the same rules first, so there are few of them. */
    static final String REFUSED = "refused";
    /** Requests beyond the limit. */
    static final String FLOOD = "flood";
    /** In which hours of the day something was done. */
    static final String HOURS = "hours";
    /** Told by the device itself: the game stopped after an error. */
    static final String STOPPED = "stopped";
    /** Told by the device itself: a replay came out differently from its battle. */
    static final String REPLAY = "replay";

    private static final long HOUR_MS = 3_600_000L;
    private static final int KEPT_DAYS = 30;
    private static final int TOGETHER = 500;
    private static final int LONGEST_NOTE = 400;

    private record Key(long account, int day, String kind) {}

    private static final class Count {
        int times;
        long at;
        String note = "";
    }

    private final JdbcClient db;
    private final Clock clock;
    private Map<Key, Count> fresh = new HashMap<>();
    private final Set<Long> active = new HashSet<>();
    private long hour;

    Watch(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    void note(long account, String kind, String note) {
        add(account, kind, 1, note, clock.millis());
    }

    /** Somebody is doing something. One note in an hour is enough. */
    synchronized void active(long account) {
        long now = clock.millis();
        if (hour != now / HOUR_MS) {
            hour = now / HOUR_MS;
            active.clear();
        }
        if (active.add(account)) {
            add(account, HOURS, 1 << (int) (hour % 24), "", now);
        }
    }

    private synchronized void add(long account, String kind, int times, String note, long now) {
        Count c = fresh.computeIfAbsent(new Key(account, (int) (now / HOUR_MS / 24), kind), k -> new Count());
        c.times = kind.equals(HOURS) ? c.times | times : c.times + times;
        c.at = now;
        c.note = note;
    }

    /** What a device tells about its own errors. It is only written down: a device can claim anything. */
    public void report(long account, Api.Report r) {
        if (r.text() == null || !(STOPPED.equals(r.kind()) || REPLAY.equals(r.kind()))) {
            throw ApiException.badRequest();
        }
        String text = r.text().replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        if (r.battle() > 0) {
            text = "battle " + r.battle() + ": " + text;
        }
        note(account, r.kind(), text.substring(0, Math.min(LONGEST_NOTE, text.length())));
    }

    /** Writes down what has been gathered. */
    @PreDestroy
    void write() {
        Map<Key, Count> some;
        synchronized (this) {
            some = fresh;
            fresh = new HashMap<>();
        }
        List<Object[]> rows = new ArrayList<>();
        some.forEach((k, c) -> rows.add(new Object[] {k.account, k.day, k.kind, c.times, c.at, c.note}));
        rows.sort(Comparator.comparingLong(row -> (Long) row[0])); // two servers never wait for each other
        for (int from = 0; from < rows.size(); from += TOGETHER) {
            Many.insert(db, "INSERT IGNORE INTO watch (account_id, day, kind, times, last_at, note) VALUES ", rows.subList(from, Math.min(rows.size(), from + TOGETHER)), """
                     AS n ON DUPLICATE KEY UPDATE times = IF(n.kind = 'hours', watch.times | n.times, watch.times + n.times), last_at = n.last_at, note = n.note""");
        }
    }

    void tidy(long now) {
        db.sql("DELETE FROM watch WHERE day < ? LIMIT 5000").param(now / HOUR_MS / 24 - KEPT_DAYS).update();
    }
}
