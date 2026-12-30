package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Layouts: three for the town and three for the War Base. A layout says where each building stands; the buildings and
 * their levels are always those of the town. What is built later is in no layout until somebody places it.
 */
public final class WarBase {
    public static final String POST = "commandpost";
    /** How many layouts there are of each kind. */
    public static final int EACH = 3;
    private static final String HOME = "town";
    private static final String WAR = "war";
    private static final int STEPS = 3;

    private final Content content;
    private final VillageRules rules;

    WarBase(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
    }

    /** The name of a layout: 1 to 3 are those of the town, 4 to 6 those for war. Empty for any other number. */
    public static String nameOf(int slot) {
        return slot < 1 || slot > 2 * EACH ? "" : slot <= EACH ? HOME + slot : WAR + (slot - EACH);
    }

    private static boolean known(String slot) {
        for (int i = 1; i <= 2 * EACH; i++) {
            if (nameOf(i).equals(slot)) {
                return true;
            }
        }
        return false;
    }

    public static boolean forWar(String slot) {
        return slot.startsWith(WAR);
    }

    private String gate(Village v, String slot) {
        return !known(slot) ? VillageRules.BAD_REQUEST : forWar(slot) && !rules.standing(v, POST) ? VillageRules.FACILITY_REQUIRED : VillageRules.OK;
    }

    /** The tile a building stands on and how it is turned, as one number. */
    public int tile(int x, int y, int turn) {
        return (turn * content.rules.gridSize + y) * content.rules.gridSize + x;
    }

    public int tileX(int tile) {
        return tile % content.rules.gridSize;
    }

    public int tileY(int tile) {
        return tile / content.rules.gridSize % content.rules.gridSize;
    }

    public int turnAt(int tile) {
        return tile / content.rules.gridSize / content.rules.gridSize;
    }

    /** What has a place in a layout: roads, trees and mines are nothing to fight for. */
    public boolean belongs(Village.Building b, String slot) {
        return !forWar(slot) || !content.building(b.type).is(Land.YARD);
    }

    /**
     * How strong a War Base is, counted from 0: three steps for each age, by how many of the levels that came with it are built. {@code era} is that of its owner.
     */
    public int strength(List<Content.PlacedDef> layout, int era) {
        long built = 0;
        long all = 0;
        for (Content.PlacedDef p : layout) {
            BuildingDef def = content.building(p.type);
            int before = top(def, era - 1);
            int now = top(def, era);
            built += Math.max(0, Math.min(now, p.level) - before);
            all += now - before;
        }
        int third = all == 0 ? STEPS - 1 : (int) Math.min(STEPS - 1, built * STEPS / all);
        return Math.min(content.alliances.warLoot.size() - 1, (era - 1) * STEPS + third);
    }

    private static int top(BuildingDef def, int era) {
        int level = 0;
        while (level < def.levels.size() && def.at(level + 1).era <= era) {
            level++;
        }
        return level;
    }

