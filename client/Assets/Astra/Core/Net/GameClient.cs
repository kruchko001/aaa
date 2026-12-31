using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Threading.Tasks;
using Astra.Rules;
using Astra.Sim;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;
using Newtonsoft.Json.Serialization;

namespace Astra.Net
{
    public enum Connection
    {
        Offline,
        Connecting,
        Online,
        /// <summary>The server does not answer; actions are kept and sent again.</summary>
        Retrying,
        /// <summary>Another device has signed in. Ends only by the player's choice.</summary>
        SignedInElsewhere,
        UpdateRequired,
        /// <summary>The people who run the game have closed this town for a while.</summary>
        TownClosed,
        /// <summary>The game is being looked after. The app comes back by itself when it is over.</summary>
        Maintenance,
        /// <summary>The game is not offered where this device is.</summary>
        RegionBlocked,
        /// <summary>Something has happened that must not happen, so nothing here can be trusted any more. Final: the app begins anew.</summary>
        Stopped,
    }

    /// <summary>A request the server refused, or that never got through.</summary>
    public sealed class RequestFailed : Exception
    {
        public const string NoAnswer = "NO_ANSWER", UnknownAccount = "UNKNOWN_ACCOUNT", PhoneFull = "PHONE_FULL";
        public readonly string code;
        /// <summary>In so many milliseconds it is worth trying again, 0 if nobody knows.</summary>
        public readonly long millis;

        public RequestFailed(string code, long millis = 0) : base(code) => (this.code, this.millis) = (code, millis);
    }

    /// <summary>
    /// The client's side of the saving contract. One owner for each piece of state:
    /// - <see cref="confirmed"/> is the server's truth, replaced as a whole by every answer;
    /// - <see cref="unsent"/> are actions the server has not answered yet, kept on the device;
    /// - <see cref="Shown"/> is the truth with the unanswered actions applied on top. It is always
    ///   rebuilt from those two and never corrected by hand, so it cannot drift.
    /// Beside HTTP there is a line that stays open, if one can be had. Then the server rings when others have done something, and the app asks at once for what has rung;
    /// without a ring it looks every one and a half minutes, in case one got lost. Without a line what others do is asked for: the town every 30 seconds, with the war and
    /// the board of the alliance; those two every 20 and every 10 while the player looks at them; the town once a minute without an alliance, for then hardly anybody can do
    /// anything to it; and all of it every one and a half minutes while nobody touches the phone. Whatever is due goes out in one request, with the actions, and only what
    /// has changed comes back. Must be used from one thread.
    /// </summary>
    public sealed class GameClient
    {
        public const int Protocol = 19;
        /// <summary>Under this name the store keeps the key to the town. It must never get lost.</summary>
        public const string AccountKey = "account";
        private const string UnsentKey = "unsent", OwedKey = "owed";
        private const string ContentKey = "content", WordsKey = "words";
        private const string ReadKey = "read", HiddenKey = "hidden", TownKey = "town";
        private const string AstrayKey = "astray", RoomKey = "room";
        /// <summary>During maintenance the app looks again so often, for it may be over sooner than was said; and not every phone in the same second.</summary>
        private const int LookAgainMs = 60_000, SpreadMs = 15_000;
        /// <summary>Actions go out so long after the last one, together, but the first one waits no longer than that: the server's time counts for building and training.</summary>
        private const long PauseMs = 2_000, LongestWaitMs = 6_000;
        /// <summary>The server believes no step to be older.</summary>
        private const long LongestAgoMs = 180_000;
        private const long LookEveryMs = 30_000, AloneEveryMs = 60_000, WarEveryMs = 20_000, NewsEveryMs = 10_000;
        /// <summary>
        /// Nobody touches the phone. It has to stay well below the three minutes after which the server takes the player for gone, and below the time for which the server keeps
        /// a silent line open: a new one costs more than all it carries.
        /// </summary>
        private const long QuietEveryMs = 90_000;
        /// <summary>However often it rings, there is so long between two looks; on the board and at the war only while the player looks at them, otherwise their usual time.</summary>
        private const long RungMs = 1_000;
        /// <summary>If no line can be had, the next try comes after so long, and then after twice as long, up to the longest. One that has held for a while starts anew.</summary>
        private const long FirstLineMs = 2_000, LongestLineMs = 600_000, HeldMs = 60_000;
        /// <summary>So long after Watch the player still looks at the war or the board.</summary>
        private const long WatchedMs = 3_000;
        /// <summary>While somebody attacks the town, the player waits for the end of it.</summary>
        private const long RaidedEveryMs = 10_000;
        /// <summary>What would be due so soon is asked for along with whatever goes out now.</summary>
        private const long TogetherMs = 4_000;
        /// <summary>After this time a request that somebody waits for is not repeated any more: they choose what to do.</summary>
        private const long InsistMs = 15_000;
        private const long FirstRetryMs = 1_000;
        private const long LongestRetryMs = 30_000;
        /// <summary>For so long a request that was given up here may still reach the server.</summary>
        private const long AstrayMs = 300_000;
        /// <summary>One that waited for so long has left the phone. Without a network it fails at once, and never arrives.</summary>
        private const long LeftMs = 5_000;
        /// <summary>A battle that hangs on the server is asked for so often.</summary>
        private const long HangsEveryMs = 30_000;
        /// <summary>No answer is overtaken by so much. One that is later than that and knows less comes from a database that had to be brought back.</summary>
        private const long BroughtBackMs = 60_000;
        /// <summary>So long a request without an answer keeps its id for whoever asks for the same once more.</summary>
        private const long UnheardMs = 300_000;
        private const string Stale = "CONTENT_STALE";
        /// <summary>So many entries of the board are kept. The regular question brings so many of the newest at most, and a page of older ones so many.</summary>
        private const int BoardLength = 500, FreshLength = 40, PageLength = 100;
        /// <summary>So many answers to look at are kept, in case they are asked for again, and none that is longer.</summary>
        private const int ManyLooks = 8, LongestLook = 200_000;
        /// <summary>So often the server may fail at the same actions before they are given up.</summary>
        private const int MostServerErrors = 4;

        private readonly ITransport transport;
        private readonly ILine line;
        private readonly IStore store;
        private readonly ISteadyClock clock;
        private readonly string language;
        private readonly Func<string, string> aboard;

        private string token;
        private long seq;
        private Town confirmed;
        /// <summary>What there is to say of a town that has not come yet.</summary>
        private static readonly Town NotYet = new() { name = "" };
        private Town Known => confirmed ?? NotYet;
        private List<PlayerAction> unsent = new();
        /// <summary>What unsent steps have made: by its number here and now the one that this device had given to it. That is how later steps name it, below zero, for the server may give it yet another one.</summary>
        private readonly Dictionary<int, int> mine = new();
        private long offset;
        private long nextSend, nextWar, nextNews;
        /// <summary>When the war and the board came last.</summary>
        private long warAt = Never, newsAt = Never;
        /// <summary>Whether the last Tick saw the line open, since when, and when the next one may be opened.</summary>
        private bool lined, lining;
        /// <summary>The app has been put aside, and there was no Tick since.</summary>
        private bool resting;
        /// <summary>The player has come back, and the server has not been asked since what time it is.</summary>
        private bool back;
        private long linedAt, nextLine, linePause;
        /// <summary>This line has brought an answer; and the last one let nothing through although it was open.</summary>
        private bool proved, mute;
        private readonly Random chance = new();
        /// <summary>When the town came last, and when it is due again if nothing is done until then.</summary>
        private long lookedAt, nextLook;
        /// <summary>When the first of the actions that wait was done, and the last one.</summary>
        private long waitingSince = Never, doneAt = Never;
        private long watchedAt = Never;
        private const long Never = long.MinValue / 2;
        private bool quiet;
        /// <summary>The town as this device had it the last time, until the server has said what has changed since.</summary>
        private Town kept;
        private string keptMark;
        /// <summary>The key to a new town that this device could not keep yet.</summary>
        private Registered newcomer;
        /// <summary>A battle that is over here, while nobody knows whether the server has heard its end: whoever goes home meanwhile, or closes the app, still has it counted in full.</summary>
        private OwedBattle owed;
        /// <summary>The offer that was made last, as long as its battle has not begun.</summary>
        private Offer offered;
        /// <summary>The offer of a search whose time was over before its answer came, until there is another one for the same fee.</summary>
        private long unseen;
        private readonly Dictionary<string, (string sum, string text)> looks = new();
        private long retryDelay;
        private int serverErrors;
        private long opensAt, lookAgainAt;
        /// <summary>When the last request was sent, and when the first one that has had no answer since; 0 while the server answers.</summary>
        private long askedAt, outSince;
        /// <summary>The last Tick, and how long without one means that the app was away.</summary>
        private long ticked;
        private const long AwayMs = 5_000;
        private HashSet<long> hidden;
        private Task sending;
        private readonly List<News> board = new();
        /// <summary>The server has nothing on it that is older than its last entry here.</summary>
        private bool boardWhole = true;
        /// <summary>The alliance whose board this is, 0 for none, and the last news on it that the player has seen; -1 if this device does not know.</summary>
        private long boardOf, read = -1;
        /// <summary>The game data that already speaks the player's language.</summary>
        private Content translated;
        /// <summary>The server calls towns that are nobody's by their English names. This is what they are called here.</summary>
        private readonly Dictionary<string, string> places = new();
        /// <summary>A sign-in was tried and its outcome is unknown: sign in again before sending anything.</summary>
        private bool signInAgain;
        /// <summary>
        /// So many sign-ins of this device were given up without an answer, and when that happened for the last time. One of them may still be on its way. If the server gets it after the one
        /// that counts, it ends that session, and it is not another device that has taken over.
        /// </summary>
        private int astray;
        private long astrayAt = Never;
        /// <summary>The battle the player is about to begin, until its record is here or they are at home again. The server may have begun it, and then it is not one that was cut off.</summary>
        private long beginning;
        /// <summary>What has been asked for without ever getting an answer: the id it went out with, and when.</summary>
        private readonly Dictionary<string, (string id, long at)> unheard = new();
        /// <summary>The key to a session that has ended in this way.</summary>
        private string lapsed;
        private long settledAt = Never, settling;

