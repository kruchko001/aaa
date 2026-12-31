package com.astra.server;

import com.astra.content.Content;
import com.astra.rules.Action;
import com.astra.rules.Goods;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.rules.WarBase;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Loads, changes and books towns. Every change happens under a row lock and raises the revision. Whoever reads a town tells
 * it what only the world outside knows: the laws of its alliance, its league, and its ranks in the season.
 */
@Service
public class Towns {
    /** The app closes the town after two minutes without a line; the last step may have waited a while for the next try. */
    static final long LONGEST_AGO_MS = 180_000;
    private static final int MAX_ID = 36;
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    private static final TypeReference<TreeMap<String, Integer>> LEVELS = new TypeReference<>() {};

    /** A town as it was read. It may be changed and saved only if it was locked. */
    static final class Held {
        long id;
        String name;
        long revision;
        Village village;
        int rating;
        long shieldUntil;
        /** This peace is hidden: the player is not told of it, and it does not stand in the way of anything. */
        boolean quiet;
        long raidedUntil;
        /** Who scouts or attacks it until {@code raidedUntil}. */
        long heldBy;
        /** Whoever holds it only looks around until now. */
        boolean scouted;
        /** It is in a league: from its first attack on another player on. */
        boolean placed;
        /** It was told something it had not known. */
        boolean told;
        /** The alliance it is in, null for none. */
        Long alliance;
        Seasons.Own season;
        /** What was read. */
        Stored.Row row;
        JsonNode base;
    }

    private final JdbcClient db;
    private final Json json;
    private final VillageRules rules;
    private final Content content;
    private final Live live;
    private final Seasons seasons;
    private final Watch watch;
    private final Clock clock;
    private final TransactionTemplate together;
    private final Bell bell;
    private final Boards boards;
    private final Crowd crowd;
    private final Stored stored;
    private final Around around;

    Towns(JdbcClient db, Json json, VillageRules rules, Content content, Live live, Seasons seasons, Watch watch, Clock clock,
          TransactionTemplate together, Boards boards, Crowd crowd, Stored stored, Around around, Bell bell) {
        this.bell = bell;
        this.db = db;
        this.json = json;
        this.rules = rules;
        this.content = content;
        this.live = live;
        this.seasons = seasons;
        this.watch = watch;
        this.clock = clock;
        this.together = together;
        this.boards = boards;
        this.crowd = crowd;
        this.stored = stored;
        this.around = around;
    }

    void create(long account, Village v, long now) {
        luck(v);
        db.sql("""
                INSERT INTO village (account_id, schema_no, revision, state, nation, era, rating, shield_until, raided_until, updated_at, lot, post)
                VALUES (?, ?, 1, ?, ?, ?, ?, 0, 0, ?, ?, ?)""")
                .params(account, Village.SCHEMA, json.pack(v), v.nation, rules.era(v), content.rules.startRating, now, Matchmaker.lot(), WarBase.ready(v))
                .update();
    }

    /** Chance belongs to the town and is decided here alone; no answer to a device carries it. */
    private static void luck(Village v) {
        while (v.luck == 0) {
            v.luck = RANDOM.nextLong();
        }
    }

    private Held read(long account, boolean lock) {
        return held(lock ? stored.lock(account) : stored.find(account));
    }

    /** The town in it is made here, by whoever needs it, and not where the rows of many are fetched together. */
    private Held held(Stored.Row r) {
        if (r == null) {
            throw Moves.signInAnew(); // it has moved to another unit just now
        }
        long now = clock.millis();
        Held h = new Held();
        h.row = r;
        h.id = r.id();
        Stored.Opened open = stored.open(r.body());
        h.village = open.village();
        h.base = open.base();
        luck(h.village);
        h.rating = r.rating();
        h.placed = r.placed();
        h.village.league = h.placed ? content.league(h.rating).id : 0;
        h.shieldUntil = r.shieldUntil();
        h.quiet = r.quiet();
        h.raidedUntil = r.raidedUntil();
        h.revision = r.revision();
        h.name = r.name();
        h.heldBy = r.heldBy();
        h.scouted = r.scouted();
        h.alliance = r.alliance();
        h.season = r.season();
        TreeMap<String, Integer> passed = r.laws() == null ? new TreeMap<>() : json.read(r.laws(), LEVELS);
        // laws count from the day the last of them was passed, but not before the town was last written down or its owner joined
        long since = r.laws() == null ? now : Math.min(now, Math.max(r.at(), Math.max(r.lawsAt(), r.joinedAt())));
        // an alliance shares its rank with towns that take part in the season; whoever has a share of it already keeps it for as long as the rank is held
        int shared = seasons.open(h.season, era(h)) || h.village.allianceRank > 0 ? r.allianceStep() : 0;
        h.told = tell(h.village, passed, since, h.season.step(), shared, h.alliance == null ? 0 : content.alliances.levelFor(r.allianceXp()), now);
        return h;
    }

