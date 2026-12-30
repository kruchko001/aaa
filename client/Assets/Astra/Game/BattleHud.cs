using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The stars of a battle, each with the picture of what it was won with.</summary>
    internal static class Medals
    {
        /// <summary>One for every share that has to be destroyed, one for a quick victory, and one for the Town Center.</summary>
        public static List<(Pic picture, string name, bool won)> Of(Content content, BattleResult r) => Of(content, r.percent, r.quick, r.coreFelled);

        public static List<(Pic picture, string name, bool won)> Of(Content content, int percent, bool quick, bool coreFelled)
        {
            Content.RulesDef rules = content.rules;
            List<(Pic, string, bool)> all = rules.starShares.Select((share, i) =>
                (Icons.Of("sign/medal-" + Math.Min(i + 1, 3)), share == 100 ? Texts.Get("medal.all") : Texts.Get("medal.share", share), percent >= share)).ToList();
            if (rules.quickSeconds > 0) all.Add((Icons.Of("sign/medal-quick"), Texts.Get("medal.quick"), quick));
            all.Add((Icons.Of("sign/medal-core"), content.buildings.Find(b => b.category == "core").name, coreFelled));
            return all;
        }
    }

    /// <summary>What lies over the field: on the left what the player has and how the battle stands, on the right whose town it is, and below them everybody who can be sent.</summary>
    internal sealed partial class BattleScene
    {
        /// <summary>Something to give an order with: troops, all donated ones together, a detachment, a tactic, the drone, one of its directives, or a rally, for everybody or for the detachment with that number.</summary>
        private sealed class Slot
        {
            public string kind, shown, name;
            public int index, left = -1, wait = -1;
            public Key button;
            public Text count;
            public GameObject glow;
            /// <summary>A detachment that has been called: it comes out by itself. Planes that have flown home wait for the next call.</summary>
            public bool called;
            /// <summary>Lies on the card of a detachment that is out: now it calls them to a rally of their own.</summary>
            public GameObject calls;
        }

        /// <summary>How far everything stays away from the edge of the screen, how wide the column on the left is, and how large a star.</summary>
        private const float Edge = 12, Column = 178, Star = 46;
        /// <summary>A star that has just been won swells for so long.</summary>
        private const float Pop = 0.45f;
        private const string Golden = "#FFD133", Pale = "#D9B885";
        private readonly List<Slot> slots = new();
        /// <summary>What the player has, by the number of the resource.</summary>
        private readonly List<(int kind, Text amount, RectTransform fill)> own = new();
        /// <summary>What there is to take: food, gold and oil by their number, then trade goods.</summary>
        private readonly List<(int kind, long all, Text text)> stores = new();
        private readonly List<(Image plate, Text left)> tasks = new();
        private List<bool> won = new();
        private RawImage[] stars;
        private float[] wonAt;
        private RectTransform hud, side, cards;
        /// <summary>So much room there was from the left to the right when the cards were laid.</summary>
        private float laidFor;
        private Image gauge;
        private GameObject loot, open, shut, quick;
        private Text clock, percent, how;
        private Slot rally, chosen, before;
        private float slotWidth, slotHeight;

        private void Lay()
        {
            RectTransform canvas = Kit.Canvas("Battle HUD", 12, true);
            canvas.SetParent(transform, false);
            RectTransform dusk = Kit.Part(canvas, "dusk").rectTransform; // it gets darker towards the lower edge, where the sentence stands
            (dusk.anchorMax, dusk.offsetMax) = (new Vector2(1, 0), new Vector2(0, 116 + Kit.Below));
            hud = Kit.SafeArea(canvas);
            bool watching = phase == Phase.Replay;
            BattleRecord r = runner.battle.record;
            string name = offer?.opponent ?? replay.opponent;
            if (watching)
            {
                Whose(false, replay.attacker ?? "", r.attackerNation, 0);
                Whose(true, name, r.defenderNation, Age(r));
            }
            else
            {
                RectTransform row = Kit.Pin(Kit.Row(hud, 4, TextAnchor.UpperLeft), 0, 1, Edge - 4, -5, 420, 58);
                foreach (int k in Enumerable.Range(0, app.Client.Content.resources.Count).Where(k => app.Client.Rules.Storage(app.Client.Shown, Id(k)) > 0))
                {
                    TownHud.Stock s = TownHud.Stock.Make(row, Id(k));
                    own.Add((k, s.amount, s.fill));
                }
                Whose(true, name, r.defenderNation, Age(r));
            }
            LayLoot(r, watching);
            float low = watching ? 0 : LaySlots(r);
            stars = new RawImage[app.Client.Content.rules.MostStars()];
            wonAt = new float[stars.Length];
            RectTransform score = Kit.Pin(Kit.Box(hud, "Score"), watching ? 0.5f : 0, 0, watching ? 0 : Edge, low + 10, stars.Length * Star, 104);
            percent = Kit.Fill(Kit.Over(score, "", 52, watching ? TextAnchor.LowerCenter : TextAnchor.LowerLeft, Kit.Gold).rectTransform, watching ? -80 : 2, Star - 4, -80, 0).GetComponent<Text>();
            percent.fontStyle = FontStyle.Bold;
            percent.supportRichText = true;
            for (int i = 0; i < stars.Length; i++)
            {
                stars[i] = Kit.Pin(Kit.Picture(score, Icons.Of("sign/star-slot")), 0, 0, i * Star, 0, Star, Star);
                stars[i].rectTransform.pivot = new Vector2(0.5f, 0.5f);
                stars[i].rectTransform.anchoredPosition += new Vector2(Star, Star) / 2;
            }
            how = Kit.Pin(Kit.OneLine(Kit.Over(hud, "", 21, TextAnchor.MiddleCenter)), 0.5f, 0, 0, 6, 860, 28);
            how.fontStyle = FontStyle.BoldAndItalic;
            how.supportRichText = true;
            side = Kit.Pin(Kit.Column(hud, 2, TextAnchor.UpperCenter), watching ? 0.5f : 0, 1, watching ? 0 : Edge, watching ? -6 : -62, Column, 330);
            if (watching) LayControls();
            LaySide();
            if (slots.Count > 0) Choose(slots[0]);
            ShowScore();
        }

        private string Id(int kind) => app.Client.Content.resources[kind].id;

        /// <summary>The age of a town is the level of its center.</summary>
        private static int Age(BattleRecord r) => r.structures.Find(s => s.kind == "core")?.level ?? 0;

        // ---------------------------------------------------------------- on the right: the other town

        /// <summary>Who is on this side, with the nation and the age as far as they are known.</summary>
        private void Whose(bool right, string name, string nation, int era)
        {
            Content content = app.Client.Content;
            float at = right ? 1 : 0, toward = right ? -1 : 1;
            TextAnchor to = right ? TextAnchor.UpperRight : TextAnchor.UpperLeft;
            RectTransform cell = Kit.Pin(Kit.Box(hud, "Who"), at, 1, toward * Edge, -6, 420, 62);
            float beside = era > 0 ? toward * 52 : 0;
            if (era > 0) Kit.Fill(Kit.Over(Kit.Pin(Kit.Whole(cell, Icons.Of("sign/xp")), at, 1, 0, 0, 48, 48), era.ToString(), 20, TextAnchor.MiddleCenter).rectTransform, 0, 0, 0, 5).GetComponent<Text>().fontStyle = FontStyle.Bold;
            Kit.Pin(Kit.OneLine(Kit.Over(cell, name, 26, to)), at, 1, beside, 0, 366, 34).fontStyle = FontStyle.Bold;
            string from = content.Nation(nation)?.name ?? "";
            if (era > 0) from += (from.Length > 0 ? " - " : "") + Texts.Age(content, era);
            Kit.Pin(Kit.OneLine(Kit.Over(cell, from, 17, to, Kit.Dim)), at, 1, beside, -32, 366, 24).fontStyle = FontStyle.Italic;
        }

        /// <summary>What lies there and what a victory would add, beside a chest that opens and shuts the list. In a battle the rally and what the drone does lie below it.</summary>
        private void LayLoot(BattleRecord r, bool watching)
        {
            const float Wide = 172, Line = 32;
            Content content = app.Client.Content;
            long[] all = new long[4];
            foreach (BattleRecord.StructureStat s in r.structures)
            {
                for (int k = 0; k < 3; k++) all[k] += s.loot[k];
                all[3] += s.wares;
            }
            bool medals = offer != null && offer.medalsWon + offer.medalsLost > 0;
            int bonus = offer?.bonus == null ? 0 : (offer.bonus.Values.Count(n => n > 0) + 1) / 2, kinds = all.Count(n => n > 0); // the bonus stands in rows of two
            float high = 62 + Math.Max(1, kinds) * Line + (bonus > 0 ? 30 + bonus * 28 : 0) + (medals ? 24 + Line : 0) + 24;
            Image back = Kit.Pin(Kit.Part(hud, "soft"), 1, 1, -Edge - 72, -52, Wide + 60, high);
            loot = back.gameObject;
            RectTransform list = Kit.Fill(Kit.Column(back.transform, 0, TextAnchor.UpperRight), 30, 12, 30, 22);
            void Head(string key) => Kit.Size(Kit.Over(list, Texts.Get(key), 17, TextAnchor.MiddleRight, Kit.Dim), Wide, 24).fontStyle = FontStyle.Italic;
            Head("battle.loot");
            for (int k = 0; k < all.Length; k++)
            {
                if (all[k] == 0) continue;
                RectTransform line = Kit.Size(Kit.Row(list, 5, TextAnchor.MiddleRight), Wide, Line);
                Text n = Kit.Size(Kit.OneLine(Kit.Over(line, "", 24, TextAnchor.MiddleRight)), Wide - 35, Line);
                n.fontStyle = FontStyle.Bold;
                Kit.Size(Kit.Whole(line, Icons.Of("sign/" + (k < 3 ? Id(k) : Loot.Goods))), 30, 30);
                stores.Add((k, all[k], n));
            }
            string where = offer?.kind ?? replay.kind; // a World War leaves the towns alone: its loot comes with the stars
            if (kinds == 0) Kit.Size(Kit.OneLine(Kit.Over(list, Texts.Get(where == App.War ? "battle.loot.war" : "battle.loot.none"), 16, TextAnchor.MiddleRight)), Wide, Line);
            if (bonus > 0)
            {
                Head("battle.loot.bonus");
                Loot.Rows(Kit.Size(Kit.Column(list, 2, TextAnchor.UpperRight), Wide, bonus * 28), content, offer.bonus, 2, Wide / 2, 24);
            }
            if (medals) // what a battle won with all stars brings, and what one without any costs
            {
                Head("result.rating");
                RectTransform line = Kit.Size(Kit.Row(list, 5, TextAnchor.MiddleRight), Wide, Line);
                Kit.Size(Kit.OneLine(Kit.Over(line, "+" + offer.medalsWon + " / \u2212" + offer.medalsLost, 22, TextAnchor.MiddleRight)), Wide - 35, Line).name = "Medals";
                Kit.Size(Kit.Whole(line, Icons.Of("sign/laurel")), 30, 30);
            }

            RectTransform chest = Kit.Pin(Kit.Button(hud, "", ToggleLoot, Kit.Bare), 1, 1, -Edge, -66, 72, 72).GetComponent<RectTransform>();
            chest.name = "Button loot";
            (open, shut) = (Kit.Whole(chest, Icons.Of("sign/loot-open")).gameObject, Kit.Whole(chest, Icons.Of("sign/loot")).gameObject);
            shut.SetActive(false);
            if (watching) return;

            if (r.rallyPause > 0)
            {
                rally = new Slot { kind = Order.RALLY };
                Card(rally, Kit.Pin(Kit.Box(hud, "Rally"), 1, 1, -Edge, -144, 72, 84), () => Pick(rally), Icons.Of("sign/rally"), Texts.Get("battle.rally"), TextAnchor.MiddleCenter, 26);
            }
            BattleRecord.DroneStat drone = r.drones.Find(d => d.side == Battle.ATTACKER);
            if (drone == null) return;
            RectTransform column = Kit.Pin(Kit.Column(hud, 4, TextAnchor.UpperRight), 1, 1, -Edge, Math.Min(-236, -58 - high), 226, 42 * drone.directives.Count); // below the list, and below the rally
            foreach (BattleRecord.DirectiveStat o in drone.directives)
            {
                Image plate = Kit.Size(Kit.Panel(column, new Color(0.05f, 0.06f, 0.14f, 0.7f), false), 226, 38);
                Kit.Pin(Kit.Picture(plate.transform, Icons.Of("sign/" + o.type)), 0, 0.5f, 6, 0, 30, 30);
                Kit.Fill(Kit.OneLine(Kit.Label(plate.transform, content.Directive(o.type)?.name ?? o.type, 15)).rectTransform, 42, 2, 40, 2);
                tasks.Add((plate, Kit.Pin(Kit.Label(plate.transform, "", 17, TextAnchor.MiddleRight, Kit.Gold), 1, 0.5f, -10, 0, 40, 34)));
            }
        }

        private void ToggleLoot()
        {
            loot.SetActive(!loot.activeSelf);
            open.SetActive(loot.activeSelf);
            shut.SetActive(!loot.activeSelf);
        }

        // ---------------------------------------------------------------- below: everybody who can be sent

        /// <summary>A card for each kind. Returns how high they reach.</summary>
        private float LaySlots(BattleRecord r)
        {
            const float Below = 36;
            Content content = app.Client.Content;
            List<int> detachments = r.army.Where(a => a.detachment > 0).Select(a => a.detachment).Distinct().OrderBy(n => n).ToList();
            BattleRecord.DroneStat drone = r.drones.Find(d => d.side == Battle.ATTACKER);
            List<int> guests = runner.guests;
            int kinds = r.army.Count(a => a.detachment == 0) - Math.Max(0, guests.Count - 1) + detachments.Count + r.tactics.Count + (drone != null ? 1 : 0);
            // late ages bring many kinds: what does not fit into one row stands in two, the first kinds in the upper one
            float room = Kit.Wide - 2 * Edge;
            bool two = room / Mathf.Max(1, kinds) < 74;
            int across = two ? (kinds + 1) / 2 : Mathf.Max(1, kinds);
            slotWidth = Mathf.Clamp(room / across - 6, 40, 90);
            slotHeight = two ? 86 : 116;
            float high = two ? 2 * slotHeight + 6 : slotHeight;
            RectTransform rows = cards = Kit.Pin(Kit.Column(hud, 6, TextAnchor.LowerLeft), 0, 0, Edge, Below, room, high), row = null;
            laidFor = room;
            Slot Add(string kind, int index, Pic picture, string what, string name, Color? c = null, Skin skin = null)
            {
                if (slots.Count % across == 0) row = Kit.Size(Kit.Row(rows, 6, TextAnchor.LowerLeft), room, slotHeight);
                Slot s = new() { kind = kind, index = index, name = name };
                Card(s, Kit.Size(Kit.Box(row, "Slot"), slotWidth, slotHeight), () => Pick(s), picture, "slot " + what, TextAnchor.LowerRight, slotWidth < 60 ? 17 : 23, skin);
                s.count.color = c ?? Kit.Ink;
                slots.Add(s);
                return s;
            }
            foreach (int n in detachments) // the picture of whoever leads it
            {
                BattleRecord.UnitStat first = r.unitStats[r.army.First(a => a.detachment == n).stat];
                Slot s = Add(Order.DETACH, n, Nations.UnitPicture(r.attackerNation, first.type, first.level), "detachment " + n, Detachments.Name(n - 1), null, Kit.Steel);
                Kit.Pin(Kit.Whole(s.button.Face, Icons.Of("sign/detachment-" + n)), 0, 1, 2, -2, slotWidth * 0.42f, slotWidth * 0.46f);
                s.calls = Kit.Pin(Kit.Whole(s.button.Face, Icons.Of("sign/rally")), 0, 0, 2, 4, slotWidth * 0.5f, slotWidth * 0.5f).gameObject;
                s.calls.SetActive(false);
            }
            for (int i = 0; i < r.army.Count; i++)
            {
                if (r.army[i].detachment > 0 || guests.Contains(i)) continue;
                BattleRecord.UnitStat u = r.unitStats[r.army[i].stat];
                bool special = r.army[i].guest || content.Unit(u.type).general; // sent by a coalition, or the general
                Add(Order.DEPLOY, i, Nations.UnitPicture(r.attackerNation, u.type, u.level), u.type, Nations.UnitName(content, r.attackerNation, u.type, u.level), special ? Kit.Gold : null);
            }
            if (guests.Count > 0) // whatever allies have donated comes with one tap
            {
                BattleRecord.UnitStat first = r.unitStats[r.army[guests[0]].stat];
                Slot s = Add(BattleRunner.GUESTS, 0, Nations.UnitPicture(Nations.Worn(r, r.army[guests[0]]), first.type, first.level), "guests", Texts.Get("facility.guests"), Kit.Gold);
                Kit.Pin(Kit.Whole(s.button.Face, Icons.Of("sign/allies")), 0, 1, 2, -2, slotWidth * 0.42f, slotWidth * 0.42f);
            }
            for (int i = 0; i < r.tactics.Count; i++)
            {
                Content.TacticDef t = content.Tactic(r.tactics[i].type);
                Add(Order.INVOKE, i, Loot.Tactic(t), t.id, t.name, t.kind == "troops" ? new Color(0.55f, 0.85f, 1f) : null); // an army that comes at a tap
            }
            if (drone != null) Add(Order.FLY, 0, Icons.Of("unit/drone", drone.level), "drone", "");
            return Below + high;
        }

        /// <summary>A card in its cell.</summary>
        private static void Card(Slot s, RectTransform cell, Action click, Pic picture, string name, TextAnchor to, int size, Skin skin = null)
        {
            s.glow = Kit.Glow(cell);
            s.glow.SetActive(false);
            s.button = Kit.Button(cell, "", click, skin ?? Kit.Clay, picture);
            s.button.name = "Button " + name;
            s.count = s.button.Say(" ", size, to);
            s.count.fontStyle = FontStyle.Bold;
            Kit.Fill(s.count.rectTransform, 2, 0, to == TextAnchor.LowerRight ? 7 : 2, 0);
        }

        private void Choose(Slot s)
        {
            if (s != null && Alone(s)) // it happens around him: nobody has to say where
            {
                if (phase != Phase.Fighting) return;
                Battle.Unit does = General(s);
                if (does == null || !runner.Give(Order.INVOKE, s.index, does.x, does.y)) App.Sound.Play("no");
                return;
            }
            chosen = s;
            if (phase == Phase.Replay) return;
            foreach (Slot other in rally == null ? slots : slots.Append(rally)) other.glow.SetActive(other == s);
            Say();
        }

        /// <summary>What a tap does now.</summary>
        private void Say()
        {
            if (phase == Phase.Replay) return;
            string name = $"<color={Golden}>{chosen?.name}</color>";
            how.text = chosen != null && chosen.kind == Order.RALLY ? Texts.Get(chosen == rally ? "battle.rally.how" : "battle.rally.own", name) : !slots.Exists(s => s.kind != Order.RALLY && Left(s) > 0) ? Texts.Get("battle.how.all") : chosen == null ? Texts.Get("battle.how.card")
                : chosen.kind == Order.FLY ? Texts.Get("battle.how.fly") : Texts.Get(chosen.kind == Order.INVOKE ? "battle.how.use" : chosen.kind is Order.DETACH or BattleRunner.GUESTS ? "battle.how.call" : "battle.how", name);
        }

        /// <summary>A card was pressed. After a rally the next tap says where they go; pressed once more, it is taken back.</summary>
        private void Pick(Slot s)
        {
            if (s.kind == Order.RALLY && s == chosen)
            {
                AsBefore();
                return;
            }
            if (s.kind == Order.RALLY && chosen?.kind != Order.RALLY) before = chosen;
            Choose(s);
        }

        /// <summary>After a rally, to what was chosen before it.</summary>
        private void AsBefore() => Choose(before?.kind == Order.RALLY ? null : before);

        /// <summary>The card of a detachment sends it. Once nobody of it is left to come, the same card calls those who are out to a rally of their own.</summary>
        private void Turn(Slot s)
        {
            string kind = ToCome(s) > 0 || runner.battle.rallyAt.Length <= s.index ? Order.DETACH : Order.RALLY;
            if (kind == s.kind) return;
            (s.kind, s.left) = (kind, -1);
            s.calls.SetActive(kind == Order.RALLY);
            if (chosen == s) NextKind(); // the next tap sends somebody else, it does not call
        }

        // ---------------------------------------------------------------- on the left: the way out, and the time

        private void LaySide()
        {
            foreach (Transform old in side) Destroy(old.gameObject);
            (clock, gauge, shownSeconds) = (null, null, -1);
            Key Add(string text, Action click, Skin skin, float height) => Kit.Size(Kit.Button(side, text, click, skin, null, 21), Column, height);
            void Head(string key) => Kit.Size(Kit.Over(side, Texts.Get(key), 17, TextAnchor.LowerCenter, Kit.Dim), Column, 25).fontStyle = FontStyle.Italic;
            void Clock()
            {
                clock = Kit.Size(Kit.Over(side, "", 30, TextAnchor.MiddleCenter), Column, 36);
                clock.fontStyle = FontStyle.Bold;
            }
            switch (phase)
            {
                case Phase.Scouting:
                    Add(Texts.Get("home"), () => app.Return(offer.kind), Kit.Warn, 52);
                    if (searched) Next(Add(Texts.Get("battle.next"), app.Search, Kit.Go, 72));
                    if (offer.kind == Mission) return; // there is all the time in the world
                    Head("battle.begins");
                    Clock();
                    return;
                case Phase.Fighting:
                    Add(Texts.Get("battle.retreat"), AskToEnd, Kit.Warn, 52);
                    break;
            }
            if (!runner.battle.record.untimed) // the first age knows no clock
            {
                Head("battle.time");
                Clock();
            }
            if (phase != Phase.Fighting || runner.battle.record.quickTicks == 0) return;
            RectTransform hurry = Kit.Size(Kit.Box(side, "Quick"), Column, 62), meter = Kit.Pin(Kit.Box(hurry, "Meter"), 0.5f, 0, 0, 0, Column, 38);
            quick = hurry.gameObject;
            Kit.Pin(Kit.Over(hurry, Texts.Get("medal.quick"), 17, TextAnchor.LowerCenter, Kit.Dim), 0.5f, 1, 0, 0, Column, 24).fontStyle = FontStyle.Italic;
            Kit.Fill(Kit.Part(meter, "gauge").rectTransform, 36, 9, 18, 9);
            RectTransform inside = Kit.Fill(Kit.Box(meter, "Inside"), 41, 14, 23, 14);
            gauge = Kit.Part(inside, "rainbow");
            (gauge.type, gauge.fillMethod) = (Image.Type.Filled, Image.FillMethod.Horizontal);
            Kit.Pin(Kit.Whole(meter, Icons.Of("sign/medal-quick")), 0, 0.5f, 16, 0, 38, 38);
        }

        /// <summary>The next opponent costs as much as this one did.</summary>
        private void Next(Key b)
        {
            Kit.Fill(b.GetComponentInChildren<Text>().rectTransform, 4, 24, 4, 0);
            RectTransform price = Kit.Pin(Kit.Row(b.Face, 6, TextAnchor.MiddleCenter), 0.5f, 0, 0, 0, 140, 25);
            Loot.Row(price, app.Client.Content, app.Fee, 25, app.Client.Rules.haste.Missing(app.Client.Shown, app.Fee, 1).Count > 0 ? Kit.Bad : null);
        }

        /// <summary>A replay can be left, seen from its start once more, stopped, and shown faster.</summary>
        private void LayControls()
        {
            const float Wide = 74, High = 68;
            Kit.Pin(Kit.Sign(hud, Texts.Get("home"), app.Leave, Kit.Cross), 0, 0, Edge, 12, 74, 74);
            Key Sand(int place, string name, Action click)
            {
                Key b = Kit.Pin(Kit.Button(hud, "", click, Kit.Sand), 1, 0, -Edge - place * (Wide + 8), 12, Wide, High);
                b.name = "Button " + name;
                return b;
            }
            Key again = Sand(2, "replay again", () => app.Rewind(replay)), play = Sand(1, "replay stop", null), fast = Sand(0, "replay speed", null);
            Kit.Pin(Kit.Panel(again.Face, Kit.Brown, false), 0.5f, 0.5f, -15, 0, 5, 26);
            Kit.Pin(Kit.Whole(again.Face, Icons.Part("arrow")), 0.5f, 0.5f, 4, 0, 40, 36).localScale = new Vector3(-1, 1, 1);
            GameObject runs = Kit.Pin(Kit.Box(play.Face, "Stop"), 0.5f, 0.5f, 0, 0, 24, 28).gameObject, rests = Kit.Pin(Kit.Whole(play.Face, Icons.Part("arrow")), 0.5f, 0.5f, 0, 0, 40, 36).gameObject;
            foreach (float x in new[] { 0f, 1f }) Kit.Pin(Kit.Panel(runs.transform, Kit.Brown, false), x, 0.5f, 0, 0, 8, 28);
            Text times = fast.Say("x1", 26, TextAnchor.MiddleCenter);
            times.fontStyle = FontStyle.Bold;
            int chosenSpeed = 1;
            void Go(int now)
            {
                app.Effects.Speed = speed = now;
                runs.SetActive(now > 0);
                rests.SetActive(now == 0);
                times.text = "x" + chosenSpeed;
            }
            play.onClick.AddListener(() => Go(speed == 0 ? chosenSpeed : 0));
            fast.onClick.AddListener(() => Go(chosenSpeed = chosenSpeed == 4 ? 1 : chosenSpeed * 2));
            Go(1);
        }

        // ---------------------------------------------------------------- how it stands

        private void ShowScore()
        {
            if (cards != null) cards.localScale = Vector3.one * Mathf.Min(1, (Kit.Wide - 2 * Edge) / laidFor); // a phone that is unfolded meanwhile has less room beside each other
            Battle b = runner.battle;
            if (b.Tick() != shownTick)
            {
                shownTick = b.Tick();
                movedAt = Time.unscaledTime;
                BattleResult r = b.Result();
                ShowStars(r);
                foreach ((int kind, long all, Text text) in stores) text.text = Texts.Number(all - (kind < 3 ? r.loot[kind] : r.wares));
                foreach ((int kind, Text amount, RectTransform fill) in own)
                {
                    long room = app.Client.Rules.Storage(app.Client.Shown, Id(kind)), has = Math.Max(app.Client.Shown.Amount(Id(kind)), Math.Min(room, app.Client.Shown.Amount(Id(kind)) + r.loot[kind]));
                    amount.text = Texts.Number(has);
                    Kit.Share(fill, has / (float)room);
                }
                if (gauge != null)
                {
                    quick.SetActive(b.Tick() < b.record.quickTicks && !b.structures.Any(s => s.Counts() && !s.Alive())); // the first building that falls has it won
                    gauge.fillAmount = 1 - b.Tick() / (float)b.record.quickTicks;
                }
            }
            long left = phase == Phase.Scouting ? Math.Max(0, offer.expiresAt - app.Client.Now) / 1000 : (b.record.maxTicks - b.Tick()) * (long)b.record.tickMs / 1000;
            if (clock != null && left != shownSeconds) clock.text = Texts.Clock(shownSeconds = (int)left);
            for (int i = 0; i < stars.Length; i++) stars[i].transform.localScale = Vector3.one * (1 + Mathf.Max(0, 1 - (Time.unscaledTime - wonAt[i]) / Pop));
            bool spent = false;
            foreach (Slot s in slots)
            {
                if (s.calls != null) Turn(s);
                int now = Left(s), wait = s.kind == Order.FLY ? Seconds(Drone().readyAt) : s.kind == Order.RALLY ? Seconds(b.rallyAt[s.index]) : s.kind == Order.INVOKE ? Seconds(b.tacticsReady[s.index]) : 0; // missiles are not ready at once, and a general has to rest
                if (now == s.left && wait == s.wait) continue;
                spent |= now == 0;
                (s.left, s.wait) = (now, wait);
                s.count.text = s.kind is not (Order.FLY or Order.RALLY) ? wait > 0 ? wait + " " + Texts.Get("time.s") : now.ToString() : now == 0 ? "-" : wait > 0 ? wait.ToString() : "";
                s.button.interactable = now > 0 && wait == 0;
            }
            if (spent && phase == Phase.Fighting && chosen != rally && chosen != null && Left(chosen) == 0) NextKind();
            else if (spent) Say();
            for (int i = 0; i < tasks.Count; i++) // which of its directives the drone carries out now, and for how long
            {
                Battle.Drone d = Drone();
                bool turn = d.up && d.turn == i && d.waits == 0;
                string says = turn ? ((d.left * b.record.tickMs + 999) / 1000).ToString() : "";
                Color c = (turn && d.there ? Kit.Go : Kit.Night).shade;
                if (says != tasks[i].left.text) tasks[i].left.text = says;
                if (c != tasks[i].plate.color) tasks[i].plate.color = c;
            }
            if (rally == null) return;
            int pause = Seconds(b.rallyAt[0]);
            string call = phase != Phase.Fighting ? "" : pause > 0 ? pause.ToString() : " ";
            if (call == rally.shown) return;
            rally.shown = call;
            rally.count.text = call;
            rally.button.interactable = call == " ";
        }

        /// <summary>From now until that step, rounded up; less than one step more is not another second.</summary>
        private int Seconds(int tick) => (Mathf.Max(0, tick - runner.battle.Tick()) * runner.battle.record.tickMs + 1000 - runner.battle.record.tickMs) / 1000;

        private Battle.Drone Drone() => runner.battle.drones.Find(d => d.stat.side == Battle.ATTACKER);

        /// <summary>How much has been destroyed, and what has been won with it. Each star has a place of its own.</summary>
        private void ShowStars(BattleResult r)
        {
            percent.text = $"{r.percent}<size=34>%</size> <size=18><color={Pale}><i>{Texts.Get("battle.destroyed")}</i></color></size>";
            List<(Pic picture, string name, bool won)> all = Medals.Of(app.Client.Content, r);
            List<bool> now = all.Select(m => m.won).ToList();
            if (now.SequenceEqual(won)) return;
            for (int i = 0; i < stars.Length; i++)
            {
                bool had = i < won.Count && won[i];
                if (had == now[i]) continue;
                Kit.Show(stars[i], now[i] ? all[i].picture : Icons.Of("sign/star-slot"));
                if (!now[i]) continue;
                wonAt[i] = Time.unscaledTime;
                if (shownTick > 0) App.Sound.Play("star");
            }
            won = now;
        }

        private int Left(Slot s)
        {
            Battle b = runner.battle;
            switch (s.kind)
            {
                case Order.DEPLOY: return b.armyLeft[s.index];
                case Order.INVOKE: return Alone(s) && General(s) == null ? 0 : b.tacticsLeft[s.index] - runner.OnTheWay(s.index);
                case Order.FLY: return Drone().up || Drone().readyAt == 0 ? 1 : 0; // one that has been shot down does not come back
                case Order.RALLY: return s == rally || b.units.Exists(u => u.Alive() && u.side == Battle.ATTACKER && !u.stat.plane && b.DetachmentOf(u) == s.index) ? 1 : 0;
                case BattleRunner.GUESTS: return runner.guests.Sum(i => b.armyLeft[i]);
            }
            int left = ToCome(s);
            s.called &= left > 0; // everybody is out
            return s.called ? 0 : left;
        }

        /// <summary>How many of a detachment are not on the field.</summary>
        private int ToCome(Slot s)
        {
            Battle b = runner.battle;
            int left = 0;
            for (int i = 0; i < b.armyLeft.Length; i++)
                if (b.record.army[i].detachment == s.index) left += b.armyLeft[i];
            return left;
        }

        /// <summary>Whether only one general can do this, and he himself while he is on the field.</summary>
        private bool Alone(Slot s) => s.kind == Order.INVOKE && runner.battle.record.tactics[s.index].by >= 0;
        private Battle.Unit General(Slot s) => runner.battle.units.Find(u => u.side == Battle.ATTACKER && u.slot == runner.battle.record.tactics[s.index].by && u.Alive());

        /// <summary>How it ended, in large letters over the field, while the server counts.</summary>
        private void Banner()
        {
            resultAt = Time.unscaledTime + LastLook;
            how.gameObject.SetActive(false);
            BattleResult r = runner.battle.Result();
            Image back = Kit.Pin(Kit.Part(hud, "soft"), 0.5f, 0.5f, 0, 70, 900, 190);
            Text title = Kit.Label(back.transform, BattleWindows.Title(app.Client.Content, r.stars).ToUpper(), 64, TextAnchor.MiddleCenter, r.stars > 0 ? Kit.Gold : Kit.Bad);
            title.fontStyle = FontStyle.BoldAndItalic;
            Kit.Rim(title);
        }
    }
}
