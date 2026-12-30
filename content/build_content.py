#!/usr/bin/env python3
"""Single source of Astra's game data. Writes astra-content.json for server and client.

Names and numbers are those of the research: tables.json and figures.json hold what was read out of it (see tools/research_tables.py and tools/research_figures.py),
and research.py hands them to everybody here. Nothing of that is changed on the way. Layouts, descriptions and whatever the research says nothing about are Astra's own.
buildings.py has every building and wonder, people.py everybody who fights, arms.py war tactics and directives, library.py and university.py what is learned, gives.py and
effects.py what all that does. The laws, expeditions, coalitions, daily goals, events and seasons are in systems.py, the campaign is in campaign.py, land.py has the living
town, and manufactory.py, museum.py and council.py what their names say.

    python3 content/build_content.py            # validate and write everywhere it is used
    python3 content/build_content.py --check    # validate, fail if generated files are stale
"""
import hashlib
import functools
import json
import pathlib
import random
import sys
from types import SimpleNamespace

import agequests
import arms
import buildings
import campaign
import council
import effects
import encyclopedia
import land
import languages
import library
import manufactory as workshop
import museum as exhibits
import people
import research
import systems
import university

ROOT = pathlib.Path(__file__).resolve().parent.parent
TARGETS = [
    ROOT / "content/astra-content.json",
    ROOT / "server/core/src/main/resources/astra-content.json",
    ROOT / "client/Assets/Astra/Resources/astra-content.json",
]
AGES = ["Dawn", "Stone", "Bronze", "Iron", "Classical", "Medieval", "Gunpowder", "Enlightenment", "Industrial", "Global", "Atomic", "Cold War",
        "Space", "Digital", "Information", "Drone", "Automation", "Robotics"]
GRID, MARGIN, PLOT, ERAS = 60, 3, 6, len(AGES)
MIDDLE, LAID, ACROSS = 27, 54, 9  # the ground was 54 tiles wide once: what stands on it is still laid out around its middle
CITIZENS = buildings.STARTERS * buildings.HOUSEHOLD  # who live in every town from the start, those of the first Houses among them
MIN, HOUR = 60, 3600
OIL = 8  # oil comes with the Enlightenment Age; nothing before asks for it
TABLES, FIGURES = research.TABLES, research.FIGURES


