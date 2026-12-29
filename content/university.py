"""The University: 22 masters with 304 skills; that number is given.

Used by build_content.py. Everything here is that of the research: the masters, their studies and titles, what each of their skills is about, how many levels it has,
its place in the tree, how far the skills before it must be learned, the level of the University it asks for, and what every single level gives, costs and takes
(content/tables.json). What Astra calls the bonuses is in gives.py.

Skills of the Strike Study are paid in Sapphires; citizens help with all the others.
"""
import gives
import research

SCHOOL = "university"
STUDIES = dict(foundational="Foundational Study", higher="Higher Education Study", strike="Strike Study")

# id | id in the research | study | name | title. Below each: the places of its skills in the tree, column and row, in the order of the research; a skill with a
# name of its own, or with the unit or building whose proficiency it is, has a line for itself
MASTERS = """
# leonardo | leonardodavinci | foundational | Leonardo da Vinci | Art & Machines
A1 C1 E1 B3 D3 B5 D5 C7 B9 D9
C11 | Polymath
# catherine | catherinethegreat | foundational | Catherine the Great | Empire & Intrigue
B1 D1 A3 C3 E3 B5 D5 C7 B9 D9
C11 | Coup d'etat
# sejong | kingsejong | foundational | King Sejong | Language & Legacy
A1 C1 E1 B3 D3 C5 A7 C7 E7 C9
C11 | Hall of Worthies
# saladin | saladin | foundational | Sultan Saladin | Faith & Defense
B1 D1 B3 D3 B5 D5 A7 C7 E7 C9
C11 | Hold the Gates
# suleiman | suleimanthemagnificent | foundational | Suleiman the Magnificent | Law & Ambition
B1 D1 C3 B5 D5 A7 C7 E7 B9 D9
C11 | The Lawgiver
# moctezuma | emperormoctezuma | foundational | Emperor Moctezuma | Abundance & Statecraft
B1 D1 B3 D3 A5 C5 E5 B7 D7 C9
C11 | Triple Alliance
# mansamusa | musakeita | foundational | Mansa Musa | Wealth & Pilgrimage
B1 D1 C3 A5 C5 E5 B7 D7 B9 D9
C11 | Golden Pilgrimage
# hiawatha | chiefhiawatha | foundational | Chief Hiawatha | Wisdom & Prosperity
B1 D1 C3 A5 C5 E5 B7 D7 B9 D9
C11 | Five Nations
# hannibal | hannibal | foundational | Hannibal Barca | Strategy & Conquest
B0 D0 A2 C2 E2 B4 D4 C6 B8 D8 C10
C12 | The Ultimate Tactician
# amelia | ameliaearhart | higher | Amelia Earhart | Courage & Aviation
A1 C1 E1 C3 A5 C5 E5 B7 D7 B9 D9
C11 | The Ninety Nines
# selassie | haileselassie | higher | Emperor Haile Selassie | Resistance & Diplomacy
B0 D0 A2 C2 E2 B4 D4 B6 D6 B8 D8
C10 | Lion of Judah
# sallyride | sallyride | higher | Sally Ride | Physics & Exploration
B0 D0 C2 B4 D4 C6 B8 D8 B10 D10
C12 | Missile Command
# tubman | harriettubman | higher | Harriet Tubman | Activism & Espionage
B0 D0 A2 C2
E2 | Spy Report: Research
A4 C4
E4 | Spy Report: Support
A6 C6
E6 | Spy Report: Museum
C8
C10 | Conductor
# wuzetian | empresswuzetian | higher | Empress Wu Zetian | Expand & Conquer
B0 D0 C2 A4 C4 E4 C6 B8 D8 B10 D10
C12 | The Great Expansion
# suntzu | suntzu | higher | Sun Tzu | Leadership & Warfare
B0 D0 C2 B4 D4
C6 | The Art of War
A8 C8 E8 C10
C12 | The Army on the March
# tesla | nikolatesla | higher | Nikola Tesla | Innovation & Progress
B0 D0 C2 A4 C4 E4 C6 B8 D8 B10 D10
C12 | Tesla's Innovations
# olds | ransomolds | higher | Ransom E. Olds | Assembly & Automation
A0 C0 E0 C2 B4 D4 A6 C6 E6 B8 D8
C10 | Assembly Line Innovations
# strikebarracks | strikebarracks | strike | Barracks | Consistency & Reliability
B0 D0 A2
C2 | soldier
E2 A4
C4 | archer
E4 A6
C6 | rangedcav
E6 A8
C8 | cavalry
E8 A10
C10 | batteringram
E10 A12
C12 | rangedsiege
E12 A14
C14 | supplywagon
E14 A16
C16 | lightsiege
E16 A18
C18 | attackheli
E18
C20 | assaultvehicle
C22 | Expanded Barracks
# striketowers | striketowers | strike | Towers | Range & Damage
B0 D0 A2
C2 | tower
E2 A4
C4 | catapult
E4 A6
C6 | ballistatower
E6 A8
C8 | redoubt
E8 A10
C10 | snipertower
E10 A12
C12 | airdefense
E12
C14 | missilesilo
C16 | Telescopic Sights
# strikefactory | strikefactory | strike | Factory | Advancement & Firepower
B0 D0 A2
C2 | machinegun
E2 A4
C4 | commando
E4 A6
C6 | heavytank
E6 A8
C8 | bazooka
E8 A10
C10 | armoredcar
E10 A12
C12 | apc
E12 A14
C14 | supportheli
E14
C16 | mrl
C18 | Expanded Factories
# strikedefenders | strikedefenders | strike | Defenders | Knowledgeable & Resourceful
B0 D0 B2
D2 | garrison
B4 D4 B6
D6 | stables
B8 D8 B10
D10 | bunker
B12 D12 B14
D14 | rocketarsenal
C16 | Preemptive Alarms
# strikeairstrip | strikeairstrip | strike | Airstrip | Aviation & Versatility
B0 D0 A2
C2 | fighter
E2 A4
C4 | bomber
E4 B6
D6 | transport
B8 D8
C10 | recon
C12 | Expanded Airstrip
"""


