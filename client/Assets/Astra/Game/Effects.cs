using System.Collections.Generic;
using Astra.Art;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// Smoke, fire, sparks, splinters and coins, in a battle as in the town. Every kind is one particle system, so that hundreds of them cost hardly
    /// more than a few. There is a budget for every picture, a smaller one on a weak phone: what does not fit is left out, for no rule knows of it.
    /// </summary>
    internal sealed class Effects : MonoBehaviour
    {
        /// <summary>How one kind behaves, and the system that shows it once it has been needed.</summary>
        private sealed class Kind
        {
            public readonly int most, turns, order;
            public readonly float from, to, fades, pull;
            public readonly bool glows;
            public ParticleSystem system;
            /// <summary>The width of its picture in the world.</summary>
            public float width;

            /// <summary>Whose picture it uses, if it has none of its own.</summary>
            public readonly string like;

            /// <summary>At most so many at once; it grows from one share of its size to another, begins to fade after a share of its life, is pulled down, and tumbles so many times.</summary>
            public Kind(int most, float from, float to, float fades, bool glows = false, float pull = 0, int turns = 1, int order = Body.Above + 2, string like = null) =>
                (this.most, this.from, this.to, this.fades, this.glows, this.pull, this.turns, this.order, this.like) = (most, from, to, fades, glows, pull, turns, order, like);
        }

        private readonly Dictionary<string, Kind> kinds = new()
        {
            ["smoke"] = new(110, 0.45f, 1.25f, 0.15f, order: Body.Above + 1), ["chimney"] = new(20, 0.35f, 1.1f, 0.25f, order: Body.Above - 2, like: "smoke"), ["puff"] = new(70, 0.4f, 1.1f, 0.1f, order: Body.Above - 2), ["fire"] = new(60, 0.5f, 1.15f, 0.35f),
            ["flame"] = new(240, 1, 0.4f, 0.4f, true), ["blast"] = new(30, 0.4f, 1.15f, 0.5f), ["spark"] = new(60, 0.5f, 1, 0.35f, true), ["star"] = new(60, 0.75f, 1.1f, 0.3f, true),
            ["shrapnel"] = new(40, 1, 0.7f, 0.5f, true), ["scorch"] = new(24, 1, 1, 0.6f, order: Body.OnFloor + 1), ["cross"] = new(80, 0.7f, 1, 0.5f), ["glow"] = new(90, 0.6f, 1.3f, 0.25f, true),
            ["sparkle"] = new(50, 0.6f, 1, 0.4f, true), ["chip"] = new(90, 1, 0.9f, 0.8f, pull: 9, turns: 2), ["splinter"] = new(90, 1, 0.9f, 0.8f, pull: 9, turns: 2),
            ["scrap"] = new(40, 1, 0.9f, 0.8f, pull: 9, turns: 3), ["leaf"] = new(50, 1, 1, 0.7f, pull: 2.2f), ["confetti"] = new(150, 1, 0.9f, 0.7f, pull: 2.4f),
            ["ember"] = new(210, 1, 0.45f, 0.45f, true, 1.8f, like: "sparkle"),
            ["coin"] = new(60, 1, 1, 0.8f, pull: 9, turns: 2), ["meat"] = new(60, 1, 1, 0.8f, pull: 9, turns: 2), ["drop"] = new(60, 1, 0.8f, 0.8f, pull: 9),
            ["fruit"] = new(60, 1, 1, 0.8f, pull: 9, turns: 2), ["ruby"] = new(30, 1, 1, 0.8f, pull: 9, turns: 2), ["crown"] = new(30, 1, 1, 0.8f, pull: 9, turns: 2),
        };

        private static readonly Color Flash = new(1, 0.86f, 0.55f), Blaze = new(1, 0.42f, 0.1f, 0.85f), Powder = new(0.86f, 0.85f, 0.82f, 0.5f), Soot = new(0.3f, 0.28f, 0.27f, 0.55f),
            Rubble = new(0.74f, 0.69f, 0.6f, 0.75f), Dirt = new(0.72f, 0.62f, 0.46f, 0.38f), Balm = new(0.55f, 1, 0.62f), Burnt = new(0.09f, 0.07f, 0.06f, 0.6f),
            Fume = new(0.17f, 0.16f, 0.16f, 0.95f), Glimmer = new(1, 0.5f, 0.16f, 0.5f), White = Color.white;
        private static readonly Color[] Festive = { new(1, 0.4f, 0.35f), new(1, 0.82f, 0.3f), new(0.45f, 0.75f, 1), new(0.55f, 0.95f, 0.5f), new(0.95f, 0.6f, 1) };
        private const int Budget = 60, WeakBudget = 14, Spare = 16;
        private static readonly int GlowId = Shader.PropertyToID("_Glow");
        private Material plain, glowing;
        private int left, spare = Spare;
        private float speed = 1;

        public static Effects Make() => new GameObject("Effects").AddComponent<Effects>();

        /// <summary>Of the battle that is watched: a replay may run at several times the speed.</summary>
        public float Speed
        {
            set
            {
                if (value == speed) return;
                speed = value;
                foreach (Kind k in kinds.Values)
                    if (k.system != null)
                    {
                        ParticleSystem.MainModule main = k.system.main;
                        main.simulationSpeed = value;
                    }
            }
        }

        /// <summary>Another scene begins, and nothing of the last one hangs in the air.</summary>
        public void Clear()
        {
            Speed = 1;
            foreach (Kind k in kinds.Values)
                if (k.system != null) k.system.Clear();
        }

        // ---------------------------------------------------------------- what a battle asks for

        /// <summary>Where a shot leaves.</summary>
        public void Muzzle(Vector3 at, Vector3 way, float size)
        {
            Put("star", at, Vector3.zero, 0.09f, 0.5f * size, Flash, Random.Range(0, 360));
            if (size > 0.6f) Put("smoke", at, way * 0.7f + Vector3.up * 0.3f, 0.55f, 0.4f * size, Powder, Random.Range(0, 360));
        }

        /// <summary>One puff of the trail behind something that flies.</summary>
        public void Trail(Vector3 at, float size) => Put("smoke", at, Vector3.up * 0.15f, 0.6f, 0.34f * size, Powder, Random.Range(0, 360));

        /// <summary>Iron on iron, or a bullet that has found its mark.</summary>
        public void Clash(Vector3 at) => Put("spark", at, Vector3.zero, 0.13f, 0.42f, Flash, Random.Range(0, 360));

        /// <summary>Pieces that a blow knocks out of a wall.</summary>
        public void Chips(Vector3 at, bool wood, int count)
        {
            if (Device.Weak) return;
            for (int i = 0; i < count; i++) Fling(wood ? "splinter" : "chip", at, 1.3f, 2.8f, 0.65f, 1);
        }

        public void Blast(Vector3 at, float radius)
        {
            float size = Mathf.Clamp(radius, 0.4f, 2.2f);
            Lend(4);
            Put("blast", at + Vector3.up * 0.2f, Vector3.zero, 0.32f, size * 1.25f, White, Random.Range(0, 360));
            Put("fire", at + Vector3.up * 0.3f, Vector3.up * 0.9f, 0.6f, size * 0.85f, White, Random.Range(-25, 25));
            Put("smoke", at + Vector3.up * 0.4f, Vector3.up * 0.8f, 1, size, Soot, Random.Range(0, 360));
            Put("scorch", at, Vector3.zero, 5, size * 1.1f, Burnt);
            Chips(at, false, 3);
            if (!Device.Weak) Fling("shrapnel", at + Vector3.up * 0.2f, 3, 2, 0.22f, size * 0.7f, Flash);
        }

        /// <summary>A blow that clears a whole circle: a missile, or one great charge.</summary>
        public void Devastate(Vector3 at, float radius)
        {
            float size = Mathf.Clamp(radius, 1, 4);
            Lend(14);
            Put("glow", at + Vector3.up * 0.5f, Vector3.zero, 0.7f, size * 2.4f, new Color(1, 0.86f, 0.62f));
            Put("star", at + Vector3.up * 0.5f, Vector3.zero, 0.22f, size * 1.7f, White, Random.Range(0, 360));
            Put("scorch", at, Vector3.zero, 9, size * 1.35f, Burnt);
            Put("blast", at + Vector3.up * 0.3f, Vector3.up * 0.4f, 0.55f, size * 1.2f, White, Random.Range(0, 360));
            int around = Device.Weak ? 4 : 10;
            for (int i = 0; i < around; i++)
            {
                float turn = (i + Random.value * 0.6f) / around * 2 * Mathf.PI;
                Vector3 aside = new(Mathf.Cos(turn), 0, Mathf.Sin(turn));
                Put(i % 3 == 0 ? "blast" : "fire", at + aside * size * Random.Range(0.4f, 0.75f) + Vector3.up * 0.3f, aside * 0.8f + Vector3.up * Random.Range(0.5f, 1.2f), Random.Range(0.5f, 0.85f),
                    size * Random.Range(0.4f, 0.6f), White, Random.Range(0, 360));
                Put("smoke", at + aside * size * Random.Range(0.1f, 0.6f) + Vector3.up * 0.6f, aside * 0.5f + Vector3.up * Random.Range(0.8f, 1.7f), Random.Range(1.4f, 2.3f), size * Random.Range(0.5f, 0.8f),
                    Fume, Random.Range(0, 360));
            }
            Chips(at, false, 8);
            for (int i = 0; i < 6 && !Device.Weak; i++) Fling("shrapnel", at + Vector3.up * 0.3f, 4.5f, 5, 0.6f, 1.3f, Flash);
        }

        /// <summary>A building is gone: dust, fire, and pieces of what it was built of.</summary>
        public void Collapse(Vector3 at, float size, bool wood)
        {
            Put("blast", at + Vector3.up * 0.4f, Vector3.zero, 0.36f, size * 0.8f, White, Random.Range(0, 360));
            int clouds = Device.Weak ? 1 : Mathf.Clamp(Mathf.RoundToInt(size * 1.5f), 2, 7);
            for (int i = 0; i < clouds; i++)
            {
                Vector3 aside = Aside() * size * 0.35f;
                Put("smoke", at + aside + Vector3.up * Random.Range(0.1f, 0.8f), aside * 0.5f + Vector3.up * Random.Range(0.3f, 0.9f), Random.Range(0.9f, 1.4f), size * 0.55f, Rubble, Random.Range(0, 360));
            }
            Put("fire", at + Vector3.up * 0.4f, Vector3.up * 0.8f, 0.7f, size * 0.5f, White, Random.Range(-25, 25));
            if (Device.Weak) return;
            for (int i = 0; i < Mathf.Min(10, 3 * size); i++) Fling(wood && i % 3 > 0 ? "splinter" : "chip", at + Aside() * size * 0.3f, 2, 4.4f, 0.9f, 1.4f);
        }

        /// <summary>A machine comes apart.</summary>
        public void Wreck(Vector3 at, float size)
        {
            Put("blast", at + Vector3.up * 0.2f, Vector3.zero, 0.3f, size * 1.1f, White, Random.Range(0, 360));
            Put("smoke", at + Vector3.up * 0.4f, Vector3.up * 0.9f, 0.9f, size * 0.9f, Soot, Random.Range(0, 360));
            if (Device.Weak) return;
            for (int i = 0; i < 4; i++) Fling("scrap", at + Vector3.up * 0.2f, 1.8f, 3.6f, 0.8f, 0.9f);
        }

        /// <summary>Somebody has fallen.</summary>
        public void Vanish(Vector3 at) => Put("puff", at + Vector3.up * 0.3f, Vector3.up * 0.4f, 0.45f, 0.6f, new Color(0.9f, 0.9f, 0.95f, 0.55f), Random.Range(0, 360));

        /// <summary>How often a building that burns has to ask for its flames. A weak phone shows fewer of them, but each for longer, so that no fire goes out in between.</summary>
        public static float Flickers => Device.Weak ? 0.3f : 0.085f;
        private static float Lasts => Device.Weak ? 2.2f : 1;

        /// <summary>A building that burns: one tongue of flame out of each of the same one to three places, now and then with a glow behind it and smoke over it.</summary>
        public void Burn(int house, Vector3 at, float size, float height)
        {
            int places = Device.Weak ? 1 : Mathf.Clamp(Mathf.RoundToInt(size * 0.7f), 1, 3);
            float broad = Mathf.Clamp(0.75f + size * 0.12f, 0.85f, 1.35f);
            for (int i = 0; i < places; i++)
            {
                float turn = (house * 0.38f + i / (float)places) * 2 * Mathf.PI, aside = places == 1 ? 0.1f : 0.22f;
                Vector3 there = at + new Vector3(Mathf.Cos(turn), 0, Mathf.Sin(turn)) * size * aside + Vector3.up * height * (0.1f + 0.25f * Mathf.Repeat(house * 0.62f + i * 0.41f, 1));
                Tongue(there, Random.Range(0.75f, 1.2f) * broad, 0.22f * broad, Blaze);
                if (Random.value < 0.5f) Tongue(there, Random.Range(0.4f, 0.65f) * broad, 0.12f * broad, Flash);
                if (Random.value < 0.25f) Put("glow", there + Vector3.up * 0.4f, Vector3.zero, 0.6f, 1.1f * broad, Glimmer);
                if (Random.value < (Device.Weak ? 0.35f : 0.14f)) Put("smoke", there + Vector3.up * broad, Vector3.up * 0.9f, 1.8f, 0.7f * broad, Fume, Random.Range(0, 360));
            }
        }

        /// <summary>One tongue of flame stands on this spot, so high, a little beside it. It is painted lying down.</summary>
        private void Tongue(Vector3 foot, float high, float aside, Color c)
        {
            Vector2 a = Random.insideUnitCircle * aside;
            Put("flame", foot + new Vector3(a.x, 0, -a.x) + Vector3.up * high * 0.6f, Vector3.up * Random.Range(0.4f, 0.9f) / Lasts, Random.Range(0.3f, 0.5f) * Lasts, high, c, 90 + Random.Range(-14, 14));
        }

        /// <summary>A stream of fire from one place to another.</summary>
        public void Stream(Vector3 from, Vector3 to, float seconds)
        {
            Vector3 way = (to - from) / Mathf.Max(0.15f, seconds);
            for (int i = 0; i < (Device.Weak ? 2 : 5); i++)
                Put("fire", from + way * (0.03f * i), way * Random.Range(0.75f, 1.05f) + Aside() * 0.35f, seconds * 1.15f, Random.Range(0.35f, 0.6f), White, Random.Range(-40, 40));
        }

        /// <summary>Behind wheels and tracks.</summary>
        public void Dust(Vector3 at, float size)
        {
            if (!Device.Weak) Put("puff", at + Vector3.up * 0.1f, Vector3.up * 0.25f, 0.6f, size, Dirt, Random.Range(0, 360));
        }

        public void Heal(Vector3 at) => Put("cross", at, Vector3.up * 0.9f, 0.75f, 0.6f, Balm);

        // ---------------------------------------------------------------- what a town asks for, and the loot of a battle

        /// <summary>coin, meat, drop, fruit, ruby, crown, leaf, chip or splinter: a handful of them springs up and falls down again.</summary>
        public void Fountain(string what, Vector3 at, int count) => Spill(what, at, count, 5.6f, 1.2f);

        /// <summary>The same, but only a little: what one stroke or one shot knocks loose.</summary>
        public void Spill(string what, Vector3 at, int count) => Spill(what, at, count, 3.4f, 0.85f);

        private void Spill(string what, Vector3 at, int count, float high, float seconds)
        {
            if (what.Length == 0) return;
            if (kinds[what].pull < 5) high *= 0.5f; // what is light would never come down
            for (int i = 0; i < count; i++) Fling(what, at, 1.3f, high, seconds, 1);
        }

        /// <summary>What there is of an amount of this resource. Nothing for goods without a picture of their own.</summary>
        public static string Bit(string resource) => resource switch { "gold" => "coin", "food" => "meat", "oil" => "drop", "rubies" => "ruby", "crowns" => "crown", "cider" => "fruit", _ => "" };

        /// <summary>Something has been finished.</summary>
        public void Shine(Vector3 at, float size)
        {
            Put("glow", at + Vector3.up * 0.4f, Vector3.zero, 0.7f, size * 1.6f, new Color(1, 0.92f, 0.6f, 0.8f));
            for (int i = 0; i < (Device.Weak ? 4 : 10); i++)
                Put("sparkle", at + Aside() * size * 0.5f + Vector3.up * Random.Range(0.1f, 1.2f), Vector3.up * Random.Range(0.5f, 1.3f), Random.Range(0.5f, 1), Random.Range(0.3f, 0.7f), Flash);
        }

        /// <summary>Smoke out of a chimney, asked for in every picture: one cloud after the other goes up and a little aside, behind the signs over the houses.</summary>
        public void Smoulder(Vector3 chimney)
        {
            if (Random.value * (Device.Weak ? 0.6f : 0.25f) < Time.deltaTime) Put("chimney", chimney, new Vector3(0.1f, 0.7f, -0.1f), 2.2f, 0.5f, Powder, Random.Range(0, 360));
        }

        /// <summary>One rocket of a firework bursts at this height: a ball of embers in one colour, and confetti of all colours that sinks out of it.</summary>
        public void Firework(Vector3 at)
        {
            Color c = Festive[Random.Range(0, Festive.Length)];
            float wide = Random.Range(2.3f, 3.6f);
            Put("star", at, Vector3.zero, 0.22f, 2.4f, Color.Lerp(c, White, 0.5f), Random.Range(0, 360));
            Put("glow", at, Vector3.zero, 0.6f, wide * 1.5f, c);
            for (int i = 0; i < (Device.Weak ? 8 : 30); i++)
                Put("ember", at, Random.onUnitSphere * wide * Random.Range(0.92f, 1.08f), Random.Range(0.85f, 1.15f), Random.Range(0.45f, 0.8f), c, Random.Range(0, 360));
            for (int i = 0; i < (Device.Weak ? 4 : 12); i++)
                Put("confetti", at, Random.insideUnitSphere * wide, Random.Range(1.2f, 1.9f), 1.6f, Festive[Random.Range(0, Festive.Length)], Random.Range(0, 360), Random.Range(-300, 300));
        }

        // ----------------------------------------------------------------

        private static Vector3 Aside()
        {
            Vector2 a = Random.insideUnitCircle;
            return new Vector3(a.x, 0, a.y);
        }

        private void Fling(string kind, Vector3 at, float wide, float high, float seconds, float size, Color? c = null) =>
            Put(kind, at, Aside() * wide + Vector3.up * Random.Range(high * 0.65f, high), seconds * Random.Range(0.8f, 1.15f), size, c ?? White, Random.Range(0, 360), Random.Range(-240, 240));

        /// <summary>size counts in widths of its picture, the turn clockwise in degrees.</summary>
        private void Put(string kind, Vector3 at, Vector3 way, float seconds, float size, Color c, float turn = 0, float spin = 0)
        {
            if (left <= 0) return;
            left--;
            Kind k = kinds[kind];
            if (k.system == null && !Build(kind, k)) return;
            k.system.Emit(new ParticleSystem.EmitParams
            {
                position = at, velocity = way, startLifetime = seconds, startSize = k.width * size, startColor = c, rotation = turn, angularVelocity = spin,
            }, 1);
        }

        private bool Build(string name, Kind k)
        {
            ArtBook.Look look = Pictures.Book.Of("fx/" + (k.like ?? name), 1);
            if (look == null) return false;
            float[] frame = Pictures.Book.frames[look.body];
            k.width = frame[3] / Pictures.Book.pixelsPerUnit * look.scale;
            if (plain == null)
            {
                plain = new Material(Resources.Load<Shader>("AstraEffect")) { mainTexture = Pictures.Sheet((int)frame[0]) };
                glowing = new Material(plain);
                glowing.SetFloat(GlowId, 1);
            }
            GameObject o = new(name);
            o.transform.SetParent(transform, false);
            ParticleSystem s = k.system = o.AddComponent<ParticleSystem>();
            s.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            ParticleSystem.MainModule main = s.main;
            (main.loop, main.playOnAwake, main.simulationSpace, main.startSpeed) = (true, false, ParticleSystemSimulationSpace.World, 0);
            (main.maxParticles, main.simulationSpeed) = (Device.Weak ? k.most / 3 : k.most, speed);
            ParticleSystem.EmissionModule emission = s.emission;
            emission.enabled = false;
            ParticleSystem.ShapeModule shape = s.shape;
            shape.enabled = false;
            ParticleSystem.SizeOverLifetimeModule size = s.sizeOverLifetime;
            (size.enabled, size.size) = (true, new ParticleSystem.MinMaxCurve(1, AnimationCurve.Linear(0, k.from, 1, k.to)));
            ParticleSystem.ColorOverLifetimeModule colour = s.colorOverLifetime;
            Gradient fading = new();
            fading.SetKeys(new[] { new GradientColorKey(Color.white, 0) }, new[] { new GradientAlphaKey(1, 0), new GradientAlphaKey(1, k.fades), new GradientAlphaKey(0, 1) });
            (colour.enabled, colour.color) = (true, fading);
            ParticleSystem.ForceOverLifetimeModule force = s.forceOverLifetime;
            (force.enabled, force.space, force.y) = (k.pull > 0, ParticleSystemSimulationSpace.World, -k.pull);
            ParticleSystem.TextureSheetAnimationModule sheet = s.textureSheetAnimation;
            (sheet.enabled, sheet.mode) = (true, ParticleSystemAnimationMode.Sprites);
            foreach (int cell in look.cells ?? new[] { look.body }) sheet.AddSprite(Pictures.Of(cell));
            if (look.cells != null)
            {
                (sheet.cycleCount, sheet.frameOverTime) = (k.turns, new ParticleSystem.MinMaxCurve(1, AnimationCurve.Linear(0, 0, 1, 1)));
                sheet.startFrame = new ParticleSystem.MinMaxCurve(0, 0.99f);
            }
            ParticleSystemRenderer r = o.GetComponent<ParticleSystemRenderer>();
            (r.sharedMaterial, r.sortingOrder, r.alignment, r.maxParticleSize) = (k.glows ? glowing : plain, k.order, ParticleSystemRenderSpace.View, 4);
            return true; // it is never played: one that has nothing in the air costs nothing then
        }

        private void LateUpdate() => (left, spare) = (Device.Weak ? WeakBudget : Budget, Spare);

        /// <summary>Those whom a great explosion kills come before it and may have used up the budget. It gets what it needs most from a little that is kept for it.</summary>
        private void Lend(int needs)
        {
            int more = Mathf.Clamp(needs - left, 0, spare);
            left += more;
            spare -= more;
        }
    }
}
