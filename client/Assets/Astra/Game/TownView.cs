using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Art;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using Random = UnityEngine.Random;

namespace Astra.Game
{
    /// <summary>
    /// The town as a picture of GameClient.Shown. It never changes the town itself: a finger becomes a
    /// PlayerAction, and whatever Shown says afterwards is drawn.
    /// </summary>
    internal sealed partial class TownView : MonoBehaviour, IPointerUser
    {
        private sealed class Node
        {
            public GameObject root;
            public Body body, scaffold;
            public SpriteRenderer sign;
            public (string type, int level, bool working, int turn, string nation) look;
            /// <summary>A trap that has gone off.</summary>
            public bool sprung;
            public float height, bounce;
            /// <summary>Somebody is at this tree or mine: which visit it is, see Land. And since when it rests, which changes when they come home.</summary>
            public long nth, since;
        }

        /// <summary>A building in the player's hand: a new one, or one that stands already.</summary>
        private sealed class Carry
        {
            public Content.BuildingDef def;
            public int id, x, y, turn;
            /// <summary>The player has turned it: it no longer turns by itself to the nearest side of the town.</summary>
            public bool turned;
            public GameObject ghost, plate, reach;
            public Body body;
        }

        private readonly Dictionary<int, Node> nodes = new();
        private readonly HashSet<int> seen = new();
        private readonly Dictionary<(int, int), Body> walls = new();
        private readonly Dictionary<int, GameObject> wild = new();
        /// <summary>What was being built, and which plots were wild, when the town was taken down: what has become of them since is told when the player is back.</summary>
        private readonly HashSet<int> worked = new(), overgrown = new();
        private readonly Dictionary<(int x, int y), Body> roads = new();
        /// <summary>Where one can walk, and where the workers live.</summary>
        private Hometown home;
        private Folk folk;
        private Camp camp;
        private Country country;
        private Tolls tolls;
        private App app;
        private Carry carry;
        private GameObject mark;
        private Vector3 grip;
        private bool filled;
        private int paved;
        private float nextLook;
        private readonly List<GameObject> glow = new();
        /// <summary>The buildings over which rockets go up just now, the Town Center first.</summary>
        private readonly List<int> rockets = new();
        private float cheersUntil, nextRocket;
        /// <summary>Where the last piece of wall or road was put down, and the way from the one before it: the next one goes on like that.</summary>
        private (int x, int y) last, onward = (1, 0);

        /// <summary>Id of the chosen building, 0 for none.</summary>
        public int Selected { get; private set; }
        /// <summary>Wild land that was tapped, -1 for none.</summary>
        public int Plot { get; private set; } = -1;
        /// <summary>Something on the land that was tapped, 0 for nothing.</summary>
        public int Thing { get; private set; }
        /// <summary>The kind of building being placed, null if none.</summary>
        public Content.BuildingDef Placing => carry != null && carry.id == 0 ? carry.def : null;
        /// <summary>The choice or the thing in hand changed.</summary>
        public event Action Handled;

        private GameClient Client => app.Client;

        public static TownView Make(App app)
        {
            TownView v = new GameObject("Town").AddComponent<TownView>();
            v.app = app;
            v.Settle();
            return v;
        }

        private void Settle()
        {
            folk = Folk.Make(app, transform);
            camp = Camp.Make(app, transform);
            country = Country.Make(app, transform);
            tolls = Tolls.Make(app, transform);
        }

        /// <summary>The player goes to another world. Nothing of the town is kept but what the player should still hear of; the next Sync builds it again.</summary>
        public void TakeDown()
        {
            DropCarry();
            Select(0);
            if (nodes.Count == 0) return;
            foreach ((int id, Node n) in nodes)
            {
                if (n.look.working) worked.Add(id);
                Destroy(n.root);
            }
            foreach ((int plot, GameObject o) in wild)
            {
                overgrown.Add(plot);
                Destroy(o);
            }
            foreach (MonoBehaviour part in new MonoBehaviour[] { folk, camp, country, tolls }) Destroy(part.gameObject);
            nodes.Clear();
            wild.Clear();
            walls.Clear();
            roads.Clear();
            rockets.Clear();
            cheersUntil = 0;
            Settle();
        }

        public Village.Building SelectedBuilding => Selected == 0 ? null : Client.Shown.At(Selected);
        public Village.Thing SelectedThing => Thing == 0 ? null : Client.Shown.Lying(Thing);
        public Country Country => country;
        public Folk People => folk;
        /// <summary>One tap is enough for all gold, wherever it lies: the toll first, then what the Caravans have brought.</summary>
        public void CollectToll()
        {
            if (tolls.Collect(0)) Others("gold", 0, 0);
        }

        // ---------------------------------------------------------------- drawing what is

