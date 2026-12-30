using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// What an age brings. The window of the Town Center says so before it is paid for, and a window of its own when the age has come, also if that
    /// happened while the player was away. When that one closes, the town celebrates.
    /// </summary>
    internal sealed class NewAge
    {
        /// <summary>The age of which the player of this town has been told last. Only this device knows; on a new one nothing is made up for.</summary>
        private const string Told = "astra.age.";
        private readonly App app;

        public NewAge(App app) => this.app = app;

        private Content Content => app.Client.Content;

        /// <summary>Opens the window if the town has reached an age the player has not been told of. Called when the town has changed.</summary>
        public void Watch()
        {
            if (!app.Resting) return;
            string key = Told + app.Client.Account;
            int era = app.Client.Rules.Era(app.Client.Shown), told = PlayerPrefs.GetInt(key, 0);
            if (era == told) return;
            PlayerPrefs.SetInt(key, era);
            if (told == 0 || told > era) return;
            app.Windows.Open(Texts.Get("age.new", Texts.Age(Content, era)), column =>
            {
                const float Wide = 126, High = 178;
                app.Windows.Alone = true; // the Emissary and the Daily Goals have their say afterwards
                app.Windows.Note(640, Texts.Get("age.come"));
                RectTransform cards = app.Windows.Cards(2, Wide, High);
                foreach ((Pic picture, string name, string more) in Gains(era))
                {
                    RectTransform cell = Kit.Box(cards, "Gain");
                    Kit.Pin(Kit.Whole(cell, picture), 0.5f, 0, 0, 28, 100, 100);
                    Text title = Kit.Unbroken(Kit.Pin(Kit.Label(cell, name, 16, TextAnchor.UpperCenter, Kit.Gold), 0.5f, 1, 0, -4, Wide - 4, 40), Wide - 4);
                    title.fontStyle = FontStyle.Bold;
                    Kit.Pin(Number(cell, more), 0.5f, 0, 0, 4, Wide - 14, 28).alignment = TextAnchor.LowerRight;
                }
                Kit.Size(Kit.Button(app.Windows.Foot(), Texts.Get("age.go"), app.Windows.Close, Kit.Go, null, 26), 340, 74);
            }, () => app.Town.Celebrate(true));
            App.Sound.Play("level");
        }

        /// <summary>The same on a strip that goes on to the right, for a window that has more to say.</summary>
        public void Brings(RectTransform column, int era)
        {
            const float Wide = 95;
            RectTransform trough = Kit.Size(Kit.Part(column, "trough"), -1, 140).rectTransform, inside = Kit.Fill(Kit.Box(trough, "Gains"), 10, 16, 10, 8), row = Kit.Strip(inside, 0);
            Kit.Thumb(row.GetComponentInParent<ScrollRect>(), true);
            foreach ((Pic picture, string _, string more) in Gains(era))
            {
                RectTransform cell = Kit.Size(Kit.Box(row, "Gain"), Wide, 116);
                Kit.Pin(Kit.Whole(cell, picture), 0.5f, 1, 0, 0, Wide - 6, 86);
                Kit.Pin(Number(cell, more), 0.5f, 0, 0, 2, Wide - 4, 28);
            }
        }

        private static Text Number(RectTransform cell, string n)
        {
            Text t = Kit.OneLine(Kit.Over(cell, n, 21, TextAnchor.MiddleCenter));
            t.fontStyle = FontStyle.Bold;
            return t;
        }

        /// <summary>The Crowns that are given for it, every kind of building of which the town may have more in this age than before, the Wonder that it may choose, and the new troops.</summary>
        private IEnumerable<(Pic picture, string name, string more)> Gains(int era)
        {
            yield return (Loot.Picture(Content, Goods.CROWNS), Loot.Name(Content, Goods.CROWNS), "+" + Content.rules.eraCrowns[era - 1]);
            foreach (Content.BuildingDef b in Content.buildings.Where(b => b.group == 0 && b.category != "event" && More(b, era) > 0))
                yield return (app.TownWindows.Look(b, 1), b.name, "+" + More(b, era));
            Content.BuildingDef wonder = Content.buildings.Find(b => b.group == era);
            if (wonder != null) yield return (app.TownWindows.Look(wonder, 1), Texts.Get("age.wonder"), "+1");
            string nation = app.Client.Shown.nation;
            foreach (Content.UnitDef u in Content.units.Where(u => u.trainable && u.era == era))
                yield return (Nations.UnitPicture(nation, u.id, 1), Nations.UnitName(Content, nation, u.id, 1), Texts.Get("age.fresh"));
        }

        private static int More(Content.BuildingDef b, int era) => b.maxByEra[era - 1] - (era < 2 ? 0 : b.maxByEra[era - 2]);
    }
}
