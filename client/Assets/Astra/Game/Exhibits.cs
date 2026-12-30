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
    /// The inside of the Museum: the exhibits of both halls, the Showcase, the artifacts that are not on display, the place where new ones
    /// are crafted, and what all of them give together.
    /// </summary>
    internal sealed class Exhibits
    {
        private const string Storage = "storage", Workshop = "craft", Benefits = "benefits";
        private static readonly string[] Halls = { Growth.HOME, Growth.WAR };
        private static readonly string[] Rooms = { Growth.HOME, Growth.WAR, Museum.SHOWCASE, Storage, Workshop, Benefits };
        /// <summary>Standard, Remarkable, Exceptional, Immaculate, Pristine, Mythical: one for each star.</summary>
        internal static readonly Color[] Qualities = { new(0.75f, 0.77f, 0.82f), new(0.5f, 0.84f, 0.5f), new(0.52f, 0.7f, 1f), new(0.82f, 0.6f, 1f), new(1f, 0.8f, 0.35f), new(1f, 0.52f, 0.45f) };
        /// <summary>
        /// A display case is twice as high as it is wide. On their cards eight of them stand side by side, and seven artifacts of the storage, which are Broad.
        /// The longest names need three lines.
        /// </summary>
        private const float Wide = 94, Broad = 109, Gap = 8, Stand = 84, Star = 14, Name = 38, Tall = Stand * 2 + Star + Name + 4;

        private readonly App app;
        private string room = Growth.HOME;
        /// <summary>The type to which the storage is narrowed down; empty for all of them.</summary>
        private string only = "";

        public Exhibits(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Content.MuseumDef Def => app.Client.Content.museum;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private Museum Museum => app.Client.Rules.museum;

        private Content.FindDef Of(Village.Find f) => Content.Find(f.kind);

        private static Pic Portrait(Village.Find f) => Icons.Of("sign/" + f.kind);

        private static string Quality(int stars) => Texts.Get("museum.quality." + stars);

        private string Named(string type) => Museum.Type(type).name;

        /// <summary>All artifacts of which this device knows already what they are.</summary>
        private IEnumerable<Village.Find> All => Village.finds.Where(f => f.house == Museum.HOUSE && f.kind.Length > 0);

        /// <summary>The best ones first.</summary>
        private IEnumerable<Village.Find> Best(IEnumerable<Village.Find> some) =>
            some.OrderByDescending(f => f.mythical).ThenByDescending(Museum.Precious).ThenByDescending(f => f.rank).ThenByDescending(f => f.levels.Sum()).ThenByDescending(f => f.id);

        /// <summary>One line about the Museum for the list of all houses.</summary>
        internal string State() => Texts.Get("museum.state", All.Count(f => f.wing == Growth.HOME), Museum.ExhibitsIn(Growth.HOME, Museum.Level(Village)) + Museum.Extra(Village),
            Texts.Number(Village.Amount(Museum.FRAGMENTS)));

        /// <summary>What an artifact looks like on which somebody works, and what is being done.</summary>
        internal (Pic look, string name) Unlocked(int id)
        {
            Village.Find f = Village.Treasure(id);
            return f == null ? (Icons.Of("sign/artifact"), "") : (Portrait(f), Texts.Get("museum.unlocking", Of(f).name, f.rank + 1));
        }

        public void Open(string show = null)
        {
            if (show != null) room = show;
            app.Windows.Open(Content.Building(Museum.HOUSE).name, column =>
            {
                app.Encyclopedia.Explains("museum", room switch
                {
                    Growth.WAR => "world-war-hall",
                    Museum.SHOWCASE => "artifact-showcase",
                    Storage => "artifact-storage",
                    Workshop => "crafting",
                    Benefits => "artifact-active-benefits",
                    _ => "museum-overview",
                });
                app.Windows.Hall("curtain", "wood");
                app.Windows.Tabs(Rooms, room, r => Texts.Get("museum.tab." + r), r =>
                {
                    room = r;
                    app.Windows.Rebuild(false);
                });
                switch (room)
                {
                    case Museum.SHOWCASE:
                        Showcase(column);
                        break;
                    case Storage:
                        Stored(column);
                        break;
                    case Workshop:
                        Craft(column);
                        break;
                    case Benefits:
                        foreach (string hall in Halls) Sums(column, hall);
                        break;
                    default:
                        Hall(column, room);
                        break;
                }
            });
        }

        // ---------------------------------------------------------------- how an artifact looks

        /// <summary>The stars and a name, one below the other at the foot of a card.</summary>
        private static void Foot(Transform card, int stars, string name, float width, Color? c = null)
        {
            RectTransform row = Kit.Pin(Kit.Row(card, 0, TextAnchor.MiddleCenter), 0.5f, 0, 0, Name + 2, width, Star);
            for (int i = 0; i < stars; i++) Kit.Size(Kit.Picture(row, Icons.Of("sign/star")), Star, Star);
            Kit.Pin(Kit.OneLine(Kit.Unbroken(Kit.Label(card, name, 14, TextAnchor.MiddleCenter, c), width - 4)), 0.5f, 0, 0, 2, width - 4, Name);
        }

        /// <summary>A display case: with an artifact in the glass, free, or still under its cloth. The brass plate tells what for it is.</summary>
        private Button Case(Transform parent, string hall, string type, Village.Find f, string under, bool shut, Action click)
        {
            Button b = Kit.Size(Kit.Button(parent, "", click, Kit.Shelf), Wide, Tall);
            b.name = "Button case " + (type.Length > 0 ? type : "any");
            b.interactable = click != null;
            RawImage stand = Kit.Pin(Kit.Picture(b.transform, Icons.Of("sign/case-" + hall + (shut ? "-shut" : ""))), 0.5f, 1, 0, 0, Stand, Stand * 2);
            if (f != null)
            {
                b.name = "Button artifact " + f.kind;
                Kit.Pin(Kit.Whole(stand.transform, Portrait(f)), 0.5f, 1, 0, -Stand * 0.27f, Stand * 0.55f, Stand * 1.06f);
            }
            else if (!shut) Kit.Pin(Kit.Label(stand.transform, "+", 40, TextAnchor.MiddleCenter, Kit.Gold), 0.5f, 1, 0, -Stand * 0.5f, 50, 50);
            if (type.Length > 0) Kit.Pin(Kit.Picture(stand.transform, Icons.Of("sign/type-" + type)), 0.5f, 0, 0, Stand * 0.095f, 24, 24);
            Foot(b.transform, f?.rank ?? 0, f == null ? under : Of(f).name, Wide, f == null ? Kit.Dim : Qualities[f.rank - 1]);
            return b;
        }

        /// <summary>An artifact that is not on display.</summary>
        private Button Piece(Transform parent, Village.Find f, Action click, float width = Broad)
        {
            float tall = width;
            Button b = Kit.Size(Kit.Button(parent, "", click, Kit.Shelf), width, tall + Star + Name + 8);
            b.name = "Button artifact " + f.kind;
            Kit.Pin(Kit.Whole(b.transform, Portrait(f)), 0.5f, 1, 0, -4, width - 26, tall - 4);
            Kit.Pin(Kit.Picture(b.transform, Icons.Of("sign/type-" + Museum.TypeOf(f))), 0, 1, 3, -3, 25, 25);
            if (Museum.Unlocking(Village, f)) Kit.Pin(Kit.Picture(b.transform, Icons.Of("sign/finish")), 1, 1, -3, -3, 25, 25);
            Foot(b.transform, f.rank, Of(f).name, width, Qualities[f.rank - 1]);
            return b;
        }

        // ---------------------------------------------------------------- the two halls

        private void Hall(RectTransform column, string hall)
        {
            int level = Museum.Level(Village);
            bool open = Museum.Opens(Village, hall);
            if (!open) TownWindows.Note(column, Texts.Get("museum.war.gate"), Kit.Bad, 44);
            else if (hall == Growth.WAR && Village.warDay > Client.Now) TownWindows.Note(column, Texts.Get("museum.war.day"), Kit.Gold, 44);
            if (open) Loadouts(column, hall);
            List<Action<RectTransform>> cases = new();
            List<Village.Find> beyond = new();
            foreach (Content.TypeDef t in Def.types)
            {
                string type = t.id;
                int exhibits = Museum.Exhibits(t, hall, level), n = 0;
                List<Village.Find> here = Best(All.Where(f => f.wing == hall && Museum.TypeOf(f) == type)).ToList();
                foreach (int at in Museum.Opened(t, hall))
                {
                    Village.Find f = n < here.Count ? here[n] : null;
                    bool shut = !open || n >= exhibits;
                    n++;
                    cases.Add(row => Case(row, hall, type, shut ? null : f, at > level ? Texts.Get("level", at) : t.name, shut,
                        shut ? null : f == null ? () => Choose(hall, type) : () => Details(f.id)));
                }
                beyond.AddRange(here.Skip(exhibits));
            }
            string wonder = Content.Building(Museum.HERMITAGE).name;
            bool more = open && Museum.Extra(Village) > 0; // one for any type, which no level brings
            Village.Find guest = beyond.FirstOrDefault();
            cases.Add(row => Case(row, hall, guest == null ? "" : Museum.TypeOf(guest), more ? guest : null, wonder, !more, !more ? null : guest == null ? () => Choose(hall, "") : () => Details(guest.id)));
            Lay(column, cases, Wide, Tall, (row, card) => card(row));
        }

        /// <summary>Each loadout of a hall keeps its artifacts until it is put on display again.</summary>
        private void Loadouts(RectTransform column, string hall)
        {
            RectTransform row = Kit.Size(Kit.Row(column, 8), -1, 46);
            Kit.Size(Kit.Label(row, Texts.Get("museum.loadouts"), 18, TextAnchor.MiddleLeft, Kit.Gold), 128, 44);
            int now = Museum.Arranged(Village, hall);
            for (int i = 0; i < Def.loadouts; i++)
            {
                int mine = i;
                Kit.Size(Kit.Button(row, (i + 1).ToString(), () =>
                {
                    if (mine != now && app.Try(new PlayerAction { type = "arrange", target = hall, x = mine })) App.Sound.Play("place");
                }, i == now ? Kit.Go : Kit.Plain), 54, 44).name = "Button loadout " + (i + 1);
            }
            Kit.Size(Kit.Label(row, Texts.Get("museum.loadouts.note"), 15, TextAnchor.MiddleLeft, Kit.Dim), -1, 44, 1);
        }

        /// <summary>Cards of one size, as many side by side as there is room for.</summary>
        internal static void Lay<T>(RectTransform column, IEnumerable<T> all, float width, float height, Action<RectTransform, T> card)
        {
            int beside = Mathf.FloorToInt((812 + Gap) / (width + Gap)), n = 0;
            RectTransform row = null;
            foreach (T one in all)
            {
                if (n++ % beside == 0) row = Kit.Size(Kit.Row(column, Gap), -1, height);
                card(row, one);
            }
        }

        /// <summary>Everything from the storage that could stand in a free exhibit of this type; without a type in the one for all of them. The same for a place in the Showcase.</summary>
        private void Choose(string hall, string type, bool showcase = false) => app.Windows.Over(Texts.Get(showcase ? "museum.tab.showcase" : "museum.choose"), column =>
        {
            app.Encyclopedia.Explains("museum", showcase ? "artifact-showcase" : "exhibits");
            string where = showcase ? Museum.SHOWCASE : hall;
            List<Village.Find> some = Best(All.Where(f => f.wing == "" && Museum.HallOf(f) == hall && !Museum.Unlocking(Village, f)
                && (showcase ? Museum.Precious(f) : type.Length > 0 ? Museum.TypeOf(f) == type : !f.mythical))).ToList();
            if (some.Count == 0) TownWindows.Note(column, Texts.Get(showcase || type is Museum.LEGENDARY or Museum.MYTHICAL ? "museum.choose.rare" : "museum.choose.none"), null, 80);
            foreach (Village.Find f in some.Take(40))
            {
                int id = f.id;
                RectTransform row = TownWindows.Shelf(column, Portrait(f), 100);
                RectTransform words = TownWindows.Words(row, Of(f).name, string.Join(", ", Enumerable.Range(0, f.rank).Select(i => Gives(f, i))));
                Kit.Label(words, Quality(f.rank) + "   " + Named(Museum.TypeOf(f)), 16, TextAnchor.MiddleLeft, Qualities[f.rank - 1]).transform.SetSiblingIndex(1);
                Kit.Size(Kit.Button(row, Texts.Get("museum.display"), () =>
                {
                    if (Move(id, where)) app.Windows.Close();
                }, Kit.Go, null, 18), 130, 58).name = "Button display " + f.kind;
            }
        });

        private bool Move(int id, string where)
        {
            if (!app.Try(new PlayerAction { type = "display", building = id, target = where })) return false;
            App.Sound.Play("place");
            return true;
        }

        /// <summary>One of its benefits as it is now, or as it was and will be.</summary>
        private string Gives(Village.Find f, int at, bool next = false)
        {
            string kind = Museum.Benefit(f, at);
            if (kind.Length == 0) return "..."; // drawn anew, and only the server knows it yet
            return Texts.Grows(Content, kind, Museum.WorthIn(Village, f, at, f.levels[at]), next ? Museum.WorthIn(Village, f, at, f.levels[at] + 1) : 0);
        }

        // ---------------------------------------------------------------- one artifact

        /// <summary>What an artifact gives, and everything that can be done with it.</summary>
        private void Details(int id) => app.Windows.Over(Content.Building(Museum.HOUSE).name, column =>
        {
            app.Encyclopedia.Explains("museum", "leveling-up-benefits");
            Village.Find f = Village.Treasure(id);
            if (f == null)
            {
                app.Windows.Close();
                return;
            }
            string type = Museum.TypeOf(f), hall = Museum.HallOf(f);
            bool shut = Museum.Locked(Village, f, Client.Now), busy = Museum.Unlocking(Village, f);
            RectTransform top = Kit.Plate(column, 124, 14);
            Kit.Size(Kit.Whole(top, Portrait(f)), 92, 112);
            RectTransform words = Kit.Size(Kit.Column(top, 3, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Size(Kit.OneLine(Kit.Label(words, Of(f).name, 22)), -1, 30);
            RectTransform line = Kit.Size(Kit.Row(words, 0), -1, 24);
            for (int i = 0; i < f.rank; i++) Kit.Size(Kit.Picture(line, Icons.Of("sign/star")), 20, 20);
            Kit.Size(Kit.Label(line, "  " + Quality(f.rank), 17, TextAnchor.MiddleLeft, Qualities[f.rank - 1]), 200, 24);
            line = Kit.Size(Kit.Row(words, 8), -1, 26);
            Kit.Size(Kit.Picture(line, Icons.Of("sign/type-" + type)), 26, 26);
            Kit.Size(Kit.Label(line, Named(type) + "   " + Texts.Get("museum.tab." + hall), 16), 300, 26);
            string place = f.wing == "" ? Storage : f.wing == Museum.SHOWCASE ? f.wing : "hall";
            Kit.Label(words, shut ? Texts.Get("museum.war.day") : f.wing == Museum.SHOWCASE && Museum.Exhibited(Village, f) ? Texts.Get("museum.inactive") : Texts.Get("museum.at." + place),
                16, TextAnchor.MiddleLeft, f.wing == "" ? Kit.Dim : Kit.Gold);
            Work(top, f, busy, shut);
            for (int i = 0; i < f.levels.Count; i++) Benefit(column, f, i, shut);
            bool gate = Museum.Opens(Village, hall);
            if (!gate) TownWindows.Note(column, Texts.Get("museum.war.gate"), Kit.Bad, 44);

            RectTransform foot = app.Windows.Foot();
            Button Do(string text, Action act, Skin skin, string name)
            {
                Button b = Kit.Size(Kit.Button(foot, text, act, skin, null, 17), 190, 58);
                b.name = "Button " + name;
                return b;
            }
            if (f.wing != "") Do(Texts.Get("museum.remove"), () => Move(id, ""), Kit.Plain, "remove").interactable = !shut;
            if (f.wing != hall)
            {
                bool room = gate && Museum.Free(Village, hall, type);
                Do(Texts.Get(room || !gate ? "museum.display" : "museum.full"), () => Move(id, hall), Kit.Go, "display").interactable = room && !busy && !shut;
            }
            if (Museum.Precious(f) && f.wing != Museum.SHOWCASE)
                Do(Texts.Get("museum.tab.showcase"), () => Move(id, Museum.SHOWCASE), Kit.Go, "showcase").interactable =
                    gate && Museum.Showing(Village, hall) < Museum.Places(Museum.Level(Village)) && !busy && !shut;
            if (Museum.Precious(f) && f.wing == Museum.SHOWCASE) Do(Texts.Get("museum.pick"), () => Pick(id), Kit.Go, "pick").interactable = !shut;
            if (f.wing == "") Do(Texts.Get("museum.sell"), () => app.Windows.Ask(Of(f).name, Texts.Get("museum.sell.sure", string.Join(", ", Loot.Of(Content, Museum.Price(Village, f)).Select(x => Texts.Number(x.n) + " " + Loot.Name(Content, x.id)))), Texts.Get("museum.sell"), () =>
            {
                if (app.Try(new PlayerAction { type = "sell", building = id })) App.Sound.Play("claim");
                Open();
            }, () => Again(id)), Kit.Warn, "sell").interactable = !busy;
        });

        /// <summary>Back to this artifact after a question.</summary>
        private void Again(int id)
        {
            Open();
            Details(id);
        }

        /// <summary>The next star: what it asks for, or how long it still takes.</summary>
        private void Work(RectTransform top, Village.Find f, bool busy, bool shut)
        {
            Content.UnlockDef next = Museum.Next(f);
            if (next == null) return;
            int id = f.id;
            RectTransform side = Kit.Size(Kit.Column(top, 5, TextAnchor.MiddleLeft), 300);
            Kit.Size(Kit.OneLine(Kit.Label(side, Texts.Get(busy ? "museum.star.now" : "museum.star"), 17, TextAnchor.MiddleLeft, Kit.Gold)), 300, 22);
            if (busy)
            {
                Village.Lesson l = Village.lessons[Museum.HOUSE];
                RectTransform meter = Kit.Size(Kit.Column(side, 0), 300, 30);
                meter.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
                app.TownWindows.Countdown(meter, l.startedAt, l.endsAt);
                RectTransform keys = Kit.Size(Kit.Row(side, 10), 300, 50);
                app.Haste.Button(keys, Museum.HOUSE, 0, 140, 50);
                Kit.Size(Kit.Button(keys, Texts.Get("cancel"), () => app.TownWindows.Stop(Texts.Get("museum.star.now"), new PlayerAction { type = "cancelLesson", target = Museum.HOUSE }), Kit.Warn), 140, 50);
                return;
            }
            bool other = Village.lessons.ContainsKey(Museum.HOUSE);
            Kit.Size(Kit.OneLine(Kit.Label(side, other ? Texts.Get("museum.star.other") : Texts.Get("takes", Texts.Time(Museum.UnlockMs(Village, next))) + (f.wing == "" ? "" : ". " + Texts.Get("museum.star.out")), 15,
                TextAnchor.MiddleLeft, other ? Kit.Bad : Kit.Dim)), 300, 34);
            RectTransform row = Kit.Size(Kit.Row(side, 10), 300, 52);
            Button go = app.TownWindows.Buy(row, Texts.Get("museum.unlock"), Museum.UnlockPrice(Village, next), () => app.Try(new PlayerAction { type = "unlock", building = id }, () => App.Sound.Play("study")), 230, 58, 0, true);
            go.name = "Button unlock";
            go.interactable = !other && !shut;
        }

        private void Benefit(RectTransform column, Village.Find f, int at, bool shut)
        {
            int id = f.id;
            string kind = Museum.Benefit(f, at);
            bool open = at < f.rank, more = open && f.levels[at] < Museum.LevelMost() && kind.Length > 0;
            RectTransform row = Kit.Plate(column, 54, 10, open ? null : Kit.Shut);
            Kit.Size(Kit.Picture(row, open && kind.Length > 0 ? app.Growth.Of(kind) : Icons.Of("sign/lock")), 44, 44);
            RectTransform words = Kit.Size(Kit.Column(row, 1, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, Gives(f, at, more), 17, TextAnchor.MiddleLeft, open ? Kit.Ink : Kit.Dim);
            Kit.Label(words, (open ? Texts.Get("level.of", f.levels[at], Museum.LevelMost()) : Texts.Get("museum.later", at + 1)) + (Museum.Precious(f) ? "" : "   " + Texts.Get("museum.tier", Museum.Tier(f, at))),
                14, TextAnchor.MiddleLeft, Kit.Dim);
            if (more)
            {
                Button up = app.TownWindows.Buy(row, Texts.Get("museum.levelUp"), Museum.LevelPrice(Village, f, at), () => app.Try(new PlayerAction { type = "levelUp", building = id, x = at }, () => App.Sound.Play("study")), 180, 52);
                up.name = "Button level " + at;
                up.interactable = !shut;
            }
            if (!Museum.Rerolls(f, at)) return;
            Button again = HasteWindows.ForCrowns(row, Texts.Get("museum.reroll"), Def.rerollCrowns, () =>
            {
                if (f.redrawn > 0) Reroll(id, at);
                else app.Windows.Ask(Of(f).name, Texts.Get("museum.reroll.sure"), Texts.Get("museum.reroll"), () =>
                {
                    Again(id);
                    Reroll(id, at);
                }, () => Again(id));
            }, 104, 44).button;
            again.name = "Button reroll " + at;
            again.interactable = !shut && kind.Length > 0;
        }

        private void Reroll(int id, int at) => app.Bring(new PlayerAction { type = "reroll", building = id, x = at }, null, () =>
        {
            App.Sound.Play("claim");
            Village.Find f = Village.Treasure(id);
            if (f != null) app.Overlay.Notice(Texts.Get("museum.rerolled", Gives(f, at)));
        });

        // ---------------------------------------------------------------- the Showcase

        private void Showcase(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("museum.showcase.how"), null, 48);
            foreach (string h in Halls)
            {
                string hall = h;
                int places = Museum.Opens(Village, hall) ? Museum.Places(Museum.Level(Village)) : 0;
                List<Village.Find> here = All.Where(f => f.wing == Museum.SHOWCASE && Museum.HallOf(f) == hall).OrderBy(f => f.id).ToList();
                TownWindows.Heading(column, Texts.Get("museum.tab." + hall));
                RectTransform row = Kit.Size(Kit.Row(column, Gap), -1, Tall);
                for (int i = 0; i < Def.showcaseAt.Count; i++)
                {
                    Village.Find f = i < here.Count ? here[i] : null;
                    int at = Def.showcaseAt[i], id = f?.id ?? 0;
                    bool shut = i >= places;
                    Image plate = Kit.Size(Kit.Panel(row, Kit.Shelf, false), 265, Tall);
                    string type = f == null ? "" : Museum.TypeOf(f);
                    Button stand = Case(plate.transform, hall, type, f, at > Museum.Level(Village) ? Texts.Get("level", at) : "", shut, shut ? null : f == null ? () => Choose(hall, "", true) : () => Details(id));
                    if (f == null) stand.name = "Button showcase " + hall + " " + i;
                    Kit.Pin(stand, 0, 0.5f, 0, 0, Wide, Tall);
                    RectTransform words = Kit.Fill(Kit.Column(plate.transform, 8, TextAnchor.MiddleLeft), Wide + 10, 8, 10, 8);
                    words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
                    if (f == null)
                    {
                        Kit.Label(words, Texts.Get(!shut ? "museum.showcase.free" : hall == Growth.WAR && places == 0 && at <= Museum.Level(Village) ? "museum.war.gate" : "museum.showcase.later"), 16, TextAnchor.MiddleLeft, Kit.Dim);
                        continue;
                    }
                    bool idle = Museum.Exhibited(Village, f);
                    Kit.Label(words, Gives(f, f.pick), 17, TextAnchor.MiddleLeft, idle ? Kit.Dim : Kit.Gold);
                    if (idle) Kit.Label(words, Texts.Get("museum.inactive"), 15, TextAnchor.MiddleLeft, Kit.Bad);
                    Button pick = Kit.Size(Kit.Button(words, Texts.Get("museum.pick"), () => Pick(id), Kit.Plain, null, 16), 150, 50);
                    pick.name = "Button pick " + f.kind;
                    pick.interactable = !Museum.Locked(Village, f, Client.Now);
                }
            }
        }

        /// <summary>Which of its benefits an artifact shall give in the Showcase.</summary>
        private void Pick(int id) => app.Windows.Over(Texts.Get("museum.pick"), column =>
        {
            Village.Find f = Village.Treasure(id);
            if (f == null) return;
            for (int i = 0; i < f.rank; i++)
            {
                int at = i;
                RectTransform row = TownWindows.Shelf(column, app.Growth.Of(Museum.Benefit(f, i)), 68);
                TownWindows.Words(row, Gives(f, i), Texts.Get("level.of", f.levels[i], Museum.LevelMost()));
                Button take = Kit.Size(Kit.Button(row, Texts.Get(f.pick == i ? "museum.picked" : "choose"), () => app.Try(new PlayerAction { type = "pick", building = id, x = at }, () =>
                {
                    App.Sound.Play("place");
                    app.Windows.Close();
                }), Kit.Go, null, 17), 130, 54);
                take.name = "Button benefit " + i;
                take.interactable = f.pick != i;
            }
        });

        // ---------------------------------------------------------------- the storage

        private void Stored(RectTransform column)
        {
            if (Village.lessons.TryGetValue(Museum.HOUSE, out Village.Lesson l))
            {
                (Pic look, string name) = Unlocked(int.Parse(l.subject));
                RectTransform work = TownWindows.Shelf(column, look, 74);
                app.TownWindows.Countdown(TownWindows.Words(work, name, ""), l.startedAt, l.endsAt);
                app.Haste.Button(work, Museum.HOUSE);
            }
            int have = Museum.Waiting(Village), holds = Museum.Storage(Village);
            RectTransform top = TownWindows.Shelf(column, Icons.Of("sign/artifact"), 72);
            TownWindows.Words(top, Texts.Get("museum.stored", have, holds), Texts.Get("museum.stored.how"), have >= holds ? Kit.Bad : Kit.Dim);
            if (Village.racks < Def.roomMost)
                HasteWindows.ForCrowns(top, Texts.Get("museum.room", Def.roomEach), Def.roomCrowns, () => app.Try(new PlayerAction { type = "extend" }, () => App.Sound.Play("done")), 170, 56).button.name = "Button room";

            RectTransform tabs = Kit.Size(Kit.Row(column, Gap), -1, 50);
            foreach (string t in Def.types.Select(t => t.id).Prepend(""))
            {
                string type = t;
                Key b = Kit.Size(Kit.Button(tabs, type == "" ? Texts.Get("museum.all") : "", () =>
                {
                    only = type;
                    app.Windows.Rebuild(false);
                }, only == type ? Kit.Go : Kit.Plain, null, 16), Wide, 48);
                if (type == "") continue;
                b.name = "Button type " + type;
                Kit.Pin(Kit.Picture(b.Face, Icons.Of("sign/type-" + type)), 0, 0.5f, 12, 0, 32, 32);
                Kit.Pin(Kit.Label(b.Face, All.Count(f => f.wing == "" && Museum.TypeOf(f) == type).ToString(), 18, TextAnchor.MiddleCenter), 1, 0.5f, -8, 0, 36, 32);
            }
            bool any = false;
            foreach (string hall in Halls)
            {
                List<Village.Find> here = Best(All.Where(f => f.wing == "" && Museum.HallOf(f) == hall && (only == "" || Museum.TypeOf(f) == only))).ToList();
                if (here.Count == 0) continue;
                any = true;
                TownWindows.Heading(column, Texts.Get("museum.tab." + hall));
                Lay(column, here, Broad, Broad + Star + Name + 8, (row, f) => Piece(row, f, () => Details(f.id)));
            }
            if (!any) TownWindows.Note(column, Texts.Get("museum.empty"), null, 60);
        }

        // ---------------------------------------------------------------- new artifacts, and what they need

        private void Craft(RectTransform column)
        {
            long have = Village.Amount(Museum.FRAGMENTS);
            RectTransform top = TownWindows.Shelf(column, Icons.Of("sign/fragments"), 68);
            TownWindows.Words(top, Texts.Number(have) + "  " + Loot.Name(Content, Museum.FRAGMENTS), Texts.Get("museum.fragments.how"));
            HasteWindows.ForCrowns(top, "+" + Texts.Number(Def.fragments), Def.fragmentsCrowns, () => app.Try(new PlayerAction { type = "museumChest", target = Museum.FRAGMENTS }, () => App.Sound.Play("claim")), 130, 54).button.name = "Button fragments";
            bool war = Museum.Opens(Village, Growth.WAR);
            foreach (string w in new[] { Museum.FRAGMENTS, Goods.CROWNS })
            {
                string with = w;
                bool crowns = with == Goods.CROWNS;
                RectTransform row = TownWindows.Shelf(column, Icons.Of(crowns ? "sign/case-war" : "sign/case-home"), 84);
                TownWindows.Words(row, Texts.Get("museum.craft.with", Loot.Name(Content, with)), Texts.Get(war ? "museum.craft.how" : "museum.craft.home"));
                foreach (int n in new[] { 1, Def.many })
                {
                    int count = n;
                    long takes = crowns ? Museum.CraftCrowns(n) : Museum.CraftPrice(Village, n, Client.Now), there = Village.Amount(with);
                    Key go = Kit.Size(Kit.Button(row, Texts.Get(n == 1 ? "museum.craft" : "museum.craft.many", n), () => Bring(new PlayerAction { type = "craft", target = with, count = count }), crowns ? Kit.Crowns : Kit.Go, null, 16), 150, 66);
                    go.name = "Button craft " + with + " " + n;
                    go.interactable = there >= takes;
                    Text words = go.GetComponentInChildren<Text>();
                    Kit.Fill(words.rectTransform, 4, 22, 4, 0);
                    RectTransform price = Kit.Pin(Kit.Row(go.Face, 4, TextAnchor.MiddleCenter), 0.5f, 0, 0, 2, 140, 22);
                    Kit.Size(Kit.Picture(price, Icons.Of("sign/" + with)), 20, 20);
                    Kit.Size(Kit.Label(price, Texts.Number(takes), 16, TextAnchor.MiddleLeft, there >= takes ? Kit.Ink : Kit.Bad), 46, 22);
                }
            }

            TownWindows.Note(column, Texts.Get("museum.odds", string.Join("   ", Museum.StarOdds(Village).Select((n, i) => (n, i)).Where(x => x.n > 0).Select(x => Quality(x.i + 1) + " " + Texts.Percent(x.n)))), null, 30);

            TownWindows.Heading(column, Texts.Get("museum.resources"));
            RectTransform all = Kit.Size(Kit.Row(column, Gap), -1, 56);
            foreach (string id in Content.currencies.Select(c => c.id).Where(c => c == Museum.BLUEPRINTS || Def.sellsRare.Any(s => s.id == c)))
            {
                RectTransform one = Kit.Size(Kit.Plate(all, 54, 8), 197, 54);
                Kit.Size(Kit.Picture(one, Loot.Picture(Content, id)), 40, 40);
                RectTransform words = Kit.Size(Kit.Column(one, 0, TextAnchor.MiddleLeft), 125);
                Kit.Label(words, Texts.Number(Village.Amount(id)), 19);
                Kit.Size(Kit.OneLine(Kit.Label(words, Loot.Name(Content, id), 14, TextAnchor.MiddleLeft, Kit.Dim)), 125, 18);
            }
            RectTransform chest = TownWindows.Shelf(column, Icons.Of("sign/museum-chest"), 80);
            string wonder = Content.Building(Museum.HERMITAGE).name;
            bool sends = Museum.Extra(Village) > 0;
            Text when = TownWindows.Words(chest, Texts.Get("museum.chest"), " ").GetComponentsInChildren<Text>()[1];
            if (sends)
            {
                Button free = Kit.Size(Kit.Button(chest, Texts.Get("claim"), () => Chest(Museum.HERMITAGE), Kit.Go), 130, 56);
                free.name = "Button chest";
                app.Windows.Live(() =>
                {
                    long left = Village.chestAt - Client.Now;
                    free.interactable = left <= 0;
                    when.text = left <= 0 ? Texts.Get("museum.chest.ready", wonder) : Texts.Get("museum.chest.next", wonder, Texts.Time(left));
                });
            }
            else when.text = Texts.Get("museum.chest.how", wonder, Texts.Time(Museum.ChestMs(Village)));
            HasteWindows.ForCrowns(chest, Texts.Get("museum.chest.buy"), Def.chestCrowns, () => Chest(Goods.CROWNS), 130, 56).button.name = "Button buy chest";
            TownWindows.Heading(column, Texts.Get("museum.chest.one"));
            Loot.Cards(column, Content, Rules, Def.chest, Rules.Era(Village), 3, 48);
        }

        private void Chest(string from) => app.Mind(Def.chest, () => app.Bring(new PlayerAction { type = "museumChest", target = from }));

        /// <summary>An artifact from the inventory.</summary>
        internal void Unpack(Content.ItemDef i) => Bring(new PlayerAction { type = "use", target = i.id });

        /// <summary>Something comes, and only the server knows what: as soon as it has said so, it is shown.</summary>
        private void Bring(PlayerAction a)
        {
            HashSet<int> before = Village.finds.Select(f => f.id).ToHashSet();
            app.Bring(a, null, () =>
            {
                List<int> come = All.Select(f => f.id).Where(id => !before.Contains(id)).ToList();
                App.Sound.Play("claim");
                app.Windows.Tell(Texts.Get("museum.new"), column =>
                {
                    List<Village.Find> all = come.Select(id => Village.Treasure(id)).Where(f => f != null).ToList();
                    float tall = 246 + 57 * all.Select(f => f.rank).DefaultIfEmpty(1).Max(); // up to three lines for each benefit
                    RectTransform row = Kit.Size(Kit.Row(column, 10, TextAnchor.UpperCenter), -1, tall);
                    foreach (Village.Find f in all)
                    {
                        RectTransform one = Kit.Size(Kit.Column(row, 6, TextAnchor.UpperCenter), 154, tall);
                        int id = f.id;
                        Piece(one, f, () => Details(id), 150);
                        Kit.Size(Kit.Label(one, Quality(f.rank), 17, TextAnchor.MiddleCenter, Qualities[f.rank - 1]), 154, 24);
                        for (int i = 0; i < f.rank; i++) Kit.Size(Kit.Label(one, Gives(f, i), 15, TextAnchor.MiddleCenter), 154);
                    }
                });
            });
        }

        // ---------------------------------------------------------------- what all of them give

        private void Sums(RectTransform column, string hall)
        {
            TownWindows.Heading(column, Texts.Get("museum.tab." + hall));
            TownWindows.Note(column, Texts.Get("museum.how." + hall), null, 30);
            List<(string id, int n)> gains = Content.growth.kinds.Select(k => (k.id, n: Museum.Sum(Village, k.id, hall))).Where(k => k.n > 0).ToList();
            for (int i = 0; i < gains.Count; i += 2)
            {
                RectTransform line = Kit.Size(Kit.Row(column, Gap), -1, 40);
                foreach ((string id, int n) in gains.Skip(i).Take(2))
                {
                    RectTransform one = Kit.Size(Kit.Plate(line, 40, 8), 402, 40);
                    Kit.Size(Kit.Picture(one, app.Growth.Of(id)), 32, 32);
                    Kit.Size(Kit.OneLine(Kit.Label(one, Texts.Gives(Content, id, n), 17)), 330, 32);
                }
            }
            if (gains.Count == 0) TownWindows.Note(column, Texts.Get("museum.nothing"), null, 40);
        }
    }
}
