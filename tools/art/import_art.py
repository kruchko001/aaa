#!/usr/bin/env python3
"""
Takes the pictures and sounds named in looks.py out of ccc-assets and packs them for the client.

    tools/art/import_art.py [--fights | --outlines] [path to the folder that holds ccc-assets, ccc-research-results and RESEARCH-1229-ASSETS.zip]

Writes client/Assets/Astra/Bundled (the sheets and the sounds, which AstraBuild puts into bundles) and Resources/art.json (the list that says what is where).
The pack itself is only read. With --fights the pictures stay as they are, and only the sounds and the lists of who fights with what are written: seconds instead of minutes.
With --outlines only the list of where a finger hits a building is made anew, from the sheets that are there.
Needs numpy, Pillow and ffmpeg. The same input gives the same output.
"""
import base64, csv, functools, glob, json, os, re, shutil, subprocess, sys, zipfile
import numpy as np
from concurrent.futures import ProcessPoolExecutor, ThreadPoolExecutor
from PIL import Image
import artifacts, looks, windows
from pack import HERE, PACK, X, doubled, enlarged, large, soft, ui

META = X + 'ccc-assets/metadata/'
OUT = next((a[6:] for a in sys.argv[1:] if a.startswith('--out=')), os.path.join(HERE, '../../client/Assets/Astra/'))
TILE = 112.0                    # width of one tile in the pack's pictures; it is 84 high: the camera looks down asin(84/112)
SHEET, PAD, ICON, HOUSE = 4096, 4, 144, 216
WIDE = 1.25  # ground up to so many times the building's width belongs to its picture in windows
WORKERS = min(8, os.cpu_count() or 1)


# ------------------------------------------------------------------ reading the pack

@functools.lru_cache(None)
def collections(bundle):
    found = {}
    for f in sorted(glob.glob(META + bundle + '*.json')):
        if f.endswith('_animation.json'): continue
        with open(f) as h: d = json.load(h)
        if isinstance(d, dict) and d.get('sprites') and d.get('texture'):
            for s in d['sprites']:
                if s.get('positions'): found.setdefault(s['name'], (os.path.basename(f), d['texture'], s, d['shader']))
    return found


@functools.lru_cache(None)
def index():
    """Sprite name -> bundle, for the names that looks.py uses."""
    wanted = {n for look in looks.BUILDINGS.values() for l in look['levels'] for n in (l['ground'], *(l.get(m) for m in MORE), *l['body']) if n}
    wanted |= {n for closed, open in looks.GATES for side in 'lr' for n in looks.halves(closed + open, side)}
    wanted |= {f'Wall_{p}_{w}' for w in looks.WALLS for p in ('Post', 'Left', 'Right', 'Corner')}
    wanted |= {n for _, names in (*looks.SCENES.values(), *looks.THINGS.values()) for n in names} | {n for all in looks.STATES.values() for n, _ in all} | {n for road in looks.ROADS for n in road if n not in looks.CUTS}
    wanted |= {f'{l["top"]}_{d}' for look in looks.BUILDINGS.values() for l in look['levels'] if l['top'] for d in TURNS}
    where = {}
    for f in sorted(glob.glob(META + '*.json')):
        if f.endswith('_animation.json') or len(where) == len(wanted): continue
        with open(f) as h: text = h.read()
        if '"positions"' not in text: continue
        for n in wanted - where.keys():
            if f'"{n}"' in text and n in collections(os.path.basename(f)[:32]): where[n] = os.path.basename(f)[:32]
    if wanted - where.keys(): sys.exit(f'not in the pack: {sorted(wanted - where.keys())}')
    return where


TURNS = ('1N', '2', '3NW', '4', '5W', '6', '7SW', '8', '9S')
MORE = ('sprung', 'rest', 'ripe', 'behind')


@functools.lru_cache(12)
def texture(meta, name):
    at = int(meta[33:36])
    files = [f for f in glob.glob(f'{X}ccc-assets/textures/combined/{meta[:32]}_*_{name}_RGBA.png') if re.match(r'\d+_', os.path.basename(f)[33:])]
    if not files: sys.exit(f'no texture {name} for {meta}')
    best = min(files, key=lambda f: abs(int(os.path.basename(f)[33:].split('_')[0]) - at))
    return np.asarray(Image.open(best).convert('RGBA')).astype(np.float32)[..., [2, 1, 0, 3]]  # stored with red and blue swapped


@functools.lru_cache(None)
def sprite(bundle, name):
    """Puts a diced picture together again. Returns it with the place of its lower left corner, seen from its pivot, and with its cloth, if it has any."""
    meta, tex, s, shader = collections(bundle)[name]
    P, U = np.array(s['positions'], float)[:, :2], np.array(s['uvs'], float)
    x0, y0 = np.floor(P.min(0) + .01)
    x1, y1 = np.ceil(P.max(0) - .01)
    w, h = int(x1 - x0), int(y1 - y0)
    out = sharper(name, w, h, lambda: assembled(P, U, texture(meta, tex), x0, y0, w, h))
    share = np.zeros((h, w), np.float32)
    if dyed(out[..., 3], shader):
        share = np.clip((out[..., 3] - (FULL + 8)) / (247 - FULL), 0, 1)
        out[..., 3] = np.minimum(out[..., 3] * 255 / FULL, 255)
    elif 'Premul' in shader:  # its colours are multiplied by the opacity already; what is faint in there is shadow, and stays as dark as it is
        solid = np.maximum(out[..., 3:], 1)
        out[..., :3] *= 1 + (255 / solid - 1) * np.clip((solid - 60) / 60, 0, 1)
    im = Image.fromarray(np.clip(out + .5, 0, 255).astype(np.uint8), 'RGBA')
    return im, float(x0), float(y0), *([cloth(share, im)] if share.max() > .1 else [])


