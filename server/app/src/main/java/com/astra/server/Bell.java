package com.astra.server;

import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Rings when something has happened that a player did not do themselves: an attack begins, somebody writes on the board, the war goes on. A ring says only where to look, in one
 * byte; the app then asks as it always does. So nothing depends on it: a ring that gets lost is made good by the next regular look, and what an app is told comes from one place.
 *
 * <p>It rings only once the transaction is through, or the app would look too early. What happens within a moment rings together. If there are other servers on the same
 * database, they are told through the table {@code ring}, because nobody knows which of them has the line to a player.
 */
@Component
class Bell {
    /** The town, the board of the alliance, the war. The app knows the same numbers. */
    static final int TOWN = 1, BOARD = 2, WAR = 4;

    /** The line to one player. */
    interface Ear {
        void ring(int bits);

        void close();
    }

    private static final Logger LOG = LoggerFactory.getLogger(Bell.class);
    private static final char PLAYER = 'p', ALLIANCE = 'a', FIGHT = 'w';
    private static final int TOGETHER = 500;
    private static final long GATHER_MS = 50;
    /** By the clock of the database. A server that has said nothing for so long is gone. */
    private static final long GONE_MS = 20_000, KEEP_MS = 60_000;
    /** Numbers are given before the rows can be seen: so long somebody may still be behind with a lower one. */
    private static final long LATE_NANOS = 5_000_000_000L;
    private static final String NOW = "CAST(UNIX_TIMESTAMP(NOW(3)) * 1000 AS SIGNED)";

    private record Ring(char kind, long id, long but) {}

    private record Struck(Ring ring, int bits) {}

