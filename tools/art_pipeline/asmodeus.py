"""Asmodeus: the rose regent, his string double and a reliquary of perfume.

From the repository root: PYTHONPATH=tools python -B -m art_pipeline.asmodeus
Coordinates and limits are in model pixels (16 per block).
"""
from math import cos, sin, tau

import numpy as np
from PIL import Image, ImageColor

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, read_json, save_png
from .geo_builder import GeoBuilder, box_faces
from .lust import INK, PLUM, ROSE, PINK, MARBLE, VELVET, WINE, RUBY, BLUSH, PEWTER, PEARL
from .preview_renderer import render, sheet, transform
from .slumber_boss import corners

BOSS, DECOY, CENSER = 'asmodeus', 'puppet_decoy', 'scent_censer'
LENGTHS = dict(idle=4, decoys=6, censers=6, curtain=1.5, waltz=3, bow=2.5, strangle=1.5, stagger=4, death=1)
POSES = dict(idle=.7, decoys=2.2, censers=3.3, curtain=.33, waltz=1.9, bow=1.4, strangle=.96, stagger=2, death=1)
SIDES = (('left', -1), ('right', 1))
DUSK, ROBE, PETAL, CHINA, GOLD, LIGHT, WIRE = 'lacquer', 'cloth', 'wax', 'mirror', 'antique', 'rime', 'ruby'
RAMPS = {
    DUSK: (INK, '#1E102A', '#33193B', '#43234C', '#6F3E64', PEWTER),
    ROBE: (INK, VELVET, PLUM, '#781541', WINE, RUBY),
    PETAL: (PLUM, '#72123E', WINE, RUBY, ROSE, BLUSH),
    CHINA: ('#493349', PEWTER, '#CAB3BE', MARBLE, '#FBEBE6', PEARL),
    GOLD: ('#402039', '#764052', '#AB675D', '#CE866F', '#F5B184', '#FFDFB0'),
    LIGHT: (RUBY, ROSE, BLUSH, PINK, '#FFE3DD', PEARL),
    WIRE: (PLUM, WINE, RUBY, ROSE, BLUSH, PINK),
}


def rosette(g, bone, x, y, z, scale=4):
    for i in range(4):
        a = i*tau/4+.46
        g.cube(bone, (x+sin(a)*scale*.43, y+cos(a)*scale*.43, z-.08*i),
               (scale, scale-1, 2), PETAL, (18, 0, -i*90-26))
    g.cube(bone, (x, y, z-1.3), (scale, scale, 2), ROBE, (0, 0, 34))
    g.cube(bone, (x, y, z-2.4), (scale-2, scale-2, 1), LIGHT, (0, 0, 45))


