# Architecture

Astra follows the findings in `ccc-research-results`. Numbers such as C10 or V-3 refer to the chapters and checks there.
The research describes another studio's game. Astra takes over its structure and, by decision of the owner, its names; see [Originality](#originality).

## Decisions

The research ends with seven decisions for the project owner (`READINESS/DECISIONS.md`). On 2026-12-24 the owner
decided to follow the research in all open points.

| | Decision | Astra | Status |
|---|---|---|---|
| 1 | First complete game | B: town, campaign, battles against stored towns, replays. Then C: 18 ages, alliances, World War, laws, expeditions, events, daily goals, Strikes, Tournament of Glory | built |
| 2 | Who has the last word | The server: it checks every town action and recomputes every battle | built |
| 3 | When is an action safe | Single numbered actions which can be repeated without harm | built |
| 4 | Same battle everywhere | Yes, exactly, from the first day | proven on x86 only, see V-1 |
| 5 | Which phones | The five profiles of C12, weak and normal class, a trial built into the app: [PHONE_TRIAL.md](PHONE_TRIAL.md) | decided; the trial must be run on the phones |
| 6 | Originality | Names as in the research (owner, 2026-12-25), pictures and sounds from `ccc-assets` (owner, 2026-12-24). Texts, layouts and code are Astra's own | **differs from the research**, which advises own names, pictures and sounds, and legal advice first. See [Originality](#originality) |
| 7 | Protection of the server | Basic measures, and a handover for a specialist: [SECURITY_HANDOVER.md](SECURITY_HANDOVER.md) | decided; the specialist must be named |

