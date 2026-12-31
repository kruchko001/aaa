#nullable enable annotations
using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;
using Xunit;

namespace Astra.Tests;

public sealed class HandClock : ISteadyClock
{
    public long Milliseconds { get; set; } = 5_000;
}

public sealed class MemoryStore : IStore
{
    public readonly Dictionary<string, string> texts = new();
    public string Read(string key) => texts.TryGetValue(key, out string? v) ? v : "";
    public void Write(string key, string value) => texts[key] = value;
    public void Delete(string key) => texts.Remove(key);
}

/// <summary>The saving contract of the real server in miniature, with a network that loses things on demand.</summary>
public sealed class FakeServer : ITransport
{
    private readonly HandClock clock;
    private readonly VillageRules rules = new(GoldenTests.Content);
    private readonly Dictionary<string, string> answered = new();
    private string token = "";
    private long seq, revision = 1, sessions, written;
    public readonly Village village;
    public Func<bool> loseRequest = () => false;
    public Func<bool> loseReply = () => false;
    /// <summary>The key that opens the town.</summary>
    public string key = "s";
    /// <summary>Lets a test change the truth behind the client's back.</summary>
    public Action<Village>? before;
    public int applied, contentSent;
    /// <summary>A mistake of the server: it cannot carry out actions in which this word occurs.</summary>
    public string? failsAt;
    /// <summary>The town it sends cannot be computed.</summary>
    public bool broken;
    /// <summary>The game data this server has. They differ in nothing but their name.</summary>
    public string version = GoldenTests.Content.version;
    /// <summary>The names of the game data in other languages: language to version and table.</summary>
    public readonly Dictionary<string, (string version, string table)> words = new();
    /// <summary>The battle that still runs, how many orders it has, and whether the server can count it now.</summary>
    public long openBattle;
    public int orders;
    public bool countsBattles = true;
    /// <summary>The last battle that is over, and how it ended: whoever asks again hears the same.</summary>
    public (long id, string hash) over;
    /// <summary>Nobody had been sent into that battle.</summary>
    public bool withdrawn;
    public SeasonSign? season;
    /// <summary>Until then there is peace, and until then somebody attacks the town.</summary>
    public long shieldUntil, raidedUntil;
    /// <summary>The player's alliance, its board and its war.</summary>
    public Membership? membership;
    public readonly List<News> news = new();
    public WarSign sign = new() { state = "" };
    /// <summary>What devices have told about their errors.</summary>
    public readonly List<Report> reports = new();
    /// <summary>The towns this server remembers, by their marks; how many it has sent in which form; and a mistake in the next change.</summary>
    private readonly Dictionary<string, JObject> marks = new();
    public int whole, changes, same;
    /// <summary>So many answers to look at were still the same.</summary>
    public int unchanged;
    public bool wrongChange;
    public string lastBody = "";
    public IReadOnlyDictionary<string, string> lastHeaders = new Dictionary<string, string>();
    /// <summary>The game data the session was told to use.</summary>
    private string told = "";
    /// <summary>When what was asked, without the parameters. Regular questions are written down one by one, as town, war and news.</summary>
    public readonly List<(long at, string path)> asked = new();
    /// <summary>Answers instead of the server if it is not null: a status and a body.</summary>
    public Func<string, (int, string)?> instead = _ => null;

    public FakeServer(HandClock clock)
    {
        this.clock = clock;
        village = Village.Create(GoldenTests.Content, Now);
    }

    /// <summary>Hears of every action just before it is done, with the numbers that things have here.</summary>
    public Action<PlayerAction>? does;
    /// <summary>So long the device has slept, and its clock with it.</summary>
    public long slept;
    /// <summary>The server lives in another time than the device, and is always a little later.</summary>
    public long Now => clock.Milliseconds + slept + 1_800_000_000_040;

    public void SignInElsewhere() => token = "other";

    private Town View()
    {
        // what is sent is a copy: the truth stays as the last step has left it
        Village village = JsonConvert.DeserializeObject<Village>(JsonConvert.SerializeObject(this.village))!;
        rules.Settle(village, Now);
        if (raidedUntil <= Now) raidedUntil = 0;
        return new Town
        {
            serverTime = Now, revision = revision, name = "Test", village = village, openBattle = openBattle, membership = membership,
            shieldUntil = shieldUntil, raidedUntil = raidedUntil, season = season,
        };
    }

    /// <summary>As Slim.java does it, but changes are named only at the top.</summary>
    private object Slim(string has)
    {
        Town town = View();
        JObject now = JObject.Parse(JsonConvert.SerializeObject(town));
        if (broken) now["village"]!["buildings"] = null;
        now.Remove("serverTime");
        now.Remove("revision");
        string mark = GoldenTests.Fnv(now.ToString(Formatting.None));
        JObject answer = new() { ["serverTime"] = town.serverTime, ["revision"] = town.revision };
        if (has == mark)
        {
            same++;
            return answer;
        }
        answer["mark"] = mark;
        marks[mark] = now;
        if (!marks.TryGetValue(has, out JObject? old))
        {
            whole++;
            answer.Merge(now);
            return answer;
        }
        changes++;
        JObject other = new();
        foreach (JProperty p in now.Properties())
            if (!JToken.DeepEquals(p.Value, old[p.Name])) other[p.Name] = new JObject { ["="] = p.Value };
        answer["change"] = new JObject { ["~"] = other };
        answer["sum"] = wrongChange ? "0000000000000000" : TownReader.Sum(town.village);
        wrongChange = false;
        return answer;
    }

    /// <summary>Forgets all towns, as after a new start.</summary>
    public void Forget() => marks.Clear();

    /// <summary>The town as it was before.</summary>
    public void BringBack(Action<Village> how)
    {
        how(village);
        revision -= 2;
    }

    /// <summary>Somebody of the alliance says something, or something happens there.</summary>
    public void Say(string who, string kind = "say") => news.Insert(0, new News { id = news.Count + 1, at = Now, kind = kind, who = who, other = "", n = 1 });

    public Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers)
    {
        if (loseRequest()) return Task.FromResult(new HttpReply(0, ""));
        Assert.Equal(method == "POST", body != null);
        bool open = path is "/v1/accounts" or "/v1/sessions" || path.StartsWith("/v1/content/") || path.StartsWith("/v1/words/");
        Assert.Equal(open ? GameClient.Protocol.ToString() : null, headers.GetValueOrDefault("X-Astra-Protocol")); // the session remembers it
        Assert.Equal(!open, headers.ContainsKey("Authorization"));
        lastHeaders = headers;
        asked.Add((clock.Milliseconds, path.Split('?')[0]));
        lastBody = body ?? "";
        if (instead(path) is (int, string) other) return Task.FromResult(new HttpReply(other.Item1, other.Item2));
        (int status, object reply) = Answer(path, body, headers);
        string text = reply as string ?? JsonConvert.SerializeObject(reply);
        if (loseReply()) return Task.FromResult(new HttpReply(0, ""));
        if (headers.TryGetValue("Has", out string? has))
        {
            Assert.Equal("GET", method);
            if (has == TownReader.Sum(text) && ++unchanged > 0) return Task.FromResult(new HttpReply(304, ""));
        }
        return Task.FromResult(new HttpReply(status, text));
    }

    private static readonly string File = System.IO.File.ReadAllText(System.IO.Path.Combine(GoldenTests.Root, "content/astra-content.json"));

    private string Data => File.Replace(GoldenTests.Content.version, version);

    private List<News> Fresh(long after) => news.Where(n => n.id > after).Take(40).ToList();

    private (int, object) Answer(string path, string body, IReadOnlyDictionary<string, string> headers)
    {
        if (path == "/v1/accounts") return (200, new Registered { accountId = 1, secret = "s" });
        if (path == "/v1/sessions")
        {
            if (JsonConvert.DeserializeObject<SignIn>(body)!.secret != key) return (401, new Failure { code = "UNKNOWN_ACCOUNT" });
            token = "t" + ++sessions;
            seq = 0;
            told = version;
            return (200, new { token, contentVersion = version, contentSum = TownReader.Sum(Data), words = words.ToDictionary(w => w.Key, w => w.Value.version), town = Slim(headers["Town"]), war = membership != null ? sign : null, news = membership != null ? Fresh(JsonConvert.DeserializeObject<SignIn>(body)!.look.news) : null });
        }
        if (path.StartsWith("/v1/content") && ++contentSent > 0)
            return (200, Data);
        if (path.StartsWith("/v1/words/"))
            return words.FirstOrDefault(w => path == "/v1/words/" + w.Key + "/" + w.Value.version) is { Key: not null } w ? (200, w.Value.table) : (404, new Failure { code = "NOTHING_THERE" });
        if (headers["Authorization"] != "Bearer " + token) return (401, new Failure { code = "SESSION_ENDED" });
        if (path == "/v1/report")
        {
            reports.Add(JsonConvert.DeserializeObject<Report>(body)!);
            return (200, "");
        }
        if (told != version) return (409, new Failure { code = "CONTENT_STALE" });
        if (path == "/v1/link/alone")
        {
            Registered me = JsonConvert.DeserializeObject<Registered>(body)!;
            if (key != me.next && key != me.secret) return (401, new Failure { code = "UNKNOWN_ACCOUNT" });
            key = me.next;
            return (200, new Link { devices = 1 });
        }
        if (path == "/v1/ranking") return (200, new Ranking { best = new() { new() { name = "Test", place = 1 } }, me = new() { name = "Test", place = 1 } });
        if (path == "/v1/glory/claim") return (200, Slim(headers["Town"]));
        if (path.EndsWith("/award") && ++revision > 0) return (200, Slim(headers["Town"]));
        if (path == "/v1/alliance/say")
        {
            Say("Test");
            return (200, Slim(headers["Town"]));
        }
        if (path == "/v1/battles/7/start")
        {
            openBattle = 7;
            return (200, new { town = Slim(headers["Town"]), record = new BattleRecord() });
        }
        if (openBattle > 0 && path == "/v1/battles/" + openBattle + "/orders")
        {
            OrderBatch some = JsonConvert.DeserializeObject<OrderBatch>(body)!;
            return (200, new OrdersTaken { total = orders = some.from + some.brief.Count / 5 });
        }
        if (openBattle > 0 && countsBattles && path == "/v1/battles/" + openBattle + "/finish")
        {
            long id = openBattle;
            openBattle = 0;
            revision++;
            OrderBatch? rest = string.IsNullOrEmpty(body) ? null : JsonConvert.DeserializeObject<OrderBatch>(body);
            if (rest != null) orders = rest.from + rest.brief.Count / 5;
            over = (id, rest?.hash ?? "as far as is known");
            return (200, new { battleId = id, outcome = withdrawn ? null : new Outcome { result = new BattleResult { hash = rest?.hash ?? "as far as is known" } }, town = Slim(headers["Town"]) });
        }
        if (over.id > 0 && path == "/v1/battles/" + over.id + "/finish")
            return (200, new { battleId = over.id, outcome = new Outcome { result = new BattleResult { hash = over.hash } }, town = Slim(headers["Town"]) });
        if (path != "/v1/actions") return (404, new Failure { code = "NOTHING_THERE" });
        before?.Invoke(village);
        if (failsAt != null && body.Contains(failsAt)) return (500, new Failure { code = "SERVER_ERROR" });
        List<ActionAnswer> answers = new();
        ActionBatch batch = JsonConvert.DeserializeObject<ActionBatch>(body)!;
        long at = Math.Max(written, Now - 180_000);
        village.numbered = new Spots();
        foreach (PlayerAction a in batch.actions ?? new())
        {
            at = Math.Max(at, Now - a.ago);
            if (!answered.TryGetValue(a.id, out string? code))
            {
                if (a.seq != seq + 1) return (409, new Failure { code = "SEQUENCE_GAP" });
                rules.Settle(village, at);
                does?.Invoke(a.Named(n => n < 0 ? village.numbered.Or(-n, -n) : n));
                code = rules.Apply(village, a, at);
                if (code == VillageRules.OK && village.numbered.Or(a.made, a.made) != a.made) code = "#" + village.numbered.Get(a.made); // done, but under another number
                answered[a.id] = code;
                written = Now;
                applied++;
                revision++;
            }
            seq = Math.Max(seq, a.seq);
            int made = code.StartsWith('#') ? int.Parse(code.Substring(1)) : 0;
            bool done = made > 0 || code == VillageRules.OK;
            rules.Number(village, a, !done ? 0 : made > 0 ? made : a.made);
            if (!done || made > 0) answers.Add(new ActionAnswer { id = a.id, code = done ? VillageRules.OK : code, made = made });
        }
        village.numbered = null;
        Look look = batch.look ?? new Look { town = true };
        bool sends = look.town || batch.actions?.Count > 0;
        if (sends) asked.Add((clock.Milliseconds, "town"));
        if (look.war) asked.Add((clock.Milliseconds, "war"));
        if (look.news >= 0) asked.Add((clock.Milliseconds, "news"));
        return (200, new
        {
            answers = answers.Count > 0 ? answers : null,
            town = sends ? Slim(headers["Town"]) : null,
            war = look.war && membership != null ? sign : null,
            news = look.news >= 0 && membership != null ? Fresh(look.news) : null,
        });
    }
}

/// <summary>Answers only when it is told to.</summary>
public sealed class SlowServer : ITransport
{
    private readonly ITransport real;
    private readonly List<Action> waiting = new();
    public bool waits = true;
    /// <summary>The server answers at once, only nobody reads it yet: so it is with an app that has been put aside.</summary>
    public bool hears;

    public SlowServer(ITransport real) => this.real = real;

    public Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers)
    {
        if (!waits) return real.Send(method, path, body, headers);
        TaskCompletionSource<HttpReply> done = new();
        if (hears)
        {
            Task<HttpReply> reply = real.Send(method, path, body, headers);
            waiting.Add(async () => done.SetResult(await reply));
        }
        else waiting.Add(async () => done.SetResult(await real.Send(method, path, body, headers)));
        return done.Task;
    }

    public void Answer()
    {
        List<Action> all = new(waiting);
        waiting.Clear();
        all.ForEach(a => a());
    }
}

