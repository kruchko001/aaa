#!/usr/bin/env python3
"""
What Astra's windows are made of: frames, buttons and backgrounds, painted together out of the sheets of ccc-assets.

    tools/art/windows.py [path to the folder that holds ccc-assets]

writes only these again, in seconds. import_art.py writes them along with everything else.
"""
import glob, json, os, sys
import numpy as np
from PIL import Image
from pack import HERE, X, piece, soft, ui

ART, BOOK = (os.path.join(HERE, '../../client/Assets/Astra/', p) for p in ('Bundled/Art/Screen/', 'Resources/art.json'))
HUD, FRAME, ICONS = 'HUD_Atlas_HD/', 'dialogFrame_Atlas/', 'Action_Icons_HD/'
WIDE, RIM = 2048, 3          # how wide the sheet of all parts is, and how far the edge of each one is drawn on around it
SCREEN, BACK = (2731, 1536), (1024, 576)  # the pack lays its windows out on the first; so large is a background


# A part is painted from the back to the front. A layer: the sheet and the name of a picture, and its tint in shares of red, green, blue and opacity.
#   size  the picture is stretched to it from its middle; the client goes on from there
#   fit   the whole picture gets this size
#   edge  what keeps its shape when the client stretches it: left, top, right, bottom. Without it as in the pack
#   turn  a quarter turn clockwise; again: it can be repeated side by side
def part(*layers, **more): return dict(layers=layers, **more)


def keys(name, picture, **more):
    """A button, and the same one while it is pressed."""
    return {name: part(HUD + picture, **more), name + '-down': part(HUD + picture + 'DOWN', **more)}


