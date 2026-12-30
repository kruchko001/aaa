using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Text.RegularExpressions;
using Astra.Art;
using Astra.Net;
using Astra.Rules;
using Newtonsoft.Json.Linq;
using Xunit;

/// <summary>A test that opens the pictures and sounds themselves. The public repository does not have them: there it is skipped, and says so.</summary>
public sealed class PictureFactAttribute : FactAttribute
{
    public PictureFactAttribute()
    {
        DirectoryInfo d = new(AppContext.BaseDirectory);
        while (!Directory.Exists(Path.Combine(d.FullName, "golden"))) d = d.Parent;
        if (!Directory.Exists(Path.Combine(d.FullName, "client/Assets/Astra/Bundled"))) Skip = "the pictures and sounds are not here";
    }
}

/// <summary>Finds missing pictures and words before a player does.</summary>
public class AssetTests
{
    private static readonly string Root = FindRoot();
    private static readonly string Client = Path.Combine(Root, "client/Assets/Astra");
    private static readonly string Sources = string.Join("\n",
        Directory.GetFiles(Path.Combine(Client, "Game"), "*.cs", SearchOption.AllDirectories).Select(File.ReadAllText));
    private static readonly Content Data = Content.Parse(File.ReadAllText(Path.Combine(Client, "Resources/astra-content.json")));
    private static readonly ArtBook Book = Painted(ArtBook.Parse(File.ReadAllText(Path.Combine(Client, "Resources/art.json"))));

    private static ArtBook Painted(ArtBook book)
    {
        book.ages = PaintedAges.Of(Data);
        return book;
    }

    /// <summary>There is a picture for every level, or one for every age up to the last: then the first level that can be built has one as well.</summary>
    private static void Enough(string role, int pictures)
    {
        int[] ages = Book.ages[role.Split('@')[0]];
        Assert.True(pictures == ages.Length || pictures >= 1 && pictures <= 18, role + " has " + pictures);
        Assert.All(Enumerable.Range(1, ages.Length), level => Assert.InRange(Book.Picture(role, level, pictures), 1, pictures));
        if (ages.Last() == Data.eras.Count) Assert.Equal(pictures, Book.Picture(role, ages.Length, pictures)); // the best level looks like the last one
    }
    private static readonly HashSet<string> Keys = File.ReadAllLines(Path.Combine(Client, "Resources/texts-en.txt"))
        .Where(l => l.Contains('=') && l[0] != '#').Select(l => l.Substring(0, l.IndexOf('=')).Trim()).ToHashSet();
    /// <summary>Several files with a number at the end are one sound that is not always the same.</summary>
    private static readonly HashSet<string> Sounds = (Directory.Exists(Path.Combine(Client, "Bundled/Sound")) ? Directory.GetFiles(Path.Combine(Client, "Bundled/Sound"), "*.ogg") : [])
        .Select(f => Regex.Replace(Path.GetFileNameWithoutExtension(f), @"-\d+$", "")).ToHashSet();

    private static string FindRoot()
    {
        DirectoryInfo d = new(AppContext.BaseDirectory);
        while (!Directory.Exists(Path.Combine(d.FullName, "golden"))) d = d.Parent;
        return d.FullName;
    }

    /// <summary>Every name and description of the game data comes in the player's language, and nothing the rules go by is changed.</summary>
    [Fact]
    public void EveryNameIsTranslated()
    {
        string tool = File.ReadAllText(Path.Combine(Root, "content/languages.py")); // it gives the same texts to the translators
        Assert.Equal(Words.Read.OrderBy(w => w), Regex.Matches(Regex.Match(tool, "READ = \\{(.*?)\\}").Groups[1].Value, "\\w+").Select(m => m.Value).OrderBy(w => w));
        List<string> read = new(), others = new();
        void Walk(JToken t, string field)
        {
            foreach (JToken inner in t.Children())
                if (inner is not JProperty p) Walk(inner, field);
                else if (p.Name != "bots") Walk(p.Value, p.Name); // the server sends these names by itself
            if (t.Type == JTokenType.String && (string)t != "") (Words.Read.Contains(field) ? read : others).Add((string)t);
        }
        Walk(JToken.Parse(File.ReadAllText(Path.Combine(Client, "Resources/astra-content.json"))), "");
        int all = read.Count;
        Dictionary<string, string> words = read.Concat(others).Distinct().ToDictionary(w => w, w => "~" + w);
        Content content = Content.Parse(File.ReadAllText(Path.Combine(Client, "Resources/astra-content.json")));
        Words.Into(content, words);
        read.Clear();
        others.Clear();
        Walk(JToken.FromObject(content), "");
        Assert.Equal(all, read.Count);
        Assert.Empty(read.Where(w => w[0] != '~' || w[1] == '~'));
        Assert.Empty(others.Where(w => w[0] == '~'));
        foreach (string file in Directory.GetFiles(Path.Combine(Root, "server/core/src/main/resources"), "words-*.json"))
            Assert.DoesNotContain(JObject.Parse(File.ReadAllText(file)).Properties(), p => ((string)p.Value).Contains('\\')); // "\s" is for the translators
    }

    [Fact]
    public void EveryRoleHasAPicture()
    {
        IEnumerable<string> roles = Data.buildings.Select(b => "building/" + b.id).Concat(Data.units.Select(u => "unit/" + u.id))
            .Concat(Data.resources.Select(r => "sign/" + r.id)).Append("sign/fragments").Append("sign/goods")
            .Concat(Data.currencies.Select(c => "sign/" + c.id)).Concat(Data.items.Where(i => i.builds == "").Select(i => "sign/" + (i.directive != "" ? i.directive : i.sign != "" ? i.sign : i.id))).Concat(Data.laws.laws.Select(l => "sign/" + l.id)).Concat(Data.coalitions.Select(c => "sign/" + c.id))
            .Concat(Data.tactics.Where(t => t.kind == "troops").Select(t => "unit/" + t.unit))
            .Concat(Data.drones.directives.Select(d => "sign/" + d.id)).Append("unit/drone")
            .Concat(Data.land.things.Where(t => t.group != "" && t.id != "drop").Select(t => Book.Shown("thing/" + t.id))).Concat(new[] { "scene/drop", "scene/emissary" })
            .Concat(Data.buildings.Where(b => b.ruin).Select(b => "scene/" + b.id + "ruin"))
            .Concat(Data.growth.finds.Select(f => "sign/" + f.id)).Concat(Data.council.duties.Select(d => "sign/duty-" + d.id)).Concat(Data.manufactory.munitions.Select(g => "sign/" + g.id))
            .Concat(Data.leagues.Select(l => "sign/league-" + l.id)).Concat(Enumerable.Range(1, Data.alliances.divisions.Count).Select(i => "sign/glory-" + i))
            .Concat(Regex.Matches(Sources, "\"((?:building|unit|scene|sign|thing)/[a-z-]*[a-z])\"").Select(m => m.Groups[1].Value));
        roles = roles.Append("sign/heal").Append("sign/storm").Append("sign/rally").Distinct().ToList();
        Assert.Empty(roles.Where(r => !Catalogue.Has(r) && !Book.looks.ContainsKey(r) && !Book.icons.ContainsKey(r)));
        // what the player sees most is painted, not generated
        Assert.Empty(roles.Where(r => (r.StartsWith("building/") || r.StartsWith("unit/") || r.StartsWith("thing/")) && !(Book.looks.ContainsKey(r) && Book.icons.ContainsKey(r))));
        Assert.Empty(roles.Where(r => r.StartsWith("sign/") && !Book.icons.ContainsKey(r)));
    }

