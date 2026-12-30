package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.AllianceDef;
import com.astra.content.Content.TacticDef;
import com.astra.content.Content.UnitDef;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.rules.WarBase;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who belongs together, who may do what, and troops donated from town to town. Locks are taken in the order
 * alliance, member, towns by rising account id, war.
 */
@Service
public class Alliances {
    static final int ALLY = 0;
    static final int COUNCIL = 1;
    static final int CO_LEADER = 2;
    static final int LEADER = 3;
    private static final int EMBLEMS = 12;
    private static final long HERE_MS = 3 * 60_000L;
    private static final long SHOUT_MS = 10_000L;
    private static final long DAY_MS = 86_400_000L;
    /** An alliance in which nobody has been for so long is no longer recommended. */
    private static final long QUIET_MS = 5 * DAY_MS;
    /** Letters and pictures of which nothing can be seen. */
    private static final String BLANK = "\\u115F\\u1160\\u2800\\u3164\\uFFA0";
    private static final Pattern SEEN = Pattern.compile("[\\p{L}\\p{N}\\p{P}\\p{S}&&[^" + BLANK + "]]");
    private static final Pattern NAME = Pattern.compile("(?!.*[" + BLANK + "])[\\p{L}\\p{N}](?:[\\p{L}\\p{N} '\\-]{1,22})[\\p{L}\\p{N}]");
    /** A message, as long as the field in the app allows; and so many of one member within so long a time. */
    private static final int LONGEST_CHAT = 160, MOST_CHATS = 5, LONGEST_MOTTO = 80;
    private static final Pattern LANGUAGE = Pattern.compile("[a-z]{2}|");
    /** A leader who has not been here for so long is replaced. */
    private static final long LEFT_MS = 31 * DAY_MS;
    private static final long CHAT_WITHIN_MS = 20_000;
    private static final String ROW = "id, name, emblem, doors, min_rating, xp, members, glory, wins, medals, motto, language";

    /** After these every ally's town has something else to say of the alliance: calls, requests, letters, laws, standing, its name. */
    private static final java.util.Set<String> COUNTED = java.util.Set.of("leave", "mail", "call", "send", "law", "askHelp", "help", "accept", "refuse", "edit", "raise", "lower", "handover", "remove", "search", "stopSearch");

    /** The last request for troops, kept with the town while it is in no alliance. */
    private static final String CALL = "call";

    private record Place(long alliance, int standing) {}

    private final JdbcClient db;
    private final Towns towns;
    private final Wars wars;
    private final Neighbours neighbours;
    private final Parliament parliament;
    private final Tournament tournament;
    private final Letters letters;
    private final VillageRules rules;
    private final Content content;
    private final AllianceDef alliances;
    private final Clock clock;
    private final Boards boards;
    private final Bell bell;
    private final Crowd crowd;
    private final Numbers numbers;

    private final Coach<Asked, List<Api.News>> board;

    Alliances(JdbcClient db, Towns towns, Wars wars, Neighbours neighbours, Parliament parliament, Tournament tournament, Letters letters, VillageRules rules, Content content,
              Clock clock, Boards boards, Crowd crowd, Numbers numbers, Bell bell, AstraServer.Settings settings) {
        this.bell = bell;
        this.db = db;
        this.towns = towns;
        this.wars = wars;
        this.neighbours = neighbours;
        this.parliament = parliament;
        this.tournament = tournament;
        this.letters = letters;
        this.rules = rules;
        this.content = content;
        this.alliances = content.alliances;
        this.clock = clock;
        this.boards = boards;
        this.crowd = crowd;
        this.numbers = numbers;
        this.board = new Coach<>(2, 4 * settings.gatherMs(), this::news);
    }

    // ------------------------------------------------------------------ doing

    /** Everything a player does with an alliance. A repeated id changes nothing. */
    @Transactional
    public void act(long account, String verb, Api.AllianceRequest q) {
        if (!towns.first(account, q.id(), "ALLIANCE")) {
            return;
        }
        long now = clock.millis();
        bell.by(account, () -> {
            switch (verb) {
                case "found" -> found(account, q, now);
                case "join" -> join(account, q.target(), now);
                default -> asMember(account, verb, q, now);
            }
        });
    }

