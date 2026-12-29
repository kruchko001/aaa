using Astra.Art;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>Plain shapes in one colour: rings, plates and bars.</summary>
    internal static class Marks
    {
        private static readonly Paint White = new(1, 1, 1, 1);
        private static Mesh ring, plate, bar, disc;

        /// <summary>A ring on the ground, or over everything for a blast.</summary>
        public static GameObject Ring(Transform parent, Vector3 at, float radius, Color c, int order = Body.OnFloor)
        {
            if (ring == null)
            {
                Mold m = new();
                m.Ring(0, 0.02f, 0, 1, 0.03f, 48, false, White);
                ring = Solids.ToMesh(m, "ring");
            }
            GameObject o = Solids.PutMark(ring, parent, at, c, order);
            o.transform.localScale = new Vector3(radius, 1, radius);
            return o;
        }

        /// <summary>A flat round spot, such as a shadow.</summary>
        public static GameObject Disc(Transform parent, Vector3 at, float radius, Color c)
        {
            if (disc == null)
            {
                Mold m = new();
                m.Drum(0, 0.01f, 0, 1, 1, 0.01f, 24, White);
                disc = Solids.ToMesh(m, "disc");
            }
            GameObject o = Solids.PutMark(disc, parent, at, c, Body.OnFloor);
            o.transform.localScale = new Vector3(radius, 1, radius);
            return o;
        }

        /// <summary>A square of one tile, just above the ground.</summary>
        public static GameObject Plate(Transform parent, Vector3 at, float size, Color c)
        {
            if (plate == null)
            {
                Mold m = new();
                m.Block(0, 0.005f, 0, 1, 0.02f, 1, White);
                plate = Solids.ToMesh(m, "plate");
            }
            GameObject o = Solids.PutMark(plate, parent, at, c, Body.OnFloor);
            o.transform.localScale = new Vector3(size, 1, size);
            return o;
        }

        /// <summary>An upright strip one unit wide whose left end is its origin.</summary>
        public static GameObject Bar(Transform parent, Vector3 at, float width, float height, Color c, int order)
        {
            if (bar == null)
            {
                Mold m = new();
                m.Quad(new float[] { 0, 0, 0 }, new float[] { 1, 0, 0 }, new float[] { 1, 1, 0 }, new float[] { 0, 1, 0 }, new float[] { 0, 0, -1 }, White);
                bar = Solids.ToMesh(m, "bar");
            }
            GameObject o = Solids.PutMark(bar, parent, at, c, order);
            o.transform.localScale = new Vector3(width, height, 1);
            return o;
        }
    }

    /// <summary>Shown only on what is hurt, and made only then.</summary>
    internal sealed class HealthBar
    {
        private readonly Transform parent;
        private readonly float width;
        private readonly Color colour;
        private Transform root, fill;
        private Vector3 place;
        private bool seen, low;
        private int shown;

        public HealthBar(Transform parent, float width, Color colour) => (this.parent, this.width, this.colour) = (parent, width, colour);

        private void Make()
        {
            root = new GameObject("Health").transform;
            root.SetParent(parent, false);
            root.rotation = CameraRig.Facing;
            Marks.Bar(root, new Vector3(-width / 2 - 0.03f, -0.03f, 0.02f), width + 0.06f, 0.16f, new Color(0.1f, 0.1f, 0.18f), Body.Bars);
            fill = Marks.Bar(root, new Vector3(-width / 2, 0, 0), width, 0.1f, colour, Body.Bars + 1).transform;
        }

        public void Show(Vector3 at, int hp, int full)
        {
            bool visible = hp > 0 && hp < full;
            if (visible != seen)
            {
                seen = visible;
                if (root is null) Make();
                root.gameObject.SetActive(visible);
            }
            if (!visible) return;
            if (at != place) root.position = place = at;
            if (hp == shown) return;
            shown = hp;
            float share = hp / (float)full;
            fill.localScale = new Vector3(width * share, 0.1f, 1);
            if (share < 0.35f == low) return;
            low = !low;
            Solids.Colour(fill.gameObject, low ? new Color(0.95f, 0.35f, 0.3f) : colour);
        }

        public void Remove()
        {
            if (root is not null) Object.Destroy(root.gameObject);
        }
    }
}
