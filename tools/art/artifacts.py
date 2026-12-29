"""Colours for the artifacts of the Museum. The pack stores those that can be crafted as masks: red is the shading of one material, green that of another, and blue
the outline with a soft shadow. Which two materials they are of is decided here: plain ones for the first artifact of a pair, nobler ones for the one with a name."""
import numpy as np
from PIL import Image

# from the darkest shade to the lightest
MATERIALS = {name: [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in ramp.split()] for name, ramp in dict(
    steel='1d242e 5d6b7a aab8c4 eef4f8', iron='17181c 42454d 7f858e c4cad0', silver='3a3f4a 8e97a5 d5dbe3 ffffff', gold='4a2a06 b0741a f0bf3e fff3b0',
    brass='35260a 8c6a20 cba446 f4e09b', bronze='2e1c0e 7c4f24 bd8442 f0cf92', copper='35150c 8f4326 cf7c4e f6c7a0', obsidian='08080d 23242f 4b4f63 9aa3bd',
    leather='20120a 5a3520 94603a cfa06c', darkleather='140c08 3a251a 654535 99765c', wood='24140a 65401f a0703c d9ae72', darkwood='160c07 40281a 6c4830 a58058',
    ivory='4b3b29 a58f6c ddcda6 fdf6e0', feather='56575e a9abb3 e3e4e6 ffffff', linen='4e4638 a89c84 e2d9c4 fffaf0', canvas='3b3120 85734d bba97a e8dcb4',
    khaki='1c2010 4d5730 828c56 bcc38e', hide='15200f 3c5529 6f8a48 b0c284', clay='3a140a 93411f cc7243 f0b487', blackclay='0c0a0c 2a2326 554a4b a59a96',
    porcelain='5b6b82 a8b9cf e4edf6 ffffff', cobalt='0d1f52 2447a0 4f7fd6 a9c8f5', celadon='22402f 5a8f6f 98c7a3 dcf3dd', jade='0e3a25 2a7f53 62b985 c3ecc9',
    turquoise='053b41 13848a 41c4bd b6f2e6', red='330909 8a1c1c c93a30 f58d73', lacquer='2c0606 7a1212 b82a20 ee8060', blue='0c1636 223f83 3f6cc0 93b8ef',
    purple='1f0c33 54267f 8a4fb8 cda3ea').items()}