def regent():
    g = GeoBuilder(BOSS, 128, model_space=True, compact=True)
    c, b = g.cube, g.bone
    b('root', (0, 27, 0))
    c('root', (0, 25, 0), (14, 7, 10), DUSK)
    c('root', (0, 26, .1), (15, 2, 11), GOLD)
    c('root', (0, 14, .3), (14, 24, 11), DUSK)
    # The lower dress fans out like a theatre curtain. Slight stagger prevents coplanar pleats.
    for i in range(10):
        a = tau*i/10
        c('root', (9.5*sin(a), 14.3+.52*(i%2), -8.7*cos(a)), (9, 26, 2),
          ROBE if i%2 else DUSK, (14, -36*i, 0))
    b('body', (0, 27, 0), 'root')
    c('body', (0, 35, 0), (13, 17, 9), ROBE)
    c('body', (0, 42.7, .1), (19, 7, 11), DUSK)
    c('body', (0, 47.2, 0), (6, 6, 6), CHINA)
    c('body', (0, 36, -4.5), (5, 18, 2), DUSK)
    c('body', (0, 37, 4.7), (6, 6, 2), GOLD, (0, 0, 45))
    c('body', (0, 37, 5.8), (5, 5, 1), DUSK, (0, 0, 45))
    c('body', (0, 35, 6.2), (1, 10, 1), WIRE)
    c('body', (0, 30.2, 6.3), (2, 2, 1), LIGHT, (0, 0, 45))
    b('heart', (0, 42, -5.4), 'body')
    c('heart', (0, 40, -6.2), (5, 5, 2), GOLD, (0, 0, 45))
    c('heart', (0, 40, -7.3), (4, 4, 1), PETAL, (0, 0, 45))
    c('heart', (0, 40, -8), (2, 3, 1), LIGHT, (0, 0, 43))
    c('heart', (0, 34.5, -6.1), (1, 8, 1), GOLD)
    c('heart', (0, 31, -6.2), (2, 2, 1), WIRE, (0, 0, 45))
    b('collar', (0, 44, 3), 'body')
    for i in range(-3, 4):
        a = i*tau/18
        c('collar', (10*sin(a), 48.5, 7*cos(a)+1), (5, 13, 2), ROBE, (21, i*20, -i*10))
    b('train', (0, 27, 5), 'root')
    c('train', (0, 15, 10), (11, 27, 2), ROBE, (-22, 0, 0))
    c('train', (0, 22, 8.6), (6, 6, 1), GOLD, (-22, 0, 45))
    b('head', (0, 48, 0), 'body')
    c('head', (0, 53.5, .3), (12, 12, 10), DUSK)
    c('head', (0, 53.6, -4.9), (11, 11, 1), CHINA)
    b('veil', (0, 57, 4), 'head')
    c('veil', (0, 53, 5.5), (9, 11, 2), DUSK, (-8, 0, 0))
    b('crown', (0, 58, 0), 'head')
    c('crown', (0, 59.5, 0), (13, 3, 11), GOLD)
    c('crown', (0, 60.7, .2), (10, 3, 9), DUSK)
    c('crown', (0, 63, -4), (2, 7, 2), GOLD)
    rosette(g, 'crown', 0, 59.6, -5.9)
    for side, s in SIDES:
        horn, panel, tail, arm, sleeve, hand, thread, rose = (p+'_'+side for p in
            ('horn', 'panel', 'tail', 'arm', 'sleeve', 'hand', 'thread', 'rose'))
        b(horn, (s*5, 59, 0), 'crown')
        c(horn, (s*8, 60, 0), (4, 9, 4), DUSK, (0, 0, -s*49))
        c(horn, (s*10.8, 64, .2), (3, 6, 3), GOLD, (0, 0, -s*13))
        c(horn, (s*10.9, 67.1, .1), (2, 4, 2), DUSK, (0, 0, s*21))
        c(horn, (s*12.7, 62.5, .1), (1, 6, 1), PETAL, (0, 0, -s*58))
        c(horn, (s*7, 63, -.5), (1, 6, 1), GOLD, (0, 0, s*22))
        c('head', (s*5.6, 53, -4.8), (2, 11, 2), DUSK, (0, 0, -s*8))
        c('head', (s*6.4, 51.7, -1), (1, 6, 1), GOLD)
        c('head', (s*6.4, 48.8, -1.2), (2, 2, 1), WIRE, (0, 0, 45))
        c('body', (s*4.8, 40.2, -5.7), (4, 14, 1), PETAL, (0, 0, -s*28))
        c('body', (s*3, 40.8, -6), (1, 12, 1), GOLD, (0, 0, -s*28))
        b(panel, (s*4, 27, -5), 'root')
        c(panel, (s*7.2, 15.3, -9.1), (7, 25, 2), ROBE, (19, 0, s*16))
        c(panel, (s*5.2, 25.7, -6.1), (4, 4, 2), GOLD, (0, 0, 45))
        b(tail, (s*6, 27, 4), 'root')
        c(tail, (s*11, 17, 8), (8, 24, 2), PETAL, (-20, 0, s*24))
        b(arm, (s*9, 44, 0), 'body')
        c(arm, (s*10, 39.9, 0), (5, 12, 6), DUSK)
        c(arm, (s*10, 44, 0), (8, 6, 8), ROBE, (0, 0, s*16))
        b(rose, (s*10, 45, -3.6), arm)
        rosette(g, rose, s*10.6, 44.8, -4.1)
        b(sleeve, (s*10, 34.5, 0), arm)
        c(sleeve, (s*10, 30.2, 0), (5, 10, 5), ROBE)
        c(sleeve, (s*10, 26.5, .1), (7, 5, 7), PETAL)
        c(sleeve, (s*10, 25, .3), (8, 1, 8), GOLD)
        b(hand, (s*10, 25, 0), sleeve)
        c(hand, (s*10, 23, 0), (4, 5, 3), CHINA)
        for j in range(-1, 2):
            c(hand, (s*10+j*1.35, 19.5+.52*abs(j), -.5), (1, 4, 1), CHINA, (14, 0, 8*j))
        b(thread, (s*10, 21, 0), hand)
        c(thread, (s*10, 17.3, .3), (1, 8, 1), WIRE)
        c(thread, (s*10, 13.2, .3), (2, 2, 1), LIGHT, (0, 0, 45))
    return g


