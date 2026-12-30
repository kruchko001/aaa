// Plays the first minutes of Astra with the real client core against a real server.
// Usage: dotnet run -- http://localhost:8090      (server needs ASTRA_PACE_CHECK=false)
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Net.Http;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;

string url = args.Length > 0 ? args[0] : "http://localhost:8090";
const int Army = 5; // enough for a star at the first mission, and quickly trained
int checks = 0;

void Check(bool ok, string what)
{
    checks++;
    Console.WriteLine((ok ? "  ok    " : "  FAIL  ") + what);
    if (!ok) Environment.Exit(1);
}

void Must(GameClient c, PlayerAction a)
{
    string code = c.Do(a);
    if (code != VillageRules.OK) Check(false, $"{a.type} {a.target}: {code}");
}

async Task Until(GameClient c, Func<bool> done, int seconds, string what)
{
    Stopwatch w = Stopwatch.StartNew();
    while (!done() && w.Elapsed.TotalSeconds < seconds)
    {
        c.Tick();
        c.Settle();
        await Task.Delay(50);
    }
    Check(done(), what);
}

async Task<Outcome> Fight(GameClient c, Offer offer)
{
    Check(offer.record.seed == "0" && offer.record.structures.All(s => s.guards.Count == 0 && s.kind != "trap"), "before the battle nothing is told that scouts cannot see");
    BattleRunner live = new(await c.BeginBattle(offer));
    Check(live.battle.record.seed != "0", "and then the whole record");
    int sent = 0;
    for (int slot = 0; slot < offer.record.army.Count; slot++)
        for (int i = 0; i < offer.record.army[slot].count; i++)
        {
            live.Give(Order.DEPLOY, slot, 1_000, 21_000 + i * 700);
            live.Advance(live.battle.record.tickMs / 1000.0);
            if (live.orders.Count % 5 == 0) sent = await c.SendOrders(offer.battleId, sent, live.orders);
        }
    live.RunToEnd();
    string mine = live.battle.Result().hash;
    Outcome o = await c.FinishBattle(offer.battleId, sent, live.orders, mine);
    Check(o.result.hash == mine, $"server and client agree on the battle against {offer.opponent}: {o.result.stars} stars, {o.result.percent} %, {mine}");
    return o;
}

Http http = new(url);
Clock clock = new();
Memory store = new();
Counted line = new(new SocketLine(url));
GameClient me = new(http, store, clock, line: line);
me.TakenBack += (a, code) => Check(false, $"server took back {a.type} {a.target}: {code}");

await me.Connect();
Check(me.State == Connection.Online && me.Shown.buildings.Count == me.Content.start.buildings.Count, $"signed in as {me.Name}");
await Until(me, () => me.Lined, 10, "the line to the server is open");
int before = http.actions;
Must(me, new() { type = "place", target = "barracks", x = 21, y = 15 });
await me.Flush();
Check(line.carried > 0 && http.actions == before, "actions go over the line, not over HTTP");
Check(me.UnsentCount == 0, "barracks hall is confirmed");
await Until(me, () => me.Rules.Capacity(me.Shown, "barracks") > 0, 90, "barracks hall is finished by the clock");
await me.Flush();
Must(me, new() { type = "train", target = "soldier", count = Army });
Must(me, new() { type = "place", target = "house", x = 16, y = 22 });
Check(me.Do(new() { type = "nation", target = "rome" }) == "ERA_REQUIRED", "a nation has to wait for its age");
await me.Flush();

// the app is closed and opened again: the identity and nothing else is on the device
me = new(http, store, clock, line: line);
await me.Connect();
Check(me.Shown.queues["barracks"].batches.Sum(b => b.count) + me.Shown.stock.Or("soldier", 0) == Army, "training goes on after a restart");
await Until(me, () => me.Shown.stock.Or("soldier", 0) == Army, 90, "the soldiers are ready");