    boolean here(long account) {
        return db.sql("SELECT COUNT(*) FROM village WHERE account_id = ?").param(account).query(Integer.class).single() > 0;
    }

    private boolean tell(Village v, TreeMap<String, Integer> passed, long since, int rank, int allianceRank, int allianceLevel, long now) {
        boolean fresh = false;
        if (!v.laws.equals(passed)) {
            rules.settle(v, since);
            rules.keeping(v, since, () -> v.laws = passed);
            fresh = true;
        }
        if (v.rank != rank || v.allianceRank != allianceRank || v.allianceLevel != allianceLevel) {
            rules.settle(v, now);
            rules.keeping(v, now, () -> {
                v.rank = rank;
                v.allianceRank = allianceRank;
                v.allianceLevel = allianceLevel;
            });
            fresh = true;
        }
        return fresh;
    }

    int era(Held h) {
        return rules.era(h.village);
    }

    Held lock(long account) {
        return read(account, true);
    }

    /** Somebody else's town as it is now, only to look at. */
    Held peek(long account) {
        Held h = read(account, false);
        rules.settle(h.village, clock.millis());
        return h;
    }

    void save(Held h) {
        long now = clock.millis();
        if (h.village.truceMs > 0) { // a Peace Treaty has been signed; it takes the place of a hidden one
            h.shieldUntil = (h.quiet ? now : Math.max(now, h.shieldUntil)) + h.village.truceMs * (100 + rules.bonus(h.village.nation, "shield")) / 100;
            h.quiet = false;
            h.village.truceMs = 0;
        }
        stored.save(h, rules.era(h.village), now);
        h.revision++;
        h.told = false;
    }

    /**
     * From now on nobody else can scout or attack this town until then, and its owner waits outside. False if somebody was faster, or if its row is needed elsewhere at
     * this moment: whoever looks for an opponent has a town of their own locked and never waits for another one.
     */
    boolean hold(long town, long by, long until, long now) {
        boolean held = db.sql("SELECT account_id FROM village WHERE account_id = ? AND shield_until <= ? AND raided_until <= ? FOR UPDATE SKIP LOCKED").params(town, now, now)
                .query(Long.class).optional().isPresent()
                && db.sql("UPDATE village SET raided_until = ?, held_by = ?, scouted = TRUE WHERE account_id = ?").params(until, by, town).update() > 0;
        if (held) {
            bell.town(town);
        }
        return held;
    }

    /** Whoever scouted it is gone. If its row is needed elsewhere at this moment, the time simply runs out. */
    void release(long town, long by) {
        if (db.sql("SELECT account_id FROM village WHERE account_id = ? AND held_by = ? AND scouted FOR UPDATE SKIP LOCKED").params(town, by).query(Long.class).optional().isPresent()) {
            db.sql("UPDATE village SET raided_until = 0, held_by = 0, scouted = FALSE WHERE account_id = ?").param(town).update();
            bell.town(town);
        }
    }

    /** Writes a town down that somebody else has changed, and tells its owner. */
    void saveTheirs(Held h) {
        save(h);
        bell.town(h.id);
    }

    void tell(long account) {
        bell.town(account);
    }

    /** Something outside the town has changed. Devices take an answer only if its revision is not older. */
    void touch(long account) {
        saveTheirs(lock(account));
    }

    /** What this player's alliance means for the town, or null. */
    Api.Membership membership(long account) {
        return around.membership(account);
    }

    /** What the player sees: brought up to the present. Looking changes nothing, unless there was something to tell the town or an event sends a chest. */
    public Api.Town view(long account) {
        return view(read(account, false), false);
    }

