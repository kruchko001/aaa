#!/usr/bin/env python3
"""Reads the tables of the research and writes content/tables.json, from which content/build_content.py takes prices, times, citizens, XP, strength and
numbers of every level. All tables of the research are made from its older configuration; whatever the newer one says otherwise takes its place row by row as the tables are
read (see research_newer.py). Needed again only when the research itself changes; the game is built from content/tables.json alone.

    python3 -I tools/research_tables.py ../ccc-research-results/research
"""
import csv
import json
import pathlib
import re
import sys
from collections import Counter

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import research_newer as newer  # noqa: E402

HERE = pathlib.Path(sys.argv[1])
CONFIG = HERE.parent / "extracted/config/xmlConfig.xml"
T, D, P = HERE / "phase56/T-economy/tables", HERE / "phase56/S-D-economy/tables", HERE / "phase57/P1-economy-tech/tables"
ERAS = 18
MONEY = dict(FOOD="food", GOLD="gold", OIL="oil", MATERIAL_POLYCARBONATE="polycarbonate", MATERIAL_IRON="iron", MATERIAL_BIOFOIL="biofoil", MATERIAL_FIBER_MESH="fibermesh")
# building of Astra: entity of the research
BUILDINGS = dict(
    towncenter="town_hall", farm="food_mine", caravan="caravan", oilwell="oil_mine", mill="food_storage", market="gold_mine", oilrefinery="oil_storage", barracks="barracks",
    factory="oil_barracks", airstrip="air_barracks", waracademy="spell_factory", blacksmith="armory", alliancegate="alliance_gate", commandpost="command_post", stronghold="stronghold",
    embassy="embassy", mercenarycamp="mercenary_camp", dronefactory="drone_factory", tower="defender_tower_archer", garrison="defender_tower_soldier", catapult="cannon",
    ballistatower="defender_tower_heavy", bunker="defender_tower_elite", stables="defender_tower_cavalry", redoubt="tower_redoubt", rocketarsenal="defender_tower_bazooka",
    snipertower="defender_tower_sniper", airdefense="tower_air", missilesilo="tower_silo", spiketrap="trap_spike_pit", caltrops="trap_caltrops", ambushtrap="trap_ambush",
    sambattery="trap_air", decoytrap="trap_decoy", signalflare="trap_tripwire", claymore="trap_claymore", armoredambush="trap_afv", gciradar="trap_ambush_air", wall="wall",
    gate="gate_base", bastion="bastion", dock="leagueDock", parliament="parliament", library="library", councilchambers="council_chambers", castle="fort", university="university",
    museum="museum", manufactory="fabricator", temple="temple", storehouse="trade_good_storage", vault="gold_storage_2", archive="archive", road="road", house="house",
    fruittree="fruit_tree", goldmine="GoldMine2")
WONDERS = dict(
    pyramids="pyramid", stonehenge="stonehenge", acropolis="acropolis", hanginggardens="hanging_gardens", colosseum="colosseum", terracottaarmy="terra_cotta_army",
    notredame="notre_dame", forbiddencity="forbidden_city", angkorwat="angkor_wat", tajmahal="taj_mahal", tikal="temple_of_tikal", versailles="versailles",
    statueofliberty="statue_of_liberty", kremlin="kremlin", eiffeltower="eiffel_tower", brandenburggate="brandenberg_gate", operahouse="opera_house", pentagon="pentagon",
    spaceneedle="atomium", unitednations="united_nations", unisphere="unisphere", verylargearray="very_large_array", lotustemple="lotus_temple", spaceshuttle="space_shuttle",
    taipei101="taipei_101", burjalarab="burj_al_arab", hermitage="hermitage", stadiumaustralia="olympic_stadium")
