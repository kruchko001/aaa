"""What there is to do in each age from the second on: a chain of main quests that a councilor tells about, and side quests.

Names, order, speakers, what is asked for and what it brings are those of the research (see figures.json). Everything that is said is Astra's own, and so are the
names of the quests that the research has none for: those of the second age, and the side quests of the third.

A line of TABLE:
    @ 4 c-hannibal                    an age and who speaks
    > ...    < ...                    said at the beginning and at the end
    = name | what | ...               a main quest and what is said with it. Each one opens the next, the last one brings the chest of the age
    + name | what    - name | what    a side quest: one that is open from the start, and one that is opened by the quest above it
What it is about: have <building>, level <building>, troop <unit>, tech <name>, skills, commander, general, wonders,
attacked <stop of the campaign>, stars <stop of the campaign>, room, researched, hunt <animal>, gather <building>, fought.
A name that comes again in a later age is counted: Farm Mastery, Farm Mastery II ...
The place of a quest in its age is its id, and how much is asked for is found by it.
"""
import re

import arms
import buildings
import research

FIGURES = {x["placeInResearch"]: x for x in research.FIGURES["agequests"].values()}
TABLE = """
@ 2 c-gozen
> Tomoe Gozen. Give me a good horse and a steady hand, and I hold any gate. Let us make your town ready.
< You have fought, built and learned. The Bronze Age is waiting, and I do not worry about you.
= First Strike | attacked assyria | A wall says little about those behind it. Ride to Assyria and see for yourself. Win or lose, you will know more.
= Full Sacks | have mill | Nobody draws a bow with an empty stomach. Build a Mill, and keep the food there.
= A Better Yard | level barracks | Good soldiers need a good place to train. Give your Barracks another level.
= Rank and File | room | One rider can be brave. It takes many to hold a field. Fill the ranks.
= On to Nineveh | stars nineveh | Nineveh is proud of its walls. Three stars, and they will talk about you there.
= Market Day | have market | Gold that nobody guards is gone by morning. Build a Market for it.
= Hammer and Anvil | have blacksmith | My sword has saved me more than once. Whoever made it had saved me before that. Build a Blacksmith.
= Sharper Blades | researched | Practice the same cut a thousand times, then ask for a better blade. Upgrade your first troops.
= Up the River | stars upper-euphrates | Follow the Euphrates to where it begins, and leave nothing half done. I want to see all five stars.
+ Under One Roof | have house
- Eyes on the Hill | have tower
- A Small Orchard | have fruittree
- Four Eyes See More | have tower
+ On the Trail | hunt deer
- Ripe Fruit | gather fruittree
- Quick Paws | hunt bunny
- Glitter in the Rock | gather goldmine
@ 3 c-leonidas
> I am Leonidas of Sparta. A town that wants to be great begins with discipline, and with full storerooms.
< Well done. What you have built stands firm. The Iron Age will ask for more.
= Archival Studies | have archive | Write down what works. An Archive saves every builder time.
= Market Magnate | have market | Gold that lies in the open belongs to thieves. Build Markets for it.
= Magnificent Mills | have mill | No army marches hungry. Let the Mills fill up.
= Residential District | have house | Three hundred can hold a pass. A town needs more people than that.
+ Stars over Babylonia | stars babylonia
- Stars over Uruk | stars uruk
- Stars over Ur | stars ur
+ Test of Courage | fought
- Test of Strength | fought
- Test of Patience | fought
+ The First Field | have farm
- The First Stones | have road
- The First Caravan | have caravan
@ 4 c-hannibal
> Hannibal Barca. I will show you how to find a way where others see only mountains.
< You have allies, gods and plans now. Few commanders start with that much.
= Open the Gates! | have alliancegate | Nobody crosses the Alps alone. Repair the Alliance Gate, and friends will come.
= Pray for Progress | have temple | Ask for a blessing before a campaign. It costs little and gives courage.
= Wars of the World | have commandpost | Whoever wants to win a war needs a place to plan it. Build a Command Post.
= Bombs Away! | have catapult | Stones that fly over walls. I would have given ten elephants for that.
+ Frugal Farming | have farm
- Capable Caravans | have caravan
+ Closed Off | have wall
- Slow and Steady | have caltrops
- Close the Gates | have gate
+ Great Garrisons | have garrison
- Watchful Eye | have tower
@ 5 c-pericles
> Welcome. I am Pericles. Let us build a town that people will still talk about in two thousand years.
< Look around: schools, towers and wonders. This is what a golden age looks like.
= Residential District | have house | A town is its people. Make room for more of them.
= Academic Inquiry | have waracademy | Courage wins one fight, knowledge wins the next ten. Build a War Academy.
= Book Smart | have library | Nothing serves a town as long as what it has learned. Build a Library.
= Cavalry Defenders | have stables | Horses behind the gate make attackers think twice.
= Armor Piercing | have ballistatower | For the heaviest attackers you need the heaviest bolts.
= From Below | have ambushtrap | Let them believe the way is free. The surprise comes from below.
= Wonderous | wonders | Build something that is of no use at all, only magnificent. It will be of use all the same.
+ Barracks Budget | have barracks
- Heavy Infantry Mastery | troop soldier
- Ranged Infantry Mastery | troop archer
- Heavy Cavalry Mastery | troop cavalry
+ Frugal Farming | have farm
- Capable Caravans | have caravan
+ Great Garrisons | have garrison
- Bombardment | have catapult
- Spikey Step | have spiketrap
@ 6 c-bruce
> Robert the Bruce. I lost more than one battle before I won. Keep at it, and nobody can stop you.
< A Castle, coalitions and sharper blades. Now let them come.
= Generals, Assemble | have castle | Good soldiers follow good leaders. Build a Castle, and generals will come.
= Coalitions | have embassy | I needed friends from far away more than once. An Embassy finds them.
= Lawful Good | have parliament | An alliance that makes its own laws grows stronger with each of them.
= Barracks Bolstering | level barracks | Better Barracks, better troops. It is as simple as that.
= Arming Up | level blacksmith | A dull sword is only a heavy stick. Give the Blacksmith something to do.
= Heavy Infantry Mastery | troop soldier | Shoulder to shoulder, and nobody moves. That is how we stood our ground.
= Ranged Infantry Mastery | troop archer | Arrows first, then the rest. Train your archers well.
= Library Learnings | level library | Even a king can learn. Raise your Library.
= Battle and Tactics | tech Battle Tactics | Read about it before you have to live through it.
= Heavy Cavalry Mastery | troop cavalry | Riders decide a battle when the right moment comes.
= Wall Miner Mastery | troop batteringram | If a wall stands in the way, send those who bring it down.
+ Capable Caravans | have caravan
- Frugal Farming | have farm
- Mill Mastery | level mill
- Market Mastery | level market
- Caravan Mastery | level caravan
- Farm Mastery | level farm
+ Blessed | level temple
- Archival Knowledge | level archive
- Central Command | level commandpost
- Assembled Alliance | level alliancegate
- Commander Mastery | commander
- War Training | level waracademy
+ Tower Mastery | level tower
- Anti-Cavalry | level ballistatower
- Cavalry Defenders | level stables
- Closed Off | have wall
- Caltrop Mastery | level caltrops
- Spike Trap Mastery | level spiketrap
- Ambush Trap Mastery | level ambushtrap
@ 7 c-chingshih
> Ching Shih. Once I gave orders to more ships than most kings. Let us see what you can do.
< Gold behind locks, books and guns. You learn fast.
= Residential District | have house | My fleet had more people than many a town. Yours should grow, too.
= Marvelous Museum | have museum | Treasures belong where people can see them, and where they make you stronger.
= Council of War | level councilchambers | Listen to many voices, then decide alone. Raise your Council Chambers.
= Counter-Infantry | have redoubt | A crowd at your door? A Redoubt clears the deck.
= Safe Money | have vault | I know how thieves think. Put your gold into a Vault.
= Higher Learnings | have university | There are teachers from everywhere. Build a University and listen to them.
= Well Studied | skills | One page is a start. Read a few more.
= Library Learnings | level library | A bigger Library holds better ideas.
= Rally! | tech Banners | Raise the flag, and everybody knows where to go. Learn about Banners.
= Wonderful | wonders | One wonder is an ornament. More of them are a statement.
+ Caravan Mastery | level caravan
- Farm Mastery | level farm
- Blessed | level temple
- Central Command | level commandpost
- Archival Knowledge | level archive
- Watchful Eye | have tower
- Mortar Mastery | level catapult
- Cavalry Defenders | level stables
- Closed Off | have wall
+ Barracks Bolstering | level barracks
- Arming Up | level blacksmith
- Ranged Siege Mastery | troop rangedsiege
- Supply Cart Mastery | troop supplywagon
- Heavy Infantry Mastery | troop soldier
- Commander Mastery | commander
- Ranged Infantry Mastery | troop archer
+ Readied Redoubts | have redoubt
- Assembled Alliance | level alliancegate
- Generals, Assemble | level castle
- War Training | level waracademy
- Coalitions | level embassy
- Central Defense | tech Partisans
- Trap Research | tech Engineering
@ 8 c-cleopatra
> I am Cleopatra. A new source of power lies under your feet. Use it before others do.
< Oil, machines and a famous general. Your neighbors will speak politely from now on.
= Black Gold | have oilwell | In my day the Nile gave us everything. Today it is what lies below the sand.
= Oil Storage | have oilrefinery | What flows must be kept. Build an Oil Refinery.
= Advanced Arms | have factory | The time of horses is ending. Build a Factory.
= Factory Mastery | level factory | A Factory that stands still is a palace without guests. Fill it with life.
= Arming Up | level blacksmith | New weapons need new tools. Raise your Armory.
= Machine Gun Mastery | troop machinegun | Loud, but convincing. Get more of them.
= Guerrilla Mastery | troop commando | They come from nowhere and are gone again. I like them.
= Generals, Assemble | level castle | A general expects a house worthy of the rank.
= Glorious Leader | general | Choose one general, and make that one famous.
+ Anti-Cavalry | level ballistatower
- War Training | level waracademy
- Trapped Ground | have spiketrap
- Spike Trap Mastery | level spiketrap
+ Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
- Archival Knowledge | level archive
+ Barracks Bolstering | level barracks
- Mortar Infantry Mastery | troop lightsiege
- Heavy Infantry Mastery | troop soldier
- Ranged Infantry Mastery | troop archer
- Commander Mastery | commander
- Raider Mastery | troop rangedcav
+ Higher Learnings | level university
- Well Studied | skills
- Library Learnings | level library
- Decisive Defense | tech Citadels
- Great Generals | tech Leadership
@ 9 c-shakazulu
> Shaka. Speed, order and surprise: that is how small peoples become great ones.
< You own the sky now, and you make your own weapons. My regiments would salute you.
= Residential District | have house | Many hands, many spears. Build more Houses.
= Aerial Assault | have airstrip | Whoever flies does not ask about walls. Build an Airstrip.
= Glorious Innovation | have manufactory | I gave my warriors a better spear. Your Manufactory can do more than that.
= Library Learnings | level library | Strength without knowledge runs in circles.
= Deep Drilling | tech Drilling | Dig deeper. The best oil lies where nobody looks.
= Museum Mastery | level museum | Remember those who came before you, and show it.
= Oil Refinery Mastery | level oilrefinery | Machines are thirsty. Make sure there is always enough.
= Factory Mastery | level factory | Your Factory must be as quick as a runner at dawn.
= Aerial Defense | have airdefense | If you can fly, so can they. Look up.
= Council of War | level councilchambers | Ask the old and the young. Raise your Council Chambers.
= Long Shot | have snipertower | One shot, from farther away than they can see.
= Wonderful | wonders | Build so that your grandchildren will boast about it.
+ Black Gold | have oilwell
- Oil Well Mastery | level oilwell
- Mill Mastery | level mill
- Farm Mastery | level farm
- Market Mastery | level market
- Caravan Mastery | level caravan
+ Mortar Mastery | level catapult
- Tower Mastery | level tower
- Entangled | have caltrops
- Barbed Wire Mastery | level caltrops
- Surprise! | have ambushtrap
+ Homeland Security | have bunker
- Closed Off | have wall
- Assembled Alliance | level alliancegate
- Generals, Assemble | level castle
- Glorious Leader | general
- Garrison Mastery | level garrison
- Commander Mastery | commander
- Central Command | level commandpost
+ Arming Up | level blacksmith
- Heavy Tank Mastery | troop heavytank
- Machine Gun Mastery | troop machinegun
- Fighter Mastery | troop fighter
- Bomber Mastery | troop bomber
- Ranged Siege Mastery | troop rangedsiege
@ 10 c-churchill
> Winston Churchill. These are demanding times, so let us get to work. Tea can wait.
< Splendid. I have seen islands that were prepared worse.
= Launch Codes | have missilesilo | I hope you never need it. Build it all the same.
= Interference | have sambattery | The sky over your town should belong to you.
= Advanced Arms | have factory | Wheels, armor and a cannon. That makes an impression.
= Black Gold | have oilwell | An empire runs on oil, whether it likes it or not.
= Airstrip Mastery | level airstrip | Pilots are only as good as their runway.
= Oil Refinery Mastery | level oilrefinery | Fill the tanks. You will not find time for it later.
= Arming Up | level blacksmith | Good tools win half the war. Raise your Armory.
= Bazooka Mastery | troop bazooka | A tank is impressive until somebody with a bazooka turns up.
= Transport Mastery | troop transport | The quickest way to the front leads through the air.
= Closed Off | have wall | Laying bricks calms the nerves. I speak from experience.
+ Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
- Oil Well Mastery | level oilwell
+ Generals, Assemble | level castle
- Glorious Leader | general
- War Training | level waracademy
- Bunker Mastery | level bunker
- Bastion Mastery | level bastion
- Factory Mastery | level factory
+ Caltrop Mastery | level caltrops
- Watch Your Step | have spiketrap
- Mine Mastery | level spiketrap
- Surprise! | have ambushtrap
- Ambush Trap Mastery | level ambushtrap
- Commander Mastery | commander
- Garrison Mastery | level garrison
+ Library Learnings | level library
- Glorious Warfare | tech Warfare
- Missile Barrage | tech Guided Missiles
- Higher Learnings | level university
- Well Studied | skills
@ 11 c-wake
> Nancy Wake. They called me the White Mouse, because nobody could catch me. Let us be clever.
< Decoys, friends and a good plan. Nobody will catch you either.
= Residential District | have house | Every house is a hiding place, and every neighbor a friend.
= Aerial Assault | have airstrip | At night, from above, and gone before anybody wakes up.
= Phony Forces | have decoytrap | The best tower is one that is not there at all.
= Decoy Trap Mastery | level decoytrap | What is not real has to look all the better.
= Assembled Alliance | level alliancegate | I never worked alone. Make more room for your allies.
= Coalitions | level embassy | A good contact is worth more than a crate of ammunition.
= Central Command | level commandpost | Plans, radios and strong coffee. Improve your Command Post.
= Museum Mastery | level museum | Old things tell you a lot about people. Look at them closely.
= Manufactory Mastery | level manufactory | Make it yourself, then nobody can take it from you on the way.
= Wonderful | wonders | They will see your town from far away. Let them look.
+ Oil Refinery Mastery | level oilrefinery
- Oil Well Mastery | level oilwell
- Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
+ Anti-Tank Mastery | level ballistatower
- Tank Depot Mastery | level stables
- Sniper Tower Mastery | level snipertower
- Air Defense Mastery | level airdefense
- Redoubt Mastery | level redoubt
+ Airstrip Mastery | level airstrip
- Factory Mastery | level factory
- Barracks Bolstering | level barracks
- Arming Up | level blacksmith
- Machine Gun Mastery | troop machinegun
- Heavy Tank Mastery | troop heavytank
- Commander Mastery | commander
- Mortar Infantry Mastery | troop lightsiege
+ Higher Learnings | level university
- Well Studied | skills
- Library Learnings | level library
- Airborne Infantry | tech Elite Paratroopers
- Food for the Machine | tech War Reparations
@ 12 c-bolivar
> Simón Bolívar. I freed half a continent. Together we will see to it that nobody threatens your town.
< A town that warns itself, learns and trusts its allies is a free town.
= Rally the Troops! | have signalflare | One light in the night sky, and everybody comes.
= Tripwire | have claymore | Whoever comes uninvited should at least be noticed.
= Arming Up | level blacksmith | Freedom needs friends, and now and then better weapons.
= Library Learnings | level library | A people that reads is hard to deceive. Raise your Library.
= Plastics | tech Industrial Plastics | Light, cheap and never rusty. Read about it.
= Black Gold | have oilwell | This land is rich. Take what it offers.
= Assembled Alliance | level alliancegate | Divided we are many. United we are strong.
= Museum Mastery | level museum | A people that remembers is hard to bend.
= Council of War | level councilchambers | I listened to my council. Not always, but I listened.
= Closed Off | have wall | Walls are no shame, as long as the gates can open.
+ Generals, Assemble | level castle
- Glorious Leader | general
- War Training | level waracademy
- Coalitions | level embassy
- Oil Refinery Mastery | level oilrefinery
- Mill Mastery | level mill
- Market Mastery | level market
+ Missile Silo Mastery | level missilesilo
- Tower Mastery | level tower
- Mortar Mastery | level catapult
- Bunker Mastery | level bunker
- S.A.M. Battery Mastery | level sambattery
+ Barracks Bolstering | level barracks
- Attack Helicopter Mastery | troop attackheli
- Heavy Cavalry Mastery | troop cavalry
- Heavy Infantry Mastery | troop soldier
- Ranged Infantry Mastery | troop archer
- Commander Mastery | commander
- Supply Cart Mastery | troop supplywagon
+ Airstrip Mastery | level airstrip
- Fighter Mastery | troop fighter
- Bomber Mastery | troop bomber
- Transport Mastery | troop transport
@ 13 c-joan
> I am Joan. I was young, and nobody believed in me either. Let us begin.
< You went ahead, and they followed. That is all there is to it.
= Manufactory Mastery | level manufactory | Good armor saved my life more than once. Make some for your people.
= Missile Silo Mastery | level missilesilo | Fire from the sky. May it only ever defend.
= Wall Mastery | level wall | I have climbed enough walls to know: height helps.
= Interference | have sambattery | Watch the sky, day and night.
= S.A.M. Battery Mastery | level sambattery | It has to hit the first time.
= Air Defense Mastery | level airdefense | Whoever attacks from above needs an answer from below.
= Locked Gates | have gate | Every gate that you open must also close.
= Generals, Assemble | level castle | Stand in front of your people, not behind them. Improve your Fort.
= Glorious Leader | general | Courage can be learned. Show your general how.
= Wonderful | wonders | Build high. Somebody up there may be pleased.
+ Oil Refinery Mastery | level oilrefinery
- Oil Well Mastery | level oilwell
- Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
+ Tank Depot Mastery | level stables
- Tower Mastery | level tower
- Ambush Trap Mastery | level ambushtrap
- Bunker Mastery | level bunker
- Bastion Mastery | level bastion
+ Library Learnings | level library
- Technological Advancements | tech Microprocessor
- Code Red | tech Offensive Ballistics
- Higher Learnings | level university
- Commander Mastery | commander
- Well Studied | skills
+ Arming Up | level blacksmith
- Bazooka Mastery | troop bazooka
- MRL Mastery | troop mrl
- APC Mastery | troop apc
- Fighter Mastery | troop fighter
- Bomber Mastery | troop bomber
@ 14 c-nobel
> Alfred Nobel. I hold more than three hundred patents. One more idea will not hurt.
< I will put in a good word for you. There might be a prize in it.
= Residential District | have house | Every great idea needs a roof over its head.
= Missile Silo Mastery | level missilesilo | Careful with that. I know what I am talking about.
= Airstrip Mastery | level airstrip | Longer runways, bigger plans.
= Armored Reinforcements | have armoredambush | A heap of branches with an engine. I wish it had been my idea.
= Council of War | level councilchambers | Invite clever people, then let them talk.
= Barracks Mastery | level barracks | Order and dry powder. Most of all dry powder.
= Factory Mastery | level factory | I ran many factories. The secret is good maintenance.
= Generals, Assemble | level castle | Give your generals good maps, and a good night's sleep.
= Lawful Good | level parliament | Peace needs rules. Raise your Parliament.
+ Oil Refinery Mastery | level oilrefinery
- Oil Well Mastery | level oilwell
- Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
+ Air Defense Mastery | level airdefense
- Garrison Mastery | level garrison
- Suppressing Fire | level redoubt
- Sniper Tower Mastery | level snipertower
- S.A.M. Battery Mastery | level sambattery
+ Arming Up | level blacksmith
- Assault Vehicle Mastery | troop assaultvehicle
- Attack Helicopter Mastery | troop attackheli
- Mortar Infantry Mastery | troop lightsiege
- Ranged Siege Mastery | troop rangedsiege
- Commander Mastery | commander
- Recon Mastery | troop recon
+ Library Learnings | level library
- Retaliation | tech Tactical Defenses
- Surveillance | tech Reconnaissance Aircraft
- Higher Learnings | level university
- Well Studied | skills
@ 15 c-guanyu
> Guan Yu. Loyalty and honor outlast every weapon. Let us see how strong both are here.
< You kept your word in everything. I would ride a thousand miles with you.
= Interceptor | have gciradar | Hear them before you see them.
= Manufactory Mastery | level manufactory | My blade was famous for its weight. Yours should be famous for its edge.
= Missile Silo Mastery | level missilesilo | Patience. Then a single blow.
= Higher Learnings | level university | I read by candlelight between two battles. You have it easier.
= Well Studied | skills | One chapter every evening.
= Library Learnings | level library | A scholar and a warrior may be the same person.
= Anti-Infantry | tech Counter Offensive | Let them come close, then strike back.
= Dogfight | tech Aerial Interception | The sky has generals, too. Study how they fight.
= Closed Off | have wall | I have guarded many a pass. A wall is a good friend.
= Generals, Assemble | level castle | Swear an oath together, and no general will leave you.
= Bastion Mastery | level bastion | Where the wall bends, it must be strongest.
= Wonderful | wonders | Build a hall that honors your friends.
+ Oil Refinery Mastery | level oilrefinery
- Oil Well Mastery | level oilwell
- Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
+ Arming Up | level blacksmith
- Barracks Mastery | level barracks
- Factory Mastery | level factory
- Heavy Tank Mastery | troop heavytank
- Bazooka Mastery | troop bazooka
- Guerrilla Mastery | troop commando
+ Aerial Assault | level airstrip
- Bomber Mastery | troop bomber
- Fighter Mastery | troop fighter
- Recon Mastery | troop recon
- Commander Mastery | commander
- Transport Mastery | troop transport
+ Bunker Mastery | level bunker
- Anti-Tank Mastery | level ballistatower
- Sniper Tower Mastery | level snipertower
- Tank Depot Mastery | level stables
- Landmine Mastery | level spiketrap
- S.A.M. Battery Mastery | level sambattery
@ 16 c-washington
> George Washington. I crossed an icy river at night. Today you send a drone, and that is far more comfortable.
< You have led well. Do not let it go to your head. I went back to my farm.
= Unmanned Operations | have dronefactory | An eye in the sky that never gets tired. Build a Drone Factory.
= Generals, Assemble | level castle | Choose officers who tell you the truth.
= Barracks Mastery | level barracks | Drill, drill and drill again. It won me a war.
= Factory Mastery | level factory | An army that makes its own equipment owes nobody anything.
= Aerial Assault | level airstrip | I would have liked a view like that.
= Missile Silo Mastery | level missilesilo | Keep it ready, and hope that it rusts.
= Rockets Away! | level rocketarsenal | Loud, bright and very effective.
= Armored Ambush Mastery | level armoredambush | We fought from behind trees as well. It works.
= Drone Command Mastery | level dronefactory | Tell your drone what to look for. Good orders are half the work.
+ Oil Refinery Mastery | level oilrefinery
- Oil Well Mastery | level oilwell
- Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
+ Arming Up | level blacksmith
- Ranged Infantry Mastery | troop archer
- Heavy Infantry Mastery | troop soldier
- APC Mastery | troop apc
- Tactical Helicopter Mastery | troop supportheli
- Commander Mastery | commander
- Heavy Cavalry Mastery | troop cavalry
+ G.C.I. Radar Mastery | level gciradar
- Barbed Wire Mastery | level caltrops
- Suppressing Fire | level redoubt
- Air Defense Mastery | level airdefense
+ Higher Learnings | level university
- Well Studied | skills
- Contribute! | tech Orders of Council
- Thick as a Brick | tech Palisades
@ 17 c-morse
> Samuel Morse here. Stop. Much to do. Stop. Let us begin. Stop.
< Message received. Everything excellent. Stop.
= Residential District | have house | More people, more messages. Build Houses.
= Manufactory Mastery | level manufactory | A good machine does one thing perfectly.
= Drone Command Mastery | level dronefactory | News from the front in seconds. In my day it took weeks.
= S.A.M. Battery Mastery | level sambattery | Three short, three long, and then a very loud one.
= Closed Off | have wall | One stone after the other, like dots and dashes.
= Barracks Mastery | level barracks | Clear orders, short sentences.
= Factory Mastery | level factory | The belt runs by itself. See to it that it runs faster.
= Aerial Assault | level airstrip | My line went from town to town. Yours goes into the sky.
= Missile Silo Mastery | level missilesilo | One signal is enough. Make sure that it arrives.
= Tower Mastery | level tower | High masts carry far. High towers, too.
= Ambush Trap Mastery | level ambushtrap | Silence is a message, too.
+ Oil Refinery Mastery | level oilrefinery
- Oil Well Mastery | level oilwell
- Market Mastery | level market
- Mill Mastery | level mill
- Farm Mastery | level farm
- Caravan Mastery | level caravan
+ Bastion Mastery | level bastion
- Bunker Mastery | level bunker
- Rockets Away! | level rocketarsenal
- Air Defense Mastery | level airdefense
- Tank Depot Mastery | level stables
- Mortar Mastery | level catapult
+ Arming Up | level blacksmith
- Recon Mastery | troop recon
- Mortar Infantry Mastery | troop lightsiege
- Attack Helicopter Mastery | troop attackheli
- Commander Mastery | commander
- Bomber Mastery | troop bomber
+ Library Learnings | level library
- The Best Offense | tech Fully Loaded Defense
- Munition Might | tech Fully Loaded Offense
- Higher Learnings | level university
- Well Studied | skills
@ 18 c-lovelace
> Ada Lovelace. I wrote instructions for a machine that did not exist yet. Now there are machines everywhere. Wonderful!
< The last line of the program is written. And then it starts again from the top.
= Residential District | have house | People first, machines second. Build a House.
= Factory Mastery | level factory | A machine can do whatever we know how to tell it.
= Heavy Tank Mastery | troop heavytank | Tons of steel, and a little arithmetic.
= Air Defense Mastery | level airdefense | The path of a plane is a curve. Curves can be calculated.
= APC Mastery | troop apc | Safely from A to B. A clean algorithm.
= Bunker Mastery | level bunker | Deep below the ground it is quiet enough to think.
= Mortar Mastery | level catapult | Angle, weight, wind. The rest is poetry.
= Aerial Assault | level airstrip | As a girl I wanted to build wings. Here they are.
= Fighter Mastery | troop fighter | Faster than a thought. Almost.
= Tactical Helicopter Mastery | troop supportheli | It stands still in the air. Even I needed a moment to understand that.
= Fort Mastery | level castle | One last calculation: a Fort that nothing can shake.
+ Tower Mastery | level tower
- Suppressing Fire | level redoubt
- Sniper Tower Mastery | level snipertower
- Rockets Away! | level rocketarsenal
- Anti-Tank Mastery | level ballistatower
- Missile Silo Mastery | level missilesilo
+ Machine Gun Mastery | troop machinegun
- Guerrilla Mastery | troop commando
- MRL Mastery | troop mrl
- Bazooka Mastery | troop bazooka
- Recon Mastery | troop recon
- Commander Mastery | commander
+ S.A.M. Battery Mastery | level sambattery
- Caravan Mastery | level caravan
- Barracks Mastery | level barracks
- Cavalry Defenders | level stables
- Farm Mastery | level farm
- Wall Mastery | level wall
- Garrison Mastery | level garrison
- Oil Well Mastery | level oilwell
+ Library Learnings | level library
- Signal Flare Mastery | level signalflare
- Drone Command Mastery | level dronefactory
- Ambush Trap Mastery | level ambushtrap
- Lawful Good | level parliament
- Decoy Trap Mastery | level decoytrap
"""

