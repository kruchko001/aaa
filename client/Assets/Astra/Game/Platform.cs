using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Threading.Tasks;
using Astra.Net;
using UnityEngine;
using UnityEngine.Networking;

namespace Astra.Game
{
    /// <summary>What the engine-free core asks of the device.</summary>
    internal sealed class WebTransport : ITransport
    {
        private const int TimeoutSeconds = 10;
        private readonly string address;

        public WebTransport(string address) => this.address = address.TrimEnd('/');

        public Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers)
        {
            UnityWebRequest r = new(address + path, method) { downloadHandler = new DownloadHandlerBuffer(), timeout = TimeoutSeconds };
            if (body != null)
            {
                r.uploadHandler = new UploadHandlerRaw(Wire.Pack(body));
                r.SetRequestHeader("Content-Type", Wire.Type);
            }
            r.SetRequestHeader("User-Agent", Wire.Speaks); // Unity's own is five times as long
            foreach (KeyValuePair<string, string> h in headers) r.SetRequestHeader(h.Key, h.Value);

            TaskCompletionSource<HttpReply> done = new();
            try
            {
                r.SendWebRequest().completed += _ =>
                {
                    bool answered = r.result == UnityWebRequest.Result.Success || r.result == UnityWebRequest.Result.ProtocolError;
                    HttpReply reply = answered ? new HttpReply((int)r.responseCode, Read(r.downloadHandler.data)) : new HttpReply(0, "");
                    r.Dispose();
                    done.SetResult(reply);
                };
            }
            catch (InvalidOperationException e) // plain http in a build that forbids it, or a broken address
            {
                UnityEngine.Debug.LogError("Astra: cannot ask " + address + ": " + e.Message);
                r.Dispose();
                done.TrySetResult(new HttpReply(0, ""));
            }
            return done.Task;
        }

        /// <summary>Empty if it is damaged: then it is no answer, and the app asks again.</summary>
        private static string Read(byte[] body)
        {
            try
            {
                return Wire.Read(body);
            }
            catch (Exception e) when (e is InvalidDataException or IOException)
            {
                return "";
            }
        }
    }

    /// <summary>
    /// One small file per key. A write replaces the file in one move, so a killed app never leaves half a file. The key to the town is also there if the phone itself
    /// goes out in the next moment: nobody could give it back. For the rest that would take too long, and the server knows it anyway.
    /// </summary>
    internal sealed class FileStore : IStore
    {
        private readonly string folder = Path.Combine(Phone.Folder, "astra");

        private string At(string key) => Path.Combine(folder, key + ".json");

        public string Read(string key) => File.Exists(At(key)) ? File.ReadAllText(At(key)) : "";

        public void Write(string key, string value)
        {
            string next = At(key) + ".new";
            bool precious = key == GameClient.AccountKey;
            Directory.CreateDirectory(folder); // not before: on a phone without room the game would not even begin
            File.WriteAllText(next, value);
            if (precious) ToDisk(next);
            if (File.Exists(At(key))) File.Replace(next, At(key), null);
            else File.Move(next, At(key));
            if (precious) ToDisk(At(key)); // its new name too
        }

        private static void ToDisk(string path)
        {
            using FileStream file = new(path, FileMode.Open, FileAccess.ReadWrite);
            file.Flush(true);
        }

        public void Delete(string key)
        {
            if (File.Exists(At(key))) File.Delete(At(key));
        }
    }

    /// <summary>What the phone itself can do for the player.</summary>
    internal static class Phone
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        private const string Notifications = "android.permission.POST_NOTIFICATIONS";
        private static readonly bool Asks = new AndroidJavaClass("android.os.Build$VERSION").GetStatic<int>("SDK_INT") >= 33; // older ones allow it without a question

        private static AndroidJavaObject Activity()
        {
            using AndroidJavaClass player = new("com.unity3d.player.UnityPlayer");
            return player.GetStatic<AndroidJavaObject>("currentActivity");
        }

        /// <summary>What AstraBuild has written into the app itself under this name, or null.</summary>
        public static string Written(string name)
        {
            const int WithMetaData = 128; // PackageManager.GET_META_DATA
            using AndroidJavaObject activity = Activity(), packages = activity.Call<AndroidJavaObject>("getPackageManager"),
                info = packages.Call<AndroidJavaObject>("getApplicationInfo", Application.identifier, WithMetaData), data = info.Get<AndroidJavaObject>("metaData");
            return data?.Call<string>("getString", name);
        }

        /// <summary>The number of this version for stores and for the name of the OBB file.</summary>
        public static int VersionCode
        {
            get
            {
                using AndroidJavaObject activity = Activity(), packages = activity.Call<AndroidJavaObject>("getPackageManager"),
                    info = packages.Call<AndroidJavaObject>("getPackageInfo", Application.identifier, 0);
                return info.Get<int>("versionCode");
            }
        }
