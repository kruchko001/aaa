"""The Manufactory: materials, components made of them, and munitions made of both.

Used by build_content.py. Names and all numbers are those of the research (figures.json, "manufactory"): how long everything takes and what it costs, what each
of the twenty levels of a munition takes and gives, who can carry it from which level on, and when the second place opens. The texts are Astra's own.
"""
from research import FIGURES

F = FIGURES["manufactory"]
LEVELS = 20
RARE = "platinum"  # nobody can steal it, and it does not come back
NAMES = dict(iron="Iron", carbon="Carbon", titanium="Titanium", platinum="Platinum", thermicbrass="Thermic Brass", plastic="Plastic", glass="Glass", polycarbonate="Polycarbonate",
             fibermesh="Fiber Mesh", siliconite="Siliconite", biofoil="Biofoil", stainlesssteel="Stainless Steel", titaniumalloy="Titanium Alloy", capacitor="Capacitor", module="Module",
             advancedwiring="Advanced Wiring", stabilizer="Stabilizer", modularsupport="Modular Support", thermoplastic="Thermoplastic", processor="Processor",
             superconductor="Superconductor", electrolessplating="Electroless Plating", bioplastic="Bioplastic")

# What a level can give, and which kind of growth that is (see effects.py): for troops, for a plane that only drops others, for a building that shoots, and
# for one that sends out defenders. Empty: it does nothing for them
VERBS = {
    "increase_healing_received": ("heal", "heal", "heal", ""), "increase_movement_speed": ("speed", "speed", "", ""), "increase_attack_speed": ("quick", "quick", "quick", ""),
    "increase_hitpoints": ("hp", "hp", "strength", "strength"), "increase_dmg": ("damage", "crew:damage", "guns", "crew:damage"), "increase_dmg_multiplier": ("breach", "", "", ""),
    "increase_range": ("farther", "farther", "farther", ""), "decrease_dmg": ("cover", "cover", "cover", "cover"), "decrease_dmg_structures": ("coverguns", "coverguns", "", ""),
    "decrease_dmg_defenders": ("coverunits", "coverunits", "", ""), "decrease_dmg_ground_troops": ("coverground", "coverground", "coverground", "coverground"),
    "decrease_dmg_moving": ("covermoving", "covermoving", "", ""), "decrease_dmg_stationary": ("coverstill", "coverstill", "cover", "cover"),
    "decrease_dmg_traps": ("covertraps", "covertraps", "", ""), "decrease_dmg_air_defense": ("coverair", "coverair", "", ""), "decrease_dmg_sam_battery": ("coversam", "coversam", "", ""),
    "increase_rally_effect": ("assaultrally", "assaultrally", "", ""), "protect_on_spawn": ("safe", "safe", "", "safe"), "protect_duration": ("safe", "safe", "", "safe"),
    "increase_spawn_speed": ("", "", "", "sooner"), "increase_unit_hitpoints": ("crew:hp", "crew:hp", "", "crew:hp"), "increase_max_deployed_troops": ("cargo", "cargo", "", "guards"),
    "deploy_target_immunity": ("unseen", "unseen", "", ""), "heal_while_stationary": ("mends", "mends", "mends", ""), "heal_in_tray": ("refits", "refits", "", ""),
    "spawn_unit_sabotage_immunity": ("", "", "", "loyal"), "spawn_suppress_immunity": ("", "", "", "steady"), "aoe_damage": ("burst", "", "", ""),
    "increase_aoe_damage_radius": ("burstfarther", "", "", ""), "spawn_paratrooper_on_death": ("survivor", "", "", ""), "attacks_slow_enemy": ("slows", "", "", ""),
    "wave_decoy_spawn": ("", "", "", "decoys"), "wave_machine_gun_spawn": ("gunners", "gunners", "", "gunners"), "decrease_tower_dmg": ("covertowers", "covertowers", "", ""),
    "rally_range": ("ralliedfarther", "ralliedfarther", "", ""), "rally_attack_dmg": ("rallieddamage", "rallieddamage", "", ""), "dmg_vs_ground_troops": ("hunts", "", "", ""),
    "decrease_air_troop_dmg": ("coverplanes", "coverplanes", "coverplanes", "coverplanes"), "spawn_dmg_increase": ("crew:damage", "crew:damage", "", "crew:damage"),
    "deploy_speed_boost": ("dash", "", "", ""), "increase_dmg_overtime": ("fury", "", "", ""), "one_time_heal": ("breath", "breath", "", ""),
    "increase_spd_at_range": ("farquick", "farquick", "farquick", ""), "increase_dmg_at_range": ("fardamage", "fardamage", "fardamage", "")}