        public Content Content { get; private set; }
        public VillageRules Rules { get; private set; }
        public Village Shown { get; private set; }
        public Connection State { get; private set; } = Connection.Offline;
        /// <summary>The number of the player's account, 0 before there is one.</summary>
        public long Account { get; private set; }
        public string Name => Known.name;
        public int Rating => Known.rating;
        public long ShieldUntil => Shown?.truceMs > 0 ? Now + Shown.truceMs * (100 + Rules.Bonus(Shown.nation, "shield")) / 100 // signed, and the server will say so soon
            : Known.shieldUntil;
        /// <summary>A Peace Treaty holds, or has just been signed.</summary>
        public bool Peace => Known.shieldUntil > Now || Shown?.truceMs > 0;
        /// <summary>Somebody is attacking the town. It will be over by then at the latest.</summary>
        public long RaidedUntil => Known.raidedUntil;
        /// <summary>They have only looked around so far.</summary>
        public bool Scouted => Known.scouted;
        /// <summary>In a league: from the first attack on another player on.</summary>
        public bool Placed => Known.placed;
        public int NewRaids => Known.newRaids;
        /// <summary>Letters nobody has dealt with, and rewards that recruited friends have brought.</summary>
        public int Letters => Known.letters;
        public int Recruits => Known.recruits;
        /// <summary>The player's alliance as far as the town has to know it, null without one.</summary>
        public Membership Membership => Known.membership;
        public IReadOnlyList<EventSign> Events => Known.events;
        public SeasonSign Season => Known.season;
        public int UnsentCount => unsent.Count;
        /// <summary>How the World War stands. Null while there is none, or nothing is known yet.</summary>
        public WarSign War { get; private set; }
        /// <summary>The board of the alliance as the player wants to see it, the newest first.</summary>
        public IReadOnlyList<News> Board => board.FindAll(n => n.kind != "unsaid" && !Hides(n));
        /// <summary>Messages of others which have come since the player last saw the board.</summary>
        public int Unread => read < 0 ? 0 : Board.Count(n => n.kind is "say" or "chat" && n.id > read && n.who != Name);
        /// <summary>Writers whose messages the player does not want to read. Only this device knows of it.</summary>
        public int HiddenWriters => Hidden.Count;
        /// <summary>For so long the server has not answered, 0 while it does.</summary>
        public long OutFor => outSince > 0 && State is Connection.Retrying or Connection.Connecting ? Math.Max(1, clock.Milliseconds - outSince) : 0;
        /// <summary>A request is under way.</summary>
        public bool Asking => sending != null;
        /// <summary>So many actions were given up when another device took over.</summary>
        public int GivenUp { get; private set; }
        /// <summary>How long the maintenance still lasts, 0 if nobody knows.</summary>
        public long OpensIn => opensAt == 0 ? 0 : Math.Max(0, opensAt - clock.Milliseconds);
        /// <summary>It is maintenance, and time to see whether it is over.</summary>
        public bool LookAgain => State == Connection.Maintenance && clock.Milliseconds >= lookAgainAt;
        /// <summary>Why the game has stopped.</summary>
        public string Broken { get; private set; }

        /// <summary>The one change notification: whatever a window shows, it refreshes on this.</summary>
        public event Action Changed;
        /// <summary>There is game data, or other than before.</summary>
        public event Action<Content> Learned;
        /// <summary>How many changes of the town did not fit the town that is here. The server is asked again then, and sends it whole.</summary>
        public int Misfits { get; private set; }

        /// <summary>The server refused an action that was already shown. Carries the action and the reason.</summary>
        public event Action<PlayerAction, string> TakenBack;
        /// <summary>The app was closed during this battle, or its connection was lost. It has just been counted; true if with everything that was done in it.</summary>
        public event Action<long, bool> CutOff;

        /// <param name="aboard">What the app itself has brought along, by its name: astra-content, words-de and so on. Null if there is no such thing.</param>
        /// <param name="line">Null: HTTP does everything.</param>
        public GameClient(ITransport transport, IStore store, ISteadyClock clock, string language = "en", Func<string, string> aboard = null, ILine line = null)
        {
            this.line = line;
            this.language = language;
            this.aboard = aboard ?? (_ => null);
            this.transport = transport;
            this.store = store;
            this.clock = clock;
        }

        /// <summary>Server time, carried forward by the steady clock.</summary>
        public long Now => clock.Milliseconds + offset;

        // ---------------------------------------------------------------- connecting

        /// <summary>Signs in, creating a guest account on first use. Throws RequestFailed if that is not possible now.</summary>
        public async Task Connect()
        {
            SetState(Connection.Connecting);
            signInAgain = true;
            back = false;
            try
            {
                Registered me = KeptAccount();
                if (me == null)
                {
                    if (newcomer == null) // a phone without room finds that out before a town is begun for it, and not at every start another one
                    {
                        if (!Keep(RoomKey, new string('.', 4096))) throw new RequestFailed(RequestFailed.PhoneFull);
                        store.Delete(RoomKey);
                    }
                    me = newcomer ?? await Ask<Registered>("POST", "/v1/accounts", null);
                    if (me.secret == null) throw new RequestFailed(RequestFailed.NoAnswer);
                    newcomer = me; // if there is no room for the key now, the next try does not begin yet another town
                    KeepAccount(me);
                    newcomer = null;
                }
                kept = confirmed == null ? KeptTown(me.accountId) : null;
                SessionOpened open = await OpenSession(me);
                line?.Close(); // it belongs to the last session
                token = open.token;
                Account = me.accountId;
                await LoadContent(open.contentVersion, open.contentSum);
                await LoadWords(open.words);
                signInAgain = false;
                seq = 0;
                if (confirmed == null) unsent = KeptActions(); // later on the list in here is the true one: a phone without room could not keep all of it
                foreach (PlayerAction a in unsent) a.seq = ++seq; // same ids: what had arrived before is not done twice
                if (unsent.Count > 0 && doneAt == Never) doneAt = clock.Milliseconds; // nobody knows how long the app was closed
                retryDelay = 0;
                nextWar = nextNews = 0;
                waitingSince = Never;
                long of = boardOf;
                Take(open.town);
                kept = null;
                SetState(Connection.Online);
                if (Membership != null && (of == boardOf || board.Count == 0)) Hear(open.war, open.news);
            }
            catch (RequestFailed e)
            {
                if (!Shut(e)) SetState(Connection.Offline);
                throw;
            }
            if (confirmed.openBattle != 0)
            {
                if (confirmed.openBattle != beginning) await SettleOpenBattle(confirmed.openBattle);
            }
            else if (owed == null && KeptBattle() is { } left) await SettleOpenBattle(left.battleId); // the app was closed before the answer came: the battle counts, but nobody has told the player
        }

        /// <summary>Nobody gets in for now, whatever is tried. False if it is something else.</summary>
        private bool Shut(RequestFailed e)
        {
            Connection? why = e.code switch
            {
                "UPDATE_REQUIRED" => Connection.UpdateRequired,
                "TOWN_CLOSED" => Connection.TownClosed,
                "MAINTENANCE" => Connection.Maintenance,
                "REGION_BLOCKED" => Connection.RegionBlocked,
                _ => null,
            };
            if (why == null) return false;
            if (why == Connection.Maintenance)
            {
                long now = clock.Milliseconds;
                opensAt = e.millis > 0 ? now + e.millis : 0;
                lookAgainAt = now + (e.millis > 0 ? Math.Min(e.millis, LookAgainMs) : LookAgainMs) + new Random().Next(SpreadMs);
            }
            SetState(why.Value);
            return true;
        }

