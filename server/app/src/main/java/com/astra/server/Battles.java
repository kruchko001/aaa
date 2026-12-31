package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.MissionDef;
import com.astra.rules.Command;
import com.astra.rules.Goods;
import com.astra.rules.Growth;
import com.astra.rules.Museum;
import com.astra.rules.Raids;
import com.astra.rules.RecordBuilder;
import com.astra.rules.Village;
import com.astra.rules.VillageRules;
import com.astra.sim.Battle;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A battle is offered (record frozen), started (army leaves home), fed with orders and settled once.
 * The server runs the record itself; the device only shows it. Until a battle has begun the device knows what scouts can see,
 * and no more. Locks are always taken in the order battle, towns by rising account id, war, events, season.
 * A Strike is fought against a copy of a town, and so is a Friendly Challenge: nothing happens to the town, and no troops are used up.
 */
@Service
public class Battles {
    private static final Logger LOG = LoggerFactory.getLogger(Battles.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final TypeReference<List<Order>> ORDERS = new TypeReference<>() {};
    private static final TypeReference<TreeMap<String, Long>> AMOUNTS = new TypeReference<>() {};
    /** The state of a battle into which nobody was sent. */
    private static final String WITHDRAWN = "withdrawn";
    private static final int MAX_ORDERS = 2_000;
    private static final long PACE_SLACK_MS = 5_000;
    /** So often orders are written anew if others have come in between. */
    private static final int TRIES = 5;
    /** Longer than its steps by so much, a battle has been stopped on the way. */
    private static final long SLOW_MS = 45_000;
    /** The app hands its orders in every ten seconds. What comes so much later has been held back, or had no connection. */
    private static final long HELD_MS = 30_000;
    private static final long DAY_MS = 86_400_000L;
    /** If no server was there, whoever has fought on meanwhile gets so long after its start to hand in the rest of the battle. */
    static final long BACK_MS = 60_000;
    private static final String MISSION = "mission";
    private static final String RAID = "raid";
    private static final String BARBARIAN = "barbarian";
    static final String WAR = "war";
    static final String STRIKE = "strike";
    static final String FRIENDLY = "friendly";
    /** A battle that begins by itself when the time to look around is over: the word of it may take so long to arrive. */
    private static final long START_SLACK_MS = 10_000;
    /** So many searches of an account are remembered. */
    private static final int SEARCHED = 8;
    private static final long REMEMBERED_BYTES = 4L << 20;
    /** What a search with a fee has found. */
    private static final String PAID = "(kind = 'barbarian' OR kind = 'raid' AND source = '')";
    /** Remembered beside them: with its number after this, an offer that took the place of one nobody saw. */
    private static final String REPLACES = "+";

    /** {@code host} is whose town a copy was made of, {@code behind} by how much an order has come after its step at most. */
    private record Row(long id, long attacker, Long defender, String kind, String source, String opponent, String state,
                       long deadline, long startedAt, byte[] record, String orders, String outcome, long war, int warSide,
                       int warPlace, int warTarget, Long host, long behind, int sim, int steps, int stepMs, int medalsWon, int medalsLost) {
        /** Recorded under other rules of battle, before the server was renewed. Nobody can compute it any more. */
        boolean outdated() {
            return !BattleRecord.known(sim);
        }
    }

    private final JdbcClient db;
    private final Json json;
    private final Towns towns;
    private final Matchmaker matchmaker;
    private final Wars wars;
    private final Live live;
    private final Seasons seasons;
    private final VillageRules rules;
    private final RecordBuilder records;
    private final Raids raids;
    private final Neighbours neighbours;
    private final Content content;
    private final Watch watch;
    private final Clock clock;
    private final AstraServer.Settings settings;
    private final TransactionTemplate together;
    private final Numbers numbers;
    private final long began;
    /** The ids of the last searches that were answered. */
    private final Memory<List<String>> searched = new Memory<>(REMEMBERED_BYTES, ids -> 100 + 60 * ids.size());

    Battles(JdbcClient db, Json json, Towns towns, Matchmaker matchmaker, Wars wars, Live live, Seasons seasons, VillageRules rules,
            RecordBuilder records, Raids raids, Neighbours neighbours, Content content, Watch watch, Clock clock, AstraServer.Settings settings,
            TransactionTemplate together, Numbers numbers) {
        this.db = db;
        this.json = json;
        this.towns = towns;
        this.matchmaker = matchmaker;
        this.wars = wars;
        this.live = live;
        this.seasons = seasons;
        this.rules = rules;
        this.records = records;
        this.raids = raids;
        this.neighbours = neighbours;
        this.content = content;
        this.watch = watch;
        this.clock = clock;
        this.settings = settings;
        this.together = together;
        this.numbers = numbers;
        this.began = clock.millis();
    }

    // ------------------------------------------------------------------ offer

    /**
     * The same request id returns the same offer, so a lost reply costs nothing twice. If the player has searched on since then, it is a copy that was stuck on the line: nobody waits for
     * its answer, and it neither costs anything nor takes away what is on the screen now.
     */
    @Transactional
    public Api.Offer offer(long account, Api.BattleRequest request) {
        if (!Towns.named(request.requestId())) {
            throw ApiException.badRequest();
        }
        Towns.Held me = towns.lock(account);
        Row earlier = one("attacker_id = ? AND request_id = ?", false, account, request.requestId());
        if (earlier != null) {
            return offerOf(me, earlier);
        }
        List<String> before = searched.get(account);
        if (before != null && before.contains(request.requestId())) {
            throw ApiException.conflict("OFFER_LAPSED");
        }
        List<String> known = new ArrayList<>(before == null ? List.of() : before.subList(Math.max(0, before.size() - SEARCHED + 1), before.size()));
        known.add(request.requestId());
        searched.putAfterwards(account, known);
        long now = clock.millis();
        Row shown = request.after() > 0 ? one("id = ? AND attacker_id = ? AND state = 'offered'", false, request.after(), account) : null;
        // the answer took so long that the time to look around was over: another one for the same fee, but only once, or looking around would cost nothing
        boolean paid = request.unseen() > 0 && !known.contains(REPLACES + request.unseen())
                && is("id = ? AND attacker_id = ? AND state = 'offered' AND deadline <= ? AND " + PAID, request.unseen(), account, now);
        lookElsewhere(account, search(request), now);
        Api.Offer next = nextOffer(me, request, paid, now);
        if (paid) {
            known.add(REPLACES + next.battleId());
        }
        if (shown == null || shown.outdated()) {
            return next;
        }
        ObjectNode change = Change.parts(json.tree(scouted(recordOf(shown))), json.tree(next.record()));
        return new Api.Offer(next.battleId(), next.kind(), next.opponent(), next.expiresAt(), null, next.bonus(), next.medalsWon(), next.medalsLost(), change, null);
    }

    private Api.Offer nextOffer(Towns.Held me, Api.BattleRequest request, boolean paid, long now) {
        rules.settle(me.village, now);
        if (me.village.guests.isEmpty() && rules.command.army(me.village).stream().noneMatch(one -> fights(one.item))) {
            throw ApiException.conflict("ARMY_EMPTY");
        }
        if (request.warPlace() > 0) {
            return offerWar(me, request, now);
        }
        if (request.revenge() > 0) {
            return offerRevenge(me, request, now);
        }
        if (request.challenge() > 0) {
            return offerChallenge(me, request, now);
        }
        if (request.strike()) {
            return offerStrike(me, request, now);
        }
        boolean mission = request.mission() != null && !request.mission().isEmpty();
        return mission ? offerMission(me, request, now) : offerRaid(me, request, paid, now);
    }

    /** Troops that can do harm, or a tactic that brings some. */
    private boolean fights(String item) {
        Content.UnitDef u = content.unit(item);
        if (u == null) {
            return content.tactic(item).kind.equals("troops") && fights(content.tactic(item).unit);
        }
        return u.at(1).damage > 0 && !u.heals || !u.cargo.isEmpty() || !u.lets.isEmpty();
    }

    private Api.Offer offerMission(Towns.Held me, Api.BattleRequest request, long now) {
        MissionDef m = content.mission(request.mission());
        if (m == null) {
            throw ApiException.badRequest();
        }
        if (!rules.missionOpen(me.village, m)) {
            throw ApiException.conflict("MISSION_LOCKED");
        }
        Map<String, Long> loot = rules.missionLeft(me.village, m);
        return store(me, request, MISSION, m.id, m.name, null, null, records.build(me.village, m.layout, m.nation, loot, RANDOM.nextLong()), now,
                content.rules.raid.campaignSeconds, Map.of());
    }

    /** Whoever attacks another player gives up the own peace: only if that is meant, as far as the player knows of it. */
    private void endTreaty(Towns.Held me, Api.BattleRequest request, long now) {
        if (me.shieldUntil > now && !me.quiet && !request.breakTreaty()) {
            throw ApiException.conflict("TREATY_RUNS");
        }
        me.shieldUntil = Math.min(me.shieldUntil, now);
        me.quiet = false;
    }

    /** Costs gold for every opponent, or Crowns for what is missing of it, and the own treaty: whoever ends one strikes harder in the next battle. */
    private Api.Offer offerRaid(Towns.Held me, Api.BattleRequest request, boolean paid, long now) {
        int era = rules.era(me.village);
        if (era < content.rules.raid.era) {
            throw ApiException.conflict(VillageRules.ERA_REQUIRED);
        }
        if (!paid) {
            Map<String, Long> fee = Map.of("gold", (long) content.rules.searchCost.get(era - 1));
            towns.topUp(me, fee, request.crowns(), false, now);
            towns.pay(me, fee, "search", now);
        }
        long left = me.quiet ? 0 : me.shieldUntil - now; // whoever is told of no peace is not told of its end either
        endTreaty(me, request, now);
        me.village.broken = Math.min(content.rules.raid.brokenMost, me.village.broken + content.rules.raid.broken(left));
        towns.save(me);

        if (request.after() == 0) {
            matchmaker.begin(me.id);
        }
        Long target = matchmaker.findPlayer(me.id, me.rating, era, found -> towns.hold(found, me.id, scoutUntil(now), now)).orElse(null);
        if (target == null) {
            Content.BotDef bot = matchmaker.barbarian(era);
            RecordBuilder.Edge edge = alike(me.village);
            edge.raid = true;
            return store(me, request, BARBARIAN, bot.id, bot.name, null, null,
                    records.build(me.village, bot.layout, "", bot.loot, RANDOM.nextLong(), edge), now, content.rules.raid.scoutSeconds, bounty(me, content.rules.mostStars(), era));
        }
        return raidOn(me, request, target, "", now);
    }

    /** Until then a town that is scouted belongs to whoever has found it. */
    private long scoutUntil(long now) {
        return now + content.rules.raid.scoutSeconds * 1000L + START_SLACK_MS;
    }

    /** A search for an opponent, which costs a fee. */
    private static boolean search(Api.BattleRequest q) {
        return q.warPlace() <= 0 && q.revenge() <= 0 && q.challenge() <= 0 && !q.strike() && (q.mission() == null || q.mission().isEmpty());
    }

    /**
     * Whoever looks for another opponent leaves the last one alone: somebody else can find that town now, and its owner can go in. What a search has found stays written down until the next
     * search all the same: if its answer was lost and the player has looked at a mission meanwhile, the repeat still brings it, and no second fee is due.
     */
    private void lookElsewhere(long account, boolean search, long now) {
        for (long town : dropOffers(db, account, search, now - START_SLACK_MS)) {
            towns.release(town, account);
        }
    }

    /**
     * Deletes the offers of whoever has their town locked, and says which towns still waited for one of them. They are looked up first and deleted by their numbers, for the same reason as in
     * {@link #tidy}: a DELETE that goes along the index of the states holds the offers of everybody else. Without {@code paid} those stay that have cost a fee; their towns are free all the same.
     */
    static List<Long> dropOffers(JdbcClient db, long account, boolean paid, long since) {
        List<Long> ids = new ArrayList<>(), towns = new ArrayList<>();
        db.sql("SELECT id, defender_id, deadline, " + PAID + " FROM battle WHERE attacker_id = ? AND state = 'offered'").param(account).query(r -> {
            if (paid || !r.getBoolean(4)) {
                ids.add(r.getLong(1));
            }
            long town = r.getLong(2);
            if (town != 0 && r.getLong(3) > since) {
                towns.add(town);
            }
        });
        if (!ids.isEmpty()) {
            db.sql("DELETE /*+ INDEX(battle PRIMARY) */ FROM battle WHERE id IN (:ids)").param("ids", ids).update();
        }
        return towns;
    }

    /** Barbarians keep pace with whoever finds them. What their drone does is up to them. */
    private RecordBuilder.Edge alike(Village v) {
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(rules.growth.shieldOf(v, false));
        edge.shield.watch = List.of();
        return edge;
    }

    private Api.Offer raidOn(Towns.Held me, Api.BattleRequest request, long target, String source, long now) {
        Towns.Held other = towns.peek(target);
        RecordBuilder.Edge edge = defended(other.village);
        edge.raid = true;
        BattleRecord record = records.build(me.village, RecordBuilder.layoutOf(other.village), other.village.nation,
                raids.booty(other.village, rules.era(me.village), now, new SplittableRandom(RANDOM.nextLong())), RANDOM.nextLong(), edge);
        Matchmaker.Stake medals = Matchmaker.stake(me.rating, other.rating, content.rules.startRating);
        Api.Offer o = store(me, request, RAID, source, other.name, target, null, record, now, content.rules.raid.scoutSeconds, bounty(me, content.rules.mostStars(), rules.era(other.village)));
        db.sql("UPDATE battle SET medals_won = ?, medals_lost = ? WHERE id = ?").params(medals.won(), medals.lost(), o.battleId()).update();
        return new Api.Offer(o.battleId(), o.kind(), o.opponent(), o.expiresAt(), o.record(), o.bonus(), medals.won(), medals.lost(), null, null);
    }

    /** What stands behind a town at home: everything it has grown into, its leaders, and donated troops. */
    private RecordBuilder.Edge defended(Village v) {
        RecordBuilder.Edge edge = new RecordBuilder.Edge().with(rules.growth.shieldOf(v, false));
        edge.hosts = records.homeHosts(v);
        edge.led = rules.led(v);
        edge.land = new ArrayList<>(v.land);
        return edge;
    }

    private Map<String, Long> bounty(Towns.Held me, int stars, int theirs) {
        return bounty(me, stars, theirs, false);
    }

    /** For a battle won with so many stars against a town of this age: what the victory itself brings, and the league, which has no part in a war. What makes one of them more is not for the other. */
    private Map<String, Long> bounty(Towns.Held me, int stars, int theirs, boolean war) {
        int era = rules.era(me.village);
        int more = 100 + grown(me, "domination", war);
        Map<String, Long> bounty = new TreeMap<>();
        for (String r : content.eras.get(era - 1).bounty.keySet()) {
            long league = stars == 0 || war ? 0 : content.league(me.rating).bonus.getOrDefault(r, 0L);
            bounty.put(r, VillageRules.portion(content.rules.raid.bounty(r, stars, era, theirs), more + grown(me, "domination:" + r, war))
                    + VillageRules.portion(league, 100 + grown(me, "bounty:" + r, war)));
        }
        return bounty;
    }

    private int grown(Towns.Held me, String kind, boolean war) {
        return rules.growth.sum(me.village, kind, war);
    }

    /** Every raid suffered may be answered once, without a search, a fee, and whatever the rating; a Revenge may not. A shield protects from it as well. The own treaty ends only when that is clear. */
    private Api.Offer offerRevenge(Towns.Held me, Api.BattleRequest request, long now) {
        String source = "revenge:" + request.revenge();
        Long target = db.sql("SELECT attacker_id FROM battle WHERE id = ? AND defender_id = ? AND kind = 'raid' AND source = '' AND state = 'settled'")
                .params(request.revenge(), me.id).query(Long.class).optional().orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        if (is("attacker_id = ? AND source = ? AND state IN ('active', 'settled')", me.id, source)) {
            throw ApiException.conflict("ALREADY_DONE");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM alliance_member m JOIN alliance_member o ON o.alliance_id = m.alliance_id WHERE m.account_id = ? AND o.account_id = ?)")
                .params(me.id, target).query(Boolean.class).single()) { // they have become allies since
            throw ApiException.conflict("NOTHING_THERE");
        }
        check(matchmaker.gate(target));
        if (!towns.hold(target, me.id, scoutUntil(now), now)) {
            throw ApiException.conflict("TARGET_ATTACKED");
        }
        if (me.shieldUntil > now) {
            endTreaty(me, request, now);
            towns.save(me);
        }
        return raidOn(me, request, target, source, now);
    }

