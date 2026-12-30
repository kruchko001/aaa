"""The living town: work for citizens on the land, roads and their tolls, the Temple, the Storehouse, shipments, the Vault, the
Archive, and what Crowns can do.

Whatever the research counts is taken from content/figures.json as it is (see research.py), and so is what lies on every new piece of land. Every description is
Astra's own. What the buildings cost is in buildings.py.
b is what build_content.py lends: its lists by age and its ways of rounding."""

import buildings
import people
import research
from gives import WORDS

HOUR, DAY = 3600, 24 * 3600
ERAS = research.ERAS
AGES = range(1, ERAS + 1)
L, T = research.FIGURES["land"], research.FIGURES["trade"]
NOBODY = [0] * ERAS

# How large a find is: the first word of its name, and what it is called in the research. The second and every larger one have a number in Astra as well
SIZES = ["Small", "Medium", "Substantial", "Large", "Huge", "Massive", "Colossal", "Gigantic"]
FINDS = {"amphora": ["GoodyPottery", *(f"GoodyPottery{n}" for n in range(2, 8)), "debris_3x3"], "chest": ["GoodyChest", *(f"GoodyChest{n}" for n in range(2, 8)), "debris_2x2"],
         "ruins": ["GoodyRuins", *(f"GoodyRuins{n}" for n in range(2, 7))], "statue": ["GoodyObelisk"], "deposit": ["GoldDeposit" + n for n in ("", "Medium", "Large", "Vast", "Colossal")],
         "seep": ["OilSpill", *(f"OilSpill{n}" for n in range(2, 11))], "rocks": ["Tileset01_Rock" + n for n in ("Small", "Med", "Large")]}
number = lambda id, n: id if n == 0 else f"{id}-{n + 1}"
CAMP = dict(Hittite="hittitewarrior", Nubian="nubianarcher", Assyrian="assyrianhorseraider", Greek="greekjavelineer", Persian="persianheavycavalry", Steppe="steppehorseraider", Elephant="warelephant",
            Chinese="chinesehandcannon", Crusaders="templarknight", Ronin="ronin", Condottieri="condottieriraider")


VARIES = 10  # percent, by chance: whatever is hunted, a tree, a mine, and every visit to a deposit. What lies in chests and jars is always the same, and so are Crowns: a Stag pays exactly
SPREAD = research.FIGURES["battle"]["scalars"]["SHIPMENT_RANDOMNESS"]  # the same for an oil seep and for what lies under ruins. Their stones have a fixed price


def drop(known):
    """A trade good that may come along: how often in a hundred, and how many, by age."""
    d = L["drops"][known]
    return dict(good=d["good"], chance=d["chancePercent"], least=d["least"], more=d["most"])


def sure(good):
    """The same in every age: one value for all of them."""
    return dict(good=good[0], chance=[100], least=[good[1]], more=[good[1]])


def lies(piece):
    """What lies there, by the ids of Astra."""
    known = {name: number(id, n) for id, names in FINDS.items() for n, name in enumerate(names)}
    known.update({"CampSmall" + of: "camp-" + of.lower() for of in CAMP}, rabbit="bunny", GoldMine="goldmine", **{a: a for a in ("deer", "fox", "boar", "bear")})
    return {known[name]: n for name, n in piece["lies"].items()}


