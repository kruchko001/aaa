using System.Collections.Generic;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>Strikes: a few battles a day that use up no troops, and the chests their stars open.</summary>
    internal sealed class StrikeWindow
    {
        private static readonly string[] Points = { "copy", "army", "loot", "medals", "count" };
        private readonly App app;

        public StrikeWindow(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private Content.StrikesDef Strikes => app.Client.Content.daily.strikes;

        public bool Begun => Rules.Era(Village) >= Strikes.era;

        private bool ChestReady => Village.strikeStars >= Strikes.chestStars;

        /// <summary>Strikes that can still be begun today, and a chest that can be opened.</summary>
        public int Waiting() => Begun ? Rules.daily.StrikesLeft(Village, Client.Now) + (ChestReady ? 1 : 0) : 0;

        public void Open() => app.Windows.Open(Texts.Get("strikes"), column =>
        {
            app.Encyclopedia.Explains("strikes");
            if (!Begun)
            {
                TownWindows.Note(column, app.TownWindows.NeedsEra(Strikes.era), Kit.Bad, 80, TextAnchor.MiddleCenter);
                return;
            }
            Today(column);
            Stars(column);
            Sapphires(column);
            TownWindows.Heading(column, Texts.Get("strikes.chest"));
            TownWindows.Note(column, Texts.Get("strikes.inside"), null, 26);
            Loot.Cards(column, Content, Rules, Strikes.chests, Rules.Era(Village), 4, 104);
            TownWindows.Heading(column, Texts.Get("strikes.rules"));
            foreach (string p in Points) TownWindows.Note(column, Texts.Get("strikes.rule." + p), null, p == "army" || p == "copy" ? 48 : 28);
        });

        private void Today(RectTransform column)
        {
            int left = Rules.daily.StrikesLeft(Village, Client.Now);
            long crowns = Rules.daily.MorePrice(Village, Client.Now);
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/strike"), 108);
            Text when = Kit.Label(TownWindows.Words(row, Texts.Get("strikes.left", left, left + Rules.daily.StrikesToday(Village, Client.Now)), ""), "", 17, TextAnchor.MiddleLeft, Kit.Dim);
            app.Windows.Live(() => when.text = Texts.Get("strikes.refill", Texts.Time(Rules.daily.DayEnds(Client.Now) - Client.Now)));
            if (left > 0)
            {
                Kit.Size(Kit.Button(row, Texts.Get("strikes.go"), app.FindStrike, Kit.Warn, null, 24), 180, 76);
                return;
            }
            if (crowns == 0)
            {
                Kit.Size(Kit.Label(row, Texts.Get("strikes.none"), 18, TextAnchor.MiddleCenter, Kit.Gold), 240, 76);
                return;
            }
            HasteWindows.ForCrowns(row, Texts.Get("strikes.more"), crowns, () =>
            {
                if (app.Try(new PlayerAction { type = "moreStrikes" })) App.Sound.Play("claim");
            }, 220, 72);
        }

        private void Stars(RectTransform column)
        {
            int asks = Strikes.chestStars;
            const int Across = 13;
            int rows = (asks + Across - 1) / Across;
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/strike-chest"), 116);
            Kit.Size(row, -1, 80 + rows * 36);
            RectTransform words = TownWindows.Words(row, Texts.Get("strikes.stars", Village.strikeStars, asks), "");
            for (int i = 0; i < rows; i++) // the button beside them needs its room
            {
                RectTransform stars = Kit.Size(Kit.Row(words, 3), -1, 34);
                for (int n = i * Across + 1; n <= Mathf.Min(asks, (i + 1) * Across); n++) Kit.Size(Kit.Picture(stars, Icons.Of(n <= Village.strikeStars ? "sign/star" : "sign/star-off")), 32, 32);
            }
            Kit.Label(words, Texts.Get("strikes.carry", Strikes.starsMost), 15, TextAnchor.MiddleLeft, Kit.Dim);
            Button open = Kit.Size(Kit.Button(row, Texts.Get("strikes.open"), () => app.Mind(Strikes.chests, () => app.Bring(new PlayerAction { type = "strikeChest" })), Kit.Go), 180, 68);
            open.interactable = ChestReady;
        }

        /// <summary>What Strikes are fought for beside the chest: the masters of Strikes at the University ask for nothing else.</summary>
        private void Sapphires(RectTransform column)
        {
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + Growth.SAPPHIRES), 102);
            TownWindows.Words(row, Texts.Number(Village.Amount(Growth.SAPPHIRES)) + " / " + Texts.Number(Rules.Storage(Village, Growth.SAPPHIRES)) + "  " + Loot.Name(Content, Growth.SAPPHIRES),
                Texts.Get("strikes.sapphires", Rules.daily.Sapphires(Rules.Era(Village), Strikes.byStars.Count - 1, 100, 0)));
            Kit.Size(Kit.Button(row, Texts.Get("growth.enter.university"), () => app.Growth.House(Growth.UNIVERSITY), Kit.Plain), 180, 60);
        }
    }
}
