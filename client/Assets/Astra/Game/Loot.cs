using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>Everything that can be counted, won or paid: food and gold, Crowns, trade goods, blessings, troop tactics. One order, one name and one picture for each.</summary>
    internal static class Loot
    {
        /// <summary>Stands for trade goods that chance will choose.</summary>
        public const string Goods = "goods", National = "national";

        public static string Name(Content c, string id) => c.resources.Find(r => r.id == id)?.name ?? c.Currency(id)?.name ?? c.Item(id)?.name ?? c.Tactic(id)?.name ?? Texts.Get("stuff." + id);

        /// <summary>The name as it follows this number.</summary>
        public static string Name(Content c, string id, long n) => n == 1 && Texts.Has("one." + id) ? Texts.Get("one." + id) : Name(c, id);

        public static Pic Picture(Content c, string id)
        {
            Content.TacticDef t = c.Tactic(id);
            Content.ItemDef i = c.Item(id);
            if (i != null && i.builds.Length > 0) return Icons.Of("building/" + i.builds, 1, c.Building(i.builds).size);
            if (i != null && i.directive.Length > 0) return Icons.Of("sign/" + i.directive);
            if (i != null && i.sign.Length > 0) return Icons.Of("sign/" + i.sign);
            return t == null ? Icons.Of("sign/" + (id == National ? Goods : id)) : Tactic(t);
        }

        /// <summary>The sign for what the building of an event brings.</summary>
        public static string Given(Content c, int era, string building)
        {
            Content.EventBuildingDef d = c.EventBuilding(building);
            return d.armies.Count > 0 ? "army" : d.fills.Length > 0 ? c.eras[era - 1].wage.ContainsKey(d.fills) ? d.fills : "gold" : d.brings.items.Count > 0 ? d.brings.items.Keys.First() : Goods;
        }

        /// <summary>The sign for what a wonder gives every day.</summary>
        public static string Gift(Content.BuildingDef wonder) => wonder.daily.Keys.First() switch
        {
            National => Goods,
            Wonders.MERCENARY => "mercflag",
            Wonders.BLOOM => Wonders.LOTUS,
            Wonders.OTHERS => "timer",
            Wonders.DIRECTIVE => Wonders.DIRECTIVE_CHEST,
            string what => what,
        };

        /// <summary>An army shows who comes. A tactic that is newer than this app shows what it does.</summary>
        public static Pic Tactic(Content.TacticDef t) => t.kind == "troops" ? Icons.Of("unit/" + t.unit, 5) : Pictures.Has("sign/" + t.id) ? Icons.Of("sign/" + t.id) : Sign(t.kind);

        public static Pic Sign(string kind) => Icons.Of(kind is "heal" or "mend" ? "sign/heal" : kind == "damage" ? "sign/storm" : "sign/rally");

        /// <summary>What is in the bag, always in the same order; nothing that is zero.</summary>
        public static IEnumerable<(string id, long n)> Of(Content c, Bag bag)
        {
            if (bag == null) return Enumerable.Empty<(string, long)>();
            return c.resources.Select(r => r.id).Concat(c.currencies.Select(r => r.id)).Append(Museum.FRAGMENTS).Append(Goods).Append(National)
                .Concat(c.items.Select(i => i.id)).Concat(c.tactics.Select(t => t.id)).Select(id => (id, bag.Or(id, 0))).Where(x => x.Item2 > 0);
        }

        /// <summary>A reward for a town of that age.</summary>
        public static Bag Of(VillageRules rules, Content.RewardDef r, int era)
        {
            Bag all = rules.goods.Worth(r, era);
            if (r.goods > 0) all[Goods] = r.goods;
            if (r.national > 0) all[National] = r.national;
            foreach (KeyValuePair<string, int> e in r.items) all[e.Key] = e.Value;
            return all;
        }

        public static Bag Of(Tally counts)
        {
            Bag all = new();
            foreach (KeyValuePair<string, int> e in counts) all[e.Key] = e.Value;
            return all;
        }

        /// <summary>The number beside a picture; for shipments it is what is in them, like "2 × 5,250".</summary>
        private static string Count(Content c, string id, long n, Func<long, string> written)
        {
            Content.ItemDef i = c.Item(id);
            Content.RewardDef holds = i != null && i.shipment ? i.chest[0] : null;
            long each = holds == null ? 0 : holds.loot.Values.Sum() + holds.goods + holds.national;
            return each == 0 ? written(n) : (n == 1 ? "" : n + " × ") + written(each);
        }

        /// <summary>A row of pictures with their numbers, short ones where the room is not enough. Returns how wide it is.</summary>
        public static float Row(Transform parent, Content c, Bag bag, float size = 34, Color? ink = null, float room = float.MaxValue)
        {
            RectTransform row = Kit.Row(parent, 8);
            float width = 0;
            float Wide(string number) => 8 + number.Length * size * 0.31f;
            bool less = Of(c, bag).Sum(x => size + Wide(Count(c, x.id, x.n, Texts.Number)) + 16) > room;
            foreach ((string id, long n) in Of(c, bag))
            {
                string text = Count(c, id, n, m => less ? Texts.Short(m) : Texts.Number(m));
                float w = Wide(text);
                Kit.Size(Kit.Picture(row, Picture(c, id)), size, size);
                Kit.Size(Kit.Label(row, text, Mathf.RoundToInt(size * 0.52f), TextAnchor.MiddleLeft, ink), w, size);
                width += size + w + 16;
            }
            Kit.Size(row, width, size);
            return width;
        }

        /// <summary>Everything with picture, number and name, so many side by side.</summary>
        public static void Table(Transform column, Content c, Bag bag, int beside, float width)
        {
            RectTransform row = null;
            int k = 0;
            foreach ((string id, long n) in Of(c, bag))
            {
                if (k++ % beside == 0) row = Kit.Size(Kit.Row(column, 8), -1, 50);
                Kit.Size(Kit.Picture(row, Picture(c, id)), 44, 44);
                bool piece = c.Item(id) != null || c.Tactic(id) != null; // written as in the inventory
                Kit.Size(Kit.OneLine(Kit.Unbroken(Kit.Label(row, piece ? Name(c, id) + "  x" + n : Texts.Number(n) + "  " + Name(c, id), 18), width - 60)), width - 60, 48); // the longest names need three lines
            }
        }

        /// <summary>Several rewards of which there will be one: by chance, or, with a button under each, by choice.</summary>
        public static void Cards(Transform column, Content c, VillageRules rules, List<Content.RewardDef> rewards, int era, int beside, float height, Action<int> take = null)
        {
            const float Whole = 812, Gap = 8;
            float width = (Whole - Gap * (beside - 1)) / beside;
            RectTransform row = null;
            for (int i = 0; i < rewards.Count; i++)
            {
                int which = i;
                if (i % beside == 0) row = Kit.Size(Kit.Row(column, Gap), -1, height);
                Image card = Kit.Size(Kit.Panel(row, Kit.Shelf, false), width, height);
                RectTransform inside = Kit.Fill(Kit.Column(card.transform, 4, TextAnchor.MiddleLeft), 14, take == null ? 6 : 56, 6, 6);
                Rows(inside, c, Of(rules, rewards[i], era), 2, (width - 24) / 2, 30);
                if (take != null) Kit.Pin(Kit.Button(card.transform, Texts.Get("boat.take"), () => take(which), Kit.Go), 0.5f, 0, 0, 8, width - 24, 46).name = "Button take " + i;
            }
        }

        /// <summary>The same with short numbers, in as many rows as it takes with so many side by side.</summary>
        public static void Rows(Transform parent, Content c, Bag bag, int beside, float width, float size = 28)
        {
            RectTransform row = null;
            int k = 0;
            foreach ((string id, long n) in Of(c, bag))
            {
                if (k++ % beside == 0) row = Kit.Size(Kit.Row(parent, 6), beside * width, size);
                Kit.Size(Kit.Picture(row, Picture(c, id)), size, size);
                Kit.Size(Kit.Label(row, Count(c, id, n, m => Texts.Short(m, width < 90)), size < 28 ? 14 : 15), width - size - 12, size).horizontalOverflow = HorizontalWrapMode.Overflow;
            }
        }
    }
}