    /** Against the town, or the War Base, of somebody in the same alliance: no loot, no rating, and everybody comes home. */
    private Api.Offer offerChallenge(Towns.Held me, Api.BattleRequest request, long now) {
        Neighbours.Challenge c = neighbours.challenge(me.id, request.challenge(), now);
        Village other = towns.peek(c.account()).village;
        RecordBuilder.Edge edge = defended(other);
        if (c.war()) {
            int level = towns.membership(me.id).level();
            edge = RecordBuilder.Edge.of(content, level, level).with(rules.growth.shieldOf(other, true));
            edge.raid = false;
            edge.hosts = records.hosts(other, level, List.of(), Map.of());
            edge.allies = records.coalitionTroops(me.village, "attack", level);
        }
        BattleRecord record = records.build(me.village, c.war() ? records.warLayoutOf(other) : RecordBuilder.layoutOf(other), other.nation, Map.of(), RANDOM.nextLong(), edge);
        return store(me, request, FRIENDLY, c.war() ? "war" : "home", c.name(), null, c.account(), record, now, content.rules.raid.scoutSeconds, Map.of());
    }

    /** Every Strike of a day has its own town, drawn from the day and the number: asking again does not bring another one. */
    private Api.Offer offerStrike(Towns.Held me, Api.BattleRequest request, long now) {
        check(rules.daily.strikeGate(me.village, now));
        int era = rules.era(me.village);
        long draw = (me.id * 1_000_003L + now / DAY_MS) * 31 + rules.daily.strikesToday(me.village, now);
        int lot = new SplittableRandom(draw).nextInt(Integer.MAX_VALUE);
        Content.BotDef bot = matchmaker.barbarian(era, lot);
        Map<String, Long> loot = new TreeMap<>();
        bot.loot.forEach((r, n) -> loot.put(r, n * content.daily.strikes.loot / 100));
        Long target = matchmaker.strikeTarget(me.id, era, lot).orElse(null);
        Towns.Held model = target == null ? null : towns.peek(target);
        List<Village.Boost> blessings = me.village.boosts; // they do nothing in a Strike, on either side, and are not used up
        BattleRecord record;
        try {
            me.village.boosts = List.of();
            if (model == null) {
                record = records.build(me.village, bot.layout, "", loot, RANDOM.nextLong(), alike(me.village));
            } else {
                model.village.boosts = List.of();
                RecordBuilder.Edge edge = defended(model.village);
                edge.hosts = records.homeHosts(model.village, true);
                record = records.build(me.village, records.copyOf(model.village), model.village.nation, loot, RANDOM.nextLong(), edge);
            }
        } finally {
            me.village.boosts = blessings;
        }
        return store(me, request, STRIKE, "", model == null ? bot.name : model.name, null, target, record, now, content.daily.strikes.seconds, Map.of());
    }

