using System.Collections.Generic;
using Astra.Rules;
using Astra.Sim;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;

namespace Astra.Net
{
    // Same shapes as Api.java on the server.

    /// <summary>The key of a device to its town. next: the one it has asked the server to take instead, as long as nobody knows whether the server has.</summary>
    public sealed class Registered { public long accountId; public string secret; public string next; }

    /// <summary>look: what is wanted beside the town.</summary>
    public sealed class SignIn { public long accountId; public string secret; public Look look; }

    /// <summary>contentSum: of the file with the game data. words: language to the version of its words.</summary>
    public sealed class SessionOpened { public string token; public string contentVersion; public string contentSum; public Dictionary<string, string> words; public Town town; public WarSign war; public List<News> news; }

    public sealed class Town
    {
        public long serverTime;
        public long revision;
        public string name;
        public Village village;
        public int rating;
        /// <summary>0 for a peace the player is not told of.</summary>
        public long shieldUntil;
        /// <summary>Somebody is scouting or attacking the town, and that will be over by then; 0 otherwise.</summary>
        public long raidedUntil;
        /// <summary>Whoever that is only looks around so far.</summary>
        public bool scouted;
        /// <summary>In a league, from the first attack on another player on.</summary>
        public bool placed;
        public long openBattle;
        public int newRaids;
        public Membership membership;
        /// <summary>The events that run now, are about to begin or have rewards waiting.</summary>
        public List<EventSign> events = new();
        /// <summary>Null before the age in which seasons begin.</summary>
        public SeasonSign season;
        /// <summary>What waits in the inbox, and how many rewards for recruited friends can be claimed.</summary>
        public int letters;
        public int recruits;

        /// <summary>What the server calls this state of the town, and the town as it came, without the time: the next answer builds on it. See TownReader.</summary>
        [JsonIgnore] public string mark;
        [JsonIgnore] public JObject all;
    }

    public sealed class Membership
    {
        public long id;
        public string name;
        public int emblem;
        public int level;
        public int standing;
        public int asks;
        public int calls;
        /// <summary>Empty, searching, planning, battle or tally.</summary>
        public string war;
        public long warUntil;
        public int attacksLeft;
        /// <summary>Requests of others that this player has not helped with yet.</summary>
        public int helps;
        /// <summary>Rewards for stars of the Tournament of Glory that wait.</summary>
        public int stars;
    }

    /// <summary>Without actions they are left out, and so is a look that asks for the town alone.</summary>
    public sealed class ActionBatch { public List<PlayerAction> actions; public Look look; }

    /// <summary>The regular questions, together: the town, which also comes with every action; how the war stands; and the board of the alliance from news on, -1 for not at all. What is as here is not sent.</summary>
    public sealed class Look { public bool town = true, war; public long news = -1; }

    /// <summary>made: the number of the first thing it has made, if the server had to give it another one than this device; 0 otherwise.</summary>
    public sealed class ActionAnswer { public string id; public string code; public int made; }

    /// <summary>Only actions that were refused, or have made something under another number, are answered: all others have been done just as they are shown. What was not asked for is null, and so are war and news without an alliance.</summary>
    public sealed class BatchAnswer { public List<ActionAnswer> answers; public Town town; public WarSign war; public List<News> news; }

    /// <summary>With nothing set it is a search for an opponent.</summary>
    public sealed class BattleRequest
    {
        public string requestId;
        public string mission = "";
        /// <summary>The place of a town in the war, 0 outside of one.</summary>
        public int warPlace;
        /// <summary>The raid to be answered.</summary>
        public long revenge;
        public bool strike;
        /// <summary>The Friendly Challenge that is taken up.</summary>
        public long challenge;
        /// <summary>The own Peace Treaty may end for it.</summary>
        public bool breakTreaty;
        /// <summary>The offer that is still here, or 0. What has stayed the same since then, above all the own army, is not sent again.</summary>
        public long after;
        /// <summary>So many the player has said yes to for what is missing of the gold that a search costs.</summary>
        public long crowns;
        /// <summary>The offer of a search whose time was over before the answer came: the fee was paid for nothing.</summary>
        public long unseen;
    }

    public sealed class Offer
    {
        public long battleId;
        public string kind;
        public string opponent;
        /// <summary>The time to look around is over, and the battle begins by itself.</summary>
        public long expiresAt;
        [JsonIgnore] public BattleRecord record;
        /// <summary>What all stars together would add against another player.</summary>
        public Bag bonus;
        /// <summary>The Medals that all stars bring, and that none of them costs. The server has settled them with the offer.</summary>
        public int medalsWon, medalsLost;
        /// <summary>Instead of the record, if it is told as a change of the one before.</summary>
        public JObject change;
        /// <summary>After the search has been paid.</summary>
        public Town town;

