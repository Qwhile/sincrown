"""Belphegor's suspended divan, waking escapement and pillow marionette.

From the repository root: set PYTHONPATH to tools; python -B -m art_pipeline.slumber_boss
For read-only checks from verify_assets: from art_pipeline import slumber_boss;
slumber_boss.validate(). All distances are in model pixels (16 per block).
"""
from math import cos, sin, tau

import numpy as np

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, read_json
from .geo_builder import GeoBuilder
from .preview_renderer import render, sheet, transform
from .slumber_mobs import ARMOR, METAL, SILK, LIGHT, GEM, DARK, SIDES, bake, ease

BOSS = 'slumber_lord_belphegor'
CORE = 'waking_core'
ANCHOR = 'proxy_anchor'
LENGTHS = dict(idle=4, press=3, bubbles=3, nap=6, delegate=6, smash=3, exhausted=2.5, roll=2, death=1)
POSES = dict(idle=1.65, press=2.5, bubbles=1.5, nap=3, delegate=2, smash=1.85, exhausted=1.4, roll=1.8, death=1)


def divan(g):
    b, c = g.bone, g.cube
    b('root', (0, 0, 0))
    # Inset stone courses, silver fillets, down-filled top, curling cloud banks underneath.
    for i in (-1, 0, 1):
        c('root', (20*i, 11, 0), (20, 24, 7), ARMOR, (90, 0, 0))
        c('root', (20*i, 14, 0), (20, 23, 5), SILK, (90, 0, 0))
        for s in (-1, 1):
            c('root', (20*i, 13.4, s*12), (20, 2, 2), METAL)
            c('root', (20*i, 9.5, s*12), (20, 1, 1), LIGHT)
    for side, s in SIDES:
        bone = 'cloud_'+side
        b(bone, (19*s, 9, 0), 'root')
        for j, (x, y, w, h, d) in enumerate(((8, 7, 16, 7, 14), (19, 8, 13, 11, 16),
                                           (27, 9, 12, 8, 14), (33, 12, 8, 7, 10))):
            c(bone, (x*s, y, 0), (w, h, d), METAL, (0, 0, s*(j-1)*11))
        for z in (-12, 12):
            for i in range(3):
                x = (10+i*8)*s
                c('root', (x, 11.6, z), (5, 5, 3), METAL, (0, 0, 45))
                c('root', (x, 11.6, z*1.12), (3, 3, 2), GEM, (0, 0, 45))
            c('root', (31*s, 14, z*.88), (5, 12, 5), METAL, (0, 0, -s*34))
            c('root', (34*s, 19, z*.88), (5, 5, 5), LIGHT, (0, 0, 45))
    b('pendulum', (0, 14, -14), 'root')
    c('pendulum', (0, 12, -13), (8, 8, 4), ARMOR, (0, 0, 45))
    c('pendulum', (0, 12, -15.1), (6, 6, 2), METAL, (0, 0, 45))
    c('pendulum', (0, 9, -16), (2, 8, 2), LIGHT)
    c('pendulum', (0, 6, -16), (4, 4, 3), GEM, (0, 0, 45))
    # Openwork clock behind the sleeper. Its hands stop when he delegates.
    b('zodiac', (-13, 35, 15), 'root')
    for i in range(24):
        a = i*tau/24
        c('zodiac', (-13+18*sin(a), 35+18*cos(a), 15+i%2*.1), (5, 2, 3), METAL, (0, 0, -15*i))
        if i%2 == 0:
            c('zodiac', (-13+18*sin(a), 35+18*cos(a), 15), (2, 6 if i%6 == 0 else 4, 4),
              LIGHT if i%6 == 0 else GEM, (0, 0, -15*i))
    b('minute', (-13, 35, 16), 'zodiac')
    c('minute', (-13, 41, 16), (2, 18, 2), LIGHT)
    c('minute', (-17, 33, 16.3), (11, 2, 2), METAL, (0, 0, 26))
    c('minute', (-13, 35, 16), (5, 5, 5), GEM, (0, 0, 45))


