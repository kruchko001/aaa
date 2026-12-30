using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Art;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// Pieces of wall that are chosen together. A second tap soon after the first takes the pieces beside it as well, each further one those beside them, and a button does the same.
    /// Together they are moved, turned and upgraded, all of them or none.
    /// </summary>
    internal sealed partial class TownView
    {
        private const string Wall = "wall";
        /// <summary>So many seconds after a choice a tap on it is the second one of two.</summary>
        private const float Twice = 0.5f;
        /// <summary>What is chosen beside the first piece.</summary>
        private readonly List<int> others = new();
        private float chosenAt;
        /// <summary>So many tiles the finger has brought them. Null while they stand.</summary>
        private (int x, int y)? push;

        private bool Several => Selected != 0 && others.Count > 0;

        /// <summary>The first piece and those that are chosen with it. Empty if there are none.</summary>
        public List<Village.Building> Together => Several ? others.Prepend(Selected).Where(nodes.ContainsKey).Select(id => Client.Shown.At(id)).Where(b => b != null).ToList() : new();

        /// <summary>Those of them that are of the lowest level: they are upgraded first.</summary>
        public List<Village.Building> Lowest
        {
            get
            {
                List<Village.Building> all = Together;
                int level = all.Count == 0 ? 0 : all.Min(b => b.level);
                return all.FindAll(b => b.level == level);
            }
        }

        private bool Chosen(int id) => id == Selected || others.Contains(id);

        /// <summary>The pieces beside what is chosen. Only the plain wall is taken like that, not its Gates and Bastions.</summary>
        private List<int> Beside()
        {
            if (carry != null || SelectedBuilding is not { type: Wall }) return new();
            Dictionary<(int x, int y), int> all = new();
            foreach (Village.Building b in Client.Shown.buildings)
                if (b.type == Wall) all[(b.x, b.y)] = b.id;
            return Walls.Beside(all.Where(w => Chosen(w.Value)).Select(w => w.Key).ToList(), all.Keys).ConvertAll(at => all[at]);
        }

        public bool CanTakeMore => Beside().Count > 0;

        /// <summary>Chooses the pieces beside the chosen ones as well. False if there are none.</summary>
        public bool TakeMore()
        {
            List<int> beside = Beside();
            if (beside.Count == 0) return false;
            others.AddRange(beside);
            chosenAt = Time.unscaledTime;
            App.Sound.Play(Pictures.Book.Tap("building/" + Wall));
            Mark();
            Handled?.Invoke();
            return true;
        }

        /// <summary>A second tap right after the first: more of a wall, or the training of a hall.</summary>
        private bool TappedAgain()
        {
            if (Time.unscaledTime - chosenAt > Twice) return false;
            if (SelectedBuilding is not { type: "barracks" or "factory" or "airstrip", level: > 0 } hall) return TakeMore();
            app.TownWindows.Army(hall.type);
            return true;
        }

        /// <summary>Something else is chosen now, and nothing with it yet.</summary>
        private void Alone()
        {
            if (push != null) LetGo();
            others.Clear();
            chosenAt = Time.unscaledTime;
        }

        /// <summary>A plate under each of them. False if the chosen one is alone.</summary>
        private bool MarkTogether()
        {
            others.RemoveAll(id => !nodes.ContainsKey(id));
            if (!Several) return false;
            mark = new GameObject("Mark");
            mark.transform.SetParent(transform, false);
            foreach (Village.Building b in Together) Marks.Plate(mark.transform, Centre(b.type, b.x, b.y), 1, new Color(1f, 0.9f, 0.45f, 0.45f));
            if (push != null)
            {
                Lift();
                Follow();
            }
            return true;
        }

        // ---------------------------------------------------------------- in the hand

        /// <summary>The finger has the first one over this tile, and the others go with it, as far as there is ground.</summary>
        private void Push(int x, int y)
        {
            Village.Building first = SelectedBuilding;
            List<Village.Building> all = Together;
            if (first == null || all.Count == 0) return;
            int last = Client.Content.rules.gridSize - 1;
            (int x, int y) to = (Mathf.Clamp(x - first.x, -all.Min(b => b.x), last - all.Max(b => b.x)), Mathf.Clamp(y - first.y, -all.Min(b => b.y), last - all.Max(b => b.y)));
            if (to == (push ?? (0, 0))) return;
            bool stood = push == null;
            push = to;
            if (stood) Mark(); // that takes them up
            else Follow();
        }

        /// <summary>They let go of the wall they stand in, and hold only each other.</summary>
        private void Lift()
        {
            Dictionary<(int x, int y), Body> up = new();
            foreach (Village.Building b in Together)
            {
                nodes[b.id].root.transform.position = Centre(b.type, b.x, b.y);
                walls.Remove((b.x, b.y));
                up[(b.x, b.y)] = nodes[b.id].body;
            }
            Body.JoinAll(walls);
            Body.JoinAll(up);
        }

        /// <summary>To where the finger is. All of them are green or red: they stay where they are if there is no room for one.</summary>
        private void Follow()
        {
            (int dx, int dy) = push.Value;
            bool free = Ways(t => (t.x + dx, t.y + dy)) != null;
            mark.transform.localPosition = new Vector3(dx, 0, dy);
            List<Village.Building> all = Together;
            for (int i = 0; i < all.Count && i < mark.transform.childCount; i++)
            {
                Node n = nodes[all[i].id];
                n.root.transform.position = Centre(all[i].type, all[i].x + dx, all[i].y + dy) + Vector3.up * 0.15f;
                Sort(n, InHand);
                Fit(mark.transform.GetChild(i).gameObject, n.body, free);
            }
        }

        /// <summary>Green where it can stand, red where it cannot.</summary>
        private static void Fit(GameObject plate, Body body, bool free)
        {
            plate.GetComponent<MeshRenderer>().sortingOrder = body.UnderFoot;
            Solids.Colour(plate, free ? new Color(0.4f, 1f, 0.55f, 0.5f) : new Color(1f, 0.25f, 0.2f, 0.6f));
            body.Tint(free ? Color.white : new Color(1f, 0.7f, 0.7f));
        }

        /// <summary>Out of the hand: the town shows them where they stand.</summary>
        private void LetGo()
        {
            push = null;
            foreach (Village.Building b in Together) nodes[b.id].body.Tint(Color.white);
            app.Look();
        }

        private void PutDown()
        {
            (int dx, int dy) = push.Value;
            LetGo();
            if ((dx, dy) != (0, 0)) Go(Ways(t => (t.x + dx, t.y + dy)));
        }

        /// <summary>By a quarter round the first one, or by more if there is only room for all of them like that.</summary>
        private void TurnTogether()
        {
            if (SelectedBuilding is not { } first) return;
            Go(Enumerable.Range(1, 3).Select(quarters => Ways(t => Walls.Turned(t, (first.x, first.y), quarters))).FirstOrDefault(w => w != null));
        }

        /// <summary>Who goes where, in an order in which each finds its tile empty. Null if there is no room for all of them.</summary>
        private List<(int id, int x, int y)> Ways(Func<(int x, int y), (int x, int y)> to)
        {
            List<Village.Building> all = Together;
            Content.BuildingDef wall = Client.Content.Building(Wall);
            List<(int x, int y)> from = all.ConvertAll(b => (b.x, b.y)), there = from.ConvertAll(t => to(t));
            return Walls.Order(from, there, (x, y) => Client.Rules.Free(Client.Shown, wall, 0, x, y, 0))?.FindAll(i => there[i] != from[i]).ConvertAll(i => (all[i].id, there[i].x, there[i].y));
        }

        private void Go(List<(int id, int x, int y)> ways)
        {
            if (ways == null)
            {
                App.Sound.Play("no");
                app.Overlay.Notice(Texts.Reason(VillageRules.NO_ROOM), true);
            }
            else if (ways.All(w => app.Try(new PlayerAction { type = "move", building = w.id, x = w.x, y = w.y }))) App.Sound.Play("place");
        }
    }

    internal sealed partial class TownHud
    {
        /// <summary>What can be done with several pieces of wall at once. False if there is only one.</summary>
        private bool WallHandle(Text name, RectTransform row)
        {
            List<Village.Building> all = app.Town.Together, low = app.Town.Lowest;
            if (all.Count < 2) return false;
            Village v = Client.Shown;
            Content.BuildingDef def = Client.Content.Building(low[0].type);
            int level = low[0].level, high = all.Max(b => b.level);
            name.text = all.Count + " x " + def.Called(level) + " (" + Texts.Get("level", level == high ? level : level + " – " + high) + ")";
            if (level >= def.levels.Count) Way(row, "info", app.TownWindows.Pieces);
            else
                foreach (Bag price in new[] { Client.Rules.BuildPrice(v, def, level + 1), Client.Rules.OtherPrice(v, def, level + 1) }.Where(p => p != null))
                    Way(row, "upgrade", app.TownWindows.Pieces, TownWindows.Times(price, low.Count), Client.Rules.Workers(v, def, level + 1));
            // dimmed rather than gone: whoever taps it again and again must find it where it was, and not the town behind it
            Way(row, "building.more", () => app.Town.TakeMore(), null, 0, "next").interactable = app.Town.CanTakeMore;
            Way(row, "rotate", app.Town.Rotate);
            return true;
        }
    }

    internal sealed partial class TownWindows
    {
        /// <summary>The price of so many.</summary>
        internal static Bag Times(Bag one, int n)
        {
            Bag all = new();
            foreach (KeyValuePair<string, long> e in one) all[e.Key] = e.Value * n;
            return all;
        }

        /// <summary>What the next level makes of the chosen pieces of wall, and what it costs for all of them together. If they are of several levels it is about those of the lowest one.</summary>
        public void Pieces() => app.Windows.Open("", column =>
        {
            List<Village.Building> all = app.Town.Together, low = app.Town.Lowest;
            if (low.Count == 0)
            {
                app.Windows.Close();
                return;
            }
            Content.BuildingDef def = Content.Building(low[0].type);
            int level = low[0].level;
            Content.BuildingLevel next = level < def.levels.Count ? def.At(level + 1) : null;
            app.Windows.Bare();
            app.Windows.Name(low.Count + " x " + def.Called(level) + "   " + Texts.Get("level.of", level, def.levels.Count));
            Sheet(column, Look(def, next == null ? level : level + 1), def.info, All(def, next, level, low[0]), true);
            void Said(string text, Color c) => Kit.Label(column, text, 17, TextAnchor.MiddleLeft, c);
            if (low.Count < all.Count) Said(Texts.Get("building.lowest", low.Count, all.Count), Kit.Brown);
            if (next == null)
            {
                Highest();
                return;
            }
            bool grown = next.era <= Rules.Era(Village);
            if (!grown) Said(NeedsEra(next.era), Kit.Rust);
            List<int> with = low.Skip(1).Select(b => b.id).ToList();
            void Begun()
            {
                App.Sound.Play("raise");
                app.Windows.Close();
            }
            void Raise(string pay) => app.Try(new PlayerAction { type = "upgrade", target = pay, building = low[0].id, count = low.Count, item = string.Join(",", with) }, Begun);
            Bag inFood = Rules.OtherPrice(Village, def, level + 1);
            Deal(Texts.Get("upgrade"), Times(Rules.BuildPrice(Village, def, level + 1), low.Count), 0, Rules.Workers(Village, def, level + 1), grown, () => Raise(""), null, null, null, 0,
                (inFood == null ? null : Times(inFood, low.Count), () => Raise(VillageRules.FOOD)), (app.Haste.Manuals(def, level + 1, low.Count), () => app.Haste.Teach(low[0].id, with, Begun)));
        });
    }
}
