using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using Astra.Rules;
using Astra.Sim;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;
using Xunit;

namespace Astra.Tests;

/// <summary>The files in golden/ are written by the Java tests. If these fail, the twins have come apart.</summary>
public class GoldenTests
{
    public static readonly string Root = FindRoot();
    public static readonly Content Content =
        Content.Parse(File.ReadAllText(Path.Combine(Root, "client/Assets/Astra/Resources/astra-content.json")));

    private static string FindRoot()
    {
        string d = AppContext.BaseDirectory;
        while (!Directory.Exists(Path.Combine(d, "golden"))) d = Path.GetDirectoryName(d)!;
        return d;
    }

    public sealed class GoldenBattle
    {
        public string name = "";
        public BattleRecord record = null!;
        public List<Order> orders = null!;
        public List<string> hashes = null!;
        public BattleResult result = null!;
    }

    public sealed class Step
    {
        public long now;
        public PlayerAction action = null!;
        public string code = "";
        public string digest = "";
    }

    public sealed class Run
    {
        public Village start = null!;
        public List<Step> steps = null!;
    }

    public static readonly List<GoldenBattle> Battles =
        JsonConvert.DeserializeObject<List<GoldenBattle>>(File.ReadAllText(Path.Combine(Root, "golden/battles.json")))!;

    public sealed class Changed { public JToken old = null!, now = null!, change = null!; }

    /// <summary>
    /// An app that does not know the version of a battle cannot show it. So whoever raises SIM_VERSION raises the protocol as well, in the app and in the server:
    /// then the server asks older apps to update before they get to a battle.
    /// </summary>
    [Fact]
    public void ANewBattleVersionComesWithANewProtocol()
    {
        Assert.Equal((12, 19), (Astra.Sim.BattleRecord.SIM_VERSION, Astra.Net.GameClient.Protocol));
        Assert.Contains("min-protocol: " + Astra.Net.GameClient.Protocol + "\n", File.ReadAllText(Path.Combine(Root, "server/app/src/main/resources/application.yml")));
    }

    /// <summary>What the server says has changed makes the new document out of the old one.</summary>
    [Fact]
    public void ChangesLeadToTheSame()
    {
        var all = JsonConvert.DeserializeObject<List<Changed>>(File.ReadAllText(Path.Combine(Root, "golden/changes.json")), new JsonSerializerSettings { DateParseHandling = DateParseHandling.None })!;
        Assert.True(all.Count > 300);
        foreach (Changed c in all)
        {
            JToken made = c.change.Type == JTokenType.Null ? c.old : Astra.Net.Change.Into(c.old.DeepClone(), (JObject)c.change);
            Assert.True(JToken.DeepEquals(Sorted(c.now), Sorted(made)), c.change.ToString(Formatting.None));
        }
    }

    public sealed class Packed { public string text = "", packed = ""; }
    public sealed class Wires { public string usual = ""; public List<Packed> server = null!, app = null!; }

    /// <summary>What the server packs is read here; and what is packed here is what WireTest on the server reads. With ASTRA_GOLDEN set it is written down for it.</summary>
    [Fact]
    public void PackedTextsTravelBothWays()
    {
        string file = Path.Combine(Root, "golden/wire.json");
        Wires all = JsonConvert.DeserializeObject<Wires>(File.ReadAllText(file))!;
        foreach (Packed one in all.server) Assert.Equal(one.text, Astra.Net.Wire.Read(Convert.FromBase64String(one.packed)));
        List<Packed> made = all.server.Select(s => new Packed { text = s.text, packed = Convert.ToBase64String(Astra.Net.Wire.Pack(s.text)) }).ToList();
        foreach (Packed one in made) Assert.Equal(one.text, Astra.Net.Wire.Read(Convert.FromBase64String(one.packed)));
        if (Environment.GetEnvironmentVariable("ASTRA_GOLDEN") != null)
        {
            JObject whole = JObject.Parse(File.ReadAllText(file));
            whole["app"] = JArray.FromObject(made);
            File.WriteAllText(file, whole.ToString(Formatting.Indented) + "\n");
            all.app = made;
        }
        Assert.Equal(all.app.Select(a => a.packed), made.Select(m => m.packed));
        Assert.True(Convert.FromBase64String(made[0].packed).Length < made[0].text.Length / 2, "an ordinary request gets much shorter");

        Random random = new(11);
        for (int i = 0; i < 2000; i++) // with matches of every length and distance
        {
            System.Text.StringBuilder text = new();
            while (text.Length < random.Next(1, i % 50 == 0 ? 25_000 : 900))
            {
                if (text.Length == 0 || random.Next(3) == 0) text.Append((char)random.Next(32, 400));
                else { int from = random.Next(text.Length); text.Append(text.ToString(from, Math.Min(text.Length - from, random.Next(1, 600)))); }
            }
            Assert.Equal(text.ToString(), Astra.Net.Wire.Read(Astra.Net.Wire.Pack(text.ToString())));
        }
        Assert.Equal("", Astra.Net.Wire.Read(Array.Empty<byte>()));
    }

