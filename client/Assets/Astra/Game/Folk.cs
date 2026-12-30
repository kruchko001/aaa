using System.Collections.Generic;
using Astra.Art;
using Astra.Rules;
using UnityEngine;
using Grid = Astra.Sim.Grid;

namespace Astra.Game
{
    /// <summary>
    /// A town as its workers know it: how old it is, what they wear, where they live, and how one gets from one place to another. It can be one's own town,
    /// the layout of somebody else's, or the record of a battle. All of this is only to look at: no rule asks for it.
    /// </summary>
    internal sealed class Hometown
    {
        /// <summary>The level of the Town Center.</summary>
        public readonly int age = 1;
        /// <summary>So many of them are seen.</summary>
        public readonly int many;
        /// <summary>The clothes of their nation: unit/folk@korea.</summary>
        public readonly string dress;
        /// <summary>Houses; where there are none, whatever else they work at. Then the Town Center, if there is one.</summary>
        private readonly List<(int x, int y, int size)> homes = new(), centre = new();
        private readonly Grid ground;
        private readonly int edge;

        /// <summary>edge: so many tiles at the border of the field nobody walks on for pleasure.</summary>
        public Hometown(Content content, string nation, IEnumerable<(string type, int level, int x, int y, int turn)> buildings, int edge = 1)
        {
            this.edge = edge;
            ground = new Grid(content.rules.gridSize, content.rules.wallCost, content.rules.climbCost);
            List<(int, int, int)> works = new();
            int all = 0;
            foreach ((string type, int level, int x, int y, int turn) in buildings)
            {
                Content.BuildingDef def = content.Building(type);
                all++;
                int court = 0;
                for (int i = 0; i < def.size * def.size; i++) court |= def.Covers(turn, i % def.size, i / def.size) ? 0 : 1 << i;
                if (!def.Is(Land.ROAD)) ground.Block(x, y, def.size, court, all, def.Is("wall"), def.opens);
                if (level == 0) continue; // it is not built yet, or a ruin
                if (def.category == "core")
                {
                    age = level;
                    centre.Add((x, y, def.size));
                }
                else if (def.At(level).citizens > 0) homes.Add((x, y, def.size));
                else if (def.category == "economy" && !def.Is("yard")) works.Add((x, y, def.size));
            }
            if (homes.Count == 0) homes = works;
            if (homes.Count == 0) homes = centre;
            dress = Pictures.Book.Role("unit/folk", nation);
            many = Mathf.Min(Device.Weak ? 7 : 14, 3 + all / 3);
        }

        /// <summary>Land that does not belong to the town yet. Whoever strolls stays away from it, whoever has work there goes in.</summary>
        public void Close(int x, int y, int size) => ground.Block(x, y, size, 0, 0, true, false);

        /// <summary>In front of one of their houses.</summary>
        public Vector3 Door => Before(homes);
        /// <summary>In front of the Town Center, where they hide if the town is attacked.</summary>
        public Vector3 Refuge => Before(centre);
        public bool HasRefuge => centre.Count > 0;

        /// <summary>Somewhere along the two sides of a building that are seen, and if possible where nothing else stands.</summary>
        private Vector3 Before(List<(int x, int y, int size)> any)
        {
            const float Off = 0.4f;
            Vector3 at = Stage.Middle;
            for (int i = 0; i < 12 && any.Count > 0; i++)
            {
                (int x, int y, int size) = any[Random.Range(0, any.Count)];
                float along = Random.value * size;
                at = Random.value < 0.5f ? new Vector3(x + along, 0, y - Off) : new Vector3(x - Off, 0, y + along);
                if (Open(at, at)) break;
            }
            return at;
        }

        /// <summary>Whether one can walk there in a straight line over free ground, without leaving the field. Roads are free.</summary>
        public bool Open(Vector3 from, Vector3 to)
        {
            int steps = 1 + Mathf.CeilToInt((to - from).magnitude * 2);
            for (int i = 1; i <= steps; i++)
            {
                Vector3 p = Vector3.Lerp(from, to, i / (float)steps);
                if (p.x < edge || p.z < edge || p.x > ground.size - edge || p.z > ground.size - edge || !ground.Open((int)p.x, (int)p.z)) return false;
            }
            return true;
        }

