using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>Campaign, the way into an attack, battle result and ranking.</summary>
    internal sealed class BattleWindows
    {
        private readonly App app;
        /// <summary>The map of the campaign that is spread out.</summary>
        private string map = "";

        public BattleWindows(App app) => this.app = app;

        private Content Content => app.Client.Content;

        public static void Stars(Transform row, Content content, int stars, float size)
        {
            for (int i = 1; i <= content.rules.MostStars(); i++) Kit.Size(Kit.Picture(row, Icons.Of(i <= stars ? "sign/star" : "sign/star-off")), size, size);
        }

        private static RectTransform Shelf(RectTransform column, float height) => Kit.Plate(column, height, 12);

        private static void Words(RectTransform row, string name, string under)
        {
            RectTransform words = Kit.Size(Kit.Column(row, 2, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, name, 21);
            Kit.Label(words, under, 16, TextAnchor.MiddleLeft, Kit.Dim);
        }

        /// <summary>One map after the other. It opens where the player has got to.</summary>
        public void Campaign()
        {
            Content.MissionDef next = Content.missions.FirstOrDefault(m => Earned(m) == 0 && app.Client.Rules.MissionOpen(app.Client.Shown, m));
            map = (next ?? Content.missions[Content.missions.Count - 1]).campaign;
            app.Windows.Open(Texts.Get("campaign"), column => Stops(column, next));
        }

        private int Earned(Content.MissionDef m) => app.Client.Shown.missionStars.Or(m.id, 0);

        private void Stops(RectTransform column, Content.MissionDef next)
        {
            app.Windows.Hall("map", "wood");
            List<string> maps = Content.missions.Select(m => m.campaign).Distinct().ToList();
            app.Windows.Tabs(maps, map, m => m, m =>
            {
                map = m;
                app.Windows.Rebuild(false);
            });
            List<Content.MissionDef> stops = Content.missions.Where(m => m.campaign == map).ToList();
            TownWindows.Heading(column, Texts.Get("campaign.stars", stops.Sum(Earned), stops.Count * Content.rules.MostStars()));
            if (stops.FirstOrDefault(m => m.mapReward != null) is { } whole && stops.Any(m => Earned(m) == 0))
                TownWindows.Note(column, Texts.Get("campaign.map", Texts.Amounts(Content, whole.mapReward)), Kit.Gold, 30);
            foreach (Content.MissionDef m in stops)
            {
                int stars = Earned(m);
                bool open = app.Client.Rules.MissionOpen(app.Client.Shown, m);
                Bag left = app.Client.Rules.MissionLeft(app.Client.Shown, m);
                RectTransform row = Shelf(column, 104);
                if (m == next) app.Windows.Reveal(row);
                Words(row, m.name, open ? m.text + "\n" + (left.Values.Any(n => n > 0) ? Texts.Get("campaign.left", Texts.Amounts(Content, left)) : Texts.Get("campaign.empty"))
                    : Texts.Get("campaign.locked", string.Join(" / ", m.requires.Select(r => Content.Mission(r).name))));
                Stars(row, Content, stars, 28);
                string id = m.id;
                Button go = Kit.Size(Kit.Button(row, Texts.Get("campaign.go"), () => app.StartMission(id), Kit.Go), 120, 60);
                go.interactable = open;
            }
        }

        // ---------------------------------------------------------------- before an attack on another player

        /// <summary>Who goes along, what helps them, and what looking for an opponent costs.</summary>
        public void Prepare() => app.Windows.Open(Texts.Get("prepare"), column =>
        {
            app.Windows.Hall("steel");
            Village v = app.Client.Shown;
            VillageRules rules = app.Client.Rules;
            List<Command.Levy> army = rules.command.Army(v);
            Dictionary<string, List<(Pic look, string count, bool leads)>> halls = new();
            void Join(string hall, Pic look, string count, bool leads = false)
            {
                if (!halls.TryGetValue(hall, out var all)) halls[hall] = all = new();
                all.Add((look, count, leads));
            }
            foreach (Command.Levy l in army.Where(l => Content.Unit(l.item) is { } u && (u.general || u.commander)))
                Join("barracks", Icons.Of("unit/" + l.item), Texts.Get("level.short", Content.Unit(l.item).general ? v.generals[l.item].level : v.commanders[l.item]), true);
            foreach (IGrouping<string, Command.Levy> g in army.GroupBy(l => l.item))
            {
                Content.UnitDef u = Content.Unit(g.Key);
                if (u == null) Join(Content.Tactic(g.Key).facility, Loot.Tactic(Content.Tactic(g.Key)), "x" + g.Sum(l => l.count));
                else if (u.trainable) Join(u.facility, Nations.UnitPicture(v.nation, u.id, v.UnitLevel(u.id)), "x" + g.Sum(l => l.count));
            }
            foreach (Village.Guest g in v.guests) Join("guests", Icons.Of("unit/" + g.unit, g.level), "x" + g.count);

            foreach (string hall in new[] { "barracks", "factory", "airstrip", "waracademy", Goods.STRONGHOLD, "mercenarycamp" })
                if (rules.Capacity(v, hall) > 0) Party(column, hall, rules.UsedCapacity(v, hall) + " / " + rules.Capacity(v, hall), halls.GetValueOrDefault(hall), "prepare.nobody", () => app.TownWindows.Army(hall));
            if (halls.ContainsKey(Command.SILO)) Party(column, Command.SILO, "", halls[Command.SILO], "prepare.nobody", () => app.TownWindows.Choose(b => b.type == Command.SILO && b.level > 0, b => app.TownWindows.Building(b.id)));
            foreach (Content.BuildingDef d in Content.buildings.Where(d => d.power.Length > 0 && rules.Complete(v, d.id))) Join("wonders", Loot.Tactic(Content.Tactic(d.power)), "x1");
            if (halls.ContainsKey("wonders")) Party(column, "wonders", "", halls["wonders"], "prepare.nobody", () => app.TownWindows.Choose(b => b.level > 0 && Content.Building(b.type).power.Length > 0, b => app.TownWindows.Building(b.id)));
            bool alone = app.Client.Membership == null;
            if (rules.Era(v) >= Content.alliances.era)
                Party(column, "guests", alone ? "" : rules.GuestsHere(v) + " / " + app.TownWindows.GuestRoom(), halls.GetValueOrDefault("guests"), alone ? "prepare.alone" : "prepare.nobody", () => app.Alliance.Open(alone ? null : "troops"));
            if (rules.Standing(v, Depot.TEMPLE)) Blessed(column, v);

            long left = app.Client.ShieldUntil - app.Client.Now;
            if (left > 0) TownWindows.Note(column, Texts.Get("prepare.peace"), Kit.Bad, 30);
            if (v.broken > 0) TownWindows.Note(column, Texts.Get("prepare.broken", v.broken), Kit.Gold, 30);
            long fee = Content.rules.searchCost[rules.Era(v) - 1];
            RectTransform foot = app.Windows.Foot();
            app.Detachments.Way(foot, Prepare);
            Key go = app.TownWindows.Buy(foot, Texts.Get("prepare.find"), new Bag { ["gold"] = fee }, app.Search, 320, 66, 0, true);
            go.Skin = Kit.Warn;
            go.interactable = (army.Count > 0 || v.guests.Count > 0) && v.Amount("gold") >= fee;
        });

        /// <summary>One line of the army: its hall, how much of it there is, who it is, and the way to more.</summary>
        private void Party(RectTransform column, string hall, string room, List<(Pic look, string count, bool leads)> who, string none, Action more)
        {
            RectTransform row = Shelf(column, 80);
            Kit.Size(Kit.Label(row, (hall == Command.SILO ? Content.Building(hall).name : Texts.Get("facility." + hall)) + (room.Length > 0 ? "\n" + room : ""), 17), 150, 60);
            RectTransform holder = Kit.Size(Kit.Box(row, "Who"), -1, 70, 1);
            if (who == null) Kit.Label(holder, Texts.Get(none), 16, TextAnchor.MiddleLeft, Kit.Dim);
            else
            {
                RectTransform strip = Kit.Strip(holder);
                foreach ((Pic look, string count, bool leads) in who)
                {
                    Image cell = Kit.Size(Kit.Panel(strip, Kit.Night, false), 58, 70);
                    Kit.Pin(Kit.Picture(cell.transform, look), 0.5f, 1, 0, -2, 48, 48);
                    Kit.Pin(Kit.Label(cell.transform, count, 15, TextAnchor.MiddleCenter, leads ? Kit.Gold : Kit.Ink), 0.5f, 0, 0, 1, 56, 20);
                }
            }
            Kit.Size(Kit.Sign(row, "more " + hall, more, Kit.Plus), 52, 52);
        }

        /// <summary>The blessings that lie on the town now, and the way to others.</summary>
        private void Blessed(RectTransform column, Village v)
        {
            RectTransform row = Shelf(column, 72);
            Kit.Size(Kit.Label(row, Texts.Get("depot.enter.temple"), 17), 150, 50);
            RectTransform all = Kit.Size(Kit.Row(row, 8), -1, 60, 1);
            List<Village.Boost> now = v.boosts.Where(b => b.uses > 0 || b.until > app.Client.Now).ToList();
            foreach (Village.Boost b in now.Take(3))
            {
                Kit.Size(Kit.Picture(all, Icons.Of("sign/" + b.item)), 48, 48);
                Text words = Kit.Size(Kit.Label(all, "", 14), 118, 50);
                string name = Content.Item(b.item).name;
                app.Windows.Live(() => words.text = name + "\n" + DepotWindows.Lasts(b, app.Client.Now));
            }
            if (now.Count == 0) Kit.Size(Kit.Label(all, Texts.Get("prepare.nobody"), 16, TextAnchor.MiddleLeft, Kit.Dim), 300, 40);
            Kit.Size(Kit.Sign(row, "more temple", () => app.Depot.House(Depot.TEMPLE), Kit.Plus), 52, 52);
        }

        /// <summary>The Victory Chest: opened when it is full, and until then what it is and what can be in it.</summary>
        public void Victory()
        {
            VillageRules rules = app.Client.Rules;
            Village v = app.Client.Shown;
            int stars = v.victoryStars, asks = rules.daily.VictoryStars(v), medals = stars > 0 ? v.victoryMedals : app.Client.Rating;
            if (stars >= asks) app.Bring(new PlayerAction { type = "victoryChest" });
            else app.Windows.Open(Texts.Get("victory"), column =>
            {
                RectTransform row = TownWindows.Shelf(column, Icons.Of("sign/chest"), 104);
                RectTransform words = TownWindows.Words(row, Texts.Get("victory.stars", stars, asks), "");
                RectTransform all = Kit.Size(Kit.Row(words, 3), -1, 34);
                for (int i = 1; i <= asks; i++) Kit.Size(Kit.Picture(all, Icons.Of(i <= stars ? "sign/star" : "sign/star-off")), 32, 32);
                TownWindows.Note(column, Texts.Get("victory.how", rules.daily.VictoryHours(v)), null, 56);
                TownWindows.Heading(column, Texts.Get("victory.inside"));
                Content.RewardDef now = Goods.Tier(Content.daily.victory.chests, medals);
                foreach (Content.TierDef t in Content.daily.victory.chests)
                {
                    RectTransform line = Kit.Plate(column, 48, 10, t.brings == now ? Kit.Plain : Kit.Shelf);
                    Kit.Size(Kit.Label(line, Texts.Get("victory.from", Texts.Number(t.from)), 17, TextAnchor.MiddleLeft, t.brings == now ? Kit.Gold : Kit.Ink), 200, 40);
                    Loot.Row(Kit.Size(Kit.Row(line, 0), -1, 40, 1), Content, Loot.Of(rules, t.brings, rules.Era(v)), 32);
                }
            });
        }

        // ---------------------------------------------------------------- after a battle

        /// <summary>A victory has steps of its own: with all stars, with more than half of them, or with fewer.</summary>
        public static string Title(Content content, int stars)
        {
            int most = content.rules.MostStars();
            return Texts.Get(stars == 0 ? "result.lost" : stars == most ? "result.total" : 2 * stars > most ? "result.won" : "result.marginal");
        }

        internal static string Signed(int n) => n > 0 ? "+" + n : n.ToString();

        // ---------------------------------------------------------------- ranking

        private const string Players = "ranking.towns", ByMedals = "ranking.alliances", ByGlory = "ranking.glory";
        /// <summary>The server counts no further than this.</summary>
        private const int Furthest = 10_000;

        /// <summary>Players by their Medals, alliances by those of their members, and alliances by the Glory they have won in World Wars.</summary>
        public void Ranking(string tab = Players) => app.Run(async () =>
        {
            Ranking all = tab == Players ? await app.Client.Ranking() : null;
            List<AllianceRow> rows = tab == Players ? null : await app.Client.AllianceRanking(tab == ByGlory);
            app.Windows.Open(Texts.Get("ranking"), column =>
            {
                app.Windows.Tabs(new[] { Players, ByMedals, ByGlory }, tab, t => Texts.Get(t), Ranking);
                if (rows != null)
                {
                    TownWindows.Note(column, Texts.Get(tab == ByGlory ? "ranking.glory.how" : "ranking.alliances.how"), null, 24);
                    for (int i = 0; i < rows.Count; i++)
                        Rank(column, (i + 1).ToString(), rows[i].name, rows[i].id == app.Client.Membership?.id, Texts.Get("level", rows[i].level), 90, AllianceWindows.Badge(Content, rows[i].glory),
                            AllianceWindows.Division(Content, rows[i].glory), tab == ByGlory ? rows[i].glory : rows[i].medals);
                    return;
                }
                Rank me = all.me;
                TownWindows.Note(column, Texts.Get(me.place == 0 ? "ranking.none" : "ranking.visit"), null, 24);
                if (me.place > all.best.Count) Town(column, me, me.place > Furthest ? Texts.Number(Furthest) + "+" : Texts.Number(me.place), true);
                foreach (Rank r in all.best)
                {
                    bool mine = r.account == me.account;
                    RectTransform row = Town(column, r, r.place.ToString(), mine);
                    if (mine) continue;
                    row.GetComponent<Image>().raycastTarget = true;
                    row.gameObject.AddComponent<Button>().onClick.AddListener(() => app.VisitTown(r.account, false, () => Ranking()));
                    row.name = "Button visit " + r.place;
                }
            });
        });

        private RectTransform Town(RectTransform column, Rank r, string place, bool mine) =>
            Rank(column, place, r.name, mine, Texts.Age(Content, r.era) + "  " + (Content.Nation(r.nation)?.name ?? ""), 220, LeagueOf(r.rating), Content.League(r.rating).name, r.rating);

        private Pic LeagueOf(int rating) => Icons.Of("sign/league-" + Content.League(rating).id);

        private static RectTransform Rank(RectTransform column, string place, string name, bool mine, string what, float width, Pic badge, string step, int points)
        {
            RectTransform row = Shelf(column, 48);
            if (mine) Kit.Fill(Kit.Size(Kit.Part(row, "gold"), -1, -1).rectTransform, -6, -9, -6, -5).GetComponent<LayoutElement>().ignoreLayout = true;
            Kit.Size(Kit.OneLine(Kit.Label(row, place + ".", 20)), 76, 36);
            Kit.Size(Kit.Label(row, name, 20, TextAnchor.MiddleLeft, mine ? Kit.Gold : Kit.Ink), -1, 36, 1);
            Kit.Size(Kit.Label(row, what, 17, TextAnchor.MiddleLeft, Kit.Dim), width, 36);
            Kit.Size(Kit.Picture(row, badge), 36, 36);
            Kit.Size(Kit.Label(row, step, 17, TextAnchor.MiddleLeft, Kit.Dim), 120, 36);
            Kit.Size(Kit.Label(row, Texts.Number(points), 20, TextAnchor.MiddleRight), 90, 36);
            return row;
        }
    }
}
