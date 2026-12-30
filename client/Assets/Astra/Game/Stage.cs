using System;
using System.Collections.Generic;
using Astra.Rules;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>The ground every town stands on, and the wood around it. The same wood every time.</summary>
    internal static class Stage
    {
        private const int Wild = 22;

        /// <summary>The ground is this many tiles wide; known once the content has arrived.</summary>
        public static int Size { get; private set; } = 60;
        /// <summary>The Town Center of a new town stands here. More land came at two sides only, so this is not the middle of the ground.</summary>
        public static Vector3 Middle => new(27, 0, 27);

        public static GameObject Make(int grid, Transform parent)
        {
            Size = grid;
            GameObject stage = new("Stage");
            stage.transform.SetParent(parent, false);
            MeshRenderer ground = stage.AddComponent<MeshRenderer>();
            stage.AddComponent<MeshFilter>().sharedMesh = Ground(grid);
            ground.sharedMaterial = new Material(Resources.Load<Shader>("AstraGround")) { mainTexture = Pictures.Ground };
            for (int i = 0; i < 26; i++)
            {
                Vector3 at = new(Mathf.Lerp(2, grid - 2, Noise(i, 3)), 0, Mathf.Lerp(2, grid - 2, Noise(i, 7)));
                Body.Put("scene/grass", 1 + i % 2, 1, stage.transform, at).LieDown(0.6f);
            }
            const float Gap = 3.1f;
            int cells = Mathf.CeilToInt((grid + 2 * Wild) / Gap);
            for (int i = 0; i < cells; i++)
                for (int k = 0; k < cells; k++)
                {
                    float x = -Wild + (i + 0.5f + (Noise(i, k) - 0.5f) * 0.6f) * Gap, z = -Wild + (k + 0.5f + (Noise(k + 99, i) - 0.5f) * 0.6f) * Gap;
                    float off = Mathf.Max(-x, -z, x - grid, z - grid); // how far outside the field
                    if (off < 1) continue;
                    float kind = Noise(i * 7, k * 5);
                    int pick = 1 + (int)(Noise(i * 3, k * 11) * 12);
                    if (off < 4)
                    {
                        if (kind < 0.45f) Body.Put("scene/tree", 1 + pick % 6, 1, stage.transform, new Vector3(x, 0, z));
                        else if (kind < 0.62f) Body.Put("scene/rock", 1 + pick % 3, 1, stage.transform, new Vector3(x, 0, z));
                    }
                    else if (kind < 0.012f) Body.Put("scene/ruin", 1, 1, stage.transform, new Vector3(x, 0, z));
                    else if (kind < 0.08f) Body.Put("scene/rock", 1, 1, stage.transform, new Vector3(x, 0, z));
                    else Body.Put("scene/wood", 1 + pick % 4, 1, stage.transform, new Vector3(x, 0, z));
                }
            return stage;
        }

        /// <summary>One square for the field and darker land around it. The picture lies upright as on the screen, so it is not distorted.</summary>
        private static Mesh Ground(int grid)
        {
            const float Repeat = 13; // units of the world, along the screen
            List<Vector3> places = new();
            List<Vector2> parts = new();
            List<Color> colours = new();
            List<int> order = new();
            float[] line = { -Wild - 30, -5, 0, grid, grid + 5, grid + Wild + 30 };
            float[] light = { 0.42f, 0.55f, 1, 1, 0.55f, 0.42f };
            for (int i = 0; i < line.Length; i++)
                for (int k = 0; k < line.Length; k++)
                {
                    float x = line[i], z = line[k], l = Mathf.Min(light[i], light[k]);
                    places.Add(new Vector3(x, 0, z));
                    parts.Add(new Vector2(x - z, (x + z) * 0.75f) * (0.70711f / Repeat));
                    colours.Add(new Color(l, l, l));
                    if (i == 0 || k == 0) continue;
                    int a = places.Count - 1, n = line.Length;
                    order.AddRange(new[] { a, a - 1, a - n - 1, a, a - n - 1, a - n });
                }
            Mesh mesh = new() { name = "ground" };
            mesh.SetVertices(places);
            mesh.SetUVs(0, parts);
            mesh.SetColors(colours);
            mesh.SetTriangles(order, 0);
            mesh.RecalculateBounds();
            return mesh;
        }

        /// <summary>A plot that is not the player's yet: dark, with trees and rocks on it. Always the same ones.</summary>
        public static GameObject Overgrown(Transform parent, int plot, Vector3 middle, int size)
        {
            GameObject o = new("Wild " + plot);
            o.transform.SetParent(parent, false);
            Marks.Plate(o.transform, middle, size, new Color(0.03f, 0.07f, 0.1f, 0.42f)).GetComponent<MeshRenderer>().sortingOrder = Body.Floor + 1;
            for (int i = 0; i < 4; i++)
            {
                float x = (i % 2 + 0.2f + Noise(plot, i) * 0.6f) / 2 - 0.5f, z = (i / 2 + 0.2f + Noise(plot + 50, i) * 0.6f) / 2 - 0.5f;
                bool rock = Noise(plot, i + 20) < 0.12f;
                Body.Put(rock ? "scene/rock" : "scene/tree", 1 + (int)(Noise(plot, i + 40) * (rock ? 2.99f : 4.99f)), 1, o.transform, middle + new Vector3(x, 0, z) * size);
            }
            return o;
        }

        /// <summary>The number of the building a finger points at, 0 for none: the foremost one of which something is seen there. Between the pictures it is the one on whose ground the finger lies.</summary>
        public static int Under(CameraRig rig, Vector2 screen, IEnumerable<(int id, int x, int y, int turn, Content.BuildingDef def, Body body)> all)
        {
            Vector3 p = rig.Ground(screen);
            int tx = Mathf.FloorToInt(p.x), ty = Mathf.FloorToInt(p.z), seen = 0, stands = 0, front = int.MinValue;
            foreach ((int id, int x, int y, int turn, Content.BuildingDef def, Body body) in all)
            {
                if (tx >= x && ty >= y && tx < x + def.size && ty < y + def.size && def.Covers(turn, tx - x, ty - y)) stands = id;
                int order = body.Front(rig.Beside(body.transform.position, screen));
                if (order > front) (seen, front) = (id, order);
            }
            return seen != 0 ? seen : stands;
        }

        /// <summary>The nearest free place around a spot, so that a new building never starts out in the wrong place. If there is none, the spot itself, and found is false.</summary>
        public static (int x, int y, bool found) Nearest(int size, Vector3 near, Func<int, int, bool> free)
        {
            int cx = Mathf.RoundToInt(near.x - size / 2f), cy = Mathf.RoundToInt(near.z - size / 2f);
            for (int r = 0; r < Size; r++)
                for (int x = cx - r; x <= cx + r; x++)
                    for (int y = cy - r; y <= cy + r; y++)
                        if ((Math.Abs(x - cx) == r || Math.Abs(y - cy) == r) && free(x, y)) return (x, y, true);
            return (cx, cy, false);
        }

        public static float Noise(int a, int b)
        {
            unchecked
            {
                uint h = (uint)(a * 374761393 + b * 668265263);
                h = (h ^ h >> 13) * 1274126177;
                return ((h ^ h >> 16) & 0xFFFF) / 65535f;
            }
        }
    }
}