PARTS = {
    # the slab every window is cut from, and what is sunk into it: the strip with the title, a well for what the window shows, a trough for its buttons
    'slab': part(FRAME + 'dialogFrame'),
    'title': part(HUD + 'sectionFrameTitle 1 1 1 .5', HUD + 'InventoryGradient .22 0 0 .5', size=(88, 164), edge=(28, 28, 28, 28)),
    'well': part(HUD + 'InventoryGradient .02 .02 .04 .62', HUD + 'sectionFrameFilled 0 0 1 1', size=(88, 280), edge=(28, 28, 28, 28)),
    'trough': part(HUD + 'sectionFrameFilled 1 1 1 .5'),
    'grass': part(HUD + 'sectionFrameTitle .09 .08 .07 1', FRAME + 'sprite_grass', size=(500, 330), edge=(24, 24, 24, 24)),
    'parchment': part('BackgroundAtlas/parchment', fit=(640, 512), edge=(33, 33, 33, 33)),
    'shade': part(FRAME + 'ModalBacking', edge=(0, 0, 0, 0)),
    # rows in a well, and a sheet of paper
    'row': part(HUD + 'QuestSlotFrame'),  # the client gives it its colour
    'paper': part('Attack_History_Atlas/attack_history_back 1 .93 .77', 'Attack_History_Atlas/attack_history_edge .92 .76 .54', size=(148, 231), edge=(64, 26, 64, 36)),
    'gold': part(HUD + 'tradewinRowBackground'),
    'slot': part(HUD + 'TroopButtonSocket'),
    # cards: the grey one is what cannot be had yet, or gets another colour
    'card': part(ICONS + 'buildingBackground', fit=(300, 362), edge=(32, 28, 34, 50)), 'card-off': part(ICONS + 'buildingBackgroundDEAD', fit=(300, 362), edge=(32, 28, 34, 50)),
    # the header of a hall, and the cloth on which a title hangs over a background
    'stone': part(HUD + 'DialogFrameTopTile', edge=(0, 0, 0, 0), again=True), 'wood': part('Museum_HUD_Atlas/museum_mould .94 .58 .57', again=True),
    'plaque': part('Event_Atlas2/MultipleEvents_Wood 1 .46 .36'), 'leaf': part('Event_Atlas2/MultipleEvents_LeafGold'), 'sign': part('HUD_Atlas3/event_title_thin'),
    'cloth': part('AllianceUpsell_Atlas/alliancebanner_large'),
    # tabs: on the upper edge of a slab, and at the left of a sheet
    'tab': part(HUD + 'DialogTabActive', turn=True), 'tab-off': part(HUD + 'DialogTabInactive', turn=True),
    'side': part(HUD + 'DialogTabActive'), 'side-off': part(HUD + 'DialogTabInactive'),
    **{'tab-' + id: part(f'TabIcon_Atlas/market{name} .35 .26 .19 .85') for id, name in dict(
        economy='Economy', defence='Defense', army='Army', wonder='Wonder', tactics='Tactics', generals='Generals', factory='Factory', airstrip='Aircraft', treasure='Treasure').items()},
    # buttons
    **keys('go', 'ButtonGreen'), **keys('crowns', 'ButtonAqua', edge=(92, 10, 92, 65)), **keys('warn', 'ButtonRed', edge=(90, 24, 90, 60)), **keys('plain', 'ButtonDkBlue', edge=(80, 10, 80, 65)),
    'dead': part(HUD + 'ButtonDEAD'), **keys('sand', 'NavButton', edge=(40, 30, 40, 50)), 'arrow': part(HUD + 'NavButtonArrow'),
    **keys('close', 'ButtonClose157px'), **keys('add', 'ButtonAdd64px', edge=(0, 0, 0, 0)), **keys('less', 'minusButton'), **keys('info', 'infoButton'),
    'disc': part(HUD + 'hudButtonLarge'), 'disc-down': part(ICONS + 'hudButtonLargeDown'), 'disc-off': part(ICONS + 'hudButtonLargeDead'),
    'guide': part(HUD + 'ftueDudeButton', edge=(0, 0, 0, 0)), 'laurel': part(HUD + 'hudFrameMini'), 'flap': part(HUD + 'bladeButtonFloat', edge=(0, 0, 0, 0)), 'flap-down': part(HUD + 'bladeButtonFloatDOWN'), 'flap-arrow': part(HUD + 'bladeButtonArrow'),
    # small things
    'badge': part(HUD + 'notifBackground'), 'badge-good': part(HUD + 'notifBackground2'),
    'box': part(HUD + 'checkboxOFF', edge=(0, 0, 0, 0)), 'tick': part(HUD + 'checkboxON'),
    'counter': part(HUD + 'progbarFrameHud'), 'bar': part(HUD + 'ResourceBar_small'), 'bar-fill': part(HUD + 'ResourceBar_smallFillHeightMatch'),
    'meter-fill': part(HUD + 'ResourceBar_fill'), 'thumb': part(HUD + 'ResourceBar_small_fill'),
    # over a battle and its result: the dusk at the lower edge, a dark field, a switch and its half that is on, and the time that is left for a quick victory
    'dusk': part(HUD + 'DialogGradient 0 0 .48 .85'), 'veil': part(HUD + 'InventoryGradient 0 0 0 .67'), 'switch': part(HUD + 'checkboxOFF'), 'switch-on': part(HUD + 'infoBarFill'),
    'gauge': part(HUD + 'progbarFrameTraining'), 'rainbow': part(HUD + 'progbarRainbow', edge=(0, 0, 0, 0)),
    'soft': part(HUD + 'fuzzBacking'), 'bubble': part(HUD + 'FtueBubble'), 'glow': part(HUD + 'TroopButtonHilight'), 'track': part(HUD + 'trainingTrackChevrons', again=True),
    # a detachment: its field and the rim of that, which get its colour, and the stones in a corner; the strip below with the title that grows out of it; the card of a detachment in a battle
    'squad': part(HUD + 'AllianceEntryBackground'), 'squad-rim': part(HUD + 'ButtonLarge_frame'), 'stones': part('HUD_Atlas3/Corner_Texture_01', edge=(0, 0, 0, 0), again=True),
    'ear': part('HUD_Atlas3/event_title_thin_connected'),
    'steel': part('HUD_Atlas3/detachmentbackUp', fit=(209, 244), edge=(40, 38, 45, 70)),
    # an event: a scroll with its name between two rods, and the light behind what it brings
    'scroll': part('Event_Atlas2/MultipleEvents_Banner', edge=(60, 0, 60, 0)), 'rod': part('Event_Atlas2/MultipleEvents_Scroll'), 'burst': part('Event_Atlas/burst_standard_reward'),
    'ribbon': part('Quests_Atlas/Quest_Banner1'), 'ribbon-blue': part('Quests_Atlas/Quest_Banner2'), 'banner': part('HUD_Atlas2/banner_mini_slice'),
}