        public void Sync()
        {
            Village v = Client.Shown;
            seen.Clear();
            walls.Clear();
            roads.Clear();
            foreach (Village.Building b in v.buildings)
            {
                seen.Add(b.id);
                Content.BuildingDef def = Client.Content.Building(b.type);
                bool road = def.Is(Land.ROAD);
                (string, int, bool, int, string) look = (b.type, road ? v.paved : Nations.Look(def, b.level), b.job != null, b.turn, v.nation);
                bool known = nodes.TryGetValue(b.id, out Node n);
                if (!known || n.look != look || n.sprung != b.sprung)
                {
                    bool grown = (known ? n.look.working : worked.Contains(b.id)) && b.job == null && filled;
                    worked.Remove(b.id);
                    Vector3 held = known ? n.root.transform.position : Vector3.zero;
                    if (known) Destroy(n.root);
                    nodes[b.id] = n = Build(b, def, look);
                    if (carry != null && carry.id == b.id) // it changed while in the player's hand
                    {
                        carry.ghost = n.root;
                        carry.body = n.body;
                        n.root.transform.position = held;
                        Sort(n, InHand);
                    }
                    if (grown)
                    {
                        n.bounce = 1;
                        Finished(n.root.transform.position, def.size, "building/" + b.type);
                        app.Overlay.Rise(n.root.transform.position + Vector3.up * n.height, Texts.Get("town.level", b.level), Kit.Gold, 26);
                    }
                }
                if (Client.Content.Thing(b.type) is { } kind)
                {
                    if (filled && n.nth > 0 && n.since != b.since) Gathered(b, n, kind);
                    (n.nth, n.since) = (b.errand == null ? 0 : Client.Rules.land.Nth(v, kind, b.errand), b.since);
                }
                if (carry != null && carry.id == b.id) continue;
                n.root.transform.localPosition = Centre(b.type, b.x, b.y);
                Sort(n, 0);
                if (road) roads[(b.x, b.y)] = n.body;
                if (def.Is("wall")) Body.Enter(walls, def, b.turn, b.x, b.y, n.body);
            }
            Body.JoinAll(walls);
            Body.JoinRoads(roads);
            if (filled && v.paved > paved)
            {
                Finished(tolls.Middle, 2, "building/" + Land.ROAD);
                app.Overlay.Rise(tolls.Middle + Vector3.up * 2.5f, Texts.Get("road.paved", v.paved), Kit.Gold, 26);
            }
            paved = v.paved;
            home = new Hometown(Client.Content, v.nation, v.buildings.Select(b => (b.type, b.level, b.x, b.y, b.turn)), Client.Content.rules.margin);
            SyncLand(v);
            country.Sync();
            tolls.Sync();
            folk.Sync(home);
            camp.Sync();
            List<int> gone = null;
            foreach (int id in nodes.Keys)
                if (!seen.Contains(id)) (gone ??= new List<int>()).Add(id);
            if (gone != null)
                foreach (int id in gone)
                {
                    Destroy(nodes[id].root);
                    nodes.Remove(id);
                }
            if ((Selected != 0 && !nodes.ContainsKey(Selected)) || (Thing != 0 && v.Lying(Thing) == null)) Select(0);
            else Mark();
            if (carry != null && carry.id != 0 && !nodes.ContainsKey(carry.id)) DropCarry();
            filled = true;
        }

        /// <summary>What a citizen brings home from a Fruit Tree or a Gold Mine rises over it, as it does everywhere on the land.</summary>
        private void Gathered(Village.Building b, Node n, Content.ThingDef kind)
        {
            Vector3 at = n.root.transform.position;
            App.Sound.Play("claim");
            app.Effects.Fountain(kind.pays == "gold" ? "coin" : "fruit", at + Vector3.up, 6);
            app.Overlay.Rise(at + Vector3.up * n.height, "+" + Texts.Amounts(Client.Content, country.Found(kind, n.nth, false, b)), Kit.Gold, 24);
        }

        /// <summary>It shines, and is heard as what it is and as something finished.</summary>
        private void Finished(Vector3 at, float size, string what)
        {
            app.Effects.Shine(at, size);
            App.Sound.Play(Pictures.Book.Tap(what));
            App.Sound.Play("done");
        }

        /// <summary>
        /// A new age, or a nation: everybody cheers for a few seconds, and for a new age rockets go up over the Town Center and over all houses.
        /// The music keeps silent meanwhile.
        /// </summary>
        public void Celebrate(bool age)
        {
            const float Cheers = 6;
            cheersUntil = Time.time + Cheers;
            folk.Cheer(Cheers);
            App.Sound.Hush(age ? 9 : 6);
            App.Sound.Play(age ? "age" : "level");
            App.Sound.Play("cheer");
            if (!age) return;
            App.Sound.Play("fireworks");
            app.Rig.LookAt(tolls.Middle, app.Rig.Size);
            rockets.Clear();
            foreach (Village.Building b in Client.Shown.buildings)
                if (Client.Content.Building(b.type).category == "core") rockets.Insert(0, b.id);
                else if (b.type == "house") rockets.Add(b.id);
        }

        /// <summary>Nothing else is asked of the player meanwhile.</summary>
        public bool Celebrates => cheersUntil > 0;

        private void Fire()
        {
            if (cheersUntil == 0) return;
            if (Time.time > cheersUntil)
            {
                cheersUntil = 0;
                rockets.Clear();
                app.Look();
                return;
            }
            if (Time.time < nextRocket || rockets.Count == 0) return;
            nextRocket = Time.time + Random.Range(0.12f, 0.35f);
            int over = rockets[Random.value < 0.4f ? 0 : Random.Range(0, rockets.Count)];
            app.Effects.Firework(PlaceOf(over) + new Vector3(Random.Range(-2.5f, 2.5f), Random.Range(3f, 6.5f), Random.Range(-2.5f, 2.5f)));
        }

