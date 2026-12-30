using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>What comes from far away: expeditions from the Dock, War Coalitions, Marco Polo, and the inventory in which everything ends up.</summary>
    internal sealed class TradeWindows
    {
        private static readonly string[] Shelves = { "items", "goods", "merchant" };
        private readonly App app;
        /// <summary>The general who shall go along, for each slot of the Dock.</summary>
        private readonly Dictionary<int, string> crew = new();
        private string shelf = Shelves[0];

        public TradeWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private TownWindows Ui => app.TownWindows;

        // ---------------------------------------------------------------- expeditions

        public void Dock()
        {
            if (!Rules.Standing(Village, Voyages.DOCK))
            {
                Ui.Build(Voyages.DOCK);
                return;
            }
            app.Windows.Open(Ui.Called(Voyages.DOCK), column =>
            {
                app.Windows.Hall("map");
                Ui.Purse("gold", "food", "oil", Goods.CROWNS, Goods.RUBIES);
                Boat(column);
                TownWindows.Heading(column, Texts.Get("voyages"));
                TownWindows.Note(column, Texts.Get(Rules.voyages.Crew(Village) > 0 ? "voyages.how" : "voyages.how.alone"), null, 50);
                Ui.Raised(column, Voyages.DOCK);
                List<int> opened = Content.expeditions.slotAt;
                for (int i = 0; i < opened.Count; i++)
                    if (i < Village.voyages.Count) Slot(column, i, Village.voyages[i]);
                    else TownWindows.Words(TownWindows.Shelf(column, Icons.Of("sign/lock"), 72), Texts.Get("voyages.slot", i + 1), Texts.Get("voyages.locked", opened[i]), Kit.Bad);
            });
        }

        private bool BoatHere => Village.league > 0 && Village.boatAt <= Client.Now;

        /// <summary>What lies at the Dock and waits: the boat of the league, or an expedition that is back. Null for nothing.</summary>
        public string Landed() => !Rules.Standing(Village, Voyages.DOCK) ? null
            : BoatHere ? "sign/league-" + Village.league : Village.voyages.Any(s => s.back) ? "sign/voyage" : null;

        /// <summary>The boat comes about once a day, the better laden the higher the league. One thing can be taken. Whoever is in no league yet is told how to get into one.</summary>
        private void Boat(RectTransform column)
        {
            if (Village.league == 0)
            {
                TownWindows.Words(TownWindows.Shelf(column, Icons.Of("sign/ship"), 84), Texts.Get("boat"), Texts.Get("boat.none"), Kit.Gold);
                return;
            }
            bool here = BoatHere;
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/league-" + Village.league), 84);
            RectTransform words = TownWindows.Words(row, Texts.Get("boat"), Content.leagues[Village.league - 1].name, Kit.Gold);
            Text when = Kit.Label(words, Texts.Get("boat.here"), 16, TextAnchor.MiddleLeft, Kit.Dim);
            app.Windows.Live(() =>
            {
                if (BoatHere != here) app.Windows.MarkDirty();
                if (!here) when.text = Texts.Get("boat.away", Texts.Time(Village.boatAt - Client.Now));
            });
            if (here) Loot.Cards(column, Content, Rules, Rules.daily.Offers(Village), Rules.Era(Village), 4, 128, i => app.Mind(new[] { Rules.daily.Offers(Village)[i] }, () => app.Bring(new PlayerAction { type = "boat", x = i })));
        }

        private void Slot(RectTransform column, int slot, Village.Voyage s)
        {
            Content.PortDef port = Content.Port(s.to);
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/voyage"), 128);
            if (port == null)
            {
                TownWindows.Words(row, Texts.Get("voyages.slot", slot + 1), Texts.Get("voyages.looking"));
                return;
            }
            RectTransform words = TownWindows.Words(row, port.name + "   " + Texts.Time(Rules.voyages.Takes(Village, port)), "");
            Loot.Row(words, Content, Loot.Of(Rules, Rules.voyages.Brings(Village, port), Rules.Era(Village)));
            if (s.general.Length > 0) Kit.Size(Kit.Picture(row, Icons.Of("unit/" + s.general)), 84, 84);
            if (s.back)
            {
                Kit.Label(words, Texts.Get("voyages.back"), 17, TextAnchor.MiddleLeft, Kit.Gold);
                Kit.Size(Kit.Button(row, Texts.Get("claim"), () => app.Mind(new[] { Rules.voyages.Brings(Village, port) }, () => app.Bring(new PlayerAction { type = "unload", x = slot })), Kit.Go), 150, 64);
                return;
            }
            if (s.endsAt > 0)
            {
                Kit.Label(words, Texts.Get("voyages.away"), 17, TextAnchor.MiddleLeft, Kit.Dim);
                Ui.Countdown(words, s.startedAt, s.endsAt);
                app.Haste.Button(row, Haste.VOYAGE, slot, 150, 64);
                return;
            }
            Text next = Kit.Label(words, "", 15, TextAnchor.MiddleLeft, Kit.Dim);
            app.Windows.Live(() => next.text = Texts.Get("voyages.next", Texts.Time(s.renewAt - Client.Now)));
            string general = Companion(slot);
            if (Rules.Best(Village, Voyages.DOCK) >= Content.expeditions.generalAt && Village.generals.Count > 0)
                Kit.Size(Kit.Button(row, Texts.Get(general.Length > 0 ? "voyages.general" : "voyages.alone"), () => NextCompanion(slot), Kit.Plain,
                    Icons.Of(general.Length > 0 ? "unit/" + general : "sign/army"), 15), 116, 92); // its words fit on one line in every language
            RectTransform go = Kit.Size(Kit.Column(row, 6, TextAnchor.MiddleCenter), 150);
            bool open = !Rules.Shut(Village, Voyages.DOCK);
            Kit.Size(Kit.Button(go, Texts.Get("voyages.send"), () =>
            {
                if (!app.Try(new PlayerAction { type = "sail", x = slot, target = general })) return;
                crew.Remove(slot);
                App.Sound.Play("sail");
            }, Kit.Go), 150, 60).interactable = open;
            Kit.Size(Kit.Button(go, Texts.Get("voyages.explore", Content.expeditions.nextCrowns), () => app.Try(new PlayerAction { type = "nextOffer", x = slot }), Kit.Plain, null, 15), 150, 40).interactable = open;
        }

        /// <summary>Generals who are neither at sea, nor tired, nor in a lesson, nor chosen for another ship.</summary>
        private List<string> Free(int slot) => Village.generals.Where(g => g.Value.restUntil <= Client.Now && !Village.lessons.Values.Any(l => l.subject == g.Key) && !crew.Any(c => c.Key != slot && c.Value == g.Key)).Select(g => g.Key).ToList();

        private string Companion(int slot) => crew.TryGetValue(slot, out string g) && Free(slot).Contains(g) ? g : "";

        /// <summary>One after the other, and then nobody.</summary>
        private void NextCompanion(int slot)
        {
            List<string> free = Free(slot);
            int next = free.IndexOf(Companion(slot)) + 1;
            if (next < free.Count) crew[slot] = free[next];
            else crew.Remove(slot);
            app.Windows.Rebuild();
        }

        // ---------------------------------------------------------------- War Coalitions

        public void Embassy()
        {
            if (!Rules.Standing(Village, Goods.EMBASSY))
            {
                Ui.Build(Goods.EMBASSY);
                return;
            }
            app.Windows.Open(Texts.Get("coalitions"), column =>
            {
                app.Encyclopedia.Explains("war", "war-coalitions");
                TownWindows.Heading(column, Texts.Get("coalitions.formed", Village.formed.Count, Rules.goods.CoalitionRoom(Village)));
                TownWindows.Note(column, Texts.Get("coalitions.how"), null, 50);
                bool closed = Village.warDay > Client.Now, shut = Ui.Raised(column, Goods.EMBASSY);
                if (closed)
                {
                    Text wait = Kit.Size(Kit.Label(column, "", 18, TextAnchor.MiddleLeft, Kit.Bad), -1, 34);
                    app.Windows.Live(() => wait.text = Texts.Get("coalitions.warDay", Texts.Time(Village.warDay - Client.Now)));
                }
                foreach (Village.Study s in Ui.Studies)
                    if (Content.Coalition(s.unit) != null) Ui.Studying(TownWindows.Shelf(column, null, 84), Kit.Ink, s);
                foreach (Content.CoalitionDef c in Content.coalitions)
                {
                    string id = c.id;
                    int level = Village.UnitLevel(id);
                    bool formed = Village.formed.Contains(id);
                    RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + id), 108);
                    TownWindows.Words(row, c.name + "   " + Texts.Get("level.of", level, c.levels.Count), c.info + "\n" + Texts.Get("coalitions." + c.side, c.levels[level - 1].count, Content.Unit(c.unit).name));
                    RectTransform go = Kit.Size(Kit.Column(row, 4, TextAnchor.MiddleCenter), 176);
                    if (c.house > Rules.Best(Village, Goods.EMBASSY))
                    {
                        Kit.Size(Kit.Label(go, Texts.Get("lesson.house", Content.Building(Goods.EMBASSY).name, c.house), 16, TextAnchor.MiddleCenter, Kit.Bad), 176, 62);
                        continue;
                    }
                    Ui.Buy(go, Texts.Get(formed ? "coalitions.done" : "coalitions.form"), formed ? new Bag() : Rules.goods.CoalitionPrice(Village, c), () =>
                    {
                        if (app.Try(new PlayerAction { type = "form", target = id })) App.Sound.Play("horn");
                    }, 176, 62, 0, true).interactable = !formed && !shut && (!closed || c.side == "attack");
                    Kit.Size(Kit.Button(go, Texts.Get("upgrade"), () => Coalition(id), Kit.Plain, null, 16), 176, 44);
                }
            });
        }

        private void Coalition(string id) => app.Windows.Over(Content.Coalition(id).name, column =>
        {
            Content.CoalitionDef c = Content.Coalition(id);
            int level = Village.UnitLevel(id);
            bool last = level >= c.levels.Count, grown = !last && c.levels[level].era <= Rules.Era(Village), able = grown && c.house <= Rules.Best(Village, Goods.EMBASSY);
            app.Windows.Bare();
            app.Windows.Name(c.name + "   " + Texts.Get("level.of", level, c.levels.Count));
            TownWindows.Sheet(column, Icons.Of("sign/" + id), c.info, new[] { ("army", Content.Unit(c.unit).name, c.levels[level - 1].count.ToString(), last ? null : c.levels[level].count.ToString()) }, true);
            foreach (Content.RisingDef g in c.gives) TownWindows.Note(column, Texts.Steps(Content, g, level), Kit.Brown, 26);
            if (last)
            {
                Ui.Highest();
                return;
            }
            TownWindows.Note(column, Texts.Get("coalitions.dearer"), Kit.Brown);
            if (!grown) TownWindows.Note(column, Ui.NeedsEra(c.levels[level].era), Kit.Rust);
            else if (!able) TownWindows.Note(column, Texts.Get("lesson.house", Content.Building(Goods.EMBASSY).name, c.house), Kit.Rust);
            if (!Rules.StudyPlace(Village, id)) Ui.Studying(app.Windows.Foot(), Kit.Ink, Ui.Studies.FirstOrDefault(s => s.unit == id) ?? Village.study);
            else Ui.Deal(Texts.Get("upgrade"), Rules.CoalitionStudyPrice(Village, c, level + 1), Rules.CoalitionStudyMs(Village, c, level + 1), 0, !Ui.Raised(column, VillageRules.BLACKSMITH) && able, () => app.Try(new PlayerAction { type = "study", target = id }), null, null, null, Rules.StudyXp(id, level + 1));
        });

        // ---------------------------------------------------------------- the inventory

        public void Bag(string show = null)
        {
            if (show != null) shelf = show;
            app.Windows.Open(Texts.Get("bag"), column =>
            {
                app.Windows.Tabs(Shelves, shelf, s => Texts.Get("bag." + s), s =>
                {
                    shelf = s;
                    app.Windows.Rebuild(false);
                });
                switch (shelf)
                {
                    case "goods": Counted(column); break;
                    case "merchant": Merchant(column); break;
                    default: Items(column); break;
                }
            });
        }

        private void Items(RectTransform column)
        {
            TownWindows.Heading(column, Texts.Get("bag.active"));
            foreach (Village.Boost b in Village.boosts)
            {
                Content.ItemDef i = Content.Item(b.item);
                if (i == null) continue;
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + i.id), 76);
                TownWindows.Words(row, i.name, app.Depot.Blessing(i));
                Text left = Kit.Size(Kit.Label(row, "", 19, TextAnchor.MiddleRight, Kit.Gold), 130, 50);
                app.Windows.Live(() => left.text = DepotWindows.Lasts(b, Client.Now));
            }
            if (Village.boosts.Count == 0) TownWindows.Note(column, Texts.Get("bag.quiet"));
            TownWindows.Heading(column, Texts.Get("bag.waiting"));
            List<Content.ItemDef> waiting = Content.items.Where(i => Village.bag.Or(i.id, 0) > 0).ToList();
            foreach (Content.ItemDef i in waiting.OrderBy(i => i.chest.Count > 0 ? 0 : DepotWindows.Kept(i) ? 2 : 1)) Item(column, i);
            if (waiting.Count == 0) TownWindows.Note(column, Texts.Get("bag.none"), null, 50);
        }

        /// <summary>Something in the inventory, with the button that uses it.</summary>
        internal void Item(RectTransform column, Content.ItemDef i)
        {
            RectTransform row = TownWindows.Shelf(column, Loot.Picture(Content, i.id), 84);
            TownWindows.Words(row, i.name + "   x" + Village.bag[i.id], app.Depot.Blessing(i));
            if (i.chest.Count > 1) Kit.Size(Kit.Sign(row, "inside " + i.id, () => Inside(i), Kit.Ask), 40, 48);
            Kit.Size(Kit.Button(row, Texts.Get(i.chest.Count > 0 ? "chest.open" : i.builds.Length > 0 ? "bag.place" : i.directive.Length > 0 ? "choose" : "bag.use"), () => app.Haste.Use(i), Kit.Go), 130, 58).name = "Button use " + i.id;
        }

        /// <summary>What chance will choose from when this chest is opened.</summary>
        internal void Inside(Content.ItemDef chest) => app.Windows.Over(chest.name, column =>
        {
            TownWindows.Note(column, Texts.Get("chest.inside"), null, 34, TextAnchor.MiddleCenter);
            Loot.Cards(column, Content, Rules, chest.chest, Rules.Era(Village), 2, 104);
        });

        /// <summary>Currencies and trade goods with their numbers, four side by side; and with how many of each there is room for, if that is given.</summary>
        internal void Grid(RectTransform column, IEnumerable<string> ids, int room = 0)
        {
            string[] all = ids.ToArray();
            for (int i = 0; i < all.Length; i += 4)
            {
                RectTransform row = Kit.Size(Kit.Row(column, 8), -1, 72);
                foreach (string id in all.Skip(i).Take(4))
                {
                    Image cell = Kit.Size(Kit.Panel(row, Kit.Shelf, false), 197, 72);
                    RectTransform line = Kit.Fill(Kit.Row(cell.transform, 8), 8, 4, 8, 4);
                    Kit.Size(Kit.Picture(line, Icons.Of("sign/" + id)), 56, 56);
                    RectTransform words = Kit.Size(Kit.Column(line, 0, TextAnchor.MiddleLeft), 118);
                    Kit.Label(words, Texts.Number(Village.Amount(id)) + (room > 0 ? " / " + room : ""), room > 0 ? 20 : 22);
                    Kit.Label(words, Loot.Name(Content, id), 15, TextAnchor.MiddleLeft, Kit.Dim);
                }
            }
        }

        private void Counted(RectTransform column)
        {
            bool Made(string id) => Content.Material(id) != null || Content.Component(id) != null;
            Grid(column, Content.currencies.Where(c => !c.good && !Made(c.id)).Select(c => c.id).Append(Museum.FRAGMENTS));
            string[] made = Content.currencies.Select(c => c.id).Where(id => Made(id) && Village.Amount(id) > 0).ToArray();
            if (made.Length > 0)
            {
                TownWindows.Heading(column, Texts.Get("bag.made"));
                Grid(column, made);
            }
            TownWindows.Heading(column, Texts.Get("bag.goods"));
            app.Depot.Room(column);
            Grid(column, Content.currencies.Where(c => c.good).Select(c => c.id), Rules.depot.GoodsRoom(Village));
            TownWindows.Note(column, Texts.Get("bag.goods.how"), null, 60);
        }

        private void Merchant(RectTransform column)
        {
            if (Rules.Era(Village) < Content.merchant.era)
            {
                TownWindows.Note(column, Ui.NeedsEra(Content.merchant.era), Kit.Bad, 60);
                return;
            }
            bool here = Rules.goods.MerchantLeaves(Client.Now) > 0;
            Text when = Kit.Size(Kit.Label(column, "", 20, TextAnchor.MiddleCenter, Kit.Gold), -1, 44);
            app.Windows.Live(() =>
            {
                long leaves = Rules.goods.MerchantLeaves(Client.Now);
                if (leaves > 0 != here) app.Windows.MarkDirty();
                when.text = leaves > 0 ? Texts.Get("merchant.here", Texts.Time(leaves - Client.Now)) : Texts.Get("merchant.away", Texts.Time(Rules.goods.MerchantComes(Client.Now) - Client.Now));
            });
            foreach (Content.OfferDef o in Content.merchant.offers)
            {
                string id = o.id;
                RectTransform row = TownWindows.Shelf(column, null, 76);
                Loot.Row(row, Content, Loot.Of(Rules, o.brings, Rules.Era(Village)), 46);
                Kit.Size(Kit.Label(row, string.Join(", ", Loot.Of(Content, Loot.Of(Rules, o.brings, Rules.Era(Village))).Select(x => Loot.Name(Content, x.id))), 19), -1, 46, 1);
                Ui.Buy(row, Texts.Get("merchant.trade"), new Bag { [Goods.RUBIES] = o.rubies }, () => app.Mind(new[] { o.brings }, () => app.Bring(new PlayerAction { type = "trade", target = id })), 150, 60, 0, true).interactable = here;
            }
            TownWindows.Note(column, Texts.Get("merchant.how"), null, 50);
        }
    }
}
