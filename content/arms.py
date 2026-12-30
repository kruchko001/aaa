"""War tactics, troop tactics, the armies of mercenaries, and the directives of the drone. How strong they are, how wide, how long, what they cost and what their levels
ask for are the numbers of the research (content/figures.json). A tactic and a directive have levels of their own: they are lessons of the War Academy and of the Drone
Factory, and the first level of most is there with the house.
"""
import math

import people
import research

F, D = research.FIGURES["tactics"], research.FIGURES["drones"]
I, DIRECTIVES, SUBJECTS = [], [], []
STEP = 130  # milliseconds, as in build_content


def lessons(id, name, school, known, rows, ladder):
    """What is learned after the first level, if that one is there with the house (known 1), or from the first on."""
    steps = [dict(house=row["house"], era=research.era_of(school, row["house"]), cost={k: v for k, v in row["cost"].items() if v}, seconds=row["seconds"], xp=row["xp"]) for row in rows[known:]]
    SUBJECTS.append(dict(id=id, name=name, school=school, field="", era=research.era_of(school, max(1, rows[0]["house"])), most=len(steps), ladder=ladder(steps), pays="", any=False, last=False,
                         roots={}, citizens=0, x=0, y=0, gives=[]))


def of(level, kind):
    return next(e for e in level["effects"] if e["type"] == kind)


def tactic(id, known, kind, info, ladder, name="", amounts=None, facility="waracademy", **more):
    t = F["tactics"][known]
    levels = t["levels"]
    name = name or t["name"]
    I.append(dict(dict(id=id, name=name, era=levels[0]["unlockAge"], eras=[lv["unlockAge"] for lv in levels], kind=kind, radius=round(t["radiusTiles"] * 1000), amounts=[amounts(lv) for lv in levels],
                       pulses=1, everyMs=100, trainSeconds=levels[0]["brewSeconds"], facility=facility, space=t["space"], costs=[lv["brew"] for lv in levels] if levels[0]["brew"] else [],
                       info=info), **{k: [v(lv) for lv in levels] if callable(v) else v for k, v in more.items()}))
    if facility == "waracademy":
        house = lambda lv, n: 0 if n == 0 else next(i for i, row in enumerate(F["warAcademy"][1:], 1) if row["unlockAge"] >= lv["unlockAge"] or i == len(F["warAcademy"]) - 1)
        opens = next(i for i, row in enumerate(OPENS, 1) if known in row)
        rows = [dict(house=max(opens, house(lv, n)), cost=lv["upgrade"], seconds=lv["upgradeSeconds"], xp=lv["xp"]) for n, lv in enumerate(levels)]
        lessons(id, name, facility, 1, rows, ladder)
        I[-1]["house"] = opens


# which level of the War Academy opens which of them, as the research calls them
OPENS = [("firstaid", "barrage"), ("sabotage",), ("protect",), ("demolition",), ("betrayal",), ("decoy",), ("assaultrally",)]


