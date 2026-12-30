using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>What is given, bought, sent and kept: Temple, Storehouse, shipments, Vault and Archive, and the roads with their toll.</summary>
    internal sealed class DepotWindows
    {
        private static readonly string[] Houses = { Depot.TEMPLE, Depot.STOREHOUSE, Depot.VAULT, Haste.ARCHIVE };
        private readonly App app;

        public DepotWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private TownWindows Ui => app.TownWindows;

        public static bool IsHouse(string building) => Array.IndexOf(Houses, building) >= 0;

        /// <summary>Opens the inside of one of these houses, or says how to get it.</summary>
        public void House(string house)
        {
            if (!Rules.Standing(Village, house))
            {
                Ui.Build(house);
                return;
            }
            app.Windows.Open(Content.Building(house).name, house switch
            {
                Depot.TEMPLE => Temple,
                Depot.STOREHOUSE => Storehouse,
                Depot.VAULT => Vault,
                _ => Archive,
            });
        }

        // ---------------------------------------------------------------- the Temple

        private void Temple(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("temple.how"), null, 50);
            bool shut = Ui.Raised(column, Depot.TEMPLE);
            int level = Rules.Best(Village, Depot.TEMPLE);
            foreach (Content.ItemDef i in Rules.depot.Blessings())
            {
                string id = i.id;
                bool known = i.temple <= level;
                Village.Boost now = Rules.goods.Working(Village, i);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + id), 88);
                RectTransform words = TownWindows.Words(row, i.name, Blessing(i));
                if (!known)
                {
                    Kit.Label(words, Texts.Get("lesson.house", Content.Building(Depot.TEMPLE).name, i.temple), 16, TextAnchor.MiddleLeft, Kit.Bad);
                    continue;
                }
                if (now != null)
                {
                    Text left = Kit.Label(words, "", 16, TextAnchor.MiddleLeft, Kit.Gold);
                    app.Windows.Live(() => left.text = Texts.Get("temple.active", Lasts(now, Client.Now)));
                    continue; // the same again only when it is over
                }
                if (!Rules.depot.Known(Village, i))
                {
                    Content.SubjectDef s = Content.growth.subjects.Find(x => x.gives.Exists(g => g.kind == i.asks));
                    Kit.Label(words, Texts.Get("lesson.house", s.name, s.gives.Find(g => g.kind == i.asks).level), 16, TextAnchor.MiddleLeft, Kit.Bad);
                    continue;
                }
                Ui.Buy(row, Texts.Get("temple.bless"), i.price, () => app.Try(new PlayerAction { type = "bless", target = id }, () => App.Sound.Play("bless")), 170, 64, 0, true).interactable = !shut;
            }
        }

        /// <summary>How long a blessing still works: by the clock, or for so many battles.</summary>
        internal static string Lasts(Village.Boost b, long now) => b.uses > 0 ? Texts.Get(b.uses == 1 ? "temple.battle" : "temple.battles", b.uses) : Texts.Time(b.until - now);

        /// <summary>What a blessing does, and what becomes of it in this town if somebody has learned to make more of it. Of a shipment, what is in it.</summary>
        internal string Blessing(Content.ItemDef i)
        {
            if (i.shipment) return Texts.Amounts(Content, Loot.Of(Rules, i.chest[0], Rules.Era(Village))) + ". " + i.info;
            if (i.works + Goods.Uses(i) == 0 || i.gives.Count == 0 || i.gives[0].kind == Goods.TREATY) return i.info;
            string kind = i.gives[0].kind;
            int gives = Rules.goods.Given(Village, i, kind);
            long lasts = Rules.goods.Lasts(Village, i);
            string much = kind switch
            {
                VillageRules.FREE => Texts.Time(gives * 6_000L), // so many minutes at the end of the work cost nothing
                "retrain" or "rearm" or "reserves" => "", // it is there or not, and a tenth more of four riders is nobody
                _ => Texts.Percent(Texts.Tenth(gives)),
            };
            if ((much == "" || gives == 10 * i.gives[0].amount) && lasts == i.works * 60_000L) return i.info;
            return i.info + "\n" + (lasts == 0 ? Texts.Get("temple.gives", much) : much == "" ? Texts.Get("temple.lasts", Texts.Time(lasts)) : Texts.Get("temple.here", much, Texts.Time(lasts)));
        }

        // ---------------------------------------------------------------- the Storehouse

        private void Storehouse(RectTransform column)
        {
            Room(column);
            for (int i = 0; i < Content.depot.trades.Count; i++)
            {
                Content.TradeDef t = Content.depot.trades[i];
                int which = i;
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/goods"), 74);
                TownWindows.Words(row, Texts.Get(t.national > 0 ? "store.national" : "store.goods", t.goods + t.national), Texts.Get("store.chance"));
                HasteWindows.ForCrowns(row, Texts.Get("store.buy"), t.crowns, () => app.Bring(new PlayerAction { type = "buyGoods", x = which }))
                    .button.interactable = Village.Amount(Goods.CROWNS) >= t.crowns && Rules.depot.Sells(Village, t);
            }
            app.Trade.Grid(column, Content.currencies.Where(c => c.good).Select(c => c.id), Rules.depot.GoodsRoom(Village));
            TownWindows.Note(column, Texts.Get("store.how"), null, 60);
        }

        /// <summary>How many trade goods the town has, and how many of each kind it can keep.</summary>
        internal void Room(RectTransform column) =>
            TownWindows.Words(TownWindows.Shelf(column, Icons.Of("sign/store"), 64), Texts.Get("bag.goods") + "   " + Texts.Number(Rules.depot.GoodsHeld(Village)), Texts.Get("store.room", Rules.depot.GoodsRoom(Village)));

        // ---------------------------------------------------------------- shipments

        /// <summary>Some trade goods, more for a wagon that brings more, and a wagon full of food, gold or oil comes back at once.</summary>
        public void Ship(int id) => app.Windows.Open(Texts.Get("ship"), column =>
        {
            Village.Building b = Village.At(id);
            string what = b == null ? "" : Rules.depot.ShipsWhat(b);
            if (what.Length == 0)
            {
                app.Windows.Close();
                return;
            }
            Content.BuildingDef def = Content.Building(b.type);
            Content.BuildingLevel best = Rules.depot.Ships(Village, b);
            long Brings(int side) => VillageRules.Portion(best.ships, 100 + side * Content.depot.shipSpread); // chance decides on the server
            RectTransform top = TownWindows.Shelf(column, Ui.Look(def, b.level), 100);
            TownWindows.Words(top, "+" + Texts.Number(Brings(-1)) + " – " + Texts.Number(Brings(1)) + "  " + Loot.Name(Content, what), Texts.Get("ship.how"));
            Kit.Size(Kit.Picture(top, Icons.Of("sign/" + what)), 60, 60);
            app.Trade.Grid(column, best.shipsFor.Keys);
            bool shut = b.job != null;
            if (shut) TownWindows.Note(column, Ui.Closed(b.type), Kit.Bad, 50);
            Ui.Buy(app.Windows.Foot(), Texts.Get("ship.send"), best.shipsFor, () => app.Try(new PlayerAction { type = "ship", building = id }, () =>
            {
                App.Sound.Play("ship");
                app.Overlay.Rise(app.Town.PlaceOf(id) + Vector3.up * 1.5f, "+ " + Loot.Name(Content, what), Kit.Gold, 26);
            }), 300, 66, 0, true).interactable = !shut;
        });

        // ---------------------------------------------------------------- the Vault

        private void Vault(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("vault.how", Rules.depot.Interest(Village), Texts.Time(Content.depot.outSeconds * 1000L)), null, 70);
            bool shut = Ui.Raised(column, Depot.VAULT);
            if (Village.deposited > 0)
            {
                long now = Rules.depot.VaultHolds(Village, Client.Now), earned = now - Village.deposited;
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + Village.deposit), 110);
                RectTransform words = TownWindows.Words(row, Texts.Number(now) + "  " + Loot.Name(Content, Village.deposit), Texts.Get("vault.earned", Texts.Number(earned)), Kit.Gold);
                Text next = Kit.Label(words, "", 16, TextAnchor.MiddleLeft, Kit.Dim);
                const long Day = 24 * 3_600_000L;
                long ends = Depot.OutAt(Village);
                bool earning = ends == 0 && Rules.depot.Interest(Village) > 0 && Client.Now - Village.depositAt < Day;
                bool coming = ends > Client.Now;
                app.Windows.Live(() =>
                {
                    if (Rules.depot.VaultHolds(Village, Client.Now) != now || coming && ends <= Client.Now) app.Windows.MarkDirty();
                    next.text = coming ? Texts.Get("vault.coming", Texts.Time(ends - Client.Now)) : ends > 0 ? Texts.Get("vault.ready")
                        : earning ? Texts.Get("vault.next", Texts.Time(Village.depositAt + Day - Client.Now)) : Rules.depot.Interest(Village) > 0 ? Texts.Get("vault.most") : "";
                });
                if (coming) app.Haste.Button(row, Depot.VAULT);
                else Kit.Size(Kit.Button(row, Texts.Get(ends > 0 ? "vault.fetch" : "vault.out"), () => app.Try(new PlayerAction { type = "withdraw" }, () => App.Sound.Play("bank")), Kit.Go), 160, 64).interactable = !shut;
                return;
            }
            foreach (Content.NamedDef r in Content.resources.Where(r => Rules.Storage(Village, r.id) > 0))
            {
                string id = r.id;
                long room = Rules.depot.VaultRoom(Village, id), have = Village.Amount(id);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + id), 92);
                TownWindows.Words(row, r.name, Texts.Get("vault.room", Texts.Number(room)));
                foreach (int percent in new[] { 25, 50, 75, 100 })
                {
                    long amount = Math.Min(have, room * percent / 100);
                    Button b = Kit.Size(Kit.Button(row, Texts.Percent(percent) + "\n" + Texts.Short(amount), () =>
                        app.Try(new PlayerAction { type = "deposit", target = id, count = percent }, () => App.Sound.Play("bank")), Kit.Go, null, 17), 96, 64);
                    b.name = "Button deposit " + id + " " + percent;
                    b.interactable = amount > 0 && !shut;
                }
            }
        }

        // ---------------------------------------------------------------- the Archive

        private void Archive(RectTransform column)
        {
            int more = Content.Building(Haste.ARCHIVE).At(Rules.Best(Village, Haste.ARCHIVE)).speeds;
            TownWindows.Note(column, more > 0 ? Texts.Get("archive.more", more) : Texts.Get("archive.how"), more > 0 ? Kit.Gold : null, 50);
            TownWindows.Heading(column, Texts.Get("archive.works"));
            if (!app.Haste.Table(column)) TownWindows.Note(column, Texts.Get("hurry.idle"));
            TownWindows.Heading(column, Texts.Get("archive.items"));
            List<Content.ItemDef> all = Content.items.Where(Kept).ToList();
            foreach (Content.ItemDef i in all.Where(i => Village.bag.Or(i.id, 0) > 0)) app.Trade.Item(column, i);
            if (!all.Any(i => Village.bag.Or(i.id, 0) > 0)) TownWindows.Note(column, Texts.Get("archive.empty"), null, 50);
        }

        /// <summary>Speed-ups and manuals are what lies in the Archive.</summary>
        internal static bool Kept(Content.ItemDef i) => i.minutes > 0 || i.manual.Length > 0;

        // ---------------------------------------------------------------- roads

        /// <summary>All roads of the town at once: they get better together.</summary>
        public void Roads() => app.Windows.Open(Texts.Get("roads"), column =>
        {
            Content.BuildingDef road = Content.Building(Land.ROAD);
            Content.RoadsDef def = Content.land.roads;
            int level = Village.paved, pieces = Village.buildings.Count(b => b.type == Land.ROAD);
            Land.Paths paths = Rules.land.Network(Village);
            RectTransform top = TownWindows.Shelf(column, Ui.Look(road, level), 110);
            RectTransform words = TownWindows.Words(top, Texts.Get("level.of", level, road.levels.Count), Texts.Get("roads.how", def.each));
            bool paving = Village.paving != null;
            if (paving)
            {
                Ui.Countdown(words, Village.paving.startedAt, Village.paving.endsAt);
                app.Haste.Button(top, Haste.PAVING);
                int any = Village.buildings.Find(b => b.type == Land.ROAD)?.id ?? 0; // every road may have been taken away meanwhile
                if (any > 0) Kit.Size(Kit.Button(top, Texts.Get("cancel"), () => Ui.Stop(Texts.Get("roads"), new PlayerAction { type = "cancel", building = any }), Kit.Warn), 110, 58);
            }
            long rate = Rules.land.TollRate(Village, paths, level), will = level >= road.levels.Count ? 0 : Rules.land.TollRate(Village, paths, level + 1);
            void Line(string name, string was, string then = null)
            {
                RectTransform line = Kit.Size(Kit.Row(column, 10), -1, 28);
                Kit.Size(Kit.Label(line, name, 18, TextAnchor.MiddleLeft, Kit.Dim), 400, 28);
                Kit.Size(Kit.Label(line, was, 18), 170, 28);
                if (then != null && then != was) Kit.Size(Kit.Label(line, "> " + then, 18, TextAnchor.MiddleLeft, Kit.Gold), 170, 28);
            }
            Line(Texts.Get("roads.connected"), paths.roads.Count + " / " + pieces);
            Line(Texts.Get("roads.buildings"), paths.buildings.Count.ToString());
            Growth.Shield shield = Rules.growth.ShieldOf(Village, false);
            Line(Texts.Get("roads.health"), "+" + Texts.Number(shield.Sheltered(Rules.land.Sheltered(paths, level))), will > 0 ? "+" + Texts.Number(shield.Sheltered(Rules.land.Sheltered(paths, level + 1))) : null);
            Line(Texts.Get("roads.toll"), Texts.Number(rate), will > 0 ? Texts.Number(will) : null);
            Line(Texts.Get("roads.most"), Texts.Number(Rules.land.TollMost(Village, paths, level)), will > 0 ? Texts.Number(Rules.land.TollMost(Village, paths, level + 1)) : null);
            RectTransform bar = Kit.Size(Kit.Row(column, 12, TextAnchor.MiddleCenter), -1, 66);
            Kit.Size(Kit.Button(bar, Texts.Get("roads.lay"), () =>
            {
                app.Windows.Close();
                app.Town.BeginPlacing(Land.ROAD);
            }, Kit.Plain), 220, 56).interactable = pieces < Rules.Allowed(Village, road);
            Button collect = Kit.Size(Kit.Button(bar, " ", () => app.Town.CollectToll(), Kit.Go), 280, 56);
            collect.name = "Button toll";
            Text coins = collect.GetComponentInChildren<Text>();
            app.Windows.Live(() =>
            {
                long there = Rules.land.Tolls(Village, paths, Client.Now);
                coins.text = Texts.Get("roads.collect", Texts.Number(there));
                collect.interactable = there >= Math.Max(1, paths.roads.Count); // for less nobody goes
            });

            if (paving) return;
            if (level >= road.levels.Count)
            {
                Ui.Highest();
                return;
            }
            Content.BuildingLevel next = road.At(level + 1);
            bool able = next.era <= Rules.Era(Village);
            TownWindows.Note(column, Texts.Get("roads.pave", level + 1) + (able ? "" : "   " + Ui.NeedsEra(next.era)), able ? Kit.Ink : Kit.Bad);
            Ui.Deal(Texts.Get("upgrade"), Rules.BuildPrice(Village, road, level + 1), Rules.BuildMs(Village, road, level + 1), Rules.Workers(Village, road, level + 1), able && pieces > 0,
                () => app.Try(new PlayerAction { type = "upgrade", building = Village.buildings.Find(b => b.type == Land.ROAD)?.id ?? 0 }, () => App.Sound.Play("raise")), null, null, null);
        });
    }
}