    [Theory] // operators can send new data to an app that was built before it
    [InlineData("building/spaceport", 4)]
    [InlineData("building/kiosk", 2)]
    [InlineData("building/kiosk", 3)]
    [InlineData("unit/robot", 1)]
    [InlineData("sign/plasma", 1)]
    [InlineData("sign/league-21", 1)]
    [InlineData("sign/glory-9", 1)]
    public void WhatIsNewerThanTheAppStillHasAPicture(string role, int size)
    {
        Assert.False(Book.icons.ContainsKey(role) || Catalogue.Has(role));
        string shown = Book.Shown(role, size);
        Assert.True(Book.icons.ContainsKey(shown), role + " is shown as " + shown);
        Assert.Equal(role.Substring(0, role.IndexOf('/')), shown.Substring(0, shown.IndexOf('/')));
        Assert.True(role.StartsWith("sign/") || Book.Of(shown, 40) != null);
        if (role.Contains('-')) Assert.StartsWith(role.Substring(0, role.IndexOf('-') + 1), shown);
        foreach (string known in new[] { "building/castle", "unit/archer", "sign/food", "scene/site" }) Assert.Equal(known, Book.Shown(known));
    }

    [Fact]
    public void EveryNationHasALookOfItsOwn()
    {
        HashSet<string> seen = new();
        foreach (Content.NationDef n in Data.nations)
        {
            string unit = Book.Role("unit/" + n.special.replaces, n.id);
            Assert.EndsWith("@" + n.id, unit);
            Enough(unit, Book.looks[unit].Count);
            Enough(unit, Book.icons[unit].Length);
            // the whole row counts: in the pack Greeks and French ride the same horses until they have tanks
            Assert.True(seen.Add(string.Join(" ", Book.looks[unit].Select(l => l.clips["idle_se"].frames[0]))), n.id + " looks like another nation");
            string home = Book.Role("building/towncenter", n.id);
            Assert.EndsWith("@" + n.id, home);
            Enough(home, Book.looks[home].Count);
        }
        Assert.Equal("unit/supplywagon", Book.Role("unit/supplywagon", "rome"));
        Assert.Equal("unit/soldier", Book.Role("unit/soldier", ""));
        // a look under a name nobody has would never be seen
        string[] corners = { "ne", "nw", "sw" }; // the sides of a bastion
        Assert.Empty(Book.looks.Keys.Where(r => r.Contains('@') && Data.Nation(r.Substring(r.IndexOf('@') + 1)) == null && !corners.Any(c => r == "building/bastion@" + c)));
        Assert.All(corners, c => Enough("building/bastion@" + c, Book.looks["building/bastion@" + c].Count));
    }

    /// <summary>In every age: whatever a nation builds, trains or wears in its own way has a look and a small picture for each level.</summary>
    [Fact]
    public void NothingOfANationIsMissingInAnyAge()
    {
        string[] styled = { "towncenter", "house", "temple", "vault", "market", "library" };
        foreach (Content.NationDef n in Data.nations)
        {
            Assert.Equal(styled.OrderBy(b => b), Book.looks.Keys.Where(r => r.StartsWith("building/") && r.EndsWith("@" + n.id)).Select(r => r.Substring(9, r.IndexOf('@') - 9)).OrderBy(b => b));
            foreach (string role in Book.looks.Keys.Where(r => r.EndsWith("@" + n.id) && r != "unit/folk@" + n.id))
            {
                string id = role.Substring(role.IndexOf('/') + 1, role.IndexOf('@') - role.IndexOf('/') - 1);
                int levels = Data.Unit(id)?.levels.Count ?? Data.Building(id).levels.Count;
                Enough(role, Book.looks[role].Count);
                Enough(role, Book.icons[role].Length);
                for (int level = 1; level <= levels; level++)
                {
                    ArtBook.Look look = Book.Of(role, level), common = Book.Of("unit/" + id, level);
                    Assert.True(Book.Sheets(look).Any(), role + " " + level);
                    if (Data.Unit(id) != null) Assert.Equal(common.clips.Keys.OrderBy(k => k), look.clips.Keys.OrderBy(k => k)); // whatever the others can do it can do too
                }
            }
        }
    }

