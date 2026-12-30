using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The Layout Editor: three layouts of the town and three for the War Base. A picture of Shown.plans; like the town
    /// it never changes anything itself, a finger becomes a PlayerAction.
    /// </summary>
    internal sealed class PlanView : MonoBehaviour, IPointerUser
    {
        private sealed class Piece
        {
            public Body body;
            public Content.BuildingDef def;
            public int level, turn;
        }

        private const float Edge = 12, Words = 430, CardWide = 88, CardHigh = 100;
        private static readonly Spots Nothing = new();
        /// <summary>The layouts that were on screen last.</summary>
        private static string town, war;
        private readonly Dictionary<int, Piece> pieces = new();
        private readonly Dictionary<int, GameObject> wild = new();
        private App app;
        private string slot;
        private bool held;
        /// <summary>Building in the player's hand or under the mark, 0 for none, and the tile where it hovers.</summary>
        private int chosen, x, y;
        private readonly Dictionary<(int, int), Body> roads = new();
        private Vector3 grip;
        private GameObject plate;
        private RectTransform hud, parts, strip;
        private string laid = "";

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private WarBase Rules => app.Client.Rules.warBase;
        private Spots Plan => Village.plans.Get(slot) ?? Nothing;
        private bool ForWar => WarBase.ForWar(slot);

        public static PlanView Make(App app, bool forWar)
        {
            PlanView v = new GameObject("Layout Editor").AddComponent<PlanView>();
            v.app = app;
            v.slot = forWar ? war ??= app.Client.Shown.warPlan : town ??= WarBase.NameOf(1);
            RectTransform canvas = Kit.Canvas("Layout HUD", 12, true);
            canvas.SetParent(v.transform, false);
            // it gets darker towards both edges, where words and cards lie on the land
            RectTransform veil = Kit.Part(canvas, "soft").rectTransform, dusk = Kit.Part(canvas, "dusk").rectTransform;
            (veil.anchorMin, veil.offsetMin, veil.offsetMax) = (new Vector2(0, 1), new Vector2(-40, -120), new Vector2(40, 60));
            (dusk.anchorMax, dusk.offsetMax) = (new Vector2(1, 0), new Vector2(0, 150));
            v.hud = Kit.SafeArea(canvas);
            v.Sync();
            app.Rig.LookAt(Stage.Middle, 15);
            return v;
        }

        // ---------------------------------------------------------------- drawing what is

        public void Sync()
        {
            Village v = Village;
            for (int plot = 0, across = Client.Rules.PlotsAcross(); plot < across * across; plot++)
            {
                bool own = v.land.Contains(plot);
                if (own && wild.Remove(plot, out GameObject o)) Destroy(o);
                else if (!own && !wild.ContainsKey(plot)) wild[plot] = Stage.Overgrown(transform, plot, app.Town.PlotMiddle(plot), Content.rules.plotSize);
            }
            foreach (int id in pieces.Keys.Where(id => !Plan.ContainsKey(id) || v.At(id) == null).ToList()) Remove(id);
            Dictionary<(int, int), Body> walls = new();
            roads.Clear();
            foreach (Village.Building b in v.buildings)
            {
                if (!Plan.TryGetValue(b.id, out int tile)) continue;
                Content.BuildingDef def = Content.Building(b.type);
                int level = Nations.Look(def, b.level), turn = Rules.TurnAt(tile), left = Rules.TileX(tile), low = Rules.TileY(tile);
                if (!pieces.TryGetValue(b.id, out Piece p) || p.def.id != b.type || p.level != level)
                {
                    if (p != null) Remove(b.id);
                    pieces[b.id] = p = new Piece { def = def, level = level, turn = turn, body = Nations.PutBuilding(v.nation, def, level, turn, transform, Middle(def.size, left, low)) };
                }
                if (held && b.id == chosen) continue;
                if (p.turn != turn) Nations.Turn(p.body, v.nation, def, level, p.turn = turn);
                p.body.transform.localPosition = Middle(def.size, left, low);
                p.body.Sort();
                if (def.Is(Land.ROAD)) roads[(left, low)] = p.body;
                if (def.Is("wall")) Body.Enter(walls, def, turn, left, low, p.body);
            }
            Body.JoinAll(walls);
            Body.JoinRoads(roads);
            if (chosen != 0 && !pieces.ContainsKey(chosen)) chosen = 0;
            if (!held) Mark();
            Lay();
        }

        private void Remove(int id)
        {
            Destroy(pieces[id].body.gameObject);
            pieces.Remove(id);
        }

        private static Vector3 Middle(int size, int x, int y) => new(x + size / 2f, 0, y + size / 2f);

        /// <summary>A plate under the chosen building.</summary>
        private void Mark()
        {
            if (plate != null) Destroy(plate);
            if (chosen == 0) return;
            (x, y) = (Rules.TileX(Plan[chosen]), Rules.TileY(Plan[chosen]));
            int size = pieces[chosen].def.size;
            plate = Marks.Plate(transform, Middle(size, x, y), size + 0.2f, new Color(1f, 0.9f, 0.45f, 0.5f));
        }

        // ---------------------------------------------------------------- the screen

        private void Lay()
        {
            List<Village.Building> missing = Rules.Missing(Village, slot);
            bool active = Active(slot), post = Client.Rules.Standing(Village, WarBase.POST);
            string look = string.Join("|", slot, chosen, active, post, State(missing), string.Join(",", missing.Select(b => b.id + ":" + b.level)), string.Join(",", Village.plans.Keys));
            if (look == laid) return; // no button is taken away under a finger for nothing
            laid = look;
            Vector2 seen = strip != null ? strip.anchoredPosition : Vector2.zero;
            if (parts != null) Destroy(parts.gameObject);
            parts = Kit.Box(hud, "Parts");

            int layouts = (post ? 2 : 1) * WarBase.EACH;
            float room = hud.rect.width - 2 * Edge, taken = layouts * 98 + 72, low = room - taken < Words ? 58 : 0; // on a narrow screen the words stand below the layouts
            Kit.Pin(Kit.OneLine(Kit.Over(parts, Name(slot) + (active ? " - " + Texts.Get("plan.active") : ""), 25, TextAnchor.UpperLeft, Kit.Gold)), 0, 1, Edge, -6 - low, Words, 34).fontStyle = FontStyle.Bold;
            Kit.Pin(Kit.Over(parts, State(missing), 17, TextAnchor.UpperLeft), 0, 1, Edge, -42 - low, Words, 66);

            Kit.Pin(Kit.Sign(parts, "X", app.Leave, Kit.Cross), 1, 1, -Edge, -8, 60, 60);
            RectTransform slots = Kit.Pin(Kit.Row(parts, 6, TextAnchor.UpperRight), 1, 1, -Edge - 70, -12, layouts * 98, 48);
            for (int i = 1; i <= layouts; i++)
            {
                string to = WarBase.NameOf(i);
                Key k = Kit.Size(Kit.Button(slots, Name(to), () => Turn(to), to == slot ? Kit.Go : Kit.Sand, null, 17), 92, 48);
                if (Active(to)) Kit.Pin(Kit.Part(k.transform, "tick"), 0, 1, -5, 5, 26, 24);
            }

            RectTransform side = Kit.Pin(Kit.Column(parts, 8, TextAnchor.UpperRight), 1, 1, -Edge, -84, 170, 250);
            Button Add(string text, Action click, Skin skin) => Kit.Size(Kit.Button(side, text, click, skin, null, 17), 170, 54);
            Add(Texts.Get("plan.copyTown"), () => Copy(0), Kit.Plain);
            Add(Texts.Get("plan.copy"), Choices, Kit.Plain).interactable = Sources().Any();
            Add(Texts.Get("plan.clear"), () => app.Windows.Ask(Name(slot), Texts.Get("plan.clear.sure"), Texts.Get("plan.clear"), () => app.Try(new PlayerAction { type = "clearPlan", target = slot })), Kit.Warn)
                .interactable = Plan.Count > 0;
            Button use = Add(Texts.Get(active ? "plan.active" : "plan.use"), Use, Kit.Go);
            use.interactable = !active && Village.plans.ContainsKey(slot) && (ForWar || missing.Count == 0);

            if (chosen != 0) // the same as over the town: what it is, and round buttons for what can be done with it
            {
                const float Round = 78;
                Village.Building b = Village.At(chosen);
                Content.BuildingDef def = Content.Building(b.type);
                float up = missing.Count > 0 ? CardHigh + 22 : 16;
                RectTransform ways = Kit.Pin(Kit.Row(parts, 18, TextAnchor.LowerCenter), 0.5f, 0, 0, up, 300, Round * Kit.Tall);
                if (def.turns) Kit.Round(ways, Texts.Get("rotate"), Rotate, Icons.Of("sign/rotate"), Round, Texts.Get("rotate"), 16);
                Kit.Round(ways, Texts.Get("plan.out"), () => app.Try(new PlayerAction { type = "plan", target = slot, building = b.id, count = 0 }), Icons.Of("sign/raze"), Round, Texts.Get("plan.out"), 16);
                string level = Nations.Look(def, b.level) == 0 ? Texts.Get("building.ruin") : Texts.Get("level", Math.Max(1, b.level));
                Kit.Pin(Kit.OneLine(Kit.Over(parts, def.Called(b.level) + " (" + level + ")", 24, TextAnchor.LowerCenter)), 0.5f, 0, 0, up + Round * Kit.Tall + 6, 640, 34).fontStyle = FontStyle.Bold;
            }
            if (missing.Count == 0) return;
            List<IGrouping<(string type, int), Village.Building>> kinds = missing.GroupBy(b => (b.type, Math.Max(1, b.level))).OrderBy(g => Content.buildings.FindIndex(d => d.id == g.Key.type)).ToList();
            strip = Kit.Strip(Kit.Pin(Kit.Box(parts, "Missing"), 0.5f, 0, 0, 10, Mathf.Min(room, kinds.Count * (CardWide + 6) - 6), CardHigh));
            foreach (IGrouping<(string type, int), Village.Building> g in kinds)
            {
                Village.Building first = g.First();
                Key put = Kit.Size(Kit.Button(strip, "", () => Put(first), Kit.Clay, app.TownWindows.Look(Content.Building(first.type), g.Key.Item2)), CardWide, CardHigh);
                put.name = "Button put " + first.type;
                Text n = put.Say("x" + g.Count(), 20, TextAnchor.LowerRight);
                n.fontStyle = FontStyle.Bold;
                Kit.Fill(n.rectTransform, 2, 0, 8, 0);
            }
            LayoutRebuilder.ForceRebuildLayoutImmediate(strip);
            strip.anchoredPosition = seen; // where the player had scrolled to
        }

        /// <summary>This is the War Base that will be attacked.</summary>
        private bool Active(string to) => WarBase.ForWar(to) && Village.warPlan == to;

        private static string Name(string slot) => Texts.Get(WarBase.ForWar(slot) ? "plan.war.slot" : "plan.town.slot", slot[^1]);

        private string State(List<Village.Building> missing)
        {
            if (Plan.Count == 0) return Texts.Get("plan.empty");
            string late = ForWar && Village.warDay > Client.Now ? "\n" + Texts.Get("plan.warDay") : "";
            if (missing.Count == 0) return Texts.Get("plan.whole") + late;
            if (!ForWar) return Texts.Get("plan.missing.town", missing.Count);
            return Texts.Get(missing.Any(b => Content.Building(b.type).category == "core") ? "plan.missing.core" : "plan.missing.war", missing.Count) + late;
        }

        // ---------------------------------------------------------------- whole layouts

        private void Turn(string to)
        {
            slot = to;
            if (ForWar) war = to;
            else town = to;
            chosen = 0;
            held = false;
            foreach (int id in pieces.Keys.ToList()) Remove(id);
            Sync();
        }

        /// <summary>Other layouts that can be copied into this one: a War Base never becomes a town.</summary>
        private IEnumerable<int> Sources() => Enumerable.Range(1, 2 * WarBase.EACH).Where(i => WarBase.NameOf(i) != slot && Village.plans.Get(WarBase.NameOf(i))?.Count > 0 && (ForWar || !WarBase.ForWar(WarBase.NameOf(i))));

        private void Choices() => app.Windows.Open(Texts.Get("plan.choose"), column =>
        {
            foreach (int i in Sources())
            {
                RectTransform row = TownWindows.Shelf(column, Icons.Of("building/" + (WarBase.ForWar(WarBase.NameOf(i)) ? WarBase.POST : "towncenter"), 3, 4), 76);
                TownWindows.Words(row, Name(WarBase.NameOf(i)), Texts.Get("plan.count", Village.plans[WarBase.NameOf(i)].Count, Village.buildings.Count));
                Kit.Size(Kit.Button(row, Texts.Get("plan.take"), () => Copy(i), Kit.Go), 150, 56);
            }
        });

        /// <summary>0 is the town as it stands.</summary>
        private void Copy(int from)
        {
            void Do()
            {
                if (app.Try(new PlayerAction { type = "copyPlan", target = slot, x = from })) App.Sound.Play("place");
            }
            app.Windows.Close();
            if (Plan.Count == 0) Do();
            else app.Windows.Ask(Texts.Get("plan.replace"), Texts.Get("plan.replace.sure", Name(slot)), Texts.Get("plan.replace"), Do);
        }

        private void Use()
        {
            if (ForWar) Go();
            else app.Windows.Ask(Texts.Get("plan.use.title"), Texts.Get("plan.use.sure"), Texts.Get("plan.use"), Go);
            void Go()
            {
                if (!app.Try(new PlayerAction { type = "usePlan", target = slot })) return;
                App.Sound.Play("done");
                app.Overlay.Notice(Texts.Get("plan.used", Name(slot)));
            }
        }

        /// <summary>One more from the shelf, near the last one of its kind or near the middle of the screen.</summary>
        private void Put(Village.Building b)
        {
            Content.BuildingDef def = Content.Building(b.type);
            Vector3 near = chosen != 0 && Village.At(chosen)?.type == b.type ? Middle(def.size, x, y) + new Vector3(def.size, 0, 0) : app.Rig.Focus;
            (int at, int up, _) = Stage.Nearest(def.size, near, (a, c) => Rules.Free(Village, Plan, def, TownView.Outward(def, a, c), a, c, b.id));
            chosen = 0;
            if (!app.Try(new PlayerAction { type = "plan", target = slot, building = b.id, x = at, y = up, turn = TownView.Outward(def, at, up) })) return;
            App.Sound.Play("place");
            Sync();
            Choose(b.id);
        }

        /// <summary>Turns the chosen building to the next side for which there is room.</summary>
        private void Rotate()
        {
            if (!Laid(chosen)) return;
            Piece p = pieces[chosen];
            for (int i = 1; i < 4; i++)
            {
                int turn = (p.turn + i) % 4;
                if (!Rules.Free(Village, Plan, p.def, turn, x, y, chosen)) continue;
                if (app.Try(new PlayerAction { type = "plan", target = slot, building = chosen, x = x, y = y, turn = turn })) App.Sound.Play("place");
                return;
            }
            App.Sound.Play("no");
            app.Overlay.Notice(Texts.Reason(VillageRules.NO_ROOM), true);
        }

        // ---------------------------------------------------------------- fingers

        /// <summary>Whether it is in the layout as well as on the screen: what was taken out stays to be seen until the next picture.</summary>
        private bool Laid(int id) => pieces.ContainsKey(id) && Plan.ContainsKey(id) && Village.At(id) != null;

        private int At(Vector2 screen) => Stage.Under(app.Rig, screen, pieces.Where(p => Laid(p.Key)).Select(p => (p.Key, Rules.TileX(Plan[p.Key]), Rules.TileY(Plan[p.Key]), Rules.TurnAt(Plan[p.Key]), p.Value.def, p.Value.body)));

        private void Choose(int id)
        {
            chosen = Laid(id) ? id : 0;
            Mark();
            Lay();
        }

        public bool Press(Vector2 screen)
        {
            if (chosen == 0 || At(screen) != chosen) return false;
            Vector3 g = app.Rig.Ground(screen);
            grip = new Vector3(g.x - x, 0, g.z - y);
            return true;
        }

        public void Drag(Vector2 screen)
        {
            if (chosen == 0) return; // it was taken down in the town meanwhile
            Vector3 p = app.Rig.Ground(screen);
            int edge = Content.rules.gridSize - pieces[chosen].def.size;
            int nx = Mathf.Clamp(Mathf.RoundToInt(p.x - grip.x), 0, edge), ny = Mathf.Clamp(Mathf.RoundToInt(p.z - grip.z), 0, edge);
            if (nx == x && ny == y) return;
            (x, y) = (nx, ny);
            Piece piece = pieces[chosen];
            if (!held) piece.body.Part();
            held = true;
            Vector3 at = Middle(piece.def.size, x, y);
            bool free = Rules.Free(Village, Plan, piece.def, piece.turn, x, y, chosen);
            piece.body.Lift = TownView.InHand;
            piece.body.transform.position = at + Vector3.up * 0.15f;
            piece.body.Sort();
            piece.body.Tint(free ? Color.white : new Color(1f, 0.7f, 0.7f));
            plate.transform.position = at;
            plate.GetComponent<MeshRenderer>().sortingOrder = piece.body.UnderFoot;
            Solids.Colour(plate, free ? new Color(0.4f, 1f, 0.55f, 0.5f) : new Color(1f, 0.25f, 0.2f, 0.6f));
        }

        public void Drop()
        {
            if (!held) // pressed and let go: a tap on what was chosen already
            {
                Choose(0);
                return;
            }
            held = false;
            if (chosen == 0) return;
            pieces[chosen].body.Lift = 0;
            pieces[chosen].body.Tint(Color.white);
            if (app.Try(new PlayerAction { type = "plan", target = slot, building = chosen, x = x, y = y, turn = pieces[chosen].turn })) App.Sound.Play("place");
            Sync();
        }

        public void Tap(Vector2 screen)
        {
            int id = At(screen);
            if (id != 0) App.Sound.Play("tap");
            if (id != chosen) Choose(id);
        }

        public bool Hold(Vector2 screen, float seconds) => false;
    }
}
