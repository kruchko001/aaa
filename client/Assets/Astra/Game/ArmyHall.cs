using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The halls of the army and the one where it is made better: a card for everything, above the cards what is being trained, and below them who stands ready.</summary>
    internal sealed partial class TownWindows
    {
        private const string Lent = "guests", Hired = "mercenarycamp";
        private static readonly string[] Halls = { "barracks", "factory", "airstrip", "waracademy", Goods.STRONGHOLD, Hired, Lent };
        /// <summary>What is drawn on the tab of each hall.</summary>
        private static readonly string[] Signs = { "army", "factory", "airstrip", "tactics", "generals", "treasure", "defence" };
        private string hall = Halls[0];

        private static string SignOf(string hall) => Signs[Array.IndexOf(Halls, hall)];

        // ---------------------------------------------------------------- army

        public void Army(string show = null)
        {
            if (show != null) hall = show;
            app.Windows.Open(Texts.Get("army"), column =>
            {
                int era = Rules.Era(Village), room = hall == Lent ? GuestRoom() : Rules.Capacity(Village, hall);
                app.Windows.Hall("leather", "stone", true);
                Purse("gold", "food", "oil", Goods.CROWNS);
                if (room > 0) Counter("fact-army", 142, () => (hall == Lent ? Rules.GuestsHere(Village) : Rules.UsedCapacity(Village, hall)) + " / " + room);
                app.Windows.Tabs(Halls.Where(h => h == Halls[0] || Content.buildings.Any(b => (h == Lent ? b.At(1).guests > 0 : b.At(1).facility == h) && FirstEra(b) <= era)),
                    hall, h => Texts.Get("facility." + h), h =>
                    {
                        hall = h;
                        app.Windows.Rebuild(false);
                    }, SignOf);
                Ready();
                if (hall == Lent) Guests(column);
                else if (room == 0) Note(column, Texts.Get("facility.missing." + hall), Kit.Bad, 60);
                else if (hall == Goods.STRONGHOLD) Stronghold(column);
                else
                {
                    Track(hall);
                    if (Rules.Resting(Village, hall)) Kit.Label(app.Windows.Band(true, 44), Closed(hall), 17, TextAnchor.MiddleLeft, Kit.Bad);
                    RectTransform cards = app.Windows.Cards(2, 158, 209);
                    foreach (Content.UnitDef u in Content.units.Where(u => u.trainable && u.facility == hall).OrderBy(u => u.era <= era ? 0 : 1))
                        Trained(cards, u.id, NameOf(u.id), u.era, Rules.SpaceOf(Village, u.id), Nations.UnitPicture(Village.nation, u.id, Village.UnitLevel(u.id)), room, () => app.Troops.Open(u.id, Unstudied(u)), Lacks(u));
                    int level = Rules.FacilityLevel(Village, hall);
                    foreach (Content.TacticDef t in Content.tactics.Where(t => t.facility == hall && (hall != Hired || (t.era <= era && (t.houseTo == 0 || t.houseTo >= level)))).OrderBy(t => t.era > era ? 2 : t.house > level ? 1 : 0)
                        .ThenBy(t => hall != Hired ? 0 : t.house > level ? t.house : -t.house))
                        Trained(cards, t.id, t.name, t.era, t.space, Loot.Tactic(t), room, () => Tactic(t), t.house > level ? NeedsSchool(Content.buildings.Find(b => b.At(1).facility == hall).id, t.house) : null);
                }
            });
        }

        /// <summary>Whether only the first study is missing before these troops can be trained.</summary>
        private bool Unstudied(Content.UnitDef u) => Rules.Allows(Village, u) && !Rules.Knows(Village, u);

        /// <summary>What has to come first, nothing if they can be trained.</summary>
        private string Lacks(Content.UnitDef u)
        {
            if (Rules.Knows(Village, u)) return null;
            if (!Unstudied(u)) return NeedsSchool(Rules.TeacherOf(u), u.At(1).researchLevel);
            Village.Study s = Studies.FirstOrDefault(x => x.unit == u.id);
            return Texts.Get(s == null ? "study.first" : s.endsAt <= Client.Now ? "study.ready" : "study.going");
        }

        /// <summary>
        /// A card for troops or a tactic. Its price is the button: every tap makes one, and held down it goes on as long as there is room and money. While the quarters
        /// or the queue are full it says so instead.
        /// </summary>
        private void Trained(RectTransform cards, string id, string name, int era, int space, Pic look, int room, Action tell, string lacks = null)
        {
            bool grown = era <= Rules.Era(Village), open = grown && lacks == null;
            string at = hall;
            RectTransform card = Card(cards, name, "", look, open, Kit.Clay.dye, tell, 82, 16);
            if (!open)
            {
                Shut(card, grown ? lacks : NeedsEra(era), 10);
                return;
            }
            Text count = Kit.Over(card, "", 21, TextAnchor.LowerRight, Kit.Gold);
            count.fontStyle = FontStyle.Bold;
            Kit.Fill(count.rectTransform, 10, 78, 12, 30);
            app.Windows.Live(() =>
            {
                int here = Village.InStock(id), soon = Village.queues.TryGetValue(at, out Village.Queue q) ? q.batches.Where(b => b.item == id).Sum(b => b.count) : 0;
                count.text = (here > 0 ? here.ToString() : "") + (soon > 0 ? " +" + soon : "");
            });
            RectTransform facts = Kit.Pin(Kit.Row(card, 3), 0, 0, 12, 58, 134, 20);
            Fits(facts, "fact-army", space.ToString(), 44);
            Fits(facts, "clock", Texts.Time(Rules.TrainMs(Village, id)), 84);
            Bag price = Rules.TrainPrice(Village, id);
            bool full = Rules.Orderable(Village, id) == 0;
            string says = !full ? Texts.Get(at == Hired ? "hire" : "train") : Texts.Get(Rules.UsedCapacity(Village, at) + space > room ? "train.full" : "train.queue.full");
            Key go = Kit.Pin(Buy(card, says, full ? new Bag() : price, () => app.Try(new PlayerAction { type = "train", target = id, count = 1 }, () => App.Sound.Play("train")), 138, 54), 0.5f, 0, 0, 4, 138, 54);
            go.name = "Button train " + id;
            go.interactable = !full && !Rules.Resting(Village, at);
            go.Repeats = () => Rules.Orderable(Village, id) > 0 && price.All(p => Village.Amount(p.Key) >= p.Value);
        }

        /// <summary>A small sign with a number.</summary>
        private static void Fits(RectTransform row, string sign, string n, float width)
        {
            Kit.Size(Kit.Whole(row, Icons.Of("sign/" + sign)), 19, 19);
            Kit.Size(Kit.OneLine(Kit.Over(row, n, 16, TextAnchor.MiddleLeft)), width - 22, 20);
        }

        /// <summary>What a tactic does, and what it takes.</summary>
        private void Tactic(Content.TacticDef t) => app.Windows.Over(t.name, column =>
        {
            app.Windows.Bare();
            List<(string, string, string, string)> facts = new() { ("fact-room", Texts.Get("fact.capacity"), t.space.ToString(), null) };
            if (t.facility == Command.ACADEMY) facts.AddRange(GrowthWindows.Does(t, Rules.command.TacticLevel(Village, t)));
            if (Village.InStock(t.id) > 0) facts.Add(("army", "", Texts.Get("stock.ready", Village.InStock(t.id)), null));
            if (Rules.TrainPrice(Village, t.id) is { } price) // none in the Stronghold, and none for mercenaries whose camp has outgrown them while this window was open
            {
                facts.Add(("fact-time", Texts.Get("troop.time"), Texts.Time(Rules.TrainMs(Village, t.id)), null));
                facts.Add((Loot.Of(Content, price).First().id, Texts.Get("troop.cost"), Texts.Amounts(Content, price), null));
            }
            Sheet(column, Loot.Tactic(t), t.info, facts, true);
        });

        /// <summary>How much of the queue of these halls is taken. Not every kind of hall has one of its own; the others take as many orders as they have room for.</summary>
        private string Queued(string facility) => Content.buildings.Any(b => b.At(1).facility == facility && b.At(1).queue > 0)
            ? Texts.Get("train.queue", Rules.Queued(Village, facility), Rules.QueueRoom(Village, facility)) : "";

        /// <summary>The track above the cards: what is being trained, the one at work first, each with a button that takes one of them back.</summary>
        private void Track(string facility)
        {
            const float High = 78;
            Image track = Kit.Part(app.Windows.Band(true, High), "well");
            Image arrows = Kit.Part(track.transform, "track");
            (arrows.type, arrows.color) = (Image.Type.Tiled, new Color(1, 1, 1, 0.05f));
            arrows.pixelsPerUnitMultiplier = Pictures.High("track") / (High - 8);
            Kit.Fill(arrows.rectTransform, 4, 4, 4, 4);
            if (!Village.queues.TryGetValue(facility, out Village.Queue queue) || queue.batches.Count == 0)
            {
                Kit.Fill(Kit.Label(track.transform, Texts.Get(facility == Hired ? "hire.how" : "train.hold") + "   " + Queued(facility), 18, TextAnchor.MiddleCenter, Kit.Dim).rectTransform, 24, 6, 24, 6);
                return;
            }
            string work = Haste.QUEUE + facility;
            RectTransform end = Kit.Pin(Kit.Row(track.transform, 8, TextAnchor.MiddleRight), 1, 0.5f, -10, 0, 280, 66);
            RectTransform says = Kit.Size(Kit.Column(end, 0, TextAnchor.MiddleRight), 124, 60);
            Text left = Kit.Size(Kit.OneLine(Kit.Over(says, "", 20, TextAnchor.MiddleRight)), 124, 32);
            app.Windows.Live(() => left.text = Texts.Time(Rules.haste.Left(Village, work, 0, Client.Now)));
            if (Queued(facility).Length > 0) Kit.Size(Kit.OneLine(Kit.Over(says, Queued(facility), 15, TextAnchor.MiddleRight, Kit.Dim)), 124, 24);
            app.Haste.Button(end, work, 0, 146, 62);
            RectTransform row = Kit.Strip(track.transform, 4);
            Kit.Fill((RectTransform)row.parent, 8, 4, 296, 4);
            for (int i = 0; i < queue.batches.Count; i++)
            {
                Village.Batch b = queue.batches[i];
                int place = i, count = b.count;
                long each = b.eachMs, since = queue.since;
                Content.TacticDef tactic = Content.Tactic(b.item);
                RectTransform cell = Kit.Size(Kit.Box(row, "Batch"), 80, High - 8);
                Kit.Fill(Kit.Whole(cell, tactic != null ? Loot.Tactic(tactic) : Nations.UnitPicture(Village.nation, b.item, Village.UnitLevel(b.item))), 0, i == 0 ? 12 : 4, 16, 2);
                Text n = Kit.Over(cell, count.ToString(), 20, TextAnchor.LowerRight, Kit.Gold);
                n.fontStyle = FontStyle.Bold;
                Kit.Fill(n.rectTransform, 0, 10, 6, 0);
                Key less = Kit.Pin(Kit.Sign(cell, "less " + i, () => app.Try(new PlayerAction { type = "untrain", target = facility, x = place, count = 1 }), Kit.Minus), 1, 1, 0, 0, 34, 34);
                less.Repeats = () => queue.batches.Count > place && queue.batches[place].count > 1;
                if (i > 0) continue;
                Image bar = Kit.Pin(Kit.Part(cell, "bar"), 0, 0, 0, 0, 66, 11);
                Image done = Kit.Part(bar.transform, "bar-fill");
                done.color = Kit.Good;
                app.Windows.Live(() => Kit.Share(done.rectTransform, (Client.Now - since) / (float)Math.Max(1, each)));
            }
        }

        /// <summary>Who stands ready, below the cards: the General, the Commanders, everything that is trained, and what can be done with it.</summary>
        private void Ready()
        {
            RectTransform foot = app.Windows.Foot();
            Image trough = Kit.Size(Kit.Part(foot, "trough"), 200, 68, 1);
            RectTransform all = Kit.Strip(trough.transform, 4);
            Kit.Fill((RectTransform)all.parent, 8, 2, 8, 2);
            Village.generals.TryGetValue(Village.leader, out Village.General g);
            if (g != null)
            {
                Key lead = Kit.Size(Kit.Button(all, "", () => app.Growth.House(Growth.CASTLE), Bare), 128, 62);
                lead.name = "Button general";
                Kit.Pin(Kit.Whole(lead.Face, Icons.Of("unit/" + Village.leader)), 0, 0.5f, 0, 0, 62, 60);
                Text state = Kit.Pin(Kit.Over(lead.Face, "", 14, TextAnchor.MiddleLeft), 0, 0.5f, 62, 0, 66, 60);
                app.Windows.Live(() => state.text = g.restUntil > Client.Now ? Texts.Time(g.restUntil - Client.Now) : Texts.Get("level.short", g.level));
            }
            int kinds = Village.commanders.Count;
            foreach (KeyValuePair<string, int> c in Village.commanders)
            {
                RectTransform cell = Kit.Size(Kit.Box(all, "Ready"), 56, 62);
                Kit.Fill(Kit.Whole(cell, Icons.Of("unit/" + c.Key)), 1, 8, 1, 0);
                Kit.Over(cell, Texts.Get("level.short", c.Value), 15, TextAnchor.LowerCenter, Kit.Gold).fontStyle = FontStyle.Bold;
            }
            foreach ((string id, int n) in Content.units.Where(u => u.trainable).Select(u => u.id).Concat(Content.tactics.Select(t => t.id)).Select(id => (id, Village.InStock(id))).Where(x => x.Item2 > 0))
            {
                kinds++;
                Content.TacticDef tactic = Content.Tactic(id);
                RectTransform cell = Kit.Size(Kit.Box(all, "Ready"), 56, 62);
                Kit.Fill(Kit.Whole(cell, tactic != null ? Loot.Tactic(tactic) : Nations.UnitPicture(Village.nation, id, Village.UnitLevel(id))), 1, 8, 1, 0);
                Text count = Kit.Over(cell, "x" + n, 15, TextAnchor.LowerCenter);
                count.fontStyle = FontStyle.Bold;
            }
            if (kinds == 0) Kit.Size(Kit.Label(all, Texts.Get("prepare.nobody"), 17, TextAnchor.MiddleLeft, Kit.Ink), 420, 60);
            if (g != null && g.restUntil <= Client.Now && !Rules.growth.Trained(Village, Village.leader)) app.Growth.Train(foot, Village.leader, 150, 62, "train.general"); // and not the troops beside it
            if (app.Growth.Grounded) app.Growth.Train(foot, Command.DRONES, 130, 62);
            if (Village.lost.Count > 0) Kit.Size(Kit.Button(foot, Texts.Get("retrain.go"), app.Haste.Retrain, Kit.Warn), 150, 62);
            app.Detachments.Way(foot, () => Army());
        }

        /// <summary>A button without a plate of its own.</summary>
        private static readonly Skin Bare = new(Color.clear);

        /// <summary>Room for donated troops, with what the alliance adds.</summary>
        internal int GuestRoom() => Rules.GuestRoom(Village) + (Client.Membership == null ? 0 : Content.alliances.Perk(Client.Membership.level, "guests"));

        /// <summary>Troops of allies: they go along into the next battle and are then used up. The player decides whether they defend the town as well.</summary>
        private void Guests(RectTransform column)
        {
            Note(column, Texts.Get("guests.how"), null, 50);
            bool rest = Village.guestsRest;
            RectTransform guard = Shelf(column, Icons.Of("sign/shield"), 78);
            Words(guard, Texts.Get("guests.guard"), Texts.Get(rest ? "guests.guard.off" : "guests.guard.on"));
            Kit.Size(Kit.Button(guard, Texts.Get(rest ? "off" : "on"), () => app.Try(new PlayerAction { type = "guests", count = rest ? 1 : 0 }), rest ? Kit.Plain : Kit.Go), 130, 58);
            foreach (Village.Guest g in Village.guests)
                Words(Shelf(column, Nations.UnitPicture(g.nation, g.unit, g.level), 76), Nations.UnitName(Content, g.nation, g.unit, g.level) + "   x" + g.count,
                    Texts.Get("level", g.level) + (g.from.Length > 0 ? "   " + Texts.Get("guests.from", g.from) : ""));
            Kit.Size(Kit.Button(Kit.Size(Kit.Row(column, 10, TextAnchor.MiddleCenter), -1, 74), Texts.Get("membership"), () => app.Alliance.Open(), Kit.Go), 230, 62);
        }

        /// <summary>Troop tactics cannot be trained: they are found, won and traded.</summary>
        private void Stronghold(RectTransform column)
        {
            RectTransform how = app.Windows.Band(true, 52);
            Kit.Label(how, Texts.Get("stronghold.how"), 17, TextAnchor.MiddleLeft, Kit.Dim);
            RectTransform cards = app.Windows.Cards(2, 158, 209);
            foreach (Content.TacticDef t in Content.tactics.Where(t => t.facility == Goods.STRONGHOLD && Village.InStock(t.id) > 0))
            {
                RectTransform card = Card(cards, t.name, "", Loot.Tactic(t), true, Kit.Clay.dye, () => Tactic(t), 50, 16);
                Text count = Kit.Over(card, "x" + Village.InStock(t.id), 24, TextAnchor.LowerRight, Kit.Gold);
                count.fontStyle = FontStyle.Bold;
                Kit.Fill(count.rectTransform, 10, 12, 14, 30);
                Fits(Kit.Pin(Kit.Row(card, 3), 0, 0, 14, 14, 60, 20), "fact-army", t.space.ToString(), 50);
            }
        }

        /// <summary>Brings what a war has won from the Command Post into the stores.</summary>
        public void Fetch()
        {
            Bag before = new();
            before.PutAll(Village.warLoot);
            if (!app.Try(new PlayerAction { type = "fetch" })) return;
            App.Sound.Play("claim");
            foreach (Content.NamedDef r in Content.resources) before[r.id] = before.Or(r.id, 0) - Village.warLoot.Or(r.id, 0);
            app.Overlay.Notice(Texts.Get("quest.claimed", Texts.Amounts(Content, before)));
        }

        // ---------------------------------------------------------------- study

        private string school = Halls[0];

        public void Study() => app.Windows.Open(Texts.Get("study"), column =>
        {
            int era = Rules.Era(Village);
            List<Content.UnitDef> all = Content.units.Where(u => u.trainable && u.era <= era).ToList();
            List<string> schools = Halls.Where(h => all.Exists(u => u.facility == h)).ToList();
            if (!schools.Contains(school)) school = schools[0];
            app.Windows.Hall("leather", "stone", true);
            Purse("gold", "food", "oil", Goods.CROWNS);
            app.Windows.Tabs(schools, school, h => Texts.Get("facility." + h), h =>
            {
                school = h;
                app.Windows.Rebuild(false);
            }, SignOf);
            RectTransform foot = app.Windows.Foot();
            bool shut = Rules.Shut(Village, VillageRules.BLACKSMITH);
            if (Village.study == null) Kit.Size(Kit.Label(foot, shut ? Closed(VillageRules.BLACKSMITH) : Texts.Get("study.none"), shut ? 17 : 20, TextAnchor.MiddleCenter, Kit.Brown), 560, 60);
            else
            {
                Studying(foot, Kit.Brown, Village.study);
                SecondPlace(Kit.Column(app.Windows.Band(true, 76), 0));
            }
            RectTransform cards = app.Windows.Cards(2, 192, Village.study == null ? 247 : 205);
            foreach (Content.UnitDef u in all.Where(u => u.facility == school))
            {
                int level = Rules.TroopLevel(Village, u);
                Village.Study s = Studies.FirstOrDefault(x => x.unit == u.id);
                bool last = level >= u.levels.Count, now = s != null;
                Content.UnitLevel next = last ? null : u.At(level + 1);
                bool able = !last && next.researchLevel <= Rules.ResearchLevel(Village, Rules.TeacherOf(u));
                RectTransform card = Card(cards, Nations.UnitName(Content, Village.nation, u.id, last ? level : level + 1), last ? Texts.Get("level", level) : level == 0 ? Texts.Get("level", 1) : Texts.Get("level", level) + " > " + (level + 1),
                    Nations.UnitPicture(Village.nation, u.id, last ? level : level + 1), able || last, Kit.Clay.dye, () => app.Troops.Open(u.id, true), 84, 18);
                if (last || now) Shut(card, Texts.Get(last ? "building.highest" : s.endsAt <= Client.Now ? "study.ready" : level == 0 ? "study.going" : "study.here"), 14, false);
                else if (!able) Shut(card, NeedsSchool(Rules.TeacherOf(u), next.researchLevel));
                if (last || now || !able) continue;
                Takes(card, Rules.StudyMs(Village, u, level + 1), 0, 62);
                Key go = Kit.Pin(Buy(card, Texts.Get(level == 0 ? "lesson.learn" : "upgrade"), Rules.StudyPrice(Village, u, level + 1), () => app.Try(new PlayerAction { type = "study", target = u.id }, Learning), 168, 58), 0.5f, 0, 0, 4, 168, 58);
                go.name = "Button study " + u.id;
                go.interactable = Rules.StudyPlace(Village, u.id) && !shut;
            }
        });

        /// <summary>What the Blacksmith works on or has finished, at one place or at two.</summary>
        internal IEnumerable<Village.Study> Studies => new[] { Village.study, Village.secondStudy }.Where(s => s != null);

        /// <summary>The second place of the Blacksmith while the first one is taken: what is done there, that it is free, or what it costs.</summary>
        private void SecondPlace(RectTransform column)
        {
            const string Smith = VillageRules.BLACKSMITH;
            if (Village.secondStudy != null) Studying(Shelf(column, null, 76), Kit.Ink, Village.secondStudy);
            else if (Village.desks.Contains(Smith)) Words(Shelf(column, Look(Content.Building(Smith), Rules.Best(Village, Smith)), 76), Texts.Get("desk.smith"), Texts.Get("desk.free"), Kit.Gold);
            else app.Growth.Desk(column, Smith, Look(Content.Building(Smith), Rules.Best(Village, Smith)), Texts.Get("desk.smith"), Texts.Get("desk.smith.how"));
        }

        private static void Learning() => App.Sound.Play("study");

        /// <summary>The end of the window about these troops: what their next level costs.</summary>
        internal void Better(Content.UnitDef u)
        {
            int level = Rules.TroopLevel(Village, u);
            if (level >= u.levels.Count) return;
            if (!Rules.StudyPlace(Village, u.id))
            {
                Studying(app.Windows.Foot(), Kit.Brown, Studies.FirstOrDefault(s => s.unit == u.id) ?? Village.study);
                return;
            }
            int needs = u.At(level + 1).researchLevel;
            bool able = needs <= Rules.ResearchLevel(Village, Rules.TeacherOf(u)), shut = Rules.Shut(Village, VillageRules.BLACKSMITH);
            PlayerAction Begin() => new() { type = "study", target = u.id };
            Deal(Texts.Get(level == 0 ? "lesson.learn" : "upgrade"), Rules.StudyPrice(Village, u, level + 1), Rules.StudyMs(Village, u, level + 1), 0, able && !shut, () => app.Try(Begin(), () =>
            {
                Learning();
                app.Windows.Close();
            }), Begin(), () => Village.study.unit == u.id ? Haste.STUDY : Haste.SECOND_STUDY, () =>
            {
                Learning();
                app.Windows.Close();
            }, Rules.StudyXp(u.id, level + 1));
            if (!able || shut) Kit.Fill(Kit.Label(app.Windows.Band(false, 26, 4), able ? Closed(VillageRules.BLACKSMITH) : NeedsSchool(Rules.TeacherOf(u), needs), 18, TextAnchor.MiddleCenter, app.Windows.Word == Kit.Brown ? Kit.Rust : Kit.Bad).rectTransform);
        }

        /// <summary>What the Blacksmith is working on, troops or a coalition: in the foot of a hall, or as a row in a well.</summary>
        internal void Studying(RectTransform row, Color c, Village.Study s)
        {
            (Pic look, string name) = Studied(s);
            Kit.Size(Kit.Whole(row, look), 62, 62);
            RectTransform words = Kit.Size(Kit.Column(row, 1, TextAnchor.MiddleLeft), 330, -1, 1);
            Text what = Kit.Size(Kit.OneLine(Kit.Label(words, name, 19, TextAnchor.MiddleLeft, c)), 330, 26);
            what.fontStyle = FontStyle.Bold;
            if (s.endsAt <= Client.Now)
            {
                Kit.Size(Kit.OneLine(Kit.Label(words, Texts.Get("study.ready"), 18, TextAnchor.MiddleLeft, c)), 330, 30);
                Kit.Size(Kit.Button(row, Texts.Get("claim"), ClaimStudy, Kit.Go), 284, 62);
                return;
            }
            Countdown(Kit.Size(Kit.Column(words, 0), 330, 32), s.startedAt, s.endsAt);
            app.Haste.Button(row, s == Village.study ? Haste.STUDY : Haste.SECOND_STUDY, 0, 150, 62);
            Kit.Size(Kit.Button(row, Texts.Get("cancel"), () => Stop(Texts.Get("study"), new PlayerAction { type = "cancelStudy", target = s.unit }), Kit.Warn), 130, 62);
        }

        /// <summary>Takes over what the Blacksmith has finished.</summary>
        internal void ClaimStudy()
        {
            List<string> names = Studies.Where(s => s.endsAt <= Client.Now).Select(s => Studied(s).name).ToList();
            app.Try(new PlayerAction { type = "claimStudy" }, () =>
            {
                App.Sound.Play("claim");
                foreach (string name in names) app.Overlay.Notice(name);
            });
        }

        /// <summary>The same as a picture and a name.</summary>
        internal (Pic look, string name) Studied(Village.Study s)
        {
            string unit = s.unit;
            Content.CoalitionDef c = Content.Coalition(unit);
            int next = Rules.NextLevel(Village, unit);
            return (c != null ? Icons.Of("sign/" + c.id) : Nations.UnitPicture(Village.nation, unit, next), Texts.Get("study.now", c != null ? c.name : Nations.UnitName(Content, Village.nation, unit, next), next));
        }

        /// <summary>Which building has to come how far first.</summary>
        internal string NeedsSchool(string house, int level) => Texts.Get("study.needs", Content.Building(house).Called(level), level);

        /// <summary>
        /// Asks before a work is stopped, because only at first everything comes back that was paid. The window below stays. Other work has a question of its own, which is null when there is nothing left
        /// to stop, and an answer.
        /// </summary>
        internal void Stop(string what, PlayerAction act, Func<string> ask = null, string yes = "building.cancel.yes") => app.Windows.Over(what, column =>
        {
            string question = ask == null ? Texts.Get("building.cancel", Texts.Time(Content.rules.regretSeconds * 1000L), Content.rules.regretPercent) : ask();
            if (question == null)
            {
                app.Windows.Close();
                return;
            }
            app.Windows.Note();
            Kit.Size(Kit.Label(column, question, 22, TextAnchor.MiddleCenter), -1, 150);
            RectTransform row = app.Windows.Foot();
            Kit.Size(Kit.Button(row, Texts.Get("no"), app.Windows.Close, Kit.Warn, null, 26), 290, 74);
            Kit.Size(Kit.Button(row, Texts.Get(yes), () =>
            {
                app.Windows.Close();
                app.Try(act);
            }, Kit.Go, null, 26), 290, 74);
        });
    }
}