        /// <summary>If the answer to Unlink was lost, nobody knows which of the two keys the server has. This is where it turns out.</summary>
        private async Task<SessionOpened> OpenSession(Registered me)
        {
            async Task<SessionOpened> With(string key)
            {
                SignIn who = new() { accountId = me.accountId, secret = key, look = new Look { war = true, news = board.Count == 0 ? 0 : board[0].id } };
                try
                {
                    return await SignIn(who);
                }
                catch (RequestFailed) when (kept is { mark: null })
                {
                    kept = null; // the town that was kept is not what it was: a whole one, then
                    store.Delete(TownKey);
                    return await SignIn(who);
                }
            }
            if (me.next == null) return await With(me.secret);
            string fits = me.secret;
            SessionOpened open;
            try
            {
                open = await With(fits);
            }
            catch (RequestFailed e) when (e.code == RequestFailed.UnknownAccount)
            {
                open = await With(fits = me.next);
            }
            Keep(AccountKey, JsonConvert.SerializeObject(new Registered { accountId = me.accountId, secret = fits })); // or both keys stay there, and one of them fits
            return open;
        }

        /// <summary>Counts as given up until the answer is here, also for the next start: the app may be closed meanwhile.</summary>
        private async Task<SessionOpened> SignIn(SignIn who)
        {
            long now = clock.Milliseconds;
            if (astrayAt == Never)
            {
                int.TryParse(store.Read(AstrayKey), out astray);
                astrayAt = now; // nobody knows how long the app was closed
            }
            NoneAstray(now);
            Keep(AstrayKey, (++astray).ToString());
            bool lost = false;
            try
            {
                return await Ask<SessionOpened>("POST", "/v1/sessions", who);
            }
            catch (RequestFailed e) when (e.code == RequestFailed.NoAnswer)
            {
                lost = clock.Milliseconds - now >= LeftMs;
                if (lost) astrayAt = clock.Milliseconds;
                throw;
            }
            finally
            {
                if (!lost) Found();
            }
        }

        /// <summary>After so long all of them have arrived or never will. What the next start would hear of them is forgotten as well.</summary>
        private void NoneAstray(long now)
        {
            if (astray == 0 || now - astrayAt < AstrayMs) return;
            astray = 0;
            store.Delete(AstrayKey);
        }

        /// <summary>One sign-in less that may still be on its way.</summary>
        private void Found()
        {
            if (--astray > 0) Keep(AstrayKey, astray.ToString());
            else store.Delete(AstrayKey);
        }

        /// <summary>The key to the town. Nobody else can give it back, so nothing goes on before it is written down.</summary>
        private void KeepAccount(Registered me)
        {
            if (!Keep(AccountKey, JsonConvert.SerializeObject(me))) throw new RequestFailed(RequestFailed.PhoneFull);
        }

        /// <summary>Keeps something for the next start. False if the phone has no room left: what the server knows as well is then not kept, and the game goes on all the same.</summary>
        private bool Keep(string key, string value)
        {
            try
            {
                store.Write(key, value);
                return true;
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                return false;
            }
        }

        /// <summary>Gives up the town this device knows, so that the next Connect begins a new one. Only by the player's choice.</summary>
        public void ForgetAccount()
        {
            store.Delete(AccountKey);
            store.Delete(UnsentKey);
            store.Delete(TownKey);
            Paid();
            unsent.Clear();
        }

        /// <summary>The town as it is here now, with its mark. The next start then has to hear only of what has changed.</summary>
        private void KeepTown()
        {
            if (confirmed?.mark == null || confirmed.mark == keptMark) return;
            string all = confirmed.all.ToString(Formatting.None);
            if (Keep(TownKey, Account + " " + confirmed.mark + " " + TownReader.Sum(all) + "\n" + all)) keptMark = confirmed.mark;
        }

        /// <summary>Null if there is none of this account, or if it is damaged.</summary>
        private Town KeptTown(long account)
        {
            string text = store.Read(TownKey) ?? "";
            int end = text.IndexOf('\n');
            string[] head = end < 0 ? Array.Empty<string>() : text.Substring(0, end).Split(' ');
            if (head.Length != 3 || head[0] != account.ToString()) return null;
            string all = text.Substring(end + 1);
            if (TownReader.Sum(all) != head[2]) return null;
            try
            {
                return new Town { mark = keptMark = head[1], all = JsonConvert.DeserializeObject<JObject>(all, Plain) };
            }
            catch (JsonException)
            {
                return null;
            }
        }

        /// <summary>The key to the town. If it cannot be read, only the player may decide to begin a new one.</summary>
        private Registered KeptAccount()
        {
            string kept = store.Read(AccountKey);
            if (string.IsNullOrEmpty(kept)) return null;
            try
            {
                if (JsonConvert.DeserializeObject<Registered>(kept) is { secret: not null } me) return me;
            }
            catch (JsonException) { }
            throw new RequestFailed(RequestFailed.UnknownAccount);
        }

        /// <summary>What had not been sent when the app was closed. If it cannot be read, it is lost: the server's town counts.</summary>
        private List<PlayerAction> KeptActions()
        {
            try
            {
                return (JsonConvert.DeserializeObject<List<PlayerAction>>(store.Read(UnsentKey) ?? "") ?? new()).Where(a => a?.id != null).ToList();
            }
            catch (JsonException)
            {
                return new();
            }
        }

        private async Task LoadContent(string version, string sum)
        {
            if (Content != null && Content.version == version) return;
            Content c = ContentAboard(sum) ?? KeptContent(version);
            if (c == null)
            {
                string fresh = await Ask("GET", "/v1/content/" + version, null);
                try { c = Content.Parse(fresh); }
                catch (JsonException) { throw new RequestFailed(RequestFailed.NoAnswer); } // not from our server
                catch (Exception) { throw new RequestFailed("MAINTENANCE"); } // of an older server, which lacks what this app needs: it is about to be updated
                Keep(ContentKey, fresh);
            }
            Content = c;
            Rules = new VillageRules(c);
            Learned?.Invoke(c);
        }

        /// <summary>The content that came with the app, if the server has the very same. Another app may have changed that file on the phone, and then it is not.</summary>
        private Content ContentAboard(string sum)
        {
            string text = aboard("astra-content");
            if (text == null || TownReader.Sum(text) != sum) return null;
            try
            {
                Content c = Content.Parse(text);
                store.Delete(ContentKey);
                return c;
            }
            catch (JsonException)
            {
                return null; // damaged
            }
        }

        /// <summary>The content this device kept. Null if it is another version, or cannot be read: an older game wrote it in another form.</summary>
        private Content KeptContent(string version)
        {
            string kept = store.Read(ContentKey);
            if (string.IsNullOrEmpty(kept)) return null;
            try
            {
                Content c = Content.Parse(kept);
                return c.version == version ? c : null;
            }
            catch (Exception)
            {
                return null; // the server has a good one
            }
        }

        /// <summary>The names of the game data in the player's language, if the server has them. Without them they are English until the next sign-in.</summary>
        private async Task LoadWords(Dictionary<string, string> versions)
        {
            if (translated == Content || versions == null || !versions.TryGetValue(language, out string version)) return;
            string head = language + " " + version + "\n", brought = aboard("words-" + language), kept = store.Read(WordsKey);
            if (brought != null && Words.Version(brought) == version) kept = head + brought;
            bool known = kept != null && kept.StartsWith(head, StringComparison.Ordinal);
            try
            {
                if (!known) kept = head + await Ask("GET", "/v1/words/" + language + "/" + version, null);
                Dictionary<string, string> words = JsonConvert.DeserializeObject<Dictionary<string, string>>(kept.Substring(head.Length));
                places.Clear();
                foreach (string name in Content.missions.Select(m => m.name).Concat(Content.bots.Select(b => b.name)).Concat(Content.alliances.bands.Select(b => b.name)))
                    if (words.TryGetValue(name, out string said)) places[name] = said;
                Words.Into(Content, words);
                translated = Content;
                if (!known) Keep(WordsKey, kept);
            }
            catch (RequestFailed) { }
            catch (JsonException) { store.Delete(WordsKey); }
        }

        /// <summary>
        /// Call it while the player is at home, in no battle: if the server still holds one, its beginning or its end got lost on the way. It is brought to its end, or the army would be away
        /// until its time is up.
        /// </summary>
        public void SettleWhatHangs()
        {
            beginning = 0;
            if (State != Connection.Online || confirmed is not { openBattle: not 0 } || clock.Milliseconds - settledAt < HangsEveryMs) return;
            _ = SettleOpenBattle(confirmed.openBattle);
        }

        private sealed class OwedBattle
        {
            public long battleId;
            public OrderBatch whole;
        }

        /// <summary>The app was closed during a battle, or its end did not get through: the server settles it from the orders it has, or from all of them if they are still known here.</summary>
        private async Task SettleOpenBattle(long battleId)
        {
            if (settling == battleId) return; // the sign-in has asked, and whoever comes home asks as well: the second answer would know nothing of what the first one has paid
            (settling, settledAt) = (battleId, clock.Milliseconds);
            owed ??= KeptBattle();
            if (owed?.battleId != battleId) Paid();
            Settled s;
            try
            {
                s = await Ask<Settled>("POST", "/v1/battles/" + battleId + "/finish", owed?.whole);
            }
            catch (RequestFailed e)
            {
                if (e.code is not (RequestFailed.NoAnswer or "BUSY" or "TOO_MANY")) Paid(); // it does not take them
                return; // the server settles it by itself when its time is up
            }
            finally
            {
                settling = 0;
            }
            Take(s.town);
            bool all = owed != null && owed.whole.hash == s.outcome?.result?.hash;
            Paid();
            if (s.outcome != null) CutOff?.Invoke(battleId, all); // otherwise nobody had been sent into battle
        }

