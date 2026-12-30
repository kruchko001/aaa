"""What growth can change: how every kind is called, and whether it is for attack, for defence or for the town itself.

Used by build_content.py. A kind is a verb and, behind a colon, what it is about: a unit, a building, a group of them, a trade good. The words
are Astra's own. {0} is the amount and {1} the name of what it is about, so that a translation needs every pattern only once.

library.py and university.py write what a level gives as text: "guns:tower 6 + most:wall 5". Amounts are percent if the words say so, or
a number of things. In the game data they are kept in tenths, because a level of a Strike skill is worth a tenth of a percent.
"""

# Groups that stand for several units or buildings at once. What belongs to each is written in RecordBuilder and in VillageRules.
PLACES = {"walls": "Walls, Gates and Bastions", "trap": "Traps", "built": "Buildings other than walls and traps", "shooting": "Town Center and all buildings that shoot",
          "armed": "All defenses that shoot", "guards": "Buildings that send out defenders", "wonder": "Wonders",
          "wonder3": "Wonders of the Bronze Age", "wonder5": "Wonders of the Classical Age", "wonder7": "Wonders of the Gunpowder Age", "wonder9": "Wonders of the Industrial Age",
          "wonder11": "Wonders of the Atomic Age"}
PEOPLE = {"mercenaries": "Mercenaries", "generals": "Generals", "commanders": "Commanders", "detachment": "Detachments led by a Commander", "coalition": "Coalition troops",
          "barracks": "Barracks troops", "factory": "Factory troops", "airstrip": "Airstrip troops", "all": "Defenders", "ground": "Everybody but planes",
          "infantry": "Infantry Defenders", "riders": "Cavalry Defenders", "loose": "Troops without a detachment, except planes",
          "line": "Troops without a detachment, except planes and mercenaries"}

# Verbs for units and buildings alike
SHARED = {"quick": "{1}: +{0}% attack speed", "reach": "{1}: +{0}% range", "splash": "{1}: +{0}% blast radius"}
UNITS = {**SHARED, "wider": "{1}: +{0} tiles of blast radius", "hp": "{1}: +{0}% hitpoints", "damage": "{1}: +{0}% damage", "speed": "{1}: +{0}% speed", "bonus": "{1}: +{0}x damage against what they strike best", "outfights": "{1}: +{0}% damage against infantry defenders",
         "space": "{1}: takes {0} less room in the army", "cargo": "{1}: +{0} troops inside", "brings": "{1}: +{0} room for whoever gets down from it", "drops": "{1}: lets troops down {0}% farther away", "coverunits": "{1}: {0}% less damage from defenders", "coverriders": "{1}: {0}% less damage from Heavy Cavalry and Heavy Tank Defenders",
         "coverguns": "{1}: {0}% less damage from defenses", "crew:hp": "{1}: +{0}% hitpoints of the troops inside", "crew:damage": "{1}: +{0}% damage of the troops inside",
         "study": "{1}: upgrades cost {0}% less", "study:time": "{1}: {0}% less time for upgrades",
         "wave": "{1}: {0} more troops get out at a time", "sooner": "{1}: ready again {0} s sooner", "overwalls": "{1}: shoot over walls", "volley": "{1}: +{0} rockets in every salvo"}
# What munitions give, beside what can be learned as well: for troops and buildings alike, for troops, and for buildings
WORN = {"cover": "{1}: {0}% less damage taken", "coverground": "{1}: {0}% less damage from ground troops", "coverplanes": "{1}: {0}% less damage from planes",
        "farquick": "{1}: +{0}% attack speed from 3 tiles away", "farther": "{1}: +{0} tiles of range", "explodes": "{1}: explode when they fall", "fardamage": "{1}: +{0}% damage from 3 tiles away",
        "damage4": "{1}: +{0}% damage from 4 tiles away"}
