package com.astra.content;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeMap;

/**
 * Game data, read from astra-content.json. Rules live in code, numbers live here.
 * Field names mirror the JSON and the C# class of the same name.
 */
public final class Content {
    public String version;
    public RulesDef rules;
    public List<NamedDef> resources;
    public List<CurrencyDef> currencies;
    public List<EraDef> eras;
    public StartDef start;
    public List<BuildingDef> buildings;
    public List<UnitDef> units;
    /** What somebody is stronger or weaker against. The place of a word here is its bit in the record of a battle. */
    public List<String> traits;
    public List<TacticDef> tactics;
    public List<NationDef> nations;
    public List<OutpostDef> outposts;
    public List<MissionDef> missions;
    public List<BotDef> bots;
    public List<QuestDef> quests;
    /** Who tells about the main quests of an age. */
    public List<ChapterDef> chapters;
    public List<LeagueDef> leagues;
    public AllianceDef alliances;
    public GrowthDef growth;
    public MuseumDef museum;
    public ManufactoryDef manufactory;
    public CouncilDef council;
    public LawsDef laws;
    public HelpDef help;
    public List<ItemDef> items;
    public EmissaryDef emissary;
    public List<AchievementDef> achievements;
    public ExpeditionsDef expeditions;
    public List<CoalitionDef> coalitions;
    public MerchantDef merchant;
    public DailyDef daily;
    public RecruitsDef recruits;
    public EventsDef events;
    public SeasonDef season;
    public DronesDef drones;
    public LandDef land;
    public DepotDef depot;
    public HasteDef haste;
    /** What the app explains about each system. */
    public List<TopicDef> encyclopedia;

    private final HashMap<String, CurrencyDef> currencyById = new HashMap<>();
    private final HashMap<String, BuildingDef> buildingById = new HashMap<>();
    private final HashMap<String, UnitDef> unitById = new HashMap<>();
    private final HashMap<String, TacticDef> tacticById = new HashMap<>();
    private final HashMap<String, NationDef> nationById = new HashMap<>();
    private final HashMap<String, OutpostDef> outpostById = new HashMap<>();
    private final HashMap<String, MissionDef> missionById = new HashMap<>();
    private final HashMap<String, QuestDef> questById = new HashMap<>();
    private final HashMap<String, KindDef> kindById = new HashMap<>();
    private final HashMap<String, FieldDef> fieldById = new HashMap<>();
    private final HashMap<String, SubjectDef> subjectById = new HashMap<>();
    private final HashMap<String, FindDef> findById = new HashMap<>();
    private final HashMap<String, MaterialDef> materialById = new HashMap<>();
    private final HashMap<String, ComponentDef> componentById = new HashMap<>();
    private final HashMap<String, MunitionDef> munitionById = new HashMap<>();
    private final HashMap<String, VerbDef> verbById = new HashMap<>();
    private final HashMap<String, WearerDef> wearerById = new HashMap<>();
    private final HashMap<String, BenefitDef> benefitByKind = new HashMap<>();
    private final HashMap<String, AidDef> aidById = new HashMap<>();
    private final HashMap<String, LawDef> lawById = new HashMap<>();
    private final HashMap<String, ItemDef> itemById = new HashMap<>();
    private final HashMap<String, EventBuildingDef> eventBuildingById = new HashMap<>();
    private final HashMap<String, PortDef> portById = new HashMap<>();
    private final HashMap<String, CoalitionDef> coalitionById = new HashMap<>();
    private final HashMap<String, DirectiveDef> directiveById = new HashMap<>();
    private final HashMap<String, CommanderDef> commanderById = new HashMap<>();
    private final HashMap<String, ThingDef> thingById = new HashMap<>();

    public static final class RulesDef {
        public int gridSize;
        /**
         * Who comes out of a building once only: how near to its walls an attacker has to be, how long it takes from then until the first one, and from one to the next, in milliseconds;
         * 0 for all at once. By the building, or by the building and who it is; "" for all others.
         */
        public TreeMap<String, List<Integer>> hosts = new TreeMap<>();
        public int margin;
        /** The ground inside the margin is cut into plots of this many tiles; only owned plots can be built on. */
        public int plotSize;
        public int tickMs;
        public int battleTicks;
        public int baseCitizens;
        public int maxBatch;
        public int deployGap;
        public int wallCost;
        public int climbCost;
        /** What the price of a wall is made of on the way to a target: see BattleRecord. */
        public int wallRanged;
        public int wallMelee;
        public int wallLeast;
        public int wallMost;
        public BondsDef bonds;
        public RaidDef raid;
        /** Destroyed shares, in percent, that earn a star each. The Town Center earns another one. */
        public List<Integer> starShares;
        /** A building that falls so early earns a star, if there is any other. */
        public int quickSeconds;
        /** A rally can be called again after so many seconds; it makes everybody so many percent faster, for so long. */
        public int rallySeconds;
        public int rallySpeed;
        public int rallyMs;
        /** The same for those who hear it better than others, and how many percent less they take, and more they do and how much more often, while they run. */
        public int ultraSpeed;
        public int ultraMs;
        public int ultraCover;
        public int ultraDamage;
        public int ultraRate;
        public int markSeconds;
        public DetachmentsDef detachments;
        /** Gold for every opponent that is found, by age. */
        public List<Integer> searchCost;
        /** Crowns for whoever reaches an age. */
        public List<Integer> eraCrowns;
        public int battleGraceSeconds;
        public int startRating;
        /** From this era on a nation can be chosen, and later exchanged for another one. */
        public int nationEra;
        public int nationChangeEra;
        /** Price of the first change, of the second and so on; the last one stays. */
        public List<TreeMap<String, Long>> nationChangeCost;
        /** Plots that belong to every town from the start, and how many more each era allows. */
        public List<Integer> startLand;
        public List<Integer> landByEra;
        /** For putting another wonder in the place of one. */
        public TreeMap<String, Long> replaceCost;
        public int replaceCitizens;
        /** Plots nobody can ever clear. */
        public List<Integer> closedLand;
        public List<TreeMap<String, Long>> landCost;
        public List<Integer> landSeconds;
        public List<Integer> landXp;
        /** XP from the first player level to the second, and how much more every further one takes. */
        public int levelXp;
        public int levelXpMore;
        /** Whoever stops a work so soon gets everything back that was paid, and later only this percentage. */
        public int regretSeconds;
        public int regretPercent;

        /** One for each share, one for the Town Center, one for a quick victory. */
        public int mostStars() {
            return starShares.size() + 2;
        }
    }

    /** What laws and coalitions do in the middle of a battle. How much it is stands with them only where it grows with their level; percent if nothing else is said. */
    public static final class BondsDef {
        /** Below half of the hitpoints, and after a rally: for so long. */
        public int lastMs;
        /** After a victory star. */
        public int starMs;
        /** A blow does nothing once in so many milliseconds, and so many of them can be saved up. */
        public int wardMs;
        public int wardMost;
        /** In tenths of a percent, for every other attacker so near and at most; for every blow taken; for whoever and whatever has been struck down. */
        public int pack;
        public int packReach;
        public int packMost;
        public int grudge;
        public int grudgeMost;
        public int prize;
        public int prizeGuns;
        public int prizeMost;
        /** Around a commander. */
        public int standardReach;
        /** The next stronger shot of a defense, and how much stronger it is. */
        public int surgeMs;
        public int surge;
        /** These traps are ready again after so long. */
        public int rearmMs;
        public List<String> rearms = new ArrayList<>();
        /** Who comes with every wave of defenders, who only with the first, who for a star, who when a Mercenary Camp, a Castle or an APC has fallen, and who out of the woods. */
        public String waveUnit;
        public String firstUnit;
        public String starUnit;
        public String campUnit;
        public String castleUnit;
        public String heirUnit;
        public String raiderUnit;
        /** How many come out of a fallen Blacksmith, by the troops that its nation has of its own. */
        public TreeMap<String, Integer> smiths = new TreeMap<>();
        /** Out of a House comes one after the other, but there are never more of them on the field at the same time than this. */
        public int militiaMost;
    }

    /** Attacks on the towns of other players. */
    public static final class RaidDef {
        /** Before this age nobody looks for an opponent, and nobody is attacked. */
        public int era;
        /** Time to look at a town before the battle begins by itself. In the campaign nobody hurries; an offer only does not stay forever. */
        public int scoutSeconds;
        public int campaignSeconds;
        /** Percent of what lies in the stores that can be taken, and no more than so much of a kind, by the age of the town. */
        public List<Integer> share;
        public List<Integer> oilShare;
        public List<Long> most;
        public List<Long> oilMost;
        /** Percent of that which is there for an attacker of the same age, of the next one, and so on. The last value stays. */
        public List<Integer> older;
        /** Percent of what waits in Farms, Caravans and Oil Wells. */
        public List<Integer> waiting;
        public List<Integer> oilWaiting;
        /** Percent of the loot from wars that is still in the Command Post. */
        public List<Integer> posted;
        /** Percent of the trade goods, one at least, and no more than so many. */
        public int goods;
        public int goodsMost;
        /** Hours of peace after the Town Center, half of the town or all of it has fallen. */
        public int coreHours;
        public int halfHours;
        public int allHours;
        /** Peace the town is not told of, after an attack that destroyed more than this and none of those. */
        public int quietPercent;
        public int quietHours;
        /** Peace for a town that has just come into this age. */
        public int newcomerHours;
        /** A treaty ended for an attack: one percent more damage for so many minutes that were left, one at least, up to so many. */
        public int brokenMinutes;
        public int brokenMost;
        /** Crowns for the defender, by the number of attackers beaten: the last step that was reached. */
        public List<AwardDef> awards;
        /** An attack that destroyed more than this uses up the Blessings that protect a town, and the Storage Blessing brings back a part of the loot. */
        public int refundPercent;
        /** For a victory, in food and gold as much of each, and in oil: by the age of the attacker. */
        public List<Long> won;
        public List<Long> wonOil;
        /** That much of it by its stars, for an attacker of a lower, the same and a higher age. */
        public List<List<Integer>> wonPercent;
        public List<List<Integer>> wonOilPercent;

