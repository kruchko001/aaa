using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>SplitMix64. One instance per purpose, so an extra draw in one feature cannot move
    /// another (research test V-5). Kept by hand in both languages: C# needs unsigned numbers for it.</summary>
    public sealed class Rng {
        private ulong state;

        public Rng(string seed, int purpose) : this(long.Parse(seed, System.Globalization.CultureInfo.InvariantCulture), purpose) {
        }

        public Rng(long seed, int purpose) {
            state = (ulong)seed ^ ((ulong)purpose * 0x9E3779B97F4A7C15UL);
            Next();
        }

        public long Next() {
            state += 0x9E3779B97F4A7C15UL;
            ulong z = state;
            z = (z ^ (z >> 30)) * 0xBF58476D1CE4E5B9UL;
            z = (z ^ (z >> 27)) * 0x94D049BB133111EBUL;
            return (long)(z ^ (z >> 31));
        }

        /// <summary>Uniform in [-spread, spread]. The bias of the remainder is far below one part in a billion.</summary>
        public int Around(int spread) {
            if (spread <= 0) {
                return 0;
            }
            return (int)(((ulong)Next() >> 1) % (2UL * (ulong)spread + 1)) - spread;
        }

        public long State() {
            return (long)state;
        }
    }
}
