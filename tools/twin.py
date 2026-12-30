#!/usr/bin/env python3
"""Writes the client's copy of the rules and of the battle (C#) from the server's (Java), line by line.

The server decides, the client predicts; both must come to the same result to the last digit. So there is one
source, the Java files named in TWINS, and nobody edits the C# files made of them. The golden tests run both.
The Java side keeps to what this script understands: plain loops, no streams, one name per method for one thing,
no local variable that hides another one of the same method. What it gets wrong, the C# compiler refuses.

    python3 tools/twin.py            # write
    python3 tools/twin.py --check    # fail if a C# file is not what its Java file says
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
JAVA = ROOT / "server/core/src/main/java/com/astra"
SHARP = ROOT / "client/Assets/Astra/Core"
TWINS = {  # folder and namespace of the C# files; what is not named here is written by hand in both languages (Rng), or belongs to the server alone
    "Rules": ["content/Content", "rules/Village", "rules/VillageRules", "rules/Growth", "rules/Council", "rules/Museum", "rules/Laws", "rules/Goods", "rules/Voyages", "rules/WarBase", "rules/Daily", "rules/Glory",
              "rules/Command", "rules/Land", "rules/Haste", "rules/Depot", "rules/Emissary", "rules/Achievements", "rules/Agenda", "rules/Advisor", "rules/EventBuildings", "rules/Manufactory", "rules/Wonders"],
    "Sim": ["sim/Battle", "sim/BattleEvent", "sim/BattleEventKind", "sim/BattleRecord", "sim/BattleResult", "sim/Grid", "sim/Order"],
}
OTHERS = {"Rules": "rules/Action.java", "Sim": "sim/Rng.java"}  # written by hand in both, but the others use it
SPECIAL = {  # what the two languages do in their own way
    ("Content", "load"): '''public static Content Parse(string json) {
    Content c = Newtonsoft.Json.JsonConvert.DeserializeObject<Content>(json);
    c.Index();
    return c;
}''',
    ("Content", "loadBundled"): "",
    ("Battle", "hex"): '''public static string Hex(long value) {
    return ((ulong)value).ToString("x16");
}''',
    ("Battle", "fallen"): "",
    ("Battle", "survivors"): "",
    ("Village", "numbers"): '''private static void Numbers<T>(StringBuilder s, SortedDictionary<string, T> map) {
    foreach (KeyValuePair<string, T> e in map) {
        s.Append(e.Key).Append('=').Append(e.Value).Append(',');
    }
    s.Append('|');
}''',
}
LIBRARY = dict(add="Add", contains="Contains", containsKey="ContainsKey", append="Append", toString="ToString", putAll="PutAll", clear="Clear",
               max="Max", min="Min", abs="Abs", startsWith="StartsWith", substring="Substring", indexOf="IndexOf")
SCALAR = {"int", "long", "boolean", "String"}


def hide(text):
    """Texts and comments are taken out before anything is changed, and put back afterwards."""
    kept = []

    def keep(m):
        kept.append(m.group(0))
        return f"\x01{len(kept) - 1}\x02"
    return re.sub(r'/\*.*?\*/|//[^\n]*|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', keep, text, flags=re.S), kept


def summary(comment):
    words = re.sub(r"^/\*\*\s*(\* ?)?|\s*\*/$", "", comment)
    words = re.sub(r"\n[ \t]*\* ?", "\n/// ", words).replace("<p>", "")
    words = re.sub(r"\{@code ([^}]*)\}", r"\1", words)
    words = re.sub(r"\{@link #?([^}]*)\}", lambda m: m.group(1)[0].upper() + m.group(1)[1:], words)
    return "/// <summary>" + words + "</summary>"


def closing(s, i, step=1):
    """The bracket that belongs to the one at i."""
    pairs = {"(": ")", "[": "]", "{": "}"} if step > 0 else {")": "(", "]": "[", "}": "{"}
    a, b, depth = s[i], pairs[s[i]], 0
    while True:
        depth += (s[i] == a) - (s[i] == b)
        if depth == 0:
            return i
        i += step


def head(s, dot):
    """Where the expression in front of this dot begins."""
    i = dot
    while i > 0:
        c = s[i - 1]
        if c in ")]":
            i = closing(s, i - 1, -1)
        elif c.isalnum() or c in "_.\x01\x02":
            i -= 1
        else:
            break
    return i


class Types:
    """What the names in the Java files stand for: fields, parameters, locals and the results of methods."""

    def __init__(self, paths):
        self.of, self.content, self.methods = {}, {}, set()
        for path in paths:
            code, _ = hide(path.read_text())
            for t, name in re.findall(r"\b((?:Map\.Entry|Village\.\w+|Content\.\w+|\w+)(?:<[^;(){}=]*?>)?(?:\[\])?) (\w+)(?= ?[;=,):(])", code):
                if t not in ("return", "new", "else", "case", "throw", "package", "import"):
                    (self.content if path.stem == "Content" else self.of).setdefault(name, set()).add(t)
            for name in re.findall(r"^\s+(?:(?:public|private|static|final) )*[\w.<>\[\], ?]+ (\w+)\([^;{]*\) \{", code, re.M):
                if name not in ("if", "for", "while", "switch", "catch"):
                    self.methods.add(name)

    def types(self, expression, name):
        """The game data and a town use some names for different things; which one is meant shows at the start of the expression."""
        data = expression.split(".")[0] in ("content", "def", "rules", "d", "u", "s", "lv")
        first, second = (self.content, self.of) if data else (self.of, self.content)
        return first.get(name) or second.get(name) or set()

    def kind(self, expression):
        last = re.sub(r"\([^()]*(?:\([^()]*(?:\([^()]*\)[^()]*)*\)[^()]*)*\)", "()", expression).split(".")[-1]
        name = re.sub(r"\W.*", "", last)
        if name in ("getKey", "keySet"):
            return "string"
        found = self.types(expression, name)
        maps = [t for t in found if re.match(r"(Tree|Hash)?Map\b", t)]
        if "[" in last or "get()" in last:
            return "item"
        return "map" if maps else "string" if "String" in found and len(found) == 1 else "string" if "String" in found and not any("List" in t or "Set" in t for t in found) else "list"

    def number(self, name):
        return name.lstrip("-").isdigit() or self.types(name, name.split(".")[-1]) == {"int"}


def sharp_type(s):
    s = re.sub(r"\bMap\.Entry<", "KeyValuePair<", s)
    s = re.sub(r"\bTreeMap<Integer, Integer>", "Spots", s)
    for _ in range(3):
        s = re.sub(r"\b(?:TreeMap|HashMap|Map)<String, Long>", "Bag", s)
        s = re.sub(r"\b(?:TreeMap|HashMap|Map)<String, Integer>", "Tally", s)
        s = re.sub(r"\bHashMap<String, ([\w.]+)>", r"Index<\1>", s)
        s = re.sub(r"\b(?:TreeMap|Map)<String, ([\w.]+(?:<[\w.]+>)?)>", r"Book<\1>", s)
    s = s.replace("TreeSet<String>", "Names").replace("TreeSet<Integer>", "SortedSet<int>")
    s = re.sub(r"\bInteger\.MAX_VALUE", "int.MaxValue", s)
    s = re.sub(r"\bLong\.MAX_VALUE", "long.MaxValue", s)
    s = re.sub(r"(?<=<)Integer\b|\bInteger(?=>)", "int", s)
    s = re.sub(r"(?<=<)Long\b|\bLong(?=>)", "long", s)
    s = re.sub(r"\bString\b", "string", s)
    s = re.sub(r"\bboolean\b", "bool", s)
    s = re.sub(r"(?<![\w.])Action\b", "PlayerAction", s)
    return re.sub(r"\bRunnable\b", "Action", s)


def calls(s, types):
    """Rewrites .name(arguments) from the inside out."""
    i = 0
    while True:
        m = re.compile(r"\.(\w+)\(").search(s, i)
        if not m:
            return s
        name, start = m.group(1), m.end() - 1
        end = closing(s, start)
        inner = calls(s[start + 1:end], types)
        at = head(s, m.start())
        owner = s[at:m.start()]
        new = None
        if name == "equals":
            no = at > 0 and s[at - 1] == "!"
            new, at = f"{owner} {'!=' if no else '=='} {inner}", at - no
        elif name == "isEmpty":
            no = at > 0 and s[at - 1] == "!"
            if types.kind(owner) == "string":
                new = f"{owner} {'!=' if no else '=='} \x03"
            else:
                new = f"{owner}.Count {'>' if no else '=='} 0"
            at -= no
        elif name == "size" and not inner:
            new = f"{owner}.Count"
        elif name in ("values", "keySet") and not inner:
            new = f"{owner}.{'Values' if name == 'values' else 'Keys'}"
        elif name == "entrySet":
            new = owner
        elif name in ("getKey", "getValue"):
            new = f"{owner}.{name[3:]}"
        elif name == "get":
            new = f"{owner}.Get({inner})" if types.kind(owner) == "map" else f"{owner}[{inner}]"
        elif name in ("put", "set"):
            cut, depth = 0, 0
            for k, c in enumerate(inner):
                depth += (c in "([") - (c in ")]")
                if c == "," and depth == 0:
                    cut = k
                    break
            new = f"{owner}[{inner[:cut]}] = {inner[cut + 1:].strip()}"
        elif name == "merge":
            new = f"{owner}.Plus({re.sub(r', (Integer|Long)::sum$', '', inner)})"
        elif name == "getOrDefault":
            new = f"{owner}.Or({re.sub(r', 0L$', ', 0', inner)})"
        elif name == "computeIfAbsent":
            new = f"{owner}.OrNew({re.sub(r', [a-z]+ -> ', ', () => ', inner)})"
        elif name == "remove":
            new = f"{owner}.Remove{'At' if types.kind(owner) == 'list' and types.number(inner) else ''}({inner})"
        elif name == "addAll":
            new = f"{owner}.{'UnionWith' if any('Set' in t for t in types.types(owner, owner.split('.')[-1])) else 'AddRange'}({inner})"
        elif name == "floorDiv" and owner == "Math":
            new = f"Whole.FloorDiv({inner})"
        elif name == "join" and owner in ("String", "string"):
            new = f"string.Join({inner})"
        elif name in LIBRARY and name not in types.methods or owner == "Math":
            new = f"{owner}.{LIBRARY.get(name, name)}({inner})"
        elif name in types.methods:
            new = f"{owner}.{name[0].upper() + name[1:]}({inner})"
        else:
            new = f"{owner}.{name}({inner})"
        s = s[:at] + new + s[end + 1:]
        i = at + len(new) if name not in ("equals",) else at + len(owner)


def translate(path, types, group):
    source = path.read_text()
    code, kept = hide(source)
    name = path.stem
    code = re.sub(r"^(package|import) .*\n", "", code, flags=re.M).strip()
    for (owner, method), text in SPECIAL.items():
        if owner == name:
            m = re.search(r"\n    [^\n;]*\b" + method + r"\([^;{]*\) \{", code)
            end = closing(code, code.index("{", m.start()))
            before = code[:m.start()]
            if not text:
                before = re.sub(r"\n+(    \x01\d+\x02)?$", "\n", before)
            code = before + "".join("\n    " + x if x else "\n" for x in text.replace('"', "\x04").split("\n") if text) + code[end + 1:]
    # declarations
    code = re.sub(r"\bpublic (static )?final class\b", "public sealed class", code)
    code = re.sub(r"\bstatic final class\b", "internal sealed class", code)
    code = re.sub(r"\bstatic final (int|long|String|boolean) (?=[A-Z_]+ =)", r"const \1 ", code)
    code = re.sub(r"^(\s+)const ", r"\1internal const ", code, flags=re.M)
    code = re.sub(r"\bfinal (?=[\w.<>\[\], ]+ \w+( =|;))", "readonly ", code)
    code = re.sub(r"^    (?!public|private|internal|protected|static|\}|\x01|return|throw)((?:[\w.<>\[\]]+(?:, \w+>)? )?\w+\([^;{]*\) \{)", r"    internal \1", code, flags=re.M)
    code = re.sub(r"^    static (?=[\w.<>\[\]]+ \w+\()", "    internal static ", code, flags=re.M)
    code = re.sub(r"for \((?:final )?([\w.<>\[\], ]+?) (\w+) : ", r"foreach (\1 \2 in ", code)
    code = re.sub(r"foreach \((\w+) (\w+) in new ArrayList<>\(", r"foreach (\1 \2 in new List<\1>(", code)
    code = re.sub(r"\(([\w.]+) >>> (\d+)\)", r"((long)((ulong)\1 >> \2))", code)
    code = re.sub(r"\b(\w+)\.run\(\)", r"\1()", code)
    code = re.sub(r"\.length\b(?!\()", ".Length", code)
    code = calls(code, types)
    # methods called without an owner, and their declarations
    code = re.sub(r"(?<![\w.])(?!(?:if|for|foreach|while|switch|return|new|catch|lock)\b)([a-z]\w*)\(",
                  lambda m: (m.group(1)[0].upper() + m.group(1)[1:] if m.group(1) in types.methods else m.group(1)) + "(", code)
    code = sharp_type(code)
    code = re.sub(r"\bnew TreeMap<>\((?=[^)])", "new Bag().With(", code)
    code = re.sub(r"\bnew (?:TreeMap|ArrayList|TreeSet|HashMap)<>\(", "new(", code)
    code = re.sub(r"(\([\w ,]*\)|\b\w+) -> ", r"\1 => ", code)
    code = re.sub(r"\((int|long)\) (?=[\w(])", r"(\1)", code)
    code = code.replace("\x03", '""').replace("\x04", '"').replace("new IllegalArgumentException(", "new ArgumentException(")

    def back(m):
        text = kept[int(m.group(1))]
        return summary(text) if text.startswith("/**") else text
    code = re.sub(r"\x01(\d+)\x02", back, code)
    lines = []
    indent = ""
    for l in code.split("\n"):
        if l.startswith("/// ") and lines:  # the later lines of a summary stand under its first one
            l = indent + l
        else:
            indent = l[:len(l) - len(l.lstrip())]
        lines.append(("    " + l).rstrip())
    uses = "using System;\nusing System.Collections.Generic;\n" + ("using System.Text;\n" if "StringBuilder" in code else "") \
        + ("using static Astra.Rules.Content;\n" if "import com.astra.content.Content." in source else "")
    return f"// Written by tools/twin.py from {path.relative_to(ROOT)}. Change that file, not this one.\n{uses}\nnamespace Astra.{group}\n{{\n" + "\n".join(lines) + "\n}\n"


def main():
    stale, count = [], 0
    for group, names in TWINS.items():
        paths = [JAVA / (t + ".java") for t in names]
        types = Types(paths + [JAVA / OTHERS[group]])
        for p in paths:
            count += 1
            target, text = SHARP / group / (p.stem + ".cs"), translate(p, types, group)
            if target.exists() and target.read_text() == text:
                continue
            stale.append(p.stem)
            if "--check" not in sys.argv:
                target.write_text(text)
    if "--check" in sys.argv and stale:
        sys.exit("stale, run tools/twin.py: " + ", ".join(stale))
    print(f"twins: {count} files, {len(stale)} written" if "--check" not in sys.argv else f"twins: {count} files agree")


if __name__ == "__main__":
    main()
