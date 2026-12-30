#!/usr/bin/env python3
"""Packs what was read out of the configuration in the research (one JSON file for each system, audit-a-*.json and audit-b-*.json) into content/figures.json:
only figures and the ids that belong to them, no texts. Beside content/tables.json, which research_tables.py reads out of the tables of the research.

Those files are made from the older of the two configurations in the research. What the newer one has instead is put in at the end (see research_newer.py), and what it adds.

    python3 -I tools/research_figures.py <folder with the files>
"""
import json
import pathlib
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import research_newer as newer

HERE = pathlib.Path(sys.argv[1])
CONFIG = pathlib.Path(__file__).resolve().parents[2] / "ccc-research-results/extracted/config/xmlConfig.xml"
OUT = pathlib.Path(__file__).resolve().parent.parent / "content/figures.json"
# notes about where something was found, texts, and what tables.json has already
DROP = {"astraNow", "line", "source", "csvLines", "config", "text", "note", "unit_note", "benefitTexts", "configId", "displayNameID", "descriptionID", "projectiles", "message", "upgradeSecondsConfig1219"}
SYSTEMS = {"a": ("council", "drones", "laws", "manufactory", "museum", "tactics"),
           "b": ("achievements", "agequests", "battle", "campaign", "dailygoals", "expeditions", "land", "leagues", "tournament", "trade", "victory", "war")}


def bare(v):
    if isinstance(v, dict):
        return {k: bare(x) for k, x in v.items() if k not in DROP}
    return [bare(x) for x in v] if isinstance(v, list) else v


out = {system: bare(json.loads((HERE / f"audit-{part}-{system}.json").read_text())) for part, systems in SYSTEMS.items() for system in systems}
# of the generals only what tables.json does not have: what the Castle allows and what every tenth level of a commander brings
generals = bare(json.loads((HERE / "audit-a-generals.json").read_text()))
out["generals"] = dict(castle=generals["castle"], rest=generals["rest"], manuals=generals["ironsideManuals"],
                       buffs={k: v["buffs"] for k, v in generals["commanders"].items()},
                       lessons={k: [[lv["pays"], lv["price"], lv["seconds"], lv["module"]] for lv in v["levels"]] for k, v in generals["commanders"].items()},
                       second={k: [[lv["second"], lv["secondPrice"]] for lv in v["levels"]] for k, v in generals["generals"].items()})
# what lies on each new piece of land, one after the other, and the XP for it. Number 0 is what the first lesson of the game uncovers
groups = ET.fromstring(re.search(r"<spawnGroups>.*?</spawnGroups>", CONFIG.read_text(encoding="utf-8", errors="replace"), re.S)[0])
out["land"]["pieces"] = [dict(xp=sum(int(r.get("amount")) for r in tier.iter("resource") if r.get("name") == "XP"), lies=dict(Counter(o.get("name") for o in tier.iter("object")))) for tier in groups]
assert [int(tier.get("name")) for tier in groups] == list(range(58)) and all(len(tier) == 1 for tier in groups)
# what goes off where a tower falls to somebody with the right Committee, by the age of the attacker, and where a decoy of theirs falls
spell = lambda name: ET.fromstring(re.search(r'<spell [^>]*name="%s">.*?</spell>' % name, CONFIG.read_text(encoding="utf-8", errors="replace"), re.S)[0])
blow = lambda name: [(e.get("amount"), e.get("radius"), e.get("damageMultiplier") or 1) for e in spell(name).iter("effect")]
out["council"]["casts"] = {who: dict(amounts=[int(a) for a, _, _ in rows], tiles=int(rows[0][1]), resistedPercent=round(float(rows[0][2]) * 100)) for who, rows in (("tower", blow("tower_explosion")), ("decoy", blow("decoy_explosion")))}

# ---- what the newer configuration has instead, and what it adds
def num(v):
    return None if v is None or v == "" else int(float(v)) if float(v) == int(float(v)) else float(v)