def sleeper():
    g = GeoBuilder(BOSS, 128, model_space=True, compact=True)
    divan(g)
    b, c = g.bone, g.cube
    b('hips', (0, 20, 0), 'root')
    c('hips', (2, 21, 0), (16, 12, 15), SILK)
    b('quilt', (6, 20, 0), 'hips')
    c('quilt', (14, 21, 0), (19, 11, 16), SILK, (0, 0, -6))
    c('quilt', (21, 20.5, 0), (5, 11, 17), METAL, (0, 0, -6))
    for side, s in SIDES:
        shoe = 'slipper_'+side
        b(shoe, (22, 20, 4*s), 'quilt')
        c(shoe, (25, 20.7, 4*s), (9, 7, 7), DARK, (0, 0, 12))
        c(shoe, (29, 23, 4*s), (5, 8, 6), METAL, (0, 0, -28))
        c(shoe, (30.4, 26.4, 4*s), (3, 3, 3), GEM, (0, 0, 45))
        for i in range(3):
            c('quilt', (8+4.5*i, 22, 7.9*s), (4, 7-i, 2), ARMOR, (0, 0, -18))
            c('quilt', (7+4.5*i, 19+i*.5, 8.6*s), (2, 2, 2), LIGHT, (0, 0, 45))
    # Author in an upright local frame, then recline from the waist, not the bed.
    b('body', (0, 20, 0), 'hips', (0, 0, 34))
    c('body', (0, 28, 0), (16, 17, 13), SILK)
    c('body', (0, 25, 0), (17, 4, 14), METAL)
    c('body', (0, 33, 0), (19, 7, 15), ARMOR)
    for s in (-1, 1):
        c('body', (4*s, 32, -7.5), (3, 13, 2), METAL, (0, 0, -s*34))
    c('body', (0, 28, -8), (6, 6, 3), GEM, (0, 0, 45))
    c('body', (0, 28, -9.6), (3, 3, 2), LIGHT, (0, 0, 45))
    b('head', (0, 37, -2), 'body', (0, 0, -14))
    c('head', (0, 43, -1), (15, 14, 13), ARMOR)
    c('head', (0, 43, -7), (13, 10, 4), DARK)
    c('head', (0, 43, -9), (2, 5, 2), METAL, (10, 0, 0))
    b('eyes', (0, 43, -9), 'head')
    b('jaw', (0, 40, -5), 'head')
    c('jaw', (0, 38.6, -8.7), (8, 3, 4), METAL)
    c('jaw', (0, 39.9, -10.1), (5, 1, 2), GEM)
    b('crown', (0, 48, -1), 'head')
    c('crown', (0, 48.25, -1), (16, 4, 14), METAL)
    c('crown', (0, 49, -8), (5, 5, 3), GEM, (0, 0, 45))
    c('crown', (0, 49, -9.5), (2, 2, 2), LIGHT, (0, 0, 45))
    for side, s in SIDES:
        c('eyes', (3.4*s, 43, -9.3), (4, 2, 1), LIGHT, (0, 0, -s*12))
        c('head', (3.8*s, 44.6, -9.4), (6, 1, 2), METAL, (0, 0, -s*13))
        c('head', (5.7*s, 40, -8), (2, 6, 3), METAL, (0, 0, -s*12))
        c('crown', (8*s, 50, -3), (4, 10, 5), METAL, (0, 0, -s*34))
        c('crown', (10*s, 55, -3), (3, 7, 4), METAL, (0, 0, s*20))
        c('crown', (8.5*s, 58, -3), (2, 4, 2), LIGHT, (0, 0, s*42))
        lock = 'lock_'+side
        b(lock, (6*s, 46, 2), 'head')
        c(lock, (7*s, 41, 2), (5, 14, 7), SILK, (9, 0, s*10))
        c(lock, (8*s, 35, 1), (5, 3, 6), METAL)
        c(lock, (8*s, 32, 1), (3, 5, 4), GEM, (0, 0, 45))
    # A bent elbow on the cushion and three silver-tipped fingers cradling the cheek.
    b('support', (-9, 33, 0), 'body')
    c('support', (-13, 33, -2), (13, 8, 8), SILK, (0, -23, 5))
    b('brace', (-18, 32, -4), 'support')
    c('brace', (-15, 35, -5), (7, 13, 7), ARMOR, (-12, 0, -42))
    c('brace', (-13, 37, -6), (8, 4, 8), METAL, (-12, 0, -42))
    b('palm', (-12, 38, -6), 'brace')
    c('palm', (-10, 39, -6), (6, 5, 6), METAL, (0, 0, 25))
    for i in (-1, 0, 1):
        c('palm', (-9, 41, -6+2*i), (2, 5-abs(i), 2), METAL, (0, 0, 14))
    b('arm', (9, 33, -1), 'body')
    c('arm', (12, 30, -5), (8, 13, 8), SILK, (43, 0, 43))
    c('arm', (10, 33, -3), (10, 8, 10), METAL, (0, 0, 27))
    c('arm', (10, 33, -8), (5, 5, 3), GEM, (0, 0, 45))
    b('forearm', (15, 27, -9), 'arm')
    c('forearm', (17, 23, -13), (8, 14, 8), ARMOR, (42, 0, 25))
    c('forearm', (19, 20, -16), (9, 5, 9), METAL, (42, 0, 25))
    b('hand', (19, 19, -17), 'forearm')
    c('hand', (20, 18, -20), (10, 4, 8), METAL, (0, 0, -24))
    c('hand', (20, 20, -20), (4, 3, 4), GEM, (0, 45, -24))
    c('hand', (15, 19, -21), (3, 3, 6), METAL, (0, 33, -24))
    b('fingers', (20, 18, -23), 'hand')
    for i in range(4):
        x = i-1.5
        c('fingers', (20+2.35*x, 17.5-x, -26), (2, 3, 8-abs(i-1)), METAL, (-9, -x*6, -24))
    return g


