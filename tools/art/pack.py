"""Reads single pictures out of ccc-assets. The pack itself is only read."""
import csv, functools, glob, io, json, os, re, sys, zipfile
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import looks

HERE = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.abspath(next((a for a in sys.argv[1:] if not a.startswith('--')), os.path.join(HERE, '../../..')))
X = os.path.join(PACK, 'ccc-assets/extracted/')
# what lies where on the sheets that come with the pack's app itself
LISTS = os.path.join(PACK, 'ccc-assets/assetripper-export/ExportedProject/Assets/Resources/ui/source/ui_atlases/')


def soft(im, size):
    """Resizes with the colours weighted by their opacity, so that clear pixels leave no dark rim."""
    if im.size == size: return im
    return im.convert('RGBa').resize(size, Image.LANCZOS).convert('RGBA')


@functools.lru_cache(None)
def sheets():
    """Sheet -> its copies that lie upright and in their colours. Some are twice as large as those the app loads later."""
    found = {}
    for f in sorted(os.listdir(X + 'textures')):
        m = re.fullmatch(r'(?:base|[0-9a-f]{32})_\S*\d_([A-Za-z]\w*)\.png', f)
        if m: found.setdefault(m[1], []).append(X + 'textures/' + f)
    return found


@functools.lru_cache(None)
def listed():
    """Sheet -> name -> place and borders, for the sheets that are loaded later: in shares, counted from the top left."""
    found = {}
    with open(X + 'ccc/metadata/ccc-atlas-sprites.csv', newline='', encoding='utf-8') as h:
        for r in csv.DictReader(h):
            if r['atlas_type'] == 'SimpleAtlas' and r['rect_json']:
                found.setdefault(r['atlas_name'], {}).setdefault(r['sprite_name'], (json.loads(r['rect_json']), json.loads(r['border_json'] or '[0,0,0,0]')))
    return found


@functools.lru_cache(None)
def places(sheet):
    """The best copy of a sheet, and name -> box and borders (left, top, right, bottom) on it, in pixels."""
    if os.path.exists(LISTS + sheet + '.prefab'):
        found = {}
        with open(LISTS + sheet + '.prefab', encoding='utf-8') as h: text = h.read()
        for m in re.finditer(r"- name: (.+)\n((?:    \w+: -?\d+\n)+)", text):
            v = {k: int(n) for k, n in re.findall(r'(\w+): (-?\d+)', m[2])}
            found[m[1].strip().strip("'\"")] = (v['x'], v['y'], v['x'] + v['width'], v['y'] + v['height']), tuple(v['border' + s] for s in ('Left', 'Top', 'Right', 'Bottom'))
        return Image.open(next(f for f in sheets()[sheet] if '/base_' in f)).convert('RGBA'), found
    im = max((Image.open(f).convert('RGBA') for f in sheets().get(sheet, [])), key=lambda i: i.width, default=None) or loaded(sheet)
    W, H = im.size
    scale = lambda box: tuple(round(v * s) for v, s in zip(box, (W, H, W, H)))
    return im, {n: (scale(box), scale(edge)) for n, (box, edge) in listed()[sheet].items()}


def loaded(sheet):
    """A sheet as the app loads it: stored upside down, with red and blue swapped."""
    files = [f for f in sorted(glob.glob(f'{X}ccc-assets/textures/combined/*_{sheet}_RGBA.png')) if re.fullmatch(rf'[0-9a-f]{{32}}_\d+_{sheet}_RGBA\.png', os.path.basename(f))]
    if not files or sheet not in listed(): sys.exit(f'no sheet {sheet}')
    r, g, b, a = Image.open(files[0]).convert('RGBA').split()
    return Image.merge('RGBA', (b, g, r, a)).transpose(Image.FLIP_TOP_BOTTOM)


def piece(sheet, name):
    """A picture of a sheet, and what of it keeps its shape when it is stretched: left, top, right, bottom."""
    im, found = places(sheet)
    if name not in found: sys.exit(f'no {name} on {sheet}')
    box, edge = found[name]
    return im.crop(box), edge


# The research fetched the pictures of buildings and windows once more, twice as wide and high. They have the names of the small ones.
LARGE = 'RESEARCH-1229-HD'