# sheet and place on it: the artifacts that share this picture, each with its two materials
CRAFTED = {
    '1 1': 'sai steel brass, chatanyarassai iron gold',
    '1 2': 'xiongnubirdfinial turquoise bronze, modusbirdfinial turquoise gold',
    '1 3': 'celadondragonpitcher celadon ivory, taejoofgoryeospitcher jade gold',
    '1 4': 'mingvase cobalt porcelain, theyongleemperorsvase cobalt gold',
    '1 5': 'daosword steel lacquer, chingshihssword steel gold',
    '1 6': 'kusarigama steel bronze, shishidoskusarigama obsidian gold',
    '1 7': 'chaihairornament jade silver, wuzetianshairornament lacquer gold',
    '1 8': 'chukonucrossbow darkwood wood, zhugeliangscrossbow gold lacquer',
    '2 1': 'garakjirings silver jade, ladyhyegyeongsrings gold jade',
    '2 2': 'kaijiaarmor iron leather, suntzusarmor lacquer gold',
    '2 3': 'chulmohelmet iron brass, kimyusinshelmet cobalt gold',
    '2 4': 'dujeonggaparmor blue linen, admiralyisarmor red gold',
    '2 5': 'yoroiarmor obsidian ivory, odanobunagasarmor lacquer gold',
    '2 6': 'caligaeboots darkleather leather, agrippasboots darkleather gold',
    '2 7': 'pselionbracelet bronze ivory, cleopatraselenesbracelet gold cobalt',
    '2 8': 'gladius steel leather, spartacusgladius steel gold',
    '3 1': 'galeahelmet bronze feather, juliuscaesarshelmet gold red',
    '3 2': 'kopissword steel leather, alexanderssword gold purple',
    '3 3': 'monilenecklace bronze ivory, queenzenobiasnecklace gold turquoise',
    '3 4': 'kratervase blackclay clay, platosvase blackclay gold',
    '3 5': 'authepsaheater bronze copper, maecenasheater silver gold',
    '3 6': 'pugiodagger iron leather, brutusdagger steel gold',
    '3 8': 'scutumshield red ivory, sullasshield purple gold',
    '4 1': 'chitontunic leather linen, herodotustunic gold blue',
    '4 2': 'flangedmace iron silver, sirjohnhawkwoodsmace gold steel',
    '4 3': 'vikinghelmet bronze steel, leiferikssonshelmet gold steel',
    '4 4': 'bartmannjug clay silver, wallensteinsbartmannjug cobalt gold',
    '4 5': 'hallstattpot blackclay clay, brennushallstattpot lacquer gold',
    '4 6': 'georgianloversknot silver ivory, janeaustensloversknot gold porcelain',
    '4 7': 'scottishagatebrooch clay silver, queenvictoriasbrooch jade gold',
    '4 8': 'arbalest wood steel, andreadoriasarbalest lacquer gold',
    '5 1': 'hussarwings darkwood feather, jansobieskishussarwings gold feather',
    '5 2': 'stiletto steel darkleather, caterinasforzasstiletto silver red',
    '5 3': 'claymoresword steel leather, sirwilliamwallacessword steel blue',
    '5 4': 'napoleoniccuirass steel brass, generaldhautpoulscuirass obsidian gold',
    '5 5': 'closehelm iron steel, emperormaximilianshelm steel gold',
    '5 6': 'pomanderwatch brass silver, albrechtdurerswatch gold porcelain',
    '5 7': 'bronzehelmet darkleather bronze, annasirmuhammadshelmet cobalt gold',
    '5 8': 'bornuarmor red linen, idrisaloomasarmor blue gold',
    '6 1': 'hungamunga iron leather',
    '6 2': 'mangbetuknife copper ivory, nabiembalisknife gold ivory',
    '6 3': 'sickleblade steel wood',
    '6 4': 'kubamask wood ivory, shyaamambulangoongsmask blue gold',
    '6 5': 'elephantmask red feather, kingndehselephantmask cobalt gold',
    '6 6': 'crocodiletunic hide ivory, ptolemyiistunic jade gold',
    '6 7': 'samburunecklace red ivory',
    '6 8': 'fulaninecklace clay silver, sekuamadusnecklace gold turquoise',
    '7 1': 'songyeshield darkwood ivory, kongolosshield lacquer gold',
    '7 2': 'nupegourd clay ivory, kingtsoedesgourd darkwood gold',
    '7 3': 'bamilekepottery blackclay clay',
    '7 4': 'nativeamericanshield leather linen, ironjacketsshield red ivory',
    '7 5': 'macahuitl obsidian wood, cuauhtemocsmacahuitl jade gold',
    '7 6': 'hatchet iron wood, geronimoshatchet copper ivory',
    '7 7': 'hornclub darkleather ivory, sittingbullshornclub lacquer ivory',
    '7 8': 'navajobracelet silver turquoise, atsidisanisnavajobracelet gold turquoise',
    '8 1': 'nativeamericanbow wood feather, satantasbow lacquer feather',
    '8 2': 'nativeamericanheaddress leather feather, redcloudsheaddress red feather',
    '8 3': 'tlingitarmor darkwood wood, gushxeenstlingitarmor turquoise wood',
    '8 4': 'bonebreastplate leather ivory, whiteeaglesbonebreastplate red feather',
    '8 5': 'mocheearornament turquoise copper, ladyofcaosmocheearornament turquoise gold',
    '8 6': 'dancingdog clay linen, acamapichtlisdancingdog jade gold',
    '8 7': 'incajewelry bronze turquoise, pachacutisincanjewelry gold turquoise',
    '8 8': 'tlalocvessel blue clay, itzcoatlstlalocvessel turquoise gold',
    'ww01 1': 'entrenchingtool iron wood, thefrontlinesentrenchingtool copper steel',
    'ww01 2': 'f1grenade khaki steel, britishbombingpartiesf1grenade brass steel',
    'ww01 3': 'feltpickelhaube brass khaki, kaiserwilhelmiispickelhaube gold obsidian',
    'ww01 4': 'fieldsurgerykit leather canvas, ernesthemingwaysfieldsurgerykit steel leather',
    'ww01 5': 'aluminumammunitionbox brass silver, lz72saluminumammunitionbox brass obsidian',
    'ww01 6': 'brewsterbodyshield steel canvas, casimirzeglensbrewsterbodyshield brass leather',
    'ww01 7': 'brodiehelmet khaki leather, johnleopoldbrodieshelmet copper canvas',
    'ww01 8': 'doughboymesskit iron silver, impromptuchefsmesskit copper brass',
    'ww02 1': 'signallinglamp leather khaki, signalcorpssignallinglamp brass wood',
    'ww02 2': 'splattermask iron leather, sirjohnmonashssplattermask brass steel',
    'ww02 3': 'stielhandgranate iron wood, 28thdivisionsstielhandgranate brass darkwood',
    'ww02 4': 'trenchbinoculars darkleather khaki, majorheskethprichardsbinoculars obsidian brass',
    'ww02 5': 'frenchkepi red blue, thefrenchforeignlegionskepi gold linen',
    'ww02 6': 'gasalarmrattle iron wood, 1staifsgasalarmrattle brass lacquer',
    'ww02 7': 'lugerpistol iron wood, georglugerspistol silver ivory',
    'ww02 8': 'princessmarygiftbox leather brass, princessmaryschristmasgiftbox red gold',
    'ww03 5': 'trenchclub iron wood, raidingpartiestrenchclub brass darkwood',
    'ww03 6': 'trenchknife iron brass, aefstrenchknife steel gold',
    'ww03 7': 'trenchphone obsidian wood, hellogirlstrenchphone brass leather',
    'ww03 8': 'typebaerialcamera darkwood brass, fcvlawstypebaerialcamera obsidian gold',
}

