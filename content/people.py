"""Everybody who fights: troops, defenders, generals, commanders, mercenaries, and what the troops of a nation are instead. Strength, blows, reach, prices, times, room
and names of every level are those of the research (content/tables.json), one by one, and so are the time until a blow lands, whom it reaches and what else it does. What somebody is
like and who carries whom is Astra's own.
"""
import buildings
import research

ROWS, FIGURES = research.TABLES["troops"], research.FIGURES["generals"]
ERAS = research.ERAS
U, COMMANDERS = [], []
PREFER = dict(resource="storage", defensive="defence", player_troop="ally", building="building", defender="guards")
HEAVY = {"apc", "armoredcar", "attackheli", "cavalry", "commando", "fighter", "heavytank", "rangedcav", "recon", "supportheli", "transport"}  # an Assault Rally makes them faster by less
BLOW = .5  # seconds from the beginning of a strike by hand until it hurts, for everybody of whom the research says nothing else
LIKE = ("speed", "space", "trainSeconds", "periodMs", "range")  # written down for a level only if it is not as the level before
ARMS = dict(rockets="bazooka", cannon="heavytank")  # a second weapon, and whose shots it fires, as in the research, where only the first level of the cannon has one that looks different
BESIDE = dict(charge=1, chargeReach=1000, spared=1, homePace=100)  # what only few have, and in what Astra counts it: see Content.UnitLevel

# How much more or less somebody hits whom, by tag: only what somebody asks for is a trait. The order is that of the bits in a battle
TRAITS = sorted({t for x in ROWS.values() for lv in x["levels"] for t in lv["against"]}
                | {t for n in research.TABLES["nations"].values() for x in n.values() for side in ("troops", "post") for lv in x[side] for t in lv["against"]}
                | {t for x in research.TABLES["post"].values() for lv in x["levels"] for t in lv["against"]} | {"resource", "defensive", "resistant_to_damage_spells"}) \
    + [t for more in research.MORE["harder"].values() for t in more]  # and whom a building hurts more


def traits(tags):
    return [t for t in tags if t in TRAITS]


def against(row):
    return {t: percent for t, percent in row["against"].items() if percent != 100}


def fight(row, beat=0, reach=0):
    """How somebody at this level fights. beat and reach stand in where the research has none."""
    return dict(hp=row["hp"], damage=row["damage"], periodMs=round((row["beat"] or beat) * 1000), range=round((row["reach"] or reach) * 1000), against=against(row),
                **{k: round(row[k] * each) for k, each in BESIDE.items() if k in row}, **{k: weapon(row[k], like) for k, like in ARMS.items() if k in row}, **landing(row))


def weapon(arm, like):
    """A second one: see Content.WeaponDef."""
    out = dict(like=like, damage=arm["damage"], periodMs=round(arm["beat"] * 1000), range=round(arm["reach"] * 1000), **landing(arm))
    if "splash" in arm:
        out.update(splash=round(arm["splash"] * 1000), against=arm["against"])
    return out


def landing(row):
    """When its shot leaves and lands, nothing for whoever strikes by hand; and by how many percent its hits pin somebody down for how long."""
    out = dict(shot=dict(leavesMs=round(row["shot"][0] * 1000), landsMs=round(row["shot"][1] * 1000))) if "shot" in row else {}
    if "pins" in row:
        damage, speed, seconds = row["pins"]
        out["pins"] = dict(damage=round(damage * 100), speed=round(speed * 100), ms=round(seconds * 1000))
    return out


def lean(rows):
    """Leaves out whatever is as in the level before."""
    now, out = {}, []
    for row in rows:
        kept = {k: v for k, v in row.items() if k not in (*LIKE, "against", "shot", "pins") or now.get(k) != v}
        now.update(row)
        out.append(kept)
    return out


