package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.ExpeditionsDef;
import com.astra.content.Content.FindingDef;
import com.astra.content.Content.PortDef;
import com.astra.content.Content.RewardDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Expeditions: one citizen sails from the Dock, for nothing, and cannot be called back, only brought home sooner. The
 * citizen is free when the time is up; what came with the ship is brought in with a tap.
 */
public final class Voyages {
    public static final String DOCK = "dock";

    private static final long HOUR_MS = 3_600_000L;

    private final Content content;
    private final ExpeditionsDef def;
    private final VillageRules rules;

    Voyages(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.expeditions;
        this.rules = rules;
    }

    private Village.Building dock(Village v) {
        for (Village.Building b : v.buildings) {
            if (b.type.equals(DOCK) && b.level > 0) {
                return b;
            }
        }
        return null;
    }

    public int slots(int level) {
        int n = 0;
        for (int at : def.slotAt) {
            n += at <= level ? 1 : 0;
        }
        return n;
    }

    /** Citizens who are at sea. */
    int away(Village v) {
        int n = 0;
        for (Village.Voyage s : v.voyages) {
            n += s.endsAt > 0 && !s.back ? crew(v) : 0;
        }
        return n;
    }

    /** How many citizens go on an expedition. */
    public int crew(Village v) {
        return Math.max(0, 1 - rules.growth.sum(v, "voyage:citizen", false));
    }