# The backgrounds of whole screens, laid out like the pack's windows: a picture, its middle and its size counted from the middle of the screen, its tint.
# With a minus in front of its width it is mirrored. Instead of a picture: 'plain', or a run of colour that gets denser towards the 'left', 'right', 'up' or 'down'.
def texture(name): return 'texture ' + name
def cloudy(name): return 'cloudy ' + name  # a texture of which the pack has kept only a few colours: its steps are made into runs again


def yard(age): return [(texture(f'DetachmentsBase{half}_{age}'), x, 660, 2820, 2550, (.57, .58, .56)) for half, x in (('L', -1400), ('R', 1420))] + [('down', 0, -510, 2731, 790, (.12, .12, .09, 1))]


SIDES = [('left', -743, 0, 1245, 1536, (.06, .04, .04, 1)), ('right', 743, 0, 1245, 1536, (.06, .04, .04, 1))]
BACKS = {
    'leather': [(texture('BgLeather'), 0, 0, 2731, 1536, (1, 1, 1))],
    'blue': [(cloudy('BgLeather_Blue'), 0, 0, 2731, 1536, (1, 1, 1))],
    'map': [(texture('BgWorldMap'), 0, 0, 2731, 1536, (.29, .24, .2)), ('down', 0, -341, 2731, 854, (0, 0, 0, .54))],
    'desk': [(texture('Quests_Background1'), 0, 0, 3381, 1546, (.53, .48, .31)), ('left', -968, 0, 796, 1536, (.06, .04, .04, .61)), ('right', 968, 0, 796, 1536, (.06, .04, .04, .61))],
    'hall': [('Council_Splash', 0, -142, 3330, 1538, (.67, .57, .57)), *SIDES, ('up', 0, 546, 2731, 445, (.06, .04, .04, .81))],
    'curtain': [('museum_exhibition_bg', 0, 0, 2731, 1541, (1, 1, 1)), ('curtain_full', -865, -60, 1417, 1420, (1, 0, 0)), ('curtain_full', 865, -60, -1417, 1420, (1, 0, 0))],
    'stage': [(cloudy('BgLeather_Brown'), 0, 0, 2731, 1536, (1, 1, 1)), ('plain', 0, 0, 2731, 1536, (.12, .09, .08, .47)),
              ('curtain_full', -870, -84, 1656, 1508, (.55, .27, .87)), ('curtain_full', 870, -84, -1656, 1508, (.55, .27, .87))],
    'oak': [('oakveneer', 0, 0, 2731, 1560, (.62, .55, .5)), ('left', -968, 0, 796, 1536, (.04, .02, .02, .7)), ('right', 968, 0, 796, 1536, (.04, .02, .02, .7))],
    'factory': [('splashC', 100, -5, 1021, 1546, (.97, .9, .77)), ('splashL', -1163, -5, 1516, 1546, (.97, .9, .77)), ('splashR', 1262, -5, 1317, 1546, (.97, .9, .77)),
                ('plain', 0, 0, 2731, 1536, (.08, .06, .05, .45))],
    'chart': [('plain', 0, 0, 2731, 1536, (.07, .1, .13, 1)), ('parliament_background', 0, 0, 2731, 1523, (.83, .86, 1, .15))],
    'yard': yard('Early'), 'yard-late': yard('Modern'),  # an army is drawn up there: two halves, seen from above
    'steel': [(texture('BgLeather'), 0, 0, 2731, 1536, (.6, .6, 1)), ('plain', 0, 0, 2731, 1536, (.2, .24, .35, .43))],
}


