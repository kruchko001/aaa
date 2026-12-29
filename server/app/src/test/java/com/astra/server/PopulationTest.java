package com.astra.server;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.rules.Village;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Research declaration C16: a simulated population, for the time a search takes and for its fairness.
 * {@code mvn test -Dtest=PopulationTest -Dpopulation=300000} for a big one.
 */
@SpringBootTest(properties = "astra.sweep-ms=3600000")
@Import(OnServer.Setup.class)
class PopulationTest {
    private static final int DRAWN = 20_000, COPIES = Integer.getInteger("population", DRAWN) / DRAWN,
            PEOPLE = DRAWN * COPIES, SEARCHES = 2_000, BLOCK = 200;

    @Autowired Matchmaker matchmaker;
    @Autowired JdbcTemplate db;
    @Autowired Content content;
    @Autowired OnServer.HandClock clock;
    @Autowired Json json;

    @Test
    void searchIsQuickNearAndSpreadsTheRaids() {
        Random dice = new Random(5);
        long now = clock.millis();
        int[] rating = new int[PEOPLE + 1], era = new int[PEOPLE + 1];
        byte[] state = json.pack(Village.create(content, now));
        List<Object[]> accounts = new ArrayList<>(), villages = new ArrayList<>(), sessions = new ArrayList<>();
        for (int id = 1; id <= DRAWN; id++) {
            // half have hardly played and stand where everybody starts, and nobody finds them; the others are spread out, with a crowd where nobody falls any further
            boolean fresh = dice.nextBoolean();
            rating[id] = fresh ? 1000 : Math.max(1000, (int) (1300 + dice.nextGaussian() * 350));
            era[id] = fresh ? 1 + dice.nextInt(2) : Math.max(3, Math.min(18, (rating[id] - 700) / 100 + dice.nextInt(2)));
            accounts.add(new Object[] {id, "Town " + id, new byte[32], now});
            villages.add(new Object[] {id, 1, 1, state, era[id], rating[id], dice.nextInt(10) < 3 ? now + 1_000_000 : 0, 0, now,
                Matchmaker.lot()});
            byte[] token = new byte[32];
            java.nio.ByteBuffer.wrap(token).putInt(id);
            sessions.add(new Object[] {id, token, now, dice.nextInt(10) == 0 ? now : now - 86_400_000L});
        }
        fill("INSERT INTO account (id, name, secret_hash, created_at) VALUES ", "(?,?,?,?)", accounts);
        fill("INSERT INTO village (account_id, schema_no, revision, state, era, rating, shield_until, raided_until, updated_at, lot) VALUES ",
                "(?,?,?,?,?,?,?,?,?,?)", villages);
        fill("INSERT INTO session (account_id, token_hash, opened_at, seen_at) VALUES ", "(?,?,?,?)", sessions);
        for (int copy = 1; copy < COPIES; copy++) { // a bigger crowd is made of copies: MySQL makes them faster than we can send them
            int more = copy * DRAWN;
            db.update("INSERT INTO account (id, name, secret_hash, created_at) SELECT id + ?, name, secret_hash, created_at FROM account WHERE id <= ?",
                    more, DRAWN);
            db.update("""
                    INSERT INTO village (account_id, schema_no, revision, state, era, rating, shield_until, raided_until, updated_at, lot)
                    SELECT account_id + ?, schema_no, revision, state, era, rating, shield_until, raided_until, updated_at,
                      FLOOR(RAND() * 2147483647) FROM village WHERE account_id <= ?""", more, DRAWN);
            db.update("""
                    INSERT INTO session (account_id, token_hash, opened_at, seen_at)
                    SELECT account_id + ?, UNHEX(SHA2(account_id + ?, 256)), opened_at, seen_at FROM session WHERE account_id <= ?""",
                    more, more, DRAWN);
            System.arraycopy(rating, 1, rating, more + 1, DRAWN);
            System.arraycopy(era, 1, era, more + 1, DRAWN);
        }
        db.execute("ANALYZE TABLE village, session");

        long[] micros = new long[SEARCHES];
        int found = 0, near = 0;
        Map<Long, Integer> chosen = new HashMap<>();
        for (int i = 0; i < SEARCHES; i++) {
            int seeker = 1 + dice.nextInt(PEOPLE);
            while (era[seeker] < 3) {
                seeker = 1 + dice.nextInt(PEOPLE);
            }
            long start = System.nanoTime();
            Optional<Long> target = matchmaker.findPlayer(seeker, rating[seeker], era[seeker], town -> true);
            micros[i] = (System.nanoTime() - start) / 1000;
            if (target.isEmpty()) {
                continue;
            }
            found++;
            chosen.merge(target.get(), 1, Integer::sum);
            if (Math.abs(rating[target.get().intValue()] - rating[seeker]) <= 100) {
                near++;
            }
        }
        Arrays.sort(micros);
        int most = chosen.values().stream().mapToInt(x -> x).max().orElse(0);
        String facts = "%d towns, %d searches: median %.1f ms, 95%% %.1f ms, found %d, within 100 points %d, most often chosen %d times"
                .formatted(PEOPLE, SEARCHES, micros[SEARCHES / 2] / 1000.0, micros[SEARCHES * 95 / 100] / 1000.0, found, near, most);
        System.out.println("POPULATION " + facts);
        assertTrue(found >= SEARCHES * 0.98, facts);
        assertTrue(near >= found * 0.95, facts);
        assertTrue(micros[SEARCHES * 95 / 100] < 100_000, facts);
        assertTrue(most <= 12, facts);

        // a Strike finds a town of its own age at once, wherever the lot falls
        for (int i = 0; i < SEARCHES; i++) {
            int seeker = 1 + dice.nextInt(PEOPLE);
            long start = System.nanoTime();
            long target = matchmaker.strikeTarget(seeker, era[seeker], dice.nextInt(Integer.MAX_VALUE)).orElseThrow();
            micros[i] = (System.nanoTime() - start) / 1000;
            assertTrue(target != seeker && era[(int) target] == era[seeker]);
        }
        Arrays.sort(micros);
        String strikes = "Strikes: median %.1f ms, 95%% %.1f ms".formatted(micros[SEARCHES / 2] / 1000.0, micros[SEARCHES * 95 / 100] / 1000.0);
        System.out.println("POPULATION " + strikes);
        assertTrue(micros[SEARCHES * 95 / 100] < 20_000, strikes);
    }

    private void fill(String head, String row, List<Object[]> rows) {
        for (int from = 0; from < rows.size(); from += BLOCK) {
            List<Object[]> part = rows.subList(from, Math.min(rows.size(), from + BLOCK));
            db.update(head + String.join(",", java.util.Collections.nCopies(part.size(), row)),
                    part.stream().flatMap(Arrays::stream).toArray());
        }
    }
}