UNITS.update(WORN, **{
    "heal": "{1}: +{0}% from whatever heals them", "breath": "{1}: {0}% of the hitpoints come back once, when half of them are gone",
    "mends": "{1}: {0}% of the hitpoints come back in ten seconds of standing still", "covermoving": "{1}: {0}% less damage while moving",
    "refits": "{1}: {0}% of the hitpoints come back every second while they wait to fly again",
    "coverstill": "{1}: {0}% less damage while standing still", "covertraps": "{1}: {0}% less damage from Traps", "coversam": "{1}: {0}% less damage from S.A.M. Batteries",
    "coverair": "{1}: {0}% less damage from Air Defenses", "covertowers": "{1}: {0}% less damage from Towers", "assaultrally": "{1}: Assault Rally works {0}% better",
    "ralliedreach": "{1}: +{0}% range while rallied", "rallieddamage": "{1}: +{0}% damage while rallied", "unseen": "{1}: no defense aims at them in their first {0} seconds",
    "dash": "{1}: +{0}% speed in their first five seconds", "fury": "{1}: +{0}% damage for every five seconds in battle, 40% at most",
    "burst": "{1}: {0}% of every blow also hits everybody close by", "slows": "{1}: whoever they hit is {0}% slower for two seconds",
    "burstfarther": "{1}: such a blow reaches {0} tiles farther", "ralliedfarther": "{1}: +{0} tiles of range while rallied", "jams": "{1}: sabotage the defenses where their troops land",
    "hunts": "{1}: +{0}% damage against ground troops", "breach": "{1}: every blow counts {0}% more", "survivor": "{1}: when it is destroyed, Paratroopers get out (+{0})",
    "might": "{1}: +{0}% hitpoints and damage", "heirs": "{1}: when it is destroyed, Marines get out (+{0})", "waves": "{1}: lets troops out {0}% sooner again",
    "safe": "{1}: troops who get out are protected for {0} seconds", "gunners": "{1}: Machine Gun Infantry gets out as well (+{0})"})
BUILDINGS = {**SHARED, "strength": "{1}: +{0}% hitpoints", "guns": "{1}: +{0}% damage", "slow": "{1}: attackers are slowed {0}% more", "dulls": "{1}: whoever is caught deals {0}% less damage", "threat": "{1}: fires at {0}% smaller groups",
             "guards": "{1}: +{0} defenders", "pace": "{1}: defenders come out {0}% faster", "most": "{1}: {0} more allowed", "price": "{1}: {0}% less cost",
             "time": "{1}: {0}% less building time", "capacity": "{1}: +{0}% room for troops", "room": "{1}: room for {0} more", "holds": "{1}: holds {0}% more", "citizens": "{1}: -{0} Citizens for building"}
BUILDINGS.update(WORN, **{
    "mends": "{1}: {0}% of the hitpoints come back every ten seconds", "crew:hp": "{1}: +{0}% hitpoints of its defenders", "crew:damage": "{1}: +{0}% damage of its defenders",
    "wider": "{1}: +{0} tiles of blast radius", "first": "{1}: the first defender comes out {0}% sooner", "sees": "{1}: notices attackers {0} tiles farther away",
    "lures": "{1}: draws defenders {0} tiles farther away", "connected": "{1} on a road to your Town Center: +{0}% damage", "safe": "{1}: defenders are protected in their first {0} seconds", "gunners": "{1}: one Machine Gun Infantry comes along with up to three defenders",
    "decoys": "{1}: one Decoy Soldier comes along with up to five defenders", "loyal": "{1}: nobody makes its defenders change sides in their first {0} seconds", "steady": "{1}: nothing pins its defenders down in their first {0} seconds",
    "slows": "{1}: whoever it hits is {0}% slower for four seconds", "dazes": "{1}: whoever it hits is {0}% slower for one second",
    "damage10": "{1}: +{0}% damage from 10 tiles away",
    "sooner": "{1}: fires again {0} s sooner", "wave": "{1}: {0} more defenders come out at a time", "second": "{1}: Ranged Infantry comes with every second wave of defenders (+{0})", "heal": "{1}: +{0}% from whatever mends them", "blasts": "{1}: every shot also hits whoever stands close by",
    "flares": "{1}: call for a Signal Flare when they fall", "might": "{1}: +{0}% hitpoints and damage", "foe:strength": "Enemy {1}: -{0}% hitpoints", "foe:guns": "Enemy {1}: -{0}% damage", "foe:quick": "Enemy {1}: -{0}% attack speed"})
OTHERS = {"guard:hp": "{1} in defense: +{0}% hitpoints", "guard:damage": "{1} in defense: +{0}% damage", "guard:speed": "{1} in defense: +{0}% speed", "guard:quick": "{1} in defense: +{0}% attack speed", "foe:quick": "Invading {1}: -{0}% attack speed",
          "lasts": "{1}: lasts {0}% longer", "foe:lasts": "{1} of attackers: lasts {0}% less", "turns": "{1}: {0} more defenders change sides",
          "foe:hp": "Invading {1}: -{0}% hitpoints", "foe:damage": "Invading {1}: -{0}% damage", "tactic": "{1}: {0}% stronger", "bless": "{1}: gives {0}% more", "opens": "{1}: the Temple can give it",
          "yield": "{1}: brings {0}% more", "wild": "{1}: comes {0}% more often", "joins": "{1} joins your Generals at level {0}"}
ECONOMY = {"study", "study:time", "most", "price", "time", "room", "holds", "citizens", "yield", "wild", "bless", "opens"}
ATTACK = {"tactic", "joins"}