        /// <summary>Land that is not the player's yet is dark and overgrown.</summary>
        private void SyncLand(Village v)
        {
            int across = Client.Rules.PlotsAcross(), size = Client.Content.rules.plotSize, margin = Client.Content.rules.margin;
            for (int plot = 0; plot < across * across; plot++)
            {
                bool own = v.land.Contains(plot);
                if (!own) home.Close(margin + plot % across * size, margin + plot / across * size, size);
                bool was = wild.Remove(plot, out GameObject o);
                if (own)
                {
                    if (!(overgrown.Remove(plot) | was)) continue;
                    if (was) Destroy(o);
                    if (Plot == plot) Plot = -1;
                    if (!filled) continue;
                    Finished(PlotMiddle(plot), 3, "thing/tree");
                    app.Overlay.Rise(PlotMiddle(plot), Texts.Get("land.done"), Kit.Gold, 26);
                    continue;
                }
                wild[plot] = was ? o : Stage.Overgrown(transform, plot, PlotMiddle(plot), Client.Content.rules.plotSize);
            }
        }

        public Vector3 PlotMiddle(int plot)
        {
            int across = Client.Rules.PlotsAcross(), size = Client.Content.rules.plotSize, margin = Client.Content.rules.margin;
            return new Vector3(margin + (plot % across + 0.5f) * size, 0, margin + (plot / across + 0.5f) * size);
        }

        public void SelectPlot(int plot)
        {
            (Plot, Selected, Thing) = (plot, 0, 0);
            Mark();
            Handled?.Invoke();
        }

        public void SelectThing(int id)
        {
            (Plot, Selected, Thing) = (-1, 0, id);
            Mark();
            Handled?.Invoke();
        }

        /// <summary>Goes to a chest that lies on the land, and opens it.</summary>
        public void OpenChest(int thing)
        {
            app.Rig.LookAt(country.At(thing).position, 7);
            country.Work(thing);
        }

        /// <summary>Looks at the nearest animal, find or tree that nobody works on, and chooses it. Groups of things, or one kind of them.</summary>
        public void ShowThing(params string[] groups)
        {
            Village.Thing best = null;
            float nearest = float.MaxValue;
            foreach (Village.Thing t in Client.Shown.things)
            {
                float off = (new Vector3(t.x, 0, t.y) - app.Rig.Focus).sqrMagnitude;
                if (t.errand == null && (groups.Contains(t.kind) || groups.Contains(Client.Content.Thing(t.kind).group)) && off < nearest) (best, nearest) = (t, off);
            }
            if (best == null)
            {
                app.Overlay.Notice(Texts.Get("thing.none"));
                return;
            }
            app.Rig.LookAt(country.At(best.id).position, 8);
            SelectThing(best.id);
        }

        private Node Build(Village.Building b, Content.BuildingDef def, (string type, int level, bool working, int turn, string nation) look)
        {
            Node n = new() { look = look, sprung = b.sprung, root = new GameObject(b.type) };
            n.root.transform.SetParent(transform, false);
            (n.body, n.scaffold) = look.working ? Nations.PutWorks(look.nation, def, look.level, b.level == 0, look.turn, n.root.transform, Vector3.zero)
                : (Nations.PutBuilding(look.nation, def, look.level, look.turn, n.root.transform, Vector3.zero), null);
            n.height = n.body.Height;
            if (b.sprung) n.body.Spring();
            string made = b.type == Voyages.DOCK ? "voyage" : b.type == VillageRules.BLACKSMITH ? "anvil" : b.type == Growth.MANUFACTORY ? Client.Content.manufactory.materials[0].id : Client.Content.EventBuilding(b.type) != null ? Loot.Given(Client.Content, Client.Rules.Era(Client.Shown), b.type) : Client.Rules.wonders.Gives(def) ? Loot.Gift(def) : def.At(Math.Max(1, look.level)).produces;
            if (made.Length > 0)
            {
                n.sign = Pictures.Put(Pictures.Sign("sign/" + made), n.root.transform, Body.Above);
                n.sign.gameObject.SetActive(false);
            }
            return n;
        }

        /// <summary>Added to the drawing order of what is in the player's hand.</summary>
        internal const int InHand = 9000;

        private static void Sort(Node n, int lift)
        {
            n.body.Lift = lift;
            n.body.Sort();
            if (n.scaffold == null) return;
            n.scaffold.Lift = lift + (Yard.Of(n.look.type) == null ? 2 : Camp.AroundYard);
            n.scaffold.Sort();
        }

        private Vector3 Centre(string type, int x, int y)
        {
            float half = Client.Content.Building(type).size / 2f;
            return new Vector3(x + half, 0, y + half);
        }

        public Vector3 PlaceOf(int id) => nodes.TryGetValue(id, out Node n) ? n.root.transform.position : Stage.Middle;