def needed(teacher, id, n):
    """The first level of a teacher that teaches level n."""
    house, known = teacher
    if n == 1:
        return 0 if id == "soldier" else buildings.opens(house, known)
    levels = next(b for b in buildings.B if b["id"] == house)["levels"]
    return next(i for i, lv in enumerate(levels, 1) if lv.get("teaches", {}).get(id, 0) >= n)


def unit(id, name, info, rows=None, known="", facility="barracks", levels=None, beat=0, reach=0, needs=None, **more):
    """known: how the tables call them, if not as Astra does. needs: which level of the teacher a level asks for."""
    source = ROWS[known or id]
    rows = rows or source["levels"]
    teacher = buildings.TAUGHT.get(id)
    first, out = rows[0], []
    for n, row in enumerate(rows, 1):
        lv = dict(name=row["name"], era=max(1, row["era"]), **fight(row, beat, reach), speed=round((row.get("pace") or source["entity_speed"]) * 1000), space=row["space"], trainSeconds=row["train"], cost=dict(row["cost"]))
        at = needs(n) if needs else needed(teacher, id, n) if teacher else 0
        if at and (n > 1 or teacher and teacher[0] == "blacksmith"):  # there the first level is studied like all the others; the Factory, the Airstrip and the Castle give theirs with their own
            lv.update(researchCost=dict(row["study"]), researchSeconds=row["seconds"], xp=row["xp"])
        out.append(dict(lv, researchLevel=at))
    base = {k: out[0][k] for k in LIKE}
    for lv in out[:1]:
        for k in LIKE:
            lv.pop(k)
    rest = lean([dict(out[0], **base)] + out[1:])[1:]
    hover = [n for n, row in enumerate(rows, 1) if row.get("hover")]  # from the first of these levels on it reaches helicopters
    assert all(k in row for a, row in zip(rows, rows[1:]) for k in ("shot", "hover", "pins") if k in a), id  # what somebody has learned stays
    does = dict(hovers="heli" in source["tags"], hoverFrom=min(hover, default=0), cone=source.get("cone", False), stallMs=round(source.get("stalls", 0) * 1000),
                minRange=round(source.get("minRange", 0) * 1000), rooted="knockback_immune" in source["tags"],
                volley=source.get("multiAttackCount", 0), volleyWide=round(source.get("scatter", 0) * 1000), twice="building_splash" in source["tags"], bombsFrom=round(source.get("bombsFrom", 0) * 1000))
    U.append(dict(dict(
        id=id, name=name, info=info, era=max(1, first["era"]), prefer=PREFER.get(first["likes"], "any"), **base, blowMs=round(source.get("damageDelay", BLOW) * 1000),
        splash=round(source.get("splashRadius", 0) * 1000), facility=facility, trainable=bool(teacher), heals=False, flies=False, aims="ground", sneaks=False,
        marks=0, cargo="", cargoCount=0, leaves=False, mounted="targeted_by_directive_cripple" in source["tags"], heavy=id in HEAVY, traits=traits(source["tags"]), levels=out[:1] + rest,
        **{k: v for k, v in does.items() if v}), **more))
    return U[-1]


# ---------------------------------------------------------------- troops
unit("soldier", "Heavy Infantry", "First in every line. Turns on whoever strikes first.")
unit("archer", "Ranged Infantry", "Strikes from behind the line.")
unit("rangedcav", "Raider", "Fast hands. Goes for the stores first.")
unit("cavalry", "Heavy Cavalry", "Rides straight at the defenses and stays there.")
unit("batteringram", "Wall Breacher", "Opens walls for everyone who comes behind.")
unit("supplywagon", "Supply Vehicle", "Heals the wounded. Never strikes.", heals=True)
unit("rangedsiege", "Ranged Siege", "One heavy shot after the other, on whatever stands nearest.")
unit("lightsiege", "Mortar Infantry", "Shells whole groups of buildings.")
unit("machinegun", "Machine Gun Infantry", "Never stops firing. Keeps defenders off everyone else.", facility="factory")
unit("heavytank", "Heavy Tank", "Rolls up to the defenses and stays there.", facility="factory")
unit("bazooka", "Bazooka", "One shot at a time, and each opens a hole in a defense.", facility="factory")
unit("armoredcar", "Armored Car", "Quick wheels and a quicker gun. Goes for the stores.", facility="factory")
unit("mrl", "MRL", "A rack of rockets on wheels. Best kept far behind.", facility="factory")
unit("commando", "Commando", "Through every gate without a sound, past every tower and every trap. The charge goes off two seconds later, whatever becomes of whoever left it.", facility="factory", beat=3, reach=.5,
     sneaks=True, blowMs=2000)
