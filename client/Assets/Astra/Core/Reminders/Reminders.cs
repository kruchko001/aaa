using System;
using System.Collections.Generic;
using System.Linq;
using Newtonsoft.Json;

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
            // what fills up little by little, and when that is done in a town where nothing else changes
            List<(string text, string about, Func<Village, long> at)> filling = new();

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
                if (content.EventBuilding(b.type) != null)
                {
                    long ready = rules.eventBuildings.ReadyAt(b);
                    if (ready + Hour <= b.until) Add(COLLECT, ready, "given", d.id); // it leaves by itself, and a phone may be an hour late
                }
                else if (lv.produces != "" && rules.Rate(v, lv) > 0) filling.Add(("full", d.id, town =>
                {
                    Village.Building stands = town.buildings.Find(o => o.id == b.id);
                    long rate = rules.Rate(town, lv, stands);
                    return stands.since + (rules.Holds(town, d, b.level) * Hour + rate - 1) / rate;
                }));
                else if (content.Thing(b.type) != null && b.errand == null) Add(RIPE, rules.land.RipeAt(v, b), "ripe", d.id);
            }
            for (int i = 0; i < v.lines.Count; i++)
            {
                int slot = i;
                if (v.lines[i].material != "") filling.Add(("full", Growth.MANUFACTORY, town => rules.manufactory.FullAt(town, town.lines[slot])));
            }
            foreach (Village.Assembly o in v.assemblies) Add(STUDIED, o.endsAt, "assembled", o.part);
            if (v.paving == null) filling.Add(("toll", "", town =>
            {
                Land.Paths roads = rules.land.Network(town);
                long toll = rules.land.TollRate(town, roads, town.paved);
                return toll > 0 ? town.tollSince + (rules.land.TollMost(town, roads, town.paved) - town.toll) * Hour / toll : 0;
            }));
            // When a Blessing ends less comes in, and everything takes longer. So whatever is not full by then is asked again in the town as it is from then on.
            Village later = v;
            foreach (long ends in v.boosts.Where(b => b.uses == 0 && b.until > now).Select(b => b.until).Append(long.MaxValue).OrderBy(e => e))
            {
                filling.RemoveAll(f =>
                {
                    long at = f.at(later);
                    if (at <= ends) Add(COLLECT, at, f.text, f.about);
                    return at <= ends;
                });
                if (filling.Count == 0) break;
                if (later == v) later = JsonConvert.DeserializeObject<Village>(JsonConvert.SerializeObject(v));
                rules.Settle(later, ends);
            }
            if (v.study != null) Add(STUDIED, v.study.endsAt, "studied", v.study.unit);
            if (v.secondStudy != null) Add(STUDIED, v.secondStudy.endsAt, "studied", v.secondStudy.unit);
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