        private void Update()
        {
            if (Client?.Shown == null) return;
            Fire();
            long now = Client.Now;
            bool look = Time.unscaledTime >= nextLook; // adding up everything the town has grown into, for every producer, is not for every frame
            if (look) nextLook = Time.unscaledTime + 0.3f;
            foreach (Village.Clearing clearing in Client.Shown.clearings) app.Overlay.Label(PlotMiddle(clearing.plot), Texts.Time(clearing.endsAt - now), Kit.Ink);
            foreach (Village.Building b in Client.Shown.buildings)
            {
                if (!nodes.TryGetValue(b.id, out Node n)) continue;
                Vector3 top = n.root.transform.position + Vector3.up * (n.height + 0.35f);
                if (b.job != null) app.Overlay.Label(top, Texts.Time(b.job.endsAt - now), Kit.Ink);
                if (b.errand != null) app.Overlay.Label(top, Texts.Time(b.errand.endsAt - now), Kit.Ink);
                if (b.type == VillageRules.BLACKSMITH && b.job == null && b.level is > 0 and < 10) app.Effects.Smoulder(n.root.transform.position + Vector3.up * (n.height - 0.1f)); // later ones have no chimney
                if (look && b.level > 0 && Client.Content.Thing(b.type) != null) n.body.Ripen(b.errand == null && Client.Rules.land.RipeAt(Client.Shown, b) <= now);
                if (n.bounce > 0)
                {
                    n.bounce = Mathf.Max(0, n.bounce - Time.deltaTime * 2.2f);
                    n.body.transform.localScale = Vector3.one * (1 + Mathf.Sin(n.bounce * Mathf.PI) * 0.16f);
                }
                if (n.sign == null) continue;
                if (look && b.type == Voyages.DOCK)
                {
                    string landed = app.Trade.Landed();
                    n.sign.gameObject.SetActive(landed != null);
                    if (landed != null) n.sign.sprite = Pictures.Sign(landed);
                }
                else if (look && b.type == Growth.MANUFACTORY)
                {
                    string made = Client.Rules.manufactory.Ready(Client.Shown, now);
                    n.sign.gameObject.SetActive(made.Length > 0);
                    if (made.Length > 0) n.sign.sprite = Pictures.Sign("sign/" + made);
                }
                else if (look && b.type == VillageRules.BLACKSMITH) n.sign.gameObject.SetActive(Client.Rules.Studied(Client.Shown, now));
                else if (look && Client.Content.EventBuilding(b.type) != null) n.sign.gameObject.SetActive(Client.Rules.eventBuildings.ReadyAt(b) <= now);
                else if (look && Client.Rules.wonders.Gives(Client.Content.Building(b.type))) n.sign.gameObject.SetActive(Gift(b));
                else if (look)
                {
                    bool ready = RipeIn(Client, b) <= 0;
                    if (n.sign.gameObject.activeSelf != ready) n.sign.gameObject.SetActive(ready);
                }
                if (n.sign.gameObject.activeSelf) n.sign.transform.localPosition = Vector3.up * (n.height + 0.55f + Mathf.Sin(Time.time * 3 + b.id) * 0.1f);
            }
        }

        // ---------------------------------------------------------------- choosing

        public void Select(int id)
        {
            Alone();
            (Selected, Plot, Thing) = (id, -1, 0);
            Mark();
            Handled?.Invoke();
        }

        /// <summary>The buildings of which one looks through all, one after the other. The same is true of traps, whatever their kind.</summary>
        private static readonly HashSet<string> Looked = new()
        {
            "farm", "caravan", "oilwell", "mill", "market", "tower", "garrison", "ballistatower", "bunker", "stables", "snipertower", "catapult", "airdefense", "redoubt",
        };

        /// <summary>The next one of the same kind, and after the last one the first again. Null if there is no other, or if nobody looks through this kind.</summary>
        public Village.Building After(Village.Building b)
        {
            bool trap = Client.Content.Building(b.type).Is("trap");
            if (!trap && !Looked.Contains(b.type)) return null;
            List<Village.Building> same = Client.Shown.buildings.FindAll(o => trap ? Client.Content.Building(o.type).Is("trap") : o.type == b.type);
            return same.Count < 2 ? null : same[(same.FindIndex(o => o.id == b.id) + 1) % same.Count];
        }

        /// <summary>Chooses a building and brings it into the middle of the screen.</summary>
        public void GoTo(Village.Building b)
        {
            Select(b.id);
            float half = Client.Content.Building(b.type).size / 2f;
            app.Rig.LookAt(new Vector3(b.x + half, 0, b.y + half), app.Rig.Size);
        }

        /// <summary>A plate under the chosen building, and its reach if it is a defence.</summary>
        private void Mark()
        {
            if (mark != null) Destroy(mark);
            ShowGlow();
            if (Thing != 0 && carry == null)
            {
                mark = Marks.Ring(country.At(Thing), Vector3.zero, 0.62f, new Color(1f, 0.9f, 0.45f, 0.9f));
                return;
            }
            if (Plot >= 0 && carry == null)
            {
                mark = Marks.Plate(transform, PlotMiddle(Plot), Client.Content.rules.plotSize, new Color(1f, 0.9f, 0.45f, 0.3f));
                return;
            }
            Village.Building b = SelectedBuilding;
            if (b == null || carry != null || MarkTogether()) return;
            Content.BuildingDef def = Client.Content.Building(b.type);
            mark = new GameObject("Mark");
            mark.transform.SetParent(transform, false);
            Vector3 at = Centre(b.type, b.x, b.y);
            Marks.Plate(mark.transform, at, def.size + 0.15f, new Color(1f, 0.9f, 0.45f, 0.45f));
            AddReach(mark.transform, at, def, def.At(Math.Max(1, b.level)));
        }