        /// <summary>The record as it came: the next answer builds on it.</summary>
        [JsonProperty("record")] public JObject told;
    }

    /// <summary>change: only what the offer has not told.</summary>
    public sealed class StartRequest { public bool change; }

    /// <summary>The record is complete only now: an offer shows what scouts can see. It comes as a whole or as a change of the one in the offer.</summary>
    public sealed class Started { public Town town; public BattleRecord record; public JObject change; }

    /// <summary>brief: five numbers for each order, the steps since the one before (for the first one since the beginning), the place of its kind in Kinds, slot, x and y.</summary>
    public sealed class OrderBatch
    {
        /// <summary>The server has the same list.</summary>
        private static readonly List<string> Kinds = new() { Order.DEPLOY, Order.INVOKE, Order.RETREAT, Order.RALLY, Order.DETACH, Order.FLY };

        public int from;
        public List<int> brief = new();
        public string hash;

        public OrderBatch() { }

        /// <summary>All orders from this one on.</summary>
        public OrderBatch(List<Order> orders, int from, string hash = null)
        {
            (this.from, this.hash) = (from, hash);
            int tick = 0;
            foreach (Order o in orders.GetRange(from, orders.Count - from))
            {
                brief.AddRange(new[] { o.tick - tick, Kinds.IndexOf(o.kind), o.slot, o.x, o.y });
                tick = o.tick;
            }
        }
    }

    public sealed class OrdersTaken { public int total; }

    public sealed class Outcome
    {
        public BattleResult result;
        public Bag banked;
        public Bag firstClear;
        public int ratingChange;
        public int defenderRatingChange;
        /// <summary>What the league, the nation and the alliance add to a battle won, and what goes to the Command Post after an attack in a war.</summary>
        public Bag bonus;
        public Bag warLoot;
        /// <summary>What the season gained, and how many goals of events the battle completed.</summary>
        public int triumph;
        public int goals;
        /// <summary>What another player has lost, trade goods among it.</summary>
        public Bag stolen;
    }

    /// <summary>The outcome is null if nobody was sent into battle: then nothing has happened.</summary>
    public sealed class Settled { public long battleId; public Outcome outcome; public Town town; }

    public sealed class LogEntry
    {
        public long battleId;
        public string kind;
        public bool attacking;
        public string opponent;
        /// <summary>Whoever was on the other side, 0 if that was no player.</summary>
        public long rival;
        public int stars;
        public int percent;
        public long at;
        public Bag loot;
        public int ratingChange;
        public bool isNew;
        /// <summary>This raid has not been answered yet.</summary>
        public bool revenge;
        /// <summary>What there is for having defended, null if there is nothing; claimed says that it has been taken.</summary>
        public Bag award;
        public bool claimed;
        /// <summary>The stars that do not follow from the percentage.</summary>
        public bool quick, coreFelled;
        /// <summary>What the season gained or lost for whoever reads this.</summary>
        public int triumph;
    }

    /// <summary>Somebody else's town, as a visitor sees it.</summary>
    public sealed class Home
    {
        public string name;
        public string nation;
        public int era;
        public int rating;
        public bool placed;
        public string alliance;
        public List<Content.PlacedDef> layout;
        public Tally generals;
        /// <summary>See Achievements.Deeds.</summary>
        public Bag deeds;
    }

    public sealed class Replay
    {
        public long battleId;
        public string kind;
        public string attacker;
        /// <summary>Whoever was attacked.</summary>
        public string opponent;
        public BattleRecord record;
        public List<Order> orders;
        public Outcome outcome;
        /// <summary>One's own side defended, so every hidden trap may be seen. The others see those that went off.</summary>
        public bool ours;

        /// <summary>So many of this entry of the army were sent into battle. Planes that came home may have flown more than once.</summary>
        public int Sent(int slot)
        {
            BattleRecord.ArmySlot a = record.army[slot];
            if (a.detachment > 0) return orders.Exists(o => o.kind == Order.DETACH && o.slot == a.detachment) ? a.count : 0;
            return System.Math.Min(a.count, Given(Order.DEPLOY, slot));
        }

        /// <summary>How often this order was given for this entry of the army or of the tactics.</summary>
        public int Given(string kind, int slot) => orders.FindAll(o => o.kind == kind && o.slot == slot).Count;
    }

    /// <summary>me: place 0 before the first attack on another player, and one beyond the last that is counted for everybody who is further back.</summary>
    public sealed class Ranking { public List<Rank> best; public Rank me; }

    public sealed class Rank { public int place; public long account; public string name; public int rating; public int era; public string nation; }

