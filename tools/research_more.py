#!/usr/bin/env python3
"""Reads out of the configuration of the research what its tables do not have, and writes content/more.json: those who only ever come to somebody's help, who lets others out
again and again, how much a wall is worth going around, how a rally works on those who hear it best, and what the wonders give each day and can do in a battle. The numbers
are taken as they are. Needed again only when the research itself changes; the game is built from content/more.json alone.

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
UNITS = dict(spartan="event_spartan", swordsaint="event_sword_saint", eventmarine="event_marine", minuteman="event_minuteman", coalitioncannon="coalition_cannon_troop", hannibalelephant="event_hannibal_elephant")
WAVES = dict(apc="apc", transport="transport", hannibal="general_hannibal")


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
                           reach=f("attackRadius"), likes=r["preferredTarget"], against=hits.get((id, int(r["level"])), {})))
    speed = next((number(c.get("speed")) for c in e.iter("component") if c.get("type") == "IsoBody" and c.get("speed")), 0)
    return dict(entity_speed=speed, tags=sorted(t.get("value") for t in e.iter("tag")), levels=levels)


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


def wonder(id):
    helper = next(h for h in entities_with("wonderHelper", id))
    out = {}
    for b in helper.iter("bonus"):
        ages = {int(c.get("age")): number(c.get("amount")) for c in b.iter("config")}
        out[b.get("key")] = ages or (dict(least=number(b.get("rewardMin")), most=number(b.get("rewardMax"))) if b.get("rewardMin") else number(b.get("amount")))
    return out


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
    minutemen=[armies[n] for n in sorted(armies)],
    rally=[e for e in spell("perpetual_rally") if e.get("type") != "target"],
    powers={id: spell(name) for id, name in dict(colosseum="wonder_colosseum_empower", brandenburggate="wonder_brandenburg_lockdown", spaceshuttle="wonder_space_shuttle_satellites").items()},
    wonders={id: wonder(e) for id, e in dict(notredame="wonder_notre_dame", forbiddencity="wonder_forbidden_city", angkorwat="wonder_angkor_wat", statueofliberty="wonder_statue_of_liberty", unitednations="wonder_united_nations",
                                           unisphere="wonder_unisphere", versailles="wonder_versailles", burjalarab="wonder_burj_al_arab", lotustemple="wonder_lotus_temple", colosseum="wonder_colosseum",
                                           terracottaarmy="wonder_terra_cotta_army", tajmahal="wonder_taj_mahal").items()})
# what a House can take in each age, and what every building on the road adds to the hitpoints of the Town Center
fresh = newer.new
by_name = lambda name: [number(c.get("value")) for c in next(g for g in fresh.iter("globalVar") if name in g.attrib.values())]
more["houseHealth"], more["roadHealth"] = by_name("houseHealth"), by_name("RoadNetworkHealthBonus")
more["directiveChestSeconds"] = next(number(g.get("value")) for g in CONFIG.iter("globalVar") if g.get("attrib") == "DIRECTIVE_CHEST_CLAIM_INTERVAL") // 1000
(ROOT / "content/more.json").write_text(json.dumps(more, indent=0, sort_keys=True) + "\n")
print({k: len(v) for k, v in more.items() if not isinstance(v, int)}, {k: len(v["levels"]) for k, v in more["troops"].items()}, {k: len(v) for k, v in more["waves"].items()})
