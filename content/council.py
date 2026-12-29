"""The Council Chambers: councilors and what they give, the Committees they can form, recruiting, fusion, exchange and the collection.

Used by build_content.py. Names, duties and every number are those of the research (figures.json, "council"). It does not say how often each quality comes
when somebody is recruited: those odds are Astra's own.
"""
from research import FIGURES

F = FIGURES["council"]
DUTIES = dict(royalty="Royalty", warrior="Warrior", revolutionary="Revolutionary", scholar="Scholar", diplomat="Diplomat", leader="Leader", samurai="Samurai", admiral="Admiral")
CHAMBERS = ("home", "war")
QUALITIES = 5

# How the research calls troops, buildings and groups of them, and how growth does (see effects.py)
TROOPS = dict(heavyinfantry="soldier", rangedinfantry="archer", heavycavalry="cavalry", raider="rangedcav", wallminer="batteringram", mortar="lightsiege", guerrilla="commando",
              AFV="assaultvehicle", supplycart="supplywagon", mercenary="mercenaries", coalition_troops="coalition", barrackstroops="barracks", airtroops="airstrip", fighter="fighter",
              bomber="bomber", bazooka="bazooka", heavytank="heavytank", machinegun="machinegun", rangedsiege="rangedsiege", mrl="mrl", paratrooper="paratrooper",
              attackheli="attackheli", generals="generals", apc="apc", armoredcar="armoredcar", recon="recon", transport="transport", supportheli="supportheli")
HOUSES = dict(air_defense="airdefense", missile_silo="missilesilo", tower="tower", wall="walls", catapult="catapult", redoubt="redoubt", sniper_tower="snipertower",
              anti_tank_gun="ballistatower", defensive_tower="shooting", all_defensive_tower="shooting", ballista_tower="ballistatower", silo="missilesilo")
# Whatever is not simply hitpoints, damage or speed of somebody
OWN = {
    "decrease_duration_protect": "foe:lasts:protect", "increase_duration_protect": "lasts:protect", "increase_duration_sabotage": "lasts:sabotage",
    "decrease_library_oil_cost": "library:oil", "decrease_spawn_time_defender": "pace:guards", "increase_spawn_speed_defender": "pace:guards",
    "increase_atk_speed_defender": "guard:quick:all", "increase_movespeed_defender": "guard:speed:all", "increase_dmg_defender": "guard:damage:all",
    "increase_hp_defender": "guard:hp:all", "increase_hp_bunker_and_stable_defender": "guard:hp:bunkerdefender guard:hp:stabledefender",
    "increase_bonus_dmg_recon_scan": "scan", "increase_harvest_all": "gathering", "increase_harvest_food": "rate:food", "increase_harvest_gold": "rate:gold",
    "increase_harvest_oil": "rate:oil", "increase_healing_supplycart": "damage:supplywagon", "increase_healing_supplycart_and_heli": "damage:supplywagon damage:supportheli",
    "increase_looted_oil": "loot:oil", "increase_looted_resource_all": "loot", "increase_looted_resource_refund": "refund", "increase_protected_oil": "raided:oil",
    "increase_domination_bonus_resource_all": "domination", "increase_betrayal_troops_stolen": "turns:betrayal", "sniper_tower_aoe_dmg": "blasts:snipertower",
    "decoys_cast_explosion": "explodes:decoysoldier", "transport_cast_sabotage": "jams:transport", "towers_cast_explosion": "explodes:shooting", "wall_casts_signal_flare": "flares:walls"}
WHAT = {"dmg": ["damage"], "hp": ["hp"], "dmg_and_hp": ["damage", "hp"], "atk_speed": ["quick"], "movespeed": ["speed"]}
BUILT = {"damage": "guns", "hp": "strength", "quick": "quick"}  # the words for buildings


def growth(type):
    """Which kinds of growth a benefit of the research is."""
    if type in OWN:
        return OWN[type].split()
    less, rest = type.startswith("decrease_"), type.split("_", 1)[1]
    what = next(w for w in sorted(WHAT, key=len, reverse=True) if rest.startswith(w + "_"))
    enemy, out = rest[len(what) + 1:], []
    foe = enemy.startswith("enemy_")
    whole = enemy.removeprefix("enemy_")
    for who in [whole] if whole in TROOPS or whole in HOUSES else whole.split("_and_"):
        for verb in WHAT[what]:
            if who in HOUSES:
                assert foe == less, type  # only an enemy's buildings are made weaker
                out.append(f"{'foe:' if less else ''}{BUILT[verb]}:{HOUSES[who]}")
            else:
                out.append(f"{'foe:' if less else ''}{verb}:{TROOPS[who]}")
    return out


def boon(type, amounts):
    return dict(benefit=type, amounts=list(amounts))


def people():
    """Everybody with five benefits for each chamber: what each is worth by quality, 0 as long as it is not there."""
    return [dict(id=id, name=p["name"].strip(), house="councilchambers", duty=p["duty"].lower(), type="", hall="", mythical=False, home=[], war=[],
                 atHome=[boon(b["type"], b["amounts"]) for b in p["home"]], atWar=[boon(b["type"], b["amounts"]) for b in p["war"]]) for id, p in F["councilors"].items()]


def committees():
    """The first bonus comes when so many duties are taken care of, and the capstone with the last of them: as much as the lowest quality among the members says."""
    return [dict(id=id, name=c["name"], wing=c["wing"], head=c["head"], duties=[d.lower() for d in c["duties"]], gives=[boon(g["type"], [g["amount"]]) for g in c["gives"]],
                 capstone=boon(c["capstone"]["type"], c["capstone"]["byLowestRarity"])) for id, c in F["committees"].items()]


