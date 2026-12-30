using System;
using System.Collections.Generic;
using Newtonsoft.Json;

namespace Astra.Art
{
    /// <summary>
    /// The list of painted pictures, written by tools/art/import_art.py: which part of which sheet shows a role.
    /// A role that is not in here is drawn from the Catalogue instead.
    /// </summary>
    public sealed class ArtBook
    {
        /// <summary>One look of a role, for one level. A number is a place in frames; -1 means there is none.</summary>
        public sealed class Look
        {
            /// <summary>What stands, what lies flat under it, what is shown instead once a trap has sprung, and what is left when it has fallen.</summary>
            public int body = -1, ground = -1, sprung = -1, rest = -1;
            /// <summary>The far side of a bastion: there is room for troops between it and the body. A tree or a mine that can be visited again.</summary>
            public int behind = -1, ripe = -1;
            /// <summary>What lies on one tile of road, by the neighbours it joins: see Road.</summary>
            public int[] road;
            /// <summary>A wall that goes on to the back left, to the back right, or both. A gate in a wall that runs to the back left, and to the back right.</summary>
            public int left = -1, right = -1, corner = -1;
            /// <summary>The same gates standing open.</summary>
            public int leftOpen = -1, rightOpen = -1;
            /// <summary>Nonzero for a picture that is grown to its place: its size for one tile.</summary>
            public float scale;
            /// <summary>A gun seen from nine sides, from "aims away from us" over "aims left" to "aims at us".</summary>
            public int[] top;
            /// <summary>Something that tumbles as it flies: its pictures, one after the other.</summary>
            public int[] cells;
            /// <summary>Movement: idle, walk or attack, then _ne, _e or _se.</summary>
            public Dictionary<string, Clip> clips;
        }

        public sealed class Clip
        {
            public float fps;
            public int[] frames;

            public int At(float seconds, bool again)
            {
                int i = (int)(Math.Max(0, seconds) * fps);
                return frames[again ? i % frames.Length : Math.Min(i, frames.Length - 1)];
            }

            [JsonIgnore] public float Seconds => frames.Length / fps;
        }

        /// <summary>How a weapon looks and sounds: the sound of its stroke or shot, and the look of what flies, if anything does.</summary>
        public sealed class Weapon
        {
            public string strike = "", shot = "";
            /// <summary>It flies in an arc, comes down from above, or is laid down and waits. Fire and smoke where it leaves, smoke along its way, a blast where it hits. And what does good.</summary>
            public bool high, falls, lies, fires, smokes, bursts, mends;
            /// <summary>So many leave one after the other.</summary>
            public int many = 1;
        }

        /// <summary>Somebody who fights, level by level: the weapon, the sound with which they come, and what they are made of.</summary>
        public sealed class Fighter
        {
            public string[] arms = Array.Empty<string>(), comes = Array.Empty<string>(), makes = Array.Empty<string>();
        }

        public string source = "", licence = "";
        public float pixelsPerUnit;
        public string[] sheets = Array.Empty<string>();
        /// <summary>For every sheet the bundle it lies in: a bundle holds what is needed at the same time. See Store.</summary>
        public string[] bundles = Array.Empty<string>();
        /// <summary>For every sheet whether it shows the world. There an opacity of "full" lets nothing shine through, and what is above it is cloth in the colour of its side.</summary>
        public bool[] world = Array.Empty<bool>();
        public float full = 1;
        /// <summary>The colour of one's "own" cloth and of the "foe" 's: red, green, blue.</summary>
        public Dictionary<string, float[]> sides = new();
        /// <summary>Sheet, x, y (from the bottom), width, height, and the lower left corner as seen from the pivot.</summary>
        public float[][] frames = Array.Empty<float[]>();
        /// <summary>For the pictures of what is built the cells of a coarse grid in which something is seen, row by row from the bottom, a bit each. See Hits.</summary>
        public Dictionary<int, string> edges = new();
        public Dictionary<string, List<Look>> looks = new();
        public Dictionary<string, int[]> icons = new();
        public Dictionary<string, Weapon> weapons = new();
        public Dictionary<string, Fighter> fighters = new();
        /// <summary>The building site of what is not built of a scaffold: building/barracks is shown as scene/site-supplies.</summary>
        public Dictionary<string, string> sites = new();
        /// <summary>The sound of a building, or of a thing in the land, that is chosen.</summary>
        public Dictionary<string, string> taps = new();
        /// <summary>What windows are made of, on the sheet "windows": x, y (from the bottom), width, height, and what keeps its shape when it is stretched: left, bottom, right, top.</summary>
        public Dictionary<string, int[]> parts = new();
        /// <summary>The backgrounds of whole screens, each a picture of its own: back-leather.</summary>
        public string[] backs = Array.Empty<string>();

