package com.astra.server;

import com.astra.content.Content;
import com.astra.rules.Action;
import com.astra.rules.Village;
import com.astra.sim.BattleRecord;
import com.astra.sim.BattleResult;
import com.astra.sim.Order;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Everything that crosses the wire. The C# side has the same shapes in Core/Net/Api.cs. */
public final class Api {
    private Api() {}

    public record Registered(long accountId, String secret) {}

    /** {@code look}: how the war stands and what is new on the board, if the app wants to know it at once. */
    public record SignIn(long accountId, String secret, Look look) {}

    /** {@code contentSum}: of the file with the game data, so that the app takes the copy it was installed with only if it is the very same. {@code words}: language to the version of its words, see /v1/words. */
    public record SessionOpened(String token, String contentVersion, String contentSum, Map<String, String> words, Town town, WarSign war, List<News> news) {}

    /**
     * Server truth about one player. {@code shieldUntil} is 0 for a peace the player is not told of; {@code raidedUntil} is not 0 while
     * somebody attacks the town, and says when that will be over at the latest. {@code openBattle} is 0 when no battle is running;
     * {@code scouted}: whoever holds it only looks around so far. {@code placed}: in a league, from the first attack on another player on.
     * {@code season} is null before the age it begins in; {@code letters} is what waits in the inbox, {@code recruits} how many rewards for
     * recruited friends can be claimed.
     */
    public record Town(long serverTime, long revision, String name, Village village, int rating, long shieldUntil, long raidedUntil,
                        boolean scouted, boolean placed, long openBattle, int newRaids, Membership membership, List<EventSign> events, SeasonSign season, int letters, int recruits) {
        /** The same at any time, if nothing else has changed. */
        Town timeless() {
            return new Town(0, 0, name, village, rating, shieldUntil, raidedUntil, scouted, placed, openBattle, newRaids, membership, events, season, letters, recruits);
        }
    }

    /**
     * What the town has to know of its alliance; null without one. {@code calls} are the requests for troops for which this player has not
     * donated all they may, {@code war} is empty, searching, planning, battle or tally;
     * {@code helps} are the requests of others this player has not helped with yet, {@code stars} the rewards for stars of the
     * Tournament of Glory that wait.
     */
    public record Membership(long id, String name, int emblem, int level, int standing, int asks, int calls, String war, long warUntil,
                       int attacksLeft, int helps, int stars) {}

    /** {@code look}: what the app wants to know with it. If nothing is said the town, and if there are no actions they are left out: most questions are an empty object. */
    public record ActionBatch(List<Action> actions, Look look) {}

    /** The regular questions, together: the town, which also comes with every action; how the war stands; and the board of the alliance from {@code news} on.
     * What is not said is: the town, no war, no news. */
    public record Look(Boolean town, boolean war, Long news) {}

    /** {@code made}: the number of the first thing it has made, if that is another one than the device has said; the device renames its later steps then. */
    public record ActionAnswer(String id, String code, @JsonInclude(JsonInclude.Include.NON_NULL) Integer made) {}

    /** An app that names its town (see {@link Slim}) hears only of actions that were refused, or have such a number. What was not asked for is null, and so are {@code war} and {@code news} without an alliance. */
    public record BatchAnswer(List<ActionAnswer> answers, Town town, WarSign war, List<News> news) {}

    /**
     * {@code mission} is empty for a raid; {@code warPlace} is the place of a town in the war, 0 outside of one; {@code revenge} is
     * the raid to be answered, {@code challenge} the Friendly Challenge that is taken up. {@code breakTreaty}: the own Peace Treaty may end for it.
     * {@code after}: the offer that is still on the screen, or 0. What has stayed the same since then, above all the own army, is not sent again.
     * {@code crowns}: so many the player has said yes to for what is missing of the gold that a search costs, or 0. {@code unseen}: the offer of a search whose
     * time was over before the answer came, or 0.
     */
    public record BattleRequest(String requestId, String mission, int warPlace, long revenge, boolean strike, long challenge, boolean breakTreaty, long after, long crowns, long unseen) {}