def land(b):
    things = []

    def thing(id, name, group, era, weight, workers, seconds, info, pays="", amounts=None, **more):
        """weight: how often it comes, compared with the others of its group. uses: how often it can be worked on. most: so many of it at once; 0 for no limit."""
        things.append(dict(dict(id=id, name=name, group=group, era=era, until=ERAS, weight=weight, workers=workers, seconds=seconds, info=info, pays=pays, amounts=amounts or NOBODY, uses=1), **more))

    # game
    spawn = L["spawn"]["game"]
    kinds = {k: v for one in spawn["kinds"] for k, v in one.items()}
    for id, name, known, info in (("bunny", "Bunny", "rabbit", "Quick, and gone before you count to three."), ("deer", "Deer", "deer", "Looks up at every step you take."),
                                  ("fox", "Fox", "fox", "Its fur is worth more than it knows."), ("boar", "Boar", "boar", "It does not run away. It runs at you."),
                                  ("bear", "Bear", "bear", "Nobody hunts it alone twice.")):
        a, k = L["animals"][id], kinds[id]
        thing(id, name, "game", 1, k["weight"], a["citizens"][0], a["totalSeconds"][0], info, a["pays"], a["amounts"], most=k["most"], blessed=k["weightWithAnimalBlessing"], varies=VARIES, **drop(known))
    a = L["animals"]["stag"]
    thing("stag", "Stag", "stags", 2, 1, a["citizens"][0], a["totalSeconds"][0], "Hunters tell stories about this one.", a["pays"], a["amounts"])

    # finds: chests and jars are opened at once; for the others somebody has to come and look. They lie on new land and nowhere else
    F = L["finds"]
    sized = lambda id, name, known, *rest, **more: thing(id, name, "finds", 1, 0, *rest, **more)
    for n, known in enumerate(FINDS["amphora"]):
        sized(number("amphora", n), SIZES[n] + " Amphora", known, 0, 0, "Sealed with wax, and heavy.", "food", [F[known]["amount"]], **sure(*F[known]["bonus"].items()))
    for n, known in enumerate(FINDS["chest"]):
        sized(number("chest", n), SIZES[n] + " Locked Chest", known, 0, 0, "Somebody has lost the key. You have a hammer.", "gold", [F[known]["amount"]], **sure(*F[known]["bonus"].items()))
    for n, known in enumerate(FINDS["ruins"]):
        (look,), sells = F[known]["explorations"], F[known]["sells"]
        sized(number("ruins", n), "Ruins", known, F[known]["citizens"], look["seconds"], "Under the fallen roof lies what somebody left behind. The stones are sold as well.", look["what"], [look["amount"]], sells=sells, varies=SPREAD)
    (look,), sells = F["GoodyObelisk"]["explorations"], F["GoodyObelisk"]["sells"]
    sized("statue", "Ancient Statue", "GoodyObelisk", F["GoodyObelisk"]["citizens"], look["seconds"], "Nobody knows who it shows. In its base there is a hollow.", goods=look["amount"], sells=sells)
    for n, known in enumerate(FINDS["deposit"]):
        uses = L["deposits"][known]["uses"]
        assert all(u == uses[0] for u in uses), known
        sized(number("deposit", n), ["Small", "Medium", "Large", "Vast", "Colossal"][n] + " Gold Deposit", known, int(L["deposits"][known]["attributes"]["numCitizens"]), uses[0]["seconds"],
              "A vein that is good for more than one visit.", "gold", [uses[0]["amount"]], uses=len(uses), varies=VARIES)
    # oil comes up by itself as well: every age has its own seep
    seeps = {s["kind"][0]: s["age"] for s in reversed(L["spawn"]["seeps"]) if s["kind"]}
    for n, known in enumerate(FINDS["seep"]):
        thing(number("seep", n), "Oil Seep", "seeps", seeps.get(known, 1), int(known in seeps), F[known]["citizens"], F[known]["seconds"], "The puddle shines in all colors.", "oil", [F[known]["amount"]],
              until=max([s["age"] for s in L["spawn"]["seeps"] if s["kind"] == [known]], default=ERAS), varies=SPREAD)

    # what grows and lies around: clearing it costs a little. Rocks lie there from the beginning or on new land, and none comes after them
    trees = {t["research"].removeprefix("Tileset01_"): t for t in L["spawn"]["trees"]["kinds"]}
    for id, name, known, info in (("tree", "Small Tree", ("TreeSm1", "TreeSm2"), "It stands where something else could stand."),
                                  ("tree-2", "Tree", ("TreeMed1", "TreeMed2"), "It has stood here longer than your town."),
                                  ("tree-3", "Large Tree", ("TreeLarge1",), "Somebody has carved a heart into it."), ("rocks", "Small Rock", ("RockSmall",), "Too heavy for one, not for a citizen with a lever."),
                                  ("rocks-2", "Rock", ("RockMed",), "It has been in everybody's way for long enough."), ("rocks-3", "Large Rock", ("RockLarge",), "Whatever is behind it, nobody has seen it yet.")):
        c = next(c for c in L["clearing"] if c["research"] == "Tileset01_" + known[0])
        mine = [trees[k] for k in known if k in trees]
        thing(id, name, "trees" if mine else "rocks", 1, sum(t["weight"] for t in mine), c["citizens"], c["seconds"], info, crowns=c["crowns"], fee=c["fee"], most=sum(t["most"] for t in mine))
    # brought by an Emissary: it stays until somebody opens it, and that takes no time
    thing("drop", "Supply Drop", "drops", 1, 0, 0, 0, "An Emissary has left this for you.")
    # mercenaries without work, on new land: one army of them
    hired = {h[0]: h for h in people.HIRED}
    for people_of, army in CAMP.items():
        c = L["campfires"]["CampSmall" + people_of]
        assert sum(r["amount"] for r in c["rows"][0]["rows"]) == hired["h-" + army][4], people_of
        thing("camp-" + people_of.lower(), c["name"], "camps", 1, 0, c["numCitizens"], c["time"], "Mercenaries without work sit around it.", army="h-" + army, armies=1)
    # on the place of a building with the same id: they stay, and rest after every visit
    for id, name, known in (("fruittree", "Fruit Tree", "fruit_tree"), ("goldmine", "Gold Mine", "GoldMine")):
        f = L[id]
        time = f["gatherSeconds"]
        first = next(n for n in range(ERAS) if len(set(time[n:])) == 1)  # so many ages have a time of their own
        thing(id, name, "", 1, 0, f["citizens"][0], time[-1], "", f["pays"], f["amounts"], rest=f["restSeconds"], varies=VARIES, **(dict(soon=time[:first]) if first else {}), **drop(known))

    # one after the other, until there are so many; the clock starts anew when a place becomes free. spread: up to so many seconds more, by chance
    group = lambda id, every, most, spread=0: dict(id=id, every=every, spread=spread, most=most)
    stag = spawn["stagHours"]
    groups = [group("game", spawn["respawnSeconds"], spawn["mostAnimals"]), group("stags", [stag[0] * HOUR] * ERAS, spawn["mostStags"], (stag[1] - stag[0]) * HOUR),
              group("seeps", [s["respawnSeconds"] for s in L["spawn"]["seeps"]], [s["most"] for s in L["spawn"]["seeps"]]),
              group("trees", L["spawn"]["trees"]["respawnSeconds"], L["spawn"]["trees"]["most"])]
    roads = L["roads"]["levels"][1:]
    paid = dict(fruittree="gold", goldmine="food", road="food")
    return dict(
        groups=groups, things=things,
        # what lies on the first, the second and every further new piece of land. Some of it is a building
        pieces=[lies(p) for p in L["pieces"]],
        # toll: gold for each connected piece of road and hour, by level; most: what lies on a piece at most. Each building on the road adds so many percent to both,
        # and health to the Town Center
        roads=dict(toll=[r["goldPerTileAndHour"] for r in roads], most=[r["mostGoldPerTile"] for r in roads], each=10, health=research.MORE["roadHealth"]),
        # what the first, the second and every further one costs
        rising={id: [{paid[id]: price} for price in prices] for id, prices in buildings.RISING.items()},
        # what runs around and grows in a new town: Astra's own. The Fruit Trees are among the buildings; the first Gold Mine comes with the first piece of land
        start=[dict(kind=k, x=x, y=y) for k, x, y in (("bunny", 24, 21), ("bunny", 31, 20), ("bunny", 29, 18), ("deer", 29, 33), ("deer", 19, 22), ("deer", 32, 32), ("deer", 23, 36), ("deer", 34, 28),
                                                      ("deer", 21, 33), ("tree", 18, 30), ("tree", 17, 27), ("tree", 36, 25), ("tree", 37, 27), ("tree", 26, 18), ("tree", 31, 37), ("tree", 21, 35),
                                                      ("rocks", 34, 23), ("rocks", 22, 19))])