def devices():
    g = GeoBuilder(DECOY, model_space=True, compact=True)
    c, b = g.cube, g.bone
    b('root', (0, 15, 0))
    c('root', (0, 15, 0), (6, 9, 4), ROBE)
    c('root', (0, 18.5, .1), (9, 3, 5), DUSK)
    c('root', (0, 20, .3), (3, 4, 3), CHINA)
    rosette(g, 'root', 0, 17, -2.4, 3)
    b('head', (0, 21, 0), 'root')
    c('head', (0, 24.5, 0), (8, 8, 7), DUSK)
    c('head', (0, 24.5, -3.6), (8, 8, 1), CHINA)
    c('head', (0, 28.5, .3), (9, 2, 7), GOLD)
    c('head', (0, 28.7, -3.6), (3, 3, 1), PETAL, (0, 0, 45))
    c('root', (0, 11, .3), (8, 4, 6), PETAL)
    c('root', (0, 12.8, 0), (7, 1, 5), GOLD)
    c('root', (0, 33.6, .15), (16, 1, 2), DUSK)
    c('root', (0, 31, .1), (1, 5, 1), WIRE)
    idle = anim.Animation('idle', 2).track('root', 'position', anim.breathe(.6))
    idle.track('head', 'rotation', lambda t: (6, 9*sin(t*tau), -7))
    for side, s in SIDES:
        arm, string, leg = (p+'_'+side for p in ('arm', 'string', 'leg'))
        b(arm, (4*s, 19, 0), 'root')
        c(arm, (5*s, 17, 0), (3, 6, 3), CHINA, (0, 0, 17*s))
        c(arm, (6*s, 14.7, .14), (3, 3, 3), DUSK, (0, 0, 45))
        c(arm, (6.5*s, 12.4, -1), (2, 5, 2), CHINA, (20, 0, s*7))
        c(arm, (6.9*s, 10, -2), (3, 2, 3), ROBE)
        b(string, (6*s, 33, 0), 'root')
        c(string, (6*s, 25.5, 0), (1, 16, 1), WIRE)
        c(string, (6*s, 32.7, 0), (2, 2, 2), GOLD, (0, 0, 45))
        b(leg, (1.9*s, 10, 0), 'root')
        c(leg, (1.9*s, 6, 0), (2, 9, 2), CHINA)
        c(leg, (1.9*s, 5.7, .1), (3, 2, 3), DUSK, (0, 14, 0))
        c(leg, (1.9*s, 1.4, -.4), (3, 2, 4), ROBE)
        idle.track(arm, 'rotation', lambda t: (5*s*sin(tau*t), 0, s*2))
        idle.track(leg, 'rotation', lambda t: (s*12*cos(tau*t), 0, 0))
    yield g, idle

    g = GeoBuilder(CENSER, model_space=True, compact=True)
    c, b = g.cube, g.bone
    b('root', (0, .3, 0))
    for y, w, h, mat in ((2.8, 12, 5, DUSK), (5.5, 10, 3, GOLD), (7.2, 8, 4, ROBE),
                         (13, 6, 12, DUSK), (17.7, 8, 3, GOLD), (20, 10, 5, ROBE), (21.4, 13, 4, GOLD)):
        c('root', (0, y, 0), (w, h, w), mat)
    b('lantern', (0, 29, 0), 'root')
    c('lantern', (0, 29.2, 0), (5, 5, 5), ROBE)
    c('lantern', (0, 29.1, 0), (3, 9, 3), GOLD, (0, 45, 0))
    # Thin enamel windows retain full UV resolution on the compact lantern core.
    for i in range(4):
        a = tau*i/4
        c('lantern', (2.84*sin(a), 29.2, -2.84*cos(a)), (6, 6, 1), LIGHT, (0, -90*i, 0))
    b('lid', (0, 36, 0), 'root')
    c('lid', (0, 36.2, 0), (13, 4, 13), DUSK)
    c('lid', (0, 38.2, 0), (10, 4, 10), GOLD)
    c('lid', (0, 39.2, 0), (7, 3, 7), ROBE)
    rosette(g, 'lid', 0, 40.5, -.7)
    for i in range(4):
        a = tau*i/4
        x, z = round(5.7*cos(a)+5.7*sin(a), 2), round(5.7*sin(a)-5.7*cos(a), 2)
        c('root', (x, 29, z), (2, 14, 2), DUSK)
        c('root', (x, 26.2, z), (3, 5, 3), PETAL, (0, 45, 0))
        c('root', (x, 34, z), (2, 3, 2), GOLD, (0, 45, 0))
        c('root', (3.2*sin(a), 12, -3.2*cos(a)), (2, 7, 1), WIRE, (0, -90*i, 0))
        c('root', (6.6*sin(a), 21.4, -6.6*cos(a)), (3, 3, 1), ROBE, (0, -90*i, 0))
        c('root', (7*sin(a), 21.4, -7*cos(a)), (1, 3, 1), WIRE, (0, -90*i, 0))
    idle = anim.Animation('idle', 2)
    idle.track('lantern', 'rotation', lambda t: (0, 20*cos(tau*t), 0))
    idle.track('lantern', 'position', lambda t: (0, .63*sin(tau*t), 0))
    yield g, idle


