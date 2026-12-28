"""Sunken Treasury: a drifting vault of amber cloud behind the fixed eastern Assize.

Draw the monument in the tangent plane used by TreasurySky, not on the lat/long
seam at +X. Pixel (1024, 1552) is due east at zero elevation. The last 128 rows
are reserved for the moving light sprite, outside the visible painting.
"""
from math import atan2, cos, hypot, pi, sin, tau
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .common import ASSETS, PREVIEWS, save_png, write_json

ENV = ASSETS / "textures/environment"
C, PIVOT, ARM, SLOPE = 1024, 774, 600, .155
FOCAL, RISE = 960, 528
FOG = (48, 32, 42)
INK, DEEP, OXIDE, COPPER = "#100c18", "#301825", "#68311e", "#b45b21"
AMBER, GOLD, PEARL = "#f19f37", "#ffda79", "#fff3bd"


def clouds(w, h, seed):
    """Wrapped bicubic noise, from continental shelves down to eroded edges."""
    rng = np.random.default_rng(seed)
    field = np.zeros((h, w), np.float32)
    for n in (4, 8, 16, 32, 64, 128, 256, 512):
        tile = np.pad(rng.standard_normal((n, 2*n), dtype=np.float32), 2, mode="wrap")
        layer = Image.fromarray(tile).resize((w, h), Image.Resampling.BICUBIC, box=(2, 2, 2*n+2, n+2))
        field += np.asarray(layer)*(4/n)**.62
    return field


def vault():
    w, h = 2048, 1024
    a = np.linspace(0, tau, w, dtype=np.float32)[None, :]
    v = np.arange(h, dtype=np.float32)[:, None]/h
    smoke = clouds(w, h, 723)
    curl = clouds(w, h, 391)
    field = np.empty((h, w, 3), np.float32)
    field[:] = (13, 10, 25)
    belt = v-.34 + .046*np.sin(3*a+.4*curl) + .018*smoke
    field += np.exp(-(belt/.19)**2)[..., None]*(34, 13, 19)
    field += np.exp(-((belt-.025)/.085)**2)[..., None]*(52, 21, 4)
    rim = np.exp(-((belt+.03)/.038)**2)*np.clip(1+.62*curl, 0, 2.3)
    field += rim[..., None]*(46, 26, 9)
    field += np.exp(-((v-.63+.041*smoke)/.075)**2)[..., None]*(31, 11, 20)
    # Backlit ridges in front of a low furnace, not an evenly lit star field.
    soot = np.clip(1.6*smoke+.67*curl+.7, 0, 1)*np.exp(-((belt-.056)/.13)**2)
    field *= 1-.63*soot[..., None]
    rng = random.Random(894)
    dust = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(dust)
    for i in range(5400):
        x, y = rng.randrange(6, w-6), rng.randrange(28, 836)
        tint = rng.choice((OXIDE, COPPER, "#563447", "#975342", AMBER))
        if i % 24 == 0:
            d.line((x, y-rng.randrange(5, 44), x, y), "#462319")
            d.line((x, y-3, x, y), COPPER)
        if i % 89 == 0:
            d.line((x, y-4, x, y+4), AMBER)
            d.line((x-2, y, x+2, y), AMBER)
            tint = PEARL
        d.point((x, y), tint)
    for r in (2, 9):
        field += np.asarray(dust.filter(ImageFilter.GaussianBlur(r)))*.78
    field += np.asarray(dust)
    haze = np.exp(-((v-.5)/.062)**2)[..., None]
    field *= 1-haze
    field += haze*FOG
    poles = np.clip(np.minimum(v, 1-v-1/h)/.07, 0, 1)[..., None]
    field = field*poles+(1-poles)*(13, 10, 25)
    field[:, -1] = field[:, 0]
    return Image.fromarray(np.clip(field, 0, 255).astype("uint8"))


def oval(x, y, w, h):
    return x-w, y-h, x+w, y+h


