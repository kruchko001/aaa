// Usage: dotnet run -- out.png        A sheet with every model in the catalogue.
using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using Astra.Art;

internal static class Program
{
    private const int Cell = 200, Columns = 9;

    private static void Main(string[] args)
    {
        Dictionary<string, int> sizes = new()
        {
            ["towncenter"] = 4, ["house"] = 2, ["oilrefinery"] = 2, ["waracademy"] = 2, ["tower"] = 2, ["catapult"] = 2,
            ["ballistatower"] = 2, ["garrison"] = 2, ["spiketrap"] = 1, ["wall"] = 1, ["scaffold"] = 3, ["rubble"] = 3,
        };
        List<(Mold, float)> all = new();
        foreach (Catalogue.Entry e in Catalogue.Entries)
        {
            string name = e.role.Substring(e.role.IndexOf('/') + 1);
            bool building = e.role.StartsWith("building/");
            int size = sizes.TryGetValue(name, out int s) ? s : building ? 3 : 1;
            foreach (int level in building ? new[] { 1, 5 } : new[] { 1 })
                all.Add((Catalogue.Make(e.role, level, size), building || size > 1 ? size : 1.1f));
        }
        all.Add((Catalogue.Make("no/such/role", 1, 2), 2));
        int rows = (all.Count + Columns - 1) / Columns, w = Columns * Cell, h = rows * Cell;
        byte[] rgb = new byte[w * h * 3];
        for (int i = 0; i < w * h; i++) { rgb[i * 3] = 98; rgb[i * 3 + 1] = 142; rgb[i * 3 + 2] = 112; }
        float[] depth = Enumerable.Repeat(float.MaxValue, w * h).ToArray();
        int corners = 0;
        for (int i = 0; i < all.Count; i++)
        {
            Draw(all[i].Item1, all[i].Item2, i % Columns * Cell, i / Columns * Cell, rgb, depth, w, h);
            corners += all[i].Item1.Corners;
        }
        File.WriteAllBytes(args[0], Png(rgb, w, h));
        Console.WriteLine($"{all.Count} models, {corners / 3} triangles, largest {all.Max(a => a.Item1.Corners / 3)}");
    }

    private static void Draw(Mold m, float size, int left, int top, byte[] rgb, float[] depth, int w, int h)
    {
        // the camera of the game: turned 45 degrees, looking down 35
        double yaw = Math.PI / 4, pitch = 35 * Math.PI / 180;
        float scale = Cell / (size * 1.75f);
        for (int t = 0; t < m.Corners; t += 3)
        {
            float[] sx = new float[3], sy = new float[3], sz = new float[3];
            for (int k = 0; k < 3; k++)
            {
                float x = m.places[(t + k) * 3], y = m.places[(t + k) * 3 + 1], z = m.places[(t + k) * 3 + 2];
                double rx = x * Math.Cos(yaw) - z * Math.Sin(yaw), rz = x * Math.Sin(yaw) + z * Math.Cos(yaw);
                sx[k] = left + Cell / 2f + (float)rx * scale;
                sy[k] = top + Cell * 0.68f - (float)(y * Math.Cos(pitch) + rz * Math.Sin(pitch)) * scale;
                sz[k] = (float)(rz * Math.Cos(pitch) - y * Math.Sin(pitch));
            }
            float light = Light(m.normals[t * 3], m.normals[t * 3 + 1], m.normals[t * 3 + 2]), glow = m.paints[t * 4 + 3];
            light += (1 - light) * glow;
            float area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0]);
            if (Math.Abs(area) < 1e-6f) continue;
            for (int py = Math.Max(top, (int)sy.Min()); py <= Math.Min(top + Cell - 1, (int)sy.Max() + 1); py++)
                for (int px = Math.Max(left, (int)sx.Min()); px <= Math.Min(left + Cell - 1, (int)sx.Max() + 1); px++)
                {
                    float a = ((sx[1] - px) * (sy[2] - py) - (sx[2] - px) * (sy[1] - py)) / area;
                    float b = ((sx[2] - px) * (sy[0] - py) - (sx[0] - px) * (sy[2] - py)) / area, c = 1 - a - b;
                    if (a < 0 || b < 0 || c < 0) continue;
                    float z = a * sz[0] + b * sz[1] + c * sz[2];
                    int i = py * w + px;
                    if (i >= depth.Length || z >= depth[i]) continue;
                    depth[i] = z;
                    for (int ch = 0; ch < 3; ch++) rgb[i * 3 + ch] = (byte)Math.Clamp(m.paints[t * 4 + ch] * light * 255, 0, 255);
                }
        }
    }

    /// <summary>Same formula as Resources/AstraSolid.shader.</summary>
    private static float Light(float x, float y, float z) => Math.Clamp(0.62f + 0.43f * (-0.62f * x + 0.72f * y - 0.31f * z), 0.35f, 1.05f);

    private static byte[] Png(byte[] rgb, int w, int h)
    {
        using MemoryStream file = new();
        file.Write(new byte[] { 137, 80, 78, 71, 13, 10, 26, 10 });
        void Chunk(string type, byte[] data)
        {
            byte[] body = type.Select(c => (byte)c).Concat(data).ToArray();
            uint crc = 0xFFFFFFFF;
            foreach (byte b in body)
            {
                crc ^= b;
                for (int k = 0; k < 8; k++) crc = (crc & 1) != 0 ? 0xEDB88320 ^ crc >> 1 : crc >> 1;
            }
            file.Write(Big(data.Length));
            file.Write(body);
            file.Write(Big((int)~crc));
        }
        Chunk("IHDR", Big(w).Concat(Big(h)).Concat(new byte[] { 8, 2, 0, 0, 0 }).ToArray());
        using MemoryStream packed = new();
        using (ZLibStream z = new(packed, CompressionLevel.Fastest, true))
            for (int y = 0; y < h; y++)
            {
                z.WriteByte(0);
                z.Write(rgb, y * w * 3, w * 3);
            }
        Chunk("IDAT", packed.ToArray());
        Chunk("IEND", Array.Empty<byte>());
        return file.ToArray();
    }

    private static byte[] Big(int v) => new[] { (byte)(v >> 24), (byte)(v >> 16), (byte)(v >> 8), (byte)v };
}
