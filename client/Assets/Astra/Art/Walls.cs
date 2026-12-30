using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>Pieces of wall that are chosen together: which ones come next, and how all of them go somewhere else. A piece is known by its tile.</summary>
    public static class Walls
    {
        /// <summary>The pieces directly beside the chosen ones, on each of the four sides.</summary>
        public static List<(int x, int y)> Beside(ICollection<(int x, int y)> chosen, ICollection<(int x, int y)> all)
        {
            List<(int x, int y)> beside = new();
            foreach ((int x, int y) in chosen)
                foreach ((int x, int y) side in new[] { (x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1) })
                    if (all.Contains(side) && !chosen.Contains(side) && !beside.Contains(side)) beside.Add(side);
            return beside;
        }

        /// <summary>Where a tile comes to when the ground is turned round another one by so many quarters.</summary>
        public static (int x, int y) Turned((int x, int y) tile, (int x, int y) round, int quarters)
        {
            (int x, int y) = (tile.x - round.x, tile.y - round.y);
            for (int i = 0; i < quarters; i++) (x, y) = (-y, x);
            return (round.x + x, round.y + y);
        }

        /// <summary>
        /// In which order they go to other tiles, so that each finds its new one empty. Null if there is no room for one of them, or if they could only change places: then none goes.
        /// free says whether nothing at all stands on a tile.
        /// </summary>
        public static List<int> Order(IReadOnlyList<(int x, int y)> from, IReadOnlyList<(int x, int y)> to, Func<int, int, bool> free)
        {
            HashSet<(int x, int y)> taken = new(from);
            List<int> order = new(), left = new();
            for (int i = 0; i < from.Count; i++)
            {
                if (!taken.Contains(to[i]) && !free(to[i].x, to[i].y)) return null;
                left.Add(i);
            }
            while (left.Count > 0)
            {
                int next = left.FindIndex(i => to[i] == from[i] || !taken.Contains(to[i]));
                if (next < 0) return null;
                taken.Remove(from[left[next]]);
                order.Add(left[next]);
                left.RemoveAt(next);
            }
            return order;
        }
    }
}