        /// <summary>While a road or the Town Center is chosen, or a road is in the hand, everything shines that is joined to the Town Center: the roads, and the buildings that make them busier.</summary>
        private void ShowGlow()
        {
            foreach (GameObject o in glow) Destroy(o);
            glow.Clear();
            Content.BuildingDef about = carry != null ? carry.def : SelectedBuilding == null ? null : Client.Content.Building(SelectedBuilding.type);
            if (about == null || !about.Is(Land.ROAD) && (carry != null || about.category != "core")) return;
            int grid = Client.Content.rules.gridSize;
            Land.Paths joined = Client.Rules.land.Network(Client.Shown);
            foreach (Village.Building b in Client.Shown.buildings)
            {
                Content.BuildingDef def = Client.Content.Building(b.type);
                if (def.category == "core" || joined.buildings.Contains(b.id)) glow.Add(Marks.Plate(transform, Centre(b.type, b.x, b.y), def.size + 0.1f, new Color(1f, 0.86f, 0.4f, 0.4f)));
            }
            foreach (int tile in joined.roads)
            {
                SpriteRenderer r = Pictures.Put(Pictures.Of(Pictures.Book.Of("scene/glow", 1).body), transform, Body.Road + 200);
                r.transform.localPosition = new Vector3(tile % grid + 0.5f, 0, tile / grid + 0.5f);
                glow.Add(r.gameObject);
            }
        }

        private void AddReach(Transform parent, Vector3 at, Content.BuildingDef def, Content.BuildingLevel level)
        {
            if (level.range > 0) Marks.Ring(parent, at, app.TownWindows.Reach(def, level) / 1000f, new Color(1f, 0.95f, 0.75f));
            if (level.minRange > 0) Marks.Ring(parent, at, level.minRange / 1000f, new Color(1f, 0.55f, 0.45f));
            foreach (int tiles in def.gives.Select(g => g.near).Where(n => n > 0).Distinct()) Marks.Ring(parent, at, tiles, new Color(0.6f, 1f, 0.7f)); // a wonder helps what touches this circle
            foreach (int reach in new[] { def.stallReach, def.tendReach }.Where(r => r > 0)) Marks.Ring(parent, at, reach / 1000f, new Color(1f, 0.95f, 0.75f)); // and this is how far it has a hand in a battle
        }

        /// <summary>Whether somebody can walk there in a straight line without going through a wall or a house.</summary>
        internal bool Open(Vector3 from, Vector3 to) => home.Open(from, to);

        /// <summary>The building whose sign lies under the finger, 0 for none. The sign floats above the roof, and whoever wants what it tells of taps on it and not on the house.</summary>
        private int Signed(Vector2 screen)
        {
            const float Finger = 1.4f; // a little more than what is seen
            (int id, float away) best = (0, float.MaxValue);
            foreach (Village.Building b in Client.Shown.buildings)
            {
                if (!nodes.TryGetValue(b.id, out Node n) || n.sign == null || n.sign.sprite == null || !n.sign.gameObject.activeInHierarchy) continue;
                Vector3 half = n.sign.sprite.bounds.extents;
                float away = app.Rig.Beside(n.sign.bounds.center, screen).magnitude;
                if (away <= Finger * Mathf.Max(half.x, half.y) * n.sign.transform.lossyScale.x && away < best.away) best = (b.id, away);
            }
            return best.id;
        }

        private int At(Vector2 screen) => Stage.Under(app.Rig, screen, Client.Shown.buildings.Where(b => nodes.ContainsKey(b.id))
            .Select(b => (b.id, b.x, b.y, b.turn, Client.Content.Building(b.type), nodes[b.id].body)));

        // ---------------------------------------------------------------- the hand

        public void BeginPlacing(string type)
        {
            DropCarry();
            Content.BuildingDef def = Client.Content.Building(type);
            TakeNew(def, app.Rig.Focus);
        }

        private void TakeNew(Content.BuildingDef def, Vector3 near)
        {
            (int x, int y, bool found) = Stage.Nearest(def.size, near, (a, b) => Client.Rules.Free(Client.Shown, def, Outward(def, a, b), a, b, 0));
            Take(def, 0, x, y, Outward(def, x, y));
            Vector3 at = Centre(def.id, carry.x, carry.y);
            Vector2 seen = app.Rig.ToScreen(at);
            if (seen.x < Screen.width * 0.12f || seen.x > Screen.width * 0.88f || seen.y < Screen.height * 0.3f || seen.y > Screen.height * 0.88f) app.Rig.LookAt(at, app.Rig.Size); // it would lie under the buttons, or out of sight
            if (!found) app.Overlay.Notice(Texts.Get("land.full"), true);
        }

        /// <summary>What can be turned shows its outer side to the nearest edge of the town, until the player thinks better of it.</summary>
        internal static int Outward(Content.BuildingDef def, int x, int y)
        {
            if (!def.turns) return 0;
            float right = x + def.size / 2f - Stage.Middle.x, up = y + def.size / 2f - Stage.Middle.z;
            return Mathf.Abs(right) > Mathf.Abs(up) ? right > 0 ? 1 : 3 : up > 0 ? 2 : 0;
        }

