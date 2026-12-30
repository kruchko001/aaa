package com.astra.rules;

import com.astra.content.Content;
import com.astra.content.Content.AwardDef;
import com.astra.content.Content.CurrencyDef;
import com.astra.content.Content.NamedDef;
import com.astra.content.Content.RaidDef;
import com.astra.content.Content.UnitDef;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.TreeSet;

/** Attacks on other players' towns: what can be taken, what they cost those who defend, how long there is peace afterwards, and what a defender gets. Only the server asks. */
public final class Raids {
    private static final long HOUR_MS = 3_600_000L;

    private final Content content;
    private final RaidDef def;
    private final VillageRules rules;

    public Raids(Content content, VillageRules rules) {
        this.content = content;
        this.def = content.rules.raid;
        this.rules = rules;
    }

    /** What an attacker of that age can take now. */
    public RecordBuilder.Booty booty(Village v, int attacker, long now, SplittableRandom chance) {
        RecordBuilder.Booty booty = new RecordBuilder.Booty();
        int era = rules.era(v);
        int prey = rules.prey(era, attacker);
        booty.stores.putAll(rules.raidable(v, attacker));
        for (NamedDef r : content.resources) {
            Map<Integer, Long> stock = new TreeMap<>();
            long[] lies = rules.lying(v, r.id);
            for (int i = 0; i < lies.length; i++) {
                stock.put(v.buildings.get(i).y * content.rules.gridSize + v.buildings.get(i).x, lies[i]);
            }
            booty.lies.put(r.id, stock);
            Map<Integer, Long> waits = new TreeMap<>();
            long all = 0;
            for (Village.Building b : v.buildings) {
                long ready = b.level > 0 && r.id.equals(content.building(b.type).at(b.level).produces) ? rules.waiting(v, b, now) : 0;
                if (ready > 0) {
                    waits.put(b.y * content.rules.gridSize + b.x, ready);
                    all += ready;
                }
            }
            long open = Math.min(rules.limit(v, r.id), rules.hidden(v, all * def.waitingOf(r.id, era) / 100 * prey / 100));
            for (Map.Entry<Integer, Long> e : waits.entrySet()) {
                booty.outside.put(e.getKey(), open * e.getValue() / all);
            }
            long won = v.warLoot.getOrDefault(r.id, 0L) * def.posted.get(era - 1) / 100 * prey / 100;
            booty.posted.put(r.id, Math.min(rules.limit(v, r.id), rules.hidden(v, won)));
        }
        List<String> goods = new ArrayList<>();
        for (CurrencyDef c : content.currencies) {
            for (long i = 0; c.good && i < v.amount(c.id); i++) {
                goods.add(c.id);
            }
        }
        if (!goods.isEmpty() && rules.best(v, Depot.STOREHOUSE) > 0) {
            int count = Math.min(def.goodsMost, Math.max(1, goods.size() * def.goods * prey / 10_000));
            for (int i = 0; i < count && !goods.isEmpty(); i++) {
                booty.goods.add(goods.remove(chance.nextInt(goods.size())));
            }
        }
        return booty;
    }

    /** What lies in a War Base of that age. It is the same for every attack: nothing of it belongs to its owner. */
    public RecordBuilder.Booty warBooty(List<Content.PlacedDef> layout, int era, int attacker) {
        RecordBuilder.Booty booty = new RecordBuilder.Booty();
        for (NamedDef r : content.resources) {
            long all = def.bounty(r.id, content.rules.mostStars(), era, era) * content.alliances.warBooty / 100 * rules.prey(era, attacker) / 100;
            all = Math.min(def.mostOf(r.id, era), all);
            List<Integer> fields = new ArrayList<>();
            for (Content.PlacedDef p : layout) {
                if (r.id.equals(content.building(p.type).at(p.level).produces)) {
                    fields.add(p.y * content.rules.gridSize + p.x);
                }
            }
            long stored = fields.isEmpty() ? all : all * content.alliances.warStored / 100;
            booty.stores.put(r.id, stored);
            for (int field : fields) {
                booty.outside.put(field, (all - stored) / fields.size());
            }
        }
        return booty;
    }

