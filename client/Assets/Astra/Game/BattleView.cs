using System.Collections.Generic;
using System.Linq;
using Astra.Art;
using Astra.Rules;
using Astra.Sim;
using Unity.Profiling;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// A battle as a picture. It reads the computed battle and draws the moment between the last two steps;
    /// nothing here can change how the battle goes. All movement is timed by battle time, so a replay at
    /// four times the speed, or a stall, needs no special care. What flies and bursts is in BattleShots.
    /// </summary>
    internal sealed partial class BattleView : MonoBehaviour
    {
        private sealed class StructureNode
        {
            public Body body;
            /// <summary>Around a building that is being upgraded, or null.</summary>
            public Body scaffold;
            public HealthBar health;
            public Vector3 at;
            public float height, flash;
            public bool down, sprung;
            /// <summary>What hangs over it: it is marked, or silenced.</summary>
            public SpriteRenderer sign;
            public string hangs = "";
            public int openUntil;
            /// <summary>A trap that nobody sees.</summary>
            public bool hidden;
            public ArtBook.Weapon arm;
            public ArtBook.Look shot;
            /// <summary>What falls out of it when it is hit: coins, food or oil.</summary>
            public string spills = "";
            /// <summary>Not before then the next flash, splinters, coins and tongues of flame, in seconds of the battle.</summary>
            public float lit, chips, loses, burns;
            /// <summary>Until this step of the battle crossed swords hang over it.</summary>
            public float crossed;
        }

        private sealed class UnitNode
        {
            public Body body;
            public HealthBar health;
            public Vector3 from, to, at = Vector3.down;
            public float turn, flash, mended, height;
            public bool gone, flies;
            /// <summary>Of a flyer, on the ground below it; and of a helicopter how far away others can get down from it.</summary>
            public GameObject shadow, ring;
            public ArtBook.Weapon arm;
            public ArtBook.Look shot;
            /// <summary>What it is made of: see ArtBook.Made. Hooves, wheels and tracks raise dust.</summary>
            public string made;
            public bool dusty;
            /// <summary>Not before then the next flash, dust and sign that it is healed, in seconds of the battle.</summary>
            public float lit, dusts, crosses;
            /// <summary>Its first target has been shown. And until this step of the battle crossed swords hang over itself.</summary>
            public bool aimed;
            public float crossed;
        }

        private sealed class DroneNode
        {
            public Body body;
            public GameObject ring;
            public Vector3 from, to;
            public float turn, height;
            /// <summary>What it does just now hangs above it, for everybody to see.</summary>
            public SpriteRenderer sign;
            public string hangs = "";
            public HealthBar health;
        }

        /// <summary>A sign that rises, or a ring that grows and goes.</summary>
        private sealed class Moving
        {
            public Transform o;
            /// <summary>Where it waits for its next turn. Null for what is seldom seen: that goes for good.</summary>
            public Stack<Moving> home;
            public Renderer look;
            public Vector3 from, to;
            public float start, length, grow;
        }

        /// <summary>For the trial on phones: how long the battle takes to compute, to show what has happened in a step, and to move everybody in a picture.</summary>
        internal static readonly ProfilerMarker Computing = new("Astra.Computing"), Showing = new("Astra.Showing"), Moves = new("Astra.Moving");
        /// <summary>How high flyers are drawn. The rules know only that they fly.</summary>
        private const float Aloft = 1.7f, Higher = 2.7f; // the picture of a drone has its height and its shadow in it already
        /// <summary>A gate opens for whoever is so near, in thousandths of a tile, and closes so many steps later.</summary>
        private const int GateNear = 1500, GateSteps = 5;
        private static readonly Color Marked = new(1f, 0.72f, 0.6f), Silenced = new(0.6f, 0.68f, 0.95f), Turned = new(0.86f, 0.68f, 1f), Hastened = new(1f, 0.85f, 1f), Sheltered = new(1f, 0.93f, 0.62f),
            Mended = new(0.6f, 1f, 0.68f);
        private readonly List<StructureNode> structures = new();
        private readonly List<UnitNode> units = new();
        private readonly List<DroneNode> drones = new();
        private readonly List<int> gates = new();
        /// <summary>The unique troops of the defender's nation, which come out of the Command Post, and those of many nations whom a wonder sends. All other guards look the same everywhere.</summary>
        private readonly Dictionary<BattleRecord.UnitStat, string> posted = new();
        /// <summary>Whom allies have sent, on either side, and the nation of whoever has sent them.</summary>
        private readonly Dictionary<BattleRecord.UnitStat, string> lent = new();
        private readonly List<Moving> moving = new();
        /// <summary>Rings that have done their work and wait for the next one.</summary>
        private readonly Stack<Moving> rings = new();
        private readonly Dictionary<(int, int), Body> walls = new();
        private App app;
        private BattleRunner runner;
        /// <summary>One's own side has defended itself here. Then every trap is shown, and the attackers are the foes.</summary>
        private bool defended;
        private GameObject closed;
        private float closedLeft;

        public static BattleView Make(App app, BattleRunner runner, bool defended)
        {
            BattleView v = new GameObject("Battle").AddComponent<BattleView>();
            v.app = app;
            v.runner = runner;
            v.defended = defended;
            foreach (Battle.Structure s in runner.battle.structures)
            {
                if (s.stat.kind == "core") v.wooden = s.stat.level < 5;
                if (s.stat.opens) v.gates.Add(v.structures.Count);
                v.structures.Add(v.Build(s));
            }
            Body.JoinAll(v.walls);
            v.LayRoads();
            v.GrowWoods();
            BattleRecord r = runner.battle.record;
            HashSet<int> own = new(r.army.Select(a => a.stat)); // who may come onto the field soon, so that nobody has to wait for their pictures in the middle of the fight
            foreach (BattleRecord.StructureStat s in r.structures)
                foreach (BattleRecord.GuardGroup g in s.guards.Where(g => g.role != Donated).Concat(s.avengers.Where(g => g.nation != ""))) v.posted[r.unitStats[g.stat]] = g.nation == "" ? r.defenderNation : g.nation;
            foreach (BattleRecord.ArmySlot a in r.army.Where(a => a.nation != "")) v.lent[r.unitStats[a.stat]] = a.nation;
            foreach (BattleRecord.GuardGroup g in r.structures.SelectMany(s => s.guards).Where(g => g.role == Donated && g.nation != "")) v.lent[r.unitStats[g.stat]] = g.nation;
            for (int i = 0; i < r.unitStats.Count; i++)
            {
                (string nation, string unit, int level) = v.Looks(r.unitStats[i], own.Contains(i));
                Pictures.Ahead(Book.Role("unit/" + unit, nation), level);
            }
            if (!defended) Pictures.Ahead("scene/rubble", 3);
            runner.Stepped += v.AfterStep;
            runner.Announced += v.Await;
            return v;
        }

        private static Vector3 Spot(int x, int y, float high = 0) => new(x / 1000f, high, y / 1000f);

        /// <summary>Everybody wears the colour of their side as the viewer sees it: attackers are foes only for whoever was attacked.</summary>
        private bool Foe(int side) => side == Battle.ATTACKER == defended;

        /// <summary>Roads are nothing to fight for: they only show whose town it is.</summary>
        private void LayRoads()
        {
            BattleRecord r = runner.battle.record;
            Dictionary<(int, int), Body> roads = new();
            Content.BuildingDef def = app.Client.Content.Building(Land.ROAD);
            foreach (int tile in r.roads)
                roads[(tile % r.gridSize, tile / r.gridSize)] = Nations.PutBuilding(r.defenderNation, def, r.paved, 0, transform, new Vector3(tile % r.gridSize + 0.5f, 0, tile / r.gridSize + 0.5f));
            Body.JoinRoads(roads);
        }

        /// <summary>Land that the town has not cleared looks as it does at home. Nobody can land there, or only beside the open land.</summary>
        private void GrowWoods()
        {
            BattleRecord r = runner.battle.record;
            if (r.land.Length == 0) return;
            int across = (r.gridSize - 2 * r.margin) / r.plot;
            for (int plot = 0; plot < across * across; plot++)
                if (!r.land.Contains(plot))
                    Stage.Overgrown(transform, plot, new Vector3(r.margin + (plot % across + 0.5f) * r.plot, 0, r.margin + (plot / across + 0.5f) * r.plot), r.plot);
        }

        private StructureNode Build(Battle.Structure s)
        {
            Vector3 at = new(s.stat.x + s.stat.size / 2f, 0, s.stat.y + s.stat.size / 2f);
            Content.BuildingDef def = app.Client.Content.Building(s.stat.type);
            string nation = runner.battle.record.defenderNation;
            (Body body, Body scaffold) = s.stat.busy ? Nations.PutWorks(nation, def, s.stat.level, s.stat.begun, s.stat.turn, transform, at, !defended)
                : (Nations.PutBuilding(nation, def, s.stat.level, s.stat.turn, transform, at, !defended), null);
            bool hidden = s.stat.kind == "trap" && !defended;
            if (hidden) body.gameObject.SetActive(false);
            if (scaffold != null)
            {
                scaffold.Lift = 2;
                scaffold.Sort();
            }
            if (s.stat.kind == "wall") Body.Enter(walls, def, s.stat.turn, s.stat.x, s.stat.y, body);
            int most = 0;
            for (int i = 1; i < s.stat.loot.Length; i++)
                if (s.stat.loot[i] > s.stat.loot[most]) most = i;
            string gun = "building/" + s.stat.type;
            int age = s.stat.level;
            if (s.stat.damage > 0 && !Book.fighters.ContainsKey(gun)) // the cannon of a Parliament or a Japanese Town Center: it has the damage of a Tower and shoots like one
            {
                gun = "building/tower";
                age = app.Client.Content.Building("tower").levels.Count(l => l.era <= def.At(s.stat.level).era);
            }
            ArtBook.Weapon arm = Book.Arm(gun, age);
            return new StructureNode
            {
                body = body, scaffold = scaffold, at = at, height = body.Height, hidden = hidden, arm = arm, shot = Book.Shot(arm, gun, age),
                spills = s.stat.loot[most] > 0 ? Effects.Bit(app.Client.Content.resources[most].id) : "",
                health = new HealthBar(transform, Mathf.Max(0.8f, s.stat.size * 0.55f), new Color(1f, 0.75f, 0.35f)),
            };
        }

        // ---------------------------------------------------------------- after every step

        private void AfterStep()
        {
            using ProfilerMarker.AutoScope _ = Showing.Auto();
            Battle b = runner.battle;
            for (int i = 0; i < b.units.Count; i++)
            {
                Battle.Unit u = b.units[i];
                Vector3 at = Spot(u.x, u.y);
                if (i == units.Count) units.Add(Enter(u, at));
                UnitNode n = units[i];
                n.from = n.to;
                n.to = at;
                Vector3 way = n.to - n.from;
                if (way.sqrMagnitude > 0.0004f && b.Tick() >= u.thrownUntil) n.turn = Mathf.Atan2(way.x, way.z) * Mathf.Rad2Deg; // whoever is thrown back slides as he stands
                if (n.ring != null) n.ring.SetActive(b.BringsMore(u));
            }
            for (int i = 0; i < units.Count; i++)
                if (!units[i].aimed && b.units[i].side == Battle.ATTACKER) Cross(units[i], b.units[i], b.Tick() - 1);
            foreach (BattleEvent e in b.events) Show(e, b.Tick() - 1);
            for (int i = 0; i < b.structures.Count; i++)
                if (!b.structures[i].Alive() && !structures[i].down) Fall(structures[i], b.structures[i]); // a decoy that is worn out
            MoveDrones();
            if (b.Tick() % 2 == 0) MoveGates();
            if (b.Tick() % 8 == 0) Murmur();
        }

        private void MoveDrones()
        {
            Battle b = runner.battle;
            for (int i = 0; i < b.drones.Count; i++)
            {
                Battle.Drone d = b.drones[i];
                if (i == drones.Count) drones.Add(new DroneNode());
                DroneNode n = drones[i];
                Vector3 at = Spot(d.x, d.y);
                if (!d.up)
                {
                    if (n.body == null) continue;
                    Destroy(n.body.gameObject);
                    Destroy(n.ring);
                    if (n.sign != null) Destroy(n.sign.gameObject);
                    n.health.Remove();
                    n.body = null;
                    continue;
                }
                bool attacks = d.stat.side == Battle.ATTACKER;
                if (n.body == null)
                {
                    n.body = Body.Put("unit/drone", d.stat.level, 1, transform, at, Foe(d.stat.side));
                    n.body.Rest = "walk";
                    n.height = n.body.HeightIn("walk");
                    n.body.Lift = 300; // over the houses that stand before it
                    n.ring = Marks.Ring(transform, at, d.stat.radius / 1000f, Foe(d.stat.side) ? new Color(1f, 0.6f, 0.45f, 0.8f) : new Color(0.55f, 0.9f, 1f, 0.8f));
                    n.from = n.to = at;
                    n.health = new HealthBar(transform, 0.9f, Foe(d.stat.side) ? new Color(1f, 0.75f, 0.35f) : new Color(0.55f, 0.9f, 0.45f));
                }
                n.from = n.to;
                n.to = at;
                Vector3 way = n.to - n.from;
                if (way.sqrMagnitude > 0.0004f) n.turn = Mathf.Atan2(way.x, way.z) * Mathf.Rad2Deg;
                bool works = d.stat.directives.Count > 0 && d.waits == 0 && (d.there || !attacks);
                n.ring.SetActive(works);
                string sign = works ? "sign/" + d.stat.directives[d.turn].type : "";
                if (sign == n.hangs) continue;
                n.hangs = sign;
                if (n.sign != null) Destroy(n.sign.gameObject);
                n.sign = sign.Length == 0 ? null : Pictures.Put(Pictures.Sign(sign), transform, Body.Above + 1);
            }
        }

        /// <summary>The town's own people walk through, and so does whoever sneaks. The rules let them pass anyway; this is for the eye.</summary>
        private void MoveGates()
        {
            Battle b = runner.battle;
            foreach (int i in gates)
            {
                StructureNode n = structures[i];
                if (n.down) continue;
                int x = Mathf.RoundToInt(n.at.x * 1000), y = Mathf.RoundToInt(n.at.z * 1000);
                foreach (Battle.Unit u in b.units)
                    if (u.Alive() && !u.stat.flies && (u.side == Battle.GUARD || u.stat.sneaks) && Mathf.Abs(u.x - x) < GateNear && Mathf.Abs(u.y - y) < GateNear)
                    {
                        n.openUntil = b.Tick() + GateSteps;
                        break;
                    }
                n.body.Open(b.Tick() < n.openUntil);
            }
        }

        /// <summary>Troops that allies have sent, as the server writes it: they fight as they were taught at home.</summary>
        private const string Donated = "donated";

        /// <summary>The nation whose clothes somebody wears, and as which unit and level.</summary>
        private (string nation, string unit, int level) Looks(BattleRecord.UnitStat s, bool attacks) =>
            lent.TryGetValue(s, out string home) ? (home, s.type, s.level)
            : attacks ? (runner.battle.record.attackerNation, s.type, s.level)
            : posted.TryGetValue(s, out string nation) ? Nations.Defender(app.Client.Content, nation, s.type, s.level) : ("", s.type, s.level);

        private UnitNode Enter(Battle.Unit u, Vector3 at)
        {
            (string nation, string unit, int level) = Looks(u.stat, u.side == Battle.ATTACKER);
            Body body = Nations.PutUnit(nation, unit, level, transform, at, Foe(u.side));
            if (u.stat.flies) body.Rest = "walk"; // the pictures of a flyer at rest show it parked on the ground
            string role = "unit/" + unit, sound = "comes-" + Book.Comes(role, level), made = Book.Made(role, level);
            if (u.side == Battle.ATTACKER) App.Sound.Play(App.Sound.Has(sound) ? sound : "deploy", 0.4f);
            ArtBook.Weapon arm = Book.Arm(role, level);
            Vector3 middle = Stage.Middle;
            float turn = Mathf.Atan2(middle.x - at.x, middle.z - at.z) * Mathf.Rad2Deg;
            return new UnitNode
            {
                body = body, from = at, to = at, at = at, turn = turn, height = body.Height, flies = u.stat.flies,
                arm = arm, shot = Book.Shot(arm, role, level), made = made, dusty = !u.stat.flies && made is "rider" or "beast" or "wood" or "machine",
                shadow = u.stat.flies ? Marks.Disc(transform, at, 0.5f, new Color(0, 0, 0, 0.3f)) : null,
                ring = u.stat.brings > 0 ? Marks.Ring(transform, at, u.stat.drops / 1000f, Foe(u.side) ? new Color(1f, 0.6f, 0.45f, 0.8f) : new Color(0.55f, 0.9f, 1f, 0.8f)) : null,
                health = new HealthBar(transform, 0.7f, Foe(u.side) ? new Color(0.95f, 0.5f, 0.4f) : new Color(0.45f, 0.9f, 0.55f)),
            };
        }

        private void Show(BattleEvent e, int tick)
        {
            switch (e.kind)
            {
                case BattleEventKind.STRIKE:
                    Strike(e, tick);
                    break;
                case BattleEventKind.SHOT:
                case BattleEventKind.LOB:
                    Shoot(e, tick);
                    break;
                case BattleEventKind.BURST:
                    // whatever has flown there shows it itself; this is for a scout plane that marks what lies below it, and for blows that reach far around
                    if (e.who >= 0 && units[e.who].arm.shot.Length == 0) Flash(Spot(e.x, e.y, 0.1f), Mathf.Max(0.5f, e.amount / 1000f), tick, 0.4f, new Color(1f, 0.85f, 0.6f, 0.6f));
                    break;
                case BattleEventKind.PULSE:
                    if (e.who >= 0) Sweep(e, tick);
                    else Work(e, tick);
                    break;
                case BattleEventKind.STRUCTURE_HIT:
                    Hit(e);
                    break;
                case BattleEventKind.STRUCTURE_DOWN:
                    Fall(structures[e.who], runner.battle.structures[e.who]);
                    break;
                case BattleEventKind.UNIT_HIT:
                    stirred = Clock;
                    if (Due(ref units[e.who].lit, stirred, Flashes)) units[e.who].flash = 1;
                    string hurt = units[e.who].made switch { "wood" or "machine" or "plane" or "decoy" => "wood", "man" => "man", "beast" => "beast", _ => "mail" };
                    if (Random.value < 0.25f) App.Sound.Play("hurts-" + hurt, 0.1f);
                    break;
                case BattleEventKind.UNIT_MENDED:
                    Mend(units[e.who]);
                    break;
                case BattleEventKind.UNIT_DOWN:
                    Down(e);
                    break;
                case BattleEventKind.SPRUNG:
                    Spring(e, tick);
                    break;
                case BattleEventKind.RALLY:
                    Raise("sign/rally", Spot(e.x, e.y), tick, 2.2f);
                    Flash(Spot(e.x, e.y, 0.1f), 1.6f, tick, 0.8f, new Color(1f, 0.9f, 0.45f));
                    App.Sound.Play("rally", 0.5f);
                    break;
                case BattleEventKind.TURNED:
                    Flash(Spot(e.x, e.y, 0.1f), 0.7f, tick, 0.5f, Turned);
                    break;
                case BattleEventKind.DRONE_DOWN:
                    Fx.Wreck(Spot(e.x, e.y, Higher), 1.2f);
                    App.Sound.Play("boom", 0.5f);
                    break;
            }
        }

        private void Fall(StructureNode n, Battle.Structure s)
        {
            n.down = true;
            stirred = Clock;
            bool remains = n.body.Remain();
            Destroy(n.body.gameObject);
            n.body = null;
            if (n.scaffold != null) Destroy(n.scaffold.gameObject);
            if (n.sign != null) Destroy(n.sign.gameObject);
            if (s.stat.kind == "wall")
            {
                if (!remains) Body.Put("scene/rubble", 1, 1, transform, n.at).LieDown();
                Body.Enter(walls, app.Client.Content.Building(s.stat.type), s.stat.turn, s.stat.x, s.stat.y, null);
                Body.JoinAll(walls);
                Fx.Chips(n.at + Vector3.up * 0.3f, wooden, 4);
                App.Sound.Play("crash", 0.2f);
            }
            if (!s.Counts())
            {
                Fx.Dust(n.at, 1);
                return;
            }
            if (!remains) Body.Put("scene/rubble", s.stat.size, s.stat.size, transform, n.at).LieDown(); // there is one for every size
            Fx.Collapse(n.at, s.stat.size, wooden);
            if (n.spills.Length > 0) Fx.Fountain(n.spills, n.at + Vector3.up * 0.4f, Device.Weak ? 3 : 9);
            app.Rig.Shake(s.stat.kind == "core" ? 0.5f : 0.12f);
            App.Sound.Play("crash", s.stat.kind == "core" ? 0.9f : 0.5f);
        }

        /// <summary>Whoever attacks has found a target for the first time: crossed swords show it. There are never two pairs over the same target.</summary>
        private void Cross(UnitNode n, Battle.Unit u, int tick)
        {
            const float Shown = 1;
            if (!u.Alive() || u.rallying || u.stat.heals || u.targetKind is not (Battle.STRUCTURE or Battle.UNIT)) return;
            n.aimed = true;
            Vector3 over;
            if (u.targetKind == Battle.STRUCTURE)
            {
                StructureNode s = structures[u.target];
                if (tick < s.crossed) return;
                s.crossed = tick + Steps(Shown);
                over = s.at + Vector3.up * s.height;
            }
            else
            {
                UnitNode t = units[u.target];
                if (tick < t.crossed) return;
                t.crossed = tick + Steps(Shown);
                over = t.to + Vector3.up * (t.height + (t.flies ? Aloft : 0));
            }
            Raise("sign/fact-damage", over - Vector3.up, tick, Shown, new Color(1, 0.5f, 0.12f));
        }

        /// <summary>A sign that stands in the air for a while.</summary>
        private void Raise(string sign, Vector3 at, int tick, float seconds, Color? ink = null)
        {
            SpriteRenderer r = Pictures.Put(Pictures.Sign(sign), transform, Body.Bars + 2);
            r.color = ink ?? Color.white;
            Vector3 up = at + Vector3.up * 1.6f;
            r.transform.position = up;
            moving.Add(new Moving { o = r.transform, from = up, to = up + Vector3.up * 0.5f, start = tick, length = Steps(seconds) });
        }

        /// <summary>What hangs over a building for as long as it is marked or silenced.</summary>
        private void Hang(StructureNode n, string sign)
        {
            if (n.hangs == sign) return;
            n.hangs = sign;
            if (n.sign != null) Destroy(n.sign.gameObject);
            n.sign = null;
            if (sign.Length == 0) return;
            n.sign = Pictures.Put(Pictures.Sign(sign), transform, Body.Above);
            n.sign.transform.localScale = Vector3.one * 0.8f;
            n.sign.transform.position = n.at + Vector3.up * (n.height + 0.7f);
        }

        private void Flash(Vector3 at, float radius, int tick, float seconds, Color c)
        {
            Moving m = rings.Count > 0 ? rings.Pop() : new Moving { home = rings };
            moving.Add(m);
            (m.from, m.to, m.start, m.length, m.grow) = (at, at, tick, Steps(seconds), radius);
            if (m.o is null)
            {
                m.o = Marks.Ring(transform, at, 0.05f, c, Body.Above - 1).transform;
                m.look = m.o.GetComponent<MeshRenderer>();
            }
            else Solids.Colour(m.o.gameObject, c);
            m.look.enabled = true;
            m.o.position = at;
            m.o.localScale = new Vector3(0.05f, 1, 0.05f);
        }

        private float Steps(float seconds) => seconds * 1000 / runner.battle.record.tickMs;

        /// <summary>Seconds of battle time: what moves people keeps step with a replay at any speed.</summary>
        private float Clock => (runner.battle.Tick() - 1 + runner.Between) * runner.battle.record.tickMs / 1000f;

        // ---------------------------------------------------------------- every frame

        private void Update()
        {
            using ProfilerMarker.AutoScope _ = Moves.Auto();
            Battle b = runner.battle;
            float between = runner.Between, now = b.Tick() - 1 + between, dt = Time.deltaTime, clock = Clock;
            int tick = b.Tick();
            bool ended = b.Ended();
            for (int i = 0; i < units.Count; i++)
            {
                UnitNode n = units[i];
                if (n.gone) continue;
                Battle.Unit u = b.units[i];
                if (!u.Alive())
                {
                    n.gone = true;
                    Destroy(n.body.gameObject);
                    if (n.shadow != null) Destroy(n.shadow);
                    if (n.ring != null) Destroy(n.ring);
                    n.health.Remove();
                    continue;
                }
                Vector3 at = Vector3.Lerp(n.from, n.to, between);
                bool walking = !ended && (n.to - n.from).sqrMagnitude > 0.0004f && tick >= u.thrownUntil;
                if (walking || !n.body.Striking) n.body.Move(walking ? "walk" : n.body.Rest, clock);
                if (n.shadow is not null)
                {
                    if (!walking && u.side == Battle.GUARD && !n.body.Striking) // an interceptor that waits flies round and round
                    {
                        float round = clock * 1.6f + i;
                        at += new Vector3(Mathf.Sin(round), 0, Mathf.Cos(round)) * 0.9f;
                        n.turn = round * Mathf.Rad2Deg + 90;
                    }
                    n.shadow.transform.position = at;
                    if (n.ring != null) n.ring.transform.position = at;
                    at.y = Aloft + Mathf.Sin(clock * 2 + i) * 0.08f;
                }
                if (at != n.at) n.body.Go(n.at = at);
                if (walking && n.dusty && Due(ref n.dusts, clock, 0.32f)) Fx.Dust(at, 0.55f);
                n.body.Face(n.turn);
                n.body.Animate(clock);
                n.mended = Mathf.Max(0, n.mended - dt * 3);
                Color skin = u.turnedUntil > tick ? Turned : u.shelterUntil > tick ? Sheltered : u.boostUntil > tick || u.rushUntil > tick ? Hastened : Color.white;
                n.flash = Tinted(n.body, n.flash, dt, n.mended > 0 ? Color.Lerp(skin, Mended, n.mended) : skin);
                at.y += n.height + 0.2f;
                n.health.Show(at, u.hp, u.stat.hp);
            }
            for (int i = 0; i < structures.Count; i++)
            {
                StructureNode n = structures[i];
                Battle.Structure s = b.structures[i];
                n.health.Show(n.at + Vector3.up * (n.height + 0.25f), s.hp, s.stat.hp);
                if (n.down) continue;
                if (!defended && !n.sprung && s.stat.kind == "trap" && n.hidden == Seen(s))
                {
                    n.hidden = !n.hidden;
                    n.body.gameObject.SetActive(!n.hidden);
                }
                bool silenced = s.lockedUntil > tick && !ended, marked = s.markedUntil > tick && !ended;
                string sign = n.hidden ? "" : silenced ? "sign/lock" : marked ? "sign/flag" : "";
                bool changes = sign != n.hangs;
                Hang(n, sign);
                if (n.flash > 0 || changes) n.flash = Tinted(n.body, n.flash, dt, silenced ? Silenced : marked ? Marked : Color.white);
            }
            for (int i = 0; i < drones.Count; i++)
            {
                DroneNode n = drones[i];
                if (n.body == null) continue;
                Vector3 at = Vector3.Lerp(n.from, n.to, between);
                n.ring.transform.position = at;
                at.y = 0.1f + Mathf.Sin(clock * 1.7f) * 0.1f;
                n.body.Go(at);
                if (n.sign != null) n.sign.transform.position = at + Vector3.up * (n.height + 0.7f);
                n.health.Show(at + Vector3.up * (n.height + 0.2f), b.drones[i].hp, b.drones[i].stat.hp);
                n.body.Face(n.turn);
                n.body.Move("walk", clock);
                n.body.Animate(clock);
            }
            for (int i = moving.Count - 1; i >= 0; i--)
            {
                Moving m = moving[i];
                float share = (now - m.start) / m.length;
                if (share >= 1 || ended)
                {
                    if (m.home == null) Destroy(m.o.gameObject);
                    else
                    {
                        m.look.enabled = false;
                        m.home.Push(m);
                    }
                    moving[i] = moving[^1]; // the order in here means nothing
                    moving.RemoveAt(moving.Count - 1);
                    continue;
                }
                share = Mathf.Max(0, share);
                if (m.grow > 0) m.o.localScale = new Vector3(m.grow, 1, m.grow) * Mathf.Sqrt(Mathf.Max(0.01f, share));
                if (m.from != m.to) m.o.position = Vector3.Lerp(m.from, m.to, share);
            }
            MoveShots(now, clock, ended);
            Burn(clock, ended);
            if (closed != null && (closedLeft -= dt) <= 0) Destroy(closed);
        }

        /// <summary>A hidden trap below the attacker's Eagle Eye.</summary>
        private bool Seen(Battle.Structure s) => s.auras[Battle.ATTACKER] is { } a && a.by.locks && a.until > runner.battle.Tick();

        private static float Tinted(Body o, float flash, float dt, Color c)
        {
            flash = Device.Weak ? 0 : Mathf.Max(0, flash - dt * 7); // a weak phone does without
            o.Tint(c, flash * 0.55f);
            return flash;
        }

        /// <summary>Shows for a moment where nobody can be sent in.</summary>
        public void ShowClosedGround()
        {
            closedLeft = 1.2f;
            if (closed != null) return;
            closed = new GameObject("Closed ground");
            closed.transform.SetParent(transform, false);
            Astra.Art.Mold m = new();
            Astra.Art.Paint p = new(1, 1, 1, 1);
            int grid = runner.battle.record.gridSize;
            for (int x = 0; x < grid; x++)
                for (int y = 0; y < grid; y++)
                    if (!runner.battle.CanDeployAt(x * 1000 + 500, y * 1000 + 500)) m.Block(x + 0.5f, 0.01f, y + 0.5f, 0.9f, 0.01f, 0.9f, p);
            const float Edge = 4; // the strip up to the wood looks like open ground, but the field has ended
            for (int side = 0; side < 2; side++)
            {
                float beside = side == 0 ? -Edge / 2 : grid + Edge / 2;
                m.Block(beside, 0.01f, grid / 2f, Edge - 0.1f, 0.01f, grid + 2 * Edge, p);
                m.Block(grid / 2f, 0.01f, beside, grid - 0.1f, 0.01f, Edge - 0.1f, p);
            }
            GameObject o = Solids.PutMark(Solids.ToMesh(m, "closed"), closed.transform, Vector3.zero, new Color(1f, 0.25f, 0.2f, 0.35f), Body.OnFloor);
            closed.AddComponent<Owned>().mesh = o.GetComponent<MeshFilter>().sharedMesh;
        }

        /// <summary>Frees a mesh that is made for one moment only.</summary>
        private sealed class Owned : MonoBehaviour
        {
            public Mesh mesh;
            private void OnDestroy() => Destroy(mesh);
        }

        private void OnDestroy()
        {
            if (runner != null)
            {
                runner.Stepped -= AfterStep;
                runner.Announced -= Await;
            }
            if (App.Sound != null) App.Sound.Loop("fire", 0); // it goes first when the whole game is closed
        }
    }
}