        /** Food or gold for a battle won with so many stars, before anything that makes it more. */
        public long bounty(String resource, int stars, int mine, int theirs) {
            boolean oil = resource.equals("oil");
            int side = mine < theirs ? 0 : mine == theirs ? 1 : 2;
            return stars == 0 ? 0 : (oil ? wonOil : won).get(mine - 1) * (oil ? wonOilPercent : wonPercent).get(side).get(stars) / 100;
        }

        public int waitingOf(String resource, int age) {
            return resource.equals("oil") ? oilWaiting.get(age - 1) : waiting.get(age - 1);
        }

        public int shareOf(String resource, int age) {
            return resource.equals("oil") ? oilShare.get(age - 1) : share.get(age - 1);
        }

        public long mostOf(String resource, int age) {
            return resource.equals("oil") ? oilMost.get(age - 1) : most.get(age - 1);
        }

        /** Percent more damage in the next battle for ending a treaty that would have lasted so many milliseconds longer. */
        public int broken(long left) {
            return left <= 0 ? 0 : (int) Math.min(brokenMost, Math.max(1, left / 60_000 / brokenMinutes));
        }
    }

    public static final class AwardDef {
        public int beaten;
        public int crowns;
    }

    /** Loadouts, detachments in each of them, kinds of troops in each of those, and the share of the room for ground troops that one detachment can take. */
    public static final class DetachmentsDef {
        public int era;
        public int sets;
        public int each;
        public int kinds;
        public int percent;
    }

    public static final class NamedDef {
        public String id;
        public String name;
    }

    /** Something that is counted but needs no store: Crowns, Rubies, Supplies and trade goods. */
    public static final class CurrencyDef {
        public String id;
        public String name;
        public boolean good;
    }

    public static final class EraDef {
        public int id;
        public String name;
        /** What a town of this era has for others: the unit in which victories over it are counted. */
        public TreeMap<String, Long> bounty;
        /** What a goal of the day pays in this era: the unit in which chests and prizes are counted. */
        public TreeMap<String, Long> wage;
        /** What a single Crown buys of whatever is missing. */
        public TreeMap<String, Long> crown;
    }

    public static final class StartDef {
        public TreeMap<String, Long> resources;
        public List<PlacedDef> buildings;
    }

    public static final class PlacedDef {
        public String type;
        public int level;
        public int x;
        public int y;
        public int turn;
        /** It is being upgraded. Never in the content, only when a town is looked at or attacked. */
        public boolean busy;
        /** It stands on a road to the Town Center at home. Only in a War Base, which has no roads of its own. */
        public boolean linked;
        /** It is put up for the first time: level 1 is not there yet. */
        public boolean begun;
        /** In the campaign: whoever lives there has built it in their own way, and it only looks like one of ours. */
        public String outpost = "";
    }

    /** What a building of the campaign is that no player can have. */
    public static final class OutpostDef {
        public String id;
        public List<String> traits;
        public BuildingLevel has;
    }

    public static final class BuildingDef {
        private static final int UNFINISHED = 5;

        /** Wonders: the tactic they lend to every battle, how many percent slower attackers are around them, and what they give back to defenders around them, by age. */
        public String power = "";
        public int stalls;
        public int stallReach;
        public List<Integer> tends = new ArrayList<>();
        public int tendReach;
        public int tendMs;
        /** What can be fetched from them once a day, by age: a resource, a currency, "goods", "national", "mercenary",
         * "bloom" (so many minutes) or "wonders". Of what is counted up to {@code dailyMore} more, by chance. */
        public TreeMap<String, List<Integer>> daily = new TreeMap<>();
        public int dailyMore;
        public int giftSeconds;
        /** The Eiffel Tower: a Peace Treaty of so many hours, for nothing, and after so many days the next one. */
        public int truceHours;
        public int truceDays;
        /** Who comes when it has fallen. */
        public List<CrewDef> avengers = new ArrayList<>();
        public String id;
        public String name;
        public String category;
        public String info;
        public int size;
        public List<String> tags = new ArrayList<>();
        /** What it is for whoever hits some things harder than others: see UnitLevel.against. */
        public List<String> traits = new ArrayList<>();
        public List<Integer> maxByEra;
        public List<BuildingLevel> levels;
        /** The seconds that the first one takes, the second and so on; the last number is for all others. Empty: they all take what the first level says. */
        public List<Integer> first = new ArrayList<>();
        /** Wonders only: a town can have one of each group. */
        public int group;
        /** A building that must stand before this one can be placed, or empty. */
        public String needs = "";
        /** What must have been learned, as a kind of growth, before one can be placed, or empty. */
        public String asks = "";
        /** What it adds to the growth of the town once it stands. */
        public List<TraitDef> gives = new ArrayList<>();
        /** Whoever has learned it gets more out of it next to one of these, or within so many tiles of one. */
        public String beside = "";
        public int within;
        /** Strikes everybody within its range at once. */
        public boolean pulses;
        /** Takes aim at whoever is farthest away. */
        public boolean farthest;
        /** Only strikes a quarter of the circle around it. */
        public boolean cone;
        /** A wall that lets the town's own people through. */
        public boolean opens;
        /** A trap that brings down drones as well. */
        public boolean downs;
        /** By how many tenths of a percent its blows hurt whoever carries that mark more. */
        public TreeMap<String, Integer> harder = new TreeMap<>();
        /** How many citizens a job on it takes. */
        public int workers;
        /** It can be turned by quarters to the left. Seen from above it then stands at the bottom, on the right, at the top or on the left of its court. */
        public boolean turns;
        /** What it can take in each age of its town, if that has nothing to do with its level. */
        public List<Integer> hpByAge = new ArrayList<>();
        /** Tiles of its square on which it does not stand, row by row, as long as it is not turned. Other buildings can. */
        public List<Integer> court = new ArrayList<>();
        /** It stands in every new town as a ruin, without a level, until somebody repairs it. */
        public boolean ruin;
        /** Other names, each from a level on. */
        public List<LaterDef> later = new ArrayList<>();

        /** What it could take when it is put up for the first time if it were done, where that is not the same as at level 1. */
        public int begunHp;

        /** What it can take in a town of that age, before anything is added. What nobody has finished yet, level 0 or a Wonder that lacks a stage, takes a fifth. */
        public int hpAt(int level, int era) {
            int whole = !hpByAge.isEmpty() ? hpByAge.get(Math.min(era, hpByAge.size()) - 1) : level == 0 && begunHp > 0 ? begunHp : at(Math.max(1, level)).hp;
            return level == 0 || category.equals("wonder") && level < levels.size() ? whole / UNFINISHED : whole;
        }

        /** The highest level this age knows, 0 for none. */
        public int top(int era) {
            int best = 0;
            while (best < levels.size() && levels.get(best).era <= era) {
                best++;
            }
            return best;
        }

        /** What it is called at that level. */
        public String called(int level) {
            String best = name;
            for (LaterDef l : later) {
                best = level >= l.level ? l.name : best;
            }
            return best;
        }

        /** Whether it stands on this tile of its square. */
        public boolean covers(int turn, int dx, int dy) {
            for (int i = 0; i < turn; i++) { // back to how it lies before it is turned
                int before = dx;
                dx = dy;
                dy = size - 1 - before;
            }
            return !court.contains(dy * size + dx);
        }

        public BuildingLevel at(int level) {
            return levels.get(level - 1);
        }

        public boolean is(String tag) {
            return tags.contains(tag);
        }
    }

    public static final class LaterDef {
        public int level;
        public String name;
    }

    public static final class BuildingLevel {
        public int era;
        public int hp;
        public int seconds;
        /** Citizens for this work; 0: as many as the building says. */
        public int workers;
        public TreeMap<String, Long> cost = new TreeMap<>();
        /** What can be paid for it instead, if the player likes that better: food for walls. Empty where there is only one price. */
        public TreeMap<String, Long> otherCost = new TreeMap<>();
        public TreeMap<String, Long> stores = new TreeMap<>();
        public String produces = "";
        public long ratePerHour;
        public long holds;
        public String facility = "";
        public int capacity;
        /** Room for the army, that of the Barracks and that of the Factory together. */
        public int army;
        /** So many troops or tactics can wait here to be made. */
        public int queue;
        public int citizens;
        /** By how many hitpoints and how much damage it makes these troops better, those of a nation by themselves: "soldier" and "soldier:rome". */
        public TreeMap<String, List<Integer>> skilled = new TreeMap<>();
        /** Up to which level it teaches these troops. */
        public TreeMap<String, Integer> teaches = new TreeMap<>();
        public int damage;
        /** So much more damage as long as a general of the town is there and well. */
        public int led;
        public int periodMs;
        public int range;
        public int minRange;
        public int flightMs;
        public int splash;
        public int scatter;
        /** Who comes out of it. The Parliament tells only how many and how good they are: it takes a law to call them. */
        public String guard = "";
        public int guardCount;
        /** How good they are. */
        public int guardLevel;
        /** So many come out together, one if nothing is said; the first of them so long after they have seen somebody, the others after periodMs each. */
        public int guardWave;
        public int guardFirstMs;
        /** They come out once only, one after the other, when somebody is so near to the walls. 0: again and again. */
        public int guardOnce;
        /** Whom it reaches: all, ground, or with helicopters as well ground+hover and air+hover. */
        public String aims = "all";
        /** The player level a town must have reached before this level can be begun. */
        public int playerLevel;
        /** What the finished work adds to the XP of the town. */
        public int xp;
        /** Room for troops sent by allies. */
        public int guests;
        /** So many troop tactics that allies may give for the War Base. */
        public int guestTactics;
        /** Room for what is won in a world war, for each resource. */
        public long warLoot;
        public long warOil;
        public int warRubies;
        /** Places for artifacts or councilors, in each of the two wings, and room for those without a place. */
        public int seats;
        public int spare;
        /** How many coalitions can be formed for one war. */
        public int coalitions;
        /** Attackers are so many percent slower where a trap has sprung, or over the rubble of a wall. */
        public int slow;
        public int slowMs;
        /** A trap that calls out the defenders of every building within that range. */
        public int alert;
        /** A trap that draws attackers within that range to itself for a while. */
        public int lure;
        public int lureMs;
        /** It waits until all who have come are worth so much, and so much sooner it can be seen that it will. */
        public int threat;
        public int warns;
        /** Whoever is slowed strikes so many percent less hard. */
        public int dulls;
        /** Whoever is called out strikes so many percent more often, and is so many percent faster, for that time. */
        public int alertRate;
        public int alertSpeed;
        public int alertMs;
        /** What it costs to set a trap again that has gone off. */
        public TreeMap<String, Long> rearm = new TreeMap<>();
        /** What a shipment brings. */
        public long ships;
        /** What it asks for that. */
        public TreeMap<String, Long> shipsFor = new TreeMap<>();
        /** Room for trade goods. */
        public int goodsRoom;
        /** The largest deposit of food or gold, and of oil. */
        public long vault;
        public long vaultOil;
        /** Speed-ups count so many percent more. */
        public int speeds;
    }