    /** {@code recent}: see {@link Around}. {@code h} is used up. */
    private Api.Town view(Held h, boolean recent) {
        long now = clock.millis();
        rules.settle(h.village, now);
        List<Live.Event> dropping = live.dropping(h.alliance != null, rules.era(h.village), now);
        Village seen = h.village;
        boolean drops = dropping.stream().anyMatch(e -> rules.emissary.due(seen, e.def().id, e.def().drops, e.endsAt(), now));
        // others look for the age and the Command Post in columns of their own
        boolean grown = rules.era(h.village) != h.row.era() || WarBase.ready(h.village) != h.row.post();
        if (h.told || h.village.truceMs > 0 || drops || grown) { // written down at once, so that it counts from the same moment whoever looks next
            long account = h.id;
            h = together.execute(s -> {
                Held whole = lock(account);
                rules.settle(whole.village, now);
                dropping.forEach(e -> rules.emissary.send(whole.village, e.def().id, e.def().drops, e.endsAt(), now));
                save(whole);
                return whole;
            });
        }
        h.village.luck = 0;
        int era = rules.era(h.village);
        Around.Seen o = around.look(h.id, era, recent);
        return new Api.Town(now, h.revision, h.name, h.village, h.rating, h.quiet ? 0 : h.shieldUntil, h.raidedUntil > now ? h.raidedUntil : 0,
                h.raidedUntil > now && h.scouted, h.placed, o.battle(), o.raids(),
                o.membership(), live.signs(o.own(), era, now), seasons.sign(h.season, era, now), o.letters(), o.recruits());
    }

    /**
     * Takes a batch in order. Each action is answered on its own; a refused one does not hold back
     * the next. A repeated id returns its earlier answer and changes nothing. The town comes along if something was done or {@code look} asks for it.
     * Whose request it is has been looked up, but maybe a while ago: here it is proven, with the same question that fetches the town.
     * {@code recent}: what waits outside the town need not be asked for anew.
     */
    public Api.BatchAnswer act(long account, String token, List<Action> actions, boolean look, boolean recent) {
        if (actions.size() > content.rules.maxBatch) {
            throw ApiException.badRequest();
        }
        for (Action a : actions) {
            if (a == null || !named(a.id) || a.type == null) {
                throw ApiException.badRequest();
            }
        }
        if (actions.isEmpty() && !look) {
            return new Api.BatchAnswer(List.of(), null, null, null);
        }
        byte[] key = Accounts.hash(token);
        Held h = held(proven(stored.find(account), key));
        if (actions.isEmpty()) {
            return new Api.BatchAnswer(List.of(), view(h, false), null, null);
        }
        String session = Slim.sum(key);
        Played p = quick(h, session, actions);
        if (p == null) { // the first request of this session, or somebody else has changed the town at the same moment
            Held[] locked = {null};
            p = together.execute(s -> {
                locked[0] = held(proven(stored.lock(account), key));
                return thorough(locked[0], session, actions);
            });
            h = locked[0];
        }
        if (p.fresh) {
            p.refused.forEach(why -> watch.note(account, Watch.REFUSED, why));
            watch.active(account);
            if (!h.village.helpAt.isEmpty() && actions.stream().anyMatch(a -> HURRIES.contains(a.type))) {
                asked(account, h.village);
            }
        }
        return new Api.BatchAnswer(p.answers, view(h, recent), null, null);
    }

    /** After these a work may be over, or end earlier than the allies were told who can help with it. */
    private static final Set<String> HURRIES = Set.of("cancel", "cancelLesson", "finish", "speed");

    private record Asked(long id, String kind, int building, String what, int level, long ends) {}

    /** What allies are asked to help with goes with the work itself. The town has been written already, and nothing is locked. */
    private void asked(long account, Village v) {
        long now = clock.millis();
        for (Asked q : db.sql("SELECT id, kind, building, what, level, ends_at FROM help WHERE account_id = ?").param(account)
                .query((r, n) -> new Asked(r.getLong(1), r.getString(2), r.getInt(3), r.getString(4), r.getInt(5), r.getLong(6))).list()) {
            long ends = rules.laws.endOf(v, q.kind, q.building, q.what, q.level);
            if (ends <= now) {
                db.sql("DELETE FROM help WHERE id = ?").param(q.id).update();
            } else if (ends < q.ends) {
                db.sql("UPDATE help SET ends_at = ? WHERE id = ?").params(ends, q.id).update();
            }
        }
    }

    private Stored.Row proven(Stored.Row r, byte[] key) {
        if (r == null) {
            throw Moves.signInAnew();
        }
        if (r.token() == null || !MessageDigest.isEqual(r.token(), key)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_ENDED");
        }
        Accounts.checkOpen(r.closedUntil(), clock.millis());
        return r;
    }

    /** Before the number of the first thing a step has made, where it stands in place of an answer: done, but the device has said another number. */
    private static final String NUMBER = "#";

    /** How the last request of a session was answered: {@code last} is as far as its actions have been counted, and {@code codes} says how each was answered, empty for done; see also {@link #NUMBER}. */
    record Done(String session, long last, Map<String, String> codes) {}

