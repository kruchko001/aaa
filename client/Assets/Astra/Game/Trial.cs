#if UNITY_EDITOR || DEVELOPMENT_BUILD
using System;
using System.Collections;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using Astra.Trial;
using Newtonsoft.Json;
using Unity.Profiling;
using UnityEngine;
using UnityEngine.UI;
using Debug = UnityEngine.Debug;

namespace Astra.Game
{
    /// <summary>
    /// The trial on real phones which the research asks for (chapter C12): speed, crowds, memory, loading, heat, and whether battles
    /// end as they do on the server. Development builds only. It needs no server and does not touch the player's town: it plays
    /// in a full town of its own. Start it in the settings or on the first screen, or with -astra-trial quick|full.
    /// </summary>
    internal sealed class PhoneTrial : MonoBehaviour
    {
        private const string Asked = "astra.trial";
        private readonly StringBuilder report = new();
        private readonly List<float> frames = new(100_000), work = new(100_000), graphics = new(100_000);
        /// <summary>What the main thread does in a battle: showing is a part of computing.</summary>
        private readonly List<float>[] parts = { new(100_000), new(100_000), new(100_000) };
        private ProfilerRecorder[] costs;
        private readonly FrameTiming[] timing = new FrameTiming[1];
        private App app;
        private Text sign;
        private GoldenBattle model;
        private ProfilerRecorder draws, litter;
        private float scale = 1;
        private bool full, recording;
        private long drawSum, litterSum;
        private int failed;

        /// <summary>quick, full, or null for the normal game. Asked for once: the start after that is a normal one.</summary>
        public static string Mode { get; private set; }

        public static void Look()
        {
            Asking = false;
            Mode = Argument("-astra-trial") ?? PlayerPrefs.GetString(Asked, "");
            PlayerPrefs.DeleteKey(Asked);
            PlayerPrefs.Save();
            if (Mode != "quick" && Mode != "full") Mode = null;
        }

        private static string Argument(string name)
        {
            string[] args = Environment.GetCommandLineArgs();
            int i = Array.IndexOf(args, name);
            return i >= 0 && i + 1 < args.Length ? args[i + 1] : null;
        }

        /// <summary>The trial begins with a cold start, so the app closes and the player opens it again.</summary>
        public static void Ask(App app)
        {
            Asking = true;
            app.Windows.Open(Texts.Get("trial"), Choices, () => Asking = false);
        }

        /// <summary>The question is on the screen.</summary>
        public static bool Asking { get; private set; }

        private static void Choices(RectTransform column)
        {
            Kit.Size(Kit.Label(column, Texts.Get("trial.how"), 20, TextAnchor.UpperLeft), -1, 250);
            RectTransform row = Kit.Size(Kit.Row(column, 24, TextAnchor.MiddleCenter), -1, 72);
            foreach (string mode in new[] { "quick", "full" })
                Kit.Size(Kit.Button(row, Texts.Get("trial." + mode), () =>
                {
                    PlayerPrefs.SetString(Asked, mode);
                    PlayerPrefs.Save();
                    Application.Quit();
                }, Kit.Go), 300, 60);
        }

        public static void Begin(App app)
        {
            if (Mode == null) return;
            PhoneTrial t = new GameObject("Trial").AddComponent<PhoneTrial>();
            t.app = app;
            t.full = Mode == "full";
            if (float.TryParse(Argument("-astra-trial-scale"), NumberStyles.Float, CultureInfo.InvariantCulture, out float s)) t.scale = s;
            Image panel = Kit.Pin(Kit.Panel(Kit.SafeArea(Kit.Canvas("Trial", 90, false)), Kit.Night, false), 0.5f, 0, 0, 122, 640, 40);
            t.sign = Kit.Label(panel.transform, Texts.Get("trial"), 18, TextAnchor.MiddleCenter);
        }

        // ---------------------------------------------------------------- the course