unit("apc", "APC", "Your Heavy Infantry rides inside, and gets out two at a time, as long as no more than six of them are about.", facility="factory")
unit("assaultvehicle", "Assault Vehicle", "Made for one thing: whoever comes out of a Garrison.", facility="barracks")
unit("fighter", "Fighter", "Flies over every wall and dives on defenses.", facility="airstrip", flies=True, aims="all")
unit("bomber", "Bomber", "Drops its load on whatever lies in its way.", facility="airstrip", flies=True)
unit("attackheli", "Attack Helicopter", "Hangs in the air and hammers until nothing answers.", facility="barracks", flies=True)
unit("transport", "Transport", "Drops three Paratroopers over whatever comes first, and three more every half minute.", facility="airstrip", flies=True)
unit("supportheli", "Tactical Helicopter", "Flies to where you send it and heals your troops from there on. Others of your army can get down from it, even between the houses.", facility="factory", flies=True,
     heals=True, brings=15, drops=6000)
unit("recon", "Recon", "Hardly a weapon on board. What it has marked falls sooner to everybody else.", facility="airstrip", flies=True, aims="all", splash=2800, marks=30)
unit("paratrooper", "Paratrooper", "Comes down behind the walls, and wakes nobody but Generals.")

# ---------------------------------------------------------------- whoever defends a town
unit("defender", "Heavy Infantry Defender", "Defends a town.")
unit("bunkerdefender", "Ranged Infantry Defender", "Defends a town, also against helicopters.")
unit("stabledefender", "Heavy Cavalry Defender", "Rides out of the Stables, and in later ages drives.")
unit("bunkertank", "Heavy Tank Defender", "Rolls out of a Bunker.", facility="factory")
unit("rocketdefender", "Bazooka Defender", "Comes out of a Rocket Arsenal with a tank in mind.", facility="factory")
unit("interceptor", "Interceptor Aircraft", "Defends a town against planes and helicopters, and sees nothing else.", facility="airstrip", flies=True, aims="air", intercepts=True)
unit("campdefender", "Flammpanzer Defender", "Comes when a Mercenary Camp has fallen, and brings its own fire.", facility="factory")
unit("ambushvehicle", "Ambush Vehicle", "Waits under a heap of branches.", facility="factory")
unit("specops", "Machine Gun Defender", "Defends a town from behind a machine gun.")
for kind, name in (("soldier", "Heavy Infantry"), ("archer", "Ranged Infantry"), ("cavalry", "Heavy Cavalry")):  # a nation has its own
    ROWS["post" + kind] = research.TABLES["post"][kind]
    unit("post" + kind, name + " of the Command Post", "Defends a War Base.", defends=kind)
unit("decoysoldier", "Decoy Soldier", "Straw, paint and a uniform. Does little harm, but nobody knows that at first.")
# those of the campaign: the clubs of its very first town are lighter than all the others
unit("clubman", "Clubman", "Lives on the first map of the campaign, and keeps a club beside the door.", rows=[ROWS["firstclubman"]["levels"][0], ROWS["clubman"]["levels"][0]])
unit("rockchucker", "Rockchucker", "Lives on the first map of the campaign, where nobody ever runs out of rocks.")
unit("elephant", "Elephant", "Defends a few towns of the campaign. When it is in a hurry, walls are not in its way for long.")
unit("genghiskhan", "Genghis Khan", "Is a guest in two forts of the campaign, and rides out whenever somebody comes.", rows=ROWS["genghiskhan"]["levels"][:1])

