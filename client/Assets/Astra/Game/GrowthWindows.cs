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
    /// The houses in which a town goes on growing: Library and University, Castle, Council Chambers, Museum
    /// and Manufactory, and one view of everything it has grown into so far.
    /// </summary>
    internal sealed class GrowthWindows
    {
        private static readonly string[] Houses = { Command.ACADEMY, Laws.LIBRARY, Council.HOUSE, Growth.CASTLE, Laws.UNIVERSITY, Museum.HOUSE, Growth.MANUFACTORY, Command.DRONES };
        /// <summary>What stands for an effect that is not about one building, one unit or one thing: by its name, by the last word of it, or by the first.</summary>
        private static readonly Dictionary<string, string> Kinds = new()
        {
            ["gathering"] = "building/farm", ["stores"] = "building/mill", ["building"] = "sign/hammer", ["training"] = "building/barracks", ["study"] = "building/library",
            ["raided"] = "building/market", ["bounty"] = "sign/laurel", ["capacity"] = "building/barracks", ["strength"] = "building/wall", ["guns"] = "building/tower",
            ["guard"] = "building/garrison", ["light"] = "building/waracademy", ["tactics"] = "building/waracademy", ["generals"] = "unit/alexander", ["speed"] = "unit/attackheli",
            ["healing"] = "sign/heal", ["traps"] = "building/claymore", ["trap"] = "building/claymore", ["silo"] = "building/missilesilo", ["missiles"] = "sign/missile", ["refund"] = "sign/shield",
            ["harvest"] = "thing/tree", ["gather"] = "thing/tree", ["clear"] = "thing/tree", ["land"] = "sign/flag", ["flush"] = "thing/deer", ["game"] = "thing/deer", ["hunt"] = "thing/deer",
            ["toll"] = "sign/toll", ["blessing"] = "building/temple", ["goods"] = "sign/goods", ["interest"] = "building/vault", ["boat"] = "sign/ship", ["voyage"] = "sign/voyage", ["chest"] = "sign/chest",
            ["wonders"] = "building/stonehenge", ["wonder"] = "building/stonehenge", ["domination"] = "sign/star", ["warReward"] = "sign/war-conqueror", ["warRoom"] = "building/commandpost",
            ["law"] = "sign/law", ["nation"] = "sign/l-army", ["library"] = "building/library", ["museum"] = "building/museum", ["warhall"] = "building/museum",
            ["craft"] = "sign/artifact", ["drone"] = "sign/drone", ["scan"] = "unit/recon", ["blacksmith"] = "building/blacksmith", ["forge"] = "sign/module", ["materials"] = "sign/iron",
            ["munition"] = "sign/m-explosive", ["commander"] = "sign/commander", ["commanders"] = "sign/commander", ["detachment"] = "sign/detachment-1", ["mercenaries"] = "sign/mercenary",
            ["rally"] = "sign/rally", ["battle"] = "sign/time", ["reserves"] = "sign/army", ["guests"] = "sign/army",
            ["treaty"] = "sign/shield", ["walls"] = "building/wall", ["built"] = "building/wall", ["shooting"] = "building/tower", ["armed"] = "building/tower", ["shelter"] = "building/road", ["rearm"] = "building/claymore", ["guards"] = "building/garrison", ["coalition"] = "sign/l-coalitions", ["coalitionArms"] = "sign/l-coalitions",
            ["spy"] = "subject/tubman-e2", ["artofwar"] = "subject/suntzu-c6", ["alarm"] = "building/garrison", ["riders"] = "building/stables", ["line"] = "sign/army", ["loose"] = "sign/army",
        };
        /// <summary>What an attacker takes away from the other side is called like what the other side has.</summary>
        private const string Foe = "foe:";
        /// <summary>Every gain is for one of these.</summary>
        private const string Economy = "economy";
        private static readonly string[] Sides = { Economy, "attack", "defence" };
        private readonly App app;
        /// <summary>Whom the Castle shows: Generals, or Commanders.</summary>
        private string taught = Growth.CASTLE;
        /// <summary>Which gains are listed.</summary>
        private string side = Economy;
        /// <summary>The place for which directives are chosen.</summary>
        private int place;

        public GrowthWindows(App app) => this.app = app;

        private GameClient Client => app.Client;
        private Content Content => app.Client.Content;
        private Village Village => app.Client.Shown;
        private VillageRules Rules => app.Client.Rules;
        private Growth Growth => app.Client.Rules.growth;
        private Command Command => app.Client.Rules.command;
        private TownWindows Ui => app.TownWindows;

        public static bool IsHouse(string building) => Array.IndexOf(Houses, building) >= 0;

        /// <summary>From the first wonder on there is something to see here.</summary>
        public bool Begun => Rules.Era(Village) >= Content.buildings.Where(b => b.group > 0).Min(b => b.group);

        private bool Stands(string house) => Growth.HouseEra(Village, house) > 0;

        private static RectTransform Tabs(RectTransform column) => Kit.Size(Kit.Row(column, 8), -1, 56);

        /// <summary>What stands for a kind of gain. Troops and buildings look as they do in this town.</summary>
        internal Pic Of(string kind)
        {
            if (kind.StartsWith(Foe)) kind = kind.Substring(Foe.Length);
            if (kind.StartsWith(Growth.IN_WAR)) kind = kind.Substring(Growth.IN_WAR.Length);
            string last = kind.Substring(kind.LastIndexOf(':') + 1);
            if (Content.Unit(last) != null) return Nations.UnitPicture(Village.nation, last, Village.UnitLevel(last));
            Content.BuildingDef d = Content.Building(last);
            if (d != null) return Ui.Look(d, Village.buildings.FirstOrDefault(b => b.type == last)?.level ?? 1);
            if (Content.Thing(last) != null) return Icons.Of("thing/" + last);
            if (Kinds.TryGetValue(kind, out string role) || Kinds.TryGetValue(last, out role)) return Icons.Of(role, role == "building/wall" ? 9 : 5, 3);
            if (Pictures.Has("sign/" + last)) return Icons.Of("sign/" + last);
            return Icons.Of(Kinds.TryGetValue(kind.Substring(0, Math.Max(0, kind.IndexOf(':'))), out role) ? role : "sign/hammer", 5, 3);
        }

        /// <summary>"Level 4 / 10": how far it is, and how far it goes.</summary>
        private string LevelOf(string what, int level) => Texts.Get("level.of", level, Growth.Most(what));

        private static void Note(RectTransform column, string text, Color? c = null, float height = 40) =>
            Kit.Size(Kit.Label(column, text, 18, TextAnchor.MiddleLeft, c ?? Kit.Dim), -1, height);

        // ---------------------------------------------------------------- everything at a glance

        /// <summary>How many houses have nothing to do although they could.</summary>
        public int Waiting() => Houses.Count(Idle);

        private bool Idle(string house)
        {
            if (!Stands(house)) return false;
            switch (house)
            {
                case Council.HOUSE:
                    return Rules.council.Waits(Village, Client.Now);
                case Museum.HOUSE:
                    return Rules.museum.Waits(Village, Client.Now);
                case Growth.MANUFACTORY:
                    return app.Foundry.Waits();
                case Growth.CASTLE:
                    return Free(house) || Free(Command.LESSON);
                default:
                    return Free(house);
            }
        }

        /// <summary>Two lessons can be given at once where the player has paid for a second place.</summary>
        internal bool Place(string house) => !Village.lessons.ContainsKey(house) || (Village.desks.Contains(house) && !Village.lessons.ContainsKey(house + Haste.SECOND));

        internal bool Taught(string what) => PlaceOf(what) != null;

        /// <summary>The place where this is being learned now: a house, or its second place.</summary>
        internal string PlaceOf(string what) => Village.lessons.Where(l => l.Value.subject == what).Select(l => l.Key).FirstOrDefault();

        /// <summary>There is a free place, and something to learn.</summary>
        private bool Free(string house) => Place(house) && Lessons(house).Any(l => Growth.LessonGate(Village, l) == VillageRules.OK && !Growth.ByManuals(l, Growth.LevelOf(Village, l) + 1) && !Taught(l));

        private IEnumerable<string> Lessons(string house) =>
            house == Growth.CASTLE ? Content.units.Where(u => u.general).Select(u => u.id) : house == Command.LESSON ? Content.growth.commanders.Select(c => c.unit)
            : Content.growth.subjects.Where(s => s.school == house).Select(s => s.id);

        public void Overview() => app.Windows.Open(Texts.Get("growth"), column =>
        {
            int era = Rules.Era(Village);
            foreach (string h in Houses)
            {
                string house = h;
                Content.BuildingDef def = Content.Building(house);
                bool stands = Stands(house);
                int first = TownWindows.FirstEra(def);
                RectTransform row = TownWindows.Shelf(column, Ui.Look(def, Village.buildings.FirstOrDefault(b => b.type == house)?.level ?? 1), 76);
                bool taught = Village.lessons.TryGetValue(house, out Village.Lesson l) || Village.lessons.TryGetValue(house + Haste.SECOND, out l);
                RectTransform words = TownWindows.Words(row, Ui.Called(house), taught ? "" : era < first ? Ui.NeedsEra(first) : stands ? State(house) : Texts.Get("growth.missing." + house), era < first ? Kit.Bad : Kit.Dim);
                if (taught) Ui.Countdown(words, l.startedAt, l.endsAt);
                if (era < first) continue;
                if (stands) Kit.Size(Kit.Button(row, Texts.Get("growth.enter." + house), () => House(house), Idle(house) ? Kit.Go : Kit.Plain), 150, 58);
                else Kit.Size(Kit.Button(row, Texts.Get("build"), () => Ui.Build(house), Kit.Go), 150, 58);
            }
            int groups = Content.buildings.Where(b => b.group > 0 && b.group <= era).Select(b => b.group).Distinct().Count();
            int have = Village.buildings.Count(b => Content.Building(b.type).group > 0);
            RectTransform wonders = TownWindows.Shelf(column, Icons.Of("building/stonehenge", 1, 4), 76);
            TownWindows.Words(wonders, Texts.Get("category.wonder"), Texts.Get("wonder.count", have, groups));
            Kit.Size(Kit.Button(wonders, Texts.Get("build"), () => Ui.Build("stonehenge"), have < groups ? Kit.Go : Kit.Plain), 150, 58);

            RectTransform all = TownWindows.Shelf(column, Icons.Of("sign/laurel"), 76);
            TownWindows.Words(all, Texts.Get("growth.sum"), Texts.Get("growth.count", Sides.Sum(s => Gained(Village, s).Count())));
            Kit.Size(Kit.Button(all, Texts.Get("growth.look"), Gains), 150, 58);
        });

        /// <summary>Everything the town has gained so far, for the economy, for attacks and for the defence. In a world war some of it counts more.</summary>
        private void Gains() => app.Windows.Over(Texts.Get("growth.sum"), column =>
        {
            app.Windows.Tabs(Sides, side, s => Texts.Get("growth." + s), s =>
            {
                side = s;
                app.Windows.Rebuild(false);
            });
            if (Any(Village, side)) Listed(column, Village, side, false);
            else Note(column, Texts.Get("growth.nothing"));
        });

        /// <summary>
        /// What a town has gained on one side, at home and in a World War. What counts only there stands on the line of what it adds to, if there is one.
        /// The economy knows no difference: loot and Rubies of a World War are counted there, everything else at home.
        /// </summary>
        private IEnumerable<(string kind, int home, int war)> Gained(Village v, string side)
        {
            foreach (Content.KindDef k in Content.growth.kinds)
            {
                if (k.side != side || (k.id.StartsWith(Growth.IN_WAR) && Content.Kind(k.id.Substring(Growth.IN_WAR.Length)) != null)) continue;
                bool spoils = k.id == Goods.RUBIES || k.id.StartsWith("warReward");
                int home = Growth.Tenths(v, k.id, spoils), war = side == Economy ? home : Growth.Tenths(v, k.id, true);
                if (home != 0 || war != 0) yield return (k.id, home, war);
            }
        }

        /// <summary>Whether a town has gained anything on this side, or anything of what is asked about.</summary>
        internal bool Any(Village v, string side, Func<string, bool> about = null) => Gained(v, side).Any(g => about == null || about(g.kind));

        /// <summary>All gains of one side: at home, with what a World War makes of them, or only that.</summary>
        internal void Listed(RectTransform column, Village v, string side, bool warOnly, Func<string, bool> about = null)
        {
            foreach ((string kind, int home, int war) in Gained(v, side))
            {
                if (warOnly && war == 0 || about != null && !about(kind)) continue;
                RectTransform line = TownWindows.Shelf(column, Of(kind), 54);
                Kit.Size(Kit.Label(line, Texts.Grows(Content, kind, warOnly || home == 0 ? war : home), 19), -1, 40, 1);
                if (warOnly || war == home) continue;
                string there = home == 0 ? Texts.Get("growth.war.only") : war == 0 ? Texts.Get("growth.war.not") : Texts.Get("growth.war", Texts.Amount(Content, kind, war));
                Kit.Size(Kit.Label(line, there, 17, TextAnchor.MiddleRight, Kit.Gold), 200, 40);
            }
        }

        private string State(string house)
        {
            switch (house)
            {
                case Council.HOUSE:
                    return Texts.Get("table.state", Village.finds.Count(f => f.house == house && f.wing == Growth.HOME), Village.finds.Count(f => f.house == house && f.wing == Growth.WAR), Growth.InChest(Village, house));
                case Museum.HOUSE:
                    return app.Exhibits.State();
                case Growth.MANUFACTORY:
                    return app.Foundry.State();
                case Command.DRONES:
                    List<Command.Duty> duties = Command.Duties(Village, Command.AWAY);
                    return duties.Count == 0 ? Texts.Get("drone.idle") : Texts.Get("drone.state", string.Join(", ", duties.Select(d => Content.Directive(d.directive).name)));
                case Growth.CASTLE:
                    return Village.generals.Count == 0 ? Texts.Get("general.none") : Texts.Get("general.state", Village.generals.Count, Content.Unit(Village.leader)?.name, Village.generals[Village.leader].level);
                default:
                    return Texts.Get("lesson.state", Lessons(house).Sum(s => Village.learned.Or(s, 0)));
            }
        }

        /// <summary>Opens the inside of a house, or says how to get one.</summary>
        /// <summary>To what the drone does in an attack.</summary>
        internal void Fly()
        {
            if (!Rules.Standing(Village, Command.DRONES))
            {
                app.Overlay.Notice(Texts.Reason(VillageRules.FACILITY_REQUIRED), true);
                return;
            }
            place = Command.AWAY;
            House(Command.DRONES);
        }

        public void House(string house)
        {
            if (!Stands(house))
            {
                Ui.Build(house);
                return;
            }
            if (house == Council.HOUSE)
            {
                app.Chambers.Open(Growth.HOME);
                return;
            }
            if (house == Museum.HOUSE)
            {
                app.Exhibits.Open(Growth.HOME);
                return;
            }
            if (house == Growth.MANUFACTORY)
            {
                app.Foundry.Open();
                return;
            }
            app.Windows.Open(Ui.Called(house), house switch
            {
                Growth.CASTLE => Castle,
                Command.DRONES => Drone,
                Command.ACADEMY => Academy,
                _ => column => School(column, house),
            });
        }

        // ---------------------------------------------------------------- lessons

        private void School(RectTransform column, string house)
        {
            app.Encyclopedia.Explains("library", house == Growth.UNIVERSITY ? "university" : "overview");
            Study(house);
            Running(column, house);
            if (Village.desks.Contains(house)) Running(column, house + Haste.SECOND);
            else if (Haste.Desks(house) && Village.lessons.ContainsKey(house))
            {
                Desk(column, house, Icons.Of("building/" + house, 5, 3), Texts.Get("desk"), Texts.Get("desk.how"));
            }
            app.Schools.Fields(column, house);
        }

        /// <summary>Offers a second place in this house for Crowns.</summary>
        internal void Desk(RectTransform column, string house, Pic look, string name, string how)
        {
            RectTransform desk = TownWindows.Shelf(column, look, 76);
            TownWindows.Words(desk, name, how);
            HasteWindows.ForCrowns(desk, Texts.Get("desk.open"), Content.haste.desk, () => app.Try(new PlayerAction { type = "desk", target = house }, () => App.Sound.Play("claim")))
                .button.interactable = Village.Amount(Goods.CROWNS) >= Content.haste.desk;
        }

        /// <summary>The rooms of the Library are of oak, those of the University are blue. With a purse there may be no room left for a title.</summary>
        internal void Study(string house, bool purse = true)
        {
            if (house == Growth.UNIVERSITY) app.Windows.Hall("blue");
            else app.Windows.Hall("oak", "wood");
            if (purse) Ui.Purse("gold", "food", "oil", house == Growth.UNIVERSITY ? Growth.SAPPHIRES : Goods.CROWNS);
        }

        /// <summary>What is being taught at this place: a house, or its second place.</summary>
        internal void Running(RectTransform column, string place)
        {
            if (!Village.lessons.TryGetValue(place, out Village.Lesson l))
            {
                bool second = place.EndsWith(Haste.SECOND);
                string house = second ? place.Substring(0, place.Length - Haste.SECOND.Length) : place;
                if (second) Note(column, Texts.Get("desk.free"), Kit.Gold);
                else Note(column, Lessons(house).All(l => Growth.LessonGate(Village, l) == VillageRules.MAX_LEVEL) ? Texts.Get("lesson.complete") : Texts.Get("lesson.free." + house), Kit.Gold);
                return;
            }
            (Pic look, string name) = Taught(l);
            RectTransform row = TownWindows.Shelf(column, look, 88);
            Ui.Countdown(TownWindows.Words(row, name, ""), l.startedAt, l.endsAt);
            string first = place.EndsWith(Haste.SECOND) ? place.Substring(0, place.Length - Haste.SECOND.Length) : place;
            if (place == first || !Village.lessons.ContainsKey(first)) app.Alliance.HelpButton(row, first, 0); // help goes to the first place as long as something is learned there
            app.Haste.Button(row, place);
            Kit.Size(Kit.Button(row, Texts.Get("cancel"), () => Ui.Stop(name, new PlayerAction { type = "cancelLesson", target = place }), Kit.Warn), 110, 54);
        }

        /// <summary>What a lesson looks like and what it is.</summary>
        internal (Pic look, string name) Taught(Village.Lesson l)
        {
            if (int.TryParse(l.subject, out int artifact)) return app.Exhibits.Unlocked(artifact);
            Content.SubjectDef s = Content.Subject(l.subject);
            Content.DirectiveDef d = Content.Directive(l.subject);
            Content.TacticDef t = Content.Tactic(l.subject);
            int next = (t != null ? Command.TacticLevel(Village, t) : d != null ? Command.DirectiveLevel(Village, d.id) : Growth.LevelOf(Village, l.subject)) + 1;
            return (t != null ? Loot.Tactic(t) : d != null ? Icons.Of("sign/" + d.id) : s != null ? app.Schools.Picture(s) : Icons.Of("unit/" + l.subject),
                Texts.Get("study.now", t?.name ?? d?.name ?? (s != null ? app.Schools.Name(s, next) : Content.Unit(l.subject).name), next));
        }

        /// <summary>Why a general cannot fight now, and for how long: at sea, or tired.</summary>
        internal string Absent(string general, Village.General g) =>
            Texts.Get(Rules.voyages.Has(Village, general) ? "general.sails" : "general.rests", Texts.Time(g.restUntil - Client.Now));

        /// <summary>The XP of a lesson, if it has any.</summary>
        internal string Brings(string what, int level)
        {
            int xp = Growth.LessonXp(what, level);
            return xp == 0 ? "" : "   " + Texts.Get("xp.gain", Texts.Number(xp));
        }

        /// <summary>How long it takes, or why it cannot be learned yet.</summary>
        internal string Hindrance(string house, string what, string gate)
        {
            int next = Growth.LevelOf(Village, what) + 1;
            if (gate == VillageRules.OK && Growth.ByManuals(what, next)) return Texts.Get("general.manuals", Rules.haste.Manuals(next));
            if (gate == VillageRules.OK) return Texts.Get("takes", Texts.Time(Growth.LessonMs(Village, what, next))) + Brings(what, next);
            if (gate == VillageRules.LESSON_REQUIRED) return Texts.Get("why.LESSON_REQUIRED");
            string needed = Content.Field(Content.Subject(what)?.field ?? "")?.building ?? "";
            if (needed.Length > 0 && !Rules.Standing(Village, needed)) return Texts.Get("lesson.building", Content.Building(needed).name);
            int level = Growth.LessonHouse(what, next);
            Content.BuildingDef where = Content.Building(Growth.BuildingOf(house));
            int era = where.At(level).era;
            return era > Rules.Era(Village) ? Ui.NeedsEra(era) : Texts.Get("lesson.house", where.name, level);
        }

        private void Learn(RectTransform row, string house, string what, int level, string gate, string word)
        {
            Bag price = Growth.LessonPrice(Village, what, level);
            long ms = Growth.LessonMs(Village, what, level);
            bool able = gate == VillageRules.OK && (ms == 0 || Place(house)) && !Taught(what) && !Rules.voyages.Has(Village, what);
            void Begun() => App.Sound.Play("study");
            Ui.Buy(row, word, price, () => app.Try(new PlayerAction { type = "learn", target = what }, Begun), 176, 66, 0, true).interactable = able;
            if (ms > 0) app.Haste.AtOnce(row, new PlayerAction { type = "learn", target = what }, price, ms, able, () => PlaceOf(what), Begun, 126, 66);
        }

        // ---------------------------------------------------------------- generals and commanders

        /// <summary>The Castle, opened at its Generals or at its commanders.</summary>
        public void Officers(bool commanders)
        {
            taught = commanders ? Command.LESSON : Growth.CASTLE;
            House(Growth.CASTLE);
        }

        private void Castle(RectTransform column)
        {
            if (taught == Command.LESSON) app.Encyclopedia.Explains("commanders");
            app.Windows.Tabs(new[] { Growth.CASTLE, Command.LESSON }, taught, t => Texts.Get("castle." + t), t =>
            {
                taught = t;
                app.Windows.Rebuild(false);
            });
            Running(column, taught);
            if (taught == Growth.CASTLE) Generals(column);
            else Commanders(column);
        }

        private void Commanders(RectTransform column)
        {
            app.Windows.Theme = "music-commander";
            foreach (Content.CommanderDef c in Content.growth.commanders)
            {
                Content.UnitDef u = Content.Unit(c.unit);
                int level = Village.commanders.Or(u.id, 0);
                string gate = Growth.LessonGate(Village, u.id);
                Content.UnitLevel now = Growth.LeaderAt(u.id, Math.Max(1, level));
                RectTransform row = TownWindows.Shelf(column, Icons.Of("unit/" + u.id), 126);
                RectTransform words = TownWindows.Words(row, u.name, level == 0 ? u.info : LevelOf(u.id, level), level == 0 ? Kit.Dim : Kit.Gold);
                Kit.OneLine(Kit.Label(words, Texts.Get("general.facts", Texts.Number(now.hp), Texts.Number(now.damage)), 16, TextAnchor.MiddleLeft, Kit.Ink));
                Content.BuffDef next = c.gives.Find(b => b.level > level);
                if (next != null) Kit.Label(words, Texts.Get("commander.next", next.level, Buff(next)), 16, TextAnchor.MiddleLeft, Kit.Gold);
                if (gate == VillageRules.MAX_LEVEL) Kit.Label(words, Texts.Get("building.highest"), 16, TextAnchor.MiddleLeft, Kit.Gold);
                else Kit.Label(words, Hindrance(Command.LESSON, u.id, gate), 16, TextAnchor.MiddleLeft, gate == VillageRules.OK ? Kit.Dim : Kit.Bad);
                Kit.Size(Kit.Button(row, Texts.Get("commander.abilities"), () => Abilities(c, level), Kit.Plain, null, 17), 104, 60);
                if (level > 0 && gate != VillageRules.MAX_LEVEL) Learn(row, Command.LESSON, u.id, level + 1, gate, Texts.Get("general.drill")); // they come by themselves
            }
            Note(column, Texts.Get("commander.how"), null, 60);
        }

        private static string Buff(Content.BuffDef b) => Texts.Count(b.amount, "buff." + b.kind, b.amount);

        private void Abilities(Content.CommanderDef c, int level) => app.Windows.Tell(Content.Unit(c.unit).name, column =>
        {
            foreach (Content.BuffDef b in c.gives)
                TownWindows.Words(TownWindows.Shelf(column, Icons.Of(b.level <= level ? "sign/check" : "sign/lock"), 56), Buff(b), Texts.Get("level", b.level), b.level <= level ? Kit.Gold : Kit.Dim, 18);
        });

        private void Generals(RectTransform column)
        {
            Ui.Raised(column, Growth.CASTLE);
            if (Village.generals.Count > 0)
            {
                bool rest = Village.generalsRest;
                RectTransform guard = TownWindows.Shelf(column, Icons.Of("sign/shield"), 78);
                TownWindows.Words(guard, Texts.Get("general.guard"), Texts.Get(rest ? "general.guard.off" : "general.guard.on"));
                Kit.Size(Kit.Button(guard, Texts.Get(rest ? "off" : "on"), () => app.Try(new PlayerAction { type = "guests", target = "generals", count = rest ? 1 : 0 }), rest ? Kit.Plain : Kit.Go), 130, 58);
                if (Rules.Posting(Village))
                {
                    Content.UnitDef there = Content.Unit(Village.stationed);
                    RectTransform post = TownWindows.Shelf(column, there == null ? Ui.Look(Content.Building(Growth.PENTAGON), Rules.Best(Village, Growth.PENTAGON)) : Icons.Of("unit/" + there.id), 78);
                    TownWindows.Words(post, Content.Building(Growth.PENTAGON).name, there == null ? Texts.Get("general.post.none") : Texts.Get("general.post", there.name));
                    Kit.Size(Kit.Button(post, Texts.Get("choose"), Station, Kit.Plain), 130, 58).name = "Button station";
                }
            }
            foreach (Content.UnitDef u in Content.units.Where(u => u.general))
            {
                Village.generals.TryGetValue(u.id, out Village.General c);
                int level = c?.level ?? 0;
                string gate = Growth.LessonGate(Village, u.id);
                bool last = gate == VillageRules.MAX_LEVEL;
                Content.UnitLevel will = Growth.LeaderAt(u.id, level + 1), was = level == 0 ? will : Growth.LeaderAt(u.id, level);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("unit/" + u.id), 126);
                RectTransform words = TownWindows.Words(row, u.name, level == 0 ? u.info : LevelOf(u.id, level), level == 0 ? Kit.Dim : Kit.Gold);
                Kit.Label(words, level == 0 || last ? Texts.Get("general.facts", Texts.Number(was.hp), Texts.Number(was.damage))
                    : Texts.Get("general.grows", Texts.Number(was.hp), Texts.Number(will.hp), Texts.Number(was.damage), Texts.Number(will.damage)), 16, TextAnchor.MiddleLeft, Kit.Ink);
                if (last) Kit.Label(words, Texts.Get("building.highest"), 16, TextAnchor.MiddleLeft, Kit.Gold);
                else Kit.Label(words, Hindrance(Growth.CASTLE, u.id, gate), 16, TextAnchor.MiddleLeft, gate == VillageRules.OK ? Kit.Dim : Kit.Bad);
                if (c != null)
                {
                    bool leads = Village.leader == u.id;
                    string id = u.id;
                    int ship = Village.voyages.FindIndex(s => s.endsAt > Client.Now && s.general == id);
                    bool waits = c.restUntil <= Client.Now && !Growth.Trained(Village, id) && Growth.Wanted(Village, id), rests = Rules.haste.Left(Village, Haste.REST + id, 0, Client.Now) > 0, two = waits || rests || ship >= 0;
                    Transform ways = two ? Kit.Size(Kit.Column(row, 4, TextAnchor.MiddleCenter), 132, 118) : row;
                    Button lead = Kit.Size(Kit.Button(ways, Texts.Get(leads ? "general.leads" : "general.lead"), () => app.Try(new PlayerAction { type = "lead", target = id }), leads ? Kit.Go : Kit.Plain, null, 17), two ? 132 : 104, two ? 52 : 60);
                    if (waits) Train(ways, id, 132, 60);
                    if (rests) app.Haste.Button((RectTransform)ways, Haste.REST + id, 0, 132, 60);
                    if (ship >= 0) app.Haste.Button((RectTransform)ways, Haste.VOYAGE, ship, 132, 60);
                    lead.interactable = !leads;
                    if (c.restUntil > 0)
                    {
                        Text rest = lead.GetComponentInChildren<Text>();
                        app.Windows.Live(() => rest.text = Absent(id, c));
                    }
                }
                if (!last && !Growth.ByManuals(u.id, level + 1)) Learn(row, Growth.CASTLE, u.id, level + 1, gate, Texts.Get(level == 0 ? "general.call" : "general.drill"));
            }
            Note(column, Texts.Get("general.how", Content.growth.rest.attackSeconds / 3600), null, 60);
        }

        /// <summary>Which of the Generals defends the town from the Pentagon.</summary>
        private void Station() => app.Windows.Over(Content.Building(Growth.PENTAGON).name, column =>
        {
            foreach (KeyValuePair<string, Village.General> g in Village.generals)
            {
                bool there = Village.stationed == g.Key;
                string id = g.Key;
                RectTransform row = TownWindows.Shelf(column, Icons.Of("unit/" + id), 78);
                TownWindows.Words(row, Content.Unit(id).name, LevelOf(id, g.Value.level), Kit.Gold);
                Kit.Size(Kit.Button(row, Texts.Get(there ? "detachment.remove" : "choose"), () =>
                {
                    if (app.Try(new PlayerAction { type = "station", target = there ? "" : id })) app.Windows.Close();
                }, there ? Kit.Warn : Kit.Go), 130, 58).name = "Button station " + id;
            }
            Note(column, Texts.Get("general.post.how"), null, 60);
        });

        private static string Charges(int n) => Texts.Get(n == 1 ? "drone.charge" : "drone.charges", n);

        /// <summary>Pays for the next attack of a general or the next flight of the drone, right here.</summary>
        internal void Train(Transform parent, string who, float width, float height, string says = "train")
        {
            Bag price = Growth.TrainingPrice(Village, who);
            string does = Texts.Get(who == Command.DRONES ? "drone.fuel" : says);
            Key b = app.TownWindows.Buy(parent, price.Count > 0 ? does : Texts.About(does, Texts.Get("free")), price, () => app.Try(new PlayerAction { type = "train", target = who }, () => App.Sound.Play("train")), width, height, 0, true);
            b.name = "Button train " + who;
            b.interactable = !Rules.Shut(Village, who == Command.DRONES ? Command.DRONES : Growth.CASTLE);
        }

        /// <summary>The drone has something to do in an attack, but no oil for it.</summary>
        internal bool Grounded => Rules.Standing(Village, Command.DRONES) && !Village.fuelled && Command.Duties(Village, Command.AWAY).Count > 0;

        // ---------------------------------------------------------------- tactics

        /// <summary>What the War Academy teaches: tactics become stronger here, one at a time.</summary>
        private void Academy(RectTransform column)
        {
            Running(column, Command.ACADEMY);
            foreach (Content.TacticDef t in Content.tactics.Where(t => t.facility == Command.ACADEMY && Content.Subject(t.id) != null).OrderBy(t => t.house))
            {
                int level = Command.TacticLevel(Village, t);
                string gate = Growth.LessonGate(Village, t.id);
                bool last = gate == VillageRules.MAX_LEVEL, known = Growth.HouseLevel(Village, Command.ACADEMY) >= t.house;
                RectTransform row = TownWindows.Shelf(column, Loot.Tactic(t), 100);
                RectTransform words = TownWindows.Words(row, t.name + "   " + Texts.Get("level.of", level, t.amounts.Count),
                    string.Join("   ", Does(t, level).Select(d => d.name + ": " + d.was + (last || d.was == d.will ? "" : " > " + d.will))), known ? Kit.Ink : Kit.Dim);
                Kit.Label(words, last ? Texts.Get("building.highest") : Hindrance(Command.ACADEMY, t.id, gate), 16, TextAnchor.MiddleLeft, last ? Kit.Gold : gate == VillageRules.OK ? Kit.Dim : Kit.Bad);
                if (!last) Learn(row, Command.ACADEMY, t.id, Growth.LevelOf(Village, t.id) + 1, gate, Texts.Get("upgrade"));
            }
        }

        /// <summary>What a tactic does at this level and at the next one.</summary>
        internal static IEnumerable<(string sign, string name, string was, string will)> Does(Content.TacticDef t, int level)
        {
            (string, string, string, string) Fact(string sign, string name, List<int> all, Func<int, string> say) =>
                (sign, Texts.Get(name), say(all[Math.Min(level, all.Count) - 1]), say(all[Math.Min(level + 1, all.Count) - 1]));
            string Share(int n) => Texts.Percent(n);
            switch (t.kind)
            {
                case "mend":
                    yield return Fact("fact-healing", "troop.healing", t.amounts, n => Texts.Percent(Texts.Tenths(n * 100)));
                    if (t.times.Count > 0) yield return Fact("fact-time", "tactic.lasts", t.times, n => Texts.Span(n * t.everyMs));
                    break;
                case "damage":
                    yield return Fact("fact-damage", "fact.damage", t.amounts, n => Texts.Number(n));
                    break;
                case "lock":
                    yield return Fact("fact-time", "tactic.lock", t.amounts, n => Texts.Span(n));
                    break;
                case "shelter":
                    yield return Fact("fact-health", "tactic.shelter", t.amounts, Share);
                    break;
                case "betray":
                    yield return Fact("fact-army", "tactic.betray", t.amounts, n => n.ToString());
                    yield return Fact("fact-damage", "tactic.might", t.others, n => "+" + Share(n));
                    break;
                case "troops":
                    yield return Fact("fact-army", "tactic.troops", t.amounts, n => n.ToString());
                    break;
                case "rush":
                    yield return Fact("fact-speed", "troop.speed", t.amounts, n => "+" + Share(n));
                    yield return Fact("fact-damage", "tactic.might", t.others, n => "+" + Share(n));
                    break;
            }
            if (t.lasts.Count > 0) yield return Fact("fact-time", "tactic.lasts", t.lasts, n => Texts.Span(n));
        }

        // ---------------------------------------------------------------- the drone

        private void Drone(RectTransform column)
        {
            app.Encyclopedia.Explains("drones", place switch { 0 => "drone-command", 1 => "defensive-drones", _ => "war-defensive-drones" });
            int each = Content.drones.carries, first = place * each;
            app.Windows.Tabs(new[] { "0", "1", "2" }, place.ToString(), p => Texts.Get("drone.place." + p), p =>
            {
                place = int.Parse(p);
                app.Windows.Rebuild(false);
            });
            Running(column, Command.DRONES);
            Note(column, Texts.Get("drone.how." + place, each), null, 64);
            if (place == Command.AWAY)
            {
                Ui.Raised(column, Command.DRONES);
                RectTransform oil = TownWindows.Shelf(column, Icons.Of("sign/oil"), 72);
                TownWindows.Words(oil, Texts.Get(Village.fuelled ? "drone.fuelled" : "drone.grounded"), Texts.Get("drone.each"), Village.fuelled ? Kit.Gold : Kit.Ink);
                if (!Village.fuelled) Train(oil, Command.DRONES, 170, 60);
            }
            List<string> chosen = Enumerable.Range(first, each).Select(i => i < Village.directives.Count ? Village.directives[i] : "").ToList();
            int free = chosen.IndexOf("");
            for (int i = 0; i < each; i++)
            {
                Content.DirectiveDef d = Command.Directive(chosen[i]);
                int at = first + i, charges = Command.ChargesOf(Village, chosen[i]);
                RectTransform row = TownWindows.Shelf(column, Icons.Of(d == null ? "sign/drone" : "sign/" + d.id), 60);
                TownWindows.Words(row, d == null ? Texts.Get("drone.free", i + 1) : i + 1 + ".  " + (Content.Item(chosen[i])?.name ?? d.name), d == null || charges < 0 ? "" : Charges(charges), d == null ? Kit.Dim : Kit.Gold);
                if (d != null) Kit.Size(Kit.Button(row, Texts.Get("drone.leave"), () => app.Try(new PlayerAction { type = "direct", x = at }), Kit.Warn), 150, 48);
            }
            if (place != Command.AWAY && chosen.All(c => c.Length == 0))
                Note(column, Texts.Get("drone.usual", string.Join(", ", Command.Duties(Village, place).Select(d => Content.Directive(d.directive).name))), Kit.Gold);
            TownWindows.Heading(column, Texts.Get("drone.directives"));
            foreach (Content.DirectiveDef d in Content.drones.directives.Where(d => !d.charged && d.side == (place == Command.AWAY ? Command.ATTACK : Command.DEFENCE)))
            {
                string id = d.id;
                int level = Command.DirectiveLevel(Village, id);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + id), 88);
                TownWindows.Words(row, d.name + "   " + Texts.Get("level.of", level, d.levels.Count), level == 0 ? Texts.Get("drone.unknown") : d.At(level).info);
                bool on = chosen.Contains(id), more = level < d.levels.Count;
                Button take = Kit.Size(Kit.Button(row, Texts.Get(on ? "drone.taken" : "choose"), () => app.Try(new PlayerAction { type = "direct", target = id, x = first + free }), Kit.Go, null, 17), 116, 56);
                take.interactable = !on && free >= 0 && level > 0;
                Button better = Kit.Size(Kit.Button(row, Texts.Get(more ? "upgrade" : "level.last"), () => Directive(id), Kit.Plain, null, 17), 116, 56);
                better.interactable = more;
            }
            if (place != Command.AWAY) return;
            TownWindows.Heading(column, Texts.Get("drone.charged"));
            Note(column, Texts.Get("drone.charged.how"), null, 64);
            foreach (Content.ItemDef i in Content.items.Where(i => i.directive.Length > 0 && Village.bag.Or(i.id, 0) > 0))
            {
                string id = i.id;
                RectTransform row = TownWindows.Shelf(column, Loot.Picture(Content, id), 88);
                TownWindows.Words(row, i.name + "   " + Charges(Village.bag[id]), i.info);
                bool on = chosen.Contains(id);
                Kit.Size(Kit.Button(row, Texts.Get(on ? "drone.taken" : "choose"), () => app.Try(new PlayerAction { type = "direct", target = id, x = first + free }), Kit.Go, null, 17), 116, 56).interactable = !on && free >= 0;
            }
        }

        private void Directive(string id) => app.Windows.Open(Content.Directive(id).name, column =>
        {
            app.Encyclopedia.Explains("drones", "directives");
            Content.DirectiveDef d = Content.Directive(id);
            int level = Command.DirectiveLevel(Village, id);
            if (level >= d.levels.Count)
            {
                app.Windows.Close();
                return;
            }
            string gate = Growth.LessonGate(Village, id);
            TownWindows.Words(TownWindows.Shelf(column, Icons.Of("sign/" + id), 110), Texts.Get("level.of", level, d.levels.Count), level == 0 ? Texts.Get("drone.unknown") : d.At(level).info);
            RectTransform next = TownWindows.Shelf(column, null, 110);
            RectTransform words = TownWindows.Words(next, Texts.Get("building.upgrade", level + 1), d.At(level + 1).info, Kit.Gold);
            Kit.Label(words, Hindrance(Command.DRONES, id, gate), 16, TextAnchor.MiddleLeft, gate == VillageRules.OK ? Kit.Dim : Kit.Bad);
            Learn(next, Command.DRONES, id, Growth.LevelOf(Village, id) + 1, gate, Texts.Get("upgrade"));
            if (Village.lessons.ContainsKey(Command.DRONES)) Running(column, Command.DRONES);
        }, () => House(Command.DRONES));
    }
}