        private void Take(Content.BuildingDef def, int id, int x, int y, int turn)
        {
            carry = new Carry { def = def, id = id, x = x, y = y, turn = turn, turned = id != 0 };
            Vector3 at = Centre(def.id, x, y);
            if (id == 0)
            {
                (Selected, Plot, Thing) = (0, -1, 0);
                carry.body = Nations.PutBuilding(Client.Shown.nation, def, def.Is(Land.ROAD) ? Client.Shown.paved : 1, turn, transform, at);
                carry.body.Lift = InHand;
                carry.ghost = carry.body.gameObject;
            }
            else
            {
                carry.ghost = nodes[id].root;
                carry.body = nodes[id].body;
                carry.body.Part();
                Sort(nodes[id], InHand);
            }
            carry.plate = Marks.Plate(transform, at, def.size + 0.3f, Color.green);
            carry.reach = new GameObject("Reach");
            carry.reach.transform.SetParent(transform, false);
            AddReach(carry.reach.transform, Vector3.zero, def, def.At(Math.Max(1, Client.Shown.At(id)?.level ?? 1)));
            Mark();
            Shift(x, y);
            Handled?.Invoke();
        }

        private void Shift(int x, int y)
        {
            int edge = Client.Content.rules.gridSize - carry.def.size;
            carry.x = Mathf.Clamp(x, 0, edge);
            carry.y = Mathf.Clamp(y, 0, edge);
            Vector3 at = Centre(carry.def.id, carry.x, carry.y);
            carry.ghost.transform.position = at + Vector3.up * 0.15f;
            if (!carry.turned && Outward(carry.def, carry.x, carry.y) != carry.turn) Face(Outward(carry.def, carry.x, carry.y));
            carry.body.Sort();
            carry.plate.transform.position = carry.reach.transform.position = at;
            Fit(carry.plate, carry.body, Client.Rules.Free(Client.Shown, carry.def, carry.turn, carry.x, carry.y, carry.id));
        }

        /// <summary>Turns what is in the hand, before the player's eyes only.</summary>
        private void Face(int turn)
        {
            carry.turn = turn;
            Nations.Turn(carry.body, Client.Shown.nation, carry.def, Math.Max(1, Client.Shown.At(carry.id)?.level ?? 1), turn);
        }

        /// <summary>To the next side: what is in the hand, or what stands and is chosen, if there is room for it like that.</summary>
        public void Rotate()
        {
            if (carry != null)
            {
                carry.turned = true;
                Face((carry.turn + 1) % 4);
                Shift(carry.x, carry.y);
                App.Sound.Play("tap");
                return;
            }
            if (Several)
            {
                TurnTogether();
                return;
            }
            Village.Building b = SelectedBuilding;
            if (b == null) return;
            Content.BuildingDef def = Client.Content.Building(b.type);
            for (int i = 1; i < 4; i++)
            {
                int turn = (b.turn + i) % 4;
                if (!Client.Rules.Free(Client.Shown, def, turn, b.x, b.y, b.id)) continue;
                if (app.Try(new PlayerAction { type = "move", building = b.id, x = b.x, y = b.y, turn = turn })) App.Sound.Play("place");
                return;
            }
            App.Sound.Play("no");
            app.Overlay.Notice(Texts.Reason(VillageRules.NO_ROOM), true);
        }

        /// <summary>Puts the new building down where it is. Walls and roads go on with the next piece, the same way as before.</summary>
        public void ConfirmPlacing()
        {
            if (Placing == null) return;
            Carry c = carry;
            if (!Client.Rules.Ground(Client.Shown, c.def.size, c.x, c.y))
            {
                App.Sound.Play("no");
                app.Overlay.Notice(Texts.Get("land.wild"), true);
                return;
            }
            app.Try(new PlayerAction { type = "place", target = c.def.id, x = c.x, y = c.y, turn = c.turn }, () =>
            {
                App.Sound.Play("place");
                DropCarry();
                bool road = c.def.Is(Land.ROAD);
                (int x, int y) way = (c.x - last.x, c.y - last.y);
                if (Math.Abs(way.x) + Math.Abs(way.y) == 1) onward = way;
                last = (c.x, c.y);
                if (!(road || c.def.Is("wall")) || !CanHaveMore(c.def)) return;
                TakeNew(c.def, new Vector3(c.x + 0.5f + onward.x * c.def.size, 0, c.y + 0.5f + onward.y * c.def.size) + new Vector3(c.def.size - 1, 0, c.def.size - 1) / 2);
            });
        }

        private bool CanHaveMore(Content.BuildingDef def)
        {
            int owned = 0;
            foreach (Village.Building b in Client.Shown.buildings)
                if (b.type == def.id) owned++;
            return owned < Client.Rules.Allowed(Client.Shown, def);
        }

        public void DropCarry()
        {
            if (carry == null) return;
            Carry c = carry;
            carry = null;
            Destroy(c.plate);
            Destroy(c.reach);
            if (c.id == 0) Destroy(c.ghost);
            else if (Client.Shown.At(c.id) is Village.Building b && nodes.TryGetValue(c.id, out Node n))
            {
                n.root.transform.position = Centre(b.type, b.x, b.y);
                n.body.Tint(Color.white);
                if (c.turn != b.turn) Nations.Turn(n.body, Client.Shown.nation, c.def, Math.Max(1, b.level), b.turn);
                Sort(n, 0);
                if (c.def.Is("wall"))
                {
                    Body.Enter(walls, c.def, b.turn, b.x, b.y, n.body);
                    Body.JoinAll(walls);
                }
            }
            Mark();
            Handled?.Invoke();
        }

        // ---------------------------------------------------------------- fingers