def bake(g, files):
    geo, texture, mask = files
    atlas, glow = (Image.new('RGBA', (g.resolution, g.resolution)) for _ in range(2))
    paints = {mat: list(map(ImageColor.getrgb, ramp)) for mat, ramp in RAMPS.items()}
    for bone in read_json(geo)['minecraft:geometry'][0]['bones']:
        name = bone['name']
        materials = [c.material for c in g.cubes if c.bone == name]
        for index, (cube, mat) in enumerate(zip(bone['cubes'], materials, strict=True)):
            for side, (u, v, w, h) in box_faces(cube['size'], cube['uv']).items():
                shift = dict(north=0, east=0, west=-1, south=0, up=1, down=-2)[side]
                for y in range(h):
                    for x in range(w):
                        shade = 3 + shift + (x == 0 or y == 0) - (x == w-1 and w > 1) - (y == h-1 and h > 1)
                        if mat in (ROBE, DUSK, PETAL):
                            shade += (0, 0, -1, -1, 1)[x % 5] - (y > h*.64 and h > 5)
                        else:
                            shade += (x+y) % 5 == 2
                        if h > 17 and w >= 5 and side in ('north', 'south'):
                            # Scalloped gilt hem, stitched diamonds and long vertical folds.
                            d = abs(x-(w-1)/2)
                            if y == h-2-int(d) or (x == 0 and mat == ROBE):
                                mat_here = GOLD
                            elif abs(y-h+7)+int(d) == 2 or (d < 1 and y%6 == 0):
                                mat_here = PETAL
                            else:
                                mat_here = mat
                        else:
                            mat_here = mat
                        color = paints[mat_here][max(0, min(shade, 5))]
                        lit = mat in (WIRE, LIGHT)
                        if name == 'lantern' and index >= 2 and side in ('north', 'south'):
                            # A suspended, backlit rose: hot amber centre and a red stained-glass rim.
                            pane = ('  rr  ', ' raar ', 'rawcar', 'racwar', ' raar ', '  rr  ')
                            k = pane[y][x]
                            color = ImageColor.getrgb({' ': PLUM, 'r': RUBY, 'a': '#FF875B',
                                                       'c': '#FFD183', 'w': PEARL}[k])
                            lit = k != ' '
                        if name == 'head' and index == 1 and side == 'north':
                            motif = ('dgmmdgdmmgd', 'msmmmgmmmms', 'dmmmdgdmmmd', 'eeeemgmeeee',
                                     'derheeehred', 'mreeegeeerm', 'msrmmgmmrsm', 'smwmmmmmwms',
                                     'dmmmwwwmmmd', 'dsmmmpmmmsd', 'ddssmmmssdd') if w == 11 else (
                                     'smmpmdms', 'pmpmdmms', 'eeemmeee', 'erheehre',
                                     'mrmppmms', 'mwmwwmms', 'smmmmmss', 'dssmsssd')
                            k = motif[y][x]
                            color = ImageColor.getrgb(dict(d=VELVET, g='#E0A278', m=MARBLE, s=PEWTER, e=INK,
                                                           h=PINK, r=ROSE, w=WINE, p=PEARL)[k])
                            lit = k in 'rh'
                        atlas.putpixel((u+x, v+y), color)
                        if lit:
                            glow.putpixel((u+x, v+y), color)
    save_png(atlas, texture)
    save_png(glow, mask)


