using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Xml.Linq;
using Astra.Art;
using Astra.Game;
using Newtonsoft.Json;
using UnityEditor;
using UnityEditor.Build;
using UnityEditor.Build.Reporting;
using UnityEngine;

namespace Astra.EditorTools
{
    /// <summary>Builds from the menu or from the command line: Unity -batchmode -quit -executeMethod Astra.EditorTools.AstraBuild.Linux</summary>
    public static class AstraBuild
    {
        private const string TrialBattles = "Assets/Astra/Resources/trial-battles.json", Server = "Assets/Astra/Resources/astra-server.txt", Mark = "Assets/Astra/Resources/astra-build.txt",
            Bundled = "Assets/Astra/Resources/" + Store.List + ".json";

        [MenuItem("Astra/Build/Android (development)")]
        public static void Android() => Phone(AndroidArchitecture.ARM64, "Android/Astra.apk");

        /// <summary>The same app in the machine language of a PC, for the emulator.</summary>
        [MenuItem("Astra/Build/Android emulator (development)")]
        public static void AndroidEmulator() => Phone(AndroidArchitecture.X86_64, "AndroidEmulator/Astra.apk");

        /// <summary>For testers: one app that runs on phones and on emulators alike, with one OBB file.</summary>
        [MenuItem("Astra/Build/Android for testers, phones and emulators (development)")]
        public static void AndroidTest() => Phone(AndroidArchitecture.ARM64 | AndroidArchitecture.X86_64, "AndroidTest/Astra.apk");

        /// <summary>
        /// What goes to players: the app and its OBB file. The key comes from outside, never from the project: ASTRA_KEYSTORE is its file, ASTRA_KEY its name in there,
        /// ASTRA_KEYSTORE_PASSWORD and ASTRA_KEY_PASSWORD open them. Whoever loses this key cannot update the app any more.
        /// </summary>
        [MenuItem("Astra/Build/Android (release)")]
        public static void AndroidRelease() => Release("AndroidRelease/Astra.apk");

        /// <summary>The same for Google Play, which takes no OBB files from new apps: one bundle, and the store installs the pictures from it together with the app.</summary>
        [MenuItem("Astra/Build/Android (release for Google Play)")]
        public static void AndroidBundle() => Release("AndroidRelease/Astra.aab");

        private static void Release(string app)
        {
            string server = File.ReadAllText(Server).Trim();
            if (!server.StartsWith("https://")) throw new Exception($"Astra: a release needs the https address of its server in {Server}, there is {server}");
            string file = Given("ASTRA_KEYSTORE"), open = Given("ASTRA_KEYSTORE_PASSWORD"), key = Given("ASTRA_KEY"), use = Given("ASTRA_KEY_PASSWORD");
            if (!File.Exists(file)) throw new Exception("Astra: there is no key file " + file);
            file = Path.GetRelativePath(Directory.GetCurrentDirectory(), file); // seen from the project: Unity cuts the start off some full paths and then finds nothing
            try
            {
                PlayerSettings.Android.useCustomKeystore = true;
                (PlayerSettings.Android.keystoreName, PlayerSettings.Android.keystorePass) = (file, open);
                (PlayerSettings.Android.keyaliasName, PlayerSettings.Android.keyaliasPass) = (key, use);
                EditorUserBuildSettings.buildAppBundle = app.EndsWith(".aab");
                Phone(AndroidArchitecture.ARM64, app, false);
            }
            finally
            {
                PlayerSettings.Android.useCustomKeystore = false;
                PlayerSettings.Android.keystoreName = PlayerSettings.Android.keystorePass = PlayerSettings.Android.keyaliasName = PlayerSettings.Android.keyaliasPass = "";
                EditorUserBuildSettings.buildAppBundle = false;
                AssetDatabase.SaveAssets();
            }
        }

        private static string Given(string name) => Environment.GetEnvironmentVariable(name) is { Length: > 0 } value ? value
            : throw new Exception($"Astra: a release needs the environment variable {name}, see README");