    /**
     * {@code record} is what scouts see: without the seed, without what lies hidden, and without anybody who waits inside. The battle begins
     * by itself at {@code expiresAt}. {@code bonus} is what all stars together would add against another player. {@code medalsWon} is what they bring, fewer stars a share
     * of it, and {@code medalsLost} what it costs to win none. {@code change} stands instead of the record if it is told as a change of the one before, see {@link Change}.
     * {@code town}: after the search has been paid.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Offer(long battleId, String kind, String opponent, long expiresAt, BattleRecord record, Map<String, Long> bonus, int medalsWon,
                        int medalsLost, JsonNode change, Town town) {
        Offer with(Town town) {
            return new Offer(battleId, kind, opponent, expiresAt, record, bonus, medalsWon, medalsLost, change, town);
        }
    }

    /** {@code change}: the app wants to hear only what the offer has not told it. */
    public record StartRequest(boolean change) {}

    /** The battle has begun, and here is all of it: as a whole, or as a {@link Change} of the record in the offer. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Started(Town town, BattleRecord record, JsonNode change) {}

    /**
     * Orders from position {@code from} on; what the server already has is skipped. {@code brief} says the same as {@code orders} in a third of the room: five
     * numbers for each, the steps since the one before (for the first one since the beginning), the place of its kind in {@link #KINDS}, slot, x and y.
     */
    public record OrderBatch(int from, List<Order> orders, String hash, int[] brief) {
        /** The app has the same list. New ones are added at the end. */
        private static final List<String> KINDS = List.of(Order.DEPLOY, Order.INVOKE, Order.RETREAT, Order.RALLY, Order.DETACH, Order.FLY);

        public OrderBatch(int from, List<Order> orders, String hash) {
            this(from, orders, hash, null);
        }

        /** Nothing is said about orders: those that the server has are all. */
        boolean empty() {
            return orders == null && brief == null;
        }

        /** Null if there are none, or if nobody can read them. */
        List<Order> all() {
            if (brief == null || orders != null) {
                return orders;
            }
            List<Order> all = new ArrayList<>();
            int tick = 0;
            for (int i = 0; i < brief.length; i += 5) {
                if (i + 5 > brief.length || brief[i + 1] < 0 || brief[i + 1] >= KINDS.size()) {
                    return null;
                }
                all.add(new Order(tick += brief[i], KINDS.get(brief[i + 1]), brief[i + 2], brief[i + 3], brief[i + 4]));
            }
            return all;
        }
    }

    public record OrdersTaken(int total) {}

    /**
     * {@code banked} is what fitted into the stores; {@code result.loot} is what was carried off. {@code bonus} comes from the league,
     * the nation and the alliance, {@code warLoot} is kept at the Command Post. {@code triumph} is what the attacker's season gained,
     * {@code goals} how many goals of events the battle completed. {@code stolen} is what another player has lost, trade goods among it.
     */
    public record Outcome(BattleResult result, Map<String, Long> banked, Map<String, Long> firstClear, int ratingChange, int defenderRatingChange,
                          Map<String, Long> bonus, Map<String, Long> warLoot, int triumph, int goals, Map<String, Long> stolen,
                          @JsonInclude(JsonInclude.Include.NON_DEFAULT) int defenderTriumph) {}

    /** {@code outcome} is null if nobody was sent into battle: then nothing has happened. */
    public record Settled(long battleId, Outcome outcome, Town town) {}

    /**
     * {@code award} is what a defender gets for it, null if there is nothing; {@code rival} is whoever was on the other side, 0 if it was no player. The other stars
     * follow from {@code percent}. Who was sent into battle only the record tells: it is read if somebody asks for the replay.
     */
    public record LogEntry(long battleId, String kind, boolean attacking, String opponent, long rival, int stars, int percent, long at,
                           Map<String, Long> loot, int ratingChange, boolean isNew, boolean revenge, Map<String, Long> award, boolean claimed,
                           @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean quick, @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean coreFelled,
                           @JsonInclude(JsonInclude.Include.NON_DEFAULT) int triumph) {}

    /** Somebody else's town, as a visitor sees it. {@code deeds}: see Achievements.deeds. */
    public record Home(String name, String nation, int era, int rating, boolean placed, String alliance, List<Content.PlacedDef> layout, Map<String, Integer> generals,
                       Map<String, Long> deeds) {}