        /// <summary>
        /// The corners of the way there, around the buildings and rather through a gate than over a wall, like the town's own troops go. The last one is the place itself.
        /// Whoever is closed in goes straight through everything.
        /// </summary>
        public Queue<Vector3> Way(Vector3 from, Vector3 to)
        {
            Queue<Vector3> corners = new();
            int goal = Cell(to);
            int[] cells = Open(from, to) ? null : ground.Path(Cell(from), goal, ground.BuildingOn(goal), Astra.Sim.Grid.CLIMBS, false, 0);
            for (int i = 0; cells != null && i < cells.Length && !Open(from, to); i++)
            {
                int far = cells.Length - 1;
                while (far > i && !Open(from, Middle(cells[far]))) far--; // as far as one can see from here
                corners.Enqueue(from = Middle(cells[i = far]));
            }
            corners.Enqueue(to);
            return corners;
        }

        private int Cell(Vector3 at) => ground.CellAt((int)(at.x * Grid.TILE), (int)(at.z * Grid.TILE));
        private Vector3 Middle(int cell) => new(ground.CentreX(cell) / (float)Grid.TILE, 0, ground.CentreY(cell) / (float)Grid.TILE);
    }

    /// <summary>Somebody who is about in a town.</summary>
    internal class Walker
    {
        public Body body;
        public Vector3 at;
        /// <summary>The corners still to come on the way to a goal.</summary>
        private Queue<Vector3> way;
        private Vector3 goal;

        public static float Towards(Vector3 from, Vector3 to) => Mathf.Atan2(to.x - from.x, to.z - from.z) * Mathf.Rad2Deg;

        /// <summary>Goes so far. True once they are there. A goal may move a little, like an animal does; if it moves more, the way is looked for again.</summary>
        public bool Come(Hometown town, Vector3 to, float far)
        {
            if (way == null || (to - goal).sqrMagnitude > 1) (goal, way) = (to, town.Way(at, to));
            while (true)
            {
                Vector3 next = way.Count > 1 ? way.Peek() : to;
                float left = (next - at).magnitude;
                if (left > far)
                {
                    body.Face(Walker.Towards(at, next));
                    body.Go(at = Vector3.MoveTowards(at, next, far));
                    return false;
                }
                if (way.Count <= 1) return true;
                way.Dequeue();
                (at, far) = (next, far - left);
            }
        }
    }

    /// <summary>
    /// The workers of a town that is attacked: everybody runs from their house to the Town Center and hides in it until the battle is over. They wear what is worn
    /// in the defender's age and nation. They are only to look at: the battle knows nothing of them.
    /// </summary>
    internal sealed class Flight
    {
        private readonly Hometown town;
        private readonly List<(Walker who, Vector3 to, float speed)> people = new();
        private float clock;

        public Flight(Hometown town, Transform parent)
        {
            this.town = town;
            for (int i = 0; i < town.many && town.HasRefuge; i++)
            {
                Walker w = new() { at = town.Door };
                w.body = Body.Put(town.dress, ArtBook.Worker(town.age, i % 2 == 1), 1, parent, w.at);
                people.Add((w, town.Refuge, Folk.Runs * Random.Range(0.85f, 1.15f)));
            }
        }

        /// <summary>A replay may run faster, or stand still.</summary>
        public void Advance(float seconds)
        {
            clock += seconds;
            for (int i = people.Count - 1; i >= 0; i--)
            {
                (Walker who, Vector3 to, float speed) = people[i];
                if (who.Come(town, to, speed * seconds))
                {
                    Object.Destroy(who.body.gameObject);
                    people.RemoveAt(i);
                    continue;
                }
                who.body.Move("run", clock);
                who.body.Animate(clock);
            }
        }
    }