TROOPS = dict(attackheli="attack_heli", supportheli="support_heli", recon="scout", assaultvehicle="afv", decoysoldier="decoy_soldier", defender="defender_soldier",
              bunkerdefender="defender_archer", stabledefender="defender_cavalry", bunkertank="defender_heavytank", rocketdefender="defender_bazooka",
              interceptor="defender_interceptor", ambushvehicle="spawned_afv", specops="defender_machinegun", joanofarc="general_joanofarc", alexander="general_alexander",
              cleopatra="general_cleopatra", hannibal="general_hannibal", nobunaga="general_nobunaga", napoleon="general_napoleon", churchill="general_churchill",
              suntzu="general_suntzu", ironside="general_ironside", macarthur="general_macarthur", zhukov="general_zhukov", petraherrera="general_petra",
              ripley="commander_ripley", eradicator="commander_eradicator", eaglewarrior="eagle_warrior", chariotarcher="defender_chariot_archer", mangonel="mangonel",
              toa="defender_toa", ghigau="ghigau", urumi="defender_urumi", marine="marine", t34="defender_t34", kagnew="kagnew_infantry", md500="defender_md_500_defender", sepoy="expedition_sepoy",
              greekfirethrower="expedition_greek_fire_thrower")
SAME = "soldier archer rangedcav cavalry batteringram supplywagon rangedsiege lightsiege machinegun heavytank bazooka armoredcar mrl commando apc fighter bomber transport paratrooper".split()
LEFT_OUT = re.compile(r"UNLOCK_|EXPERTISE_|MAX_LEVEL_|MAX_[a-z]|STAT_|MAX_event|XP$|.*_unlocked$|_GERMANY|collectible")


def read(path):
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def number(s):
    v = float(s)
    return int(v) if v == int(v) else round(v, 4)


def money(s):
    out = {}
    for part in s.split(";"):
        if "=" in part:
            kind, n = part.split("=")
            if kind in MONEY and int(float(n)):
                out[MONEY[kind]] = int(float(n))
    return out


def pairs(s):
    return [tuple(p.split("=", 1)) for p in s.split(";") if "=" in p]


def renewed(table, rows, keys, columns, news=lambda config: ()):
    """The rows of a table, each cell with what the newer configuration has for it. keys: the columns that name a row. columns: how each of the others is read out of a
    configuration, given that name; None if it is not there. news(config): the names of all rows that a configuration has: whoever only the newer one knows is added."""
    for r in rows:
        name = [r[k] for k in keys]
        if not r.get("nation"):
            for column, cell in columns.items():
                r[column] = newer.fresh((table, *name, column), r[column], lambda config: cell(config, *name))
    known = {tuple(r[k] for k in keys) for r in rows}
    for name in news(newer.new):
        if name not in known:
            assert name not in news(newer.old), f"{table}: {name} is missing"
            rows.append({**dict.fromkeys(rows[0], ""), **dict(zip(keys, name)), **{column: cell(newer.new, *name) or "" for column, cell in columns.items()}})
            newer.changed.append(((table, *name, "new"), None, None))
    return rows


def of_level(get):
    def cell(config, entity, level):
        known = newer.levels(config, entity).get(int(level))
        return None if known is None else get(known)
    return cell


def of_troop(attribute):
    def cell(config, troop, level):
        t = newer.troops(config).get(troop)
        row = next((c for c in t.iterfind("config") if c.get("level") == level and not c.get("nation")), None) if t is not None else None
        return None if row is None else row.get(attribute) or ""
    return cell


def soldiers(config):
    """Every level of all mercenaries: the newer configuration has some more of them."""
    return [(t, c.get("level")) for t, e in newer.troops(config).items() if t.startswith("merc_") for c in e.iterfind("config") if not c.get("nation")]


joined = lambda what: of_level(lambda known: ";".join(f"{k}={v}" for k, v in known[what]))
ages = lambda row: [int(row[k]) for k in row if re.match(r"TC\d", k)]
rises, counts = {}, {r["entity"]: ages(r) for r in read(T / "tc_building_count_caps.csv")}
for r in renewed("levels", read(T / "entity_upgrades_all.csv"), ("entity", "level"), dict(nonPersistentItemDeltas=joined("items"), nonPersistentPlayerDeltas=joined("player")),
                 lambda config: [(e, str(n)) for e in BUILDINGS.values() for n in newer.levels(config, e)]):
    if not r["nation"]:
        rises.setdefault(r["entity"], {})[int(r["level"])] = r
