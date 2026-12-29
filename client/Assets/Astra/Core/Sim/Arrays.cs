using System;

namespace Astra.Sim
{
    /// <summary>What the battle, which is written from Java, needs of java.util.Arrays.</summary>
    public static class Arrays
    {
        public static void fill<T>(T[] all, T with) => Array.Fill(all, with);

        public static T[] copyOf<T>(T[] all, int length)
        {
            T[] copy = new T[length];
            Array.Copy(all, copy, Math.Min(all.Length, length));
            return copy;
        }
    }
}
