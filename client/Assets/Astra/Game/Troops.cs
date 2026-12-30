using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>What a unit of some level has in a town, as the server's RecordBuilder works it out for a raid.</summary>
    internal sealed class Might
    {
        public readonly int Hp, Damage, Period, Range, Speed, Splash, Volley, Aboard;
        private readonly int More;
        public readonly string Aims;
        /// <summary>What a blow counts against whoever carries that mark, in percent.</summary>
        public readonly Tally Against;
        /// <summary>What it has for buildings instead of its usual weapon, null for nothing: the damage of a shot, the time to the next one, and against whom it is meant.</summary>
        private readonly (int damage, int period, Tally against)? Rockets;

        public Might(Content c, VillageRules rules, Village v, Content.UnitDef u, int level)
        {
            Content.UnitLevel own = c.Special(v.nation, u, level), l = own ?? u.At(level);
            int hall = rules.Best(v, u.facility);
            List<int> skilled = hall == 0 ? null : c.Building(u.facility).At(hall).skilled.GetValueOrDefault(u.id + ":" + v.nation) ?? c.Building(u.facility).At(hall).skilled.GetValueOrDefault(u.id);
            List<string> words = Growth.WordsFor(u);
            bool laden = Manufactory.Laden(v, u.id);
            int best = Manufactory.Best(v, u.id);
            int All(string verb) => rules.growth.Total(v, verb, words, false);
            int Laden(string what) => (laden && !(what == "quick" && u.facility == "airstrip") ? rules.growth.Tenths(v, "munition:troops:" + what, false) : 0) + best * rules.growth.Tenths(v, "best:troops:" + what, false);
            Hp = (int)VillageRules.More(l.hp, All("hp:") + Laden("hp")) + (skilled?[0] ?? 0);
            int Blow(int damage) => (int)VillageRules.More(damage + (skilled?[1] ?? 0), 10 * rules.Bonus(v.nation, "damage") + All("damage:") + (u.heals ? rules.growth.Tenths(v, "healing", false) : 0) + Laden("damage"));
            int Pause(int ms) => Math.Max(c.rules.tickMs, (int)VillageRules.More(ms, -All("quick:") - Laden("quick")));
            Damage = Blow(l.damage);
            Period = Pause(own != null ? own.periodMs : u.PeriodAt(level));
            Rockets = l.rockets == null ? null : (Blow(l.rockets.damage), Pause(l.rockets.periodMs), l.rockets.against);
            Range = (int)VillageRules.More(own != null ? own.range : u.RangeAt(level), All("reach:")) + 100 * All("farther:");
            Speed = (int)VillageRules.More(u.SpeedAt(level), rules.growth.Tenths(v, "speed", false) + All("speed:"));
            Splash = (int)VillageRules.More(u.splash, All("splash:")) + 100 * All("wider:");
            Volley = u.volley == 0 ? 0 : u.volley + All("volley:") / 10;
            Aboard = u.brings + All("brings:") / 10;
            More = All("bonus:");
            Aims = u.AimsAt(level);
            Against = own?.against ?? u.AgainstAt(level);
        }

        /// <summary>Against whom its blows count for more, and by how many percent of the usual.</summary>
        public IEnumerable<KeyValuePair<string, int>> Better => (Rockets == null ? Against : Against.Concat(Rockets.Value.against)).Where(a => a.Value > 100);

        /// <summary>What a blow counts against this mark: whatever adds to it adds to what is more than usual, or to the only mark there is.</summary>
        private int Versus(Tally against, string mark) => !against.TryGetValue(mark, out int n) ? 100 : n > 100 || against.Count == 1 ? n + 10 * More : n;

        /// <summary>Damage or healing in one second.</summary>
        public long Rate() => Damage * 1000L / Period;

        /// <summary>The same against whoever carries this mark, with the weapon that is meant for them.</summary>
        public long Rate(string mark) => Rockets is { } r && r.against.ContainsKey(mark) ? r.damage * 10L * Versus(r.against, mark) / r.period : Damage * 10L * Versus(Against, mark) / Period;
    }

    /// <summary>
    /// The window about one kind of troops: its values in this town and with the next upgrade, the munitions it carries, and everything that makes
    /// it better.
    /// </summary>
    internal sealed class Troops
    {
        /// <summary>What troops go for first, or strike best, in the words of the rules.</summary>
        private const string Whoever = "any";
        /// <summary>Gains that have the name of troops or of their house but do nothing for them in a battle.</summary>
        private static readonly string[] Aside = { "joins", "capacity" };

        /// <summary>So many of those against whom they are better find room.</summary>
        private const int Sorts = 4;

        private readonly App app;

        public Troops(App app) => this.app = app;

        private Content Content => app.Client.Content;
        private VillageRules Rules => app.Client.Rules;
        private Village Village => app.Client.Shown;

        /// <summary>Its picture, which opens the window.</summary>
        public void Look(RectTransform row, string unit, Pic look, float size) =>
            Kit.Size(Kit.Button(row, "", () => Open(unit), Kit.Plain, look), size, size).name = "Button troop " + unit;

        /// <summary>better: with what their next level costs.</summary>
        public void Open(string unit, bool better = false) => app.Windows.Over(app.TownWindows.NameOf(unit), column =>
        {
            Content.UnitDef u = Content.Unit(unit);
            int level = Village.UnitLevel(unit);
            bool had = Rules.TroopLevel(Village, u) > 0; // before their first level has been studied they are shown as they will be with it
            app.Windows.Name(app.TownWindows.NameOf(unit) + (had ? "   " + Texts.Get("level.of", level, u.levels.Count) : ""));
            TownWindows.Sheet(column, Nations.UnitPicture(Village.nation, unit, level), Nations.UnitInfo(Content, Village.nation, unit), Facts(u, level, had), false);
            app.Foundry.Carries(column, unit);
            TownWindows.Heading(column, Texts.Get("spy.full"));
            bool Concerns(string kind) => About(u, kind);
            if (app.Growth.Any(Village, "attack", Concerns)) app.Growth.Listed(column, Village, "attack", false, Concerns);
            else TownWindows.Note(column, Texts.Get("growth.nothing"));
            if (better) app.TownWindows.Better(u);
        });

        private IEnumerable<(string, string, string, string)> Facts(Content.UnitDef u, int level, bool had)
        {
            Might now = new(Content, Rules, Village, u, level), next = had && level < u.levels.Count ? new Might(Content, Rules, Village, u, level + 1) : null;
            (string, string, string, string) Fact(string sign, string name, Func<Might, string> of) => (sign, name, of(now), next == null ? null : of(next));
            yield return Fact("fact-health", Texts.Get("fact.hp"), m => Texts.Number(m.Hp));
            if (now.Volley > 0)
            {
                yield return Fact("fact-damage", Texts.Get("troop.rocket"), m => Texts.Number(m.Damage));
                yield return ("fact-damage", Texts.Get("troop.volley"), Texts.Number(now.Volley), null);
            }
            else yield return Fact(u.heals ? "fact-healing" : "fact-damage", Texts.Get(u.heals ? "troop.healing" : "troop.dps"), m => Texts.Number(m.Rate()));
            // several marks can stand for the same sort of thing: the one that counts most
            foreach (IGrouping<string, string> sort in now.Better.OrderByDescending(a => a.Value).Select(a => a.Key).GroupBy(k => Texts.Get("troop.mark." + k)).Take(Sorts))
                yield return Fact("fact-damage", Texts.Get("troop.against", sort.Key), m => Texts.Number(m.Rate(sort.First())));
            yield return ("fact-target", Texts.Get("troop.target"), Texts.Get("troop.target." + (u.prefer.Length > 0 ? u.prefer : Whoever)), null);
            if (!u.heals) yield return Fact("fact-target", Texts.Get("fact.aims"), m => Texts.Get("fact.aims." + m.Aims));
            yield return ("fact-range", Texts.Get("fact.range"), Texts.Tenths(now.Range), null);
            if (now.Splash > 0) yield return ("storm", Texts.Get("troop.blast"), Texts.Tenths(now.Splash), null);
            yield return ("fact-speed", Texts.Get("troop.speed"), Texts.Get("troop.perSecond", Texts.Tenths(now.Speed)), null);
            yield return ("fact-army", Texts.Get("fact.capacity"), Rules.SpaceOf(Village, u.id).ToString(), null);
            if (now.Aboard > 0) yield return ("fact-army", Texts.Get("troop.aboard"), now.Aboard.ToString(), null);
            yield return ("fact-time", Texts.Get("troop.time"), Texts.Time(Rules.TrainMs(Village, u.id)), null);
            Bag price = Rules.TrainPrice(Village, u.id);
            yield return (Loot.Of(Content, price).First().id, Texts.Get("troop.cost"), Texts.Amounts(Content, price), null);
        }

        /// <summary>Whether a gain makes these troops better in an attack.</summary>
        private static bool About(Content.UnitDef u, string kind)
        {
            if (kind == "speed" || (kind == "healing" && u.heals)) return true;
            int at = kind.LastIndexOf(':');
            return at > 0 && Growth.WordsFor(u).Contains(kind.Substring(at + 1)) && Array.IndexOf(Aside, kind.Substring(0, at)) < 0;
        }
    }
}
