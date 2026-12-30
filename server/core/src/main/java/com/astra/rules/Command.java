package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuffDef;
import com.astra.content.Content.CommanderDef;
import com.astra.content.Content.DetachmentsDef;
import com.astra.content.Content.DirectiveDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.UnitDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How an army is led: loadouts of detachments with commanders in front, the directives of the drone, and the order in
 * which everybody marches out.
 */
public final class Command {
    /** Commanders are taught in the Castle, but their lessons do not keep the generals waiting. */
    public static final String LESSON = "commander";
    /** Its rockets are tactics that nobody has to train. */
    public static final String SILO = "missilesilo";
    public static final String DRONES = "dronefactory";
    public static final String ACADEMY = "waracademy";
    public static final String ATTACK = "attack";
    public static final String DEFENCE = "defence";
    private static final String AIRSTRIP = "airstrip";

    /** The three places for which directives are chosen: an attack, the town, and its War Base. */
    public static final int AWAY = 0;
    public static final int HOME = 1;
    public static final int WAR = 2;

    /** A directive with the level it has. */
    public static final class Duty {
        public String directive = "";
        public int level;
    }

    /** Troops or a tactic in a battle: what it is, how many, and in which detachment, 0 for none. */
    public static final class Levy {
        public String item = "";
        public int count;
        public int detachment;
    }

    private final Content content;
    private final DetachmentsDef def;
    private final VillageRules rules;

    Command(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.rules.detachments;
        this.rules = rules;
    }

    // ------------------------------------------------------------------ detachments

    /** So much room the troops of one detachment can take, all of them together. Planes have their own room and are in none. */
    public int roomOf(Village v) {
        return rules.capacity(v, "barracks") * def.percent / 100;
    }

    /** So many of these can be in this detachment beside whoever else is in it. */
    public int mostOf(Village v, int number, UnitDef u) {
        int room = roomOf(v);
        if (number < v.detachments.size()) {
            for (Map.Entry<String, Integer> e : v.detachments.get(number).troops.entrySet()) {
                room -= e.getKey().equals(u.id) ? 0 : Math.min(fitting(v, e.getKey(), room), e.getValue()) * rules.spaceOf(v, e.getKey());
            }
        }
        return fitting(v, u.id, room);
    }

    /** So many of a kind find a place in so much room of a detachment. */
    public int fitting(Village v, String unit, int room) {
        return content.unit(unit).facility.equals(AIRSTRIP) ? 0 : room / rules.spaceOf(v, unit);
    }

    /** One detachment of a loadout, or null while nobody has put it together. All of them count from 0. */
    public Village.Detachment detachment(Village v, int loadout, int number) {
        int at = loadout * def.each + number;
        return at < v.detachments.size() ? v.detachments.get(at) : null;
    }

    private String gate(Village v, int at) {
        if (at < 0 || at >= def.sets * def.each) {
            return VillageRules.BAD_REQUEST;
        }
        if (rules.era(v) < def.era) {
            return VillageRules.ERA_REQUIRED;
        }
        return VillageRules.OK;
    }

    /** The detachment with this number. All of them are made as soon as one is needed. */
    private Village.Detachment slot(Village v, int number) {
        while (v.detachments.size() < def.sets * def.each) {
            v.detachments.add(new Village.Detachment());
        }
        return v.detachments.get(number);
    }

    /** {@code building} is the number of the detachment over all loadouts, {@code target} the unit, {@code count} how many are wanted: 0 for none. */
    String detach(Village v, Action a) {
        UnitDef u = content.unit(a.target);
        if (u == null || !u.trainable || a.count < 0) {
            return VillageRules.BAD_REQUEST;
        }
        String gate = gate(v, a.building);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (a.count > 0 && u.era > rules.era(v)) {
            return VillageRules.ERA_REQUIRED;
        }
        if (a.count > 0 && !rules.knows(v, u)) {
            return VillageRules.FACILITY_REQUIRED;
        }
        if (a.count > 0 && a.building < v.detachments.size() && !v.detachments.get(a.building).troops.containsKey(u.id)
                && v.detachments.get(a.building).troops.size() >= def.kinds) {
            return VillageRules.LIMIT_REACHED;
        }
        int before = a.building < v.detachments.size() ? v.detachments.get(a.building).troops.getOrDefault(u.id, 0) : 0;
        if (a.count > before && a.count > mostOf(v, a.building, u)) { // whoever has too many of them can always do with fewer
            return VillageRules.CAPACITY;
        }
        Village.Detachment d = slot(v, a.building);
        if (a.count == 0) {
            d.troops.remove(u.id);
        } else {
            d.troops.put(u.id, a.count);
        }
        return VillageRules.OK;
    }

