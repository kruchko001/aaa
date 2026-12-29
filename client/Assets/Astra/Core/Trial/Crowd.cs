using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using Astra.Sim;
using Newtonsoft.Json;

namespace Astra.Trial
{
    /// <summary>A battle made for measuring: as many people as wanted against a full town, and nobody ever falls.</summary>
    public static class Crowd
    {
        private const int Tougher = 200, PerSecond = 50;

        /// <summary>
        /// Heads in the largest army there can be: every hall of the last age full of whatever brings the most of them, those who are
        /// carried among them, with whatever makes room for more, donated troops, coalition troops, a Stronghold, a War Academy
        /// and a Mercenary Camp full of armies, commanders and generals. It belongs to the nation whose bonuses make the most room.
        /// </summary>
        public static int Largest(Content c) => c.nations.Max(n => Largest(c, n));

        private static int Largest(Content c, Content.NationDef nation)
        {
            VillageRules rules = new(c);
            int More(string kind) => c.growth.subjects.Sum(s => s.gives.Where(g => g.kind == kind).Sum(g => g.level == 0 ? g.tenths * s.most : g.tenths)) / 10 +
                c.laws.laws.SelectMany(l => l.gives).Where(g => g.kind == kind).Sum(g => g.levels.Last()) +
                nation.gifts.Where(g => g.kind == kind).Sum(g => rules.GiftIn(g, c.eras.Count)) +
                c.buildings.SelectMany(b => b.gives).Where(g => g.kind == kind).Sum(g => g.amount); // wonders
            int Room(string facility)
            {
                if (facility == "barracks")
                {
                    int all = c.buildings.Sum(b => b.levels.Last().army * b.maxByEra.Last()) + More("room:barracks");
                    return (int)VillageRules.Portion(all, 100 + (nation.bonus == "capacity" ? nation.percent : 0) + More("capacity")) + More("over:barracks");
                }
                int room = c.buildings.Where(b => b.levels.Last().facility == facility).Sum(b => b.levels.Last().capacity * b.maxByEra.Last());
                int percent = More(facility == "waracademy" ? facility : "capacity:" + facility);
                return (int)VillageRules.Portion(room, 100 + percent) + More("room:" + facility);
            }
            int Space(Content.UnitDef u) => System.Math.Max(1, u.space - More("space:" + u.id));
            int Heads(Content.UnitDef u) => 1 + u.cargoCount + More("cargo:" + u.id) + More("survivor:" + u.id);
            int own = c.units.Where(u => u.trainable).GroupBy(u => VillageRules.Quarters(u.facility)).Sum(hall => hall.Max(u => Room(hall.Key) / Space(u) * Heads(u)));
            int donated = (c.buildings.Sum(b => b.levels.Last().guests * b.maxByEra.Last()) + More("guests") + c.alliances.Perk(c.alliances.levels.Count, "guests")) /
                c.units.Where(u => u.trainable).Min(u => u.space);
            int coalitions = c.coalitions.Where(x => x.side == "attack").Select(x => x.levels.Last().count).OrderByDescending(n => n)
                .Take(c.buildings.Max(b => b.levels.Last().coalitions)).Sum();
            int lent = c.tactics.Where(t => t.kind == "troops" && t.space == 0).Sum(t => t.amounts.Last() + t.alsoCount);
            int called = c.tactics.Where(t => t.kind == "troops" && t.space > 0).GroupBy(t => t.facility).Sum(house => house.Max(t => Room(t.facility) / t.space * t.amounts.Last()));
            return own + donated + coalitions + called + lent + System.Math.Min(c.rules.detachments.each, c.growth.commanders.Count) +
                System.Math.Min(1 + More("most:generals"), c.units.Count(u => u.general));
        }

        /// <summary>The crowds to try, ending with the largest army: a trial that stops earlier could never pass.</summary>
        public static IEnumerable<int> Steps(int largest) => new[] { 25, 50, 100, 150, 200, 250, 350 }.Where(n => n < largest).Append(largest);

        public static (BattleRecord record, List<Order> orders) Make(GoldenBattle model, int people, int seconds)
        {
            BattleRecord r = JsonConvert.DeserializeObject<BattleRecord>(JsonConvert.SerializeObject(model.record));
            r.maxTicks = seconds * 1000 / r.tickMs;
            foreach (BattleRecord.UnitStat u in r.unitStats)
            {
                u.hp *= Tougher;
                u.cargo = -1; // everybody is counted, so nobody hides in a carrier
            }
            foreach (BattleRecord.StructureStat s in r.structures) s.hp *= Tougher;
            List<BattleRecord.ArmySlot> stay = r.army.FindAll(a => !r.unitStats[a.stat].plane); // planes fly home again
            foreach (BattleRecord.ArmySlot a in r.army) a.count = a.detachment = 0;
            for (int i = 0; i < stay.Count; i++) stay[i].count = people / stay.Count + (i < people % stay.Count ? 1 : 0);
            r.tactics.Clear();
            r.drones.Clear(); // and nobody changes sides

            Battle field = new(r);
            List<Order> places = model.orders.FindAll(o => (o.kind == Order.DEPLOY || o.kind == Order.DETACH) && field.CanDeployAt(o.x, o.y)), orders = new();
            int[] left = new int[r.army.Count];
            for (int i = 0; i < left.Length; i++) left[i] = r.army[i].count;
            for (int i = 0, slot = 0; i < people; i++, slot++)
            {
                while (left[slot % left.Length] == 0) slot++;
                left[slot % left.Length]--;
                Order at = places[i % places.Count];
                orders.Add(new Order(1 + i * 1000 / (PerSecond * r.tickMs), Order.DEPLOY, slot % left.Length, at.x, at.y));
            }
            return (r, orders);
        }
    }
}
