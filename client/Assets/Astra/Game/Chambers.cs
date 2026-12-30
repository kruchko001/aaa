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
    /// The inside of the Council Chambers: the two chambers with their seats, everybody who waits for one, fusion, the Committees,
    /// and the collection of all who ever came.
    /// </summary>
    internal sealed class Chambers
    {
        private const string Storage = "storage", Fusion = "fusion", Committees = "committees", Collection = "collection";
        private static readonly string[] Rooms = { Growth.HOME, Growth.WAR, Storage, Fusion, Committees, Collection };
        /// <summary>Common, Uncommon, Rare, Epic, Legendary.</summary>
        private static readonly Color[] Qualities = { new(0.75f, 0.77f, 0.82f), new(0.5f, 0.84f, 0.5f), new(0.52f, 0.7f, 1f), new(0.82f, 0.6f, 1f), new(1f, 0.8f, 0.35f) };
        /// <summary>The plate of a committee in which somebody sits.</summary>
        private static readonly Skin Whole = new(new Color(0.36f, 0.27f, 0.12f, 0.75f));
        /// <summary>The width of a card with a councilor. Seven stand side by side.</summary>
        private const float Wide = 101, Gap = 8, Name = 34;

        private readonly App app;
        private readonly List<int> chosen = new();
        private string room = Growth.HOME;
        /// <summary>The quality that is fused.</summary>
        private int quality = 1;

        public Chambers(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private Council Council => app.Client.Rules.council;
        private Growth Growth => app.Client.Rules.growth;
        private Content.CouncilDef Def => app.Client.Content.council;

        private static string Quality(int rank) => Texts.Get("quality." + rank);

        private Content.FindDef Of(Village.Find f) => Content.Find(f.kind);

        private IEnumerable<Village.Find> Everybody => Village.finds.Where(f => f.house == Council.HOUSE);

        /// <summary>Whoever waits for a seat, the best ones first.</summary>
        private IEnumerable<Village.Find> Waiting => Everybody.Where(f => f.wing == "").OrderByDescending(f => f.rank).ThenByDescending(f => f.id);

        public void Open(string show = null)
        {
            if (show != null) room = show;
            chosen.Clear();
            app.Windows.Open(Content.Building(Council.HOUSE).name, column =>
            {
                app.Encyclopedia.Explains("council", room switch
                {
                    Growth.WAR => "chambers",
                    Storage => "recruitment",
                    Fusion => "fusion",
                    Committees => "committees",
                    Collection => "councilor-collection",
                    _ => "council-chambers",
                });
                app.Windows.Hall("hall", "wood");
                app.Windows.Tabs(Rooms, room, r => Texts.Get("council.tab." + r), r =>
                {
                    room = r;
                    chosen.Clear();
                    app.Windows.Rebuild(false);
                });
                switch (room)
                {
                    case Storage:
                        Stored(column);
                        break;
                    case Fusion:
                        Fuse(column);
                        break;
                    case Committees:
                        Teams(column);
                        break;
                    case Collection:
                        Met(column);
                        break;
                    default:
                        Chamber(column, room);
                        break;
                }
            });
        }

        // ---------------------------------------------------------------- cards

        /// <summary>A councilor framed in the colour of the quality, with the sign of the duty and something written below. Nobody is known about whom the server has not told yet.</summary>
        private Button Card(Transform parent, Content.FindDef d, int rank, string under, Action click, float width = Wide, bool dark = false)
        {
            float tall = width * 1.5f;
            Key card = Kit.Size(Kit.Button(parent, "", click, rank > 0 && !dark ? new Skin(Qualities[rank - 1]) : Kit.Shelf), width + 8, tall + 8 + Name);
            card.name = "Button councilor " + (d?.id ?? "");
            Kit.Pin(Kit.Panel(card.transform, Kit.Night, false), 0.5f, 1, 0, -4, width, tall + Name);
            if (d == null) Kit.Pin(Kit.Picture(card.transform, Icons.Of("sign/councilor")), 0.5f, 1, 0, -4 - tall / 4, width * 0.7f, width * 0.7f);
            else
            {
                Kit.Pin(Kit.Picture(card.transform, Icons.Of("sign/" + d.id)), 0.5f, 1, 0, -4, width, tall).color = dark ? new Color(0.02f, 0.03f, 0.08f) : Color.white;
                if (!dark) Duty(card.transform, d.duty, width * 0.27f);
            }
            Kit.Pin(Kit.OneLine(Kit.Label(card.transform, under, 14, TextAnchor.MiddleCenter, rank > 0 && !dark ? Kit.Ink : Kit.Dim)), 0.5f, 0, 0, 4, width - 4, Name);
            return card;
        }

        private static void Duty(Transform card, string duty, float size)
        {
            Image back = Kit.Pin(Kit.Panel(card, new Color(0.1f, 0.12f, 0.22f, 0.85f), false), 0, 1, 7, -7, size, size);
            Kit.Pin(Kit.Picture(back.transform, Icons.Of("sign/duty-" + duty)), 0.5f, 0.5f, 0, 0, size - 5, size - 5);
        }

        /// <summary>Lays cards side by side, so many in a row.</summary>
        private static void Lay<T>(RectTransform column, IEnumerable<T> all, Action<RectTransform, T> card, float width = Wide)
        {
            int beside = Mathf.FloorToInt((812 + Gap) / (width + 8 + Gap)), n = 0;
            RectTransform row = null;
            foreach (T one in all)
            {
                if (n++ % beside == 0) row = Kit.Size(Kit.Row(column, Gap), -1, width * 1.5f + 8 + Name);
                card(row, one);
            }
        }

        // ---------------------------------------------------------------- the chambers

        /// <summary>The councilors who come for nothing, so many in a day.</summary>
        private void Recruit(RectTransform column)
        {
            Content.InviteDef r = Council.Way(Council.FREE);
            RectTransform row = Way(column, r, Texts.Get("table.how", r.perDay));
            Button ask = Kit.Size(Kit.Button(row, Texts.Get("table.invite"), () => Bring(Invite(r, 1)), Kit.Go, null, 18), 190, 58);
            ask.name = "Button recruit";
            Text word = ask.GetComponentInChildren<Text>();
            app.Windows.Live(() =>
            {
                int left = Council.Visits(Village, Client.Now);
                ask.interactable = left > 0;
                word.text = left > 0 ? Texts.Get("table.invite") + "  " + left + "/" + r.perDay : Texts.Get("table.later", Texts.Time(Village.nextVisit - Client.Now));
            });
        }

        /// <summary>And those who come for Crowns: one, or several at once for less.</summary>
        private void RecruitForCrowns(RectTransform column)
        {
            foreach (Content.InviteDef r in Def.recruits.Where(r => r.perDay == 0))
            {
                RectTransform row = Way(column, r, app.Haste.Purse());
                foreach (int n in new[] { 1, r.many })
                {
                    int count = n;
                    long price = Council.RecruitPrice(r, n);
                    Button ask = HasteWindows.ForCrowns(row, n == 1 ? Texts.Get("table.invite") : Texts.Get("council.recruit.many", n), price, () => Bring(Invite(r, count)), 140).button;
                    ask.name = "Button recruit " + r.id + " " + n;
                    ask.interactable = Village.Amount(Goods.CROWNS) >= price;
                }
            }
        }

        private static PlayerAction Invite(Content.InviteDef r, int count) => new() { type = "invite", target = r.id, count = count };

        /// <summary>One way to recruit councilors, and how often each quality comes that way.</summary>
        private static RectTransform Way(RectTransform column, Content.InviteDef r, string more)
        {
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/councilor"), 84);
            RectTransform words = TownWindows.Words(row, Texts.Get("council.recruit." + r.id), more);
            string odds = string.Join("   ", r.odds.Select((n, i) => (n, i)).Where(x => x.n > 0).Select(x => Quality(x.i + 1) + " " + Texts.Percent(x.n)));
            Kit.Label(words, odds, 15, TextAnchor.MiddleLeft, Kit.Gold);
            return row;
        }

        /// <summary>An invitation from the inventory.</summary>
        internal void Unpack(Content.ItemDef i) => Bring(new PlayerAction { type = "use", target = i.id });

        /// <summary>Somebody comes, and only the server knows who: as soon as it has said so, they are shown. After the last exchange there are several to choose from.</summary>
        private void Bring(PlayerAction a)
        {
            HashSet<int> before = Village.finds.Select(f => f.id).ToHashSet();
            app.Bring(a, null, () =>
            {
                App.Sound.Play("claim");
                if (a.type == "exchange" && Village.offerFor == a.building && Village.offers.Count > 0)
                {
                    Offers(a.building);
                    return;
                }
                List<Village.Find> come = Everybody.Where(f => !before.Contains(f.id) || f.id == a.building && a.type == "exchange").ToList();
                app.Windows.Tell(Texts.Get("council.new"), column =>
                {
                    if (come.Count > 3)
                    {
                        Lay(column, come.OrderByDescending(f => f.rank), (row, f) => Card(row, Of(f), f.rank, Of(f)?.name ?? "", null));
                        return;
                    }
                    RectTransform line = Kit.Size(Kit.Row(column, 14, TextAnchor.MiddleCenter), -1, 340);
                    foreach (Village.Find f in come)
                    {
                        RectTransform one = Kit.Size(Kit.Column(line, 4, TextAnchor.UpperCenter), 230, 336);
                        Card(one, Of(f), f.rank, Of(f)?.name ?? "", null, 170);
                        if (f.rank > 0) Kit.Size(Kit.Label(one, Quality(f.rank), 18, TextAnchor.MiddleCenter, Qualities[f.rank - 1]), 230, 26);
                    }
                });
            });
        }

        /// <summary>Those of whom one comes in place of this councilor.</summary>
        private void Offers(int id) => app.Windows.Over(Texts.Get("council.choice"), column =>
        {
            Village.Find f = Village.Treasure(id);
            if (f == null || Village.offerFor != id || Village.offers.Count == 0)
            {
                app.Windows.Close();
                return;
            }
            TownWindows.Note(column, Texts.Get("council.choice.how", Of(f)?.name ?? ""), null, 50);
            foreach (string one in Village.offers)
            {
                string who = one;
                Content.FindDef d = Content.Find(who);
                RectTransform row = Kit.Plate(column, 112, 14);
                Kit.Size(Kit.Picture(row, Icons.Of("sign/" + d.id)), 64, 96);
                RectTransform words = TownWindows.Words(row, d.name + "   " + Named(d.duty), Texts.Get("council.tab.home") + ": " + string.Join(", ", Gains(d, Growth.HOME, f.rank)));
                Kit.Label(words, Texts.Get("council.tab.war") + ": " + string.Join(", ", Gains(d, Growth.WAR, f.rank)), 16, TextAnchor.MiddleLeft, Kit.Dim);
                Kit.Size(Kit.Button(row, Texts.Get("choose"), () =>
                {
                    if (!app.Try(new PlayerAction { type = "exchange", building = id, target = who })) return;
                    App.Sound.Play("place");
                    app.Windows.Close();
                }, Kit.Go, null, 18), 130, 58).name = "Button choose " + who;
            }
        });

        private void Chamber(RectTransform column, string wing)
        {
            Recruit(column);
            int seats = Growth.Seats(Village, Council.HOUSE);
            Content.BuildingDef house = Content.Building(Council.HOUSE);
            List<Village.Find> here = Everybody.Where(f => f.wing == wing).OrderByDescending(f => f.rank).ThenBy(f => f.id).ToList();
            TownWindows.Heading(column, Texts.Get("council.seats", here.Count, seats));
            RectTransform row = Kit.Size(Kit.Row(column, Gap), -1, Wide * 1.5f + 8 + Name);
            foreach (Village.Find f in here)
            {
                int id = f.id;
                Card(row, Of(f), f.rank, Of(f)?.name ?? "", () => Details(id));
            }
            for (int seat = here.Count; seat < house.levels.Max(l => l.seats); seat++)
            {
                int level = 1 + house.levels.FindIndex(l => l.seats > seat); // so many seats come with it
                Button free = Card(row, null, 0, seat < seats ? Texts.Get("council.seat") : Texts.Get("council.seat.at", level), seat < seats ? () => Choose(wing) : null);
                free.name = "Button seat " + seat;
                free.interactable = seat < seats;
                if (seat < seats) Kit.Pin(Kit.Label(free.transform, "+", 40, TextAnchor.MiddleCenter, Kit.Gold), 0.5f, 0.5f, 0, 16, 60, 60);
            }
            TownWindows.Heading(column, Texts.Get("council.benefits"));
            List<string> gains = Content.growth.kinds.Select(k => (k.id, n: Council.Sum(Village, k.id, wing))).Where(k => k.n > 0).Select(k => Texts.Gives(Content, k.id, k.n)).ToList();
            for (int i = 0; i < gains.Count; i += 2)
            {
                RectTransform line = Kit.Size(Kit.Row(column, Gap), -1, 28);
                foreach (string gain in gains.Skip(i).Take(2)) Kit.Size(Kit.OneLine(Kit.Label(line, gain, 17)), 400, 28);
            }
            if (gains.Count == 0) TownWindows.Note(column, Texts.Get("council." + wing + ".how"), null, 50);
            List<string> work = Def.committees.Where(c => c.wing == wing && Council.Filled(Village, c) > 0).Select(c => c.name).ToList();
            if (work.Count > 0) TownWindows.Note(column, Texts.Get("council.working", string.Join(", ", work)), Kit.Gold, 50);
        }

        /// <summary>Everybody who could take a free seat in this chamber.</summary>
        private void Choose(string wing) => app.Windows.Over(Texts.Get("council.choose"), column =>
        {
            List<Village.Find> all = Waiting.Where(f => Of(f) != null && Council.Seated(Village, wing, f.kind) == null).ToList();
            if (all.Count == 0) TownWindows.Note(column, Texts.Get("council.choose.none"), null, 80);
            foreach (Village.Find f in all.Take(40))
            {
                int id = f.id;
                Content.FindDef d = Of(f);
                RectTransform row = Kit.Plate(column, 96, 14);
                Kit.Size(Kit.Picture(row, Icons.Of("sign/" + d.id)), 56, 84);
                string teams = string.Join(", ", Def.committees.Where(c => c.wing == wing && Helps(c, d)).Select(c => c.name));
                RectTransform words = TownWindows.Words(row, d.name, string.Join(", ", Gains(d, wing, f.rank)));
                Kit.Label(words, Quality(f.rank) + "   " + Named(d.duty), 16, TextAnchor.MiddleLeft, Qualities[f.rank - 1]).transform.SetSiblingIndex(1);
                if (teams.Length > 0) Kit.Label(words, teams, 16, TextAnchor.MiddleLeft, Kit.Gold);
                Kit.Size(Kit.Button(row, Texts.Get("council.appoint"), () => Seat(id, wing, true), Kit.Go, null, 18), 130, 58).name = "Button appoint " + d.id;
            }
        });

        private void Seat(int id, string wing, bool back)
        {
            if (!app.Try(new PlayerAction { type = "seat", building = id, target = wing })) return;
            App.Sound.Play("place");
            if (back) app.Windows.Close();
        }

        private string Named(string duty) => Def.duties.Find(x => x.id == duty)?.name ?? duty;

        /// <summary>Whether this Committee would be further with this councilor than without: as its head, or with a duty that is still open.</summary>
        private bool Helps(Content.CommitteeDef c, Content.FindDef d)
        {
            if (c.head == d.id) return true;
            if (Council.Seated(Village, c.wing, c.head) == null) return false;
            return Enumerable.Range(0, c.duties.Count).Any(i => c.duties[i] == d.duty && Council.Member(Village, c, i) == null);
        }

        private IEnumerable<string> Gains(Content.FindDef d, string wing, int rank) =>
            Council.Benefits(d, wing).Take(rank).Select(b => Gives(b, Council.WorthIn(Village, b, rank)));

        /// <summary>What a benefit does, in words. Some of them speak of several things at once.</summary>
        private string Gives(Content.BoonDef b, int amount, int most = 0) => string.Join(", ", Content.Aid(b.benefit).kinds.Select(k => Texts.Gives(Content, k, amount, most)));

        // ---------------------------------------------------------------- everybody who waits

        private void Stored(RectTransform column)
        {
            Recruit(column);
            RecruitForCrowns(column);
            TownWindows.Heading(column, Texts.Get("council.stored", Growth.InChest(Village, Council.HOUSE), Growth.Spare(Village, Council.HOUSE)));
            Lay(column, Waiting, (row, f) =>
            {
                int id = f.id;
                Card(row, Of(f), f.rank, Of(f)?.name ?? "", () => Details(id));
            });
        }

        /// <summary>One councilor: what they give in both chambers, what for they can be used, and what can be done with them.</summary>
        private void Details(int id) => app.Windows.Over(Content.Building(Council.HOUSE).name, column =>
        {
            app.Encyclopedia.Explains("council", "councilor-quality");
            Village.Find f = Village.Treasure(id);
            if (f == null || Of(f) == null)
            {
                app.Windows.Close();
                return;
            }
            RectTransform words = About(column, Of(f), f.rank, f.wing == "" ? Texts.Get("wing.chest") : Texts.Get("council.tab." + f.wing));
            RectTransform foot = app.Windows.Foot();
            void Do(string text, Action act, Skin skin, string name) => Kit.Size(Kit.Button(foot, text, act, skin, null, 17), 180, 58).name = "Button " + name;
            if (f.wing != "") Do(Texts.Get("wing.out"), () => Seat(id, "", false), Kit.Plain, "out");
            else
            {
                Do(Texts.Get("council.tab.home"), () => Seat(id, Growth.HOME, false), Kit.Go, "appoint home");
                Do(Texts.Get("council.tab.war"), () => Seat(id, Growth.WAR, false), Kit.Go, "appoint war");
                Do(Texts.Get("table.part"), () => app.Windows.Ask(Of(f).name, Texts.Get("table.part.sure"), Texts.Get("table.part"), () =>
                {
                    app.Try(new PlayerAction { type = "dismiss", building = id });
                    Open();
                }, () => Open()), Kit.Warn, "dismiss");
            }
            if (f.wing != "") return;
            if (Village.offerFor == id && Village.offers.Count > 0)
            {
                Kit.Size(Kit.Button(words, Texts.Get("council.choice"), () => Offers(id), Kit.Go, null, 18), 300, 58).name = "Button offers";
                return;
            }
            if (!Council.Exchangeable(f, Client.Now)) return;
            RectTransform row = Kit.Plate(words, 66, 12);
            Text left = Kit.Size(Kit.Label(row, "", 16, TextAnchor.MiddleLeft, Kit.Gold), -1, 50, 1);
            app.Windows.Live(() => left.text = Texts.Get("council.exchange.how", Texts.Time(Math.Max(0, f.until - Client.Now))));
            HasteWindows.ForCrowns(row, Texts.Get("council.exchange"), Def.exchangeCrowns[f.turns], () => Bring(new PlayerAction { type = "exchange", building = id })).button.name = "Button exchange";
        });

        /// <summary>What there is to know about somebody of this quality; rank 0 shows what a Common one gives. More can be written beside the picture.</summary>
        private RectTransform About(RectTransform column, Content.FindDef d, int rank, string place)
        {
            RectTransform top = Kit.Row(column, 14, TextAnchor.UpperLeft);
            Card(top, d, Math.Max(1, rank), Quality(Math.Max(1, rank)), null, 124);
            RectTransform words = Kit.Size(Kit.Column(top, 5), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, d.name, 24);
            Kit.Label(words, place, 17, TextAnchor.MiddleLeft, Kit.Dim);
            Kit.Label(words, Texts.Get("council.duty", Named(d.duty)), 19);
            foreach (Content.CommitteeDef c in Def.committees.Where(c => c.head == d.id)) Kit.Label(words, Texts.Get("council.head", c.name), 17, TextAnchor.MiddleLeft, Kit.Gold);
            string teams = string.Join(", ", Def.committees.Where(c => c.head != d.id && c.duties.Contains(d.duty)).Select(c => c.name));
            if (teams.Length > 0) Kit.Label(words, Texts.Get("council.fits", teams), 17);
            RectTransform both = Kit.Row(column, Gap, TextAnchor.UpperLeft);
            foreach (string wing in new[] { Growth.HOME, Growth.WAR })
            {
                Image plate = Kit.Size(Kit.Panel(both, Kit.Shelf, false), 402, 198);
                RectTransform lines = Kit.Fill(Kit.Column(plate.transform, 2), 12, 6, 8, 6);
                Kit.Size(Kit.Label(lines, Texts.Get("council.tab." + wing), 18, TextAnchor.MiddleLeft, Kit.Gold), 380, 26);
                int i = 0;
                foreach (Content.BoonDef b in Council.Benefits(d, wing))
                {
                    bool has = i++ < rank;
                    string gives = Gives(b, Council.WorthIn(Village, b, Math.Max(i, rank)));
                    Kit.Size(Kit.OneLine(Kit.Label(lines, has ? gives : Texts.Get("council.later", gives, Quality(i)), 16, TextAnchor.MiddleLeft, has ? Kit.Ink : Kit.Dim)), 380, 30);
                }
            }
            return words;
        }

        // ---------------------------------------------------------------- fusion

        private void Fuse(RectTransform column)
        {
            int most = Content.growth.rankMost;
            RectTransform tabs = Kit.Size(Kit.Row(column, Gap), -1, 48);
            for (int q = 1; q <= most; q++)
            {
                int mine = q;
                Key b = Kit.Size(Kit.Button(tabs, Quality(q) + "  " + Waiting.Count(f => f.rank == q), () =>
                {
                    quality = mine;
                    chosen.Clear();
                    app.Windows.Rebuild(false);
                }, Kit.Night, null, 16), 156, 46);
                if (q == quality) Kit.Chosen(b);
                b.name = "Button quality " + q;
                b.GetComponentInChildren<Text>().color = Qualities[q - 1];
            }
            List<Village.Find> all = Waiting.Where(f => f.rank == quality && Of(f) != null).ToList();
            chosen.RemoveAll(id => all.All(f => f.id != id));

            RectTransform bench = Kit.Plate(column, Wide * 1.5f + 8 + Name + 12, 10);
            for (int i = 0; i < Council.FUSE; i++)
            {
                Village.Find f = i < chosen.Count ? Village.Treasure(chosen[i]) : null;
                int id = f?.id ?? 0;
                Card(bench, f == null ? null : Of(f), f?.rank ?? 0, f == null ? "" : Of(f).name, f == null ? null : () => Take(id));
            }
            RectTransform side = Kit.Size(Kit.Column(bench, 8, TextAnchor.MiddleLeft), -1, -1, 1);
            side.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(side, quality == most ? Texts.Get("council.fuse.best") : Texts.Get("council.fuse.how", Def.better[quality - 1], Quality(quality + 1)), 17);
            RectTransform keys = Kit.Size(Kit.Row(side, Gap), -1, 56);
            Button auto = Kit.Size(Kit.Button(keys, Texts.Get("council.fuse.auto"), () =>
            {
                chosen.Clear();
                chosen.AddRange(all.OrderByDescending(f => Everybody.Count(o => o.kind == f.kind)).ThenBy(f => Def.committees.Count(c => c.head == f.kind)).ThenBy(f => f.id).Take(Council.FUSE).Select(f => f.id));
                app.Windows.Rebuild();
            }, Kit.Plain, null, 17), 190, 54);
            auto.interactable = all.Count >= Council.FUSE;
            Button go = Kit.Size(Kit.Button(keys, Texts.Get("table.raise"), () => Bring(new PlayerAction { type = "fuse", building = chosen[0], x = chosen[1], y = chosen[2] }), Kit.Go, null, 20), 190, 54);
            go.name = "Button fuse";
            go.interactable = chosen.Count == Council.FUSE;

            int done = Council.Fusions(Village, quality);
            RectTransform gift = Kit.Plate(column, 62, 14);
            Kit.Size(Kit.Label(gift, Texts.Get("council.fuse.gift", Math.Min(done, Def.giftAfter), Def.giftAfter, Quality(Council.GiftOf(quality))), 17), -1, 48, 1);
            Button claim = Kit.Size(Kit.Button(gift, Texts.Get("claim"), () => Bring(new PlayerAction { type = "fuseGift", x = quality }), Kit.Go), 150, 48);
            claim.interactable = done >= Def.giftAfter;

            if (all.Count < Council.FUSE) TownWindows.Note(column, Texts.Get("council.fuse.few"), null, 50);
            Lay(column, all, (row, f) =>
            {
                int id = f.id;
                Button card = Card(row, Of(f), f.rank, Of(f).name, () => Take(id));
                if (chosen.Contains(id)) Kit.Pin(Kit.Picture(card.transform, Icons.Of("sign/check")), 1, 1, -4, -4, 40, 40);
            });
        }

        /// <summary>Puts somebody on the bench, or takes them away again.</summary>
        private void Take(int id)
        {
            if (!chosen.Remove(id) && chosen.Count < Council.FUSE) chosen.Add(id);
            app.Windows.Rebuild();
        }

        // ---------------------------------------------------------------- Committees

        private void Teams(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("council.committees.how"), null, 66);
            foreach (string wing in new[] { Growth.HOME, Growth.WAR })
            {
                TownWindows.Heading(column, Texts.Get("council.tab." + wing));
                foreach (Content.CommitteeDef c in Def.committees.Where(c => c.wing == wing)) Team(column, c);
            }
        }

        private void Team(RectTransform column, Content.CommitteeDef c)
        {
            Village.Find head = Council.Seated(Village, c.wing, c.head);
            Content.FindDef who = Content.Find(c.head);
            int filled = Council.Filled(Village, c);
            bool whole = filled == c.duties.Count;
            RectTransform row = Kit.Plate(column, 186, 14, filled > 0 ? Whole : null);
            Card(row, who, head?.rank ?? 0, who.name, () => Known(who), 88, !Village.met.ContainsKey(c.head)).name = "Button head " + c.id;
            RectTransform words = Kit.Size(Kit.Column(row, 4, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, c.name, 21, TextAnchor.MiddleLeft, filled > 0 ? Kit.Gold : Kit.Ink);
            RectTransform duties = Kit.Size(Kit.Row(words, 10), -1, 34);
            for (int i = 0; i < c.duties.Count; i++)
            {
                Village.Find member = Council.Member(Village, c, i);
                Image back = Kit.Size(Kit.Panel(duties, member == null ? Kit.Plain : Kit.Go, false), 32, 32);
                Kit.Pin(Kit.Picture(back.transform, Icons.Of("sign/duty-" + c.duties[i])), 0.5f, 0.5f, 0, 0, 27, 27);
                Kit.Size(Kit.OneLine(Kit.Label(duties, member == null ? Named(c.duties[i]) : Of(member).name, 16, TextAnchor.MiddleLeft, member == null ? Kit.Dim : Kit.Ink)), 162, 30);
            }
            for (int i = 0; i < c.gives.Count; i++)
                Line(words, i + 1 + ". " + Gives(c.gives[i], Council.Worth(c.gives[i], 1)), i < filled);
            string capstone = whole ? Gives(c.capstone, Council.Worth(c.capstone, Council.Lowest(Village, c))) : Gives(c.capstone, c.capstone.amounts[0], c.capstone.amounts[^1]);
            Line(words, Texts.Get("council.capstone", capstone), whole);
        }

        private static void Line(RectTransform words, string text, bool on) => Kit.Label(words, text, 16, TextAnchor.MiddleLeft, on ? Kit.Gold : Kit.Dim);

        // ---------------------------------------------------------------- the collection

        private void Met(RectTransform column)
        {
            long crowns = Council.Welcomes(Village);
            List<Content.FindDef> all = Content.growth.finds.Where(d => d.duty.Length > 0).ToList();
            RectTransform top = TownWindows.Shelf(column, Icons.Of("sign/crowns"), 76);
            TownWindows.Words(top, Texts.Get("council.met", Village.met.Count, all.Count), Texts.Get("council.met.how"));
            Button claim = Kit.Size(Kit.Button(top, crowns > 0 ? Texts.Get("council.welcome", crowns) : Texts.Get("claim"), () =>
            {
                if (app.Try(new PlayerAction { type = "welcome" })) App.Sound.Play("claim");
            }, Kit.Go, null, 18), 170, 58);
            claim.name = "Button welcome";
            claim.interactable = crowns > 0;

            Content.MilestoneDef next = Council.Next(Village);
            if (next != null)
            {
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/presents"), 76);
                RectTransform words = TownWindows.Words(row, Texts.Get("council.milestone", Math.Min(Village.received, next.count), next.count),
                    next.cards > 0 ? Texts.Get("council.milestone.somebody", next.cards, Texts.Get("council.recruit." + Council.PAID)) : "", Kit.Gold);
                Bag brings = Loot.Of(Client.Rules, next.brings, Client.Rules.Era(Village));
                if (brings.Count > 0) Loot.Row(words, Content, brings, 30);
                Button take = Kit.Size(Kit.Button(row, Texts.Get("claim"), () =>
                {
                    if (next.cards > 0) Bring(new PlayerAction { type = "milestone" });
                    else app.Mind(new[] { next.brings }, () => app.Bring(new PlayerAction { type = "milestone" }));
                }, Kit.Go), 170, 58);
                take.name = "Button milestone";
                take.interactable = Council.Reached(Village);
            }
            Lay(column, all, (row, d) =>
            {
                bool met = Village.met.TryGetValue(d.id, out int first);
                Button card = Card(row, d, 0, met ? d.name : "?", met ? () => Known(d) : null, Wide, !met);
                if (first > 0) Kit.Pin(Kit.Picture(card.transform, Icons.Of("sign/crowns")), 1, 1, -6, -6, 32, 32); // Crowns wait for the first time
            });
        }

        /// <summary>What somebody can do whom the town has met, even if they are gone.</summary>
        private void Known(Content.FindDef d) => app.Windows.Tell(Texts.Get("council.tab.collection"), column =>
            About(column, d, Everybody.Where(f => f.kind == d.id).Select(f => f.rank).DefaultIfEmpty(0).Max(), Texts.Get("council.mine", Everybody.Count(f => f.kind == d.id))));
    }
}
