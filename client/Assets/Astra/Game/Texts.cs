using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;
using Astra.Rules;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// All words on screen that are not game data. One file per language, Resources/texts-en.txt and so on, "key = text", with \n for a new
    /// line and \s for a space at which no line is broken. English lies below every other language: what is missing there is shown in English.
    /// </summary>
    internal static class Texts
    {
        private const string English = "en", Chosen = "language";
        /// <summary>The languages Astra can have, and what the device calls them. It has those there is a file for.</summary>
        private static readonly Dictionary<string, SystemLanguage[]> Known = new()
        {
            [English] = new[] { SystemLanguage.English }, ["de"] = new[] { SystemLanguage.German }, ["es"] = new[] { SystemLanguage.Spanish },
            ["fr"] = new[] { SystemLanguage.French }, ["it"] = new[] { SystemLanguage.Italian }, ["ja"] = new[] { SystemLanguage.Japanese },
            ["ko"] = new[] { SystemLanguage.Korean }, ["pt"] = new[] { SystemLanguage.Portuguese }, ["ru"] = new[] { SystemLanguage.Russian },
            ["tr"] = new[] { SystemLanguage.Turkish },
            ["zh"] = new[] { SystemLanguage.ChineseSimplified, SystemLanguage.Chinese, SystemLanguage.ChineseTraditional },
        };

        private static readonly Dictionary<string, string> table = new();
        private static string group = ",", point = ".";

        /// <summary>As its code, such as "en".</summary>
        public static string Language { get; private set; } = English;

        /// <summary>Speaks the language the player has chosen, else that of the device, else English.</summary>
        public static void Load(string asked = null)
        {
            string wanted = asked ?? PlayerPrefs.GetString(Chosen, "");
            if (!Known.ContainsKey(wanted)) wanted = Known.FirstOrDefault(k => k.Value.Contains(Application.systemLanguage)).Key ?? English;
            table.Clear();
            Lay(table, English);
            Language = wanted != English && Lay(table, wanted) ? wanted : English;
            group = Get("number.group");
            point = Get("number.point");
        }

        /// <summary>Lays the texts of a language over those that are there. False if Astra does not have it.</summary>
        private static bool Lay(Dictionary<string, string> over, string language)
        {
            TextAsset file = Resources.Load<TextAsset>("texts-" + language);
            if (file == null) return false;
            foreach (string line in file.text.Split('\n'))
            {
                int cut = line.IndexOf('=');
                if (cut > 0 && line[0] != '#') over[line.Substring(0, cut).Trim()] = line.Substring(cut + 1).Trim().Replace("\\n", "\n").Replace("\\s", "\u00a0");
            }
            return true;
        }

        /// <summary>The languages Astra has, each with a few of its own words: what it calls itself, and the question before it is taken.</summary>
        public static List<(string id, string name, string ask, string yes)> Languages()
        {
            List<(string, string, string, string)> all = new();
            foreach (string id in Known.Keys)
            {
                Dictionary<string, string> own = new();
                if (Lay(own, id)) all.Add((id, own["language.name"], own["language.ask"], own["yes"]));
            }
            return all;
        }

        public static bool Has(string key) => table.ContainsKey(key);

        /// <summary>For the next start.</summary>
        public static void Choose(string language)
        {
            PlayerPrefs.SetString(Chosen, language);
            PlayerPrefs.Save();
        }

        /// <summary>A missing text shows its key: it must be seen, and must not stop the game.</summary>
        public static string Get(string key, params object[] values)
        {
            if (!table.TryGetValue(key, out string t)) return "#" + key;
            return values.Length == 0 ? t : Fill(t, values);
        }

        /// <summary>A text with its gaps filled. Whole numbers are written the way the language does it.</summary>
        public static string Fill(string text, params object[] values) =>
            string.Format(CultureInfo.InvariantCulture, text, values.Select(v => v switch { int i => Number(i), long l => Number(l), _ => v }).ToArray());

        /// <summary>A text about so many of something. Where one alone is called differently, the language has a second text for it: the same key behind "one.".</summary>
        public static string Count(long n, string key, params object[] values) => Get(n == 1 && Has("one." + key) ? "one." + key : key, values);

        /// <summary>A name and what there is to say about it, "Detachment A: 24".</summary>
        public static string About(string name, object what) => Get("about", name, what);

        /// <summary>
        /// A long word with a hyphen and a new line where two words have grown together, as far to the right as it fits. The first words that a language
        /// joins others to are in its file. A word that begins with none of them stays whole.
        /// </summary>
        public static string Apart(string word, Func<string, bool> fits)
        {
            string[] known = Get("words.first").Split(' ');
            int best = 0;
            for (int at = 0; ;)
            {
                string first = known.Where(k => at + k.Length < word.Length - 2 && string.Compare(word, at, k, 0, k.Length, StringComparison.OrdinalIgnoreCase) == 0).OrderBy(k => k.Length).LastOrDefault();
                if (first == null) return best == 0 ? word : word.Substring(0, best) + "-\n" + word.Substring(best);
                at += first.Length;
                if (best == 0 || fits(word.Substring(0, at) + "-")) best = at;
            }
        }

        /// <summary>Why something was refused, in the player's words, and when it can be tried again where the server has said so.</summary>
        public static string Reason(string code, long millis = 0) => table.ContainsKey("why." + code) ? Get("why." + code, Time(millis)) : Get("why.other", code);

        /// <summary>1,234,567, or as the language writes it; the region set on the device plays no part.</summary>
        public static string Number(long n) => n.ToString("N0", CultureInfo.InvariantCulture).Replace(",", group);

        /// <summary>A place on a leaderboard. The server counts no further than this.</summary>
        public static string Place(int n) => n > 10_000 ? Number(10_000) + "+" : Number(n);

        /// <summary>Where there is little room: 25,500 stays, 780,000 becomes 780K, 10,400,000 becomes 10.4M. Where there is even less, 25,500 becomes 25.5K.</summary>
        public static string Short(long n, bool less = false) =>
            n < (less ? 10_000 : 100_000) ? Number(n) : n < 100_000 ? Decimal(n / 100 / 10m, "0.#") + Get("number.thousand")
            : n < 1_000_000 ? n / 1000 + Get("number.thousand") : Decimal(n / 10_000 / 100m, "0.##") + Get("number.million");

        /// <summary>"45%": some languages leave a little room before the sign.</summary>
        public static string Percent(object n) => Get("percent", n);

        /// <summary>4500 thousandths are 4.5.</summary>
        public static string Tenths(long thousandths) => Decimal(thousandths / 1000m, "0.0");

        private static string Decimal(decimal d, string form) => d.ToString(form, CultureInfo.InvariantCulture).Replace(".", point);

        public static string Time(long ms)
        {
            long s = Math.Max(0, (ms + 999) / 1000);
            return s >= 86400 ? Two(s / 86400, "time.d", s % 86400 / 3600, "time.h") : s >= 3600 ? Two(s / 3600, "time.h", s % 3600 / 60, "time.m")
                : s >= 60 ? Two(s / 60, "time.m", s % 60, "time.s") : s + Get("time.s");
        }

        /// <summary>How long something lasts that is over within a minute: here half a second counts. "8.5s".</summary>
        public static string Span(long ms) => ms % 1000 == 0 || ms >= 60_000 ? Time(ms) : Tenths(ms) + Get("time.s");

        /// <summary>For a clock that runs: "2:52".</summary>
        public static string Clock(int seconds) => seconds / 60 + ":" + (seconds % 60).ToString("00", CultureInfo.InvariantCulture);

        /// <summary>Nobody needs to read "5m 0s".</summary>
        private static string Two(long much, string of, long less, string ofLess) => much + Get(of) + (less > 0 ? " " + less + Get(ofLess) : "");

        /// <summary>What growth gives: "+5% hitpoints of buildings", "5% less time for training". most: how much it can become, "5–15".</summary>
        public static string Gives(Content content, string kind, int amount, int most = 0) =>
            most == 0 ? Grows(content, kind, amount * 10) : Filled(content, kind, Number(amount) + "–" + Number(most), false);

        /// <summary>The same in tenths, as everything is counted that is learned. next: what it will be then, "10 > 15".</summary>
        public static string Grows(Content content, string kind, int tenths, int next = 0) =>
            Filled(content, kind, Much(kind, tenths) + (next == 0 ? "" : " > " + Much(kind, next)), tenths == 10 && next == 0);

        /// <summary>The amount alone, with the sign that belongs to it: "5%", "0.5x". Some gains have none.</summary>
        public static string Amount(Content content, string kind, int tenths) =>
            Regex.Match(content.Kind(kind).name, @"\{0\}(\s?%|x)?").Value.Replace("{0}", Much(kind, tenths));

        /// <summary>The words for one alone stand under the verb of a kind, or under the whole kind where it is about nothing else.</summary>
        private static string Filled(Content content, string kind, string amount, bool one)
        {
            Content.KindDef k = content.Kind(kind);
            if (k == null) return kind;
            if (k.name.Contains("-{0}")) amount = amount.Replace(" > ", " > -"); // it belongs to both numbers
            string single = "one.gives." + (k.of.Length == 0 ? kind : kind.Substring(0, kind.LastIndexOf(':')));
            return (one && Has(single) ? Get(single) : k.name).Replace("{0}", amount).Replace("{1}", k.of);
        }

        /// <summary>How much sooner some work ends is counted in seconds, and it can be hours.</summary>
        private static string Much(string kind, int tenths) => kind.StartsWith("off:time:", StringComparison.Ordinal) ? Time(tenths * 100L) : Tenth(tenths);

        public static string Tenth(int tenths) => tenths % 10 == 0 ? Number(tenths / 10) : Decimal(tenths / 10m, "0.#");

        private static readonly string[] Halls = { "barracks", "factory", "airstrip" };

        /// <summary>What a wonder gives, and how far that reaches if it is not for the whole town.</summary>
        public static string Gives(Content content, Content.TraitDef g, int amount) =>
            g.near == 0 ? Gives(content, g.kind, amount) : Get("gives.near", Gives(content, g.kind, amount), g.near);

        /// <summary>Several bonuses in one line. What the troops of all three halls get alike is said once.</summary>
        public static string Gives(Content content, List<Content.TraitDef> gives)
        {
            List<string> all = new();
            List<Content.TraitDef> left = new(gives);
            foreach (string what in new[] { "hp", "damage" })
            {
                List<Content.TraitDef> same = left.FindAll(g => Array.Exists(Halls, h => g.kind == what + ":" + h) && g.amount == left.Find(x => x.kind == what + ":barracks")?.amount);
                if (same.Count < Halls.Length) continue;
                all.Add(Get("gives." + what, same[0].amount));
                left.RemoveAll(same.Contains);
            }
            foreach (Content.TraitDef g in left) all.Add(Gives(content, g.kind, g.amount));
            return string.Join(", ", all);
        }

        /// <summary>What a law gives at a level, and at the next one: "Farms produce 4 > 6% more food".</summary>
        public static string Law(Content content, Content.LawDef law, int level) => string.Join(", ", law.gives.FindAll(g => Begun(g, level)).ConvertAll(g => Steps(content, g, level)));

        /// <summary>Whether it gives anything at this level or at the next one: some things only come with a later level.</summary>
        public static bool Begun(Content.RisingDef g, int level) => g.levels[Math.Clamp(level, 0, g.levels.Count - 1)] != 0;

        /// <summary>The same for one of the things that something gives, whose first level is there already or not.</summary>
        public static string Steps(Content content, Content.RisingDef g, int level)
        {
            int now = g.levels[Math.Clamp(level, 1, g.levels.Count) - 1], next = level > 0 && level < g.levels.Count ? g.levels[level] : now;
            return Grows(content, g.kind, now * 10, next == now ? 0 : next * 10);
        }

        public static string Age(Content content, int era) => content.eras[Math.Clamp(era, 1, content.eras.Count) - 1].name;

        public static string Amounts(Content content, Bag bag)
        {
            StringBuilder s = new();
            foreach ((string id, long n) in Loot.Of(content, bag)) s.Append(s.Length > 0 ? "   " : "").Append(Number(n)).Append(' ').Append(Loot.Name(content, id, n));
            return s.Length == 0 ? Get("nothing") : s.ToString();
        }
    }
}