    public sealed class AllianceRequest
    {
        public string id;
        public long target;
        public string name = "";
        public int emblem;
        public string doors = "open";
        public int minRating;
        public string unit = "";
        public int count;
        public string motto = "", language = "";
        /// <summary>So many the player has said yes to for what is missing for an alliance, a donation or a law.</summary>
        public long crowns;
    }

    public sealed class AllianceRow
    {
        public long id;
        public string name;
        public int emblem;
        public string doors;
        public int minRating;
        public int level;
        public int members;
        public int glory;
        public int wins;
        /// <summary>From those of the members, the strongest counting most.</summary>
        public int medals;
        public string motto, language;
    }

    public sealed class Alliance
    {
        public AllianceRow row;
        public long xp;
        public int draws;
        public int losses;
        public long me;
        public int standing;
        public bool ready;
        public int searchSize;
        public long callAgainAt;
        public List<Member> members;
        public List<Asking> asks;
        public List<Help> helps;
        public Gauntlet glory;
        public List<Challenge> challenges;
    }

    /// <summary>Somebody in the alliance lets everybody attack a copy of their town, or of their War Base.</summary>
    public sealed class Challenge { public long id; public long account; public string name; public int era; public bool war; public long until; }

    /// <summary>
    /// The Tournament of Glory; stars are counted through all divisions, from 1 on. The gauntlet was begun with
    /// <see cref="first"/> stars and has come to <see cref="best"/>; rewards up to <see cref="claimed"/> are had.
    /// </summary>
    public sealed class Gauntlet
    {
        public int first;
        public int best;
        public int claimed;
        /// <summary>World Wars won in a row.</summary>
        public int streak;
        public long until;
        /// <summary>From then on glory is lost every day unless there is a war; 0 when none can be.</summary>
        public long fadesAt;
    }

    public sealed class Member
    {
        public long account;
        public string name;
        public int standing;
        public int era;
        public int rating;
        public string nation;
        public int sent;
        public bool ready;
        public bool here;
        /// <summary>Room for troops this member has called for.</summary>
        public int wanted;
        /// <summary>How many troops I have donated for this call.</summary>
        public int given;
    }

    public sealed class Asking { public long account; public string name; public int era; public int rating; }

    /// <summary>What stands on the board: messages (say) and what has happened. Later ones have higher ids.</summary>
    /// <summary>words are what somebody has written, with kind chat, and n is the writer's account then. With kind unsaid, n is the message that is gone.</summary>
    public sealed class News { public long id; public long at; public string kind; public string who; public string other; public long n; public string words; }

    /// <summary>Work that somebody wants to have shortened: so many more helpers can take so many minutes off it.</summary>
    public sealed class Help
    {
        public long id;
        public string name;
        /// <summary>building, library or university.</summary>
        public string kind;
        public string what;
        public int level;
        public long until;
        public int helpers;
        public int minutes;
        public bool mine;
        /// <summary>I have helped already.</summary>
        public bool given;
    }

    /// <summary>The laws of the alliance. mark is the one its leaders ask everybody to pay for, or empty.</summary>
    public sealed class LawBook { public string mark; public List<LawState> laws; public List<LawGiver> today; public List<LawGiver> yesterday; }

    /// <summary>The points count towards the next level. Laws without either are left out.</summary>
    public sealed class LawState { public string law; public int level; public int points; }

    public sealed class LawGiver { public string name; public string law; public int points; public int times; }

    /// <summary>The war in a few numbers: state as in the membership, and the stars of both sides.</summary>
    public sealed class WarSign { public string state; public long until; public int attacksLeft; public int stars; public int theirs; }

    public sealed class War
    {
        public long id;
        public string state;
        public long until;
        public int side;
        public int place;
        public int attacksLeft;
        public List<WarSide> sides;
        public List<WarAttack> attacks;
        /// <summary>The War Chest for one's own attacks once the war is over, empty for none.</summary>
        public string chest = "";
        /// <summary>What the glory of one's own alliance will change by; nothing once the war is over.</summary>
        public int win, loss;
    }

    public sealed class WarSide
    {
        public string name;
        public int emblem;
        public int level;
        public int stars;
        /// <summary>The destruction of all bases of the enemy that were attacked, on average; the same in tenths of a percent.</summary>
        public int percent, tenths;
        /// <summary>How long the best attacks on them took together: of two sides that are even in everything else the quicker one wins.</summary>
        public int seconds;
        public string result;
        public int gloryChange;
        public int xpGain;
        public List<WarSpot> spots;
    }

