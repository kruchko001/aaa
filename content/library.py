"""The Library: 112 technologies with five levels each in seven fields, and the four that crown a field. 564 levels in all; that number is given.

Used by build_content.py. Everything here is that of the research: fields, technologies, what comes before what, and what every single level gives, costs and
takes and which level of the Library it asks for (content/tables.json). What Astra calls the bonuses is in gives.py.
"""
import gives
import research

SCHOOL = "library"

# id, name, what is said about it, the building without which nobody can study it, and how its technologies are called in the research
FIELDS = [("economy", "Economy", "Fields, trade, land and everything that is learned", "", "ep"), ("army", "Military", "Troops, Generals and war tactics", "", "mp"),
          ("defense", "Defense", "Walls, towers and defenders", "", "dp"), ("leagueofnations", "League of Nations", "Laws, coalitions and World Wars", "", "leagueofnations"),
          ("archaeology", "Archaeology", "Artifacts and the Museum", "museum", "archaeology"),
          ("stateofdefense", "State of Defense", "Every kind of defense by itself", "", "stateofdefense"),
          ("basiceconomics", "Basic Economics", "What everything costs, and how long it takes", "", "basiceconomics")]
# What crowns a field: one level, once everything else in the field is learned to its last level. Three of them have the name of their field
LAST = {"leagueofnations": "League of Nations", "archaeology": "Archaeology", "stateofdefense": "State of Defense", "basiceconomics": "Labor Efficiency"}


def slug(name):
    return "tech-" + "".join(c for c in name.lower() if c.isalnum())


def field_of(known):
    """ "ep_classical_a" belongs to the economy, "dp_leagueofnations_a" to the League of Nations."""
    side, place = known.split("_")[:2]
    return next(id for id, *_, word in reversed(FIELDS) if word in (side, place))


def technologies(ladder):
    """Every subject of the Library, field by field. ladder keeps what the levels cost and says where."""
    known = research.TABLES["technologies"]
    ids = {k: "last-" + field_of(k) if k.startswith("capstone") else slug(rows[0]["name"]) for k, rows in known.items()}
    # a crown asks for no level of the Library of its own: whoever has learned everything else has the last one that the field asks for
    needed = {id: max(row["library"] for k, rows in known.items() if field_of(k) == id for row in rows) for id, *_ in FIELDS}
    out = []
    for field, *_ in FIELDS:
        for k, rows in sorted((x for x in known.items() if field_of(x[0]) == field), key=lambda x: (x[0].startswith("capstone"), x[1][0]["library"], x[0])):
            last = k.startswith("capstone")
            steps = [dict(house=row["library"] or needed[field], era=research.era_of(SCHOOL, row["library"] or needed[field]), cost=row["cost"], seconds=row["seconds"], xp=row.get("xp", 0))
                     for row in rows]
            roots = {id: 5 for j, id in ids.items() if field_of(j) == field and j != k} if last else {ids[x.partition("=")[2]]: 1 for x in rows[0]["after"].split(";") if x.startswith("TECH=")}
            # the later levels of "mp_global_a" are called "mp_global_a_02" and so on; nearly all of them only ask for the one before
            later = [dict(level=n, subject=ids[x[:-3]], known=int(x[-2:])) for n, row in enumerate(rows[1:], 2) for x in [row["after"].partition("=")[2]] if x[:-3] in ids and x[:-3] != k]
            out.append(dict(id=ids[k], name=LAST[field] if last else rows[0]["name"], school=SCHOOL, field=field, era=steps[0]["era"], most=len(rows), ladder=ladder(steps),
                            pays=next(iter(rows[0]["cost"])), roots=roots, any=not last, last=last, citizens=0, x=0, y=0,
                            gives=[dict(kind=kind, tenths=n, level=at) for at, row in enumerate(rows, 1) for tag, amount in row["gives"] for kind, n in gives.of(tag, amount)],
                            **(dict(later=later) if later else {})))
    return out


def fields():
    return [dict(id=id, name=name, title=title, school=SCHOOL, study="", building=building) for id, name, title, building, _ in FIELDS]