# the others have pictures of their own: the end of their names in the pack
LEGENDARY = dict(p.split(':') for p in '''
    stoplerrevolver:revolver napoleonsbicornehat:napoleons_hat swordofgoujian:goujian augustusstatuemusclecuirass:cuirass maskofagamemnon:agamemnon
    fengguanphoenixcrown:phoenix_crown sillagoldcrown:silla_crown tokugawaieyasushelmet:tokugawa rosettastone:rosetta_stone sphinxoftaharqo:sphinx
    thebookoffiverings:musashi_scroll admiralyishelmet:yi_helmet azteccalendar:calender doubleheadedserpent:serpent captainscroixdeguerre:rickenbacker_medal
    christmasfootball:christmas_football suttonhoohelmet:sutton_hoo maskoftutankhamun:mask_of_tutankhamun nefertitibust:nefertiti_bust ruyiscepter:ruyi_scepter
    enigmamachine:enigma_machine antikytheramechanism:antikythera_mechanism personalcomputer:pc lewischessmen:lewis_chessmen sojournermarsrover:sojourner_mars_rover
    lycurguscup:lycurgus_cup helgobuddha:helgo_buddha soulcatcher:soul_catcher jadeolmecmask:jade_olmec_mask ashantikuduo:lidded_Ashanti_Vessel livessel:li_vessel
    thinkerofcernavoda:thinker_of_cernavoda clemsohmswingsuit:wingsuit leoniparadeshield:leoni_parade_shield warkavase:warka_vase morsetelegraph:morse_telegraph
    edisonselectriclamp:edison_bulb thebookofkells:book_of_kells headsofhevajra:heads_of_hevajra keyedenglishguitar:keyed_english_guitar
    codeofhammurabi:code_of_hammurabi quimbayatreasure:quimbaya_treasure minoanbullleaper:minoan_bull_leaper swimmingreindeer:swimming_reindeer
    dilophosaurusskull:dilophosaurus_skull goldenlyreofur:golden_lyre_of_ur beninroyalivorymask:benin_royal_ivory_mask tibetandungdkar:tibetan_dung_dkar
    monalisa:mona_lisa romandodecahedron:roman_dodecahedron buddhistcupstand:buddhist_cup_stand sarirareliquary:sarira_reliquary redbaronsengine:red_baron_s_engine
    demarcationstone:demarcation_stone generalpershingsbasrelief:pershing_relief thewhitedeathswarkit:white_deaths_war_kit
    davincisflyingmachine:da_vincis_flying_machine vz9avrocar:avrocar joyeusesword:joyeuse_sword tizonasword:tizona_sword gemini8helmet:spacehelmet
    gemini8gloves:spaceglove nordenbombsight:norden_bombsight leonidasbust:leonidas_bust t34tankengine:T34TankEngine leftwichtrophy:leftwich_trophy
    10thmountaindivisionwarkit:ski_warfare_set greatimperialcrown:great_imperial_crown rq2pioneer:sq2_pioneer welrodmkii:welrod_mk_II
    sanadayukimurasarmor:yukimura_sanada_armor asm135antisatellitemissile:asm135 davincismachinegun:da_vincis_machine_gun zg1229vampir:vampir
    captmcconnellsheroensemble:hero_ensemble juliuscaesarstatue:julius_statue ramessesiisabusimbel:abu_simbel desertstormpsn8manpack:psn_8 theartofwar:the_art_of_war
    asdictype113x:asdic normandyscr536walkietalkie:walkie_talkie armreliquaryofcharlemagne:arm_reliquary_of_charlemagne supermarinespitfireengine:spitfire_engine
    hueyarmamentsystem:huey_armament flammashelmet:flammas_helmet narmerpalette:narmer_palette caligulasring:caligulas_sapphire_ring crescentblade:crescent_blade
    crocodilemask:crocodile_mask cryolophosaurusskull:dino_skull maoriwarclub:maori_war_club planegyrogunsight:gyro_gunsight
    creightonabramstankcommanderkit:abrams_tank_commander_kit britishkettledrum:british_kettle_drum batterseashield:battersea_shield ravenrattle:raven_rattle
    sophilosdinos:sophilos_dinos wingedvictoryofsamothrace:winged_victory_samothrace libertybell:liberty_bell bustoframessesii:bust_of_ramesses_ii
    napoleonsboxlockpistol:napoleon_boxlock_pistol berlichingensironprosthetichand:berlichingen_iron_prosthetic_hand elephantarcherquiver:elephant_archer_quiver
    olmeccolossalheads:olmec_colossal_heads ninemensmorris:nine_mens_morris kohinoordiamond:koh_i_noor_diamond moldgoldcape:mold_gold_cape mahiole:mahiole
    trundholmsunchariot:sun_chariot alfredjewel:alfred_jewel analyticalengine:analytical_engine southgovernorcompass:south_governor_compass cyruscylinder:cyrus_cylinder
    babylonianmapoftheworld:babylonian_map greekfirepot:greek_fire_pot heilongjianghandcannon:chinese_hand_cannon lowenmenschfigurine:lowenmech_figurine
    paluxyriverdinosaurtracks:pauluxy_dino_tracks bachdangstakes:bach_dang_stakes turingwelchmanbombe:turing_welchman_bombe washingtonspenknife:washington_pen_knife
    gyerimrodagger:gyerim_ro_dagger plaguedoctormask:plague_doctor_mask'''.split())
