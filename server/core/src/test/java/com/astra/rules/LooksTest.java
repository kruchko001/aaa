package com.astra.rules;

import static com.astra.rules.NonsenseTest.TYPES;
import static com.astra.rules.VillageRulesTest.CONTENT;
import static com.astra.rules.VillageRulesTest.RULES;
import static com.astra.rules.VillageRulesTest.T0;
import static com.astra.rules.VillageRulesTest.act;
import static com.astra.rules.VillageRulesTest.busy;
import static com.astra.rules.VillageRulesTest.developed;
import static com.astra.rules.VillageRulesTest.living;
import static com.astra.rules.VillageRulesTest.stand;
import static com.astra.rules.VillageRulesTest.young;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.Golden;
import com.astra.content.Content;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** A town is the same however often somebody has looked at it meanwhile: the phone looks every moment, the server once in a while. */
class LooksTest {
    @Test
    void offersThatRanOutBeforeTheDockWasRaisedBelongToTheOldLevel() {
        for (int luck = 1; luck <= 40; luck++) {
            Village v = developed(9);
            v.buildings.removeIf(b -> b.type.equals(Voyages.DOCK));
            Village.Building dock = stand(v, Voyages.DOCK, 1);
            v.luck = luck;
            CONTENT.resources.forEach(r -> v.resources.put(r.id, 50_000_000L));
            RULES.settle(v, T0);
            assertEquals("OK", RULES.apply(v, act("upgrade", "", dock.id, 0, 0, 1), T0));
            long ready = dock.job.endsAt;
            v.voyages.get(0).renewAt = ready - 1;
            sameInOneGo(v, ready + 1, new long[] {ready - 1, ready}, "luck " + luck);
        }
    }

    @Test
    void whateverIsGoingOnItDoesNotMatterHowOftenSomebodyLooks() {
        List<String> names = NonsenseTest.names();
        Map<String, Integer> done = new TreeMap<>();
        for (int seed = 1; seed <= 12; seed++) {
            Random dice = new Random(seed);
            int era = 1 + dice.nextInt(18);
            Village v = switch (seed % 4) {
                case 0 -> young();
                case 1 -> living(era);
                case 2 -> busy(era);
                default -> developed(era);
            };
            v.luck = 1_000_003L * seed;
            Map<String, List<Action>> known = new TreeMap<>(); // what got further than the first question is asked again, with other numbers
            long now = T0;
            for (int round = 0; round < 40; round++) {
                for (Content.NamedDef r : CONTENT.resources) {
                    if (dice.nextInt(3) == 0) {
                        v.resources.put(r.id, 5_000_000L);
                    }
                }
                RULES.settle(v, now);
                for (int i = 0; i < 500; i++) {
                    String type = TYPES[dice.nextInt(TYPES.length)];
                    List<Action> before = known.computeIfAbsent(type, t -> new ArrayList<>());
                    Action like = before.isEmpty() || dice.nextInt(3) == 0 ? null : before.get(dice.nextInt(before.size()));
                    Action a = act(type, like == null ? names.get(dice.nextInt(names.size())) : like.target, NonsenseTest.number(dice, v), dice.nextInt(60), dice.nextInt(60), 1 + dice.nextInt(3));
                    String code = RULES.apply(v, a, now);
                    if (like == null && !code.equals("BAD_REQUEST") && !code.equals("NOTHING_THERE")) {
                        before.add(a);
                    }
                    if (code.equals("OK")) {
                        done.merge(type, 1, Integer::sum);
                    }
                }
                long until = now + switch (dice.nextInt(4)) {
                    case 0 -> dice.nextInt(600_000);
                    case 1 -> dice.nextInt(14_400_000);
                    case 2 -> dice.nextInt(200_000_000);
                    default -> dice.nextLong(3_000_000_000L);
                };
                sameInOneGo(v, until, dice.longs(1 + dice.nextInt(40), now, until + 1).sorted().toArray(), "town " + seed + " in round " + round);
                now = until;
            }
        }
        assertTrue(done.size() > 30, done::toString);
    }

    /** Brings the town to that time, and another like it over all the moments between. */
    private static void sameInOneGo(Village v, long until, long[] looks, String what) {
        Village other = Golden.JSON.convertValue(v, Village.class);
        for (long t : looks) {
            RULES.settle(other, t);
        }
        RULES.settle(other, until);
        RULES.settle(v, until);
        assertEquals(Golden.JSON.valueToTree(v).toString(), Golden.JSON.valueToTree(other).toString(), what);
        assertEquals(v.digest(), other.digest(), what);
    }
}