    private static void check(String gate) {
        if (!gate.equals(VillageRules.OK)) {
            throw ApiException.conflict(gate);
        }
    }

    /** No rating: a war has its own score, and what is carried off goes to the Command Post. */
    private Api.Offer offerWar(Towns.Held me, Api.BattleRequest request, long now) {
        Wars.Target t = wars.aim(me.id, me.village, request.warPlace(), now);
        BattleRecord record = records.build(me.village, t.layout(), t.nation(), raids.warBooty(t.layout(), t.era(), rules.era(me.village)), RANDOM.nextLong(), t.edge());
        Api.Offer o = store(me, request, WAR, "", t.name(), null, null, record, now, content.rules.raid.scoutSeconds,
                bounty(me, content.rules.mostStars(), t.era(), true));
        db.sql("UPDATE battle SET war_id = ?, war_side = ?, war_place = ?, war_target = ? WHERE id = ?")
                .params(t.war(), t.side(), t.place(), t.target(), o.battleId()).update();
        return o;
    }

    private Api.Offer store(Towns.Held me, Api.BattleRequest request, String kind, String source, String opponent,
                            Long defender, Long host, BattleRecord record, long now, int seconds, Map<String, Long> bonus) {
        long deadline = now + seconds * 1000L;
        long id = numbers.next(Numbers.BATTLE);
        db.sql("""
                INSERT INTO battle (id, attacker_id, defender_id, host_id, request_id, kind, source, opponent, state, deadline,
                  created_at, record, sim, steps, step_ms, orders) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'offered', ?, ?, ?, ?, ?, ?, '[]')""")
                .params(id, me.id, defender, host, request.requestId(), kind, source, opponent, deadline, now, json.keep(record), record.simVersion, record.maxTicks, record.tickMs)
                .update();
        return new Api.Offer(id, kind, opponent, deadline, scouted(record), bonus, 0, 0, null, null);
    }

    private Api.Offer offerOf(Towns.Held me, Row b) {
        if (b.outdated()) {
            throw ApiException.conflict("OFFER_LAPSED");
        }
        boolean pays = b.kind.equals(RAID) || b.kind.equals(BARBARIAN);
        int theirs = b.defender == null ? rules.era(me.village) : rules.era(towns.peek(b.defender).village);
        Map<String, Long> bonus = pays ? bounty(me, content.rules.mostStars(), theirs) : b.kind.equals(WAR)
                ? bounty(me, content.rules.mostStars(), wars.owner(b.war, b.warSide, b.warTarget).era(), true) : Map.of();
        return new Api.Offer(b.id, b.kind, b.opponent, b.deadline, scouted(recordOf(b)), bonus,
                b.medalsWon, b.medalsLost, null, null);
    }

    /** What scouts see: the buildings, their levels and the stores. Not the seed, not what lies hidden, not who waits inside or what the drone is up to. Changes the record it is given. */
    private static BattleRecord scouted(BattleRecord record) {
        record.seed = "0";
        record.structures.removeIf(s -> s.kind.equals("trap"));
        for (BattleRecord.StructureStat s : record.structures) {
            s.guards.clear();
            s.avengers.clear();
            s.waveStat = -1;
            s.waveCount = 0;
            s.firstStat = -1;
            s.firstCount = 0;
            s.guardPeriod = 0;
            s.guardRange = 0;
            s.endless = 0;
            s.guardMost = 0;
        }
        record.rescuers.clear();
        int own = 0; // the attacker's come first, whoever defends after them
        for (BattleRecord.ArmySlot slot : record.army) {
            own = Math.max(own, slot.stat + 1);
        }
        for (BattleRecord.TacticSlot slot : record.tactics) {
            own = Math.max(own, Math.max(slot.stat, slot.also) + 1);
            for (BattleRecord.CrewStat c : slot.crew) { // an army of several kinds may be the first to come
                own = Math.max(own, c.stat + 1);
            }
        }
        own = Math.max(own, record.raiders + 1);
        for (int i = 0; i < own; i++) { // and whoever comes out of somebody stands behind him
            BattleRecord.UnitStat s = record.unitStats.get(i);
            own = Math.max(own, Math.max(s.cargo, s.lets) + 1);
            own = s.extra == null ? own : Math.max(own, Math.max(s.extra.escort, Math.max(s.extra.starStat, s.extra.heir)) + 1);
        }
        record.drones.removeIf(d -> d.side != 0);
        record.unitStats.subList(own, record.unitStats.size()).clear();
        return record;
    }

    private BattleRecord recordOf(Row b) {
        return json.unpack(b.record, BattleRecord.class);
    }

    // ------------------------------------------------------------------ start and orders

    /** From here on the battle counts: the army has left, the other side is locked, a raid ends one's own shield. */
    public Api.Started start(long account, long battleId, boolean onlyChange) {
        Row b = together.execute(s -> begin(account, battleId));
        Api.Town town = towns.view(account);
        BattleRecord record = recordOf(b);
        if (!onlyChange) {
            return new Api.Started(town, record, null);
        }
        JsonNode whole = json.tree(record); // before it is made into what the offer has shown
        return new Api.Started(town, null, Change.between(json.tree(scouted(record)), whole));
    }