# these are not in the pack: see later() in import_art.py
LATER = dict(crownofsaintwenceslas='crown_of_st_wenceslas', goldenetruscanorphicbook='etruscan_orphic_book', canadiantransformationmask='canadian_transformation_mask',
             hnefatafl='kings_table_viking_chess')


def coloured(mask, first, second):
    """The mask as a picture, right side up."""
    p = np.asarray(mask.convert('RGBA')).astype(np.float32)[::-1]
    one, two, all = p[..., 0], p[..., 1], p[..., :3].max(2)

    def light(mine, other):
        on = (mine > other) & (mine > 25)
        if on.sum() < 30: return mine / 255
        low, high = np.percentile(mine[on], [3, 99])  # every mask uses the whole ramp
        return .25 + .75 * np.clip((mine - low) / max(high - low, 20), 0, 1) ** 1.3

    def shade(name, light):
        ramp = np.array(MATERIALS[name], np.float32)
        return np.stack([np.interp(light, np.linspace(0, 1, len(ramp)), ramp[:, c]) for c in range(3)], -1)
    share = (one / np.maximum(one + two, 1))[..., None]
    solid = np.clip((one + two) / 60, 0, 1)[..., None]  # what neither of them covers is outline and shadow
    rgb = (shade(first, light(one, two)) * share + shade(second, light(two, one)) * (1 - share)) * solid + np.array([12, 9, 16], np.float32) * (1 - solid)
    return Image.fromarray(np.dstack([rgb, all]).clip(0, 255).round().astype(np.uint8), 'RGBA')
