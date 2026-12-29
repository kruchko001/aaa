package com.astra.server;

import com.astra.rules.VillageRules;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Whatever a player asks for that may lie in another unit: finds out where, and asks there. With one unit only, everything is here. */
@Service
class Abroad {
    private static final Logger LOG = LoggerFactory.getLogger(Abroad.class);
    /** So much of a name has to be typed before all units are asked for it. */
    private static final int ENOUGH = 3;
    private static final int LISTED = 30;

    /** Another server has answered a request in our place. What it said goes to the device as it is. */
    static final class Relayed extends RuntimeException {
        final Units.Answer answer;

        Relayed(Units.Answer answer) {
            super("", null, false, false);
            this.answer = answer;
        }
    }

    /** Somebody who enters a code of another unit. */
    record Asker(long account, String code) {}

    private final JdbcClient db;
    private final Units units;
    private final Crowd crowd;
    private final Moves moves;
    private final Links links;
    private final Neighbours neighbours;
    private final Alliances alliances;
    private final Towns towns;
    private final VillageRules rules;
    private final Watch watch;
    private final Recruits recruits;

    Abroad(JdbcClient db, Units units, Crowd crowd, Moves moves, Links links, Neighbours neighbours, Alliances alliances, Towns towns, VillageRules rules, Watch watch,
           Recruits recruits) {
        this.db = db;
        this.units = units;
        this.crowd = crowd;
        this.moves = moves;
        this.links = links;
        this.neighbours = neighbours;
        this.alliances = alliances;
        this.towns = towns;
        this.rules = rules;
        this.watch = watch;
        this.recruits = recruits;
    }

    int unit() {
        return units.own();
    }

    /** The unit to ask for this town, as far as it is known here; our own if it lives here, or nowhere. */
    private int whereabouts(long account) {
        record Known(Integer away) {}
        Known known = !units.many() ? null : db.sql("SELECT away FROM account WHERE id = ?").param(account).query((r, n) -> new Known(r.getObject(1, Integer.class))).optional().orElse(null);
        int unit = !units.many() ? units.own() : known == null ? Units.of(account) : known.away == null ? units.own() : known.away;
        return units.others().contains(unit) ? unit : units.own();
    }

    private boolean far(int unit) {
        return unit != units.own() && units.others().contains(unit);
    }

    // ------------------------------------------------------------------ coming in

    /** Founds the town in the unit that needs players most. Comes back if that is this one. */
    void found(int hops, Map<String, String> headers) {
        if (hops > 0 || !units.many()) {
            return;
        }
        for (int unit : crowd.places()) {
            if (unit == units.own()) {
                return;
            }
            try {
                Units.Answer a = units.send(unit, "POST", "/v1/accounts", passedOn(headers, hops), Map.of());
                if (a != null && a.status() < 500) { // one that is busy, or cannot be reached: the next one
                    throw new Relayed(a);
                }
            } catch (IOException e) {
                LOG.warn("unit {} did not found a town", unit, e);
            }
        }
    }

    /** Signs in where the town lives. Comes back if that is here. */
    void signIn(Api.SignIn who, int hops, Map<String, String> headers) {
        int unit = whereabouts(who.accountId());
        if (!far(unit)) {
            boolean ours = Units.of(who.accountId()) == units.own();
            if (hops > 0 && !ours && !here(who.accountId()) || ours && movedOn(who.accountId())) {
                throw Units.busy(); // it is on its way to us, or in a unit that is missing in the list just now
            }
            return;
        }
        if (hops >= Units.MOST_HOPS) {
            throw Units.busy();
        }
        try {
            Units.Answer a = units.send(unit, "POST", "/v1/sessions", passedOn(headers, hops), who);
            if (a == null) {
                throw Units.busy();
            }
            if (a.status() == HttpStatus.OK.value() && a.unit() != unit) { // it has moved on: the next time we go straight there
                db.sql("UPDATE account SET away = ? WHERE id = ? AND away = ?").params(a.unit(), who.accountId(), unit).update();
            }
            throw new Relayed(a);
        } catch (IOException e) {
            throw Units.busy();
        }
    }

    private boolean movedOn(long account) {
        return db.sql("SELECT COUNT(*) FROM account WHERE id = ? AND away IS NOT NULL").param(account).query(Integer.class).single() > 0;
    }

    private boolean here(long account) {
        return db.sql("SELECT COUNT(*) FROM account WHERE id = ? AND away IS NULL").param(account).query(Integer.class).single() > 0;
    }