def wins(b):
    """Trade goods for a battle that is won against another town with three stars or more: diamonds, and what the nation that was beaten is known for."""
    known = lambda stars, name, own=False: dict(stars=stars, **dict(drop(name), **(dict(good="") if own else {})))
    return [*(known(n, name) for n, name in ((5, "combat_5stars"), (4, "combat_4stars"), (3, "combat"))),
            *(known(n, f"nation_tradegood_{n}stars", True) for n in (5, 4, 3))]


def depot(b):
    """The counter of the Storehouse, shipments, the Vault and the Archive."""
    manuals = [next(m["manuals"] for m in T["upgradeManuals"]["archive_upgrade_wall"] if m["fromLevel"] <= n <= m["toLevel"]) for n in range(1, 36)]
    return dict(trades=[dict(crowns=10, goods=3), dict(crowns=75, national=3)],
                common=["cider", "diamonds", "metal", "leather", "fur"], national=L["nationGoods"],
                # without the technology a deposit earns nothing; with it once, after a day. It takes a day to get it out again
                interest=0, interestMost=5, outSeconds=T["vault"]["withdrawSeconds"],
                shipSpread=research.FIGURES["battle"]["scalars"]["SHIPMENT_RANDOMNESS"], shipRoom=50,
                archiveGift={"s-any-5": 3, "s-any-60": 2, "s-building-30": 2, "u-wall": 1}, wallManuals=manuals, wins=wins(b),
                # seen: one common good for every battle of the campaign won with three to five stars, now this, now that. How often which comes is not known: in Astra each is as likely
                missionGoods=1, missionStars=3)


