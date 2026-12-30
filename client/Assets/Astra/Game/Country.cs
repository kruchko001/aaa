using System;
using System.Collections.Generic;
using Astra.Art;
using Astra.Rules;
using UnityEngine;
using Random = UnityEngine.Random;

namespace Astra.Game
{
    /// <summary>
    /// What runs about, lies and grows between the buildings. The rules know only the tile where a thing is; that an animal
    /// grazes, runs from its hunter and falls is for the eye.
    /// </summary>
    internal sealed class Country : MonoBehaviour
    {
        private const float Walk = 0.45f, Run = 2.3f, Around = 1.1f, Speed = 1.5f;

        private sealed class Node
        {
            public Body body;
            public Content.ThingDef def;
            public Vector3 home, at, to;
            public float pause, turn;
            public int left;
            public bool working;
            /// <summary>The number of the visit, see Land.</summary>
            public long nth;
            public bool Alive => def.group == Land.GAME;
        }

        /// <summary>It has fallen, and is to be seen for a moment longer.</summary>
        private sealed class Fallen
        {
            public Body body;
            public float since;
        }

        /// <summary>Somebody who walks in with a chest, sets it down and leaves again.</summary>
        private sealed class Envoy
        {
            public Body body, chest;
            public Vector3 from, at, to, away;
            public float rest;
            public bool leaves;
        }

        private readonly Dictionary<int, Node> nodes = new();
        private readonly List<Fallen> fallen = new();
        private readonly List<Envoy> envoys = new();
        private App app;
        private bool filled;

        public static Country Make(App app, Transform parent)
        {
            Country c = new GameObject("Country").AddComponent<Country>();
            c.transform.SetParent(parent, false);
            c.app = app;
            return c;
        }

        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;

        public void Sync()
        {
            foreach (Village.Thing t in Village.things)
            {
                Vector3 home = new(t.x + 0.5f, 0, t.y + 0.5f);
                Content.ThingDef def = app.Client.Content.Thing(t.kind);
                if (nodes.TryGetValue(t.id, out Node n) && n.left != t.left) // it was used once, and there is more
                {
                    Brought(n);
                    Destroy(n.body.gameObject);
                    nodes.Remove(t.id);
                    n = null;
                }
                if (n == null)
                {
                    int look = def.uses > 1 ? Math.Max(1, t.left) : 1 + t.id % 4;
                    nodes[t.id] = n = new Node { def = def, home = home, at = home, to = home, left = t.left, turn = Random.value * 360, pause = Random.value * 4,
                        body = Body.Put((t.brings.Length > 0 ? "scene/" : "thing/") + t.kind, look, 1, transform, home) };
                    if (t.brings.Length > 0 && filled) Send(n.body, home, app.Client.Content.Item(t.brings));
                }
                if (n.home != home) n.home = n.to = home; // something was built where it stood
                n.working = t.errand != null;
                n.nth = n.working ? Rules.land.Nth(Village, def, t.errand) : 0;
                if (n.Alive) continue;
                n.at = home;
                n.body.transform.position = home;
                n.body.Sort();
            }
            List<int> gone = null;
            foreach (int id in nodes.Keys)
                if (Village.Lying(id) == null) (gone ??= new List<int>()).Add(id);
            if (gone != null)
                foreach (int id in gone) Leave(id);
            filled = true;
        }

        /// <summary>The rules have put a chest down there. For the eye somebody brings it. They come from the back and leave towards the front, since they are painted from the front only.</summary>
        private void Send(Body chest, Vector3 to, Content.ItemDef what)
        {
            Vector3 from = Way(to, 0), away = Way(to, 12);
            chest.gameObject.SetActive(false);
            envoys.Add(new Envoy { body = Body.Put("scene/emissary", 1, 1, transform, from), chest = chest, from = from, at = from, to = to + (from - to).normalized * 0.5f, away = away, rest = 1.2f });
            app.Overlay.Notice(Texts.Get("envoy.came", what.name));
        }