# Kinds that stand for themselves: the words, and a, d or e for the side they are on
SINGLE = {
    # the army
    "rally": ("You can call to the next Rally {0}% sooner", "a"),
    "battle:time": ("Your battles may last {0} seconds longer", "a"), "battle:quick": ("{0} seconds more for a quick victory", "a"),
    "tactic:time": ("War tactics last {0}% longer", "a"), "scan": ("Buildings your Recon finds take another {0}% more damage", "a"),
    "missiles": ("Missile Launch: {0} more in every battle", "a"), "wait:missile": ("In a battle your Missile Launch is ready {0}% sooner", "a"), "most:generals": ("Generals who ride along: +{0}", "a"), "rest:generals": ("Generals recover {0}% faster", "a"), "rest:hours": ("Generals recover {0} h sooner", "a"),
    "artofwar": ("Sun Tzu can use the Art of War once in every battle: a tank joins him, and for 15 seconds everybody within six tiles of him has +15% attack speed", "a"),
    "artofwar:again": ("The Art of War brings two tanks and +25% attack speed, and can be used again after 70 seconds", "a"), "drone:reach": ("Your drone reaches {0}% farther", "a"), "drone:speed": ("Your drone flies {0}% faster", "a"),
    "drone:again": ("Your drone can be sent elsewhere {0} seconds sooner", "a"), "drone:chest": ("Your Drone Command sends a chest with a Charged Directive every week", "a"), "survivor:heavytank": ("Heavy Tank: when it is destroyed, Machine Gun Infantry gets out (+{0})", "a"),
    "munition:troops:hp": ("Troops with two munitions: +{0}% hitpoints", "a"), "munition:troops:damage": ("Troops with two munitions: +{0}% damage", "a"),
    "munition:troops:quick": ("Barracks troops and Factory troops with two munitions: +{0}% attack speed", "a"),
    "best:troops:hp": ("Troops: +{0}% hitpoints for each munition of level 10 or higher", "a"), "best:troops:damage": ("Troops: +{0}% damage for each munition of level 10 or higher", "a"),
    "spy:research": ("In a World War your Spy reports what the enemy opposite you has learned", "a"), "spy:support": ("In a World War your Spy reports on the council and the munitions of the enemy opposite you", "a"),
    "spy:museum": ("In a World War your Spy reports on the artifacts of the enemy opposite you", "a"),
    "battle:quicker": ("+{0}% time for a quick victory", "a"), "scan:time": ("Buildings your Recon finds stay marked {0}% longer", "a"),
    "foe:coverground:airdefense": ("Your troops on the ground: +{0}% damage against Air Defenses", "a"),
    "foe:coverground:decoytrap": ("Your troops on the ground: +{0}% damage against Decoy Traps", "a"),
    "foe:guard:hp": ("Enemy defenders: -{0}% hitpoints", "a"), "foe:pace:guards": ("Enemy defenders come out {0}% slower", "a"),
    "seconds:assaultrally": ("Assault Rally lasts {0} seconds longer", "a"), "seconds:sabotage": ("Sabotage lasts {0} seconds longer", "a"), "rally:seconds": ("You can call to the next Rally {0} seconds sooner", "a"),
    **{f"rally:seconds:{n}": (f"You can call detachment {n} to its next Rally {{0}} seconds sooner", "a") for n in (1, 2, 3)},
    "over:barracks": ("Room for {0} more troops", "a"),
    # in the middle of a battle: laws, coalitions and artifacts
    "last:mends:2": ("Troops of detachment 2: {0}% of the hitpoints come back within five seconds, once half of them are gone", "a"),
    "last:damage:1": ("Troops of detachment 1: +{0}% damage against what they strike best for five seconds, once half of their hitpoints are gone", "a"),
    "last:quick:3": ("Troops of detachment 3: +{0}% attack speed for five seconds, once half of their hitpoints are gone", "a"),
    "rallied:mends:2": ("Troops of detachment 2: {0}% of the hitpoints come back within five seconds after a Rally of their own", "a"),
    "rallied:damage:1": ("Troops of detachment 1: +{0}% damage during a Rally of their own", "a"), "rallied:tiles:3": ("Troops of detachment 3: +{0} tiles of range during a Rally of their own", "a"),
    "star:damage:1": ("Commander of detachment 1: +{0}% damage for every victory star, until the battle ends", "a"),
    "star:mends:2": ("Commander of detachment 2: {0}% of the hitpoints come back with every victory star", "a"),
    "star:sends:3": ("Commander of detachment 3: with every victory star Ranged Infantry comes (+{0})", "a"),
    "star:speed": ("Troops without a detachment, except planes and mercenaries: +{0}% speed for three seconds after every victory star", "a"),
    "ward": ("Your troops on the ground shrug off one blow every fifteen seconds, and can save up two", "a"),
    "pack": ("+0.3% damage for every other of your troops within three tiles, 30% at most", "a"), "grudge": ("+0.3% damage for every blow somebody has taken, 30% at most", "a"),
    "prize": ("+0.5% damage for every defender somebody strikes down and +3% for every defense, 30% at most", "a"),
    "disarms": ("The first trap of every type does not go off", "a"), "standard:damage": ("+{0}% damage for everybody within six tiles of your Commander", "a"),
    "raiders": ("Raiders come out of the woods when you attack (+{0})", "a"), "rally:longer": ("A Rally drives your troops on {0}% longer", "a"), "drone:tiles": ("Your drone reaches {0} tiles farther", "a"),
    **{f"{verb}:{who}:{n}": (f"{'Commander' if who == 'leader' else 'Troops'} of detachment {n}: +{{0}}% {word}", "a")
       for verb, word in (("hp", "hitpoints"), ("damage", "damage"), ("quick", "attack speed")) for who in ("leader", "detachment") for n in (1, 2, 3)},
    # the town under attack
    "archers:guards": ("Ranged Infantry comes with every wave of defenders (+{0})", "d"), "cannons:guards": ("A cannon comes with the first wave of defenders (+{0})", "d"),
    "surge:shooting": ("Every six seconds each defense fires a shot with +100% damage", "d"), "rearms:trap": ("Spike Traps, GCI Radars, Claymores and S.A.M. Batteries are ready again after 45 seconds", "d"),
    "rearm": ("Traps that went off are ready again at once and for nothing", "d"),
    "standard:cover": ("{0}% less damage for everybody within six tiles of your Commander", "d"), "alarm:quick": ("Defenders called out by a Signal Flare attack {0}% faster", "d"),
    "alarm:speed": ("Defenders called out by a Signal Flare are {0}% faster", "d"), "sends:mercenarycamp": ("Spartans come when your Mercenary Camp falls (+{0})", "d"),
    "sends:castle": ("Sword Saints come when your Castle falls (+{0})", "d"),
    "guards:barracks": ("Heavy Infantry Defenders come when your Barracks falls (+{0})", "d"), "guards:waracademy": ("Heavy Cavalry Defenders come when your War Academy falls (+{0})", "d"),
    "guards:blacksmith": ("The best defenders of your nation come when your Blacksmith falls", "d"), "guards:factory": ("A Heavy Tank Defender comes when your Factory falls", "d"),
    "guards:parliament": ("Heavy Infantry Defenders come when your Parliament falls (+{0})", "d"), "blast:bunkertank": ("Heavy Tank Defenders explode when they fall, with {0}% of their damage", "d"),
    "guards:mercenarycamp": ("A Flammpanzer Defender comes when your Mercenary Camp falls", "d"), "guards:redoubt": ("Machine Gun Infantry comes when your Redoubt falls (+{0})", "d"),
    "guards:castle": ("3 Heavy Infantry Defenders come out with every General who defends your town", "d"),
    "guards:house": ("Ranged Infantry of your nation comes out of every House, one every 15 seconds and up to 3 at the same time", "d"),
    "guards:caravan": ("A Ranged Infantry Defender stands beside every Caravan as soon as a battle begins", "d"),
    "perhouse:time": ("{0}% less time for building for every House", "e"), "luck:national": ("+{0}% chance of goods of the nation you win against", "e"),
    "drone:watchtiles": ("The drone over your town reaches {0} tiles farther", "d"),
    "shelter": ("Your roads add {0}% more hitpoints to the Town Center", "d"), "reserves": ("{0} more Heavy Cavalry defend the Town Center", "d"), "alarm": ("Defenders notice attackers {0}% farther away", "d"),
    "drone:watch": ("The drone over your town reaches {0}% farther", "d"), "foe:scan": ("Enemy Recon finds your buildings for {0}% less time", "d"),
    "munition:buildings:hp": ("Buildings with two munitions: +{0}% hitpoints", "d"), "munition:buildings:damage": ("Buildings with two munitions: +{0}% damage", "d"),
    "munition:buildings:quick": ("Buildings with two munitions: +{0}% attack speed", "d"),
    "best:buildings:hp": ("Buildings: +{0}% hitpoints for each munition of level 10 or higher", "d"), "best:buildings:damage": ("Buildings: +{0}% damage for each munition of level 10 or higher", "d"),
    "beside:guards": ("Defenders come out of buildings {0}% faster for every wonder within 10 tiles", "d"),
    "dash:guards": ("Defenders from buildings that only send out defenders: +{0}% speed in their first ten seconds", "d"),
    "dash:leader": ("A Commander who defends your town: +{0}% speed in the first ten seconds", "d"),
    "treaty:minor": ("Peace Treaty after a small defeat: +{0} h", "d"), "treaty:major": ("Peace Treaty after a heavy defeat: +{0} h", "d"),
    "treaty:most": ("Peace Treaty after a total defeat: +{0} h", "d"),
    # the land
    "toll": ("+{0}% toll from your roads", "e"), "connected:toll": ("Stonehenge on a road to your Town Center: +{0}% toll from your roads", "e"), "cost:land": ("New land costs {0}% less", "e"), "time:land": ("{0}% less time for new land", "e"),
    "citizens:land": ("Citizens for new land: -{0}", "e"), "cost:clear": ("Clearing trees and rocks costs {0}% less", "e"), "flush": ("+{0}% chance to startle an animal when you clear something", "e"),
    "time:hunt": ("{0}% less time for hunting", "e"), "time:gather": ("{0}% less time for gathering and mining", "e"), "yield:game": ("Hunting brings {0}% more", "e"),
    "yield:gather": ("Gathering and mining bring {0}% more", "e"), "beside:fruittree": ("Fruit Trees within 3 tiles of a Mill bring {0}% more", "e"),
    "beside:goldmine": ("Gold Mines within 3 tiles of a Market bring {0}% more", "e"), "beside:farm": ("Farms next to a Mill make {0}% more food", "e"),
    "beside:oilwell": ("Oil Wells next to an Oil Refinery make {0}% more oil", "e"), "connected:farm": ("Farms on a road to your Town Center make {0}% more food", "e"),
    "connected:oilwell": ("Oil Wells on a road to your Town Center make {0}% more oil", "e"), "most:game": ("Animals on your land: +{0}", "e"), "most:stag": ("Stags on your land at the same time: +{0}", "e"),
    "time:regrow": ("Fruit Trees and Gold Mines are full again {0}% sooner", "e"),
    "luck:cider": ("+{0}% chance of Cider from a Fruit Tree", "e"), "luck:metal": ("+{0}% chance of Metal from a Gold Mine", "e"), "luck:fur": ("+{0}% chance of Fur when you hunt", "e"),
    "luck:leather": ("+{0}% chance of Leather when you hunt", "e"),
    **{f"luck:{good}": (f"+{{0}}% chance of {good.capitalize()} for a battle you win against another town", "e") for good in ("diamonds", "marble", "porcelain", "scrolls", "tea")},
    "game": ("{0}% more game, and it comes sooner", "e"),
    # stores, blessings, wonders
    "more:goods": ("Room for {0} more of every trade good in your Storehouse", "e"), "more:vault": ("Room for {0} more food and gold in your Vault", "e"), "more:vault:oil": ("Room for {0} more oil in your Vault", "e"),
    "truce:sooner": ("The Eiffel Tower can start its next Peace Treaty {0} h sooner", "e"), "chest:hours": ("Stars count for the next Victory Chest {0} h sooner", "e"),
    "more:stores": ("Room for {0} more food and gold in your stores", "e"), "training:airstrip": ("Airstrip troops: {0}% less training time", "e"),
    "training:barracks": ("Barracks troops: {0}% less training time", "e"), "training:factory": ("Factory troops: {0}% less training time", "e"),
    "training:waracademy": ("War Tactics: {0}% less time to prepare", "e"),
    "stores:food": ("+{0}% room for food in your stores", "e"), "stores:gold": ("+{0}% room for gold in your stores", "e"), "stores:oil": ("+{0}% room for oil in your stores", "e"),
    "blessing": ("All blessings give {0}% more", "e"), "blessing:time": ("Blessings last {0}% longer", "e"), "room:goods": ("+{0}% room for trade goods in your Storehouse", "e"),
    "vault": ("+{0}% room for food and gold in your Vault", "e"), "vault:oil": ("+{0}% room for oil in your Vault", "e"), "vault:interest": ("Your Vault pays {0}% more interest a day", "e"),
    "wonders:attack": ("What wonders give your army: +{0}%", "a"), "wonders:economy": ("What wonders give your economy: +{0}%", "e"),
    "wonders:defence": ("What wonders give your defense: +{0}%", "d"), "wonders:time": ("Gifts of wonders are ready {0}% sooner", "e"),
    "wonders:hours": ("Gifts of wonders older than the Atomic Age are ready {0} h sooner", "e"), "cost:wonder": ("Replacing a wonder costs {0}% less", "e"),
    # battles and wars pay
    "loot": ("+{0}% of all resources you loot", "e"), "loot:food": ("+{0}% of the food you loot", "e"), "loot:gold": ("+{0}% of the gold you loot", "e"),
    "loot:oil": ("+{0}% of the oil you loot", "e"), "raided:oil": ("The most oil that attackers can take is {0}% less", "e"),
    # a won battle brings the bonus for the victory itself, and one from the league
    "domination": ("+{0}% victory bonus", "e"), **{f"domination:{r}": (f"+{{0}}% {r} from the victory bonus", "e") for r in ("food", "gold", "oil")},
    **{f"bounty:{r}": (f"+{{0}}% {r} from the league bonus", "e") for r in ("food", "gold", "oil")},
    "retrain": ("The troops you lost are back at once and without a price", "e"),
    "boat": ("The league boat comes {0} h sooner", "e"), "goods:battle": ("Trade goods for a battle you win against another town: +{0}", "e"),
    "won:fragments": ("+{0}% Mysterious Fragments for won battles", "e"), "chest:loot": ("+{0}% food and gold in Victory Chests", "e"),
    "chest:stars": ("Stars for a Victory Chest: -{0}", "e"), "chest:goods": ("Trade goods in a Victory Chest: +{0}", "e"),
    "warWon:platinum": ("+{0} Platinum for every World War you win", "e"), "warReward:food": ("+{0}% food from World Wars", "e"), "warReward:gold": ("+{0}% gold from World Wars", "e"),
    "warReward:oil": ("+{0}% oil from World Wars", "e"), "rubies": ("+{0}% Rubies from World Wars", "e"),
    "coalitionArms": ("Coalition troops are {0}% stronger", "a"), "study:embassy": ("Upgrades of coalitions cost {0}% less", "e"), "guests": ("Room for donated troops: +{0}", "a"),
    "cost:coalition:goods": ("Coalitions cost {0} less of every trade good", "e"), "cost:coalition:goods:5": ("Coalitions from level 5 on cost another {0} less of every trade good", "e"),
    "warRoom:food": ("+{0}% room in your Command Post for food", "e"), "warRoom:gold": ("+{0}% room in your Command Post for gold", "e"), "warRoom:oil": ("+{0}% room in your Command Post for oil", "e"),
    "warRoom:rubies": ("+{0}% room in your Command Post for Rubies", "e"), "commandGuards": ("Defenders of your Command Post in a World War: +{0}", "d"),
    **{f"luck:{good}": (f"+{{0}}% chance of {good.capitalize()} for a battle you win against another town", "e") for good in ("timber", "cheese", "salt", "silk")},
    # expeditions
    "voyage:loot": ("Expeditions bring {0}% more resources", "e"), "voyage:goods": ("Trade goods from an expedition: +{0}", "e"), "voyage:time": ("Expeditions return {0}% sooner", "e"),
    "voyage:general": ("A General brings {0}% more from an expedition", "e"), "voyage:citizen": ("Citizens for an expedition: -{0}", "e"),
    # laws
    "law:food": ("Contributing to laws costs {0}% less food", "e"), "law:gold": ("Contributing to laws costs {0}% less gold", "e"), "law:oil": ("Contributing to laws costs {0}% less oil", "e"),
    **{f"law:luck:{n}": (f"+{{0}}% chance that a contribution counts {n} times", "e") for n in (2, 10, 20)},
    "lawCost": ("Contributing to laws costs {0}% less food, gold and oil", "e"), "lawPoints:crowns": ("Contributions paid with Crowns bring {0} more Research Points", "e"),
    **{f"lawPoints:{n}": (f"A contribution that counts {n} times brings {{0}} Research Points", "e") for n in (2, 5, 10, 20)},
    "allianceXp:first": ("+{0} Alliance XP for the first win against a War Base", "e"), "allianceXp:forty": ("+{0} Alliance XP for 40% of all stars in a World War", "e"),
    "allianceXp:sixty": ("+{0} Alliance XP for 60% of all stars in a World War", "e"), "allianceXp:win": ("+{0} Alliance XP for a World War that is won", "e"),
    "help:building": ("Allies can shorten the work on a building: level {0}", "e"), "help:library": ("Allies can shorten research in your Library: level {0}", "e"),
    "explodes:shooting": ("The enemy's Town Center and buildings that shoot explode when they fall", "a"), "flares:walls": ("The first wall that falls calls out all defenders nearby", "d"),
    "opens:rocketarsenal": ("The Rocket Arsenal can be built", "d"),
    "help:university": ("Allies can shorten research in your University: level {0}", "e"), "parliament:cannon": ("A cannon defends your Parliament", "d"),
    "gunners:castle": ("2 Machine Gun Defenders, instead of Heavy Infantry, come out with every General who defends your town", "d"), "parliament:guards": ("Heavy Infantry Defenders come out of your Parliament again and again", "d"), "manuals:wall": ("Raising a wall takes {0} fewer Upgrade Manuals", "e"),
    # so much less, after everything that is counted in percent
    "off:economy": ("Economic buildings cost {0} less food or gold", "e"), "off:army": ("Army buildings cost {0} less food or gold", "e"), "off:army:oil": ("Army buildings cost {0} less oil", "e"),
    "off:defence": ("Defensive buildings cost {0} less food or gold", "e"), "off:defence:oil": ("Defensive buildings cost {0} less oil", "e"), "off:core": ("The Town Center costs {0} less food and gold", "e"),
    "off:barracks": ("Upgrades of Barracks troops cost {0} less food or gold", "e"), "off:tactics": ("Upgrades of war tactics cost {0} less food or gold", "e"),
    "off:generals": ("Upgrades of Generals cost {0} less food or gold", "e"), "off:embassy": ("Upgrades of coalitions cost {0} less food or gold", "e"),
    "off:airstrip:oil": ("Upgrades of Airstrip troops cost {0} less oil", "e"), "off:factory:oil": ("Upgrades of Factory troops cost {0} less oil", "e"),
    "off:time:trap": ("Upgrades of traps are done {0} sooner", "e"), "free:building": ("Building, research and the recovery of Generals cost no Crowns in their last {0} minutes", "e"),
    # what is learned, and what it costs
    "building:food": ("Buildings cost {0}% less food", "e"), "building:gold": ("Buildings cost {0}% less gold", "e"), "building:oil": ("Buildings cost {0}% less oil", "e"),
    "library:food": ("Research in the Library costs {0}% less food", "e"), "library:gold": ("Research in the Library costs {0}% less gold", "e"),
    "library:oil": ("Research in the Library costs {0}% less oil", "e"), "cost:training": ("Troops cost {0}% less", "e"),
    "cost:training:barracks": ("Barracks troops cost {0}% less", "e"), "cost:training:factory": ("Factory troops cost {0}% less", "e"),
    "library:economy": ("Economy technologies cost {0}% less", "e"), "library:army": ("Military technologies cost {0}% less", "e"),
    "library:defense": ("Defense technologies cost {0}% less", "e"), "library:time": ("{0}% less time for research in the Library", "e"),
    "cost:university": ("Skills cost {0}% less", "e"), "university:food": ("Skills cost {0}% less food", "e"), "university:gold": ("Skills cost {0}% less gold", "e"),
    "university:oil": ("Skills cost {0}% less oil", "e"), "university:time": ("{0}% less time for skills", "e"), "university:time:food": ("{0}% less time for skills that cost food", "e"),
    "university:time:gold": ("{0}% less time for skills that cost gold", "e"), "citizens:skills": ("Citizens for every skill: -{0}", "e"),
    "citizens:skills:food": ("Citizens for skills that cost food: -{0}", "e"), "citizens:skills:gold": ("Citizens for skills that cost gold: -{0}", "e"),
    "cost:dronefactory": ("Directives cost {0}% less", "e"), "drone:oil": ("A flight of your drone costs {0}% less oil", "e"), "dronefactory:time": ("{0}% less time for directives", "e"),
    "castle:oil": ("Generals cost {0}% less oil", "e"), "castle:time": ("{0}% less time for upgrades of Generals", "e"),
    "cost:commander": ("Commanders cost {0}% less", "e"), "commander:time": ("{0}% less time for upgrades of Commanders", "e"),
    "cost:waracademy": ("Upgrades of war tactics cost {0}% less", "e"), "waracademy:time": ("{0}% less time for upgrades of war tactics", "e"),
    "building:materials": ("Buildings need {0}% less material from the Manufactory", "e"), "study:materials": ("Troop upgrades need {0}% less material from the Manufactory", "e"),
    "blacksmith:cost": ("Upgrades of troops, war tactics and coalitions cost {0}% less", "e"), "blacksmith:time": ("{0}% less time for upgrades of troops, war tactics and coalitions", "e"),
    "study:troops": ("Troop upgrades cost {0}% less", "e"), "study:time:troops": ("{0}% less time for troop upgrades", "e"), "cost:nation": ("Changing your nation costs {0}% less", "e"),
    "artifacts": ("+{0} to every benefit of your artifacts", "e"), "councilors": ("+{0} to every benefit of your councilors", "e"),
    "munitions": ("+{0} to every step of your munitions for hitpoints, damage and speed", "e"),
    # the Museum
    "museum:spare": ("Storage of your Museum: room for {0} more", "e"), "museum:food": ("Levels of artifacts cost {0}% less food", "e"),
    "museum:gold": ("Levels of artifacts cost {0}% less gold", "e"), "museum:oil": ("Levels of artifacts cost {0}% less oil", "e"), "museum:blueprints": ("Levels of artifacts cost {0}% fewer Blueprints", "e"),
    "museum:supplies": ("Unlocking artifacts costs {0}% fewer Supplies", "e"), "museum:researchers": ("Unlocking artifacts takes {0}% fewer Researchers", "e"),
    "museum:benefactors": ("Unlocking artifacts takes {0}% fewer Benefactors", "e"), "museum:time": ("{0}% less time for unlocking artifacts", "e"),
    "craft:one": ("The first artifact you craft by itself each day costs {0} fewer Mysterious Fragments", "e"),
    "craft:many": ("The first time each day you craft five artifacts at once costs {0} fewer Mysterious Fragments", "e"), "craft:stars": ("+{0}% chance that a crafted artifact has three stars", "e"),
    "sale:fragments": ("+{0}% Mysterious Fragments for sold artifacts", "e"), "sale:blueprints": ("+{0}% Blueprints for sold artifacts", "e"),
    "warhall": ("+{0} to every benefit of Legendary artifacts in your World War Hall", "a"),
    # the Manufactory
    "rate:materials": ("Materials are made {0}% faster", "e"), "holds:materials": ("+{0}% room for finished materials in your Manufactory", "e"), "forge": ("Components take {0}% less material", "e")}