# ---------------------------------------------------------------- allies: they come with an expedition or a coalition
for id, name, info in (("sepoy", "Sepoy", "Steady hands, and a long march behind them."), ("greekfirethrower", "Greek Fire Thrower", "Whatever they touch keeps burning."),
                       ("eaglewarrior", "Eagle Warrior", "Fights for the Aztec coalition."), ("chariotarcher", "Chariot Archer", "Defends you for the Egyptian coalition."),
                       ("mangonel", "Mangonel", "Fights for the Mongolian coalition."), ("toa", "Toa", "Defends you for the Maori coalition."),
                       ("ghigau", "Ghigau", "Fights for the Cherokee coalition."), ("urumi", "Urumi", "Defends you for the Indian coalition."),
                       ("marine", "Marine", "Fights for the American coalition."), ("t34", "T-34 Tank", "Defends you for the Russian coalition."),
                       ("kagnew", "Kagnew Infantry", "Fights for the Ethiopian coalition."), ("md500", "MD 500 Defender", "Defends you for the Philippine coalition.")):
    unit(id, name, info, facility="stronghold", flies=id == "md500")

# ---------------------------------------------------------------- helpers: a law, an artifact, a coalition or a munition brings them
unit("spartan", "Spartan", "Comes when a Mercenary Camp has fallen, and takes it badly.", facility="stronghold")
unit("swordsaint", "Sword Saint", "Comes when a Castle has fallen. One long sword is enough.", facility="stronghold")
unit("eventmarine", "Marine", "Gets out of whatever is left of an APC.", facility="stronghold")
unit("minuteman", "Minuteman", "Ready in a minute. Runs to a Rally as if nothing could hit it, and strikes twice as hard on the way.", facility="stronghold", ultra=True)
unit("coalitioncannon", "Cannon", "Put down by the Russian coalition. It stays where it stands.", facility="stronghold")
unit("hannibalelephant", "Hannibal's Elephant", "Two of them walk beside Hannibal, and there are always two.", facility="stronghold", heavy=True)
unit("suntzutank", "Sun Tzu's Tank", "Comes when Sun Tzu calls for it, and stays until the end.", facility="factory", kin="heavytank", heavy=True)

# ---------------------------------------------------------------- generals and commanders
CASTLE = FIGURES["castle"]


def allowed(who):
    """Which level of the Castle a level of a general or a commander asks for."""
    return lambda n: next(c["castleLevel"] for c in CASTLE if c["most"].get(who, 0) >= n)


def general(id, name, info, **more):
    needs = {"petraherrera": "petraherrera"}.get(id, id)
    unit(id, name, info, facility="castle", needs=allowed(needs), general=True, heavy=id != "petraherrera", **more)


general("joanofarc", "Joan of Arc", "First through the gap, last to leave it.")
general("alexander", "Alexander the Great", "Rides at the head, and nobody has ever talked him out of it.")
general("cleopatra", "Cleopatra", "Speaks nine languages, and needs none of them on the battlefield.")
general("hannibal", "Hannibal", "Came over the mountains with an elephant. The elephant is still in a bad mood.")
general("nobunaga", "Nobunaga", "Never hurries. Never misses, either.")
general("napoleon", "Napoleon", "Has a plan for the left flank. Has a plan for everything.")
general("churchill", "Churchill", "Slow to start and impossible to stop.")
general("suntzu", "Sun Tzu", "Has won before he arrives. Comes to look at it anyway.")
general("ironside", "Björn Ironside", "Came for the stores. Everything else can wait.")
general("macarthur", "MacArthur", "Said he would return, and does.")
general("zhukov", "Zhukov", "Looks at the front from above, finds the weak spot and stays there.", flies=True)
general("petraherrera", "Petra Herrera", "Rides ahead with whoever can keep up.")
# Who lets others out again and again: how many, how often, and of which level
for id, waves in research.MORE["waves"].items():
    u, now = next(u for u in U if u["id"] == id), {}
    assert [w["level"] for w in waves] == list(range(1, len(u["levels"]) + 1)), id
    whom = {"event_hannibal_elephant": "hannibalelephant"}.get(waves[0]["unit"], waves[0]["unit"])
    same = {(w["unit"], w["each"], w["most"], w["every"], w["near"]) for w in waves}
    assert len(same) == 1, (id, same)
    u.update(lets=whom, wave=waves[0]["each"], waveMost=waves[0]["most"], waveMs=waves[0]["every"] * 1000, waveReach=waves[0]["near"] * 1000)
    for lv, w in zip(u["levels"], waves):
        said = dict(letsLevel=w["unitLevel"], waveFirstMs=round(w["first"] * 1000))
        lv.update({k: v for k, v in said.items() if v and now.get(k) != v})
        now = said