        private OwedBattle KeptBattle()
        {
            try
            {
                return JsonConvert.DeserializeObject<OwedBattle>(store.Read(OwedKey) ?? "") is { whole: { brief: not null } } kept ? kept : null;
            }
            catch (JsonException)
            {
                return null;
            }
        }

        private void Paid()
        {
            owed = null;
            store.Delete(OwedKey);
        }

        // ---------------------------------------------------------------- village actions: shown at once, confirmed later

        /// <summary>Does something in the town. Returns OK or the reason why not; nothing is sent in that case.</summary>
        public string Do(PlayerAction a)
        {
            if (Shown == null || State is not (Connection.Online or Connection.Retrying or Connection.Connecting or Connection.Offline))
                return RequestFailed.NoAnswer;
            if (Peace && Rules.goods.Signs(a)) return VillageRules.TREATY_RUNS; // the town itself does not know of its peace
            long now = Now;
            Forward(Shown, now);
            int first = Shown.nextId;
            a.made = a.more = 0;
            string code = Rules.Apply(Shown, a, now);
            if (code != VillageRules.OK) return code;
            if (Shown.nextId > first) (a.made, a.more) = (first, Shown.nextId - first - 1);
            a.id = NewId();
            a.seq = ++seq;
            a.ago = 0;
            int since = unsent.Count == 0 ? 0 : (int)Math.Min(LongestAgoMs, clock.Milliseconds - doneAt);
            foreach (PlayerAction w in unsent) w.ago = (int)Math.Min(LongestAgoMs, w.ago + since);
            doneAt = clock.Milliseconds;
            if (unsent.Count == 0) waitingSince = doneAt;
            unsent.Add(a.Named(n => mine.TryGetValue(n, out int said) ? -said : n)); // whoever asked for it goes on with the numbers that are shown
            for (int i = first; i < Shown.nextId; i++) mine[i] = i;
            Keep();
            if (State == Connection.Online) nextSend = Math.Min(nextLook, SendDue); // but a server that does not answer keeps its pause
            Changed?.Invoke();
            return VillageRules.OK;
        }

        /// <summary>What was missing for an action that Do has just refused as NOT_ENOUGH.</summary>
        public Bag Lacking(PlayerAction a) => Rules.Lacks(Shown, a, Now);

        /// <summary>Call every frame, but not while a battle runs. Sends what is due and asks the regular questions.</summary>
        public void Tick()
        {
            long now = clock.Milliseconds;
            if (now - ticked > AwayMs) Woke(now);
            ticked = now;
            resting = false;
            if (State != Connection.Online && State != Connection.Retrying) return;
            NoneAstray(now);
            if (line != null) MindTheLine(now);
            if (sending != null) return;
            if (now >= nextSend || back && State == Connection.Online) Send();
            else if (State == Connection.Online && (NewsDue(now) && (nextNews == 0 || Watched || lined) || WarDue(now) && (nextWar == 0 || Watched || lined))) Send(aside: true);
        }

        /// <summary>A line is open: the server rings if there is something.</summary>
        public bool Lined => line is { IsOpen: true };

        private void MindTheLine(long now)
        {
            if (!lined && line.IsOpen) (lined, linedAt, proved) = (true, now, false); // what was due stays due: something may have happened before it was open
            else if (lined && !line.IsOpen)
            {
                Unlined();
                if (proved && now - linedAt > HeldMs) linePause = 0; // one that opens and lets nothing through is no better than none
                LineLater(now);
            }
            if (lined)
            {
                if (sending != null) return; // the ring stays until the answer is here
                Rings rang = line.Rang();
                if ((rang & Rings.Town) != 0)
                {
                    nextLook = Math.Min(nextLook, Math.Max(now, lookedAt + RungMs));
                    nextSend = Math.Min(nextSend, nextLook);
                }
                if ((rang & Rings.Board) != 0) nextNews = Math.Min(nextNews, Math.Max(now, newsAt + (Watched ? RungMs : NewsEveryMs)));
                if ((rang & Rings.War) != 0) nextWar = Math.Min(nextWar, Math.Max(now, warAt + (Watched ? RungMs : WarEveryMs)));
            }
            else if (!lining && State == Connection.Online && now >= nextLine) _ = OpenLine();
        }

        /// <summary>From here on the app has to ask by itself again.</summary>
        private void Unlined()
        {
            lined = false;
            nextLook = Math.Min(nextLook, lookedAt + (quiet ? QuietEveryMs : CalmEveryMs));
            if (State == Connection.Online) nextSend = Math.Min(nextSend, nextLook);
            nextNews = Math.Min(nextNews, newsAt + NewsEveryMs);
            nextWar = Math.Min(nextWar, warAt + WarEveryMs);
        }

        private async Task OpenLine()
        {
            lining = true;
            string with = token;
            bool open = await line.Open(with);
            lining = false;
            if (open && (with != token || State is not (Connection.Online or Connection.Retrying or Connection.Connecting))) line.Close(); // meanwhile everything has changed
            else if (!open) LineLater(clock.Milliseconds);
        }

        /// <summary>Not all at once: if a server is started anew, all its lines break in the same moment.</summary>
        private void LineLater(long now)
        {
            linePause = Math.Min(LongestLineMs, linePause == 0 ? FirstLineMs : linePause * 2);
            nextLine = now + linePause / 2 + chance.Next((int)linePause);
        }

        /// <summary>The actions that wait go out then.</summary>
        private long SendDue => Math.Min(doneAt + PauseMs, waitingSince + LongestWaitMs);

        /// <summary>The player looks at the war or the board of the alliance. Call it again and again for as long as that is so.</summary>
        public void Watch() => watchedAt = clock.Milliseconds;

        private bool Watched => clock.Milliseconds - watchedAt < WatchedMs;

        /// <summary>Nobody has touched the phone for a while. As soon as somebody does, what they see is no older than usual.</summary>
        public bool Quiet
        {
            set
            {
                if (quiet == value) return;
                quiet = value;
                if (!quiet && !lined && State == Connection.Online && nextSend == nextLook) nextSend = nextLook = Math.Min(nextLook, lookedAt + CalmEveryMs);
            }
        }

        /// <summary>Asks for the town as soon as nothing else is under way.</summary>
        private void LookSoon() => nextSend = nextLook = 0;

        /// <summary>So often the town is asked for while the player does nothing in it.</summary>
        private long CalmEveryMs => Membership == null ? AloneEveryMs : LookEveryMs;

        /// <summary>What others do in the alliance is only asked for as often as this if the player looks at it. Otherwise it comes with the town, also if that comes with an action.</summary>
        private bool Due(long next, long every, long by) => by >= (next == 0 || Watched || lined ? next : next - every + LookEveryMs);

        private bool NewsDue(long by) => Membership != null && Due(nextNews, NewsEveryMs, by);

        private bool WarDue(long by) => !string.IsNullOrEmpty(Membership?.war) && Due(nextWar, WarEveryMs, by);

        private void Hear(WarSign sign, List<News> fresh)
        {
            if (fresh != null) Hear(fresh);
            if (sign != null) Hear(sign);
        }

        private void Hear(List<News> fresh)
        {
            newsAt = clock.Milliseconds;
            nextNews = newsAt + (lined ? QuietEveryMs : NewsEveryMs);
            if (fresh.Count >= FreshLength) // there may be more between these and what is here: whoever scrolls back gets all of it
            {
                board.Clear();
                boardWhole = false;
            }
            board.InsertRange(0, Told(fresh));
            foreach (News gone in fresh.Where(n => n.kind == "unsaid")) board.RemoveAll(n => n.kind == "chat" && n.id == gone.n);
            if (board.Count > BoardLength) board.RemoveRange(BoardLength, board.Count - BoardLength);
            if (read < 0) KeepRead(); // what was there before this device knew the alliance is not new
            if (fresh.Count > 0) Changed?.Invoke();
        }

        /// <summary>The board goes on before its last entry here.</summary>
        public bool OlderNews => !boardWhole && board.Count is > 0 and < BoardLength;

        /// <summary>Fetches the page before the last entry here: the player has scrolled back to it.</summary>
        public async Task LoadOlderNews()
        {
            if (!OlderNews) return;
            long of = boardOf, last = board[^1].id;
            List<News> page = Told(await Look<List<News>>("/v1/alliance/news?before=" + last));
            if (boardOf != of || board.Count == 0 || board[^1].id != last) return; // another alliance by now, or so much has come that the board has begun anew
            boardWhole = page.Count < PageLength;
            HashSet<long> unsaid = new(board.Where(n => n.kind == "unsaid").Select(n => n.n)); // taken back while the page was on its way
            board.AddRange(page.Where(n => n.kind != "chat" || !unsaid.Contains(n.id)).Take(BoardLength - board.Count));
            Changed?.Invoke();
        }

