#!/usr/bin/env python3
"""The languages of Astra beside English. Each one is two files:

    client/Assets/Astra/Resources/texts-de.txt   the words of the app, "key = text"; the keys are those of texts-en.txt
    content/words/de.txt                         the names and descriptions of the game data, "English = German"; nothing behind
                                                 the "=" says that the word stays as it is

In both, "\\s" is a space at which no line may break; in the first one "\\n" begins a new line.

build_content.py makes words-de.json of the second one, for the server and beside astra-content.json; the app brings a copy along, and fetches it from the server only if that has another one, so new names need no new app. What is
missing in a language is shown in English. To add a language, put its first texts into both files; its code has to be one of those in
Texts.Known (client) and GameData.LANGUAGES (server).

    python3 content/languages.py                         # what every language lacks, or has too much; fails if there is anything
    python3 content/languages.py de todo.txt             # writes what German lacks for a translator: number|where it is used|English
    python3 content/languages.py de todo.txt done.txt    # files what the translator has written: number|German, or number|= if it stays
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEXTS = ROOT / "client/Assets/Astra/Resources"
WORDS = ROOT / "content/words"
SERVER = ROOT / "server/core/src/main/resources"
READ = {"name", "text", "info", "bonusInfo", "campaign", "names", "sizes", "of", "title", "study", "says", "greets", "parts"}  # what people read; the same list is in Words.cs
UNSEEN = {"bots"}  # the server sends these names by itself, to everybody alike


def lines(path):
    """The "left = right" lines of a file. A missing file has none."""
    if not path.exists():
        return {}
    pairs = (line.partition("=") for line in path.read_text().splitlines() if "=" in line and not line.startswith("#"))
    return {left.strip(): right.strip() for left, _, right in pairs}


def english(content):
    """Every text of the game data that people read, with the place it was found at first."""
    found = {}

    def walk(x, where):
        for key, value in x.items() if isinstance(x, dict) else [("", v) for v in x]:
            at = f"{where}.{key}".strip(".") if key else where
            if isinstance(value, (dict, list)):
                if at not in UNSEEN:
                    walk(value, at)
            elif isinstance(value, str) and value and at.rpartition(".")[2] in READ:
                found.setdefault(value, at)
    walk(content, "")
    return found


def tables(content):
    """The files for the server, those it is built with and those beside newer game data: path to text. Only what is still used, and differs from English."""
    used = english(content)
    for path in sorted(WORDS.glob("*.txt")):
        said = lines(path)
        text = json.dumps({e: said[e].replace("\\s", "\u00a0") for e in used if said.get(e)}, ensure_ascii=False, indent=0) + "\n"
        for place in SERVER, ROOT / "content", TEXTS:
            yield place / f"words-{path.stem}.json", text


def gaps(text):
    return sorted(set(re.findall(r"\{\d+\}", text)))


def compare(language, used):
    """What a language lacks, as (where, English); and what is wrong in it."""
    ours, app = lines(TEXTS / "texts-en.txt"), lines(TEXTS / f"texts-{language}.txt")
    words = lines(WORDS / f"{language}.txt")
    lacks = [(k, t) for k, t in ours.items() if k not in app] + [(where, e) for e, where in used.items() if e not in words]
    wrong = [f"{k}: gaps {gaps(app[k])} instead of {gaps(t)}" for k, t in ours.items() if k in app and gaps(app[k]) != gaps(t)]
    wrong += [f"{e}: gaps {gaps(words[e])} instead of {gaps(e)}" for e in used if words.get(e) and gaps(words[e]) != gaps(e)]
    wrong += [f"{k}: a \\ that means nothing" for k, t in {**app, **words}.items() if re.search(r"\\(?!s)" if k in words else r"\\(?![sn])", t)]
    wrong += [f"{k}: no such text any more" for k in app if k not in ours] + [f"{e}: no such name any more" for e in words if e not in used]
    return lacks, wrong


def file(language, todo, done, used):
    """Puts a translator's lines into both files, in the order of the English ones."""
    asked = dict(line.split("|", 1) for line in todo.read_text().splitlines() if "|" in line)
    said = dict(line.split("|", 1) for line in done.read_text().splitlines() if "|" in line)
    unknown, unanswered = sorted(set(said) - set(asked)), sorted(set(asked) - set(said), key=int)
    if unknown:
        sys.exit("never asked for: " + ", ".join(unknown[:20]))
    ours, app, words = lines(TEXTS / "texts-en.txt"), lines(TEXTS / f"texts-{language}.txt"), lines(WORDS / f"{language}.txt")
    for number, text in said.items():
        where, source = asked[number].split("|", 1)
        text = text.strip()
        if where in ours:
            app[where] = source if text == "=" else text
        else:
            words[source] = "" if text == "=" or text == source else text
    (TEXTS / f"texts-{language}.txt").write_text(
        "# The keys are those of texts-en.txt. See content/languages.py.\n" + "".join(f"{k} = {app[k]}\n" for k in ours if k in app))
    WORDS.mkdir(exist_ok=True)
    (WORDS / f"{language}.txt").write_text(
        "# English = translation; nothing behind the \"=\" says that the word stays as it is. See content/languages.py.\n"
        + "".join(f"{e} = {words[e]}".rstrip() + "\n" for e in used if e in words))
    print(f"{len(said)} texts filed, {len(unanswered)} not translated" + (": " + ", ".join(unanswered[:20]) if unanswered else ""))


def main(arguments):
    used = english(json.loads((ROOT / "content/astra-content.json").read_text()))
    if arguments:
        language, todo = arguments[0], pathlib.Path(arguments[1])
        if len(arguments) > 2:
            return file(language, todo, pathlib.Path(arguments[2]), used)
        lacks, _ = compare(language, used)
        todo.write_text("".join(f"{i}|{where}|{text}\n" for i, (where, text) in enumerate(lacks, 1)))
        return print(f"{len(lacks)} texts to translate, {sum(len(t) for _, t in lacks)} characters")
    known = sorted({p.stem.partition("-")[2] for p in TEXTS.glob("texts-*.txt")} - {"en"} | {p.stem for p in WORDS.glob("*.txt")})
    bad = []
    for language in known:
        lacks, wrong = compare(language, used)
        bad += [f"{language}: {where} is not translated: {text}" for where, text in lacks] + [f"{language}: {w}" for w in wrong]
    if bad:
        sys.exit("\n".join(bad[:60]) + (f"\nand {len(bad) - 60} more" if len(bad) > 60 else ""))
    print(f"{len(known) + 1} languages: en " + " ".join(known))


if __name__ == "__main__":
    main(sys.argv[1:])