    /// <summary>In an object the order means nothing.</summary>
    private static JToken Sorted(JToken t) => t switch
    {
        JObject o => new JObject(o.Properties().OrderBy(p => p.Name, StringComparer.Ordinal).Select(p => new JProperty(p.Name, Sorted(p.Value)))),
        JArray a => new JArray(a.Select(Sorted)),
        _ => t.DeepClone(),
    };

    internal static string Fnv(string text)
    {
        ulong h = 0xcbf29ce484222325;
        foreach (char c in text) h = (h ^ c) * 0x100000001b3;
        return h.ToString("x16");
    }

    /// <summary>V-1: the same state as the server after every single step.</summary>
    [Fact]
    public void BattlesMatchTheServerStepByStep()
    {
        Assert.True(Battles.Count >= 26);
        // the other files hold battles that were saved under the rules before these, and still have to play as they did
        List<GoldenBattle> older = JsonConvert.DeserializeObject<List<GoldenBattle>>(File.ReadAllText(Path.Combine(Root, "golden/battles-5.json")))!;
        Assert.All(older, g => Assert.Equal(BattleRecord.OLDEST, g.record.simVersion));
        List<GoldenBattle> later = JsonConvert.DeserializeObject<List<GoldenBattle>>(File.ReadAllText(Path.Combine(Root, "golden/battles-7.json")))!;
        Assert.All(later, g => Assert.Equal(7, g.record.simVersion));
        foreach (int version in new[] { 8, 9, 10, 11 })
        {
            List<GoldenBattle> last = JsonConvert.DeserializeObject<List<GoldenBattle>>(File.ReadAllText(Path.Combine(Root, $"golden/battles-{version}.json")))!;
            Assert.All(last, g => Assert.Equal(version, g.record.simVersion));
            later.AddRange(last);
        }
        foreach (GoldenBattle g in Battles.Concat(older).Concat(later))
        {
            Battle b = new(g.record);
            int next = 0, step = 0;
            Assert.Equal(g.hashes[0], Battle.Hex(b.Hash()));
            while (!b.Ended())
            {
                while (next < g.orders.Count && g.orders[next].tick <= b.Tick()) b.Give(g.orders[next++]);
                b.Step();
                step++;
                Assert.True(g.hashes[step] == Battle.Hex(b.Hash()), $"{g.name} differs first at step {step}");
            }
            Assert.Equal(g.hashes.Count - 1, step);
            Assert.Equal(JsonConvert.SerializeObject(g.result), JsonConvert.SerializeObject(b.Result()));
        }
    }

    /// <summary>What the trial on a phone relies on: it passes here, and it finds the exact step of a difference.</summary>
    [Fact]
    public void TheTrialFindsTheFirstDifference()
    {
        var battles = JsonConvert.DeserializeObject<List<Trial.GoldenBattle>>(File.ReadAllText(Path.Combine(Root, "golden/battles.json")))!;
        Assert.All(battles, b => Assert.Equal(-1, b.FirstDifference()));
        battles[3].hashes[120] = "0";
        Assert.Equal(120, battles[3].FirstDifference());
    }