        private void Hear(WarSign sign)
        {
            warAt = clock.Milliseconds;
            nextWar = warAt + (lined ? QuietEveryMs : WarEveryMs);
            // the town knows more about it: it is asked for at once when something has happened
            if (sign.state != Membership.war || sign.attacksLeft != Membership.attacksLeft) LookSoon();
            bool same = War != null && War.state == sign.state && War.stars == sign.stars && War.theirs == sign.theirs;
            War = sign.state == "" ? null : sign;
            if (!same) Changed?.Invoke();
        }

        /// <summary>The player has the board before their eyes.</summary>
        public void ReadBoard()
        {
            if (board.Count == 0 || board[0].id <= read) return;
            bool some = Unread > 0;
            KeepRead();
            if (some) Changed?.Invoke();
        }

        private HashSet<long> Hidden
        {
            get
            {
                if (hidden != null) return hidden;
                hidden = new();
                foreach (string s in (store.Read(HiddenKey) ?? "").Split(' '))
                    if (long.TryParse(s, out long who)) hidden.Add(who);
                return hidden;
            }
        }

        private bool Hides(News n) => n.kind == "chat" && Hidden.Contains(n.n);

        /// <summary>Does not show any more what this member writes.</summary>
        public void Hide(long writer)
        {
            if (!Hidden.Add(writer)) return;
            Keep(HiddenKey, string.Join(" ", Hidden));
            Changed?.Invoke();
        }

        /// <summary>Shows again what everybody writes.</summary>
        public void HideNobody()
        {
            Hidden.Clear();
            store.Delete(HiddenKey);
            Changed?.Invoke();
        }

        private void KeepRead()
        {
            read = board.Count == 0 ? 0 : board[0].id;
            Keep(ReadKey, boardOf + ":" + read);
        }

        /// <summary>Into an alliance, into another one, or out of it.</summary>
        private void EnterAlliance(long id)
        {
            boardOf = id;
            boardWhole = board.Count == 0; // otherwise the first answer from there begins where this board has ended
            board.Clear();
            War = null;
            nextWar = nextNews = 0;
            string[] kept = (store.Read(ReadKey) ?? "").Split(':');
            read = kept.Length == 2 && kept[0] == id.ToString() && long.TryParse(kept[1], out long last) ? last : -1;
        }

        /// <summary>How many troop levels the last look has seen that wait to be claimed.</summary>
        private int claimed;

        /// <summary>Brings Shown up to the present. True if something finished.</summary>
        public bool Settle()
        {
            if (Shown == null) return false;
            string before = Shown.Digest();
            Forward(Shown, Now);
            int claims = Rules.StudiesDone(Shown, Now); // that changes nothing in the town yet, but what there is to do
            if (before == Shown.Digest() && claims == claimed) return false;
            claimed = claims;
            Changed?.Invoke();
            return true;
        }

        /// <summary>Does not wait for the next try: the player asks for it, or the phone has its network back.</summary>
        public void TryNow()
        {
            if (State == Connection.Retrying) (nextSend, retryDelay) = (0, 0);
        }

        /// <summary>The app was in the background, or in a battle: how long the server was silent meanwhile says nothing.</summary>
        private void Woke(long now)
        {
            askedAt = now;
            if (outSince > 0) outSince = Math.Max(1, now);
            TryNow();
        }

        /// <summary>Sends everything now, for example when the app goes to the background.</summary>
        public async Task Flush()
        {
            while (sending != null)
            {
                await sending;
                if (unsent.Count == 0) return;
            }
            await Send();
        }

        /// <summary>The app is going away: a line that nobody can answer on is of no use. The next Tick opens another one.</summary>
        public void HangUp()
        {
            line?.Close();
            if (lined) Unlined();
            (nextLine, linePause, mute) = (0, 0, false);
        }

        /// <summary>
        /// The player is back, perhaps after hours in which the clock of the device stood still. An answer that is read only now may be as old as that,
        /// so the next Tick asks once more, whatever was on its way.
        /// </summary>
        public void Back()
        {
            back = true;
            TryNow();
        }

        /// <summary>The app is put aside: sends what is unsent, if there is anything, and keeps the town for the next start. At once, because nobody knows how long the app will still live; and again with the answer.</summary>
        public async Task Rest()
        {
            resting = true;
            KeepTown();
            if (sending != null || unsent.Count > 0)
            {
                await Flush();
                KeepTown();
            }
            if (resting) HangUp(); // unless the game goes on already
        }

        /// <summary>aside: only the board or the war is due. The town comes along if it soon will be.</summary>
        private Task Send(bool aside = false)
        {
            sending = SendOnce(aside);
            if (sending.IsCompleted) sending = null;
            return sending ?? Task.CompletedTask;
        }

        private async Task SendOnce(bool aside)
        {
            bool town = true;
            askedAt = clock.Milliseconds;
            if (!aside) back = false;
            try
            {
                if (signInAgain) await Connect();
                List<PlayerAction> batch = unsent.GetRange(0, Math.Min(unsent.Count, Content.rules.maxBatch));
                long soon = clock.Milliseconds + (lined ? QuietEveryMs / 2 : TogetherMs), of = boardOf; // with a line nothing is urgent, so the looks find together
                bool all = batch.Count == unsent.Count;
                town = !aside || batch.Count > 0 || soon >= nextSend;
                Look look = new() { town = town, war = WarDue(soon), news = NewsDue(soon) ? board.Count == 0 ? 0 : board[0].id : -1 };
                if (look.war) nextWar = clock.Milliseconds + WarEveryMs;
                if (look.news >= 0) nextNews = clock.Milliseconds + NewsEveryMs;
                // the newest step has been waiting as well: the server shall reckon with the moment when the player did it
                int waited = batch.Count == 0 ? 0 : (int)Math.Min(LongestAgoMs, clock.Milliseconds - doneAt);
                BatchAnswer answer = await Ask<BatchAnswer>("POST", "/v1/actions",
                    new ActionBatch { actions = batch.Count > 0 ? batch.ConvertAll(a => a.Older(waited, (int)LongestAgoMs)) : null, look = look.town && !look.war && look.news < 0 ? null : look });
                if (town && answer.town == null) throw new RequestFailed(RequestFailed.NoAnswer); // not from our server, or it would have sent the town
                List<(PlayerAction, string)> refused = new();
                Dictionary<int, int> real = new();
                foreach (PlayerAction a in batch)
                {
                    if (!unsent.Remove(a)) continue;
                    ActionAnswer said = answer.answers?.Find(x => x.id == a.id);
                    string code = said?.code ?? VillageRules.OK;
                    if (code != VillageRules.OK) refused.Add((a, code));
                    for (int i = 0; a.made > 0 && i <= a.more; i++) real[a.made + i] = code != VillageRules.OK ? VillageRules.NOBODY : (said is { made: > 0 } ? said.made : a.made) + i;
                }
                if (real.Count > 0) unsent = unsent.ConvertAll(a => a.Named(n => n < 0 && real.TryGetValue(-n, out int known) ? known : n)); // now what they name is known to the server
                if (batch.Count > 0) Keep();
                if (all) waitingSince = askedAt; // what waits now was done after that
                retryDelay = 0;
                serverErrors = 0;
                SetState(Connection.Online);
                if (!(answer.town != null && Take(answer.town)) && batch.Count > 0) Rebuild(); // a newer town is here already, but these steps are not to be done once more on top of it
                if (boardOf == of && Membership != null) Hear(answer.war, answer.news); // it may be another alliance by now
                foreach ((PlayerAction action, string code) in refused) TakenBack?.Invoke(action, code);
            }
            catch (RequestFailed e)
            {
                if (!town && e.code != Stale) return; // nobody waits for that, and soon it is asked for again
                if (e.code == "SERVER_ERROR" && !signInAgain && unsent.Count > 0 && ++serverErrors >= MostServerErrors && await WorksWithoutThem()) GiveUp();
                else await Recover(e);
            }
            catch (Exception e)
            {
                Stop(e.ToString());
            }
            finally
            {
                sending = null;
            }
        }

        /// <summary>The server has failed again and again at what this device sends. Is it the server, or what it is sent?</summary>
        private async Task<bool> WorksWithoutThem()
        {
            try
            {
                await Ask<BatchAnswer>("POST", "/v1/actions", new ActionBatch());
                return true;
            }
            catch (RequestFailed)
            {
                return false;
            }
        }

        /// <summary>These actions would keep everything after them from being saved, for ever.</summary>
        private void GiveUp()
        {
            string what = string.Join(" ", unsent.Select(a => a.type));
            unsent.Clear();
            Keep();
            Stop("The server cannot carry out: " + what);
        }

