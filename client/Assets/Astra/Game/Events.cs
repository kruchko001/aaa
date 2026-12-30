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
    /// Live events and the season with its leaderboards. Only the server knows them: a window shows what was loaded last
    /// and loads it again quietly now and then. Rewards are claimed by a tap.
    /// </summary>
    internal sealed class EventWindows
    {
        private const float Again = 30;
        private static readonly string[] EventTabs = { "info", "goals", "rewards", "ranks" }, SeasonTabs = { "own", "alliance", "players", "alliances" };
        private readonly App app;
        private List<LiveEvent> events = new();
        private EventRanks ranks;
        private Season season;
        private long chosen;
        private string tab = EventTabs[1], seasonTab = SeasonTabs[0];
        private bool group, loading;
        private float next;

        public EventWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private int Era => app.Client.Rules.Era(app.Client.Shown);

        // ---------------------------------------------------------------- loading

        private async void Quietly(Func<Task> load)
        {
            if (loading || Time.unscaledTime < next || Client.State != Connection.Online) return;
            loading = true;
            (long, string) shown = (chosen, tab);
            try
            {
                await load();
                app.Windows.MarkDirty();
            }
            catch (RequestFailed)
            {
                // what is shown stays, and the next look comes soon
            }
            finally
            {
                loading = false;
                next = (chosen, tab) == shown ? Time.unscaledTime + Again : 0; // something else was opened meanwhile, which needs a list of its own
            }
        }

        private async Task LoadEvents()
        {
            events = await Client.LoadEvents();
            if (events.All(e => e.id != chosen)) chosen = events.Count == 1 ? events[0].id : 0;
            long whose = chosen;
            EventRanks list = whose != 0 && tab == "ranks" ? await Client.EventRanking(whose) : null;
            ranks = whose == chosen ? list : null;
        }

        /// <summary>After something has been claimed. It is there even if this answer gets lost: then the window asks once more by itself.</summary>
        private async Task Afterwards(Func<Task> load)
        {
            try
            {
                await load();
                next = Time.unscaledTime + Again;
            }
            catch (RequestFailed)
            {
                next = 0;
            }
        }

        private async Task LoadSeason() => season = await Client.LoadSeason();

        /// <summary>Shows how much time is left; when it is over, the server is asked what comes now.</summary>
        private void Left(Text text, string key, long until) => app.Windows.Live(() =>
        {
            if (until <= Client.Now) next = Mathf.Min(next, Time.unscaledTime + 2);
            text.text = Texts.Get(key, Texts.Time(until - Client.Now));
        });

        // ---------------------------------------------------------------- live events

        public void Open() => app.Run(async () =>
        {
            await LoadEvents();
            next = Time.unscaledTime + Again;
            app.Windows.Open(Texts.Get("events"), Show);
        });

        private void Show(RectTransform column)
        {
            app.Windows.Live(() => Quietly(LoadEvents));
            app.Encyclopedia.Explains("events", tab switch { "goals" => "goals", "rewards" => "reward-points", "ranks" => "leaderboard-points", _ => "events" });
            LiveEvent e = events.Find(x => x.id == chosen);
            if (e != null)
            {
                Event(column, e, Def(e));
                return;
            }
            const float Wide = 380, Apart = 14;
            RectTransform stage = app.Windows.Field("stage", "wood");
            if (events.Count == 0) Kit.Over(stage, Texts.Get("events.none"), 24, TextAnchor.MiddleCenter);
            RectTransform row = Kit.Strip(Kit.Pin(Kit.Box(stage, "Events"), 0.5f, 0.5f, 0, 0, Mathf.Min(stage.rect.width, events.Count * (Wide + Apart) - Apart), stage.rect.height), Apart);
            foreach (LiveEvent x in events)
            {
                RectTransform bill = Kit.Size(Kit.Box(row, "Event"), Wide, stage.rect.height);
                bill.sizeDelta = new Vector2(Wide, stage.rect.height); // what is on it is laid out at once, the row only later
                Bill(bill, x, Def(x));
            }
        }

        /// <summary>One event on the stage: its name on a scroll, the building that can be won, what it is about, and how long it lasts.</summary>
        private void Bill(RectTransform bill, LiveEvent e, Content.EventDef def)
        {
            const float Rod = 46, Foot = 78;
            Image frame = Kit.Part(bill, "slab");
            Kit.Fill(frame.rectTransform, 14, Foot - 6, 14, 34);
            frame.color = new Color(0.83f, 0.8f, 0.76f);
            RectTransform field = Kit.Fill(Kit.Part(bill, "well").rectTransform, 38, Foot + 38, 38, 62);
            string prize = Prize(def);
            Kit.Pin(Kit.Part(field, "burst"), 0.5f, 1, 0, 6, 290, 290);
            Kit.Pin(Kit.Whole(field, prize != null ? Loot.Picture(Content, prize) : Icons.Of("sign/event")), 0.5f, 1, 0, -44, 230, 180);
            float down = 230;
            void Line(Text t, float high)
            {
                Kit.Pin(t, 0.5f, 1, 0, -down, field.rect.width - 24, high);
                down += high + 4;
            }
            if (prize != null) Line(Kit.OneLine(Kit.Over(field, Content.Item(prize).name, 19, TextAnchor.MiddleCenter, Kit.Gold)), 26);
            Line(Kit.Label(field, def.info, 16, TextAnchor.UpperCenter), 84);
            RectTransform clock = Kit.Pin(Kit.Row(field, 6, TextAnchor.MiddleCenter), 0.5f, 0, 0, 12, field.rect.width - 24, 30);
            Kit.Size(Kit.Whole(clock, Icons.Of("sign/time")), 26, 28);
            Text left = Kit.Over(clock, "", 19, TextAnchor.MiddleLeft, Kit.Gold);
            left.fontStyle = FontStyle.Bold;
            Left(left, "events." + e.phase, e.until);

            Kit.Pin(Kit.Part(bill, "scroll"), 0.5f, 1, 0, -12, bill.rect.width - Rod * 1.6f, 66);
            foreach (int side in new[] { -1, 1 })
            {
                Image leaf = Kit.Pin(Kit.Part(bill, "leaf"), side > 0 ? 1 : 0, 1, 0, -34, 34, 40);
                leaf.transform.localScale = new Vector3(side, 1, 1);
                leaf.rectTransform.pivot = new Vector2(0.5f, 1);
                leaf.rectTransform.anchoredPosition = new Vector2(side * -17, -34);
                Kit.Pin(Kit.Part(bill, "rod"), side > 0 ? 1 : 0, 1, side * -14, 0, Rod, 98);
            }
            Text name = Kit.Pin(Kit.OneLine(Kit.Label(bill, def.name, 25, TextAnchor.MiddleCenter, Kit.Brown)), 0.5f, 1, 0, -20, bill.rect.width - Rod * 3, 46);
            name.fontStyle = FontStyle.Bold;

            bool waits = e.ready.Count > 0;
            Key open = Kit.Pin(Kit.Button(bill, Texts.Get(waits ? "claim" : "show"), () => Choose(e.id, waits ? "rewards" : "goals"), waits ? Kit.Go : Kit.Plain, null, 26), 0.5f, 0, 0, 2, 280, 74);
            if (waits) Kit.Badge(open.transform, e.ready.Count.ToString());
        }

        /// <summary>The building that somebody wins who comes far enough, or null.</summary>
        private string Prize(Content.EventDef def) => def.track.SelectMany(s => s.free.items.Keys).FirstOrDefault(i => Content.Item(i)?.builds.Length > 0);

        /// <summary>The alliance somebody plays an event for: always the same one from the first thing on that counts, and until then the one they are in.</summary>
        private string For(LiveEvent e) => e.alliance.Length > 0 ? e.alliance : Client.Membership?.name ?? "";

        private Content.EventDef Def(LiveEvent e) => Content.events.list.Find(d => d.id == e.@event);

        private void Choose(long id, string show)
        {
            if (chosen != id) ranks = null; // that is the list of the other event
            chosen = id;
            tab = show;
            if (show == "ranks") next = 0;
            app.Windows.Rebuild(false);
        }

        private void Event(RectTransform column, LiveEvent e, Content.EventDef def)
        {
            RectTransform head = TownWindows.Shelf(column, Icons.Of("sign/event"), 78);
            RectTransform words = TownWindows.Words(head, def.name, "");
            Left(Kit.Label(words, "", 17, TextAnchor.MiddleLeft, Kit.Gold), "events." + e.phase, e.until);
            if (e.ready.Count > 0) Kit.Size(Kit.Button(head, Texts.Get("events.all"), () => Claim(e, e.ready.ToArray(), GameClient.Everything), Kit.Go, null, 18), 150, 56);
            if (events.Count > 1) Kit.Size(Kit.Button(head, Texts.Get("back"), () => Choose(0, tab)), 100, 56);
            app.Windows.Tabs(EventTabs, tab, t => Texts.Get("events.tab." + t), t =>
            {
                tab = t;
                if (t == "ranks") next = 0;
                app.Windows.Rebuild(false);
            });
            switch (tab)
            {
                case "goals": Goals(column, e, def); break;
                case "rewards": Rewards(column, e, def); break;
                case "ranks": Ranks(column, e, def); break;
                default: Info(column, e, def); break;
            }
        }

        private void Info(RectTransform column, LiveEvent e, Content.EventDef def)
        {
            void Line(string text) => TownWindows.Note(column, text, Kit.Ink, 26);
            Line(def.info);
            Line(Texts.Get(def.alliance ? For(e).Length > 0 ? "events.info.together" : "events.info.join" : "events.info.players", For(e)));
            Line(Texts.Get("events.info.points"));
            if (Prize(def) is string gift) Line(Texts.Get("events.info.building", Content.Item(gift).name));
            if (def.drops != null) Line(Texts.Get("events.info.drops"));
            Line(Texts.Get("events.info.pass", def.passCrowns));
            Line(Texts.Get("events.info.lapse", Content.events.claimHours));
        }

        private static bool Done(LiveEvent e, int stage, int goal, Content.GoalDef g) => e.counters.Or(g.stat, 0) >= e.targets[stage][goal];

        private void Goals(RectTransform column, LiveEvent e, Content.EventDef def)
        {
            if (def.alliance && For(e).Length == 0) TownWindows.Note(column, Texts.Get("events.info.join"), Kit.Bad, 50);
            for (int i = 0; i < def.stages.Count; i++)
            {
                Content.StageDef s = def.stages[i];
                string chest = "s" + i;
                long opens = e.startsAt + s.opensHours * 3_600_000L;
                RectTransform top = Kit.Size(Kit.Row(column, 12), -1, 60);
                Kit.Size(Kit.Label(top, s.name, 22, TextAnchor.MiddleLeft, Kit.Gold), 200, 44, 1);
                Loot.Row(top, Content, Loot.Of(Client.Rules, s.chest, Era), 34);
                Take(top, e, chest);
                if (opens > Client.Now && e.phase != "countdown") Left(Kit.Size(Kit.Label(column, "", 17, TextAnchor.MiddleLeft, Kit.Bad), -1, 28), "events.opens", opens);
                for (int k = 0; k < s.goals.Count; k++)
                {
                    Content.GoalDef g = s.goals[k];
                    long asks = e.targets[i][k], has = Math.Min(asks, e.counters.Or(g.stat, 0));
                    RectTransform row = TownWindows.Shelf(column, Icons.Of(has >= asks ? "sign/star" : "sign/star-off"), 64);
                    RectTransform words = TownWindows.Words(row, string.Format(g.text, Texts.Number(asks)), "");
                    RectTransform line = Kit.Size(Kit.Row(words, 10), -1, 22);
                    Image back = Kit.Size(Kit.Track(line), 220, 18);
                    Kit.Share(Kit.Meter(back.transform, has >= asks ? Kit.Gold : Kit.Good), has / (float)Math.Max(1, asks));
                    Kit.Size(Kit.Label(line, Texts.Number(has) + " / " + Texts.Number(asks) + (def.alliance ? "   " + Texts.Get("events.mine", Texts.Number(e.mine.Or(g.stat, 0))) : ""), 15, TextAnchor.MiddleLeft, Kit.Dim), 230, 22);
                    Kit.Size(Kit.Label(row, Texts.Get("events.gives", Texts.Number(g.points), Texts.Number(g.score)), 15, TextAnchor.MiddleRight, Kit.Dim), 220, 48);
                }
            }
        }

        /// <summary>A button if this reward waits, a word if it has been taken.</summary>
        private void Take(RectTransform row, LiveEvent e, string what, float width = 96)
        {
            if (e.ready.Contains(what)) Kit.Size(Kit.Button(row, Texts.Get("claim"), () => Claim(e, new[] { what }, what), Kit.Go, null, 17), width, 46).name = "Button claim " + what;
            else Kit.Size(Kit.Label(row, e.claimed.Contains(what) ? Texts.Get("events.taken") : "", 15, TextAnchor.MiddleCenter, Kit.Dim), width, 46);
        }

        private void Rewards(RectTransform column, LiveEvent e, Content.EventDef def)
        {
            RectTransform pass = TownWindows.Shelf(column, Icons.Of("sign/event-pass"), 84);
            TownWindows.Words(pass, Texts.Get(e.pass ? "events.pass.has" : "events.pass"), Texts.Get("events.pass.how"));
            if (!e.pass && e.phase == "active")
            {
                HasteWindows.ForCrowns(pass, Texts.Get("events.pass.buy"), def.passCrowns, () => app.Windows.Ask(Texts.Get("events.pass"), Texts.Get("events.pass.sure", def.passCrowns, def.name), Texts.Get("events.pass.buy"), () => Buy(e.id), Open), 170, 64);
            }
            RectTransform titles = Kit.Size(Kit.Row(column, 10), -1, 30);
            Kit.Size(Kit.OneLine(Kit.Label(titles, Texts.Get("events.points", Texts.Number(e.points)), 18, TextAnchor.MiddleLeft, Kit.Gold)), 190, 30);
            Kit.Size(Kit.Label(titles, Texts.Get("events.free"), 17, TextAnchor.MiddleLeft, Kit.Dim), 300, 30);
            Kit.Size(Kit.Label(titles, Texts.Get("events.paid"), 17, TextAnchor.MiddleLeft, Kit.Dim), 300, 30);
            for (int i = 0; i < def.track.Count; i++)
            {
                Content.StepDef step = def.track[i];
                bool reached = e.points >= step.points;
                RectTransform row = Kit.Plate(column, 60, 8, reached ? Kit.Plain : Kit.Shelf);
                Kit.Size(Kit.Label(row, Texts.Number(step.points), 20, TextAnchor.MiddleLeft, reached ? Kit.Gold : Kit.Dim), 66, 44);
                void Side(Content.RewardDef r, string what, bool open)
                {
                    RectTransform side = Kit.Size(Kit.Row(row, 6), 352);
                    RectTransform things = Kit.Size(Kit.Column(side, 2, TextAnchor.MiddleLeft), 246);
                    Loot.Rows(things, Content, Loot.Of(Client.Rules, r, Era), 3, 82, 26);
                    if (open) Take(side, e, what);
                    else Kit.Size(Kit.Picture(side, Icons.Of("sign/lock")), 30, 30);
                }
                Side(step.free, "f" + i, true);
                Side(step.paid, "p" + i, e.pass);
            }
        }

        private void Ranks(RectTransform column, LiveEvent e, Content.EventDef def)
        {
            bool own = group && !def.alliance;
            if (!def.alliance)
                TownWindows.Choice(column, new[] { "global", "group" }, own ? "group" : "global", t => Texts.Get("events.ranks." + t), t =>
                {
                    group = t == "group";
                    app.Windows.Rebuild(false);
                }, 240, 18);
            int place = own ? e.group : e.place;
            RectTransform mine = TownWindows.Shelf(column, Icons.Of("sign/laurel"), 66);
            TownWindows.Words(mine, place == 0 ? Texts.Get("events.unplaced") : Texts.Get("events.place", Texts.Place(place)), Texts.Get("events.score", Texts.Number(e.score)) + (def.alliance ? "   " + For(e) : ""));
            Take(mine, e, own ? "group" : "place", 120);
            TownWindows.Heading(column, Texts.Get("events.ranks.rewards"));
            int from = 1;
            foreach (Content.PlaceDef p in own ? def.group : def.places)
            {
                const float Names = 140, Prizes = 620;
                RectTransform row = TownWindows.Shelf(column, null, 48);
                Kit.Size(Kit.Label(row, Texts.Get("events.place", from == p.place ? p.place.ToString() : from + " - " + p.place), 18, TextAnchor.MiddleLeft, place >= from && place <= p.place ? Kit.Gold : Kit.Ink), Names, 36);
                Loot.Row(row, Content, Loot.Of(Client.Rules, p.brings, Era), 32, null, Prizes);
                from = p.place + 1;
            }
            TownWindows.Heading(column, Texts.Get("events.tab.ranks"));
            if (ranks == null) TownWindows.Note(column, Texts.Get("wait"));
            else List(column, own ? ranks.group : ranks.all, "events.score");
        }

        private static void List(RectTransform column, List<Placed> all, string points)
        {
            if (all.Count == 0) TownWindows.Note(column, Texts.Get("events.ranks.none"));
            foreach (Placed p in all)
            {
                RectTransform row = Kit.Plate(column, 42, 10, p.mine ? Kit.Plain : Kit.Shelf);
                Kit.Size(Kit.Label(row, p.place + ".", 19), 60, 32);
                Kit.Size(Kit.Label(row, p.name, 19, TextAnchor.MiddleLeft, p.mine ? Kit.Gold : Kit.Ink), -1, 32, 1);
                Kit.Size(Kit.Label(row, Texts.Get(points, Texts.Number(p.score)), 17, TextAnchor.MiddleRight, Kit.Dim), 280, 32);
            }
        }

        private void Claim(LiveEvent e, string[] prizes, string what) => app.MindAll(prizes.Select(p => Reward(e, p)), () => app.Run(async () =>
        {
            Bag got = await Client.ClaimPrize(e.id, what);
            await Afterwards(LoadEvents);
            app.Windows.Rebuild();
            Got(got, what == GameClient.Everything && events.Any(x => x.id == e.id && x.ready.Count > 0));
        }));

        /// <summary>The reward that has this name in <see cref="LiveEvent.ready"/>.</summary>
        private Content.RewardDef Reward(LiveEvent e, string name)
        {
            Content.EventDef def = Def(e);
            if (name == "place") return def.places.First(p => e.place <= p.place).brings;
            if (name == "group") return def.group.First(p => e.group <= p.place).brings;
            int i = int.Parse(name.Substring(1));
            return name[0] == 's' ? def.stages[i].chest : name[0] == 'f' ? def.track[i].free : def.track[i].paid;
        }

        private void Got(Bag got, bool more) => app.Received(got, more ? Texts.Get("claim.more") : null);

        private void Buy(long id) => app.Run(async () =>
        {
            await Client.BuyPass(id);
            App.Sound.Play("claim");
            await Afterwards(LoadEvents);
            app.Windows.Open(Texts.Get("events"), Show);
        });

        // ---------------------------------------------------------------- the season

        public void OpenSeason() => app.Run(async () =>
        {
            await LoadSeason();
            next = Time.unscaledTime + Again;
            app.Windows.Open(Texts.Get("season"), Showing);
        });

        /// <summary>What waits at the end of a season: for one's own rank, and for that of the alliance if it is still the one that got the Triumph. When only one is left it is one's own: that may have no room.</summary>
        private IEnumerable<Content.RewardDef> Ends(Season s)
        {
            List<Content.RewardDef> all = new();
            if (s.rank > 0) all.Add(Content.season.ranks[s.rank - 1].brings);
            if (s.counts && s.given > 0 && s.allianceRank > 0) all.Add(Content.season.allianceRanks[s.allianceRank - 1].brings);
            return all.Take(s.ready);
        }

        private void Showing(RectTransform column)
        {
            app.Windows.Live(() => Quietly(LoadSeason));
            app.Encyclopedia.Explains("season", seasonTab switch { "own" => "seasonal-leaderboards", "alliance" => "alliance-triumph", _ => "ranking" });
            Season s = season;
            RectTransform head = TownWindows.Shelf(column, Icons.Of("sign/season"), 84);
            RectTransform words = TownWindows.Words(head, Texts.Get("season.head", Texts.Number(s.triumph)), s.place == 0 ? Texts.Get("season.unplaced") : Texts.Get("events.place", Texts.Place(s.place)));
            Left(Kit.Label(words, "", 16, TextAnchor.MiddleLeft, Kit.Gold), "season." + s.phase, s.until);
            if (s.ready > 0) Kit.Size(Kit.Button(head, Texts.Get("claim"), () => app.MindAll(Ends(s), () => app.Run(async () =>
            {
                Bag got = await Client.ClaimSeason();
                await Afterwards(LoadSeason);
                app.Windows.Rebuild();
                Got(got, season.ready > 0);
            })), Kit.Go), 150, 60);
            app.Windows.Tabs(SeasonTabs, seasonTab, t => Texts.Get("season.tab." + t), t =>
            {
                seasonTab = t;
                app.Windows.Rebuild(false);
            });
            switch (seasonTab)
            {
                case "alliance":
                    TownWindows.Note(column, s.alliance.Length == 0 ? Texts.Get("season.alone")
                        : s.members < Content.season.members && s.allianceRank == 0 ? Texts.Get("season.few", Content.season.members)
                        : Texts.Get(s.counts ? "season.together" : "season.other", s.alliance, Texts.Number(s.allianceTriumph), Texts.Number(s.given)), null, 50);
                    Buffs(column, Content.season.allianceRanks, s.alliance.Length == 0 ? 0 : s.allianceRank);
                    break;
                case "players":
                    List(column, s.players, "season.triumph");
                    break;
                case "alliances":
                    List(column, s.alliances, "season.triumph");
                    break;
                default:
                    TownWindows.Note(column, Texts.Get("season.how"), null, 50);
                    Buffs(column, Content.season.ranks, s.rank);
                    break;
            }
        }

        /// <summary>The ranks from the first to the last, with what they give while they are held and what they bring in the end.</summary>
        private void Buffs(RectTransform column, List<Content.RankDef> all, int reached)
        {
            for (int i = all.Count - 1; i >= 0; i--)
            {
                Content.RankDef r = all[i];
                bool held = i < reached;
                RectTransform row = Kit.Plate(column, 76, 12, i == reached - 1 ? Kit.Go : held ? Kit.Plain : Kit.Shelf);
                Kit.Size(Kit.Label(row, Texts.Get(r.place == 1 ? "season.first" : "season.top", r.place), 20, TextAnchor.MiddleLeft, held ? Kit.Gold : Kit.Ink), 110, 50);
                RectTransform words = Kit.Size(Kit.Column(row, 1, TextAnchor.MiddleLeft), -1, -1, 1);
                Kit.Label(words, Texts.Get(held ? "season.held" : "season.buffs"), 14, TextAnchor.MiddleLeft, Kit.Dim);
                Kit.Label(words, Texts.Gives(Content, r.gives), 17);
                RectTransform end = Kit.Size(Kit.Column(row, 2, TextAnchor.MiddleLeft), 312);
                Kit.Label(end, Texts.Get("season.rewards"), 14, TextAnchor.MiddleLeft, Kit.Dim);
                Loot.Rows(end, Content, Loot.Of(Client.Rules, r.brings, Era), 3, 104);
            }
        }
    }
}