    /** Whether a town has a Command Post or is building one: nobody fights in a World War without it. */
    public static boolean ready(Village v) {
        for (Village.Building b : v.buildings) {
            if (b.type.equals(POST)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a building can stand there, among those the layout has already. */
    public boolean free(Village v, TreeMap<Integer, Integer> plan, BuildingDef def, int turn, int x, int y, int except) {
        if (!VillageRules.turnable(def, turn) || !rules.ground(v, def.size, x, y)) {
            return false;
        }
        for (Village.Building b : v.buildings) {
            if (b.id == except || !plan.containsKey(b.id)) {
                continue;
            }
            int spot = plan.get(b.id);
            if (VillageRules.meet(def, turn, x, y, content.building(b.type), turnAt(spot), tileX(spot), tileY(spot))) {
                return false;
            }
        }
        return true;
    }

    /** What stands in the town but not in this layout. */
    public List<Village.Building> missing(Village v, String slot) {
        TreeMap<Integer, Integer> plan = v.plans.get(slot);
        List<Village.Building> open = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            if (belongs(b, slot) && (plan == null || !plan.containsKey(b.id))) {
                open.add(b);
            }
        }
        return open;
    }

    /** {@code target} is the layout; a {@code count} of 0 takes the building out of it. */
    String plan(Village v, Action a) {
        String gate = gate(v, a.target);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        Village.Building b = v.at(a.building);
        if (b == null || !belongs(b, a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        TreeMap<Integer, Integer> plan = v.plans.get(a.target);
        if (plan == null) {
            plan = new TreeMap<>(); // the town gets it only if it takes something
        }
        if (a.count == 0) {
            plan.remove(b.id);
        } else if (free(v, plan, content.building(b.type), a.turn, a.x, a.y, b.id)) {
            plan.put(b.id, tile(a.x, a.y, a.turn));
        } else {
            return VillageRules.NO_ROOM;
        }
        v.plans.put(a.target, plan);
        return VillageRules.OK;
    }

    /** {@code x} says what is copied: 0 the town as it stands, otherwise a layout by its number. No War Base becomes a town. */
    String copyPlan(Village v, Action a) {
        String gate = gate(v, a.target);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        String source = nameOf(a.x);
        if (a.x < 0 || a.x > 2 * EACH || source.equals(a.target) || forWar(source) && !forWar(a.target)) {
            return VillageRules.BAD_REQUEST;
        }
        TreeMap<Integer, Integer> copy = new TreeMap<>();
        if (a.x == 0) {
            for (Village.Building b : v.buildings) {
                if (belongs(b, a.target)) {
                    copy.put(b.id, tile(b.x, b.y, b.turn));
                }
            }
        } else if (v.plans.get(source) == null) {
            return VillageRules.NOTHING_THERE;
        } else {
            for (Map.Entry<Integer, Integer> e : v.plans.get(source).entrySet()) {
                if (belongs(v.at(e.getKey()), a.target)) {
                    copy.put(e.getKey(), e.getValue());
                }
            }
        }
        v.plans.put(a.target, copy);
        return VillageRules.OK;
    }

    String clearPlan(Village v, Action a) {
        String gate = gate(v, a.target);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        v.plans.put(a.target, new TreeMap<>());
        return VillageRules.OK;
    }

    /** A layout for war becomes the War Base; a layout of the town moves every building, if none is missing. */
    String usePlan(Village v, Action a, long now) {
        String gate = gate(v, a.target);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        if (v.plans.get(a.target) == null) {
            return VillageRules.NOTHING_THERE;
        }
        if (forWar(a.target)) {
            v.warPlan = a.target;
            return VillageRules.OK;
        }
        if (missing(v, a.target).size() > 0) {
            return VillageRules.INCOMPLETE;
        }
        rules.moving(v, now, () -> {
            for (Village.Building b : v.buildings) {
                int spot = v.plans.get(a.target).get(b.id);
                b.x = tileX(spot);
                b.y = tileY(spot);
                b.turn = turnAt(spot);
            }
        });
        return VillageRules.OK;
    }

    /** What is taken down is in no layout any more. */
    void forget(Village v, int building) {
        for (TreeMap<Integer, Integer> plan : v.plans.values()) {
            plan.remove(building);
        }
    }

    /** Whether the War Base has a layout of its own. Without a Command Post, or without the Town Center in it, the town fights as it stands. */
    public boolean own(Village v) {
        TreeMap<Integer, Integer> plan = v.plans.get(v.warPlan);
        if (plan == null || !rules.standing(v, POST)) {
            return false;
        }
        for (Village.Building b : v.buildings) {
            BuildingDef d = content.building(b.type);
            if (d.category.equals("core")) {
                return plan.containsKey(b.id);
            }
        }
        return false;
    }

    /** Where a building stands in the War Base, -1 if it is not in it. */
    public int spot(Village v, Village.Building b) {
        if (!own(v)) {
            return tile(b.x, b.y, b.turn);
        }
        TreeMap<Integer, Integer> plan = v.plans.get(v.warPlan);
        return plan.containsKey(b.id) ? plan.get(b.id) : -1;
    }
}
