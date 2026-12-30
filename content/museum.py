"""The Museum: artifacts by type and hall, the exhibits that a level of the Museum opens, what artifacts give, and what it costs to craft, unlock and level them.

Used by build_content.py. The names, the seven types, how an artifact grows, what its benefits are worth, and all prices are those of the research
(figures.json, "museum"). It does not say which type can have which benefit, how often each tier comes, what each Legendary artifact gives, how many Blueprints
a level takes, what the chest holds, what an artifact is sold for, and when the places of the Showcase open: that is Astra's own.
"""
import unicodedata

from research import FIGURES

F = FIGURES["museum"]
HALLS = ("home", "war")

# id, name, and what a level asks for besides Blueprints; which level of the Museum opens each of its exhibits in the Main Hall and in the World War Hall
TYPES = [(id, id.capitalize(), F["levelPays"].get(id, "oil"), F["exhibits"]["home"].get(id, []), F["exhibits"]["war"].get(id, []))
         for id in ("weapon", "armor", "jewelry", "pottery", "equipment", "legendary", "mythical")]

CRAFTED = dict(home=dict(
    weapon="""Kopis Sword; Gladius; Scutum Shield; Pugio Dagger; Alexander's Sword; Spartacus' Gladius; Sulla's Shield; Brutus' Dagger; Dao Sword; Chu Ko Nu Crossbow;
        Kusarigama; Sai; Ching Shih's Sword; Zhuge Liang's Crossbow; Shishido's Kusarigama; Chatan Yara's Sai; Hatchet; Macahuitl; Horn Club; Native American Bow;
        Geronimo's Hatchet; Cuauhtémoc's Macahuitl; Sitting Bull's Horn Club; Satanta's Bow; Native American Shield; Iron Jacket's Shield; Claymore Sword; Stiletto;
        Flanged Mace; Arbalest; Sir William Wallace's Sword; Caterina Sforza's Stiletto; Sir John Hawkwood's Mace; Andrea Doria's Arbalest; Songye Shield;
        Mangbetu Knife; Hunga Munga; Sickle Blade; Kongolo's Shield; Nabiembali's Knife""",
    armor="""Chiton Tunic; Galea Helmet; Caligae Boots; Herodotus' Tunic; Julius Caesar's Helmet; Agrippa's Boots; Dujeonggap Armor; Kaijia Armor; Yoroi Armor;
        Chul Mo Helmet; Admiral Yi's Armor; Sun Tzu's Armor; Oda Nobunaga's Armor; Kim Yu-sin's Helmet; Close Helm; Hussar Wings; Napoleonic Cuirass; Viking Helmet;
        Emperor Maximilian's Helm; Jan Sobieski's Hussar Wings; General d'Hautpoul's Cuirass; Leif Eriksson's Helmet; Tlingit Armor; Bone Breastplate;
        Native American Headdress; Gush X'een's Tlingit Armor; White Eagle's Bone Breastplate; Red Cloud's Headdress; Elephant Mask; Bornu Armor; Crocodile Tunic;
        Bronze Helmet; King Ndéh's Elephant Mask; Idris Alooma's Armor; Ptolemy II's Tunic; An-Nasir Muhammad's Helmet""",
    jewelry="""Monile Necklace; Pselion Bracelet; Queen Zenobia's Necklace; Cleopatra Selene's Bracelet; Garakji Rings; Chai Hair Ornament; Xiongnu Bird Finial;
        Lady Hyegyeong's Rings; Wu Zetian's Hair Ornament; Modu's Bird Finial; Georgian Lover's Knot; Pomander Watch; Scottish Agate Brooch;
        Jane Austen's Lover's Knot; Albrecht Dürer's Watch; Queen Victoria's Brooch; Navajo Bracelet; Inca Jewelry; Moche Ear Ornament;
        Atsidi Sani's Navajo Bracelet; Pachacuti's Incan Jewelry; Lady of Cao's Moche Ear Ornament; Samburu Necklace; Fulani Necklace; Kuba Mask;
        Seku Amadu's Necklace; Shyaam a-Mbul a Ngoong's Mask""",
    pottery="""Krater Vase; Authepsa Heater; Plato's Vase; Maecenas' Heater; Ming Vase; Celadon Dragon Pitcher; The Yongle Emperor's Vase; Taejo of Goryeo's Pitcher;
        Hallstatt Pot; Bartmann Jug; Brennus' Hallstatt Pot; Wallenstein's Bartmann Jug; Dancing Dog; Tlaloc Vessel; Acamapichtli's Dancing Dog;
        Itzcoatl's Tlaloc Vessel; Bamileke Pottery; Nupe Gourd; King Tsoede's Gourd"""),
    war=dict(
    weapon="""Trench Knife; A.E.F's Trench Knife; F-1 Grenade; British Bombing Parties F-1 Grenade; Trench Club; Raiding Parties Trench Club; Stielhandgranate;
        28th Division's Stielhandgranate; Luger Pistol; Georg Luger's Pistol""",
    armor="""Brewster Body Shield; Casimir Zeglen's Brewster Body Shield; Felt Pickelhaube; Kaiser Wilhelm II's Pickelhaube; Brodie Helmet;
        John Leopold Brodie's Helmet; French Kepi; The French Foreign Legion's Kepi; Splatter Mask; Sir John Monash's Splatter Mask""",
    equipment="""Signalling Lamp; Signal Corps Signalling Lamp; Field Surgery Kit; Ernest Hemingway's Field Surgery Kit; Doughboy Mess Kit; Impromptu Chef's Mess Kit;
        Trench Phone; Hello Girls' Trench Phone; Princess Mary Gift Box; Princess Mary's Christmas Gift Box; Type B Aerial Camera; F.C.V. Laws Type B Aerial Camera;
        Gas Alarm Rattle; 1st A.I.F.'s Gas Alarm Rattle; Trench Binoculars; Major Hesketh-Prichard's Binoculars; Entrenching Tool; The Frontline's Entrenching Tool;
        Aluminum Ammunition Box; LZ 72's Aluminum Ammunition Box"""))