    /** {@code refused}: what has to be noted once it is certain that it counts. */
    private record Played(List<Api.ActionAnswer> answers, Done done, boolean fresh, List<String> refused) {}

    /** Without a lock. Null if it has to be done thoroughly; then nothing has happened. */
    private Played quick(Held h, String session, List<Action> actions) {
        Done before = done(h);
        if (!h.row.stepped() || before == null || !before.session.equals(session)) {
            return null;
        }
        long now = clock.millis();
        Played p = play(h, before, new HashMap<>(before.codes), actions, now);
        if (!p.fresh && p.done.last == before.last) {
            return p; // the answer was lost, and is given again
        }
        if (h.village.truceMs > 0) {
            return null;
        }
        try {
            if (!stored.replace(h.row, h.base, h.village, rules.era(h.village), json.bytes(p.done), now)) {
                return null;
            }
        } catch (PessimisticLockingFailureException e) {
            return null;
        }
        h.revision++;
        h.told = false;
        return p;
    }

    /**
     * Under the lock. After a restart a device sends what it does not know the answer to again, in a new session and with new numbers. So what the last request of the
     * session before has brought is put where every later one finds it.
     */
    private Played thorough(Held h, String session, List<Action> actions) {
        long now = clock.millis();
        Done before = done(h);
        Map<String, String> known = new HashMap<>();
        boolean same = before != null && before.session.equals(session);
        if (before != null) {
            before.codes.forEach((id, code) -> known.put(id, code));
        }
        if (!same) {
            known.putAll(known(h.id, actions));
            if (before != null) {
                List<Object[]> lines = new ArrayList<>();
                before.codes.forEach((id, code) -> lines.add(new Object[] {h.id, id, code.isEmpty() ? VillageRules.OK : code, now}));
                Many.insert(db, "INSERT IGNORE INTO action_log (account_id, action_id, code, at) VALUES ", lines);
            }
        }
        Played p = play(h, same ? before : new Done(session, 0, Map.of()), known, actions, now);
        if (same && !p.fresh && p.done.last == before.last) {
            return p; // it was the same request that was faster
        }
        save(h);
        stored.done(h.id, h.revision, json.bytes(p.done), now);
        return p;
    }

    private Done done(Held h) {
        return h.row.done() == null ? null : json.read(new String(h.row.done(), StandardCharsets.UTF_8), Done.class);
    }

    /**
     * Steps that come together were not done at the same moment: what the first has begun may have been finished when the player did the next. So they keep their distance.
     * But none is older than the last time the town was written, or than anybody can play on without a line: the device only says so.
     */
    private Played play(Held h, Done before, Map<String, String> known, List<Action> actions, long now) {
        List<Api.ActionAnswer> answers = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        Map<String, String> codes = new LinkedHashMap<>();
        long last = before.last;
        boolean fresh = false;
        long at = Math.min(now, Math.max(h.row.at(), now - LONGEST_AGO_MS));
        h.village.numbered = new TreeMap<>();
        for (Action a : actions) {
            at = Math.max(at, now - Math.max(0, a.ago));
            String code = known.get(a.id);
            if (code == null) {
                if (a.seq != last + 1) {
                    throw ApiException.conflict("SEQUENCE_GAP");
                }
                // the town does not know whether there is peace; and nobody signs a treaty while there is
                boolean peace = h.shieldUntil > now && !h.quiet || h.village.truceMs > 0;
                a.count = a.type.equals("gift") ? peace ? 2 : 1 : a.count;
                code = peace && rules.goods.signs(a) ? VillageRules.TREATY_RUNS : rules.apply(h.village, a, at);
                if (!code.equals(VillageRules.OK)) {
                    refused.add(code + " " + a.type.substring(0, Math.min(40, a.type.length())));
                } else {
                    int number = h.village.numbered.getOrDefault(a.made, a.made);
                    code = number == a.made ? "" : NUMBER + number;
                }
                fresh = true;
                known.put(a.id, code);
            }
            code = code.equals(VillageRules.OK) ? "" : code;
            Integer made = code.startsWith(NUMBER) ? Integer.valueOf(code.substring(NUMBER.length())) : null;
            boolean done = code.isEmpty() || made != null;
            rules.number(h.village, a, !done ? 0 : made != null ? made : a.made); // the same again for one that is new; for one that is known this is where it comes from
            last = Math.max(last, a.seq);
            codes.put(a.id, code);
            answers.add(new Api.ActionAnswer(a.id, done ? VillageRules.OK : code, made));
        }
        h.village.numbered = null;
        return new Played(answers, new Done(before.session, last, fresh ? codes : before.codes), fresh, refused);
    }

