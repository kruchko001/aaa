"""Laws, help, blessings, expeditions, coalitions, daily goals, strikes, wars, events and seasons: the data behind them.

Used by build_content.py, which hands over its helpers. Whatever the research counts is taken from content/figures.json as it is (see research.py). Where it
says nothing, the number is Astra's own, and the text above it says so. Names are those of the research; descriptions are Astra's own.
"""
import json
import re

import arms
import gives
import land
import people
import research

HOUR, DAY = 3600, 24
F, T, ERAS = research.FIGURES, research.FIGURES["trade"], research.ERAS
AGES = range(1, ERAS + 1)


def gains(**kinds):
    return [dict(kind=k.replace("__", ":"), amount=a) for k, a in kinds.items()]


# ---------------------------------------------------------------- alliance laws
BRANCHES = [("infrastructure", "Town Infrastructure I", "l-economic l-army l-defense l-city l-fortifications l-cannon"), ("ally", "Ally Relations", "l-gate l-experienced l-contributions l-costs l-forces"),
            ("education", "Education", "l-foodschool l-goldschool l-oilschool l-timetables"), ("treasury", "Treasury", "l-spending l-caravans l-crops l-banks l-drilling l-wells"),
            ("speedups", "Alliance Speed Ups", "l-helpbuilding l-helplibrary l-helpuniversity"), ("war", "War Efforts", "l-profits l-rubies l-costing l-command l-coalitions l-veterans"),
            ("military", "Military Infrastructure", "l-barracks l-tactics l-generals l-funding l-airstrip l-factory l-guards"),
            ("defense", "Defense Funding", "l-traps l-distraction l-castle l-reinforcements l-guidance l-overwhelming l-structures"), ("artifacts", "Ancient Artifacts", "l-artifacts"),
            ("influence", "Influence", "l-council"), ("manufactory", "Magnificent Manufactory", "l-munitions"), ("front", "United Front", "l-leadership l-advanced l-hitters l-support l-reaction")]
# What the research calls the effect of a law, and which words of Astra stand for it. *n: so many of Astra's for one of theirs; =n: Astra's own number, since the
# research only says that something happens. Nothing behind it: it is told by the one before it, or Astra has nothing it could act on (see LEFT)
WORDS = """
reduce_economy_building_cost off:economy
reduce_defenses_building_cost off:defence
reduce_defenses_building_cost_oil off:defence:oil
reduce_army_building_cost off:army
reduce_army_building_cost_oil off:army:oil
reduce_city_center_upgrade_cost off:core
reduce_wall_upgrade_cost price:walls
reduce_wall_upgrade_cost_manual manuals:wall
parliamentary_defenses_unlock parliament:cannon
parliamentary_defenses_damage guns:parliament
parliamentary_defenses_health strength:parliament
parliamentary_defenses_speed quick:parliament
parliamentary_defenses_range farther:parliament
alliance_gate_cost_reduction price:alliancegate
alliance_gate_time_reduction time:alliancegate
alliance_gate_citizen_reduction citizens:alliancegate
ally_relations_succesful_attack allianceXp:first
ally_relations_attack_forty allianceXp:forty
ally_relations_attack_sixty allianceXp:sixty
ally_relations_war_won allianceXp:win
increase_legal_contribution_crown lawPoints:crowns
increase_legal_contribution_2nd lawPoints:2
increase_legal_contribution_3rd lawPoints:5
increase_legal_contribution_4th lawPoints:10
increase_legal_contribution_5th lawPoints:20
legal_cost_reduction lawCost
allied_forces_donation guests
food_budget_reduction university:food
gold_budget_reduction university:gold
oil_budget_reduction university:oil
university_time_reduction university:time
food_production_increase rate:food
gold_production_increase rate:gold
oil_production_increase rate:oil
alliance_speedup_level_building help:building
alliance_speedup_assist_count_building
alliance_speedup_cooldown_building
alliance_speedup_level_library help:library
alliance_speedup_assist_count_library
alliance_speedup_cooldown_library
alliance_speedup_level_university help:university
alliance_speedup_assist_count_university
alliance_speedup_cooldown_university
war_profits_gold_bonus warReward:gold
war_profits_food_bonus warReward:food
war_profits_oil_bonus warReward:oil
ruby_excavations_bonus rubies
coalition_ntg_chance_tea luck:tea
coalition_ntg_chance_timber luck:timber
coalition_ntg_chance_cheese luck:cheese
coalition_ntg_chance_salt luck:salt
coalition_ntg_chance_scrolls luck:scrolls
coalition_ntg_chance_silk luck:silk
coalition_ntg_chance_porcelain luck:porcelain
coalition_ntg_chance_marble luck:marble
coalition_ntg_discount cost:coalition:goods
coalition_ntg_discount_level_5 cost:coalition:goods:5
command_foundations_gold warRoom:gold
command_foundations_food warRoom:food
command_foundations_ruby warRoom:rubies
command_foundations_oil warRoom:oil
command_foundations_defender commandGuards
coalition_training_boost coalitionArms
war_barracks_boost_hitpoints war:hp:barracks
war_barracks_boost_damage war:damage:barracks
war_mercenary_boost_hitpoints war:hp:mercenaries
war_mercenary_boost_damage war:damage:mercenaries
war_factory_boost_hitpoints war:hp:factory
war_factory_boost_damage war:damage:factory
war_airstrip_boost_hitpoints war:hp:airstrip
war_airstrip_boost_damage war:damage:airstrip
war_generals_boost_hitpoints war:hp:generals
war_generals_boost_damage war:damage:generals
military_funding_barracks off:barracks
military_funding_tactics off:tactics
military_funding_generals off:generals
military_funding_coalitions off:embassy
military_funding_airstrip off:airstrip:oil
military_funding_factory off:factory:oil
parliamentary_guards_active parliament:guards
parliamentary_guards_time pace:parliament*4
parliamentary_guards_range sees:parliament
parliamentary_guards_partisan guards:parliament
reduce_trap_upgrade_time off:time:trap
trap_caltrops_trigger_range farther:caltrops
trap_spike_pit_damage_range wider:spiketrap
trap_tripwire_attack_speed alarm:quick
trap_tripwire_move_speed alarm:speed
trap_decoy_trigger_range farther:decoytrap
trap_decoy_distraction_range lures:decoytrap
TECH_CASTLE_ATTACK_BONUS guns:castle
castle_spawn_detection_radius sees:castle
stable_defender_hitpoint_bonus crew:hp:stables
garrison_defender_hitpoint_bonus crew:hp:garrison
TECH_STABLE_DEFENDER_BONUS guards:stables
all_defensive_tower_hitpoint_and_attack_bonus strength:shooting + guns:shooting
tower_bazooka_defender_spawn_interval_reduction pace:rocketarsenal
TECH_ARTIFACT_MODIFIER_STRENGTH artifacts
TECH_COUNCILOR_MODIFIER_STRENGTH councilors
TECH_MUNITION_MODIFIER_STRENGTH munitions
TECH_UF_EL_DETACHMENT_A_LEADER_HITPOINTS_BONUS hp:leader:1
TECH_UF_EL_DETACHMENT_A_LEADER_DAMAGE_BONUS damage:leader:1
TECH_UF_EL_DETACHMENT_A_LEADER_VICTORY_STAR_DAMAGE_BONUS star:damage:1
TECH_UF_EL_DETACHMENT_B_LEADER_HITPOINTS_BONUS hp:leader:2
TECH_UF_EL_DETACHMENT_B_LEADER_DAMAGE_BONUS damage:leader:2
TECH_UF_EL_DETACHMENT_B_LEADER_VICTORY_STAR_HEAL star:mends:2
TECH_UF_EL_DETACHMENT_C_LEADER_HITPOINTS_BONUS hp:leader:3
TECH_UF_EL_DETACHMENT_C_LEADER_DAMAGE_BONUS damage:leader:3
TECH_UF_EL_DETACHMENT_C_LEADER_VICTORY_STAR_DEPLOY_TROOP star:sends:3
TECH_UF_EL_NON_PLANE_TROOP_MOVEMENT_SPEED_BONUS star:speed
TECH_UF_EL_NON_PLANE_TROOP_MOVEMENT_SPEED_BONUS_DURATION
TECH_UF_AT_WAR_TACTIC_TRAINING_COST_REDUCTION cost:tactics
TECH_UF_AT_ASSAULT_RALLY_DURATION_BONUS seconds:assaultrally
TECH_UF_AT_SABOTAGE_DURATION_BONUS seconds:sabotage
TECH_UF_AT_BARRAGE_DAMAGE_BONUS tactic:barrage
TECH_UF_AT_FIRST_AID_HEALING_BONUS tactic:firstaid
TECH_UF_AT_PROTECT_WAR_TACTIC_POWER_BONUS tactic:protect
TECH_UF_AT_DEMOLITION_DAMAGE_BONUS tactic:demolition
TECH_UF_AT_DECOY_HITPOINTS_BONUS hp:decoysoldier
TECH_UF_AT_BETRAYAL_TRAITORS_BONUS turns:betrayal
TECH_UF_AT_WAR_TACTIC_CAPACITY_BONUS room:waracademy
TECH_UF_HH_DETACHMENT_A_RALLY_COOLDOWN_REDUCTION rally:seconds:1
TECH_UF_HH_DETACHMENT_A_TROOP_HITPOINTS_BONUS hp:detachment:1
TECH_UF_HH_DETACHMENT_A_TROOP_DAMAGE_BONUS damage:detachment:1
TECH_UF_HH_DETACHMENT_A_TROOP_BONUSDAMAGE_BONUS last:damage:1
TECH_UF_HH_DETACHMENT_A_TROOP_BONUSDAMAGE_BONUS_DURATION
TECH_UF_HH_DETACHMENT_A_TROOP_BONUSDAMAGE_BONUS_HEALTH_THRESHOLD
TECH_UF_HH_DETACHMENT_A_RALLY_TROOP_DAMAGE_BONUS rallied:damage:1
TECH_UF_HH_NON_PLANE_TROOP_DAMAGE_BONUS damage:line
TECH_UF_CS_DETACHMENT_B_RALLY_COOLDOWN_REDUCTION rally:seconds:2
TECH_UF_CS_DETACHMENT_B_TROOP_HITPOINTS_BONUS hp:detachment:2
TECH_UF_CS_DETACHMENT_B_TROOP_DAMAGE_BONUS damage:detachment:2
TECH_UF_CS_DETACHMENT_B_TROOP_HEAL last:mends:2
TECH_UF_CS_DETACHMENT_B_TROOP_HEAL_DURATION
TECH_UF_CS_DETACHMENT_B_TROOP_HEAL_HEALTH_THRESHOLD
TECH_UF_CS_DETACHMENT_B_RALLY_HEAL rallied:mends:2
TECH_UF_CS_DETACHMENT_B_RALLY_HEAL_DURATION
TECH_UF_CS_NON_PLANE_TROOP_HITPOINTS_BONUS hp:line
TECH_UF_QRF_DETACHMENT_C_RALLY_COOLDOWN_REDUCTION rally:seconds:3
TECH_UF_QRF_DETACHMENT_C_TROOP_HITPOINTS_BONUS hp:detachment:3
TECH_UF_QRF_DETACHMENT_C_TROOP_DAMAGE_BONUS damage:detachment:3
TECH_UF_QRF_DETACHMENT_C_TROOP_ATTACK_SPEED_BONUS last:quick:3
TECH_UF_QRF_DETACHMENT_C_TROOP_ATTACK_SPEED_BONUS_DURATION
TECH_UF_QRF_DETACHMENT_C_TROOP_ATTACK_SPEED_BONUS_HEALTH_THRESHOLD
TECH_UF_QRF_DETACHMENT_C_RALLY_TROOP_RANGE_BONUS_TENTHS rallied:tiles:3/10
TECH_UF_QRF_NON_PLANE_TROOP_MOVEMENT_SPEED_BONUS speed:line
"""
WORDS = {line.split(" ", 1)[0]: line.split(" ", 1)[1].split(" + ") if " " in line else [] for line in WORDS.strip().splitlines()}
# How long something lasts, and from which share of the hitpoints on: the same for all of them, and in build_content.py (BONDS)
LEFT = sorted(tag for tag, words in WORDS.items() if not words and not tag.startswith("alliance_speedup"))
assert all(tag.endswith(("_DURATION", "_HEALTH_THRESHOLD")) for tag in LEFT), LEFT


