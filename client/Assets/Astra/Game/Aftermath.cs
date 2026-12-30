using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>What a battle has come to: its stars, what was taken, what that adds, and who is missing. It lies over the darkened field, or over the town.</summary>
    internal sealed class Aftermath
    {
        private const float Side = 24, Medal = 100, Apart = 117;
        private readonly App app;
        /// <summary>The troops that are shown: everybody who came along, or those who do not come back.</summary>
        private bool brought;

        public Aftermath(App app) => this.app = app;

        private Content Content => app.Client.Content;

        public void Open(Outcome o, string opponent, BattleRecord record, long battleId, string kind, bool cutOff = false, bool differs = false, bool late = false, bool whole = false)
        {
            app.Told(battleId);
            BattleResult r = o.result;
            bool spared = kind is App.Strike or App.Friendly; // nobody gets lost in these
            brought = spared;
            app.Windows.Open(BattleWindows.Title(Content, r.stars), _ =>
            {
                app.Windows.Theme = r.stars > 0 ? "music-win" : "music-lose";
                RectTransform all = app.Windows.Veil();
                Upper(Field(all, 0, 206), o, opponent, kind);
                Middle(Field(all, 212, 254), o, kind);
                Troops(all, r, record, spared);
                string says = cutOff ? whole ? "result.whole" : "result.cutOff" : differs ? late ? "result.late" : "result.differs" : kind == App.Strike ? "result.strike" : kind == App.Friendly ? "result.friendly" : r.defencesDown ? "" : "result.hint";
                if (says.Length > 0) Kit.Pin(Kit.OneLine(Kit.Over(all, Texts.Get(says), 17, TextAnchor.MiddleCenter)), 0.5f, 0, 0, 78, 900, 26);
                RectTransform foot = Kit.Pin(Kit.Row(all, 18, TextAnchor.MiddleCenter), 0.5f, 0, 0, 8, 930, 68);
                Key share = Kit.Size(Kit.Button(foot, Texts.Get("replay.share"), () => app.Reports.Share(battleId), Kit.Plain, null, 24), 280, 68);
                share.interactable = app.Client.Membership != null;
                Kit.Size(Kit.Button(foot, Texts.Get("replay"), () => app.WatchReplay(battleId, () => app.Reopen(kind)), Kit.Plain, null, 24), 280, 68);
                Kit.Size(Kit.Button(foot, Texts.Get(cutOff ? "ok" : "home"), app.Windows.Close, Kit.Go, null, 24), 280, 68);
            }, () => app.Return(kind));
        }

        /// <summary>A dark field across the screen.</summary>
        private static RectTransform Field(RectTransform all, float down, float high)
        {
            RectTransform r = Kit.Part(all, "veil").rectTransform;
            (r.anchorMin, r.anchorMax) = (new Vector2(0, 1), Vector2.one);
            (r.offsetMin, r.offsetMax) = (new Vector2(6, -down - high), new Vector2(-6, -down));
            return r;
        }

        /// <summary>How it ended, the stars, and on both sides what can be said in a number.</summary>
        private void Upper(RectTransform field, Outcome o, string opponent, string kind)
        {
            BattleResult r = o.result;
            Text title = Kit.Pin(Kit.OneLine(Kit.Over(field, BattleWindows.Title(Content, r.stars).ToUpper(), 42, TextAnchor.MiddleCenter, Kit.Gold)), 0.5f, 1, 0, -4, 560, 56);
            title.fontStyle = FontStyle.BoldAndItalic;
            List<(Pic picture, string name, bool won)> medals = Medals.Of(Content, r);
            for (int i = 0; i < medals.Count; i++)
            {
                RectTransform place = Kit.Pin(Kit.Box(field, "Medal"), 0.5f, 1, (i - (medals.Count - 1) / 2f) * Apart, -60, Apart, 142);
                Kit.Pin(Kit.Whole(place, medals[i].won ? medals[i].picture : Icons.Of("sign/star-slot")), 0.5f, 1, 0, 0, Medal, Medal);
                if (medals[i].won) Kit.Unbroken(Kit.Pin(Kit.Over(place, medals[i].name, 15, TextAnchor.UpperCenter, Kit.Dim), 0.5f, 0, 0, 2, Apart - 6, 38), Apart - 6);
            }
            RectTransform left = Kit.Pin(Kit.Column(field, 0), 0, 1, Side, -10, 230, 150), right = Kit.Pin(Kit.Column(field, 2, TextAnchor.UpperRight), 1, 1, -Side, -10, 230, 170);
            Kit.Size(Kit.OneLine(Kit.Over(left, opponent, 20, TextAnchor.MiddleLeft)), 230, 28).fontStyle = FontStyle.Bold;
            Kit.Size(Kit.Over(left, Texts.Get("result.damage"), 17, TextAnchor.MiddleLeft, Kit.Dim), 230, 24).fontStyle = FontStyle.Italic;
            Kit.Size(Kit.Over(left, Texts.Percent(r.percent), 32, TextAnchor.MiddleLeft, Kit.Gold), 230, 40).fontStyle = FontStyle.Bold;
            void Number(string key, string n)
            {
                RectTransform line = Kit.Size(Kit.Row(right, 8, TextAnchor.MiddleRight), 230, 30);
                Kit.Over(line, Texts.Get(key), 17, TextAnchor.MiddleRight, Kit.Dim).fontStyle = FontStyle.Italic;
                Kit.Over(line, n, 22, TextAnchor.MiddleRight, Kit.Gold).fontStyle = FontStyle.Bold;
            }
            if (kind == App.Strike) Number("result.strikeStars", BattleWindows.Signed(r.stars));
            if (o.ratingChange != 0) Number("result.rating", BattleWindows.Signed(o.ratingChange));
            if (o.triumph != 0) Number("result.triumph", BattleWindows.Signed(o.triumph));
            if (o.goals > 0) Number("result.goals", o.goals.ToString());
        }

        /// <summary>What the league, the nation, the alliance and a first star add; what was taken; and the trade goods among it.</summary>
        private void Middle(RectTransform field, Outcome o, string kind)
        {
            RectTransform List(float at, string key)
            {
                const float Wide = 300;
                TextAnchor to = at == 0 ? TextAnchor.UpperLeft : at == 1 ? TextAnchor.UpperRight : TextAnchor.UpperCenter;
                RectTransform c = Kit.Pin(Kit.Column(field, 3, to), at, 1, (1 - 2 * at) * Side, -8, Wide, 240);
                Text head = Kit.OneLine(Kit.Over(c, Texts.Get(key), 23, TextAnchor.MiddleCenter, Kit.Gold));
                head.fontStyle = FontStyle.BoldAndItalic;
                float wide = Mathf.Min(Wide, head.preferredWidth + 4);
                Kit.Size(head, wide, 30);
                Kit.Size(Kit.Panel(c, Kit.Dim, false), wide, 2);
                return c;
            }
            void Some(RectTransform list, IEnumerable<(string id, long n)> what, string sign, float size)
            {
                bool none = true;
                TextAnchor to = list.GetComponent<VerticalLayoutGroup>().childAlignment, side = to == TextAnchor.UpperLeft ? TextAnchor.MiddleLeft : to == TextAnchor.UpperRight ? TextAnchor.MiddleRight : TextAnchor.MiddleCenter;
                foreach ((string id, long n) in what)
                {
                    none = false;
                    bool lost = id.StartsWith(Goods.LOST);
                    RectTransform line = Kit.Size(Kit.Row(list, 6, side), 300, size + 4);
                    Kit.Size(Kit.Whole(line, Loot.Picture(Content, lost ? id.Substring(Goods.LOST.Length) : id)), size, size);
                    Text t = Kit.Over(line, lost ? Texts.Get("result.full", Texts.Number(n)) : sign + Texts.Number(n), Mathf.RoundToInt(size * 0.7f), TextAnchor.MiddleLeft, lost ? Kit.Bad : sign.Length > 0 ? Kit.Good : Kit.Ink);
                    t.fontStyle = FontStyle.Bold;
                    t.horizontalOverflow = HorizontalWrapMode.Overflow;
                }
                if (none) Kit.Size(Kit.Over(list, Texts.Get("result.none"), 18, side), 300, 28);
            }
            bool Good(string id) => id == Loot.Goods || Content.Currency(id) is { good: true };
            List<(string id, long n)> more = Loot.Of(Content, o.bonus).Where(x => !Good(x.id)).Concat(Loot.Of(Content, o.firstClear)).GroupBy(x => x.id).Select(g => (g.Key, g.Sum(x => x.n))).ToList(),
                taken = Loot.Of(Content, o.banked).Concat(Loot.Of(Content, o.warLoot)).ToList();
            Some(List(0, "result.bonus"), more, "+", more.Count > 6 ? 24 : 30);
            Some(List(0.5f, "result.loot"), taken.Where(x => !Good(x.id)), "", 38);
            IEnumerable<(string id, long n)> goods = taken.Concat(Loot.Of(Content, o.bonus)).Where(x => Good(x.id)).GroupBy(x => x.id).Select(g => (g.Key, g.Sum(x => x.n))),
                full = (o.bonus ?? new Bag()).Where(e => e.Key.StartsWith(Goods.LOST)).Select(e => (e.Key, e.Value)); // there was no room for these
            Some(List(1, "result.goods"), goods.Concat(full), "", 34);
        }

        /// <summary>Who came along and who is missing now. Troops of a Detachment and troops of the army are two entries, but one kind to the player.</summary>
        private void Troops(RectTransform all, BattleResult r, BattleRecord record, bool spared)
        {
            const float Wide = 420, High = 48;
            RectTransform bar = Kit.Pin(Kit.Part(all, "switch"), 0.5f, 1, 0, -472, Wide, High).rectTransform;
            bar.GetComponent<Image>().pixelsPerUnitMultiplier = 1.6f;
            foreach (bool which in spared ? new[] { true } : new[] { false, true })
            {
                RectTransform half = Kit.Fill(Kit.Box(bar, "Half"), 5, 8, 5, 5);
                (half.anchorMin, half.anchorMax) = spared ? (Vector2.zero, Vector2.one) : (new Vector2(which ? 0.5f : 0, 0), new Vector2(which ? 1 : 0.5f, 1));
                if (which == brought) Kit.Part(half, "switch-on").pixelsPerUnitMultiplier = 2;
                Key k = Kit.Button(half, Texts.Get(which ? "result.brought" : "result.lostTroops"), () =>
                {
                    brought = which;
                    app.Windows.Rebuild();
                }, Kit.Bare, null, 20);
                Text t = k.GetComponentInChildren<Text>();
                t.fontStyle = FontStyle.BoldAndItalic;
                Kit.Rim(t);
                Kit.Suit(k, (spared ? Wide : Wide / 2) - 10, High * 0.6f); // in one line
            }
            List<(Pic look, int n)> who = Enumerable.Range(0, record.army.Count).Select(i => (u: record.unitStats[record.army[i].stat], of: Nations.Worn(record, record.army[i]), n: brought ? record.army[i].count : record.unitStats[record.army[i].stat].general ? r.leaders[i] == 0 ? 1 : 0 : record.army[i].count - r.returning[i]))
                .Where(x => x.n > 0).GroupBy(x => Nations.UnitName(Content, x.of, x.u.type, x.u.level))
                .Select(g => (Nations.UnitPicture(g.First().of, g.First().u.type, g.First().u.level), g.Sum(x => x.n))).ToList();
            RectTransform row = Kit.Pin(Kit.Row(all, 4, TextAnchor.MiddleCenter), 0.5f, 1, 0, -524, 930, 92);
            if (who.Count == 0) Kit.Over(row, Texts.Get("result.none"), 18, TextAnchor.MiddleCenter);
            float wide = Mathf.Min(78, 930f / Mathf.Max(1, who.Count) - 4);
            foreach ((Pic look, int n) in who) Kind(row, look, n, wide);
        }

        /// <summary>So many of one kind.</summary>
        internal static void Kind(Transform row, Pic look, int n, float wide)
        {
            RectTransform cell = Kit.Size(Kit.Box(row, "Troops"), wide, 92);
            Kit.Fill(Kit.Whole(cell, look), 0, 16, 0, 0);
            Kit.Fill(Kit.OneLine(Kit.Over(cell, n.ToString(), 21, TextAnchor.LowerCenter)).rectTransform, 0, 0, 0, 62).GetComponent<Text>().fontStyle = FontStyle.Bold;
        }
    }
}