        private IEnumerator Start()
        {
            Application.runInBackground = true; // on a desktop; a phone must stay on the trial anyway
            rate = AudioSettings.outputSampleRate;
            soundStart = AudioSettings.dspTime;
            draws = ProfilerRecorder.StartNew(ProfilerCategory.Render, "Draw Calls Count");
            litter = ProfilerRecorder.StartNew(ProfilerCategory.Memory, "GC Allocated In Frame");
            costs = new[] { ProfilerRecorder.StartNew(BattleView.Computing), ProfilerRecorder.StartNew(BattleView.Showing), ProfilerRecorder.StartNew(BattleView.Moves) };
            while (app.Town == null || app.Client.Shown == null) yield return null;
            yield return new WaitForEndOfFrame();
            float cold = SinceProcessStart();
            Say("Astra trial (" + Mode + (scale == 1 ? "" : ", times x " + scale.ToString(CultureInfo.InvariantCulture) + ": not a valid trial") + "), " +
                DateTime.UtcNow.ToString("yyyy-MM-dd HH:mm", CultureInfo.InvariantCulture) + " UTC");
            Say(SystemInfo.deviceModel + ", " + SystemInfo.operatingSystem);
            Say(SystemInfo.processorType + ", " + SystemInfo.processorCount + " cores, " + SystemInfo.systemMemorySize + " MB, " + SystemInfo.graphicsDeviceName +
                ", " + Screen.width + " x " + Screen.height);
            Say("class: " + (Device.Weak ? "weak" : "normal") + ", target " + Device.PicturesPerSecond + " pictures a second");
            model = LoadBattles(out List<GoldenBattle> battles);

            yield return SameResult(battles);
            Judge("T5 cold start", cold <= Measures.ColdStart, Seconds(cold) + " s, limit " + Measures.ColdStart + " s");
            yield return Loading();

            app.GoHome();
            app.Rig.LookAt(Game.Stage.Middle, 99);
            yield return Watch("S1 town, widest view", 20);
            app.Rig.LookAt(Game.Stage.Middle, 11);
            yield return Watch("S2 town, normal view", 20);
            Fight(10, 60);
            yield return Watch("S3 battle, 10 people", 20);
            int knee = 0, largest = Crowd.Largest(app.Client.Content);
            bool unbroken = true;
            foreach (int people in Crowd.Steps(largest))
            {
                Fight(people, 60);
                yield return Watch("S4 battle, " + people + " people", 15, 4 + people / 50f);
                unbroken &= smooth;
                if (unbroken) knee = people;
            }
            Judge("T3 crowd", knee >= largest, "smooth up to " + knee + " people, largest army " + largest);
            Judge("T6 sound", AudioSettings.outputSampleRate == rate && AudioSettings.dspTime > soundStart, "sample rate " + AudioSettings.outputSampleRate +
                ", still running. Gaps and delay must be judged by ear");

            if (full)
            {
                yield return Rounds(30);
                yield return Heat();
            }
            app.GoHome();
            Say(failed == 0 ? "ALL PASSED" : failed + " FAILED");
            Finish();
        }

        private int rate;
        private double soundStart;
        private bool smooth;

        /// <summary>T7: every step of every recorded battle, against what the Java server computed.</summary>
        private IEnumerator SameResult(List<GoldenBattle> battles)
        {
            int steps = 0;
            string wrong = "";
            foreach (GoldenBattle g in battles)
            {
                sign.text = "T7 " + g.name;
                yield return null;
                int at = g.FirstDifference();
                steps += g.hashes.Count - 1;
                if (at >= 0) wrong += " " + g.name + " differs first at step " + at + ";";
            }
            Judge("T7 same result as the server", wrong == "", battles.Count + " battles, " + steps + " steps." + wrong);
        }

        private IEnumerator Loading()
        {
            app.GoHome();
            yield return new WaitForSecondsRealtime(1);
            Stopwatch watch = Stopwatch.StartNew();
            Fight(50, 60);
            do yield return null;
            while (app.Changing);
            yield return new WaitForEndOfFrame();
            float there = watch.ElapsedMilliseconds / 1000f;
            yield return new WaitForSecondsRealtime(3);
            watch.Restart();
            app.GoHome();
            do yield return null;
            while (app.Changing);
            yield return null; // now the town is there again
            yield return new WaitForEndOfFrame();
            float back = watch.ElapsedMilliseconds / 1000f;
            Judge("T5 town to battle", there <= Measures.ChangeOfScene, Seconds(there) + " s without the network, limit " + Measures.ChangeOfScene + " s");
            Judge("T5 battle to town", back <= Measures.ChangeOfScene, Seconds(back) + " s, limit " + Measures.ChangeOfScene + " s");
        }