        public bool Press(Vector2 screen)
        {
            if (carry == null)
            {
                if (SelectedBuilding is not { } b || !Chosen(At(screen))) return false;
                Vector3 g = app.Rig.Ground(screen);
                grip = new Vector3(g.x - b.x, 0, g.z - b.y);
                return true; // it is taken up by the first real move, see Drag
            }
            Vector3 p = app.Rig.Ground(screen);
            float reach = Mathf.Max(1f, carry.def.size / 2f + 0.5f);
            Vector3 middle = Centre(carry.def.id, carry.x, carry.y);
            if (Mathf.Abs(p.x - middle.x) > reach || Mathf.Abs(p.z - middle.z) > reach) return false;
            grip = new Vector3(p.x - carry.x, 0, p.z - carry.y);
            return true;
        }

        public void Drag(Vector2 screen)
        {
            Vector3 p = app.Rig.Ground(screen);
            int x = Mathf.RoundToInt(p.x - grip.x), y = Mathf.RoundToInt(p.z - grip.z);
            if (Several)
            {
                Push(x, y);
                return;
            }
            if (carry == null)
            {
                Village.Building b = SelectedBuilding;
                if (b == null || !nodes.ContainsKey(b.id) || (x == b.x && y == b.y)) return;
                Take(Client.Content.Building(b.type), b.id, b.x, b.y, b.turn);
            }
            if (x != carry.x || y != carry.y) Shift(x, y);
        }

        public void Drop()
        {
            if (push != null)
            {
                PutDown();
                return;
            }
            if (carry == null)
            {
                Village.Building b = SelectedBuilding; // pressed and let go: a tap on what was chosen already
                if (b != null && !Collect(b) && !TappedAgain()) Select(0);
                return;
            }
            if (carry.id == 0) return; // stays in hand until it is confirmed
            Carry c = carry;
            Village.Building standing = Client.Shown.At(c.id);
            if (standing != null && (standing.x != c.x || standing.y != c.y) &&
                app.Try(new PlayerAction { type = "move", building = c.id, x = c.x, y = c.y, turn = c.turn })) App.Sound.Play("place");
            DropCarry();
        }

        public void Tap(Vector2 screen)
        {
            if (carry != null)
            {
                Vector3 p = app.Rig.Ground(screen);
                Shift(Mathf.FloorToInt(p.x - (carry.def.size - 1) / 2f), Mathf.FloorToInt(p.z - (carry.def.size - 1) / 2f));
                return;
            }
            int id = Signed(screen), thing = 0;
            if (id == 0) thing = country.Under(screen, (id = At(screen)) == 0 ? int.MinValue : nodes[id].body.UnderFoot);
            if (thing != 0)
            {
                Village.Thing t = Client.Shown.Lying(thing);
                if (t == null) return; // taken by the finger before this one: its picture goes with the next frame
                if (t.brings.Length == 0) App.Sound.Play(Land.Hunted(Client.Content.Thing(t.kind)) ? "animal" : Pictures.Book.Tap("thing/" + ArtBook.Kind(t.kind)));
                if (Thing == thing || t.brings.Length > 0) country.Work(thing); // a chest is opened at once: it takes nobody and no time
                else SelectThing(thing);
                return;
            }
            if (id != 0 && Collect(Client.Shown.At(id))) return;
            Vector3 ground = app.Rig.Ground(screen);
            int plot = id != 0 ? -1 : Client.Rules.PlotAt(Mathf.FloorToInt(ground.x), Mathf.FloorToInt(ground.z));
            bool land = plot >= 0 && plot != Plot && !Client.Shown.land.Contains(plot);
            if (id != 0) App.Sound.Play(Pictures.Book.Tap("building/" + Client.Shown.At(id).type));
            else if (land) App.Sound.Play("tap");
            else folk.Greet(screen);
            if (land) SelectPlot(plot);
            else Select(id);
        }

        public bool Hold(Vector2 screen, float seconds) => false;

        /// <summary>Sends a citizen to a Fruit Tree or a Gold Mine.</summary>
        public void Gather(int id)
        {
            if (Client.Shown.At(id) == null) return; // gone since the button was drawn
            string sound = Client.Content.Thing(Client.Shown.At(id).type).pays == "gold" ? "dig" : "gather";
            app.Try(new PlayerAction { type = "work", building = id }, () => App.Sound.Play(sound));
        }

        /// <summary>What the building of an event has ready.</summary>
        public void Fetch(int id) => app.Bring(new PlayerAction { type = "collect", building = id });

        /// <summary>Whether a wonder has its gift ready.</summary>
        internal bool Gift(Village.Building b) => Client.Rules.wonders.Stands(Client.Shown, b) && b.job == null && Client.Rules.wonders.ReadyAt(Client.Shown, b) <= Client.Now;

        /// <summary>The gift of a wonder. Whether there is peace only counts for what is shown at once: the server looks for itself.</summary>
        public void Unwrap(int id)
        {
            string wonder = Client.Shown.At(id)?.type;
            if (wonder == null) return;
            app.Bring(new PlayerAction { type = "gift", building = id, count = Client.Peace ? 2 : 1 }, null, () =>
            {
                if (Client.Shown.cargo.Count > 0) app.Received(Client.Shown.cargo);
                else
                {
                    App.Sound.Play("claim");
                    app.Overlay.Notice(Texts.Get("gift." + wonder));
                }
            });
        }