# Nobody can craft these. Each has something it is good for (see THEMES); a star behind the name: there is a Mythical one of it as well.
LEGENDARY = dict(home="""shots: Stopler Revolver*; leader: Napoleon's Bicorne Hat*; foot: Sword of Goujian*; foot: Augustus Statue Muscle Cuirass*; leader: Mask of Agamemnon*;
        gold: Fengguan Phoenix Crown*; gold: Silla Gold Crown*; foot: Tokugawa Ieyasu's Helmet*; learning: Rosetta Stone*; walls: Sphinx of Taharqo*;
        foot: The Book of Five Rings*; leader: Admiral Yi's Helmet*; learning: Aztec Calendar*; walls: Double-Headed Serpent*; air: Captain's Croix de Guerre*;
        healing: Christmas Football*; foot: Sutton Hoo Helmet*; gold: Mask of Tutankhamun*; gold: Nefertiti Bust*; learning: Ruyi Scepter*; shield: Enigma Machine*;
        learning: Antikythera Mechanism*; learning: Personal Computer*; leader: Lewis Chessmen*; tanks: Sojourner Mars Rover*; gold: Lycurgus Cup*;
        learning: Helgö Buddha; healing: Soul Catcher*; shield: Jade Olmec Mask*; gold: Ashanti Kuduo; gold: Li Vessel*; learning: Thinker of Cernavoda*;
        air: Clem Sohm's Wingsuit; walls: Leoni Parade Shield*; gold: Warka Vase; siege: Morse Telegraph*; learning: Edison's Electric Lamp; learning: The Book of Kells;
        shield: Heads of Hevajra; gold: Keyed English Guitar; walls: Code of Hammurabi; gold: Quimbaya Treasure; horse: Minoan Bull-Leaper; horse: Swimming Reindeer*;
        tanks: Dilophosaurus Skull*; gold: Golden Lyre of Ur*; leader: Benin Royal Ivory Mask*; healing: Tibetan Dung-Dkar*; learning: Mona Lisa*;
        siege: Roman Dodecahedron*; healing: Buddhist Cup Stand*; towers: Sarira Reliquary*;
        gold: Crown of Saint Wenceslas*; learning: Golden Etruscan Orphic Book*""",
    war="""air: Red Baron's Engine*; walls: Demarcation Stone*; leader: General Pershing's Bas-Relief*; shots: The White Death's War Kit*; air: Da Vinci's Flying Machine*;
        air: Vz-9 Avrocar*; foot: Joyeuse Sword*; foot: Tizona Sword*; air: Gemini 8 Helmet*; air: Gemini 8 Gloves*; air: Norden Bombsight*; foot: Leonidas Bust*;
        tanks: T-34 Tank Engine*; leader: Leftwich Trophy*; shots: 10th Mountain Division War Kit*; leader: Great Imperial Crown*; siege: RQ-2 Pioneer*;
        shots: Welrod MkII*; foot: Sanada Yukimura's Armor; towers: ASM-135 Anti-Satellite Missile*; shots: Da Vinci's Machine Gun*; shots: ZG 1229 Vampir*;
        air: Capt. McConnell's Hero Ensemble*; leader: Julius Caesar Statue*; walls: Ramesses II's Abu Simbel*; siege: Desert Storm PSN-8 Manpack*;
        leader: The Art of War*; shield: ASDIC Type 113X*; siege: Normandy SCR-536 Walkie-Talkie*; healing: Arm Reliquary of Charlemagne*;
        air: Supermarine Spitfire Engine*; air: Huey Armament System*; foot: Flamma's Helmet; shield: Narmer Palette; shield: Caligula's Ring*; horse: Crescent Blade;
        shield: Crocodile Mask; tanks: Cryolophosaurus Skull; foot: Maori War Club*; air: Plane Gyro Gunsight; tanks: Creighton Abrams Tank Commander Kit;
        horse: British Kettle Drum*; walls: Battersea Shield; healing: Raven Rattle; horse: Sophilos Dinos; healing: Winged Victory of Samothrace*; walls: Liberty Bell;
        towers: Bust of Ramesses II; shots: Napoleon's Boxlock Pistol; foot: Berlichingen's Iron Prosthetic Hand; shots: Elephant Archer Quiver*;
        walls: Olmec Colossal Heads; siege: Nine Men's Morris; shield: Koh-i-Noor Diamond; shield: Mold Gold Cape; leader: Mahiole; horse: Trundholm Sun Chariot*;
        towers: Alfred Jewel*; towers: Analytical Engine*; siege: South Governor Compass*; walls: Cyrus Cylinder*; siege: Babylonian Map of the World*;
        siege: Greek Fire Pot*; siege: Heilongjiang Hand Cannon*; shield: Löwenmensch Figurine*; tanks: Paluxy River Dinosaur Tracks*; walls: Bach Dang Stakes*;
        shield: Turing-Welchman Bombe*; leader: Washington's Pen Knife*; horse: Gyerim-Ro Dagger*; healing: Plague Doctor Mask*;
        healing: Canadian Transformation Mask*; siege: Hnefatafl*""")