    private void asMember(long account, String verb, Api.AllianceRequest q, long now) {
        Place me = member(account);
        String name = nameOf(account);
        switch (verb) {
            case "leave" -> leave(account, me, name, now);
            case "say" -> say(account, me, name, q.count(), now);
            case "chat" -> chat(account, me, name, q.name(), now);
            case "unsay" -> unsay(account, me, name, q.target(), now);
            case "complain" -> complain(account, me, q.target(), now);
            case "mail" -> {
                need(me, CO_LEADER);
                phrase(q.count());
                letters.toAll(account, me.alliance, name, q.count(), now);
            }
            case "challenge" -> neighbours.open(account, me.alliance, name, q.count() > 0, now);
            case "withdraw" -> neighbours.close(account);
            case "share" -> neighbours.share(account, me.alliance, name, q.target(), now);
            case "ready" -> {
                if (q.count() > 0 && !WarBase.ready(towns.peek(account).village)) {
                    throw ApiException.conflict(VillageRules.FACILITY_REQUIRED);
                }
                db.sql("UPDATE alliance_member SET war_ready = ? WHERE account_id = ?").params(q.count() > 0, account).update();
            }
            case "call" -> call(account, me, name, q.name(), now);
            case "send" -> send(account, me, name, q, now);
            case "reinforce" -> reinforce(account, me, name, q, now);
            case "askTroops" -> wars.askTroops(account, me.alliance, name, now);
            case "law" -> parliament.contribute(account, me.alliance, name, q.name(), q.unit(), q.crowns(), now);
            case "highlight" -> {
                need(me, CO_LEADER);
                parliament.highlight(me.alliance, name, q.name(), now);
            }
            case "askHelp" -> parliament.ask(account, me.alliance, q.unit(), q.target(), now);
            case "help" -> parliament.help(account, me.alliance, q.target(), now);
            case "accept", "refuse" -> {
                need(me, COUNCIL);
                answer(me.alliance, q.target(), verb.equals("accept"), name, now);
            }
            case "edit" -> {
                need(me, LEADER);
                edit(me.alliance, q);
            }
            case "raise", "lower", "remove", "handover" -> rank(account, me, verb, q.target(), q.count() - 1, name, now);
            case "search" -> {
                need(me, CO_LEADER);
                wars.search(me.alliance, q.count(), now);
                wars.news(me.alliance, now, "war-search", name, "", q.count());
            }
            case "stopSearch" -> {
                need(me, CO_LEADER);
                wars.stopSearch(me.alliance);
            }
            default -> throw ApiException.badRequest();
        }
        if (COUNTED.contains(verb)) {
            bell.alliance(me.alliance, Bell.TOWN);
        }
    }

    private static void need(Place me, int standing) {
        if (me.standing < standing) {
            throw ApiException.conflict("NOT_ALLOWED");
        }
    }

    private String nameOf(long account) {
        return db.sql("SELECT name FROM account WHERE id = ?").param(account).query(String.class).single();
    }

    /** Locks the alliance first, so that two changes in one alliance never overlap. */
    private Place member(long account) {
        Long alliance = db.sql("SELECT alliance_id FROM alliance_member WHERE account_id = ?").param(account).query(Long.class).optional().orElse(null);
        if (alliance != null) {
            db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(alliance).query(Long.class).optional();
            Place p = db.sql("SELECT alliance_id, standing FROM alliance_member WHERE account_id = ? FOR UPDATE").param(account)
                    .query((r, n) -> new Place(r.getLong(1), r.getInt(2))).optional().orElse(null);
            if (p != null && p.alliance == alliance) {
                return p;
            }
        }
        throw ApiException.conflict("NO_ALLIANCE");
    }

    static String clean(String words) {
        return words == null ? "" : words.replaceAll("[\\p{C}\\s]+", " ").strip();
    }

    private void check(Api.AllianceRequest q, boolean named) {
        if ((named && (q.name() == null || !NAME.matcher(q.name()).matches())) || q.emblem() < 0 || q.emblem() >= EMBLEMS || !List.of("open", "ask").contains(String.valueOf(q.doors()))
                || q.minRating() < 0 || q.minRating() > 10_000 || motto(q).length() > LONGEST_MOTTO || !LANGUAGE.matcher(language(q)).matches()) {
            throw ApiException.badRequest();
        }
    }

    private static String motto(Api.AllianceRequest q) {
        return plain(q.motto());
    }

    private static String language(Api.AllianceRequest q) {
        return q.language() == null ? "" : q.language();
    }

    /** The leader changes what they like, as often as they like; without a name it stays the old one. */
    private void edit(long alliance, Api.AllianceRequest q) {
        check(q, q.name() != null && !q.name().isEmpty());
        try {
            db.sql("UPDATE alliance SET name = COALESCE(NULLIF(?, ''), name), emblem = ?, doors = ?, min_rating = ?, motto = ?, language = ? WHERE id = ?")
                    .params(q.name() == null ? "" : q.name(), q.emblem(), q.doors(), q.minRating(), motto(q), language(q), alliance).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("NAME_TAKEN");
        }
    }

    /**
     * The leader has not been here for 31 days: the Co-Leader who was here last takes over, and if none has been here either, whoever else was here last.
     * Looked at whenever a member looks at the alliance, so it costs nothing as long as the leader comes.
     */
    private void replaceLeader(long alliance, long now) {
        db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(alliance).query(Long.class).optional();
        record Seen(long account, int standing, long at) {}
        List<Seen> all = db.sql("""
                SELECT m.account_id, m.standing, GREATEST(COALESCE(s.seen_at, 0), m.joined_at) at FROM alliance_member m LEFT JOIN session s ON s.account_id = m.account_id
                WHERE m.alliance_id = ? ORDER BY m.standing DESC, at DESC, m.account_id""").param(alliance)
                .query((r, n) -> new Seen(r.getLong(1), r.getInt(2), r.getLong(3))).list();
        if (all.size() < 2 || all.get(0).standing != LEADER || now - all.get(0).at < LEFT_MS) {
            return;
        }
        Seen next = null;
        for (Seen s : all.subList(1, all.size())) { // whoever has been away as long cannot lead either
            if (now - s.at < LEFT_MS && (next == null || next.standing != CO_LEADER && s.at > next.at)) {
                next = s;
            }
        }
        if (next == null) {
            return;
        }
        db.sql("UPDATE alliance_member SET standing = ? WHERE account_id = ?").params(ALLY, all.get(0).account).update();
        db.sql("UPDATE alliance_member SET standing = ? WHERE account_id = ?").params(LEADER, next.account).update();
        wars.news(alliance, now, "replaced", nameOf(all.get(0).account), nameOf(next.account), 0);
        note(db, List.of(alliance));
    }

