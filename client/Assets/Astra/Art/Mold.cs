using System;
using System.Collections.Generic;

namespace Astra.Art
{
    /// <summary>Colour with a glow share: 0 is lit by the sun, 1 shines by itself.</summary>
    public readonly struct Paint
    {
        public readonly float r, g, b, glow;

        public Paint(float r, float g, float b, float glow = 0)
        {
            this.r = r;
            this.g = g;
            this.b = b;
            this.glow = glow;
        }

        public static Paint Hex(int rgb, float glow = 0) =>
            new Paint((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, glow);

        public Paint Mix(Paint o, float share) =>
            new Paint(r + (o.r - r) * share, g + (o.g - g) * share, b + (o.b - b) * share, glow + (o.glow - glow) * share);

        public Paint Dark(float by = 0.25f) => new Paint(r * (1 - by), g * (1 - by), b * (1 - by), glow);
    }

    /// <summary>
    /// Collects flat-shaded solids: three numbers per corner for place and direction, four for paint, three corners per
    /// triangle. x and z lie on the ground (1 = one tile), y points up. Knows nothing about the engine.
    /// </summary>
    public sealed class Mold
    {
        public readonly List<float> places = new();
        public readonly List<float> normals = new();
        public readonly List<float> paints = new();

        public int Corners => places.Count / 3;

        public void Triangle(float[] a, float[] b, float[] c, float[] outward, Paint p)
        {
            float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
            float vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            float n = (float)Math.Sqrt(nx * nx + ny * ny + nz * nz);
            if (n < 1e-7f) return;
            if (nx * outward[0] + ny * outward[1] + nz * outward[2] < 0) n = -n;
            foreach (float[] v in new[] { a, b, c })
            {
                places.Add(v[0]);
                places.Add(v[1]);
                places.Add(v[2]);
                normals.Add(nx / n);
                normals.Add(ny / n);
                normals.Add(nz / n);
                paints.Add(p.r);
                paints.Add(p.g);
                paints.Add(p.b);
                paints.Add(p.glow);
            }
        }

        public void Quad(float[] a, float[] b, float[] c, float[] d, float[] outward, Paint p)
        {
            Triangle(a, b, c, outward, p);
            Triangle(a, c, d, outward, p);
        }

        /// <summary>A block standing on y0, centred on x and z.</summary>
        public void Block(float x, float y0, float z, float wide, float high, float deep, Paint side, Paint top)
        {
            float l = x - wide / 2, r = x + wide / 2, n = z - deep / 2, f = z + deep / 2, y1 = y0 + high;
            float[] a = { l, y0, n }, b = { r, y0, n }, c = { r, y0, f }, d = { l, y0, f };
            float[] e = { l, y1, n }, g = { r, y1, n }, h = { r, y1, f }, i = { l, y1, f };
            Quad(a, b, g, e, new float[] { 0, 0, -1 }, side);
            Quad(b, c, h, g, new float[] { 1, 0, 0 }, side);
            Quad(c, d, i, h, new float[] { 0, 0, 1 }, side);
            Quad(d, a, e, i, new float[] { -1, 0, 0 }, side);
            Quad(e, g, h, i, new float[] { 0, 1, 0 }, top);
        }

        public void Block(float x, float y0, float z, float wide, float high, float deep, Paint p) => Block(x, y0, z, wide, high, deep, p, p);

        /// <summary>A many-sided drum, cone (rTop 0) or funnel.</summary>
        public void Drum(float x, float y0, float z, float rBottom, float rTop, float high, int sides, Paint side, Paint top, float turn = 0)
        {
            float y1 = y0 + high;
            float[] peak = { x, y1, z };
            for (int i = 0; i < sides; i++)
            {
                double p = (i + turn) * 2 * Math.PI / sides, q = (i + 1 + turn) * 2 * Math.PI / sides;
                float px = (float)Math.Cos(p), pz = (float)Math.Sin(p), qx = (float)Math.Cos(q), qz = (float)Math.Sin(q);
                float[] a = { x + px * rBottom, y0, z + pz * rBottom }, b = { x + qx * rBottom, y0, z + qz * rBottom };
                float[] c = { x + qx * rTop, y1, z + qz * rTop }, d = { x + px * rTop, y1, z + pz * rTop };
                float[] outward = { px + qx, (rBottom - rTop) / Math.Max(high, 0.01f), pz + qz };
                Quad(a, b, c, d, outward, side);
                Triangle(d, c, peak, new float[] { 0, 1, 0 }, top);
            }
        }

        public void Drum(float x, float y0, float z, float rBottom, float rTop, float high, int sides, Paint p, float turn = 0) =>
            Drum(x, y0, z, rBottom, rTop, high, sides, p, p, turn);

        /// <summary>A gable roof; the ridge runs along x, or along z.</summary>
        public void Roof(float x, float y0, float z, float wide, float high, float deep, bool alongX, Paint p, Paint gable)
        {
            float l = x - wide / 2, r = x + wide / 2, n = z - deep / 2, f = z + deep / 2, y1 = y0 + high;
            float[] a = { l, y0, n }, b = { r, y0, n }, c = { r, y0, f }, d = { l, y0, f };
            if (alongX)
            {
                float[] s = { l, y1, z }, t = { r, y1, z };
                Quad(a, b, t, s, new float[] { 0, 1, -1 }, p);
                Quad(d, c, t, s, new float[] { 0, 1, 1 }, p);
                Triangle(a, d, s, new float[] { -1, 0, 0 }, gable);
                Triangle(b, c, t, new float[] { 1, 0, 0 }, gable);
            }
            else
            {
                float[] s = { x, y1, n }, t = { x, y1, f };
                Quad(a, d, t, s, new float[] { -1, 1, 0 }, p);
                Quad(b, c, t, s, new float[] { 1, 1, 0 }, p);
                Triangle(a, b, s, new float[] { 0, 0, -1 }, gable);
                Triangle(d, c, t, new float[] { 0, 0, 1 }, gable);
            }
        }

        /// <summary>A pointed crystal, thickest at a third of its height.</summary>
        public void Fragment(float x, float y0, float z, float r, float high, Paint p, int sides = 6, float turn = 0)
        {
            Drum(x, y0, z, r * 0.45f, r, high * 0.35f, sides, p.Dark(0.15f), p, turn);
            Drum(x, y0 + high * 0.35f, z, r, 0, high * 0.65f, sides, p, turn);
        }

        public void Ball(float x, float y, float z, float r, int sides, Paint p)
        {
            const int Rings = 4;
            for (int i = 0; i < Rings; i++)
            {
                double a = Math.PI * i / Rings - Math.PI / 2, b = Math.PI * (i + 1) / Rings - Math.PI / 2;
                float ya = y + r * (float)Math.Sin(a), yb = y + r * (float)Math.Sin(b);
                float ra = r * (float)Math.Cos(a), rb = r * (float)Math.Cos(b);
                for (int s = 0; s < sides; s++)
                {
                    double t = s * 2 * Math.PI / sides, u = (s + 1) * 2 * Math.PI / sides;
                    float[] k = { x + ra * (float)Math.Cos(t), ya, z + ra * (float)Math.Sin(t) };
                    float[] l = { x + ra * (float)Math.Cos(u), ya, z + ra * (float)Math.Sin(u) };
                    float[] m = { x + rb * (float)Math.Cos(u), yb, z + rb * (float)Math.Sin(u) };
                    float[] n = { x + rb * (float)Math.Cos(t), yb, z + rb * (float)Math.Sin(t) };
                    float[] outward = { (k[0] + m[0]) / 2 - x, (k[1] + m[1]) / 2 - y, (k[2] + m[2]) / 2 - z };
                    Quad(k, l, m, n, outward, p);
                }
            }
        }

        /// <summary>A flat ring standing upright (axis along z) or lying (axis up).</summary>
        public void Ring(float x, float y, float z, float r, float thick, int sides, bool upright, Paint p)
        {
            for (int i = 0; i < sides; i++)
            {
                double a = i * 2 * Math.PI / sides, b = (i + 1) * 2 * Math.PI / sides;
                float[] At(double angle, float radius, float side)
                {
                    float c = (float)Math.Cos(angle) * radius, s = (float)Math.Sin(angle) * radius;
                    return upright ? new[] { x + c, y + s, z + side } : new[] { x + c, y + side, z + s };
                }
                float half = thick / 2;
                float[] front = upright ? new float[] { 0, 0, 1 } : new float[] { 0, 1, 0 };
                float[] back = { -front[0], -front[1], -front[2] };
                float[] mid = At((a + b) / 2, 1, 0);
                float[] outward = { mid[0] - x, mid[1] - y, mid[2] - z }, inward = { x - mid[0], y - mid[1], z - mid[2] };
                Quad(At(a, r - half, half), At(b, r - half, half), At(b, r + half, half), At(a, r + half, half), front, p);
                Quad(At(a, r - half, -half), At(b, r - half, -half), At(b, r + half, -half), At(a, r + half, -half), back, p);
                Quad(At(a, r + half, -half), At(b, r + half, -half), At(b, r + half, half), At(a, r + half, half), outward, p);
                Quad(At(a, r - half, -half), At(b, r - half, -half), At(b, r - half, half), At(a, r - half, half), inward, p);
            }
        }
    }
}
