#if UNITY_EDITOR || DEVELOPMENT_BUILD
using System.Collections;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The part of the tour that behaves as nobody should: "wild 100 7" presses, drags, writes and goes back for 100 seconds without ever waiting for an answer, twice and
    /// three times at once, and two buttons within one picture. It presses only what a finger can reach at that moment. Now and then it stops and looks whether the game is still whole.
    /// WILD > what it does | WILD STUCK the game waits and waits | WILD LEFT something stays open that should be shut | WILD BELOW a number that must never be below zero.
    /// </summary>
    internal sealed partial class Tour
    {
        private static readonly string[] Odd = { "", " ", "-1", "0", "999999999999", "<b><size=90>x", "{0} {1}", "\\n\\s", "'; --", "😀😀😀😀", "مرحبا", "ÄÖÜß ñ é", new string('W', 400) };
        private static int rests;
        private bool rooms;

        private IEnumerator Wild(float seconds, int seed, bool deep)
        {
            rooms = deep;
            Listen();
            chance ??= new System.Random(seed);
            if (until == 0) until = Time.realtimeSinceStartup + seconds;
            float busySince = 0;
            int done = 0;
            bool quiet = false;
            while (Time.realtimeSinceStartup < until)
            {
                if (Broken()) yield break;
                if (!app.Busy && !app.Changing) busySince = 0;
                else if (busySince == 0) busySince = Time.realtimeSinceStartup;
                else if (Time.realtimeSinceStartup > busySince + 2 * Patience)
                {
                    Debug.LogWarning("WILD STUCK after " + last + " | " + app.Client.State);
                    busySince = Time.realtimeSinceStartup;
                }
                foreach (string word in said) Debug.Log("WILD SAID " + word);
                said.Clear();
                if (chance.Next(2) == 0) app.Windows.MarkDirty(); // a window can be laid out anew at any moment, also while it waits for the server
                for (int i = chance.Next(5); i >= 0; i--)
                {
                    try { Something(); }
                    catch (System.Exception e) { Caught(e.GetType().Name + ": " + e.Message + " " + e.StackTrace, "", LogType.Exception); }
                    if (++done % 150 == 0) quiet = true;
                }
                if (quiet)
                {
                    quiet = false;
                    yield return Quiet();
                    continue;
                }
                float pause = chance.Next(4) switch { 0 => 0, 1 => 0.03f, 2 => 0.15f, _ => 0.5f };
                for (float t = Time.realtimeSinceStartup + pause; Time.realtimeSinceStartup < t;) yield return null;
                if (chance.Next(3) > 0) yield return null; // and otherwise the next thing happens within the same picture
            }
            yield return Quiet();
            until = 0;
            Debug.Log("WILD did " + done + " things, the last start");
        }

        private void Do(string what)
        {
            last = what;
            Debug.Log("WILD > " + (app.World.Length > 0 ? "[" + app.World + "] " : "") + what);
        }

        private Vector2 Somewhere() => new(Screen.width * (float)chance.NextDouble(), Screen.height * (float)chance.NextDouble());

        private static bool OnWorld(Vector2 at)
        {
            List<RaycastResult> under = new();
            EventSystem.current.RaycastAll(new PointerEventData(EventSystem.current) { position = at }, under);
            return under.Count == 0;
        }

        private void Something()
        {
            string place = Place;
            if (rooms && app.World.Length == 0 && app.Town != null && app.Client.Shown != null && !app.Busy && !app.Changing && chance.Next(place == "town" ? 3 : 14) == 0) // also out of an open window
            {
                Room();
                return;
            }
            if (place == "town" && chance.Next(7) == 0) // the houses with rooms of their own are small under a finger that taps anywhere
            {
                List<Village.Building> all = app.Client.Shown.buildings;
                Village.Building b = all.GroupBy(h => h.type).ElementAt(chance.Next(all.Select(h => h.type).Distinct().Count())).First();
                Do("town | house " + b.type);
                app.Town.Select(b.id);
                return;
            }
            if (place == "town" && chance.Next(60) == 0)
            {
                string mission = app.Client.Content.missions[chance.Next(6)].id;
                Do("town | mission " + mission);
                app.StartMission(mission);
                return;
            }
            int what = chance.Next(place == "away" ? 150 : 100); // in a battle most of it is the ground
            if (what < 66) Buttons(chance.Next(5) == 0 ? 2 : 1);
            else if (what < 73)
            {
                Do(Place + " | back");
                app.Back();
            }
            else if (what < 78)
            {
                ScrollRect[] all = FindObjectsByType<ScrollRect>(FindObjectsSortMode.InstanceID);
                if (all.Length > 0) all[chance.Next(all.Length)].normalizedPosition = new Vector2((float)chance.NextDouble(), (float)chance.NextDouble());
            }
            else if (what < 82)
            {
                InputField[] all = FindObjectsByType<InputField>(FindObjectsSortMode.InstanceID);
                if (all.Length == 0) return;
                string words = Odd[chance.Next(Odd.Length)];
                Do(Place + " | write " + words);
                all[chance.Next(all.Length)].text = words;
            }
            else
            {
                Vector2 at = Somewhere(), to = Somewhere();
                IPointerUser user = pointer.User;
                if (user == null || !OnWorld(at)) return;
                Do(Place + " | ground " + (what < 92 || what > 99 ? "tap" : what < 96 ? "hold" : "drag") + " " + at);
                if (what >= 92 && what < 96)
                    for (int i = 0; i < 20; i++) user.Hold(at, 0.05f);
                else if (user.Press(at))
                {
                    for (int i = 1; what is >= 96 and < 100 && i <= 5; i++) user.Drag(Vector2.Lerp(at, to, i / 5f));
                    user.Drop();
                }
                else user.Tap(at);
            }
        }

        /// <summary>
        /// Straight into what lies deeper: "wild 100 7 rooms". Into the rooms of a house as its own buttons lead there, to a tab of the alliance, to the battles of the past,
        /// to a troop, to work under way, or with a new building in hand.
        /// </summary>
        private void Room()
        {
            Village v = app.Client.Shown;
            Content content = app.Client.Content;
            int what = chance.Next(12);
            if (what < 6)
            {
                List<Village.Building> all = v.buildings.Where(b => b.level > 0).GroupBy(b => b.type).Select(g => g.First()).ToList();
                List<(string name, System.Action open)> doors = new();
                foreach (Village.Building b in all)
                {
                    Content.BuildingLevel level = content.Building(b.type).At(b.level);
                    if (GrowthWindows.IsHouse(b.type) || DepotWindows.IsHouse(b.type)) doors.Add((b.type, () =>
                    {
                        if (GrowthWindows.IsHouse(b.type)) app.Growth.House(b.type);
                        else app.Depot.House(b.type);
                    }));
                    if (level.ships > 0) doors.Add(("ship", () => app.Depot.Ship(b.id)));
                    if (level.facility.Length > 0) doors.Add((level.facility, () => app.TownWindows.Army(level.facility)));
                    if (b.type == Voyages.DOCK) doors.Add((b.type, app.Trade.Dock));
                    if (b.type == Goods.EMBASSY) doors.Add((b.type, app.Trade.Embassy));
                    if (b.type == WarBase.POST) doors.Add(("war base", () => app.EditBase(true)));
                }
                if (doors.Count == 0) return;
                (string name, System.Action open) = doors[chance.Next(doors.Count)];
                Do("town | room " + name);
                open();
            }
            else if (what < 8)
            {
                string tab = new[] { "board", "members", "troops", "war", "glory", "laws", "help", "perks" }[chance.Next(8)];
                Do("town | room alliance " + tab);
                app.Alliance.Open(tab);
            }
            else if (what == 8)
            {
                Do("town | room log");
                app.Reports.Open();
            }
            else if (what == 9)
            {
                string unit = content.units.Where(u => u.trainable).ElementAt(chance.Next(content.units.Count(u => u.trainable))).id; // the others have no such window
                Do("town | room troop " + unit);
                app.Troops.Open(unit);
            }
            else if (what == 10)
            {
                Do("town | room roads");
                app.Depot.Roads();
            }
            else
            {
                List<Content.BuildingDef> can = content.buildings.Where(d => v.buildings.Count(b => b.type == d.id) < app.Client.Rules.Allowed(v, d)).ToList();
                if (can.Count == 0) return;
                string type = can[chance.Next(can.Count)].id;
                Do("town | in hand " + type);
                app.Town.BeginPlacing(type);
            }
        }

        private void Buttons(int fingers)
        {
            List<Button> all = FindObjectsByType<Button>(FindObjectsSortMode.InstanceID)
                .Where(b => b.isActiveAndEnabled && b.interactable && !Dangerous(b) && b.GetComponentInParent<Canvas>() != null && Under(b, out _) == b.gameObject).ToList();
            List<(Button b, string sign)> chosen = new();
            for (int i = 0; i < fingers && all.Count > 0; i++) // rather what has hardly been pressed yet
                chosen.Add(all.Select(b => (b, Sign(b))).OrderBy(x => (pressed.TryGetValue(x.Item2, out int n) ? n : 0) + 3 * chance.NextDouble()).ElementAt(chance.Next(Mathf.Min(3, all.Count))));
            foreach ((Button b, string sign) in chosen)
            {
                int times = chance.Next(5) switch { 0 => 2, 1 => 3, _ => 1 };
                pressed[sign] = (pressed.TryGetValue(sign, out int n) ? n : 0) + 1;
                Do(sign + (times > 1 ? " x" + times : "") + (fingers > 1 ? " (two fingers)" : ""));
                for (int i = 0; i < times && b != null && b.isActiveAndEnabled && b.interactable; i++)
                {
                    if (Under(b, out PointerEventData data) != b.gameObject) break; // something has come in front of it
                    ExecuteEvents.Execute(b.gameObject, data, ExecuteEvents.pointerClickHandler);
                }
            }
        }

        /// <summary>Hands off for a moment: everything has to come to rest, and nothing may be left over.</summary>
        private IEnumerator Quiet()
        {
            string before = last;
            yield return Settle(1);
            if (error != null) yield break;
            float end = Time.realtimeSinceStartup + 25;
            while (app.Client.State != Connection.Online && Time.realtimeSinceStartup < end) yield return null;
            app.Windows.Forget();
            yield return null;
            yield return null;
            if (app.Windows.IsOpen) Debug.LogWarning("WILD LEFT the window " + app.Windows.Title + " after " + before);
            if (app.Doubled) Debug.LogWarning("WILD LEFT two worlds at once, or none, after " + before);
            if (app.Client.Shown != null)
            {
                foreach (KeyValuePair<string, long> r in app.Client.Shown.resources.Where(r => r.Value < 0)) Debug.LogWarning("WILD BELOW " + r.Key + " " + r.Value + " after " + before);
                foreach (KeyValuePair<string, int> r in app.Client.Shown.stock.Where(r => r.Value < 0)) Debug.LogWarning("WILD BELOW " + r.Key + " " + r.Value + " after " + before);
                foreach (KeyValuePair<string, int> r in app.Client.Shown.bag.Where(r => r.Value < 0)) Debug.LogWarning("WILD BELOW " + r.Key + " " + r.Value + " after " + before);
            }
            Debug.Log("WILD at rest " + ++rests + " | " + Place + " | " + app.Client.State + " | misfits " + app.Client.Misfits + " | memory " + System.GC.GetTotalMemory(false) / 1_000_000 + " MB | objects "
                + FindObjectsByType<Transform>(FindObjectsSortMode.None).Length);
            yield return Photo("rest " + rests);
        }
    }
}
#endif