    [PictureFact]
    public void TheArtBookIsWhole()
    {
        Assert.False(string.IsNullOrEmpty(Book.source) || string.IsNullOrEmpty(Book.licence));
        List<(int w, int h)> sheets = Book.sheets.Select((_, i) => Book.File(i)).Select(s =>
        {
            byte[] head = new byte[24];
            using FileStream f = File.OpenRead(Path.Combine(Client, "Bundled", s));
            f.ReadExactly(head);
            return ((head[18] << 8) + head[19], (head[22] << 8) + head[23]);
        }).ToList();
        // Unity leaves other sizes with mipmaps uncompressed and says nothing: five times the memory on a phone
        Assert.All(sheets, s => Assert.True(int.IsPow2(s.w) && int.IsPow2(s.h), s.ToString()));
        foreach (float[] f in Book.frames)
        {
            Assert.Equal(7, f.Length);
            (int w, int h) = sheets[(int)f[0]];
            Assert.True(f[1] >= 0 && f[2] >= 0 && f[3] > 0 && f[4] > 0 && f[1] + f[3] <= w && f[2] + f[4] <= h);
        }
        HashSet<string> game = Data.land.things.Where(Land.Hunted).Select(t => "thing/" + t.id).ToHashSet();
        // The sheets of the world have the cloth in their opacity. In a window such a picture would be half transparent, and an ordinary one in the world would be all cloth
        Assert.Equal(Book.sheets.Length, Book.world.Length);
        Assert.Equal(new[] { "foe", "own" }, Book.sides.Keys.OrderBy(side => side));
        Assert.InRange(Book.full, 0.5f, 0.9f);
        Assert.All(Book.icons, i => Assert.All(i.Value, f => Assert.False(Book.world[(int)Book.frames[f][0]], i.Key)));
        // what flies and bursts wears nobody's colours
        void Exists(string role, int frame) => Assert.True(frame >= 0 && frame < Book.frames.Length && Book.world[(int)Book.frames[frame][0]] != role.StartsWith("fx/"), role);
        foreach ((string role, List<ArtBook.Look> levels) in Book.looks)
            foreach (ArtBook.Look l in levels)
            {
                string[] moves = role.StartsWith("unit/") ? new[] { "idle", "walk", "attack" } : game.Contains(role) ? new[] { "idle", "walk", "run", "die" } : Array.Empty<string>();
                foreach (string move in moves)
                    foreach (string side in new[] { "_ne", "_e", "_se" }) Assert.True(l.clips.ContainsKey(move + side), role + " " + move + side);
                if (l.cells != null) Assert.All(l.cells, f => Exists(role, f));
                if (l.clips == null) Exists(role, l.body);
                else
                    foreach (ArtBook.Clip c in l.clips.Values)
                    {
                        Assert.True(c.fps > 0 && c.frames.Length > 0, role);
                        Assert.All(c.frames, f => Exists(role, f));
                    }
                Assert.All(new[] { l.ground, l.sprung, l.rest, l.left, l.right, l.corner, l.leftOpen, l.rightOpen, l.behind, l.ripe }, f => Assert.True(f >= -1 && f < Book.frames.Length, role));
                if (l.top == null) continue;
                Assert.Equal(9, l.top.Length);
                Assert.All(l.top, f => Exists(role, f));
            }
        foreach (Content.BuildingDef b in Data.buildings) Enough("building/" + b.id, Book.looks["building/" + b.id].Count);
        foreach (Content.BuildingDef b in Data.buildings) Enough("building/" + b.id, Book.icons["building/" + b.id].Length);
        Assert.All(Book.looks["building/spiketrap"], l => Exists("spiketrap", l.sprung));
        Assert.All(Book.looks["building/gate"], l => Assert.All(new[] { l.left, l.right, l.leftOpen, l.rightOpen }, f => Exists("gate", f)));
        Assert.All(Book.looks["building/bastion"], l => Exists("bastion", l.rest));
        foreach (string side in new[] { "", "@ne", "@nw", "@sw" }) Assert.All(Book.looks["building/bastion" + side], l => Exists("bastion", l.behind));
        Assert.All(Book.looks["building/road"], l => Assert.Equal(10, l.road.Length));
        Assert.All(Book.looks["building/road"], l => Assert.All(l.road, f => Exists("road", f)));
        foreach (string tree in new[] { "building/fruittree", "building/goldmine" }) Assert.All(Book.looks[tree], l => Exists(tree, l.ripe));
        // used once, it looks like the next level of the same thing
        foreach (Content.ThingDef t in Data.land.things.Where(t => t.uses > 1)) Assert.Equal(t.uses, Book.looks[Book.Shown("thing/" + t.id)].Count);
        Assert.All(Book.looks["building/wall"], l => Assert.All(new[] { l.left, l.right, l.corner }, f => Exists("wall", f)));
    }

    /// <summary>
    /// A finger chooses what it sees: the list knows of every picture of a building where something is painted. A building is hit in its middle, and not in the empty corners beside its roof, where its
    /// neighbours behind it are seen.
    /// </summary>
    [Fact]
    public void AFingerHitsWhatIsPainted()
    {
        int corners = 0, all = 0;
        foreach (ArtBook.Look l in Book.looks.Where(l => l.Key.StartsWith("building/") || l.Key.StartsWith("scene/site")).SelectMany(l => l.Value))
            foreach (int frame in new[] { l.body, l.behind, l.sprung, l.left, l.right, l.corner, l.leftOpen, l.rightOpen }.Concat(l.top ?? Array.Empty<int>()).Where(f => f >= 0))
            {
                float[] f = Book.frames[frame];
                Assert.Equal(48, Convert.FromBase64String(Book.edges[frame]).Length);
                bool At(float across, float up) => Book.Hits(frame, f[5] + f[3] * across, f[6] + f[4] * up);
                int hit = Enumerable.Range(0, 400).Count(i => At((i % 20 + 0.5f) / 20, (i / 20 + 0.5f) / 20));
                Assert.InRange(hit, 20, 400);
                Assert.False(At(-0.01f, 0.5f) || At(1.01f, 0.5f) || At(0.5f, -0.01f) || At(0.5f, 1.01f));
                if (frame != l.body || f[3] < 200) continue;
                all++;
                if (!At(0.03f, 0.97f)) corners++;
            }
        Assert.InRange(corners, all * 0.95, all);
        int town = Book.looks["building/towncenter"][0].body;
        Assert.True(Book.Hits(town, 0, 0));
    }

    /// <summary>
    /// The troops of a town stand on the ground of their hall and before its house, whatever that looks like in this age. In a few ages the row at the house touches the
    /// foot of its wall, so the finger's coarse grid is asked a little further away from the house.
    /// </summary>
    [Fact]
    public void TroopsStandInFrontOfTheirHouse()
    {
        const float Foot = 0.6f;
        foreach (string id in Yard.Halls)
        {
            Yard yard = Yard.Of(id);
            float half = Data.Building(id).size / 2f;
            Assert.All(Book.looks["building/" + id], l => Assert.True(Book.Hits(l.body, (yard.house.x - yard.house.z) * 56, (yard.house.x + yard.house.z) * 42 + 30), id + " burns beside its house"));
            for (int many = 1; many <= yard.Room(false); many++)
                foreach ((float x, float z) in Enumerable.Range(0, many).Select(i => yard.Place(i, many)))
                {
                    Assert.True(Math.Abs(x) < half && Math.Abs(z) < half, id + " has no ground at " + x + " " + z);
                    if (id == Land.CAMP) continue; // there is no house, its picture is the yard
                    Assert.All(Book.looks["building/" + id], l => Assert.False(Book.Hits(l.body, (x - z + Foot) * 56, (x + z - Foot) * 42), id + ": somebody stands on the house, at " + x + " " + z));
                }
        }
        // an army that was hired is one thing in the stock: how many stand there for it, and how good they are, is the first number of each list
        Assert.All(Data.tactics.Where(t => t.unit.Length > 0 && Yard.Of(t.facility) != null), t => Assert.True(t.amounts.Count > 0 && t.unitLevels.Count > 0, t.id));
    }

