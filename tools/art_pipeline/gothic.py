"""Native-pixel brass marquetry, pointed arches, stone canvas, HUD and interactive fittings."""
from math import cos, sin, tau

import numpy as np
from PIL import Image, ImageColor, ImageDraw

from .altar import BRONZE, GOLD, SUN
from .common import ASSETS, PREVIEWS, save_png
from .pixel_art import DEEP, JADE, MINT, SLATE, STEEL, SILVER, VOID, VIOLET, gem
from .preview_renderer import sheet
from .seals import SINS, TONES, badge

BRASS = (BRONZE, GOLD, SUN)
GREEN = (DEEP, JADE, MINT)
STEELWORK = (SLATE, SILVER, STEEL)
INK, PATINA, GILT, NIGHT = "#05090E", "#543D2B", "#A67A41", "#111824"


def stone(w, h, tiled=False):
    y, x = np.mgrid[0:h, 0:w]
    rng = np.random.default_rng(w*67+h)
    rough = rng.integers(-3, 4, (h, w))
    veins = np.sin(tau*(x+y)/32 + np.sin(tau*y/16)) + np.cos(tau*(x-2*y)/32)
    tone = rough + (veins*2).astype(int) + (veins > 1.8)*3
    if tiled:
        u, v = abs((x+16) % 32-16), abs((y+16) % 32-16)
        tone += (u+v == 16)*5 + (u+v == 15)*-4 + (u*v == 0)*2
        tone += ((u-8)**2 + (v-8)**2 == 25)*5
    else:
        tone += (6 - 8*((x/w-.43)**2+(y/h-.41)**2)).astype(int)
    rgb = np.clip(np.array([13, 19, 27]) + tone[:, :, None], 3, 70).astype("uint8")
    return Image.fromarray(rgb).convert("RGBA")


def rim(d, box, colors=BRASS):
    lo, mid, hi = colors
    d.ellipse(box, outline=lo)
    d.arc(box, 126, 322, mid)
    d.arc(box, 199, 259, hi)
    d.arc(box, 51, 74, mid)


def circle(x, y, r):
    return x-r, y-r, x+r, y+r


