using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>What there is to do: nine goals that begin anew every day, the quests that lead through the ages, and what counts a whole life long.</summary>
    internal sealed class QuestWindows
    {
        private const string Today = "daily", Ages = "ages", Life = "life";
        private const float Cell = 88, Gap = 6;
        /// <summary>How wide the chest is that stands beside the goals of the day.</summary>
        private const float Beside = 236;
        private static readonly string[] Tens = { "", "X", "XX" }, Ones = { "", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX" };
        private readonly App app;
        private string tab = Today;
        /// <summary>The age whose quests are shown, and the strip to choose it from.</summary>
        private int chosen;
        private RectTransform strip;
        /// <summary>The goals that had been paid when the town was last looked at, with their day and age.</summary>
        private HashSet<string> paid;
        private long day;
        private int age;
        /// <summary>The achievements with a tier to claim when the town was last looked at.</summary>
        private HashSet<string> reached;

        public QuestWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;

        // ---------------------------------------------------------------- the quests

        /// <summary>The next step for a new player, null when the guide is done.</summary>
        public Content.QuestDef Guide() => Content.quests.FirstOrDefault(g => g.guide && !Village.claimed.Contains(g.id));

        public bool Reached(Content.QuestDef g) => Rules.agenda.Reached(Village, g);

        /// <summary>What there is to do, in one line.</summary>
        public static string Text(Content.QuestDef g) => Texts.Fill(g.text, g.of, g.target, g.level);

        /// <summary>How far it is, like "3 / 5"; nothing for what is either done or not.</summary>
        public string Progress(Content.QuestDef g)
        {
            long target = Rules.agenda.Target(g);
            return target == 1 ? "" : Texts.Number(Math.Min(target, Rules.agenda.Progress(Village, g))) + " / " + Texts.Number(target);
        }

        /// <summary>How much can be claimed.</summary>
        public int Waiting() => Rules.agenda.Waiting(Village, 0) + Rules.achievements.Waiting(Village) + (Rules.daily.ChestReady(Village) ? 1 : 0);

        private static Bag Pays(Content.QuestDef g)
        {
            Bag all = new Bag().With(g.reward);
            foreach (KeyValuePair<string, int> e in g.items) all.Plus(e.Key, e.Value);
            return all;
        }

        public void Claim(Content.QuestDef g)
        {
            string full = g.main ? "" : Full(g);
            PlayerAction claim = new() { type = "claim", target = g.id };
            if (full.Length > 0) app.Overlay.Notice(full, true);
            else if (g.guide) Claim(claim);
            else app.Mind(new[] { new Content.RewardDef { loot = g.reward } }, () => Claim(claim));
        }

        /// <summary>Why the reward has to wait: it is more than the stores can hold at all, or more than there is room for now. Nothing if there is room.</summary>
        private string Full(Content.QuestDef g)
        {
            List<string> small = g.reward.Where(e => e.Value > Rules.Storage(Village, e.Key)).Select(e => Content.buildings.Find(b => b.At(1).stores.Or(e.Key, 0) > 0)?.name).Where(n => n != null).ToList();
            return small.Count > 0 ? Texts.Get("quests.small", string.Join(", ", small)) : g.reward.Any(e => Village.Amount(e.Key) + e.Value > Rules.Storage(Village, e.Key)) ? Texts.Get("quests.full") : "";
        }

        /// <summary>Claims one quest or many, and says what came in and what lies in the inventory now. Main quests go on with what there is room for; every other reward waits.</summary>
        private void Claim(PlayerAction a)
        {
            HashSet<string> before = new(Village.claimed);
            Bag over = a.type == "claim" ? Rules.goods.Spills(Village, Pays(Content.Quest(a.target))) : new Bag();
            if (!app.Try(a)) return;
            Bag all = new(), kept = new();
            foreach (Content.QuestDef g in Content.quests.Where(g => Village.claimed.Contains(g.id) && !before.Contains(g.id)))
                foreach (KeyValuePair<string, long> e in Pays(g)) (g.items.ContainsKey(e.Key) ? kept : all).Plus(e.Key, e.Value);
            foreach (KeyValuePair<string, long> e in over) all.Plus(e.Key, -e.Value);
            App.Sound.Play("claim");
            if (all.Count > 0) app.Overlay.Notice(Texts.Get("quest.claimed", Texts.Amounts(Content, all)));
            if (kept.Count > 0) app.Overlay.Notice(Texts.Get("quest.kept", Texts.Amounts(Content, kept)));
            if (over.Count > 0) app.Overlay.Notice(Texts.Get("received.over", Texts.Amounts(Content, over)), true);
        }

        public void Open()
        {
            Village v = Village;
            int era = Rules.Era(v);
            tab = Rules.daily.ChestReady(v) ? Today : Rules.agenda.Waiting(v, 0) > 0 ? Ages : Rules.achievements.Waiting(v) > 0 ? Life
                : Rules.daily.Goals(v.goalEra).Count == 0 ? Ages : Today;
            // the age where something can be claimed, otherwise the one the town is in
            chosen = Rules.agenda.Waiting(v, era) > 0 ? era : Enumerable.Range(1, era).FirstOrDefault(e => Rules.agenda.Waiting(v, e) > 0);
            if (chosen == 0) chosen = era;
            app.Windows.Open(Texts.Get("quests"), column =>
            {
                app.Windows.Hall("desk", "wood");
                app.Windows.Tabs(new[] { Today, Ages, Life }, tab, t => Texts.Get("quests.tab." + t), t =>
                {
                    tab = t;
                    app.Windows.Rebuild(false);
                });
                if (tab == Today) Goals(column);
                else if (tab == Ages) Quests(column);
                else Deeds(column);
            });
        }

        /// <summary>One age at a time: who tells about it, the main quest that is open, and all side quests that are.</summary>
        private void Quests(RectTransform column)
        {
            Village v = Village;
            Agenda agenda = Rules.agenda;
            Choice(column);
            if (chosen > Rules.Era(v))
            {
                TownWindows.Note(column, app.TownWindows.NeedsEra(chosen), Kit.Bad, 80, TextAnchor.MiddleCenter);
                return;
            }
            List<Content.QuestDef> open = Content.quests.Where(g => g.era == chosen && agenda.Open(v, g)).ToList();
            Content.QuestDef main = open.FirstOrDefault(g => g.main);
            Speech(column, main);
            Head(column, true);
            if (main != null) Quest(column, main);
            List<Content.QuestDef> sides = open.Where(g => !g.main).OrderBy(g => Reached(g) ? 0 : 1).ToList();
            RectTransform head = Head(column, false);
            if (sides.Any(Reached))
                Kit.Size(Kit.Button(head, Texts.Get("quests.sides.claim"), () => Claim(new PlayerAction { type = "claimSides", x = chosen }), Kit.Go), 190, 42).name = "Button claim sides";
            foreach (Content.QuestDef g in sides) Quest(column, g);
            if (main == null && sides.Count == 0) TownWindows.Note(column, Texts.Get("quests.none"), Kit.Ink, 60, TextAnchor.MiddleCenter);
        }

        /// <summary>All ages side by side: how many quests can be claimed in each, and which are complete.</summary>
        private void Choice(RectTransform column)
        {
            Village v = Village;
            int now = Rules.Era(v), last = Content.eras.Count;
            float at = strip != null ? strip.anchoredPosition.x : -Mathf.Clamp((chosen - 0.5f) * (Cell + Gap) - 406, 0, last * (Cell + Gap) - Gap - 812);
            strip = Kit.Strip(Kit.Size(Kit.Box(column, "Ages"), -1, 86), Gap);
            Content.BuildingDef center = Content.Building("towncenter");
            for (int era = 1; era <= last; era++)
            {
                int mine = era, waits = Rules.agenda.Waiting(v, era);
                Key cell = Kit.Size(Kit.Button(strip, "", () =>
                {
                    chosen = mine;
                    app.Windows.Rebuild(false);
                }, Kit.Shelf), Cell, 82);
                if (era == chosen) Kit.Chosen(cell);
                cell.name = "Button age " + era;
                RectTransform look = Kit.Pin(Kit.Whole(cell.transform, app.TownWindows.Look(center, era)), 0.5f, 1, 0, -4, 64, 56);
                foreach (RawImage part in look.GetComponentsInChildren<RawImage>().Where(_ => mine > now)) part.color = new Color(0.3f, 0.33f, 0.42f);
                Kit.Pin(Kit.Label(cell.transform, era.ToString(), 16, TextAnchor.MiddleCenter, era > now ? Kit.Dim : Kit.Ink), 0.5f, 0, 0, 2, 60, 20);
                bool complete = Rules.agenda.Done(v, era, true) == Rules.agenda.All(era, true) && Rules.agenda.Done(v, era, false) == Rules.agenda.All(era, false);
                if (complete) Kit.Pin(Kit.Picture(cell.transform, Icons.Of("sign/check")), 1, 1, -3, -3, 26, 26);
                if (waits == 0) continue;
                Kit.Badge(cell.transform, waits.ToString(), over: 0);
            }
            strip.anchoredPosition = new Vector2(at, 0);
        }

        /// <summary>What the councilor of this age has to say: at the beginning, about each main quest, and at the end.</summary>
        private void Speech(RectTransform column, Content.QuestDef main)
        {
            Content.ChapterDef chapter = Content.Chapter(chosen);
            if (chapter == null) return;
            string says = main == null ? chapter.parts : Rules.agenda.Done(Village, chosen, true) == 0 ? chapter.greets + "\n" + main.says : main.says;
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + chapter.councilor), 108);
            RectTransform words = Kit.Size(Kit.Column(row, 4, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, Content.Find(chapter.councilor).name, 17, TextAnchor.MiddleLeft, Kit.Gold);
            Kit.Label(words, says, 17);
        }

        /// <summary>"Main Quests   3 / 9", or that they are complete. Returns the line: there is room for more.</summary>
        private RectTransform Head(RectTransform column, bool main)
        {
            int done = Rules.agenda.Done(Village, chosen, main), all = Rules.agenda.All(chosen, main);
            RectTransform row = Kit.Size(Kit.Row(column, 10), -1, 44);
            Kit.Size(Kit.Label(row, Texts.Get(main ? "quests.main" : "quests.sides") + "   " + done + " / " + all, 20, TextAnchor.MiddleLeft, Kit.Gold), done == all ? 340 : -1, 40, done == all ? 0 : 1);
            if (done == all) Kit.Size(Kit.Picture(row, Icons.Of("sign/check")), 30, 30);
            return row;
        }

        private void Quest(RectTransform column, Content.QuestDef g)
        {
            RectTransform row = Kit.Plate(column, 108, 14, Kit.Paper);
            string far = Progress(g);
            RectTransform words = TownWindows.Words(row, g.name.Length > 0 ? Name(g) : Text(g), g.name.Length > 0 ? Text(g) : "");
            RectTransform line = Kit.Size(Kit.Row(words, 12), -1, 30);
            if (far.Length > 0)
            {
                Image track = Kit.Size(Kit.Track(line), 170, 26);
                Kit.Share(Kit.Meter(track.transform, Kit.Good), Math.Min(1, Rules.agenda.Progress(Village, g) / (float)Rules.agenda.Target(g)));
                Kit.Label(track.transform, far, 14, TextAnchor.MiddleCenter);
            }
            Loot.Row(line, Content, Pays(g), 28, Kit.Brown);
            bool reached = Reached(g);
            Kit.Size(Kit.Button(row, Texts.Get(reached ? "claim" : "show"), () =>
            {
                if (reached) Claim(g);
                else ShowWay(g);
            }, reached ? Kit.Go : Kit.Plain), 130, 58).name = "Button " + (reached ? "claim " : "show ") + g.id;
        }

        /// <summary>With the number of times that a quest of this name has come: "Farm Mastery III".</summary>
        private static string Name(Content.QuestDef g) => g.step < 2 ? g.name : g.name + " " + Tens[g.step / 10] + Ones[g.step % 10];

        // ---------------------------------------------------------------- achievements

        /// <summary>What can be claimed comes first, and what is complete last.</summary>
        private void Deeds(RectTransform column)
        {
            int era = Rules.Era(Village);
            Achievements all = Rules.achievements;
            foreach (Content.AchievementDef a in Content.achievements.Where(a => a.era <= era).OrderBy(a => all.Ready(Village, a) ? 0 : all.Complete(Village, a) ? 2 : 1))
            {
                bool ready = all.Ready(Village, a), complete = all.Complete(Village, a);
                long target = all.Target(Village, a), done = Math.Min(target, all.Progress(Village, a));
                RectTransform row = Kit.Plate(column, 108, 14, complete ? Kit.Spent : Kit.Paper);
                Kit.Size(Kit.Whole(row, Icons.Of("sign/achievement")), 80, 80);
                RectTransform words = TownWindows.Words(row, a.name, string.Format(a.text, a.stat == "league" ? Content.leagues[(int)target - 1].name : Texts.Number(target)));
                RectTransform line = Kit.Size(Kit.Row(words, 6), -1, 28);
                for (int i = 0; i < a.targets.Count; i++)
                {
                    RawImage star = Kit.Size(Kit.Picture(line, Icons.Of("sign/achievement-star")), 26, 26);
                    if (i >= all.Had(Village, a)) star.color = new Color(0.25f, 0.28f, 0.4f);
                }
                Image track = Kit.Size(Kit.Track(line), -1, 26, 1);
                Kit.Share(Kit.Meter(track.transform, complete ? Kit.Gold : Kit.Good), done / (float)target);
                Kit.Label(track.transform, Texts.Short(done) + " / " + Texts.Short(target), 14, TextAnchor.MiddleCenter);
                if (complete)
                {
                    Kit.Size(Kit.Picture(Kit.Size(Kit.Row(row, 0, TextAnchor.MiddleCenter), 190, 60), Icons.Of("sign/check")), 40, 40);
                    continue;
                }
                Flag(row, true, Icons.Of("sign/crowns"), all.Crowns(Village, a).ToString());
                Button claim = Kit.Size(Kit.Button(row, Texts.Get("claim"), () => Claim(a), ready ? Kit.Go : Kit.Plain), 100, 54);
                claim.interactable = ready;
                claim.name = "Button achieve " + a.id;
            }
        }

        private void Claim(Content.AchievementDef a)
        {
            int crowns = Rules.achievements.Crowns(Village, a);
            if (!app.Try(new PlayerAction { type = "achieve", target = a.id })) return;
            App.Sound.Play("award");
            app.Overlay.Notice(Texts.Get("quest.claimed", Texts.Amounts(Content, new Bag { [Goods.CROWNS] = crowns })));
        }

        // ---------------------------------------------------------------- the goals of the day

        /// <summary>All nine, each on a strip of paper; a tap on one leads to where it is reached. The chest that they fill stands beside them.</summary>
        private void Goals(RectTransform column)
        {
            List<Content.DailyGoalDef> goals = Rules.daily.Goals(Village.goalEra);
            if (goals.Count == 0)
            {
                TownWindows.Note(column, app.TownWindows.NeedsEra(Content.daily.goals.Min(g => g.era)), Kit.Bad, 80, TextAnchor.MiddleCenter);
                return;
            }
            Chest(app.Windows.Aside(Beside), goals);
            Text ends = Kit.Size(Kit.Label(column, "", 18, TextAnchor.MiddleLeft, Kit.Dim), -1, 26);
            app.Windows.Live(() => ends.text = Texts.Get("daily.reset", Texts.Time(Rules.daily.Ends(Village) - Client.Now)));
            foreach (Content.DailyGoalDef g in goals) Goal(column, g);
        }

        private void Goal(RectTransform column, Content.DailyGoalDef g)
        {
            long target = Rules.daily.Target(Village, g), done = Rules.daily.Progress(Village, g);
            bool had = Village.goalsPaid.Contains(g.id);
            RectTransform line = Kit.Size(Kit.Row(column, 8), -1, 104);
            Key strip = Kit.Size(Kit.Button(line, "", () =>
            {
                if (!had) ShowWay(g.stat);
            }, had ? Kit.Spent : Kit.Paper), -1, 104, 1);
            strip.name = "Button goal " + g.id;
            RectTransform row = Kit.Fill(Kit.Row(strip.Face, 10), 16, 0, 8, 0), words = Kit.Size(Kit.Column(row, 2, TextAnchor.MiddleLeft), 362);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            TownWindows.Named(words, g.name, 20);
            Kit.Size(Kit.OneLine(Kit.Label(words, string.Format(g.text, Texts.Number(target)), 15, TextAnchor.MiddleLeft, Kit.Brown)), 362, 20);
            if (done >= target && !had) // reached, and still waiting for room
                Kit.Size(Kit.Label(words, Texts.Get("daily.full"), 15, TextAnchor.MiddleLeft, Kit.Rust), 362, 26);
            else
            {
                Image track = Kit.Size(Kit.Track(words), 362, 26);
                Kit.Share(Kit.Meter(track.transform, Kit.Good), done / (float)target);
                Kit.Label(track.transform, Texts.Short(done) + " / " + Texts.Short(target), 14, TextAnchor.MiddleCenter);
            }
            Flag(row, false, Loot.Picture(Content, Rules.daily.Pays(Village, g)), Texts.Short(Rules.daily.Reward(Village, g)));
            Kit.Tick(Kit.Size(Kit.Box(line, "Tick"), 40, 60), had, 0.5f, 0.5f, 0, 0, 40);
        }

        /// <summary>What is paid, on a flag: its picture stands on the cloth, and the number is written on it.</summary>
        private static void Flag(Transform row, bool red, Pic look, string n)
        {
            RectTransform cell = Kit.Size(Kit.Box(row, "Flag"), 104, 76);
            Kit.Pin(Kit.Part(cell, red ? "ribbon" : "ribbon-blue"), 0.5f, 0, 0, 2, 104, 34);
            Kit.Pin(Kit.Whole(cell, look), 0.5f, 1, 0, 0, 48, 48);
            Text number = Kit.Fill(Kit.OneLine(Kit.Over(cell, n, 20, TextAnchor.LowerCenter)).rectTransform, 14, 5, 14, 44).GetComponent<Text>();
            number.fontStyle = FontStyle.Bold;
        }

        /// <summary>The chest for all goals of a day: a box for each of them, and the button that opens it.</summary>
        private void Chest(RectTransform side, List<Content.DailyGoalDef> goals)
        {
            const int Across = 3;
            Kit.Pin(Kit.Whole(side, Icons.Of("sign/chest")), 0.5f, 1, 0, 4, 190, 176);
            RectTransform box = Kit.Pin(Kit.Part(side, "slot"), 0.5f, 1, 0, -170, Beside - 10, 262).rectTransform;
            Kit.Pin(Kit.Label(box, Texts.Get("daily.chest", Rules.daily.Reached(Village), goals.Count), 18, TextAnchor.MiddleCenter), 0.5f, 1, 0, -14, Beside - 44, 66);
            for (int i = 0; i < goals.Count; i++)
                Kit.Tick(box, Rules.daily.Progress(Village, goals[i]) >= Rules.daily.Target(Village, goals[i]), 0.5f, 1, (i % Across - 1) * 56, -88 - i / Across * 54, 38);
            Key open = Kit.Pin(Kit.Button(side, Texts.Get(Village.goalChest ? "events.taken" : "claim"), () => app.Mind(Content.daily.chests, () => app.Bring(new PlayerAction { type = "goalChest" })), Village.goalChest ? Kit.Plain : Kit.Go), 0.5f, 1, 0, -446, Beside - 10, 66);
            open.interactable = Rules.daily.ChestReady(Village);
        }

        /// <summary>A goal pays by itself, and an achievement can be claimed from now on. This says so as soon as the player is at home to read it, and only
        /// once: when the server takes an action back, whatever it had reached may be reached again.</summary>
        public void Watch()
        {
            Village v = Village;
            if (paid != null && v.goalDay == day && v.goalEra == age)
                foreach (Content.DailyGoalDef g in Rules.daily.Goals(age).Where(g => v.goalsPaid.Contains(g.id) && !paid.Contains(g.id)))
                    app.Overlay.Notice(Texts.Get("daily.paid", g.name, Texts.Amounts(Content, new Bag { [Rules.daily.Pays(v, g)] = Rules.daily.Reward(v, g) })));
            else if (paid != null && v.goalDay == day && Rules.daily.Goals(age).Count > paid.Count) app.Overlay.Notice(Texts.Get("daily.feast"));
            HashSet<string> told = paid != null && v.goalDay == day && v.goalEra == age ? paid : new();
            told.UnionWith(v.goalsPaid);
            (paid, day, age) = (told, v.goalDay, v.goalEra);
            string Step(Content.AchievementDef a) => a.id + " " + Rules.achievements.Had(v, a);
            HashSet<string> now = Content.achievements.Where(a => Rules.achievements.Ready(v, a)).Select(Step).ToHashSet();
            foreach (Content.AchievementDef a in Content.achievements.Where(a => reached != null && now.Contains(Step(a)) && !reached.Contains(Step(a))))
            {
                App.Sound.Play("ready");
                app.Overlay.Notice(Texts.Get("achievement.ready", a.name));
            }
            if (reached != null) now.UnionWith(reached);
            reached = now;
        }

        // ---------------------------------------------------------------- the way there

        public void ShowWay(Content.QuestDef g)
        {
            Village v = Village;
            switch (g.stat)
            {
                case "have":
                    Village.Building begun = v.buildings.FirstOrDefault(b => b.type == g.about && b.level == 0 && b.job != null);
                    if (begun == null) app.TownWindows.ShowOrBuild(g.about);
                    else app.TownWindows.Show(begun);
                    break;
                case "level": // the one that is nearest to it
                    Village.Building next = v.buildings.Where(b => b.type == g.about && b.level < g.level).OrderByDescending(b => b.level).FirstOrDefault();
                    if (next == null) app.TownWindows.ShowOrBuild(g.about);
                    else app.TownWindows.Show(next);
                    break;
                case "troop":
                    app.TownWindows.Study();
                    break;
                case "attacked":
                case "stars":
                    app.BattleWindows.Campaign();
                    break;
                case "room":
                    app.TownWindows.Army();
                    break;
                case "hunt":
                    app.Town.ShowThing(g.about);
                    break;
                case "gather":
                    Village.Building ripe = v.buildings.Where(b => b.type == g.about).OrderBy(b => b.errand != null).ThenBy(b => Rules.land.RipeAt(v, b)).FirstOrDefault();
                    if (ripe == null) app.TownWindows.Build(g.about);
                    else app.TownWindows.Choose(b => b.id == ripe.id, null);
                    break;
                case "army":
                    app.TownWindows.Army(Content.Unit(g.about).facility);
                    break;
                case "tech":
                    app.Growth.House(Laws.LIBRARY);
                    if (Rules.Standing(v, Laws.LIBRARY)) app.Schools.Details(Content.Subject(g.about));
                    break;
                case "skills":
                    app.Growth.House(Laws.UNIVERSITY);
                    break;
                case "commander":
                case "general":
                    app.Growth.Officers(g.stat == "commander");
                    break;
                case "wonders":
                    app.TownWindows.Build(Content.buildings.FirstOrDefault(b => b.group > 0 && b.group <= Rules.Era(v) && Rules.growth.Wonder(v, b.group) == null)?.id ?? "stonehenge");
                    break;
                case "directives":
                    app.Growth.House("dronefactory");
                    break;
                default:
                    ShowWay(g.stat, g.target, g.era);
                    break;
            }
        }

        /// <summary>Takes the player to the place where something is reached.</summary>
        public void ShowWay(string stat, int target = 0, int era = 0)
        {
            app.Windows.Close();
            string[] parts = stat.Split(':');
            switch (parts[0])
            {
                case "collected":
                    bool Room(Village.Building b) => Makes(b).Length > 0 && Village.Amount(Makes(b)) < Rules.Storage(Village, Makes(b)); // a full store takes nothing
                    app.TownWindows.Choose(Village.buildings.Any(Room) ? Room : b => Makes(b).Length > 0, null);
                    break;
                case "got" when parts[1] == "materials":
                    app.Foundry.Enter(Foundry.Production);
                    break;
                case "got":
                    app.TownWindows.Choose(b => Makes(b) == parts[1], null);
                    break;
                case "built":
                    Village.Building begun = Village.buildings.FirstOrDefault(b => b.type == parts[1] && b.job != null);
                    if (begun != null && target == 1) app.TownWindows.Choose(b => b.id == begun.id, null);
                    else app.TownWindows.ShowOrBuild(parts[1]);
                    break;
                case "level":
                    app.TownWindows.Choose(b => b.type == parts[1], b => app.TownWindows.Building(b.id));
                    break;
                case "trained":
                    app.TownWindows.Army();
                    break;
                case "researched":
                    app.TownWindows.Study();
                    break;
                case "nation":
                    app.Nation.Show();
                    break;
                case "learned":
                    app.Growth.House(era >= 7 ? Laws.UNIVERSITY : Laws.LIBRARY);
                    break;
                case "seated":
                case "guests":
                    app.Growth.House(Council.HOUSE);
                    break;
                case "committees":
                    app.Chambers.Open("committees");
                    break;
                case "drilled":
                case "commanded":
                    app.Growth.Officers(parts[0] == "commanded");
                    break;
                case "unearthed":
                case "crafted":
                    app.Growth.House(Museum.HOUSE);
                    break;
                case "forged":
                    app.Foundry.Enter(Foundry.Schematics);
                    break;
                case "campaignStars":
                    app.BattleWindows.Campaign();
                    break;
                case "fought":
                case "raidsWon":
                case "raidStars":
                case "looted":
                case "defenders":
                case "survivors":
                case "razed":
                    app.FindRaid();
                    break;
                case "strikeStars":
                    app.Strikes.Open();
                    break;
                case "warStars":
                    app.Alliance.Together("war");
                    break;
                case "sent":
                    app.Alliance.Open("troops");
                    break;
                case "joined":
                    app.Alliance.Open();
                    break;
                case "contributed":
                    if (Rules.Standing(Village, Laws.PARLIAMENT)) app.Alliance.Open("laws");
                    else app.TownWindows.Build(Laws.PARLIAMENT);
                    break;
                case "sailed":
                case "launched":
                    app.Trade.Dock();
                    break;
                case "allied":
                    app.Trade.Embassy();
                    break;
                case "hunted":
                    app.Town.ShowThing(Land.GAME, "stags");
                    break;
                case "found":
                    app.Town.ShowThing("finds", "seeps");
                    break;
                case "cleared":
                    app.Town.ShowThing("trees", "rocks");
                    break;
                case "gathered":
                    Village.Building ripest = Village.buildings.Where(b => Content.Thing(b.type) != null)
                        .OrderBy(b => b.errand != null).ThenBy(b => Math.Max(app.Client.Now, Rules.land.RipeAt(Village, b))).ThenBy(b => b.type == "goldmine" ? 0 : 1).FirstOrDefault();
                    if (ripest != null) app.TownWindows.Choose(b => b.id == ripest.id, null);
                    else app.TownWindows.Build("fruittree");
                    break;
                case "tolls":
                    if (Village.buildings.Any(b => b.type == Land.ROAD)) app.Depot.Roads();
                    else app.TownWindows.Build(Land.ROAD);
                    break;
                case "blessed":
                    app.Depot.House(Depot.TEMPLE);
                    break;
                case "shipped":
                    app.TownWindows.Choose(b => Rules.depot.ShipsWhat(b).Length > 0, b => app.Depot.Ship(b.id));
                    break;
                case "deposits":
                    app.Depot.House(Depot.VAULT);
                    break;
                case "hurried":
                    app.Advisor.Open(true);
                    break;
                case "land":
                    int across = Rules.PlotsAcross(), plot = Enumerable.Range(0, across * across).FirstOrDefault(p => Rules.CanClear(Village, p));
                    app.Rig.LookAt(app.Town.PlotMiddle(plot), 10);
                    app.Town.SelectPlot(plot);
                    break;
            }
        }

        private string Makes(Village.Building b) => Content.Building(b.type).At(Math.Max(1, b.level)).produces;
    }
}
