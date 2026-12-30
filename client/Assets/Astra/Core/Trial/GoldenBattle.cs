using System.Collections.Generic;
using System.Linq;
using Astra.Sim;

namespace Astra.Trial
{
    /// <summary>A recorded battle with the server's hash of the state after every step.</summary>
    public sealed class GoldenBattle
    {
        public string name = "";
        public BattleRecord record;
        public List<Order> orders;
        public List<string> hashes;
        public BattleResult result;

        /// <summary>The one with the most buildings, for whoever wants to fill it with a crowd. Those that were thrown together by chance are only there to be compared.</summary>
        public static GoldenBattle Largest(IEnumerable<GoldenBattle> all) =>
            all.Where(g => !g.name.StartsWith("strange", System.StringComparison.Ordinal)).OrderByDescending(g => g.record.structures.Count).First();

        /// <summary>Computes the battle here. Returns the first step that differs from the server's, or -1 if none does.</summary>
        public int FirstDifference()
        {
            Battle b = new Battle(record);
            int next = 0, step = 0;
            if (hashes[0] != Battle.Hex(b.Hash())) return 0;
            while (!b.Ended())
            {
                while (next < orders.Count && orders[next].tick <= b.Tick()) b.Give(orders[next++]);
                b.Step();
                step++;
                if (step >= hashes.Count || hashes[step] != Battle.Hex(b.Hash())) return step;
            }
            return step == hashes.Count - 1 && result.hash == b.Result().hash ? -1 : step;
        }
    }
}