    [Fact]
    public void TheTroopsInAYardCloseUp()
    {
        Yard yard = Yard.Of("barracks");
        (float x, float z) first = yard.Place(0, 1);
        Assert.Equal(first, yard.Place(0, 5)); // five side by side
        Assert.Equal(first, yard.Place(5, 6)); // the sixth begins a new row at the house, and the others make room for it
        Assert.Equal(first.z - 0.6f, yard.Place(0, 6).z, 0.001f);
        Assert.Equal(yard.Place(0, 5), yard.Place(5, 10));
        Assert.Equal((20, 10), (yard.Room(false), yard.Room(true)));

        Assert.Equal(new[] { 3, 1, 9 }, Yard.Shares(new[] { 3, 1, 9 }, 20)); // there is room for everybody
        int[] some = Yard.Shares(new[] { 100, 1, 30, 7 }, 20);
        Assert.Equal(20, some.Sum());
        Assert.True(some[0] > some[2] && some[2] > some[3] && some[1] == 1, string.Join(" ", some));
        Assert.Equal(1, Yard.Shares(new[] { 2, 2, 5 }, 1).Sum());
        Assert.Equal(0, Yard.Shares(new[] { 4 }, 0).Sum());
        Assert.Empty(Yard.Shares(new int[0], 5));
    }

    /// <summary>Pieces of wall that are chosen together go one after the other, and the rules have to find the new tile of each empty.</summary>
    [Fact]
    public void PiecesOfWallGoTogether()
    {
        const long Now = 1_800_000_000_000;
        VillageRules rules = new(Data);
        Village v = Village.Create(Data, Now);
        v.land = new(Enumerable.Range(0, rules.PlotsAcross() * rules.PlotsAcross()));
        Content.BuildingDef wall = Data.Building("wall");
        bool Free(int x, int y) => rules.Free(v, wall, 0, x, y, 0);
        (int x, int y) at = (from x in Enumerable.Range(4, 52) from y in Enumerable.Range(4, 52) where Enumerable.Range(0, 81).All(i => Free(x + i % 9 - 4, y + i / 9 - 4)) select (x, y)).First();
        (int x, int y)[] row = { at, (at.x + 1, at.y), (at.x - 1, at.y), (at.x + 2, at.y), (at.x + 2, at.y + 1) };
        int first = v.buildings.Max(b => b.id) + 1;
        for (int i = 0; i < row.Length; i++) v.buildings.Add(new Village.Building { id = first + i, type = "wall", level = 1, x = row[i].x, y = row[i].y });
        (int, int)[] Stand() => v.buildings.Where(b => b.id >= first).OrderBy(b => b.id).Select(b => (b.x, b.y)).ToArray();

        Assert.Equal(new[] { row[1], row[2] }, Walls.Beside(row.Take(1).ToList(), row));
        Assert.Equal(new[] { row[3] }, Walls.Beside(row.Take(3).ToList(), row));
        Assert.Empty(Walls.Beside(row, row));

        List<Func<(int x, int y), (int x, int y)>> ways = new() { t => Walls.Turned(t, at, 1), t => Walls.Turned(t, at, 3) };
        foreach ((int x, int y) by in new[] { (1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1), (2, 0), (-2, -1) }) ways.Add(t => (t.x + by.x, t.y + by.y));
        foreach (Func<(int x, int y), (int x, int y)> way in ways)
        {
            for (int i = 0; i < row.Length; i++) (v.At(first + i).x, v.At(first + i).y) = row[i];
            (int x, int y)[] to = row.Select(way).ToArray();
            foreach (int i in Walls.Order(row, to, Free)!)
                if (to[i] != row[i]) Assert.Equal(VillageRules.OK, rules.Apply(v, new PlayerAction { type = "move", building = first + i, x = to[i].x, y = to[i].y }, Now));
            Assert.Equal(to, Stand());
        }
        Assert.Null(Walls.Order(row, row.Select(t => (t.x + 1, t.y)).ToArray(), (x, y) => (x, y) != (at.x + 3, at.y))); // no room for one
        Assert.Null(Walls.Order(row.Take(2).ToArray(), new[] { row[1], row[0] }, Free)); // nobody can begin
    }

    /// <summary>
    /// A bundle holds what is needed at the same time. So a town opens no building of another style or of ages far away, a kind of troops brings nobody else along,
    /// and windows never read the large pictures of the world.
    /// </summary>
    [Fact]
    public void EveryBundleHoldsWhatIsNeededTogether()
    {
        Assert.Equal(Book.sheets.Length, Book.bundles.Length);
        Assert.Equal(Book.sheets.Length, Book.sheets.Distinct().Count()); // Store finds out by their names which are still in use
        Assert.All(Book.sheets.Zip(Book.bundles), s => Assert.StartsWith(s.Second + "-", s.First));
        Assert.All(Book.bundles, b => Assert.Matches("^[a-z0-9-]+$", b));
        Assert.All(Book.bundles.Zip(Book.world).GroupBy(b => b.First), g => Assert.Single(g.Select(b => b.Second).Distinct()));
        IEnumerable<string> Opens(string role, int level) => Book.Sheets(Book.Of(role, level)).Select(s => Book.bundles[s]);
        for (int era = 1; era <= 18; era++)
            foreach (string nation in Data.nations.Select(n => n.id).Append(""))
            {
                HashSet<string> open = new();
                foreach (Content.BuildingDef b in Data.buildings.Where(b => b.category != "wonder"))
                    if (b.levels.Count(l => l.era <= era) is int level && level > 0) open.UnionWith(Opens(Book.Role("building/" + b.id, nation), level));
                Assert.True(open.Count <= 8, $"a town of {nation} in age {era} opens {string.Join(", ", open)}");
                Assert.True(open.Count(b => Regex.IsMatch(b, @"^town\d-")) <= 2 && open.Where(b => b.Contains('-') && b != "town-roads").Select(b => b.Substring(b.IndexOf('-'))).Distinct().Count() <= 1,
                    $"a town of {nation} in age {era} opens other nations: {string.Join(", ", open)}");
            }
        foreach (Content.BuildingDef b in Data.buildings.Where(b => b.category == "wonder")) Assert.Equal(new[] { "wonder-" + b.id }, Opens("building/" + b.id, 1).Distinct());
        foreach ((string role, List<ArtBook.Look> levels) in Book.looks.Where(l => l.Key.StartsWith("unit/")))
            for (int level = 1; level <= levels.Count; level++) Assert.Single(Opens(role, level).Distinct());
        foreach ((string building, string site) in Book.sites)
        {
            Assert.NotNull(Data.Building(building.Substring("building/".Length)));
            Assert.Contains(site, Book.looks.Keys);
        }
        // one for every size: what is destroyed, built, or built from nothing
        foreach (string state in new[] { "rubble", "scaffold", "site" }) Assert.Equal(3, Book.looks["scene/" + state].Count);
    }

