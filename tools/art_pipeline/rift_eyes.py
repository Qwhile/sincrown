"""Bake the Mirror Rift atlas. Only the glass iris moves behind the fixed crown."""
from pathlib import Path
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .common import ASSETS, PREVIEWS, save_png, write_json


def unit(x):
    return np.clip(x, 0, 1)


def rgba(rgb, alpha):
    return Image.fromarray(np.dstack((np.clip(rgb, 0, 255), 255*unit(alpha))).astype(np.uint8))


def crown():
    # Offline source plate, not a game texture. Shift emerald towards the skill seal’s jade.
    plate = Image.open(Path(__file__).with_name("envy_seal.webp")).convert("RGB")
    rgb = np.asarray(plate, dtype=np.float32)
    red, green, blue = rgb.transpose(2, 0, 1)
    blue += .31*np.maximum(green-red, 0)
    red += .68*np.maximum(red-green, 0)
    y, x = np.ogrid[-560:592, -768:768]
    # Keep black enamel opaque near bright edges, but let sky through the filigree.
    light = Image.fromarray(rgb.max(axis=2).clip(0, 255).astype(np.uint8))
    glow = np.asarray(light.filter(ImageFilter.GaussianBlur(6)), dtype=np.float32)
    opacity = unit((glow-4)/16) + unit(6*(1.15-(x/570)**2-(y/213)**2))
    opacity = np.maximum(unit(opacity), unit((rgb.max(axis=2)-6)/38))
    # Cut just inside the two pointed bezels. Overlap the iris tile even at max tremor.
    radius = np.hypot(x, y*1.05)
    aperture = unit((218-radius)/18) * unit((y+162-.0006*x*x)/16) * unit((193-y-.0006*x*x)/12)
    frame = rgba(rgb, opacity*(1-aperture))
    iris = rgb[304:816, 512:1024].copy()
    # Shade away the reflected metal from the edge of the moving disc.
    yy, xx = np.ogrid[-256:256, -256:256]
    iris *= unit((202-np.hypot(xx, yy))/15)[..., None]
    iris *= (unit((yy+158)/25)*unit((190-yy)/12))[..., None]
    return frame, rgba(iris, unit((242-np.hypot(xx, yy))/8))


def watcher(kind, bloodshot):
    """The aperture is clipped at draw time; the iris never scales with the lids."""
    y, x = np.mgrid[-128:128, -128:128]
    r, a = np.hypot(x, y), np.arctan2(y, x)
    shade = unit(1-(x/123)**2-(y/77)**2-.002*y)
    base = [22, 7, 21] + shade[..., None]*([236, 178, 157] if bloodshot else [169, 213, 203])
    ball = Image.fromarray(base.astype(np.uint8))
    d = ImageDraw.Draw(ball)
    rng = random.Random(436+kind)
    for side in (-1, 1):
        for i in range(19 if bloodshot else 4):
            px, py = 128+side*rng.randint(71, 116), rng.randint(85, 171)
            for j in range(rng.randint(4, 10)):
                nx, ny = px-side*rng.randint(4, 11), py+rng.randint(-6, 6)
                d.line((px, py, nx, ny), "#87132a" if bloodshot else "#835060", 2 if j < 3 else 1)
                if rng.random() < .44:
                    d.line((nx, ny, nx-side*9, ny+rng.choice((-8, 8))), "#a13444")
                px, py = nx, ny
    # Striated iris, limbal ring and three distinct silhouettes.
    ray = .72+.16*np.sin(49*a+r*.24)+.11*np.sin(93*a-r*.42)
    light = (ray*unit((48-r)/12)*unit(r/16)+.28*np.exp(-((r-44)/1.4)**2))
    if kind == 0:
        pupil = np.abs(x) < 12*unit(1-(y/43)**2)**1.5
        color = [47, 253, 165]
    elif kind == 1:
        # Convex compound eye with staggered hexagonal facets.
        row = np.rint(y/13)
        dx, dy = (x+8*(row%2)+8)%16-8, y-row*13
        light = unit(1-np.hypot(dx+2, dy+2)/9)*unit((48-r)/7)
        pupil = np.maximum(abs(dx), abs(dx)*.5+abs(dy)*.87) > 6.8
        color = [255, 54, 72]
    else:
        pupil = (np.sin(.41*r-a) < .14) | (r < 6)
        color = [186, 128, 255]
        light = .4+.7*light
    iris = [6, 6, 16] + (light*~pupil)[..., None]*color
    rgb = np.where((r < 49)[..., None], iris, np.asarray(ball)).astype(float)
    rgb += (195*np.exp(-((x+18)**2+(y+19)**2)/24))[..., None]
    rgb *= (.48+.52*unit((54-abs(y)-.0036*x*x)/22))[..., None]
    return rgba(rgb, np.ones_like(x))