    /** Takes from the town what the battle came to, but never more than is still there. Returns what it was, trade goods among it. */
    public TreeMap<String, Long> take(Village v, Battle battle, long now) {
        TreeMap<String, Long> taken = new TreeMap<>();
        BattleResult result = battle.result();
        for (int k = 0; k < content.resources.size(); k++) {
            String r = content.resources.get(k).id;
            long outside = 0;
            long fields = 0;
            long posted = 0;
            for (Battle.Structure s : battle.structures) {
                if (r.equals(content.building(s.stat.type).at(s.stat.level).produces)) {
                    long lost = battle.taken(s, k);
                    fields += lost;
                    outside += rob(v, s.stat, lost, now);
                } else if (s.stat.type.equals(WarBase.POST)) {
                    posted += battle.taken(s, k);
                }
            }
            long stores = Math.min(result.loot[k] - fields - posted, v.amount(r));
            v.resources.put(r, v.amount(r) - stores);
            long won = Math.min(posted, v.warLoot.getOrDefault(r, 0L));
            if (won > 0) {
                v.warLoot.put(r, v.warLoot.get(r) - won);
            }
            taken.put(r, stores + outside + won);
        }
        for (int i = 0; i < result.wares; i++) {
            String good = battle.record.wares.get(i);
            if (v.amount(good) > 0) {
                v.resources.put(good, v.amount(good) - 1);
                taken.merge(good, 1L, Long::sum);
            }
        }
        return taken;
    }

    /** Whoever brings down the Manufactory and wins enough stars carries off part of the materials that wait in it. Returns what is lost, which is more. */
    public TreeMap<String, Long> plunder(Village v, Battle battle, TreeMap<String, Long> won, long now) {
        boolean open = battle.result().stars >= content.manufactory.lootStars && battle.fallen().containsKey(Growth.MANUFACTORY);
        return open ? rules.manufactory.rob(v, won, now) : new TreeMap<>();
    }

    /** From what waits in the building that stands there now. */
    private long rob(Village v, BattleRecord.StructureStat where, long amount, long now) {
        for (Village.Building b : v.buildings) {
            if (b.x == where.x && b.y == where.y && b.type.equals(where.type)) {
                long waits = rules.waiting(v, b, now);
                long lost = Math.min(amount, waits);
                if (lost > 0) {
                    rules.leave(v, b, waits - lost, now);
                }
                return lost;
            }
        }
        return 0;
    }

    /** What the battle has cost those who defended the town at home: generals rest for as long as their wounds ask for, and donated troops who came out are used up. */
    public void defended(Village v, Battle battle, long now) {
        boolean ready = rules.growth.sum(v, Goods.REARM, false) > 0;
        for (int i = 0; i < battle.structures.size(); i++) {
            Battle.Structure s = battle.structures.get(i);
            if (s.sprung && !ready) {
                spring(v, s.stat);
            }
            List<BattleRecord.GuardGroup> groups = battle.structures.get(i).stat.guards;
            for (int k = 0; k < groups.size(); k++) {
                BattleRecord.GuardGroup g = groups.get(k);
                int out = g.role.isEmpty() ? 0 : battle.cameOut(i, k);
                BattleRecord.UnitStat who = battle.record.unitStats.get(g.stat);
                if (out > 0 && g.role.equals(RecordBuilder.GENERAL)) {
                    wound(v, who.type, battle.vigour(g.stat), content.growth.rest.own.getOrDefault(who.type, content.growth.rest.defenceSeconds), now);
                } else if (out > 0 && g.role.equals(RecordBuilder.DONATED)) {
                    spend(v, who.type, who.level, g.nation, out);
                }
            }
        }
    }

    /** The Blessings of the defender have served in one more attack. The last thing of all: they work until everything is settled. */
    public void served(Village v, Battle battle, long now) {
        boolean sprung = false;
        for (Battle.Structure s : battle.structures) {
            sprung = sprung || s.sprung;
        }
        rules.goods.defended(v, suffered(battle), sprung, now);
    }