/// <summary>A line that stands still: whatever is sent meanwhile is given up by the app, and reaches the server all the same as soon as the line goes on.</summary>
public sealed class StuckLine : ITransport
{
    private readonly ITransport real;
    private readonly HandClock clock;
    private readonly List<Action> under = new();
    public bool stuck;

    public StuckLine(ITransport real, HandClock clock) => (this.real, this.clock) = (real, clock);

    public Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers)
    {
        if (!stuck) return real.Send(method, path, body, headers);
        under.Add(() => real.Send(method, path, body, headers));
        clock.Milliseconds += 10_000; // so long the app waits for an answer
        return Task.FromResult(new HttpReply(0, ""));
    }

    /// <summary>Everything that was given up arrives.</summary>
    public void GoOn()
    {
        stuck = false;
        under.ForEach(a => a());
        under.Clear();
    }
}

/// <summary>A line on which everything takes its time, there and back.</summary>
public sealed class LongLine : ITransport
{
    private readonly ITransport real;
    private readonly HandClock clock;
    private readonly Random chance;
    private readonly int longest;
    private readonly List<(long at, Action then)> under = new();

    public LongLine(ITransport real, HandClock clock, int longest, int seed) => (this.real, this.clock, this.longest, chance) = (real, clock, longest, new Random(seed));

    private void Later(Action then) => under.Add((clock.Milliseconds + chance.Next(longest), then));

    public Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers)
    {
        TaskCompletionSource<HttpReply> done = new();
        Later(() =>
        {
            HttpReply reply = real.Send(method, path, body, headers).Result;
            Later(() => done.SetResult(reply));
        });
        return done.Task;
    }

    /// <summary>Whatever has arrived by now.</summary>
    public void Bring()
    {
        for (int i; (i = under.FindIndex(u => u.at <= clock.Milliseconds)) >= 0;)
        {
            Action then = under[i].then;
            under.RemoveAt(i);
            then();
        }
    }
}

public class ClientTests
{
    /// <summary>So many buildings a new town has.</summary>
    private static readonly int Begun = GoldenTests.Content.start.buildings.Count;
    private readonly HandClock clock = new();
    private readonly MemoryStore store = new();
    private readonly FakeServer server;

    public ClientTests() => server = new FakeServer(clock);

    private GameClient NewClient() => new(server, store, clock);

    private static PlayerAction Place(string what, int x, int y) => new() { type = "place", target = what, x = x, y = y };

    private void Pass(GameClient c, long ms)
    {
        for (long t = 0; t < ms; t += 100)
        {
            clock.Milliseconds += 100;
            if (watching) c.Watch();
            c.Tick();
            c.Settle();
        }
        Assert.True(mayStop || c.State != Connection.Stopped, c.Broken);
    }

    /// <summary>Whether this test is about errors that stop the game.</summary>
    private bool mayStop;
    /// <summary>The player has the window of the alliance open.</summary>
    private bool watching;

    [Fact]
    public async Task ShowsAtOnceAndConfirmsLater()
    {
        GameClient c = NewClient();
        await c.Connect();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Assert.Equal(Begun + 1, c.Shown.buildings.Count);
        Assert.Equal(Begun, server.village.buildings.Count);
        Pass(c, 2_000);
        Assert.Equal(Begun + 1, server.village.buildings.Count);
        Assert.Equal(0, c.UnsentCount);
        Assert.Equal(server.village.Digest().Length, c.Shown.Digest().Length);
    }

    /// <summary>The first picture is drawn before the town has come. Whatever a window asks the client then has an answer: an exception would stop the game.</summary>
    [Fact]
    public async Task EverythingCanBeAskedBeforeTheTownHasCome()
    {
        server.loseRequest = () => true;
        GameClient c = NewClient();
        List<string> broken = new();
        for (int round = 0; round < 2; round++)
        {
            foreach (System.Reflection.PropertyInfo p in typeof(GameClient).GetProperties())
            {
                if (!p.CanRead || p.GetIndexParameters().Length > 0) continue;
                try { p.GetValue(c); }
                catch (System.Reflection.TargetInvocationException e) { broken.Add(p.Name + (round == 0 ? " at the beginning: " : " without a line: ") + e.InnerException!.GetType().Name); }
            }
            await Assert.ThrowsAsync<RequestFailed>(() => c.Connect());
        }
        Assert.Equal(new List<string>(), broken);
    }

    /// <summary>The app was closed during a battle: the next start has it counted and says so once.</summary>
    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task ABattleThatWasCutOffIsCounted(bool counted)
    {
        server.openBattle = 7;
        server.countsBattles = counted;
        List<long> told = new();
        for (int start = 0; start < 2; start++)
        {
            GameClient c = NewClient();
            c.CutOff += (id, whole) => told.Add(whole ? -id : id);
            await c.Connect();
            Assert.Equal(Connection.Online, c.State);
        }
        Assert.Equal(counted ? new long[] { 7 } : Array.Empty<long>(), told);
        Assert.Equal(counted ? 0 : 7, server.openBattle);
    }

    /// <summary>If nobody had been sent, nothing has happened that there would be something to tell of.</summary>
    [Fact]
    public async Task NobodyHearsOfABattleWithoutTroops()
    {
        server.openBattle = 7;
        server.withdrawn = true;
        GameClient c = NewClient();
        c.CutOff += (_, _) => Assert.Fail("told of battle 7");
        await c.Connect();
        Assert.Equal((Connection.Online, 0L), (c.State, server.openBattle));
        server.openBattle = 7; // and the same for whoever ends it by hand
        Assert.Null(await c.FinishBattle(7, 0, new(), "hash"));
    }

    /// <summary>The battle has begun, but the answer got lost, and the app has to sign in anew before it asks again. It does not take that battle for one that was cut off.</summary>
    [Fact]
    public async Task SigningInDoesNotEndABattleThatBegins()
    {
        GameClient c = NewClient();
        List<long> told = new();
        c.CutOff += (id, _) => told.Add(id);
        await c.Connect();
        server.loseReply = () => true;
        await Assert.ThrowsAsync<RequestFailed>(() => c.BeginBattle(new Offer { battleId = 7 }));
        server.loseReply = () => false;
        server.version = "newer";
        for (int i = 0; i < 70; i++) Pass(c, 1_000);
        Assert.Equal((Connection.Online, "newer", 7L), (c.State, c.Content.version, server.openBattle));
        Assert.NotNull(await c.BeginBattle(new Offer { battleId = 7 }));
        Assert.Empty(told);
        await c.Connect(); // and this one has been left without an end
        Assert.Equal((0L, 7L), (server.openBattle, told.Single()));
    }

    /// <summary>The line dies in the middle of a battle and the player goes home, or closes the app, before the end of it has got through: it counts in full all the same.</summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task ABattleThatEndedWithoutALineCountsInFull(bool closed)
    {
        GameClient c = NewClient();
        await c.Connect();
        Assert.NotNull(await c.BeginBattle(new Offer { battleId = 7 }));
        List<Order> all = new() { new Order(1, Order.DEPLOY, 0, 1000, 1000), new Order(2, Order.DEPLOY, 0, 2000, 1000), new Order(9, Order.DEPLOY, 0, 3000, 1000) };
        int sent = await c.SendOrders(7, 0, all.GetRange(0, 1));
        server.loseRequest = () => true;
        await Assert.ThrowsAsync<RequestFailed>(() => c.FinishBattle(7, sent, all, "as it ended here"));
        if (closed) c = NewClient();
        List<(long, bool)> told = new();
        c.CutOff += (id, whole) => told.Add((id, whole));
        server.loseRequest = () => false;
        if (closed) await c.Connect();
        for (int i = 0; i < 700; i++)
        {
            Pass(c, 100);
            c.SettleWhatHangs();
        }
        Assert.Equal((0L, 3), (server.openBattle, server.orders));
        Assert.Equal((7L, true), told.Single());
        Assert.Equal("", store.Read("owed"));
        server.openBattle = 8; // what is left of an old battle is not told of another one
        store.Write("owed", "{\"battleId\":7,\"whole\":{\"brief\":[1,0,0,5,5],\"hash\":\"old\"}}");
        c = NewClient();
        c.CutOff += (id, whole) => told.Add((id, whole));
        await c.Connect();
        Assert.Equal((8L, false), told.Last());
        Assert.Equal("", store.Read("owed"));
    }

    /// <summary>The server has counted the battle, but the app was closed before the answer came. The next start tells of it, once.</summary>
    [Fact]
    public async Task ABattleWhoseAnswerNobodySawIsToldOf()
    {
        GameClient c = NewClient();
        await c.Connect();
        Assert.NotNull(await c.BeginBattle(new Offer { battleId = 7 }));
        server.loseReply = () => true;
        await Assert.ThrowsAsync<RequestFailed>(() => c.FinishBattle(7, 0, new() { new Order(1, Order.DEPLOY, 0, 1000, 1000) }, "as it ended here"));
        Assert.Equal(0, server.openBattle);
        server.loseReply = () => false;
        List<(long, bool)> told = new();
        for (int start = 0; start < 2; start++)
        {
            c = NewClient();
            c.CutOff += (id, whole) => told.Add((id, whole));
            await c.Connect();
        }
        Assert.Equal((7L, true), told.Single());
        Assert.Equal("", store.Read("owed"));
    }

    /// <summary>The sign-in asks about the battle that is still open, and so does whoever is at home meanwhile. One question is enough, and its answer is told once.</summary>
    [Fact]
    public async Task ABattleIsBroughtToItsEndOnlyOnce()
    {
        server.openBattle = 7;
        store.Write("owed", "{\"battleId\":7,\"whole\":{\"brief\":[1,0,0,5,5],\"hash\":\"as it ended here\"}}");
        SlowServer way = new(server) { waits = false };
        GameClient c = new(way, store, clock);
        List<(long, bool)> told = new();
        c.CutOff += (id, whole) => told.Add((id, whole));
        c.Changed += () => way.waits = c.State == Connection.Online; // from then on every answer takes its time
        Task start = c.Connect();
        for (int i = 0; i < 100; i++)
        {
            clock.Milliseconds += 1_000;
            c.SettleWhatHangs();
        }
        Assert.Empty(told);
        c.Changed += () => way.waits = false;
        way.waits = false;
        way.Answer();
        await start;
        Assert.Equal(1, server.asked.Count(a => a.path == "/v1/battles/7/finish"));
        Assert.Equal((7L, true), told.Single());
    }

    // ---------------------------------------------------------------- peace, and attacks by others

    /// <summary>The rank of a season gives something until its last day is over, also on a phone that is open at that moment and has asked nobody.</summary>
    [Fact]
    public async Task TheRankEndsWithItsSeason()
    {
        server.village.rank = 7;
        server.village.allianceRank = 3;
        server.season = new() { phase = "claim", until = server.Now + 20_000, rank = 7 };
        GameClient c = NewClient();
        await c.Connect();
        Assert.Equal((7, 3), (c.Shown.rank, c.Shown.allianceRank));
        clock.Milliseconds += 19_000;
        c.Settle();
        Assert.Equal((7, 3), (c.Shown.rank, c.Shown.allianceRank));
        clock.Milliseconds += 1_500;
        c.Settle();
        Assert.Equal((0, 0), (c.Shown.rank, c.Shown.allianceRank));
    }

    /// <summary>The town does not know that it is at peace, only the server does. A second treaty is refused before Crowns are paid for it.</summary>
    [Fact]
    public async Task NobodySignsATreatyInPeace()
    {
        server.village.resources["crowns"] = 5_000;
        server.shieldUntil = server.Now + 60_000;
        GameClient c = NewClient();
        await c.Connect();
        PlayerAction Treaty() => new() { type = "treaty", x = 0 };
        Assert.True(c.Peace);
        Assert.Equal(VillageRules.TREATY_RUNS, c.Do(Treaty()));
        Assert.Equal((0, 5_000L), (c.UnsentCount, c.Shown.Amount("crowns")));
        Pass(c, 61_000);
        Assert.False(c.Peace);
        Assert.Equal(VillageRules.OK, c.Do(Treaty()));
        Assert.True(c.Peace); // at once, before the server has answered
        Assert.InRange(c.ShieldUntil - c.Now, 23 * 3_600_000L, 25 * 3_600_000L);
        Assert.Equal(VillageRules.TREATY_RUNS, c.Do(Treaty()));
        Assert.Equal(1, c.UnsentCount);
    }

    /// <summary>While somebody attacks the town its owner stands before closed gates, and wants to know when it is over.</summary>
    [Fact]
    public async Task UnderAttackTheTownIsAskedForMoreOften()
    {
        server.raidedUntil = server.Now + 12_000;
        GameClient c = NewClient();
        await c.Connect();
        Assert.True(c.RaidedUntil > c.Now);
        long start = clock.Milliseconds;
        Pass(c, 90_000);
        Assert.Equal("10 20 80", Rhythm("/v1/actions", start));
        Assert.Equal(0, c.RaidedUntil);
    }

    /// <summary>After an update of the game the device still has the content of the old one, in whatever form that was.</summary>
    [Theory]
    [InlineData("{\"version\":\"old\"}")]
    [InlineData("{\"version\":\"old\",\"buildings\":[")]
    [InlineData("[]")]
    public async Task OldContentIsReplaced(string kept)
    {
        store.Write("content", kept);
        GameClient c = NewClient();
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(GoldenTests.Content.version, c.Content.version);
        await NewClient().Connect();
        Assert.Equal(1, server.contentSent); // the second start uses what the first one kept
    }

