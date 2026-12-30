using System.Collections.Generic;
using Astra.Art;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>The painted pictures of the ArtBook as Unity sprites, cut out once each.</summary>
    internal static class Pictures
    {
        private static readonly int FlashId = Shader.PropertyToID("_Flash");
        private static readonly MaterialPropertyBlock block = new();
        private static ArtBook book;
        private static Texture2D[] sheets;
        private static Sprite[] sprites;
        private static readonly Dictionary<int, Sprite> signs = new();
        private static readonly Dictionary<string, Sprite> parts = new();
        /// <summary>The pack lays its windows out on a screen that is 1536 high, ours is 720 high: so many of its points are 100 units here.</summary>
        private const float WindowPoints = 100 * 1536f / 720;
        private static readonly Dictionary<int, (int, Sprite)[]> strips = new();
        /// <summary>Half a tile on the screen, in the pack's pictures.</summary>
        public const float HalfTile = 56;
        private static Material plain, dyed;
        private static readonly HashSet<Texture2D> world = new();
        private static Texture2D blank;

        public static ArtBook Book
        {
            get
            {
                if (book != null) return book;
                TextAsset list = Resources.Load<TextAsset>("art");
                book = list == null ? new ArtBook() : ArtBook.Parse(list.text);
                sheets = new Texture2D[book.sheets.Length];
                sprites = new Sprite[book.frames.Length];
                return book;
            }
        }

        private static Material Look(Sprite sprite)
        {
            if (plain == null)
            {
                plain = new Material(Resources.Load<Shader>("AstraSprite"));
                dyed = new Material(plain);
                dyed.SetFloat("_Full", Book.full);
                dyed.SetColor("_Own", Cloth("own"));
                dyed.SetColor("_Foe", Cloth("foe"));
            }
            return world.Contains(sprite.texture) ? dyed : plain;
        }

        private static Color Cloth(string side) => Book.sides.TryGetValue(side, out float[] c) ? new Color(c[0], c[1], c[2]) : Color.white;

        /// <summary>A colour for the whole picture, and in its opacity the side whose cloth it wears: see AstraSprite.shader.</summary>
        public static Color Worn(Color c, bool foe) => new(c.r, c.g, c.b, foe ? c.a * 0.49f : 0.51f + c.a * 0.49f);

        public static Texture2D Sheet(int i)
        {
            if (sheets[i] != null) return sheets[i];
            Texture2D sheet = Store.Load<Texture2D>(Book.bundles[i], Book.File(i));
            if (sheet == null) return Blank;
            if (Book.world[i]) world.Add(sheet);
            return sheets[i] = sheet;
        }

        /// <summary>Clear: what is shown when a bundle is lost, until the player is told. See Store.</summary>
        private static Texture2D Blank
        {
            get
            {
                if (blank != null) return blank;
                blank = new Texture2D(4, 4) { name = "blank" };
                blank.SetPixels32(new Color32[16]);
                blank.Apply();
                return blank;
            }
        }

        /// <summary>All of this is painted soon: its sheets are read meanwhile.</summary>
        public static void Ahead(string role, int level)
        {
            if (Book.Of(Book.Shown(role), level) is not { } look) return;
            foreach (int i in Book.Sheets(look))
                if (sheets[i] == null) Store.Ahead(Book.bundles[i], Book.File(i));
        }

        /// <summary>The same for a few movements of a figure.</summary>
        public static void Ahead(string role, int level, string[] moves)
        {
            if (Book.Of(Book.Shown(role), level)?.clips is not { } clips) return;
            HashSet<int> on = new();
            foreach (string move in moves)
                if (clips.TryGetValue(move, out ArtBook.Clip clip))
                    foreach (int frame in clip.frames) on.Add((int)Book.frames[frame][0]);
            foreach (int i in on)
                if (sheets[i] == null) Store.Ahead(Book.bundles[i], Book.File(i));
        }

        /// <summary>Lets go of all sheets and what is cut out of them; what is on the screen keeps its own. The parts of windows stay, some window is always near.</summary>
        public static void Forget()
        {
            System.Array.Clear(sheets, 0, sheets.Length);
            System.Array.Clear(sprites, 0, sprites.Length);
            signs.Clear();
            strips.Clear();
            world.Clear(); // it would hold on to them; a sheet is entered again before anything is cut out of it
        }

        /// <summary>Its pivot is the spot on the ground it stands on.</summary>
        public static Sprite Of(int frame)
        {
            if (sprites[frame] == null) sprites[frame] = Cut(frame, -Book.frames[frame][5] / Book.frames[frame][3], -Book.frames[frame][6] / Book.frames[frame][4], Book.pixelsPerUnit);
            return sprites[frame];
        }

        /// <summary>
        /// A picture in upright strips, each half a tile wide, counted from the one to the right of its pivot. So every piece of a
        /// long wall can have an order of its own, and people walk around all of it.
        /// </summary>
        public static (int place, Sprite sprite)[] Strips(int frame)
        {
            if (strips.TryGetValue(frame, out (int, Sprite)[] all) && all[0].Item2 != null) return all;
            float[] f = Book.frames[frame];
            int first = Mathf.FloorToInt(f[5] / HalfTile), last = Mathf.CeilToInt((f[5] + f[3]) / HalfTile) - 1;
            all = new (int, Sprite)[last - first + 1];
            for (int i = 0; i < all.Length; i++)
            {
                float from = Mathf.Max(f[5], (first + i) * HalfTile), to = Mathf.Min(f[5] + f[3], (first + i + 1) * HalfTile);
                Texture2D sheet = Sheet((int)f[0]);
                all[i] = (first + i, Sprite.Create(sheet, On(sheet, f[1] + from - f[5], f[2], to - from, f[4]), new Vector2(-from / (to - from), -f[6] / f[4]),
                    Book.pixelsPerUnit, 0, SpriteMeshType.FullRect));
            }
            return strips[frame] = all;
        }

        public static bool Has(string role) => Book.icons.ContainsKey(role);

        /// <summary>An icon as a sprite one unit wide, to float over things. Null if there is none.</summary>
        public static Sprite Sign(string role)
        {
            role = Book.Shown(role);
            if (!Book.icons.TryGetValue(role, out int[] icon)) return null;
            if (!signs.TryGetValue(icon[0], out Sprite s) || s == null) signs[icon[0]] = s = Cut(icon[0], 0.5f, 0.5f, Book.frames[icon[0]][3]);
            return s;
        }

        /// <summary>A part of a window, to be stretched from its middle. Its corners are as large as in the pack's own windows.</summary>
        public static Sprite Part(string name)
        {
            if (parts.TryGetValue(name, out Sprite s) && s != null) return s;
            int[] p = Book.parts[name];
            Texture2D sheet = Store.Load<Texture2D>("windows", "Art/Screen/windows.png");
            if (sheet == null) sheet = Blank;
            return parts[name] = Sprite.Create(sheet, On(sheet, p[0], p[1], p[2], p[3]), new Vector2(0.5f, 0.5f), WindowPoints, 0,
                SpriteMeshType.FullRect, sheet == blank ? Vector4.zero : new Vector4(p[4], p[5], p[6], p[7]));
        }

        /// <summary>How high a part is by itself, in units of the screen.</summary>
        public static float High(string part) => Book.parts[part][3] * 100 / WindowPoints;

        /// <summary>The background of a whole screen.</summary>
        public static Texture2D Back(string name) => Store.Load<Texture2D>("back-" + name, "Art/Screen/back-" + name + ".png");

        public static Texture2D Ground => Store.Load<Texture2D>("ground", "Art/World/ground.png");

        private static Rect On(Texture2D sheet, float x, float y, float wide, float high) => sheet == blank ? new Rect(0, 0, 4, 4) : new Rect(x, y, wide, high);

        private static Sprite Cut(int frame, float pivotX, float pivotY, float pixelsPerUnit)
        {
            float[] f = Book.frames[frame];
            Texture2D sheet = Sheet((int)f[0]);
            return Sprite.Create(sheet, On(sheet, f[1], f[2], f[3], f[4]), new Vector2(pivotX, pivotY), pixelsPerUnit, 0, SpriteMeshType.FullRect);
        }

        /// <summary>How far a picture reaches above the spot it stands on, in units of the world.</summary>
        public static float Height(int frame) =>
            Mathf.Max(0.3f, (Book.frames[frame][6] + Book.frames[frame][4]) / Book.pixelsPerUnit / Mathf.Cos(CameraRig.Pitch * Mathf.Deg2Rad));

        public static SpriteRenderer Put(Sprite sprite, Transform parent, int order)
        {
            GameObject o = new(sprite.name.Length > 0 ? sprite.name : "Picture");
            o.transform.SetParent(parent, false);
            o.transform.rotation = CameraRig.Facing;
            SpriteRenderer r = o.AddComponent<SpriteRenderer>();
            r.sharedMaterial = Look(sprite);
            r.sprite = sprite;
            r.sortingOrder = order;
            return r;
        }

        public static void Flash(SpriteRenderer r, float share)
        {
            if (share <= 0)
            {
                r.SetPropertyBlock(null); // back into the common batch
                return;
            }
            r.GetPropertyBlock(block);
            block.SetFloat(FlashId, share);
            r.SetPropertyBlock(block);
        }
    }
}
