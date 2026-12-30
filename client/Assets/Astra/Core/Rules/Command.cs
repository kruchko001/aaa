// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Command.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>How an army is led: loadouts of detachments with commanders in front, the directives of the drone, and the order in
    /// which everybody marches out.</summary>
    public sealed class Command {
        /// <summary>Commanders are taught in the Castle, but their lessons do not keep the generals waiting.</summary>
        public const string LESSON = "commander";
        /// <summary>Its rockets are tactics that nobody has to train.</summary>
        public const string SILO = "missilesilo";
        public const string DRONES = "dronefactory";
        public const string ACADEMY = "waracademy";
        public const string ATTACK = "attack";
        public const string DEFENCE = "defence";
        private const string AIRSTRIP = "airstrip";

        /// <summary>The three places for which directives are chosen: an attack, the town, and its War Base.</summary>
        public const int AWAY = 0;
        public const int HOME = 1;
        public const int WAR = 2;

        /// <summary>A directive with the level it has.</summary>
        public sealed class Duty {
            public string directive = "";
            public int level;
        }

        /// <summary>Troops or a tactic in a battle: what it is, how many, and in which detachment, 0 for none.</summary>
        public sealed class Levy {
            public string item = "";
            public int count;
            public int detachment;
        }

        private readonly Content content;
        private readonly DetachmentsDef def;
        private readonly VillageRules rules;

        internal Command(Content content, VillageRules rules) {
            this.content = content;
            this.def = content.rules.detachments;
            this.rules = rules;
        }

        // ------------------------------------------------------------------ detachments

        /// <summary>So much room the troops of one detachment can take, all of them together. Planes have their own room and are in none.</summary>
        public int RoomOf(Village v) {
            return rules.Capacity(v, "barracks") * def.percent / 100;
        }

        /// <summary>So many of these can be in this detachment beside whoever else is in it.</summary>
        public int MostOf(Village v, int number, UnitDef u) {
            int room = RoomOf(v);
            if (number < v.detachments.Count) {
                foreach (KeyValuePair<string, int> e in v.detachments[number].troops) {
                    room -= e.Key == u.id ? 0 : Math.Min(Fitting(v, e.Key, room), e.Value) * rules.SpaceOf(v, e.Key);
                }
            }
            return Fitting(v, u.id, room);
        }

        /// <summary>So many of a kind find a place in so much room of a detachment.</summary>
        public int Fitting(Village v, string unit, int room) {
            return content.Unit(unit).facility == AIRSTRIP ? 0 : room / rules.SpaceOf(v, unit);
        }

        /// <summary>One detachment of a loadout, or null while nobody has put it together. All of them count from 0.</summary>
        public Village.Detachment Detachment(Village v, int loadout, int number) {
            int at = loadout * def.each + number;
            return at < v.detachments.Count ? v.detachments[at] : null;
        }

        private string Gate(Village v, int at) {
            if (at < 0 || at >= def.sets * def.each) {
                return VillageRules.BAD_REQUEST;
            }
            if (rules.Era(v) < def.era) {
                return VillageRules.ERA_REQUIRED;
            }
            return VillageRules.OK;
        }

        /// <summary>The detachment with this number. All of them are made as soon as one is needed.</summary>
        private Village.Detachment Slot(Village v, int number) {
            while (v.detachments.Count < def.sets * def.each) {
                v.detachments.Add(new Village.Detachment());
            }
            return v.detachments[number];
        }

        /// <summary>building is the number of the detachment over all loadouts, target the unit, count how many are wanted: 0 for none.</summary>
        internal string Detach(Village v, PlayerAction a) {
            UnitDef u = content.Unit(a.target);
            if (u == null || !u.trainable || a.count < 0) {
                return VillageRules.BAD_REQUEST;
            }
            string gate = Gate(v, a.building);
            if (gate != VillageRules.OK) {
                return gate;
            }
            if (a.count > 0 && u.era > rules.Era(v)) {
                return VillageRules.ERA_REQUIRED;
            }
            if (a.count > 0 && !rules.Knows(v, u)) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (a.count > 0 && a.building < v.detachments.Count && !v.detachments[a.building].troops.ContainsKey(u.id)
                    && v.detachments[a.building].troops.Count >= def.kinds) {
                return VillageRules.LIMIT_REACHED;
            }
            int before = a.building < v.detachments.Count ? v.detachments[a.building].troops.Or(u.id, 0) : 0;
            if (a.count > before && a.count > MostOf(v, a.building, u)) { // whoever has too many of them can always do with fewer
                return VillageRules.CAPACITY;
            }
            Village.Detachment d = Slot(v, a.building);
            if (a.count == 0) {
                d.troops.Remove(u.id);
            } else {
                d.troops[u.id] = a.count;
            }
            return VillageRules.OK;
        }

        /// <summary>target leads this detachment from now on, and no other one of the same loadout; empty for nobody. A general leads it whenever he rides along.</summary>
        internal string Appoint(Village v, PlayerAction a) {
            if (a.target != "" && !v.commanders.ContainsKey(a.target) && !v.generals.ContainsKey(a.target)) {
                return VillageRules.BAD_REQUEST;
            }
            string gate = Gate(v, a.building);
            if (gate != VillageRules.OK) {
                return gate;
            }
            int first = a.building / def.each * def.each;
            for (int i = first; i < first + def.each; i++) {
                Village.Detachment d = Slot(v, i);
                if (i == a.building) {
                    d.leader = a.target;
                } else if (d.leader == a.target) {
                    d.leader = "";
                }
            }
            return VillageRules.OK;
        }

        /// <summary>x is the loadout for the next attacks.</summary>
        internal string Loadout(Village v, PlayerAction a) {
            if (a.x < 0 || a.x >= def.sets) {
                return VillageRules.BAD_REQUEST;
            }
            v.loadout = a.x;
            return VillageRules.OK;
        }

        /// <summary>What a commander of this level adds of one kind: "rally", "own:x" for the commander alone, "detachment:x" for all who follow.</summary>
        public int Buff(string commander, int level, string kind) {
            CommanderDef c = content.Commander(commander);
            int total = 0;
            if (c != null) {
                foreach (BuffDef b in c.gives) {
                    total += b.level <= level && b.kind == kind ? b.amount : 0;
                }
            }
            return total;
        }

        /// <summary>Everything the attacker brings: the detachments of the chosen loadout, then everybody else in the order of the game data, and tactics last. Every commander
        /// comes along, and whichever generals ride: in front of a detachment, or beside all of them.
        /// Whoever finds no room in a detachment marches beside it, so a town that has put too many into one, or planes, leaves nobody at home.</summary>
        public List<Levy> Army(Village v) {
            List<Levy> all = new();
            Tally sent = new();
            List<string> riders = rules.growth.Riders(v);
            for (int i = 0; i < def.each; i++) {
                Village.Detachment d = Detachment(v, v.loadout, i);
                if (d == null) {
                    continue;
                }
                if (v.commanders.ContainsKey(d.leader) || riders.Contains(d.leader)) {
                    sent[d.leader] = 1;
                    all.Add(Called(d.leader, 1, i + 1));
                }
                int room = RoomOf(v);
                foreach (KeyValuePair<string, int> e in d.troops) {
                    int there = Math.Min(Math.Min(e.Value, Fitting(v, e.Key, room)), v.InStock(e.Key) - sent.Or(e.Key, 0));
                    if (there > 0) {
                        room -= there * rules.SpaceOf(v, e.Key);
                        sent.Plus(e.Key, there);
                        all.Add(Called(e.Key, there, i + 1));
                    }
                }
            }
            foreach (UnitDef u in content.units) {
                int there = (v.commanders.ContainsKey(u.id) || riders.Contains(u.id) ? 1 : v.InStock(u.id)) - sent.Or(u.id, 0);
                if (there > 0) {
                    all.Add(Called(u.id, there, 0));
                }
            }
            foreach (TacticDef t in content.tactics) {
                int there = t.facility == SILO ? Missiles(v, false) : v.InStock(t.id);
                if (there > 0) {
                    all.Add(Called(t.id, there, 0));
                }
            }
            return all;
        }

        /// <summary>How many rockets stand ready for a battle. The next one finds as many again.</summary>
        public int Missiles(Village v, bool war) {
            if (!rules.Standing(v, SILO)) {
                return 0;
            }
            int age = content.Building(SILO).At(Math.Max(1, rules.Best(v, SILO))).era;
            foreach (TacticDef t in content.tactics) {
                if (t.facility == SILO && t.eras[0] > age) { // the first levels of a Silo only defend
                    return 0;
                }
            }
            return 1 + rules.growth.Sum(v, "missiles", war);
        }

        private static Levy Called(string item, int count, int detachment) {
            Levy one = new Levy();
            one.item = item;
            one.count = count;
            one.detachment = detachment;
            return one;
        }

        // ------------------------------------------------------------------ the drone

        /// <summary>x counts the places: first those for an attack, then those for the town, then those for its War Base. target is the directive, empty for none.</summary>
        internal string Direct(Village v, PlayerAction a) {
            DirectiveDef d = Directive(a.target);
            int each = content.drones.carries;
            string side = a.x < each ? ATTACK : DEFENCE;
            if (a.x < 0 || a.x >= 3 * each || a.target != "" && (d == null || d.side != side || d.charged == (content.Item(a.target) == null))) {
                return VillageRules.BAD_REQUEST;
            }
            if (!rules.Standing(v, DRONES) || d != null && DirectiveLevel(v, a.target) == 0) {
                return VillageRules.FACILITY_REQUIRED;
            }
            while (v.directives.Count < 3 * each) {
                v.directives.Add("");
            }
            int first = a.x / each * each;
            for (int i = first; i < first + each; i++) {
                if (a.target != "" && v.directives[i] == a.target) { // whatever was in the other place comes here
                    v.directives[i] = v.directives[a.x];
                }
            }
            v.directives[a.x] = a.target;
            return VillageRules.OK;
        }

        /// <summary>What was chosen: a directive by its own id, or a Charged one by the id of the item that holds its charges.</summary>
        public DirectiveDef Directive(string chosen) {
            Content.ItemDef item = content.Item(chosen);
            return content.Directive(item == null ? chosen : item.directive);
        }

        /// <summary>How many battles a Charged Directive lasts; -1 for one that has been learned.</summary>
        public int ChargesOf(Village v, string chosen) {
            return content.Item(chosen) == null ? -1 : v.bag.Or(chosen, 0);
        }

        /// <summary>The drone flew in a battle: each Charged Directive that it had lost one charge, and is gone with the last one.</summary>
        public void Discharge(Village v, List<Duty> used) {
            foreach (Duty one in used) {
                string item = one.directive + "-" + one.level;
                DirectiveDef d = content.Directive(one.directive);
                if (d == null || !d.charged || v.bag.Or(item, 0) == 0) {
                    continue;
                }
                Haste.Take(v, item, 1);
                if (v.bag.Or(item, 0) == 0) {
                    for (int i = 0; i < v.directives.Count; i++) {
                        if (v.directives[i] == item) {
                            v.directives[i] = "";
                        }
                    }
                }
            }
        }

        /// <summary>Some directives come with the Drone Factory; everything else about them is learned, but Charged ones have to be found. 0: this one is not known yet.</summary>
        public int DirectiveLevel(Village v, string directive) {
            Content.ItemDef item = content.Item(directive);
            if (item != null) {
                return v.bag.Or(directive, 0) == 0 ? 0 : item.rarity;
            }
            return content.Directive(directive).first + v.learned.Or(directive, 0);
        }

        /// <summary>How good a tactic is: what has been learned of it, or what the age of the town allows.</summary>
        public int TacticLevel(Village v, TacticDef t) {
            if (t.facility == ACADEMY) {
                return Math.Min(t.amounts.Count, 1 + v.learned.Or(t.id, 0));
            }
            int era = t.facility == SILO ? content.Building(SILO).At(Math.Max(1, rules.Best(v, SILO))).era : rules.Era(v);
            int level = 0;
            foreach (int from in t.eras) {
                level += from <= era ? 1 : 0;
            }
            return Math.Max(1, Math.Min(level, t.amounts.Count));
        }

        /// <summary>What the drone has been told for one of the three places, in the order in which it is done. Over a War Base for which nothing was chosen it does what it does over the town, and there what is usual.</summary>
        public List<Duty> Duties(Village v, int place) {
            List<Duty> all = new();
            int each = content.drones.carries;
            for (int i = place * each; i < (place + 1) * each && i < v.directives.Count; i++) {
                string chosen = v.directives[i];
                if (chosen != "" && DirectiveLevel(v, chosen) > 0) {
                    all.Add(Told(Directive(chosen).id, DirectiveLevel(v, chosen)));
                }
            }
            if (all.Count == 0 && place == WAR) {
                return Duties(v, HOME);
            }
            if (all.Count == 0 && place == HOME) {
                foreach (Duty one in Usual(1)) {
                    all.Add(Told(one.directive, DirectiveLevel(v, one.directive)));
                }
            }
            return all;
        }

        /// <summary>What a drone does over a town for which nobody has chosen anything.</summary>
        public List<Duty> Usual(int level) {
            List<Duty> all = new();
            foreach (DirectiveDef d in content.drones.directives) {
                if (d.first > 0 && d.side == DEFENCE && all.Count < content.drones.carries) {
                    all.Add(Told(d.id, level));
                }
            }
            return all;
        }

        public static Duty Told(string directive, int level) {
            Duty one = new Duty();
            one.directive = directive;
            one.level = level;
            return one;
        }
    }
}
