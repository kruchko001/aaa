using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The Library with its fields, whose technologies stand on shelves by age, and the University with its masters, each with
    /// a tree of skills. What a technology or a skill gives, takes and needs stands in a window of its own.
    /// </summary>
    internal sealed class Schools
    {
        /// <summary>Half the way from one row of a tree to the next, the way between two columns, and the size of a slab.</summary>
        private const float Step = 76, Aside = 158, Slab = 98;
        /// <summary>As wide as the inside of a window.</summary>
        private const float Wide = 812;
        private static readonly Color Line = new(0.42f, 0.47f, 0.7f), Dark = new(0.36f, 0.37f, 0.45f);
        /// <summary>What is learned or being taught, and a button that is only its picture.</summary>
        private static readonly Skin Known = new(new Color(0.75f, 0.55f, 0.12f, 0.9f)), Clear = new(Color.clear);
        private readonly App app;

        public Schools(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private Growth Growth => app.Client.Rules.growth;
        private TownWindows Ui => app.TownWindows;

        /// <summary>A technology of the Library: each of its levels brings something of its own.</summary>
        private static bool Researched(Content.SubjectDef s) => s.school == Laws.LIBRARY;

        private int Level(Content.SubjectDef s) => Village.learned.Or(s.id, 0);

        private IEnumerable<Content.SubjectDef> Of(Content.FieldDef f) => Content.growth.subjects.Where(s => s.field == f.id);

        private string Gate(Content.SubjectDef s) => Growth.LessonGate(Village, s.id);

        /// <summary>It can be begun now, or paid for with Sapphires that are there.</summary>
        public bool Ready(Content.SubjectDef s) =>
            Gate(s) == VillageRules.OK && !app.Growth.Taught(s.id) && (!Growth.Strikes(s.id) || Village.Amount(Growth.SAPPHIRES) >= Growth.LessonPrice(Village, s.id, Level(s) + 1).Get(Growth.SAPPHIRES));

        // ---------------------------------------------------------------- names and pictures

        /// <summary>A plain skill has no name of its own: it is called like what it gives when it has reached that level.</summary>
        public string Name(Content.SubjectDef s, int level) => s.name.Length > 0 ? s.name.Replace("{0}", s.of) : All(s, Math.Max(1, level));

        /// <summary>What so many levels give together, one line for each kind: with some a level gives more from the fiftieth on, with some every level something of its own.</summary>
        private static IEnumerable<(string kind, int tenths)> Gains(Content.SubjectDef s, int level) => s.gives.GroupBy(g => g.kind).Select(k => (k.Key, k.Sum(g => Growth.Given(g, level))));

        private string All(Content.SubjectDef s, int level) => string.Join(", ", Gains(s, level).Select(g => Texts.Grows(Content, g.kind, g.tenths)));

        /// <summary>A technology or skill that is newer than this app shows what it gives.</summary>
        public Pic Picture(Content.SubjectDef s) => Pictures.Has("subject/" + s.id) ? Icons.Of("subject/" + s.id) : app.Growth.Of(s.gives[0].kind);

        private static Pic Portrait(Content.FieldDef f) => Icons.Of(Pictures.Has("field/" + f.id) ? "field/" + f.id : "building/" + f.school, 5, 3);

        /// <summary>The emblem of a skill lies on a slab of marble, with a badge that says what about the thing gets better.</summary>
        private void Lay(Transform slab, Content.SubjectDef s, float size, bool dark)
        {
            Color shade = dark ? Dark : Color.white;
            Kit.Fill(Kit.Picture(slab, Icons.Of(s.last ? "sign/crown" : "sign/slab")).rectTransform).GetComponent<RawImage>().color = shade;
            Kit.Pin(Kit.Whole(slab, Picture(s)), 0.5f, 0.5f, 0, size * 0.05f, size * 0.7f, size * 0.7f).GetComponentInChildren<RawImage>().color = shade;
            if (!Pictures.Has("badge/" + s.id)) return;
            Image back = Kit.Pin(Kit.Panel(slab, new Color(0.1f, 0.13f, 0.28f, 0.92f), false), 1, 1, 2, -2, size * 0.3f, size * 0.3f);
            Kit.Pin(Kit.Whole(back.transform, Icons.Of("badge/" + s.id)), 0.5f, 0.5f, 0, 0, size * 0.23f, size * 0.23f);
        }

        // ---------------------------------------------------------------- the fields of a house

        /// <summary>All fields of the Library, or all masters of the University, and how far this town is with each.</summary>
        public void Fields(RectTransform column, string house)
        {
            bool masters = house == Growth.UNIVERSITY;
            foreach (IGrouping<string, Content.FieldDef> study in Content.growth.fields.Where(f => f.school == house).GroupBy(f => f.study))
            {
                if (study.Key.Length > 0) TownWindows.Heading(column, study.Key);
                RectTransform row = null;
                int beside = masters ? 5 : 2, n = 0;
                foreach (Content.FieldDef f in study)
                {
                    if (n++ % beside == 0) row = Kit.Size(Kit.Row(column, 10), -1, masters ? 214 : 96);
                    if (masters) Master(row, f);
                    else Field(row, f);
                }
            }
        }

        private Button Card(RectTransform row, Content.FieldDef f, float width, float height)
        {
            Button card = Kit.Size(Kit.Button(row, "", () => Open(f), Kit.Shelf), width, height);
            card.name = "Button field " + f.id;
            return card;
        }

        private void Field(RectTransform row, Content.FieldDef f)
        {
            Button card = Card(row, f, 401, 96);
            Kit.Pin(Kit.Whole(card.transform, Portrait(f)), 0, 0.5f, 12, 0, 70, 70);
            Kit.Pin(Kit.OneLine(Kit.Label(card.transform, f.name, 20)), 0, 1, 94, -6, 284, 26);
            Kit.Pin(Kit.OneLine(Kit.Label(card.transform, f.title, 14, TextAnchor.UpperLeft, Kit.Dim)), 0, 1, 94, -33, 296, 34);
            Progress(card.transform, f, 0, 94, 200);
            if (Of(f).Any(Ready)) Mark(card.transform);
        }

        private void Master(RectTransform row, Content.FieldDef f)
        {
            Button card = Card(row, f, 154, 214);
            int first = Of(f).Min(s => s.era);
            bool open = first <= Rules.Era(Village);
            Kit.Pin(Kit.Picture(card.transform, Portrait(f)), 0.5f, 1, 0, -6, 142, 142).color = open ? Color.white : Dark;
            Kit.Pin(Kit.OneLine(Kit.Label(card.transform, f.name, 16, TextAnchor.MiddleCenter)), 0.5f, 1, 0, -150, 146, 36);
            if (open) Progress(card.transform, f, 0.5f, 0, 76);
            else Kit.Pin(Kit.OneLine(Kit.Label(card.transform, Texts.Age(Content, first), 14, TextAnchor.MiddleCenter, Kit.Bad)), 0.5f, 0, 0, 5, 146, 20);
            if (open && Of(f).Any(Ready)) Mark(card.transform);
        }

        /// <summary>Along the lower edge: the share that is learned, and "35 / 205".</summary>
        private void Progress(Transform card, Content.FieldDef f, float side, float x, float width)
        {
            int have = Of(f).Sum(Level), most = Of(f).Sum(s => s.most);
            RectTransform line = Kit.Pin(Kit.Box(card, "Progress"), side, 0, x, 6, width + 74, 18);
            int words = most > 999 ? 98 : 70;
            Image back = Kit.Pin(Kit.Track(line), 0, 0.5f, 4, 0, width + 62 - words, 16);
            Kit.Share(Kit.Meter(back.transform, have == most ? Kit.Gold : Kit.Good), have / (float)most);
            Kit.Pin(Kit.OneLine(Kit.Label(line, Texts.Number(have) + "\u00a0/\u00a0" + Texts.Number(most), 14, TextAnchor.MiddleRight, have == most ? Kit.Gold : Kit.Ink)), 1, 0.5f, -4, 0, words, 18);
        }

        /// <summary>Something can be learned here now.</summary>
        private static void Mark(Transform card)
        {
            Kit.Badge(card, "!", "badge-good", over: -2);
        }

        private void Open(Content.FieldDef f) => app.Windows.Over(f.name, column =>
        {
            app.Encyclopedia.Explains("library", f.school != Growth.UNIVERSITY ? "books" : f.id.StartsWith("strike") ? "strike-study" : "university");
            app.Growth.Study(f.school, false);
            if (f.school == Growth.UNIVERSITY) Tree(column, f);
            else Technologies(column, f);
        });

        // ---------------------------------------------------------------- technologies

        private void Technologies(RectTransform column, Content.FieldDef f)
        {
            const int beside = 4;
            RectTransform top = Kit.Size(Kit.Row(column, 12), -1, 34);
            Kit.Size(Kit.OneLine(Kit.Label(top, f.title, 18, TextAnchor.MiddleLeft, Kit.Dim)), 640, 34, 1);
            Kit.Size(Kit.OneLine(Kit.Label(top, Texts.Number(Of(f).Sum(Level)) + "\u00a0/\u00a0" + Texts.Number(Of(f).Sum(s => s.most)), 18, TextAnchor.MiddleRight, Kit.Gold)), 130, 34);
            if (f.building.Length > 0 && !Rules.Standing(Village, f.building)) TownWindows.Note(column, Texts.Get("lesson.building", Content.Building(f.building).name), Kit.Bad);
            int now = Rules.Era(Village);
            foreach (IGrouping<int, Content.SubjectDef> shelf in Of(f).GroupBy(s => s.era).OrderBy(g => g.Key))
            {
                TownWindows.Heading(column, Texts.Age(Content, shelf.Key));
                RectTransform row = null;
                int n = 0;
                foreach (Content.SubjectDef s in shelf)
                {
                    if (n++ % beside == 0) row = Kit.Size(Kit.Row(column, 10), -1, 140);
                    Technology(row, s, now);
                }
            }
        }

        private void Technology(RectTransform row, Content.SubjectDef s, int now)
        {
            int level = Level(s);
            bool taught = app.Growth.Taught(s.id), dark = level == 0 && Gate(s) != VillageRules.OK;
            Key card = Kit.Size(Kit.Button(row, "", () => Details(s), taught || level == s.most ? Known : Ready(s) ? Kit.Go : Kit.Shelf), 195, 140);
            card.name = "Button subject " + s.id;
            Image inside = Kit.Pin(Kit.Panel(card.transform, new Color(0.16f, 0.18f, 0.32f), false), 0.5f, 0.5f, 0, 0, 189, 134);
            Kit.Pin(Kit.Whole(inside.transform, Picture(s)), 0.5f, 1, 0, -6, 66, 62).GetComponentInChildren<RawImage>().color = dark ? new Color(1, 1, 1, 0.35f) : Color.white;
            Kit.Pin(Kit.OneLine(Kit.Label(inside.transform, s.name, 16, TextAnchor.MiddleCenter, dark ? Kit.Dim : Kit.Ink)), 0.5f, 1, 0, -70, 180, 38);
            float each = Mathf.Min(30, 168f / s.most - 4), left = -(s.most * (each + 4) - 4) / 2;
            for (int i = 1; i <= s.most; i++)
            {
                Image pip = Kit.Pin(Kit.Panel(inside.transform, i <= level ? Kit.Gold : Growth.LessonEra(s.id, i) <= now && !dark ? Kit.Plain.shade : new Color(0, 0, 0, 0.4f), false), 0.5f, 0, left + (i - 1) * (each + 4) + each / 2, 10, each, 9);
                pip.pixelsPerUnitMultiplier = 4;
            }
            if (taught) Kit.Pin(Kit.Picture(inside.transform, Icons.Of("sign/time")), 1, 1, -6, -6, 28, 28);
            else if (dark) Kit.Pin(Kit.Picture(inside.transform, Icons.Of("sign/lock")), 1, 1, -6, -6, 24, 24);
        }

        // ---------------------------------------------------------------- the tree of a master

        private void Tree(RectTransform column, Content.FieldDef f)
        {
            List<Content.SubjectDef> all = Of(f).ToList();
            RectTransform top = TownWindows.Shelf(column, Portrait(f), 108);
            bool strikes = all.Any(s => Growth.Strikes(s.id));
            TownWindows.Words(top, f.title, Texts.Get("school.levels", all.Sum(Level), all.Sum(s => s.most)) + (strikes ? "\n" + Texts.Get("school.sapphires", Texts.Number(Rules.Storage(Village, Growth.SAPPHIRES))) : ""));
            if (strikes)
            {
                Kit.Size(Kit.Picture(top, Icons.Of("sign/" + Growth.SAPPHIRES)), 34, 34);
                Kit.Size(Kit.OneLine(Kit.Label(top, Texts.Number(Village.Amount(Growth.SAPPHIRES)), 22, TextAnchor.MiddleLeft, Kit.Gold)), 90, 34);
            }
            int first = all.Min(s => s.y), last = all.Max(s => s.y);
            RectTransform tree = Kit.Size(Kit.Box(column, "Tree"), -1, (last - first) * Step + Slab + 44);
            Dictionary<string, Content.SubjectDef> by = all.ToDictionary(s => s.id);
            foreach (Content.SubjectDef s in all)
                foreach (string root in Near(s, by)) Link(tree, by[root], s, first, Level(by[root]) >= s.roots.Get(root));
            foreach (Content.SubjectDef s in all) Node(tree, s, first);
        }

        /// <summary>What a line is drawn from: what stands in the row before. What asks for everything has a line from its last row only.</summary>
        private static IEnumerable<string> Near(Content.SubjectDef s, Dictionary<string, Content.SubjectDef> by)
        {
            if (s.roots.Count <= 5) return s.roots.Keys;
            int row = s.roots.Keys.Max(r => by[r].y);
            return s.roots.Keys.Where(r => by[r].y == row);
        }

        private static float Middle(Content.SubjectDef s) => Wide / 2 + (s.x - 2) * Aside;

        private static void Link(RectTransform tree, Content.SubjectDef from, Content.SubjectDef to, int first, bool met)
        {
            float x1 = Middle(from), x2 = Middle(to), y1 = (from.y - first) * Step + Slab * 0.5f, y2 = (to.y - first) * Step + Slab * 0.5f;
            void Bar(float xa, float ya, float xb, float yb)
            {
                Image bar = Kit.Pin(Kit.Panel(tree, met ? Kit.Gold : Line, false), 0, 1, Mathf.Min(xa, xb) - 2, -Mathf.Min(ya, yb) + 2, Mathf.Abs(xa - xb) + 4, Mathf.Abs(ya - yb) + 4);
                bar.pixelsPerUnitMultiplier = 8;
            }
            if (from.y == to.y)
            {
                Bar(x1, y1, x2, y2);
                return;
            }
            float turn = y2 - Slab * 0.5f - 12; // shortly before it arrives
            Bar(x1, y1, x1, turn);
            if (x1 != x2) Bar(x1, turn, x2, turn);
            Bar(x2, turn, x2, y2);
        }

        private void Node(RectTransform tree, Content.SubjectDef s, int first)
        {
            int level = Level(s);
            bool taught = app.Growth.Taught(s.id), done = level == s.most, dark = level == 0 && Gate(s) != VillageRules.OK;
            Key node = Kit.Pin(Kit.Button(tree, "", () => Details(s), Clear), 0, 1, Middle(s) - Slab / 2, -(s.y - first) * Step, Slab, Slab);
            node.name = "Button subject " + s.id;
            if (Ready(s))
            {
                Image glow = Kit.Pin(Kit.Part(node.transform, "glow"), 0.5f, 0.5f, 0, 2, Slab + 34, Slab + 32);
                glow.color = new Color(0.62f, 1, 0.5f);
            }
            Lay(Kit.Fill(Kit.Box(node.transform, "Slab")), s, Slab, dark);
            Image pill = Kit.Pin(Kit.Panel(node.transform, done ? Kit.Gold : new Color(0.06f, 0.06f, 0.1f, 0.92f), false), 0.5f, 0, 0, 2, 68, 21);
            pill.pixelsPerUnitMultiplier = 2;
            Text count = Kit.OneLine(Kit.Label(pill.transform, level + "\u00a0/\u00a0" + s.most, 15, TextAnchor.MiddleCenter, done ? Kit.Brown : dark ? Kit.Dim : Kit.Ink));
            if (done) count.fontStyle = FontStyle.Bold; // dark letters on gold look thinner than light ones on dark
            if (taught) Kit.Pin(Kit.Picture(node.transform, Icons.Of("sign/time")), 0, 1, -4, 4, 32, 32);
            else if (dark) Kit.Pin(Kit.Picture(node.transform, Icons.Of("sign/lock")), 0, 1, 0, 0, 24, 24);
            if (s.name.Length > 0) Below(node.transform, Name(s, 1), done ? Kit.Gold : Kit.Dim);
        }

        /// <summary>The name of a skill stands on a ground of its own, because the line to the next row runs behind it.</summary>
        private static void Below(Transform node, string name, Color c)
        {
            const float wide = Aside - 6;
            Image ground = Kit.Panel(node, new Color(0.07f, 0.09f, 0.2f, 0.9f), false);
            Text text = Kit.Label(ground.transform, name, 14, TextAnchor.UpperCenter, c);
            Kit.Pin(ground, 0.5f, 0, 0, -38, Mathf.Min(wide, text.preferredWidth + 10), 36);
            Kit.OneLine(text);
        }

        // ---------------------------------------------------------------- one of them

        public void Details(Content.SubjectDef s) => app.Windows.Over(s.name.Length > 0 ? Name(s, 1) : Content.Field(s.field)?.name ?? "", column =>
        {
            int level = Level(s);
            string gate = Gate(s), place = app.Growth.PlaceOf(s.id);
            RectTransform top = TownWindows.Shelf(column, null, 122);
            RectTransform picture = Kit.Size(Kit.Box(top, "Picture"), 106, 106);
            if (Researched(s)) Kit.Fill(Kit.Whole(picture, Picture(s)), 8, 8, 8, 8);
            else Lay(picture, s, 106, false);
            RectTransform words = TownWindows.Words(top, Texts.Get("level.of", level, s.most), "");
            if (!Researched(s))
                foreach ((string kind, int tenths) in Gains(s, Math.Max(1, level)))
                    Kit.Label(words, Texts.Grows(Content, kind, tenths, level == 0 || level == s.most ? 0 : Gains(s, level + 1).First(g => g.kind == kind).tenths), 19, TextAnchor.MiddleLeft, level == 0 ? Kit.Ink : Kit.Gold);
            if (place != null) app.Growth.Running(column, place);
            else if (gate == VillageRules.OK) Begin(s, level, words);
            else Kit.Label(words, gate == VillageRules.MAX_LEVEL ? Texts.Get("building.highest") : app.Growth.Hindrance(Growth.HouseOf(s.id), s.id, gate), 17, TextAnchor.MiddleLeft, gate == VillageRules.MAX_LEVEL ? Kit.Gold : Kit.Bad);
            if (Researched(s)) Steps(column, s, level);
            else if (s.most > 1 && level < s.most)
                TownWindows.Note(column, Texts.Get("school.most", All(s, s.most)));
            Missing(column, s);
        });

        /// <summary>What the next level takes, and the button that begins it.</summary>
        private void Begin(Content.SubjectDef s, int level, RectTransform words)
        {
            RectTransform foot = app.Windows.Foot();
            int helpers = Growth.Helpers(Village, s.id);
            bool free = app.Growth.Place(Growth.HouseOf(s.id));
            Kit.Label(words, Texts.Get("takes", Texts.Time(Growth.LessonMs(Village, s.id, level + 1))) + app.Growth.Brings(s.id, level + 1) + (helpers > 0 ? "   " + TownWindows.Citizens(helpers) : ""), 17, TextAnchor.MiddleLeft, Kit.Dim);
            if (!free) Kit.Label(words, Texts.Get("school.busy"), 17, TextAnchor.MiddleLeft, Kit.Bad);
            Bag price = Growth.LessonPrice(Village, s.id, level + 1);
            void Begun() => App.Sound.Play("study");
            app.Haste.AtOnce(foot, new PlayerAction { type = "learn", target = s.id }, price, Growth.LessonMs(Village, s.id, level + 1), free, () => app.Growth.PlaceOf(s.id), Begun, 290, 66);
            Button go = Ui.Buy(foot, Texts.Get("lesson.learn"), price, () => app.Try(new PlayerAction { type = "learn", target = s.id }, Begun), 290, 66, 0, true);
            go.name = "Button learn";
            go.interactable = free;
        }

        /// <summary>What each of the levels of a technology brings, and from which age on.</summary>
        private void Steps(RectTransform column, Content.SubjectDef s, int level)
        {
            for (int n = 1; n <= s.most; n++)
            {
                int step = n;
                Color c = n <= level ? Kit.Gold : n == level + 1 ? Kit.Ink : Kit.Dim;
                RectTransform row = Kit.Plate(column, 46, 12, n == level + 1 ? Kit.Plain : Kit.Shelf);
                if (n <= level) Kit.Size(Kit.Picture(row, Icons.Of("sign/check")), 26, 26);
                else Kit.Size(Kit.Label(row, n.ToString(), 18, TextAnchor.MiddleCenter, c), 26, 26);
                RectTransform lines = Kit.Size(Kit.Column(row, 0, TextAnchor.MiddleLeft), -1, -1, 1);
                lines.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
                foreach (Content.GainDef g in s.gives.Where(g => g.level == step)) Kit.Label(lines, Texts.Grows(Content, g.kind, g.tenths), 17, TextAnchor.MiddleLeft, c);
                int era = Growth.LessonEra(s.id, n);
                Content.AskDef a = s.later.Find(x => x.level == step && Village.learned.Or(x.subject, 0) < x.known);
                if (era > Rules.Era(Village)) Kit.Size(Kit.OneLine(Kit.Label(row, Texts.Age(Content, era), 15, TextAnchor.MiddleRight, Kit.Bad)), 170, 24);
                else if (a != null && n > level) Kit.Size(Kit.OneLine(Kit.Label(row, Texts.Get("lesson.house", Content.Subject(a.subject).name, a.known), 15, TextAnchor.MiddleRight, Kit.Bad)), 250, 24);
            }
        }

        /// <summary>What has to be learned before, as far as it is not, with the way there.</summary>
        private void Missing(RectTransform column, Content.SubjectDef s)
        {
            int next = Level(s) + 1;
            if (Growth.Prepared(Village, s, next)) return;
            List<(Content.SubjectDef root, int level)> Short(IEnumerable<(string id, int level)> asked) => asked.Where(a => Village.learned.Or(a.id, 0) < a.level).Select(a => (Content.Subject(a.id), a.level)).ToList();
            List<(Content.SubjectDef root, int level)> all = Short(s.later.Where(a => a.level == next).Select(a => (a.subject, a.known)));
            if (all.Count == 0) all = Short(s.roots.Select(r => (r.Key, r.Value)));
            TownWindows.Heading(column, all.Count > 5 ? Texts.Get("school.all", s.roots.Count - all.Count, s.roots.Count) : Texts.Get(s.any && all.Count > 1 ? "school.any" : "school.first"));
            foreach ((Content.SubjectDef root, int level) in all.Take(5))
            {
                Content.SubjectDef mine = root;
                RectTransform row = TownWindows.Shelf(column, Picture(root), 64);
                TownWindows.Words(row, Name(root, level), Texts.Get("school.until", Level(root), level), Kit.Bad);
                Kit.Size(Kit.Button(row, Texts.Get("show"), () => Details(mine)), 130, 50);
            }
        }
    }
}
