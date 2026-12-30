// Written by tools/twin.py from server/core/src/main/java/com/astra/content/Content.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Rules
{
    /// <summary>Game data, read from astra-content.json. Rules live in code, numbers live here.
    /// Field names mirror the JSON and the C# class of the same name.</summary>
    public sealed class Content {
        public string version;
        public RulesDef rules;
        public List<NamedDef> resources;
        public List<CurrencyDef> currencies;
        public List<EraDef> eras;
        public StartDef start;
        public List<BuildingDef> buildings;
        public List<UnitDef> units;
        /// <summary>What somebody is stronger or weaker against. The place of a word here is its bit in the record of a battle.</summary>
        public List<string> traits;
        public List<TacticDef> tactics;
        public List<NationDef> nations;
        public List<OutpostDef> outposts;
        public List<MissionDef> missions;
        public List<BotDef> bots;
        public List<QuestDef> quests;
        /// <summary>Who tells about the main quests of an age.</summary>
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
        /// <summary>What the app explains about each system.</summary>
        public List<TopicDef> encyclopedia;

        private readonly Index<CurrencyDef> currencyById = new();
        private readonly Index<BuildingDef> buildingById = new();
        private readonly Index<UnitDef> unitById = new();
        private readonly Index<TacticDef> tacticById = new();
        private readonly Index<NationDef> nationById = new();
        private readonly Index<OutpostDef> outpostById = new();
        private readonly Index<MissionDef> missionById = new();
        private readonly Index<QuestDef> questById = new();
        private readonly Index<KindDef> kindById = new();
        private readonly Index<FieldDef> fieldById = new();
        private readonly Index<SubjectDef> subjectById = new();
        private readonly Index<FindDef> findById = new();
        private readonly Index<MaterialDef> materialById = new();
        private readonly Index<ComponentDef> componentById = new();
        private readonly Index<MunitionDef> munitionById = new();
        private readonly Index<VerbDef> verbById = new();
        private readonly Index<WearerDef> wearerById = new();
        private readonly Index<BenefitDef> benefitByKind = new();
        private readonly Index<AidDef> aidById = new();
        private readonly Index<LawDef> lawById = new();
        private readonly Index<ItemDef> itemById = new();
        private readonly Index<EventBuildingDef> eventBuildingById = new();
        private readonly Index<PortDef> portById = new();
        private readonly Index<CoalitionDef> coalitionById = new();
        private readonly Index<DirectiveDef> directiveById = new();
        private readonly Index<CommanderDef> commanderById = new();
        private readonly Index<ThingDef> thingById = new();

        public sealed class RulesDef {
            public int gridSize;
            /// <summary>Who comes out of a building once only: how near to its walls an attacker has to be, how long it takes from then until the first one, and from one to the next, in milliseconds;
            /// 0 for all at once. By the building, or by the building and who it is; "" for all others.</summary>
            public Book<List<int>> hosts = new();
            public int margin;
            /// <summary>The ground inside the margin is cut into plots of this many tiles; only owned plots can be built on.</summary>
            public int plotSize;
            public int tickMs;
            public int battleTicks;
            public int baseCitizens;
            public int maxBatch;
            public int deployGap;
            public int wallCost;
            public int climbCost;
            /// <summary>What the price of a wall is made of on the way to a target: see BattleRecord.</summary>
            public int wallRanged;
            public int wallMelee;
            public int wallLeast;
            public int wallMost;
            public BondsDef bonds;
            public RaidDef raid;
            /// <summary>Destroyed shares, in percent, that earn a star each. The Town Center earns another one.</summary>
            public List<int> starShares;
            /// <summary>A building that falls so early earns a star, if there is any other.</summary>
            public int quickSeconds;
            /// <summary>A rally can be called again after so many seconds; it makes everybody so many percent faster, for so long.</summary>
            public int rallySeconds;
            public int rallySpeed;
            public int rallyMs;
            /// <summary>The same for those who hear it better than others, and how many percent less they take, and more they do and how much more often, while they run.</summary>
            public int ultraSpeed;
            public int ultraMs;
            public int ultraCover;
            public int ultraDamage;
            public int ultraRate;
            public int markSeconds;
            public DetachmentsDef detachments;
            /// <summary>Gold for every opponent that is found, by age.</summary>
            public List<int> searchCost;
            /// <summary>Crowns for whoever reaches an age.</summary>
            public List<int> eraCrowns;
            public int battleGraceSeconds;
            public int startRating;
            /// <summary>From this era on a nation can be chosen, and later exchanged for another one.</summary>
            public int nationEra;
            public int nationChangeEra;
            /// <summary>Price of the first change, of the second and so on; the last one stays.</summary>
            public List<Bag> nationChangeCost;
            /// <summary>Plots that belong to every town from the start, and how many more each era allows.</summary>
            public List<int> startLand;
            public List<int> landByEra;
            /// <summary>For putting another wonder in the place of one.</summary>
            public Bag replaceCost;
            public int replaceCitizens;
            /// <summary>Plots nobody can ever clear.</summary>
            public List<int> closedLand;
            public List<Bag> landCost;
            public List<int> landSeconds;
            public List<int> landXp;
            /// <summary>XP from the first player level to the second, and how much more every further one takes.</summary>
            public int levelXp;
            public int levelXpMore;
            /// <summary>Whoever stops a work so soon gets everything back that was paid, and later only this percentage.</summary>
            public int regretSeconds;
            public int regretPercent;

            /// <summary>One for each share, one for the Town Center, one for a quick victory.</summary>
            public int MostStars() {
                return starShares.Count + 2;
            }
        }

        /// <summary>What laws and coalitions do in the middle of a battle. How much it is stands with them only where it grows with their level; percent if nothing else is said.</summary>
        public sealed class BondsDef {
            /// <summary>Below half of the hitpoints, and after a rally: for so long.</summary>
            public int lastMs;
            /// <summary>After a victory star.</summary>
            public int starMs;
            /// <summary>A blow does nothing once in so many milliseconds, and so many of them can be saved up.</summary>
            public int wardMs;
            public int wardMost;
            /// <summary>In tenths of a percent, for every other attacker so near and at most; for every blow taken; for whoever and whatever has been struck down.</summary>
            public int pack;
            public int packReach;
            public int packMost;
            public int grudge;
            public int grudgeMost;
            public int prize;
            public int prizeGuns;
            public int prizeMost;
            /// <summary>Around a commander.</summary>
            public int standardReach;
            /// <summary>The next stronger shot of a defense, and how much stronger it is.</summary>
            public int surgeMs;
            public int surge;
            /// <summary>These traps are ready again after so long.</summary>
            public int rearmMs;
            public List<string> rearms = new();
            /// <summary>Who comes with every wave of defenders, who only with the first, who for a star, who when a Mercenary Camp, a Castle or an APC has fallen, and who out of the woods.</summary>
            public string waveUnit;
            public string firstUnit;
            public string starUnit;
            public string campUnit;
            public string castleUnit;
            public string heirUnit;
            public string raiderUnit;
            /// <summary>How many come out of a fallen Blacksmith, by the troops that its nation has of its own.</summary>
            public Tally smiths = new();
            /// <summary>Out of a House comes one after the other, but there are never more of them on the field at the same time than this.</summary>
            public int militiaMost;
        }

        /// <summary>Attacks on the towns of other players.</summary>
        public sealed class RaidDef {
            /// <summary>Before this age nobody looks for an opponent, and nobody is attacked.</summary>
            public int era;
            /// <summary>Time to look at a town before the battle begins by itself. In the campaign nobody hurries; an offer only does not stay forever.</summary>
            public int scoutSeconds;
            public int campaignSeconds;
            /// <summary>Percent of what lies in the stores that can be taken, and no more than so much of a kind, by the age of the town.</summary>
            public List<int> share;
            public List<int> oilShare;
            public List<long> most;
            public List<long> oilMost;
            /// <summary>Percent of that which is there for an attacker of the same age, of the next one, and so on. The last value stays.</summary>
            public List<int> older;
            /// <summary>Percent of what waits in Farms, Caravans and Oil Wells.</summary>
            public List<int> waiting;
            public List<int> oilWaiting;
            /// <summary>Percent of the loot from wars that is still in the Command Post.</summary>
            public List<int> posted;
            /// <summary>Percent of the trade goods, one at least, and no more than so many.</summary>
            public int goods;
            public int goodsMost;
            /// <summary>Hours of peace after the Town Center, half of the town or all of it has fallen.</summary>
            public int coreHours;
            public int halfHours;
            public int allHours;
            /// <summary>Peace the town is not told of, after an attack that destroyed more than this and none of those.</summary>
            public int quietPercent;
            public int quietHours;
            /// <summary>Peace for a town that has just come into this age.</summary>
            public int newcomerHours;
            /// <summary>A treaty ended for an attack: one percent more damage for so many minutes that were left, one at least, up to so many.</summary>
            public int brokenMinutes;
            public int brokenMost;
            /// <summary>Crowns for the defender, by the number of attackers beaten: the last step that was reached.</summary>
            public List<AwardDef> awards;
            /// <summary>An attack that destroyed more than this uses up the Blessings that protect a town, and the Storage Blessing brings back a part of the loot.</summary>
            public int refundPercent;
            /// <summary>For a victory, in food and gold as much of each, and in oil: by the age of the attacker.</summary>
            public List<long> won;
            public List<long> wonOil;
            /// <summary>That much of it by its stars, for an attacker of a lower, the same and a higher age.</summary>
            public List<List<int>> wonPercent;
            public List<List<int>> wonOilPercent;

            /// <summary>Food or gold for a battle won with so many stars, before anything that makes it more.</summary>
            public long Bounty(string resource, int stars, int mine, int theirs) {
                bool oil = resource == "oil";
                int side = mine < theirs ? 0 : mine == theirs ? 1 : 2;
                return stars == 0 ? 0 : (oil ? wonOil : won)[mine - 1] * (oil ? wonOilPercent : wonPercent)[side][stars] / 100;
            }

            public int WaitingOf(string resource, int age) {
                return resource == "oil" ? oilWaiting[age - 1] : waiting[age - 1];
            }

            public int ShareOf(string resource, int age) {
                return resource == "oil" ? oilShare[age - 1] : share[age - 1];
            }

            public long MostOf(string resource, int age) {
                return resource == "oil" ? oilMost[age - 1] : most[age - 1];
            }

            /// <summary>Percent more damage in the next battle for ending a treaty that would have lasted so many milliseconds longer.</summary>
            public int Broken(long left) {
                return left <= 0 ? 0 : (int)Math.Min(brokenMost, Math.Max(1, left / 60_000 / brokenMinutes));
            }
        }

        public sealed class AwardDef {
            public int beaten;
            public int crowns;
        }

        /// <summary>Loadouts, detachments in each of them, kinds of troops in each of those, and the share of the room for ground troops that one detachment can take.</summary>
        public sealed class DetachmentsDef {
            public int era;
            public int sets;
            public int each;
            public int kinds;
            public int percent;
        }

        public sealed class NamedDef {
            public string id;
            public string name;
        }

        /// <summary>Something that is counted but needs no store: Crowns, Rubies, Supplies and trade goods.</summary>
        public sealed class CurrencyDef {
            public string id;
            public string name;
            public bool good;
        }

        public sealed class EraDef {
            public int id;
            public string name;
            /// <summary>What a town of this era has for others: the unit in which victories over it are counted.</summary>
            public Bag bounty;
            /// <summary>What a goal of the day pays in this era: the unit in which chests and prizes are counted.</summary>
            public Bag wage;
            /// <summary>What a single Crown buys of whatever is missing.</summary>
            public Bag crown;
        }

        public sealed class StartDef {
            public Bag resources;
            public List<PlacedDef> buildings;
        }

        public sealed class PlacedDef {
            public string type;
            public int level;
            public int x;
            public int y;
            public int turn;
            /// <summary>It is being upgraded. Never in the content, only when a town is looked at or attacked.</summary>
            public bool busy;
            /// <summary>It stands on a road to the Town Center at home. Only in a War Base, which has no roads of its own.</summary>
            public bool linked;
            /// <summary>It is put up for the first time: level 1 is not there yet.</summary>
            public bool begun;
            /// <summary>In the campaign: whoever lives there has built it in their own way, and it only looks like one of ours.</summary>
            public string outpost = "";
        }

        /// <summary>What a building of the campaign is that no player can have.</summary>
        public sealed class OutpostDef {
            public string id;
            public List<string> traits;
            public BuildingLevel has;
        }

        public sealed class BuildingDef {
            private const int UNFINISHED = 5;

            /// <summary>Wonders: the tactic they lend to every battle, how many percent slower attackers are around them, and what they give back to defenders around them, by age.</summary>
            public string power = "";
            public int stalls;
            public int stallReach;
            public List<int> tends = new();
            public int tendReach;
            public int tendMs;
            /// <summary>What can be fetched from them once a day, by age: a resource, a currency, "goods", "national", "mercenary",
            /// "bloom" (so many minutes) or "wonders". Of what is counted up to dailyMore more, by chance.</summary>
            public Book<List<int>> daily = new();
            public int dailyMore;
            public int giftSeconds;
            /// <summary>The Eiffel Tower: a Peace Treaty of so many hours, for nothing, and after so many days the next one.</summary>
            public int truceHours;
            public int truceDays;
            /// <summary>Who comes when it has fallen.</summary>
            public List<CrewDef> avengers = new();
            public string id;
            public string name;
            public string category;
            public string info;
            public int size;
            public List<string> tags = new();
            /// <summary>What it is for whoever hits some things harder than others: see UnitLevel.against.</summary>
            public List<string> traits = new();
            public List<int> maxByEra;
            public List<BuildingLevel> levels;
            /// <summary>The seconds that the first one takes, the second and so on; the last number is for all others. Empty: they all take what the first level says.</summary>
            public List<int> first = new();
            /// <summary>Wonders only: a town can have one of each group.</summary>
            public int group;
            /// <summary>A building that must stand before this one can be placed, or empty.</summary>
            public string needs = "";
            /// <summary>What must have been learned, as a kind of growth, before one can be placed, or empty.</summary>
            public string asks = "";
            /// <summary>What it adds to the growth of the town once it stands.</summary>
            public List<TraitDef> gives = new();
            /// <summary>Whoever has learned it gets more out of it next to one of these, or within so many tiles of one.</summary>
            public string beside = "";
            public int within;
            /// <summary>Strikes everybody within its range at once.</summary>
            public bool pulses;
            /// <summary>Takes aim at whoever is farthest away.</summary>
            public bool farthest;
            /// <summary>Only strikes a quarter of the circle around it.</summary>
            public bool cone;
            /// <summary>A wall that lets the town's own people through.</summary>
            public bool opens;
            /// <summary>A trap that brings down drones as well.</summary>
            public bool downs;
            /// <summary>By how many tenths of a percent its blows hurt whoever carries that mark more.</summary>
            public Tally harder = new();
            /// <summary>How many citizens a job on it takes.</summary>
            public int workers;
            /// <summary>It can be turned by quarters to the left. Seen from above it then stands at the bottom, on the right, at the top or on the left of its court.</summary>
            public bool turns;
            /// <summary>What it can take in each age of its town, if that has nothing to do with its level.</summary>
            public List<int> hpByAge = new();
            /// <summary>Tiles of its square on which it does not stand, row by row, as long as it is not turned. Other buildings can.</summary>
            public List<int> court = new();
            /// <summary>It stands in every new town as a ruin, without a level, until somebody repairs it.</summary>
            public bool ruin;
            /// <summary>Other names, each from a level on.</summary>
            public List<LaterDef> later = new();

            /// <summary>What it could take when it is put up for the first time if it were done, where that is not the same as at level 1.</summary>
            public int begunHp;

            /// <summary>What it can take in a town of that age, before anything is added. What nobody has finished yet, level 0 or a Wonder that lacks a stage, takes a fifth.</summary>
            public int HpAt(int level, int era) {
                int whole = hpByAge.Count > 0 ? hpByAge[Math.Min(era, hpByAge.Count) - 1] : level == 0 && begunHp > 0 ? begunHp : At(Math.Max(1, level)).hp;
                return level == 0 || category == "wonder" && level < levels.Count ? whole / UNFINISHED : whole;
            }

            /// <summary>The highest level this age knows, 0 for none.</summary>
            public int Top(int era) {
                int best = 0;
                while (best < levels.Count && levels[best].era <= era) {
                    best++;
                }
                return best;
            }

            /// <summary>What it is called at that level.</summary>
            public string Called(int level) {
                string best = name;
                foreach (LaterDef l in later) {
                    best = level >= l.level ? l.name : best;
                }
                return best;
            }

            /// <summary>Whether it stands on this tile of its square.</summary>
            public bool Covers(int turn, int dx, int dy) {
                for (int i = 0; i < turn; i++) { // back to how it lies before it is turned
                    int before = dx;
                    dx = dy;
                    dy = size - 1 - before;
                }
                return !court.Contains(dy * size + dx);
            }

            public BuildingLevel At(int level) {
                return levels[level - 1];
            }

            public bool Is(string tag) {
                return tags.Contains(tag);
            }
        }

        public sealed class LaterDef {
            public int level;
            public string name;
        }

        public sealed class BuildingLevel {
            public int era;
            public int hp;
            public int seconds;
            /// <summary>Citizens for this work; 0: as many as the building says.</summary>
            public int workers;
            public Bag cost = new();
            /// <summary>What can be paid for it instead, if the player likes that better: food for walls. Empty where there is only one price.</summary>
            public Bag otherCost = new();
            public Bag stores = new();
            public string produces = "";
            public long ratePerHour;
            public long holds;
            public string facility = "";
            public int capacity;
            /// <summary>Room for the army, that of the Barracks and that of the Factory together.</summary>
            public int army;
            /// <summary>So many troops or tactics can wait here to be made.</summary>
            public int queue;
            public int citizens;
            /// <summary>By how many hitpoints and how much damage it makes these troops better, those of a nation by themselves: "soldier" and "soldier:rome".</summary>
            public Book<List<int>> skilled = new();
            /// <summary>Up to which level it teaches these troops.</summary>
            public Tally teaches = new();
            public int damage;
            /// <summary>So much more damage as long as a general of the town is there and well.</summary>
            public int led;
            public int periodMs;
            public int range;
            public int minRange;
            public int flightMs;
            public int splash;
            public int scatter;
            /// <summary>Who comes out of it. The Parliament tells only how many and how good they are: it takes a law to call them.</summary>
            public string guard = "";
            public int guardCount;
            /// <summary>How good they are.</summary>
            public int guardLevel;
            /// <summary>So many come out together, one if nothing is said; the first of them so long after they have seen somebody, the others after periodMs each.</summary>
            public int guardWave;
            public int guardFirstMs;
            /// <summary>They come out once only, one after the other, when somebody is so near to the walls. 0: again and again.</summary>
            public int guardOnce;
            /// <summary>Whom it reaches: all, ground, or with helicopters as well ground+hover and air+hover.</summary>
            public string aims = "all";
            /// <summary>The player level a town must have reached before this level can be begun.</summary>
            public int playerLevel;
            /// <summary>What the finished work adds to the XP of the town.</summary>
            public int xp;
            /// <summary>Room for troops sent by allies.</summary>
            public int guests;
            /// <summary>So many troop tactics that allies may give for the War Base.</summary>
            public int guestTactics;
            /// <summary>Room for what is won in a world war, for each resource.</summary>
            public long warLoot;
            public long warOil;
            public int warRubies;
            /// <summary>Places for artifacts or councilors, in each of the two wings, and room for those without a place.</summary>
            public int seats;
            public int spare;
            /// <summary>How many coalitions can be formed for one war.</summary>
            public int coalitions;
            /// <summary>Attackers are so many percent slower where a trap has sprung, or over the rubble of a wall.</summary>
            public int slow;
            public int slowMs;
            /// <summary>A trap that calls out the defenders of every building within that range.</summary>
            public int alert;
            /// <summary>A trap that draws attackers within that range to itself for a while.</summary>
            public int lure;
            public int lureMs;
            /// <summary>It waits until all who have come are worth so much, and so much sooner it can be seen that it will.</summary>
            public int threat;
            public int warns;
            /// <summary>Whoever is slowed strikes so many percent less hard.</summary>
            public int dulls;
            /// <summary>Whoever is called out strikes so many percent more often, and is so many percent faster, for that time.</summary>
            public int alertRate;
            public int alertSpeed;
            public int alertMs;
            /// <summary>What it costs to set a trap again that has gone off.</summary>
            public Bag rearm = new();
            /// <summary>What a shipment brings.</summary>
            public long ships;
            /// <summary>What it asks for that.</summary>
            public Bag shipsFor = new();
            /// <summary>Room for trade goods.</summary>
            public int goodsRoom;
            /// <summary>The largest deposit of food or gold, and of oil.</summary>
            public long vault;
            public long vaultOil;
            /// <summary>Speed-ups count so many percent more.</summary>
            public int speeds;
        }

        /// <summary>Those around a general: how many, and at which of his levels each of them is a level better than before.</summary>
        public sealed class RetinueDef {
            public string unit;
            public int count;
            public int level;
            public List<int> rises = new();

            public int LevelAt(int general) {
                int now = level;
                foreach (int n in rises) {
                    now += n <= general ? 1 : 0;
                }
                return now;
            }
        }

        public sealed class UnitDef {
            public string id;
            public string name;
            public string info;
            public int era;
            /// <summary>What it is for whoever hits some things harder than others: see UnitLevel.against.</summary>
            public List<string> traits = new();
            public int space;
            public string prefer;
            public int speed;
            public int range;
            public int periodMs;
            /// <summary>So long after a strike has begun a blow by hand is felt, and the load of a plane is down. A shot has a time of its own, see shotAt.</summary>
            public int blowMs;
            public int splash;
            public bool heals;
            /// <summary>The kind of troops whose place it takes among those who defend a War Base, or empty: a nation has its own for them.</summary>
            public string defends = "";
            public int trainSeconds;
            public string facility;
            /// <summary>A hall it does not come from, or a troop that it resembles: whatever makes those better makes it better as well; or empty.</summary>
            public string kin = "";
            /// <summary>Hired, or here only because somebody has called for it: the laws about the army beside the detachments do not mean it.</summary>
            public bool called;
            public bool trainable;
            /// <summary>Members of an alliance can donate it to each other.</summary>
            public bool donated;
            /// <summary>Goes over walls; only what aims at the air can hit it.</summary>
            public bool flies;
            /// <summary>A helicopter: it flies, but is no plane. Only what aims at such can hit it.</summary>
            public bool hovers;
            /// <summary>all, ground or air, and from hoverFrom on helicopters as well, if it is not 0: see aimsAt.</summary>
            public string aims = "all";
            public int hoverFrom;
            /// <summary>It comes down without a sound: of those who defend a town only Generals get up for it.</summary>
            public bool unheard;
            /// <summary>Rides alone and is never used up.</summary>
            public bool general;
            /// <summary>Who comes out right after a general who defends a town, if somebody has learned that; the second ones, if there is a better lesson, instead of the first.</summary>
            public List<RetinueDef> retinue = new();
            /// <summary>Leads a detachment and is never used up either.</summary>
            public bool commander;
            /// <summary>Slips over walls.</summary>
            public bool sneaks;
            /// <summary>Two tiles wide or more: the edges of houses are in its way.</summary>
            public bool wide;
            /// <summary>Slow to run: an Assault Rally makes it faster by less.</summary>
            public bool heavy;
            /// <summary>Rides or drives.</summary>
            public bool mounted;
            /// <summary>Whatever it hits takes so many percent more for a while.</summary>
            public int marks;
            /// <summary>Whom it carries, and how many.</summary>
            public string cargo = "";
            public int cargoCount;
            /// <summary>Drops them and flies home.</summary>
            public bool leaves;
            /// <summary>Others of the army, of so much room altogether, can get down from it, so far away from it at most.</summary>
            public int brings;
            public int drops;
            /// <summary>Lets others out again and again: who, how many at once and at most at the same time, how long until the first and from one time to the next, and how near its target has to be.</summary>
            public string lets = "";
            public int wave;
            public int waveMost;
            public int waveMs;
            public int waveReach;
            /// <summary>Hears a rally better than others.</summary>
            public bool ultra;
            /// <summary>Made to break walls.</summary>
            public bool rams;
            /// <summary>How somebody goes about it: see the fields with the same names in BattleRecord.UnitStat.</summary>
            public bool stolid;
            public bool sighted;
            public bool looks;
            public bool lobs;
            public bool bombards;
            public bool cone;
            public bool rooted;
            /// <summary>What makes defenders faster does nothing for them.</summary>
            public bool unhurried;
            public bool intercepts;
            public int minRange;
            public int strip;
            public int volley;
            public int volleyWide;
            public bool twice;
            public int bombsFrom;
            public string quarry = "";
            public int quarryReach;
            public int gunRange;
            public int gunMs;
            public bool plane;
            public int bombs;
            public int runs;
            public int strafe;
            /// <summary>How long after its work a plane can be sent again.</summary>
            public int restMs;
            /// <summary>A building that it has hit works at half its pace for so long.</summary>
            public int stallMs;
            public List<UnitLevel> levels;

            /// <summary>The level of those it lets out.</summary>
            public int LetsAt(int level) {
                int now = 1;
                for (int n = 1; n <= level; n++) {
                    now = At(n).letsLevel > 0 ? At(n).letsLevel : now;
                }
                return now;
            }

            public int WaveFirstAt(int level) {
                int now = 0;
                for (int n = 1; n <= level; n++) {
                    now = At(n).waveFirstMs > 0 ? At(n).waveFirstMs : now;
                }
                return now;
            }

            /// <summary>How well a general can do what only he can do in a battle.</summary>
            public int ArtAt(int level) {
                int now = 1;
                for (int n = 1; n <= level; n++) {
                    now = At(n).art > 0 ? At(n).art : now;
                }
                return now;
            }

            public UnitLevel At(int level) {
                return levels[level - 1];
            }

            /// <summary>The highest level this age knows, the first one if it knows none.</summary>
            public int Top(int era) {
                int best = 1;
                while (best < levels.Count && levels[best].era <= era) {
                    best++;
                }
                return best;
            }

            /// <summary>In thousandths of a tile a second: levels say only what they change, here and in what follows.</summary>
            public int SpeedAt(int level) {
                int now = speed;
                for (int n = 1; n <= level; n++) {
                    now = At(n).speed > 0 ? At(n).speed : now;
                }
                return now;
            }

            /// <summary>What this level needs of the room for troops.</summary>
            public int SpaceAt(int level) {
                int now = space;
                for (int n = 1; n <= level; n++) {
                    now = At(n).space > 0 ? At(n).space : now;
                }
                return now;
            }

            public int TrainSecondsAt(int level) {
                int now = trainSeconds;
                for (int n = 1; n <= level; n++) {
                    now = At(n).trainSeconds > 0 ? At(n).trainSeconds : now;
                }
                return now;
            }

            public int PeriodAt(int level) {
                int now = periodMs;
                for (int n = 1; n <= level; n++) {
                    now = At(n).periodMs > 0 ? At(n).periodMs : now;
                }
                return now;
            }

            public int RangeAt(int level) {
                int now = range;
                for (int n = 1; n <= level; n++) {
                    now = At(n).range > 0 ? At(n).range : now;
                }
                return now;
            }

            /// <summary>What it fires at that level, or null if it strikes by hand.</summary>
            public ShotDef ShotAt(int level) {
                ShotDef now = null;
                for (int n = 1; n <= level; n++) {
                    now = At(n).shot != null ? At(n).shot : now;
                }
                return now;
            }

            /// <summary>What its hits do beside the damage at that level, or null.</summary>
            public PinDef PinsAt(int level) {
                PinDef now = null;
                for (int n = 1; n <= level; n++) {
                    now = At(n).pins != null ? At(n).pins : now;
                }
                return now;
            }

            /// <summary>Whom it reaches at that level.</summary>
            public string AimsAt(int level) {
                return hoverFrom > 0 && level >= hoverFrom && aims != "all" ? aims + "+hover" : aims;
            }

            /// <summary>Whom it hits harder or less at that level.</summary>
            public Tally AgainstAt(int level) {
                Tally now = new();
                for (int n = 1; n <= level; n++) {
                    now = At(n).against != null ? At(n).against : now;
                }
                return now;
            }
        }

        public sealed class UnitLevel {
            /// <summary>Every age has a name of its own for the same kind of troops.</summary>
            public string name = "";
            /// <summary>The first age that knows it.</summary>
            public int era;
            public int hp;
            public int damage;
            /// <summary>Only where they are not what they were at the level before: see the functions of UnitDef.</summary>
            public int speed;
            public int space;
            public int trainSeconds;
            public int periodMs;
            public int range;
            public int letsLevel;
            public int waveFirstMs;
            /// <summary>What a blow counts against whoever carries that mark, in percent. Null if nothing has changed since the level before, and so with the two below.</summary>
            public Tally against;
            public ShotDef shot;
            public PinDef pins;
            /// <summary>Whoever rams: what a blow on a wall is worth from this level on, and how far around it the first one is felt, in thousandths of a tile.</summary>
            public int charge;
            public int chargeReach;
            /// <summary>The shots of defenses hurt so many percent less, whatever else helps against them.</summary>
            public int spared;
            /// <summary>A general who defends a town goes at so many percent of his pace; 0 for as ever.</summary>
            public int homePace;
            /// <summary>What it has for buildings instead of its usual weapon, and what it fires beside that one when it attacks; null for nothing.</summary>
            public WeaponDef rockets;
            public WeaponDef cannon;
            /// <summary>From here on a general can do what only he can do in a battle this well; 0 for as before.</summary>
            public int art;
            public Bag cost = new();
            public Bag researchCost = new();
            public int researchSeconds;
            public int researchLevel;
            /// <summary>What the finished upgrade adds to the XP of the town.</summary>
            public int xp;
        }

        /// <summary>A second weapon: the fields with the same names in UnitDef and UnitLevel, and the unit whose shots it fires.</summary>
        public sealed class WeaponDef {
            public string like;
            public int damage;
            public int periodMs;
            public int range;
            public int splash;
            public ShotDef shot;
            public Tally against = new();
        }

        /// <summary>When a shot leaves and when it is there, counted from the beginning of the strike. How far it has to go does not matter.</summary>
        public sealed class ShotDef {
            public int leavesMs;
            public int landsMs;
        }

        /// <summary>Whoever is hit does so many percent less damage and is so many percent slower for a while.</summary>
        public sealed class PinDef {
            public int damage;
            public int speed;
            public int ms;
        }

        public sealed class TacticDef {
            public string id;
            public string name;
            public string info;
            public int era;
            /// <summary>Its levels are known from these ages on. If it has none, or no school for them, the age of the town says which one counts.</summary>
            public List<int> eras = new();
            /// <summary>The level its house must have before it can be used.</summary>
            public int house;
            /// <summary>The last level of its house at which it can be had, 0 for all of them.</summary>
            public int houseTo;
            /// <summary>mend, damage, lock, shelter, betray, rush or troops: see BattleRecord.TacticSlot, whose fields have the same names.</summary>
            public string kind;
            /// <summary>Troops only: who comes. Nobody can train these; they are found.</summary>
            public string unit = "";
            /// <summary>Can be put into the War Base of an ally.</summary>
            public bool donated;
            public int radius;
            /// <summary>One value for each level, here and below.</summary>
            public List<int> amounts;
            public List<int> others = new();
            public List<int> lows = new();
            /// <summary>For those who hear a rally better than others; and how much more often everybody strikes.</summary>
            public List<int> ultras = new();
            public List<int> rates = new();
            /// <summary>Troops only: who else comes, and how many. Or who joins the general who does this.</summary>
            public string also = "";
            public int alsoCount;
            /// <summary>Only this general can do it, around himself, once this kind has been learned; empty for everybody else's tactics. Its levels are those of his art: see UnitLevel.</summary>
            public string general = "";
            public string learned = "";
            /// <summary>How far it reaches, if that is not the same at every level.</summary>
            public List<int> radii = new();
            /// <summary>When he does it by himself if he defends a town, and when he can do it again; 0 for never.</summary>
            public int aloneMs;
            public int againMs;
            public List<int> paces = new();
            /// <summary>Milliseconds.</summary>
            public List<int> lasts = new();
            /// <summary>How often it strikes or heals, if that is not the same at every level.</summary>
            public List<int> times = new();
            /// <summary>How good those are who come.</summary>
            public List<int> unitLevels = new();
            /// <summary>Troops only: who comes along with them.</summary>
            public List<CrewDef> crew = new();
            /// <summary>Troops only: whoever comes only flies like the others. What a town has learned or hung up for those by name does not help them, only what is there for their whole hall.</summary>
            public bool apart;
            /// <summary>Percent of the damage that whatever resists tactics feels.</summary>
            public int resisted;
            /// <summary>The wide circle in which the other amount of damage is felt.</summary>
            public int wide;
            /// <summary>So much for every defender in the circle, again and again for that time.</summary>
            public int stings;
            public int stingMs;
            /// <summary>It begins so much later.</summary>
            public int laterMs;
            /// <summary>It cannot be used before so much of the battle has gone by.</summary>
            public int waitMs;
            /// <summary>Defenders so near go for whoever it has put there.</summary>
            public int draws;
            public int pulses;
            public int everyMs;
            public int trainSeconds;
            public string facility;
            public int space;
            public List<Bag> costs;
        }

        public sealed class CrewDef {
            public string unit;
            public int count;
            public int level;
            /// <summary>Whose unique unit it is, or empty.</summary>
            public string nation = "";
        }

        public sealed class NationDef {
            public string id;
            public string name;
            public string info;
            /// <summary>What the lasting bonus acts on, and by how much: -20 makes it a fifth less. Of the words that only nations have, see VillageRules.</summary>
            public string bonus;
            public int percent;
            public string bonusInfo;
            /// <summary>What else it gives, beside the lasting bonus.</summary>
            public List<GiftDef> gifts = new();
            public SpecialDef special;
        }

        /// <summary>One more thing that a nation gives. It counts like everything a town has grown into, and may grow with the ages.</summary>
        public sealed class GiftDef {
            /// <summary>One of the kinds of growth, or one that only nations have: see VillageRules.gift.</summary>
            public string kind;
            public int amount;
            /// <summary>So much more after every so many ages from the first with nations on; 0 for never.</summary>
            public int more;
            public int every;
            /// <summary>And no more than this in all; 0 for no limit.</summary>
            public int most;
            /// <summary>{0} is the amount in this age.</summary>
            public string info;
        }

        /// <summary>What a nation trains instead of a common unit. Values are percent of that unit's.</summary>
        public sealed class SpecialDef {
            public string replaces;
            /// <summary>One for each level of the unit it replaces.</summary>
            public List<string> names;
            public string info;
            /// <summary>What it is at each of them: hitpoints, damage, period and range, and its shot if that is another. The rest is that of the unit it replaces.</summary>
            public List<UnitLevel> levels;
            /// <summary>The same for those who defend a War Base.</summary>
            public List<UnitLevel> post;
        }

        public sealed class MissionDef {
            public string id;
            public string name;
            public string campaign;
            public string text;
            public int era;
            /// <summary>Whose town it is, or empty.</summary>
            public string nation = "";
            /// <summary>One of these has to be won before.</summary>
            public List<string> requires = new();
            public List<PlacedDef> layout;
            /// <summary>All there is. What an attack leaves behind waits for the next one.</summary>
            public Bag loot;
            /// <summary>What the whole map brings, once every stop of it is won.</summary>
            public Bag mapReward;
        }

        public sealed class BotDef {
            public string id;
            public string name;
            public int era;
            public List<PlacedDef> layout;
            public Bag loot;
        }

        public sealed class QuestDef {
            public string id;
            /// <summary>Empty for some. A name that comes again in a later age is counted: this is the how manieth time, 0 without a name.</summary>
            public string name = "";
            public int step;
            /// <summary>With gaps: 0 for what it is about, 1 for the number, 2 for the level.</summary>
            public string text;
            public string of = "";
            /// <summary>What is looked at (see Agenda), and which building, troop or technology if it is about one.</summary>
            public string stat;
            public string about = "";
            public int target;
            public int level;
            public int era;
            public bool guide;
            /// <summary>Part of the story of its age. Main quests come one after the other.</summary>
            public bool main;
            /// <summary>The quest that has to be claimed first, or empty.</summary>
            public string follows = "";
            /// <summary>What the councilor of the age says about it.</summary>
            public string says = "";
            public Bag reward;
            public Tally items = new();
        }

        public sealed class ChapterDef {
            public int era;
            public string councilor;
            /// <summary>Said before the first main quest is done, and after the last one.</summary>
            public string greets;
            public string parts;
        }

        /// <summary>A topic of the Encyclopedia, and the age in which towns first have to do with it.</summary>
        public sealed class TopicDef {
            public string id;
            public string name;
            public int era;
            public List<PageDef> pages;
        }

        public sealed class PageDef {
            public string id;
            public string name;
            /// <summary>With gaps for the numbers, which come from the rest of the content.</summary>
            public string info;
            public List<int> numbers;
        }

        /// <summary>Counted over the whole life of a town. Each of its tiers pays once.</summary>
        public sealed class AchievementDef {
            public string id;
            public string name;
            public string text;
            /// <summary>What is counted.</summary>
            public string stat;
            /// <summary>For what has to happen in a row: the counter of the row that runs now.</summary>
            public string run = "";
            public int era;
            public List<long> targets;
            /// <summary>Crowns for each tier.</summary>
            public List<int> purse;
        }

        /// <summary>A step of the ladder of raiders.</summary>
        public sealed class LeagueDef {
            public int id;
            public string name;
            public int rating;
            /// <summary>For every raid won.</summary>
            public Bag bonus;
            /// <summary>What the league boat offers. One of these can be taken.</summary>
            public List<RewardDef> boat;
        }

        /// <summary>Alliances and world war. The server decides; the client only shows it.</summary>
        /// <summary>A people of barbarians.</summary>
        public sealed class BandDef {
            public string name;
        }

        public sealed class AllianceDef {
            public int era;
            /// <summary>Who comes to a World War if no other alliance does.</summary>
            public List<BandDef> bands;
            public Bag foundingCost;
            /// <summary>For the first alliance that somebody is ever in, joined or founded.</summary>
            public Bag firstGift;
            public int members;
            /// <summary>Experience needed for each level.</summary>
            public List<long> levels;
            /// <summary>One for each level.</summary>
            public List<PerkDef> perks;
            public int askMinutes;
            /// <summary>So many troops one member can donate for one request.</summary>
            public int donorMost;
            /// <summary>So long a request for troops is open, however many have been donated for it.</summary>
            public int callHours;
            public List<int> warSizes;
            public int warAttacks;
            /// <summary>Alliance Medals: how much percent of a member's Medals counts, for the ten strongest, the next ten and so on.</summary>
            public List<int> medalShares;
            /// <summary>How many ready-made calls there are for the alliance's board; their words belong to the client.</summary>
            public int shouts;
            public List<DivisionDef> divisions;
            public TournamentDef tournament;
            /// <summary>What can be carried off from a War Base, in percent of the bounty of its age, and how much of that lies in its stores.</summary>
            public int warBooty;
            public int warStored;
            /// <summary>What a War Base is worth in the end to whoever has won a star there, by its strength; how much percent of that a win, a draw and a loss bring, and how many Rubies.</summary>
            public List<SpoilDef> warLoot;
            public Tally warShares;
            public Tally warRubies;
            /// <summary>The Glory a World War is about grows by so much for everybody in it, besides their age; and how much percent of it a result brings.</summary>
            public int gloryMember;
            public Tally glory;
            /// <summary>Alliance XP for the first win against a War Base, by its age.</summary>
            public List<int> xpFirst;
            /// <summary>More of it from this share of all stars on: percent, XP.</summary>
            public List<List<int>> xpShares;
            public int xpWin;
            /// <summary>How many of each kind of a nation's unique unit the Command Post sends out in a world war.</summary>
            public Tally warGuards;

            public int LevelFor(long experience) {
                int level = 1;
                while (level < levels.Count && levels[level] <= experience) {
                    level++;
                }
                return level;
            }

            /// <summary>Everything an alliance of this level adds of one kind.</summary>
            public int Perk(int level, string kind) {
                int total = 0;
                foreach (PerkDef p in perks) {
                    if (p.level <= level && p.kind == kind) {
                        total += p.amount;
                    }
                }
                return total;
            }
        }

        /// <summary>As much food as gold, and oil.</summary>
        public sealed class SpoilDef {
            public long gold;
            public long oil;
        }

        /// <summary>A step of the ladder of alliances.</summary>
        public sealed class DivisionDef {
            public string name;
            /// <summary>The Glory at which each of its stars begins.</summary>
            public List<int> stars;
        }

        /// <summary>From an age, or a number of Medals, on.</summary>
        public sealed class TierDef {
            public int from;
            public RewardDef brings;
        }

        /// <summary>What every level of something gives, all in all.</summary>
        public sealed class RisingDef {
            public string kind;
            public List<int> levels;
        }

        /// <summary>The Tournament of Glory: a place on the ladder has to be defended.</summary>
        public sealed class TournamentDef {
            /// <summary>In each division.</summary>
            public int stars;
            /// <summary>How many seasons a gauntlet lasts.</summary>
            public int gauntlet;
            /// <summary>With more stars than low the glory falls by fall of them at its end, otherwise to so much above the beginning of the division.</summary>
            public int fall;
            public int low;
            public int above;
            /// <summary>Whoever has reached fewer new stars than this goes down a division.</summary>
            public int leastStars;
            /// <summary>From this many wins in a row on a win gives double glory, but for the part that every win brings.</summary>
            public int streak;
            public int always;
            /// <summary>After so many days without a World War the glory falls to where the division begins.</summary>
            public int idleDays;
            /// <summary>By division and by star; and then by the age of the town that claims it.</summary>
            public List<List<List<TierDef>>> rewards;
        }

        public sealed class PerkDef {
            public int level;
            public string name;
            public string kind;
            public int amount;
            public string info;
        }

        /// <summary>What is learned, found and made. Every ladder in here ends with the last age, so a new age carries all of them on.</summary>
        public sealed class GrowthDef {
            public List<KindDef> kinds;
            public List<FieldDef> fields;
            public List<SubjectDef> subjects;
            /// <summary>What the levels of technologies, skills and directives cost: see SubjectDef.ladder.</summary>
            public List<List<LessonDef>> ladders;
            public List<FindDef> finds;
            /// <summary>The best quality of a councilor.</summary>
            public int rankMost;
            public RestDef rest;
            /// <summary>So many General Upgrade Manuals raise a general from one level to the next.</summary>
            public List<ManualsDef> manuals;
            public List<CommanderDef> commanders;
        }

        /// <summary>Something that growth can change.</summary>
        /// <summary>How long generals rest who come back with no hitpoints left; with some of them it is less.</summary>
        public sealed class RestDef {
            public int attackSeconds;
            public int defenceSeconds;
            /// <summary>Those who take another time, after an attack and after they have defended the town.</summary>
            public Tally own = new();
            /// <summary>The first general who is trained for an attack costs nothing, the second the price of the level, and from the third on each costs so many times as much.</summary>
            public int thirdPrice;
            /// <summary>Whoever does not want to wait pays the Crowns for the time that is left, divided by this.</summary>
            public int crownsPart;
        }

        public sealed class ManualsDef {
            /// <summary>From this level on.</summary>
            public int from;
            public int count;
        }

        public sealed class KindDef {
            public string id;
            /// <summary>What it does, in words: {0} is the amount, {1} the name of what it is about.</summary>
            public string name;
            public string of = "";
            /// <summary>attack, defence or economy.</summary>
            public string side;
            /// <summary>What teaches it, and which buildings give it just by standing. Both are looked up when the game data are read.</summary>
            public List<GainDef> taught = new();
            public List<string> built = new();
            /// <summary>What a munition can give is about whoever carries it, and has a word of its own: see VerbDef. Looked up as well; empty for everything else.</summary>
            public string worn = "";
            public string word = "";
        }

        /// <summary>A field of the Library, or a master of the University.</summary>
        public sealed class FieldDef {
            public string id;
            public string name;
            public string title;
            public string school;
            /// <summary>Masters only: the study they belong to.</summary>
            public string study;
            /// <summary>Another building without which nothing of it can be learned, or empty.</summary>
            public string building;
        }

        /// <summary>What a level of a subject gives: this one, or every single one if it is 0.</summary>
        public sealed class GainDef {
            public string kind;
            /// <summary>Tenths of a percent, or of a thing.</summary>
            public int tenths;
            public int level;
            /// <summary>From this level on every further one gives later instead; 0 if all give the same.</summary>
            public int turn;
            public int later;
            /// <summary>Whose it is. Looked up when the game data are read.</summary>
            public string subject = "";
        }

        /// <summary>A technology of the Library, a skill of the University, or a directive for drones.</summary>
        public sealed class SubjectDef {
            public string id;
            /// <summary>Empty for most skills: what they give says enough.</summary>
            public string name;
            public string of = "";
            /// <summary>The building in which it is taught.</summary>
            public string school;
            public string field;
            /// <summary>The age of its first level.</summary>
            public int era;
            public int most;
            /// <summary>Which of the ladders of growth says what its levels cost.</summary>
            public int ladder;
            /// <summary>What its first level is paid with.</summary>
            public string pays;
            /// <summary>How far other subjects must be, or one of them if any is enough.</summary>
            public Tally roots = new();
            public bool any;
            /// <summary>What some of its later levels ask for besides.</summary>
            public List<AskDef> later = new();
            /// <summary>It crowns a field.</summary>
            public bool last;
            /// <summary>How many citizens help as long as it is studied.</summary>
            public int citizens;
            /// <summary>Its place in the tree of a master.</summary>
            public int x;
            public int y;
            public List<GainDef> gives = new();
        }

        /// <summary>For this level another subject must be known so far.</summary>
        public sealed class AskDef {
            public int level;
            public string subject;
            public int known;
        }

        /// <summary>One level of something that is learned. Many subjects share the same row of them.</summary>
        public sealed class LessonDef {
            /// <summary>The level its house must have, and the age that level belongs to.</summary>
            public int house;
            public int era;
            public Bag cost = new();
            public int seconds;
            public int xp;
        }

        public sealed class TraitDef {
            public string kind;
            public int amount;
            /// <summary>A wonder gives so much more once somebody has learned how to use it.</summary>
            public int more;
            /// <summary>It reaches so many tiles around the middle of the wonder; 0 for the whole town.</summary>
            public int near;
        }

        /// <summary>An artifact for the Museum, or a councilor for the Council Chambers.</summary>
        public sealed class FindDef {
            public string id;
            public string name;
            public string house;
            /// <summary>What a councilor can take care of in a Committee. Empty for an artifact.</summary>
            public string duty;
            /// <summary>The type of an artifact, and the hall it belongs to: home or war. Empty for a councilor.</summary>
            public string type;
            public string hall;
            /// <summary>There is a Mythical version of this artifact. It gives everything that is named here, the other one all but the last.</summary>
            public bool mythical;
            /// <summary>What a Legendary artifact gives in its hall: one benefit more with every star. Those of other artifacts are drawn by chance.</summary>
            public List<string> home;
            public List<string> war;
            /// <summary>What a level of a Legendary artifact costs beside Blueprints; empty for all others, whose type says it.</summary>
            public string pays = "";
            /// <summary>What a councilor gives in each chamber.</summary>
            public List<BoonDef> atHome = new();
            public List<BoonDef> atWar = new();
        }

        /// <summary>What a councilor or a Committee gives, in percent by quality: nothing as long as it is 0. A bonus of a Committee has one amount for all.</summary>
        public sealed class BoonDef {
            public string benefit;
            public List<int> amounts;
        }

        /// <summary>A benefit of councilors and Committees, and the kinds of growth it is made of: all of them get as much as it says.</summary>
        public sealed class AidDef {
            public string id;
            public List<string> kinds;
        }

        public sealed class MuseumDef {
            public List<TypeDef> types;
            public List<BenefitDef> benefits;
            /// <summary>The levels of the Museum that open a place in the Showcase of each hall.</summary>
            public List<int> showcaseAt;
            /// <summary>So many arrangements of artifacts are kept for each hall.</summary>
            public int loadouts;
            /// <summary>Mysterious Fragments for an artifact, how many can be crafted at once, and what these cost together. The same in Crowns.</summary>
            public int craft;
            public int many;
            public int manyCost;
            public int craftCrowns;
            public int manyCrowns;
            /// <summary>So often in a hundred it is one for the World War Hall.</summary>
            public int warOdds;
            /// <summary>So many Mysterious Fragments can be bought at once, and what they cost.</summary>
            public int fragments;
            public int fragmentsCrowns;
            /// <summary>Odds of the stars an artifact begins with, and of the tiers of its benefits, when it is crafted and when one is drawn again.</summary>
            public List<int> starOdds;
            public List<int> tierOdds;
            public List<int> rerollOdds;
            public int rerollCrowns;
            /// <summary>What the second star asks for, the third one and so on.</summary>
            public List<UnlockDef> unlocks;
            /// <summary>What the second level of a benefit costs, the third one and so on.</summary>
            public List<PolishDef> levels;
            /// <summary>What an artifact is sold for, and what a Legendary or Mythical one brings instead.</summary>
            public List<SaleDef> sells;
            public List<RareSaleDef> sellsRare;
            /// <summary>Room in the storage, and more of it: the price, how much it is, and how often it can be had.</summary>
            public int room;
            public int roomCrowns;
            public int roomEach;
            public int roomMost;
            /// <summary>Mysterious Fragments for a battle, by its stars; and how many of a hundred come from a town one age below, or from one of a later age.</summary>
            public List<int> won;
            public int wonBelow;
            public int wonAbove;
            public int chestCrowns;
            public int chestHours;
            /// <summary>The wonders that send such chests.</summary>
            public List<string> senders;
            /// <summary>The Museum Resource Chest holds one of these.</summary>
            public List<RewardDef> chest;
        }

        /// <summary>A type of artifacts.</summary>
        public sealed class TypeDef {
            public string id;
            public string name;
            /// <summary>What a level of a benefit costs beside Blueprints.</summary>
            public string pays;
            /// <summary>The levels of the Museum that open its exhibits, in the Main Hall and in the World War Hall.</summary>
            public List<int> homeAt;
            public List<int> warAt;
            /// <summary>What can be drawn for them. Empty where nobody can craft one.</summary>
            public List<string> homePool;
            public List<string> warPool;
        }

        /// <summary>What an artifact can give, and the first age in which that is of any use.</summary>
        public sealed class BenefitDef {
            public string kind;
            /// <summary>What the first level gives in percent, by tier. The last two are those of Legendary and Mythical artifacts. Every level adds one.</summary>
            public List<int> bases;
            public int era;
            /// <summary>So many who come, and no percent.</summary>
            public bool counted;
        }

        /// <summary>What a level of a benefit costs: so many Blueprints, and so much food or gold, or instead so much oil.</summary>
        public sealed class PolishDef {
            public long plain;
            public long oil;
            public int blueprints;
        }

        /// <summary>What an artifact brings: so many tenths for every level of its open benefits, times the number for its stars.</summary>
        public sealed class SaleDef {
            public string id;
            public int level;
            public List<int> stars;
        }

        /// <summary>What a Legendary or Mythical one brings: so much, and so many hundredths for every point that its benefits give and for every level of the open ones.</summary>
        public sealed class RareSaleDef {
            public string id;
            public int least;
            public int point;
            public int level;
        }

        public sealed class UnlockDef {
            public Bag cost = new();
            public int seconds;
        }

        /// <summary>An artifact that lies in the inventory until somebody takes it into the Museum: any of this type and hall.</summary>
        public sealed class PieceDef {
            public string hall;
            /// <summary>Empty: any that can be crafted.</summary>
            public string type;
            public int rank;
        }

        public sealed class CouncilDef {
            public List<NamedDef> duties;
            public List<AidDef> benefits;
            public List<CommitteeDef> committees;
            /// <summary>The ways to recruit councilors. The first one costs nothing.</summary>
            public List<InviteDef> recruits;
            /// <summary>How often in a hundred fusion brings the next quality, for each quality; and after how many fusions one of it comes for nothing.</summary>
            public List<int> better;
            public int giftAfter;
            /// <summary>Whoever has at least this quality can be exchanged for so many hours, each time for more Crowns.</summary>
            public int exchangeFrom;
            public int exchangeHours;
            public List<int> exchangeCrowns;
            /// <summary>The last time there are so many to choose from.</summary>
            public int exchangeOffers;
            /// <summary>What goes off by itself where a tower or a decoy falls: the damage by the age of the attacker, one value for all ages.</summary>
            public List<CastDef> casts;
            /// <summary>Crowns for everybody who comes for the first time, by quality.</summary>
            public List<int> welcome;
            public List<MilestoneDef> milestones;
        }

        /// <summary>A way to recruit councilors: for nothing so many times a day, or for Crowns, and then several at once as well.</summary>
        public sealed class CastDef {
            /// <summary>tower or decoy.</summary>
            public string who;
            public List<int> amounts;
            public int radius;
            /// <summary>Whatever resists tactics feels only so many percent.</summary>
            public int resisted;
        }

        public sealed class InviteDef {
            public string id;
            public int perDay;
            public int crowns;
            public int many;
            public int manyCrowns;
            /// <summary>How often each quality comes.</summary>
            public List<int> odds;
        }

        /// <summary>Councilors who work together. It asks for its head and for councilors with certain duties in the same chamber.</summary>
        public sealed class CommitteeDef {
            public string id;
            public string name;
            /// <summary>The chamber, home or war.</summary>
            public string wing;
            /// <summary>The councilor without whom there is no such Committee.</summary>
            public string head;
            public List<string> duties;
            /// <summary>One for each duty that is taken care of, in this order.</summary>
            public List<BoonDef> gives;
            /// <summary>When all of them are: as much as the lowest quality among the members says.</summary>
            public BoonDef capstone;
        }

        /// <summary>For so many councilors who ever came, the same ones counted every time.</summary>
        public sealed class MilestoneDef {
            public int count;
            /// <summary>So many councilors come with it, as if they were recruited for Crowns.</summary>
            public int cards;
            public RewardDef brings;
        }

        /// <summary>What is made in the Manufactory. Lists of numbers have one for each of its levels.</summary>
        public sealed class ManufactoryDef {
            /// <summary>So many pieces of a material or a component are made at a time.</summary>
            public int batch;
            /// <summary>Slots for materials, and how many pieces one of them holds.</summary>
            public List<int> production;
            public int holds;
            /// <summary>Slots for components, and how many batches of a kind one order can be about.</summary>
            public List<int> assembly;
            public int orderMost;
            /// <summary>How many munitions a town can keep.</summary>
            public int piecesMost;
            /// <summary>Percent of all materials that come back out of a munition.</summary>
            public int salvage;
            /// <summary>Attackers with so many stars who destroy it: percent of what waits in its slots that is lost, and that they carry off.</summary>
            public int lootStars;
            public int lootLost;
            public int lootWon;
            public List<MaterialDef> materials;
            public List<ComponentDef> components;
            public List<MunitionDef> munitions;
            public List<VerbDef> verbs;
            public List<WearerDef> wearers;
        }

        public sealed class MaterialDef {
            public string id;
            /// <summary>For a batch.</summary>
            public int minutes;
            public int crowns;
            /// <summary>The level of the Manufactory that knows how to make it.</summary>
            public int level;
            /// <summary>Nobody can steal it, and it does not come back out of a munition.</summary>
            public bool rare;
        }

        public sealed class ComponentDef {
            public string id;
            /// <summary>For a batch, and so are the ingredients.</summary>
            public int minutes;
            public int level;
            public Bag ingredients;
        }

        public sealed class MunitionDef {
            public string id;
            public string name;
            public string info;
            /// <summary>The level of the Manufactory that knows how to make it.</summary>
            public int level;
            /// <summary>Troops and defensive buildings that can carry it.</summary>
            public List<string> fits;
            /// <summary>The level each of them must have, in the same order.</summary>
            public List<int> fitsFrom;
            /// <summary>One for each level; whoever carries it has those of all levels until there. The kind is a word of VerbDef.</summary>
            public List<GainDef> gives;
            /// <summary>What each level takes, materials and components.</summary>
            public List<Bag> recipes;
        }

        /// <summary>One of the words for what munitions give, and which kind of growth it is, without the name of whoever carries it. Empty where it does nothing.</summary>
        public sealed class VerbDef {
            public string id;
            /// <summary>The law on munitions makes it stronger.</summary>
            public bool plain;
            public string troop;
            /// <summary>For a plane that only drops others.</summary>
            public string carrier;
            /// <summary>For a building that shoots, and for one that sends out defenders.</summary>
            public string gun;
            public string house;
        }

        /// <summary>Whoever can carry munitions.</summary>
        public sealed class WearerDef {
            public string id;
            /// <summary>troop, carrier, gun or house: which kind a word of VerbDef is for him.</summary>
            public string role;
            /// <summary>Whose level opens the second place, and which level that is.</summary>
            public string like;
            public int second;
        }

        /// <summary>Whoever leads a detachment, and what every tenth level adds: detachment:x for all in it, own:x for the commander alone.</summary>
        public sealed class CommanderDef {
            public string unit;
            public List<BuffDef> gives;
        }

        public sealed class BuffDef {
            public int level;
            public string kind;
            public int amount;
        }

        /// <summary>The drone of the Drone Factory: with an attack it goes where it is sent, over its own town it flies to and fro.</summary>
        public sealed class DronesDef {
            public List<DirectiveDef> directives;
            /// <summary>So many of them take turns, in an attack and over one's own town.</summary>
            public int carries;
            public int gapMs;
            /// <summary>One for each level of the Drone Factory.</summary>
            public List<int> radius;
            public List<int> watchRadius;
            public int speed;
            public int watchSpeed;
            /// <summary>Oil for one flight in an attack, for each level of the Drone Factory.</summary>
            public List<int> fuel;
            /// <summary>The same for the hitpoints it has there.</summary>
            public List<int> hp;
            /// <summary>Seconds between two orders to fly, for each level of the Drone Factory.</summary>
            public List<int> pauses;
            public int restSeconds;
        }

        public sealed class DirectiveDef {
            public string id;
            public string name;
            /// <summary>attack or defence.</summary>
            public string side;
            /// <summary>own or foe (troops), houses (of defenders), traps, buildings, or one type of building.</summary>
            public string on;
            /// <summary>Only some of the troops: factory, mounted, general, planes or ground.</summary>
            public string only = "";
            /// <summary>The level that comes with the Drone Factory, 0 for none. The others are taught in it.</summary>
            public int first;
            /// <summary>Comes in chests instead, see ItemDef.directive, and only for attacks: its levels are its rarities, and every flight takes one charge.</summary>
            public bool charged;
            public List<DirectiveLevel> levels;

            public DirectiveLevel At(int level) {
                return levels[Math.Max(1, Math.Min(level, levels.Count)) - 1];
            }
        }

        /// <summary>What it does: see BattleRecord.DirectiveStat.</summary>
        public sealed class DirectiveLevel {
            public string info;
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
            public bool steady;
            public bool locks;
            public bool guarded;
            public bool sees;
            /// <summary>So many change sides each time, and how much more damage they do then, in percent.</summary>
            public int turns;
            public int turned;
            /// <summary>They strike so much farther, or less far.</summary>
            public int tiles;
            /// <summary>It shows traps to the attacker.</summary>
            public bool shows;
            /// <summary>So often again while it lasts.</summary>
            public int everyMs;
            /// <summary>So many battles, if it is one that comes in chests.</summary>
            public int charges;
        }

        // ------------------------------------------------------------------ laws, help, blessings

        /// <summary>What an alliance decides together. A law counts for every member who has a Parliament.</summary>
        public sealed class LawsDef {
            /// <summary>The last level of a law, and the level it must have before the next ones of its branch can begin.</summary>
            public int most;
            public int nextAt;
            public List<NamedDef> branches;
            public List<LawDef> laws;
            /// <summary>Research Points of one contribution, and how often a lucky one can count.</summary>
            public int each;
            public List<int> times;
            /// <summary>By level of the Parliament: how many contributions in a hundred count that often.</summary>
            public List<List<int>> odds;
            /// <summary>By age: what a contribution of a hundred percent costs.</summary>
            public List<Bag> amounts;
            /// <summary>Thousandths of that for the first contribution of a day, the second and so on; and those of oil.</summary>
            public List<int> shares;
            public List<int> oilShares;
            /// <summary>The price of those that follow.</summary>
            public List<int> crowns;
        }

        public sealed class LawDef {
            public string id;
            public string name;
            public string branch;
            /// <summary>food, gold or oil; empty when any of them will do.</summary>
            public string pays;
            /// <summary>The laws that open this one.</summary>
            public List<string> after;
            /// <summary>Research Points for each level.</summary>
            public List<int> points;
            public List<RisingDef> gives;
        }

        /// <summary>What allies can do about waiting times, by level of the law.</summary>
        public sealed class HelpDef {
            public List<int> minutes;
            public List<int> helpers;
            public List<int> waitHours;
        }

        /// <summary>A blessing, a peace treaty, a speed-up, a manual, a chest or whatever else lies in the inventory.</summary>
        public sealed class ItemDef {
            public string id;
            public string name;
            /// <summary>So many minutes long.</summary>
            public int works;
            /// <summary>Or as long as the town has not attacked, or has not been attacked, so many times.</summary>
            public int attacks;
            public int defences;
            public string info;
            public List<TraitDef> gives;
            /// <summary>The level of the Temple that knows this blessing, and what it asks for; 0 if it comes from elsewhere.</summary>
            public int temple;
            public Bag price = new();
            /// <summary>What must have been learned, as a kind of growth, before the Temple gives it, or empty.</summary>
            public string asks = "";
            /// <summary>any, building or study: what is done so many minutes earlier.</summary>
            public string speeds = "";
            public int minutes;
            /// <summary>wall or general: what is raised by a level.</summary>
            public string manual = "";
            /// <summary>A chest holds one of these.</summary>
            public List<RewardDef> chest = new();
            /// <summary>A delivery: a chest with always the same in it, which waits for a little room in the stores.</summary>
            public bool shipment;
            /// <summary>By chance it brings up to so many percent more or less than it says.</summary>
            public int spread;
            /// <summary>What it looks like, if that is not a picture of its own.</summary>
            public string sign = "";
            /// <summary>The building of an event that it becomes.</summary>
            public string builds = "";
            /// <summary>The way of recruiting from which a councilor comes.</summary>
            public string invites = "";
            /// <summary>The artifact that it becomes.</summary>
            public PieceDef piece;
            /// <summary>One charge of this directive, in that rarity.</summary>
            public string directive = "";
            public int rarity;
        }

        /// <summary>Who brings chests to the town.</summary>
        public sealed class EmissaryDef {
            /// <summary>The chest for each age, empty where there is none.</summary>
            public List<string> ages;
            /// <summary>The first building of this age is answered with the first of the visits.</summary>
            public int era;
            public List<VisitDef> visits;
        }

        /// <summary>So many minutes after the chest before it was opened.</summary>
        public sealed class VisitDef {
            public int minutes;
            public string brings;
        }

        // ------------------------------------------------------------------ the living town

        public sealed class LandDef {
            public List<WildDef> groups;
            public List<ThingDef> things;
            /// <summary>What lies on the first, the second and every further new piece of land. Some of it is a building.</summary>
            public List<Tally> pieces;
            public RoadsDef roads;
            /// <summary>What gets dearer with every one that a town has: the price of the first, the second and so on. The last one stays.</summary>
            public Book<List<Bag>> rising;
            /// <summary>What lies on the land of a new town.</summary>
            public List<LiesDef> start;
        }

        /// <summary>How often something comes, and how much of it there can be. Lists have a value for every age.</summary>
        public sealed class WildDef {
            public string id;
            /// <summary>Seconds, and up to so many more, by chance.</summary>
            public List<int> every;
            public int spread;
            public List<int> most;
        }

        /// <summary>Work for a citizen on the land: game, finds, trees and rocks, camps; and what a building of the same id gives.</summary>
        public sealed class ThingDef {
            public string id;
            public string name;
            public string info;
            /// <summary>Empty for what belongs to a building.</summary>
            public string group;
            public int era;
            public int until;
            /// <summary>How often it comes, compared with the others of its group.</summary>
            public int weight;
            /// <summary>The same while more game comes because of a blessing.</summary>
            public int blessed;
            /// <summary>Never more of it at once; 0 if it does not matter.</summary>
            public int most;
            /// <summary>0 for both: it is there at once.</summary>
            public int workers;
            public int seconds;
            /// <summary>Other times in the first ages, if there are any.</summary>
            public List<int> soon = new();
            /// <summary>How often one can come back to it, and for buildings how many seconds it rests, by age.</summary>
            public int uses;
            public List<int> rest = new();
            /// <summary>food, gold, oil or crowns, and how much of it in each age; one value if it is the same in all of them.</summary>
            public string pays;
            public List<long> amounts;
            /// <summary>Every visit pays up to so many percent more or less than that.</summary>
            public int varies;
            /// <summary>What comes of the ruins themselves with the last visit.</summary>
            public Bag sells = new();
            /// <summary>What has to be paid.</summary>
            public Bag fee = new();
            /// <summary>So many trade goods, all of one kind.</summary>
            public int goods;
            /// <summary>A trade good that may come along: how often in a hundred, and from how many to how many, by age or in all of them.</summary>
            public string good = "";
            public List<int> chance = new();
            public List<int> least = new();
            public List<int> more = new();
            public long crowns;
            /// <summary>Armies for the Mercenary Camp: which, and how many.</summary>
            public string army = "";
            public int armies;
        }

        /// <summary>Lists have a value for every level that roads can have.</summary>
        public sealed class RoadsDef {
            /// <summary>Gold in an hour for each connected piece.</summary>
            public List<long> toll;
            /// <summary>And as much gold as lies on a piece at most.</summary>
            public List<long> most;
            /// <summary>Percent more of both for each building on it.</summary>
            public int each;
            /// <summary>And so many more hitpoints of the Town Center, by the level of the roads.</summary>
            public List<int> health;
        }

        public sealed class LiesDef {
            public string kind;
            public int x;
            public int y;
        }

        /// <summary>The Storehouse, shipments, the Vault and the Archive.</summary>
        public sealed class DepotDef {
            public List<TradeDef> trades;
            /// <summary>Trade goods that everybody finds, and those that a nation is known for.</summary>
            public List<string> common;
            public Book<string> national;
            /// <summary>How long it takes to get a deposit out of the Vault.</summary>
            public int outSeconds;
            /// <summary>Percent, for each day; and as much as it can become.</summary>
            public int interest;
            public int interestMost;
            /// <summary>A shipment brings up to so many percent more or less than its building says.</summary>
            public int shipSpread;
            /// <summary>One from the inventory is opened only if there is room for so much of what it brings.</summary>
            public int shipRoom;
            /// <summary>What lies in a new Archive.</summary>
            public Tally archiveGift;
            /// <summary>So many manuals raise a piece of a wall, by its level.</summary>
            public List<int> wallManuals;
            /// <summary>Trade goods that troops may bring home from a battle they win against another town.</summary>
            public List<WinDef> wins;
            /// <summary>From the campaign they bring so many common ones, if they win so many stars or more.</summary>
            public int missionGoods;
            public int missionStars;
        }

        public sealed class TradeDef {
            public long crowns;
            public int goods;
            public int national;
        }

        /// <summary>With so many stars: how often in a hundred it comes, and from how many to how many, by age.</summary>
        public sealed class WinDef {
            public int stars;
            /// <summary>Empty for what the beaten nation is known for.</summary>
            public string good;
            public List<int> chance;
            public List<int> least;
            public List<int> more;
        }

        /// <summary>What Crowns can do about time, and what else they buy.</summary>
        public sealed class HasteDef {
            /// <summary>Crowns for so many seconds, in straight lines from step to step. The last seconds are free.</summary>
            public List<RateDef> steps;
            public int free;
            /// <summary>The same for so much food, gold or oil.</summary>
            public Book<List<RateDef>> buys;
            /// <summary>For one trade good.</summary>
            public Bag goods;
            /// <summary>For one of what does not cost whole Crowns, in tenths.</summary>
            public Bag tenths;
            /// <summary>A second place for lessons in one house.</summary>
            public long desk;
            /// <summary>From this age on those who fell last can be trained again together.</summary>
            public int retrainEra;
            public List<TreatyDef> treaties;
        }

        public sealed class RateDef {
            public long of;
            public long crowns;
        }

        public sealed class TreatyDef {
            public int days;
            public long crowns;
            /// <summary>Days until another one can be signed.</summary>
            public int wait;
        }

        // ------------------------------------------------------------------ expeditions, trade, coalitions

        /// <summary>What an expedition, an event, a trade or a season brings.</summary>
        public sealed class RewardDef {
            /// <summary>Percent of what a goal of the day pays in one's own age.</summary>
            public int share;
            public Bag loot = new();
            /// <summary>So many trade goods, drawn by chance: common ones, and such as a nation is known for.</summary>
            public int goods;
            public int national;
            /// <summary>Blessings, peace treaties and troop tactics.</summary>
            public Tally items = new();
        }

        public sealed class ExpeditionsDef {
            public List<PortDef> ports;
            /// <summary>The level of the Dock that opens each slot.</summary>
            public List<int> slotAt;
            public int offerHours;
            public int nextCrowns;
            /// <summary>From this level of the Dock on a general can come along.</summary>
            public int generalAt;
            /// <summary>One of these comes back with a general, by the level of the Dock that knows the port.</summary>
            public List<List<FindingDef>> chests;
        }

        /// <summary>Hundredths: so much, and so much more for each level of the general.</summary>
        public sealed class FindingDef {
            public string what;
            /// <summary>Hundredths, whoever it is; and more for each level of the general.</summary>
            public int plain;
            public int each;
            public int weight;
            /// <summary>Only for a general of this level.</summary>
            public int from;
        }

        public sealed class PortDef {
            public string id;
            public string name;
            public int dock;
            public int hours;
            public RewardDef brings;
        }

        /// <summary>Friends for a single World War, paid in trade goods.</summary>
        public sealed class CoalitionDef {
            public string id;
            public string name;
            /// <summary>attack or defence.</summary>
            public string side;
            public string unit;
            /// <summary>The level of the Embassy that knows them.</summary>
            public int house;
            public List<FriendDef> levels;
            /// <summary>What else they do in a World War.</summary>
            public List<RisingDef> gives;
            public string info;
        }

        /// <summary>A level of a coalition: what it takes to learn it, how many come, and what they ask for each time.</summary>
        public sealed class FriendDef {
            public int era;
            public Bag cost = new();
            public int seconds;
            public int xp;
            public int count;
            public Bag goods;
        }

        /// <summary>Marco Polo: in town for some days out of every few.</summary>
        public sealed class MerchantDef {
            public int era;
            public int every;
            public int stays;
            public List<OfferDef> offers;
        }

        public sealed class OfferDef {
            public string id;
            public long rubies;
            public RewardDef brings;
        }

        // ------------------------------------------------------------------ what begins anew every day

        public sealed class DailyDef {
            public List<DailyGoalDef> goals;
            /// <summary>At this hour, UTC, they are replaced by new ones.</summary>
            public int goalHour;
            /// <summary>For all goals of a day: one of these.</summary>
            public List<RewardDef> chests;
            /// <summary>How long after the last one the next league boat arrives.</summary>
            public int boatHours;
            public VictoryDef victory;
            public StrikesDef strikes;
        }

        /// <summary>One of the nine goals of a day. Lists have a value for every age.</summary>
        public sealed class DailyGoalDef {
            public string id;
            public string name;
            public string text;
            /// <summary>The counter it looks at.</summary>
            public string stat;
            public int era;
            /// <summary>The last age that has it.</summary>
            public int until;
            public List<long> targets;
            /// <summary>What it is paid in, and how much.</summary>
            public List<string> wages;
            public List<long> rewards;
        }

        /// <summary>Stars against other players fill the Victory Chest.</summary>
        public sealed class VictoryDef {
            public int stars;
            /// <summary>So long after it was opened no star counts.</summary>
            public int hours;
            /// <summary>By the Medals one has.</summary>
            public List<TierDef> chests;
        }

        /// <summary>Battles against a copy of another town: a few every day, and no troops are lost.</summary>
        public sealed class StrikesDef {
            public int era;
            public int most;
            /// <summary>Crowns for one more on the same day, and for another one.</summary>
            public List<long> more;
            /// <summary>Percent of what a barbarian town of one's own age holds.</summary>
            public int loot;
            /// <summary>Time to look at the town before the battle.</summary>
            public int seconds;
            public int starsMost;
            /// <summary>Stars for a Strike Chest, and what may be in it: one of these.</summary>
            public int chestStars;
            public List<RewardDef> chests;
            /// <summary>Sapphires: by age, how often that by the number of stars, and percent of it by how much was destroyed and by how many seconds it took.</summary>
            public List<int> sapphires;
            public List<int> byStars;
            public List<int> byDestruction;
            public List<int> bySecond;
            /// <summary>For a town in which somebody's Strike won no star.</summary>
            public int perfect;
            /// <summary>How many a town can keep.</summary>
            public int sapphireMost;
        }

        // ------------------------------------------------------------------ events and seasons

        public sealed class EventsDef {
            public int era;
            public int countdownHours;
            public int claimHours;
            public int groupSize;
            /// <summary>What the Event Pass puts on the town while the event lasts.</summary>
            public string passItem;
            public List<EventDef> list;
            public List<EventBuildingDef> buildings;
        }

        /// <summary>It comes out of the inventory, stands for some days, and has something to fetch every few hours.</summary>
        public sealed class EventBuildingDef {
            public string id;
            public string item;
            public int days;
            public int hours;
            public RewardDef brings;
            /// <summary>It holds so many percent of what a goal of the day pays in one's age in this resource, or in gold if the age does not know it yet.</summary>
            public string fills = "";
            public int share;
            /// <summary>For each age the army that comes, until the town has so many of it.</summary>
            public List<string> armies = new();
            public int most;
        }

        /// <summary>Chests that come down while an event runs: the first at once, the next ones after so many hours, as long as there are not too many.</summary>
        public sealed class DropsDef {
            public string brings;
            public int hours;
            public int most;
        }

        public sealed class EventDef {
            public string id;
            public string name;
            public string info;
            /// <summary>Events of one lane follow each other; different lanes run side by side.</summary>
            public int lane;
            /// <summary>The day it waits for, like 2027-02-14, or empty.</summary>
            public string starts = "";
            /// <summary>It does not come back.</summary>
            public bool once;
            public int days;
            /// <summary>The whole alliance works on the goals.</summary>
            public bool alliance;
            public long passCrowns;
            public DropsDef drops;
            public List<StageDef> stages;
            public List<StepDef> track;
            public List<PlaceDef> places;
            public List<PlaceDef> group;
        }

        public sealed class StageDef {
            public string name;
            public int opensHours;
            public List<GoalDef> goals;
            /// <summary>For all goals of the stage.</summary>
            public RewardDef chest;
        }

        public sealed class GoalDef {
            public string text;
            public string stat;
            public int amount;
            /// <summary>Not 0: the amount is counted in this percentage of the bounty of one's own age.</summary>
            public int share;
            /// <summary>Reward Points and Leaderboard Points.</summary>
            public int points;
            public int score;
        }

        /// <summary>A step of the reward track.</summary>
        public sealed class StepDef {
            public int points;
            public RewardDef free;
            public RewardDef paid;
        }

        /// <summary>For everybody up to this place who has no better one.</summary>
        public sealed class PlaceDef {
            public int place;
            public RewardDef brings;
        }

        /// <summary>Recruit a Friend: who may enter somebody's code, how many friends count, and what each of them brings.</summary>
        public sealed class RecruitsDef {
            /// <summary>From this age on, and so many days after it was founded, a town may enter a code.</summary>
            public int era;
            public int days;
            /// <summary>So many friends who still bring something.</summary>
            public int friends;
            /// <summary>For a friend who reaches the age.</summary>
            public List<TierDef> rewards;
        }

        public sealed class SeasonDef {
            public int days;
            public int claimDays;
            public int era;
            /// <summary>An alliance takes part with at least so many members.</summary>
            public int members;
            /// <summary>Triumph for each number of stars, against somebody of a higher, the same or a lower age.</summary>
            public List<List<int>> attack;
            public List<int> attackLost;
            public List<int> defence;
            public List<List<int>> defenceLost;
            public int warPercent;
            /// <summary>From the last to the first. Whoever holds one has the bonuses of those before it as well.</summary>
            public List<RankDef> ranks;
            public List<RankDef> allianceRanks;
        }

        public sealed class RankDef {
            public int place;
            public List<TraitDef> gives;
            public RewardDef brings;
        }

        // ------------------------------------------------------------------ looking up

        public LawDef Law(string id) {
            return lawById.Get(id);
        }

        public ItemDef Item(string id) {
            return itemById.Get(id);
        }

        /// <summary>Null for all other buildings.</summary>
        public EventBuildingDef EventBuilding(string id) {
            return eventBuildingById.Get(id);
        }

        public PortDef Port(string id) {
            return portById.Get(id);
        }

        /// <summary>Null for buildings on which there is nothing to pick or to dig.</summary>
        public ThingDef Thing(string id) {
            return thingById.Get(id);
        }

        public CoalitionDef Coalition(string id) {
            return coalitionById.Get(id);
        }

        public DirectiveDef Directive(string id) {
            return directiveById.Get(id);
        }

        /// <summary>Null for everybody who does not lead a detachment.</summary>
        public CommanderDef Commander(string unit) {
            return commanderById.Get(unit);
        }

        /// <summary>Food, gold and oil: what is kept in stores and what an attacker can take.</summary>
        public bool Common(string id) {
            foreach (NamedDef r in resources) {
                if (r.id == id) {
                    return true;
                }
            }
            return false;
        }

        /// <summary>Null for what no subject, no wonder, no artifact and no councilor can give.</summary>
        public KindDef Kind(string id) {
            return kindById.Get(id);
        }

        /// <summary>Null for directives, which belong to no field.</summary>
        public FieldDef Field(string id) {
            return fieldById.Get(id);
        }

        public SubjectDef Subject(string id) {
            return subjectById.Get(id);
        }

        public FindDef Find(string id) {
            return findById.Get(id);
        }

        public MaterialDef Material(string id) {
            return materialById.Get(id);
        }

        public ComponentDef Component(string id) {
            return componentById.Get(id);
        }

        public MunitionDef Munition(string id) {
            return munitionById.Get(id);
        }

        public VerbDef Verb(string id) {
            return verbById.Get(id);
        }

        /// <summary>Null for everybody who carries no munitions.</summary>
        public WearerDef Wearer(string id) {
            return wearerById.Get(id);
        }

        /// <summary>Which kind of growth this word is for whoever carries the munition.</summary>
        public static string WordOf(VerbDef v, WearerDef w) {
            return w.role == "troop" ? v.troop : w.role == "gun" ? v.gun : w.role == "house" ? v.house : v.carrier;
        }

        public BenefitDef Benefit(string kind) {
            return benefitByKind.Get(kind);
        }

        /// <summary>A benefit of councilors and Committees.</summary>
        public AidDef Aid(string id) {
            return aidById.Get(id);
        }

        /// <summary>Null for what is kept in stores.</summary>
        public CurrencyDef Currency(string id) {
            return currencyById.Get(id);
        }

        /// <summary>Null when the id is unknown: ids arrive from players, so callers must check.</summary>
        public BuildingDef Building(string id) {
            return buildingById.Get(id);
        }

        public UnitDef Unit(string id) {
            return unitById.Get(id);
        }

        /// <summary>Whether a wonder lends it to every battle, or a general brings it along: nobody trains it, and it is never used up.</summary>
        public bool Lent(string tactic) {
            TacticDef t = Tactic(tactic);
            BuildingDef house = t == null ? null : Building(t.facility);
            return house != null && (house.power == tactic || t.general != "");
        }

        public TacticDef Tactic(string id) {
            return tacticById.Get(id);
        }

        public NationDef Nation(string id) {
            return nationById.Get(id);
        }

        /// <summary>What a nation's own troops are instead of these at that level, or null if they are like those of everybody else.</summary>
        public UnitLevel Special(string nation, UnitDef u, int level) {
            SpecialDef own = Special(nation, u.defends == "" ? u.id : u.defends);
            return own == null ? null : u.defends == "" ? own.levels[level - 1] : own.post[level - 1];
        }

        /// <summary>The special unit that stands in for this one in that nation, or null.</summary>
        public SpecialDef Special(string nation, string unit) {
            NationDef n = Nation(nation);
            return n != null && n.special.replaces == unit ? n.special : null;
        }

        /// <summary>Null for everything that players build as well.</summary>
        public OutpostDef Outpost(string id) {
            return outpostById.Get(id);
        }

        public MissionDef Mission(string id) {
            return missionById.Get(id);
        }

        public AchievementDef Achievement(string id) {
            foreach (AchievementDef a in achievements) {
                if (a.id == id) {
                    return a;
                }
            }
            return null;
        }

        public QuestDef Quest(string id) {
            return questById.Get(id);
        }

        /// <summary>Null for the first ages, which nobody tells about.</summary>
        public ChapterDef Chapter(int era) {
            foreach (ChapterDef c in chapters) {
                if (c.era == era) {
                    return c;
                }
            }
            return null;
        }

        public LeagueDef League(int rating) {
            LeagueDef best = leagues[0];
            foreach (LeagueDef l in leagues) {
                if (l.rating <= rating) {
                    best = l;
                }
            }
            return best;
        }

        private void Index() {
            foreach (CurrencyDef c in currencies) {
                currencyById[c.id] = c;
            }
            foreach (BuildingDef b in buildings) {
                buildingById[b.id] = b;
            }
            foreach (UnitDef u in units) {
                unitById[u.id] = u;
            }
            foreach (TacticDef i in tactics) {
                tacticById[i.id] = i;
            }
            foreach (NationDef n in nations) {
                nationById[n.id] = n;
            }
            foreach (OutpostDef o in outposts) {
                outpostById[o.id] = o;
            }
            foreach (MissionDef m in missions) {
                missionById[m.id] = m;
            }
            foreach (QuestDef q in quests) {
                questById[q.id] = q;
            }
            foreach (KindDef k in growth.kinds) {
                kindById[k.id] = k;
            }
            foreach (FieldDef f in growth.fields) {
                fieldById[f.id] = f;
            }
            foreach (SubjectDef s in growth.subjects) {
                subjectById[s.id] = s;
                foreach (GainDef g in s.gives) {
                    g.subject = s.id;
                    kindById.Get(g.kind).taught.Add(g);
                }
            }
            foreach (BuildingDef b in buildings) {
                foreach (TraitDef t in b.gives) {
                    kindById.Get(t.kind).built.Add(b.id);
                }
            }
            foreach (FindDef f in growth.finds) {
                findById[f.id] = f;
            }
            foreach (MaterialDef m in manufactory.materials) {
                materialById[m.id] = m;
            }
            foreach (ComponentDef c in manufactory.components) {
                componentById[c.id] = c;
            }
            foreach (VerbDef v in manufactory.verbs) {
                verbById[v.id] = v;
            }
            foreach (WearerDef w in manufactory.wearers) {
                wearerById[w.id] = w;
            }
            foreach (MunitionDef m in manufactory.munitions) {
                munitionById[m.id] = m;
                foreach (string who in m.fits) {
                    foreach (GainDef g in m.gives) {
                        string word = WordOf(Verb(g.kind), Wearer(who));
                        if (word != "") {
                            KindDef k = kindById.Get(word + ":" + who);
                            k.worn = who;
                            k.word = word;
                        }
                    }
                }
            }
            foreach (BenefitDef b in museum.benefits) {
                benefitByKind[b.kind] = b;
            }
            foreach (AidDef a in council.benefits) {
                aidById[a.id] = a;
            }
            foreach (LawDef l in laws.laws) {
                lawById[l.id] = l;
            }
            foreach (ItemDef i in items) {
                itemById[i.id] = i;
            }
            foreach (EventBuildingDef b in events.buildings) {
                eventBuildingById[b.id] = b;
            }
            foreach (PortDef p in expeditions.ports) {
                portById[p.id] = p;
            }
            foreach (CoalitionDef c in coalitions) {
                coalitionById[c.id] = c;
            }
            foreach (DirectiveDef d in drones.directives) {
                directiveById[d.id] = d;
            }
            foreach (CommanderDef c in growth.commanders) {
                commanderById[c.unit] = c;
            }
            foreach (ThingDef t in land.things) {
                thingById[t.id] = t;
            }
        }

        public static Content Parse(string json) {
            Content c = Newtonsoft.Json.JsonConvert.DeserializeObject<Content>(json);
            c.Index();
            return c;
        }

    }
}