    [Theory] // the viewer looks along (1, 1): x goes to the back right, z to the back left
    [InlineData(1, 0, "_ne", false)]
    [InlineData(0, 1, "_ne", true)]
    [InlineData(1, -1, "_e", false)]
    [InlineData(-1, 1, "_e", true)]
    [InlineData(0, -1, "_se", false)]
    [InlineData(-1, 0, "_se", true)]
    public void PeopleLookWhereTheyGo(int x, int z, string side, bool mirrored)
    {
        Assert.Equal(side, ArtBook.Side((float)(Math.Atan2(x, z) * 180 / Math.PI), out bool m));
        Assert.Equal(mirrored, m);
    }

    [Theory] // pictures: 0 aims away, 4 left, 8 at us; the right side is mirrored
    [InlineData(1, 1, 0, false)]
    [InlineData(-1, 1, 4, false)]
    [InlineData(1, -1, 4, true)]
    [InlineData(-1, -1, 8, false)]
    [InlineData(0, 1, 2, false)]
    [InlineData(1, 0, 2, true)]
    public void GunsAimWhereTheyShoot(int x, int z, int picture, bool mirrored)
    {
        Assert.Equal(picture, ArtBook.Aim((float)(Math.Atan2(x, z) * 180 / Math.PI), out bool m));
        Assert.Equal(mirrored, m);
    }

    /// <summary>Whatever the client names of its windows is there, and nothing lies around that nobody shows: parts, pressed buttons, backgrounds.</summary>
    [PictureFact]
    public void EveryPartOfAWindowIsThereAndShown()
    {
        HashSet<string> named = Inside("Part").Concat(Inside("Dress")).Concat(Inside("Pictures.High")).ToHashSet();
        named.UnionWith(Regex.Matches(Sources, @"Badge\([^;]*?""(badge[a-z-]*)""").Select(m => m.Groups[1].Value));
        foreach (Match skins in Regex.Matches(Sources, @"static readonly Skin (.*?);\r?\n", RegexOptions.Singleline))
        {
            named.UnionWith(Regex.Matches(skins.Groups[1].Value, @"""([a-z-]+)""").Select(m => m.Groups[1].Value));
            // a button of clay: its part, a colour, its ink, and the rim of its words. It has another look while it is pressed
            named.UnionWith(Regex.Matches(skins.Groups[1].Value, @"new\(""([a-z-]+)"", new Color\([^)]*\), \w+, \w").Select(m => m.Groups[1].Value + "-down"));
        }
        named.Add("dead"); // what every one of them shows when nothing can be done with it
        named.UnionWith(Regex.Matches(Sources, @"(?:plate|header) = ""([a-z]+)""|\.(?:Hall|Field)\(""[a-z-]+"", ""([a-z]+)""").Select(m => m.Groups[1].Value + m.Groups[2].Value)); // what a plate and a header are made of
        foreach (Match signs in Regex.Matches(Sources, @"string\[\] (?:Signs|Categories) = \{([^}]*)\}")) // on the tabs of a hall
            if (named.Contains("tab-")) named.UnionWith(Regex.Matches(signs.Groups[1].Value, @"\w+").Select(m => "tab-" + m.Value).Where(Book.parts.ContainsKey));
        named.Remove("tab-");
        Assert.True(named.Count > 60, "the search for parts found only " + named.Count);
        string missing = string.Join(", ", named.Except(Book.parts.Keys)), left = string.Join(", ", Book.parts.Keys.Except(named));
        Assert.True(missing.Length + left.Length == 0, "not there: " + missing + "; shown by nobody: " + left);

        (int wide, int high) = Size("windows.png");
        Assert.True((wide & (wide - 1)) == 0 && (high & (high - 1)) == 0, "a sheet that Unity can make smaller has a power of two on each side");
        foreach ((string name, int[] p) in Book.parts)
            Assert.True(p.Length == 8 && p[0] >= 0 && p[1] >= 0 && p[2] > 0 && p[3] > 0 && p[0] + p[2] <= wide && p[1] + p[3] <= high && p[4] + p[6] <= p[2] && p[5] + p[7] <= p[3], name);

        IEnumerable<string> backs = Regex.Matches(Sources, @"\.(?:Hall|Field)\(""([a-z-]+)""").Select(m => m.Groups[1].Value).Distinct();
        Assert.Equal(Book.backs.OrderBy(b => b), backs.OrderBy(b => b));
        Assert.Equal(Book.backs.OrderBy(b => b), Directory.GetFiles(Path.Combine(Client, "Bundled/Art/Screen"), "back-*.png").Select(f => Path.GetFileNameWithoutExtension(f).Substring(5)).OrderBy(b => b));
        foreach (string b in Book.backs) Assert.Equal((1024, 576), Size("back-" + b + ".png"));
    }

    /// <summary>How large a picture is: it stands at the beginning of its file.</summary>
    private static (int wide, int high) Size(string picture)
    {
        using BinaryReader r = new(File.OpenRead(Path.Combine(Client, "Bundled/Art/Screen", picture)));
        byte[] head = r.ReadBytes(24);
        int At(int i) => head[i] << 24 | head[i + 1] << 16 | head[i + 2] << 8 | head[i + 3];
        return (At(16), At(20));
    }

    [PictureFact]
    public void EverySoundExists()
    {
        List<string> wanted = Regex.Matches(Sources, @"Sound\.(?:Play|Music)\(([^;]*)\);|\bsound = ([^;]*);").SelectMany(m => Results(m.Groups[1].Value + m.Groups[2].Value)).ToList();
        wanted.AddRange(Data.resources.Select(r => "collect-" + r.id));
        Assert.True(wanted.Count > 20, "the search for sounds found only " + wanted.Count);
        wanted.AddRange(Regex.Matches(File.ReadAllText(Path.Combine(Client, "Game/Folk.cs")), @"\(""[a-z]+"", ""([a-z]+)"", ""[a-z]*""\)").Select(m => m.Groups[1].Value)); // what is heard of people at work
        wanted.AddRange(Book.taps.Values);
        wanted.AddRange(Book.weapons.Values.Select(w => w.strike));
        foreach (ArtBook.Fighter f in Book.fighters.Values)
        {
            wanted.AddRange(f.comes.Select(c => "comes-" + c));
            wanted.AddRange(f.makes.Select(Falls));
        }
        wanted.AddRange(new[] { "hurts-wood", "hurts-man", "hurts-beast", "hurts-mail" });
        Assert.Empty(wanted.Distinct().Where(w => !Sounds.Contains(w)));
        // a sound nobody ever hears only makes the app larger
        IEnumerable<string> tactics = Data.tactics.Select(x => x.id).Concat(Data.tactics.Select(x => x.kind));
        Assert.Empty(Sounds.Except(wanted).Except(tactics).Where(s => !Sources.Contains('"' + s + '"')));
    }

