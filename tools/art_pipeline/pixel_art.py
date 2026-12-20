"""Crisp native-resolution painting, wrapped stone, ornate frames and sprite strips."""
from math import tau
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .common import save_png, write_json

VOID, SLATE, SILVER = "#0A0D10", "#1A2228", "#44525B"
DEEP, JADE, MINT, VIOLET = "#0F5C42", "#2AD69F", "#B8FFF0", "#5A2C82"
STEEL, ICE, SHADE = "#819EAB", "#D4F5F5", "#152334"


def outline(im, ink=VOID):
    base = Image.new("RGBA", im.size, ink)
    base.putalpha(im.getchannel("A").filter(ImageFilter.MaxFilter(3)))
    base.alpha_composite(im)
    return base


def gem(draw, x, y, radius, colors=(DEEP, JADE, MINT)):
    r = radius
    a, b, c = colors
    draw.polygon([(x, y-r), (x+r, y), (x, y+r), (x-r, y)], a)
    draw.polygon([(x, y-r), (x+r-1, y), (x, y+r-1), (x-r, y)], b)
    draw.polygon([(x, y-r), (x, y), (x-r, y)], c)
    draw.line((x+1, y, x, y+r-1), a)
    draw.point((x, y-1), ICE)


def icon(name, size=16):
    if size not in (16, 32):
        raise ValueError("icons are 16 or 32 px")
    im = Image.new("RGBA", (size, size))
    d = ImageDraw.Draw(im)
    if size == 32:
        if name != "reliquary":
            raise ValueError(name)
        for x, sign in ((3, 1), (28, -1)):
            d.polygon([(x, 7), (x+12*sign, 19), (x+12*sign, 26), (x+3*sign, 22)], SILVER)
            d.line([(x, 7), (x+3*sign, 20), (x+11*sign, 24)], ICE if sign > 0 else STEEL, 2)
            d.line([(x+2*sign, 11), (x+5*sign, 19), (x+10*sign, 22)], DEEP, 2)
            gem(d, x+5*sign, 13, 2)
        gem(d, 15, 16, 12, (SILVER, STEEL, ICE))
        gem(d, 15, 16, 10, (SHADE, SLATE, SILVER))
        gem(d, 15, 16, 7)
        gem(d, 15, 5, 2)
        gem(d, 15, 27, 2)
    elif name == "mirror_ward":
        d.polygon([(2, 4), (7, 1), (13, 4), (12, 10), (8, 14), (3, 10)], STEEL)
        d.line([(3, 10), (2, 4), (7, 1), (11, 3)], ICE)
        d.polygon([(4, 5), (7, 3), (11, 5), (10, 10), (8, 12), (5, 9)], SHADE)
        gem(d, 7, 7, 3)
        d.line((8, 10, 8, 12), JADE)
    elif name == "borrowed_stride":
        for x, y, length, color in [(1, 2, 11, MINT), (1, 5, 9, JADE), (2, 8, 6, STEEL)]:
            d.polygon([(x, y), (x+length, y), (x+length-2, y+3), (x+4, y+2)], DEEP)
            d.line((x, y, x+length, y), color)
            d.line((x+2, y+1, x+length-2, y+1), JADE)
        d.line((5, 13, 13, 3), ICE, 2)
        gem(d, 10, 9, 3)
    elif name == "silver_echo":
        for y, color in ((9, STEEL), (6, JADE), (3, MINT)):
            d.ellipse((1, y, 14, y+5), outline=color)
            d.line((2, y+1, 4, y), ICE)
        d.line((8, 2, 8, 12), SLATE, 3)
        gem(d, 8, 7, 2, (DEEP, JADE, MINT))
    elif name == "eclipse":
        d.ellipse((1, 1, 13, 13), JADE)
        d.ellipse((4, 2, 14, 12), VIOLET)
        d.ellipse((5, 2, 14, 11), SHADE)
        d.arc((1, 1, 13, 13), 105, 253, MINT)
        gem(d, 10, 7, 3)
        d.point((13, 2), ICE)
        d.point((12, 13), JADE)
    elif name == "sin_relic":
        d.line([(1, 4), (4, 11), (11, 11), (14, 4), (10, 7), (8, 2),
                (5, 7), (1, 4)], STEEL)
        d.line((4, 13, 11, 13), SILVER)
        d.line((2, 5, 4, 10), ICE)
        d.line((8, 7, 8, 9), STEEL)
    elif name == "sin_mark":
        d.line([(1, 8), (7, 3), (14, 8), (8, 13), (1, 8)], STEEL)
        d.line([(1, 8), (7, 3), (12, 6)], "#ADC2C6")
        d.ellipse((5, 5, 10, 11), outline=STEEL)
        d.line((7, 7, 7, 9), ICE)
    else:
        raise ValueError(name)
    return outline(im)


def stone(seed=8, phase=0.0):
    """Periodic Voronoi ridges: all distances use the 16-pixel torus."""
    rng = np.random.default_rng(seed)
    y, x = np.mgrid[0:16, 0:16]
    sites = rng.uniform(0, 16, (7, 2))
    dist = np.array([np.hypot((x-a+8) % 16-8, (y-b+8) % 16-8) for a, b in sites])
    first, second = np.sort(dist, axis=0)[:2]
    fissure = second - first < .61
    edge = np.roll(fissure, 1, axis=0) | np.roll(fissure, 1, axis=1)
    shades = [VOID, "#111820", SLATE, "#25313A", "#364852", SILVER, DEEP, JADE, MINT]
    values = rng.integers(1, 4, (16, 16)) + edge * 2
    values[fissure] = 0
    flare = np.cos(tau*(phase + (x+2*y)/16))
    values[fissure & (flare > -.4)] = 6
    values[fissure & (flare > .65)] = 7
    values[fissure & (flare > .97)] = 8
    im = Image.new("RGBA", (16, 16))
    for j, i in np.ndindex(16, 16):
        im.putpixel((i, j), tuple(bytes.fromhex(shades[values[j, i]][1:])))
    return im


def sprite_strip(path: Path, frames, ticks=3):
    if not frames or any(im.size != frames[0].size for im in frames) or ticks < 1:
        raise ValueError("expected equal frames and a positive tick duration")
    w, h = frames[0].size
    sprite = Image.new("RGBA", (w, h*len(frames)))
    for i, frame in enumerate(frames):
        sprite.paste(frame, (0, i*h))
    save_png(sprite, path)
    write_json(path.with_suffix(".png.mcmeta"),
               {"animation": {"width": w, "height": h, "frametime": ticks, "interpolate": False}})


def gothic_frame(width, height):
    if min(width, height) < 40:
        raise ValueError("minimum panel size: 40")
    im = Image.new("RGBA", (width, height))
    d = ImageDraw.Draw(im)
    for off, ink in enumerate((VOID, STEEL, SILVER, SHADE, DEEP, VOID), 5):
        d.rectangle((off, off, width-1-off, height-1-off), outline=ink)
    for x, dx in ((6, 1), (width-7, -1)):
        for y, dy in ((6, 1), (height-7, -1)):
            for p, q in ((1, 0), (0, 1)):
                d.polygon([(x + dx*(p*a+q*b), y + dy*(p*b+q*a))
                           for a, b in ((-3, 0), (12, -3), (8, 0), (4, 4), (0, 4))], SILVER, STEEL)
            gem(d, x+dx, y+dy, 4)
    gem(d, width//2, 6, 6, (SILVER, STEEL, ICE))
    gem(d, width//2, 6, 4)
    return outline(im)
