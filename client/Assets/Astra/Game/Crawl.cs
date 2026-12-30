#if UNITY_EDITOR || DEVELOPMENT_BUILD
using System;
using System.Collections;
using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The part of the tour that finds its own way. "goals" follows every "show me" there is in this town and tells where it ends;
    /// "crawl 100 7" presses for 100 seconds whatever it has pressed least, chance beginning with 7. Neither knows what should happen. They tell in the log:
    /// CRAWL ERROR an error nobody has caught | STUCK the game waits and waits | NOTHING a button that does not change anything | COVERED one that no finger can reach
    /// | NOWHERE a goal that leads to no place | SAID what the game has answered.
    /// </summary>
    internal sealed partial class Tour
    {
        private const float Patience = 20;
        private static readonly Dictionary<string, int> pressed = new();
        private static readonly HashSet<string> pictured = new();
        private static string last = "";
        private static string error;
        private static float until;
        private static System.Random chance;
        private readonly List<string> said = new();

        private string Place => app.Windows.IsOpen ? Plain(app.Windows.Title) : app.Town != null && app.Town.gameObject.activeInHierarchy ? "town" : "away";

        /// <summary>Without its numbers, so that "Level 3" and "Level 4" are one and the same place.</summary>
        private static string Plain(string s) => new string(s.Replace('\n', ' ').Where(c => !char.IsDigit(c) && c != ',' && c != '.').ToArray()).Trim();

        private void Listen()
        {
            app.Overlay.Said = (text, bad) => said.Add((bad ? "! " : "") + text);
            Application.logMessageReceived -= Caught;
            Application.logMessageReceived += Caught;
        }

        private static void Caught(string what, string where, LogType type)
        {
            if (type != LogType.Exception && type != LogType.Error || what.StartsWith("TOUR") || what.StartsWith("CRAWL")) return;
            Debug.LogWarning("CRAWL ERROR after " + last + " | " + what.Replace('\n', ' '));
            if (type == LogType.Exception) error = what;
        }

        /// <summary>Waits until the game has done what was asked for. The app begins anew if that was an error.</summary>
        private IEnumerator Settle(float atLeast = 0.12f)
        {
            float from = Time.realtimeSinceStartup;
            for (int i = 0; i < 3; i++) yield return null;
            while (Time.realtimeSinceStartup < from + atLeast) yield return null;
            while (app.Busy || app.Changing)
            {
                if (Time.realtimeSinceStartup > from + Patience)
                {
                    Debug.LogWarning("CRAWL STUCK after " + last);
                    yield break;
                }
                yield return null;
            }
            yield return null;
        }

        private bool Broken()
        {
            if (error == null) return false;
            error = null;
            next--; // this step goes on in the new app
            app.StartAnew();
            return true;
        }

        private IEnumerator Photo(string place)
        {
            if (!pictured.Add(place)) yield break;
            string name = "c" + pictured.Count.ToString("000");
            yield return new WaitForEndOfFrame();
            Texture2D t = ScreenCapture.CaptureScreenshotAsTexture();
            System.IO.File.WriteAllBytes(System.IO.Path.Combine(shots, name + ".png"), t.EncodeToPNG());
            Destroy(t);
            Debug.Log("CRAWL PHOTO " + name + " | " + place);
            Fits(name + " " + place);
        }

        // ---------------------------------------------------------------- nations

        /// <summary>Shows this town as that nation would have it, only here: nothing is sent, and the next answer of the server puts it right again.</summary>
        private IEnumerator As(string nation)
        {
            app.Client.Shown.nation = nation;
            app.Town.Sync();
            app.Look();
            yield return Settle(1.5f);
        }

        /// <summary>One row for each nation, one place for each level: the troops with that id, or the building. Beside the map x + z has to stay near 0 (300 -300),
        /// because the order in which things are drawn follows from it.</summary>
        private void Parade(float x, float z, string what)
        {
            Transform ground = new GameObject("parade").transform;
            Content c = app.Client.Content;
            Vector3 right = new Vector3(1, 0, -1).normalized, down = new Vector3(-1, 0, -1).normalized;
            for (int n = 0; n < c.nations.Count; n++)
            {
                Content.BuildingDef b = c.Building(what);
                string unit = what == "special" ? c.nations[n].special.replaces : what;
                int levels = b != null ? b.levels.Count : what == "folk" ? c.eras.Count : c.Unit(unit).levels.Count;
                for (int i = 0; i < levels; i++)
                {
                    Vector3 at = new Vector3(x, 0, z) + (right * i * (b != null ? 0.95f * b.size : 1.25f)) + (down * n * (b != null ? 1.6f * b.size : 2.1f));
                    if (b != null) Nations.PutBuilding(c.nations[n].id, b, i + 1, 0, ground, at);
                    else if (what == "folk") Body.Put(Pictures.Book.Role("unit/folk", c.nations[n].id), Art.ArtBook.Worker(i + 1, i % 2 == 1), 1, ground, at);
                    else Nations.PutUnit(c.nations[n].id, unit, i + 1, ground, at, false);
                }
            }
        }

        // ---------------------------------------------------------------- goals

        private IEnumerator Goals()
        {
            Listen();
            Village v = app.Client.Shown;
            VillageRules rules = app.Client.Rules;
            List<(string id, string stat, string text, string far, Action go)> all = new();
            foreach (Content.QuestDef g in app.Client.Content.quests.Where(g => rules.agenda.Open(v, g)))
                all.Add((g.id, g.stat + ":" + g.about, QuestWindows.Text(g), rules.agenda.Progress(v, g) + "/" + rules.agenda.Target(g), () => app.Quests.ShowWay(g)));
            foreach (Content.DailyGoalDef g in rules.daily.Goals(v.goalEra))
                all.Add((g.id, g.stat, g.name, rules.daily.Progress(v, g) + "/" + rules.daily.Target(v, g), () => app.Quests.ShowWay(g.stat)));
            foreach ((string id, string stat, string text, string far, Action go) in all)
            {
                if (!pictured.Add("goal " + stat)) continue;
                app.Windows.Forget();
                app.Town.Select(0);
                app.Town.SelectPlot(-1);
                Vector3 eye = app.Rig.Focus;
                said.Clear();
                last = "goal " + id;
                go();
                yield return Settle();
                for (float t = Time.realtimeSinceStartup + 0.5f; Time.realtimeSinceStartup < t;) yield return null;
                bool away = app.Town == null || !app.Town.gameObject.activeInHierarchy;
                string to = app.Windows.IsOpen ? "window " + app.Windows.Title : away ? "away" : app.Town.Placing != null ? "placing " + app.Town.Placing.id
                    : app.Town.SelectedBuilding != null ? "building " + app.Town.SelectedBuilding.type : app.Town.SelectedThing != null ? "thing " + app.Town.SelectedThing.kind : app.Town.Plot >= 0 ? "plot" : "NOWHERE";
                string red = string.Join(" / ", FindObjectsByType<Text>(FindObjectsSortMode.InstanceID).Where(t => t.isActiveAndEnabled && t.color == Kit.Bad && t.text.Length > 3).Select(t => t.text.Replace('\n', ' ')).Distinct().Take(4));
                Debug.Log("CRAWL GOAL " + id + " | " + stat + " | " + text.Replace('\n', ' ') + " | " + far + " | -> " + to + (said.Count > 0 ? " | SAID " + string.Join(" / ", said) : "") + (red != "" ? " | RED " + red : ""));
                if (Broken()) yield break;
                yield return Photo("goal -> " + Plain(to));
                if (away)
                {
                    app.GoHome();
                    yield return Settle(0.5f);
                }
            }
            app.Windows.Forget();
        }

        // ---------------------------------------------------------------- the guide of a new town

        /// <summary>Plays the guide of a new town to its end the way a player would: only with buttons a finger can reach. Tells how long each step took, and which one leads nowhere.</summary>
        private IEnumerator Guide(float seconds)
        {
            Listen();
            float end = Time.realtimeSinceStartup + seconds, began = Time.realtimeSinceStartup;
            string at = "";
            while (Time.realtimeSinceStartup < end)
            {
                yield return Settle(0.4f);
                if (Broken()) yield break;
                if (Press("Celebrate") || Press("OK")) continue;
                Content.QuestDef g = app.Quests.Guide();
                if (g == null || g.id != at)
                {
                    if (at != "") Debug.Log("GUIDE done " + at + " after " + (Time.realtimeSinceStartup - began).ToString("0") + " s");
                    (at, began) = (g?.id ?? "", Time.realtimeSinceStartup);
                    pictured.Remove("guide " + at);
                }
                if (g == null) break;
                app.Windows.Forget();
                yield return Settle();
                if (Press("Claim")) continue;
                Vector2 Of(Village.Building b) => app.Rig.ToScreen(new Vector3(b.x + app.Client.Content.Building(b.type).size / 2f, 0, b.y + app.Client.Content.Building(b.type).size / 2f));
                if (g.stat != "collected") // whatever lies ready is wanted for the next step
                    foreach (Village.Building b in app.Client.Shown.buildings.Where(b => b.level > 0 && app.Client.Content.Building(b.type).At(b.level).produces != "").ToList())
                    {
                        app.Rig.LookAt(new Vector3(b.x + 1, 0, b.y + 1), 10);
                        yield return null;
                        pointer.User.Tap(Of(b));
                    }
                app.Town.Select(0);
                yield return Settle();
                if (!Press("Show me"))
                {
                    Debug.LogWarning("GUIDE cannot press Show me for " + g.id);
                    continue;
                }
                yield return Settle(0.6f);
                yield return Photo("guide " + g.id);
                string[] what = g.stat.Split(':');
                switch (what[0])
                {
                    case "collected":
                        Village.Building field = app.Town.SelectedBuilding;
                        if (field == null) Debug.LogWarning("GUIDE nothing is chosen");
                        else pointer.User.Tap(Of(field));
                        break;
                    case "gathered":
                        Press("Gather");
                        break;
                    case "built":
                        if (Press("build " + what[1]))
                        {
                            yield return Settle(0.6f);
                            Press("Here");
                        }
                        break;
                    case "trained":
                        for (int i = 0; i < 8 && pictured.Add("trained " + i); i++)
                        {
                            Press("train soldier");
                            yield return Settle();
                        }
                        break;
                    case "campaignStars":
                        if (app.Client.Shown.stock.Values.Sum() < 8 || !Press("Attack")) break; // the troops are still being trained
                        yield return Settle(1);
                        for (int i = 0; i < 500 && !app.Windows.IsOpen; i++) // the result opens as a window
                        {
                            float turn = i * 0.7f;
                            pointer.User.Tap(new Vector2(Screen.width * (0.5f + 0.33f * Mathf.Cos(turn)), Screen.height * (0.55f + 0.33f * Mathf.Sin(turn))));
                            yield return new WaitForSecondsRealtime(0.4f);
                            if (i == 12) yield return Photo("guide battle");
                        }
                        yield return Photo("guide after battle");
                        Press("Return Home");
                        yield return Settle(1);
                        break;
                    case "land":
                        Press("Expand");
                        break;
                    case "level":
                        Press("Upgrade");
                        break;
                }
                yield return Settle(0.4f);
                if (said.Count > 0) Debug.Log("GUIDE " + g.id + " SAID " + string.Join(" / ", said));
                said.Clear();
            }
            Debug.Log(at == "" ? "GUIDE is done" : "GUIDE STUCK at " + at);
            yield return Photo("guide end");
        }

        // ---------------------------------------------------------------- a battle

        /// <summary>Fights the battle on the screen to its end with everything there is: troops from all around, tactics on the buildings. Tells how it ended.</summary>
        private IEnumerator Fight(string name)
        {
            Listen();
            last = "battle " + name;
            float end = Time.realtimeSinceStartup + 330;
            int n = 0;
            while (!app.Windows.IsOpen && Place == "away" && Time.realtimeSinceStartup < end)
            {
                List<Button> cards = FindObjectsByType<Button>(FindObjectsSortMode.InstanceID).Where(b => b.isActiveAndEnabled && b.interactable && b.name.StartsWith("Button slot ")).ToList();
                if (n == 14) yield return Photo("battle " + name + " begins");
                if (cards.Count == 0 || n > 400)
                {
                    yield return new WaitForSecondsRealtime(0.5f);
                    continue;
                }
                Button card = cards[n % Mathf.Min(cards.Count, 6)]; // the front of the row first
                bool tactic = app.Client.Content.tactics.Exists(t => card.name == "Button slot " + t.id && t.facility != "stronghold");
                ExecuteEvents.Execute(card.gameObject, new PointerEventData(EventSystem.current), ExecuteEvents.pointerClickHandler);
                float turn = n++ * 0.7f, far = tactic ? 0.12f : 0.4f;
                pointer.User.Tap(new Vector2(Screen.width * (0.5f + far * Mathf.Cos(turn)), Screen.height * (0.6f + far * 0.9f * Mathf.Sin(turn))));
                yield return new WaitForSecondsRealtime(0.25f);
                if (Broken()) yield break;
            }
            yield return Settle(4);
            yield return Photo("battle " + name + " is over");
            string told = string.Join(" / ", FindObjectsByType<Text>(FindObjectsSortMode.InstanceID).Where(t => t.isActiveAndEnabled && t.text.Trim().Length > 1).Select(t => t.text.Replace('\n', ' ')).Distinct().Take(40));
            Debug.Log("CRAWL FIGHT " + name + " after " + n + " taps | " + Place + " | " + told + (said.Count > 0 ? " | SAID " + string.Join(" / ", said.Distinct()) : ""));
            said.Clear();
        }

        private static bool Press(string text)
        {
            if (Find(text) == null) return false;
            Click(text);
            return true;
        }

        // ---------------------------------------------------------------- everything

        private string Sign(Button b) => Place + " > " + Plain(b.name);

        /// <summary>What would lead out of the crawl: another language, a measurement of several minutes, or the end of the game.</summary>
        private static bool Dangerous(Button b) => b.name.Contains("language ") || b.name.Contains("Deutsch") || b.name.Contains("Fran") || b.name.Contains("Espa") || b.name.Contains("English") || b.name.Contains("Phone trial") || b.name == "Button " + Texts.Get("quit");

        /// <summary>All that a player sees, in short: it changes with whatever a button does.</summary>
        private long Look()
        {
            long n = 17;
            foreach (Graphic g in FindObjectsByType<Graphic>(FindObjectsSortMode.InstanceID))
            {
                if (!g.isActiveAndEnabled || g.canvas == null) continue;
                n = n * 31 + g.GetInstanceID();
                if (g is Text t) n = n * 31 + t.text.GetHashCode();
                if (g is Image i && i.sprite != null) n = n * 31 + i.sprite.GetInstanceID();
                n = n * 31 + g.color.GetHashCode();
            }
            return n * 31 + app.Rig.Focus.GetHashCode();
        }

        private IEnumerator Crawl(float seconds, int seed)
        {
            Listen();
            chance ??= new System.Random(seed);
            if (until == 0) until = Time.realtimeSinceStartup + seconds;
            while (Time.realtimeSinceStartup < until)
            {
                yield return Settle(0);
                if (Broken()) yield break;
                string place = Place;
                if (app.Windows.IsOpen || place == "away") yield return Photo(place);
                List<Button> all = FindObjectsByType<Button>(FindObjectsSortMode.InstanceID).Where(b => b.isActiveAndEnabled && b.interactable && !Dangerous(b) && b.GetComponentInParent<Canvas>() != null).ToList();
                if (app.Windows.IsOpen) all.RemoveAll(b => b.GetComponentInParent<Canvas>().rootCanvas.sortingOrder < 30);
                int Times(Button b) => pressed.TryGetValue(Sign(b), out int n) ? n : 0;
                List<Button> fresh = all.Where(b => Times(b) == 0 && b.name != "Button X" && b.name.StartsWith("Button")).ToList();
                Button go = null;
                if (fresh.Count > 0) go = fresh[chance.Next(fresh.Count)];
                else if (app.Windows.IsOpen) // everything here has been tried: something of it again, for the windows behind it, or out
                {
                    List<Button> again = all.Where(b => Times(b) < 4 && b.name.StartsWith("Button") && b.name != "Button X").ToList();
                    if (again.Count > 0 && chance.Next(3) > 0) go = again[chance.Next(again.Count)];
                    else
                    {
                        last = place + " > closed";
                        app.Windows.Close();
                        continue;
                    }
                }
                else if (place == "town" && chance.Next(3) > 0 && app.Town.Placing == null)
                {
                    List<Village.Building> houses = app.Client.Shown.buildings;
                    string type = houses.Select(b => b.type).Distinct().OrderBy(t => pressed.TryGetValue("house " + t, out int n) ? n : 0).ThenBy(_ => chance.Next()).First();
                    pressed["house " + type] = (pressed.TryGetValue("house " + type, out int k) ? k : 0) + 1;
                    last = "town > house " + type;
                    app.Town.Select(houses.Where(b => b.type == type).OrderBy(_ => chance.Next()).First().id);
                    Listen();
                    // its buttons lie in the same bar as those of all the others, but do something else
                    yield return Settle();
                    foreach (Button b in FindObjectsByType<Button>(FindObjectsSortMode.None))
                        if (b.isActiveAndEnabled && chance.Next(3) == 0) pressed.Remove(Sign(b));
                    continue;
                }
                else if (chance.Next(2) == 0)
                {
                    Vector2 at = new(Screen.width * (0.2f + 0.6f * (float)chance.NextDouble()), Screen.height * (0.25f + 0.5f * (float)chance.NextDouble()));
                    last = place + " > the ground at " + at;
                    pointer.User.Tap(at);
                    continue;
                }
                else if (all.Count > 0) go = all[chance.Next(all.Count)];
                if (go == null) continue;

                string sign = Sign(go);
                pressed[sign] = Times(go) + 1;
                if (Under(go, out PointerEventData data) != go.gameObject)
                {
                    Reveal(go);
                    yield return null;
                    yield return null;
                    if (go == null) continue;
                    GameObject over = Under(go, out data);
                    if (over != go.gameObject)
                    {
                        if (pressed[sign] == 1) Debug.LogWarning("CRAWL COVERED " + sign + " | by " + (over == null ? "nothing, off the screen" : over.name));
                        continue;
                    }
                }
                said.Clear();
                last = sign;
                long before = Look();
                float began = Time.realtimeSinceStartup;
                ExecuteEvents.Execute(go.gameObject, data, ExecuteEvents.pointerClickHandler);
                yield return Settle();
                bool same;
                while ((same = said.Count == 0 && error == null && Look() == before) && Time.realtimeSinceStartup < began + 1) yield return null;
                Debug.Log("CRAWL " + sign + " -> " + Place + (said.Count > 0 ? " | SAID " + string.Join(" / ", said) : ""));
                if (same) Debug.LogWarning("CRAWL NOTHING " + sign);
            }
            until = 0;
            Debug.Log("CRAWL pressed " + pressed.Count + " different things");
            app.Windows.Forget();
            if (Place == "away")
            {
                app.GoHome();
                yield return Settle(1);
            }
        }

        private static void Reveal(Button b)
        {
            ScrollRect s = b.GetComponentInParent<ScrollRect>();
            if (s == null) return;
            Rect seen = ((RectTransform)s.transform).rect;
            Vector3 at = s.content.InverseTransformPoint(((RectTransform)b.transform).TransformPoint(((RectTransform)b.transform).rect.center));
            float wide = s.content.rect.width - seen.width, high = s.content.rect.height - seen.height;
            if (s.horizontal && wide > 0) s.horizontalNormalizedPosition = Mathf.Clamp01((at.x - s.content.rect.xMin - seen.width / 2) / wide);
            if (s.vertical && high > 0) s.verticalNormalizedPosition = 1 - Mathf.Clamp01((s.content.rect.yMax - at.y - seen.height / 2) / high);
        }
    }
}
#endif
