using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>
    /// Where the troops of a town stand: in rows in the yard before the hall that makes them. Places are counted in tiles from the middle of the hall's ground, x to the upper
    /// right of the screen and z to the upper left. The last row is the one at the house. A new row moves the others away from it, and when somebody leaves, the ones behind move up.
    /// </summary>
    public sealed class Yard
    {
        /// <summary>The first place of the row at the house, the way from one place to the next, and from one row to the next.</summary>
        private readonly float x, z, beside, behind;
        private readonly int wide, rows;
        /// <summary>The middle of the house, which stands at the edge of its ground: "aside" in looks.py.</summary>
        public readonly (float x, float z) house;
        /// <summary>Whoever joins or moves up walks there. Aircraft do not: they are in their place at once.</summary>
        public readonly bool walks;

        private Yard((float x, float z) house, float x, float z, float beside, float behind, int wide, int rows, bool walks = true) =>
            (this.house, this.x, this.z, this.beside, this.behind, this.wide, this.rows, this.walks) = (house, x, z, beside, behind, wide, rows, walks);

        private static readonly Dictionary<string, Yard> all = new()
        {
            ["barracks"] = new((0, 1.5f), -1.75f, 0.2f, 0.8f, 0.6f, 5, 4),
            ["factory"] = new((0, 1.4f), -1.95f, -0.3f, 1.1f, 0.8f, 4, 3),
            ["airstrip"] = new((1.5f, 0), -1.25f, 0.8f, 1, 1.9f, 1, 2, false),
            ["mercenarycamp"] = new((0, 0), -1.5f, 0.2f, 0.8f, 0.6f, 5, 4),
        };

        public static IEnumerable<string> Halls => all.Keys;

        /// <summary>Null for a building in front of which nobody stands.</summary>
        public static Yard Of(string building) => all.TryGetValue(building, out Yard y) ? y : null;

        /// <summary>So many are shown. A weak phone shows half of the rows.</summary>
        public int Room(bool weak) => wide * (weak ? (rows + 1) / 2 : rows);

        /// <summary>The place of the one with this number, from 0 on, if there are so many.</summary>
        public (float x, float z) Place(int number, int many) => (x + number % wide * beside, z + (number / wide - (many - 1) / wide) * behind);

        /// <summary>How many of each kind are shown: all, or if there is no room for that one of each and of the others every kind its share.</summary>
        public static int[] Shares(IReadOnlyList<int> kinds, int room)
        {
            int one = kinds.Count <= room ? 1 : 0;
            long others = 0, before = 0;
            foreach (int n in kinds) others += n - one;
            long some = Math.Min(others, room - one * kinds.Count);
            int[] shares = new int[kinds.Count];
            for (int i = 0; i < shares.Length; i++)
            {
                long after = before + kinds[i] - one;
                shares[i] = one + (others == 0 ? 0 : (int)(after * some / others - before * some / others));
                before = after;
            }
            return shares;
        }
    }
}
