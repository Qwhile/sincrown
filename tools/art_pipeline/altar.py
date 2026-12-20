"""Java block models, repeatable metal reliefs and floating octagonal halos."""
from itertools import product

import numpy as np
from PIL import Image, ImageDraw

from .common import ASSETS, PREVIEWS, save_png, write_json
from .pixel_art import DEEP, JADE, MINT, SILVER, SLATE, VOID, gem
from .preview_renderer import block_sheet, sheet

BRONZE, GOLD, SUN = "#673F25", "#C59246", "#FFDD8D"
NAMES = ("sin_altar", "ritual_pedestal")


def tile(name):
    im = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(im)
    colors = [VOID, "#131626", "#1C2132", "#292E40", "#383C51", "#53576B"]
    if name == "gilt":
        colors = ["#42242A", BRONZE, "#83522E", "#AF7635", GOLD, SUN]
    rng = np.random.default_rng(204)
    for x, y in product(range(16), repeat=2):
        facet = (x+y*2) % 8
        grade = int(rng.integers(1, 4)) + (facet < 2) + (facet == 1)
        d.point((x, y), colors[grade])
    if name == "gilt":
        for y in (0, 4, 8, 12):
            d.line((0, y, 15, y), SUN)
            d.line((0, y+3, 15, y+3), BRONZE)
            for x in (2, 10):
                d.line([(x-1, y+1), (x, y+2), (x+1, y+1)], BRONZE)
    elif name == "frieze":
        for y in (0, 8):
            for dy, color in enumerate((SILVER, VOID, BRONZE, GOLD, BRONZE, VOID, SLATE, VOID)):
                d.line((0, y+dy, 15, y+dy), color)
            for x in (3, 11):
                gem(d, x, y+3, 3, (BRONZE, GOLD, SUN))
                d.point((x, y+3), DEEP)
    elif name == "iris":
        for flip in (False, True):
            def side(x):
                return 15-x if flip else x
            for y in (0, 15):
                d.line((side(0), y, side(7), y), BRONZE)
            d.line([(side(0), 4), (side(4), 1), (side(7), 4)], GOLD)
            d.line([(side(0), 11), (side(4), 14), (side(7), 11)], BRONZE)
            d.line([(side(1), 7), (side(4), 5), (side(7), 5)], SUN)
            d.line([(side(1), 8), (side(4), 10), (side(7), 10)], GOLD)
        d.polygon([(3, 7), (7, 4), (12, 7), (8, 11)], DEEP)
        gem(d, 8, 7, 4)
        d.line((7, 5, 7, 10), VOID, 2)
        d.point((6, 6), MINT)
    elif name == "pendant":
        for x in (2, 13):
            d.line((x, 0, x, 15), BRONZE)
            d.line((x-1, 2, x-1, 12), GOLD)
        d.polygon([(7, 0), (13, 6), (8, 15), (2, 6)], GOLD)
        d.polygon([(7, 2), (11, 6), (8, 13), (4, 6)], VOID)
        gem(d, 7, 6, 3)
        d.line((8, 10, 8, 11), JADE)
    elif name == "basin":
        for r, c in enumerate([VOID, GOLD, BRONZE, VOID, SILVER, DEEP]):
            d.regular_polygon((7.5, 7.5, 8-r), 8, fill=c)
        for x, y in product((2, 13), repeat=2):
            gem(d, x, y, 2, (BRONZE, GOLD, SUN))
        gem(d, 7, 7, 3)
    elif name == "crystal":
        for x, y in product(range(16), repeat=2):
            d.point((x, y), [DEEP, "#169D76", JADE, MINT][max(0, 3 - (x+y)//7 - (x < y))])
        d.line((0, 0, 15, 0), MINT)
        d.line((0, 1, 0, 15), JADE)
    return im


def model(altar):
    elements = []

    def block(x, y, z, w, h, depth, material, cap=None):
        faces = {}
        for face in ("north", "south", "east", "west", "up", "down"):
            tex = cap if face == "up" and cap else material
            u, v = (0, 0)
            du, dv = 16, 16
            if tex in ("gilt", "frieze", "obsidian"):
                du = min(16, round(w if face not in ("east", "west") else depth))
                dv = min(16, round(depth if face in ("up", "down") else h))
                if tex == "frieze":
                    dv = 8
                elif tex == "gilt":
                    dv = 4
            faces[face] = {"texture": "#" + tex, "uv": [u, v, u+max(1, du), v+max(1, dv)]}
        elements.append({"from": [x, y, z], "to": [x+w, y+h, z+depth], "faces": faces})

    def plate(width, y, h, mat, cap=None):
        block(8-width/2, y, 8-width/2, width, h, width, mat, cap)

    size = 16 if altar else 14
    plate(size, 0, 2, "obsidian")
    plate(size-2, 2, 1, "frieze", "gilt")
    plate(size-4, 3, 1, "obsidian")
    shaft = 10 if altar else 7
    top = 10 if altar else 11
    plate(shaft, 4, top-4, "iris" if altar else "pendant")
    for dx, dz in product((-1, 1), repeat=2):
        x, z = 7 + dx*shaft/2, 7 + dz*shaft/2
        block(x, 4, z, 2, top-4, 2, "obsidian")
        for y in (4, top-1):
            block(x-.1, y, z-.1, 2.2, 1, 2.2, "gilt")
        if altar:
            block(x+.65+dx*.8, 5, z+.65+dz*.8, .7, top-6, .7, "crystal")
    plate(size-4, top, 1, "gilt")
    plate(size-2, top+1, 2, "frieze", "basin")
    # Each band is an open ring, including the diagonal steps. No transparent faces.
    r = 6 if altar else 4
    y = 15 if altar else 15.25
    for side in (-1, 1):
        length = 2*(r-2)
        edge = 8-r if side == -1 else 8+r-1
        block(8-length/2, y, edge, length, 1, 1, "gilt")
        block(edge, y, 8-length/2, 1, 1, length, "gilt")
        for s in (-1, 1):
            x = 8-r+1 if s < 0 else 8+r-3
            z = 8-r+1 if side < 0 else 8+r-3
            block(x, y, z, 2, 1, 2, "gilt")
        for x, z in ((7.25, edge-.25), (edge-.25, 7.25)):
            block(x, y-.35, z, 1.5, 1.7, 1.5, "crystal")
    if altar:
        plate(2, 14.4, 3.2, "crystal")
        plate(1, 17.6, 1, "gilt")
    textures = {key: "sincrown:block/" + key for key in TILES}
    return {"parent": "minecraft:block/block", "textures": dict(textures, particle=textures["obsidian"]),
            "elements": elements}


TILES = ("obsidian", "gilt", "frieze", "iris", "pendant", "basin", "crystal")


def build():
    files = []
    for name in TILES:
        path = ASSETS / "textures/block" / (name + ".png")
        save_png(tile(name), path)
        files.append(path)
    for name in NAMES:
        ref = "sincrown:block/" + name
        write_json(ASSETS / "models/block" / (name + ".json"), model(name == NAMES[0]))
        write_json(ASSETS / "blockstates" / (name + ".json"), {"variants": {"": {"model": ref}}})
        write_json(ASSETS / "models/item" / (name + ".json"), {"parent": ref})
    sheet(files, PREVIEWS / "altar_tiles.png", 4)
    block_sheet(ASSETS, NAMES, PREVIEWS / "altar_models.png")
