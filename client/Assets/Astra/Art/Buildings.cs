using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>The town's buildings. Clay and slate below, starlight above; the trim tells the level.</summary>
    internal static class Buildings
    {
        internal static readonly Paint Clay = Paint.Hex(0xD9A679), Plaster = Paint.Hex(0xEAD8BC), Slate = Paint.Hex(0x5B6685),
            Stone = Paint.Hex(0x9AA0AE), DarkStone = Paint.Hex(0x646B7E), Wood = Paint.Hex(0x8A5B3C), Night = Paint.Hex(0x39406B),
            Leaf = Paint.Hex(0x6FAE5B), Soil = Paint.Hex(0x7A5641), Star = Paint.Hex(0x9BE8FF, 1f), Fire = Paint.Hex(0xFFB25A, 1f),
            Oil = Paint.Hex(0xC79BFF, 0.9f), Window = Paint.Hex(0xFFDF9A, 0.9f);

        private static readonly Paint[] Trims =
        {
            Paint.Hex(0xC9763F), Paint.Hex(0x2FA39A), Paint.Hex(0xB8433F), Paint.Hex(0xE7B83F), Paint.Hex(0x9A6BE0),
        };

        internal static Paint Trim(int level) => Trims[Math.Min(level, Trims.Length) - 1];

        internal static readonly Dictionary<string, Action<Mold, int, int>> All = new()
        {
            ["towncenter"] = Towncenter, ["house"] = House, ["farm"] = Farm, ["caravan"] = Caravan, ["oilwell"] = Oilwell,
            ["mill"] = Mill, ["market"] = Market, ["oilrefinery"] = Oilrefinery, ["barracks"] = Barracks, ["waracademy"] = Waracademy,
            ["blacksmith"] = Blacksmith, ["tower"] = Tower, ["catapult"] = Catapult, ["ballistatower"] = Ballistatower, ["garrison"] = Garrison,
            ["spiketrap"] = Spiketrap, ["wall"] = Wall,
        };

        private static void Base(Mold m, int size, Paint p) => m.Block(0, 0, 0, size - 0.2f, 0.12f, size - 0.2f, p.Dark(0.2f), p);

        private static void Towncenter(Mold m, int level, int size)
        {
            Paint trim = Trim(level);
            m.Drum(0, 0, 0, 1.9f, 1.8f, 0.25f, 8, DarkStone, Stone, 0.5f);
            m.Drum(0, 0.25f, 0, 1.45f, 1.3f, 0.35f + level * 0.08f, 8, Plaster, Clay, 0.5f);
            float top = 0.6f + level * 0.08f;
            m.Drum(0, top, 0, 1.05f, 0.75f, 0.3f, 8, trim, trim.Dark(), 0.5f);
            for (int i = 0; i < 4; i++) // four pillars reach for the star, taller in later eras
            {
                double a = (i + 0.5) * Math.PI / 2;
                float x = (float)Math.Cos(a) * 1.35f, z = (float)Math.Sin(a) * 1.35f;
                m.Drum(x, 0.25f, z, 0.26f, 0.18f, 1.1f + level * 0.22f, 6, Plaster, trim);
                m.Drum(x, 1.35f + level * 0.22f, z, 0.24f, 0, 0.4f, 6, trim);
                m.Block(x * 0.93f, 0.7f, z * 0.93f, 0.12f, 0.25f, 0.12f, Window);
            }
            m.Fragment(0, top + 0.35f, 0, 0.42f + level * 0.05f, 1.3f + level * 0.2f, Star);
            if (level >= 3) m.Ring(0, top + 1.05f, 0, 0.95f, 0.09f, 16, false, trim);
            if (level >= 5) m.Ring(0, top + 1.05f, 0, 1.0f, 0.08f, 16, true, Trim(4));
        }

        private static void House(Mold m, int level, int size)
        {
            Base(m, size, Stone);
            m.Block(0, 0.12f, 0, 1.3f, 0.65f, 1.1f, Plaster);
            m.Roof(0, 0.77f, 0, 1.55f, 0.6f, 1.35f, true, Trim(2), Plaster);
            m.Block(0.45f, 0.9f, 0.3f, 0.2f, 0.65f, 0.2f, DarkStone);
            m.Block(-0.2f, 0.12f, -0.56f, 0.28f, 0.42f, 0.04f, Wood);
            m.Block(0.3f, 0.35f, -0.56f, 0.22f, 0.2f, 0.04f, Window);
            m.Block(-0.66f, 0.12f, -0.62f, 0.3f, 0.18f, 0.3f, Wood);
        }

        private static void Farm(Mold m, int level, int size)
        {
            Base(m, size, Soil);
            for (int row = 0; row < 3; row++)
                for (int col = 0; col < 3; col++)
                {
                    float x = (col - 1) * 0.8f, z = (row - 1) * 0.8f;
                    if (row == 2 && col == 0) continue; // the hut stands here
                    m.Drum(x, 0.12f, z, 0.06f, 0.05f, 0.3f, 5, Wood);
                    m.Drum(x, 0.35f, z, 0.34f, 0.12f, 0.35f + level * 0.05f, 6, Leaf, Leaf.Mix(Trim(4), 0.3f), row * 0.3f);
                    if ((row + col + level) % 2 == 0) m.Ball(x + 0.16f, 0.6f, z - 0.16f, 0.08f, 6, Paint.Hex(0xFFCF4D, 0.5f));
                }
            m.Block(-0.85f, 0.12f, 0.85f, 0.7f, 0.45f, 0.7f, Plaster);
            m.Roof(-0.85f, 0.57f, 0.85f, 0.9f, 0.35f, 0.9f, false, Trim(level), Plaster);
        }

        private static void Caravan(Mold m, int level, int size)
        {
            Base(m, size, DarkStone);
            m.Drum(0.45f, 0.12f, 0.45f, 0.95f, 0.5f, 0.75f, 7, Stone, Stone.Mix(Plaster, 0.3f));
            m.Drum(0.75f, 0.12f, -0.55f, 0.5f, 0.25f, 0.45f, 6, Stone.Dark(0.1f), Stone);
            m.Fragment(0.35f, 0.75f, 0.5f, 0.2f, 0.5f, Paint.Hex(0x7FC4E8, 0.4f));
            m.Fragment(0.9f, 0.45f, 0.1f, 0.14f, 0.4f, Paint.Hex(0x7FC4E8, 0.4f));
            m.Block(-0.8f, 0.12f, -0.5f, 0.12f, 1.2f + level * 0.08f, 0.12f, Wood); // the crane
            m.Block(-0.35f, 1.25f + level * 0.08f, -0.5f, 1.3f, 0.12f, 0.12f, Trim(level));
            m.Block(0.2f, 0.85f, -0.5f, 0.03f, 0.42f + level * 0.08f, 0.03f, Night);
            m.Block(0.2f, 0.62f, -0.5f, 0.26f, 0.24f, 0.26f, Stone.Mix(Star, 0.3f));
            m.Block(-0.85f, 0.12f, 0.75f, 0.6f, 0.35f, 0.5f, Wood, Stone);
        }

        private static void Oilwell(Mold m, int level, int size)
        {
            Base(m, size, Night);
            m.Drum(0, 0.12f, 0, 1.1f, 1.0f, 0.4f, 10, Stone, DarkStone);
            m.Drum(0, 0.53f, 0, 0.75f, 0.75f, 0.02f, 10, Oil);
            for (int i = 0; i < 3; i++)
            {
                double a = i * 2 * Math.PI / 3 + 0.5;
                m.Drum((float)Math.Cos(a) * 0.95f, 0.12f, (float)Math.Sin(a) * 0.95f, 0.15f, 0.1f, 1.2f + level * 0.15f, 5, Slate, Trim(level + 2));
            }
            m.Ring(0, 1.3f + level * 0.15f, 0, 0.95f, 0.12f, 12, false, Trim(level + 2));
            m.Fragment(0, 0.85f, 0, 0.2f, 0.7f, Oil);
        }

        private static void Mill(Mold m, int level, int size)
        {
            Base(m, size, Soil);
            float high = 0.85f + level * 0.09f;
            m.Drum(-0.4f, 0.12f, 0.3f, 0.78f, 0.82f, high, 10, Clay, Wood);
            m.Drum(-0.4f, 0.12f + high, 0.3f, 0.98f, 0.08f, 0.65f, 10, Trim(level));
            m.Drum(0.75f, 0.12f, -0.65f, 0.42f, 0.45f, high * 0.7f, 8, Clay, Wood);
            m.Drum(0.75f, 0.12f + high * 0.7f, -0.65f, 0.56f, 0.05f, 0.4f, 8, Trim(level));
            m.Block(-0.45f, 0.12f, -0.75f, 0.5f, 0.3f, 0.4f, Paint.Hex(0xE9C46A));
            m.Block(-0.9f, 0.12f, -0.9f, 0.3f, 0.2f, 0.3f, Paint.Hex(0xE9C46A).Dark(0.1f));
        }

        private static void Market(Mold m, int level, int size)
        {
            Base(m, size, DarkStone);
            m.Block(0, 0.12f, 0.25f, 2.3f, 0.7f + level * 0.07f, 1.5f, Slate, Stone);
            float top = 0.82f + level * 0.07f;
            m.Roof(-0.55f, top, 0.25f, 1.1f, 0.42f, 1.6f, false, Trim(level), Slate);
            m.Roof(0.55f, top, 0.25f, 1.1f, 0.42f, 1.6f, false, Trim(level), Slate);
            m.Block(0, 0.12f, -0.51f, 0.8f, 0.55f, 0.05f, Wood);
            Paint bar = Paint.Hex(0xA9D3E6);
            m.Block(-0.8f, 0.12f, -0.9f, 0.55f, 0.16f, 0.3f, bar);
            m.Block(-0.8f, 0.28f, -0.9f, 0.4f, 0.16f, 0.25f, bar);
            m.Block(0.8f, 0.12f, -0.9f, 0.5f, 0.16f, 0.3f, bar);
        }

        private static void Oilrefinery(Mold m, int level, int size)
        {
            Base(m, size, Night);
            m.Drum(0, 0.12f, 0, 0.75f, 0.6f, 0.4f, 8, Slate, DarkStone, 0.5f);
            m.Ball(0, 1.0f, 0, 0.45f + level * 0.03f, 8, Oil);
            m.Ring(0, 1.0f, 0, 0.62f, 0.09f, 12, true, Trim(level + 2));
            m.Ring(0, 1.0f, 0, 0.62f, 0.09f, 12, false, Trim(level + 2));
        }

        private static void Barracks(Mold m, int level, int size)
        {
            Base(m, size, Clay.Dark(0.1f));
            m.Block(0, 0.12f, 0.45f, 2.4f, 0.75f, 1.3f, Plaster);
            m.Roof(0, 0.87f, 0.45f, 2.6f, 0.75f, 1.55f, true, Trim(level), Plaster);
            m.Block(0, 0.12f, -0.22f, 0.5f, 0.55f, 0.05f, Wood);
            m.Block(-0.7f, 0.4f, -0.22f, 0.25f, 0.25f, 0.05f, Window);
            m.Block(0.7f, 0.4f, -0.22f, 0.25f, 0.25f, 0.05f, Window);
            foreach (float x in new[] { -1.05f, 1.05f }) // banners
            {
                m.Block(x, 0.12f, -1.05f, 0.08f, 1.4f, 0.08f, Wood);
                m.Block(x, 0.85f, -1.12f, 0.4f, 0.6f, 0.04f, Trim(level), Trim(level));
                m.Fragment(x, 1.52f, -1.05f, 0.08f, 0.2f, Star, 4);
            }
            m.Drum(0, 0.12f, -0.85f, 0.22f, 0.18f, 0.12f, 8, DarkStone, Fire); // the fire they gather around
        }

        private static void Waracademy(Mold m, int level, int size)
        {
            Base(m, size, Stone);
            m.Drum(0, 0.12f, 0, 0.8f, 0.72f, 0.2f, 6, Plaster);
            for (int i = 0; i < 6; i++)
            {
                double a = i * Math.PI / 3;
                m.Drum((float)Math.Cos(a) * 0.6f, 0.32f, (float)Math.Sin(a) * 0.6f, 0.08f, 0.07f, 0.75f, 5, Plaster);
            }
            m.Drum(0, 1.07f, 0, 0.8f, 0.1f, 0.5f, 6, Trim(level + 1));
            m.Ball(0, 0.65f, 0, 0.22f, 7, Star);
            m.Fragment(0, 1.55f, 0, 0.1f, 0.35f, Star, 5);
        }

        private static void Blacksmith(Mold m, int level, int size)
        {
            Base(m, size, Stone);
            m.Block(0, 0.12f, 0, 2.2f, 0.6f, 2.0f, Plaster, Stone);
            m.Block(0, 0.72f, 0, 1.6f, 0.5f, 1.4f, Plaster.Dark(0.06f), Stone);
            for (int i = 0; i < 4; i++) m.Block(-0.75f + i * 0.5f, 0.3f, -1.01f, 0.16f, 0.3f, 0.04f, Window);
            m.Drum(0, 1.22f, 0, 0.62f, 0.62f, 0.2f, 10, Trim(level + 1));
            m.Ball(0, 1.45f, 0, 0.55f, 10, Night);
            m.Block(0.18f, 1.8f, -0.42f, 0.14f, 0.14f, 0.75f, Trim(4)); // the telescope
            if (level >= 3) m.Drum(-0.85f, 0.72f, 0.7f, 0.2f, 0.18f, 0.9f, 6, Plaster, Trim(level + 1));
        }

        private static void Tower(Mold m, int level, int size)
        {
            Base(m, size, DarkStone);
            float high = 1.15f + level * 0.14f;
            m.Drum(0, 0.12f, 0, 0.68f, 0.48f, high, 8, Stone.Mix(Clay, 0.35f), Wood, 0.5f);
            m.Drum(0, 0.12f + high * 0.45f, 0, 0.62f, 0.6f, 0.1f, 8, Trim(level), 0.5f);
            m.Drum(0, 0.12f + high, 0, 0.55f, 0.72f, 0.28f, 8, Trim(level), Wood, 0.5f);
            for (int i = 0; i < 4; i++)
            {
                double a = i * Math.PI / 2;
                m.Block((float)Math.Cos(a) * 0.6f, 0.4f + high, (float)Math.Sin(a) * 0.6f, 0.18f, 0.18f, 0.18f, Stone);
            }
            m.Block(0, 0.5f + high, -0.2f, 0.12f, 0.12f, 0.8f, Wood); // the bow
            m.Block(0, 0.52f + high, -0.45f, 0.7f, 0.07f, 0.08f, Trim(level).Dark());
            m.Fragment(0, 0.5f + high, -0.62f, 0.07f, 0.16f, Star, 4);
        }

        private static void Catapult(Mold m, int level, int size)
        {
            Base(m, size, DarkStone);
            m.Drum(0, 0.12f, 0, 0.8f, 0.75f, 0.3f, 8, Stone, Soil, 0.5f);
            m.Drum(0, 0.4f, 0, 0.36f, 0.58f, 0.35f, 10, Night);
            m.Drum(0, 0.75f, 0, 0.58f, 0.46f, 0.32f + level * 0.03f, 10, Night, Fire);
            m.Ring(0, 0.78f, 0, 0.58f, 0.1f, 12, false, Trim(level + 1));
            foreach (float s in new[] { -0.72f, 0.72f }) m.Ball(s, 0.52f, -0.5f, 0.14f, 6, Night.Mix(Fire, 0.35f));
        }

        private static void Ballistatower(Mold m, int level, int size)
        {
            Base(m, size, Night);
            for (int i = 0; i < 3; i++)
            {
                double a = i * 2 * Math.PI / 3 + 0.5;
                float x = (float)Math.Cos(a), z = (float)Math.Sin(a);
                m.Drum(x * 0.6f, 0.12f, z * 0.6f, 0.2f, 0.09f, 1.3f, 4, Slate, Trim(4));
            }
            m.Ring(0, 1.4f, 0, 0.6f, 0.12f, 12, false, Trim(level + 3));
            m.Fragment(0, 0.75f, 0, 0.34f, 1.5f + level * 0.15f, Paint.Hex(0xFF9BD8, 0.9f), 3);
        }

        private static void Garrison(Mold m, int level, int size)
        {
            Base(m, size, Soil);
            m.Block(0.2f, 0.12f, 0.2f, 1.1f, 0.6f, 1.0f, Wood);
            m.Roof(0.2f, 0.72f, 0.2f, 1.3f, 0.5f, 1.2f, true, Trim(level + 1), Wood);
            m.Block(0.2f, 0.12f, -0.32f, 0.35f, 0.45f, 0.05f, Night);
            for (int i = 0; i < 5; i++) m.Drum(-0.7f, 0.12f, -0.7f + i * 0.35f, 0.09f, 0, 0.7f, 5, Wood.Mix(Plaster, 0.3f));
            m.Block(0.7f, 0.12f, -0.65f, 0.07f, 1.3f, 0.07f, Wood);
            m.Block(0.5f, 1.05f, -0.65f, 0.4f, 0.3f, 0.04f, Trim(level + 1));
        }

        private static void Spiketrap(Mold m, int level, int size)
        {
            m.Ring(0, 0.05f, 0, 0.32f, 0.08f, 10, false, DarkStone);
            for (int i = 0; i < 6; i++)
            {
                double a = i * Math.PI / 3;
                m.Drum((float)Math.Cos(a) * 0.3f, 0.05f, (float)Math.Sin(a) * 0.3f, 0.06f, 0, 0.22f, 4, Trim(level + 2));
            }
            m.Drum(0, 0.02f, 0, 0.14f, 0.1f, 0.06f, 6, Fire);
        }

        private static void Wall(Mold m, int level, int size)
        {
            Paint body = level >= 4 ? Night.Mix(Stone, 0.3f) : level >= 3 ? Slate : level >= 2 ? Stone : Wood.Mix(Clay, 0.4f);
            m.Block(0, 0, 0, 0.98f, 0.55f + level * 0.06f, 0.98f, body.Dark(0.08f), body);
            m.Block(0, 0.55f + level * 0.06f, 0, 0.62f, 0.16f, 0.62f, Trim(level + 1));
        }
    }
}