# ---------------------------------------------------------------- what artifacts give
# How the research calls troops and buildings in its list of benefits, and how growth does (see effects.py)
TROOPS = dict(Infantry="soldier", RangedInfantry="archer", Raider="rangedcav", Raiders="rangedcav", RangedSiege="rangedsiege", SiegeInfantry="batteringram", HeavyCavalry="cavalry",
              Saboteur="commando", SupplyVehicles="supplywagon", MortarInfantry="lightsiege", Mortar="lightsiege", Paratroopers="paratrooper", Fighters="fighter", Bombers="bomber",
              Generals="generals", Helicopters="attackheli", TacticalHelicopter="supportheli", MachineGunInfantry="machinegun", HeavyTank="heavytank", HeavyTanks="heavytank",
              Bazooka="bazooka", ArmoredCar="armoredcar", APC="apc", MRL="mrl", AFV="assaultvehicle", Transport="transport", AirstripUnits="airstrip", AirUnits="airstrip",
              BarrackUnits="barracks", FactoryUnits="factory", HeavyInfantry="soldier", Coalition="coalition", Decoy="decoysoldier")
HOUSES = dict(Catapult="catapult", MissileSilo="missilesilo", SniperTower="snipertower", Tower="tower", AirDefense="airdefense", AntiTankGun="ballistatower", Redoubt="redoubt",
              AllTowers="shooting")
OWN = dict(IncreasedDamage_Defenders="guard:damage:all", IncreasedHealth_Defenders="guard:hp:all", IncreasedSpeed_Defenders="guard:speed:all", ReducedSpawnTime_Defenders="pace:guards",
           ReducedHealth_Defenders="foe:guard:hp", IncreaseSpawnTime_Defenders="foe:pace:guards", IncreaseLoot_Food="loot:food", IncreaseLoot_Gold="loot:gold", IncreaseLoot_Oil="loot:oil",
           IncreaseLoot_AllLoot="loot", IncreaseTime_QuickVictory="battle:quicker", IncreasedResources_GoldCaravan="rate:gold", IncreasedResources_FoodTree="yield:fruittree",
           IncreasedResources_GoldMine="yield:goldmine", IncreasedResources_OilWell="rate:oil", IncreasedResources_Farm="rate:food", IncreasedResources_Hunting="yield:game",
           ResourceRefund_DefensiveLoot="refund", ResourceRefund_ForestClearing="cost:clear", IncreasedDrop_MysteriousFragement="won:fragments", IncreasedCapacity_Vault="vault",
           IncreasedInterest_Vault="vault:interest", ResourceRefund_LibraryGold="library:gold", ResourceRefund_LibraryFood="library:food", ResourceRefund_LibraryOil="library:oil",
           ResourceRefund_LibraryAll="cost:library", ResourceRefund_BarrackUnits="cost:training:barracks", ResourceRefund_FactoryUnits="cost:training:factory",
           ResourceRefund_TrainAllUnits="cost:training", ResearchTime_University="university:time", ResearchTime_Library="library:time", ReducedCooldown_Rally="rally",
           AllMissiles_DamageBonus="tactic:missile", IncreaseDuration_Recon="scan:time", ReducedDuration_Recon="foe:scan", IncreasedDuration_Heal="lasts:firstaid",
           ReducedDurration_Sabotage="foe:lasts:sabotage")