def jewel(d, x, y, w, h, ruby=False):
    """Kite-cut stones, lit from the upper left."""
    a, b, c, e = (x, y-h), (x+w, y), (x, y+h), (x-w, y)
    mid = x-.19*w, y-.24*h
    colors = ("#ee4033", "#9c1228", "#5a112b", "#ff9449") if ruby else (GOLD, COPPER, AMBER, PEARL)
    for p, q, k in zip((a, b, c, e), (b, c, e, a), colors):
        d.polygon((p, q, mid), k)
    d.line((e, a, b), PEARL, max(1, int(w/11)))
    d.line((b, c, e), AMBER, max(1, int(w/14)))


def gild(d, points, w):
    for color, width in ((INK, w+5), (COPPER, w+2), (GOLD, w), (OXIDE, w*.55), (AMBER, w*.2)):
        d.line(points, color, max(1, int(width)), joint="curve")


def chain(d, start, end, sag=0, size=1.):
    x, y = start
    dx, dy = end[0]-x, end[1]-y
    n = round(hypot(dx, dy)/(13*size))
    for i in range(n):
        t = (i+.5)/n
        px, py = x+dx*t, y+dy*t+4*sag*t*(1-t)
        a = atan2(dy+4*sag*(1-2*t), dx)
        u, v = size*cos(a), size*sin(a)
        def pt(f, g):
            return px+u*f-v*g, py+v*f+u*g
        link = [pt(-9, 0), pt(-4, -4), pt(5, -4), pt(9, 0), pt(4, 4), pt(-5, 4), pt(-9, 0)]
        d.line(link, DEEP, max(2, round(6*size)))
        d.line(link, AMBER, max(1, round(3*size)))
        d.line(link[:3], PEARL, max(1, round(1.5*size)))
        d.line([pt(4, 0), pt(11, 0)], GOLD, max(1, round(3*size)))


def aureole(d, rng):
    def radial(a, r):
        return C+r*cos(a), PIVOT+r*sin(a)
    for i in range(320):
        a = rng.random()*tau
        r = rng.uniform(120, 344)
        d.line((radial(a, r), radial(a, r+rng.uniform(35, 318))), rng.choice((DEEP, OXIDE, OXIDE, COPPER)))
    for r, w, tint in ((284, 3, AMBER), (293, 1, GOLD), (315, 2, COPPER), (431, 3, COPPER),
                       (438, 1, GOLD), (470, 1, AMBER), (511, 2, OXIDE)):
        for i in range(12):
            if r < 420 or rng.random() > .18:
                d.arc(oval(C, PIVOT, r, r), 30*i+1, 30*i+29, tint, w)
    for i in range(180):
        a = tau*i/180
        r = 476 if i % 5 == 0 else 452
        d.line([radial(a, 441), radial(a, r)], GOLD if i % 5 == 0 else COPPER, 2)
        if i % 15 == 0:
            d.polygon([radial(a, 403), radial(a+.026, 468), radial(a, 544), radial(a-.026, 468)], OXIDE, GOLD)
            d.line((radial(a, 424), radial(a, 571)), GOLD, 2)
            jewel(d, *radial(a, 468), 6, 10)
        if i % 3 == 0:
            d.line([radial(a, 316), radial(a, 331 if i % 15 else 355)], AMBER, 3)
    for s in (-1, 1):
        for i in range(12):
            a = -.3-i*.084
            x, y = C+s*511*cos(a), PIVOT+511*sin(a)
            d.line((x, y, x, y+85+i*8), OXIDE)
            jewel(d, x, y+85+i*8, 3, 9)


