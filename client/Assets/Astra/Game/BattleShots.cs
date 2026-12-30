using System.Collections.Generic;
using Astra.Art;
using Astra.Sim;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// The other half of the picture of a battle: what flies, bursts and burns, and what is heard of it. Who uses which weapon stands in the ArtBook.
    /// The rules have decided long before whom a shot hits; here it only has to look as if the arrow had done it.
    /// </summary>
    internal sealed partial class BattleView
    {
        /// <summary>An arrow, a shell or a rocket on its way. Its times are steps of the battle.</summary>
        private sealed class Shot
        {
            public SpriteRenderer look;
            public Transform o;
            public ArtBook.Weapon weapon;
            /// <summary>The pictures of something that tumbles, and which of them is shown.</summary>
            public int[] cells;
            public int cell;
            public Vector3 from, to;
            /// <summary>How high its way is bent, how wide it bursts, and when it leaves the next puff of smoke, in seconds of the battle.</summary>
            public float start, length, arc, radius, puffs;
            /// <summary>How much fire there is at the muzzle, and how loudly it leaves: 0 if that has been heard already.</summary>
            public float power, loud;
            /// <summary>Whom it follows.</summary>
            public UnitNode aim;
        }

        /// <summary>So high above the ground a rocket leaves the picture and comes back into it.</summary>
        private const float Sky = 11;
        /// <summary>Seconds that something needs which is laid down and then waits there.</summary>
        private const float Laying = 0.35f;
        private const string Flames = "fx/flame";
        /// <summary>The rocket of a silo on its way up: it stands on its fire, and nothing happens where it leaves the picture.</summary>
        private static readonly ArtBook.Weapon ascent = new() { shot = "fx/rising", falls = true, smokes = true };
        /// <summary>A missile that somebody has sent for. Its blow is a matter of the battle: see Work.</summary>
        private static readonly ArtBook.Weapon descent = new() { shot = "fx/falling", falls = true, smokes = true };
        private static readonly int MostShots = Device.Weak ? 40 : 160;
        private readonly List<Shot> shots = new();
        private readonly Stack<Shot> spare = new();
        /// <summary>When something was heard or shown last that would wear out, in seconds of the battle.</summary>
        private readonly Dictionary<string, float> before = new();
        /// <summary>The town is young, and most of it is made of wood.</summary>
        private bool wooden;
        /// <summary>When the last blow fell.</summary>
        private float stirred = -10;

        private Effects Fx => app.Effects;
        private static ArtBook Book => Pictures.Book;
        private static ArtBook.Weapon Rocket => Book.Arm("building/missilesilo", 1);
        private float Seconds(float steps) => steps * runner.battle.record.tickMs / 1000f;

        /// <summary>The middle of somebody, where a shot finds them.</summary>
        private static Vector3 Middle(UnitNode n) => n.at + Vector3.up * (n.flies ? 0.15f : n.height * 0.45f);

        private static Vector3 Beside(float far)
        {
            Vector2 a = Random.insideUnitCircle * far;
            return new Vector3(a.x, 0, a.y);
        }

        /// <summary>Whether it is time for it again: once in so many seconds, however often it happens.</summary>
        private bool Again(string what, float seconds)
        {
            float clock = Clock;
            if (before.TryGetValue(what, out float last) && clock - last < seconds) return false;
            before[what] = clock;
            return true;
        }

        private static bool Due(ref float next, float clock, float pause)
        {
            if (clock < next) return false;
            next = clock + pause;
            return true;
        }

        // ---------------------------------------------------------------- who shoots

        private void Strike(BattleEvent e, int tick)
        {
            UnitNode n = units[e.who];
            Battle.Unit u = runner.battle.units[e.who];
            bool usual = e.type == u.stat.type; // rockets, or a cannon beside flames, look like those of somebody else
            ArtBook.Weapon arm = usual ? n.arm : Book.Arm("unit/" + e.type, u.stat.level);
            ArtBook.Look shot = usual ? n.shot : Book.Shot(arm, "unit/" + e.type, u.stat.level);
            float radius = (usual ? u.stat.splash : e.amount) / 1000f;
            stirred = Clock;
            Vector3 way = Spot(e.toX - e.x, e.toY - e.y);
            float far = way.magnitude;
            if (far > 0.01f) n.turn = Mathf.Atan2(way.x, way.z) * Mathf.Rad2Deg;
            bool volley = usual && u.stat.volley > 0; // each of its rockets is a strike of its own and has a place of its own
            if (!volley || Again("volley " + e.who, 1.5f)) n.body.Move("attack", Clock);
            float loud = u.stat.general ? 0.4f : 0.22f;
            int waits = !usual || arm.shot is "" or Flames ? 0 : Mathf.Min(u.stat.fires, e.steps); // a bow has to be drawn first
            if (waits == 0) App.Sound.Play(arm.strike, loud);
            if (arm.shot.Length == 0) return;
            UnitNode aim = !volley && u.targetKind == Battle.UNIT && u.target < units.Count ? units[u.target] : null;
            if (aim != null && (aim.to - Spot(e.toX, e.toY)).sqrMagnitude > 1) aim = null; // it has turned to somebody else since
            Vector3 from = Spot(e.x, e.y, n.flies ? Aloft + 0.1f : n.height * 0.5f) + (far > 0.6f ? way * (0.3f / far) : Vector3.zero);
            Loose(arm, shot, from, aim != null ? Middle(aim) : Spot(e.toX, e.toY, u.targetKind == Battle.DRONE ? Higher : arm.lies ? 0.1f : 0.45f), tick + waits, e.steps - waits, radius, aim, Mathf.Min(1.2f, 0.5f + 0.07f * u.stat.space), waits > 0 ? loud : 0, volley);
        }

        /// <summary>A tower, a catapult, a silo, or a battery that has sent up its missile.</summary>
        private void Shoot(BattleEvent e, int tick)
        {
            StructureNode n = structures[e.who];
            Battle.Structure s = runner.battle.structures[e.who];
            bool trap = s.stat.kind == "trap";
            if (trap && e.steps == 0) return; // it lay in the ground and is gone: see Spring
            stirred = Clock;
            n.body?.Face(Mathf.Atan2(e.toX - e.x, e.toY - e.y) * Mathf.Rad2Deg);
            if (!trap) App.Sound.Play(n.arm.strike, s.stat.splash > 0 ? 0.4f : 0.25f);
            float radius = s.stat.splash / 1000f;
            Vector3 to = Spot(e.toX, e.toY, 0.3f);
            if (n.arm == Rocket)
            {
                App.Sound.Play("siren", 0.4f);
                Vector3 hatch = n.at + Vector3.up * n.height * 0.5f;
                Throw(ascent, Book.Shot(ascent, "building/" + s.stat.type, s.stat.level), hatch, hatch + Vector3.up * Sky, tick, e.steps * 0.55f, 0, null);
                Throw(n.arm, n.shot, to + Vector3.up * Sky, to, tick + e.steps * 0.6f, e.steps * 0.4f, radius, null);
                return;
            }
            UnitNode aim = trap ? units.Find(o => o.to == Spot(e.toX, e.toY)) : radius == 0 && s.target >= 0 ? units[s.target] : null;
            Loose(n.arm, n.shot, n.at + Vector3.up * n.height * 0.8f, aim != null ? Middle(aim) : to, tick, e.steps, radius, aim, 0.5f + 0.2f * s.stat.size);
        }

        /// <summary>A redoubt shoots to all sides at once.</summary>
        private void Sweep(BattleEvent e, int tick)
        {
            StructureNode n = structures[e.who];
            stirred = Clock;
            App.Sound.Play(n.arm.strike, 0.3f);
            Vector3 from = n.at + Vector3.up * n.height * 0.8f;
            float reach = e.amount / 1000f;
            int most = Device.Weak ? 3 : 8;
            for (int i = 0; i < units.Count && most > 0; i++)
            {
                Battle.Unit u = runner.battle.units[i];
                if (u.side != Battle.ATTACKER || !u.Alive() || (units[i].to - n.at).sqrMagnitude > reach * reach) continue;
                Loose(n.arm, n.shot, from, Middle(units[i]), tick, 1, 0, units[i], 0.6f);
                most--;
            }
        }

        /// <summary>A tactic that comes down from the sky after a while, not at once.</summary>
        public static bool Flies(BattleRecord.TacticSlot tactic) => tactic.type == "missile";

        /// <summary>An order is on its way.</summary>
        private void Await(Order o)
        {
            if (o.kind != Order.INVOKE || runner.battle.record.tactics[o.slot] is not { } tactic || !Flies(tactic)) return;
            Vector3 at = Spot(o.x, o.y);
            float now = runner.battle.Tick() - 1 + runner.Between;
            stirred = Clock;
            App.Sound.Play("siren", 0.4f);
            Flash(at + Vector3.up * 0.12f, tactic.radius / 1000f, (int)now, Seconds(o.tick - now), new Color(1, 0.45f, 0.35f));
            Throw(descent, Book.Of(descent.shot, tactic.level), at + Vector3.up * Sky, at, now, o.tick - now, 0, null);
        }

        /// <summary>One pulse of a tactic, or of the work of a drone.</summary>
        private void Work(BattleEvent e, int tick)
        {
            Vector3 at = Spot(e.x, e.y);
            float radius = e.amount / 1000f;
            if (app.Client.Content.Directive(e.type) is { } directive)
            {
                Flash(at + Vector3.up * 0.12f, radius, tick, 0.8f, new Color(0.7f, 0.95f, 1f, 0.5f));
                if (Again(directive.side, 2.5f)) App.Sound.Play(directive.side == "attack" ? "directive-attack" : "directive-defense", 0.35f);
                return;
            }
            BattleRecord.TacticSlot tactic = runner.battle.record.tactics.Find(t => t.kind == e.type && t.radius == e.amount);
            Color c = e.type is "heal" or "mend" ? new Color(0.55f, 1f, 0.65f) : e.type == "damage" ? new Color(1f, 0.75f, 0.4f) : e.type == "lock" ? Silenced : new Color(0.95f, 0.75f, 1f);
            Flash(at + Vector3.up * 0.12f, radius, tick, 0.6f, c);
            if (tactic != null && Flies(tactic))
            {
                Burst(at, radius, true);
                return;
            }
            string sound = tactic != null && App.Sound.Has(tactic.type) ? tactic.type : e.type switch { "heal" or "mend" or "shelter" => "heal", "damage" => "barrage", "lock" => "sabotage", "turn" or "betray" => "betrayal", _ => "rally" };
            if (Again(sound, 2.5f)) App.Sound.Play(sound, 0.6f);
            if (e.type != "damage") return;
            ArtBook.Weapon shell = Book.Arm("unit/bomber", 1);
            bool once = tactic is { type: not "barrage" }; // one charge in the middle, or a rain of shells
            if (once) Burst(at, radius, true);
            for (int i = 0; i < (Device.Weak ? 2 : 5) && !once; i++)
            {
                Vector3 there = at + Beside(radius);
                Throw(shell, Book.Of(shell.shot, 1), there + Vector3.up * 5, there, tick + i * 0.5f, Steps(0.25f), 0.7f, null);
            }
        }

        // ---------------------------------------------------------------- what flies

        /// <summary>A weapon goes off: fire at its muzzle, and one thing on its way or several.</summary>
        private void Loose(ArtBook.Weapon w, ArtBook.Look picture, Vector3 from, Vector3 to, int tick, int steps, float radius, UnitNode aim, float power, float loud = 0, bool alone = false)
        {
            if (w.shot == Flames)
            {
                Fx.Stream(from, to, Mathf.Max(0.25f, Seconds(steps)));
                return;
            }
            float length = Mathf.Max(1, steps);
            Throw(w, picture, from, to, tick, length, radius, aim, power, loud);
            for (int i = 1; i < w.many && !alone && !Device.Weak; i++) Throw(w, picture, from, to + Beside(Mathf.Max(0.12f, radius * 0.7f)), tick + i * 0.7f, length, radius * 0.6f, null);
        }

        private void Throw(ArtBook.Weapon w, ArtBook.Look picture, Vector3 from, Vector3 to, float start, float length, float radius, UnitNode aim, float power = 0, float loud = 0)
        {
            if (picture == null || shots.Count >= MostShots && radius == 0)
            {
                Leave(w, from, to, power, loud);
                return;
            }
            Shot s = spare.Count > 0 ? spare.Pop() : new Shot();
            Sprite first = Pictures.Of(w == ascent && picture.cells != null ? picture.cells[1] : picture.body); // the second one has its fire
            if (s.o is null) s.o = (s.look = Pictures.Put(first, transform, Body.Above)).transform;
            s.look.sprite = first;
            s.look.flipY = false;
            s.look.enabled = false; // until it leaves
            s.o.rotation = CameraRig.Facing;
            s.o.localScale = Vector3.one * (picture.scale > 0 ? picture.scale : 1);
            Vector3 way = to - from;
            (s.weapon, s.cells, s.cell, s.from, s.to) = (w, w == ascent ? null : picture.cells, 0, from, to);
            (s.start, s.length, s.radius, s.aim, s.puffs, s.power, s.loud) = (start, Mathf.Max(0.5f, length), radius, aim, 0, power, loud);
            s.arc = w == ascent ? 0 : w.falls ? -way.y / 4 : w.lies ? 0.3f : w.high ? Mathf.Min(3.2f, (way.x * way.x + way.z * way.z) * 0.035f) : 0; // the first is a free fall
            shots.Add(s);
        }

        private void Leave(ArtBook.Weapon w, Vector3 from, Vector3 to, float power, float loud)
        {
            if (w.fires && power > 0) Fx.Muzzle(from, (to - from).normalized, power);
            if (loud > 0) App.Sound.Play(w.strike, loud);
        }

        private void MoveShots(float now, float clock, bool ended)
        {
            for (int i = shots.Count - 1; i >= 0; i--)
            {
                Shot s = shots[i];
                float share = (now - s.start) / s.length;
                if (share >= 0 && !s.look.enabled) Leave(s.weapon, s.from, s.to, s.power, s.loud);
                if (share < 1 && !ended)
                {
                    if (share >= 0) Carry(s, share, clock);
                    continue;
                }
                s.look.enabled = false;
                spare.Push(s);
                shots[i] = shots[^1];
                shots.RemoveAt(shots.Count - 1);
                if (s.aim != null) s.to = Middle(s.aim);
                s.aim = null;
                Arrive(s);
            }
        }

        /// <summary>Where it is after this share of its way. Its picture looks to the left and is turned the way it goes; what falls or tumbles is not.</summary>
        private void Carry(Shot s, float share, float clock)
        {
            if (s.aim is { gone: false }) s.to = Middle(s.aim);
            ArtBook.Weapon w = s.weapon;
            if (w.lies) share = Mathf.Min(1, share * Seconds(s.length) / Laying);
            if (w == ascent) share *= share; // it gathers speed
            Vector3 way = s.to - s.from, at = s.from + way * share;
            at.y += 4 * s.arc * share * (1 - share);
            s.o.position = at;
            if (s.cells != null)
            {
                int cell = (int)(clock * 16) % s.cells.Length;
                if (cell != s.cell) s.look.sprite = Pictures.Of(s.cells[s.cell = cell]);
            }
            else if (!w.falls && !w.lies && (s.arc > 0 || s.aim != null || !s.look.enabled))
            {
                way.y += 4 * s.arc * (1 - 2 * share);
                Vector3 seen = Quaternion.Inverse(CameraRig.Facing) * way;
                s.o.rotation = CameraRig.Facing * Quaternion.Euler(0, 0, Mathf.Atan2(seen.y, seen.x) * Mathf.Rad2Deg - 180);
                s.look.flipY = seen.x > 0;
            }
            s.look.enabled = true;
            if (w.smokes && Due(ref s.puffs, clock, 0.05f)) Fx.Trail(at, w == ascent || w == descent || w == Rocket ? 2.4f : 1);
        }

        private void Arrive(Shot s)
        {
            ArtBook.Weapon w = s.weapon;
            if (w.mends) return;
            if (w.bursts) Burst(s.to, s.radius > 0 ? s.radius : 0.5f, w == Rocket);
            else if (s.radius > 0) // a rock that breaks
            {
                Fx.Chips(s.to, false, 4);
                Fx.Dust(s.to, s.radius);
                App.Sound.Play("hit", 0.3f);
            }
            else if (w.fires) Fx.Clash(s.to);
        }

        private void Burst(Vector3 at, float radius, bool huge)
        {
            if (huge) Fx.Devastate(at, radius);
            else Fx.Blast(at, radius);
            App.Sound.Play(huge ? "impact" : "boom", huge ? 0.7f : Mathf.Min(0.5f, 0.15f + 0.15f * radius));
            if (huge) app.Rig.Shake(0.35f);
        }

        // ---------------------------------------------------------------- who is hit

        /// <summary>Whoever is hit lights up, but not more often than this: under constant fire nobody would see any more what it is.</summary>
        private const float Flashes = 0.4f;

        private void Hit(BattleEvent e)
        {
            StructureNode n = structures[e.who];
            stirred = Clock;
            if (Due(ref n.lit, stirred, Flashes)) n.flash = 1;
            App.Sound.Play("hit", 0.15f);
            Vector3 at = n.at + Vector3.up * n.height * 0.4f;
            if (Due(ref n.chips, stirred, 0.35f)) Fx.Chips(at, wooden, 2);
            if (n.spills.Length > 0 && Due(ref n.loses, stirred, 0.7f)) Fx.Spill(n.spills, at, Device.Weak ? 1 : 3);
        }

        /// <summary>What it is made of tells how somebody falls.</summary>
        private void Down(BattleEvent e)
        {
            UnitNode n = units[e.who];
            stirred = Clock;
            Vector3 at = Spot(e.x, e.y, n.flies ? Aloft : 0);
            switch (n.made)
            {
                case "wood" or "machine" or "plane":
                    Fx.Wreck(at, Mathf.Clamp(n.height * 0.8f, 0.6f, 1.6f));
                    App.Sound.Play("falls-machine", 0.35f);
                    break;
                case "decoy":
                    Fx.Chips(at + Vector3.up * 0.4f, true, 4);
                    App.Sound.Play("crash", 0.25f);
                    break;
                default:
                    Fx.Vanish(at);
                    string sound = n.made is "mail" or "" ? "falls-man" : "falls-" + n.made;
                    App.Sound.Play(sound, sound == "falls-man" ? 0.25f : 0.45f);
                    break;
            }
        }

        private void Mend(UnitNode n)
        {
            n.mended = 1;
            if (Due(ref n.crosses, Clock, 0.6f)) Fx.Heal(n.at + Vector3.up * (n.height + 0.1f));
        }

        private void Spring(BattleEvent e, int tick)
        {
            StructureNode trap = structures[e.who];
            if (trap.down) return;
            trap.sprung = true;
            trap.hidden = false;
            trap.body.gameObject.SetActive(true);
            trap.body.Spring();
            trap.height = trap.body.Height;
            App.Sound.Play(trap.arm.strike, 0.6f);
            if (trap.arm.bursts && e.steps == 0) Fx.Blast(trap.at, e.amount / 1000f); // the sound has the bang in it
            else Fx.Dust(trap.at, 1);
            if (runner.battle.structures[e.who].stat.alert > 0) Raise("sign/rally", trap.at, tick, 1.4f);
        }

        // ---------------------------------------------------------------- what goes on

        /// <summary>A building burns while it has less than this share of what it can bear, in percent, as the research has it. The fires are heard as one.</summary>
        private const int Burns = 80;

        private void Burn(float clock, bool ended)
        {
            Battle b = runner.battle;
            int burning = 0;
            for (int i = 0; i < structures.Count && !ended; i++)
            {
                StructureNode n = structures[i];
                Battle.Structure s = b.structures[i];
                if (n.down || s.hp * 100L >= s.stat.hp * (long)Burns || !s.Counts()) continue;
                burning++;
                if (!Due(ref n.burns, clock, Effects.Flickers)) continue;
                (float x, float z) = Yard.Of(s.stat.type)?.house ?? (0, 0); // a yard does not burn
                Fx.Burn(i, n.at + new Vector3(x, 0, z), s.stat.size, n.height);
            }
            App.Sound.Loop("fire", Mathf.Min(0.35f, burning * 0.07f));
        }

        /// <summary>The noise of the whole field, as long as there is a fight, by how many still attack.</summary>
        private void Murmur()
        {
            if (Clock - stirred > 3 || runner.battle.Ended()) return;
            int alive = 0;
            foreach (Battle.Unit u in runner.battle.units)
                if (u.side == Battle.ATTACKER && u.Alive()) alive++;
            if (alive > 10) App.Sound.Noise(alive < 20 ? "noise-small" : alive < 40 ? "noise-medium" : "noise-large", 0.16f);
        }
    }
}
