package com.astra.server;

import com.astra.rules.Goods;
import java.time.Clock;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Link Device. A device that has a town shows a code for some minutes. Another one that enters it gets a key of its own to this town, and from then on both can
 * play it, one at a time. Nobody is asked for a name, an address or a password: the player is whoever holds a device with the town.
 */
@Service
public class Links {
    /** Without the letters for the unit. */
    static final int LENGTH = 10;
    static final String UNKNOWN = "UNKNOWN_LINK";
    private static final long VALID_MS = 10 * 60_000L;
    /** Beside the first one. */
    private static final int MOST = 5;
    /** So long a device that was linked cannot shut out the others: whoever was talked out of a code has this time to notice it. */
    static final long NEW_MS = 3 * 24 * 3_600_000L;

    private final JdbcClient db;
    private final Towns towns;
    private final Watch watch;
    private final Units units;
    private final Clock clock;

    Links(JdbcClient db, Towns towns, Watch watch, Units units, Clock clock) {
        this.db = db;
        this.towns = towns;
        this.watch = watch;
        this.units = units;
        this.clock = clock;
    }

    /** A new code for this town. The last one is void. */
    @Transactional
    public Api.Link offer(long account) {
        lock(account);
        int linked = db.sql("SELECT COUNT(*) FROM account_key WHERE account_id = ?").param(account).query(Integer.class).single();
        if (linked >= MOST) {
            throw ApiException.conflict("TOO_MANY_DEVICES");
        }
        String code = units.letters() + Recruits.letters(LENGTH);
        long until = clock.millis() + VALID_MS;
        db.sql("INSERT INTO link_code (account_id, code_hash, until_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE code_hash = VALUES(code_hash), until_at = VALUES(until_at)")
                .params(account, Accounts.hash(code), until).update();
        return new Api.Link(code, until, linked + 1);
    }

    /** The town a code leads to, so that the player can see whether it is the right one. */
    @Transactional
    public Api.Linked look(long account, String typed) {
        Towns.Held h = towns.peek(behind(account, clean(typed)));
        return new Api.Linked(h.name, h.village.nation, towns.era(h), h.village.amount(Goods.CROWNS), h.rating);
    }

    /** Uses up the code. The town the device has had so far stays as it is; whoever has no other device with it cannot reach it any more. */
    @Transactional
    public Api.Registered use(long account, String typed) {
        String code = clean(typed);
        long town = behind(account, code);
        lock(town);
        long now = clock.millis();
        if (db.sql("DELETE FROM link_code WHERE account_id = ? AND code_hash = ? AND until_at > ?").params(town, Accounts.hash(code), now).update() == 0) {
            throw unknown(); // somebody else was faster
        }
        String secret = Accounts.newSecret();
        db.sql("INSERT INTO account_key (account_id, secret_hash, created_at) VALUES (?, ?, ?)").params(town, Accounts.hash(secret), now).update();
        return new Api.Registered(town, secret);
    }

    /**
     * Only the device with this key keeps the town, and a code that somebody may have asked for is void. From now on it has another key, which it has thought of
     * itself: the old one may lie on more devices, because the backup of a phone takes it along. A repeat finds the new key and changes nothing.
     */
    @Transactional
    public Api.Link alone(long account, Api.Unlink me) {
        if (me.next() == null || me.next().length() < Accounts.newSecret().length()) {
            throw ApiException.badRequest();
        }
        byte[] key = Accounts.hash(me.secret() == null ? "" : me.secret()), next = Accounts.hash(me.next());
        lock(account);
        if (!isFirst(account, next)) {
            if (!isFirst(account, key)) {
                long since = db.sql("SELECT created_at FROM account_key WHERE account_id = ? AND secret_hash = ?").params(account, key).query(Long.class).optional()
                        .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNKNOWN_ACCOUNT"));
                if (clock.millis() - since < NEW_MS) {
                    throw ApiException.conflict("LINKED_LATELY");
                }
            }
            db.sql("UPDATE account SET secret_hash = ? WHERE id = ?").params(next, account).update();
        }
        db.sql("DELETE FROM account_key WHERE account_id = ?").param(account).update();
        return offer(account);
    }

    private boolean isFirst(long account, byte[] key) {
        return db.sql("SELECT COUNT(*) FROM account WHERE id = ? AND secret_hash = ?").params(account, key).query(Integer.class).single() > 0;
    }

    /** Whether a device that was linked has this key. */
    boolean opens(long account, byte[] key) {
        return db.sql("SELECT COUNT(*) FROM account_key WHERE account_id = ? AND secret_hash = ?").params(account, key).query(Integer.class).single() > 0;
    }

    void tidy(long now) {
        db.sql("DELETE FROM link_code WHERE until_at < ?").param(now).update();
    }

    /** Whatever changes the devices of a town does so one after the other. */
    private void lock(long account) {
        db.sql("SELECT id FROM account WHERE id = ? FOR UPDATE").param(account).query(Long.class).single();
    }

    private long behind(long account, String code) {
        long town = db.sql("SELECT account_id FROM link_code WHERE code_hash = ? AND until_at > ?").params(Accounts.hash(code), clock.millis())
                .query(Long.class).optional().orElse(0L);
        if (town == 0) {
            watch.note(account, Watch.REFUSED, "link"); // somebody who tries many of them is to be seen
            throw unknown();
        }
        if (town == account) {
            throw ApiException.conflict("SAME_TOWN");
        }
        return town;
    }

    private static ApiException unknown() {
        return ApiException.conflict(UNKNOWN);
    }

    /** As people type it: with a gap or a dash, in small letters. */
    static String clean(String typed) {
        return typed == null ? "" : typed.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
    }
}