def tower(d):
    d.polygon([(C-446, 1884), (C-324, 1632), (C, 1292), (C+324, 1632), (C+446, 1884)], INK)
    # Stepped piers continue BELOW the horizon, the islands can never expose a flat foot.
    for s in (-1, 1):
        def p(x, y):
            return C+s*x, y
        for i in reversed(range(5)):
            x, y, w = 55+i*65, 1160+i*66, 76-i*6
            d.polygon([p(x-w, 1870), p(x-w, y+193), p(x, y+44), p(x+w, y+249), p(x+w+95, 1870)], INK, COPPER, 5)
            gild(d, [p(x+w, y+387), p(x+w, y+240), p(x, y+68), p(x, y-54)], 8)
            jewel(d, *p(x, y-54), 7, 39)
            for n in range(-2, 3):
                u, v = x+n*10, y+157+abs(n)*23
                d.line([p(u, v), p(u, 1830+20*n)], COPPER if n%2 else GOLD, 4)
            jewel(d, *p(x, y+42), 13, 60)
            for j in range(3):
                d.line((p(x-w, y+260+12*j), p(x+w, y+260+12*j)), AMBER, 5)
        # Fluted shaft with lancet recesses, ribs and flying buttresses.
        d.polygon([p(-1, 1360), p(-1, 200), p(58, 587), p(49, 980), p(89, 1260), p(148, 1375)], OXIDE)
        for i, k in enumerate((GOLD, AMBER, DEEP, COPPER, PEARL, OXIDE, AMBER, DEEP)):
            u = i*7
            d.line([p(u+1, 490), p(u+1, 950), p(1.54*u, 1260), p(2.9*u, 1390)], k, 7)
        for j in (0, 1):
            a, b = 88+j*40, 931+j*75
            gild(d, [p(46, b-87), p(a, b+44), p(a, b+193), p(a+32, b+281), p(a+117, b+371)], 13-j*4)
            d.polygon([p(a-9, b+100), p(a, b-80), p(a+9, b+97)], COPPER, GOLD, 3)
            jewel(d, *p(a, b+102), 12, 31, True)
        for y, w in ((527, 64), (943, 65), (1210, 96), (1290, 113), (1380, 172), (1433, 207)):
            for j, k in enumerate((GOLD, COPPER, INK, AMBER, OXIDE, GOLD)):
                d.line((p(0, y+j*6), p(w-8*sin(pi*j/5), y+j*6-10)), k, 6)
            jewel(d, *p(w-15, y+6), 8, 16, True)
        # A crown of staggered gilded spires above the pivot.
        for i in reversed(range(4)):
            x, y = 34*i, 104+i*88
            d.polygon([p(x, y), p(x+19, y+140), p(x+15, 546), p(13, 668), p(x-15, 537), p(x-19, y+140)], DEEP, AMBER, 3)
            gild(d, [p(x, y+10), p(x, 506), p(0, 641)], 6)
            for j in (0, 1):
                jewel(d, *p(x, y+108+j*48), 9, 27, j == 1)
        gild(d, [p(32, 732), p(111, 619), p(167, 469), p(167, 411)], 15)
        jewel(d, *p(167, 429), 13, 56)
    for y, w, h in ((338, 24, 159), (497, 37, 69), (1053, 34, 115), (1339, 44, 69)):
        jewel(d, C, y, w, h)
        jewel(d, C, y, w*.64, h*.78, True)


def fulcrum(d, x, y, r):
    for scale, color in ((1, INK), (.965, GOLD), (.92, OXIDE), (.87, AMBER), (.82, DEEP), (.67, COPPER), (.62, INK)):
        d.ellipse(oval(x, y, r*scale, r*scale), color)
    for i in range(32):
        a = i*tau/32
        d.line([(x+k*r*cos(a), y+k*r*sin(a)) for k in (.69, .88 if i%4 else .99)], GOLD, max(2, int(r*.025)))
    jewel(d, x, y, r*.6, r*1.16)
    jewel(d, x, y, r*.47, r*.92, True)
    jewel(d, x, y, r*.19, r*.48)


