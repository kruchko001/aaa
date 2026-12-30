package com.astra.server;

import com.astra.content.Content;
import com.astra.rules.VillageRules;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongPredicate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Finds a town to raid: a window over rating that widens, then a barbarian town, so a search
 * always ends (research declaration D16.2).
 */
@Component
public class Matchmaker {
    private static final int[] WINDOWS = {100, 250, 600};
    /** Width of a rating band, as in the column village.band. */
    private static final int BAND = 50;
    private static final int CANDIDATES = 8;
    /** Whoever has been heard of so lately is there: about ten questions that an app asks. */
    static final long ONLINE_MS = 180_000L;
    private static final long REMATCH_MS = 12 * 3_600_000L;
    /** So long nobody who asks for the next opponent is shown the same town twice, unless nobody else is left. In the research the phone uses up the list it was sent before it asks for another one. */
    private static final long SHOWN_MS = 15 * 60_000L;
    private static final int SHOWN = 32;
    private static final long REMEMBERED_BYTES = 8L << 20;
    /** So many Medals are at stake between two towns together. Among equals each side stakes half of them. */
    private static final int STAKE = 40;

    private final JdbcClient db;
    private final Content content;
    private final Clock clock;
    private final Memory<List<Shown>> shown = new Memory<>(REMEMBERED_BYTES, all -> 100 + 40 * all.size());

    /** A town somebody has been shown, and when. */
    private record Shown(long town, long at) {}

    Matchmaker(JdbcClient db, Content content, Clock clock) {
        this.db = db;
        this.content = content;
        this.clock = clock;
    }

    /** Every town draws one when it is founded. Searches begin at a random lot, so raids spread over everybody alike. */
    static int lot() {
        return ThreadLocalRandom.current().nextInt(Integer.MAX_VALUE);
    }

    /** Whoever begins to look for an opponent, and does not ask for the next one, can be shown anybody again: in the research the list ends when the player goes home. */
    void begin(long seeker) {
        shown.forget(seeker);
    }

    /** {@code hold} takes a town for the seeker, or says that somebody was faster. Nobody who is shielded, being scouted or raided, online, far from the seeker's era, an ally, or raided by them lately. */
    Optional<Long> findPlayer(long seeker, int rating, int era, LongPredicate hold) {
        long now = clock.millis();
        List<Shown> known = shown.get(seeker);
        List<Shown> before = known == null ? List.of() : known.stream().filter(s -> s.at > now - SHOWN_MS).toList();
        List<Long> seen = before.stream().map(Shown::town).toList();
        for (int window : WINDOWS) {
            for (int from : new int[] {lot(), 0}) { // from the start again, if nobody is left behind the drawn lot
                List<Long> found = candidates(seeker, rating, era, window, from, CANDIDATES + seen.size());
                found.removeAll(seen);
                Collections.shuffle(found, ThreadLocalRandom.current());
                for (long town : found) {
                    if (hold.test(town)) {
                        List<Shown> after = new ArrayList<>(before.subList(Math.max(0, before.size() - SHOWN + 1), before.size()));
                        after.add(new Shown(town, now));
                        shown.put(seeker, after);
                        return Optional.of(town);
                    }
                }
            }
        }
        shown.forget(seeker); // everybody has had a turn: after the barbarians it begins again
        return Optional.empty();
    }

    /** Whether this one town can be attacked now, and if not, why. A search leaves such towns out; a Revenge names them. */
    String gate(long account) {
        long now = clock.millis();
        return db.sql("""
                SELECT v.shield_until, v.raided_until, COALESCE(s.seen_at, 0) FROM village v LEFT JOIN session s ON s.account_id = v.account_id WHERE v.account_id = ?""")
                .param(account).query((r, n) -> r.getLong(3) > now - ONLINE_MS ? "TARGET_ONLINE" : r.getLong(1) > now ? "TARGET_SHIELDED" : r.getLong(2) > now ? "TARGET_ATTACKED" : VillageRules.OK)
                .optional().orElse("NOTHING_THERE");
    }

    /**
     * The next few in the order of their lots, whatever their band: a full band is not drawn less often per town
     * than an empty one. Each band is read along the index and not further than needed.
     */
    private List<Long> candidates(long seeker, int rating, int era, int window, int from, int most) {
        long now = clock.millis();
        List<String> parts = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        for (int band = Math.max(0, rating - window) / BAND; band <= (rating + window) / BAND; band++) {
            parts.add("""
                    (SELECT v.account_id, v.lot FROM village v LEFT JOIN session s ON s.account_id = v.account_id
                    WHERE v.band = ? AND v.lot >= ? AND v.rating BETWEEN ? AND ? AND v.era BETWEEN ? AND ? AND v.account_id <> ?
                      AND v.shield_until <= ? AND v.raided_until <= ? AND COALESCE(s.seen_at, 0) <= ?
                      AND NOT EXISTS (SELECT 1 FROM battle b WHERE b.attacker_id = ? AND b.defender_id = v.account_id
                                      AND b.created_at > ?)
                      AND NOT EXISTS (SELECT 1 FROM alliance_member m JOIN alliance_member o ON o.alliance_id = m.alliance_id
                                      WHERE m.account_id = ? AND o.account_id = v.account_id)
                    ORDER BY v.lot LIMIT ?)""");
            values.addAll(List.of(band, from, rating - window, rating + window, Math.max(content.rules.raid.era, era - 1), era + 1, seeker, now, now,
                    now - ONLINE_MS, seeker, now - REMATCH_MS, seeker, most));
        }
        values.add(most);
        return new ArrayList<>(db.sql("SELECT account_id FROM (" + String.join(" UNION ALL ", parts) + ") found ORDER BY lot LIMIT ?").params(values).query(Long.class).list());
    }

    /** For a Strike: the next town of this age from that lot on. Nothing happens to it, so it does not matter whose it is and what they do. */
    Optional<Long> strikeTarget(long seeker, int era, int lot) {
        for (int from : new int[] {lot, 0}) {
            Optional<Long> found = db.sql("SELECT account_id FROM village WHERE era = ? AND lot >= ? AND account_id <> ? ORDER BY lot LIMIT 1").params(era, from, seeker)
                    .query(Long.class).optional();
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    Content.BotDef barbarian(int era) {
        return barbarian(era, lot());
    }

    Content.BotDef barbarian(int era, int lot) {
        List<Content.BotDef> fitting = content.bots.stream().filter(b -> b.era == era).toList();
        return fitting.get(lot % fitting.size());
    }

    /** What an attack can bring, with all stars, and what it costs without any. */
    record Stake(int won, int lost) {}

    /** By Elo's formula: beating somebody stronger brings more, and losing to them costs less. Whoever stands where everybody begins has nothing to lose. */
    static Stake stake(int attacker, int defender, int floor) {
        double expected = 1 / (1 + Math.pow(10, (defender - attacker) / 400.0));
        int won = (int) Math.max(1, Math.round(STAKE * (1 - expected)));
        return new Stake(won, (int) Math.min(Math.max(1, Math.round(STAKE * expected)), Math.max(0, attacker - floor)));
    }

    /** What so many stars bring of it: every one more, and one at least one Medal. */
    static int share(int won, int stars, int most) {
        return (won * stars + most - 1) / most;
    }
}