#endif

        /// <summary>
        /// Where the game keeps its files, the player's account among them. On Android Unity's persistentDataPath lies in the shared storage: before
        /// Android 11 other apps can read there, and it may be missing for a while, and with it the account. So it is the app's private folder.
        /// </summary>
        public static string Folder
        {
            get
            {
#if UNITY_ANDROID && !UNITY_EDITOR
                using AndroidJavaObject activity = Activity(), files = activity.Call<AndroidJavaObject>("getFilesDir");
                return files.Call<string>("getAbsolutePath");
#else
                return Application.persistentDataPath;
#endif
            }
        }

        /// <summary>A sentence and its time, so many milliseconds from now. If the phone is later than untilMs with it, it says the other sentence, if there is one.</summary>
        public struct Reminder
        {
            public long inMs, untilMs;
            public string text, later;
        }

        /// <summary>Whether the phone shows the game's reminders: since Android 13 it wants to be asked first, and on every phone the player can forbid it in the settings.</summary>
        public static bool MayRemind
        {
            get
            {
#if UNITY_ANDROID && !UNITY_EDITOR
                try
                {
                    using AndroidJavaClass reminders = new("com.astra.reminders.Reminders");
                    using AndroidJavaObject activity = Activity();
                    return reminders.CallStatic<bool>("allowed", activity);
                }
                catch (AndroidJavaException) { return false; }
#else
                return true;
#endif
            }
        }

        /// <summary>
        /// Asks for the permission to show reminders, and tells what became of it. A phone that was told no twice does not ask the player again,
        /// and an older one never does: there it is no until the player changes it in the phone's settings.
        /// </summary>
        public static void AskToRemind(Action<bool> answered = null)
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            if (MayRemind) return;
            if (!Asks)
            {
                answered?.Invoke(false);
                return;
            }
            System.Threading.SynchronizationContext game = System.Threading.SynchronizationContext.Current; // the answer may come on a thread of the phone's own
            UnityEngine.Android.PermissionCallbacks answer = new();
            answer.PermissionGranted += _ => game.Post(_ => answered?.Invoke(true), null);
            answer.PermissionDenied += _ => game.Post(_ => answered?.Invoke(false), null);
            UnityEngine.Android.Permission.RequestUserPermission(Notifications, answer);
#endif
        }

        /// <summary>These sentences come at their time, whether the game runs or not. What was planned before is forgotten.</summary>
        public static void Remind(IReadOnlyList<Reminder> all)
        {
            Forget();
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using AndroidJavaClass reminders = new("com.astra.reminders.Reminders");
                using AndroidJavaObject activity = Activity();
                long now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(); // it is the phone's clock that rings
                for (int i = 0; i < all.Count; i++)
                    reminders.CallStatic("plan", activity, i, now + all[i].inMs, Texts.Get("settings.reminders"), Texts.Get("title"), all[i].text, now + all[i].untilMs, all[i].later);
            }
            catch (AndroidJavaException) { } // nobody has to be reminded
#elif DEVELOPMENT_BUILD || UNITY_EDITOR
            foreach (Reminder r in all) UnityEngine.Debug.Log("Astra reminds in " + Texts.Time(r.inMs) + ": " + r.text);
#endif
        }

        /// <summary>Takes back every reminder, planned or shown.</summary>
        public static void Forget()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using AndroidJavaClass reminders = new("com.astra.reminders.Reminders");
                using AndroidJavaObject activity = Activity();
                reminders.CallStatic("clear", activity);
            }
            catch (AndroidJavaException) { }
#endif
        }

        /// <summary>Lets the player send a text with whatever app they like. False if there is no such thing here: then the text can be pasted anywhere.</summary>
        public static bool Share(string title, string text)
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using AndroidJavaClass intents = new("android.content.Intent");
                using AndroidJavaObject send = new("android.content.Intent", "android.intent.action.SEND");
                send.Call<AndroidJavaObject>("setType", "text/plain")?.Dispose();
                send.Call<AndroidJavaObject>("putExtra", "android.intent.extra.TEXT", text)?.Dispose();
                using AndroidJavaObject chooser = intents.CallStatic<AndroidJavaObject>("createChooser", send, title);
                using AndroidJavaObject activity = Activity();
                activity.Call("startActivity", chooser);
                return true;
            }
            catch (AndroidJavaException) { }
#endif
            GUIUtility.systemCopyBuffer = text;
            return false;
        }
    }

    /// <summary>May stand still while the device sleeps; the app asks the server for the time when it comes back.</summary>
    internal sealed class SteadyClock : ISteadyClock
    {
        private readonly Stopwatch watch = Stopwatch.StartNew();
        public long Milliseconds => watch.ElapsedMilliseconds;
    }
}
