package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.EventDef;
import com.astra.content.Content.EventsDef;
import com.astra.content.Content.GoalDef;
import com.astra.content.Content.PlaceDef;
import com.astra.content.Content.RewardDef;
import com.astra.content.Content.StageDef;
import com.astra.rules.VillageRules;
import com.astra.sim.Battle;
import com.fasterxml.jackson.core.type.TypeReference;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Live events: which ones run, what everybody has done in them and what can be claimed. An event has stages, a stage has
 * goals; a goal gives reward points for the reward track and leaderboard points for the ranking. Only battles against real
 * players count, and Strikes a little. In an alliance event the goals are counted together, for the alliance one was in at the first contribution.
 * Knows nothing of towns; whoever gives out rewards is {@link Prizes}.
 */
@Component
public class Live {
    static final String COUNTDOWN = "countdown";
    static final String ACTIVE = "active";
    static final String CLAIM = "claim";
    private static final long HOUR = 3_600_000L;
    private static final int LISTED = 50;
    private static final long KEPT_MS = 30 * 24 * HOUR;
    private static final TypeReference<TreeMap<String, Long>> COUNTERS = new TypeReference<>() {};

    private static final String OWN = "SELECT alliance_id, era, pool, pass, counters, claimed, points, score, scored_at, event_id, account_id FROM live_player WHERE ";

    /** {@code def} is what the game data say about it. */
    record Event(long id, EventDef def, long startsAt, long endsAt, long claimUntil) {
        String phase(long now) {
            return now < startsAt ? COUNTDOWN : now < endsAt ? ACTIVE : CLAIM;
        }

        long until(long now) {
            return now < startsAt ? startsAt : now < endsAt ? endsAt : claimUntil;
        }
    }

    /** What one player has done in an event. */
    record Own(Long alliance, int era, int pool, boolean pass, TreeMap<String, Long> counters, TreeSet<String> claimed, int points, int score, long scoredAt) {}

    /** What an alliance has done together. */
    record Shared(String name, TreeMap<String, Long> counters, int points, int score, long scoredAt) {
        static final Shared NONE = new Shared("", new TreeMap<>(), 0, 0, 0);
    }

    private final JdbcClient db;
    private final Json json;
    private final Content content;
    private final EventsDef def;
    private final Clock clock;
    private final Boards boards;
    private final Units units;
    private final Crowd crowd;

    Live(JdbcClient db, Json json, Content content, Clock clock, Boards boards, Units units, Crowd crowd) {
        this.db = db;
        this.json = json;
        this.content = content;
        this.def = content.events;
        this.clock = clock;
        this.boards = boards;
        this.units = units;
        this.crowd = crowd;
        def.list.forEach(Live::day); // a day that is none is noticed at once
    }

    // ------------------------------------------------------------------ which ones run

    private EventDef defOf(String id) {
        return def.list.stream().filter(e -> e.id.equals(id)).findFirst().orElse(null);
    }

    /** Everything that is announced, runs, or waits for its rewards to be claimed. */
    List<Event> events(long now) {
        List<Event> known = boards.get("events", () -> {
            List<Event> all = new ArrayList<>();
            db.sql("SELECT id, event, starts_at, ends_at, claim_until FROM live_event WHERE claim_until > ? ORDER BY lane, id").param(now).query(r -> {
                EventDef d = defOf(r.getString(2));
                if (d != null) {
                    all.add(new Event(r.getLong(1), d, r.getLong(3), r.getLong(4), r.getLong(5)));
                }
            });
            return all;
        });
        return known.stream().filter(e -> e.claimUntil > now).toList();
    }

    Event event(long id, long now) {
        return events(now).stream().filter(e -> e.id == id).findFirst().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
    }

