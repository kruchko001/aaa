"""The research holds two configurations: the older one, from which all of its tables were made, and a newer one. Both tools beside this file read the older numbers first, and
then put in what the newer configuration has instead: here are the two of them, and what is read out of either in the same way.

The rule is the same everywhere: a number is taken from the newer configuration only if reading the older one in this way gives exactly the number that is there already. So
a number that has another source, or another meaning, is never touched; fresh() says so."""
import functools
import pathlib
import re
import xml.etree.ElementTree as ET

RESEARCH = pathlib.Path(__file__).resolve().parents[2] / "ccc-research-results"
OLDER, NEWER = RESEARCH / "extracted/config/xmlConfig.xml", RESEARCH / "research/phase64/CAMPAIGN-1218/CONFIG-1219/xmlConfig.bxml"


def unpack(data):
    """The newer one is packed: a list of all words, then for each node whether it is a text, its name, its first child, the next one beside it and its first attribute, and
    for each attribute its name, its value and the next one. Numbers take seven bits from every byte."""
    at = 4

    def number():
        nonlocal at
        value = shift = 0
        while True:
            byte = data[at]
            at, value, shift = at + 1, value | (byte & 127) << shift, shift + 7
            if byte < 128:
                return value

    def word():
        nonlocal at
        n = number()
        at += n
        return data[at - n:at].decode()

    def flags():
        nonlocal at
        n = number()
        at += n
        return [b > 0 for b in data[at - n:at]]

    plain = lambda: [number() for _ in range(number())]
    after = lambda: [i + n if n else 0 for i, n in enumerate(plain())]  # so much farther on

    def rising():  # so much farther than the last one
        last, out = 0, []
        for n in plain():
            last += n
            out.append(last if n else 0)
        return out

    words = [word() for _ in range(number())]
    text, name, child, beside, first, key, value, more = flags(), plain(), after(), after(), rising(), plain(), plain(), after()

    def node(n):
        e, a, c = ET.Element(words[name[n]]), first[n], child[n]
        while a:
            e.set(words[key[a]], words[value[a]])
            a = more[a]
        while c:
            if text[c]:
                e.text = (e.text or "") + words[name[c]]
            else:
                e.append(node(c))
            c = beside[c]
        return e
    return node(1)


def unreduced(config):
    """Both configurations were read while a sale was on: what is asked for is beside the price without it, which is the one that counts (the owner's wish of 2026-12-29).
    Only land keeps what is really asked for: it is half of the other number in every configuration there is, so that is no sale."""
    land = {id(e) for e in config.iterfind("expansions/rampingCosts/cost")}
    for e in config.iter():
        for name, value in list(e.attrib.items()):
            if name.startswith("original") and id(e) not in land and float(value) > 0:
                e.set(name[8].lower() + name[9:], value)
    return config


old, new = ET.parse(OLDER).getroot(), unreduced(unpack(NEWER.read_bytes()))
BOTH = {"old": old, "new": new}
kept, changed = [], []  # what fresh() has left alone, and what it has replaced


def fresh(what, now, read, key=None):
    """now, or what the newer configuration has instead of it. read(config) is how it is read out of either; key: only this part of it is compared and replaced."""
    was, then = read(old), read(new)
    if was == then:
        return now
    if was != now:
        kept.append((what, now, was, then))
        return now
    changed.append((what, now, then))
    return then


@functools.cache
def entity(which, id):
    """The first of this name that is more than a name."""
    return next((e for e in BOTH[which].iterfind("entities/entity") if e.get("id") == id and len(e)), None)


def called(config):
    return "old" if config is old else "new"


@functools.cache
def _levels(which, id):
    e, out = entity(which, id), {}
    for u in e.iter("upgrade") if e is not None else ():
        pairs = lambda tag: [(d.get("name"), d.get("amount")) for d in u.iterfind(tag + "/delta")]
        out.setdefault(int(u.get("level")), dict(age=u.get("unlockAge") or "", minutes=u.get("time") or "", citizens=u.get("numCitizens") or "", cost=pairs("persistentCostDeltas"),
                                                 items=pairs("nonPersistentItemDeltas"), player=pairs("nonPersistentPlayerDeltas")))
    return out


def levels(config, id):
    """Every level of a building, as the configuration has it: age, minutes, citizens, price (what is really asked for, not the list price), and what it adds."""
    return _levels(called(config), id)


def tags(config, id):
    e = entity(called(config), id)
    return [t.get("value") for t in e.iterfind("components/component/tags/tag")] if e is not None else []


def speed(config, id):
    return next((c.get("speed") for c in entity(called(config), id).iterfind("components/component") if c.get("type") == "IsoBody"), None)


@functools.cache
def _troops(which):
    return {t.get("name"): t for t in reversed(BOTH[which].findall("troops/troop"))}


def troops(config):
    return _troops(called(config))