    /** Those around a general: how many, and at which of his levels each of them is a level better than before. */
    public static final class RetinueDef {
        public String unit;
        public int count;
        public int level;
        public List<Integer> rises = new ArrayList<>();

        public int levelAt(int general) {
            int now = level;
            for (int n : rises) {
                now += n <= general ? 1 : 0;
            }
            return now;
        }
    }

    public static final class UnitDef {
        public String id;
        public String name;
        public String info;
        public int era;
        /** What it is for whoever hits some things harder than others: see UnitLevel.against. */
        public List<String> traits = new ArrayList<>();
        public int space;
        public String prefer;
        public int speed;
        public int range;
        public int periodMs;
        /** So long after a strike has begun a blow by hand is felt, and the load of a plane is down. A shot has a time of its own, see shotAt. */
        public int blowMs;
        public int splash;
        public boolean heals;
        /** The kind of troops whose place it takes among those who defend a War Base, or empty: a nation has its own for them. */
        public String defends = "";
        public int trainSeconds;
        public String facility;
        /** A hall it does not come from, or a troop that it resembles: whatever makes those better makes it better as well; or empty. */
        public String kin = "";
        /** Hired, or here only because somebody has called for it: the laws about the army beside the detachments do not mean it. */
        public boolean called;
        public boolean trainable;
        /** Members of an alliance can donate it to each other. */
        public boolean donated;
        /** Goes over walls; only what aims at the air can hit it. */
        public boolean flies;
        /** A helicopter: it flies, but is no plane. Only what aims at such can hit it. */
        public boolean hovers;
        /** all, ground or air, and from hoverFrom on helicopters as well, if it is not 0: see aimsAt. */
        public String aims = "all";
        public int hoverFrom;
        /** It comes down without a sound: of those who defend a town only Generals get up for it. */
        public boolean unheard;
        /** Rides alone and is never used up. */
        public boolean general;
        /** Who comes out right after a general who defends a town, if somebody has learned that; the second ones, if there is a better lesson, instead of the first. */
        public List<RetinueDef> retinue = new ArrayList<>();
        /** Leads a detachment and is never used up either. */
        public boolean commander;
        /** Slips over walls. */
        public boolean sneaks;
        /** Two tiles wide or more: the edges of houses are in its way. */
        public boolean wide;
        /** Slow to run: an Assault Rally makes it faster by less. */
        public boolean heavy;
        /** Rides or drives. */
        public boolean mounted;
        /** Whatever it hits takes so many percent more for a while. */
        public int marks;
        /** Whom it carries, and how many. */
        public String cargo = "";
        public int cargoCount;
        /** Drops them and flies home. */
        public boolean leaves;
        /** Others of the army, of so much room altogether, can get down from it, so far away from it at most. */
        public int brings;
        public int drops;
        /** Lets others out again and again: who, how many at once and at most at the same time, how long until the first and from one time to the next, and how near its target has to be. */
        public String lets = "";
        public int wave;
        public int waveMost;
        public int waveMs;
        public int waveReach;
        /** Hears a rally better than others. */
        public boolean ultra;
        /** Made to break walls. */
        public boolean rams;
        /** How somebody goes about it: see the fields with the same names in BattleRecord.UnitStat. */
        public boolean stolid;
        public boolean sighted;
        public boolean looks;
        public boolean lobs;
        public boolean bombards;
        public boolean cone;
        public boolean rooted;
        /** What makes defenders faster does nothing for them. */
        public boolean unhurried;
        public boolean intercepts;
        public int minRange;
        public int strip;
        public int volley;
        public int volleyWide;
        public boolean twice;
        public int bombsFrom;
        public String quarry = "";
        public int quarryReach;
        public int gunRange;
        public int gunMs;
        public boolean plane;
        public int bombs;
        public int runs;
        public int strafe;
        /** How long after its work a plane can be sent again. */
        public int restMs;
        /** A building that it has hit works at half its pace for so long. */
        public int stallMs;
        public List<UnitLevel> levels;

        /** The level of those it lets out. */
        public int letsAt(int level) {
            int now = 1;
            for (int n = 1; n <= level; n++) {
                now = at(n).letsLevel > 0 ? at(n).letsLevel : now;
            }
            return now;
        }

        public int waveFirstAt(int level) {
            int now = 0;
            for (int n = 1; n <= level; n++) {
                now = at(n).waveFirstMs > 0 ? at(n).waveFirstMs : now;
            }
            return now;
        }

        /** How well a general can do what only he can do in a battle. */
        public int artAt(int level) {
            int now = 1;
            for (int n = 1; n <= level; n++) {
                now = at(n).art > 0 ? at(n).art : now;
            }
            return now;
        }

        public UnitLevel at(int level) {
            return levels.get(level - 1);
        }

        /** The highest level this age knows, the first one if it knows none. */
        public int top(int era) {
            int best = 1;
            while (best < levels.size() && levels.get(best).era <= era) {
                best++;
            }
            return best;
        }

        /** In thousandths of a tile a second: levels say only what they change, here and in what follows. */
        public int speedAt(int level) {
            int now = speed;
            for (int n = 1; n <= level; n++) {
                now = at(n).speed > 0 ? at(n).speed : now;
            }
            return now;
        }

        /** What this level needs of the room for troops. */
        public int spaceAt(int level) {
            int now = space;
            for (int n = 1; n <= level; n++) {
                now = at(n).space > 0 ? at(n).space : now;
            }
            return now;
        }

        public int trainSecondsAt(int level) {
            int now = trainSeconds;
            for (int n = 1; n <= level; n++) {
                now = at(n).trainSeconds > 0 ? at(n).trainSeconds : now;
            }
            return now;
        }

        public int periodAt(int level) {
            int now = periodMs;
            for (int n = 1; n <= level; n++) {
                now = at(n).periodMs > 0 ? at(n).periodMs : now;
            }
            return now;
        }

        public int rangeAt(int level) {
            int now = range;
            for (int n = 1; n <= level; n++) {
                now = at(n).range > 0 ? at(n).range : now;
            }
            return now;
        }

        /** What it fires at that level, or null if it strikes by hand. */
        public ShotDef shotAt(int level) {
            ShotDef now = null;
            for (int n = 1; n <= level; n++) {
                now = at(n).shot != null ? at(n).shot : now;
            }
            return now;
        }

        /** What its hits do beside the damage at that level, or null. */
        public PinDef pinsAt(int level) {
            PinDef now = null;
            for (int n = 1; n <= level; n++) {
                now = at(n).pins != null ? at(n).pins : now;
            }
            return now;
        }

        /** Whom it reaches at that level. */
        public String aimsAt(int level) {
            return hoverFrom > 0 && level >= hoverFrom && !aims.equals("all") ? aims + "+hover" : aims;
        }

        /** Whom it hits harder or less at that level. */
        public TreeMap<String, Integer> againstAt(int level) {
            TreeMap<String, Integer> now = new TreeMap<>();
            for (int n = 1; n <= level; n++) {
                now = at(n).against != null ? at(n).against : now;
            }
            return now;
        }
    }

    public static final class UnitLevel {
        /** Every age has a name of its own for the same kind of troops. */
        public String name = "";
        /** The first age that knows it. */
        public int era;
        public int hp;
        public int damage;
        /** Only where they are not what they were at the level before: see the functions of UnitDef. */
        public int speed;
        public int space;
        public int trainSeconds;
        public int periodMs;
        public int range;
        public int letsLevel;
        public int waveFirstMs;
        /** What a blow counts against whoever carries that mark, in percent. Null if nothing has changed since the level before, and so with the two below. */
        public TreeMap<String, Integer> against;
        public ShotDef shot;
        public PinDef pins;
        /** Whoever rams: what a blow on a wall is worth from this level on, and how far around it the first one is felt, in thousandths of a tile. */
        public int charge;
        public int chargeReach;
        /** The shots of defenses hurt so many percent less, whatever else helps against them. */
        public int spared;
        /** A general who defends a town goes at so many percent of his pace; 0 for as ever. */
        public int homePace;
        /** What it has for buildings instead of its usual weapon, and what it fires beside that one when it attacks; null for nothing. */
        public WeaponDef rockets;
        public WeaponDef cannon;
        /** From here on a general can do what only he can do in a battle this well; 0 for as before. */
        public int art;
        public TreeMap<String, Long> cost = new TreeMap<>();
        public TreeMap<String, Long> researchCost = new TreeMap<>();
        public int researchSeconds;
        public int researchLevel;
        /** What the finished upgrade adds to the XP of the town. */
        public int xp;
    }

    /** A second weapon: the fields with the same names in UnitDef and UnitLevel, and the unit whose shots it fires. */
    public static final class WeaponDef {
        public String like;
        public int damage;
        public int periodMs;
        public int range;
        public int splash;
        public ShotDef shot;
        public TreeMap<String, Integer> against = new TreeMap<>();
    }

    /** When a shot leaves and when it is there, counted from the beginning of the strike. How far it has to go does not matter. */
    public static final class ShotDef {
        public int leavesMs;
        public int landsMs;
    }

    /** Whoever is hit does so many percent less damage and is so many percent slower for a while. */
    public static final class PinDef {
        public int damage;
        public int speed;
        public int ms;
    }

