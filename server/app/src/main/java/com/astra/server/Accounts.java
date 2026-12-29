package com.astra.server;

import com.astra.rules.Village;
import jakarta.annotation.PreDestroy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Guest accounts and sessions. Every device has a secret of its own, 256 random bits; only their hashes are stored. */
@Service
public class Accounts {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long SEEN_EVERY_MS = 30_000;
    private static final int TOGETHER = 500;
    /** Whoever has not been heard of for so long is asked about again. */
    private static final long FORGET_MS = 300_000;

    private final JdbcClient db;
    private final Towns towns;
    private final GameData data;
    private final Links links;
    private final Numbers numbers;
    private final Bell bell;
    private final int unit;
    private final Clock clock;
    private final boolean atOnce;
    private final String sumOfData;
    /** Who has been heard of since the last time it was written down. */
    private final Map<Long, Long> heard = new ConcurrentHashMap<>();
    /** The sessions this server has asked the database about, by the sum of their token. What was found with a token never changes; only whether it is still good. */
    private final Map<ByteBuffer, Known> known = new ConcurrentHashMap<>();
    private final boolean remembers;

    private static final class Known {
        final Session session;
        /** When it was last used, and when it was last noted that the player is there. */
        volatile long used, noted;

        Known(Session session, long used, long noted) {
            this.session = session;
            this.used = used;
            this.noted = noted;
        }
    }

    Accounts(JdbcClient db, Towns towns, GameData data, Links links, Numbers numbers, Clock clock, Bell bell, AstraServer.Settings settings) {
        this.bell = bell;
        this.db = db;
        this.towns = towns;
        this.data = data;
        this.links = links;
        this.numbers = numbers;
        this.unit = settings.unit().number();
        this.clock = clock;
        this.atOnce = settings.seenAtOnce();
        this.remembers = settings.rememberMs() > 0;
        this.sumOfData = Slim.sum(data.json());
    }

    @Transactional
    public Api.Registered register() {
        long now = clock.millis();
        String secret = newSecret();
        long id = numbers.next(Numbers.ACCOUNT);
        db.sql("INSERT INTO account (id, name, secret_hash, created_at) VALUES (?, ?, ?, ?)")
                .params(id, "Town " + id % Units.SPAN + (unit == Units.FIRST ? "" : "-" + unit), hash(secret), now).update();
        towns.create(id, Village.create(data.content(), now), now);
        return new Api.Registered(id, secret);
    }

    /** What the app speaks is written down with the session, and so are the game data it is told to use: no later request has to name them. */
    public Api.SessionOpened signIn(Api.SignIn who, int protocol) {
        record Row(byte[] secret, long closedUntil) {}
        Row known = db.sql("SELECT secret_hash, closed_until FROM account WHERE id = ?").param(who.accountId())
                .query((r, n) -> new Row(r.getBytes(1), r.getLong(2))).optional().orElse(new Row(new byte[0], 0));
        byte[] key = hash(who.secret() == null ? "" : who.secret());
        if (!MessageDigest.isEqual(known.secret, key) && !links.opens(who.accountId(), key)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNKNOWN_ACCOUNT");
        }
        long now = clock.millis();
        checkOpen(known.closedUntil, now);
        String token = Units.mark(unit) + random(16); // it goes along with every request, and is good only until the next sign-in
        db.sql("""
                INSERT INTO session (account_id, token_hash, opened_at, seen_at, protocol, content) VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE token_hash = VALUES(token_hash), opened_at = VALUES(opened_at), seen_at = VALUES(seen_at),
                  protocol = VALUES(protocol), content = VALUES(content)""")
                .params(who.accountId(), hash(token), now, now, protocol, data.content().version).update();
        bell.town(who.accountId()); // if another device still has a line, it finds out now that its session is over
        return new Api.SessionOpened(token, data.content().version, sumOfData, data.wordVersions(), towns.view(who.accountId()), null, null);
    }

    /** The people who run the game can close a town: UPDATE account SET closed_until = ... */
    static void checkOpen(long closedUntil, long now) {
        if (closedUntil > now) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TOWN_CLOSED");
        }
    }

    /** Whose session it is, what the app speaks, and the version of the game data it has. */
    public record Session(long account, int protocol, String content) {}

    /**
     * Whose session it was when this server last asked. That is enough for a request that proves it itself with its own question to the database
     * ({@link Towns#act}, {@link Battles#orders}); everything else needs {@link #require}.
     */
    public Session suppose(String token) {
        Known k = remembers ? known.get(ByteBuffer.wrap(hash(token))) : null;
        if (k == null) {
            return require(token);
        }
        long now = clock.millis();
        k.used = now;
        if (now - k.noted > SEEN_EVERY_MS) {
            k.noted = now;
            heard(k.session.account, now);
        }
        return k.session;
    }

    private void heard(long account, long now) {
        heard.put(account, now);
        if (atOnce) {
            writeSeen();
        }
    }

    @Scheduled(fixedDelay = FORGET_MS)
    void forgetSessions() {
        long now = clock.millis();
        known.values().removeIf(k -> now - k.used > FORGET_MS);
    }

    /** The session behind a token, or a refusal: it was replaced by another sign-in. */
    public Session require(String token) {
        long now = clock.millis();
        record Row(Session session, long seen, long closedUntil, boolean away) {}
        Row row = db.sql("SELECT s.account_id, s.seen_at, a.closed_until, s.protocol, s.content, a.away IS NOT NULL FROM session s JOIN account a ON a.id = s.account_id WHERE s.token_hash = ?")
                .param(hash(token)).query((r, n) -> new Row(new Session(r.getLong(1), r.getInt(4), r.getString(5)), r.getLong(2), r.getLong(3), r.getBoolean(6))).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_ENDED"));
        if (row.away) {
            throw Moves.signInAnew();
        }
        checkOpen(row.closedUntil, now);
        boolean note = now - row.seen > SEEN_EVERY_MS;
        if (note) {
            heard(row.session.account, now);
        }
        if (remembers) {
            known.put(ByteBuffer.wrap(hash(token)), new Known(row.session, now, note ? now : row.seen));
        }
        return row.session;
    }

    /** Writes down who is there, everybody together: one by one this would be a good part of all that the database has to write. */
    @PreDestroy
    @Scheduled(fixedDelay = 2_000, initialDelay = 2_000)
    void writeSeen() {
        List<Object[]> some = new ArrayList<>();
        for (Long account : heard.keySet()) {
            Long at = heard.remove(account);
            if (at != null) {
                some.add(new Object[] {account, at});
            }
        }
        some.sort(Comparator.comparingLong(row -> (Long) row[0])); // two servers never wait for each other
        for (int from = 0; from < some.size(); from += TOGETHER) {
            List<Object[]> part = some.subList(from, Math.min(some.size(), from + TOGETHER));
            List<Object> all = new ArrayList<>();
            part.forEach(row -> Collections.addAll(all, row));
            db.sql("UPDATE session s JOIN (VALUES " + String.join(", ", Collections.nCopies(part.size(), "ROW(?, ?)"))
                    + ") AS h (account, at) ON s.account_id = h.account SET s.seen_at = GREATEST(s.seen_at, h.at)").params(all).update();
        }
    }

    static byte[] hash(String secret) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String newSecret() {
        return random(32);
    }

    private static String random(int many) {
        byte[] bytes = new byte[many];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
