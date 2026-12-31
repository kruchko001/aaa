package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.AllianceDef;
import com.astra.content.Content.LawDef;
import com.astra.content.Content.PlacedDef;
import com.astra.content.Content.SpoilDef;
import com.astra.rules.Council;
import com.astra.rules.Goods;
import com.astra.rules.Growth;
import com.astra.rules.Museum;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.rules.Barbarians;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import com.fasterxml.jackson.core.type.TypeReference;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * World war between two alliances: search, Planning Day, War Day, the tally, the result (research C16, D16.4).
 * The server's clock moves it on; no device has a say in any step. The rules of scoring:
 * - a base counts with the best attack on it, so a side has at most five stars for every enemy base;
 * - nobody attacks the same base twice, and an attack counts from the moment it begins, whether it is finished or not;
 * - more stars win; then the higher average of the bases that were attacked at all; then the fewer steps those best attacks took; else it is a draw.
 * What fights is the War Base as it stood when War Day began, with everybody who had come to defend it. Rows are locked in
 * the order alliances, towns by rising account id, war, bases.
 */
@Service
public class Wars {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final TypeReference<List<PlacedDef>> LAYOUT = new TypeReference<>() {};
    private static final TypeReference<List<RecordBuilder.Host>> HOSTS = new TypeReference<>() {};
    private static final TypeReference<TreeMap<String, Integer>> LEVELS = new TypeReference<>() {};
    /** Stands before every name of barbarians in a war. No player and no alliance can have it, so the phone knows which names it may translate. */
    static final String WILD = "~";
    private static final String PLANNING = "planning";

    /** A War Base as an attacker finds it. */
    record Target(long war, int side, int place, int target, String name, String nation, List<PlacedDef> layout, int era,
                  RecordBuilder.Edge edge) {}

    /** Whose base it is; no account for barbarians. */
    record Owner(Long account, String name, int era) {}

    /** What allies have given for a War Base: troops for the Alliance Gate, troop tactics for the Stronghold. */
    record Donated(List<Village.Guest> troops, TreeMap<String, Integer> tactics) {}

    private record Troop(Long account, String name, int era, int rating, String nation, List<PlacedDef> layout) {}

    /** The best attacks on {@code bases} bases together. Those that nobody has attacked do not count. */
    private record Score(int stars, int percent, int bases, int steps) {
        /** The average destruction in tenths of a percent. */
        int average() {
            return bases == 0 ? 0 : (percent * 20 + bases) / (2 * bases);
        }

        Score and(Score base) {
            return new Score(stars + base.stars, percent + base.percent, bases + base.bases, steps + base.steps);
        }
    }

    private static final RowMapper<Score> SCORE = (r, n) -> new Score(r.getInt(1), r.getInt(2), r.getInt(3), r.getInt(4));

    private final JdbcClient db;
    private final Json json;
    private final Towns towns;
    private final Tournament tournament;
    private final VillageRules rules;
    private final RecordBuilder records;
    private final Barbarians barbarians;
    private final Content content;
    private final AllianceDef alliances;
    private final Clock clock;
    private final AstraServer.Settings settings;
    private final Numbers numbers;
    private final Bell bell;

    Wars(JdbcClient db, Json json, Towns towns, Tournament tournament, VillageRules rules, RecordBuilder records, Content content, Clock clock,
         AstraServer.Settings settings, Numbers numbers, Bell bell) {
        this.bell = bell;
        this.db = db;
        this.json = json;
        this.towns = towns;
        this.tournament = tournament;
        this.rules = rules;
        this.records = records;
        this.barbarians = new Barbarians(content);
        this.content = content;
        this.alliances = content.alliances;
        this.clock = clock;
        this.settings = settings;
        this.numbers = numbers;
    }

    /** How often everybody can attack. Nobody attacks the same base twice, so the smallest war has fewer attacks. */
    static int attacks(AllianceDef a, int size) {
        return Math.min(a.warAttacks, size);
    }

    // ------------------------------------------------------------------ search

    /** Everybody of this alliance who wants to fight and has a Command Post, the strongest first. */
    private List<Troop> troops(long alliance) {
        return db.sql("""
                SELECT a.id, a.name, v.era, v.rating, v.nation
                FROM alliance_member m JOIN account a ON a.id = m.account_id JOIN village v ON v.account_id = a.id
                WHERE m.alliance_id = ? AND m.war_ready AND v.post AND v.era >= ? ORDER BY v.era DESC, v.rating DESC, a.id""")
                .params(alliance, alliances.era)
                .query((r, n) -> new Troop(r.getLong(1), r.getString(2), r.getInt(3), r.getInt(4), r.getString(5), List.of())).list();
    }

    private static int strength(List<Troop> troops) {
        return troops.stream().mapToInt(f -> f.era * 100 + f.rating / 10).sum();
    }

    /** The caller holds the alliance's row and has checked who asks. */
    void search(long alliance, int size, long now) {
        List<Troop> ready = troops(alliance);
        if (!alliances.warSizes.contains(size) && !settings.war().smaller().contains(size)) {
            throw ApiException.badRequest();
        }
        if (ready.size() < size) {
            throw ApiException.conflict("TOO_FEW");
        }
        int found = db.sql("""
                UPDATE alliance SET search_size = ?, search_since = ?, search_strength = ?
                WHERE id = ? AND war_id IS NULL AND search_size = 0""")
                .params(size, now, strength(ready.subList(0, size)), alliance).update();
        if (found == 0) {
            throw ApiException.conflict("BUSY_WITH_WAR");
        }
    }

    void stopSearch(long alliance) {
        if (db.sql("UPDATE alliance SET search_size = 0 WHERE id = ? AND search_size > 0").param(alliance).update() == 0) {
            throw ApiException.conflict("NOTHING_THERE");
        }
    }

    private record Seeker(long id, String name, int emblem, long xp, int glory, int size, long since, int strength) {}

    private List<Seeker> seekers(String where, Object... params) {
        return db.sql("SELECT id, name, emblem, xp, glory, search_size, search_since, search_strength FROM alliance WHERE search_size > 0 AND "
                        + where + " LIMIT 1 FOR UPDATE SKIP LOCKED")
                .params(params).query((r, n) -> new Seeker(r.getLong(1), r.getString(2), r.getInt(3), r.getLong(4), r.getInt(5), r.getInt(6),
                        r.getLong(7), r.getInt(8))).list();
    }