    public static final class TacticDef {
        public String id;
        public String name;
        public String info;
        public int era;
        /** Its levels are known from these ages on. If it has none, or no school for them, the age of the town says which one counts. */
        public List<Integer> eras = new ArrayList<>();
        /** The level its house must have before it can be used. */
        public int house;
        /** The last level of its house at which it can be had, 0 for all of them. */
        public int houseTo;
        /** mend, damage, lock, shelter, betray, rush or troops: see BattleRecord.TacticSlot, whose fields have the same names. */
        public String kind;
        /** Troops only: who comes. Nobody can train these; they are found. */
        public String unit = "";
        /** Can be put into the War Base of an ally. */
        public boolean donated;
        public int radius;
        /** One value for each level, here and below. */
        public List<Integer> amounts;
        public List<Integer> others = new ArrayList<>();
        public List<Integer> lows = new ArrayList<>();
        /** For those who hear a rally better than others; and how much more often everybody strikes. */
        public List<Integer> ultras = new ArrayList<>();
        public List<Integer> rates = new ArrayList<>();
        /** Troops only: who else comes, and how many. Or who joins the general who does this. */
        public String also = "";
        public int alsoCount;
        /** Only this general can do it, around himself, once this kind has been learned; empty for everybody else's tactics. Its levels are those of his art: see UnitLevel. */
        public String general = "";
        public String learned = "";
        /** How far it reaches, if that is not the same at every level. */
        public List<Integer> radii = new ArrayList<>();
        /** When he does it by himself if he defends a town, and when he can do it again; 0 for never. */
        public int aloneMs;
        public int againMs;
        public List<Integer> paces = new ArrayList<>();
        /** Milliseconds. */
        public List<Integer> lasts = new ArrayList<>();
        /** How often it strikes or heals, if that is not the same at every level. */
        public List<Integer> times = new ArrayList<>();
        /** How good those are who come. */
        public List<Integer> unitLevels = new ArrayList<>();
        /** Troops only: who comes along with them. */
        public List<CrewDef> crew = new ArrayList<>();
        /** Troops only: whoever comes only flies like the others. What a town has learned or hung up for those by name does not help them, only what is there for their whole hall. */
        public boolean apart;
        /** Percent of the damage that whatever resists tactics feels. */
        public int resisted;
        /** The wide circle in which the other amount of damage is felt. */
        public int wide;
        /** So much for every defender in the circle, again and again for that time. */
        public int stings;
        public int stingMs;
        /** It begins so much later. */
        public int laterMs;
        /** It cannot be used before so much of the battle has gone by. */
        public int waitMs;
        /** Defenders so near go for whoever it has put there. */
        public int draws;
        public int pulses;
        public int everyMs;
        public int trainSeconds;
        public String facility;
        public int space;
        public List<TreeMap<String, Long>> costs;
    }

    public static final class CrewDef {
        public String unit;
        public int count;
        public int level;
        /** Whose unique unit it is, or empty. */
        public String nation = "";
    }

    public static final class NationDef {
        public String id;
        public String name;
        public String info;
        /** What the lasting bonus acts on, and by how much: -20 makes it a fifth less. Of the words that only nations have, see VillageRules. */
        public String bonus;
        public int percent;
        public String bonusInfo;
        /** What else it gives, beside the lasting bonus. */
        public List<GiftDef> gifts = new ArrayList<>();
        public SpecialDef special;
    }

    /** One more thing that a nation gives. It counts like everything a town has grown into, and may grow with the ages. */
    public static final class GiftDef {
        /** One of the kinds of growth, or one that only nations have: see VillageRules.gift. */
        public String kind;
        public int amount;
        /** So much more after every so many ages from the first with nations on; 0 for never. */
        public int more;
        public int every;
        /** And no more than this in all; 0 for no limit. */
        public int most;
        /** {0} is the amount in this age. */
        public String info;
    }

    /** What a nation trains instead of a common unit. Values are percent of that unit's. */
    public static final class SpecialDef {
        public String replaces;
        /** One for each level of the unit it replaces. */
        public List<String> names;
        public String info;
        /** What it is at each of them: hitpoints, damage, period and range, and its shot if that is another. The rest is that of the unit it replaces. */
        public List<UnitLevel> levels;
        /** The same for those who defend a War Base. */
        public List<UnitLevel> post;
    }

    public static final class MissionDef {
        public String id;
        public String name;
        public String campaign;
        public String text;
        public int era;
        /** Whose town it is, or empty. */
        public String nation = "";
        /** One of these has to be won before. */
        public List<String> requires = new ArrayList<>();
        public List<PlacedDef> layout;
        /** All there is. What an attack leaves behind waits for the next one. */
        public TreeMap<String, Long> loot;
        /** What the whole map brings, once every stop of it is won. */
        public TreeMap<String, Long> mapReward;
    }

    public static final class BotDef {
        public String id;
        public String name;
        public int era;
        public List<PlacedDef> layout;
        public TreeMap<String, Long> loot;
    }

    public static final class QuestDef {
        public String id;
        /** Empty for some. A name that comes again in a later age is counted: this is the how manieth time, 0 without a name. */
        public String name = "";
        public int step;
        /** With gaps: 0 for what it is about, 1 for the number, 2 for the level. */
        public String text;
        public String of = "";
        /** What is looked at (see Agenda), and which building, troop or technology if it is about one. */
        public String stat;
        public String about = "";
        public int target;
        public int level;
        public int era;
        public boolean guide;
        /** Part of the story of its age. Main quests come one after the other. */
        public boolean main;
        /** The quest that has to be claimed first, or empty. */
        public String follows = "";
        /** What the councilor of the age says about it. */
        public String says = "";
        public TreeMap<String, Long> reward;
        public TreeMap<String, Integer> items = new TreeMap<>();
    }

    public static final class ChapterDef {
        public int era;
        public String councilor;
        /** Said before the first main quest is done, and after the last one. */
        public String greets;
        public String parts;
    }

    /** A topic of the Encyclopedia, and the age in which towns first have to do with it. */
    public static final class TopicDef {
        public String id;
        public String name;
        public int era;
        public List<PageDef> pages;
    }

    public static final class PageDef {
        public String id;
        public String name;
        /** With gaps for the numbers, which come from the rest of the content. */
        public String info;
        public List<Integer> numbers;
    }

    /** Counted over the whole life of a town. Each of its tiers pays once. */
    public static final class AchievementDef {
        public String id;
        public String name;
        public String text;
        /** What is counted. */
        public String stat;
        /** For what has to happen in a row: the counter of the row that runs now. */
        public String run = "";
        public int era;
        public List<Long> targets;
        /** Crowns for each tier. */
        public List<Integer> purse;
    }

    /** A step of the ladder of raiders. */
    public static final class LeagueDef {
        public int id;
        public String name;
        public int rating;
        /** For every raid won. */
        public TreeMap<String, Long> bonus;
        /** What the league boat offers. One of these can be taken. */
        public List<RewardDef> boat;
    }

    /** Alliances and world war. The server decides; the client only shows it. */
    /** A people of barbarians. */
    public static final class BandDef {
        public String name;
    }

    public static final class AllianceDef {
        public int era;
        /** Who comes to a World War if no other alliance does. */
        public List<BandDef> bands;
        public TreeMap<String, Long> foundingCost;
        /** For the first alliance that somebody is ever in, joined or founded. */
        public TreeMap<String, Long> firstGift;
        public int members;
        /** Experience needed for each level. */
        public List<Long> levels;
        /** One for each level. */
        public List<PerkDef> perks;
        public int askMinutes;
        /** So many troops one member can donate for one request. */
        public int donorMost;
        /** So long a request for troops is open, however many have been donated for it. */
        public int callHours;
        public List<Integer> warSizes;
        public int warAttacks;
        /** Alliance Medals: how much percent of a member's Medals counts, for the ten strongest, the next ten and so on. */
        public List<Integer> medalShares;
        /** How many ready-made calls there are for the alliance's board; their words belong to the client. */
        public int shouts;
        public List<DivisionDef> divisions;
        public TournamentDef tournament;
        /** What can be carried off from a War Base, in percent of the bounty of its age, and how much of that lies in its stores. */
        public int warBooty;
        public int warStored;
        /** What a War Base is worth in the end to whoever has won a star there, by its strength; how much percent of that a win, a draw and a loss bring, and how many Rubies. */
        public List<SpoilDef> warLoot;
        public TreeMap<String, Integer> warShares;
        public TreeMap<String, Integer> warRubies;
        /** The Glory a World War is about grows by so much for everybody in it, besides their age; and how much percent of it a result brings. */
        public int gloryMember;
        public TreeMap<String, Integer> glory;
        /** Alliance XP for the first win against a War Base, by its age. */
        public List<Integer> xpFirst;
        /** More of it from this share of all stars on: percent, XP. */
        public List<List<Integer>> xpShares;
        public int xpWin;
        /** How many of each kind of a nation's unique unit the Command Post sends out in a world war. */
        public TreeMap<String, Integer> warGuards;

        public int levelFor(long experience) {
            int level = 1;
            while (level < levels.size() && levels.get(level) <= experience) {
                level++;
            }
            return level;
        }

        /** Everything an alliance of this level adds of one kind. */
        public int perk(int level, String kind) {
            int total = 0;
            for (PerkDef p : perks) {
                if (p.level <= level && p.kind.equals(kind)) {
                    total += p.amount;
                }
            }
            return total;
        }
    }

    /** As much food as gold, and oil. */
    public static final class SpoilDef {
        public long gold;
        public long oil;
    }

    /** A step of the ladder of alliances. */
    public static final class DivisionDef {
        public String name;
        /** The Glory at which each of its stars begins. */
        public List<Integer> stars;
    }

    /** From an age, or a number of Medals, on. */
    public static final class TierDef {
        public int from;
        public RewardDef brings;
    }

    /** What every level of something gives, all in all. */
    public static final class RisingDef {
        public String kind;
        public List<Integer> levels;
    }

