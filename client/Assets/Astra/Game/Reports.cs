using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The window behind the envelope: both sides of the Battle Log, the Inbox, the way to the Inventory, and friends who came with one's Recruit Code. It opens
    /// where something waits, and otherwise where it was left.
    /// </summary>
    internal sealed class Reports
    {
        private const string Defences = "defences", Attacks = "attacks", Inbox = "inbox", Inventory = "inventory", Friends = "friends";
        private readonly App app;
        private string tab = Defences;
        private List<LogEntry> log = new();
        private List<Letter> letters = new();
        private Recruits recruits;
        /// <summary>The friend whose rewards are shown.</summary>
        private long friend;
        private string typed = "";

        public Reports(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;

        public void Open() => Come(false);

        /// <summary>Back from a replay or a look at the opponent: on the page where the player was.</summary>
        private void Again() => Come(true);

        private void Come(bool again) => app.Run(async () =>
        {
            log = await Client.BattleLog();
            await Load(again ? tab : log.Any(Calls) ? Defences : Client.Letters > 0 ? Inbox : Client.Recruits > 0 ? Friends : tab);
            app.Windows.Open(Texts.Get("log"), Show);
        });

        /// <summary>To a page. The inbox and the friends are known to the server only, and the page that is open stays until they are here: a window can be laid out anew at any moment.</summary>
        private async Task Load(string to)
        {
            if (to == Inbox) letters = await Client.LoadLetters(Texts.Language);
            if (to == Friends) recruits = await Client.LoadRecruits();
            tab = to;
        }

        private void Turn(string to)
        {
            if (to == Inventory) app.Trade.Bag();
            else
                app.Run(async () =>
                {
                    await Load(to);
                    app.Windows.Rebuild(false);
                });
        }

        private void Show(RectTransform column)
        {
            int Waiting(string t) => t == Defences ? log.Count(Calls) : t == Inbox ? Client.Letters : t == Friends ? Client.Recruits : 0;
            string[] all = { Defences, Attacks, Inbox, Inventory, Friends };
            List<Key> tabs = app.Windows.Tabs(all, tab, t => Texts.Get("log." + t), Turn);
            for (int i = 0; i < all.Length; i++)
                if (Waiting(all[i]) > 0) Kit.Badge(tabs[i].transform, Waiting(all[i]).ToString());
            if (tab == Inbox) Letters(column);
            else if (tab == Friends) Recruits(column);
            else History(column);
        }

        // ---------------------------------------------------------------- battles

        private static bool Calls(LogEntry e) => e.isNew || e.award != null && !e.claimed;

        private void History(RectTransform column)
        {
            List<LogEntry> side = log.Where(e => e.attacking == (tab == Attacks)).ToList();
            if (side.Count == 0) None(column, tab == Attacks ? "log.attacks.none" : "log.defences.none");
            foreach (LogEntry e in side) Entry(column, e);
        }

        private static void None(RectTransform column, string key) => TownWindows.Note(column, Texts.Get(key), Kit.Ink, 90, TextAnchor.MiddleCenter);

        private void Entry(RectTransform column, LogEntry e)
        {
            long id = e.battleId;
            RectTransform row = Kit.Plate(column, 116, 12, Kit.Paper);
            string what = Texts.Get(e.kind == App.War ? "log.war" : e.kind == App.Strike ? "log.strike" : e.kind == App.Friendly ? "log.friendly" : e.attacking ? "log.attack" : "log.defence", e.opponent);
            string loot = e.loot.Values.Any(n => n > 0) ? "   " + Texts.Get(e.attacking ? "log.won" : "log.lost", Texts.Amounts(Content, e.loot)) : "";
            RectTransform words = Kit.Size(Kit.Column(row, 2, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            if (e.isNew)
            {
                words.GetComponent<VerticalLayoutGroup>().padding.left = 26; // the mark stands before the words
                Kit.Badge(row, "!", "badge", 0, over: -2).transform.parent.gameObject.AddComponent<LayoutElement>().ignoreLayout = true;
            }
            TownWindows.Named(words, what, 19);
            string medals = e.ratingChange != 0 ? "   " + Texts.Count(Math.Abs(e.ratingChange), "medals", BattleWindows.Signed(e.ratingChange)) : "";
            string triumph = e.triumph != 0 ? "   " + Texts.Get("season.triumph", BattleWindows.Signed(e.triumph)) : "";
            Kit.Label(words, Texts.Percent(e.percent) + loot + medals + triumph, 15, TextAnchor.MiddleLeft, Kit.Brown);
            Kit.Label(words, Texts.Get("ago", Texts.Time(app.Client.Now - e.at)), 14, TextAnchor.MiddleLeft, Kit.Faded);
            if (e.award != null) Kit.Label(words, Texts.Get("log.award", Texts.Amounts(Content, e.award)), 16, TextAnchor.MiddleLeft, e.claimed ? Kit.Faded : Kit.Rust);

            RectTransform right = Kit.Size(Kit.Column(row, 6, TextAnchor.MiddleRight), 436);
            RectTransform upper = Kit.Size(Kit.Row(right, 4, TextAnchor.MiddleRight), 436, 40);
            Kit.Size(Kit.Button(upper, Texts.Get("log.troops"), () => Troops(id), null, null, 15), 190, 40).name = "Button troops " + id;
            foreach ((Pic picture, _, bool won) in Medals.Of(Content, e.percent, e.quick, e.coreFelled)) Kit.Size(Kit.Whole(upper, won ? picture : Icons.Of("sign/star-slot")), 36, 36);
            RectTransform ways = Kit.Size(Kit.Row(right, 6, TextAnchor.MiddleRight), 436, 48);
            List<Button> all = new();
            void Way(string key, Action go, Skin skin = null) => all.Add(Kit.Button(ways, Texts.Get(key), go, skin, null, 15));
            if (e.award != null && !e.claimed) Way("claim", () => app.Mind(new[] { new Content.RewardDef { loot = e.award } }, () => Award(e)), Kit.Go);
            if (e.revenge) Way("log.revenge", () => app.Revenge(id), Kit.Warn);
            if (e.rival != 0) Way("war.look", () => app.VisitTown(e.rival, false, Again));
            if (app.Client.Membership != null) Way("replay.share", () => Share(id));
            Way("replay", () => app.WatchReplay(id, Again));
            foreach (Button b in all) Kit.Size(b, Mathf.Min(116, (436 - 6 * (all.Count - 1)) / all.Count), 48);
        }

        /// <summary>Everybody and every tactic that was sent into this battle. The record tells that, and it is fetched only if somebody asks.</summary>
        private void Troops(long id) => app.Run(async () =>
        {
            const int Beside = 10;
            Replay r = await Client.LoadReplay(id);
            BattleRecord record = r.record;
            List<(Pic look, int n)> all = Enumerable.Range(0, record.army.Count).Select(i => (u: record.unitStats[record.army[i].stat], of: Nations.Worn(record, record.army[i]), n: r.Sent(i))).Where(x => x.n > 0)
                .GroupBy(x => Nations.UnitName(Content, x.of, x.u.type, x.u.level))
                .Select(g => (Nations.UnitPicture(g.First().of, g.First().u.type, g.First().u.level), g.Sum(x => x.n))).ToList();
            all.AddRange(record.tactics.Select((t, i) => (Loot.Tactic(Content.Tactic(t.type)), r.Given(Order.INVOKE, i))).Where(x => x.Item2 > 0));
            app.Windows.Tell(Texts.Get("log.troops"), column =>
            {
                for (int i = 0; i < all.Count; i += Beside)
                {
                    RectTransform row = Kit.Size(Kit.Row(column, 4, TextAnchor.MiddleCenter), -1, 92);
                    foreach ((Pic look, int n) in all.Skip(i).Take(Beside)) Aftermath.Kind(row, look, n, 76);
                }
            });
        });

        private void Award(LogEntry e) => app.Run(async () =>
        {
            await app.Client.ClaimAward(e.battleId);
            e.claimed = true;
            app.Received(Client.Shown.cargo);
            app.Windows.Rebuild();
        });

        /// <summary>The alliance may watch this battle from now on.</summary>
        internal void Share(long id) => app.Run(async () =>
        {
            await app.Client.AllianceDo("share", new AllianceRequest { target = id });
            app.Overlay.Notice(Texts.Get("replay.shared"));
        });

        // ---------------------------------------------------------------- letters

        private void Letters(RectTransform column)
        {
            if (letters.Count == 0) None(column, "inbox.none");
            foreach (Letter l in letters)
            {
                Bag gift = l.gift == null ? new Bag() : Loot.Of(Client.Rules, l.gift, Client.Rules.Era(Client.Shown));
                RectTransform row = Kit.Plate(column, 100, 14, Kit.Paper);
                Kit.Size(Kit.Whole(row, gift.Count > 0 ? Loot.Picture(Content, Loot.Of(Content, gift).Last().id) : Icons.Of(l.from.Length > 0 ? "building/alliancegate" : "sign/scroll")), 80, 80);
                RectTransform words = l.from.Length > 0 ? TownWindows.Words(row, Texts.Get("inbox.from", l.from), Texts.Get("shout." + l.text)) : TownWindows.Words(row, l.title, l.text);
                if (gift.Count > 0) Loot.Row(words, Content, gift, 30, Kit.Brown);
                Kit.Label(words, Texts.Get("ago", Texts.Time(Client.Now - l.at)), 14, TextAnchor.MiddleLeft, Kit.Faded).gameObject.SetActive(l.at > 0);
                Kit.Size(Kit.Button(row, Texts.Get(gift.Count > 0 ? "claim" : "ok"), () => app.Mind(l.gift == null ? new Content.RewardDef[0] : new[] { l.gift }, () => Take(l)), gift.Count > 0 ? Kit.Go : Kit.Plain), 116, 56).name = "Button letter " + l.id;
            }
        }

        private void Take(Letter l) => app.Run(async () =>
        {
            Bag gift = await Client.OpenLetter(l.id);
            letters.Remove(l);
            app.Windows.Rebuild();
            if (gift.Count > 0) app.Received(gift);
        });

        // ---------------------------------------------------------------- friends

        private void Recruits(RectTransform column)
        {
            Content.RecruitsDef def = Content.recruits;
            if (recruits.open) // at the top: a phone's keyboard hides the lower half
            {
                RectTransform enter = Kit.Plate(column, 76);
                TownWindows.Words(enter, Texts.Get("recruits.have"), Texts.Get("recruits.have.how"));
                Kit.Size(Kit.Input(enter, Texts.Get("recruits.type"), typed, 12, s => typed = s), 230, 50);
                Kit.Size(Kit.Button(enter, Texts.Get("ok"), Enter, Kit.Go), 90, 56).name = "Button enter code";
            }
            RectTransform own = Kit.Plate(column, 76);
            TownWindows.Words(own, Texts.Get("recruits.code", recruits.code), Texts.Get("recruits.count", recruits.friends.Count, def.friends));
            Kit.Size(Kit.Button(own, Texts.Get("recruits.recruit"), Invite, Kit.Go), 160, 56);
            TownWindows.Note(column, Texts.Get("recruits.how", Texts.Age(Content, def.era), def.days, Texts.Age(Content, def.rewards[^1].from)), null, 66);
            Recruit chosen = recruits.friends.Find(f => f.account == friend) ?? recruits.friends.Find(f => def.rewards.Any(r => Ready(f, r))) ?? recruits.friends.FirstOrDefault();
            for (int i = 0; i < recruits.friends.Count; i += 5)
                TownWindows.Choice(column, recruits.friends.Skip(i).Take(5).Select(f => f.account.ToString()), chosen?.account.ToString(), Named, id =>
                {
                    friend = long.Parse(id);
                    app.Windows.Rebuild();
                }, 156, 16);
            TownWindows.Heading(column, chosen == null ? Texts.Get("recruits.rewards") : Texts.Get("recruits.rewards.of", chosen.name, Texts.Age(Content, chosen.era)));
            foreach (Content.TierDef r in def.rewards)
            {
                bool reached = chosen != null && chosen.era >= r.from;
                RectTransform row = Kit.Plate(column, 56, 10, reached ? Kit.Plain : Kit.Shelf);
                Kit.Size(Kit.OneLine(Kit.Label(row, Texts.Age(Content, r.from), 18, TextAnchor.MiddleLeft, reached ? Kit.Gold : Kit.Ink)), 150, 40);
                Loot.Row(Kit.Size(Kit.Row(row, 0), -1, 40, 1), Content, Loot.Of(Client.Rules, r.brings, Client.Rules.Era(Client.Shown)), 32, null, 480);
                if (chosen == null) continue;
                if (Ready(chosen, r)) Kit.Size(Kit.Button(row, Texts.Get("claim"), () => app.Mind(new[] { r.brings }, () => Claim(chosen, r.from)), Kit.Go, null, 17), 110, 44).name = "Button claim " + r.from;
                else if (reached) Kit.Size(Kit.Label(row, Texts.Get("events.taken"), 15, TextAnchor.MiddleCenter, Kit.Dim), 110, 44);
                else Kit.Size(Kit.Picture(row, Icons.Of("sign/lock")), 30, 30);
            }
        }

        private static bool Ready(Recruit f, Content.TierDef r) => f.era >= r.from && !f.claimed.Contains(r.from);

        private string Named(string account)
        {
            Recruit f = recruits.friends.Find(x => x.account.ToString() == account);
            int waiting = Content.recruits.rewards.Count(r => Ready(f, r));
            return f.name + (waiting > 0 ? "   (" + waiting + ")" : "");
        }

        private void Invite()
        {
            if (!Phone.Share(Texts.Get("recruits.recruit"), Texts.Get("recruits.invite", recruits.code))) app.Overlay.Notice(Texts.Get("copied"));
        }

        private void Enter()
        {
            if (typed.Trim().Length == 0) app.Overlay.Notice(Texts.Get("recruits.have.how"));
            else
                app.Run(async () =>
                {
                    await Client.EnterRecruitCode(typed.Trim());
                    typed = "";
                    recruits.open = false;
                    app.Windows.Rebuild();
                    app.Overlay.Notice(Texts.Get("recruits.entered"));
                });
        }

        private void Claim(Recruit f, int era) => app.Run(async () =>
        {
            Bag got = await Client.ClaimRecruit(f.account, era);
            f.claimed.Add(era);
            app.Windows.Rebuild();
            app.Received(got);
        });
    }
}