    /// <summary>The names come from the server in the player's language, are kept on the device, and are fetched again when they or the game data have changed.</summary>
    [Fact]
    public async Task NamesComeInThePlayersLanguage()
    {
        int Asked() => server.asked.Count(a => a.path.StartsWith("/v1/words/"));
        server.words["de"] = ("1", "{\"Farm\": \"Bauernhof\"}");
        async Task<GameClient> Started(string language)
        {
            GameClient c = new(server, store, clock, language);
            await c.Connect();
            Assert.Equal(Connection.Online, c.State);
            return c;
        }
        GameClient german = await Started("de");
        Assert.Equal("Bauernhof", german.Content.Building("farm").name);
        Assert.Equal("House", german.Content.Building("house").name); // not translated yet
        Assert.Equal("Farm", (await Started("en")).Content.Building("farm").name);
        Assert.Equal("Farm", (await Started("fr")).Content.Building("farm").name); // the server has no French
        Assert.Equal("Bauernhof", (await Started("de")).Content.Building("farm").name);
        Assert.Equal(1, Asked()); // it was kept

        server.words["de"] = ("2", "{\"Farm\": \"Hof\"}"); // a correction
        german = await Started("de");
        Assert.Equal("Hof", german.Content.Building("farm").name);
        server.version = "newer"; // while the app is running
        await german.Ranking();
        Assert.Equal("newer", german.Content.version);
        Assert.Equal("Hof", german.Content.Building("farm").name);
        Assert.Equal(2, Asked());

        server.words["de"] = ("3", "not a table");
        Assert.Equal("Farm", (await Started("de")).Content.Building("farm").name); // English instead of a game that does not start
        server.instead = path => path.StartsWith("/v1/words/") ? (500, "") : null;
        Assert.Equal("Farm", (await Started("de")).Content.Building("farm").name);
    }

    /// <summary>The server calls a town that is nobody's by its English name. Players are called what they call themselves, even if a place has the same name.</summary>
    [Fact]
    public async Task TownsOfNobodyAreCalledInThePlayersLanguage()
    {
        string place = GoldenTests.Content.missions[0].name;
        server.words["de"] = ("1", JsonConvert.SerializeObject(new Dictionary<string, string> { [place] = "Dort" }));
        GameClient c = new(server, store, clock, "de");
        await c.Connect();
        foreach ((string kind, string said) in new[] { ("mission", "Dort"), ("barbarian", "Dort"), ("strike", "Dort"), ("raid", place), ("war", place), ("friendly", place) })
        {
            server.instead = path => path == "/v1/battles" ? (200, JsonConvert.SerializeObject(new Offer { kind = kind, opponent = place }))
                : path == "/v1/battles/1/replay" ? (200, JsonConvert.SerializeObject(new Replay { kind = kind, opponent = place })) : null;
            Assert.Equal(said, (await c.FindBattle(new BattleRequest())).opponent);
            Assert.Equal(said, (await c.LoadReplay(1)).opponent);
        }
        server.instead = path => path != "/v1/battles" ? null : (200, JsonConvert.SerializeObject(new[]
        {
            new LogEntry { kind = "barbarian", opponent = place }, new LogEntry { kind = "strike", opponent = place, rival = 7 }, new LogEntry { kind = "strike", opponent = "Somebody" },
        }));
        Assert.Equal(new[] { "Dort", place, "Somebody" }, (await c.BattleLog()).Select(e => e.opponent));
    }

    /// <summary>In a World War the server marks the names of barbarians, because the other side can be players too.</summary>
    [Fact]
    public async Task BarbariansOfAWorldWarAreCalledInThePlayersLanguage()
    {
        string band = GoldenTests.Content.alliances.bands[0].name, place = GoldenTests.Content.bots[0].name;
        server.words["de"] = ("1", JsonConvert.SerializeObject(new Dictionary<string, string> { [band] = "Die", [place] = "Dort" }));
        WarSide Side(string name, string first, string second) => new() { name = name, spots = new() { new WarSpot { name = first, by = second }, new WarSpot { name = second, by = "" } } };
        server.instead = path => path switch
        {
            "/v1/war" => (200, JsonConvert.SerializeObject(new War { sides = new() { Side(band, place, "~" + place + " 2"), Side("~" + band, "~" + place, "~" + place + " 2") } })),
            "/v1/war/1" => (200, JsonConvert.SerializeObject(new Scouted { name = "~" + place })),
            "/v1/battles" => (200, JsonConvert.SerializeObject(new[] { new LogEntry { kind = "war", opponent = "~" + place }, new LogEntry { kind = "war", opponent = place } })),
            "/v1/battles/1/replay" => (200, JsonConvert.SerializeObject(new Replay { kind = "war", attacker = "~" + place, opponent = place })),
            _ => null,
        };
        foreach ((string language, string they, string there) in new[] { ("de", "Die", "Dort"), ("en", band, place) })
        {
            GameClient c = new(server, store, clock, language);
            await c.Connect();
            War war = await c.LoadWar();
            Assert.Equal(new[] { band, they }, war.sides.Select(s => s.name)); // an alliance may have the same name
            Assert.Equal(new[] { place, there + " 2", there, there + " 2" }, war.sides.SelectMany(s => s.spots).Select(s => s.name));
            Assert.Equal(there + " 2", war.sides[0].spots[0].by);
            Assert.Equal(there, (await c.ScoutWar(1)).name);
            Assert.Equal(new[] { there, place }, (await c.BattleLog()).Select(e => e.opponent));
            Replay r = await c.LoadReplay(1);
            Assert.Equal((there, place), (r.attacker, r.opponent));
        }
    }

    /// <summary>The record says who came along, the orders who was sent into battle: planes more than once, a detachment all together.</summary>
    [Fact]
    public void AReplayTellsWhoWasUsed()
    {
        Replay r = new() { record = new BattleRecord(), orders = new() };
        foreach ((int count, int detachment) in new[] { (2, 0), (3, 0), (4, 1), (5, 2) }) r.record.army.Add(new BattleRecord.ArmySlot { count = count, detachment = detachment });
        foreach ((string kind, int slot) in new[] { (Order.DEPLOY, 0), (Order.DEPLOY, 1), (Order.DEPLOY, 0), (Order.DEPLOY, 0), (Order.DETACH, 1), (Order.INVOKE, 1), (Order.INVOKE, 1) }) r.orders.Add(new Order(1, kind, slot, 5, 5));
        Assert.Equal(new[] { 2, 1, 4, 0 }, Enumerable.Range(0, 4).Select(r.Sent));
        Assert.Equal(new[] { 0, 2 }, Enumerable.Range(0, 2).Select(i => r.Given(Order.INVOKE, i)));
    }

    /// <summary>The operators put newer game data on the server while the app is running: whatever the player does next simply works.</summary>
    [Fact]
    public async Task NewerGameDataAreFetchedByWhateverComesNext()
    {
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        server.version = "newer";
        Assert.Single((await c.Ranking()).best);
        Assert.Equal("newer", c.Content.version);
        Pass(c, 200);
        Assert.Equal(0, c.UnsentCount); // and what had not been sent yet follows at once
        Assert.Equal(Begun + 1, server.village.buildings.Count);
        server.version = "newest";
        await c.ClaimGlory();
        Assert.Equal("newest", c.Content.version);
        server.version = "again";
        Pass(c, 60_000); // and if the player does nothing, the next look finds them
        Assert.Equal("again", c.Content.version);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(4, server.contentSent);
    }

