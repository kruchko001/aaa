using System.Linq;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>How things are called and what they look like in a nation. The nation of a town or of one side of a battle is always handed in.</summary>
    internal static class Nations
    {
        /// <summary>Every age has a name of its own for the same kind of troops.</summary>
        public static string UnitName(Content c, string nation, string unit, int level)
        {
            Content.UnitDef u = c.Unit(unit);
            int at = System.Math.Clamp(level, 1, u.levels.Count);
            string name = c.Special(nation, unit)?.names[at - 1] ?? u.At(at).name;
            return name.Length > 0 ? name : u.name;
        }

        /// <summary>This level, or the first one after it at which the special unit is no longer called like everybody else's: whoever chooses wants to see what they will get.</summary>
        public static int OwnLevel(Content c, Content.NationDef n, int level)
        {
            Content.UnitDef common = c.Unit(n.special.replaces);
            while (level < common.levels.Count && n.special.names[level - 1] == common.At(level).name) level++;
            return level;
        }

        /// <summary>Whoever defends a town in the place of its nation's own unit looks like it: which unit that is, and at which level.</summary>
        public static (string nation, string unit, int level) Defender(Content c, string nation, string unit, int level)
        {
            Content.NationDef n = c.Nation(nation);
            Content.UnitDef u = c.Unit(unit);
            if (n == null || (u.defends.Length > 0 ? u.defends : unit) != n.special.replaces) return ("", unit, level);
            Content.UnitDef own = c.Unit(n.special.replaces);
            return (nation, own.id, own.Top(u.At(System.Math.Clamp(level, 1, u.levels.Count)).era));
        }

        /// <summary>Whose clothes these attackers wear: guests come in those of the ally who has sent them.</summary>
        public static string Worn(BattleRecord r, BattleRecord.ArmySlot a) => a.nation.Length > 0 ? a.nation : r.attackerNation;

        public static string UnitInfo(Content c, string nation, string unit) => c.Special(nation, unit)?.info ?? c.Unit(unit).info;

        public static Pic UnitPicture(string nation, string unit, int level) => Icons.Of(Pictures.Book.Role("unit/" + unit, nation), level);

        public static Body PutUnit(string nation, string unit, int level, Transform parent, Vector3 at, bool foe) =>
            Body.Put(Pictures.Book.Role("unit/" + unit, nation), level, 1, parent, at, foe);

        /// <summary>A building of which there is nothing yet looks like its first level, and what waits for its age like the ruin it is.</summary>
        public static int Look(Content.BuildingDef def, int level) => level == 0 && def.ruin ? 0 : System.Math.Max(1, level);

        public static Body PutBuilding(string nation, Content.BuildingDef def, int level, int turned, Transform parent, Vector3 at, bool foe = false)
        {
            if (level == 0) return Body.Put("scene/" + def.id + "ruin", 1, def.size, parent, at, foe);
            Body body = Body.Put(Role(nation, def, turned), level, def.size, parent, at, foe);
            if (def.turns) body.Settle(def, turned);
            return body;
        }

        /// <summary>The same with somebody at work on it: where nothing stood before there is a building site, otherwise a scaffold in front of the old building. What is built of supplies or as a Wonder has no scaffold at first.</summary>
        public static (Body, Body) PutWorks(string nation, Content.BuildingDef def, int level, bool begun, int turned, Transform parent, Vector3 at, bool foe = false)
        {
            bool anew = begun && !def.ruin, bare = false;
            string site = "scene/site";
            if (anew && Pictures.Book.sites.TryGetValue("building/" + def.id, out string own)) (site, bare) = (own, true);
            Body body = anew ? Body.Put(site, def.size, def.size, parent, at, foe) : PutBuilding(nation, def, begun ? 0 : level, turned, parent, at, foe);
            return (body, bare ? null : Body.Put("scene/scaffold", def.size, def.size, parent, at));
        }

        /// <summary>Shows it from the side to which it has been turned.</summary>
        public static void Turn(Body body, string nation, Content.BuildingDef def, int level, int turned)
        {
            if (!def.turns) return;
            body.Become(Role(nation, def, turned), level);
            body.Settle(def, turned);
        }

        /// <summary>Its outer side shows to the south-east, and with every turn one side further.</summary>
        private static readonly string[] Sides = { "", "@ne", "@nw", "@sw" };

        private static string Role(string nation, Content.BuildingDef def, int turned) =>
            def.turns ? "building/" + def.id + Sides[turned] : Pictures.Book.Role("building/" + def.id, nation);
    }

    /// <summary>The window in which a nation is chosen, and later exchanged for another one.</summary>
    internal sealed class NationWindow
    {
        private readonly App app;
        private bool asked;

        public NationWindow(App app) => this.app = app;

        private Content Content => app.Client.Content;
        private VillageRules Rules => app.Client.Rules;
        private Village Village => app.Client.Shown;

        public bool Open => Rules.Era(Village) >= Content.rules.nationEra;

        /// <summary>Comes by itself once in every run of the game until a nation is chosen.</summary>
        public void AskOnce()
        {
            if (asked || !Open || Village.nation != "" || app.Windows.IsOpen || app.Town.Placing != null || app.Town.Celebrates) return;
            asked = true;
            Show();
        }

        public void Show() => app.Windows.Open(Texts.Get("nation"), column =>
        {
            Bag price = Rules.NationPrice(Village);
            Content.NationDef mine = Content.Nation(Village.nation);
            string change = Texts.Age(Content, Content.rules.nationChangeEra);
            string head = mine == null ? Texts.Get("nation.first", change)
                : price == null ? Texts.Get("nation.later", mine.name, change)
                : Texts.Get("nation.change", mine.name, Texts.Amounts(Content, price));
            Kit.Size(Kit.Label(column, head, 19, TextAnchor.MiddleCenter, Affordable(price) ? Kit.Gold : Kit.Bad), -1, 58);
            if (mine != null) Line(column, mine, true, null);
            foreach (Content.NationDef n in Content.nations)
                if (n != mine) Line(column, n, false, price);
        });

        private bool Affordable(Bag price) => price == null || price.All(p => Village.Amount(p.Key) >= p.Value);

        private void Line(RectTransform column, Content.NationDef n, bool mine, Bag price)
        {
            Content.SpecialDef s = n.special;
            int level = Nations.OwnLevel(Content, n, Village.UnitLevel(s.replaces));
            RectTransform row = Kit.Plate(column, 148 + 44 * n.gifts.Count, 12, mine ? Kit.Go : Kit.Shelf);
            Kit.Size(Kit.Picture(row, Icons.Of(Pictures.Book.Role("building/towncenter", n.id), Rules.Era(Village) + 1, 4)), 128, 128);
            RectTransform words = Kit.Size(Kit.Column(row, 1, TextAnchor.MiddleLeft), -1, -1, 1);
            words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            Kit.Label(words, n.name, 24);
            Kit.Label(words, n.info, 15, TextAnchor.MiddleLeft, mine ? Kit.Ink : Kit.Dim);
            bool now = mine && n.bonus == VillageRules.VICTORY && Village.victorious;
            Kit.Label(words, n.bonusInfo + (now ? " " + Texts.Get("nation.victorious") : ""), 17, TextAnchor.MiddleLeft, Kit.Gold);
            foreach (Content.GiftDef g in n.gifts) Kit.Label(words, string.Format(g.info, Rules.GiftIn(g, Rules.Era(Village))), 17, TextAnchor.MiddleLeft, Kit.Gold);
            Kit.Label(words, Texts.About(s.names[level - 1], s.info), 15);
            Kit.Size(Kit.Picture(row, Nations.UnitPicture(n.id, s.replaces, level)), 88, 88);
            if (mine) return;
            bool first = Village.nation == "";
            Button go = Kit.Size(Kit.Button(row, Texts.Get(first ? "nation.choose" : "nation.go"), () => Ask(n, price), Kit.Go), 110, 60);
            go.interactable = price != null;
        }

        private void Ask(Content.NationDef n, Bag price)
        {
            bool first = Village.nation == "";
            if (!Affordable(price))
            {
                App.Sound.Play("no");
                app.Overlay.Notice(Texts.Reason(VillageRules.NOT_ENOUGH), true);
                return;
            }
            string question = first ? Texts.Get("nation.sure", n.name, Texts.Age(Content, Content.rules.nationChangeEra))
                : Texts.Get("nation.sure.change", n.name, Texts.Amounts(Content, price));
            app.Windows.Ask(n.name, question, Texts.Get(first ? "nation.choose" : "nation.go"), () => app.Try(new PlayerAction { type = "nation", target = n.id }, () =>
            {
                app.Town.Celebrate(false);
                app.Overlay.Notice(Texts.Get("nation.done", n.name));
            }));
        }
    }
}
