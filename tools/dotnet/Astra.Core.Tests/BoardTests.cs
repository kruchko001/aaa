#nullable enable annotations
using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Newtonsoft.Json;
using Xunit;

namespace Astra.Tests;

/// <summary>The board of the alliance farther back than the regular question reaches.</summary>
public class BoardTests
{
    private readonly HandClock clock = new();
    private readonly FakeServer server;
    private readonly SlowServer slow;
    private int pages;

    public BoardTests()
    {
        server = new FakeServer(clock)
        {
            membership = new Membership { id = 9, name = "Us", war = "" },
            instead = path => path.StartsWith("/v1/alliance/news?before=") && ++pages > 0
                ? (200, JsonConvert.SerializeObject(server!.news.Where(n => n.id < long.Parse(path.Split('=')[1])).Take(100))) : null,
        };
        slow = new SlowServer(server) { waits = false, hears = true };
    }

    private void Pass(GameClient c, long ms)
    {
        for (long t = 0; t < ms; t += 100)
        {
            clock.Milliseconds += 100;
            c.Watch();
            c.Tick();
            c.Settle();
        }
    }

    private void Write(int many, string who = "Friend", long account = 71)
    {
        for (; many > 0; many--) server.news.Insert(0, new News { id = Next, at = server.Now, kind = "chat", who = who, other = "", n = account, words = "hello" });
    }

    private long Next => server.news.Count == 0 ? 1 : server.news[0].id + 1;

    private async Task<GameClient> Reader()
    {
        GameClient c = new(slow, new MemoryStore(), clock);
        await c.Connect();
        Pass(c, 1_000);
        return c;
    }

    private static IEnumerable<long> Down(long from, long to)
    {
        for (; from >= to; from--) yield return from;
    }

    [Fact]
    public async Task WhoeverScrollsBackSeesFiveHundred()
    {
        Write(700);
        GameClient c = await Reader();
        Assert.Equal(Down(700, 661), c.Board.Select(n => n.id));
        Assert.Equal(0, pages); // nobody has scrolled yet
        for (int i = 0; i < 9; i++) await c.LoadOlderNews();
        Assert.Equal(Down(700, 201), c.Board.Select(n => n.id));
        Assert.Equal((5, false), (pages, c.OlderNews));
        Write(3);
        Pass(c, 10_000);
        Assert.Equal(Down(703, 204), c.Board.Select(n => n.id));
        Assert.Equal(3, c.Unread);
    }

    [Fact]
    public async Task AShortBoardHasAnEnd()
    {
        Write(39);
        GameClient c = await Reader();
        Assert.False(c.OlderNews); // all of it came at once
        Write(120);
        c = await Reader();
        for (int i = 0; i < 3; i++) await c.LoadOlderNews();
        Assert.Equal(Down(159, 1), c.Board.Select(n => n.id));
        Assert.Equal((2, false), (pages, c.OlderNews));
    }

    /// <summary>Where more has come than one answer holds, there would be a hole in the middle of what this device has.</summary>
    [Fact]
    public async Task NothingIsMissingAfterALongTime()
    {
        Write(100);
        GameClient c = await Reader();
        await c.LoadOlderNews();
        Assert.Equal((100, false), (c.Board.Count, c.OlderNews));
        Write(60);
        Pass(c, 10_000);
        Assert.Equal(Down(160, 121), c.Board.Select(n => n.id));
        await c.LoadOlderNews();
        await c.LoadOlderNews();
        Assert.Equal(Down(160, 1), c.Board.Select(n => n.id));
    }

    [Fact]
    public async Task WhatIsGoneOrHiddenStaysSoFartherBack()
    {
        Write(10);
        Write(20, "Foe", 72);
        Write(50);
        GameClient c = await Reader();
        c.Hide(72);
        slow.waits = true;
        Task page = c.LoadOlderNews(); // the server has answered, and this device has not read it yet
        slow.waits = false;
        server.news.RemoveAll(n => n.id == 5);
        server.news.Insert(0, new News { id = Next, at = server.Now, kind = "unsaid", who = "Friend", other = "", n = 5 });
        Pass(c, 10_000);
        slow.Answer();
        await page;
        Assert.Equal(Down(80, 31).Concat(Down(10, 6)).Concat(Down(4, 1)), c.Board.Select(n => n.id));
        c.HideNobody();
        Assert.Equal(79, c.Board.Count);
    }

    /// <summary>Another device has gone to another alliance. The first answer from there begins where the old board has ended, and is not all of it.</summary>
    [Fact]
    public async Task ANewAllianceGoesBackToItsBeginning()
    {
        Write(50);
        GameClient c = await Reader();
        Write(10);
        server.membership = new Membership { id = 10, name = "Others", war = "" };
        server.news.RemoveAll(n => n.id <= 40);
        await c.Connect();
        while (c.OlderNews) await c.LoadOlderNews();
        Assert.Equal(Down(60, 41), c.Board.Select(n => n.id));
    }

    [Fact]
    public async Task APageOfAnotherAllianceIsNotShown()
    {
        Write(80);
        GameClient c = await Reader();
        slow.waits = true;
        Task page = c.LoadOlderNews();
        slow.waits = false;
        server.membership = new Membership { id = 10, name = "Others", war = "" };
        server.news.RemoveRange(0, 80);
        Write(1);
        Pass(c, 60_000);
        Assert.Single(c.Board);
        slow.Answer();
        await page;
        Assert.Single(c.Board);
        await c.LoadOlderNews();
        Assert.Single(c.Board);
        Assert.False(c.OlderNews);
    }
}
