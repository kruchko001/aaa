"""Every building with all its levels. What a level costs, how long it takes, how many citizens help, what XP it brings, when it opens and what it can do are
the numbers of the research (content/tables.json), one by one and as they are. How large a building is, how fast shots fly and every description are Astra's own,
and so is what the research says nothing about; those are named below.
"""
import research

HOUR, DAY = 3600, 24 * 3600
ERAS = 18
ROWS = research.TABLES["buildings"]
ALWAYS = [1] * ERAS
B = []


def from_era(era, n=1):
    return [0] * (era - 1) + [n] * (ERAS + 1 - era)


def thousandths(tiles):
    return round(tiles * 1000)


# What the research calls the numbers of a level, and what they are here
SAME = dict(MAX_HEALTH=("hp", int), DAMAGE=("damage", round), GENERAL_DAMAGE_BONUS=("led", int), ATTACK_SPEED=("periodMs", lambda v: round(v * 100)), RANGE=("range", thousandths), MIN_RANGE=("minRange", thousandths),
            SPLASH_RADIUS=("splash", thousandths), MAX_TROOPS=("army", int), MAX_QUEUE=("queue", int), SLOW=("slow", int), MAX_COLLECTIBLES=("goodsRoom", int))
SPAWNED = dict(NUM_DEFENDERS="guardWave", MAX_DEFENDERS="guardCount")


def level(row, more, i):
    lv = dict(era=row["era"], seconds=row["seconds"], cost=dict(row["cost"]), xp=row["xp"])
    for known, (own, change) in SAME.items():
        if known in row:
            lv[own] = change(row[known])
    if row.get("otherCost"):  # walls can be paid in food as well
        lv["otherCost"] = dict(row["otherCost"])
    if row.get("REARM_AMOUNT"):  # a trap that has gone off is set again for so much of what it was built with
        lv["rearm"] = {next(iter(row["cost"])): int(row["REARM_AMOUNT"])}
    for k, v in more.items():
        v = v(row) if callable(v) else v[min(i, len(v) - 1)] if isinstance(v, list) else v
        if v not in (0, "", None, {}):
            lv[k] = v
        else:
            lv.pop(k, None)
    return lv


def building(id, name, category, size, tags=(), info="", levels=None, count=None, **more):
    """size: so many tiles across, as in the research (only the Caravan, a cart on the road there, and the Museum, which stands outside there, have a place of their own here).
    more: whatever a level has beside the usual, as one value, a list, or what to do with the row of the research. What belongs to the building as a whole
    has a name in OF_ALL."""
    whole = {k: more.pop(k) for k in list(more) if k in OF_ALL}
    known = ROWS.get(id) or {}
    rows = [dict(row, n=n) for n, row in enumerate(known.get("levels") or [], 1)]
    if levels is None:
        assert rows, id
        levels = [level(row, more, i) for i, row in enumerate(rows)]
        crews = [row["crew"] for row in rows]
        whole.setdefault("workers", max(1, next((c for c in crews if c), 1)))
        first = research.TABLES["first"].get(id, [])
        if any(n != levels[0]["seconds"] for n in first):
            whole["first"] = first
        for lv, crew in zip(levels, crews):
            if crew and crew != whole["workers"]:
                lv["workers"] = crew
    if known.get("begun", levels[0].get("hp")) != levels[0].get("hp"):
        whole["begunHp"] = known["begun"]
    most = count or known.get("count")
    assert len(most) == ERAS, id
    B.append(dict(id=id, name=name, category=category, size=size, tags=list(tags), traits=known.get("tags", []), workers=whole.pop("workers", 4), maxByEra=list(most), levels=levels, info=info,
                  **whole))


OF_ALL = {"needs", "truceHours", "truceDays", "ruin", "pulses", "farthest", "cone", "opens", "downs", "turns", "court", "hpByAge", "asks", "workers", "dearer", "group", "gives", "beside", "within", "power", "stalls", "stallReach", "tends", "tendReach", "tendMs", "daily", "dailyMore", "giftSeconds", "avengers", "harder", "begunHp"}
DEFENCE, TRAP, WALL, STORE = ["defence"], ["trap"], ["wall"], ["storage"]