    /// <summary>Every word in quotes an expression can come to, not those it only compares something with.</summary>
    private static IEnumerable<string> Results(string expression) =>
        Regex.Matches(Regex.Replace(expression, @"(==|!=|\bis|\bor) ""[^""]*""|""[^""]*""(?= or | =>)", ""), @"""([a-z-]+[a-z])""").Select(m => m.Groups[1].Value);

    /// <summary>See BattleView.Down.</summary>
    private static string Falls(string made) =>
        made is "wood" or "machine" or "plane" ? "falls-machine" : made == "decoy" ? "crash" : made is "man" or "mail" ? "falls-man" : "falls-" + made;

    [Fact]
    public void EverybodyWhoFightsHasAWeapon()
    {
        foreach (Content.UnitDef u in Data.units)
        {
            ArtBook.Fighter f = Book.fighters["unit/" + u.id];
            Assert.All(new[] { f.arms, f.comes, f.makes }, row => Enough("unit/" + u.id, row.Length));
        }
        foreach (Content.BuildingDef b in Data.buildings.Where(b => b.levels.Any(l => l.damage > 0)))
            Enough("building/" + b.id, Book.fighters["building/" + b.id].arms.Length);
        HashSet<string> arms = Book.fighters.Values.SelectMany(f => f.arms).ToHashSet();
        Assert.Equal(Book.weapons.Keys.OrderBy(w => w), arms.OrderBy(w => w)); // none is missing, and none is there for nobody
        foreach ((string name, ArtBook.Weapon w) in Book.weapons)
        {
            Assert.True(w.shot == "" || Book.looks.ContainsKey(w.shot), name + " shoots " + w.shot);
            Assert.True(w.many >= 1 && (w.shot != "" || !(w.high || w.falls || w.lies || w.smokes)), name); // a mine bursts, but nothing flies
        }
        HashSet<string> flying = Book.weapons.Values.Select(w => w.shot).ToHashSet();
        Assert.Empty(Book.looks.Keys.Where(r => r.StartsWith("fx/") && !flying.Contains(r) && !Sources.Contains('"' + r + '"') && !Sources.Contains('"' + r.Substring(3) + '"')));
    }

    [Fact]
    public void CitizensKnowEveryKindOfWork()
    {
        string[] everywhere = { "idle", "walk", "run", "attack", "chop", "gather", "hunt", "talk" }, towardsUs = { "celebrate_se", "wave_se" };
        string code = File.ReadAllText(Path.Combine(Client, "Game/Folk.cs"));
        Assert.Empty(Regex.Matches(code, @"\(""([a-z]+)"", ""[a-z]*"", ""[a-z]*""\)").Select(m => m.Groups[1].Value).Except(everywhere));
        HashSet<string> clothes = new();
        foreach (string nation in Data.nations.Select(n => n.id).Append(""))
        {
            string role = Book.Role("unit/folk", nation);
            clothes.Add(role);
            Assert.Equal(8, Book.looks[role].Count); // a man and a woman in four ages
            foreach (ArtBook.Look l in Book.looks[role])
                Assert.All(everywhere.SelectMany(m => new[] { m + "_ne", m + "_e", m + "_se" }).Concat(towardsUs), move => Assert.True(l.clips.ContainsKey(move), role + " " + move));
        }
        Assert.True(clothes.Count > 3, "nations dress alike");
    }

    /// <summary>
    /// Workers have four looks, so their clothes change three times: with the Iron, the Gunpowder and the Industrial Age. Who shares a name in this table looks the same,
    /// and nobody else does.
    /// </summary>
    [Fact]
    public void WorkersDressForTheirAgeAndNation()
    {
        (string[] nations, string iron, string gunpowder, string industrial)[] worn =
        {
            (new[] { "", "greece", "rome" }, "3m", "5m", "8m"), (new[] { "england", "france", "germany" }, "3n", "5n", "8m"),
            (new[] { "china", "japan" }, "3a", "5a", "8a"), (new[] { "korea" }, "3k", "5k", "8a"),
        };
        Assert.Equal(Data.nations.Select(n => n.id).Append("").OrderBy(n => n), worn.SelectMany(w => w.nations).OrderBy(n => n));
        Assert.Equal(new[] { "Iron Age", "Gunpowder Age", "Industrial Age" }, new[] { 4, 7, 9 }.Select(age => Data.eras[age - 1].name));
        Dictionary<string, string> looks = new();
        foreach ((string[] nations, string iron, string gunpowder, string industrial) in worn)
            foreach (string nation in nations)
                for (int age = 1; age <= Data.eras.Count; age++)
                    foreach (bool woman in new[] { false, true })
                    {
                        string set = (age <= 3 ? "1m" : age <= 6 ? iron : age <= 8 ? gunpowder : industrial) + (woman ? ", a woman" : ", a man");
                        ArtBook.Look look = Book.Of(Book.Role("unit/folk", nation), ArtBook.Worker(age, woman));
                        string pictures = string.Join(" ", look.clips.OrderBy(c => c.Key, StringComparer.Ordinal).SelectMany(c => c.Value.frames));
                        if (!looks.TryAdd(set, pictures)) Assert.True(looks[set] == pictures, nation + " in age " + age + " does not wear " + set);
                    }
        Assert.Equal(22, looks.Count);
        Assert.Equal(22, looks.Values.Distinct().Count());
    }

    [Fact]
    public void EveryModelIsSoundAndSmall()
    {
        foreach (Catalogue.Entry e in Catalogue.Entries)
            foreach (int level in new[] { 1, 3, 5 })
            {
                Mold m = Catalogue.Make(e.role, level, Data.Building(e.role.Substring(e.role.IndexOf('/') + 1))?.size ?? 1);
                Assert.InRange(m.Corners, 3, 3000);
                Assert.Equal(m.places.Count, m.normals.Count);
                Assert.Equal(m.Corners * 4, m.paints.Count);
                Assert.All(m.places.Concat(m.normals).Concat(m.paints), v => Assert.True(float.IsFinite(v), e.role));
                Assert.False(string.IsNullOrEmpty(e.source) || string.IsNullOrEmpty(e.licence), e.role);
            }
    }

