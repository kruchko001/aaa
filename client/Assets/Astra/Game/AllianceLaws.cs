using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The laws of the alliance, and help with waiting times, which is one of their branches.</summary>
    internal sealed partial class AllianceWindows
    {
        private const long DayMs = 86_400_000;
        private static readonly string[] Helped = { Laws.BUILDING, Laws.LIBRARY, Laws.UNIVERSITY };
        private LawBook book;
        /// <summary>The branch on show.</summary>
        private string branch = "";

        private LawState StateOf(string law) => book.laws.Find(l => l.law == law) ?? new LawState { law = law };

        /// <summary>A page of its own, in front of the map of the world. Closed, it brings the laws back.</summary>
        private void Page(string name, Action<RectTransform> content) => app.Windows.Over(Texts.Get(name), column =>
        {
            app.Windows.Hall("chart", "wood");
            if (book == null) Note(column, Texts.Reason("NO_ALLIANCE"), 90); // thrown out while the page was open
            else content(column);
        });

        private void LawTab(RectTransform column)
        {
            if (book == null) Note(column, Texts.Get("wait"), 90);
            else Branches(column);
        }

        // ---------------------------------------------------------------- the branches

        private void Branches(RectTransform column)
        {
            int own = Rules.Best(Village, Laws.PARLIAMENT);
            RectTransform head = TownWindows.Shelf(column, app.TownWindows.Look(Content.Building(Laws.PARLIAMENT), own), 100);
            Text state = TownWindows.Words(head, Texts.Get("laws"), " ", own > 0 ? Kit.Dim : Kit.Bad).GetComponentsInChildren<Text>()[1];
            RectTransform more = Kit.Size(Kit.Column(head, 6, TextAnchor.MiddleRight), 210);
            if (own == 0)
            {
                state.text = Texts.Get("laws.gate");
                Kit.Size(Kit.Button(more, Texts.Get("build"), () => app.TownWindows.Build(Laws.PARLIAMENT), Kit.Go), 210, 56);
            }
            else
            {
                List<int> odds = Rules.laws.Odds(Village, own);
                string chances = Texts.Get("laws.multipliers", string.Join("   ", Enumerable.Range(1, odds.Count - 1).Select(i => "x" + Content.laws.times[i] + " " + Texts.Percent(odds[i]))));
                app.Windows.Live(() => state.text = Texts.Get("laws.today", Rules.laws.Today(Village, Client.Now), Rules.laws.PerDay(), Texts.Time(DayMs - Client.Now % DayMs)) + "\n" + chances);
                Kit.Size(Kit.Button(more, Texts.Get("laws.overview"), () => Page("laws.overview", Overview), Kit.Plain, null, 15), 210, 38);
                Kit.Size(Kit.Button(more, Texts.Get("laws.report"), () => Page("laws.report", Report), Kit.Plain, null, 15), 210, 38);
            }

            Content.LawDef mark = Content.Law(book.mark);
            if (Content.laws.branches.All(b => b.id != branch)) branch = mark?.branch ?? Content.laws.branches[0].id;
            if (mark != null)
            {
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + mark.id), 60);
                Words(row, mark.name, Texts.Get("laws.marked"), Kit.Gold);
                if (mark.branch != branch) Kit.Size(Kit.Button(row, Texts.Get("show"), () => Branch(mark.branch), Kit.Go), 130, 46);
            }
            for (int i = 0; i < Content.laws.branches.Count; i += 4)
            {
                RectTransform row = Kit.Size(Kit.Row(column, 8), -1, 42);
                foreach (Content.NamedDef b in Content.laws.branches.Skip(i).Take(4))
                    Kit.Size(Kit.Button(row, b.name, () => Branch(b.id), b.id == branch ? Kit.Go : Kit.Plain, null, 15), 197, 42);
            }
            BranchTitle(column, branch);
            foreach (Content.LawDef law in Content.laws.laws.Where(l => l.branch == branch)) Law(column, law, own > 0);
        }

        private void Branch(string to)
        {
            branch = to;
            app.Windows.Rebuild();
        }

        private void BranchTitle(RectTransform column, string of)
        {
            List<Content.LawDef> all = Content.laws.laws.Where(l => l.branch == of).ToList();
            TownWindows.Heading(column, Content.laws.branches.Find(b => b.id == of).name + "   " + Texts.Get("laws.levels", all.Sum(l => StateOf(l.id).level), all.Count * Content.laws.most));
        }

        private void Law(RectTransform column, Content.LawDef law, bool member)
        {
            LawState s = StateOf(law.id);
            bool full = s.level >= Content.laws.most;
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + law.id), 118);
            RectTransform words = Words(row, law.name + "   " + s.level + " / " + Content.laws.most, Texts.Law(Content, law, s.level), law.id == book.mark ? Kit.Gold : Kit.Ink);
            List<string> before = law.after.Where(l => StateOf(l).level < Content.laws.nextAt).Select(l => Content.Law(l).name).ToList();
            if (full) Kit.Label(words, Texts.Get("building.highest"), 15, TextAnchor.MiddleLeft, Kit.Gold);
            else if (before.Count > 0) Kit.Label(words, Texts.Get("laws.after", string.Join(", ", before), Content.laws.nextAt), 15, TextAnchor.MiddleLeft, Kit.Bad);
            else
            {
                int asks = Rules.laws.PointsFor(law, s.level + 1);
                RectTransform line = Kit.Size(Kit.Row(words, 10), -1, 24);
                Image back = Kit.Size(Kit.Track(line), 150, 18);
                Kit.Share(Kit.Meter(back.transform, Kit.Gold), s.points / (float)asks);
                Kit.Size(Kit.Label(line, Texts.Number(s.points) + " / " + Texts.Number(asks), 15, TextAnchor.MiddleLeft, Kit.Dim), 180, 24);
            }
            if (Needs(CoLeader) && !full)
            {
                Button mark = Kit.Size(Kit.Button(row, "", () => Do("highlight", new AllianceRequest { name = law.id }, "tap", law.id == book.mark ? null : Texts.Get("laws.marking", law.name)),
                    law.id == book.mark ? Kit.Go : Kit.Plain, Icons.Of("sign/star")), 50, 50);
                mark.name = "Button mark " + law.id;
            }
            if (!member || full || before.Count > 0) return;
            RectTransform pay = Kit.Size(Kit.Column(row, 2, TextAnchor.MiddleRight), 176);
            if (Rules.laws.Today(Village, Client.Now) >= Rules.laws.PerDay())
            {
                Kit.Label(pay, Texts.Get("laws.tomorrow"), 16, TextAnchor.MiddleRight, Kit.Dim);
                return;
            }
            bool crowns = Rules.laws.Today(Village, Client.Now) >= Content.laws.shares.Count;
            List<string> ways = law.pays.Length > 0 || crowns ? new List<string> { law.pays } : Content.resources.Select(r => r.id).ToList();
            foreach (string with in ways)
            {
                Bag price = Rules.laws.Price(Village, law, with, Client.Now);
                if (price == null) continue; // oil, before anybody knows what it is
                app.TownWindows.Buy(pay, Texts.Get("laws.contribute"), price, () => Contribute(law, with, price), 176, ways.Count > 1 ? 44 : 62, 0, ways.Count == 1);
            }
        }

        /// <summary>The last contributions of a day cost Crowns, so they are asked for. Before that Crowns make up for what is missing, if the player says yes to it.</summary>
        private void Contribute(Content.LawDef law, string with, Bag shown)
        {
            Bag price = Rules.laws.Price(Village, law, with, Client.Now);
            if (price == null || price.ContainsKey(Goods.CROWNS) != shown.ContainsKey(Goods.CROWNS)) app.Windows.Rebuild(); // a new day has begun since this was shown, or another phone was faster
            else if (price.TryGetValue(Goods.CROWNS, out long crowns)) app.Windows.Ask(law.name, Texts.Get("laws.crowns", crowns), Texts.Get("laws.contribute"), () => Pay(law, with, 0), () => Open("laws"));
            else app.Haste.Afford(price, agreed => Pay(law, with, agreed), true);
        }

        private void Pay(Content.LawDef law, string with, long agreed) => app.Run(async () =>
        {
            int before = StateOf(law.id).level;
            await Client.AllianceDo("law", new AllianceRequest { name = law.id, unit = with, crowns = agreed });
            await Afterwards(async () => book = await Client.LoadLaws());
            int times = Village.lawTimes;
            App.Sound.Play(times > 1 ? "claim" : "law");
            app.Overlay.Notice(times > 1 ? Texts.Get("laws.lucky", times, Texts.Number(Village.lawPoints)) : Texts.Count(Village.lawPoints, "laws.points", Village.lawPoints));
            if (StateOf(law.id).level > before) app.Overlay.Notice(Texts.Get("laws.passed", law.name, StateOf(law.id).level));
            Refresh();
        });

        // ---------------------------------------------------------------- overview and report

        /// <summary>Everything the laws give now, branch by branch.</summary>
        private void Overview(RectTransform column)
        {
            Note(column, Texts.Get("laws.levels", book.laws.Sum(l => l.level), Content.laws.laws.Count * Content.laws.most), 30);
            foreach (Content.NamedDef b in Content.laws.branches)
            {
                List<Content.LawDef> passed = Content.laws.laws.Where(l => l.branch == b.id && StateOf(l.id).level > 0).ToList();
                if (passed.Count == 0) continue;
                BranchTitle(column, b.id);
                foreach (Content.LawDef law in passed)
                {
                    RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + law.id), 60);
                    Words(row, law.name + "   " + StateOf(law.id).level, Texts.Get("laws.bonus", Given(law)));
                }
            }
            if (book.laws.All(l => l.level == 0)) Note(column, Texts.Get("laws.nothing"), 70);
        }

        /// <summary>What a law gives at the level it has. Some of it comes only with a later one.</summary>
        private string Given(Content.LawDef law) =>
            string.Join(", ", law.gives.Select(g => (g.kind, n: g.levels[StateOf(law.id).level - 1])).Where(g => g.n != 0).Select(g => Texts.Gives(Content, g.kind, g.n)));

        private void Report(RectTransform column)
        {
            Note(column, Texts.Get("laws.report.how"), 30);
            foreach ((string day, List<LawGiver> givers) in new[] { ("laws.report.today", book.today), ("laws.report.yesterday", book.yesterday) })
            {
                TownWindows.Heading(column, Texts.Get(day));
                List<IGrouping<string, LawGiver>> people = givers.GroupBy(g => g.name).OrderByDescending(g => g.Sum(x => x.points)).ToList();
                if (people.Count == 0) Note(column, Texts.Get("laws.report.none"), 44);
                foreach (IGrouping<string, LawGiver> p in people)
                {
                    RectTransform row = Shelf(column, 68, p == people[0] ? Kit.Plain : null);
                    Words(row, p.Key + (p == people[0] ? "   " + Texts.Get("laws.report.top") : ""),
                        string.Join(", ", p.OrderByDescending(x => x.points).Take(4).Select(x => (Content.Law(x.law)?.name ?? x.law) + " x" + x.times)), p == people[0] ? Kit.Gold : Kit.Ink);
                    int points = p.Sum(x => x.points);
                    Kit.Size(Kit.Label(row, Texts.Count(points, "laws.points", points), 17, TextAnchor.MiddleRight), 220, 44);
                }
            }
        }

        // ---------------------------------------------------------------- help with waiting times

        private void HelpTab(RectTransform column)
        {
            bool member = Rules.Standing(Village, Laws.PARLIAMENT);
            List<Help> others = hall.helps.Where(h => !h.mine).ToList(), open = others.Where(h => !h.given).ToList();
            RectTransform head = TownWindows.Shelf(column, Icons.Of("sign/help"), 70);
            TownWindows.Words(head, Texts.Get("help"), Texts.Get(member ? "help.how" : "help.gate"), member ? Kit.Dim : Kit.Bad);
            if (!member) Kit.Size(Kit.Button(head, Texts.Get("build"), () => app.TownWindows.Build(Laws.PARLIAMENT), Kit.Go), 130, 54);
            else if (open.Count > 1) Kit.Size(Kit.Button(head, Texts.Get("help.all"), () => app.Run(async () =>
            {
                foreach (Help h in open)
                {
                    try { await Client.AllianceDo("help", new AllianceRequest { target = h.id }); }
                    catch (RequestFailed e) when (e.code == "NOTHING_THERE" || e.code == "ALREADY_DONE") { } // that one is done already, the others still wait
                }
                App.Sound.Play("help");
                await Afterwards(Load);
                Refresh();
            }), Kit.Go), 130, 54);

            foreach (Help h in others)
            {
                RectTransform row = TownWindows.Shelf(column, WorkPicture(h.kind, h.what, h.level), 70);
                Text left = Words(row, h.name + "   " + WorkName(h.kind, h.what, h.level), " ").GetComponentsInChildren<Text>()[1];
                app.Windows.Live(() => left.text = Texts.Count(h.helpers, "help.offer", h.minutes, h.helpers, Texts.Time(h.until - Client.Now)));
                Button go = Kit.Size(Kit.Button(row, Texts.Get(h.given ? "help.done" : "help.give"), () =>
                    Do("help", new AllianceRequest { target = h.id }, "help", Texts.Get("help.given", h.name, h.minutes)), Kit.Go), 130, 52);
                go.interactable = member && !h.given;
            }
            if (others.Count == 0) Note(column, Texts.Get("help.none"), 54);

            TownWindows.Heading(column, Texts.Get("help.mine"));
            bool any = false;
            void Work(string kind, int building, string what, int level, long from, long to, bool helped = true)
            {
                any = true;
                Help asked = hall.helps.Find(h => h.mine && h.kind == kind && h.what == what && h.level == level);
                RectTransform row = TownWindows.Shelf(column, WorkPicture(kind, what, level), 78);
                RectTransform words = Words(row, WorkName(kind, what, level), asked == null ? "" : Texts.Count(asked.helpers, "help.waiting", asked.helpers, asked.minutes));
                app.TownWindows.Countdown(words, from, to);
                if (helped) HelpButton(row, kind, building);
            }
            foreach (Village.Building b in Village.buildings.Where(b => b.job != null)) Work(Laws.BUILDING, b.id, b.type, b.level + 1, b.job.startedAt, b.job.endsAt);
            foreach (string house in Helped.Skip(1))
                foreach (string place in new[] { house, house + Haste.SECOND })
                    if (Village.lessons.TryGetValue(place, out Village.Lesson l))
                        Work(house, 0, l.subject, Village.learned.Or(l.subject, 0) + 1, l.startedAt, l.endsAt, l == Rules.laws.Lesson(Village, house)); // of two, help is for the first
            if (!any) Note(column, Texts.Get("help.idle"), 44);

            TownWindows.Heading(column, Content.laws.branches.Find(b => b.id == "speedups").name);
            foreach (string kind in Helped)
            {
                Content.LawDef law = Content.laws.laws.Find(l => l.gives.Any(g => g.kind == "help:" + kind));
                int level = Rules.laws.HelpLevel(Village, kind);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + law.id), 60);
                Words(row, law.name + (level == 0 ? "" : "   " + Texts.Get("level", level)),
                    level == 0 ? Texts.Get("help.law") : Texts.Get("help.level", Content.help.helpers[level - 1], Content.help.minutes[level - 1], Content.help.waitHours[level - 1]), level == 0 ? Kit.Dim : Kit.Ink);
                if (level == 0) Kit.Size(Kit.Button(row, Texts.Get("show"), () =>
                {
                    branch = law.branch;
                    Turn("laws");
                    app.Windows.Rebuild(false);
                }), 130, 46);
            }
        }

        private string WorkName(string kind, string what, int level) =>
            (kind == Laws.BUILDING ? Content.Building(what)?.name : Content.Subject(what) is { } s ? app.Schools.Name(s, level) : what) + "   " + Texts.Get("level", level);

        private Pic WorkPicture(string kind, string what, int level) => kind == Laws.BUILDING && Content.Building(what) is Content.BuildingDef d ? app.TownWindows.Look(d, level) : Icons.Of("building/" + kind, 5, 3);

        /// <summary>A button beside running work with which allies are asked to shorten it. Nothing is there while no law allows it.</summary>
        internal void HelpButton(RectTransform row, string kind, int building)
        {
            string gate = Client.Membership == null ? VillageRules.LAW_REQUIRED : Rules.laws.HelpGate(Village, kind, building, Client.Now);
            if (gate != VillageRules.OK && gate != VillageRules.NOT_DONE) return;
            Button ask = Kit.Size(Kit.Button(row, Texts.Get("help.ask"), () =>
                Do("askHelp", new AllianceRequest { unit = kind, target = building }, "horn", Texts.Get("help.asked")), Kit.Go, null, 16), 130, 54);
            Text words = Kit.OneLine(ask.GetComponentInChildren<Text>()); // two lines here, but no third one in any language
            app.Windows.Live(() =>
            {
                long again = Rules.laws.HelpAgain(Village, kind, Client.Now);
                ask.interactable = again == 0;
                words.text = again == 0 ? Texts.Get("help.ask") : Texts.Get("help.again", Texts.Time(again - Client.Now));
            });
        }
    }
}