    /**
     * Announces the next event of a lane where the last one is over. Two servers at once announce it only once. The events of a
     * lane take turns for ever; one with a day of its own ({@code once}) begins on that day, whatever the others do.
     */
    @Transactional
    public boolean turn() {
        long now = clock.millis();
        boolean fresh = false;
        if (units.own() != Units.FIRST) { // the same ones everywhere, with the same numbers, at the same time
            for (Crowd.Happening e : crowd.events()) {
                fresh |= db.sql("INSERT IGNORE INTO live_event (id, lane, turn, event, starts_at, ends_at, claim_until) VALUES (?, ?, ?, ?, ?, ?, ?)")
                        .params(e.id(), e.lane(), e.turn(), e.event(), e.startsAt(), e.endsAt(), e.claimUntil()).update() > 0;
            }
            if (fresh) {
                boards.forget("events");
            }
            return false;
        }
        for (int lane : def.list.stream().map(e -> e.lane).distinct().toList()) {
            record Last(int turn, long until) {}
            Last last = db.sql("SELECT turn, claim_until FROM live_event WHERE lane = ? ORDER BY turn DESC LIMIT 1").param(lane)
                    .query((r, n) -> new Last(r.getInt(1), r.getLong(2))).optional().orElse(new Last(-1, 0));
            Event next = last.until > now ? null : next(lane, now);
            fresh |= next != null && db.sql("INSERT IGNORE INTO live_event (lane, turn, event, starts_at, ends_at, claim_until) VALUES (?, ?, ?, ?, ?, ?)")
                    .params(lane, last.turn + 1, next.def.id, next.startsAt, next.endsAt, next.claimUntil).update() > 0;
        }
        if (fresh) {
            boards.forget("events");
        }
        return fresh;
    }

    private static long day(EventDef e) {
        return e.starts.isEmpty() ? 0 : LocalDate.parse(e.starts).toEpochDay() * 24 * HOUR;
    }

    private Event from(EventDef e, long starts) {
        long ends = starts + e.days * 24 * HOUR;
        return new Event(0, e, starts, ends, ends + def.claimHours * HOUR);
    }

    /** What a free lane shows next, or null while it waits for a day. */
    private Event next(int lane, long now) {
        long soon = now + def.countdownHours * HOUR;
        long reserved = Long.MAX_VALUE; // from here on the lane belongs to an event with a day of its own
        List<EventDef> turns = new ArrayList<>();
        for (EventDef e : def.list) {
            if (e.lane != lane) {
                continue;
            }
            if (!e.once) {
                turns.add(e);
            } else if (day(e) + e.days * 24 * HOUR > now
                    && db.sql("SELECT COUNT(*) FROM live_event WHERE event = ? AND starts_at = ?").params(e.id, day(e)).query(Integer.class).single() == 0) {
                if (day(e) <= soon) {
                    return from(e, day(e));
                }
                reserved = Math.min(reserved, day(e) - def.countdownHours * HOUR);
            }
        }
        int before = db.sql("SELECT event FROM live_event WHERE lane = ? ORDER BY turn DESC").param(lane).query(String.class).list().stream()
                .mapToInt(id -> turns.indexOf(defOf(id))).filter(i -> i >= 0).findFirst().orElse(-1);
        for (int i = 1; i <= turns.size(); i++) {
            Event it = from(turns.get((before + i) % turns.size()), soon);
            if (day(it.def) <= soon && it.claimUntil <= reserved) {
                return it;
            }
        }
        return null;
    }

    /** An event of long ago, first its players in portions: there can be hundreds of thousands. True if there is more. */
    boolean tidyOne() {
        Long event = db.sql("SELECT id FROM live_event WHERE claim_until < ? ORDER BY claim_until LIMIT 1").param(clock.millis() - KEPT_MS).query(Long.class).optional().orElse(null);
        return event != null && (db.sql("DELETE FROM live_player WHERE event_id = ? LIMIT 2000").param(event).update() == 2000
                || db.sql("DELETE FROM live_event WHERE id = ?").param(event).update() == 1);
    }

    // ------------------------------------------------------------------ goals

    /** How much this goal asks of somebody who began in that age. */
    long target(GoalDef g, int era) {
        if (g.share == 0) {
            return g.amount;
        }
        Map<String, Long> bounty = content.eras.get(era - 1).bounty;
        return g.amount * VillageRules.portion(bounty.getOrDefault("food", 0L) + bounty.getOrDefault("gold", 0L), g.share);
    }