# Two benefits in one; more of something that is counted and not a percentage; and what somebody lets out who carries others
OWN.update(IncreaseHealth_IncreaseDamage_Generals="might:generals", IncreaseHealth_IncreaseDamage_AllTowers="might:shooting", IncreaseHealth_IncreaseDamage_Fighters="might:fighter",
           SpawnSpartans_MercenaryCamp="sends:mercenarycamp", OnDeath_SpawnMarines_APC="heirs:apc", CastleSpawnSwordSaints="sends:castle", SpawnForestRaiders="raiders",
           IncreasedDuration_Rally="rally:longer", ReducedCooldown_Transport="waves:transport", ReducedSpawnTime_APC="waves:apc", IncreaseDrop_NationalTradeGoods="luck:national")
VERBS = dict(IncreaseDamage=("damage", "guns"), IncreaseHealth=("hp", "strength"), IncreaseAttackSpeed=("quick", "quick"), IncreasedAttackSpeed=("quick", "quick"), IncreasedSpeed=("speed", ""),
             ReducedDamage=("foe:damage", "foe:guns"), ReducedHealth=("foe:hp", "foe:strength"))
TIERS = F["benefits"]["damage:soldier"]["basicTiers"]  # what an artifact that can be crafted begins with
MOST = 20  # one or two artifacts of the research begin with more


def growth(tag):
    """Which kind of growth a benefit of the research is, empty if none."""
    tag = tag.removeprefix("artifactMod_")
    if tag in OWN:
        return OWN[tag]
    verb, who = tag.split("_", 1)
    who = who.removeprefix("AllEnemy").removeprefix("Enemy")
    who = "AllTowers" if who == "Towers" else who
    return f"{VERBS[verb][1]}:{HOUSES[who]}" if who in HOUSES else f"{VERBS[verb][0]}:{TROOPS[who]}"


def bases():
    """What each benefit begins with in percent: the three tiers of artifacts that can be crafted, and what Legendary and Mythical ones have. For these two the research
    has a long list of values: the highest is that of Mythical artifacts, four fifths of it that of Legendary ones."""
    out = {}
    for tag, mod in F["allResearchModifiers"].items():
        kind = growth(tag)
        if kind:
            assert kind not in out, tag
            values = sorted(x for x in mod["base"] if x <= MOST)
            out[kind] = [*TIERS, max((x for x in values if x * 5 <= values[-1] * 4), default=values[0]), values[-1]]
    return out


AMOUNTS = bases()
# Only Legendary artifacts have what the lists of the research do not have with all three tiers
RARE = {k for k, b in AMOUNTS.items() if b[3:] != sorted(b[2:])[1:]} | {growth(tag) for tag, mod in F["allResearchModifiers"].items() if growth(tag) and not set(TIERS) <= set(mod["base"])}
COUNTED = {"sends:mercenarycamp", "sends:castle", "heirs:apc", "raiders"}  # so many who come, and no percent
AT_HOME_ONLY = {"luck:national"} | {k for k in AMOUNTS if k.split(":")[0] in ("rate", "yield", "loot", "refund", "won", "vault", "cost", "library", "university")}

IN_WAR_ONLY = {k for k in AMOUNTS if k.endswith(":coalition")}  # those troops only come to World Wars


def pool(*verbs):
    return [k for k in AMOUNTS if k not in RARE and k.rpartition(":")[0] in verbs]