TEXT = dict(build="Build: {0}", repair="Repair: {0}", have="Own {1} \u00d7 {0}", level="Upgrade to level {2}: {0}", levels="Upgrade to level {2}: {1} \u00d7 {0}",
            army="In your army: {1} \u00d7 {0}", tech="Research completely: {0}", some="Research up to level {2}: {0}", skills="Reach {1} levels in the University",
            commander="Upgrade a commander to level {2}", general="Upgrade a General to level {2}", wonders="Own {1} wonders", directives="Choose {1} directives for your drone",
            attacked="Attack {0} in the campaign", stars="Win {1} stars in the campaign: {0}", room="Have troops that take {1} troop space", researched="Finish your first troop upgrade",
            hunt="Hunt: {0}", gather="Send a citizen here: {0}", battle="Fight a battle against another town", fought="Fight {1} battles against other towns")
GAME = dict(deer="Deer", bunny="Bunny")
STOPS = {f"{m['level']}:{s['dot']}": s["id"] for m in research.FIGURES["campaign"]["maps"] for s in research.FIGURES["campaign"]["stops"] if s["map"] == m["id"]}
# what the research calls these things in the inventory
ITEMS = {"boost_defensive": "b-tower", "boost_air_defense": "b-airdefense", "boost_air_unit_hitpoints": "b-air", "boost_attack_resources": "b-loot", "boost_oil_harvest_time": "b-oil",
         "boost_instant_retrain": "b-retrain-24", "boost_instant_retrain_1": "b-retrain-1", "boost_instant_retrain_8": "b-retrain-8", "archive_upgrade_wall": "u-wall",
         "councilor_gacha_recruitment_legendary_x11": "r-legendary", "legendaryTokens": "legendary-home"}