def beam(d, s):
    # All facets and tracery share the slope of the broken equilibrium.
    def p(x, y):
        return C+s*x, PIVOT+s*SLOPE*x+y
    def path(points):
        return [p(x, y) for x, y in points]
    spine = [(68, -46), (213, -5), (455, 11), (594, -17), (730, -85), (644, 15),
             (489, 59), (266, 73), (63, 48)]
    d.polygon(path(spine), DEEP, INK, 9)
    gild(d, path(spine[:5]), 17)
    gild(d, path(spine[4:]), 12)
    for i in range(15):
        x = 107+31*i
        y = 31-26*((x-327)/246)**2
        jewel(d, *p(x, y), 14, 19 if i%3 else 25, not i%3)
    # The openwork upper rail forks into feathered, upturned tips.
    ridge = [(17, -197), (159, -85), (334, -24), (473, -23), (648, -96), (729, -174)]
    for a, b in ridge[1:-1]:
        gild(d, [p(a, b), p(a-37, -8), p(a+40, -5)], 7)
    for i in range(5):
        x = 450+i*44
        d.polygon(path([(x, -26), (x+102-i*12, -112-i*20), (x+54, -49), (x+21, -16)]), COPPER, GOLD, 3)
    gild(d, path(ridge), 10)
    for i in (1, 4, 5):
        jewel(d, *p(*ridge[i]), 11, 39)
    chain(d, p(86, 51), p(526, 42), 89, .76)
    chain(d, p(166, 72), p(452, 56), 118, .57)
    for x, drop in ((193, 175), (301, 223), (410, 158), (698, 82)):
        d.line([p(x, -40), p(x, drop)], AMBER, 2)
        jewel(d, *p(x, drop), 8, 24, True)
    fulcrum(d, *p(ARM, -9), 45)


def feather(d, x, y):
    # One white feather against a fortune. The tip of the quill touches the pan.
    for s in (-1, 1):
        for i in range(17):
            t = i/17
            u, v = x-47+78*t+18*t*t, y-23-112*t
            w = (11+21*sin(pi*t))*(1-t**5)
            d.polygon([(u, v), (u-.58*s*w-2+25*t, v-.46*s*w-31), (u-.56*s*w+8, v-.43*s*w-6),
                       (u+9, v-9)], PEARL if s == 1 else GOLD)
    d.line([(x-55, y+1), (x-30, y-56), (x+12, y-110), (x+64, y-157)], "#fffde7", 4)


def pan(d, s, rng):
    x, pin = C+s*ARM, PIVOT+s*round(ARM*SLOPE)
    y = pin+355
    for spread in (-178, 0, 178):
        chain(d, (x, pin+24), (x+spread, y), size=.77 if spread == 0 else 1.1)
    for dy in (60, 138, 217, 298):
        for sign in (-1, 1):
            jewel(d, x+sign*178*(dy-24)/331, pin+dy, 8, 20, True)
    # Hammered bowl with a stepped lip and an engraved sunburst.
    d.ellipse(oval(x, y, 188, 21), DEEP, GOLD, 5)
    if s == 1:
        for row in reversed(range(11)):
            for i in range(17-row):
                u, v = x+(i-8+row*.5)*17+rng.uniform(-9, 9), y-row*9+rng.uniform(-6, 6)
                d.ellipse(oval(u, v, 13, 7), OXIDE, DEEP, 2)
                d.ellipse(oval(u, v-4, 13, 5), rng.choice((COPPER, AMBER, AMBER, GOLD)), GOLD, 2)
                if rng.random() < .1:
                    jewel(d, u, v-7, 11, 14, True)
    else:
        feather(d, x, y)
    rim = [(x-192, y), (x-161, y+42), (x-77, y+79), (x, y+92), (x+77, y+79), (x+161, y+42), (x+192, y)]
    d.polygon(rim, OXIDE, INK, 6)
    for i in range(-9, 10):
        d.line([(x+i*18, y+10), (x+i*13, y+86-.51*i*i)], AMBER if i%2 else COPPER, 8)
    gild(d, rim, 9)
    for offset, width in ((19, 5), (0, 15)):
        gild(d, [(x-201, y+offset-9), (x-128, y+offset+3), (x, y+offset+9),
                 (x+128, y+offset+3), (x+201, y+offset-9)], width)
    for i in range(-2, 3):
        jewel(d, x+i*74, y+47-6*i*i, 14, 22, True)
        length = (146, 101, 67)[abs(i)]
        d.line((x+i*74, y+43, x+i*74, y+length), AMBER, 3)
        jewel(d, x+i*74, y+length, 7, 19)
    jewel(d, x, y+64, 26, 63)
    jewel(d, x, y+64, 17, 46, True)
    for u in (x-179, x+179):
        jewel(d, u, y, 15, 33)