        /// <summary>S5 and T4: an hour of town, battle, town, battle.</summary>
        private IEnumerator Rounds(int count)
        {
            List<float> memory = new();
            float peak = 0;
            for (int i = 1; i <= count; i++)
            {
                sign.text = "S5 round " + i + " / " + count;
                app.GoHome();
                yield return new WaitForSecondsRealtime(40 * scale);
                memory.Add(MemoryMb());
                Fight(100, 120);
                yield return new WaitForSecondsRealtime(80 * scale);
                peak = Mathf.Max(peak, MemoryMb());
            }
            app.GoHome();
            yield return new WaitForSecondsRealtime(40 * scale);
            memory.Add(MemoryMb());
            (float slope, float upper) = Measures.Growth(memory.Skip(11).ToList());
            Judge("T4 memory growth", upper <= Measures.MemoryGrowth, Seconds(slope) + " MB a round, at most " + Seconds(upper) + ", limit " + Seconds(Measures.MemoryGrowth));
            float worst = memory.Skip(1).Max() / memory[0];
            Judge("T4 memory given back", worst <= Measures.MemoryBack, "round 1: " + memory[0].ToString("0") + " MB, worst later " + Seconds(worst * 100) + " %, limit 105 %");
            Say("     peak " + peak.ToString("0") + " MB. Compare it with what this phone lets an app keep (C12, T4)");
        }

        /// <summary>T8: twenty minutes of battle, the first minute against the last.</summary>
        private IEnumerator Heat()
        {
            Fight(50, 1300);
            yield return Watch("T8 first minute", 60, 5, false);
            float first = frames.Count / (frames.Sum() / 1000);
            sign.text = "T8 heat, 20 minutes";
            yield return new WaitForSecondsRealtime(18 * 60 * scale);
            yield return Watch("T8 last minute", 60, 0, false);
            float last = frames.Count / (frames.Sum() / 1000);
            int thermal = ThermalStatus();
            Judge("T8 heat", last >= first * (1 - Measures.HeatLoss) && thermal <= 0, Measures.Ms(first) + " pictures a second, then " + Measures.Ms(last) +
                (thermal < 0 ? ", heat state unknown" : ", heat state " + thermal + " (0 is none)"));
        }

        private void Fight(int people, int seconds)
        {
            (BattleRecord record, List<Order> orders) = Crowd.Make(model, people, seconds);
            app.ShowReplay(new Replay { opponent = "Trial", record = record, orders = orders, ours = true });
        }

        // ---------------------------------------------------------------- measuring

        private IEnumerator Watch(string scene, float seconds, float settle = 2, bool judged = true)
        {
            sign.text = scene;
            yield return new WaitForSecondsRealtime(Mathf.Max(1, settle * Mathf.Max(scale, 0.5f)));
            frames.Clear();
            work.Clear();
            graphics.Clear();
            foreach (List<float> part in parts) part.Clear();
            drawSum = litterSum = 0;
            recording = true;
            yield return new WaitForSecondsRealtime(seconds * scale);
            recording = false;
            smooth = Measures.Smooth(frames, Device.PicturesPerSecond);
            string P(List<float> v) => Measures.Ms(Measures.Percentile(v, 0.5f)) + " / " + Measures.Ms(Measures.Percentile(v, 0.95f)) + " / " + Measures.Ms(Measures.Percentile(v, 0.99f));
            string facts = "frame ms p50 / p95 / p99 " + P(frames) + ", over 100 ms: " + frames.Count(f => f > 100);
            if (!judged)
            {
                Say("     " + scene + ": " + facts);
                yield break;
            }
            Judge("T1 " + scene, smooth, facts);
            float budget = 1000f / Device.PicturesPerSecond, busy = Measures.Percentile(work, 0.95f);
            string cost = "main thread p95 " + Measures.Ms(busy) + " of " + Measures.Ms(budget) + " ms" +
                (parts[0].Count == 0 ? "" : " (steps " + Hard(parts[0]) + ", showing them " + Hard(parts[1]) + ", moving everybody " + Hard(parts[2]) + ")") + ", graphics p95 " +
                (graphics.Count == 0 ? "unknown" : Measures.Ms(Measures.Percentile(graphics, 0.95f)) + " ms") + ", " + drawSum / Math.Max(1, frames.Count) + " draw calls, " +
                Measures.Ms(litterSum / 1024f / Math.Max(1, frames.Count)) + " KB of garbage a picture";
            if (work.Count == 0) Say("     T2 " + scene + ": not measured on this device, " + cost);
            else Judge("T2 " + scene, busy <= budget * Measures.MainThreadShare, cost);
        }