SPEEDS = {"archive_speedup_generic": "any", "archive_speedup_building": "building", "archive_speedup_research": "study"}


def rows():
    """(age, main or not, name, step, the quest it waits for, what, what is said), in the order of the table."""
    age, had, out = 0, {}, []
    for line in TABLE.strip().splitlines():
        mark, rest = line[0], line[2:]
        if mark == "@":
            age, numbers = int(rest.split()[0]), dict(m=0, s=0)
        elif mark in "=+-":
            name, what, *said = rest.split(" | ")
            part = "m" if mark == "=" else "s"
            numbers[part] += 1
            had[name] = had.get(name, 0) + 1
            chained = numbers[part] > 1 if mark == "=" else mark == "-"
            out.append(dict(id=f"{age}{part}{numbers[part]}", era=age, main=mark == "=", name=name, step=had[name],
                            follows=f"{age}{part}{numbers[part] - 1}" if chained else "", what=what, says=said[0] if said else ""))
    return out


def chapters():
    """Who speaks in each age, and what is said before the first main quest and after the last one."""
    out = []
    for line in TABLE.strip().splitlines():
        if line[0] == "@":
            out.append(dict(era=int(line.split()[1]), councilor=line.split()[2], greets="", parts=""))
        elif line[0] in "<>":
            out[-1]["greets" if line[0] == ">" else "parts"] = line[2:]
    return out