    /** Brings two alliances together. The longer one waits the wider the search; after a while barbarians step in. */
    @Transactional
    public boolean pairOne() {
        long now = clock.millis();
        List<Long> waiting = db.sql("SELECT id FROM alliance WHERE search_size > 0 ORDER BY search_since LIMIT 50").query(Long.class).list();
        for (long id : waiting) {
            List<Seeker> first = seekers("id = ?", id);
            if (first.isEmpty()) {
                continue;
            }
            Seeker a = first.get(0);
            double waited = Math.min(1, (now - a.since) / (double) Math.max(1, settings.war().fallbackMs()));
            int apart = (int) (a.strength * (.1 + .4 * waited));
            List<Seeker> second = seekers("id <> ? AND search_size = ? AND search_strength BETWEEN ? AND ? ORDER BY ABS(search_strength - ?)",
                    a.id, a.size, a.strength - apart, a.strength + apart, a.strength);
            if (!second.isEmpty() || waited >= 1) {
                return declare(a, second.isEmpty() ? null : second.get(0), now);
            }
        }
        return false;
    }

    private boolean declare(Seeker a, Seeker b, long now) {
        List<List<Troop>> both = new ArrayList<>();
        boolean complete = true;
        for (Seeker s : b == null ? List.of(a) : List.of(a, b)) {
            List<Troop> ready = troops(s.id);
            if (ready.size() < a.size) { // somebody has left since
                db.sql("UPDATE alliance SET search_size = 0 WHERE id = ?").param(s.id).update();
                news(s.id, now, "war-few", "", "", a.size);
                complete = false;
            } else {
                both.add(ready.subList(0, a.size));
            }
        }
        if (!complete) {
            return true;
        }
        KeyHolder key = new GeneratedKeyHolder();
        long planned = now + settings.war().planningMs();
        db.sql("INSERT INTO war (size, state, created_at, planning_until, battle_until) VALUES (?, 'planning', ?, ?, ?)")
                .params(a.size, now, planned, planned + settings.war().battleMs()).update(key, "id");
        long war = key.getKey().longValue();
        String band = WILD + content.alliances.bands.get(RANDOM.nextInt(content.alliances.bands.size())).name;
        side(war, 0, a.id, a.name, a.emblem, alliances.levelFor(a.xp), a.glory, both.get(0));
        if (b != null) {
            side(war, 1, b.id, b.name, b.emblem, alliances.levelFor(b.xp), b.glory, both.get(1));
            news(b.id, now, "war-found", "", a.name, a.size);
            tournament.warBegins(b.id);
        } else { // as many barbarians as there are of us, of the same eras
            side(war, 1, null, band, RANDOM.nextInt(12), Math.max(1, alliances.levelFor(a.xp) - 1), a.glory, barbariansLike(both.get(0)));
        }
        news(a.id, now, "war-found", "", b != null ? b.name : band, a.size);
        tournament.warBegins(a.id);
        db.sql("UPDATE alliance SET search_size = 0, war_id = ? WHERE id IN (?, ?)").params(war, a.id, b != null ? b.id : a.id).update();
        return true;
    }

    /** One for each of us, of the same era. A name that comes again gets a number, so that everybody can be told apart. */
    private List<Troop> barbariansLike(List<Troop> us) {
        Map<String, Integer> times = new HashMap<>();
        return us.stream().map(f -> {
            List<Content.BotDef> fitting = content.bots.stream().filter(b -> b.era == f.era).toList();
            Content.BotDef bot = fitting.get(RANDOM.nextInt(fitting.size()));
            int n = times.merge(bot.name, 1, Integer::sum);
            return new Troop(null, WILD + (n == 1 ? bot.name : bot.name + " " + n), f.era, 0, "", bot.layout);
        }).toList();
    }