        /// <summary>The end of the longest way from there that is free, in one of the quarters of the sky. 24 is all the way round.</summary>
        private Vector3 Way(Vector3 place, int first)
        {
            Vector3 end = place;
            for (int i = first; i <= first + 6; i++)
            {
                float angle = i * Mathf.PI / 12;
                Vector3 way = new(Mathf.Cos(angle), 0, Mathf.Sin(angle));
                for (float far = 9; far > (end - place).magnitude + 0.4f; far -= 0.5f)
                    if (app.Town.Open(place, place + way * far)) end = place + way * far;
            }
            return end;
        }

        private void Leave(int id)
        {
            Node n = nodes[id];
            nodes.Remove(id);
            if (!n.working || !filled)
            {
                Destroy(n.body.gameObject);
                return;
            }
            Brought(n);
            if (!n.Alive)
            {
                Destroy(n.body.gameObject);
                return;
            }
            n.body.Move("die", Time.time);
            fallen.Add(new Fallen { body = n.body, since = Time.time });
        }

        /// <summary>What somebody has in the hand who has come home from that visit. Whoever was brought home for Crowns has taken the turn of one who is still out.</summary>
        internal Bag Found(Content.ThingDef def, long nth, bool last, Village.Building b = null)
        {
            nth = Math.Min(nth, Rules.land.Home(Village, def));
            return Rules.land.Brings(Village, def, nth, last, b).With(Rules.land.Along(Village, def, nth));
        }

        /// <summary>What a citizen brings home rises where it was found.</summary>
        private void Brought(Node n)
        {
            if (!filled) return;
            string sound = n.Alive ? n.def.id == "bunny" ? "animal-die-small" : "animal-die"
                : ArtBook.Kind(n.def.id) switch { "tree" => "timber", "rocks" => "rocks", "chest" => "chest", "amphora" => "pot", "camp" => "camp", _ => "claim" };
            App.Sound.Play(sound);
            Vector3 up = n.at + Vector3.up * 0.4f;
            if (ArtBook.Kind(n.def.id) == "tree") app.Effects.Fountain("leaf", up + Vector3.up * 0.8f, 7);
            app.Effects.Fountain(ArtBook.Kind(n.def.id) switch { "tree" => "splinter", "rocks" or "ruins" or "statue" or "deposit" or "amphora" => "chip", _ => Effects.Bit(n.def.pays) }, up, 6);
            if (n.def.crowns > 0) app.Effects.Fountain("crown", up, 1);
            Bag what = Found(n.def, n.nth, n.left <= 1);
            if (what.Count > 0) app.Overlay.Rise(n.at + Vector3.up * 1.2f, "+" + Texts.Amounts(app.Client.Content, what), Kit.Gold, 24);
            else if (n.def.armies > 0) app.Overlay.Rise(n.at + Vector3.up * 1.2f, Texts.Get("thing.armies", n.def.armies), Kit.Gold, 24);
        }

        // ---------------------------------------------------------------- choosing and working

        /// <summary>The place on the ground where it is just now.</summary>
        public Transform At(int id) => nodes.TryGetValue(id, out Node n) ? n.body.transform : transform;

        /// <summary>The number of the thing under a finger, 0 for none. What stands behind a building of this drawing order is hidden by it.</summary>
        public int Under(Vector2 screen, int hiddenBelow)
        {
            Vector3 low = app.Rig.Ground(screen), high = app.Rig.Ground(screen, 0.8f);
            int best = 0;
            float nearest = 0.75f;
            foreach ((int id, Node n) in nodes)
            {
                if (!n.body.gameObject.activeSelf) continue; // still on its way
                float off = Mathf.Min((new Vector3(low.x, 0, low.z) - n.at).magnitude, (new Vector3(high.x, 0, high.z) - n.at).magnitude);
                if (off >= nearest || Body.Depth(n.at) < hiddenBelow) continue;
                (best, nearest) = (id, off);
            }
            return best;
        }