def add(quest, b):
    """Everything in TABLE, with its numbers. quest() takes it into the list; b has what the ages allow."""
    for r in rows():
        kind, _, thing = r["what"].partition(" ")
        known, e, count, level, of, about = FIGURES[r["id"]], r["era"], 1, 0, "", thing
        n, asks = known["amount"], known["kind"]
        assert re.sub(r" [IVX]+$", "", known["name"]) in (r["name"], "") and e == int(r["id"].partition("m" if r["main"] else "s")[0]), f"{r['id']}: {known['name']}, not {r['name']}"
        if thing == "house":  # the first two of them have no place of their own in Astra
            n -= buildings.STARTERS
        if asks in ("num_built", "fruit_tree_count") and thing or asks == "num_placed" and kind == "have" or asks == "upgrade_count" and known["level"] == 0:
            count, of, kind = n, b.called(thing, b.reached(thing, e)), "have"
            text = "have" if count > 1 else "repair" if b.BY[thing].get("ruin") else "build"
        elif asks == "upgrade_count":
            level, count, kind = known["level"], n, "level"
            text, of = "levels" if count > 1 else "level", b.called(thing, level)
        elif asks == "unit_upgrade":
            text, kind, level, of = "level", "troop", n, b.units[thing]["name"]
        elif asks in ("campaign_attacked", "campaign_stars"):
            assert STOPS[known["place"]] == thing and kind == ("attacked" if asks == "campaign_attacked" else "stars"), r
            text, count, of = kind, n, b.stops[thing]["name"]
        elif asks in ("hunt", "harvest", "prospect"):
            assert (kind, asks) in (("hunt", "hunt"), ("gather", "harvest"), ("gather", "prospect")), r
            text, count, of = kind, n, GAME[thing] if kind == "hunt" else b.BY[thing]["name"]
        elif asks in ("army_population", "any_unit_researched", "pvp_battles"):
            assert kind == dict(army_population="room", any_unit_researched="researched", pvp_battles="fought")[asks], r
            text, count = "battle" if kind == "fought" and n == 1 else kind, n
        elif asks == "TECH_RESEARCHED":
            tech = next(s for s in b.subjects if s["school"] == "library" and s["name"] == thing)
            text, about, of, level = "tech", tech["id"], thing, tech["most"]
        elif asks == "UNIVERSITY_RESEARCH_DELTA":
            text, count, about = "skills", n, ""
        elif asks in ("commander_level", "general_level"):
            text, level, about = kind, n, ""
        else:
            assert kind == "wonders", r
            text, count, about = "wonders", n, ""
        pays, items = reward(known["rewards"], e)
        quest(r["id"], TEXT[text], kind, count, pays, e, name=r["name"], step=r["step"], main=r["main"], follows=r["follows"], about=about, of=of, level=level, says=r["says"], items=items)