        /// <summary>A producer is ready after so long at the latest, if more than so much is there.</summary>
        internal const long RipeMs = 600_000, Handful = 5;

        /// <summary>
        /// How long until a building shows its sign and a tap collects: once a tenth of what it holds is there, or after ten minutes. Until then a tap only chooses
        /// it. 0 or less if it is ready.
        /// </summary>
        internal static long RipeIn(GameClient client, Village.Building b)
        {
            Content.BuildingDef def = client.Content.Building(b.type);
            Content.BuildingLevel level = def.At(Math.Max(1, b.level));
            long waiting = client.Rules.Waiting(client.Shown, b, client.Now), rate = client.Rules.Rate(client.Shown, level, b);
            if (b.level == 0 || b.job != null || level.produces.Length == 0 || rate <= 0) return long.MaxValue;
            long Until(long amount) => amount <= waiting ? 0 : (amount - waiting) * 3_600_000 / rate + 1;
            long tenth = Until((client.Rules.Holds(client.Shown, def, b.level) + 9) / 10);
            return Math.Min(tenth, Math.Max(b.since + RipeMs - client.Now, Until(Handful + 1)));
        }

        private bool Collect(Village.Building b)
        {
            if (Client.Content.EventBuilding(b.type) != null)
            {
                if (Client.Rules.eventBuildings.ReadyAt(b) > Client.Now) return false;
                Fetch(b.id);
                return true;
            }
            if (Client.Rules.wonders.Gives(Client.Content.Building(b.type)))
            {
                if (!Gift(b)) return false;
                Unwrap(b.id);
                return true;
            }
            if (b.type == Voyages.DOCK && app.Trade.Landed() != null)
            {
                app.Trade.Dock();
                return true;
            }
            if (b.type == VillageRules.BLACKSMITH && Client.Rules.Studied(Client.Shown, Client.Now))
            {
                app.TownWindows.ClaimStudy();
                return true;
            }
            if (b.type == Growth.MANUFACTORY)
            {
                if (Client.Rules.manufactory.Ready(Client.Shown, Client.Now).Length == 0) return false;
                Bag there = new Bag().With(Client.Shown.resources);
                if (!app.Try(new PlayerAction { type = "collect", building = b.id })) return true;
                App.Sound.Play("collect-gold");
                app.Effects.Fountain("scrap", PlaceOf(b.id) + Vector3.up, 5);
                long made = Client.Content.manufactory.materials.Sum(m => Client.Shown.Amount(m.id) - there.Or(m.id, 0));
                app.Overlay.Rise(PlaceOf(b.id) + Vector3.up * 1.5f, "+" + Texts.Number(made), Kit.Gold, 26);
                return true;
            }
            if (Client.Content.Building(b.type).category == "core" && tolls.Ready)
            {
                CollectToll();
                return true;
            }
            if (Client.Content.Thing(b.type) != null)
            {
                if (b.level == 0 || b.errand != null || Client.Rules.land.RipeAt(Client.Shown, b) > Client.Now) return false;
                Gather(b.id);
                return true;
            }
            if (RipeIn(Client, b) > 0) return false;
            Content.BuildingLevel level = Client.Content.Building(b.type).At(b.level);
            if (!Harvest(b.id, 0)) return true;
            string like = Client.Content.resources.Exists(r => r.id == level.produces) ? level.produces : "gold"; // fragments and parts clink, too
            App.Sound.Play("collect-" + like);
            int turn = Others(level.produces, b.id, 0);
            if (level.produces == "gold") tolls.Collect(turn + 1);
            return true;
        }

        /// <summary>One tap is enough for all that bring the same. How many came in after the one that was tapped.</summary>
        private int Others(string brings, int but, int turn)
        {
            foreach (int id in Client.Shown.buildings.FindAll(o => o.id != but && o.level > 0 && Client.Content.Building(o.type).At(o.level).produces == brings).ConvertAll(o => o.id))
                if (Client.Rules.Waiting(Client.Shown, Client.Shown.At(id), Client.Now) > 0 && !Harvest(id, ++turn)) break;
            return turn;
        }

        /// <summary>A number that is higher than others get, thanks to a law, a councilor or whatever else helps.</summary>
        private static readonly Color Better = new(0.62f, 1f, 0.6f);

        /// <summary>Brings in what a building has ready. False if the store has no room for any of it, which is said only for the one that was tapped.</summary>
        private bool Harvest(int id, int turn)
        {
            Village.Building b = Client.Shown.At(id);
            Content.BuildingLevel level = Client.Content.Building(b.type).At(Math.Max(1, b.level));
            long waiting = Client.Rules.Waiting(Client.Shown, b, Client.Now), before = Client.Shown.Amount(level.produces);
            PlayerAction a = new() { type = "collect", building = id };
            if (turn == 0 ? !app.Try(a) : Client.Do(a) != VillageRules.OK) return false;
            app.Effects.Fountain(Effects.Bit(level.produces), PlaceOf(id) + Vector3.up, 3 + (int)Math.Min(6, 6 * waiting / Math.Max(1, level.holds)));
            bool more = Client.Rules.Rate(Client.Shown, level, b) > level.ratePerHour;
            app.Overlay.Rise(PlaceOf(id) + Vector3.up * 1.5f, "+" + Texts.Number(Client.Shown.Amount(level.produces) - before), more ? Better : Kit.Ink, 26, turn * 0.1f);
            return true;
        }
    }
}
