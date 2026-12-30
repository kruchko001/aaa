using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The World War: the search for an opponent, Planning Day with its donations, War Day with its attacks.</summary>
    internal sealed partial class AllianceWindows
    {
        private const string Planning = "planning", Battle = "battle", Over = "over";
        private War war;
        /// <summary>The server was asked, so no war means that there has never been one.</summary>
        private bool asked;

        /// <summary>So many attacks of the log are shown at first, and so many more each time somebody asks for older ones: a large war has two hundred.</summary>
        private const int LogPage = 40;
        private int logged = LogPage;

        private async Task LoadWar()
        {
            try
            {
                war = await Client.LoadWar();
                ally = givingPlace > 0 && war.state == Planning ? await Client.VisitAlly(givingPlace) : null;
            }
            catch (RequestFailed e) when (e.code == "NOTHING_THERE")
            {
                war = null;
            }
            asked = true;
        }

        private void WarTab(RectTransform column)
        {
            app.Windows.Theme = "music-before";
            if (!asked)
            {
                Note(column, Texts.Get("wait"), 90);
                return;
            }
            if (ally != null)
            {
                Donate(column);
                return;
            }
            bool over = war == null || war.state == Over, waits = war != null && over && war.chest.Length > 0 && Village.bag.Or(war.chest, 0) > 0;
            if (waits) Won(column); // a chest nobody has opened yet comes first
            if (over) Seek(column);
            if (war == null) return;
            WarSide us = war.sides[war.side], them = war.sides[1 - war.side];

            RectTransform score = Shelf(column, 92, Kit.Night);
            Emblem(score, us.emblem, 60);
            Words(score, us.name, Destroyed(us));
            Kit.Size(Kit.Label(score, us.stars + " : " + them.stars, 40, TextAnchor.MiddleCenter, Kit.Gold), 160, 70);
            RectTransform right = Kit.Size(Kit.Column(score, 1, TextAnchor.MiddleRight), -1, -1, 1);
            right.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(right, them.name, 20, TextAnchor.MiddleRight);
            Kit.Label(right, Destroyed(them), 15, TextAnchor.MiddleRight, Kit.Dim);
            Emblem(score, them.emblem, 60);

            Slide(column, us, them, over);
            Text state = Kit.Size(Kit.Label(column, "", 19, TextAnchor.MiddleCenter, Kit.Gold), -1, 34);
            if (over) state.text = Texts.Get("war.result." + us.result, us.gloryChange.ToString("+0;-0;0"), us.xpGain);
            else app.Windows.Live(() => state.text = Texts.Get("war.state." + war.state, Texts.Time(war.until - Client.Now)));
            if (!over) Note(column, Texts.Get("war.stake", war.win.ToString("+0;-0;0"), war.loss.ToString("+0;-0;0")), 26);
            if (over && war.place > 0 && !waits) Won(column);
            if (!over && war.place == 0) Note(column, Texts.Get("war.watching"), 26);
            else if (war.state == Planning) Preparing(column, us.spots[war.place - 1]);
            else if (!over) Note(column, Texts.Get("war.attacks", war.attacksLeft, war.place), 26);

            foreach (WarSpot s in them.spots) Spot(column, s, true, over);
            Note(column, us.name, 34, Kit.Gold);
            foreach (WarSpot s in us.spots) Spot(column, s, false, over);
            if (!over) TakePart(column);
            if (war.attacks.Count > 0) Note(column, Texts.Get("log"), 34, Kit.Gold);
            foreach (WarAttack a in war.attacks.Take(logged))
            {
                RectTransform row = Shelf(column, 50);
                string by = war.sides[a.side].spots[a.place - 1].name, on = war.sides[1 - a.side].spots[a.target - 1].name;
                Kit.Size(Kit.Label(row, Texts.Get("war.attack", by, on, a.stars, a.percent, Texts.Time(a.seconds * 1000L)), 17, TextAnchor.MiddleLeft, a.side == war.side ? Kit.Ink : Kit.Bad), -1, 38, 1);
                Kit.Size(Kit.Button(row, Texts.Get("replay"), () => app.WatchReplay(a.battleId, () => Open("war")), null, null, 16), 100, 38);
            }
            if (war.attacks.Count > logged)
                Kit.Size(Kit.Button(column, Texts.Get("log.older", war.attacks.Count - logged), () =>
                {
                    logged += LogPage;
                    app.Windows.Rebuild(false);
                }, Kit.Plain, null, 18), -1, 50).name = "Button older";
        }

        /// <summary>What decides when the stars are even: first the destruction, then the time of the best attacks.</summary>
        private static string Destroyed(WarSide side) =>
            Texts.Percent(Texts.Tenth(side.tenths)) + (side.seconds == 0 ? "" : "\n" + Texts.Get("war.time", Texts.Time(side.seconds * 1000L)));

        // ---------------------------------------------------------------- the War Chests

        private const string Conqueror = "war-conqueror";
        private static readonly string[] Chests = { "war-cadet", "war-combatant", Conqueror };

        /// <summary>The chest slides to the side that leads: by stars, and by destruction when those are even. It shakes for as long as nobody does.</summary>
        private void Slide(RectTransform column, WarSide us, WarSide them, bool over)
        {
            Button bar = Kit.Size(Kit.Button(column, "", ShowChests, Kit.Night), -1, 64);
            bar.name = "Button war chests";
            RectTransform track = Kit.Fill(Kit.Box(bar.transform, "Track"), 24, 28, 24, 28);
            Kit.Fill(Kit.Panel(track, new Color(0, 0, 0, 0.4f), false).rectTransform);
            float lead = us.stars != them.stars ? (us.stars - them.stars) / (float)Math.Max(us.stars, them.stars) : 0.2f * Math.Sign(us.tenths - them.tenths);
            if (over) lead = us.result == "win" ? 1 : us.result == "loss" ? -1 : 0;
            RawImage chest = Kit.Picture(bar.transform, Icons.Of("sign/" + Conqueror));
            Kit.Pin(chest, 0.5f - 0.44f * lead, 0.5f, 0, 0, 58, 58); // one's own side is on the left
            if (lead == 0 && !over) app.Windows.Live(() => chest.transform.localRotation = Quaternion.Euler(0, 0, 7 * Mathf.Sin(Time.unscaledTime * 9)));
        }

        /// <summary>The chest for one's own attacks, and how the next one becomes a better one.</summary>
        private void Won(RectTransform column)
        {
            Content.ItemDef chest = Content.Item(war.chest);
            RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + (chest?.id ?? "chest")), 96);
            string hint = Texts.Get(chest == null ? "war.chest.none" : "war.chest." + chest.id);
            Words(row, chest?.name ?? Texts.Get("war.chest"), chest == null ? hint : chest.info + "\n" + hint, chest == null ? Kit.Dim : Kit.Gold);
            Kit.Size(Kit.Sign(row, "chests", ShowChests, Kit.Ask), 40, 48);
            if (chest != null && Village.bag.Or(chest.id, 0) > 0) Kit.Size(Kit.Button(row, Texts.Get("chest.open"), () => app.Haste.Use(chest), Kit.Go), 130, 58);
        }

        private void ShowChests() => app.Windows.Over(Texts.Get("war.chests"), column =>
        {
            app.Encyclopedia.Explains("war", "war-chests");
            Note(column, Texts.Get("war.chests.how"), 56);
            foreach (string id in Chests)
            {
                Content.ItemDef chest = Content.Item(id);
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/" + id), 104);
                Words(row, chest.name, chest.info, Kit.Gold);
                Kit.Size(Kit.Sign(row, "inside " + id, () => app.Trade.Inside(chest), Kit.Ask), 40, 48);
            }
        });

        /// <summary>Whether one wants to be in the next World War.</summary>
        private void TakePart(RectTransform column)
        {
            if (Rules.Era(Village) < Alliances.era) return;
            RectTransform row = Shelf(column, 72, Kit.Plain);
            bool able = WarBase.Ready(Village);
            Words(row, Texts.Get("war.part"), able ? Texts.Get("war.part.how") : Texts.Get("build.first", Content.Building(WarBase.POST).name));
            if (!able)
            {
                Kit.Size(Kit.Button(row, Texts.Get("build"), () => app.TownWindows.Build(WarBase.POST), Kit.Go), 130, 52);
                return;
            }
            void Choice(string key, bool yes) => Kit.Size(Kit.Button(row, Texts.Get(key), () =>
            {
                if (hall.ready != yes) Do("ready", new AllianceRequest { count = yes ? 1 : 0 });
            }, hall.ready == yes ? Kit.Go : Kit.Night), 100, 52);
            Choice("war.in", true);
            Choice("war.out", false);
        }

        private void Spot(RectTransform column, WarSpot s, bool enemy, bool over)
        {
            RectTransform row = Shelf(column, enemy ? 84 : 66);
            Kit.Size(Kit.Label(row, s.place + ".", 22, TextAnchor.MiddleCenter, Kit.Gold), 44, 50);
            Kit.Size(Kit.Picture(row, Icons.Of(Pictures.Book.Role("building/towncenter", s.nation), s.era + 1, 4)), 54, 54);
            bool mine = !enemy && s.place == war.place, planning = war.state == Planning;
            string facts = s.by.Length == 0 ? Texts.Age(Content, s.era) : Texts.Get("war.best", s.by, s.percent); // the picture tells the age as well
            if (!enemy && s.given > 0) facts += "   " + Texts.Get("war.given", s.given);
            if (!enemy && !planning) facts += "   " + Texts.Get("war.did", s.starsWon, s.attacksLeft);
            if (enemy) // the one with the same place is about as strong as one's own base
            {
                Content.SpoilDef worth = Alliances.warLoot[Math.Clamp(s.strength, 0, Alliances.warLoot.Count - 1)];
                string brings = string.Join(", ", new[] { (worth.gold, "gold"), (worth.oil, "oil") }.Where(w => w.Item1 > 0).Select(w => Texts.Number(w.Item1) + " " + Loot.Name(Content, w.Item2)));
                facts += "\n" + Texts.Get("war.worth", brings)
                    + (s.place == war.place && war.state == Battle ? "   " + Texts.Get("war.advised") : "");
            }
            Words(row, s.name, facts, mine ? Kit.Gold : Kit.Ink);
            if (!planning) BattleWindows.Stars(row, Content, s.stars, 24);
            if (over) return;
            if (!enemy)
            {
                if (mine || !planning) return;
                Kit.Size(Kit.Button(row, Texts.Get("troops.give"), () => app.Run(async () =>
                {
                    Lay(s.place);
                    await LoadWar();
                    app.Windows.Rebuild(false);
                }), Kit.Go, null, 17), 150, 48);
                return;
            }
            bool done = war.attacks.Any(a => a.side == war.side && a.place == war.place && a.target == s.place), may = war.state == Battle && war.attacksLeft > 0 && !s.busy && !done;
            Kit.Size(Kit.Button(row, Texts.Get("war.scout"), () => app.Visit(s.place, may), null, null, 17), 90, 48);
            if (war.state != Battle || war.place == 0) return;
            Kit.Size(Kit.Button(row, Texts.Get(done ? "war.done" : s.busy ? "war.busy" : "war.go"), () => app.FindWar(s.place), Kit.Warn, null, 17), 100, 48).interactable = may;
        }

        // ---------------------------------------------------------------- before and between wars

        private void Seek(RectTransform column)
        {
            TakePart(column);
            int ready = hall.members.Count(m => m.ready && m.era >= Alliances.era);
            RectTransform row = Shelf(column, 70, Kit.Plain);
            if (hall.searchSize > 0)
            {
                Words(row, Texts.Get("war.seeking", hall.searchSize), Texts.Get("war.seeking.how"));
                if (Needs(CoLeader)) Kit.Size(Kit.Button(row, Texts.Get("place.stop"), () => Do("stopSearch"), Kit.Warn), 120, 52);
                return;
            }
            Words(row, Texts.Get("war.none"), Texts.Get("war.how", ready, Alliances.warAttacks));
            if (!Needs(CoLeader))
            {
                Note(column, Texts.Get("war.who"), 34);
                return;
            }
            RectTransform sizes = Kit.Size(Kit.Row(column, 8, TextAnchor.MiddleCenter), -1, 54);
            foreach (int n in Alliances.warSizes)
            {
                int size = n;
                Button go = Kit.Size(Kit.Button(sizes, n + ":" + n, () => app.Windows.Ask(Texts.Get("membership.tab.war"), Texts.Get("war.sure", size), Texts.Get("war.seek"),
                    () => Do("search", new AllianceRequest { count = size }, "horn"), () => Open("war")), Kit.Go, null, 17), 80, 50);
                go.interactable = n <= ready;
            }
        }

        // ---------------------------------------------------------------- Planning Day

        /// <summary>What there is to do for one's own War Base before the attacks begin.</summary>
        private void Preparing(RectTransform column, WarSpot mine)
        {
            RectTransform row = TownWindows.Shelf(column, app.TownWindows.Look(Content.Building(WarBase.POST), Rules.Best(Village, WarBase.POST)), 76);
            bool post = Rules.Standing(Village, WarBase.POST);
            Words(row, Texts.Get("war.place", war.place), Texts.Get("war.given", mine.given) + "\n" + Texts.Get(post ? "war.base.how" : "war.base.none"));
            if (post) Kit.Size(Kit.Button(row, Texts.Get("plan.war"), () => app.EditBase(true, true), Kit.Go, null, 17), 146, 54);
            if (Rules.GuestRoom(Village) > 0) Kit.Size(Kit.Button(row, Texts.Get("troops.call"), () => Do("askTroops", null, "horn", Texts.Get("troops.called")), Kit.Plain, null, 17), 170, 54);
        }

        /// <summary>The War Base of an ally, and what can be given to it.</summary>
        private void Donate(RectTransform column)
        {
            int space = ally.troops.Sum(g => Content.Unit(g.unit).SpaceAt(g.level) * g.count), tactics = ally.tactics.Values.Sum();
            RectTransform top = Shelf(column, 72);
            Words(top, Texts.Get("troops.to", ally.name), Texts.Get("war.capacity", space, ally.room) + "   " + Texts.Get("war.capacity.tactics", tactics, ally.tacticRoom));
            Kit.Size(Kit.Button(top, Texts.Get("war.look"), () => app.VisitAlly(ally.place), null, null, 17), 100, 50);
            Kit.Size(Kit.Button(top, Texts.Get("back"), () =>
            {
                Lay(0);
                app.Windows.Rebuild(false);
            }), 100, 50);
            List<(Pic look, int n, string from)> there = ally.troops.Select(g => (Nations.UnitPicture(g.nation, g.unit, g.level), g.count, g.from))
                .Concat(ally.tactics.Select(t => (Loot.Tactic(Content.Tactic(t.Key)), t.Value, ""))).ToList();
            for (int i = 0; i < there.Count; i += 8)
            {
                RectTransform row = Kit.Size(Kit.Row(column, 6), -1, 84);
                foreach ((Pic look, int n, string from) in there.Skip(i).Take(8))
                {
                    Image cell = Kit.Size(Kit.Panel(row, Kit.Night, false), 96, 84);
                    Kit.Pin(Kit.Picture(cell.transform, look), 0.5f, 1, 0, -2, 58, 58);
                    Kit.Pin(Kit.Label(cell.transform, "x" + n, 17, TextAnchor.UpperRight, Kit.Gold), 1, 1, -6, -2, 50, 24);
                    Kit.Pin(Kit.Label(cell.transform, from, 12, TextAnchor.MiddleCenter, Kit.Dim), 0.5f, 0, 0, 3, 92, 20);
                }
            }
            int place = ally.place;
            Shop(column, ally.room - space, ally.tacticRoom - tactics, int.MaxValue, (unit, n, crowns) => Client.AllianceDo("reinforce", new AllianceRequest { target = place, unit = unit, count = n, crowns = crowns }));
        }
    }

    /// <summary>A walk through somebody else's town or War Base: before an attack in the war, or only to look at it.</summary>
    internal sealed class Visit : MonoBehaviour, IPointerUser
    {
        public static Visit Make(App app, string title, string about, string nation, List<Content.PlacedDef> layout, Tally generals, bool foe, Action attack = null, Action spy = null,
            Action profile = null)
        {
            Visit v = new GameObject("Visit").AddComponent<Visit>();
            Dictionary<(int, int), Body> walls = new();
            foreach (Content.PlacedDef p in layout)
            {
                Content.BuildingDef def = app.Client.Content.Building(p.type);
                Vector3 at = new(p.x + def.size / 2f, 0, p.y + def.size / 2f);
                (Body b, Body scaffold) = p.busy ? Nations.PutWorks(nation, def, p.level, p.begun, p.turn, v.transform, at, foe) : (Nations.PutBuilding(nation, def, p.level, p.turn, v.transform, at, foe), null);
                if (scaffold != null)
                {
                    scaffold.Lift = 2;
                    scaffold.Sort();
                }
                if (def.Is("wall")) Body.Enter(walls, def, p.turn, p.x, p.y, b);
            }
            Body.JoinAll(walls);
            Folk.Make(app, v.transform).Live(new Hometown(app.Client.Content, nation, layout.Select(p => (p.type, p.begun ? 0 : p.level, p.x, p.y, p.turn))));
            RectTransform canvas = Kit.Canvas("Visit HUD", 12, true);
            canvas.SetParent(v.transform, false);
            RectTransform hud = Kit.SafeArea(canvas);
            string under = (app.Client.Content.Nation(nation)?.name ?? Texts.Get("nation.none")) + (about.Length > 0 ? "\n" + about : "");
            Image head = Kit.Panel(hud, Kit.Cover); // the town lies behind it
            Kit.Pin(Kit.OneLine(Kit.Label(head.transform, title, 22, TextAnchor.MiddleLeft, Kit.Gold)), 0, 1, 14, -8, 314, 30);
            Text facts = Kit.Label(head.transform, under, 17, TextAnchor.UpperLeft, Kit.Dim);
            float high = 52 + Mathf.Ceil(Kit.High(facts, 316)); // some languages need a line more
            Kit.Fill(facts.rectTransform, 14, 6, 10, 42);
            Kit.Pin(head, 0, 1, 12, -12, 340, high);
            if (generals.Count > 0) // they come out of its Castle
            {
                RectTransform row = Kit.Pin(Kit.Row(hud, 6), 0, 1, 12, -20 - high, 500, 78);
                foreach (KeyValuePair<string, int> g in generals)
                {
                    Image cell = Kit.Size(Kit.Panel(row, Kit.Cover, false), 66, 78);
                    Kit.Pin(Kit.Picture(cell.transform, Icons.Of("unit/" + g.Key)), 0.5f, 1, 0, -2, 56, 56);
                    Kit.Pin(Kit.Label(cell.transform, g.Value.ToString(), 17, TextAnchor.MiddleCenter, Kit.Gold), 0.5f, 0, 0, 2, 60, 22);
                }
            }
            Kit.Pin(Kit.Button(hud, Texts.Get("back"), app.Leave), 1, 0, -12, 12, 150, 60);
            if (profile != null) Kit.Pin(Kit.Button(hud, Texts.Get("profile"), profile), 1, 0, -12, 82, 150, 60).name = "Button profile";
            if (attack != null) Kit.Pin(Kit.Button(hud, Texts.Get("war.go"), attack, Kit.Warn), 1, 0, -12, 82, 150, 76);
            if (spy != null) Kit.Pin(Kit.Button(hud, Texts.Get("spy"), spy, Kit.Go), 1, 0, -12, attack == null ? 82 : 168, 150, 60).name = "Button spy";
            app.Rig.LookAt(Stage.Middle, 16);
            return v;
        }

        public bool Press(Vector2 screen) => false;
        public void Drag(Vector2 screen) { }
        public void Drop() { }
        public void Tap(Vector2 screen) { }
        public bool Hold(Vector2 screen, float seconds) => false;
    }
}
