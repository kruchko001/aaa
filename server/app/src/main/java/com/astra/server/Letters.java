package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.RewardDef;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

/**
 * Letters for the inbox: from the people who run the game to one town or to everybody, perhaps with a gift, and from the leaders of an alliance to all of its
 * members. A letter leaves the inbox when it has been read or its gift was claimed. Knows nothing of towns; whoever gives out the gift is {@link Prizes}.
 */
@Component
public class Letters {
    private static final Logger LOG = LoggerFactory.getLogger(Letters.class);
    private static final long DAY = 24 * 3_600_000L;
    private static final int LISTED = 50;
    /** The language every letter has, and the name for one of the ready-made phrases. */
    private static final String ENGLISH = "en";
    private static final String PHRASE = "say";
    private static final TypeReference<TreeMap<String, List<String>>> WORDS = new TypeReference<>() {};
    /** The letters this player has not dealt with. One to many reaches those who were there when it was sent. */
    private static final String OPEN = """
             FROM account a LEFT JOIN alliance_member m ON m.account_id = a.id
            JOIN letter l ON l.reader IN ('all', CONCAT('town:', a.id), CONCAT('alliance:', m.alliance_id))
            WHERE a.id = ? AND l.from_at <= ? AND l.until_at > ?
              AND (l.newcomers OR l.reader LIKE 'town:%' OR l.from_at >= IF(l.reader = 'all', a.created_at, m.joined_at))
              AND NOT EXISTS (SELECT 1 FROM letter_done d WHERE d.letter_id = l.id AND d.account_id = a.id)""";

    /** How many there are: account, now, now. */
    static final String WAITING = "SELECT COUNT(*)" + OPEN;

    private final JdbcClient db;
    private final Json json;
    private final Content content;

    Letters(JdbcClient db, Json json, Content content) {
        this.db = db;
        this.json = json;
        this.content = content;
    }

    /** The newest first, in this language if they were written in it. */
    List<Api.Letter> list(long account, String language, long now) {
        return db.sql("SELECT l.id, l.words, l.gift, l.from_at, l.until_at" + OPEN + " ORDER BY l.from_at DESC, l.id DESC LIMIT " + LISTED)
                .params(account, now, now).query((r, n) -> letter(r.getLong(1), r.getString(2), r.getString(3), language, r.getLong(4), r.getLong(5))).list()
                .stream().filter(Objects::nonNull).toList();
    }

    /** Null for one that somebody has written wrongly: the others can be read all the same. */
    private Api.Letter letter(long id, String words, String gift, String language, long at, long until) {
        try {
            Map<String, List<String>> all = json.read(words, WORDS);
            List<String> said = all.get(PHRASE);
            List<String> text = said != null ? said : all.getOrDefault(language, all.get(ENGLISH));
            return new Api.Letter(id, said != null ? text.get(0) : "", said != null ? "" : text.get(0), text.get(1), gift(gift), at, until);
        } catch (RuntimeException e) {
            LOG.error("letter {} cannot be read and is not shown", id, e);
            return null;
        }
    }

    private RewardDef gift(String text) {
        if (text == null) {
            return null;
        }
        RewardDef gift = json.read(text, RewardDef.class);
        for (String id : gift.loot.keySet()) {
            if (content.currency(id) == null && content.resources.stream().noneMatch(r -> r.id.equals(id))) {
                throw new IllegalStateException("there is no " + id);
            }
        }
        for (String id : gift.items.keySet()) {
            if (content.item(id) == null && content.tactic(id) == null) {
                throw new IllegalStateException("there is no item " + id);
            }
        }
        return gift;
    }

    /** Takes a letter out of the inbox and returns what lay in it, null for nothing. */
    RewardDef open(long account, long letter, long now) {
        record Found(String gift) {}
        Found found = db.sql("SELECT l.gift" + OPEN + " AND l.id = ?").params(account, now, now, letter).query((r, n) -> new Found(r.getString(1))).optional()
                .orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        done(account, letter, now);
        return gift(found.gift);
    }

    private void done(long account, long letter, long now) {
        db.sql("INSERT INTO letter_done (letter_id, account_id, at) VALUES (?, ?, ?)").params(letter, account, now).update();
    }

    /** One of the ready-made phrases to everybody in the alliance, once a day. The alliance is locked by the caller. */
    void toAll(long account, long alliance, String name, int phrase, long now) {
        String reader = "alliance:" + alliance;
        if (db.sql("SELECT COUNT(*) FROM letter WHERE reader = ? AND until_at > ? AND from_at > ?").params(reader, now, now - DAY).query(Integer.class).single() > 0) {
            throw ApiException.conflict("ONE_A_DAY");
        }
        KeyHolder key = new GeneratedKeyHolder();
        db.sql("INSERT INTO letter (reader, words, from_at, until_at) VALUES (?, ?, ?, ?)")
                .params(reader, json.write(Map.of(PHRASE, List.of(name, "" + phrase))), now, now + 3 * DAY).update(key, "id");
        done(account, key.getKey().longValue(), now); // whoever wrote it knows it
    }

    /** A letter of long ago, first who has dealt with it, in portions: one to all has been read by everybody. True if there is more. */
    boolean tidyOne(long now) {
        Long letter = db.sql("SELECT id FROM letter WHERE until_at < ? ORDER BY until_at LIMIT 1").param(now - 30 * DAY).query(Long.class).optional().orElse(null);
        return letter != null && (db.sql("DELETE FROM letter_done WHERE letter_id = ? LIMIT 2000").param(letter).update() == 2000
                || db.sql("DELETE FROM letter WHERE id = ?").param(letter).update() == 1);
    }
}