        /// <summary>One rule for every kind of failure, in one place.</summary>
        private async Task Recover(RequestFailed e)
        {
            if (Shut(e)) return;
            switch (e.code)
            {
                case "SESSION_ENDED":
                case RequestFailed.UnknownAccount: // another device has taken the key away from this one
                    SignedOut();
                    return;
                case Stale:
                case "SEQUENCE_GAP":
                    await ConnectAgain();
                    return;
                case "BAD_REQUEST":
                    // the server cannot even read them: sending them again would block everything after
                    List<PlayerAction> dropped = new(unsent);
                    unsent.Clear();
                    Keep();
                    Rebuild();
                    foreach (PlayerAction a in dropped) TakenBack?.Invoke(a, e.code);
                    await ConnectAgain();
                    return;
                default:
                    SetState(Connection.Retrying);
                    Later();
                    return;
            }
        }

        private async Task ConnectAgain()
        {
            try
            {
                await Connect();
            }
            catch (RequestFailed)
            {
                if (State != Connection.Offline) return; // the state says what it is
                SetState(Connection.Retrying);
                Later();
            }
        }

        /// <summary>What this device had not sent is given up, visibly; the other device goes on from the server's truth.</summary>
        private void SignedOut()
        {
            if (State == Connection.SignedInElsewhere) return;
            GivenUp = unsent.Count;
            unsent.Clear();
            Keep();
            SetState(Connection.SignedInElsewhere);
        }

        /// <summary>
        /// For whatever must not happen. Nothing is shown, sent or taken any more: the app begins anew and gets the town from the server,
        /// whose word counts. The server is told, so that the people who run the game hear of it.
        /// </summary>
        public void Stop(string why)
        {
            if (State == Connection.Stopped) return;
            Broken = why;
            SetState(Connection.Stopped);
            _ = Tell("stopped", 0, why);
        }

        /// <summary>Tells the server that something has gone wrong here. Nobody waits for it.</summary>
        public async Task Tell(string kind, long battle, string text)
        {
            if (token == null) return;
            try
            {
                await transport.Send("POST", "/v1/report", JsonConvert.SerializeObject(new Report { kind = kind, battle = battle, text = text }), Headers());
            }
            catch (Exception) { } // it was only a message
        }

        private void Later()
        {
            if (outSince == 0) outSince = Math.Max(1, askedAt);
            retryDelay = Math.Min(LongestRetryMs, retryDelay == 0 ? FirstRetryMs : retryDelay * 2);
            nextSend = clock.Milliseconds + retryDelay;
        }

        private void Keep()
        {
            if (unsent.Count == 0) store.Delete(UnsentKey);
            // without room the older list stays, and whatever the server has answered since then would be done once more at the next start
            else if (!Keep(UnsentKey, JsonConvert.SerializeObject(unsent)) && KeptActions().FirstOrDefault()?.id != unsent[0].id) store.Delete(UnsentKey);
        }

        /// <summary>Takes the server's word. Older news than we have is ignored.</summary>
        private bool Take(Town h)
        {
            if (State != Connection.Retrying) // whatever brought it, it is new
            {
                lookedAt = clock.Milliseconds;
                nextLook = lookedAt + (lined ? QuietEveryMs : h.raidedUntil > 0 ? RaidedEveryMs : quiet ? QuietEveryMs : h.membership == null ? AloneEveryMs : LookEveryMs);
                nextSend = unsent.Count > 0 ? Math.Min(nextLook, SendDue) : nextLook;
            }
            if (confirmed != null && h.serverTime < confirmed.serverTime + BroughtBackMs && (h.revision < confirmed.revision || h.revision == confirmed.revision && h.serverTime < confirmed.serverTime)) return false;
            long heard = h.serverTime - clock.Milliseconds;
            if (!back || confirmed == null || heard > offset) offset = heard; // while the app was aside the answer has only become older
            confirmed = h;
            long alliance = h.membership?.id ?? 0;
            if (alliance != boardOf) EnterAlliance(alliance);
            if (string.IsNullOrEmpty(h.membership?.war)) War = null;
            else if (War?.state != h.membership.war) nextWar = 0;
            Rebuild();
            return true;
        }

        /// <summary>Brings a town up to that moment. With the last day of a season its ranks are gone, and all they gave: the phone knows when that is and need not wait until the server is asked again.</summary>
        private void Forward(Village v, long at)
        {
            Rules.Settle(v, at);
            if ((v.rank > 0 || v.allianceRank > 0) && confirmed?.season is { phase: "claim" } s && s.until <= at) Rules.Keeping(v, at, () => v.rank = v.allianceRank = 0);
        }

        private void Rebuild()
        {
            Village v = confirmed.all["village"].ToObject<Village>();
            v.numbered = new Spots();
            try
            {
                long at = Math.Min(Now, confirmed.serverTime);
                foreach (PlayerAction a in unsent) // one that no longer fits is answered by the server soon
                {
                    at = Math.Max(at, Now - (clock.Milliseconds - doneAt) - a.ago);
                    Forward(v, at);
                    Rules.Apply(v, a, at);
                }
                Forward(v, Now);
            }
            catch (Exception e)
            {
                unsent.Clear(); // or the same would happen at every start
                Keep();
                Stop(e.ToString());
                return;
            }
            mine.Clear();
            foreach (KeyValuePair<int, int> n in v.numbered)
                if (n.Value != VillageRules.NOBODY) mine[n.Value] = n.Key;
            v.numbered = null;
            Shown = v;
            Changed?.Invoke();
        }

        // ---------------------------------------------------------------- battles: the server first

        /// <summary>What a town is called here. In some battles the other side is always a player, and what players call themselves stays as it is.</summary>
        private string Here(string town, string kind) => kind is "raid" or "friendly" ? town : kind == "war" || town.StartsWith(Wild) ? Wildly(town) : places.TryGetValue(town, out string said) ? said : town;

        /// <summary>Stands before every name of barbarians in a World War and of barbarians and missions on the board of the alliance, and before no other: Wars.java.</summary>
        private const char Wild = '~';

        /// <summary>A name out of a World War. Barbarians who are there twice have a number behind it.</summary>
        private string Wildly(string name)
        {
            if (string.IsNullOrEmpty(name) || name[0] != Wild) return name;
            string town = name.Substring(1);
            if (places.TryGetValue(town, out string said)) return said;
            int gap = town.LastIndexOf(' ');
            return gap > 0 && places.TryGetValue(town.Substring(0, gap), out said) ? said + town.Substring(gap) : town;
        }

        private List<News> Told(List<News> news)
        {
            foreach (News n in news) n.other = Wildly(n.other);
            return news;
        }

        /// <summary>Finds a town to raid or for a Strike, or prepares a mission, an attack in a war or a Friendly Challenge. Costs no army yet.</summary>
        public async Task<Offer> FindBattle(BattleRequest what)
        {
            await SendEverything();
            long agreed = what.crowns;
            void Named(string id) // what may be another number at the next tap is no part of the name
            {
                bool sent = id != "";
                (what.requestId, what.after) = (id, sent && offered?.told != null ? offered.battleId : 0);
                (what.crowns, what.unseen) = sent ? (agreed, unseen) : (0, 0);
            }
            bool fee = string.IsNullOrEmpty(what.mission) && !what.strike && what.warPlace == 0 && what.revenge == 0 && what.challenge == 0;
            Task<Offer> Search()
            {
                if (fee) return Once<Offer>("/v1/battles", what, Named);
                Named(NewId()); // costs nothing, and whoever taps once more means the army of now, not the one of a tap nobody has answered
                return Insist<Offer>("POST", "/v1/battles", what);
            }
            Offer o = null;
            try
            {
                o = await Search();
            }
            catch (RequestFailed e) when (e.code == "OFFER_LAPSED") { }
            if (o == null || o.expiresAt <= Now) // the one that was found while nobody heard of it is gone again
            {
                unseen = fee && o != null ? o.battleId : 0;
                o = await Search();
            }
            unseen = 0;
            if (o.change != null && (o.told = Applied(offered?.told, o.change)) == null)
            {
                what.after = 0; // it does not fit. The same question brings the same offer once more, and whole
                o = await Insist<Offer>("POST", "/v1/battles", what);
            }
            o.record = o.told?.ToObject<BattleRecord>();
            offered = o;
            if (o.town != null) Take(o.town);
            o.opponent = Here(o.opponent, o.kind);
            return o;
        }

        /// <summary>Null if the change does not fit.</summary>
        private static JObject Applied(JObject record, JObject change)
        {
            if (record == null || change == null) return null;
            try
            {
                return Change.Into(record.DeepClone(), change) as JObject;
            }
            catch (Exception)
            {
                return null;
            }
        }

        /// <summary>From here on the battle counts. Returns its whole record, with everything the scouts could not see.</summary>
        public async Task<BattleRecord> BeginBattle(Offer offer)
        {
            await SendEverything();
            beginning = offer.battleId;
            string start = "/v1/battles/" + offer.battleId + "/start";
            Started s = await Insist<Started>("POST", start, new StartRequest { change = offer.told != null });
            offered = null;
            Take(s.town);
            BattleRecord record = s.record ?? Applied(offer.told, s.change)?.ToObject<BattleRecord>();
            record ??= (await Insist<Started>("POST", start, null)).record; // it has begun in any case, and a repeat brings all of it
            beginning = 0;
            return record;
        }