bought = {}
for r in renewed("prices", read(T / "building_levels.csv"), ("entity", "level"),
                 dict(req_tc_level=of_level(lambda known: known["age"]), cost=joined("cost"), alt_cost=joined("other"), time_sec=of_level(lambda known: str(float(known["minutes"] or 0) * 60)),
                      citizens=of_level(lambda known: known["citizens"]), xp=of_level(lambda known: dict(known["player"]).get("XP", ""))),
                 lambda config: [(e, str(n)) for e in BUILDINGS.values() for n in newer.levels(config, e) if n]):
    bought.setdefault(r["entity"], {})[int(r["level"])] = r


def building(entity):
    """Every level with its own price; stats are what all levels up to it add up to. Barracks and the like also say which troops they teach how far."""
    now, teaches, opens, skilled, out, begun = {}, {}, {}, {}, [], {}
    for n in sorted(rises[entity]):
        r = rises[entity][n]
        for k, v in pairs(r["nonPersistentItemDeltas"]) + pairs(r["nonPersistentPlayerDeltas"]) + pairs(r["extraAttrs"]):
            if re.fullmatch(r"-?[\d.]+(e[+-]?\d+)?", v):
                if k.startswith("MAX_LEVEL_"):
                    teaches[k[10:].lower()] = teaches.get(k[10:].lower(), 0) + number(v)
                elif k.startswith("UNLOCK_"):
                    opens.setdefault(k[7:].lower(), n)
                elif k.startswith("EXPERTISE_"):
                    skilled[k[10:].lower()] = round(skilled.get(k[10:].lower(), 0) + number(v), 4)
                elif not LEFT_OUT.match(k):
                    now[k] = round(now.get(k, 0) + number(v), 4)
        b = bought.get(entity, {}).get(n)
        if n == 0 or not b or not b["req_tc_level"]:
            begun = dict(begun=now["MAX_HEALTH"]) if n == 0 and "MAX_HEALTH" in now else begun  # what it can take before its first level is done
            continue
        lv = dict(era=int(b["req_tc_level"]), cost=money(b["cost"]), seconds=round(float(b["time_sec"] or 0)), crew=int(float(b["citizens"] or 0)), xp=int(float(b["xp"] or 0)), **{k: v for k, v in now.items()})
        if b["alt_cost"]:  # paid in something else, if the player likes that better
            lv["otherCost"] = money(b["alt_cost"])
        if entity in ("barracks", "oil_barracks", "air_barracks", "armory", "spell_factory", "embassy", "fort", "drone_factory"):
            lv["teaches"] = dict(teaches)
        if skilled:
            lv["skilled"] = dict(skilled)
        out.append(lv)
    return dict(count=counts.get(entity) or counts.get(entity.lower()) or [], tags=tags(entity), levels=out, opens=opens, **begun)


names = {r["name"]: r for r in reversed(read(HERE / "phase56/T-combat/out/troop-combat-stats-v1.csv"))}
# mercenaries whom only the newer configuration knows: they are as the ones whose tag they carry, only stronger, and so are their names
hired = {t: next(tag for tag in newer.tags(newer.new, t) if tag.startswith("merc_")) for t in dict.fromkeys(t for t, _ in soldiers(newer.new)) if t not in newer.troops(newer.old)}
names.update({t: dict(names[like], splashRadius=of_troop("splashRadius")(newer.new, t, "1"), entity_speed=newer.speed(newer.new, t)) for t, like in hired.items()})
FOUGHT = ("unlockAge", "popValue", "buildCostType", "buildCostAmount", "buildTime", "researchCostType", "researchCostAmount", "researchTime", "secondResearchCostType",
          "secondResearchCostAmount", "maxHealth", "damage", "attackSpeed", "attackRadius", "xp", "preferredTarget")