    private final JdbcClient db;
    private final Around around;
    private final Onward clock;
    private final String name = Slim.sum(Accounts.newSecret().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    private final Map<Long, Ear> ears = new ConcurrentHashMap<>();
    private final LinkedBlockingQueue<Struck> struck = new LinkedBlockingQueue<>();
    private final ThreadLocal<Long> doing = new ThreadLocal<>();
    private final Thread ringer = Thread.ofVirtual().name("bell").unstarted(this::ringOn);
    private volatile boolean others;
    private final ReentrantLock hearing = new ReentrantLock();
    /** The rings of other servers up to this number have been heard, and these beyond it, with the time. */
    private long heard = -1;
    private final TreeMap<Long, Long> lately = new TreeMap<>();

    Bell(JdbcClient db, Around around, Onward clock) {
        this.db = db;
        this.around = around;
        this.clock = clock;
        ringer.start();
    }

    @PreDestroy
    void stop() {
        ringer.interrupt();
    }

    // ------------------------------------------------------------------ who listens

    /** One line for each player: a new one takes the place of the last. */
    void listen(long account, Ear ear) {
        Ear before = ears.put(account, ear);
        if (before != null) {
            before.close();
        }
    }

    void leave(long account, Ear ear) {
        ears.remove(account, ear);
    }

    int listeners() {
        return ears.size();
    }

    // ------------------------------------------------------------------ ringing

    /** What happens in {@code work} is done by this player. They get the answer to it and need no bell. */
    void by(long account, Runnable work) {
        doing.set(account);
        try {
            work.run();
        } finally {
            doing.remove();
        }
    }

    void town(long account) {
        strike(new Struck(new Ring(PLAYER, account, 0), TOWN));
    }

    /** For everybody in it, except for whoever has done it. */
    void alliance(long alliance, int bits) {
        Long who = doing.get();
        strike(new Struck(new Ring(ALLIANCE, alliance, who == null ? 0 : who), bits));
    }

    /** For both sides. */
    void war(long war) {
        strike(new Struck(new Ring(FIGHT, war, 0), WAR));
    }

    private void strike(Struck s) {
        if (ears.isEmpty() && !others) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            struck.add(s);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                struck.add(s);
            }
        });
    }

    private void ringOn() {
        List<Struck> some = new ArrayList<>();
        while (true) {
            try {
                some.add(struck.take());
                Thread.sleep(GATHER_MS);
                struck.drainTo(some);
                Map<Ring, Integer> all = new HashMap<>();
                some.forEach(s -> all.merge(s.ring, s.bits, (a, b) -> a | b));
                tell(all);
                ring(all);
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                LOG.warn("a bell was not rung, everybody looks by themselves soon: {}", e.getMessage());
            } finally {
                some.clear();
            }
        }
    }

    private void ring(Map<Ring, Integer> all) {
        if (ears.isEmpty()) {
            return;
        }
        Map<Long, Integer> bits = new HashMap<>();
        all.forEach((r, b) -> {
            if (r.kind == PLAYER) {
                bits.merge(r.id, b, (x, y) -> x | y);
            }
        });
        gather(all, ALLIANCE, "SELECT alliance_id, account_id FROM alliance_member WHERE alliance_id IN (", bits);
        gather(all, FIGHT, "SELECT a.war_id, m.account_id FROM alliance a JOIN alliance_member m ON m.alliance_id = a.id WHERE a.war_id IN (", bits);
        bits.forEach((account, b) -> {
            Ear ear = ears.get(account);
            if (ear != null) {
                around.forget(account);
                ear.ring(b);
            }
        });
    }

    /** Whom the rings of this kind are for. */
    private void gather(Map<Ring, Integer> all, char kind, String who, Map<Long, Integer> bits) {
        Map<Long, List<Ring>> of = all.keySet().stream().filter(r -> r.kind == kind).collect(Collectors.groupingBy(Ring::id));
        if (of.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>(of.keySet());
        for (int from = 0; from < ids.size(); from += Coach.SEATS) {
            List<Object> part = new ArrayList<>(ids.subList(from, Math.min(ids.size(), from + Coach.SEATS)));
            while (part.size() < Coach.rows(part.size())) { // few different questions, so that the database knows them
                part.add(0L);
            }
            db.sql(who + String.join(", ", Collections.nCopies(part.size(), "?")) + ")").params(part).query(r -> {
                long account = r.getLong(2);
                for (Ring ring : of.get(r.getLong(1))) {
                    if (ring.but != account) {
                        bits.merge(account, all.get(ring), (x, y) -> x | y);
                    }
                }
            });
        }
    }

    // ------------------------------------------------------------------ several servers

    private void tell(Map<Ring, Integer> all) {
        if (!others) {
            return;
        }
        List<Map.Entry<Ring, Integer>> rows = new ArrayList<>(all.entrySet());
        for (int from = 0; from < rows.size(); from += TOGETHER) {
            List<Map.Entry<Ring, Integer>> part = rows.subList(from, Math.min(rows.size(), from + TOGETHER));
            List<Object> values = new ArrayList<>();
            part.forEach(e -> Collections.addAll(values, name, "" + e.getKey().kind, e.getKey().id, e.getKey().but, e.getValue()));
            db.sql("INSERT INTO ring (at, server, kind, target, but, bits) VALUES " + String.join(", ", Collections.nCopies(part.size(), "(" + NOW + ", ?, ?, ?, ?, ?)")))
                    .params(values).update();
        }
    }

    /** Says that this server is there and how late it is here, and finds out whether others are there and whether it is later with them. */
    @Scheduled(fixedDelay = 5_000)
    void meet() {
        try {
            others = met();
        } catch (RuntimeException e) { // the database is away for a moment, and others say so loudly enough
            LOG.debug("no other server can be asked for", e);
        }
    }

    private boolean met() {
        db.sql("INSERT INTO server_here (name, at, clock) VALUES (?, " + NOW + ", ?) ON DUPLICATE KEY UPDATE at = VALUES(at), clock = VALUES(clock)").params(name, clock.millis()).update();
        clock.notBefore(db.sql("SELECT MAX(clock) FROM server_here").query(Long.class).single());
        boolean now = db.sql("SELECT COUNT(*) FROM server_here WHERE name <> ? AND at > " + NOW + " - " + GONE_MS).param(name).query(Integer.class).single() > 0;
        if (now) {
            db.sql("DELETE FROM ring WHERE at < " + NOW + " - " + KEEP_MS + " LIMIT 5000").update();
            db.sql("DELETE FROM server_here WHERE at < " + NOW + " - " + KEEP_MS).update();
        }
        return now;
    }

    @Scheduled(fixedDelay = 500)
    void hear() {
        hearing.lock(); // not synchronized: a virtual thread would keep a processor while it waits for the database
        try {
            listenToOthers();
        } catch (RuntimeException e) {
            LOG.debug("the other servers cannot be heard", e);
        } finally {
            hearing.unlock();
        }
    }

    private void listenToOthers() {
        if (!others) {
            heard = -1;
            return;
        }
        if (heard < 0) {
            heard = db.sql("SELECT COALESCE(MAX(id), 0) FROM ring").query(Long.class).single();
            lately.clear();
            return;
        }
        long now = System.nanoTime();
        Map<Ring, Integer> all = new HashMap<>();
        db.sql("SELECT id, kind, target, but, bits, server FROM ring WHERE id > ?").param(heard).query(r -> {
            if (lately.putIfAbsent(r.getLong(1), now) == null && !name.equals(r.getString(6))) {
                all.merge(new Ring(r.getString(2).charAt(0), r.getLong(3), r.getLong(4)), r.getInt(5), (a, b) -> a | b);
            }
        });
        while (!lately.isEmpty() && now - lately.firstEntry().getValue() > LATE_NANOS) {
            heard = lately.pollFirstEntry().getKey();
        }
        ring(all);
    }

    /** As if another server were there, or none. Only for tests. */
    void pretend(boolean others) {
        this.others = others;
    }
}