    private Row begin(long account, long battleId) {
        Row b = mine(account, battleId);
        if (b.state.equals("active") && !b.outdated()) {
            return b; // repeated request
        }
        long now = clock.millis();
        if (!b.state.equals("offered") || b.deadline + START_SLACK_MS < now || b.outdated()) {
            throw ApiException.conflict("OFFER_LAPSED");
        }
        BattleRecord record = recordOf(b);
        if (is("attacker_id = ? AND state = 'active'", account)) {
            throw ApiException.conflict("BATTLE_RUNNING");
        }
        if (b.defender != null && !towns.here(b.defender)) { // it has moved to another unit meanwhile
            throw ApiException.conflict("TARGET_GONE");
        }
        Towns.Held[] both = lockBoth(b);
        Towns.Held me = both[0];
        Towns.Held other = both[1];
        if (is("attacker_id = ? AND state = 'active'", account)) { // once more under the lock: there can be a second offer, and both may be begun at the same moment
            throw ApiException.conflict("BATTLE_RUNNING");
        }
        long deadline = now + record.maxTicks * (long) record.tickMs + content.rules.battleGraceSeconds * 1000L;
        if (other != null) {
            if (other.shieldUntil > now || other.raidedUntil > now && other.heldBy != account) {
                throw ApiException.conflict("TARGET_GONE");
            }
            other.raidedUntil = deadline;
            other.heldBy = account;
            other.scouted = false;
            towns.saveTheirs(other);
        }
        rules.settle(me.village, now);
        if (b.kind.equals(STRIKE)) {
            check(rules.daily.strikeGate(me.village, now));
            rules.daily.strike(me.village, now);
        } else if (!b.kind.equals(FRIENDLY)) {
            leave(me.village, record, deadline);
        }
        if (b.kind.equals(WAR)) {
            wars.begin(account, b.war, b.warSide, b.warTarget, now, deadline);
        } else if (b.kind.equals(RAID) || b.kind.equals(BARBARIAN)) {
            me.shieldUntil = Math.min(me.shieldUntil, now);
            me.quiet = false;
        }
        towns.save(me);
        db.sql("UPDATE battle SET state = 'active', started_at = ?, deadline = ? WHERE id = ?")
                .params(now, deadline, b.id).update();
        watch.active(account);
        return b;
    }

    /** The army of this record leaves the town. */
    private void leave(Village v, BattleRecord record, long deadline) {
        for (BattleRecord.ArmySlot slot : record.army) {
            BattleRecord.UnitStat stat = record.unitStats.get(slot.stat);
            if (content.unit(stat.type).commander) { // ready again as soon as the battle is over
                continue;
            }
            if (slot.guest) {
                if (content.unit(stat.type).trainable) { // troops of coalitions come for the war and belong to nobody's town
                    takeGuests(v, stat.type, stat.level, slot.nation, slot.count);
                }
            } else if (content.unit(stat.type).general) {
                Village.General c = v.generals.get(stat.type);
                if (c == null || c.restUntil > 0 || !rules.growth.trained(v, stat.type)) {
                    throw ApiException.conflict("ARMY_CHANGED");
                }
                c.restUntil = deadline;
                c.trained = false;
            } else {
                take(v, stat.type, slot.count);
            }
        }
        if (record.drones.stream().anyMatch(d -> d.side == 0)) {
            if (!v.fuelled) {
                throw ApiException.conflict("ARMY_CHANGED");
            }
            v.fuelled = false;
        }
        for (BattleRecord.TacticSlot slot : record.tactics) {
            if (stocked(slot.type)) {
                take(v, slot.type, slot.count);
            }
        }
    }

    /** Whether somebody has to train this tactic. The rockets of a Missile Silo and what wonders lend are there again for every battle. */
    private boolean stocked(String tactic) {
        return !content.tactic(tactic).facility.equals(Command.SILO) && !content.lent(tactic);
    }

    /** What is left of it comes home. */
    private void comeHome(Village v, BattleRecord record, BattleResult result, long now) {
        v.lost.clear();
        for (int i = 0; i < record.army.size(); i++) {
            BattleRecord.UnitStat stat = record.unitStats.get(record.army.get(i).stat);
            if (content.unit(stat.type) == null) { // they left before this kind of troops was given up
                OldNames.worth(stat.type, result.returning[i]).forEach((r, n) -> v.resources.merge(r, n, Long::sum));
                continue;
            }
            if (content.unit(stat.type).commander) {
                continue;
            }
            if (content.unit(stat.type).general) { // a general always comes back. Whoever was not called has no wounds; for all others it only counts what is left of them if every defense fell
                int left = result.returning[i] > 0 || result.defencesDown ? result.leaders[i] : 0;
                raids.wound(v, stat.type, left, raids.restAfterAttack(stat.type), now);
                if (left == 100 && v.generals.containsKey(stat.type)) { // not called, or not a scratch
                    v.generals.get(stat.type).trained = true;
                }
            } else if (!record.army.get(i).guest) {
                giveBack(v, stat.type, result.returning[i]);
                lose(v, stat.type, record.army.get(i).count - result.returning[i]);
            } else if (result.returning[i] > 0 && content.unit(stat.type).trainable) {
                Alliances.host(v.guests, stat.type, stat.level, result.returning[i], record.army.get(i).from, record.army.get(i).nation);
            }
        }
        if (result.flown) {
            record.drones.stream().filter(d -> d.side == 0).forEach(d -> rules.command.discharge(v, d.directives.stream().map(o -> Command.told(o.type, o.level)).toList()));
        }
        v.fuelled = v.fuelled || !result.flown && record.drones.stream().anyMatch(d -> d.side == 0);
        for (int i = 0; i < record.tactics.size(); i++) {
            if (stocked(record.tactics.get(i).type)) {
                giveBack(v, record.tactics.get(i).type, result.tacticsLeft[i]);
                lose(v, record.tactics.get(i).type, record.tactics.get(i).count - result.tacticsLeft[i]);
            }
        }
    }

    /** The town remembers whom it could train again. */
    private void lose(Village v, String item, int count) {
        if (count > 0 && rules.trainPrice(v, item) != null) {
            v.lost.merge(item, count, Integer::sum);
        }
    }

    private static void takeGuests(Village v, String unit, int level, String nation, int count) {
        for (Village.Guest g : v.guests) {
            if (g.unit.equals(unit) && g.level == level && g.nation.equals(nation) && g.count == count) {
                v.guests.remove(g);
                return;
            }
        }
        // meanwhile an ally has sent more of them: those stay at home
        if (v.guests.stream().filter(g -> g.unit.equals(unit) && g.level == level && g.nation.equals(nation)).mapToInt(g -> g.count).sum() < count) {
            throw ApiException.conflict("ARMY_CHANGED");
        }
        int left = count;
        for (Village.Guest g : List.copyOf(v.guests)) {
            if (g.unit.equals(unit) && g.level == level && g.nation.equals(nation) && left > 0) {
                int gone = Math.min(left, g.count);
                left -= gone;
                g.count -= gone;
                if (g.count == 0) {
                    v.guests.remove(g);
                }
            }
        }
    }

    private static void take(Village v, String item, int count) {
        int left = v.inStock(item) - count;
        if (left < 0) {
            throw ApiException.conflict("ARMY_CHANGED");
        }
        if (left == 0) {
            v.stock.remove(item);
        } else {
            v.stock.put(item, left);
        }
    }

    /** Orders are handed in while the battle runs, so a lost device loses at most the last few seconds. */
    public Api.OrdersTaken orders(long account, String token, long battleId, Api.OrderBatch batch) {
        for (int i = 0; i < TRIES; i++) { // nobody is locked: they are written only if nothing has come in between
            Row b = row(false, "id = ? AND attacker_id = ? AND EXISTS (SELECT 1 FROM session s JOIN account a ON a.id = s.account_id"
                    + " WHERE s.account_id = attacker_id AND s.token_hash = ? AND a.closed_until <= ?)", false, battleId, account, Accounts.hash(token), clock.millis());
            if (b == null) {
                return null;
            }
            if (!b.state.equals("active") || b.outdated() || b.deadline < clock.millis()) { // its time is up, whether it has been counted yet or not
                throw ApiException.conflict("BATTLE_OVER");
            }
            Known all = append(b, batch);
            if (all != null) {
                return new Api.OrdersTaken(all.orders.size());
            }
        }
        throw new PessimisticLockingFailureException("orders of battle " + battleId);
    }

    /** All orders of a battle so far, and by how much they have come after their steps at most. */
    private record Known(List<Order> orders, long behind) {}