all_troops = renewed("troops", read(T / "troops_all_levels.csv"), ("troop", "level"), {k: of_troop(k) for k in FOUGHT}, soldiers)
sorts = {}
for r in all_troops:
    r["name_en"] = r["name_en"] or sorts[hired[r["troop"]]][0]["name_en"]
    if not r["nation"]:
        sorts.setdefault(r["troop"], []).append(r)


# whom somebody hits harder or less, by troop, nation and level: {tag: percent}
hits = {}
for r in read(HERE / "phase56/S-C-combat/out/damage-bonus-by-troop-v1.csv"):
    one = hits.setdefault((r["troop"], r["nation"], int(r["level"])), {})
    if r["target_tag"] and float(r["multiplier"]):
        one[r["target_tag"]] = round(one.get(r["target_tag"], 100) * float(r["multiplier"]))
for t in hired:
    hits[t, "", 1] = {of_troop("damageBonusTarget")(newer.new, t, "1"): round(100 * float(of_troop("damageBonusModifier")(newer.new, t, "1")))}
carried = {r["entity"]: [t for t in re.split(r"[;,| ]+", r["tags"]) if t] for r in read(T / "entity_helpers_tags.csv")}
carried.update({t: newer.tags(newer.new, t) for t in hired})
# a tag that nobody asks for is left out. "attack_goal_defensive" says what has to fall before an army comes home
ASKED = {t for one in hits.values() for t in one} | {"resistant_to_damage_spells", "attack_goal_defensive", "heli", "flying", "scan_for_defenders", "targeted_by_directive_cripple", "defender_factory_stealth", "knockback_immune", "building_splash"}
NATIONS = dict(greece="GREECE", rome="ROME", china="CHINA", japan="JAPAN", england="ENGLAND", france="FRANCE", germany="GERMANY", korea="KOREA")


def experience():
    """What every finished stage of a wonder brings."""
    out, wonder = {}, ""
    for m in re.finditer(r'<entity [^>]*\bid="(wonder_[^"]+)"|<constructionData[^>]*\bxp="(\d+)"', CONFIG.read_text(encoding="utf-8", errors="replace")):
        wonder = m[1] or wonder
        if m[2]:
            out.setdefault(wonder, int(m[2]))
    return out


def tags(entity):
    return sorted(ASKED & set(carried.get(entity, [])))


def own(nation, troop):
    """What the troops of a nation are, from the first level on that it has for itself."""
    out = []
    for r in sorted((r for r in all_troops if r["nation"] == nation and r["troop"] == troop), key=lambda r: int(r["level"])):
        f = lambda k: number(r[k]) if r[k] else 0
        out.append(dict(level=int(r["level"]), name=r["name_en"], hp=f("maxHealth"), damage=f("damage"), beat=f("attackSpeed"), reach=f("attackRadius"), against=hits.get((troop, nation, int(r["level"])), {})))
    for lv in out:
        lv.update(newer.fighting(troop, lv["level"], nation))
    return out


def beside(id, level):
    """What only a few have: a blow of its own against walls, how far the first one goes, by how many percent less the shots of defenses hurt, a pace that is not that of its body,
    how much faster a general is who defends a town (commanders have that number too, but nobody asks for it), and a second weapon: one only for buildings, or one beside the other."""
    t = newer.troops(newer.new).get(id)
    row = next((c for c in t.iterfind("config") if c.get("level") == str(level) and not c.get("nation")), None) if t is not None else None
    if row is None:
        return {}
    dual, out = row.find("dualAttack[@dualTargetOnly='wall']"), {}
    ram = dual if dual is not None else row
    if ram.get("multiplySapOnly") == "true":
        out = dict(charge=number(ram.get("damage")) if dual is not None else 0, chargeReach=number(ram.get("splashRadius")))
    less = {r.get("attackerTag"): number(r.get("reductionPercentage")) for r in row.iterfind("damageReductions/damageReduction")}
    assert set(less) <= {"defensive_building"}, (id, level, less)
    out.update(spared=less.get("defensive_building", 0), pace=number(row.get("moveSpeed") or row.get("flightSpeed") or "0"),
               homePace=number(row.get("defenseMoveSpeedMultiplier") or "0") if id.startswith("general_") else 0)
    arm = row.find("dualAttack[@dualTargetOnly='building']")
    if arm is not None:
        out["rockets"] = dict(damage=number(arm.get("damage")), beat=number(arm.get("attackSpeed")), reach=number(arm.get("attackRadius")), splash=number(arm.get("splashRadius")), shot=newer.shots()[arm.get("projectileAnimation")],
                              against={m.get("target"): round(100 * number(m.get("multiplier"))) for m in arm.iterfind("damageMultipliers/damageMultiplier")})
    if row.get("secondaryAttackDamage"):
        out["cannon"] = dict(damage=number(row.get("secondaryAttackDamage")), beat=number(row.get("secondaryAttackSpeed")), reach=number(row.get("secondaryAttackRadius")),
                             shot=newer.shots()[row.get("secondaryProjectileAnimation")])
    return {k: v for k, v in out.items() if v}


