package com.astra.server;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * What the units tell each other all the time: how full they are, their best players and alliances, and which events run. Every server asks the others now and then and keeps
 * the answers in memory, so no player ever waits for another unit. One that does not answer is shown as it was.
 */
@Component
class Crowd {
    private static final long DAY = 86_400_000L;
    /** So many days a unit is as full as on the fullest of them: whoever was there at the weekend comes again. */
    private static final int REMEMBERED = 7;

    /** {@code ratings}: how many of the best have so many Medals. {@code events}: only of the first unit. */
    record Report(int most, List<Api.Rank> players, TreeMap<Integer, Integer> ratings, List<Api.AllianceRow> medals, List<Api.AllianceRow> glory, List<Happening> events) {}

    /** An event as it stands in the table. */
    record Happening(long id, int lane, int turn, String event, long startsAt, long endsAt, long claimUntil) {}

    private final JdbcClient db;
    private final Units units;
    private final Boards boards;
    private final Clock clock;
    private final int goal;
    private final Map<Integer, Report> others = new java.util.concurrent.ConcurrentHashMap<>();

    Crowd(JdbcClient db, Units units, Boards boards, Clock clock, AstraServer.Settings settings) {
        this.db = db;
        this.units = units;
        this.boards = boards;
        this.clock = clock;
        this.goal = settings.unit().players();
    }

    // ------------------------------------------------------------------ telling

    /** Counts who is there. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
    void count() {
        if (!units.many()) {
            return;
        }
        long now = clock.millis();
        int there = db.sql("SELECT COUNT(*) FROM session s JOIN village v ON v.account_id = s.account_id WHERE s.seen_at > ?").param(now - Matchmaker.ONLINE_MS)
                .query(Integer.class).single();
        db.sql("INSERT INTO unit_day (day, most) VALUES (?, ?) ON DUPLICATE KEY UPDATE most = GREATEST(most, VALUES(most))").params(now / DAY, there).update();
        db.sql("DELETE FROM unit_day WHERE day < ?").param(now / DAY - REMEMBERED).update();
    }

    private int most() {
        return db.sql("SELECT COALESCE(MAX(most), 0) FROM unit_day WHERE day > ?").param(clock.millis() / DAY - REMEMBERED).query(Integer.class).single();
    }

    /** What this unit tells the others. */
    Report report(List<Api.Rank> players, List<Api.AllianceRow> medals, List<Api.AllianceRow> glory) {
        return boards.get("report", () -> {
            TreeMap<Integer, Integer> ratings = new TreeMap<>();
            db.sql("SELECT rating, COUNT(*) FROM (SELECT rating FROM village WHERE placed = TRUE ORDER BY rating DESC LIMIT " + Boards.FURTHEST + ") best GROUP BY rating").query(r -> {
                ratings.put(r.getInt(1), r.getInt(2));
            });
            List<Happening> events = units.own() != Units.FIRST ? List.of() : db.sql("SELECT id, lane, turn, event, starts_at, ends_at, claim_until FROM live_event WHERE claim_until > ?")
                    .param(clock.millis()).query((r, n) -> new Happening(r.getLong(1), r.getInt(2), r.getInt(3), r.getString(4), r.getLong(5), r.getLong(6), r.getLong(7))).list();
            return new Report(most(), players, ratings, medals, glory, events);
        });
    }

    // ------------------------------------------------------------------ hearing

    @Scheduled(fixedDelay = 20_000, initialDelay = 1_000)
    void listen() {
        if (units.many()) {
            others.putAll(units.askAll("/report", Report.class));
        }
        others.keySet().retainAll(units.others());
    }

    /** The events of the first unit, for the others. */
    List<Happening> events() {
        Report first = others.get(Units.FIRST);
        return first == null ? List.of() : first.events;
    }

    /**
     * Where a new town may be founded, the best place first: the units are filled one after the other, so that there is always somebody to meet, and when all are full, the emptiest
     * one is next. Only units that have been heard of.
     */
    List<Integer> places() {
        if (!units.many()) {
            return List.of(units.own());
        }
        Map<Integer, Integer> full = new TreeMap<>();
        full.put(units.own(), boards.get("most", this::most));
        others.forEach((unit, r) -> full.put(unit, r.most));
        List<Integer> all = new ArrayList<>(full.keySet());
        all.sort(Comparator.comparingInt(unit -> full.get(unit) < goal ? 0 : full.get(unit))); // the order of their numbers among those with room
        return all;
    }

    private <T> List<T> together(String name, List<T> own, Function<Report, List<T>> of, Comparator<T> order, int most) {
        if (others.isEmpty()) {
            return own;
        }
        return boards.get(name, () -> {
            List<T> all = new ArrayList<>(own);
            others.values().forEach(r -> all.addAll(of.apply(r)));
            all.sort(order);
            return List.copyOf(all.subList(0, Math.min(most, all.size())));
        });
    }

    /** The best players of all units, with their places. */
    List<Api.Rank> players(List<Api.Rank> own) {
        if (others.isEmpty()) {
            return own;
        }
        List<Api.Rank> best = together("all players", own, Report::players, Comparator.<Api.Rank>comparingInt(p -> -p.rating()).thenComparingLong(Api.Rank::account), 50);
        return java.util.stream.IntStream.range(0, best.size()).mapToObj(i -> {
            Api.Rank p = best.get(i);
            return new Api.Rank(i + 1, p.account(), p.name(), p.rating(), p.era(), p.nation());
        }).toList();
    }

    List<Api.AllianceRow> alliances(List<Api.AllianceRow> own, boolean byGlory) {
        Comparator<Api.AllianceRow> order = Comparator.comparingInt(a -> byGlory ? -a.glory() : -a.medals());
        return together(byGlory ? "all glory" : "all alliances", own, byGlory ? Report::glory : Report::medals, order.thenComparingLong(Api.AllianceRow::id), 50);
    }

    /** One's place among the players of all units, from that in one's own. */
    int place(int here, int rating) {
        if (here == 0 || here > Boards.FURTHEST) {
            return here;
        }
        long before = here;
        for (Map.Entry<Integer, Report> other : others.entrySet()) {
            boolean first = other.getKey() < units.own(); // whoever has as many Medals and the lower number stands in front
            for (int many : other.getValue().ratings.tailMap(rating, first).values()) {
                before += many;
            }
        }
        return (int) Math.min(Boards.FURTHEST + 1, before);
    }
}
