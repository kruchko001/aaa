package com.astra.server;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Gives towns, alliances and battles their numbers. A number says from which unit it comes, so nothing in one unit ever has the number of something in
 * another. A server takes many at once and hands them out from memory; those it has left when it stops are never used.
 */
@Component
class Numbers {
    static final String ACCOUNT = "account", ALLIANCE = "alliance", BATTLE = "battle";
    private static final int AT_ONCE = 1_000;
    private static final Logger LOG = LoggerFactory.getLogger(Numbers.class);

    private static final class Block {
        final ReentrantLock lock = new ReentrantLock();
        long next;
        long end;
        /** Where the block after this one begins, 0: not fetched yet. */
        long after;
        boolean fetching;
    }

    private final JdbcClient db;
    private final TransactionTemplate alone;
    private final Map<String, Block> blocks = new ConcurrentHashMap<>();

    Numbers(JdbcClient db, PlatformTransactionManager transactions, AstraServer.Settings settings) {
        this.db = db;
        this.alone = new TransactionTemplate(transactions);
        this.alone.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        settle(settings.unit().number());
        for (String name : new String[] {ACCOUNT, ALLIANCE, BATTLE}) {
            long first = settings.unit().number() * Units.SPAN;
            long used = db.sql("SELECT COALESCE(MAX(id), ?) FROM " + name + " WHERE id BETWEEN ? AND ?").params(first, first, first + Units.SPAN - 1).query(Long.class).single();
            db.sql("INSERT IGNORE INTO sequence (name, next) VALUES (?, ?)").params(name, used + 1).update();
            Block b = new Block();
            b.next = fetch(name);
            b.end = b.next + AT_ONCE;
            blocks.put(name, b);
        }
    }

    /** A database belongs to one unit for ever. Whoever mixes them up is stopped before anything is written. */
    private void settle(int number) {
        if (number < 0 || number >= Units.MOST) {
            throw new IllegalStateException("ASTRA_UNIT has to be between 0 and " + (Units.MOST - 1));
        }
        if (number == 0 || db.sql("SELECT COUNT(*) FROM (SELECT id FROM account LIMIT 1) any_town").query(Integer.class).single() == 0) {
            db.sql("INSERT IGNORE INTO unit (number) VALUES (?)").param(number).update();
        }
        int has = db.sql("SELECT number FROM unit").query(Integer.class).optional().orElse(0);
        if (has != number) {
            throw new IllegalStateException("this database belongs to unit " + has + ", and ASTRA_UNIT says " + number);
        }
    }

    private long fetch(String name) {
        return alone.execute(s -> {
            long next = db.sql("SELECT next FROM sequence WHERE name = ? FOR UPDATE").param(name).query(Long.class).single();
            db.sql("UPDATE sequence SET next = ? WHERE name = ?").params(next + AT_ONCE, name).update();
            return next;
        });
    }

    long next(String name) {
        Block b = blocks.get(name);
        b.lock.lock();
        try {
            if (b.next == b.end) {
                b.next = b.after != 0 ? b.after : fetch(name);
                b.end = b.next + AT_ONCE;
                b.after = 0;
            } else if (b.end - b.next == AT_ONCE / 2 && b.after == 0 && !b.fetching) { // in good time: whoever needs a number holds a line to the database already
                b.fetching = true;
                Thread.startVirtualThread(() -> ahead(name, b));
            }
            return b.next++;
        } finally {
            b.lock.unlock();
        }
    }

    private void ahead(String name, Block b) {
        long after = 0;
        try {
            after = fetch(name);
        } catch (RuntimeException e) {
            LOG.warn("no new numbers for {} yet", name, e);
        }
        b.lock.lock();
        try {
            b.fetching = false;
            b.after = b.after != 0 ? b.after : after;
        } finally {
            b.lock.unlock();
        }
    }
}