        /// <summary>Hands in the orders the server does not have yet. Returns how many it has.</summary>
        public async Task<int> SendOrders(long battleId, int from, List<Order> orders)
        {
            OrdersTaken taken = await Ask<OrdersTaken>("POST", "/v1/battles/" + battleId + "/orders",
                new OrderBatch(orders, from));
            return taken.total;
        }

        /// <summary>The orders from this one on go along: so many the server has confirmed. Null if nobody was sent into battle.</summary>
        public async Task<Outcome> FinishBattle(long battleId, int from, List<Order> orders, string hash)
        {
            Task<Settled> With(int first) => Insist<Settled>("POST", "/v1/battles/" + battleId + "/finish",
                new OrderBatch(orders, first, hash));
            if (owed?.battleId != battleId)
            {
                owed = new OwedBattle { battleId = battleId, whole = new OrderBatch(orders, 0, hash) };
                Keep(OwedKey, JsonConvert.SerializeObject(owed));
            }
            Settled s;
            try
            {
                s = await With(from);
            }
            catch (RequestFailed e) when (e.code == "ORDER_GAP" && from > 0)
            {
                s = await With(0); // it has lost some, for example because its database had to be brought back
            }
            Take(s.town);
            if (owed?.battleId == battleId) Paid(); // an answer can be so late that another battle is owed by now
            return s.outcome;
        }

        public async Task<List<LogEntry>> BattleLog()
        {
            List<LogEntry> log = await Look<List<LogEntry>>("/v1/battles");
            foreach (LogEntry e in log.Where(e => e.rival == 0)) e.opponent = Here(e.opponent, e.kind);
            confirmed.newRaids = 0;
            Changed?.Invoke();
            return log;
        }

        /// <summary>Takes what there is for having held out.</summary>
        public async Task ClaimAward(long battleId) => Take(await Insist<Town>("POST", "/v1/battles/" + battleId + "/award", null));

        /// <summary>Somebody else's town, or their War Base.</summary>
        public Task<Home> VisitTown(long account, bool war) => Look<Home>("/v1/towns/" + account + (war ? "?war=true" : ""));

        public async Task<Replay> LoadReplay(long battleId)
        {
            Replay r = await Look<Replay>("/v1/battles/" + battleId + "/replay");
            r.opponent = Here(r.opponent, r.kind);
            r.attacker = Wildly(r.attacker);
            return r;
        }

        public Task<Ranking> Ranking() => Look<Ranking>("/v1/ranking");

        // ---------------------------------------------------------------- alliances and world war: only the server knows

        /// <summary>Everything a member does. The id makes a repeat harmless.</summary>
        public async Task AllianceDo(string verb, AllianceRequest q)
        {
            await SendEverything(); // it may cost what an unsent action has just brought in
            long agreed = q.crowns;
            Take(await Once<Town>("/v1/alliance/" + verb, q, id => (q.id, q.crowns) = (id, id == "" ? 0 : agreed)));
            nextWar = nextNews = 0; // it may stand on the board already
        }

        public Task<Alliance> LoadAlliance() => Look<Alliance>("/v1/alliance");

        /// <summary>Those whose name begins like this, that ask for at most so many Medals and have at least so much Glory; without any of it some that fit.</summary>
        public Task<List<AllianceRow>> FindAlliances(string name, int medals = 0, int glory = 0) =>
            Look<List<AllianceRow>>("/v1/alliances?name=" + Uri.EscapeDataString(name) + "&medals=" + medals + "&glory=" + glory);

        /// <summary>The one alliance that a town without any is shown today, or none.</summary>
        public Task<List<AllianceRow>> DailyAlliance() => Look<List<AllianceRow>>("/v1/alliances/daily");

        /// <summary>By the Medals of their members, or by the Glory won in World Wars.</summary>
        public Task<List<AllianceRow>> AllianceRanking(bool glory) => Look<List<AllianceRow>>("/v1/alliances/ranking?by=" + (glory ? "glory" : "medals"));

        public async Task<War> LoadWar()
        {
            War war = await Look<War>("/v1/war");
            foreach (WarSide side in war.sides)
            {
                side.name = Wildly(side.name);
                foreach (WarSpot s in side.spots) (s.name, s.by) = (Wildly(s.name), Wildly(s.by));
            }
            return war;
        }

        public async Task<Scouted> ScoutWar(int place)
        {
            Scouted base_ = await Look<Scouted>("/v1/war/" + place);
            base_.name = Wildly(base_.name);
            return base_;
        }

        /// <summary>A War Base of one's own side, with what allies have donated.</summary>
        public Task<Ally> VisitAlly(int place) => Look<Ally>("/v1/war/ally/" + place);

        public Task<LawBook> LoadLaws() => Look<LawBook>("/v1/alliance/laws");

        // ---------------------------------------------------------------- events and seasons: only the server knows

        public Task<List<LiveEvent>> LoadEvents() => Look<List<LiveEvent>>("/v1/events");

        public Task<EventRanks> EventRanking(long id) => Look<EventRanks>("/v1/events/" + id + "/ranks");

        public Task<Season> LoadSeason() => Look<Season>("/v1/season");

        /// <summary>Instead of the name of one reward: all that wait.</summary>
        public const string Everything = "all";

        /// <summary>Claims rewards of an event. Returns what they were; what does not fit into the Stronghold keeps waiting.</summary>
        public Task<Bag> ClaimPrize(long id, string what) => Prize("/v1/event/claim", new PrizeRequest { @event = id, what = what });

        /// <summary>Everything one's own rank and that of the alliance have brought in the season.</summary>
        public Task<Bag> ClaimSeason() => Prize("/v1/season/claim", new PrizeRequest());

        /// <summary>The rewards for every star the alliance has reached in this gauntlet.</summary>
        public Task<Bag> ClaimGlory() => Prize("/v1/glory/claim", new PrizeRequest());

        // ---------------------------------------------------------------- letters and friends

        public Task<List<Letter>> LoadLetters(string language) => Look<List<Letter>>("/v1/letters?language=" + Uri.EscapeDataString(language));

        /// <summary>The letter leaves the inbox. Returns what lay in it.</summary>
        public Task<Bag> OpenLetter(long id) => Prize("/v1/letters/open", new PrizeRequest { @event = id });

        public Task<Recruits> LoadRecruits() => Look<Recruits>("/v1/recruits");

        /// <summary>Tells who has brought this town into the game.</summary>
        public Task EnterRecruitCode(string code) => Prize("/v1/recruits/enter", new PrizeRequest { what = code });

        /// <summary>What a friend brings for having reached this age.</summary>
        public Task<Bag> ClaimRecruit(long friend, int era) => Prize("/v1/recruits/claim", new PrizeRequest { @event = friend, what = era.ToString() });

        public Task BuyPass(long id) => Prize("/v1/event/pass", new PrizeRequest { @event = id });

        private async Task<Bag> Prize(string path, PrizeRequest q)
        {
            await SendEverything();
            Take(await Once<Town>(path, q, id => q.id = id));
            return Shown.cargo;
        }

        /// <summary>Until the server has answered everything that was done here. A battle, for example, must see the town as it is shown.</summary>
        public async Task SendEverything()
        {
            if (sending != null) await sending;
            for (int i = 0; unsent.Count > 0 && i < 20; i++)
            {
                await Flush();
                if (State != Connection.Online) break;
            }
            if (unsent.Count > 0 || State != Connection.Online) throw new RequestFailed(RequestFailed.NoAnswer);
        }

        // ---------------------------------------------------------------- one town on several devices

        /// <summary>A code with which another device gets this town. The last one is void.</summary>
        public Task<Link> OfferLink() => Insist<Link>("POST", "/v1/link", null);

        /// <summary>The town a code leads to.</summary>
        public Task<Linked> LookAtLink(string code) => Insist<Linked>("POST", "/v1/link/look", new LinkCode { code = code });

        /// <summary>
        /// From now on this device has the key to that town, and none to its own any more. Everything here still shows the old one, so the app has to begin
        /// anew. If the answer is lost, the code is used up and nothing else has happened.
        /// </summary>
        public async Task UseLink(string code)
        {
            await SendEverything(); // another device may go on with the town that is left here
            KeepAccount(KeptAccount()); // a phone without room finds that out before the code is used up
            Registered key = await Ask<Registered>("POST", "/v1/link/use", new LinkCode { code = code });
            if (key.secret == null) throw new RequestFailed(RequestFailed.NoAnswer);
            KeepAccount(key);
        }

        /// <summary>
        /// Takes this town away from all other devices. This one gets a new key to it, because the backup of a phone takes the old one along to other phones.
        /// The new key is written down before the server hears of it: the answer may get lost.
        /// </summary>
        public async Task<Link> Unlink()
        {
            Registered me = KeptAccount();
            me.next ??= NewKey();
            KeepAccount(me);
            Link link = await Insist<Link>("POST", "/v1/link/alone", me);
            Keep(AccountKey, JsonConvert.SerializeObject(new Registered { accountId = me.accountId, secret = me.next }));
            return link;
        }