string mission = me.Content.missions[0].id, quest = me.Content.quests.First(q => q.stat == "campaignStars").id;
Offer opening = await me.FindBattle(new() { mission = mission });
Outcome first = await Fight(me, opening);
Check(first.result.stars > 0 && first.firstClear.Count == 0, "first mission won; the gift is for the whole map");
Check(me.Shown.missionStars.Or(mission, 0) == first.result.stars, "stars are on the map");
Must(me, new() { type = "claim", target = quest });
await me.Flush();
Check(me.Shown.claimed.Contains(quest), "quest reward claimed");

if (me.Shown.stock.Or("soldier", 0) == 0)
{
    Must(me, new() { type = "train", target = "soldier", count = 1 });
    await Until(me, () => me.Shown.stock.Or("soldier", 0) > 0, 30, "one more soldier");
    await me.Flush();
}
async Task<string> Refused(Func<Task> what)
{
    try
    {
        await what();
        return "";
    }
    catch (RequestFailed e)
    {
        return e.code;
    }
}
Check(await Refused(() => me.FindBattle(new())) == "ERA_REQUIRED", "attacks on other players begin in a later age");
Check((await me.BattleLog()).Count == 0, "the Battle Log is about other players, not about the campaign");
Replay replay = await me.LoadReplay(opening.battleId);
BattleRunner again = new(replay.record, replay.orders);
again.RunToEnd();
Check(again.battle.Result().hash == replay.outcome.result.hash, "the replay ends exactly like the battle");
Ranking ranking = await me.Ranking();
Check(ranking.me.name == me.Name && ranking.me.place == 0 && !me.Placed && ranking.best.TrueForAll(r => r.account != ranking.me.account), "no league and no place before the first attack on another player");
Home home = await me.VisitTown(ranking.me.account, false);
Check(home.name == ranking.me.name && home.layout.Count > 0, $"a visit to {home.name}");

// the app is closed in the middle of a battle: at the next start the battle is settled, so the town is free for another one
if (me.Shown.stock.Or("soldier", 0) == 0)
{
    Must(me, new() { type = "train", target = "soldier", count = 1 });
    await Until(me, () => me.Shown.stock.Or("soldier", 0) > 0, 30, "a soldier for the next battle");
}
Offer cut = await me.FindBattle(new() { mission = mission });
await me.BeginBattle(cut);
await me.SendOrders(cut.battleId, 0, new() { new() { tick = 2, kind = Order.DEPLOY, slot = 0, x = 1_000, y = 21_000 } });
me = new(http, store, clock, line: line);
long told = 0;
me.CutOff += (id, _) => told = id;
await me.Connect();
Check(told == cut.battleId, "a battle that was cut off is settled at the next start");
Replay ended = await me.LoadReplay(told);
Check(ended.kind == cut.kind && ended.opponent == cut.opponent && ended.orders.Count == 1, "and the player can be shown how it ended");
if (me.Shown.stock.Or("soldier", 0) == 0)
{
    Must(me, new() { type = "train", target = "soldier", count = 1 });
    await Until(me, () => me.Shown.stock.Or("soldier", 0) > 0, 30, "a soldier who will stay at home");
}
int soldiers = me.Shown.stock.Or("soldier", 0);
Offer idle = await me.FindBattle(new() { mission = mission });
BattleRunner nobody = new(await me.BeginBattle(idle));
nobody.Give(Order.RETREAT, 0, 0, 0);
nobody.RunToEnd();
Check(await me.FinishBattle(idle.battleId, 0, nobody.orders, nobody.battle.Result().hash) == null && me.Shown.stock.Or("soldier", 0) == soldiers, "a battle into which nobody was sent has not taken place");

