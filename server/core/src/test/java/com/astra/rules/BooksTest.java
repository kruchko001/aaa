package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.any;
import static com.astra.rules.VillageRulesTest.place;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Keeps the books of towns in which everything happens at once: nothing comes from nowhere, nothing gets lost, and it never matters how often somebody looks. */
class BooksTest {
    static final long HOUR = 3_600_000L;
    static final long DAY = 24 * HOUR;

    /** What was found, by what it is about: how often, and the first time. */
    final TreeMap<String, String> found = new TreeMap<>();
    final TreeMap<String, Integer> often = new TreeMap<>();
    final TreeMap<String, Integer> done = new TreeMap<>();

    static int size(String name, int usual) {
        String said = System.getenv(name);
        return said == null ? usual : Integer.parseInt(said);
    }

    void note(String what, String where) {
        found.putIfAbsent(what, where);
        often.merge(what, 1, Integer::sum);
    }

    void end(String name) {
        StringBuilder s = new StringBuilder();
        found.forEach((k, w) -> s.append(k).append("  x").append(often.get(k)).append("   first: ").append(w).append('\n'));
        String out = System.getProperty("books.out", System.getenv().getOrDefault("BOOKS_OUT", ""));
        if (!out.isEmpty()) {
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of(out, name + ".txt"), "done " + done + "\n\n" + s);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        assertTrue(found.isEmpty(), s::toString);
    }

    // ------------------------------------------------------------------ towns