def smooth(t):
    u = min(1, max(t, 0))
    return u*u*(3-2*u)


def pose(name, t):
    """Stage direction in local angles. Positive arm pitch raises the hand towards -Z."""
    pulse = sin(t*tau)
    strength = smooth(t*5)*smooth((1-t)*6) if name != 'death' else smooth(t*1.2)
    surge = step = 0
    if name == 'waltz':
        # Each bar telegraphs through tick 15; extend on ticks 16–20, alternating lead arms.
        bar = min(int(t*3), 2)
        beat = t*3-bar
        step = (-1)**bar
        surge = smooth((beat-.75)*8)*smooth((1-beat)*8)
        strength = smooth(beat*3)*smooth((1-beat)*8)
    pitch, yaw, nod = {
        'idle': (-1, 3*pulse, 3*pulse), 'decoys': (-4, 9*pulse, -8),
        'censers': (6, 16*pulse, 6), 'curtain': (-15, 0, -7),
        'waltz': (5-24*surge, step*(18-35*surge), -5),
        'bow': (-43, 0, -12), 'strangle': (6, -3, 12),
        'stagger': (-22, 10, -18), 'death': (-47, -14, -16),
    }[name]
    q = 1 if name == 'idle' else strength
    result = {'body': (pitch*q, yaw*q, 0), 'head': (nod*q, -yaw*.6*q, 0),
              'heart': (3*pulse, 0, 5*pulse), 'collar': (3*pulse, 0, 0),
              'veil': (-4*pulse, 0, 0), 'crown': (0, 3*pulse, 0),
              'train': (-3+2*pulse-5*surge, 0, 0)}
    for side, s in SIDES:
        wave = sin(3*tau*t+s)
        lead = step == s
        # Upper arm pitch, abduction, elbow flexion and wrist silk angle.
        a, spread, bend, twist = {
            'idle': (8+3*pulse, 34+3*s*pulse, 18+3*wave, -18),
            'decoys': (33+11*wave, 37, 41+13*wave, -64),
            'censers': (28, 60+6*wave, 33, -40),
            'curtain': (56, 36, 39, 0),
            'waltz': ((-12+106*surge, 33, 22-17*surge, -20) if lead else (-24, 46, 21, -33)),
            'bow': (20 if s == 1 else -15, 49, 58 if s == 1 else 16, -5),
            'strangle': (69, 35, 48, 10),
            'stagger': (5, 35, 22+wave*4, -11),
            'death': (39, 54, 16, -21),
        }[name]
        result['arm_'+side] = (8+(a-8)*q, 0, s*(34+(spread-34)*q))
        result['sleeve_'+side] = (18+(bend-18)*q, 0, 0)
        result['hand_'+side] = (5*wave, 0, -s*6)
        result['thread_'+side] = (-18+(twist+5*wave+18)*q, 0, s*(6+4*wave))
        result['panel_'+side] = (2*pulse, 0, s*(3+3*pulse+5*surge))
        result['tail_'+side] = (-2+3*pulse, 0, s*(4+4*pulse+8*surge))
        result['horn_'+side] = (0, 0, -s*3*strength)
        result['rose_'+side] = (0, 0, s*6*pulse)
    return result


def motions():
    for name, length in LENGTHS.items():
        clip = anim.Animation(name, length, loop=name == 'idle')
        steps = 60 if name == 'waltz' else round(length*6)
        clip.track('root', 'position', anim.breathe(.45), steps)
        keys = [pose(name, i/steps) for i in range(steps+1)]
        for bone in keys[0]:
            clip.track(bone, 'rotation', lambda t: keys[round(t*steps)][bone], steps)
        yield clip


