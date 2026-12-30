using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using Newtonsoft.Json;
using Xunit;

namespace Astra.Tests;

public sealed class ReminderTests
{
    private const long Second = 1_000, Minute = 60 * Second, Hour = 60 * Minute, Day = 24 * Hour, Now = 1_800_000_000_000;
    private static readonly Content Content = GoldenTests.Content;
    private readonly VillageRules rules = new(Content);

    private static Reminders.Reminder At(int kind, long inMs) => new() { kind = kind, at = Now + inMs, text = kind + ":" + inMs };

    private static List<string> Chosen(Func<int, int> any, params Reminders.Reminder[] all) => Reminders.Chosen(all.ToList(), Now, any).ConvertAll(r => r.text);

    [Fact]
    public void EachPartOfTheDayBringsOneAtMostAndTheMostUrgentKind()
    {
        Assert.Equal(new[] { "2:60000" }, Chosen(_ => 0, At(4, 40 * Second), At(2, Minute), At(3, 2 * Minute)));
        Assert.Empty(Chosen(_ => 0, At(0, 20 * Second), At(0, 31 * Day))); // back before it, or gone for good
        Reminders.Reminder[] three = { At(0, 2 * Hour), At(0, 3 * Hour), At(0, 7 * Hour) };
        Assert.Equal(three.Select(r => r.text), Enumerable.Range(0, 3).SelectMany(i => Chosen(_ => i, three)));
        // the last two parts overlap: what both of them choose comes once
        Assert.Equal(new[] { "1:" + 9 * Hour }, Chosen(_ => 0, At(1, 9 * Hour), At(4, 5 * Day)));
        Assert.Equal(4, Chosen(n => n - 1, At(0, Minute), At(0, 2 * Hour), At(0, 9 * Hour), At(0, 3 * Day)).Count);
    }

    [Fact]
    public void TheTownKnowsWhenSomethingWillBeReady()
    {
        Village v = Village.Create(Content, Now);
        v.buildings.ForEach(b => b.since = Now); // somebody has been to every tree and mine
        v.buildings.Add(new Village.Building { id = 98, type = "farm", level = 1, x = 15, y = 15, since = Now });
        List<Reminders.Reminder> All(long peace = 0) => Reminders.All(Content, rules, v, peace, Now);
        Village.Building farm = v.buildings.Find(b => b.type == "farm");
        Reminders.Reminder full = All().Single(r => r.text == "full" && r.about == "farm");
        long holds = rules.Holds(v, Content.Building("farm"), farm.level);
        Assert.Equal(holds, rules.Waiting(v, farm, full.at));
        Assert.True(rules.Waiting(v, farm, full.at - Second) < holds);

        farm.job = new Village.Job { startedAt = Now, endsAt = Now + 10 * Minute };
        Assert.DoesNotContain(All(), r => r.about == "farm" && r.text == "full");
        Assert.Equal(Now + 10 * Minute, All().Single(r => r.text == "upgraded").at);
        v.study = new Village.Study { unit = "soldier", startedAt = Now, endsAt = Now + Hour };
        Assert.Equal((Reminders.STUDIED, Now + Hour, "soldier"), All().Where(r => r.text == "studied").Select(r => (r.kind, r.at, r.about)).Single());
        v.secondStudy = new Village.Study { unit = "archer", startedAt = Now, endsAt = Now + 2 * Hour };
        Assert.Equal(new[] { (Now + Hour, "soldier"), (Now + 2 * Hour, "archer") }, All().Where(r => r.text == "studied").Select(r => (r.at, r.about)).OrderBy(r => r.at));
        Assert.DoesNotContain(All(), r => r.text == "peace");
        Assert.Equal((Now + Day - 5 * Minute, Now + Day), All(Now + Day).Where(r => r.text == "peace").Select(r => (r.at, r.until)).Single());
        Assert.All(All(), r => Assert.Equal(0, r.until)); // everything else stays true, however late the phone is with it
        Assert.Equal(Now + 5 * Day, All().Single(r => r.text == "absence").at);

        v.buildings.Add(new Village.Building { id = 99, type = "tower", level = 1, x = 21, y = 34, job = new Village.Job { startedAt = Now, endsAt = Now + Hour } });
        Assert.Contains(All(), r => r.text == "stronger" && r.about == "tower");
        List<Reminders.Reminder> ripe = All().Where(r => r.text == "ripe" && r.about == "fruittree").ToList(); // a new town has some
        Assert.NotEmpty(ripe);
        Assert.All(ripe, r => Assert.Equal(Now + Content.Thing("fruittree").rest[0] * Second, r.at));
        v.buildings.Add(new Village.Building { id = 101, type = Growth.MANUFACTORY, level = 1, x = 26, y = 36 });
        v.lines.Add(new Village.Line { material = "iron", since = Now });
        v.lines.Add(new Village.Line { material = "", since = Now });
        Reminders.Reminder slot = All().Single(r => r.about == Growth.MANUFACTORY);
        Assert.Equal((Reminders.COLLECT, "full"), (slot.kind, slot.text));
        Content.MaterialDef iron = Content.Material("iron");
        Assert.Equal(rules.manufactory.Full(v, iron), rules.manufactory.Finished(v, v.lines[0], slot.at));
        Assert.True(rules.manufactory.Finished(v, v.lines[0], slot.at - Second) < rules.manufactory.Full(v, iron));
        v.assemblies.Add(new Village.Assembly { id = 1, part = "module", count = 2, startedAt = Now, endsAt = Now + 3 * Hour });
        Assert.Equal((Reminders.STUDIED, Now + 3 * Hour, "module"), All().Where(r => r.text == "assembled").Select(r => (r.kind, r.at, r.about)).Single());

        v.queues["barracks"] = new Village.Queue { since = Now };
        Assert.All(All(), r => Assert.True(r.at > Now));
    }

