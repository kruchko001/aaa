#nullable enable annotations
using System;
using System.Collections.Generic;
using System.IO;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Newtonsoft.Json;
using Xunit;

namespace Astra.Tests;

/// <summary>
/// A phone without any room left, as a film or a hundred pictures leave it. Nothing can be written, and what was there before stays. The server knows all that the
/// game wants to keep, so it goes on; only the key to the town is known to nobody else, and whoever would lose it is told.
/// </summary>
public sealed class FullPhoneTests
{
    private sealed class FullStore : IStore
    {
        public readonly Dictionary<string, string> texts = new();
        public bool full;
        public string Read(string key) => texts.TryGetValue(key, out string? v) ? v : "";
        public void Write(string key, string value) => texts[key] = full ? throw new IOException("Disk full. Path " + key) : value;
        public void Delete(string key) => texts.Remove(key);
    }

    private readonly HandClock clock = new();
    private readonly FakeServer server;
    private readonly FullStore store = new();

    public FullPhoneTests() => server = new FakeServer(clock);

    private GameClient NewClient(ITransport? way = null) => new(way ?? server, store, clock);

    private static PlayerAction Place(string what, int x, int y) => new() { type = "place", target = what, x = x, y = y };

    private Registered Kept() => JsonConvert.DeserializeObject<Registered>(store.Read(GameClient.AccountKey))!;

    /// <summary>Every tap counts at once, is told to the windows and goes out as soon as ever.</summary>
    [Fact]
    public async Task ThePlayerNoticesNothing()
    {
        GameClient c = NewClient();
        await c.Connect();
        store.full = true;
        int told = 0, before = server.village.buildings.Count;
        c.Changed += () => told++;
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Assert.Equal(1, told);
        for (int i = 0; i < 100 && server.village.buildings.Count == before; i++)
        {
            clock.Milliseconds += 100;
            c.Tick();
        }
        Assert.Equal(before + 1, server.village.buildings.Count);
        Assert.Equal((Connection.Online, 0), (c.State, c.UnsentCount));
        await c.Rest();
        Assert.Equal(Connection.Online, c.State);
    }

    /// <summary>The answer comes while the player has gone on: what is still to be sent would be written down.</summary>
    [Fact]
    public async Task AnAnswerDoesNotStopTheGame()
    {
        SlowServer way = new(server) { waits = false };
        GameClient c = NewClient(way);
        await c.Connect();
        store.full = true;
        int before = server.village.buildings.Count;
        way.waits = true;
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Task sent = c.SendEverything();
        Assert.Equal(VillageRules.OK, c.Do(Place("tower", 15, 21)));
        way.waits = false;
        way.Answer();
        await sent;
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal((before + 2, 0), (server.village.buildings.Count, c.UnsentCount));
    }

    /// <summary>The last list that found room names a step the server has long since done. Closed by the system at that moment, the app must not do it once more.</summary>
    [Fact]
    public async Task NothingIsDoneTwiceAfterTheNextStart()
    {
        SlowServer way = new(server) { waits = false };
        GameClient c = NewClient(way);
        await c.Connect();
        int before = server.village.buildings.Count;
        way.waits = true;
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        Assert.Contains("barracks", store.Read("unsent"));
        store.full = true;
        Task sent = c.SendEverything();
        Assert.Equal(VillageRules.OK, c.Do(Place("tower", 15, 21)));
        Assert.Contains("barracks", store.Read("unsent")); // nobody has answered yet
        way.Answer();
        await Task.Yield();
        Assert.Equal((before + 1, 1), (server.village.buildings.Count, c.UnsentCount));
        Assert.False(sent.IsCompleted); // nobody has answered about the tower
        Assert.DoesNotContain("barracks", store.Read("unsent"));
        GameClient next = NewClient();
        await next.Connect();
        if (next.UnsentCount > 0) await next.SendEverything();
        Assert.Equal((before + 1, 0), (server.village.buildings.Count, next.UnsentCount));
    }