STRIKE = pool("damage", "foe:strength", "foe:guns", "foe:pace")
COVER = pool("hp", "strength", "guns", "guard:hp", "guard:damage", "pace", "foe:hp", "foe:damage")
POOLS = dict(home=dict(weapon=[k for k in STRIKE if k not in IN_WAR_ONLY], armor=[k for k in COVER if k not in IN_WAR_ONLY], jewelry=["rate:food", "rate:gold", "rate:oil", "yield:fruittree", "yield:goldmine", "yield:game", "loot", "loot:food", "loot:gold", "loot:oil",
                                                            "won:fragments", "refund"],
                       pottery=["vault", "vault:interest", "cost:clear", "cost:library", "library:food", "library:gold", "library:oil", "library:time", "university:time", "cost:training",
                                "cost:training:barracks", "cost:training:factory"]),
             war=dict(weapon=STRIKE, armor=COVER,
                      equipment=["hp:barracks", "damage:barracks", "hp:factory", "damage:factory", "hp:airstrip", "damage:airstrip", "hp:generals", "damage:generals", "guns:shooting",
                                 "strength:shooting", "guard:hp:all", "guard:damage:all", "pace:guards", "foe:guns:shooting", "foe:strength:shooting", "foe:pace:guards", "battle:quicker"]))

# What a Legendary artifact can be good for. The next one of the same theme begins one further on in the list.
THEMES = dict(
    foot=["damage:barracks", "hp:soldier", "hp:barracks", "damage:soldier", "foe:guard:hp", "quick:soldier", "speed:soldier", "damage:commando"],
    horse=["damage:cavalry", "hp:cavalry", "foe:pace:guards", "damage:rangedcav", "hp:barracks", "hp:rangedcav", "damage:barracks", "foe:guns:shooting"],
    shots=["damage:archer", "hp:archer", "damage:machinegun", "damage:barracks", "hp:machinegun", "quick:bazooka", "damage:bazooka", "hp:bazooka"],
    siege=["damage:rangedsiege", "damage:lightsiege", "hp:rangedsiege", "foe:strength:shooting", "quick:lightsiege", "foe:strength:tower", "hp:lightsiege", "foe:guns:shooting"],
    tanks=["damage:heavytank", "hp:heavytank", "hp:factory", "damage:factory", "quick:heavytank", "foe:guns:shooting", "hp:assaultvehicle", "damage:mrl"],
    air=["damage:airstrip", "hp:fighter", "damage:bomber", "hp:airstrip", "damage:fighter", "hp:bomber", "foe:guns:airdefense", "damage:attackheli", "speed:transport"],
    leader=["hp:generals", "damage:barracks", "damage:generals", "hp:barracks", "quick:generals", "damage:coalition", "rally", "speed:generals"],
    healing=["lasts:firstaid", "hp:supplywagon", "hp:barracks", "damage:supplywagon", "guard:hp:all", "damage:supportheli", "hp:factory", "hp:supportheli"],
    towers=["guns:shooting", "strength:tower", "strength:shooting", "quick:airdefense", "guns:snipertower", "strength:missilesilo", "guns:catapult", "guns:ballistatower"],
    walls=["strength:shooting", "guard:hp:all", "guard:speed:all", "pace:guards", "foe:hp:barracks", "foe:lasts:sabotage", "strength:redoubt", "foe:damage:barracks"],
    shield=["foe:damage:barracks", "foe:hp:factory", "guard:damage:all", "foe:damage:airstrip", "foe:hp:barracks", "foe:damage:factory", "foe:hp:generals", "foe:hp:airstrip"],
    gold=["rate:gold", "loot", "yield:goldmine", "rate:food", "vault", "refund", "loot:gold", "vault:interest"],
    learning=["library:time", "cost:library", "university:time", "won:fragments", "cost:training", "rate:oil", "yield:game", "cost:clear"])
INSTEAD = {"damage:coalition": "damage:factory"}  # in the Main Hall

# How the kinds are called that nothing else in Astra gives
ECONOMY = {"harvest": "+{0}% from hunting and gathering", "refund": "{0}% of what attackers take comes back", "rate:fragments": "+{0}% Mysterious Fragments from your Museum",
           "cost:library": "Research in the Library costs {0}% less"}