def grown(config, id, what):
    """[(level, age, amount)]: what a building allows at each of its levels: all that its levels up to it have added."""
    out, sums, age = [], Counter(), 1
    for level, u in sorted(newer.levels(config, id).items()):
        age = max(age, int(u["age"] or 0))
        for name, amount in u["items"] + u["player"]:
            sums[name] += float(amount)
        out.append((level, age, [num(sums[w]) for w in what]))
    return out


def by_age(config, id, what):
    rows = [(age, amounts[0]) for level, age, amounts in grown(config, id, [what]) if level]
    return [max([n for a, n in rows if a <= age], default=None) for age in range(1, 19)]


recipes = lambda config, id: {r.get("name"): r for r in newer.entity(newer.called(config), id).iter("recipe")}
fresh = newer.fresh
RES = dict(FOOD="food", GOLD="gold", OIL="oil", GEMS="crowns")
# how long tactics take to be improved
spells = {newer.called(c): {s.get("name"): s for s in c.iterfind("spells/spell")} for c in (newer.old, newer.new)}
for id, tactic in out["tactics"]["tactics"].items():
    raw = json.loads((HERE / "audit-a-tactics.json").read_text())["tactics"][id]["config"]
    rows = lambda config: {int(c.get("level")): c for c in spells[newer.called(config)][raw].findall("config")}
    for row in tactic["levels"]:
        row["upgradeSeconds"] = fresh(("tactic", id, row["level"]), row["upgradeSeconds"], lambda c: num(rows(c)[row["level"]].get("upgradeTime")))
        price = lambda c: {RES.get(rows(c)[row["level"]].get("upgradeCostKey")): num(rows(c)[row["level"]].get("upgradeCostAmount") or 0)}
        if row["level"] > 1:
            row["upgrade"] = fresh(("price of a tactic", id, row["level"]), row["upgrade"], price)
# the Stronghold
fort = lambda c: [dict(level=0, unlockAge=0, capacity=0, donated=0)] + [dict(level=level, unlockAge=age, capacity=n[0], donated=n[1]) for level, age, n in grown(c, "stronghold", ["MAX_TROOP_SPELLS", "MAX_DONATED_TROOP_SPELLS"]) if level]
out["tactics"]["stronghold"] = fresh("room of the Stronghold", out["tactics"]["stronghold"], fort)
for id, defence in out["battle"]["defences"].items():
    for what, row in defence["byAge"].items():
        defence["byAge"][what] = fresh((id, what), row, lambda c: by_age(c, defence["research"], what))
# what the benefits of artifacts begin with
begins = lambda c, tag: sorted(num(m.get("baseAmount")) for m in c.find("artifactModifiers").iter("modifier") if m.get("tag") == tag)
for tag, modifier in out["museum"]["allResearchModifiers"].items():
    modifier["base"] = fresh(("benefit", tag), modifier["base"], lambda c: begins(c, tag))
for benefit in out["museum"]["benefits"].values():
    for tag, base in benefit["basePool"].items():
        benefit["basePool"][tag] = fresh(("benefit", tag), base, lambda c: begins(c, tag))
# who and what the newer one adds to the Council and to the Museum; the names are those of RESEARCH-1229-ASSETS.zip
called = {c.get("id"): c for c in newer.new.iterfind("councilors/councilor")}
for number, id, name in (("54", "c-huang", "Qin Shi Huang"),):
    chambers = {c.get("chamber"): [[(b.get("type"), num(b.get("amount"))) for b in quality] for quality in c] for c in called[number].iterfind("benefits")}
    # each quality names the benefits of the lower ones again, with more of each: the last one has them all
    grows = lambda qualities: [dict(type=type, amounts=[q[i][1] if i < len(q) else 0 for q in qualities]) for i, (type, _) in enumerate(qualities[-1])]
    assert all([t for t, _ in q] == [t for t, _ in qualities[-1]][:len(q)] for qualities in chambers.values() for q in qualities)
    out["council"]["councilors"][id] = dict(name=name, duty=called[number].get("keyword"), home=grows(chambers["PRIMARY"]), war=grows(chambers["WAR"]))