    /** The Alliance Gate has to stand. */
    private void needGate(Village v) {
        if (rules.guestRoom(v) == 0) {
            throw ApiException.conflict("FACILITY_REQUIRED");
        }
    }

    private void found(long account, Api.AllianceRequest q, long now) {
        check(q, true);
        if (db.sql("SELECT COUNT(*) FROM alliance_member WHERE account_id = ?").param(account).query(Integer.class).single() > 0) {
            throw ApiException.conflict("ALREADY_MEMBER");
        }
        long id = numbers.next(Numbers.ALLIANCE);
        try {
            db.sql("INSERT INTO alliance (id, name, emblem, doors, min_rating, members, founded_at, motto, language) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?)")
                    .params(id, q.name(), q.emblem(), q.doors(), q.minRating(), now, motto(q), language(q)).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("NAME_TAKEN");
        }
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        needGate(h.village);
        towns.topUp(h, alliances.foundingCost, q.crowns(), false, now);
        towns.pay(h, alliances.foundingCost, "alliance", now);
        towns.save(h);
        enter(id, account, LEADER, false, now);
        wars.news(id, now, "founded", nameOf(account), "", 0);
    }

    /**
     * @param asked whether somebody has said yes to a request of theirs. It has to be there still. Looked at only now, after the member: two alliances that say yes at the same moment would
     *              otherwise wait for each other, each with one request in its hands.
     */
    private void enter(long alliance, long account, int standing, boolean asked, long now) {
        try {
            db.sql("INSERT INTO alliance_member (account_id, alliance_id, standing, joined_at) VALUES (?, ?, ?, ?)")
                    .params(account, alliance, standing, now).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("ALREADY_MEMBER");
        }
        if (db.sql("UPDATE alliance SET members = members + 1 WHERE id = ? AND members < ?").params(alliance, alliances.members).update() == 0) {
            throw ApiException.conflict("ALLIANCE_FULL");
        }
        if (asked && db.sql("DELETE FROM alliance_ask WHERE alliance_id = ? AND account_id = ?").params(alliance, account).update() == 0) {
            throw ApiException.conflict("NOTHING_THERE");
        }
        db.sql("DELETE FROM alliance_ask WHERE account_id = ?").param(account).update();
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        if (h.village.stats.getOrDefault("joined", 0L) == 0) {
            rules.gift(h.village, alliances.firstGift);
            towns.book(account, null, "first-alliance", alliances.firstGift, 1, now);
        }
        h.village.count("joined", 1);
        Long called = h.village.helpAt.remove(CALL);
        towns.save(h); // from now on the laws of the alliance count
        if (called != null) {
            db.sql("UPDATE alliance_member SET call_at = ? WHERE account_id = ?").params(called, account).update();
        }
        tournament.joins(account, alliance, now);
        note(db, List.of(alliance));
    }

    private void join(long account, long alliance, long now) {
        record Door(String doors, int rating) {}
        Door d = db.sql("SELECT doors, min_rating FROM alliance WHERE id = ? FOR UPDATE").param(alliance)
                .query((r, n) -> new Door(r.getString(1), r.getInt(2))).optional().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        if (db.sql("SELECT COUNT(*) FROM alliance_member WHERE account_id = ?").param(account).query(Integer.class).single() > 0) {
            throw ApiException.conflict("ALREADY_MEMBER");
        }
        Towns.Held me = towns.peek(account);
        needGate(me.village);
        if (me.rating < d.rating) {
            throw ApiException.conflict("RATING_TOO_LOW");
        }
        if (d.doors.equals("open")) {
            enter(alliance, account, ALLY, false, now);
            wars.news(alliance, now, "joined", me.name, "", 0);
        } else {
            db.sql("INSERT IGNORE INTO alliance_ask (alliance_id, account_id, at) VALUES (?, ?, ?)").params(alliance, account, now).update();
            bell.alliance(alliance, Bell.TOWN); // who may answer it sees that somebody waits
        }
    }

    private void answer(long alliance, long account, boolean yes, String by, long now) {
        if (yes) {
            enter(alliance, account, ALLY, true, now);
            towns.tell(account);
            wars.news(alliance, now, "joined", nameOf(account), by, 0);
        } else if (db.sql("DELETE FROM alliance_ask WHERE alliance_id = ? AND account_id = ?").params(alliance, account).update() == 0) {
            throw ApiException.conflict("NOTHING_THERE");
        }
    }