    [Theory]
    [InlineData(10)]
    [InlineData(200)]
    [InlineData(800)]
    public void TheTrialsCrowdStaysOnItsFeet(int people)
    {
        var battles = JsonConvert.DeserializeObject<List<Trial.GoldenBattle>>(File.ReadAllText(Path.Combine(Root, "golden/battles.json")))!;
        (BattleRecord record, List<Order> orders) = Trial.Crowd.Make(Trial.GoldenBattle.Largest(battles), people, 60);
        BattleRunner r = new(record, orders);
        for (int i = 0; i < 590; i++) r.Advance(0.1);
        Assert.False(r.battle.Ended());
        Assert.Equal(people, r.battle.units.Count(u => u.side == Battle.ATTACKER && u.Alive()));
    }

    /// <summary>Counted once more with the rules themselves, on a town that has everything which makes room.</summary>
    [Fact]
    public void TheTrialGoesUpToTheLargestArmyThereIs()
    {
        VillageRules rules = new(Content);
        Village v = Village.Create(Content, 1_800_000_000_000);
        v.buildings.Clear();
        foreach (Content.BuildingDef b in Content.buildings)
            for (int i = 0; i < b.maxByEra.Last(); i++) v.buildings.Add(new Village.Building { id = v.nextId++, type = b.id, level = b.levels.Count });
        foreach (Content.SubjectDef s in Content.growth.subjects.Where(s => s.most > 0)) v.learned[s.id] = s.most;
        foreach (Content.LawDef l in Content.laws.laws) v.laws[l.id] = Content.laws.most;
        foreach (Content.CoalitionDef c in Content.coalitions.Where(c => c.side == "attack").OrderByDescending(c => c.levels.Last().count).Take(rules.goods.CoalitionRoom(v))) v.formed.Add(c.id);
        int most = Content.nations.Max(n =>
        {
            v.nation = n.id;
            int trained = Content.units.Where(u => u.trainable).GroupBy(u => VillageRules.Quarters(u.facility)).Sum(hall => hall.Max(u => rules.Capacity(v, hall.Key) / rules.SpaceOf(v, u.id) * (1 + u.cargoCount + rules.growth.Sum(v, "cargo:" + u.id, false) + rules.growth.Sum(v, "survivor:" + u.id, false))));
            int donated = (rules.GuestRoom(v) + Content.alliances.Perk(Content.alliances.levels.Count, "guests")) / Content.units.Where(u => u.trainable).Min(u => u.space) + v.formed.Sum(id => Content.coalitions.Find(c => c.id == id).levels.Last().count);
            int called = new[] { Goods.STRONGHOLD, "waracademy", "mercenarycamp" }.Sum(house =>
                Content.tactics.Where(t => t.kind == "troops" && t.facility == house).Max(t => rules.Capacity(v, house) / t.space * t.amounts.Last()));
            int lent = Content.buildings.Where(b => b.power != "").Select(b => Content.Tactic(b.power)).Where(t => t.kind == "troops").Sum(t => t.amounts.Last() + t.alsoCount); // by the wonders
            return trained + donated + called + lent;
        });
        int largest = Trial.Crowd.Largest(Content);
        Assert.Equal(most + Content.growth.commanders.Count + 1 + rules.growth.Sum(v, "most:generals", false), largest); // whoever leads, and other generals
        Assert.Equal(largest, Trial.Crowd.Steps(largest).Last());
        Assert.InRange(largest, 351, 800); // what TheTrialsCrowdStaysOnItsFeet covers; the number stands in docs/PHONE_TRIAL.md
        Assert.Contains("the largest army, " + largest + " people", File.ReadAllText(Path.Combine(Root, "docs/PHONE_TRIAL.md")));
    }

    [Fact]
    public void TheTrialJudgesByTheLimitsOfTheResearch()
    {
        List<float> even = Enumerable.Repeat(16.7f, 1000).ToList();
        Assert.True(Trial.Measures.Smooth(even, 60));
        Assert.False(Trial.Measures.Smooth(even.Concat(Enumerable.Repeat(34f, 60)).ToList(), 60));
        Assert.False(Trial.Measures.Smooth(even.Concat(new[] { 120f, 130f }).ToList(), 60));
        Assert.Equal(95, Trial.Measures.Percentile(Enumerable.Range(1, 100).Select(i => (float)i), 0.95f));
        (float slope, float upper) = Trial.Measures.Growth(Enumerable.Range(0, 20).Select(i => 500 + i * 0.5f).ToList());
        Assert.Equal(0.5f, slope, 3);
        Assert.InRange(upper, 0.49f, 0.51f);
        Assert.True(Trial.Measures.IsWeak(2800, 8));
        Assert.False(Trial.Measures.IsWeak(3700, 8));
    }