    /// <summary>A Blessing raises what comes in, and once it has ended everything takes longer. "Full" is said when it is.</summary>
    [Fact]
    public void ABlessingThatEndsBeforeCountsOnlyUntilThen()
    {
        Village v = Village.Create(Content, Now);
        v.numbered = new Spots(); // as in the app's own town
        v.buildings.Add(new Village.Building { id = 98, type = "farm", level = 3, x = 15, y = 15, since = Now });
        v.buildings.Add(new Village.Building { id = 99, type = "caravan", level = 3, x = 21, y = 34, since = Now });
        long At(string what) => Reminders.All(Content, rules, v, 0, Now).Single(r => r.text == "full" && r.about == what).at;
        bool Full(string what, long at)
        {
            Village then = JsonConvert.DeserializeObject<Village>(JsonConvert.SerializeObject(v));
            rules.Settle(then, at);
            Village.Building b = then.buildings.Find(x => x.type == what);
            return rules.Waiting(then, b, at) == rules.Holds(then, Content.Building(what), b.level);
        }
        long plain = At("farm");
        v.boosts.Add(new Village.Boost { item = "b-crop-3", until = Now + 5 * Minute });
        v.boosts.Add(new Village.Boost { item = "b-trap", uses = 3 }); // ends with a number of attacks, not by the clock
        v.boosts.Add(new Village.Boost { item = "lotus", until = Now + 20 * Minute });
        string before = JsonConvert.SerializeObject(v);
        Assert.Equal(plain, At("farm")); // what has ended by then helps with nothing
        foreach (string what in new[] { "farm", "caravan" })
        {
            Assert.True(Full(what, At(what)));
            Assert.False(Full(what, At(what) - 2 * Second));
        }
        v.boosts[0].until = v.boosts[2].until = Now + 30 * Day;
        Assert.InRange(At("farm"), Now + 20 * Minute, plain - 1);
        Assert.True(Full("farm", At("farm")) && !Full("farm", At("farm") - 2 * Second)); // both last long enough
        v.boosts[0].until = Now + 5 * Minute;
        v.boosts[2].until = Now + 20 * Minute;
        Assert.Equal(before, JsonConvert.SerializeObject(v)); // only looked at
    }

    /// <summary>The Pyramids help only the Farms close to them, so two Farms of the same level are full at different times.</summary>
    [Fact]
    public void AFarmCloseToAWonderIsFullEarlier()
    {
        Village v = Village.Create(Content, Now);
        int most = Content.Building("pyramids").levels.Count;
        v.buildings.Add(new Village.Building { id = 97, type = "pyramids", level = most, x = 15, y = 15, since = Now });
        v.buildings.Add(new Village.Building { id = 98, type = "farm", level = 3, x = 20, y = 15, since = Now });
        v.buildings.Add(new Village.Building { id = 99, type = "farm", level = 3, x = 45, y = 45, since = Now });
        long[] full = Reminders.All(Content, rules, v, 0, Now).Where(r => r.text == "full" && r.about == "farm").Select(r => r.at).OrderBy(at => at).ToArray();
        Assert.Equal(2, full.Length);
        long holds = rules.Holds(v, Content.Building("farm"), 3);
        for (int i = 0; i < 2; i++)
        {
            Assert.Equal(holds, rules.Waiting(v, v.buildings.Find(b => b.id == 98 + i), full[i]));
            Assert.True(rules.Waiting(v, v.buildings.Find(b => b.id == 98 + i), full[i] - Second) < holds);
        }
    }

    /// <summary>A building of an event stands for some days. Nobody is sent to one that has left.</summary>
    [Fact]
    public void ABuildingThatLeavesIsNotSpokenOfAfterwards()
    {
        Village v = Village.Create(Content, Now);
        Village.Building house = new() { id = 98, type = "safehouse", level = 1, x = 15, y = 15, since = Now, until = Now + 7 * Day };
        v.buildings.Add(house);
        bool Told() => Reminders.All(Content, rules, v, 0, Now).Any(r => r.text == "given");
        Assert.True(Told());
        house.until = Now + 9 * Hour; // eight hours for the gift, and the phone may be one late
        Assert.True(Told());
        house.until--;
        Assert.False(Told());
    }
}