def briar(d, rng, knots, width, end_width=0):
    """Sweep a tapered, fluted black cane along a Catmull-Rom spline."""
    points = np.array([knots[0], *knots, knots[-1]], dtype=float)
    t = np.arange(12)[:, None]/12
    curve = np.vstack([b+.5*t*((c-a)+t*((2*a-5*b+4*c-e)+t*(3*(b-c)+e-a)))
                       for a, b, c, e in zip(points, points[1:], points[2:], points[3:])] + [points[-1:]])
    lengths = np.r_[0, np.cumsum(np.linalg.norm(np.diff(curve, axis=0), axis=1))]
    tangent = np.gradient(curve, axis=0)
    tangent /= np.linalg.norm(tangent, axis=1)[:, None]
    normal = np.column_stack((-tangent[:, 1], tangent[:, 0]))
    radius = end_width+(width-end_width)*(1-lengths/lengths[-1])**.67
    radius *= 1+.1*np.sin(lengths*.072)
    dist, sign = width, 1
    while dist < lengths[-1]-18:
        j = np.searchsorted(lengths, dist)
        u, v, r = tangent[j], normal[j]*sign, radius[j]
        scale = max(16, min(61, 3.1*r))*rng.uniform(.74, 1.5)
        base = curve[j]+v*r*.42
        tip = base+scale*(v+u*rng.uniform(.18, 1.17))
        bend = base+scale*(v*.62-u*.09)
        spine = [base-u*.36*scale, bend-u*.09*scale, tip, bend+u*.15*scale, base+u*.3*scale]
        d.polygon([tuple(p) for p in spine], "#080811", "#421a26", 2)
        d.line([tuple(p) for p in spine[:3]], "#773028", 2)
        sign *= -1
        dist += rng.uniform(1.4, 2.4)*r+22
    side = normal*radius[:, None]
    d.ellipse(oval(*curve[0], width, width), "#080811")
    for a, b, color in ((-1, 1, "#080811"), (-.96, -.81, "#582236"), (-.77, -.59, "#26192a"), (.72, .86, "#321626")):
        edge = np.vstack((curve+a*side, (curve+b*side)[::-1]))
        d.polygon([tuple(p) for p in edge], color)
    if width > 18:
        # Narrow crimson fissures twist along the bark instead of cutting across a join.
        seam = curve+side*np.sin(.022*lengths[:, None])*.55
        d.line([tuple(p) for p in seam], "#602231", 2)
        for _ in range(3):
            j = rng.randrange(len(curve)//2)
            x, y = curve[j] + normal[j]*rng.uniform(-.6, .6)*radius[j]
            jewel(d, x, y, 3, 7, True)


def thicket(d, rng):
    # Two exposed turns of one cane, with the return hidden behind the shaft.
    briar(d, rng, [(678, 1750), (804, 1514), (924, 1443), (1116, 1391),
                   (1210, 1321), (1220, 1263)], 35, end_width=22)
    briar(d, rng, [(840, 1167), (905, 1198), (1055, 1160), (1175, 1098),
                   (1184, 975), (1146, 896), (1165, 820), (1231, 742), (1240, 665)], 21)
    # The corruption follows the underside of the loaded arm. Leave the seal,
    # the feather arm and the line of gems across the beam legible.
    briar(d, rng, [(1155, 925), (1246, 910), (1385, 900), (1460, 835),
                   (1470, 774), (1528, 710), (1614, 651)], 16)
    briar(d, rng, [(1452, 850), (1497, 890), (1584, 926), (1680, 910), (1722, 860)], 10)
    for w, path in (
        (16, [(870, 1472), (798, 1406), (778, 1321), (731, 1260), (670, 1248)]),
        (14, [(1192, 1337), (1278, 1307), (1332, 1221), (1402, 1184)]),
        (11, [(914, 1203), (837, 1164), (812, 1084), (761, 1042)]),
        (9, [(1188, 1022), (1260, 984), (1344, 1001)]),
    ):
        briar(d, rng, path, w)


def painting():
    rng = random.Random(3120)
    art = Image.new("RGB", (2048, 1920))
    d = ImageDraw.Draw(art)
    aureole(d, rng)
    halo = np.asarray(art)
    d.rectangle((0, 0, *art.size), fill=0)
    briar(d, rng, [(1220, 1263), (1191, 1198), (1000, 1152), (892, 1093),
                   (839, 1107), (840, 1167)], 22, end_width=21)
    for s in (-1, 1):
        pan(d, s, rng)
    tower(d)
    for s in (-1, 1):
        beam(d, s)
    fulcrum(d, C, PIVOT, 119)
    thicket(d, rng)
    return art, halo


def monument():
    art, halo = painting()
    w, h = art.size
    y, x = np.ogrid[:h, :w]
    x, y = (x-C).astype(np.float32), y.astype(np.float32)
    noise = clouds(w, h, 829)
    radius = np.hypot(x, y-PIVOT)
    # Atmospheric backlight and shafts through the gaps in the canopy.
    a = np.arctan2(x, y-PIVOT)
    rays = sum(np.sin(a*n + n) for n in (19, 33, 72, 137, 219))
    corona = np.exp(-(radius/519)**2)*(1+.105*rays+.10*noise)
    shafts = np.exp(-((y-1110)/417)**2 - (x/678)**4)
    shafts *= np.maximum(0, .62+.23*noise+.14*np.sin(.051*x)+.12*np.sin(.16*x))
    glow = np.empty((h, w, 3), np.float32)
    glow[:] = corona[..., None]*(146, 77, 20)
    glow += shafts[..., None]*(143, 61, 10)
    for s in (-1, 1):
        pool = np.exp(-((x-s*ARM)/188)**2-((y-PIVOT-355-s*ARM*SLOPE)/96)**2)
        glow += pool[..., None]*(113, 61, 17)
    glow += halo*.64
    rgb = np.array(art, dtype=np.float32)
    solid = rgb.any(axis=2)
    # Bloom only from hot bevels; preserve the inky silhouettes in front of them.
    light = Image.fromarray(np.clip((rgb-100)*1.65, 0, 255).astype("uint8"))
    bloom = np.zeros_like(glow)
    for r, gain in ((3, .51), (12, .53), (38, .81)):
        bloom += np.asarray(light.filter(ImageFilter.GaussianBlur(r)))*gain
    glow += bloom
    glow *= np.clip((1020-np.abs(x))/237, 0, 1)[..., None]*np.clip(y/186, 0, 1)[..., None]
    alpha = np.clip(glow.max(axis=2)/215, .0001, 1)
    glow /= alpha[..., None]
    grain = np.random.default_rng(911).normal(0, .038, (h, w)).astype(np.float32)
    # Broken reflections across the gold. Roll off the highlights before they
    # can erase the coin relief and the red facets of the central seal.
    stripe = .5+.5*np.cos(.026*x+.016*y+.6*noise)
    lightness = .79+.19*stripe+.08*noise+grain+.08*np.cos(.087*x+.057*y)
    rgb *= lightness[..., None]
    rgb += bloom*np.clip(rgb[:, :, 0:1]/245, 0, 1)*.28
    excess = np.maximum(0, rgb-201)
    rgb += 54*(1-np.exp(-excess/54))-excess
    glow[solid] = rgb[solid]
    alpha[solid] = 1
    # Fade the base into the same smoky purple as the island fog, not into a gap.
    haze = np.clip((y-1390+42*noise)/449, 0, 1)
    glow *= (1-haze[..., None])
    glow += haze[..., None]*FOG
    alpha *= np.clip((1864-y+14*noise)/254, 0, 1)
    atlas = np.zeros((2048, 2048, 4), dtype="uint8")
    atlas[:h, :, :3] = np.clip(glow, 0, 255).astype("uint8")
    atlas[:h, :, 3] = np.rint(alpha*255).astype("uint8")
    # A single soft point of light stretched into glints and streams by the renderer.
    v, u = np.mgrid[-63.5:64, -63.5:64]/63.5
    r = np.hypot(u, v)
    flare = np.exp(-5*r)+np.exp(-22*r)+.65*np.exp(-44*np.abs(u*v)**.66-2*r)
    atlas[-128:, :128, :3] = (255, 233, 156)
    atlas[-128:, :128, 3] = 255*np.clip(flare*(1-r), 0, 1)
    return Image.fromarray(atlas).convert("RGBa").filter(ImageFilter.GaussianBlur(.62)).convert("RGBA")


def sample(texture, u, v):
    """Bilinear sampling of the shipping textures, with GL texel centres."""
    data = np.asarray(texture)
    i, j = np.floor(u).astype(int), np.floor(v).astype(int)
    a, b = (u-i)[..., None], (v-j)[..., None]
    return (1-b)*((1-a)*data[j, i]+a*data[j, i+1])+b*((1-a)*data[j+1, i]+a*data[j+1, i+1])


def view(sky, atlas, pitch, yaw, w, h, fov=70):
    """Perspective camera with the in-game vertical FOV. Yaw zero here means facing east (+X)."""
    pitch, yaw = np.radians([pitch, yaw])
    focal = h/(2*np.tan(np.radians(fov/2)))
    y, x = np.ogrid[:h, :w]
    up, right = (h/2-y-.5)/focal, (x+.5-w/2)/focal
    forward = cos(pitch)-up*sin(pitch)
    dy = sin(pitch)+up*cos(pitch)
    dx = forward*cos(yaw)-right*sin(yaw)
    dz = forward*sin(yaw)+right*cos(yaw)
    u = (np.arctan2(dz, dx)/tau % 1)*(sky.width-1)
    v = (.5-np.arctan2(dy, np.hypot(dx, dz))/pi)*(sky.height-1)
    backdrop = sample(sky, np.minimum(u, sky.width-1.001), np.minimum(v, sky.height-1.001))
    depth = FOCAL*dx+RISE*dy
    k = FOCAL/np.maximum(.01, depth)
    col = C-.5+hypot(FOCAL, RISE)*dz*k
    row = C-.5-(FOCAL*dy-RISE*dx)*k
    visible = (depth > 0) & (col >= 0) & (col < 2047) & (row >= 0) & (row < 1919)
    pixels = sample(atlas, col[visible], row[visible])
    a = pixels[:, 3:4]/255
    backdrop[visible] = pixels[:, :3]*a+backdrop[visible]*(1-a)
    return Image.fromarray(np.clip(backdrop, 0, 255).astype("uint8"))


def sky():
    dome, atlas = vault(), monument()
    for name, image, clamp in (("treasury_sky", dome, False), ("treasury_balance", atlas, True)):
        path = ENV / (name+".png")
        save_png(image, path)
        write_json(path.with_suffix(".png.mcmeta"), {"texture": {"blur": True, "clamp": clamp}})
    save_png(view(dome, atlas, 34, 0, 1600, 900, fov=82), PREVIEWS/"treasury_sky.png")
    views = Image.new("RGB", (1600, 450))
    views.paste(view(dome, atlas, 0, 0, 800, 450))
    views.paste(view(dome, atlas, 45, 28, 800, 450), (800, 0))
    save_png(views, PREVIEWS/"treasury_sky_views.png")


if __name__ == "__main__":
    sky()