WAR = "war:"  # before any other kind: it counts in a World War only
IN_WAR = {"missiles": "Missile Launch: {0} more in every battle of a World War", "shelter": "In a World War your roads add {0}% more hitpoints to the Town Center"}
SIDES = {"a": "attack", "d": "defence", "e": "economy"}
# Kinds that are written elsewhere (build_content.KINDS, systems.NAMES, museum.names) and are not for the army
HOME = {"gathering", "stores", "building", "training", "study", "raided", "rate:gold", "rate:food", "rate:oil", "rate:fragments", "cost:building", "cost:tactics", "cost:generals",
        "harvest", "refund", "cost:library"}
COVER = {"strength", "guns", "guard", "traps", "airdefense", "silo", "castle", "garrison", "tower", "catapult", "ballistatower", "snipertower", "redoubt"}


def gains(text):
    """What five levels give, one after the other: "most:road 5; toll 10 + most:road 5". For a skill, whose every level gives the same, there is one."""
    out = []
    for level in text.split(";"):
        out.append([(k, round(float(n) * 10)) for k, n in (one.split() for one in level.split(" + "))])
    return out


def side(kind):
    """attack, defence or economy: where the overview lists it, and which of the gifts of wonders it is among."""
    if kind.startswith(WAR):
        kind = kind[len(WAR):]
    if kind in SINGLE:
        return SIDES[SINGLE[kind][1]]
    if kind in HOME:
        return "economy"
    if kind in COVER:
        return "defence"
    verb, _, what = kind.rpartition(":")
    if verb.startswith("foe"):
        return "defence" if verb in ("foe:hp", "foe:damage", "foe:lasts") or verb == "foe:quick" and what not in DEFENSES else "attack"
    if verb in ("strength", "guns", "connected", "slow", "dulls", "threat", "guards", "pace", "second", "first", "sees", "lures", "blasts", "dazes", "damage10", "flares") or verb.startswith("guard:") or verb in BOTH | {"slows"} and what in DEFENSES:
        return "defence"
    return "economy" if verb in ECONOMY else "attack"