    /** The orders of a battle with those of this batch that are new, if they could have been given at all. */
    private static List<Order> joined(Row b, List<Order> known, Api.OrderBatch batch) {
        List<Order> fresh = batch.all();
        if (fresh == null || batch.from() < 0) {
            throw ApiException.badRequest();
        }
        if (batch.from() > known.size()) {
            throw ApiException.conflict("ORDER_GAP");
        }
        List<Order> all = new ArrayList<>(known);
        for (Order o : fresh.subList(Math.min(known.size() - batch.from(), fresh.size()), fresh.size())) {
            int previous = all.isEmpty() ? 0 : all.get(all.size() - 1).tick;
            if (o == null || o.kind == null || o.tick < previous || o.tick > b.steps || all.size() >= MAX_ORDERS) {
                throw ApiException.badRequest();
            }
            all.add(o);
        }
        return all;
    }

    /** Null if others were written since this row was read. They are only ever added at the end: with the same length they are the same. */
    private Known append(Row b, Api.OrderBatch batch) {
        List<Order> before = json.read(b.orders, ORDERS);
        List<Order> known = joined(b, before, batch);
        long since = clock.millis() - b.startedAt;
        long latest = settings.paceCheck() ? (since + PACE_SLACK_MS) / b.stepMs : b.steps;
        long behind = b.behind;
        for (Order o : known.subList(before.size(), known.size())) {
            if (o.tick > latest) {
                watch.note(b.attacker, Watch.FUTURE, "battle " + b.id + ", step " + o.tick + " instead of " + latest + " at most");
                throw ApiException.conflict("TOO_FAST");
            }
            behind = behind(b, behind, since - o.tick * (long) b.stepMs);
        }
        if (known.size() > before.size()) {
            String text = json.write(known);
            if (db.sql("UPDATE battle SET orders = ?, behind = ? WHERE id = ? AND state = 'active' AND LENGTH(orders) = ?")
                    .params(text, behind, b.id, b.orders.getBytes(StandardCharsets.UTF_8).length).update() == 0) {
                return null;
            }
        }
        return new Known(known, behind);
    }

    /**
     * A phone that was put aside for a while falls behind the battle's clock and stays behind. If what comes next is closer to it again, what came before it had been held
     * back, or had no connection. It is noted once each time.
     */
    private long behind(Row b, long most, long now) {
        now = Math.max(0, now);
        if (most - now <= HELD_MS) {
            return Math.max(most, now);
        }
        watch.note(b.attacker, Watch.HELD, "battle " + b.id + ", orders " + (most - now) / 1000 + " seconds late");
        return now;
    }

    // ------------------------------------------------------------------ settlement

    /** A battle computed before anything is locked, with so many orders. */
    private record Fought(BattleRecord record, Battle battle, int orders) {}

    /**
     * Settles once; a repeat returns the first outcome. The battle is computed first, while nobody waits for anything: that takes longer than all the rest. Orders
     * are only ever added at the end, so it is the same battle if there are as many of them when it is settled.
     */
    public Api.Settled finish(long account, long battleId, Api.OrderBatch last) {
        Row ahead = one("id = ? AND attacker_id = ?", false, battleId, account);
        Fought fought = null;
        if (ahead != null && ahead.state.equals("active") && !ahead.outdated()) {
            List<Order> all = json.read(ahead.orders, ORDERS);
            all = last == null || last.empty() ? all : joined(ahead, all, last);
            BattleRecord record = recordOf(ahead);
            fought = new Fought(record, Battle.fought(record, all), all.size());
        }
        Fought known = fought;
        Row b = together.execute(s -> finished(account, battleId, last, known));
        if (b.state.equals(WITHDRAWN)) {
            return new Api.Settled(b.id, null, towns.view(account));
        }
        if (!b.state.equals("settled")) {
            throw ApiException.conflict("BATTLE_OVER");
        }
        return new Api.Settled(b.id, json.read(b.outcome, Api.Outcome.class), towns.view(account));
    }

    private Row finished(long account, long battleId, Api.OrderBatch last, Fought ahead) {
        Row b = ahead == null ? mine(account, battleId) : row(false, "id = ? AND attacker_id = ?", true, battleId, account); // its record is here already
        if (!b.state.equals("active")) {
            return b;
        }
        if (b.outdated()) {
            throw ApiException.conflict("BATTLE_OVER"); // called off as soon as its time is up
        }
        Known all = last == null || last.empty() ? new Known(json.read(b.orders, ORDERS), b.behind) : append(b, last);
        settle(b, all, last == null ? null : last.hash(), ahead);
        return row(false, "id = ? AND attacker_id = ?", false, battleId, account);
    }

    /** A battle nobody finished is settled from the orders that arrived, or called off if it is from before the rules of battle changed. One per transaction. */
    @Transactional
    public boolean settleOneAbandoned() {
        long now = clock.millis();
        if (now - began < BACK_MS) {
            return false;
        }
        Long id = db.sql("SELECT id FROM battle WHERE state = 'active' AND deadline < ? ORDER BY deadline LIMIT 1 FOR UPDATE SKIP LOCKED")
                .param(now).query(Long.class).optional().orElse(null);
        if (id == null) {
            return false;
        }
        Row b = one("id = ?", true, id);
        if (b.outdated()) {
            callOff(b, recordOf(b), "expired");
            LOG.info("battle {} of simulation version {} was called off", b.id, b.sim);
        } else {
            settle(b, new Known(json.read(b.orders, ORDERS), b.behind), null, null);
        }
        return true;
    }

    /** What the nation, laws, councilors and others add to the loot. It comes on top: it takes nothing more from whoever was attacked, or from a target of the campaign. */
    private void looted(Towns.Held me, Row b, Map<String, Long> carried, Map<String, Integer> looter, Map<String, Long> bonus, long now) {
        carried.forEach((r, n) -> {
            long more = rules.grant(me.village, r, n * looter.get(r) / 1000);
            if (more > 0) {
                bonus.put(r, more);
            }
        });
        rules.goods.collected(me.village, bonus);
        towns.book(me.id, b.id, "loot-bonus", bonus, 1, now);
    }

    /** The town belongs to nobody any more, unless somebody else has found it since the time of this battle ran out. */
    private static void free(Towns.Held town, Row b) {
        if (town.heldBy == b.attacker) {
            town.raidedUntil = 0;
            town.heldBy = 0;
        }
    }

    /** As if it had never begun: the army and its tactics are home, the other side is free, and a Strike or an attack in the war is given back. Only a shield that ended with it is gone. */
    private void callOff(Row b, BattleRecord record, String state) {
        long now = clock.millis();
        Towns.Held[] both = lockBoth(b);
        Towns.Held me = both[0];
        rules.settle(me.village, now);
        if (both[1] != null) {
            free(both[1], b);
            towns.saveTheirs(both[1]);
        }
        if (!b.kind.equals(STRIKE) && !b.kind.equals(FRIENDLY)) {
            BattleResult untouched = new BattleResult();
            untouched.returning = record.army.stream().mapToInt(slot -> slot.count).toArray();
            untouched.leaders = record.army.stream().mapToInt(slot -> 100).toArray();
            untouched.tacticsLeft = record.tactics.stream().mapToInt(slot -> slot.count).toArray();
            Map<String, Integer> lost = new TreeMap<>(me.village.lost);
            comeHome(me.village, record, untouched, now);
            me.village.lost.putAll(lost); // nobody fell here, so the town still remembers those of the battle before
        } else if (b.kind.equals(STRIKE) && me.village.strikeDay == b.startedAt / DAY_MS && me.village.strikesUsed > 0) {
            me.village.strikesUsed--;
        }
        towns.save(me);
        if (b.kind.equals(WAR)) {
            wars.takeBack(b.war, b.warSide, b.warPlace, b.warTarget, b.deadline);
        }
        db.sql("UPDATE battle SET state = ?, settled_at = ? WHERE id = ?").params(state, now, b.id).update();
    }

    /**
     * Offers nobody has taken. They are looked up first and deleted by their numbers: a DELETE that goes along the index of the deadlines holds the next offer too, which
     * is still good, and stands in the way of whoever begins that battle just now. True if there are more.
     */
    boolean tidy() {
        List<Long> old = db.sql("SELECT id FROM battle WHERE state = 'offered' AND deadline < ? ORDER BY deadline LIMIT 1000").param(clock.millis() - 600_000).query(Long.class).list();
        if (!old.isEmpty()) {
            db.sql("DELETE /*+ INDEX(battle PRIMARY) */ FROM battle WHERE id IN (:ids) AND state = 'offered'").param("ids", old).update();
        }
        return old.size() == 1000;
    }

