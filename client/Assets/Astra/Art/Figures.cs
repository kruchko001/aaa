using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>People and machines, looking towards +z. Bigger than life, so a phone screen can tell them apart.</summary>
    internal static class Figures
    {
        private static readonly Paint Skin = Paint.Hex(0xE8B88F), Cloth = Paint.Hex(0x3C78B5), Guard = Paint.Hex(0xB5483C),
            Steel = Paint.Hex(0xC5CEDB), Hide = Paint.Hex(0x8F6A50);

        internal static readonly Dictionary<string, Action<Mold, int, int>> All = new()
        {
            ["soldier"] = Soldier, ["archer"] = Archer, ["batteringram"] = Batteringram, ["rangedcav"] = Rangedcav,
            ["supplywagon"] = Supplywagon, ["cavalry"] = Cavalry, ["defender"] = Defender,
        };

        private static void Body(Mold m, Paint cloth, float scale = 1)
        {
            foreach (float x in new[] { -0.09f, 0.09f }) m.Block(x * scale, 0, 0, 0.11f * scale, 0.2f * scale, 0.13f * scale, Buildings.Night);
            m.Drum(0, 0.18f * scale, 0, 0.21f * scale, 0.16f * scale, 0.32f * scale, 6, cloth);
            m.Ball(0, 0.62f * scale, 0, 0.14f * scale, 7, Skin);
        }

        private static void Soldier(Mold m, int level, int size)
        {
            Body(m, Cloth);
            m.Drum(0, 0.66f, 0, 0.17f, 0.03f, 0.16f, 7, Buildings.Trim(level));
            m.Drum(-0.24f, 0.18f, 0.12f, 0.04f, 0.17f, 0.3f, 6, Buildings.Trim(level), Steel);
            m.Block(0.24f, 0.05f, 0.08f, 0.04f, 0.95f, 0.04f, Buildings.Wood);
            m.Fragment(0.24f, 0.98f, 0.08f, 0.06f, 0.2f, Steel, 4);
        }

        private static void Defender(Mold m, int level, int size)
        {
            Body(m, Guard);
            m.Drum(0, 0.68f, 0, 0.16f, 0.12f, 0.14f, 6, Buildings.DarkStone);
            m.Block(0.22f, 0.3f, 0.18f, 0.05f, 0.05f, 0.5f, Steel);
        }

        private static void Archer(Mold m, int level, int size)
        {
            Body(m, Paint.Hex(0x4E9A66));
            m.Drum(0, 0.6f, -0.02f, 0.19f, 0, 0.3f, 6, Buildings.Trim(level));
            m.Ring(0.24f, 0.62f, 0.12f, 0.15f, 0.035f, 8, true, Buildings.Wood);
            m.Ball(0.24f, 0.48f, 0.12f, 0.06f, 5, Buildings.Fire);
            m.Block(0, 0.25f, -0.2f, 0.2f, 0.24f, 0.12f, Hide);
        }

        private static void Batteringram(Mold m, int level, int size)
        {
            foreach (float x in new[] { -0.2f, 0.2f })
                foreach (float z in new[] { -0.28f, 0.28f }) m.Block(x, 0, z, 0.15f, 0.3f, 0.15f, Hide.Dark(0.3f));
            m.Block(0, 0.25f, 0, 0.55f, 0.42f, 0.85f, Hide, Hide.Mix(Buildings.Plaster, 0.2f));
            m.Block(0, 0.68f, -0.05f, 0.6f, 0.07f, 0.5f, Buildings.Trim(level));
            m.Block(0, 0.32f, 0.5f, 0.38f, 0.36f, 0.3f, Buildings.DarkStone, Steel);
            foreach (float x in new[] { -0.26f, 0.26f }) m.Ring(x, 0.55f, 0.52f, 0.14f, 0.09f, 8, true, Buildings.Plaster);
        }

        private static void Rangedcav(Mold m, int level, int size)
        {
            m.Drum(0, 0.18f, 0, 0.14f, 0.34f, 0.14f, 6, Buildings.Wood, Hide);
            m.Block(0, 0.24f, 0.36f, 0.16f, 0.08f, 0.35f, Buildings.Wood);
            m.Drum(0, 0.08f, 0, 0.1f, 0.18f, 0.08f, 6, Buildings.Star);
            m.Block(0, 0.3f, -0.12f, 0.04f, 0.75f, 0.04f, Buildings.Wood);
            float[] a = { 0, 1.02f, -0.12f }, b = { 0, 0.42f, -0.12f }, c = { 0.02f, 0.45f, -0.6f };
            m.Triangle(a, b, c, new float[] { 1, 0, 0 }, Buildings.Trim(level));
            m.Drum(0, 0.32f, 0.12f, 0.13f, 0.1f, 0.22f, 6, Paint.Hex(0xD98E32));
            m.Ball(0, 0.63f, 0.12f, 0.11f, 6, Skin);
        }

        private static void Supplywagon(Mold m, int level, int size)
        {
            m.Drum(0, 0, 0, 0.3f, 0.14f, 0.55f, 8, Buildings.Plaster);
            m.Drum(0, 0.3f, 0, 0.25f, 0.22f, 0.07f, 8, Buildings.Trim(level));
            m.Ball(0, 0.66f, 0, 0.14f, 7, Skin);
            m.Drum(0, 0.68f, -0.02f, 0.19f, 0.05f, 0.18f, 8, Buildings.Plaster);
            m.Block(0.28f, 0, 0.08f, 0.04f, 0.95f, 0.04f, Buildings.Wood);
            m.Ball(0.28f, 1.02f, 0.08f, 0.1f, 6, Paint.Hex(0xA6FFB0, 1f));
        }

        private static void Cavalry(Mold m, int level, int size)
        {
            foreach (float x in new[] { -0.28f, 0.28f }) m.Block(x, 0, 0, 0.3f, 0.45f, 0.36f, Buildings.DarkStone);
            m.Drum(0, 0.42f, 0, 0.45f, 0.62f, 0.75f, 8, Buildings.Stone, Buildings.DarkStone);
            m.Block(0, 0.6f, 0.5f, 0.42f, 0.3f, 0.1f, Buildings.Fire);
            m.Ring(0, 1.1f, 0, 0.62f, 0.12f, 10, false, Buildings.Trim(level));
            foreach (float x in new[] { -0.75f, 0.75f })
            {
                m.Block(x, 0.55f, 0.06f, 0.24f, 0.6f, 0.26f, Buildings.Stone.Dark(0.1f));
                m.Block(x, 0.3f, 0.1f, 0.34f, 0.32f, 0.36f, Buildings.DarkStone);
            }
            m.Drum(0, 1.17f, 0, 0.24f, 0.2f, 0.25f, 6, Buildings.DarkStone, Buildings.Fire);
            m.Block(0, 1.26f, 0.2f, 0.24f, 0.06f, 0.05f, Buildings.Fire);
        }
    }
}
