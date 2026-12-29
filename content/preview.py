#!/usr/bin/env python3
"""What runs when: the events, the seasons and the visits of Marco Polo in astra-content.json, for whoever looks after the game.

    python3 content/preview.py                        # the next 60 days, as if a server without any event started now
    python3 content/preview.py 90 2027-12-01          # 90 days from that day on
    python3 content/preview.py 60 storm=2026-12-20    # a server that is running: "storm" is the last event of its lane and began on that day

Times are UTC. The order of the events follows Live.next in the server; whoever changes one has to change the other.
"""
import datetime
import json
import pathlib
import sys

DATA = json.loads((pathlib.Path(__file__).resolve().parent / "astra-content.json").read_text(encoding="utf-8"))
EVENTS, SEASON, MERCHANT = DATA["events"], DATA["season"], DATA["merchant"]


def hours(day):
    """Hours since 1970 at the beginning of a day such as 2027-01-31."""
    return (datetime.date.fromisoformat(day) - datetime.date(1970, 1, 1)).days * 24


def show(hour):
    return (datetime.datetime(1970, 1, 1) + datetime.timedelta(hours=hour)).strftime("%Y-%m-%d %H:%M")


def fixed(event):
    return hours(event["starts"]) if event.get("starts") else 0


def run(event, start):
    end = start + event["days"] * 24
    return dict(event=event, start=start, end=end, claim=end + EVENTS["claimHours"])


def following(lane, now, past):
    """What a free lane announces next, or None while it waits for a day."""
    soon, reserved, turns = now + EVENTS["countdownHours"], float("inf"), []
    for e in (e for e in EVENTS["list"] if e["lane"] == lane):
        if not e["once"]:
            turns.append(e)
        elif fixed(e) + e["days"] * 24 > now and not any(p["event"] is e and p["start"] == fixed(e) for p in past):
            if fixed(e) <= soon:
                return run(e, fixed(e))
            reserved = min(reserved, fixed(e) - EVENTS["countdownHours"])
    before = next((turns.index(p["event"]) for p in reversed(past) if p["event"] in turns), -1)
    for i in range(1, len(turns) + 1):
        it = run(turns[(before + i) % len(turns)], soon)
        if fixed(it["event"]) <= soon and it["claim"] <= reserved:
            return it
    return None


def calendar(first, last, running):
    """Every event that is announced between two hours, lane by lane."""
    found = []
    for lane in sorted({e["lane"] for e in EVENTS["list"]}):
        past = [p for p in running if p["event"]["lane"] == lane]
        for now in range(first, last):
            if not past or past[-1]["claim"] <= now:
                it = following(lane, now, past)
                past += [it] if it else []
        found += past
    return sorted(found, key=lambda p: (p["start"], p["event"]["lane"]))


def main(words):
    days, first, running = 60, None, []
    for w in words:
        if "=" in w:
            id, day = w.split("=")
            event = next((e for e in EVENTS["list"] if e["id"] == id), None)
            if event is None:
                sys.exit(f"there is no event {id}; there are: " + ", ".join(e["id"] for e in EVENTS["list"]))
            running.append(run(event, hours(day)))
        elif "-" in w:
            first = hours(w)
        else:
            days = int(w)
    if first is None:
        first = int(datetime.datetime.now(datetime.timezone.utc).timestamp()) // 3600
    last = first + days * 24

    print(f"game data {DATA['version']}, {show(first)} to {show(last)} UTC\n\nEvents (each is announced {EVENTS['countdownHours']} hours before it begins)")
    for p in calendar(first, last, running):
        print(f"  {show(p['start'])}  to  {show(p['end'])}   rewards until {show(p['claim'])}   lane {p['event']['lane']}   {p['event']['name']}")
    print("\nWhat an event asks and gives")
    for e in EVENTS["list"]:
        goals = [g for s in e["stages"] for g in s["goals"]]
        print(f"  {e['name']}: {len(e['stages'])} {'stage' if len(e['stages']) == 1 else 'stages'}, {len(goals)} goals with {sum(g['points'] for g in goals)} Reward Points; "
              f"the Reward Track has {len(e['track'])} steps up to {e['track'][-1]['points']}")

    length = SEASON["days"] * 24
    print("\nSeasons")
    for n in range(first // length, last // length + 1):
        print(f"  {show(n * length)}  to  {show((n + 1) * length - SEASON['claimDays'] * 24)}   rewards until {show((n + 1) * length)}")
    print("\nMarco Polo stays " + str(MERCHANT["stays"]) + " days, from")
    comes = [d * 24 for d in range(first // 24, last // 24) if d % MERCHANT["every"] == 0]
    for i in range(0, len(comes), 8):
        print("  " + "  ".join(show(h)[:10] for h in comes[i:i + 8]))


if __name__ == "__main__":
    main(sys.argv[1:])