    /**
     * Battles that have been over for so long leave, with their replays, and with what alliances have about these on their boards. They are by far the most of what the
     * database holds. Looked up first as well: in one step, two servers that clean at once would each hold what the other one needs. True if there are more.
     */
    boolean tidyOld() {
        List<Long> old = db.sql("SELECT id FROM battle WHERE settled_at < ? ORDER BY settled_at LIMIT 500").param(clock.millis() - settings.keepDays() * DAY_MS).query(Long.class).list();
        if (!old.isEmpty()) {
            db.sql("DELETE b, n FROM battle b LEFT JOIN alliance_news n ON n.battle_id = b.id WHERE b.id IN (:ids)").param("ids", old).update();
        }
        return old.size() == 500;
    }

    /** Bookings of so long ago. They are numbered in the order of time, so the first ones tell. True if there are more. */
    boolean tidyBooks() {
        long before = clock.millis() - settings.keepDays() * DAY_MS;
        List<Long> first = db.sql("SELECT IF(at < ?, id, 0) FROM ledger ORDER BY id LIMIT 5000").param(before).query(Long.class).list();
        long last = first.stream().mapToLong(id -> id).max().orElse(0);
        return last > 0 && db.sql("DELETE FROM ledger WHERE id <= ? AND at < ?").params(last, before).update() == 5000;
    }

    /** Answers no device can still be waiting for. True if there are more. */
    boolean tidyAnswers() {
        return db.sql("DELETE FROM action_log WHERE at < ? LIMIT 5000").param(clock.millis() - 14 * DAY_MS).update() == 5000;
    }

    private void settle(Row b, Known all, String clientHash, Fought ahead) {
        long now = clock.millis();
        BattleRecord record = ahead != null ? ahead.record : recordOf(b);
        Battle battle = ahead != null && ahead.orders == all.orders.size() ? ahead.battle : Battle.fought(record, all.orders);
        BattleResult result = battle.result();
        Boolean agreed = clientHash == null ? null : clientHash.equals(result.hash);
        if (Boolean.FALSE.equals(agreed)) {
            LOG.warn("battle {}: device reached {}, server {}; the server's result counts", b.id, clientHash.substring(0, Math.min(16, clientHash.length())), result.hash);
            watch.note(b.attacker, Watch.DIFFERS, "battle " + b.id);
        }
        if (battle.refused() > 0) {
            watch.note(b.attacker, Watch.FORBIDDEN, "battle " + b.id + ", " + battle.refused() + " orders");
        }
        if (battle.untouched() && !b.kind.equals(WAR) && !b.kind.equals(STRIKE)) { // an attack in the war and a Strike count once they have begun
            callOff(b, record, WITHDRAWN);
            return;
        }
        long longer = clientHash == null ? 0 : now - b.startedAt - result.ticks * (long) record.tickMs; // without its device nobody knows when it was over
        if (longer > SLOW_MS) {
            watch.note(b.attacker, Watch.SLOW, "battle " + b.id + ", " + longer / 1000 + " seconds longer than its steps");
        }
        behind(b, all.behind, longer);
        Towns.Held[] both = lockBoth(b);
        Towns.Held me = both[0];
        Towns.Held other = both[1];
        rules.settle(me.village, now);

        TreeMap<String, Long> loot = new TreeMap<>();
        TreeMap<String, Long> stolen = new TreeMap<>();
        for (int k = 0; k < content.resources.size(); k++) {
            loot.put(content.resources.get(k).id, result.loot[k]);
        }
        Map<String, Long> league = b.kind.equals(RAID) || b.kind.equals(BARBARIAN) ? bounty(me, result.stars, rules.era(other == null ? me.village : other.village)) : Map.of(); // of the league one stands in before it changes
        Map<String, Long> award = new TreeMap<>();
        int change = 0;
        int theirs = 0;
        boolean goliath = other != null && result.stars > 0 && other.rating > me.rating;
        if (other != null) {
            rules.settle(other.village, now);
            loot = raids.take(other.village, battle, now);
            result.wares = 0;
            for (Map.Entry<String, Long> e : loot.entrySet()) {
                result.wares += content.common(e.getKey()) ? 0 : e.getValue();
            }
            for (int k = 0; k < content.resources.size(); k++) {
                result.loot[k] = loot.get(content.resources.get(k).id);
            }
            // what was offered counts, whatever has happened to either side since
            change = result.stars == 0 ? -b.medalsLost : Matchmaker.share(b.medalsWon, result.stars, content.rules.mostStars());
            theirs = result.stars == 0 ? Matchmaker.stake(me.rating, other.rating, 0).lost() : change;
            theirs = result.stars == 0 ? theirs : -Math.min(theirs, Math.max(0, other.rating - content.rules.startRating));
            change = Math.max(change, Math.min(0, content.rules.startRating - me.rating)); // somebody raided meanwhile may have less left than was offered
            me.rating += change;
            other.rating += theirs;
            free(other, b);
            me.placed = true;
            for (Towns.Held h : both) {
                h.village.most("medals", h.rating);
                h.village.most("league", h.placed ? content.league(h.rating).id : 0);
            }
            other.village.count("defensesWon", result.stars == 0 ? 1 : 0);
            me.village.count("goliaths", goliath ? 1 : 0);
            protect(other, result, now);
            raids.defended(other.village, battle, now);
            award = raids.award(other.village, battle, loot);
            stolen.putAll(loot);
            stolen.putAll(raids.plunder(other.village, battle, loot, now)); // of materials more is lost than anybody carries off
            raids.served(other.village, battle, now);
            towns.saveTheirs(other);
            towns.book(other.id, b.id, "raided", stolen, -1, now);
        } else if (b.kind.equals(STRIKE) && b.host != null && result.stars == 0 && !strikeAwarded(b.host, now)) {
            award.put(Goods.CROWNS, (long) content.daily.strikes.perfect);
        }
        Map<String, Long> carried = loot;
        long blessed = loot.entrySet().stream().filter(e -> content.common(e.getKey())).mapToLong(Map.Entry::getValue).sum() * rules.goods.tenths(me.village, "loot") / 1000; // before the blessing is used up
        boolean war = b.kind.equals(WAR);
        Map<String, Integer> looter = new TreeMap<>(); // in tenths
        loot.keySet().forEach(r -> looter.put(r, 10 * rules.bonus(me.village.nation, "loot") + rules.growth.tenths(me.village, "loot", war) + rules.growth.tenths(me.village, "loot:" + r, war)));
        Map<String, Long> banked = new TreeMap<>();
        if (!b.kind.equals(WAR)) { // that goes to the Command Post
            loot.forEach((r, n) -> banked.put(r, rules.grant(me.village, r, n)));
        }
        towns.book(me.id, b.id, "loot", banked, 1, now);
        if (b.kind.equals(FRIENDLY)) {
            me.village.count("friendlies", 1);
        } else {
            count(me.village, b.kind, record, battle, result, loot, banked);
        }
        if (!b.kind.equals(STRIKE) && !b.kind.equals(FRIENDLY)) {
            comeHome(me.village, record, result, now);
            if (!b.kind.equals(WAR)) { // blessings do not count there
                raids.attacked(me.village, battle, now);
            }
        }
        if (b.kind.equals(RAID) || b.kind.equals(BARBARIAN) || b.kind.equals(WAR)) {
            me.village.broken = 0;
        }
        Map<String, Long> firstClear = new TreeMap<>();
        Map<String, Long> bonus = new TreeMap<>();
        loot.forEach((r, n) -> { // the page of the battle tells of trade goods that had no room
            if (!content.common(r) && banked.getOrDefault(r, n) < n) {
                bonus.put(Goods.LOST + r, n - banked.get(r));
            }
        });
        Map<String, Long> warLoot = new TreeMap<>();
        if (b.kind.equals(MISSION)) {
            MissionDef m = content.mission(b.source);
            if (m != null) {
                firstClear.putAll(rules.missionDone(me.village, m, result.stars, loot));
                rules.gift(me.village, firstClear);
                towns.book(me.id, b.id, "first-clear", firstClear, 1, now);
            }
            looted(me, b, carried, looter, bonus, now);
            TreeMap<String, Long> goods = new TreeMap<>();
            rules.goods.wonMission(me.village, result.stars, goods);
            towns.book(me.id, b.id, "finds", goods, 1, now);
            bonus.putAll(goods);
        } else if (b.kind.equals(WAR)) {
            wars.book(b.war, b.warSide, b.warPlace, b.warTarget, b.deadline, me.name, result);
            warLoot.putAll(wars.keep(me.village, b.war, b.warSide, loot, looter));
            towns.book(me.id, b.id, "war-loot", warLoot, 1, now);
            bounty(me, result.stars, wars.owner(b.war, b.warSide, b.warTarget).era(), true).forEach((r, n) -> bonus.put(r, rules.grant(me.village, r, n)));
            towns.book(me.id, b.id, "war-bounty", bonus, 1, now);
            me.village.count("warStars", result.stars);
        } else if (b.kind.equals(STRIKE)) {
            rules.daily.struck(me.village, result.stars);
            long won = rules.daily.sapphires(rules.era(me.village), result.stars, result.percent, (int) (result.ticks * (long) record.tickMs / 1000));
            long sapphires = rules.grant(me.village, Growth.SAPPHIRES, won);
            if (sapphires > 0) {
                bonus.put(Growth.SAPPHIRES, sapphires);
                towns.book(me.id, b.id, "strike", bonus, 1, now);
            }
        } else if (!b.kind.equals(FRIENDLY) && result.stars > 0) {
            Api.Membership membership = towns.membership(me.id);
            int level = membership == null ? 0 : membership.level();
            league.forEach((r, n) -> bonus.put(r, rules.grant(me.village, r, n + carried.getOrDefault(r, 0L) * looter.getOrDefault(r, 0) / 1000)));
            rules.goods.collected(me.village, bonus); // what a victory brings on top counts like the loot
            me.village.count("blessed:loot", blessed);
            rules.daily.won(me.village, result.stars, me.rating, now);
            TreeMap<String, Long> goods = new TreeMap<>(); // whoever finds something with all stars finds at least as many as the alliance vouches for
            rules.goods.won(me.village, result.stars, other == null ? "" : other.village.nation, grown(me, "goods:battle", false),
                    result.stars == content.rules.mostStars() ? content.alliances.perk(level, "plunder") : 0, goods);
            goods.forEach((good, n) -> bonus.merge(good, n, Long::sum));
            towns.book(me.id, b.id, "league", bonus, 1, now);
        } else if (!b.kind.equals(FRIENDLY)) { // no victory, but what was carried off counts like any other loot
            looted(me, b, carried, looter, bonus, now);
        }
        if (result.stars > 0 && !b.kind.equals(MISSION) && !b.kind.equals(STRIKE) && !b.kind.equals(FRIENDLY)) { // raiders come home with something for the Museum
            int theirEra = b.kind.equals(WAR) ? wars.owner(b.war, b.warSide, b.warTarget).era() : rules.era(other == null ? me.village : other.village);
            long found = VillageRules.portion(rules.museum.won(result.stars, rules.era(me.village), theirEra), 100 + grown(me, "won:fragments", war));
            long fragments = rules.grant(me.village, Museum.FRAGMENTS, found);
            if (fragments > 0) {
                bonus.put(Museum.FRAGMENTS, fragments);
                towns.book(me.id, b.id, "finds", Map.of(Museum.FRAGMENTS, fragments), 1, now);
            }
        }
        me.placed |= b.kind.equals(BARBARIAN); // nobody was there to be found, but it was a search for another player
        rules.daily.settle(me.village, now);
        if (!b.kind.equals(FRIENDLY)) {
            me.village.victorious = result.stars > 0;
        }
        towns.save(me);

        Seasons.Booked triumph = Seasons.NOTHING;
        int goals = 0;
        int era = rules.era(me.village);
        Wars.Owner rival = war ? wars.owner(b.war, b.warSide, b.warTarget) : other == null ? null : new Wars.Owner(other.id, other.name, rules.era(other.village));
        if (rival != null && rival.account() != null) { // only battles against real players count
            goals = live.fought(me.id, era, b.kind, battle, result.stars, loot.getOrDefault("food", 0L) + loot.getOrDefault("gold", 0L), now);
            triumph = seasons.fought(me.id, era, rival.account(), rival.era(), result.stars, war, now);
        } else if (b.kind.equals(STRIKE)) {
            goals = live.fought(me.id, era, b.kind, battle, result.stars, 0, now);
        }
        Api.Outcome outcome = new Api.Outcome(result, banked, firstClear, change, theirs, bonus, warLoot, triumph.attacker(), goals, other == null ? null : stolen, triumph.defender());
        db.sql("""
                UPDATE battle SET state = 'settled', settled_at = ?, outcome = ?, stars = ?, percent = ?, steps = ?, client_agreed = ?, award = ?, orders = ?
                WHERE id = ?""") // from now on the steps are those it took
                .params(now, json.write(outcome), result.stars, result.percent, result.ticks, agreed, award.isEmpty() ? null : json.write(award), Packed.keepList(json.write(all.orders)), b.id).update();
        if (b.host != null && (b.kind.equals(FRIENDLY) || !award.isEmpty())) {
            towns.tell(b.host);
        }
        if (change != 0 || theirs != 0) {
            Alliances.note(db, Stream.of(me.alliance, other.alliance).filter(Objects::nonNull).distinct().sorted().toList());
        }
    }

