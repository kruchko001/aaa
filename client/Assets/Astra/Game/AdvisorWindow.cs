using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The list beside the citizens: what could be built next, what costs this town less than others, and what is under way.</summary>
    internal sealed class AdvisorWindow
    {
        private const string Advice = "advice", Discounts = "discounts", SpeedUps = "speedups";
        private const int Rows = 20;

        private readonly App app;
        private string tab = Advice;

        public AdvisorWindow(App app) => this.app = app;

        private TownWindows Ui => app.TownWindows;

        public void Open(bool speedUps = false)
        {
            tab = speedUps ? SpeedUps : Advice;
            app.Windows.Open(Texts.Get("advisor"), Show);
        }

        private void Show(RectTransform column)
        {
            app.Windows.Tabs(new[] { Advice, Discounts, SpeedUps }, tab, t => Texts.Get("advisor." + t), t =>
            {
                tab = t;
                app.Windows.Rebuild(false);
            });
            if (tab == SpeedUps)
            {
                if (!app.Haste.Table(column)) TownWindows.Note(column, Texts.Get("hurry.idle"), Kit.Ink, 80, TextAnchor.MiddleCenter);
                return;
            }
            IEnumerable<Advisor.Tip> tips = app.Client.Rules.advisor.Tips(app.Client.Shown, app.Client.Now);
            if (tab == Discounts) tips = tips.Where(Advisor.Reduced).OrderByDescending(Advisor.Saved);
            List<Advisor.Tip> shown = tips.Take(Rows).ToList();
            if (shown.Count == 0) TownWindows.Note(column, Texts.Get(tab == Advice ? "advisor.none" : "advisor.none.discounts"), Kit.Ink, 80, TextAnchor.MiddleCenter);
            foreach (Advisor.Tip t in shown) Row(column, t);
        }

        private void Row(RectTransform column, Advisor.Tip t)
        {
            Village v = app.Client.Shown;
            bool wonder = t.def.group > 0, ruin = t.building > 0 && t.level == 1;
            RectTransform row = TownWindows.Shelf(column, Ui.Look(t.def, t.level), 88);
            string name = wonder ? Texts.Get("advisor.wonder", Texts.Age(app.Client.Content, t.def.group)) : t.def.Called(t.level);
            string what = ruin ? Texts.Get("building.mend") : t.building > 0 ? Texts.Get("level", t.level)
                : Texts.Get("advisor.new", v.buildings.Count(b => b.type == t.def.id) + 1, app.Client.Rules.Allowed(v, t.def));
            TownWindows.Words(row, name, what + "   " + Ui.Takes(t.def, t.level));
            if (Advisor.Reduced(t)) Usual(row, t);
            Key buy = Ui.Buy(row, Texts.Get(ruin ? "repair" : t.building > 0 ? "upgrade" : "build"), t.price, () => Go(t), 200, 66, 0, true);
            buy.name = "Button advice " + t.def.id;
            if (!Advisor.Reduced(t)) return;
            Image banner = Kit.Pin(Kit.Part(buy.transform, "banner"), 0.5f, 0, 0, -9, 136, 24);
            banner.pixelsPerUnitMultiplier = Pictures.High("banner") / 24f;
            Kit.Fill(Kit.OneLine(Kit.Over(banner.transform, Texts.Get("advisor.off", Advisor.Saved(t)), 15, TextAnchor.MiddleCenter)).rectTransform, 22, 2, 22, 1).GetComponent<Text>().fontStyle = FontStyle.BoldAndItalic;
        }

        /// <summary>What others pay, struck out beside the price of this town.</summary>
        private void Usual(RectTransform row, Advisor.Tip t)
        {
            RectTransform all = Kit.Size(Kit.Column(row, 0, TextAnchor.MiddleRight), 96);
            foreach ((string id, long n) in Loot.Of(app.Client.Content, t.list).Where(x => x.n > t.price.Or(x.id, 0)))
            {
                RectTransform line = Kit.Size(Kit.Row(all, 4, TextAnchor.MiddleRight), 96, 24);
                Text old = Kit.OneLine(Kit.Label(line, Texts.Number(n), 15, TextAnchor.MiddleRight, Kit.Dim));
                Kit.Size(old, old.preferredWidth + 2, 24);
                Kit.Pin(Kit.Panel(old.transform, Kit.Dim, false), 1, 0.5f, 0, 0, old.preferredWidth + 2, 2);
                Kit.Size(Kit.Whole(line, Icons.Of("sign/" + id)), 18, 18);
            }
        }

        private void Go(Advisor.Tip t)
        {
            if (t.building > 0) Ui.Show(app.Client.Shown.At(t.building));
            else if (t.def.group > 0) Ui.Build(t.def.id); // which of the four is for the player to say
            else
            {
                app.Windows.Close();
                app.Town.BeginPlacing(t.def.id);
            }
        }
    }
}
