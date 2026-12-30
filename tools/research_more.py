#!/usr/bin/env python3
"""Reads out of the configuration of the research what its tables do not have, and writes content/more.json: those who only ever come to somebody's help, who lets others out
again and again, how much a wall is worth going around, how a rally works on those who hear it best, what the wonders give each day and can do in a battle, and what a General
can do there. The numbers are taken as they are. Needed again only when the research itself changes; the game is built from content/more.json alone.

Run with: python3 -I tools/research_more.py"""
import csv
import json
import pathlib
import sys
import xml.etree.ElementTree as xml

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import research_newer as newer

ROOT = pathlib.Path(__file__).resolve().parent.parent
HERE = ROOT.parent / "ccc-research-results"
CONFIG = xml.parse(HERE / "extracted/config/xmlConfig.xml").getroot()
PARENT = {child: parent for parent in CONFIG.iter() for child in parent}
UNITS = dict(spartan="event_spartan", swordsaint="event_sword_saint", eventmarine="event_marine", minuteman="event_minuteman", coalitioncannon="coalition_cannon_troop", hannibalelephant="event_hannibal_elephant",
             firstclubman="ftue_barbarian_melee", clubman="barbarian_melee", rockchucker="barbarian_ranged", elephant="defender_elephant", genghiskhan="general_genghiskhan",
             suntzutank="event_suntzu_type99", campdefender="defender_merc_industrial_heavytank")
WAVES = dict(apc="apc", transport="transport", hannibal="general_hannibal")
OUTPOSTS = """CTW_FTUE_TownCenter CTW_01_TownCenter ur giza acropolis_town_hall CTW_China_Palace CTW_Medieval_Castle town_hall CTW_01_House01 CTW_01_House02 CTW_01_FoodBin CTW_01_GoldBin
    defender_tower_ftue defender_tower_barbarian_lookout defender_tower_barbarian_archer defender_tower_barbarian defender_tower_warrior_camp defender_tower_archer_camp defender_tower_elephant CTW_fort
    food_mine_fake wonder_terra_cotta_army""".split()


def number(text):
    n = float(text or 0)
    return int(n) if n == int(n) else n