    private boolean done(GoalDef g, int era, Map<String, Long> counters) {
        return counters.getOrDefault(g.stat, 0L) >= target(g, era);
    }

    /** Reward points, leaderboard points and the number of goals that are complete. */
    private int[] reached(EventDef e, int era, Map<String, Long> counters) {
        int[] sum = new int[3];
        for (StageDef s : e.stages) {
            for (GoalDef g : s.goals) {
                if (done(g, era, counters)) {
                    sum[0] += g.points;
                    sum[1] += g.score;
                    sum[2]++;
                }
            }
        }
        return sum;
    }

    /** What a battle adds to a goal. In a World War only the stars count, in a Strike also the one for a quick victory. */
    private long count(String stat, String kind, Battle battle, int stars, long looted) {
        if (stat.equals("stars")) {
            return stars;
        }
        if (kind.equals(Battles.WAR) || kind.equals(Battles.STRIKE) && !stat.equals("quickStars")) {
            return 0;
        }
        Map<String, Integer> fallen = battle.fallen();
        return switch (stat) {
            case "keeps" -> fallen.getOrDefault("castle", 0) + fallen.getOrDefault("commandpost", 0);
            case "looted" -> looted;
            case "camps" -> fallen.getOrDefault("barracks", 0) + fallen.getOrDefault("factory", 0) + fallen.getOrDefault("airstrip", 0);
            case "quickStars" -> battle.result().quick ? 1 : 0;
            case "defences" -> content.buildings.stream().filter(b -> b.traits.contains("defensive_building")).mapToInt(b -> fallen.getOrDefault(b.id, 0)).sum(); // also the Castle and the Stronghold
            case "defenders" -> fallen.getOrDefault("guards", 0);
            default -> throw new IllegalStateException("nobody counts " + stat);
        };
    }

    /** Counts a battle for every event that runs. The town is locked by the caller. Returns how many goals it completed. */
    int fought(long account, int era, String kind, Battle battle, int stars, long looted, long now) {
        int goals = 0;
        if (era < def.era) {
            return 0;
        }
        for (Event e : events(now)) {
            if (!e.phase(now).equals(ACTIVE)) {
                continue;
            }
            Map<String, Long> more = new TreeMap<>();
            for (StageDef s : e.def.stages) {
                if (now >= e.startsAt + s.opensHours * HOUR) {
                    for (GoalDef g : s.goals) {
                        more.computeIfAbsent(g.stat, stat -> count(stat, kind, battle, stars, looted));
                    }
                }
            }
            more.values().removeIf(n -> n == 0);
            if (more.isEmpty()) {
                continue;
            }
            enter(e, account, era);
            Own own = own(e.id, account, true);
            boolean first = own.counters.isEmpty();
            int before = reached(e.def, own.era, own.counters)[2];
            more.forEach((stat, n) -> own.counters.merge(stat, n, Long::sum));
            int[] after = reached(e.def, own.era, own.counters);
            db.sql("UPDATE live_player SET counters = ?, points = ?, scored_at = IF(score = ?, scored_at, ?), score = ? WHERE event_id = ? AND account_id = ?")
                    .params(json.write(own.counters), after[0], after[1], now, after[1], e.id, account).update();
            if (!e.def.alliance) {
                goals += after[2] - before;
            } else {
                goals += together(e, own.alliance != null && !first ? own.alliance : joined(e, account), more, now);
            }
        }
        return goals;
    }

    /** Counts for the alliance of the first contribution, wherever an Event Pass was bought. Whoever began without an alliance contributes to the first one they join. */
    private Long joined(Event e, long account) {
        Long alliance = allianceOf(account);
        db.sql("UPDATE live_player SET alliance_id = ? WHERE event_id = ? AND account_id = ?").params(alliance, e.id, account).update();
        return alliance;
    }

    private Long allianceOf(long account) {
        return db.sql("SELECT alliance_id FROM alliance_member WHERE account_id = ?").param(account).query(Long.class).optional().orElse(null);
    }