# What artifacts gave until 2026-12-28, and what stands in its place: for towns that have such artifacts (Json.migrate). Whatever is not named here has kept its name
RENAMED = {
    "hp:transport": "hp:airstrip", "hp:recon": "hp:airstrip", "generals": "damage:generals", "light": "damage:barracks", "speed": "hp:barracks", "healing": "hp:factory",
    "strength": "strength:shooting", "guns": "guns:shooting", "guard": "guard:hp:all", "tower": "strength:tower", "catapult": "strength:catapult", "ballistatower": "strength:ballistatower",
    "snipertower": "strength:snipertower", "redoubt": "strength:redoubt", "airdefense": "strength:airdefense", "silo": "strength:missilesilo", "garrison": "guard:damage:all",
    "castle": "hp:generals", "traps": "pace:guards", "foe:strength": "foe:strength:shooting", "foe:guns": "foe:guns:shooting", "foe:guard": "foe:pace:guards", "foe:generals": "foe:pace:guards",
    "foe:tower": "foe:strength:tower", "foe:catapult": "foe:strength:catapult", "foe:ballistatower": "foe:strength:ballistatower", "foe:snipertower": "foe:strength:snipertower",
    "foe:redoubt": "foe:strength:redoubt", "foe:airdefense": "foe:strength:airdefense", "foe:silo": "foe:strength:missilesilo", "foe:garrison": "foe:pace:guards",
    "foe:castle": "foe:strength:shooting", "foe:traps": "foe:guns:shooting", "gathering": "rate:food", "rate:fragments": "won:fragments", "harvest": "yield:game", "bounty": "loot",
    "raided": "refund", "stores": "vault", "building": "university:time", "training": "cost:training", "study": "library:time", "cost:building": "cost:clear",
    "cost:tactics": "cost:training:barracks", "cost:generals": "cost:training:factory"}


# Some benefits are so much their own that only one or two artifacts have them: they come first there, in place of what is common to the theme
SPECIAL = {"Leonidas Bust": "sends:mercenarycamp", "Sanada Yukimura's Armor": "sends:castle", "Trundholm Sun Chariot": "raiders", "Gyerim-Ro Dagger": "raiders", "The Art of War": "rally:longer",
           "Maori War Club": "rally:longer", "Normandy SCR-536 Walkie-Talkie": "heirs:apc", "10th Mountain Division War Kit": "heirs:apc", "Creighton Abrams Tank Commander Kit": "waves:apc",
           "T-34 Tank Engine": "waves:apc", "Plane Gyro Gunsight": "waves:transport", "Norden Bombsight": "waves:transport", "Supermarine Spitfire Engine": "might:fighter",
           "Captain's Croix de Guerre": "might:fighter", "Julius Caesar Statue": "might:generals", "Napoleon's Bicorne Hat": "might:generals", "ASM-135 Anti-Satellite Missile": "might:shooting",
           "Sarira Reliquary": "might:shooting", "Li Vessel": "luck:national", "Ashanti Kuduo": "luck:national"}


def names():
    """Everything that is not in KINDS, in systems.NAMES or in effects.py."""
    return dict(ECONOMY)


# ---------------------------------------------------------------- the artifacts
def slug(name):
    plain = unicodedata.normalize("NFKD", name.replace("đ", "d").replace("ø", "o"))
    return "f-" + "".join(c for c in plain.lower() if c.isascii() and c.isalnum())


def listed(text):
    return [" ".join(n.split()) for n in text.split(";")]


def artifact(name, type, hall, gives=(), mythical=False):
    return dict(id=slug(name), name=name, house="museum", duty="", type=type, hall=hall, home=list(gives) if hall == "home" else [], war=list(gives) if hall == "war" else [], mythical=mythical,
                **(dict(pays=F["legendaryPays"][slug(name)]) if type == "legendary" else {}))


def artifacts():
    out, turn = [], dict.fromkeys(THEMES, 0)
    for hall in HALLS:
        out += [artifact(n, type, hall) for type, text in CRAFTED[hall].items() for n in listed(text)]
        for one in listed(LEGENDARY[hall]):
            theme, name = one.split(": ", 1)
            all, mythical = [INSTEAD.get(k, k) if hall == "home" else k for k in THEMES[theme]], name.endswith("*")
            at = turn[theme] % len(all)
            turn[theme] += 1
            gives = (all[at:] + all[:at])[:6 if mythical else 5]
            special = SPECIAL.get(name.rstrip("*"))
            out.append(artifact(name.rstrip("*"), "legendary", hall, [special] + gives[:-1] if special else gives, mythical))
    assert set(SPECIAL) <= {a["name"] for a in out}, set(SPECIAL) - {a["name"] for a in out}
    return out


def gift(items=None, **loot):
    return dict(share=0, loot=loot, goods=0, items=items or {})