def reward(all, era):
    """(what goes into the stores, what goes into the inventory)"""
    pays, items = {}, {}
    for x in all:
        what, n = x["what"], x["amount"]
        if "COALITION" in x.get("contents", {}):  # goods that a nation sends; which ones is Astra's own
            pays["tea" if era < 9 else "timber"] = x["contents"]["COALITION"]
        elif "contents" in x:
            pays.update(x["contents"])
        elif what in SPEEDS:
            items[f"s-{SPEEDS[what]}-{x['minutes']}"] = n
        elif what.startswith("mystery_box"):
            items[f"age-{era}"] = n
        elif what == "drone_directive_propaganda":
            items[f"d-propaganda-{x.get('level') or 2}"] = n * next(d for d in arms.DIRECTIVES if d["id"] == "d-propaganda")["levels"][(x.get("level") or 2) - 1]["charges"]
        elif what in ITEMS:
            items[ITEMS[what]] = n
        else:
            pays[what] = n
    return pays, items


def validate(content, b):
    """Whatever is wrong with these quests, in words."""
    errors, had = [], {}
    items, lies = {i["id"] for i in content["items"]}, {t["id"]: t for t in content["land"]["things"]}
    known = {f["id"] for f in content["growth"]["finds"]}
    free = [s for s in content["growth"]["subjects"] if s["school"] == "university" and s["pays"] != "sapphires"]
    for q in content["quests"]:
        e, about, level, id = q["era"], q["about"], q["level"], f"quest {q['id']} {q['name']}"
        if q["follows"] and (q["follows"] not in had or had[q["follows"]] != (e, q["main"])):
            errors.append(f"{id}: comes after {q['follows']}, which is not before it in the same list")
        had[q["id"]] = (e, q["main"])
        # Library and University allow a few more of some buildings. One age later is soon enough for a commander: the research asks for that itself
        room = lambda: b.BY[about]["maxByEra"][e - 1] + sum(g["tenths"] // 10 for s in b.subjects for g in s["gives"] if g["kind"] == "most:" + about and b.known(s, e) >= max(1, g["level"]))
        most = {"have": room, "level": room, "wonders": lambda: len({w["group"] for w in b.BY.values() if w.get("group") and w["maxByEra"][e - 1]}),
                "skills": lambda: sum(b.known(s, e) for s in free), "stars": lambda: len(content["rules"]["starShares"]) + 2,
                "room": lambda: sum(x["maxByEra"][e - 1] * x["levels"][b.reached(x["id"], e) - 1].get("army", 0) for x in b.BY.values() if b.reached(x["id"], e))}.get(q["stat"])
        if most and q["target"] > most():
            errors.append(f"{id}: {q['target']} of {most()}")
        top = {"level": lambda: b.reached(about, e), "troop": lambda: b.top(b.units[about], e), "tech": lambda: b.known(next(s for s in b.subjects if s["id"] == about), e),
               "commander": lambda: max(sum(lv["era"] <= e + 1 for lv in u["levels"]) for u in b.units.values() if u.get("commander")),
               "general": lambda: max(sum(lv["era"] <= e for lv in u["levels"]) for u in b.units.values() if u.get("general"))}.get(q["stat"])
        if top and not 0 < level <= top():
            errors.append(f"{id}: level {level} of {top()}")
        if q["stat"] == "level" and b.reached(about, e) < 2 or q["stat"] in ("army", "troop") and b.units[about]["era"] > e:
            errors.append(f"{id}: nobody has that in age {e}")
        if q["stat"] in ("attacked", "stars") and b.stops[about]["era"] > e or q["stat"] in ("hunt", "gather") and (lies[about]["era"] > e or lies[about]["name"] != q["of"]):
            errors.append(f"{id}: nobody can do that in age {e}")
        errors += [f"{id}: unknown item {i}" for i in q["items"] if i not in items]
        if not q["reward"] and not q["items"]:
            errors.append(f"{id}: brings nothing")
        if q["says"] and not q["main"]:
            errors.append(f"{id}: nobody tells about side quests")
    if [c["era"] for c in content["chapters"]] != list(range(2, len(content["eras"]) + 1)):
        errors.append("every age from the second on has somebody who speaks")
    errors += [f"age {c['era']}: {c['councilor']} is no councilor, or says nothing" for c in content["chapters"] if c["councilor"] not in known or not c["greets"] or not c["parts"]]
    return errors