DEFENCES = research.FIGURES["battle"]["defences"]


def flight(id):
    """How long a shot is under way, by the level from which on the building shoots that way."""
    steps = DEFENCES[id]["projectileFromLevel"]
    return lambda r: round(next(x["flightSeconds"] or 1.5 for x in reversed(steps) if x["level"] <= r["n"]) * 1000)  # a missile: Astra's own


# Whom the research lets a building shoot at, and for whom it sends out its people. Where it says nothing, only for whoever is on the ground
REACHES = {None: "ground", "ground_and_hover_units": "ground+hover", "air_and_hover_units": "air+hover", "air_and_hover_and_drone_units": "air+hover", "ground_and_air_and_hover_units": "all"}


def aims(id):
    known = DEFENCES[id]
    return REACHES[(known["shoots"] or known["spawns"] or known["trap"]).get("targetType")]


def crew(who, how, first=0, every=0, seen=0, of="", **more):
    """Defenders who come out: who, and which number of the research says how good they are. After {@code first} seconds a wave, and then one after so many.
    of: the building whose waves these are in the research."""
    if of:
        first, every, seen = (DEFENCES[of]["spawns"][k] for k in ("initialDelay", "spawnInterval", "aggroRange"))
    return dict(guard=who, guardLevel=lambda r: int(r[how]), guardCount=lambda r: int(r.get("MAX_DEFENDERS") or r.get("AMBUSH") or r["NUM_DEFENDERS"]),
                guardWave=lambda r: int(r.get("NUM_DEFENDERS", 0)), guardFirstMs=first * 1000, periodMs=lambda r: round((every - r.get("SPAWN_INTERVAL_REDUCTION", 0)) * 1000),
                range=thousandths(seen), **more)