def haste():
    """Crowns: time, food, gold and oil (straight lines between), a second place for lessons, treaties, and trade goods."""
    C = T["crowns"]
    steps = lambda of, what: [dict(of=n, crowns=c) for n, c in zip(of[what], of["crowns"])]
    each = steps(C["foodGold"], "amount")
    signed = sorted((t for t in T["treaties"] if t.get("costKey")), key=lambda t: t["length"])
    return dict(steps=steps(C["time"], "seconds"), free=C["freeSeconds"], buys=dict(food=each, gold=each, oil=steps(C["oil"], "amount")), goods=T["crownValue"],
                tenths=dict(blueprints=round(research.FIGURES["museum"]["blueprintCrowns"] * 10)), desk=1000, retrainEra=4,
                treaties=[dict(days=t["length"] // 24, crowns=t["costAmount"], wait=t["cooldown"] // DAY) for t in signed])


# what Astra makes of the effects of a blessing. The kinds say whom it helps: only those can use it up in a battle
SHOOT = ["guns__" + b for b in ("tower", "catapult", "ballistatower", "redoubt", "snipertower", "missilesilo", "castle", "stronghold", "parliament")]
BLESSINGS = [  # the words: {0} is the first number
    ("b-gathering", "Hunting, Fruit Trees and Gold Mines bring {0}% more", ["harvest"]),
    ("b-armor", "Barracks troops have {0}% more hitpoints", ["hp__barracks"]),
    ("b-defender", "{0} more Heavy Cavalry defend the Town Center", ["reserves"]),
    ("b-tactics", "Preparing War Tactics takes {0}% less time", ["training__waracademy"]),
    ("b-trap", "Traps that went off are ready again at once and for nothing", dict(rearm=1)),
    ("b-fortification", "Buildings other than walls and traps have {0}% more hitpoints", ["strength__built"]),
    ("b-weapon", "Barracks troops deal {0}% more damage", ["damage__barracks"]),
    ("b-tower", "All buildings that shoot deal {0}% more damage, but not Air Defenses and the Town Center", SHOOT),
    ("b-animal", "{0}% more game, and it comes sooner", ["game"]),
    ("b-loot", "{0}% more loot from other towns", ["loot"]),
    ("b-storage", "{0}% of what attackers steal comes back to you", ["refund"]),
    ("b-training", "Training Barracks troops and Factory troops takes {0}% less time", ["training__barracks", "training__factory"]),
    ("b-airdefense", "Air Defenses deal {0}% more damage", ["guns__airdefense"]),
    ("b-oil", "Oil Wells produce {0}% more oil", ["rate__oil"]),
    ("b-air", "Troops of the Airstrip have {0}% more hitpoints", ["hp__airstrip"])]


HARM = 10  # percent of a town: only an attack that destroys more than that uses up what protects it


def lasting(minutes):
    return f"for {minutes // 60} hours" if minutes >= 120 else f"for {minutes} minutes"


def serves(attacks, defences, minutes, whose=""):
    """When a blessing is over: after so many battles, or by the clock."""
    if attacks:
        return f"in your next attack{whose}" if attacks == 1 else f"in your next {attacks} attacks{whose}"
    if defences:
        return f"until an attack destroys more than {HARM}% of your town" if defences == 1 else f"until {defences} attacks have each destroyed more than {HARM}% of your town"
    return lasting(minutes)


def items(item):
    """Blessings of the Temple with their price in trade goods, and what lies in the Archive."""
    out = []
    for id, info, kinds in BLESSINGS:
        t = T["temple"][id]
        amount = t["effects"][0]["amount"] if t["effects"] else 0
        gives = kinds if isinstance(kinds, dict) else {k: amount for k in kinds}
        attacks, defences, minutes = t.get("maxAttackUses", 0), t.get("maxDefenseUses", 0), max(0, t.get("duration") or 0)
        when = (f"after the next {defences} attacks that set any off" if "rearm" in gives else f"the next time an attack destroys more than {HARM}% of your town" if "refund" in gives else
                serves(attacks, defences, minutes, " with any of them" if "__" in [*gives][0] else ""))
        out.append(dict(item(id, t["name"], minutes, info.format(amount) + ", " + when, **gives), temple=t["templeLevel"], price=t["price"], **(dict(attacks=attacks) if attacks else {}),
                        **(dict(defences=defences) if defences else {}), **(dict(asks=WORDS[t["needsTech"]][0]) if t["needsTech"] else {})))

    def speed(what, name, minutes):
        hours, days = minutes // 60, minutes // 1440
        long = f"{minutes} minutes" if minutes < 60 else "an hour" if minutes == 60 else f"{hours} hours" if minutes < 1440 else "a day" if days == 1 else f"{days} days"
        short = f"{minutes}m" if minutes < 60 else f"{hours}h" if minutes < 1440 else f"{days}d"
        on = dict(any="Any work", building="Work on a building", study="An upgrade of troops or a lesson")[what]
        out.append(dict(id=f"s-{what}-{minutes}", name=f"{name} ({short})", works=0, info=f"{on} is done {long} earlier", gives=[], speeds=what, minutes=minutes))

    for what, name, known in (("any", "Speed-up", "generic"), ("building", "Building Speed-up", "building"), ("study", "Research Speed-up", "research")):
        for seconds in T["speedups"]["archive_speedup_" + known].values():
            speed(what, name, seconds // 60)
    out.append(dict(id="u-wall", name="Wall Upgrade Manual", works=0, info="Raises one piece of a wall by one level, without a price. High walls ask for several", gives=[], manual="wall"))
    out.append(dict(id="u-general", name="General Upgrade Manual", works=0, info="Raises one of your generals by one level at once", gives=[], manual="general"))
    return out


def quests(quest, b):
    pay = lambda e, k=1.0, **more: b.cost(food=b.nice(b.LOOT[e - 1] * k), gold=b.nice(b.LOOT[e - 1] * k), **more)
    quest("hunt-1", "Hunt an animal", "hunted", 1, dict(food=150, crowns=2), 1)
    quest("find-any-1", "Open an amphora or a chest you find on your land", "found", 1, dict(gold=250), 1)
    quest("clear-1", "Clear 3 trees or rocks", "cleared", 3, dict(food=200, gold=200, crowns=3), 1)
    quest("tree-1", "Go to Fruit Trees and Gold Mines 10 times", "gathered", 10, dict(food=400), 1)
    quest("road-1", "Lay 10 pieces of road", "built:road", 10, dict(gold=300), 2)
    quest("toll-1", "Collect a toll", "tolls", 1, dict(food=300, crowns=2), 1)
    quest("hunt-25", "Hunt 25 animals", "hunted", 25, dict(food=1600, crowns=5), 2)
    quest("store-1", "Build a Storehouse", "built:storehouse", 1, pay(3), 3)
    quest("bless-1", "Ask for a blessing in the Temple", "blessed", 1, pay(4, crowns=5), 4)
    quest("ship-1", "Send a shipment from a Mill or a Market", "shipped", 1, pay(4, .5, crowns=5), 4)
    quest("hunt-200", "Hunt 200 animals", "hunted", 200, pay(6, crowns=15), 6)
    quest("road-60", "Lay 60 pieces of road", "built:road", 60, pay(10, crowns=10), 10)


def validate(content, errors_of_items=()):
    """Whatever is wrong with the data of this file, in words."""
    errors, L, H, D = [], content["land"], content["haste"], content["depot"]
    eras, goods = len(content["eras"]), {c["id"] for c in content["currencies"] if c["good"]}
    items, tactics, houses = {i["id"]: i for i in content["items"]}, {t["id"] for t in content["tactics"]}, {x["id"] for x in content["buildings"]}
    groups = {g["id"] for g in L["groups"]}
    for t in L["things"]:
        if t["group"] == "drops":
            continue
        if t["group"] and t["weight"] and t["group"] not in groups:
            errors.append(f"{t['id']} belongs to no group")
        if not t["group"] and (t["id"] not in houses or not t.get("rest")):
            errors.append(f"{t['id']} is no building, or never rests")
        if any(k in t and len(t[k]) not in (1, eras) for k in ("amounts", "chance", "least", "more", "rest")):
            errors.append(f"{t['id']}: a value is missing for some age")
        if t["pays"] and any(v <= 0 for v in t["amounts"][min(t["era"], len(t["amounts"])) - 1:]):
            errors.append(f"{t['id']} brings nothing in some age")
        if not t["pays"] and not any(t.get(k) for k in ("goods", "crowns", "armies")):
            errors.append(f"{t['id']} brings nothing")
        if t.get("good", "cider") not in goods or t.get("army", "h-ronin") not in tactics:
            errors.append(f"{t['id']} brings something unknown")
        if not 0 <= t["workers"] <= 2 or bool(t["workers"]) != bool(t["seconds"]):
            errors.append(f"{t['id']}: {t['workers']} citizens for {t['seconds']} seconds")
    for g in L["groups"]:
        if any(len(g[k]) != eras for k in ("every", "most")):
            errors.append(f"group {g['id']}: a value is missing for some age")
        for e in range(1, eras + 1):
            if g["most"][e - 1] and not any(t["group"] == g["id"] and t["era"] <= e <= t["until"] for t in L["things"]):
                errors.append(f"group {g['id']}: nothing comes in age {e}")
    paved = len(next(x for x in content["buildings"] if x["id"] == "road")["levels"])
    if any(len(L["roads"][k]) != paved for k in ("toll", "most")):
        errors.append("roads: a value is missing for some level")
    errors += [f"{id}: no such building gets dearer" for id in L["rising"] if id not in houses]
    errors += [f"piece of land {n}: unknown {k}" for n, p in enumerate(L["pieces"], 1) for k in p if k not in {t["id"] for t in L["things"]}]
    if len(L["pieces"]) < content["rules"]["landByEra"][-1]:
        errors.append("there are more pieces of land than somebody has thought of what lies there")
    lies = [(s["x"], s["y"]) for s in L["start"]]
    errors += [f"{s['kind']}: unknown thing at the start" for s in L["start"] if s["kind"] not in {t["id"] for t in L["things"]}]
    for p in content["start"]["buildings"]:
        size = next(x["size"] for x in content["buildings"] if x["id"] == p["type"])
        errors += [f"something lies under {p['type']} at the start: {x}, {y}" for x, y in lies if p["x"] <= x < p["x"] + size and p["y"] <= y < p["y"] + size]
    R = content["rules"]
    errors += [f"{x}, {y} is not on the land of a new town" for x, y in lies + [(p["x"], p["y"]) for p in content["start"]["buildings"]] if (y - R["margin"]) // R["plotSize"] * ((R["gridSize"] - 2 * R["margin"]) // R["plotSize"]) + (x - R["margin"]) // R["plotSize"] not in R["startLand"]]
    if len(lies) != len(set(lies)):
        errors.append("two things lie on the same tile at the start")
    temple = next(x for x in content["buildings"] if x["id"] == "temple")
    asked = {i.get("temple", 0) for i in items.values()} - {0}
    if asked != set(range(1, len(temple["levels"]) + 1)):
        errors.append(f"every level of the Temple needs a blessing of its own, there are some for {sorted(asked)}")
    for i in items.values():
        errors += [f"{i['id']}: unknown trade good {g}" for g in i.get("price", {}) if g not in goods]
        if i.get("speeds", "") not in ("", "any", "building", "study") or bool(i.get("speeds")) != bool(i.get("minutes")):
            errors.append(f"{i['id']}: what does it make faster?")
        if i.get("temple") and sum(bool(i.get(k)) for k in ("works", "attacks", "defences")) != 1:
            errors.append(f"{i['id']}: when is it over?")
        if not i["gives"] and not any(i.get(k) for k in ("speeds", "manual", "chest", "builds", "piece", "retrains", "invites", "directive")):
            errors.append(f"{i['id']} does nothing")
    errors += [f"archive: unknown gift {i}" for i in D["archiveGift"] if i not in items]
    if goods != set(D["common"]) | set(D["national"].values()) or set(D["national"]) != {n["id"] for n in content["nations"]}:
        errors.append("a trade good is neither common nor known for a nation")
    if set(H["goods"]) != goods:
        errors.append("haste: a trade good has no price")
    for steps in (H["steps"], *H["buys"].values()):
        if any(a["of"] >= z["of"] or a["crowns"] >= z["crowns"] for a, z in zip(steps, steps[1:])) or steps[0]["crowns"] or steps[0]["of"]:
            errors.append("haste: more must cost more, and nothing nothing")
    return errors
