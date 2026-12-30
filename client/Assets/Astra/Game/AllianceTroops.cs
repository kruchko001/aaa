using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// Troops for each other: for an ally's next battle at any time, and for an ally's War Base on Planning Day. Whoever
    /// donates pays for the training and keeps every troop of their own.
    /// </summary>
    internal sealed partial class AllianceWindows
    {
        /// <summary>What is about to be donated. Taps collect it here, and one button sends everything.</summary>
        private readonly Tally basket = new();
        /// <summary>The ally whose Alliance Gate is being filled, 0 for none.</summary>
        private long givingTo;
        /// <summary>The place whose War Base is being filled, 0 for none.</summary>
        private int givingPlace;
        private Ally ally;
        /// <summary>What goes with the call for troops.</summary>
        private string plea = "";
        private const int LongestCall = 160;

        /// <summary>Puts the basket down and turns to the War Base at a place, or to nobody.</summary>
        private void Lay(int place)
        {
            basket.Clear();
            givingTo = 0;
            givingPlace = place;
            ally = null;
        }

        private void Troops(RectTransform column)
        {
            Member to = hall.members.Find(m => m.account == givingTo && m.wanted > 0);
            if (to != null)
            {
                RectTransform top = Shelf(column, 66, Kit.Plain);
                Words(top, Texts.Get("troops.to", to.name), Texts.Get("troops.room", to.wanted) + "   " + Limit(to));
                Kit.Size(Kit.Button(top, Texts.Get("back"), () =>
                {
                    Lay(0);
                    app.Windows.Rebuild(false);
                }), 110, 50);
                Shop(column, to.wanted, 0, LeftFor(to), (unit, n, crowns) => Client.AllianceDo("send", new AllianceRequest { target = to.account, unit = unit, count = n, crowns = crowns }));
                return;
            }
            givingTo = 0;
            RectTransform own = Shelf(column, 70, Kit.Plain);
            Words(own, Texts.Get("troops.mine"), Texts.Get("troops.how"));
            Kit.Size(Kit.Input(own, Texts.Get("troops.words"), plea, LongestCall, s => plea = s), 260, 48);
            Button call = Kit.Size(Kit.Button(own, Texts.Get("troops.call"), () => Do("call", new AllianceRequest { name = plea.Trim() }, "horn", done: () => plea = ""), Kit.Go, null, 18), 180, 54);
            Text words = call.GetComponentInChildren<Text>();
            app.Windows.Live(() =>
            {
                long left = hall == null ? 0 : hall.callAgainAt - Client.Now;
                call.interactable = left <= 0;
                words.text = left <= 0 ? Texts.Get("troops.call") : Texts.Time(left);
            });
            List<Member> asking = hall.members.Where(m => m.wanted > 0 && m.account != hall.me).ToList();
            if (asking.Count == 0) Note(column, Texts.Get("troops.none"), 70);
            foreach (Member m in asking)
            {
                RectTransform row = Shelf(column, 62);
                Words(row, m.name, Texts.Get("troops.room", m.wanted) + "   " + Limit(m));
                Kit.Size(Kit.Button(row, Texts.Get("troops.give"), () =>
                {
                    Lay(0);
                    givingTo = m.account;
                    app.Windows.Rebuild(false);
                }, Kit.Go, null, 18), 170, 50).interactable = LeftFor(m) > 0 && Donable.Any();
            }
        }

        /// <summary>The kinds of troops this player can donate: the alliance takes them, and somebody here trains them.</summary>
        private IEnumerable<Content.UnitDef> Donable => Content.units.Where(u => u.donated && Rules.Knows(Village, u) && Rules.FacilityLevel(Village, u.facility) > 0);

        /// <summary>One member can donate only so many troops for one request. The server refuses more, and here nobody is let to try.</summary>
        private int LeftFor(Member m) => Math.Max(0, Alliances.donorMost - m.given);

        private string Limit(Member m) => Texts.Get("troops.limit", LeftFor(m), Alliances.donorMost);

        /// <summary>
        /// Everything the player can donate at its price. room is what is left for troops by their size, tactics how many
        /// more troop tactics fit; those come out of one's own Stronghold. most is how many troops may be chosen, whatever their size.
        /// </summary>
        private void Shop(RectTransform column, int room, int tactics, int most, Func<string, int, long, Task> give)
        {
            int off = 100 - Math.Min(100, Alliances.Perk(hall.row.level, "refund")), count = basket.Values.Sum();
            Bag Cost(string unit)
            {
                Bag all = new();
                foreach (KeyValuePair<string, long> e in Rules.TrainPrice(Village, unit)) all[e.Key] = VillageRules.Portion(e.Value, off);
                return all;
            }
            // they go with the level the alliance vouches for, and take the room of that one
            int Space(Content.UnitDef u) => u.SpaceAt(Math.Max(Village.UnitLevel(u.id), u.Top(Alliances.Perk(hall.row.level, "guestEra"))));
            Bag sum = new();
            foreach (KeyValuePair<string, int> e in basket)
            {
                Content.UnitDef u = Content.Unit(e.Key);
                if (u == null) tactics -= e.Value;
                else
                {
                    room -= Space(u) * e.Value;
                    foreach (KeyValuePair<string, long> price in Cost(e.Key)) sum.Plus(price.Key, price.Value * e.Value);
                }
            }
            RectTransform bar = Shelf(column, 72, count > 0 ? Kit.Plain : Kit.Night);
            Words(bar, Texts.Get("troops.chosen", count), Texts.Get("troops.price"));
            if (count > 0)
            {
                Kit.Size(Kit.Button(bar, Texts.Get("troops.clear"), () =>
                {
                    basket.Clear();
                    app.Windows.Rebuild();
                }, Kit.Warn, null, 17), 110, 58);
                app.TownWindows.Buy(bar, Texts.Get("troops.give"), sum, () => Send(give, Cost), 200, 60, 0, true);
            }

            Tiles(column, Donable
                .Select(u => (u.id, Nations.UnitPicture(Village.nation, u.id, Village.UnitLevel(u.id)), Space(u) <= room && count < most, Cost(u.id), 0)).ToList());
            List<Content.TacticDef> stock = Content.tactics.Where(t => t.donated && Village.InStock(t.id) > 0).ToList();
            if (givingPlace == 0 || stock.Count == 0) return;
            TownWindows.Heading(column, Texts.Get("facility.stronghold"));
            Tiles(column, stock.Select(t => (t.id, Loot.Tactic(t), tactics > 0 && Village.InStock(t.id) > basket.Or(t.id, 0), (Bag)null, Village.InStock(t.id))).ToList());
        }

        private void Tiles(RectTransform column, List<(string id, Pic look, bool fits, Bag price, int stock)> all)
        {
            const int Across = 8;
            for (int i = 0; i < all.Count; i += Across)
            {
                RectTransform row = Kit.Size(Kit.Row(column, 6), -1, 116);
                foreach ((string id, Pic look, bool fits, Bag price, int stock) in all.Skip(i).Take(Across))
                {
                    int chosen = basket.Or(id, 0);
                    Key tile = Kit.Size(Kit.Button(row, " ", () =>
                    {
                        basket.Plus(id, 1);
                        app.Windows.Rebuild();
                    }, Kit.Shelf), 96, 116);
                    if (chosen > 0) Kit.Chosen(tile);
                    tile.name = "Button " + id;
                    tile.interactable = fits;
                    Kit.Pin(Kit.Picture(tile.transform, look), 0.5f, 1, 0, -4, 68, 68);
                    if (chosen > 0) Kit.Pin(Kit.Label(tile.transform, "x" + chosen, 20, TextAnchor.UpperRight, Kit.Gold), 1, 1, -8, -4, 60, 28);
                    if (price == null) Kit.Pin(Kit.Label(tile.transform, Texts.Get("troops.stock", stock), 15, TextAnchor.MiddleCenter), 0.5f, 0, 0, 10, 90, 24);
                    else
                    {
                        RectTransform lines = Kit.Pin(Kit.Column(tile.transform, 0, TextAnchor.MiddleCenter), 0.5f, 0, 0, 3, 90, 40);
                        foreach ((string what, long n) in Loot.Of(Content, price))
                        {
                            RectTransform line = Kit.Size(Kit.Row(lines, 3, TextAnchor.MiddleCenter), 90, 19);
                            Kit.Size(Kit.Picture(line, Loot.Picture(Content, what)), 18, 18);
                            string text = Texts.Number(n);
                            Kit.Size(Kit.Label(line, text, 14, TextAnchor.MiddleLeft, Village.Amount(what) >= n ? Kit.Ink : Kit.Bad), 6 + text.Length * 8, 19);
                        }
                    }
                }
            }
        }

        /// <summary>One kind after the other. Where something is missing for one, the player is asked whether Crowns shall make up for it; agreed is how many they have said yes to for the next one.</summary>
        private void Send(Func<string, int, long, Task> give, Func<string, Bag> cost, long agreed = 0) => app.Run(async () =>
        {
            try
            {
                foreach (KeyValuePair<string, int> e in basket.ToList())
                {
                    Bag price = new();
                    if (Content.Unit(e.Key) != null)
                        foreach (KeyValuePair<string, long> each in cost(e.Key)) price[each.Key] = each.Value * e.Value;
                    if (agreed == 0 && Rules.haste.Missing(Village, price, 1).Count > 0)
                    {
                        app.Haste.Afford(price, crowns => Send(give, cost, crowns), true, basket.Count == 1 ? null : app.TownWindows.NameOf(e.Key) + "   x" + e.Value);
                        return;
                    }
                    await give(e.Key, e.Value, agreed);
                    agreed = 0;
                    basket.Remove(e.Key);
                }
                App.Sound.Play("deploy");
                app.Overlay.Notice(Texts.Get("troops.given"));
                await Afterwards(Load);
            }
            finally
            {
                Refresh(); // even if only a part of them has gone out
            }
        });
    }
}
