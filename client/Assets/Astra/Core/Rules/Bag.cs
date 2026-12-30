using System;
using System.Collections.Generic;

namespace Astra.Rules
{
    /// <summary>Things by name, always walked in the same (ordinal) order.</summary>
    public class Book<T> : SortedDictionary<string, T>
    {
        public Book() : base(StringComparer.Ordinal) { }

        /// <summary>What stands under this name, or nothing.</summary>
        public T Get(string key) => key != null && TryGetValue(key, out T v) ? v : default;

        public T Or(string key, T other) => key != null && TryGetValue(key, out T v) ? v : other;

        public T OrNew(string key, Func<T> make)
        {
            if (!TryGetValue(key, out T v)) this[key] = v = make();
            return v;
        }

        public void PutAll(SortedDictionary<string, T> from)
        {
            foreach (KeyValuePair<string, T> e in from) this[e.Key] = e.Value;
        }
    }

    /// <summary>Amounts by id. Missing means zero.</summary>
    public sealed class Bag : Book<long>
    {
        public void Plus(string key, long by) => this[key] = Or(key, 0) + by;

        public Bag With(Bag from)
        {
            PutAll(from);
            return this;
        }
    }

    /// <summary>Counts by id. Missing means zero.</summary>
    public sealed class Tally : Book<int>
    {
        public void Plus(string key, int by) => this[key] = Or(key, 0) + by;
    }

    /// <summary>One number for another: which building stands on which tile.</summary>
    public sealed class Spots : SortedDictionary<int, int>
    {
        /// <summary>Only for numbers that are there.</summary>
        public int Get(int key) => this[key];

        public int Or(int key, int other) => TryGetValue(key, out int v) ? v : other;
    }

    /// <summary>Names, always walked in the same (ordinal) order.</summary>
    public sealed class Names : SortedSet<string>
    {
        public Names() : base(StringComparer.Ordinal) { }
    }

    /// <summary>For looking things up only: it has no order.</summary>
    public sealed class Index<T> : Dictionary<string, T> where T : class
    {
        public T Get(string key) => key != null && TryGetValue(key, out T v) ? v : null;
    }

    public static class Whole
    {
        /// <summary>Rounds down below zero as well, like Math.floorDiv.</summary>
        public static int FloorDiv(int a, int b) => a >= 0 ? a / b : -((b - 1 - a) / b);
    }
}