# What lies in the inventory until the Museum is there: a hall, a type or any that can be crafted, and so many stars
BROUGHT = [(f"a{n}-{hall}", f"{n}-Star {called} Artifact", hall, "", n) for n in (2, 3, 4, 5) for hall, called in (("home", "Main Hall"), ("war", "World War Hall")) if n in (3, 4) or hall == "war"] \
    + [(f"{t}-{hall}", f"{t.capitalize()} {called} Artifact", hall, t, n) for t, n in (("legendary", 2), ("mythical", 3)) for hall, called in (("home", "Main Hall"), ("war", "World War Hall"))]
INFO = {"": "Any artifact that can be crafted, but with more stars than usual", "legendary": "Nobody can craft one like this", "mythical": "Stronger than a Legendary one, with one more benefit"}


def items():
    return [dict(id=id, name=name, works=0, info=INFO[type], gives=[], piece=dict(hall=hall, type=type, rank=stars)) for id, name, hall, type, stars in BROUGHT]


def museum(units, buildings):
    craft, room, won = F["craft"], F["storage"], F["battleFragmentsByStars"]
    first = {**{u["id"]: u["era"] for u in units}, **{b["id"]: b["levels"][0]["era"] for b in buildings}, "oil": 8, "generals": 6, "airstrip": 10}

    def since(kind):
        """The first age in which a benefit is of any use. Before that nobody finds it."""
        return first.get(kind.split(":")[-1], 1)
    return dict(
        types=[dict(id=id, name=name, pays=pays, homeAt=home, warAt=war, homePool=POOLS["home"].get(id, []), warPool=POOLS["war"].get(id, [])) for id, name, pays, home, war in TYPES],
        # what the first level of a benefit gives in percent, by tier: three for artifacts that can be crafted, one for Legendary and one for Mythical ones. Every level adds one
        benefits=[dict(kind=k, bases=b, era=since(k), **(dict(counted=True) if k in COUNTED else {})) for k, b in AMOUNTS.items()],
        # places in the Showcase of each hall, by level of the Museum
        showcaseAt=[2, 4, 6],
        loadouts=F["loadouts"],
        # crafting: Mysterious Fragments or Crowns for one, and for several at once. So often in a hundred it is one for the World War Hall
        craft=craft["one"], many=craft["many"], manyCost=craft["manyCost"], craftCrowns=craft["oneCrowns"], manyCrowns=craft["manyCrowns"], warOdds=craft["warHallPercent"],
        fragments=craft["buyFragments"], fragmentsCrowns=craft["buyFragmentsCrowns"],
        # the odds of one, two or three stars, and those of the three tiers of a benefit
        starOdds=craft["starOdds"][:3], tierOdds=[60, 30, 10],
        # one benefit of an artifact can be drawn again and again; the odds are better then
        rerollCrowns=F["rerollCrowns"], rerollOdds=[30, 45, 25],
        # what the second, the third ... star asks for: a price belongs to the state that an artifact leaves, and the first one of the research to those without a star, which nobody
        # finds here. The sixth star is there for Mythical artifacts only and has no price in the research: it asks for as much as the fifth
        unlocks=[dict(seconds=u["seconds"], cost={k: v for k, v in u.items() if k != "seconds"}) for u in [*F["unlocks"][1:], F["unlocks"][-1]]],
        # levels of a benefit: what the second, the third ... takes of food or gold or, instead, of oil; and its Blueprints (the research calls that column xp)
        levels=[dict(plain=c["foodOrGold"], oil=c["oil"], blueprints=c["xp"]) for c in F["levelCost"].values()],
        # selling: tenths of a Mysterious Fragment and of a Blueprint for every level of the open benefits, so many times as the stars say; for a Legendary or a Mythical one Museum
        # Resources instead: some for the artifact, and hundredths for every point that its benefits give and for every level of the open ones
        sells=[dict(id=id, level=round(F["sale"][id]["perLevel"] * 10), stars=F["sale"][id]["byStars"]) for id in ("fragments", "blueprints")],
        sellsRare=[dict(id=id, least=s["base"], point=round(s["perPoint"] * 100), level=round(s["perLevel"] * 100)) for id, s in F["sale"]["rare"].items()],
        # room in the storage, and more of it
        room=room["base"], roomCrowns=room["crowns"], roomEach=room["each"], roomMost=(room["most"] - room["base"]) // room["each"],
        # Mysterious Fragments for a battle by its stars, and how many of a hundred if the town was of an age below or above; none if it was further below
        won=won, wonBelow=25, wonAbove=175,
        # the Museum Resource Chest: for Crowns, or from the Hermitage Museum every so many hours. It holds one of these
        chestCrowns=F["currencyBoxCrowns"], chestHours=6, senders=["hermitage"],
        chest=[gift(supplies=600), gift(supplies=300, researchers=60), gift(supplies=300, benefactors=60), gift(blueprints=30), gift(fragments=300), gift(researchers=90, benefactors=90)])