        /// <summary>The file of a sheet. What stands in the world has a folder of its own, for AstraImport treats the two differently.</summary>
        public string File(int sheet) => "Art/" + (world[sheet] ? "World/" : "Screen/") + sheets[sheet] + ".png";

        /// <summary>Whether a finger hits what a picture shows, at so many of its points to the right of its pivot and above it.</summary>
        public bool Hits(int frame, float x, float y)
        {
            const int Wide = 24, High = 16;
            float[] f = frames[frame];
            float across = (x - f[5]) / f[3], up = (y - f[6]) / f[4];
            if (across < 0 || across >= 1 || up < 0 || up >= 1) return false;
            if (!edges.TryGetValue(frame, out string cells)) return true;
            int cell = (int)(up * High) * Wide + (int)(across * Wide);
            return (Convert.FromBase64String(cells)[cell / 8] & 128 >> cell % 8) != 0;
        }

        /// <summary>The sheets on which a look is painted.</summary>
        public HashSet<int> Sheets(Look look)
        {
            HashSet<int> on = new();
            void Add(int frame)
            {
                if (frame >= 0) on.Add((int)frames[frame][0]);
            }
            foreach (int one in new[] { look.body, look.ground, look.sprung, look.rest, look.behind, look.ripe, look.left, look.right, look.corner, look.leftOpen, look.rightOpen }) Add(one);
            foreach (int[] some in new[] { look.road, look.top, look.cells }) if (some != null) Array.ForEach(some, Add);
            if (look.clips != null) foreach (Clip c in look.clips.Values) Array.ForEach(c.frames, Add);
            return on;
        }

        public static ArtBook Parse(string json) => JsonConvert.DeserializeObject<ArtBook>(json);

        /// <summary>The role as this nation shows it: building/towncenter@rome. The plain role if it has no look of its own.</summary>
        public string Role(string role, string nation) =>
            !string.IsNullOrEmpty(nation) && looks.ContainsKey(role + "@" + nation) ? role + "@" + nation : role;

        /// <summary>
        /// What a role is shown as. The game data can be newer than the app and name things the app has no picture of. Until the
        /// next version brings one they look like the last one of their row (glory-9 like glory-8), or like something plain of their kind.
        /// </summary>
        public string Shown(string role, int size = 1)
        {
            if (icons.ContainsKey(role) || looks.ContainsKey(role) || Catalogue.Has(role)) return role;
            int cut = role.LastIndexOf('-');
            if (cut > 0 && int.TryParse(role.Substring(cut + 1), out int n))
                for (int i = Math.Min(n, 99) - 1; i > 0; i--)
                    if (icons.ContainsKey(role.Substring(0, cut + 1) + i)) return role.Substring(0, cut + 1) + i;
            return role.StartsWith("building/") ? size <= 2 ? "building/house" : size == 3 ? "building/library" : "building/museum"
                : role.StartsWith("thing/") && cut > 0 ? Kind(role) : role.StartsWith("unit/") ? "unit/soldier" : role.StartsWith("sign/") ? "sign/bag" : role;
        }

        /// <summary>What a thing on the land is, whatever its size and whoever it belongs to: a chest for chest-4, a camp for camp-nubian.</summary>
        public static string Kind(string thing) => thing.Split('-')[0];

        /// <summary>The ages of the levels of everything that is painted age by age, by its role without a nation. The game data knows them.</summary>
        [JsonIgnore] public Dictionary<string, int[]> ages = new();

        /// <summary>
        /// Which of so many pictures shows this level, counted from 1. There is one for each age up to the last, however many levels an age brings.
        /// Some things have one for each level, and so has what is not in ages. The highest one stays for what is beyond.
        /// </summary>
        public int Picture(string role, int level, int count)
        {
            int nation = role.IndexOf('@');
            if (ages.TryGetValue(nation < 0 ? role : role.Substring(0, nation), out int[] of) && of.Length != count) level = of[Math.Clamp(level, 1, of.Length) - 1] - Ages + count;
            return Math.Clamp(level, 1, count);
        }