    /** The Tournament of Glory: a place on the ladder has to be defended. */
    public static final class TournamentDef {
        /** In each division. */
        public int stars;
        /** How many seasons a gauntlet lasts. */
        public int gauntlet;
        /** With more stars than {@code low} the glory falls by {@code fall} of them at its end, otherwise to so much above the beginning of the division. */
        public int fall;
        public int low;
        public int above;
        /** Whoever has reached fewer new stars than this goes down a division. */
        public int leastStars;
        /** From this many wins in a row on a win gives double glory, but for the part that every win brings. */
        public int streak;
        public int always;
        /** After so many days without a World War the glory falls to where the division begins. */
        public int idleDays;
        /** By division and by star; and then by the age of the town that claims it. */
        public List<List<List<TierDef>>> rewards;
    }

    public static final class PerkDef {
        public int level;
        public String name;
        public String kind;
        public int amount;
        public String info;
    }

    /** What is learned, found and made. Every ladder in here ends with the last age, so a new age carries all of them on. */
    public static final class GrowthDef {
        public List<KindDef> kinds;
        public List<FieldDef> fields;
        public List<SubjectDef> subjects;
        /** What the levels of technologies, skills and directives cost: see SubjectDef.ladder. */
        public List<List<LessonDef>> ladders;
        public List<FindDef> finds;
        /** The best quality of a councilor. */
        public int rankMost;
        public RestDef rest;
        /** So many General Upgrade Manuals raise a general from one level to the next. */
        public List<ManualsDef> manuals;
        public List<CommanderDef> commanders;
    }

    /** Something that growth can change. */
    /** How long generals rest who come back with no hitpoints left; with some of them it is less. */
    public static final class RestDef {
        public int attackSeconds;
        public int defenceSeconds;
        /** Those who take another time, after an attack and after they have defended the town. */
        public TreeMap<String, Integer> own = new TreeMap<>();
        /** The first general who is trained for an attack costs nothing, the second the price of the level, and from the third on each costs so many times as much. */
        public int thirdPrice;
        /** Whoever does not want to wait pays the Crowns for the time that is left, divided by this. */
        public int crownsPart;
    }

    public static final class ManualsDef {
        /** From this level on. */
        public int from;
        public int count;
    }

    public static final class KindDef {
        public String id;
        /** What it does, in words: {0} is the amount, {1} the name of what it is about. */
        public String name;
        public String of = "";
        /** attack, defence or economy. */
        public String side;
        /** What teaches it, and which buildings give it just by standing. Both are looked up when the game data are read. */
        public List<GainDef> taught = new ArrayList<>();
        public List<String> built = new ArrayList<>();
        /** What a munition can give is about whoever carries it, and has a word of its own: see VerbDef. Looked up as well; empty for everything else. */
        public String worn = "";
        public String word = "";
    }

    /** A field of the Library, or a master of the University. */
    public static final class FieldDef {
        public String id;
        public String name;
        public String title;
        public String school;
        /** Masters only: the study they belong to. */
        public String study;
        /** Another building without which nothing of it can be learned, or empty. */
        public String building;
    }

    /** What a level of a subject gives: this one, or every single one if it is 0. */
    public static final class GainDef {
        public String kind;
        /** Tenths of a percent, or of a thing. */
        public int tenths;
        public int level;
        /** From this level on every further one gives {@code later} instead; 0 if all give the same. */
        public int turn;
        public int later;
        /** Whose it is. Looked up when the game data are read. */
        public String subject = "";
    }

    /** A technology of the Library, a skill of the University, or a directive for drones. */
    public static final class SubjectDef {
        public String id;
        /** Empty for most skills: what they give says enough. */
        public String name;
        public String of = "";
        /** The building in which it is taught. */
        public String school;
        public String field;
        /** The age of its first level. */
        public int era;
        public int most;
        /** Which of the ladders of growth says what its levels cost. */
        public int ladder;
        /** What its first level is paid with. */
        public String pays;
        /** How far other subjects must be, or one of them if any is enough. */
        public TreeMap<String, Integer> roots = new TreeMap<>();
        public boolean any;
        /** What some of its later levels ask for besides. */
        public List<AskDef> later = new ArrayList<>();
        /** It crowns a field. */
        public boolean last;
        /** How many citizens help as long as it is studied. */
        public int citizens;
        /** Its place in the tree of a master. */
        public int x;
        public int y;
        public List<GainDef> gives = new ArrayList<>();
    }

    /** For this level another subject must be known so far. */
    public static final class AskDef {
        public int level;
        public String subject;
        public int known;
    }

    /** One level of something that is learned. Many subjects share the same row of them. */
    public static final class LessonDef {
        /** The level its house must have, and the age that level belongs to. */
        public int house;
        public int era;
        public TreeMap<String, Long> cost = new TreeMap<>();
        public int seconds;
        public int xp;
    }

    public static final class TraitDef {
        public String kind;
        public int amount;
        /** A wonder gives so much more once somebody has learned how to use it. */
        public int more;
        /** It reaches so many tiles around the middle of the wonder; 0 for the whole town. */
        public int near;
    }

    /** An artifact for the Museum, or a councilor for the Council Chambers. */
    public static final class FindDef {
        public String id;
        public String name;
        public String house;
        /** What a councilor can take care of in a Committee. Empty for an artifact. */
        public String duty;
        /** The type of an artifact, and the hall it belongs to: home or war. Empty for a councilor. */
        public String type;
        public String hall;
        /** There is a Mythical version of this artifact. It gives everything that is named here, the other one all but the last. */
        public boolean mythical;
        /** What a Legendary artifact gives in its hall: one benefit more with every star. Those of other artifacts are drawn by chance. */
        public List<String> home;
        public List<String> war;
        /** What a level of a Legendary artifact costs beside Blueprints; empty for all others, whose type says it. */
        public String pays = "";
        /** What a councilor gives in each chamber. */
        public List<BoonDef> atHome = new ArrayList<>();
        public List<BoonDef> atWar = new ArrayList<>();
    }

    /** What a councilor or a Committee gives, in percent by quality: nothing as long as it is 0. A bonus of a Committee has one amount for all. */
    public static final class BoonDef {
        public String benefit;
        public List<Integer> amounts;
    }

    /** A benefit of councilors and Committees, and the kinds of growth it is made of: all of them get as much as it says. */
    public static final class AidDef {
        public String id;
        public List<String> kinds;
    }

    public static final class MuseumDef {
        public List<TypeDef> types;
        public List<BenefitDef> benefits;
        /** The levels of the Museum that open a place in the Showcase of each hall. */
        public List<Integer> showcaseAt;
        /** So many arrangements of artifacts are kept for each hall. */
        public int loadouts;
        /** Mysterious Fragments for an artifact, how many can be crafted at once, and what these cost together. The same in Crowns. */
        public int craft;
        public int many;
        public int manyCost;
        public int craftCrowns;
        public int manyCrowns;
        /** So often in a hundred it is one for the World War Hall. */
        public int warOdds;
        /** So many Mysterious Fragments can be bought at once, and what they cost. */
        public int fragments;
        public int fragmentsCrowns;
        /** Odds of the stars an artifact begins with, and of the tiers of its benefits, when it is crafted and when one is drawn again. */
        public List<Integer> starOdds;
        public List<Integer> tierOdds;
        public List<Integer> rerollOdds;
        public int rerollCrowns;
        /** What the second star asks for, the third one and so on. */
        public List<UnlockDef> unlocks;
        /** What the second level of a benefit costs, the third one and so on. */
        public List<PolishDef> levels;
        /** What an artifact is sold for, and what a Legendary or Mythical one brings instead. */
        public List<SaleDef> sells;
        public List<RareSaleDef> sellsRare;
        /** Room in the storage, and more of it: the price, how much it is, and how often it can be had. */
        public int room;
        public int roomCrowns;
        public int roomEach;
        public int roomMost;
        /** Mysterious Fragments for a battle, by its stars; and how many of a hundred come from a town one age below, or from one of a later age. */
        public List<Integer> won;
        public int wonBelow;
        public int wonAbove;
        public int chestCrowns;
        public int chestHours;
        /** The wonders that send such chests. */
        public List<String> senders;
        /** The Museum Resource Chest holds one of these. */
        public List<RewardDef> chest;
    }

    /** A type of artifacts. */
    public static final class TypeDef {
        public String id;
        public String name;
        /** What a level of a benefit costs beside Blueprints. */
        public String pays;
        /** The levels of the Museum that open its exhibits, in the Main Hall and in the World War Hall. */
        public List<Integer> homeAt;
        public List<Integer> warAt;
        /** What can be drawn for them. Empty where nobody can craft one. */
        public List<String> homePool;
        public List<String> warPool;
    }

    /** What an artifact can give, and the first age in which that is of any use. */
    public static final class BenefitDef {
        public String kind;
        /** What the first level gives in percent, by tier. The last two are those of Legendary and Mythical artifacts. Every level adds one. */
        public List<Integer> bases;
        public int era;
        /** So many who come, and no percent. */
        public boolean counted;
    }

    /** What a level of a benefit costs: so many Blueprints, and so much food or gold, or instead so much oil. */
    public static final class PolishDef {
        public long plain;
        public long oil;
        public int blueprints;
    }

    /** What an artifact brings: so many tenths for every level of its open benefits, times the number for its stars. */
    public static final class SaleDef {
        public String id;
        public int level;
        public List<Integer> stars;
    }

    /** What a Legendary or Mythical one brings: so much, and so many hundredths for every point that its benefits give and for every level of the open ones. */
    public static final class RareSaleDef {
        public String id;
        public int least;
        public int point;
        public int level;
    }

    public static final class UnlockDef {
        public TreeMap<String, Long> cost = new TreeMap<>();
        public int seconds;
    }

    /** An artifact that lies in the inventory until somebody takes it into the Museum: any of this type and hall. */
    public static final class PieceDef {
        public String hall;
        /** Empty: any that can be crafted. */
        public String type;
        public int rank;
    }

    public static final class CouncilDef {
        public List<NamedDef> duties;
        public List<AidDef> benefits;
        public List<CommitteeDef> committees;
        /** The ways to recruit councilors. The first one costs nothing. */
        public List<InviteDef> recruits;
        /** How often in a hundred fusion brings the next quality, for each quality; and after how many fusions one of it comes for nothing. */
        public List<Integer> better;
        public int giftAfter;
        /** Whoever has at least this quality can be exchanged for so many hours, each time for more Crowns. */
        public int exchangeFrom;
        public int exchangeHours;
        public List<Integer> exchangeCrowns;
        /** The last time there are so many to choose from. */
        public int exchangeOffers;
        /** What goes off by itself where a tower or a decoy falls: the damage by the age of the attacker, one value for all ages. */
        public List<CastDef> casts;
        /** Crowns for everybody who comes for the first time, by quality. */
        public List<Integer> welcome;
        public List<MilestoneDef> milestones;
    }

