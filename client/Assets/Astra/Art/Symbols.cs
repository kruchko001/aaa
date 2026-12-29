using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>Things that only appear as pictures on buttons and as signs in the world.</summary>
    internal static class Symbols
    {
        private static readonly Paint Gold = Paint.Hex(0xFFD15C, 0.5f), Steel = Paint.Hex(0xD5DEEA), Faint = Paint.Hex(0x565C7C, 0.6f);

        internal static readonly Dictionary<string, Action<Mold, int, int>> All = new()
        {
            ["food"] = (m, l, s) =>
            {
                for (int i = 0; i < 3; i++)
                {
                    m.Block((i - 1) * 0.28f, 0, (1 - i) * 0.28f, 0.06f, 0.7f, 0.06f, Buildings.Leaf);
                    m.Fragment((i - 1) * 0.28f, 0.45f, (1 - i) * 0.28f, 0.2f, 0.75f, Paint.Hex(0xF2C14E, 0.35f), 5);
                }
            },
            ["gold"] = (m, l, s) =>
            {
                Paint bar = Paint.Hex(0x9CCDE4, 0.25f);
                m.Block(-0.28f, 0, 0.28f, 0.5f, 0.3f, 0.85f, bar.Dark(), bar);
                m.Block(0.28f, 0, -0.28f, 0.5f, 0.3f, 0.85f, bar.Dark(), bar);
                m.Block(0, 0.3f, 0, 0.5f, 0.3f, 0.85f, bar.Dark(0.15f), bar.Mix(Steel, 0.5f));
            },
            ["oil"] = (m, l, s) => m.Fragment(0, 0, 0, 0.42f, 1.3f, Buildings.Oil),
            ["star"] = (m, l, s) => Star(m, Gold),
            ["star-off"] = (m, l, s) => Star(m, Faint),
            ["laurel"] = (m, l, s) =>
            {
                m.Drum(0, 0, 0, 0.35f, 0.2f, 0.15f, 8, Gold.Dark(), Gold);
                m.Drum(0, 0.15f, 0, 0.08f, 0.08f, 0.25f, 6, Gold.Dark());
                m.Drum(0, 0.4f, 0, 0.15f, 0.42f, 0.5f, 8, Gold, Gold.Dark(0.4f));
            },
            ["hammer"] = (m, l, s) =>
            {
                m.Block(0, 0, 0, 0.13f, 0.9f, 0.13f, Buildings.Wood);
                m.Block(0, 0.8f, 0, 0.7f, 0.32f, 0.32f, Buildings.DarkStone, Steel);
            },
            ["shield"] = (m, l, s) =>
            {
                m.Drum(0, 0, 0, 0.05f, 0.45f, 0.5f, 6, Paint.Hex(0x4C8FD0));
                m.Drum(0, 0.5f, 0, 0.45f, 0.45f, 0.4f, 6, Paint.Hex(0x5FA5E6), Steel);
            },
            ["raid"] = (m, l, s) =>
            {
                m.Block(0, 0.35f, 0, 0.16f, 1.0f, 0.06f, Steel);
                m.Fragment(0, 1.25f, 0, 0.1f, 0.3f, Steel, 4);
                m.Block(0, 0.28f, 0, 0.6f, 0.1f, 0.14f, Gold);
                m.Block(0, 0, 0, 0.1f, 0.3f, 0.1f, Buildings.Wood);
            },
            ["scroll"] = (m, l, s) =>
            {
                m.Block(0, 0.1f, 0, 0.7f, 0.9f, 0.08f, Buildings.Plaster);
                m.Block(0, 0, 0, 0.85f, 0.14f, 0.16f, Buildings.Wood);
                m.Block(0, 0.95f, 0, 0.85f, 0.14f, 0.16f, Buildings.Wood);
                for (int i = 0; i < 3; i++) m.Block(0, 0.3f + i * 0.2f, -0.06f, 0.45f, 0.05f, 0.03f, Buildings.Night);
            },
            ["flag"] = (m, l, s) =>
            {
                m.Block(-0.3f, 0, 0.3f, 0.08f, 1.3f, 0.08f, Buildings.Wood);
                m.Block(0.02f, 0.8f, 0.3f, 0.62f, 0.45f, 0.05f, Buildings.Trim(3));
                m.Drum(-0.3f, 0, 0.3f, 0.3f, 0.2f, 0.1f, 6, Buildings.Stone);
            },
        };

        private static void Star(Mold m, Paint p)
        {
            for (int i = 0; i < 5; i++) // five points around the middle, facing the camera
            {
                double a = Math.PI / 2 + i * 2 * Math.PI / 5;
                float[] At(double angle, float r, float lift)
                {
                    float side = (float)Math.Cos(angle) * r, high = (float)Math.Sin(angle) * r;
                    const float Diagonal = 0.7071f;
                    return new[] { (side - lift) * Diagonal, 0.6f + high, (-side - lift) * Diagonal };
                }
                float[] middle = At(0, 0, 0.18f), left = At(a - Math.PI / 5, 0.26f, 0), tip = At(a, 0.62f, 0), right = At(a + Math.PI / 5, 0.26f, 0);
                float[] outward = { -1, 0.3f, -1 };
                m.Triangle(middle, left, tip, outward, p);
                m.Triangle(middle, tip, right, outward, p.Dark(0.18f));
            }
        }
    }
}
