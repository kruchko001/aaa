using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>Link Device: one town on several devices. The old device shows a code; the new one enters it, sees both towns, and decides.</summary>
    internal sealed class LinkWindow
    {
        private enum Page { Choice, Old, New }

        private readonly App app;
        private Page page;
        /// <summary>What the old device shows.</summary>
        private Link link;
        private string typed = "";
        /// <summary>The town the new device has looked at, and the code that leads there: somebody may have typed another one since.</summary>
        private Linked found;
        private string way;

        public LinkWindow(App app) => this.app = app;

        private GameClient Client => app.Client;

        public void Open()
        {
            page = Page.Choice;
            typed = "";
            found = null;
            app.Windows.Over(Texts.Get("link"), Show);
        }

        /// <summary>After a question: the same page again, and behind it the settings.</summary>
        private void Again()
        {
            app.Settings.Open();
            app.Windows.Over(Texts.Get("link"), Show);
        }

        private void Show(RectTransform column)
        {
            if (page == Page.Old) Old(column);
            else if (page == Page.New) New(column);
            else
            {
                TownWindows.Note(column, Texts.Get("link.how"), Kit.Ink, 70);
                Kit.Size(Kit.Button(Way(column, Texts.Get("link.old"), Texts.Get("link.old.how")), Texts.Get("link.old"), Offer, Kit.Go), 220, 60).name = "Button old device";
                Kit.Size(Kit.Button(Way(column, Texts.Get("link.new"), Texts.Get("link.new.how")), Texts.Get("link.new"), () =>
                {
                    page = Page.New;
                    app.Windows.Rebuild(false);
                }, Kit.Go), 220, 60).name = "Button new device";
            }
        }

        private static RectTransform Way(RectTransform column, string name, string how)
        {
            RectTransform row = Kit.Plate(column, 100, 14);
            TownWindows.Words(row, name, how);
            return row;
        }

        // ---------------------------------------------------------------- the device that has the town

        private void Offer() => app.Run(async () =>
        {
            link = await Client.OfferLink();
            page = Page.Old;
            app.Windows.Rebuild(false);
        });

        private void Old(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("link.show.how"), Kit.Ink, 60);
            int half = link.code.Length / 2;
            Text code = Kit.Size(Kit.Label(Kit.Plate(column, 100), link.code.Substring(0, half) + "-" + link.code.Substring(half), 52, TextAnchor.MiddleCenter, Kit.Gold), -1, 84, 1);
            RectTransform under = Kit.Size(Kit.Row(column, 14, TextAnchor.MiddleCenter), -1, 60);
            Text left = Kit.Size(Kit.Label(under, "", 19, TextAnchor.MiddleRight), 400, 40);
            Kit.Size(Kit.Button(under, Texts.Get("link.again"), Offer), 220, 52).name = "Button new code";
            app.Windows.Live(() =>
            {
                long ms = link.until - Client.Now;
                left.text = ms > 0 ? Texts.Get("link.valid", Texts.Time(ms)) : Texts.Get("link.expired");
                code.color = ms > 0 ? Kit.Gold : Kit.Dim;
            });
            TownWindows.Note(column, Texts.Get("link.secret"), Kit.Gold, 60);
            RectTransform others = Kit.Plate(column, 100, 14);
            TownWindows.Words(others, Texts.Get("link.devices", link.devices), Texts.Get("link.devices.how"));
            Kit.Size(Kit.Button(others, Texts.Get("link.alone"), () => app.Windows.Ask(Texts.Get("link"), Texts.Get("link.alone.sure"), Texts.Get("link.alone"), Alone, Again), Kit.Warn), 240, 60)
                .name = "Button unlink";
        }

        private void Alone() => app.Run(async () =>
        {
            link = await Client.Unlink();
            Again();
            app.Overlay.Notice(Texts.Get("link.alone.done"));
        }, Failed);

        // ---------------------------------------------------------------- the device that is to get it

        private void New(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("link.enter"), Kit.Ink, 50);
            RectTransform enter = Kit.Plate(column, 76);
            Kit.Size(Kit.Input(enter, Texts.Get("link.code"), typed, 14, s => typed = s), -1, 50, 1);
            Kit.Size(Kit.Button(enter, Texts.Get("ok"), Look, Kit.Go), 110, 56).name = "Button enter link";
            if (found == null) return;
            RectTransform both = Kit.Size(Kit.Row(column, 12), -1, 206);
            Village v = Client.Shown;
            Town(both, Texts.Get("link.here"), Client.Name, v.nation, Client.Rules.Era(v), v.Amount("crowns"), Client.Rating, Kit.Shelf);
            Town(both, Texts.Get("link.there"), found.name, found.nation, found.era, found.crowns, found.rating, Kit.Plain);
            Kit.Size(Kit.Button(app.Windows.Foot(), Texts.Get("link.go"), () =>
                app.Windows.Ask(Texts.Get("link"), Texts.Get("link.sure", found.name, Client.Name), Texts.Get("link.go"), Use, Again), Kit.Go), 260, 60).name = "Button link town";
        }

        /// <summary>One of the two towns, so that the player knows it again.</summary>
        private void Town(RectTransform row, string which, string name, string nation, int era, long crowns, int medals, Skin back)
        {
            Transform sheet = Kit.Size(Kit.Panel(row, back, false), 400, 206).transform;
            Content all = Client.Content;
            Content.BuildingDef center = all.Building("towncenter");
            Kit.Pin(Kit.Label(sheet, which, 16, TextAnchor.MiddleLeft, Kit.Dim), 0, 1, 16, -8, 368, 24);
            Kit.Pin(Kit.Whole(sheet, Icons.Of(Pictures.Book.Role("building/" + center.id, nation), era, center.size)), 0, 0, 12, 16, 140, 140);
            string[] lines =
            {
                name, Texts.Age(all, era), all.nations.FirstOrDefault(n => n.id == nation)?.name ?? Texts.Get("nation.none"),
                Texts.Amounts(all, new Bag { ["crowns"] = crowns }), Texts.Get("medals", Texts.Number(medals)),
            };
            for (int i = 0; i < lines.Length; i++)
                Kit.Pin(Kit.OneLine(Kit.Label(sheet, lines[i], i == 0 ? 22 : 18, TextAnchor.MiddleLeft, i == 0 ? Kit.Gold : Kit.Ink)), 0, 1, 166, -38 - 31 * i, 222, 30);
        }

        private void Look()
        {
            if (typed.Trim().Length == 0) app.Overlay.Notice(Texts.Get("link.enter"), true);
            else
                app.Run(async () =>
                {
                    string code = typed;
                    found = await Client.LookAtLink(code);
                    way = code;
                    app.Windows.Rebuild();
                });
        }

        private void Use() => app.Run(async () =>
        {
            await Client.UseLink(way);
            app.StartAnew(); // with the new key, as if the app had always had this town
        }, Failed);

        private void Failed(string code)
        {
            Again();
            app.Overlay.Notice(Texts.Reason(code), true);
        }
    }
}