def mechanisms():
    g = GeoBuilder(CORE, model_space=True, compact=True)
    b, c = g.bone, g.cube
    b('rim', (0, 13, 0))
    for i in range(16):
        a = i*tau/16
        c('rim', (8*sin(a), 13+8*cos(a), .08*(i%2)), (4, 2, 3), METAL, (0, 0, -22.5*i))
        if i%2 == 0:
            c('rim', (8*sin(a), 13+8*cos(a), 0), (2, 3, 4), GEM, (0, 0, -22.5*i))
    for side, s in SIDES:
        cap = 'finial_'+side
        b(cap, (0, 13+s*8, 0), 'rim')
        c(cap, (0, 13+s*9, 0), (4, 4, 4), ARMOR, (0, 0, 45))
        c(cap, (0, 13+s*9, 0), (2, 2, 5), LIGHT, (0, 0, 45))
    b('prism', (0, 13, 0), 'rim')
    c('prism', (0, 13, 0), (7, 7, 7), ARMOR, (0, 0, 45))
    for s in (-1, 1):
        c('prism', (0, 13, s*3.4), (6, 6, 2), LIGHT, (0, 0, 45))
        c('prism', (0, 13, s*4.5), (3, 6, 1), DARK)
        c('prism', (0, 13, s*5.1), (1, 4, 1), GEM)
    pulse = anim.Animation('idle', 2)
    pulse.track('rim', 'position', anim.breathe(.65))
    pulse.track('rim', 'rotation', lambda t: (0, 13*sin(tau*t), 0))
    pulse.track('prism', 'rotation', lambda t: (0, 0, -360*t), 40)
    pulse.track('prism', 'scale', lambda t: (1+.06*sin(2*tau*t),)*3)
    yield g, pulse

    g = GeoBuilder(ANCHOR, model_space=True, compact=True)
    b, c = g.bone, g.cube
    b('pillow', (0, 14, 0))
    c('pillow', (0, 14, 0), (13, 11, 7), SILK)
    c('pillow', (0, 14, 0), (14, 12, 3), METAL)
    c('pillow', (0, 14, -3.4), (11, 7, 1), DARK)
    c('pillow', (0, 14, 3.6), (6, 6, 1), GEM, (0, 0, 45))
    c('pillow', (0, 14, 4.25), (2, 4, 1), LIGHT)
    b('knot', (0, 9, 0), 'pillow')
    c('knot', (0, 8, 0), (7, 5, 6), ARMOR)
    c('knot', (0, 8, -3), (4, 4, 2), GEM, (0, 0, 45))
    c('knot', (0, 8, -4), (2, 2, 1), LIGHT, (0, 0, 45))
    pulse = anim.Animation('idle', 2)
    pulse.track('pillow', 'position', anim.breathe(1.2))
    pulse.track('pillow', 'rotation', lambda t: (5*sin(tau*t), 0, 4*sin(tau*t)))
    pulse.track('knot', 'rotation', lambda t: (0, 0, 9*cos(tau*t)))
    for side, s in SIDES:
        c('pillow', (s*2.7, 14, -4), (3, 1, 1), LIGHT, (0, 0, 18*s))
        c('pillow', (s*3.7, 15, -4.1), (1, 1, 1), LIGHT)
        for dy in (-1, 1):
            c('pillow', (s*5.7, 14+dy*5.5, 0), (4, 5, 5), METAL, (0, 0, -s*dy*33))
            c('pillow', (s*6.4, 14+dy*6.4, -2.35), (2, 2, 2), GEM, (0, 0, 45))
        c('knot', (s*2, 5, 0), (2, 6, 2), METAL, (0, 0, s*17))
        c('knot', (s*3, 2.5, 0), (2, 2, 2), GEM, (0, 0, 45))
        cord = 'cord_'+side
        b(cord, (7*s, 14, 0), 'pillow')
        c(cord, (7.2*s, 12, 0), (1, 7, 1), LIGHT)
        c(cord, (7.2*s, 8, 0), (3, 4, 4), ARMOR)
        c(cord, (7.2*s, 8, -2), (2, 2, 1), GEM, (0, 0, 45))
        pulse.track(cord, 'rotation', lambda t: (13*cos(tau*t), 0, s*5*sin(tau*t)))
    yield g, pulse


