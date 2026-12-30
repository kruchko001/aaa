"""The Encyclopedia: what the app explains about each system, page by page.

Topics and the titles of their pages are those of the research, as far as Astra has such a thing. What the pages say is Astra's own.
No number is written into a text. It stands there as {0}, {1} ... and comes from the rest of the content, so a page stays true in every language
when a number changes. Every window of the app has a button that opens its topic: Encyclopedia.cs names topic and page by their id.

Used by build_content.py.
"""
import re

# Rules that are written in the Java classes and nowhere else in the content. EncyclopediaTest compares them.
MOST_OFF = 85    # Growth.MOST_OFF
LEAST_TRAINING = 5    # VillageRules.LEAST_TRAINING: so much of its time always stays
BENEFITS = 5     # Museum.BENEFITS
FUSE = 3         # Council.FUSE
PLACES = 2       # Manufactory.PLACES
WHOLE = 2        # RulesDef.mostStars: so many stars are not for a share of the town


def topics(c):
    """c is the content so far."""
    out = []

    def topic(id, name, era):
        out.append(dict(id=id, name=name, era=era, pages=[]))

    def page(name, info, *numbers):
        out[-1]["pages"].append(dict(id=re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"), name=name, info=info, numbers=[int(n) for n in numbers]))

    def house(id):
        return next(b for b in c["buildings"] if b["id"] == id)["levels"]

    def ladder(id):
        """How many technologies or skills a school has, and which."""
        return [s for s in c["growth"]["subjects"] if s["school"] == id]

    limits = ("Battle Modifier Limits", "Benefits of the same kind are added up, wherever they come from. But no price, no time and no strength of an enemy ever falls by more than {0}%. Only training can be shortened further, by {1}% at most.", MOST_OFF, 100 - LEAST_TRAINING)

    m = c["museum"]
    topic("museum", "Museum", house("museum")[0]["era"])
    page("Museum Overview", "The Museum shows what your town has found. What is on display in the Main Hall helps you every day, in your town and in battle. What is on display in the World War Hall counts in World Wars instead.")
    page("Mysterious Fragments", "Artifacts are put together from Mysterious Fragments. One artifact takes {0} of them, and {1} at once take {2}. You can also pay in Crowns: as many of them as Fragments.", m["craft"], m["many"], m["manyCost"])
    page("Earning Mysterious Fragments", "Your Museum finds Fragments all the time, until it is full. Collect them before that. Battles you win bring up to {0}, more against a town of a later age and few against one of an earlier age. {1} more cost {2} Crowns.", m["won"][-1], m["fragments"], m["fragmentsCrowns"])
    page("Artifacts", "An artifact belongs to one of the two halls and is of one type. It has {0} benefits, but only as many of them work as it has stars.", BENEFITS)
    page("Exhibits", "An exhibit takes artifacts of its own type. Only what stands in an exhibit or in the Showcase does anything for you.")
    page("Museum Upgrades", "Higher levels of the Museum find more Fragments and open new exhibits. At the levels {0}, {1} and {2} the Showcase gets another place.", *m["showcaseAt"])
    page("Crafting", "The hall, the type, the stars and the benefits are chance. Of 100 artifacts about {0} begin with one star and {1} with two. {2} of 100 are for the World War Hall, once it is open.", *m["starOdds"][:2], m["warOdds"])
    page("Artifact Categories", "Weapons mostly add damage, and Armor adds hitpoints. Jewelry helps you gather and loot, Pottery makes things cheaper and faster. Equipment is for World Wars only.")
    page("Legendary Artifacts", "Nobody can craft a Legendary artifact. Events, seasons and Marco Polo bring them. Their benefits are strong and never change, and they need exhibits of their own.")
    page("World War Hall", "This hall opens as soon as your Alliance Gate stands. On War Day nothing on display here can be changed, so prepare it in time.")
    page("World War Artifacts", "Artifacts of this hall count in your attacks in a World War and at your War Base. In all other battles they do nothing.")
    page("Artifact Strength", "How much a benefit gives depends on its tier. Of 100 benefits of a crafted artifact about {0} are of tier 1, {1} of tier 2 and {2} of tier 3. Tiers 4 and 5 are those of Legendary and Mythical artifacts.", *m["tierOdds"])
    page("Leveling Up Benefits", "Every benefit can be raised to level {0}. Every level adds one percent. This takes Blueprints and whatever the type of the artifact asks for.", len(m["levels"]) + 1)
    page("Re-rolling Benefits", "For {0} Crowns a benefit is replaced by another one, which keeps its level. From then on only this benefit of the artifact can be rerolled, as often as you like. High tiers are more likely than in crafting.", m["rerollCrowns"])
    page("Unlocking Artifacts", "The next star of an artifact takes Museum Resources and time, from {0} h for the second star to {1} h for the fifth. The Museum works on one artifact at a time, and that one is not on display meanwhile.",
         m["unlocks"][0]["seconds"] // 3600, m["unlocks"][BENEFITS - 2]["seconds"] // 3600)
    page("Museum Resources", "Every star takes Supplies. The higher ones also ask for Researchers or Benefactors. All three come from chests, Expeditions, events and Marco Polo. A Museum Resource Chest costs {0} Crowns.", m["chestCrowns"])
    page("Artifact Active Benefits", "The page Active Benefits adds up everything that is on display, for each hall by itself.")
    page(*limits)
    page("Artifact Storage", "Your Museum has room for {0} artifacts. For {1} Crowns you get {2} places more, until there are {3}.", m["room"], m["roomCrowns"], m["roomEach"], m["room"] + m["roomEach"] * m["roomMost"])
    page("Selling Artifacts", "A sold artifact brings Mysterious Fragments and Blueprints: the more stars it has and the higher the levels of its open benefits, the more. Legendary and Mythical artifacts bring Supplies, Researchers and Benefactors instead.")
    page("Hermitage Museum Wonder", "This Wonder gives each hall one more exhibit, for any type but Mythical. It also sends you a Museum Resource Chest every {0} hours.", m["chestHours"])
    page("Mythical Artifacts", "A Mythical artifact is a stronger version of a Legendary one and has {0} benefits. Each of them can be on display only once.", BENEFITS + 1)
    page("Artifact Showcase", "Legendary and Mythical artifacts can also stand in the Showcase. There an artifact gives a single benefit, and you choose which. It gives nothing there while the same artifact stands in an exhibit.")
    page("Museum Loadouts", "Each hall keeps {0} loadouts. Put one together for your attacks and another one for building, and change between them with one tap.", m["loadouts"])

    a = c["alliances"]
    topic("war", "World War", a["era"])
    page("War Overview", "In a World War two alliances fight each other with the same number of members, from {0} to {1} on each side. First comes Planning Day, then War Day. Afterwards everybody who has attacked gets a reward.", a["warSizes"][0], a["warSizes"][-1])
    page("Planning Day", "Arrange your War Base, form coalitions and donate troops for the War Bases of your allies. You can already scout the enemy. As soon as War Day begins, every War Base stays as it is.")
    page("War Coalitions", "In your Embassy other peoples join you for Trade Goods. A coalition fights in one World War, either in your attacks or in your War Base.")
    page("War Day", "Everybody has {0} attacks, and only one on the same War Base. An attack is used up as soon as it begins, so take your time before it.", a["warAttacks"])
    page("Best Attack", "Only the best attack on each War Base counts. It is the one with the most stars. With the same stars it is the one that has destroyed more, and then the quicker one.")
    page("War Scoring", "The stars of all best attacks are added up, {0} at most for each War Base. The alliance with more stars wins. If both have the same, only the bases that were attacked count: whoever has destroyed more of them on average wins, and then whoever was quicker.", len(c["rules"]["starShares"]) + WHOLE)
    page("War Results", "You keep what an attack carries off. After the war every base where you won a star brings a war bonus: the stronger the base, the more. A draw brings {0}% of it and a defeat {1}%, with {2}, {3} or {4} Rubies for a win, a draw or a defeat. Collect it at your Command Post.", a["warShares"]["draw"], a["warShares"]["loss"], *(a["warRubies"][k] for k in ("win", "draw", "loss")))
    page("Alliance XP", "A win brings your alliance {0} Alliance XP. The first stars on every War Base bring some too, the higher its age, the more. There is a bonus from {1}% of all stars on, and another one from {2}%.", a["xpWin"], *(s[0] for s in a["xpShares"]))
    page("Alliance Levels", "Alliance XP raise the level of your alliance, up to level {0}. Every level has a perk that helps all members.", len(a["levels"]))
    page("War Chests", "Win stars with one attack, and you get a Cadet's Chest. Win stars with every attack, and it is a Combatant's Chest. Whoever makes every attack in a war that is won gets a Conqueror's Chest.")

    e = c["events"]
    one = e["list"][0]
    topic("events", "Events", e["era"])
    page("Events", "Events come and go, and each is announced {0} hours before it begins. Only battles against other players count. In World Wars and Strikes it is the stars.", e["countdownHours"])
    page("Stages", "The goals of an event are grouped in stages. Some stages open later than others. A stage in which you have reached every goal has a reward of its own.")
    page("Goals", "Goals count what you do in battle, for example stars or destroyed buildings. Every goal you reach brings Reward Points and Leaderboard Points.")
    page("Reward Points", "They open the rewards of the Reward Track, one for every {0} points. Claim them with a tap, at the latest {1} hours after the event has ended.", one["track"][0]["points"], e["claimHours"])
    page("Leaderboard Points", "They decide your place on the leaderboards. If two have the same number, the one who had it first is ahead.")
    page("Global Leaderboard", "Here everybody competes with everybody. The best {0} get a reward when the event is over.", one["places"][-1]["place"])
    page("Group Leaderboard", "Here you compete with a group of up to {0} players whose ages are close to yours. The best {1} get a reward when the event is over.", e["groupSize"], one["group"][-1]["place"])
    page("Alliance Locking", "In an event for alliances all members work on the same goals. What you do counts for the alliance with which you began, even if you leave it.")
    page("Event Pass", "The Event Pass costs {0} Crowns and is good for one event. It opens the second row of the Reward Track, also for points you already have.", one["passCrowns"])
    page("Event Pass Rewards", "The second row brings more than the free one: Crowns, Trade Goods, Blessings and Troop Tactics. At its end waits a Legendary artifact for the World War Hall.")
    page("Event Pass Base Bonuses", "With the Event Pass your town produces {0}% more food, gold and oil until the event ends.", next(i for i in c["items"] if i["id"] == e["passItem"])["gives"][0]["amount"])
    page("Supply Drops", "While an event runs, a Supply Drop comes down in your town every {0} hours. No more than {1} lie there at once, and those that you have not opened vanish with the event.", one["drops"]["hours"], one["drops"]["most"])
    page("Event Buildings", "Every Reward Track has a building for your town. Put it up from your Inventory. It works for {0} days and then goes by itself.", e["buildings"][0]["days"])

    l = c["laws"]
    topic("laws", "Alliance Laws", house("parliament")[0]["era"])
    page("Alliance Laws Overview", "Your alliance can pass {0} laws that help all its members. Each of them has {1} levels.", len(l["laws"]), l["most"])
    page("Parliament", "Without a Parliament of your own you can neither contribute to laws nor have anything from them. The higher its level, the more often a contribution counts several times.")
    page("Laws", "Every level of a law asks for at least as many Research Points as the one before. A law opens when those before it have reached level {0}.", l["nextAt"])
    page("Researching Laws", "Each law is paid in food, gold or oil. With every contribution of a day the price rises. After {0} of them you can only go on with Crowns, {1} times at most. At midnight UTC everything begins anew.", len(l["shares"]), len(l["crowns"]))
    page("Research Points", "Every contribution becomes Research Points for the law you choose. They belong to your alliance and stay with it, even if you leave.")
    page("Contribution Multipliers", "With some luck a contribution counts {0}, {1}, {2} or even {3} times.", *l["times"][1:])

    tech, books = ladder("library"), [f for f in c["growth"]["fields"] if f["school"] == "library"]
    skills, masters = ladder("university"), [f for f in c["growth"]["fields"] if f["school"] == "university"]
    paid = {s["field"] for s in skills if s.get("pays") == "sapphires"}
    topic("library", "Library and University", house("library")[0]["era"])
    page("Overview", "In the Library you research technologies. There are {0} of them, most with several levels. What you have learned stays with you, whatever happens to your town.", len(tech))
    page("Books", "The Library has {0} books. Each is about one part of the game, such as your economy, your troops or your defenses. Most technologies ask for others first, or for a higher age.", len(books))
    page("Research Slots", "The Library researches one technology at a time, and the University teaches one skill. For {0} Crowns a house gets a second place, for good. The Blacksmith has one for a second upgrade.", c["haste"]["desk"])
    page("Capstones", "Some books end with a capstone, a last technology for which all others of the book have to be complete.")
    page("University", "Here {0} leaders of history teach {1} skills. Citizens help with a lesson and are busy until it is over.", len(masters) - len(paid), sum(s.get("pays") != "sapphires" for s in skills))
    page("Strike Study", "The skills of the Strike Study are paid in Sapphires and need no Citizens. They have many small levels, and every level takes its time.")

    s = c["season"]
    topic("season", "Seasonal Leaderboard", s["era"])
    page("Seasonal Leaderboards", "A season lasts {0} days. All players compete on one leaderboard, all alliances on another.", s["days"])
    page("Active Phase", "During the Active Phase every battle against another player changes your Triumph. It ends {0} days before the season does.", s["claimDays"])
    page("Triumph", "Triumph decides your place. Everybody begins a season without any, and nobody can have less than none.")
    page("Triumph Earned in Battle", "The more stars you win, the more Triumph you get. An opponent of a higher age brings more, one of a lower age less. If you hold out in defense without losing a star, that brings Triumph too. In a World War you win {0}% more. An attack without a star costs {1} Triumph.", s["warPercent"], s["attackLost"][0])
    page("Alliance Triumph", "The Triumph you win counts for your alliance as well, if you began the season with it. What you lose is not taken from it. An alliance needs {0} members for a rank.", s["members"])
    page("Ranking", "There are {0} ranks for players, and place {1} is enough for the lowest. Alliances have {2} ranks, and there it takes place {3}. If two have the same Triumph, the one who had it first is ahead.",
         len(s["ranks"]), s["ranks"][0]["place"], len(s["allianceRanks"]), s["allianceRanks"][0]["place"])
    page("Active Buffs", "A rank gives its buffs for as long as you hold it, together with those of all ranks below it. The rank of your alliance has buffs too.")
    page("Reward Phase", "In the last {0} days of a season nobody wins or loses Triumph any more. Claim your rewards in this time. After that the next season begins.", s["claimDays"])
    page("Final Rewards", "One reward is for your own rank, another one for the rank of your alliance. The best {0} players also get a Mythical artifact.", next(r["place"] for r in s["ranks"] if any(i.startswith("mythical") for i in r["brings"]["items"])))

    k = c["council"]
    chamber = house("councilchambers")
    topic("council", "Council Chambers", chamber[0]["era"])
    page("Council Chambers", "Here great people of history advise your town. Only councilors with a seat in one of the two chambers do anything for you.")
    page("Councilors", "There are {0} councilors to meet. Each of them has a duty and benefits of their own.", sum(f["house"] == "councilchambers" for f in c["growth"]["finds"]))
    page("Councilor Quality", "Councilors are Common, Uncommon, Rare, Epic or Legendary. The better they are, the more of their benefits they have, and the stronger these are.")
    page("Councilor Benefits", "Every councilor has benefits for the Primary Chamber and others for the War Chamber. Where they sit decides which ones count.")
    page("Councilor Storage", "New Council Chambers have room for {0} councilors without a seat, and every level adds {1}.", chamber[0]["spare"], chamber[1]["spare"] - chamber[0]["spare"])
    page("Council Seats", "Each chamber has {0} seats at first and {1} at the end. The same person can sit in a chamber only once.", chamber[0]["seats"], chamber[-1]["seats"])
    page("Chambers", "The Primary Chamber helps you every day. The War Chamber counts in World Wars only, and on War Day nobody can change it.")
    page("Recruitment", "{0} councilors a day come for nothing. For {1} Crowns somebody comes who is at least Uncommon, for {2} Crowns somebody who is at least Rare. For ten times as much there are {3} of them.", k["recruits"][0]["perDay"], k["recruits"][1]["crowns"], k["recruits"][2]["crowns"], k["recruits"][1]["many"])
    page("Fusion", "Fuse {0} councilors of the same quality, and a new one comes instead. They are of the same quality or of the next one.", FUSE)
    page("Fusion Odds", "The next quality comes in {0} of 100 cases if you fuse Common councilors, in {1} with Uncommon, {2} with Rare and {3} with Epic ones.", *k["better"][:4])
    page("Fusion Free Claim", "After {0} fusions of one quality you can claim a councilor of the next one for nothing.", k["giftAfter"])
    page("Councilor Reroll", "Councilors who are at least Epic can be exchanged for {0} hours after they came. Somebody else of the same quality takes their place. The first time costs {1} Crowns, every other time more. The last time costs {2}, and you choose one of {3}.", k["exchangeHours"], k["exchangeCrowns"][0], k["exchangeCrowns"][-1], k["exchangeOffers"])
    page("Roster: Active Benefits", "The list of Active Benefits adds up what everybody in the chamber gives, the Committees included.")
    page(*limits)
    page("Duties", "Every councilor has one of {0} duties, for example Scholar, Warrior or Diplomat. Duties matter for Committees.", len(k["duties"]))
    page("Committees", "A Committee forms by itself when the right people sit in the same chamber. There are {0} of them.", len(k["committees"]))
    page("Committee Requirements", "A Committee needs its head and councilors with the duties it asks for. Their quality does not matter. One councilor can belong to several Committees, but takes care of only one duty in each.")
    page("Head Councilors", "Every Committee is led by one certain person. As long as they do not sit in the chamber, it does nothing.")
    page("Duty Bonuses", "Every duty of a Committee that somebody takes care of adds a bonus.")
    page("Capstone Bonuses", "When all duties of a Committee are taken care of, a capstone bonus comes on top.")
    page("Capstone Power", "The capstone bonus grows with the lowest quality in the Committee. It pays to replace the weakest councilor first.")
    page("Councilor Collection", "The Collection keeps everybody who has ever come to you, even if you have fused or dismissed them since.")
    page("Collection Councilor Rewards", "When a councilor comes to you for the first time you get Crowns: {0} for a Common one, up to {1} for a Legendary one.", k["welcome"][0], k["welcome"][-1])
    page("Collection Milestones", "The more councilors have ever come to you, the more rewards you can claim. Everybody counts, even those you know already. There are {0} rewards, the last one for {1} councilors.", len(k["milestones"]), k["milestones"][-1]["count"])

    d = c["drones"]
    sides = [[x for x in d["directives"] if x["side"] == side] for side in ("attack", "defence")]
    topic("drones", "Drone Command", house("dronefactory")[0]["era"])
    page("Drone Command", "The Drone Factory gives you drones: one for your attacks, one over your town and one over your War Base.")
    page("Drones", "A drone does not shoot. It carries out {0} Directives in turn, for as long as it is in the air.", d["carries"])
    page("Offensive Drones", "Tap the drone in battle and then a place, and it flies there. After {0} seconds you can send it somewhere else, and after {1} with a better Drone Factory. A GCI Radar brings it down if it comes too close.", d["pauses"][0], min(d["pauses"]))
    page("Defensive Drones", "Over your town the drone flies to and fro by itself. When the Drone Factory is destroyed, it falls.")
    page("Area of Operation", "Directives work in a circle around the drone. The circle grows with every level of the Drone Factory.")
    page("Directives", "There are {0} Directives for attacks and {1} for defense. {2} of them you know as soon as the Drone Factory stands. The others, and higher levels, are researched there, except for Charged Directives.", len(sides[0]), len(sides[1]), sum(x["first"] for x in d["directives"]))
    charged = [x for x in d["directives"] if x["charged"]]
    page("Charged Directives", "{0} Directives cannot be researched. They come in chests. Once you have learned Tesla's Innovations, one such chest waits at the Drone Factory every {1} days. Each battle in which the drone flies takes one charge, and with the last one the Directive is gone. Only Offensive Drones can use them.",
         len(charged), next(x for x in c["buildings"] if x["id"] == "dronefactory")["giftSeconds"] // 86400)
    page("Charged Directive Rarities", "Charged Directives are Uncommon, Rare or Legendary. A rarer one does all that the others do and something more, and some have more charges.")
    page("War Defensive Drones", "The drone over your War Base has Directives of its own. If you choose none, it uses those of your town.")

    w = c["manufactory"]
    works = house("manufactory")
    rare = next(x for x in w["materials"] if x["rare"])
    topic("manufactory", "Manufactory", works[0]["era"])
    page("Manufactory", "Here Materials become Components, and both together become Munitions. They make your troops and your defensive buildings stronger.")
    page("Materials", "Every production slot makes one Material, {0} at a time, until it holds {1}. The Manufactory has {2} slots at first and {3} at its last level.", w["batch"], w["holds"], w["production"][0], w["production"][-1])
    page("Looting Materials", "Destroy a Manufactory in an attack and win at least {0} stars, and you take Materials from its slots. Its owner loses {1}% of what has not been collected. Platinum is safe.", w["lootStars"], w["lootLost"])
    page("Platinum", "Platinum takes longer than any other Material: {0} minutes for {1} pieces. Munitions and some upgrades need it.", rare["minutes"], w["batch"])
    page("Components", "Components are assembled from Materials, {0} at a time. One order can be about up to {1} of these batches.", w["batch"], w["orderMost"])
    page("Assembly Queue", "The higher its level, the more orders the Manufactory assembles at the same time, {0} at most. If you cancel an order, everything you paid comes back.", w["assembly"][-1])
    page("Munitions", "There are {0} kinds of Munitions with {1} levels each. Every level adds something, such as damage, hitpoints or protection.", len(w["munitions"]), len(w["munitions"][0]["recipes"]))
    page("Munition Slots", "Troops and defensive buildings have {0} Munition Slots. The second one opens at a higher level of theirs. Some Munitions fit only from a certain level on.", PLACES)
    page("Upgrading Munitions", "Every level takes Materials and Components. A Manufactory that knows a Munition can raise it to level {0}.", len(w["munitions"][0]["recipes"]))
    page("Schematics", "The Schematics show every kind of Munition, whom it fits, and what it takes.")
    page("Tracking Schematics", "Track what you want to manufacture next. Its Materials and Components are then marked wherever you choose what to produce and to assemble.")
    page("Salvaging Munitions", "A Munition you no longer need can be salvaged. {0}% of what went into it comes back.", w["salvage"])
    page("Outfitting", "A Munition fits only certain troops or buildings. It works for all of the kind to which you assign it, but only for one kind at a time.")

    t = a["tournament"]
    topic("glory", "Tournament of Glory", a["era"])
    page("Tournament of Glory", "Alliances climb through {0} divisions with {1} stars each. Their Glory decides where they stand.", len(a["divisions"]), t["stars"])
    page("Earning and Losing Glory", "Only World Wars change your Glory. Every win brings {0} Glory, and more on top: the more members fight and the more advanced they are, the more is at stake, for a defeat as well. A draw changes nothing. Against an alliance with more Glory a win is worth more and a defeat costs less.", t["always"])
    page("Your First Win", "An alliance enters the tournament with its first win in a World War. The first division begins at {0} Glory, the last one at {1}.", a["divisions"][0]["stars"][0], a["divisions"][-1]["stars"][0])
    page("Win Streaks", "From win number {0} in a row on, every win brings double Glory, but for the {1} that every win brings. A draw, a defeat or the end of a gauntlet ends the streak.", t["streak"], t["always"])
    page("Gauntlets", "A gauntlet lasts {0} seasons. Then the next one begins, and the rewards for stars can be won again.", t["gauntlet"])
    page("Star Rewards", "For every star that your alliance reaches in a gauntlet each member can claim a reward.")
    page("Division Rewards", "The higher the division, the better the reward for each of its stars.")
    page("Glory Decay", "If an alliance does not begin a World War for {0} days, its Glory falls close to where its division begins. The leaders are warned three days before.", t["idleDays"])
    page("Demotions", "At the end of a gauntlet five stars fall to three and four to two. With fewer stars, or in the last division, your Glory falls to {0} above the beginning of the division. An alliance without a new star goes down a division, and one that has fought no World War at all begins again at {1} Glory.", t["above"], a["divisions"][0]["stars"][0] - 1)

    r = c["rules"]
    n = r["detachments"]
    topic("detachments", "Detachments", n["era"])
    page("Detachments", "A Detachment is a group of troops that comes onto the field with one tap. A loadout has {0} of them, and you can keep {1} loadouts.", n["each"], n["sets"])
    page("Detachment Editor", "Here you decide which troops go together and which Commander or General leads them. The loadout you have chosen comes along in all your attacks.")
    page("Troop Capacity", "A Detachment takes up to {0} kinds of ground troops. Together they may use {1}% of your Troop Space. Planes are deployed one by one beside it.", n["kinds"], n["percent"])
    page("Editor Tips", "Put troops together that walk at the same speed, with strong ones in front and long ranges behind. Keep a few in no Detachment: they can be deployed one by one wherever something is missing.")
    page("Deployment Restrictions", "Troops can only be deployed on open ground, at some distance from the next building.")
    page("Rallying Detachments", "Tap the rally sign and then a building or a place. All your troops go there first, {0}% faster than usual. After {1} seconds you can call them again. Once a Detachment is on the field, its card calls only its own troops, whenever they are ready for it.", r["rallySpeed"], r["rallySeconds"])

    g = c["growth"]
    topic("commanders", "Commanders", min(u["era"] for u in c["units"] if u["id"] in {x["unit"] for x in g["commanders"]}))
    page("Commanders", "Every Commander you have comes along in every attack, in front of one of your Detachments or alone, and all of them defend your town. They come with the levels of your Castle and are trained there, and they need no rest after a battle.")
    page("Levels of Commanders", "The level of your Castle decides how far a Commander can rise, up to level {0}. Each level brings more hitpoints and damage.", max(len(u["levels"]) for u in c["units"] if u["id"] in {x["unit"] for x in g["commanders"]}))
    page("Passive Benefits", "Every {0} levels a Commander learns something more. Some of it helps only them, most of it the whole Detachment.", g["commanders"][0]["gives"][0]["level"])

    q = c["daily"]["strikes"]
    topic("strikes", "Strikes", q["era"])
    page("Strikes", "In a Strike you attack a copy of another player's town. Its owner loses nothing and may even be playing.")
    page("Strike Rules", "You have {0} Strikes a day and can get {1} more for Crowns. A Strike is used up as soon as the battle begins. Your Peace Treaty stays in force, and no Medals are won or lost.", q["most"], len(q["more"]))
    page("Strike Attacks", "You have {0} minutes to look at the town. You need an army, but whatever falls is there again afterwards. Every town holds the same loot, and it grows with your age.", q["seconds"] // 60)
    page("Strike Chest", "Stars from Strikes fill the Strike Chest. It opens with {0} stars, and you can carry up to {1}.", q["chestStars"], q["starsMost"])
    page("Sapphires", "Every Strike brings Sapphires. The more you destroy and the sooner, the more you get. The amount grows with your age. You can keep {0} of them.", q["sapphireMost"])
    page("Spending Sapphires", "The Strike Study of the University teaches skills for Sapphires. Those skills need no Citizens.")
    page("Strike Defense", "Others attack copies of your town too. You lose nothing, and it does not matter whether you are playing.")
    page("Perfect Strike Defense Crowns", "If somebody wins no star in a Strike against your town, you get {0} Crowns, once a day at most.", q["perfect"])
    return out


def validate(c):
    errors, seen = [], set()
    for t in c["encyclopedia"]:
        if t["id"] in seen:
            errors.append(f"encyclopedia: {t['id']} twice")
        seen.add(t["id"])
        ids = [p["id"] for p in t["pages"]]
        if not ids or len(ids) != len(set(ids)):
            errors.append(f"encyclopedia: {t['id']} has no pages, or one of them twice")
        for p in t["pages"]:
            gaps = sorted({int(n) for n in re.findall(r"\{(\d+)\}", p["info"])})
            if gaps != list(range(len(p["numbers"]))) or min(p["numbers"], default=1) < 1:
                errors.append(f"encyclopedia: {t['id']}, {p['name']}: {gaps} for {p['numbers']}")
            if len(p["info"]) > 300:
                errors.append(f"encyclopedia: {t['id']}, {p['name']} is too long")
    return errors