        private static void Phone(AndroidArchitecture machine, string file, bool development = true)
        {
            PlayerSettings.SetScriptingBackend(NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.targetArchitectures = machine;
            try
            {
                Build(BuildTarget.Android, file, development);
                if (file.EndsWith(".apk")) NameObb(Path.Combine("Builds", file));
            }
            finally { PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64; }
        }

        /// <summary>Unity puts the pictures and sounds beside the app as "Astra.main.obb". A phone finds them only under the name that belongs to the app and its version.</summary>
        private static void NameObb(string app)
        {
            string id = PlayerSettings.GetApplicationIdentifier(NamedBuildTarget.Android), folder = Path.GetDirectoryName(app);
            foreach (string old in Directory.GetFiles(folder, "main.*." + id + ".obb")) File.Delete(old);
            string name = Path.Combine(folder, $"main.{PlayerSettings.Android.bundleVersionCode}.{id}.obb");
            File.Move(Path.ChangeExtension(app, ".main.obb"), name);
            Debug.Log($"Astra: {new FileInfo(app).Length / 1_000_000} MB in {app}, {new FileInfo(name).Length / 1_000_000} MB in {name}");
        }

        [MenuItem("Astra/Build/Linux (development)")]
        public static void Linux() => Build(BuildTarget.StandaloneLinux64, "StandaloneLinux64/Astra.x86_64");

        [MenuItem("Astra/Build/Windows (development)")]
        public static void Windows() => Build(BuildTarget.StandaloneWindows64, "StandaloneWindows64/Astra.exe");

        private static void Build(BuildTarget target, string file, bool development = true)
        {
            AstraSetup.Run();
            Pack(target);
            string path = Path.Combine("Builds", file);
            Directory.CreateDirectory(Path.GetDirectoryName(path));
            BuildReport report;
            try
            {
                File.WriteAllText(Mark, "build-" + Guid.NewGuid().ToString("N")); // see Obb
                AssetDatabase.ImportAsset(Mark);
                if (development)
                {
                    // the recorded battles travel along, so that a phone can prove it computes them like the server (PhoneTrial)
                    File.Copy("../golden/battles.json", TrialBattles, true);
                    AssetDatabase.ImportAsset(TrialBattles);
                }
                report = BuildPipeline.BuildPlayer(new BuildPlayerOptions
                {
                    scenes = new[] { AstraSetup.ScenePath }, target = target, locationPathName = path,
                    options = development ? BuildOptions.Development : BuildOptions.CleanBuildCache, // else gaps of older builds stay in the file
                });
            }
            finally
            {
                AssetDatabase.DeleteAsset(TrialBattles);
                AssetDatabase.DeleteAsset(Mark);
                AssetDatabase.DeleteAsset(Bundled);
                ready.Clear();
            }
            if (report.summary.result != BuildResult.Succeeded) throw new Exception("Astra: build failed with " + report.summary.totalErrors + " errors");
            Debug.Log("Astra: built " + path);
        }

        // ---------------------------------------------------------------- the bundles

        /// <summary>The finished bundles that travel with the next app, by name.</summary>
        private static readonly Dictionary<string, string> ready = new();

        /// <summary>
        /// Puts pictures and sounds into bundles, as the ArtBook tells, and notes down what is in each, how large it is and its checksum: see Store.
        /// Library keeps them, so the next build only makes those anew of which something has changed.
        /// </summary>
        private static void Pack(BuildTarget target)
        {
            ArtBook book = ArtBook.Parse(File.ReadAllText("Assets/Astra/Resources/art.json"));
            List<(string bundle, string path)> all = book.sheets.Select((_, i) => (book.bundles[i], book.File(i))).Append(("windows", "Art/Screen/windows.png")).Append(("ground", "Art/World/ground.png"))
                .Concat(book.backs.Select(b => ("back-" + b, "Art/Screen/back-" + b + ".png")))
                .Concat(Directory.GetFiles(Store.Source + "Sound", "*.ogg").Select(f => Path.GetFileName(f)).OrderBy(f => f, StringComparer.Ordinal).Select(f => (f.StartsWith("music-") ? "music" : "sounds", "Sound/" + f))).ToList();
            string lost = string.Join(", ", all.Where(a => !File.Exists(Store.Source + a.path)).Select(a => a.path));
            if (lost.Length > 0) throw new Exception("Astra: the list of pictures names what is not there: " + lost);
            string folder = "Library/AstraBundles/" + target;
            Directory.CreateDirectory(folder);
            AssetBundleBuild[] wanted = all.GroupBy(a => a.bundle).Select(g => new AssetBundleBuild { assetBundleName = g.Key, assetNames = g.Select(a => Store.Source + a.path).ToArray() }).ToArray();
            // packed in small pieces, so that one picture can be read without unpacking all; and without a description of Unity's own types, for app and bundles come from the same build
            if (BuildPipeline.BuildAssetBundles(folder, wanted, BuildAssetBundleOptions.ChunkBasedCompression | BuildAssetBundleOptions.DisableWriteTypeTree | BuildAssetBundleOptions.StrictMode, target) == null)
                throw new Exception("Astra: the bundles could not be made");
            Dictionary<string, Store.Entry> list = new();
            ready.Clear();
            foreach (AssetBundleBuild b in wanted)
            {
                string file = folder + "/" + b.assetBundleName;
                if (!BuildPipeline.GetCRCForAssetBundle(file, out uint sum)) throw new Exception("Astra: no checksum for " + file);
                ready[b.assetBundleName] = file;
                list[b.assetBundleName] = new Store.Entry { size = new FileInfo(file).Length, sum = sum, holds = b.assetNames.Select(n => n.Substring(Store.Source.Length)).ToArray() };
            }
            File.WriteAllText(Bundled, JsonConvert.SerializeObject(list));
            AssetDatabase.ImportAsset(Bundled);
            Debug.Log($"Astra: {list.Count} bundles, {list.Values.Sum(e => e.size) / 1_000_000} MB, the largest has {list.Values.Max(e => e.size) / 1_000_000f:0.0} MB");
        }

        /// <summary>Lays them beside the game, on Android into the OBB file, without a detour through the project.</summary>
        private sealed class WithBundles : BuildPlayerProcessor
        {
            public override void PrepareForBuild(BuildPlayerContext context)
            {
                if (ready.Count == 0) throw new Exception("Astra: please build from the menu Astra/Build, it makes the bundles of pictures and sounds first");
                foreach ((string name, string file) in ready) context.AddAdditionalPathToStreamingAssets(file, Store.Folder + "/" + name);
            }
        }

#if UNITY_ANDROID
        /// <summary>
        /// Two things stand in the app itself, which is signed, and not only in the OBB file beside it, which is not: before Android 11 other apps may be able
        /// to change that file. With another server's address the game would hand over the player's secret.
        /// </summary>
        private sealed class InTheApp : UnityEditor.Android.IPostGenerateGradleAndroidProject
        {
            public int callbackOrder => 0;

            public void OnPostGenerateGradleAndroidProject(string path)
            {
                string file = Path.Combine(path, "src/main/AndroidManifest.xml");
                XDocument manifest = XDocument.Load(file);
                XNamespace android = "http://schemas.android.com/apk/res/android";
                XElement app = manifest.Root.Element("application");
                foreach ((string name, string from) in new[] { ("com.astra.server", Server), ("com.astra.build", Mark) })
                {
                    app.Elements("meta-data").Where(e => (string)e.Attribute(android + "name") == name).Remove();
                    app.Add(new XElement("meta-data", new XAttribute(android + "name", name), new XAttribute(android + "value", File.ReadAllText(from).Trim())));
                }
                manifest.Save(file);
            }
        }
#endif
    }
}
