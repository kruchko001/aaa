using System;
using System.Collections.Generic;
using System.Linq;

namespace Astra.Rules
{
    /// <summary>
    /// What a player who goes away is reminded of. There are five kinds; the smaller the number, the sooner somebody wants to know. Time is cut into four
    /// windows, and each brings one reminder at most: of the first kind there is in it, drawn by chance. So nobody ever gets more than four.
    /// </summary>
    public static class Reminders
    {
        public const int COLLECT = 0, RIPE = 1, BUILT = 2, STUDIED = 3, OTHER = 4;
        private const long Second = 1_000, Minute = 60 * Second, Hour = 60 * Minute, Day = 24 * Hour;
        private const long BeforePeaceEnds = 5 * Minute, Absence = 5 * Day;
        private static readonly (long from, long to)[] Windows = { (30 * Second, Hour), (Hour, 8 * Hour), (8 * Hour, 24 * Hour), (8 * Hour, 30 * Day) };

        public sealed class Reminder
        {
            public int kind;
            public long at;
            /// <summary>Which sentence it is, and the building or unit it speaks of.</summary>
            public string text, about;
            /// <summary>When the sentence stops being true, or 0: a phone may be an hour late.</summary>
            public long until;
        }

        /// <summary>Everything that will happen by itself in this town while nobody looks. peaceUntil is 0 without a Peace Treaty.</summary>
        public static List<Reminder> All(Content content, VillageRules rules, Village v, long peaceUntil, long now)
        {
            List<Reminder> all = new();
            void Add(int kind, long at, string text, string about = "", long until = 0)
            {
                if (at > now) all.Add(new Reminder { kind = kind, at = at, text = text, about = about, until = until });
            }

            foreach (Village.Building b in v.buildings)
            {
                Content.BuildingDef d = content.Building(b.type);
                if (b.job != null)
                {
                    Add(BUILT, b.job.endsAt, b.level == 0 ? "built" : "upgraded", d.id);
                    if (d.category == "defence" && d.levels.Count > b.level + 1) Add(OTHER, now + Absence, "stronger", d.id);
                    continue;
                }
                if (b.level == 0) continue;
                Content.BuildingLevel lv = d.At(b.level);
                long rate = rules.Rate(v, lv);
                if (content.EventBuilding(b.type) != null) Add(COLLECT, rules.eventBuildings.ReadyAt(b), "given", d.id);
                else if (lv.produces != "" && rate > 0) Add(COLLECT, b.since + (rules.Holds(v, d, b.level) * Hour + rate - 1) / rate, "full", d.id);
                else if (content.Thing(b.type) != null && b.errand == null) Add(RIPE, rules.land.RipeAt(v, b), "ripe", d.id);
            }
            foreach (Village.Line l in v.lines)
                if (l.material != "") Add(COLLECT, rules.manufactory.FullAt(v, l), "full", Growth.MANUFACTORY);
            foreach (Village.Assembly o in v.assemblies) Add(STUDIED, o.endsAt, "assembled", o.part);
            Land.Paths roads = rules.land.Network(v);
            long toll = rules.land.TollRate(v, roads, v.paved);
            if (toll > 0 && v.paving == null) Add(COLLECT, v.tollSince + (rules.land.TollMost(v, roads, v.paved) - v.toll) * Hour / toll, "toll");
            if (v.study != null) Add(STUDIED, v.study.endsAt, "studied", v.study.unit);
            if (peaceUntil > 0) Add(OTHER, peaceUntil - BeforePeaceEnds, "peace", until: peaceUntil);
            Add(OTHER, now + Absence, "absence");
            return all;
        }

        /// <summary>The few that are sent. any(n) is a number from 0 to n - 1, drawn by chance.</summary>
        public static List<Reminder> Chosen(List<Reminder> all, long now, Func<int, int> any)
        {
            List<Reminder> chosen = new();
            foreach ((long from, long to) in Windows)
            {
                List<Reminder> here = all.FindAll(r => r.at >= now + from && r.at < now + to);
                if (here.Count == 0) continue;
                int first = here.Min(r => r.kind);
                here.RemoveAll(r => r.kind != first);
                Reminder one = here[any(here.Count)];
                if (!chosen.Contains(one)) chosen.Add(one); // the last two windows overlap
            }
            return chosen;
        }
    }
}