Check(me.Do(new() { type = "land", x = 20 }) is VillageRules.OK or VillageRules.NOT_ENOUGH, "wild land next to one's own can be cleared");
await me.Flush();
Check((await me.FindAlliances("")).Count >= 0 && me.Membership == null, "alliances can be looked for");
Check(await Refused(() => me.AllianceDo("found", new() { name = "Too Early" })) == "FACILITY_REQUIRED", "an alliance needs a gate");

await Until(me, () => me.Lined, 60, "the line is there again after all that");
Memory phone = new();
GameClient other = new(http, phone, clock);
await other.Connect();
string code = (await me.OfferLink()).code;
Linked seen = await other.LookAtLink(code.ToLowerInvariant());
Check(seen.name == me.Name && other.Name != me.Name, $"the code of one device shows another one the way to {seen.name}");
await other.UseLink(code);
other = new(http, phone, clock); // the app begins anew
await other.Connect();
Check(other.Name == me.Name && other.Shown.buildings.Count == me.Shown.buildings.Count, "a linked device has the same town");
await Until(me, () => me.State == Connection.SignedInElsewhere, 3, "a second device ends the first session visibly, and at once: the bell has rung");
Check(line.battles > 0, "orders of battles went over the line too");
Check(me.Misfits + other.Misfits == 0, "every change of the town the server has sent fits");
Check(await Refused(other.Unlink) == "LINKED_LATELY", "a new device cannot shut out the old one");
me = new(http, store, clock, line: line);
await me.Connect();
Check((await me.Unlink()).devices == 1, "the old one can shut out the new one");
other = new(http, phone, clock);
Check(await Refused(other.Connect) == "UNKNOWN_ACCOUNT", "and then the new one has no key any more");
Console.WriteLine($"{checks} checks passed");

sealed class Clock : ISteadyClock
{
    private readonly Stopwatch watch = Stopwatch.StartNew();
    public long Milliseconds => watch.ElapsedMilliseconds;
}

sealed class Memory : IStore
{
    private readonly Dictionary<string, string> texts = new();
    public string Read(string key) => texts.GetValueOrDefault(key, "");
    public void Write(string key, string value) => texts[key] = value;
    public void Delete(string key) => texts.Remove(key);
}

/// <summary>The line of the app, and how much it was used.</summary>
sealed class Counted : ILine
{
    private readonly ILine real;
    public int carried, battles;
    public Counted(ILine real) => this.real = real;
    public bool IsOpen => real.IsOpen;
    public Task<bool> Open(string token) => real.Open(token);
    public Rings Rang() => real.Rang();
    public void Close() => real.Close();

    public async Task<HttpReply?> Ask(string path, string body, string mark)
    {
        HttpReply? reply = await real.Ask(path, body, mark);
        if (reply is { status: 200 }) carried++;
        if (reply is { status: 200 } && path.EndsWith("/orders")) battles++;
        return reply;
    }
}

sealed class Http : ITransport
{
    public int actions;
    private readonly HttpClient http;
    public Http(string url) => http = new HttpClient { BaseAddress = new Uri(url), Timeout = TimeSpan.FromSeconds(10) };

    public async Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers)
    {
        if (path == "/v1/actions") actions++;
        using HttpRequestMessage m = new(new HttpMethod(method), path);
        if (body != null)
        {
            m.Content = new ByteArrayContent(Wire.Pack(body)); // as the app does it
            m.Content.Headers.TryAddWithoutValidation("Content-Type", Wire.Type);
        }
        else if (method == "POST") m.Content = new StringContent("", Encoding.UTF8, "application/x-www-form-urlencoded"); // Unity does the same
        m.Headers.TryAddWithoutValidation("User-Agent", Wire.Speaks);
        foreach (var h in headers) m.Headers.TryAddWithoutValidation(h.Key, h.Value);
        try
        {
            using HttpResponseMessage r = await http.SendAsync(m);
            return new HttpReply((int)r.StatusCode, Wire.Read(await r.Content.ReadAsByteArrayAsync()));
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException)
        {
            return new HttpReply(0, "");
        }
    }
}