def motions():
    # Helpers below use seconds. Animation.track eagerly samples the current clip.
    for name, length in LENGTHS.items():
        clip = anim.Animation(name, length, name == 'idle')

        def track(bone, curve, channel='rotation'):
            clip.track(bone, channel, lambda t: curve(t*length), round(10*length))

        def pulse(t, a, b, c, d):
            return ease(t, a, b) - ease(t, c, d)

        def rest(t):
            if name == 'death':
                return ease(t, 0, 1)
            if name in ('nap', 'delegate', 'exhausted'):
                return pulse(t, 0, .5, length-.6, length)
            return 0

        def yawn(t):
            if name == 'idle':
                return pulse(t, .7, 1.5, 1.9, 2.9)
            if name == 'bubbles':
                return pulse(t, .3, 1.5, 1.7, 2.5)
            return 0

        def lift(t):
            if name in ('press', 'smash'):
                return pulse(t, 0, 1.8, 2, 2.5)
            if name == 'delegate':
                return pulse(t, .5, 1.9, 4, 5.6)
            if name == 'bubbles':
                return pulse(t, 0, 1.5, 1.6, 2.7)
            return 0

        def hit(t):
            return pulse(t, 2, 2.5, 2.6, 3) if name in ('press', 'smash') else 0

        def roll(t):
            return pulse(t, .2, 1.8, 1.8, 2) if name == 'roll' else 0

        def angry(t):
            return pulse(t, 0, 1.3, 2.55, 3) if name == 'smash' else 0

        def wave(t):
            return sin(tau*t/length*(2 if length == 6 else 1))

        track('root', lambda t: (0, .52*wave(t)-.64*hit(t)-.65*rest(t), 0), 'position')
        track('pendulum', lambda t: (0, 0, (1-rest(t))*16*wave(t)))
        track('minute', lambda t: (0, 0, -360*ease(t/length) if name == 'death' else
                                   -45*lift(t)*(name != 'delegate')+8*wave(t)*(1-rest(t))))
        for side, s in SIDES:
            track('cloud_'+side, lambda t: (0, .55*s*wave(t), 0), 'position')
            track('lock_'+side, lambda t: (0, 0, s*(3*wave(t)+16*angry(t))))
            track('slipper_'+side, lambda t: (0, 0, 4*s*wave(t)+11*angry(t)))
        track('hips', lambda t: (-10*roll(t), 0, 0))
        clip.track('body', 'scale', lambda t: (.9, .9, .9), 1)
        if name == 'death':
            track('zodiac', lambda t: (1-.9*rest(t),)*3, 'scale')
            track('zodiac', lambda t: (0, -16*rest(t), 0), 'position')
            track('crown', lambda t: (0, 0, -22*rest(t)))
        if name == 'exhausted':
            track('crown', lambda t: (0, 0, 9*rest(t)*sin(3*tau*t)))
        track('body', lambda t: (-20*roll(t)-5*hit(t), -24*roll(t),
                                 1.2*wave(t)+11*rest(t)-26*angry(t)-5*hit(t)))
        track('head', lambda t: (10*yawn(t)-(24 if name == 'exhausted' else 9)*rest(t)-8*angry(t), -4*wave(t), 4*rest(t)))
        track('jaw', lambda t: (-36*yawn(t)-12*angry(t), 0, 0))
        track('eyes', lambda t: (1, 1-.78*max(rest(t), yawn(t))+.45*angry(t), 1), 'scale')
        track('arm', lambda t: ((65 if name == 'smash' else 28)*lift(t)-5*hit(t)+36*roll(t),
                                14*lift(t), -6*angry(t)+12*rest(t)*(name == 'exhausted')))
        track('forearm', lambda t: ((35 if name == 'smash' else 12)*lift(t)-2*hit(t),
                                    -8*lift(t), -5*wave(t)))
        track('hand', lambda t: (-22*lift(t)+15*hit(t)-(66 if name == 'exhausted' else 20)*rest(t), 0, 16*angry(t)))
        track('fingers', lambda t: (-12*wave(t)-31*rest(t)+13*hit(t), 0, 0))
        yield clip