    private int together(Event e, Long alliance, Map<String, Long> more, long now) {
        String name = db.sql("SELECT name FROM alliance WHERE id = ?").param(alliance).query(String.class).optional().orElse(null);
        if (name != null) { // not IGNORE: the row has to be ours at once, or two battles of allies would wait for each other
            db.sql("INSERT INTO live_alliance (event_id, alliance_id, name) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name), away = FALSE")
                    .params(e.id, alliance, name).update();
        }
        Shared s = shared(e.id, alliance, true);
        if (s == Shared.NONE) { // no alliance, or one that has closed
            return 0;
        }
        int before = reached(e.def, def.era, s.counters)[2];
        more.forEach((stat, n) -> s.counters.merge(stat, n, Long::sum));
        int[] after = reached(e.def, def.era, s.counters);
        db.sql("UPDATE live_alliance SET counters = ?, points = ?, scored_at = IF(score = ?, scored_at, ?), score = ? WHERE event_id = ? AND alliance_id = ?")
                .params(json.write(s.counters), after[0], after[1], now, after[1], e.id, alliance).update();
        return after[2] - before;
    }

    // ------------------------------------------------------------------ players

    /** Puts a player into the event and into a group of others of about the same age. A second time changes nothing. The town is locked by the caller. */
    void enter(Event e, long account, int era) {
        if (db.sql("SELECT COUNT(*) FROM live_player WHERE event_id = ? AND account_id = ?").params(e.id, account).query(Integer.class).single() > 0) {
            return;
        }
        int ages = (era - 1) / 3 * 100_000; // groups of three ages, each with numbers of its own
        record Last(int pool, int people) {}
        Last last = db.sql("""
                SELECT pool, COUNT(*) FROM live_player WHERE event_id = ? AND pool BETWEEN ? AND ? GROUP BY pool ORDER BY pool DESC LIMIT 1""")
                .params(e.id, ages, ages + 99_999).query((r, n) -> new Last(r.getInt(1), r.getInt(2))).optional().orElse(new Last(ages, 0));
        db.sql("INSERT IGNORE INTO live_player (event_id, account_id, alliance_id, era, pool) VALUES (?, ?, ?, ?, ?)")
                .params(e.id, account, allianceOf(account), era, last.people < def.groupSize ? last.pool : last.pool + 1).update();
    }

    /** Null for somebody who has not begun. */
    Own own(long event, long account, boolean lock) {
        return db.sql(OWN + "event_id = ? AND account_id = ?" + (lock ? " FOR UPDATE" : "")).params(event, account).query((r, n) -> own(r)).optional().orElse(null);
    }

    /** There is nothing to ask for. */
    boolean silent(int era, long now) {
        return era < def.era || events(now).isEmpty();
    }

    /** The same for all events that there are, and several players at once: by the number of the event, in the order of the players. */
    List<Map<Long, Own>> own(List<Long> accounts, long now) {
        Map<Long, Map<Long, Own>> all = new HashMap<>();
        accounts.forEach(a -> all.put(a, new TreeMap<>()));
        List<Event> events = events(now);
        if (!events.isEmpty()) {
            String ids = events.stream().map(e -> "" + e.id).collect(Collectors.joining(", "));
            List<Object> asked = new ArrayList<>(accounts);
            asked.addAll(Collections.nCopies(Coach.rows(accounts.size()) - accounts.size(), 0L));
            db.sql(OWN + "event_id IN (" + ids + ") AND account_id IN (?" + ", ?".repeat(asked.size() - 1) + ")").params(asked).query(r -> {
                all.get(r.getLong(11)).put(r.getLong(10), own(r));
            });
        }
        return accounts.stream().map(all::get).toList();
    }

    private Own own(ResultSet r) throws SQLException {
        TreeSet<String> claimed = new TreeSet<>(Arrays.asList(r.getString(6).split(",")));
        claimed.remove("");
        return new Own(r.getObject(1, Long.class), r.getInt(2), r.getInt(3), r.getBoolean(4), json.read(r.getString(5), COUNTERS), claimed, r.getInt(7), r.getInt(8), r.getLong(9));
    }