# Who comes out of the Castle right after a General, once somebody has learned that: the second ones take the place of the first
CROWD = dict(defender_soldier="defender", defender_machinegun="specops")
for known, who in research.MORE["retinue"].items():
    id = {"general_petra": "petraherrera"}.get(known, known.removeprefix("general_"))
    next(u for u in U if u["id"] == id)["retinue"] = [dict(r, unit=CROWD[r["unit"]]) for r in who]
# What a General can do himself in a battle has levels of its own: written down where a new one begins
for id, does in research.MORE["arts"].items():
    levels = next(u for u in U if u["id"] == id)["levels"]
    for n, level in enumerate(does["known"], 1):
        levels[level - 1]["art"] = n
next(u for u in U if u["id"] == "batteringram")["rams"] = True
# Whom members of an alliance can donate to each other, for an Alliance Gate as for a War Base: these fifteen, and nobody else
for id in ("soldier", "archer", "rangedcav", "cavalry", "rangedsiege", "lightsiege", "attackheli", "assaultvehicle", "machinegun", "commando", "heavytank", "bazooka", "armoredcar", "apc", "mrl"):
    next(u for u in U if u["id"] == id)["donated"] = True
# Some count as troops of the Barracks without coming from there, also among the defenders: what makes those better makes them better as well
for id in ("sepoy", "greekfirethrower", "eaglewarrior", "mangonel", "ghigau", "marine", "kagnew", "eventmarine", "minuteman", "hannibalelephant", "spartan", "swordsaint", "coalitioncannon", "ambushvehicle"):
    next(u for u in U if u["id"] == id)["kin"] = "barracks"
# the charge of a Commando is for buildings; for defenders there is a pistol
next(u for u in U if u["id"] == "commando").update(gunRange=3000, gunMs=1000)
# Planes come in from the edge, do what they have come for and fly home again. speed: tiles a second. runs: how often a Fighter strikes; strip: how long the strip of ground is that
# it strikes; strafe: how far it flies past its target before it turns. In the research that is 4.5 tiles, and then it turns in an arc of 9.4 until it flies at its target again; in
# Astra it turns on the spot, after as long a way. restMs: so long after its work it can be sent again. What they fire is only to be seen: a plane has hit as soon as it strikes, a
# Bomber when its bombs are down
for id, does in dict(fighter=dict(speed=6000, runs=2, strip=5000, strafe=9200), bomber=dict(speed=3400, bombs=5, splash=3000), transport=dict(speed=3000, runs=1),
                     recon=dict(speed=4000, runs=1, restMs=22000)).items():
    u = next(u for u in U if u["id"] == id)
    u.update(plane=True, blowMs=u["blowMs"] if "damageDelay" in ROWS[id] else 0, **does)
    for lv in u["levels"]:
        lv.pop("shot", None)