# ------------------------------------------------------------------ painting

def dyed(im, tint):
    a = np.asarray(im.convert('RGBA')).astype(np.float32) * np.array([*tint, *(1,) * (4 - len(tint))], np.float32)
    return Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGBA')


def blended(im, over=.6):
    """The pack was painted for a client that mixes colours by their numbers. This one mixes light, and what is half black would come out far too pale: so
    every pixel gets the opacity with which it looks the same on something of this brightness."""
    a = np.asarray(im).astype(np.float32) / 255
    colour, share = a[..., :3], a[..., 3:]
    light, below = colour ** 2.2, over ** 2.2
    wanted, way = (share * colour + (1 - share) * over) ** 2.2 - below, light - below
    far = np.abs(way).sum(-1)
    a[..., 3] = np.where(far > .02, (wanted * np.sign(way)).sum(-1) / np.maximum(far, .02), a[..., 3])
    return Image.fromarray(np.clip(a * 255 + .5, 0, 255).astype(np.uint8), 'RGBA')


def stretched(im, edge, size):
    """From its middle: the corners keep their size."""
    w, h = size
    left, top, right, low = edge
    out = Image.new('RGBA', size)
    for x0, x1, X0, X1 in ((0, left, 0, left), (left, im.width - right, left, w - right), (im.width - right, im.width, w - right, w)):
        for y0, y1, Y0, Y1 in ((0, top, 0, top), (top, im.height - low, top, h - low), (im.height - low, im.height, h - low, h)):
            if min(x1 - x0, y1 - y0, X1 - X0, Y1 - Y0) > 0: out.paste(soft(im.crop((x0, y0, x1, y1)), (X1 - X0, Y1 - Y0)), (X0, Y0))
    return out


def painted(layers, size=None, fit=None, edge=None, turn=False, again=False):
    """The picture of a part, and its edges: left, top, right, bottom."""
    out = None
    for layer in layers:
        name, *tint = layer.split()
        im, own = piece(*name.split('/'))
        if tint: im = dyed(im, [float(t) for t in tint])
        if size: im = stretched(im, own, size)
        if fit: im = soft(im, fit)
        out = im if out is None else Image.alpha_composite(out, im)
        edge = edge or own
    out = blended(out)
    if not turn: return out, edge
    left, top, right, low = edge
    return out.transpose(Image.ROTATE_270), (low, left, top, right)


def framed(im, again):
    """With its edge drawn on around it, or with its other end if it is repeated: so nothing of its neighbours shows on the sheet when it is made smaller."""
    a = np.asarray(im)
    a = np.pad(a, ((0, 0), (RIM, RIM), (0, 0)), 'wrap' if again else 'edge')
    return Image.fromarray(np.pad(a, ((RIM, RIM), (0, 0), (0, 0)), 'edge'), 'RGBA')