    /** A way to recruit councilors: for nothing so many times a day, or for Crowns, and then several at once as well. */
    public static final class CastDef {
        /** tower or decoy. */
        public String who;
        public List<Integer> amounts;
        public int radius;
        /** Whatever resists tactics feels only so many percent. */
        public int resisted;
    }

    public static final class InviteDef {
        public String id;
        public int perDay;
        public int crowns;
        public int many;
        public int manyCrowns;
        /** How often each quality comes. */
        public List<Integer> odds;
    }

    /** Councilors who work together. It asks for its head and for councilors with certain duties in the same chamber. */
    public static final class CommitteeDef {
        public String id;
        public String name;
        /** The chamber, home or war. */
        public String wing;
        /** The councilor without whom there is no such Committee. */
        public String head;
        public List<String> duties;
        /** One for each duty that is taken care of, in this order. */
        public List<BoonDef> gives;
        /** When all of them are: as much as the lowest quality among the members says. */
        public BoonDef capstone;
    }

    /** For so many councilors who ever came, the same ones counted every time. */
    public static final class MilestoneDef {
        public int count;
        /** So many councilors come with it, as if they were recruited for Crowns. */
        public int cards;
        public RewardDef brings;
    }

    /** What is made in the Manufactory. Lists of numbers have one for each of its levels. */
    public static final class ManufactoryDef {
        /** So many pieces of a material or a component are made at a time. */
        public int batch;
        /** Slots for materials, and how many pieces one of them holds. */
        public List<Integer> production;
        public int holds;
        /** Slots for components, and how many batches of a kind one order can be about. */
        public List<Integer> assembly;
        public int orderMost;
        /** How many munitions a town can keep. */
        public int piecesMost;
        /** Percent of all materials that come back out of a munition. */
        public int salvage;
        /** Attackers with so many stars who destroy it: percent of what waits in its slots that is lost, and that they carry off. */
        public int lootStars;
        public int lootLost;
        public int lootWon;
        public List<MaterialDef> materials;
        public List<ComponentDef> components;
        public List<MunitionDef> munitions;
        public List<VerbDef> verbs;
        public List<WearerDef> wearers;
    }

    public static final class MaterialDef {
        public String id;
        /** For a batch. */
        public int minutes;
        public int crowns;
        /** The level of the Manufactory that knows how to make it. */
        public int level;
        /** Nobody can steal it, and it does not come back out of a munition. */
        public boolean rare;
    }

    public static final class ComponentDef {
        public String id;
        /** For a batch, and so are the ingredients. */
        public int minutes;
        public int level;
        public TreeMap<String, Long> ingredients;
    }

    public static final class MunitionDef {
        public String id;
        public String name;
        public String info;
        /** The level of the Manufactory that knows how to make it. */
        public int level;
        /** Troops and defensive buildings that can carry it. */
        public List<String> fits;
        /** The level each of them must have, in the same order. */
        public List<Integer> fitsFrom;
        /** One for each level; whoever carries it has those of all levels until there. The kind is a word of VerbDef. */
        public List<GainDef> gives;
        /** What each level takes, materials and components. */
        public List<TreeMap<String, Long>> recipes;
    }

    /** One of the words for what munitions give, and which kind of growth it is, without the name of whoever carries it. Empty where it does nothing. */
    public static final class VerbDef {
        public String id;
        /** The law on munitions makes it stronger. */
        public boolean plain;
        public String troop;
        /** For a plane that only drops others. */
        public String carrier;
        /** For a building that shoots, and for one that sends out defenders. */
        public String gun;
        public String house;
    }

    /** Whoever can carry munitions. */
    public static final class WearerDef {
        public String id;
        /** troop, carrier, gun or house: which kind a word of VerbDef is for him. */
        public String role;
        /** Whose level opens the second place, and which level that is. */
        public String like;
        public int second;
    }

    /** Whoever leads a detachment, and what every tenth level adds: detachment:x for all in it, own:x for the commander alone. */
    public static final class CommanderDef {
        public String unit;
        public List<BuffDef> gives;
    }

    public static final class BuffDef {
        public int level;
        public String kind;
        public int amount;
    }

    /** The drone of the Drone Factory: with an attack it goes where it is sent, over its own town it flies to and fro. */
    public static final class DronesDef {
        public List<DirectiveDef> directives;
        /** So many of them take turns, in an attack and over one's own town. */
        public int carries;
        public int gapMs;
        /** One for each level of the Drone Factory. */
        public List<Integer> radius;
        public List<Integer> watchRadius;
        public int speed;
        public int watchSpeed;
        /** Oil for one flight in an attack, for each level of the Drone Factory. */
        public List<Integer> fuel;
        /** The same for the hitpoints it has there. */
        public List<Integer> hp;
        /** Seconds between two orders to fly, for each level of the Drone Factory. */
        public List<Integer> pauses;
        public int restSeconds;
    }

    public static final class DirectiveDef {
        public String id;
        public String name;
        /** attack or defence. */
        public String side;
        /** own or foe (troops), houses (of defenders), traps, buildings, or one type of building. */
        public String on;
        /** Only some of the troops: factory, mounted, general, planes or ground. */
        public String only = "";
        /** The level that comes with the Drone Factory, 0 for none. The others are taught in it. */
        public int first;
        /** Comes in chests instead, see ItemDef.directive, and only for attacks: its levels are its rarities, and every flight takes one charge. */
        public boolean charged;
        public List<DirectiveLevel> levels;

        public DirectiveLevel at(int level) {
            return levels.get(Math.max(1, Math.min(level, levels.size())) - 1);
        }
    }

    /** What it does: see BattleRecord.DirectiveStat. */
    public static final class DirectiveLevel {
        public String info;
        public int lastsMs;
        public int damage;
        public int rate;
        public int speed;
        public int reach;
        public int heal;
        public int weaken;
        public int hide;
        public int cap;
        public int thorns;
        public int mends;
        public int leastMs;
        public boolean steady;
        public boolean locks;
        public boolean guarded;
        public boolean sees;
        /** So many change sides each time, and how much more damage they do then, in percent. */
        public int turns;
        public int turned;
        /** They strike so much farther, or less far. */
        public int tiles;
        /** It shows traps to the attacker. */
        public boolean shows;
        /** So often again while it lasts. */
        public int everyMs;
        /** So many battles, if it is one that comes in chests. */
        public int charges;
    }

    // ------------------------------------------------------------------ laws, help, blessings

    /** What an alliance decides together. A law counts for every member who has a Parliament. */
    public static final class LawsDef {
        /** The last level of a law, and the level it must have before the next ones of its branch can begin. */
        public int most;
        public int nextAt;
        public List<NamedDef> branches;
        public List<LawDef> laws;
        /** Research Points of one contribution, and how often a lucky one can count. */
        public int each;
        public List<Integer> times;
        /** By level of the Parliament: how many contributions in a hundred count that often. */
        public List<List<Integer>> odds;
        /** By age: what a contribution of a hundred percent costs. */
        public List<TreeMap<String, Long>> amounts;
        /** Thousandths of that for the first contribution of a day, the second and so on; and those of oil. */
        public List<Integer> shares;
        public List<Integer> oilShares;
        /** The price of those that follow. */
        public List<Integer> crowns;
    }

    public static final class LawDef {
        public String id;
        public String name;
        public String branch;
        /** food, gold or oil; empty when any of them will do. */
        public String pays;
        /** The laws that open this one. */
        public List<String> after;
        /** Research Points for each level. */
        public List<Integer> points;
        public List<RisingDef> gives;
    }

    /** What allies can do about waiting times, by level of the law. */
    public static final class HelpDef {
        public List<Integer> minutes;
        public List<Integer> helpers;
        public List<Integer> waitHours;
    }

    /** A blessing, a peace treaty, a speed-up, a manual, a chest or whatever else lies in the inventory. */
    public static final class ItemDef {
        public String id;
        public String name;
        /** So many minutes long. */
        public int works;
        /** Or as long as the town has not attacked, or has not been attacked, so many times. */
        public int attacks;
        public int defences;
        public String info;
        public List<TraitDef> gives;
        /** The level of the Temple that knows this blessing, and what it asks for; 0 if it comes from elsewhere. */
        public int temple;
        public TreeMap<String, Long> price = new TreeMap<>();
        /** What must have been learned, as a kind of growth, before the Temple gives it, or empty. */
        public String asks = "";
        /** any, building or study: what is done so many minutes earlier. */
        public String speeds = "";
        public int minutes;
        /** wall or general: what is raised by a level. */
        public String manual = "";
        /** A chest holds one of these. */
        public List<RewardDef> chest = new ArrayList<>();
        /** A delivery: a chest with always the same in it, which waits for a little room in the stores. */
        public boolean shipment;
        /** By chance it brings up to so many percent more or less than it says. */
        public int spread;
        /** What it looks like, if that is not a picture of its own. */
        public String sign = "";
        /** The building of an event that it becomes. */
        public String builds = "";
        /** The way of recruiting from which a councilor comes. */
        public String invites = "";
        /** The artifact that it becomes. */
        public PieceDef piece;
        /** One charge of this directive, in that rarity. */
        public String directive = "";
        public int rarity;
    }

    /** Who brings chests to the town. */
    public static final class EmissaryDef {
        /** The chest for each age, empty where there is none. */
        public List<String> ages;
        /** The first building of this age is answered with the first of the visits. */
        public int era;
        public List<VisitDef> visits;
    }

    /** So many minutes after the chest before it was opened. */
    public static final class VisitDef {
        public int minutes;
        public String brings;
    }

    // ------------------------------------------------------------------ the living town

