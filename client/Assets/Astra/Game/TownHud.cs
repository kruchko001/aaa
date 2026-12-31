using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>What stays on screen in the town: stores, citizens, the next quest, the ways to everything else.</summary>
    internal sealed partial class TownHud : MonoBehaviour
    {
        /// <summary>A store at the upper edge: its picture, how much is in it, and how full it is. Crowns have no store.</summary>
        internal sealed class Stock
        {
            private static readonly Dictionary<string, Color> Colours = new() { ["gold"] = new(1, 0.82f, 0.18f), ["food"] = new(0.95f, 0.5f, 0.24f), ["oil"] = new(0.4f, 0.72f, 0.5f) };
            public string id;
            public RectTransform cell, fill, picture;
            public Text amount;
            /// <summary>What was in it when it was last shown, -1 for never.</summary>
            public long shown = -1;

            public static Stock Make(RectTransform row, string id)
            {
                bool kept = Colours.TryGetValue(id, out Color c);
                (RectTransform cell, RectTransform picture, Text amount) = Counted(row, "sign/" + id, kept ? 136 : 108);
                Stock s = new() { id = id, cell = cell, amount = amount, picture = picture };
                if (kept) s.fill = Kit.Bar(Kit.Pin(Kit.Box(cell, "Bar"), 0, 1, 40, -26, 92, 16), c);
                return s;
            }
        }

        private sealed class Store
        {
            public Stock stock;
            /// <summary>How much there is room for.</summary>
            public Text most;
        }

        /// <summary>How far everything stays away from the edge of the screen, how wide a small round button is and how wide one of the two large ones, and how far apart those in a corner are.</summary>
        private const float Edge = 8, Disc = 66, Large = 112, Gap = 5, SignsAt = 66;
        private const float Pulses = 0.5f;
        private static readonly Color Learned = new(0.27f, 0.63f, 1);
        /// <summary>The pictures on the round buttons for what can be done with a building, a thing or a piece of land; all others are pictures of the same name.</summary>
        private static readonly Dictionary<string, string> Pictured = new()
        {
            ["info"] = "question", ["upgrade"] = "build", ["repair"] = "wrench", ["yard.raze"] = "clear", ["land.clear"] = "clear", ["place.here"] = "check", ["place.done"] = "check", ["place.stop"] = "cancel",
            ["work.game"] = "hunt", ["work.finds"] = "gather", ["work.clear"] = "clear", ["work.camps"] = "mercflag", ["work.yard"] = "gather", ["work.drops"] = "chest", ["claim"] = "gather",
            ["ripen.fruittree"] = "gather", ["ripen.goldmine"] = "mine",
            ["roads.more"] = "road", ["train"] = "raid", ["hire"] = "mercflag", ["facility.stronghold"] = "stronghold", ["membership"] = "allies", ["warLoot.fetch"] = "warloot", ["study"] = "anvil",
            ["voyages"] = "anchor", ["coalitions"] = "visit", ["membership.tab.laws"] = "law", ["plan.war"] = "plan", ["plan.town"] = "plan", ["ship"] = "goods", ["hurry.finish"] = "timer", ["building.after"] = "next",
            ["growth.enter." + Laws.LIBRARY] = "book", ["growth.enter." + Laws.UNIVERSITY] = "diploma", ["growth.enter." + Growth.CASTLE] = "helmet", ["growth.enter." + Council.HOUSE] = "councilor",
            ["growth.enter." + Museum.HOUSE] = "museum", ["growth.enter." + Growth.MANUFACTORY] = "module", ["growth.enter." + Command.DRONES] = "drone",
            ["depot.enter." + Depot.TEMPLE] = "laurel", ["depot.enter." + Depot.STOREHOUSE] = "store", ["depot.enter." + Depot.VAULT] = "vault", ["depot.enter." + Haste.ARCHIVE] = "speeds",
        };

        /// <summary>Pictures that swell for a moment, because there is more of what they stand for, and for how long still.</summary>
        private readonly Dictionary<RectTransform, float> pulses = new();
        private readonly List<Store> stores = new();
        private App app;
        private RectTransform root, dusk, handle, corner;
        private Text who, home, xp, playerLevel, citizens, guide, link, guideGoText, shield, medals, warText, victoryText, envoyText;
        /// <summary>The dots on the buttons.</summary>
        private Text questsNews, eventsNews, asksNews, messagesNews, seasonNews, strikesNews, reportsNews, growthNews, nationNews, bagNews, studyNews, buildNews, armyNews, warNews, gloryNews, victoryNews, envoyNews;
        private Key guideGo, tasks, events, membership, season, strikes, reports, treaty, ranks, war, glory, victory, envoy, growth, nation, study, bag, army;
        private GameObject guidePanel, linkPanel;
        private RectTransform xpFill, star, signs;
        /// <summary>The town's XP when it was last shown, -1 for never.</summary>
        private int shownXp = -1;
        private string shownLooks = "";
        private float nextLook;
        /// <summary>The screen for which the signs and the row below were laid.</summary>
        private Vector2 laidFor;
        /// <summary>The row below offers something else than it did when it was laid.</summary>
        private bool stale;
        /// <summary>What changes by itself on the buttons of the row below.</summary>
        private readonly List<Action> live = new();

        private GameClient Client => app.Client;

        public static TownHud Make(App app)
        {
            RectTransform canvas = Kit.Canvas("Town HUD", 10, true);
            TownHud h = canvas.gameObject.AddComponent<TownHud>();
            h.app = app;
            // it gets darker towards the upper edge, where numbers and names lie on the town
            h.dusk = Kit.Part(canvas, "soft").rectTransform;
            (h.dusk.anchorMin, h.dusk.offsetMin, h.dusk.offsetMax) = (new Vector2(0, 1), new Vector2(-40, -76 - Kit.Notch), new Vector2(40, 60));
            h.root = Kit.SafeArea(canvas);
            h.Lay();
            app.Town.Handled += h.RefreshHandle;
            return h;
        }

        public void Show(bool on)
        {
            root.gameObject.SetActive(on);
            dusk.gameObject.SetActive(on);
        }

        private void Lay()
        {
            RectTransform row = Kit.Pin(Kit.Row(root, 4, TextAnchor.UpperLeft), 0, 1, Edge, -5, 660, 58);
            foreach (string id in new[] { "gold", "food", "oil", Goods.CROWNS })
            {
                Store s = new() { stock = Stock.Make(row, id) };
                if (s.stock.fill != null) s.most = Kit.Pin(Kit.OneLine(Kit.Over(s.stock.cell, "", 13, TextAnchor.UpperLeft, Kit.Dim)), 0, 1, 45, -39, 92, 18);
                stores.Add(s);
            }
            citizens = Counted(row, "sign/folk", 104).amount;

            Image me = Kit.Pin(Kit.Panel(root, Color.clear), 1, 1, -Edge, -4, 250, 66);
            me.name = "Button profile";
            Button mine = me.gameObject.AddComponent<Button>();
            mine.transition = Selectable.Transition.None;
            mine.onClick.AddListener(() => app.Profile.Mine());
            who = Kit.Pin(Kit.OneLine(Kit.Over(me.transform, "", 21, TextAnchor.UpperRight)), 1, 1, 0, 0, 250, 27);
            who.fontStyle = FontStyle.Bold;
            Image track = Kit.Pin(Kit.Track(me.transform), 1, 1, -34, -25, 160, 22);
            xpFill = Kit.Meter(track.transform, Learned);
            xp = Kit.Fill(Kit.Label(track.transform, "", 13, TextAnchor.MiddleCenter).rectTransform, 4, 5, 4, 2).GetComponent<Text>();
            Kit.Rim(xp);
            home = Kit.Pin(Kit.OneLine(Kit.Over(me.transform, "", 15, TextAnchor.UpperRight, Kit.Dim)), 1, 1, -40, -45, 210, 20);
            star = Kit.Pin(Kit.Whole(me.transform, Icons.Of("sign/xp")), 1, 1, 6, -20, 48, 48);
            playerLevel = Kit.Fill(Kit.Over(star, "", 17, TextAnchor.MiddleCenter).rectTransform, 0, 0, 0, 3).GetComponent<Text>();
            playerLevel.fontStyle = FontStyle.Bold;

            // on the left what has come in, on the right what the town has grown into
            RectTransform left = signs = Kit.Pin(Kit.Column(root, 0), 0, 1, Edge, -SignsAt, Disc, 530), right = Kit.Pin(Kit.Column(root, 0, TextAnchor.UpperRight), 1, 1, -Edge, -78, Disc, 510);
            tasks = Small(left, "sign/star", "sign/quests", () => app.Quests.Open());
            questsNews = Kit.Badge(tasks.transform, "");
            events = Small(left, "sign/event", "sign/event", () => app.Events.Open());
            eventsNews = Kit.Badge(events.transform, "");
            membership = Flap(left, "alliance", "sign/allies", () => app.Alliance.Open(), false);
            asksNews = Kit.Badge(membership.transform, "");
            messagesNews = Kit.Badge(membership.transform, "", "badge-good", 1, 0); // in another colour: what others say is no work
            season = Small(left, "sign/season", "sign/season", () => app.Events.OpenSeason());
            seasonNews = Kit.Badge(season.transform, "");
            strikes = Small(left, "sign/strike", "sign/strike-chest", () => app.Strikes.Open());
            strikesNews = Kit.Badge(strikes.transform, "");
            reports = Small(left, "sign/scroll", "sign/scroll", () => app.Reports.Open());
            reportsNews = Kit.Badge(reports.transform, "!");
            treaty = Small(left, "treaty", "sign/peace", () => app.Haste.Treaty(), " ");
            shield = treaty.GetComponentInChildren<Text>();

            growth = Small(right, "growth", "sign/f-sillagoldcrown", () => app.Growth.Overview());
            growthNews = Kit.Badge(growth.transform, "", "badge", 0);
            Flap(right, Texts.Get("settings.short"), "sign/gears", app.Settings.Open, true);
            nation = Small(right, "nation", "sign/flag", () => app.Nation.Show());
            nationNews = Kit.Badge(nation.transform, "!", "badge", 0);
            study = Small(right, "study", "sign/anvil", () => app.TownWindows.Study());
            studyNews = Kit.Badge(study.transform, "!", "badge", 0);
            bag = Small(right, "sign/bag", "sign/chest", () => app.Trade.Bag());
            bagNews = Kit.Badge(bag.transform, "", "badge", 0);

            Big(0, Texts.Get("raid"), "sign/strike", app.FindRaid);
            corner = Kit.Pin(Kit.Row(root, Gap, TextAnchor.LowerLeft), 0, 0, Edge + Large + Gap, 8, 4 * (Disc + Gap), Disc * Kit.Tall);
            ranks = Small(corner, "sign/laurel", "sign/laurel", () => app.BattleWindows.Ranking(), " ");
            medals = ranks.GetComponentInChildren<Text>();
            Small(corner, Texts.Get("campaign"), "sign/flag", () => app.BattleWindows.Campaign(), Texts.Get("campaign"));
            victory = Small(corner, "victory", "sign/laurel", () => app.BattleWindows.Victory(), " ");
            victoryText = victory.GetComponentInChildren<Text>();
            victoryNews = Kit.Badge(victory.transform, "!");
            envoy = Small(corner, "envoy", "sign/envoy-1", ShowEnvoy, " ");
            envoyText = envoy.GetComponentInChildren<Text>();
            envoyNews = Kit.Badge(envoy.transform, "!");
            war = Kit.Pin(Small(root, "war", "sign/visit", () => app.Alliance.Together("war"), Texts.Get("membership.tab.war")), 0, 0, Edge + Large + Gap, 90, Disc, Disc * Kit.Tall);
            warText = war.GetComponentInChildren<Text>();
            warNews = Kit.Badge(war.transform, "");
            glory = Kit.Pin(Small(root, "glory", "sign/glory", () => app.Alliance.Together("glory"), Texts.Get("membership.tab.glory")), 0, 0, Edge + Large + Disc + 2 * Gap, 90, Disc, Disc * Kit.Tall);
            gloryNews = Kit.Badge(glory.transform, "");

            buildNews = Kit.Badge(Big(1, Texts.Get("build"), "sign/build", () => app.TownWindows.Build()).transform, "", "badge", 0, 0.62f);
            army = Kit.Pin(Small(root, Texts.Get("army"), "unit/soldier", () => app.TownWindows.Army(), Texts.Get("army")), 1, 0, -Edge - Large - Gap, 8, Disc, Disc * Kit.Tall);
            armyNews = Kit.Badge(army.transform, "!", "badge", 0);
            Kit.Pin(Kit.Round(root, "advisor", () => app.Advisor.Open(), Icons.Of("sign/list"), 48), 1, 0, -Edge - Large - Disc - 2 * Gap, 8, 48, 48 * Kit.Tall);

            // the woman who shows a new player the way
            RectTransform tells = Kit.Pin(Kit.Box(root, "Guide"), 0, 1, Edge + Disc + 6, -66, 430, 92);
            guidePanel = tells.gameObject;
            Image bubble = Kit.Part(tells, "bubble", true);
            Kit.Fill(bubble.rectTransform, 44, 0, 0, 0);
            guide = Kit.Label(tells, "", 17, TextAnchor.MiddleLeft, Kit.Brown);
            Kit.Fill(guide.rectTransform, 96, 10, 116, 8);
            guideGo = Kit.Pin(Kit.Button(tells, " ", GuidePressed, Kit.Go, null, 18), 1, 0.5f, -14, 1, 100, 62);
            guideGoText = guideGo.GetComponentInChildren<Text>();
            Kit.Pin(Kit.Whole(tells, Icons.Part("guide")), 0, 0.5f, 0, 0, 66, 92);

            Image waits = Kit.Pin(Kit.Panel(root, new Color(0.05f, 0.06f, 0.14f, 0.8f), false), 0.5f, 1, 0, -166, 400, 40);
            linkPanel = waits.gameObject;
            link = Kit.Label(waits.transform, "", 17, TextAnchor.MiddleCenter);

            handle = Kit.Pin(Kit.Box(root, "Chosen"), 0.5f, 0, 0, 0, 700, 100);
        }

        /// <summary>A picture and a number at the upper edge.</summary>
        private static (RectTransform cell, RectTransform picture, Text amount) Counted(RectTransform row, string role, float wide)
        {
            RectTransform cell = Kit.Size(Kit.Box(row, "Counter"), wide, 58), picture = Kit.Pin(Kit.Whole(cell, Icons.Of(role)), 0, 1, 0, 0, 42, 42);
            return (cell, picture, Kit.Pin(Kit.OneLine(Kit.Over(cell, "", 21, TextAnchor.MiddleLeft)), 0, 1, 45, -2, wide - 45, 27));
        }

        /// <summary>A small round button. words stand on its lower edge.</summary>
        private static Key Small(RectTransform side, string name, string role, Action open, string words = null) => Kit.Round(side, name, open, Icons.Of(role), Disc, words);

        /// <summary>One of the two large buttons, in the laurel that lies in the lower corners.</summary>
        private Key Big(int side, string name, string role, Action open)
        {
            RectTransform laurel = Kit.Pin(Kit.Part(root, "laurel"), 0, 0, 0, 0, 181, 72).rectTransform;
            if (side == 1)
            {
                laurel.anchorMin = laurel.anchorMax = new Vector2(1, 0);
                laurel.localScale = new Vector3(-1, 1, 1);
            }
            return Kit.Pin(Kit.Round(root, name, open, Icons.Of(role), Large, name.ToUpper(), 21, over: Edge / 2), side, 0, side == 0 ? Edge : -Edge, 12, Large, Large * Kit.Tall);
        }

        /// <summary>A button at the edge of the screen, like the flap of a pocket.</summary>
        private static Key Flap(RectTransform side, string name, string role, Action open, bool right)
        {
            const float Wide = 46, High = 106;
            RectTransform place = Kit.Size(Kit.Box(side, "Flap"), Disc, High + 4);
            Key k = Kit.Pin(Kit.Sign(place, name, open, Kit.Flap), 0.5f, 0.5f, 0, 0, Wide, High);
            RectTransform r = (RectTransform)k.transform, picture = Kit.Pin(Kit.Whole(k.Face, Icons.Of(role)), 0.5f, 0.5f, -2, 0, 34, 34);
            r.anchorMin = r.anchorMax = new Vector2(right ? 1 : 0, 0.5f);
            r.anchoredPosition = new Vector2((right ? 1 : -1) * (Edge - Wide / 2), 0);
            if (!right) return k;
            r.localScale = picture.localScale = new Vector3(-1, 1, 1); // the picture itself is not turned round
            return k;
        }

        /// <summary>Opens the chest that lies in the town, or says how long it takes until the next one comes.</summary>
        private void ShowEnvoy()
        {
            Village v = Client.Shown;
            Village.Thing drop = v.things.Find(t => t.brings.Length > 0);
            if (drop != null) app.Town.OpenChest(drop.id);
            else if (v.envoyAt > 0) app.Overlay.Notice(Texts.Get("envoy.next", Texts.Time(v.envoyAt - Client.Now)));
        }

        /// <summary>While somebody is on his way with a chest, or has left one.</summary>
        private void RefreshEnvoy()
        {
            Village v = Client.Shown;
            bool lies = v.things.Exists(t => t.brings.Length > 0), there = lies || v.envoyAt > 0;
            if (envoy.gameObject.activeSelf != there) envoy.gameObject.SetActive(there);
            if (!there) return;
            Kit.Tell(envoyNews, lies ? 1 : 0, "!");
            envoyText.text = lies ? Texts.Get("envoy.here") : Texts.Time(Math.Max(0, v.envoyAt - Client.Now));
        }

        private void GuidePressed()
        {
            Content.QuestDef g = app.Quests.Guide();
            if (g == null) return;
            if (app.Quests.Reached(g)) app.Quests.Claim(g);
            else app.Quests.ShowWay(g);
        }

        // ---------------------------------------------------------------- refreshing

        public void Refresh()
        {
            Village v = Client.Shown;
            int era = Client.Rules.Era(v);
            Content.NationDef of = Client.Content.Nation(v.nation);
            nation.gameObject.SetActive(app.Nation.Open);
            Kit.Tell(nationNews, of == null ? 1 : 0, "!");
            string looks = v.nation + v.UnitLevel("soldier") + "," + (of == null ? 0 : v.UnitLevel(of.special.replaces));
            if (shownLooks != looks)
            {
                shownLooks = looks;
                Kit.Show(army.GetComponentInChildren<RawImage>(), Nations.UnitPicture(v.nation, "soldier", v.UnitLevel("soldier")));
                if (of != null) Kit.Show(nation.GetComponentInChildren<RawImage>(), Nations.UnitPicture(of.id, of.special.replaces, v.UnitLevel(of.special.replaces)));
            }
            who.text = Client.Name;
            home.text = (of == null ? "" : of.name + " - ") + Texts.Age(Client.Content, era);
            Kit.Show(ranks.GetComponentInChildren<RawImage>(), Icons.Of(Client.Placed ? "sign/league-" + Client.Content.League(Client.Rating).id : "sign/laurel"));
            medals.text = Texts.Number(Client.Rating);
            citizens.text = Math.Max(0, Client.Rules.Citizens(v) - Client.Rules.BusyCitizens(v)) + "/" + Client.Rules.Citizens(v); // a house that is gone can leave more at work than there are
            ShowXp(v);
            foreach (Store store in stores)
            {
                Stock s = store.stock;
                long room = Client.Rules.Storage(v, s.id), has = v.Amount(s.id);
                bool kept = s.fill != null;
                s.cell.gameObject.SetActive(room > 0 || has > 0 || !kept);
                s.amount.text = Texts.Number(has);
                s.amount.color = kept && has >= room ? Kit.Gold : Kit.Ink;
                if (kept)
                {
                    Kit.Share(s.fill, room == 0 ? 0 : has / (float)room);
                    store.most.text = Texts.Get("store.most", Texts.Short(room));
                }
                if (s.shown >= 0 && has > s.shown)
                {
                    Pulse(s.picture);
                    if (!kept) App.Sound.Play("gem");
                }
                s.shown = has;
            }
            Content.QuestDef g = app.Quests.Guide();
            guidePanel.SetActive(g != null);
            if (g != null)
            {
                bool reached = app.Quests.Reached(g);
                guide.text = QuestWindows.Text(g) + "  " + app.Quests.Progress(g);
                guideGoText.text = Texts.Get(reached ? "claim" : "show");
                guideGoText.fontSize = 18;
                Kit.Suit(guideGo, 100, 62);
                guideGo.name = "Button " + guideGoText.text;
                guideGo.Skin = reached ? Kit.Go : Kit.Plain;
            }
            Kit.Tell(questsNews, app.Quests.Waiting());
            if (app.Quests.Guide() != null) Kit.Tell(questsNews, 1, "!"); // until the first steps are done there is always something
            // kinds of buildings that this age has brought, and that the town does not have yet
            Kit.Tell(buildNews, Client.Content.buildings.Count(app.TownWindows.Fresh));
            Kit.Tell(reportsNews, Client.NewRaids + Client.Letters + Client.Recruits, "!");
            growth.gameObject.SetActive(app.Growth.Begun);
            Kit.Tell(growthNews, app.Growth.Waiting());
            RefreshAlliance(era);
            events.gameObject.SetActive(Client.Events.Count > 0);
            Kit.Tell(eventsNews, Client.Events.Sum(e => e.ready));
            season.gameObject.SetActive(Client.Season != null);
            Kit.Tell(seasonNews, Client.Season?.ready ?? 0);
            RefreshVictory();
            RefreshEnvoy();
            // what a town of the first ages has no use for is not there yet
            tasks.gameObject.SetActive(era >= 2);
            reports.gameObject.SetActive(era >= 2);
            ranks.gameObject.SetActive(era >= Client.Content.rules.raid.era);
            treaty.gameObject.SetActive(era >= Client.Content.rules.raid.era);
            strikes.gameObject.SetActive(app.Strikes.Begun);
            Kit.Tell(strikesNews, app.Strikes.Waiting());
            bool free = Client.Rules.eventBuildings.Standing(v) == null; // what an event has brought can be put up
            Kit.Tell(bagNews, Client.Content.items.Sum(i => i.chest.Count > 0 || free && i.builds.Length > 0 ? v.bag.Or(i.id, 0) : 0));
            bag.gameObject.SetActive(era >= 3 || v.bag.Count > 0);
            study.gameObject.SetActive(Client.Rules.ResearchLevel(v, VillageRules.BLACKSMITH) > 0);
            Kit.Tell(studyNews, Client.Rules.Studied(v, Client.Now) ? 1 : 0, "!");
            Kit.Tell(armyNews, app.Haste.Fallen ? 1 : 0, "!");
            laidFor = root.rect.size;
            Shrink();
            RefreshHandle();
            Look();
        }

        /// <summary>However many signs there are on the left, the last one still ends above the large button, with the words on its edge.</summary>
        private void Shrink()
        {
            float high = 0, room = root.rect.height - SignsAt - 12 - Large * Kit.Tall - 12;
            foreach (Transform sign in signs)
                if (sign.gameObject.activeSelf) high += sign.GetComponent<LayoutElement>().preferredHeight;
            if (room > 0) signs.localScale = Vector3.one * Mathf.Min(1, room / Mathf.Max(1, high));
        }

        /// <summary>The alliance has its flap. There are buttons for the World War and the Tournament of Glory as well, also for whoever is in no alliance. In a war its button shows the score.</summary>
        private void RefreshAlliance(int era)
        {
            foreach (GameObject o in new[] { membership.transform.parent.gameObject, war.gameObject, glory.gameObject }) o.SetActive(era >= Client.Content.alliances.era);
            Membership p = Client.Membership;
            bool fight = p != null && p.war == "battle" && p.attacksLeft > 0, at = p != null && p.war.Length > 0;
            Kit.Tell(asksNews, p == null ? 0 : app.Alliance.Waiting(p));
            Kit.Tell(messagesNews, Client.Unread);
            Kit.Tell(gloryNews, p == null ? 0 : p.stars);
            WarSign sign = Client.War;
            warText.text = !at ? Texts.Get("membership.tab.war") : sign != null && sign.state is "battle" or "tally" ? sign.stars + " : " + sign.theirs : Texts.Get("war.short." + p.war);
            Kit.Tell(warNews, fight ? p.attacksLeft : 0);
        }

        /// <summary>The player level in the star, and beside it the XP on the way to the next one.</summary>
        private void ShowXp(Village v)
        {
            int has = Client.Rules.Xp(v), level = Client.Rules.PlayerLevel(v), from = Client.Rules.XpFor(level), step = Client.Rules.XpFor(level + 1) - from;
            playerLevel.text = level.ToString();
            xp.text = Texts.Number(has - from) + " / " + Texts.Number(step);
            Kit.Share(xpFill, (has - from) / (float)step);
            if (shownXp >= 0 && has > shownXp) Pulse(star);
            shownXp = has;
        }

        /// <summary>The Victory Chest is there as long as stars count for it.</summary>
        private void RefreshVictory()
        {
            Village v = Client.Shown;
            int most = Client.Rules.daily.VictoryStars(v);
            bool there = Client.Rules.daily.HasVictoryChest(v) && v.victoryAt <= Client.Now, full = v.victoryStars >= most;
            if (victory.gameObject.activeSelf != there) victory.gameObject.SetActive(there);
            if (!there) return;
            victoryText.text = full ? Texts.Get("victory.open") : v.victoryStars + " / " + most;
            Kit.Tell(victoryNews, full ? 1 : 0, "!");
        }

        private void Pulse(RectTransform picture) => pulses[picture] = Pulses;

        private void Update()
        {
            if (Client?.Shown != null && Time.unscaledTime >= nextLook) Look();
            if (pulses.Count == 0) return;
            foreach (RectTransform p in pulses.Keys.ToList())
            {
                float left = Mathf.Max(0, pulses[p] - Time.unscaledDeltaTime);
                p.localScale = Vector3.one * (1 + Mathf.Sin(left / Pulses * Mathf.PI) * 0.35f);
                if (left > 0) pulses[p] = left;
                else pulses.Remove(p);
            }
        }

        private void Look()
        {
            nextLook = Time.unscaledTime + 0.5f;
            long left = Client.ShieldUntil - Client.Now;
            shield.text = left > 0 ? Texts.Time(left) : "";
            RefreshVictory();
            RefreshEnvoy();
            bool waiting = Client.OutFor >= App.QuietMs;
            if (linkPanel.activeSelf != waiting) linkPanel.SetActive(waiting);
            if (waiting) link.text = Texts.Get("link.waiting");
            foreach (Action refresh in live) refresh();
            if (root.rect.size != laidFor) // a phone was folded or unfolded
            {
                laidFor = root.rect.size;
                dusk.offsetMin = new Vector2(-40, -76 - Kit.Notch);
                Shrink();
                stale = true;
            }
            if (!stale) return;
            stale = false;
            RefreshHandle();
        }

        // ---------------------------------------------------------------- the row for what is chosen

        /// <summary>A round button of the row, the room it has there, and how high the row is with the line of prices below it.</summary>
        private const float Wide = 78, Most = 96, Least = 74, RowHigh = 120;

        /// <summary>What can be done with the chosen building, piece of land or thing on it, or with the building in hand.</summary>
        private void RefreshHandle()
        {
            if (Client?.Shown == null) return;
            for (int i = handle.childCount - 1; i >= 0; i--)
            {
                GameObject old = handle.GetChild(i).gameObject;
                old.transform.SetParent(null, false);
                Destroy(old);
            }
            live.Clear();
            Content.BuildingDef placing = app.Town.Placing;
            Village.Building b = app.Town.SelectedBuilding;
            Village.Thing t = app.Town.SelectedThing;
            if (placing == null && b == null && t == null && app.Town.Plot < 0) return;
            RectTransform row = Kit.Row(handle, 0, TextAnchor.UpperCenter);
            Text name = Kit.Over(handle, "", 24, TextAnchor.LowerCenter);
            name.fontStyle = FontStyle.Bold;
            string more = "";
            Func<string> running = null;
            if (app.Town.Plot >= 0) LandHandle(name, row, app.Town.Plot);
            else if (t != null) more = ThingHandle(name, row, t);
            else if (placing != null) PlaceHandle(name, row, placing);
            else if (Client.Content.EventBuilding(b.type) != null) more = (running = GivenHandle(name, row, b))();
            else
            {
                BuildingHandle(name, row, b);
                running = Gifted(row, b) ?? Truce(row, b) ?? Growing(b);
                more = running?.Invoke() ?? "";
            }
            Village.Building next = placing == null && b != null ? app.Town.After(b) : null;
            if (next != null) Way(row, "building.after", () => app.Town.GoTo(next));

            // between the two corners if there is room, and over them if there is not
            int beside = Enumerable.Range(0, corner.childCount).Count(i => corner.GetChild(i).gameObject.activeSelf);
            float across = root.rect.width - 2 * (Edge + Large + Mathf.Max(beside * (Disc + Gap), Disc + 48 + 3 * Gap)) - 16, all = root.rect.width - 2 * (Edge + Disc) - 16;
            // Several pieces of wall have one way more than a single one. Its row is laid out as if that were there already: whoever taps "more" again and again must find it where it was.
            bool several = placing == null && b != null && app.Town.Together.Count > 1, single = !several && placing == null && b != null && app.Town.CanTakeMore;
            int ways = row.childCount, places = ways + (single ? 1 : 0);
            bool over = places * Least > across;
            float room = over ? all : across, longest = 0;
            foreach (Transform way in row) longest = Mathf.Max(longest, Price(way)?.rect.width + 12 ?? 0);
            float each = Mathf.Clamp(room / Mathf.Max(1, places), Least, Mathf.Max(Most, longest)), broad = Mathf.Max(ways * each, 560), y = over ? Large * Kit.Tall + 14 : ways == 0 && broad > across ? Disc * Kit.Tall + 8 : 4;
            foreach (Transform way in row)
            {
                way.GetComponent<LayoutElement>().minWidth = way.GetComponent<LayoutElement>().preferredWidth = each;
                if (Price(way) is { } price) price.localScale = Vector3.one * Mathf.Min(1, (each - 8) / price.rect.width); // two prices side by side must not run into each other
            }
            float aside = several || single ? Mathf.Clamp((room - places * each) / 2, 0, each / 2) - (single ? each / 2 : 0) : 0;
            Kit.Pin(row, 0.5f, 0, aside, y, ways * each, RowHigh);
            row.gameObject.AddComponent<Image>().color = Color.clear; // a tap between two buttons is not meant for the town behind them
            y += ways == 0 ? 8 : RowHigh + 6;
            if (more.Length > 0)
            {
                Image plate = Kit.Panel(handle, new Color(0.05f, 0.06f, 0.14f, 0.75f), false);
                Text lines = Kit.Label(plate.transform, more, 16, TextAnchor.MiddleCenter);
                Kit.Fill(lines.rectTransform, 14, 5, 14, 5);
                float high = Kit.High(lines, broad - 28) + 14;
                Kit.Pin(plate, 0.5f, 0, 0, y, broad, high);
                if (running != null) live.Add(() => lines.text = running());
                y += high + 2;
            }
            Kit.Pin(name, 0.5f, 0, 0, y, broad + 100, Kit.High(name, broad + 100) + 4);
        }

        /// <summary>One way on: a round button with a picture, what it is called on its lower edge, and below that what it costs, red where there is too little.</summary>
        private Key Way(RectTransform row, string key, Action open, Bag price = null, int workers = 0, string picture = null)
        {
            RectTransform cell = Kit.Size(Kit.Box(row, "Way"), Most, RowHigh);
            Key b = Kit.Round(cell, Texts.Get(key), open, Icons.Of("sign/" + (picture ?? (Pictured.TryGetValue(key, out string p) ? p : key))), Wide, Texts.Get(key), 16);
            Kit.Pin(b, 0.5f, 1, 0, 0, Wide, Wide * Kit.Tall);
            Village v = Client.Shown;
            List<(Pic look, long n, bool enough)> parts = Loot.Of(Client.Content, price).Select(x => (Loot.Picture(Client.Content, x.id), x.n, v.Amount(x.id) >= x.n)).ToList();
            if (workers > 0) parts.Add((Icons.Of("sign/citizen"), workers, Client.Rules.Citizens(v) - Client.Rules.BusyCitizens(v) >= workers));
            if (parts.Count > 0) Below(cell, parts);
            return b;
        }

        /// <summary>The line of prices in a cell of the row, null if it has none.</summary>
        private static RectTransform Price(Transform way) => way.Find("Price") as RectTransform;

        /// <summary>The line of prices below a button.</summary>
        private static Text Below(RectTransform cell, List<(Pic look, long n, bool enough)> parts)
        {
            RectTransform line = Kit.Row(cell, 2, TextAnchor.MiddleCenter);
            line.name = "Price";
            Text number = null;
            float wide = 0;
            foreach ((Pic look, long n, bool enough) in parts)
            {
                number = Kit.Over(line, parts.Count == 1 ? Texts.Number(n) : Texts.Short(n), 17, TextAnchor.MiddleRight, enough ? Kit.Ink : Kit.Bad);
                number.horizontalOverflow = HorizontalWrapMode.Overflow;
                Kit.Size(Kit.Whole(line, look), 21, 21);
                wide += number.preferredWidth + 30;
            }
            Kit.Pin(line, 0.5f, 1, 0, -Wide * Kit.Tall - 11, wide, 22);
            return number;
        }

        private void LandHandle(Text name, RectTransform row, int plot)
        {
            Village v = Client.Shown;
            if (Client.Rules.ClearingAt(v, plot) != null)
            {
                name.text = Texts.Get("land.busy");
                Hurry(row, Haste.CLEARING, plot);
                Way(row, "cancel", () => app.TownWindows.Stop(Texts.Get("land.clear"), new PlayerAction { type = "cancelLand", x = plot }));
                return;
            }
            Bag price = Client.Rules.LandPrice(v);
            if (price == null || !Client.Rules.CanClear(v, plot))
            {
                name.text = Texts.Get(Client.Content.rules.closedLand.Contains(plot) ? "land.closed" : price == null ? "land.era" : "land.far");
                return;
            }
            name.text = Texts.Get("takes", Texts.Time(Client.Rules.LandMs(v))) + "   " + Texts.Get("xp.gain", Texts.Number(Client.Content.rules.landXp[Client.Rules.LandAdded(v) + v.clearings.Count]));
            Way(row, "land.clear", () => app.Try(new PlayerAction { type = "land", x = plot }, () => App.Sound.Play("chop")), price, Client.Rules.land.Clearers(v));
        }

        /// <summary>What it is, what it brings, and what it takes. Returns the lines below its name.</summary>
        private string ThingHandle(Text name, RectTransform row, Village.Thing t)
        {
            Village v = Client.Shown;
            Content c = Client.Content;
            Content.ThingDef d = c.Thing(t.kind);
            int id = t.id;
            name.text = d.name + (d.uses > 1 ? "   " + t.left + " / " + d.uses : "");
            Bag brings = Client.Rules.land.Brings(v, d, Client.Rules.land.Nth(v, d), t.left <= 1);
            if (d.goods > 0) brings[Loot.Goods] = d.goods;
            string gives = d.armies > 0 ? Texts.Get("thing.armies", d.armies) : "+" + Texts.Amounts(c, brings);
            if (t.errand != null)
            {
                Away(row, d, id);
                return d.info + "\n" + Texts.Get("thing.busy");
            }
            string way = Land.Hunted(d) ? Land.GAME : Land.Cleared(d) ? "clear" : d.group is "camps" or "drops" ? d.group : "finds";
            Way(row, "work." + way, () => app.Town.Country.Work(id), Client.Rules.land.Price(v, d), d.workers);
            return d.info + "\n" + gives + "     " + Texts.Get("takes", Texts.Time(Client.Rules.land.ErrandMs(v, d)));
        }

        /// <summary>The building of an event: what it is for. Returns the lines that say when there is something to fetch and how long it stays.</summary>
        private Func<string> GivenHandle(Text name, RectTransform row, Village.Building b)
        {
            Content.BuildingDef def = Client.Content.Building(b.type);
            int id = b.id;
            long ready = Client.Rules.eventBuildings.ReadyAt(b);
            bool waits = ready <= Client.Now;
            name.text = def.name;
            if (waits) Way(row, "claim", () => app.Town.Fetch(id), null, 0, Loot.Given(Client.Content, Client.Rules.Era(Client.Shown), b.type));
            else if (Client.Rules.eventBuildings.Hurries(b)) Hurry(row, Haste.SENDING, id);
            Way(row, "yard.raze", () => app.Windows.Ask(def.name, Texts.Get("given.raze.sure"), Texts.Get("yard.raze"),
                () => app.Try(new PlayerAction { type = "raze", building = id }, () => App.Sound.Play("place"))));
            return () =>
            {
                stale |= !waits && ready <= Client.Now;
                return def.info + "\n" + (ready <= Client.Now ? Texts.Get("given.ready") : Texts.Get("given.next", Texts.Time(ready - Client.Now))) + "     " + Texts.Get("given.stays", Texts.Time(b.until - Client.Now));
            };
        }

        private void PlaceHandle(Text name, RectTransform row, Content.BuildingDef placing)
        {
            Village v = Client.Shown;
            int owned = v.buildings.Count(b => b.type == placing.id);
            bool chain = placing.Is(Land.ROAD) || placing.Is("wall");
            name.text = chain ? placing.name + "   " + owned + " / " + Client.Rules.Allowed(v, placing) : Texts.Get("place.where", placing.name);
            Way(row, "place.here", app.Town.ConfirmPlacing, Client.Rules.land.PlacePrice(v, placing), Client.Rules.Workers(v, placing, 1));
            if (placing.turns) Way(row, "rotate", app.Town.Rotate);
            Way(row, chain ? "place.done" : "place.stop", app.Town.DropCarry);
        }

        /// <summary>What Crowns can do for work that is under way. The last minutes are free.</summary>
        private void Hurry(RectTransform row, string what, int building)
        {
            RectTransform cell = (RectTransform)Way(row, app.Haste.Word(what, building), () => app.Haste.Finish(what, building)).transform.parent;
            Text price = Below(cell, new() { (Icons.Of("sign/" + Goods.CROWNS), app.Haste.Price(what, building), true) });
            RectTransform line = (RectTransform)price.transform.parent;
            GameObject crown = price.transform.parent.GetChild(1).gameObject;
            live.Add(() =>
            {
                long n = app.Haste.Price(what, building);
                string says = n == 0 ? Texts.Get("free") : Texts.Number(n);
                if (crown.activeSelf != n > 0) crown.SetActive(n > 0);
                if (price.text == says) return;
                price.text = says;
                line.sizeDelta = new Vector2(price.preferredWidth + (n > 0 ? 30 : 0), line.sizeDelta.y); // stays centred below its button
            });
        }

        /// <summary>Somebody is out there: Crowns bring them home at once, or they are called back. A hunter does not turn round.</summary>
        private void Away(RectTransform row, Content.ThingDef d, int id)
        {
            Hurry(row, Haste.ERRAND, id);
            if (!Land.Hunted(d)) Way(row, "cancel", () => app.TownWindows.Stop(d.name, new PlayerAction { type = "cancelWork", building = id },
                () => Client.Rules.land.Errand(Client.Shown, id) == null ? null : Texts.Get(Land.Cleared(d) ? "work.cancel.half" : "work.cancel"), "work.cancel.yes"));
        }

        /// <summary>What a wonder gives every day: a button when it is ready, and else how long it takes. Null if this one gives nothing.</summary>
        private Func<string> Gifted(RectTransform row, Village.Building b)
        {
            Content.BuildingDef def = Client.Content.Building(b.type);
            if (!Client.Rules.wonders.Gives(def) || !Client.Rules.wonders.Stands(Client.Shown, b) || b.job != null) return null;
            int id = b.id;
            long ready = Client.Rules.wonders.ReadyAt(Client.Shown, b);
            bool waits = ready <= Client.Now;
            if (waits) Way(row, "claim", () => app.Town.Unwrap(id), null, 0, Loot.Gift(def));
            return () =>
            {
                stale |= !waits && ready <= Client.Now;
                return ready <= Client.Now ? Texts.Get("given.ready") : Texts.Get("given.next", Texts.Time(ready - Client.Now));
            };
        }

        /// <summary>The Eiffel Tower starts a Peace Treaty: a button when it can, and else how long it takes until then. Null for every other building.</summary>
        private Func<string> Truce(RectTransform row, Village.Building b)
        {
            Content.BuildingDef def = Client.Content.Building(b.type);
            if (def.truceHours == 0 || !Client.Rules.wonders.Stands(Client.Shown, b)) return null;
            int id = b.id;
            long ready = Client.Rules.wonders.TreatyAt(Client.Shown, def);
            if (ready <= Client.Now)
            {
                Way(row, "treaty", () => app.Haste.Tower(id), null, 0, "peace");
                return null;
            }
            return () =>
            {
                stale |= ready <= Client.Now;
                return Texts.Get("given.next", Texts.Time(Math.Max(1000, ready - Client.Now)));
            };
        }

        /// <summary>When something can be collected here, for a tap brings nothing before that. Null if it is ready, or nothing grows here.</summary>
        private Func<string> Growing(Village.Building b)
        {
            Content.BuildingLevel level = Client.Content.Building(b.type).At(Math.Max(1, b.level));
            bool rests = Client.Content.Thing(b.type) != null;
            if (b.level == 0 || b.job != null || b.errand != null || level.produces.Length == 0 && !rests) return null;
            long Left() => rests ? Client.Rules.land.RipeAt(Client.Shown, b) - Client.Now : TownView.RipeIn(Client, b);
            if (Left() is <= 0 or long.MaxValue) return null;
            return () =>
            {
                long left = Left();
                stale |= left <= 0;
                return Texts.Get("given.next", Texts.Time(Math.Max(1000, left)));
            };
        }

        private void BuildingHandle(Text name, RectTransform row, Village.Building b)
        {
            if (WallHandle(name, row)) return;
            Village v = Client.Shown;
            Content.BuildingDef def = Client.Content.Building(b.type);
            int id = b.id;
            void Way(string key, Action open, string picture = null) => this.Way(row, key, open, null, 0, picture);
            void Remove(string sure) => Way("yard.raze", () =>
            {
                void Raze() => app.Try(new PlayerAction { type = "raze", building = id }, () => App.Sound.Play("place"));
                if (sure == null) Raze();
                else app.Windows.Ask(def.Called(b.level), Texts.Get(sure), Texts.Get("yard.raze"), Raze);
            });
            if (def.Is(Land.ROAD))
            {
                name.text = def.name + " (" + Texts.Get("level", v.paved) + ")";
                Way(v.paving == null && v.paved < def.levels.Count ? "upgrade" : "info", app.Depot.Roads);
                Way("roads.more", () => app.Town.BeginPlacing(Land.ROAD));
                Remove(null);
                return;
            }
            bool ruin = b.level == 0 && def.ruin;
            name.text = def.Called(b.level) + " (" + (b.level > 0 ? Texts.Get("level", b.level) : Texts.Get(!ruin ? "building.first" : b.job == null ? "building.ruin" : "building.repair")) + ")";
            if (b.job != null || b.level >= def.levels.Count) Way("info", () => app.TownWindows.Building(id));
            else
                foreach (Bag price in new[] { Client.Rules.BuildPrice(v, def, b.level + 1), Client.Rules.OtherPrice(v, def, b.level + 1) }.Where(p => p != null))
                    this.Way(row, ruin ? "repair" : "upgrade", () => app.TownWindows.Building(id), price, Client.Rules.Workers(v, def, b.level + 1));
            if (b.job != null)
            {
                Hurry(row, Haste.BUILDING, id);
                Way("cancel", () => app.TownWindows.Stop(def.Called(b.level), new PlayerAction { type = "cancel", building = id }));
            }
            if (def.turns) Way("rotate", app.Town.Rotate);
            if (app.Town.CanTakeMore) Way("building.more", () => app.Town.TakeMore(), "next");
            if (b.level == 0) return;
            if (def.Is(Land.YARD))
            {
                Content.ThingDef d = Client.Content.Thing(def.id);
                if (b.errand != null) Away(row, d, id);
                else if (Client.Rules.land.RipeAt(Client.Shown, b) <= Client.Now) Way("work.yard", () => app.Town.Gather(id), d.pays == "gold" ? "mine" : null);
                else Hurry(row, Haste.RIPENING, id);
                if (Client.Rules.Era(v) >= def.At(1).era) Remove("yard.raze.sure"); // or there would be none for a long time: what the first land holds can be built only much later
                return;
            }
            Content.BuildingLevel level = def.At(b.level);
            if (GrowthWindows.IsHouse(b.type)) Way("growth.enter." + b.type, () => app.Growth.House(b.type));
            if (DepotWindows.IsHouse(b.type)) Way("depot.enter." + b.type, () => app.Depot.House(b.type));
            if (level.ships > 0) Way("ship", () => app.Depot.Ship(id));
            if (level.facility.Length > 0) Way(b.type == Goods.STRONGHOLD ? "facility.stronghold" : level.facility == "mercenarycamp" ? "hire" : "train", () => app.TownWindows.Army(level.facility), level.facility == "waracademy" ? "tactics" : null);
            if (level.guests > 0) Way("membership", () => app.Alliance.Open());
            if (level.warLoot > 0 && v.warLoot.Count > 0) Way("warLoot.fetch", () => app.TownWindows.Fetch());
            if (Client.Content.units.Any(u => u.trainable && Client.Rules.TeacherOf(u) == b.type)) Way("study", () => app.TownWindows.Study());
            switch (b.type)
            {
                case Voyages.DOCK: Way("voyages", () => app.Trade.Dock()); break;
                case Goods.EMBASSY: Way("coalitions", () => app.Trade.Embassy()); break;
                case Laws.PARLIAMENT: Way("membership.tab.laws", () => app.Alliance.Open("laws")); break;
                case WarBase.POST: Way("plan.war", () => app.EditBase(true)); break;
            }
            if (def.category == "core") Way("plan.town", () => app.EditBase(false));
        }
    }
}
