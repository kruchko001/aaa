using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The window of the alliance. Only the server knows these things: a tab shows what was loaded last, loads it again
    /// after everything the player does, and quietly now and then while it is open. This part holds what is common to all
    /// tabs, the news, the members and the perks; troops, laws and the World War have files of their own.
    /// </summary>
    internal sealed partial class AllianceWindows
    {
        public const int Council = 1, CoLeader = 2, Leader = 3, Emblems = 12, MostMedals = 10_000;
        private const float Again = 30, WarAgain = 20; // the client itself asks for the board, more often, for as long as it is told to Watch
        private static readonly string[] Tabs = { "board", "members", "troops", "war", "glory", "laws", "help", "perks" };
        private static readonly string[] Signs = { "sign/shield", "sign/raid", "sign/laurel", "sign/flag" };
        private static readonly Color[] Fields = { new(0.18f, 0.6f, 0.5f), new(0.78f, 0.32f, 0.29f), new(0.35f, 0.42f, 0.78f) };
        private readonly App app;
        private Alliance hall;
        private List<AllianceRow> found = new();
        private string tab = Tabs[0], sought = "", named = "", most = "", least = "", needed = "", motto = "";
        private const int LongestMotto = 80;
        private static readonly Regex Name = new(@"^[\p{L}\p{N}][\p{L}\p{N} '\-]{1,22}[\p{L}\p{N}]$");
        private int emblem;
        private float next;
        private bool loading;
        /// <summary>So many entries of the board are laid out, for each one takes its time. Whoever scrolls back to the last of them sees more.</summary>
        private int seen = Few;
        private const int Few = 40;
        private bool fetching;
        private float refetch;
        /// <summary>What stands in the field for a message and has not been sent.</summary>
        private string written = "";
        private const int LongestChat = 160;
        /// <summary>The room for the words of a message, a little less than there is.</summary>
        private const float ChatWide = 520;

        public AllianceWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Content.AllianceDef Alliances => app.Client.Content.alliances;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;

        // ---------------------------------------------------------------- parts

        private static RectTransform Shelf(RectTransform column, float height, Skin skin = null) => Kit.Plate(column, height, 10, skin);

        private static RectTransform Words(RectTransform row, string name, string under, Color? c = null)
        {
            RectTransform words = Kit.Size(Kit.Column(row, 1, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, name, 20, TextAnchor.MiddleLeft, c);
            if (under.Length > 0) Kit.Label(words, under, 15, TextAnchor.MiddleLeft, Kit.Dim);
            return words;
        }

        private static void Note(RectTransform column, string text, float height = 40, Color? c = null) =>
            TownWindows.Note(column, text, c, height, TextAnchor.MiddleCenter);

        private static void Emblem(Transform parent, int which, float size)
        {
            Image field = Kit.Size(Kit.Panel(parent, Fields[which / Signs.Length % Fields.Length], false), size, size);
            Kit.Fill(Kit.Picture(field.transform, Icons.Of(Signs[which % Signs.Length])).rectTransform, 6, 6, 6, 6);
        }

        private bool Needs(int standing) => hall.standing >= standing;

        /// <summary>For the red number: so much waits in the alliance for this player, and only what they can do something about.</summary>
        public int Waiting(Membership p) => p.asks + (Donable.Any() ? p.calls : 0) + (Rules.Standing(Village, Laws.PARLIAMENT) ? p.helps : 0);

        // ---------------------------------------------------------------- asking the server

        /// <summary>Tells the server, then shows what has become of it. What was typed for it is kept until it has been done.</summary>
        private void Do(string verb, AllianceRequest q = null, string sound = "tap", string said = null, Action done = null) => app.Run(async () =>
        {
            try
            {
                await Client.AllianceDo(verb, q ?? new AllianceRequest());
            }
            catch (RequestFailed)
            {
                next = 0; // perhaps somebody else was faster: what is so now is shown at once
                throw;
            }
            done?.Invoke();
            App.Sound.Play(sound);
            if (said != null) app.Overlay.Notice(said);
            await Afterwards(Load);
            Refresh();
        });

        /// <summary>After something has been done. It is done even if this answer gets lost: then the window asks once more by itself.</summary>
        private async Task Afterwards(Func<Task> load)
        {
            try
            {
                await load();
            }
            catch (RequestFailed)
            {
                next = 0;
            }
        }

        /// <summary>Shows what has changed: in the window that is open, or in this one if a question has closed it.</summary>
        private void Refresh()
        {
            if (app.Windows.IsOpen) app.Windows.Rebuild();
            else app.Windows.Open(Texts.Get("membership"), Show);
        }

        /// <summary>The alliance itself, and what the open tab shows besides.</summary>
        private async Task Load()
        {
            next = Time.unscaledTime + (tab == "war" ? WarAgain : Again);
            if (Client.Membership == null)
            {
                hall = null;
                war = null;
                asked = false;
                book = null;
                int.TryParse(most, out int medals);
                int.TryParse(least, out int glory);
                found = Rules.GuestRoom(Village) == 0 ? new List<AllianceRow>() : await Client.FindAlliances(sought, medals, glory);
                return;
            }
            hall = await Client.LoadAlliance();
            if (tab == "laws") book = await Client.LoadLaws();
            if (tab == "war") await LoadWar();
        }

        private async void LoadQuietly()
        {
            Client.Watch();
            if (loading || Time.unscaledTime < next || Client.State != Connection.Online) return;
            loading = true;
            string shown = tab;
            try
            {
                await Load();
                app.Windows.MarkDirty();
            }
            catch (RequestFailed)
            {
                next = Time.unscaledTime + Again;
            }
            finally
            {
                loading = false;
                if (tab != shown) next = 0; // another tab was opened meanwhile, which needs something else
            }
        }

        // ---------------------------------------------------------------- the window

        public void Open(string show = null)
        {
            if (show != null) Turn(show);
            seen = Few;
            app.Run(async () =>
            {
                await Load();
                app.Windows.Open(Texts.Get("membership"), Show);
            });
        }

        /// <summary>To another tab. What it needs is asked for at once.</summary>
        private void Turn(string to)
        {
            tab = to;
            next = 0;
            seen = Few;
            Lay(0);
        }

        private void Show(RectTransform column)
        {
            app.Windows.Live(LoadQuietly);
            if (hall == null || Client.Membership == null)
            {
                Outside(column);
                return;
            }
            RectTransform head = Shelf(column, 84, Kit.Night);
            Emblem(head, hall.row.emblem, 68);
            if (tab == "glory") app.Encyclopedia.Explains("glory");
            else if (tab == "laws") app.Encyclopedia.Explains("laws");
            else app.Encyclopedia.Explains("war", tab == "perks" ? "alliance-levels" : "war-overview");
            Words(head, hall.row.name, Texts.Get("membership.head", hall.row.level, Division(Content, hall.row.glory), Texts.Number(hall.row.glory), hall.row.wins, hall.draws, hall.losses, Texts.Number(hall.row.medals)));
            Kit.Size(Kit.Picture(head, Badge(Content, hall.row.glory)), 72, 72);
            app.Windows.Tabs(Tabs, tab, t => Texts.Get("membership.tab." + t), t =>
            {
                Turn(t);
                app.Windows.Rebuild(false);
            });
            switch (tab)
            {
                case "members": Members(column); break;
                case "troops": Troops(column); break;
                case "war": WarTab(column); break;
                case "glory": GloryTab(column); break;
                case "laws": LawTab(column); break;
                case "help": HelpTab(column); break;
                case "perks": Perks(column); break;
                default: Board(column); break;
            }
        }

        // ---------------------------------------------------------------- without an alliance

        private void Outside(RectTransform column)
        {
            if (Rules.GuestRoom(Village) == 0)
            {
                NoGate(column);
                return;
            }
            if (Gift("membership.first") is { } first) Note(column, first, 34, Kit.Gold);
            RectTransform make = Shelf(column, 64);
            Kit.Size(Kit.Input(make, Texts.Get("membership.name"), named, 24, s => named = s), 330, 50);
            Button sign = Kit.Size(Kit.Button(make, "", () =>
            {
                emblem = (emblem + 1) % Emblems;
                app.Windows.Rebuild();
            }, new Skin(Fields[emblem / Signs.Length]), Icons.Of(Signs[emblem % Signs.Length])), 54, 50);
            sign.name = "Button emblem";
            Kit.Size(Kit.Label(make, Texts.Amounts(Content, Alliances.foundingCost), 16, TextAnchor.MiddleRight), -1, 50, 1);
            Kit.Size(Kit.Button(make, Texts.Get("membership.found"), () =>
            {
                if (Name.IsMatch(named.Trim())) app.Haste.Afford(Alliances.foundingCost, crowns =>
                    Do("found", new AllianceRequest { name = named.Trim(), emblem = emblem, motto = motto.Trim(), language = Texts.Language, crowns = crowns }, "claim", Gift("quest.claimed")));
                else app.Overlay.Notice(Texts.Get("membership.wrongName"), true); // the server refuses it too
            }, Kit.Go), 130, 50);
            Kit.Size(Kit.Input(Shelf(column, 60), Texts.Get("membership.motto"), motto, LongestMotto, s => motto = s), -1, 48, 1);

            RectTransform seek = Shelf(column, 64);
            Kit.Size(Kit.Input(seek, Texts.Get("membership.seek"), sought, 24, s => sought = s), 270, 50);
            Kit.Size(Kit.Input(seek, Texts.Get("membership.most"), most, 6, s => most = s), 180, 50).contentType = InputField.ContentType.IntegerNumber;
            Kit.Size(Kit.Input(seek, Texts.Get("membership.least"), least, 6, s => least = s), 170, 50).contentType = InputField.ContentType.IntegerNumber;
            Kit.Size(Kit.Button(seek, Texts.Get("membership.find"), () => app.Run(async () =>
            {
                await Load();
                app.Windows.Rebuild(false);
            })), 130, 50);
            if (found.Count == 0) Note(column, Texts.Get("membership.none"), 70);
            foreach (AllianceRow a in found)
            {
                RectTransform row = Shelf(column, 72);
                Emblem(row, a.emblem, 54);
                Words(row, a.name, About(a));
                Kit.Size(Kit.Button(row, Texts.Get(a.doors == "open" ? "membership.join" : "membership.ask"), () => Join(a), Kit.Go), 130, 52);
            }
        }

        private string About(AllianceRow a) => Texts.Get("membership.row", a.level, a.members, Alliances.members, Division(Content, a.glory)) +
            (a.minRating > 0 ? "   " + Texts.Get("membership.from", Texts.Number(a.minRating)) : "") +
            (Speaks(a).Length > 0 ? "   " + Speaks(a) : "") + (string.IsNullOrEmpty(a.motto) ? "" : "   " + a.motto);

        private static string Speaks(AllianceRow a) => Texts.Languages().Find(l => l.id == a.language).name ?? "";

        private void Join(AllianceRow a) =>
            Do("join", new AllianceRequest { target = a.id }, "claim", a.doors == "open" ? Gift("quest.claimed") : Texts.Get("membership.asked", a.name));

        /// <summary>A sentence about what the first alliance brings, or nothing for whoever has been in one.</summary>
        private string Gift(string key) => Village.stats.Or("joined", 0) > 0 ? null : Texts.Get(key, Texts.Amounts(Content, Alliances.firstGift));

        /// <summary>What only allies do, the World War or the Tournament of Glory, for the buttons of the town. Whoever is in no alliance reads what it is and finds the way to one.</summary>
        public void Together(string what)
        {
            if (Client.Membership != null)
            {
                Open(what);
                return;
            }
            bool fight = what == "war";
            app.Windows.Open(Texts.Get(fight ? "membership.tab.war" : "glory"), column =>
            {
                Note(column, fight ? Texts.Get("war.alone") : Texts.Get("glory.alone", Texts.Number(new Glory(Content).From(1))), 96, Kit.Ink);
                if (Rules.GuestRoom(Village) == 0)
                {
                    NoGate(column);
                    return;
                }
                Kit.Size(Kit.Picture(Kit.Size(Kit.Row(column, 0, TextAnchor.MiddleCenter), -1, 190), Icons.Of(fight ? "sign/visit" : "sign/glory")), 150, 150);
                Kit.Size(Kit.Button(Kit.Size(Kit.Row(column, 10, TextAnchor.MiddleCenter), -1, 70), Texts.Get("season.tab.alliances"), () => Open(), Kit.Go), 220, 58);
            });
        }

        /// <summary>Allies meet at the Alliance Gate. As long as it lies in ruins there is nothing else to be done here.</summary>
        private void NoGate(RectTransform column)
        {
            const string Gate = "alliancegate";
            Village.Building gate = Village.buildings.Find(b => b.type == Gate);
            Pic look = gate == null ? app.TownWindows.Look(Content.Building(Gate), 1) : Icons.Of("scene/" + Gate + "ruin", 1, Content.Building(Gate).size);
            Kit.Size(Kit.Picture(Kit.Size(Kit.Row(column, 0, TextAnchor.MiddleCenter), -1, 190), look), 180, 180);
            Note(column, Texts.Get(gate == null ? "membership.gate" : gate.job == null ? "membership.ruin" : "membership.repair"), 90, Kit.Gold);
            Kit.Size(Kit.Button(Kit.Size(Kit.Row(column, 10, TextAnchor.MiddleCenter), -1, 70), Texts.Get(gate == null ? "build" : "show"), () =>
            {
                app.Windows.Close();
                if (gate == null) app.TownWindows.Build(Gate);
                else app.TownWindows.Choose(b => b.id == gate.id, null);
            }, Kit.Go), 220, 58);
        }

        // ---------------------------------------------------------------- the Daily Alliance

        private const string Invited = "astra.daily-alliance";
        private const float Rest = 25;
        private const long Day = 24 * 3_600_000L;
        private float rested;

        /// <summary>Once a day an alliance invites whoever is in none: after a while at home with nothing else in the way, and never in the first steps of the game.</summary>
        public void Invite(bool resting)
        {
            rested = resting ? rested + Time.unscaledDeltaTime : 0;
            if (rested < Rest) return;
            rested = 0;
            if (Client.Membership != null || Client.State != Connection.Online || Rules.GuestRoom(Village) == 0 || app.Quests.Guide() != null) return;
            int today = (int)(Client.Now / Day);
            if (PlayerPrefs.GetInt(Invited, 0) == today) return;
            PlayerPrefs.SetInt(Invited, today); // asked once, whatever the answer
            Look();

            async void Look()
            {
                try
                {
                    List<AllianceRow> daily = await Client.DailyAlliance();
                    if (daily.Count > 0 && app != null && app.Resting && Client.Membership == null) Daily(daily[0]);
                }
                catch (RequestFailed)
                {
                    // tomorrow is another day
                }
            }
        }

        private void Daily(AllianceRow a) => app.Windows.Open(Texts.Get("daily.alliance"), column =>
        {
            RectTransform middle = Kit.Size(Kit.Row(column, 0, TextAnchor.MiddleCenter), -1, 150);
            Emblem(middle, a.emblem, 130);
            Kit.Size(Kit.Label(column, a.name, 30, TextAnchor.MiddleCenter, Kit.Gold), -1, 46);
            Note(column, About(a), 34, Kit.Ink);
            Note(column, Texts.Get("daily.alliance.how"), 90);
            if (Gift("membership.first") is { } first) Note(column, first, 34, Kit.Gold);
            RectTransform foot = app.Windows.Foot();
            Kit.Size(Kit.Button(foot, Texts.Get("later"), app.Windows.Close), 200, 60);
            Kit.Size(Kit.Button(foot, Texts.Get("daily.alliance.more"), () => Open(), Kit.Plain), 240, 60);
            Kit.Size(Kit.Button(foot, Texts.Get("membership.join"), () =>
            {
                app.Windows.Forget(); // what comes of it is shown in the window of the alliance
                Join(a);
            }, Kit.Go), 200, 60);
        });

        // ---------------------------------------------------------------- news, members, perks

        private void Board(RectTransform column)
        {
            RectTransform write = Kit.Size(Kit.Row(column, 10), -1, 50); // first of all: a phone's keyboard covers the lower half of the screen
            // not with onSubmit: on Android the back button would send too
            Kit.Size(Kit.Input(write, Texts.Get("chat.write"), written, LongestChat, s => written = s), -1, 50, 1);
            Kit.Size(Kit.Button(write, Texts.Get("chat.send"), Chat, Kit.Go), 130, 50);
            Warn(column);
            foreach (Asking a in hall.asks)
            {
                RectTransform row = Shelf(column, 60, Kit.Plain);
                Words(row, Texts.Get("membership.asks", a.name), Texts.Age(Content, a.era) + "   " + Texts.Get("medals", Texts.Number(a.rating)));
                Kit.Size(Kit.Button(row, Texts.Get("membership.accept"), () => Do("accept", new AllianceRequest { target = a.account }), Kit.Go), 110, 46);
                Kit.Size(Kit.Button(row, Texts.Get("no"), () => Do("refuse", new AllianceRequest { target = a.account }), Kit.Warn), 80, 46);
            }
            RectTransform say = Kit.Size(Kit.Row(column, 10), -1, 40);
            Kit.Size(Kit.Label(say, Texts.Get("membership.say"), 18, TextAnchor.MiddleLeft, Kit.Dim), -1, 40, 1);
            Kit.Size(Kit.Button(say, Texts.Get("chat.quick"), () => app.Windows.Over(Texts.Get("chat.quick"), Quick), Kit.Plain, null, 16), 196, 38);
            if (Needs(CoLeader)) Kit.Size(Kit.Button(say, Texts.Get("membership.mail"), () => app.Windows.Over(Texts.Get("membership.mail"), Mail), Kit.Plain, null, 16), 196, 38);
            Challenges(column);
            Client.ReadBoard();
            IReadOnlyList<News> all = Client.Board;
            app.Windows.Live(() => GoBack(all.Count));
            foreach (News n in all.Take(seen))
            {
                if (n.kind == "chat")
                {
                    Message(column, n);
                    continue;
                }
                string about = n.kind.StartsWith("law") ? Content.Law(n.other)?.name ?? n.other : n.kind is "gauntlet" or "fades" ? Place(Content, (int)n.n)
                    : n.kind == "challenge" ? Texts.Get("friendly." + n.other) : n.other;
                string text = n.kind == "say" ? Texts.About(n.who, Texts.Get("shout." + n.n))
                    : Texts.Get("news." + n.kind, n.who, about, n.n, Texts.Get("standing." + Math.Clamp(n.n, 0, Leader)));
                RectTransform row = Shelf(column, 40);
                app.Windows.Entry(n.id, row);
                Kit.Size(Kit.Label(row, text, 17, TextAnchor.MiddleLeft, n.kind == "say" ? Kit.Ink : Kit.Dim), -1, 30, 1);
                if (n.kind == "replay") Kit.Size(Kit.Button(row, Texts.Get("replay"), () => app.WatchReplay(n.n, () => Open("board")), null, null, 15), 116, 34);
                Kit.Size(Kit.Label(row, Texts.Get("ago", Texts.Time(Client.Now - n.at)), 14, TextAnchor.MiddleRight, Kit.Dim), 130, 30);
            }
            if (Client.HiddenWriters == 0) return;
            RectTransform shy = Kit.Size(Kit.Row(column, 10), -1, 46);
            Kit.Size(Kit.Label(shy, Texts.Get("chat.hidden", Client.HiddenWriters), 16, TextAnchor.MiddleLeft, Kit.Dim), -1, 40, 1);
            Kit.Size(Kit.Button(shy, Texts.Get("chat.show"), Client.HideNobody, Kit.Plain, null, 16), 196, 40);
        }

        /// <summary>At the end of what is laid out more of the board follows, first what this device has and then what the server has. Back at the beginning it becomes short again.</summary>
        private async void GoBack(int all)
        {
            if (!app.Windows.AtEnd)
            {
                if (app.Windows.AtStart) seen = Few;
                return;
            }
            if (seen < all)
            {
                seen += Few;
                app.Windows.MarkDirty();
                return;
            }
            if (fetching || !Client.OlderNews || Client.State != Connection.Online || Time.unscaledTime < refetch) return;
            fetching = true;
            try
            {
                await Client.LoadOlderNews();
            }
            catch (RequestFailed)
            {
                refetch = Time.unscaledTime + Again;
            }
            finally
            {
                fetching = false;
            }
        }

        private void Quick(RectTransform column) => Phrases(column, k =>
        {
            app.Windows.Close();
            Do("say", new AllianceRequest { count = k });
        });

        private void Chat()
        {
            string words = written.Trim();
            if (words.Length == 0) return;
            app.Run(async () =>
            {
                await Client.AllianceDo("chat", new AllianceRequest { name = words });
                written = ""; // what was refused stays there, to be sent later
                App.Sound.Play("tap");
                Refresh();
            });
        }

        /// <summary>Something a member has written, as high as its words need. It is shown as plain text, whatever stands in it.</summary>
        private void Message(RectTransform column, News n)
        {
            RectTransform row = Shelf(column, 40);
            app.Windows.Entry(n.id, row);
            RectTransform words = Kit.Size(Kit.Column(row, 1, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, n.who, 15, TextAnchor.MiddleLeft, n.n == Client.Account ? Kit.Dim : Kit.Gold);
            Text text = Kit.Label(words, n.words, 18);
            float high = text.cachedTextGeneratorForLayout.GetPreferredHeight(n.words, text.GetGenerationSettings(new Vector2(ChatWide, 0))) / text.pixelsPerUnit;
            Kit.Size(row, -1, high + 40);
            Kit.Size(Kit.Label(row, Texts.Get("ago", Texts.Time(Client.Now - n.at)), 14, TextAnchor.MiddleRight, Kit.Dim), 130, 30);
            bool mine = n.n == Client.Account;
            Kit.Size(Kit.Button(row, mine ? Texts.Get("chat.delete") : "...", () =>
            {
                if (mine) Do("unsay", new AllianceRequest { target = n.id });
                else app.Windows.Over(n.who, c => About(c, n));
            }, Kit.Plain, null, 15), 92, 38);
        }

        /// <summary>What can be done about somebody else's message.</summary>
        private void About(RectTransform column, News n)
        {
            if (hall == null) // thrown out while the message was open
            {
                Note(column, Texts.Reason("NO_ALLIANCE"), 90);
                return;
            }
            Kit.Size(Kit.Label(column, n.words, 19, TextAnchor.MiddleCenter), -1, 110);
            Note(column, Texts.Get("chat.how"), 80);
            RectTransform foot = app.Windows.Foot();
            Kit.Size(Kit.Button(foot, Texts.Get("chat.hide"), () =>
            {
                app.Windows.Close();
                Client.Hide(n.n);
            }, Kit.Plain), 200, 60);
            int theirs = hall.members.Find(m => m.account == n.n)?.standing ?? -1;
            if (Needs(CoLeader) && theirs < hall.standing) Kit.Size(Kit.Button(foot, Texts.Get("chat.delete"), () =>
            {
                app.Windows.Close();
                Do("unsay", new AllianceRequest { target = n.id });
            }, Kit.Plain), 160, 60);
            Kit.Size(Kit.Button(foot, Texts.Get("chat.report"), () =>
            {
                app.Windows.Close();
                Do("complain", new AllianceRequest { target = n.id }, "tap", Texts.Get("chat.reported"));
            }, Kit.Warn), 160, 60);
        }

        /// <summary>The ready-made calls: for a quick word without typing, and in every reader's own language.</summary>
        private void Phrases(RectTransform column, Action<int> say)
        {
            for (int i = 1; i <= Alliances.shouts; i += 4)
            {
                RectTransform row = Kit.Size(Kit.Row(column, 8, TextAnchor.MiddleCenter), -1, 42);
                for (int k = i; k < i + 4 && k <= Alliances.shouts; k++)
                {
                    int which = k;
                    Kit.Size(Kit.Button(row, Texts.Get("shout." + k), () => say(which), Kit.Plain, null, 15), 196, 40);
                }
            }
        }

        private void Mail(RectTransform column)
        {
            Note(column, Texts.Get("membership.mail.how"), 60, Kit.Ink);
            Phrases(column, k =>
            {
                app.Windows.Close();
                Do("mail", new AllianceRequest { count = k }, "tap", Texts.Get("membership.mailed"));
            });
        }

        /// <summary>
        /// Friendly Challenges: whoever posts one lets everybody in the alliance attack a copy of the town, or of the War Base. Nobody loses
        /// anything by it. One's own can be taken back, or replaced by another one.
        /// </summary>
        private void Challenges(RectTransform column)
        {
            RectTransform own = Shelf(column, 68, Kit.Plain);
            Challenge mine = hall.challenges.Find(c => c.account == hall.me);
            Words(own, Texts.Get("friendly"), mine == null ? Texts.Get("friendly.how") : Texts.Get("friendly.mine", Texts.Get(mine.war ? "friendly.war" : "friendly.home"), Texts.Time(mine.until - Client.Now)));
            void Post(string key, bool war) => Kit.Size(Kit.Button(own, Texts.Get(key), () => Do("challenge", new AllianceRequest { count = war ? 1 : 0 }, "horn"), Kit.Go, null, 16), 142, 50);
            if (mine != null) Kit.Size(Kit.Button(own, Texts.Get("friendly.withdraw"), () => Do("withdraw"), Kit.Warn, null, 16), 116, 50);
            else
            {
                Post("friendly.home", false);
                if (Rules.Standing(Village, WarBase.POST)) Post("friendly.war", true);
            }
            foreach (Challenge c in hall.challenges.Where(c => c != mine))
            {
                RectTransform row = Shelf(column, 62);
                Words(row, c.name + "   " + Texts.Get(c.war ? "friendly.war" : "friendly.home"), Texts.Age(Content, c.era) + "   " + Texts.Get("friendly.until", Texts.Time(c.until - Client.Now)), Kit.Gold);
                Kit.Size(Kit.Button(row, Texts.Get("war.look"), () => app.VisitTown(c.account, c.war, () => Open("board")), null, null, 16), 90, 48);
                Kit.Size(Kit.Button(row, Texts.Get("war.go"), () => app.TakeUp(c.id), Kit.Warn, null, 18), 120, 48);
            }
        }

        /// <summary>A walk through the town of a member, or through the War Base.</summary>
        private void Look(Member m) => app.Windows.Over(m.name, column =>
        {
            RectTransform row = Kit.Size(Kit.Row(column, 24, TextAnchor.MiddleCenter), -1, 120);
            Kit.Size(Kit.Button(row, Texts.Get("visit.home"), () => app.VisitTown(m.account, false, () => Open("members")), Kit.Go), 300, 72);
            Kit.Size(Kit.Button(row, Texts.Get("visit.war"), () => app.VisitTown(m.account, true, () => Open("members")), Kit.Plain), 300, 72);
        });

        private void Members(RectTransform column)
        {
            Note(column, hall.members.Count + " / " + Alliances.members, 26);
            foreach (Member m in hall.members)
            {
                bool me = m.account == hall.me;
                RectTransform row = Shelf(column, 66, me ? Kit.Plain : null);
                Words(row, m.name + (m.here ? "  *" : ""), Texts.Get("standing." + m.standing) + "   " + Texts.Age(Content, m.era) + "   " + Texts.Get("medals", Texts.Number(m.rating)) + "   " +
                    Texts.Get("membership.sent", m.sent) + (m.ready ? "" : "   " + Texts.Get("membership.rests")), m.here ? Kit.Gold : Kit.Ink);
                if (me)
                {
                    Kit.Size(Kit.Button(row, Texts.Get(hall.ready ? "war.ready" : "war.rest"), () => Do("ready", new AllianceRequest { count = hall.ready ? 0 : 1 }), hall.ready ? Kit.Go : Kit.Plain, null, 16), 150, 50);
                    Kit.Size(Kit.Button(row, Texts.Get("membership.leave"), () => app.Windows.Ask(hall.row.name, Parting(), Texts.Get("membership.leave"),
                        () => Do("leave"), () => Open()), Kit.Warn, null, 16), 90, 50);
                    continue;
                }
                Kit.Size(Kit.Button(row, Texts.Get("war.look"), () => Look(m), Kit.Plain, null, 16), 72, 50).name = "Button visit " + m.name;
                if (m.standing >= hall.standing) continue;
                AllianceRequest About(int standing = -1) => new() { target = m.account, count = standing + 1 }; // the standing it is to bring them, if any: another leader may be faster
                if (m.standing + 1 < Leader) Kit.Size(Kit.Button(row, Texts.Get("membership.raise"), () => Do("raise", About(m.standing + 1)), Kit.Go, null, 16), 86, 50);
                if (hall.standing == Leader && m.standing == CoLeader) Kit.Size(Kit.Button(row, Texts.Get("membership.handover"), () => app.Windows.Ask(m.name, Texts.Get("membership.handover.sure", m.name), Texts.Get("membership.handover"),
                    () => Do("handover", About()), () => Open()), Kit.Go, null, 16), 86, 50);
                if (m.standing > 0) Kit.Size(Kit.Button(row, Texts.Get("membership.lower"), () => Do("lower", About(m.standing - 1)), Kit.Plain, null, 16), 86, 50);
                Kit.Size(Kit.Button(row, Texts.Get("membership.remove"), () => app.Windows.Ask(m.name, Removing(m.name), Texts.Get("membership.remove"),
                    () => Do("remove", About()), () => Open()), Kit.Warn, null, 16), 86, 50);
            }
            if (!Needs(Leader)) return;
            RectTransform called = Shelf(column, 60);
            Kit.Size(Kit.Input(called, Texts.Get("membership.rename"), named, 24, s => named = s), 300, 48);
            Button sign = Kit.Size(Kit.Button(called, "", () => Do("edit", Now(r => r.emblem = (r.emblem + 1) % Emblems)), new Skin(Fields[hall.row.emblem / Signs.Length]), Icons.Of(Signs[hall.row.emblem % Signs.Length])), 54, 50);
            sign.name = "Button emblem";
            Kit.Size(Kit.Label(called, "", 16), -1, 48, 1);
            Kit.Size(Kit.Button(called, Texts.Get("nation.go"), () =>
            {
                string name = named.Trim();
                if (!Name.IsMatch(name))
                {
                    app.Overlay.Notice(Texts.Get("membership.wrongName"), true);
                    return;
                }
                Do("edit", Now(r => r.name = name), done: () => named = "");
            }), 130, 48).name = "Button rename";
            RectTransform says = Shelf(column, 60);
            Kit.Size(Kit.Input(says, string.IsNullOrEmpty(hall.row.motto) ? Texts.Get("membership.motto") : hall.row.motto, motto, LongestMotto, s => motto = s), -1, 48, 1);
            Kit.Size(Kit.Button(says, Texts.Get("nation.go"), () =>
            {
                string words = motto.Trim();
                Do("edit", Now(r => r.motto = words), done: () => motto = "");
            }), 130, 48).name = "Button motto";
            RectTransform speaks = Shelf(column, 60);
            Words(speaks, Texts.Get("membership.language", Speaks(hall.row).Length > 0 ? Speaks(hall.row) : "-"), "");
            Kit.Size(Kit.Button(speaks, Texts.Get("nation.go"), () =>
            {
                List<(string id, string name, string ask, string yes)> all = Texts.Languages();
                Do("edit", Now(r => r.language = all[(all.FindIndex(l => l.id == r.language) + 1) % all.Count].id));
            }), 130, 48).name = "Button speaks";
            RectTransform doors = Shelf(column, 60);
            Words(doors, Texts.Get(hall.row.doors == "open" ? "membership.doors.open" : "membership.doors.ask"), "");
            Kit.Size(Kit.Button(doors, Texts.Get("nation.go"), () => Do("edit", Now(r => r.doors = r.doors == "open" ? "ask" : "open"))), 130, 48);
            RectTransform needs = Shelf(column, 60);
            Words(needs, Texts.Get("membership.needs", Texts.Number(hall.row.minRating)), "");
            Kit.Size(Kit.Input(needs, Texts.Get("membership.least.medals"), needed, 5, s => needed = s), 180, 48).contentType = InputField.ContentType.IntegerNumber;
            Kit.Size(Kit.Button(needs, Texts.Get("nation.go"), () =>
            {
                if (!int.TryParse(needed, out int medals)) return;
                Do("edit", Now(r => r.minRating = Math.Clamp(medals, 0, MostMedals)), done: () => needed = "");
            }), 130, 48).name = "Button medals";
        }

        /// <summary>What whoever leaves gives up: the laws, the Leader's place, the bonuses of the season, and rewards that nobody has claimed yet.</summary>
        private string Parting()
        {
            string says = Texts.Get("membership.leave.sure");
            if (hall.standing == Leader && hall.members.Count > 1) says += "\n" + Texts.Get("membership.leave.leader");
            if (Client.Season != null) says += "\n" + Texts.Get("membership.leave.season");
            if (Client.Membership is { stars: > 0 }) says += "\n" + Texts.Get("membership.leave.stars");
            return says;
        }

        /// <summary>Before somebody is removed. What they have done for an event of the alliance stays.</summary>
        private string Removing(string name)
        {
            bool runs = Client.Events.Any(e => e.phase == "active" && Content.events.list.Exists(d => d.id == e.@event && d.alliance));
            return Texts.Get("membership.remove.sure", name) + (runs ? "\n" + Texts.Get("membership.remove.event", name) : "");
        }

        /// <summary>The alliance as it is now, with one thing changed. Without a name it keeps the one it has.</summary>
        private AllianceRequest Now(Action<AllianceRequest> change)
        {
            AllianceRow row = hall.row;
            AllianceRequest all = new() { emblem = row.emblem, minRating = row.minRating, doors = row.doors, motto = row.motto ?? "", language = row.language ?? "" };
            change(all);
            return all;
        }

        private void Perks(RectTransform column)
        {
            int level = hall.row.level;
            Note(column, level < Alliances.levels.Count ? Texts.Get("membership.growth", Texts.Number(hall.xp), Texts.Number(Alliances.levels[level]), level + 1) : Texts.Get("building.highest"), 34);
            foreach (Content.PerkDef p in Alliances.perks)
            {
                RectTransform row = Shelf(column, 54, p.level <= level ? Kit.Go : null);
                Kit.Size(Kit.Label(row, p.level.ToString(), 22, TextAnchor.MiddleCenter), 44, 40);
                Words(row, p.name, p.info, p.level <= level ? Kit.Ink : Kit.Dim);
            }
        }
    }
}