    /** Peace after an attack is never shortened. If the attack was too weak for one the town is told of, there may be one it is not. */
    private void protect(Towns.Held other, BattleResult result, long now) {
        int longer = 100 + rules.bonus(other.village.nation, "shield");
        long peace = now + raids.peaceMs(other.village, result) * longer / 100;
        if (peace > now && (other.quiet || peace > other.shieldUntil)) {
            other.shieldUntil = Math.max(peace, other.shieldUntil);
            other.quiet = false;
        } else if (other.shieldUntil <= now && raids.quietMs(result) > 0) {
            other.shieldUntil = now + raids.quietMs(result);
            other.quiet = true;
        }
    }

    /** Whether the owner of the town that was copied hears of the battle: of every Friendly Challenge, but only of a Strike that there is something for. */
    private boolean told(Row b) {
        return b.kind.equals(FRIENDLY) || db.sql("SELECT award IS NOT NULL FROM battle WHERE id = ?").param(b.id).query(Boolean.class).single();
    }

    /** A town gets Crowns for one Strike a day at most that has won nothing in it. */
    private boolean strikeAwarded(long host, long now) {
        return db.sql("SELECT COUNT(*) FROM battle WHERE host_id = ? AND state = 'settled' AND settled_at > ? AND award IS NOT NULL")
                .params(host, now - DAY_MS).query(Integer.class).single() > 0;
    }

    /** What quests and daily goals look at. Barbarian towns and Strikes stand for other players here, the campaign does not; but its loot counts like any other. */
    private void count(Village v, String kind, BattleRecord record, Battle battle, BattleResult result, Map<String, Long> loot, Map<String, Long> banked) {
        Map<String, Integer> fallen = battle.fallen();
        int buildings = 0;
        for (Map.Entry<String, Integer> e : fallen.entrySet()) {
            buildings += e.getKey().startsWith("kind:") && !e.getKey().equals("kind:wall") && !e.getKey().equals("kind:trap") ? e.getValue() : 0;
        }
        v.count("razed", buildings);
        int home = 0;
        for (int i = 0; i < record.army.size(); i++) {
            Content.UnitDef u = content.unit(record.unitStats.get(record.army.get(i).stat).type);
            home += u.general || u.commander ? 0 : battle.survivors(i, result);
        }
        v.count("survivors", home);
        rules.goods.collected(v, banked);
        if (kind.equals(MISSION)) {
            return;
        }
        v.count("defenders", fallen.getOrDefault("guards", 0));
        v.count("bunkersRazed", fallen.getOrDefault("bunker", 0));
        v.count("silosRazed", fallen.getOrDefault("missilesilo", 0));
        v.count("felled", result.coreFelled ? 1 : 0);
        if (kind.equals(WAR)) { // a victory is a victory, and everything else has a count of its own
            v.count("raidsWon", result.stars > 0 ? 1 : 0);
        } else {
            loot.forEach((r, n) -> v.count("looted:" + r, n));
            v.count("fought", 1);
            v.count("raidStars", result.stars);
            v.count("raidsWon", result.stars > 0 ? 1 : 0);
            if (result.stars > 0) {
                v.count("streak", 1);
                v.most("bestStreak", v.stats.get("streak"));
            } else {
                v.stats.remove("streak");
            }
        }
    }

