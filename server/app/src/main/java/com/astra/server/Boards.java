package com.astra.server;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * What is the same for everybody and read by many, above all the leaderboards: read once and shown to all for some seconds. However many players look at once,
 * one of them asks the database. Every server has its own.
 *
 * <p>While one reads, the others are shown what was known before. Nobody who holds a line to the database waits here for somebody who still needs one, and the
 * lock is not {@code synchronized}: a virtual thread that waits for the database inside of that keeps a processor, and with few of them the whole server stands still.
 */
@Component
public class Boards {
    /** Whoever stands further back than this is told no exact place: counting everybody in front would take longer the more players there are. */
    static final int FURTHEST = 10_000;

    /** What was read, and until when it is shown without asking again. */
    private record Known(Object what, long until) {}

    private static final class Board {
        final ReentrantLock reading = new ReentrantLock();
        volatile Known known;
    }

    private final Map<String, Board> all = new ConcurrentHashMap<>();
    private final long keptNanos;

    Boards(AstraServer.Settings settings) {
        this.keptNanos = settings.boardMs() * 1_000_000L;
    }

    @SuppressWarnings("unchecked")
    <T> T get(String name, Supplier<T> read) {
        if (keptNanos <= 0) {
            return read.get();
        }
        Board b = all.computeIfAbsent(name, k -> new Board());
        Known k = b.known;
        if (late(k) < 0) {
            return (T) k.what;
        }
        if (!b.reading.tryLock()) {
            if (late(k) < keptNanos) {
                return (T) k.what; // somebody is reading it anew at this moment
            }
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                return read.get(); // on the line this one holds already
            }
            b.reading.lock();
        }
        try {
            k = b.known;
            if (late(k) >= 0) {
                k = new Known(read.get(), System.nanoTime() + keptNanos);
                b.known = k;
            }
            return (T) k.what;
        } finally {
            b.reading.unlock();
        }
    }

    /** For how long it should have been read anew; below 0: not yet. */
    private static long late(Known k) {
        return k == null ? Long.MAX_VALUE : System.nanoTime() - k.until;
    }

    /** It has changed, and this server knows it. */
    void forget(String name) {
        all.remove(name);
    }

    /** One more than there are rows, counted no further than {@link #FURTHEST}: a place beyond it only says that it is beyond. */
    static int place(JdbcClient db, String better, Object... params) {
        return place(db, FURTHEST, better, params);
    }

    /** The same, counted no further than this. */
    static int place(JdbcClient db, int furthest, String better, Object... params) {
        return 1 + db.sql("SELECT COUNT(*) FROM (" + better + " LIMIT " + furthest + ") more").params(params).query(Integer.class).single();
    }
}
