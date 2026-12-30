using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The inside of the Manufactory: slots in which materials are made, slots in which they become components, the schematics of all
    /// munitions, those that the town has, and who carries them.
    /// </summary>
    internal sealed class Foundry
    {
        internal const string Production = "production", Schematics = "schematics";
        private const string Workbench = "assembly", Upgrades = "upgrades", Outfitting = "outfitting", Defence = "defence";
        private static readonly string[] Rooms = { Production, Workbench, Schematics, Upgrades, Outfitting };
        /// <summary>Where troops come from; whatever else carries munitions belongs to the defence.</summary>
        private static readonly string[] Halls = { "barracks", "factory", "airstrip", Defence };
        /// <summary>Four, two or seven side by side.</summary>
        private const float Quarter = 197, Half = 402, Tall = 192, Name = 34;
        internal const float Broad = 109, CardHigh = Broad - 16 + Name;
        private static readonly Skin Aim = new(new Color(0.42f, 0.33f, 0.1f, 0.8f)), Clear = new(Color.clear);

        /// <summary>So many batches can be chosen for one order, and as many as an order takes at most.</summary>
        private static readonly int[] Orders = { 1, 2, 5, 10, 25 };

        private readonly App app;
        private string room = Production;
        /// <summary>How many batches of components one order is about.</summary>
        private int many = 1;
        /// <summary>For whom the benefits of a munition are shown, if he can carry it.</summary>
        private string whose = "";

        public Foundry(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Content.ManufactoryDef Def => app.Client.Content.manufactory;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private Manufactory Works => app.Client.Rules.manufactory;
        private TownWindows Ui => app.TownWindows;

        private string NameOf(string what) => Loot.Name(Content, what);

        private static Pic Sign(string what) => Icons.Of("sign/" + what);

        private static string Later(int level) => Texts.Get("manufactory.later", level);

        /// <summary>Who can carry munitions, by name and as they look in this town.</summary>
        private string Bearer(string who) => Content.Unit(who) != null ? Ui.NameOf(who) : Ui.Called(who);

        private Pic Face(string who) => Content.Unit(who) != null ? Nations.UnitPicture(Village.nation, who, Village.UnitLevel(who)) : Ui.Look(Content.Building(who), Rules.Best(Village, who));

        private int Busy => Village.lines.Count(l => l.material.Length > 0 && Works.FullAt(Village, l) > Client.Now);

        /// <summary>One line about the Manufactory for the list of all houses.</summary>
        internal string State() => Texts.Get("manufactory.state", Busy, Works.Slots(Village), Village.pieces.Count);

        /// <summary>A slot stands still, or there is enough for what somebody works towards.</summary>
        internal bool Waits()
        {
            if (Busy < Works.Slots(Village)) return true;
            Bag takes = Works.Goal(Village);
            return takes != null && Gate(Content.Munition(Village.tracked), Village.trackedPiece) == VillageRules.OK && takes.All(e => Village.Amount(e.Key) >= e.Value);
        }

        /// <summary>What stands in the way of the next level of a munition, or of a new one.</summary>
        private string Gate(Content.MunitionDef m, int piece) => Works.StepGate(Village, m, LevelOf(piece) + 1);

        private int LevelOf(int piece) => Village.Munition(piece)?.level ?? 0;

        /// <summary>Opens one of its rooms, or says how to get a Manufactory.</summary>
        internal void Enter(string show)
        {
            if (Works.Level(Village) == 0) Ui.ShowOrBuild(Growth.MANUFACTORY);
            else Open(show);
        }

        public void Open(string show = null)
        {
            if (show != null) room = show;
            app.Windows.Open(Content.Building(Growth.MANUFACTORY).name, column =>
            {
                app.Encyclopedia.Explains("manufactory", room switch
                {
                    Workbench => "components",
                    Schematics => "schematics",
                    Upgrades => "upgrading-munitions",
                    Outfitting => "outfitting",
                    _ => "materials",
                });
                app.Windows.Hall("factory", "wood");
                app.Windows.Tabs(Rooms, room, r => Texts.Get("manufactory.tab." + r), r =>
                {
                    room = r;
                    app.Windows.Rebuild(false);
                });
                Tracked(column);
                switch (room)
                {
                    case Workbench:
                        Assembly(column);
                        break;
                    case Schematics:
                        foreach (Content.MunitionDef m in Def.munitions) Schematic(column, m);
                        break;
                    case Upgrades:
                        Pieces(column);
                        break;
                    case Outfitting:
                        Outfit(column);
                        break;
                    default:
                        Slots(column);
                        break;
                }
            });
        }

        // ---------------------------------------------------------------- what somebody works towards

        /// <summary>The munition that is tracked, with all that it takes. It stands over every room.</summary>
        private void Tracked(RectTransform column)
        {
            Bag takes = Works.Goal(Village);
            if (takes == null) return;
            string kind = Village.tracked;
            int piece = Village.trackedPiece;
            RectTransform row = Kit.Plate(column, 80, 12, Aim);
            Look(row, kind, piece, 66);
            RectTransform words = TownWindows.Words(row, Texts.Get("manufactory.tracked", Content.Munition(kind).name, LevelOf(piece) + 1), "");
            Needs(words, takes, 1, true);
            Step(row, kind, piece, 140, 58);
            Track(row, kind, piece, 110, 58);
        }

        /// <summary>What that still takes, with the materials for components that are not there yet.</summary>
        private Bag Lacking()
        {
            Bag open = new(), takes = Works.Goal(Village);
            if (takes == null) return open;
            foreach (KeyValuePair<string, long> e in takes)
            {
                Content.ComponentDef c = Content.Component(e.Key);
                if (c == null)
                {
                    open.Plus(e.Key, e.Value);
                    continue;
                }
                long lack = e.Value - Village.Amount(c.id) - Village.assemblies.Where(o => o.part == c.id).Sum(o => (long)o.count * Def.batch);
                if (lack <= 0) continue;
                open[c.id] = lack;
                foreach (KeyValuePair<string, long> i in Works.PartPrice(Village, c)) open.Plus(i.Key, i.Value * ((lack + Def.batch - 1) / Def.batch)); // they are made in batches
            }
            foreach (Content.MaterialDef m in Def.materials)
                if (open.ContainsKey(m.id)) open[m.id] = Math.Max(0, open[m.id] - Village.Amount(m.id));
            return open;
        }

        private void Track(RectTransform row, string kind, int piece, float width, float height)
        {
            bool on = Village.tracked == kind && Village.trackedPiece == piece;
            Kit.Size(Kit.Button(row, Texts.Get(on ? "manufactory.untrack" : "manufactory.track"), () => app.Try(new PlayerAction { type = "track", target = on ? "" : kind, building = on ? 0 : piece }),
                on ? Kit.Go : Kit.Plain, null, 16), width, height).name = "Button track " + kind;
        }

        /// <summary>The next level of a munition, or a new one.</summary>
        private void Step(RectTransform row, string kind, int piece, float width, float height)
        {
            Button go = Kit.Size(Kit.Button(row, Texts.Get(piece == 0 ? "manufactory.manufacture" : "upgrade"), () =>
            {
                PlayerAction make = new PlayerAction { type = "forge", target = kind, building = piece };
                app.Try(make, () =>
                {
                    App.Sound.Play("done");
                    if (piece == 0) Details(kind, make.made);
                });
            }, Kit.Go, null, 17), width, height);
            go.name = "Button make " + kind;
            go.interactable = Gate(Content.Munition(kind), piece) == VillageRules.OK;
        }

        /// <summary>The picture of a munition, which opens all there is to know about it.</summary>
        private void Look(RectTransform row, string kind, int piece, float size) =>
            Kit.Size(Kit.Button(row, "", () => Details(kind, piece), Kit.Plain, Sign(kind)), size, size).name = "Button munition " + kind;

        /// <summary>Materials and components in one line, red where there is not enough; each leads to where it comes from.</summary>
        private void Needs(RectTransform words, Bag takes, int times, bool have)
        {
            RectTransform line = Kit.Size(Kit.Row(words, 4), -1, 30);
            foreach ((string id, long each) in Loot.Of(Content, takes))
            {
                string what = id;
                long n = each * times, there = Village.Amount(id);
                Button b = Kit.Button(line, "", () => Source(what), Clear);
                b.name = "Button need " + id;
                Kit.Pin(Kit.Picture(b.transform, Sign(id)), 0, 0.5f, 0, 0, 28, 28);
                Text number = Kit.Fill(Kit.Label(b.transform, have ? Texts.Short(there) + " / " + Texts.Number(n) : Texts.Number(n), 16, TextAnchor.MiddleLeft, there >= n ? Kit.Ink : Kit.Bad).rectTransform, 31).GetComponent<Text>();
                number.horizontalOverflow = HorizontalWrapMode.Overflow;
                Kit.Size(b, 40 + number.preferredWidth, 30);
            }
        }

        /// <summary>The window of a material or a component.</summary>
        private void Source(string what)
        {
            if (Content.Component(what) != null) Component(what);
            else Material(what);
        }

        /// <summary>Something is missing that is made here, and that Crowns cannot make up for: this leads to it. False if it comes from somewhere else.</summary>
        internal bool Lead(Bag lacks)
        {
            string what = lacks.Keys.FirstOrDefault(k => Content.Component(k) != null) ?? lacks.Keys.FirstOrDefault(k => Content.Material(k) != null);
            if (what == null) return false;
            app.Overlay.Notice(Texts.Get("manufactory.missing", NameOf(what)), true);
            if (Works.Level(Village) == 0) Ui.ShowOrBuild(Growth.MANUFACTORY);
            else Source(what);
            return true;
        }

        // ---------------------------------------------------------------- materials

        private void Collect(int slot) => app.Try(new PlayerAction { type = "materials", x = slot }, () => App.Sound.Play("collect-gold"));

        private void Slots(RectTransform column)
        {
            int slots = Works.Slots(Village), most = Def.production[^1];
            RectTransform top = TownWindows.Shelf(column, Sign("iron"), 72);
            TownWindows.Words(top, Texts.Get("manufactory.slots", slots, most), Texts.Get("manufactory.slots.how", Def.batch));
            Button all = Kit.Size(Kit.Button(top, Texts.Get("manufactory.collect.all"), () => Collect(-1), Kit.Go, null, 18), 150, 56);
            all.name = "Button collect";
            app.Windows.Live(() => all.interactable = Village.lines.Exists(l => Works.Finished(Village, l, Client.Now) > 0));
            Exhibits.Lay(column, Enumerable.Range(0, most), Quarter, Tall, (row, at) =>
            {
                Village.Line l = at < Village.lines.Count ? Village.lines[at] : null;
                Content.MaterialDef m = l == null ? null : Content.Material(l.material);
                if (at >= slots) Locked(row, Def.production.FindIndex(n => n > at) + 1);
                else if (m == null) Free(row, at);
                else Making(row, at, l, m);
            });
        }

        private static void Locked(RectTransform row, int level)
        {
            Transform card = Kit.Size(Kit.Panel(row, Kit.Shut, false), Quarter, Tall).transform;
            Kit.Pin(Kit.Picture(card, Sign("lock")), 0.5f, 0.5f, 0, 26, 54, 54);
            Kit.Pin(Kit.Label(card, Later(level), 16, TextAnchor.MiddleCenter, Kit.Dim), 0.5f, 0.5f, 0, -36, Quarter - 16, 50);
        }

        private void Free(RectTransform row, int slot)
        {
            Button b = Kit.Size(Kit.Button(row, "", () => Choose(slot), Kit.Shelf), Quarter, Tall);
            b.name = "Button slot " + slot;
            Kit.Pin(Kit.Label(b.transform, "+", 60, TextAnchor.MiddleCenter, Kit.Gold), 0.5f, 0.5f, 0, 22, 90, 80);
            Kit.Pin(Kit.Label(b.transform, Texts.Get("manufactory.produce"), 19, TextAnchor.MiddleCenter), 0.5f, 0.5f, 0, -40, Quarter - 16, 40);
        }

        private void Making(RectTransform row, int slot, Village.Line l, Content.MaterialDef m)
        {
            Transform card = Kit.Size(Kit.Panel(row, Kit.Shelf, false), Quarter, Tall).transform;
            Kit.Pin(Kit.Whole(card, Sign(m.id)), 0, 1, 8, -8, 60, 60);
            Kit.Pin(Kit.OneLine(Kit.Label(card, NameOf(m.id), 17)), 0, 1, 74, -10, Quarter - 80, 26);
            Text amount = Kit.Pin(Kit.OneLine(Kit.Label(card, "", 17, TextAnchor.MiddleLeft, Kit.Gold)), 0, 1, 74, -38, Quarter - 80, 26);
            RectTransform fill = Kit.Meter(Kit.Pin(Kit.Track(card), 0.5f, 1, 0, -74, Quarter - 16, 18).transform, Kit.Good);
            Text when = Kit.Pin(Kit.OneLine(Kit.Label(card, "", 15, TextAnchor.MiddleCenter, Kit.Dim)), 0.5f, 1, 0, -96, Quarter - 16, 26);
            Button take = Kit.Pin(Kit.Button(card, Texts.Get("manufactory.collect"), () => Collect(slot), Kit.Go, null, 17), 0, 0, 8, 8, 100, 52);
            Kit.Suit(take, 100, 52);
            take.name = "Button collect " + slot;
            Button other = Kit.Pin(Kit.Button(card, Texts.Get("manufactory.change"), () => Choose(slot), Kit.Plain, null, 15), 1, 0, -8, 8, 75, 52);
            Kit.Suit(other, 75, 52);
            other.name = "Button slot " + slot;
            long each = Works.BatchMs(Village, m), whole = Works.Full(Village, m) * each;
            app.Windows.Live(() =>
            {
                long since = Math.Min(whole, Math.Max(0, Client.Now - l.since));
                amount.text = Texts.Number(since / each * Def.batch) + " / " + Texts.Number(whole / each * Def.batch);
                Kit.Share(fill, since / (float)whole);
                when.text = since == whole ? Texts.Get("manufactory.full") : Texts.Get("manufactory.full.in", Texts.Time(whole - since));
                when.color = since == whole ? Kit.Bad : Kit.Dim;
                take.interactable = since >= each;
            });
        }

        /// <summary>"8 every 10m, 384 until the slot is full".</summary>
        private string Pace(Content.MaterialDef m) => Texts.Get("manufactory.pace", Def.batch, Texts.Time(Works.BatchMs(Village, m)), Texts.Number((long)Works.Full(Village, m) * Def.batch));

        /// <summary>What there is of something, and what is still needed for the munition that is tracked.</summary>
        private void Stock(RectTransform words, string what, Bag open)
        {
            string text = Texts.Get("manufactory.have", Texts.Number(Village.Amount(what)));
            bool needed = open.Or(what, 0) > 0;
            Kit.Label(words, needed ? text + "   " + Texts.Get("manufactory.open", Texts.Number(open[what])) : text, 16, TextAnchor.MiddleLeft, needed ? Kit.Gold : Kit.Ink);
        }

        /// <summary>What a slot shall make.</summary>
        private void Choose(int slot) => app.Windows.Over(Texts.Get("manufactory.choose"), column =>
        {
            string now = slot < Village.lines.Count ? Village.lines[slot].material : "";
            if (now.Length > 0) TownWindows.Note(column, Texts.Get("manufactory.choose.how"), null, 34);
            Bag open = Lacking();
            foreach (Content.MaterialDef m in Def.materials)
            {
                string id = m.id;
                bool known = m.level <= Works.Level(Village), on = id == now;
                RectTransform row = TownWindows.Shelf(column, Sign(id), 84);
                RectTransform words = TownWindows.Words(row, NameOf(id), known ? Pace(m) : Later(m.level), known ? Kit.Dim : Kit.Bad);
                Stock(words, id, open);
                if (!known) continue;
                Kit.Size(Kit.Button(row, Texts.Get(on ? "manufactory.stop" : "manufactory.produce"), () => Produce(slot, on ? "" : id), on ? Kit.Warn : Kit.Go, null, 18), 150, 58).name = "Button produce " + id;
            }
        });

        private void Produce(int slot, string what) => app.Try(new PlayerAction { type = "produce", x = slot, target = what }, () =>
        {
            App.Sound.Play(what.Length > 0 ? "hammer" : "place");
            app.Windows.Close();
        });

        /// <summary>One material: how it is made or bought, and what it is good for.</summary>
        private void Material(string id) => app.Windows.Over(NameOf(id), column =>
        {
            Content.MaterialDef m = Content.Material(id);
            bool known = m.level <= Works.Level(Village);
            Bag open = Lacking();
            RectTransform top = TownWindows.Shelf(column, Sign(id), 100);
            RectTransform words = TownWindows.Words(top, NameOf(id), known ? Pace(m) : Later(m.level), known ? Kit.Dim : Kit.Bad);
            Stock(words, id, open);
            if (m.rare) Kit.Label(words, Texts.Get("manufactory.rare"), 16, TextAnchor.MiddleLeft, Kit.Dim);
            if (!known) Higher();
            else
            {
                Kit.Size(Kit.Button(top, Texts.Get("manufactory.produce"), () =>
                {
                    int free = Enumerable.Range(0, Works.Slots(Village)).Where(i => i >= Village.lines.Count || Village.lines[i].material == "").DefaultIfEmpty(-1).First();
                    if (free >= 0) Produce(free, id);
                    else Open(Production);
                }, Kit.Go), 150, 60).name = "Button produce " + id;
                RectTransform buy = TownWindows.Shelf(column, Sign(Goods.CROWNS), 80);
                TownWindows.Words(buy, Texts.Get("manufactory.buy"), app.Haste.Purse());
                foreach (int n in new[] { 1, 10, (int)((open.Or(id, 0) + Def.batch - 1) / Def.batch) }.Where(n => n > 0).Distinct().OrderBy(n => n))
                {
                    int count = n;
                    Button b = HasteWindows.ForCrowns(buy, "+" + Texts.Number(n * Def.batch), (long)m.crowns * n, () => app.Try(new PlayerAction { type = "buyMaterial", target = id, count = count }, () => App.Sound.Play("claim")), 110).button;
                    b.name = "Button buy " + n;
                    b.interactable = Village.Amount(Goods.CROWNS) >= (long)m.crowns * n;
                }
            }
            Users(column, id);
        });

        /// <summary>For what the Manufactory cannot make yet: to its own window.</summary>
        private void Higher() => Kit.Size(Kit.Button(app.Windows.Foot(), Texts.Get("manufactory.higher"), () =>
        {
            Village.Building b = Village.buildings.Where(b => b.type == Growth.MANUFACTORY).OrderByDescending(b => b.level).First();
            app.Windows.Forget();
            Ui.Show(b);
        }, Kit.Go), 320, 60);

        /// <summary>Everything that is made of it, and everybody whose higher levels take some.</summary>
        private void Users(RectTransform column, string id)
        {
            TownWindows.Heading(column, Texts.Get("manufactory.for"));
            string levels = string.Join(", ", Content.units.Where(u => u.levels.Exists(l => l.researchCost.ContainsKey(id))).Select(u => Ui.NameOf(u.id))
                .Concat(Content.buildings.Where(b => b.levels.Exists(l => l.cost.ContainsKey(id))).Select(b => b.name)).Distinct());
            if (levels.Length > 0) TownWindows.Note(column, Texts.Get("manufactory.for.levels", levels));
            IEnumerable<string> all = Def.components.Where(c => c.ingredients.ContainsKey(id)).Select(c => c.id).Concat(Def.munitions.Where(m => m.recipes.Exists(r => r.ContainsKey(id))).Select(m => m.id));
            Exhibits.Lay(column, all, Quarter, 58, (row, what) =>
            {
                Content.MunitionDef m = Content.Munition(what);
                Button b = Kit.Size(Kit.Button(row, "", () =>
                {
                    if (m == null) Component(what);
                    else Details(what);
                }, Kit.Shelf), Quarter, 58);
                b.name = "Button for " + what;
                Kit.Pin(Kit.Whole(b.transform, Sign(what)), 0, 0.5f, 6, 0, 46, 46);
                Kit.Fill(Kit.Unbroken(Kit.Label(b.transform, m == null ? NameOf(what) : m.name, 15), Quarter - 62).rectTransform, 58, 2, 4, 2);
            });
        }

        // ---------------------------------------------------------------- components

        private void Assembly(RectTransform column)
        {
            foreach (Village.Assembly o in Village.assemblies)
            {
                int id = o.id;
                RectTransform row = TownWindows.Shelf(column, Sign(o.part), 74);
                Ui.Countdown(TownWindows.Words(row, Texts.Number(o.count * Def.batch) + " x " + NameOf(o.part), ""), o.startedAt, o.endsAt);
                app.Haste.Button(row, Manufactory.ORDER, id);
                Kit.Size(Kit.Button(row, Texts.Get("cancel"), () => app.Try(new PlayerAction { type = "cancelAssembly", building = id }), Kit.Warn), 110, 54);
            }
            int benches = Works.Benches(Village), more = Def.assembly.FindIndex(n => n > benches) + 1;
            Counts(column, Texts.Get("manufactory.benches", Village.assemblies.Count, benches) + (more == 0 ? "" : "   " + Texts.Get("manufactory.more", more)), Village.assemblies.Count < benches);
            Bag open = Lacking();
            foreach (Content.ComponentDef c in Def.components)
            {
                string id = c.id;
                bool known = c.level <= Works.Level(Village);
                RectTransform row = TownWindows.Shelf(column, null, 104);
                Kit.Size(Kit.Button(row, "", () => Component(id), Kit.Plain, Sign(id)), 80, 80).name = "Button part " + id;
                RectTransform words = TownWindows.Words(row, NameOf(id), "");
                Stock(words, id, open);
                Needs(words, Works.PartPrice(Village, c), many, false);
                if (known) Join(row, c, 150, 60);
                else Kit.Size(Kit.Label(row, Later(c.level), 16, TextAnchor.MiddleCenter, Kit.Bad), 150, 60);
            }
        }

        /// <summary>A line of words, and how many components one order shall be about.</summary>
        private void Counts(RectTransform column, string text, bool free)
        {
            RectTransform line = Kit.Size(Kit.Row(column, 6), -1, 50);
            Kit.Size(Kit.Label(line, text, 18, TextAnchor.MiddleLeft, free ? Kit.Gold : Kit.Bad), -1, 48, 1);
            foreach (int one in Orders.Append(Def.orderMost))
            {
                int n = one;
                Kit.Size(Kit.Button(line, Texts.Number(n * Def.batch), () =>
                {
                    many = n;
                    app.Windows.Rebuild();
                }, many == n ? Kit.Go : Kit.Plain, null, 17), 60, 48).name = "Button many " + n;
            }
        }

        /// <summary>The button that begins an order, with the time it takes.</summary>
        private void Join(RectTransform row, Content.ComponentDef c, float width, float height)
        {
            Button go = Kit.Size(Kit.Button(row, Texts.Get("manufactory.assemble") + "\n" + Texts.Time(c.minutes * 60_000L * many), () =>
                app.Try(new PlayerAction { type = "assemble", target = c.id, count = many }, () => App.Sound.Play("hammer")), Kit.Go, null, 17), width, height);
            go.name = "Button assemble " + c.id;
            go.interactable = Village.assemblies.Count < Works.Benches(Village);
        }

        /// <summary>One component: what it takes, where that comes from, and what it is good for.</summary>
        private void Component(string id) => app.Windows.Over(NameOf(id), column =>
        {
            Content.ComponentDef c = Content.Component(id);
            bool known = c.level <= Works.Level(Village);
            RectTransform top = TownWindows.Shelf(column, Sign(id), 100);
            RectTransform words = TownWindows.Words(top, NameOf(id), known ? "" : Later(c.level), Kit.Bad);
            Stock(words, id, Lacking());
            if (known)
            {
                Join(top, c, 170, 66);
                Counts(column, Texts.Get("manufactory.benches", Village.assemblies.Count, Works.Benches(Village)), Village.assemblies.Count < Works.Benches(Village));
            }
            else Higher();
            foreach ((string what, long each) in Loot.Of(Content, Works.PartPrice(Village, c)))
            {
                string from = what;
                long n = each * many, have = Village.Amount(what);
                RectTransform row = TownWindows.Shelf(column, Sign(what), 62);
                TownWindows.Words(row, NameOf(what), "");
                Kit.Size(Kit.Label(row, Texts.Number(have) + " / " + Texts.Number(n), 19, TextAnchor.MiddleRight, have >= n ? Kit.Ink : Kit.Bad), 200, 40);
                Kit.Size(Kit.Button(row, Texts.Get("manufactory.get"), () => Material(from), have >= n ? Kit.Plain : Kit.Go, null, 17), 130, 48).name = "Button need " + what;
            }
            Users(column, id);
        });

        // ---------------------------------------------------------------- munitions

        /// <summary>One munition that can be made: what it is, who can carry it, and what the first level takes.</summary>
        private void Schematic(RectTransform column, Content.MunitionDef m)
        {
            bool known = m.level <= Works.Level(Village);
            int have = Village.pieces.Count(p => p.kind == m.id);
            RectTransform row = TownWindows.Shelf(column, null, 116);
            Look(row, m.id, 0, 92);
            RectTransform words = TownWindows.Words(row, m.name + (have > 0 ? "   x" + have : ""), m.info);
            RectTransform line = Kit.Size(Kit.Row(words, 2), -1, 28);
            foreach (string who in m.fits) Kit.Size(Kit.Whole(line, Face(who)), 28, 28);
            if (!known)
            {
                Kit.Size(Kit.Label(row, Later(m.level), 16, TextAnchor.MiddleCenter, Kit.Bad), 150, 60);
                return;
            }
            Ui.Price(row, m.recipes[0], 76);
            RectTransform side = Kit.Size(Kit.Column(row, 6, TextAnchor.MiddleCenter), 140);
            Step(side, m.id, 0, 140, 52);
            Track(side, m.id, 0, 140, 44);
        }

        /// <summary>The best ones first.</summary>
        private IEnumerable<Village.Piece> Best(IEnumerable<Village.Piece> some) => some.OrderByDescending(p => p.level).ThenByDescending(p => Def.munitions.FindIndex(m => m.id == p.kind)).ThenBy(p => p.id);

        /// <summary>A munition with its level and whoever carries it.</summary>
        internal static Button Card(Transform parent, Content content, Village.Piece p, Pic on, bool ready, Action click)
        {
            Button b = Kit.Size(Kit.Button(parent, "", click, Kit.Shelf), Broad, CardHigh);
            b.name = "Button piece " + p.kind;
            Kit.Pin(Kit.Whole(b.transform, Sign(p.kind)), 0.5f, 1, 0, -4, Broad - 24, Broad - 24);
            if (on != null) Kit.Pin(Kit.Whole(b.transform, on), 1, 1, -2, -2, 40, 40);
            Number(b.transform, p.level);
            if (ready) Kit.Pin(Kit.Picture(b.transform, Sign("hammer")), 0, 1, 4, -44, 26, 26);
            // A name of three lines takes a little of the picture's empty edge.
            Text name = Kit.Unbroken(Kit.Label(b.transform, content.Munition(p.kind).name, 13, TextAnchor.MiddleCenter), Broad - 6);
            Kit.Pin(name, 0.5f, 0, 0, 1, Broad - 6, Mathf.Max(Name, Mathf.Ceil(Kit.High(name, Broad - 6))));
            return b;
        }

        /// <summary>The level in the corner of a picture.</summary>
        private static void Number(Transform card, int level)
        {
            Image plate = Kit.Pin(Kit.Panel(card, Kit.Night, false), 0, 1, 3, -3, 30, 26);
            Kit.Label(plate.transform, level.ToString(), 17, TextAnchor.MiddleCenter, Kit.Gold);
        }

        private void Pieces(RectTransform column)
        {
            if (Village.pieces.Count == 0) TownWindows.Note(column, Texts.Get("manufactory.none"), null, 60);
            foreach (bool on in new[] { true, false })
            {
                List<Village.Piece> here = Best(Village.pieces.Where(p => p.on.Length > 0 == on)).ToList();
                if (here.Count == 0) continue;
                TownWindows.Heading(column, Texts.Get(on ? "manufactory.assigned" : "manufactory.unassigned", here.Count));
                Exhibits.Lay(column, here, Broad, CardHigh, (row, p) => Card(row, Content, p, on ? Face(p.on) : null, Affords(p), () => Details(p.kind, p.id)));
            }
        }

        /// <summary>Whether its next level can be made now.</summary>
        private bool Affords(Village.Piece p)
        {
            Content.MunitionDef m = Content.Munition(p.kind);
            return Gate(m, p.id) == VillageRules.OK && m.recipes[p.level].All(e => Village.Amount(e.Key) >= e.Value);
        }

        /// <summary>What a munition gives whoever carries it: the sentence without his name, which stands over it.</summary>
        private string Gives(string verb, string who, int tenths)
        {
            string word = Content.WordOf(Content.Verb(verb), Content.Wearer(who));
            if (word.Length == 0) return "";
            string text = Texts.Grows(Content, word + ":" + who, tenths);
            string name = Content.Unit(who)?.name ?? Content.Building(who).name;
            if (text.StartsWith(name)) text = text.Substring(name.Length).TrimStart(':', ' ', '\u00a0');
            return text.Length == 0 ? text : char.ToUpper(text[0]) + text.Substring(1);
        }

        /// <summary>What one step of a munition gives, in tenths: a law adds a point where it is about hitpoints, damage or speed.</summary>
        private int Step(Content.GainDef g) => g.tenths + (Content.Verb(g.kind).plain ? 10 * Rules.laws.Sum(Village, "munitions") : 0);

        /// <summary>All that a munition of this level gives him, added up.</summary>
        private string Sum(Village.Piece p, string who) =>
            string.Join(", ", Content.Munition(p.kind).gives.Where(g => g.level <= p.level).GroupBy(g => g.kind).Select(g => Gives(g.Key, who, g.Sum(Step))).Where(g => g.Length > 0));

        /// <summary>A munition of the town, or the schematic of one: what every level gives, and all that can be done with it.</summary>
        private void Details(string kind, int id = 0)
        {
            string on = Village.Munition(id)?.on ?? "";
            if (on.Length > 0) whose = on;
            app.Windows.Over(Content.Munition(kind).name, column =>
            {
                app.Encyclopedia.Explains("manufactory", "munitions");
                Content.MunitionDef m = Content.Munition(kind);
                Village.Piece p = Village.Munition(id);
                if (id != 0 && p == null)
                {
                    app.Windows.Close();
                    return;
                }
                int level = p?.level ?? 0, next = level + 1;
                RectTransform top = Kit.Plate(column, 116, 14);
                Kit.Size(Kit.Whole(top, Sign(kind)), 100, 100);
                RectTransform words = TownWindows.Words(top, p == null ? Texts.Get("manufactory.schematic") : Texts.Get("level.of", level, m.recipes.Count), m.info);
                if (p != null) Kit.Label(words, p.on == "" ? Texts.Get("manufactory.nobody") : Texts.Get("manufactory.on", Bearer(p.on)), 16, TextAnchor.MiddleLeft, p.on == "" ? Kit.Bad : Kit.Gold);
                if (next > m.recipes.Count) Kit.Size(Kit.Label(top, Texts.Get("building.highest"), 17, TextAnchor.MiddleCenter, Kit.Gold), 200, 60);
                else if (next > Works.Most(Village, m)) Kit.Size(Kit.Label(top, Later(m.level), 17, TextAnchor.MiddleCenter, Kit.Bad), 200, 60);
                else
                {
                    Ui.Price(top, m.recipes[level], 76);
                    RectTransform side = Kit.Size(Kit.Column(top, 6, TextAnchor.MiddleCenter), 150);
                    Step(side, kind, id, 150, 54);
                    Track(side, kind, id, 150, 44);
                }

                string who = m.fits.Contains(whose) ? whose : m.fits[0];
                RectTransform all = Kit.Size(Kit.Row(column, 5), -1, 52);
                foreach (string w in m.fits)
                {
                    string other = w;
                    Kit.Size(Kit.Button(all, "", () =>
                    {
                        whose = other;
                        app.Windows.Rebuild();
                    }, other == who ? Kit.Go : Kit.Plain, Face(other)), 52, 52).name = "Button for " + other;
                }
                TownWindows.Heading(column, Texts.Get("manufactory.benefits", Bearer(who)));
                Exhibits.Lay(column, m.gives, Half, 44, (row, g) =>
                {
                    bool has = g.level <= level;
                    RectTransform one = Kit.Size(Kit.Plate(row, 44, 8, has ? null : Kit.Shut), Half, 44);
                    Kit.Size(Kit.Label(one, g.level.ToString(), 18, TextAnchor.MiddleCenter, has ? Kit.Gold : Kit.Dim), 28, 34);
                    string gives = Gives(g.kind, who, Step(g));
                    Kit.Size(Kit.Label(one, gives.Length > 0 ? gives : Texts.Get("manufactory.nothing"), 15, TextAnchor.MiddleLeft, has ? Kit.Ink : Kit.Dim), Half - 60, 40);
                });
                if (p == null) return;
                RectTransform foot = app.Windows.Foot();
                Kit.Size(Kit.Button(foot, Texts.Get("manufactory.assign"), () => Give(id), Kit.Go), 220, 58).name = "Button assign";
                if (p.on.Length > 0) Kit.Size(Kit.Button(foot, Texts.Get("manufactory.unassign"), () => Wear(id, "", 0), Kit.Plain), 220, 58).name = "Button unassign";
                Kit.Size(Kit.Button(foot, Texts.Get("manufactory.salvage"), () => Salvage(p, m), Kit.Warn), 220, 58).name = "Button salvage";
            });
        }

        private void Salvage(Village.Piece p, Content.MunitionDef m)
        {
            void Back()
            {
                Open();
                Details(p.kind, p.id);
            }
            string back = Texts.Amounts(Content, Works.Salvage(p));
            app.Windows.Ask(m.name, Texts.Get("manufactory.salvage.sure", back), Texts.Get("manufactory.salvage"), () =>
            {
                if (app.Try(new PlayerAction { type = "salvage", building = p.id })) App.Sound.Play("claim");
                Open();
            }, Back);
        }

        // ---------------------------------------------------------------- who carries them

        private bool Wear(int piece, string who, int place) => app.Try(new PlayerAction { type = "wear", building = piece, target = who, x = place }, () => App.Sound.Play("place"));

        /// <summary>Everybody with room for munitions, and what they carry.</summary>
        private void Outfit(RectTransform column)
        {
            bool any = false;
            foreach (string hall in Halls)
            {
                List<string> here = Def.wearers.Select(w => w.id).Where(w => (Content.Unit(w)?.facility ?? Defence) == hall && Works.Places(Village, w) > 0).ToList();
                if (here.Count == 0) continue;
                any = true;
                TownWindows.Heading(column, Texts.Get(hall == Defence ? "category.defence" : "facility." + hall));
                Exhibits.Lay(column, here, Half, 88, (row, who) => Carrier(row, who, place => Assign(who, place)));
            }
            if (!any) TownWindows.Note(column, Texts.Get("manufactory.carriers.none"), null, 60);
        }

        /// <summary>What somebody carries, in the window about him.</summary>
        internal void Carries(RectTransform column, string who)
        {
            if (Works.Places(Village, who) > 0) Carrier(Kit.Size(Kit.Row(column, 8, TextAnchor.MiddleCenter), -1, 100), who, place => Assign(who, place));
        }

        /// <summary>Somebody with both places. The second one opens with a level.</summary>
        private void Carrier(RectTransform row, string who, Action<int> choose)
        {
            Transform card = Kit.Size(Kit.Panel(row, Kit.Shelf, false), Half, 88).transform;
            Kit.Pin(Kit.Whole(card, Face(who)), 0, 0.5f, 8, 0, 74, 74);
            Kit.Pin(Kit.Unbroken(Kit.Label(card, Bearer(who), 18), 146), 0, 0.5f, 90, 0, 146, 76);
            int places = Works.Places(Village, who), level = Content.Wearer(who).second;
            for (int i = 0; i < Manufactory.PLACES; i++)
            {
                int place = i;
                bool open = i < places;
                Village.Piece p = Manufactory.Carried(Village, who, i);
                Key b = Kit.Pin(Kit.Button(card, "", () =>
                {
                    if (open) choose(place);
                    else app.Overlay.Notice(Texts.Get("manufactory.second", Bearer(Content.Wearer(who).like), level), true);
                }, open ? Kit.Plain : Kit.Shut), 1, 0.5f, i == 0 ? -84 : -6, 0, 74, 74);
                b.name = "Button place " + who + " " + (i + 1);
                if (!open)
                {
                    Kit.Pin(Kit.Picture(b.transform, Sign("lock")), 0.5f, 1, 0, -8, 34, 34);
                    Kit.Pin(Kit.OneLine(Kit.Label(b.transform, Texts.Get("level.short", level), 15, TextAnchor.MiddleCenter, Kit.Dim)), 0.5f, 0, 0, 4, 70, 24);
                }
                else if (p == null) Kit.Fill(Kit.Whole(b.Face, Icons.Part("add")), 10, 6, 10, 6);
                else
                {
                    Kit.Fill(Kit.Whole(b.Face, Sign(p.kind)), 4, 0, 4, 0);
                    Number(b.Face, p.level);
                }
            }
        }

        /// <summary>Whether somebody has the level that this munition asks for.</summary>
        private bool Able(string munition, string who) => Works.Grade(Village, who) >= Manufactory.Needs(Content.Munition(munition), who);

        private string Asks(string munition, string who) => Bearer(who) + " (" + Texts.Get("level", Manufactory.Needs(Content.Munition(munition), who)) + ")";

        /// <summary>What shall be carried in this place: all that suits, and what else could be made for it.</summary>
        private void Assign(string who, int place) => app.Windows.Over(Bearer(who) + "   " + Texts.Get("manufactory.place", place + 1), column =>
        {
            Village.Piece beside = Manufactory.Carried(Village, who, 1 - place);
            List<Village.Piece> suits = Best(Village.pieces.Where(p => Content.Munition(p.kind).fits.Contains(who))).ToList();
            foreach (Village.Piece p in suits)
            {
                int id = p.id;
                bool here = p.on == who && p.place == place, able = Able(p.kind, who), twice = beside != null && beside != p && beside.kind == p.kind;
                RectTransform row = TownWindows.Shelf(column, null, 92);
                Look(row, p.kind, id, 78);
                RectTransform words = TownWindows.Words(row, Content.Munition(p.kind).name + "   " + Texts.Get("level", p.level), Sum(p, who));
                if (!able) Kit.Label(words, Texts.Get("manufactory.needs", Asks(p.kind, who)), 15, TextAnchor.MiddleLeft, Kit.Bad);
                else if (twice && !here) Kit.Label(words, Texts.Reason(VillageRules.TWICE), 15, TextAnchor.MiddleLeft, Kit.Bad);
                if (p.on.Length > 0 && !here) Kit.Label(words, Texts.Get("manufactory.on", Bearer(p.on)), 15, TextAnchor.MiddleLeft, Kit.Gold);
                Button b = Kit.Size(Kit.Button(row, Texts.Get(here ? "manufactory.unassign" : "manufactory.assign"), () =>
                {
                    if (Wear(id, here ? "" : who, place)) app.Windows.Close();
                }, here ? Kit.Warn : Kit.Go, null, 18), 150, 58);
                b.name = "Button wear " + p.kind;
                b.interactable = here || able && !twice;
            }
            List<Content.MunitionDef> others = Def.munitions.Where(m => m.fits.Contains(who) && !suits.Exists(p => p.kind == m.id)).ToList();
            if (others.Count == 0) return;
            TownWindows.Heading(column, Texts.Get("manufactory.tab.schematics"));
            foreach (Content.MunitionDef m in others) Schematic(column, m);
        });

        /// <summary>Who shall carry this munition. Whatever is in the chosen place now is laid aside.</summary>
        private void Give(int id) => app.Windows.Over(Texts.Get("manufactory.to"), column =>
        {
            Village.Piece p = Village.Munition(id);
            if (p == null) return;
            List<string> fit = Content.Munition(p.kind).fits, there = fit.Where(w => Works.Places(Village, w) > 0).ToList(), can = there.Where(w => Able(p.kind, w)).ToList();
            TownWindows.Note(column, Texts.Get(there.Count == 0 ? "manufactory.carriers.none" : "manufactory.to.how"), null, 44);
            Exhibits.Lay(column, can, Half, 88, (row, who) => Carrier(row, who, place =>
            {
                if (Wear(id, who, place)) app.Windows.Close();
            }));
            if (can.Count < there.Count) TownWindows.Note(column, Texts.Get("manufactory.needs", string.Join(", ", there.Except(can).Select(w => Asks(p.kind, w)))), Kit.Bad, 60);
        });
    }
}
