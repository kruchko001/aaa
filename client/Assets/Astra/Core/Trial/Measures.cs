using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;

namespace Astra.Trial
{
    /// <summary>The limits of the trial on real phones (research, chapter C12), and the arithmetic to judge by them.</summary>
    public static class Measures
    {
        public const float ColdStart = 15, ChangeOfScene = 2, MainThreadShare = 0.7f, MemoryGrowth = 0.1f, MemoryBack = 1.05f, HeatLoss = 0.1f;
        /// <summary>Displays do not tick exactly: a picture this much late was still shown in time.</summary>
        private const float Jitter = 1f;

        /// <summary>
        /// A weak phone aims at 30 pictures a second instead of 60. Up to 3 GB count as weak: they are the two lowest tiers of the trial.
        /// Systems report less than what is printed on the box. Only the picture depends on this, never a battle.
        /// </summary>
        public static bool IsWeak(int memoryMb, int cores) => memoryMb < 3300 || cores <= 2;

        public static float Percentile(IEnumerable<float> values, float share)
        {
            List<float> v = values.OrderBy(x => x).ToList();
            return v.Count == 0 ? 0 : v[Math.Min(v.Count - 1, (int)Math.Ceiling(share * v.Count) - 1 < 0 ? 0 : (int)Math.Ceiling(share * v.Count) - 1)];
        }

        /// <summary>T1. Frame times in milliseconds against a target of 30 or 60 pictures a second.</summary>
        public static bool Smooth(IReadOnlyList<float> frames, int target)
        {
            float limit95 = 1000f / target + Jitter, limit99 = (target >= 60 ? 33.3f : 50f) + Jitter;
            float minutes = frames.Sum() / 60_000f;
            int stalls = frames.Count(f => f > 100);
            return frames.Count > 0 && Percentile(frames, 0.95f) <= limit95 && Percentile(frames, 0.99f) <= limit99 && stalls <= Math.Max(1, minutes);
        }

        /// <summary>T4. Growth per round: the slope of the line through the values, and the upper end of its 95 % range.</summary>
        public static (float slope, float upper) Growth(IReadOnlyList<float> perRound)
        {
            int n = perRound.Count;
            if (n < 3) return (0, float.PositiveInfinity);
            double mx = (n - 1) / 2.0, my = perRound.Average(), sxx = 0, sxy = 0, rest = 0;
            for (int i = 0; i < n; i++)
            {
                sxx += (i - mx) * (i - mx);
                sxy += (i - mx) * (perRound[i] - my);
            }
            double slope = sxy / sxx;
            for (int i = 0; i < n; i++)
            {
                double off = perRound[i] - my - slope * (i - mx);
                rest += off * off;
            }
            double t = n >= 20 ? 2.1 : n >= 10 ? 2.31 : 12.7; // Student, n - 2 degrees of freedom, rounded up
            return ((float)slope, (float)(slope + t * Math.Sqrt(rest / (n - 2) / sxx)));
        }

        public static string Ms(float v) => v.ToString("0.0", CultureInfo.InvariantCulture);
    }
}