def details():
    # Sample this ridge in either direction along the curved lip of each lid.
    rim = Image.new("RGBA", (256, 256))
    d = ImageDraw.Draw(rim)
    rng = random.Random(11)
    for x in range(12, 245):
        ridge = 111 + round(3*np.sin(x*.23)) + rng.randrange(-2, 3)
        d.line((x, ridge, x, 131), "#050912")
        d.line((x, ridge+1, x, 119), "#104538")
        d.line((x, 121, x, 125), "#2e8068")
        d.line((x, 124, x, 125), "#b7e7d6" if x%37 < 19 else "#69b8a4")
    for x in range(16, 244, 9):
        tip = x+(x-128)//8+rng.randint(-6, 6), rng.randint(92, 117)+abs(x-128)//11
        d.polygon([(x-7, 119), tip, (x+6, 122)], "#06161c")
        d.line((x-5, 118, *tip), "#298770", 2)
        d.line((x-4, 118, x, 120), "#80bcac", 1)
    tears = Image.new("RGBA", (256, 256))
    d = ImageDraw.Draw(tears)
    for x, end, size in [(21, 204, 4), (64, 230, 6), (79, 207, 2), (165, 245, 5), (222, 188, 3)]:
        start = 128+int(52*(1-((x-128)/116)**2))
        for i in range(end-start):
            center = x+round(1.9*np.sin(i*.1+x))
            width = round(size*(.3+2.1*np.exp(-i/7)+.66*np.exp((i+start-end)/5)))
            d.line((center-width, start+i, center+width, start+i), "#500419", 1)
            d.point((center-width//2, start+i), "#c7182b")
        d.ellipse((center-size, end-size, center+size, end+size+2), "#7e071d", "#320217")
        d.line((center-2, end-2, center-2, end+1), "#fe897f", 2)
    return rim, tears


def sample(tiles, style, opened, bleeding):
    """Contact sheet using the renderer’s cropped UVs, not vertically scaled eyes."""
    y, x = np.mgrid[:256, :256]
    height = np.rint(52*opened*unit(1-((x-128)/116)**2)).astype(int)
    image = tiles[style].copy()
    image.putalpha(Image.fromarray((255*(abs(y-128) < height)).astype(np.uint8)))
    for sign in (-1, 1):
        v = (y-128)*sign+height+128
        stripe = np.asarray(tiles[6])[v.clip(0, 255), x].copy()
        stripe[abs(x-128) > 116] = 0
        image.alpha_composite(Image.fromarray(stripe))
    if bleeding:
        drops = tiles[7].resize((256, round(256*opened)))
        image.alpha_composite(drops, (0, 128-drops.height//2))
    return image


def build(sky):
    frame, iris = crown()
    tiles = [watcher(i, veins) for veins in (False, True) for i in range(3)] + list(details())
    atlas = Image.new("RGBA", (1536, 1664))
    atlas.paste(frame)
    atlas.paste(iris, (0, 1152))
    for i, tile in enumerate(tiles):
        atlas.paste(tile, (512+256*(i%4), 1152+256*(i//4)))
    path = ASSETS/"textures/environment/rift_eyes.png"
    save_png(atlas, path)
    write_json(path.with_suffix(".png.mcmeta"), {"texture": {"blur": True, "clamp": True}})
    board = sky.crop((320, 28, 704, 250)).resize((1536, 888)).convert("RGBA")
    main = Image.new("RGBA", frame.size)
    main.alpha_composite(iris, (512, 304))
    main.alpha_composite(frame)
    board.alpha_composite(main.resize((992, 744), Image.Resampling.LANCZOS), (272, 0))
    for i in range(6):
        side = sample(tiles, i, 1, i in (0, 4, 5))
        board.alpha_composite(side, (1280*(i%2), 219*(i//2)))
    for i, opened in enumerate((.05, .34, .82, 1, .6, .18)):
        board.alpha_composite(sample(tiles, 3, opened, False), (256*i, 650))
    save_png(board.convert("RGB"), PREVIEWS/"rift_eyes.png")