    /** Whether an attack was bad enough to count for the Blessings of the town. */
    private boolean suffered(Battle battle) {
        return battle.percent() > def.refundPercent;
    }

    /** And those of the attacker: it depends on who came onto the field. */
    public void attacked(Village v, Battle battle, long now) {
        TreeSet<String> came = new TreeSet<>();
        for (Battle.Unit u : battle.units) {
            UnitDef who = content.unit(u.stat.type);
            if (who != null && (u.turnedUntil > 0 ? 1 - u.side : u.side) == Battle.ATTACKER) {
                came.addAll(Growth.wordsFor(who));
            }
        }
        rules.goods.attacked(v, came, now);
    }

    private static void spring(Village v, BattleRecord.StructureStat where) {
        for (Village.Building b : v.buildings) {
            b.sprung = b.sprung || b.x == where.x && b.y == where.y && b.type.equals(where.type);
        }
    }

    /** How long this general rests after an attack at the most. */
    public int restAfterAttack(String general) {
        return content.growth.rest.own.getOrDefault(general, content.growth.rest.attackSeconds);
    }

    /**
     * A general comes back from every battle and rests: so many seconds with no hitpoints left. What has been learned makes that shorter, first in percent and then
     * by whole hours. For whoever has some hitpoints left, as large a part of the time that nothing has made shorter is over already.
     */
    public void wound(Village v, String general, int left, int seconds, long now) {
        Village.General g = v.generals.get(general);
        if (g != null) {
            long rest = VillageRules.portion(1000L * seconds, 100 - Math.min(Growth.MOST_OFF, rules.growth.sum(v, "rest:generals", false))) - HOUR_MS * rules.growth.sum(v, "rest:hours", false);
            g.restUntil = left == 100 ? 0 : now + Math.max(0, rest - 10L * seconds * left);
        }
    }

    private static void spend(Village v, String unit, int level, String nation, int count) {
        for (int i = v.guests.size() - 1; i >= 0 && count > 0; i--) {
            Village.Guest g = v.guests.get(i);
            if (g.unit.equals(unit) && g.level == level && g.nation.equals(nation)) {
                int gone = Math.min(count, g.count);
                g.count -= gone;
                count -= gone;
                if (g.count == 0) {
                    v.guests.remove(i);
                }
            }
        }
    }

    /** Peace after an attack that went so well: the best of the three steps counts. 0 if it reached none. */
    public long peaceMs(Village v, BattleResult r) {
        int hours = r.coreFelled ? def.coreHours + rules.growth.sum(v, "treaty:minor", false) : 0;
        hours = r.percent >= 50 ? Math.max(hours, def.halfHours + rules.growth.sum(v, "treaty:major", false)) : hours;
        hours = r.percent == 100 ? Math.max(hours, def.allHours + rules.growth.sum(v, "treaty:most", false)) : hours;
        return hours * HOUR_MS;
    }

    /** Peace nobody is told of, for a town that has suffered but not enough for more. */
    public long quietMs(BattleResult r) {
        return r.percent > def.quietPercent ? def.quietHours * HOUR_MS : 0;
    }

    /** What the defender can claim: Crowns for attackers beaten, and what the Storage Blessing or their nation brings back. */
    public TreeMap<String, Long> award(Village v, Battle battle, Map<String, Long> stolen) {
        TreeMap<String, Long> award = new TreeMap<>();
        for (AwardDef a : def.awards) {
            if (battle.beaten() >= a.beaten) {
                award.put(Goods.CROWNS, (long) a.crowns);
            }
        }
        int back = Math.min(Growth.MOST_OFF, rules.bonus(v.nation, VillageRules.STOLEN) + (suffered(battle) ? rules.growth.sum(v, "refund", false) : 0));
        for (NamedDef r : content.resources) {
            long amount = stolen.getOrDefault(r.id, 0L) * back / 100;
            if (amount > 0) {
                award.put(r.id, amount);
            }
        }
        return award;
    }
}