def types():
    boons = [b for p in people() for c in ("atHome", "atWar") for b in p[c]] + [b for c in committees() for b in [*c["gives"], c["capstone"]]]
    return list(dict.fromkeys(b["benefit"] for b in boons))


def kinds():
    """All kinds of growth that councilors and Committees can give: for effects.use."""
    return list(dict.fromkeys(k for t in types() for k in growth(t)))


def milestone(m):
    """What comes with it: Crowns, speed-ups, or councilors as from premium recruiting."""
    cards, crowns, items = 0, 0, {}
    for r in m["rewards"]:
        if r["key"] == "GEMS":
            crowns += r["amount"]
        elif r["key"] == "councilor_gacha_recruitment_salepremium_x5":
            cards += 5 * r["amount"]
        else:
            items[{"3": "s-any-60", "4": "s-any-360"}[r["level"]]] = r["amount"]
    return dict(count=m["collected"], cards=cards, brings=dict(share=0, loot=dict(crowns=crowns) if crowns else {}, goods=0, items=items))


def recruit(id, odds):
    one, many = F["recruit"][id], F["recruit"].get(id + "X11")
    return dict(id=id, crowns=one["crowns"], perDay=one.get("perDay", 0), many=many["cards"] if many else 0, manyCrowns=many["crowns"] if many else 0, odds=odds)


def council():
    swap, fusion = F["exchange"], F["fusion"]
    return dict(
        duties=[dict(id=k, name=n) for k, n in DUTIES.items()], benefits=[dict(id=t, kinds=growth(t)) for t in types()], committees=committees(),
        # how councilors are recruited: for nothing so many times a day, or for Crowns, one or eleven at once. The odds of the five qualities are Astra's own
        recruits=[recruit("standard", [72, 24, 4, 0, 0]), recruit("premium", [0, 62, 28, 8, 2]), recruit("legendary", [0, 0, 60, 30, 10])],
        # three of one quality make a new one of the same quality or, so often in a hundred, of the next one; after so many fusions there is one of the next quality for nothing
        better=fusion["betterPercentByRarity"], giftAfter=fusion["freeFusionAfter"][0],
        # whoever is Epic or better can be exchanged for somebody else of the same quality for a day; each time costs more Crowns, and the last time so many are there to choose from
        exchangeFrom=swap["fromQuality"], exchangeHours=swap["hours"], exchangeCrowns=swap["crowns"], exchangeOffers=swap["lastOffers"],
        # Crowns for everybody who comes for the first time, by quality, and what comes with the number of councilors who ever came
        casts=[dict(who=who, amounts=c["amounts"], radius=c["tiles"] * 1000, resisted=c["resistedPercent"]) for who, c in F["casts"].items()],
        welcome=F["collectionCrowns"], milestones=[milestone(m) for m in F["milestones"]])


def validate(content, kinds):
    errors, c = [], content["council"]
    all = {f["id"]: f for f in content["growth"]["finds"] if f["duty"]}
    if len(all) != 54 or len(c["committees"]) != 10 or len(c["duties"]) != 8:
        errors.append(f"54 councilors with 8 duties and 10 Committees are known, not {len(all)}, {len(c['duties'])} and {len(c['committees'])}")
    known, benefits, named = {d["id"] for d in c["duties"]}, {b["id"]: b for b in c["benefits"]}, {k["id"]: k for k in kinds}
    for f in all.values():
        if f["duty"] not in known: errors.append(f"{f['id']}: unknown duty {f['duty']}")
        for chamber in ("atHome", "atWar"):
            if len(f[chamber]) != QUALITIES: errors.append(f"{f['id']} needs five benefits: {chamber}")  # some have the same one twice
            for b in f[chamber]:
                if b["benefit"] not in benefits: errors.append(f"{f['id']}: nobody knows {b['benefit']}")
                if len(b["amounts"]) != QUALITIES or b["amounts"] != sorted(b["amounts"]): errors.append(f"{f['id']}: {b['benefit']} has to grow with the quality")
    errors += [f"the benefit {k} has no words" for b in benefits.values() for k in b["kinds"] if k not in named]
    for t in c["committees"]:
        others = [f["duty"] for f in all.values() if f["id"] != t["head"]]
        if t["head"] not in all: errors.append(f"nobody is the head of {t['name']}")
        errors += [f"{t['name']}: not enough councilors with the duty {d}" for d in set(t["duties"]) if t["duties"].count(d) > others.count(d)]
        if len(t["gives"]) != len(t["duties"]) - 1: errors.append(f"{t['name']} needs a bonus for every duty but the last")
    ladder, items = [m["count"] for m in c["milestones"]], {i["id"] for i in content["items"]}
    if ladder != sorted(set(ladder)): errors.append("the milestones of the collection must rise")
    errors += [f"a milestone brings {i}, which is unknown" for m in c["milestones"] for i in m["brings"]["items"] if i not in items]
    if any(len(r["odds"]) != content["growth"]["rankMost"] for r in c["recruits"]) or any(len(c[k]) != content["growth"]["rankMost"] for k in ("better", "welcome")):
        errors.append("a value of the council is missing for some quality")
    return errors


def table():
    """Who gives each benefit in each chamber, and what it is worth by quality: for looking at, see --council."""
    everybody = people()
    for chamber in ("atHome", "atWar"):
        print(chamber)
        for t in types():
            who = [(p["name"], b["amounts"]) for p in everybody for b in p[chamber] if b["benefit"] == t]
            if who:
                print(f"  {t:42} {' '.join(growth(t)):46} {len(who):2}x up to {max(a[-1] for _, a in who)}%  first {who[0][0]}")
