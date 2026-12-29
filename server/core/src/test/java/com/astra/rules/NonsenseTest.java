package com.astra.rules;

import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.busy;
import static com.astra.rules.VillageRulesTest.developed;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** A device can send anything. The rules answer it with a refusal: they never fail at it, and what they refuse changes nothing. */
class NonsenseTest {
    static final String[] TYPES = types();
    static final int[] NUMBERS = {Integer.MIN_VALUE, Integer.MIN_VALUE + 1, -65_537, -1, 0, 1, 2, 3, 5, 17, 53, 54, 1_000, 65_536, 1_000_000_007, Integer.MAX_VALUE - 1, Integer.MAX_VALUE};

    /** Every action the rules know, read from the rules themselves, and two they do not. */
    static String[] types() {
        try {
            Set<String> all = new TreeSet<>(List.of("dance", ""));
            Matcher m = Pattern.compile("case \"(\\w+)\":").matcher(Files.readString(Path.of("src/main/java/com/astra/rules/VillageRules.java")));
            while (m.find()) {
                all.add(m.group(1));
            }
            assertTrue(all.size() > 60, "found only " + all);
            return all.toArray(new String[0]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every name the game knows, and some it does not. */
    static List<String> names() {
        List<String> all = new ArrayList<>(Arrays.asList(null, "", " ", "x", "FOOD", "war", "war1", "war9", "town1", "town0", "a:b", "'; --", "\u0000", "castle\n"));
        CONTENT.buildings.forEach(b -> all.add(b.id));
        CONTENT.units.forEach(u -> all.add(u.id));
        CONTENT.tactics.forEach(t -> all.add(t.id));
        CONTENT.nations.forEach(n -> all.add(n.id));
        CONTENT.resources.forEach(r -> all.add(r.id));
        CONTENT.currencies.forEach(c -> all.add(c.id));
        CONTENT.items.forEach(i -> all.add(i.id));
        CONTENT.coalitions.forEach(c -> all.add(c.id));
        CONTENT.laws.laws.forEach(l -> all.add(l.id));
        CONTENT.quests.forEach(q -> all.add(q.id));
        CONTENT.missions.forEach(m -> all.add(m.id));
        CONTENT.achievements.forEach(a -> all.add(a.id));
        CONTENT.drones.directives.forEach(d -> all.add(d.id));
        CONTENT.growth.subjects.forEach(s -> all.add(s.id));
        CONTENT.growth.finds.forEach(f -> all.add(f.id));
        CONTENT.manufactory.munitions.forEach(m -> all.add(m.id));
        CONTENT.museum.benefits.forEach(b -> all.add(b.kind));
        CONTENT.museum.types.forEach(t -> all.add(t.id));
        all.add(Museum.SHOWCASE);
        CONTENT.growth.kinds.forEach(k -> all.add(k.id));
        return all;
    }

    static int number(Random dice, Village v) {
        return switch (dice.nextInt(4)) {
            case 0 -> NUMBERS[dice.nextInt(NUMBERS.length)];
            case 1 -> dice.nextInt(60);
            case 2 -> dice.nextInt(v.nextId + 2);
            default -> 1;
        };
    }

    static void nothingBelowZero(Map<String, ? extends Number> all, String what) {
        all.forEach((k, n) -> assertTrue(n.longValue() >= 0, () -> k + " is " + n + " after " + what));
    }

    @Test
    void whateverIsAskedForIsAnswered() {
        List<String> names = names();
        Map<String, Integer> answers = new TreeMap<>();
        int seed = 1;
        for (Village v : List.of(Village.create(CONTENT, T0), developed(3), developed(9), developed(18), busy(7), busy(18))) {
            Random dice = new Random(seed++);
            List<Action> further = new ArrayList<>(); // what got further than the first question is asked again, with other numbers
            long now = T0;
            for (int i = 0; i < 15_000; i++) {
                Action like = further.isEmpty() || dice.nextInt(3) > 0 ? null : further.get(dice.nextInt(further.size()));
                String type = like == null ? TYPES[dice.nextInt(TYPES.length)] : like.type;
                String target = like == null ? names.get(dice.nextInt(names.size())) : like.target;
                Action a = act(type, target, number(dice, v), number(dice, v), number(dice, v), number(dice, v));
                now += dice.nextInt(20) == 0 ? dice.nextInt(100_000_000) : dice.nextInt(1_000);
                if (dice.nextInt(2_000) == 0) {
                    CONTENT.resources.forEach(r -> v.resources.put(r.id, 5_000_000L));
                }
                RULES.settle(v, now);
                String before = v.digest();
                String what = a.type + " " + a.target + " " + a.building + " " + a.x + " " + a.y + " " + a.count + " in step " + i + " of town " + (seed - 1);
                String code;
                try {
                    code = RULES.apply(v, a, now);
                } catch (RuntimeException e) {
                    throw new AssertionError(what, e);
                }
                answers.merge(code, 1, Integer::sum);
                if (like == null && !code.equals("BAD_REQUEST") && !code.equals("NOTHING_THERE")) {
                    further.add(a);
                }
                if (code.equals("OK")) {
                    nothingBelowZero(v.resources, what);
                    nothingBelowZero(v.stock, what);
                    nothingBelowZero(v.unitLevels, what);
                } else {
                    assertEquals(before, v.digest(), () -> code + " for " + what);
                }
            }
        }
        assertTrue(answers.getOrDefault("OK", 0) > 300 && answers.size() > 15, answers::toString);
    }
}