## One picture

    Unity: Game  ──uses──>  Core (C#, no engine)  ──HTTP/JSON──>  app (Spring)  ──uses──>  core (Java)
    pictures, sound,        rules, battle,                       accounts, battles,       rules, battle
    fingers, windows        prediction, network                  matchmaking, MySQL       (twin of the C# one)

On 2026-12-25 the owner summed up how the researched game is built. The phone runs the town and computes the battles; the server keeps what has happened and
connects the players. Astra is built the same way:

| Part | In Astra | |
|---|---|---|
| Start | The app signs in and loads the game data and the town. Only then is the world set up | `App.Connect` |
| Game data | One file for prices, times, units and ages. It comes with the app, and from the server if that has a newer one | [New content](#new-content-without-a-new-app-gamedata) |
| World | A building or a unit is put together from small parts: health, weapon, production, store, guards. In a battle everything has its turn in a fixed order: tactics, buildings, units, hits. Astra keeps the parts as data, not as an object each, because two languages have to compute the same from them | `Content`, `Battle.step` |
| Battle | Steps of 0.13 seconds. A replay is computed again from the first state, a seed and the orders | [The battle](#the-battle-c10) |
| Pictures and sound | They show what the rules have decided and cannot change it. They are installed with the app and never come from the server | `TownView`, `BattleView`, [The OBB file](#pictures-and-sounds-in-a-file-of-their-own-obb) |
| Actions | They appear at once and are sent soon after, several together | [Saving](#saving-c14) |
| Regular questions | A line stays open beside HTTP, and the server rings on it when others have done something; the app then asks for it. Without a line it asks by itself: the town every 30 seconds (60 without an alliance), with the war and the messages; those every 20 and 10 seconds while the player looks at them. Only what has changed comes back | [The line](#the-line-lines-bell-socketline), [The rhythm](#the-rhythm) |
| Attacks | On a stored copy of the other town. The phone computes the battle and reports it | [Who decides](#who-decides-c15) |
| Serious errors | The game stops and loads the town from the server | [Serious errors](#serious-errors) |

Three weak points were not to be copied:

| There | In Astra |
|---|---|
| In 9 of 17 replays of other players' war battles the result was different from the report, once by 25 points, and the player gets no warning | The report is what the server computed, and a replay is computed from the very same record and orders. At the end of every replay the app compares the two. If they ever differ, it says so, shows the result that counts and tells the server. `WarTest.aReplayShowsWhatTheReportSays` fights six different war battles and compares, also after both towns have grown and after the war |
| The time limit follows real time, so the frame rate could change a result | The limit is a number of steps: 1,385, which is 180 seconds. `GoldenTests.FrameRateDoesNotMatter` plays with 3 to 120 pictures a second, pauses and stalls. The finished app was tried at 0.7 and at 2.5 pictures a second, and both times agreed with the server |
| The phone computes battles and loot, and nobody knows how strictly it is checked | The phone computes for the eye only. The server computes every battle again and decides results, prices, rewards and time |

How the server there finds opponents, rates players, runs wars and events or notices cheating could not be seen from outside. All of that is Astra's own design:
[opponents](#finding-opponents-c16), [wars](#alliances-and-world-war), [events](#events-and-the-season-live-seasons-prizes), [what the server notices](#what-the-server-notices-watch).

### The two languages

The rules exist twice, in Java and in C#, because the device shows an action before the server has answered.

- **The town and the battle** are written in Java only: `Content`, `Village`, `VillageRules` and one class for each system of the town, and `Battle`, `Grid` and the records around them.
  `tools/twin.py` translates them to C#; the C# files say so in their first line. Change the Java file and run the tool. `TWINS` in it lists all 29.
- **By hand in both languages** are only the random numbers (`Rng`), the actions a player can take (`Action`, `PlayerAction`) and a few small helpers.
- **The golden files** keep both equal: recorded battles compared after every step, and long games of town actions, among them
  towns of late ages with everything that grows.

Names and numbers are in the content alone: `content/build_content.py` for ages, buildings and troops, and a file beside it for every larger system. The [README](../README.md) lists them.

## The battle (C10)

A battle is a function of two things: a frozen `BattleRecord` and a list of `Order`s.

- Time is counted in steps of 130 ms. Drawn frames decide only when a step is computed. After a stall, steps come later; none is lost.
- What happens more often or less evenly than a step allows is still right on average: a weapon that fires every 500 ms carries what is left over to its next
  shot, in hundredths of a step.
- Whole numbers only. Distances are thousandths of a tile. There are no fractions, and so no difference between processors.
- Everything happens in the order of ids. Chance comes from a seed issued by the server, with one stream for each purpose.
- A hit is scheduled by the rules when the shot is fired. An animation can never cause or delay damage.
- Guards come out on a free tile beside their building, or at its own edge if it is built in on all sides; a closed wall keeps them inside until it falls. A wave comes one by one, and whoever finds
  no room because enough of them are out already comes as soon as one of those has fallen. Planes do not bring them out, and Paratroopers bring out nobody but Generals; the
  GCI Radar alone watches the sky. Whoever finds no way waits two seconds before he looks again, so a battle never stands still searching.
- **Every soldier does the same over and over**: find a target (some prefer a kind, the others take the nearest), find a way, break the wall that stands in it, walk, strike until the target
  is gone, look again. Whoever walks keeps the way that was found, even if a wall falls somewhere else (since version 6 of the rules of battle, as in the research). Nothing else in a battle
  happens by itself for the attacker: troops, tactics, generals, rallies and the end are the player's, and there is no automatic battle.
- **A building that is being upgraded does not shoot, and nobody comes out of it.** The record says so (`StructureStat.busy`, no damage, no guards), and the picture shows its scaffold. It still counts.
  A trap that somebody works on does not go off, and is not in the record. What is **put up for the first time** (`StructureStat.begun`) stands there as a building site with a fifth of its hitpoints, does nothing and holds
  nothing, but counts for the stars like almost everything else; so does a Wonder until its fifth stage is done (`BuildingDef.hpAt`). In a World War nothing is under work: whatever is begun counts as level 1, and only an Embassy that
  was never finished stays a building site. In a Strike that is so for traps and for whatever defends the town (`RecordBuilder.layoutOf`, `warLayoutOf`, `copyOf`).
- **From how far away helpers notice an attacker** is counted from the walls of their building: half of its size, rounded up, is added to the reach. The alarm of a Signal Flare makes that a quarter more, in whole tiles, for all but
  Commanders, donated troops and the General in the Pentagon (`VillageRules.notices`).
- **The Generals in the Castle** come out one after the other, three seconds before each (`GuardGroup.follows`); only the first waits for an attacker on the ground. While the door is barred their time stands still. If the building falls
  first, all others come out with 30 % of their hitpoints gone; out of a Stronghold and a Burj Al Arab whoever is still inside comes as well, unhurt (`StructureStat.empties`). As long as one General is there and well, the
  Castle's shots do 12 damage more and 2 for each of its levels, before any percentage (`BuildingLevel.led`), even if he is told to stay in or has fallen in this battle; the forts of Genghis Khan do 14 more.
- **The retinue of a General** (`UnitDef.retinue`, from the technology Leadership on) comes out right after him, one in every step, whether he defends the Castle or the Pentagon: three Heavy Infantry Defenders, or two Machine Gun
  Defenders once that has been learned. How good they are is a matter of his level, not of the town. Where there is no General nobody comes.
- **Who comes when a building has fallen**: out of a Blacksmith soldiers, archers or horsemen of the town's own nation; out of the Unisphere the troops of a coalition, twice as many as its army has. It is one of the defending
  coalitions of the highest level, drawn from the seed of the battle. Since version 11 everybody comes one by one, one in every step (`Battle.leave`): first whoever had not come out yet, then those who come because it has
  fallen, last the retinues; and no battle is won while somebody is still to come.
- **How good those are who come out of a building that trains nobody** (`RecordBuilder.trained`): Heavy Infantry Defenders as the best Garrison of the town makes them, Heavy Cavalry as the best Stables, Heavy Tanks as the best
  Bunker, also while somebody works on it, and of the first level where there is none. Out of a Redoubt comes the town's own Machine Gun Infantry, as it has been taught; out of a Mercenary Camp a Flammpanzer Defender, who has one
  level only. The Burj Al Arab has defenders of its own in the research; Astra has Heavy Infantry there.
- **Houses and Caravans** defend themselves once a skill of the University allows it. Out of a House come archers of the nation, one every 15 seconds, never more than three at a time, as good as the Command Post makes them and of the
  second level at least. Beside every Caravan stands one archer as soon as the battle begins (`GuardGroup.ready`); the Town Center says how good he is, and only from level 17 on is that more than the first level.
- **Five buildings are no targets**: the Museum, the Council Chambers, the Dock, the Alliance Gate and the Embassy (`StructureStat.spared`, since version 11). Nobody aims at them, neither splash nor tactics hurt them, a rally does
  not end there, and they do not count when it is asked how much of the town has fallen. Troops go around them or over them like any other building, and whoever defends from the Alliance Gate can do so until the end.
- **For whom a shot is harder** (`StructureStat.harder`): the Redoubt's does half as much more to whatever flies. **Loyal for a while** (`UnitStat.loyalFor`): with the Emergency Alert System defenders cannot be won over in the
  first ten seconds after they have come out.
- Damage is one sum of everything that strengthens and covers, in percent, and never less than 15 % of the blow (`LEAST_BLOW`). Since version 11 what the town has added is part of that sum, and a few
  things multiply the result instead, whatever the covers say: a mark, a protection, a rally for those who hear it better than others, a last stand, Caltrops, a Munition that makes every blow count more
  (`Battle.times`), and what some are made to stand of the shots of defenses, a Wall Breacher, a Ranged Siege and a Commander, or of the blows of troops on the ground, a Commander (`Battle.spared`).
  No cover helps against tactics.
- **The time between two blows** is one sum as well since version 11: what somebody has learned, their Munitions, the distance, the drones and the last stand of a detachment take their percent from the same
  time (`Battle.quicker`), for buildings too (`StructureStat.farPeriod`). A tactic, an alarm and a change of sides then multiply what is left (`Battle.pause`). Nobody strikes more than once in a step.
  **Changes of pace** multiply each other (`Battle.strideOf`), and nobody is slower than a tenth of a tile a second.
- Two shortcuts keep a step short: all towers and traps share one list of the attackers, and a way that was found is remembered until something falls. A shortcut may never change a result;
  the golden files prove it, step by step. With 726 people a step takes 0.3 ms on a desktop computer.
- **Helicopters** (`UnitStat.hovers`, since version 11) are neither planes nor on the ground, as in the research. Every building and every unit says whether it reaches them, many people only from a certain
  level on (`hoverFrom`). They bring out guards like somebody on the ground, but no General, no commander, no troops of allies and nobody from the Parliament, and they set off no trap but the GCI Radar and the
  S.A.M. Battery. What covers against planes does not help against them, and what covers against troops on the ground does not either. Against Paratroopers both help.
- **What a blow does** has the times and numbers of the research since version 11 (`tools/research_newer.py`). By hand it is felt half a second after the strike has begun, a shot after a delay and 70/speed²
  seconds, however far it has to go, the load of a plane at once, a Bomber's after 1.1 seconds. It lands even if whoever has struck is no more. If whoever it was meant for has fallen, it does nothing, not even around
  him; only shells, bombs and what a Wall Breacher has set off come down where they were sent. Some strike everybody in front of them, 45 degrees to each side and 1.3 times as far as they can aim (`cone`). Some
  pin down whoever they hit: he does less damage and is slower for two or four seconds, and the next hit begins them again (`pinFor`). The building that a Fighter was sent for shoots half as often for 15 seconds, and
  half as many of its people come out (`stallFor`); only the Air Defense does not mind.
- **What bursts**, since version 11: beside the building or person it is meant for a blast reaches defenders only, the less the farther away they are, and no other building. Shells of the Mortar Infantry and the
  MRL and bombs reach buildings and walls too, with half of what is left there; all of a shell gets to whoever is aimed at when it lands, also to a wall that is just being broken. Whoever stands nearer than 1.8 tiles to Mortar Infantry is overshot by as
  much (`minRange`). A Fighter strikes a strip from 2.5 to 6.5 tiles before it, twice: every house on it and every defender within two tiles gets the whole blow (`Battle.rake`).
  A Bomber begins to drop its bombs 4 tiles before the middle of its target (`bombsFrom`).
- **The salvo of an MRL**, since version 11: ten rockets with the full damage of its level each (`volley`), and one more once Advanced Ballistics is learned to the end. The research puts 0.01 seconds between
  two of them, so one leaves in every step; the four seconds to the next salvo begin with the first. All of them come down around the place where the target stood then, in the pattern of the research
  (`Battle.PATTERN`, 0.75 tiles wide), even if the target has moved or fallen or a rally calls. Every building but walls feels each rocket twice (`twice`): the researched game counts it once among the
  buildings and once among everything that can be hit.
- **Thrown back**, since version 11: a bursting shot of a Catapult, a Stronghold or a Missile Silo throws every attacker within its blast away from where it came down, by 1 / (1 + distance) tiles, over walls too.
  For 0.3 seconds he does nothing, then he looks for a new way. Riders, tanks, guns, aircraft, Generals and Commanders stand firm (`rooted`). That nobody is thrown off the map is Astra's own.
- **Interceptors**, since version 11: all of a GCI Radar come at once from the edge for the one it has heard, fire one missile each from ten tiles away and are gone half a second later; nobody can touch them. The
  attacker's drone has hitpoints (`DroneStat.hp`), and only these missiles take any.
- The record holds every input: stats, positions, loot, the seed and the rule version. Later balance changes do not touch it.
- A record says which version of the rules it was made under. Versions that `BattleRecord.known` names play as they did then (`golden/battles-5.json`, `battles-7.json`, `battles-8.json`, `battles-9.json`, `battles-10.json` and `battles-11.json` prove it); any other is refused. An old
  replay is never shown wrongly.
- **Version 9 (2026-12-29)** follows the documentation of the research where the versions before had rules of Astra's own: who aims at whom, how planes fly, how walls are chosen and broken, when guards come out, what tactics and traps
  do. It also mends a fault: whoever healed in a circle healed the other side. In the first age a battle has no clock; the rules end it after 15 minutes. `DocumentedTest` holds each rule against the documentation.
- **Version 10 (2026-12-30)** repairs four things: gunners who accompany a building come out on top of its defenders, troops that a tactic brings have the level of whoever trained them, shots with a blast hurt whoever stands
  around the target, and troops that wait for room come out as soon as there is some. `AccompaniedTest` holds them.
- **Version 11 (2026-12-30)** lets everybody take part who is there. Guards of a house that is built in on all sides get out, and every guard goes for those first whom he can
  reach. Planes that wait to fly again are repaired if they carry Ejection Seats of level 11 (1 % a second). Planes that an ally has given are used up once they have flown, and Transports that he
  has given let their troops out in defence as well. Nobody walks through the middle of a house or a closed wall any more because the one he goes for has moved on, and whoever hovers above a house
  is seen from beside it. Some skills do what they say only since then: a Catapult slows whomever it hits for a second, a Heavy Tank Defender explodes when he falls, some do more damage only from four or
  ten tiles away. Only the first blow of a Wall Breacher counts more against walls, and it is felt around it. Missiles are ready after ten seconds, and a General who has more than 99 % of
  his hitpoints left has not been hurt. Each detachment has a Rally of its own, with a clock of its own (`Battle.rallyAt`): it calls only those who came with it, and what laws give to a detachment's Rally comes only
  then. The ordinary one calls everybody.
  Some have a second weapon (`WeaponStat`): the Attack Helicopter takes its rockets for buildings and its gun for everybody else, and the Eradicator fires a
  cannon beside its flames when it attacks, also on its way, with a clock of its own. Sun Tzu can do something that only he can do, and others get down from a Tactical Helicopter, see below.
  Whoever looks around for defenders does so with the first step, and what makes troops strike harder or more often for a while reaches neither planes nor decoys.
  `TakingPartTest` holds them.
- **Version 12 (2026-12-31)** repairs three things. A gate hides nobody who stands in it any more, nor does a wall onto which a shell has thrown somebody: before, whoever has to see what he shoots at stood before him
  and never fired. Barbed Wire gives back its part of what a wall has really lost, also at the edge of a blast. Trade goods that have fallen out of a building stay out, even if somebody mends it. `InTheGateTest` holds them,
  and `EveryStepTest` holds what must be true after every step of any battle: the dead stay dead, nobody stands about, what has been won is not lost again.
- After each step a hash of the whole state can be asked for (`Battle.hash`), and the tests ask each time: a difference is found at the step where it begins. It is worked out only for whoever asks, and at the end.
- **Ways, since version 11** (`Grid.over`, `Battle.march`), with the prices of the documentation (chapter 14, table 5). A tile aslant costs 1.14 times as much as one straight ahead, land that the
  town has not cleared twice as much, for defenders and whoever is made to break walls three times. Houses are no obstacle: their outermost tiles cost no more than open ground (five times as much for
  the Eradicator, who alone is two tiles wide), what lies further in ten times, for defenders fifty times. So people go over the edge and never through the middle. A wall costs attackers
  2 to 15 tiles and a little more at high levels, the less the more of them have chosen it; to defenders it is closed. The first wall on the way is what somebody goes for: he strikes it from as far
  away as he can, and looks for something new when it has fallen. The way is pulled straight, its points in the open are moved by up to 0.4 tiles so that nobody walks in single file, and it is pulled
  straight once more. Everybody who asks for a way gets it in the same step and walks with the next one: a rally of 100 people takes 2 to 8 ms on a desktop computer, the more the more walls there are.
  An attacker gives up somebody who moves only if he is two tiles from where he was and one has to turn by 18 degrees to follow him.
- **Where troops land**: two tiles from every building. Since version 11 not on land that the town has not cleared either, except on the half of a piece that lies beside cleared land (a quarter where
  only corners touch); on the outermost three tiles of the field always. Planes can be sent between the houses as well, but not to such land. A battle shows this land overgrown, as at home. Only the
  record of somebody's own town knows it (`land`, `woods`), not a War Base or a camp of barbarians.

`BattleView` reads the battle and draws the moment between two steps. It cannot write to it.

## Nations (S28)

A nation is one lasting choice with a bonus, a unit of its own and a look. There are eight: Greeks, Romans, Chinese, Japanese, British, French,
Germans and Koreans.

- The choice is free and opens with the Iron Age. The game asks once in every run until it is made; it does not block anything.
- From the Medieval Age on a nation can be exchanged, for 600 Crowns the first time and 1,000 later. All citizens have to be free for that, though it takes no
  time. What is under way ends when it would have, so changing back and forth gains nothing.
- A special unit is not a new unit. It is a common one with other values, another name and another look: training, stock, upgrades and
  battle slots know only the common id. So a change of nation never makes an army worthless.
- Each of the eight main bonuses belongs to one nation. `VillageRules.bonus` is the only place that knows who has which.
- Six nations have further bonuses, the *gifts* (since 2026-12-27). A gift is a line in `build_content.py`: a kind, an amount, and how much it grows
  every how many ages after the Iron Age. `VillageRules.gift` reads it. Kinds which `Growth` knows join the sum of everything else that gives percent or
  room; the others are asked for where they count. What each nation has, main bonus included:

  | Nation | Bonus | Unique unit |
  |---|---|---|
  | Greece | 5 % of the Food, Gold and Oil paid for a building come back when it is finished, as far as there is room; where work has five free minutes at its end (`Haste.freeMs`), they have 15, and 5 more with every age | cavalry: health +10 %, damage +25 % |
  | Rome | 10 % more troops | infantry: health +25 % |
  | China | 1 citizen more; 1 more defender of the Town Center, and 1 more with every age; room for 6 more in the Mercenary Camp | ranged: shoots twice as fast |
  | Japan | Peace Treaties last 25 % longer; the Town Center shoots like a Tower | infantry: damage +20 % |
  | England | 15 % more loot | ranged: range +24 %, damage +15 % |
  | France | training troops takes 20 % less time, preparing War Tactics as long as ever; room for 3 more donated troops, and for 6 from the seventh age on | cavalry: health +20 %, damage +15 % |
  | Germany | 15 % more damage after a victory, until the next defeat; the next Rally 5 seconds sooner; a Rally works on for 3 seconds after the troops have arrived | infantry: damage +20 % |
  | Korea | 1 more tactic; 10 % of what was stolen comes back with the Defense Award | ranged: damage +40 % |

  The 3 seconds are Astra's own number; the research only says that it lasts longer.
- **At home** the defenders who come out of the buildings are the nation's own too: a unit with `defends` in the content takes over the percentages and the look of the unique unit it stands for
  (`Nations.Defender`, `BattleView.Looks`). China is stronger there than elsewhere, as the research has it.
- Only the server writes `Village.victorious`, when a battle is settled. Friendly battles change nothing.
- Everything a nation changes in a battle is worked into the stats when `RecordBuilder` freezes the record. The battle itself knows no
  nations. `attackerNation` and `defenderNation` in the record serve pictures and names only.
- `BattleTest.noNationRunsAway` lets every nation attack the same towns with armies that are too small. Each must do 1 to 10 points better
  than an army without a nation, the Germans with the bonus of a victory. `noNationIsSafeBehindItsWalls` does the same for the defence. What a bonus is worth
  outside of battles is judged, not measured.
- Pictures: `building/towncenter@rome`, `unit/soldier@rome`. `NATIONS` in `tools/art/looks.py` gives each nation one of the pack's five
  building styles and one of its special units. Where a nation has no picture of its own, the common one is shown. In the pack Greeks and
  French ride the same horses until they have tanks.

Compared with the game in the research: there the choice is made while the Town Center rises to the next age and is then forced; here it follows
the rise and can be put off. Defending guards and barbarian towns have no nation; only
the troops which the Command Post sends out in a world war are, and look like, the unique unit of the defender's nation (`BattleView.posted`), and those whom the United Nations send when
they have fallen are one of each nation. The towns of the campaign have a nation from the third map on, but it changes no more than what one sees. The window shows every nation with the first
level of its unit that has a name of its own, because at the first choice the troops of all nations are still called the same.

`NationsTest` tries every nation in every age: the choice, the bonuses in a town full of other bonuses, the training of its own unit, and the Command Post. `NothingOfANationIsMissingInAnyAge`
does the same for the pictures.

## What "endless" means

The owner's definition of 2026-12-25 follows the research: **the climb ends, but it takes years; what never ends are the loops around it.** Every
building, technology, skill, general and law has a last level. The game goes on because other players, wars, rankings and days renew themselves.

| | Where in Astra |
|---|---|
| A finite climb that takes years | [The climb](#the-climb) |
| Many ladders at once | [Many ladders](#many-ladders) |
| Loops without an end | [Finding opponents](#finding-opponents-c16), [Alliances and World War](#alliances-and-world-war), [Tournament of Glory](#the-tournament-of-glory-glory-tournament), [the season](#events-and-the-season-live-seasons-prizes) |
| Reasons to return every day | [Every day](#every-day-daily) |
| Fresh content from the server | [New content without a new app](#new-content-without-a-new-app-gamedata) |

## The climb

- `AGES` in `content/build_content.py` lists the 18 ages, from the Dawn Age to the Robotics Age. Each one opens levels, buildings or troops.
- **Where the research gives a number, Astra has exactly that number** (the owner's wish of 2026-12-28): every level of every building, troop, technology, skill, general, law, Artifact and
  Munition with its price, time, citizens, XP, hitpoints and damage, how many of each building an age allows, what is produced, stored and stolen, and what quests, leagues, wars, expeditions,
  events and trade bring. Three files are made from the research by scripts and never written by hand: `content/tables.json` (`tools/research_tables.py`), `content/figures.json`
  (`tools/research_figures.py`) and `content/more.json` (`tools/research_more.py`). The research holds two configurations of the other game. Where the newer one has another number, Astra has the
  newer one, but only if the older one gives exactly the number that was there before (`tools/research_newer.py`). `content/research.py` reads them, and the generator lays them on the game. What the research does not say is listed under
  [Numbers the research does not give](#numbers-the-research-does-not-give).

| Age | Town Center to get there | Player level | Dearest Farm level of the age | Stores hold | Citizens |
|---|---|---|---|---|---|
| Iron (4) | 4,800 gold, at once | 7 | 4,000 gold, 24 minutes | 257,800 | 12 |
| Classical (5) | 40,000 gold, at once | 18 | 35,000, 48 minutes | 1.1 million | 14 |
| Gunpowder (7) | 910,000 gold, at once | 38 | 400,000, 4 hours | 6.8 million | 18 |
| Global (10) | 7 million, at once | 130 | 2.2 million, 3.2 days | 12.6 million | 22 |
| Space (13) | 15.5 million, at once | 220 | 6 million, 7.8 days | 23 million | 24 |
| Automation (17) | 25 million, at once | 370 | 14 million, 15.5 days | 45 million | 28 |
| Robotics (18) | 32 million and 100 Polycarbonate, at once | 370 | 6.3 million and 100 Polycarbonate, 5 days | 51 million | 28 |

- **An age brings as many levels as in the research**: a Farm has 39, a Barracks 25, a Library 27, the Council Chambers 5, a House just one. Each level says from which age on it can be built
  (`era`), so levels and ages are two different things everywhere. There is one picture for every age, not for every level (`ArtBook.Picture`, `PaintedAges`).
- A town has several citizens and several copies of most buildings. `build_content.py --pace` prints how long every age takes, and how prices compare with stores and loot.
- **What pays for it**: in the late ages upgrades cost far more than all Farms and Caravans bring in the time they take. The rest has to come from battles: attack, win loot, upgrade, attack
  stronger towns. Walls, Gates and Bastions are upgraded for gold or for as much food, one or many at once (`otherCost` of a level); a new piece of them costs gold.
- **Player level**: 100 XP lead to the second level, and every further step takes 105 more. XP come when a building or its upgrade is finished (Wonders, traps and roads too; walls, trees
  and mines bring none), from research and from new land, never from battles. What each work brings and which player level an age asks for are the research's. Every one of the five stages of a Wonder
  brings a fifth of its XP.
  XP are not stored but counted from what the town has (`VillageRules.xp`); only what is taken away leaves its share: `bestXp` holds the most that a Wonder of each age, and all roads together, have ever
  brought. So nobody falls back by taking something down, and nobody gains by building it once more.
- **The next age** costs gold and citizens and needs the player level. In the newer of the research's two configurations it takes no time; what takes it is everything that must be built before. Only the last one also takes Polycarbonate.
  Whoever reaches an age is given Crowns, 50 at first and 500 in the end, 3,750 in all (`eraCrowns`). The window of the Town Center and the one of the new age show them.
- **Who opens which troops**: the level of the Blacksmith for the Barracks, and the levels of the Factory and the Airstrip for their own. The same level says how far those troops
  can be upgraded (`research` of a level, `VillageRules.allows`). What the Blacksmith has opened is studied before it can be trained: the first level has a price, a time and XP like all the others
  (`VillageRules.knows`). So a new age alone brings no new troops. Heavy Infantry is there from the start, and vehicles and aircraft come with the level of their house.
- **A new troop level is claimed** with one tap, at the Blacksmith or in its window (`claimStudy`), as in the research. Until then the troops stay as they were, and nothing else can be begun at that place.
  Then all of them are better at once, also those in the camp. Whoever ends the work with Crowns or a speed-up has claimed it with that. Coalitions go the same way. Everything else ends by its timer.
- **What goes on by itself in the town**: workers begin and are free again, works end, Farms and Caravans fill up, animals and finds come back, the phone reminds. Collecting, building, training and
  hunting are the player's; there is no automatic collecting. All of it is computed from saved times (`VillageRules.settle`), so it does not matter whether anybody was there.
- **Stopping a work** gives everything back within the first minute and half of the price after that: buildings, roads, land, research and lessons (`regretSeconds`, `regretPercent`).
  Orders in the training queue and in the Manufactory are not works; they give everything back.
- **Work takes hands**: every building, piece of land, expedition and hunt keeps a number of citizens busy, most buildings four of them, Farms and Caravans two until the
  Global Age. Four live in every town, and every House brings two more: 6 in the first age, 28 in the last. They have to be free also for what takes no time, such as a road or a wall
  (`VillageRules.hands`). If nobody is, the app offers to end the cheapest work for Crowns, one after the other until there are enough (`Haste.toFree`), and then does what was wanted. Hunting,
  gathering and expeditions are among it.
- **New land** is there at the moment when its clearing ends, however often or seldom somebody looks: animals and finds on it are drawn from that moment on (`VillageRules.settle`).
- **Forest Expansion**: a town begins on 12 plots of 6 x 6 tiles, in the middle of a ground of 60 x 60. More are cleared for a price and with citizens: 57, as in the research.
  Twelve plots at the edge stay forest (`closedLand`).
  Only `VillageRules` knows which tiles may be built on.
- **Where troops come from**: infantry and riders from the Barracks, vehicles from the Factory (Enlightenment Age), aircraft from the Airstrip
  (Industrial Age). Each has its own room for troops.
- **Aircraft** pass over walls and can only be hit by what reaches the air. The rules know only that they fly; the height is the picture's
  business (`BattleView.Aloft`).
- **The campaign** has 61 stops on five maps (`content/campaign.py`). It ends, like the quests: each is done once. Whoever lives there has buildings that no player can have, with
  hitpoints, stores and guards of their own (`outposts` in the content): on the first map clubmen come out of the Town Center once, and camps send clubmen or rockchuckers wave after wave.

## Many ladders

Besides buildings a town climbs several ladders at once (`phase57/W3-meta`, `phase57/W5-progression`). Each has its own house and its own place to work in,
so one never blocks another.

| House | What it does | From | The end of the ladder |
|---|---|---|---|
| **Library** | 116 technologies in seven fields, one at a time | Classical Age | 564 levels; four fields end in a capstone |
| **University** | 17 leaders teach 195 skills, two leaders at a time. Five more fields with 109 skills for Strikes are paid in Sapphires and take 8 hours to 10 days | Gunpowder Age | 304 skills with 1,305 and 7,138 levels |
| **Blacksmith** | new troops of the Barracks, and upgrades of all troops | Stone Age | as many levels as the research has for each kind |
| **Castle** | twelve Generals (trained anew for every attack: the first one that comes along for nothing, each further one for oil), and two Commanders, who come by themselves with its first and its thirteenth level and are in every attack | Medieval Age | Generals 120 levels |
| **Drone Factory** | 16 directives for the drone; four more are charged and come in chests | Drone Age | 44 levels together |
| **Manufactory** | 16 Munitions, assembled from 12 Components, and those from 11 Materials, see below | Industrial Age | 20 levels for every single piece |
| **Museum** | Artifacts for two halls, crafted from Mysterious Fragments or won, see below | Gunpowder Age | six levels of the house, ten for every benefit; which Artifact comes with which benefits is luck |
| **Council Chambers** | 54 Councilors in five qualities take seats at home and for World War, see below | Classical Age | the same: every fusion and exchange brings somebody by chance |
| **Wonders** | one for each of seven ages, chosen out of four | Bronze Age | can be demolished and chosen anew, or replaced for 600 Crowns with its stages kept; what they give and lend is told below |
| **Parliament** | 52 laws of the alliance | Iron Age | 10 levels each, together about 3.5 million Research Points |

- Last levels follow from the number of ages (`SubjectDef.most`, `Growth.most`), so a new age carries every ladder on.
- **The laws need an alliance for years**: fifty members who make all 15 contributions for resources every day need 3.2 to 7 years. The luck of
  their Parliaments makes the difference.
- **One plain sum.** Everything that gives percent is added up per kind in `Growth.sum`: nation, wonders, technologies, laws, blessings, ranks of the
  season. What a Munition gives joins the sum of whoever carries it. Nothing multiplies with anything else, so a new source can be judged by its own number.
  What a producer makes and what it holds are two sums: whatever makes it quicker gives it no more room.
  Time can be cut by 85 % at most, training by 95 %; hunting and gathering go down to a second, as in the research. What a victory brings and what the league adds to it are two sums as well (`Battles.bounty`):
  whatever makes one of them more does nothing for the other.
- **Whom a bonus reaches** stands in its kind: one unit or building (`hp:soldier`, `guns:tower`) or a group, and that is the group which the condition of the research names.
  `VillageRules.wordsFor` knows the groups of a building: `built` is everything but walls and traps, `guards` whatever sends out defenders, and `shooting` the eleven that the research calls towers: Town Center, Castle, Stronghold, Parliament, Tower,
  Ballista Tower, Catapult, Redoubt, Sniper Tower, Air Defense and Missile Silo. `armed` are those of them whose gun fires in this town. `Growth.wordsFor` knows the groups of a unit: its hall, and for some the `kin` of another hall
  (troops of events learn with the Barracks, Sun Tzu's tank with the Heavy Tanks; whoever fights in an army of the Mercenary Camp is a mercenary as well). In a battle there are two more: the laws of the front are for whoever is in no
  detachment, but for no plane, nobody whom allies have sent and nobody who is hired or has only been called (`line`, `UnitDef.called`), and what the Americans give is for the last two as well (`loose`). Planes among the defenders learn nothing
  from the others.
- **Whoever is sent has learned what those have for whom they fight.** Donated troops and those of a coalition go into an attack with everything that makes the attacker's own troops of their kind better, and a defending
  coalition has what the town's defenders have. Only their level is that of their home, and donated troops are also of the nation of their donor, in their looks and their values
  (`Village.Guest.nation`, `ArmySlot.nation`, `GuardGroup.nation`; empty for those who came before that was written down, who are like everybody's). **Troops who defend** (donated ones, an army of the Stronghold, Spartans, a Sword Saint) have what all defenders have and what the
  troops of the town have learned as well, but for the Strike Study, which is for attacks alone, and without what hangs in the Museum for defenders or sits in the Council for them (`Growth.shieldOf`, `RecordBuilder.guarded`). Only the councilor who makes defenders faster means
  them too, and leaders as well, but not who flies and not a few who go their own way (`UnitDef.unhurried`). How often they strike and how fast they walk on the ground is what the town has for its own troops, here even
  from the Strike Study, and with two munitions (`laden:quick:` in a shield); the councilor who makes defenders strike more often does not mean them. Generals who defend strike more often by whatever says so of
  Generals.
  What the Barracks adds in points reaches them as well (`plus:` in a shield), by the nation of the town. **Decoy Soldiers** do without the hitpoints that Barracks troops have from lessons and from the
  Blessing (`Growth.undecoyed`), and the **Zero** flies like a Fighter but is none for whatever names Fighters (`TacticDef.apart`).
- **One sum in battle as well** (`RecordBuilder`, after `STAT_MODIFIER_MODEL.md` of the research). What the town adds, what its commander adds and what the other side takes off is one sum for
  each value, and what the battle itself adds to a blow goes into the same one (`UnitStat.bare`, `grown`). Hitpoints and damage never fall below 15 % of what they are without anything.
  Whoever is 30 % quicker needs 30 % less time from one blow to the next, down to one step. Points have their place: hitpoints from the Barracks and from roads come on top of the percent, damage
  from the Barracks is there before it. Lessons that make roads protect better raise those points, not the hitpoints of the Town Center (`Shield.sheltered`). What holds attackers back in Caltrops or
  at a Bastion is a sum of points, 80 at most (`Shield.slowing`), and what Bazookas have learned about Heavy Cavalry and Heavy Tank Defenders is a factor of its own.
- **Better by a point.** The laws for Artifacts, Councilors and Munitions, and the lesson for the Legendary Artifacts of the World War Hall, add one point to each benefit and multiply nothing. Artifacts that send
  somebody do not send more. Blessings are the exception of the research: what makes them better is a share of what they give, and counts in tenths of a percent.
- **A harvest counts for all the time before it**, as in the research: what helps when a Farm, a Caravan or an Oil Well is emptied (a law, a Blessing, a wonder close by) helps with everything since the last visit, and what
  has ended by then with none of it. So nothing has to be written down when a bonus changes. What travelers have left on the roads and what the Manufactory has made stays as much as it was (`keeping`), and a Fruit Tree that is
  ripe stays ripe, however long it rests in the next age or in another place (`Land.stay`).
- **Raising a house stops no work in it.** What has been begun ends as it would have. Only the Blacksmith and the Dock have to finish first: the upgrade of troops, and the Expeditions that are under way
  (`VillageRules.occupied`). While they are raised, Barracks, Factory, Airstrip, Library, University, Museum, Parliament, Council Chambers and Manufactory take new work as always. In the Blacksmith,
  War Academy, Mercenary Camp, Embassy, Temple, Vault and Dock nothing new can be begun until they stand again, no wagon leaves a store, and Generals and the drone are not trained for an attack
  (`VillageRules.shut`). Lessons can be begun everywhere.
- **Chance belongs to the server.** Councilors, Artifacts, destinations and chests are drawn from one secret number per town. The device never receives it. It
  asks, and shows what has come as soon as the server has said so.
- **Battles know nothing of growth.** `RecordBuilder` works it into the stats, like a nation. When War Day begins, the defender's growth is frozen with
  the War Base.
- **Wonders** (`Wonders`, `DOES` in `content/buildings.py`) do more than add percent. Four lend a power to every battle, once: the Colosseum strength, the Terra Cotta Army soldiers, the Brandenburg
  Gate a Blitzkrieg, the Space Shuttle its Satellites. Others slow or heal around them when the town is attacked. Eight have a gift every 23 hours, the Space Needle every seven days: it makes all others ready.
  Heritage makes what wonders from before the Atomic Age give a tenth more, or one more where a tenth is nothing. Whoever has waited for a gift goes on waiting when another wonder takes the place.
  The Eiffel Tower starts a Peace Treaty of 12 hours, for nothing: the first one as soon as it stands, the next one after seven days (`Wonders.treatyWait`; Suleiman takes a part of them off, and Heritage
  12 hours of what is left). It is refused only while there is peace that the town knows of, and the Space Needle makes it ready as well.
- **Some of what wonders give reaches only 8 to 12 tiles** (`NEAR` in `content/buildings.py`): the Pyramids for Farms, the Hanging Gardens for Fruit Trees and Gold Mines, Taipei 101 for Oil Wells, the
  Burj Al Arab for the Houses it counts, the Acropolis for buildings with defenders, the Terra Cotta Army for the Barracks and the Castle, the Kremlin for walls. As in the research, what counts is the way from
  the middle of the wonder to the wall of the building, straight towards its middle (`Growth.reaches`). At home it follows from where everything stands (`Growth.around`), in a battle from the
  layout that is defended (`Shield.over`). The window of the wonder says how far it reaches, and a green circle shows it while it is chosen or placed. Boudica's Committee is counted in the same way:
  defenders of a building come out faster for every finished wonder within ten tiles of it.
- **An attack takes oil.** A General and the drone are trained for each one: the first General for nothing, the second for the price, the third for twice the price (`Growth.trainingPrice`). Both are ready at
  once, and used up when the battle begins, except for a General who comes back without a scratch. Only whoever would ride along can be trained: the leader, and as many others as somebody has learned to bring along.
- **Charged Directives** lie in the Archive as items, one for each rarity. Every battle in which the drone flew takes one charge (`Command.discharge`). Whoever has learned Tesla's Innovations gets a
  chest with one from the Drone Factory every seven days, and leagues and quests bring others; a factory that stood before this rule keeps its chest. A drone over the own town cannot use them.
- **Generals** are never used up. They rest 24 hours after an attack and 8 after a defense, Ironside 12 after both. As large a part of it is over at once as they have hitpoints left, after an attack only if every
  defensive building fell (`Battle.defencesDown`). They do not get the bonuses for troops; their own levels are their growth, and say how fast they walk: most of them go at about half of their pace
  from the 21st level on, and three tenths faster than that if they defend. The rest can be ended for a sixth of the Crowns that so much time costs elsewhere.
- **Commanders** need no training. Everybody who has been unlocked comes along to every attack and defends the town as well, one after the other, also while they learn (`Command.army`).
- **What only one General can do** is a tactic that names him (`TacticDef.general`, `content/arms.py`). Once his skill has been learned he brings a card of its own into the battle, and a tap on it is an
  order like that of any other tactic (`INVOKE`), as long as he is on the field: it happens around him, wherever the order says (`Battle.perform`). It is never used up in the stock. Sun Tzu calls
  a tank and drives everybody within six tiles on for 15 seconds, once in a battle; with his last skill there are two tanks, everybody strikes even more often, and he can do it again after 70 seconds.
  If he defends, he does the same by himself, the first time six and a half seconds after he has come out.
- **The Tactical Helicopter** comes in from the edge like a plane, and heals from the moment it is where it was sent; it does not fly home. As long as it has room, 15 at first, others can get down
  from it within six tiles where nobody can land by himself (`Battle.carrier`): between the houses, but neither on a wall nor on land nobody has cleared, and beside a house whose roof was
  meant. That is for the troops the player sends one by one, not for Generals, Commanders, detachments or troops of allies. Two skills of the University give it more room and let troops down farther away. In defence it only heals.
- **Detachments** (`Command`): the troops of one take 40 % of the room for ground troops, all of them together, of three kinds at most, and planes are in none, as in the research. Whoever finds no
  room in one marches beside it, so a town that has filled one before loses nobody. The player appoints who leads one, a Commander or a General who rides along; whoever leads none marches beside them. Only a
  Commander gives something to those who follow.
- **The Council Chambers** (`Council`, `content/council.py`): four Councilors a day come for nothing, others for Crowns. Each has one of eight duties and five benefits for each chamber; the first
  comes with the first quality, one more with each quality after it, and all before it grow by a step.
  - The **Primary Chamber** counts every day, the **War Chamber** in World Wars instead. One Councilor can sit in both only if they came twice.
  - A **Committee** works as soon as its head sits in the chamber. Every duty that somebody else there has brings a bonus, all of them a capstone as strong as the lowest
    quality among the members. Nothing of this is stored: it follows from who sits there. A law makes Councilors stronger, but not Committees.
  - **Fusion** turns three of one quality into one of the same or the next. After 25 fusions of a quality somebody of the next one comes for nothing.
  - Whoever is Epic or Legendary can be **exchanged** for a day for somebody else of that quality, at most five times, for Crowns that become more each time.
  - The **Collection** pays Crowns for everybody who comes for the first time, and has ten milestones.
- **The Museum** (`Museum`, `content/museum.py`) stands in every town as a ruin and can be repaired in the Gunpowder Age. An Artifact belongs to one of two halls and is of one
  type (Weapon, Armor, Jewelry, Pottery, Equipment, Legendary, Mythical). It gives something only in an exhibit for its type.
  - The **Main Hall** counts every day, the **World War Hall** in World Wars instead; it needs an Alliance Gate, and on War Day nothing in it can be changed. The levels of the
    house open the exhibits one by one. The Hermitage Museum, a wonder, adds one to each hall and sends a chest with Museum Resources every few hours.
  - Anybody can **craft** 162 of the Artifacts, for 100 Mysterious Fragments or 100 Crowns each, five at once for 475. Hall, type, piece and its five benefits are drawn. It begins with one star and one
    benefit, rarely with more. Every further star opens the next benefit and takes longer than the one before, from one hour for the second to three days for the fifth. Only one Artifact at a time can be
    worked on, and it leaves its exhibit for that.
  - Every benefit has ten **levels** for food, gold or oil and Blueprints, from 40 for the second level to 2,400 for the tenth; missing ones cost 2.3 Crowns each. Every level adds a point to the
    percentage. For Crowns one benefit of an Artifact can be **rerolled** as often as one likes, always the same one. It keeps its level.
  - 127 Artifacts are **Legendary**. Nobody can craft them: events, the season and Marco Polo bring them, and their benefits never change. Most of them have a **Mythical** version, stronger and
    with a sixth benefit.
  - The **Showcase** has up to three places for each hall. There a Legendary or Mythical Artifact gives a single benefit that the player chooses, unless the same one stands in an exhibit.
  - A **sold** Artifact brings Fragments and Blueprints, both by its stars and the levels of its open benefits: 25 and 15 for one star at the first level, 2,000 and 1,500 for five. A Legendary or a
    Mythical one brings Supplies, Researchers and Benefactors instead, by what its benefits give and by their levels (`Museum.price`). Selling is where nearly all Blueprints come from; chests hold a few.
  - Some benefits weaken the other side: its buildings, its defenses, its troops. All that weakens the same thing is added up and goes into the one sum told above. Coalitions fight in World Wars
    alone, so only Artifacts of the World War Hall have benefits for them. The record of a battle holds the
    result like everything else, so the battle knows nothing of Artifacts.
  - Five **Loadouts** for each hall keep which Artifact hangs where, so a whole hall can be exchanged with one tap.
- **The Manufactory** (`Manufactory`, `content/manufactory.py`) has five rooms.
  - **Production**: every slot makes one Material, ten at a time, until it holds a hundred. **Assembly** makes Components of Materials, by the clock.
    **Schematics** say what a Munition takes, and **Upgrades** lead a single piece up its levels.
  - **Outfitting** gives a piece to one kind of troops or defensive buildings, which has two places. The best building of a kind makes room for it, but only those that have the level it asks for get what it gives (`Growth.Fit`). Every level adds one gain: hitpoints, damage or speed of attack, or something the
    battle has to know, such as cover from planes, camouflage, a blast at the end, or repair while standing still or waiting to fly again (`MunitionTest`).
  - **Salvaging** a piece brings back half of what went into it. Whoever destroys a Manufactory in an attack and wins three stars takes some of the Materials nobody has collected.
- **Two lessons at once**: a second place in a house of lessons, or at the Blacksmith for a second upgrade, can be opened for good, for 1,000 Crowns. A town has the second upgrade
  as `secondStudy` only while there is one; when the first place is free it moves on to there, where an app that does not know it finds it.
- **Barbarians keep pace**: a barbarian town defends with the growth of whoever finds it, so growing does not make the search worthless.
- `BattleTest.growthOnBothSidesKeepsTheBalance` measures whether growth on both sides cancels out. With 60 % of an army and a blind attack, share destroyed:

| Age | Nobody has grown | Only the attacker | Both | Both, with a General |
|---|---|---|---|---|
| Gunpowder (7) | 81 % | 100 % | 57 % | 70 % |
| Atomic (11) | 71 % | 100 % | 40 % | 43 % |
| Information (15) | 66 % | 99 % | 42 % | 44 % |
| Robotics (18) | 54 % | 100 % | 32 % | 37 % |

- The same with a full council on top of that growth, everybody chosen for the battle: Rare at age 7, Epic at 11, Legendary at 15 and 18
  (`BattleTest.councilsOnBothSidesKeepTheBalance`):

| Age | Nobody has a council | Only the attacker | Both | Only the defender |
|---|---|---|---|---|
| Gunpowder (7) | 57 % | 60 % | 56 % | 52 % |
| Atomic (11) | 40 % | 40 % | 37 % | 35 % |
| Information (15) | 42 % | 45 % | 35 % | 34 % |
| Robotics (18) | 32 % | 37 % | 24 % | 21 % |

- The same with every exhibit of the Main Hall filled for the battle, two stars at age 7, three at 11, four at 15 and 18
  (`BattleTest.museumsOnBothSidesKeepTheBalance`). Nothing else is worth as much to one side alone:

| Age | Nobody shows anything | Only the attacker | Both | Only the defender |
|---|---|---|---|---|
| Gunpowder (7) | 57 % | 87 % | 65 % | 39 % |
| Atomic (11) | 40 % | 55 % | 37 % | 27 % |
| Information (15) | 43 % | 56 % | 35 % | 20 % |
| Robotics (18) | 32 % | 57 % | 27 % | 12 % |

- The same with Munitions for everybody who can carry them, on both sides (`BattleTest.munitionsOnBothSidesKeepTheBalance`). The Manufactory opens in the Industrial Age (9), with little to carry at first:

| Age | Nobody carries anything | Only the attacker | Both | Only the defender |
|---|---|---|---|---|
| Atomic (11) | 41 % | 42 % | 41 % | 41 % |
| Space (13) | 35 % | 36 % | 36 % | 34 % |
| Information (15) | 44 % | 49 % | 46 % | 42 % |
| Robotics (18) | 36 % | 59 % | 47 % | 25 % |

- **With the numbers of the research defenders gain more from growth than attackers do**, most of all from the Atomic Age on. That is how the research has it, so it was left alone. The same kind of
  attack on a War Base, by somebody who has grown just as far (`BattleTest.warTable`):

| Age | Nobody helps the owner | Everybody helps: donated troops, Generals, coalitions |
|---|---|---|
| Medieval (6) | 88 %, 4.2 stars | 16 %, 0.0 stars |
| Industrial (9) | 63 %, 2.3 stars | 39 %, 0.1 stars |
| Cold War (12) | 33 %, 0.0 stars | 23 %, 0.0 stars |
| Information (15) | 43 %, 0.4 stars | 36 %, 0.2 stars |
| Robotics (18) | 32 %, 0.0 stars | 27 %, 0.0 stars |

  Nobody aims in these attacks. How much better people do is not known; watch it in the test below.

**Not measured:** how long the climb takes real players, and how far somebody who plays for a year gets ahead of a newcomer of the same age. The
search looks at Medals and not at growth. Watch both in a test with people before a launch.

Calculated on 2026-12-30, by a program that plays one town by the rules alone, without Crowns, and assumes that a won raid brings half of what the towns of the age hold: with four visits a day and one raid in
each, age 4 comes after 2 days, age 7 after 14, age 10 after 220, age 14 after 780 and age 18 after about 1,750. No age is a dead end, not even without a single battle (calculated up to age 16); the
longest time without any XP was a week. Such a player makes no mistakes and never gets robbed, so real players will need longer.

## Every day (`Daily`)

A day begins at midnight UTC, for everybody at once. Only the nine goals change at 17:00 UTC (`DailyDef.goalHour`), as it was seen in the research; it names no hour for Strikes, laws and the councilors.

- **Nine daily goals** from the Bronze Age on; which nine depends on the age. Where a goal asks for battles against other towns, barbarian towns count too.
  A goal pays by itself as soon as it is reached and the stores have room. All nine open a chest. A new age pays every goal of the old one that fits the stores. When an
  alliance has completed all laws, the goal to contribute counts as reached.
- **Three Strikes a day** from the Gunpowder Age on, two more for Crowns. A Strike attacks a copy of a town of one's own age, so nobody is harmed: no troops are
  used up, no Medals move, there is no revenge. Its stars, up to 500, open the Strike Chest, 25 at a time, and it brings Sapphires: more for more stars, for more that is destroyed and for less time. If the copy held out, its owner can claim
  Crowns for one Strike a day. Against a copy everybody defends, whatever its owner has decided, and no Blessing works on either side.
- **The Victory Chest** begins with the attacks on other players, and what is in it follows from the Medals of whoever opens it: 15 stars won against other players open it, and 24 hours later the next one can be filled.
- **The league boat** lands at the Dock 23 hours after the last reward was taken. One of three or four rewards can be chosen; a higher league brings more.
- **Farms, Caravans and Oil Wells stop when they are full**, a Farm of the first level after about five hours.
- Expeditions, new Councilors and the prices of contributions to laws follow clocks of their own; see their chapters.

`Daily.settle` runs after everything that can make a difference (an action, a battle, a finished building, the hour of new goals), so it never matters when somebody looks.

## The living town

### The land (`Land`)

- **Game** comes within seconds in the first ages and every half an hour in the later ones, up to five animals at a time (when they come, a second one comes along; Stags count among them), and pays food or gold to a citizen who hunts it. The **stag** comes twice a day
  at the most, **trees and rocks** in three sizes every ten hours, **oil seeps** every day from the Enlightenment Age on, and now and then something to find or a camp of **mercenaries** to recruit. **Fruit Trees** and **Gold Mines** are planted and dug by the player and can be visited again and again. Each
  one costs more than the one before, and nothing makes them cheaper.
- **No visit pays exactly like another**: game, Fruit Trees, Gold Mines and the gold deposits bring up to a tenth more or less than the table says, an oil seep and the gold under ruins half to one and a half times that; only the Crowns of a Stag are always counted exactly. How much follows from nothing but the number of
  the visit, counted for each kind (`Land.nth`, `Land.found`), and so does whether a trade good comes along (`Land.along`). Whoever is home first has the lower number. So the phone knows it at once, a refused
  order changes nothing, and nobody gets a better one by waiting, or by calling somebody back and sending them again. What lies in amphorae and chests is always worth the same.
- **Whoever is out there comes home at once for Crowns** (`finish` of an `errand`), for the price of the time that is left; no minute of it is free. They bring the same as by themselves, and it counts for the
  same. Or they are **called back** (`cancelWork`): they bring nothing, and what they went for is as it was. Only of what it takes to clear trees and rocks one half is lost, however soon that is. A hunter
  does not turn round. A Fruit Tree or a Gold Mine that rests becomes **ripe for Crowns** in the same way (`ripening`), and stays so until somebody has been there. Speed-ups help with none of this.
- **The Animal Blessing** lets game come every 30 seconds in every age, as in the third one, and makes room for half as many more.
- What comes, and where, follows from a number both sides know, in the order of time. So a device shows the same animal at the same moment as the server, and it does not
  matter who looks, or when. Nothing on the land is ever in the way of a building.
- **Roads** begin at the Town Center and lead on from edge to edge. Travelers pay a toll there, more for every building that touches a road, and it collects for six hours at most. It is counted over the whole time and rounded only then. One tap brings in all gold, wherever it lies: the toll and what every Caravan has brought.
  All roads get better together.
- **Some things need the right place** (`Land.placed`, `Shield.over`): what is learned about Farms and Oil Wells on a road counts only for those that a road joins to the Town Center, and in the same way the Radar strengthens
  the defenses there, and Stonehenge draws travelers. Other lessons are for a Farm next to a Mill, an Oil Well next to a Refinery, Fruit Trees within three tiles of a Mill and Gold Mines within three tiles of a Market.
- **Emissaries** bring a chest for every new age, as soon as its upgrade begins, and seven to a newcomer, one after the other: that takes at least 52 hours. The chest waits on the land.

### People and feasts (`Folk`, `NewAge`)

These are only there to be looked at. No rule knows of them, and the server does not either.

- **Citizens** come out of their houses and run to wherever there is work, around the buildings and rather through a gate than over a wall, like the town's own troops (`Hometown.Way`).
  They work in the way of that work: they chop, gather, hammer and hunt. The others stroll, stop for a talk, and wave when they are tapped.
- **What they wear** follows from the age and the nation of the town. There are four sets, so it changes three times:

  | Nation | Ages 1 to 3 | Ages 4 to 6 | Ages 7 and 8 | From age 9 on |
  |---|---|---|---|---|
  | Greeks, Romans | brown and grey clothes | blue tunic, yellow dress | blue vest, red dress | brown clothes, long red dress |
  | English, French, Germans | the same | brown clothes, white headscarf | dark vest, brown and yellow dress | like Greeks and Romans |
  | Chinese, Japanese | the same | orange-brown clothes, teal dress | dark clothes, blue dress | dark clothes, blue dress |
  | Koreans | the same | cream shirt, pink and purple dress | teal vest, purple dress | like Chinese and Japanese |

  From age 7 on they hunt with a gun instead of a spear. A town that has not chosen its nation yet dresses like Greeks and Romans.
  A new age does not change the clothes of all of them at one stroke: each looks when they next do something else or go on walking (`Folk.Do`), and then the whole picture is exchanged.
  The ages are in `ArtBook.Clothes`, the pictures in `CITIZENS` in `looks.py`.
- **In a battle** the citizens wear what the defender's age and nation wear. They run to the Town Center and hide there (`Flight`). On a visit they stroll as they do at home.
- **A hunter** follows the animal, which gets away a few times; the last stroke falls when the hunt is over by the rules.
- **The army stands at home** (`Camp`; the places are in `Yard`): in rows of five before the Barracks and in the Mercenary Camp, of four before the Factory, one behind the other before the Airstrip. The
  distances are those of the research, and so is the number that is seen: 20 at a Barracks, 12 at a Factory, two at an Airstrip. Of a larger army every kind shows its share. Whoever is new comes out of the
  house, whoever leaves walks off the map, and the others move up. Everybody moves for 3 to 8 seconds and stands still for 3 to 8. A finger goes through them to the hall. On a weak phone half of the
  rows stand there, and at once. The houses of these three halls stand at the edge of their ground, so that the yard before them is free (`aside` in `looks.py`).
- **Smoke** rises over the Blacksmith as long as it has a chimney, up to level 9 (`Effects.Smoulder`).
- **One tap collects from every building of the same kind**, and with the toll come the Caravans that are ready. The number is green if something in the town raises what that building makes.
- **A new age** opens a window with everything it brings: how many more of each building, which troops, which Wonders to choose from. Then the town celebrates with fireworks over the Town Center and
  the houses. The device remembers which age the player has been told of, so nothing is missed if the age came while the player was away. News waits until the feast is over; a refusal does not.

### Where goods and time are kept (`Depot`, `Haste`)

| House | From | What it does |
|---|---|---|
| **Storehouse** | Bronze Age | Room for trade goods, for so many of each kind (the Town Center has room for four), some to buy for Crowns, and shipments: several goods of one kind go out (two to nine by the level of the Mill or the Market, one or two at an Oil Refinery), food, gold or oil comes back at once: half to one and a half times what the building says, by chance. The best Mill or Market of the town decides what goes out and comes back, whichever of them is asked. Only the server knows how much, so the phone counts on the least until the answer comes |
| **Archive** | Bronze Age | Every speed-up saves up to 8 % more time |
| **Temple** | Iron Age | Trade goods are given for a Blessing. Its level says which; three of the fifteen have to be learned as well, with the last levels of Zeal (`ItemDef.asks`) |
| **Vault** | Gunpowder Age | One deposit that no attacker reaches. It earns up to 5 % |

- **Crowns** finish work at once, buy what is missing for something, a Peace Treaty of 1, 3 or 5 days, or the second place for lessons and upgrades. The price for time grows more slowly
  than the time. The last five minutes are free for whatever is built, cleared, upgraded or learned, for what comes out of the Vault and for a General who recovers, and more of them with the Construction Blessing or for
  Greeks. They are not for lessons of the University, for training, the Manufactory, what the building of an event sends, expeditions, and whoever is out on the land (`Haste.freeMs`).
  Beside "Upgrade" and "Research" a second button, "Finish now", names one price for both: what is missing and the time.
  The step says which price the player has seen (`agreed`); if it takes clearly more by the time the server counts, more than a tenth, nothing is bought. Crowns are won in the
  game and never sold.
- **Manuals** lie in the inventory. A Wall Upgrade Manual raises pieces of wall and Gates without a price, one piece or all that are chosen: one manual for each up to level 7, more for every level
  after that, as many as the level asks for that is reached, and as many free citizens as the upgrade. Bastions take none. A General Upgrade Manual does the same for a General (`Haste.study`).
- **Speed-ups for learning** are for the Library, the University, the Blacksmith, the Generals and the drone. What makes an Artifact or a commander better comes sooner only with those for any work (`Haste.suits`).
- **Crowns make up for no more than the stores could hold** with troops, tactics, the drone, donations and laws, and the app says so (`Haste.holds`). With whatever is built or learned it does not matter.
- **Troops who fell last** can be trained again with one tap from the Iron Age on, for the common price, as many as quarters and queue have room for. The others stay on the list until the next battle, or until somebody trains them one by one.
- The **Advisor** lists what could be built next, the most useful first, what is cheaper than usual at the moment, and all work that could be hurried. It changes nothing.

### What an event can leave behind (`EventBuildings`)

The Reward Track of an event may hold a building: Safe House, Strategic Petroleum Reserve, French Consulate or Present Workshop. It waits in the inventory, stands for seven days
once it is put up, has something to fetch every few hours, and goes by itself. One of them can stand at a time. While an event lasts, Supply Drops land in the town, two at most;
what nobody opens goes with the event.

### Achievements (`Achievements`)

29 of them, with three tiers each, for what a town has done in its whole life. Every tier pays its Crowns once. Nothing is counted for them alone: they read the counters that
quests and daily goals use too.

### Quests (`Agenda`)

- **Age Quests** (`content/agequests.py`): every age from the second to the last has a chain of main quests and a number of side quests, 488 in all. Somebody from history opens and
  ends the chain of an age. A quest looks at the town as it is, so what was done before it opened counts too, and quests of earlier ages stay open.
  That holds for "Build a Barracks" as well: what stands in the town counts, not only what was built while the game counted. Otherwise a town that may not build another one could never do it.
- Farms and Caravans come with the third age, as in the research. Until then a town lives on its Fruit Trees, its Gold Mine and the hunt, so the first quest of all is to send a citizen into the Gold Mine.
- **The guide** leads through the first two ages, one step after the other, in the upper left corner. What else there is to do for the campaign, battles and allies is in the same window.
- A quest can show the way: "Show me" opens the window or finds the building it is about.

### The Encyclopedia (`content/encyclopedia.py`)

13 topics with 138 short pages explain the larger systems. No number is written into a page: it comes from the content, so a page stays true when a number changes. The question
mark in the corner of a window opens the page that fits it, and a test makes sure that every such page exists.

## New content without a new app (`GameData`)

Everything the game knows about ages, buildings, goals, events and rewards is one file, `astra-content.json`. The app brings the copy it was built with. If the server has another one, it hands it out, and the app keeps it.

1. `ASTRA_CONTENT` names a newer file. The server reads it once, at the start.
2. The session knows which version the app was told to use. If the server has another one by now, it says so at the next request; the app fetches it, keeps it and plays on, in the middle of a
   session too. What had not been sent yet is sent afterwards. A battle that has been offered is fought to its end first: its record is frozen, so the
   server accepts its orders with either version.
3. A picture that a newer file asks for and the app does not have is replaced by the nearest one it has: a level 19 looks like level 18 (`ArtBook.Shown`).

`GameData.Guard` refuses to start with data that would harm towns: something a town may own is missing or has fewer levels than before, an event is missing
whose rewards can still be claimed, or a file was changed without a new version. It names what is wrong. Everything else can be taken back by starting the
server with the former file. `content/preview.py` shows beforehand which events and seasons come when, and whatever a battle, a war,
an event, a season or a letter gives is written down in the table `ledger` (declaration D17.3).

| Only data | Needs a new app |
|---|---|
| events and goals of the kinds there are, on a date or in turn | a new kind of goal, bonus or reward |
| another age, more levels, prices, times | another rule of the town or the battle |
| more stops of the campaign, quests, destinations, rewards | new pictures, sounds and texts of windows |

This was tried with the finished app on 2026-12-25: while it ran, once in the town and once in the middle of a battle, the server was restarted with a file that
held an event for that day and a 19th age. The battle counted every order, the event appeared in the list, the Town Center could be upgraded, and the town
entered the 19th age. How to do it is in the [README](../README.md#new-events-and-ages).

## Pictures and sounds in a file of their own (`Obb`, `Store`)

On 2026-12-26 the owner decided: the assets are in an OBB file that is installed together with the app, and the game loads them from there, not from the server. The network is kept for what
players do with each other: actions, battles, alliances, wars.

| Where | What |
|---|---|
| `Astra.apk` | the program and Unity itself |
| `main.(version code).(id).obb` | 322 bundles of pictures and sounds (`assets/art/`), and what is under `Resources`: the list of all pictures, texts, and the game data the app was built with |
| server | game data that are newer than the app's ([above](#new-content-without-a-new-app-gamedata)), with their names in other languages. No picture, no sound |

- `AstraSetup` switches on Unity's "Split Application Binary". Unity finds the file by itself. The code asks for a bundle by its name, on every system in the same way; only
  the folder is another one, and on Android that folder is inside the OBB file.
- `AstraBuild` gives the file the name under which a phone looks for it. It belongs in `Android/obb/(id)/`; [`install-phone.sh`](../tools/install-phone.sh) puts both files on a phone.
- `AstraBuild` writes the same mark into both files. If the OBB file is missing, cannot be read or comes from another build, `Obb.Say` names it and tells the player to install the game again.
  Without the file there are no texts either, so this message stands in the code, in four languages.
- The app is signed, the OBB file is not. So the server's address counts as it stands in the app (`Phone.Written`), not as it stands in the file.
- For Google Play, which takes no OBB files from new apps, the same content travels in the bundle as a part that is installed with the app.
- New pictures and sounds need a new version: a new app and a new OBB file with a higher version code. Until then a newer age looks like the last one the app knows (`ArtBook.Shown`).

### From the rules to the screen

The research describes how the pictures of such a game are kept in many packages called bundles, and how one list connects them. Astra does the same, but its bundles come with the OBB file. So nothing is
ever downloaded: what the research calls "download what is missing or has changed" is here the installation.

The list is `art.json` (`ArtBook`). It holds names and places, no pictures. The rules say *what* there is, the list says *how it looks*, and `Store` fetches it:

    troop, level and nation  ->  look  ->  pictures of a movement  ->  sheet  ->  bundle  ->  screen
    archer, 11, england          unit/archer@england, 11   walk_se     units3-archer-england-0   units3-archer-england

The same list names a troop's weapon, and the weapon names its sound, what flies, and what happens where it hits (`fighters`, `weapons`).

| Bundle | Holds | Open |
|---|---|---|
| `town`, `town-roads` | trees, scaffolds, rubble, everything that looks the same in all ages; roads | always |
| `town0` to `town5` | buildings, walls and guns of three ages each | while a town of these ages is shown |
| `town3-ne`, `-m`, `-c`, `-k`, `-a` | the buildings of those ages that only one part of the world builds like this | the same, for its nations |
| `wonder-tikal` and 27 others | one Wonder each | where it stands |
| `units3-archer` and 215 others | one kind of troops, with all skins that three ages bring | while somebody of them is on the field, or stands in the town |
| `folk-...`, `animals` | the citizens of one part of the world; what lives in the land | in a town |
| `signs`, `windows`, `back-...` | signs, what windows are made of, one background each | signs and windows always |
| `menu`, `menu3-town`, `menu3-army` | small pictures of buildings and troops for windows | while a window shows them |
| `books`, `masters`, `museum`, `people` | what the Library, the University, the Museum and the Council show | while their windows are open |
| `fx`, `sounds`, `music` | what flies and bursts; what is heard | `fx` always, sounds one by one |

1. **Check.** `AstraBuild` writes down for every bundle its size, its checksum and what is in it. At the start the app makes sure that the OBB file belongs to it. A bundle is held against its checksum
   when it is opened. If one is missing or damaged, the game goes on without those pictures until a battle that is under way is over. Then it names the file and asks the player to install the game again.
2. **Choose.** A weak phone (`Device.Weak`) leaves out the largest size of everything that stands in the world and holds a quarter of it. The pack of the research has second, smaller copies for that;
   here Unity takes the next smaller size that every sheet carries anyway, so the OBB file does not grow. The large pictures of people, Artifacts, books and lessons in windows are halved in the same way.
   Signs, letters and frames stay sharp.
3. **Open late.** A bundle is opened when something in it is needed for the first time. The troops of a battle are read while the player still looks around (`Pictures.Ahead`).
4. **Draw and move.** [The client](#the-client-c01-c08-d1-d34) says how.
5. **Clean up.** On the way from one world to another (`App.Enter`, `App.GoHome`) the old one is taken down first, then `Store.Tidy` gives back what nobody shows any more, and only then the new one is
   built. So a phone never holds the town and the battle at the same time. The same happens after nine windows, and when the phone says that it runs short of memory. Whatever is still on the
   screen keeps its pictures, whoever else has forgotten them.

A picture that several ages share lies in the bundle of each of them, so that no town has to open the bundle of an age far away for one house. What four or more of the six parts share lies in `town` once.
A test (`EveryBundleHoldsWhatIsNeededTogether`) opens a town of every age and nation and allows eight bundles at most, none of them of another style.

What saves room, all of it known from the research: figures and guns are painted for one side and mirrored for the other; the colour of a side is dyed in; many pictures lie on one sheet; one skin that several ages
or nations wear lies there once; and smoke, fire and shots are used again instead of made anew.

Measured on 2026-12-27, on a computer and in the Android emulator, not on a phone:

| | Before | Now |
|---|---|---|
| sheets that the buildings of an English town of age 3 / 11 / 18 open, in million pixels | 56 / 84 / 87 | 12 / 45 / 46 |
| the same on a phone, reckoned from their size | 33 / 50 / 52 MB | 7 / 26 / 27 MB, on a weak phone a quarter |
| the whole game on a computer after town, battle and town | 1,190 MB | 773 MB, shown like on a weak phone 624 MB |
| bundles open in a town, on the way, in its battle, back in the town | everything stayed | 18, 9, 25, 19 |
| draw calls of a town in the widest view, of a battle with 25 people | 435, 234 | 317, 157 |
| from town to battle and back, in the emulator | not measured | 0.4 s each |
| the same on the computer | 0.3 and 0.1 s | 1.0 and 0.9 s, the limit is 2 s |
| OBB file | 153 MB | 160 MB |

The last two are the price: what was given back has to be read again, and pictures that several ages share lie there more than once. The computer unpacks the pictures in its processor, for it has no graphics
card; that is why its memory and its times are higher than on a phone.

On 2026-12-29 buildings, portraits, Artifacts and the pictures of lessons were taken from `RESEARCH-1229-HD.zip`, where they are twice as wide and high (`large` in `tools/art/pack.py`); troops stayed as they
were. The OBB file grew to 195 MB. In the emulator the sheets of a town of age 9 or 18 take 23 to 27 MB, as before, because the buildings had been drawn at that size already, only less sharply.

Unity packs the bundles once more inside the OBB file. A trial without that made the file 6 MB larger and nothing faster in the emulator, so it stays.

### What a building shows while it is not whole

The research lists for every building which picture stands for which state. `STATES` and `SITES` in `looks.py` follow that list.

| State | Picture |
|---|---|
| under construction | a building site for two or for three tiles with its scaffold; for barracks, factories, hangars, castles and the like a yard full of supplies; for a Wonder a site of its own |
| being improved | the building as it was, with its gun, behind a scaffold of its size |
| every level | a picture of its own, for many buildings another one for each part of the world |
| damaged | below 80 % of what it can bear it burns, until it is mended or falls |
| destroyed | rubble for one, two or three tiles, larger buildings the largest one grown. Bastions have ruins of their own. Walls and gates leave rubble too, traps leave nothing |

An archer who shoots at a tower shows how it goes together. The rules decide in one step whom the arrow hits and what it does. For the eye the bow is heard, the archer turns and draws, the arrow flies, chips
fly where it hits. Below 80 % the tower burns, and when nothing is left of it, rubble lies in its place. **The rules calculate it, the pictures only show it.**
For a second crossed swords hang over the first target that each attacker has chosen (`BattleView.Cross`).

## Saving (C14)

- The client applies an action to its own copy at once and sends it within 2 to 6 seconds. `Shown` is always the server's last state
  plus the unanswered actions. It is rebuilt from those two and never corrected by hand.
- Every action has an id and a sequence number. The server stores the answer in the same transaction as the change, so a repeated
  action gets the stored answer and is not done again.
- Steps that go out together keep their distance: each says in `ago` how many milliseconds before the request it was done, and the server carries it out at that moment (`Towns.play`). Otherwise a farm that
  is finished after three seconds would still be a building site for the next step in the same request, and the step would be taken back; after two minutes without a line that would hit much more. The
  phone's word has limits: no step is older than the last time the town was written, than the step before it, or than 3 minutes, and none lies in the future. Without `ago` a step counts as done now, so apps from before still work.
- **Both mean the same by a number.** Every building, animal, artifact and munition of a town has a number, given in turn. The phone numbers a new building at once and the player goes on with it, but the server
  hears of it a little later, and in the first ages an animal comes every few seconds: it may have been given that number on the way. So a step says in `made` which number the phone has given to the first thing
  it makes, and in `more` how many more there are after it. That number counts, and what has come by itself since then moves on to a later one (`VillageRules.makeWay`). Before 2026-12-30 one in twenty follow-ups
  on a line with up to 0.7 seconds of delay each way meant something else on the server, and once in a while another building. A number that belongs to a building, an artifact or a munition is never taken away;
  then the server gives its own and says so in the answer.
- **What nobody has confirmed is named below zero.** A step that goes on with something made in a step without an answer says -46: "what I called 46". Within a request the server remembers which number every such
  thing has got (`Village.numbered`), or that it was never made because its step was refused. Then whatever goes on with it is refused too, instead of hitting something else that has this number by now: a mine that
  the land has brought, or a house built on another phone. The phone plays the steps without an answer on the server's last state by the same rule, and writes the real numbers into them as soon as it knows them.
- Unsent actions are kept on the device and survive the end of the app. If another device has played in the meantime they still count: each one finds what it meant, or is refused.
- One device at a time. A second sign-in ends the first session, and the first device says so. A sign-in of its own can do that as well, if it gets through long after the app has given it up and signed in once
  more. So the app counts the sign-ins that waited in vain for five seconds or longer, also over a new start (without a network they fail at once and never leave the phone). If it hears within five minutes of one that its session is over, it quietly opens another one instead of saying that somebody
  else plays (`GameClient.astray`), and a battle goes on.
- Town state is one JSON document per player. Everything that is not an ordinary action of the town is also booked in `ledger` and stays there for 30 days.
- Progress is worked out from start times and server time. The clock of the device is never used.
- **The server's time never goes back** (`Onward`, the only clock anything reads). If the clock of its computer is set back, because it was ahead, the game goes on from where it was, two percent slower, until the
  computer has caught up. After a correction of a minute that takes 50 minutes, after an hour two days, after a day seven weeks: so long the game's day begins a little early, by half an hour less every day. Nobody notices
  anything else, and three minutes of battle lose 3.6 seconds, which the check of the orders allows. The log says when it begins and when it is over. A clock that is set forward is followed at once, like a time without a
  server. Every server writes into `server_here` how late it is there and looks into it every five seconds: so none stays behind another one by more than that, and one that is started anew goes on from there. If a clock was
  ahead by months, that would stay for years: then stop all servers, set `clock` in that table to 0 and start them again. What was written meanwhile lies in the future then, so do it soon or not at all.
- Town documents carry `SCHEMA` 11. Older ones are read and brought up to date: `OldNames` knows how everything was called up to schema 4, and pays back what a newer
  version has taken away. With schema 11 the first level of new troops is studied, Commanders come with the Castle, and the XP of a Wonder are spread over its stages: older towns keep all troops their Blacksmith has opened
  and all XP of their Wonders, and a lesson for the first level of a Commander is paid back (`Json.firstLevels`, `wondersOfOld`). **Protocols 17, 18 (2026-12-30) and 19 (2026-12-31)** came because battles play by version 10, then by version 11 and then by version 12, which an older app cannot show: it is asked to update instead. A new `SIM_VERSION` always needs a new
  protocol number, and a test compares the two. **Protocol 16 (2026-12-29)** came with the documentation of the research: buildings have their real sizes, prices are the
  normal ones and not those of a sale, and battles play by version 9. When an older town is read for the first time, `NewSizes` puts every building whose place has become too small onto a free one nearby, in the town, in its
  War Base and in its plans; nothing is lost. Migration `V17__war_as_documented.sql` came with it. With protocol 15 the ground grew to 60 tiles, Generals and the drone are trained for every attack (whoever would have gone with the next one still goes for nothing), and four
  Directives turned from lessons into charges (who knew one has its charges; a lesson under way is paid back). Since protocol 14 a troop level is claimed, buildings that are being upgraded do not shoot, and soldiers keep their way; saved battles from before still play as they did, and a level whose time is over when the server is renewed waits to be claimed. Since protocol 12 five perks of an alliance do something else than before, and one of them is part of the battle on the phone. Saved battles from before still play as they did. Protocol 11 brought everything under [Only what has changed](#only-what-has-changed); migration `V12__session_knows.sql` came with it and takes no time. Protocol 10: the numbers of the nations, the Rally, Glory and the Medals of an offer have changed. Protocol 9 gave nations more than one bonus. Migration `V11__rankings_and_many_players.sql` came with protocol 10; it packs every town, which took 20 seconds for 12,000, so make a backup before. Protocol 8 made equal troops join one entry of the training queue. Migration `V8__five_stars.sql` came with protocol 7. A battle or a World War that is under way when V8 runs ends without
  a result, because the rules of battle have changed.

### When the connection is lost

| For how long | What the player sees | What happens |
|---|---|---|
| up to 10 seconds | nothing | steps are carried out at once, kept on the phone in their order, and sent again after 1, 2, 4 ... at most 30 seconds |
| from 10 seconds | "Reconnecting... Your steps are kept" | the same |
| from 2 minutes | "Network Connection Error" with "Try again" | the town is closed, because the longer somebody plays on alone, the more of it the server may have to refuse. The app keeps trying and opens the town by itself |
| connected again | "Connected again. Everything is saved.", or a window with every step that could not be saved, and why | only after an outage of 10 seconds or more, or a start with steps left from the last time |

- Nothing is loaded anew because of a lost connection, and no step is thrown away. Only if another device has taken over are unsent steps given up, and the first device says how many.
- The time is counted from the first request without an answer (`GameClient.OutFor`), not counting the time in the background or in a battle. When the phone reports a network again, the app tries at once.
- A battle goes on without a connection and is never covered by the window. At its end the app reports it again and again by itself. The server waits 90 seconds longer than the battle can last; after that it counts
  the battle with the orders it has, and the player is told that the last ones came too late. An app that was put aside during a battle asks as soon as it is back whether the battle still runs. If its time is up, the
  picture ends at once, and the player reads that the battle was cut off. If the app was closed before the answer to the end of a battle came, its next start asks once more and shows how it went.
- **What may happen only once is asked for under an id of its own.** If there was no answer to the end, nobody knows whether it has happened. Whoever taps the same button once more within five minutes means the
  same, so the request goes out with the same id, and the server does it once (`GameClient.Once`). Of all searches only the one that costs gold needs this: the others cost nothing, and whoever taps once more means the
  army of now.
- **A battle that has ended on the phone** is kept there with all its orders until the server has confirmed its end (`GameClient.KeptBattle`). Whoever closes the game before that hands it in as a whole at the next start. It
  counts with everything, unless the server had to settle it before from the orders it had; the player is told which of the two it was (`Aftermath`).
- **An answer that knows less than the app** is one that has been overtaken, and is not taken. If it is more than a minute later than the last one and still knows less, the database had to be brought back from a
  copy: then it counts, and the app goes on from there (`GameClient.BroughtBackMs`).
- **A search is paid once.** If its answer comes when the time to look around is over, the app asks for somebody else and names the opponent nobody saw (`unseen`): that costs nothing, but only once for each fee. A copy of a search that was
  stuck on the line and arrives when the player has long looked further finds nothing, costs nothing and takes no opponent away: the server remembers the last eight requests of an account for a battle, in its working memory only (`Battles.searched`).
  What a search has found stays written down until the next search, also if a mission, a Strike or an attack in a war comes in between; the town that was found is free at once all the same.
- **If the server was away**, nobody's battle is settled in the first minute after it is back (`Battles.BACK_MS`): the phones have fought on meanwhile and hand in the rest.
- To begin the game, to look for an opponent and to begin a battle, a connection is needed. If only the answer to the beginning is lost, the battle may have begun all the same: the app stays with the opponent and
  asks again every few seconds, and gets the battle as it is. Whoever goes home instead has it brought to its end from there (`GameClient.SettleWhatHangs`), so the army is not away until its time is up.

### The rhythm

While the town is on the screen the app asks by itself (`GameClient.Tick`). In a battle it only sends orders. With an open line it asks when the bell rings, and otherwise every 90 seconds for everything
together, in case a ring got lost. This is how it asks without one:

| What | At home | With the window of the alliance or the war open | Nobody has touched the phone for a minute |
|---|---|---|---|
| Town, stores, events, raids | 30 seconds, 60 without an alliance | 30 seconds | 90 seconds |
| War: is there one, how does it stand | with the town | 20 seconds | with the town |
| Messages of the alliance | with the town | 10 seconds | with the town |

- All of it goes out in one request, `POST /v1/actions`: the actions that wait, and in `look` whatever is wanted beside the town. Nothing said means the town alone, so the plain question is `{}`.
  Whatever brings the town, actions for example, puts off the next question. War and messages go along with actions too, but not more often than every 30 seconds unless the player looks at them.
- **Actions** go out 2 seconds after the last one, together, but the first one never waits longer than 6 seconds: the server's time counts for building and training.
- While somebody attacks the town, it is asked for every 10 seconds. The first touch after a quiet while asks at once if the town is older than 30 seconds (60 without an alliance).
- 90 seconds are well below the three minutes after which a player counts as gone and can be attacked, and below the 110 seconds for which the server keeps a silent line open.
- **Orders of a battle** go out after 2 seconds, then every 10 seconds, when the app is put aside, and with the end. A dead battery costs 10 seconds of orders at most.
- A question that fails is simply asked again the next time. Unread messages are counted on the alliance's button.
- After 20 minutes without a touch the app stops asking and says so; one tap takes the player back. Its town counts as asleep then and can be attacked.
- After three hours of play without a break it shows a number of six digits, to be typed within 30 seconds (`Presence`). The right one brings another three hours, and without it the game stops in the same
  way. It asks neither in the first steps nor in a battle. The server hears nothing of it.

The older routes `GET /v1/war/sign` and `GET /v1/alliance/news` still answer. The app uses only the second one, with `before`, for [older entries of the board](#chat-alliances).

### The line (`Lines`, `Bell`, `SocketLine`)

Since 2026-12-29 the app and the server talk in two ways. The researched game has both too: requests over HTTP as the base, and a WebSocket beside it that a switch of the server turns on.

| | HTTP | The line (WebSocket, `/v1/line`) |
|---|---|---|
| What | signing in, game data, everything a window shows, looking for a battle, its start and its end, alliances, rewards | actions, looks at the town, war and board, orders of a battle, and the bell |
| Who begins | always the app | the app asks, and the server rings |
| If it is missing | the game cannot go on ([when the connection is lost](#when-the-connection-is-lost)) | HTTP does all of it, in the rhythm above. The player notices only that news comes later |

- **It is no second door.** A line is opened like any request, with the key of the session, and passes the same gate. What comes over it goes through the same code as `POST /v1/actions` and
  `POST /v1/battles/{id}/orders` and is answered with the same status and the same words (`Lines.java` describes the messages). There is one line for each player; a new one takes the place of the last.
- **The bell says only where to look**, in one byte: the town, the board, the war. The app then asks as always and gets what has changed. So nobody has to know on the way out what an app already has, a lost
  ring does no harm, and there is only one way in which a town reaches the phone.
- **When it rings** (`Bell`): somebody scouts or attacks the town, and when it is over; messages, calls, requests, help, donations, laws and ranks in the alliance; every step and every attack of a World War; the
  result of a Friendly Challenge; and when another device signs in, so the first one says so at once. Never before the transaction is through, never for whoever did it, and all that happens within 50
  milliseconds rings once. What has no bell comes with the next look, after 90 seconds at the latest: letters to everybody, the beginning of an event, a friend who has reached an age.
- **It rings once until the app has looked.** The app looks at most once in a second, and at the board every ten seconds and at the war every twenty unless the player has them open.
- **Nothing is lost when it breaks.** The research describes a mistake of the other game: a message counted as sent although the socket was not ready, and then took no other way (HZ-16). Here an action counts as
  sent only when the server has answered it. If the line breaks the same request goes out over HTTP at once; its numbers make a repeat harmless. If no answer comes within 5 seconds the line is given up.
  `LineTests.HoweverOftenItBreaksNothingIsLostOrDoubled` loses requests, answers and lines at random.
- **A new line** is tried after 2 seconds, then after twice as long, up to 10 minutes, and never by all apps in the same moment. Where a network lets no WebSocket through, that is all it costs.
- **Coming back** (`GameClient.Back`). An app that has been put aside does not read answers: the one to its last request is read when the player returns, perhaps hours later, and the time in it is that
  old. The clock of a phone may have stood still as well. So the app asks once more on every return, whatever was on its way, and until then an old answer does not turn its clock back.
- When the app is put aside it hangs up. The server gives up a line on which nothing was said for 200 seconds.
- **Several servers.** Nobody knows which server has the line to a player. So a server that is not alone also writes its rings into the table `ring`, and each looks there twice a second (`V19__bells.sql`). They
  find out by themselves whether there are others. The entrance has to pass a WebSocket on; `server/entrance.conf` and `tools/units.py` do.
- `ASTRA_LINE=false` turns it off for everybody, without a new app. Apps from before know nothing of it and go on as they did: the protocol did not change for it.

Measured on 2026-12-29 with 12,000 players at once for 40 seconds, after all had signed in: 100,000 towns, seven players in ten in an alliance with eleven others who are there, one server with 3 cores, MySQL
with 4, on a computer with 16 cores that had other work as well. Each player acts every 20 seconds, writes to the alliance every five minutes and fights every ten.

| | HTTP alone | With the line |
|---|---|---|
| half of the messages reach an ally after | 18.9 s | 0.12 s |
| requests and answers with their headers, a second | 369 KB | 246 KB |
| requests a second / rings a second | 941 / none | 1,193 / 241 |
| half of the actions answered in / 95 % | 36 / 85 ms | 35 / 91 ms |
| cores in use: server / MySQL | 2.21 / 0.59 | 2.43 / 0.63 |
| memory of the server | 0.9 GB | 1.3 GB |

So the line is quicker and carries a third less, and costs the server a tenth more work, because allies look when it rings. All 12,000 lines stayed open. Whoever is in a battle hears of the rest after it. Bytes are counted
without those of TCP and TLS. A line that is silent takes 16 KB of the server's memory and an HTTP connection 7 KB. With Tomcat's own buffers of 8 KB it was 50 and 19 KB, and with them the first try with 12,000 lines ended
because 2 GB were not enough (`AstraServer.LINE_BUFFER`, `smallBuffers`).

Tried on 2026-12-29 with the app itself in an Android emulator, two servers on one database and `server/entrance.conf` before them. An ally writes on the other server: the phone shows it within about a second.
The server with the line stops: three seconds later the app has a line to the other one. It is killed in the middle of a battle: the battle goes on and counts, with the same result on both sides. Aside and back:
the line closes and opens. `ASTRA_LINE=false`: the app plays over HTTP and shows the message with its next look. The same line over TLS (`wss`), with a certificate made for the trial. Not tried: a real phone, and the
network of a phone company.

Tried the same day in networks made bad on purpose. Slow, with 150 to 400 ms each way and stalls: a message is there within two seconds. A line that is refused, or left without any answer: HTTP alone, and the line is
tried less and less often, every ten minutes at last. Wi-Fi away for 45 seconds and back: HTTP is there after four seconds and the line one second later. A connection that goes silent without an error, as a change of the
radio cell may do it: if the player does nothing, up to 95 seconds pass until the next look finds out; an action finds out after five. No message was lost in any of them.

Unity's `ClientWebSocket` is not .NET's: without a network, or with a server that says nothing, its `ConnectAsync` never ends and does not listen to its token. `SocketLine.InTime` therefore waits no longer than it
should, and `tools/check-line.sh` tries that in Unity's own runtime, because the tests in .NET cannot see it.

### Only what has changed

What the phone already has is not sent again.

- **The town.** The server gives every town it sends a `mark`, a sum of everything in it except the time (`Slim.java`). The app names the mark of the town it has in the header `Town`, or `none`. The
  same mark: the answer holds the time and the revision. Another one: `change` says what is different (`Change.java`, `Change.cs`; the form is described there), and `sum` is taken from the town's
  digest. The app applies the change and compares the sum. If it does not fit, the app asks again and gets the whole town. `GameClient.Misfits` counts that; the end-to-end check demands 0.
- To make a change the server needs the town the app has. It keeps the last two of every player in memory, packed, 128 MB altogether (`ASTRA_TOWN_MEMORY_MB`),
  and drops what was not needed for the longest time. What it does not have, for example after a restart or on another server, costs one whole town and nothing else.
- **The next start.** When the app is put aside it keeps the town with its mark (`GameClient.Rest`), so the next sign-in brings only what has changed. A file that is damaged or belongs to another
  account is not used.
- **The game data and the names in other languages** come with the app, in the OBB file. The sign-in names their checksums. Only if the server has others does the app fetch them, once.
- **A battle.** The next opponent brings only what is different from the one on the screen: the own army is not sent again. The start brings only what scouts could not see. If a change does not fit, the app
  asks again and gets everything. An order is five numbers.
- **Windows** that ask again and again name in the header `Has` the sum of the answer they have. The same: 304, and nothing in it (`Lean.java`).
- **What goes without saying is left out**: fields with their usual value, questions that were not asked, and actions that were done. Only refused ones are answered.
- **Headers.** The sign-in writes the protocol and the version of the game data into the session (`V12__session_knows.sql`), so later requests carry only the key, which is 22 letters, and the
  mark. Answers go out with their length.
- **The usual texts are known beforehand** (`Wire.java`, `Wire.cs`, protocol 13). In a short text packing finds nothing to save. So the app and the server both have the same 4,295 letters of what usually
  stands in requests and answers, made out of recorded ones, and only what is different travels, in both directions. A request with some actions takes 68 bytes instead of 169 on average, a short answer
  69 instead of 198. The first byte of a text says whether it is packed and with which usual texts; so the headers that would say it are gone too. **These texts must never be changed**: apps that are
  already installed could not read the answers. Others get another number. `golden/wire.json` holds both sides to the same. Whoever does not say `User-Agent: Astra/1`, curl for example, gets JSON.
- **One answer instead of two.** The sign-in also brings the war and the board, and an offer brings the town after the fee.
- The server keeps a connection open for 110 seconds, so that the greeting, which costs more than a question, happens once.

Tests and tools that do not send the header `Town` get whole towns and every answer.

Measured on the line on 2026-12-28, headers included, up and down together: the phone app in an emulator, towns of the ninth age, in an alliance at war where it says "a minute".

| | Protocol 10 | Protocol 11 | Protocol 13 |
|---|---|---|---|
| first start after the installation | 3 requests, 187 KB | 1 request, 6.3 KB | not measured |
| any later start | 2 requests, 7.0 KB | 1 request, 0.9 KB | 1 request, 0.7 KB |
| a minute in the town | 6 requests, 4.6 KB | 2 requests, 1.1 KB | 2 requests, 0.7 KB |
| a minute without a touch | 6 requests, 4.6 KB | 1 request, 0.5 KB | 0.7 requests, 0.2 KB |
| start of a battle | 5.6 KB | 2.6 KB | 2.2 KB |
| orders of the first 31 seconds of a battle | 16 requests, 13.7 KB | 4 requests, 2.4 KB | not measured |
| a window that asks again and nothing has changed | 0.9 KB | 0.3 KB | not measured |

The two minutes of protocol 13 are calculated from one measured question (357 bytes) and how often it is asked. Five times collecting, sent together, take 0.5 KB instead of 0.8 to 1.0.

The next opponent after the first one takes 2.9 KB to answer instead of 4.5. The battles were not the same ones, so those lines vary with the number of orders.
### Many players at once

The number of players is not limited anywhere. What was done so that one server carries many, and what a second one changes:

- **Little per request.** Towns and battle records lie packed in the database (`Packed`, the form of MySQL's `COMPRESS`), and the server does the packing, because servers can be added and the database cannot. "Who is there" is
  written for everybody together every two seconds. Several rows go out as one question (`Many`). The frequent question whether anything has changed is answered from indexes, without unpacking a town.
- **An action writes only what it has changed** (`Stored`, `V15__steps.sql`). `village.state` holds the whole town, `step.changed` what has changed since, in the form of `Change.java`, a few hundred
  bytes. Before it is written the server applies it and compares. The town is written whole with the first action of a session, when the change grows beyond a quarter of it, when nation or age
  change, and by everything that is not an ordinary action.
- **No lock for an action.** One question reads the town together with the session, one statement writes the change, and only if the town still has the revision it was made from. Otherwise it is done again
  under a lock. Orders of a battle go the same way.
- **No row for each action.** The app sends one request after the other, so only the last one can have lost its answer. `step.done` keeps how that one was answered. When the next session begins, it moves to
  `action_log`, where it stays for 14 days, together with the numbers of requests outside the ordinary actions.
- **One trip for many** (`Coach`). Reading and writing wait 5 milliseconds for others (`ASTRA_GATHER_MS`), regular looks 20, and travel as one question, one write and one commit. What is wrong with one is no
  harm to the others. The more players there are, the fuller the coaches, and the database is asked hardly more often.
- **Nothing is fetched that is here already.** A server remembers the packed towns by their revision (`ASTRA_ROW_MEMORY_MB`); the database says each time which one counts, and sends a town only if it is another one.
  Whose a session is is remembered too, and proven with the question that reads the town. The answer to an action may repeat what waits outside the town (letters, raids, help, events) if the server
  has looked less than 25 seconds ago; every regular look and every other request asks anew (`Around`).
- **One virtual thread for each request**, few lines to the database (`ASTRA_DB_POOL`), up to 100,000 open connections (`ASTRA_CONNECTIONS`).
- **Never ask the database inside `synchronized`.** With Java 21 a virtual thread that waits there keeps a processor. With two of them a few such threads were enough: at the load of 10,000 players the server gave
  no answers at all until the lines to the database ran into their time limit. `Boards` did that. Now it uses a `ReentrantLock`; while one reads, the others see the list from before; and whoever is in a transaction
  never waits for somebody who still needs a line (`BoardsTest`).
- **Nothing that grows with the number of players**: places are counted to 10,000, opponents are found by a random lot, lists are shared.
- **Any number of servers.** A server keeps nothing that another one needs: only towns for the changes, lists for ten seconds and the count of requests. `docker-compose.many.yml` puts several behind one entrance
  (`server/entrance.conf`). A player stays with one server, so changes stay small. If it stops, another one takes over at once.

Measured on 2026-12-27 with `tools/load/Load.java`: 12,000 towns, server, MySQL and the simulated players on one computer with 16 cores that was also doing other work (load about 30).

| | Before | Now |
|---|---|---|
| most requests in a second | 973 | 2,380 |
| 10,000 players at once | ended at 8,192 connections; half of the questions took more than 3.5 s; 715 gave up | all 10,000 in; half of the questions under 3 ms, 95 % under 0.43 s after the first rush; 18 to 87 gave up |
| 2,000 players | 5.4 ms for news, 1.3 cores for the server and 1.1 for MySQL | 3.1 ms, 1.0 and 0.5 cores |

A player asked about 0.14 times a second then, so 2,380 requests were some 17,000 players. That is a calculation; no more than 10,000 were tried. With protocol 11 the regular questions and the orders come less often. A short run with 2,000 new towns on 2026-12-28, without battles, had 113 requests a second,
half of them answered in 5 ms, and none failed. When 10,000 sign in within ten seconds they wait some seconds.
With two servers behind the entrance and 300 players one server was stopped in the middle: everybody went on playing, one request failed.

**Protocol 12 and protocol 13**, measured on 2026-12-28: 2,000 lines, towns of the fifth to the fourteenth age, seven in ten in an alliance, with battles. MySQL had 1 core, the server 2, and
the computer had other work as well. The later pairs asked as often as 5,000 and 10,000 players do; so many were not there.

| | 2,000 players: 12 | 13 | as 5,000: 12 | 13 | as 10,000: 12 | 13 |
|---|---|---|---|---|---|---|
| cores in use: MySQL / server | 0.41 / 0.48 | 0.23 / 0.37 | 0.99 / 1.01 (MySQL full) | 0.45 / 0.83 | 1.00 / 1.08 (MySQL full) | 0.82 / 1.57 |
| questions to the database in a second | 1,706 | 368 | 4,113 | 597 | 4,057 | 1,014 |
| commits of transactions in a second (single writes not counted) | 171 | 18 | 427 | 19 | 342 | 49 |
| binary log in a second | 599 KB | 151 KB | 1,411 KB | 231 KB | 1,144 KB | 505 KB |
| redo log in a second | 478 KB | 312 KB | 1,091 KB | 781 KB | 1,045 KB | 1,736 KB |
| sent by the database in a second | 1,251 KB | 387 KB | 2,947 KB | 774 KB | 3,229 KB | 1,377 KB |
| half of the actions answered in / 95 % | 11 / 16 ms | 26 / 62 ms | 306 / 1,794 ms | 20 / 64 ms | 1,733 / 5,075 ms | 63 / 1,049 ms |
| requests in a second | 116 | 115 | 274 | 279 | 344 | 564 |
| refused as busy in the whole run | 0 | 0 | 37 | 0 | 1,310 | 0 |

At the highest load protocol 12 answered fewer requests, so its lines are not lower because it did less for each: MySQL was full.

With few players an action waits some milliseconds longer than before, for others to travel with. Nobody sees that: the phone shows it at once anyway.

**The limit is the one database.** Servers can be added, but all of them ask the same MySQL. More memory and cores for it come first (`ASTRA_DB_MEMORY`). After that come more units.

### A million towns

Astra is laid out for **1,000,000 towns and about 12,000 players at the same time** (2026-12-29). One MySQL and one server carry that; units are not needed for it.

**Measured** on 2026-12-29 with `tools/load/Load.java`: 1,000,000 towns of all ages, 350,000 of them in 7,000 alliances, 2,000,000 battles of the last 60 days, and 12,000 simulated players who asked as often as the app does.
MySQL had at most 4 cores and 9 GB, the server 3 cores and 3 GB. Database, server and the simulated players were on one computer with 16 cores that was also busy with other work.

| 12,000 players, after the rush of the beginning | Before | Now |
|---|---|---|
| MySQL / server, cores in use | 0.78 / 1.63 | 0.55 / 1.55 |
| pages MySQL looked at in 47 seconds | 21.4 million | 3.4 million |
| clean-up of battles, every 15 seconds | 3.6 s, and longer with every day | does not show |
| half of the actions answered in | 31 ms | 33 ms |
| requests in a second | 676 | 683 |
| errors of the server | 0 | 0 |
| one battle on the disk, with 40 orders | 16.9 KB | 7.7 KB |

When all 12,000 sign in within 20 seconds, the server is short of processor time, and some wait up to 24 seconds. That is no ordinary case: whoever plays keeps the session when the server starts again. Of the simulated players,
4 to 32 in a run gave up, before and after. Nobody has tried this with real phones.

In this table most of the towns had hardly any troops, so there were few battles. **With a full army in every town**, measured again on the same day without old battles: about 16 battles began in a second on average, no search was refused for want of an army, and the server
made no errors. MySQL used 0.59 cores and the server 1.70.

**Lists of the best and payments (2026-12-31)**, with 300,000 towns in one event and the wars of a month: a list of the best comes from an index in just its order (`V22`), so 40 looks at once take 0.1 seconds and not five. A war that is over
says itself that it still owes something (`war.owes`): to find the next player to be paid takes a millisecond at most, and took half a second.

**What is kept, and for how long.** Whatever is written down leaves again one day (`Sweeper`), so the database stops growing. It goes in portions, so that nobody waits for it:

| What | Leaves after |
|---|---|
| battles with their replays and what stands about these on the boards of alliances, World Wars that have been paid out, bookings in `ledger` | 30 days (`ASTRA_KEEP_DAYS`); World Wars a day later |
| news and messages of an alliance, applications that nobody has answered | 30 days; complaints 90 |
| live events with everybody's points, letters | 30 days after the last day to claim |
| answers in `action_log` | 14 days |
| the ranks of a season | when the season after the next one begins |

The research does not say how long the game it describes keeps such things; these are Astra's own numbers. Battles used to stay for ever without their replay, and bookings, wars and news for ever as they were.

- **A battle is packed harder than a town** (`Packed.keep`), because it is written once and stays for weeks. Its orders are packed when it is over. A battle took a page of the disk of its own before, now two or three share one.
- **One booking is one row** in `ledger`, with everything that changed hands in `amounts`, instead of one row for each kind of goods.
- `V18__nothing_grows_for_ever.sql` brings an older database there. With a million towns, 2 million battles and 5 million bookings it took 2.5 minutes, and the server does not answer meanwhile. Make a backup before. Afterwards the
  server clears away what is too old; 1 million battles took a few minutes.

**How much disk**, calculated: towns and everything around them 5 GB. Battles 7.7 GB for each million, so 230 GB if there are a million a day. The binary log of three days about 80 GB. 500 GB leave room. If there are more battles, make `ASTRA_KEEP_DAYS` smaller.

### A second database

`tools/standby.sh` sets up a second MySQL with MySQL's own replication, watches it and lets it take over. How to use it is in the [README](../README.md#a-second-database).

- **Nothing counts before both have it** (semi-synchronous replication). If the second one does not answer for a second, the game goes on without it, and `status` says so; from then on until it is back, a failure of the first one can lose something.
- **The standby only reads** (`super_read_only`, kept over a new start), so nobody can write into the wrong one.
- **A person decides to take over, not a program.** With only two databases none of them can know whether the other one is broken or only the line between them, and two that both write would each have other towns.
- `begin` refuses to overwrite a database that holds towns and is no standby, unless told `--replace`. `takeover` on purpose lets the first one only read, waits until the second one has everything, and takes it back if that does not happen within two minutes.
- While a database is away or only reads, or dies in the middle of a change, the server answers `BUSY` and not `SERVER_ERROR` (`Web.Failures.databaseAway`). After four `SERVER_ERROR`s in a row an app gives up the actions it has not sent yet; with `BUSY` it keeps them.

**Tried** on 2026-12-29 with 1,500 towns and simulated players on one computer: the main database was killed during play. All 2,651 numbers a second program had written one after the other and got confirmed were on the standby, and 12 seconds after the
crash the game ran again, with the commands typed by a script. A switch on purpose took 1.3 seconds, plus the start of the servers.

With **a million towns** and 12,000 players, over a line made slower on purpose (1 millisecond there and back):

| | One database | With a standby |
|---|---|---|
| half of the actions answered in, the rush of the beginning included | 43 ms | 51 ms |
| one commit | 5.3 ms | 10.7 ms |
| MySQL / server, cores in use | 0.59 / 1.70 | 0.57 / 1.73 |
| cores of the standby | | about 0.2 |

Copying everything to the standby took 16 seconds, and after a crash the game ran again in 8. The standby was never more than a second behind while they played. A backup was started as a database of its own: every town was the same, and the game ran on it.
`tools/watch.sh` tells somebody when a server, the standby or a disk is in trouble. Tried once each: the standby stopped and came back, the main database was killed and came back, the server was gone, a disk was too full.
Not tried: two real computers with a network between them, and a copy with a month of battles.

### Many units

Only for far more players than [a million towns](#a-million-towns) bring. It was built when the goal was **1,500,000 players at the same time** (2026-12-28). No single database carries that, so the players are spread over **units**. Each unit is a whole Astra with a MySQL of its own and one or more
servers. Raids, alliances and World Wars happen inside a unit, so none of them ever needs two databases. A second unit adds as much room as the first one has. The research says nothing about how the servers of
the game it describes are divided; this is Astra's own.

Players are not told about units and do not choose one:

| What | How |
|---|---|
| a new town | is founded in the first unit with room (`ASTRA_UNIT_PLAYERS`, 20,000 at once), so that there is always somebody to meet; if all are full, in the emptiest (`Crowd.places`) |
| finding the right unit | the token says it (`7.x…`; unit 0 has none in front), and the entrance reads it. Who signs in has no token yet: any server passes the request on (`Abroad`) |
| joining an alliance in another unit | the town **moves there** and keeps its number, its Medals, log, letters, friends, events and devices (`Moves`). The app is told `CONTENT_STALE`, signs in and asks again, as it always does. With the real app code it took 0.23 s |
| leaderboards of players and alliances | one for all. The servers exchange their best fifty every 20 seconds (`Crowd`), and one's own place counts everybody |
| finding an alliance by its name | in all units, from three letters on. Recommendations come from one's own |
| Recruit Codes and codes for Link Device | work everywhere: in units other than 0 they have two letters more that name the unit |
| live events | the same everywhere at the same time: unit 0 sets them |
| visits from a leaderboard | asked for in the other unit |

**What stays inside a unit:** opponents for raids and World Wars, the leaderboards of an event and of the season, and with them the rewards for places. So there is a first place in every unit. A Revenge against somebody
who has moved away is not possible ("There is nothing here"). A town cannot move while it is in a battle, is being attacked, or waits for the end of a World War.

**No town is lost or doubled.** In one transaction everything that belongs to a town leaves the tables and becomes a package in `leaving`. The package is sent until the other unit has confirmed it. Each move has a number, so a package that
comes twice changes nothing. If the other unit runs another version, the town comes back. If it stops in the middle of it, the player waits until it runs again. The account stays behind as a stub with the
name and the new unit, for old opponents and for the next sign-in.

**Numbers.** Towns, alliances and battles of unit 3 begin with 3,000,000,000,000 (`Numbers`). A database remembers its unit, and a server with another `ASTRA_UNIT` does not start.

**Measured** on 2026-12-28 with one, then three units on one computer, about 80 % of which was busy with other work. Every database had 1 core and every server 2:

| | Players at once | MySQL, per unit | Server, per unit | Half of the actions answered in |
|---|---|---|---|---|
| one unit, new towns | 2,000 | 0.23 cores | 0.26 cores | 8 ms |
| three units, new towns | 6,000 | 0.24 cores | 0.28 cores | 10 ms |
| one unit, towns of the fifth age, seven in ten in an alliance, with battles | 2,000 | 0.43 cores | 0.40 cores | 11 ms |

With as many requests as 5,000 grown players make, the one core of MySQL was full and answers took 0.7 s. That was protocol 12. With protocol 13 the same load took 0.45 cores
([Many players at once](#many-players-at-once)).

**What 1,500,000 take. This is a calculation; nobody has tried more than 10,000 at once in one unit and 6,000 in three:**

| | For one unit of 20,000 | For 75 units |
|---|---|---|
| MySQL | about 2 cores in use (4.3 with protocol 12): one computer with 4 to 8 | 75 computers |
| servers | about 4 cores in use: two computers with 8, so that one can stop | 150 computers |
| entrances | | 15 at 100,000 connections each, and some to spare, behind one address |

Before that many players come, it has to be tried with computers of that kind: first one unit with 20,000, then ten. Every unit needs [a second database](#a-second-database). **Not built**: monitoring that shows how busy everything is (`tools/watch.sh` only says what is broken), and moving a town by hand to empty a unit.

### Serious errors

The game stops when nobody can say any more whether what it shows is right: after an error nobody has thought of (an exception Unity reports), when the town
cannot be computed, or when the server fails four times in a row at the same actions while it answers everything else.

- A running battle is fought to its end first. Its orders are safe, and what is wrong with the pictures does not decide it.
- Then everything is covered, and one button loads the game and the town anew, as if the app had been closed. Only the player presses it, so an error at the start
  cannot turn in circles.
- Actions that had not been sent are sent afterwards. Only if they are the cause are they given up.
- The app tells the server what the error was; see [what the server notices](#what-the-server-notices-watch).

### A phone without room

The storage of a phone can be full to the last byte, before the game begins or while it runs. Before it begins, Unity says so itself. While it runs, nothing can be written, and what was there before stays.

- **Before a town is founded the app tries whether there is room** (`GameClient.RoomKey`), so that a full phone does not leave a new town behind on the server at every start.
- **What the server knows as well is then not kept** (`GameClient.Keep`): the steps not yet sent, the town, the game data, the words. The game goes on without a word; only what the player did in the
  last moments before closing the app without a connection can be lost.
- **The key to the town is known to nobody else** (`GameClient.KeepAccount`). A newcomer who cannot keep it is told to make room, and every new try is for the same town, not for one more. A code from another
  device is not used up before it is certain that the new key can be written.
- `FullPhoneTests` plays all of that with a store that refuses to write.

### Locks

Every change to a town happens under a lock on its row. Whoever needs several rows takes them in this order, and so two requests can never wait for
each other: battle, alliance, member, towns by rising account id, requests for help, war, war bases, events, season (that it is over, players by rising id, then alliances). Transactions
run at READ COMMITTED: whoever has waited for a lock must see what the one before has written.
Of the two bases of an attack in a World War the one of the first side is always taken first. The note that an alliance's Medals have to be added up comes last of all. Offers, battles and requests to join are
looked up first when they are too old and then deleted by their numbers: a `DELETE` along an index also holds the next row, which is still in use, and then the database has to break off one of the two (found on
2026-12-30 in a test world that lived through months; `KeepTest`). What nobody changes any more, such as news, logs and bookings, is cut off at its old end at once.

**Whoever only looks takes one line to the database.** A query inside the reading of another one takes a second line, unless both belong to one transaction. With all lines in use everybody would then wait for one that
nobody gives back. `WarTest.everyLookGetsAlongWithOneLine` takes away all lines but one and looks at everything.

## What the server is for

The owner's summary of the research (2026-12-27): the server is record keeper, referee and meeting point; it runs neither town nor battle live. Compared with Astra:

| The research's server | Astra |
|---|---|
| Signs players in; screens for update, maintenance, blocked region, second device | the same, see [who gets in](#who-gets-in-doors) |
| Keeps town, stores, army and research; every start loads the town from it | the same. What was not sent yet waits on the device and follows |
| Gives the time; a changed clock makes the game begin anew | gives the time with every town. The date of the device is never read, so there is nothing to notice and no reason to begin anew |
| Says which data and which pictures to use | game data and words: the same. Pictures and sounds come with the app (OBB), never from the server: the owner's decision of 2026-12-26 |
| Finds opponents, locks the target, keeps the result and the replay | the same |
| Members, chat, donations, laws; pairing, phases and results of wars | the same |
| Crowns, purchases, random rewards | the same, without purchases: nothing is sold |
| Events, medals, leaderboards | the same |
| Changes every few seconds, questions every 10 to 30, retries, "Try again" after an error | the same, see [the rhythm](#the-rhythm). Unsent actions are kept, not lost |
| Unknown whether it computes battles again | it does: the device's result decides nothing |

### Who gets in (`Doors`)

- **An old app** is asked to update. That is checked first, because it may not know the other answers.
- **Blocked region**: the proxy in front names the region in a header, the server compares it with a list. Both are settings and empty at first. A device without the header gets in.
- **Maintenance** is one row in the table `pause`, so it holds for all servers and needs no restart; they look at it every five seconds. The answer says how long it lasts. The app
  shows that, looks again after a minute at the latest, spread over 15 seconds, and goes on by itself. Battles that have begun are fought to their end. Towns, wars and events go on
  by the clock meanwhile.
- **A second device** ends the session of the first.

## Who decides (C15)

- A battle goes through *offered*, *started*, *settled*. At the start the army leaves home and the defender is locked.
- **An offer shows what scouts see**: buildings, levels, stores. Hidden traps, the guards inside the buildings and the seed come with the answer to the start, when
  the attack can no longer be taken back. A replay shows every trap only to the side that defended; the others see those that went off.
- Orders are uploaded every ten seconds. At the end the server computes the battle from the orders and pays out once.
- The device sends its hash. It never decides anything; a difference is logged and stored as `client_agreed = 0`. Watch this number.
- If the device disappears, the server settles the battle from the orders it has.
- If the rules of battle change while a battle runs, nobody can compute it to its end. It is called off as if it had never begun: the army is home, and a Strike or
  an attack in a war is given back. Only a Peace Treaty that ended with the attack stays ended. Replays from before such a change are refused.

### What the server notices (`Watch`)

The server decides everything itself, so a changed app gains little. It writes down what our own app would not do, for people to look at. Nothing happens to a
player by itself.

| `kind` | What was noticed | Weight |
|---|---|---|
| `differs` | the device claims another result than the server has computed | 10 |
| `forbidden` | a battle with orders the rules do not allow | 10 |
| `future` | orders from a step the battle could not have reached yet | 5 |
| `slow` | a battle that took over 45 seconds longer than its steps. A very slow phone does that too | 1 |
| `refused` | actions of the town that the rules refused | 1 for 20 |
| `held` | orders that came over 30 seconds after their step although later ones came in time: tried out first, perhaps, or a phone that had lost its connection | 1 |
| `flood` | requests beyond the limit: 5 a second, 60 at once | 1 for 100 |
| `hours` | a day with something done in 20 or more of its 24 hours | 10 |
| `stopped`, `replay` | the device reports an error of ours, or a replay that came out differently | none |

The view `suspect` adds up the last seven days and names whom to look at first. Notes are kept for 30 days. A town can be closed for a time; how, is in the
[README](../README.md#look-after-the-game). The weights are judged, not measured: compare them with real players before you trust them.

## Attacks on players (`Raids`)

The search fee, the shares and limits of the loot and the hours of peace are those of the research (`content/research.py`).

- **What can be taken**: a fifth of what lies in the stores until the Classical Age, a tenth from the Global Age on, never more than a limit for the age
  (200,000 to 750,000 food and gold); of oil 6 % and later 4 %, with a limit that a councilor can lower; half of what waits in Farms, Caravans and Oil
  Wells; and a few trade goods if the town has a Storehouse. It is won with every hit, not at the end. Whoever attacks a younger town finds less: 90, 50, 25 and at last 5 %. The victim loses exactly what the attacker gets.
- **Where it lies**: every store has the same share of what the town has, but no more than it has room for, and the others take the rest (`VillageRules.spread`). The same part of it can be taken
  out of each. The window of a Mill, a Market or an Oil Refinery shows what lies in it, and the stock of a campaign town is shared out like that too.
- **Trade goods that come home** (`Goods.won`): a victory with three stars or more may bring a Diamond, one with five always does, and later there may be goods the beaten nation is known for. Barbarians are known for nothing.
  In the campaign every victory with three stars or more brings one common good (`Goods.wonMission`). Of any kind only as many are kept as there is room for, and the page of the battle shows what was lost.
- **Who comes home**: whoever was not sent into battle. Of those who were, the living come back only if every defensive building was destroyed, and with them the Castle, the Stronghold and a finished Colosseum
  (`attack_goal_defensive` in the research's tables, `StructureStat.defends`).
- **Who defends**: the guards of the buildings, the Commanders, the Generals in the Castle, the drone, and troops donated by allies, if the owner has not told them to stay in. Donated troops who came
  out are used up, and Generals who were hurt rest. One General of the player's choice can stand in the **Pentagon** instead (`Village.stationed`) and comes out when somebody on the ground is within five tiles of it, or when
  it falls.
- **Peace afterwards**: 8 hours if the Town Center fell, 12 for half of the buildings, 16 for all of them. After smaller losses there are 3 hours of quiet of which the owner is not told.
  A new town is left alone for 24 hours.
- **Whoever ends a Peace Treaty by attacking** strikes harder in that battle: 1 % for every 45 minutes the treaty still had, 15 % at most. The app asks first.
- **Defense Award**: 1 to 3 Crowns to claim for attackers who were beaten.
- **Medals**: the research does not know the formula, so it is Astra's own. Elo's formula with 40 Medals between two towns: among equals all stars bring 20, more against a stronger town, less against a weaker one. Each star brings its part.
  No star costs up to 20, but nobody falls below the 1,000 everybody begins with by attacking. Both numbers are settled with the offer and shown while scouting; the result names what was really lost. In a **Friendly Challenge** nobody loses anything: allies attack a copy of the town or of the War Base.
- **Visits**: every player in a ranking or alliance can be visited, and a battle can be shown to the alliance as a replay, one every 30 minutes; whoever is too early reads
  how long to wait. Traps stay hidden from guests (`Neighbours`).

## Finding opponents (C16)

It takes the Bronze Age, troops and gold. Every opponent costs gold, more in every age (`searchCost`). If some of it is missing, the app offers to make up for it with Crowns, just as for work in the town; the request says how many the player has agreed to, and
the server takes both in one step or nothing (`Towns.topUp`). It is the same with the gold for a new alliance. In the research the server sends a list and the phone picks one by chance; in Astra the server picks, because otherwise a changed app could choose its victim.

Players are searched within 100, then 250, then 600 Medals. If nobody fits, a barbarian town from the content is offered,
so a search never comes back empty. **Next Match** brings somebody else: whom a player has been shown is not shown again for 15 minutes, as long as anybody else fits. In the research
the phone uses up the list it was sent before it asks for another one. The app names the last offer it had, also after going home; only a search without one (`after` is 0, the first after a start of the app) begins
with everybody again. The server remembers this in its working memory only (`Matchmaker.shown`); after a restart it begins again as well.
Every town draws a random lot when it is founded. A search begins at a random lot and takes the next few towns that fit, so everybody is
attacked equally often; the nearest in Medals would always be the same few. `PopulationTest` measures it (C16): among 20,000 towns a search takes
4.0 ms, 9.0 ms at the 95th percentile, and one for a Strike 1.5 ms and 4.1 ms. With 200,000 towns a search took 10 ms and 15 ms, and nobody was chosen more
than twice in 2,000 searches; that was measured before the 18 ages.

Opponents do not run out: they are the towns of other people. For a **Strike** (see [Every day](#every-day-daily)) a town of one's own age is drawn by lot,
whoever owns it, because nothing happens to it.

Eighteen **leagues**, from Copper III to Dynasty I, follow from the Medals. A battle won with stars pays a bonus on top of the loot, more in a higher league.

**Who may be attacked, and when.** A town belongs to one attacker at a time, from scouting on. Its owner reads that the town is being scouted and for how long at the most, later that it is under attack, and the app lets nobody do anything in it until then. Steps from before that, which only arrive now, still count: whoever
had no line loses nothing, and what the attacker carries off is taken from what is there at the end.
The search leaves out towns with a Peace Treaty, towns that are held, and everybody who was heard of within the last 180 seconds. In a World War none of this matters: a War Base can be attacked whether its owner plays or not.

**Revenge**: whoever was attacked may answer that attack once, without a fee, but not if it was a Revenge itself. It has to wait while the other town has a Peace Treaty, is being attacked, or its owner was there within the last 180 seconds. The app says which of the three it is. Allies never find each other, and whoever has become an ally is not avenged on any more.

**The Battle Log** shows the last thirty battles of each side: which stars were won, what was carried off or lost, Medals, Triumph and the Sapphires of a Strike. Who was sent into battle only the record and the orders
tell, about 10 KB for each battle. They are fetched when somebody asks for that one battle, just as for its replay.

## Alliances and World War

`Alliances` holds everything about members, `Parliament` laws and help, `Wars` everything about a war. They live on the server only, and the client
shows what it is told.

- The leader changes name, emblem, motto, language and doors for nothing. A leader who has not been here for 31 days is replaced: by the Co-Leader who was here last, else by whoever was. It is looked at when a member looks at
  the alliance, so it costs the database nothing. While donated troops stand at the gate no others can be asked for; a few words can go with the request, into the chat.
- An alliance is founded from the Iron Age on, with an Alliance Gate. It has up to 50 members in four ranks, and 25 levels with a perk each. Members talk in
  a [chat](#chat-alliances) and with 12 fixed sentences, and a leader can send one of these to everybody as a letter once a day. Nobody checks the names of alliances or
  the chat yet: **decide on moderation before a launch**.
- **Ranks**: Ally, Council Member, Co-Leader, Leader. Whoever stands higher can promote, demote and remove those below, up to their own height; there is one Leader. Council Members answer requests to join.
  Co-Leaders start and stop the search for a war and write to all. Only the Leader changes who may join and how many Medals it takes. The server checks all of it; the app only leaves out keys that would be refused.
  A promotion says which rank it is meant to bring (`Alliances.rank`): when two promote the same member at the same moment, it is one step and not two, and a list that is out of date moves nobody.
- **Perks** come with the level of the alliance. Most of them count in a World War only and are worked out by the server. The first one, 20 % more toll from the roads, works at home: the server tells the town the level
  of its alliance (`Village.allianceLevel`), because the phone shows the toll as it grows. Whoever leaves loses perks and laws at once.
  Five more that are easy to get wrong: *Allied Plunder* (5) makes three trade goods of the ones a five-star battle against another town brings, and brings none by itself. *Laying Plans* (16) shortens the pause between two rallies,
  *Soldiers of Fortune* (17) adds damage to troops from the Mercenary Camp only, and *Emergency Medical Technicians* (24) adds to everything that heals; these three count for the attacker in a World War. *Battle Cry* (19) lets Generals
  strike faster during a Rally or an Assault Rally, in every attack (`ExtraStat.ralliedRate`).
- Whoever has no alliance is shown the **Daily Alliance**: one that is alive, has room and takes everybody. The first alliance of a life, joined or founded, brings 150 Crowns.
- **Donated troops**: allies answer a request with troops from their own training. The donor pays the training price, less with the perks and with Crowns for what is missing (`Towns.topUp`), and loses none
  of their own. They wait at the Alliance Gate, march in the next attack or defend the town, and are used up.
  One member can donate 20 troops for one request (`donorMost`), as the research saw it. The app shows how many are left and takes no more; the server refuses more **before** anything is paid.
  In the research the phone took the price first and gave it back later.
  Only 15 kinds of troops can be donated (`UnitDef.donated`), to a town as to a War Base: the research has a list for each, and they are the same. Others that stand at a gate from before stay there.
  In an attack one tap brings all of them (`BattleRunner.GUESTS`), in a ring around the place, and without it they stay for the next battle. How they spread the research does not tell.
- **A request for troops ends** when the room is full, and otherwise after 24 hours (`callHours`). The research shows that there is such an end, but not when; the number is Astra's own. The red number on the alliance's
  button counts only the requests to which this member can still give something.
- **A war** goes through *Planning Day* (23 hours), *War Day* (24 hours) and the tally. Sizes are 10, 15, 20, 30 and 50 a side. A search widens with time; if no
  alliance fits after 15 minutes, barbarians take the other side, so no search is in vain.
- When War Day begins every War Base is frozen. Everybody has two attacks; the best one on each base counts: stars first, then percent, then the shorter time. Nothing
  is stolen in a war, and Medals do not move. The attack itself is an ordinary battle, computed by the server like every other.
- **Who wins**: the side with more stars, then the one with the higher average destruction, then the one whose best attacks took less time together. As in the research, average and time count only the bases that were
  attacked at all (`Wars.Score`). The app shows the average with one decimal (`tenths`); `percent` is there for older apps.
- The time of an attack is that of its battle, from the first troops to the last blow, not up to the moment when somebody closed the phone: `battle.steps` is set to the steps that were really fought when it is
  settled. The window of the war shows it for both sides and for each attack, and how much Glory a win would bring and a defeat would cost.
- Only one attack on a base runs at a time. An attack that has begun when time runs out still counts; the war is tallied after it.
- If no server is there on War Day, barbarians miss their attacks like everybody else. If none is there when Planning Day ends, War Day begins with the server and is a whole day all the same.
- War Loot goes to each member's Command Post, XP and Glory to the alliance. Whoever has won stars finds a **War Chest** in the inventory; which of the three depends on the own
  attacks and on who wins the war.
- An alliance that searches again at once fights a World War about every two days.
- `Sweeper` moves wars, events, seasons and gauntlets on in small steps. Each step is one transaction, so several servers can do it side by side.

### Chat (`Alliances`)

Members write to each other on the board of the alliance, up to 160 characters, among the news, as in the research, where chat and news are one list too. It is asked for every 10 seconds
while the window is open. The ready-made calls stay as *Quick words*: they appear in every reader's own language.

- The server cleans the text (one line, no control signs, nothing that turns the direction of writing, no towers of accents) and allows five messages in 20 seconds. The app
  shows it as plain text, whatever stands in it. If nothing of it can be seen, it is no message; the same goes for the words with a request for troops and for the motto, and no name of an alliance contains such signs.
- **Going back**: the app keeps the last 500 entries, as many as in the research. The regular question and the sign-in still bring the newest 40 at most. Whoever scrolls to the end gets a page of 100
  older ones (`GET /v1/alliance/news?before=<id>`). If 40 or more are new at once, the board begins anew with them, so there is never a hole in the middle.
- The field stands at the top of the window, because a phone's keyboard covers the lower half. Only *Send* sends: for Unity the back button looks like the keyboard's check mark. Emoji
  cannot be typed, because the font has none and nobody would see them.
- **Delete**: one's own, and for leaders those of members below them. An entry `unsaid` tells the devices that have it already.
- **Hide member** works on one's own device only; nobody learns of it.
- **Report** keeps the words in `chat_report`. People look at it (view `complaint`) and can stop somebody from writing for a time. Nothing happens by itself.
- Messages are kept for 30 days, complaints for 90. There is **no list of forbidden words**: the research does not show one, and it would have to be written for each language.

### The Tournament of Glory (`Glory`, `Tournament`)

- Only a World War changes Glory. An alliance begins with 1,000, stands *before the first win* and has no star. The eight divisions begin at 1,001, 1,800, 3,200, 5,340, 7,940, 11,300, 15,340
  and 20,160, with five stars each. Every star reached in a gauntlet has a reward that each member can claim once.
- **How much a war is worth** the research does not know, only what two wars could bring or cost: 134 or 303, and 262 or 239, the second one with a streak. Astra's own formula: every member of both sides counts 8 and their
  age, and half of the sum is the stake. A win brings 31 % of it, a defeat takes 103 %, a draw changes nothing. For every 100 Glory between the two sides it is 1 % more or less, at most 80 % more
  and 50 % less. A win brings a fixed part on top (`TournamentDef.always`), and from the second win in a row on the rest of it counts twice.
- **A place has to be defended.** After 14 days without a World War the alliance falls to a little above the beginning of its division (from the first one, out of the tournament). A gauntlet lasts three seasons (84 days);
  at its end five stars become three and four become two, everybody else falls to a little above the beginning of the division, whoever has not reached a new star goes down a division, and whoever
  has begun no World War starts anew. Then the rewards can be won again. Those that nobody has claimed are gone; what becomes of them in the researched game is unknown, so the window says it beforehand.

### Rankings (`Boards`)

| Ranking | Counts | Where |
|---|---|---|
| Players | Medals, with the league | Leaderboards, first tab |
| Alliances | Alliance Medals | second tab |
| Glory | Glory, with division and star | third tab |
| Season | Triumph | the season's window |
| Events | the event's points | the event's window |

- **Alliance Medals**: the members are sorted by Medals, and the ten strongest bring 50 % of theirs, the next tens 25, 13, 8 and 4 %. The shares are Astra's own; the research says that strong members count much more.
  They are not added up in every battle: a battle only notes the alliance (`medal_note`), and `Sweeper` counts it again within seconds.
- A list is read once in ten seconds and shown to everybody (`Boards`). One's own place is counted exactly up to 10,000 and is "10,000+" beyond, so its price does not grow with the number of players.
- A player has no league and no place before the first attack on another player (`village.placed`), and no league boat either.

### The War Base (`WarBase`)

- Six layouts: three for the town, three for war. A layout says only where buildings stand; which ones there are, and their levels, always comes from the town.
- Copying the town into a layout is free. What is built later is in no layout until somebody places it, and is missing from the War Base until then.
- A town without a Command Post, or with a layout that lacks the Town Center, fights as it stands.
- Changes on War Day count for the next war, because the base was frozen when it began.
- A War Base has no roads. Those at home protect its Town Center all the same (`Shield.roads`), and they say which defenses the Radar strengthens (`PlacedDef.linked`). Both are frozen with the rest.
- **Spies**: everybody can look at an enemy base before the attack. A Spy Report tells more about its owner: technologies and skills, the Artifacts in the World War Hall, the Councilors of the War
  Chamber, and Munitions. A Spy looks only at the base with the same number as that of their own player, and finds what this player has learned to look for at the University. The whole alliance
  reads the report. On War Day it shows what was frozen when the day began.
- On Planning Day allies donate troops, and troop tactics if the base has a Stronghold. Mercenaries cannot be donated, nor the 13 expedition armies that the research does not allow (`OWN` in `content/systems.py`). They defend against **every** attack of that war, together with the Commanders, the best
  Generals in the Castle, one in the Pentagon if it stands in the base, a wave of the nation's own unit and the coalitions of the owner. The room is counted by the size that the troops have at the level they come with. Tactics have a room of their own, one to four
  by the level of the Stronghold; it makes no room for troops at the gate.

### Laws and help (`Laws`, `Parliament`)

- 52 laws in 12 branches with 10 levels each. A contribution costs food, gold or oil, more each time that day, and Crowns make up for what is missing; the 16th to the 21st cost Crowns. It brings one Research
  Point, times 2, 5, 10 or 20 with luck. A day begins at midnight UTC.
- A full level counts at once for every member who has a Parliament, and ends when a member leaves. The server tells each town its levels when the town is next read.
- **The guards of the Parliament** come out only if a law says so: five at a time and ten at most, six and twelve out of the better ones, after eight seconds and then every 25. The law makes that up to eight
  seconds less. For every building that sends out defenders it is two seconds at least before the first wave and ten between two of them.
- Help is a branch of the laws: first for buildings, then for research in the Library, then for skills in the University. One open request of each kind; every ally helps
  once. Help shortens the work that was asked for and never anything else: a request knows when that work ends.

## Expeditions and coalitions (`Voyages`, `Goods`)

- One citizen sails from the Dock, for nothing, for 6, 12, 24 or 48 hours, and cannot be called back. Speed-ups for any work and Crowns bring the ship home sooner, with all it was sent for. 75 destinations, five for each level of the Dock. The second slot opens with
  level 4, the third with level 7. A General who comes along brings an extra chest and is away until the return: until then they learn nothing. A General who is
  learning cannot sail.
- An offer that nobody takes changes after 24 hours, or at once for 30 Crowns. The citizen is free when the time is up, before anything is claimed.
- **Trade goods** pay for **War Coalitions** in the Embassy: ten peoples, five that join attacks and five that defend. A coalition is formed for one war. The five that defend come from the edge of the map, one after the
  other, as soon as an attacker stands on the ground (`Battle.rescue`), and never out of the Embassy as well.
- **Blessings** and Peace Treaties wait in the Inventory until they are used. The same Blessing cannot be used again while it works. Blessings do not act in a World War.
  Those that are for so many battles count only the battles that matter to them (`Goods.attacked`, `defended`): one for the troops of a hall is used up only by an attack in which some of them came onto the field, one that protects the town
  only by an attack that destroyed more than 10 %, and the one that sets sprung traps again for nothing only if any had gone off.
- **Troop tactics** are not trained. They come from expeditions (only while the Stronghold has room), events and trade, are kept in the Stronghold, and deploy a whole army with one order.
- **Marco Polo** comes every four days for two days and trades for Rubies, which are won in World Wars. The Alliance Gate keeps them: 2,700, and 135 more with each level. What finds no room there is lost like food and gold,
  but whoever has more from the time without a limit keeps it.

Where the owner gave a number (times, slots, levels, days), it is that one. What the 75 destinations bring, how long they take and what a General finds there are the research's numbers.

## Events and the season (`Live`, `Seasons`, `Prizes`)

- An event has stages with goals. A goal gives Reward Points for the Reward Track and Leaderboard Points for the ranking. As in the research, only
  battles against real players count. In a World War only the stars count.
- Four events are in the content: *Storm the Castles* (5 days, 3 stages of 5 goals), *Quick Victory* (7 days, 1 stage of 5), *United Front* for alliances (7 days, 3 stages of 5),
  and the *Season of Giving* (7 days), which has a date of its own: 18 December 2027, and no other winter so far. For the next one somebody has to write a new date into `content/systems.py`. Two lanes run side by side, one for players and one for alliances. When an event is over, the next one of its lane is announced 12 hours ahead. An event can also
  have a day of its own; the others of its lane make room. The calendar of the researched game is unknown, so this rhythm is Astra's own, and so are the
  titles and goals.
- The Reward Track has a free row and an Event Pass row for 150 Crowns. The pass also gives +30 % food, gold and oil until the event ends.
- Players are compared with all, and in groups of 50 of about the same age. In an alliance event everything counts for the alliance one was in at the first contribution.
- **Rewards must be claimed, and lapse 36 hours after the end.** What happens to unclaimed rewards in the researched game is unknown; this is our choice.
  One tap can claim everything at once; a reward that does not fit into the Stronghold keeps waiting.
- **The season** lasts 28 days, counted from the calendar, so nothing has to begin or end it. It takes the Classical Age: a younger town has no button for it, wins and loses no Triumph and
  has nothing from the rank of its alliance. (Seasons used to begin with the Bronze Age. A younger town that has something of the running one keeps it until that one is over.)
  Battles against players bring or cost Triumph on both sides, and an attack without a star costs 50. One's own rank and
  the alliance's rank give bonuses for as long as they are held. In the last three days nothing counts any more. When they begin one of the servers counts the ranks for the last time (`season_over`), and only then the
  final rewards can be claimed. From then on the ranks stay, whoever joins an alliance, leaves it or is sent away: whoever has won Triumph for it this season has a share in its reward, wherever they are now.
- Crowns are won in quests, events and expeditions. **Nothing is sold for money.**

## Letters, friends and reminders

- **The inbox** (`Letters`) holds letters from the people who run the game, to everybody or to one town, perhaps with a gift, and those of alliance leaders. A letter goes when
  it has been read or its gift was claimed. The first one welcomes every new town. How to write one is in the [README](../README.md#look-after-the-game).
- **Recruit a Friend** (`Recruits`): everybody has a code. A new town can enter one during its first 7 days, once it has reached the Stone Age. For six ages, from the second to the seventh,
  whoever recruited the friend gets a reward, for up to five friends at a time. **Somebody could recruit a second account of their own.** That is why the rewards are
  small and come with ages that take effort.
- **Link Device** (`Links`): the device that has a town shows a code, another one enters it, sees both towns side by side and decides. From then on both have the town, one at a time. Nobody has
  to give a name or an address for it. A device can also keep the town for itself alone; it gets a new key then, so that copies of the old one from the backup of a phone open nothing. Whoever has
  lost the only device and has no backup needs help from the people who run the game; how, is in the [README](../README.md#look-after-the-game), and what keeps the codes safe in
  [SECURITY_HANDOVER.md](SECURITY_HANDOVER.md).
- **Profile**: a tap on one's own name, or the button beside a town that is visited, shows battles won, troops donated and received, and achievements.
- **Reminders** (`Core/Reminders`): when the player leaves, the app itself plans up to four notifications: stores that are full, work that is done, a Peace Treaty that ends, and, after a long
  time, that somebody is missed. The server has no part in it, and nothing about the player leaves the phone. Android only so far, and a restart of the phone forgets
  them. To save power a phone may be up to an hour late with one, so a sentence that is no longer true by then (the Peace Treaty) has a second one. The switch in the settings
  shows what the phone allows as well, not only what the player wants.

## Languages

Astra speaks English, German, French and Spanish. It takes the language of the device; another one can be chosen in the settings.

**The language is all that app and server take from the device.** Its region has no say in how numbers are written or capitals are made (`App.Awake`, `AstraServer.main`). Otherwise BUILD gets a dot on its I on
a Turkish phone, and on a computer set to Arabic the server writes the numbers in some of its queries with digits MySQL does not know.

- **The words of the app** are in `texts-<language>.txt`. **Names and descriptions of the content** are in `content/words/<language>.txt`; the server hands them out like the content, so a
  new building or event needs no new app in any language. In a
  World War the other side can be players or barbarians, so the server puts a `~` before every name of barbarians there; no player and no alliance can have it, and the phone takes it off and translates the rest.
- English lies under every other language: what is not translated yet is shown in English and never missing. `content/languages.py` names what is missing.
- Numbers, times and sentences follow the language. A button makes its text smaller before a word breaks (`Kit.Suit`), and every walk of the [tour](../README.md#watch-the-game-play-itself)
  reports texts that do not fit.
- A word that is much too long for its place gets a hyphen between its parts (`Texts.Apart`). The first parts of such words are listed for each language under `words.first`, and a test
  looks for long names that none of them fits.
- The research lists eleven languages. The codes of the other seven (Italian, Portuguese, Russian, Turkish, Japanese, Korean, Chinese) are known to app and server; each needs its two files, and
  the last three a look at the font on real phones. **No native speaker has read the three translations yet.**

## Finding the pictures for 18 ages

`looks.py` gives a list of skins for each role. The importer packs them into groups of what is needed at the same time, and each group becomes [a bundle](#from-the-rules-to-the-screen).
The Town Centers of the late ages are composed from several of the pack's pictures, and buildings whose upgrades the pack stores as overlays are put together
from their layers. An aircraft's resting pictures show it parked on the ground, so in the air it always uses the moving ones (`Body.Rest`).

Every level of a building and of a troop has a look of its own as far as the pack has one, and it is the look of the nation: Greece and Rome build and dress in the Mediterranean style, China,
Japan and Korea in the Asian ones, England, France and Germany in the northern ones. `NATIONS`, `STYLED` and `UNITS` in `looks.py` say which.

## The client (C01-C08, D1-D34)

- `App` owns every part once and decides which scene is shown. There is one place for touches (`Pointer`), one window at a time
  (`Windows`), one queue for messages (`Overlay`).
- A window is a function of the current state and is built again when the state changes. [What it is made of](#what-a-window-is-made-of) comes from the pack.
- Pictures and sounds are asked for by role. Something missing appears as a pink crate or as `#key`, and a test finds it earlier.
- Pictures and sounds come from `ccc-assets` through `tools/art`; the portrait of Qin Shi Huang and four Legendary Artifacts come from `RESEARCH-1229-ASSETS.zip` beside it, and the large pictures of buildings and windows from
  `RESEARCH-1229-HD.zip`. 11 trees and rocks and 20 caravans and docks have no large picture of the same shape and stay as they were. The importer puts the diced sprites together again, scales them to
  Astra's footprints, packs them on sheets and writes `art.json`: role, level, pivot, animation. `ArtBook` reads it, `Body` shows it.
  Where the book has nothing, a model from the `Catalogue` is generated instead.
- On a phone the sheets of figures and buildings are compressed in blocks of 6x6 pixels (ASTC), those for windows in blocks of 5x5 (`AstraImport`). That saves 50 MB and cannot be seen at the size at which
  the game shows them. Blocks of 8x8 would save more, but they eat into the coloured cloth.
- The pack is painted for tiles of 112 x 84 pixels, so the camera looks down asin(84/112) = 48.6 degrees, turned by 45. World
  positions stay plain x and z on the ground. What stands further away is drawn first (`Body.Depth`); depth testing is not used.
- People and guns are painted from one side; the other side is mirrored. In battle their movement runs on battle time, so a replay at
  four times the speed needs no special care.
- **Everybody wears the colour of their side** (S03-M07): one's own people, flags and banners are blue, those of the other side red. Whose eyes count is decided by who
  watches: in the replay of an attack on one's own town the attackers are red. The pack paints this cloth in greys and marks it in the opacity: 200 of 255 already means that nothing
  shines through, and what is above it is cloth. The importer keeps that on the sheets of the world, and `AstraSprite.shader` dyes it. The side travels in the
  opacity of the vertex colour (`Pictures.Worn`), so both sides are still drawn in one go. The two colours stand in `looks.SIDES`. A few figures have no cloth in the pack.
- **Touch** (`Pointer`): every finger is followed by itself. One that comes down on a button belongs to that button alone, so one thumb can choose troops while the other lets them land.
  Whoever is sent to closed ground lands up to one step beside it, if there is room (S18-M06). Otherwise the closed ground shows for a moment, and a message says why it is closed. A ring
  shows how far away others can get down from a Tactical Helicopter, as long as it has room for one of them.
  A building is chosen by what is painted (`Stage.Under`): `art.json` knows for each of its pictures in which cells of a 24 by 16 grid something is seen, and the foremost building seen under the finger
  counts. Between the pictures it is the one on whose ground the finger lies.
  A finger that has gone further than 25 pixels on a screen of 264 dots an inch, fewer on a finer one, moves the picture and is no tap any more. In a battle one that rests for half a second sends one after the
  other, 0.12 seconds apart, and one more when it is lifted. A button held down for training does its work again and again, ever faster (`Key.Repeats`).
  A second tap on a piece of wall within half a second chooses the pieces directly beside it as well, and so on; a button does the same. Together they are moved, turned and upgraded (`WallRow`, `Walls`).
  A second tap on a Barracks, a Factory or an Airstrip opens its training.
- **The key Back** goes one step out (`App.Back`): it closes the window or leaves a visit, in a running battle it asks what the button for the end asks, and at home it asks whether to leave the game.
- **How somebody fights is a table, not code**: `FIGHTERS` and `GUARDS` in `looks.py` name for every level the weapon, the sound of its arrival and what it is made of; `WEAPONS` says for each weapon what
  is heard, what flies and how (in an arc, from above, with smoke, bursting). `BattleShots` shows it. What a shot does is decided by the battle alone; the picture follows it.
- **A missile takes a moment to come down** (S18-M14): `BattleRunner.Send` turns the tap into an order seven steps later. Rules and server know nothing of the wait; to them the order
  simply has that later step. The runner announces it ahead, in a replay from the recorded orders, so everybody who watches sees the missile fall.
  In the first ten seconds of a battle there is none, five for whoever has learned it (`TacticSlot.waits`): the rules refuse the order, and its card counts the seconds.
- **Smoke, fire, sparks and coins** are particles (`Effects`), one system for each kind on one sheet of pictures. There is a budget for every picture, and a weak phone has a quarter of it, no
  splinters and no flash on a hit. What does not fit is left out; only explosions have a little kept for them, because those they kill come before them.
- **Sounds go by role** as well: at most three of one role at a time and sixteen in all, on a weak phone eight. **The music belongs to what is on the screen**: the town, the first steps, the look around before a battle, the battle, victory,
  defeat, a commander. The old piece fades before the new one comes. Music and sound have a switch each.
- **The camera** comes nearer when the player gets somewhere, gives a little at the limits of the zoom and springs back. A slow picture, such as the first after loading, cannot swallow that way.
- A crowd is the hardest case for a phone. So `Body` sets only what has changed since the last picture, shots are used again and again, and the phone trial says what a crowd costs:
  [PHONE_TRIAL.md](PHONE_TRIAL.md#state).

### What a window is made of

`tools/art/windows.py` paints 90 parts (slabs, headers, tabs, buttons, cards, bars) and 13 backgrounds out of the pack's sheets. Its table `PARTS` names the pictures of each part, their tint
and the edge that keeps its shape when the client stretches it. `Kit` puts the parts on the screen: a `Skin` says which part a button or a card has in each state, and which colour its words.

- **The pack mixes colours by their numbers, Astra mixes light.** What is half transparent would come out too pale, so `blended` gives every pixel the opacity with which it looks the same.
- **A window may be built again at any moment**, also while it waits for the server: a troop is ready, an answer to something else arrives. So a page is turned only when what it shows is here
  (`Reports.Load`), or it says "One moment". The random pressing (`Wild`) has windows built again all the time to find where that is forgotten.
- **The content says in which frame it stands** (`Windows`). Without a word it is a slab. The others:

| Frame | What it is | For example |
|---|---|---|
| `Hall` | the whole screen: a background, a header of stone or wood, a sheet of parchment | Army, Library, Museum |
| `Field` | the whole screen without a sheet | Detachments, events |
| `Tray` | comes from the right and leaves the town in sight | settings |
| `Note` | small, for one question or one piece of news | "Really buy this?", a new age |
| `Veil` | darkness over the picture | result of a battle |

- **A window is laid out for one width only.** Every screen is at least 1280 units wide and 720 high (`Kit.Canvas`): a long phone shows more to the sides, an unfolded one or a tablet more
  above and below, and no window is ever cut off. The column of a window is always 812 wide (`Windows.Column`). Army and Build are the exception: their sheet takes all the room beside its tabs, so a wider screen shows more cards in a row.

## Checks from the research

| | Must hold | State |
|---|---|---|
| V-1 | Same result on ARM phone and server | Java, .NET and Unity's runtime agree on a PC, and the ARM code of the app agrees with them in an emulator that translates it ([how](PHONE_TRIAL.md#state)). **The run on a real phone is still to do**: test T7 of the phone trial |
| V-2 | Frame rate and stalls change nothing | tested, also with the finished app |
| V-3 | Loading order changes nothing | tested |
| V-4 | A replay is exact or refused | tested, and compared again whenever a player watches one |
| V-5 | One more random draw changes nothing elsewhere | separate streams, tested |
| V-6 | App killed or network lost: nothing lost, nothing doubled | tested with lost requests, lost replies and restarts, also in the middle of a battle, on the client and on the server. The next start has the battle counted from the orders that had arrived, and shows how it ended |
| V-7 | Timers last whole steps | tested |
| V-8 | A local change survives two syncs | tested |

## Small departures from the research

- **Numbers.** Wherever the research gives one, Astra has it (see [The climb](#the-climb)); what it does not give is listed below. Volumes were set by reckoning: nobody has listened to the whole mix yet.
- **What was left out.** The shop, and with it the offers for real money and the goal to watch advertisements. The daily offer of currency, because the research's own configuration has it switched off.
  
- **Museum.** Nine of the research's 298 Artifacts (294 of its configuration and the four newest) are left out, all of them Legendary. Five celebrate the other game itself: two anniversary gifts (a six-shooter and a cake), the First Strike Star,
  and a game box and an army helmet that carry its short name. The other four are the Vespa 150 TAP, the Video Game Console, Pompus' Comb and the Fire Breathing Bunny Fossil. The colours of what can
  be crafted are Astra's own.
- **Pictures.** The pack has no Sapphire and no XP star that could be used: they are a Ruby and a gold star in another colour. The figures of the commanders were put together from its 3D parts, with
  movements of our own. On twenty pictures letters of the other game were painted over, on one portrait the name of an agency: `WIPED` and
  `PLATES` in `tools/art/looks.py` say where. The gift of the Lotus Temple is shown as the temple itself, for its sign in the pack is a sheet of parts (`HOUSES`). The sails of the Mill stand still, because
  they belong to its one picture; survivors of a battle do not salute, for the pack has no such movement; and troops do not walk home from it but stand there when the player comes back.
- **Letters.** The permission covers pictures and sounds, so the pack's fonts are left out. Astra writes with the font that comes with Unity.
- **Words.** Historical persons such as Churchill or Joan of Arc speak in the Age Quests. Their lines were written for Astra; they are no quotations.

- **Rules of battle that the documentation names without a number**, and that are left out or simpler: a trap hits everybody
  alike; power plants do not strengthen guns.
- **Blessings have no place on the land.** In the researched game each is a thing that is put down, and some help only within three tiles of it (those for buildings, towers, traps, stores, training and oil). In Astra they help the whole town.
- **Landing places of the campaign.** On most of its campaign maps the research has marked places where alone troops can land. The maps of Astra are its own, so there they land wherever no building is near.
- **Alliances.** No message goes with a request to join. Asking for troops earlier for Crowns is switched off in the research's own configuration, so it is not there. There is no custom war.
- **Stores.** Loot, gifts and refunds that do not fit are lost, as the documentation says; harvests, tolls and war loot wait where they are, and so do the rewards of goals and side quests. When a building is raised, what
  waits in it goes into the stores first, and what finds no room there waits in it again as soon as the work ends or is called off (`Job.rest`). The main quests
  go on with what fits, so that a full store never holds them up. What the research pays in shipments lies in the inventory until somebody opens it (`ItemDef.shipment`): that takes room for 50, and the
  rest of a larger one is lost. Where something can wait, also the reward of an event, of a season or for somebody who was invited, the app asks before most of it would be lost (`App.Mind`; for several at once their sum decides, `App.MindAll`), and every message about a gift says
  what there was no room for (`Goods.bring`, noted with `lost:`). What is bought for Crowns needs no room, because it is spent at once.
- **Kinder than the research** in two places: during a Peace Treaty nobody can use another one out of the inventory, which would replace its end even by an earlier one, and into the Vault goes as much
  as the player chooses, not always as much as it can take.
- **Named without details**, and therefore not in Astra: the texts of the 202 loading tips, and what the
  99,999 mean that the configuration of the Manufactory calls its storage: the researched program never looks at that number.
- **The Pentagon.** One choice says which General stands there, at home and in the War Base; the research keeps one for each. After a rest they are back at their post by themselves.
- **The Rocket Arsenal** opens with the last lesson of Selassie: that is what the researched program looks at, while the documentation speaks of a book of the Library.
- **What counts as collected** for the goals of the day: harvests, tolls, hunting, shipments when they are opened, loot (that of the campaign too), Expeditions, Wonders and Marco Polo, all of it as far as there was room; what Crowns make up for when something is missing, and what
  Greece gets back when a building stands, in full. Rewards of goals and of the campaign do not, as in the research.

## Numbers the research does not give

These are Astra's own, and the first to look at when something feels wrong in a test with people:

- **Trade and gifts**: the days, prices and offers of Marco Polo, what is in the chests of daily goals, story, World War, Strikes, leagues, events and tournaments where no list is known, what a
  Museum chest holds, and the price of an extra Strike. The food, gold and oil in such chests and prizes are counted in what a goal of the day pays in the same age, which is known (`wage`), and never
  more than the stores of that age can take; the content is not built otherwise.
  Of the chests that an Emissary brings only those of the Bronze and the Classical Age are known; the others hold small shipments of
  their age, two of each kind as in the Classical one, and no Crowns, for a new age pays those of the research by itself, and the tributes for a newcomer the smallest ones. Three generals that lay in the Classical Chest are left out: nobody knows who they were, and in Astra no general can be called to a battle like an army.
  Which common good a battle of the campaign brings is not known either: in Astra each of the five is as likely.
- **Leagues and search**: Medals won and lost, their limits for each league, how far apart opponents may be, seasons and events. Of the Triumph a battle brings or costs only the 50 for a lost
  attack are known: they were seen three times, two of them in a World War against older towns. Astra takes them against any age, and measures the other amounts by them.
- **How long things are kept**: battles, wars and news for 30 days, see [A million towns](#a-million-towns).
- **War**: how strong a War Base is (`WarBase`, 54 steps after its age and its defenses), that an attack carries off half of what lies there, how much Glory is at stake beside the fixed part, one new star for each gauntlet,
  and how long peace stays hidden.
- **Battle**: what an attacker of each kind brings out (`hosts` in `content/build_content.py` gives reach, counted from the walls, and pause where the research gives none); where the tanks of Sun Tzu come up, and that Munitions
  made for Heavy Tanks help them as well; that a Tactical Helicopter flies to the very place that was tapped, and that others get down beside a house if its roof was tapped.
- **The beginning**: food and gold of a new town, and the rewards of the first quests.
- **The land**: how often finds and camps come. **The Council**: some of the odds. **The Manufactory**: three seconds of protection, 200 Munitions at most.
- **The campaign**: where a building stands, and which of ours a building of barbarians looks like and has the ground of (`OUTPOSTS`). Whoever comes out of a Town Center there follows the one before after 0.13 s.
- **Help in battle**: soldiers and archers of the Terra Cotta Army are as strong as Heavy and Ranged Infantry of the town's age; raiders come from the nearest edge;
  which Artifact has which special benefit. A troop limit of the research ("at most so many") counts those who are on the field at the same time.
- **Training for an attack**: before the age of the Oil Well Generals come for nothing. Defending the town needs no training, and a General need not be trained for the Castle to hit harder. A General who was not called or comes back without a scratch, and a drone that did not fly, stay ready.
- **Artifacts**: the sixth star costs and takes as much as the fifth. **Rubies**: before an Alliance Gate stands there is room for as many as in its first level.
- **Wonders**: the first gift comes 23 hours after the Wonder stands. Whether the Lotus Temple counts as open in peace is decided when it opens.
- **Charged Directives**: what the chests of each rarity hold (one of the four, each as likely), and that the weekly chest is an Uncommon one. How fast the drone over a town flies and how long it rests at each end is Astra's own as well.
- **The ground**: the research gives 57 pieces of land to clear, but no map. Which twelve plots at the edge stay closed is Astra's choice.
- **What is seen and touched**: where in their yards the rows begin, 20 places in a Mercenary Camp whatever its level, half of the rows on a weak phone; how much smoke the Blacksmith makes; the second for which the
  crossed swords hang; the 0.45 seconds after which a held button begins; that a step along a wall takes one piece on each side; that the three hours begin anew when the player comes back to the app.
- **Names** of the quests of the second age and the side quests of the third, and of the later levels of two mercenaries.
- **Barbarian towns**: their layouts. With defenses of the player's own age nobody could beat them from the fourth age on. So from then on their defenses are three ages older, up to six in the last ages, and only
  60 to 40 % as many (`weathered` in `content/build_content.py`). A full army without a General, tactics or growth destroys 74 to 100 % of them and wins 3 to 5 stars, in every age (`BattleTest.balanceTable`).

## Not in this version

A shop and everything else that is sold for money, several towns for one player (the research shows a place for a new base; here one player with two towns could feed one from the other), messages from the server to a phone on which the game is closed, signing in with an account of a store or a network (every player is a
guest, see Link Device), a tool for customer support, a screen for planning events (they are written in the content), towns spread over several databases, and measurements on phones.

## Server protection (C20)

What exists: secrets and tokens are stored as hashes, input is checked and limited, prices and results come from the server, SQL
is parameterised, an order cannot be ahead of the battle's clock, an offer hides what scouts cannot see, and requests are limited for each account. The known
gaps and the questions for the specialist are in [SECURITY_HANDOVER.md](SECURITY_HANDOVER.md). The research asks for a specialist here, and so does this document.

## Originality

`ccc-assets` and `ccc-research-results` were taken from another studio's game, and say so themselves. Three decisions of the project owner go beyond what the research advises:

- **2026-12-24:** pictures and sounds of `ccc-assets` are used in Astra. The owner confirmed being allowed to. This repository holds no written licence.
- **2026-12-25:** buildings, units, ages, nations, wonders, laws, resources and systems carry the names of the research.
- **2026-12-26:** windows, buttons and backgrounds are made of the pack's pictures too, and are arranged the way the research shows them.
- **2026-12-29:** the large pictures of buildings and windows are used as well. The documentation of the research says that there is no valid proof of a licence for them; the owner was told so.

**Before a public release** two things must be on file: the written permission for pictures and sounds, because app stores and publishers ask for it, and a
trademark check of the names. Historical names such as Rome or Notre Dame belong to nobody; names that the other studio coined for its game may not be free.

`tools/art/looks.py` is the complete list of pictures and sounds in use, and `art.json` carries source and licence. Names are in `content/` and in the `texts-*.txt`,
nowhere else, so they can still be changed if the check asks for it. The title and the name of the other studio are not used; where a picture showed them they were painted over.

Two names of units need a decision before a launch in Germany: *Wehrmacht* and *Volksgrenadier*, two ranks of the Germans' infantry.

Texts, descriptions, formulas and code are Astra's own and stay so, and so are the numbers that neither the owner nor the research gives.