    public static final class LandDef {
        public List<WildDef> groups;
        public List<ThingDef> things;
        /** What lies on the first, the second and every further new piece of land. Some of it is a building. */
        public List<TreeMap<String, Integer>> pieces;
        public RoadsDef roads;
        /** What gets dearer with every one that a town has: the price of the first, the second and so on. The last one stays. */
        public TreeMap<String, List<TreeMap<String, Long>>> rising;
        /** What lies on the land of a new town. */
        public List<LiesDef> start;
    }

    /** How often something comes, and how much of it there can be. Lists have a value for every age. */
    public static final class WildDef {
        public String id;
        /** Seconds, and up to so many more, by chance. */
        public List<Integer> every;
        public int spread;
        public List<Integer> most;
    }

    /** Work for a citizen on the land: game, finds, trees and rocks, camps; and what a building of the same id gives. */
    public static final class ThingDef {
        public String id;
        public String name;
        public String info;
        /** Empty for what belongs to a building. */
        public String group;
        public int era;
        public int until;
        /** How often it comes, compared with the others of its group. */
        public int weight;
        /** The same while more game comes because of a blessing. */
        public int blessed;
        /** Never more of it at once; 0 if it does not matter. */
        public int most;
        /** 0 for both: it is there at once. */
        public int workers;
        public int seconds;
        /** Other times in the first ages, if there are any. */
        public List<Integer> soon = new ArrayList<>();
        /** How often one can come back to it, and for buildings how many seconds it rests, by age. */
        public int uses;
        public List<Integer> rest = new ArrayList<>();
        /** food, gold, oil or crowns, and how much of it in each age; one value if it is the same in all of them. */
        public String pays;
        public List<Long> amounts;
        /** Every visit pays up to so many percent more or less than that. */
        public int varies;
        /** What comes of the ruins themselves with the last visit. */
        public TreeMap<String, Long> sells = new TreeMap<>();
        /** What has to be paid. */
        public TreeMap<String, Long> fee = new TreeMap<>();
        /** So many trade goods, all of one kind. */
        public int goods;
        /** A trade good that may come along: how often in a hundred, and from how many to how many, by age or in all of them. */
        public String good = "";
        public List<Integer> chance = new ArrayList<>();
        public List<Integer> least = new ArrayList<>();
        public List<Integer> more = new ArrayList<>();
        public long crowns;
        /** Armies for the Mercenary Camp: which, and how many. */
        public String army = "";
        public int armies;
    }

    /** Lists have a value for every level that roads can have. */
    public static final class RoadsDef {
        /** Gold in an hour for each connected piece. */
        public List<Long> toll;
        /** And as much gold as lies on a piece at most. */
        public List<Long> most;
        /** Percent more of both for each building on it. */
        public int each;
        /** And so many more hitpoints of the Town Center, by the level of the roads. */
        public List<Integer> health;
    }

    public static final class LiesDef {
        public String kind;
        public int x;
        public int y;
    }

    /** The Storehouse, shipments, the Vault and the Archive. */
    public static final class DepotDef {
        public List<TradeDef> trades;
        /** Trade goods that everybody finds, and those that a nation is known for. */
        public List<String> common;
        public TreeMap<String, String> national;
        /** How long it takes to get a deposit out of the Vault. */
        public int outSeconds;
        /** Percent, for each day; and as much as it can become. */
        public int interest;
        public int interestMost;
        /** A shipment brings up to so many percent more or less than its building says. */
        public int shipSpread;
        /** One from the inventory is opened only if there is room for so much of what it brings. */
        public int shipRoom;
        /** What lies in a new Archive. */
        public TreeMap<String, Integer> archiveGift;
        /** So many manuals raise a piece of a wall, by its level. */
        public List<Integer> wallManuals;
        /** Trade goods that troops may bring home from a battle they win against another town. */
        public List<WinDef> wins;
        /** From the campaign they bring so many common ones, if they win so many stars or more. */
        public int missionGoods;
        public int missionStars;
    }

    public static final class TradeDef {
        public long crowns;
        public int goods;
        public int national;
    }

    /** With so many stars: how often in a hundred it comes, and from how many to how many, by age. */
    public static final class WinDef {
        public int stars;
        /** Empty for what the beaten nation is known for. */
        public String good;
        public List<Integer> chance;
        public List<Integer> least;
        public List<Integer> more;
    }

    /** What Crowns can do about time, and what else they buy. */
    public static final class HasteDef {
        /** Crowns for so many seconds, in straight lines from step to step. The last seconds are free. */
        public List<RateDef> steps;
        public int free;
        /** The same for so much food, gold or oil. */
        public TreeMap<String, List<RateDef>> buys;
        /** For one trade good. */
        public TreeMap<String, Long> goods;
        /** For one of what does not cost whole Crowns, in tenths. */
        public TreeMap<String, Long> tenths;
        /** A second place for lessons in one house. */
        public long desk;
        /** From this age on those who fell last can be trained again together. */
        public int retrainEra;
        public List<TreatyDef> treaties;
    }

    public static final class RateDef {
        public long of;
        public long crowns;
    }

    public static final class TreatyDef {
        public int days;
        public long crowns;
        /** Days until another one can be signed. */
        public int wait;
    }

    // ------------------------------------------------------------------ expeditions, trade, coalitions

    /** What an expedition, an event, a trade or a season brings. */
    public static final class RewardDef {
        /** Percent of what a goal of the day pays in one's own age. */
        public int share;
        public TreeMap<String, Long> loot = new TreeMap<>();
        /** So many trade goods, drawn by chance: common ones, and such as a nation is known for. */
        public int goods;
        public int national;
        /** Blessings, peace treaties and troop tactics. */
        public TreeMap<String, Integer> items = new TreeMap<>();
    }

    public static final class ExpeditionsDef {
        public List<PortDef> ports;
        /** The level of the Dock that opens each slot. */
        public List<Integer> slotAt;
        public int offerHours;
        public int nextCrowns;
        /** From this level of the Dock on a general can come along. */
        public int generalAt;
        /** One of these comes back with a general, by the level of the Dock that knows the port. */
        public List<List<FindingDef>> chests;
    }

    /** Hundredths: so much, and so much more for each level of the general. */
    public static final class FindingDef {
        public String what;
        /** Hundredths, whoever it is; and more for each level of the general. */
        public int plain;
        public int each;
        public int weight;
        /** Only for a general of this level. */
        public int from;
    }

    public static final class PortDef {
        public String id;
        public String name;
        public int dock;
        public int hours;
        public RewardDef brings;
    }

    /** Friends for a single World War, paid in trade goods. */
    public static final class CoalitionDef {
        public String id;
        public String name;
        /** attack or defence. */
        public String side;
        public String unit;
        /** The level of the Embassy that knows them. */
        public int house;
        public List<FriendDef> levels;
        /** What else they do in a World War. */
        public List<RisingDef> gives;
        public String info;
    }

    /** A level of a coalition: what it takes to learn it, how many come, and what they ask for each time. */
    public static final class FriendDef {
        public int era;
        public TreeMap<String, Long> cost = new TreeMap<>();
        public int seconds;
        public int xp;
        public int count;
        public TreeMap<String, Long> goods;
    }

    /** Marco Polo: in town for some days out of every few. */
    public static final class MerchantDef {
        public int era;
        public int every;
        public int stays;
        public List<OfferDef> offers;
    }

    public static final class OfferDef {
        public String id;
        public long rubies;
        public RewardDef brings;
    }

    // ------------------------------------------------------------------ what begins anew every day

    public static final class DailyDef {
        public List<DailyGoalDef> goals;
        /** At this hour, UTC, they are replaced by new ones. */
        public int goalHour;
        /** For all goals of a day: one of these. */
        public List<RewardDef> chests;
        /** How long after the last one the next league boat arrives. */
        public int boatHours;
        public VictoryDef victory;
        public StrikesDef strikes;
    }

    /** One of the nine goals of a day. Lists have a value for every age. */
    public static final class DailyGoalDef {
        public String id;
        public String name;
        public String text;
        /** The counter it looks at. */
        public String stat;
        public int era;
        /** The last age that has it. */
        public int until;
        public List<Long> targets;
        /** What it is paid in, and how much. */
        public List<String> wages;
        public List<Long> rewards;
    }

    /** Stars against other players fill the Victory Chest. */
    public static final class VictoryDef {
        public int stars;
        /** So long after it was opened no star counts. */
        public int hours;
        /** By the Medals one has. */
        public List<TierDef> chests;
    }

    /** Battles against a copy of another town: a few every day, and no troops are lost. */
    public static final class StrikesDef {
        public int era;
        public int most;
        /** Crowns for one more on the same day, and for another one. */
        public List<Long> more;
        /** Percent of what a barbarian town of one's own age holds. */
        public int loot;
        /** Time to look at the town before the battle. */
        public int seconds;
        public int starsMost;
        /** Stars for a Strike Chest, and what may be in it: one of these. */
        public int chestStars;
        public List<RewardDef> chests;
        /** Sapphires: by age, how often that by the number of stars, and percent of it by how much was destroyed and by how many seconds it took. */
        public List<Integer> sapphires;
        public List<Integer> byStars;
        public List<Integer> byDestruction;
        public List<Integer> bySecond;
        /** For a town in which somebody's Strike won no star. */
        public int perfect;
        /** How many a town can keep. */
        public int sapphireMost;
    }

    // ------------------------------------------------------------------ events and seasons

    public static final class EventsDef {
        public int era;
        public int countdownHours;
        public int claimHours;
        public int groupSize;
        /** What the Event Pass puts on the town while the event lasts. */
        public String passItem;
        public List<EventDef> list;
        public List<EventBuildingDef> buildings;
    }

    /** It comes out of the inventory, stands for some days, and has something to fetch every few hours. */
    public static final class EventBuildingDef {
        public String id;
        public String item;
        public int days;
        public int hours;
        public RewardDef brings;
        /** It holds so many percent of what a goal of the day pays in one's age in this resource, or in gold if the age does not know it yet. */
        public String fills = "";
        public int share;
        /** For each age the army that comes, until the town has so many of it. */
        public List<String> armies = new ArrayList<>();
        public int most;
    }

    /** Chests that come down while an event runs: the first at once, the next ones after so many hours, as long as there are not too many. */
    public static final class DropsDef {
        public String brings;
        public int hours;
        public int most;
    }

