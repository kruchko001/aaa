using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>What Crowns and speed-ups can do: buy whatever is missing for a price, finish work earlier, sign a Peace Treaty, train the fallen again.</summary>
    internal sealed class HasteWindows
    {
        private readonly App app;

        public HasteWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private TownWindows Ui => app.TownWindows;

        // ---------------------------------------------------------------- parts

        /// <summary>A button that says what it costs in Crowns; 0 is free. The second value shows another price on it.</summary>
        internal static (Key button, Action<long> show) ForCrowns(Transform parent, string text, long crowns, Action click, float width = 150, float height = 60)
        {
            Key b = Kit.Size(Kit.Button(parent, "", click, Kit.Crowns), width, height);
            b.name = "Button " + text;
            RectTransform lines = Kit.Column(b.Face, 0, TextAnchor.MiddleCenter);
            float part = Mathf.Min(1, height * 0.7f / 41); // a low button has lower lines
            Text says = Kit.Size(Kit.OneLine(Kit.Label(lines, text, 15, TextAnchor.MiddleCenter)), width - 18, 18 * part);
            RectTransform row = Kit.Size(Kit.Row(lines, 3, TextAnchor.MiddleCenter), width - 18, 23 * part);
            Text number = Kit.Label(row, "", Mathf.RoundToInt(19 * part), TextAnchor.MiddleRight);
            number.horizontalOverflow = HorizontalWrapMode.Overflow;
            RawImage crown = Kit.Size(Kit.Picture(row, Icons.Of("sign/" + Goods.CROWNS)), 23 * part, 23 * part);
            foreach (Text t in new[] { says, number }) Kit.Rim(t, Kit.Crowns.rim);
            void Show(long n)
            {
                string now = n == 0 ? Texts.Get("free") : Texts.Number(n);
                if (number.text != now) number.text = now;
                if (crown.gameObject.activeSelf != n > 0) crown.gameObject.SetActive(n > 0);
            }
            Show(crowns);
            return (b, Show);
        }

        // ---------------------------------------------------------------- whatever is missing

        /// <summary>Asks whether Crowns shall make up for what is missing for an action. False if they cannot.</summary>
        public bool Offer(PlayerAction a, Action then)
        {
            Bag lacks = a.crowns ? null : Client.Lacking(a);
            if (lacks == null || lacks.Count == 0) return false;
            if (Rules.haste.Worth(Village, lacks) < 0) return app.Foundry.Lead(lacks);
            Bag price = new(); // the stores go on filling while the question stands
            foreach (KeyValuePair<string, long> e in lacks) price[e.Key] = Village.Amount(e.Key) + e.Value;
            Afford(price, crowns =>
            {
                (a.crowns, a.agreed) = (true, crowns);
                app.Try(a, then);
            }, a.type == "train");
            return true;
        }

        /// <summary>
        /// Goes on at once if the town has what something costs. If not, it asks whether Crowns shall make up for it, and says how many the player has agreed to.
        /// held: for no more than the stores could hold. what: a line that says for what, where it is not all the player has asked for.
        /// </summary>
        public void Afford(Bag price, Action<long> then, bool held = false, string what = null)
        {
            Bag missing = Rules.haste.Missing(Village, price, 1);
            if (missing.Count == 0)
            {
                then(0);
                return;
            }
            if (held && !Rules.haste.Holds(Village, missing))
            {
                app.Overlay.Notice(Texts.Get("missing.room"), true);
                return;
            }
            app.Windows.Over(Texts.Get("missing"), column =>
            {
                Bag still = Rules.haste.Missing(Village, price, 1);
                if (still.Count == 0)
                {
                    app.Windows.Close();
                    return;
                }
                long crowns = Rules.haste.Worth(Village, still), have = Village.Amount(Goods.CROWNS);
                TownWindows.Note(column, Texts.Get("missing.how"), Kit.Ink, 60, TextAnchor.MiddleCenter);
                if (what != null) TownWindows.Heading(column, what);
                foreach ((string id, long n) in Loot.Of(Content, still))
                    TownWindows.Words(TownWindows.Shelf(column, Loot.Picture(Content, id), 64), Texts.Number(n) + "  " + Loot.Name(Content, id, n), "");
                TownWindows.Note(column, Purse(), have < crowns ? Kit.Bad : Kit.Dim, 40, TextAnchor.MiddleCenter);
                RectTransform foot = app.Windows.Foot();
                Kit.Size(Kit.Button(foot, Texts.Get("no"), app.Windows.Close), 200, 60);
                ForCrowns(foot, Texts.Get("missing.buy"), crowns, () =>
                {
                    app.Windows.Close();
                    then(crowns);
                }, 240).button.interactable = have >= crowns;
            });
        }

        /// <summary>
        /// Nobody is free for an action: asks whether the work that costs the least to finish, or as many as it takes, shall end for Crowns, so that it can be done after all.
        /// False if that does not help.
        /// </summary>
        public bool Relieve(PlayerAction a, Action then)
        {
            Bag lacks = Client.Lacking(a);
            if (lacks == null) return false;
            long crew = Rules.Citizens(Village) - Rules.BusyCitizens(Village) + lacks.Or(VillageRules.CITIZENS, 0);
            List<Haste.Hold> Ends() => Rules.haste.ToFree(Village, crew - Rules.Citizens(Village) + Rules.BusyCitizens(Village), Client.Now);
            if (Ends() == null) return false;
            app.Windows.Over(Texts.Get("hands"), column =>
            {
                List<Haste.Hold> ends = Ends();
                if (ends == null || ends.Count == 0) // somebody has come home while the question stood
                {
                    app.Windows.Close();
                    return;
                }
                TownWindows.Note(column, Texts.Get("hands.how"), Kit.Ink, 60, TextAnchor.MiddleCenter);
                foreach (Haste.Hold h in ends)
                {
                    (Pic look, string name, long from) = Of(h.what, h.building);
                    Ui.Countdown(TownWindows.Words(TownWindows.Shelf(column, look, 84), name, ""), from, Client.Now + Left(h.what, h.building));
                }
                TownWindows.Note(column, Purse(), Kit.Dim, 40, TextAnchor.MiddleCenter);
                long All() => ends.Sum(h => Price(h.what, h.building));
                RectTransform foot = app.Windows.Foot();
                Kit.Size(Kit.Button(foot, Texts.Get("no"), app.Windows.Close), 200, 60);
                (Key go, Action<long> show) = ForCrowns(foot, Texts.Get("hurry.finish"), All(), () =>
                {
                    app.Windows.Close();
                    if (ends.All(h => Left(h.what, h.building) == 0 || app.Try(new PlayerAction { type = "finish", target = h.what, building = h.building }))) app.Try(a, then);
                }, 240);
                app.Windows.Live(() =>
                {
                    show(All());
                    go.interactable = Village.Amount(Goods.CROWNS) >= All();
                });
            });
            return true;
        }

        // ---------------------------------------------------------------- work that is under way

        /// <summary>Everything that could be done sooner, as the rules call it.</summary>
        private IEnumerable<(string what, int building)> Works()
        {
            foreach (Village.Building b in Village.buildings)
                if (b.job != null) yield return (Haste.BUILDING, b.id);
            foreach (Village.Clearing c in Village.clearings) yield return (Haste.CLEARING, c.plot);
            if (Village.paving != null) yield return (Haste.PAVING, 0);
            if (Depot.OutAt(Village) > Client.Now) yield return (Depot.VAULT, 0);
            foreach (Village.Study s in Ui.Studies)
                if (s.endsAt > Client.Now) yield return (s == Village.study ? Haste.STUDY : Haste.SECOND_STUDY, 0);
            foreach (string house in Village.lessons.Keys) yield return (house, 0);
            foreach (KeyValuePair<string, Village.Queue> q in Village.queues)
                if (q.Value.batches.Count > 0) yield return (Haste.QUEUE + q.Key, 0);
            foreach (Village.Assembly o in Village.assemblies) yield return (Manufactory.ORDER, o.id);
            for (int i = 0; i < Village.voyages.Count; i++)
                if (Left(Haste.VOYAGE, i) > 0) yield return (Haste.VOYAGE, i);
        }

        private long Left(string what, int building) => Rules.haste.Left(Village, what, building, Client.Now);

        /// <summary>What it looks like, what it is, and when it began.</summary>
        private (Pic look, string name, long from) Of(string what, int building)
        {
            if (what.StartsWith(Haste.QUEUE))
            {
                string hall = what.Substring(Haste.QUEUE.Length);
                Village.Batch first = Village.queues[hall].batches[0];
                Content.TacticDef t = Content.Tactic(first.item);
                return (t != null ? Loot.Tactic(t) : Nations.UnitPicture(Village.nation, first.item, Village.UnitLevel(first.item)), Texts.Get("hurry.queue", Texts.Get("facility." + hall)), Village.queues[hall].since);
            }
            if (what.StartsWith(Haste.REST))
            {
                string general = what.Substring(Haste.REST.Length);
                return (Icons.Of("unit/" + general), Content.Unit(general).name, Client.Now); // nobody has written down when it began
            }
            switch (what)
            {
                case Haste.BUILDING:
                    Village.Building b = Village.At(building);
                    Content.BuildingDef def = Content.Building(b.type);
                    return (Ui.Look(def, b.level + 1), def.Called(b.level + 1) + "   " + Texts.Get("level", b.level + 1), b.job.startedAt);
                case Haste.CLEARING:
                    return (Icons.Of("thing/tree"), Texts.Get("land.busy"), Rules.ClearingAt(Village, building).startedAt);
                case Haste.PAVING:
                    return (Ui.Look(Content.Building(Land.ROAD), Village.paved + 1), Texts.Get("road.paving", Village.paved + 1), Village.paving.startedAt);
                case Depot.VAULT:
                    return (Icons.Of("sign/" + Village.deposit), Texts.Number(Village.deposited) + "  " + Loot.Name(Content, Village.deposit), Depot.OutAt(Village) - Content.depot.outSeconds * 1000L);
                case Haste.SENDING:
                    Village.Building house = Village.At(building);
                    Content.TacticDef army = Content.Tactic(Rules.eventBuildings.Army(Village, house));
                    return (Loot.Tactic(army), army.name, house.since);
                case Haste.ERRAND:
                case Haste.RIPENING:
                    Village.Building tree = Village.At(building);
                    Content.ThingDef there = ThingAt(building);
                    return (tree != null ? Ui.Look(Content.Building(tree.type), tree.level) : Icons.Of("thing/" + there.id), there.name, what == Haste.RIPENING ? tree.since : Rules.land.Errand(Village, building).startedAt);
                case Haste.VOYAGE:
                    Village.Voyage ship = Village.voyages[building];
                    return (Icons.Of("sign/voyage"), Content.Port(ship.to).name, ship.startedAt);
                case Manufactory.ORDER:
                    Village.Assembly order = Manufactory.Order(Village, building);
                    return (Icons.Of("sign/" + order.part), order.count + " x " + Loot.Name(Content, order.part), order.startedAt);
                case Haste.STUDY:
                case Haste.SECOND_STUDY:
                    Village.Study s = what == Haste.STUDY ? Village.study : Village.secondStudy;
                    (Pic look, string name) = Ui.Studied(s);
                    return (look, name, s.startedAt);
                default:
                    Village.Lesson l = Village.lessons[what];
                    (Pic picture, string subject) = app.Growth.Taught(l);
                    return (picture, subject, l.startedAt);
            }
        }

        /// <summary>What lies there, or which tree or mine it is.</summary>
        private Content.ThingDef ThingAt(int id) => Content.Thing(Village.At(id)?.type ?? Village.Lying(id).kind);

        /// <summary>What it says on the button that ends this work. Whatever rests has a word of its own.</summary>
        internal string Word(string what, int building) => what == Haste.RIPENING ? "ripen." + ThingAt(building).id : "hurry.finish";

        /// <summary>A button beside running work. The last minutes are free and need no question; before that it opens the window with everything that helps.</summary>
        internal void Button(RectTransform row, string what, int building = 0, float width = 120, float height = 58)
        {
            (_, Action<long> show) = ForCrowns(row, Texts.Get("hurry.finish"), Price(what, building), () => Finish(what, building), width, height);
            app.Windows.Live(() => show(Price(what, building)));
        }

        /// <summary>How many Crowns there are, beside what costs some.</summary>
        internal string Purse() => Texts.Count(Village.Amount(Goods.CROWNS), "crowns.have", Village.Amount(Goods.CROWNS));

        /// <summary>What it costs at this moment to end that work. 0 is free.</summary>
        internal long Price(string what, int building) => Rules.haste.CrownsToEnd(Village, what, Left(what, building));

        /// <summary>What the button does.</summary>
        internal void Finish(string what, int building)
        {
            if (Price(what, building) == 0) Done(what, building);
            else Hurry(what, building);
        }

        /// <summary>
        /// The second button beside one that begins something: it is begun and finished in the same moment, and Crowns make up for whatever is missing.
        /// There is none, and null comes back, for what ends within the minutes that are free anyway.
        /// </summary>
        internal Key AtOnce(Transform row, PlayerAction a, Bag price, long ms, bool able, Func<string> work, Action then, float width = 120, float height = 58)
        {
            long time = Rules.haste.CrownsToEnd(Village, a.type is "place" or "upgrade" ? Haste.BUILDING : a.type == "learn" ? Rules.growth.HouseOf(a.target) : a.type, ms), lacks = Rules.haste.Worth(Village, Rules.haste.Missing(Village, price, 1)), all = time + lacks;
            if (time == 0 || lacks < 0) return null;
            Key go = ForCrowns(row, Texts.Get("hurry.now"), all, () => app.Windows.Over(Texts.Get("hurry.now"), column =>
            {
                TownWindows.Note(column, Texts.Get("hurry.sure", Texts.Number(all)), Kit.Ink, 120, TextAnchor.MiddleCenter);
                TownWindows.Note(column, Purse(), Kit.Dim, 40, TextAnchor.MiddleCenter);
                RectTransform foot = app.Windows.Foot();
                Kit.Size(Kit.Button(foot, Texts.Get("no"), app.Windows.Close), 200, 60);
                ForCrowns(foot, Texts.Get("hurry.now"), all, () =>
                {
                    app.Windows.Close();
                    (a.crowns, a.agreed) = (lacks > 0, lacks); // no more than the button has said, whatever raiders have taken meanwhile
                    app.Try(a, () => app.Try(new PlayerAction { type = "finish", target = work(), building = a.building }, then));
                }, 240);
            }), width, height).button;
            go.interactable = able && Village.Amount(Goods.CROWNS) >= all;
            return go;
        }

        private void Done(string what, int building) => app.Try(new PlayerAction { type = "finish", target = what, building = building }, () =>
        {
            if (what != Haste.ERRAND) App.Sound.Play(what == Haste.RIPENING ? "ready" : what == Haste.VOYAGE ? "sail" : "hammer"); // whoever comes home is heard anyway
        });

        /// <summary>Everything that ends this work earlier.</summary>
        public void Hurry(string what, int building) => app.Windows.Over(Texts.Get("hurry"), column =>
        {
            long left = Left(what, building);
            if (left == 0)
            {
                app.Windows.Close();
                return;
            }
            (Pic look, string name, long from) = Of(what, building);
            RectTransform top = TownWindows.Shelf(column, look, 110);
            Ui.Countdown(TownWindows.Words(top, name, ""), from, Client.Now + left);
            if (what is Haste.BUILDING or Laws.LIBRARY or Laws.UNIVERSITY) app.Alliance.HelpButton(top, what, building);

            RectTransform all = TownWindows.Shelf(column, Icons.Of("sign/finish"), 84);
            long free = Rules.haste.FreeMs(Village, what);
            TownWindows.Words(all, Texts.Get("hurry.now"), free == 0 ? "" : Texts.Get("hurry.free", Texts.Time(free)));
            (Button go, Action<long> show) = ForCrowns(all, Texts.Get(Word(what, building)), Price(what, building), () => Done(what, building));
            app.Windows.Live(() =>
            {
                show(Price(what, building));
                go.interactable = Village.Amount(Goods.CROWNS) >= Price(what, building);
            });

            if (what == Haste.ERRAND)
            {
                Content.ThingDef d = ThingAt(building);
                Bag over = Rules.goods.Spills(Village, Rules.land.Brings(Village, d, Rules.land.Home(Village, d) + 1, Village.Lying(building) is { left: <= 1 }, Village.At(building)));
                if (over.Count > 0) TownWindows.Note(column, Texts.Get("hurry.full", Texts.Amounts(Content, over)), Kit.Bad, 40, TextAnchor.MiddleCenter);
            }
            if (what.StartsWith(Haste.REST) || what is Haste.ERRAND or Haste.RIPENING) return; // speed-ups are for work
            TownWindows.Heading(column, Texts.Get("hurry.items"));
            bool any = false;
            foreach (Content.ItemDef i in Content.items.Where(i => i.minutes > 0 && Haste.Suits(i, what) && Village.bag.Or(i.id, 0) > 0))
            {
                any = true;
                long each = Rules.haste.MinutesMs(Village, i);
                int have = Village.bag[i.id], needed = (int)Math.Min(have, (left + each - 1) / each);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + i.id), 78);
                TownWindows.Words(row, i.name + "   x" + have, Texts.Get("hurry.each", Texts.Time(each)));
                foreach (int n in new[] { 1, needed }.Where(n => n > 0).Distinct())
                    Kit.Size(Kit.Button(row, n == 1 ? Texts.Get("bag.use") : Texts.Get("hurry.use", n), () => Speed(i, n, what, building), Kit.Go), 120, 56);
            }
            if (!any) TownWindows.Note(column, Texts.Get(what.StartsWith(Haste.QUEUE) ? "hurry.none.queue" : "hurry.none"), null, 50);
        });

        private void Speed(Content.ItemDef i, int count, string what, int building) =>
            app.Try(new PlayerAction { type = "speed", item = i.id, count = count, target = what, building = building }, () => App.Sound.Play(what == Haste.VOYAGE ? "sail" : "hammer"));

        /// <summary>A line for all work that is under way, each with its button: it ends the work, or uses one of these on it. Returns whether there was any.</summary>
        internal bool Table(RectTransform column, Func<string, bool> which = null, Content.ItemDef one = null)
        {
            bool any = false;
            foreach ((string what, int building) in Works())
            {
                if (which != null && !which(what)) continue;
                any = true;
                (Pic look, string name, long from) = Of(what, building);
                RectTransform row = TownWindows.Shelf(column, look, 78);
                Ui.Countdown(TownWindows.Words(row, name, ""), from, Client.Now + Left(what, building));
                if (one == null) Button(row, what, building);
                else Kit.Size(Kit.Button(row, Texts.Get("bag.use"), () => Speed(one, 1, what, building), Kit.Go), 120, 56);
            }
            return any;
        }

        // ---------------------------------------------------------------- what lies in the Archive

        /// <summary>For what shall it be used? Blessings and treaties work for the whole town at once.</summary>
        public void Use(Content.ItemDef i)
        {
            if (i.chest.Count > 0) app.Mind(i.chest, () => app.Bring(new PlayerAction { type = "use", target = i.id }, i.shipment ? null : i));
            else if (i.minutes > 0) app.Windows.Over(i.name, column =>
            {
                if (Village.bag.Or(i.id, 0) == 0)
                {
                    app.Windows.Close();
                    return;
                }
                TownWindows.Note(column, Texts.Get("hurry.which") + "   x" + Village.bag.Or(i.id, 0));
                if (!Table(column, what => Haste.Suits(i, what), i)) TownWindows.Note(column, Texts.Get("hurry.idle"), null, 60);
            });
            else if (i.builds.Length > 0)
            {
                if (Rules.eventBuildings.Standing(Village) != null)
                {
                    app.Overlay.Notice(Texts.Reason(VillageRules.ONE_AT_A_TIME), true);
                    return;
                }
                app.Windows.Close();
                app.Town.BeginPlacing(i.builds);
            }
            else if (i.directive.Length > 0) app.Growth.Fly();
            else if (i.piece != null) app.Exhibits.Unpack(i);
            else if (i.invites.Length > 0) app.Chambers.Unpack(i);
            else if (i.manual == "wall") app.Windows.Over(i.name, Walls);
            else if (i.manual == "general") app.Windows.Over(i.name, Generals);
            else app.Try(new PlayerAction { type = "use", target = i.id }, () => App.Sound.Play("claim"));
        }

        /// <summary>What it takes to raise this wall, and as many more of its level, with manuals. Null if the town has none, or if they do nothing for it.</summary>
        internal Bag Manuals(Content.BuildingDef def, int next, int pieces)
        {
            string manual = Content.items.Find(i => i.manual == "wall").id;
            return Haste.ByManual(def) && next > 1 && Village.bag.Or(manual, 0) > 0 ? new Bag { [manual] = pieces * Rules.haste.WallManuals(Village, next) } : null;
        }

        /// <summary>Raises a piece of wall with manuals, and those others with it.</summary>
        internal void Teach(int first, IReadOnlyCollection<int> others, Action then) => app.Try(new PlayerAction
        {
            type = "use", target = Content.items.Find(i => i.manual == "wall").id, building = first, count = 1 + others.Count, item = string.Join(",", others),
        }, then);

        private void Walls(RectTransform column)
        {
            TownWindows.Note(column, Texts.Get("manual.wall"));
            string manual = Content.items.Find(i => i.manual == "wall").id;
            foreach (IGrouping<(string type, int level), Village.Building> g in Village.buildings.Where(b => Haste.ByManual(Content.Building(b.type)) && b.level > 0 && b.job == null)
                .GroupBy(b => (b.type, b.level)).OrderBy(g => g.Key.type).ThenBy(g => g.Key.level))
            {
                Content.BuildingDef def = Content.Building(g.Key.type);
                bool last = g.Key.level >= def.levels.Count, able = !last && def.At(g.Key.level + 1).era <= Rules.Era(Village);
                RectTransform row = TownWindows.Shelf(column, Ui.Look(def, g.Key.level + (last ? 0 : 1)), 78);
                TownWindows.Words(row, def.Called(g.Key.level) + "   " + Texts.Get("level", g.Key.level) + (last ? "" : " > " + (g.Key.level + 1)),
                    able ? Texts.Get("building.alike", g.Count()) : last ? Texts.Get("building.highest") : Ui.NeedsEra(def.At(g.Key.level + 1).era), able ? Kit.Dim : Kit.Bad);
                int first = g.First().id, asks = Rules.haste.WallManuals(Village, g.Key.level + 1);
                Kit.Size(Kit.Button(row, Texts.Get("hurry.use", asks), () => Teach(first, Array.Empty<int>(), () =>
                {
                    App.Sound.Play("done");
                    if (Village.bag.Or(manual, 0) == 0) app.Windows.Close();
                }), Kit.Go), 130, 56).interactable = able && Village.bag.Or(manual, 0) >= asks;
            }
        }

        private void Generals(RectTransform column)
        {
            string manual = Content.items.Find(i => i.manual == "general").id;
            if (Village.generals.Count == 0) TownWindows.Note(column, Texts.Get("general.none"), null, 60);
            foreach (KeyValuePair<string, Village.General> g in Village.generals)
            {
                string id = g.Key;
                RectTransform row = TownWindows.Shelf(column, Icons.Of("unit/" + id), 78);
                string gate = Rules.growth.LessonGate(Village, id);
                bool last = gate == VillageRules.MAX_LEVEL;
                string why = last ? Texts.Get("building.highest") : gate != VillageRules.OK ? app.Growth.Hindrance(Growth.CASTLE, id, gate)
                    : app.Growth.Taught(id) ? Texts.Reason(VillageRules.BUSY) : Rules.voyages.Has(Village, id) ? Texts.Reason(VillageRules.GENERAL_AWAY) : "";
                TownWindows.Words(row, Content.Unit(id).name + "   " + Texts.Get("level", g.Value.level) + (last ? "" : " > " + (g.Value.level + 1)), why, last ? Kit.Gold : Kit.Bad);
                if (last) continue;
                int asks = Rules.haste.Manuals(g.Value.level + 1);
                Kit.Size(Kit.Button(row, Texts.Get("hurry.use", asks), () => app.Try(new PlayerAction { type = "use", target = manual, item = id }, () =>
                {
                    App.Sound.Play("done");
                    if (Village.bag.Or(manual, 0) == 0) app.Windows.Close();
                }), Kit.Go), 130, 56).interactable = why.Length == 0 && Village.bag.Or(manual, 0) >= asks;
            }
        }

        // ---------------------------------------------------------------- Peace Treaties

        /// <summary>Peace for Crowns, or with a treaty from the inventory.</summary>
        public void Treaty() => app.Windows.Open(Texts.Get("treaty"), column =>
        {
            bool peace = Client.ShieldUntil > Client.Now, tired = Village.treatyAt > Client.Now;
            RectTransform top = TownWindows.Shelf(column, Icons.Of("sign/shield"), 100);
            Text state = TownWindows.Words(top, Texts.Get(peace ? "treaty.peace" : "treaty.open"), " ", peace ? Kit.Gold : Kit.Bad).GetComponentsInChildren<Text>()[1];
            app.Windows.Live(() =>
            {
                if (Client.ShieldUntil > Client.Now != peace || Village.treatyAt > Client.Now != tired) app.Windows.MarkDirty();
                state.text = peace ? Texts.Get("treaty.left", Texts.Time(Client.ShieldUntil - Client.Now)) : Texts.Get("treaty.how");
            });
            TownWindows.Note(column, Texts.Get("treaty.rules"), null, 60);
            if (tired && !peace)
            {
                Text wait = Kit.Size(Kit.Label(column, "", 18, TextAnchor.MiddleLeft, Kit.Bad), -1, 34);
                app.Windows.Live(() => wait.text = Texts.Get("treaty.wait", Texts.Time(Village.treatyAt - Client.Now)));
            }
            for (int i = 0; i < Content.haste.treaties.Count; i++)
            {
                Content.TreatyDef t = Content.haste.treaties[i];
                int which = i;
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/shield"), 78);
                TownWindows.Words(row, Texts.Get(t.days == 1 ? "treaty.day" : "treaty.days", t.days), Texts.Get("treaty.again", t.wait));
                ForCrowns(row, Texts.Get("treaty.sign"), t.crowns, () => app.Try(new PlayerAction { type = "treaty", x = which }, () => App.Sound.Play("claim")))
                    .button.interactable = !peace && !tired && Village.Amount(Goods.CROWNS) >= t.crowns;
            }
            foreach (Content.ItemDef i in Content.items.Where(i => Village.bag.Or(i.id, 0) > 0 && i.gives.Any(g => g.kind == Goods.TREATY)))
            {
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + i.id), 78);
                TownWindows.Words(row, i.name + "   x" + Village.bag[i.id], i.info);
                Kit.Size(Kit.Button(row, Texts.Get("bag.use"), () => Use(i), Kit.Go), 150, 60).interactable = !peace;
            }
        });

        /// <summary>For how long the Eiffel Tower brings peace to this town.</summary>
        internal long Peace(Content.BuildingDef tower) => tower.truceHours * 3_600_000L * (100 + Rules.Bonus(Village.nation, "shield")) / 100;

        /// <summary>It starts a Peace Treaty once the player has said yes, unless there is one already.</summary>
        public void Tower(int id)
        {
            Village.Building b = Village.At(id);
            if (b == null) return; // gone since the button was drawn
            if (Client.Peace) app.Overlay.Notice(Texts.Reason(VillageRules.TREATY_RUNS), true);
            else app.Windows.Ask(Texts.Get("treaty"), Texts.Get("treaty.tower", Texts.Time(Peace(Content.Building(b.type)))), Texts.Get("yes"), () =>
                app.Try(new PlayerAction { type = "treaty", building = id }, () => App.Sound.Play("claim")));
        }

        // ---------------------------------------------------------------- the fallen

        /// <summary>Troops that did not come back can be trained again all at once.</summary>
        public bool Fallen => Village.lost.Count > 0 && !Early && Rules.haste.Replacements(Village).Count > 0;

        /// <summary>The first ages cannot do that yet.</summary>
        private bool Early => Rules.Era(Village) < Content.haste.retrainEra;

        /// <summary>Everybody who fell in the last battles, and what it takes to have them again.</summary>
        internal void Retrain() => app.Windows.Over(Texts.Get("retrain"), column =>
        {
            const int Beside = 7;
            if (Village.lost.Count == 0)
            {
                app.Windows.Close();
                return;
            }
            Tally who = Rules.haste.Replacements(Village);
            string closed = Rules.haste.Closed(Village);
            if (Early) TownWindows.Note(column, Ui.NeedsEra(Content.haste.retrainEra), Kit.Bad, 60);
            else if (who.Count == 0) TownWindows.Note(column, closed == "" ? Texts.Get("retrain.full") : Ui.Closed(closed), Kit.Bad, 60);
            RectTransform row = null;
            int k = 0;
            foreach (KeyValuePair<string, int> u in who.Count > 0 ? who : Village.lost)
            {
                Content.TacticDef t = Content.Tactic(u.Key);
                if (k++ % Beside == 0) row = Kit.Size(Kit.Row(column, 6), -1, 108);
                TownWindows.Some(row, t != null ? Loot.Tactic(t) : Nations.UnitPicture(Village.nation, u.Key, Village.UnitLevel(u.Key)), "x" + u.Value, 108);
            }
            if (Rules.haste.Instant(Village)) TownWindows.Note(column, Texts.Get("retrain.instant"), Kit.Gold);
            if (who.Count > 0 || closed != "") Ui.Buy(app.Windows.Foot(), Texts.Get("retrain.go"), Rules.haste.ReplacePrice(Village, who), () => app.Try(new PlayerAction { type = "retrain" }, () => App.Sound.Play("train")), 300, 66, 0, true).interactable = who.Count > 0 && !Early;
        });
    }
}
