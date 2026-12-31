package com.astra.server;

import com.astra.rules.Village;
import com.astra.rules.WarBase;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Towns as they lie in the database: the whole town in {@code village}, and in {@code step} what has changed since it was written there.
 *
 * <p>An ordinary action writes only the change, and nobody is locked while the rules are at work: the change counts only if the town still has the revision it was
 * made from. If not, nothing is written and the caller does it again under a lock. The packed towns are remembered here by their revision; so the database sends
 * one only to a server that does not have it. The revision is always the one the database has at that moment, so an old town is never taken for today's.
 */
@Service
class Stored {
    private static final Logger LOG = LoggerFactory.getLogger(Stored.class);
    private static final int LANES = 4;
    /** A change up to this length is always written as one, and a longer one as long as it is less than this part of the town. */
    private static final int SHORT = 400;
    private static final int PART = 4;

    /** A town, packed. */
    record Body(long revision, int schema, byte[] state, byte[] changed) {
        int size() {
            return 100 + state.length + (changed == null ? 0 : changed.length);
        }
    }

    /**
     * Everything one question brings about a town. {@code stepped}: there is a row in step that belongs to this town. {@code era}, {@code nation} and {@code post} are the ones
     * written beside it. {@code at}: when it was last written.
     */
    record Row(long id, String name, long base, boolean stepped, Body body, String nation, int era, int rating, boolean placed, long shieldUntil, boolean quiet,
               long raidedUntil, long heldBy, boolean scouted, long at, Long alliance, long allianceXp, int allianceStep, String laws, long lawsAt, long joinedAt,
               Seasons.Own season, byte[] token, long closedUntil, byte[] done, boolean post) {
        long revision() {
            return body.revision;
        }
    }

    private record Asked(long account, Body had) {}

    private record Step(long account, long had, long base, long at, byte[] changed, byte[] done, long stamp) {}

    private static final String REVISION = "IF(t.base = v.revision, t.revision, v.revision + COALESCE(t.revision, 0))"; // the second one if somebody has written the town by hand
    private static final String COLUMNS = """
            SELECT v.account_id, o.name, v.revision, COALESCE(t.base = v.revision, FALSE), %1$s, v.schema_no, IF(q.had = %1$s, NULL, v.state), IF(q.had = %1$s, NULL, t.changed),
              v.nation, v.era, v.rating, v.placed, v.shield_until, v.quiet, v.raided_until, v.held_by, v.scouted, GREATEST(v.updated_at, COALESCE(t.at, 0)),
              m.alliance_id, a.xp, s.step, a.laws, a.laws_at, m.joined_at, p.triumph, p.alliance_id, p.given, p.step, p.claimed, p.reached_at,
              e.token_hash, o.closed_until, t.done, v.post
            FROM """.formatted(REVISION) + " ";
    /** The rank of an alliance in the season helps those who have begun the season with it, or not begun it at all. */
    private static final String TABLES = """
             AS q (id, had) JOIN village v ON v.account_id = q.id JOIN account o ON o.id = v.account_id LEFT JOIN step t ON t.account_id = v.account_id
            LEFT JOIN session e ON e.account_id = v.account_id
            LEFT JOIN alliance_member m ON m.account_id = v.account_id LEFT JOIN alliance a ON a.id = m.alliance_id
            LEFT JOIN season_player p ON p.season = ? AND p.account_id = v.account_id
            LEFT JOIN season_alliance s ON s.season = ? AND s.alliance_id = m.alliance_id AND COALESCE(p.alliance_id, m.alliance_id) = m.alliance_id""";

    private final JdbcClient db;
    private final Json json;
    private final Seasons seasons;
    private final Clock clock;
    private final Memory<Body> known;
    private final boolean remembers;
    private final Coach<Asked, Row> reading;
    private final Coach<Step, Boolean> writing;

    Stored(JdbcClient db, Json json, Seasons seasons, Clock clock, AstraServer.Settings settings) {
        this.db = db;
        this.json = json;
        this.seasons = seasons;
        this.clock = clock;
        this.remembers = settings.rowMemoryMb() > 0;
        this.known = new Memory<>((long) settings.rowMemoryMb() << 20, Body::size);
        this.reading = new Coach<>(LANES, settings.gatherMs(), all -> read(all, ""));
        this.writing = new Coach<>(LANES, settings.gatherMs(), this::write);
    }

    // ------------------------------------------------------------------ reading

    /** As it is at the moment, or null: it is not here. */
    Row find(long account) {
        Row row = reading.ask(new Asked(account, known.get(account)));
        if (row != null) {
            remember(account, row.body);
        }
        return row;
    }