def teaches(names, twice=False):
    """Up to which level this house teaches its troops. The research counts every level of the planes twice, but for the first level of the Airstrip."""
    def of(row):
        return {own: row["teaches"][known] // (2 if twice and row["n"] > 1 else 1) for known, own in names.items() if known in row["teaches"]}
    return of


def opens(house, known):
    return ROWS[house]["opens"].get(known, 1)


FOOT = {"soldier": "soldier", "archer": "archer", "rangedcav": "rangedcav", "cavalry": "cavalry", "batteringram": "batteringram", "supplywagon": "supplywagon", "rangedsiege": "rangedsiege",
        "lightsiege": "lightsiege", "attack_heli": "attackheli", "afv": "assaultvehicle"}
DRIVE = {"machinegun": "machinegun", "commando": "commando", "heavytank": "heavytank", "bazooka": "bazooka", "armoredcar": "armoredcar", "apc": "apc", "support_heli": "supportheli", "mrl": "mrl"}
FLY = {"fighter": "fighter", "bomber": "bomber", "transport": "transport", "scout": "recon"}
TAUGHT = {own: (house, known) for house, names in (("blacksmith", FOOT), ("factory", DRIVE), ("airstrip", FLY)) for known, own in names.items()}


def skilled(row):
    """What the Barracks adds to the hitpoints and the damage of its troops from the Industrial Age on, and to the troops that only some nations have."""
    out, given = {}, row.get("skilled", {})
    for k in given:
        if k.endswith("_hp_bonus"):
            word = k[:-len("_hp_bonus")]
            troop, _, nation = word.rpartition("_")
            troop, nation = (troop, nation) if troop in FOOT and word not in FOOT else (word, "")
            out[FOOT[troop] + (":" + nation if nation else "")] = [round(given[k]), round(given[word + "_damage_bonus"])]
    return out


# ---------------------------------------------------------------- the town
# The two Houses that every town of the research has from the start are inside the Town Center here: their citizens, and the food and the gold they keep
STARTERS, HOUSEHOLD, HOME_STORE = 2, 2, 200


def core(row):
    return dict(food=int(row["MAX_FOOD"]) + STARTERS * HOME_STORE, gold=int(row["MAX_GOLD"]) + STARTERS * HOME_STORE)


building("towncenter", "Town Center", "core", 6, ["core"], "The heart of the town. Each level begins a new age.", count=ALWAYS, stores=core, aims=REACHES[None],
         teaches=lambda r: {"bunkerdefender": int(r["caravan_defender_archer_level"])} if "caravan_defender_archer_level" in r else {},  # whoever stands beside the Caravans
         flightMs=lambda r: round(next(late for n, late in reversed(research.MORE["townShots"]) if n <= r["n"]) * 1000))
for i, lv in enumerate(B[-1]["levels"]):  # raising it to level n + 1 begins age n + 1; it stands from the start
    if not i:
        lv.update(cost={}, seconds=0)
    if research.TABLES["playerLevels"][i]:
        lv["playerLevel"] = research.TABLES["playerLevels"][i]

building("house", "House", "economy", 2, info="Home of two more citizens.", count=[n - STARTERS for n in ROWS["house"]["count"]], workers=2,
         hpByAge=research.MORE["houseHealth"],
         levels=[dict(era=1, hp=research.MORE["houseHealth"][0], seconds=0, cost=dict(gold=50), citizens=HOUSEHOLD, stores=dict(food=HOME_STORE, gold=HOME_STORE))])  # as strong as its age
building("farm", "Farm", "economy", 3, info="Grows food while you are away.", produces="food", ratePerHour=lambda r: r["MAX_FOOD_RATE"], holds=lambda r: r["MAX_MINE_FOOD"], beside="mill")
building("caravan", "Caravan", "economy", 3, info="Trades along the roads and brings home gold.", produces="gold", ratePerHour=lambda r: r["MAX_GOLD_RATE"], holds=lambda r: r["MAX_CARAVAN_GOLD"])
building("oilwell", "Oil Well", "economy", 2, info="Pumps the oil that machines run on.", needs="oilrefinery", produces="oil", ratePerHour=lambda r: r["MAX_OIL_RATE"], holds=lambda r: r["MAX_MINE_OIL"],
         beside="oilrefinery")
ships = lambda house: dict(ships=lambda r: research.shipment(house, r["n"])[0], shipsFor=lambda r: dict(research.shipment(house, r["n"])[1]))
building("mill", "Mill", "economy", 3, STORE, "Raises the food you can keep.", stores=lambda r: dict(food=int(r["MAX_FOOD"])), **ships("mill"), range=0)
building("market", "Market", "economy", 3, STORE, "Raises the gold you can keep.", stores=lambda r: dict(gold=int(r["MAX_GOLD"])), **ships("market"), range=0)
building("oilrefinery", "Oil Refinery", "economy", 2, STORE, "Raises the oil you can keep.", stores=lambda r: dict(oil=int(r["MAX_OIL"])), **ships("oilrefinery"))

building("barracks", "Barracks", "army", 5, info="Trains and houses your army.", facility="barracks", skilled=skilled)
building("factory", "Factory", "army", 5, info="Builds everything that runs on oil.", needs="oilrefinery", facility="factory", teaches=teaches(DRIVE))
building("airstrip", "Airstrip", "army", 5, info="Launches everything that flies. Walls mean nothing up there.", needs="oilrefinery", facility="airstrip",
         capacity=lambda r: int(r["MAX_AIR_TROOPS"]), teaches=teaches(FLY, True))
building("waracademy", "War Academy", "army", 3, info="Prepares war tactics for battle.", facility="waracademy", capacity=lambda r: int(r["MAX_SPELLS"]))
building("blacksmith", "Blacksmith", "army", 3, info="Upgrades your troops, one kind at each place.", teaches=teaches(FOOT))
building("alliancegate", "Alliance Gate", "army", 3, info="Opens the way to an alliance. Troops donated by your allies wait here.", ruin=True, guests=lambda r: int(r["MAX_DONATE"]),
         stores=lambda r: dict(rubies=int(r["MAX_RUBIES"])))
building("commandpost", "Command Post", "army", 3, info="Holds your war loot and the plans of your War Base. Whoever destroys it gets only a small part of the loot.",
         warLoot=lambda r: int(r["MAX_FOOD"]), warOil=lambda r: int(r["MAX_OIL"]), warRubies=lambda r: int(r["MAX_RUBIES"]),
         teaches=lambda r: {"post" + k: int(r[f"defender_unique_{k}_level"]) for k in ("soldier", "archer", "cavalry")})
building("stronghold", "Stronghold", "army", 3, info="Keeps your troop tactics: small armies that wait for your call.", facility="stronghold",
         capacity=lambda r: int(r["MAX_TROOP_SPELLS"]), guestTactics=lambda r: int(r["MAX_DONATED_TROOP_SPELLS"]), flightMs=flight("stronghold"), aims=aims("stronghold"))
building("embassy", "Embassy", "army", 3, info="Here you form coalitions for a world war, paid in trade goods.", ruin=True, coalitions=lambda r: int(r["MAX_COALITIONS"]))
building("mercenarycamp", "Mercenary Camp", "army", 4, info="Armies from everywhere wait here for whoever pays them in trade goods.", facility="mercenarycamp",
         capacity=lambda r: int(r["MAX_MERCENARIES"]))
building("dronefactory", "Drone Factory", "army", 3, info="Its drone follows your attack and carries out directives. While you are away it watches over your town.", needs="oilrefinery", queue=0,
         daily=dict(directive=[1] * ERAS), giftSeconds=research.MORE["directiveChestSeconds"])

building("tower", "Tower", "defence", 3, DEFENCE, "Quick shots at one target, on the ground or in the air.", flightMs=flight("tower"), aims=aims("tower"))
building("garrison", "Garrison", "defence", 3, DEFENCE, "Sends out defenders when attackers come near.", aims=aims("garrison"), **crew("defender", "defender_soldier_level", of="garrison"))
building("catapult", "Catapult", "defence", 3, DEFENCE, "Throws loads that burst among groups. Cannot hit what stands close or flies.", flightMs=flight("catapult"), aims=aims("catapult"))
building("ballistatower", "Ballista Tower", "defence", 2, DEFENCE, "One slow, heavy shot. Made for the strongest, wasted on crowds.", flightMs=flight("ballistatower"), aims=aims("ballistatower"))
building("bunker", "Bunker", "defence", 3, DEFENCE, "Dug in deep. A tank rolls out of it when attackers come near.", aims=aims("bunker"), needs="oilrefinery", **crew("bunkertank", "defender_heavytank_level", of="bunker"))
building("stables", "Stables", "defence", 3, DEFENCE, "Heavy Cavalry waits behind its doors, and tanks when the time for horses is over.", aims=aims("stables"),
         **crew("stabledefender", "defender_cavalry_level", of="stables"))
building("redoubt", "Redoubt", "defence", 3, DEFENCE, "Strikes everybody around it at once, on the ground and in the air. Nobody lingers there.", pulses=True,
         harder={word: round(10 * percent) for word, percent in research.MORE["harder"]["redoubt"].items()})
building("rocketarsenal", "Rocket Arsenal", "defence", 3, DEFENCE, "Its Bazookas come out together, and each of them has a tank in mind.", aims=aims("rocketarsenal"), asks="opens:rocketarsenal",
         **crew("rocketdefender", "defender_bazooka_level", of="rocketarsenal"))
building("snipertower", "Sniper Tower", "defence", 2, DEFENCE, "Takes aim at whoever is farthest away. Cannot hit what stands close.", flightMs=flight("snipertower"), aims=aims("snipertower"), farthest=True)
building("airdefense", "Air Defense", "defence", 3, DEFENCE, "Tears planes out of the sky. Blind to the ground.", flightMs=flight("airdefense"), aims=aims("airdefense"))
building("missilesilo", "Missile Silo", "defence", 4, DEFENCE, "Sends a missile across the whole town, once enough attackers are worth it.", needs="oilrefinery", flightMs=1500, threat=135, warns=25)

near = lambda r: round(r["RANGE"] * 10)  # the research counts the reach of traps in hundredths of a tile
building("spiketrap", "Spike Trap", "defence", 1, TRAP, "Hidden until stepped on. Works once per attack.", range=near, splash=1600, aims=aims("spiketrap"))
building("caltrops", "Caltrops", "defence", 1, TRAP, "Small irons on a wide piece of ground. Whoever has to cross it is slow for a while.", range=near, splash=2100, slowMs=12000,
         dulls=lambda r: int(r["DAMAGE_REDUCTION"]), aims=aims("caltrops"))
building("ambushtrap", "Ambush Trap", "defence", 1, TRAP, "A cover over a pit, and defenders under it.",
         **{**crew("defender", "DEFENDER_LEVEL", 0), "range": near, "periodMs": 260, "aims": aims("ambushtrap")})
building("sambattery", "S.A.M. Battery", "defence", 1, TRAP, "Waits under a net for whatever flies over it.", range=near, flightMs=300, splash=900, aims=aims("sambattery"))
building("decoytrap", "Decoy Trap", "defence", 1, TRAP, "A tower made of cloth and air. Attackers nearby have to look at it first.", range=near, lure=6500, lureMs=9000, aims=aims("decoytrap"))
building("signalflare", "Signal Flare", "defence", 1, TRAP, "Goes up as soon as somebody touches the wire, and every defender nearby comes out.", needs="oilrefinery", range=near,
         periodMs=0, alert=13000, aims=aims("signalflare"),
         alertRate=lambda r: int(r["ATTACK_SPEED"]), alertSpeed=lambda r: int(r["MOVEMENT_SPEED"]), alertMs=lambda r: int(r["DURATION"]) * 1000)
building("claymore", "Claymore", "defence", 1, TRAP, "Clears everything on the side from which somebody came.", cone=True, range=near, splash=lambda r: thousandths(r["DAMAGE_RANGE"]), aims=aims("claymore"))
building("armoredambush", "Armored Ambush Trap", "defence", 1, TRAP, "What looked like a heap of branches has an engine.",
         **{**crew("ambushvehicle", "DEFENDER_LEVEL", 0), "range": near, "periodMs": 600, "aims": aims("armoredambush")})
building("gciradar", "GCI Radar", "defence", 1, TRAP, "Listens to the sky. Whatever it hears, drones as well, is met by Interceptor Aircraft with one missile each.", downs=True,
         **{**crew("interceptor", "DEFENDER_LEVEL", 0), "range": near, "periodMs": 600, "aims": aims("gciradar")})
building("wall", "Wall", "defence", 1, WALL, "Slows attackers and turns their path.")
building("gate", "Gate", "defence", 1, WALL, "Part of a wall that opens for your own people, and for nobody else.", opens=True)
# Three sides of a square, open towards the town: the walls of a side end at its arms. court: the free tiles, as they lie before it is turned
building("bastion", "Bastion", "defence", 4, WALL, "More stone than four walls together. Even its rubble holds attackers back.", turns=True, court=[5, 6, 9, 10, 12, 13, 14, 15], range=0)

# ---------------------------------------------------------------- where a town goes on growing
building("dock", "Dock", "economy", 5, info="Expeditions leave from here. One citizen sails, and never comes back with empty hands.", count=from_era(3))
building("parliament", "Parliament", "army", 4, info="Here the laws of your alliance come into force for your town.", needs="alliancegate", flightMs=flight("parliament"), aims=aims("parliament"),
         # they come out only if a law says so, and that is why nobody is named here; how often they do stands in the rules, with the hosts
         guardLevel=lambda r: int(r["defender_soldier_level"]), guardCount=lambda r: int(r["MAX_DEFENDERS"]), guardWave=lambda r: int(r["NUM_DEFENDERS"]))
building("library", "Library", "economy", 3, info="Finds new technologies, one after the other. Every age opens more of them.")
building("councilchambers", "Council Chambers", "economy", 3, info="Great people come by every day. Appoint the best to your council.", seats=research.FIGURES["council"]["building"]["seatsEachChamber"],
         spare=lambda r: int(r["COUNCILOR_CAPACITY"]))
building("castle", "Castle", "army", 4, info="Home of your generals. One of them rides with every attack.", flightMs=flight("castle"), aims=aims("castle"), queue=0)
building("university", "University", "economy", 3, info="Great masters teach here, each in a field of their own.")
building("museum", "Museum", "economy", 3, info="Puts artifacts together from Mysterious Fragments, and shows the best of them.", ruin=True,
         produces="fragments", ratePerHour=lambda r: r["MAX_FRAGMENT_RATE"], holds=lambda r: int(r["MAX_MUSEUM_FRAGMENT"]))
building("manufactory", "Manufactory", "army", 3, info="Makes materials, puts components together, and turns both into munitions for your troops and defenses.")
building("temple", "Temple", "economy", 3, info="Trade goods are offered here, and a blessing lies on your town for a while.")
building("storehouse", "Storehouse", "economy", 3, info="Room for trade goods, and a counter where they are sold for Crowns.")
building("vault", "Vault", "economy", 3, info="Keeps one deposit where no attacker can reach it, and pays interest.",
         vault=lambda r: int(r["vault_capacity"]), vaultOil=lambda r: int(r["vault_oil_capacity"]))
building("archive", "Archive", "economy", 3, info="Keeps everything that saves time. Every level makes it save a little more.", speeds=lambda r: int(r["archive_speedup_generic"]),
         era=lambda r: 3 if r["n"] == 1 else r["era"])  # the Iron Age is written there, but its count and its quest are of the Bronze Age

# ---------------------------------------------------------------- the land
RAMPS = research.TABLES["ramps"]
# Roads are laid at once; the levels are those of all roads together, and the price written here is that of paving them all
building("road", "Road", "economy", 1, ["yard", "road"], "Leads people to your Town Center, and they pay a toll. The more buildings lie on it, the more people come.", hp=lambda r: r["MAX_HEALTH"])
building("fruittree", "Fruit Tree", "economy", 1, ["yard"], "Send a citizen to pick it. After a while it hangs full again.", count=[3] + [4] * 17, workers=1, beside="mill", within=3,
         levels=[dict(era=1, hp=5, seconds=0, cost=dict(gold=100))])
building("goldmine", "Gold Mine", "economy", 2, ["yard"], "Send a citizen down for gold. After a while there is more.", count=[2] * ERAS, workers=1, beside="market", within=3,  # two come with the land; a third one can be bought by whoever has learned to
         levels=[dict(era=5, hp=5, seconds=0, cost=dict(food=RAMPS["GoldMine2"][0][1]))])
RISING = dict(fruittree=[price for _, price in RAMPS["fruit_tree"]], goldmine=[price for _, price in RAMPS["GoldMine2"]], road=[price for _, price in RAMPS["road"]])
# Given by events (see systems.py): they come out of the inventory, never cost anything, and are nothing to fight for
for id, name, size, info in (
        ("safehouse", "Safe House", 3, "Friends hide here, and bring trade goods with them."),
        ("petroleumreserve", "Strategic Petroleum Reserve", 5, "Fills up with oil. In an age that does not know oil yet it holds gold."),
        ("frenchconsulate", "French Consulate", 3, "Sends an army whenever you have too few of them in your Stronghold."),
        ("presentworkshop", "Present Workshop", 3, "Somebody packs presents here, day and night.")):
    building(id, name, "event", size, ["yard"], info, count=[0] * ERAS, levels=[dict(era=1, hp=5, seconds=0, cost={})])

# ---------------------------------------------------------------- wonders
# In five stages, each of them for a fifth of the price and the full time; only the last one gives anything. What it gives is that of the research.
# Behind the slash: how much more it is once Heritage has been learned, a tenth of it or one more
WONDERS = {
    "pyramids": ("Pyramids", "Built to outlast everyone who carried a stone.", "rate:food 20/2"),
    "stonehenge": ("Stonehenge", "A ring of stones that knows what time of year it is.", "connected:toll 100/10, rate:gold 20/2"),
    "acropolis": ("Acropolis", "Here people argue until they agree.", "guard:hp:all 15/1, pace:guards 20/2"),
    "hanginggardens": ("Hanging Gardens", "A garden that climbs, terrace after terrace.", "time:gather 50/5, time:regrow 20/2, yield:gather 20/2"),
    "colosseum": ("Colosseum", "A round of seats, and a floor for those who dare.", "guards:colosseum 8"),
    "terracottaarmy": ("Terra Cotta Army", "Thousands of soldiers, and not one of them moves.", "strength:barracks 20/2, strength:castle 20/2"),
    "notredame": ("Notre Dame", "When the great bell rings, everyone knows what to do.", "cost:library 10/1, study:troops 10/1"),
    "forbiddencity": ("Forbidden City", "Nine gates, and a room nobody has seen.", "more:stores 10000/1000"),
    "angkorwat": ("Angkor Wat", "The forest and the towers hold each other up.", ""),
    "tajmahal": ("Taj Mahal", "White in the morning, golden in the evening.", "loot 2/1"),
    "tikal": ("Temple of Tikal", "A stair above the trees, and a drum that carries for miles.", "more:goods 2/1, refund 3/1"),
    "versailles": ("Versailles", "Seventeen mirrors to a wall, and a queue for each.", "hp:ground 10/1, guard:hp:ground 10/1"),
    "statueofliberty": ("Statue of Liberty", "She stands at the harbor and keeps the light on.", "damage:airstrip 20/2"),
    "kremlin": ("Kremlin", "Bright roofs over very thick walls.", "strength:walls 20/2, guards:towncenter 2/1"),
    "eiffeltower": ("Eiffel Tower", "All rivets and air. People come from far away to see it.", "more:vault 200000/20000"),
    "brandenburggate": ("Brandenburg Gate", "Every machine rolls through it once.", "damage:factory 20/2"),
    "operahouse": ("Sydney Opera House", "They sing in there, and the harbor listens.", "voyage:time 20"),
    "pentagon": ("The Pentagon", "More corridors than anyone can walk in a day. One of your generals can defend the town from here: you say who in the Castle.", "training:airstrip 20"),
    "spaceneedle": ("Space Needle", "A room on a very tall leg, and the whole city turns around it.", "university:time 10"),
    "unitednations": ("United Nations", "Every nation has a chair here, and a complaint.", ""),
    "unisphere": ("Unisphere", "The whole world, and the wind blows through it.", ""),
    "verylargearray": ("Very Large Array", "A row of ears, all turned to the same silence. Once a week it sends a speed-up.", "rally:seconds 5"),
    "lotustemple": ("Lotus Temple", "Open to everybody, and always quiet.", ""),
    "spaceshuttle": ("Space Shuttle", "It has left many times, and come back with better questions.", ""),
    "taipei101": ("Taipei 101", "It sways, so it does not fall. Every day it sends a chest.", "rate:oil 20"),
    "burjalarab": ("Burj Al Arab", "A sail of glass that never leaves the harbor.", "guards:burjalarab 6, perhouse:time 1"),
    "hermitage": ("Hermitage Museum", "Opens one more exhibit in both halls of your Museum, for artifacts of any type but Mythical, and sends a Museum Resource Chest every few hours.", ""),
    "stadiumaustralia": ("Stadium Australia", "Everybody runs here, nobody runs away. Every few hours it sends National Trade Goods.", "law:luck:2 10"),
}


# What reaches only so many tiles around the wonder, see Growth.reaches
NEAR = dict(pyramids={"rate:food": 8}, acropolis={"pace:guards": 10}, hanginggardens={"time:gather": 8, "time:regrow": 8, "yield:gather": 8},
            terracottaarmy={"strength:barracks": 8, "strength:castle": 8}, kremlin={"strength:walls": 12}, taipei101={"rate:oil": 8}, burjalarab={"perhouse:time": 8})
GIFTS = research.MORE["wonders"]


def by_age(rows):
    """One value for each age. Whoever is younger than the first row has what it says."""
    rows = {int(e): n for e, n in rows.items()}
    return [rows[max([e for e in rows if e <= era] or [min(rows)])] for era in range(1, ERAS + 1)]


GIFT_SECONDS = 82800
always = lambda n: [n] * ERAS
# What a wonder lends to every battle, what it does around it when the town is attacked, and what can be fetched from it once a day. All of it from the research
DOES = dict(
    colosseum=dict(power="w-gladiator"), terracottaarmy=dict(power="w-terracotta"), brandenburggate=dict(power="w-blitzkrieg"), spaceshuttle=dict(power="w-satellites"),
    # chests: how often they come is from the research, what is in them is Astra's own
    verylargearray=dict(daily={"s-any-1440": always(1)}, giftSeconds=7 * DAY), taipei101=dict(daily={"s-any-60": always(1), "goods": always(1)}, giftSeconds=DAY),
    stadiumaustralia=dict(daily=dict(national=always(1)), giftSeconds=6 * HOUR),
    versailles=dict(stalls=GIFTS["versailles"]["SLOW"], stallReach=GIFTS["versailles"]["RANGE"] * 1000),
    angkorwat=dict(tends=by_age(GIFTS["angkorwat"]["wonder_heal"]), tendReach=GIFTS["angkorwat"]["RANGE"] * 1000, tendMs=GIFTS["angkorwat"]["wonder_battle_pulse"] * 1000,
                   daily=dict(goods=by_age(GIFTS["angkorwat"]["COLLECTIBLE"]))),
    notredame=dict(daily=dict(gold=by_age(GIFTS["notredame"]["GOLD"]))), forbiddencity=dict(daily=dict(food=by_age(GIFTS["forbiddencity"]["FOOD"]))),
    statueofliberty=dict(daily=dict(oil=by_age(GIFTS["statueofliberty"]["OIL"]))), unitednations=dict(daily=dict(national=by_age(GIFTS["unitednations"]["COALITION"])), avengers=[dict(d, unit=d["unit"].replace("defender_unique_", "post")) for d in research.MORE["delegates"]]),
    eiffeltower=dict(truceHours=next(t["length"] for t in research.FIGURES["trade"]["treaties"] if t["id"] == "treaty_eiffel_tower"), truceDays=7),
    unisphere=dict(daily=dict(rubies=always(GIFTS["unisphere"]["RUBIES"]["least"])), dailyMore=GIFTS["unisphere"]["RUBIES"]["most"] - GIFTS["unisphere"]["RUBIES"]["least"]), tajmahal=dict(daily=dict(mercenary=always(GIFTS["tajmahal"]["mercenary"]))), lotustemple=dict(daily=dict(bloom=always(GIFTS["lotustemple"]["wonder_temp_bonus"] // 60))), spaceneedle=dict(daily=dict(wonders=always(1)), giftSeconds=7 * 24 * 3600))


def given(text, near={}):
    out = []
    for word in filter(None, text.split(", ")):
        kind, *_, amount = word.split()
        amount, _, more = amount.partition("/")
        out.append(dict(kind=kind, amount=int(amount), **(dict(more=int(more)) if more else {}), **(dict(near=near[kind]) if kind in near else {})))
    return out


for id, (name, info, text) in WONDERS.items():
    w = research.TABLES["wonders"][id]
    stage = dict(era=w["era"], hp=w["hp"][w["era"] - 1], seconds=w["seconds"], cost=dict(food=w["price"] // w["stages"]), xp=w["xp"] // w["stages"])
    building(id, name, "wonder", 5, info=info, hpByAge=w["hp"], count=from_era(w["era"]), workers=w["crew"], levels=[dict(stage, cost=dict(stage["cost"])) for _ in range(w["stages"])], group=w["era"],
             gives=given(text, NEAR.get(id, {})), **(dict(giftSeconds=GIFT_SECONDS) if "daily" in DOES.get(id, {}) else {}) | DOES.get(id, {}))
    B[-1]["traits"] = w["tags"]


def top(id, era):
    """The last level of this building that somebody in this age can have; 0 if there is none."""
    return sum(lv["era"] <= era for lv in next(b for b in B if b["id"] == id)["levels"])