    /** How long this expedition takes. */
    public long takes(Village v, PortDef port) {
        return VillageRules.portion(port.hours * HOUR_MS, 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "voyage:time", false)));
    }

    /** What it brings home. */
    public RewardDef brings(Village v, PortDef port) {
        RewardDef all = rules.goods.richer(port.brings, rules.growth.sum(v, "voyage:loot", false), false);
        all.goods = port.brings.goods + rules.growth.sum(v, "voyage:goods", false);
        return all;
    }

    /** No work on the Dock while somebody is under way. */
    boolean busy(Village v) {
        for (Village.Voyage s : v.voyages) {
            if (s.endsAt > 0 && !s.back) {
                return true;
            }
        }
        return false;
    }

    /** Whether this general is at sea. */
    public boolean has(Village v, String general) {
        for (Village.Voyage s : v.voyages) {
            if (s.endsAt > 0 && !s.back && s.general.equals(general)) {
                return true;
            }
        }
        return false;
    }

    /** When the ship of this slot comes home, 0 if none is under way. */
    long homeAt(Village v, int x) {
        Village.Voyage trip = slot(v, x);
        return trip == null || trip.back ? 0 : trip.endsAt;
    }

    /** It comes home so much sooner, with everybody on board. */
    void sooner(Village v, int x, long ms) {
        Village.Voyage trip = slot(v, x);
        trip.endsAt -= ms;
        if (!trip.general.isEmpty()) {
            v.generals.get(trip.general).restUntil -= ms;
        }
    }

    void settle(Village v, long now) {
        Village.Building dock = dock(v);
        if (dock == null) {
            return;
        }
        while (v.voyages.size() < slots(dock.level)) {
            Village.Voyage fresh = new Village.Voyage();
            fresh.renewAt = dock.since;
            v.voyages.add(fresh);
        }
        for (Village.Voyage s : v.voyages) {
            if (s.endsAt > 0 && s.endsAt <= now) {
                s.back = true;
            }
        }
        while (true) { // in the order in which the offers ran out, so that chance falls the same however often somebody looks
            Village.Voyage due = null;
            for (Village.Voyage s : v.voyages) {
                if (s.endsAt == 0 && s.renewAt <= now && (due == null || s.renewAt < due.renewAt)) {
                    due = s;
                }
            }
            if (due == null) {
                return;
            }
            due.to = draw(v, dock.level);
            due.renewAt += def.offerHours * HOUR_MS;
        }
    }

    /** A destination of this or the last level of the Dock that no other slot shows. */
    private String draw(Village v, int level) {
        if (v.luck == 0) {
            return "";
        }
        List<String> open = new ArrayList<>();
        for (PortDef p : def.ports) {
            boolean shown = false;
            for (Village.Voyage s : v.voyages) {
                shown = shown || s.to.equals(p.id);
            }
            if (!shown && p.dock <= level && p.dock >= level - 1) {
                open.add(p.id);
            }
        }
        return open.get(rules.growth.roll(v, open.size()));
    }

    private Village.Voyage slot(Village v, int x) {
        return x < 0 || x >= v.voyages.size() ? null : v.voyages.get(x);
    }

    /** {@code x} is the slot, {@code target} a general who comes along, or empty. */
    String sail(Village v, Action a, long now) {
        Village.Voyage s = slot(v, a.x);
        PortDef port = s == null ? null : content.port(s.to);
        if (port == null) {
            return VillageRules.BAD_REQUEST;
        }
        Village.Building dock = dock(v);
        if (s.endsAt > 0 || dock.job != null) {
            return VillageRules.BUSY;
        }
        if (!rules.hands(v, crew(v))) {
            return VillageRules.NO_CITIZEN;
        }
        long until = now + takes(v, port);
        if (!a.target.isEmpty()) {
            Village.General g = v.generals.get(a.target);
            if (g == null) {
                return VillageRules.BAD_REQUEST;
            }
            if (dock.level < def.generalAt) {
                return VillageRules.FACILITY_REQUIRED;
            }
            if (g.restUntil > now) {
                return VillageRules.GENERAL_AWAY;
            }
            if (rules.growth.busyWith(v, a.target)) {
                return VillageRules.BUSY;
            }
            g.restUntil = until;
        }
        s.general = a.target;
        s.startedAt = now;
        s.endsAt = until;
        s.back = false;
        v.count("launched", 1);
        return VillageRules.OK;
    }

    /** Brings in what a ship has brought. The next offer is there at once. */
    String unload(Village v, Action a, long now) {
        Village.Voyage trip = slot(v, a.x);
        if (trip == null || trip.endsAt == 0) {
            return VillageRules.NOTHING_THERE;
        }
        if (!trip.back) {
            return VillageRules.NOT_DONE;
        }
        PortDef port = content.port(trip.to);
        if (!rules.goods.fits(v, port.brings)) {
            return VillageRules.CAPACITY;
        }
        v.cargo.clear();
        rules.goods.earn(v, brings(v, port));
        if (!trip.general.isEmpty() && v.luck != 0) {
            RewardDef chest = chest(v, port, v.generals.get(trip.general).level);
            rules.goods.earn(v, rules.goods.richer(chest, rules.growth.sum(v, "voyage:general", false), true));
        }
        v.count("sailed", 1);
        trip.to = "";
        trip.general = "";
        trip.startedAt = 0;
        trip.endsAt = 0;
        trip.back = false;
        trip.renewAt = now;
        settle(v, now);
        return VillageRules.OK;
    }

    /** What a general of this level has found in a port, by chance: the better the general, the more of it. Troop tactics are only found if the Stronghold has room for them. */
    private RewardDef chest(Village v, PortDef port, int level) {
        List<FindingDef> open = new ArrayList<>();
        int weights = 0;
        for (FindingDef f : def.chests.get(port.dock - 1)) {
            if (f.from <= level && rules.goods.fits(v, found(f, level))) {
                open.add(f);
                weights += f.weight;
            }
        }
        int at = rules.growth.roll(v, weights);
        for (FindingDef f : open) {
            if (at < f.weight) {
                return found(f, level);
            }
            at -= f.weight;
        }
        return new RewardDef();
    }

    private RewardDef found(FindingDef f, int level) {
        RewardDef found = new RewardDef();
        int count = (f.plain + f.each * level) / 100;
        if (content.item(f.what) != null || content.tactic(f.what) != null) {
            found.items.put(f.what, count);
        } else {
            found.loot.put(f.what, (long) count);
        }
        return found;
    }

    /** Another offer at once, for Crowns. */
    String nextOffer(Village v, Action a, long now) {
        Village.Voyage s = slot(v, a.x);
        if (s == null) {
            return VillageRules.BAD_REQUEST;
        }
        if (s.endsAt > 0 || rules.shut(v, DOCK)) {
            return VillageRules.BUSY;
        }
        Map<String, Long> price = new TreeMap<>();
        price.put(Goods.CROWNS, (long) def.nextCrowns);
        String gate = rules.pay(v, price, 1);
        if (!gate.equals(VillageRules.OK)) {
            return gate;
        }
        s.renewAt = now;
        settle(v, now);
        return VillageRules.OK;
    }
}
