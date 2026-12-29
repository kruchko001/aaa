"""The numbers of the research, for everybody else in this folder. TABLES is what tools/research_tables.py has read out of its tables: every level of every building,
troop, technology and skill, the land and the wonders. FIGURES is what tools/research_figures.py has read out of its configuration: war tactics, directives, laws,
councilors, artifacts, munitions, the campaign, expeditions, quests, leagues, trade and wars. Both are taken as they are: nothing is drawn smooth, rounded or put together.

What is written out below is what the owner of Astra has given, or what the research tells in words. Lists have one value for each age."""
import json
import pathlib

HERE = pathlib.Path(__file__).resolve().parent
TABLES = json.loads((HERE / "tables.json").read_text())
FIGURES = json.loads((HERE / "figures.json").read_text())
MORE = json.loads((HERE / "more.json").read_text())  # what tools/research_more.py has read: who comes to help, who lets others out, what wonders do every day and in a battle
TABLES["troops"].update(MORE["troops"])
MIN, HOUR, DAY = 60, 3600, 24 * 3600
ERAS = 18

def era_of(house, level):
    """The age in which this house can have that level. A house that is not there yet counts as its first level."""
    return TABLES["buildings"][house]["levels"][max(1, level) - 1]["era"]


def house_level(house, era):
    """The last level that this house can have in that age; 0 if there is none."""
    return sum(row["era"] <= era for row in TABLES["buildings"][house]["levels"])


def of_age(rows, era, key="unlockAge"):
    """How many of these rows an age knows, if every one of them says when it opens."""
    return sum(row[key] <= era for row in rows)


SHIPS = dict(mill="food", market="gold", oilrefinery="oil")


def shipment(house, level):
    """What a shipment from this level of a house brings, and how much of which trade good it asks for."""
    row = next(r for r in FIGURES["trade"]["shipments"][house] if r["fromLevel"] <= level <= r["toLevel"])
    return row["gives"][0][SHIPS[house]], row["price"]


# new land, piece by piece: gold and seconds, and how many pieces an age allows
LAND = TABLES["land"]

# a raid on another town: percent of the stores, and how much at most. Half of that share is taken from what waits in Farms, Caravans and Wells
SEARCH = [50, 50, 100, 150, 200, 250, 300, 400, 750, 1000, 1500, 2000, 2500, 3000, 3500, 4000, 4500, 4500]
LOOT_SHARE = [20] * 5 + [18, 16, 14, 12] + [10] * 9
LOOT_MOST = [200000] * 6 + [250000, 300000, 350000, 400000, 450000, 500000, 550000, 600000, 650000, 700000, 750000, 750000]
OIL_SHARE = [6] * 8 + [5] + [4] * 9
OIL_WELL_SHARE = [0] * 7 + [25, 30, 36, 40, 41, 41, 43, 43, 43, 45, 45]  # of what waits in the wells
POST_SHARE = [10] * 5 + [9, 8, 7, 6] + [5] * 9  # of the loot from wars that is still in the Command Post
OIL_MOST = [0] * 7 + [3000, 3500, 4000, 5000, 6000, 7000, 8000, 9000, 10000, 11000, 11000]
YOUNGER = [100, 90, 50, 25, 5]  # percent of the loot, for a town that is 0, 1, 2, 3 or more ages younger
PEACE_HOURS = (8, 12, 16)       # after the Town Center, half of the town, all of it
GOODS_SHARE = 10

# alliances: what founding one costs, the XP each of the 25 levels asks for, and what a World War brings of them: for the first successful attack on a
# base by the age of the base, for 40 and 60 percent of all stars, and for winning
FOUNDING = 50000
ALLIANCE_LEVELS = [0, 325, 825, 1475, 2100, 2750, 3875, 4525, 5825, 7100, 9050, 10775, 12525, 14600, 16700, 18800, 21000, 23200, 25400, 27600, 29800, 32000, 34200, 36400, 38600]
WAR_FIRST = [4] * 4 + [4 + (e - 4) // 2 for e in range(5, 19)]
WAR_SHARES, WAR_WIN = [[40, 15], [60, 30]], 50