    /// <summary>
    /// People who walk about a town, only to look at: they mean nothing to the rules. Wherever there is work some of them run there and do it, every
    /// kind of work in its own way; the others come out of their houses, stroll, stop for a talk and wave.
    /// In somebody else's town nobody has any work.
    /// </summary>
    internal sealed class Folk : MonoBehaviour
    {
        public const float Runs = 2.8f;
        private const float Front = 180;
        /// <summary>So close a hunter comes to the animal, so far it may get away again, and so many seconds before its end the spear or the shot leaves.</summary>
        private const float Close = 1.1f, Away = 1.6f, Aims = 0.45f;

        /// <summary>One pair of hands that is wanted somewhere.</summary>
        private sealed class Task
        {
            public Vector3 at, middle;
            /// <summary>The movement: hunt, chop, gather, talk, or attack for a hammer. Then what is heard of every stroke, and what flies.</summary>
            public string does, sound, flies;
            /// <summary>The animal that is hunted.</summary>
            public int prey;
            public bool behind, thrown;
            public Person who;
        }

        private sealed class Person : Walker
        {
            public bool woman;
            /// <summary>So many tiles a second they stroll: nobody is in a hurry, and no two keep step.</summary>
            public readonly float strolls = Random.Range(0.5f, 0.7f);
            /// <summary>What they are doing.</summary>
            public string does = "";
            /// <summary>Until then they are in their house and nobody sees them. 0 once they have come out.</summary>
            public float indoors;
            public Vector3 to;
            public float pause;
            public Task task;
            /// <summary>Somebody they are about to talk to.</summary>
            public Person with;
            /// <summary>They wave, cheer or talk until then, whatever else there is to do.</summary>
            public string shows = "";
            public float until;
            /// <summary>The moment when the tool comes down.</summary>
            public float strikes = float.MaxValue;
        }

        private readonly List<Person> people = new();
        /// <summary>By what is worked on, below zero for a thing on the land, and which of its hands this is.</summary>
        private readonly Dictionary<(int id, int hand), Task> tasks = new();
        private readonly HashSet<(int, int)> wanted = new();
        private App app;
        private Hometown town;

        public static Folk Make(App app, Transform parent)
        {
            Folk f = new GameObject("Folk").AddComponent<Folk>();
            f.transform.SetParent(parent, false);
            f.app = app;
            return f;
        }

        // ---------------------------------------------------------------- who there is, and what there is to do

        /// <summary>These people live in that town, as it is now. Whoever is new comes out of a house after a while.</summary>
        public void Live(Hometown now)
        {
            town = now;
            while (people.Count < town.many)
            {
                Person p = new() { woman = people.Count % 2 == 1, pause = Random.value * 4 };
                if (Door(p)) p.indoors = Time.time + Random.Range(1f, 5f);
                p.body = Body.Put(town.dress, ArtBook.Worker(town.age, p.woman), 1, transform, p.at);
                p.body.gameObject.SetActive(p.indoors == 0);
                people.Add(p);
            }
        }

        /// <summary>Something has changed in one's own town.</summary>
        public void Sync(Hometown now)
        {
            Village v = app.Client.Shown;
            bool first = people.Count == 0;
            Live(now);
            wanted.Clear();
            Ask(v);
            foreach ((int, int) gone in new List<(int, int)>(tasks.Keys))
            {
                if (wanted.Contains(gone)) continue;
                if (tasks[gone].who is { } p) Release(p);
                tasks.Remove(gone);
            }
            foreach (Task t in tasks.Values)
            {
                if (t.who != null) continue;
                Person near = null;
                foreach (Person p in people)
                    if (p.task == null && (near == null || (p.at - t.at).sqrMagnitude < (near.at - t.at).sqrMagnitude)) near = p;
                if (near == null) break; // all hands are full: this one waits until somebody is free
                Part(near);
                (near.task, t.who, near.until) = (t, near, 0);
                if (first) near.body.Go(near.at = t.at); // they have been at it all the time
            }
        }