pays = {a.get("locId"): RES[a.get("resource")] for a in newer.new.iterfind("artifactLeveling/resourceLevelConfig/legendaryResource/artifact")}
for number, id in (("957", "f-crownofsaintwenceslas"), ("958", "f-goldenetruscanorphicbook"), ("1977", "f-canadiantransformationmask"), ("1978", "f-hnefatafl")):
    out["museum"]["legendaryPays"][id] = pays[number]
# what an artifact is sold for: so much for every level of its open benefits, times a number for its stars; the Legendary and the Mythical ones bring something else, by what their benefits
# give and by their levels. And what a missing Blueprint costs in Crowns. The column xp of the levels is their price in Blueprints
leveling = newer.new.find("artifactLeveling")
called_ = dict(ARTIFACT_SUPPLIES="supplies", ARTIFACT_UNLOCK1="researchers", ARTIFACT_UNLOCK2="benefactors")
mod, stars = leveling.find("renownConfig/levelMod"), leveling.findall("renownConfig/qualityMod/mod")
assert [m.get("quality") for m in stars] == ["TATTERED", "STANDARD", "REMARKABLE", "EXCEPTIONAL", "IMMACULATE", "PRISTINE"]  # none, one ... five stars
rare = [{called_[p.get("type")]: dict(base=num(p.get("categoryBonus")), perPoint=num(p.get("tierMod")) / 100, perLevel=round(float(p.get("qualityMod")) * float(p.get("levelMod")), 4)) for p in s}
        for s in leveling.iterfind("sellConfigs/sellConfig")]
assert len(rare) == 2 and rare[0] == rare[1]
out["museum"]["sale"] = {what: dict(perLevel=num(mod.get(key)), byStars=[num(m.get(key)) for m in stars[1:]]) for what, key in (("fragments", "amount"), ("blueprints", "worthAmount"))} | dict(rare=rare[0])
out["museum"]["blueprintCrowns"] = next(num(g.get("value")) for g in newer.new.iter("globalVar") if g.get("attrib") == "BlueprintConversionRate")
# the armies for hire: those that are there tell what the goods are called
trade = out["trade"]
armies = lambda c: recipes(c, "mercenary_camp")
paid = lambda r: [(i.get("name"), num(i.get("amount"))) for i in r.iter("input")]
goods = {raw: name for id, army in trade["mercenaries"].items() for (raw, _), name in zip(paid(armies(newer.old)[id]), army["price"])}
assert all({goods[raw]: n for raw, n in paid(armies(newer.old)[id])} == army["price"] for id, army in trade["mercenaries"].items())
for id, army in trade["mercenaries"].items():
    for key, raw in (("campFrom", "minLevel"), ("campTo", "maxLevel")):
        army[key] = fresh((id, key), army[key], lambda c: num(armies(c)[id].get(raw)))
    army["price"] = fresh((id, "price"), army["price"], lambda c: {goods[raw]: n for raw, n in paid(armies(c)[id])})
    army["soldiers"] = fresh((id, "soldiers"), army["soldiers"], lambda c: num(next(armies(c)[id].iter("output")).get("amount")))
added = [r for id, r in armies(newer.new).items() if id not in armies(newer.old)]
for r in added:
    trade["mercenaries"][r.get("name")] = dict(name="", campFrom=num(r.get("minLevel")), campTo=num(r.get("maxLevel")), price={goods[raw]: n for raw, n in paid(r)},
                                               soldiers=num(next(r.iter("output")).get("amount")), unit=next(r.iter("output")).get("name"))
camp = trade["mercenaryCamp"]
camp["mostSoldiersByLevel"] = fresh("room for hired soldiers", camp["mostSoldiersByLevel"], lambda c: [n[0] for level, _, n in grown(c, "mercenary_camp", ["MAX_MERCENARIES"]) if level])
camp["levelByAge"] = fresh("Mercenary Camp by age", camp["levelByAge"], lambda c: [max([level for level, a, _ in grown(c, "mercenary_camp", []) if a <= age] or [0]) for age in range(1, 19)])
camp["mostSoldiersByAge"] = fresh("room for hired soldiers by age", camp["mostSoldiersByAge"], lambda c: by_age(c, "mercenary_camp", "MAX_MERCENARIES"))
# what the coalitions ask for their next level
sides = {}
for r in recipes(newer.old, "embassy").values():
    sides[r.get("name")[3:]] = next(r.iter("output")).get("name")