def validate(content, kinds):
    errors, m = [], content["museum"]
    all = [f for f in content["growth"]["finds"] if f["house"] == "museum"]
    if len({f["name"] for f in all}) != len(all): errors.append("two artifacts have the same name")
    types, named = {t["id"]: t for t in m["types"]}, {k["id"] for k in kinds}
    if list(types) != ["weapon", "armor", "jewelry", "pottery", "equipment", "legendary", "mythical"]: errors.append("the Museum has seven types")
    for k in m["benefits"]:
        if k["kind"] not in named: errors.append(f"the benefit {k['kind']} has no words")
        if len(k["bases"]) != 5 or k["bases"] != sorted(k["bases"]) and k["kind"] not in RARE: errors.append(f"the benefit {k['kind']} has to be worth more with every tier")
    known = {k["kind"] for k in m["benefits"]}
    top = len(next(b for b in content["buildings"] if b["id"] == "museum")["levels"])
    for t in types.values():
        for hall in HALLS:
            pool, at = t[hall + "Pool"], t[hall + "At"]
            errors += [f"{t['id']}: unknown benefit {k}" for k in pool if k not in known]
            if hall == "war": errors += [f"{t['id']}: {k} is of no use in a World War" for k in pool if k in AT_HOME_ONLY]
            if at != sorted(at) or any(not 1 <= x <= top for x in at): errors.append(f"{t['id']}: the exhibits of the hall {hall} open at levels that do not exist")
            there = [f for f in all if f["type"] == t["id"] and f["hall"] == hall]
            if t["id"] != "mythical" and bool(at) != bool(there): errors.append(f"{t['id']}: exhibits and artifacts of the hall {hall} do not go together")
            if there and t["id"] != "legendary" and sum(k["era"] <= 7 for k in m["benefits"] if k["kind"] in pool) < 4: errors.append(f"{t['id']}: too few benefits for the age in which the Museum opens")
    for f in all:
        gives = f["home"] + f["war"]
        want = 0 if f["type"] != "legendary" else 6 if f["mythical"] else 5
        if len(gives) != want or len(set(gives)) != want: errors.append(f"{f['id']} needs {want} different benefits")
        errors += [f"{f['id']}: unknown benefit {k}" for k in gives if k not in known]
        if (f.get("pays") in ("food", "gold", "oil")) != (f["type"] == "legendary"): errors.append(f"{f['id']}: nobody knows what its levels cost")
        errors += [f"{f['id']}: {k} is of no use in a World War" for k in f["war"] if k in AT_HOME_ONLY]
    open_ids = {c["id"] for c in content["currencies"]}
    for s in m["unlocks"]:
        if len(s["cost"]) > 2 or not set(s["cost"]) <= open_ids: errors.append("a star asks for one or two kinds of Museum Resources")
    if len(m["unlocks"]) != 5 or len(m["levels"]) != 9 or len(m["won"]) != 6 or len(m["tierOdds"]) != 3 or len(m["rerollOdds"]) != 3: errors.append("a value of the Museum is missing")
    for i in content["items"]:
        p = i.get("piece")
        if p and not any(f["hall"] == p["hall"] and (f["type"] == p["type"] or p["type"] == "" and f["type"] != "legendary" or p["type"] == "mythical" and f["mythical"]) for f in all): errors.append(f"nothing can come out of {i['id']}")
    return errors


def table(content):
    """What each kind can add up to: in how many Legendary artifacts it is, and what a benefit of it is worth from the lowest to the highest. For looking at, see --museum."""
    all = [f for f in content["growth"]["finds"] if f["type"] == "legendary"]
    m = content["museum"]
    for b in m["benefits"]:
        pools = [f"{t['id']} ({h})" for t in m["types"] for h in HALLS if b["kind"] in t[h + "Pool"]]
        worth = [b["bases"][t] + l for t, l in ((0, 0), (2, 9), (3, 9), (4, 9))]
        print(f"{b['kind']:22} from age {b['era']:2}  {worth[0]:3} to {worth[1]:3}, {worth[2]:3}, {worth[3]:3}%   {sum(b['kind'] in f['home'] for f in all):2} and {sum(b['kind'] in f['war'] for f in all):2} Legendary   {', '.join(pools)}")
    for h in HALLS:
        print(h, *(f"{n}:" + "+".join(str(sum(x <= n for x in t[h + "At"])) for t in m["types"]) for n in range(1, 7)))