    [Fact]
    public void VillageRulesMatchTheServerActionByAction()
    {
        var runs = JsonConvert.DeserializeObject<List<Run>>(File.ReadAllText(Path.Combine(Root, "golden/rules.json")))!;
        VillageRules rules = new(Content);
        Assert.Equal(Village.Create(Content, 1_800_000_000_000).Digest(), runs[0].start.Digest());
        foreach ((Village v, List<Step> run) in runs.Select(r => (r.start, r.steps)))
        {
            v.numbered = new Spots();
            for (int i = 0; i < run.Count; i++)
            {
                string code = rules.Apply(v, run[i].action, run[i].now);
                Assert.True(run[i].code == code, $"step {i} {run[i].action.type}: server {run[i].code}, client {code}");
                Assert.True(run[i].digest == Fnv(v.Digest()), $"step {i} {run[i].action.type}: state differs");
            }
        }
    }

    /// <summary>V-2 and replay speed: frame rate, stalls and fast forward decide when a step is computed, not what is in it.</summary>
    [Fact]
    public void FrameRateDoesNotMatter()
    {
        foreach (GoldenBattle g in Battles.Take(6))
        {
            foreach ((string name, Func<int, double> frame, Func<int, double> speed) in new (string, Func<int, double>, Func<int, double>)[]
            {
                ("3 per second", _ => 1 / 3.0, _ => 1), ("15 per second", _ => 1 / 15.0, _ => 1), ("30 per second", _ => 1 / 30.0, _ => 1),
                ("60 per second", _ => 1 / 60.0, _ => 1), ("120 per second", _ => 1 / 120.0, _ => 1),
                ("stalls of up to 2 s", i => i % 50 == 0 ? 2.0 : 1 / 45.0, _ => 1), ("a rate that jumps", i => 1 / (15.0 + i * 37 % 100), _ => 1),
                ("twice as fast", _ => 1 / 60.0, _ => 2), ("four times as fast", _ => 1 / 60.0, _ => 4),
                ("paused again and again", _ => 1 / 60.0, i => i / 200 % 3 == 0 ? 0 : 1), ("every speed in turn", _ => 1 / 30.0, i => new[] { 1, 2, 4, 0 }[i / 60 % 4]),
            })
            {
                BattleRunner r = new(g.record, g.orders);
                for (int i = 0; !r.battle.Ended(); i++) r.Advance(frame(i), speed(i));
                BattleResult seen = r.battle.Result();
                Assert.True(g.result.hash == seen.hash && g.result.ticks == seen.ticks && g.result.stars == seen.stars, $"{g.name} at {name}");
            }
        }
    }

    /// <summary>What a player did live, computed again from the recorded orders, is the same battle.</summary>
    [Fact]
    public void LiveBattleEqualsItsRecomputation()
    {
        GoldenBattle g = Battles[4];
        BattleRunner live = new(g.record);
        Random hand = new(3);
        for (int i = 0; !live.battle.Ended(); i++)
        {
            if (hand.Next(4) == 0) live.Give(Order.DEPLOY, hand.Next(g.record.army.Count), 700, hand.Next(39_000));
            if (hand.Next(90) == 0) live.Give(Order.INVOKE, 0, 20_000, 20_000);
            live.Advance(hand.NextDouble() / 20);
        }
        Assert.True(live.orders.Count > 5);
        Assert.Equal(live.battle.Result().hash, Battle.Run(g.record, live.orders).hash);
    }