raw = lambda c, id: newer.entity(newer.called(c), id).find(".//coalitionHelper").findall("config")
for id, coalition in trade["coalitions"].items():
    mine = [name for name in sides.values() if [num(x.get("xp")) for x in raw(newer.old, name)] == [lv["xp"] for lv in coalition["levels"]]
            and [[t.get("type") for t in x.iter("coalitionTroop")] for x in raw(newer.old, name)] == [[t["unit"] for t in lv["troops"]] for lv in coalition["levels"]]]
    assert len(mine) == 1, (id, mine)
    for lv in coalition["levels"]:
        one = lambda c: next(x for x in raw(c, mine[0]) if num(x.get("level")) == lv["level"])
        lv["price"] = fresh((id, lv["level"], "price"), lv["price"], lambda c: {RES[one(c).get("resourceKey")]: num(one(c).get("amount"))})
        lv["seconds"] = fresh((id, lv["level"], "seconds"), lv["seconds"], lambda c: num(one(c).get("researchTime")))
# roads: the notes had left out the parts of a minute
for lv in out["land"]["roads"]["levels"]:
    one = lambda c: newer.levels(c, "road")[lv["level"]]
    if int(num(one(newer.old)["minutes"]) or 0) == lv["minutes"]:
        lv["minutes"] = num(one(newer.old)["minutes"]) or 0
    lv["minutes"] = fresh(("road", lv["level"], "minutes"), lv["minutes"], lambda c: num(one(c)["minutes"]) or 0)
    lv["price"] = fresh(("road", lv["level"], "price"), lv["price"], lambda c: {RES.get(name, name): num(n) for name, n in one(c)["cost"]})
# what the next one costs of what is bought one by one
ramps = lambda c, id: [[{RES[x.get("costType")]: num(x.get("costAmount"))} for x in m.iterfind("rampingCosts/cost")] for m in c.iter("marketItem") if m.get("name") == id]
for id, rows in out["land"]["prices"].items():
    out["land"]["prices"][id] = fresh(("price", id), rows, lambda c: ramps(c, id))
# the quests of the ages that are new: they have no names in the research
asked = lambda c: {q.get("id"): (f"{a.get('value')}{part[0]}{n}", q) for a in c.find("ageQuests") for part in ("main", "side") for n, q in enumerate(a.iterfind(part + "/quest"), 1)}
same = lambda q: ([q.get(k) for k in ("amount", "level", "quest_type", "tag")], [d.attrib for d in q.iter("delta")])
before = asked(newer.old)
MINUTES = {1: 5, 2: 30, 3: 60, 4: 360, 5: 720, 6: 1440, 7: 2880, 8: 7200}


def pays(d):
    gain = dict(what=RES.get(d.get("name"), d.get("name")), amount=num(d.get("amount")))
    if d.get("level"):
        gain["level"] = num(d.get("level"))
    if d.get("name").startswith("archive_speedup"):
        gain["minutes"] = MINUTES[int(d.get("level"))]
    return gain


for id, (place, q) in asked(newer.new).items():
    if id in before:
        assert same(q) == same(before[id][1]), place
        continue
    assert place not in out["agequests"], place
    out["agequests"][place] = dict(placeInResearch=place, name="", kind=q.get("quest_type"), what=q.get("tag"), level=num(q.get("level")), amount=num(q.get("amount")),
                                   after=[None for _ in q.iter("prereq")] or None, rewards=[pays(d) for d in q.iter("delta")])
    if q.get("campaignMap"):
        out["agequests"][place]["place"] = q.get("campaignMap")
print("newer:", len(newer.changed), "changed,", len(added), "armies and", len(asked(newer.new)) - len(before), "quests added; left alone:", newer.kept)
OUT.write_text("{" + ",\n".join(f'"{k}":{json.dumps(v, separators=(",", ":"), ensure_ascii=False)}' for k, v in sorted(out.items())) + "}\n")
print({k: len(json.dumps(v)) for k, v in out.items()})