        private void Ask(Village v)
        {
            Content content = app.Client.Content;
            VillageRules rules = app.Client.Rules;
            foreach (Village.Building b in v.buildings)
            {
                if (b.job == null && b.errand == null) continue;
                Content.BuildingDef def = content.Building(b.type);
                Vector3 middle = new(b.x + def.size / 2f, 0, b.y + def.size / 2f);
                for (int i = 0; i < (b.job == null ? 1 : Mathf.Min(2, rules.Workers(v, def, b.level + 1))); i++)
                {
                    float along = def.size * 0.35f;
                    Vector3 at = i == 0 ? new Vector3(b.x + along, 0, b.y - 0.35f) : new Vector3(b.x - 0.35f, 0, b.y + along); // one at each of the sides that are seen
                    Want((b.id, i), at, middle, b.job != null ? ("attack", "hammer", "") : content.Thing(b.type).pays == "gold" ? ("chop", "dig", "chip") : ("gather", "gather", "leaf"));
                }
            }
            foreach (Village.Thing t in v.things)
            {
                if (t.errand == null) continue;
                Content.ThingDef def = content.Thing(t.kind);
                Vector3 middle = new(t.x + 0.5f, 0, t.y + 0.5f);
                for (int i = 0; i < Mathf.Max(1, def.workers); i++)
                {
                    Vector3 at = i == 0 ? new Vector3(t.x + 0.45f, 0, t.y - 0.1f) : new Vector3(t.x - 0.1f, 0, t.y + 0.45f);
                    Want((-t.id, i), at, middle, Land.Hunted(def) ? ("hunt", "", "") : ArtBook.Kind(t.kind) switch
                    {
                        "tree" => ("chop", "chop", "splinter"), "rocks" => ("chop", "chop", "chip"), "deposit" or "ruins" or "statue" => ("chop", "dig", "chip"), "camp" => ("talk", "", ""),
                        _ => ("gather", "gather", ""),
                    }, Land.Hunted(def) ? t.id : 0);
                }
            }
            foreach (Village.Clearing clearing in v.clearings)
            {
                Vector3 plot = app.Town.PlotMiddle(clearing.plot), inwards = (Stage.Middle - plot).normalized, along = new(inwards.z, 0, -inwards.x);
                Vector3 edge = plot + inwards * content.rules.plotSize * 0.5f;
                for (int i = 0; i < Mathf.Min(3, rules.land.Clearers(v)); i++)
                    Want((int.MinValue + clearing.plot, i), edge + along * (i - 1) * 1.6f, edge + along * (i - 1) * 1.6f - inwards, ("chop", "chop", "splinter"));
            }
            if (v.paving != null)
            {
                int hand = 0;
                foreach (Village.Building b in v.buildings)
                    if (b.type == Land.ROAD && hand < 2) Want((int.MaxValue, hand++), new Vector3(b.x + 0.5f, 0, b.y + 0.2f), new Vector3(b.x + 0.5f, 0, b.y + 1), ("attack", "hammer", "chip"));
            }
        }

        private void Want((int, int) which, Vector3 at, Vector3 middle, (string does, string sound, string flies) how, int prey = 0)
        {
            wanted.Add(which);
            if (!tasks.TryGetValue(which, out Task t)) tasks[which] = t = new Task();
            (t.at, t.middle, t.prey) = (at, middle, prey);
            (t.does, t.sound, t.flies) = how;
        }

        /// <summary>Their work is done or was called off. A hunter who has brought it down is glad of it.</summary>
        private void Release(Person p)
        {
            if (p.task.prey != 0 && app.Client.Shown.Lying(p.task.prey) == null) Show(p, "celebrate", 1.6f);
            (p.task, p.to, p.pause, p.strikes) = (null, p.at, 0.4f, float.MaxValue);
        }

        // ---------------------------------------------------------------- what is shown of them

