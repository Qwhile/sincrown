"""Lucifer: the inverted sovereign, mirror crowns and edict crystals.

From the repository root: PYTHONPATH=tools python -B -m art_pipeline.lucifer
Coordinates and limits are in model pixels (16 per block).
"""
from math import cos, sin, tau

import numpy as np
from PIL import Image, ImageColor

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, read_json, save_png
from .geo_builder import GeoBuilder, box_faces
from .pride import INK, VIOLET as PLUM, GEM as ROSE, LIGHT as PEARL, steel as PEWTER, silver as MARBLE
VELVET, WINE, RUBY, BLUSH, PINK = "#200c38", "#6736a4", "#9c52f8", "#e3caff", "#fff7dc"
from .preview_renderer import render, sheet, transform
from .slumber_boss import corners

BOSS, MIRROR, CORE = 'lucifer', 'pride_mirror_crown', 'sin_pillar_core'
LENGTHS = dict(idle=4, mirrors=6, cores=6, skyfall=1.5, sweep=3, imbalance=2.5, judgment=1.5, stagger=4, death=1)
POSES = dict(idle=.7, mirrors=2.2, cores=3.3, skyfall=.33, sweep=1.9, imbalance=1.4, judgment=.96, stagger=2, death=1)
SIDES = (('left', -1), ('right', 1))
DUSK, ROBE, PETAL, CHINA, GOLD, LIGHT, WIRE = 'lacquer', 'cloth', 'wax', 'mirror', 'antique', 'rime', 'ruby'
RAMPS = {
    DUSK: (INK, '#1E102A', '#33193B', '#43234C', '#6F3E64', PEWTER),
    ROBE: (INK, VELVET, PLUM, '#44236a', WINE, RUBY),
    PETAL: (PLUM, '#382056', WINE, RUBY, ROSE, BLUSH),
    CHINA: ('#493349', PEWTER, '#CAB3BE', MARBLE, '#FBEBE6', PEARL),
    GOLD: ('#402039', '#864c42', '#cb8335', '#ecac54', '#ffdc76', '#fff9c6'),
    LIGHT: (RUBY, ROSE, BLUSH, PINK, '#FFE3DD', PEARL),
    WIRE: (PLUM, WINE, RUBY, ROSE, BLUSH, PINK),
}


def sigil(g, bone, x, y, z):
    g.cube(bone, (x,y,z), (5,5,2), GOLD, (0,0,45))
    g.cube(bone, (x,y,z-1), (4,4,1), DUSK, (0,0,45))
    g.cube(bone, (x,y,z-1.6), (2,3,1), LIGHT, (0,0,45))


def regent():
    g = GeoBuilder(BOSS, 128, model_space=True, compact=True)
    c, b = g.cube, g.bone
    b('root', (0, 27, 0))
    c('root', (0, 25, 0), (14, 7, 10), DUSK)
    c('root', (0, 26, .1), (15, 2, 11), GOLD)
    for sign in (-1,1):
        c('root', (sign*3.4,15,0), (6,20,6), DUSK)
        c('root', (sign*3.4,7,-1), (6,6,8), GOLD)
        c('root', (sign*3.4,14,-3), (5,12,2), CHINA)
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
    c('collar', (0,44,5), (18,5,4), GOLD)
    for sign in (-1,1):
        for j in range(3):
            c('collar', (sign*(15+j),49-j*5,7+j), (4,24-j*2,2), CHINA, (0,0,-sign*(36+j*16)))
            c('collar', (sign*(16+j),49-j*5,5.9+j), (1,24-j*2,1), GOLD, (0,0,-sign*(36+j*16)))
    b('train', (0, 27, 5), 'root')
    c('train', (0, 15, 10), (11, 27, 2), ROBE, (-22, 0, 0))
    c('train', (0, 22, 8.6), (6, 6, 1), GOLD, (-22, 0, 45))
    b('head', (0, 48, 0), 'body')
    c('head', (0, 53.5, .3), (12, 12, 10), DUSK)
    c('head', (0, 53.6, -4.9), (11, 11, 1), CHINA)
    b('veil', (0, 57, 4), 'head')
    c('veil', (0, 53, 5.5), (9, 11, 2), DUSK, (-8, 0, 0))
    b('crown', (0, 58, 0), 'head')
    c('crown', (0,63,0), (15,3,11), GOLD)
    c('crown', (0,61,0), (12,4,9), DUSK)
    sigil(g, 'crown', 0, 60, -5.9)
    for side, s in SIDES:
        horn, panel, tail, arm, sleeve, hand, blade, badge = (p+'_'+side for p in
            ('horn', 'panel', 'tail', 'arm', 'sleeve', 'hand', 'blade', 'badge'))
        b(horn, (s*5, 59, 0), 'crown')
        c(horn, (s*8,60,0), (3,9,4), GOLD,(0,0,s*23))
        c(horn, (s*10,57,0), (2,7,2), CHINA,(0,0,s*12))
        c(horn, (s*5,62,-5), (2,7,2), GOLD,(0,0,s*9))
        c('head', (s*5.6, 53, -4.8), (2, 11, 2), DUSK, (0, 0, -s*8))
        c('head', (s*6.4, 51.7, -1), (1, 6, 1), GOLD)
        c('head', (s*6.4, 48.8, -1.2), (2, 2, 1), WIRE, (0, 0, 45))
        c('body', (s*4.8, 40.2, -5.7), (4, 14, 1), CHINA, (0, 0, -s*28))
        c('body', (s*3, 40.8, -6), (1, 12, 1), GOLD, (0, 0, -s*28))
        b(panel, (s*4, 27, -5), 'root')
        c(panel, (s*7.2, 15.3, -9.1), (7, 25, 2), ROBE, (19, 0, s*16))
        c(panel, (s*5.2, 25.7, -6.1), (4, 4, 2), GOLD, (0, 0, 45))
        b(tail, (s*6, 27, 4), 'root')
        c(tail, (s*11, 17, 8), (8, 24, 2), PETAL, (-20, 0, s*24))
        b(arm, (s*9, 44, 0), 'body')
        c(arm, (s*10, 39.9, 0), (5, 12, 6), DUSK)
        c(arm, (s*10, 44, 0), (8, 6, 8), CHINA, (0, 0, s*16))
        b(badge, (s*10, 45, -3.6), arm)
        sigil(g, badge, s*10.6, 44.8, -4.1)
        b(sleeve, (s*10, 34.5, 0), arm)
        c(sleeve, (s*10, 30.2, 0), (5, 10, 5), CHINA)
        c(sleeve, (s*10, 26.5, .1), (7, 5, 7), PETAL)
        c(sleeve, (s*10, 25, .3), (8, 1, 8), GOLD)
        b(hand, (s*10, 25, 0), sleeve)
        c(hand, (s*10, 23, 0), (4, 5, 3), CHINA)
        for j in range(-1, 2):
            c(hand, (s*10+j*1.35, 19.5+.52*abs(j), -.5), (1, 4, 1), CHINA, (14, 0, 8*j))
        b(blade, (s*10, 21, 0), hand)
        c(blade, (s*10, 17.3, .3), (2, 8, 2), GOLD)
        c(blade, (s*10, 13.2, .3), (2, 2, 1), LIGHT, (0, 0, 45))
    return g