    /// <summary>The server's time counts for training and building: what waits here, starts late there.</summary>
    [Fact]
    public async Task AnActionAfterAQuietWhileIsSentSoon()
    {
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 5_000);
        c.Do(Place("barracks", 21, 15));
        Pass(c, 2_000);
        Assert.Equal(0, c.UnsentCount);
        Assert.Equal(Begun + 1, server.village.buildings.Count);
    }

    [Fact]
    public async Task WithoutAnAnswerNewActionsDoNotShortenTheWait()
    {
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        int tries = 0;
        server.loseRequest = () => { tries++; return true; };
        c.Do(Place("barracks", 21, 15));
        for (int i = 0; i < 60; i++)
        {
            c.Do(new PlayerAction { type = "move", building = 4, x = 21 + i % 2, y = 15 });
            Pass(c, 1_000);
        }
        Assert.InRange(tries, 4, 9);
        Assert.Equal(Connection.Retrying, c.State);
    }

    /// <summary>The app knows for how long the server has been silent, and says nothing about a hiccup.</summary>
    [Fact]
    public async Task HowLongTheServerIsSilent()
    {
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        Assert.Equal(0, c.OutFor);
        server.loseRequest = () => true;
        c.Do(Place("barracks", 21, 15));
        Pass(c, 6_000);
        Assert.InRange(c.OutFor, 4_000, 5_000);
        Pass(c, 120_000);
        Assert.InRange(c.OutFor, 124_000, 125_000); // failing again does not begin it anew
        clock.Milliseconds += 300_000;
        Pass(c, 100);
        Assert.InRange(c.OutFor, 1, 100); // the app was away
        Pass(c, 40_000);
        Assert.InRange(c.OutFor, 40_000, 40_100);

        server.loseRequest = () => false;
        c.TryNow(); // the longest pause is not waited for
        Pass(c, 100);
        Assert.Equal((Connection.Online, 0L, 0), (c.State, c.OutFor, c.UnsentCount));
        Assert.Equal(Begun + 1, server.village.buildings.Count);

        server.loseRequest = () => true;
        c.Do(Place("house", 15, 21));
        Pass(c, 3_000);
        Assert.InRange(c.OutFor, 1_000, 2_000); // counted anew
    }

    // ---------------------------------------------------------------- the regular questions

    private string Rhythm(string path, long since) => string.Join(" ", server.asked.Where(a => a.path == path && a.at > since).Select(a => (a.at - since) / 1000.0));

    /// <summary>Everything together with the town, as long as the player does not look at the war or the board; and less often while nobody touches the phone.</summary>
    [Fact]
    public async Task TheRhythmAtHome()
    {
        server.membership = new Membership { id = 9, name = "Us", war = "battle", attacksLeft = 2 };
        server.sign = new WarSign { state = "battle", attacksLeft = 2 };
        GameClient c = NewClient();
        await c.Connect();
        long start = clock.Milliseconds;
        Pass(c, 61_000);
        foreach (string what in new[] { "war", "news", "/v1/actions" }) Assert.Equal("30 60", Rhythm(what, start)); // they came with the sign-in
        c.Quiet = true;
        Pass(c, 29_000);
        start = clock.Milliseconds;
        Pass(c, 181_000);
        Assert.Equal("90 180", string.Join(" ", server.asked.Where(a => a.path == "town" && a.at > start).Select(a => Math.Round((a.at - start) / 1000.0))));
        Pass(c, 60_000);
        int asked = server.asked.Count(a => a.path == "town");
        c.Quiet = false; // a finger, and what it sees is too old
        Pass(c, 100);
        Assert.Equal(asked + 1, server.asked.Count(a => a.path == "town"));
        c.Quiet = true;
        c.Quiet = false;
        Pass(c, 100);
        Assert.Equal(asked + 1, server.asked.Count(a => a.path == "town"));
    }

    /// <summary>Whoever builds a whole row of things sends them together. But none of them waits for long: the server's time counts.</summary>
    [Fact]
    public async Task ActionsGoTogether()
    {
        GameClient c = NewClient();
        await c.Connect();
        long start = clock.Milliseconds;
        for (int i = 0; i < 12; i++)
        {
            Assert.Equal(VillageRules.OK, c.Do(new PlayerAction { type = "move", building = 4, x = 21 + i % 2, y = 15 }));
            Pass(c, 1_000);
        }
        Pass(c, 3_000);
        Assert.Equal("6 12", string.Join(" ", server.asked.Where(a => a.path == "/v1/actions" && a.at > start).Select(a => Math.Round((a.at - start) / 1000.0))));
        Assert.Equal((0, 12), (c.UnsentCount, server.applied));
    }

    /// <summary>A first farm stands after three seconds. Whoever goes on with it at once does so before the first step has been sent, and the server must not take both for the same moment.</summary>
    [Theory]
    [InlineData(false, false)]
    [InlineData(true, false)] // the line is dead meanwhile
    [InlineData(true, true)] // and the app is closed before it is back
    public async Task WhatIsFinishedInBetweenIsFinishedForTheServerToo(bool cut, bool closed)
    {
        foreach (string r in server.village.resources.Keys.ToList()) server.village.resources[r] = 5_000;
        server.village.buildings.Find(b => b.type == "towncenter").level = 3;
        GameClient c = NewClient();
        await c.Connect();
        List<string> back = new();
        c.TakenBack += (a, code) => back.Add(a.type + " " + code);
        server.loseRequest = () => cut;
        Assert.Equal(VillageRules.OK, c.Do(Place("farm", 21, 15)));
        int farm = c.Shown.buildings[^1].id;
        Pass(c, 1_500);
        Assert.Equal(VillageRules.OK, c.Do(new PlayerAction { type = "move", building = 4, x = 21, y = 21 }));
        Pass(c, 1_600);
        Assert.Equal(VillageRules.OK, c.Do(new PlayerAction { type = "upgrade", building = farm }));
        if (cut) Pass(c, 20_000);
        cut = false;
        if (closed)
        {
            c = NewClient();
            c.TakenBack += (a, code) => back.Add(a.type + " " + code);
            await c.Connect();
        }
        Pass(c, 40_000);
        Assert.Empty(back);
        Assert.Equal(0, c.UnsentCount);
        Assert.Equal(1, server.village.buildings.Find(b => b.id == farm).level);
        Pass(c, 45_000);
        Assert.Equal(2, c.Shown.buildings.Find(b => b.id == farm).level);
    }

    /// <summary>A step that waited for the line begins when the player did it, not when it arrived: otherwise "everything back within a minute" would end later here than there.</summary>
    [Fact]
    public async Task AStepBeginsWhenItWasDone()
    {
        foreach (string r in server.village.resources.Keys.ToList()) server.village.resources[r] = 5_000;
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        bool cut = true;
        server.loseRequest = () => cut;
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        long done = c.Now;
        int camp = c.Shown.buildings[^1].id;
        Pass(c, 20_000);
        cut = false;
        Pass(c, 20_000);
        Assert.Equal(0, c.UnsentCount);
        Village.Building there = server.village.buildings.Find(b => b.id == camp);
        Assert.InRange((there.job?.startedAt ?? there.since) - done, -200, 200);
    }

    /// <summary>While the player has the window of the alliance open: the town every 30 seconds, a war every 20, the board every 10.</summary>
    [Fact]
    public async Task TheRhythm()
    {
        server.membership = new Membership { id = 9, name = "Us", war = "battle", attacksLeft = 2 };
        server.sign = new WarSign { state = "battle", attacksLeft = 2, stars = 3, theirs = 1 };
        watching = true;
        GameClient c = NewClient();
        await c.Connect();
        long start = clock.Milliseconds;
        Pass(c, 61_000);
        Assert.Equal("30 60", Rhythm("town", start)); // it has just come with the sign-in
        Assert.Equal("20 40 60", Rhythm("war", start));
        Assert.Equal("10 20 30 40 50 60", Rhythm("news", start));
        Assert.Equal("10 20 30 40 50 60", Rhythm("/v1/actions", start)); // everything in one request
        Assert.Equal((3, 1), (c.War!.stars, c.War.theirs));

        // no war, no question about it; no alliance, no questions at all
        server.membership = new Membership { id = 9, name = "Us", war = "" };
        server.sign = new WarSign { state = "" };
        Pass(c, 30_000);
        Assert.Null(c.War);
        start = clock.Milliseconds;
        Pass(c, 41_000);
        Assert.Equal("", Rhythm("war", start));
        server.membership = null;
        Pass(c, 30_000);
        start = clock.Milliseconds;
        Pass(c, 121_000);
        Assert.Equal("", Rhythm("news", start));
        Assert.Equal(2, server.asked.Count(a => a.path == "/v1/actions" && a.at > start));
    }

    /// <summary>What happens in a war is known after 20 seconds, with everything the town has to know about it.</summary>
    [Fact]
    public async Task AWarThatBeginsIsNoticedAtOnce()
    {
        server.membership = new Membership { id = 9, name = "Us", war = "planning" };
        server.sign = new WarSign { state = "planning" };
        watching = true;
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 12_000);
        server.membership = new Membership { id = 9, name = "Us", war = "battle", attacksLeft = 2 };
        server.sign = new WarSign { state = "battle", attacksLeft = 2 };
        Pass(c, 9_000);
        Assert.Equal("battle", c.War!.state);
        Assert.Equal("battle", c.Membership.war);
        Assert.Equal(2, c.Membership.attacksLeft);
    }

    /// <summary>Messages of others are counted until the board was before the player's eyes, on this device and also after a new start.</summary>
    [Fact]
    public async Task MessagesOfOthersAreUnread()
    {
        server.Say("Old friend");
        watching = true;
        server.membership = new Membership { id = 9, name = "Us", war = "" };
        GameClient c = NewClient();
        int changes = 0;
        c.Changed += () => changes++;
        await c.Connect();
        Pass(c, 1_000);
        Assert.Equal((1, 0), (c.Board.Count, c.Unread)); // said before we came
        server.Say("Friend");
        server.Say("Friend", "joined");
        server.Say("Test"); // that is ourselves, on another device
        changes = 0;
        Pass(c, 10_000);
        Assert.Equal((4, 1), (c.Board.Count, c.Unread));
        Assert.Equal(new long[] { 4, 3, 2, 1 }, c.Board.Select(n => n.id));
        Assert.True(changes > 0);

        c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        Assert.Equal(1, c.Unread);
        c.ReadBoard();
        Assert.Equal(0, c.Unread);
        server.Say("Friend");
        c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        Assert.Equal((5, 1), (c.Board.Count, c.Unread));

        // one's own word is there at once, and what is new comes on top of the rest
        await c.AllianceDo("say", new AllianceRequest { count = 1 });
        Pass(c, 100);
        Assert.Equal(6, c.Board.Count);
        for (int i = 0; i < 50; i++)
        {
            server.Say("Friend");
            Pass(c, 10_000);
        }
        Assert.Equal(56, c.Board.Count);
        Assert.Equal(server.news[0].id, c.Board[0].id);
        Assert.Equal(51, c.Unread);

        // another alliance has a board of its own
        server.membership = new Membership { id = 10, name = "Others", war = "" };
        server.news.Clear();
        server.Say("Somebody");
        Pass(c, 30_000);
        Assert.Equal((1, 0), (c.Board.Count, c.Unread));
    }

    /// <summary>The questions nobody has asked for may fail as they like: nothing is lost and nobody is bothered.</summary>
    [Fact]
    public async Task QuestionsMayFail()
    {
        watching = true;
        server.membership = new Membership { id = 9, name = "Us", war = "battle", attacksLeft = 2 };
        server.sign = new WarSign { state = "battle", attacksLeft = 2 };
        GameClient c = NewClient();
        await c.Connect();
        server.Say("Friend");
        foreach ((int, string) answer in new[] { (0, ""), (500, "{\"code\":\"SERVER_ERROR\"}"), (404, "{\"code\":\"NO_ALLIANCE\"}"), (200, "<html>"), (200, ""), (200, "7"), (429, "{\"code\":\"TOO_MANY\"}") })
        {
            server.instead = _ => null;
            await c.Flush(); // the town: the next one is not due soon
            server.instead = _ => answer;
            Pass(c, 20_000);
            Assert.Equal(Connection.Online, c.State);
        }
        server.Say("Friend");
        server.instead = _ => null;
        Pass(c, 20_000);
        Assert.Equal(2, c.Board.Count);
        Assert.Equal("battle", c.War!.state);
        server.version = "newer"; // found by the board first, and fetched by the next look, which does not wait
        Pass(c, 10_200);
        Assert.Equal("newer", c.Content.version);
        server.SignInElsewhere();
        c.Do(Place("barracks", 21, 15));
        Pass(c, 10_000);
        Assert.Equal(Connection.SignedInElsewhere, c.State);
        Assert.Equal(0, c.UnsentCount);
    }

    // ---------------------------------------------------------------- as little as possible

    /// <summary>The town comes once; after that only its changes, and nothing if there are none.</summary>
    [Fact]
    public async Task TheTownIsSentOnlyOnce()
    {
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 121_000);
        Assert.Equal((1, 0, 2), (server.whole, server.changes, server.same));
        long before = c.Now;
        c.Do(Place("barracks", 21, 15));
        Pass(c, 2_000);
        Assert.Equal((1, 1, 2), (server.whole, server.changes, server.same));
        Assert.Equal(Begun + 1, c.Shown.buildings.Count);
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
        Assert.InRange(c.Now, before + 2_000, before + 2_200);
        await c.Connect(); // also when it signs in again
        Assert.Equal((1, 1, 3), (server.whole, server.changes, server.same));
        server.Forget();
        c.Do(new PlayerAction { type = "move", building = 4, x = 21, y = 20 });
        await c.Flush();
        Assert.Equal((2, 1, 3), (server.whole, server.changes, server.same));
        Assert.Equal(0, c.Misfits);
    }

    /// <summary>A change that does not lead to the town of the server is not shown: the whole town is fetched, and nothing is done twice.</summary>
    [Fact]
    public async Task AChangeThatDoesNotFitIsNotTaken()
    {
        GameClient c = NewClient();
        await c.Connect();
        server.wrongChange = true;
        c.Do(Place("barracks", 21, 15));
        await c.Flush();
        Assert.Equal(1, c.Misfits);
        Assert.Equal(1, c.UnsentCount);
        Assert.Equal(Begun + 1, c.Shown.buildings.Count);
        Pass(c, 1_200);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal((0, 2, 1), (c.UnsentCount, server.whole, server.applied));
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
        Pass(c, 31_000);
        Assert.Equal(1, c.Misfits);
        Assert.Equal(2, server.whole);
    }

    /// <summary>An answer that is lost leaves the device with the town it had, and the next change starts from there.</summary>
    [Fact]
    public async Task ALostAnswerDoesNotConfuseTheTowns()
    {
        GameClient c = NewClient();
        await c.Connect();
        for (int i = 0; i < 10; i++)
        {
            int left = i % 3;
            server.loseReply = () => left-- > 0;
            c.Do(new PlayerAction { type = "move", building = 4, x = 21 + i % 2, y = 15 });
            Pass(c, 10_000);
            Assert.Equal((0, 0), (c.UnsentCount, c.Misfits));
            Assert.Equal(server.village.Digest(), c.Shown.Digest());
        }
        Assert.Equal(1, server.whole);
    }

    /// <summary>A town that came with something else is as new as one that was asked for.</summary>
    [Fact]
    public async Task ATownThatHasJustComeIsNotAskedForAgain()
    {
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 25_000);
        await c.ClaimGlory();
        long start = clock.Milliseconds;
        Pass(c, 61_000);
        Assert.Equal("60", Rhythm("town", start));
    }

    /// <summary>Whoever plays asks with what they do. But what the others of the alliance do comes along only every half minute, unless the player looks at it.</summary>
    [Fact]
    public async Task ActionsDoNotAskForTheBoardEachTime()
    {
        server.membership = new Membership { id = 9, name = "Us", war = "battle", attacksLeft = 2 };
        server.sign = new WarSign { state = "battle", attacksLeft = 2 };
        GameClient c = NewClient();
        await c.Connect();
        void Plays(int seconds)
        {
            for (int i = 0; i < seconds; i += 5)
            {
                c.Do(new PlayerAction { type = "move", building = 4, x = 21, y = 18 + i / 5 % 2 });
                Pass(c, 5_000);
            }
        }
        long start = clock.Milliseconds;
        Plays(90);
        Assert.InRange(server.asked.Count(a => a.path == "town" && a.at > start), 17, 18);
        Assert.InRange(server.asked.Count(a => a.path == "news" && a.at > start), 2, 3);
        Assert.InRange(server.asked.Count(a => a.path == "war" && a.at > start), 2, 3);
        watching = true;
        start = clock.Milliseconds;
        Plays(60);
        Assert.InRange(server.asked.Count(a => a.path == "news" && a.at > start), 5, 7);
        Assert.InRange(server.asked.Count(a => a.path == "war" && a.at > start), 3, 4);
    }

    /// <summary>What the server assumes anyway is not sent. The number 1 is what it assumes, not 0.</summary>
    [Fact]
    public async Task WhatGoesWithoutSayingIsNotSent()
    {
        GameClient c = NewClient();
        await c.Connect();
        PlayerAction a = Place("barracks", 21, 15);
        c.Do(a);
        await c.Flush();
        JObject sent = (JObject)JObject.Parse(server.lastBody)["actions"]![0]!;
        Assert.Equal(new[] { "id", "seq", "type", "target", "x", "y", "made" }, sent.Properties().Select(p => p.Name));
        a = new PlayerAction { type = "move", building = 4, x = 21, y = 20, count = 0 };
        c.Do(a);
        await c.Flush();
        sent = (JObject)JObject.Parse(server.lastBody)["actions"]![0]!;
        Assert.Equal(0, (int)sent["count"]!);
        Assert.Null(sent["target"]);
    }

    /// <summary>The most frequent question of all needs no words.</summary>
    [Fact]
    public async Task ThePlainQuestionIsEmpty()
    {
        GameClient c = NewClient();
        await c.Connect();
        await c.Flush();
        Assert.Equal("{}", server.lastBody);
        Assert.Equal(new[] { "Authorization", "Town" }, server.lastHeaders.Keys.OrderBy(k => k));
    }

    /// <summary>A window that asks again hears only that everything is as it was.</summary>
    [Fact]
    public async Task WhatIsStillTheSameIsNotSentAgain()
    {
        GameClient c = NewClient();
        await c.Connect();
        for (int i = 0; i < 3; i++) Assert.Equal("Test", Assert.Single((await c.Ranking()).best).name);
        Assert.Equal(2, server.unchanged);
        server.instead = path => path == "/v1/ranking" ? (200, JsonConvert.SerializeObject(new Ranking { best = new(), me = new() })) : null;
        Assert.Empty((await c.Ranking()).best);
        server.instead = _ => null;
        Assert.Single((await c.Ranking()).best);
        Assert.Equal(2, server.unchanged);
    }

    /// <summary>What the server has answered while the app was put aside is read when the player comes back, hours later. It says nothing about the time it is now.</summary>
    [Theory]
    [InlineData(false, false)]
    [InlineData(true, false)]
    [InlineData(false, true)]
    [InlineData(true, true)]
    public async Task ComesBackToTheTimeItIs(bool clockSleeps, bool noNetwork)
    {
        SlowServer slow = new(server) { waits = false, hears = true };
        GameClient c = new(slow, store, clock);
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        slow.waits = true;
        Task resting = c.Rest();
        const long Away = 3 * 3_600_000;
        if (clockSleeps) server.slept += Away;
        else clock.Milliseconds += Away;

        c.Back();
        c.Tick();
        slow.waits = false;
        server.loseRequest = () => noNetwork;
        slow.Answer();
        await resting;
        if (!clockSleeps) Assert.InRange(server.Now - c.Now, 0, 1_000); // this device knows it without asking
        Pass(c, 500);
        if (noNetwork)
        {
            Assert.Equal(Connection.Retrying, c.State);
            server.loseRequest = () => false;
            Pass(c, 10_000);
        }
        Assert.Equal(Connection.Online, c.State);
        Assert.InRange(server.Now - c.Now, 0, 1_000);
        int asked = server.asked.Count;
        Pass(c, 10_000);
        Assert.Equal(asked, server.asked.Count); // once is enough
    }

    /// <summary>Whatever a step names below zero gets the number that the server has given to it: the building, and the other walls that are raised with it. Whom a manual is for is no number.</summary>
    [Fact]
    public void EveryNumberInAStepIsTranslated()
    {
        static int Real(int n) => n < 0 ? 100 - n : n;
        foreach (string type in new[] { "upgrade", "use" })
        {
            PlayerAction a = new PlayerAction { type = type, building = -5, count = 3, item = "-6,7" }.Named(Real);
            Assert.Equal((105, "106,7"), (a.building, a.item));
        }
        Assert.Equal("alexander", new PlayerAction { type = "use", target = "u-general", item = "alexander" }.Named(Real).item);
        Assert.Equal("s-any-5", new PlayerAction { type = "speed", building = -5, item = "s-any-5" }.Named(Real).item);
    }

    /// <summary>
    /// In the first ages an animal comes every few seconds, and some come while an action is on its way: then the server hears later of the new building than of the animal.
    /// The player has gone on with that building long before, or has sent somebody after the animal. Still both mean the same by the same number. Only an animal that comes
    /// because another one was hunted comes later for the server, and may not be there yet if the line is very slow.
    /// </summary>
    [Theory]
    [InlineData(9, 100, 1, 0)]
    [InlineData(5, 700, 10, 0)]
    [InlineData(3, 3_000, 20, 5)]
    [InlineData(4, 9_000, 20, 10)]
    public async Task BothMeanTheSameByANumber(int seed, int longest, int least, int early)
    {
        server.village.wildSeed = seed;
        server.village.buildings[0].level = 2;
        server.village.resources["gold"] = 100_000;
        foreach (string store in new[] { "mill", "market" }) // whatever is hunted finds room
            server.village.buildings.Insert(1, new Village.Building { id = server.village.nextId++, type = store, level = GoldenTests.Content.Building(store).levels.Count, x = store == "mill" ? 36 : 12, y = 40 });
        for (int i = 0; i < 8; i++) // enough citizens for roads as well: on so slow a line the server may have a hunter still out there who is back here
            server.village.buildings.Insert(1, new Village.Building { id = server.village.nextId++, type = "house", level = 1, x = 3 + 2 * i, y = 12 });
        LongLine line = new(server, clock, longest, seed);
        GameClient c = new(line, store, clock);
        Task connecting = c.Connect();
        while (!connecting.IsCompleted)
        {
            clock.Milliseconds += 50;
            line.Bring();
        }
        await connecting;
        Random random = new(seed);
        Dictionary<string, string> meant = new();
        List<string> wrong = new();
        int followed = 0, crossed = 0;
        string What(Village v, PlayerAction a) => a.building > 0 ? v.At(a.building) is { } b ? b.type + " at " + b.x + "," + b.y : "no building" : v.Lying(a.x) is { } t ? t.kind : "nothing";
        server.does = a =>
        {
            if (a.made > 0 && a.made != server.village.nextId) crossed++;
            if (meant.TryGetValue(a.id, out string? what) && What(server.village, a) != what) wrong.Add(a.type + " " + what + ": " + What(server.village, a));
        };
        void Do(PlayerAction a)
        {
            string what = What(c.Shown, a);
            if (c.Do(a) != VillageRules.OK || a.type == "place") return;
            meant[a.id] = what;
            followed++;
        }
        for (int i = 0; i < 20 * 60 * 15; i++) // a quarter of an hour with twenty pictures per second
        {
            clock.Milliseconds += 50;
            line.Bring();
            c.Tick();
            if (i % 20 == 0) c.Settle();
            if (i % 13 != 0) continue;
            Village.Building last = c.Shown.buildings[^1];
            int one = random.Next(Math.Max(1, c.Shown.things.Count));
            int dice = random.Next(10);
            if (dice < 4) Do(new PlayerAction { type = "work", x = one < c.Shown.things.Count ? c.Shown.things[one].id : 0 });
            else if (dice < 7) Do(Place("road", random.Next(12, 40), random.Next(12, 40)));
            else if (dice < 9) Do(new PlayerAction { type = "move", building = last.id, x = random.Next(12, 40), y = random.Next(12, 40) });
            else Do(new PlayerAction { type = "raze", building = last.id });
        }
        Assert.True(wrong.Count <= early && wrong.All(w => w.StartsWith("work")), wrong.Count + " of " + followed + ": " + string.Join(", ", wrong.Take(8)));
        Assert.True(followed > 300 && crossed >= least, followed + " and " + crossed);
    }

    /// <summary>The same with an app that is put aside while it is still signing in.</summary>
    [Fact]
    public async Task ComesBackWhileItSignsIn()
    {
        SlowServer slow = new(server) { hears = true };
        GameClient c = new(slow, store, clock);
        Task connecting = c.Connect();
        for (int i = 0; i < 20 && !connecting.IsCompleted; i++)
        {
            server.slept += 3_600_000;
            c.Back();
            slow.Answer();
            await Task.WhenAny(connecting, Task.Delay(20));
        }
        await connecting;
        slow.waits = false;
        Assert.True(server.Now - c.Now >= 3_600_000); // so old was the answer when it was read
        Pass(c, 500);
        Assert.InRange(server.Now - c.Now, 0, 1_000);
    }

    /// <summary>The next start begins with the town this device has: only what has changed since comes.</summary>
    [Fact]
    public async Task ANewStartHearsOnlyWhatHasChanged()
    {
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        await c.Rest();
        string kept = store.Read("town");
        int asked = server.asked.Count;
        await c.Rest();
        Assert.Equal(asked, server.asked.Count); // there was nothing to send
        (int, int, int) before = (server.whole, server.changes, server.same);
        Assert.Equal((1, 1, 0), before);
        await (c = NewClient()).Connect();
        Assert.Equal((1, 1, 1), (server.whole, server.changes, server.same));
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
        c.Do(new PlayerAction { type = "move", building = 4, x = 21, y = 20 }); // and this start is not put aside in time
        await c.Flush();
        await (c = NewClient()).Connect();
        Assert.Equal((1, 3, 1), (server.whole, server.changes, server.same));
        Assert.Equal(server.village.Digest(), c.Shown.Digest());

        // whatever has become of the file, the town of the server is what counts
        string Other(int line, string text) => string.Join("\n", kept.Split('\n').Select((l, i) => i == line ? text : l));
        string mark = kept.Split(' ')[1], wrong = "{\"village\":{\"nation\":\"nowhere\"}}";
        foreach (string damaged in new[] { "", "x", kept[..^9], kept.Replace("1 " + mark, "2 " + mark), Other(1, wrong), "1 " + mark + " " + TownReader.Sum(wrong) + "\n" + wrong, "1 " + mark + " " + TownReader.Sum("7") + "\n7" })
        {
            store.Write("town", damaged);
            await (c = NewClient()).Connect();
            Assert.Equal(Connection.Online, c.State);
            Assert.Equal(server.village.Digest(), c.Shown.Digest());
        }
    }

    /// <summary>What the app has brought along is not fetched, as long as the server has nothing newer.</summary>
    [Fact]
    public async Task TheAppBringsItsDataAlong()
    {
        string content = System.IO.File.ReadAllText(System.IO.Path.Combine(GoldenTests.Root, "content/astra-content.json")), german = "{\n\"Farm\": \"Höfe\"\n}\n";
        server.words["de"] = (Words.Version(german), german);
        Assert.Equal("cbf43926", Words.Version("123456789")); // as the CRC-32 is defined
        async Task<GameClient> With(string data)
        {
            GameClient c = new(server, store, clock, "de", name => name switch { "astra-content" => data, "words-de" => german, _ => null! });
            await c.Connect();
            Assert.Equal("Höfe", c.Content.Building("farm").name);
            return c;
        }
        await With(content);
        Assert.Equal(0, server.contentSent);
        Assert.DoesNotContain(server.asked, a => a.path.StartsWith("/v1/words"));
        await With(content[..5_000]); // damaged
        Assert.Equal(1, server.contentSent);
        string cheaper = content.Replace("\"gold\":", "\"food\":"); // somebody has changed it, and left the version as it was
        Assert.Equal(server.version, Content.Parse(cheaper).version);
        store.Delete("content");
        await With(cheaper);
        Assert.Equal(2, server.contentSent);
        server.version = "newer";
        Assert.Equal("newer", (await With(content)).Content.version);
        await With(content);
        Assert.Equal(3, server.contentSent); // and that one is kept
    }

    /// <summary>The second offer and the beginning of a battle bring only what the device does not have. If that does not fit, everything comes.</summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task ABattleIsToldInParts(bool damaged)
    {
        BattleRecord first = GoldenTests.Battles[0].record, whole = GoldenTests.Battles[1].record;
        JObject Json(object o) => JObject.Parse(JsonConvert.SerializeObject(o));
        JObject Parts(BattleRecord old, BattleRecord now)
        {
            JObject was = Json(old);
            return new JObject { ["~"] = new JObject(Json(now).Properties().Where(p => !JToken.DeepEquals(p.Value, was[p.Name])).Select(p => new JProperty(p.Name, new JObject { ["="] = p.Value }))) };
        }
        JObject bad = new() { ["-"] = new JArray("no such thing") };
        List<JObject> asked = new();
        GameClient c = NewClient();
        await c.Connect();
        server.instead = path =>
        {
            if (!path.StartsWith("/v1/battles")) return null;
            JObject q = JObject.Parse(server.lastBody);
            asked.Add(q);
            Town town = JsonConvert.DeserializeObject<Town>(JsonConvert.SerializeObject(new Town { serverTime = server.Now, village = server.village }))!;
            JObject answer = path.EndsWith("/start")
                ? (bool?)q["change"] == true ? new() { ["town"] = Json(town), ["change"] = damaged ? bad : Parts(first, whole) } : new() { ["town"] = Json(town), ["record"] = Json(whole) }
                : new() { ["battleId"] = 7, ["kind"] = "raid", ["opponent"] = "Foe", ["expiresAt"] = server.Now + 30_000, [q["after"] != null ? "change" : "record"] = q["after"] == null ? Json(first) : damaged ? bad : Parts(first, first) };
            return (200, answer.ToString(Formatting.None));
        };
        string As(BattleRecord r) => JsonConvert.SerializeObject(r);
        Assert.Equal(As(first), As((await c.FindBattle(new BattleRequest())).record));
        Offer next = await c.FindBattle(new BattleRequest());
        Assert.Equal(As(first), As(next.record));
        Assert.Equal(damaged ? 3 : 2, asked.Count);
        Assert.Equal(7, (int)asked[1]["after"]!);
        if (damaged) Assert.Equal(asked[1]["requestId"], asked[2]["requestId"]);
        Assert.Equal(As(whole), As(await c.BeginBattle(next)));
        await c.FindBattle(new BattleRequest());
        Assert.Null(asked[^1]["after"]); // that offer is gone
    }

    /// <summary>What waits to be sent goes with the next question, and what is nearly due comes along.</summary>
    [Fact]
    public async Task EverythingTravelsTogether()
    {
        watching = true;
        server.membership = new Membership { id = 9, name = "Us", war = "battle", attacksLeft = 2 };
        server.sign = new WarSign { state = "battle", attacksLeft = 2 };
        GameClient c = NewClient();
        await c.Connect();
        long start = clock.Milliseconds;
        Pass(c, 9_000);
        c.Do(Place("barracks", 21, 15));
        Pass(c, 7_000); // the board is due after 10 seconds, and takes the action along
        Assert.Equal("10", Rhythm("/v1/actions", start));
        Assert.Equal((0, 1), (c.UnsentCount, server.applied));
        c.Do(new PlayerAction { type = "move", building = 4, x = 21, y = 20 });
        Pass(c, 2_000); // and the action takes along the war and the board
        Assert.Equal("10 18", Rhythm("/v1/actions", start));
        Assert.Equal("18", Rhythm("war", start));
        Assert.Equal("10 18", Rhythm("news", start));
    }

    // ---------------------------------------------------------------- when something is wrong

    /// <summary>Too many requests: they are repeated after a pause, and nothing is lost.</summary>
    [Fact]
    public async Task TooManyRequestsOnlyWait()
    {
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        int refused = 0;
        server.instead = path => refused++ < 3 ? (429, "{\"code\":\"TOO_MANY\"}") : null;
        Pass(c, 20_000);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(Begun + 1, server.village.buildings.Count);
        refused = 0;
        Assert.Single(await Patient(c.ClaimGlory(), c));
    }

    /// <summary>
    /// There was no answer to the end, and nobody knows whether it was done. Whoever taps once more means the same: it goes out with the same id, and the server does it once. An answer, another wish or some
    /// minutes make it a new one.
    /// </summary>
    [Fact]
    public async Task ASecondTapIsTheSameRequest()
    {
        GameClient c = NewClient();
        await c.Connect();
        List<string> ids = new();
        server.instead = path =>
        {
            if (path == "/v1/alliance/say") ids.Add((string)JObject.Parse(server.lastBody)["id"]!);
            return null;
        };
        async Task<int> Asked(int words, bool lost)
        {
            int before = ids.Distinct().Count();
            server.loseReply = () => lost && server.asked[^1].path == "/v1/alliance/say" && (clock.Milliseconds += 10_000) > 0;
            Task say = c.AllianceDo("say", new AllianceRequest { count = words });
            if (lost) Assert.Equal(RequestFailed.NoAnswer, (await Assert.ThrowsAsync<RequestFailed>(() => say)).code);
            else await say;
            server.loseReply = () => false;
            return ids.Distinct().Count() - before;
        }
        Assert.Equal(1, await Asked(3, true));
        Assert.Equal(0, await Asked(3, true));
        Assert.Equal(0, await Asked(3, false));
        Assert.Equal(1, await Asked(3, false)); // said again on purpose
        Assert.Equal(1, await Asked(3, true));
        Assert.Equal(1, await Asked(4, false));
        clock.Milliseconds += 300_000;
        Assert.Equal(1, await Asked(3, false));
    }

    /// <summary>The same for a search, and an opponent whose time ran out while nobody heard of him is not shown. The server is told so that the next one costs nothing, until it has been heard.</summary>
    [Fact]
    public async Task ASearchWithoutAnAnswerIsPaidOnce()
    {
        GameClient c = NewClient();
        await c.Connect();
        List<string> ids = new();
        List<long> unseen = new();
        Dictionary<string, long> found = new();
        string whole = JsonConvert.SerializeObject(GoldenTests.Battles[0].record);
        bool lost = true;
        server.instead = path =>
        {
            if (path != "/v1/battles") return null;
            string id = (string)JObject.Parse(server.lastBody)["requestId"]!;
            ids.Add(id);
            unseen.Add((long?)JObject.Parse(server.lastBody)["unseen"] ?? 0);
            if (!found.TryGetValue(id, out long until)) found[id] = until = server.Now + 30_000;
            if (lost) clock.Milliseconds += 10_000;
            return lost ? (0, "") : (200, "{\"battleId\":" + found.Count + ",\"kind\":\"raid\",\"opponent\":\"Foe\",\"expiresAt\":" + until + ",\"record\":" + whole + "}");
        };
        await Assert.ThrowsAsync<RequestFailed>(() => c.FindBattle(new BattleRequest()));
        lost = false;
        Assert.Equal(1, (await c.FindBattle(new BattleRequest())).battleId);
        Assert.Single(ids.Distinct());
        lost = true;
        await Assert.ThrowsAsync<RequestFailed>(() => c.FindBattle(new BattleRequest()));
        lost = false;
        clock.Milliseconds += 31_000;
        Assert.All(unseen, n => Assert.Equal(0, n));
        unseen.Clear();
        Assert.Equal(3, (await c.FindBattle(new BattleRequest())).battleId);
        Assert.Equal(3, ids.Distinct().Count());
        Assert.Equal(new long[] { 0, 2 }, unseen);
        unseen.Clear();
        await c.FindBattle(new BattleRequest());
        Assert.Equal(new long[] { 0 }, unseen);
    }

    /// <summary>The second opponent, for the one nobody saw, gets lost on the line as well: the next tap still asks for that one, and with other Crowns it is the same request.</summary>
    [Fact]
    public async Task WhatWasPaidForNothingIsRemembered()
    {
        GameClient c = NewClient();
        await c.Connect();
        List<(string id, long unseen, long crowns)> asked = new();
        string whole = JsonConvert.SerializeObject(GoldenTests.Battles[0].record);
        bool late = true, lost = false;
        server.instead = path =>
        {
            if (path != "/v1/battles") return null;
            JObject q = JObject.Parse(server.lastBody);
            asked.Add(((string)q["requestId"]!, (long?)q["unseen"] ?? 0, (long?)q["crowns"] ?? 0));
            if (late) (late, lost) = (false, true);
            else if (lost)
            {
                clock.Milliseconds += 10_000;
                return (0, "");
            }
            return (200, "{\"battleId\":7,\"kind\":\"raid\",\"opponent\":\"Foe\",\"expiresAt\":" + (lost ? server.Now : server.Now + 30_000) + ",\"record\":" + whole + "}");
        };
        await Assert.ThrowsAsync<RequestFailed>(() => c.FindBattle(new BattleRequest { crowns = 5 }));
        Assert.Equal((0, 5), (asked[0].unseen, asked[0].crowns));
        Assert.All(asked.Skip(1), a => Assert.Equal((asked[1].id, 7, 5), a));
        asked.Clear();
        lost = false;
        await c.FindBattle(new BattleRequest { crowns = 4 });
        Assert.Equal((7, 4), (Assert.Single(asked).unseen, asked[0].crowns));
    }

    /// <summary>What costs nothing is asked for anew, or a mission would be fought with the army there was when the answer got lost. One tap still brings one battle.</summary>
    [Fact]
    public async Task AMissionWithoutAnAnswerIsAskedForAnew()
    {
        GameClient c = NewClient();
        await c.Connect();
        List<string> ids = new();
        string whole = JsonConvert.SerializeObject(GoldenTests.Battles[0].record);
        bool lost = true;
        server.instead = path =>
        {
            if (path != "/v1/battles") return null;
            ids.Add((string)JObject.Parse(server.lastBody)["requestId"]!);
            return lost ? (0, "") : (200, "{\"battleId\":" + ids.Distinct().Count() + ",\"kind\":\"mission\",\"opponent\":\"Foe\",\"expiresAt\":" + (server.Now + 3_600_000) + ",\"record\":" + whole + "}");
        };
        BattleRequest what = new() { mission = "m1" };
        await Assert.ThrowsAsync<RequestFailed>(() => c.FindBattle(what));
        Assert.True(ids.Count > 1);
        Assert.Single(ids.Distinct());
        lost = false;
        Assert.Equal(2, (await c.FindBattle(what)).battleId);
    }

    /// <summary>The database had to be brought back from a copy, and the town with it: what the server says counts, although it knows less. An answer that was only overtaken does not.</summary>
    [Fact]
    public async Task ATownThatWasBroughtBackIsTaken()
    {
        GameClient c = NewClient();
        await c.Connect();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Pass(c, 10_000);
        Assert.Equal((0, Begun + 1), (c.UnsentCount, c.Shown.buildings.Count));
        server.BringBack(v => v.buildings.RemoveAt(v.buildings.Count - 1));
        Pass(c, 40_000);
        Assert.Equal(Begun + 1, c.Shown.buildings.Count);
        Pass(c, 120_000);
        Assert.Equal(Begun, c.Shown.buildings.Count);
    }

    /// <summary>A line that swallows everything costs ten seconds a try. Whoever waits reads the reason during the second one, and may choose after it.</summary>
    [Fact]
    public async Task NobodyWaitsLongOnADeadLine()
    {
        GameClient c = NewClient();
        await c.Connect();
        List<bool> told = new();
        server.instead = _ =>
        {
            told.Add(c.Unanswered);
            clock.Milliseconds += 10_000;
            return (0, "");
        };
        Assert.Equal(RequestFailed.NoAnswer, (await Assert.ThrowsAsync<RequestFailed>(c.ClaimGlory)).code);
        Assert.Equal(new[] { false, true }, told);
        Assert.False(c.Unanswered);
        server.instead = _ => null;
        await c.ClaimGlory();
    }

    private static async Task<object[]> Patient(Task<Bag> work, GameClient c) => new object[] { await work ?? new Bag() };

    /// <summary>Whoever has the new app before the server is updated reads that it is under maintenance, and gets in by itself afterwards.</summary>
    [Fact]
    public async Task ANewAppWaitsForTheNewServer()
    {
        GameClient c = NewClient();
        JObject old = JObject.Parse(System.IO.File.ReadAllText(System.IO.Path.Combine(GoldenTests.Root, "content/astra-content.json")));
        ((JArray)old["growth"]!["kinds"]!).Clear();
        server.instead = path => path.StartsWith("/v1/content") ? (200, old.ToString()) : null;
        Assert.Equal("MAINTENANCE", (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
        Assert.Equal(Connection.Maintenance, c.State);
        Assert.False(c.LookAgain);
        server.instead = _ => null;
        Pass(c, 80_000);
        Assert.True(c.LookAgain);
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
    }

    /// <summary>During maintenance the app looks again by itself, and what was done before is not lost.</summary>
    [Fact]
    public async Task MaintenanceEndsByItself()
    {
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        server.instead = _ => (503, "{\"code\":\"MAINTENANCE\",\"millis\":600000}");
        Pass(c, 2_000);
        Assert.Equal(Connection.Maintenance, c.State);
        Assert.InRange(c.OpensIn, 597_000, 600_000);
        int asked = server.asked.Count;
        Assert.False(c.LookAgain);
        Pass(c, 59_000);
        Assert.Equal(asked, server.asked.Count);
        Pass(c, 20_000);
        Assert.True(c.LookAgain); // it may be over sooner; the app connects then
        Assert.Equal("MAINTENANCE", (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
        Assert.Equal(Connection.Maintenance, c.State);
        Assert.False(c.LookAgain);
        Assert.Equal(RequestFailed.NoAnswer, c.Do(Place("market", 15, 21)));
        server.instead = _ => (503, "{\"code\":\"MAINTENANCE\"}"); // the proxy says so, while the server itself is down
        await Assert.ThrowsAsync<RequestFailed>(c.Connect);
        Assert.Equal(0, c.OpensIn);
        Pass(c, 80_000);
        Assert.True(c.LookAgain);
        server.instead = _ => null;
        await c.Connect();
        Assert.False(c.LookAgain);
        Pass(c, 2_000);
        Assert.Equal(Begun + 1, server.village.buildings.Count);
    }

    [Fact]
    public async Task SomeRegionsStayOutside()
    {
        GameClient c = NewClient();
        server.instead = _ => (451, "{\"code\":\"REGION_BLOCKED\"}");
        Assert.Equal("REGION_BLOCKED", (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
        Assert.Equal(Connection.RegionBlocked, c.State);
        Pass(c, 200_000);
        Assert.False(c.LookAgain);
        server.instead = _ => null;
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
    }

    /// <summary>Whoever is hidden stays hidden on this device, and a message that was taken back is gone.</summary>
    [Fact]
    public async Task WhatOthersWriteCanBeHidden()
    {
        watching = true;
        server.membership = new Membership { id = 9, name = "Us", war = "" };
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        void Write(string who, long account, string words)
        {
            server.Say(who, "chat");
            (server.news[0].n, server.news[0].words) = (account, words);
        }
        Write("Friend", 71, "hello");
        Write("Foe", 72, "nonsense");
        server.Say("Foe", "joined");
        Pass(c, 10_000);
        Assert.Equal((3, 2), (c.Board.Count, c.Unread));
        c.Hide(72);
        Assert.Equal((2, 1, 1), (c.Board.Count, c.Unread, c.HiddenWriters));
        Write("Foe", 72, "more nonsense");
        Pass(c, 10_000);
        Assert.Equal((2, 1), (c.Board.Count, c.Unread));

        c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        Assert.Equal((2, 1), (c.Board.Count, c.HiddenWriters));
        c.HideNobody();
        Assert.Equal(new[] { "more nonsense", "nonsense", "hello" }, c.Board.Where(n => n.kind == "chat").Select(n => n.words));

        long gone = c.Board.Single(n => n.words == "hello").id;
        server.Say("Friend", "unsaid");
        server.news[0].n = gone;
        Pass(c, 10_000);
        Assert.Equal(3, c.Board.Count);
        Assert.DoesNotContain(c.Board, n => n.words == "hello" || n.kind == "unsaid");
        Pass(c, 10_000);
        Assert.Equal(3, c.Board.Count); // it is not asked for a second time
    }

    [Fact]
    public async Task AClosedTownStaysClosedUntilThePlayerTriesAgain()
    {
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        server.instead = _ => (403, "{\"code\":\"TOWN_CLOSED\"}");
        Pass(c, 2_000);
        Assert.Equal(Connection.TownClosed, c.State);
        int asked = server.asked.Count;
        Pass(c, 100_000);
        Assert.Equal(asked, server.asked.Count);
        Assert.Equal(RequestFailed.NoAnswer, c.Do(Place("market", 15, 21)));
        Assert.Equal("TOWN_CLOSED", (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
        Assert.Equal(Connection.TownClosed, c.State);
        server.instead = _ => null;
        await c.Connect();
        Pass(c, 2_000);
        Assert.Equal(Begun + 1, server.village.buildings.Count); // what was kept follows
    }

    /// <summary>A serious error: everything ends here, the server is told once, and a new start brings the server's town.</summary>
    [Fact]
    public async Task AStoppedGameDoesNothingAnyMore()
    {
        mayStop = true;
        server.membership = new Membership { id = 9, name = "Us", war = "battle" };
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 5_000);
        c.Do(Place("barracks", 21, 15));
        c.Stop("NullReferenceException somewhere");
        c.Stop("and something that came of it");
        Assert.Equal(Connection.Stopped, c.State);
        Assert.Equal("NullReferenceException somewhere", c.Broken);
        Assert.Equal(("stopped", "NullReferenceException somewhere"), (Assert.Single(server.reports).kind, server.reports[0].text));
        int asked = server.asked.Count;
        Pass(c, 100_000);
        await c.Flush();
        await Assert.ThrowsAsync<RequestFailed>(c.Connect);
        await Assert.ThrowsAsync<RequestFailed>(() => c.FindBattle(new BattleRequest()));
        Assert.Equal(RequestFailed.NoAnswer, c.Do(Place("market", 15, 21)));
        Assert.Equal(asked, server.asked.Count);
        Assert.Equal(Connection.Stopped, c.State);

        GameClient next = NewClient();
        await next.Connect();
        Pass(next, 2_000);
        Assert.Equal(Begun + 1, server.village.buildings.Count); // what the player had done before the error is not lost
        Assert.Equal(Connection.Online, next.State);
    }

    /// <summary>An answer that comes after the stop is not taken any more.</summary>
    [Fact]
    public async Task AnswersAfterTheStopAreTooLate()
    {
        mayStop = true;
        SlowServer slow = new(server);
        GameClient c = new(slow, store, clock);
        slow.waits = false;
        await c.Connect();
        slow.waits = true;
        c.Do(Place("barracks", 21, 15));
        Task sending = c.Flush();
        Village shown = c.Shown;
        c.Stop("an error");
        slow.Answer();
        await sending;
        Assert.Equal(Connection.Stopped, c.State);
        Assert.Same(shown, c.Shown);
    }

    /// <summary>The server fails at one action every time. Without that nothing would ever be saved again.</summary>
    [Fact]
    public async Task WhatTheServerCannotDoIsGivenUp()
    {
        mayStop = true;
        server.village.buildings[0].level = 3; // a town with Citizens enough for all of this
        server.village.buildings.Add(new Village.Building { id = server.village.nextId++, type = "house", level = 1, x = 15, y = 36 });
        int begun = server.village.buildings.Count;
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 1_000);
        c.Do(Place("barracks", 21, 15));
        bool everything = true;
        server.instead = path => everything ? (500, "{\"code\":\"SERVER_ERROR\"}") : null;
        Pass(c, 60_000);
        Assert.Equal(Connection.Retrying, c.State); // the server itself is in trouble: we wait
        Assert.Equal(1, c.UnsentCount);
        everything = false;
        Pass(c, 31_000);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(begun + 1, server.village.buildings.Count);

        server.failsAt = "tower";
        Assert.Equal(VillageRules.OK, c.Do(Place("tower", 15, 21)));
        Pass(c, 60_000);
        Assert.Equal(Connection.Stopped, c.State);
        Assert.Contains("place", c.Broken);
        c = NewClient();
        await c.Connect();
        Pass(c, 10_000);
        Assert.Equal((Connection.Online, begun + 1), (c.State, c.Shown.buildings.Count));
        c.Do(Place("house", 21, 34));
        Pass(c, 2_000);
        Assert.Equal(begun + 2, server.village.buildings.Count);
    }

    /// <summary>A town that this app cannot compute stops it, and what was unsent is left out: it could be the reason, and then every start would end here.</summary>
    [Fact]
    public async Task ATownThatBreaksTheRulesStopsTheGame()
    {
        mayStop = true;
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        server.broken = true;
        Pass(c, 2_000);
        Assert.Equal(Connection.Stopped, c.State);
        Assert.Equal(c.Broken, Assert.Single(server.reports).text);
        c = NewClient();
        await c.Connect();
        Assert.Equal(Connection.Stopped, c.State);
        Assert.Equal("", store.Read("unsent"));
        server.broken = false;
        c = NewClient();
        await c.Connect();
        Pass(c, 5_000);
        Assert.Equal((Connection.Online, Begun + 1), (c.State, c.Shown.buildings.Count)); // the server had taken it
    }

    [Theory]
    [InlineData("[{\"id\":")]
    [InlineData("[null, {}, {\"id\":\"a\",\"type\":null,\"target\":null}, {\"id\":\"b\",\"type\":\"cancelLesson\",\"target\":null}]")]
    [InlineData("{}")]
    [InlineData("7")]
    public async Task ADamagedFileDoesNotStopTheGame(string unsent)
    {
        store.Write("unsent", unsent);
        GameClient c = NewClient();
        await c.Connect();
        Pass(c, 5_000);
        Assert.Equal((Connection.Online, 0, Begun), (c.State, c.UnsentCount, c.Shown.buildings.Count));
    }

    /// <summary>A hotel wants a password first and answers every request with its own page. That is no error of the game.</summary>
    [Theory]
    [InlineData("<html>Welcome!</html>")]
    [InlineData("{}")]
    [InlineData("")]
    public async Task SomebodyElseAnswers(string page)
    {
        server.instead = _ => (200, page);
        GameClient c = NewClient();
        for (int i = 0; i < 3; i++) Assert.Equal(RequestFailed.NoAnswer, (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
        Assert.Equal(Connection.Offline, c.State);
        Assert.Empty(store.texts); // above all not as the key to the town
        server.instead = _ => null;
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        server.instead = _ => (200, page);
        Pass(c, 20_000);
        server.instead = _ => null;
        Pass(c, 31_000);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(Begun + 1, server.village.buildings.Count);
    }

    /// <summary>The same page at the beginning and the end of a battle, and in answer to what the alliance does: it is no answer, and what was asked is asked again.</summary>
    [Theory]
    [InlineData("<html>Welcome!</html>")]
    [InlineData("{}")]
    [InlineData("{\"status\":\"login\"}")]
    public async Task SomebodyElseAnswersOnce(string page)
    {
        GameClient c = NewClient();
        await c.Connect();
        foreach (string where in new[] { "/start", "/finish", "/v1/alliance/say" })
        {
            int left = 1;
            server.instead = path => path.EndsWith(where) && left-- > 0 ? (200, page) : path.EndsWith(where) ? (409, "{\"code\":\"HEARD\"}") : null;
            Exception said = await Assert.ThrowsAnyAsync<Exception>(() => where switch
            {
                "/start" => c.BeginBattle(new Offer { battleId = 7 }),
                "/finish" => c.FinishBattle(7, 0, new(), "x"),
                _ => c.AllianceDo("say", new() { count = 1 }),
            });
            Assert.Equal("HEARD", Assert.IsType<RequestFailed>(said).code); // the second time it was our server
        }
    }

    /// <summary>The key to a town is never thrown away without asking.</summary>
    [Fact]
    public async Task AKeyThatCannotBeReadIsKept()
    {
        store.Write("account", "{\"accountId\":");
        GameClient c = NewClient();
        Assert.Equal("UNKNOWN_ACCOUNT", (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
        Assert.Equal("{\"accountId\":", store.Read("account"));
        c.ForgetAccount();
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
    }

    /// <summary>Link Device: the key to the other town takes the place of this one only when it is really there.</summary>
    [Fact]
    public async Task ALinkedDeviceHasTheOtherTownAfterwards()
    {
        GameClient c = NewClient();
        await c.Connect();
        string own = store.Read("account");
        c.Do(Place("barracks", 21, 15));
        foreach ((int status, string body, string code) in new[] { (409, "{\"code\":\"UNKNOWN_LINK\"}", "UNKNOWN_LINK"), (0, "", RequestFailed.NoAnswer), (200, "{}", RequestFailed.NoAnswer) })
        {
            server.instead = path => path == "/v1/link/use" ? (status, body) : null;
            Assert.Equal(code, (await Assert.ThrowsAsync<RequestFailed>(() => c.UseLink("ABCDE-FGHIJ"))).code);
            Assert.Equal(own, store.Read("account"));
        }
        Assert.Equal(Begun + 1, server.village.buildings.Count); // what was done here has been sent before
        server.instead = path => path == "/v1/link/use" ? (200, "{\"accountId\":7,\"secret\":\"k\"}") : null;
        await c.UseLink("ABCDE-FGHIJ");
        Registered now = JsonConvert.DeserializeObject<Registered>(store.Read("account"))!;
        Assert.Equal((7, "k"), (now.accountId, now.secret));
        Assert.Equal("", store.Read("unsent"));
    }

    /// <summary>Whoever keeps the town for one device gets a new key. Whatever is lost on the way, one of the two that the device then has opens the town.</summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task ANewKeyNeverLocksItsOwnerOut(bool arrives)
    {
        Registered Kept() => JsonConvert.DeserializeObject<Registered>(store.Read("account"))!;
        bool Slowly()
        {
            clock.Milliseconds += 10_000;
            return true;
        }

        GameClient c = NewClient();
        await c.Connect();
        await c.Unlink();
        string first = server.key;
        Assert.NotEqual("s", first);
        Assert.Equal((1, first, null), (Kept().accountId, Kept().secret, Kept().next));

        if (arrives) server.loseReply = Slowly;
        else server.loseRequest = Slowly;
        Assert.Equal(RequestFailed.NoAnswer, (await Assert.ThrowsAsync<RequestFailed>(c.Unlink)).code);
        server.loseReply = server.loseRequest = () => false;
        Assert.Equal(arrives, server.key != first);

        c = NewClient(); // the app is started again
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal((server.key, null), (Kept().secret, Kept().next));
        await c.Unlink();
        Assert.Equal((server.key, null), (Kept().secret, Kept().next));
    }

    [Fact]
    public async Task RefusedHereIsNotEvenSent()
    {
        GameClient c = NewClient();
        await c.Connect();
        Assert.Equal(VillageRules.NO_ROOM, c.Do(Place("barracks", 18, 18)));
        Assert.Equal(0, c.UnsentCount);
    }

    /// <summary>D14.4: a refusal by the server takes back that one action, with a reason, and nothing else.</summary>
    [Fact]
    public async Task RefusedByTheServerIsTakenBack()
    {
        GameClient c = NewClient();
        await c.Connect();
        List<string> reasons = new();
        c.TakenBack += (a, code) => reasons.Add(a.target + ":" + code);
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Assert.Equal(VillageRules.OK, c.Do(Place("house", 15, 21)));
        server.before = v => { v.resources["food"] = 10; server.before = null; }; // a raid took it meanwhile
        Pass(c, 2_000);
        Assert.Equal(new[] { "barracks:" + VillageRules.NOT_ENOUGH }, reasons);
        Assert.DoesNotContain(c.Shown.buildings, b => b.type == "barracks");
        Assert.Single(c.Shown.buildings, b => b.type == "house");
    }

    /// <summary>What is missing can be paid with Crowns: the device says how much it is, and the server counts the same.</summary>
    [Fact]
    public async Task WhatIsMissingIsBoughtWithCrowns()
    {
        GameClient c = NewClient();
        server.village.resources["food"] = 10;
        server.village.resources["gold"] = 700;
        await c.Connect();
        PlayerAction a = Place("barracks", 21, 15);
        Assert.Equal(VillageRules.NOT_ENOUGH, c.Do(a));
        Bag lacks = c.Lacking(a);
        Assert.Equal(new[] { "food" }, lacks.Keys);
        Assert.Equal(50, lacks["food"]);
        Assert.Equal(Begun, c.Shown.buildings.Count); // to ask changes nothing
        Assert.Equal(0, c.UnsentCount);
        long price = c.Rules.haste.Worth(c.Shown, lacks);
        long crowns = GoldenTests.Content.start.resources["crowns"];
        Assert.InRange(price, 1, crowns);
        a.crowns = true;
        Assert.Equal(VillageRules.OK, c.Do(a));
        Assert.Equal(crowns - price, c.Shown.Amount("crowns"));
        Assert.Equal(0, c.Shown.Amount("food"));
        Pass(c, 2_000);
        Assert.Equal(0, c.UnsentCount);
        Assert.Single(server.village.buildings, b => b.type == "barracks");
        Assert.Equal(crowns - price, server.village.Amount("crowns"));
    }

    /// <summary>V-8: a local change, then two syncs. The first may not hide the change, the second must agree.</summary>
    [Fact]
    public async Task LocalChangeSurvivesASyncThatDidNotKnowIt()
    {
        GameClient c = NewClient();
        await c.Connect();
        Task look = c.Flush();
        c.Do(Place("barracks", 21, 15));
        await look;
        Assert.Contains(c.Shown.buildings, b => b.type == "barracks");
        await c.Flush();
        Assert.Contains(c.Shown.buildings, b => b.type == "barracks");
        Assert.Single(server.village.buildings, b => b.type == "barracks");
    }

    /// <summary>
    /// The line stands still while the app signs in: it gives up and tries again. When the line goes on, the old attempt reaches the server as well, after the one that counts, and ends its
    /// session. Nobody else is there, so nothing is said of another device, and no step is lost. The app may have been closed and opened again in between.
    /// </summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task ItsOwnLateSignInIsNoOtherDevice(bool closed)
    {
        StuckLine line = new(server, clock);
        GameClient c = new(line, store, clock);
        await c.Connect();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        c = new(line, store, clock); // closed with a step that had not been sent
        line.stuck = true;
        await Assert.ThrowsAsync<RequestFailed>(c.Connect);
        if (closed) c = new(line, store, clock);
        clock.Milliseconds += 10_000;
        line.stuck = false;
        await c.Connect();
        Assert.Equal((Connection.Online, 1), (c.State, c.UnsentCount));
        line.GoOn();
        for (int i = 0; i < 30; i++) Pass(c, 1_000);
        Assert.Equal((Connection.Online, 0, 0), (c.State, c.UnsentCount, c.GivenUp));
        Assert.Equal(Begun + 1, server.village.buildings.Count);
        server.SignInElsewhere(); // and now it is another one
        Assert.Equal(VillageRules.OK, c.Do(Place("house", 15, 21)));
        for (int i = 0; i < 30; i++) Pass(c, 1_000);
        Assert.Equal((Connection.SignedInElsewhere, 1), (c.State, c.GivenUp));
    }

    /// <summary>What was given up long ago has arrived or never will. So whoever takes the town over then is somebody else, and is not thrown out again: not by this app, and not after its next start.</summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task WhatWentAstrayLongAgoIsForgotten(bool closed)
    {
        await NewClient().Connect();
        StuckLine line = new(server, clock) { stuck = true };
        GameClient c = new(line, store, clock);
        for (int i = 0; i < 3; i++) await Assert.ThrowsAsync<RequestFailed>(c.Connect);
        line.stuck = false;
        await c.Connect();
        for (int i = 0; i < 310; i++)
        {
            Pass(c, 1_000);
            if (i == 200) await c.Connect(); // one that is answered begins nothing anew
        }
        if (closed)
        {
            c = new(line, store, clock);
            await c.Connect();
        }
        server.SignInElsewhere();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        for (int i = 0; i < 10; i++) Pass(c, 1_000);
        Assert.Equal(Connection.SignedInElsewhere, c.State);
    }

    /// <summary>While one of its own sign-ins may still be on its way, the other device takes the key away from this one. That is not a bad line.</summary>
    [Fact]
    public async Task ADeviceWithoutAKeyHearsIt()
    {
        await NewClient().Connect();
        StuckLine line = new(server, clock) { stuck = true };
        GameClient c = new(line, store, clock);
        await Assert.ThrowsAsync<RequestFailed>(c.Connect);
        line.stuck = false;
        await c.Connect();
        server.key = "of the other one";
        server.SignInElsewhere();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        for (int i = 0; i < 30; i++) Pass(c, 1_000);
        Assert.Equal((Connection.SignedInElsewhere, 1), (c.State, c.GivenUp));
    }

    /// <summary>Without a network a sign-in fails at once: it has not left the phone, and nobody waits for it.</summary>
    [Fact]
    public async Task ASignInWithoutANetworkNeverArrives()
    {
        await NewClient().Connect();
        GameClient c = NewClient();
        server.loseRequest = () => true;
        for (int i = 0; i < 5; i++)
        {
            await Assert.ThrowsAsync<RequestFailed>(c.Connect);
            clock.Milliseconds += 6_000;
        }
        server.loseRequest = () => false;
        await c.Connect();
        server.SignInElsewhere();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        for (int i = 0; i < 10; i++) Pass(c, 1_000);
        Assert.Equal(Connection.SignedInElsewhere, c.State);
    }

    /// <summary>The same in the middle of a battle: its orders and its end go out all the same, and the rest of signing in waits until the player is at home again.</summary>
    [Fact]
    public async Task ItsOwnLateSignInDoesNotEndABattle()
    {
        await NewClient().Connect();
        StuckLine line = new(server, clock) { stuck = true };
        GameClient c = new(line, store, clock);
        await Assert.ThrowsAsync<RequestFailed>(c.Connect);
        line.stuck = false;
        await c.Connect();
        server.openBattle = 7;
        line.GoOn();
        List<Order> orders = new() { new Order(1, Order.DEPLOY, 0, 1000, 1000), new Order(2, Order.DEPLOY, 0, 2000, 1000) };
        Assert.Equal(RequestFailed.NoAnswer, (await Assert.ThrowsAsync<RequestFailed>(() => c.SendOrders(7, 0, orders))).code);
        int before = server.asked.Count;
        Assert.Equal(2, await c.SendOrders(7, 0, orders));
        Assert.NotNull(await c.FinishBattle(7, 2, orders, "hash"));
        Assert.Equal((Connection.Online, 0L, 2), (c.State, server.openBattle, server.orders));
        Assert.Equal(new[] { "/v1/sessions", "/v1/battles/7/orders", "/v1/battles/7/finish" }, server.asked.Skip(before).Select(a => a.path));
        Pass(c, 10_000);
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Pass(c, 10_000);
        Assert.Equal((Connection.Online, 0, 0), (c.State, c.UnsentCount, c.GivenUp));
        Assert.Equal(Begun + 1, server.village.buildings.Count);
    }

    /// <summary>The answer to the beginning of a battle was lost, and the player has gone home: the battle is ended from there, and is asked for again only now and then.</summary>
    [Fact]
    public async Task ABattleThatNobodyFightsIsEndedFromHome()
    {
        GameClient c = NewClient();
        await c.Connect();
        void AtHome(int ms)
        {
            for (int i = 0; i < ms; i += 100)
            {
                Pass(c, 100);
                c.SettleWhatHangs();
            }
        }
        int Ends() => server.asked.Count(a => a.path.EndsWith("/finish"));
        AtHome(120_000);
        Assert.Equal(0, Ends());
        server.openBattle = 7;
        server.countsBattles = false;
        AtHome(200_000);
        Assert.InRange(Ends(), 2, 7);
        server.countsBattles = true;
        AtHome(60_000);
        Assert.Equal(0, server.openBattle);
        int ends = Ends();
        AtHome(120_000);
        Assert.Equal(ends, Ends());
    }

    /// <summary>A step tells what it is done to by a number, and the first number of a new building comes from the device. Meanwhile the server may have given that number to something else.</summary>
    [Fact]
    public async Task StepsOfAClosedPhoneMeanWhatTheyMeant()
    {
        server.village.buildings[0].level = 3;
        MemoryStore other = new();
        GameClient first = NewClient(), second = new(server, other, clock);
        await first.Connect();
        await second.Connect();
        await first.Connect();
        server.loseRequest = () => true;
        int number = first.Shown.nextId;
        Assert.Equal(VillageRules.OK, first.Do(Place("house", 15, 21)));
        Assert.Equal(VillageRules.OK, first.Do(new() { type = "move", building = number, x = 15, y = 24 }));
        Assert.Equal(VillageRules.OK, first.Do(Place("garrison", 21, 15)));
        Assert.Equal(VillageRules.OK, first.Do(new() { type = "cancel", building = number + 1 }));
        server.loseRequest = () => false;
        await second.Connect(); // the first phone is closed, and the player goes on with another one
        Assert.Equal(VillageRules.OK, second.Do(Place("farm", 21, 34)));
        await second.SendEverything();
        Assert.Equal(number, second.Shown.buildings[^1].id);
        first = NewClient();
        await first.Connect();
        int taken = 0;
        first.TakenBack += (_, _) => taken++;
        await first.SendEverything();
        Assert.Equal(0, taken);
        Assert.Equal(new[] { ("farm", 21, 34), ("house", 15, 24) }, server.village.buildings.Skip(Begun).Select(b => (b.type, b.x, b.y)));
        Assert.Equal(server.village.Digest(), first.Shown.Digest());
        // and the player goes on with the number that is on the screen
        Assert.Equal(VillageRules.OK, first.Do(new() { type = "move", building = first.Shown.buildings[^1].id, x = 21, y = 15 }));
        await first.SendEverything();
        Assert.Equal((21, 15), (server.village.buildings[^1].x, server.village.buildings[^1].y));
    }

    /// <summary>Whoever is out on the land comes home for Crowns or is called back, and a tree that rests becomes ripe. The device shows at once what the server says afterwards, with everything that came along.</summary>
    [Fact]
    public async Task HomeFromTheLandForCrowns()
    {
        server.village.resources["crowns"] = 1_000;
        GameClient c = NewClient();
        await c.Connect();
        async Task Both(string type, int id, string target = "")
        {
            bool tree = c.Shown.At(id) != null;
            Assert.Equal(VillageRules.OK, c.Do(new() { type = type, target = target, building = tree || type != "work" ? id : 0, x = tree || type != "work" ? 0 : id }));
            string shown = c.Shown.Digest();
            await c.SendEverything();
            Assert.Equal((0, shown), (c.UnsentCount, server.village.Digest()));
            Pass(c, 500);
        }
        int fruit = c.Shown.buildings.Find(b => b.type == "fruittree").id;
        for (int i = 0; i < 40; i++) // some of them bring cider
        {
            server.village.resources["food"] = 0;
            await c.Flush();
            await Both("work", fruit);
            await Both("cancelWork", fruit);
            await Both("work", fruit);
            await Both("finish", fruit, Haste.ERRAND);
            await Both("finish", fruit, Haste.RIPENING);
        }
        Assert.Equal(40, server.village.stats["gathered"]);
        Assert.InRange(server.village.Amount("cider"), 1, 39);
        int prey = c.Shown.things.Find(t => t.kind == "deer").id, tree = c.Shown.things.Find(t => t.kind == "tree").id;
        await Both("work", prey);
        await Both("finish", prey, Haste.ERRAND);
        Assert.Null(server.village.Lying(prey));
        long food = server.village.Amount("food");
        await Both("work", tree);
        await Both("cancelWork", tree);
        Assert.Equal(food - GoldenTests.Content.Thing("tree").fee["food"] / 2, server.village.Amount("food"));
        Assert.Null(server.village.Lying(tree).errand);
    }

    /// <summary>The order was given in time, but it arrives when they have come home by themselves. That costs nothing, and what they have brought stays.</summary>
    [Theory]
    [InlineData("finish", Haste.ERRAND)]
    [InlineData("cancelWork", "")]
    public async Task HomeBeforeTheOrderHasCome(string type, string target)
    {
        server.village.resources["food"] = 0; // so that there is room for what they bring
        SlowServer way = new(server) { waits = false };
        GameClient c = new(way, store, clock);
        await c.Connect();
        List<string> back = new();
        c.TakenBack += (a, code) => back.Add(a.type + " " + code);
        int tree = c.Shown.buildings.Find(b => b.type == "fruittree").id;
        long crowns = c.Shown.Amount("crowns");
        Assert.Equal(VillageRules.OK, c.Do(new() { type = "work", building = tree }));
        Pass(c, 19_000);
        Assert.Equal(VillageRules.OK, c.Do(new() { type = type, target = target, building = tree }));
        way.waits = true;
        Task sent = c.SendEverything();
        clock.Milliseconds += 2_000;
        way.waits = false;
        way.Answer();
        await sent;
        Assert.Equal(new[] { type + " " + VillageRules.NOTHING_THERE }, back);
        Assert.Equal((crowns, 0), (c.Shown.Amount("crowns"), c.UnsentCount));
        Assert.InRange(c.Shown.Amount("food"), 45, 55);
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
    }

    /// <summary>The number of the new building is taken when the step arrives, and the player goes on before the answer is here, or it gets lost.</summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task WhatIsDoneBeforeTheAnswerMeansTheSame(bool lost)
    {
        server.village.buildings[0].level = 3;
        SlowServer way = new(server) { waits = false };
        GameClient c = new(way, store, clock);
        await c.Connect();
        int number = c.Shown.nextId;
        server.village.buildings.Add(new Village.Building { id = server.village.nextId++, type = "house", level = 1, x = 15, y = 36 }); // the device does not know of it yet
        way.waits = true;
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Task sent = c.SendEverything();
        PlayerAction move = new() { type = "move", building = number, x = 24, y = 15 };
        Assert.Equal(VillageRules.OK, c.Do(move));
        Assert.Equal(number, move.building); // whoever asked for it knows it by the number on the screen
        if (lost) server.loseReply = () => true;
        way.waits = false;
        way.Answer();
        server.loseReply = () => false;
        if (!lost) await sent;
        for (int i = 0; i < 10; i++) Pass(c, 1_000);
        Assert.Equal(new[] { ("house", 15, 36), ("barracks", 24, 15) }, server.village.buildings.Skip(Begun).Select(b => (b.type, b.x, b.y)));
        Assert.Equal((Connection.Online, 0), (c.State, c.UnsentCount));
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
    }

    /// <summary>What could not be made cannot be worked on either, whatever has its number.</summary>
    [Fact]
    public async Task WhatIsRefusedTakesItsFollowersAlong()
    {
        GameClient c = NewClient();
        await c.Connect();
        int number = c.Shown.nextId;
        List<string> back = new();
        c.TakenBack += (a, code) => back.Add(a.type + " " + code);
        server.village.buildings.Add(new Village.Building { id = server.village.nextId++, type = "house", level = 1, x = 15, y = 36 });
        server.village.resources.Clear();
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Assert.Equal(VillageRules.OK, c.Do(new() { type = "move", building = number, x = 24, y = 15 }));
        await c.SendEverything();
        Assert.Equal(new[] { "place NOT_ENOUGH", "move NOTHING_THERE" }, back);
        Assert.Equal((15, 36), (server.village.buildings[^1].x, server.village.buildings[^1].y));
    }

    /// <summary>Two answers overtake each other: the town of the older one is not taken, but its steps are not shown twice until the next look.</summary>
    [Fact]
    public async Task AnswersThatOvertakeEachOther()
    {
        server.village.buildings.Add(new Village.Building { id = server.village.nextId++, type = "barracks", level = 1, x = 21, y = 15 });
        SlowServer way = new(server) { waits = false };
        GameClient c = new(way, store, clock);
        await c.Connect();
        Assert.Equal(VillageRules.OK, c.Do(new() { type = "train", target = "soldier" }));
        (way.waits, way.hears) = (true, true);
        Task sent = c.SendEverything(); // the server has done it, and its answer takes a while
        way.waits = false;
        await c.ClaimAward(1); // the answer to this one is there at once, and newer
        way.Answer();
        await sent;
        Assert.Equal((Connection.Online, 0), (c.State, c.UnsentCount));
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
    }

    [Fact]
    public async Task OtherDeviceEndsThisSessionVisibly()
    {
        GameClient c = NewClient();
        await c.Connect();
        c.Do(Place("barracks", 21, 15));
        server.SignInElsewhere();
        Pass(c, 2_000);
        Assert.Equal(Connection.SignedInElsewhere, c.State);
        Assert.Equal(Begun, server.village.buildings.Count);
        Assert.Equal(1, c.GivenUp);
        Assert.Equal(RequestFailed.NoAnswer, c.Do(Place("market", 15, 21)));
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(Begun, c.Shown.buildings.Count);
    }

    /// <summary>
    /// V-6: the network loses requests and replies, and the app is killed again and again.
    /// Nothing may be lost, nothing done twice.
    /// </summary>
    [Theory]
    [InlineData(1)] [InlineData(2)] [InlineData(3)] [InlineData(4)] [InlineData(5)] [InlineData(6)] [InlineData(7)] [InlineData(8)]
    public async Task NothingIsLostOrDoubled(int seed)
    {
        Random chance = new(seed);
        int done = 0;
        Tally answers = new();
        server.village.resources["crowns"] = 100_000;
        server.village.buildings[0].level = 3; // the first age with farms, caravans and roads
        for (int i = 0; i < 4; i++) server.village.buildings.Add(new Village.Building { id = server.village.nextId++, type = i < 2 ? "farm" : "caravan", level = 1, x = 15 + 3 * i, y = 36, since = clock.Milliseconds });
        List<string> early = GoldenTests.Content.buildings.Where(b => b.maxByEra[2] > 0).Select(b => b.id).ToList();
        GameClient c = NewClient();
        await c.Connect();
        server.loseRequest = () => chance.Next(5) == 0;
        server.loseReply = () => chance.Next(5) == 0;
        for (int i = 0; i < 1200; i++)
        {
            int building = 1 + chance.Next(c.Shown.nextId), x = 15 + chance.Next(24), y = 15 + chance.Next(24);
            List<Village.Thing> things = c.Shown.things;
            int tree = c.Shown.buildings.FindAll(b => b.type == "fruittree")[chance.Next(3)].id, busy = things.Find(t => t.errand != null)?.id ?? tree;
            PlayerAction a = chance.Next(16) switch
            {
                < 5 => new PlayerAction { type = "collect", building = building },
                < 7 => new PlayerAction { type = "move", building = building, x = x, y = y },
                7 => new PlayerAction { type = "work", x = things.Count > 0 ? things[chance.Next(things.Count)].id : building },
                8 => new PlayerAction { type = "toll" },
                9 => Place("road", x, y),
                10 => new PlayerAction { type = "work", building = tree },
                11 => new PlayerAction { type = "cancelWork", building = busy },
                12 => new PlayerAction { type = "finish", target = Haste.ERRAND, building = busy },
                13 => new PlayerAction { type = "finish", target = Haste.RIPENING, building = tree },
                _ => Place(early[chance.Next(early.Count)], x, y)
            };
            a.crowns = a.type is "place" or "work" && chance.Next(4) > 0; // what is missing is bought
            string code = c.Do(a);
            if (code == VillageRules.OK) done++;
            answers.Plus(a.type + (a.target is Haste.ERRAND or Haste.RIPENING ? " " + a.target : "") + " " + code, 1);
            Pass(c, chance.Next(8) * 500);
            if (chance.Next(15) == 0) // killed: only what is in the store survives
            {
                c = NewClient();
                while (c.State != Connection.Online)
                {
                    try { await c.Connect(); } catch (RequestFailed) { }
                }
            }
        }
        server.loseRequest = server.loseReply = () => false;
        Pass(c, 120_000);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(0, c.UnsentCount);
        Assert.True(done > 80, $"only {done} actions: " + string.Join(", ", answers));
        Assert.All(new[] { "cancelWork OK", "finish errand OK", "finish ripening OK" }, step => Assert.Contains(step, answers.Keys));
        Assert.Equal(done, server.applied);
        await c.Flush();
        new VillageRules(GoldenTests.Content).Settle(server.village, server.Now); // it stands as the last step has left it, and something may have ended since
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
    }
}