AS = ("troop", "carrier", "gun", "house")
PROTECTED = 3  # seconds: the research only says that whoever comes out is protected, and then by how many seconds longer

# id: name, and what is said about it
MUNITIONS = {
    "m-plating": ("Reinforced Plating", "Plates that stop most of what troops can throw at them."),
    "m-kit": ("Field Kit", "Bandages and a quick hand: whoever has it gets up again."),
    "m-lining": ("Composite Lining", "Hard to hit as long as it moves."),
    "m-optics": ("L.R.E. Optics", "Sees farther, and strikes best from far away."),
    "m-relay": ("Communications Relay", "Everybody hears the call at the same moment."),
    "m-radio": ("Rapid Deployment Radio", "One word, and they are out of the door."),
    "m-braced": ("Braced Plating", "Stands like a rock, and grows angrier with every moment."),
    "m-camouflage": ("Adaptive Camouflage", "By the time somebody sees them, they are at the wall."),
    "m-rangefinder": ("H.A.V. Rangefinder", "Knows the distance before the driver does."),
    "m-bdar": ("B.D.A.R. Tools", "Whatever stands still for a moment is mended."),
    "m-transmitter": ("Obstruction Transmitter", "Their gunners only hear noise."),
    "m-jammer": ("DRFM Jammer", "Shows them a plane where there is none."),
    "m-alert": ("Emergency Alert System", "Wakes them all, and nobody turns coat."),
    "m-hte": ("H.T.E. Rounds", "Hits harder, whatever stands in the way."),
    "m-explosive": ("Explosive Rounds", "One shot, and everybody around feels it."),
    "m-seats": ("Ejection Seats", "The plane is lost. The pilot is not."),
}


def names():
    return [(i, NAMES[i]) for i in [*F["materials"], *F["components"]]]


def amount(level):
    return PROTECTED if level["benefit"] == "protect_on_spawn" else level["amount"]


def munitions():
    return [dict(id=id, name=name, info=info, level=F["munitions"][id]["manufactoryLevel"], fits=list(F["munitions"][id]["fits"]), fitsFrom=list(F["munitions"][id]["fits"].values()),
                 gives=[dict(kind=x["benefit"], tenths=round(amount(x) * 10), level=x["level"]) for x in F["munitions"][id]["levels"]],
                 recipes=[dict(x["cost"]) for x in F["munitions"][id]["levels"]]) for id, (name, info) in MUNITIONS.items()]


def wearers(units, buildings):
    """Everybody a munition fits, what the rules take them for, and the level from which on they have room for a second one."""
    seen = list(dict.fromkeys(f for m in munitions() for f in m["fits"]))
    by, out = {x["id"]: x for x in units + buildings}, []
    for id in [x["id"] for x in units + buildings if x["id"] in seen]:
        x = by[id]
        trained = x if "era" not in x or x["trainable"] else next(u for u in units if id in (u.get("cargo"), u.get("lets")) and u["trainable"])  # Paratroopers are as good as their plane
        kind = (AS[1] if (x.get("cargo") or x.get("lets")) and not x["levels"][-1]["damage"] else AS[0]) if "era" in x else AS[3] if x["levels"][0].get("guard") else AS[2]
        out.append({"id": id, "role": kind, "like": trained["id"], "second": F["secondPlaceAtTargetLevel"][id]})
    return out


def kinds(units, buildings):
    """All kinds of growth that munitions can give."""
    who = {w["id"]: AS.index(w["role"]) for w in wearers(units, buildings)}
    return list(dict.fromkeys(f"{VERBS[g['kind']][who[id]]}:{id}" for m in munitions() for id in m["fits"] for g in m["gives"] if VERBS[g["kind"]][who[id]]))