# Björn Ironside is not taught for money: every level takes so many General Upgrade Manuals. With them every other general can be raised as well
for u in U:  # the first level of some costs something; none takes any time
    if u.get("general") and ROWS[u["id"]]["levels"][0]["study"]:
        u["levels"][0]["researchCost"] = dict(ROWS[u["id"]]["levels"][0]["study"])
for lv in U[[u["id"] for u in U].index("ironside")]["levels"]:
    lv.pop("researchCost", None)
    lv.pop("researchSeconds", None)
MANUALS = [{"from": m["levels"][0], "count": m["manuals"]} for m in FIGURES["manuals"]]
REST = dict(attackSeconds=FIGURES["rest"]["attackSeconds"], defenceSeconds=FIGURES["rest"]["defenseSeconds"], own=dict(ironside=12 * 3600), thirdPrice=2, crownsPart=6)

# What every tenth level of a commander adds. detachment:x acts on everybody in the detachment, own:x on the commander only
BUFFS = dict(cannot_be_slowed="own:steady", reduced_damage_from_ground_troop="own:coverunits", detachment_damage="detachment:damage", damage_increase="own:damage",
             detachment_hitpoint="detachment:hp", hitpoint_increase="own:hp", reduced_damage_from_building="own:coverguns", attack_speed_increase="own:rate",
             detachment_attack_speed="detachment:rate", detachment_move_speed="detachment:speed", flamethrower_suppress="own:mire", detachment_rally_cooldown="detachment:rallysooner",
             detachment_suppress_immune="detachment:firm", railcannon_range="own:reach")


def commander(id, name, info, **more):
    rows = [dict(row, study={paid: price, **({"module": modules} if modules else {})}, seconds=seconds)
            for row, (paid, price, seconds, modules) in zip(ROWS[id]["levels"], FIGURES["lessons"][id], strict=True)]
    u = unit(id, name, info, rows=rows, facility="castle", needs=allowed(id), commander=True, heavy=True, **more)
    COMMANDERS.append(dict(unit=id, gives=[dict(level=x["level"], kind=BUFFS[x["tag"].split("_", 2)[2]], amount=x["amount"]) for x in FIGURES["buffs"][id]]))


commander("ripley", "Ripley", "Goes first. The others have learnt to keep up.")
commander("eradicator", "Eradicator", "Nobody has asked it what it wants. There was no time.", wide=True)  # no other body is two tiles wide or more