        private const int Ages = 18;

        /// <summary>The look for a level; null if the role is not painted.</summary>
        public Look Of(string role, int level) =>
            looks.TryGetValue(role, out List<Look> all) ? all[Picture(role, level, all.Count) - 1] : null;

        /// <summary>What flies from somebody of this level to whom they hit.</summary>
        public Look Shot(Weapon arm, string role, int level) => Of(arm.shot, looks.TryGetValue(role, out List<Look> all) ? Picture(role, level, all.Count) : level);

        private static readonly Weapon bare = new() { strike = "sword" };

        /// <summary>What somebody fights with. Whoever is newer than the app uses their hands.</summary>
        public Weapon Arm(string role, int level) => weapons.TryGetValue(At(role, level, f => f.arms), out Weapon w) ? w : bare;

        /// <summary>The sound of what is tapped: building/library or thing/tree.</summary>
        public string Tap(string role) => taps.TryGetValue(role, out string sound) ? sound : "tap";

        /// <summary>The end of the name of a sound: comes-archer.</summary>
        public string Comes(string role, int level) => At(role, level, f => f.comes);

        /// <summary>man, mail, rider, beast, wood, machine, plane, general, decoy, or a commander's own name.</summary>
        public string Made(string role, int level) => At(role, level, f => f.makes);

        private string At(string role, int level, Func<Fighter, string[]> of) =>
            fighters.TryGetValue(role, out Fighter f) && of(f) is { Length: > 0 } all ? all[Picture(role, level, all.Length) - 1] : "";

        /// <summary>The ages that bring the workers of a town new clothes: Iron, Gunpowder and Industrial. What is worn from the last one on stays.</summary>
        private static readonly int[] newClothes = { 4, 7, 9 };

        /// <summary>Which of the four sets of clothes is worn in this age, from 0 on. Who wears one of the last two hunts with a gun instead of a spear.</summary>
        public static int Clothes(int age)
        {
            int set = 0;
            foreach (int from in newClothes) set += age >= from ? 1 : 0;
            return set;
        }

        /// <summary>Workers have no level of their own, the age stands for it: unit/folk holds a man and a woman for every set of clothes.</summary>
        public static int Worker(int age, bool woman) => 2 * Clothes(age) + (woman ? 2 : 1);

        /// <summary>
        /// The world is seen from the south-west, half way between its axes. Turns are in degrees like Unity's:
        /// 0 looks along z, 90 along x. Pictures exist for one side only; the other side is their mirror image.
        /// </summary>
        public static string Side(float turn, out bool mirrored)
        {
            float seen = Seen(turn);
            mirrored = seen < 0;
            seen = Math.Abs(seen);
            return seen < 67.5f ? "_ne" : seen <= 112.5f ? "_e" : "_se";
        }

        /// <summary>Neighbours of a tile, as they are seen on the screen: to the right above it is one step along x, to the left above it one step along z.</summary>
        public const int RightAbove = 1, LeftAbove = 2, RightBelow = 4, LeftBelow = 8;
        /// <summary>A place in Look.road for every sum of neighbours. Below zero: its mirror image, counted from -1.</summary>
        private static readonly int[] pieces = { 0, -3, 2, 4, -2, 5, -7, -8, 1, 6, -6, 7, 3, -9, 8, 9 };

        /// <summary>The number of the picture in Look.road: single, two caps, three bends, straight on, two forks, crossing.</summary>
        public static int Road(int joins, out bool mirrored)
        {
            mirrored = pieces[joins] < 0;
            return mirrored ? -1 - pieces[joins] : pieces[joins];
        }

        /// <summary>The number of the picture in Look.top. Those are painted for the left side.</summary>
        public static int Aim(float turn, out bool mirrored)
        {
            float seen = Seen(turn);
            int i = (int)Math.Round(Math.Abs(seen) / 22.5f);
            mirrored = seen > 0 && i > 0 && i < 8;
            return i;
        }

        /// <summary>-180 to 180: 0 away from the viewer, 90 to the right of the screen.</summary>
        private static float Seen(float turn)
        {
            float a = (turn - 45) % 360;
            return a > 180 ? a - 360 : a <= -180 ? a + 360 : a;
        }
    }
}
