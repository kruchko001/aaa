using System.Collections.Generic;
using System.Linq;
using Astra.Art;
using Astra.Rules;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// One's own army at home: the troops stand in rows in the yards of the halls that make them, hired ones in the Mercenary Camp. Whoever is new comes out of the house, whoever
    /// leaves the army walks off the map, and the others move up. There are only as many as the yards have room for. All of this is only to look at: no rule asks for them, and
    /// a finger goes through them to the hall.
    /// </summary>
    internal sealed class Camp : MonoBehaviour
    {
        /// <summary>Everybody moves for so many seconds and then stands still for so many, each by themselves.</summary>
        private const float Least = 3, Most = 8;
        /// <summary>Whoever is further from their place than this goes there.</summary>
        private const float Near = 0.1f;
        /// <summary>For so many seconds the pictures of somebody new are read before they are shown, and so many it takes until they are seen well.</summary>
        private const float Reads = 1, Shows = 0.5f;
        /// <summary>So many come in one picture. A whole army at once would hold it up.</summary>
        private const int AtOnce = 3;
        /// <summary>They look out of the picture.</summary>
        private const float Front = 180;
        /// <summary>Added to the drawing order of a hall for its troops, and for the scaffold that stands around all of them.</summary>
        public const int InYard = 40, AroundYard = 90;

        private sealed class Hall
        {
            public int id;
            public string type;
            public Yard yard;
            public Vector3 middle;
            public float half;
            public readonly List<Soldier> troops = new();

            public int Room => yard.Room(Device.Weak);
        }

        private sealed class Soldier : Walker
        {
            public Hall hall;
            /// <summary>What they are in the stock.</summary>
            public string item;
            public float speed;
            /// <summary>Their own clock stands still while they do, so they go on where they stopped. And so long until they change between the two.</summary>
            public float clock, left;
            public bool moves;
            /// <summary>How well they are seen: 0 not yet, 1 altogether.</summary>
            public float seen;
            /// <summary>Where they leave the map.</summary>
            public Vector3 end;
        }

        private readonly List<Hall> halls = new();
        private readonly List<Soldier> leaving = new();
        /// <summary>Who still has to be shown, and from when on that can be done.</summary>
        private readonly Queue<(string hall, string item, string unit, int level)> coming = new();
        private float ready;
        private readonly HashSet<(string role, int level)> read = new();
        /// <summary>The yards have been filled once: whoever comes from now on is really new.</summary>
        private bool filled;
        /// <summary>The town without the halls, whose yards are open to their troops. It is made when somebody has to walk.</summary>
        private Hometown town;
        private App app;

        public static Camp Make(App app, Transform parent)
        {
            Camp c = new GameObject("Camp").AddComponent<Camp>();
            c.transform.SetParent(parent, false);
            c.app = app;
            return c;
        }

        private Village Village => app.Client.Shown;
        private Content Content => app.Client.Content;

        // ---------------------------------------------------------------- who there is

        /// <summary>Something has changed in the town.</summary>
        public void Sync()
        {
            town = null;
            coming.Clear();
            List<Hall> gone = halls.FindAll(h => Village.At(h.id) is not { level: > 0 });
            foreach (Hall h in gone) halls.Remove(h);
            foreach (Village.Building b in Village.buildings)
            {
                if (b.level == 0 || Yard.Of(b.type) is not { } yard) continue;
                Hall h = halls.Find(o => o.id == b.id);
                if (h == null) halls.Add(h = new Hall { id = b.id, type = b.type, yard = yard, half = Content.Building(b.type).size / 2f });
                h.middle = new Vector3(b.x + h.half, 0, b.y + h.half);
            }
            foreach (Soldier s in gone.SelectMany(h => h.troops))
                if (!Join(s, s.hall.type)) Destroy(s.body.gameObject);
            foreach (string type in Yard.Halls) Muster(type);
        }

        /// <summary>Compares who stands before the halls of this kind with the stock.</summary>
        private void Muster(string type)
        {
            List<Hall> here = halls.FindAll(h => h.type == type);
            List<(string item, int many, string unit, int level)> army = Army(type).ToList();
            int[] shares = Yard.Shares(army.ConvertAll(a => a.many), here.Sum(h => h.Room));
            foreach (IGrouping<string, Soldier> kind in here.SelectMany(h => h.troops).GroupBy(s => s.item).ToList())
            {
                int still = army.FindIndex(a => a.item == kind.Key);
                for (int over = kind.Count() - (still < 0 ? 0 : shares[still]); over > 0; over--) Leave(kind.Key, here); // also to make room for another kind
            }
            for (int i = 0; i < shares.Length; i++)
            {
                (string item, int _, string unit, int level) = army[i];
                string role = Pictures.Book.Role("unit/" + unit, Village.nation);
                List<Soldier> there = here.SelectMany(h => h.troops).Where(s => s.item == item).ToList();
                foreach (Soldier s in there) s.body.Become(role, level); // they may have learned something: it is seen when they move next
                if (there.Count >= shares[i]) continue;
                if (read.Add((role, level)))
                {
                    Pictures.Ahead(role, level, Device.Weak ? new[] { "idle_se" } : new[] { "idle_se", "walk_ne", "walk_e", "walk_se" });
                    ready = Time.unscaledTime + Reads;
                }
                for (int n = there.Count; n < shares[i]; n++) coming.Enqueue((type, item, unit, level));
            }
        }

        /// <summary>The troops of this kind of halls in the order of the game data: what they are in the stock, how many, who they are and how good.</summary>
        private IEnumerable<(string item, int many, string unit, int level)> Army(string type)
        {
            foreach (Content.UnitDef u in Content.units)
                if (u.facility == type && Village.InStock(u.id) > 0) yield return (u.id, Village.InStock(u.id), u.id, Village.UnitLevel(u.id));
            foreach (Content.TacticDef t in Content.tactics) // a hired army is one thing in the stock and several troops
                if (t.facility == type && t.unit.Length > 0 && Village.InStock(t.id) > 0) yield return (t.id, Village.InStock(t.id) * t.amounts[0], t.unit, t.unitLevels[0]);
        }

        private void Enlist(string type, string item, string unit, int level)
        {
            Soldier s = new() { item = item, speed = (Content.Unit(unit)?.speed ?? 1000) / 1000f, clock = Random.value * Most, left = Random.value * Most, moves = Random.value < 0.5f };
            if (!Join(s, type)) return;
            s.at = s.hall.middle + new Vector3(0, 0, 0.5f); // the door of the house
            s.body = Nations.PutUnit(Village.nation, unit, level, transform, s.at, false);
            s.body.Face(Front);
        }

        /// <summary>To the hall of this kind with the fewest troops. False if there is no room.</summary>
        private bool Join(Soldier s, string type)
        {
            Hall best = null;
            foreach (Hall h in halls)
                if (h.type == type && h.troops.Count < h.Room && (best == null || h.troops.Count < best.troops.Count)) best = h;
            if (best == null) return false;
            best.troops.Add(s);
            s.hall = best;
            return true;
        }

        /// <summary>The first one of this kind goes, from the hall with the most troops.</summary>
        private void Leave(string item, List<Hall> here)
        {
            Soldier s = here.OrderByDescending(h => h.troops.Count).SelectMany(h => h.troops).First(s => s.item == item);
            s.hall.troops.Remove(s);
            s.end = s.at.x < s.at.z ? new Vector3(0.5f, 0, s.at.z) : new Vector3(s.at.x, 0, 0.5f);
            if (Walks(s)) leaving.Add(s);
            else Destroy(s.body.gameObject);
        }

        // ---------------------------------------------------------------- what is seen of them

        private void Update()
        {
            if (app.Client?.Shown == null) return;
            for (int i = 0; i < AtOnce && coming.Count > 0 && Time.unscaledTime >= ready; i++)
            {
                (string type, string item, string unit, int level) = coming.Dequeue();
                Enlist(type, item, unit, level);
            }
            float seconds = Time.deltaTime;
            foreach (Hall h in halls)
                for (int i = 0; i < h.troops.Count; i++) Drill(h.troops[i], i, seconds);
            for (int i = leaving.Count - 1; i >= 0; i--)
            {
                Soldier s = leaving[i];
                bool off = Walk(s, s.end, seconds);
                s.body.Tint(new Color(1, 1, 1, Mathf.Clamp01((s.end - s.at).magnitude)));
                if (!off) continue;
                Destroy(s.body.gameObject);
                leaving.RemoveAt(i);
            }
            filled |= halls.Count > 0 && coming.Count == 0;
        }

        private void Drill(Soldier s, int number, float seconds)
        {
            if (s.seen < 1) s.body.Tint(new Color(1, 1, 1, s.seen = Mathf.Min(1, s.seen + seconds / Shows)));
            (float x, float z) = s.hall.yard.Place(number, s.hall.troops.Count);
            Vector3 place = s.hall.middle + new Vector3(x, 0, z);
            if ((place - s.at).sqrMagnitude > Near * Near)
            {
                if (Walks(s) && !Walk(s, place, seconds)) return;
                s.at = place;
                Sort(s);
                s.body.Face(Front);
                s.body.Move("idle", s.clock);
                s.body.Animate(s.clock);
            }
            if ((s.left -= seconds) < 0) (s.moves, s.left) = (!s.moves, Random.Range(Least, Most));
            if (!s.moves) return;
            s.clock += seconds;
            s.body.Animate(s.clock);
        }

        /// <summary>On a weak phone, before aircraft halls, and while the yards are filled for the first time everybody is in their place at once.</summary>
        private bool Walks(Soldier s) => filled && s.hall.yard.walks && !Device.Weak;

        /// <summary>One step on the way. True once they are there.</summary>
        private bool Walk(Soldier s, Vector3 to, float seconds)
        {
            town ??= new Hometown(Content, Village.nation, Village.buildings.Where(b => Yard.Of(b.type) == null).Select(b => (b.type, b.level, b.x, b.y, b.turn)), 0);
            if (s.Come(town, to, s.speed * seconds)) return true;
            Sort(s);
            s.clock += seconds;
            s.body.Move("walk", s.clock);
            s.body.Animate(s.clock);
            return false;
        }

        /// <summary>In the yard everybody is drawn over the house, however far to the right they stand, and among each other as they stand.</summary>
        private static void Sort(Soldier s)
        {
            Vector3 off = s.at - s.hall.middle;
            bool inside = Mathf.Abs(off.x) < s.hall.half && Mathf.Abs(off.z) < s.hall.half;
            s.body.Lift = inside ? Body.Depth(s.hall.middle) + InYard - Mathf.RoundToInt((off.x + off.z) * 10) - Body.Depth(s.at) : 0;
            s.body.Go(s.at);
        }
    }
}
