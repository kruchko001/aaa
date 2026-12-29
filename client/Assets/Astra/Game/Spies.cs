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
    /// The Spy Report on an enemy in a World War: how far each house is in which a town grows, and, one window further, all that this
    /// gives in the war. It comes from the Spy of the ally who stands opposite; what that Spy has not learned to look for stays dark.
    /// </summary>
    internal sealed class SpyWindow
    {
        private const string Overview = "overview", Support = "support";
        /// <summary>So many artifacts or councilors stand in one row.</summary>
        private const int Beside = 7;
        private readonly App app;
        private readonly Scouted seen;
        private string page = Overview;

        public SpyWindow(App app, Scouted seen) => (this.app, this.seen) = (app, seen);

        private Content Content => app.Client.Content;
        private VillageRules Rules => app.Client.Rules;
        private Spied Report => seen.spied;

        public void Open() => app.Windows.Open(Texts.Get("spy.report"), column =>
        {
            app.Windows.Tabs(new[] { Overview, Support }, page, p => Texts.Get("spy." + p), p =>
            {
                page = p;
                app.Windows.Rebuild(false);
            });
            TownWindows.Note(column, Texts.Get("spy.by", Report.by, seen.name), null, 34);
            foreach (string house in page == Overview ? new[] { Growth.LIBRARY, Growth.UNIVERSITY, Museum.HOUSE } : new[] { Council.HOUSE, Growth.MANUFACTORY }) House(column, house);
        });

        private bool Known(string house) => house switch
        {
            Museum.HOUSE => Report.artifacts != null,
            Council.HOUSE => Report.councilors != null,
            Growth.MANUFACTORY => Report.munitions != null,
            _ => Report.learned != null,
        };

        private List<Village.Find> Finds(string house) => house == Museum.HOUSE ? Report.artifacts : house == Council.HOUSE ? Report.councilors : null;

        private void House(RectTransform column, string house)
        {
            Content.BuildingDef def = Content.Building(house);
            int level = Report.houses.Or(house, 0);
            RectTransform row = TownWindows.Shelf(column, Icons.Of(Pictures.Book.Role("building/" + house, seen.nation), Math.Max(1, level), def.size), 122);
            RectTransform words = TownWindows.Words(row, def.Called(level) + (level > 0 ? "   " + Texts.Get("level", level) : ""), "");
            if (!Known(house))
            {
                Kit.Label(words, Texts.Get("spy.dark"), 17, TextAnchor.MiddleLeft, Kit.Bad);
                Kit.Size(Kit.Picture(row, Icons.Of("sign/lock")), 56, 56);
                return;
            }
            if (level == 0)
            {
                Kit.Label(words, Texts.Get("spy.none"), 17, TextAnchor.MiddleLeft, Kit.Dim);
                return;
            }
            (int have, int most) = Progress(house, level);
            RectTransform line = Kit.Size(Kit.Row(words, 10), -1, 24);
            Image back = Kit.Size(Kit.Track(line), 100, 18, 1);
            Kit.Share(Kit.Meter(back.transform, Kit.Gold), have / (float)Math.Max(1, most));
            Kit.Size(Kit.OneLine(Kit.Label(line, Texts.Number(have) + " / " + Texts.Number(most), 16, TextAnchor.MiddleRight)), 120, 22);
            IEnumerable<string> finest = house == Growth.MANUFACTORY ? Pieces.Select(p => p.kind) : Best(Finds(house) ?? new List<Village.Find>()).Select(f => f.kind);
            if (have > 0 && finest.Any())
            {
                RectTransform some = Kit.Size(Kit.Row(words, 6), -1, 44);
                foreach (string f in finest.Take(Beside)) Kit.Size(Kit.Whole(some, Icons.Of("sign/" + f)), 44, 44);
            }
            Kit.Size(Kit.Button(row, Texts.Get("spy.full"), () => Full(def), have > 0 ? Kit.Go : Kit.Plain, null, 18), 168, 62).name = "Button full " + house;
        }

        /// <summary>How much there is in this house, and how much there could be.</summary>
        private (int have, int most) Progress(string house, int level)
        {
            switch (house)
            {
                case Museum.HOUSE:
                    return (Report.artifacts.Count(f => f.wing == Growth.WAR), Rules.museum.ExhibitsIn(Growth.WAR, level));
                case Council.HOUSE:
                    return (Report.councilors.Count, Content.Building(house).At(level).seats);
                case Growth.MANUFACTORY:
                    return (Report.munitions.Count, Content.manufactory.wearers.Count * Manufactory.PLACES);
                default:
                    return (Learned(house).Sum(s => s.level), Content.growth.subjects.Where(s => s.school == house).Sum(s => s.most));
            }
        }

        private IEnumerable<(string id, int level)> Learned(string house) =>
            Report.learned.Where(l => Content.Subject(l.Key)?.school == house).Select(l => (l.Key, l.Value));

        private IEnumerable<Village.Piece> Pieces => Report.munitions.OrderByDescending(p => p.level).ThenBy(p => p.kind);

        private static IEnumerable<Village.Find> Best(IEnumerable<Village.Find> some) => some.OrderByDescending(f => f.mythical).ThenByDescending(f => f.rank).ThenBy(f => f.kind);

        /// <summary>A town that has nothing but what was found out about this house: the rules say what that gives.</summary>
        private Village Only(string house)
        {
            Village v = new();
            if (Finds(house) is { } finds) v.finds.AddRange(finds);
            else if (house == Growth.MANUFACTORY) v.pieces.AddRange(Report.munitions);
            else
                foreach ((string id, int level) in Learned(house)) v.learned[id] = level;
            return v;
        }

        /// <summary>Everything that was found out about one house, and what it gives in a World War.</summary>
        private void Full(Content.BuildingDef def) => app.Windows.Over(def.name, column =>
        {
            TownWindows.Note(column, Texts.Get("spy.by", Report.by, seen.name), null, 34);
            if (def.id == Growth.MANUFACTORY)
                Exhibits.Lay(column, Pieces, Foundry.Broad, Foundry.CardHigh, (row, p) => Foundry.Card(row, Content, p, Content.Unit(p.on) != null ? Nations.UnitPicture(seen.nation, p.on, 1)
                    : Icons.Of(Pictures.Book.Role("building/" + p.on, seen.nation), 1, Content.Building(p.on).size), false, null));
            RectTransform row = null;
            int n = 0;
            foreach (Village.Find f in Best(Finds(def.id) ?? new List<Village.Find>()))
            {
                if (n++ % Beside == 0) row = Kit.Size(Kit.Row(column, 8), -1, 138);
                Image cell = Kit.Size(Kit.Panel(row, Kit.Night, false), 109, 138);
                Kit.Pin(Kit.Whole(cell.transform, Icons.Of("sign/" + f.kind)), 0.5f, 1, 0, -5, 99, 92);
                Kit.Pin(Kit.OneLine(Kit.Label(cell.transform, Content.Find(f.kind)?.name ?? "", 14, TextAnchor.MiddleCenter, Exhibits.Qualities[Math.Max(0, f.rank - 1)])), 0.5f, 0, 0, 3, 103, 36);
            }
            Village only = Only(def.id);
            bool any = false;
            foreach (string side in new[] { "defence", "attack" })
            {
                if (!app.Growth.Any(only, side)) continue;
                any = true;
                TownWindows.Heading(column, Texts.Get("growth." + side));
                app.Growth.Listed(column, only, side, true);
            }
            if (!any) TownWindows.Note(column, Texts.Get("spy.nothing"));
        });
    }
}