        /// <summary>
        /// Every movement begins here. A new age or another nation does not change the clothes of all of them at one stroke: whoever does something else, or goes on
        /// walking, looks whether they still wear what is worn in the town. If not, the whole picture is exchanged.
        /// </summary>
        private void Do(Person p, string what, float clock, bool once = false)
        {
            if (once || what != p.does || what is "walk" or "run") p.body.Become(town.dress, ArtBook.Worker(town.age, p.woman));
            p.does = what;
            p.body.Move(what, clock, once);
        }

        private static void Out(Person p)
        {
            p.indoors = 0;
            p.body.gameObject.SetActive(true);
        }

        /// <summary>Everybody leaves everything and cheers.</summary>
        public void Cheer(float seconds)
        {
            foreach (Person p in people)
            {
                Out(p);
                Part(p);
                Show(p, "celebrate", seconds + Random.value * 0.8f);
            }
        }

        /// <summary>Whoever is under the finger waves back.</summary>
        public void Greet(Vector2 screen)
        {
            Vector3 low = app.Rig.Ground(screen), high = app.Rig.Ground(screen, 0.7f);
            Person best = null;
            float nearest = 0.5f;
            foreach (Person p in people)
            {
                if (p.indoors > 0) continue;
                float off = Mathf.Min((low - p.at).magnitude, (new Vector3(high.x, 0, high.z) - p.at).magnitude);
                if (off < nearest) (best, nearest) = (p, off);
            }
            if (best == null || best.until > Time.time) return;
            Part(best);
            Show(best, "wave", 1.8f);
        }

#if UNITY_EDITOR || DEVELOPMENT_BUILD
        /// <summary>Where somebody waves or talks just now, for the tour that takes pictures.</summary>
        public Vector3? Showing(string what)
        {
            foreach (Person p in people)
                if (p.shows == what && p.until > Time.time) return p.at;
            return null;
        }
#endif

        private void Show(Person p, string what, float seconds)
        {
            (p.shows, p.until) = (what, Time.time + seconds);
            if (what != "talk") p.body.Face(Random.value < 0.5f ? Front : Front + 90); // towards us
        }

        /// <summary>They do not talk to each other after all.</summary>
        private static void Part(Person p)
        {
            if (p.with == null) return;
            p.with.with = null;
            p.with = null;
        }

        private void Update()
        {
            float clock = Time.time;
            foreach (Person p in people)
            {
                if (clock < p.indoors && p.task == null) continue;
                if (p.indoors > 0) Out(p);
                if (clock < p.until) Do(p, p.shows, clock);
                else if (p.task == null) Stroll(p, clock);
                else if (p.task.prey != 0) Hunt(p, clock);
                else Work(p, clock);
                p.body.Animate(clock);
            }
        }

        /// <summary>One step nearer. True once they are there.</summary>
        private bool Come(Person p, Vector3 to, float speed, string how, float clock)
        {
            if (p.Come(town, to, speed * Time.deltaTime)) return true;
            Do(p, how, clock);
            return false;
        }

        private void Work(Person p, float clock)
        {
            Task t = p.task;
            if (!Come(p, t.at, Runs, "run", clock)) return;
            p.body.Face(Walker.Towards(p.at, t.middle));
            if (t.does == "talk")
            {
                Do(p, "talk", clock);
                return;
            }
            if (!p.body.Striking)
            {
                Do(p, t.does, clock, true);
                p.strikes = clock + (t.does == "chop" ? 0.45f : t.does == "gather" ? 0.15f : 0.3f);
            }
            if (clock < p.strikes) return;
            p.strikes = float.MaxValue;
            float loud = Loud(p.at);
            if (loud <= 0) return;
            App.Sound.Play(t.sound, loud);
            if (t.flies.Length > 0) app.Effects.Spill(t.flies, Vector3.Lerp(p.at, t.middle, 0.6f) + Vector3.up * 0.25f, t.flies == "leaf" ? 1 : 2);
        }