def behind(layers):
    k, (w, h) = BACK[0] / SCREEN[0], BACK
    out = Image.new('RGBA', BACK, (0, 0, 0, 255))
    for what, x, y, wide, high, tint in layers:
        size = round(abs(wide) * k), round(high * k)
        if what in ('plain', 'left', 'right', 'up', 'down'):
            run = {'plain': np.ones((1, 1)), 'left': np.linspace(1, 0, size[0])[None], 'right': np.linspace(0, 1, size[0])[None],
                   'up': np.linspace(1, 0, size[1])[:, None], 'down': np.linspace(0, 1, size[1])[:, None]}[what]
            a = np.ones((size[1], size[0], 4)) * np.array([*tint[:3], 0]) * 255
            a[..., 3] = run * tint[3] * 255
            im = Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGBA')
        else:
            if ' ' in what: im = whole(what.split()[1])
            else: im = ui(what)
            im = dyed(evenly(soft(im, size)) if what.startswith('cloudy ') else soft(im, size), tint)
            if wide < 0: im = im.transpose(Image.FLIP_LEFT_RIGHT)
        at = round(w / 2 + x * k - size[0] / 2), round(h / 2 - y * k - size[1] / 2)
        layer = Image.new('RGBA', BACK)
        layer.paste(im, at)
        out = Image.alpha_composite(out, layer)
    return out.convert('RGB')


def evenly(im):
    """Without the steps between its few colours: they are washed out, and a fine grain hides that there are only so many shades between two dark colours."""
    few = im.width // 24, im.height // 24
    a = np.stack([np.asarray(Image.fromarray(c).resize(few, Image.BOX).resize(im.size, Image.BICUBIC)) for c in np.moveaxis(np.asarray(im.convert('RGB')).astype(np.float32), 2, 0)], -1)
    a += np.random.default_rng(1).uniform(-1.2, 1.2, a.shape[:2])[..., None]
    return Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8), 'RGB').convert('RGBA')


def whole(name):
    """A texture that is a background by itself. Its opacity means something else to the pack and is left out."""
    files = sorted(glob.glob(f'{X}textures/*_{name}.png')) + sorted(glob.glob(f'{X}ccc/textures/*_{name}.png'))
    if not files: sys.exit(f'no texture {name}')
    im = Image.open(files[0]).convert('RGB').convert('RGBA')
    return im if '/ccc/' not in files[0] else im.transpose(Image.FLIP_TOP_BOTTOM)


def write(folder):
    """All parts on one sheet, the tallest first and each as far up as it goes, and every background by itself. Returns what the client has to know."""
    drawn = {name: painted(**p) for name, p in PARTS.items()}
    sheet, places, full = Image.new('RGBA', (WIDE, 4096)), {}, np.zeros(WIDE, int)  # full: down to where the sheet is taken
    for name in sorted(drawn, key=lambda n: (-drawn[n][0].height, -drawn[n][0].width, n)):
        im, edge = drawn[name]
        w, h = im.width + 2 * RIM + 2, im.height + 2 * RIM + 2
        steps = [x for x in (0, *np.nonzero(np.diff(full))[0] + 1) if x + w <= WIDE]
        x = min(steps, key=lambda x: full[x:x + w].max())
        y = int(full[x:x + w].max())
        sheet.paste(framed(im, PARTS[name].get('again')), (int(x) + 1, y + 1))
        places[name] = [int(x) + 1 + RIM, y + 1 + RIM, *im.size, *edge]
        full[x:x + w] = y + h
    high = 1 << int(full.max() - 1).bit_length()  # see power() in import_art.py
    sheet.crop((0, 0, WIDE, high)).save(folder + 'windows.png', compress_level=6)
    for name, layers in BACKS.items(): behind(layers).save(folder + f'back-{name}.png')
    # Unity counts from the bottom: x, y, width, height, and the edges as left, bottom, right, top
    return {'parts': {n: [x, high - y - h, w, h, left, low, right, top] for n, (x, y, w, h, left, top, right, low) in sorted(places.items())}, 'backs': sorted(BACKS)}


def main():
    with open(BOOK) as h: head = json.load(h)
    made = write(ART)
    for f in glob.glob(ART + 'back-*.png'):
        if os.path.basename(f)[5:-4] not in made['backs']: os.remove(f)
    with open(BOOK, 'w') as h: json.dump(head | made, h, separators=(',', ':'))
    print(f'{len(made["parts"])} parts, {len(made["backs"])} backgrounds')


if __name__ == '__main__': main()
