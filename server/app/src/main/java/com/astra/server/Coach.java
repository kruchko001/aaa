package com.astra.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Takes questions of many players to the database together. The first one waits a few milliseconds for others; while all lanes are busy the next ones gather by
 * themselves. So the more there is to do, the more travel in one coach, and the database is asked hardly more often.
 *
 * <p>If a coach does not get through, everybody in it travels again alone: what is wrong with one is no harm to the others. Whoever is in a transaction asks alone
 * and on their own line, or they would not see what they have just written themselves.
 */
final class Coach<Q, A> {
    /** So many seats at most: a coach that is too long lets everybody wait. */
    static final int SEATS = 64;

    private record Seat<Q, A>(Q question, CompletableFuture<A> answer) {}

    private final Function<List<Q>, List<A>> road;
    private final int lanes;
    private final long gatherMs;
    private final ArrayDeque<Seat<Q, A>> waiting = new ArrayDeque<>();
    private boolean gathering;
    private int driving;

    /** {@code road} answers every question, in the same order. {@code gatherMs} below 0: everybody alone. */
    Coach(int lanes, long gatherMs, Function<List<Q>, List<A>> road) {
        this.lanes = lanes;
        this.gatherMs = gatherMs;
        this.road = road;
    }

    A ask(Q question) {
        return answer(later(question));
    }

    static <A> A answer(CompletableFuture<A> later) {
        try {
            return later.join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof RuntimeException why ? why : e;
        }
    }

    CompletableFuture<A> later(Q question) {
        Seat<Q, A> seat = new Seat<>(question, new CompletableFuture<>());
        if (gatherMs < 0 || TransactionSynchronizationManager.isActualTransactionActive()) {
            drive(List.of(seat));
            return seat.answer;
        }
        synchronized (this) {
            waiting.add(seat);
            depart();
        }
        return seat.answer;
    }

    /** Under the lock. */
    private void depart() {
        if (!waiting.isEmpty() && !gathering && driving < lanes) {
            gathering = true;
            Thread.startVirtualThread(this::tour);
        }
    }

    private void tour() {
        try {
            Thread.sleep(gatherMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // then without waiting
        }
        List<Seat<Q, A>> all = new ArrayList<>();
        synchronized (this) {
            gathering = false;
            driving++;
            while (!waiting.isEmpty() && all.size() < SEATS) {
                all.add(waiting.poll());
            }
            depart();
        }
        try {
            drive(all);
        } finally {
            synchronized (this) {
                driving--;
                depart();
            }
        }
    }

    private void drive(List<Seat<Q, A>> all) {
        if (all.isEmpty()) {
            return;
        }
        try {
            List<A> answers = road.apply(all.stream().map(Seat::question).toList());
            for (int i = 0; i < all.size(); i++) {
                all.get(i).answer.complete(answers.get(i));
            }
        } catch (Throwable e) {
            if (all.size() == 1) {
                all.get(0).answer.completeExceptionally(e);
            } else {
                all.forEach(one -> drive(List.of(one)));
            }
        }
    }

    /** So many rows a question about {@code n} is written for, so that the database has to learn only a few forms of it. The empty ones ask for number 0, who does not exist. */
    static int rows(int n) {
        return n <= 1 ? 1 : Integer.highestOneBit(n - 1) << 1;
    }

    /** {@code (VALUES ROW(?, ?), …)}, padded; {@code row} is what stands in the brackets of ROW. */
    static String table(int n, String row) {
        return "(VALUES " + String.join(", ", java.util.Collections.nCopies(rows(n), "ROW(" + row + ")")) + ")";
    }
}