def devices():
    for name in (MIRROR, CORE):
        g = GeoBuilder(name,model_space=True,compact=True)
        mirror = name == MIRROR
        y = 17 if mirror else 22
        g.bone('root',(0,y,0))
        g.cube('root',(0,y,0),(8,8,8),DUSK,(0,45,45))
        g.cube('root',(0,y,0),(6,13,6),LIGHT,(0,45,0))
        g.bone('ring',(0,y,0),'root')
        for i in range(8):
            a = tau*i/8
            x,z = 6*sin(a),6*cos(a)
            g.cube('ring',(x,y+3,z),(5,3,2),GOLD,(0,45*i,0))
            if i%2==0:
                g.cube('ring',(x,y+(5 if mirror else -4),z),(2,12 if mirror else 16,2),CHINA,(0,45*i,0))
                g.cube('ring',(x,y-2,z),(3,3,3),WIRE,(0,45*i,45))
        if not mirror:
            g.cube('root',(0,11,0),(3,20,3),GOLD,(0,45,0))
            g.cube('root',(0,3,0),(11,5,11),DUSK)
            g.cube('root',(0,6,0),(9,2,9),GOLD)
            for sign in (-1,1):
                g.cube('root',(sign*4,30,0),(3,12,3),GOLD,(0,0,-sign*17))
                g.cube('root',(sign*6,36,0),(2,4,2),WIRE,(0,0,sign*15))
            g.cube('root',(0,32,0),(4,13,4),PETAL,(0,45,0))
            g.cube('root',(0,38,0),(4,4,4),LIGHT,(0,0,45))
        idle = anim.Animation('idle',2).track('root','position',anim.breathe(.8 if mirror else .15))
        idle.track('ring','rotation',lambda t:(0,t*360,0),24)
        yield g,idle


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
                        if name == 'head' and index==1 and side=='north':
                            edge = abs(x-5)
                            lit = (y==4 and edge<5) or (x==5 and 3<=y<=7)
                            color = paints[LIGHT if lit else GOLD if edge>=4 or y<=1 else DUSK][4 if lit else max(0,shade-1)]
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
    if name == 'sweep':
        # Each bar telegraphs through tick 15; extend on ticks 16–20, alternating lead arms.
        bar = min(int(t*3), 2)
        beat = t*3-bar
        step = (-1)**bar
        surge = smooth((beat-.75)*8)*smooth((1-beat)*8)
        strength = smooth(beat*3)*smooth((1-beat)*8)
    pitch, yaw, nod = {
        'idle': (-1, 3*pulse, 3*pulse), 'mirrors': (-4, 9*pulse, -8),
        'cores': (6, 16*pulse, 6), 'skyfall': (-15, 0, -7),
        'sweep': (5-12*surge, step*(24-55*surge), -5),
        'imbalance': (-43, 0, -12), 'judgment': (6, -3, 12),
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
            'mirrors': (33+11*wave, 37, 41+13*wave, -64),
            'cores': (28, 60+6*wave, 33, -40),
            'skyfall': (56, 36, 39, 0),
            'sweep': ((-12+86*surge, 33, 22-17*surge, -20) if lead else (-24, 46, 21, -33)),
            'imbalance': (20 if s == 1 else -15, 49, 58 if s == 1 else 16, -5),
            'judgment': (69, 35, 48, 10),
            'stagger': (5, 35, 22+wave*4, -11),
            'death': (39, 54, 16, -21),
        }[name]
        result['arm_'+side] = (8+(a-8)*q, -s*12*surge, s*(34+(spread-34)*q))
        result['sleeve_'+side] = (18+(bend-18)*q, 0, 0)
        result['hand_'+side] = (5*wave, 0, -s*6)
        result['blade_'+side] = (-18+(twist+5*wave+18)*q, 0, s*(6+4*wave))
        result['panel_'+side] = (2*pulse, 0, s*(3+3*pulse+5*surge))
        result['tail_'+side] = (-2+3*pulse, 0, s*(4+4*pulse+8*surge))
        result['horn_'+side] = (0, 0, -s*3*strength)
        result['badge_'+side] = (0, 0, s*6*pulse)
    return result