        private void Update()
        {
            FrameTimingManager.CaptureFrameTimings();
            if (!recording) return;
            frames.Add(Time.unscaledDeltaTime * 1000);
            drawSum += draws.LastValue;
            litterSum += litter.LastValue;
            if (FrameTimingManager.GetLatestTimings(1, timing) == 0) return;
            if (timing[0].cpuMainThreadFrameTime > 0) work.Add((float)timing[0].cpuMainThreadFrameTime);
            if (timing[0].gpuFrameTime > 0) graphics.Add((float)timing[0].gpuFrameTime);
            for (int i = 0; i < parts.Length; i++) // the first two only for pictures in which a step was due
                if (costs[Mathf.Max(1, i)].LastValue > 0) parts[i].Add(costs[i].LastValue / 1e6f);
        }

        /// <summary>Half of the times it took this long at most, and nearly all of them no longer than that.</summary>
        private static string Hard(List<float> part) => Measures.Ms(Measures.Percentile(part, 0.5f)) + " / " + Measures.Ms(Measures.Percentile(part, 0.95f));

        private void OnDestroy()
        {
            draws.Dispose();
            litter.Dispose();
            foreach (ProfilerRecorder cost in costs) cost.Dispose();
        }

        private static float SinceProcessStart()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            using AndroidJavaClass clock = new("android.os.SystemClock"), process = new("android.os.Process");
            return (clock.CallStatic<long>("elapsedRealtime") - process.CallStatic<long>("getStartElapsedRealtime")) / 1000f;
#else
            return Time.realtimeSinceStartup;
#endif
        }

        /// <summary>What the system counts for this app (PSS), graphics included where the driver reports it.</summary>
        private static float MemoryMb()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            using AndroidJavaClass debug = new("android.os.Debug");
            return debug.CallStatic<long>("getPss") / 1024f;
#else
            return UnityEngine.Profiling.Profiler.GetTotalReservedMemoryLong() / 1048576f;
#endif
        }

        private static int ThermalStatus()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using AndroidJavaClass player = new("com.unity3d.player.UnityPlayer");
                using AndroidJavaObject activity = player.GetStatic<AndroidJavaObject>("currentActivity");
                using AndroidJavaObject power = activity.Call<AndroidJavaObject>("getSystemService", "power");
                return power.Call<int>("getCurrentThermalStatus"); // from Android 10 on
            }
            catch (AndroidJavaException)
            {
                return -1;
            }
#else
            return -1;