    /**
     * Nobody else can change it until the end of the transaction; or null: it is not here. Under a heavy load MySQL has said that, about once in thousands of times, of towns that were
     * there and that somebody else was just writing. So whoever gets nothing asks again before he tells a player that the town has moved away.
     */
    Row lock(long account) {
        Row row = locked(account);
        if (row == null && db.sql("SELECT COUNT(*) FROM village WHERE account_id = ?").param(account).query(Integer.class).single() > 0) {
            row = locked(account);
            LOG.warn("town {} was there, but not found at first; the second time: {}", account, row != null);
            if (row == null) {
                throw new PessimisticLockingFailureException("town " + account); // the app comes again
            }
        }
        return row;
    }

    private Row locked(long account) {
        return read(List.of(new Asked(account, known.get(account))), " FOR UPDATE OF v, t").get(0);
    }

    private List<Row> read(List<Asked> all, String how) {
        int season = seasons.number(clock.millis());
        List<Object> params = new ArrayList<>();
        Map<Long, Body> had = new HashMap<>();
        for (Asked q : all) {
            params.addAll(List.of(q.account, q.had == null ? -1L : q.had.revision));
            had.put(q.account, q.had);
        }
        // the same player may be in it twice, and may have asked with another one in mind
        boolean twice = had.size() < all.size();
        for (int i = all.size(); i < Coach.rows(all.size()); i++) {
            params.addAll(List.of(0L, 0L));
        }
        if (twice) {
            for (int i = 0; i < all.size(); i++) {
                params.set(2 * i + 1, -1L);
            }
        }
        params.addAll(List.of(season, season));
        Map<Long, Row> found = new HashMap<>();
        db.sql(COLUMNS + Coach.table(all.size(), "?, ?") + TABLES + how).params(params).query(r -> {
            Row row = row(r, had.get(r.getLong(1)));
            found.put(row.id, row);
        });
        return all.stream().map(q -> found.get(q.account)).toList();
    }

    private static Row row(ResultSet r, Body had) throws SQLException {
        byte[] state = r.getBytes(7);
        boolean stepped = r.getBoolean(4);
        Body body = state == null ? had : new Body(r.getLong(5), r.getInt(6), state, stepped ? r.getBytes(8) : null);
        return new Row(r.getLong(1), r.getString(2), r.getLong(3), stepped, body, r.getString(9), r.getInt(10), r.getInt(11), r.getBoolean(12), r.getLong(13),
                r.getBoolean(14), r.getLong(15), r.getLong(16), r.getBoolean(17), r.getLong(18), r.getObject(19, Long.class), r.getLong(20), r.getInt(21), r.getString(22),
                r.getLong(23), r.getLong(24),
                new Seasons.Own(r.getInt(25), r.getObject(26, Long.class), r.getInt(27), r.getInt(28), r.getInt(29), r.getLong(30)), r.getBytes(31), r.getLong(32), r.getBytes(33), r.getBoolean(34));
    }

    /** {@code base}: the town in village.state, if it had to be read for this; else null. */
    record Opened(Village village, JsonNode base) {}

    Opened open(Body b) {
        if (b.changed == null) {
            return new Opened(json.unpackVillage(b.state, b.schema), null);
        }
        JsonNode base = json.parse(Packed.unpack(b.state));
        return new Opened(json.village(Change.into(base, json.parse(Packed.unpack(b.changed))), b.schema), base);
    }

    // ------------------------------------------------------------------ writing

    /**
     * Writes the town after an ordinary action, if it still is the one that was read. {@code fits}: nothing has changed that stands in a column of its own. False if somebody
     * was faster; then nothing was written. {@code base}: see {@link Opened}.
     */
    boolean replace(Row was, JsonNode base, Village v, int era, byte[] done, long now) {
        byte[] text = json.bytes(v);
        byte[] changed = was.body.schema == Village.SCHEMA && era == was.era && v.nation.equals(was.nation) && WarBase.ready(v) == was.post ? change(was.body, base, text) : null;
        Body next;
        boolean written;
        if (changed != null) {
            next = new Body(was.revision() + 1, Village.SCHEMA, was.body.state, changed);
            written = writing.ask(new Step(was.id, was.revision(), was.base, now, changed, done, ThreadLocalRandom.current().nextLong()));
        } else {
            next = new Body(was.revision() + 1, Village.SCHEMA, Packed.pack(text), null);
            written = db.sql("""
                    UPDATE village v JOIN step t ON t.account_id = v.account_id SET v.schema_no = ?, v.revision = ?, v.state = ?, v.nation = ?, v.era = ?, v.post = ?, v.updated_at = ?,
                      t.revision = ?, t.base = ?, t.at = ?, t.changed = NULL, t.done = ?
                    WHERE v.account_id = ? AND v.revision = ? AND t.base = ? AND t.revision = ?""")
                    .params(Village.SCHEMA, next.revision, next.state, v.nation, era, WarBase.ready(v), now, next.revision, next.revision, now, done, was.id, was.base, was.base, was.revision())
                    .update() > 0;
        }
        if (written) {
            remember(was.id, next);
        }
        return written;
    }