    private static void giveBack(Village v, String item, int count) {
        if (count > 0) {
            v.stock.merge(item, count, Integer::sum);
        }
    }

    /** {attacker, defender or null}, locked by rising id so that two raids can never wait for each other. */
    private Towns.Held[] lockBoth(Row b) {
        if (b.defender == null) {
            return new Towns.Held[] {towns.lock(b.attacker), null};
        }
        if (b.attacker < b.defender) {
            Towns.Held me = towns.lock(b.attacker);
            return new Towns.Held[] {me, towns.lock(b.defender)};
        }
        Towns.Held other = towns.lock(b.defender);
        return new Towns.Held[] {towns.lock(b.attacker), other};
    }

    // ------------------------------------------------------------------ looking back

    @Transactional
    public List<Api.LogEntry> log(long account) {
        // the last thirty of each side, without the campaign; a Strike in a copy of one's town is told of only if there is something for it
        List<Api.LogEntry> entries = db.sql("""
                SELECT b.id, b.kind, b.attacker_id, b.opponent, a.name, b.stars, b.percent, b.settled_at, b.outcome, b.seen,
                  b.kind = 'raid' AND b.source = '' AND b.defender_id = ? AND NOT EXISTS (SELECT 1 FROM battle r WHERE r.attacker_id = ?
                    AND r.source = CONCAT('revenge:', b.id) AND r.state IN ('active', 'settled'))
                    AND NOT EXISTS (SELECT 1 FROM alliance_member m JOIN alliance_member o ON o.alliance_id = m.alliance_id
                      WHERE m.account_id = b.defender_id AND o.account_id = b.attacker_id), b.award, b.award_taken, COALESCE(b.defender_id, b.host_id, 0)
                FROM ((SELECT id FROM battle WHERE attacker_id = ? AND state = 'settled' AND kind <> 'mission' ORDER BY settled_at DESC, id DESC LIMIT 30)
                  UNION (SELECT id FROM battle WHERE defender_id = ? AND state = 'settled' ORDER BY settled_at DESC, id DESC LIMIT 30)
                  UNION (SELECT id FROM battle WHERE host_id = ? AND state = 'settled' AND (kind = 'friendly' OR award IS NOT NULL) ORDER BY settled_at DESC, id DESC LIMIT 30)) mine
                JOIN battle b ON b.id = mine.id JOIN account a ON a.id = b.attacker_id
                ORDER BY b.settled_at DESC, b.id DESC""")
                .params(account, account, account, account, account).query((r, n) -> {
                    boolean attacking = r.getLong(3) == account;
                    Api.Outcome o = json.read(r.getString(9), Api.Outcome.class);
                    Map<String, Long> loot = new TreeMap<>();
                    for (int k = 0; k < content.resources.size(); k++) {
                        loot.put(content.resources.get(k).id, o.result().loot[k]);
                    }
                    if (o.stolen() != null) {
                        loot.putAll(o.stolen());
                    }
                    if (attacking) { // of materials more is lost than anybody carries off
                        loot.replaceAll((what, much) -> content.material(what) == null ? much : o.banked().getOrDefault(what, 0L));
                    }
                    if (r.getString(2).equals(STRIKE)) {
                        if (attacking) {
                            loot.putAll(o.bonus()); // its Sapphires
                        } else {
                            loot.clear(); // only a copy of the town was attacked
                        }
                    }
                    String award = attacking ? null : r.getString(12);
                    return new Api.LogEntry(r.getLong(1), r.getString(2), attacking, r.getString(attacking ? 4 : 5), attacking ? r.getLong(14) : r.getLong(3),
                            r.getInt(6), r.getInt(7), r.getLong(8), loot, attacking ? o.ratingChange() : o.defenderRatingChange(), !attacking && !r.getBoolean(10),
                            r.getBoolean(11), award == null ? null : json.read(award, AMOUNTS), r.getBoolean(13), o.result().quick, o.result().coreFelled,
                            attacking ? o.triumph() : o.defenderTriumph());
                }).list();
        db.sql("UPDATE battle SET seen = TRUE WHERE defender_id = ? AND state = 'settled' AND seen = FALSE").param(account).update();
        db.sql("UPDATE battle SET seen = TRUE WHERE host_id = ? AND state = 'settled' AND seen = FALSE").param(account).update();
        return entries;
    }

    /** The defender takes what there is for having held out. */
    @Transactional
    public Api.Town award(long account, long battleId) {
        record Award(String what, boolean taken) {}
        Award a = db.sql("SELECT award, award_taken FROM battle WHERE id = ? AND state = 'settled' AND ? IN (defender_id, host_id) AND award IS NOT NULL FOR UPDATE")
                .params(battleId, account).query((r, n) -> new Award(r.getString(1), r.getBoolean(2))).optional()
                .orElseThrow(() -> ApiException.conflict("NOTHING_THERE"));
        if (!a.taken) {
            long now = clock.millis();
            Map<String, Long> what = json.read(a.what, AMOUNTS);
            Towns.Held me = towns.lock(account);
            rules.settle(me.village, now);
            me.village.cargo.clear();
            rules.goods.bring(me.village, what, me.village.cargo);
            towns.save(me);
            towns.book(account, battleId, "defence", me.village.cargo, 1, now);
            db.sql("UPDATE battle SET award_taken = TRUE WHERE id = ?").param(battleId).update();
        }
        return towns.view(account);
    }

    public Api.Replay replay(long account, long battleId) {
        Row b = one("id = ? AND state = 'settled'", false, battleId);
        boolean defended = b != null && (Long.valueOf(account).equals(b.defender) || Long.valueOf(account).equals(b.host) && told(b));
        if (b == null || (b.attacker != account && !defended && !(b.war > 0 && wars.mayWatch(account, b.war)) && !neighbours.shared(account, battleId))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
        }
        if (b.outdated()) { // exact or refused, never approximate
            throw new ApiException(HttpStatus.GONE, "REPLAY_TOO_OLD");
        }
        String attacker = db.sql("SELECT name FROM account WHERE id = ?").param(b.attacker).query(String.class).optional().orElse(b.source); // barbarians in a war have no account
        return new Api.Replay(b.id, b.kind, attacker, b.opponent, recordOf(b), json.read(b.orders, ORDERS), json.read(b.outcome, Api.Outcome.class),
                defended || (b.war > 0 && wars.defends(account, b.war, 1 - b.warSide)));
    }

    private Row mine(long account, long battleId) {
        Row b = one("id = ? AND attacker_id = ?", true, battleId, account);
        if (b == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
        }
        return b;
    }

    /** {@code where} is always a constant of this class. */
    private boolean is(String where, Object... params) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM battle WHERE " + where + ")").params(params).query(Boolean.class).single();
    }

    private Row one(String where, boolean lock, Object... params) {
        return row(true, where, lock, params);
    }

    /** {@code whole}: with its record, which is by far the largest part. */
    private Row row(boolean whole, String where, boolean lock, Object... params) {
        return db.sql("SELECT id, attacker_id, defender_id, kind, source, opponent, state, deadline, started_at, " + (whole ? "record" : "NULL") + ", orders, outcome,"
                + " war_id, war_side, war_place, war_target, host_id, behind, sim, steps, step_ms, medals_won, medals_lost FROM battle WHERE " + where
                + " LIMIT 1" + (lock ? " FOR UPDATE" : ""))
                .params(params).query((r, n) -> new Row(r.getLong(1), r.getLong(2), r.getObject(3, Long.class), r.getString(4), r.getString(5),
                        r.getString(6), r.getString(7), r.getLong(8), r.getLong(9), r.getBytes(10),
                        Packed.list(r.getBytes(11)), r.getString(12), r.getLong(13), r.getInt(14), r.getInt(15), r.getInt(16), r.getObject(17, Long.class), r.getLong(18),
                        r.getInt(19), r.getInt(20), r.getInt(21), r.getInt(22), r.getInt(23))).optional().orElse(null);
    }
}