@functools.lru_cache(None)
def archive(process):
    """Every process that helps opens the archive for itself."""
    return zipfile.ZipFile(os.path.join(PACK, LARGE + '.zip'))


@functools.lru_cache(None)
def enlarged():
    """Name -> size and file of each large picture that has it."""
    found, z = {}, archive(os.getpid())
    inside = set(z.namelist())
    for kind in ('huang_and_artifacts', 'new_since_1208', 'buildings', 'interface'):
        with z.open(f'{LARGE}/pictures/{kind}/index.csv') as h:
            for r in csv.DictReader(io.TextIOWrapper(h, 'utf-8', newline='')):
                file = f'{LARGE}/pictures/{kind}/{r["package"].replace("/", "_")}/{r["name"]}.png'
                if file in inside: found.setdefault(r['name'], []).append(((int(r['width']), int(r['height'])), file))
    return found


def large(name, size, like):
    """The large picture of this name with exactly this size that looks like the small one, as it is stored; or None. `like` tells how far a picture is from the small one."""
    best = None
    for at, file in enlarged().get(name, ()):
        if at != size: continue
        with archive(os.getpid()).open(file) as h: im = np.asarray(Image.open(io.BytesIO(h.read())).convert('RGBA')).astype(np.float32)
        far = like(im)
        if best is None or far < best[0]: best = far, im
    return best


def doubled(name, im):
    """The large picture for this one of the windows, or the same again if there is none that shows the same."""
    name = name.split('/')[-1]
    sizes = {at for at, _ in enlarged().get(name, ()) if all(abs(two - 2 * one) <= 3 for two, one in zip(at, im.size))}
    known = np.asarray(im).astype(np.float32)
    def like(found):
        less = np.asarray(soft(Image.fromarray(found.astype(np.uint8), 'RGBA'), im.size)).astype(np.float32)
        both = (less[..., 3] > 150) & (known[..., 3] > 150)
        return np.abs(less[..., 3] - known[..., 3]).mean() + (np.abs(less[..., :3] - known[..., :3])[both].mean() if both.any() else 0)
    seen = [f for f in (large(name, at, like) for at in sizes) if f]
    best = min(seen, key=lambda f: f[0], default=None)
    return Image.fromarray(best[1].astype(np.uint8), 'RGBA') if best and best[0] < SAME else im


SAME = 60  # differs by less than this on average, in steps of 255


@functools.lru_cache(None)
def finer():
    """Name -> sheet, for the pictures of windows that are there twice as large as ui() finds them."""
    return {name: sheet for sheet in looks.FINE for name in listed()[sheet]}


def ui(name):
    """A picture of the pack's windows, by its name or as sheet/name."""
    if '/' in name: return piece(*name.split('/'))[0]
    if name in finer(): return piece(finer()[name], name)[0]
    folder, more = X + 'ccc/ui-sprites/', X + 'ccc/sprites/'
    files = [folder + f for f in sorted(os.listdir(folder)) if f.lower().endswith(f'__{name.lower()}.png')] or \
        sorted(f for f in glob.glob(f'{more}*_{name}.png') if re.fullmatch(rf'[0-9a-f]{{32}}_\d+_\d+_{re.escape(name)}\.png', os.path.basename(f)))
    if not files: sys.exit(f'no ui sprite {name}')
    im = Image.open(files[0]).convert('RGBA').transpose(Image.FLIP_TOP_BOTTOM)  # these are stored upside down
    return evened(im, *looks.PLATES[name]) if name in looks.PLATES else im


def evened(im, corners, rim):
    """Paints over the letters of a whole plate: with an even run of colour as there is along its rim, or, where they reach to the rim, all over it."""
    def inside(shrink):
        mask = Image.new('L', im.size)
        ImageDraw.Draw(mask).polygon(corners, fill=255)
        return np.asarray(mask.filter(ImageFilter.MinFilter(2 * shrink + 1)) if shrink else mask) > 0
    a, plate = np.asarray(im).astype(np.float32).copy(), inside(0)
    known = plate & ~inside(rim) if rim else plate
    grid = lambda where: np.column_stack([np.ones(where.sum()), *np.nonzero(where)])
    a[plate, :3] = grid(plate) @ np.linalg.lstsq(grid(known), a[known, :3], rcond=None)[0]
    return Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGBA')