def motions():
    for name, length in LENGTHS.items():
        clip = anim.Animation(name, length, loop=name == 'idle')
        steps = 60 if name == 'sweep' else round(length*6)
        clip.track('root', 'position', anim.breathe(.45), steps)
        keys = [pose(name, i/steps) for i in range(steps+1)]
        for bone in keys[0]:
            clip.track(bone, 'rotation', lambda t: keys[round(t*steps)][bone], steps)
        yield clip


CLEAR = {
    BOSS: [('head', 'root'), ('head', 'heart'), ('crown', 'heart'), ('crown', 'root'),
           ('train', 'heart'), ('horn_left', 'horn_right')],
    MIRROR: [], CORE: [],
}
for flank, _ in SIDES:
    for part in ('sleeve', 'hand', 'blade'):
        CLEAR[BOSS].extend((part+'_'+flank, other) for other in ('head', 'heart', 'root', 'crown', 'body'))
        if flank == 'left':
            CLEAR[BOSS].append((part+'_left', part+'_right'))

LIMITS = {BOSS: (70.4, 36), MIRROR: (35.2, 10), CORE: (44.8, 10)}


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


def rewards():
    from PIL import ImageDraw, ImageFilter
    from .pride import jewel, gold, sun, bronze, silver, GEM, VIOLET
    paths = []
    for item in ('mark_of_pride','pride_core','crown_gold_flake'):
        size = 32 if item=='mark_of_pride' else 16
        im = Image.new('RGBA',(size,size))
        d = ImageDraw.Draw(im)
        if size==32:
            d.ellipse((4,3,27,25),INK,gold,2)
            d.arc((6,5,25,23),168,296,sun,2)
            for x in (3,9,16,22,28):
                h = 29-abs(16-x)//2
                d.polygon([(x-2,11),(x+2,11),(x,h)],bronze)
                d.line((x-2,11,x,h-1),gold,2)
                d.line((x-2,11,x-1,16),sun)
            d.line((2,11,29,11),gold,3)
            d.line((3,10,27,10),sun)
            jewel(d,16,13,7)
            jewel(d,16,13,4)
            d.line((16,12,16,16),silver)
        elif item=='pride_core':
            d.ellipse((2,2,13,13),VIOLET,gold,2)
            jewel(d,8,8,7)
            jewel(d,8,8,4)
            d.line([(2,6),(2,3),(6,2)],sun)
            d.line([(9,13),(13,12),(13,8)],bronze)
            d.line([(4,9),(8,13),(12,9)],GEM)
            d.line([(6,8),(8,5),(10,8),(8,11),(6,8)],PEARL)
            d.point((7,7),silver)
        else:
            d.polygon([(1,9),(7,2),(8,6),(14,3),(12,11),(5,14)],bronze)
            d.polygon([(2,9),(7,2),(8,7),(13,4),(10,10),(5,12)],gold)
            d.line([(2,9),(7,2),(7,7),(13,4)],sun)
            d.line([(10,6),(8,9),(9,10),(6,13)],INK)
            d.line([(4,9),(6,7),(6,9)],sun)
            d.point((5,8),silver)
        edge = Image.new('RGBA',im.size,INK)
        edge.putalpha(im.getchannel('A').filter(ImageFilter.MaxFilter(3)))
        path = ASSETS/'textures/item'/f'{item}.png'
        save_png(Image.alpha_composite(edge,im),path)
        paths.append(path)
    sheet(paths,PREVIEWS/'lucifer_rewards.png',3)


def build():
    rewards()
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
    sheet(textures, PREVIEWS/'lucifer_atlas.png', 2)
    return validate()


if __name__ == '__main__':
    print(build())
