package com.astra.sim;

/**
 * SplitMix64. One instance per purpose, so an extra draw in one feature cannot move
 * another (research test V-5). Kept by hand in both languages: C# needs unsigned numbers for it.
 */
final class Rng {
    private long state;

    Rng(String seed, int purpose) {
        this(Long.parseLong(seed), purpose);
    }

    Rng(long seed, int purpose) {
        state = seed ^ (purpose * 0x9E3779B97F4A7C15L);
        next();
    }

    long next() {
        state += 0x9E3779B97F4A7C15L;
        long z = state;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Uniform in [-spread, spread]. The bias of the remainder is far below one part in a billion. */
    int around(int spread) {
        if (spread <= 0) {
            return 0;
        }
        return (int) ((next() >>> 1) % (2L * spread + 1)) - spread;
    }

    long state() {
        return state;
    }
}