        /// <summary>256 random bits, written as the server writes its own keys.</summary>
        private static string NewKey() => RandomText(32);

        /// <summary>For something that must happen only once. It has to differ only from the others of the same account.</summary>
        private static string NewId() => RandomText(6);

        private static string RandomText(int bytes)
        {
            byte[] bits = new byte[bytes];
            using RandomNumberGenerator random = RandomNumberGenerator.Create();
            random.GetBytes(bits);
            return Convert.ToBase64String(bits).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        }

        // ---------------------------------------------------------------- requests

        /// <summary>Somebody waits for a request that got no answer and is being repeated.</summary>
        public bool Unanswered { get; private set; }

        /// <summary>Repeats a request that got no answer or came with old game data. Only for requests that are safe to repeat.</summary>
        private async Task<T> Insist<T>(string method, string path, object body)
        {
            long until = clock.Milliseconds + InsistMs;
            try
            {
                for (int attempt = 1; ; attempt++)
                {
                    try
                    {
                        return await Ask<T>(method, path, body);
                    }
                    catch (RequestFailed e) when (attempt < 5 && (attempt == 1 || clock.Milliseconds < until) && e.code is RequestFailed.NoAnswer or "BUSY" or "TOO_MANY")
                    {
                        Unanswered = e.code == RequestFailed.NoAnswer;
                        await Task.Delay(300 * attempt * attempt);
                    }
                    catch (RequestFailed e) when (attempt < 5 && e.code == Stale)
                    {
                        await Renew();
                    }
                }
            }
            finally
            {
                Unanswered = false;
            }
        }

        /// <summary>
        /// Asks for something that must happen only once, under an id of its own. Nobody knows whether it has happened if there was no answer to the end. Whoever taps once more soon after that means the same,
        /// so it goes out with the same id, and the server does it once.
        /// </summary>
        private async Task<T> Once<T>(string path, object body, Action<string> name)
        {
            name("");
            string what = path + JsonConvert.SerializeObject(body, Short);
            string id = unheard.TryGetValue(what, out (string id, long at) before) && clock.Milliseconds - before.at < UnheardMs ? before.id : NewId();
            unheard.Remove(what);
            name(id);
            try
            {
                return await Insist<T>("POST", path, body);
            }
            catch (RequestFailed e) when (e.code is RequestFailed.NoAnswer or "BUSY" or "TOO_MANY")
            {
                unheard[what] = (id, clock.Milliseconds);
                throw;
            }
        }

        /// <summary>Asks for something to show.</summary>
        private async Task<T> Look<T>(string path)
        {
            try
            {
                return await Ask<T>("GET", path, null);
            }
            catch (RequestFailed e) when (e.code == Stale)
            {
                await Renew();
                return await Ask<T>("GET", path, null);
            }
        }

        /// <summary>The server has newer game data. Sending what is unsent, be it nothing, fetches them; the second time is for one that was already under way.</summary>
        private async Task Renew()
        {
            string old = Content.version;
            for (int i = 0; i < 2 && Content.version == old; i++) await Flush();
            if (State != Connection.Online) throw new RequestFailed(RequestFailed.NoAnswer);
        }

        private async Task<T> Ask<T>(string method, string path, object body)
        {
            Town had = confirmed ?? kept;
            string text = await Ask(method, path, body, had?.mark);
            try
            {
                if (JsonConvert.DeserializeObject<T>(text, new JsonSerializerSettings { Converters = { new TownReader(had) }, DateParseHandling = DateParseHandling.None }) is T answer && answer is not (Started { town: null } or Settled { town: null })) return answer;
            }
            catch (JsonException) // the page of a hotel, for example, that wants a password first
            {
                if (had?.mark != null && text.Contains("\"mark\""))
                {
                    had.mark = null; // the next answer holds the whole town
                    Misfits++;
                }
            }
            throw new RequestFailed(RequestFailed.NoAnswer);
        }

        private static readonly JsonSerializerSettings Plain = new() { DateParseHandling = DateParseHandling.None };

        /// <summary>Requests without what goes without saying: whatever is null, and in these classes whatever is as in a new one. The server assumes the same.</summary>
        private static readonly JsonSerializerSettings Short = new() { NullValueHandling = NullValueHandling.Ignore, ContractResolver = new WithoutDefaults() };

        private sealed class WithoutDefaults : DefaultContractResolver
        {
            protected override JsonObjectContract CreateObjectContract(Type type)
            {
                JsonObjectContract contract = base.CreateObjectContract(type);
                if (type != typeof(PlayerAction) && type != typeof(Look) && type != typeof(BattleRequest) && type != typeof(OrderBatch)) return contract;
                object fresh = Activator.CreateInstance(type);
                foreach (JsonProperty p in contract.Properties)
                {
                    IValueProvider of = p.ValueProvider;
                    object usual = of.GetValue(fresh);
                    p.ShouldSerialize = thing => !Equals(of.GetValue(thing), usual);
                }
                return contract;
            }
        }

        /// <summary>The server writes down with the session what the app speaks and which game data it has, so later requests need only the key to it.</summary>
        private Dictionary<string, string> Headers(bool open = false) => open || token == null ? new() { ["X-Astra-Protocol"] = Protocol.ToString() } : new() { ["Authorization"] = "Bearer " + token };

        private static bool Open(string path) => path is "/v1/accounts" or "/v1/sessions" || path.StartsWith("/v1/content/") || path.StartsWith("/v1/words/");

        private async Task<string> Ask(string method, string path, object body, string mark = null)
        {
            if (State == Connection.Stopped) throw new RequestFailed(RequestFailed.NoAnswer);
            if (lapsed != null && lapsed == token && (path.EndsWith("/orders") || path.EndsWith("/finish"))) token = (await OpenSession(KeptAccount())).token; // a battle goes on; the rest of signing in waits until it is over
            // a POST always has a body: Unity would call an empty one a form, and the server takes no forms
            string text = body != null ? JsonConvert.SerializeObject(body, Short) : method == "POST" ? "{}" : null;
            string with = token;
            Dictionary<string, string> headers = Headers(Open(path));
            if (method == "POST" && !path.EndsWith("/orders")) headers["Town"] = mark ?? "none";
            bool again = method == "GET" && looks.ContainsKey(path);
            if (again) headers["Has"] = looks[path].sum;
            HttpReply? wired = Lined && method == "POST" ? await line.Ask(path, text, headers.TryGetValue("Town", out string named) ? named : "none") : null;
            if (wired != null) (mute, proved) = (wired.Value.status == 0, wired.Value.status != 0);
            HttpReply reply = wired ?? await transport.Send(method, path, text, headers); // what the line does not carry, or had not brought through: a repeat changes nothing
            if (State == Connection.Stopped) throw new RequestFailed(RequestFailed.NoAnswer); // too late
            if (reply.status == 304 && again && looks.TryGetValue(path, out (string sum, string text) had)) return had.text; // still the same
            if (reply.status >= 200 && reply.status < 300)
            {
                if (method == "GET" && !Open(path) && reply.body.Length <= LongestLook)
                {
                    if (!looks.ContainsKey(path) && looks.Count >= ManyLooks) looks.Clear();
                    looks[path] = (TownReader.Sum(reply.body), reply.body);
                }
                return reply.body;
            }
            string code = RequestFailed.NoAnswer;
            long millis = 0;
            if (reply.status != 0)
            {
                try
                {
                    Failure f = JsonConvert.DeserializeObject<Failure>(reply.body);
                    (code, millis) = (f?.code ?? code, f?.millis ?? 0);
                }
                catch (JsonException) { } // a proxy answered, not our server
            }
            if (code == "SESSION_ENDED")
            {
                if (with != token || lapsed == token) code = RequestFailed.NoAnswer; // this device has signed in again meanwhile, or is about to
                else if (State != Connection.Connecting && astray > 0 && clock.Milliseconds - astrayAt < AstrayMs) // one of its own that was given up long ago
                {
                    Found();
                    lapsed = token;
                    signInAgain = true;
                    LookSoon();
                    code = RequestFailed.NoAnswer;
                }
                else if (State != Connection.Connecting) SignedOut();
            }
            throw new RequestFailed(code, millis);
        }

        private void SetState(Connection s)
        {
            if (State == s || State == Connection.Stopped) return;
            if (s == Connection.Online && !mute) // the network is back: how often the line was tried without it says nothing
                (nextLine, linePause) = (Math.Min(nextLine, clock.Milliseconds + chance.Next((int)FirstLineMs)), 0);
            State = s;
            if (s is not (Connection.Online or Connection.Retrying or Connection.Connecting)) line?.Close();
            if (s is not (Connection.Retrying or Connection.Connecting or Connection.Offline)) outSince = 0;
            Changed?.Invoke();
        }
    }
}