    private void side(long war, int side, Long alliance, String name, int emblem, int level, int glory, List<Troop> troops) {
        db.sql("INSERT INTO war_side (war_id, side, alliance_id, name, emblem, level, glory) VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(war, side, alliance, name, emblem, level, glory).update();
        int place = 1;
        for (Troop f : troops) {
            db.sql("""
                    INSERT INTO war_member (war_id, side, place, account_id, name, era, nation, layout, strength) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(war, side, place++, f.account, f.name, f.era, f.nation, json.write(f.layout),
                            rules.warBase.strength(f.account == null ? f.layout : records.warLayoutOf(towns.peek(f.account).village), f.era)).update();
        }
    }

    // ------------------------------------------------------------------ Planning Day

    /** What a member can do for the base on this place of their own side. Refuses unless it is Planning Day. */
    record Base(long war, int side, int place, Owner owner) {}

    Base base(long alliance, long place, long now) {
        record Found(Base base, String state, long until) {}
        Found f = db.sql("""
                SELECT w.id, m.side, m.place, m.account_id, m.name, m.era, w.state, w.planning_until FROM alliance a JOIN war w ON w.id = a.war_id
                JOIN war_side s ON s.war_id = w.id AND s.alliance_id = a.id JOIN war_member m ON m.war_id = w.id AND m.side = s.side
                WHERE a.id = ? AND m.place = ?""").params(alliance, place).query((r, n) -> {
                    long account = r.getLong(4);
                    Owner owner = new Owner(r.wasNull() ? null : account, r.getString(5), r.getInt(6));
                    return new Found(new Base(r.getLong(1), r.getInt(2), r.getInt(3), owner), r.getString(7), r.getLong(8));
                }).optional().orElseThrow(() -> ApiException.conflict("NOT_IN_WAR"));
        if (!f.state.equals(PLANNING) || now >= f.until) {
            throw ApiException.conflict("NOT_PLANNING_DAY");
        }
        return f.base;
    }

    /** What has been given so far, locked. War Day cannot begin before the caller is done. The towns are locked already. */
    Donated donated(Base b, long now) {
        if (!db.sql("SELECT state = 'planning' AND planning_until > ? FROM war WHERE id = ? FOR SHARE").params(now, b.war).query(Boolean.class).single()) {
            throw ApiException.conflict("NOT_PLANNING_DAY");
        }
        return given(db.sql("SELECT donated FROM war_member WHERE war_id = ? AND side = ? AND place = ? FOR UPDATE").params(b.war, b.side, b.place)
                .query(String.class).optional().orElse(null));
    }

    void donate(Base b, Donated all) {
        db.sql("UPDATE war_member SET donated = ? WHERE war_id = ? AND side = ? AND place = ?").params(json.write(all), b.war, b.side, b.place).update();
    }

    private Donated given(String text) {
        return text == null ? new Donated(new ArrayList<>(), new TreeMap<>()) : json.read(text, Donated.class);
    }

    /** The room that donated troops take, by the size of the troops. */
    int space(Donated all) {
        return all.troops.stream().mapToInt(g -> content.unit(g.unit).spaceAt(g.level) * g.count).sum();
    }

    int tacticRoom(Village v) {
        return rules.standing(v, Goods.STRONGHOLD) ? content.building(Goods.STRONGHOLD).at(Math.max(1, rules.best(v, Goods.STRONGHOLD))).guestTactics : 0;
    }

    /** Asks everybody to give for one's own base. */
    void askTroops(long account, long alliance, String name, long now) {
        Seat me = seat(account);
        if (me == null) {
            throw ApiException.conflict("NOT_IN_WAR");
        }
        if (!me.state.equals(PLANNING)) {
            throw ApiException.conflict("NOT_PLANNING_DAY");
        }
        long last = db.sql("SELECT COALESCE(MAX(at), 0) FROM alliance_news WHERE alliance_id = ? AND kind = 'war-ask' AND who = ?").params(alliance, name)
                .query(Long.class).single();
        if (now - last < alliances.askMinutes * 60_000L) {
            throw ApiException.conflict("TOO_FAST");
        }
        news(alliance, now, "war-ask", name, "", me.place);
    }

    private void lockAlliances(long war) {
        for (long alliance : db.sql("SELECT alliance_id FROM war_side WHERE war_id = ? AND alliance_id IS NOT NULL ORDER BY alliance_id").param(war).query(Long.class).list()) {
            db.sql("SELECT id FROM alliance WHERE id = ? FOR UPDATE").param(alliance).query(Long.class).optional();
        }
    }

    /** Within that time a war that is due begins if a server runs. */
    private static final long LATE_MS = 60_000;

    /** Every War Base is frozen as it stands now, with everybody who defends it: whatever is changed later counts in the next war. */
    @Transactional
    public boolean beginOne() {
        long now = clock.millis();
        Long war = db.sql("SELECT id FROM war WHERE state = 'planning' AND planning_until <= ? ORDER BY planning_until LIMIT 1").param(now)
                .query(Long.class).optional().orElse(null);
        if (war == null) {
            return false;
        }
        lockAlliances(war);
        Map<Long, Towns.Held> all = new TreeMap<>();
        for (long account : db.sql("SELECT account_id FROM war_member WHERE war_id = ? AND account_id IS NOT NULL ORDER BY account_id").param(war)
                .query(Long.class).list()) {
            all.put(account, towns.lock(account));
        }
        record Day(String state, long planned, long until) {}
        Day day = db.sql("SELECT state, planning_until, battle_until FROM war WHERE id = ? FOR UPDATE").param(war)
                .query((r, n) -> new Day(r.getString(1), r.getLong(2), r.getLong(3))).single();
        if (!day.state.equals(PLANNING)) { // another server was faster
            return true;
        }
        if (now - day.planned > LATE_MS) { // no server was there: nobody loses a part of War Day by that
            day = new Day(day.state, now, now + day.until - day.planned);
        }
        record Own(int side, int level, String donated) {}
        for (Map.Entry<Long, Towns.Held> e : all.entrySet()) {
            Own own = db.sql("""
                    SELECT m.side, s.level, m.donated FROM war_member m JOIN war_side s ON s.war_id = m.war_id AND s.side = m.side
                    WHERE m.war_id = ? AND m.account_id = ? FOR UPDATE OF m""").params(war, e.getKey())
                    .query((r, n) -> new Own(r.getInt(1), r.getInt(2), r.getString(3))).single();
            Village v = e.getValue().village;
            rules.settle(v, now);
            Donated given = given(own.donated);
            List<PlacedDef> layout = records.warLayoutOf(v);
            db.sql("UPDATE war_member SET layout = ?, nation = ?, era = ?, shield = ?, hosts = ?, spied = ?, strength = ? WHERE war_id = ? AND account_id = ?")
                    .params(json.write(layout), v.nation, rules.era(v), json.write(rules.growth.shieldOf(v, true)),
                            json.write(records.hosts(v, own.level, given.troops, given.tactics)),
                            json.write(secrets(v)), rules.warBase.strength(layout, rules.era(v)), war, e.getKey()).update();
            v.warDay = day.until;
            towns.save(e.getValue());
        }
        db.sql("UPDATE war SET state = 'battle', planning_until = ?, battle_until = ? WHERE id = ?").params(day.planned, day.until, war).update();
        for (long alliance : db.sql("SELECT a.id FROM war_side s JOIN alliance a ON a.id = s.alliance_id WHERE s.war_id = ?").param(war).query(Long.class).list()) {
            news(alliance, now, "war-begins", "", "", 0);
        }
        return true;
    }

    // ------------------------------------------------------------------ attacks

    private record Seat(long war, int side, int place, int used, String state, long battleUntil, int size) {}

    /** Where this player stands in the war of the alliance they are in now. Those who have left it no longer fight for it. */
    private Seat seat(long account) {
        return db.sql("""
                SELECT w.id, m.side, m.place, m.attacks_used, w.state, w.battle_until, w.size
                FROM alliance_member p JOIN alliance a ON a.id = p.alliance_id JOIN war w ON w.id = a.war_id
                JOIN war_member m ON m.war_id = w.id AND m.account_id = p.account_id
                JOIN war_side s ON s.war_id = w.id AND s.side = m.side AND s.alliance_id = a.id
                WHERE p.account_id = ?""").param(account)
                .query((r, n) -> new Seat(r.getLong(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getString(5), r.getLong(6), r.getInt(7)))
                .optional().orElse(null);
    }

    /** {@code own} is the attacker's town, with the coalitions that help it. */
    Target aim(long account, Village own, int target, long now) {
        Seat me = seat(account);
        if (me == null) {
            throw ApiException.conflict("NOT_IN_WAR");
        }
        if (!me.state.equals("battle") || now >= me.battleUntil) {
            throw ApiException.conflict("NOT_BATTLE_DAY");
        }
        if (me.used >= attacks(alliances, me.size)) {
            throw ApiException.conflict("NO_ATTACKS_LEFT");
        }
        notTwice(me, target);
        return target(me.war, me.side, me.place, target, records.coalitionTroops(own, "attack", level(me.war, me.side)), now);
    }

    private void notTwice(Seat me, int target) {
        if (db.sql("SELECT COUNT(*) FROM battle WHERE war_id = ? AND war_side = ? AND war_place = ? AND war_target = ? AND state IN ('active', 'settled')")
                .params(me.war, me.side, me.place, target).query(Integer.class).single() > 0) {
            throw ApiException.conflict("SAME_TARGET");
        }
    }

    private List<RecordBuilder.Host> hosts(String text) {
        return text == null ? new ArrayList<>() : json.read(text, HOSTS);
    }

    private Target target(long war, int side, int place, int target, List<RecordBuilder.Host> allies, long now) {
        int mine = level(war, side);
        int theirs = level(war, 1 - side);
        return db.sql("SELECT name, nation, layout, busy_until, shield, hosts, era FROM war_member WHERE war_id = ? AND side = ? AND place = ?")
                .params(war, 1 - side, target).query((r, n) -> {
                    if (r.getLong(4) > now) {
                        throw ApiException.conflict("TARGET_BUSY");
                    }
                    RecordBuilder.Edge edge = RecordBuilder.Edge.of(content, mine, theirs)
                            .with(r.getString(5) == null ? new Growth.Shield() : json.read(r.getString(5), Growth.Shield.class));
                    edge.hosts = hosts(r.getString(6));
                    edge.allies = allies;
                    return new Target(war, side, place, target, r.getString(1), r.getString(2), json.read(r.getString(3), LAYOUT), r.getInt(7), edge);
                }).optional().orElseThrow(ApiException::badRequest);
    }

    /** Whose base this side has attacked. */
    Owner owner(long war, int side, int target) {
        return db.sql("SELECT account_id, name, era FROM war_member WHERE war_id = ? AND side = ? AND place = ?").params(war, 1 - side, target).query((r, n) -> {
            long account = r.getLong(1);
            return new Owner(r.wasNull() ? null : account, r.getString(2), r.getInt(3));
        }).single();
    }

    private int level(long war, int side) {
        return db.sql("SELECT level FROM war_side WHERE war_id = ? AND side = ?").params(war, side).query(Integer.class).single();
    }

    /** The attack begins: it is used up, and nobody else can attack this town until it is over. */
    void begin(long account, long war, int side, int target, long now, long deadline) {
        Seat me = seat(account);
        if (me == null || me.war != war) {
            throw ApiException.conflict("NOT_IN_WAR");
        }
        notTwice(me, target); // there may have been an older offer
        // shared, so that the war cannot end between this look and the start of the battle
        boolean open = db.sql("SELECT state = 'battle' AND battle_until > ? FROM war WHERE id = ? FOR SHARE").params(now, war).query(Boolean.class).single();
        if (!open) {
            throw ApiException.conflict("NOT_BATTLE_DAY");
        }
        // the first side's base always comes first, so that two who attack each other at the same moment do not wait for each other
        boolean free = side == 0 || occupy(war, 1 - side, target, now, deadline);
        if (db.sql("UPDATE war_member SET attacks_used = attacks_used + 1 WHERE war_id = ? AND account_id = ? AND attacks_used < ?")
                .params(war, account, attacks(alliances, me.size)).update() == 0) {
            throw ApiException.conflict("NO_ATTACKS_LEFT");
        }
        if (!free || side == 0 && !occupy(war, 1 - side, target, now, deadline)) {
            throw ApiException.conflict("TARGET_BUSY");
        }
        bell.war(war);
    }

    private boolean occupy(long war, int side, int place, long now, long until) {
        return db.sql("UPDATE war_member SET busy_until = ? WHERE war_id = ? AND side = ? AND place = ? AND busy_until <= ?").params(until, war, side, place, now).update() > 0;
    }

    /** Books the result of an attack that had until {@code deadline}. The two bases in the same order as when it began. */
    void book(long war, int side, int place, int target, long deadline, String by, BattleResult result) {
        if (side == 0) {
            won(war, side, place, result.stars);
        }
        int steps = result.stars == 0 && result.percent == 0 ? 0 : result.ticks; // nobody is quicker at achieving nothing
        Score best = db.sql("SELECT best_stars, best_percent, best_by <> '', best_steps FROM war_member WHERE war_id = ? AND side = ? AND place = ? FOR UPDATE")
                .params(war, 1 - side, target).query(SCORE).single();
        if (best.bases == 0 || compare(new Score(result.stars, result.percent, 1, steps), best) > 0) {
            db.sql("UPDATE war_member SET best_stars = ?, best_percent = ?, best_steps = ?, best_by = ? WHERE war_id = ? AND side = ? AND place = ?")
                    .params(result.stars, result.percent, steps, by, war, 1 - side, target).update();
        }
        free(war, 1 - side, target, deadline);
        if (side != 0) {
            won(war, side, place, result.stars);
        }
        bell.war(war);
    }

    private void won(long war, int side, int place, int stars) {
        db.sql("UPDATE war_member SET stars_won = stars_won + ? WHERE war_id = ? AND side = ? AND place = ?").params(stars, war, side, place).update();
    }

    /** The place can be attacked again, unless somebody else has begun since the time of that attack ran out. */
    private void free(long war, int side, int place, long deadline) {
        db.sql("UPDATE war_member SET busy_until = 0 WHERE war_id = ? AND side = ? AND place = ? AND busy_until <= ?").params(war, side, place, deadline).update();
    }

    /** What an attack has carried off goes to the Command Post; more with the perks and the laws of the alliance, and with what adds to any loot, {@code looter} in tenths. The village is locked by the caller. */
    Map<String, Long> keep(Village v, long war, int side, Map<String, Long> loot, Map<String, Integer> looter) {
        int level = level(war, side);
        Map<String, Long> gain = new TreeMap<>();
        loot.forEach((r, n) -> gain.put(r, more(v, level, r, n, looter.get(r))));
        return putAway(v, gain);
    }

    private long more(Village v, int level, String r, long amount, int tenths) {
        return VillageRules.more(amount, tenths + 10 * alliances.perk(level, "warReward") + rules.growth.tenths(v, "warReward:" + r, true));
    }

    /** What the war brings in the end, for every War Base where somebody has won a star: the stronger the base, the more, and more for a win than for a draw or a loss. */
    private Map<String, Long> spoils(Village v, long war, int side, int place, int level, String result) {
        Map<String, Long> gain = new TreeMap<>();
        for (int strength : db.sql("""
                SELECT m.strength FROM battle b JOIN war_member m ON m.war_id = b.war_id AND m.side = 1 - b.war_side AND m.place = b.war_target
                WHERE b.war_id = ? AND b.war_side = ? AND b.war_place = ? AND b.state = 'settled' AND b.stars > 0""")
                .params(war, side, place).query(Integer.class).list()) {
            SpoilDef base = alliances.warLoot.get(strength);
            for (String r : List.of("food", "gold", "oil")) {
                gain.merge(r, (r.equals("oil") ? base.oil : base.gold) * alliances.warShares.get(result) / 100, Long::sum);
            }
            gain.merge(Goods.RUBIES, (long) alliances.warRubies.get(result), Long::sum);
        }
        gain.replaceAll((r, n) -> !r.equals(Goods.RUBIES) ? more(v, level, r, n, 0)
                : VillageRules.portion(n, 100 + alliances.perk(level, "rubies") + rules.growth.sum(v, "rubies", true)));
        return gain;
    }

    /** Puts war loot into the Command Post, as far as there is room. */
    private Map<String, Long> putAway(Village v, Map<String, Long> gain) {
        Map<String, Long> kept = new TreeMap<>();
        gain.forEach((r, n) -> {
            long room = rules.warLootRoom(v, r);
            long there = v.warLoot.getOrDefault(r, 0L);
            long taken = Math.min(n, Math.max(0, room - there));
            if (taken > 0) {
                v.warLoot.put(r, there + taken);
                kept.put(r, taken);
            }
        });
        return kept;
    }

    /** Barbarians attack too, spread evenly over the day, everyone as often as a player may. What they have missed because no server was there they do not make up for after the end: nobody else can. */
    @Transactional
    public boolean barbarianAttack() {
        long now = clock.millis();
        record Due(long war, int place, int era, int used) {}
        Due d = db.sql("""
                SELECT m.war_id, m.place, m.era, m.attacks_used FROM war w
                JOIN war_side s ON s.war_id = w.id AND s.alliance_id IS NULL
                JOIN war_member m ON m.war_id = w.id AND m.side = s.side
                WHERE w.state = 'battle' AND w.battle_until > ? AND m.attacks_used < LEAST(?, w.size)
                  AND w.planning_until + (w.battle_until - w.planning_until) * (m.attacks_used * w.size + m.place) / (LEAST(?, w.size) * w.size + 1) <= ?
                ORDER BY m.attacks_used, m.place LIMIT 1""")
                .params(now, alliances.warAttacks, alliances.warAttacks, now)
                .query((r, n) -> new Due(r.getLong(1), r.getInt(2), r.getInt(3), r.getInt(4))).optional().orElse(null);
        if (d == null) {
            return false;
        }
        int target = db.sql("""
                SELECT m.place FROM war_member m WHERE m.war_id = ? AND m.side = 0
                  AND NOT EXISTS (SELECT 1 FROM battle b WHERE b.war_id = m.war_id AND b.war_side = 1 AND b.war_place = ? AND b.war_target = m.place)
                ORDER BY m.best_stars = ?, ABS(m.place - ?) + m.best_stars, m.place LIMIT 1""")
                .params(d.war, d.place, content.rules.mostStars(), d.place).query(Integer.class).single();
        Target t = target(d.war, 1, d.place, target, List.of(), 0);
        t.edge.arms += t.edge.shield.strength; // barbarians keep pace with whom they attack
        long seed = RANDOM.nextLong();
        BattleRecord record = records.build(barbarians.warband(d.era, 55 + RANDOM.nextInt(40)), t.layout, t.nation, Map.of(), seed, t.edge);
        List<Order> orders = Barbarians.orders(record, seed);
        BattleResult result = Battle.run(record, orders);
        // nothing was locked while the battle was fought. Now it is the war, and the first side's base before the other one
        boolean open = db.sql("SELECT state = 'battle' FROM war WHERE id = ? FOR SHARE").param(d.war).query(Boolean.class).single();
        if (!open) {
            return true;
        }
        db.sql("SELECT place FROM war_member WHERE war_id = ? AND side = 0 AND place = ? FOR UPDATE").params(d.war, target).query(Integer.class).single();
        if (db.sql("UPDATE war_member SET attacks_used = attacks_used + 1 WHERE war_id = ? AND side = 1 AND place = ? AND attacks_used = ?").params(d.war, d.place, d.used).update() == 0) {
            return true; // another server was faster
        }
        String name = db.sql("SELECT name FROM war_member WHERE war_id = ? AND side = 1 AND place = ?").params(d.war, d.place).query(String.class).single();
        book(d.war, 1, d.place, target, now, name, result);
        Api.Outcome outcome = new Api.Outcome(result, Map.of(), Map.of(), 0, 0, Map.of(), Map.of(), 0, 0, null, 0);
        db.sql("""
                INSERT INTO battle (id, attacker_id, defender_id, request_id, kind, source, opponent, state, deadline, created_at, started_at, settled_at,
                  record, sim, steps, step_ms, orders, outcome, stars, percent, war_id, war_side, war_place, war_target)
                VALUES (?, NULL, NULL, ?, 'war', ?, ?, 'settled', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)""")
                .params(numbers.next(Numbers.BATTLE), java.util.UUID.randomUUID().toString().substring(0, 32), name, t.name, now, now, now, now, json.keep(record), record.simVersion, result.ticks, record.tickMs, Packed.keepList(json.write(orders)),
                        json.write(outcome), result.stars, result.percent, d.war, d.place, target).update();
        return true;
    }

    // ------------------------------------------------------------------ the end

    private Score score(long war, int side) {
        return db.sql("SELECT SUM(best_stars), SUM(best_percent), SUM(best_by <> ''), SUM(best_steps) FROM war_member WHERE war_id = ? AND side = ?")
                .params(war, 1 - side).query(SCORE).single();
    }

    /** More stars, then the higher average, then the shorter time: that says something only about those who have attacked. */
    private static int compare(Score a, Score b) {
        int order = Integer.compare(a.stars, b.stars);
        if (order == 0) {
            order = Integer.compare(a.percent * Math.max(1, b.bases), b.percent * Math.max(1, a.bases));
        }
        return order != 0 || a.bases == 0 || b.bases == 0 ? order : Integer.compare(b.steps, a.steps);
    }

    /** The laws of an alliance; barbarians have none. */
    private TreeMap<String, Integer> laws(Long alliance) {
        return json.read(alliance == null ? "{}" : db.sql("SELECT laws FROM alliance WHERE id = ?").param(alliance).query(String.class).optional().orElse("{}"), LEVELS);
    }

    /** What these laws give of one kind, whoever has a Parliament. */
    private int lawOf(TreeMap<String, Integer> passed, String kind) {
        int total = 0;
        for (Map.Entry<String, Integer> e : passed.entrySet()) {
            LawDef law = content.law(e.getKey());
            total += law == null ? 0 : Growth.risen(law.gives, kind, e.getValue());
        }
        return total;
    }

    /** Alliance XP: for the first success against every base, by its age; more from a share of all stars on; and for a win. Laws add to each of them. */
    private int xp(long war, int side, int stars, boolean won, TreeMap<String, Integer> laws) {
        List<Integer> bases = db.sql("SELECT IF(best_stars > 0, era, 0) FROM war_member WHERE war_id = ? AND side = ?").params(war, 1 - side).query(Integer.class).list();
        int xp = won ? alliances.xpWin + lawOf(laws, "allianceXp:win") : 0;
        int first = lawOf(laws, "allianceXp:first");
        for (int era : bases) {
            xp += era == 0 ? 0 : alliances.xpFirst.get(era - 1) + first;
        }
        for (List<Integer> step : alliances.xpShares) {
            xp += stars * 100 >= step.get(0) * bases.size() * content.rules.mostStars() ? step.get(1) + lawOf(laws, step.get(0) == 40 ? "allianceXp:forty" : "allianceXp:sixty") : 0;
        }
        return xp;
    }

    /** When time is up the attacks that are still running are waited for; the war is over when the last one is settled. */
    @Transactional
    public boolean endOne() {
        long now = clock.millis();
        if (db.sql("UPDATE war SET state = 'tally' WHERE state = 'battle' AND battle_until <= ? ORDER BY battle_until LIMIT 1").param(now).update() > 0) {
            return true;
        }
        Long war = db.sql("""
                SELECT w.id FROM war w WHERE w.state = 'tally'
                  AND NOT EXISTS (SELECT 1 FROM battle b WHERE b.war_id = w.id AND b.state = 'active')
                ORDER BY w.battle_until LIMIT 1""").query(Long.class).optional().orElse(null);
        if (war == null) {
            return false;
        }
        lockAlliances(war);
        if (!db.sql("SELECT state FROM war WHERE id = ? FOR UPDATE").param(war).query(String.class).single().equals("tally")) { // another server was faster
            return true;
        }
        Score[] scores = {score(war, 0), score(war, 1)};
        int order = compare(scores[0], scores[1]);
        int[] glory = db.sql("SELECT glory FROM war_side WHERE war_id = ? ORDER BY side").param(war).query(Integer.class).list().stream().mapToInt(i -> i).toArray();
        int stake = db.sql("SELECT COUNT(*), COALESCE(SUM(era), 0) FROM war_member WHERE war_id = ?").param(war).query((r, n) -> tournament.stake(r.getInt(1), r.getInt(2))).single();
        for (int side = 0; side < 2; side++) {
            int mine = side == 0 ? order : -order;
            String result = mine > 0 ? "win" : mine < 0 ? "loss" : "draw";
            // none for barbarians and for an alliance that has closed since
            Long alliance = db.sql("SELECT a.id FROM war_side s JOIN alliance a ON a.id = s.alliance_id WHERE s.war_id = ? AND s.side = ?").params(war, side)
                    .query(Long.class).optional().orElse(null);
            int xp = xp(war, side, scores[side].stars, mine > 0, laws(alliance));
            int change = alliance == null ? 0 : tournament.warEnds(alliance, result, stake, glory[side], glory[1 - side], now);
            db.sql("UPDATE war_side SET result = ?, glory_change = ?, xp_gain = ? WHERE war_id = ? AND side = ?").params(result, change, xp, war, side).update();
            if (alliance != null) {
                db.sql("UPDATE alliance SET war_id = NULL, xp = xp + ?, wins = wins + ?, draws = draws + ?, losses = losses + ? WHERE id = ?")
                        .params(xp, mine > 0 ? 1 : 0, mine == 0 ? 1 : 0, mine < 0 ? 1 : 0, alliance).update();
                news(alliance, now, "war-" + result, "", "", scores[side].stars);
            }
        }
        db.sql("UPDATE war SET state = 'over', over_at = ?, owes = TRUE WHERE id = ?").params(now, war).update();
        return true;
    }

    /** Wars that have been over for so long, once everybody has what they brought. Their battles have left before. True if there may be more. */
    boolean tidyOne() {
        Long war = db.sql("SELECT w.id FROM war w WHERE w.over_at < ? AND NOT EXISTS (SELECT 1 FROM war_member m WHERE m.war_id = w.id AND m.paid = FALSE AND m.account_id IS NOT NULL)"
                + " ORDER BY w.over_at LIMIT 1").param(clock.millis() - (settings.keepDays() + 1) * 86_400_000L).query(Long.class).optional().orElse(null);
        return war != null && db.sql("DELETE FROM war WHERE id = ?").param(war).update() == 1;
    }

    /** The War Chest for one's own attacks: all of them in a war that is won, all of them with stars, or one with stars. Empty for less. */
    private String chest(long war, int side, int place, boolean won) {
        int all = attacks(alliances, db.sql("SELECT size FROM war WHERE id = ?").param(war).query(Integer.class).single());
        List<Integer> stars = db.sql("SELECT stars FROM battle WHERE war_id = ? AND war_side = ? AND war_place = ? AND state = 'settled'")
                .params(war, side, place).query(Integer.class).list();
        long good = stars.stream().filter(n -> n > 0).count();
        return won && stars.size() >= all ? "war-conqueror" : good >= all ? "war-combatant" : good > 0 ? "war-cadet" : "";
    }

    /** The reward for the outcome, for everybody who attacked at least once. One town at a time, looked for only in the wars that still owe something ({@code owes}). */
    @Transactional
    public boolean payOne() {
        record Owed(long war, int side, int place, long account, int used) {}
        Owed o = db.sql("""
                SELECT STRAIGHT_JOIN m.war_id, m.side, m.place, m.account_id, m.attacks_used FROM war w JOIN war_member m ON m.war_id = w.id
                WHERE w.owes = TRUE AND m.paid = FALSE AND m.account_id IS NOT NULL LIMIT 1 FOR UPDATE OF m SKIP LOCKED""")
                .query((r, n) -> new Owed(r.getLong(1), r.getInt(2), r.getInt(3), r.getLong(4), r.getInt(5))).optional().orElse(null);
        if (o == null) { // whoever another server is paying at this moment still counts as unpaid, and that war is looked at again
            for (long war : db.sql("SELECT w.id FROM war w WHERE w.owes = TRUE AND NOT EXISTS (SELECT 1 FROM war_member m WHERE m.war_id = w.id AND m.paid = FALSE AND m.account_id IS NOT NULL)")
                    .query(Long.class).list()) {
                db.sql("UPDATE war SET owes = FALSE WHERE id = ?").param(war).update();
            }
            return false;
        }
        if (o.used > 0) {
            String result = db.sql("SELECT result FROM war_side WHERE war_id = ? AND side = ?").params(o.war, o.side).query(String.class).single();
            Towns.Held h = towns.lock(o.account);
            rules.settle(h.village, clock.millis());
            Map<String, Long> kept = putAway(h.village, spoils(h.village, o.war, o.side, o.place, level(o.war, o.side), result));
            String chest = chest(o.war, o.side, o.place, result.equals("win"));
            if (!chest.isEmpty()) {
                h.village.bag.merge(chest, 1, Integer::sum);
                kept.put(chest, 1L);
                db.sql("UPDATE war_member SET chest = ? WHERE war_id = ? AND side = ? AND place = ?").params(chest, o.war, o.side, o.place).update();
            }
            long platinum = result.equals("win") ? rules.growth.sum(h.village, "warWon:platinum", true) : 0;
            if (platinum > 0) { // straight into the town: the Command Post has no room for it
                rules.gift(h.village, Map.of("platinum", platinum));
                kept.put("platinum", platinum);
            }
            towns.saveTheirs(h);
            towns.book(o.account, null, "war-" + result, kept, 1, clock.millis());
        }
        db.sql("UPDATE war_member SET paid = TRUE WHERE war_id = ? AND side = ? AND place = ?").params(o.war, o.side, o.place).update();
        return true;
    }

    // ------------------------------------------------------------------ looking

    /** The war of the player's alliance, or the last one it was in; {@code glory} and {@code streak} are what the alliance has now. */
    private record Seen(long war, int side, int size, String state, long until, int glory, int streak) {}

    private Seen seen(long account) {
        return db.sql("""
                SELECT w.id, s.side, w.size, w.state, IF(w.state = 'planning', w.planning_until, w.battle_until), a.glory, a.streak
                FROM alliance_member p JOIN alliance a ON a.id = p.alliance_id JOIN war_side s ON s.alliance_id = a.id JOIN war w ON w.id = s.war_id
                WHERE p.account_id = ? ORDER BY s.war_id DESC LIMIT 1""").param(account)
                .query((r, n) -> new Seen(r.getLong(1), r.getInt(2), r.getInt(3), r.getString(4), r.getLong(5), r.getInt(6), r.getInt(7))).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE"));
    }

    /**
     * How that war stands. Whoever looks takes one line to the database for everything, here as in {@link #scout} and {@link #ally}: a look that needed a second one while it holds the first
     * could wait for others that do the same, until nobody in the whole game gets one any more.
     */
    @Transactional
    public Api.War view(long account) {
        long now = clock.millis();
        Seen war = seen(account);
        List<List<Api.WarSpot>> spots = List.of(new ArrayList<>(), new ArrayList<>());
        Score[] scores = {new Score(0, 0, 0, 0), new Score(0, 0, 0, 0)};
        int[] mine = {0, 0};
        int[] eras = {0};
        String[] chest = {""};
        int most = attacks(alliances, war.size);
        db.sql("""
                SELECT side, place, name, era, nation, best_stars, best_percent, best_by, attacks_used, stars_won, busy_until, account_id, donated, chest, strength, best_steps
                FROM war_member WHERE war_id = ? ORDER BY side, place""").param(war.war).query(r -> {
            int side = r.getInt(1);
            int left = Math.max(0, most - r.getInt(9));
            spots.get(side).add(new Api.WarSpot(r.getInt(2), r.getString(3), r.getInt(4), r.getString(5), r.getInt(6), r.getInt(7), r.getString(8),
                    left, r.getInt(10), r.getLong(11) > now, side == war.side ? space(given(r.getString(13))) : 0, r.getInt(15)));
            scores[1 - side] = scores[1 - side].and(new Score(r.getInt(6), r.getInt(7), r.getString(8).isEmpty() ? 0 : 1, r.getInt(16)));
            eras[0] += r.getInt(4);
            if (r.getLong(12) == account && side == war.side) {
                mine[0] = r.getInt(2);
                mine[1] = left;
                chest[0] = r.getString(14);
            }
        });
        int[] glory = {0, 0};
        List<Api.WarSide> sides = db.sql("SELECT side, name, emblem, level, result, glory_change, xp_gain, glory FROM war_side WHERE war_id = ? ORDER BY side")
                .param(war.war).query((r, n) -> {
                    Score s = scores[r.getInt(1)];
                    glory[r.getInt(1)] = r.getInt(8);
                    return new Api.WarSide(r.getString(2), r.getInt(3), r.getInt(4), s.stars, s.average() / 10, s.average(), r.getString(5), r.getInt(6),
                            r.getInt(7), spots.get(r.getInt(1)), seconds(s.steps));
                }).list();
        List<Api.WarAttack> attacks = db.sql("""
                SELECT id, war_side, war_place, war_target, stars, percent, settled_at, steps FROM battle
                WHERE war_id = ? AND state = 'settled' ORDER BY settled_at DESC, id DESC LIMIT 200""").param(war.war)
                .query((r, n) -> new Api.WarAttack(r.getLong(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getInt(6), r.getLong(7), seconds(r.getInt(8)))).list();
        int[] stakes = {0, 0};
        if (!war.state.equals("over")) {
            int stake = tournament.stake(spots.get(0).size() + spots.get(1).size(), eras[0]);
            stakes[0] = tournament.change("win", stake, war.glory, glory[war.side], glory[1 - war.side], war.streak);
            stakes[1] = tournament.change("loss", stake, war.glory, glory[war.side], glory[1 - war.side], war.streak);
        }
        return new Api.War(war.war, war.state, war.until, war.side, mine[0], mine[1], sides, attacks, chest[0], stakes[0], stakes[1]);
    }

    private int seconds(int steps) {
        return (int) (steps * (long) content.rules.tickMs / 1000);
    }

    private static Map<String, Integer> generals(List<RecordBuilder.Host> hosts) {
        Map<String, Integer> all = new TreeMap<>();
        hosts.stream().filter(h -> h.from.equals(Growth.CASTLE) || h.from.equals(Growth.PENTAGON)).forEach(h -> all.put(h.unit, h.level));
        return all;
    }

    /** A look at a base of the other side. On Planning Day it is still being changed, so it is shown as it stands. */
    @Transactional
    public Api.Scouted scout(long account, int place) {
        Seen war = seen(account);
        return db.sql("SELECT name, nation, layout, account_id, hosts, spied FROM war_member WHERE war_id = ? AND side = ? AND place = ?")
                .params(war.war, 1 - war.side, place).query((r, n) -> {
                    long owner = r.getLong(4);
                    if (war.state.equals(PLANNING) && owner != 0) {
                        Village v = towns.peek(owner).village;
                        return new Api.Scouted(r.getString(1), v.nation, withoutTraps(records.warLayoutOf(v)),
                                generals(records.hosts(v, 1, List.of(), Map.of())), report(war, place, secrets(v)));
                    }
                    String known = r.getString(6);
                    return new Api.Scouted(r.getString(1), r.getString(2), withoutTraps(json.read(r.getString(3), LAYOUT)), generals(hosts(r.getString(5))),
                            report(war, place, known == null ? secrets(new Village()) : json.read(known, Api.Spied.class)));
                }).optional().orElseThrow(ApiException::badRequest);
    }

    /** Everything that a Spy could find out about a town. */
    private Api.Spied secrets(Village v) {
        Map<String, Integer> houses = new TreeMap<>();
        for (String house : List.of(Growth.LIBRARY, Growth.UNIVERSITY, Museum.HOUSE, Council.HOUSE, Growth.MANUFACTORY)) {
            houses.put(house, rules.best(v, house));
        }
        return new Api.Spied("", houses, v.learned, v.finds.stream().filter(f -> f.house.equals(Museum.HOUSE) && !f.wing.isEmpty() && rules.museum.hallOf(f).equals(Growth.WAR)).toList(),
                v.finds.stream().filter(f -> f.house.equals(Council.HOUSE) && f.wing.equals(Growth.WAR)).toList(), v.pieces.stream().filter(p -> !p.on.isEmpty()).toList());
    }

    /** A Spy looks only at whoever stands opposite, in the same place; the whole alliance reads the report. Null if nobody there has learned to spy. */
    private Api.Spied report(Seen war, int place, Api.Spied all) {
        return db.sql("SELECT name, account_id FROM war_member WHERE war_id = ? AND side = ? AND place = ? AND account_id IS NOT NULL")
                .params(war.war, war.side, place).query((r, n) -> {
                    Village v = towns.peek(r.getLong(2)).village;
                    boolean research = rules.growth.sum(v, "spy:research", true) > 0;
                    boolean support = rules.growth.sum(v, "spy:support", true) > 0;
                    boolean museum = rules.growth.sum(v, "spy:museum", true) > 0;
                    return !research && !support && !museum ? null : new Api.Spied(r.getString(1), all.houses(), research ? all.learned() : null,
                            museum ? all.artifacts() : null, support ? all.councilors() : null, support ? all.munitions() : null);
                }).list().stream().filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** A base of one's own side, with what has been donated for it and how much more there is room for. */
    @Transactional
    public Api.Ally ally(long account, int place) {
        Seen war = seen(account);
        int level = level(war.war, war.side);
        return db.sql("SELECT name, nation, layout, account_id, donated FROM war_member WHERE war_id = ? AND side = ? AND place = ? AND account_id IS NOT NULL")
                .params(war.war, war.side, place).query((r, n) -> {
                    Village v = towns.peek(r.getLong(4)).village;
                    boolean planning = war.state.equals(PLANNING);
                    Donated all = given(r.getString(5));
                    return new Api.Ally(place, r.getString(1), planning ? v.nation : r.getString(2),
                            planning ? records.warLayoutOf(v) : json.read(r.getString(3), LAYOUT), all.troops, room(v, level), all.tactics, tacticRoom(v));
                }).optional().orElseThrow(ApiException::badRequest);
    }

    /** Room for donated troops at the Alliance Gate; nothing without one. */
    int room(Village v, int level) {
        int gate = rules.guestRoom(v);
        return gate == 0 ? 0 : gate + alliances.perk(level, "guests");
    }

    List<PlacedDef> withoutTraps(List<PlacedDef> layout) {
        return layout.stream().filter(p -> !content.building(p.type).is("trap")).toList();
    }

    /** How the war stands, in a few numbers. A town asks for it again and again, so it reads little. */
    public Api.WarSign sign(long account) {
        Api.Membership m = towns.membership(account);
        if (m == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NO_ALLIANCE");
        }
        return sign(m);
    }

    Api.WarSign sign(Api.Membership m) {
        if (m.warUntil() == 0) { // at most a search for one: most of the time, and asked by every member again and again
            return new Api.WarSign(m.war(), 0, 0, 0, 0);
        }
        record Side(long war, int side) {}
        Side s = db.sql("SELECT s.war_id, s.side FROM alliance a JOIN war_side s ON s.war_id = a.war_id AND s.alliance_id = a.id WHERE a.id = ?").param(m.id())
                .query((r, n) -> new Side(r.getLong(1), r.getInt(2))).optional().orElse(null);
        return new Api.WarSign(m.war(), m.warUntil(), m.attacksLeft(), s == null ? 0 : score(s.war, s.side).stars, s == null ? 0 : score(s.war, 1 - s.side).stars);
    }

    /** An attack that was called off: it is given back, and the place it was aimed at is free again. */
    void takeBack(long war, int side, int place, int target, long deadline) {
        db.sql("UPDATE war_member SET attacks_used = attacks_used - 1 WHERE war_id = ? AND side = ? AND place = ? AND attacks_used > 0")
                .params(war, side, place).update();
        free(war, 1 - side, target, deadline);
    }

    boolean mayWatch(long account, long war) {
        return db.sql("""
                SELECT COUNT(*) FROM war_side s JOIN alliance_member p ON p.alliance_id = s.alliance_id WHERE s.war_id = ? AND p.account_id = ?""")
                .params(war, account).query(Integer.class).single() > 0;
    }

    /** Is this player's alliance that side of the war? */
    boolean defends(long account, long war, int side) {
        return db.sql("""
                SELECT COUNT(*) FROM war_side s JOIN alliance_member p ON p.alliance_id = s.alliance_id WHERE s.war_id = ? AND s.side = ? AND p.account_id = ?""")
                .params(war, side, account).query(Integer.class).single() > 0;
    }

    void news(long alliance, long at, String kind, String who, String other, long n) {
        news(alliance, at, kind, who, other, n, "");
    }

    void news(long alliance, long at, String kind, String who, String other, long n, String words) {
        db.sql("INSERT INTO alliance_news (alliance_id, at, kind, who, other, n, words) VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(alliance, at, kind, who, other, n, words).update();
        // when the war moves on, the town and the sign of the war say so as well
        bell.alliance(alliance, kind.startsWith("war-") ? Bell.BOARD | Bell.WAR | Bell.TOWN : Bell.BOARD);
    }
}