def troop(id):
    extra, out = names.get(id, {}), []
    for r in sorted(sorts[id], key=lambda r: int(r["level"])):
        f = lambda k: number(r[k]) if r[k] else 0
        study = {}
        for kind, n in ((r["researchCostType"], f("researchCostAmount")), (r["secondResearchCostType"], f("secondResearchCostAmount"))):
            if kind in MONEY and n:
                study[MONEY[kind]] = n
        more = beside(id, int(r["level"]))
        others = more.get("rockets", {}).get("against", {})  # the list of the research does not say which weapon
        out.append(dict(name=r["name_en"], era=int(r["unlockAge"] or 0), space=f("popValue"), cost={MONEY[r["buildCostType"]]: f("buildCostAmount")} if r["buildCostType"] in MONEY and f("buildCostAmount") else {},
                        train=f("buildTime"), study=study, seconds=f("researchTime"), xp=f("xp"), hp=f("maxHealth"), damage=f("damage"), beat=f("attackSpeed"), reach=f("attackRadius"),
                        likes=r["preferredTarget"], against={t: n for t, n in hits.get((id, "", int(r["level"])), {}).items() if t not in others}, **more))
    for n, lv in enumerate(out, 1):
        lv.update(newer.fighting(id, n))
    keep = {k: extra.get(k) for k in ("minRange", "splashRadius", "entity_speed", "multiAttackCount", "damageDelay") if extra.get(k)}
    return dict(**{k: number(v) for k, v in keep.items()}, **newer.manner(id), tags=tags(id), levels=out)


def technologies():
    """The steps of one technology follow each other: ep_classical_a, ep_classical_a_02 and so on."""
    out = {}
    brings = {r["tech_id"]: re.search(r"amount=(\d+),name=XP", r["effects"]) for r in read(HERE / "technology-tree-index.csv")}
    for r in read(P / "tech_effects.csv"):
        base = re.sub(r"_0\d$", "", r["tech"])
        gives = [(k, v) for k, v in pairs(re.sub(r"\[[^\]]*\]", "", r["effects"]))]
        out.setdefault(base, []).append(dict(name=r["name_en"], library=int(r["library_level_req"] or 0), era=int(r["first_age"] or 0), cost=money(r["cost"]), seconds=round(float(r["time_min"] or 0) * 60), xp=int(brings[r["tech"]][1]) if brings[r["tech"]] else 0,
                                             gives=gives, says=r["desc_en"], after=r["other_reqs"]))
    return out


def skills():
    prices, growths = {}, {}
    for r in read(D / "university_costs.csv"):
        prices.setdefault(r["tier"], []).append((int(r["level"]), [MONEY.get(r["costType"].upper(), r["costType"].lower()), int(float(r["costAmount"])), int(float(r["timeInSecs"])), int(r["xpReward"]) if r["xpReward"].isdigit() else 0]))
    for r in read(D / "university_growths.csv"):
        growths.setdefault(r["tier"], []).append((int(r["level"]), number(r["bonus"])))
    out = {}
    for r in read(D / "university_skills.csv"):
        most = int(r["maxLv"])
        out.setdefault(r["master"], []).append(dict(tag=r["tagEnum"], university=int(r["univLv"]), most=most, crew=int(r["civilianCost"]), last=r["isCapstone"] == "1", after=r["prereqs"],
                                                    price=[p for _, p in sorted(prices.get(r["buffCost"], []))][:most], gives=[b for _, b in sorted(growths.get(r["buffGrowth"], []))][:most]))
    return out