    static String text(Village v) {
        try {
            return Golden.JSON.writeValueAsString(v);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Village copy(Village v) {
        try {
            return Golden.JSON.readValue(text(v), Village.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void differ(JsonNode a, JsonNode b, String path, List<String> all) {
        if (a == null || b == null) {
            all.add(path + ": " + a + " / " + b);
        } else if (a.isObject() && b.isObject()) {
            TreeSet<String> names = new TreeSet<>();
            for (Iterator<String> i = a.fieldNames(); i.hasNext();) {
                names.add(i.next());
            }
            for (Iterator<String> i = b.fieldNames(); i.hasNext();) {
                names.add(i.next());
            }
            names.forEach(n -> differ(a.get(n), b.get(n), path + "." + n, all));
        } else if (a.isArray() && b.isArray() && a.size() == b.size()) {
            for (int i = 0; i < a.size(); i++) {
                differ(a.get(i), b.get(i), path + "[" + i + "]", all);
            }
        } else if (!a.equals(b)) {
            all.add(path + ": " + a + " / " + b);
        }
    }

    static List<String> differ(Village a, Village b) {
        List<String> all = new ArrayList<>();
        String one = text(a);
        String two = text(b);
        if (!one.equals(two)) {
            try {
                differ(Golden.JSON.readTree(one), Golden.JSON.readTree(two), "", all);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return all;
    }

    static Village town(int seed) {
        Random r = new Random(seed * 77L);
        int era = 3 + seed % 16;
        Village v = seed % 11 == 10 ? Village.create(CONTENT, T0) : seed % 5 == 4 ? VillageRulesTest.impatient(VillageRulesTest.living(era)) : seed % 7 == 6 ? VillageRulesTest.young() : VillageRulesTest.living(era);
        v.nation = seed % 3 == 0 ? "" : any(r, CONTENT.nations).id;
        v.luck = 1000 + seed;
        for (Village.Building b : v.buildings) { // something is left to do
            if (!CONTENT.building(b.type).category.equals("core") && CONTENT.building(b.type).group == 0 && !CONTENT.building(b.type).is(Land.YARD) && b.level > 1 && r.nextInt(3) > 0) {
                b.level = Math.max(1, b.level - r.nextInt(3));
            }
        }
        for (Content.SubjectDef s : CONTENT.growth.subjects) {
            if (r.nextInt(3) > 0 && RULES.growth.most(s.id) > 0 && RULES.growth.lessonEra(s.id, 1) <= RULES.era(v)) {
                int n = r.nextInt(RULES.growth.most(s.id) + 1);
                while (n > 0 && RULES.growth.lessonEra(s.id, n) > RULES.era(v)) {
                    n--;
                }
                if (n > 0) {
                    v.learned.put(s.id, n);
                }
            }
        }
        v.desks.addAll(r.nextBoolean() ? List.of("library", "university", "blacksmith") : List.of());
        for (String wonder : wonders(RULES.era(v), r)) {
            VillageRulesTest.stand(v, wonder, CONTENT.building(wonder).levels.size());
        }
        fill(v, r);
        RULES.settle(v, T0);
        v.luck = size("BOOKS_DEVICE", 0) > 0 ? 0 : v.luck; // a device does not know the luck of its town
        return v;
    }

    static List<String> wonders(int era, Random r) {
        List<String> all = new ArrayList<>();
        TreeSet<Integer> groups = new TreeSet<>();
        List<Content.BuildingDef> open = new ArrayList<>(CONTENT.buildings.stream().filter(b -> b.group > 0 && b.at(1).era <= era).toList());
        java.util.Collections.shuffle(open, r);
        for (Content.BuildingDef d : open) {
            if (groups.add(d.group) && r.nextInt(4) > 0) {
                all.add(d.id);
            }
        }
        return all;
    }

    /** As much of everything as the town can have, or less. */
    static void fill(Village v, Random r) {
        for (Content.NamedDef n : CONTENT.resources) {
            v.resources.put(n.id, RULES.storage(v, n.id) * (r.nextInt(5) == 0 ? 100 : 30 + r.nextInt(70)) / 100 * (CONTENT.common(n.id) ? size("BOOKS_RICH", 1) : 1));
        }
        v.resources.put("crowns", 200_000L);
        v.resources.put("fragments", 60_000L);
        v.resources.put("blueprints", 60_000L);
        v.resources.put("sapphires", 0L + r.nextInt((int) RULES.storage(v, "sapphires") + 1));
        CONTENT.currencies.stream().filter(c -> c.good).forEach(c -> v.resources.put(c.id, (long) r.nextInt(60)));
        CONTENT.manufactory.materials.forEach(m -> v.resources.put(m.id, 10_000L + r.nextInt(9_000)));
        for (Content.ItemDef i : CONTENT.items) {
            if (r.nextInt(3) == 0) {
                v.bag.merge(i.id, 1 + r.nextInt(3), Math::max);
            }
        }
        v.bag.remove(CONTENT.events.passItem);
    }

    // ------------------------------------------------------------------ what a player does

    static Action start(Village v, Random r, long now) {
        List<Village.Building> idle = v.buildings.stream().filter(b -> b.job == null && b.level < CONTENT.building(b.type).levels.size() && !CONTENT.building(b.type).is("wall")
                && CONTENT.building(b.type).at(b.level + 1).era <= RULES.era(v) && !CONTENT.building(b.type).category.equals("core")).toList();
        List<Village.Building> yards = v.buildings.stream().filter(b -> CONTENT.thing(b.type) != null).toList();
        switch (r.nextInt(16)) {
            case 0, 1, 2, 3:
                return act("upgrade", "", idle.isEmpty() ? 1 : any(r, idle).id, 0, 0, 1);
            case 4:
                List<Content.BuildingDef> can = CONTENT.buildings.stream().filter(d -> d.at(1).era <= RULES.era(v)).toList();
                return placed(v, any(r, can.isEmpty() ? CONTENT.buildings : can).id);
            case 5:
                List<Integer> plots = new ArrayList<>();
                for (int p = 0; p < 100; p++) {
                    if (RULES.canClear(v, p)) {
                        plots.add(p);
                    }
                }
                return act("land", "", 0, plots.isEmpty() ? 0 : any(r, plots), 0, 1);
            case 6:
                return yards.isEmpty() ? act("toll", "", 0, 0, 0, 1) : act("work", "", any(r, yards).id, 0, 0, 1);
            case 7:
                return act("work", "", 0, v.things.isEmpty() ? 7 : any(r, v.things).id, 0, 1);
            case 8, 9:
                List<Content.SubjectDef> open = CONTENT.growth.subjects.stream().filter(s -> RULES.growth.lessonGate(v, s.id).equals("OK")).toList();
                return act("learn", open.isEmpty() ? "alexander" : any(r, open).id, 0, 0, 0, 1);
            case 10:
                List<Content.UnitDef> known = CONTENT.units.stream().filter(u -> u.trainable && RULES.allows(v, u)).toList();
                return act("study", known.isEmpty() ? "soldier" : any(r, known).id, 0, 0, 0, 1);
            case 11, 12:
                List<Content.UnitDef> some = CONTENT.units.stream().filter(u -> u.trainable && RULES.knows(v, u)).toList();
                boolean tactic = r.nextInt(3) == 0 || some.isEmpty();
                return act("train", tactic ? any(r, CONTENT.tactics).id : any(r, some).id, 0, 0, 0, 1 + r.nextInt(3));
            case 13:
                return act("assemble", any(r, CONTENT.manufactory.components).id, 0, 0, 0, 1 + r.nextInt(3));
            case 14:
                List<Village.Find> art = v.finds.stream().filter(f -> f.house.equals(Museum.HOUSE)).toList();
                return art.isEmpty() ? act("craft", "fragments", 0, 0, 0, 1) : act("unlock", "", any(r, art).id, 0, 0, 1);
            default:
                Village.Building road = v.buildings.stream().filter(b -> b.type.equals(Land.ROAD)).findFirst().orElse(null);
                return road == null ? placed(v, "road") : act("upgrade", "", road.id, 0, 0, 1);
        }
    }

    static Action placed(Village v, String type) {
        for (int i = 0; i < 3600; i++) {
            int at = (i * 7 + v.nextId * 13) % 3600;
            if (RULES.free(v, CONTENT.building(type), 0, at % 60, at / 60, -1)) {
                return place(type, at % 60, at / 60);
            }
        }
        return place(type, 1, 1);
    }

    /** What the others seldom get through: blessings, work that is hurried or called off, munitions that fit, the Vault. */
    static Action lively(Village v, Random r, long now) {
        switch (r.nextInt(14)) {
            case 0, 1, 2:
                Content.ItemDef b = any(r, CONTENT.items.stream().filter(i -> i.works > 0 && !i.gives.isEmpty() && !i.gives.get(0).kind.equals(Goods.TREATY)).toList());
                v.bag.merge(b.id, 1, Integer::sum);
                return act("use", b.id, 0, 0, 0, 1);
            case 3:
                Content.ItemDef t = any(r, CONTENT.items.stream().filter(i -> i.temple > 0).toList());
                t.price.forEach((k, n) -> v.resources.merge(k, n, Long::sum));
                return act("bless", t.id, 0, 0, 0, 1);
            case 4, 5:
                List<Haste.Hold> holds = RULES.haste.toFree(v, 1, now);
                List<Village.Building> jobs = v.buildings.stream().filter(x -> x.job != null).toList();
                boolean site = !jobs.isEmpty() && r.nextBoolean();
                String what = site ? "building" : any(r, List.of("study", "study+", "library", "university", "queue:barracks", "queue:waracademy", "paving", "museum", "library+", "vault"));
                Action a = act(r.nextBoolean() ? "finish" : "speed", what, site ? any(r, jobs).id : 0, 0, 0, 1 + r.nextInt(2));
                if (!site && r.nextBoolean() && holds != null && !holds.isEmpty()) {
                    a.target = holds.get(0).what;
                    a.building = holds.get(0).building;
                }
                if (a.type.equals("speed")) {
                    a.item = any(r, CONTENT.items.stream().filter(i -> i.minutes > 0).toList()).id;
                    v.bag.merge(a.item, 2, Integer::sum);
                }
                return a;
            case 6:
                return v.assemblies.isEmpty() ? act("assemble", CONTENT.manufactory.components.get(0).id, 0, 0, 0, 5) : r.nextBoolean() ? act("finish", Manufactory.ORDER, any(r, v.assemblies).id, 0, 0, 1) : act("cancelAssembly", "", any(r, v.assemblies).id, 0, 0, 1);
            case 7:
                List<Village.Building> on = v.buildings.stream().filter(x -> x.job != null).toList();
                return on.isEmpty() ? act("withdraw", "", 0, 0, 0, 1) : act("cancel", "", any(r, on).id, 0, 0, 1);
            case 8:
                return v.lessons.isEmpty() ? act("deposit", any(r, List.of("food", "gold", "oil")), 0, 0, 0, 1 + r.nextInt(100)) : act("cancelLesson", any(r, new ArrayList<>(v.lessons.keySet())), 0, 0, 0, 1);
            case 9:
                List<String> halls = v.queues.entrySet().stream().filter(q -> !q.getValue().batches.isEmpty()).map(Map.Entry::getKey).toList();
                String hall = halls.isEmpty() ? "barracks" : any(r, halls);
                return act("untrain", hall, 0, halls.isEmpty() ? 0 : r.nextInt(v.queues.get(hall).batches.size()), 0, 1 + r.nextInt(3));
            case 10:
                List<Village.Find> arts = v.finds.stream().filter(f -> f.house.equals(Museum.HOUSE) && !f.kind.isEmpty()).toList();
                List<Village.Find> council = v.finds.stream().filter(f -> f.house.equals(Council.HOUSE) && !f.kind.isEmpty()).toList();
                if (arts.isEmpty() || council.isEmpty()) {
                    return arts.isEmpty() ? act("craft", "fragments", 0, 0, 0, 1) : act("invite", "premium", 0, 0, 0, 1);
                }
                Village.Find f = any(r, r.nextBoolean() ? arts : council);
                boolean art = f.house.equals(Museum.HOUSE);
                return act(art ? "display" : "seat", !f.wing.isEmpty() ? "" : art ? RULES.museum.hallOf(f) : "home", f.id, 0, 0, 1);
            case 11:
                return act("withdraw", "", 0, 0, 0, 1);
            case 12:
                return act("produce", any(r, CONTENT.manufactory.materials).id, 0, r.nextInt(Math.max(1, RULES.manufactory.slots(v))), 0, 1);
            default:
                return act("cancelLand", "", 0, v.clearings.isEmpty() ? 0 : any(r, v.clearings).plot, 0, 1);
        }
    }

    static Action fetch(Village v, Random r) {
        Village.Building b = any(r, v.buildings);
        List<Village.Building> gives = v.buildings.stream().filter(x -> RULES.wonders.gives(CONTENT.building(x.type))).toList();
        List<Village.Building> works = v.buildings.stream().filter(x -> x.level > 0 && !CONTENT.building(x.type).at(x.level).produces.isEmpty()).toList();
        return switch (r.nextInt(8)) {
            case 0, 1 -> act("collect", "", works.isEmpty() ? b.id : any(r, works).id, 0, 0, 1);
            case 2 -> act("toll", "", 0, 0, 0, 1);
            case 3 -> act("gift", "", gives.isEmpty() ? b.id : any(r, gives).id, 0, 0, 1);
            case 4 -> act("materials", "", 0, -1, 0, 1);
            case 5 -> act("unload", "", 0, r.nextInt(3), 0, 1);
            case 6 -> act("claimStudy", "", 0, 0, 0, 1);
            default -> act("produce", any(r, CONTENT.manufactory.materials).id, 0, r.nextInt(5), 0, 1);
        };
    }

    static Action step(Village v, Random r, long now) {
        int dice = r.nextInt(100);
        Action a = null;
        while (a == null) {
            try {
                a = step(v, r, now, dice);
            } catch (IllegalArgumentException | NullPointerException nobody) { // there is none of what was looked for
                dice = r.nextInt(100);
            }
        }
        if (a.type.equals("place") && CONTENT.building(a.target) != null && !RULES.free(v, CONTENT.building(a.target), a.turn, a.x, a.y, -1)) {
            return placed(v, a.target);
        }
        return a;
    }

    private static Action step(Village v, Random r, long now, int dice) {
        return r.nextInt(4) == 0 ? lively(v, r, now) : dice < 30 ? start(v, r, now) : dice < 45 ? fetch(v, r) : dice < 60 ? VillageRulesTest.onTheLand(v, r) : dice < 75 ? VillageRulesTest.growing(v, r)
                : dice < 85 ? VillageRulesTest.making(v, r) : dice < 95 ? VillageRulesTest.abroad(v, r) : dice < 97 ? VillageRulesTest.given(v, r) : end(v, r);
    }

    /** Calls something off, or the next age, or another nation. */
    static Action end(Village v, Random r) {
        Village.Building b = any(r, v.buildings);
        return switch (r.nextInt(6)) {
            case 0 -> act("upgrade", "", v.buildings.get(0).id, 0, 0, 1);
            case 1 -> act("nation", any(r, CONTENT.nations).id, 0, 0, 0, 1);
            case 2 -> act("cancelStudy", "", 0, 0, 0, 1);
            case 3 -> act("untrain", r.nextBoolean() ? "barracks" : "waracademy", 0, 0, 0, 2);
            case 4 -> act("move", "", b.id, 8 + r.nextInt(38), 8 + r.nextInt(38), 1);
            default -> act("cancel", "", b.id, 0, 0, 1);
        };
    }

    static String say(Action a) {
        return a.type + " " + a.target + " #" + a.building + " x" + a.x + " y" + a.y + " *" + a.count + (a.item == null || a.item.isEmpty() ? "" : " " + a.item) + (a.crowns ? " crowns" : "");
    }

    static long later(Random r, long now) {
        return switch (r.nextInt(9)) {
            case 0, 1, 2 -> now + r.nextInt(5_000);
            case 3 -> now + r.nextInt(120_000);
            case 4, 5 -> now + r.nextInt(3 * 3_600_000);
            case 6 -> now + r.nextInt((int) DAY);
            case 7 -> (now / DAY + 1) * DAY + (r.nextBoolean() ? 0 : 17 * HOUR) + r.nextInt(3) - 1; // around the hours at which days begin
            default -> r.nextInt(8) == 0 ? now + r.nextInt(20) * DAY : now + r.nextInt(30_000);
        };
    }

    /** Every moment at which something of this town ends. */
    static List<Long> ends(Village v) {
        List<Long> all = new ArrayList<>();
        v.buildings.forEach(b -> {
            if (b.job != null) {
                all.add(b.job.endsAt);
            }
            if (b.errand != null) {
                all.add(b.errand.endsAt);
            }
        });
        v.things.forEach(t -> {
            if (t.errand != null) {
                all.add(t.errand.endsAt);
            }
        });
        v.lessons.values().forEach(l -> all.add(l.endsAt));
        v.boosts.forEach(b -> all.add(b.until));
        v.clearings.forEach(c -> all.add(c.endsAt));
        v.voyages.forEach(s -> all.add(s.endsAt > 0 ? s.endsAt : s.renewAt));
        v.assemblies.forEach(o -> all.add(o.endsAt));
        v.queues.values().forEach(q -> {
            long at = q.since;
            for (Village.Batch b : q.batches) {
                all.add(at + b.eachMs);
                at += b.eachMs * b.count;
                all.add(at);
            }
        });
        all.addAll(v.comesAt.values());
        if (v.paving != null) {
            all.add(v.paving.endsAt);
        }
        return all;
    }

    // ------------------------------------------------------------------ the laws

    /** Waiting in one piece or in many, saved and read again in between, makes the same town. */
    @Test
    void itNeverMattersHowOftenSomebodyLooks() {
        int towns = size("BOOKS_TOWNS", 16);
        int steps = size("BOOKS_STEPS", 120);
        for (int seed = size("BOOKS_SEED", 0); seed < size("BOOKS_SEED", 0) + towns; seed++) {
            Random r = new Random(seed);
            Village v = town(seed);
            long now = T0;
            List<String> last = new ArrayList<>();
            for (int i = 0; i < steps; i++) {
                if (r.nextInt(60) == 0) {
                    fill(v, r);
                    RULES.settle(v, now);
                }
                Action a = step(v, r, now);
                a.crowns = a.crowns || r.nextInt(6) == 0;
                List<Long> before = ends(v);
                String code = RULES.apply(v, a, now);
                done.merge(a.type + ":" + (code.equals("OK") ? "OK" : "no"), 1, Integer::sum);
                last.add(say(a) + "=" + code);
                long then = later(r, now);
                if (r.nextInt(5) == 0) { // away until some work has ended, and longer
                    List<Long> open = ends(v);
                    open.add(now);
                    then = Math.min(now + 40 * DAY, Math.max(now, any(r, open)) + (long) (r.nextDouble() * r.nextInt(3) * DAY));
                }
                Village once = copy(v);
                RULES.settle(once, then);
                Village often = v;
                long at = now;
                List<Long> ends = ends(v);
                ends.addAll(before);
                ends.add(then);
                for (int k = r.nextInt(14); k > 0; k--) {
                    long to = r.nextInt(2) == 0 ? any(r, ends) + r.nextInt(3) - 1 : at + (long) (r.nextDouble() * (then - at));
                    if (to >= at && to <= then) {
                        at = to;
                        often = copy(often);
                        RULES.settle(often, at);
                        ends.addAll(ends(often));
                    }
                }
                RULES.settle(often, then);
                done.merge("waits", 1, Integer::sum);
                for (Village.Building b : v.buildings) {
                    if (b.job != null && b.job.endsAt <= then) {
                        done.merge("ended " + b.type, 1, Integer::sum);
                    }
                }
                List<String> odd = differ(once, often);
                for (String o : odd) {
                    note("looks: " + o.replaceAll(":.*", "").replaceAll("\\[\\d+]", "[]"), "town " + seed + " step " + i + " " + (then - now) + " ms, " + o + " after " + last.subList(Math.max(0, last.size() - 4), last.size()));
                }
                now = then;
                v = once;
            }
        }
        end("looks");
    }

    /** Everything the town has, wherever it lies: in the stores, in the works, on the roads, in the inventory and the camp. */
    static TreeMap<String, Long> wealth(Village v, long now) {
        TreeMap<String, Long> all = new TreeMap<>(v.resources);
        for (Village.Building b : v.buildings) {
            if (b.level > 0 && !CONTENT.building(b.type).at(b.level).produces.isEmpty()) {
                Content.BuildingLevel lv = CONTENT.building(b.type).at(b.level);
                all.merge(lv.produces, b.job == null ? RULES.waiting(v, b, now) : b.job.rest * RULES.rate(v, lv, b) / lv.ratePerHour, Long::sum);
            }
        }
        all.merge("gold", RULES.land.tolls(v, RULES.land.network(v), now), Long::sum);
        for (Village.Line l : v.lines) {
            if (!l.material.isEmpty()) {
                all.merge(l.material, (long) RULES.manufactory.finished(v, l, now) * CONTENT.manufactory.batch, Long::sum);
            }
        }
        v.bag.forEach((k, n) -> all.merge("bag:" + k, (long) n, Long::sum));
        v.stock.forEach((k, n) -> all.merge("camp:" + k, (long) n, Long::sum));
        if (v.deposited > 0) {
            all.merge(v.deposit, RULES.depot.vaultHolds(v, now), Long::sum);
        }
        all.values().removeIf(n -> n == 0);
        return all;
    }

    /** How that is called off which {@code a} has begun in {@code v}; null if it cannot be, or if it was done at once. */
    static Action off(Village before, Village v, Action a, long now) {
        switch (a.type) {
            case "upgrade":
                Village.Building b = v.at(a.building);
                return b.job != null || b.type.equals(Land.ROAD) && v.paving != null ? act("cancel", "", b.id, 0, 0, 1) : null;
            case "place":
                Village.Building fresh = v.buildings.get(v.buildings.size() - 1);
                return fresh.job != null && before.at(fresh.id) == null ? act("cancel", "", fresh.id, 0, 0, 1) : null;
            case "land":
                return act("cancelLand", "", 0, a.x, 0, 1);
            case "work":
                int out = a.building > 0 ? a.building : a.x;
                return RULES.land.errand(v, out) == null ? null : act("cancelWork", "", out, 0, 0, 1);
            case "learn":
                for (Map.Entry<String, Village.Lesson> e : v.lessons.entrySet()) {
                    if (e.getValue().subject.equals(a.target)) {
                        return act("cancelLesson", e.getKey(), 0, 0, 0, 1);
                    }
                }
                return null;
            case "unlock":
                return act("cancelLesson", Museum.HOUSE, 0, 0, 0, 1);
            case "study":
                return act("cancelStudy", a.target, 0, 0, 0, 1);
            case "assemble":
                return act("cancelAssembly", "", v.assemblies.get(v.assemblies.size() - 1).id, 0, 0, 1);
            case "train":
                if (CONTENT.unit(a.target) != null && CONTENT.unit(a.target).general || a.target.equals(Command.DRONES) || RULES.trainMs(before, a.target) == 0) {
                    return null;
                }
                String hall = RULES.facilityOf(a.target);
                return act("untrain", hall, 0, v.queues.get(hall).batches.size() - 1, 0, a.count);
            default:
                return null;
        }
    }

    /** Whatever is begun and called off leaves nobody richer, and nobody poorer within the first minute. */
    @Test
    void nobodyWinsByCallingOff() {
        int towns = size("BOOKS_TOWNS", 16);
        int steps = size("BOOKS_STEPS", 120);
        for (int seed = size("BOOKS_SEED", 0); seed < size("BOOKS_SEED", 0) + towns; seed++) {
            Random r = new Random(seed);
            Village v = town(seed);
            long now = T0;
            for (int i = 0; i < steps; i++) {
                if (r.nextInt(12) == 0) {
                    fill(v, r);
                    RULES.settle(v, now);
                }
                for (int k = 0; k < 3; k++) {
                    Action a = start(v, r, now);
                    long t = now;
                    Village with = copy(v);
                    if (!RULES.apply(with, a, now).equals("OK")) {
                        continue;
                    }
                    Action off = off(v, with, a, now);
                    if (off == null) {
                        continue;
                    }
                    int wait = new int[] {0, 0, 1, 1_000, 59_999, 60_000, 600_000, 30_000_000}[r.nextInt(8)];
                    Village without = copy(v);
                    String code = RULES.apply(with, off, now + wait);
                    RULES.settle(without, now + wait);
                    if (!code.equals("OK")) {
                        if (wait == 0 && !(a.type.equals("work") && code.equals("BAD_REQUEST")) && !a.type.equals("land")) {
                            note("cannot be called off: " + a.type + " " + code, say(a) + " / " + say(off));
                        }
                        continue;
                    }
                    done.merge("off " + a.type, 1, Integer::sum);
                    if (!with.goalsPaid.equals(without.goalsPaid) || with.goalDay != without.goalDay) {
                        done.merge("goal in between", 1, Integer::sum);
                        continue;
                    }
                    TreeMap<String, Long> one = wealth(with, now + wait);
                    TreeMap<String, Long> two = wealth(without, now + wait);
                    TreeSet<String> goods = new TreeSet<>(one.keySet());
                    goods.addAll(two.keySet());
                    String where = "town " + seed + " step " + i + " wait " + wait + " " + say(a) + " " + (v.at(a.building) == null ? "" : v.at(a.building).type + v.at(a.building).level);
                    for (String g : goods) {
                        long more = one.getOrDefault(g, 0L) - two.getOrDefault(g, 0L);
                        boolean made = wait > 0 && (a.type.equals("train") || a.type.equals("assemble") || a.type.equals("place") && g.equals("gold")); // some of it is ready by then; and a site at the road draws people as well
                        if (more > 1 && !made) {
                            note("richer: " + a.type + " " + (CONTENT.common(g) ? g : "other"), where + ": " + g + " +" + more);
                        }
                        boolean full = RULES.spills(g) && with.amount(g) >= RULES.storage(with, g);
                        if (more < -1 && wait < 2 && !full && !(a.type.equals("work"))) {
                            note("poorer: " + a.type + " " + (CONTENT.common(g) ? g : "other"), where + ": " + g + " " + more);
                        }
                        if (more < -3 && wait < 2 && full) {
                            note("poorer, full store: " + a.type, where + ": " + g + " " + more);
                        }
                    }
                    if (wait == 0) {
                        for (String o : differ(with, without)) {
                            String path = o.replaceAll(":.*", "").replaceAll("\\[\\d+]", "[]");
                            boolean meant = path.matches("\\.(nextId|herd|resources.*|stats.*|toll.*|queues.*|lost.*|things\\[]\\.[xy])") || a.type.equals("unlock") && path.matches("\\.(finds\\[]\\.wing|lines\\[]\\.since)")
                                    || a.type.equals("upgrade") && path.equals(".buildings[].since") && !(RULES.wonders.gives(CONTENT.building(v.at(a.building).type)) && RULES.wonders.stands(v, v.at(a.building))); // of all others nobody asks since when
                            if (!meant) {
                                path += a.building > 0 && v.at(a.building) != null ? " " + v.at(a.building).type : "";
                                note("left behind by " + a.type + ": " + path, where + ": " + o);
                            }
                        }
                    }
                }
                Action a = step(v, r, now);
                RULES.apply(v, a, now);
                now = later(r, now);
                RULES.settle(v, now);
            }
        }
        end("off");
    }

    /** Laws that hold after every single step. */
    @Test
    void theBooksAreRight() {
        int towns = size("BOOKS_TOWNS", 16);
        int steps = size("BOOKS_STEPS", 120);
        TreeMap<String, String> table = new TreeMap<>();
        TreeMap<String, Long> most = new TreeMap<>();
        for (int seed = size("BOOKS_SEED", 0); seed < size("BOOKS_SEED", 0) + towns; seed++) {
            Random r = new Random(seed);
            Village v = town(seed);
            long now = T0;
            for (int i = 0; i < steps; i++) {
                if (r.nextInt(60) == 0) {
                    fill(v, r);
                    RULES.settle(v, now);
                }
                Action a = step(v, r, now);
                a.crowns = a.crowns || r.nextInt(6) == 0;
                Village was = copy(v);
                String where = "town " + seed + " step " + i + " age " + RULES.era(v) + " " + say(a);
                String code = RULES.apply(v, a, now);
                if (!code.equals("OK")) {
                    for (String o : differ(was, v)) {
                        String path = o.replaceAll(":.*", "").replaceAll("\\[\\d+]", "[]");
                        if (!path.startsWith(".cargo") && !path.equals(".luck")) {
                            note("refused, but: " + a.type + " " + code + " " + path, where + " " + o);
                        }
                    }
                }
                check(was, v, now, a.type, where);
                TreeMap<String, Long> one = wealth(was, now);
                TreeMap<String, Long> two = wealth(v, now);
                if (code.equals("OK")) {
                    TreeSet<String> goods = new TreeSet<>(one.keySet());
                    goods.addAll(two.keySet());
                    boolean goals = !was.goalsPaid.equals(v.goalsPaid);
                    boolean gains = false;
                    boolean pays = false;
                    for (String g : goods) {
                        long more = two.getOrDefault(g, 0L) - one.getOrDefault(g, 0L);
                        gains |= more > 0;
                        pays |= more < 0;
                        if (more != 0 && !goals) {
                            String kind = CONTENT.common(g) || g.equals("crowns") || g.equals("rubies") || g.equals("fragments") ? g : g.startsWith("bag:") ? "bag" : g.startsWith("camp:") ? "camp" : "goods";
                            String key = a.type + (more > 0 ? " + " : " - ") + kind;
                            if (Math.abs(more) > most.getOrDefault(key, 0L)) {
                                most.put(key, Math.abs(more));
                                table.put(key, where);
                            }
                        }
                    }
                    if (gains && !goals) { // the same once more
                        Village again = copy(v);
                        String second = RULES.apply(again, a, now);
                        if (second.equals("OK")) {
                            TreeMap<String, Long> three = wealth(again, now);
                            boolean free = true;
                            for (String g : two.keySet()) {
                                free &= three.getOrDefault(g, 0L) >= two.get(g);
                            }
                            boolean more = a.type.equals("strikeChest") || a.type.equals("upgrade") || a.type.equals("untrain") || a.type.equals("cancelStudy"); // there are more stars, levels, troops and studies
                            if (free && !more && !three.equals(two) && again.goalsPaid.equals(v.goalsPaid)) {
                                note("twice: " + a.type, where + " " + differ(v, again).stream().limit(6).toList());
                            }
                        }
                    }
                }
                now = later(r, now);
                Village past = copy(v);
                RULES.settle(v, now);
                check(past, v, now, "wait", "town " + seed + " step " + i + " wait");
            }
        }
        StringBuilder s = new StringBuilder();
        most.forEach((k, n) -> s.append(k).append(' ').append(n).append("   ").append(table.get(k)).append('\n'));
        done.put("\n" + s, 0); // the most that each kind of step ever brought or took
        end("books");
    }

    private void check(Village was, Village v, long now, String type, String where) {
        for (Map.Entry<String, Long> e : v.resources.entrySet()) {
            if (e.getValue() < 0) {
                note("below zero: " + type + " " + e.getKey(), where + " " + e.getValue());
            }
            if (RULES.spills(e.getKey()) && e.getValue() > Math.max(was.amount(e.getKey()), RULES.storage(v, e.getKey()))) {
                note("above the store: " + type + " " + e.getKey(), where + " " + e.getValue() + " of " + RULES.storage(v, e.getKey()));
            }
        }
        v.stock.forEach((k, n) -> {
            if (n < 0) {
                note("below zero: " + type + " " + k, where);
            }
        });
        v.bag.forEach((k, n) -> {
            if (n <= 0) {
                note("below one: " + type + " " + k, where);
            }
        });
        int busy = RULES.busyCitizens(v);
        if (busy > RULES.citizens(v) && busy > RULES.busyCitizens(was)) {
            note("nobody free: " + type, where + " " + busy + " of " + RULES.citizens(v) + ", before " + RULES.busyCitizens(was));
        }
        for (String hall : List.of("barracks", "waracademy", "airstrip", "mercenarycamp", "stronghold")) {
            int used = RULES.usedCapacity(v, hall);
            if (used > RULES.capacity(v, hall) && used > RULES.usedCapacity(was, hall)) {
                note("no quarters: " + type + " " + hall, where + " " + used + " of " + RULES.capacity(v, hall) + ", before " + RULES.usedCapacity(was, hall));
            }
        }
        TreeMap<String, Integer> many = new TreeMap<>();
        for (Village.Building b : v.buildings) {
            Content.BuildingDef d = CONTENT.building(b.type);
            many.merge(b.type, 1, Integer::sum);
            if (b.level > 0 && !d.is(Land.YARD) && d.at(b.level).era > RULES.era(v)) {
                note("ahead of its age: " + type + " " + b.type, where + " level " + b.level);
            }
            if (b.job != null && (b.job.endsAt <= now || b.job.endsAt > now + 200 * DAY || b.job.startedAt > now)) {
                note("job: " + type + " " + b.type, where + " " + (b.job.endsAt - now));
            }
            if (b.errand != null && (b.errand.endsAt <= now || b.errand.endsAt > now + DAY)) {
                note("errand: " + type + " " + b.type, where + " " + (b.errand.endsAt - now));
            }
            if (b.since > now) {
                note("since later: " + type + " " + b.type, where + " " + (b.since - now));
            }
        }
        many.forEach((k, n) -> {
            Content.BuildingDef d = CONTENT.building(k);
            long had = was.buildings.stream().filter(b -> b.type.equals(k)).count();
            if (n > RULES.allowed(v, d) && n > had && CONTENT.eventBuilding(k) == null) {
                note("too many: " + type + " " + k, where + " " + n + " of " + RULES.allowed(v, d));
            }
        });
        v.lessons.forEach((k, l) -> {
            if (l.endsAt < now || l.endsAt > now + 100 * DAY) {
                note("lesson: " + type + " " + k, where + " " + (l.endsAt - now));
            }
        });
        v.clearings.forEach(c -> {
            if (c.endsAt < now || c.endsAt > now + 100 * DAY) {
                note("clearing: " + type, where + " " + (c.endsAt - now));
            }
        });
        v.assemblies.forEach(o -> {
            if (o.endsAt <= now || o.count <= 0) {
                note("assembly: " + type, where + " " + (o.endsAt - now) + " " + o.count);
            }
        });
        v.voyages.forEach(s -> {
            if (s.endsAt == 0 && s.renewAt <= now || s.endsAt > 0 && s.endsAt <= now && !s.back) {
                note("voyage: " + type, where);
            }
        });
        v.queues.values().forEach(q -> {
            if (q.batches.size() > 0 && (q.since > now || q.since + q.batches.get(0).eachMs <= now)) {
                note("queue: " + type, where + " " + (now - q.since));
            }
        });
    }

    private static void fetchAll(Village v, long now) {
        for (Village.Building b : new ArrayList<>(v.buildings)) {
            if (b.level > 0 && !CONTENT.building(b.type).at(b.level).produces.isEmpty()) {
                RULES.apply(v, act("collect", "", b.id, 0, 0, 1), now);
            }
        }
        RULES.apply(v, act("toll", "", 0, 0, 0, 1), now);
        RULES.apply(v, act("materials", "", 0, -1, 0, 1), now);
    }

    /** Whoever fetches everything often has as much as whoever comes once, as long as nothing was full. Less than a whole piece may be lost each time. */
    @Test
    void whoeverComesOftenHasTheSame() {
        int towns = size("BOOKS_TOWNS", 16);
        int steps = size("BOOKS_STEPS", 120);
        for (int seed = size("BOOKS_SEED", 0); seed < size("BOOKS_SEED", 0) + towns; seed++) {
            Random r = new Random(seed);
            Village v = town(seed);
            long now = T0;
            for (int i = 0; i < 5 && RULES.era(v) > 8; i++) {
                RULES.apply(v, act("produce", any(r, CONTENT.manufactory.materials).id, 0, i, 0, 1), now);
            }
            for (int i = 0; i < 60; i++) {
                RULES.apply(v, placed(v, "road"), now);
            }
            for (int i = 0; i < steps; i++) {
                if (r.nextInt(3) == 0) {
                    fill(v, r);
                }
                for (Content.NamedDef n : CONTENT.resources) {
                    v.resources.put(n.id, RULES.storage(v, n.id) / 3);
                }
                RULES.settle(v, now);
                RULES.apply(v, step(v, r, now), now);
                fetchAll(v, now);
                Village once = copy(v);
                Village often = copy(v);
                long then = now + 60_000 + r.nextInt(7_200_000);
                long at = now;
                int times = 1 + r.nextInt(8);
                for (int k = 0; k < times; k++) {
                    at += (long) (r.nextDouble() * (then - at) / 2);
                    fetchAll(often, at);
                }
                RULES.settle(once, then);
                RULES.settle(often, then);
                boolean full = false;
                for (Village.Building b : once.buildings) {
                    full |= b.level > 0 && !CONTENT.building(b.type).at(b.level).produces.isEmpty() && RULES.waiting(once, b, then) >= RULES.holds(once, CONTENT.building(b.type), b.level);
                }
                for (Village.Line l : once.lines) {
                    full |= !l.material.isEmpty() && RULES.manufactory.finished(once, l, then) >= RULES.manufactory.full(once, CONTENT.material(l.material));
                }
                full |= RULES.land.tolls(once, RULES.land.network(once), then) >= RULES.land.tollMost(once, RULES.land.network(once), once.paved) && !once.buildings.isEmpty() && RULES.land.tolls(once, RULES.land.network(once), then) > 0;
                boolean goals = !once.goalsPaid.equals(often.goalsPaid);
                boolean changed = once.boosts.size() != v.boosts.size() || once.lessons.size() != v.lessons.size() || once.buildings.stream().filter(b -> b.job != null).count() != v.buildings.stream().filter(b -> b.job != null).count();
                done.merge(full ? "full" : goals ? "goals" : changed ? "something ended" : "compared", 1, Integer::sum);
                if (!goals) {
                    TreeMap<String, Long> one = wealth(once, then);
                    TreeMap<String, Long> two = wealth(often, then);
                    TreeSet<String> goods = new TreeSet<>(one.keySet());
                    goods.addAll(two.keySet());
                    for (String g : goods) {
                        long more = two.getOrDefault(g, 0L) - one.getOrDefault(g, 0L);
                        if (more > 1 && !full && !(changed && CONTENT.common(g)) || more < -once.buildings.size() - 2 * times) {
                            note((more > 0 ? "more: " : "less: ") + (CONTENT.common(g) ? g : "goods") + (full ? " full" : "") + (changed ? " something ended" : ""), "town " + seed + " step " + i + " " + g + " " + more + " in " + (then - now) + " ms, " + times + " times, before " + one.get(g));
                        }
                    }
                }
                v = once;
                now = then;
            }
        }
        end("often");
    }

    private static TreeMap<String, Long> all(Village v, long now) {
        TreeMap<String, Long> all = wealth(v, now);
        all.put("strike stars", (long) v.strikeStars);
        all.put("finds", (long) v.finds.size());
        all.put("ranks", v.finds.stream().mapToLong(f -> f.rank).sum());
        all.put("pieces", v.pieces.stream().mapToLong(p -> p.level).sum());
        all.put("things", (long) v.things.size());
        all.put("levels", v.buildings.stream().mapToLong(b -> b.level).sum());
        return all;
    }

    /** Whatever somebody does again and again within some seconds: nothing grows by it unless something else gets less. */
    @Test
    void nobodyTurnsInCircles() {
        int towns = size("BOOKS_TOWNS", 16);
        int steps = size("BOOKS_STEPS", 120) / 5;
        for (int seed = size("BOOKS_SEED", 0); seed < size("BOOKS_SEED", 0) + towns; seed++) {
            Random r = new Random(seed);
            Village v = town(seed);
            long now = T0;
            for (int i = 0; i < steps; i++) {
                if (r.nextInt(3) == 0) {
                    fill(v, r);
                    if (r.nextBoolean()) { // what waits outside finds no room
                        for (Content.NamedDef n : CONTENT.resources) {
                            v.resources.put(n.id, RULES.storage(v, n.id));
                        }
                    }
                    RULES.settle(v, now);
                }
                Village turns = copy(v);
                long at = now;
                List<Action> round = new ArrayList<>();
                int long_ = 2 + r.nextInt(14);
                for (int k = 0; k < long_; k++) {
                    Action a = r.nextInt(3) == 0 ? lively(turns, r, at) : step(turns, r, at);
                    Village was = copy(turns);
                    String code = RULES.apply(turns, a, at);
                    if (code.equals("OK")) {
                        round.add(a);
                        Action off = r.nextBoolean() ? off(was, turns, a, at) : null;
                        if (off != null && RULES.apply(turns, off, at).equals("OK")) {
                            round.add(off);
                        }
                        if ((a.type.equals("display") || a.type.equals("seat")) && r.nextBoolean()) {
                            Action back = act(a.type, was.treasure(a.building).wing, a.building, 0, 0, 1);
                            if (RULES.apply(turns, back, at).equals("OK")) {
                                round.add(back);
                            }
                        }
                    }
                }
                TreeMap<String, Long> before = null;
                TreeMap<String, Integer> up = new TreeMap<>();
                TreeSet<String> down = new TreeSet<>();
                int rounds = 9;
                for (int n = 0; n < rounds; n++) {
                    for (Action a : round) {
                        RULES.apply(turns, a, at);
                    }
                    TreeMap<String, Long> has = all(turns, at);
                    if (n >= 4) {
                        TreeSet<String> goods = new TreeSet<>(has.keySet());
                        goods.addAll(before.keySet());
                        for (String g : goods) {
                            long more = has.getOrDefault(g, 0L) - before.getOrDefault(g, 0L);
                            if (more > 0) {
                                up.merge(g, 1, Integer::sum);
                            } else if (more < 0) {
                                down.add(g);
                            }
                        }
                    }
                    before = has;
                }
                done.merge("rounds", 1, Integer::sum);
                done.merge("steps", round.size(), Integer::sum);
                for (Map.Entry<String, Integer> e : up.entrySet()) {
                    if (e.getValue() >= rounds - 4 && down.isEmpty()) {
                        List<String> said = round.stream().map(BooksTest::say).toList();
                        note("circle: " + e.getKey(), "town " + seed + " round " + i + " age " + RULES.era(v) + " " + said);
                    }
                }
                Action a = step(v, r, now);
                RULES.apply(v, a, now);
                now = later(r, now);
                RULES.settle(v, now);
            }
        }
        end("circles");
    }

    /** The research (correction 909): what comes back of a building to Greeks counts as collected, all of it. */
    @Test
    void whatComesBackCountsAsCollected() {
        Village v = VillageRulesTest.grown(4);
        v.nation = "greece";
        v.resources.put("gold", RULES.storage(v, "gold") / 2);
        assertEquals("OK", RULES.apply(v, placed(v, "farm"), T0));
        Village.Building b = v.buildings.get(v.buildings.size() - 1);
        long back = b.job.paid.get("gold") * 5 / 100;
        long gold = v.amount("gold");
        RULES.settle(v, b.job.endsAt);
        assertEquals(back, v.amount("gold") - gold, "the rebate");
        assertEquals(back, v.stats.getOrDefault("got:gold", 0L), "collected");
    }

    /** The same correction: and so does food, gold or oil that Crowns make up for. */
    @Test
    void whatIsBoughtCountsAsCollected() {
        Village v = VillageRulesTest.grown(4);
        v.resources.put("gold", 0L);
        Action a = placed(v, "farm");
        a.crowns = true;
        long price = RULES.land.placePrice(v, CONTENT.building("farm")).get("gold");
        assertEquals("OK", RULES.apply(v, a, T0));
        assertEquals(price, v.stats.getOrDefault("got:gold", 0L));
    }

    /** A new level of the Dock comes while nobody looks and offers have run out before it: they were drawn for the old level. */
    @Test
    void offersThatRanOutBeforeTheNewDock() {
        int compared = 0;
        for (int age = 9; age <= 18; age++) {
            final int era = age;
            for (int luck = 1; luck <= 40; luck++) {
                Village v = VillageRulesTest.living(era);
                v.luck = 1000 + luck;
                Village.Building dock = v.buildings.stream().filter(b -> b.type.equals(Voyages.DOCK)).findFirst().orElseThrow();
                dock.level = CONTENT.building("dock").levels.stream().filter(l -> l.era <= era).toList().size() - 1;
                RULES.settle(v, T0);
                v.resources.put("gold", CONTENT.building("dock").at(dock.level + 1).cost.get("gold")); // the stores of this town are small
                Action a = new Action();
                a.type = "upgrade";
                a.building = dock.id;
                assertEquals("OK", RULES.apply(v, a, T0), "age " + era + " price " + CONTENT.building("dock").at(dock.level + 1).cost + " have " + v.resources + " lacking " + v.lacking);
                long end = dock.job.endsAt;
                Village once = copy(v);
                RULES.settle(once, end + DAY);
                for (long at = T0; at < end + DAY; at += 7 * 3_600_000L) {
                    RULES.settle(v, at);
                }
                RULES.settle(v, end + DAY);
                assertEquals(List.of(), differ(once, v), "age " + era + " luck " + luck);
                compared++;
            }
        }
        assertEquals(400, compared);
    }
}
