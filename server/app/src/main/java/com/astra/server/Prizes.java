package com.astra.server;

import com.astra.content.Content;
import com.astra.content.Content.RewardDef;
import com.astra.rules.Goods;
import com.astra.rules.VillageRules;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts what events, seasons, the Tournament of Glory, letters and recruited friends bring into the town, and sells the Event Pass. The town is locked before
 * the rows of the event.
 */
@Service
public class Prizes {
    /** Instead of the name of one reward: all that wait. */
    private static final String EVERYTHING = "all";
    private final JdbcClient db;
    private final Towns towns;
    private final Live live;
    private final Seasons seasons;
    private final Tournament tournament;
    private final Letters letters;
    private final Recruits recruits;
    private final VillageRules rules;
    private final Content content;
    private final Clock clock;

    Prizes(JdbcClient db, Towns towns, Live live, Seasons seasons, Tournament tournament, Letters letters, Recruits recruits, VillageRules rules, Content content,
           Clock clock) {
        this.db = db;
        this.towns = towns;
        this.live = live;
        this.seasons = seasons;
        this.tournament = tournament;
        this.letters = letters;
        this.recruits = recruits;
        this.rules = rules;
        this.content = content;
        this.clock = clock;
    }

    /** {@code claim} takes one reward or everything, {@code pass} opens the paid row. A repeated id changes nothing. */
    @Transactional
    public void event(long account, String verb, Api.PrizeRequest q) {
        if (!towns.first(account, q.id(), "EVENT")) {
            return;
        }
        long now = clock.millis();
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        Live.Event e = live.event(q.event(), now);
        switch (verb) {
            case "claim" -> {
                Live.Own own = live.own(e.id(), account, true);
                TreeMap<String, RewardDef> prizes = live.ready(e, own, now);
                if (!EVERYTHING.equals(q.what())) {
                    prizes.keySet().removeIf(name -> !name.equals(q.what()));
                }
                live.claimed(e.id(), account, own, give(h, prizes, "event", now));
            }
            case "pass" -> {
                int era = rules.era(h.village);
                if (era < content.events.era) {
                    throw ApiException.conflict("ERA_REQUIRED");
                }
                if (!e.phase(now).equals(Live.ACTIVE)) {
                    throw ApiException.conflict("NOTHING_THERE");
                }
                live.enter(e, account, era);
                if (live.own(e.id(), account, true).pass()) {
                    throw ApiException.conflict("ALREADY_DONE");
                }
                towns.pay(h, Map.of(Goods.CROWNS, e.def().passCrowns), "event-pass", now);
                live.pass(e.id(), account);
                rules.goods.grant(h.village, content.events.passItem, e.endsAt(), now);
            }
            default -> throw ApiException.badRequest();
        }
        towns.save(h);
    }

    /** Everything that one's own rank and that of the alliance bring at the end of the season. */
    @Transactional
    public void season(long account, Api.PrizeRequest q) {
        if (!towns.first(account, q.id(), "SEASON")) {
            return;
        }
        long now = clock.millis();
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        List<Integer> given = give(h, seasons.claimable(account, now), "season", now);
        seasons.claimed(account, given.stream().mapToInt(i -> i).sum(), now);
        towns.save(h);
    }

    /** What the stars bring that one's alliance has won in this gauntlet. None of it needs room. */
    @Transactional
    public void glory(long account, Api.PrizeRequest q) {
        if (!towns.first(account, q.id(), "GLORY")) {
            return;
        }
        long now = clock.millis();
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        give(h, tournament.claim(account, rules.era(h.village)), "glory", now);
        towns.save(h);
    }

    /** Deals with a letter: whatever lies in it goes into the town, and the letter leaves the inbox. */
    @Transactional
    public void letter(long account, Api.PrizeRequest q) {
        if (!towns.first(account, q.id(), "LETTER")) {
            return;
        }
        long now = clock.millis();
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        h.village.cargo.clear();
        RewardDef gift = letters.open(account, q.event(), now);
        if (gift != null) {
            give(h, Map.of("gift", gift), "letter", now);
        }
        towns.save(h);
    }

    /** {@code enter} names somebody else's code, {@code claim} takes the reward for one age of a friend. */
    @Transactional
    public void recruit(long account, String verb, Api.PrizeRequest q) {
        if (!towns.first(account, q.id(), "RECRUIT")) {
            return;
        }
        long now = clock.millis();
        Towns.Held h = towns.lock(account);
        rules.settle(h.village, now);
        switch (verb) {
            case "enter" -> recruits.enter(account, rules.era(h.village), q.what(), now);
            case "claim" -> {
                if (q.what() == null || !q.what().matches("\\d{1,2}")) {
                    throw ApiException.badRequest();
                }
                give(h, Map.of("friend", recruits.claim(account, q.event(), Integer.parseInt(q.what()))), "recruit", now);
            }
            default -> throw ApiException.badRequest();
        }
        towns.save(h);
    }

    /** Returns what was given; a reward that does not fit into the Stronghold keeps waiting. The cargo shows the player what it was. */
    private <K> List<K> give(Towns.Held h, Map<K, RewardDef> prizes, String reason, long now) {
        if (prizes.isEmpty()) {
            throw ApiException.conflict("NOTHING_THERE");
        }
        TreeMap<String, Long> cargo = h.village.cargo;
        cargo.clear();
        List<K> given = new ArrayList<>();
        prizes.forEach((name, prize) -> {
            if (rules.goods.fits(h.village, prize)) {
                rules.goods.give(h.village, prize, cargo);
                given.add(name);
            }
        });
        if (given.isEmpty()) {
            throw ApiException.conflict("CAPACITY");
        }
        towns.book(h.id, null, reason, cargo, 1, now);
        return given;
    }

    private int era(long account) {
        return db.sql("SELECT era FROM village WHERE account_id = ?").param(account).query(Integer.class).single();
    }

    public List<Api.LiveEvent> events(long account) {
        return live.view(account, era(account), clock.millis());
    }

    public Api.EventRanks ranks(long account, long event) {
        return live.ranks(account, event, clock.millis());
    }

    public Api.Season season(long account) {
        return seasons.view(account, clock.millis());
    }

    public List<Api.Letter> letters(long account, String language) {
        return letters.list(account, language, clock.millis());
    }

    @Transactional
    public Api.Recruits recruits(long account) {
        return recruits.view(account, era(account), clock.millis());
    }
}