    Shared shared(long event, Long alliance, boolean lock) {
        return alliance == null ? Shared.NONE : db.sql("SELECT name, counters, points, score, scored_at FROM live_alliance WHERE event_id = ? AND alliance_id = ?"
                + (lock ? " FOR UPDATE" : "")).params(event, alliance).query((r, n) -> new Shared(r.getString(1), json.read(r.getString(2), COUNTERS), r.getInt(3),
                        r.getInt(4), r.getLong(5))).optional().orElse(Shared.NONE);
    }

    void pass(long event, long account) {
        db.sql("UPDATE live_player SET pass = TRUE WHERE event_id = ? AND account_id = ?").params(event, account).update();
    }

    void claimed(long event, long account, Own own, List<String> what) {
        own.claimed.addAll(what);
        db.sql("UPDATE live_player SET claimed = ? WHERE event_id = ? AND account_id = ?").params(String.join(",", own.claimed), event, account).update();
    }

    // ------------------------------------------------------------------ places and rewards

    /** One's place among all, 0 without a point, counted no further than {@code furthest}. {@code pool} is -1 for the leaderboard of all. */
    private int place(Event e, Own own, int pool, int furthest) {
        if (e.def.alliance) {
            Shared s = shared(e.id, own.alliance, false);
            return s.score == 0 ? 0 : Boards.place(db, furthest, "SELECT 1 FROM live_alliance WHERE event_id = ? AND away = FALSE AND (score > ? OR score = ? AND scored_at < ?)", e.id, s.score, s.score, s.scoredAt);
        }
        return own.score == 0 ? 0 : Boards.place(db, furthest, "SELECT 1 FROM live_player WHERE event_id = ? AND (score > ? OR score = ? AND scored_at < ?)" + (pool < 0 ? "" : " AND pool = " + pool),
                e.id, own.score, own.score, own.scoredAt);
    }

    /** What the place brings. Every town that is sent asks for it, so nobody is counted beyond the last place that brings anything. */
    private RewardDef brings(List<PlaceDef> places, Event e, Own own, int pool) {
        return of(places, place(e, own, pool, places.get(places.size() - 1).place));
    }

    private static RewardDef of(List<PlaceDef> places, int place) {
        return place == 0 ? null : places.stream().filter(p -> place <= p.place).findFirst().map(p -> p.brings).orElse(null);
    }

    /**
     * Everything this player can claim now, by name: s0 the chest of a stage, f0 and p0 a step of the free and of the paid
     * row, place and group what the leaderboards bring in the end.
     */
    TreeMap<String, RewardDef> ready(Event e, Own own, long now) {
        TreeMap<String, RewardDef> all = new TreeMap<>();
        if (own == null || e.phase(now).equals(COUNTDOWN)) {
            return all;
        }
        Map<String, Long> counters = own.counters;
        int points = own.points;
        int era = own.era;
        if (e.def.alliance) { // whoever has done something for it shares in what the alliance has reached
            Shared s = shared(e.id, own.counters.isEmpty() ? null : own.alliance, false);
            counters = s.counters;
            points = s.points;
            era = def.era;
        }
        for (int i = 0; i < e.def.stages.size(); i++) {
            boolean whole = true;
            for (GoalDef g : e.def.stages.get(i).goals) {
                whole &= done(g, era, counters);
            }
            if (whole) {
                all.put("s" + i, e.def.stages.get(i).chest);
            }
        }
        for (int i = 0; i < e.def.track.size() && e.def.track.get(i).points <= points; i++) {
            all.put("f" + i, e.def.track.get(i).free);
            if (own.pass) {
                all.put("p" + i, e.def.track.get(i).paid);
            }
        }
        if (e.phase(now).equals(CLAIM) && !own.counters.isEmpty()) {
            RewardDef place = brings(e.def.places, e, own, -1);
            RewardDef group = e.def.alliance ? null : brings(e.def.group, e, own, own.pool);
            if (place != null) {
                all.put("place", place);
            }
            if (group != null) {
                all.put("group", group);
            }
        }
        all.keySet().removeAll(own.claimed);
        return all;
    }