    private static Map<String, String> passedOn(Map<String, String> headers, int hops) {
        Map<String, String> all = new HashMap<>(headers);
        all.put(Units.HOPS, "" + (hops + 1));
        return all;
    }

    // ------------------------------------------------------------------ codes for devices

    Api.Linked look(Asker who, int hops) {
        int unit = units.ofCode(Links.clean(who.code), Links.LENGTH);
        return far(unit) ? noted(who, () -> units.ask(unit, "POST", "/link/look", who, hops, Api.Linked.class)) : links.look(who.account, who.code);
    }

    Api.Registered use(Asker who, int hops) {
        int unit = units.ofCode(Links.clean(who.code), Links.LENGTH);
        return far(unit) ? noted(who, () -> units.ask(unit, "POST", "/link/use", who, hops, Api.Registered.class)) : links.use(who.account, who.code);
    }

    /** Whoever tries many codes is to be seen in their own unit. */
    private <T> T noted(Asker who, java.util.function.Supplier<T> ask) {
        try {
            return ask.get();
        } catch (ApiException e) {
            if (e.code.equals(Links.UNKNOWN)) {
                watch.note(who.account, Watch.REFUSED, "link");
            }
            throw e;
        }
    }

    // ------------------------------------------------------------------ towns and alliances

    Api.Home visit(long town, boolean war, int hops) {
        int unit = whereabouts(town);
        return far(unit) ? units.ask(unit, "GET", "/towns/" + town + "?war=" + war, null, hops, Api.Home.class) : neighbours.visit(town, war);
    }

    /** The age of a friend who lives elsewhere, 0 if nobody knows. */
    int era(long town, int hops) {
        int unit = whereabouts(town);
        return far(unit) ? units.ask(unit, "GET", "/towns/" + town + "/era", null, hops, Integer.class)
                : db.sql("SELECT era FROM village WHERE account_id = ?").param(town).query(Integer.class).optional().orElse(0);
    }

    /** Asks for the age of one friend who was recruited from another unit. */
    boolean askForAFriend() {
        Long friend = recruits.dueFriend();
        if (friend != null) {
            recruits.grown(friend, era(friend, 0));
        }
        return friend != null;
    }

    /** Whoever types a name finds alliances everywhere, one's own unit first. Everything else is found at home. */
    List<Api.AllianceRow> find(long account, String name, int medals, int glory) {
        List<Api.AllianceRow> all = alliances.find(account, name, medals, glory);
        String begins = Alliances.clean(name);
        if (!units.many() || begins.length() < ENOUGH || all.size() >= LISTED) {
            return all;
        }
        List<Api.AllianceRow> more = new ArrayList<>();
        units.askAll("/alliances?name=" + java.net.URLEncoder.encode(begins, java.nio.charset.StandardCharsets.UTF_8) + "&medals=" + medals + "&glory=" + glory,
                Api.AllianceRow[].class).values().forEach(some -> more.addAll(List.of(some)));
        more.sort(Comparator.<Api.AllianceRow>comparingInt(a -> -a.glory()).thenComparing(Api.AllianceRow::name));
        List<Api.AllianceRow> found = new ArrayList<>(all);
        found.addAll(more.subList(0, Math.min(LISTED - all.size(), more.size())));
        return found;
    }

    /** Whoever wants to join an alliance of another unit moves there first; then the app asks the same again, and is at home. */
    void act(long account, String verb, Api.AllianceRequest q) {
        int unit = verb.equals("join") ? Units.of(q.target()) : units.own();
        if (far(unit)) {
            Towns.Held me = towns.peek(account);
            if (me.alliance != null) {
                throw ApiException.conflict("ALREADY_MEMBER");
            }
            if (rules.guestRoom(me.village) == 0) {
                throw ApiException.conflict("FACILITY_REQUIRED");
            }
            Moves.Door door = units.ask(unit, "GET", "/alliances/" + q.target() + "/door", null, 0, Moves.Door.class);
            if (door.format() != moves.format()) {
                throw Units.busy(); // the units are being brought up to date, one after the other
            }
            if (me.rating < door.minRating()) {
                throw ApiException.conflict("RATING_TOO_LOW");
            }
            if (!door.room()) {
                throw ApiException.conflict("ALLIANCE_FULL");
            }
            moves.go(account, unit);
        }
        if (verb.equals("found") && units.many() && q.name() != null && !q.name().isBlank()
                && units.askAll("/alliances/taken?name=" + java.net.URLEncoder.encode(q.name(), java.nio.charset.StandardCharsets.UTF_8), Boolean.class).containsValue(true)) {
            throw ApiException.conflict("NAME_TAKEN");
        }
        alliances.act(account, verb, q);
    }
}