brought = experience()
wonders = {r["wonder"]: r for r in read(P / "wonders.csv")}
stretch = lambda attribute: lambda config, n: next((c.get(attribute) for c in config.iterfind("expansions/rampingCosts/cost") if c.get("number") == n), None)
land = sorted(renewed("land", read(T / "expansion_ramping_costs.csv"), ("number",), dict(costAmount=stretch("costAmount"), time=stretch("time"))), key=lambda r: int(r["number"]))
tables = dict(
    buildings={id: building(e) for id, e in BUILDINGS.items() if e in rises},
    wonders={id: dict(era=int(wonders["wonder_" + w]["first_age"]), price=int(wonders["wonder_" + w]["cost_amount"]), stages=int(wonders["wonder_" + w]["stages"]),
                      seconds=int(float(wonders["wonder_" + w]["time_min"]) * 60), crew=int(wonders["wonder_" + w]["citizens"]), gives=wonders["wonder_" + w]["bonuses"], xp=brought["wonder_" + w], tags=tags("wonder_" + w)) for id, w in WONDERS.items()},
    troops={id: troop(e) for id, e in {**{s: s for s in SAME}, **TROOPS, **{t: t for t in sorts if t.startswith("merc_")}}.items() if e in sorts},
    nations={id: {who: rows for who in ("soldier", "archer", "cavalry") for rows in [dict(troops=own(nation, who), post=own(nation, "defender_unique_" + who))] if rows["troops"]} for id, nation in NATIONS.items()},
    post={who: troop("defender_unique_" + who) for who in ("soldier", "archer", "cavalry")},
    technologies=technologies(), skills=skills(),
    land=dict(gold=[int(r["costAmount"]) for r in land], seconds=[round(float(r["time"]) * 60) for r in land], most=[int(r["amount"]) for r in read(T / "expansion_age_limits.csv")]),
    playerLevels=[int(r["xp_level_required_to_reach_age(ageLevelReqs)"]) for r in read(T / "town_center_levels.csv")],
    ramps={})
ramp = lambda config, item, n: next((c.get("costAmount") for m in config.iter("marketItem") if m.get("name") == item for c in m.iterfind("rampingCosts/cost") if c.get("number") == n), None)
for r in renewed("ramps", read(T / "market_ramping_costs.csv"), ("market_item", "number"), dict(costAmount=ramp)):
    tables["ramps"].setdefault(r["market_item"], []).append([r["costType"].lower(), int(r["costAmount"])])
# how many seconds the first one of a building takes, the second and so on: in no table of the research, so read from the newer configuration alone
tables["first"] = {id: [int(t.get("amount")) for t in m.iterfind("rampingTimes/time")] for m in newer.new.iter("marketItem") for id, e in BUILDINGS.items() if m.get("name") == e and m.find("rampingTimes/time") is not None}
# what a wonder can take in each age of its town: in no table either
for id, w in WONDERS.items():
    tables["wonders"][id]["hp"] = [int(m.get("amount")) for m in sorted(newer.entity("new", "wonder_" + w).iter("maxHealth"), key=lambda m: int(m.get("age")))]
(ROOT / "content/tables.json").write_text(json.dumps(tables, ensure_ascii=False, separators=(",", ":")).replace('{"era"', '\n{"era"').replace('{"name"', '\n{"name"') + "\n", encoding="utf-8")
print({k: len(v) for k, v in tables.items()}, [i for i in BUILDINGS if i not in tables["buildings"]], [i for i in TROOPS if i not in tables["troops"]])
print(len(newer.changed), "cells from the newer configuration:", dict(Counter(name[0] for name, *_ in newer.changed)))
print("left as they were, because they are not what the older configuration says:", newer.kept)