    /** {@code target} leads this detachment from now on, and no other one of the same loadout; empty for nobody. A general leads it whenever he rides along. */
    String appoint(Village v, Action a) {
        if (!a.target.isEmpty() && !v.commanders.containsKey(a.target) && !v.generals.containsKey(a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        String gate = gate(v, a.building);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        int first = a.building / def.each * def.each;
        for (int i = first; i < first + def.each; i++) {
            Village.Detachment d = slot(v, i);
            if (i == a.building) {
                d.leader = a.target;
            } else if (d.leader.equals(a.target)) {
                d.leader = "";
            }
        }
        return VillageRules.OK;
    }

    /** {@code x} is the loadout for the next attacks. */
    String loadout(Village v, Action a) {
        if (a.x < 0 || a.x >= def.sets) {
            return VillageRules.BAD_REQUEST;
        }
        v.loadout = a.x;
        return VillageRules.OK;
    }

    /** What a commander of this level adds of one kind: "rally", "own:x" for the commander alone, "detachment:x" for all who follow. */
    public int buff(String commander, int level, String kind) {
        CommanderDef c = content.commander(commander);
        int total = 0;
        if (c != null) {
            for (BuffDef b : c.gives) {
                total += b.level <= level && b.kind.equals(kind) ? b.amount : 0;
            }
        }
        return total;
    }

    /**
     * Everything the attacker brings: the detachments of the chosen loadout, then everybody else in the order of the game data, and tactics last. Every commander
     * comes along, and whichever generals ride: in front of a detachment, or beside all of them.
     * Whoever finds no room in a detachment marches beside it, so a town that has put too many into one, or planes, leaves nobody at home.
     */
    public List<Levy> army(Village v) {
        List<Levy> all = new ArrayList<>();
        TreeMap<String, Integer> sent = new TreeMap<>();
        List<String> riders = rules.growth.riders(v);
        for (int i = 0; i < def.each; i++) {
            Village.Detachment d = detachment(v, v.loadout, i);
            if (d == null) {
                continue;
            }
            if (v.commanders.containsKey(d.leader) || riders.contains(d.leader)) {
                sent.put(d.leader, 1);
                all.add(called(d.leader, 1, i + 1));
            }
            int room = roomOf(v);
            for (Map.Entry<String, Integer> e : d.troops.entrySet()) {
                int there = Math.min(Math.min(e.getValue(), fitting(v, e.getKey(), room)), v.inStock(e.getKey()) - sent.getOrDefault(e.getKey(), 0));
                if (there > 0) {
                    room -= there * rules.spaceOf(v, e.getKey());
                    sent.merge(e.getKey(), there, Integer::sum);
                    all.add(called(e.getKey(), there, i + 1));
                }
            }
        }
        for (UnitDef u : content.units) {
            int there = (v.commanders.containsKey(u.id) || riders.contains(u.id) ? 1 : v.inStock(u.id)) - sent.getOrDefault(u.id, 0);
            if (there > 0) {
                all.add(called(u.id, there, 0));
            }
        }
        for (TacticDef t : content.tactics) {
            int there = t.facility.equals(SILO) ? missiles(v, false) : v.inStock(t.id);
            if (there > 0) {
                all.add(called(t.id, there, 0));
            }
        }
        return all;
    }

    /** How many rockets stand ready for a battle. The next one finds as many again. */
    public int missiles(Village v, boolean war) {
        if (!rules.standing(v, SILO)) {
            return 0;
        }
        int age = content.building(SILO).at(Math.max(1, rules.best(v, SILO))).era;
        for (TacticDef t : content.tactics) {
            if (t.facility.equals(SILO) && t.eras.get(0) > age) { // the first levels of a Silo only defend
                return 0;
            }
        }
        return 1 + rules.growth.sum(v, "missiles", war);
    }

    private static Levy called(String item, int count, int detachment) {
        Levy one = new Levy();
        one.item = item;
        one.count = count;
        one.detachment = detachment;
        return one;
    }

    // ------------------------------------------------------------------ the drone

    /** {@code x} counts the places: first those for an attack, then those for the town, then those for its War Base. {@code target} is the directive, empty for none. */
    String direct(Village v, Action a) {
        DirectiveDef d = directive(a.target);
        int each = content.drones.carries;
        String side = a.x < each ? ATTACK : DEFENCE;
        if (a.x < 0 || a.x >= 3 * each || !a.target.isEmpty() && (d == null || !d.side.equals(side) || d.charged == (content.item(a.target) == null))) {
            return VillageRules.BAD_REQUEST;
        }
        if (!rules.standing(v, DRONES) || d != null && directiveLevel(v, a.target) == 0) {
            return VillageRules.FACILITY_REQUIRED;
        }
        while (v.directives.size() < 3 * each) {
            v.directives.add("");
        }
        int first = a.x / each * each;
        for (int i = first; i < first + each; i++) {
            if (!a.target.isEmpty() && v.directives.get(i).equals(a.target)) { // whatever was in the other place comes here
                v.directives.set(i, v.directives.get(a.x));
            }
        }
        v.directives.set(a.x, a.target);
        return VillageRules.OK;
    }

    /** What was chosen: a directive by its own id, or a Charged one by the id of the item that holds its charges. */
    public DirectiveDef directive(String chosen) {
        Content.ItemDef item = content.item(chosen);
        return content.directive(item == null ? chosen : item.directive);
    }

    /** How many battles a Charged Directive lasts; -1 for one that has been learned. */
    public int chargesOf(Village v, String chosen) {
        return content.item(chosen) == null ? -1 : v.bag.getOrDefault(chosen, 0);
    }

    /** The drone flew in a battle: each Charged Directive that it had lost one charge, and is gone with the last one. */
    public void discharge(Village v, List<Duty> used) {
        for (Duty one : used) {
            String item = one.directive + "-" + one.level;
            DirectiveDef d = content.directive(one.directive);
            if (d == null || !d.charged || v.bag.getOrDefault(item, 0) == 0) {
                continue;
            }
            Haste.take(v, item, 1);
            if (v.bag.getOrDefault(item, 0) == 0) {
                for (int i = 0; i < v.directives.size(); i++) {
                    if (v.directives.get(i).equals(item)) {
                        v.directives.set(i, "");
                    }
                }
            }
        }
    }

    /** Some directives come with the Drone Factory; everything else about them is learned, but Charged ones have to be found. 0: this one is not known yet. */
    public int directiveLevel(Village v, String directive) {
        Content.ItemDef item = content.item(directive);
        if (item != null) {
            return v.bag.getOrDefault(directive, 0) == 0 ? 0 : item.rarity;
        }
        return content.directive(directive).first + v.learned.getOrDefault(directive, 0);
    }

    /** How good a tactic is: what has been learned of it, or what the age of the town allows. */
    public int tacticLevel(Village v, TacticDef t) {
        if (t.facility.equals(ACADEMY)) {
            return Math.min(t.amounts.size(), 1 + v.learned.getOrDefault(t.id, 0));
        }
        int era = t.facility.equals(SILO) ? content.building(SILO).at(Math.max(1, rules.best(v, SILO))).era : rules.era(v);
        int level = 0;
        for (int from : t.eras) {
            level += from <= era ? 1 : 0;
        }
        return Math.max(1, Math.min(level, t.amounts.size()));
    }

    /** What the drone has been told for one of the three places, in the order in which it is done. Over a War Base for which nothing was chosen it does what it does over the town, and there what is usual. */
    public List<Duty> duties(Village v, int place) {
        List<Duty> all = new ArrayList<>();
        int each = content.drones.carries;
        for (int i = place * each; i < (place + 1) * each && i < v.directives.size(); i++) {
            String chosen = v.directives.get(i);
            if (!chosen.isEmpty() && directiveLevel(v, chosen) > 0) {
                all.add(told(directive(chosen).id, directiveLevel(v, chosen)));
            }
        }
        if (all.isEmpty() && place == WAR) {
            return duties(v, HOME);
        }
        if (all.isEmpty() && place == HOME) {
            for (Duty one : usual(1)) {
                all.add(told(one.directive, directiveLevel(v, one.directive)));
            }
        }
        return all;
    }

    /** What a drone does over a town for which nobody has chosen anything. */
    public List<Duty> usual(int level) {
        List<Duty> all = new ArrayList<>();
        for (DirectiveDef d : content.drones.directives) {
            if (d.first > 0 && d.side.equals(DEFENCE) && all.size() < content.drones.carries) {
                all.add(told(d.id, level));
            }
        }
        return all;
    }

    public static Duty told(String directive, int level) {
        Duty one = new Duty();
        one.directive = directive;
        one.level = level;
        return one;
    }
}