    /** {@code opponent} is whoever was attacked. {@code ours}: whoever asks was on the side that defended, and may see every trap. The others see those that went off. */
    public record Replay(long battleId, String kind, String attacker, String opponent, BattleRecord record, List<Order> orders, Outcome outcome, boolean ours) {}

    public record Rank(int place, long account, String name, int rating, int era, String nation) {}

    /** {@code me} has place 0 before the first attack on another player, and one beyond {@link Boards#FURTHEST} for everybody who is further back than that. */
    public record Ranking(List<Rank> best, Rank me) {}

    // ------------------------------------------------------------------ alliances and world war

    /** One request for everything a member does. {@code id} makes a repeat harmless, like that of an action. {@code crowns}: as with a search, for what is missing for an alliance, a donation or a law. */
    public record AllianceRequest(String id, long target, String name, int emblem, String doors, int minRating,
                              String unit, int count, String motto, String language, long crowns) {}

    public record AllianceRow(long id, String name, int emblem, String doors, int minRating, int level, int members,
                              int glory, int wins, int medals, String motto, String language) {}

    public record Alliance(AllianceRow row, long xp, int draws, int losses, long me, int standing, boolean ready, int searchSize,
                           long callAgainAt, List<Member> members, List<Asking> asks, List<Help> helps, Glory glory, List<Challenge> challenges) {}

    /** Somebody in the alliance lets everybody attack a copy of their town, or of their War Base. */
    public record Challenge(long id, long account, String name, int era, boolean war, long until) {}

    /**
     * The Tournament of Glory; stars are counted through all divisions, from 1 on. The gauntlet was begun with {@code first}
     * stars and has come to {@code best}; rewards up to {@code claimed} are had. {@code streak} is the number of World Wars won in a
     * row, {@code until} the end of the gauntlet, and at {@code fadesAt} glory is lost unless there is a war; 0 when none can be.
     */
    public record Glory(int first, int best, int claimed, int streak, long until, long fadesAt) {}

    /** {@code wanted} is the room for troops this member has called for, {@code given} how many troops I have donated for this call. */
    public record Member(long account, String name, int standing, int era, int rating, String nation, int sent, boolean ready,
                         boolean here, int wanted, int given) {}

    public record Asking(long account, String name, int era, int rating) {}

    /** {@code words} are what somebody has written, with kind chat; n is the writer's account then. With kind unsaid, n is the message that is gone. */
    public record News(long id, long at, String kind, String who, String other, long n, @JsonInclude(JsonInclude.Include.NON_EMPTY) String words) {}

    /** Work that somebody wants to have shortened: {@code helpers} more can take {@code minutes} off it. {@code given} says that I have. */
    public record Help(long id, String name, String kind, String what, int level, long until, int helpers, int minutes, boolean mine, boolean given) {}

    /** The laws of the alliance. {@code mark} is the one its leaders ask everybody to pay for, or empty. */
    public record Laws(String mark, List<LawState> laws, List<LawGiver> today, List<LawGiver> yesterday) {}

    /** {@code points} count towards the next level. Laws without either are left out. */
    public record LawState(String law, int level, int points) {}

    public record LawGiver(String name, String law, int points, int times) {}

    /**
     * {@code state} is planning, battle, tally or over; {@code chest} is the War Chest that whoever asks has got for it, or empty. {@code win} and {@code loss} is what the glory of
     * the asker's alliance will change by; nothing once the war is over.
     */
    public record War(long id, String state, long until, int side, int place, int attacksLeft, List<WarSide> sides,
                      List<WarAttack> attacks, String chest, int win, int loss) {}

    /** The same in a few numbers, for the sign in the town. {@code state} may be empty or searching as well. */
    public record WarSign(String state, long until, int attacksLeft, int stars, int theirs) {}

    /** {@code percent}: the average of the bases that were attacked at all, {@code tenths} the same in tenths of a percent, {@code seconds} how long the best attacks on them took together. */
    public record WarSide(String name, int emblem, int level, int stars, int percent, int tenths, String result, int gloryChange, int xpGain,
                          List<WarSpot> spots, int seconds) {}

    /** {@code given} is the room that donated troops take; it is told of one's own side only. {@code strength} counts from 0: what the base is worth in the end. */
    public record WarSpot(int place, String name, int era, String nation, int stars, int percent, String by, int attacksLeft,
                          int starsWon, boolean busy, int given, int strength) {}