    public static final class EventDef {
        public String id;
        public String name;
        public String info;
        /** Events of one lane follow each other; different lanes run side by side. */
        public int lane;
        /** The day it waits for, like 2027-02-14, or empty. */
        public String starts = "";
        /** It does not come back. */
        public boolean once;
        public int days;
        /** The whole alliance works on the goals. */
        public boolean alliance;
        public long passCrowns;
        public DropsDef drops;
        public List<StageDef> stages;
        public List<StepDef> track;
        public List<PlaceDef> places;
        public List<PlaceDef> group;
    }

    public static final class StageDef {
        public String name;
        public int opensHours;
        public List<GoalDef> goals;
        /** For all goals of the stage. */
        public RewardDef chest;
    }

    public static final class GoalDef {
        public String text;
        public String stat;
        public int amount;
        /** Not 0: the amount is counted in this percentage of the bounty of one's own age. */
        public int share;
        /** Reward Points and Leaderboard Points. */
        public int points;
        public int score;
    }

    /** A step of the reward track. */
    public static final class StepDef {
        public int points;
        public RewardDef free;
        public RewardDef paid;
    }

    /** For everybody up to this place who has no better one. */
    public static final class PlaceDef {
        public int place;
        public RewardDef brings;
    }

    /** Recruit a Friend: who may enter somebody's code, how many friends count, and what each of them brings. */
    public static final class RecruitsDef {
        /** From this age on, and so many days after it was founded, a town may enter a code. */
        public int era;
        public int days;
        /** So many friends who still bring something. */
        public int friends;
        /** For a friend who reaches the age. */
        public List<TierDef> rewards;
    }

    public static final class SeasonDef {
        public int days;
        public int claimDays;
        public int era;
        /** An alliance takes part with at least so many members. */
        public int members;
        /** Triumph for each number of stars, against somebody of a higher, the same or a lower age. */
        public List<List<Integer>> attack;
        public List<Integer> attackLost;
        public List<Integer> defence;
        public List<List<Integer>> defenceLost;
        public int warPercent;
        /** From the last to the first. Whoever holds one has the bonuses of those before it as well. */
        public List<RankDef> ranks;
        public List<RankDef> allianceRanks;
    }

    public static final class RankDef {
        public int place;
        public List<TraitDef> gives;
        public RewardDef brings;
    }

    // ------------------------------------------------------------------ looking up

    public LawDef law(String id) {
        return lawById.get(id);
    }

    public ItemDef item(String id) {
        return itemById.get(id);
    }

    /** Null for all other buildings. */
    public EventBuildingDef eventBuilding(String id) {
        return eventBuildingById.get(id);
    }

    public PortDef port(String id) {
        return portById.get(id);
    }

    /** Null for buildings on which there is nothing to pick or to dig. */
    public ThingDef thing(String id) {
        return thingById.get(id);
    }

    public CoalitionDef coalition(String id) {
        return coalitionById.get(id);
    }

    public DirectiveDef directive(String id) {
        return directiveById.get(id);
    }

    /** Null for everybody who does not lead a detachment. */
    public CommanderDef commander(String unit) {
        return commanderById.get(unit);
    }

    /** Food, gold and oil: what is kept in stores and what an attacker can take. */
    public boolean common(String id) {
        for (NamedDef r : resources) {
            if (r.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Null for what no subject, no wonder, no artifact and no councilor can give. */
    public KindDef kind(String id) {
        return kindById.get(id);
    }

    /** Null for directives, which belong to no field. */
    public FieldDef field(String id) {
        return fieldById.get(id);
    }

    public SubjectDef subject(String id) {
        return subjectById.get(id);
    }

    public FindDef find(String id) {
        return findById.get(id);
    }

    public MaterialDef material(String id) {
        return materialById.get(id);
    }

    public ComponentDef component(String id) {
        return componentById.get(id);
    }

    public MunitionDef munition(String id) {
        return munitionById.get(id);
    }

    public VerbDef verb(String id) {
        return verbById.get(id);
    }

    /** Null for everybody who carries no munitions. */
    public WearerDef wearer(String id) {
        return wearerById.get(id);
    }

    /** Which kind of growth this word is for whoever carries the munition. */
    public static String wordOf(VerbDef v, WearerDef w) {
        return w.role.equals("troop") ? v.troop : w.role.equals("gun") ? v.gun : w.role.equals("house") ? v.house : v.carrier;
    }

    public BenefitDef benefit(String kind) {
        return benefitByKind.get(kind);
    }

    /** A benefit of councilors and Committees. */
    public AidDef aid(String id) {
        return aidById.get(id);
    }

    /** Null for what is kept in stores. */
    public CurrencyDef currency(String id) {
        return currencyById.get(id);
    }

    /** Null when the id is unknown: ids arrive from players, so callers must check. */
    public BuildingDef building(String id) {
        return buildingById.get(id);
    }

    public UnitDef unit(String id) {
        return unitById.get(id);
    }

    /** Whether a wonder lends it to every battle, or a general brings it along: nobody trains it, and it is never used up. */
    public boolean lent(String tactic) {
        TacticDef t = tactic(tactic);
        BuildingDef house = t == null ? null : building(t.facility);
        return house != null && (house.power.equals(tactic) || !t.general.isEmpty());
    }

    public TacticDef tactic(String id) {
        return tacticById.get(id);
    }

    public NationDef nation(String id) {
        return nationById.get(id);
    }

    /** What a nation's own troops are instead of these at that level, or null if they are like those of everybody else. */
    public UnitLevel special(String nation, UnitDef u, int level) {
        SpecialDef own = special(nation, u.defends.isEmpty() ? u.id : u.defends);
        return own == null ? null : u.defends.isEmpty() ? own.levels.get(level - 1) : own.post.get(level - 1);
    }

    /** The special unit that stands in for this one in that nation, or null. */
    public SpecialDef special(String nation, String unit) {
        NationDef n = nation(nation);
        return n != null && n.special.replaces.equals(unit) ? n.special : null;
    }

    /** Null for everything that players build as well. */
    public OutpostDef outpost(String id) {
        return outpostById.get(id);
    }

    public MissionDef mission(String id) {
        return missionById.get(id);
    }

    public AchievementDef achievement(String id) {
        for (AchievementDef a : achievements) {
            if (a.id.equals(id)) {
                return a;
            }
        }
        return null;
    }

    public QuestDef quest(String id) {
        return questById.get(id);
    }

    /** Null for the first ages, which nobody tells about. */
    public ChapterDef chapter(int era) {
        for (ChapterDef c : chapters) {
            if (c.era == era) {
                return c;
            }
        }
        return null;
    }

    public LeagueDef league(int rating) {
        LeagueDef best = leagues.get(0);
        for (LeagueDef l : leagues) {
            if (l.rating <= rating) {
                best = l;
            }
        }
        return best;
    }

    private void index() {
        for (CurrencyDef c : currencies) {
            currencyById.put(c.id, c);
        }
        for (BuildingDef b : buildings) {
            buildingById.put(b.id, b);
        }
        for (UnitDef u : units) {
            unitById.put(u.id, u);
        }
        for (TacticDef i : tactics) {
            tacticById.put(i.id, i);
        }
        for (NationDef n : nations) {
            nationById.put(n.id, n);
        }
        for (OutpostDef o : outposts) {
            outpostById.put(o.id, o);
        }
        for (MissionDef m : missions) {
            missionById.put(m.id, m);
        }
        for (QuestDef q : quests) {
            questById.put(q.id, q);
        }
        for (KindDef k : growth.kinds) {
            kindById.put(k.id, k);
        }
        for (FieldDef f : growth.fields) {
            fieldById.put(f.id, f);
        }
        for (SubjectDef s : growth.subjects) {
            subjectById.put(s.id, s);
            for (GainDef g : s.gives) {
                g.subject = s.id;
                kindById.get(g.kind).taught.add(g);
            }
        }
        for (BuildingDef b : buildings) {
            for (TraitDef t : b.gives) {
                kindById.get(t.kind).built.add(b.id);
            }
        }
        for (FindDef f : growth.finds) {
            findById.put(f.id, f);
        }
        for (MaterialDef m : manufactory.materials) {
            materialById.put(m.id, m);
        }
        for (ComponentDef c : manufactory.components) {
            componentById.put(c.id, c);
        }
        for (VerbDef v : manufactory.verbs) {
            verbById.put(v.id, v);
        }
        for (WearerDef w : manufactory.wearers) {
            wearerById.put(w.id, w);
        }
        for (MunitionDef m : manufactory.munitions) {
            munitionById.put(m.id, m);
            for (String who : m.fits) {
                for (GainDef g : m.gives) {
                    String word = wordOf(verb(g.kind), wearer(who));
                    if (!word.isEmpty()) {
                        KindDef k = kindById.get(word + ":" + who);
                        k.worn = who;
                        k.word = word;
                    }
                }
            }
        }
        for (BenefitDef b : museum.benefits) {
            benefitByKind.put(b.kind, b);
        }
        for (AidDef a : council.benefits) {
            aidById.put(a.id, a);
        }
        for (LawDef l : laws.laws) {
            lawById.put(l.id, l);
        }
        for (ItemDef i : items) {
            itemById.put(i.id, i);
        }
        for (EventBuildingDef b : events.buildings) {
            eventBuildingById.put(b.id, b);
        }
        for (PortDef p : expeditions.ports) {
            portById.put(p.id, p);
        }
        for (CoalitionDef c : coalitions) {
            coalitionById.put(c.id, c);
        }
        for (DirectiveDef d : drones.directives) {
            directiveById.put(d.id, d);
        }
        for (CommanderDef c : growth.commanders) {
            commanderById.put(c.unit, c);
        }
        for (ThingDef t : land.things) {
            thingById.put(t.id, t);
        }
    }

    public static Content load(InputStream in) {
        try {
            ObjectMapper mapper = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
            Content c = mapper.readValue(in, Content.class);
            c.index();
            return c;
        } catch (IOException e) {
            throw new UncheckedIOException("content cannot be read", e);
        }
    }

    public static Content loadBundled() {
        return load(Content.class.getResourceAsStream("/astra-content.json"));
    }
}
