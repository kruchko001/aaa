package com.astra.server;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Remembers one thing for each account, as long as there is room: whoever was needed longest ago goes first. In parts, so that few have to wait for each other. */
final class Memory<T> {
    private static final int PARTS = 64;

    private final ToIntFunction<T> size;
    private final long most;
    private final List<Shelf> shelves;

    private final class Shelf {
        private final LinkedHashMap<Long, T> all = new LinkedHashMap<>(64, 0.75f, true);
        private long held;

        synchronized T get(long account) {
            return all.get(account);
        }

        synchronized void put(long account, T what) {
            T before = all.put(account, what);
            held += size.applyAsInt(what) - (before == null ? 0 : size.applyAsInt(before));
            for (Iterator<T> eldest = all.values().iterator(); held > most && eldest.hasNext(); ) {
                held -= size.applyAsInt(eldest.next());
                eldest.remove();
            }
        }

        synchronized void forget(long account) {
            T before = all.remove(account);
            held -= before == null ? 0 : size.applyAsInt(before);
        }
    }

    Memory(long bytes, ToIntFunction<T> size) {
        this.most = bytes / PARTS;
        this.size = size;
        this.shelves = IntStream.range(0, PARTS).mapToObj(i -> new Shelf()).toList();
    }

    private Shelf shelf(long account) {
        return shelves.get((int) (account % PARTS));
    }

    T get(long account) {
        return shelf(account).get(account);
    }

    void put(long account, T what) {
        shelf(account).put(account, what);
    }

    /** Once the transaction that is running has been carried out. One that is taken back leaves nothing. */
    void putAfterwards(long account, T what) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                put(account, what);
            }
        });
    }

    void forget(long account) {
        shelf(account).forget(account);
    }
}
