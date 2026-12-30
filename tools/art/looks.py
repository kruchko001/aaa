"""Which picture and sound of ccc-assets plays which role in Astra. This is the file to edit for another look."""

# The cloth of one's own side and of the other one, in shares of red, green and blue. The pack paints it in greys.
SIDES = {'own': (.3, .56, 1), 'foe': (.98, .24, .2)}

# Astra's own ids on the left. A building look is a list of levels; names are sprite names of the pack.
#   scale  Astra's footprint / the footprint the picture was drawn for, k the same for a single level
#   ground lies flat under everything, body stands on it, top is a gun that turns (nine pictures, north to south by west)
#   sprung is a trap that has gone off, rest what is left of a building when it has fallen, ripe a tree or a mine that can be picked,
#   behind the half of a bastion on the far side of its courtyard,
#   aside  so many tiles to the upper right and to the upper left of the middle of its ground a house stands, where the troops have their yard before it (Yard.cs)
def b(scale, *levels, **more): return dict(scale=scale, levels=levels, **more)
def lv(ground, *body, top=None, k=1, **more): return dict(ground=ground, body=body, top=top, k=k, **more)
def trap(name, sprung=None, **more): return lv(None, name, sprung=sprung or name + '_Sprung', **more)

def spread(n, *looks):
    """So many levels, with these looks one after the other."""
    return [looks[i * len(looks) // n] for i in range(n)]
def many(prefix, *numbers): return [prefix + str(i) for i in numbers]
def on(first, last, n, names):
    """n levels of plain pictures; the ground changes with the look."""
    return [lv(first if i < n / 2 else last, body) for i, body in enumerate(spread(n, *names))]
def ages(n, early, late):
    """n levels up to the last age: the early looks one after the other up to the Cold War Age, then those that the pack drew
    for an age. late is {age: look}; an age without one keeps the last."""
    first = 19 - n
    levels = spread(max(0, 13 - first), *early)
    for age in range(max(13, first), 19):
        fit = [late[a] for a in sorted(late) if a <= age]
        levels.append(fit[-1] if fit else early[-1])
    return levels
def later(pattern, *numbers, ground=None, sprung=None, **more):
    """Pictures of the late ages: the pack counts ages from 0. A number with a letter behind it is written out."""
    if sprung: return {n + 1: lv(ground, pattern.format(n), sprung=sprung.format(n), **more) for n in numbers}
    return {int(str(n).rstrip('ab')) + 1: lv(ground, pattern.format(n), **more) for n in numbers}

def home(two, s, front):
    """The Town Center through 18 ages in one of the five styles. The late ones are put together from two pictures."""
    t = lambda *parts: tuple('TownCenter_' + p for p in parts)
    late = lambda age: (f'{age}{s}_towncenter_back' if (age, s) != (16, 'a') else '16_towncenter_back', f'{age}{"a" if s in "ack" else "m"}_towncenter_front')
    return [t('0m'), t('1m_1'), t('1m_2'), t(two), t(f'3{s}_3'), t(f'3{s}_4'), t(f'5{s}_1'), t(f'5{s}_2'), t(f'8{s}_1'),
            t(f'8{s}_1', f'8{s}_2'), t(f'10{s}_1', front), t(f'10{s}_1', '11a_1_Front')] + [late(age) for age in range(12, 18)]
BOOKS = many('Library_', '8_1', '8_2', '8_3', '10_1', '10_2', '10_3', '11')
LATE_BOOKS = later('{}_library', 13, 14) | later('{}_library_a', 15, 16, 17)
def stalls(*names):
    """The market of the first twelve ages: the house, and the stalls in front of it."""
    return [(f'Market_{n}', f'Market_{n}_Front') for n in ('1m_1', '1m_2', *names, '8_1', '10_1')] + [('market_11_1', 'market_11_1_front')]
LATE_STALLS = {n + 1: lv(None, f'{n}_market_a', f'{n}_market_a_front', k=k) for n, k in ((12, .9), (13, .9), (15, .85), (16, .85), (17, .87))}
def shrines(s): return [f'Temple_{n}' for n in {'m': ('2me_1', '3m_1', '3m_2'), 'ne': ('2ne_1', '3ne_2', '3ne_3')}.get(s, (f'2{s}_1', f'3{s}_1', f'3{s}_2'))] \
    + [f'Temple_5{s}_1', f'Temple_5{s}_2', f'Temple_8{s}_1', f'12{s}_temple_1']
def vaults(s): return [(f'Bank_5{s}_{n}',) for n in (1, 2, 3)]
SPLAT2, SPLAT2_LATE, SPLAT3, SPLAT3_LATE, CAMP3, CAMP3_LATE = 'Splat2x2_Military_1m', 'Splat2x2_Military_8m', 'Splat3x3_1m', 'Splat3x3_3a', 'Splat3x3_Military_1m', 'Splat3x3_Military_8m'

BUILDINGS = {
    'towncenter': b(1, *[lv('Splat6x6_3m', *t) for t in home('2a', 'a', '10a_1_Front')]),
    'house': b(1, lv('Splat2x2_1m', 'House_2a')),
    'farm': b(1, *ages(18, (lv('Farm_1m_Splat', 'Farm_1m_1'), lv('Farm_2a_1_Splat', 'Farm_2a_1'), lv('Farm_2a_1_Splat', 'Farm_3a_4'),
                            lv('Farm_3a_7_Splat', 'Farm_3a_7'), lv('Farm_5a_1_Splat', 'Farm_5a_1'), lv('Farm_5a_3_Splat', 'Farm_5a_3'),
                            lv('Farm_8_1_Splat', 'Farm_8_1'), lv('Farm_8_1_Splat', 'Farm_8_3'), lv('Farm_8_1_Splat', 'Farm_10_3')),
                       later('{}_farm_a', 12, 13, 14, 15, 16) | later('{}_farm_a', 17, k=1.35))),
    'caravan': b(1, *[lv(SPLAT3 if i < 7 else 'Splat3x3_3m' if i < 12 else SPLAT3_LATE, f'{n}_SE0000', k=k) for i, (n, k) in enumerate(
        [(f'{n}m_Caravan', 2.1) for n in (1, 3, 4, 5, 7, 8, 10, 11)] + [(f'{n}m_Caravan', 1.75) for n in (13, 15, 17, 20, 22, 25)]
        + [('27m_caravan', 1.4), ('28m_caravan', 1.35), ('30m_caravan', 1.25), ('31m_caravan', 1.15)])]),
    'oilwell': b(1, *ages(11, [lv(SPLAT2 if i < 2 else SPLAT2_LATE, 'Oil_Well_' + n) for i, n in enumerate(('5m_1', '8_1', '8_2', '10_1', '11'))],
                            later('{}_oil_well_a', 13, 14, 15))),
    'mill': b(1, *ages(18, [lv(None, g) for g in many('Granary_', '1m_1', '1m_2', '2a_1', '3a_3', '3a_5', '5a_1', '5a_2', '8_1', '8_2', '10_1', '11')],
                       later('{}_granary', 12, 13, 14, k=.95) | later('{}_granary_a', 15, 16, 17, k=1.1))),
    'market': b(1, *ages(18, [lv(None, *m) for m in stalls('2a_1', '3a_4', '3a_5', '3a_6', '3a_7', '5a_1', '5a_2')], LATE_STALLS)),
    'storehouse': b(1, *ages(16, [lv(SPLAT3_LATE, s) for s in (*many('Store_House_', *range(1, 10)), 'store_house_11')], later('{}_storehouse', 12, 13, k=.95) | later('{}_storehouse_a', 15, k=.95))),
    'temple': b(1, *[lv(SPLAT3_LATE, t, k=.95) for t in shrines('a')]),
    'vault': b(1, *[lv(SPLAT3_LATE, *v) for v in vaults('a')], *[lv(SPLAT3_LATE, v, k=k) for v, k in
                    (('Bank_8_1', 1), ('Bank_8_2', 1), ('Bank_10_1', 1), ('Bank_11', 1), ('12_bank', .95), ('13_bank', .9), ('14_bank', .9), ('15_bank_a', .88), ('16_bank_a', .8))]),
    'archive': b(.9, *[lv(None, a) for a in many('archive_', *range(1, 7))]),
    'fruittree': b(.8, lv(None, 'Tileset01_Tree01_Fruit', ripe='Tileset01_Tree01_STATE2')),
    'goldmine': b(1, lv(None, 'Tileset01_GoodySmall03', ripe='Tileset01_GoodySmall03_STATE3')),
    # what events give away for some days
    'safehouse': b(.92, lv(None, 'event_safehouse')), 'petroleumreserve': b(1, lv(None, 'event_spr')), 'frenchconsulate': b(1, lv(None, 'event_french_consulate')),
    'presentworkshop': b(.92, lv(None, 'Event_giving_workshop')),
    'oilrefinery': b(1, *ages(11, [lv(SPLAT2 if i < 2 else SPLAT2_LATE, 'Refinery_' + n) for i, n in enumerate(('5m_1', '8_1', '8_2', '10_1', '11'))],
                              later('{}_oil_refinery', 13, 14, k=.9) | later('{}_oil_refinery_a', 15, k=.9))),
    # the pack draws a platform and the house on it one after the other: every new picture takes the place of one of the two
    'dock': b(.8, *ages(15, [lv(None, f'dock_Lvl_{p}', f'dock_Lvl_{h}', k=.86 if p == 10 else 1) for p, h in ((2, 1), (2, 3), (4, 3), (4, 5), (6, 5), (6, 7), (8, 7), (8, 9), (10, 9))],
                         {13: lv(None, 'dock_Lvl_10', '12_league_dock', k=.86), 14: lv(None, '13_league_dock', '12_league_dock'), 15: lv(None, '13_league_dock', '14_league_dock'),
                          16: lv(None, '15_league_dock', k=.95), 17: lv(None, '16_league_dock_a', k=.95)})),
    'library': b(1, *ages(14, [lv(SPLAT3_LATE, t) for t in ('University_3a_1', 'University_3a_2', 'Library_5a_1', 'Library_5a_2', *BOOKS)], LATE_BOOKS)),
    'councilchambers': b(.42, *[lv(None, t) for t in spread(14, *many('council_0', 1, 2, 3, 4, 5))]),
    'university': b(1, *ages(12, [lv(None, t) for t in many('University_', *range(1, 8))], later('{}_university', 13, 14, k=.95) | later('{}_university_a', 15, 16, k=.95))),
    'museum': b(.4, *[lv(None, t) for t in spread(12, *many('museum_', *range(1, 7)))]),

    'barracks': b(1, *ages(18, [lv(f'Barracks_Splat_0{g}', f'Barracks_{i:02}') for i, g in zip(range(1, 11), (1, 1, 1, 2, 2, 3, 3, 3, 5, 5))],
                            {13: lv('12_barracks_splat', '12_barracks'), 14: lv('12_barracks_splat', '13_barracks'), 15: lv('12_barracks_splat', '14_barracks'),
                             16: lv('15_barracks_splat_a', '15_barracks_a'), 17: lv('16_barracks_splat_a', '16_barracks_a'), 18: lv('17_barracks_splat_a', '17_barracks_a')}),
                  ground_scale=1, aside=(0, 1.5)),
    'factory': b(1, *ages(11, [lv('Barracks_Splat_05', f) for f in many('Factory_', 1, 3, 5, 7, 9)], later('{}_factory_a', 13, 14, ground='Barracks_Splat_05') | later('{}_factory_a', 15, ground='Barracks_Splat_05')), aside=(0, 1.4)),
    'airstrip': b(1, *ages(10, [lv(f'AirStrip_{g}_Splat', f'AirStrip_{i}') for i, g in ((1, 1), (2, 1), (3, 3), (5, 3))],
                           {13: lv('AirStrip_3_Splat', '13_airstrip'), 15: lv('AirStrip_3_Splat', '14_airstrip', k=.8), 16: lv('AirStrip_3_Splat', '15_airstrip_a', k=.78)}), aside=(1.5, 0)),
    'waracademy': b(1, *ages(14, [lv(CAMP3 if i < 3 else CAMP3_LATE, t) for i, t in enumerate(many('Tower_Armory_', *range(1, 10)))],
                                 {13: lv(CAMP3_LATE, '12_tower_armory')} | later('{}_tower_armory_a', 15, 16, ground=CAMP3_LATE))),
    'mercenarycamp': b(.9, *ages(16, [lv(None, f'Merc_Camp_{camp}', f'Merc_Camp_{flag}') for camp, flag in (
                                 ('1m_1', 'Flag_1'), ('1m_1', 'Flag_2'), ('1m_2', 'Flag_3'), ('1m_2', 'Flag_4'), ('5m_3', 'Flag_6'), ('5m_3', 'Flag_7'), ('08', 'Flag_8'), ('08', 'Flag_9'),
                                 ('10_Splat', 'Flag_10'), ('11_splat', 'flag_11'))],
                                 {n + 1: lv(None, f'{n}_merc_camp_splat', f'{n}_merc_camp_flag') for n in (12, 13, 14)} | {16: lv(None, '15_merc_camp_splat_a', '15_merc_camp_flag_a')})),
    'dronefactory': b(.72, *[lv(None, *n) for n in (('15_drone_command_a', '15_drone_command_top_a'), ('16_drone_command_a', '16_drone_command_top_a'), ('17_drone_command_a',))]),
    'blacksmith': b(.95, *ages(17, [lv(SPLAT3 if i < 6 else 'Splat3x3_3m', *(many('Blacksmith_', 7, 8) if i == 8 else [f'Blacksmith_{i}'])) for i in range(11)],
                               later('{}_blacksmith', 12, 13, 14, k=.9) | later('{}_blacksmith_a', 15, 16, k=.9) | later('{}_blacksmith_a', 17, k=1.1))),
    'alliancegate': b(.5, *ages(15, [lv(None, g) for g in many('Alliance_Gate_', '01', '02', '03', '04', '05', '9')], later('{}_alliance_gate_a', 15, k=.98))),
    'commandpost': b(1, *ages(15, [lv(CAMP3 if i < 4 else CAMP3_LATE, n) for i, n in enumerate(many('CommandPost_', *range(1, 10)))],
                                {13: lv(CAMP3_LATE, '12_commandpost')} | later('{}_command_post', 13, 14, 15, ground=CAMP3_LATE) | later('{}_command_post_a', 16, 17, ground=CAMP3_LATE))),
    'stronghold': b(1, *ages(16, [lv(CAMP3 if i < 3 else CAMP3_LATE, n) for i, n in enumerate(many('Stronghold_', *range(1, 7)))], later('{}_stronghold_a', 15, ground=CAMP3_LATE))),
    'embassy': b(.45, *[lv(None, *many('Embassy_', *n)) for n in spread(13, (1,), (1, 2), (1, 2, 3), (4,), (4, 5), (6,), (7,))]),
    'parliament': b(.8, *ages(15, [lv(None, n) for n in many('parliament_', *range(1, 7))], {13: lv(None, 'parliament_7'), 18: lv(None, '17_parliament')})),
    'castle': b(1, *ages(13, [lv(None, *many('Castle_', *n)) for n in ((1,), (3,), (5,), (6,), (6, 7), (8,), (8, 9))],
                           later('{}_castle', 12, 14) | {14: lv(None, '12_castle', '13_castle')} | later('{}_castle_a', 15, 16, 17, k=.95))),
    'manufactory': b(1.15, *[lv(CAMP3_LATE, t) for t in spread(10, *many('Fabricator_0', 1, 2, 3, 4, 5))]),

    'tower': b(1, *ages(18, [lv(CAMP3 if i < 7 else CAMP3_LATE, n) for i, n in enumerate(many('Tower_', *range(1, 13)))],
                         later('{}_tower', 12, 13, 14, ground=CAMP3_LATE) | later('{}_tower_a', 15, ground=CAMP3_LATE, k=.92) | later('{}_tower_a', 16, 17, ground=CAMP3_LATE, k=1.05)), ground_scale=1),
    'garrison': b(1, *ages(16, [lv(CAMP3 if i < 4 else CAMP3_LATE, n) for i, n in enumerate(many('Tower_Troop_', '1m_2', '1m_3', '3m_4', '3m_5', '3m_6', '3m_7', '3m_8', '3m_9', '10', '11'))],
                             later('{}_tower_troop', 12, 13, 14, ground=CAMP3_LATE, k=.9) | later('{}_tower_troop_a', 15, ground=CAMP3_LATE, k=.88)
                             | later('{}_tower_troop_a', 16, 17, ground=CAMP3_LATE, k=.95)), ground_scale=1),
    'catapult': b(1, *[lv(CAMP3 if i < 4 else 'Splat3x3_Military_5m' if i < 7 else CAMP3_LATE, f'Catapult_{body}', top=f'Catapult_{top}m_Rotate')
                         for i, (body, top) in enumerate(spread(15, (1, 3), (2, 3), (4, 5), (5, 5), (6, 6), (7, 10), (8, 11), (9, 12), (10, 13), (11, 15), (12, 16), (12, 17)))],
                  ground_scale=2 / 3),
    'ballistatower': b(1, *[lv(SPLAT2 if i < 5 else SPLAT2_LATE, f'Tower_Ballista_{body}', top=f'Ballista_{top}m_Rotate')
                            for i, (body, top) in enumerate(spread(14, (2, 3), (4, 5), (5, 6), (6, 6), (7, 10), (8, 11), (9, 12), (10, 15), (11, 16), (11, 17)))]),
    'bunker': b(1, *ages(10, [lv(CAMP3_LATE, t) for t in ('Tower_Bunker', *many('Tower_Bunker_', 2, 3, 4, 5))],
                         later('{}_tower_bunker', 12, 13, 14, ground=CAMP3_LATE, k=.9) | later('{}_tower_bunker_a', 15, 16, 17, ground=CAMP3_LATE, k=.88))),
    'snipertower': b(.9, *ages(10, [lv(SPLAT2_LATE, t) for t in many('Sniper_', 2, 4, 6, 8)], later('{}_sniper_a', 13, 14, ground=SPLAT2_LATE) | later('{}_sniper_tower_a', 15, ground=SPLAT2_LATE)),
                     ground_scale=1),
    'airdefense': b(1, *[lv(CAMP3_LATE, f'Tower_Anti_Aircraft_Gun_Bunker_{body}', top=f'Air_Defense_{top}m_Rotate')
                           for body, top in ((1, 6), (2, 6), (3, 10), (4, 10), (5, 11), (6, 12), (7, 13), (9, 15), (11, 16), (12, 17))], ground_scale=1),
    'missilesilo': b(1, *ages(9, [lv(None, 'missile_silo_02', 'missile_silo_hatch_02_ANIM_D0001'), lv(None, 'missile_silo_03', 'missile_silo_hatch_03_ANIM_D0000'),
                                   lv(None, 'missile_silo_04', 'missile_silo_hatch_04_ANIM_D0000')],
                               {n + 1: lv(None, f'{n}_missile_silo_a', f'{n}_missile_silo_hatch_anim1') for n in range(12, 17)} | {18: lv(None, '17_missile_silo_a', '17_missile_silo_hatch_0001')})),
    'stables': b(1, *ages(14, [lv(CAMP3 if i < 3 else CAMP3_LATE, f'Tower_Stables_{n}') for i, n in enumerate((1, 2, 3, 5, 6, 8, 9, 10, 12))],
                           later('{}_tower_stables', 12, 13, 14, ground=CAMP3_LATE) | later('{}_tower_stables_a', 15, ground=CAMP3_LATE) | later('{}_tower_stable_a', 16, 17, ground=CAMP3_LATE)), ground_scale=1),
    'redoubt': b(1, *ages(12, [lv(CAMP3_LATE, t) for t in many('Tower_Fire_', *range(1, 7))],
                            later('{}_tower_fire', 12, 13, 14, ground=CAMP3_LATE) | later('{}_tower_fire_a', 15, 16, 17, ground=CAMP3_LATE)), ground_scale=1),
    'rocketarsenal': b(1, *ages(7, [lv(CAMP3_LATE, 'rocket_arsenal_01')], {13: lv(CAMP3_LATE, '12_rocket_arsenal')} | later('{}_rocket_arsenal_a', 15, 16, 17, ground=CAMP3_LATE)), ground_scale=1),
    'spiketrap': b(.9, *[trap(t) for t in spread(16, *many('Trap_SpikePit_', 1, 2, 3, 4, 5, 6, 7, 9))]),
    'caltrops': b(.95, *ages(15, [trap(t) for t in many('Trap_Caltrops_', *range(1, 11))], later('{}_trap_caltrops', 12, 16, sprung='{}_trap_caltrops_sprung')
                             | later('{}_trap_caltrops_a', 13, 14, 15, sprung='{}_trap_caltrops_a_sprung'))),
    'ambushtrap': b(.95, *ages(14, [trap(t) for t in many('Trap_Ambush_', *range(1, 9))], later('{}_trap_ambush', 12, sprung='{}_trap_ambush_sprung')
                               | later('{}_trap_ambush_a', 13, 14, 16, 17, sprung='{}_trap_ambush_a_sprung') | later('{}_trap_ambush_a', 15, sprung='{}_trap_ambush_Sprung_a'))),
    'signalflare': b(.95, *ages(7, [trap('trap_tripwire_1', 'trap_tripwire_1_sprung'), trap('trap_tripwire_2', 'trap_tripwire_2')], later('{}_trap_tripwire_a', 14, sprung='{}_trap_tripwire_sprung_a')
                                | later('{}_trap_tripwire_a', 15, 17, sprung='{}_trap_tripwire_a_sprung') | later('{}_tripwire_a', 16, sprung='{}_tripwire_a_sprung'))),
    'sambattery': b(.95, *ages(9, [trap('Trap_Air_4', 'Trap_Air_4_Empty'), trap('Trap_Air_6', 'Trap_Air_6_Empty'), trap('trap_air_7', 'trap_air_7_empty')],
                               later('{}_trap_air_a', 12, 13, 14, 16, 17, sprung='{}_trap_air_a_empty') | later('{}_trap_air_b', 15, sprung='{}_trap_air_b_empty'))),
    'claymore': b(.95, *ages(7, [trap('trap_claymore_1', 'trap_claymore_1_sprung'), trap('trap_claymore_2', 'trap_claymore_2_sprung')], later('{}_trap_claymore_a', 14, sprung='{}_trap_claymore_sprung_a')
                             | later('{}_trap_claymore_a', 15, 16, sprung='{}_trap_claymore_a_sprung'))),
    'decoytrap': b(.95, *[trap('trap_decoy_tower0001', 'trap_decoy_tower0025')] * 8),
    'gciradar': b(.95, *ages(4, [lv(None, '14_trap_gci_radar_base', top='14_Trap_GCI_Radar_Rotate')], {16: lv(None, '15_trap_gci_radar_base', top='15_Trap_GCI_Radar_Rotate'),
                             17: lv(None, '16_gci_radar_a_base', top='16_Trap_GCI_Radar_Rotate'), 18: lv(None, '17_gci_radar_a_base', top='17_Trap_GCI_Radar_Rotate')})),
    'armoredambush': b(.95, trap('13_trap_afv', '13_trap_afv_sprung'), trap('14_trap_afv', '14_trap_afv_sprung'), trap('15_trap_afv_anim1', '15_trap_afv_sprung'),
                       trap('16_trap_afv', '16_trap_afv_sprung'), trap('17_trap_afv0001', '16_trap_afv_sprung')),
    # a corner of the wall, by the way it looks: the plain one towards us, the others with the letters of their side; the client chooses by the place
    **{'bastion' + role: b(1, *[lv(None, f'wall_bastion_{n}_{side}_front', behind=f'wall_bastion_{n}_{side}_back', rest=f'wall_bastion_{8 if n == 7 else n}_debris_{side}') for n in spread(13, *range(1, 9))])
       for role, side in (('', 'SE'), ('@ne', 'NE'), ('@nw', 'NW'), ('@sw', 'SW'))},
    # wonders: one look each
    **{id: b(scale, lv(None, picture)) for id, scale, picture in (
        ('pyramids', 1, 'Wonder_Pyramid'), ('stonehenge', 1, 'Wonder_StoneHenge'), ('acropolis', 1, 'Wonder_Acropolis'), ('hanginggardens', 1, 'Wonder_HangingGardens'),
        ('colosseum', 1, 'Wonder_Colosseum'), ('terracottaarmy', 1, 'Wonder_Terracotta'), ('notredame', 1, 'Wonder_Notre_Dame'), ('forbiddencity', 1, 'Wonder_ForbiddenCity'),
        ('angkorwat', 1, 'Wonder_AnkorWat'), ('tajmahal', 1, 'Wonder_TajMahal'), ('tikal', 1, 'Wonder_Tikal'), ('versailles', 1, 'Wonder_Versailles'),
        ('statueofliberty', 1, 'Wonder_StatueLiberty'), ('kremlin', 1, 'Wonder_Kremlin'), ('eiffeltower', 1, 'Wonder_EiffelTower'), ('brandenburggate', 1, 'Wonder_Brandenburg'),
        ('operahouse', 1, 'Wonder_OperaHouse'), ('pentagon', 1, 'Wonder_Pentagon'), ('spaceneedle', 1, 'Wonder_Space_Needle'), ('unitednations', 1, 'Wonder_UNBuilding'),
        ('unisphere', 1, '12_wonder_unisphere'), ('verylargearray', 1, '12_wonder_very_large_array'), ('lotustemple', 1, '12_wonder_lotus_temple'), ('spaceshuttle', 1, '12_wonder_space_shuttle'),
        ('taipei101', 1, 'Wonder_Taipei_101'), ('burjalarab', 1, 'Wonder_Burj_Al_Arab'), ('hermitage', 1, 'wonder_hermitage'), ('stadiumaustralia', 1, '14_wonder_sydney_olympic_stadium'))},
}
# wall, by level: Wall_Post_, Wall_Left_, Wall_Right_, Wall_Corner_
WALLS = ('1m_1', '1m_2', '3m_3', '3m_4', '3m_5', '5m_6', '5m_7', '5m_8', '5m_9', '5m_10', '5m_11', '8m_12', '8m_13', '8m_14', '10m_15', '10m_16')
# gate, by level: the pictures of one that is closed and of one that stands open. {} is l where the wall runs to the back left and r where it runs
# to the back right. From the fifteenth age on one half of the pack's gates is a whole one
GATES = [((f'Wall_Gate_{n}_{{}}1', f'Wall_Gate_{n}_{{}}2'), (f'Wall_Gate_{n}_{{}}1o', f'Wall_Gate_{n}_{{}}2o')) for n in (*range(1, 16, 2), 16, 17)] \
    + [((f'{n}_wall_gate_a_{{}}1', f'{n}_wall_gate_a_{{}}2'), (f'{n}_wall_gate_a_{{}}1o', f'{n}_wall_gate_a_{{}}2o')) for n in (12, 13)] \
    + [(('14_wall_gate_a_{}1', '14_wall_gate_a_{}_top'), ('14_wall_gate_a_{}1o', '14_wall_gate_a_{}_top'))] \
    + [((f'{n}_wall_gate_a_{{}}1',), (f'{n}_wall_gate_a_{{}}1o',)) for n in (15, 16)] \
    + [(('17_wall_gate_a_base_{}', '17_wall_gate_a_{}1'), ('17_wall_gate_a_base_{}', '17_wall_gate_a_{}1o'))]
def halves(names, side): return [n.format(side.upper() if n.startswith('Wall') else side) for n in names]

# road, by level: what lies on one tile, by the neighbours it joins. The corners are named after the side of the picture. The client mirrors
# a piece for the four turns that are missing here
PIECES = ('Single', 'Cap_NE', 'Cap_SE', 'Elbow_N', 'Elbow_S', 'Elbow_W', 'Straight_R', 'Tbone_NW', 'Tbone_SW', 'X')
def paved(n): return [f'{n}_road_{p.lower()}' if n > 11 else f'Road_{n}m_{p}' for p in PIECES]
ROADS = [paved(n) for n in (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 10, 10, 12, 13, 14, 15, 16, 16)]
# The roads of the ages 14 to 17 are in the pack, but its list of places belongs to another version of their picture. These places are measured:
# a box that holds the piece, and True for one that lies on its side
ROAD_SHEET = '36f469ee2a740358f389f02e6d31d45f'
CUTS = {f'{n}_road_{p}': box for n, places in {
    13: dict(straight_r=(66, 0, 132, 56), cap_se=(132, 5, 198, 55), cap_ne=(198, 0, 262, 51), tbone_nw=(264, 0, 330, 55), tbone_sw=(264, 55, 330, 109), x=(330, 55, 396, 109),
             single=(200, 113, 264, 161), elbow_w=(206, 161, 260, 214), elbow_n=(464, 0, 508, 67, True), elbow_s=(464, 66, 512, 134, True)),
    14: dict(straight_r=(132, 109, 198, 161), cap_ne=(66, 161, 132, 214), cap_se=(132, 161, 197, 214), tbone_nw=(396, 109, 462, 161), tbone_sw=(66, 55, 132, 109), x=(330, 109, 396, 161),
             single=(463, 198, 512, 264, True), elbow_w=(130, 267, 187, 318), elbow_s=(259, 161, 324, 203), elbow_n=(195, 216, 241, 283, True)),
    15: dict(straight_r=(0, 2, 66, 56), cap_ne=(396, 5, 457, 54), cap_se=(198, 55, 258, 111), tbone_nw=(264, 109, 330, 161), tbone_sw=(66, 109, 132, 161), x=(0, 109, 66, 161),
             single=(260, 208, 313, 249), elbow_w=(134, 214, 190, 270, True), elbow_n=(0, 161, 66, 208), elbow_s=(464, 132, 509, 200, True)),
    16: dict(straight_r=(330, 0, 396, 55), cap_ne=(64, 213, 125, 260), cap_se=(0, 208, 61, 256), tbone_nw=(132, 55, 198, 109), tbone_sw=(396, 161, 462, 214), x=(330, 161, 396, 214),
             single=(64, 314, 118, 352), elbow_w=(66, 260, 120, 314, True), elbow_n=(0, 323, 42, 389, True), elbow_s=(0, 256, 42, 321, True)),
}.items() for p, box in places.items()}
# Lettering that has no place in Astra, painted over: a box around it in the finished picture, the colour of the letters, how wide their rims are, the side their wall faces
WIPED = {
    '13_market_a': [((178, 78, 286, 182), 'yellow', 3, 'right')], '15_market_a': [((236, 76, 288, 142), 'yellow', 3, 'right')],
    '16_market_a': [((232, 100, 298, 166), 'yellow', 3, 'right')], '17_market_a': [((226, 102, 292, 166), 'yellow', 3, 'right')],
    '13_granary': [((138, 172, 178, 187), 'white', 2, 'round')], '14_wonder_sydney_olympic_stadium': [((356, 268, 394, 304), 'white', 2, 'right')],
    '12a_towncenter_front': [((658, 98, 686, 134), 'blue', 2, 'right')], '13a_towncenter_front': [((553, 124, 578, 202), 'dark red', 2, 'left')],
    '14a_towncenter_front': [((188, 46, 230, 90), 'deep blue', 1, 'right')], '15a_towncenter_front': [((645, 284, 692, 326), 'blue', 2, 'right')],
    '16a_towncenter_front': [((668, 272, 716, 324), 'blue', 2, 'right')], '17a_towncenter_front': [((608, 180, 684, 264), 'red', 3, 'right')],
    '13m_towncenter_front': [((498, 74, 556, 130), 'red', 4, 'left')], '14m_towncenter_front': [((488, 130, 544, 188), 'red', 4, 'left'), ((646, 106, 678, 194), 'red', 3, 'right')],
    '14_oil_well_a': [((114, 154, 156, 190), 'dull red', 2, 'left')], '15_oil_well_a': [((116, 172, 162, 218), 'red', 2, 'right')],
    '15m_towncenter_front': [((530, 138, 566, 216), 'red', 4, 'left')], '16m_towncenter_front': [((524, 70, 558, 142), 'red', 3, 'round')],
    'master_sallyride_texture_bg': [((58, 169, 102, 189), 'red', 2, 'round')],  # the name of an agency
}

# The same for letters that cover a whole plate in a picture of a window: the corners of the plate, and how wide its rim without letters is; 0 if they reach to the rim
PLATES = {
    'component_processor': (((56, 39), (113, 46), (131, 108), (67, 107)), 2),
    'munition_composite_lining': (((20, 26), (28, 23), (107, 15), (117, 15), (125, 20), (156, 58), (111, 64), (104, 51), (94, 40), (80, 37), (63, 38), (27, 43)), 0),
}

# What lies in the land around the town: scale, pictures. One that can be used several times has a picture for every use that is left
THINGS = {
    'amphora': (.75, ['Tileset01_GoodySmall01']), 'chest': (1, ['Tileset01_GoodySmall02']), 'ruins': (.55, ['Tileset01_GoodyHut01_Loot']), 'statue': (.9, ['Tileset01_GoodyHut02_Loot']),
    'seep': (.55, ['Tileset01_GoodyHut_Oil']), 'deposit': (.6, ['Tileset01_GoodyOre1', 'Tileset01_GoodyOre2', 'Tileset01_GoodyOre3']),
    'tree': (.8, ['Tileset01_TreeSm2', 'Tileset01_TreeSm1']), 'tree-2': (.8, ['Tileset01_TreeMed1', 'Tileset01_TreeMed2']), 'tree-3': (.8, ['Tileset01_TreeLarge1']),
    'rocks': (.95, ['Tileset01_RockSmall']), 'rocks-2': (.95, ['Tileset01_RockMed']), 'rocks-3': (.95, ['Tileset01_RockLarge']), 'camp': (.62, ['Merc_CampSm_1m_1']),
}
# What walks about: bundle, the first letters of its clips or pictures, clips. An animal falls the same way on every side
BEASTS = 'a5bf761f58abf796b2850577f185af41'
MOVERS = {
    **{'thing/' + id: (BEASTS, name, {'idle': stand, 'walk': 'walk', 'run': 'run', 'die': 'die'}) for id, name, stand in
       (('bunny', 'Rabbit', 'idle'), ('deer', 'Deer', 'graze'), ('fox', 'Fox', 'idle'), ('boar', 'Boar', 'idle'), ('bear', 'Bear', 'idle'), ('stag', 'Stag', 'idle'))},
    'scene/collector': ('f401ff94a1dfabfb7dc1187ea1ed5baa', '1m_Tollcollector', {'idle': 'idle'}),
    'scene/emissary': ('1ff69ec385710bd45aab1440a9dd23f2', 'Emissary_03', {'idle': 'idle', 'walk': 'walk'}),
}

# scale, pictures; asked for as scene/name with the number of the picture as level
SCENES = {
    'tree': (1, ['Tileset01_TreeLarge1', 'Tileset01_TreeMed1', 'Tileset01_TreeMed2', 'Tileset01_TreeSm2', 'Tileset01_TreeSm1', 'Tileset01_Tree01_Fruit']),
    'wood': (1, ['Tileset01_Background_Forest01', 'Tileset01_Background_Forest02', 'Tileset01_Background_Forest03', 'Tileset01_Background_ForestFill']),
    'rock': (1, ['Tileset01_RockLarge', 'Tileset01_RockMed', 'Tileset01_RockSmall']),
    'ruin': (1, ['Tileset01_GoodyHut01']),
    'grass': (1, ['Tileset01_Grass01', 'Tileset01_Grass02']),  # flat
    'glow': (1, ['road_glow']), 'toll': (.8, ['1m_Tollcollector_background']), 'drop': (.8, ['emissary_supplydrop_coldwar']),
    'alliancegateruin': (.5, ['Alliance_Gate_Destroyed']), 'embassyruin': (.45, ['Embassy_Destroyed']), 'museumruin': (.53, ['museum_destroyed']),
}
# What a building shows while it is not what it should be, as the research lists it. For buildings of one, two and three tiles, larger ones take the last: the
# picture, and for how many tiles it was drawn.
STATES = {
    'rubble': [('Scorch1x1_3m', 1), ('Scorch2x2_3m', 2), ('Scorch3x3_3m', 3)],  # destroyed
    'scaffold': [('Scaffold_3m_2x2_1', 2)] * 2 + [('Scaffold_3m_3x3_1', 3)],          # in front of what is built or improved
    'site': [('Construction_3m_2x2', 2)] * 2 + [('Construction_3m_3x3', 3)],          # where nothing stood before
    'site-supplies': [('Construction_Supplies', 3)],                                        # the same for halls: no scaffold, but what they are built of
    'site-wonder': [('Wonder_Construction_state_01', 5)],
}
SITES = dict.fromkeys(('barracks', 'factory', 'airstrip', 'mercenarycamp', 'parliament', 'castle', 'missilesilo'), 'supplies')

# A unit look is a list of levels. The pack drew nearly everybody anew for every age and counts the ages from 0, so the skin of an age carries the number
# before it; where its config names another one it stands here like that, slips of the pen included. Behind a slash: another set of pictures in the same bundle.
def skins(kind, first, last=17, style='m'): return [f'Units/{n}{style}_{kind}' for n in range(first, last + 1)]
def second(names): return [n + '/animation2' for n in names]
CITIZENS = {'1m': '5cd57bd4', '3m': 'b01ddcca', '3a': '22d31e77', '3k': '3388feda', '3n': '18e03cce', '5m': '4a66d69f', '5a': '60ef2e44', '5k': '95baeb2a', '5n': '758d0cf9',
            '8m': 'c477f2bb', '8a': '957e8bcc'}
def citizens(*clothes):
    """A man and a woman each, in the four sets of clothes of a town: for the ages 1 to 3, 4 to 6, 7 and 8, and from 9 on. ArtBook.Clothes knows these ages;
    the numbers here are only names of the pack. Their work clip stands where others strike."""
    return [f'{CITIZENS[c]}:{c}_Peasant_{who}' for c in clothes for who in ('E', 'F_')]

SOLDIERS, ARCHERS = skins('soldier', 1, 16) + skins('soldier', 16), skins('ranged', 1)
COMMANDOS = [f'Units/{n}m_commando' for n in (6, 8, 9, 10)] + ['Units/11m_commando_2', 'Units/10m_commando_2'] + skins('commando', 13)
UNITS = {
    'soldier': SOLDIERS, 'archer': ARCHERS, 'rangedcav': skins('rangedcav', 1, 1) + second(skins('cavalry', 3, 7)) + skins('rangedcav', 8),
    'cavalry': skins('cavalry', 3, 13) + ['Units/14m_calvary'] + skins('cavalry', 15), 'batteringram': skins('siege', 4),
    'supplywagon': skins('supplywagon', 5, 14) + skins('supplytruck', 15), 'rangedsiege': skins('rangedsiege', 4, 4) + skins('rangedsiege', 6), 'lightsiege': skins('mortar', 6),
    'machinegun': skins('machinegun', 7, 9) + second(skins('machinegun', 9, 9)) + skins('machinegun', 11, 12) + ['Units/13m_machinegunner', 'Units/14m_mahinegunner'] + skins('machinegunner', 15),
    'heavytank': skins('heavytank', 8, 9) + second(skins('heavytank', 9, 9)) + skins('heavytank', 11), 'bazooka': skins('bazooka', 9),
    'armoredcar': ['Units/9m_armoredcar_1'] + skins('armoredcar', 10),
    'mrl': skins('multiplerocketlauncher', 11, 12) + ['Units/13m_multipleRocketlauncher'] + skins('multiplerocketlauncher', 14),
    'fighter': ['Units/8m_plane', 'Units/8m_plane/animation3'] + skins('plane', 10), 'bomber': ['Units/merc_8_zeppelin', 'Units/merc_9_bomber'] + skins('bomber', 10),
    'attackheli': skins('helicopter', 10), 'drone': skins('offensivedrone', 15),
    'defender': ['Units/0m_soldier', 'Units/2m_soldier'] + skins('soldier', 3, 14, 'n') + SOLDIERS[14:], 'bunkerdefender': ARCHERS,
    'commando': COMMANDOS, 'apc': skins('apc', 10), 'assaultvehicle': skins('afv', 11), 'transport': skins('transportplane', 9), 'supportheli': skins('supporthelicopter', 10),
    'recon': ['Units/event_blackbird'] + skins('scoutplane', 14), 'paratrooper': second(skins('transportplane', 9, 9) * 2 + skins('transportplane', 11)), 'decoysoldier': SOLDIERS[6:],
    # one look for life: troops of the Stronghold and of coalitions, and generals
    'sepoy': ['c119dcb8'] * 11, 'greekfirethrower': ['f3afeb2e'] * 13, 'eaglewarrior': ['bc086608'] * 13, 'chariotarcher': ['6a776b4f'] * 13, 'mangonel': ['540a7a03'] * 13,
    'toa': ['678f3676'] * 13, 'ghigau': ['a6a66445'] * 13, 'urumi': ['7596b04a'] * 13, 'marine': ['9ddba010'] * 10, 't34': ['2dac9cef'] * 10, 'kagnew': ['191a6918'] * 13,
    'md500': ['fdb19ecf'] * 9,
    # whom laws, coalitions, artifacts and generals bring in
    'spartan': ['0ed5123a:event_Spartan'] * 14, 'swordsaint': ['ff976b88'] * 14, 'eventmarine': ['9ddba010'] * 14, 'minuteman': ['b61a8be3'] * 14, 'coalitioncannon': skins('rangedsiege', 7, 7) * 18,
    'hannibalelephant': ['ee3ecd44'] * 14, 'suntzutank': ['dc1c4b1e'], 'campdefender': ['5957b03f'],
    'joanofarc': ['8f7e9ff4'] * 13, 'alexander': ['de22703d'] * 13, 'cleopatra': ['ce918e4d'] * 13, 'hannibal': ['ee3ecd44'] * 12, 'nobunaga': ['559b820e'] * 12, 'napoleon': ['ad5dcf0e'] * 11,
    'churchill': ['cec8c304'] * 9, 'suntzu': ['1ece395a'] * 4, 'ironside': ['99c7a14f:G_Bjorn'] * 13, 'macarthur': ['096de37d'] * 10, 'zhukov': ['be57cbd0'] * 6, 'petraherrera': ['d07985f3'] * 5,
    'interceptor': ['3cbb307f'] * 6, 'specops': ['0cad5fe4'] * 4,
    # rendered from the pack's models by commanders.py
    'ripley': ['rendered/ripley'] * 13, 'eradicator': ['rendered/eradicator'],
    # mercenaries, one age each
    **{'m-' + id: [skin] for id, skin in dict(
        hittitewarrior='868e6144', nubianarcher='c0615eae', assyrianhorseraider='105eacbf', greekjavelineer='c16491d2', persianheavycavalry='b62bf736', hunwarrior='0cf0b0f5',
        steppehorseraider='b62bf736:Merc_4_RangedCav', warelephant='9478a62b', chinesehandcannon='354e41d7', templarknight='fdeb565b', ronin='f2b87dd6', condottieriraider='fdeb565b:Merc_6_RangedCav',
        mahout='e229cda5', tercio='140a9a4e', hessiancavalry='b8c37698', gurkha='219ae2fd', bedouinraider='189350b0', flammpanzer='5957b03f', legionnaire='eef670f4', jagdpanzer='31b431a8',
        freedomfighter='afa2fb82', brdm1='99269a51', tankdestroyer='7ac5fdb4', irishpeacekeeper='88741ab2', t62tank='ce975ed3', soldieroffortune='912684de', heavytankdestroyer='bb78dc94',
        ethiopianpeacekeeper='34f2ce4c', eet1osoriotank='d855cb7f', pmcsoldier='0073f1d7', drdopinaka='341f1d8d', type99tank='dc1c4b1e', unitednationspeacekeeper='f0f0c777', yatagantank='9eef1a95',
        pmcoperative='53fac5ea', mx7gagamba='ea75a7ab', type10heavytank='9128962e', **{'2k12kub': 'f10ebd4d'}).items()},
    'folk': citizens('1m', '3m', '5m', '8m'),
}
# How a nation looks: the style of its main buildings, the unit it has made its own, and the letters that unit's skins carry in the pack.
NATIONS = {
    'greece': ('m', 'cavalry', 'fg'), 'rome': ('m', 'soldier', 'r'), 'china': ('c', 'archer', 'c'), 'japan': ('a', 'soldier', 'j'),
    'england': ('ne', 'archer', 'e'), 'france': ('ne', 'cavalry', 'f'), 'germany': ('ne', 'soldier', 'd'), 'korea': ('k', 'archer', 'k'),
}
STYLED = {  # the same buildings in the five styles of the pack; a few carry other names in some of them
    'towncenter': {s: home(two, s, '10a_1_Front' if s in 'ack' else '10m_1_Front') for s, two in dict(a='2a', c='2a', k='2a', m='2me', ne='2ne').items()},
    'house': {s: [(f'House_3{s}_2',)] for s in ('a', 'c', 'k', 'm', 'ne')},
    'temple': {s: [(t,) for t in shrines(s)] for s in ('a', 'c', 'k', 'm', 'ne')}, 'vault': {s: vaults(s) for s in ('a', 'c', 'k', 'm', 'ne')},
    'market': {s: stalls(*names) for s, names in (*((s, ('2a_1', '3a_4', '3a_5', '3a_6', '3a_7', '5a_1', '5a_2')) for s in 'ack'),
               ('m', ('2me_1', '3m_4', '3m_5', '3m_6', '3m_7', '5m_1', '5m_2')), ('ne', ('2ne_1', '3ne_4', '3ne_5', '3ne_6', '3ne_7', '5ne_1', '5ne_2')))},
    'library': {s: [(t,) for t in names] for s, names in dict(
        a=['University_3a_1', 'University_3a_2', 'Library_5a_1', 'Library_5a_2'], c=['Library_3c_1', 'Library_3c_2', 'Library_5c_1', 'Library_5c_2'],
        k=['Library_3k_1', 'Library_3k_2', 'Library_5k_1', 'Library_5k_2'], m=['Library_3m_1', 'Library_3m_2', 'Library_5m_1', 'Library_5m_2'],
        ne=['University_3ne_1', 'University_3ne_2', 'Library_5ne_1', 'Library_5ne_2']).items()},
}
# asked for as building/towncenter@rome, unit/soldier@rome
for nation, (style, unit, letters) in NATIONS.items():
    for id, styles in STYLED.items():
        plain, own = BUILDINGS[id], styles[style]
        if id == 'library': own = [l['body'] for l in ages(14, [lv(None, *n) for n in (*own, *((t,) for t in BOOKS))], LATE_BOOKS)]
        BUILDINGS[f'{id}@{nation}'] = {**plain, 'levels': [*({**l, 'body': tuple(n)} for l, n in zip(plain['levels'], own)), *plain['levels'][len(own):]]}
    kind, common = {'soldier': 'soldier', 'archer': 'ranged', 'cavalry': 'cavalry'}[unit], UNITS[unit]
    own = second(skins(kind, 3, 7, 'f')) + skins(kind, 8, 14, 'g') if letters == 'fg' else skins(kind, 3, 14, letters)
    late = 4 if unit == 'soldier' else 3  # so many levels at the end look alike everywhere, and those before the nation is chosen
    UNITS[f'{unit}@{nation}'] = common[:-len(own) - late] + own + common[-late:]
# The two other old troops and the citizens wear what is worn in that part of the world; whoever is not named here looks like the Mediterranean, as everybody did before.
for part, riders, last, nations in ('a', second(skins('cavalry', 3, 7, 'n')), '8a', dict(china='a', japan='a', korea='k')), ('n', skins('cavalry', 3, 7, 'n'), '8m', dict(england='n', france='n', germany='n')):
    for nation, clothes in nations.items():
        for unit, common in ('soldier', SOLDIERS), ('archer', ARCHERS):
            UNITS.setdefault(f'{unit}@{nation}', common[:2] + skins('soldier' if unit == 'soldier' else 'ranged', 3, 14, part) + common[14:])
        UNITS.setdefault(f'cavalry@{nation}', riders + UNITS['cavalry'][5:])
        UNITS[f'folk@{nation}'] = citizens('1m', '3' + clothes, '5' + clothes, last)
CLIP_FRAMES = 8  # longer clips are thinned out evenly and keep their length in time
TALK = 46  # so many pictures of a talk are shown before it begins again

# Sheets of which the pack holds a copy twice as large, with the same pictures at the same places: what is on them is taken from there.
FINE = ('Action_Icons_HD', 'Alliance_Gifting_Atlas', 'Buff_Icons_Atlas', 'Card_Frames_Atlas', 'Commanders_Atlas_1', 'Council_Icons_Atlas', 'Event_Atlas',
        'Mystery_Box_Inventory_Atlas', 'Popup_ActionIcon_Atlas')  # in Museum_TypeIcons_Atlas two pictures have changed their names

# Everything else from extracted/ccc/ui-sprites, by the last part of the file name. Those files are stored upside down.
SIGNS = {
    'food': 'collectfood', 'gold': 'goldLow', 'oil': 'collectoil', 'crowns': 'crownLargeBlue', 'rubies': 'ruby', 'sapphires': 'ruby', 'supplies': 'upgrade_tools', 'warloot': 'War_Loot',
    'fragments': 'mysteriousfragment',
    'cider': 'fruit', 'diamonds': 'diamond', 'metal': 'metal', 'leather': 'leather', 'fur': 'fur', 'tea': 'tea', 'timber': 'timber', 'cheese': 'cheese', 'salt': 'salt',
    'scrolls': 'scrolls', 'silk': 'silk', 'porcelain': 'porcelain', 'marble': 'marble', 'goods': 'tradeShipment',
    'b-crop': 'Boost_Crop', 'b-commerce': 'Boost_Commerce', 'b-oil': 'boost_Oil', 'b-training': 'boost_training', 'b-construction': 'boost_titans_of_industry', 'b-weapon': 'boost_attack',
    'w-gladiator': 'spell_gladiator', 'w-terracotta': 'tcFlag', 'w-blitzkrieg': 'spell_blitzkrieg', 'w-satellites': 'scan_icon',
    'b-armor': 'boost_troop_hitpoints', 'b-medic': 'Boost_Medic', 'p-short': 'peace01', 'p-long': 'peace02', 'p-week': 'peace03', 'event-pass': 'crown_pass_action',
    'b-gathering': 'boost_hunting_gathering', 'b-defender': 'boost_defenders', 'b-tactics': 'boost_tactics', 'b-trap': 'boost_trap', 'b-tower': 'boost_defense',
    'b-animal': 'boost_basket', 'b-loot': 'boost_raiding', 'b-storage': 'boost_storage', 'b-airdefense': 'boost_Air_Defense', 'b-air': 'boost_Air_Superiority', 'b-fortification': 'boost_helath_building',
    # bronze up to half an hour, silver up to half a day, gold for whole days
    **{f's-{what}-{minutes}': f'{name}_{metal}' for what, name in (('any', 'speedups'), ('building', 'speedup_building'), ('study', 'speedup_research'))
       for metal, all in dict(bronze=(5, 30), silver=(60, 360, 720), gold=(1440, 2880, 7200)).items() for minutes in all},
    **{f'b-{id}{n}': name for id, name in dict(crop='Boost_Crop', commerce='Boost_Commerce', medic='Boost_Medic').items() for n in ('-2', '-3')},
    **{f'b-wall{n}': 'Boost_Wall' for n in ('', '-2', '-3')}, **{f'b-retrain-{hours}': 'Boost_Retrain' for hours in (1, 8, 24)},
    'r-premium': 'Council_Inventory', 'r-legendary': 'Council_Inventory',
    'glory-c': 'factory_chest_inventory', 'glory-b': 'factory_white_inventory', 'glory-a': 'factory_yellow_inventory', 'glory-s': 'chest_expeditions', 'glory-everything': 'premium01_inventory',
    'glory-directive': 'drone_command', 'glory-directive-2': 'drone_command', 'glory-directive-3': 'drone_command', 'age-2': 'gen01_inventory',
    'u-wall': 'upgrademanual_wall', 'u-general': 'upgrademanual_general',
    'rotate': 'rotate', 'hunt': 'hunt', 'toll': 'collectcoin', 'hurry': 'CooldownFinish', 'finish': 'finishtraining', 'retrain': 'retrain_troops', 'speeds': 'archive_action', 'store': 'storage_action_icon',
    'ship': 'gift_shipment', 'visit': 'embassy_action', 'medal': 'buff_achievementStar', 'question': 'info', 'crownpile': 'crownPackage01',
    'achievement': 'AchievementMedal', 'achievement-star': 'AchievementStarLarge', 'ribbon': 'img_discountRibbon', 'presents': 'giftpile_portrait',
    # chests: for a war, for every new age from the third on, and what an Emissary brings to a new town
    'supplydrop': 'open_mysterybox_tier2', 'present': 'event_gift_HUD', 'war-cadet': 'cadets_inventory', 'war-combatant': 'combatants_inventory', 'war-conqueror': 'conquerors_inventory',
    **{f'age-{n}': name + '_inventory' for n, name in enumerate(('gen01', 'gen02', 'gen03', 'med01', 'eur01', 'eur01', 'industrial', 'asia01', 'gen04', 'coldwar', *['gen04'] * 3, *['premium01'] * 3), 3)},
    **{f'envoy-{n}': f'alliance_gift_{size}' for n, size in enumerate(('small', 'small', 'medium', 'medium', 'large', 'large', 'colossal'), 1)},
    'a-aztecs': 'coalition_aztec', 'a-mongols': 'coalition_mongolia', 'a-cherokee': 'coalition_cherokee', 'a-americans': 'coalition_america', 'a-ethiopians': 'coalition_ethiopia_commanders',
    'a-egyptians': 'coalition_egypt', 'a-maori': 'coalition_maori', 'a-indians': 'coalition_india', 'a-russians': 'coalition_russia', 'a-filipinos': 'coalition_philippines_commanders',
    # the war tactics
    'firstaid': 'spell_heal', 'barrage': 'spell_barrage_2', 'assaultrally': 'radialrally', 'demolition': 'spell_demolition', 'sabotage': 'spell_sabotage',
    'betrayal': 'spell_betrayal', 'decoy': 'spell_decoy', 'protect': 'spell_invulnerability', 'missile': 'button_missilesilo_zero',
    'art-suntzu-1': 'noun_artofwar', 'art-suntzu-2': 'noun_artofwar2',
    'star': 'buff_achievementStar', 'xp': 'buff_achievementStar', 'star-off': 'HUD_Atlas_HD/achievementStarSlot', 'star-slot': 'FONT_Atlas_HD/VictorySlot', 'laurel': 'buff_VictoryStar', 'shield': 'spell_invulnerability', 'raid': 'sword', 'scroll': 'envelope',
    'flag': 'explore', 'heal': 'spell_heal', 'storm': 'spell_barrage_2', 'rally': 'HUD_Atlas_HD/rally', 'time': 'Time_194', 'lock': 'lock',
    'strike': 'BattleIcon', 'strike-chest': 'Strike_MysteryBox_Inventory', 'chest': 'chest', 'check': 'checkmark', 'glory': 'glory_icon',
    # what each star of a battle was won with, and the chest that shows what there is to take
    **{'medal-' + id: 'FONT_Atlas_HD/Victory' + name for id, name in {'1': 'DamageCopper', '2': 'DamageSilver', '3': 'DamageGold', 'quick': 'Timer', 'core': 'Civic'}.items()},
    'loot': 'Detachments_Atlas/LootChestClosed', 'loot-open': 'Detachments_Atlas/LootChestOpen',
    # the eight divisions of the Tournament of Glory and the eighteen leagues, both counted from 1
    **{f'glory-{n}': f'GloryTier_BadgeTier{n}' for n in range(1, 9)},
    **{f'league-{i * 3 + n}': f'League_{family}_{"I" * (4 - n)}' for i, family in enumerate(('Copper', 'Silver', 'Gold', 'Kingdom', 'Empire', 'Dynasty')) for n in (1, 2, 3)},
    # the round buttons, and what stands beside numbers; a name with a sheet before it is on that sheet, and not among the single pictures
    'build': 'BuildIcon', 'gears': 'gears', 'cancel': 'cancel', 'raze': 'remove', 'plan': 'editor', 'book': 'book', 'diploma': 'diploma', 'helmet': 'helmet', 'bust': 'bust', 'tactics': 'tactics',
    'stronghold': 'stronghold', 'anchor': 'anchor', 'anvil': 'anvil', 'vault': 'vault', 'gather': 'gather', 'clear': 'clear', 'mine': 'mine', 'explore': 'explore', 'peace': 'peace', 'allies': 'allies',
    'swap': 'swapwonder', 'road': 'Road', 'timer': 'timer', 'wrench': 'wrench', 'mercflag': 'mercFlag', 'next': 'selectMore',
    'folk': 'HUD_Atlas_HD/worker_icon', 'citizen': 'HUD_Atlas_HD/emo_worker_56', 'clock': 'HUD_Atlas_HD/emo_time_56', 'trophy': 'HUD_Atlas_HD/leaders', 'quests': 'Quest_Icon',
    **{'fact-' + id: 'HUD_Atlas_HD/stat_' + name for id, name in dict(
        health='HitPoints_Heart', damage='Damage_Swords', range='Range', room='Capacity', army='Unit_Capacity', time='Time', healing='Healing', shield='Damage_Reduction',
        guests='Donated_Troop_Limit', guard='Defender_Per_Wave', target='Favorite_Target', speed='Fast_Train', vault='Vault_Capacity', gift='gift').items()},
    'event': 'rewardpoints', 'season': 'seasons_icon', 'voyage': 'noun_expedition', 'law': 'noun_lawgiver', 'help': 'noun_allies', 'bag': 'noun_htg', 'list': 'list_icon', 'army': 'noun_donatedtroops',
    # the Museum: what its work takes, and the seven types of artifacts (in the pack a ring is named after weapons and a sword after jewelry)
    'researchers': 'upgrade_researcher', 'benefactors': 'upgrade_benefactor', 'blueprints': 'upgrade_blueprints', 'artifact': 'museum_action_icon', 'museum': 'museum_inventory_icon',
    'type-weapon': 'mus_jewelry', 'type-armor': 'mus_armor', 'type-jewelry': 'mus_weapon', 'type-pottery': 'mus_ceramic', 'type-equipment': 'mus_equipment',
    'type-legendary': 'mus_legendary', 'type-mythical': 'mus_mythical', 'type-hermitage': 'mus_hermitage',
    # the Manufactory: what it makes, and what that becomes
    'm-camouflage': 'munition_adaptive_camouflage', 'm-hte': 'munition_ht_rounds', 'm-kit': 'munition_forward_field_kit', 'm-relay': 'munition_communications_relay',
    'm-lining': 'munition_composite_lining', 'm-explosive': 'munition_explosive_rounds', 'm-seats': 'munition_ejection_seats', 'm-optics': 'munition_lre_optics',
    'm-plating': 'munition_reinforced_plating', 'm-radio': 'munition_rapid_deployment_radio', 'm-braced': 'munition_braced_platings', 'm-rangefinder': 'munition_hav_rangefinder',
    'm-bdar': 'munition_bdar_tools', 'm-transmitter': 'munition_obstruction_transmitters', 'm-jammer': 'munition_drfm_jammer', 'm-alert': 'munition_emergency_alert_system',
    'iron': 'material_iron', 'carbon': 'material_carbon', 'titanium': 'material_titanium', 'platinum': 'material_platinum', 'thermicbrass': 'material_thermic_brass', 'plastic': 'material_plastic',
    'glass': 'material_glass', 'polycarbonate': 'material_polycarbonate', 'fibermesh': 'material_fiber_mesh', 'siliconite': 'material_silicon', 'biofoil': 'material_biofoil',
    'stainlesssteel': 'component_stainless_steel', 'titaniumalloy': 'component_titanium_alloy', 'capacitor': 'component_capacitor', 'module': 'component_module',
    'advancedwiring': 'component_advanced_wiring', 'stabilizer': 'component_stabilizer', 'modularsupport': 'component_modular_support', 'thermoplastic': 'component_polyplastic',
    'superconductor': 'component_informatics_array', 'processor': 'component_processor', 'electrolessplating': 'component_electroless_plating', 'bioplastic': 'component_bioplastic',
    # what a councilor can take care of; the packs in which the pack's councilors come show its title and are not used
    **{'duty-' + d: 'Keyword_' + d.capitalize() for d in ('royalty', 'warrior', 'revolutionary', 'scholar', 'diplomat', 'leader', 'samurai', 'admiral')},
    'councilor': 'Council_Inventory', 'committee': 'Council_Committee',
    # the drone and what it does, detachments, commanders and hired troops
    **{'d-' + id: 'directive_' + name for id, name in dict(
        amplification='amplification', inspiration='inspiration', agility='agility', demoralize='demoralize', allterrain='allterrain_navigation',
        mobilecover='mobile_cover', cripple='cripple', eagleeye='eagle_eye', valor='valor', propaganda='propaganda',
        armorpiercing='armor_piercing', mk2explosives='mkii_explosives', counterintelligence='counter_intelligence', surveillance='surveillance',
        interference='disruption_matrix', barbedwire='zappy_walls', mobilize='hasten', foundations='reinforced_foundation', irsmoke='ir_smoke', duress='duress').items()},
    'drone': 'noun_drone', 'squads': 'Detachments_Atlas/Button_Detachments', 'loadout': 'Detachments_Atlas/Detachment_SaveIcon',
    # the shields of the three detachments, and the same ones with wings
    **{f'detachment-{n}': f'Detachments_Atlas/detachment_{a}' for n, a in enumerate('abc', 1)}, **{f'crest-{n}': f'Detachments_Atlas/detachment_{a}2' for n, a in enumerate('abc', 1)},
    'commander': 'commander_badge', 'mercenary': 'noun_mercenary',
    # the laws, each with the picture of what it changes
    **{'l-' + id: 'noun_' + name for id, name in dict(
        economic='finance_econ', army='finance_troops', defense='finance_defense', city='finance_tc', fortifications='wall', cannon='rangedsiege',
        gate='htg', experienced='veterantroops', contributions='contributionpoint', costs='lawgiver', forces='donatedtroops',
        foodschool='education_food', goldschool='education_gold', oilschool='education_oil', timetables='education_time',
        spending='farm', caravans='caravan', crops='mill', banks='vault', drilling='oil', wells='refinery',
        helpbuilding='speedups_building', helplibrary='speedups_library', helpuniversity='speedups_university',
        profits='warprofits', rubies='rubyexcavations', costing='coalition_costing', command='commandfoundations', coalitions='coalition_training', veterans='troops',
        barracks='militaryfunding_barracks', tactics='militaryfunding_tactics', generals='militaryfunding_generals', funding='militaryfunding_coalitions',
        airstrip='militaryfunding_airstrip', factory='militaryfunding_factory', guards='protect',
        traps='trapefficiency', distraction='defensivedistraction', castle='fortifiedcastle', reinforcements='ralliedreinforcement', guidance='generalguidance',
        overwhelming='overwhelmingfire', structures='supportedstructures',
        artifacts='artifact', council='councilcohesion', munitions='mightymunitions',
        leadership='generals', advanced='tactics', hitters='weaponblessing', support='firstaid', reaction='rally').items()},
}
# Signs that show the house itself: what the pack calls a picture of them is a cut through a sheet with bits of others on it.
HOUSES = {'lotus': 'lotustemple', 'lotuspeace': 'lotustemple'}

# Portraits of the councilors, by their ids in the game data; a name in the pack that is not the id itself stands behind the colon.
PORTRAITS = {'c-' + p.partition(':')[0]: (p.partition(':')[2] or p) + '_portrait' for p in (
    'hatshepsut hammurabi babbage leonidas lovelace wake chingshih boudica:boudicca musashi churchill nobel earhart galilei:galileo eleanor yisunsin bruce:robert '
    'kongqiu:confucius itzcoatl cleopatra hungdao redcloud washington guanyu alexander pericles erik joan shakazulu hannibal nightingale seondeok njinga charlotteray '
    'alcibiades lubu zenobia morse curie bolivar newalkar nobunaga vicario charlemagne caesar gutenberg gozen liliuokalani lionheart tecumseh shakespeare steele cyrus musa huang').split()}
LATER = {'c-huang'}  # these pictures are not in the pack, see later() in import_art.py

# The Library: the emblem of each technology, by its id in the game data; a name in the pack that is not the id itself stands behind the colon.
TECHNOLOGIES = {p.partition(':')[0]: 'lib_' + (p.partition(':')[2] or p) for p in (
    'pottery roadways exploration croprotation:cropRotation commerce zeal:devotion hounds banking drilling savings internationalism heritage shipping spoilsofwar computing '
    'warreparations industrialplastics:plastics economicstimulus:economicboom microprocessor paleontology:archaeology economicprosperity:economic_prosperity '
    'ordersofcouncil:orders_of_council dividendreturns:dividend_returns exaltedbenefactions:exalted_benefactions compartmentalizedproduction:compartmentalized_production '
    'rawmaterials construction freecompanies:freeCompanies castiron chivalry ballistics battletactics:battleTactics banners standingarmy:standingArmy leadership heavyweaponry '
    'aviation command warfare highexplosives:highExplosives eliteparatroopers:paratrooper mobileforces rotorcraft advancedballistics:advancedrocketartillery offensiveballistics '
    'reconnaissanceaircraft:reconnaissance_aircraft assaultbattalion:assault_battalion commandingoffense:commanding_attack fullyloadedoffense:fully_loaded_offense '
    'assaultforceoptimization:assault_force_optimization modulewarfare:leadership2 reinforcements watchtowers machinery ramparts fortification partisans engineering '
    'citadels:Citadels nationalism negotiations airdefense resistance:bulwark deception radar monuments sentries rocketry antiaircraft:airdefense2 palisades '
    'tacticaldefenses:tactical_defenses aerialinterception:aerial_interception counteroffensive:counter_offensive commandingdefense:commanding_defense '
    'fullyloadeddefense:fully_loaded_defense polycarbonatebattlements:battlements parliamentaryproceedings coalitionforces:coalitions defenseplanning trenches strategicreserves '
    'guidedmissiles armoreddivision payloads advancedreconstruction:advanced-reconstruction renovations archives excavation curation restorationefficiency:restoration_efficiency '
    'endowments privatecollections:private-collection towerdefenses:towerdefense mortars bulwark:bulwark2 sallyforth protector safeguard disruption stronghold battlestations fortify '
    'earlypreparation blackout capaciouscaravans:capacious_caravans foodstores:food_stores barricades lightweighttraps:lightweight_traps advanceddrilling:advanced_drilling '
    'constructioneffort:construction_effort intellectualintegrity:intellectual_integrity directdonation:donation basiceconomics leagueofnations:league_of_nations '
    'archaeology:artifact stateofdefense').split()}
# What stands for each field of the Library.
FIELDS = {p.partition(':')[0]: 'lib_' + (p.partition(':')[2] or p) for p in (
    'economy:commerce army:warfare defense:ramparts leagueofnations:league_of_nations archaeology:artifact stateofdefense basiceconomics').split()}
# The University: the portrait of each master.
MASTERS = {p.partition(':')[0]: 'master_' + (p.partition(':')[2] or p) + '_texture_bg' for p in (
    'leonardo:davinci catherine sejong:kingsejong saladin suleiman moctezuma mansamusa:musakeita hiawatha amelia selassie hannibal sallyride tubman wuzetian:wu suntzu '
    'tesla:nikolatesla olds strikebarracks:barracks striketowers:towers strikefactory:factory strikedefenders:garrison strikeairstrip:airstrip').split()}
# What each skill of a master shows: its place in the tree, the thing and the badge.
SKILLS = {
    'leonardo': 'a1 catapult attack, c1 catapult coin, e1 catapult health, b3 marble chance, d3 university health, b5 rangedsiege attack, d5 rangedsiege health, c7 sabotage duration, '
        'b9 tank attack, d9 tank health, c11 polymath duration',
    'catherine': 'b1 soldier attack, d1 soldier health, a3 garrison attack, c3 garrison health, e3 garrison health, b5 garrison coin, d5 economy coin, c7 economy health, b9 generals '
        'duration, d9 research coin, c11 revolution coin',
    'sejong': 'a1 tower attack, c1 tower coin, e1 tower health, b3 archer attack, d3 archer health, c5 protect duration, a7 castle health, c7 porcelain chance, e7 economy health, '
        'c9 research coin, c11 hallofworthies coin',
    'saladin': 'b1 tower attack, d1 fortification health, b3 stable attack, d3 stable health, b5 stable coin, d5 stable health, a7 cavalry attack, c7 wall health, e7 cavalry health, '
        'c9 research coin, c11 htg duration',
    'suleiman': 'b1 mortar attack, d1 mortar health, c3 demolition attack, b5 weaponblessing attack, d5 economy health, a7 tower attack, c7 tower coin, e7 tower health, b9 scrolls '
        'chance, d9 generals coin, c11 lawgiver duration',
    'moctezuma': 'b1 hunting duration, d1 gathering duration, b3 hunting bonus, d3 gathering bonus, a5 farm bonus, c5 forestclearing duration, e5 caravan bonus, b7 oil bonus, d7 vault '
        'bonus, c9 coalition bonus, c11 triplealliance bonus',
    'mansamusa': 'b1 rangedcav attack, d1 university coin, c3 victorygold coin, a5 caravan coin, c5 university duration, e5 market coin, b7 university coin, d7 supplywagon health, b9 '
        'road coin, d9 university duration, c11 pwg coin',
    'hiawatha': 'b1 lootblessing bonus, d1 university duration, c3 wall coin, a5 farm coin, c5 university duration, e5 mill coin, b7 university coin, d7 lootblessing bonus, b9 wall '
        'coin, d9 university coin, c11 fivenations coin',
    'amelia': 'a1 oil bonus, c1 airtrap attack, e1 fighter attack, c3 aircraft coin, a5 airdefense attack, c5 bomber attack, e5 airdefense health, b7 paratrooper attack, d7 '
        'paratrooper health, b9 fighter health, d9 bomber health, c11 ninetynines bonus',
    'selassie': 'b0 decoy health, d0 supplywagon health, a2 redoubt attack, c2 redoubt coin, e2 redoubt health, b4 bazooka attack, d4 bazooka health, b6 heavytank attack, d6 '
        'heavytank health, b8 coalition attack, d8 coalition health, c10 lion bonus',
    'hannibal': 'b0 mercenary attack, d0 mysteriousfragment bonus, a2 tactics coin, c2 tactics coin, e2 tactics duration, b4 castle coin, d4 waracademy coin, c6 generals duration, b8 '
        'generals coin, d8 mercenary health, c10 generals health, c12 hannibal_capstone bonus',
    'sallyride': 'b0 machinegunner attack, d0 oil bonus, c2 factory health, b4 commando health, d4 donatedtroops bonus, c6 heavytank attack, b8 armored_car attack, d8 assaultrally '
        'attack, b10 apc health, d10 helicopter health, c12 missilecommand bonus',
    'tubman': 'b0 trap duration, d0 trap coin, a2 economy health, c2 road coin, e2 spy bonus, a4 sniper attack, c4 sniper health, e4 spy bonus, a6 expedition duration, c6 artifact '
        'bonus, e6 spy bonus, c8 decoy health, c10 harriet_tubman_capstone bonus',
    'wuzetian': 'b0 wonder health, d0 artifact duration, c2 tea chance, a4 forestdefenders bonus, c4 forestclearing coin, e4 forestclearing coin, c6 mercenary bonus, b8 apc coin, d8 '
        'apc attack, b10 apc duration, d10 apc bonus, c12 greatexpansion bonus',
    'suntzu': 'b0 multiplerocketlauncher attack, d0 multiplerocketlauncher health, c2 troops bonus, b4 reconplane attack, d4 reconplane health, c6 artofwar bonus, a8 suntzu attack, '
        'c8 suntzu health, e8 suntzu attack, c10 tactics bonus, c12 artofwar2 bonus',
    'tesla': 'b0 directiveresearch coin, d0 directiveresearch duration, c2 drone dronemovement, a4 attackhelicopter attack, c4 attackhelicopter health, e4 apc duration, c6 '
        'gciradar building, b8 reconplane duration, d8 generals attackspeed, b10 reroute duration, d10 dronecommand health, c12 chargedgift bonus',
    'olds': 'a0 tactical_heli bonus, c0 tactical_heli health, e0 tactical_heli radius, c2 component_cost coin, b4 catapult2 attack, d4 reinforced_plating health, a6 food_road '
        'food, c6 caravan2 bonus, e6 oil_road oil, b8 troops attack, d8 troops health, c10 robot_arm bonus',
    'strikebarracks': 'b0 heavyinfantry attack, d0 heavyinfantry health, a2 rangedrifleman attack, c2 heavyinfantry bonus, e2 rangedrifleman health, a4 motorcyclerider attack, c4 '
        'rangedrifleman bonus, e4 motorcyclerider health, a6 heavycalvary attack, c6 motorcyclerider bonus, e6 heavycalvary health, a8 wallminer attack, c8 heavycalvary '
        'bonus, e8 wallminer health, a10 rangedsiege attack, c10 wallminer bonus, e10 rangedsiege health, a12 supplywagon attack, c12 rangedsiege bonus, e12 supplywagon '
        'health, a14 mortar attack, c14 supplywagon bonus, e14 mortar health, a16 attackhelicopter attack, c16 mortar bonus, e16 attackhelicopter health, a18 assaultvehicle '
        'attack, c18 attackhelicopter bonus, e18 assaultvehicle health, c20 assaultvehicle bonus, c22 troops attack',
    'striketowers': 'b0 tower attack, d0 tower health, a2 catapult2 attack, c2 tower bonus, e2 catapult2 health, a4 ballista attack, c4 catapult2 bonus, e4 ballista health, a6 redoubt '
        'attack, c6 ballista bonus, e6 redoubt health, a8 sniper attack, c8 redoubt bonus, e8 sniper health, a10 airdefense attack, c10 sniper bonus, e10 airdefense health, '
        'a12 missilesilo2 attack, c12 airdefense bonus, e12 missilesilo2 health, c14 missilesilo2 bonus, c16 tower bonus',
    'strikefactory': 'b0 machinegunner attack, d0 machinegunner health, a2 commando attack, c2 machinegunner bonus, e2 commando health, a4 heavytank attack, c4 commando bonus, e4 '
        'heavytank health, a6 bazooka attack, c6 heavytank bonus, e6 bazooka health, a8 armored_car attack, c8 bazooka bonus, e8 armored_car health, a10 apc attack, c10 '
        'armored_car bonus, e10 apc health, a12 tactical_heli attack, c12 apc bonus, e12 tactical_heli health, a14 multiplerocketlauncher attack, c14 tactical_heli bonus, e14 '
        'multiplerocketlauncher health, c16 multiplerocketlauncher bonus, c18 troops attack',
    'strikedefenders': 'b0 heavyinfantry attack, d0 heavyinfantry health, b2 garrison health, d2 garrison bonus, b4 heavycalvary attack, d4 heavycalvary health, b6 stable health, d6 stable '
        'bonus, b8 heavytank attack, d8 heavytank health, b10 bunker health, d10 bunker bonus, b12 bazooka attack, d12 bazooka health, b14 rocketarsenal health, d14 '
        'rocketarsenal bonus, c16 htg bonus',
    'strikeairstrip': 'b0 fighter attack, d0 fighter health, a2 bomber attack, c2 fighter bonus, e2 bomber health, a4 paratrooper attack, c4 bomber bonus, e4 paratrooper health, b6 '
        'transport health, d6 transport bonus, b8 reconplane attack, d8 reconplane health, c10 reconplane bonus, c12 aircraft attack',
}

GROUND = '33b60f0a28d969f0278953ade833d125_8214274484161109347_terrain_grass.png'

# ------------------------------------------------------------------ what a fight looks and sounds like. Who fights with what follows the pack's config

# What flies and bursts: how wide it is on the ground, in tiles, and its picture. Several pictures are levels. grid: so many lie side by side and one
# below the other in the picture, and are shown in turn. light: it shines on black, so its brightness is its opacity.
def fx(width, *names, grid=(1, 1), light=False): return dict(width=width, names=names, grid=grid, light=light)
EFFECTS = {
    'stone': fx(.4, 'FX_Ammo_Slinger01'), 'arrow-1': fx(.6, 'FX_Ammo_Archer01'), 'arrow-2': fx(.6, 'FX_Ammo_Archer02'), 'arrow-3': fx(.62, 'FX_Ammo_Archer03'),
    'arrow-4': fx(.62, 'FX_Ammo_Archer04'), 'spear': fx(.9, 'FX_Ammo_Spear'), 'axe': fx(.45, 'tomahawk_flip', grid=(2, 2)), 'dart': fx(1.1, 'FX_Ammo_Ballista'),
    'bullet': fx(.42, 'FX_Ammo_Bullet_01'), 'ball': fx(.6, 'FX_ammo_cannon'), 'shell': fx(.6, 'FX_Ammo_Shell01'), 'rock': fx(.5, 'ammo_catapult_flip', grid=(3, 3)),
    'boulder': fx(.5, 'ammo_trebuchet_flip', grid=(3, 3)), 'rocket': fx(1.1, 'FX_Ammo_MRL_Missile'), 'missile': fx(1.1, 'FX_Ammo_Homing_Missile'), 'bomb': fx(.8, 'Ammo_Bomber_01'),
    'dynamite': fx(.6, 'FX_dynamite'), 'kit': fx(.4, 'supplykit_flip', grid=(4, 4)),
    # out of the silo and down again: the look of the rocket goes with the ages. The first picture shows two, without its fire and with it
    'rising': fx(1.6, *('FX_missile_silo_missile_' + n for n in ('01', 'lvl3_01', 'lvl4_01', *['lvl5_01'] * 3, 'lvl6_01', *['lvl7_01'] * 2)), grid=(2, 1)),
    'falling': fx(2.2, *('FX_missile_silo_missile_' + n for n in ('02', 'Lvl3_02', 'lvl4_02', *['lvl5_02'] * 3, 'lvl6_02', *['lvl7_02'] * 2))),
    'smoke': fx(1, 'smoke'), 'puff': fx(1, 'smoke_02'), 'flame': fx(1, 'flame'), 'fire': fx(1, 'smoke_fire'), 'blast': fx(1, 'explosion'), 'spark': fx(1, 'spark'), 'sparkle': fx(.8, 'sparkle'),
    'scorch': fx(1, 'groundsplat_scorch'), 'shrapnel': fx(.5, 'FX_shrapnel', light=True), 'cross': fx(.5, 'FX_cross', light=True),
    'chip': fx(.3, 'stone_flip', grid=(4, 4)), 'splinter': fx(.3, 'wood_flip', grid=(4, 4)), 'scrap': fx(.4, 'vehicle_scrap_flip', grid=(2, 2)), 'leaf': fx(.25, 'FX_treeleaves'),
    'coin': fx(.32, 'coin_flip', grid=(4, 4)), 'meat': fx(.36, 'meat_flip', grid=(4, 4)), 'drop': fx(.32, 'oil_fx', grid=(2, 2)), 'fruit': fx(.3, 'fruit_flip', grid=(4, 4)),
    'ruby': fx(.32, 'Ruby_Flip', grid=(4, 4)), 'crown': fx(.36, 'crown_flip', grid=(4, 4)), 'glow': fx(1, 'FX_Glow02'), 'star': fx(1, 'FX_Starburst01'), 'confetti': fx(.16, 'FX_Confetti01'),
}
FX_POINTS = 1.15  # an effect is kept so much finer than the world: it is small and is seen in motion only

# A weapon: the sound of its stroke or shot, what flies, and how. high: in an arc, falls: from above, lies: it is laid down and waits; fires: flame and smoke
# where it leaves; smokes: it trails smoke; bursts: it blows up where it hits; mends: it does good; many: so many leave one after the other.
def w(strike, shot='', *how, **many): return dict(strike=strike, shot=shot and 'fx/' + shot, **{h: True for h in how}, **many)
WEAPONS = {
    'sword': w('sword'), 'tusks': w('tusks'), 'ram': w('ram'), 'sling': w('sling', 'stone', 'high'), 'bow-1': w('bow', 'arrow-1', 'high'), 'bow-2': w('bow', 'arrow-2', 'high'),
    'bow-3': w('bow', 'arrow-3', 'high'), 'crossbow': w('crossbow', 'arrow-4'), 'spear': w('spear', 'spear', 'high'), 'axe': w('spear', 'axe', 'high'),
    'musket': w('musket', 'bullet', 'fires'), 'rifle': w('rifle', 'bullet', 'fires'), 'gun': w('gun', 'bullet', 'fires'), 'carbine': w('carbine', 'bullet', 'fires'),
    'gatling': w('gatling', 'bullet', 'fires', many=3), 'sniper': w('gun', 'bullet', 'fires', 'smokes'), 'ballista': w('ballista', 'dart'), 'cannon': w('cannon', 'ball', 'fires', 'smokes'),
    'lightgun': w('lightgun', 'ball', 'fires'), 'tankgun': w('tankgun', 'ball', 'fires', 'bursts'), 'mortar': w('tankgun', 'shell', 'high', 'fires', 'smokes', 'bursts'),
    'bazooka': w('tankgun', 'shell', 'fires', 'smokes', 'bursts'), 'rockets': w('ballista', 'rocket', 'high', 'fires', 'smokes', 'bursts', many=3), 'bombs': w('bomb', 'bomb', 'falls', 'bursts'),
    'missiles': w('plane', 'missile', 'smokes', 'bursts'), 'plane': w('plane', 'bullet', 'fires', many=3), 'flames': w('flames', 'flame'), 'charge': w('charge', 'dynamite', 'lies', 'bursts'),
    'supplies': w('supplies', 'kit', 'high', 'mends'), 'scan': w('scan'), 'catapult': w('catapult', 'rock', 'high', 'smokes'), 'mangonel': w('catapult', 'boulder', 'high', 'smokes'),
    'bombard': w('cannon', 'ball', 'high', 'fires', 'smokes'), 'howitzer': w('cannon', 'shell', 'high', 'fires', 'smokes', 'bursts'), 'silo': w('launch', 'falling', 'falls', 'bursts'),
    'alexander': w('alexander'), 'cleopatra': w('cleopatra', 'sparkle', 'mends'), 'nobunaga': w('nobunaga', 'arrow-3', 'high'), 'napoleon': w('napoleon'), 'ripley': w('ripley', 'bullet', 'fires'),
    'eradicator': w('eradicator', 'flame'),
    # traps: the sound with which they go off
    'spikes': w('trap-spikes'), 'caltrops': w('trap-caltrops'), 'sam': w('trap-air', 'missile', 'smokes', 'bursts'), 'mine': w('trap-claymore', '', 'bursts'),
    'flare': w('trap-flare'), 'radar': w('trap-radar'), 'lure': w('trap-decoy'),
}

# Everybody who fights: the weapon, the sound with which it comes, and what it is made of, which tells how it sounds when it is hit and when it falls.
# name*3: for three levels; the last one stays.
FIGHTERS = {
    'soldier': ('sword*7 gun', 'sword', 'man*4 mail'), 'archer': ('sling bow-1 bow-2 bow-3 crossbow musket*2 rifle', 'archer*4 crossbow musket', 'man*4 mail'),
    'rangedcav': ('bow-1 bow-2 bow-3*2 musket*2 carbine', 'rider*4 musket*2 motor', 'rider*6 machine'), 'cavalry': ('sword*5 lightgun', 'rider*5 tank', 'rider*5 machine'),
    'batteringram': ('ram', 'ram', 'man'), 'supplywagon': ('supplies', 'wagon', 'wood*4 machine'), 'rangedsiege': ('ballista cannon', 'siege', 'wood*3 machine'),
    'lightsiege': ('mortar', 'heavy', 'machine'), 'machinegun': ('gatling', 'archer', 'mail'), 'heavytank': ('tankgun', 'heavy', 'machine'), 'bazooka': ('bazooka', 'archer', 'mail'),
    'armoredcar': ('tankgun', 'heavy', 'machine'), 'mrl': ('rockets', 'siege', 'machine'), 'commando': ('charge', 'sword', 'mail'), 'apc': ('gatling', 'tank', 'machine'),
    'assaultvehicle': ('tankgun', 'heavy', 'machine'), 'fighter': ('plane', 'plane', 'plane'), 'bomber': ('bombs', 'zeppelin plane', 'plane'), 'attackheli': ('gatling', 'heli', 'plane'),
    'transport': ('bombs', 'plane', 'plane'), 'supportheli': ('supplies', 'heli', 'plane'), 'recon': ('scan', 'plane', 'plane'), 'paratrooper': ('gun', 'sword', 'mail'),
    'defender': ('sword*6 musket gun', 'sword', 'man*4 mail'), 'interceptor': ('missiles', 'plane', 'plane'),
    'specops': ('gun', 'sword', 'mail'), 'decoysoldier': ('sword gun', 'sword', 'decoy'), 'sepoy': ('gun', 'sword', 'mail'), 'greekfirethrower': ('flames', 'sword', 'mail'),
    'eaglewarrior': ('sword', 'sword', 'man'), 'chariotarcher': ('bow-1', 'archer', 'rider'), 'mangonel': ('mangonel', 'siege', 'wood'), 'toa': ('sword', 'sword', 'man'),
    'ghigau': ('axe', 'sword', 'man'), 'urumi': ('sword', 'sword', 'man'), 'marine': ('gun', 'sword', 'mail'), 't34': ('lightgun', 'tank', 'machine'),
    'kagnew': ('bazooka', 'archer', 'mail'), 'md500': ('bazooka', 'heli', 'plane'),
    'spartan': ('sword', 'sword', 'mail'), 'swordsaint': ('sword', 'sword', 'man'), 'eventmarine': ('gun', 'sword', 'mail'), 'minuteman': ('musket', 'musket', 'man'),
    'coalitioncannon': ('cannon', 'siege', 'wood'), 'hannibalelephant': ('tusks', 'rider', 'beast'), 'suntzutank': ('tankgun', 'heavy', 'machine'), 'campdefender': ('flames', 'heavy', 'machine'),
    'joanofarc': ('sword', 'general', 'general'), 'alexander': ('alexander', 'general', 'general'), 'cleopatra': ('cleopatra', 'general', 'general'), 'hannibal': ('tusks', 'general', 'general'),
    'nobunaga': ('nobunaga', 'general', 'general'), 'napoleon': ('napoleon', 'general', 'general'), 'churchill': ('lightgun', 'heavy', 'general'), 'suntzu': ('lightgun', 'heavy', 'general'),
    'ironside': ('sword', 'ironside', 'general'), 'macarthur': ('lightgun', 'heavy', 'general'), 'zhukov': ('bazooka', 'heli', 'general'), 'petraherrera': ('gatling', 'general', 'general'),
    'ripley': ('ripley', 'ripley', 'ripley'), 'eradicator': ('eradicator', 'eradicator', 'eradicator'),
    **{'m-' + id: how for ids, how in (
        ('hittitewarrior hunwarrior ronin', ('sword', 'sword', 'man')), ('nubianarcher', ('bow-2', 'archer', 'man')), ('greekjavelineer', ('spear', 'archer', 'man')),
        ('assyrianhorseraider', ('bow-1', 'rider', 'rider')), ('steppehorseraider', ('bow-2', 'rider', 'rider')), ('persianheavycavalry templarknight hessiancavalry', ('sword', 'rider', 'rider')),
        ('warelephant mahout', ('tusks', 'rider', 'beast')), ('chinesehandcannon tercio', ('musket', 'musket', 'mail')), ('condottieriraider', ('musket', 'rider', 'rider')),
        ('bedouinraider', ('carbine', 'rider', 'rider')), ('gurkha freedomfighter soldieroffortune pmcsoldier pmcoperative', ('gun', 'sword', 'mail')),
        ('legionnaire irishpeacekeeper ethiopianpeacekeeper unitednationspeacekeeper', ('rifle', 'musket', 'mail')), ('flammpanzer', ('flames', 'heavy', 'machine')),
        ('jagdpanzer t62tank eet1osoriotank yatagantank', ('lightgun', 'tank', 'machine')), ('tankdestroyer heavytankdestroyer type99tank type10heavytank', ('tankgun', 'heavy', 'machine')),
        ('brdm1 mx7gagamba', ('carbine', 'heavy', 'machine')), ('2k12kub', ('missiles', 'heavy', 'machine')), ('drdopinaka', ('rockets', 'heavy', 'machine'))) for id in ids.split()},
}
GUARDS = {
    # as the research has it: the Town Center shoots arrows and later bullets, the Castle goes through the arrows, a cannon stands on the Parliament
    'towncenter': 'bow-1*6 musket', 'castle': 'bow-1 bow-2 bow-3 musket', 'stronghold': 'ballista*5 cannon', 'parliament': 'cannon',
    'tower': 'sling bow-1*2 bow-2 bow-3 crossbow musket', 'ballistatower': 'ballista*2 cannon*2 tankgun', 'catapult': 'catapult*3 bombard*2 howitzer', 'redoubt': 'gatling',
    'snipertower': 'sniper', 'airdefense': 'plane', 'missilesilo': 'silo', 'spiketrap': 'spikes', 'ambushtrap': 'spikes', 'armoredambush': 'spikes', 'caltrops': 'caltrops',
    'sambattery': 'sam', 'claymore': 'mine', 'signalflare': 'flare', 'gciradar': 'radar', 'decoytrap': 'lure',
}

# The sound of a building or a thing in the land when it is chosen: name_tap, or what stands behind the colon.
TAPS = {p.partition(':')[0]: p.partition(':')[2] or p + '_tap' for p in (
    'towncenter:townhall_tap house:house_tap farm:farm_tap caravan:camel_tap oilwell:oilmine_tap mill:mill_tap market:gold_storage_tap oilrefinery:oil_tap barracks:camp_tap '
    'factory:factory_tap airstrip:factory_tap waracademy:academy_tap blacksmith:armory_tap alliancegate:alliance_tap commandpost:troop_train stronghold:troop_train embassy:troop_train '
    'mercenarycamp:merc_camp_tap dronefactory:drone_command_tap tower:tower_tap garrison:garr_tap catapult:siege_tower_tap ballistatower:siege_tower_tap bunker:garr_tap stables:stable_tap '
    'redoubt:tower_tap rocketarsenal:tower_tap snipertower:garr_tap airdefense:sword_tap missilesilo:siege_tower_tap spiketrap:spike_trap_tap sambattery:spike_trap_tap claymore:spike_trap_tap '
    'caltrops:caltrops_tap signalflare:caltrops_tap ambushtrap:ambush_tap decoytrap:ambush_tap armoredambush:ambush_tap gciradar:ambush_tap wall:wall_tap gate:gate_tap bastion:bastion_tap '
    'dock:expedition_dock parliament:parliament_tap library:library_tap university:library_tap councilchambers:council_tap castle:castle_tap museum:museum_tap manufactory:fabricator_tap '
    'road:rock_tap fruittree:tree_tap goldmine:gold_mine_tap safehouse:house_tap petroleumreserve:spr_tap frenchconsulate:villa_tap presentworkshop:factory_tap temple:temple_tap '
    'storehouse:mill_tap vault:bank_tap archive:archive_tap pyramids:wonder_pyr_tap stonehenge:wonder_henge_tap acropolis:acropolis_tap hanginggardens:wonder_hang_tap colosseum:wonder_coll_tap '
    'terracottaarmy:terra_tap notredame:notre_tap forbiddencity:forbid_tap angkorwat:angkor_tap tajmahal:wonder_taj_tap tikal:tikal_tap versailles:vers_tap statueofliberty:libertyTap_225 '
    'kremlin:kremlinTap_225 eiffeltower:eiffelTap_225 brandenburggate:bburgTap_225 operahouse:wonder_sydney_tap pentagon:wonder_pentagon_tap spaceneedle:wonder_atom_tap '
    'unitednations:wonder_unitednat_tap unisphere:wonder_unisphere_tap verylargearray:vla_tap lotustemple:lotus_temple_tap spaceshuttle:wonder_space_shuttle_tap taipei101:wonder_taipei_101_tap '
    'burjalarab:burj_al_arab hermitage:hermitage stadiumaustralia:wonder_sydney_olympic_stadium_tap '
    'tree:tree_tap rocks:rock_tap chest:chest_tap-01 amphora:goody_pot ruins:ruins_tap statue:ruins_tap seep:oilseep_tap deposit:mine_tap camp:camp_tap').split()}

def many_of(stem, n): return [f'{stem}-{i:02}' for i in range(1, n + 1)]
def one_two(stem, n): return [stem] + [f'{stem}_{i}' for i in range(2, n + 1)]
# Role -> names in extracted/audio/decoded; one of several is played at a time.
SOUNDS = {
    'tap': ['ui_click'], 'no': ['bad_move'], 'place': ['pl_building'], 'raise': ['building_upgrade'], 'done': ['building_finished'], 'study': ['finish_research'],
    'collect-food': many_of('harvest_food', 3), 'collect-gold': ['harvest_gold'], 'collect-oil': ['harvest_oil'],
    'claim': ['claim_quest'], 'deploy': ['troop_place'], 'horn': ['battle_start'], 'train': ['troop_train'],
    'sail': ['expedition_dock'], 'law': ['parliament_tap'], 'help': ['received_troop_donation'], 'trade': ['merchant_tap'], 'age': ['age_up-01'], 'level': ['level_up'],
    'fireworks': ['fireworks'], 'cheer': many_of('celebrate', 3), 'gem': many_of('gem_sm', 3),
    'animal': ['animal_tap'], 'animal-die': ['animal_die'], 'animal-die-small': ['animal_sm_die'],
    'chop': many_of('lumber', 5), 'timber': ['tree_debris_cleared'], 'dig': many_of('gather_gold', 5), 'fowling': many_of('shoot_gun', 4), 'rocks': ['rock_clear_sm'],
    'gather': many_of('gather', 5), 'pot': ['goody_pot'], 'chest': many_of('chest_tap', 2),
    'hammer': many_of('hammer', 5), 'camp': ['camp_tap'], 'bless': ['boost_air_training_time_tap'],
    'temple': ['temple_tap'], 'bank': ['bank_tap'], 'store': ['gold_storage_tap'], 'ship': ['food_ship_tap'], 'award': ['achievement_complete'], 'ready': ['achievement_claimable'],
    # weapons
    'sword': many_of('sword', 4) + many_of('arm_wh', 4), 'tusks': many_of('elephant_attack', 4), 'ram': many_of('sapper', 3), 'sling': many_of('sling', 4), 'bow': many_of('bow', 4),
    'crossbow': many_of('cr_bow', 3), 'spear': many_of('throw_spear', 3), 'musket': many_of('musket', 3), 'rifle': ['ind_shot_light'], 'gun': ['ind_shot_heavy'], 'carbine': ['commandoFire'],
    'gatling': ['gatlingLoop'], 'ballista': many_of('ballista', 3), 'cannon': many_of('cannon', 3), 'lightgun': ['lighttankattack'], 'tankgun': ['tankattack'], 'bomb': ['bomberdrop'],
    'flames': ['flamethrower'], 'supplies': ['wagon-01'], 'plane': ['plane1attack'], 'catapult': many_of('catapult', 3), 'charge': ['commandoplace'], 'scan': ['spell_scan_scoutplane_audio'],
    'siren': ['missile_siren'], 'launch': ['missile_launch'], 'impact': ['missile_hit'], 'alexander': ['alex_attack'] + many_of('swh', 3), 'cleopatra': ['cleo_attack'],
    'nobunaga': ['nobunga_attack'] + many_of('swh', 2), 'napoleon': ['nap_attack'] + many_of('sword', 2), 'ripley': one_two('Ripley_attack', 3),
    'eradicator': [f'Eradicator_flame_shoot_{i}' for i in (1, 2, 3, 4)],
    # how somebody comes, is hit and falls
    **{'comes-' + who: [name] for who, name in dict(
        sword='pl_sword', archer='pl_archer', crossbow='pl_crbow', musket='pl_musket', rider='pl_cav', ram='pl_sapper', wagon='pl_wag', siege='pl_siege', general='pl_general', heavy='bunkerSelect',
        tank='lighttankstart', motor='motorcyclestart225', plane='plane1Deploy', heli='helideploy', zeppelin='rock_clear_lrg', ironside='bjorn_activate', ripley='Ripley_deploy',
        eradicator='Eradicator_spawn').items()},
    'hurts-beast': many_of('animal_hit', 4), 'hurts-man': many_of('fl', 5) + many_of('hurt', 2), 'hurts-mail': many_of('mail_hit', 3) + many_of('sw_hit', 3) + many_of('ricco', 2), 'hurts-wood': many_of('wood_hit', 3),
    'falls-man': many_of('die', 6), 'falls-rider': ['die-01', 'die-02', 'cav-01', 'cav-02', 'horse_die'], 'falls-beast': ['elephant_die-01'], 'falls-machine': many_of('seige_die', 3),
    'falls-general': ['general_die'], 'falls-ripley': ['Ripley_death'], 'falls-eradicator': ['Eradicator_death'],
    # buildings, traps, tactics and drones
    'hit': many_of('build_hit', 4), 'boom': many_of('explo', 3), 'crash': many_of('build_die', 3), 'fire': ['fire'],
    'trap-spikes': ['spike_attack'], 'trap-caltrops': ['caltrop_attack'], 'trap-air': ['air_trap'], 'trap-claymore': ['claymore_blast'], 'trap-flare': ['flare_shot'], 'trap-radar': ['gci_radar'],
    'trap-decoy': ['decoy'], 'heal': ['heal'], 'rally': ['rally'], 'barrage': ['barrage'], 'demolition': ['demolish'], 'sabotage': ['lockdown'], 'betrayal': ['betrayal'],
    'directive-attack': ['offensive_directive_pulse'], 'directive-defense': ['defensive_directive_pulse'], 'star': ['star_earned'],
    # the noise of the whole field, by the size of the army
    'noise-small': ['combatT1'], 'noise-medium': ['combatT2'], 'noise-large': ['CombatT3'],
    # a raid of barbarians on one's own town
    'raid': ['barb_charge'], 'raid-over': ['barb_fight_end'],
    # music: at home, while the first steps are shown, before the first troop is sent, in battle, after it, and in the window of the commanders. The jingle greets at the start
    'music-home': ['home_music'], 'music-guide': ['FTUE_music'], 'music-before': ['battle_screen_music'], 'music-battle': ['attack_music'], 'music-win': ['battle_victory'],
    'music-lose': ['battle_defeat'], 'music-commander': ['domination_medieval'], 'jingle': ['splash_music'],
}
# whoever comes out of a building or stands in the place of an attacker looks and fights like those who attack
for guard, like in dict(bunkerdefender='archer', stabledefender='cavalry', bunkertank='heavytank', rocketdefender='bazooka', ambushvehicle='assaultvehicle',
                        postsoldier='soldier', postarcher='archer', postcavalry='cavalry').items():
    UNITS[guard], FIGHTERS[guard] = UNITS[like], FIGHTERS[like]
# the barbarians of the campaign look like the first of those who are most like them, on all their levels
for guard, like in dict(clubman='defender', rockchucker='archer', elephant='m-warelephant', genghiskhan='alexander').items():
    UNITS[guard], FIGHTERS[guard] = UNITS[like][:1], FIGHTERS[like]

known = {files[0]: role for role, files in SOUNDS.items()}
for id, file in TAPS.items():  # a sound that is there already is not packed twice
    if file not in known:
        known[file] = 'tap-' + file.replace('_225', '').lower().removesuffix('_tap').removesuffix('tap')
        SOUNDS[known[file]] = [file]
    TAPS[id] = known[file]
