package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.DropsDef;
import com.astra.content.Content.EmissaryDef;
import com.astra.content.Content.ItemDef;
import java.util.List;

/**
 * Somebody who brings chests to the town: one for every new age, and some more for newcomers, one after the other. A chest waits
 * on the land, for as long as it takes. What happens here needs no chance, so a device sees an Emissary come at the same moment.
 */
public final class Emissary {
    public static final String DROP = "drop";
    private static final long MINUTE_MS = 60_000L;
    private static final long HOUR_MS = 60 * MINUTE_MS;

    private final Content content;
    private final EmissaryDef def;
    private final VillageRules rules;

    Emissary(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.emissary;
        this.rules = rules;
    }

    /** When somebody arrives who is on the way, or a chest vanishes. */
    long next(Village v) {
        long soonest = v.envoyAt == 0 ? Long.MAX_VALUE : v.envoyAt;
        for (Village.Thing t : v.things) {
            soonest = t.until == 0 ? soonest : Math.min(soonest, t.until);
        }
        return soonest;
    }

    void settle(Village v, long at) {
        if (v.envoyAt > 0 && v.envoyAt <= at) {
            v.envoyAt = 0;
            bring(v, def.visits.get(v.envoys).brings, 0);
        }
        for (int i = v.things.size() - 1; i >= 0; i--) {
            Village.Thing t = v.things.get(i);
            if (t.until > 0 && t.until <= at) {
                v.things.remove(t);
            }
        }
    }

    /** Whether an event that runs until {@code ends} sends another chest now: the first one at once, the next ones after a while, and never too many. */
    public boolean due(Village v, String from, DropsDef d, long ends, long now) {
        int lying = 0;
        for (Village.Thing t : v.things) {
            lying += t.until == ends && t.brings.equals(d.brings) ? 1 : 0;
        }
        return lying < d.most && now >= v.droppedAt.getOrDefault(from, 0L) + d.hours * HOUR_MS;
    }

    /** Only the server knows which events run, so only the server calls this. */
    public void send(Village v, String from, DropsDef d, long ends, long now) {
        if (due(v, from, d, ends, now)) {
            v.droppedAt.put(from, now);
            bring(v, d.brings, ends);
        }
    }

    /** The town was of this age, and may be of a later one now. */
    void greet(Village v, int before, long now) {
        if (before == def.era && rules.era(v) > before && unseen(v)) { // whoever has built nothing new in that age is a newcomer all the same
            invite(v, now);
        }
        for (int era = before + 1; era <= rules.era(v); era++) {
            String welcome = def.ages.get(era - 1);
            if (!welcome.isEmpty()) {
                bring(v, welcome, 0);
            }
        }
    }

    /** A building has been bought. The first one of that age sends the first visitor on his way. */
    void notice(Village v, long now) {
        if (rules.era(v) == def.era && unseen(v)) {
            invite(v, now);
        }
    }

    private boolean unseen(Village v) {
        return v.envoys == 0 && v.envoyAt == 0 && !lies(v, def.visits.get(0).brings);
    }

    private void invite(Village v, long now) {
        v.envoyAt = now + def.visits.get(0).minutes * MINUTE_MS;
    }

    private boolean lies(Village v, String chest) {
        for (Village.Thing t : v.things) {
            if (t.brings.equals(chest)) {
                return true;
            }
        }
        return v.bag.containsKey(chest);
    }

    /** Close to the Town Center. In a town without a free tile it goes to the inventory. */
    private void bring(Village v, String chest, long until) {
        int across = content.rules.gridSize;
        int best = -1;
        int nearest = Integer.MAX_VALUE;
        for (Village.Building b : v.buildings) {
            if (content.building(b.type).category.equals("core")) {
                for (int tile : rules.land.openTiles(v)) {
                    int dx = tile % across - (b.x - 1); // in front of it, where it is seen
                    int dy = tile / across - (b.y - 2);
                    if (dx * dx + dy * dy < nearest) {
                        nearest = dx * dx + dy * dy;
                        best = tile;
                    }
                }
            }
        }
        if (best < 0) {
            v.bag.merge(chest, 1, Integer::sum);
            return;
        }
        Village.Thing drop = new Village.Thing();
        drop.id = v.nextId++;
        drop.kind = DROP;
        drop.x = best % across;
        drop.y = best / across;
        drop.left = 1;
        drop.brings = chest;
        drop.until = until;
        v.things.add(drop);
    }

    /** Takes no citizen and no time. */
    String open(Village v, Village.Thing drop, long now) {
        ItemDef chest = content.item(drop.brings);
        String code = rules.goods.open(v, chest);
        if (code.equals(VillageRules.OK)) {
            v.things.remove(drop);
            opened(v, chest.id, now);
        }
        return code;
    }

    /** Whoever sent this sends the next one, some time after the last chest was opened. */
    void opened(Village v, String chest, long now) {
        List<Content.VisitDef> visits = def.visits;
        if (v.envoys < visits.size() && visits.get(v.envoys).brings.equals(chest)) {
            v.envoys++;
            v.envoyAt = v.envoys < visits.size() ? now + visits.get(v.envoys).minutes * MINUTE_MS : 0;
        }
    }
}
