package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** What everybody reads is read once, and nobody stands still for it: a server that did so gave no answers at all under a high load. */
class BoardsTest {
    private final AtomicInteger reads = new AtomicInteger();

    private static Boards boards(long keptMs) {
        return new Boards(new AstraServer.Settings(0, false, 0, 0, 0, 0, 0, keptMs, true, 30, true, "", null, null, null, null));
    }

    private static <T> CompletableFuture<T> apart(java.util.function.Supplier<T> what) {
        CompletableFuture<T> f = new CompletableFuture<>();
        Thread.startVirtualThread(() -> {
            try {
                f.complete(what.get());
            } catch (Throwable e) {
                f.completeExceptionally(e);
            }
        });
        return f;
    }

    private static void await(CountDownLatch l) {
        try {
            assertTrue(l.await(20, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads slowly, as from a database that is busy: until {@code go}. */
    private String slowly(CountDownLatch begun, CountDownLatch go, String what) {
        reads.incrementAndGet();
        begun.countDown();
        await(go);
        return what;
    }

    @Test
    void hundredsWhoWaitLeaveTheProcessorsToOthers() throws Exception {
        Boards b = boards(60_000);
        CountDownLatch begun = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        List<CompletableFuture<String>> all = new ArrayList<>();
        all.add(apart(() -> b.get("events", () -> slowly(begun, go, "one"))));
        await(begun);
        for (int i = 0; i < 500; i++) {
            all.add(apart(() -> b.get("events", () -> slowly(begun, go, "another"))));
        }
        assertEquals("free", apart(() -> "free").get(10, TimeUnit.SECONDS));
        go.countDown();
        for (CompletableFuture<String> one : all) {
            assertEquals("one", one.get(20, TimeUnit.SECONDS));
        }
        assertEquals(1, reads.get());
    }

    @Test
    void whileOneReadsTheOthersSeeWhatWasKnown() throws Exception {
        Boards b = boards(300);
        assertEquals("old", b.get("events", () -> "old"));
        Thread.sleep(320);
        CountDownLatch begun = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        CompletableFuture<String> reader = apart(() -> b.get("events", () -> slowly(begun, go, "new")));
        await(begun);
        assertEquals("old", apart(() -> b.get("events", () -> "never")).get(10, TimeUnit.SECONDS));
        go.countDown();
        assertEquals("new", reader.get(20, TimeUnit.SECONDS));
        assertEquals("new", b.get("events", () -> "never"));
    }

    /** They hold a line to the database already, and the one who reads may be waiting for just that line. */
    @Test
    void whoeverIsInATransactionDoesNotWait() throws Exception {
        Boards b = boards(60_000);
        CountDownLatch begun = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        CompletableFuture<String> reader = apart(() -> b.get("events", () -> slowly(begun, go, "slow")));
        await(begun);
        assertEquals("own", apart(() -> {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            return b.get("events", () -> "own");
        }).get(10, TimeUnit.SECONDS));
        go.countDown();
        assertEquals("slow", reader.get(20, TimeUnit.SECONDS));
    }

    @Test
    void whatFailsIsAskedAgain() {
        Boards b = boards(60_000);
        try {
            b.get("events", () -> {
                throw new IllegalStateException("no database");
            });
        } catch (IllegalStateException e) {
            assertEquals("no database", e.getMessage());
        }
        assertEquals("there", b.get("events", () -> "there"));
        b.forget("events");
        assertEquals("anew", b.get("events", () -> "anew"));
    }
}
