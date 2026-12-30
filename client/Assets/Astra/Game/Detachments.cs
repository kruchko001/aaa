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
    /// Loadouts for attacks: three Detachments in each, with a Commander or a General in front and up to three kinds of troops behind. They are drawn up side by side in
    /// the yard. The strip below shows who does not belong to any, or what can be done about the place that was tapped.
    /// </summary>
    internal sealed class Detachments
    {
        /// <summary>The place of whoever leads, and one that is still free. Every other one is called by its unit.</summary>
        private const string Leader = "leader", Free = "";
        /// <summary>From this age on the yard is made of concrete.</summary>
        private const int Concrete = 9;
        private const float Gap = 10, StripHigh = 148, RowHigh = 42;
        /// <summary>The field of each detachment, and its rim: like its shield.</summary>
        private static readonly (Color field, Color rim)[] Colours =
        {
            (new Color(0.37f, 0.23f, 0, 0.8f), new Color(0.75f, 0.48f, 0)), (new Color(0.1f, 0.26f, 0.06f, 0.8f), new Color(0.3f, 0.6f, 0.13f)), (new Color(0, 0.17f, 0.3f, 0.8f), new Color(0.1f, 0.48f, 0.72f)),
        };

        private readonly App app;
        private int shown;
        private (int number, string what)? tapped;

        public Detachments(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private Command Command => app.Client.Rules.command;
        private Content.DetachmentsDef Def => Content.rules.detachments;

        /// <summary>They are called by the letters on their shields. The first one has the number 0.</summary>
        public static string Name(int number) => Texts.Get("detachment", (char)('A' + number));

        private static Pic Shield(int number) => Icons.Of("sign/crest-" + (number + 1));

        /// <summary>The round button that leads here from the foot of a window, as soon as there are any. Closing them brings that window back.</summary>
        public void Way(RectTransform foot, Action back)
        {
            if (Client.Rules.Era(Village) < Def.era) return;
            const float Wide = 58, Words = 116;
            string name = Texts.Get("detachments");
            RectTransform cell = Kit.Size(Kit.Box(foot, "Way"), Words, Wide * Kit.Tall);
            Kit.Pin(Kit.Round(cell, name, () => Open(back), Icons.Of("sign/squads"), Wide, plate: false), 0.5f, 0.5f, 0, 8, Wide, Wide * Kit.Tall);
            Kit.Pin(Kit.OneLine(Kit.Over(cell, name, 15, TextAnchor.LowerCenter)), 0.5f, 0, 0, 0, Words, 22).fontStyle = FontStyle.Bold;
        }

        private void Open(Action back)
        {
            (shown, tapped) = (Village.loadout, null);
            app.Windows.Open(Texts.Get("detachments"), _ => Show(), back);
        }

        private void Show()
        {
            app.Encyclopedia.Explains("detachments");
            RectTransform yard = Client.Rules.Era(Village) >= Concrete ? app.Windows.Field("yard-late") : app.Windows.Field("yard");
            float wide = Mathf.Min(410, (yard.rect.width - (Def.each - 1) * Gap) / Def.each), high = yard.rect.height - StripHigh - RowHigh - Gap;
            if (tapped is (int at, string unit) && unit != Leader && unit != Free && !Troops(at).ContainsKey(unit)) tapped = null; // nobody of it is wanted there any more
            Bag sent = new(); // what the detachments take of the troops there are, the first one before the others
            for (int n = 0; n < Def.each; n++) One(Kit.Pin(Kit.Box(yard, "Detachment"), 0.5f, 1, (n - (Def.each - 1) / 2f) * (wide + Gap), 0, wide, high), n, sent);
            Loadouts(Kit.Pin(Kit.Row(yard, 6, TextAnchor.MiddleRight), 1, 0, 0, StripHigh + 2, 580, RowHigh));
            RectTransform strip = Kit.Fill(Kit.Box(Kit.Pin(Kit.Part(yard, "slot"), 0.5f, 0, 0, 0, yard.rect.width, StripHigh).transform, "Strip"), 16, 13, 16, 13);
            string title = tapped switch
            {
                null => Left(strip, sent),
                (_, Leader) => Leaders(strip, tapped.Value.number),
                (_, Free) => Fresh(strip, tapped.Value.number),
                _ => Few(strip, tapped.Value.number, tapped.Value.what, sent),
            };
            Text says = Kit.OneLine(Kit.Over(Kit.Pin(Kit.Part(yard, "ear"), 0, 0, 18, StripHigh - 5, 330, RowHigh).transform, title, 20, TextAnchor.MiddleCenter));
            says.fontStyle = FontStyle.Bold;
            Kit.Fill(says.rectTransform, 48, 4, 48, 4);
        }

        private int At(int number) => shown * Def.each + number;

        private Village.Detachment Drawn(int number) => Command.Detachment(Village, shown, number) ?? new Village.Detachment();

        private Tally Troops(int number) => Drawn(number).troops;

        private Pic Look(string unit) => Nations.UnitPicture(Village.nation, unit, Village.UnitLevel(unit));

        /// <summary>The level of a Commander or a General, 0 for anybody else.</summary>
        private int Level(string leader) => Village.commanders.TryGetValue(leader, out int level) ? level : Village.generals.TryGetValue(leader, out Village.General g) ? g.level : 0;

        private void Tap(int number, string what)
        {
            tapped = tapped == (number, what) ? null : (number, what); // once more, and it is let go
            app.Windows.Rebuild();
        }

        // ---------------------------------------------------------------- the detachments

        private void One(RectTransform panel, int number, Bag sent)
        {
            Village.Detachment d = Drawn(number);
            (Color field, Color rim) = Colours[number % Colours.Length];
            Kit.Part(panel, "squad").color = field;
            Image stones = Kit.Part(panel, "stones");
            Kit.Fill(stones.rectTransform, 6, 6, 6, 6);
            (stones.type, stones.pixelsPerUnitMultiplier, stones.color) = (Image.Type.Tiled, 0.42f, new Color(rim.r, rim.g, rim.b, 0.11f));
            Kit.Part(panel, "squad-rim").color = rim;
            Kit.Pin(Kit.Whole(panel, Shield(number)), 1, 1, -6, 2, 100, 106);

            int level = Level(d.leader);
            bool led = level > 0;
            RectTransform cell = Kit.Pin(Kit.Box(panel, "Leader"), 0.5f, 1, 0, -18, 112, 142);
            Key front = Place(cell, number, Leader, led ? Icons.Of("unit/" + d.leader) : null, "leader " + (char)('A' + number));
            if (!led) Kit.Fill(Kit.Whole(front.Face, Icons.Of("sign/l-leadership")), 18, 18, 18, 18).GetComponentInChildren<RawImage>().color = new Color(1, 0.93f, 0.35f, 0.4f);
            Text name = Kit.Pin(Kit.OneLine(Kit.Over(panel, led ? Content.Unit(d.leader).name : Texts.Get("detachment.nobody"), 19, TextAnchor.UpperCenter, led ? Kit.Ink : Kit.Dim)), 0.5f, 1, 0, -164, panel.rect.width - 24, 26);
            name.fontStyle = FontStyle.Bold;
            bool stays = led && Village.generals.ContainsKey(d.leader) && !Client.Rules.growth.Riders(Village).Contains(d.leader); // then nobody leads it in a battle
            if (led) Kit.Pin(Kit.OneLine(Kit.Over(panel, stays ? Texts.Get("detachment.stays") : Texts.Get("level", level), 16, TextAnchor.UpperCenter, stays ? Kit.Bad : Kit.Gold)), 0.5f, 1, 0, -189, panel.rect.width - 24, 22);

            float wide = Mathf.Min(92, (panel.rect.width - 24) / Def.kinds - 6);
            int space = 0, most = Command.RoomOf(Village), room = most;
            RectTransform row = Kit.Pin(Kit.Row(panel, 6, TextAnchor.LowerCenter), 0.5f, 0, 0, 42, panel.rect.width - 16, wide * 1.28f);
            foreach (KeyValuePair<string, int> e in d.troops)
            {
                int each = Client.Rules.SpaceOf(Village, e.Key);
                int there = (int)Math.Min(Math.Min(e.Value, Command.Fitting(Village, e.Key, room)), Math.Max(0, Village.InStock(e.Key) - sent.Or(e.Key, 0)));
                sent[e.Key] = sent.Or(e.Key, 0) + there;
                room -= there * each;
                space += e.Value * each;
                Key card = Place(Kit.Size(Kit.Box(row, "Troops"), wide, wide * 1.28f), number, e.Key, Look(e.Key), e.Key + " " + (char)('A' + number));
                Number(card, there < e.Value ? there + "/" + e.Value : e.Value.ToString(), there < e.Value ? Kit.Bad : Kit.Ink);
            }
            for (int i = d.troops.Count; i < Def.kinds; i++)
            {
                cell = Kit.Size(Kit.Box(row, "Free"), wide, wide * 1.28f);
                if (i == d.troops.Count) Kit.Fill(Kit.Whole(Place(cell, number, Free, null, "add " + (char)('A' + number)).Face, Icons.Part("add")), 20, 20, 20, 20);
                else Kit.Panel(cell, Kit.Night, false);
            }
            Text foot = Kit.Pin(Kit.OneLine(Kit.Over(panel, Texts.Get("detachment.space", space, most), 17, TextAnchor.LowerCenter, space > most ? Kit.Bad : Kit.Gold)), 0.5f, 0, 0, 14, panel.rect.width - 24, 24);
            foot.fontStyle = FontStyle.Bold;
        }

        /// <summary>One place of a detachment: a card with whoever has it, or a dark field.</summary>
        private Key Place(RectTransform cell, int number, string what, Pic look, string name)
        {
            if (tapped == (number, what)) Kit.Glow(cell).GetComponent<Image>().fillCenter = look != null; // one can see through a dark field
            Key k = Kit.Button(cell, "", () => Tap(number, what), look == null ? Kit.Night : Kit.Clay, look);
            k.name = "Button " + name;
            return k;
        }

        private static void Number(Key card, string n, Color c)
        {
            Text t = card.Say(n, 22, TextAnchor.LowerRight);
            t.color = c;
            t.fontStyle = FontStyle.Bold;
            Kit.Fill(t.rectTransform, 2, 0, 8, 0);
        }

        // ---------------------------------------------------------------- the row over the strip

        /// <summary>Which loadout is shown. The one with the tick goes along with attacks.</summary>
        private void Loadouts(RectTransform row)
        {
            Kit.Size(Kit.Whole(row, Icons.Of("sign/loadout")), 40, RowHigh);
            for (int i = 0; i < Def.sets; i++)
            {
                int set = i;
                Key k = Kit.Size(Kit.Button(row, Texts.Get("loadout", i + 1), () =>
                {
                    (shown, tapped) = (set, null);
                    app.Windows.Rebuild();
                }, i == shown ? Kit.Plain : Kit.Sand, null, 17), 110, RowHigh);
                if (i == Village.loadout) Kit.Pin(Kit.Part(k.transform, "tick"), 0, 1, -5, 5, 26, 24);
            }
            if (shown == Village.loadout) Kit.Size(Kit.Over(row, Texts.Get("loadout.active"), 15, TextAnchor.MiddleCenter, Kit.Ink), 178, RowHigh);
            else Kit.Size(Kit.Button(row, Texts.Get("loadout.use"), () => app.Try(new PlayerAction { type = "loadout", x = shown }), Kit.Go, null, 17), 178, RowHigh);
        }

        // ---------------------------------------------------------------- the strip below: what it shows, and its title

        /// <summary>Nothing is tapped: whoever marches with the army by itself, first every Commander and General who leads none of them.</summary>
        private string Left(RectTransform strip, Bag sent)
        {
            RectTransform row = null;
            long all = 0;
            foreach (string id in Village.commanders.Keys.Concat(Client.Rules.growth.Riders(Village)).Where(id => !Enumerable.Range(0, Def.each).Any(n => Drawn(n).leader == id)))
            {
                all++;
                Card(row ??= Kit.Strip(strip), Icons.Of("unit/" + id), Level(id).ToString(), Content.Unit(id).name, null);
            }
            foreach (Content.UnitDef u in Content.units.Where(u => u.trainable))
            {
                long left = Village.InStock(u.id) - sent.Or(u.id, 0);
                if (left <= 0) continue;
                all += left;
                Card(row ??= Kit.Strip(strip), Look(u.id), left.ToString(), app.TownWindows.NameOf(u.id), null);
            }
            if (row == null) Say(strip, Texts.Get("detachments.how", Def.kinds, Def.percent));
            return Texts.Get("detachment.rest", all);
        }

        /// <summary>Who can lead it.</summary>
        private string Leaders(RectTransform strip, int number)
        {
            if (Village.commanders.Count + Village.generals.Count == 0) Say(strip, Texts.Get("detachment.appoint.how") + "\n" + Texts.Get("detachment.commanders"));
            else
            {
                RectTransform row = Kit.Strip(strip);
                void Add(string id, Pic look, string number_, string name) => Card(row, look, number_, name, () => app.Try(new PlayerAction { type = "appoint", building = At(number), target = id }, () => tapped = null)).name = "Button appoint " + id;
                foreach (string id in Village.commanders.Keys.Concat(Village.generals.Keys)) Add(id, Icons.Of("unit/" + id), Level(id).ToString(), Content.Unit(id).name);
                if (Drawn(number).leader.Length > 0) Add("", Icons.Of("sign/cancel"), "", Texts.Get("detachment.nobody"));
            }
            return Texts.About(Name(number), Texts.Get("detachment.leader"));
        }

        /// <summary>Every kind of troops on the ground that is not in it yet, first those of which there are some.</summary>
        private string Fresh(RectTransform strip, int number)
        {
            RectTransform row = Kit.Strip(strip);
            foreach (Content.UnitDef u in Content.units.Where(u => u.trainable && u.facility != "airstrip" && Client.Rules.Knows(Village, u) && !Troops(number).ContainsKey(u.id)).OrderBy(u => Village.InStock(u.id) > 0 ? 0 : 1))
            {
                string id = u.id;
                int most = Command.MostOf(Village, At(number), u), have = Village.InStock(id);
                Key k = Card(row, Look(id), have.ToString(), app.TownWindows.NameOf(id), () => Want(number, id, Mathf.Clamp(have, 1, most), () => tapped = (number, id)));
                k.name = "Button choose " + id;
                k.interactable = most > 0;
            }
            return Texts.About(Name(number), Texts.Get("detachment.add"));
        }

        /// <summary>How many of this kind belong to it.</summary>
        private string Few(RectTransform strip, int number, string unit, Bag sent)
        {
            int wanted = Troops(number)[unit], most = Command.MostOf(Village, At(number), Content.Unit(unit)), have = Village.InStock(unit);
            RectTransform row = Kit.Row(strip, 8);
            RectTransform words = TownWindows.Words(row, app.TownWindows.NameOf(unit), Texts.Get("detachment.most", have, most));
            if (sent.Or(unit, 0) < Enumerable.Range(0, Def.each).Sum(n => Troops(n).TryGetValue(unit, out int n2) ? n2 : 0)) Kit.Label(words, Texts.Get("detachment.short"), 16, TextAnchor.MiddleLeft, Kit.Bad);
            foreach (int more in new[] { -5, -1, 1, 5 })
            {
                Key b = Kit.Size(Kit.Button(row, more > 0 ? "+" + more : more.ToString(), () => Want(number, unit, Mathf.Clamp(wanted + more, 1, Math.Max(1, most))), more > 0 ? Kit.Go : Kit.Plain, null, 24), 78, 64);
                b.interactable = more < 0 ? wanted > 1 : wanted < most;
            }
            Kit.Size(Kit.Button(row, Texts.Get("detachment.remove"), () => Want(number, unit, 0), Kit.Warn, null, 19), 150, 64);
            return Texts.About(Name(number), wanted);
        }

        private void Want(int number, string unit, int count, Action then = null) => app.Try(new PlayerAction { type = "detach", building = At(number), target = unit, count = count }, then);

        private static void Say(RectTransform strip, string words) => Kit.Label(strip, words, 18, TextAnchor.MiddleCenter);

        /// <summary>A card of the strip with its name below it. Without something to do it is only looked at.</summary>
        private static Key Card(RectTransform row, Pic look, string number, string name, Action click)
        {
            const float Wide = 92, Card = 70;
            RectTransform cell = Kit.Size(Kit.Box(row, "Card"), Wide, StripHigh - 26);
            Key k = Kit.Pin(Kit.Button(cell, "", click, Kit.Clay, look), 0.5f, 1, 0, 0, Card, Card * 1.2f);
            k.enabled = click != null;
            Number(k, number, Kit.Ink);
            Kit.OneLine(Kit.Unbroken(Kit.Pin(Kit.Label(cell, name, 13, TextAnchor.UpperCenter), 0.5f, 0, 0, 0, Wide, 38), Wide));
            return k;
        }
    }
}