#endif
        }

        // ---------------------------------------------------------------- telling

        private static string Seconds(float v) => v.ToString("0.00", CultureInfo.InvariantCulture);

        private void Judge(string what, bool passed, string facts)
        {
            if (!passed) failed++;
            Say((passed ? "ok   " : "FAIL ") + what + ": " + facts);
        }

        private void Say(string line)
        {
            report.AppendLine(line);
            Debug.Log("TRIAL " + line);
        }

        private void Finish()
        {
            string file = Path.Combine(Application.persistentDataPath, "trial-" + DateTime.UtcNow.ToString("yyyyMMdd-HHmm", CultureInfo.InvariantCulture) + ".txt");
            File.WriteAllText(file, report.ToString());
            Debug.Log("TRIAL written to " + file);
            sign.transform.parent.gameObject.SetActive(false);
            string shots = Argument("-astra-shots");
            app.Windows.Open(Texts.Get("trial"), column =>
            {
                Kit.Size(Kit.Button(column, Texts.Get("trial.copy"), () => GUIUtility.systemCopyBuffer = report.ToString(), Kit.Go), 300, 52);
                foreach (string line in report.ToString().Split('\n'))
                    Kit.Size(Kit.Label(column, line, 15, TextAnchor.MiddleLeft, line.StartsWith("FAIL") ? Kit.Bad : Kit.Ink), -1, line.Length > 105 ? 42 : 22);
            });
            if (shots != null) StartCoroutine(Picture(Path.Combine(shots, "trial.png")));
        }

        private static IEnumerator Picture(string file)
        {
            yield return new WaitForSecondsRealtime(1);
            yield return new WaitForEndOfFrame();
            File.WriteAllBytes(file, ScreenCapture.CaptureScreenshotAsTexture().EncodeToPNG());
            Application.Quit();
        }

        private static GoldenBattle LoadBattles(out List<GoldenBattle> all)
        {
            TextAsset packed = Resources.Load<TextAsset>("trial-battles"); // put there by AstraBuild, development builds only
            string text = packed != null ? packed.text : File.ReadAllText(Path.Combine(Application.dataPath, "../../golden/battles.json"));
            all = JsonConvert.DeserializeObject<List<GoldenBattle>>(text);
            return GoldenBattle.Largest(all);
        }

        // ---------------------------------------------------------------- a town without a server

        /// <summary>Answers like the server, for one full town which is always the same.</summary>
        internal sealed class Stage : ITransport
        {
            private readonly Stopwatch watch = Stopwatch.StartNew();
            private readonly string text = Resources.Load<TextAsset>("astra-content").text;
            private readonly Content content;
            private readonly Village village = new();

            public Stage()
            {
                content = Content.Parse(text);
                Content.BotDef model = content.bots.OrderBy(b => b.era).ThenBy(b => b.layout.Count).Last();
                foreach (Content.PlacedDef p in model.layout)
                    village.buildings.Add(new Village.Building { id = village.nextId++, type = p.type, level = p.level, x = p.x, y = p.y, since = Now });
                int across = new VillageRules(content).PlotsAcross();
                village.land.UnionWith(Enumerable.Range(0, across * across).Except(content.rules.closedLand)); // a full town: no bushes over its houses, and none left to clear
                village.nation = content.nations[0].id; // or the game would ask for one
                foreach (Content.NamedDef r in content.resources) village.resources[r.id] = 1000;
            }

            private long Now => 1_800_000_000_000 + watch.ElapsedMilliseconds;

            private Town Town => new() { serverTime = Now, revision = 1, name = "Trial", village = village, rating = 1000 };

            public Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers) => Task.FromResult(path switch
            {
                "/v1/accounts" => Reply(new Registered { accountId = 1, secret = "trial" }),
                "/v1/sessions" => Reply(new SessionOpened { token = "trial", contentVersion = content.version, town = Town }),
                "/v1/actions" => Reply(new BatchAnswer { answers = new List<ActionAnswer>(), town = Town }),
                _ when path.StartsWith("/v1/content/") => new HttpReply(200, text),
                _ => new HttpReply(404, "{\"code\":\"NOTHING_THERE\"}"),
            });

            private static HttpReply Reply(object o) => new(200, JsonConvert.SerializeObject(o));
        }

        /// <summary>Forgets everything: the player's own files stay untouched.</summary>
        internal sealed class Slate : IStore
        {
            private readonly Dictionary<string, string> texts = new();
            public string Read(string key) => texts.TryGetValue(key, out string v) ? v : "";
            public void Write(string key, string value) => texts[key] = value;
            public void Delete(string key) => texts.Remove(key);
        }
    }
}
#endif