def manufactory(units, buildings):
    loot, each = F["loot"], next(iter(F["materials"].values()))["pieces"]
    return dict(
        # so many pieces are made at a time, of materials and of components; so many of these times can be ordered at once; and what a slot holds until it is full
        batch=each, orderMost=F["assemblySlotStorage"], holds=F["productionSlotStorage"], salvage=F["salvagePercent"], piecesMost=200,
        # by level of the Manufactory: slots for production and for assembly
        production=F["production"], assembly=F["assembly"],
        # attackers with so many stars who destroy it: percent of what waits in its slots that is lost, and that they carry off
        lootStars=loot["minStars"], lootLost=loot["defenderLosesPercent"], lootWon=loot["attackerGainsPercent"],
        materials=[dict(id=i, minutes=m["minutes"], crowns=m["crowns"], level=m["level"], rare=i == RARE) for i, m in F["materials"].items()],
        components=[dict(id=i, minutes=c["minutesPerOrder"], level=c["level"], ingredients=c["ingredientsPerOrder"]) for i, c in F["components"].items()],
        munitions=munitions(), wearers=wearers(units, buildings),
        # plain ones are made stronger by the law on munitions
        verbs=[dict(id=v, plain=F["benefits"][v]["law"], troop=t, carrier=c, gun=g, house=h) for v, (t, c, g, h) in VERBS.items()])


def validate(content):
    errors, M = [], content["manufactory"]
    house = next(b for b in content["buildings"] if b["id"] == "manufactory")
    materials, components = {m["id"]: m for m in M["materials"]}, {c["id"]: c for c in M["components"]}
    units, buildings, kinds_ = {u["id"]: u for u in content["units"]}, {b["id"]: b for b in content["buildings"]}, {k["id"] for k in content["growth"]["kinds"]}
    currencies = {c["id"] for c in content["currencies"]}
    if (len(materials), len(components), len(M["munitions"])) != (11, 12, 16):
        errors.append("11 materials, 12 components and 16 munitions are those of the research")
    if any(len(M[k]) != len(house["levels"]) for k in ("production", "assembly")):
        errors.append("the Manufactory needs a value for each of its levels")
    if any({m["pieces"] for m in F[k].values()} != {M["batch"]} for k in ("materials", "components")):
        errors.append("everything in the Manufactory is made in the same number of pieces")
    if {*materials, *components} - currencies:
        errors.append("a material or a component has no name")
    if [w["role"] for w in M["wearers"]].count("gun") + [w["role"] for w in M["wearers"]].count("house") != 10 or len(M["wearers"]) != 33:
        errors.append("23 troops and 10 defensive buildings carry munitions")
    for c in M["components"]:
        errors += [f"{c['id']} needs {m}, which comes later or never" for m in c["ingredients"] if m not in materials or materials[m]["level"] > c["level"]]
    for m in M["munitions"]:
        if len(m["gives"]) != LEVELS or len(m["recipes"]) != LEVELS:
            errors.append(f"{m['id']} has {len(m['gives'])} levels")
        for level, price in enumerate(m["recipes"], 1):
            errors += [f"{m['id']} level {level} needs {p}, which nobody can make" for p in price if p not in materials and p not in components]
        for id in m["fits"]:
            if id not in units and id not in buildings:
                errors.append(f"{m['id']} fits nobody called {id}")
            kind = next(w["role"] for w in M["wearers"] if w["id"] == id)
            words = {f"{VERBS[g['kind']][AS.index(kind)]}:{id}" for g in m["gives"] if VERBS[g["kind"]][AS.index(kind)]}
            errors += [f"nobody has words for {w}" for w in words if w not in kinds_]
    errors += [f"no munition gives {v}" for v in VERBS if not any(g["kind"] == v for m in M["munitions"] for g in m["gives"])]
    return errors


def table(content):
    """What the levels of every munition cost and give together, and how long that keeps the slots busy."""
    M = content["manufactory"]
    speed, slow = {c["id"]: c["minutes"] for c in M["components"]}, {m["id"]: m["minutes"] for m in M["materials"]}
    needs = {c["id"]: c["ingredients"] for c in M["components"]}
    worth = lambda p: slow[p] if p in slow else sum(n / M["batch"] * slow[i] for i, n in needs[p].items())  # minutes of a production slot for ten of them
    for m in M["munitions"]:
        made = sum(worth(p) * n / M["batch"] for r in m["recipes"] for p, n in r.items())
        built = sum(speed[p] * n / M["batch"] for r in m["recipes"] for p, n in r.items() if p in speed)
        total = {}
        for g in m["gives"]:
            total[g["kind"]] = total.get(g["kind"], 0) + g["tenths"] / 10
        print(f"{m['name']:24} opens at {m['level']:2}  production {made / 60:6.0f} h  assembly {built / 60:5.0f} h  first {m['recipes'][0]}  last {m['recipes'][-1]}")
        print(f"{'':24} {' '.join(f'{k} {v:g}' for k, v in total.items())}")
