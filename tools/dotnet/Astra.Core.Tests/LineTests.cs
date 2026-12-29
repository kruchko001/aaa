#nullable enable annotations
using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Xunit;

namespace Astra.Tests;

/// <summary>A line to the same small server, which breaks when a test wants it to.</summary>
public sealed class FakeLine : ILine
{
    private readonly FakeServer server;
    private string token = "";
    public bool there = true, open;
    public int tries, carried;
    public Rings rung;
    /// <summary>What happens to the next question: it is lost before the server has it, or the answer is, or both sides wait in vain.</summary>
    public Func<string> fate = () => "";

    public FakeLine(FakeServer server) => this.server = server;

    public bool IsOpen => open;

    public Task<bool> Open(string token)
    {
        tries++;
        this.token = token;
        rung = Rings.None;
        return Task.FromResult(open = there);
    }

    public async Task<HttpReply?> Ask(string path, string body, string mark)
    {
        Assert.True(open);
        if (path != "/v1/actions" && !path.EndsWith("/orders")) return null;
        string fate = this.fate();
        if (fate != "lost")
        {
            HttpReply reply = await server.Send("POST", path, body, new Dictionary<string, string> { ["Authorization"] = "Bearer " + token, ["Town"] = mark });
            carried++;
            if (fate == "") return reply;
        }
        open = false;
        return fate == "silent" ? new HttpReply(0, "") : null;
    }

    public Rings Rang()
    {
        Rings all = rung;
        rung = Rings.None;
        return all;
    }

    public void Close() => open = false;
}

public class LineTests
{
    private readonly HandClock clock = new();
    private readonly MemoryStore store = new();
    private readonly FakeServer server;
    private readonly FakeLine line;
    private bool watching;

    public LineTests()
    {
        server = new FakeServer(clock);
        line = new FakeLine(server);
    }

    private GameClient NewClient() => new(server, store, clock, line: line);

    private void Pass(GameClient c, long ms)
    {
        for (long t = 0; t < ms; t += 100)
        {
            clock.Milliseconds += 100;
            if (watching) c.Watch();
            c.Tick();
            c.Settle();
        }
        Assert.True(c.State != Connection.Stopped, c.Broken);
    }

    private string Rhythm(string path, long since) => string.Join(" ", server.asked.Where(a => a.path == path && a.at > since).Select(a => (a.at - since) / 1000.0));

    private async Task<GameClient> Wired(Membership? of = null)
    {
        server.membership = of;
        if (of != null) server.sign = new WarSign { state = of.war, attacksLeft = of.attacksLeft };
        GameClient c = NewClient();
        await c.Connect();
        Assert.False(c.Lined);
        Pass(c, 100);
        Assert.True(c.Lined);
        return c;
    }

    private static Membership Allied => new() { id = 5, name = "Us", war = "battle", attacksLeft = 2 };

    [Fact]
    public async Task WithALineTheAppHardlyAsks()
    {
        GameClient c = await Wired(Allied);
        watching = true; // without a line the board would be asked for every ten seconds
        Pass(c, 100_000); // what was due when it opened stays due
        long start = clock.Milliseconds;
        Pass(c, 540_000);
        Assert.InRange(server.asked.Count(a => a.path == "/v1/actions" && a.at > start), 5, 7);
        Assert.Equal(server.asked.Count(a => a.path == "/v1/actions" && a.at > start), server.asked.Count(a => a.path == "news" && a.at > start)); // all in one
        Assert.Equal(line.carried, server.asked.Count(a => a.path == "/v1/actions"));
        Assert.Equal(1, line.tries);
    }

    [Fact]
    public async Task WhatRingsIsLookedAt()
    {
        GameClient c = await Wired(Allied);
        Pass(c, 40_000);
        long start = clock.Milliseconds;
        server.raidedUntil = server.Now + 60_000;
        line.rung = Rings.Town;
        Pass(c, 100);
        Assert.Equal("0.1", Rhythm("town", start));
        Assert.True(c.RaidedUntil > 0);
        watching = true;
        server.Say("Ally");
        line.rung = Rings.Board;
        Pass(c, 100);
        Assert.Equal(1, c.Board.Count);
        server.Say("Ally");
        line.rung = Rings.Board;
        Pass(c, 1_100); // at most once in a second
        Assert.Equal(2, c.Board.Count);
        watching = false;
        Pass(c, 5_000); // the player looks at something else
        start = clock.Milliseconds;
        line.rung = Rings.Board | Rings.War;
        Pass(c, 30_000);
        Assert.Equal(1, server.asked.Count(a => a.path == "news" && a.at > start)); // it has time then
        Assert.Equal(1, server.asked.Count(a => a.path == "war" && a.at > start));
        start = clock.Milliseconds;
        for (int i = 0; i < 100; i++)
        {
            line.rung = Rings.Town;
            Pass(c, 100);
        }
        Assert.InRange(server.asked.Count(a => a.path == "town" && a.at > start), 9, 11);
    }

