using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using Newtonsoft.Json;
using UnityEngine;
using Object = UnityEngine.Object;

namespace Astra.Game
{
    /// <summary>
    /// Pictures and sounds lie in bundles, and each bundle holds what is needed at the same time: the buildings of three ages in one style, one kind of troops,
    /// one Wonder, the signs, the music. AstraBuild makes them from Assets/Astra/Bundled; on Android they are in the OBB file, and nothing of them ever comes from the
    /// server. The ArtBook tells for every picture on which sheet it is and in which bundle that sheet lies.
    /// A bundle is opened when something in it is needed for the first time, and is then held against its checksum. When the player goes from one world to
    /// another, whatever nobody shows any more is given back: see Tidy. In the editor there are no bundles, the files themselves are read.
    /// </summary>
    public static class Store
    {
        /// <summary>What AstraBuild has noted down of a bundle.</summary>
        public sealed class Entry
        {
            public long size;
            public uint sum;
            /// <summary>Path of everything in it, as it is asked for: Art/World/town3-0.png.</summary>
            public string[] holds = Array.Empty<string>();
        }

        /// <summary>The folder of the bundles beside the game, or in the OBB file.</summary>
        public const string Folder = "art", List = "astra-bundles", Source = "Assets/Astra/Bundled/";

        private static readonly Dictionary<string, AssetBundle> open = new();
        private static readonly Dictionary<string, AssetBundleCreateRequest> opening = new();
        /// <summary>What could not be opened. It is tried again in the next world, not for every single picture.</summary>
        private static readonly HashSet<string> failed = new();
        private static Dictionary<string, Entry> all;
        private static Task tidying;

        /// <summary>The first bundle that was missing or damaged. The game goes on without its pictures until the player can be told.</summary>
        internal static string Lost { get; private set; }

        private static Dictionary<string, Entry> All => all ??= Resources.Load<TextAsset>(List) is { } list ? JsonConvert.DeserializeObject<Dictionary<string, Entry>>(list.text) : new();

        /// <summary>Null if its bundle is lost.</summary>
        internal static T Load<T>(string bundle, string path) where T : Object
        {
#if UNITY_EDITOR
            return UnityEditor.AssetDatabase.LoadAssetAtPath<T>(Source + path);
#else
            AssetBundle b = Open(bundle);
            T found = b == null ? null : b.LoadAsset<T>(Source + path);
            if (found == null) Lose(bundle);
            return found;
#endif
        }

        /// <summary>It will be needed soon: it is read while the game goes on. Whoever needs it before that waits for the rest only.</summary>
        internal static async void Ahead(string bundle, string path)
        {
#if !UNITY_EDITOR
            if (!open.ContainsKey(bundle))
            {
                if (failed.Contains(bundle) || !All.TryGetValue(bundle, out Entry e)) return;
                if (!opening.TryGetValue(bundle, out AssetBundleCreateRequest r)) opening[bundle] = r = AssetBundle.LoadFromFileAsync(Place(bundle), e.sum);
                while (!r.isDone) await Awaitable.NextFrameAsync();
            }
            if (Open(bundle) is { } b && b != null) _ = b.LoadAssetAsync(Source + path);
#else
            await Task.CompletedTask;
#endif
        }

        /// <summary>The names of what lies in a bundle, without folder and ending.</summary>
        internal static IEnumerable<string> Names(string bundle, string folder)
        {
#if UNITY_EDITOR
            IEnumerable<string> paths = Directory.GetFiles(Source + folder, "*.ogg");
#else
            IEnumerable<string> paths = All.TryGetValue(bundle, out Entry e) ? e.holds : Array.Empty<string>();
#endif
            return paths.Select(Path.GetFileNameWithoutExtension);
        }

        private static string Place(string bundle) => Application.streamingAssetsPath + "/" + Folder + "/" + bundle;

        private static AssetBundle Open(string bundle)
        {
            if (open.TryGetValue(bundle, out AssetBundle b) && b != null) return b;
            if (failed.Contains(bundle)) return null;
            if (opening.TryGetValue(bundle, out AssetBundleCreateRequest r))
            {
                opening.Remove(bundle);
                b = r.assetBundle; // if it is not there yet, this waits for it
            }
            else b = null;
            if (b == null && All.TryGetValue(bundle, out Entry e)) b = AssetBundle.LoadFromFile(Place(bundle), e.sum);
            if (b != null) open[bundle] = b;
            else failed.Add(bundle);
            return b;
        }

        private static void Lose(string bundle)
        {
            if (Lost == null) Debug.LogError("Astra: the bundle " + bundle + " is missing or damaged");
            Lost ??= bundle;
        }

        /// <summary>
        /// Gives back what nobody shows any more. First the lists of pictures and sounds let go of everything; then Unity looks through all that is still there
        /// and frees the rest; and a bundle of which nothing is in use any more is closed. Whoever is still shown stays, so this can never take a picture away.
        /// </summary>
        internal static Task Tidy() => tidying is { IsCompleted: false } ? tidying : tidying = TidyUp();

        private static async Task TidyUp()
        {
            await Awaitable.NextFrameAsync(); // what was destroyed in this picture is gone in the next one
            Pictures.Forget();
            failed.Clear();
            if (App.Sound != null) App.Sound.Forget();
            GC.Collect(); // what was read ahead is held by Unity's own notes about that, until these are gone
            GC.WaitForPendingFinalizers();
            await Resources.UnloadUnusedAssets();
            HashSet<string> used = new(Resources.FindObjectsOfTypeAll<Texture2D>().Select(t => t.name).Concat(Resources.FindObjectsOfTypeAll<AudioClip>().Select(c => c.name)));
            foreach (string name in open.Keys.ToList())
            {
                if (All[name].holds.Any(p => used.Contains(Path.GetFileNameWithoutExtension(p)))) continue;
                open[name].Unload(false);
                open.Remove(name);
            }
#if DEVELOPMENT_BUILD
            Debug.Log("Astra: " + Said());
#endif
        }

        /// <summary>For the trial and the tour: what is open, and how much memory its pictures take.</summary>
        internal static string Said()
        {
            HashSet<string> sheets = new(Pictures.Book.sheets);
            long bytes = 0;
            int many = 0;
            foreach (Texture2D t in Resources.FindObjectsOfTypeAll<Texture2D>())
                if (sheets.Contains(t.name) || t.name is "windows" or "ground" || t.name.StartsWith("back-"))
                {
                    bytes += UnityEngine.Profiling.Profiler.GetRuntimeMemorySizeLong(t);
                    many++;
                }
            return $"{open.Count} of {All.Count} bundles are open, {many} sheets take {bytes / 1_000_000f:0.0} MB: {string.Join(" ", open.Keys.OrderBy(k => k))}";
        }
    }
}