# Pairs that must not intersect, and joints that must touch, respectively.
CLEAR = {
    BOSS: [('head', 'root'), ('hand', 'root'), ('fingers', 'root'), ('hand', 'head'),
           ('fingers', 'palm'), ('jaw', 'eyes'), ('pendulum', 'hand'), ('head', 'quilt'),
           ('slipper_left', 'slipper_right'), ('arm', 'support'), ('crown', 'quilt'),
           ('brace', 'quilt'), ('palm', 'eyes'), ('body', 'minute'), ('head', 'minute')],
    CORE: [('prism', 'rim'), ('prism', 'finial_left'), ('prism', 'finial_right')],
    ANCHOR: [('cord_left', 'cord_right'), ('knot', 'cord_left'), ('knot', 'cord_right')],
}
JOINTS = {
    BOSS: [('root', 'hips'), ('hips', 'body'), ('hips', 'quilt'), ('body', 'head'),
           ('head', 'crown'), ('head', 'jaw'), ('head', 'palm'), ('body', 'support'),
           ('support', 'brace'), ('brace', 'palm'), ('body', 'arm'), ('arm', 'forearm'),
           ('forearm', 'hand'), ('hand', 'fingers'), ('quilt', 'slipper_left'),
           ('quilt', 'slipper_right'), ('root', 'cloud_left'), ('root', 'cloud_right')],
    CORE: [('rim', 'finial_left'), ('rim', 'finial_right')],
    ANCHOR: [('pillow', 'knot'), ('pillow', 'cord_left'), ('pillow', 'cord_right')],
}


def corners(bones):
    unit = np.indices((2, 2, 2)).reshape(3, 8).T
    result = {}
    for bone in bones:
        boxes = []
        for cube in bone['cubes']:
            pad = cube.get('inflate', 0)
            points = unit*(np.array(cube['size'])+2*pad) + cube['origin']-pad
            m = transform(cube, {}, 0)
            boxes.append(points @ m[:3, :3].T + m[:3, 3])
        result[bone['name']] = np.array(boxes)
    return result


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
    for a, b in CLEAR[entity]+JOINTS[entity]:
        l, r = boxes[a]
        x, y = boxes[b]
        overlap = np.minimum(r[:, None], y)-np.maximum(l[:, None], x)
        # Positive depth = AABB intersection on all axes. Negative = gap.
        depth = overlap.min(2).max()
        if (a, b) in CLEAR[entity]:
            yield f'overlap {a}/{b}', depth
        else:
            yield f'gap {a}/{b}', -depth


def validate():
    """Re-read all three exports, sample both endpoints without loop wrapping.

    Return clip -> (samples, minimum floor clearance, worst separate-pair overlap,
    widest joint gap). Like fissure_boss, allow 2 px conservative AABB grazing;
    at mating joints allow at most half a pixel of separation. No floor contact.
    """
    stats = {}
    for entity in (BOSS, CORE, ANCHOR):
        geo = read_json(ASSETS/'geo'/f'{entity}.geo.json')['minecraft:geometry'][0]
        clips = read_json(ASSETS/'animations'/f'{entity}.animation.json')['animations']
        bones = geo['bones']
        local = corners(bones)
        expected = LENGTHS if entity == BOSS else {'idle': 2}
        limits = {'floor': -.05, 'overlap': 2, 'gap': .5,
                  'height': 57.6 if entity == BOSS else 25.6, 'radius': 38.4 if entity == BOSS else 10}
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
    for model, clips in [(sleeper(), list(motions()))]+[(g, [idle]) for g, idle in mechanisms()]:
        files = model.export(ASSETS, seed=941, shell_limit=9 if model.name == BOSS else 0)
        bake(files)
        textures.extend(files[1:])
        motion = anim.export(ASSETS, model, *clips)
        for clip in clips:
            boss = model.name == BOSS
            stem = f'{model.name}_{clip.name}' if boss else model.name
            render(*files, PREVIEWS/f'{stem}.png', motion, f'animation.{model.name}.{clip.name}',
                   POSES[clip.name] if boss else .5, cell=376 if boss else 288)
    sheet(textures, PREVIEWS/'slumber_boss_atlas.png', 2)
    return validate()


if __name__ == '__main__':
    print(build())