def masters():
    """(id, id in the research, study, name, title) and the (place, name) of its skills, one after the other."""
    for block in MASTERS.strip().split("\n# "):
        head, *rows = block.lstrip("# ").splitlines()
        cells = []
        for row in rows:
            places, _, name = map(str.strip, row.partition("|"))
            cells += [(place, name) for place in places.split()]
        yield [x.strip() for x in head.split("|")], cells


def gained(kinds):
    """What a skill gives, from the sums the research writes behind each of its levels: the same at every level, or from some level on something else."""
    steps = [b - a for a, b in zip([0] + kinds, kinds)]
    turn = next((i for i, x in enumerate(steps) if x != steps[0]), 0)
    if not turn:
        return dict(tenths=steps[0], level=0)
    if len(set(steps[turn:])) == 1:
        return dict(tenths=steps[0], level=0, turn=turn, later=steps[turn])
    return None


def skills(buildings, units, ladder):
    """Every subject of the University. ladder keeps what the levels cost and says where."""
    out, called = [], {x["id"]: x["name"] for x in buildings + units}
    for (field, known, study, name, title), cells in masters():
        rows = research.TABLES["skills"][known]
        cell_of = {row["tag"]: cell for row, (cell, _) in reversed(list(zip(rows, cells, strict=True)))}  # the same thing can be taught twice in a tree: what comes later builds on the nearest before it
        most = {cell: row["most"] for row, (cell, _) in zip(rows, cells)}
        for row, (cell, own) in zip(rows, cells):
            sure = own in called
            roots = {cell_of[tag]: int(level) for tag, level in (x.split(">=") for x in row["after"].split(";") if x)}
            if row["last"] and not roots:  # what crowns a tree of the Strike Study comes after all of it
                roots = {c: n for c, n in most.items() if c != cell}
            cell_of[row["tag"]] = cell
            steps = [dict(house=row["university"], era=research.era_of(SCHOOL, row["university"]), cost={paid: price}, seconds=seconds, xp=xp) for paid, price, seconds, xp in row["price"]]
            told = []
            for kind, _ in gives.of(row["tag"], 1):
                sums = [dict(gives.of(row["tag"], n))[kind] for n in row["gives"]]
                gain = gained(sums)
                told += [dict(kind=kind, **gain)] if gain else [dict(kind=kind, tenths=b - a, level=i) for i, (a, b) in enumerate(zip([0] + sums, sums), 1)]
            assert len(steps) == row["most"] == len(row["gives"]), (field, row["tag"])
            out.append(dict(
                id=f"{field}-{cell.lower()}", name="{0} Proficiency" if sure else own, **(dict(of=called[own]) if sure else {}), school=SCHOOL, field=field, era=steps[0]["era"],
                most=row["most"], ladder=ladder(steps), pays=row["price"][0][0], any=False, last=row["last"], roots={f"{field}-{c.lower()}": n for c, n in roots.items()},
                citizens=row["crew"], x="ABCDE".index(cell[0]), y=int(cell[1:]), gives=told))
    return out


def fields():
    return [dict(id=id, name=name, title=title, school=SCHOOL, study=STUDIES[study], building="") for (id, _, study, name, title), _ in masters()]
