package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.BuildingDef;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Up to schema 9 many buildings covered less ground than they do now. Whatever has grown keeps its middle where it was, and what has no room there any longer moves to the
 * nearest place that is free: the largest first, walls, roads and traps last. The same is done with every layout of the town.
 */
final class NewSizes {
    private static final Map<String, Integer> BEFORE = Map.ofEntries(Map.entry("towncenter", 4), Map.entry("oilwell", 3), Map.entry("barracks", 3), Map.entry("factory", 3),
            Map.entry("airstrip", 4), Map.entry("waracademy", 2), Map.entry("commandpost", 2), Map.entry("tower", 2), Map.entry("garrison", 2), Map.entry("catapult", 2),
            Map.entry("stables", 2), Map.entry("redoubt", 2), Map.entry("rocketarsenal", 2), Map.entry("airdefense", 2), Map.entry("missilesilo", 2), Map.entry("dock", 4),
            Map.entry("councilchambers", 4), Map.entry("castle", 3), Map.entry("museum", 4), Map.entry("petroleumreserve", 3));
    private static final int WONDER_BEFORE = 4;

    private final Content content;
    private final VillageRules rules;
    private final int across;

    NewSizes(Content content, VillageRules rules) {
        this.content = content;
        this.rules = rules;
        this.across = content.rules.gridSize;
    }

    /** One of those who have to find a place. */
    private static final class Spot {
        int id;
        BuildingDef def;
        int x;
        int y;
        int turn;
        /** It covers as much as before: it stays, even where the land does not belong to the town, as some trees do. */
        boolean same;
    }

    void bringUpToDate(Village v) {
        List<Spot> town = new ArrayList<>();
        for (Village.Building b : v.buildings) {
            town.add(spot(b, b.x, b.y, b.turn));
        }
        settle(v, town);
        for (Spot s : town) {
            Village.Building b = v.at(s.id);
            b.x = s.x;
            b.y = s.y;
        }
        rules.land.makeRoom(v);
        for (TreeMap<Integer, Integer> plan : v.plans.values()) {
            List<Spot> layout = new ArrayList<>();
            for (Map.Entry<Integer, Integer> e : plan.entrySet()) {
                Village.Building b = v.at(e.getKey());
                if (b != null) {
                    int tile = e.getValue();
                    layout.add(spot(b, rules.warBase.tileX(tile), rules.warBase.tileY(tile), rules.warBase.turnAt(tile)));
                }
            }
            settle(v, layout);
            for (Spot s : layout) {
                plan.put(s.id, rules.warBase.tile(s.x, s.y, s.turn));
            }
        }
    }

    private Spot spot(Village.Building b, int x, int y, int turn) {
        Spot s = new Spot();
        s.id = b.id;
        s.def = content.building(b.type);
        int grown = s.def.size - (s.def.group > 0 ? WONDER_BEFORE : BEFORE.getOrDefault(b.type, s.def.size));
        s.x = x - Math.floorDiv(grown, 2);
        s.y = y - Math.floorDiv(grown, 2);
        s.turn = turn;
        s.same = grown == 0;
        return s;
    }

    private void settle(Village v, List<Spot> all) {
        List<Spot> order = new ArrayList<>(all);
        order.sort(Comparator.comparing((Spot s) -> !s.def.category.equals("core")).thenComparing(s -> -s.def.size).thenComparing(s -> s.def.is("road")).thenComparing(s -> s.id));
        boolean[] taken = new boolean[across * across];
        for (Spot s : order) {
            int best = -1;
            int nearest = Integer.MAX_VALUE;
            for (int y = 0; y < across; y++) {
                for (int x = 0; x < across; x++) {
                    int far = (x - s.x) * (x - s.x) + (y - s.y) * (y - s.y);
                    if (far < nearest && fits(v, s, taken, x, y)) {
                        nearest = far;
                        best = y * across + x;
                    }
                }
            }
            if (best < 0) { // there is always more land than buildings; if not, it stays, and its owner can move it
                continue;
            }
            s.x = best % across;
            s.y = best / across;
            for (int i = 0; i < s.def.size * s.def.size; i++) {
                if (s.def.covers(s.turn, i % s.def.size, i / s.def.size)) {
                    taken[(s.y + i / s.def.size) * across + s.x + i % s.def.size] = true;
                }
            }
        }
    }

    private boolean fits(Village v, Spot s, boolean[] taken, int x, int y) {
        if (!(s.same && x == s.x && y == s.y) && !rules.ground(v, s.def.size, x, y)) {
            return false;
        }
        for (int i = 0; i < s.def.size * s.def.size; i++) {
            if (s.def.covers(s.turn, i % s.def.size, i / s.def.size) && taken[(y + i / s.def.size) * across + x + i % s.def.size]) {
                return false;
            }
        }
        return true;
    }
}