    /** Which of these have been answered in earlier sessions, and how. */
    private Map<String, String> known(long account, List<Action> actions) {
        List<Object> asked = new ArrayList<>(List.of(account));
        actions.forEach(a -> asked.add(a.id));
        Map<String, String> known = new HashMap<>();
        db.sql("SELECT action_id, code FROM action_log WHERE account_id = ? AND action_id IN (?" + ", ?".repeat(asked.size() - 2) + ")").params(asked)
                .query(r -> { known.put(r.getString(1), r.getString(2)); });
        return known;
    }

    /** This player has done something other than an ordinary action. */
    void busy(long account) {
        around.forget(account);
    }

    /** The name an app gives a step or a request, so that it counts once. The tables hold plain ASCII only. */
    static boolean named(String id) {
        return id != null && !id.isEmpty() && id.length() <= MAX_ID && id.chars().allMatch(c -> c > ' ' && c < 127);
    }

    /**
     * Whether this request is new. Everything outside the ordinary actions of a town asks here first, in the transaction
     * that does the work, so a repeat changes nothing.
     */
    boolean first(long account, String request, String code) {
        if (!named(request)) {
            throw ApiException.badRequest();
        }
        return db.sql("INSERT IGNORE INTO action_log (account_id, action_id, code, at) VALUES (?, ?, ?, ?)")
                .params(account, request, code, clock.millis()).update() > 0;
    }

    /**
     * What the town lacks for a price that is not one of its own actions is bought first, if the player has said yes to so many Crowns for it; 0 if nobody was asked. {@code held}: no more than its stores
     * could hold.
     */
    void topUp(Held h, Map<String, Long> price, long agreed, boolean held, long now) {
        TreeMap<String, Long> came = rules.haste.missing(h.village, price, 1);
        long had = h.village.amount(Goods.CROWNS);
        if (agreed > 0 && rules.haste.topUp(h.village, came, agreed, held)) {
            rules.goods.collected(h.village, came);
            came.put(Goods.CROWNS, h.village.amount(Goods.CROWNS) - had);
            book(h.id, null, "top-up", came, 1, now);
        }
    }

    /** Takes the price from the stores and books it, or refuses. */
    void pay(Held h, Map<String, Long> price, String reason, long now) {
        price.forEach((r, n) -> {
            long left = h.village.amount(r) - n;
            if (left < 0) {
                throw ApiException.conflict("NOT_ENOUGH");
            }
            h.village.resources.put(r, left);
        });
        book(h.id, null, reason, price, -1, now);
    }

    void book(long account, Long battle, String reason, Map<String, Long> amounts, int sign, long now) {
        Map<String, Long> booked = new TreeMap<>();
        amounts.forEach((what, n) -> {
            if (n != 0 && !what.startsWith(Goods.LOST)) { // what the stores had no room for never came in
                booked.put(what, sign * n);
            }
        });
        if (!booked.isEmpty()) {
            db.sql("INSERT INTO ledger (account_id, battle_id, reason, amounts, at) VALUES (?, ?, ?, ?, ?)").params(account, battle, reason, json.write(booked), now).update();
        }
    }

    /** The best players of this unit. */
    List<Api.Rank> best() {
        return boards.get("players", () -> db.sql("""
                SELECT a.name, v.rating, v.era, v.nation, a.id FROM village v JOIN account a ON a.id = v.account_id
                WHERE v.placed = TRUE ORDER BY v.rating DESC, v.account_id LIMIT 50""")
                .query((r, n) -> new Api.Rank(n + 1, r.getLong(5), r.getString(1), r.getInt(2), r.getInt(3), r.getString(4))).list());
    }

    /** The best players of all units, and the place of whoever asks; 0 before the first attack on another player. */
    public Api.Ranking ranking(long account) {
        record Mine(String name, int rating, int era, String nation, boolean placed) {}
        Mine me = db.sql("SELECT a.name, v.rating, v.era, v.nation, v.placed FROM village v JOIN account a ON a.id = v.account_id WHERE v.account_id = ?").param(account)
                .query((r, n) -> new Mine(r.getString(1), r.getInt(2), r.getInt(3), r.getString(4), r.getBoolean(5))).single();
        int place = !me.placed ? 0 : Boards.place(db, "SELECT 1 FROM village WHERE placed = TRUE AND (rating > ? OR rating = ? AND account_id < ?)", me.rating, me.rating, account);
        return new Api.Ranking(crowd.players(best()), new Api.Rank(crowd.place(place, me.rating), account, me.name, me.rating, me.era, me.nation));
    }
}