CLEAR = {
    BOSS: [('head', 'root'), ('head', 'heart'), ('crown', 'heart'), ('crown', 'root'),
           ('train', 'heart'), ('horn_left', 'horn_right')],
    DECOY: [('leg_left', 'leg_right'), ('head', 'arm_left'), ('head', 'arm_right')],
    CENSER: [('lantern', 'root'), ('lantern', 'lid')],
}
for flank, _ in SIDES:
    for part in ('sleeve', 'hand', 'thread'):
        CLEAR[BOSS].extend((part+'_'+flank, other) for other in ('head', 'heart', 'root', 'crown', 'body'))
        if flank == 'left':
            CLEAR[BOSS].append((part+'_left', part+'_right'))

LIMITS = {BOSS: (70.4, 36), DECOY: (35.2, 10), CENSER: (44.8, 10)}


def measure(entity, bones, local, clip, time):
    matrices, boxes = {}, {}
    for bone in bones:
        name = bone['name']
        parent = matrices[bone['parent']] if 'parent' in bone else np.eye(4)
        m = parent @ transform(bone, clip['bones'].get(name, {}), time)
        matrices[name] = m
        points = local[name] @ m[:3, :3].T + m[:3, 3]
        boxes[name] = points.min(1), points.max(1)
    lo = np.concatenate([a for a, _ in boxes.values()]).min(0)
    hi = np.concatenate([b for _, b in boxes.values()]).max(0)
    yield 'floor', -lo[1]
    yield 'height', hi[1]
    yield 'radius', max(-lo[0], hi[0], -lo[2], hi[2])
    joints = [(b['name'], b['parent']) for b in bones if 'parent' in b and b['name'] != 'lantern']
    for kind, pairs in (('gap', joints), ('overlap', CLEAR[entity])):
        for a, b in pairs:
            l, r = boxes[a]
            x, y = boxes[b]
            overlap = np.minimum(r[:, None], y)-np.maximum(l[:, None], x)
            depth = overlap.min(2).max()
            yield f'{kind} {a}/{b}', depth if kind == 'overlap' else -depth


def validate():
    """Check exported poses including the unwrapped final frame, not authoring curves."""
    stats = {}
    for entity, (height, radius) in LIMITS.items():
        geo = read_json(ASSETS/'geo'/f'{entity}.geo.json')['minecraft:geometry'][0]
        clips = read_json(ASSETS/'animations'/f'{entity}.animation.json')['animations']
        bones = geo['bones']
        local = corners(bones)
        expected = LENGTHS if entity == BOSS else {'idle': 2}
        limits = dict(floor=-.05, overlap=2, gap=.5, height=height, radius=radius)
        if (entity == BOSS and len(local) != 24) or len(clips) != len(expected):
            raise ValueError(f'{entity}: unexpected bone/animation count')
        for action, length in expected.items():
            key = f'animation.{entity}.{action}'
            clip = clips[key]
            if clip['animation_length'] != length or clip['loop'] != (action == 'idle'):
                raise ValueError(f'{key}: duration or loop')
            count = round(20*length)+1
            worst = {'floor': -float('inf'), 'overlap': 0, 'gap': 0}
            for tick in range(count):
                for label, value in measure(entity, bones, local, clip, tick/20):
                    kind = label.split()[0]
                    if not np.isfinite(value) or value > limits[kind]:
                        raise ValueError(f'{key} tick {tick}: {label} {value:.3f}')
                    worst[kind] = max(worst.get(kind, 0), float(value))
            stats[key] = (count, -worst['floor'], worst['overlap'], worst['gap'])
    return stats


def build():
    textures = []
    for model, clips in [(regent(), list(motions()))]+[(g, [idle]) for g, idle in devices()]:
        files = model.export(ASSETS, shell_limit=5)
        bake(model, files)
        textures.extend(files[1:])
        motion = anim.export(ASSETS, model, *clips)
        for clip in clips:
            boss = model.name == BOSS
            stem = f'{model.name}_{clip.name}' if boss else model.name
            render(*files, PREVIEWS/f'{stem}.png', motion, f'animation.{model.name}.{clip.name}',
                   POSES[clip.name] if boss else .5, cell=286 if boss else 248)
    sheet(textures, PREVIEWS/'asmodeus_atlas.png', 2)
    return validate()


if __name__ == '__main__':
    print(build())