def assembled(P, U, T, x0, y0, w, h):
    """From the pieces on the sheet of the small pictures, grown to the size at which it is shown."""
    H, W = T.shape[:2]
    out = np.zeros((h, w, 4), np.float32)
    for q in range(0, len(P), 4):
        p, u = P[q:q + 4], U[q:q + 4]
        e, f = p[1] - p[0], p[2] - p[0]
        det = e[0] * f[1] - e[1] * f[0]
        if abs(det) < 1e-6: continue
        (lx, ly), (hx, hy) = p.min(0), p.max(0)
        xs = np.arange(int(np.floor(lx - x0 + .499)), int(np.ceil(hx - x0 - .499)) + 1)
        ys = np.arange(int(np.floor(ly - y0 + .499)), int(np.ceil(hy - y0 - .499)) + 1)
        gx, gy = np.meshgrid(xs, ys)
        dx, dy = gx + .5 + x0 - p[0][0], gy + .5 + y0 - p[0][1]
        a, b = (dx * f[1] - dy * f[0]) / det, (e[0] * dy - e[1] * dx) / det
        ok = (a >= -1e-3) & (a <= 1.001) & (b >= -1e-3) & (b <= 1.001) & (gx >= 0) & (gx < w) & (gy >= 0) & (gy < h)
        uv = u[0] + a[..., None] * (u[1] - u[0]) + b[..., None] * (u[2] - u[0])
        tx, ty = np.clip(uv[..., 0] * W - .5, 0, W - 1), np.clip(uv[..., 1] * H - .5, 0, H - 1)
        ix, iy = np.floor(tx).astype(int), np.floor(ty).astype(int)
        fx, fy = np.round(tx - ix, 1)[..., None], np.round(ty - iy, 1)[..., None]
        jx, jy = np.minimum(ix + 1, W - 1), np.minimum(iy + 1, H - 1)
        v = (T[iy, ix] * (1 - fx) + T[iy, jx] * fx) * (1 - fy) + (T[jy, ix] * (1 - fx) + T[jy, jx] * fx) * fy
        out[(h - 1 - gy)[ok], gx[ok]] = v[ok]
    return out


NEAR = 45  # the same picture drawn finer differs by less than this, in steps of 255; thin things differ most


def sharper(name, w, h, grown):
    """The pack stores buildings at half their size. Where the research has the large picture, that takes the place of the one that is grown from the small one."""
    if sum(at == (w, h) for at, _ in enlarged().get(name, ())) == 1: return seamless(large(name, (w, h), lambda im: 0)[1])  # all of these were compared on 2026-12-29: each shows the same
    small = grown()
    def like(im):  # one of them may have its cloth marked and the other one not, so what counts is where there is something at all
        here, there = im[..., 3] > 150, small[..., 3] > 150
        both = here & there
        return (here ^ there).mean() * 255 + (np.abs(im[..., :3] - small[..., :3])[both].mean() if both.any() else 0)
    found = large(name, (small.shape[1], small.shape[0]), like)
    return seamless(found[1]) if found and found[0] < NEAR else small


def seamless(im):
    """Where two pieces of a large picture overlap, their shadow was laid down twice: a dark line, one or two points wide."""
    alpha, dark = im[..., 3].copy(), im[..., :3].max(2) < 90
    size = im.shape[:2]
    for axis in (0, 1, 0, 1):
        for back, ahead in ((1, 1), (1, 2), (2, 1)):
            a, b = np.roll(alpha, back, axis), np.roll(alpha, -ahead, axis)
            line = dark & (a > 30) & (a < 185) & (np.abs(a - b) < 14) & (alpha > np.maximum(a, b) + 12) & np.roll(dark, back, axis) & np.roll(dark, -ahead, axis)
            at = np.nonzero(line)
            if not len(at[0]): continue
            one, other = ([(c + step * (i == axis)) % size[i] for i, c in enumerate(at)] for step in (-back, ahead))
            im[at] = (im[tuple(one)] + im[tuple(other)]) / 2
            alpha[at] = im[at][:, 3]
    return im


# In the pack's pictures of people, machines and many buildings an opacity of 200 means that nothing shines through, and what is above it
# is cloth: it is painted in greys, and the game gives it the colour of its side. The cloth goes through all that follows as a picture of
# its own, as light as the share of cloth and as opaque as the picture it belongs to. On the sheets of the world it is written as in the pack.
FULL = 200


def dyed(opacity, shader):
    """The shader tells it. Some pictures lie under another one and are painted like that all the same: of the others hardly a point has this opacity."""
    return 'TeamColor' in shader or ((opacity > FULL - 5) & (opacity < FULL + 8)).sum() > .3 * (opacity > 100).sum() > 0


def cloth(share, im):
    grey = np.clip(share * 255 + .5, 0, 255).astype(np.uint8)
    return Image.fromarray(np.dstack([grey, grey, grey, np.asarray(im.getchannel('A'))]), 'RGBA')


def worn(part, colour):
    """The picture with its cloth in this colour."""
    im, _, _, *cloths = part
    if not cloths: return im
    a, share = np.asarray(im).astype(np.float32).copy(), np.asarray(cloths[0]).astype(np.float32)[..., :1] / 255
    a[..., :3] *= 1 + share * (np.array(colour, np.float32) - 1)
    return Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGBA')


def folded(part):
    """The picture with its cloth in its opacity, for the sheets of the world. Its soft rim cannot say that it is cloth, so it is painted dark: else it would shine white."""
    im, _, _, *cloths = part
    a = np.asarray(im).astype(np.float32).copy()
    share = np.asarray(cloths[0]).astype(np.float32)[..., 0] / 255 if cloths else np.zeros(a.shape[:2], np.float32)
    told = share * np.clip(a[..., 3] / 255 * 4 - 3, 0, 1)
    a[..., :3] *= (1 - .55 * (share - told))[..., None]
    a[..., 3] = a[..., 3] * FULL / 255 + told * (255 - FULL)
    return Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGBA')


# ------------------------------------------------------------------ working on pictures: (image, left, bottom)