    /// <summary>A missile is announced a flight ahead of its blow, in the battle as in the replay, and is an order like any other when it arrives.</summary>
    [Fact]
    public void WhatIsSentArrivesAfterItsFlight()
    {
        GoldenBattle g = Battles.First(b => b.record.tactics.Any(t => t.kind == "damage"));
        int slot = g.record.tactics.FindIndex(t => t.kind == "damage");
        List<(int, int)> Heard(BattleRunner r)
        {
            List<(int, int)> heard = new();
            r.Announced += o =>
            {
                if (o.kind == Order.INVOKE) heard.Add((r.battle.Tick(), o.tick));
            };
            return heard;
        }
        const int ready = 350; // frames, for no missile is ready in the first ten seconds
        BattleRunner live = new(g.record);
        List<(int, int)> seen = Heard(live);
        for (int i = 0; i < 6; i++) live.Give(Order.DEPLOY, 0, 700, 20_000);
        for (int i = 0; !live.battle.Ended(); i++)
        {
            if (i == ready) live.Send(Order.INVOKE, slot, 20_000, 20_000);
            Assert.Equal(i >= ready && live.orders.All(o => o.kind != Order.INVOKE) ? 1 : 0, live.OnTheWay(slot));
            live.Advance(1 / 30.0);
        }
        Order blow = live.orders.Single(o => o.kind == Order.INVOKE);
        Assert.Equal(new[] { (blow.tick - BattleRunner.Flight, blow.tick) }, seen);

        BattleRunner again = new(g.record, live.orders);
        List<(int, int)> then = Heard(again);
        again.RunToEnd();
        Assert.Equal(seen, then);
        Assert.Equal(live.battle.Result().hash, again.battle.Result().hash);

        BattleRunner late = new(g.record); // the battle is over before it comes down
        late.Give(Order.DEPLOY, 0, 700, 20_000);
        for (int i = 0; i < 12; i++) late.Advance(1);
        late.Send(Order.INVOKE, slot, 20_000, 20_000);
        late.Give(Order.RETREAT, 0, 0, 0);
        late.RunToEnd();
        Assert.DoesNotContain(late.orders, o => o.kind == Order.INVOKE);
    }

    /// <summary>One tap brings everybody whom allies have donated. The rules know only orders for one of them each, so the server and a replay come to the same battle.</summary>
    [Fact]
    public void DonatedTroopsComeWithOneTap()
    {
        BattleRecord record = JsonConvert.DeserializeObject<BattleRecord>(JsonConvert.SerializeObject(Battles[4].record))!;
        int own = record.army.Count;
        record.army.Add(new BattleRecord.ArmySlot { stat = record.army[0].stat, count = 30, guest = true, from = "Friend" });
        record.army.Add(new BattleRecord.ArmySlot { stat = record.army[0].stat, count = 4, guest = true }); // a coalition has sent these: they are no gift
        record.army.Add(new BattleRecord.ArmySlot { stat = record.army[1].stat, count = 12, guest = true, from = "Neighbor" });
        BattleRunner live = new(record);
        Assert.Equal(new[] { own, own + 2 }, live.guests);
        BattleRecord.StructureStat center = record.structures.Find(s => s.kind == "core")!;
        Assert.False(live.Give(BattleRunner.GUESTS, 0, center.x * 1000 + 1000, center.y * 1000 + 1000)); // nobody lands on a house
        Assert.Empty(live.orders);
        Assert.True(live.Give(BattleRunner.GUESTS, 0, 700, 20_000));
        Assert.Equal(new[] { 0, 4, 0 }, live.battle.armyLeft.Skip(own));
        Assert.Equal(record.army.Take(own).Select(a => a.count), live.battle.armyLeft.Take(own));
        Assert.Equal(42, live.orders.Count(o => o.kind == Order.DEPLOY && o.tick == 0));
        Assert.True(live.orders.Select(o => (o.x, o.y)).Distinct().Count() > 20); // side by side, not in one spot
        Assert.All(live.orders, o => Assert.InRange(Math.Sqrt(Math.Pow(o.x - 700, 2) + Math.Pow(o.y - 20_000, 2)), 0, 2_500));
        Assert.False(live.Give(BattleRunner.GUESTS, 0, 700, 20_000)); // there is nobody left
        live.RunToEnd();
        Assert.Equal(live.battle.Result().hash, Battle.Run(record, live.orders).hash);
        Assert.False(new BattleRunner(record, live.orders).Give(BattleRunner.GUESTS, 0, 700, 20_000));
    }

    /// <summary>V-3 on this side too.</summary>
    [Fact]
    public void LoadingOrderDoesNotMatter()
    {
        GoldenBattle g = Battles[9];
        BattleRecord copy = JsonConvert.DeserializeObject<BattleRecord>(JsonConvert.SerializeObject(g.record))!;
        copy.structures.Reverse();
        Assert.Equal(g.result.hash, Battle.Run(copy, g.orders).hash);
    }
}