def of(tag, amount):
    """[(kind, amount)] of a law. What the Library and the University know as well has its words in gives.py."""
    if tag in WORDS:
        return [(re.split(r"[*/]", word)[0], amount // int(word.partition("/")[2] or 1) * int(word.partition("*")[2] or 1)) for word in WORDS[tag]]
    return [(kind, tenths // 10) for kind, tenths in gives.of(tag, amount)]


# which laws the research means by the names it calls them where they open others
AFTER = {"ti1_town_finance_army": "l-army", "ti1_town_finance_economic": "l-economic", "ti1_town_finance_defense": "l-defense", "ti1_city_center_finance": "l-city",
         "ti1_town_fortifications": "l-fortifications", "ar_gate_improvements": "l-gate", "ar_ally_relations": "l-experienced", "ar_legal_contributions": "l-contributions", "ar_legal_costs": "l-costs",
         "education_food_budget": "l-foodschool", "education_gold_budget": "l-goldschool", "education_oil_budget": "l-oilschool", "treasury_food_production": "l-spending",
         "treasury_gold_production": "l-caravans", "treasury_food_storage": "l-crops", "treasury_gold_storage": "l-banks", "speedups_building": "l-helpbuilding", "speedups_library": "l-helplibrary",
         "we_war_profits": "l-profits", "we_ruby_excavations": "l-rubies", "we_coalition_costing": "l-costing", "we_command_foundations": "l-command", "we_coalition_training": "l-coalitions",
         "mi_funding_barracks": "l-barracks", "mi_funding_tactics": "l-tactics", "mi_funding_generals": "l-generals", "mi_funding_coalitions": "l-funding", "mi_funding_airstrip": "l-airstrip",
         "mi_funding_factory": "l-factory", "df_trap_efficiency": "l-traps", "df_defensive_distraction": "l-distraction", "df_fortified_castle": "l-castle",
         "df_rallied_reinforcements": "l-reinforcements", "df_general_guidance": "l-guidance", "df_overwhelming_fire": "l-overwhelming", "uf_effective_leadership": "l-leadership",
         "uf_advanced_tactics": "l-advanced"}


def laws(b):
    """52 laws in 12 branches with 10 levels each; paid in food, gold or oil; the price rises with every contribution of a day; those after the 15th cost Crowns.
    gives: for each level all that the law gives from then on."""
    known, out = F["laws"], []
    for branch, _, members in BRANCHES:
        for id in members.split():
            row, levels = known["laws"][id], {}
            for n, lv in enumerate(row["levels"]):
                for tag, x in lv["total"].items():
                    for kind, amount in of(tag, x["amount"]):
                        levels.setdefault(kind, [0] * len(row["levels"]))[n] += amount
            for kind in levels:
                if kind.startswith("help:"):  # the research counts the minutes in six steps of their own; HELP has minutes, helpers and waiting time for each of the ten levels of the law itself
                    levels[kind] = list(range(1, len(row["levels"]) + 1))
            out.append(dict(id=id, name=row["name"], branch=branch, pays=row["resource"] or "", after=[AFTER[p["id"]] for p in row["prereq"]], points=[lv["points"] for lv in row["levels"]],
                            gives=[dict(kind=k, levels=a) for k, a in levels.items()]))
    assert {int(p["level"]) for row in known["laws"].values() for p in row["prereq"]} == {5}
    amounts = [{k: n for k, n in known["amountsByAge"].get(str(e), {}).items() if n} for e in AGES]
    return dict(most=10, nextAt=5, branches=[dict(id=id, name=name) for id, name, _ in BRANCHES], laws=out, each=1, times=known["times"],
                odds=[known["oddsByParliamentLevel"][str(n)] for n in range(1, len(known["oddsByParliamentLevel"]) + 1)], amounts=amounts,
                shares=known["sharesPerMille"], oilShares=known["sharesOilPerMille"], crowns=known["crowns"])


HELP = dict(minutes=F["laws"]["help"]["minutesPerHelperByLawLevel"], helpers=F["laws"]["help"]["helpersByLawLevel"], waitHours=F["laws"]["help"]["cooldownHoursByLawLevel"])


LOTUS = research.MORE["wonders"]["lotustemple"]


# ---------------------------------------------------------------- blessings, peace treaties and what else lies in the inventory
def items(b):
    def item(id, name, works, info, **kinds):
        """works: minutes. It works that long; or until one has attacked, or was attacked, so many times."""
        return dict(id=id, name=name, works=works, info=info, gives=gains(**kinds))

    def rows(known, id, name, info, *kinds, **more):
        """A blessing that is there in several sizes, as the research has it. info: {0} is how much, {1} how long."""
        out = []
        for lv in T["blessingsAll"][known]["levels"]:
            n, amount = lv["level"], lv["effects"][0]["amount"]
            attacks, defences, minutes = lv.get("maxAttackUses", 0), lv.get("maxDefenseUses", 0), max(0, lv.get("duration") or 0)
            when = land.serves(attacks, defences, minutes)
            out.append(dict(item(id if n == 1 else f"{id}-{n}", name if n == 1 else f"{name} {'I' * n}", minutes, info.format(amount, when), **{k: amount for k in kinds}),
                            **{k: v for k, v in dict(attacks=attacks, defences=defences).items() if v}, **more))
        return out

    have = [
        *rows("boost_farm_harvest_time", "b-crop", "Crop Blessing", "Farms produce {0}% more food, {1}", "rate__food"),
        *rows("boost_caravan_harvest_time", "b-commerce", "Commerce Blessing", "Caravans bring {0}% more gold, {1}", "rate__gold"),
        *rows("boost_attack_healing", "b-medic", "Medic Blessing", "Healing is {0}% stronger, {1}", "healing"),
        *rows("boost_wall", "b-wall", "Wall Blessing", "Walls, Gates and Bastions have {0}% more hitpoints, {1}", "strength__walls"),
        *rows("boost_freeunderfifteen", "b-construction", "Construction Blessing", "Building, research and the recovery of Generals cost no Crowns to finish in their last {0} minutes, {1}", "free__building"),
        item("p-short", "Peace Treaty (12h)", 12 * 60, "Nobody can attack your town for 12 hours", treaty=1),
        item("p-long", "Peace Treaty (1d)", 24 * 60, "Nobody can attack your town for a day", treaty=1),
        # it is put on by the pass and never lies in the inventory; how much it gives is Astra's own
        item("event-pass", "Event Pass", 0, "Production of food, gold and oil is 30% higher until the event ends", rate__food=30, rate__gold=30, rate__oil=30),
        # the Lotus Temple gives these for some hours; the second one only if there is peace
        *[item(id, name, 0, info + ": 30% more food, gold and oil, and 30% more from the roads", rate__food=LOTUS["boost_harvest_food"], rate__gold=LOTUS["boost_harvest_gold"], rate__oil=LOTUS["boost_oil_harvest_time"], toll=LOTUS["boost_toll_bonus"])
          for id, name, info in (("lotus", "Lotus Bloom", "The Lotus Temple is open"), ("lotuspeace", "Lotus Bloom in Peace", "The Lotus Temple opened during a Peace Treaty"))]]
    again = [item(f"b-retrain-{n}", f"Instant Retrain Blessing ({n}h)", n * 60, f"The troops you lost can be brought back at once and without a price, {land.lasting(n * 60)}", retrain=1) for n in (1, 8, 24)]
    guests = [dict(item("r-" + way, f"{name} Recruitment", 0, f"A councilor comes as from {name} recruiting, without a price"), invites=way) for way, name in (("premium", "Premium"), ("legendary", "Legendary"))]
    house = lambda id, name, info: dict(item("e-" + id, name, 0, info), builds=id)
    houses = [house("safehouse", "Safe House", "Stands in your town for a week and brings trade goods every 8 hours"),
              house("petroleumreserve", "Strategic Petroleum Reserve", "Stands in your town for a week and brings oil every 23 hours"),
              house("frenchconsulate", "French Consulate", "Stands in your town for a week and sends an army every 8 hours, until you have two"),
              house("presentworkshop", "Present Workshop", "Stands in your town for a week, with a present every 8 hours")]
    return have + again + guests + land.items(item) + chests(b) + shipments() + houses


# ---------------------------------------------------------------- the armies that expeditions bring
# Troops the research has for these armies alone, or for events, and who takes their place here at the level of that age
LIKE = dict(event_merc_medieval_elephantarcher="m-warelephant", event_merc_gunpowder_elephantsiege="m-mahout", event_flamethrower="machinegun", event_avre="batteringram", event_voltigeur="archer")
CALLED = dict(afv="assaultvehicle", attack_heli="attackheli", expedition_sepoy="sepoy", expedition_greek_fire_thrower="greekfirethrower", **{m["unit"]: hired[2] for m, hired in zip(T["mercenaries"].values(), people.HIRED)})

# They fight for whoever has found them: nobody can put them into the War Base of an ally
OWN = {"x-supply-convoy", "x-legionary", "x-baltimore-fencibles", "x-rok", "x-azad-kashmir", "x-wall-breacher", "x-anti-tank", "x-armored-assault", "x-tank-skirmish", "x-ranged-support", "x-missile-looting",
       "x-explosive-agency", "x-enduring-assault", "x-raiding-protection"}


def army(known):
    """Which army of Astra it is: expedition_summon_egyptian_army_age3_level_1 is x-egyptian."""
    return "x-" + re.sub(r"_army$", "", re.sub(r"_age\d+_level_\d+$", "", known.removeprefix("expedition_summon_"))).removeprefix("expedition_").replace("_", "-")


def armies():
    """Nobody can train them: they come with expeditions and wait in the Stronghold. crew: who else comes along."""
    out = []
    for known, a in T["expeditionArmies"].items():
        age = a["age"] or int(re.search(r"_age(\d+)", known)[1])
        crew = []
        for t in a["troops"]:
            unit = LIKE.get(t["unit"]) or CALLED.get(t["unit"], t["unit"])
            level = max(1, people.top(people.BY[unit], age)) if t["unit"] in LIKE else t["level"]
            assert 1 <= level <= len(people.BY[unit]["levels"]), (known, unit, level)
            crew.append(dict(unit=unit, count=t["amount"], level=level))
        out.append((army(known), a["name"], age, crew))
    # a single plane of its own; the research has no level for it, so it is as good as those of its age. There it is no Fighter for whatever names these, hence apart below
    out.append(("x-zero", "Zero", 10, [dict(unit="fighter", count=1, level=people.top(people.BY["fighter"], 10))]))
    # three wagons as in the research, where they are troops of their own and heal as much as the first ones of Astra
    out.append(("x-supply-convoy", "Supply Convoy Army", 5, [dict(unit="supplywagon", count=3, level=1)]))
    kinds = {}
    for id, name, age, crew in out:
        many = {}
        for c in crew:  # two of the same name are told as one
            many[people.BY[c["unit"]]["name"]] = many.get(people.BY[c["unit"]]["name"], 0) + c["count"]
        names = [f"{count} \u00d7 {name}" for name, count in many.items()]
        first = crew[0]
        kinds.setdefault(id, dict(id=id, name=name, era=1, kind="troops", unit=first["unit"], radius=2000, amounts=[first["count"]], unitLevels=[first["level"]], crew=crew[1:], pulses=1, everyMs=100,
                                  trainSeconds=0, facility="stronghold", space=1, costs=[], info=f"Fight for you once, wherever you call them: {', '.join(names)}.", **({} if id in OWN else dict(donated=True)), **(dict(apart=True) if id == "x-zero" else {})))
    assert len(kinds) == len(out) and OWN < set(kinds)
    return list(kinds.values())


# ---------------------------------------------------------------- what rewards consist of
def gift(share=0, crowns=0, supplies=0, rubies=0, goods=0, researchers=0, benefactors=0, blueprints=0, sapphires=0, platinum=0, national=0, **items):
    """share: percent of what a goal of the day pays in one's own age, in food, gold and oil. goods, national: so many common trade goods, or such as a nation is known for."""
    return dict(share=share, goods=goods, **(dict(national=national) if national else {}),
                loot={k: v for k, v in (("crowns", crowns), ("supplies", supplies), ("rubies", rubies), ("researchers", researchers), ("benefactors", benefactors),
                                        ("blueprints", blueprints), ("sapphires", sapphires), ("platinum", platinum)) if v},
                items={k.replace("_", "-"): v for k, v in items.items()})


PLAIN = dict(ARTIFACT_SUPPLIES="supplies", ARTIFACT_UNLOCK1="researchers", ARTIFACT_UNLOCK2="benefactors")
STORED = {"food", "gold", "oil", "crowns", "rubies", "platinum", "sapphires", *T["crownValue"]}
BLESSED = dict(boost_attack_hitpoints="b-armor", boost_hitpoints="b-fortification", boost_attack_resources="b-loot", boost_more_animals="b-animal", boost_air_unit_hitpoints="b-air",
               boost_farm_harvest_time="b-crop", boost_caravan_harvest_time="b-commerce", boost_attack_healing="b-medic", boost_wall="b-wall", boost_instant_retrain="b-retrain-24",
               boost_instant_retrain_1="b-retrain-1", boost_instant_retrain_8="b-retrain-8", treaty_expedition_medium="p-short", councilor_gacha_recruitment_salepremium="r-premium",
               councilor_gacha_recruitment_legendary="r-legendary", councilor_gacha_recruitment_alloddsup="r-legendary", artifact_Legendary_Winged_Victory_Samothrace="legendary-war",
               # Astra has one building of events that sends an army; the research has one for each kind of army
               event_tank_workshop="e-frenchconsulate", event_elephant_stable="e-frenchconsulate", event_hanger="e-frenchconsulate", event_fortified_strongpoint="e-frenchconsulate",
               expedition_zero="x-zero", mystery_box_TOG_Chest_Everything_1="glory-everything")
SPEEDS = dict(archive_speedup_generic="any", archive_speedup_building="building", archive_speedup_research="study")
TOKENS = dict(researchers=10, benefactors=10)  # the research does not tell what a Legendary Token is for; Astra's own: what an artifact is unlocked with


def called(what, level=None):
    """(where it goes: loot or items; what Astra calls it; how many of them one is)"""
    what, _, n = what.partition("!")
    level = int(n or level or 1)
    if what in PLAIN or what in STORED:
        return "loot", PLAIN.get(what, what), 1
    if what in T["shipmentContents"]:
        return "items", research.delivery(what)[0], 1
    if what in SPEEDS:
        return "items", f"s-{SPEEDS[what]}-{T['speedups'][what][str(level)] // 60}", 1
    if what == "archive_upgrade_wall":
        return "items", "u-wall", 1
    if what in BLESSED:
        return "items", BLESSED[what] + (f"-{level}" if level > 1 else ""), 1
    if what.startswith("expedition_"):
        return "items", army(what), 1
    if m := re.fullmatch(r"mystery_box_TOG_Chest_TT_([SABC])_.+", what):
        return "items", "glory-" + m[1].lower(), 1
    if m := re.fullmatch(r"mystery_box_TOG_Chest_DroneDirective_(\w+?)_\w+", what):
        return "items", "glory-" + dict(Uncommon="directive", Rare="directive-2", Legendary="directive-3")[m[1]], 1
    if m := re.fullmatch(r"item_artifact_war_random_quality(\d)", what):
        return "items", f"a{m[1]}-war", 1
    raise SystemExit(f"systems.py does not know the reward {what}")


def reward(all):
    """The reward of [(what the research calls it, how many, its level)]."""
    out = gift()
    for what, n, level in all:
        if what == "legendaryTokens":
            for k, each in TOKENS.items():
                out["loot"][k] = out["loot"].get(k, 0) + each * n
            continue
        where, name, each = called(what, level)
        out[where][name] = out[where].get(name, 0) + each * n
    return out


def listed(rows):
    """The same of [{"gold": 10000}, {"what": .., "amount": .., "level": ..}]."""
    return reward([(r["what"], r["amount"], r.get("level")) if "what" in r else (*r.popitem(), None) for r in (dict(r) for r in rows)])


def tiers(rewards, first=1):
    """[reward for each age], as steps that count from an age on."""
    out = []
    for age, r in enumerate(rewards, first):
        if not out or out[-1]["brings"] != r:
            out.append({"from": age, "brings": r})
    return out


# ---------------------------------------------------------------- shipments
def small(n, age=""):
    """So many of each small shipment that an age knows; without an age those that neighbors send."""
    known = [f"Shipment_{age.replace(' ', '_')}_Small_{what}" for what in ("Food", "Gold", "Oil")] if age else ["Shipment_Food02", "Shipment_Gold02"]
    return {research.delivery(what)[0]: n for what in known if what in T["shipmentContents"]}


def shipments():
    """Deliveries that wait in the inventory until somebody opens them, by what is in them and how much. Names and amounts are those of the research. One that is named after an age brings exactly
    what it says, other food and gold half as much more or less, by chance. There are those that the research pays with, and those that lie in the chests below."""
    kinds = dict(food="", gold="", oil="", COLLECTIBLE="Chance chooses them from those that are found everywhere.", COALITION="Chance chooses them from those that nations are known for.")
    paid = {*re.findall(r"Shipment_\w+", json.dumps({k: v for k, v in F.items() if k != "trade"})), *research.AGELESS, "Shipment_Stone_Small_Food", "Shipment_Stone_Small_Gold"}
    out = []
    for known in sorted(paid, key=lambda known: (list(kinds).index(T["shipmentContents"][known]["what"]), T["shipmentContents"][known]["amount"], known)):
        what, n = T["shipmentContents"][known].values()
        id, name = research.delivery(known)
        more = dict(shipment=True, sign="goods" if kinds[what] else what)
        if known in research.AGELESS and not kinds[what]:
            more["spread"] = F["battle"]["scalars"]["SHIPMENT_RANDOMNESS"]
        info = kinds[what] or ("By chance it is up to half more or less. " if "spread" in more else "") + "It comes into your stores when you open this. What finds no room there is lost."
        out.append(dict(chest(id, name, info, gift(goods=n) if what == "COLLECTIBLE" else gift(national=n) if what == "COALITION" else dict(gift(), loot={what: n})), **more))
    army = chest("ship-supply-convoy", "Supply Convoy Army", "It waits until there is room for it in your Stronghold.", gift(x_supply_convoy=1))
    return out + [dict(army, shipment=True, sign="army")]


# ---------------------------------------------------------------- expeditions
def expeditions(b):
    """75 destinations, five for each level of the Dock; slots at Dock level 1, 4 and 7; another offer after 24 hours or for 30 Crowns."""
    E, ports, chests = F["expeditions"], [], []
    for p in E["ports"]:
        at = p["dockFrom"]
        assert p["dockTo"] == at + 1 and p["citizens"] == 1 and p["hours"] == int(p["hours"]), p["name"]
        rewards = [r for r in p["rewards"] if r["type"] != "CHEST"]
        assert [r["what"] for r in p["rewards"] if r["type"] == "CHEST" and r["withGeneral"]] == [f"reward_chest_{at:02}"], p["name"]
        ports.append(dict(id=p["id"], name=p["name"], dock=at, hours=int(p["hours"]), brings=reward([(r["what"], r["amount"], r.get("level")) for r in rewards])))
    for n in range(1, len(E["chests"]) + 1):
        finds = []
        for d in E["chests"][f"reward_chest_{n:02}"]["drops"]:
            where, name, each = called(d["what"], d.get("level"))
            assert where in ("loot", "items") and each == 1, d
            finds.append({"what": name, "plain": round(d["base"] * 100), "each": round((d["perGeneralLevel"] or 0) * 100), "weight": d["weight"], "from": d["minGeneralLevel"]})
        chests.append(finds)
    # chests: what a general finds on the way, by the level of the Dock that knows the port: one of these, by weight, if the general has come so far. In hundredths
    return dict(ports=ports, slotAt=[1, 4, 7], offerHours=24, nextCrowns=30, generalAt=4, chests=chests)


# ---------------------------------------------------------------- coalitions and the travelling merchant
FRIENDS = [("a-aztecs", "attack", "Eagle Warriors fight in your attacks."), ("a-mongols", "attack", "Mangonels fight in your attacks."), ("a-cherokee", "attack", "Ghigaus fight in your attacks."),
           ("a-americans", "attack", "Marines fight in your attacks."), ("a-ethiopians", "attack", "Kagnew Infantry fights in your attacks."), ("a-egyptians", "defence", "Chariot Archers guard your War Base."),
           ("a-maori", "defence", "Toa guard your War Base."), ("a-indians", "defence", "Urumis guard your War Base."), ("a-russians", "defence", "T-34 Tanks guard your War Base."),
           ("a-filipinos", "defence", "MD 500 Defenders guard the air over your War Base.")]
SENT = dict(eagle_warrior="eaglewarrior", defender_chariot_archer="chariotarcher", defender_toa="toa", defender_urumi="urumi", defender_t34="t34", kagnew_infantry="kagnew", defender_md_500_defender="md500")
# what else they do for the army or the town of whoever has formed them. Whatever is the same at every level is a switch here, and its numbers are in build_content.py (BONDS)
AID = dict(boost_coalition_detachment_a_damage="damage:detachment:1", boost_coalition_detachment_b_health="hp:detachment:2", boost_coalition_detachment_c_attack_speed="quick:detachment:3",
           boost_coalition_buildings_damage="guns:shooting", boost_coalition_building_health="strength:armed", boost_coalition_defenders_damage="guard:damage:all",
           boost_coalition_defenders_health="guard:hp:all", boost_coalition_shooting_buildings_range="farther:armed",
           boost_coalition_no_detachment_move_speed="speed:loose", boost_coalition_commander_damage_increase="standard:damage", boost_coalition_commander_damage_reduce="standard:cover",
           boost_coalition_disarmed_traps_count="disarms", boost_coalition_ranged_infantry_count="archers:guards", boost_coalition_cannon_count="cannons:guards")
SWITCH = dict(boost_coalition_interval_between_hit_ignore="ward", boost_coalition_troop_damage_increase_tenths="pack", boost_coalition_retaliation_damage_per_hit_tenths="grudge",
              boost_coalition_troop_destroyed_tenths="prize", boost_coalition_building_damage_increase_interval="surge:shooting", boost_coalition_trap_rearm_timer="rearms:trap")


def bond(known):
    """What a coalition does that is the same at every level."""
    amount, = {e["amount"] for c in T["coalitions"].values() for lv in c["levels"] for e in lv["effects"] if e["type"] == "boost_coalition_" + known}
    return amount


def coalitions():
    """Paid in trade goods, for a single World War. Their levels are studied in the Embassy, from a level of it on."""
    out = []
    for id, side, info in FRIENDS:
        c, levels, gives = T["coalitions"][id], [], {}
        for n, lv in enumerate(c["levels"]):
            troops, = lv["troops"]
            assert troops["level"] == n + 1, (id, n)
            levels.append(dict(era=lv["age"], cost={k: v for k, v in lv["price"].items() if v}, seconds=lv["seconds"], xp=lv["xp"], count=troops["amount"], goods=c["goodsByCoalitionLevel"][str(n + 1)]))
            for e in lv["effects"]:
                if e["type"] in AID:
                    gives.setdefault(AID[e["type"]], []).append(e["amount"])
                elif e["type"] in SWITCH:
                    gives.setdefault(SWITCH[e["type"]], []).append(1)
        unit = c["levels"][0]["troops"][0]["unit"]
        out.append(dict(id=id, name=c["name"], side=side, unit=SENT.get(unit, unit), house=c["embassyLevel"], levels=levels, gives=[dict(kind=k, levels=a) for k, a in gives.items()], info=info))
    return out


# When he comes and what he offers is Astra's own.
MERCHANT = dict(era=5, every=4, stays=2, offers=[  # he is in town two days out of four
    dict(id="o-goods", rubies=20, brings=gift(goods=3)), dict(id="o-supplies", rubies=25, brings=gift(supplies=60, researchers=5, benefactors=5)),
    dict(id="o-legendary", rubies=80, brings=gift(legendary_home=1)), dict(id="o-legendary-war", rubies=80, brings=gift(legendary_war=1)),
    dict(id="o-crowns", rubies=40, brings=gift(crowns=15)), dict(id="o-blessing", rubies=30, brings=gift(b_weapon=1, b_armor=1)),
    dict(id="o-army", rubies=35, brings=gift(t_cataphract=1)), dict(id="o-treaty", rubies=30, brings=gift(p_short=1))])


# ---------------------------------------------------------------- chests
def chest(id, name, info, *inside):
    """It waits in the inventory, or on the land, until somebody opens it, and holds one of these."""
    return dict(id=id, name=name, works=0, info=info, gives=[], chest=list(inside))


def chests(b):
    """From the research: three kinds of War Chest, by what one did in the war and how it ended; a chest for every new age, brought by an Emissary, and what lies
    in those of the Bronze and the Classical Age; one for the last main quest of an age; more of them for newcomers, one after the other; and those of the Tournament
    of Glory. What lies in all others is Astra's own: in those of an age two of its small shipments of each kind, as in the Classical one."""
    out = [
        chest("war-cadet", "Cadet's Chest", "For winning stars in a World War with one attack.",
              gift(200, goods=2), gift(150, s_any_60=2), gift(150, s_study_30=2), gift(150, b_weapon=1, b_armor=1), gift(150, crowns=3)),
        chest("war-combatant", "Combatant's Chest", "For winning stars in a World War with every attack, even if the war is lost.",
              gift(400, goods=4), gift(300, s_building_360=2), gift(300, s_study_360=2), gift(300, b_tactics=1, b_weapon=1, b_armor=1), gift(300, crowns=8), gift(300, u_wall=2), gift(300, a3_war=1)),
        chest("war-conqueror", "Conqueror's Chest", "For winning a World War and making every attack in it.",
              gift(900, goods=8), gift(600, s_any_720=1, goods=2), gift(600, s_building_1440=1, goods=2), gift(600, s_study_1440=1, goods=2), gift(600, u_general=1, goods=2),
              gift(600, crowns=20), gift(600, a4_war=1, goods=2))]
    for e in range(2, b.ERAS + 1):
        more = dict(p_long=1) if e == 3 else dict(s_any_360=1) if e % 3 == 0 else dict(s_building_1440=1) if e % 3 == 1 else dict(s_study_1440=1)
        out.append(chest(f"age-{e}", f"{b.AGES[e - 1]} Chest", "For a town that has reached a new age, or made the most of it.",
                         gift(goods=2 + e // 4, s_any_60=2, **small(2, b.AGES[e - 1]), **(more if e % 3 == 1 else dict(s_building_360=1, **more)))))
    # the research tells what an Emissary brings for these two; three generals came with the Classical one, but not who they were, and nobody calls a general to Astra's battles
    for e, brings in ((3, gift(crowns=100, **small(10))), (5, gift(s_any_60=2, ship_supply_convoy=3, **small(2, b.AGES[4])))):
        out.append(dict(chest(f"emissary-{e}", f"{b.AGES[e - 1]} Chest", "For a town that has reached a new age, or made the most of it.", brings), sign=f"age-{e}"))
    out += [chest(f"envoy-{i}", "Tribute", "Neighbors have heard of your town, and send this.", g) for i, g in enumerate((
        gift(goods=1, s_any_5=2, **small(1)), gift(crowns=2, s_building_30=1, **small(1)), gift(goods=2, b_crop=1, **small(1)), gift(crowns=3, b_commerce=1, **small(1)),
        gift(goods=2, s_any_60=1, s_study_30=1, **small(2)), gift(crowns=5, u_wall=1, **small(2)), gift(goods=3, crowns=5, s_building_360=1, **small(3))), 1)]
    out += [chest("supplydrop", "Supply Drop", "It came down in your town while an event was running.",
                  gift(100), gift(40, goods=1), gift(40, s_any_5=3), gift(40, s_building_30=1), gift(40, s_study_30=1), gift(40, crowns=2)),
            chest("present", "Present", "Nobody knows what is in it.",
                  gift(80), gift(goods=1), gift(crowns=2), gift(s_any_5=3), gift(s_any_60=1), gift(b_crop=1), gift(b_commerce=1), gift(supplies=40), gift(blueprints=10))]
    army = "One of these armies waits in it for your Stronghold."
    out += [chest("glory-c", "Troop Tactic Chest C", army, gift(t_phalanx=1), gift(t_bowman=1), gift(t_raider=1), gift(t_cataphract=1), gift(t_ballista=1)),
            chest("glory-b", "Troop Tactic Chest B", army, gift(t_greekfire=1), gift(t_sepoy=1), gift(t_mortar=1), gift(t_gatling=1), gift(t_minuteman=1)),
            chest("glory-a", "Troop Tactic Chest A", army, gift(t_heavytank=1), gift(t_bazooka=1), gift(t_armoredcar=1), gift(t_mrl=1)),
            chest("glory-s", "Troop Tactic Chest S", army, gift(t_heavytank=2), gift(t_fighter=2), gift(t_bomber=2), gift(t_helicopter=1), gift(t_mrl=2)),
            *(chest(id, f"{name}Drone Directive Chest", "One Charged Directive is in it, for the drone of an attack.", *(gift(**c) for c in arms.charge(rarity)))
              for rarity, (id, name) in enumerate((("glory-directive", ""), ("glory-directive-2", "Rare "), ("glory-directive-3", "Legendary ")), 1)),
            chest("glory-everything", "Everything Chest", "For a division that was reached. Everything can be in it.",
                  gift(300), gift(goods=4), gift(national=3), gift(crowns=5), gift(s_any_360=1), gift(s_building_360=1), gift(s_study_360=1), gift(supplies=60), gift(blueprints=20), gift(b_weapon=1, b_armor=1),
                  gift(u_wall=1), gift(a3_war=1), gift(t_heavytank=1))]
    return out


def emissary(b):
    """The chest of every age, and when newcomers get theirs: the first one with the first building of the Stone Age, the next ones so many minutes after the
    last one was opened."""
    return dict(ages=["" if e < 3 else f"emissary-{e}" if e in (3, 5) else f"age-{e}" for e in range(1, b.ERAS + 1)], era=2,
                visits=[dict(minutes=m, brings=f"envoy-{i}") for i, m in enumerate((0, 10, 45, 180, 480, 960, 1440), 1)])


# ---------------------------------------------------------------- attacks on other towns, and World Wars
def raid(b):
    """Attacks on the towns of other players. They begin with the Bronze Age; half a minute to look around; what can be taken is a share of the stores with an
    upper limit, less for an attacker of a later age, half of what waits outside, a little of what a war has brought to the Command Post, and trade goods that fall out of the Storehouse; peace afterwards in three
    steps (Town Center, half of the town, all of it), and a hidden one for smaller damage; whoever ends a treaty strikes harder in the next battle; Crowns for
    attackers one's town has beaten; and for a victory a bonus by the age of the attacker, and by how many stars there are and which of the two is
    older. The hidden peace, the most trade goods and how long a treaty must have lasted for one more percent are Astra's own."""
    V = F["victory"]["victoryBonus"]
    for kind in ("domBonus{}", "domBonus{}Modifiers", "victory{}Bonus"):
        assert V[kind.format("Food")] == V[kind.format("Gold")]
    side = lambda what: [V[f"domBonus{what}Modifiers"][k] for k in ("-1", "0", "1")]
    return dict(era=3, scoutSeconds=30, campaignSeconds=3600,
                share=research.LOOT_SHARE, oilShare=research.OIL_SHARE, most=research.LOOT_MOST, oilMost=research.OIL_MOST,
                older=research.YOUNGER, waiting=[50] * ERAS, oilWaiting=research.OIL_WELL_SHARE, posted=research.POST_SHARE, goods=research.GOODS_SHARE, goodsMost=5,
                **dict(zip(("coreHours", "halfHours", "allHours"), research.PEACE_HOURS)), quietPercent=10, quietHours=3,
                newcomerHours=next(t["length"] for t in T["treaties"] if t["id"] == "treaty_new_player"),
                brokenMinutes=45, brokenMost=15, awards=AWARDS, refundPercent=land.HARM,
                # won: by the age of the attacker. wonPercent: that much of it for 0 to 5 stars, for an attacker of a lower, the same and a higher age
                won=V["domBonusGold"], wonOil=V["domBonusOil"], wonPercent=side("Gold"), wonOilPercent=side("Oil"))


AWARDS = [dict(beaten=n, crowns=c) for n, c in ((30, 1), (80, 2), (110, 3))]


def war():
    """What every War Base is worth to whoever has won a star there, when the war is over: all of it for a victory, 40 % for a draw, 30 % for a defeat, and 150, 100 or
    75 Rubies. The research has 54 steps by the strength of the base, but does not say how strength is measured: Astra's three steps for each age are its own."""
    W = F["war"]
    steps = []
    for t in W["lootTiers"]:
        got = {k: v for one in t["loot"] for k, v in one.items()}
        assert got["food"] == got["gold"] and got["rubies"] == 150, t
        steps.append(dict(gold=got["gold"], oil=got["oil"]))
    assert len(steps) == 3 * ERAS
    S = W["settings"]
    return dict(xpFirst=W["xpFirstVictoryByBaseAge"], xpShares=[[40, W["xp40"]], [60, W["xp60"]]], xpWin=W["xpWin"], warSizes=W["sizes"], warAttacks=S["PlayerAttackCount"],
                warLoot=steps, warShares=dict(win=100, draw=40, loss=30), warRubies=dict(win=150, draw=100, loss=75))


# ---------------------------------------------------------------- what begins anew every day
DAILY = dict(  # what each of the goals says, and which counter of the town it looks at
    farmhand=("Get {0} food, from your Farms or in battle", "got:food"), treasurer=("Get {0} gold, from your Caravans or in battle", "got:gold"),
    contributor=("Contribute to the laws of your alliance: {0}", "contributed"), official=("Receive councilors in the Council Chambers: {0}", "guests"),
    shoplifter=("Loot {0} food from other towns", "looted:food"), thief=("Loot {0} gold from other towns", "looted:gold"), baron=("Loot {0} oil from other towns", "looted:oil"),
    mastercraft=("Craft, unlock or level up artifacts: {0}", "crafted"), survivalist=("Bring {0} troops home from the battlefield", "survivors"), tourist=("Send out expeditions: {0}", "launched"),
    slayer=("Defeat {0} defenders of other towns", "defenders"), fabricator=("Collect {0} Materials", "got:materials"), demolisher=("Destroy {0} buildings, wherever they stand", "razed"),
    victor=("Win {0} stars against other towns", "raidStars"), champion=("Win {0} battles against other towns", "raidsWon"), striker=("Win {0} stars in Strikes", "strikeStars"))


def daily(b):
    """The goals of a day, the Victory Chest, Strikes and the league boat. The research has one goal more, to watch an advertisement, which Astra does not know:
    so there are as many as an age has, and the chest is for all of them. What lies in the chests, and what a Strike more costs, is Astra's own."""
    G, V, goals = F["dailygoals"]["goals"], F["victory"], []
    for id, (text, stat) in DAILY.items():
        g = G[id]
        ages = [e for e in AGES if g["targets"][e - 1]]
        assert ages == list(range(ages[0], ages[-1] + 1)), id
        goals.append(dict(id=id, name=g["name"], text=text, stat=stat, era=ages[0], until=ages[-1], **{k: [x or empty for x in g[known]] for k, known, empty in (("targets", "targets", 0), ("wages", "pays", ""), ("rewards", "rewards", 0))}))
    S = V["strike"]
    assert len(S["chestStars"]) == 1 and S["maxExtraStrikes"] == 2
    return dict(
        goals=goals, goalHour=17,  # seen on several days: that is when the list changed
        # for all of them, once a day: one of these
        chests=[gift(300, goods=2), gift(300, crowns=5), gift(300, supplies=40), gift(300, blueprints=15), gift(200, researchers=4, benefactors=4), gift(200, b_crop=1, b_commerce=1), gift(200, crowns=2, b_training=1),
                gift(200, goods=1, b_construction=1), gift(200, s_any_60=1, s_building_360=1), gift(200, s_study_360=1, u_wall=1), gift(800)],
        boatHours=F["leagues"]["boatSeconds"] // HOUR,
        # stars against other players fill it; after it has been opened, stars count again hours later. What is in it follows from one's Medals
        victory=dict(stars=V["starsNeeded"], hours=V["resetSeconds"] // HOUR, chests=[{"from": t["least"], "brings": listed(t["loot"])} for t in V["tiersByMedals"]]),
        # more: what one more Strike costs, and then another one. loot: percent of what a barbarian town of one's own age holds. Sapphires for a Strike: those of the age, times
        # what the stars say, times the percentages for how much was destroyed and for how many seconds it took. perfect: for a town in which somebody's Strike won no star
        strikes=dict(era=S["minAge"], most=S["dailyStrikes"], more=[10, 25], loot=150, seconds=S["prepareSeconds"], starsMost=S["maxStars"], chestStars=S["chestStars"][0],
                     sapphires=S["sapphiresByAge"], sapphireMost=S["maxSapphires"], byStars=S["sapphiresByStars"], byDestruction=S["percentByDestruction"], bySecond=S["percentBySecond"],
                     perfect=S["perfectDefenseReward"],
                     chests=[gift(800, goods=2, supplies=40), gift(800, crowns=6, supplies=20), gift(600, supplies=80, researchers=4), gift(600, supplies=40, benefactors=6),
                             gift(600, blueprints=25, sapphires=60), gift(600, a3_home=1), gift(600, goods=4, sapphires=60),
                             gift(600, supplies=30, b_weapon=1, b_armor=1), gift(600, crowns=3, b_medic=1, p_short=1), gift(1600, crowns=15, supplies=100, sapphires=200)]))


# What is counted is a counter of the town's life: the text, the counter, the first age that can do it, and the counter of what has to happen in a row
DEEDS = dict(
    lumberjack=("Clear {0} trees, rocks and ruins from your land", "cleared", 1), destiny=("Make {0} plots of land your own", "land", 1),
    standing=("Defeat {0} defenders of other towns", "defenders", 3), surrender=("Hold your town {0} times without losing a star", "defensesWon", 3),
    victory=("Destroy the Town Centers of {0} other towns", "felled", 3), robber=("Loot {0} gold", "looted:gold", 3), heist=("Loot {0} food", "looted:food", 3),
    drill=("Finish {0} troop upgrades", "researched", 3), honor=("Reach {0} Medals", "medals", 3), knowledge=("Finish {0} studies in your Library", "library", 5),
    lease=("Donate troops to your allies that take {0} places", "sent", 4), gathering=("Bring home {0} more from hunting and gathering through a Gathering Blessing", "blessed:harvest", 4),
    plunder=("Loot {0} more through a Loot Blessing", "blessed:loot", 4), providence=("Call upon {0} Blessings", "blessed", 4),
    streak=("Win {0} battles against other towns in a row", "bestStreak", 3, "streak"), hire=("Hire {0} soldiers in your Mercenary Camp", "mercenaries", 3),
    goliath=("Win {0} battles against towns with more Medals than yours", "goliaths", 3), master=("Reach {0} daily goals", "dailies", 3), ranking=("Reach the league {0}", "league", 3),
    oil=("Loot {0} oil", "looted:oil", 8), flight=("Train {0} planes and helicopters", "planes", 9), offensive=("Destroy {0} Bunkers in other towns", "bunkersRazed", 3),
    commander=("Win {0} stars in World Wars", "warStars", 4), navigator=("Send out {0} expeditions", "launched", 3), forces=("Form {0} coalitions", "allied", 6),
    tactician=("Donate {0} troop tactics for the War Bases of your allies", "sentTactics", 4), exercise=("Attack in {0} Friendly Challenges", "friendlies", 4),
    negotiator=("Trade {0} times with Marco Polo", "traded", 5), vengeance=("Destroy {0} Missile Silos in other towns", "silosRazed", 10))


def achievements(b):
    """Names, what is counted, and three tiers that pay nothing but Crowns are those of the research."""
    out, known = [], F["achievements"]
    assert set(known) == set(DEEDS)
    for id, (text, stat, era, *run) in DEEDS.items():
        a = known[id]
        # the research counts the groups of leagues there, from Copper on; Astra the leagues themselves, three in each
        targets = [3 * n - 2 for n in a["targets"]] if stat == "league" else a["targets"]
        out.append(dict(id=id, name=a["name"], text=text, stat=stat, run=run[0] if run else "", era=era, targets=targets, purse=a["crowns"]))
    return out


def recruits(b):
    """Recruit a Friend. From the research: only a town in its first days that nobody has recruited may enter a code, five friends count, and every one of them
    brings the one who recruited them a reward for each age from the second to the seventh. What the rewards are is Astra's own."""
    prizes = (gift(50, crowns=5, s_any_60=1), gift(50, crowns=5, b_crop=1, b_commerce=1), gift(75, crowns=10, goods=2), gift(75, crowns=10, s_building_360=1),
              gift(100, crowns=10, u_wall=1), gift(100, crowns=15, goods=4))
    return dict(era=2, days=7, friends=5, rewards=[{"from": e, "brings": g} for e, g in enumerate(prizes, 2)])


# ---------------------------------------------------------------- leagues and the Tournament of Glory
LEAGUES = F["leagues"]["leagues"]


def boat(league):
    """What the league boat offers: one of these can be taken."""
    return [listed([row]) for row in LEAGUES[league - 1]["boat"]]


def bonus(league):
    """For every victory against another town."""
    return {k: n for k, n in LEAGUES[league - 1]["bonusPerVictory"].items() if n}


def divisions():
    """The glory of each of their five stars."""
    return [dict(name=d["name"], stars=d["starGlory"]) for d in F["tournament"]["divisions"]]


def tournament():
    """The Tournament of Glory. 8 divisions with 5 stars, gauntlets of 84 days, double glory from the second win in a row on, but for a part of 100. At the end of a
    gauntlet five stars fall to three and four to two, everybody else and the last division to 160 above its beginning; without enough new stars it is the division
    below, without any war 1,000. How many new stars are enough and after how many days without a war glory is lost is not known: one and 14 are Astra's own. rewards: by division and star, and by the age of the town; every member can claim them once in a gauntlet. That for the division comes with its
    first star."""
    rewards = []
    for d in F["tournament"]["rewards"]:
        rows = []
        for k, star in enumerate(d["parts"]["starRewards"]):
            assert star["stars"] == k + 1
            by_age = []
            for e in AGES:
                got = [(what, by[str(e)], None) for what, by in star["byAge"].items() if by.get(str(e))]
                if k == 0:
                    row = next(r for r in d["parts"]["divisionRewards"] if r["age"] == e)
                    got += [(what, by["0"], None) for what, by in row["byAge"].items()]
                by_age.append(reward(got))
            rows.append(tiers(by_age))
        rewards.append(rows)
    return dict(stars=5, gauntlet=3, fall=2, low=3, above=160, leastStars=1, streak=2, always=100, idleDays=14, rewards=rewards)


# ---------------------------------------------------------------- live events
# What the server counts in a battle for a goal: castles and command posts, food and gold carried off, halls where troops are
# trained, stars, stars for a quick victory, defensive buildings, defenders
COUNTED = ("keeps", "looted", "camps", "stars", "quickStars", "defences", "defenders")


def events():
    """Given: goals give reward points for a reward track and leaderboard points for the ranking; one event of 5 days with 3 stages of
    5 goals (100 and 250 points), one of 7 days with 1 stage of 5 goals (300 and 250); a free row and a row for the Event Pass over a
    line in steps of 100; the pass adds 30% production. Which goals those were is given in part; the titles are Astra's own."""
    def goals(text, stat, steps, points, share=0):
        return [dict(text=text, stat=stat, amount=n, share=share, points=points, score=250) for n in steps]

    def track(house):
        """Two goals are enough for the building that the event gives away. Armies come in chests: those wait in the inventory until there is room in the Stronghold, or until there is one."""
        return [dict(points=100 * (i + 1), free=f, paid=p) for i, (f, p) in enumerate((
            (gift(150), gift(300)), (dict(gift(), items={"e-" + house: 1}), gift(goods=5)), (gift(b_crop=1), gift(crowns=15)), (gift(supplies=40), gift(supplies=60, researchers=5, benefactors=5)),
            (gift(glory_c=1), gift(glory_c=2)), (gift(200), gift(500)), (gift(crowns=5), gift(crowns=20)), (gift(b_training=1), gift(b_construction=1, b_training=1)),
            (gift(goods=3), gift(goods=6)), (gift(glory_c=1), gift(a3_home=1, glory_c=1)), (gift(300), gift(700)), (gift(blueprints=15), gift(blueprints=30, supplies=100)),
            (gift(b_weapon=1), gift(b_weapon=1, b_armor=1)), (gift(crowns=10), gift(crowns=30)), (gift(600, legendary_home=1), gift(1200, crowns=40, legendary_war=1))))]
    places = [dict(place=p, brings=g) for p, g in ((1, gift(2000, crowns=60, rubies=30, mythical_home=1)), (3, gift(1500, crowns=40, rubies=20, mythical_war=1)), (10, gift(1000, crowns=25, a4_home=1)),
                                                   (50, gift(600, crowns=10)), (200, gift(300, crowns=5)))]
    group = [dict(place=p, brings=g) for p, g in ((1, gift(800, crowns=15)), (3, gift(500, crowns=10)), (10, gift(300, crowns=5)), (25, gift(150)))]
    chest = lambda n: gift(200 * n, goods=n, crowns=5)

    def event(id, name, info, lane, days, stages, house, alliance=False, starts="", once=False):
        """Events of a lane follow each other in this order, for ever; one with a day in starts ("2027-02-14") joins them from then on.
        With once=True it is there once, on that very day: the others of its lane make room for it. Give it a lane of its own and
        it runs beside them. What goals can count is in COUNTED."""
        return dict(id=id, name=name, info=info, lane=lane, days=days, alliance=alliance, starts=starts, once=once, passCrowns=150, track=track(house), places=places, group=group, drops=dict(brings="supplydrop", hours=12, most=2),
                    stages=[dict(name=n, opensHours=h, goals=g, chest=chest(k)) for k, (n, h, g) in enumerate(stages, 1)])
    return dict(
        era=5, countdownHours=12, claimHours=36, groupSize=50, passItem="event-pass", list=[
            event("storm", "Storm the Castles", "Five days, three stages, and all of them are open at once.", 0, 5, [
                ("Stage 1", 0, goals("Castles or Command Posts destroyed: {0}", "keeps", (1, 2, 4, 7, 10), 100)),
                ("Stage 2", 0, goals("Food and gold looted: {0}", "looted", (1, 2, 3, 4, 5), 100, 600)),
                ("Stage 3", 0, goals("Barracks, Factories or Airstrips destroyed: {0}", "camps", (1, 5, 10, 15, 20), 100))], "frenchconsulate"),
            event("quick", "Quick Victory", "Seven days. Every star counts that you win for a quick victory.", 0, 7, [
                ("Stage 1", 0, goals("Stars for a quick victory: {0}", "quickStars", (1, 2, 4, 7, 11), 300))], "petroleumreserve"),
            event("front", "United Front", "A week for the whole alliance. Another stage opens every second day.", 1, 7, [
                ("Stage 1", 0, goals("Stars won together: {0}", "stars", (5, 10, 16, 25, 34), 100)),
                ("Stage 2", 48, goals("Defensive buildings destroyed together: {0}", "defences", (10, 25, 50, 80, 120), 100)),
                ("Stage 3", 96, goals("Defenders defeated together: {0}", "defenders", (20, 50, 100, 160, 240), 100))], "safehouse", alliance=True),
            event("giving", "Season of Giving", "A week in winter, for everybody. Every star counts.", 2, 7, [
                ("Stage 1", 0, goals("Stars won: {0}", "stars", (2, 5, 9, 14, 20), 300))], "presentworkshop", starts="2027-12-18", once=True)],
        # From the research: such a building comes as a thing in the inventory, one can stand at a time, and it goes by itself: one brings trade goods every
        # 8 hours, one oil every 23, one a present every 8, one sends an army until there are enough. How much, and for how long, is Astra's own.
        buildings=[
            dict(id="safehouse", item="e-safehouse", days=7, hours=8, brings=gift(goods=2)),
            dict(id="petroleumreserve", item="e-petroleumreserve", days=7, hours=23, brings=gift(), fills="oil", share=150),
            dict(id="frenchconsulate", item="e-frenchconsulate", days=7, hours=8, brings=gift(), armies=[
                "t-raider" if e < 4 else "t-cataphract" if e < 6 else "t-ballista" if e < 7 else "t-mortar" if e < 8 else "t-gatling" if e < 9 else "t-heavytank"
                if e < 10 else "t-armoredcar" if e < 12 else "t-mrl" for e in range(1, 19)], most=2),
            dict(id="presentworkshop", item="e-presentworkshop", days=7, hours=8, brings=gift(present=1))])


# ---------------------------------------------------------------- the seasonal leaderboard
def season():
    """No army lies among the rewards, only chests with one: a town of the first ages has no room for it, and whatever has a last day must not wait for room. Given: Triumph for battles won or lost, ranks of the players and of the alliances, bonuses for as long as the rank is held, rewards to claim at the end."""
    def rank(place, brings, **kinds):
        return dict(place=place, gives=gains(**kinds), brings=brings)
    # era and attackLost are the research's: it saw a lost attack take 50 three times, in a World War too. The other amounts are Astra's own and measured by it: whoever holds out against
    # somebody of the same age gets what the attacker loses
    return dict(days=28, claimDays=3, era=5, members=3,
                # Triumph for 1 to 5 stars, against somebody of a higher, the same and a lower age; and what a defeat takes
                attack=[[60, 45, 20], [95, 60, 30], [130, 90, 45], [170, 110, 55], [210, 145, 75]], attackLost=[50, 50, 50], defence=[75, 50, 30],
                defenceLost=[[5, 10, 20], [10, 20, 25], [15, 25, 40], [20, 40, 50], [25, 45, 60]], warPercent=50,
                # from the last rank to the first; whoever holds a rank has the bonuses of those below it as well
                ranks=[rank(1000, gift(500, 5), gathering=2), rank(250, gift(1000, 10, 2), training=4), rank(100, gift(1500, 15, 4), study=4, rate__gold=3),
                       rank(25, gift(2000, 30, 6, b_construction=1), cost__building=3), rank(10, gift(2500, 50, 8, glory_c=2), hp__barracks=3, hp__factory=3, hp__airstrip=3),
                       rank(3, gift(3500, 80, 10, glory_b=2, mythical_war=1), damage__barracks=3, damage__factory=3, damage__airstrip=3), rank(1, gift(5000, 150, 15, glory_b=3, mythical_home=1), gathering=5, building=5)],
                allianceRanks=[rank(100, gift(300, 5), stores=3), rank(25, gift(600, 10, 2), gathering=2), rank(10, gift(1000, 15, 3), training=4),
                               rank(3, gift(1500, 25, 5), strength=3), rank(1, gift(2500, 40, 8), gathering=4)])


# How ranks and councilors call what they give, where no subject gives it.
NAMES = {"cost:building": "{0}% less cost for building", "rate:gold": "{0}% more gold from Caravans", "rate:food": "{0}% more food from Farms", "rate:oil": "{0}% more oil from Oil Wells",
         "cost:tactics": "War tactics cost {0}% less", "cost:generals": "Generals cost {0}% less", "speed": "Your troops are {0}% faster", "healing": "+{0}% healing",
         "traps": "+{0}% damage of your traps", "airdefense": "+{0}% strength of your Air Defenses", "silo": "+{0}% strength of your Bunkers and Missile Silos",
         "castle": "+{0}% strength of your Castle and its defenders", "garrison": "+{0}% strength of defenders from Garrisons"}


def kinds(b):
    """Every kind that laws, blessings, coalitions and ranks have. What the rules do with each is written in VillageRules, Growth, Laws and RecordBuilder."""
    everything = [g["kind"] for x in laws(b)["laws"] + coalitions() + items(b) for g in x["gives"]] + [g["kind"] for ranks in ("ranks", "allianceRanks") for r in season()[ranks] for g in r["gives"]]
    return [k for k in dict.fromkeys(everything) if k != "treaty"]


# what Astra counts: the rules count what is done at home, Battles.java what is done in battle, Alliances.java what is done for others
COUNTERS = {"cleared", "land", "defenders", "defensesWon", "felled", "looted:gold", "looted:food", "looted:oil", "researched", "medals", "library", "sent",
            "blessed:harvest", "blessed:loot", "blessed", "bestStreak", "streak", "mercenaries", "goliaths", "dailies", "league", "planes", "bunkersRazed", "warStars",
            "launched", "allied", "sentTactics", "friendlies", "traded", "silosRazed"}


def validate(content, growth_kinds, open_ids):
    return check_achievements(content) + check_systems(content, open_ids)


def check_achievements(content):
    errors, all = [], content["achievements"]
    for a in all:
        if len(a["targets"]) != 3 or len(a["purse"]) != 3 or a["targets"] != sorted(set(a["targets"])): errors.append(f"achievement {a['id']} needs three rising tiers")
        if not {a["stat"], a["run"]} - {""} <= COUNTERS: errors.append(f"nobody counts {a['stat']} for the achievement {a['id']}")
        if "{0}" not in a["text"]: errors.append(f"achievement {a['id']} does not say how much it asks for")
    ranking = next(a for a in all if a["stat"] == "league")
    if ranking["targets"][-1] > len(content["leagues"]): errors.append("there are not so many leagues")
    return errors


def check_systems(content, open_ids):
    """Whatever is wrong with the data of this file, in words."""
    errors, known, ages = [], {k["id"] for k in content["growth"]["kinds"]}, len(content["eras"])
    L, units, tactics = content["laws"], {u["id"]: u for u in content["units"]}, {t["id"] for t in content["tactics"]}
    items_by = {i["id"]: i for i in content["items"]}
    if len(items_by) != len(content["items"]):
        errors.append("two things of the inventory have the same id")
    if len(L["laws"]) != 52 or len(L["branches"]) != 12:
        errors.append(f"{len(L['laws'])} laws in {len(L['branches'])} branches, 52 in 12 are given")
    ids = [x["id"] for x in L["laws"]]
    for k, x in enumerate(L["laws"]):
        errors += [f"law {x['id']} needs {n}, which does not come before it in its branch" for n in x["after"] if n not in ids[:k] or L["laws"][ids.index(n)]["branch"] != x["branch"]]
        if x["pays"] not in ("food", "gold", "oil", ""):
            errors.append(f"law {x['id']} cannot be paid in {x['pays']}")
        if len(x["points"]) != L["most"] or not x["gives"] or any(len(g["levels"]) != L["most"] or g["levels"] != sorted(g["levels"]) for g in x["gives"]):
            errors.append(f"law {x['id']}: {L['most']} levels that never give less than the one before are needed")
    if any(sum(o) != 100 or min(o) < 1 or len(o) != len(L["times"]) for o in L["odds"]) or len(L["odds"]) != len(next(x for x in content["buildings"] if x["id"] == "parliament")["levels"]):
        errors.append("the odds of a contribution do not add up to 100 at every level of the Parliament")
    if len(L["shares"]) != len(L["oilShares"]) or len(L["amounts"]) != ages:
        errors.append("a share or an amount of a contribution is missing")
    needed = sum(p for law in L["laws"] for p in law["points"])
    if needed != 3_458_200:
        errors.append(f"all laws together need {needed} points, 3,458,200 are given")
    used = [g["kind"] for x in L["laws"] + content["items"] + content["coalitions"] for g in x["gives"]]
    used += [g["kind"] for r in content["season"]["ranks"] + content["season"]["allianceRanks"] for g in r["gives"]]
    errors += sorted({f"unknown kind {k}" for k in used if k not in known and k != "treaty"})
    boxes = {i["id"] for i in content["items"] if i.get("chest") and not i.get("shipment")}
    for i in content["items"]:
        for r in i.get("chest", ()):
            errors += [f"chest {i['id']}: unknown item {x}" for x in r["items"] if x not in tactics and (x not in items_by or x in boxes)]
    E = content["emissary"]
    errors += [f"the Emissary would bring {x}, which is no chest" for x in [a for a in E["ages"] if a] + [v["brings"] for v in E["visits"]] if x not in boxes]
    if len(E["ages"]) != ages:
        errors.append("the Emissary does not know every age")
    ports, chests = content["expeditions"]["ports"], content["expeditions"]["chests"]
    dock = len(next(x for x in content["buildings"] if x["id"] == "dock")["levels"])
    if len(ports) != 75 or len(chests) != dock or any(sum(p["dock"] == n for p in ports) != 5 for n in range(1, dock + 1)):
        errors.append("75 destinations, five for each level of the Dock, and a chest for each level are given")
    for n, finds in enumerate(chests, 1):
        errors += [f"chest {n} of the expeditions: unknown {d['what']}" for d in finds if d["what"] not in {*open_ids, *tactics, *items_by, "food", "gold", "oil"}]
        if not any(d["from"] == 1 for d in finds) or any(d["weight"] < 1 or d["plain"] < 100 for d in finds):
            errors.append(f"chest {n} of the expeditions may be empty")
    R, V = content["recruits"], content["daily"]["victory"]
    rising = [("recruits", R["rewards"]), ("victory", V["chests"])] + [(f"glory {d}.{s}", star) for d, stars in enumerate(content["alliances"]["tournament"]["rewards"], 1) for s, star in enumerate(stars, 1)]
    rewards = [(who, t["brings"]) for who, steps in rising for t in steps]
    errors += [f"{who}: the steps have to rise" for who, steps in rising if [t["from"] for t in steps] != sorted({t["from"] for t in steps})]
    rewards += [(p["id"], p["brings"]) for p in ports] + [(o["id"], o["brings"]) for o in content["merchant"]["offers"]]
    for e in content["events"]["list"]:
        rewards += [(e["id"], t[row]) for t in e["track"] for row in ("free", "paid")] + [(e["id"], p["brings"]) for p in e["places"] + e["group"]]
        rewards += [(e["id"], s["chest"]) for s in e["stages"]]
        most = sum(g["points"] for s in e["stages"] for g in s["goals"])
        stats = [g["stat"] for s in e["stages"] for g in {g["stat"]: g for g in s["goals"]}.values()]
        if len(stats) != len(set(stats)):
            errors.append(f"event {e['id']}: two stages count the same thing, but it is counted once")
        errors += [f"event {e['id']}: no battle counts {s}" for s in stats if s not in COUNTED]
        if len(e["id"]) > 12 or (e["starts"] or e["once"]) and not re.fullmatch(r"20\d\d-[01]\d-[0-3]\d", e["starts"]):
            errors.append(f"event {e['id']}: at most 12 letters, and a day like 2027-02-14 for one that is there only once")
        if most != e["track"][-1]["points"] or any(len(s["goals"]) != 5 for s in e["stages"]):
            errors.append(f"event {e['id']}: {most} points can be reached, the track ends at {e['track'][-1]['points']}")
        d = e["drops"]
        if d["brings"] not in boxes or d["hours"] < 1 or d["most"] < 1:
            errors.append(f"event {e['id']}: {d['brings']} cannot be dropped")
    houses = {h["id"]: h for h in content["events"]["buildings"]}
    if set(houses) != {b["id"] for b in content["buildings"] if b["category"] == "event"} or {(h["id"], h["item"]) for h in houses.values()} != {(i["builds"], i["id"]) for i in content["items"] if i.get("builds")}:
        errors.append("every building of an event needs an entry among the buildings, the items and the events")
    for h in houses.values():
        rewards.append((h["id"], h["brings"]))
        errors += [f"{h['id']} would send {t}" for t in h.get("armies", ()) if t not in tactics]
        if not (h["brings"]["goods"] or h["brings"]["items"] or h.get("fills") or len(h.get("armies", ())) == ages):
            errors.append(f"{h['id']} brings nothing")
    D = content["daily"]
    errors += [f"daily goal {g['id']}: nothing to do or to win in age {e}" for g in D["goals"] for e in range(g["era"], g["until"] + 1)
               if not (g["targets"][e - 1] > 0 and g["rewards"][e - 1] > 0 and g["wages"][e - 1] in {*open_ids, "food", "gold", "oil"})]
    S = D["strikes"]
    if len(S["byStars"]) != 6 or len(S["byDestruction"]) != 101 or len(S["sapphires"]) != ages:
        errors.append("Strikes: a value is missing")
    rewards += [("daily", r) for r in D["chests"] + S["chests"]] + [("boat", r) for x in content["leagues"] for r in x["boat"]]
    # nothing that is counted by age holds more food, gold or oil than the stores of a town can take in any age that gets it
    room = lambda age, what: sum(b["maxByEra"][age] * next((l.get("stores", {}).get(what, 0) for l in reversed(b["levels"]) if l["era"] <= age + 1), 0) for b in content["buildings"])
    shares = lambda x: ([x["share"]] if {"share", "loot", "items"} <= x.keys() else []) + [n for y in x.values() for n in shares(y)] if isinstance(x, dict) else [n for y in x for n in shares(y)] if isinstance(x, list) else []
    for who, gifts, first in (("season", content["season"], content["season"]["era"]), ("events", content["events"], content["events"]["era"]), ("Strikes", S, S["era"]), ("chests", content["items"], 1),
                              ("daily", D["chests"], 3), ("leagues", content["leagues"], 3), ("alliances", content["alliances"], content["alliances"]["era"])):
        errors += [f"{who}: up to {max(shares(gifts), default=0)} % of {n} {what} do not fit into the stores of age {age + 1}" for age in range(first - 1, ages) for what, n in content["eras"][age]["wage"].items()
                   if n * max(shares(gifts), default=0) > 100 * room(age, what)]
    rewards += [("season", r["brings"]) for r in content["season"]["ranks"] + content["season"]["allianceRanks"]]
    rewards += [(i["id"], r) for i in content["items"] for r in i.get("chest", ())]
    for who, r in rewards:
        errors += [f"{who}: unknown item {i}" for i in r["items"] if i not in tactics and (i not in items_by or i == "event-pass")]
        errors += [f"{who}: unknown currency {i}" for i in r["loot"] if i not in open_ids and i not in ("food", "gold", "oil")]
        if not (r["share"] or r["goods"] or r.get("national") or r["loot"] or r["items"]) and who not in houses:
            errors.append(f"{who}: a reward of nothing")
    places = len(next(x for x in content["buildings"] if x["id"] == "embassy")["levels"])
    for c in content["coalitions"]:
        if c["unit"] not in units or min(lv["count"] for lv in c["levels"]) < 1 or not 1 <= c["house"] <= places:
            errors.append(f"coalition {c['id']} brings nobody")
        elif len(units[c["unit"]]["levels"]) < len(c["levels"]):
            errors.append(f"coalition {c['id']}: {c['unit']} has {len(units[c['unit']]['levels'])} levels, not {len(c['levels'])}")
        errors += [f"coalition {c['id']}: unknown good {g}" for lv in c["levels"] for g in lv["goods"] if g not in open_ids]
        errors += [f"coalition {c['id']}: a level gives nothing" for g in c["gives"] if len(g["levels"]) != len(c["levels"])]
    return errors