def tactics(ladder):
    percent = lambda x: round(x * 100)
    marker, damage = lambda lv: of(lv, "spell_marker"), lambda lv: round(of(lv, "damage")["amount"])
    tactic("firstaid", "firstaid", "mend", "Heals everyone inside, second by second: so many percent of all they can have.", ladder, amounts=lambda lv: round(marker(lv)["amount"] * 10), everyMs=8 * STEP,
           times=lambda lv: math.ceil(marker(lv)["duration"] * 1000 / STEP) // 8)  # both are rounded up to whole steps, so the last one does not fit any more
    resisted = percent(of(F["tactics"]["barrage"]["levels"][0], "damage")["damageMultiplier"])
    tactic("barrage", "barrage", "damage", "Strikes all structures in the circle. The Town Center and the stores hardly feel it.", ladder, amounts=damage, resisted=resisted, stings=5, stingMs=1000)
    tactic("sabotage", "sabotage", "lock", "Everything in the circle stands still for some seconds: no shot, and nobody comes out.", ladder, amounts=lambda lv: round(of(lv, "lockdown")["amount"] * 1000))
    tactic("protect", "protect", "shelter", "For some seconds little of what strikes your troops in the circle gets through.", ladder, amounts=lambda lv: percent(of(lv, "protection")["damageBonus"]),
           lasts=lambda lv: round(of(lv, "protection")["amount"] * 1000))
    tactic("demolition", "demolition", "damage", "One charge, and one very deep hole. The Town Center and the stores hardly feel it.", ladder, amounts=damage, resisted=resisted, laterMs=2000)
    tactic("betrayal", "betrayal", "betray", "Two defenders in the circle change sides for good. Generals do not.", ladder, amounts=lambda lv: round(of(lv, "convert")["amount"]),
           others=lambda lv: percent(of(lv, "convert")["damageBonus"]), paces=lambda lv: percent(of(lv, "convert")["attackSpeedBonus"]))
    # with every group comes one more who can take a lot; the research has no numbers for that one, so it is like the others
    tactic("decoy", "decoy", "troops", "Decoy Soldiers draw the fire that was meant for others, for a quarter of a minute.", ladder, unit="decoysoldier",
           amounts=lambda lv: marker(lv)["amount"] + marker(lv)["decoyTankAmount"], lasts=lambda lv: round(marker(lv)["duration"] * 1000), unitLevels=lambda lv: lv["level"], draws=7000)
    boost = lambda word: lambda lv: percent(next(e["speedBonus"] for e in lv["effects"] if e.get("targetType") == word) - 1)
    tactic("assaultrally", "assaultrally", "rush", "Your troops in the circle run, and strike harder, for a few seconds. What rides, drives or flies gains less speed.", ladder,
           amounts=boost("rally_speed_high"), lows=boost("rally_speed_low"), others=lambda lv: percent(of(lv, "empower")["damageBonus"] - 1), lasts=lambda lv: round(of(lv, "empower")["amount"] * 1000))
    # nobody pays for this one: whoever has a missile in the Silo has it in every battle, but not in the first ten seconds
    launch = lambda lv: of(lv, "missile_launch")
    tactic("missile", "missile", "damage", "Your Missile Silo sends a rocket. It is ready again for the next battle.", ladder, name="Missile Launch", facility="missilesilo",
           amounts=lambda lv: launch(lv)["amount"], others=lambda lv: launch(lv)["falloffAmount"], wide=round(launch(F["tactics"]["missile"]["levels"][0])["falloffRadius"] * 1000), waitMs=10000)
    troop_tactics()
    mercenaries()
    powers()
    arts()


def many(name):
    """More than one: infantry and cavalry are many already."""
    if name.endswith(" of Fortune"):
        return name.replace(" of", "s of")
    if name.endswith("man"):
        return name[:-3] + "men"
    return name if name.endswith(("Infantry", "Cavalry", "Siege", "BRDM-1", "Kub", "Pinaka", "Gamagba", "Gagamba")) else name + "s"


# id, name, unit. The research has some of these armies in several kinds, one for each place where they can be had: the one with a number for each age from the
# Classical on is taken, if there is one (its name follows). Those without have one number and one level for all ages. It has none of planes: these are Astra's own
ARMIES = [("t-phalanx", "Phalanx Army", "soldier", ""), ("t-bowman", "Archer Army", "archer", ""), ("t-raider", "Horse Raider Army", "rangedcav", ""), ("t-cataphract", "Horsemen Army", "cavalry", ""),
          ("t-ballista", "Ballista Army", "rangedsiege", ""), ("t-greekfire", "Greek Fire Thrower Army", "greekfirethrower", "event_atomic_greek_fire_thrower"),
          ("t-mortar", "Mortar Army", "lightsiege", "event_mortar"), ("t-sepoy", "Sepoy Army", "sepoy", "event_atomic_sepoy"), ("t-gatling", "Machine Gun Army", "machinegun", "event_machinegun"),
          ("t-heavytank", "Heavy Tank Army", "heavytank", "event_heavytank"), ("t-bazooka", "Bazooka Army", "bazooka", "event_bazooka"),
          ("t-armoredcar", "Armored Car Mk3 Army", "armoredcar", "event_atomic_armoredcar"), ("t-fighter", "Fighter Mk1 Army", "fighter", 3), ("t-bomber", "Bomber Mk1 Army", "bomber", 2),
          ("t-helicopter", "Attack Helicopter Army", "attackheli", "event_platformexclusives_android_attack_heli"), ("t-mrl", "MRL Mk1 Army", "mrl", "event_mrl")]


F["troopTactics"]["t-minuteman"] = [dict(troop="minuteman", troopLevel=n, count=count) for n, count in enumerate(research.MORE["minutemen"], 1)]
ARMIES.append(("t-minuteman", "Minuteman Army", "minuteman", "minuteman"))


def troop_tactics():
    """Nobody can train them: they come with expeditions, events and Marco Polo, and wait in the Stronghold."""
    for id, name, unit, source in ARMIES:
        rows = [r for r in F["troopTactics"][id] if r["troop"] == source] if isinstance(source, str) and source else F["troopTactics"][id][:1]
        counts = [int(r["count"]) for r in rows] or [source]
        more = dict(eras=list(range(5, 5 + len(counts)))) if len(counts) > 1 else dict(unitLevels=[int(rows[0]["troopLevel"])]) if rows else {}
        who = many(people.BY[unit]["name"])
        info = f"Puts {counts[0]} to {max(counts)} {who} on the field, wherever you call them: the later your age, the more." if len(set(counts)) > 1 else \
            f"Puts {counts[0]} {who if counts[0] > 1 else people.BY[unit]['name']} on the field, wherever you call them."
        I.append(dict(id=id, name=name, era=1, kind="troops", unit=unit, radius=2000, amounts=counts, pulses=1, everyMs=100, trainSeconds=0, facility="stronghold", space=1, costs=[], info=info, donated=True, **more))


def powers():
    """What a wonder lends to every battle, once. The research says who comes with the Terra Cotta Army and how many, but not how strong they are: here they are as good as
    others in the age of the town."""
    does, army = {id: es[0] for id, es in research.MORE["powers"].items()}, research.MORE["wonders"]["terracottaarmy"]
    power = lambda house, id, name, info, **more: I.append(dict(dict(id=id, name=name, era=1, radius=0, pulses=1, everyMs=100, trainSeconds=0, facility=house, space=0, costs=[], info=info, amounts=[0]), **more))
    e = does["colosseum"]
    power("colosseum", "w-gladiator", "Strength of the Gladiator", "Your troops in the circle strike twice as hard and faster, for ten seconds.", kind="rush", radius=round(float(e["radius"]) * 1000),
          others=[round(float(e["damageBonus"]) * 100) - 100], rates=[round(float(e["attackSpeedBonus"]) * 100)], lasts=[round(float(e["amount"]) * 1000)])
    power("terracottaarmy", "w-terracotta", "Terra Cotta Army", "Ten of them with swords and ten with bows, wherever you call them.", kind="troops", unit="soldier", radius=2000,
          amounts=[army["terra_cotta_soldier"]], also="archer", alsoCount=army["terra_cotta_archer"])
    power("brandenburggate", "w-blitzkrieg", "Blitzkrieg", "For twelve seconds nobody comes out of the buildings in the circle.", kind="bar", radius=10000, amounts=[round(float(does["brandenburggate"]["amount"]) * 1000)])
    power("spaceshuttle", "w-satellites", "Satellites", "Finds the traps in the circle, and they do not go off any more.", kind="disarm", radius=round(float(does["spaceshuttle"]["radius"]) * 1000))


def arts():
    """What a General can do himself in a battle once his owner has learned how, and what the second skill makes of it. Nobody pays for it. It has a level for each of the troops he calls."""
    texts = [("artofwar", "A tank joins Sun Tzu, and for 15 seconds everybody close to him strikes faster."), ("artofwar:again", "Two tanks join Sun Tzu, and for 15 seconds everybody close to him strikes much faster.")]
    does = research.MORE["arts"]["suntzu"]
    for n, (way, (learned, info)) in enumerate(zip(does["ways"], texts, strict=True), 1):
        reach = [r * 1000 for r in way["radius"]]
        I.append(dict(id=f"art-suntzu-{n}", name="The Art of War", era=people.BY["suntzu"]["era"], kind="rush", radius=reach[0], radii=reach if len(set(reach)) > 1 else [], amounts=[0], rates=[way["rate"]],
                      lasts=[way["lasts"] * 1000], also="suntzutank", alsoCount=way["count"], general="suntzu", learned=learned, aloneMs=round(does["alone"] * 1000), againMs=does["again"] * 1000 if n > 1 else 0,
                      pulses=1, everyMs=100, trainSeconds=0, facility="castle", space=0, costs=[], info=info))


def mercenaries():
    """Hired in the Mercenary Camp for trade goods; each level of the Camp knows the armies of its age and of the one before, the last ones only their own."""
    top = len(research.TABLES["buildings"]["mercenarycamp"]["levels"])
    for id, name, unit, level, n, price, first, last in people.HIRED:
        era = research.era_of("mercenarycamp", first)
        who = next(u["name"] for u in people.U if u["id"] == unit)
        info = f"{n} {many(who)} fight for you once, wherever you call them." if n > 1 else f"{who[0] in 'AEIOU' and 'An' or 'A'} {who} fights for you once, wherever you call it."
        # an army takes the room of six, however many it has
        I.append(dict(id=id, name=name + " Army", era=era, house=first, houseTo=last if last < top else 0, kind="troops", unit=unit, unitLevels=[level], radius=1500, amounts=[n], pulses=1, everyMs=100, trainSeconds=0,
                      facility="mercenarycamp", space=research.FIGURES["trade"]["mercenaryCamp"]["armyBlockSize"], costs=[price], info=info))


# ---------------------------------------------------------------- the drone
def directive(ladder, id, name, side, on, info, only="", **does):
    """on: own or foe (troops), houses (of defenders), traps, buildings, or one type of building. only: some of the troops. info and every value: one for all three
    levels, or a list with one for each. In percent, but mends in thousandths; hide, cap and tiles in thousandths of a tile."""
    known = D["directives"]["d-" + id]
    said = lambda what, value: f"{abs(value) / 1000:g}" if what in ("hide", "cap", "turnMs", "leastMs", "everyMs", "tiles") else abs(value)
    rows = []
    for k, lv in enumerate(known["levels"]):
        at = lambda value: value[k] if isinstance(value, list) else value(lv["effects"]) if callable(value) else value
        row = {what: at(value) for what, value in does.items() if at(value)}
        text = at(info).format(lasts=lv["seconds"], **{what: said(what, value) for what, value in row.items() if value is not True})
        rows.append(dict(info=text.replace(" 1 tiles", " 1 tile").replace(" 1 seconds", " 1 second"), lastsMs=lv["seconds"] * 1000, **row, **(dict(charges=lv["charges"]) if lv["charges"] else {})))
    first = 1 if known["included"] else 0
    charged = bool(rows[0].get("charges"))  # never learned: they come in chests, one for each of three rarities, and every battle in which they fly takes one charge
    DIRECTIVES.append(dict(id="d-" + id, name=name, side=side, on=on, only=only, first=first, charged=charged, levels=rows))
    if charged:
        return
    costs = [dict(house=lv["factoryLevel"], cost=dict(oil=lv["oil"]), seconds=lv["researchSeconds"], xp=0) for lv in known["levels"]]
    lessons("d-" + id, name, "dronefactory", first, costs, ladder)


RARITIES = ("Uncommon", "Rare", "Legendary")


def charges():
    """What lies in the Archive of a directive that is not learned."""
    return [dict(id=f"{d['id']}-{k}", name=f"{d['name']} ({RARITIES[k - 1]})", works=0, info=lv["info"], gives=[], directive=d["id"], rarity=k)
            for d in DIRECTIVES if d["charged"] for k, lv in enumerate(d["levels"], 1)]


def charge(rarity):
    """What a chest for this rarity can hold: one directive with all of its charges."""
    return [{f"{d['id']}-{rarity}".replace("-", "_"): d["levels"][rarity - 1]["charges"]} for d in DIRECTIVES if d["charged"]]


def drones(ladder):
    get = lambda what, times=1: lambda e: round(e.get(what, 0) * times)
    one = lambda *args, **does: directive(ladder, *args, **does)
    damage, rate, speed = get("damagePercent"), get("attackSpeedPercent"), get("movementSpeedPercent")
    one("amplification", "Amplification", "attack", "own", "Whatever heals your troops heals them {heal}% more below it.", heal=get("healingPercent"))
    one("inspiration", "Inspiration", "attack", "own", "Troops from the Factory deal {damage}% more damage below it and are {speed}% faster.", only="factory", damage=damage, speed=speed)
    one("agility", "Agility", "attack", "own", "Your troops strike {rate}% more often below it and are {speed}% faster.", rate=rate, speed=speed)
    one("demoralize", "Demoralize", "attack", "houses", "Defenders who come out of a building below it lack {weaken}% of their hitpoints.", weaken=get("healthPercentDamage"))
    one("allterrain", "All-Terrain Navigation", "attack", "own", "Nothing slows your troops below it. Lasts {lasts} seconds.", steady=True)
    one("mobilecover", "Mobile Cover", "attack", "own", "Nobody takes aim at your troops below it from farther away than {hide} tiles, and nothing slows them.", hide=get("maxRangeCap", 1000), steady=True)
    riders = "Defending Heavy Cavalry and Heavy Tanks deal {damage}% less damage below it"
    one("cripple", "Cripple", "attack", "foe", [riders + ".", riders + " and strike {rate}% less often.", riders + ", strike {rate}% less often and reach {tiles} tiles less far."], only="mounted",
        damage=damage, rate=rate, tiles=get("range", 1000))
    one("eagleeye", "Eagle Eye", "attack", "traps", ["Shows the traps below it. Lasts {lasts} seconds."] + ["Shows the traps below it, and none of them goes off. Lasts {lasts} seconds."] * 2,
        shows=True, locks=lambda e: bool(e.get("disableTrap")))
    generals = "Your generals deal {damage}% more damage below it"
    one("valor", "Valor", "attack", "own", [generals + ".", generals + " and strike {rate}% more often.", generals + ", strike {rate}% more often and reach {tiles} tiles farther."], only="general",
        damage=damage, rate=rate, tiles=get("range", 1000))
    one("propaganda", "Propaganda", "attack", "foe", ["Every {everyMs} seconds {turns} defender below it changes sides.", "Every {everyMs} seconds {turns} defender below it changes sides and deals {turned}% more damage.",
                                                       "Every {everyMs} seconds {turns} defenders below it change sides and deal {turned}% more damage."],
        turns=get("flatAmount"), turned=damage, everyMs=7000)
    one("armorpiercing", "Armor Piercing", "defence", "ballistatower", "Ballista Towers deal {damage}% more damage below it.", damage=damage)
    one("mk2explosives", "MKII Explosives", "defence", "catapult", "Catapults deal {damage}% more damage below it.", damage=damage)
    one("counterintelligence", "Counter-Intelligence", "defence", "buildings", "Nothing silences a building below it, and those that are silent speak again. Lasts {lasts} seconds.", guarded=True)
    one("surveillance", "Surveillance", "defence", "tower", "Nobody stays hidden from Towers below it. Lasts {lasts} seconds.", sees=True)
    one("interference", "Interference", "defence", "foe", "Enemy planes deal {damage}% less damage below it.", only="planes", damage=damage)
    one("barbedwire", "Barbed Wire", "defence", "foe", "Attackers below it who strike a wall get {thorns}% of the blow back.", thorns=get("percentOfAttackersDamage"))
    one("mobilize", "Mobilize", "defence", "houses", "Defenders come out {rate}% faster below it.", rate=get("spawnRatePercent"))
    one("foundations", "Reinforced Foundations", "defence", "buildings", ["Buildings below it regain 0.5% of their hitpoints with every second.", "Buildings below it regain 1% of their hitpoints with every second.",
                                                                        "Buildings below it regain 2% of their hitpoints with every second."], mends=get("healthPercent", 10))
    one("irsmoke", "IR Blocking Smoke", "defence", "foe", "Attackers below it strike no farther than {cap} tiles.", cap=get("maxRangeCap", 1000))
    # the time that the research gives holds for so many blows
    one("duress", "Duress", "defence", "foe", "Attackers below it, except planes, need at least {leastMs} seconds between two blows. Lasts {lasts} seconds.", only="ground", leastMs=lambda e: round(e["effectDuration"] * 1000 / e["flatAmount"]))
    # the attacker's drone works only where it was sent; the one over a town goes to and fro. radius, watchRadius and pauses: for each level of the Drone Factory.
    # How fast the one over a town flies and how long it rests is Astra's own
    f = D["droneFactory"]
    return dict(directives=DIRECTIVES, carries=2, gapMs=D["secondsBetweenDirectives"] * 1000, radius=[r * 1000 for r in f["directiveRadius"]], watchRadius=[r * 1000 for r in f["watchRadius"]],
                speed=5000, watchSpeed=1600, fuel=[lv["oil"] for lv in D["droneOffensive"]["levels"]], hp=[lv["hp"] for lv in D["droneOffensive"]["levels"]], pauses=f["rerouteCooldownSeconds"], restSeconds=6)
