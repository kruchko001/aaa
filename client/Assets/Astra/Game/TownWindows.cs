using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The windows of the town: what can be built, one building, the army and the upgrades; and the parts that all windows are made of.</summary>
    internal sealed partial class TownWindows
    {
        /// <summary>Stands for the citizens where currencies are listed.</summary>
        internal const string Folk = "folk";
        private static readonly string[] Categories = { "economy", "defence", "army", "wonder" };
        /// <summary>The names on the cards of what cannot be had yet.</summary>
        private static readonly Color Dull = new(0.8f, 0.75f, 0.55f);
        private readonly App app;
        private string category = Categories[0];
        /// <summary>What somebody was sent here for: the cards open with it in sight.</summary>
        private string wanted;

        public TownWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;

        // ---------------------------------------------------------------- rows and words

        /// <summary>A shelf with a picture on the left; returns the line that takes the rest.</summary>
        internal static RectTransform Shelf(RectTransform column, Pic picture, float height)
        {
            RectTransform row = Kit.Plate(column, height, 14);
            if (picture != null) Kit.Size(Kit.Whole(row, picture), height - 16, height - 16);
            return row;
        }

        /// <summary>The same on paper, for windows without a well: there light letters could not be read.</summary>
        private static RectTransform Slip(RectTransform column, Pic picture, float height)
        {
            RectTransform row = Kit.Plate(column, height, 14, Kit.Paper);
            if (picture != null) Kit.Size(Kit.Whole(row, picture), height - 20, height - 20);
            return row;
        }

        internal static RectTransform Words(RectTransform row, string name, string under, Color? c = null, int size = 0)
        {
            bool paper = OnPaper(row);
            RectTransform words = Kit.Size(Kit.Column(row, 2, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            if (paper) Named(words, name, size > 0 ? size : name.Length > 32 ? 18 : 21);
            else Kit.Label(words, name, size > 0 ? size : name.Length > 32 ? 18 : 22);
            if (under.Length > 0) Kit.Label(words, under, 16, TextAnchor.MiddleLeft, c ?? (paper ? Kit.Brown : Kit.Dim));
            return words;
        }

        private static bool OnPaper(RectTransform row) => row.TryGetComponent(out Image plate) && plate.sprite == Pictures.Part("paper");

        /// <summary>What a strip of paper is about.</summary>
        internal static Text Named(RectTransform words, string name, int size)
        {
            Text t = Kit.Label(words, name, size, TextAnchor.MiddleLeft, Kit.Slate);
            t.fontStyle = FontStyle.BoldAndItalic;
            return t;
        }

        /// <summary>A row of choices within a page, one of them taken.</summary>
        internal static void Choice(RectTransform column, IEnumerable<string> all, string now, Func<string, string> name, Action<string> choose, float width = 197, int size = 18)
        {
            RectTransform row = Kit.Size(Kit.Row(column, 8), -1, 52);
            foreach (string t in all) Kit.Size(Kit.Button(row, name(t), () => choose(t), t == now ? Kit.Go : Kit.Plain, null, size), width, 52);
        }

        /// <summary>A sentence of its own. It gets more room than height if it needs that in this language.</summary>
        internal static void Note(RectTransform column, string text, Color? c = null, float height = 40, TextAnchor align = TextAnchor.MiddleLeft)
        {
            Text t = Kit.Label(column, text, 18, align, c ?? Kit.Dim);
            Kit.Size(t, -1, Mathf.Max(height, Mathf.Ceil(Kit.High(t, Windows.Column)) + 4));
        }

        internal static void Heading(RectTransform column, string text) => Kit.Size(Kit.Label(column, text, 20, TextAnchor.LowerLeft, Kit.Gold), -1, 34);

        // ---------------------------------------------------------------- what things cost

        /// <summary>
        /// A button with its price on it, red where the town has too little. does is what it is called; that stands on it in small letters
        /// if say is set, and alone if it costs nothing.
        /// </summary>
        /// <summary>What a wonder has for this town every day.</summary>
        private string Gift(Content.BuildingDef wonder) => string.Join("   ", wonder.daily.Select(g =>
        {
            int n = g.Value[Rules.Era(Village) - 1];
            if (g.Key == Wonders.DIRECTIVE) return Loot.Name(Content, Wonders.DIRECTIVE_CHEST);
            return g.Key is Wonders.MERCENARY or Wonders.BLOOM or Wonders.OTHERS ? Texts.Get("gift.what." + g.Key, Texts.Time(n * 60_000L))
                : wonder.dailyMore > 0 ? Texts.Get("gift.between", Texts.Number(n), Texts.Number(n + wonder.dailyMore), Loot.Name(Content, g.Key)) : "+" + Texts.Amounts(Content, new Bag { [g.Key] = n });
        }));

        /// <summary>The other wonders of the same age: one of them takes the place of this one.</summary>
        private void Replace(int id) => app.Windows.Over(Texts.Get("wonder.replace"), column =>
        {
            Village.Building b = Village.At(id);
            if (b == null) return;
            Content.BuildingDef old = Content.Building(b.type);
            Kit.Size(Kit.Label(column, Texts.Get("wonder.replace.how", old.name, Content.rules.replaceCitizens), 18, TextAnchor.MiddleLeft, Kit.Dim), -1, 60);
            foreach (Content.BuildingDef d in Content.buildings.Where(d => d.group == old.group && d.id != old.id))
            {
                string other = d.id;
                RectTransform row = Shelf(column, Look(d, Math.Max(1, b.level)), 104);
                Words(row, d.name, d.info);
                Buy(row, Texts.Get("choose"), Rules.wonders.ReplacePrice(Village, b), () => app.Try(new PlayerAction { type = "replace", building = id, target = other }, () =>
                {
                    App.Sound.Play("place");
                    app.Windows.Close();
                }), 170, 62, Content.rules.replaceCitizens);
            }
        });

        /// <summary>So much of it the town has, in its stores or in its inventory.</summary>
        private long Has(string what) => Content.Item(what) == null ? Village.Amount(what) : Village.bag.Or(what, 0);

        internal Key Buy(Transform parent, string does, Bag price, Action click, float width = 190, float height = 62, int workers = 0, bool say = false, int times = 1)
        {
            Key b = Kit.Size(Kit.Button(parent, "", click, Kit.Go), width, height);
            b.name = "Button " + does;
            List<(string id, long n)> all = Loot.Of(Content, price).ToList();
            bool brief = all.Count > 2 && width < 200; // three long numbers would become too small to read
            List<(Pic look, string n, bool enough)> parts = all.Select(p => (Loot.Picture(Content, p.id), brief ? Texts.Short(p.n * times, true) : Texts.Number(p.n * times), Has(p.id) >= p.n * times)).ToList();
            if (workers > 0) parts.Add((Icons.Of("sign/citizen"), workers.ToString(), Rules.Citizens(Village) - Rules.BusyCitizens(Village) >= workers));
            if (parts.Count == 0)
            {
                b.Say(does, 20, TextAnchor.MiddleCenter);
                Kit.Suit(b, width, height);
                return b;
            }
            RectTransform lines = Kit.Column(b.Face, 0, TextAnchor.MiddleCenter);
            float high = height * 0.7f - 2;
            if (say)
            {
                Text words = Kit.Size(Kit.OneLine(Kit.Label(lines, does, 15, TextAnchor.MiddleCenter)), width - 18, 18);
                Kit.Rim(words, Kit.Go.rim);
                high -= 18;
            }
            Amounts(lines, parts, width - 20, high);
            return b;
        }

        /// <summary>Numbers with their pictures side by side, as large as the room allows: more than two of them in two lines, if that makes them larger.</summary>
        private static void Amounts(RectTransform lines, List<(Pic look, string n, bool enough)> parts, float room, float high)
        {
            const int Full = 21;
            const float Look = 1.2f, Gap = 7;
            List<Text> numbers = parts.Select(p => Kit.Label(lines, p.n, Full, TextAnchor.MiddleRight, p.enough ? Kit.Ink : Kit.Bad)).ToList();
            float Need(IEnumerable<Text> some) => some.Sum(t => t.preferredWidth + Full * Look + Gap);
            float Fits(int rows, int each) => Mathf.Min(1, high / rows / (Full * 1.25f), Enumerable.Range(0, rows).Min(r => room / Need(numbers.Skip(r * each).Take(each))));
            int half = (parts.Count + 1) / 2;
            float one = Fits(1, parts.Count), two = parts.Count > 2 ? Fits(2, half) : 0, k = Mathf.Max(one, two);
            (int rows, int each) = two > one ? (2, half) : (1, parts.Count);
            RectTransform row = null;
            for (int i = 0; i < parts.Count; i++)
            {
                if (i % each == 0) row = Kit.Size(Kit.Row(lines, 2, TextAnchor.MiddleCenter), room, high / rows);
                Text t = numbers[i];
                t.transform.SetParent(row, false);
                t.fontSize = Mathf.Max(9, Mathf.FloorToInt(Full * k));
                t.horizontalOverflow = HorizontalWrapMode.Overflow;
                Kit.Rim(t, Kit.Go.rim);
                Kit.Size(t, t.preferredWidth + 1, high / rows);
                Kit.Size(Kit.Whole(row, parts[i].look), Full * Look * k, Full * Look * k);
            }
        }

        /// <summary>What it takes, one below the other, red where the town has too little.</summary>
        internal void Price(RectTransform row, Bag price, float width)
        {
            RectTransform prices = Kit.Size(Kit.Column(row, 0, TextAnchor.MiddleRight), width);
            foreach ((string id, long n) in Loot.Of(Content, price))
            {
                RectTransform line = Kit.Size(Kit.Row(prices, 6, TextAnchor.MiddleRight), width, 26);
                Kit.Size(Kit.OneLine(Kit.Label(line, Texts.Number(n), 18, TextAnchor.MiddleRight, Village.Amount(id) >= n ? Kit.Ink : Kit.Bad)), width - 32, 26);
                Kit.Size(Kit.Whole(line, Loot.Picture(Content, id)), 26, 26);
            }
        }

        /// <summary>What the town has of these things, in the header of a hall.</summary>
        internal void Purse(params string[] things)
        {
            foreach (string id in things.Where(id => id == Folk || id == Goods.CROWNS || Village.Amount(id) > 0 || Rules.Storage(Village, id) > 0))
                Counter(id, id is Folk or Goods.CROWNS ? 112 : 142, () => id == Folk ? Math.Max(0, Rules.Citizens(Village) - Rules.BusyCitizens(Village)) + " / " + Rules.Citizens(Village) : Texts.Number(Village.Amount(id)));
        }

        /// <summary>A number in the header of a hall that keeps up to date by itself. Its sign lies over the end of its frame.</summary>
        internal void Counter(string sign, float width, Func<string> now)
        {
            RectTransform cell = Kit.Size(Kit.Box(app.Windows.Header, "Counter " + sign), width, 46);
            Image back = Kit.Part(cell, "counter");
            Kit.Fill(back.rectTransform, 17, 2, 0, 3);
            Kit.Pin(Kit.Whole(cell, Icons.Of("sign/" + sign)), 0, 0.5f, 0, 1, 42, 42);
            Text n = Kit.OneLine(Kit.Label(back.transform, "", 20));
            Kit.Fill(n.rectTransform, 29, 7, 8, 3);
            app.Windows.Live(() => n.text = now());
        }

        /// <summary>
        /// The end of a window about something that can be made better: what the next step costs, and beside it the same at once for Crowns.
        /// The time stands above each. What can be paid with something else as well has a button for each of these ways too.
        /// </summary>
        internal void Deal(string does, Bag price, long ms, int workers, bool able, Action go, PlayerAction same, Func<string> work, Action then, int xp = 0, params (Bag asks, Action go)[] others)
        {
            List<(Bag asks, Action go)> ways = others.Where(o => o.asks != null).Prepend((price, go)).ToList();
            const float Gap = 24;
            float wide = ways.Count > 2 ? 250 : 290;
            RectTransform foot = app.Windows.Foot(), above = Kit.Row(app.Windows.Band(false, 26, 4), Gap, TextAnchor.MiddleCenter);
            void Time(string says, int brings = 0)
            {
                RectTransform cell = Kit.Size(Kit.Row(above, 5, TextAnchor.MiddleCenter), wide, 26);
                Kit.Size(Kit.Whole(cell, Icons.Of("sign/clock")), 22, 22);
                Text t = Kit.Label(cell, says, 18, TextAnchor.MiddleLeft, app.Windows.Word);
                t.fontStyle = FontStyle.Bold;
                t.horizontalOverflow = HorizontalWrapMode.Overflow;
                if (brings == 0) return;
                Kit.Size(Kit.Whole(Kit.Size(Kit.Box(cell, "Brings"), 34, 24), Icons.Of("sign/xp")), 24, 24);
                Text gain = Kit.Label(cell, Texts.Get("xp.gain", Texts.Number(brings)), 18, TextAnchor.MiddleLeft, app.Windows.Word);
                gain.fontStyle = FontStyle.Bold;
                gain.horizontalOverflow = HorizontalWrapMode.Overflow;
            }
            if (same != null && app.Haste.AtOnce(foot, same, price, ms, able, work, then, wide, 66) != null) Time(Texts.Get("takes.nothing"));
            foreach ((Bag asks, Action click) in ways)
            {
                Buy(foot, does, asks, click, wide, 66, workers).interactable = able;
                Time(ms == 0 ? Texts.Get("takes.nothing") : Texts.Time(ms), xp);
            }
        }

        /// <summary>Whether a house is being raised and takes nothing new for as long. What cannot be begun in its window is grey then, and one line says why.</summary>
        internal bool Raised(RectTransform column, string house)
        {
            bool shut = Rules.Shut(Village, house);
            if (shut) Note(column, Closed(house), Kit.Bad, 50);
            return shut;
        }

        internal string Closed(string house) => Texts.Get("house.shut", Called(house));

        /// <summary>The end of a window about something that cannot be made better.</summary>
        internal void Highest() => Kit.Size(Kit.Over(app.Windows.Foot(), Texts.Get("building.highest"), 26, TextAnchor.MiddleCenter, Kit.Gold), 500, 60).fontStyle = FontStyle.Bold;

        // ---------------------------------------------------------------- one thing in a window of its own

        /// <summary>
        /// Its picture on a meadow with what there is to say below it, and beside it everything that can be counted: a sign, a name, how much it is, and
        /// what the next step makes of it. bare: it stands on the slab itself and not in a well.
        /// </summary>
        internal static void Sheet(RectTransform column, Pic look, string under, IEnumerable<(string sign, string name, string was, string will)> facts, bool bare)
        {
            const float Left = 300, Line = 47;
            List<(string sign, string name, string was, string will)> all = facts.ToList();
            int beside = all.Count > 5 ? 2 : 1, rows = (all.Count + beside - 1) / beside;
            float room = (bare ? 858 : Windows.Column) - Left - 10, each = (room - 28) / beside;
            RectTransform both = Kit.Row(column, 10, TextAnchor.UpperLeft), side = Kit.Column(both, 8);
            Image meadow = Kit.Size(Kit.Part(side, "grass"), Left, bare ? 250 : 200);
            Kit.Fill(Kit.Whole(meadow.transform, look), 20, 18, 20, 18);
            Text words = Kit.Label(side, under, 16, TextAnchor.UpperLeft, bare ? Kit.Brown : Kit.Dim);
            float said = under.Length == 0 ? 0 : Kit.High(words, Left - 8), high = Mathf.Max(meadow.GetComponent<LayoutElement>().preferredHeight + (said > 0 ? said + 10 : 0), rows * Line + 26);
            Kit.Size(words, Left - 4, said);
            Kit.Size(side, Left, high);
            Kit.Size(both, -1, high);
            Transform well = Kit.Size(bare ? Kit.Part(both, "well") : Kit.Panel(both, Kit.Shelf, false), room, high).transform;
            for (int i = 0; i < all.Count; i++)
            {
                (string sign, string name, string was, string will) = all[i];
                RectTransform cell = Kit.Pin(Kit.Box(well, "Fact"), 0, 1, 16 + i / rows * each, -13 - i % rows * Line, each - 6, Line);
                Kit.Pin(Kit.Whole(cell, Icons.Of("sign/" + sign)), 0, 0.5f, 0, 0, 38, 38);
                Text title = Kit.Pin(Kit.OneLine(Kit.Label(cell, name, 14, TextAnchor.LowerLeft, Kit.Dim)), 0, 1, 46, -1, each - 54, 19);
                title.fontStyle = FontStyle.Italic;
                RectTransform values = Kit.Pin(Kit.Row(cell, 8), 0, 1, 46, -19, each - 54, 25);
                bool grows = will != null && will != was;
                Text now = Kit.Label(values, was, 19);
                if (name.Length == 0) Kit.Fill((RectTransform)now.transform.parent, 46, 0, 6, 0); // a sentence and not a number
                if (!grows)
                {
                    Kit.Size(Kit.OneLine(now), each - 54, name.Length == 0 ? Line : 25);
                    continue;
                }
                now.horizontalOverflow = HorizontalWrapMode.Overflow;
                Text later = Kit.Label(values, "> " + will, 19, TextAnchor.MiddleLeft, Kit.Good);
                later.horizontalOverflow = HorizontalWrapMode.Overflow;
                while (now.fontSize > 11 && now.preferredWidth + later.preferredWidth + 8 > each - 54) now.fontSize = --later.fontSize;
            }
        }

        internal Pic Look(Content.BuildingDef def, int level) => Icons.Of(Pictures.Book.Role("building/" + def.id, app.Client.Shown.nation), Math.Max(1, level), def.size);

        internal string NeedsEra(int era) => Texts.Get("needs.era", era, Texts.Age(Content, era));

        /// <summary>"Takes 2m 30s   3 Citizens" for this level, or that it is done at once.</summary>
        internal string Takes(Content.BuildingDef def, int level)
        {
            long ms = Rules.BuildMs(Village, def, level);
            return ms == 0 ? Texts.Get("takes.nothing") : Texts.Get("takes", Texts.Time(ms)) + "   " + Citizens(Rules.Workers(Village, def, level));
        }

        internal static string Citizens(int n) => Texts.Get(n == 1 ? "citizen" : "citizens", n);

        internal void Countdown(RectTransform column, long from, long to)
        {
            RectTransform line = Kit.Size(Kit.Row(column, 12), -1, 30);
            Image back = Kit.Size(Kit.Track(line), 100, 24, 1);
            RectTransform fill = Kit.Meter(back.transform, Kit.Good);
            Text left = Kit.Size(Kit.OneLine(Kit.Over(line, "", 18, TextAnchor.MiddleLeft)), 104, 28);
            app.Windows.Live(() =>
            {
                Kit.Share(fill, (Client.Now - from) / (float)Math.Max(1, to - from));
                left.text = Texts.Time(to - Client.Now);
            });
        }

        // ---------------------------------------------------------------- cards

        /// <summary>
        /// A card in a hall: a picture on clay, or on grey stone while the thing cannot be had, with its name and one more line above it. low: how much
        /// room is left below the picture. Returns the card, for what else belongs on it.
        /// </summary>
        internal static RectTransform Card(RectTransform cards, string name, string under, Pic look, bool open, Color? clay = null, Action tell = null, float low = 84, int size = 19)
        {
            float wide = cards.GetComponent<GridLayoutGroup>().cellSize.x;
            RectTransform card = Kit.Box(cards, "Card");
            Image slab = Kit.Part(card, open ? "card" : "card-off");
            slab.pixelsPerUnitMultiplier = 0.75f; // its picture is smaller than this
            Kit.Fill(slab.rectTransform, -8, -10, -8, -6);
            if (open && clay != null) slab.color = clay.Value;
            RectTransform room = Kit.Whole(card, look);
            if (!open) room.GetComponentInChildren<RawImage>().color = new Color(0.7f, 0.7f, 0.72f, 0.62f);
            float line = wide - (tell == null ? 24 : 52);
            RectTransform words = Kit.Pin(Kit.Column(card, 0), 0, 1, 13, -9, line, 90);
            Text title = Kit.Over(words, name, size, TextAnchor.UpperLeft, open ? Kit.Gold : Dull);
            title.fontStyle = FontStyle.Bold;
            for (int s = size; s == size || (s > 12 && Kit.High(title, line) > title.fontSize * 2.5f); s--) // two lines, if they stay readable
            {
                (title.text, title.fontSize) = (name, s);
                Kit.Unbroken(title, line);
            }
            if (under.Length > 0) Kit.Over(words, under, size - 4, TextAnchor.UpperLeft).fontStyle = FontStyle.Italic;
            Kit.Fill(room, 10, low - 12, 10, Mathf.Max(30, Kit.High(title, line) + (under.Length > 0 ? size : 0) - 10)); // it may reach a little up between them
            if (tell != null) Kit.Pin(Kit.Sign(card, "info " + name, tell, Kit.Ask), 1, 1, -7, -7, 30, 38);
            return card;
        }

        /// <summary>A dark field with a golden rim, a picture in it and its number in the corner.</summary>
        internal static RectTransform Some(Transform parent, Pic look, string n, float side)
        {
            RectTransform cell = Kit.Size(Kit.Part(parent, "slot"), side, side).rectTransform;
            Kit.Fill(Kit.Whole(cell, look), side * 0.08f, side * 0.1f, side * 0.08f, side * 0.06f);
            Text number = Kit.Over(cell, n, Mathf.RoundToInt(side * 0.2f), TextAnchor.LowerRight);
            number.fontStyle = FontStyle.Bold;
            Kit.Fill(number.rectTransform, 2, side * 0.05f, side * 0.1f, 0);
            return cell;
        }

        /// <summary>Why a card is grey.</summary>
        internal static void Shut(RectTransform card, string why, float up = 12, bool locked = true)
        {
            Text words = Kit.Over(card, why, 16, TextAnchor.LowerCenter);
            words.fontStyle = FontStyle.Italic;
            (words.rectTransform.anchorMin, words.rectTransform.anchorMax) = (Vector2.zero, new Vector2(1, 0));
            (words.rectTransform.offsetMin, words.rectTransform.offsetMax) = (new Vector2(12, up), new Vector2(-12, up + 76));
            if (locked) Kit.Pin(Kit.Whole(card, Icons.Of("sign/lock")), 1, 1, -12, -48, 24, 28);
        }

        /// <summary>A line over the button of a card: how long it takes on the left, how many citizens on the right.</summary>
        private static void Takes(RectTransform card, long ms, int workers, float up)
        {
            RectTransform left = Kit.Pin(Kit.Row(card, 3), 0, 0, 13, up, 120, 22), right = Kit.Pin(Kit.Row(card, 3, TextAnchor.MiddleRight), 1, 0, -13, up, 80, 22);
            Kit.Size(Kit.Whole(left, Icons.Of("sign/clock")), 20, 20);
            Kit.Over(left, ms == 0 ? "0" + Texts.Get("time.s") : Texts.Time(ms), 17, TextAnchor.MiddleLeft).horizontalOverflow = HorizontalWrapMode.Overflow;
            if (workers == 0) return;
            Kit.Over(right, workers.ToString(), 17, TextAnchor.MiddleRight).horizontalOverflow = HorizontalWrapMode.Overflow;
            Kit.Size(Kit.Whole(right, Icons.Of("sign/citizen")), 21, 21);
        }

        // ---------------------------------------------------------------- build

        public void Build(string show = null)
        {
            if (show != null) category = Content.Building(show).category;
            wanted = show;
            app.Windows.Open(Texts.Get("build"), BuildList);
        }

        private void BuildList(RectTransform column)
        {
            app.Windows.Hall("leather", "stone", true);
            Purse("gold", "food", "oil", Goods.CROWNS, Folk);
            List<Key> tabs = app.Windows.Tabs(Categories, category, c => Texts.Get("category." + c), c =>
            {
                (category, wanted) = (c, null);
                app.Windows.Rebuild(false);
            }, c => c);
            for (int i = 0; i < Categories.Length; i++)
            {
                int fresh = Content.buildings.Count(d => d.category == Categories[i] && Fresh(d));
                if (fresh > 0) Kit.Badge(tabs[i].transform, fresh.ToString(), "badge", 0, over: -8); // the chosen tab lies over the edge of its neighbours
            }
            RectTransform cards = app.Windows.Cards(2, 232, 284);
            // first what can be built now, then what there is enough of, and last what a later age brings
            foreach ((Content.BuildingDef def, int order, string why) in Content.buildings.Where(b => b.category == category).Select(b => (b, Order(b, out string why), why))
                .OrderBy(x => x.Item2).ThenBy(x => x.Item2 < 2 ? x.b.group : FirstEra(x.b)))
                BuildCard(cards, def, order, why);
        }

        /// <summary>A kind of building that this age has brought and the town does not have yet.</summary>
        internal bool Fresh(Content.BuildingDef d)
        {
            int era = Rules.Era(Village);
            return d.group == 0 && d.maxByEra[era - 1] > 0 && FirstEra(d) == era && !Village.buildings.Exists(b => b.type == d.id);
        }

        /// <summary>0 if one more can be built, 1 if there are as many as there may be or something else has to come first, 2 if a later age brings it; and why.</summary>
        private int Order(Content.BuildingDef def, out string why)
        {
            int era = Rules.Era(Village), limit = Rules.Allowed(Village, def), owned = Village.buildings.Count(b => b.type == def.id);
            why = "";
            if (Ruin(def) != null && def.At(1).era <= era) return 0; // it stands there already, and waits
            if (limit == 0 || def.At(1).era > era)
            {
                why = NeedsEra(FirstEra(def));
                return 2;
            }
            Village.Building rival = def.group == 0 ? null : Rules.growth.Wonder(Village, def.group);
            if (rival != null && owned == 0) why = Texts.Get("wonder.taken", Content.Building(rival.type).name);
            else if (owned >= limit)
            {
                int later = def.maxByEra.FindIndex(n => n > def.maxByEra[era - 1]) + 1; // what has been learned comes on top in every age
                Content.SubjectDef lesson = More(def, era);
                why = lesson != null ? Texts.Get("build.tech", app.Schools.Name(lesson, 1)) : later > era ? Texts.Get("build.more", Texts.Age(Content, later)) : Texts.Get("build.most");
            }
            else if (def.needs.Length > 0 && !Rules.Standing(Village, def.needs)) why = Texts.Get("build.first", Called(def.needs));
            else if (!Rules.Known(Village, def)) why = Texts.Get("build.lesson");
            return why.Length > 0 ? 1 : 0;
        }

        /// <summary>What can be learned in this age already so that there may be more of these, or null.</summary>
        private Content.SubjectDef More(Content.BuildingDef def, int era)
        {
            foreach (Content.SubjectDef s in Content.growth.subjects.Where(s => s.era <= era))
            {
                int next = Rules.growth.LevelOf(Village, s.id) + 1;
                foreach (Content.GainDef g in s.gives.Where(g => g.kind == "most:" + def.id))
                {
                    int level = Math.Max(next, g.level); // some give more with every level, and some with a certain one
                    if (level <= s.most && Rules.growth.LessonEra(s.id, level) <= era && Growth.Given(g, level) > Growth.Given(g, next - 1)) return s;
                }
            }
            return null;
        }

        private void BuildCard(RectTransform cards, Content.BuildingDef def, int order, string why)
        {
            int owned = Village.buildings.Count(b => b.type == def.id), limit = Rules.Allowed(Village, def);
            string under = order == 2 ? "" : def.group > 0 ? order == 0 ? Texts.Get("wonder.age", Texts.Age(Content, def.group)) : Texts.Age(Content, def.group) : owned + " / " + Math.Max(owned, limit); // a ruin stands there before its age
            RectTransform card = Card(cards, def.name, under, Look(def, 1), order == 0, null, () => About(def));
            if (def.id == wanted) app.Windows.Reveal(card);
            if (order > 0)
            {
                Shut(card, why, 14, order == 2);
                return;
            }
            Village.Building ruin = Ruin(def);
            if (ruin != null)
            {
                Kit.Pin(Kit.Button(card, Texts.Get("repair"), () => Show(ruin), Kit.Go), 0.5f, 0, 0, 5, 206, 64);
                return;
            }
            Takes(card, Rules.BuildMs(Village, def, 1), Rules.Workers(Village, def, 1), 67);
            Key go = Buy(card, Texts.Get("build"), Rules.land.PlacePrice(Village, def), () =>
            {
                app.Windows.Close();
                app.Town.BeginPlacing(def.id);
            }, 206, 64);
            Kit.Pin(go, 0.5f, 0, 0, 5, 206, 64);
            go.name = "Button build " + def.id;
        }

        /// <summary>What a building is good for, before there is one.</summary>
        private void About(Content.BuildingDef def) => app.Windows.Over(def.name, column =>
        {
            app.Windows.Bare();
            Sheet(column, Look(def, 1), def.info, All(def, null, 1), true);
            Gifts(column, def);
        });

        /// <summary>What a wonder sends every day. The Drone Factory only says so where a chest comes to it.</summary>
        private void Gifts(RectTransform column, Content.BuildingDef def)
        {
            if (Rules.wonders.Gives(def) && (def.group > 0 || Village.buildings.Exists(b => b.type == def.id && Rules.wonders.Stands(Village, b)))) Words(Slip(column, Icons.Of("sign/" + Loot.Gift(def)), 84), Texts.Get("gift.every", Texts.Time(Rules.wonders.Wait(Village, def))), Gift(def));
        }

        /// <summary>The ruin of this building in the town, null if there is none or somebody is at work on it.</summary>
        internal Village.Building Ruin(Content.BuildingDef def) => def.ruin ? Village.buildings.Find(b => b.type == def.id && b.level == 0 && b.job == null) : null;

        /// <summary>Brings it into sight, with what its next level or its repair takes.</summary>
        internal void Show(Village.Building which)
        {
            app.Windows.Close();
            if (which == null) return; // gone since the button was drawn
            Choose(b => b.id == which.id, b => Building(b.id));
        }

        /// <summary>To the building that is needed: the ruin of it, or the list of what can be built.</summary>
        internal void ShowOrBuild(string type)
        {
            Village.Building ruin = Ruin(Content.Building(type));
            if (ruin != null) Show(ruin);
            else Build(type);
        }

        internal static int FirstEra(Content.BuildingDef def)
        {
            int i = def.maxByEra.FindIndex(n => n > 0);
            return Math.Max(i + 1, def.At(1).era);
        }

        // ---------------------------------------------------------------- one building

        public void Building(int id)
        {
            string type = Village.At(id)?.type;
            if (type == null) return; // gone since the button was drawn
            if (type == Land.ROAD) app.Depot.Roads();
            else app.Windows.Open("", column => Building(column, id));
        }

        private void Building(RectTransform column, int id)
        {
            Village.Building b = Village.At(id);
            if (b == null)
            {
                app.Windows.Close();
                return;
            }
            Content.BuildingDef def = Content.Building(b.type);
            bool ruin = b.level == 0 && def.ruin, more = b.level < def.levels.Count, asks = more && b.job == null && (b.level > 0 || ruin);
            Content.BuildingLevel next = asks ? def.At(b.level + 1) : null;
            app.Windows.Bare();
            app.Windows.Name(def.Called(b.level) + "   " + (b.level == 0 ? Texts.Get(!ruin ? "building.first" : b.job == null ? "building.ruin" : "building.repair") : Texts.Get("level.of", b.level, def.levels.Count)));
            Sheet(column, Look(def, asks ? b.level + 1 : b.level), def.info, All(def, b.level == 0 ? null : more ? def.At(b.level + 1) : null, Math.Max(1, b.level), b), true);
            foreach (Content.TacticDef t in Content.tactics.Where(t => def.id == Command.SILO && t.facility == def.id && b.level > 0)) // it stands ready for every battle, and costs nothing
            {
                int ready = Rules.command.Missiles(Village, false), from = def.levels.FindIndex(l => l.era >= t.eras[0]) + 1; // the first levels only defend
                Words(Slip(column, Loot.Tactic(t), 84), ready > 0 ? t.name + "   x" + ready : Texts.Get("commander.next", from, t.name), t.info);
            }
            if (def.power.Length > 0 && b.level > 0)
            {
                Content.TacticDef lent = Content.Tactic(def.power);
                Words(Slip(column, Loot.Tactic(lent), 84), lent.name, lent.info + "\n" + Texts.Get("wonder.lends"));
            }
            Gifts(column, def);
            if (b.sprung)
            {
                RectTransform trap = Slip(column, null, 78);
                Words(trap, Texts.Get("trap.sprung"), "", Kit.Bad);
                Buy(trap, Texts.Get("trap.set"), def.At(b.level).rearm, () => app.Try(new PlayerAction { type = "rearm", building = id }), 200, 62, 0, true);
                int gone = Village.buildings.Count(o => o.sprung);
                if (gone > 1) Buy(trap, Texts.Get("trap.all", gone), Rules.RearmPrice(Village, 0), () => app.Try(new PlayerAction { type = "rearm" }), 240, 62, 0, true);
            }
            if ((def.group > 0 || def.Is(Land.YARD)) && b.job == null)
            {
                string raze = def.group > 0 ? "wonder.raze" : "yard.raze", sure = def.group > 0 ? "wonder.raze.sure" : "yard.raze.sure";
                RectTransform place = asks ? Kit.Size(Kit.Row(column, 10, TextAnchor.MiddleCenter), -1, 66) : app.Windows.Foot();
                Kit.Size(Kit.Button(place, Texts.Get(raze), () => app.Windows.Ask(def.Called(b.level), Texts.Get(sure), Texts.Get(raze), () => app.Try(new PlayerAction { type = "raze", building = id })), Kit.Warn), 240, 62);
                if (def.group > 0) Kit.Size(Kit.Button(place, Texts.Get("wonder.replace"), () => Replace(id)), 240, 62);
                if (!asks) return;
            }
            if (b.job != null)
            {
                RectTransform work = app.Windows.Foot();
                Countdown(Kit.Size(Kit.Column(work, 0, TextAnchor.MiddleCenter), 400, 34), b.job.startedAt, b.job.endsAt);
                app.Alliance.HelpButton(work, Laws.BUILDING, id);
                app.Haste.Button(work, Haste.BUILDING, id, 180, 64);
            }
            else if (!more) Highest();
            if (!asks) return;
            void Said(string text, Color c) => Kit.Label(column, text, 17, TextAnchor.MiddleLeft, c);
            if (def.id == Growth.MANUFACTORY)
            {
                Content.ManufactoryDef m = Content.manufactory;
                IEnumerable<string> fresh = m.materials.Where(x => x.level == b.level + 1).Select(x => x.id).Concat(m.components.Where(x => x.level == b.level + 1).Select(x => x.id)).Select(x => Loot.Name(Content, x))
                    .Concat(m.munitions.Where(x => x.level == b.level + 1).Select(x => x.name));
                if (fresh.Any()) Said(Texts.Get("level.opens", b.level + 1, string.Join(", ", fresh)), Kit.Brown);
            }
            List<string> opens = Content.units.Where(u => u.trainable && u.At(1).researchLevel == b.level + 1 && Rules.TeacherOf(u) == def.id).Select(u => NameOf(u.id)).ToList();
            if (opens.Count > 0) Said(Texts.Get("level.opens", b.level + 1, string.Join(", ", opens)), Kit.Brown);
            int player = Rules.PlayerLevel(Village);
            bool grown = next.era <= Rules.Era(Village), occupied = Rules.Occupied(Village, def, Client.Now), allowed = grown && next.playerLevel <= player && !occupied;
            if (next.playerLevel > player) Said(Texts.Get("building.playerLevel", next.playerLevel, player), Kit.Rust);
            if (!grown) Said(NeedsEra(next.era), Kit.Rust);
            else if (occupied) Said(Texts.Get("building.occupied." + def.id), Kit.Rust);
            void Begun()
            {
                App.Sound.Play("raise");
                app.Windows.Close();
            }
            void Upgrade(int count, string with = "") => app.Try(new PlayerAction { type = "upgrade", target = with, building = id, count = count }, Begun);
            if (def.category == "core")
            {
                Said(Texts.Get("age.brings", Texts.Age(Content, b.level + 1)), Kit.Brown);
                app.Age.Brings(column, b.level + 1);
            }
            Bag inFood = Rules.OtherPrice(Village, def, b.level + 1);
            int alike = Village.buildings.Count(o => o.type == b.type && o.level == b.level && o.job == null);
            if (def.Is("wall") && allowed && next.seconds == 0 && alike > 1)
                foreach (int n in new[] { 10, alike }.Where(n => n <= alike).Distinct())
                {
                    RectTransform many = Shelf(column, null, 78);
                    Words(many, Texts.Get("building.alike", n), "");
                    Buy(many, "x" + n, Rules.BuildPrice(Village, def, b.level + 1), () => Upgrade(n), 240, 62, 0, true, n);
                    if (inFood != null) Buy(many, "x" + n, inFood, () => Upgrade(n, VillageRules.FOOD), 240, 62, 0, true, n);
                }
            Deal(Texts.Get(ruin ? "repair" : "upgrade"), Rules.BuildPrice(Village, def, b.level + 1), Rules.BuildMs(Village, def, b.level + 1), Rules.Workers(Village, def, b.level + 1), allowed, () => Upgrade(1),
                new PlayerAction { type = "upgrade", building = id, count = 1 }, () => Haste.BUILDING, Begun, Rules.NextXp(Village, b), (inFood, () => Upgrade(1, VillageRules.FOOD)), (app.Haste.Manuals(def, b.level + 1, 1), () => app.Haste.Teach(id, Array.Empty<int>(), Begun)));
        }

        internal string NameOf(string unit) => Nations.UnitName(Content, Village.nation, unit, Village.UnitLevel(unit));

        /// <summary>The blessing of a wonder, and everything that a level of a building can be counted by.</summary>
        private IEnumerable<(string, string, string, string)> All(Content.BuildingDef def, Content.BuildingLevel next, int level, Village.Building stands = null) =>
            def.gives.Select(g => ("fact-gift", "", Texts.Gives(Content, g, Rules.growth.Gives(Village, g)), (string)null)).Concat(Facts(def, def.At(level), next, level, stands));

        /// <summary>How far a building of this level shoots in this town, or from how far away it notices whoever calls out its guards, in thousandths of a tile.</summary>
        internal long Reach(Content.BuildingDef def, Content.BuildingLevel level)
        {
            Growth.Shield shield = Rules.growth.ShieldOf(Village, false);
            bool trap = def.Is("trap");
            if (level.guard != "" && !trap) return VillageRules.Notices(def, level.range + 100 * shield.About("sees:", def), shield.Of("alarm"));
            long far = level.range == 0 ? 0 : VillageRules.More(level.range, shield.About("reach:", def)) + 100 * shield.About("farther:", def);
            return trap && level.guard != "" && level.aims == "ground" ? VillageRules.More(far, shield.Of("alarm")) : far;
        }

        /// <summary>What a level has in this town: with everything the nation, the Library, the University and the others add, as in a battle. Each value has its sign.</summary>
        private IEnumerable<(string, string, string, string)> Facts(Content.BuildingDef def, Content.BuildingLevel a, Content.BuildingLevel b, int level, Village.Building stands)
        {
            (string, string, string, string) Fact(string sign, string key, Func<Content.BuildingLevel, string> of) => (sign, Texts.Get("fact." + key), of(a), b == null ? null : of(b));
            (string, string, string, string) ByLevel(string sign, string key, Func<int, string> of) => (sign, Texts.Get("fact." + key), of(level), b == null ? null : of(level + 1));
            int Learned(string kind) => Rules.growth.Tenths(Village, kind, false);
            Growth.Shield shield = stands == null ? Rules.growth.ShieldOf(Village, false) : Rules.growth.ShieldOver(Village, stands);
            int extra = shield.About("guards:", def) / 10, sooner = shield.About("quick:", def), roads = def.category == "core" ? shield.Sheltered(shield.roads) : 0;
            long Period(int ms) => Math.Max(Content.rules.tickMs, VillageRules.More(Math.Max(0, ms - 100 * shield.About("sooner:", def)), -sooner));
            // a Town Center and a Parliament do not shoot before somebody has learned it
            int cannon = def.id == Laws.PARLIAMENT ? shield.Of("parliament:cannon") > 0 ? 100 : 0 : def.category == "core" ? shield.Of(VillageRules.CANNON) / 10 : 100;
            bool shoots = a.damage > 0 && cannon > 0;
            if (!def.Is("trap") && !def.Is(Land.YARD)) yield return ByLevel("fact-health", "hp", n => Texts.Number(VillageRules.More(def.HpAt(n, Rules.Era(Village)), shield.Solid(def)) + roads));
            foreach (string id in Content.resources.Select(r => r.id).Append(Museum.FRAGMENTS))
                if (a.stores.Or(id, 0) > 0 || (b != null && b.stores.Or(id, 0) > 0))
                {
                    bool store = def.Is("storage") && stands != null && stands.level > 0; // it says what lies in it as well
                    string lies = store ? Texts.Number(Rules.Lying(Village, id)[Village.buildings.IndexOf(stands)]) + " / " : "";
                    yield return (id, Texts.Get(store ? "fact.lies" : "fact.stores", Loot.Name(Content, id)), lies + Texts.Number(Rules.Stocked(Village, id, a.stores.Or(id, 0))), b == null ? null : Texts.Number(Rules.Stocked(Village, id, b.stores.Or(id, 0))));
                }
            if (a.stores.Or(Goods.RUBIES, 0) > 0) yield return (Goods.RUBIES, Texts.Get("fact.stores", Loot.Name(Content, Goods.RUBIES)), Texts.Number(a.stores[Goods.RUBIES]), b == null ? null : Texts.Number(b.stores[Goods.RUBIES]));
            if (a.seats > 0) yield return Fact("councilor", "seats", l => l.seats.ToString());
            if (a.spare > 0) yield return Fact("fact-room", "spare", l => l.spare.ToString());
            if (a.ratePerHour > 0)
            {
                string brings = Pictures.Has("sign/" + a.produces) ? a.produces : "fact-gift";
                yield return Fact(brings, "rate", l => Texts.Number(Rules.Rate(Village, l, stands)));
                yield return ByLevel("fact-room", "holds", n => Texts.Number(Rules.Holds(Village, def, n)));
            }
            if (a.capacity > 0) yield return a.facility == Hired ? Fact("mercenary", "armies", l => Rules.Manned(Village, a.facility, l.capacity).ToString()) : Fact("fact-army", "capacity", l => Rules.Manned(Village, a.facility, l.capacity).ToString());
            if (a.army > 0) yield return Fact("fact-army", "capacity", l => Texts.Number(Rules.Places(Village, "capacity", l.army)));
            if (a.citizens > 0) yield return Fact("citizen", "citizens", l => l.citizens.ToString());
            if (shoots) yield return Fact("fact-damage", "damage", l => Texts.Number(VillageRules.More(VillageRules.Portion(l.damage + (l.led > 0 && Rules.Led(Village) ? l.led : 0), cannon), shield.Sharp(def))));
            if (shoots && a.periodMs > 0) yield return Fact("fact-time", "period", l => Texts.Tenths(Period(l.periodMs)) + Texts.Get("time.s"));
            if (a.range > 0 && (shoots || a.damage == 0)) yield return Fact("fact-range", "range", l => Texts.Tenths(Reach(def, l)));
            if (shoots && a.aims != "all") yield return Fact("fact-target", "aims", l => Texts.Get("fact.aims." + l.aims));
            if (a.guests > 0) yield return Fact("fact-guests", "guests", l => (l.guests + Rules.growth.Sum(Village, "guests", false)).ToString());
            if (a.warLoot > 0)
                foreach (string id in Content.eras[Rules.Era(Village) - 1].bounty.Keys.Append(Goods.RUBIES))
                    yield return (id, Texts.Get("fact.stores", Loot.Name(Content, id)), Texts.Number(Rules.WarLootRoom(Village, id, a)), b == null ? null : Texts.Number(Rules.WarLootRoom(Village, id, b)));
            if (extra > 0 && def.id == VillageRules.BLACKSMITH) extra = Content.rules.bonds.smiths[Rules.growth.Smith(Village.nation)];
            int Guards(Content.BuildingLevel l) => (def.id == Laws.PARLIAMENT && shield.Of("parliament:guards") == 0 ? 0 : l.guardCount) + extra; // and those of the Parliament do not come out before a law says so
            if (Guards(a) > 0) yield return Fact("fact-guard", "guards", l => Guards(l).ToString());
            if (a.slow > 0) yield return Fact("fact-speed", "slow", l => Texts.Percent(shield.Slowing(def, l)));
            if (a.dulls > 0) yield return Fact("fact-damage", "dulls", l => Texts.Percent(shield.Dulling(def, l)));
            if (a.slowMs > 0) yield return Fact("fact-time", "slowMs", l => Texts.Time(l.slowMs));
            if (a.alert > 0) yield return Fact("fact-range", "alert", l => Texts.Tenths(l.alert));
            if (a.lure > 0) yield return Fact("fact-range", "lure", l => Texts.Tenths(l.lure + 100 * shield.About("lures:", def)));
            int helped = shield.Of("wonders:defence") > 0 ? 100 : 0;
            if (def.stalls > 0) yield return ("fact-speed", Texts.Get("fact.slow"), Texts.Percent(VillageRules.More(def.stalls, helped)), null);
            if (def.tends.Count > 0) yield return ("fact-healing", Texts.Get("fact.tends", Texts.Time(def.tendMs)), Texts.Number(VillageRules.More(def.tends[Math.Min(Rules.Era(Village), def.tends.Count) - 1], helped)), null);
            if (def.stallReach + def.tendReach > 0) yield return ("fact-range", Texts.Get("fact.around"), Texts.Tenths(Math.Max(def.stallReach, def.tendReach)), null);
            if (a.lureMs > 0) yield return Fact("fact-time", "lureMs", l => Texts.Time(l.lureMs));
            if (a.coalitions > 0) yield return Fact("allies", "coalitions", l => l.coalitions.ToString());
            if (a.ships > 0) yield return Fact("ship", "ships", l => Texts.Number(l.ships));
            if (a.goodsRoom > 0) yield return Fact("goods", "goodsRoom", l => "+" + l.goodsRoom);
            if (a.vault > 0) yield return ByLevel("fact-vault", "vault", n => Texts.Number(Rules.depot.VaultAt(Village, "gold", n)));
            if (def.id == Haste.ARCHIVE) yield return Fact("speeds", "speeds", l => Texts.Percent(l.speeds));
            if (Content.Thing(def.id) is { } yields)
            {
                long usual = Rules.land.Usual(Village, yields), off = usual * yields.varies / 100;
                yield return (yields.pays, Texts.Get("fact.brings"), Texts.Number(Rules.land.Paid(Village, yields, usual - off, stands)) + " – " + Texts.Number(Rules.land.Paid(Village, yields, usual + off, stands)) + " " + Loot.Name(Content, yields.pays), null);
                yield return ("fact-time", Texts.Get("fact.rests"), Texts.Time(Rules.land.RestMs(Village, yields, stands)), null);
            }
            if (def.truceHours > 0)
            {
                yield return ("fact-shield", Texts.Get("fact.truce"), Texts.Time(app.Haste.Peace(def)), null);
                yield return ("fact-time", Texts.Get("fact.truce.again"), Texts.Time(Rules.wonders.TreatyWait(Village, def)), null);
            }
            if (def.id == Voyages.DOCK) yield return ByLevel("ship", "slots", n => Rules.voyages.Slots(n).ToString());
            if (def.id == Command.DRONES)
            {
                yield return ByLevel("drone", "drone", n => Texts.Tenths(VillageRules.More(Content.drones.radius[n - 1], Learned("drone:reach")) + 100 * Learned("drone:tiles")));
                yield return ByLevel("fact-range", "watch", n => Texts.Tenths(VillageRules.More(Content.drones.watchRadius[n - 1], Learned("drone:watch")) + 100 * Learned("drone:watchtiles")));
            }
            if (def.id == Museum.HOUSE)
            {
                yield return ByLevel("museum", "exhibits", n => Rules.museum.ExhibitsIn(Growth.HOME, n).ToString());
                yield return ByLevel("visit", "exhibits.war", n => Rules.museum.ExhibitsIn(Growth.WAR, n).ToString());
                yield return ByLevel("fact-room", "showcase", n => Rules.museum.Places(n).ToString());
            }
            if (def.id == Growth.MANUFACTORY)
            {
                Content.ManufactoryDef m = Content.manufactory;
                yield return ByLevel("gears", "production", n => m.production[n - 1].ToString());
                yield return ByLevel("wrench", "assembly", n => m.assembly[n - 1].ToString());
                yield return ByLevel("module", "munitions", n => m.munitions.Count(x => x.level <= n).ToString());
            }
            if (def.id == Laws.PARLIAMENT) yield return ByLevel("law", "luck", n => Texts.Percent(100 - Rules.laws.Odds(Village, n)[0]));
        }

        /// <summary>What the building of this kind is called that stands in the town, the highest of them.</summary>
        internal string Called(string type) => Content.Building(type).Called(Rules.Best(Village, type));

        /// <summary>Selects a building in the town and brings it into sight.</summary>
        internal void Choose(Func<Village.Building, bool> which, Action<Village.Building> then)
        {
            Village.Building b = Village.buildings.FirstOrDefault(which);
            if (b == null) return;
            app.Rig.LookAt(app.Town.PlaceOf(b.id), 8);
            app.Town.Select(b.id);
            then?.Invoke(b);
        }
    }
}