def read(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def named(config):
    at = PARENT[config]
    while at is not None and not (at.get("id") or at.get("name")):
        at = PARENT.get(at)
    return None if at is None else at.get("id") or at.get("name")


entities = {}
for e in CONFIG.iter("entity"):
    if e.get("id") and e.find("components") is not None:
        entities.setdefault(e.get("id"), e)
rows = {}
for r in read(HERE / "research/phase56/T-economy/tables/troops_all_levels.csv"):
    if not r["nation"]:
        rows.setdefault(r["troop"], []).append(r)
hits = {}
for r in read(HERE / "research/phase56/S-C-combat/out/damage-bonus-by-troop-v1.csv"):
    if not r["nation"] and r["target_tag"] and float(r["multiplier"]):
        one = hits.setdefault((r["troop"], int(r["level"])), {})
        one[r["target_tag"]] = round(one.get(r["target_tag"], 100) * float(r["multiplier"]))


def troop(id):
    e, levels = entities[id], []
    for r in sorted(rows[id], key=lambda r: int(r["level"])):
        f = lambda k: number(r[k])
        levels.append(dict(name=r["name_en"], era=int(r["unlockAge"] or 0), space=f("popValue"), cost={}, train=0, study={}, seconds=0, xp=0, hp=f("maxHealth"), damage=f("damage"), beat=f("attackSpeed"),
                           reach=f("attackRadius"), likes=r["preferredTarget"], against=hits.get((id, int(r["level"])), {}), **newer.fighting(id, int(r["level"]))))
    speed = next((number(c.get("speed")) for c in e.iter("component") if c.get("type") == "IsoBody" and c.get("speed")), 0)
    wide = {number(c.get("splashRadius")) for c in newer.troops(newer.new)[id].iterfind("config")} - {0}  # its blows hurt everybody that near
    assert len(wide) <= 1, id
    return dict(entity_speed=speed, **newer.manner(id), **({"splashRadius": wide.pop()} if wide else {}), tags=sorted(t.get("value") for t in e.iter("tag")), levels=levels)


def waves(id):
    """Who gets out, how many at once and at most at the same time, and in seconds: the first time, and from one time to the next."""
    out = []
    for c in CONFIG.iter("config"):
        if c.get("deployedUnitName") and named(c) == id and not c.get("nation"):
            out.append(dict(level=int(c.get("level")), unit=c.get("deployedUnitName"), unitLevel=int(c.get("deployedUnitLevel")), each=int(c.get("numUnitsDeployedPerUse")), most=int(c.get("maxNumUnitsDeployed")),
                            first=number(c.get("firstDeployInSeconds")), every=number(c.get("deployCooldownInSeconds")), near=number(c.get("deployScanRadius"))))
    out.sort(key=lambda r: r["level"])
    return out


def spell(name):
    found = next(s for s in CONFIG.iter("spell") if s.get("name") == name)
    return [{k: v for k, v in e.attrib.items()} for e in found.iter("effect")]


def art(name, general, skill):
    """What a General can do himself in a battle: seconds until he can do it again, and until he does it alone if he defends; from which of his levels on it has its next one; and,
    without that skill and with it, how many of his level join him, what is left of the time between two blows, in percent, for how many seconds, and how many tiles around him."""
    found = next(s for s in CONFIG.iter("spell") if s.get("name") == name)
    who = [int(c.get("abilityLevel")) for c in next(t for t in CONFIG.iter("troop") if t.get("name") == general).findall("config")]
    ways = [dict(radius=[]), dict(radius=[])]
    for level in found.findall("config"):
        for way, word in zip(ways, ("excludeIfResearched", "includeIfResearched")):
            come, faster = (e.attrib for e in level.iter("effect") if e.get(word) == skill)
            assert (come["type"], come["summonedTroopKeys"], come["summonedTroopLevels"], faster["type"], faster["damageBonus"]) == ("summon_troops_only_forced", UNITS["suntzutank"], level.get("level"), "empower", "1")
            said = dict(count=int(come["summonedTroopAmounts"]), rate=round(100 * float(faster["attackSpeedBonus"])), lasts=number(faster["amount"]))
            assert not way["radius"] or said == {k: way[k] for k in said}  # only the radius is not the same at every level
            way.update(said)
            way["radius"].append(number(faster["radius"]))
    return dict(again=number(found.get("cooldown")), alone=number(found.get("initialCooldown")), known=[who.index(n) + 1 for n in range(1, max(who) + 1)], ways=ways)


def wonder(id):
    helper = next(h for h in entities_with("wonderHelper", id))
    out = {}
    for b in helper.iter("bonus"):
        ages = {int(c.get("age")): number(c.get("amount")) for c in b.iter("config")}
        out[b.get("key")] = ages or (dict(least=number(b.get("rewardMin")), most=number(b.get("rewardMax"))) if b.get("rewardMin") else number(b.get("amount")))
    return out


def fallen(id):
    """Who comes out of a building when it falls."""
    helper = next(h for h in entities_with("partisanHelper", id))
    return [dict(unit=d.get("type"), level=int(d.get("level")), count=int(d.get("amount")), nation=d.get("nation").lower()) for d in helper.iter("defender")]


def outpost(id):
    """A building of the campaign that no player can have: its words, how it shoots and at whom, who comes out of it, and what each level adds up to. A wonder is as strong as the age of its town."""
    e, sums, levels = newer.entity("new", id), {}, []
    for _, lv in sorted(newer.levels(newer.new, id).items()):
        for k, amount in lv["items"]:
            sums[k] = sums.get(k, 0) + number(amount)
        own = dict(hp="MAX_HEALTH", food="MAX_FOOD", gold="MAX_GOLD", damage="DAMAGE", led="GENERAL_DAMAGE_BONUS", beat="ATTACK_SPEED", reach="RANGE", each="NUM_DEFENDERS", most="MAX_DEFENDERS")
        levels.append({k: sums[name] for k, name in own.items() if sums.get(name)})
    crew, shot, gun = next((h for h in e.iter() if h.tag in ("defenderFactoryHelper", "generalHelper")), None), next(e.iter("projectile"), None), next(e.iter("cannonHelper"), None)
    return dict(tags=sorted(newer.tags(newer.new, id)), levels=levels or [{}, *(dict(hp=number(m.get("amount"))) for m in e.iter("maxHealth"))], shot="" if shot is None else shot.get("name"),
                aims="" if gun is None else gun.get("targetType", "ground_unit"),
                crew={} if crew is None else dict(unit=crew.get("defenderType"), near=number(crew.get("aggroRange")), first=number(crew.get("initialDelay")), every=number(crew.get("spawnInterval")),
                                                 aims=crew.get("targetType", "ground_unit")))


def entities_with(tag, id):
    for e in CONFIG.iter("entity"):
        if e.get("id") == id:
            yield from e.iter(tag)


armies = {}
for s in CONFIG.iter("spell"):
    name = s.get("name") or ""
    if name.startswith("event_summon_minuteman_army_level_"):
        e = next(s.iter("effect"))
        armies[int(e.get("summonedTroopLevels"))] = int(e.get("summonedTroopAmounts"))

more = dict(
    troops={id: troop(e) for id, e in UNITS.items()},
    waves={id: waves(e) for id, e in WAVES.items()},
    outposts={id: outpost(id) for id in OUTPOSTS},
    minutemen=[armies[n] for n in sorted(armies)],
    rally=[e for e in spell("perpetual_rally") if e.get("type") != "target"],
    powers={id: spell(name) for id, name in dict(colosseum="wonder_colosseum_empower", brandenburggate="wonder_brandenburg_lockdown", spaceshuttle="wonder_space_shuttle_satellites").items()},
    arts=dict(suntzu=art("general_suntzu_ability", "general_suntzu", "TECH_LEADER_SUNTZU")),
    wonders={id: wonder(e) for id, e in dict(notredame="wonder_notre_dame", forbiddencity="wonder_forbidden_city", angkorwat="wonder_angkor_wat", statueofliberty="wonder_statue_of_liberty", unitednations="wonder_united_nations",
                                           unisphere="wonder_unisphere", versailles="wonder_versailles", burjalarab="wonder_burj_al_arab", lotustemple="wonder_lotus_temple", colosseum="wonder_colosseum",
                                           terracottaarmy="wonder_terra_cotta_army", tajmahal="wonder_taj_mahal").items()},
    delegates=fallen("wonder_united_nations"))
# what a House can take in each age, and what every building on the road adds to the hitpoints of the Town Center
fresh = newer.new
by_name = lambda name: [number(c.get("value")) for c in next(g for g in fresh.iter("globalVar") if name in g.attrib.values())]
more["houseHealth"], more["roadHealth"] = by_name("houseHealth"), by_name("RoadNetworkHealthBonus")
more["directiveChestSeconds"] = next(number(g.get("value")) for g in CONFIG.iter("globalVar") if g.get("attrib") == "DIRECTIVE_CHEST_CLAIM_INTERVAL") // 1000
# what the gun of the Town Center fires from which level on, and after how many seconds that lands
more["townShots"] = [[int(p.get("level")), newer.shots()[p.get("name")][1]] for p in newer.entity("new", "town_hall").iterfind(".//cannonHelper/projectile")]
# whom the blows of a building hurt more than others, by so many percent
more["harder"] = dict(redoubt={h.get("damageBonusTarget"): number(h.get("damageBonusAmount")) for h in newer.entity("new", "tower_redoubt").iter("doDamageAoEHelper")})
# who comes out of a Castle right after a General, how many, of which level at first, and at which of his levels they are one better; the second ones instead of the first for whoever has learned that
more["retinue"] = {}
for who, t in newer.troops(newer.new).items():
    if who.startswith("general_"):
        found = {int(c.get("level")): c.find("defenders/defender") for c in t.iterfind("config") if c.find("defenders/defender") is not None and not c.get("nation")}
        for unit, many, level in (("name", "amount", "level"), ("upgradedName", "upgradedAmount", "upgradedLevel")):
            if len({(d.get(unit), d.get(many)) for d in found.values()}) == 1 and found[1].get(unit):
                levels = [int(found[n].get(level)) for n in range(1, len(found) + 1)]
                rises = [n for n in range(2, len(levels) + 1) if levels[n - 1] > levels[n - 2]]
                assert levels[-1] == levels[0] + len(rises), who
                more["retinue"].setdefault(who, []).append(dict(unit=found[1].get(unit), count=int(found[1].get(many)), level=levels[0], rises=rises))
(ROOT / "content/more.json").write_text(json.dumps(more, indent=0, sort_keys=True) + "\n")
print({k: len(v) for k, v in more.items() if not isinstance(v, int)}, {k: len(v["levels"]) for k, v in more["troops"].items()}, {k: len(v) for k, v in more["waves"].items()})