    private void leave(long account, Place me, String name, long now) {
        out(me.alliance, account);
        int left = db.sql("SELECT members FROM alliance WHERE id = ?").param(me.alliance).query(Integer.class).single();
        if (left == 0) { // a war it was in goes on and is counted; it just has nobody left to tell
            db.sql("DELETE FROM alliance WHERE id = ?").param(me.alliance).update();
            return;
        }
        if (me.standing == LEADER) { // the next in standing, then in years
            db.sql("UPDATE alliance_member SET standing = ? WHERE alliance_id = ? ORDER BY standing DESC, joined_at, account_id LIMIT 1")
                    .params(LEADER, me.alliance).update();
        }
        wars.news(me.alliance, now, "left", name, "", 0);
    }

    private void out(long alliance, long account) {
        long called = db.sql("SELECT call_at FROM alliance_member WHERE account_id = ?").param(account).query(Long.class).optional().orElse(0L);
        db.sql("DELETE FROM alliance_member WHERE account_id = ? AND alliance_id = ?").params(account, alliance).update();
        db.sql("UPDATE alliance SET members = members - 1 WHERE id = ?").param(alliance).update();
        parliament.withdraw(account);
        Towns.Held h = towns.lock(account);
        if (clock.millis() - called < alliances.askMinutes * 60_000L) { // whoever joins the next one, or this one again, still has to wait
            h.village.helpAt.put(CALL, called);
        }
        towns.saveTheirs(h); // its laws no longer count
        note(db, List.of(alliance));
    }

    /**
     * Whoever stands higher can raise, lower and remove, but nobody raises anybody above themselves, and there is one leader.
     * {@code wanted}: the standing that whoever raises or lowers has in mind. Their list may be from before somebody else has done it; below 0 it was not said.
     */
    private void rank(long account, Place me, String verb, long target, int wanted, String name, long now) {
        Integer theirs = db.sql("SELECT standing FROM alliance_member WHERE account_id = ? AND alliance_id = ? FOR UPDATE").params(target, me.alliance)
                .query(Integer.class).optional().orElse(null);
        if (theirs == null || target == account) {
            throw ApiException.conflict("NOTHING_THERE");
        }
        int next = verb.equals("raise") ? theirs + 1 : verb.equals("lower") ? theirs - 1 : theirs;
        if (next != theirs && wanted >= 0 && wanted != next) {
            if (wanted == theirs) {
                return;
            }
            throw ApiException.conflict("NOTHING_THERE");
        }
        if (me.standing <= theirs || (verb.equals("raise") && next >= LEADER) || next < 0
                || (verb.equals("handover") && me.standing != LEADER)) {
            throw ApiException.conflict("NOT_ALLOWED");
        }
        switch (verb) {
            case "remove" -> out(me.alliance, target);
            case "handover" -> {
                db.sql("UPDATE alliance_member SET standing = ? WHERE account_id = ?").params(CO_LEADER, account).update();
                db.sql("UPDATE alliance_member SET standing = ? WHERE account_id = ?").params(LEADER, target).update();
            }
            default -> db.sql("UPDATE alliance_member SET standing = ? WHERE account_id = ?").params(next, target).update();
        }
        wars.news(me.alliance, now, verb, name, nameOf(target), next);
    }

    /** One of the ready-made calls, for a quick word and for letters. */
    private void phrase(int which) {
        if (which < 1 || which > alliances.shouts) {
            throw ApiException.badRequest();
        }
    }

    private void say(long account, Place me, String name, int which, long now) {
        phrase(which);
        long last = db.sql("SELECT COALESCE(MAX(at), 0) FROM alliance_news WHERE alliance_id = ? AND kind = 'say' AND who = ?").params(me.alliance, name)
                .query(Long.class).single();
        if (now - last < SHOUT_MS) {
            throw ApiException.conflict("TOO_FAST");
        }
        wars.news(me.alliance, now, "say", name, "", which);
    }

