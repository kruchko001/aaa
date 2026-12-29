#!/usr/bin/env python3
"""
Draws the app's icon: a golden star over a town of the Classical Age.

    tools/art/icon.py

Writes client/Assets/Astra/Icon: icon.png for everybody, and the two layers of which a phone since Android 8 makes its own shape.
The town comes from ccc-assets, sky and star are drawn here. Needs numpy and Pillow. The same input gives the same output.
"""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import import_art as art

TOWN = 'TownCenter_3m_4'
FINE = 4                 # drawn so many times larger, then made small
LAYER, ICON = 432, 512   # 108 dp at the finest density; a phone shows the middle 72 dp and may cut off all but a circle of 66 dp


def sky(side):
    """Night above, the last light behind the roofs, and a few stars at fixed places."""
    stops = [(0, (13, 20, 58)), (.38, (37, 47, 112)), (.6, (128, 74, 126)), (.74, (232, 128, 74)), (.84, (255, 190, 98)), (1, (255, 206, 120))]
    y = np.linspace(0, 1, side)
    rows = np.column_stack([np.interp(y, [s for s, _ in stops], [c[i] for _, c in stops]) for i in range(3)])
    im = Image.fromarray(np.repeat(rows[:, None, :], side, 1).round().astype(np.uint8), 'RGB').convert('RGBA')
    stars = ImageDraw.Draw(im)
    rng = np.random.default_rng(18)
    for x, y, r in zip(rng.random(46), rng.random(46) * .5, rng.random(46)):
        r = side * (.0012 + .0022 * r)
        stars.ellipse([x * side - r, y * side - r, x * side + r, y * side + r], fill=(255, 246, 214, 255))
    return im


def star(side, middle, size):
    """Five points with a lit and a shaded half each, and a glow around them."""
    x, y = middle
    corner = lambda i: (x + math.sin(i * math.pi / 5) * size * (1 if i % 2 == 0 else .42), y - math.cos(i * math.pi / 5) * size * (1 if i % 2 == 0 else .42))
    glow, body = Image.new('RGBA', (side, side), (255, 214, 110, 0)), Image.new('RGBA', (side, side))
    around = Image.new('L', (side, side))
    ImageDraw.Draw(around).polygon([corner(i) for i in range(10)], fill=235)
    glow.putalpha(around.filter(ImageFilter.GaussianBlur(size * .22)))
    draw = ImageDraw.Draw(body)
    draw.polygon([(x + (px - x) * 1.09, y + (py - y) * 1.09) for px, py in map(corner, range(10))], fill=(132, 72, 14, 255))
    for i in range(10):
        lit = i % 2 == 1  # the half to the left of a point
        draw.polygon([(x, y), corner(i), corner(i + 1)], fill=(255, 226, 112, 255) if lit else (238, 164, 34, 255))
    glow.alpha_composite(body)
    return glow


def town(width):
    im = art.worn(art.trimmed(art.named(TOWN, 1)), art.looks.SIDES['own'])
    return art.soft(im, (round(width), round(im.height * width / im.width)))


def main():
    side = LAYER * FINE
    back, front = sky(side), Image.new('RGBA', (side, side))
    house = town(side * .56)
    front.alpha_composite(house, (round(side * .485 - house.width / 2), round(side * .79 - house.height)))
    front.alpha_composite(star(side, (side * .5, side * .355), side * .15))
    out = os.path.join(art.HERE, '../../client/Assets/Astra/Icon/')
    os.makedirs(out, exist_ok=True)
    art.soft(back, (LAYER, LAYER)).convert('RGB').save(out + 'icon-back.png')
    art.soft(front, (LAYER, LAYER)).save(out + 'icon-front.png')
    whole, edge = Image.alpha_composite(back, front), side // 6
    art.soft(whole.crop((edge, edge, side - edge, side - edge)), (ICON, ICON)).convert('RGB').save(out + 'icon.png')
    print('icon.png, icon-back.png, icon-front.png')


if __name__ == '__main__': main()
