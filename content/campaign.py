"""The campaign: 61 stops on five maps. Names, order, the age of every map, what a stop brings and what stands there are those of the research (see
figures.json); the texts are Astra's own, and so is where in the town a building stands.

The first stop of every map is where one sets out from: nobody can be attacked there, and it is no mission.
Used by build_content.py. The campaign ends, like every ladder; opponents that do not run out are the towns of other players.
"""
from collections import Counter

import research

FIGURES = research.FIGURES["campaign"]
STARTS = [s["id"] for s in FIGURES["stops"] if not s["canAttack"]]

CAMPAIGNS = (
    ("The Fertile Crescent", (
        ("fertile-crescent", "Fertile Crescent", "Good soil, fat sheep, and a wall with nobody on it. The sheep raise the alarm first."),
        ("assyria", "Assyria", "One tower watches the road. It cannot look in every direction."),
        ("upper-euphrates", "Upper Euphrates", "Two towers guard the crossing. Draw their fire apart."),
        ("nineveh", "Nineveh", "The city has more granaries than guards. Tonight, at least."),
        ("babylonia", "Babylonia", "They are building something that hangs. Mind your head."),
        ("diyala", "Diyala", "Two rings of walls around one small town. Walk along them or through them."),
        ("sumeria", "Sumeria", "They have just invented writing. The first thing they wrote down was your name."),
        ("lower-tigris", "Lower Tigris", "The river floods every spring. The guards are on the roofs already."),
        ("uruk", "Uruk", "Every household keeps a spear by the door. The doors are open."),
        ("susa", "Susa", "Six towers, and all of them awake. Give them the wrong target."),
        ("ur", "Ur", "The gate opens once a year for the festival. Tonight is the festival."))),
    ("Ruling the Nile", (
        ("abu", "Abu", "An island full of elephants, says the name. Nobody has seen one, and nobody asks."),
        ("berenice", "Berenice", "A harbor at the end of the desert. Every ship brings another guard."),
        ("dakhla", "Dakhla", "An oasis with a watchtower under the palm trees. The dates are excellent."),
        ("kharga", "Kharga", "The caravans rest here for a week. So do the robbers, and they know each other."),
        ("thebes", "Thebes", "A hundred gates, and something behind each."),
        ("sawu", "Sawu", "The oracle told them that you would come. It did not say when."),
        ("abydos", "Abydos", "Kings are buried here. Their guards kept walking."),
        ("bahariya", "Bahariya", "Golden masks under the sand, and people who mind very much if you dig."),
        ("amarna", "Amarna", "A whole city built in four years. They saved on the gates, not on the towers."),
        ("memphis", "Memphis", "White walls, and behind them more grain than one river should carry."),
        ("avaris", "Avaris", "The strangers who took this town are expecting the next strangers."),
        ("damanhur", "Damanhur", "The last town before the sea, and the last stores before the harbor."))),
    ("Peloponnesian War", (
        ("macedonia", "Macedonia", "They drill in long rows and longer evenings. Do not let them form up."),
        ("crete", "Crete", "More tunnels than streets. Look down before you look around."),
        ("epirus", "Epirus", "Their king wins every battle and counts his men afterward. Make him count again."),
        ("thessaly", "Thessaly", "Flat land as far as you can see. They can see as far."),
        ("troy", "Troy", "They will never again let a wooden horse in. They did not think of ladders."),
        ("miletus", "Miletus", "The man who measures the shadows of towers lives here. He knows their range, too."),
        ("rhodes", "Rhodes", "A bronze giant stands over the harbor. It has not moved so far."),
        ("aetolia", "Aetolia", "Pirates with a council. They vote on the loot before they have it."),
        ("thermopylae", "Thermopylae", "The pass is as narrow as they say. There are rather more than three hundred."),
        ("corinth", "Corinth", "Two harbors, and a toll at both. You will not be paying."),
        ("thebes-boeotia", "Thebes", "The other Thebes. Seven gates are enough, if nobody opens one."),
        ("athens", "Athens", "They have voted on it: you are not welcome."))),
    ("Three Kingdoms", (
        ("guilin", "Guilin", "The hills stand like teeth, and there is a watchman on every one."),
        ("changsha", "Changsha", "The crew left the catapults loaded. They said it was only for a night."),
        ("capital-of-shu", "Capital of Shu", "The road up here is harder than the way to heaven. Bring ropes."),
        ("wuhan", "Wuhan", "Three rivers, three cities, and four walls, one behind the other."),
        ("wuxi", "Wuxi", "They say there is no tin left in the hills. There are twelve towers in the streets."),
        ("capital-of-wu", "Capital of Wu", "Ships on the river, and a strategist who likes fire."),
        ("xiangyang", "Xiangyang", "The last siege took six years. You have three minutes."),
        ("capital-of-wei", "Capital of Wei", "The largest army of the three, and the shortest temper."),
        ("changan", "Chang'an", "Streets as straight as a ruler. So is the line of fire."),
        ("the-silk-road", "The Silk Road", "Everything passes through here once. Tonight it is you."),
        ("taiyuan", "Taiyuan", "The gate to the north. It has been repaired more often than opened."),
        ("yangdu", "Yangdu", "A sleepy river port, or so its own leaflets say."),
        ("fanyang", "Fanyang", "The last general of the north has stopped answering letters."))),
    ("The Viking Conquests", (
        ("orkney", "Orkney", "Wind, stones, and ships that were not there yesterday."),
        ("lindisfarne", "Lindisfarne", "The monks are gone. The sky above the island is full."),
        ("dublin", "Dublin", "A market for anything that can be carried off. Carry it off."),
        ("london", "London", "The bridge is up, the lights are out, and somebody is counting your ships."),
        ("dorestad", "Dorestad", "Plundered four times in four years. By now they have had practice."),
        ("hamburg", "Hamburg", "The harbor works at night, and so do the archers."),
        ("cologne", "Cologne", "They have been building the big church for six hundred years. Be done sooner."),
        ("paris", "Paris", "They paid the last ones to go away. They will not pay you."))),
)


