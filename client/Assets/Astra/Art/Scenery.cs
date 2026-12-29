using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>Everything that is neither built nor alive.</summary>
    internal static class Scenery
    {
        internal static readonly Dictionary<string, Action<Mold, int, int>> All = new()
        {
            ["tree"] = Tree, ["rock"] = Rock, ["crystal"] = Crystal, ["scaffold"] = Scaffold, ["rubble"] = Rubble,
        };

        private static void Tree(Mold m, int kind, int size)
        {
            Paint leaf = kind == 1 ? Paint.Hex(0x4F8F66) : kind == 2 ? Paint.Hex(0x6B9F58) : Paint.Hex(0x3F7F78);
            m.Drum(0, 0, 0, 0.12f, 0.08f, 0.4f, 5, Buildings.Wood);
            m.Drum(0, 0.3f, 0, 0.55f, 0.18f, 0.6f, 7, leaf, leaf, kind * 0.3f);
            m.Drum(0, 0.75f, 0, 0.42f, 0, 0.75f, 7, leaf.Mix(Paint.Hex(0xFFF2B0), 0.12f), kind * 0.5f);
        }

        private static void Rock(Mold m, int kind, int size)
        {
            m.Drum(0, 0, 0, 0.45f, 0.25f, 0.3f + kind * 0.08f, 6, Buildings.DarkStone, Buildings.Stone, kind * 0.4f);
            m.Drum(0.35f, 0, 0.2f, 0.22f, 0.12f, 0.2f, 5, Buildings.DarkStone, Buildings.Stone);
        }

        private static void Crystal(Mold m, int kind, int size)
        {
            Paint p = Paint.Hex(0x86D9F2, 0.55f);
            m.Fragment(0, 0, 0, 0.2f, 0.9f, p, 5);
            m.Fragment(0.25f, 0, 0.1f, 0.13f, 0.5f, p, 5, 0.4f);
            m.Fragment(-0.18f, 0, 0.2f, 0.1f, 0.4f, p, 5, 0.7f);
        }

        private static void Scaffold(Mold m, int level, int size)
        {
            float r = size / 2f - 0.15f, high = 0.5f + size * 0.35f;
            foreach (float x in new[] { -r, r })
                foreach (float z in new[] { -r, r }) m.Block(x, 0, z, 0.1f, high, 0.1f, Buildings.Wood);
            for (int i = 1; i <= 2; i++)
            {
                float y = high * i / 2 - 0.08f;
                foreach (float s in new[] { -r, r })
                {
                    m.Block(0, y, s, r * 2, 0.07f, 0.09f, Buildings.Wood.Mix(Buildings.Plaster, 0.3f));
                    m.Block(s, y, 0, 0.09f, 0.07f, r * 2, Buildings.Wood.Mix(Buildings.Plaster, 0.3f));
                }
            }
        }

        private static void Rubble(Mold m, int level, int size)
        {
            m.Block(0, 0, 0, size - 0.2f, 0.05f, size - 0.2f, Paint.Hex(0x4A4550));
            for (int i = 0; i < size * size * 2; i++) // scattered, but the same every time
            {
                float x = ((i * 37 + 11) % 100 / 100f - 0.5f) * (size - 0.5f), z = ((i * 61 + 29) % 100 / 100f - 0.5f) * (size - 0.5f);
                float s = 0.14f + i * 7 % 5 * 0.05f;
                m.Block(x, 0.04f, z, s, s * 0.7f, s * 1.2f, i % 3 == 0 ? Buildings.Wood.Dark() : Buildings.DarkStone, Buildings.Stone.Dark());
            }
        }
    }
}