DEFENSES = set(PLACES)  # and every building, see use
BOTH = {v for v in BUILDINGS if v in UNITS} - ECONOMY | {"decoys", "loyal", "steady"}


def use(kinds, units, buildings, tactics, items, goods, things, own):
    """The entries for these kinds: words, what they are about, and the side. own: words that are written elsewhere."""
    called = lambda *lists: {x["id"]: x["name"] for one in lists for x in one}
    houses, others = {**called(buildings), **PLACES}, {**called(things, items, goods, tactics, units), **PEOPLE}
    DEFENSES.update(b["id"] for b in buildings)
    heals = {u["id"] for u in units if u.get("heals")}
    crewed = {b["id"] for b in buildings if any(l.get("guard") for l in b["levels"])}
    out = []
    for kind in kinds:
        war = kind.startswith(WAR)
        plain = kind[len(WAR):] if war else kind
        verb, _, what = plain.rpartition(":")
        if plain in SINGLE:
            name, of = SINGLE[plain][0], ""
        elif plain in own and not war:
            name, of = own[plain], ""
        else:
            built = verb in BUILDINGS and what in houses
            name = (BUILDINGS if built else {**OTHERS, **UNITS}).get(verb, "")
            of = houses[what] if built else others.get(what) or houses.get(what, "")
            if verb.startswith("guard:") and what in ("all", "infantry", "riders"):
                name = name.replace(" in defense", "")
            if verb == "damage" and what in heals:
                name = "{1}: +{0}% healing"
            if verb == "bonus" and what in heals:
                name = "{1}: +{0}x healing for whom it heals best"
            if verb == "waves" and what == "recon":
                name = "{1}: ready again {0}% sooner"
            if verb == "sooner" and built and what in crewed:
                name = "{1}: defenders come out {0} s sooner"
            if not name or not of:
                raise SystemExit(f"effects.py has no words for {kind}")
        if war:
            name = IN_WAR.get(plain) or name.replace("{1}:", "{1} in a World War:")
        out.append(dict(id=kind, name=name, side=side(kind), **(dict(of=of) if of else {})))
    return out