    public sealed class WarSpot
    {
        public int place;
        public string name;
        public int era;
        public string nation;
        public int stars;
        public int percent;
        public string by;
        public int attacksLeft;
        public int starsWon;
        public bool busy;
        /// <summary>The room that donated troops take; told of one's own side only.</summary>
        public int given;
        /// <summary>Counted from 0: what the first star there is worth, see Content.alliances.warLoot.</summary>
        public int strength;
    }

    public sealed class WarAttack { public long battleId; public int side; public int place; public int target; public int stars; public int percent; public long at; public int seconds; }

    /// <summary>The War Base of an enemy as it stands, and the generals in its Castle by level. spied is null if no Spy has a report on it.</summary>
    public sealed class Scouted { public string name; public string nation; public List<Content.PlacedDef> layout; public Tally generals; public Spied spied; }

    /// <summary>A Spy Report, by the Spy of the ally named here. What this Spy has not learned to look for is null.</summary>
    public sealed class Spied
    {
        public string by;
        /// <summary>The levels of the houses in which a town grows.</summary>
        public Tally houses;
        public Tally learned;
        /// <summary>Only what counts in a World War.</summary>
        public List<Village.Find> artifacts;
        public List<Village.Find> councilors;
        /// <summary>Only what somebody carries.</summary>
        public List<Village.Piece> munitions;
    }

    /// <summary>A War Base of one's own side with what allies have donated. room is for troops by size, tacticRoom for so many troop tactics.</summary>
    public sealed class Ally
    {
        public int place;
        public string name;
        public string nation;
        public List<Content.PlacedDef> layout;
        public List<Village.Guest> troops;
        public int room;
        public Tally tactics;
        public int tacticRoom;
    }

    // ---------------------------------------------------------------- events and seasons

    /// <summary>phase is countdown, active or claim; ready is how much can be claimed.</summary>
    public sealed class EventSign { public long id; public string @event; public string phase; public long until; public int ready; }

    public sealed class SeasonSign { public string phase; public long until; public int triumph; public int rank; public int ready; }

    /// <summary>For a letter event is its number, for a recruited friend their account and what the age; and what can be somebody's Recruit Code.</summary>
    public sealed class PrizeRequest { public string id; public long @event; public string what = ""; }

    /// <summary>from is empty for a letter from the people who run the game; otherwise a leader of the alliance, and text the number of a ready-made phrase.</summary>
    public sealed class Letter { public long id; public string from; public string title; public string text; public Content.RewardDef gift; public long at; public long until; }

    /// <summary>open: this town may still enter somebody else's code.</summary>
    public sealed class Recruits { public string code; public bool open; public List<Recruit> friends; }

    /// <summary>claimed are the ages whose rewards are had.</summary>
    public sealed class Recruit { public long account; public string name; public int era; public List<int> claimed; }

    /// <summary>code: what another device enters until then to get this town. devices: how many have it, this one included.</summary>
    public sealed class Link { public string code; public long until; public int devices; }

    public sealed class LinkCode { public string code; }

    /// <summary>The town a code leads to.</summary>
    public sealed class Linked { public string name; public string nation; public int era; public long crowns; public int rating; }

    public sealed class LiveEvent
    {
        public long id;
        public string @event;
        public string phase;
        public long until;
        public long startsAt;
        /// <summary>How much each goal of each stage asks for.</summary>
        public List<List<long>> targets;
        /// <summary>How far each goal is, for an alliance event all together; mine is one's own share.</summary>
        public Bag counters;
        public Bag mine;
        public int points;
        public int score;
        public bool pass;
        /// <summary>The alliance everything counts for, empty in an event for one.</summary>
        public string alliance;
        /// <summary>Places in the leaderboards, 0 without a point.</summary>
        public int place;
        public int group;
        /// <summary>Rewards by name: s0 is the chest of the first stage, f0 the first free step, p0 the first step of the pass, place and group.</summary>
        public List<string> claimed;
        public List<string> ready;
    }

    public sealed class EventRanks { public List<Placed> all; public List<Placed> group; }

    public sealed class Placed { public int place; public string name; public int score; public bool mine; }

    public sealed class Season
    {
        public int number;
        /// <summary>active or claim.</summary>
        public string phase;
        public long until;
        public int triumph;
        public int place;
        public int rank;
        public string alliance;
        public int allianceTriumph;
        public int allianceRank;
        public int given;
        /// <summary>Whether Triumph goes to the alliance one is in now.</summary>
        public bool counts;
        public int members;
        public int ready;
        public List<Placed> players;
        public List<Placed> alliances;
    }

    /// <summary>millis: during maintenance, how long it still lasts; 0 if nobody knows.</summary>
    public sealed class Failure { public string code; public long millis; }

    /// <summary>What a device tells about its own errors. kind is stopped or replay; battle is 0 if it was in none.</summary>
    public sealed class Report { public string kind; public long battle; public string text; }
}