        /// <summary>Sends a citizen there.</summary>
        public void Work(int id)
        {
            Village.Thing t = Village.Lying(id);
            if (t == null || t.errand != null) return;
            if (t.brings.Length > 0)
            {
                Content.ItemDef chest = app.Client.Content.Item(t.brings);
                app.Mind(chest.chest, () =>
                {
                    App.Sound.Play("chest");
                    app.Bring(new PlayerAction { type = "work", x = id }, chest);
                });
                return;
            }
            string sound = Land.Hunted(app.Client.Content.Thing(t.kind)) ? "animal" : ArtBook.Kind(t.kind) switch { "tree" or "rocks" => "chop", "deposit" or "ruins" or "statue" => "dig", _ => "gather" };
            app.Try(new PlayerAction { type = "work", x = id }, () => App.Sound.Play(sound));
        }

        // ---------------------------------------------------------------- every frame

        private void Update()
        {
            if (app.Client?.Shown == null) return;
            float clock = Time.time;
            long now = app.Client.Now;
            foreach (Village.Thing t in Village.things)
                if (t.errand != null && nodes.TryGetValue(t.id, out Node n)) app.Overlay.Label(n.at + Vector3.up * (n.body.Height + 0.4f), Texts.Time(t.errand.endsAt - now), Kit.Ink);
            foreach (Node n in nodes.Values)
            {
                if (!n.Alive) continue;
                Vector3 way = n.to - n.at;
                float step = (n.working ? Run : Walk) * Time.deltaTime;
                if (way.magnitude > step)
                {
                    n.at += way.normalized * step;
                    n.turn = Mathf.Atan2(way.x, way.z) * Mathf.Rad2Deg;
                    n.body.Move(n.working ? "run" : "walk", clock);
                    n.body.transform.position = n.at;
                    n.body.Sort();
                }
                else if (n.working || (n.pause -= Time.deltaTime) < 0)
                {
                    n.pause = 2 + Random.value * 7;
                    float angle = Random.value * Mathf.PI * 2, far = Around * (n.working ? 1.6f : Random.value);
                    Vector3 to = n.home + new Vector3(Mathf.Cos(angle) * far, 0, Mathf.Sin(angle) * far);
                    if (app.Town.Open(n.at, to)) n.to = to;
                }
                else n.body.Move("idle", clock);
                n.body.Face(n.turn);
                n.body.Animate(clock);
            }
            for (int i = envoys.Count - 1; i >= 0; i--)
            {
                Envoy e = envoys[i];
                Vector3 way = e.to - e.at;
                float step = Speed * Time.deltaTime;
                e.body.Move(way.magnitude > step ? "walk" : "idle", clock);
                if (way.magnitude > step)
                {
                    e.at += way.normalized * step;
                    e.body.Face(Mathf.Atan2(way.x, way.z) * Mathf.Rad2Deg);
                    e.body.transform.position = e.at;
                    e.body.Sort();
                }
                else if (e.leaves)
                {
                    Destroy(e.body.gameObject);
                    envoys.RemoveAt(i);
                    continue;
                }
                else if ((e.rest -= Time.deltaTime) < 0)
                {
                    (e.leaves, e.to) = (true, e.away);
                    if (e.chest != null) e.chest.gameObject.SetActive(true); // it may have been opened meanwhile, from another window
                    App.Sound.Play("place");
                }
                e.body.Animate(clock);
                float edge = ((e.leaves ? e.away : e.from) - e.at).magnitude; // there they come out of nowhere, and into it they go
                e.body.Tint(new Color(1, 1, 1, Mathf.Clamp01(edge / 1.5f + 0.1f)));
            }
            for (int i = fallen.Count - 1; i >= 0; i--)
            {
                Fallen f = fallen[i];
                float age = clock - f.since;
                f.body.Animate(clock);
                f.body.Tint(new Color(1, 1, 1, Mathf.Clamp01((3 - age) * 1.5f)));
                if (age < 3) continue;
                Destroy(f.body.gameObject);
                fallen.RemoveAt(i);
            }
        }
    }