    /** What leads from the town in village.state to this one, packed. Null if it is better written as a whole. */
    private byte[] change(Body was, JsonNode base, byte[] text) {
        base = base != null ? base : json.parse(Packed.unpack(was.state));
        JsonNode now = json.parse(text);
        JsonNode change = Change.between(base, now);
        change = change == null ? json.parse("{}".getBytes(java.nio.charset.StandardCharsets.US_ASCII)) : change;
        byte[] packed = Packed.pack(json.bytes(change));
        // whoever reads it has to come to exactly this town: tried before anybody relies on it
        return packed.length <= Math.max(SHORT, was.state.length / PART) && Change.into(base, change).equals(now) ? packed : null;
    }

    private List<Boolean> write(List<Step> all) {
        List<Step> sorted = new ArrayList<>(all);
        sorted.sort(java.util.Comparator.comparingLong(Step::account)); // two servers never wait for each other
        List<Object> params = new ArrayList<>();
        for (Step s : sorted) {
            params.addAll(Arrays.asList(s.account, s.had, s.base, s.at, s.changed, s.done, s.stamp));
        }
        for (int i = all.size(); i < Coach.rows(all.size()); i++) {
            params.addAll(Arrays.asList(0L, 0L, 0L, 0L, new byte[0], new byte[0], 0L));
        }
        int done = db.sql("UPDATE " + Coach.table(all.size(), "?, ?, ?, ?, CAST(? AS BINARY), CAST(? AS BINARY), ?") + """
                 AS n (id, had, base, at, changed, done, stamp) JOIN step t ON t.account_id = n.id AND t.revision = n.had AND t.base = n.base
                SET t.revision = n.had + 1, t.at = n.at, t.changed = n.changed, t.done = n.done, t.stamp = n.stamp""").params(params).update();
        if (done == all.size() && all.stream().map(Step::account).distinct().count() == done) {
            return all.stream().map(s -> true).toList();
        }
        if (all.size() == 1) {
            return List.of(false);
        }
        Map<Long, Long> stamps = new HashMap<>();
        List<Object> ids = new ArrayList<>(all.stream().map(s -> (Object) s.account).toList());
        db.sql("SELECT account_id, stamp FROM step WHERE account_id IN (?" + ", ?".repeat(ids.size() - 1) + ")").params(ids).query(r -> {
            stamps.put(r.getLong(1), r.getLong(2));
        });
        return all.stream().map(s -> Long.valueOf(s.stamp).equals(stamps.get(s.account))).toList();
    }

    /** Everything about a town that was locked, as a whole. */
    void save(Towns.Held h, int era, long now) {
        Body next = new Body(h.revision + 1, Village.SCHEMA, json.pack(h.village), null);
        db.sql("""
                UPDATE village v LEFT JOIN step t ON t.account_id = v.account_id SET v.schema_no = ?, v.revision = ?, v.state = ?, v.nation = ?, v.era = ?, v.post = ?, v.rating = ?, v.placed = ?,
                  v.shield_until = ?, v.quiet = ?, v.raided_until = ?, v.held_by = ?, v.scouted = ?, v.updated_at = ?,
                  t.revision = ?, t.base = ?, t.at = ?, t.changed = NULL WHERE v.account_id = ?""")
                .params(Village.SCHEMA, next.revision, next.state, h.village.nation, era, WarBase.ready(h.village), h.rating, h.placed, h.shieldUntil, h.quiet, h.raidedUntil, h.heldBy, h.scouted, now,
                        next.revision, next.revision, now, h.id)
                .update();
        if (TransactionSynchronizationManager.isSynchronizationActive()) { // it may still be taken back
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (remembers) {
                        known.put(h.id, next);
                    }
                }
            });
        }
    }

    /** What the last request of the session that is playing has brought. The town has just been saved with this revision. */
    void done(long account, long revision, byte[] done, long now) {
        db.sql("""
                INSERT INTO step (account_id, revision, base, at, done, stamp) VALUES (?, ?, ?, ?, ?, 0)
                ON DUPLICATE KEY UPDATE done = VALUES(done)""").params(account, revision, revision, now, done).update();
    }

    /** In a transaction somebody may see what is never going to be true. */
    private void remember(long account, Body b) {
        if (remembers && !TransactionSynchronizationManager.isActualTransactionActive() && known.get(account) != b) {
            known.put(account, b);
        }
    }
}