# ---------------------------------------------------------------- mercenaries: paid in trade goods, for a camp of an age or two. Most have one level; the last ones grow with the Camp
CLASSES = dict(soldier="soldier", archer="archer", rangedcav="rangedcav", cavalry="cavalry", warelephant="cavalry", heavytank="heavytank")
HIRED = []  # (how its army is called in Astra, name, unit, its level, how many, price, first and last level of the Camp)
LAST_OF_ALL = dict(unitednationspeacekeeper="V.P. Longshot Infantry", yatagantank="Strongman-09 Tank")
NUMERALS = ["", "", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X", " XI"]
for m in research.FIGURES["trade"]["mercenaries"].values():
    known = m["name"] or ROWS[m["unit"]]["levels"][0]["name"]  # the last ones have no name in the research, only the kind of those before them
    name = {"Hittite Warriors": "Hittite Warrior", "Nubian Archers": "Nubian Archer", "Assyrian Horse Raiders": "Assyrian Horse Raider", "Greek Javelineers": "Greek Javelineer",
            "Hun Warriors": "Hun Warrior", "Steppe Horse Raiders": "Steppe Horse Raider", "Chinese Hand Cannons": "Chinese Hand Cannon", "Templar Knights": "Templar Knight",
            "Condottieri Raiders": "Condottieri Raider", "Tercios": "Tercio", "Gurkhas": "Gurkha", "Bedouin Raiders": "Bedouin Raider",
            "United Nation Peacekeeper": "United Nations Peacekeeper"}.get(known, known).strip()
    slug = "".join(c for c in name.lower() if c.isalnum())
    before = [h for h in HIRED if h[2] == "m-" + slug]
    level = len(before) + 1
    if before and slug in LAST_OF_ALL:  # from the Robotics Age on they are somebody else: ten steps, one for every level of the Camp
        name = LAST_OF_ALL[slug]
    row = dict(ROWS[m["unit"]]["levels"][0], name=name + NUMERALS[level - 1 if slug in LAST_OF_ALL and before else level], era=research.era_of("mercenarycamp", m["campFrom"]))
    if before:  # the research has a unit of its own for each of them, in Astra they are the next level of the same one
        ROWS["m-" + slug]["levels"].append(row)
        U.pop([u["id"] for u in U].index("m-" + slug))
    else:
        ROWS["m-" + slug] = dict(ROWS[m["unit"]], levels=[row], like=CLASSES[m["unit"].rsplit("_", 1)[1]])
    unit("m-" + slug, ROWS["m-" + slug]["levels"][0]["name"], "Fights for whoever pays in trade goods.", facility="stronghold", kin="mercenaries")
    HIRED.append(("h-" + slug + (f"-{level}" if before else ""), row["name"], "m-" + slug, level, m["soldiers"], m["price"], m["campFrom"], m["campTo"]))

# How they go about it, the hired too. stolid: nobody makes them turn round. sighted: they have to see whom they strike. looks: they watch out for defenders while they work on a
# building. lobs: their shells do less the farther away somebody stands. bombards: what they fire comes down where somebody stood, whether anybody is still there or not.
# unheard: nobody but Generals gets up for them. called: hired, or here only because somebody has called for them. quarry: defenders of this kind come first, from so far away
# unhurried: what makes defenders faster does nothing for them
for u in U:
    row = ROWS[u["id"]]
    does = dict(stolid=u["id"] in ("rangedsiege", "mangonel", "lightsiege", "batteringram", "commando", "ghigau"),
                sighted=row.get("melee", False) and not u["flies"] and not u["sneaks"], looks="scan_for_defenders" in row["tags"], unhurried=u["id"] in ("batteringram", "mrl", "spartan", "eradicator"), lobs=u["id"] == "lightsiege",
                bombards=u["id"] in ("lightsiege", "mrl"), unheard="defender_factory_stealth" in row["tags"],
                called=u.get("kin") == "mercenaries" or u["id"] in ("eventmarine", "minuteman", "hannibalelephant", "suntzutank"))
    if row["levels"][0].get("likes") == "vulnerable_to_heavytanks":
        does.update(quarry="vulnerable_to_heavytanks", quarryReach=6000)
    u.update({k: v for k, v in does.items() if v})


def special(nation, replaces, info):
    """What the troops of a nation are, level by level: null as long as they are like those of everybody else. post: the same for whoever defends a War Base."""
    known, base = research.TABLES["nations"][nation][replaces], ROWS[replaces]["levels"]
    own = {row["level"]: row for row in known["troops"]}
    post = {row["level"]: row for row in known["post"]}

    def row_of(row, others):
        if row is None:
            return None
        assert all(row.get(k) == others.get(k) for k in ("hover", "pins")), (nation, replaces)
        fights = fight(row)
        if row.get("shot") == others.get("shot"):
            fights.pop("shot", None)
        return dict(name=row["name"], **fights)
    return dict(replaces=replaces, info=info, names=[own[n]["name"] if n in own else row["name"] for n, row in enumerate(base, 1)],
                levels=[row_of(own.get(n), row) for n, row in enumerate(base, 1)], post=[row_of(post.get(n), row) for n, row in enumerate(research.TABLES["post"][replaces]["levels"], 1)])


BY = {u["id"]: u for u in U}


def top(unit, era):
    """The last level that troops can have in that age; 0 if they are not known yet."""
    return sum(lv["era"] <= era for lv in unit["levels"]) if unit["era"] <= era else 0


BY_LEVEL = {u["id"]: len(u["levels"]) for u in U}