def stops():
    """Every stop that can be attacked: its id, name, text and map, the age of the town, what it brings, and what stands there as {building: {level: how many}}."""
    told, out = {id: (name, title, text) for name, all in CAMPAIGNS for id, title, text in all}, []
    for s in FIGURES["stops"]:
        if not s["canAttack"]:
            continue
        name, title, text = told.pop(s["id"])
        there = {}
        for b in s["buildings"]:
            if b["astra"] not in (None, "fruittree", "road", "wonder"):  # what grows there, and what people walk on, is nothing to fight for
                there.setdefault(b["astra"], Counter())[1 if b["astra"] == "house" else max(1, b["level"] or 1)] += b["count"]
        there.setdefault("towncenter", Counter({s["townAge"]: 1}))
        out.append(dict(id=s["id"], name=title, campaign=name, text=text, era=s["townAge"], loot=s["rewards"], there=there))
    assert not told, f"not in the research: {list(told)}"
    return out


def crowns():
    """What a whole map brings once every stop of it is won, by its name."""
    of_map = {s["map"]: name for s in FIGURES["stops"] for name, all in CAMPAIGNS if s["id"] in {id for id, *_ in all}}
    return {of_map[m]: reward for m, reward in FIGURES["mapReward"].items()}


def before(id):
    """The stops from which this one can be reached: one of them has to be won, and a line goes both ways. None for where a new town begins."""
    by_dot = {(s["map"], str(s["dot"])): s for s in FIGURES["stops"]}
    here = next(s for s in FIGURES["stops"] if s["id"] == id)
    out = []
    for edge in FIGURES["edges"][here["map"]]:
        ends = edge["origin"], edge["destination"]
        if str(here["dot"]) in ends:
            origin = by_dot[here["map"], ends[0] if ends[1] == str(here["dot"]) else ends[1]]
            if origin["canAttack"]:
                out.append(origin["id"])
            else:  # the first stop of a map opens with the one that the map before it asks for
                asks = next(m for m in FIGURES["maps"] if m["id"] == here["map"])
                if not asks.get("reqCampaign"):
                    return []
                out.append(by_dot[asks["reqCampaign"], asks["reqDot"]]["id"])
    return out