def clean(part, least=150, cell=4):
    """A few pictures carry specks from a neighbour in their texture, far away from the building: they would make it look small."""
    im, x, y, *cloths = part
    a = np.asarray(im.getchannel('A')) > 3
    h, w = -(-a.shape[0] // cell), -(-a.shape[1] // cell)
    counts = np.pad(a, ((0, h * cell - a.shape[0]), (0, w * cell - a.shape[1]))).reshape(h, cell, w, cell).sum((1, 3))
    left, specks = {(r, c) for r, c in zip(*np.nonzero(counts))}, []
    while left:
        todo, group = [left.pop()], []
        while todo:
            r, c = todo.pop()
            group.append((r, c))
            for near in ((r + i, c + j) for i in (-1, 0, 1) for j in (-1, 0, 1)):
                if near in left:
                    left.remove(near)
                    todo.append(near)
        if sum(counts[g] for g in group) < least: specks += group
    if not specks: return part
    def without(im):
        out = np.array(im)
        for r, c in specks: out[r * cell:(r + 1) * cell, c * cell:(c + 1) * cell] = 0
        return Image.fromarray(out, 'RGBA')
    return without(im), x, y, *map(without, cloths)


# what counts as a letter, by the colour it has
INK = {'yellow': lambda r, g, b: (r > 140) & (g > 95) & (b < 130) & (r - b > 55),
       'red': lambda r, g, b: (r > 95) & (r - np.maximum(g, b) > 45),
       'dull red': lambda r, g, b: (r > 70) & (r - g > 14) & (r - b > -10),
       'dark red': lambda r, g, b: (r > 60) & (r - np.maximum(g, b) > 12) & (r + g + b < 330),
       'blue': lambda r, g, b: (b > 170) & (b - r > 70) & (g > 95),
       'deep blue': lambda r, g, b: (b > 105) & (b - r > 42) & (b - g > 8),
       'white': lambda r, g, b: np.minimum(np.minimum(r, g), b) > 118,
       'all': lambda r, g, b: r >= 0}


# how the lines of a wall run in the picture, by the side it faces
RUNS = {'right': (4 / 5, -3 / 5), 'left': (4 / 5, 3 / 5), 'round': (1, 0)}


def wiped(part, places):
    """
    Paints over letters: every point gets the colours that lie to both sides of the letters on the same line of the wall.
    A place: a box, the colour of the letters, how wide their rims are, the side the wall faces.
    """
    im, x, y, *cloths = trimmed(part)
    a = np.array(im).astype(np.float32)
    for (x0, y0, x1, y1), ink, rim, faces in places:
        letters = np.zeros(a.shape[:2], bool)
        letters[y0:y1, x0:x1] = INK[ink](*(a[y0:y1, x0:x1, i] for i in range(3)))
        for _ in range(rim):
            wide = np.pad(letters, 1)
            letters = wide[1:-1, 1:-1] | wide[:-2, 1:-1] | wide[2:, 1:-1] | wide[1:-1, :-2] | wide[1:-1, 2:]
        letters &= a[..., 3] > 200
        dx, dy = RUNS[faces]
        new = {}
        for r, c in zip(*np.nonzero(letters)):
            ends = []
            for way in (-1, 1):
                for step in range(1, 90):
                    q, p = r + way * step * dy, c + way * step * dx
                    j, i = int(round(q)), int(round(p))
                    if not (0 <= j < a.shape[0] and 0 <= i < a.shape[1]) or a[j, i, 3] <= 200: break
                    if not letters[j, i]:
                        ends.append((1 / step, a[j, i, :3]))
                        break
            if ends: new[r, c] = sum(w * v for w, v in ends) / sum(w for w, _ in ends)
        for (r, c), v in new.items(): a[r, c, :3] = v
    return Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGBA'), x, y, *cloths


def cut(name):
    """A piece of road that is taken by its measured place. The picture is stored upside down and at half its size."""
    meta, tex, s, _ = collections(looks.ROAD_SHEET)[name]
    x0, y0, x1, y1, *lies = looks.CUTS[name]
    im = Image.fromarray(texture(meta, tex)[y0:y1, x0:x1].astype(np.uint8), 'RGBA')
    im = clean((im, 0, 0), 250, 2)[0]
    im = im.transpose(Image.TRANSPOSE) if lies else im.transpose(Image.FLIP_TOP_BOTTOM)
    if lies: im = im.transpose(Image.FLIP_TOP_BOTTOM)
    im = trimmed((im, 0, 0))[0]
    P = np.array(s['positions'], float)[:, :2]  # the largest part of the piece tells where it belongs
    at = max(range(0, len(P), 4), key=lambda q: np.prod(np.ptp(P[q:q + 4], 0)))
    low, high = P[at:at + 4].min(0), P[at:at + 4].max(0)
    size = im.width * 2, im.height * 2
    if max(abs(size[i] - (high - low)[i]) for i in (0, 1)) > 16: sys.exit(f'{name} is {size}, expected {high - low}')
    return soft(im, size), float((low + high)[0] - size[0]) / 2, float((low + high)[1] - size[1]) / 2


def scaled(part, k):
    im, x, y, *cloths = part
    size = max(1, round(im.width * k)), max(1, round(im.height * k))
    return trimmed((soft(im, size), x * k, y * k, *(soft(c, size) for c in cloths)))


def trimmed(part):
    im, x, y, *cloths = part
    box = im.getchannel('A').point(lambda v: 255 if v > 3 else 0).getbbox() or (0, 0, 1, 1)
    return im.crop(box), x + box[0], y + im.height - box[3], *(c.crop(box) for c in cloths)


def together(parts):
    left, low = min(p[1] for p in parts), min(p[2] for p in parts)
    right, high = max(p[1] + p[0].width for p in parts), max(p[2] + p[0].height for p in parts)
    def one(pictures):
        im = Image.new('RGBA', (int(np.ceil(right - left)), int(np.ceil(high - low))))
        for i, (_, x, y, *_) in zip(pictures, parts): im.alpha_composite(i, (round(x - left), max(0, round(high - y - i.height))))
        return im
    im = one([p[0] for p in parts])
    return im, left, high - im.height, *([one([p[3] if len(p) > 3 else cloth(np.zeros(p[0].size[::-1]), p[0]) for p in parts])] if any(len(p) > 3 for p in parts) else [])


def icon(part, grow=1.6, tight=False, most=ICON):
    """In the middle of a square. A tight one is no larger than the picture needs: a small sign fills its place too. Cloth has one's own colour."""
    im = worn(part, looks.SIDES['own'])
    k = min(grow * most / ICON, (most - 6) / max(im.size))
    im = soft(im, (max(1, round(im.width * k)), max(1, round(im.height * k))))
    side = max(im.size) + 6 if tight else most
    out = Image.new('RGBA', (side, side))
    out.alpha_composite(im, ((side - im.width) // 2, (side - im.height) // 2))
    return out, 0, 0


# ------------------------------------------------------------------ packing

# A group is what one bundle holds: pictures that are needed at the same time. What stands in the world has a folder of its own, for a weak phone shows it in half its size.
#   town            what every town may need: trees, scaffolds, rubble, buildings that look the same in all ages
#   town3           buildings of the ages 10 to 12;  town3-ne the same, but only for the nations that build in this style
#   wonder-tikal    one Wonder;  units3-archer one kind of troops in the ages 10 to 12;  folk-m the citizens of one part of the world;  animals what lives in the land
#   signs, menu, menu3-town, menu3-army  what windows show of all this;  fx, books, masters, museum, people, windows and one for every background
WORLD = 'town', 'wonder', 'units', 'folk', 'animals'
EVERYWHERE = 4  # a picture that is used in so many of the six parts of the ages lies in "town" once; otherwise in each of those parts, so that none of them needs another one


class Packer:
    def __init__(self):
        self.parts, self.known, self.wanted = [], {}, {}

    def add(self, group, part):
        key = part[0].size, part[0].tobytes(), round(part[1], 2), round(part[2], 2), *(c.tobytes() for c in part[3:])
        if (group, key) not in self.known:
            self.known[group, key] = len(self.parts)
            self.parts.append((group, part))
            self.wanted.setdefault(key, set()).add(group)
        return self.known[group, key]

    def home(self, group, key):
        """Where a picture of buildings really goes: what all styles of an age share lies there once, and so does what nearly all ages share."""
        if not re.match(r'town\d', group): return group
        others = {g for g in self.wanted[key] if g.startswith('town')}
        if 'town' in others or len({g[:5] for g in others}) >= EVERYWHERE: return 'town'
        return group[:5] if len([g for g in others if g[:5] == group[:5]]) > 1 else group

    def write(self, folder):
        frames, sheets, placed, twins, files = [None] * len(self.parts), [], {}, {}, ThreadPoolExecutor(WORKERS)
        saved = []
        for (group, key), i in self.known.items():
            where = self.home(group, key), key
            if where in placed: twins[i] = placed[where]
            else:
                placed[where] = i
                self.parts[i] = where[0], self.parts[i][1]
        for group in sorted({g for i, (g, _) in enumerate(self.parts) if i not in twins}):
            mine = sorted((i for i, p in enumerate(self.parts) if p[0] == group and i not in twins), key=lambda i: (-self.parts[i][1][0].height, i))
            rows, number = self.rows(mine), 0
            while rows:
                high, n = self.sheet([r[0] for r in rows])
                sheet, y = Image.new('RGBA', (power(max(r[1] for r in rows[:n])), high)), 0
                for row, _, mine in rows[:n]:
                    x = 0
                    for i in mine:
                        im, left, low, *_ = self.parts[i][1]
                        if group.startswith(WORLD): im = folded(self.parts[i][1])
                        sheet.paste(im, (x + PAD // 2, y + PAD // 2))
                        frames[i] = [len(sheets), x + PAD // 2, high - y - PAD // 2 - im.height, im.width, im.height, round(left, 2), round(low, 2)]  # Unity counts from the bottom
                        x += im.width + PAD
                    y += row
                sheets.append((f'{group}-{number}', group))
                saved.append(files.submit(sheet.save, os.path.join(folder, place(group), sheets[-1][0] + '.png'), optimize=False, compress_level=6))
                rows, number = rows[n:], number + 1
        for s in saved: s.result()
        for i, first in twins.items(): frames[i] = frames[first]
        return frames, sheets

    def rows(self, mine):
        """The pictures side by side, the tallest first: how high a row is, how wide, and who stands in it. A sheet is as wide as leaves the least of it empty."""
        def laid(width):
            rows = []
            for i in mine:
                im = self.parts[i][1][0]
                if not rows or rows[-1][1] + im.width + PAD > width: rows.append([im.height + PAD, 0, []])
                rows[-1][1] += im.width + PAD
                rows[-1][2].append(i)
            return rows
        widest = max(self.parts[i][1][0].width for i in mine) + PAD
        tried = []
        for width in (w for w in (128, 256, 512, 1024, 2048, SHEET) if w >= widest):
            rows = laid(width)
            high, wide = power(sum(r[0] for r in rows)), power(max(r[1] for r in rows))
            if high <= SHEET: tried.append((high * wide, max(high, wide), width, rows))
        return min(tried)[3] if tried else laid(SHEET)

    @staticmethod
    def sheet(rows):
        """How high the next sheet is, and how many rows lie on it. The last ones lie on two small sheets if a single one would be half empty."""
        def fit(high): return next((n for n in range(len(rows)) if sum(rows[:n + 1]) > high), len(rows))
        whole = min(SHEET, power(sum(rows)))
        if fit(whole) == len(rows) and whole // 2 + power(sum(rows[fit(whole // 2):])) < whole: whole //= 2
        return whole, fit(whole)


def place(group):
    """The folder: AstraImport treats the two differently."""
    return 'World' if group.startswith(WORLD) else 'Screen'


def power(n):
    """The next power of two: Unity leaves other sizes with mipmaps uncompressed, without a word."""
    return 1 << (n - 1).bit_length()


# ------------------------------------------------------------------ what the client gets

@functools.lru_cache(None)
def named(name, k):
    if name in looks.CUTS: return scaled(cut(name), k)
    part = clean(sprite(index()[name], name))
    return scaled(wiped(part, looks.WIPED[name]) if name in looks.WIPED else part, k)


with open(os.path.join(HERE, '../../content/astra-content.json')) as h: CONTENT = json.load(h)
SIZES, FIRST = {b['id']: b['size'] for b in CONTENT['buildings']}, {u['id']: u['era'] for u in CONTENT['units']}
AGES = {b['id']: [l['era'] for l in b['levels']] for b in CONTENT['buildings']}
WONDERS = {b['id'] for b in CONTENT['buildings'] if b['category'] == 'wonder'}


def band(level, levels):
    """Which of the six parts of the ages, three each. The last level belongs to the last age."""
    return (18 - levels + level) // 3


def age(id, at, levels):
    """There is a picture for each level, or else one for each age up to the last."""
    return AGES[id][at] if levels == len(AGES[id]) else 19 - levels + at


def quarter(id, at, levels):
    """The group of a building on a level, by the age that brings this level and by the style of its nation; and the group of its picture for windows."""
    id, _, nation = id.partition('@')
    if id in WONDERS: return 'wonder-' + id, 'menu'
    if levels == 1: return 'town', 'menu'
    part = (max(1, age(id, at, levels)) - 1) // 3
    style = ('-' + (looks.NATIONS[nation][0] if nation else 'a')) if id in looks.STYLED else ''
    return f'town{part}{style}', 'menu' if at == 0 and not nation else f'menu{part}-town'  # the first level is what is offered to be built


def moved(part, x, z):
    """The same picture so many tiles further to the upper right and to the upper left."""
    return part[0], part[1] + (x - z) * TILE / 2, part[2] + (x + z) * TILE * 3 / 8, *part[3:]


def built(id):
    """A building level by level: its pictures, and the one for windows."""
    look, levels = looks.BUILDINGS[id], []
    for l in look['levels']:
        k = look['scale'] * l['k']
        body = together([named(n, k) for n in l['body']])
        entry, layers = {'body': body}, [body]
        if 'aside' in look: entry['body'] = moved(body, *look['aside'])
        if l['ground']:
            src = int(m.group(1)) if (m := re.search(r'(\d)x\d', l['ground'])) else 0
            entry['ground'] = named(l['ground'], SIZES[id.split('@')[0]] / src if src else look.get('ground_scale', 1))
            # A window shows the building: ground that lies far around it would only make it small.
            if entry['ground'][0].width <= WIDE * body[0].width: layers.insert(0, entry['ground'])
        if l['top']:
            entry['top'] = [named(f'{l["top"]}_{t}', k) for t in TURNS]
            layers.append(entry['top'][6])
        for more in MORE:
            if l.get(more): entry[more] = named(l[more], k)
        if l.get('behind'): layers.insert(0, entry['behind'])
        if l.get('ripe'): layers = [entry['ripe']]
        levels.append((entry, icon(together(layers), most=HOUSE)))
    return levels


def buildings(pack, out, icons):
    index()  # once, for all who help
    with ProcessPoolExecutor(WORKERS) as pool: drawn = dict(zip(looks.BUILDINGS, pool.map(built, looks.BUILDINGS)))
    for id, all in drawn.items():
        levels, pics = [], []
        for at, (entry, small) in enumerate(all):
            town, menu = quarter(id, at, len(all))
            levels.append({key: [pack.add(town, p) for p in part] if key == 'top' else pack.add(town, part) for key, part in entry.items()})
            pics.append(pack.add(menu, small))
        out['building/' + id], icons['building/' + id] = levels, pics
    walls = [{key: pack.add(quarter('wall', at, len(looks.WALLS))[0], named(f'Wall_{p}_{w}', 1)) for key, p in
              (('body', 'Post'), ('left', 'Left'), ('right', 'Right'), ('corner', 'Corner'))} for at, w in enumerate(looks.WALLS)]
    out['building/wall'] = walls
    icons['building/wall'] = [pack.add(quarter('wall', at, len(looks.WALLS))[1], icon(named(f'Wall_Corner_{w}', 1), most=HOUSE)) for at, w in enumerate(looks.WALLS)]
    out['building/gate'], icons['building/gate'] = [], []
    for at, (closed, open) in enumerate(looks.GATES):
        entry = {}
        for key, names, side in (('left', closed, 'l'), ('right', closed, 'r'), ('leftOpen', open, 'l'), ('rightOpen', open, 'r')):
            whole = together([named(n, 1) for n in looks.halves(names, side)])
            group, menu = quarter('gate', at, len(looks.GATES))
            entry[key] = pack.add(group, whole)
            if key == 'right': icons['building/gate'].append(pack.add(menu, icon(whole, most=HOUSE)))
        out['building/gate'].append({'body': entry['right'], **entry})
    out['building/road'], icons['building/road'] = [], []
    for at, pieces in enumerate(looks.ROADS):
        parts = [named(p, 1) for p in pieces]
        road = [pack.add('town-roads', p) for p in parts]
        out['building/road'].append({'body': road[0], 'road': road})
        icons['building/road'].append(pack.add('menu', icon(parts[-1])))


def scenes(pack, out):
    for id, (k, names) in looks.SCENES.items():
        out['scene/' + id] = [dict(body=pack.add('town', named(n, k))) for n in names]
    for id, all in looks.STATES.items():  # one picture for every size of a building; they are stored for the size they were drawn for, and grown to another one
        out['scene/' + id] = [dict(body=pack.add('town', named(name, 1)), scale=round(1 / tiles, 4)) for name, tiles in all]


def things(pack, out, icons):
    for id, (k, names) in looks.THINGS.items():
        parts = [named(n, k) for n in names]
        out['thing/' + id], icons['thing/' + id] = [dict(body=pack.add('town', p)) for p in parts], [pack.add('menu', icon(named(n, 1))) for n in names]
    for id, (bundle, name, wanted) in looks.MOVERS.items():
        clips, found = {}, {}
        for f in sorted(glob.glob(META + bundle + '*_animation.json')):
            with open(f) as h: d = json.load(h)
            for c in d['clips']:
                pictures = [d['sprite_names'][i] for i in c['frames']]
                if pictures and pictures[0].startswith(name + '_'): found[c['name'].removeprefix(name + '_')] = c['framerate'], pictures
        for clip, source in wanted.items():
            for side in ('ne', 'e', 'se'):
                rate, pictures = found.get(f'{source}_{side}') or found.get(source) or (0, None)
                if not pictures: continue
                n = min(len(pictures), looks.CLIP_FRAMES)
                shown = [trimmed(sprite(bundle, pictures[i * len(pictures) // n])) for i in range(n)]
                clips[f'{clip}_{side}'] = {'fps': round(rate * n / len(pictures), 3), 'frames': [pack.add('animals', p) for p in shown]}
        if 'idle_se' not in clips: sys.exit(f'{id} has no clips')
        out[id] = [{'clips': clips}]
        icons[id] = [pack.add('menu', icon(pack.parts[clips['idle_se']['frames'][0]][1], 2.2))]


def animation(skin, bundles):
    """
    The clips of a skin, which is a name of the pack or the first letters of a bundle's id. A bundle may hold more than one set: the one that walks
    is the unit, or the one named after a slash, or the one whose pictures begin with what stands after a colon.
    """
    start, _, first = skin.partition(':')
    name, slash, which = start.rpartition('/')
    if not slash or start in bundles: name, which = start, ''
    for f in sorted(glob.glob(f'{META}{bundles.get(name, name)}*{which and "_" + which}_animation.json')):
        with open(f) as h: d = json.load(h)
        if next((n for n in d['sprite_names'] if n), '').startswith(first) and any(c['name'] == 'walk_se' for c in d['clips']): return os.path.basename(f)[:32], d
    sys.exit(f'no animation in {skin}')


def present(bundle, names):
    """The pack has a few slips: a clip that names the sprites of its neighbour skin, or a stray picture of another one."""
    there = collections(bundle)
    def find(name):
        if name in there: return name
        return next((n for n in there if '_' in n and '_' in name and n.split('_', 1)[1] == name.split('_', 1)[1]), None)
    return [n for n in map(find, names) if n]


def moving(skin, bundles, folk=False):
    """The movements of a figure: idle, walk and attack in three directions, each with its pictures and how many of them are shown in a second."""
    if skin.startswith('rendered/'):
        folder = os.path.join(HERE, 'commanders', skin.split('/')[1])
        with open(os.path.join(folder, 'place.json')) as h: place = json.load(h)
        def drawn(name):
            im = Image.open(os.path.join(folder, name + '.png')).convert('RGBA')
            size = im.width // place['fine'], im.height // place['fine']
            return trimmed((soft(im, size), -place['x'], -place['y']))
        return {f'{c}_{side}': (p['rate'], [drawn(f'{c}_{side}_{i}') for i in range(p['pictures'])]) for c, p in place['clips'].items() for side in ('ne', 'e', 'se')}
    bundle, d = animation(skin, bundles)
    clips, wanted = {}, '(idle|walk|run|attack|chop|gather|hunt|talk)_(ne|e|se)|celebrate_se|wave_se' if folk else '(idle|walk|attack)_(ne|e|se)'
    for c in d['clips']:
        name = c['name']
        if folk: name = {'celebrate': 'celebrate_se', 'wave': 'wave_se'}.get(name, name.replace('work', 'attack'))
        if not re.fullmatch(wanted, name) or not c['frames']: continue
        whole = present(bundle, [d['sprite_names'][i] for i in c['frames']])
        # what citizens do consists of few pictures that come again and again; only their talk is cut short, after the first turn of it
        n = min(len(whole), looks.TALK if folk and name.startswith('talk') else len(whole) if folk else looks.CLIP_FRAMES)
        shown = whole[:n] if folk else [whole[i * len(whole) // n] for i in range(n)]
        drawn = {s: trimmed(sprite(bundle, s)) for s in dict.fromkeys(shown)}
        if n: clips[name] = c['framerate'] * (1 if folk else n / len(whole)), [drawn[s] for s in shown]
    for side in ('ne', 'e', 'se'):  # a few never stand still in the pack, and a few never strike
        rate, walk = clips.get('walk_' + side, (1, []))
        if walk: clips.setdefault('idle_' + side, (1, walk[:1]))
        if walk and not any(c.startswith('attack') for c in clips): clips['attack_' + side] = clips['idle_' + side]
    missing = {f'{a}_{t}' for a in ('idle', 'walk', 'attack') for t in ('ne', 'e', 'se')} - clips.keys()
    if missing: sys.exit(f'{skin} lacks {missing}')
    return clips


def figure(bundles, one): return moving(one[0], bundles, one[1])


def units(pack, out, icons):
    with open(os.path.join(PACK, 'ccc-research-results/research/ccc-unit-animation-clip-index-v1.csv'), newline='') as h:
        bundles = {r['bundle_name']: r['bundle_id'] for r in csv.DictReader(h)}
    done, all = {}, list(dict.fromkeys((skin, id.partition('@')[0] == 'folk') for id, skins in looks.UNITS.items() for skin in skins))
    with ProcessPoolExecutor(WORKERS) as pool: drawn = dict(zip(all, pool.map(functools.partial(figure, bundles), all, chunksize=4)))
    for id, skins in looks.UNITS.items():
        levels, pics, folk = [], [], id.partition('@')[0] == 'folk'
        for at, skin in enumerate(skins):
            # the citizens of every part of the world have a sheet of their own: a town needs one of them only
            part = band(at, len(skins)) if len(skins) > 1 or folk else band(FIRST[id], 19)
            group = 'folk-' + skin.partition(':')[2][1] if folk else f'units{part}-{id.replace("@", "-")}'
            menu = 'menu' if at == 0 and '@' not in id else f'menu{part}-army'
            if skin in done:  # several ages and nations may share it: it lies in the bundle of the first one
                levels.append(done[skin])
                pics.append(pack.add(menu, icon(drawn[skin, folk]['idle_se'][1][0])))
                continue
            whole = drawn[skin, folk]
            clips = {name: {'fps': round(rate, 3), 'frames': [pack.add(group, p) for p in pictures]} for name, (rate, pictures) in whole.items()}
            levels.append({'clips': clips})
            pics.append(pack.add(menu, icon(whole['idle_se'][1][0])))
            done[skin] = levels[-1]
            if folk and 'sign/hammer' not in icons:
                icons['sign/hammer'] = [pack.add('signs', icon(pack.parts[clips['attack_se']['frames'][1]][1], 2.4))]
        out['unit/' + id], icons['unit/' + id] = levels, pics


def effects(pack, out):
    """What flies and bursts, on a sheet of its own: every shot and every puff of smoke is drawn from it. All pictures of one keep their size and turn round their middle."""
    for id, e in looks.EFFECTS.items():
        levels, (across, down) = [], e['grid']
        for name in e['names']:
            files = [f for folder in ('textures', 'sprites') for f in sorted(glob.glob(f'{X}{folder}/*_{name}.png')) if re.fullmatch(rf'(base_\d+_)?[0-9a-f]{{32}}_-?\d+_{re.escape(name)}\.png', os.path.basename(f))]
            if not files: sys.exit(f'no effect {name}')
            im = Image.open(files[0]).convert('RGBA')
            if e['light']:
                a = np.asarray(im).astype(np.float32)
                shine = a[..., :3].max(2) * a[..., 3] / 255
                im = Image.fromarray(np.dstack([np.full((*shine.shape, 3), 255, np.float32), shine]).astype(np.uint8), 'RGBA')
            wide, high = im.width // across, im.height // down
            k = min(1, e['width'] * TILE * looks.FX_POINTS / wide)
            size = round(wide * k), round(high * k)
            cells = [pack.add('fx', (soft(im.crop((x * wide, y * high, (x + 1) * wide, (y + 1) * high)), size), -size[0] / 2, -size[1] / 2)) for y in range(down) for x in range(across)]
            levels.append({'body': cells[0], 'scale': round(e['width'] * TILE / size[0], 4), **({'cells': cells} if len(cells) > 1 else {})})
        out['fx/' + id] = levels


def spread(text, levels):
    """'sword*5 lightgun' for so many levels: the last one stays."""
    names = [n for one in text.split() for n in [one.partition('*')[0]] * int(one.partition('*')[2] or 1)]
    return (names + names[-1:] * levels)[:levels]


def fights():
    """Who fights with what, level by level, and how that looks and sounds."""
    painted = {'unit/' + id: len(all) for id, all in looks.UNITS.items()} | {'building/' + id: len(look['levels']) for id, look in looks.BUILDINGS.items()}
    levels = {kind + '/' + i['id']: painted.get(kind + '/' + i['id'], len(i['levels'])) for kind, list in (('unit', CONTENT['units']), ('building', CONTENT['buildings'])) for i in list}
    fighters = {'unit/' + id: dict(zip(('arms', 'comes', 'makes'), (spread(s, levels['unit/' + id]) for s in how))) for id, how in looks.FIGHTERS.items()}
    fighters |= {'building/' + id: {'arms': spread(arms, levels['building/' + id])} for id, arms in looks.GUARDS.items()}
    silent = {id for id in levels if id.startswith('unit/')} - fighters.keys()
    if silent: sys.exit(f'nobody knows how these fight: {sorted(silent)}')
    unknown = {w for f in fighters.values() for w in f['arms']} - looks.WEAPONS.keys()
    if unknown: sys.exit(f'no weapons: {sorted(unknown)}')
    return {'weapons': looks.WEAPONS, 'fighters': fighters,
            'taps': {('building/' if 'building/' + id in levels else 'thing/') + id: s for id, s in looks.TAPS.items()}}


def signs(pack, icons):
    for id, name in looks.SIGNS.items():
        im = ui(name)
        fine = doubled(name, im)
        if id in ('sapphires', 'xp'): fine = blue(fine)
        icons['sign/' + id] = [pack.add('signs', icon(trimmed((fine, 0, 0)), 2 * im.width / fine.width, tight=True))]
    for id, house in looks.HOUSES.items(): icons['sign/' + id] = icons['building/' + house]


def blue(im):
    """A Sapphire is made of a Ruby, and the star for XP of a golden one: the pack names pictures of them, but its sheets do not hold them."""
    r, g, b, a = np.moveaxis(np.asarray(im).astype(np.float32), 2, 0)
    return Image.fromarray(np.dstack([b * .9, g + .28 * (r - g), r, a]).clip(0, 255).astype(np.uint8), 'RGBA').transpose(Image.FLIP_LEFT_RIGHT)


def later(name):
    """A picture that reached the research after the pack: from the archive beside it, where it stands the right way up already."""
    with zipfile.ZipFile(os.path.join(PACK, 'RESEARCH-1229-ASSETS.zip')) as z, z.open(f'RESEARCH-1229-ASSETS/pictures/{name}.png') as f: return Image.open(f).convert('RGBA')


def portraits(pack, icons):
    """All of one size, two wide and three high, on a sheet of their own: it is needed in one window only."""
    for id, name in looks.PORTRAITS.items():
        im = doubled(name, later(name) if id in looks.LATER else ui(name))
        size = (340, 510) if im.width > 200 else (170, 255)
        icons['sign/' + id] = [pack.add('people', (soft(im, size), 0, 0))]


# the inside of a display case: how much of the picture is above it and beside it
CASES = {'home': 'museum_display_case', 'war': 'museum_display_caseWW', 'home-shut': 'museum_display_case_dead', 'war-shut': 'museum_display_caseWW_Dead'}
GLASS = 256, 368  # so large is a picture of an artifact at most


def exhibits(pack, icons):
    """The artifacts of the Museum with their display cases, on sheets of their own like the portraits."""
    def fits(im, size=GLASS, grow=1.0):
        k = min(grow, size[0] / im.width, size[1] / im.height)
        return soft(im, (max(1, round(im.width * k)), max(1, round(im.height * k))))
    drawn = {}
    for at, both in artifacts.CRAFTED.items():
        sheet, place = at.split()
        masks = glob.glob(f'{X}ccc/textures/*_museum_artifacts_{sheet}.png')
        if len(masks) != 1: sys.exit(f'{len(masks)} sheets {sheet} of artifacts')
        x, y = (int(place) - 1) % 4 * 128, (int(place) - 1) // 4 * 256
        for one in both.split(', '):
            id, first, second = one.split()
            drawn[id] = artifacts.coloured(Image.open(masks[0]).crop((x, y, x + 128, y + 256)), first, second)
    folder = X + 'ccc/ui-sprites/'
    for id, name in artifacts.LEGENDARY.items():  # here the first part of the file name tells what it is
        files = [f for f in sorted(os.listdir(folder)) if re.fullmatch(rf"\d+_legendary_{re.escape(name.lower())}__.*\.png", f.lower())]
        if not files: sys.exit(f'no picture of {id}')
        drawn[id] = doubled('legendary_' + name, Image.open(folder + files[0]).convert('RGBA').transpose(Image.FLIP_TOP_BOTTOM))
    for id, name in artifacts.LATER.items(): drawn[id] = doubled('legendary_' + name, later('legendary_' + name))
    for id, im in drawn.items(): icons['sign/f-' + id] = [pack.add('museum', (fits(trimmed((im, 0, 0))[0]), 0, 0))]
    cases = {id: soft(ui(name), (128, 256)) for id, name in CASES.items()}
    for id, name in CASES.items(): icons['sign/case-' + id] = [pack.add('museum', (soft(doubled(name, ui(name)), (256, 512)), 0, 0))]
    lid, chest = ui('museum_top_closed'), ui('museum_base')
    icons['sign/museum-chest'] = [pack.add('signs', icon(trimmed((lidded(chest, lid), 0, 0)), 2, tight=True))]
    for id, sign, colour in PIECES:  # what lies in the inventory: a case with the sign of what will stand in it
        im = cases[id.split('-')[1]].crop((0, 0, 128, 176)).copy()
        for i in range(sign[1]):
            mark = fits(tinted(trimmed((ui(sign[0]), 0, 0))[0], colour), (56, 60) if sign[1] == 1 else (26, 26), 2)
            im.alpha_composite(mark, ((128 - mark.width) // 2, 60) if sign[1] == 1 else (64 + (-27 if i % 2 == 0 else 1), 56 + i // 2 * 30) if i < 2 or sign[1] == 4 else (51, 86))
        icons['sign/' + id] = [pack.add('signs', icon(trimmed((im, 0, 0)), 2, tight=True))]


def learning(pack, icons):
    """The emblems of the Library, and the masters and skills of the University with their badges, on sheets of their own."""
    def fits(name, size):
        im = ui(name)
        fine = doubled(name, im)
        size *= round(fine.width / im.width)
        im = trimmed((fine, 0, 0))[0]
        k = min(1, size / max(im.size))
        return soft(im, (max(1, round(im.width * k)), max(1, round(im.height * k))))
    known = {s['id'] for s in CONTENT['growth']['subjects'] if s['school'] in ('library', 'university')}  # what else is learned has a picture anyway
    technologies = {('last-' if 'last-' + id in known else 'tech-') + id: name for id, name in looks.TECHNOLOGIES.items()}
    skills = {f'{master}-{cell}': (thing, badge) for master, row in looks.SKILLS.items() for cell, thing, badge in (one.split() for one in row.split(', '))}
    strangers = known ^ {*technologies, *skills}
    if strangers: sys.exit(f'technologies or skills without a picture, or pictures without them: {sorted(strangers)}')
    for id, name in technologies.items(): icons['subject/' + id] = [pack.add('books', (fits(name, 96), 0, 0))]
    for id, name in looks.FIELDS.items(): icons['field/' + id] = [pack.add('books', (fits(name, 96), 0, 0))]
    for id, (thing, badge) in skills.items():
        icons['subject/' + id] = [pack.add('books', (fits('noun_' + thing, 104), 0, 0))]
        icons['badge/' + id] = [pack.add('books', (fits('icon_' + badge, 48), 0, 0))]
    for id, name in dict(slab='marblebacking', crown='marblecapstone').items(): icons['sign/' + id] = [pack.add('books', (fits(name, 160), 0, 0))]
    for id, name in looks.MASTERS.items():
        files = glob.glob(f'{X}ccc/textures/*_{name}.png')
        if len(files) != 1: sys.exit(f'{len(files)} portraits {name}')
        im = Image.open(files[0]).convert('RGBA').transpose(Image.FLIP_TOP_BOTTOM)
        icons['field/' + id] = [pack.add('masters', wiped((im, 0, 0), looks.WIPED.get(name, ())))]


PIECES = [(f'a{n}-{hall}', ('buff_achievementStar', n), None) for n, halls in ((2, ['war']), (3, ('home', 'war')), (4, ('home', 'war')), (5, ['war'])) for hall in halls] \
    + [(f'legendary-{hall}', ('mus_legendary', 1), (255, 205, 90)) for hall in ('home', 'war')] + [(f'mythical-{hall}', ('mus_mythical', 1), (226, 170, 255)) for hall in ('home', 'war')]


def tinted(im, colour):
    if not colour: return im
    p = np.asarray(im).astype(np.float32)
    light = p[..., :3].max(2, keepdims=True) / max(1.0, p[..., :3].max())
    return Image.fromarray(np.dstack([light * np.array(colour, np.float32), p[..., 3]]).clip(0, 255).astype(np.uint8), 'RGBA')


def lidded(chest, lid):
    """The lid lies on the chest: it hides the open top."""
    im = Image.new('RGBA', (chest.width, chest.height + 60))
    im.alpha_composite(chest, (0, 60))
    im.alpha_composite(trimmed((lid, 0, 0))[0], (31, 58))
    return im


def sounds(folder):
    source, jobs = X + 'audio/decoded/', []
    for role, names in looks.SOUNDS.items():
        for i, name in enumerate(names):
            files = [f for f in os.listdir(source) if re.fullmatch(rf'[0-9a-f]{{32}}_-?\d+_{re.escape(name)}_0000\.(wav|ogg)', f)]
            if not files: sys.exit(f'no sound {name}')
            best = min(files, key=lambda f: (os.path.getsize(source + f), f))  # some names are used twice; the shorter one is the plain one
            jobs.append((source + best, os.path.join(folder, f'{role}{"-" + str(i + 1) if len(names) > 1 else ""}.ogg')))
    def one(job):
        if job[0].endswith('.ogg'): shutil.copyfile(*job)
        else: subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', job[0], '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '5', job[1]], check=True)
    with ThreadPoolExecutor(4) as pool: list(pool.map(one, jobs))
    return len(jobs)


def fresh(folder, ends):
    """Empties a folder of what an earlier run wrote; Unity's .meta files stay, they carry the ids."""
    os.makedirs(folder, exist_ok=True)
    for f in os.listdir(folder):
        if f.endswith(ends): os.remove(os.path.join(folder, f))
    return folder


def pictures(folder):
    pack, look, icons = Packer(), {}, {}
    buildings(pack, look, icons)
    scenes(pack, look)
    things(pack, look, icons)
    units(pack, look, icons)
    effects(pack, look)
    signs(pack, icons)
    portraits(pack, icons)
    exhibits(pack, icons)
    learning(pack, icons)
    for f in ('World/', 'Screen/'): fresh(folder + f, '.png')
    frames, sheets = pack.write(folder)
    Image.open(X + 'textures/' + looks.GROUND).convert('RGB').save(folder + 'World/ground.png')
    extra = windows.write(folder + 'Screen/')
    for f in ('World/', 'Screen/'):  # a sheet that is there no more needs no id either
        for m in os.listdir(folder + f):
            if m.endswith('.png.meta') and not os.path.exists(folder + f + m[:-5]): os.remove(folder + f + m)
    return {'source': 'ccc-assets, packed by tools/art/import_art.py', 'licence': 'use in Astra confirmed by the project owner on 2026-12-24',
            'pixelsPerUnit': round(TILE / 2 ** .5, 4), 'sheets': [s for s, _ in sheets], 'bundles': [g for _, g in sheets], 'world': [place(g) == 'World' for _, g in sheets], 'full': round(FULL / 255, 4), 'sides': looks.SIDES,
            'frames': frames, 'looks': look, 'icons': icons, 'sites': {'building/' + id: 'scene/site-' + s for id, s in [*looks.SITES.items(), *((w, 'wonder') for w in sorted(WONDERS))]}, **extra}


def outlines(folder, head, wide=24, high=16):
    """Where a finger hits what is built: for each of its pictures the cells of a coarse grid in which something is seen, row by row from the bottom, a bit each."""
    want = set()
    for role, levels in head['looks'].items():
        if role.startswith(('building/', 'scene/site')):
            for l in levels: want |= {l.get(k, -1) for k in ('body', 'behind', 'sprung', 'left', 'right', 'corner', 'leftOpen', 'rightOpen')} | {*(l.get('top') or ())}
    on = {}
    for f in sorted(want - {-1}): on.setdefault(int(head['frames'][f][0]), []).append(f)
    def parts(n, of): return [slice(n * i // of, max(n * (i + 1) // of, n * i // of + 1)) for i in range(of)]
    def sheet(s):
        seen = np.asarray(Image.open(f'{folder}World/{head["sheets"][s]}.png').convert('RGBA'))[::-1, :, 3] > 110
        def one(x, y, w, h):
            part = seen[y:y + h, x:x + w]
            return base64.b64encode(np.packbits([part[a, b].mean() > 0.3 for a in parts(h, high) for b in parts(w, wide)]).tobytes()).decode()
        return {f: one(*map(int, head['frames'][f][1:5])) for f in on[s]}
    with ThreadPoolExecutor(WORKERS) as p: return {str(f): line for part in p.map(sheet, sorted(on)) for f, line in part.items()}


def main():
    art, book = OUT + 'Bundled/Art/', OUT + 'Resources/art.json'
    if '--fights' in sys.argv or '--outlines' in sys.argv:
        with open(book) as h: head = json.load(h)
    else: head = pictures(art)
    if '--fights' not in sys.argv: head['edges'] = outlines(art, head)
    if '--outlines' in sys.argv:
        with open(book, 'w') as h: json.dump(head, h, separators=(',', ':'))
        return print(f'{len(head["edges"])} outlines')
    for known in ('weapons', 'fighters', 'springs', 'taps'): head.pop(known, None)
    head |= fights()
    with open(book, 'w') as h: json.dump(head, h, separators=(',', ':'))
    n = sounds(fresh(OUT + 'Bundled/Sound/', '.ogg'))
    print(f'{len(head["looks"])} looks, {len(head["icons"])} icons, {len(head["frames"])} pictures on {len(head["sheets"])} sheets, {n} sounds')


if __name__ == '__main__': main()