    /// <summary>Every word in quotes between the brackets of these calls, so that "a ? x : y" is seen too. What a word is only compared with does not count, and what happens at a tap neither.</summary>
    private static IEnumerable<string> Inside(string call)
    {
        foreach (Match m in Regex.Matches(Sources, @"\b" + Regex.Escape(call) + @"\("))
        {
            int from = m.Index + m.Length, i = from;
            bool quoted = false;
            for (int depth = 1; depth > 0; i++)
            {
                char c = Sources[i];
                if (quoted && c == '\\') i++;
                else if (c == '"') quoted = !quoted;
                else if (!quoted) depth += c == '(' ? 1 : c == ')' ? -1 : 0;
            }
            string said = Sources.Substring(from, i - from);
            if (call == "Way" && said.Contains("() =>")) said = said.Substring(0, said.IndexOf("() =>", StringComparison.Ordinal));
            foreach (Match w in Regex.Matches(said, @"(?<![=!]= )""([A-Za-z][\w.-]*)""")) yield return w.Groups[1].Value;
        }
    }

    [Fact]
    public void EveryTextExists()
    {
        List<string> wanted = Inside("Texts.Get").Concat(Inside("Way").Where(w => w != "unit")).ToList();
        Assert.True(wanted.Count > 350, "the search for keys found only " + wanted.Count);
        // keys that travel through other calls, such as Fact("fact-health", "hp", ...): first the sign, then the word
        HashSet<string> families = Keys.Where(k => k.Contains('.')).Select(k => k.Substring(0, k.IndexOf('.'))).ToHashSet();
        wanted.AddRange(Regex.Matches(Sources, @"""([a-zA-Z]+)\.[\w.-]*\w""").Where(m => families.Contains(m.Groups[1].Value)).Select(m => m.Value.Trim('"')));
        wanted.AddRange(Regex.Matches(Sources, @"(?:Fact|ByLevel)\((?:""[\w-]+""|brings), ""([\w.]+)""").Select(m => m.Groups[1].Value).Select(k => Keys.Contains(k) ? k : "fact." + k));
        wanted.RemoveAll(k => k.EndsWith('.') || k == "x" || k.EndsWith(".png")); // "x3" and files are no keys; "gate." and the like are completed at run time:
        void All(string family, params string[] ends) => wanted.AddRange(ends.Select(e => family + "." + e));
        All("gate", Enum.GetNames(typeof(Connection)));
        string rules = File.ReadAllText(Path.Combine(Client, "Core/Rules/VillageRules.cs"));
        string[] actions = Regex.Matches(rules, @"case ""(\w+)""").Select(m => m.Groups[1].Value).Distinct().ToArray();
        Assert.True(actions.Length > 35, "the search for actions found only " + actions.Length);
        All("action", actions);
        All("category", Data.buildings.Select(b => b.category).Where(c => c != "core" && c != "event").Distinct().ToArray());
        string[] houses = { "library", "university", "castle", "councilchambers", "museum", "manufactory", "dronefactory" };
        All("growth.enter", houses);
        All("growth.missing", houses);
        All("building.occupied", VillageRules.BLACKSMITH, Voyages.DOCK);
        All("growth", "economy", "attack", "defence");
        All("spy", "overview", "support");
        All("depot.enter", "temple", "storehouse", "vault", "archive");
        All("work", "game", "clear", "camps", "drops", "finds", "yard");
        All("gives", "hp", "damage");
        All("lesson.free", "library", "university", "castle", "commander", "dronefactory");
        All("castle", "castle", "commander");
        All("buff", Data.growth.commanders.SelectMany(c => c.gives).Select(g => g.kind).Distinct().ToArray());
        foreach (string f in new[] { "drone.place", "drone.how" }) All(f, "0", "1", "2");
        All("gift.what", Wonders.MERCENARY, Wonders.BLOOM, Wonders.OTHERS);
        All("gift", Data.buildings.Where(b => b.group > 0 && b.daily.Keys.Any(k => k is Wonders.MERCENARY or Wonders.BLOOM or Wonders.OTHERS)).Select(b => b.id).ToArray()); // what cannot be shown as loot
        All("museum.tab", "home", "war", "showcase", "storage", "craft", "benefits");
        All("museum.quality", Enumerable.Range(1, Data.growth.rankMost + 1).Select(i => i.ToString()).ToArray()); // a Mythical artifact has one star more
        All("fact", "exhibits", "exhibits.war", "showcase", "production", "assembly", "munitions");
        All("manufactory.tab", "production", "assembly", "schematics", "upgrades", "outfitting");
        All("museum.at", "hall", "showcase", "storage");
        All("museum.how", "home", "war");
        All("stuff", "fragments", "goods");
        All("quality", Enumerable.Range(1, Data.growth.rankMost).Select(i => i.ToString()).ToArray());
        All("council.tab", "home", "war", "storage", "fusion", "committees", "collection");
        All("council", "home.how", "war.how");
        All("council.recruit", Data.council.recruits.Select(r => r.id).ToArray());
        All("troop.mark", Data.units.SelectMany(u => u.levels).Where(l => l.against != null).SelectMany(l => l.against.Keys).Distinct().ToArray());
        string[] facilities = Data.units.Where(u => u.trainable).Select(u => u.facility).Concat(Data.tactics.Where(t => !Data.Lent(t.id)).Select(t => t.facility)).Where(f => f.Length > 0 && f != "missilesilo").Distinct().ToArray(); // the silo is called like the building
        Assert.Equal(6, facilities.Length);
        All("facility", facilities.Append("wonders").ToArray());
        All("facility.missing", facilities);
        All("fact.aims", Data.units.SelectMany(u => Enumerable.Range(1, u.levels.Count).Select(u.AimsAt)).Concat(Data.buildings.SelectMany(b => b.levels).Select(l => l.aims)).Distinct().ToArray());
        All("troop.target", Data.units.Select(u => u.prefer.Length > 0 ? u.prefer : "any").Distinct().ToArray());
        All("membership.tab", "board", "members", "troops", "war", "glory", "laws", "help", "perks");
        All("quests.tab", "daily", "ages", "life");
        All("advisor", "advice", "discounts", "speedups");
        All("log", "defences", "attacks", "inbox", "inventory", "friends");
        string reminders = File.ReadAllText(Path.Combine(Client, "Core/Reminders/Reminders.cs"));
        All("remind", Regex.Matches(reminders, @"Add\(.*").SelectMany(m => Regex.Matches(m.Value, @"""([a-z]+)""")).Select(m => m.Groups[1].Value).ToArray());
        All("strikes.rule", "copy", "army", "loot", "medals", "count");
        All("standing", "0", "1", "2", "3");
        All("shout", Enumerable.Range(1, Data.alliances.shouts).Select(i => i.ToString()).ToArray());
        All("war.short", "searching", "planning", "battle", "tally");
        All("war.chest", Data.items.Where(i => i.id.StartsWith("war-")).Select(i => i.id).ToArray());
        All("war.state", "planning", "battle", "tally");
        All("war.result", "win", "draw", "loss");
        All("bag", "items", "goods", "merchant");
        All("coalitions", Data.coalitions.Select(c => c.side).Distinct().ToArray());
        All("events", "countdown", "active", "claim");
        All("events.tab", "info", "goals", "rewards", "ranks");
        All("events.ranks", "global", "group");
        All("season", "active", "claim");
        All("season.tab", "own", "alliance", "players", "alliances");
        string server = string.Join("\n", Directory.GetFiles(Path.Combine(Root, "server/app/src/main/java"), "*.java", SearchOption.AllDirectories).Select(File.ReadAllText));
        All("news", Regex.Matches(server, @"news\([^;]*?now, ""([a-z-]+[a-z])""").Select(m => m.Groups[1].Value).Where(k => k is not ("say" or "chat" or "unsaid")).ToArray());
        All("news", "raise", "lower", "remove", "handover", "war-win", "war-draw", "war-loss");
        string missing = string.Join(", ", wanted.Distinct().Where(k => !Keys.Contains(k)));
        Assert.True(missing.Length == 0, missing);
        // and nothing stays behind that nobody shows any more
        string[] completed = { "gate.", "action.", "category.", "growth.", "depot.enter.", "work.", "lesson.free.", "stuff.", "one.", "facility.", "fact.", "membership.tab.", "standing.", "shout.", "news.", "why.", "trial." };
        string left = string.Join(", ", Keys.Where(k => !wanted.Contains(k) && !completed.Any(k.StartsWith) && !Sources.Contains('"' + k + '"')));
        Assert.True(left.Length == 0, left);
    }