    /** One line of plain text: without control characters, without signs that turn the direction of writing, and without towers of accents. Empty if there is nothing to be seen in it. */
    static String plain(String text) {
        String line = text == null ? "" : text.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}\\s]+", " ").replaceAll("[\\p{Cs}\\p{Cn}\\p{Co}\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]", "")
                .replaceAll("(\\p{M}{3})\\p{M}+", "$1").strip();
        return SEEN.matcher(line).find() ? line : "";
    }

    private void chat(long account, Place me, String name, String text, long now) {
        String words = plain(text);
        if (words.isEmpty() || words.length() > LONGEST_CHAT) {
            throw ApiException.badRequest();
        }
        if (db.sql("SELECT muted_until FROM account WHERE id = ?").param(account).query(Long.class).single() > now) {
            throw ApiException.conflict("MUTED");
        }
        int lately = db.sql("SELECT COUNT(*) FROM alliance_news WHERE alliance_id = ? AND kind = 'chat' AND at > ? AND n = ?")
                .params(me.alliance, now - CHAT_WITHIN_MS, account).query(Integer.class).single();
        if (lately >= MOST_CHATS) {
            throw ApiException.conflict("TOO_FAST");
        }
        wars.news(me.alliance, now, "chat", name, "", account, words);
    }

    private record Said(long writer, String words, long at) {}

    private Said said(long alliance, long message) {
        return db.sql("SELECT n, words, at FROM alliance_news WHERE id = ? AND alliance_id = ? AND kind = 'chat'").params(message, alliance)
                .query((r, n) -> new Said(r.getLong(1), r.getString(2), r.getLong(3))).optional().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
    }

    /** Takes a message back: one's own, or as a leader that of somebody of lower standing. The devices which have it already learn it from the news. */
    private void unsay(long account, Place me, String name, long message, long now) {
        Said s = said(me.alliance, message);
        if (s.writer != account) {
            need(me, CO_LEADER);
            int theirs = db.sql("SELECT standing FROM alliance_member WHERE account_id = ? AND alliance_id = ?").params(s.writer, me.alliance).query(Integer.class).optional().orElse(-1);
            if (theirs >= me.standing) {
                throw ApiException.conflict("NOT_ALLOWED");
            }
        }
        db.sql("DELETE FROM alliance_news WHERE id = ?").param(message).update();
        wars.news(me.alliance, now, "unsaid", name, "", message);
    }

    /** It is only written down, with the words; people decide. See the view {@code complaint}. */
    private void complain(long account, Place me, long message, long now) {
        Said s = said(me.alliance, message);
        if (s.writer == account) {
            throw ApiException.conflict("NOT_ALLOWED");
        }
        db.sql("INSERT IGNORE INTO chat_report (news_id, reporter, writer, alliance_id, words, said_at, at) VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(message, account, s.writer, me.alliance, s.words, s.at, now).update();
    }

    /**
     * News are kept for thirty days, what was written as well, and complaints about it for ninety. Whom nobody has answered for thirty days can ask again: these leave one by
     * one, because along the index of the times this would wait for the next one, which somebody may just be answering.
     */
    void tidy(long now) {
        db.sql("DELETE FROM alliance_news WHERE at < ? ORDER BY at LIMIT 5000").param(now - 30 * DAY_MS).update();
        db.sql("DELETE FROM chat_report WHERE at < ? LIMIT 5000").param(now - 90 * DAY_MS).update();
        for (long[] ask : db.sql("SELECT alliance_id, account_id, at FROM alliance_ask WHERE at < ? ORDER BY at LIMIT 500").param(now - 30 * DAY_MS)
                .query((r, n) -> new long[] {r.getLong(1), r.getLong(2), r.getLong(3)}).list()) {
            db.sql("DELETE FROM alliance_ask WHERE alliance_id = ? AND account_id = ? AND at = ?").params(ask[0], ask[1], ask[2]).update();
        }
    }

    // ------------------------------------------------------------------ troops for each other

    private int level(long alliance) {
        return alliances.levelFor(db.sql("SELECT xp FROM alliance WHERE id = ?").param(alliance).query(Long.class).single());
    }

    private int guestRoom(Village v, int level) {
        return wars.room(v, level) - rules.guestsHere(v);
    }

    /**
     * Donated troops cost what it costs to train them, less with the perks of the alliance, and nobody leaves the donor's
     * own army. For so many Crowns the donor has said yes to what is missing for that. Returns the level they fight with: that of the donor, or that of an age the alliance vouches for.
     */
    private int equip(Towns.Held giver, UnitDef u, int count, int allianceLevel, long crowns, long now) {
        Village v = giver.village;
        if (u.era > rules.era(v)) {
            throw ApiException.conflict("ERA_REQUIRED");
        }
        if (rules.facilityLevel(v, u.facility) == 0 || !rules.knows(v, u)) {
            throw ApiException.conflict("FACILITY_REQUIRED");
        }
        Map<String, Long> price = new TreeMap<>();
        rules.trainPrice(v, u.id).forEach((r, n) -> price.put(r, VillageRules.portion(n, 100 - alliances.perk(allianceLevel, "refund")) * count));
        towns.topUp(giver, price, crowns, true, now);
        towns.pay(giver, price, "donation", now);
        int level = lent(v, u, allianceLevel);
        v.count("sent", (long) count * u.spaceAt(level)); // the room they take
        return level;
    }

    private int lent(Village giver, UnitDef u, int allianceLevel) {
        return Math.max(giver.unitLevel(u.id), u.top(alliances.perk(allianceLevel, "guestEra")));
    }

    private UnitDef donable(Api.AllianceRequest q) {
        UnitDef u = content.unit(q.unit());
        if (q.count() < 1 || q.count() > 500 || (u != null && !u.donated)) { // some fight only for those who have trained them
            throw ApiException.badRequest();
        }
        return u;
    }

    /** Asks for troops, with a few words in the chat if there are any. As long as some stand at the gate no others can be had. */
    private void call(long account, Place me, String name, String words, long now) {
        long last = db.sql("SELECT call_at FROM alliance_member WHERE account_id = ?").param(account).query(Long.class).single();
        if (now - last < alliances.askMinutes * 60_000L) {
            throw ApiException.conflict("TOO_FAST");
        }
        Village mine = towns.peek(account).village;
        if (!mine.guests.isEmpty()) {
            throw ApiException.conflict("TROOPS_THERE");
        }
        int room = guestRoom(mine, level(me.alliance));
        if (room <= 0) {
            throw ApiException.conflict("CAPACITY");
        }
        db.sql("UPDATE alliance_member SET call_at = ?, call_open = ?, call_given = NULL WHERE account_id = ?").params(now, room, account).update();
        if (!plain(words).isEmpty()) {
            chat(account, me, name, words, now);
        }
    }

    private void send(long account, Place me, String name, Api.AllianceRequest q, long now) {
        UnitDef u = donable(q);
        if (u == null || q.target() == account) {
            throw ApiException.badRequest();
        }
        int open = db.sql("SELECT call_open FROM alliance_member WHERE account_id = ? AND alliance_id = ? AND call_at > ? FOR UPDATE").params(q.target(), me.alliance, now - callMs())
                .query(Integer.class).optional().orElse(0);
        Towns.Held low = towns.lock(Math.min(account, q.target()));
        Towns.Held high = towns.lock(Math.max(account, q.target()));
        Towns.Held giver = low.id == account ? low : high;
        Village taker = (low.id == account ? high : low).village;
        rules.settle(giver.village, now);
        rules.settle(taker, now);
        int level = level(me.alliance);
        int space = u.spaceAt(lent(giver.village, u, level)) * q.count();
        if (space > open || space > guestRoom(taker, level)) {
            throw ApiException.conflict("CAPACITY");
        }
        String mine = given(account);
        int before = db.sql("SELECT " + GIVEN + " FROM alliance_member WHERE account_id = ?").params(mine, q.target()).query(Integer.class).single();
        if (before + q.count() > alliances.donorMost) { // refused before anything is paid
            throw ApiException.conflict("DONATION_LIMIT");
        }
        host(taker.guests, u.id, equip(giver, u, q.count(), level, q.crowns(), now), q.count(), name, giver.village.nation);
        taker.count("received", q.count());
        towns.save(low);
        towns.save(high);
        towns.tell(q.target());
        db.sql("UPDATE alliance_member SET sent = sent + ? WHERE account_id = ?").params(space, account).update();
        db.sql("UPDATE alliance_member SET call_open = call_open - ?, call_given = JSON_SET(COALESCE(call_given, JSON_OBJECT()), ?, ?) WHERE account_id = ?")
                .params(space, mine, before + q.count(), q.target()).update();
        wars.news(me.alliance, now, "sent", name, nameOf(q.target()), q.count());
    }

    /** So long a request for troops is open. */
    private long callMs() {
        return alliances.callHours * 3_600_000L;
    }

    /** How many troops the donor at this path has given for the call of a member. */
    private static final String GIVEN = "COALESCE(CAST(JSON_EXTRACT(call_given, ?) AS SIGNED), 0)";

    private static String given(long donor) {
        return "$.\"" + donor + "\"";
    }

    /** On Planning Day: troops for the Alliance Gate of an ally's War Base, or troop tactics for its Stronghold. {@code target} is its place. */
    private void reinforce(long account, Place me, String name, Api.AllianceRequest q, long now) {
        UnitDef u = donable(q);
        TacticDef t = u != null ? null : content.tactic(q.unit());
        if (u == null && (t == null || !t.donated)) { // mercenaries fight for whoever pays them, and for nobody else
            throw ApiException.badRequest();
        }
        Wars.Base base = wars.base(me.alliance, q.target(), now);
        if (base.owner().account() == null || base.owner().account() == account) {
            throw ApiException.badRequest();
        }
        Towns.Held giver = towns.lock(account);
        rules.settle(giver.village, now);
        Village owner = towns.peek(base.owner().account()).village;
        int level = level(me.alliance);
        Wars.Donated all = wars.donated(base, now);
        int space = u == null ? 0 : u.spaceAt(lent(giver.village, u, level)) * q.count();
        if (u != null) {
            if (wars.space(all) + space > wars.room(owner, level)) {
                throw ApiException.conflict("CAPACITY");
            }
            host(all.troops(), u.id, equip(giver, u, q.count(), level, q.crowns(), now), q.count(), name, giver.village.nation);
        } else {
            int left = giver.village.inStock(t.id) - q.count();
            if (left < 0) {
                throw ApiException.conflict("NOT_ENOUGH");
            }
            all.tactics().merge(t.id, q.count(), Integer::sum);
            if (all.tactics().values().stream().mapToInt(i -> i).sum() > wars.tacticRoom(owner)) {
                throw ApiException.conflict("CAPACITY");
            }
            giver.village.stock.put(t.id, left);
            giver.village.stock.remove(t.id, 0);
            giver.village.count("sentTactics", q.count());
        }
        towns.save(giver);
        wars.donate(base, all);
        db.sql("UPDATE alliance_member SET sent = sent + ? WHERE account_id = ?").params(space, account).update();
        wars.news(me.alliance, now, "war-sent", name, base.owner().name(), q.count());
    }

    static void host(List<Village.Guest> guests, String unit, int level, int count, String from, String nation) {
        for (Village.Guest g : guests) {
            if (g.unit.equals(unit) && g.level == level && g.from.equals(from) && g.nation.equals(nation)) {
                g.count += count;
                return;
            }
        }
        Village.Guest g = new Village.Guest();
        g.unit = unit;
        g.level = level;
        g.count = count;
        g.from = from;
        g.nation = nation;
        guests.add(g);
    }

    // ------------------------------------------------------------------ looking

    private Api.AllianceRow row(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Api.AllianceRow(r.getLong(1), r.getString(2), r.getInt(3), r.getString(4), r.getInt(5),
                alliances.levelFor(r.getLong(6)), r.getInt(7), r.getInt(8), r.getInt(9), r.getInt(10), r.getString(11), r.getString(12));
    }

    /**
     * Alliances whose name begins like that, which ask for {@code medals} at the most and have so much Glory. Whoever looks for nothing special is
     * recommended some: lively ones with room that would take this player, those anybody can join first, then by their Glory.
     */
    public List<Api.AllianceRow> find(long account, String name, int medals, int glory) {
        String begins = clean(name);
        if (!begins.isEmpty() || medals > 0 || glory > 0) {
            String safe = begins.replace("!", "!!").replace("%", "!%").replace("_", "!_");
            return db.sql("SELECT " + ROW + " FROM alliance WHERE name LIKE ? ESCAPE '!' AND min_rating <= ? AND glory >= ? ORDER BY glory DESC, name LIMIT 30")
                    .params(safe + "%", medals > 0 ? medals : Integer.MAX_VALUE, glory).query((r, n) -> row(r)).list();
        }
        return recommended(account, 30);
    }

    private List<Api.AllianceRow> recommended(long account, int most) {
        int rating = db.sql("SELECT rating FROM village WHERE account_id = ?").param(account).query(Integer.class).single();
        return db.sql("SELECT " + ROW + """
                 FROM alliance a WHERE members < ? AND min_rating <= ?
                  AND EXISTS (SELECT 1 FROM alliance_member m JOIN session s ON s.account_id = m.account_id WHERE m.alliance_id = a.id AND s.seen_at > ?)
                ORDER BY doors = 'open' DESC, glory DESC, id LIMIT ?""")
                .params(alliances.members, rating, clock.millis() - QUIET_MS, most).query((r, n) -> row(r)).list();
    }

    /** The Daily Alliance for a player without one: anybody can join it, and tomorrow it is another one. Empty if there is none. */
    public List<Api.AllianceRow> daily(long account) {
        if (towns.membership(account) != null) {
            return List.of();
        }
        List<Api.AllianceRow> open = recommended(account, 20).stream().filter(a -> a.doors().equals("open")).toList();
        return open.isEmpty() ? open : List.of(open.get((int) ((clock.millis() / DAY_MS + account) % open.size())));
    }

    /** The best alliances by their Medals, or by their Glory: only those that have won a World War have a place in that one. */
    public List<Api.AllianceRow> ranking(boolean byGlory) {
        return crowd.alliances(best(byGlory), byGlory);
    }

    /** Those of this unit. */
    List<Api.AllianceRow> best(boolean byGlory) {
        return byGlory ? boards.get("glory", () -> db.sql("SELECT " + ROW + " FROM alliance WHERE glory >= ? ORDER BY glory DESC, id LIMIT 50")
                        .param(alliances.divisions.get(0).stars.get(0)).query((r, n) -> row(r)).list())
                : boards.get("alliances", () -> db.sql("SELECT " + ROW + " FROM alliance WHERE medals > 0 ORDER BY medals DESC, id LIMIT 50").query((r, n) -> row(r)).list());
    }

    boolean taken(String name) {
        return db.sql("SELECT COUNT(*) FROM alliance WHERE name = ?").param(name).query(Integer.class).single() > 0;
    }

    /** What somebody from another unit has to know before they move here. */
    Moves.Door door(long alliance, int format) {
        return db.sql("SELECT doors, min_rating, members < ? FROM alliance WHERE id = ?").params(alliances.members, alliance)
                .query((r, n) -> new Moves.Door(format, r.getString(1), r.getInt(2), r.getBoolean(3))).optional().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
    }

    // ------------------------------------------------------------------ Alliance Medals

    /** The Medals of these alliances have to be added up anew. Always the last thing in a transaction, and in the order of their numbers: two battles never wait for each other. */
    static void note(JdbcClient db, List<Long> alliances) {
        alliances.forEach(id -> db.sql("INSERT INTO medal_note (alliance_id) VALUES (?) ON DUPLICATE KEY UPDATE alliance_id = alliance_id").param(id).update());
    }

    /** Of the strongest ten members half of the Medals count, of the next ten a quarter, and so on. */
    int medalsOf(List<Integer> ratings) {
        long sum = 0;
        List<Integer> shares = alliances.medalShares;
        for (int i = 0; i < ratings.size(); i++) {
            sum += ratings.get(i) * (long) shares.get(Math.min(shares.size() - 1, i / 10));
        }
        return (int) (sum / 100);
    }

    /** One alliance with members whose Medals have changed. */
    @Transactional
    public boolean addUpOne() {
        Long alliance = db.sql("SELECT alliance_id FROM medal_note LIMIT 1").query(Long.class).optional().orElse(null);
        if (alliance == null) {
            return false;
        }
        // the alliance first and then the note, as everybody who comes or leaves does
        db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(alliance).query(Long.class).optional();
        db.sql("DELETE FROM medal_note WHERE alliance_id = ?").param(alliance).update();
        List<Integer> ratings = db.sql("SELECT v.rating FROM alliance_member m JOIN village v ON v.account_id = m.account_id WHERE m.alliance_id = ? ORDER BY v.rating DESC")
                .param(alliance).query(Integer.class).list();
        db.sql("UPDATE alliance SET medals = ? WHERE id = ?").params(medalsOf(ratings), alliance).update();
        return true;
    }

    private record Asked(long account, long after) {}

    /** What has come to the board after the news with this number, the newest first. Every town asks for it again and again. */
    public List<Api.News> news(long account, long after) {
        List<Api.News> all = board.ask(new Asked(account, after));
        if (all == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NO_ALLIANCE");
        }
        return all;
    }

    /** A page of what came to the board before the news with this number, the newest first. Only whoever scrolls back to it asks for it. */
    public List<Api.News> older(long account, long before) {
        long alliance = db.sql("SELECT alliance_id FROM alliance_member WHERE account_id = ?").param(account).query(Long.class).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NO_ALLIANCE"));
        return db.sql("SELECT id, at, kind, who, other, n, words FROM alliance_news WHERE alliance_id = ? AND id < ? ORDER BY id DESC LIMIT 100").params(alliance, before)
                .query((r, n) -> new Api.News(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6), r.getString(7))).list();
    }

    /** For several players at once; null for whoever is in no alliance. */
    private List<List<Api.News>> news(List<Asked> asked) {
        List<Object> params = new ArrayList<>();
        for (int i = 0; i < Coach.rows(asked.size()); i++) {
            params.addAll(i < asked.size() ? List.of(i, asked.get(i).account, asked.get(i).after) : List.of(i, 0L, 0L));
        }
        List<List<Api.News>> all = new ArrayList<>(Collections.nCopies(asked.size(), null));
        db.sql("SELECT q.place, n.id, n.at, n.kind, n.who, n.other, n.n, n.words FROM " + Coach.table(asked.size(), "?, ?, ?") + """
                 AS q (place, id, after) JOIN alliance_member m ON m.account_id = q.id
                LEFT JOIN LATERAL (SELECT * FROM alliance_news o WHERE o.alliance_id = m.alliance_id AND o.id > q.after ORDER BY o.id DESC LIMIT 40) n ON TRUE
                ORDER BY n.id DESC""").params(params).query(r -> {
                    int place = r.getInt(1);
                    if (all.get(place) == null) {
                        all.set(place, new ArrayList<>());
                    }
                    if (r.getLong(2) > 0) {
                        all.get(place).add(new Api.News(r.getLong(2), r.getLong(3), r.getString(4), r.getString(5), r.getString(6), r.getLong(7), r.getString(8)));
                    }
                });
        return all;
    }

    @Transactional
    public Api.Alliance mine(long account) {
        long now = clock.millis();
        Place me = db.sql("SELECT alliance_id, standing FROM alliance_member WHERE account_id = ?").param(account)
                .query((r, n) -> new Place(r.getLong(1), r.getInt(2))).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NO_ALLIANCE"));
        long[] leader = {now};
        List<Api.Member> members = db.sql("""
                SELECT a.id, a.name, m.standing, v.era, v.rating, v.nation, m.sent, m.war_ready AND v.post,
                  COALESCE(s.seen_at, 0), IF(m.call_at > ?, m.call_open, 0), """ + GIVEN + """

                FROM alliance_member m JOIN account a ON a.id = m.account_id JOIN village v ON v.account_id = a.id
                LEFT JOIN session s ON s.account_id = a.id
                WHERE m.alliance_id = ? ORDER BY m.standing DESC, v.rating DESC, a.id""").params(now - callMs(), given(account), me.alliance)
                .query((r, n) -> {
                    leader[0] = r.getInt(3) == LEADER ? r.getLong(9) : leader[0];
                    return new Api.Member(r.getLong(1), r.getString(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getString(6), r.getInt(7),
                        r.getBoolean(8), now - r.getLong(9) < HERE_MS, r.getInt(10), r.getInt(11));
                }).list();
        if (now - leader[0] >= LEFT_MS) { // the next look shows who leads now
            replaceLeader(me.alliance, now);
        }
        List<Api.Asking> asks = me.standing < COUNCIL ? List.of() : db.sql("""
                SELECT a.id, a.name, v.era, v.rating FROM alliance_ask q JOIN account a ON a.id = q.account_id JOIN village v ON v.account_id = a.id
                WHERE q.alliance_id = ? ORDER BY q.at LIMIT 50""").param(me.alliance)
                .query((r, n) -> new Api.Asking(r.getLong(1), r.getString(2), r.getInt(3), r.getInt(4))).list();
        record Own(boolean ready, long callAt) {}
        Own own = db.sql("SELECT war_ready AND post, call_at FROM alliance_member JOIN village USING (account_id) WHERE account_id = ?").param(account)
                .query((r, n) -> new Own(r.getBoolean(1), r.getLong(2))).single();
        return db.sql("SELECT " + ROW + ", draws, losses, search_size FROM alliance WHERE id = ?").param(me.alliance).query((r, n) ->
                new Api.Alliance(row(r), r.getLong(6), r.getInt(13), r.getInt(14), account, me.standing, own.ready, r.getInt(15),
                        own.callAt == 0 ? 0 : own.callAt + alliances.askMinutes * 60_000L, members, asks,
                        parliament.open(account, me.alliance, now), tournament.view(account, me.alliance, now), neighbours.standing(me.alliance, now))).single();
    }
}