    /// <summary>The toll of the roads: a collector stands at the Town Center, and what the travelers have paid piles up beside them.</summary>
    internal sealed class Tolls : MonoBehaviour
    {
        /// <summary>From this share on of what fits, in percent, it is worth a coin over the Town Center, and after a while whatever can be fetched.</summary>
        private const int Worth = 10, Heap = 50;
        private App app;
        private Body man, heap;
        private SpriteRenderer coin;
        private Village.Building core;
        private Land.Paths paths;
        private float nextLook;

        public static Tolls Make(App app, Transform parent)
        {
            Tolls t = new GameObject("Tolls").AddComponent<Tolls>();
            t.transform.SetParent(parent, false);
            t.app = app;
            return t;
        }

        private VillageRules Rules => app.Client.Rules;

        /// <summary>There is something to fetch.</summary>
        public bool Ready { get; private set; }
        public Vector3 Middle => core == null ? Stage.Middle : new Vector3(core.x + Size / 2f, 0, core.y + Size / 2f);
        private int Size => app.Client.Content.Building(core.type).size;

        public void Sync()
        {
            core = app.Client.Shown.buildings.Find(b => app.Client.Content.Building(b.type).category == "core");
            paths = Rules.land.Network(app.Client.Shown);
            bool any = paths.roads.Count > 0 && core != null;
            if (any && man == null)
            {
                man = Body.Put("scene/collector", 1, 1, transform, Vector3.zero);
                man.Face(180); // out of the picture: there are no others of them
                heap = Body.Put("scene/toll", 1, 1, transform, Vector3.zero);
                coin = Pictures.Put(Pictures.Sign("sign/toll"), transform, Body.Above);
            }
            if (man == null) return;
            man.gameObject.SetActive(any);
            // on the side that is seen, out of the way of the door
            man.transform.position = new Vector3(core.x + Size * 0.86f, 0, core.y - 0.15f);
            heap.transform.position = new Vector3(core.x + Size * 0.98f, 0, core.y + 0.1f);
            man.Sort();
            heap.Sort();
            nextLook = 0;
            Update();
        }

        private void Update()
        {
            if (man == null || app.Client?.Shown == null) return;
            if (man.gameObject.activeSelf) man.Animate(Time.time);
            if (Time.unscaledTime >= nextLook)
            {
                nextLook = Time.unscaledTime + 0.5f;
                Village v = app.Client.Shown;
                long full = Rules.land.TollMost(v, paths, v.paved), now = Rules.land.Tolls(v, paths, app.Client.Now), least = paths.roads.Count;
                Ready = least > 0 && now >= least && (now * 100 >= full * Worth || now > least && app.Client.Now - v.tollSince >= TownView.RipeMs);
                heap.gameObject.SetActive(paths.roads.Count > 0 && now * 100 >= full * Heap);
                coin.gameObject.SetActive(Ready);
            }
            if (Ready) coin.transform.position = Middle + Vector3.up * (4.2f + Mathf.Sin(Time.time * 3) * 0.1f);
        }

        /// <summary>Whether something came in. Whoever comes along, {turn} after what was tapped, is silent when there is nothing to fetch, or no room for it.</summary>
        public bool Collect(int turn)
        {
            long before = app.Client.Shown.Amount("gold");
            PlayerAction a = new() { type = "toll" };
            if (turn == 0 ? !app.Try(a) : paths == null || paths.roads.Count == 0 || app.Client.Do(a) != VillageRules.OK) return false;
            if (turn == 0) App.Sound.Play("collect-gold");
            app.Effects.Fountain("coin", Middle + Vector3.up * 1.5f, 9);
            app.Overlay.Rise(Middle + Vector3.up * 3, "+" + Texts.Number(app.Client.Shown.Amount("gold") - before), Kit.Gold, 26, turn * 0.1f);
            return true;
        }
    }
}