    [Theory] // a word like "Versorgungskarren" is wider than a card: its language has to say where it may get a hyphen
    [InlineData("de")]
    [InlineData("es")]
    [InlineData("fr")]
    public void LongWordsCanGetAHyphen(string language)
    {
        const int Name = 48, Long = 16;
        const string Key = "words.first = ";
        string[] first = File.ReadAllLines(Path.Combine(Client, $"Resources/texts-{language}.txt")).Single(l => l.StartsWith(Key)).Substring(Key.Length).Split(' ');
        IEnumerable<string> names = File.ReadAllLines(Path.Combine(Root, $"content/words/{language}.txt")).Where(l => l.Contains(" = ") && l[0] != '#').Select(l => l.Substring(l.IndexOf(" = ") + 3)).Where(n => n.Length < Name && !".!?".Contains(n[^1]));
        string whole = string.Join(", ", names.SelectMany(n => n.Split(' ', '-')).Where(w => w.Count(char.IsLetter) > Long && !first.Any(f => w.StartsWith(f, StringComparison.OrdinalIgnoreCase))).Distinct());
        Assert.True(whole.Length == 0, whole);
    }

    [Fact]
    public void EveryQuestionMarkLeadsToAPage()
    {
        Dictionary<string, HashSet<string>> pages = Data.encyclopedia.ToDictionary(t => t.id, t => t.pages.Select(p => p.id).ToHashSet());
        HashSet<string> explained = new();
        foreach (Match call in Regex.Matches(Sources, @"\.Explains\(""(\w+)""(.*?)\);", RegexOptions.Singleline))
        {
            string topic = call.Groups[1].Value;
            Assert.True(pages.ContainsKey(topic), topic);
            explained.Add(topic);
            // what a condition asks for is no page
            foreach (Match page in Regex.Matches(call.Groups[2].Value, @"(?:=>|\?|:|,)\s*""([\w-]+)""(?!\s*=>)"))
                Assert.True(pages[topic].Contains(page.Groups[1].Value), topic + "/" + page.Groups[1].Value);
        }
        Assert.Equal(pages.Keys.OrderBy(t => t), explained.OrderBy(t => t));
        foreach (Content.PageDef p in Data.encyclopedia.SelectMany(t => t.pages)) Assert.DoesNotContain("{", string.Format(p.info, p.numbers.Select(n => (object)n).ToArray()));
    }

    [Fact]
    public void EveryQuestAndGoalLeadsSomewhere()
    {
        HashSet<string> ways = Regex.Matches(File.ReadAllText(Path.Combine(Client, "Game/Quests.cs")), @"case ""(\w+)""").Select(m => m.Groups[1].Value).ToHashSet();
        IEnumerable<string> asked = Data.quests.Select(q => q.stat).Concat(Data.daily.goals.Select(g => g.stat)).Select(s => s.Split(':')[0]).Distinct();
        Assert.Empty(asked.Where(s => !ways.Contains(s)));
    }

    [Fact]
    public void EveryTextIsFilledIn()
    {
        // a key with {1} needs two values: nobody shall read "{1}" on the screen
        foreach (string line in File.ReadAllLines(Path.Combine(Client, "Resources/texts-en.txt")).Where(l => l.Contains('=') && l[0] != '#'))
        {
            int[] gaps = Regex.Matches(line, @"\{(\d)\}").Select(m => int.Parse(m.Groups[1].Value)).Distinct().OrderBy(x => x).ToArray();
            Assert.True(line.Count(c => c == '{') == Regex.Matches(line, @"\{\d\}").Count, line);
            string key = line.Substring(0, line.IndexOf('=')).Trim();
            foreach (Match m in Regex.Matches(Sources, @"Texts\.Get\(""" + Regex.Escape(key) + @"""\)"))
                Assert.True(gaps.Length == 0, key + " is shown without its values: " + line);
        }
    }

    [Fact]
    public void EveryRefusalIsExplained()
    {
        IEnumerable<string> codes = typeof(VillageRules).GetFields(BindingFlags.Public | BindingFlags.Static).Where(f => f.IsLiteral && f.FieldType == typeof(string))
            .Select(f => (string)f.GetRawConstantValue()).Where(c => c != VillageRules.OK && c == c.ToUpperInvariant()).Append(RequestFailed.NoAnswer);
        string server = string.Join("\n", Directory.GetFiles(Path.Combine(Root, "server/app/src/main/java"), "*.java", SearchOption.AllDirectories).Select(File.ReadAllText));
        List<string> thrown = Regex.Matches(server, @"(?:ApiException\.conflict|new ApiException)\([^;]*?""([A-Z_]+)""").Select(m => m.Groups[1].Value)
            .Where(c => c != "OTHER_VERSION").ToList(); // servers of different units tell each other, and no device hears of it
        Assert.True(thrown.Count > 8);
        Assert.Empty(codes.Concat(thrown).Distinct().Where(c => !Keys.Contains("why." + c)));
    }

    [Fact]
    public void ServerAndClientCarryTheSameContent()
    {
        string bundled = File.ReadAllText(Path.Combine(Client, "Resources/astra-content.json"));
        Assert.Equal(bundled, File.ReadAllText(Path.Combine(Root, "server/core/src/main/resources/astra-content.json")));
    }
}