    // ------------------------------------------------------------------ looking

    /** What the town has to know: which events there are and how much waits to be claimed. */
    List<Api.EventSign> signs(Map<Long, Own> own, int era, long now) {
        if (era < def.era) {
            return List.of();
        }
        return events(now).stream().map(e -> new Api.EventSign(e.id, e.def.id, e.phase(now), e.until(now), ready(e, own.get(e.id), now).size())).toList();
    }

    /** The events whose Supply Drops come down in this town: those that run, and one for alliances only for somebody who is in one. */
    List<Event> dropping(boolean allied, int era, long now) {
        return era < def.era ? List.of() : events(now).stream().filter(e -> e.phase(now).equals(ACTIVE) && (!e.def.alliance || allied)).toList();
    }

    /** Whoever has done nothing for an event of alliances yet sees how far the one they are in has come. */
    private Own belongs(Event e, Own own, long account) {
        return !e.def.alliance || !own.counters.isEmpty() ? own
                : new Own(allianceOf(account), own.era, own.pool, own.pass, own.counters, own.claimed, own.points, own.score, own.scoredAt);
    }

    List<Api.LiveEvent> view(long account, int era, long now) {
        if (era < def.era) {
            return List.of();
        }
        return events(now).stream().map(e -> {
            Own mine = own(e.id, account, false);
            Own own = belongs(e, mine != null ? mine : new Own(null, era, -1, false, new TreeMap<>(), new TreeSet<>(), 0, 0, 0), account);
            Shared s = e.def.alliance ? shared(e.id, own.alliance, false) : null;
            int asAge = e.def.alliance ? def.era : own.era;
            List<List<Long>> targets = e.def.stages.stream().map(x -> x.goals.stream().map(g -> target(g, asAge)).toList()).toList();
            return new Api.LiveEvent(e.id, e.def.id, e.phase(now), e.until(now), e.startsAt, targets, s == null ? own.counters : s.counters, own.counters,
                    s == null ? own.points : s.points, s == null ? own.score : s.score, own.pass, s == null ? "" : s.name, place(e, own, -1, Boards.FURTHEST),
                    e.def.alliance ? 0 : place(e, own, own.pool, Boards.FURTHEST), List.copyOf(own.claimed), List.copyOf(ready(e, mine, now).keySet()));
        }).toList();
    }

    /** The best of all, and the best of one's own group. */
    Api.EventRanks ranks(long account, long event, long now) {
        Event e = event(event, now);
        Own own = own(e.id, account, false);
        if (e.def.alliance) {
            Long at = own == null || own.counters.isEmpty() ? allianceOf(account) : own.alliance;
            long mine = at == null ? 0 : at;
            return new Api.EventRanks(db.sql("SELECT name, score, alliance_id FROM live_alliance WHERE event_id = ? AND away = FALSE AND score > 0 ORDER BY score DESC, scored_at LIMIT ?")
                    .params(e.id, LISTED).query((r, n) -> new Api.Placed(n + 1, r.getString(1), r.getInt(2), r.getLong(3) == mine)).list(), List.of());
        }
        String best = "SELECT a.name, p.score, p.account_id FROM live_player p JOIN account a ON a.id = p.account_id WHERE p.event_id = ? AND p.score > 0";
        String order = " ORDER BY p.score DESC, p.scored_at LIMIT ?";
        return new Api.EventRanks(db.sql(best + order).params(e.id, LISTED).query((r, n) -> new Api.Placed(n + 1, r.getString(1), r.getInt(2), r.getLong(3) == account)).list(),
                own == null ? List.of() : db.sql(best + " AND p.pool = ?" + order).params(e.id, own.pool, LISTED)
                        .query((r, n) -> new Api.Placed(n + 1, r.getString(1), r.getInt(2), r.getLong(3) == account)).list());
    }
}