        private void Hunt(Person p, float clock)
        {
            Task t = p.task;
            Vector3 prey = app.Town.Country.At(t.prey).position, off = p.at - prey;
            if (p.body.Striking) return;
            float left = ((app.Client.Shown.Lying(t.prey)?.errand?.endsAt ?? 0) - app.Client.Now) / 1000f;
            if (t.behind && off.magnitude > Away) t.behind = false;
            if (!t.behind && !(left < Aims && off.magnitude < 2 * Away)) t.behind = Come(p, prey + off.normalized * Close, Runs, "run", clock);
            else
            {
                p.body.Face(Walker.Towards(p.at, prey));
                bool last = left < Aims && !t.thrown;
                if (!last && ((p.pause -= Time.deltaTime) > 0 || left < 2)) Do(p, "idle", clock);
                else // now and then one goes wide; the last one does not
                {
                    p.pause = Random.Range(2.5f, 5f);
                    t.thrown |= last;
                    Do(p, "hunt", clock, true);
                    App.Sound.Play(ArtBook.Clothes(town.age) < 2 ? "spear" : "fowling", Mathf.Max(0.12f, Loud(p.at)));
                }
            }
        }

        private void Stroll(Person p, float clock)
        {
            if (!Come(p, p.to, p.strolls, "walk", clock)) return;
            if (p.with != null)
            {
                p.body.Face(Walker.Towards(p.at, p.with.at));
                Do(p, "idle", clock);
                if ((p.with.at - p.with.to).sqrMagnitude > 0.01f) return; // the other one is still on the way
                float seconds = Random.Range(4f, 9f);
                Person other = p.with;
                other.body.Face(Walker.Towards(other.at, p.at));
                Part(p);
                Show(p, "talk", seconds);
                Show(other, "talk", seconds);
                return;
            }
            Do(p, "idle", clock);
            if ((p.pause -= Time.deltaTime) > 0) return;
            p.pause = 1 + Random.value * 5;
            float dice = Random.value;
            if (dice < 0.1f) Show(p, "wave", 1.8f);
            else if (dice < 0.35f && Partner(p)) return;
            else Way(p);
        }

        /// <summary>Goes to some place that is not far. Between houses most ways end at a wall, so it is tried a few times. False if there is none.</summary>
        private bool Way(Person p)
        {
            for (int i = 0; i < 12; i++)
            {
                float turn = Random.value * 2 * Mathf.PI;
                Vector3 to = p.at + new Vector3(Mathf.Sin(turn), 0, Mathf.Cos(turn)) * Random.Range(2f, 6f);
                if (!town.Open(p.at, to)) continue;
                p.to = to;
                return true;
            }
            return false;
        }

        /// <summary>Somebody near who has nothing to do either: they wait until this one has come.</summary>
        private bool Partner(Person p)
        {
            foreach (Person o in people)
            {
                if (o == p || o.task != null || o.with != null || o.indoors > 0 || o.until > Time.time || (o.at - p.at).magnitude > 6) continue;
                Vector3 there = o.at + (p.at - o.at).normalized * 0.7f;
                if (!town.Open(p.at, there)) continue;
                (p.with, o.with, p.to, o.to) = (o, p, there, o.at);
                return true;
            }
            return false;
        }

        /// <summary>What people do is heard and flies about only where one looks closely.</summary>
        private float Loud(Vector3 at)
        {
            Vector3 on = app.Rig.Lens.WorldToViewportPoint(at);
            return on.x < 0 || on.x > 1 || on.y < 0 || on.y > 1 || app.Windows.IsOpen ? 0 : 0.3f * Mathf.Clamp01((12.5f - app.Rig.Size) / 7);
        }

        /// <summary>Puts somebody in front of a house from which they get away. False if every house is closed in: then it is anywhere in the town.</summary>
        private bool Door(Person p)
        {
            for (int i = 0; i < 20; i++)
                if (town.Open(p.at = town.Door, p.at) && Way(p)) return true;
            for (int i = 0; i < 40; i++)
                if (town.Open(p.at = Stage.Middle + new Vector3(Random.Range(-14f, 14f), 0, Random.Range(-14f, 14f)), p.at)) break;
            p.to = p.at;
            return false;
        }
    }
}