    public record WarAttack(long battleId, int side, int place, int target, int stars, int percent, long at, int seconds) {}

    /** What scouts bring back: the War Base as it stands and the generals in its Castle by level. {@code spied} is null if no Spy has a report on it. */
    public record Scouted(String name, String nation, List<Content.PlacedDef> layout, Map<String, Integer> generals, Spied spied) {}

    /**
     * A Spy Report on whoever has learned what: the levels of the houses, technologies and skills, the artifacts and councilors of the World War
     * side, and the munitions that somebody carries. {@code by} is the ally whose Spy it was. What this Spy has not learned to look for is null.
     */
    public record Spied(String by, Map<String, Integer> houses, Map<String, Integer> learned, List<Village.Find> artifacts,
                        List<Village.Find> councilors, List<Village.Piece> munitions) {}

    /** A War Base of one's own side with what allies have donated. {@code room} is for troops by size, {@code tacticRoom} for so many troop tactics. */
    public record Ally(int place, String name, String nation, List<Content.PlacedDef> layout, List<Village.Guest> troops, int room,
                       Map<String, Integer> tactics, int tacticRoom) {}

    // ------------------------------------------------------------------ events and seasons

    /** {@code event} names the event in the game data; {@code phase} is countdown, active or claim; {@code ready} is how much can be claimed. */
    public record EventSign(long id, String event, String phase, long until, int ready) {}

    public record SeasonSign(String phase, long until, int triumph, int rank, int ready) {}

    /**
     * {@code what} is the name of a reward, as in {@link LiveEvent#ready}, or "all". For a letter {@code event} is its number, for a recruited friend their
     * account and {@code what} the age; and {@code what} can be somebody's Recruit Code. {@code id} makes a repeat harmless.
     */
    public record PrizeRequest(String id, long event, String what) {}

    /**
     * {@code targets} say how much each goal of each stage asks for; {@code counters} is how far it is, for an alliance event all
     * together, and {@code mine} one's own share. {@code place} and {@code group} are 0 without a point.
     */
    public record LiveEvent(long id, String event, String phase, long until, long startsAt, List<List<Long>> targets, Map<String, Long> counters,
                            Map<String, Long> mine, int points, int score, boolean pass, String alliance, int place, int group,
                            List<String> claimed, List<String> ready) {}

    public record EventRanks(List<Placed> all, List<Placed> group) {}

    public record Placed(int place, String name, int score, boolean mine) {}

    /** {@code rank} and {@code allianceRank} count the ranks reached; {@code counts} says whether Triumph goes to the alliance one is in now. */
    public record Season(int number, String phase, long until, int triumph, int place, int rank, String alliance, int allianceTriumph,
                         int allianceRank, int given, boolean counts, int members, int ready, List<Placed> players, List<Placed> alliances) {}

    // ------------------------------------------------------------------ letters and friends

    /** {@code from} is empty for a letter from the people who run the game; otherwise a leader of the alliance, and {@code text} the number of a ready-made phrase. */
    public record Letter(long id, String from, String title, String text, Content.RewardDef gift, long at, long until) {}

    /** {@code open}: this town may still enter somebody else's code. */
    public record Recruits(String code, boolean open, List<Recruit> friends) {}

    /** {@code claimed} are the ages whose rewards are had. */
    public record Recruit(long account, String name, int era, List<Integer> claimed) {}

    /** {@code code}: what another device enters until then to get this town. {@code devices}: how many have it, this one included. */
    public record Link(String code, long until, int devices) {}

    public record LinkCode(String code) {}

    /** {@code next}: the key of the device from now on. */
    public record Unlink(long accountId, String secret, String next) {}

    /** The town a code leads to. */
    public record Linked(String name, String nation, int era, long crowns, int rating) {}

    /** What a device tells about its own errors: {@code kind} is stopped or replay, {@code battle} 0 without one. */
    public record Report(String kind, long battle, String text) {}

    /** {@code millis}: in so many milliseconds it is worth trying again, for example after maintenance. Left out if nobody knows. */
    public record Failure(String code, @JsonInclude(JsonInclude.Include.NON_DEFAULT) long millis) {
        Failure(String code) {
            this(code, 0);
        }
    }
}