    [Theory]
    [InlineData("lost")]
    [InlineData("answer")]
    [InlineData("silent")]
    public async Task WhatTheLineLosesGoesOverHttp(string how)
    {
        GameClient c = await Wired();
        line.fate = () => how;
        Assert.Equal(VillageRules.OK, c.Do(new() { type = "place", target = "barracks", x = 21, y = 15 }));
        line.there = false;
        Pass(c, 3_500);
        Assert.Equal(1, server.applied);
        Assert.Equal(0, c.UnsentCount);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
    }

    [Fact]
    public async Task WithoutALineTheOldRhythmIsBack()
    {
        GameClient c = await Wired(Allied);
        Pass(c, 200_000);
        line.there = line.open = false;
        long start = clock.Milliseconds;
        Pass(c, 95_000);
        Assert.InRange(server.asked.Count(a => a.path == "town" && a.at > start), 3, 4);
        int tries = line.tries;
        Pass(c, 3_600_000);
        Assert.InRange(line.tries - tries, 4, 20); // it does not run against a closed door
        line.there = true;
        Pass(c, 1_000_000);
        Assert.True(c.Lined);
    }

    [Fact]
    public async Task WithTheNetworkTheLineIsBackAtOnce()
    {
        GameClient c = await Wired();
        line.there = line.open = false;
        server.loseRequest = () => true;
        for (int s = 0; s < 100 && c.State == Connection.Online; s++) Pass(c, 1_000); // meanwhile the line is tried in vain, less and less often
        Assert.Equal(Connection.Retrying, c.State);
        line.there = true;
        server.loseRequest = () => false;
        for (int s = 0; s < 60 && c.State != Connection.Online; s++) Pass(c, 1_000);
        Assert.Equal(Connection.Online, c.State);
        Pass(c, 2_500);
        Assert.True(c.Lined);
    }

    [Fact]
    public async Task ALineThatLetsNothingThroughIsHardlyTried()
    {
        line.fate = () => "silent";
        GameClient c = await Wired();
        c.Quiet = true; // so it stays open for a while, and seems to be a good one
        Pass(c, 3_600_000);
        Assert.InRange(line.tries, 5, 20);
        line.fate = () => "";
        Pass(c, 1_800_000);
        Assert.True(c.Lined);
    }

    [Fact]
    public async Task ALineBelongsToItsSession()
    {
        GameClient c = await Wired();
        server.SignInElsewhere();
        line.rung = Rings.Town;
        Pass(c, 2_000);
        Assert.Equal(Connection.SignedInElsewhere, c.State);
        Assert.False(line.open);
        Pass(c, 60_000);
        Assert.Equal(1, line.tries);
        await c.Connect();
        Pass(c, 5_000);
        Assert.True(c.Lined);
        Assert.Equal(2, line.tries);
    }

    [Fact]
    public async Task WhoeverPutsTheAppAsideHangsUp()
    {
        GameClient c = await Wired();
        Pass(c, 5_000);
        await c.Rest();
        Assert.False(line.open);
        clock.Milliseconds += 600_000;
        await c.Flush();
        Pass(c, 200);
        Assert.True(c.Lined);
        c.Do(new() { type = "place", target = "barracks", x = 21, y = 15 });
        await c.Rest();
        Assert.False(line.open);
        Assert.Equal(1, server.applied);
    }

    [Theory]
    [InlineData(1)] [InlineData(2)] [InlineData(3)] [InlineData(4)] [InlineData(5)] [InlineData(6)]
    public async Task HoweverOftenItBreaksNothingIsLostOrDoubled(int seed)
    {
        Random chance = new(seed);
        server.village.resources["crowns"] = 100_000;
        server.village.buildings[0].level = 3;
        GameClient c = NewClient();
        await c.Connect();
        line.fate = () => chance.Next(6) switch { 0 => "lost", 1 => "answer", 2 => "silent", _ => "" }; // a line like that is hardly ever opened again: see Rest below
        server.loseRequest = () => chance.Next(8) == 0;
        server.loseReply = () => chance.Next(8) == 0;
        int done = 0;
        for (int i = 0; i < 400; i++)
        {
            line.there = chance.Next(4) > 0;
            if (chance.Next(10) == 0) line.open = false;
            if (chance.Next(10) == 0) await c.Rest(); // and with the app a new line comes as well
            if (chance.Next(5) == 0) line.rung = (Rings)chance.Next(8);
            PlayerAction a = new() { type = "move", building = 1 + chance.Next(c.Shown.nextId), x = 15 + chance.Next(24), y = 15 + chance.Next(24) };
            if (c.Do(a) == VillageRules.OK) done++;
            Pass(c, chance.Next(8) * 500);
        }
        server.loseRequest = server.loseReply = () => false;
        line.fate = () => "";
        Pass(c, 120_000);
        Assert.Equal(Connection.Online, c.State);
        Assert.Equal(0, c.UnsentCount);
        Assert.True(done > 30, $"only {done}");
        Assert.Equal(done, server.applied);
        Assert.True(line.carried > 20, $"the line has carried {line.carried}");
        await c.Flush();
        Assert.Equal(server.village.Digest(), c.Shown.Digest());
    }
}