    /// <summary>The app has to sign in once more before a step has been sent. It could not be written down, but the app has not been closed and still knows it.</summary>
    [Fact]
    public async Task AStepOutlivesTheNextSignIn()
    {
        GameClient c = NewClient();
        await c.Connect();
        store.full = true;
        int before = server.village.buildings.Count;
        Assert.Equal(VillageRules.OK, c.Do(Place("barracks", 21, 15)));
        server.instead = path => path == "/v1/actions" ? (503, "{\"code\":\"MAINTENANCE\"}") : null;
        await Assert.ThrowsAsync<RequestFailed>(c.SendEverything);
        Assert.Equal(Connection.Maintenance, c.State);
        server.instead = _ => null;
        await c.Connect();
        Assert.Equal((Connection.Online, 1), (c.State, c.UnsentCount));
        await c.SendEverything();
        Assert.Equal((before + 1, 0), (server.village.buildings.Count, c.UnsentCount));
    }

    /// <summary>The server has newer game data than the app, in the player's language too. They cannot be kept, but they can be played with.</summary>
    [Fact]
    public async Task NewGameDataAreNotKeptButUsed()
    {
        await NewClient().Connect();
        store.full = true;
        server.version = "fresh";
        server.words["de"] = ("w1", "{\"Barracks\":\"Kaserne\"}");
        GameClient c = new(server, store, clock, "de");
        await c.Connect();
        Assert.Equal((Connection.Online, "fresh"), (c.State, c.Content.version));
        Assert.Equal("Kaserne", c.Content.Building("barracks").name);
    }

    /// <summary>A newcomer hears why it does not work, and does not leave a town behind on the server with every try, or with every start of the app.</summary>
    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task ANewcomerIsToldAndGetsOneTown(bool closed)
    {
        int towns = 0;
        server.instead = path => path == "/v1/accounts" ? (200, "{\"accountId\":" + (1 + towns++) + ",\"secret\":\"s\"}") : null;
        store.full = true;
        GameClient c = NewClient();
        for (int i = 0; i < 3; i++)
        {
            Assert.Equal(RequestFailed.PhoneFull, (await Assert.ThrowsAsync<RequestFailed>(c.Connect)).code);
            Assert.Equal((Connection.Offline, 0), (c.State, towns));
            if (closed) c = NewClient();
        }
        store.full = false;
        await c.Connect();
        Assert.Equal((Connection.Online, 1, 1L, "s"), (c.State, towns, Kept().accountId, Kept().secret));
    }

    /// <summary>A code for another device works once, and the town that is left would be lost. So a phone without room does not even use it.</summary>
    [Fact]
    public async Task ACodeIsNotWasted()
    {
        GameClient c = NewClient();
        await c.Connect();
        bool used = false;
        server.instead = path => path == "/v1/link/use" && (used = true) ? (200, "{\"accountId\":7,\"secret\":\"k\"}") : null;
        store.full = true;
        Assert.Equal(RequestFailed.PhoneFull, (await Assert.ThrowsAsync<RequestFailed>(() => c.UseLink("ABCDE-FGHIJ"))).code);
        Assert.Equal((false, 1L), (used, Kept().accountId));
        store.full = false;
        await c.UseLink("ABCDE-FGHIJ");
        Assert.Equal((true, 7L), (used, Kept().accountId));
    }

    /// <summary>A new key counts only when it is written down before. If the room is gone right after that, both keys are there, and the next start finds the right one.</summary>
    [Fact]
    public async Task ANewKeyIsWrittenDownFirst()
    {
        GameClient c = NewClient();
        await c.Connect();
        store.full = true;
        Assert.Equal(RequestFailed.PhoneFull, (await Assert.ThrowsAsync<RequestFailed>(c.Unlink)).code);
        Assert.Equal("s", server.key);
        store.full = false;
        server.instead = path => path == "/v1/link/alone" && (store.full = true) ? null : null;
        await c.Unlink();
        Assert.NotEqual("s", server.key);
        Assert.Equal(("s", server.key), (Kept().secret, Kept().next));
        c = NewClient(); // the app is started again, and there is still no room
        await c.Connect();
        Assert.Equal(Connection.Online, c.State);
        store.full = false;
        await NewClient().Connect();
        Assert.Equal((server.key, null), (Kept().secret, Kept().next));
    }
}