def frame(w, h, colors=BRASS, ornament=True):
    im = stone(w, h)
    d = ImageDraw.Draw(im)
    lo, mid, hi = colors
    for inset, ink in enumerate((INK, lo, INK, mid, lo, INK)):
        d.rounded_rectangle((inset, inset, w-1-inset, h-1-inset), max(0, 7-inset), outline=ink)
    d.line((9, 3, w-10, 3), hi)
    d.line((9, h-4, w-10, h-4), lo)
    if ornament:
        for x, sign in ((4, 1), (w-5, -1)):
            for y, sy in ((4, 1), (h-5, -1)):
                for i, j in ((1, 0), (0, 1)):
                    def point(a, b):
                        return x+sign*(i*a+j*b), y+sy*(j*a+i*b)
                    d.line([point(0, 0), point(8, 6), point(11, 6), point(14, 3),
                            point(20, 3), point(24, 0)], lo)
                    d.line([point(0, 0), point(7, 4), point(10, 4), point(13, 1), point(19, 0)], mid)
                    d.point(point(9, 2), hi)
                gem(d, x, y, 4, colors)
                gem(d, x, y, 2)
    else:
        for x in (8, w-9):
            gem(d, x, h//2, min(h//2-1, 5), colors)
    for x in (0, w-1):
        for y in (0, h-1):
            d.point((x, y), (0, 0, 0, 0))
    return im


def disc(tracery=False):
    im = stone(224, 224)
    d = ImageDraw.Draw(im)

    def pt(a, r, lateral=0):
        return round(112+r*sin(a)+lateral*cos(a)), round(112-r*cos(a)+lateral*sin(a))

    for r in (111, 110, 108, 104, 102, 100, 81, 79, 64, 61, 53, 36, 32):
        rim(d, circle(112, 112, r), BRASS if r not in (104, 79, 53) else STEELWORK)
    for i in range(168):
        a = i*tau/168
        d.line((pt(a, 104), pt(a, 108 if i%3 == 0 else 106)), GOLD if i%3 == 0 else PATINA)
        if i%4 == 0:
            d.line((pt(a, 55), pt(a, 58)), GILT)
    # Fourteen double ogives, hand cut triangular spandrels and pinned cusps.
    for i in range(14):
        a = i*tau/14
        for s in (-1, 1):
            def arch(r, t):
                return pt(a, r, t*s)
            for off, ink in ((0, INK), (1, PATINA), (3, GILT), (4, INK)):
                d.line([arch(r-off, t) for r, t in [(97, 0), (88, 5), (82, 12), (76, 15),
                                                   (68, 15), (56, 10), (40, 4), (33, 0)]], ink)
            d.line([arch(88, 0), arch(73, 9), arch(64, 6), arch(61, 0)], PATINA)
            d.line([arch(59, 0), arch(44, 6), arch(39, 4), arch(41, 2)], GOLD)
            d.line([arch(53, 12), arch(44, 10), arch(32, 11)], PATINA)
        gem(d, *pt(a, 99), 3, BRASS)
        gem(d, *pt(a, 51), 2, GREEN if i%2 else BRASS)
        if i%2:
            gem(d, *pt(a, 74), 5, BRASS)
            gem(d, *pt(a, 74), 3, GREEN)
            gem(d, *pt(a, 61), 2, BRASS)
    for step in (2, 3):
        d.line([pt(i*step*tau/7, 80) for i in range(8)], PATINA)
    for r in (32, 30, 26):
        d.ellipse(circle(112, 112, r), fill=INK if r == 32 else None)
        rim(d, circle(112, 112, r))
    for i in range(28):
        a = i*tau/28
        d.line([pt(a, 24), pt(a, 17 if i%2 else 12)], DEEP)
    for r, ink in ((15, DEEP), (11, JADE), (8, MINT)):
        d.arc(circle(112, 107, r), 183, 335, ink)
    d.polygon([(87, 107), (111, 95), (137, 107), (112, 118)], VOID, GILT)
    d.line([(89, 107), (102, 100), (112, 99), (122, 100), (135, 107)], SUN)
    gem(d, 112, 107, 9)
    d.polygon([(112, 99), (115, 107), (112, 115), (109, 107)], INK)
    gem(d, 108, 104, 1)
    if not tracery:
        for i in range(7):
            cx, cy = pt(i*tau/7, 80)
            tones = TONES[SINS[(i + SINS.index("envy")) % len(SINS)]]
            d.ellipse(circle(cx, cy, 21), INK)
            for r in (21, 19, 17):
                rim(d, circle(cx, cy, r), tones if r != 19 else BRASS)
        d.rounded_rectangle((74, 122, 150, 137), 7, INK, GILT)
    mask = Image.new("L", im.size)
    ImageDraw.Draw(mask).ellipse(circle(112, 112, 111), fill=50 if tracery else 255)
    im.putalpha(mask)
    return im


def panel():
    im = frame(166, 224)
    d = ImageDraw.Draw(im)
    for y in (33, 77, 121, 165):
        d.line((14, y, 151, y), PATINA)
        d.line((29, y+1, 136, y+1), INK)
        for x in (13, 152):
            gem(d, x, y, 2, BRASS)
    for x in (31, 134):
        gem(d, x, 17, 5, BRASS)
        gem(d, x, 17, 3)
    return im


def bezel(state, tones=GREEN):
    size = {"ultimate": 44, "focus": 48}.get(state, 34)
    im = Image.new("RGBA", (size, size))
    d = ImageDraw.Draw(im)
    c = size//2
    colors = {"locked": STEELWORK, "available": BRASS, "learned": tones,
              "ultimate": (VIOLET, "#AE78D8", SUN), "focus": BRASS}[state]
    lo, mid, hi = colors
    if state == "focus":
        for a in range(0, 360, 90):
            d.arc((2, 2, 45, 45), a+20, a+70, SUN, 2)
    elif state == "ultimate":
        for r, ink in ((21, BRONZE), (20, GOLD), (19, INK), (18, VIOLET)):
            d.regular_polygon((c, c, r), 8, outline=ink)
        for x in (6, size-7):
            for y in (6, size-7):
                gem(d, x, y, 4, colors)
    else:
        d.ellipse((2, 2, size-3, size-3), INK)
        rim(d, (2, 2, size-3, size-3), colors)
        for r, ink in ((14, lo), (13, mid), (12, INK), (11, lo)):
            d.regular_polygon((c-.5, c-.5, r), 8, outline=ink)
        for x in (6, size-7):
            for y in (6, size-7):
                gem(d, x, y, 2, colors)
    for x, y in ((c-1, 3), (3, c-1), (size-4, c-1), (c-1, size-4)):
        gem(d, x, y, 3, colors)
    if state == "locked":
        d.rectangle((13, 27, 19, 32), INK)
        d.arc((13, 24, 19, 31), 180, 360, STEEL)
        d.rectangle((13, 28, 19, 32), SILVER, STEEL)
        d.line((16, 29, 16, 31), VOID)
    elif state == "learned":
        d.ellipse((11, 23, 22, 33), INK, lo)
        d.line([(13, 28), (16, 31), (20, 26)], mid, 2)
        d.line([(13, 27), (16, 30), (20, 25)], hi)
    elif state == "available":
        d.ellipse((11, 23, 21, 33), INK, BRONZE)
        d.line((13, 28, 19, 28), SUN)
        d.line((16, 25, 16, 31), SUN)
    return im


def link(active, tones=GREEN):
    im = Image.new("RGBA", (64, 7))
    d = ImageDraw.Draw(im)
    a, b, c = tones if active else STEELWORK
    for y, color in enumerate((INK, a, b, a, INK), 1):
        d.line((0, y, 63, y), color)
    d.polygon([(25, 3), (32, 0), (39, 3), (32, 6)], VOID, b)
    d.line((30, 3, 34, 3), c)
    return im


def gauge(alert=False, tones=GREEN):
    im = Image.new("RGBA", (120, 14))
    d = ImageDraw.Draw(im)
    colors = ("#8A2246", "#FF653F", "#FFDDAD") if alert else BRASS
    lo, mid, hi = colors
    if not alert:
        d.rectangle((9, 4, 109, 9), INK)
    for i, ink in enumerate((INK, lo, mid, INK)):
        d.line((10, 1+i, 109, 1+i), ink)
        d.line((10, 12-i, 109, 12-i), ink)
    for x in (43, 76):
        d.polygon([(x-2, 1), (x+2, 1), (x, 4)], hi)
        d.polygon([(x-2, 12), (x+2, 12), (x, 9)], mid)
    for x in (6, 113):
        gem(d, x, 6, 6, colors)
        gem(d, x, 6, 4, (INK, lo, hi) if alert else tones)
    return im


def liquid(tones=GREEN):
    low, mid, high = map(ImageColor.getrgb, tones)
    def mix(a, b):
        return tuple((x+y)//2 for x,y in zip(a,b))
    crest, trough = mix(mid, high), mix(low, mid)
    im = Image.new("RGBA", (98, 4))
    for x in range(98):
        wave = sin(tau*x/14)+cos(tau*x/19)
        for y, color in enumerate((high if wave > 1 else crest, mid,
                                   mid if wave > 0 else trough, low)):
            im.putpixel((x, y), color)
    return im


def plaque(w, h):
    im = Image.new("RGBA", (w, h))
    d = ImageDraw.Draw(im)
    for i, color in enumerate((INK, GILT, "#0C111AEF")):
        d.rounded_rectangle((i, i, w-1-i, h-1-i), 5-i, color)
    d.line((5, 1, w//2, 1), SUN)
    if w > 40:
        for x in (5, w-6):
            gem(d, x, h//2, 2, BRASS)
    return im


def live_hud():
    def panel(w, h):
        im = stone(w, h)
        mask = Image.new("L", im.size)
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, w-1, h-1), 6, fill=203)
        im.putalpha(mask)
        d = ImageDraw.Draw(im)
        for i, color in enumerate((INK, GILT, PATINA)):
            d.rounded_rectangle((i, i, w-1-i, h-1-i), 6-i, outline=color)
        for x, sign in ((4, 1), (w-5, -1)):
            for y, dy in ((4, 1), (h-5, -1)):
                d.line((x, y+dy*6, x, y, x+sign*11, y), GOLD)
                d.line((x+sign*10, y, x+sign*13, y-dy*3), SUN if dy > 0 else BRONZE)
                gem(d, x, y, 3, GREEN)
        d.line((15, 1, w//2, 1), SUN)
        return im

    def arrow(down):
        im = Image.new("RGBA", (16, 16))
        d = ImageDraw.Draw(im)
        low, mid, hi = ("#822035", "#FA6553", "#FFD4BE") if down else GREEN
        d.polygon([(1, 9), (7, 1), (8, 1), (14, 9), (10, 9), (10, 14), (5, 14), (5, 9)], mid, INK)
        d.line((6, 13, 6, 8, 3, 8, 7, 3), hi)
        d.line((9, 13, 9, 8, 12, 8, 8, 3), low)
        if down:
            im = im.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
            d = ImageDraw.Draw(im)
            d.line((6, 2, 9, 2), hi)
            d.line((7, 12, 8, 12), low)
        return im

    stats = panel(144, 140)
    d = ImageDraw.Draw(stats)
    d.line((9, 18, 134, 18), PATINA)
    d.line((9, 119, 134, 119), PATINA)
    result = {"live_stats": stats, "guidance": panel(222, 36), "stat_up": arrow(False), "stat_down": arrow(True)}
    preview = Image.new("RGBA", (396, 160), "#304148")
    for name, pos in zip(result, [(10, 10), (164, 10), (167, 58), (193, 58)]):
        preview.alpha_composite(result[name], pos)
    d = ImageDraw.Draw(preview)
    d.text((21, 14), "Combat   /   O", SUN)
    for i, label in enumerate(("Attack", "Rate", "Armor", "Tough.", "Guard", "Shield", "Move", "Damage", "Wealth")):
        y = 30+i*11
        d.text((21, y), label, MINT if i in (0, 5) else "#DCE4EA")
        d.text((75, y), ("16.4", "1.6", "22", "6", "45%", "18", "+12%", "+50%", "x1.65")[i], SUN)
        if i in (0, 5):
            d.text((106, y), "+6.4" if not i else "+12", MINT)
            preview.alpha_composite(result["stat_up"].resize((8, 8), Image.Resampling.NEAREST), (135, y+3))
    d.text((21, 132), "Twin Crown    8s", JADE)
    d.text((176, 15), "06 / 08    Locate the watchtower", SUN)
    d.text((176, 27), "Sneak + use a key   |   2 / 3", MINT)
    save_png(preview.resize((1188, 480), Image.Resampling.NEAREST), PREVIEWS / "live_hud.png")
    return result


def build():
    textures = {"altar_ring": disc(), "altar_panel": panel(), "tracery": disc(True),
                "slate": stone(64, 64, True), "tree_header": frame(320, 32),
                "tree_footer": frame(320, 40), "marks": frame(86, 168),
                "karma_frame": gauge(), "karma_liquid": liquid(), "overload": gauge(True),
                "keycap": plaque(22, 13), "hud_title": plaque(110, 16),
                "difference": frame(68, 17, STEELWORK, False),
                "confirm": frame(136, 24, GREEN, False), "inactive": frame(136, 24, STEELWORK, False),
                "link": link(False), "link_lit": link(True)}
    for name in ("available", "learned", "ultimate", "locked", "focus"):
        textures[name] = bezel(name)
    for name, tones in TONES.items():
        if name != 'envy':
            textures[name + '_link_lit'] = link(True, tones)
        if name in ('sloth', 'gluttony', 'lust', 'pride'):
            textures[name + '_karma'] = gauge(tones=tones)
            textures[name + '_karma_liquid'] = liquid(tones)
        if name in ('gluttony', 'pride'):
            textures[name + '_learned'] = bezel('learned', tones)
    textures.update(live_hud())
    files = {}
    for name, im in textures.items():
        files[name] = ASSETS / "textures/gui" / f"{name}.png"
        save_png(im, files[name])

    def preview(name, keys, columns):
        sheet([files[k] for k in keys.split()], PREVIEWS / (name + ".png"), columns)

    preview("altar_ui", "altar_ring altar_panel", 2)
    preview("tree_ui", "tracery marks", 2)
    preview("tree_bars", "tree_header tree_footer", 1)
    preview("nodes", "slate locked available learned ultimate focus link link_lit", 4)
    preview("hud", "karma_frame karma_liquid overload difference confirm inactive hud_title keycap", 2)
    composite = textures["altar_ring"].copy()
    for i, sin_name in enumerate(SINS):
        angle = (i-4)*tau/7
        x, y = round(112+80*sin(angle)), round(112-80*cos(angle))
        if sin_name == "envy":
            composite.alpha_composite(textures["focus"], (x-24, y-24))
        composite.alpha_composite(badge(sin_name), (x-16, y-16))
    save_png(composite.resize((896, 896), Image.Resampling.NEAREST), PREVIEWS/"ring_composite.png")


def path_preview():
    gui = ASSETS / 'textures/gui'
    board = Image.new('RGBA',(232,42*7),INK)
    for i,name in enumerate(SINS):
        y = i*42
        prefix = '' if name == 'envy' else name + '_'
        def put(key,x,dy,clip=None):
            im = Image.open(gui/(key+'.png')).convert('RGBA')
            if clip: im = im.crop((0,0,clip,4))
            board.alpha_composite(im,(x,y+dy))
        put('seal/'+name,4,5)
        put(prefix+'link_lit',39,18)
        put(prefix+'learned',46,4)
        put('../skill/'+name+'_awakening',55,13)
        put(prefix+'karma' if prefix else 'karma_frame',106,14)
        flow = {'greed':'greed_fever','wrath':'wrath_flow'}.get(name,prefix+'karma_liquid')
        put(flow,117,19,76)
    save_png(board.resize((696,882),Image.Resampling.NEAREST),PREVIEWS/'path_lighting.png')