def nice(v):
    """Round to two significant digits so prices read well. Only for what is Astra's own."""
    v = int(v)
    if v < 100:
        return max(5, v // 5 * 5) if v else 0
    p = 10 ** (len(str(v)) - 2)
    return (v + p // 2) // p * p


def cost(**kw):
    return {k: v for k, v in kw.items() if v}


B, BY = buildings.B, {b["id"]: b for b in buildings.B}
U, COMMANDERS = people.U, people.COMMANDERS
# what a town of that age is worth to an attacker: never more than a raid may take from a player
LOOT = research.LOOT_MOST
GLOW = research.OIL_MOST
FIELD = [next(lv["ratePerHour"] for lv in reversed(BY["farm"]["levels"]) if lv["era"] <= max(e, 3)) for e in range(1, ERAS + 1)]  # what one Farm brings in an hour, at its best

LADDERS = []  # what the levels of something ask for: many technologies and skills ask for the same


def ladder(steps):
    if steps not in LADDERS:
        LADDERS.append(steps)
    return LADDERS.index(steps)


arms.tactics(ladder)
I, drones = arms.I + systems.armies(), arms.drones(ladder)
DIRECTIVES = drones["directives"]


def works(era):
    """Everything a town can build or raise in this age, as building, level and how often: one of the wonders, and the Town Center for the next age."""
    seen = set()
    for b in B:
        group = b.get("group", 0)
        if group and group in seen:
            continue
        seen.add(group)
        most, before = b["maxByEra"][era - 1], b["maxByEra"][era - 2] if era > 1 else 0
        if "road" in b["tags"]:  # all of them are paved with one job
            most, before = 1, 1
        for lv in b["levels"]:
            yield b, lv, most if lv["era"] == era else most - before if lv["era"] < era else 0


def busy(era):
    """How many days everything of this age keeps all citizens of a town busy."""
    crew = CITIZENS + 2 * BY["house"]["maxByEra"][era - 1]
    return sum(lv["seconds"] * n * lv.get("workers", b["workers"]) for b, lv, n in works(era)) / crew / (24 * HOUR)


# 100 XP lead to the second player level and every further step takes 105 more
LEVEL_XP, LEVEL_XP_MORE = 100, 105


def xp_for(level):
    return (level - 1) * LEVEL_XP + (level - 1) * (level - 2) // 2 * LEVEL_XP_MORE if level else 0


# ---------------------------------------------------------------- nations
N = []
# kind of bonus -> what it changes; the sign says which way is good for the player
BONUSES = {"back:building": +1, "capacity": +1, "citizens": +1, "shield": +1, "loot": +1, "training": -1, "victory": +1, "stolen": +1}


# what a nation may give beside its bonus: kinds of growth, and those that only nations have. The words and what they mean are in VillageRules.
GIFTS = {"free:building", "guards:towncenter", "room:mercenarycamp", "towncenter:cannon", "guests", "rally:sooner", "rally:stays", "room:waracademy"}


def gift(kind, amount, info, more=0, every=0, most=0):
    """more: so much is added after every so many ages, up to most. {0} in the text is the amount in the age of the town."""
    return dict(kind=kind, amount=amount, more=more, every=every, most=most, info=info)


def nation(id, name, info, bonus, percent, bonus_info, base, unit_info, gifts=()):
    """base: whom its own troops replace, from the Iron Age on."""
    N.append(dict(id=id, name=name, info=info, bonus=bonus, percent=percent, bonusInfo=bonus_info, gifts=list(gifts), special=people.special(id, base, unit_info)))


nation("greece", "Greeks", "They build once, and they build it right.",
       "back:building", 5, "When a building is finished, 5% of its food, gold and oil comes back.",
       "cavalry", "Heavy Cavalry that has fought side by side for years. Tougher, and hits harder.",
       gifts=[gift("free:building", 15, "Building, research and the recovery of your Generals are free in their last {0} minutes. Each age adds to them.", more=5, every=1)])
nation("rome", "Romans", "A people of lists, ranks and straight roads.",
       "capacity", 10, "Your Barracks hold 10% more troops.",
       "soldier", "Heavy Infantry that stands like a wall, and is very hard to move.")
nation("china", "Chinese", "Many hands, and all of them know what to do.",
       "citizens", 1, "One citizen more than anybody else.",
       "archer", "Ranged Infantry with the quickest hands of all. Shoots twice before others have shot once.",
       gifts=[gift("guards:towncenter", 4, "{0} more defenders come out of your Town Center. Every age adds to them.", more=1, every=1),
              gift("room:mercenarycamp", 6, "Your Mercenary Camp has room for {0} more.")])
nation("japan", "Japanese", "They train at dusk, when the light is honest.",
       "shield", 25, "Your peace treaties last 25% longer.",
       "soldier", "Heavy Infantry without one wasted step. Every strike goes deeper.",
       gifts=[gift("towncenter:cannon", 100, "Your Town Center shoots at attackers like a Tower.")])
nation("england", "British", "They know the way to every harbor, and what lies in it.",
       "loot", 15, "Battles bring 15% more loot.",
       "archer", "Ranged Infantry with a long reach. Hits from further off than most towers expect.")
nation("france", "French", "Always the first on the field, and always in good order.",
       "training", -20, "Training troops takes 20% less time.",
       "cavalry", "Heavy Cavalry that hates to wait. Takes more, and gives more back.",
       gifts=[gift("guests", 3, "Room for {0} more donated troops. It grows with the ages.", more=3, every=3, most=6)])
nation("germany", "Germans", "They practice until it works, and then once more.",
       "victory", 15, "After a battle won, your army strikes 15% harder until you lose one.",
       "soldier", "Heavy Infantry that wastes no strength. Each blow counts.",
       gifts=[gift("rally:sooner", 5, "You can call to the next Rally {0} seconds sooner."),
              gift("rally:stays", 3, "A Rally works for {0} seconds more after your troops have arrived.")])
nation("korea", "Koreans", "Nobody has seen their stores. They say there are none.",
       "stolen", 10, "After an attack on your town, 10% of the stolen loot comes back.",
       "archer", "Ranged Infantry that needs one shot where others need two.",
       gifts=[gift("room:waracademy", 1, "Your War Academy has room for {0} more tactic.")])

# ---------------------------------------------------------------- layouts (campaigns, barbarian towns)
# From a certain age on some buildings are called something else, as in the research
for id, names in dict(towncenter={10: "City Center"}, blacksmith={8: "Armory"}, dock={8: "Anchorage", 10: "Shipyard"}, castle={9: "Fort"}, catapult={8: "Mortar"},
                      ballistatower={8: "Cannon Tower", 10: "Anti-Tank Gun"}, stables={11: "Tank Depot"}, redoubt={10: "Machine Gun"},
                      spiketrap={10: "Landmine"}, caltrops={9: "Barbed Wire"}).items():
    BY[id]["later"] = [dict(level=1 + sum(lv["era"] < era for lv in BY[id]["levels"]), name=name) for era, name in names.items()]


class Layout:
    def __init__(self, seed):
        self.rng, self.items, self.used = random.Random(seed), [], set()

    def fits(self, size, x, y):
        cells = {(i, j) for i in range(x, x + size) for j in range(y, y + size)}
        inside = MARGIN <= x and MARGIN <= y and x + size <= LAID - MARGIN and y + size <= LAID - MARGIN
        return inside and not cells & self.used, cells

    def put(self, type_, level, x, y, turn=0, outpost=""):
        ok, cells = self.fits(BY[type_]["size"], x, y)
        if ok:
            self.used |= cells
            self.items.append(dict(dict(type=type_, level=level, x=x, y=y), **(dict(turn=turn) if turn else {}), **(dict(outpost=outpost) if outpost else {})))
        return ok

    def scatter(self, type_, level, count, near, far, outpost=""):
        """Place around the centre, between two ring distances; keeps one free lane around each."""
        size, placed, tries = BY[type_]["size"], 0, 0
        while placed < count and tries < 9000:
            tries += 1
            wide = tries // 1500  # no room in the ring: look a little farther out
            x, y = self.rng.randrange(MARGIN, LAID - MARGIN), self.rng.randrange(MARGIN, LAID - MARGIN)
            d = max(abs(x + size / 2 - MIDDLE), abs(y + size / 2 - MIDDLE))
            ring = {(i, j) for i in range(x - 1, x + size + 1) for j in range(y - 1, y + size + 1)}
            if near <= d <= far + 2 * wide and not ring & self.used and self.put(type_, level, x, y, outpost=outpost):
                placed += 1
        assert placed == count, f"layout: could not place {count} x {type_}"

    def bastions(self, half, level, many):
        """They stand out of the sides of a ring: one on each side, and from the fifth on a second one; the wall meets the ends of their arms."""
        lo, hi = MIDDLE - half, MIDDLE + half - 1
        for k in range(many):
            both, turn = many > 4 + k % 4, k % 4
            along = lo + round((hi - lo + 1) * ((.27 if k < 4 else .73) if both else .5)) - 2
            x, y = ((along, lo - 2), (hi - 1, along), (along, hi - 1), (lo - 2, along))[turn]
            self.put("bastion", level, x, y, turn)

    def wall_ring(self, half, walls, gates, gaps=0):
        """One ring of walls. walls and gates: the levels of all that are left to be placed; what stands is taken out of them. Gates stand in all openings but one."""
        lo, hi = MIDDLE - half, MIDDLE + half - 1
        ring = sorted([(x, y) for x in range(lo, hi + 1) for y in (lo, hi)] + [(x, y) for y in range(lo + 1, hi) for x in (lo, hi)])
        ring = [p for p in ring if p not in self.used]
        skip = self.rng.sample(range(len(ring)), gaps)
        doors = skip[1:]
        for k, (x, y) in enumerate(ring):
            if k in doors and gates:
                self.put("gate", gates.pop(), x, y)
            elif k not in skip and walls and self.put("wall", walls[-1], x, y):
                walls.pop()


def reached(id, era):
    """The level a building can have in that age, 0 if there is none yet."""
    return sum(lv["era"] <= era for lv in BY[id]["levels"])


def called(id, level):
    """The name of a building at that level."""
    return next((x["name"] for x in reversed(BY[id].get("later", [])) if x["level"] <= level), BY[id]["name"])


def top(unit, era):
    """The level troops can have in that age, with a Blacksmith that is up to date."""
    return people.top(unit, era)


def town(seed, era, plan, walls=0, wall_level=1, half=7):
    lay = Layout(seed)
    lay.put("towncenter", era, MIDDLE - 3, MIDDLE - 3)
    if walls:
        lay.bastions(half, reached("bastion", era), BY["bastion"]["maxByEra"][era - 1])
        lay.wall_ring(half, [wall_level] * walls, [reached("gate", era)] * min(2, BY["gate"]["maxByEra"][era - 1]), gaps=3)
    for type_, level, count, near, far in plan:
        lay.scatter(type_, level, count, near, far)
    return lay.items


IN, OUT = (3, 6), (9, 15)


def era_plan(era):
    """What a town of that age has, more or less: all its defences, and enough of the rest to be worth a visit."""
    if era > 5:
        return late_plan(era)
    p = [("tower", reached("tower", era), BY["tower"]["maxByEra"][era - 1], 3, 8 + era)]
    if era >= 3:
        p += [("garrison", reached("garrison", era), 1 + (era >= 4), 5, 11)]
    if era >= 4:
        p += [("catapult", reached("catapult", era), [1, 3][era - 4], 3, 6 + era), ("caltrops", reached("caltrops", era), era - 3, 7, 12)]
    if era >= 5:
        p += [("stables", reached("stables", era), 1, 5, 11), ("ballistatower", reached("ballistatower", era), 2, 3, 6 + era)]
    p += [("mill", reached("mill", era), 1 + (era >= 4), 3, 14), ("market", reached("market", era), 1 + (era >= 4), 3, 14)]
    if era >= 3:
        p += [("spiketrap", reached("spiketrap", era), 2, 7, 12)]
    p += [("farm", reached("farm", era), min(3, era + 1), *OUT), ("caravan", reached("caravan", era), min(3, era + 1), *OUT),
          ("barracks", reached("barracks", era), 1, *OUT)]
    return [(id, level, min(count, BY[id]["maxByEra"][era - 1]), near, far) for id, level, count, near, far in p if level]


def late_plan(era):
    p = []
    for id, near, far in (("missilesilo", 3, 9), ("ballistatower", 3, 10), ("bunker", 6, 14), ("catapult", 3, 11), ("airdefense", 4, 14), ("snipertower", 3, 11),
                          ("garrison", 5, 15), ("redoubt", 4, 13), ("stables", 4, 14), ("rocketarsenal", 4, 14), ("tower", 3, 16), ("dronefactory", 4, 14), ("oilrefinery", 3, 13), ("mill", 3, 16), ("market", 3, 16),
                          ("factory", 9, 18), ("airstrip", 9, 18), ("barracks", 10, 20), ("waracademy", 6, 18), ("blacksmith", 6, 18),
                          ("spiketrap", 7, 15), ("caltrops", 7, 15), ("ambushtrap", 6, 14), ("signalflare", 7, 16), ("sambattery", 5, 14), ("claymore", 7, 15),
                          ("decoytrap", 7, 16), ("gciradar", 5, 14), ("armoredambush", 6, 14), ("oilwell", 11, 21), ("farm", 11, 21), ("caravan", 11, 21)):
        b = BY[id]
        count, level = b["maxByEra"][era - 1], reached(id, era)
        # a little less than a player could have, unless it is one of the stronger ones: barbarians have been away for a while
        count = {"farm": 5, "caravan": 5, "oilwell": 3, "mill": 3, "market": 3, "barracks": 2}.get(id, count)
        count = min(count, b["maxByEra"][era - 1])
        if count:
            p.append((id, max(1, level - (id not in ("farm", "caravan", "barracks", "mill", "market"))), count, near, far))
    return p


def weathered(era, k):
    """The same, as barbarians have it: they have been away for a while. What shoots, hides or sends out defenders is of an earlier age, and there is less of it.
    The research does not know these towns; they are made so that a full army without a general, tactics or anything learned brings home more than half of one.
    The second town of an age is the harder one."""
    # ages, and how much of what a player could have. In the last ages defences grow faster than troops who have learned nothing
    back, share = 3 + (era >= 12) + (era >= 15) + (era >= 17), .6 if era < 12 else .5 if era < 15 else .4
    if era < 4:
        return era_plan(era)
    out = []
    for id, level, count, near, far in era_plan(era):
        if BY[id]["category"] in ("defence", "trap"):
            level, count = max(1, reached(id, max(1, era - back + k))), max(1, round(count * min(1, share + .1 * k)))
        out.append((id, level, count, near, far))
    return out


# where the buildings of a stop stand: what is worth something near the middle, defences around it, and what the town lives on farther out
NEAR = dict.fromkeys(("mill", "market", "vault", "temple"), (3, 9))
WIDE = dict.fromkeys(("farm", "caravan", "house", "barracks", "blacksmith", "library", "waracademy", "mercenarycamp"), (7, 19))
RINGS = [(7,), (9,), (11,), (13,), (15,), (7, 14), (8, 16), (9, 18), (8, 15, 22)]  # half the width of the rings of walls: the first ones that are long enough


def stop(seed, there):
    """The town at a stop of the campaign: everything that stands there in the research, at the same levels."""
    lay = Layout(seed)
    many = lambda id: sorted(level for (level, _), n in there.get(id, {}).items() for _ in range(n))
    (level, outpost), = there["towncenter"]
    lay.put("towncenter", level, MIDDLE - 3, MIDDLE - 3, outpost=outpost)
    walls, gates = many("wall"), many("gate")
    rings = next(r for r in RINGS if sum(8 * half - 7 for half in r) - len(gates) >= len(walls)) if walls else ()
    for k, half in enumerate(rings):  # the best walls stand on the inside
        lay.wall_ring(half, walls, gates, gaps=1 + -(-len(gates) // (len(rings) - k)))
    for id in sorted(there, key=lambda id: (-BY[id]["size"], id)):
        if id not in ("towncenter", "wall", "gate"):
            for (level, outpost), count in sorted(there[id].items(), reverse=True):
                lay.scatter(id, level, count, *NEAR.get(id, WIDE.get(id, (4, 15))), outpost)
    assert not walls and not gates, f"no room for {len(walls)} walls and {len(gates)} gates"
    return lay.items


missions, WHOLE = [], campaign.crowns()
for m in campaign.stops():
    k = len(missions)
    seed = 101 + k + (1000 if m["id"] == "capital-of-wei" else 0)  # with the usual one its wonder leaves no room for the Vault
    missions.append(dict(id=m["id"], name=m["name"], campaign=m["campaign"], era=m["era"], nation=m["nation"], text=m["text"], layout=stop(seed, m["there"]), loot=m["loot"],
                         mapReward=WHOLE[m["campaign"]], requires=campaign.before(m["id"])))

# Always-available opponents when no player fits the search (research declaration D16.2).
BARBARIANS = ["Knossos", "Ashkelon", "Sidon", "Cyrene", "Babylon", "Massalia", "Carthage", "Ostia", "Constantinople", "Quanzhou", "Kilwa", "Sunda Kelapa",
              "Muscat", "Goa", "Zanzibar", "La Rochelle", "Baltimore", "Rangoon", "Kiel", "Kure", "Halifax", "Karachi", "Helsinki", "Novorossiysk",
              "Busan", "Dubrovnik", "Berlin", "Tulum", "Naples", "Fukuoka", "Milan", "Warsaw", "Nuuk", "Toamasina", "San Antonio", "Bangkok"]
bots = [dict(id=f"barbarian-{e}-{k}", name=BARBARIANS[((e - 1) * 2 + k) % len(BARBARIANS)], era=e,
             layout=town(200 + e * 10 + k, e, weathered(e, k), 0 if e < 3 else 40 + 4 * min(e, 14), max(1, reached("wall", e) - 1),
                         min(7 + k + (e >= 4) + (e >= 8) + (e >= 12), 11)),
             loot=cost(food=nice(LOOT[e - 1]), gold=nice(LOOT[e - 1]), oil=nice(GLOW[e - 1])))
        for e in range(1, ERAS + 1) for k in range(2)]
for bot in bots:  # whoever is met by chance has nothing that a player of the same age could not have
    for id in {p["type"] for p in bot["layout"]}:
        b, own = BY[id], [p["level"] for p in bot["layout"] if p["type"] == id]
        assert len(own) <= b["maxByEra"][bot["era"] - 1], f"{bot['id']}: {len(own)} x {id}"
        assert max(own) <= sum(1 for lv in b["levels"] if lv["era"] <= bot["era"]), f"{bot['id']}: level {max(own)} of {id}"

# ---------------------------------------------------------------- quests (the first ones are the guide rail)
# Every quest is done once. The first stores are as full as the research has them, so the first gifts are small: they must find room. What begins anew every day is in systems.py.
quests = []


def quest(id, text, stat, target, reward, era=1, guide=False, **more):
    """text may have gaps: {0} for what it is about, {1} for the number and {2} for the level. main: told as the story of an age, one after the other."""
    quests.append(dict(dict(id=id, name="", step=0, text=text, stat=stat, target=target, level=0, about="", of="", reward=reward, items={}, era=era, guide=guide,
                            main=guide, follows="", says=""), **more))


quest("g-house", "Build a House", "built:house", 1, dict(gold=15), guide=True)
quest("g-barracks", "Build a Barracks", "built:barracks", 1, dict(food=50), guide=True)
quest("g-train", "Train 8 troops", "trained", 8, dict(food=50), guide=True)
quest("g-tower", "Build a Tower", "built:tower", 1, dict(food=30), guide=True)
quest("g-assyria", "Win your first star in the campaign", "campaignStars", 1, dict(gold=25), guide=True)
quest("g-land", "Clear a piece of land", "land", 1, dict(gold=30), guide=True)
# the first Gold Mine lies on that piece
quest("g-collect", "Send a citizen into the Gold Mine", "gathered", 1, dict(food=10, gold=10), guide=True)
quest("g-era2", "Upgrade the Town Center to level 2", "level:towncenter", 2, dict(food=20, gold=100, crowns=10), guide=True)
quest("stars-10", "Earn 10 campaign stars", "campaignStars", 10, dict(food=1500, gold=1500), 2)
quest("era3", "Upgrade the Town Center to level 3", "level:towncenter", 3, dict(food=2000, gold=2000, crowns=10), 2)
quest("walls-20", "Build 20 Walls", "built:wall", 20, dict(gold=1200), 3)
quest("g-dock", "Build a Dock", "built:dock", 1, dict(food=4000, gold=4000), 3)
quest("sail-1", "Bring home your first expedition", "sailed", 1, dict(crowns=10), 3)
quest("train-200", "Train 200 troops", "trained", 200, dict(food=6000), 3)
quest("raids-3", "Win 3 battles against other towns", "raidsWon", 3, dict(food=4000, gold=4000, crowns=5), 3)
quest("era4", "Upgrade the Town Center to level 4", "level:towncenter", 4, dict(food=8000, gold=8000, crowns=10), 3)
quest("nation", "Choose a nation", "nation", 1, dict(food=9000, gold=9000), 4)
quest("alliance-in", "Join an alliance, or create one", "joined", 1, dict(food=9000, gold=9000), 4)  # the Crowns come with the alliance itself: firstGift
quest("raids-15", "Win 15 battles against other towns", "raidsWon", 15, dict(gold=12000, crowns=10), 4)
quest("laws-1", "Contribute to a law", "contributed", 1, dict(food=9000, gold=9000, crowns=10), 4)
quest("stars-30", "Earn 30 campaign stars", "campaignStars", 30, dict(food=15000, gold=15000), 4)
quest("war-1", "Win a star in a World War", "warStars", 1, dict(food=20000, gold=20000, crowns=15), 5)
for e in range(5, ERAS + 1):
    quest(f"era{e}", f"Upgrade the Town Center to level {e}", "level:towncenter", e,
          cost(food=nice(LOOT[e - 2] * 1.5), gold=nice(LOOT[e - 2] * 1.5), oil=nice(GLOW[e - 2] * 1.5), crowns=10 + 5 * (e // 5)), e - 1)
for stars, e in ((75, 4), (150, 5), (225, 6), (5 * len(missions), 6)):
    quest(f"stars-{stars}", f"Earn {stars} campaign stars", "campaignStars", stars,
          cost(food=nice(LOOT[e - 1] * 3), gold=nice(LOOT[e - 1] * 3), oil=nice(GLOW[e - 1] * 3), crowns=20 + 5 * (e // 4)), e)
for id, text, stat, target, e in (("wonder-1", "Build your first wonder", "wonders", 1, 3), ("lesson-1", "Finish a technology in the Library", "learned", 1, 5),
                                  ("table-1", "Appoint a councilor", "seated", 1, 5), ("committee-1", "Form a Committee", "committees", 1, 5), ("general-1", "Recruit a general", "drilled", 1, 6),
                                  ("embassy-1", "Form a coalition", "allied", 1, 6), ("find-1", "Craft an artifact", "unearthed", 1, 7),
                                  ("munition-1", "Make a munition", "forged", 1, 9),
                                  ("camp-1", "Build a Mercenary Camp", "built:mercenarycamp", 1, 3), ("commander-1", "Recruit a commander", "commanded", 1, 6)):
    quest(id, text, stat, target, dict(food=nice(LOOT[e - 1] * 1.5), gold=nice(LOOT[e - 1] * 1.5), crowns=5), e)

land.quests(quest, SimpleNamespace(nice=nice, cost=cost, LOOT=LOOT))

# ---------------------------------------------------------------- what is not kept in stores
GOODS = [("cider", "Cider"), ("diamonds", "Diamonds"), ("metal", "Metal"), ("leather", "Leather"), ("fur", "Fur"), ("tea", "Tea"), ("timber", "Timber"),
         ("cheese", "Cheese"), ("salt", "Salt"), ("scrolls", "Scrolls"), ("silk", "Silk"), ("porcelain", "Porcelain"), ("marble", "Marble")]
currencies = [dict(id=i, name=n, good=False) for i, n in (("crowns", "Crowns"), ("rubies", "Rubies"), ("supplies", "Supplies"), ("researchers", "Researchers"), ("benefactors", "Benefactors"),
                                                             ("blueprints", "Blueprints"), ("sapphires", "Sapphires"))] \
             + [dict(id=i, name=n, good=True) for i, n in GOODS] + [dict(id=i, name=n, good=False) for i, n in workshop.names()]

# ---------------------------------------------------------------- rivals: leagues, alliances, world war
# how many Medals each of them asks for is Astra's own: the research does not say
leagues = [dict(id=i, name=x["name"], rating=r, bonus=systems.bonus(i), boat=systems.boat(i)) for i, (x, r) in enumerate(zip(systems.LEAGUES,
    [0, 1050, 1100, 1150, 1225, 1300, 1375, 1450, 1550, 1650, 1750, 1850, 1975, 2100, 2250, 2400, 2600, 2800]), 1)]
# what a perk changes: warX only in a world war; toll is what the roads bring; guestEra: donated troops are at least of that age;
# plunder: so many trade goods at least if a battle with all stars brings any
PERKS = {"toll", "guests", "refund", "guestEra", "plunder", "rubies", "coalitionArms", "generalRally", "warStrength", "warGuard", "warArms", "warReward", "warRally",
         "warPace", "warMore", "warMercenaries", "warHealing"}
perks = [dict(level=i, name=n, kind=k, amount=a, info=t) for i, (n, k, a, t) in enumerate([
    ("Trade Agreements", "toll", 20, "Your roads bring and hold 20% more toll"), ("Operations Research", "warStrength", 10, "Buildings of your War Base are 10% stronger"),
    ("Soldier Exchange Program", "guests", 3, "Room for 3 more donated troops"), ("Industrial Age Promotion", "guestEra", 9, "Donated troops fight at least as in the Industrial Age"),
    ("Allied Plunder", "plunder", 3, "If a five-star battle brings you trade goods, there are at least 3"), ("War Bonds", "refund", 25, "Donating troops costs 25% less"),
    ("Coordinated Offensive", "warArms", 10, "Your army is 10% stronger in a World War"), ("Their Finest Hour", "warGuard", 10, "Defenders of your War Base are 10% stronger"),
    ("Lend-Lease Program", "refund", 25, "Donating troops costs another 25% less"), ("Global Age Promotion", "guestEra", 1, "Donated troops fight at least as in the Global Age"),
    ("North Atlantic Treaty Organization", "coalitionArms", 20, "Coalition troops are 20% stronger"), ("Colonial Liberation", "warReward", 30, "30% more war loot"),
    ("Berlin Wall", "warStrength", 5, "Buildings of your War Base are another 5% stronger"), ("Glasnost", "rubies", 15, "15% more Rubies"),
    ("Atomic Age Promotion", "guestEra", 1, "Donated troops fight at least as in the Atomic Age"), ("Laying Plans", "warRally", 10, "You can call a Rally 10% sooner in a World War"),
    ("Soldiers of Fortune", "warMercenaries", 10, "Your mercenaries are 10% stronger in a World War"), ("Tactical Dispositions", "warPace", 10, "Defenders of your War Base come out 10% faster"),
    ("Battle Cry", "generalRally", 15, "Generals strike 15% faster during a Rally or an Assault Rally"), ("Cold War Age Promotion", "guestEra", 1, "Donated troops fight at least as in the Cold War Age"),
    ("Ramparts", "warStrength", 5, "Buildings of your War Base are another 5% stronger"), ("Hired Hands", "guests", 3, "Room for 3 more donated troops"),
    ("Reinforcements", "warMore", 1, "Every defending building of your War Base sends one defender more in its first wave"), ("Emergency Medical Technicians", "warHealing", 10, "All healing is 10% stronger in a World War"),
    ("Space Age Promotion", "guestEra", 1, "Donated troops fight at least as in the Space Age")], 1)]
alliances = dict(era=4, bands=[dict(name=n) for n in ("Visigoths", "Vandals", "Scythians", "Picts", "Huns", "Sea Peoples", "Saxons", "Numidians")], foundingCost=dict(gold=research.FOUNDING), firstGift=dict(crowns=150), members=50, perks=perks,
                 levels=research.ALLIANCE_LEVELS,
                 # from the research: one member can donate this many troops for one request. There a request has an end as well, which its server sets; after how long nobody knows, so a day is
                 # Astra's own, as long as a Friendly Challenge stays open
                 askMinutes=20, donorMost=20, callHours=24, medalShares=[50, 25, 13, 8, 4], shouts=12,
                 divisions=systems.divisions(), tournament=systems.tournament(),
                 # Alliance XP: for the first win against each War Base by its age, for 40 % and for 60 % of all stars, and for the victory. And war loot and Rubies for the outcome
                 **systems.war(),
                 # What an attack carries off: the research saw 61,332 gold in a base whose bounty was 123,200, so half of it; three quarters lie in the stores
                 warBooty=50, warStored=75,
                 # Astra's own: how much glory a war is about, so that fifteen against fifteen come near the wars that were seen (+134 and -303, +262 and -239)
                 gloryMember=8, glory=dict(win=31, draw=0, loss=-103), warGuards=dict(soldier=6, archer=4, cavalry=2))

# ---------------------------------------------------------------- what is learned, found and made
# What growth can change. All of it in percent; more is always better for the player. The rules add up every source of a kind.
# Whole sentences, so that a translation can put the number where it belongs.
KINDS = dict(gathering="+{0}% food, gold and oil production", stores="+{0}% room in your stores", building="{0}% less time for building",
             training="{0}% less time for training", study="{0}% less time for upgrades and research", raided="{0}% less for attackers to find",
             capacity="+{0}% room in your Barracks", strength="+{0}% hitpoints of buildings",
             guns="+{0}% damage of your defenses", guard="+{0}% strength of your defenders", light="+{0}% power of war tactics",
             **{f"{k}:{f}": f"+{{0}}% {a} of {w} troops" for f, w in (("barracks", "Barracks"), ("factory", "Factory"), ("airstrip", "Airstrip"))
                for k, a in (("hp", "hitpoints"), ("damage", "damage"))})
subjects = library.technologies(ladder) + university.skills(B, U, ladder) + arms.SUBJECTS

# the story of each age, which asks for all that is known by now
STORY = SimpleNamespace(BY=BY, units={u["id"]: u for u in U}, subjects=subjects, called=called, reached=reached, top=top, stops={m["id"]: m for m in missions},
                        known=lambda subject, era: sum(step["era"] <= era for step in LADDERS[subject["ladder"]]))  # so many levels of it can be learned in that age
agequests.add(quest, STORY)

# ---------------------------------------------------------------- what a town can keep
STORED = ("food", "gold", "oil")
OPEN = {c["id"] for c in currencies}  # things that are counted, but need no store


@functools.lru_cache(maxsize=None)
def room(era):
    """Largest storage a player can own while the Town Center is at this level."""
    era = min(ERAS, era)
    total = {**dict.fromkeys(STORED, 0), **dict.fromkeys(OPEN, 10 ** 12)}
    for b in B:
        best = [lv for lv in b["levels"] if lv["era"] <= era]
        best = best[: era] if b["id"] == "towncenter" else best
        if best and "stores" in best[-1]:
            for r, v in best[-1]["stores"].items():
                if r in total:
                    total[r] += v * b["maxByEra"][era - 1]
    return {r: v * (100 + wider(era, r)) // 100 for r, v in total.items()}


def wider(era, r):
    """Percent more room, with everything that can be learned about it until then."""
    return sum(g["tenths"] for x in subjects for g in x["gives"] if g["kind"] in ("stores", "stores:" + r)
               for n in range(1, x["most"] + 1) if g["level"] in (0, n) and LADDERS[x["ladder"]][n - 1]["era"] <= era) // 10


for q in quests:  # the research says what the tasks of its own bring; those of Astra bring no more than a good part of the stores holds
    if not q["name"]:
        q["reward"] = {r: min(n, nice(room(q["era"])[r] * .4)) if r in STORED else n for r, n in q["reward"].items()}


finds = exhibits.artifacts() + council.people()
growth = dict(kinds=[], fields=library.fields() + university.fields(), subjects=subjects, ladders=LADDERS, finds=finds, rankMost=5, commanders=COMMANDERS,
              rest=people.REST, manuals=people.MANUALS)

# everybody on the map runs to the flag twice as fast for some seconds; after a while it can be planted again
rally = research.FIGURES["battle"]["rally"]
fast = lambda word: next(x for x in rally["effects"] if x.get("targetType") == word and x["type"] == "speed_boost")
RALLY = dict(rallySeconds=rally["cooldownSeconds"], rallySpeed=round(fast("rally_speed_high")["speedBonus"] * 100) - 100, rallyMs=round(fast("rally_speed_high")["amount"] * 1000))
B_OF = SimpleNamespace(nice=nice, cost=cost, FIELD=FIELD, LOOT=LOOT, GLOW=GLOW, ERAS=ERAS, AGES=AGES)  # what systems.py needs from here
ultra = {e["type"]: e for e in research.MORE["rally"] if "ultra" in e["targetType"] or e["type"] != "speed_boost"}  # Minutemen hear it better than everybody else
RALLY.update(ultraSpeed=round(float(ultra["speed_boost"]["speedBonus"]) * 100) - 100, ultraMs=round(float(ultra["speed_boost"]["amount"]) * 1000), ultraCover=round(float(ultra["protection"]["damageBonus"]) * 100),
             ultraDamage=round(float(ultra["empower"]["damageBonus"]) * 100) - 100, ultraRate=round(float(ultra["empower"]["attackSpeedBonus"]) * 100))
bond = systems.bond
BONDS = dict(lastMs=5000, starMs=3000, wardMs=bond("interval_between_hit_ignore") * 1000, wardMost=bond("hit_ignore_cap"),
             pack=bond("troop_damage_increase_tenths"), packReach=bond("troop_damage_increase_range_hundreths") * 10, packMost=bond("troop_max_damage_increase_tenths"),
             grudge=bond("retaliation_damage_per_hit_tenths"), grudgeMost=bond("max_retaliation_damage_tenths"),
             prize=bond("troop_destroyed_tenths"), prizeGuns=bond("building_destroyed_tenths"), prizeMost=bond("max_destroyed_units_bonus_tenths"),
             standardReach=bond("commander_damage_increase_range_hundreths") * 10, surgeMs=bond("building_damage_increase_interval") * 1000, surge=bond("building_damage_increase_tenths") // 10,
             rearmMs=bond("trap_rearm_timer") * 1000, rearms=["spiketrap", "gciradar", "claymore", "sambattery"],
             waveUnit="bunkerdefender", firstUnit="coalitioncannon", starUnit="archer", campUnit="spartan", castleUnit="swordsaint", heirUnit="eventmarine", raiderUnit="rangedcav",
             smiths=dict(soldier=4, archer=3, cavalry=2), militiaMost=3)
content = dict(
    land=land.land(B_OF), depot=land.depot(B_OF), haste=land.haste(), laws=systems.laws(B_OF), help=systems.HELP, items=systems.items(B_OF) + exhibits.items() + arms.charges(), museum=exhibits.museum(U, B), manufactory=workshop.manufactory(U, B), emissary=systems.emissary(B_OF), expeditions=systems.expeditions(B_OF), coalitions=systems.coalitions(),
    merchant=systems.MERCHANT, daily=systems.daily(B_OF), achievements=systems.achievements(B_OF), recruits=systems.recruits(B_OF), events=systems.events(), season=systems.season(), drones=drones,
    rules=dict(gridSize=GRID, margin=MARGIN, plotSize=PLOT, tickMs=130, battleTicks=1385, baseCitizens=CITIZENS, maxBatch=50,
               deployGap=2000,
               # who comes out once only: how near to the walls, first, every; the Garrison and the like have theirs with their levels. The last ones are Astra's own.
               # Those of the Parliament and of a House are the only ones here who come again and again
               hosts={"commandpost": [10000, 10000, 0], "castle:general": [20000, 3000, 0], "pentagon:general": [5000, 3000, 0], "stronghold": [8000, 1000, 130], "alliancegate": [8000, 1000, 130], "towncenter": [8000, 2000, 130],
                      "towncenter:commander": [8000, 3000, 0], "parliament": [12000, 8000, 25000], "burjalarab": [10000, 3000, 0], "colosseum": [20000, 5000, 40000], "house": [10000, 0, 15000], "": [6500, 0, 500]},
               wallCost=40, climbCost=60, wallRanged=10, wallMelee=5, wallLeast=2, wallMost=15, bonds=BONDS, raid=systems.raid(B_OF),
               # five stars: for these shares of a town, for its Town Center, and for a building that falls in the first minute if there is any other star
               starShares=[50, 75, 100], quickSeconds=60,
               **RALLY, markSeconds=8,
               # three loadouts of three detachments: up to three kinds of troops, all of them together at most this percentage of the room for ground troops
               detachments=dict(era=6, sets=3, each=3, kinds=3, percent=40),
               searchCost=research.SEARCH, eraCrowns=research.AGE_CROWNS,
               battleGraceSeconds=90, startRating=1000,
               replaceCost=dict(crowns=600), replaceCitizens=4,
               nationEra=4, nationChangeEra=6, nationChangeCost=[dict(crowns=600), dict(crowns=1000)],
               # twelve plots of the open ground belong to every town from the start: the middle, without its corners
               startLand=[p for p in range(ACROSS ** 2) if 2 <= p % ACROSS <= 5 and 2 <= p // ACROSS <= 5 and not (p % ACROSS in (2, 5) and p // ACROSS in (2, 5))],
               # the last row and the last column belong to nobody, but for five plots beside the middle: that makes the 57 pieces of the research
               closedLand=[p for p in range(ACROSS ** 2) if 8 in (p % ACROSS, p // ACROSS) and (p % ACROSS, p // ACROSS) not in ((3, 8), (4, 8), (8, 2), (8, 3), (8, 4))],
               landByEra=research.LAND["most"], landCost=[], landSeconds=[], landXp=[],
               levelXp=LEVEL_XP, levelXpMore=LEVEL_XP_MORE, regretSeconds=60, regretPercent=50),
    resources=[dict(id="food", name="Food"), dict(id="gold", name="Gold"), dict(id="oil", name="Oil")],
    currencies=currencies,
    eras=[dict(id=i + 1, name=f"{n} Age", wage=research.wages()[i], bounty=cost(food=nice(LOOT[i] / 4), gold=nice(LOOT[i] / 4), oil=nice(GLOW[i] / 4)),
               crown=cost(food=nice(LOOT[i] * .04), gold=nice(LOOT[i] * .04), oil=nice(GLOW[i] * .04))) for i, n in enumerate(AGES)],  # crown: what one of them buys
    start=dict(resources=dict(food=1000, gold=1000, crowns=50),
               buildings=[dict(type="towncenter", level=1, x=24, y=24),
                          # farms and caravans come with the Bronze Age: until then a town lives on what grows, on what runs around, and on the Gold Mine of its first new land
                          dict(type="fruittree", level=1, x=22, y=22), dict(type="fruittree", level=1, x=33, y=21), dict(type="fruittree", level=1, x=31, y=34),
                          # what others have left behind: ruins that can be repaired one day
                          dict(type="alliancegate", level=0, x=15, y=29), dict(type="embassy", level=0, x=35, y=29), dict(type="museum", level=0, x=25, y=35)]),
    traits=people.TRAITS, buildings=B, units=U, tactics=I, nations=N, outposts=campaign.outposts(), missions=missions, bots=bots, quests=quests, chapters=agequests.chapters(), leagues=leagues, alliances=alliances, growth=growth, council=council.council())
own = {**KINDS, **systems.NAMES, **exhibits.names()}
growth["kinds"] = effects.use(list(dict.fromkeys([*own, *exhibits.AMOUNTS, *(g["kind"] for x in subjects for g in x["gives"]), *workshop.kinds(U, B), *systems.kinds(B_OF), *council.kinds(), *(g["kind"] for b in B for g in b.get("gives", []))])), U, B, I, content["items"], currencies, content["land"]["things"], own)
R = content["rules"]
for k in range(R["landByEra"][-1]):
    R["landCost"].append(dict(gold=research.LAND["gold"][k]))
    R["landSeconds"].append(research.LAND["seconds"][k])
    R["landXp"].append(research.FIGURES["land"]["pieces"][k]["xp"])
content["encyclopedia"] = encyclopedia.topics(content)  # last, since it tells about all the rest


# ---------------------------------------------------------------- validation
def learnable():
    """What nobody can ever learn, because what comes before it comes after it."""
    done, left = {}, {s["id"]: s for s in subjects}
    while True:
        now = [i for i, s in left.items() if (not s["roots"] or (any if s["any"] else all)(done.get(r, 0) >= n for r, n in s["roots"].items()))
               and all(done.get(a["subject"], 0) >= a["known"] for a in s.get("later", []))]
        if not now:
            return [f"{i}: can never be learned" for i in left]
        for i in now:
            done[i] = left.pop(i)["most"]


LATER = 3  # so many ages later a price can be paid at the latest


def validate():
    errors, told = [], {k["id"] for k in growth["kinds"]}
    errors += learnable()
    ids = [x["id"] for k in ("buildings", "units", "tactics", "nations", "missions", "bots", "quests", "currencies", "items", "coalitions") for x in content[k]]
    ids += [x["id"] for k in ("subjects", "finds") for x in growth[k] if x.get("school") != "waracademy"] + [x["id"] for x in content["manufactory"]["munitions"]]
    ids += [x["id"] for x in content["laws"]["laws"] + content["expeditions"]["ports"] + content["merchant"]["offers"] + content["events"]["list"]]
    errors += [f"duplicate id {i}" for i in {i for i in ids if ids.count(i) > 1}]

    core = BY["towncenter"]["levels"]
    asked = [lv.get("playerLevel", 0) for lv in core]
    if asked != sorted(asked):
        errors.append(f"player levels: a later age asks for less: {asked}")
    for e in range(3, ERAS):  # whoever builds and learns all there is must get there before the end of the age
        gained = sum(lv.get("xp", 0) * n for d in range(1, e + 1) for b, lv, n in works(d) if not (b["id"] == "towncenter" and lv is core[e]))
        gained += sum(lv.get("xp", 0) for u in U if u["trainable"] for lv in u["levels"] if lv["era"] <= e)
        gained += sum(step.get("xp", 0) for x in subjects for step in LADDERS[x["ladder"]][:x["most"]] if step["era"] <= e)
        if xp_for(asked[e]) > gained * .95:
            errors.append(f"age {e + 1} asks for player level {asked[e]}, that is {xp_for(asked[e]) / gained:.0%} of the XP there are")
    if core[1]["cost"]["gold"] > core[0]["stores"]["gold"] * .9:
        errors.append("a new Town Center cannot hold the gold for the first new age")

    def dear(what, price, era, share=1.0):
        """Some prices of the research are ahead of the stores: what can be learned about stores comes first, or the next ages."""
        errors.extend(f"{what}: {c} {r} can never be stored in age {era}" for r, c in price.items() if c > room(era + LATER)[r] * share)

    for b in B:
        if len(b["maxByEra"]) != ERAS:
            errors.append(f"{b['id']}: maxByEra needs {ERAS} values")
        if b["category"] != "event" and b["maxByEra"][b["levels"][0]["era"] - 1] == 0 or b["category"] == "wonder" and any(b["maxByEra"][:b["levels"][0]["era"] - 1]):
            errors.append(f"{b['id']}: the first level and the first age in which it can be built do not agree")
        for n, lv in enumerate(b["levels"], 1):
            dear(f"{b['id']} level {n}", lv["cost"], lv["era"])
    learned = [(b["size"] ** 2 * g["tenths"] // 10 * (1 if g["level"] else x["most"]), LADDERS[x["ladder"]][max(0, g["level"] - 1)]["era"])
               for x in subjects for g in x["gives"] for b in B if g["kind"] == "most:" + b["id"]]
    for e in range(1, ERAS + 1):
        used = sum((b["size"] ** 2 - len(b.get("court", []))) * b["maxByEra"][e - 1] for b in B if b["category"] != "wonder") + 25 * sum(g <= e for g in {b.get("group", 99) for b in B})
        used += sum(tiles for tiles, age in learned if age <= e)  # Library and University allow a few more of some buildings
        have = (len(R["startLand"]) + R["landByEra"][e - 1]) * PLOT ** 2
        if used > have * .75:
            errors.append(f"age {e}: buildings need {used} of {have} tiles")
    for t in I:
        who = next((u for u in U if u["id"] == t.get("unit")), None)
        if (t["kind"] == "troops") != (who is not None and not (who.get("general") or who.get("commander"))):
            errors.append(f"tactic {t['id']}: nobody comes")
        errors += [f"tactic {t['id']}: unknown price {r}" for price in t["costs"] for r in price if r not in STORED and r not in OPEN]
    for u in U:
        if u.get("lets") and not any(x["id"] == u["lets"] and len(x["levels"]) >= max(lv.get("letsLevel", 1) for lv in u["levels"]) for x in U):
            errors.append(f"{u['id']} lets nobody out")
        if u.get("cargo") and not any(x["id"] == u["cargo"] and x["era"] <= u["era"] for x in U):
            errors.append(f"{u['id']} carries nobody")
    for lv in (lv for b in B for lv in b["levels"] if lv.get("guard")):
        if not any(u["id"] == lv["guard"] and u["era"] <= lv["era"] for u in U):
            errors.append(f"nobody comes out in age {lv['era']}: {lv['guard']}")
    errors += [f"{o['id']}: nobody is called {o['has']['guard']}" for o in content["outposts"] if o["has"].get("guard", "defender") not in people.BY]
    if [sum(x["side"] == s for x in DIRECTIVES) for s in ("attack", "defence")] != [10, 10]:
        errors.append("ten directives for each side")
    errors += [f"directive {x['id']}: {len(x['levels'])} levels, but lessons for {y['most'] + x['first']}" for x in DIRECTIVES for y in subjects if x["id"] == y["id"] and len(x["levels"]) != y["most"] + x["first"]]
    errors += [f"directive {x['id']}: there is no {x['on']}" for x in DIRECTIVES if x["on"] not in ("own", "foe", "houses", "traps", "buildings") and x["on"] not in BY]
    if any(len(drones[r]) != len(BY["dronefactory"]["levels"]) for r in ("radius", "watchRadius")):
        errors.append("one radius for each level of the Drone Factory")
    errors += [f"{b['id']}: unknown kind of growth {g['kind']}" for b in B for g in b.get("gives", []) if g["kind"] not in told]
    by_id = {x["id"]: x for x in subjects}
    for x in subjects:
        steps = LADDERS[x["ladder"]][:x["most"]]
        at = [step["era"] for step in steps]
        if len(at) != x["most"] or at != sorted(at) or not (x["era"] == at[0] or x["school"] == "waracademy" and x["era"] < at[0]) or at[-1] > ERAS:
            errors.append(f"{x['id']}: its levels come in the ages {at}")
        for n, step in enumerate(steps, 1):
            dear(f"{x['id']} level {n}", step["cost"], ERAS)  # some of them ask for oil long before there is a store for so much
            if x["school"] in BY and step["house"] > len(BY[x["school"]]["levels"]):
                errors.append(f"{x['id']} level {n}: there is no such level of its house")
            if x["school"] != "waracademy" and not step["cost"]:
                errors.append(f"{x['id']} level {n} costs nothing")
        for y, level in x["roots"].items():
            if y not in by_id or by_id[y]["school"] != x["school"] or by_id[y]["field"] != x["field"] or not 1 <= level <= by_id[y]["most"]:
                errors.append(f"{x['id']} cannot follow {y}")
        if x["school"] in ("library", "university") and {g["level"] for g in x["gives"]} not in ({0}, set(range(1, x["most"] + 1))):
            errors.append(f"{x['id']}: a level gives nothing")
    if {x["field"] for x in subjects} - {""} != {f["id"] for f in growth["fields"]} or len(growth["fields"]) != 7 + 22:
        errors.append("7 fields and 22 masters are given")
    if ERAS == 18 and (sum(x["most"] for x in subjects if x["school"] == "library"), len([x for x in subjects if x["school"] == "university"])) != (564, 304):
        errors.append("564 technologies and 304 skills are given")
    if len(missions) != 56:
        errors.append(f"56 stops of the campaign are given, not {len(missions)}")
    for k, price in enumerate(R["landCost"]):
        dear(f"land {k + 1}", price, next(i for i, most in enumerate(R["landByEra"], 1) if k < most))
    dear("founding an alliance", alliances["foundingCost"], alliances["era"])
    errors += [f"perk {p['level']}: unknown kind {p['kind']}" for p in perks if p["kind"] not in PERKS]
    if len(perks) != len(alliances["levels"]) or alliances["levels"] != sorted(set(alliances["levels"])):
        errors.append("every alliance level needs one perk and more experience than the one before")
    if any(len(v) != ERAS for v in (content["eras"], R["landByEra"], alliances["xpFirst"], content["laws"]["amounts"])):
        errors.append("a value is missing for some age")
    for u in U:
        for n, lv in enumerate(u["levels"], 1):
            if u["trainable"]:
                dear(f"{u['id']} upgrade {n}", lv.get("researchCost", {}), lv["era"])
            if u["trainable"] and lv["cost"].get("oil") and lv["era"] < OIL:
                errors.append(f"{u['id']} level {n} needs oil before there is any")
    for n in N:
        base, special = next((u for u in U if u["id"] == n["special"]["replaces"]), None), n["special"]
        if base is None or not base["trainable"] or not len(special["names"]) == len(special["levels"]) == len(base["levels"]):
            errors.append(f"nation {n['id']}: {special['replaces']} is not a unit a player can train, or a name is missing")
        if BONUSES.get(n["bonus"], 0) * n["percent"] <= 0 or abs(n["percent"]) > 50:
            errors.append(f"nation {n['id']}: {n['percent']}% {n['bonus']} is not a sensible bonus")
        if n["bonus"] != "citizens" and f"{abs(n['percent'])}%" not in n["bonusInfo"]:
            errors.append(f"nation {n['id']}: the text does not name the bonus of {n['percent']}%")
        for g in n["gifts"]:
            if g["kind"] not in GIFTS or g["amount"] <= 0 or (g["more"] > 0) != (g["every"] > 0) or ("{0}" in g["info"]) == (g["kind"] == "towncenter:cannon"):
                errors.append(f"nation {n['id']}: {g['kind']} is not a sensible gift")
        if set(special) - {"replaces", "names", "info", "levels", "post"}:
            errors.append(f"nation {n['id']}: unknown value of the unique unit")
    if sorted(n["bonus"] for n in N) != sorted(BONUSES):
        errors.append("every bonus belongs to exactly one nation")
    for price in R["nationChangeCost"]:
        dear("changing the nation", price, R["nationChangeEra"])
    for g in quests:
        if not g["name"]:  # those of the ages bring what they bring in the research, and wait until there is room for it
            dear(f"quest {g['id']}: the reward", g["reward"], g["era"], .6)
        kind, _, what = g["stat"].partition(":")
        if what and what not in BY:
            errors.append(f"quest {g['id']}: unknown building {what}")
        if kind == "built" and BY[what]["maxByEra"][g["era"] - 1] < g["target"]:
            errors.append(f"quest {g['id']}: cannot be reached in age {g['era']}")
    errors += agequests.validate(content, STORY)
    for owner in missions + bots:
        for it in owner["layout"]:
            if it["level"] > len(BY[it["type"]]["levels"]) or owner in bots and BY[it["type"]]["levels"][it["level"] - 1]["era"] > owner["era"]:
                errors.append(f"{owner['id']}: {it['type']} cannot have level {it['level']}")
    return errors + systems.validate(content, KINDS, OPEN) + land.validate(content) + council.validate(content, growth["kinds"]) + exhibits.validate(content, growth["kinds"]) + workshop.validate(content) + encyclopedia.validate(content)


def steps_of(school, era):
    """What there is to learn in an age."""
    return [step for x in subjects if x["school"] == school for step in LADDERS[x["ladder"]][:x["most"]] if step["era"] == era]


def pace():
    """How long an age lasts at least: work for the citizens, and hours of full income to pay for it."""
    print("age  one of each  all works days  works   income days: works  lessons  troops  | price/stores: average  dearest  core | one raid/price  stores/day of income")
    for e in range(1, ERAS + 1):
        food_and_gold = lambda cost: cost.get("food", 0) + cost.get("gold", 0)
        made = [(b, lv, n) for b, lv, n in works(e) if n]
        best = lambda b: ([lv for lv in b["levels"] if lv["era"] <= e] or [{}])[-1]
        income = sum(best(b)["ratePerHour"] * b["maxByEra"][e - 1] for b in B if best(b).get("produces") in ("food", "gold")) * 24 or float("nan")  # farms and caravans begin in the third age
        full = sum((best(b) if b["id"] != "towncenter" else b["levels"][e - 1]).get("stores", {}).get("food", 0) * b["maxByEra"][e - 1] for b in B)
        prices = [max(lv["cost"].get("food", 0), lv["cost"].get("gold", 0)) for b, lv, n in made for _ in range(n) if lv["seconds"]]
        core = B[0]["levels"][e]["cost"]["gold"] if e < ERAS else 0
        learn = sum(food_and_gold(step["cost"]) for house in ("library", "university", "waracademy") for step in steps_of(house, e)) \
            + sum(food_and_gold(lv["researchCost"]) for u in U if u.get("general") for lv in u["levels"] if lv["era"] == e and lv.get("researchCost"))
        troops = sum(food_and_gold(lv.get("researchCost", {})) for u in U if u["trainable"] for lv in u["levels"] if lv["era"] == e)
        print(f"{e:3} {sum(lv['seconds'] for b, lv, _ in made if lv['era'] == e) / 86400:12.2f} {busy(e):15.2f} {len(prices):6} "
              f"{sum(food_and_gold(lv['cost']) * n for b, lv, n in made) / income:19.1f} {learn / income:8.1f} {troops / income:7.1f}  | "
              f"{sum(prices) / len(prices) / full:21.2f} {max(prices) / full:8.2f} {core / full:5.2f} | {LOOT[e - 1] / (sum(prices) / len(prices)):14.2f} {2 * full / income:20.1f}")


def main():
    if "--pace" in sys.argv:
        return pace()
    if "--council" in sys.argv:
        return council.table()
    if "--museum" in sys.argv:
        return exhibits.table(content)
    if "--manufactory" in sys.argv:
        return workshop.table(content)
    errors = validate()
    if errors:
        sys.exit("content is invalid:\n  " + "\n  ".join(errors))
    body = json.dumps(content, sort_keys=True, separators=(",", ":"))
    version = hashlib.sha256(body.encode()).hexdigest()[:16]
    flat = lambda v: json.dumps(v, separators=(",", ":"), ensure_ascii=False)
    rows = lambda v: "[\n" + ",\n".join(map(flat, v)) + "]" if isinstance(v, list) else flat(v)  # one line for each building, unit and so on
    text = "{" + ",\n".join(f'"{k}":{rows(v)}' for k, v in dict(version=version, **content).items()) + "}\n"
    files = {**dict.fromkeys(TARGETS, text), **dict(languages.tables(content))}
    if "--check" in sys.argv:
        stale = [str(t.relative_to(ROOT)) for t, said in files.items() if not t.exists() or t.read_text() != said]
        if stale:
            sys.exit("stale, run content/build_content.py: " + ", ".join(stale))
    else:
        for t, said in files.items():
            t.parent.mkdir(parents=True, exist_ok=True)
            t.write_text(said)
    print(f"content {version}: {len(B)} buildings, {len(U)} units, {len(N)} nations, {len(missions)} missions, "
          f"{len(bots)} barbarian towns, {len(quests)} quests, {len(subjects)} subjects, {len(finds)} artifacts and councilors, "
          f"{len(I)} tactics and armies, {len(DIRECTIVES)} directives, {len(content['manufactory']['munitions'])} munitions, {len(content['laws']['laws'])} laws, {len(content['expeditions']['ports'])} destinations, {len(content['coalitions'])} coalitions, {len(content['events']['list'])} events")


main()
