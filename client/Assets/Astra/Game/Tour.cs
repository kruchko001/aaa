#if UNITY_EDITOR || DEVELOPMENT_BUILD
using System;
using System.Collections;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// Plays a script of touches and takes pictures: a test of the whole game on a real screen.
    /// Astra.x86_64 -astra-tour steps.txt -astra-shots folder. Steps, one per line:
    /// wait 2 | shot name | pace 0.1 | film name 12 | click Text | until Text 30 | tile 8 8 | tile 8 8 2 | hold 5 5 2 | drag 8 8 12 8 | zoom 8 | look 27 27 16 | at barracks 5 | back | meet talk 4 | scroll 0 | write words | store | goals | guide 300 | crawl 100 7 | wild 100 7 | fight name | break | quit
    /// "break" makes a real error, to see the game stop and reload; the script goes on after that.
    /// Buttons are pressed through the event system, so a covered button is an error, as it is for a player.
    /// Every picture also tells which texts do not fit ("FITS" in the log): most languages need more room than English.
    /// </summary>
    internal sealed partial class Tour : MonoBehaviour
    {
        private App app;
        private Pointer pointer;
        private string[] steps;
        private string shots;
        /// <summary>The next step. It outlives the app when that begins anew.</summary>
        private static int next;

        /// <summary>An error nobody has thought of, as Unity finds it in a part of the game.</summary>
        private sealed class Mistake : MonoBehaviour
        {
            private void Update()
            {
                Destroy(this);
                throw new InvalidOperationException("a mistake the tour has asked for");
            }
        }

        public static void Begin(App app, Pointer pointer)
        {
            // a computer without a graphics card shows about one picture a second, and time shall go on at its own pace all the same
            Time.maximumDeltaTime = 2f;
            string[] args = Environment.GetCommandLineArgs();
            string After(string name) => Array.IndexOf(args, name) is int i && i >= 0 && i + 1 < args.Length ? args[i + 1] : null;
            string script = After("-astra-tour");
            if (script == null) return;
            Tour t = app.gameObject.AddComponent<Tour>();
            t.app = app;
            t.pointer = pointer;
            t.steps = File.ReadAllLines(script).Select(s => s.Trim()).Where(s => s.Length > 0 && s[0] != '#').ToArray();
            t.shots = After("-astra-shots") ?? ".";
            Application.runInBackground = true;
        }

        private IEnumerator Start()
        {
            while (next < steps.Length)
            {
                string line = steps[next++];
                string[] w = line.Split(' ');
                string rest = line.Substring(w[0].Length).Trim();
                float N(int i) => float.Parse(w[i], CultureInfo.InvariantCulture);
                Vector2 Tile(int i) => app.Rig.ToScreen(new Vector3(N(i), 0, N(i + 1)));
                Debug.Log("TOUR " + line + "   [picture " + Time.frameCount + " at " + Time.realtimeSinceStartup.ToString("0.0", CultureInfo.InvariantCulture) + " s]");
                switch (w[0])
                {
                    case "wait": yield return new WaitForSecondsRealtime(N(1)); break;
                    case "shot":
                        yield return new WaitForEndOfFrame();
                        Texture2D t = ScreenCapture.CaptureScreenshotAsTexture();
                        File.WriteAllBytes(Path.Combine(shots, w[1] + ".png"), t.EncodeToPNG());
                        Destroy(t);
                        Fits(w[1]);
                        break;
                    case "pace": // from now on so many seconds pass from one picture to the next, however slow this computer draws; 0 is the real time again
                        Time.captureDeltaTime = N(1);
                        yield return null;
                        break;
                    case "film": // name, pictures
                        for (int i = 0; i < N(2); i++)
                        {
                            yield return new WaitForEndOfFrame();
                            Texture2D p = ScreenCapture.CaptureScreenshotAsTexture();
                            File.WriteAllBytes(Path.Combine(shots, w[1] + "-" + i.ToString("00") + ".png"), p.EncodeToPNG());
                            Destroy(p);
                            yield return null;
                        }
                        break;
                    case "meet": // talk or wave, size: waits until somebody does it and looks at them
                        for (float gone = 0; gone < 120 && app.Town.People.Showing(w[1]) == null; gone += Time.deltaTime) yield return null;
                        if (app.Town.People.Showing(w[1]) is Vector3 spot) app.Rig.LookAt(spot, N(2));
                        else Debug.LogError("TOUR nobody wants to " + w[1]);
                        break;
                    case "burn": StartCoroutine(Burn(new Vector3(N(1), 0, N(2)), N(3), N(4))); break; // x z size height: a fire for a while, wherever we are
                    case "click": Click(rest); break;
                    case "until":
                        string name = string.Join(" ", w.Skip(1).Take(w.Length - 2));
                        float end = Time.realtimeSinceStartup + N(w.Length - 1);
                        while (Find(name) == null && Time.realtimeSinceStartup < end) yield return null;
                        if (Find(name) == null) Debug.LogError("TOUR never saw " + name);
                        break;
                    case "tile": // x z, and how many taps one right after the other
                        Vector2 at = Tile(1);
                        for (float taps = w.Length > 3 ? N(3) : 1; taps > 0; taps--)
                            if (!pointer.User.Press(at)) pointer.User.Tap(at);
                            else pointer.User.Drop();
                        break;
                    case "hold":
                        pointer.User.Press(Tile(1));
                        for (float left = N(3); left > 0; left -= Time.deltaTime)
                        {
                            pointer.User.Hold(Tile(1), Time.deltaTime);
                            yield return null;
                        }
                        pointer.User.Tap(Tile(1));
                        break;
                    case "drag":
                        if (!pointer.User.Press(Tile(1))) Debug.LogError("TOUR nothing to drag at " + rest);
                        else
                        {
                            for (float f = 0; f <= 1; f += 0.1f)
                            {
                                pointer.User.Drag(Vector2.Lerp(Tile(1), Tile(3), f));
                                yield return null;
                            }
                            pointer.User.Drag(Tile(3));
                            pointer.User.Drop();
                        }
                        break;
                    case "scroll": // 1 is the top of the open window, 0 its end
                        foreach (ScrollRect s in FindObjectsByType<ScrollRect>(FindObjectsSortMode.None)) s.verticalNormalizedPosition = N(1);
                        break;
                    case "show": Show(rest); break;
                    case "write": // into the first place where one can type
                        InputField place = FindFirstObjectByType<InputField>();
                        if (place != null) place.text = rest;
                        else Debug.LogError("TOUR nowhere to write");
                        break;
                    case "store": Debug.Log("TOUR " + Store.Said()); break; // which bundles are open, and what their pictures take
                    case "zoom": app.Rig.LookAt(app.Rig.Focus, N(1)); break;
                    case "look": app.Rig.LookAt(new Vector3(N(1), 0, N(2)), N(3)); break;
                    case "at": // building, size: the first of its kind is chosen and stands in the middle
                        if (app.Client.Shown.buildings.Find(b => b.type == w[1]) is { } there)
                        {
                            app.Town.GoTo(there);
                            app.Rig.LookAt(app.Rig.Focus, N(2));
                        }
                        else Debug.LogError("TOUR nowhere a " + w[1]);
                        break;
                    case "back": app.Back(); break; // the key of a phone
                    case "goals": yield return Goals(); break;
                    case "guide": yield return Guide(N(1)); break; // so many seconds at the most
                    case "crawl": yield return Crawl(N(1), (int)N(2)); break; // seconds, where chance begins
                    case "wild": yield return Wild(N(1), (int)N(2), rest.EndsWith("rooms")); break; // seconds, where chance begins: whatever nobody should do
                    case "fight": yield return Fight(rest); break;
                    case "nation": yield return As(rest); break;
                    case "photo": yield return Photo(rest); break;
                    case "troop": app.Troops.Open(app.Client.Content.Nation(app.Client.Shown.nation)?.special.replaces ?? "soldier"); break;
                    case "nations": new NationWindow(app).Show(); break;
                    case "close": app.Windows.Close(); break;
                    case "parade": Parade(N(1), N(2), w[3]); break;
                    case "replay": app.ShowReplay(Newtonsoft.Json.JsonConvert.DeserializeObject<Astra.Net.Replay>(File.ReadAllText(rest))); break;
                    case "break": app.gameObject.AddComponent<Mistake>(); break;
                    case "quit": Application.Quit(); break;
                    default: Debug.LogError("TOUR unknown step " + line); break;
                }
                yield return null;
                yield return null;
            }
            Debug.Log("TOUR done");
            Application.Quit();
        }

        /// <summary>Tells which texts run out of their place, are cut off, break inside a word, have become tiny, lie on another text or are missing altogether.</summary>
        private static void Fits(string picture)
        {
            List<(Text text, Rect at)> seen = new();
            foreach (Text t in FindObjectsByType<Text>(FindObjectsSortMode.InstanceID))
            {
                if (!t.isActiveAndEnabled || string.IsNullOrWhiteSpace(t.text) || t.canvasRenderer.cull || t.canvas == null) continue;
                void Say(string what) => Debug.LogWarning("FITS " + picture + " | " + what + " | " + t.transform.parent.name + " | " + t.text.Replace('\n', '/'));
                if (System.Text.RegularExpressions.Regex.IsMatch(t.text, @"#[a-zA-Z]+\.[a-zA-Z]")) Say("no such text");
                TextGenerator g = t.cachedTextGenerator;
                if (g.characterCountVisible < t.text.TrimEnd().Length) Say("cut off");
                if (t.resizeTextForBestFit && g.fontSizeUsedForBestFit < 12 * t.pixelsPerUnit) Say("tiny");
                for (int i = 1; i < g.lineCount; i++)
                {
                    int at = g.lines[i].startCharIdx;
                    if (at > 0 && at < t.text.Length && char.IsLetterOrDigit(t.text[at - 1]) && char.IsLetterOrDigit(t.text[at])) Say("breaks inside a word");
                }
                Vector2 low = Vector2.positiveInfinity, high = Vector2.negativeInfinity;
                for (int i = 0; i + 3 < g.vertexCount; i += 4)
                {
                    Vector2 a = g.verts[i].position / t.pixelsPerUnit, b = g.verts[i + 2].position / t.pixelsPerUnit;
                    if (a.x == b.x || a.y == b.y) continue;
                    low = Vector2.Min(low, Vector2.Min(a, b));
                    high = Vector2.Max(high, Vector2.Max(a, b));
                }
                if (low.x > high.x) continue;
                Rect room = t.rectTransform.rect;
                if (low.x < room.xMin - 4 || low.y < room.yMin - 4 || high.x > room.xMax + 4 || high.y > room.yMax + 4)
                    Say("needs " + (high - low).ToString("0") + ", has " + room.size.ToString("0"));
                Vector2 from = t.transform.TransformPoint(low), to = t.transform.TransformPoint(high);
                RectMask2D mask = t.GetComponentInParent<RectMask2D>();
                if (mask != null)
                {
                    Rect edge = mask.rectTransform.rect;
                    from = Vector2.Max(from, mask.transform.TransformPoint(edge.min));
                    to = Vector2.Min(to, mask.transform.TransformPoint(edge.max));
                }
                if (from.x < -1 || from.y < -1 || to.x > Screen.width + 1 || to.y > Screen.height + 1) Say("leaves the screen");
                Rect here = Rect.MinMaxRect(from.x, from.y, to.x, to.y);
                foreach ((Text other, Rect there) in seen)
                    if (other.canvas.rootCanvas == t.canvas.rootCanvas
                        && Mathf.Min(here.xMax, there.xMax) - Mathf.Max(here.xMin, there.xMin) > 2 && Mathf.Min(here.yMax, there.yMax) - Mathf.Max(here.yMin, there.yMin) > 2)
                        Say("lies on \"" + other.text.Replace('\n', '/') + "\"");
                seen.Add((t, here));
            }
        }

        /// <summary>The button with this text that a finger can really reach, the uppermost first; null if every one is covered or off the screen.</summary>
        private static Button Find(string text) => All(text).FirstOrDefault(b => Under(b, out _) == b.gameObject);

        private static IEnumerable<Button> All(string text) => FindObjectsByType<Button>(FindObjectsSortMode.InstanceID)
            .Where(b => b.name == "Button " + text && b.isActiveAndEnabled && b.interactable && Drawn(b))
            .OrderByDescending(b => b.GetComponentInParent<Canvas>().rootCanvas.sortingOrder).ThenByDescending(b => b.transform.position.y);

        /// <summary>A button outside of every canvas is seen by nobody. There should be none: the log names it.</summary>
        private static bool Drawn(Button b)
        {
            Canvas canvas = b.GetComponentInParent<Canvas>();
            if (canvas != null && canvas.rootCanvas != null) return true;
            string path = b.name;
            for (Transform t = b.transform.parent; t != null; t = t.parent) path = t.name + "/" + path;
            Debug.LogWarning("TOUR nothing draws " + path + (canvas == null ? "" : " although it has a canvas"));
            return false;
        }

        private IEnumerator Burn(Vector3 at, float size, float height)
        {
            float end = Time.time + 12, next = 0;
            while (Time.time < end)
            {
                if (Time.time >= next)
                {
                    next = Time.time + Effects.Flickers;
                    app.Effects.Burn((int)(at.x + at.z), at, size, height);
                }
                yield return null;
            }
        }

        /// <summary>What would take a touch on this button: on its middle, or further up if something lies over that, as over the lower half of a tab.</summary>
        private static GameObject Under(Button b, out PointerEventData data)
        {
            RectTransform r = (RectTransform)b.transform;
            GameObject Takes(float up, out PointerEventData touch)
            {
                touch = new PointerEventData(EventSystem.current) { position = r.TransformPoint(Rect.NormalizedToPoint(r.rect, new Vector2(0.5f, up))), button = PointerEventData.InputButton.Left };
                List<RaycastResult> under = new();
                EventSystem.current.RaycastAll(touch, under);
                return under.Count == 0 ? null : ExecuteEvents.GetEventHandler<IPointerClickHandler>(under[0].gameObject);
            }
            GameObject middle = Takes(0.5f, out data);
            if (middle == b.gameObject || Takes(0.8f, out PointerEventData upper) != b.gameObject) return middle;
            data = upper;
            return b.gameObject;
        }

        /// <summary>Scrolls until a button is in sight.</summary>
        private static void Show(string text)
        {
            Button b = All(text).FirstOrDefault();
            ScrollRect s = b == null ? null : b.GetComponentInParent<ScrollRect>();
            if (s == null)
            {
                Debug.LogError("TOUR nowhere to scroll to " + text);
                return;
            }
            if (!s.vertical) // a strip that runs sideways
            {
                float wide = ((RectTransform)s.transform).rect.width, more = s.content.rect.width - wide;
                float from = s.content.InverseTransformPoint(b.transform.position).x - s.content.rect.xMin;
                s.horizontalNormalizedPosition = more <= 0 ? 0 : Mathf.Clamp01((from - wide / 2) / more);
                return;
            }
            float high = ((RectTransform)s.transform).rect.height, room = s.content.rect.height - high;
            float at = s.content.rect.yMax - s.content.InverseTransformPoint(b.transform.position).y;
            s.verticalNormalizedPosition = room <= 0 ? 1 : 1 - Mathf.Clamp01((at - high / 2) / room);
        }

        private static void Click(string text)
        {
            Button b = Find(text);
            if (b != null)
            {
                Under(b, out PointerEventData data);
                ExecuteEvents.Execute(b.gameObject, data, ExecuteEvents.pointerClickHandler);
                return;
            }
            Button hidden = All(text).FirstOrDefault();
            if (hidden == null) Debug.LogError("TOUR no button " + text);
            else Debug.LogError("TOUR nothing reaches " + text + ": covered by " + (Under(hidden, out _)?.name ?? "something, or off the screen"));
        }
    }
}
#endif
