using System.Collections.Generic;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>A part of a texture, with the role it shows.</summary>
    internal sealed class Pic
    {
        public readonly Texture texture;
        public readonly Rect part;
        public readonly string name;

        public Pic(Texture texture, Rect part, string name) => (this.texture, this.part, this.name) = (texture, part, name);

        /// <summary>Its width for each piece of its height.</summary>
        public float Shape => part.width * texture.width / (part.height * texture.height);
    }

    /// <summary>Pictures for buttons: from the ArtBook, or photographed from the generated model.</summary>
    internal static class Icons
    {
        /// <summary>A layer the game camera never shows.</summary>
        public const int Layer = 31;
        private const int Pixels = 160;
        private static readonly Dictionary<(string, int), RenderTexture> made = new();
        private static Camera studio;

        public static Pic Of(string role, int level = 1, int size = 1)
        {
            role = Pictures.Book.Shown(role, size);
            if (!Pictures.Book.icons.TryGetValue(role, out int[] icons)) return new Pic(Photo(role, level, size), new Rect(0, 0, 1, 1), role);
            float[] f = Pictures.Book.frames[icons[Pictures.Book.Picture(role, level, icons.Length) - 1]];
            Texture2D sheet = Pictures.Sheet((int)f[0]);
            return new Pic(sheet, new Rect(f[1] / sheet.width, f[2] / sheet.height, f[3] / sheet.width, f[4] / sheet.height), role);
        }

        /// <summary>A part of the window sheet as a picture.</summary>
        public static Pic Part(string name)
        {
            int[] p = Pictures.Book.parts[name];
            Texture sheet = Pictures.Part(name).texture;
            return new Pic(sheet, new Rect(p[0] / (float)sheet.width, p[1] / (float)sheet.height, p[2] / (float)sheet.width, p[3] / (float)sheet.height), name);
        }

        private static Texture Photo(string role, int level, int size)
        {
            if (made.TryGetValue((role, level), out RenderTexture t) && t != null && t.IsCreated()) return t;
            if (t == null) t = new RenderTexture(Pixels, Pixels, 24) { antiAliasing = 4, name = role };
            made[(role, level)] = t;
            if (studio == null)
            {
                studio = new GameObject("Icon studio").AddComponent<Camera>();
                studio.enabled = false;
                studio.orthographic = true;
                studio.cullingMask = 1 << Layer;
                studio.clearFlags = CameraClearFlags.SolidColor;
                studio.backgroundColor = Color.clear;
                studio.transform.rotation = CameraRig.Facing;
            }
            GameObject model = Solids.Put(role, level, size, null, new Vector3(0, 500, 0), false);
            model.layer = Layer;
            Bounds b = model.GetComponent<MeshRenderer>().bounds;
            float corner = (b.extents.x + b.extents.z) * 0.7071f; // half the width of a square seen from its corner
            studio.orthographicSize = Mathf.Max(corner, b.extents.y * 0.66f + corner * 0.75f, 0.3f) * 1.04f;
            studio.transform.position = b.center - studio.transform.forward * 20;
            studio.targetTexture = t;
            studio.Render();
            studio.targetTexture = null;
            Object.DestroyImmediate(model);
            return t;
        }
    }
}
